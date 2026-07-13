package com.customs.ai.provider;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.*;

/**
 * HSK 코드별 관련법령 데이터 제공자.
 * hsk_2583_related_laws.json + law_required_documents.json을 로드하여
 * HS코드 기반으로 관련법령과 필요서류를 조회.
 */
@Component
public class HskRelatedLawsProvider {

    private static final Logger log = LoggerFactory.getLogger(HskRelatedLawsProvider.class);

    private Map<String, HskLawEntry> exactIndex = new HashMap<>();
    private Map<String, List<HskLawEntry>> prefixIndex = new HashMap<>();
    private Map<String, LawDocumentInfo> importLawDocs = new HashMap<>();
    private Map<String, LawDocumentInfo> exportLawDocs = new HashMap<>();

    @PostConstruct
    public void init() {
        loadHskRelatedLaws();
        loadLawRequiredDocuments();
    }

    private void loadHskRelatedLaws() {
        try {
            ClassPathResource resource = new ClassPathResource("data/hsk_2583_related_laws.json");
            InputStream is = resource.getInputStream();
            ObjectMapper mapper = new ObjectMapper();
            List<Map<String, Object>> rawList = mapper.readValue(is, new TypeReference<>() {});

            for (Map<String, Object> raw : rawList) {
                String hsCode = ((String) raw.getOrDefault("hsCode", "")).trim();
                String nameKr = ((String) raw.getOrDefault("nameKr", "")).trim();
                @SuppressWarnings("unchecked")
                List<String> relatedLaws = (List<String>) raw.getOrDefault("relatedLaws", Collections.emptyList());
                boolean hasRequirement = (Boolean) raw.getOrDefault("hasRequirement", false);

                if (hsCode.isEmpty()) continue;

                HskLawEntry entry = new HskLawEntry(hsCode, nameKr, relatedLaws, hasRequirement);
                exactIndex.put(hsCode, entry);
                String normalized = hsCode.replaceAll("[^0-9]", "");
                if (!normalized.equals(hsCode)) {
                    exactIndex.put(normalized, entry);
                }

                String prefix = normalized.length() >= 6 ? normalized.substring(0, 6) : normalized;
                prefixIndex.computeIfAbsent(prefix, k -> new ArrayList<>()).add(entry);
            }

            log.info("HSK 관련법령 데이터 로드 완료: 총 {}건", exactIndex.size() / 2);
        } catch (Exception e) {
            log.error("HSK 관련법령 데이터 로드 실패", e);
        }
    }

    @SuppressWarnings("unchecked")
    private void loadLawRequiredDocuments() {
        try {
            ClassPathResource resource = new ClassPathResource("data/law_required_documents.json");
            InputStream is = resource.getInputStream();
            ObjectMapper mapper = new ObjectMapper();
            Map<String, Map<String, Map<String, Object>>> data = mapper.readValue(is, new TypeReference<>() {});

            Map<String, Map<String, Object>> importData = data.getOrDefault("수입", Collections.emptyMap());
            for (Map.Entry<String, Map<String, Object>> entry : importData.entrySet()) {
                String lawName = entry.getKey();
                Map<String, Object> info = entry.getValue();
                importLawDocs.put(lawName, new LawDocumentInfo(
                        (String) info.getOrDefault("description", ""),
                        (List<String>) info.getOrDefault("requiredDocuments", Collections.emptyList()),
                        (String) info.getOrDefault("authority", "")
                ));
            }

            Map<String, Map<String, Object>> exportData = data.getOrDefault("수출", Collections.emptyMap());
            for (Map.Entry<String, Map<String, Object>> entry : exportData.entrySet()) {
                String lawName = entry.getKey();
                Map<String, Object> info = entry.getValue();
                exportLawDocs.put(lawName, new LawDocumentInfo(
                        (String) info.getOrDefault("description", ""),
                        (List<String>) info.getOrDefault("requiredDocuments", Collections.emptyList()),
                        (String) info.getOrDefault("authority", "")
                ));
            }

            log.info("법령별 필요서류 데이터 로드 완료: 수입 {}건, 수출 {}건",
                    importLawDocs.size(), exportLawDocs.size());
        } catch (Exception e) {
            log.error("법령별 필요서류 데이터 로드 실패", e);
        }
    }

    public Optional<HskLawEntry> findByHsCode(String hsCode) {
        if (hsCode == null || hsCode.isBlank()) return Optional.empty();

        String normalized = hsCode.trim().replaceAll("[^0-9]", "");

        HskLawEntry exact = exactIndex.get(hsCode.trim());
        if (exact != null) return Optional.of(exact);
        exact = exactIndex.get(normalized);
        if (exact != null) return Optional.of(exact);

        if (normalized.length() >= 6) {
            String prefix6 = normalized.substring(0, 6);
            List<HskLawEntry> candidates = prefixIndex.getOrDefault(prefix6, Collections.emptyList());
            if (!candidates.isEmpty()) {
                return candidates.stream()
                        .filter(HskLawEntry::hasRequirement)
                        .findFirst()
                        .or(() -> candidates.stream().findFirst());
            }
        }

        if (normalized.length() >= 4) {
            String prefix4 = normalized.substring(0, 4);
            return prefixIndex.entrySet().stream()
                    .filter(e -> e.getKey().startsWith(prefix4))
                    .flatMap(e -> e.getValue().stream())
                    .filter(HskLawEntry::hasRequirement)
                    .findFirst();
        }

        return Optional.empty();
    }

    public List<RequiredDocumentResult> getRequiredDocuments(String hsCode, boolean isImport) {
        Optional<HskLawEntry> entryOpt = findByHsCode(hsCode);
        if (entryOpt.isEmpty() || !entryOpt.get().hasRequirement()) {
            return Collections.emptyList();
        }

        HskLawEntry entry = entryOpt.get();
        Map<String, LawDocumentInfo> primaryLawDocs = isImport ? importLawDocs : exportLawDocs;
        Map<String, LawDocumentInfo> secondaryLawDocs = isImport ? exportLawDocs : importLawDocs;

        List<RequiredDocumentResult> results = new ArrayList<>();
        for (String lawName : entry.relatedLaws()) {
            LawDocumentInfo docInfo = primaryLawDocs.get(lawName);
            if (docInfo != null) {
                results.add(new RequiredDocumentResult(lawName, docInfo.description(), docInfo.requiredDocuments(), docInfo.authority()));
            } else {
                docInfo = secondaryLawDocs.get(lawName);
                if (docInfo != null) {
                    results.add(new RequiredDocumentResult(lawName, docInfo.description(), docInfo.requiredDocuments(), docInfo.authority()));
                }
            }
        }

        return results;
    }

    public boolean isRequirementTarget(String hsCode) {
        return findByHsCode(hsCode).map(HskLawEntry::hasRequirement).orElse(false);
    }

    public List<String> getRelatedLawNames(String hsCode) {
        return findByHsCode(hsCode).map(HskLawEntry::relatedLaws).orElse(Collections.emptyList());
    }

    public record HskLawEntry(String hsCode, String nameKr, List<String> relatedLaws, boolean hasRequirement) {}
    public record LawDocumentInfo(String description, List<String> requiredDocuments, String authority) {}
    public record RequiredDocumentResult(String lawName, String description, List<String> requiredDocuments, String authority) {}
}
