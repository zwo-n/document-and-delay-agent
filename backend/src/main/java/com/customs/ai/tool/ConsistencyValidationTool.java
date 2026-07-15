package com.customs.ai.tool;

import com.customs.ai.agent.PromptTemplate;
import com.customs.ai.aws.BedrockConverseClient;
import com.customs.ai.dto.agent.CrossValidationDto;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Document Agent Tool: 문서 간 정합성 검증 (Cross Document Validation).
 *
 * <p>Commercial Invoice, Packing List, Certificate of Origin 등 여러 문서가
 * 함께 있을 때, 회사명/주소/제품명/수량/총액/원산지/HS Code/날짜/송장번호를
 * 상호 대조하여 불일치가 있는 문서와 필드를 표 형태로 찾아낸다.
 */
@Component
public class ConsistencyValidationTool {

    private static final Logger log = LoggerFactory.getLogger(ConsistencyValidationTool.class);

    private final BedrockConverseClient bedrockClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ConsistencyValidationTool(BedrockConverseClient bedrockClient) {
        this.bedrockClient = bedrockClient;
    }

    /**
     * @param documentContentsByType 문서 종류 -> 문서 내용(텍스트/JSON 문자열). 2개 이상이어야 의미가 있다.
     */
    public CrossValidationDto compare(Map<String, String> documentContentsByType) {
        if (documentContentsByType == null || documentContentsByType.size() < 2) {
            log.warn("[ConsistencyValidationTool] 비교할 문서가 2개 미만이라 실행하지 않습니다 (문서 수={})",
                    documentContentsByType == null ? 0 : documentContentsByType.size());
            return CrossValidationDto.builder()
                    .comparedDocuments(new ArrayList<>(documentContentsByType == null ? List.of() : documentContentsByType.keySet()))
                    .rows(List.of())
                    .hasMismatch(false)
                    .build();
        }

        String prompt = PromptTemplate.crossDocumentValidation(documentContentsByType);
        log.info("[ConsistencyValidationTool] 문서 간 정합성 검증 요청 (대상 문서: {})", documentContentsByType.keySet());

        String response = bedrockClient.converse(prompt);
        return parseResult(new ArrayList<>(documentContentsByType.keySet()), response);
    }

    @SuppressWarnings("unchecked")
    private CrossValidationDto parseResult(List<String> comparedDocuments, String response) {
        try {
            String json = extractJsonObject(response);
            Map<String, Object> parsed = objectMapper.readValue(json, new TypeReference<>() {});
            List<Map<String, Object>> rawRows = (List<Map<String, Object>>) parsed.getOrDefault("rows", List.of());

            List<CrossValidationDto.FieldComparisonRow> rows = new ArrayList<>();
            boolean hasMismatch = false;

            for (Map<String, Object> raw : rawRows) {
                boolean matched = Boolean.TRUE.equals(raw.get("matched"));
                if (!matched) hasMismatch = true;

                Map<String, String> values = new LinkedHashMap<>();
                Object rawValues = raw.get("valuesByDocument");
                if (rawValues instanceof Map<?, ?> map) {
                    map.forEach((k, v) -> values.put(String.valueOf(k), String.valueOf(v)));
                }

                rows.add(CrossValidationDto.FieldComparisonRow.builder()
                        .field(String.valueOf(raw.getOrDefault("field", "")))
                        .valuesByDocument(values)
                        .matched(matched)
                        .note(String.valueOf(raw.getOrDefault("note", "")))
                        .build());
            }

            return CrossValidationDto.builder()
                    .comparedDocuments(comparedDocuments)
                    .rows(rows)
                    .hasMismatch(hasMismatch)
                    .build();
        } catch (Exception e) {
            log.warn("[ConsistencyValidationTool] 응답 파싱 실패: {}", e.getMessage());
            return CrossValidationDto.builder()
                    .comparedDocuments(comparedDocuments)
                    .rows(List.of())
                    .hasMismatch(false)
                    .build();
        }
    }

    private String extractJsonObject(String response) {
        int start = response.indexOf('{');
        int end = response.lastIndexOf('}');
        if (start < 0 || end < 0 || end < start) {
            throw new IllegalArgumentException("응답에서 JSON 객체를 찾을 수 없습니다.");
        }
        return response.substring(start, end + 1);
    }

    // ============================================================
    // 정답지(Step1 입력값) 기반 코드 대조 - LLM 호출 없음
    // ============================================================

    /**
     * 개념(field label) -> 이 개념에 대응할 만한 문서 JSON의 key 후보 목록.
     * key는 {@link #normalizeKey}로 정규화한 뒤 비교하므로, 대소문자/언더스코어/공백/하이픈
     * 차이는 자동으로 흡수된다. 문서 타입마다 LLM이 만든 JSON의 필드명이 제각각이라
     * (예: hs_code / HS Code / 세번부호 / hscode) 개념 하나에 여러 후보를 등록해둔다.
     */
    private static final Map<String, List<String>> FIELD_ALIASES = Map.of(
            "HS Code", List.of("hs_code", "hscode", "세번부호", "hs코드"),
            "품목명", List.of("item_name", "product_name", "description", "description_of_goods",
                    "goods_description", "item_description", "품명", "제품명"),
            "수량", List.of("quantity", "수량"),
            "총액", List.of("total_price", "total_value", "total_amount", "totalvalue", "총금액", "총 금액"),
            "통화", List.of("currency", "통화"),
            "원산지", List.of("origin_country", "country_of_origin", "원산지", "원산지국")
    );

    /**
     * Step1에서 사용자가 실제로 입력한 값(answerKey, 개념명 -&gt; 정답 값)을 기준으로,
     * 각 문서의 JSON(documentJsonByType, 문서종류 -&gt; 구조화된 필드 Map)에서 대응하는
     * 값을 재귀적으로 찾아 정답과 얼마나 일치하는지 비교한다.
     *
     * <p>기존 {@link #compare} (LLM에게 문서 텍스트 전체를 다시 읽혀 서로 비교시키는 방식)는
     * 문서 개수가 늘어나면 프롬프트가 모델 입력 토큰 제한을 넘어 실패하는 문제가 있었고,
     * "문서끼리 서로 비교"라 어느 쪽이 틀렸는지 판단하기도 애매했다. 이 메서드는 LLM 호출이
     * 전혀 없어 문서가 몇 개든 실패하지 않고, "실제 입력값과 얼마나 일치하는가"라는 명확한
     * 기준으로 판단한다.
     */
    public CrossValidationDto compareWithAnswerKey(Map<String, String> answerKey,
                                                     Map<String, Map<String, Object>> documentJsonByType) {
        List<String> comparedDocuments = new ArrayList<>(documentJsonByType.keySet());

        if (answerKey.isEmpty() || documentJsonByType.isEmpty()) {
            log.info("[ConsistencyValidationTool] 정답지 또는 비교 대상 문서가 없어 코드 기반 대조를 건너뜁니다 (정답지 {}건, 문서 {}건)",
                    answerKey.size(), documentJsonByType.size());
            return CrossValidationDto.builder()
                    .comparedDocuments(comparedDocuments)
                    .rows(List.of())
                    .hasMismatch(false)
                    .build();
        }

        log.info("[ConsistencyValidationTool] 정답지 기반 코드 대조 시작 (정답지 항목: {}, 대상 문서: {})",
                answerKey.keySet(), comparedDocuments);

        List<CrossValidationDto.FieldComparisonRow> rows = new ArrayList<>();
        boolean hasMismatch = false;

        for (Map.Entry<String, String> entry : answerKey.entrySet()) {
            String label = entry.getKey();
            String expected = entry.getValue();
            List<String> aliases = FIELD_ALIASES.get(label);
            if (aliases == null || expected == null || expected.isBlank()) continue;

            Set<String> normalizedAliases = aliases.stream().map(this::normalizeKey).collect(java.util.stream.Collectors.toSet());

            Map<String, String> valuesByDocument = new LinkedHashMap<>();
            valuesByDocument.put("정답(입력값)", expected);

            boolean allMatch = true;
            for (Map.Entry<String, Map<String, Object>> docEntry : documentJsonByType.entrySet()) {
                String docType = docEntry.getKey();
                String found = findValueRecursive(docEntry.getValue(), normalizedAliases);
                if (found == null) {
                    valuesByDocument.put(docType, "(없음)");
                    allMatch = false;
                } else {
                    valuesByDocument.put(docType, found);
                    if (!valuesMatch(label, expected, found)) {
                        allMatch = false;
                    }
                }
            }

            if (!allMatch) hasMismatch = true;

            rows.add(CrossValidationDto.FieldComparisonRow.builder()
                    .field(label)
                    .valuesByDocument(valuesByDocument)
                    .matched(allMatch)
                    .note(allMatch ? "" : String.format("입력한 정답 값('%s')과 일치하지 않거나 값이 누락된 문서가 있습니다.", expected))
                    .build());
        }

        log.info("[ConsistencyValidationTool] 정답지 기반 코드 대조 완료: {}개 항목 비교, 불일치 여부={}", rows.size(), hasMismatch);

        return CrossValidationDto.builder()
                .comparedDocuments(comparedDocuments)
                .rows(rows)
                .hasMismatch(hasMismatch)
                .build();
    }

    /** key 문자열을 소문자화하고 공백/언더스코어/하이픈을 제거해 정규화한다 (한글은 그대로 둔다). */
    private String normalizeKey(String key) {
        if (key == null) return "";
        return key.toLowerCase().replaceAll("[\\s_\\-]+", "");
    }

    /** value가 문서를 표현하기 위한 스칼라(문자열/숫자/불리언)인지 확인한다. */
    private boolean isScalar(Object value) {
        return value instanceof String || value instanceof Number || value instanceof Boolean;
    }

    /**
     * 문서 JSON(Map/List가 임의로 중첩된 구조)을 재귀적으로 순회하며, key가 normalizedAliases에
     * 속하는 첫 번째 스칼라 값을 찾아 문자열로 반환한다. 없으면 null.
     */
    @SuppressWarnings("unchecked")
    private String findValueRecursive(Object node, Set<String> normalizedAliases) {
        if (node instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (normalizedAliases.contains(normalizeKey(String.valueOf(e.getKey())))) {
                    Object v = e.getValue();
                    if (isScalar(v)) {
                        String s = String.valueOf(v);
                        if (!s.isBlank()) return s;
                    }
                }
            }
            for (Object v : map.values()) {
                if (v instanceof Map || v instanceof List) {
                    String found = findValueRecursive(v, normalizedAliases);
                    if (found != null) return found;
                }
            }
            return null;
        }
        if (node instanceof List<?> list) {
            for (Object item : list) {
                String found = findValueRecursive(item, normalizedAliases);
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * 개념(label)에 따라 숫자/HS Code/영문표기 가능 문자열 각각에 맞는 방식으로 정답 값과 문서 값을 비교한다.
     *
     * <p>품목명/원산지는 문서 종류에 따라 한글("한국", "화장품(립스틱)")과 영문
     * ("Korea (the Republic of)", "Lipstick")을 섞어 쓰는 게 정상이라, 완전 일치 대신
     * 한쪽이 다른 쪽 핵심 단어를 포함하는지까지 넓게 봐서 오탐(false positive)을 줄인다.
     * 완전히 다른 값(예: 원산지가 실제로 다른 나라)은 여전히 불일치로 잡힌다.
     */
    private boolean valuesMatch(String label, String expected, String actual) {
        switch (label) {
            case "수량":
            case "총액":
                return numbersMatch(expected, actual);
            case "HS Code":
                return stripNonAlphanumeric(expected).equalsIgnoreCase(stripNonAlphanumeric(actual));
            case "품목명":
            case "원산지":
                return looseTextMatch(expected, actual);
            default:
                return expected.trim().equalsIgnoreCase(actual.trim());
        }
    }

    /**
     * 완전 일치, 부분 포함(대소문자 무시), 국가명 별칭(한국/Korea 등) 중 하나라도 성립하면 일치로 본다.
     */
    private boolean looseTextMatch(String expected, String actual) {
        String e = expected.trim();
        String a = actual.trim();
        if (e.equalsIgnoreCase(a)) return true;
        if (a.toLowerCase().contains(e.toLowerCase()) || e.toLowerCase().contains(a.toLowerCase())) return true;
        return sameCountryAlias(e, a);
    }

    private static final Map<String, List<String>> COUNTRY_ALIASES = Map.of(
            "한국", List.of("korea", "republic of korea", "south korea", "kr"),
            "일본", List.of("japan", "jp"),
            "중국", List.of("china", "cn"),
            "미국", List.of("usa", "united states", "us")
    );

    private boolean sameCountryAlias(String a, String b) {
        for (Map.Entry<String, List<String>> entry : COUNTRY_ALIASES.entrySet()) {
            boolean aIsThis = a.equals(entry.getKey()) || entry.getValue().stream().anyMatch(alias -> a.toLowerCase().contains(alias));
            boolean bIsThis = b.equals(entry.getKey()) || entry.getValue().stream().anyMatch(alias -> b.toLowerCase().contains(alias));
            if (aIsThis && bIsThis) return true;
        }
        return false;
    }

    private boolean numbersMatch(String expected, String actual) {
        try {
            double e = Double.parseDouble(expected.replaceAll("[^0-9.\\-]", ""));
            double a = Double.parseDouble(actual.replaceAll("[^0-9.\\-]", ""));
            return Math.abs(e - a) < 0.01;
        } catch (NumberFormatException ex) {
            return expected.trim().equalsIgnoreCase(actual.trim());
        }
    }

    private String stripNonAlphanumeric(String s) {
        return s.replaceAll("[^0-9a-zA-Z가-힣]", "");
    }
}
