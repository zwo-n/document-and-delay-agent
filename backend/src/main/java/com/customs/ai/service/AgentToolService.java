package com.customs.ai.service;

import com.customs.ai.dto.agent.CrossValidationDto;
import com.customs.ai.dto.agent.GeneratedDocumentDto;
import com.customs.ai.dto.agent.ValidationIssueDto;
import com.customs.ai.dto.agenttools.AgentToolDtos.*;
import com.customs.ai.event.AgentEventPublisher;
import com.customs.ai.model.Project;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.repository.ProjectRepository;
import com.customs.ai.tool.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.nio.file.Files;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Action Group adapter({@link com.customs.ai.controller.AgentToolsController})의 실제 실행 로직.
 *
 * <p>여기서 새 비즈니스 로직을 만들지 않는다. 모든 메서드는 기존 Tool 클래스
 * (KnowledgeSearchTool/OCRTool/ValidationTool/ConsistencyValidationTool/GenerateDocumentTool/
 * PythonDocumentGeneratorTool/StorageTool)와 DocumentService를 그대로 호출하는 얇은 위임이다.
 * {@link com.customs.ai.agent.LegacyExportWorkflowOrchestrator}가 Java 코드로 고정된 순서로
 * 호출하던 것과 동일한 호출들을, Bedrock Agent가 스스로 판단한 순서로 하나씩 호출할 수 있게
 * REST 경계로 노출하는 역할만 한다.
 */
@Service
public class AgentToolService {

    private static final Logger log = LoggerFactory.getLogger(AgentToolService.class);

    private final ProjectRepository projectRepository;
    private final DocumentService documentService;
    private final KnowledgeSearchTool knowledgeSearchTool;
    private final OCRTool ocrTool;
    private final ValidationTool validationTool;
    private final ConsistencyValidationTool consistencyValidationTool;
    private final GenerateDocumentTool generateDocumentTool;
    private final PythonDocumentGeneratorTool pythonGeneratorTool;
    private final DocxToPdfConverter docxToPdfConverter;
    private final StorageTool storageTool;
    private final S3StorageService s3StorageService;
    private final AgentEventPublisher events;

    public AgentToolService(ProjectRepository projectRepository,
                             DocumentService documentService,
                             KnowledgeSearchTool knowledgeSearchTool,
                             OCRTool ocrTool,
                             ValidationTool validationTool,
                             ConsistencyValidationTool consistencyValidationTool,
                             GenerateDocumentTool generateDocumentTool,
                             PythonDocumentGeneratorTool pythonGeneratorTool,
                             DocxToPdfConverter docxToPdfConverter,
                             StorageTool storageTool,
                             S3StorageService s3StorageService,
                             AgentEventPublisher events) {
        this.projectRepository = projectRepository;
        this.documentService = documentService;
        this.knowledgeSearchTool = knowledgeSearchTool;
        this.ocrTool = ocrTool;
        this.validationTool = validationTool;
        this.consistencyValidationTool = consistencyValidationTool;
        this.generateDocumentTool = generateDocumentTool;
        this.pythonGeneratorTool = pythonGeneratorTool;
        this.docxToPdfConverter = docxToPdfConverter;
        this.storageTool = storageTool;
        this.s3StorageService = s3StorageService;
        this.events = events;
    }

    // ============================================================
    // load_project_context
    // ============================================================

    public LoadProjectContextResponse loadProjectContext(LoadProjectContextRequest req) {
        Project project = getProjectOrThrow(req.getProjectId());
        List<ProjectDocument> docs = documentService.getDocuments(req.getProjectId());

        Map<String, String> docStatus = new LinkedHashMap<>();
        List<LoadProjectContextResponse.DocumentInfo> documentFiles = new ArrayList<>();
        for (ProjectDocument doc : docs) {
            if (ProjectDocument.GENERAL_DOCUMENT_TYPE.equals(doc.getDocumentType())) continue;
            docStatus.put(doc.getDocumentType(), doc.getStatus() != null ? doc.getStatus() : "NONE");
            documentFiles.add(LoadProjectContextResponse.DocumentInfo.builder()
                    .documentType(doc.getDocumentType())
                    .status(doc.getStatus() != null ? doc.getStatus() : "NONE")
                    .source(doc.getSource())
                    .s3Key(doc.getS3Key())
                    .fileName(doc.getFileName())
                    .contentType(doc.getFileType())
                    .needsOcr(doc.getS3Key() != null && (doc.getOcrResult() == null || doc.getOcrResult().isBlank()))
                    .build());
        }

        return LoadProjectContextResponse.builder()
                .projectId(project.getProjectId())
                .title(project.getTitle())
                .exportCountry(project.getExportCountry())
                .importCountry(project.getCountry())
                .itemName(project.getItem())
                .hsCode(project.getHsCode())
                .quantity(project.getQuantity())
                .totalPrice(project.getTotalPrice())
                .currency(project.getCurrency())
                .originCountry(project.getOriginCountry())
                .documents(docStatus)
                .documentFiles(documentFiles)
                .build();
    }

    /** 사용자 재검토 입력을 저장한다. 생성 문서는 기존 생성 내용을, 업로드 문서는 OCR 텍스트를 갱신한다. */
    public void updateDocumentContent(String projectId, String documentType, String newContent) {
        ProjectDocument doc = documentService.getDocuments(projectId).stream()
                .filter(d -> d.getDocumentType().equals(documentType))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "수정할 문서를 찾을 수 없습니다: " + documentType));
        if (doc.getGeneratedS3Key() != null) {
            documentService.updateGeneratedContent(projectId, documentType, newContent);
            return;
        }
        storageTool.saveOcrResult(projectId, documentType, doc.getFileName(), doc.getFileType(),
                doc.getS3Key(), newContent);
    }

    // ============================================================
    // search_required_documents
    // ============================================================

    public SearchRequiredDocumentsResponse searchRequiredDocuments(SearchRequiredDocumentsRequest req) {
        Project project = getProjectOrThrow(req.getProjectId());

        events.toolStarted(req.getProjectId(), ToolName.KNOWLEDGE_SEARCH.name(), "필요 서류 목록 조회",
                String.format("%s / %s 규정을 기반으로 필요 서류 목록을 조회합니다.", project.getCountry(), project.getItem()));

        List<ProjectDocument> recommended = documentService.recommendDocuments(project);
        List<ProjectDocument> uploaded = documentService.getDocuments(req.getProjectId()).stream()
                .filter(d -> d.getS3Key() != null || d.getGeneratedS3Key() != null)
                .toList();
        Set<String> uploadedTypes = uploaded.stream()
                .map(d -> normalize(d.getDocumentType()))
                .collect(Collectors.toSet());

        List<SearchRequiredDocumentsResponse.RequiredDocument> requiredDocs = recommended.stream()
                .map(d -> SearchRequiredDocumentsResponse.RequiredDocument.builder()
                        .documentType(d.getDocumentType())
                        .required(Boolean.TRUE.equals(d.getRequired()))
                        .reason(d.getReason())
                        .build())
                .toList();

        List<String> missing = recommended.stream()
                .filter(d -> Boolean.TRUE.equals(d.getRequired()))
                .map(ProjectDocument::getDocumentType)
                .filter(type -> !uploadedTypes.contains(normalize(type)))
                .toList();

        events.toolCompleted(req.getProjectId(), ToolName.KNOWLEDGE_SEARCH.name(), "필요 서류 목록 조회",
                String.format("필요 서류 %d건 중 누락 %d건 확인했습니다.", recommended.size(), missing.size()));

        return SearchRequiredDocumentsResponse.builder()
                .requiredDocuments(requiredDocs)
                .alreadyProvidedDocumentTypes(uploaded.stream().map(ProjectDocument::getDocumentType).toList())
                .missingRequiredDocumentTypes(missing)
                .build();
    }

    // ============================================================
    // ocr_document
    // ============================================================

    public OcrDocumentResponse ocrDocument(OcrDocumentRequest req) {
        getProjectOrThrow(req.getProjectId());

        events.toolStarted(req.getProjectId(), ToolName.OCR.name(), req.getDocumentType(),
                String.format("'%s' 문서 타입 판단 및 OCR 수행 중", req.getDocumentType()));

        byte[] content = s3StorageService.download(req.getS3Key());
        OCRTool.OcrResult result = ocrTool.extractText(req.getFileName(), req.getContentType(), content);

        storageTool.saveOcrResult(req.getProjectId(), req.getDocumentType(), req.getFileName(),
                req.getContentType(), req.getS3Key(), result.text());

        events.toolCompleted(req.getProjectId(), ToolName.OCR.name(), req.getDocumentType(),
                String.format("'%s' 처리 완료 (%s, OCR 사용: %s)", req.getDocumentType(), result.kind(), result.usedOcr()));

        String text = result.text() != null ? result.text() : "";
        String preview = text.length() > 2000 ? text.substring(0, 2000) + "...(생략)" : text;

        return OcrDocumentResponse.builder()
                .documentType(req.getDocumentType())
                .usedOcr(result.usedOcr())
                .documentKind(result.kind().name())
                .extractedTextPreview(preview)
                .extractedTextLength(text.length())
                .build();
    }

    // ============================================================
    // generate_missing_document
    // ============================================================

    public GenerateMissingDocumentResponse generateMissingDocument(GenerateMissingDocumentRequest req) {
        Project project = getProjectOrThrow(req.getProjectId());
        String docType = req.getDocumentType();

        events.toolStarted(req.getProjectId(), "GENERATE_DOCUMENT", docType, String.format("'%s' 자동 생성 중", docType));

        try {
            if (pythonGeneratorTool.supports(docType)) {
                return generateViaPython(req.getProjectId(), project, docType);
            }
            return generateViaLlm(req.getProjectId(), project, docType);
        } catch (Exception e) {
            log.error("[AgentToolService] '{}' 문서 생성 실패", docType, e);
            events.warning(req.getProjectId(), String.format("'%s' 자동 생성에 실패했습니다: %s", docType, e.getMessage()));
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "문서 생성 중 오류가 발생했습니다: " + e.getMessage());
        }
    }

    private GenerateMissingDocumentResponse generateViaPython(String projectId, Project project, String docType) throws Exception {
        return generateViaPython(projectId, project, docType, Map.of());
    }

    public void regeneratePythonDocument(String projectId, String docType, Map<String, String> fieldOverrides) {
        Project project = getProjectOrThrow(projectId);
        if (!pythonGeneratorTool.supports(docType)) {
            throw new IllegalArgumentException("DOCX 서식 생성기가 지원하지 않는 문서 타입입니다: " + docType);
        }
        try {
            Map<String, String> accumulatedOverrides =
                    documentService.mergeFieldOverrides(projectId, docType, fieldOverrides);
            generateViaPython(projectId, project, docType, accumulatedOverrides);
        } catch (Exception e) {
            throw new RuntimeException("DOCX 문서 수정 반영 중 오류가 발생했습니다: " + e.getMessage(), e);
        }
    }

    private GenerateMissingDocumentResponse generateViaPython(String projectId, Project project, String docType,
                                                               Map<String, String> fieldOverrides) throws Exception {
        Map<String, Object> context = buildExportContext(project);
        PythonDocumentGeneratorTool.PythonGenerationResult result = fieldOverrides.isEmpty()
                ? pythonGeneratorTool.generate(docType, context)
                : pythonGeneratorTool.generate(docType, context, fieldOverrides);

        if (!result.requiredFieldIssues().isEmpty()) {
            storageTool.saveValidationResult(projectId, docType, result.requiredFieldIssues());
        }

        byte[] docxBytes = Files.readAllBytes(result.localDocxPath());
        byte[] pdfBytes = docxToPdfConverter.convertToPdf(result.localDocxPath())
                .map(path -> {
                    try {
                        return Files.readAllBytes(path);
                    } catch (java.io.IOException e) {
                        return null;
                    }
                }).orElse(null);

        GeneratedDocumentDto saved = storageTool.saveGeneratedFile(projectId, result.document(), docxBytes, pdfBytes);
        try {
            Files.deleteIfExists(result.localDocxPath());
        } catch (java.io.IOException ignored) {}

        events.toolCompleted(projectId, "GENERATE_DOCUMENT", docType,
                String.format("'%s' 생성 완료 (PDF 변환: %s)", docType, pdfBytes != null ? "성공" : "건너뜀"));

        return GenerateMissingDocumentResponse.builder()
                .documentType(docType)
                .generatedViaPython(true)
                .generatedS3Key(saved.getS3Key())
                .pdfAvailable(pdfBytes != null)
                .requiredFieldIssues(result.requiredFieldIssues())
                .build();
    }

    private GenerateMissingDocumentResponse generateViaLlm(String projectId, Project project, String docType) {
        List<String> refs = knowledgeSearchTool.searchForGeneration(
                project.getExportCountry(), project.getCountry(), project.getItem(), project.getHsCode(), docType);
        Map<String, Object> context = buildExportContext(project);
        GeneratedDocumentDto dto = generateDocumentTool.generate(docType, context, refs);
        dto = storageTool.saveGeneratedDocument(projectId, dto);

        events.toolCompleted(projectId, "GENERATE_DOCUMENT", docType, String.format("'%s' 생성 완료", docType));

        return GenerateMissingDocumentResponse.builder()
                .documentType(docType)
                .generatedViaPython(false)
                .generatedS3Key(dto.getS3Key())
                .pdfAvailable(false)
                .requiredFieldIssues(List.of())
                .build();
    }

    // ============================================================
    // validate_project
    // ============================================================

    public ValidateProjectResponse validateProject(ValidateProjectRequest req) {
        Project project = getProjectOrThrow(req.getProjectId());

        events.toolStarted(req.getProjectId(), ToolName.VALIDATION.name(), "프로젝트 전체 규칙기반 검토",
                "HS Code 유효성, 세관장확인 법령상 필수서류, 문서 간 대조, 규정 원문 검토를 수행합니다.");

        List<ValidationIssueDto> issues = validationTool.validateProject(project);
        long highCount = issues.stream().filter(i -> "high".equalsIgnoreCase(i.getSeverity())).count();

        events.toolCompleted(req.getProjectId(), ToolName.VALIDATION.name(), "프로젝트 전체 규칙기반 검토",
                String.format("이슈 %d건 발견 (높음 %d건)", issues.size(), highCount));

        return ValidateProjectResponse.builder()
                .issues(issues)
                .highSeverityCount((int) highCount)
                .build();
    }

    // ============================================================
    // validate_document
    // ============================================================

    public ValidateDocumentResponse validateDocument(ValidateDocumentRequest req) {
        Project project = getProjectOrThrow(req.getProjectId());
        String docType = req.getDocumentType();

        Optional<ProjectDocument> docOpt = documentService.getDocuments(req.getProjectId()).stream()
                .filter(d -> d.getDocumentType().equals(docType))
                .findFirst();
        if (docOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "문서를 찾을 수 없습니다: " + docType);
        }
        String content = resolveContent(docOpt.get());
        if (content == null || content.isBlank()) {
            return ValidateDocumentResponse.builder().documentType(docType).issues(List.of()).savedToStorage(false).build();
        }

        events.toolStarted(req.getProjectId(), ToolName.VALIDATION.name(), docType, String.format("'%s' 검토 중", docType));

        List<String> refs = knowledgeSearchTool.searchForValidation(
                project.getExportCountry(), project.getCountry(), project.getItem(), project.getHsCode(), docType);
        List<ValidationIssueDto> issues = validationTool.validate(docType, content, refs);
        storageTool.saveValidationResult(req.getProjectId(), docType, issues);

        long warnCount = issues.stream().filter(i -> !"high".equalsIgnoreCase(i.getSeverity())).count();
        long errCount = issues.size() - warnCount;
        events.toolCompleted(req.getProjectId(), ToolName.VALIDATION.name(), docType,
                String.format("'%s' 검토 완료 (오류 %d건, 경고 %d건)", docType, errCount, warnCount));

        return ValidateDocumentResponse.builder()
                .documentType(docType)
                .issues(issues)
                .savedToStorage(true)
                .build();
    }

    // ============================================================
    // compare_documents
    // ============================================================

    public CompareDocumentsResponse compareDocuments(CompareDocumentsRequest req) {
        Project project = getProjectOrThrow(req.getProjectId());
        List<ProjectDocument> allDocs = documentService.getDocuments(req.getProjectId());

        Map<String, String> answerKey = buildAnswerKey(project);
        Map<String, Map<String, Object>> documentJsonByType = new LinkedHashMap<>();

        for (ProjectDocument doc : allDocs) {
            if (ProjectDocument.GENERAL_DOCUMENT_TYPE.equals(doc.getDocumentType())) continue;
            if (req.getDocumentTypes() != null && !req.getDocumentTypes().isEmpty()
                    && !req.getDocumentTypes().contains(doc.getDocumentType())) {
                continue;
            }
            Map<String, Object> json = resolveJson(doc);
            if (json != null && !json.isEmpty()) {
                documentJsonByType.put(doc.getDocumentType(), json);
            }
        }

        events.toolStarted(req.getProjectId(), ToolName.CONSISTENCY_VALIDATION.name(), "문서 간 일관성 검사",
                String.format("입력한 정답값을 기준으로 %s 문서를 대조합니다.", documentJsonByType.keySet()));

        CrossValidationDto result = consistencyValidationTool.compareWithAnswerKey(answerKey, documentJsonByType);

        events.toolCompleted(req.getProjectId(), ToolName.CONSISTENCY_VALIDATION.name(), "문서 간 일관성 검사",
                result.isHasMismatch() ? "불일치 항목이 발견되었습니다." : "모든 문서가 일치합니다.");

        return CompareDocumentsResponse.builder().crossValidation(result).build();
    }

    // ============================================================
    // save_validation_result
    // ============================================================

    public SaveValidationResultResponse saveValidationResult(SaveValidationResultRequest req) {
        getProjectOrThrow(req.getProjectId());
        storageTool.saveValidationResult(req.getProjectId(), req.getDocumentType(), req.getIssues());
        return SaveValidationResultResponse.builder()
                .saved(true)
                .issueCount(req.getIssues() != null ? req.getIssues().size() : 0)
                .build();
    }

    // ============================================================
    // 보조 메서드 (LegacyExportWorkflowOrchestrator와 동일한 로직 재사용)
    // ============================================================

    private Project getProjectOrThrow(String projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "프로젝트를 찾을 수 없습니다: " + projectId));
    }

    private String normalize(String documentType) {
        return documentType == null ? "" : documentType.trim().toLowerCase().replaceAll("[\\s_-]", "");
    }

    private String resolveContent(ProjectDocument doc) {
        if (doc.getOcrResult() != null && !doc.getOcrResult().isBlank()) {
            return doc.getOcrResult();
        }
        if (doc.getGeneratedS3Key() != null) {
            if (isBinaryGeneratedDocument(doc.getGeneratedS3Key())) {
                return null;
            }
            String raw = documentService.getGeneratedContent(doc);
            if (raw == null) return null;
            try {
                Map<String, Object> parsed = new com.fasterxml.jackson.databind.ObjectMapper()
                        .readValue(raw, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
                Object markdown = parsed.get("markdown");
                return markdown != null ? markdown.toString() : raw;
            } catch (Exception e) {
                return raw;
            }
        }
        return null;
    }

    private boolean isBinaryGeneratedDocument(String key) {
        String normalized = key.toLowerCase(java.util.Locale.ROOT);
        return normalized.endsWith(".docx") || normalized.endsWith(".pdf");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> resolveJson(ProjectDocument doc) {
        if (doc.getGeneratedS3Key() == null) return null;
        if (doc.getGeneratedS3Key().endsWith(".docx") || doc.getGeneratedS3Key().endsWith(".pdf")) return null;
        String raw = documentService.getGeneratedContent(doc);
        if (raw == null) return null;
        try {
            Map<String, Object> parsed = new com.fasterxml.jackson.databind.ObjectMapper()
                    .readValue(raw, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
            Object json = parsed.get("json");
            return json instanceof Map ? (Map<String, Object>) json : null;
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, String> buildAnswerKey(Project project) {
        Map<String, String> answerKey = new LinkedHashMap<>();
        putIfPresent(answerKey, "HS Code", project.getHsCode());
        putIfPresent(answerKey, "품목명", project.getItem());
        putIfPresent(answerKey, "수량", project.getQuantity() != null ? String.valueOf(project.getQuantity()) : null);
        putIfPresent(answerKey, "총액", project.getTotalPrice() != null ? String.valueOf(project.getTotalPrice()) : null);
        putIfPresent(answerKey, "통화", project.getCurrency());
        putIfPresent(answerKey, "원산지", project.getOriginCountry());
        return answerKey;
    }

    private void putIfPresent(Map<String, String> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, value);
        }
    }

    @SuppressWarnings("unchecked")
    private Object parseJsonOrRaw(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().readValue(json, Map.class);
        } catch (Exception e) {
            return json;
        }
    }

    private Map<String, Object> buildExportContext(Project project) {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("case_id", project.getProjectId());
        context.put("title", project.getTitle());
        context.put("export_country", project.getExportCountry());
        context.put("import_country", project.getCountry());
        context.put("item_name", project.getItem());
        context.put("hs_code", project.getHsCode());
        context.put("product_description", project.getProductDescription());
        context.put("quantity", project.getQuantity());
        context.put("unit", project.getUnit());
        context.put("total_price", project.getTotalPrice());
        context.put("currency", project.getCurrency());
        context.put("origin_country", project.getOriginCountry());
        context.put("transport_mode", project.getTransportMode());
        context.put("departure_port", project.getDeparturePort());
        context.put("arrival_port", project.getArrivalPort());
        context.put("exporter_info", parseJsonOrRaw(project.getExporterInfo()));
        context.put("importer_info", parseJsonOrRaw(project.getImporterInfo()));
        return context;
    }
}
