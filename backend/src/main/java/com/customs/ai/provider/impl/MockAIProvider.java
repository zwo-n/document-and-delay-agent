package com.customs.ai.provider.impl;

import com.customs.ai.provider.AIProvider;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Mock AI Provider - 로컬 개발/데모용
 * 실제 배포 시 Amazon Bedrock Provider로 교체.
 */
@Component
@ConditionalOnProperty(name = "ai.provider", havingValue = "mock", matchIfMissing = true)
public class MockAIProvider implements AIProvider {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public String generateDocument(String documentType, Map<String, Object> context) {
        try {
            // 표기 방식(대소문자, 공백/언더스코어)에 관계없이 서류 유형을 인식
            String normalized = documentType == null ? "" : documentType.trim().toLowerCase();
            Map<String, Object> result;
            if (normalized.contains("commercial") || normalized.contains("invoice") || normalized.contains("송장")) {
                result = generateCommercialInvoice(context);
            } else if (normalized.contains("packing") || normalized.contains("포장")) {
                result = generatePackingList(context);
            } else if (normalized.contains("origin") || normalized.contains("원산지")) {
                result = generateCertificateOfOrigin(context);
            } else {
                result = generateGenericDocument(documentType, context);
            }
            return objectMapper.writeValueAsString(result);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    @Override
    public Map<String, Object> analyzeDocument(String documentContent, List<String> rules) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "analyzed");
        result.put("issues_found", rules.size());
        result.put("details", "Mock analysis completed");
        return result;
    }

    @Override
    public String generateSuggestion(Map<String, Object> issue) {
        Map<String, String> suggestions = new HashMap<>();
        suggestions.put("missing_origin", "원산지 정보를 입력해주세요. 수출 건의 originCountry 필드에 제조국가를 기재합니다.");
        suggestions.put("quantity_mismatch", "Invoice와 Packing List의 수량을 일치시켜주세요. 기준 문서를 선택하여 통일합니다.");
        suggestions.put("missing_item_name", "품목명을 입력해주세요. HS Code에 맞는 정확한 품목명을 기재합니다.");
        suggestions.put("missing_hs_code", "HS Code를 입력해주세요. 품목 분류에 맞는 코드를 조회하여 기재합니다.");
        suggestions.put("cosmetics_additional_docs", "화장품 수출의 경우 성분표, 제조증명서, 라벨링 자료가 필요할 수 있습니다.");
        suggestions.put("missing_price", "가격 정보를 입력해주세요. 총 거래 금액과 통화를 기재합니다.");
        suggestions.put("missing_importer", "수입자 정보를 입력해주세요. 수입자명, 주소, 연락처를 기재합니다.");

        String issueType = (String) issue.getOrDefault("issue_type", "");
        return suggestions.getOrDefault(issueType, "해당 문제(" + issueType + ")를 확인하고 수정해주세요.");
    }

    @Override
    public String generateReportSummary(Map<String, Object> caseData, List<Map<String, Object>> issues) {
        long highCount = issues.stream().filter(i -> "high".equals(i.get("severity"))).count();
        long mediumCount = issues.stream().filter(i -> "medium".equals(i.get("severity"))).count();
        long lowCount = issues.stream().filter(i -> "low".equals(i.get("severity"))).count();

        String title = (String) caseData.getOrDefault("title", "");
        String exportCountry = (String) caseData.getOrDefault("export_country", "");
        String importCountry = (String) caseData.getOrDefault("import_country", "");

        return String.format(
                "수출 건 '%s' (%s → %s) 검토 결과: 총 %d건의 이슈 발견 (높음: %d, 중간: %d, 낮음: %d). %s",
                title, exportCountry, importCountry,
                issues.size(), highCount, mediumCount, lowCount,
                highCount > 0 ? "제출 전 수정이 필요합니다." : "경미한 사항 확인 후 제출 가능합니다."
        );
    }

    private Map<String, Object> generateCommercialInvoice(Map<String, Object> ctx) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("document_type", "Commercial Invoice");
        result.put("invoice_number", "INV-" + ctx.getOrDefault("case_id", "001"));
        result.put("date", ctx.getOrDefault("created_at", "2026-01-01"));
        result.put("exporter", ctx.getOrDefault("exporter_info", new HashMap<>()));
        result.put("importer", ctx.getOrDefault("importer_info", new HashMap<>()));
        result.put("item_name", ctx.getOrDefault("item_name", ""));
        result.put("hs_code", ctx.getOrDefault("hs_code", ""));
        result.put("product_description", ctx.getOrDefault("product_description", ""));
        result.put("quantity", ctx.getOrDefault("quantity", 0));
        result.put("unit", ctx.getOrDefault("unit", ""));

        double totalPrice = toDouble(ctx.getOrDefault("total_price", 0));
        int quantity = toInt(ctx.getOrDefault("quantity", 1));
        double unitPrice = quantity > 0 ? Math.round(totalPrice / quantity * 100.0) / 100.0 : 0;

        result.put("unit_price", unitPrice);
        result.put("total_price", totalPrice);
        result.put("currency", ctx.getOrDefault("currency", "USD"));
        result.put("origin_country", ctx.getOrDefault("origin_country", ""));
        result.put("transport_mode", ctx.getOrDefault("transport_mode", ""));
        result.put("departure_port", ctx.getOrDefault("departure_port", ""));
        result.put("arrival_port", ctx.getOrDefault("arrival_port", ""));
        result.put("terms", "FOB");
        return result;
    }

    private Map<String, Object> generatePackingList(Map<String, Object> ctx) {
        int quantity = toInt(ctx.getOrDefault("quantity", 0));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("document_type", "Packing List");
        result.put("packing_list_number", "PL-" + ctx.getOrDefault("case_id", "001"));
        result.put("date", ctx.getOrDefault("created_at", "2026-01-01"));
        result.put("exporter", ctx.getOrDefault("exporter_info", new HashMap<>()));
        result.put("importer", ctx.getOrDefault("importer_info", new HashMap<>()));
        result.put("item_name", ctx.getOrDefault("item_name", ""));
        result.put("quantity", quantity);
        result.put("unit", ctx.getOrDefault("unit", ""));
        result.put("net_weight_kg", Math.round(quantity * 0.5 * 100.0) / 100.0);
        result.put("gross_weight_kg", Math.round(quantity * 0.6 * 100.0) / 100.0);
        result.put("number_of_packages", Math.max(1, quantity / 10));
        result.put("package_type", "Carton Box");
        result.put("dimensions", "40x30x30 cm");
        return result;
    }

    private Map<String, Object> generateCertificateOfOrigin(Map<String, Object> ctx) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("document_type", "Certificate of Origin");
        result.put("certificate_number", "CO-" + ctx.getOrDefault("case_id", "001"));
        result.put("date", ctx.getOrDefault("created_at", "2026-01-01"));
        result.put("exporter", ctx.getOrDefault("exporter_info", new HashMap<>()));
        result.put("importer", ctx.getOrDefault("importer_info", new HashMap<>()));
        result.put("item_name", ctx.getOrDefault("item_name", ""));
        result.put("hs_code", ctx.getOrDefault("hs_code", ""));
        result.put("origin_country", ctx.getOrDefault("origin_country", ""));
        result.put("quantity", ctx.getOrDefault("quantity", 0));
        result.put("unit", ctx.getOrDefault("unit", ""));
        return result;
    }

    private Map<String, Object> generateGenericDocument(String documentType, Map<String, Object> ctx) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("document_type", documentType);
        result.put("date", ctx.getOrDefault("created_at", "2026-01-01"));
        result.put("exporter", ctx.getOrDefault("exporter_info", new HashMap<>()));
        result.put("importer", ctx.getOrDefault("importer_info", new HashMap<>()));
        result.put("item_name", ctx.getOrDefault("item_name", ""));
        result.put("hs_code", ctx.getOrDefault("hs_code", ""));
        result.put("note", "이 서류 유형은 아직 전용 템플릿이 없어 기본 정보로 초안이 생성되었습니다. 직접 내용을 보완해주세요.");
        return result;
    }

    private double toDouble(Object value) {
        if (value instanceof Number) return ((Number) value).doubleValue();
        try { return Double.parseDouble(value.toString()); } catch (Exception e) { return 0; }
    }

    private int toInt(Object value) {
        if (value instanceof Number) return ((Number) value).intValue();
        try { return Integer.parseInt(value.toString()); } catch (Exception e) { return 0; }
    }
}
