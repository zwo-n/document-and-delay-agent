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
 * HS Code 데이터 제공자.
 * 앱 시작 시 hs_codes.json을 로드하여 4자리 prefix 기준 HashMap으로 인덱싱.
 * 검증 시 빠른 조회를 위해 사용.
 */
@Component
public class HsCodeDataProvider {

    private static final Logger log = LoggerFactory.getLogger(HsCodeDataProvider.class);

    private List<HsCodeEntry> allEntries = new ArrayList<>();
    private Map<String, List<HsCodeEntry>> prefixIndex = new HashMap<>();
    private Map<String, HsCodeEntry> exactIndex = new HashMap<>();

    @PostConstruct
    public void init() {
        try {
            ClassPathResource resource = new ClassPathResource("data/hs_codes.json");
            InputStream is = resource.getInputStream();
            ObjectMapper mapper = new ObjectMapper();
            List<Map<String, String>> rawList = mapper.readValue(is, new TypeReference<>() {});

            for (Map<String, String> raw : rawList) {
                String code = raw.getOrDefault("hsCode", "").trim();
                String nameKr = raw.getOrDefault("nameKr", "").trim();
                String nameEn = raw.getOrDefault("nameEn", "").trim();

                if (code.isEmpty()) continue;

                HsCodeEntry entry = new HsCodeEntry(code, nameKr, nameEn);
                allEntries.add(entry);
                exactIndex.put(code, entry);

                String prefix = code.length() >= 4 ? code.substring(0, 4) : code;
                prefixIndex.computeIfAbsent(prefix, k -> new ArrayList<>()).add(entry);
            }

            log.info("HS Code 데이터 로드 완료: 총 {}건, prefix 그룹 {}개", allEntries.size(), prefixIndex.size());
        } catch (Exception e) {
            log.error("HS Code 데이터 로드 실패", e);
        }
    }

    public Optional<HsCodeEntry> findByExactCode(String hsCode) {
        if (hsCode == null) return Optional.empty();
        return Optional.ofNullable(exactIndex.get(hsCode.trim()));
    }

    public List<HsCodeEntry> findByPrefix(String prefix) {
        if (prefix == null || prefix.length() < 4) return Collections.emptyList();
        String key = prefix.substring(0, 4);
        return prefixIndex.getOrDefault(key, Collections.emptyList());
    }

    public List<String> getCategoryNames(String hsCode) {
        List<HsCodeEntry> entries = findByPrefix(hsCode);
        Set<String> names = new LinkedHashSet<>();
        for (HsCodeEntry e : entries) {
            if (!e.nameKr().isEmpty() && !"기타".equals(e.nameKr())) {
                names.add(e.nameKr());
                if (names.size() >= 20) break;
            }
        }
        return new ArrayList<>(names);
    }

    public boolean isValidCode(String hsCode) {
        if (hsCode == null || hsCode.trim().isEmpty()) return false;
        String code = hsCode.trim();
        if (exactIndex.containsKey(code)) return true;
        if (code.length() >= 4) {
            return prefixIndex.containsKey(code.substring(0, 4));
        }
        return false;
    }

    public int getTotalCount() {
        return allEntries.size();
    }

    public record HsCodeEntry(String hsCode, String nameKr, String nameEn) {}
}
