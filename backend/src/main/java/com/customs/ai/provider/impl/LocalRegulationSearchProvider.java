package com.customs.ai.provider.impl;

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
 */
@Component
public class LocalRegulationSearchProvider implements RegulationSearchProvider {

    private static final Logger log = LoggerFactory.getLogger(LocalRegulationSearchProvider.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private List<Map<String, Object>> regulations = new ArrayList<>();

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

        // 기본 필수 서류
        docs.add(createDoc("Commercial Invoice", true,
                "수출입 거래의 기본 필수 서류", "관세법 시행령"));
        docs.add(createDoc("Packing List", true,
                "포장 명세 확인을 위한 기본 서류", "관세법 시행령"));

        // 국가/품목별 추가 서류
        List<Map<String, Object>> regs = searchRegulations(importCountry, itemCategory, hsCode);
        Set<String> existingTypes = docs.stream()
                .map(d -> (String) d.get("document_type"))
                .collect(Collectors.toSet());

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

        // 원산지 증명서 (FTA 관련)
        List<String> ftaCountries = List.of("japan", "usa", "eu", "china", "vietnam", "australia", "일본");
        if (importCountry != null && ftaCountries.contains(importCountry.toLowerCase())) {
            if (!existingTypes.contains("Certificate of Origin")) {
                docs.add(createDoc("Certificate of Origin", true,
                        "FTA 적용 시 원산지 증명 필요 (" + exportCountry + "-" + importCountry + ")",
                        "한일 FTA / RCEP 협정"));
            }
        }

        return docs;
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
