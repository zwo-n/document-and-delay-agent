package com.customs.ai.extract.core;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 모델 응답 텍스트에서 JSON 객체를 추출해 파싱하는 유틸.
 *
 * <p>Python extractor.py의 {@code _extract_json()}에 대응한다. 모델이
 * 코드블록({@code ```json ... ```})으로 감싸서 응답하는 경우를 방어적으로 처리한다.
 */
public final class JsonExtractor {

    private static final Pattern FENCE_PATTERN =
            Pattern.compile("```(?:json)?\\s*(.*?)\\s*```", Pattern.DOTALL);

    private JsonExtractor() {
    }

    /**
     * 텍스트에서 JSON 객체를 파싱한다. 파싱 불가능하면
     * {@link JsonProcessingException}을 그대로 던진다 (Python의 json.JSONDecodeError에 대응).
     */
    public static JsonNode extractJson(String text) throws JsonProcessingException {
        String cleaned = text.strip();

        Matcher fenceMatch = FENCE_PATTERN.matcher(cleaned);
        if (fenceMatch.find()) {
            cleaned = fenceMatch.group(1).strip();
        }

        if (!cleaned.startsWith("{")) {
            int braceStart = cleaned.indexOf('{');
            int braceEnd = cleaned.lastIndexOf('}');
            if (braceStart != -1 && braceEnd != -1 && braceEnd > braceStart) {
                cleaned = cleaned.substring(braceStart, braceEnd + 1);
            }
        }

        return JsonSupport.MAPPER.readTree(cleaned);
    }
}
