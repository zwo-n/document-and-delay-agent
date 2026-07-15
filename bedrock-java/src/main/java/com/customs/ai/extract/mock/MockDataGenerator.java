package com.customs.ai.extract.mock;

import com.customs.ai.extract.core.JsonSupport;
import com.customs.ai.extract.schema.DocSchema;
import com.customs.ai.extract.schema.FieldSchema;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 실제 AWS 호출 없이 스키마에 맞는 더미 JSON을 생성하는 유틸.
 *
 * <p>Python extractor.py의 {@code _mock_value_for_field()} / {@code _mock_data_for_schema()}
 * (목적 A, schemas.py 기준) 및 {@code _mock_value_for_template_field()} /
 * {@code _mock_data_for_template_fields()} (목적 C, templates/*.json 기준)를 옮긴 것이다.
 */
public final class MockDataGenerator {

    private MockDataGenerator() {
    }

    // -----------------------------------------------------------------
    // 목적 A: schemas.py DocSchema 기준 mock 데이터
    // -----------------------------------------------------------------

    public static ObjectNode mockDataForSchema(DocSchema schema, int index) {
        ObjectNode node = JsonSupport.NODES.objectNode();
        for (Map.Entry<String, FieldSchema> entry : schema.entrySet()) {
            node.set(entry.getKey(), mockValueForField(entry.getKey(), entry.getValue(), index));
        }
        return node;
    }

    private static JsonNode mockValueForField(String fieldName, FieldSchema spec, int index) {
        String fieldType = spec.getType();

        if ("number".equals(fieldType)) {
            double value = round2(ThreadLocalRandom.current().nextDouble(1, 1000));
            return JsonSupport.NODES.numberNode(value);
        }

        if ("array".equals(fieldType)) {
            DocSchema itemSchema = spec.getItemSchema();
            int itemCount = ThreadLocalRandom.current().nextInt(1, 4);
            ArrayNode array = JsonSupport.NODES.arrayNode();
            if (itemSchema != null) {
                for (int i = 0; i < itemCount; i++) {
                    array.add(mockDataForSchema(itemSchema, i));
                }
            }
            return array;
        }

        if ("object".equals(fieldType)) {
            return JsonSupport.NODES.objectNode();
        }

        // string (기본값)
        if (fieldName.contains("date")) {
            return JsonSupport.NODES.textNode("2026-01-15");
        }
        if (fieldName.equals("document_number") || fieldName.equals("invoice_number")
                || fieldName.equals("packing_list_number") || fieldName.equals("declaration_number")) {
            return JsonSupport.NODES.textNode(String.format("TEST-%03d", index + 1));
        }
        return JsonSupport.NODES.textNode("MOCK-" + fieldName.toUpperCase() + "-" + (index + 1));
    }

    // -----------------------------------------------------------------
    // 목적 C: templates/*.json 필드 배열(JsonNode) 기준 mock 데이터
    // -----------------------------------------------------------------

    public static ObjectNode mockDataForTemplateFields(JsonNode fields, int index) {
        ObjectNode node = JsonSupport.NODES.objectNode();
        if (fields == null || !fields.isArray()) {
            return node;
        }
        int i = 0;
        Iterator<JsonNode> it = fields.elements();
        while (it.hasNext()) {
            JsonNode field = it.next();
            String fieldKey = field.path("field_key").asText("field_" + i);
            node.set(fieldKey, mockValueForTemplateField(field, index));
            i++;
        }
        return node;
    }

    private static JsonNode mockValueForTemplateField(JsonNode field, int index) {
        String dataType = field.path("data_type").asText("string");
        String fieldKey = field.path("field_key").asText("field");

        if ("number".equals(dataType)) {
            double value = round2(ThreadLocalRandom.current().nextDouble(1, 1000));
            return JsonSupport.NODES.numberNode(value);
        }

        if ("date".equals(dataType)) {
            return JsonSupport.NODES.textNode("2026-01-15");
        }

        if ("array".equals(dataType)) {
            JsonNode nestedFields = field.get("fields");
            int itemCount = ThreadLocalRandom.current().nextInt(1, 4);
            ArrayNode array = JsonSupport.NODES.arrayNode();
            for (int i = 0; i < itemCount; i++) {
                array.add(mockDataForTemplateFields(nestedFields, i));
            }
            return array;
        }

        return JsonSupport.NODES.textNode("MOCK-" + fieldKey.toUpperCase() + "-" + (index + 1));
    }

    private static double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
