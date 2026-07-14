package com.customs.ai.provider.impl;

import com.customs.ai.provider.HskRelatedLawsProvider;
import com.customs.ai.provider.HskRelatedLawsProvider.RequiredDocumentResult;
import com.customs.ai.provider.RegulationSearchProvider;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Local Regulation Search Provider - 로컬 JSON 기반 검색
 * 실제 배포 시 Amazon Bedrock Knowledge Base + OpenSearch Serverless로 교체.
 *
 * 서류 추천 로직:
 * 1) 기본 필수 서류 (Commercial Invoice, Packing List)
 * 2) HskRelatedLawsProvider를 통한 HS코드 기반 법령 필요서류 (세관장확인 대상)
 * 3) 국가/품목별 규정 JSON에서 추가 서류
 * 4) FTA 원산지 증명서
 */
@Component
public class LocalRegulationSearchProvider implements RegulationSearchProvider {

    private static final Logger log = LoggerFactory.getLogger(LocalRegulationSearchProvider.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HskRelatedLawsProvider hskRelatedLawsProvider;
    private List<Map<String, Object>> regulations = new ArrayList<>();

    public LocalRegulationSearchProvider(HskRelatedLawsProvider hskRelatedLawsProvider) {
        this.hskRelatedLawsProvider = hskRelatedLawsProvider;
    }

    @PostConstruct
    public void init() {
        loadRegulations();
    }

    private void loadRegulations() {
        try {
            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
            Resource[] resources = resolver.getResources("classpath:data/regulations/*.json");
            for (Resource resource : resources) {
                try (InputStream is = resource.getInputStream()) {
                    Object data = objectMapper.readValue(is, Object.class);
                    if (data instanceof List) {
                        regulations.addAll((List<Map<String, Object>>) data);
                    } else if (data instanceof Map) {
                        regulations.add((Map<String, Object>) data);
                    }
                }
            }
            log.info("Loaded {} regulation entries", regulations.size());
        } catch (Exception e) {
            log.warn("Failed to load regulations: {}", e.getMessage());
        }
    }

    @Override
    public List<Map<String, Object>> searchRegulations(String importCountry, String itemCategory, String hsCode) {
        String hsPrefix = (hsCode != null && hsCode.length() >= 4) ? hsCode.substring(0, 4) : "";

        List<Map<String, Object>> results = new ArrayList<>();
        for (Map<String, Object> reg : regulations) {
            int score = 0;
            String country = (String) reg.getOrDefault("country", "");
            if (country.equalsIgnoreCase(importCountry)) {
                score += 3;
            }
            if (itemCategory != null && !itemCategory.isEmpty()) {
                String regCategory = (String) reg.getOrDefault("item_category", "");
                if (regCategory.toLowerCase().contains(itemCategory.toLowerCase())) {
                    score += 2;
                }
            }
            if (!hsPrefix.isEmpty()) {
                String regHsPrefix = (String) reg.getOrDefault("hs_code_prefix", "");
                if (regHsPrefix.startsWith(hsPrefix)) {
                    score += 2;
                }
            }
            if (score > 0) {
                Map<String, Object> entry = new LinkedHashMap<>(reg);
                entry.put("_relevance_score", score);
                results.add(entry);
            }
        }

        results.sort((a, b) -> Integer.compare(
                (int) b.getOrDefault("_relevance_score", 0),
                (int) a.getOrDefault("_relevance_score", 0)));
        return results;
    }

    @Override
    public List<Map<String, Object>> getRequiredDocuments(String exportCountry, String importCountry, String itemCategory, String hsCode) {
        List<Map<String, Object>> docs = new ArrayList<>();

        // 1) 기본 필수 서류
        docs.add(createDoc("Commercial Invoice", true,
                "수출입 거래의 기본 필수 서류", "관세법 시행령"));
        docs.add(createDoc("Packing List", true,
                "포장 명세 확인을 위한 기본 서류", "관세법 시행령"));

        Set<String> existingTypes = docs.stream()
                .map(d -> (String) d.get("document_type"))
                .collect(Collectors.toSet());

        // 2) HskRelatedLawsProvider: HS코드 기반 법령 필요서류 (세관장확인 대상)
        if (hsCode != null && !hsCode.isBlank()) {
            boolean isImport = isImportDirection(exportCountry);
            List<RequiredDocumentResult> lawResults = hskRelatedLawsProvider.getRequiredDocuments(hsCode, isImport);
            for (RequiredDocumentResult result : lawResults) {
                for (String docName : result.requiredDocuments()) {
                    if (!existingTypes.contains(docName)) {
                        existingTypes.add(docName);
                        String reason = String.format("세관장확인 필요서류 (%s, %s)",
                                result.lawName(), result.authority());
                        docs.add(createDoc(docName, true, reason, result.lawName()));
                    }
                }
            }
            if (!lawResults.isEmpty()) {
                log.info("HS Code {} → 법령 기반 필요서류 {}건 추가 (법령: {})",
                        hsCode, lawResults.stream().mapToInt(r -> r.requiredDocuments().size()).sum(),
                        lawResults.stream().map(RequiredDocumentResult::lawName).collect(Collectors.joining(", ")));
            }
        }

        // 3) 국가/품목별 규정 JSON에서 추가 서류 (국가+품목 모두 매칭되어야 포함)
        List<Map<String, Object>> regs = searchRegulationsStrict(importCountry, itemCategory, hsCode);
        for (Map<String, Object> reg : regs) {
            Object additionalDocs = reg.get("required_documents");
            if (additionalDocs instanceof List) {
                for (Object docObj : (List<?>) additionalDocs) {
                    String docType = docObj.toString();
                    if (!existingTypes.contains(docType)) {
                        existingTypes.add(docType);
                        String reason = (String) reg.getOrDefault("reason",
                                importCountry + " 수입 규정에 따른 필수 서류");
                        String source = (String) reg.getOrDefault("source", "");
                        docs.add(createDoc(docType, true, reason, source));
                    }
                }
            }
        }

        // 4) 원산지 증명서 (FTA 관련)
        List<String> ftaCountries = List.of("japan", "usa", "eu", "china", "vietnam", "australia",
                "일본", "미국", "중국");
        if (importCountry != null && ftaCountries.contains(importCountry.toLowerCase())) {
            if (!existingTypes.contains("Certificate of Origin") && !existingTypes.contains("원산지증명서")) {
                docs.add(createDoc("Certificate of Origin", true,
                        "FTA 적용 시 원산지 증명 필요 (" + exportCountry + "-" + importCountry + ")",
                        "FTA / RCEP 협정"));
            }
        }

        log.info("서류 추천 완료: 수출국={}, HS={}, 수입국={}, 품목={} → 총 {}건",
                exportCountry, hsCode, importCountry, itemCategory, docs.size());
        return docs;
    }

    /**
     * 수출국이 한국이면 수출 방향(isImport=false), 한국이 아니면 수입 방향(isImport=true)
     */
    private boolean isImportDirection(String exportCountry) {
        if (exportCountry == null) return true;
        String lower = exportCountry.toLowerCase();
        return !lower.equals("korea") && !lower.equals("한국") && !lower.equals("kr");
    }

    /**
     * 서류 추천 전용 검색 — 국가 + (품목 또는 HS코드) 둘 다 매칭되어야 포함.
     * "일반" 카테고리는 해당 국가 공통 규정으로 항상 포함.
     */
    private List<Map<String, Object>> searchRegulationsStrict(String importCountry, String itemCategory, String hsCode) {
        String hsPrefix = (hsCode != null && hsCode.length() >= 4) ? hsCode.substring(0, 4) : "";

        List<Map<String, Object>> results = new ArrayList<>();
        for (Map<String, Object> reg : regulations) {
            String country = (String) reg.getOrDefault("country", "");
            String regCategory = (String) reg.getOrDefault("item_category", "");
            String regHsPrefix = (String) reg.getOrDefault("hs_code_prefix", "");

            // 국가 매칭 필수
            if (!country.equalsIgnoreCase(importCountry)) {
                continue;
            }

            // "일반" 카테고리는 해당 국가 공통이므로 포함
            if (regCategory.equals("일반")) {
                results.add(reg);
                continue;
            }

            // 품목 매칭 체크
            boolean categoryMatch = false;
            if (itemCategory != null && !itemCategory.isEmpty()) {
                categoryMatch = regCategory.toLowerCase().contains(itemCategory.toLowerCase())
                        || itemCategory.toLowerCase().contains(regCategory.toLowerCase());
            }

            // HS코드 prefix 매칭 체크
            boolean hsMatch = false;
            if (!hsPrefix.isEmpty() && !regHsPrefix.isEmpty()) {
                hsMatch = hsPrefix.startsWith(regHsPrefix) || regHsPrefix.startsWith(hsPrefix);
            }

            // 품목 또는 HS코드 중 하나라도 매칭되면 포함
            if (categoryMatch || hsMatch) {
                results.add(reg);
            }
        }
        return results;
    }

    private Map<String, Object> createDoc(String documentType, boolean required, String reason, String regulationReference) {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("document_type", documentType);
        doc.put("required", required);
        doc.put("reason", reason);
        doc.put("regulation_reference", regulationReference);
        return doc;
    }
}
