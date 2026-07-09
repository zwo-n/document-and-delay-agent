package com.customs.ai.service;

import com.customs.ai.entity.ExportCase;
import com.customs.ai.entity.GeneratedDocument;
import com.customs.ai.entity.ValidationIssue;
import com.customs.ai.provider.AIProvider;
import com.customs.ai.repository.ExportCaseRepository;
import com.customs.ai.repository.GeneratedDocumentRepository;
import com.customs.ai.repository.ValidationIssueRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class ValidationService {

    private final AIProvider aiProvider;
    private final ValidationIssueRepository issueRepository;
    private final GeneratedDocumentRepository documentRepository;
    private final ExportCaseRepository caseRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ValidationService(AIProvider aiProvider,
                             ValidationIssueRepository issueRepository,
                             GeneratedDocumentRepository documentRepository,
                             ExportCaseRepository caseRepository) {
        this.aiProvider = aiProvider;
        this.issueRepository = issueRepository;
        this.documentRepository = documentRepository;
        this.caseRepository = caseRepository;
    }

    @Transactional
    public List<ValidationIssue> validate(ExportCase exportCase) {
        // 기존 미해결 이슈 삭제
        issueRepository.deleteByExportCaseIdAndResolved(exportCase.getId(), false);

        List<Map<String, Object>> issues = new ArrayList<>();

        // 1. 기본 정보 검증
        issues.addAll(validateBasicInfo(exportCase));

        // 2. 서류 간 교차 검증
        List<GeneratedDocument> documents = documentRepository.findByExportCaseId(exportCase.getId());
        issues.addAll(validateCrossDocuments(exportCase, documents));

        // 3. 국가/품목별 규제 검증
        issues.addAll(validateRegulations(exportCase));

        // DB 저장
        List<ValidationIssue> savedIssues = new ArrayList<>();
        for (Map<String, Object> issueData : issues) {
            ValidationIssue issue = ValidationIssue.builder()
                    .exportCaseId(exportCase.getId())
                    .severity((String) issueData.get("severity"))
                    .issueType((String) issueData.get("issue_type"))
                    .message((String) issueData.get("message"))
                    .evidence((String) issueData.get("evidence"))
                    .suggestion((String) issueData.get("suggestion"))
                    .autoFixable((Boolean) issueData.getOrDefault("auto_fixable", false))
                    .resolved(false)
                    .build();
            savedIssues.add(issueRepository.save(issue));
        }

        // 상태 업데이트
        boolean hasHigh = issues.stream().anyMatch(i -> "high".equals(i.get("severity")));
        if (hasHigh) {
            exportCase.setStatus("needs_correction");
        } else {
            exportCase.setStatus("review_completed");
        }
        caseRepository.save(exportCase);

        return savedIssues;
    }

    public List<ValidationIssue> getIssues(Long caseId) {
        return issueRepository.findByExportCaseId(caseId);
    }

    @Transactional
    public Optional<ValidationIssue> applyFix(Long issueId) {
        return issueRepository.findById(issueId).map(issue -> {
            if (Boolean.TRUE.equals(issue.getAutoFixable())) {
                issue.setResolved(true);
                return issueRepository.save(issue);
            }
            return issue;
        });
    }

    private List<Map<String, Object>> validateBasicInfo(ExportCase c) {
        List<Map<String, Object>> issues = new ArrayList<>();

        if (c.getOriginCountry() == null || c.getOriginCountry().isEmpty()) {
            issues.add(createIssue("high", "missing_origin",
                    "원산지 정보가 누락되었습니다.",
                    "ExportCase.origin_country 필드가 비어있음",
                    "원산지(제조국) 정보를 입력해주세요.", false));
        }

        if (c.getItemName() == null || c.getItemName().isEmpty()) {
            issues.add(createIssue("high", "missing_item_name",
                    "품목명이 누락되었습니다.",
                    "ExportCase.item_name 필드가 비어있음",
                    "수출 품목명을 정확히 입력해주세요.", false));
        }

        if (c.getHsCode() == null || c.getHsCode().isEmpty()) {
            issues.add(createIssue("high", "missing_hs_code",
                    "HS Code가 누락되었습니다.",
                    "ExportCase.hs_code 필드가 비어있음",
                    "품목에 맞는 HS Code를 조회하여 입력해주세요.", false));
        }

        if (c.getTotalPrice() == null || c.getTotalPrice() <= 0) {
            issues.add(createIssue("high", "missing_price",
                    "가격 정보가 누락되거나 0입니다.",
                    "total_price = " + c.getTotalPrice(),
                    "총 거래 금액을 입력해주세요.", false));
        }

        if (c.getImporterInfo() == null || c.getImporterInfo().isEmpty()) {
            issues.add(createIssue("medium", "missing_importer",
                    "수입자 정보가 누락되었습니다.",
                    "ExportCase.importer_info 필드가 비어있음",
                    "수입자명, 주소, 연락처를 입력해주세요.", false));
        }

        return issues;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> validateCrossDocuments(ExportCase c, List<GeneratedDocument> documents) {
        List<Map<String, Object>> issues = new ArrayList<>();

        Map<String, Object> invoice = null;
        Map<String, Object> packingList = null;

        for (GeneratedDocument doc : documents) {
            try {
                if ("commercial_invoice".equals(doc.getDocumentType())) {
                    invoice = objectMapper.readValue(doc.getContent(), Map.class);
                } else if ("packing_list".equals(doc.getDocumentType())) {
                    packingList = objectMapper.readValue(doc.getContent(), Map.class);
                }
            } catch (Exception ignored) {}
        }

        if (invoice != null && packingList != null) {
            int invQty = toInt(invoice.get("quantity"));
            int plQty = toInt(packingList.get("quantity"));
            if (invQty != plQty && invQty > 0 && plQty > 0) {
                issues.add(createIssue("high", "quantity_mismatch",
                        String.format("Commercial Invoice와 Packing List의 수량이 불일치합니다. (Invoice: %d, Packing List: %d)", invQty, plQty),
                        String.format("Invoice quantity=%d, Packing List quantity=%d", invQty, plQty),
                        "기준 문서를 선택하여 수량을 일치시켜주세요.", true));
            }

            String invItem = (String) invoice.getOrDefault("item_name", "");
            String plItem = (String) packingList.getOrDefault("item_name", "");
            if (!invItem.isEmpty() && !plItem.isEmpty() && !invItem.equalsIgnoreCase(plItem)) {
                issues.add(createIssue("medium", "item_name_mismatch",
                        String.format("서류 간 품목명이 다릅니다. (Invoice: %s, Packing List: %s)", invItem, plItem),
                        String.format("Invoice item_name='%s', Packing List item_name='%s'", invItem, plItem),
                        "품목명을 통일해주세요.", true));
            }
        }

        return issues;
    }

    private List<Map<String, Object>> validateRegulations(ExportCase c) {
        List<Map<String, Object>> issues = new ArrayList<>();

        List<String> cosmeticKeywords = List.of("cosmetic", "cream", "lotion", "화장품", "크림", "로션", "serum", "moisturizer");
        String itemText = ((c.getItemName() != null ? c.getItemName() : "") + " " +
                (c.getProductDescription() != null ? c.getProductDescription() : "")).toLowerCase();

        boolean isCosmetic = cosmeticKeywords.stream().anyMatch(itemText::contains);
        String importCountry = c.getImportCountry() != null ? c.getImportCountry().toLowerCase() : "";
        boolean isJapan = importCountry.equals("japan") || importCountry.equals("일본") || importCountry.equals("jp");

        if (isCosmetic && isJapan) {
            issues.add(createIssue("medium", "cosmetics_additional_docs",
                    "일본으로 화장품 수출 시 성분표, 제조증명서, 라벨링 자료가 필요할 수 있습니다.",
                    "수입국: " + c.getImportCountry() + ", 품목: " + c.getItemName(),
                    "일본 화장품 수입 규정에 따라 제품 성분 목록, 제조자 정보, 라벨링 정보를 준비해주세요.", false));
        }

        if (c.getHsCode() != null && !c.getHsCode().isEmpty() && c.getItemName() != null) {
            if (isCosmetic && !c.getHsCode().startsWith("33")) {
                issues.add(createIssue("medium", "hs_code_mismatch",
                        String.format("품목이 화장품으로 보이나 HS Code(%s)가 33류가 아닙니다. 확인이 필요합니다.", c.getHsCode()),
                        String.format("item_name='%s', hs_code='%s'", c.getItemName(), c.getHsCode()),
                        "HS Code가 품목과 일치하는지 확인해주세요. 화장품류는 보통 3303~3307에 해당합니다.", false));
            }
        }

        return issues;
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
        return issue;
    }

    private int toInt(Object value) {
        if (value == null) return 0;
        if (value instanceof Number) return ((Number) value).intValue();
        try { return Integer.parseInt(value.toString()); } catch (Exception e) { return 0; }
    }
}
