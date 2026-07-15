package com.customs.ai.extract.validate;

import com.customs.ai.extract.schema.DocSchema;
import com.customs.ai.extract.schema.FieldSchema;
import com.customs.ai.extract.schema.Schemas;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 추출된 JSON 데이터가 스키마의 필수 필드를 모두 채웠는지 검증하는 유틸.
 *
 * <p>Python bedrock/validator.py를 그대로 옮긴 것이다. DocumentExtractor가 반환하는
 * {@code ExtractionResult}의 데이터(JsonNode)를 그대로 넣어 사용할 수 있고,
 * Mock 모드로 생성한 더미 데이터로도 곧바로 테스트할 수 있다.
 */
public final class ExtractionValidator {

    private ExtractionValidator() {
    }

    /** null, 빈 문자열, 빈 배열/객체를 "값이 없음"으로 취급한다. */
    private static boolean isEmpty(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return true;
        }
        if (value.isTextual() && value.asText().strip().isEmpty()) {
            return true;
        }
        if ((value.isArray() || value.isObject()) && value.size() == 0) {
            return true;
        }
        return false;
    }

    /**
     * 스키마의 required 필드 중 data에서 비어있거나 없는 필드의 경로 목록을 반환한다.
     *
     * <p>array 타입 필드는 최소 1개 항목이 있는지, 그리고 각 항목 내부의 필수 필드도
     * 재귀적으로 검사한다. (경로 예: "items[0].quantity")
     */
    public static List<String> findMissingFields(JsonNode data, DocSchema schema, String prefix) {
        List<String> missing = new ArrayList<>();

        for (Map.Entry<String, FieldSchema> entry : schema.entrySet()) {
            String fieldName = entry.getKey();
            FieldSchema spec = entry.getValue();
            String path = prefix + fieldName;
            JsonNode value = (data != null && data.isObject()) ? data.get(fieldName) : null;

            if (spec.isRequired() && isEmpty(value)) {
                missing.add(path);
                continue;
            }

            String fieldType = spec.getType();
            if ("array".equals(fieldType) && spec.getItemSchema() != null
                    && value != null && value.isArray()) {
                for (int idx = 0; idx < value.size(); idx++) {
                    JsonNode item = value.get(idx);
                    if (item == null || !item.isObject()) {
                        continue;
                    }
                    missing.addAll(findMissingFields(item, spec.getItemSchema(), path + "[" + idx + "]."));
                }
            }
        }

        return missing;
    }

    /** doc_type에 해당하는 스키마 기준으로 data를 검증한다. */
    public static ValidationResult validateExtraction(String docType, JsonNode data) {
        DocSchema schema = Schemas.getSchema(docType);

        if (data == null || data.isNull()) {
            List<String> schemaRequired = new ArrayList<>();
            for (Map.Entry<String, FieldSchema> entry : schema.entrySet()) {
                if (entry.getValue().isRequired()) {
                    schemaRequired.add(entry.getKey());
                }
            }
            return new ValidationResult(docType, false, schemaRequired);
        }

        List<String> missingFields = findMissingFields(data, schema, "");
        return new ValidationResult(docType, missingFields.isEmpty(), missingFields);
    }
}
