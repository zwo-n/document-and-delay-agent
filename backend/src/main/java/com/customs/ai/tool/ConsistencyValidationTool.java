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
}
