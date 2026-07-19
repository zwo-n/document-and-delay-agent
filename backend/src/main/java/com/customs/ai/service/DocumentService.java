package com.customs.ai.service;

import com.customs.ai.model.Project;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.provider.AIProvider;
import com.customs.ai.provider.HsCodeDataProvider;
import com.customs.ai.provider.HskRelatedLawsProvider;
import com.customs.ai.provider.RegulationSearchProvider;
import com.customs.ai.provider.RegulationTextProvider;
import com.customs.ai.repository.DocumentRepository;
import com.customs.ai.service.S3StorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * DynamoDB Documents 테이블(project_id + document_type) 기반 통합 서비스.
 * 기존 JPA의 RegulationSearchService(추천) + DocumentGenerationService(생성) +
 * ValidationService(검토)를 하나로 합쳤다. 세 기능 모두 동일한 Documents row를
 * 다루기 때문에 서비스를 분리해 둘 이유가 없다 (Compliance Agent와 같은 이유).
 */
@Service
public class DocumentService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final String GENERAL = ProjectDocument.GENERAL_DOCUMENT_TYPE;
    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

    private final RegulationSearchProvider searchProvider;
    private final AIProvider aiProvider;
    private final HsCodeDataProvider hsCodeDataProvider;
    private final HskRelatedLawsProvider hskRelatedLawsProvider;
    private final RegulationTextProvider regulationTextProvider;
    private final DocumentRepository documentRepository;
    private final S3StorageService s3StorageService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DocumentService(RegulationSearchProvider searchProvider,
                            AIProvider aiProvider,
                            HsCodeDataProvider hsCodeDataProvider,
                            HskRelatedLawsProvider hskRelatedLawsProvider,
                            RegulationTextProvider regulationTextProvider,
                            DocumentRepository documentRepository,
                            S3StorageService s3StorageService) {
        this.searchProvider = searchProvider;
        this.aiProvider = aiProvider;
        this.hsCodeDataProvider = hsCodeDataProvider;
        this.hskRelatedLawsProvider = hskRelatedLawsProvider;
        this.regulationTextProvider = regulationTextProvider;
        this.documentRepository = documentRepository;
        this.s3StorageService = s3StorageService;
    }

    // ============================================================
    // 1. 서류 추천 (구 RegulationSearchService)
    // ============================================================

    /** 국가/품목 기반 필요 서류를 추천해 Documents 테이블에 저장한다. 사용자가 직접 추가(MANUAL)한 항목은 유지한다. */
    public List<ProjectDocument> recommendDocuments(Project project) {
        List<ProjectDocument> existing = documentRepository.findByProjectId(project.getProjectId());

        // AI 추천분(이전 회차)만 제거, MANUAL/GENERAL은 보존
        for (ProjectDocument doc : existing) {
            if ("AI".equals(doc.getSource())) {
                documentRepository.deleteByProjectIdAndDocumentType(project.getProjectId(), doc.getDocumentType());
            }
        }

        Set<String> manualTypes = existing.stream()
                .filter(d -> "MANUAL".equals(d.getSource()))
                .map(ProjectDocument::getDocumentType)
                .collect(Collectors.toSet());

        List<Map<String, Object>> recommended = searchProvider.getRequiredDocuments(
                project.getExportCountry(),
                project.getCountry(),
                project.getItem(),
                project.getHsCode() != null ? project.getHsCode() : "");

        String now = LocalDateTime.now().format(TS);
        List<ProjectDocument> saved = new ArrayList<>();
        for (Map<String, Object> doc : recommended) {
            String docType = (String) doc.get("document_type");
            if (manualTypes.contains(docType)) {
                continue;
            }
            ProjectDocument pd = ProjectDocument.builder()
                    .projectId(project.getProjectId())
                    .documentType(docType)
                    .status("UPLOADED".equals(pickInitialStatus()) ? pickInitialStatus() : null)
                    .required((Boolean) doc.getOrDefault("required", true))
                    .reason((String) doc.getOrDefault("reason", ""))
                    .regulationReference((String) doc.getOrDefault("regulation_reference", ""))
                    .source("AI")
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
            saved.add(documentRepository.save(pd));
        }

        List<ProjectDocument> all = new ArrayList<>();
        for (ProjectDocument doc : existing) {
            if (!"AI".equals(doc.getSource())) {
                all.add(doc);
            }
        }
        all.addAll(saved);
        return all;
    }

    private String pickInitialStatus() {
        return null; // 추천 단계에서는 아직 status 없음 (파일 없음)
    }

    public List<ProjectDocument> getDocuments(String projectId) {
        return documentRepository.findByProjectId(projectId);
    }

    public ProjectDocument addManualDocument(String projectId, String documentType, Boolean required, String reason) {
        String now = LocalDateTime.now().format(TS);
        ProjectDocument pd = ProjectDocument.builder()
                .projectId(projectId)
                .documentType(documentType)
                .required(required != null ? required : true)
                .reason(reason != null && !reason.isEmpty() ? reason : "사용자가 직접 추가한 서류")
                .regulationReference("")
                .source("MANUAL")
                .createdAt(now)
                .updatedAt(now)
                .build();
        return documentRepository.save(pd);
    }

    public boolean deleteDocument(String projectId, String documentType) {
        Optional<ProjectDocument> doc = documentRepository.findByProjectIdAndDocumentType(projectId, documentType);
        if (doc.isPresent()) {
            documentRepository.deleteByProjectIdAndDocumentType(projectId, documentType);
            return true;
        }
        return false;
    }

    public List<Map<String, Object>> searchRegulations(String importCountry, String itemCategory, String hsCode) {
        return searchProvider.searchRegulations(importCountry, itemCategory, hsCode);
    }

    // ============================================================
    // 2. 서류 생성 (구 DocumentGenerationService) - generated/ S3 저장
    // ============================================================

    /** 기본 2종(Commercial Invoice, Packing List)을 한 번에 생성한다. */
    public List<ProjectDocument> generateDocuments(Project project) {
        List<String> types = List.of("Commercial Invoice", "Packing List");
        List<ProjectDocument> generated = new ArrayList<>();
        for (String type : types) {
            generated.add(generateSingleDocument(project, type));
        }
        return generated;
    }

    /** 필요 서류 목록의 특정 항목 하나만 생성한다 (행별 "서류 생성" 버튼). */
    public ProjectDocument generateSingleDocument(Project project, String documentType) {
        Map<String, Object> context = buildContext(project);
        String content = aiProvider.generateDocument(documentType, context);

        Optional<ProjectDocument> existing = documentRepository.findByProjectIdAndDocumentType(
                project.getProjectId(), documentType);

        String fileName = project.getProjectId() + "_" + DocumentServiceUtil.slug(documentType) + ".json";
        String generatedS3Key = s3StorageService.uploadGenerated(
                fileName, content.getBytes(StandardCharsets.UTF_8), "application/json");

        String now = LocalDateTime.now().format(TS);

        if (existing.isPresent()) {
            ProjectDocument doc = existing.get();
            doc.setGeneratedS3Key(generatedS3Key);
            doc.setStatus("GENERATED");
            doc.setVersion((doc.getVersion() != null ? doc.getVersion() : 0) + 1);
            doc.setUpdatedAt(now);
            return documentRepository.save(doc);
        }

        ProjectDocument doc = ProjectDocument.builder()
                .projectId(project.getProjectId())
                .documentType(documentType)
                .status("GENERATED")
                .required(true)
                .source("AI")
                .generatedS3Key(generatedS3Key)
                .version(1)
                .createdAt(now)
                .updatedAt(now)
                .build();
        return documentRepository.save(doc);
    }

    /** 사용자가 생성된 서류 내용을 편집해 다시 저장한다. */
    public Optional<ProjectDocument> updateGeneratedContent(String projectId, String documentType, String content) {
        return documentRepository.findByProjectIdAndDocumentType(projectId, documentType).map(doc -> {
            String fileName = projectId + "_" + DocumentServiceUtil.slug(documentType) + ".json";
            String key = s3StorageService.uploadGenerated(fileName, content.getBytes(StandardCharsets.UTF_8), "application/json");
            doc.setGeneratedS3Key(key);
            doc.setVersion((doc.getVersion() != null ? doc.getVersion() : 0) + 1);
            doc.setUpdatedAt(LocalDateTime.now().format(TS));
            return documentRepository.save(doc);
        });
    }

    /** generated_s3_key에 저장된 문서 내용을 읽어온다. */
    public String getGeneratedContent(ProjectDocument doc) {
        if (doc.getGeneratedS3Key() == null) return null;
        return new String(s3StorageService.download(doc.getGeneratedS3Key()), StandardCharsets.UTF_8);
    }

    /** 기존 DOCX 수정값에 이번 수정값을 누적해 저장하고, 병합된 전체 값을 반환한다. */
    public Map<String, String> mergeFieldOverrides(String projectId, String documentType,
                                                    Map<String, String> newOverrides) {
        ProjectDocument doc = documentRepository.findByProjectIdAndDocumentType(projectId, documentType)
                .orElseThrow(() -> new IllegalArgumentException("수정할 문서를 찾을 수 없습니다: " + documentType));
        Map<String, String> merged = new LinkedHashMap<>();
        if (doc.getFieldOverrides() != null) merged.putAll(doc.getFieldOverrides());
        if (newOverrides != null) merged.putAll(newOverrides);
        doc.setFieldOverrides(merged);
        doc.setUpdatedAt(LocalDateTime.now().format(TS));
        documentRepository.save(doc);
        return merged;
    }

    private Map<String, Object> buildContext(Project p) {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("case_id", p.getProjectId());
        context.put("title", p.getTitle());
        context.put("export_country", p.getExportCountry());
        context.put("import_country", p.getCountry());
        context.put("item_name", p.getItem());
        context.put("hs_code", p.getHsCode() != null ? p.getHsCode() : "");
        context.put("product_description", p.getProductDescription() != null ? p.getProductDescription() : "");
        context.put("quantity", p.getQuantity() != null ? p.getQuantity() : 0);
        context.put("unit", p.getUnit() != null ? p.getUnit() : "");
        context.put("total_price", p.getTotalPrice() != null ? p.getTotalPrice() : 0);
        context.put("currency", p.getCurrency() != null ? p.getCurrency() : "USD");
        context.put("origin_country", p.getOriginCountry() != null ? p.getOriginCountry() : "");
        context.put("transport_mode", p.getTransportMode() != null ? p.getTransportMode() : "");
        context.put("departure_port", p.getDeparturePort() != null ? p.getDeparturePort() : "");
        context.put("arrival_port", p.getArrivalPort() != null ? p.getArrivalPort() : "");
        context.put("created_at", p.getCreatedAt() != null ? p.getCreatedAt() : "");
        context.put("exporter_info", parseJson(p.getExporterInfo()));
        context.put("importer_info", parseJson(p.getImporterInfo()));
        return context;
    }

    private Object parseJson(String json) {
        if (json == null || json.isEmpty()) return new HashMap<>();
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            return new HashMap<>();
        }
    }

    // ============================================================
    // 3. 파일 업로드 + OCR (원본 서류, original/ S3 저장)
    // ============================================================

    public ProjectDocument uploadOriginal(String projectId, String documentType, String fileName,
                                           String contentType, byte[] content, String ocrText) {
        String type = (documentType != null && !documentType.isEmpty()) ? documentType : GENERAL;
        String s3Key = s3StorageService.uploadOriginal(projectId + "_" + fileName, content, contentType);

        Optional<ProjectDocument> existing = documentRepository.findByProjectIdAndDocumentType(projectId, type);
        String now = LocalDateTime.now().format(TS);

        ProjectDocument doc = existing.orElseGet(() -> ProjectDocument.builder()
                .projectId(projectId)
                .documentType(type)
                .required(true)
                .source("MANUAL")
                .createdAt(now)
                .build());

        doc.setS3Key(s3Key);
        doc.setFileName(fileName);
        doc.setFileType(contentType);
        doc.setOcrResult(ocrText);
        doc.setStatus(ocrText != null ? "OCR_DONE" : "UPLOADED");
        doc.setUpdatedAt(now);

        return documentRepository.save(doc);
    }

    // ============================================================
    // 4. 서류 검토 (구 ValidationService) - validation_result에 JSON 배열 저장
    // ============================================================

    public List<Map<String, Object>> validate(Project project) {
        List<Map<String, Object>> generalIssues = new ArrayList<>();
        generalIssues.addAll(validateBasicInfo(project));
        generalIssues.addAll(validateHsCode(project));
        generalIssues.addAll(validateRegulations(project));
        generalIssues.addAll(validateRequiredDocuments(project));

        List<ProjectDocument> documents = documentRepository.findByProjectId(project.getProjectId());
        List<Map<String, Object>> crossDocIssues = validateCrossDocuments(documents);

        // 규정 원문 기반 서류 내용 검증 (Knowledge Base 활성 시)
        List<Map<String, Object>> contentIssues = validateDocumentContents(project, documents);

        String now = LocalDateTime.now().format(TS);

        // GENERAL 문서에 케이스 레벨 이슈 저장
        List<Map<String, Object>> allGeneralIssues = new ArrayList<>(generalIssues);
        allGeneralIssues.addAll(crossDocIssues);
        allGeneralIssues.addAll(contentIssues);

        Optional<ProjectDocument> generalDocOpt = documentRepository.findByProjectIdAndDocumentType(
                project.getProjectId(), GENERAL);
        ProjectDocument generalDoc = generalDocOpt.orElseGet(() -> ProjectDocument.builder()
                .projectId(project.getProjectId())
                .documentType(GENERAL)
                .required(false)
                .source("AI")
                .createdAt(now)
                .build());
        generalDoc.setValidationResult(writeJson(allGeneralIssues));
        generalDoc.setStatus("VALIDATED");
        generalDoc.setUpdatedAt(now);
        documentRepository.save(generalDoc);

        return allGeneralIssues;
    }

    /**
     * 프로젝트의 모든 서류(GENERAL 포함)에 저장된 validation_result를 합쳐서 반환한다.
     * 각 이슈에는 "_index"(해당 문서의 validation_result 배열 내 위치)를 채워,
     * 프론트에서 "{document_type}#{_index}" 형태로 개별 이슈를 참조/수정할 수 있게 한다.
     */
    public List<Map<String, Object>> getIssues(String projectId) {
        List<Map<String, Object>> all = new ArrayList<>();
        for (ProjectDocument doc : documentRepository.findByProjectId(projectId)) {
            List<Map<String, Object>> issues = readJsonArray(doc.getValidationResult());
            for (int i = 0; i < issues.size(); i++) {
                Map<String, Object> issue = issues.get(i);
                issue.put("document_type", doc.getDocumentType());
                issue.put("_index", i);
            }
            all.addAll(issues);
        }
        return all;
    }

    /** 자동 수정 가능한 이슈를 resolved=true로 표시한다. issueId는 "documentType#index" 형태. */
    public Optional<Map<String, Object>> applyFix(String projectId, String documentType, int issueIndex) {
        return documentRepository.findByProjectIdAndDocumentType(projectId, documentType).map(doc -> {
            List<Map<String, Object>> issues = readJsonArray(doc.getValidationResult());
            if (issueIndex < 0 || issueIndex >= issues.size()) return null;
            Map<String, Object> issue = issues.get(issueIndex);
            if (Boolean.TRUE.equals(issue.get("auto_fixable")) || Boolean.TRUE.equals(issue.get("resolved"))) {
                issue.put("resolved", true);
            }
            doc.setValidationResult(writeJson(issues));
            doc.setUpdatedAt(LocalDateTime.now().format(TS));
            documentRepository.save(doc);
            issue.put("document_type", documentType);
            return issue;
        });
    }

    private List<Map<String, Object>> validateBasicInfo(Project p) {
        List<Map<String, Object>> issues = new ArrayList<>();

        if (isBlank(p.getOriginCountry())) {
            issues.add(createIssue("HIGH", "missing_origin",
                    "원산지 정보가 누락되었습니다.", "origin_country 필드가 비어있음",
                    "원산지(제조국) 정보를 입력해주세요.", false));
        }
        if (isBlank(p.getItem())) {
            issues.add(createIssue("HIGH", "missing_item_name",
                    "품목명이 누락되었습니다.", "item 필드가 비어있음",
                    "수출 품목명을 정확히 입력해주세요.", false));
        }
        if (isBlank(p.getHsCode())) {
            issues.add(createIssue("HIGH", "missing_hs_code",
                    "HS Code가 누락되었습니다.", "hs_code 필드가 비어있음",
                    "품목에 맞는 HS Code를 조회하여 입력해주세요.", false));
        }
        if (p.getTotalPrice() == null || p.getTotalPrice() <= 0) {
            issues.add(createIssue("HIGH", "missing_price",
                    "가격 정보가 누락되거나 0입니다.", "total_price = " + p.getTotalPrice(),
                    "총 거래 금액을 입력해주세요.", false));
        }
        if (isBlank(p.getImporterInfo())) {
            issues.add(createIssue("MEDIUM", "missing_importer",
                    "수입자 정보가 누락되었습니다.", "importer_info 필드가 비어있음",
                    "수입자명, 주소, 연락처를 입력해주세요.", false));
        }
        return issues;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> validateCrossDocuments(List<ProjectDocument> documents) {
        List<Map<String, Object>> issues = new ArrayList<>();
        Map<String, Object> invoice = null;
        Map<String, Object> packingList = null;

        for (ProjectDocument doc : documents) {
            if (doc.getGeneratedS3Key() == null) continue;
            String type = doc.getDocumentType() != null ? doc.getDocumentType().toLowerCase() : "";
            try {
                String content = getGeneratedContent(doc);
                if (content == null) continue;
                Map<String, Object> parsed = objectMapper.readValue(content, Map.class);
                if (type.contains("invoice")) {
                    invoice = parsed;
                } else if (type.contains("packing")) {
                    packingList = parsed;
                }
            } catch (Exception ignored) {}
        }

        if (invoice != null && packingList != null) {
            int invQty = toInt(invoice.get("quantity"));
            int plQty = toInt(packingList.get("quantity"));
            if (invQty != plQty && invQty > 0 && plQty > 0) {
                issues.add(createIssue("HIGH", "quantity_mismatch",
                        String.format("Commercial Invoice와 Packing List의 수량이 불일치합니다. (Invoice: %d, Packing List: %d)", invQty, plQty),
                        String.format("Invoice quantity=%d, Packing List quantity=%d", invQty, plQty),
                        "기준 문서를 선택하여 수량을 일치시켜주세요.", true));
            }

            String invItem = (String) invoice.getOrDefault("item_name", "");
            String plItem = (String) packingList.getOrDefault("item_name", "");
            if (!invItem.isEmpty() && !plItem.isEmpty() && !invItem.equalsIgnoreCase(plItem)) {
                issues.add(createIssue("MEDIUM", "item_name_mismatch",
                        String.format("서류 간 품목명이 다릅니다. (Invoice: %s, Packing List: %s)", invItem, plItem),
                        String.format("Invoice item_name='%s', Packing List item_name='%s'", invItem, plItem),
                        "품목명을 통일해주세요.", true));
            }
        }
        return issues;
    }

    // ===== 규정 원문 기반 서류 내용 검증 (Knowledge Base 연동) =====

    private List<Map<String, Object>> validateDocumentContents(Project project, List<ProjectDocument> documents) {
        List<Map<String, Object>> issues = new ArrayList<>();

        // Knowledge Base가 활성화되지 않으면 스킵
        if (!regulationTextProvider.isAvailable()) {
            return issues;
        }

        String hsCode = project.getHsCode();
        if (isBlank(hsCode)) return issues;

        // HS코드 기반으로 관련 규정 텍스트 검색
        boolean isImport = !isKorea(project.getExportCountry());
        Map<String, String> regulationTexts = regulationTextProvider.getRegulationTextsByHsCode(hsCode, isImport);

        if (regulationTexts.isEmpty()) return issues;

        List<String> regulationList = new ArrayList<>(regulationTexts.values());

        // 생성된 서류 또는 업로드된 서류의 내용을 규정과 비교 검증
        for (ProjectDocument doc : documents) {
            if (GENERAL.equals(doc.getDocumentType())) continue;

            // 서류 내용 결정: 생성된 서류 → ocrResult(업로드 서류) 순으로 확인
            String content = null;
            if (doc.getGeneratedS3Key() != null) {
                content = getGeneratedContent(doc);
            }
            if ((content == null || content.isBlank()) && doc.getOcrResult() != null) {
                content = doc.getOcrResult();
            }
            if (content == null || content.isBlank()) continue;

            List<RegulationTextProvider.ContentValidationResult> results =
                    regulationTextProvider.validateDocumentContent(content, regulationList, doc.getDocumentType());

            for (RegulationTextProvider.ContentValidationResult result : results) {
                issues.add(createIssue(
                        result.severity().toUpperCase(),
                        "regulation_content_" + result.issueType(),
                        String.format("[%s] %s", doc.getDocumentType(), result.message()),
                        result.regulationReference(),
                        result.suggestion(),
                        false));
            }
        }

        return issues;
    }

    private List<Map<String, Object>> validateRegulations(Project p) {
        List<Map<String, Object>> issues = new ArrayList<>();
        List<String> cosmeticKeywords = List.of("cosmetic", "cream", "lotion", "화장품", "크림", "로션", "serum", "moisturizer");
        String itemText = ((p.getItem() != null ? p.getItem() : "") + " " +
                (p.getProductDescription() != null ? p.getProductDescription() : "")).toLowerCase();

        boolean isCosmetic = cosmeticKeywords.stream().anyMatch(itemText::contains);
        String importCountry = p.getCountry() != null ? p.getCountry().toLowerCase() : "";
        boolean isJapan = importCountry.equals("japan") || importCountry.equals("일본") || importCountry.equals("jp");

        if (isCosmetic && isJapan) {
            issues.add(createIssue("MEDIUM", "cosmetics_additional_docs",
                    "일본으로 화장품 수출 시 성분표, 제조증명서, 라벨링 자료가 필요할 수 있습니다.",
                    "수입국: " + p.getCountry() + ", 품목: " + p.getItem(),
                    "일본 화장품 수입 규정에 따라 제품 성분 목록, 제조자 정보, 라벨링 정보를 준비해주세요.", false));
        }

        if (!isBlank(p.getHsCode()) && !isBlank(p.getItem())) {
            if (isCosmetic && !p.getHsCode().startsWith("33")) {
                issues.add(createIssue("MEDIUM", "hs_code_mismatch",
                        String.format("품목이 화장품으로 보이나 HS Code(%s)가 33류가 아닙니다. 확인이 필요합니다.", p.getHsCode()),
                        String.format("item='%s', hs_code='%s'", p.getItem(), p.getHsCode()),
                        "HS Code가 품목과 일치하는지 확인해주세요. 화장품류는 보통 3303~3307에 해당합니다.", false));
            }
        }
        return issues;
    }

    // ===== HS Code 검증 (로컬 데이터 + AI) =====

    private List<Map<String, Object>> validateHsCode(Project p) {
        List<Map<String, Object>> issues = new ArrayList<>();

        String hsCode = p.getHsCode();
        String itemName = p.getItem();

        if (isBlank(hsCode) || isBlank(itemName)) {
            return issues;
        }

        // 1단계: HS Code 존재 여부 확인 (로컬 데이터)
        if (!hsCodeDataProvider.isValidCode(hsCode)) {
            issues.add(createIssue("HIGH", "invalid_hs_code",
                    String.format("입력된 HS Code '%s'가 유효하지 않습니다. 관세청 HS 부호 데이터에 존재하지 않는 코드입니다.", hsCode),
                    String.format("hs_code='%s', 데이터 총 %d건에서 미발견", hsCode, hsCodeDataProvider.getTotalCount()),
                    "관세청 HS Code 조회 시스템에서 정확한 코드를 확인해주세요.", false));
            return issues;
        }

        // 2단계: AI를 통한 품목명-HS Code 일치 판정
        var entryOpt = hsCodeDataProvider.findByExactCode(hsCode);
        String hsDescription = entryOpt.map(HsCodeDataProvider.HsCodeEntry::nameKr).orElse("");
        List<String> categoryNames = hsCodeDataProvider.getCategoryNames(hsCode);

        AIProvider.HsCodeValidationResult result = aiProvider.validateHsCode(
                itemName, hsCode, hsDescription, categoryNames);

        if ("mismatch".equals(result.judgment())) {
            issues.add(createIssue("HIGH", "hs_code_item_mismatch",
                    String.format("품목명 '%s'과(와) HS Code '%s'가 일치하지 않습니다.", itemName, hsCode),
                    result.reason(),
                    "품목에 맞는 정확한 HS Code를 재조회하거나, 품목명을 수정해주세요.", false));
        } else if ("uncertain".equals(result.judgment())) {
            issues.add(createIssue("MEDIUM", "hs_code_uncertain",
                    String.format("품목명 '%s'과(와) HS Code '%s'의 일치 여부를 자동 판단할 수 없습니다.", itemName, hsCode),
                    result.reason(),
                    "HS Code 분류 전문가에게 확인하거나 관세청에 문의해주세요.", false));
        }

        return issues;
    }

    // ===== 법령 기반 필요서류 목록 검증 =====

    private List<Map<String, Object>> validateRequiredDocuments(Project project) {
        List<Map<String, Object>> issues = new ArrayList<>();

        String hsCode = project.getHsCode();
        if (isBlank(hsCode)) {
            return issues;
        }

        boolean isImport = !isKorea(project.getExportCountry());
        log.info("validateRequiredDocuments: HS Code={}, isImport={}", hsCode, isImport);

        List<HskRelatedLawsProvider.RequiredDocumentResult> requiredDocs =
                hskRelatedLawsProvider.getRequiredDocuments(hsCode, isImport);

        if (requiredDocs.isEmpty()) {
            return issues;
        }

        // 현재 등록된 서류 목록 확인 (Documents 테이블 수정 없이 읽기만)
        List<ProjectDocument> existingDocs = documentRepository.findByProjectId(project.getProjectId());
        Set<String> availableDocTypes = new java.util.HashSet<>();
        for (ProjectDocument doc : existingDocs) {
            if (doc.getDocumentType() != null) availableDocTypes.add(doc.getDocumentType().toLowerCase());
            if (doc.getFileName() != null) availableDocTypes.add(doc.getFileName().toLowerCase());
        }

        for (HskRelatedLawsProvider.RequiredDocumentResult docResult : requiredDocs) {
            for (String reqDoc : docResult.requiredDocuments()) {
                // 서류 존재 여부 체크만 수행 (Documents 테이블에 등록하지 않음)
                boolean found = availableDocTypes.stream()
                        .anyMatch(available -> matchesDocument(available, reqDoc));

                if (!found) {
                    issues.add(createIssue("HIGH", "missing_required_document",
                            String.format("'%s' 법령에 따라 '%s'이(가) 필요하나 제출되지 않았습니다.",
                                    docResult.lawName(), reqDoc),
                            String.format("HS Code: %s, 관련법령: %s, 담당기관: %s",
                                    hsCode, docResult.lawName(), docResult.authority()),
                            String.format("%s에서 해당 서류를 발급받아 제출해주세요.", docResult.authority()),
                            false));
                }
            }
        }

        if (!requiredDocs.isEmpty()) {
            String lawNames = requiredDocs.stream()
                    .map(HskRelatedLawsProvider.RequiredDocumentResult::lawName)
                    .distinct()
                    .collect(java.util.stream.Collectors.joining(", "));
            log.info("HS Code {} → 세관장확인 대상. 관련법령: {}", hsCode, lawNames);
        }

        return issues;
    }

    private boolean matchesDocument(String available, String required) {
        String normalizedReq = required.replaceAll("[\\s·()]", "").toLowerCase();
        String normalizedAvail = available.replaceAll("[\\s·()]", "").toLowerCase();

        String[] keywords = normalizedReq.split("의|장의|또는");
        for (String keyword : keywords) {
            if (keyword.length() > 3 && normalizedAvail.contains(keyword)) {
                return true;
            }
        }

        List<String> coreTerms = List.of(
                "검역증명서", "수입신고확인증", "수출허가증", "수입허가증", "표준통관예정보고서",
                "요건확인서", "확인물품확인증", "안전인증확인서", "적합성평가확인",
                "수입승인서", "수출승인서", "품목등록증", "신고필증", "면제확인서"
        );
        for (String term : coreTerms) {
            if (normalizedReq.contains(term) && normalizedAvail.contains(term)) {
                return true;
            }
        }

        return false;
    }

    private boolean isKorea(String country) {
        if (country == null) return true;
        String lower = country.toLowerCase().trim();
        return lower.equals("korea") || lower.equals("한국") || lower.equals("kr")
                || lower.equals("south korea") || lower.equals("대한민국");
    }

    private Map<String, Object> createIssue(String severity, String issueType, String message,
                                             String evidence, String suggestion, boolean autoFixable) {
        Map<String, Object> issue = new LinkedHashMap<>();
        issue.put("severity", severity);
        issue.put("issue_type", issueType);
        issue.put("message", message);
        issue.put("evidence", evidence);
        issue.put("suggestion", suggestion);
        issue.put("auto_fixable", autoFixable);
        issue.put("resolved", false);
        return issue;
    }

    private boolean isBlank(String s) {
        return s == null || s.isEmpty();
    }

    private int toInt(Object value) {
        if (value == null) return 0;
        if (value instanceof Number) return ((Number) value).intValue();
        try { return Integer.parseInt(value.toString()); } catch (Exception e) { return 0; }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "[]";
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> readJsonArray(String json) {
        if (json == null || json.isEmpty()) return new ArrayList<>();
        try {
            return objectMapper.readValue(json, List.class);
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }
}
