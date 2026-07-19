package com.customs.ai.tool;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * {@code templates/{docType}_template.json}의 field_key 구조를 읽어, Document Agent의
 * {@code exportContext}(Map, 국가/품목/HS Code/수출자·수입자 정보 등)를 Python
 * {@code generate_document.py}가 기대하는 {@code values} JSON 구조로 자동 변환하는 어댑터.
 *
 * <p>템플릿마다 필드 개수/이름이 다르므로, "이 필드는 이 필드다"를 하드코딩하지 않고
 * template.json에 선언된 field_key 목록을 순회하며 {@link #ALIAS_TABLE}로 유추 매칭한다.
 * 새 문서 타입이 추가돼도(= 새 template.json + 새 filler) 이 클래스는 수정할 필요가 없다.
 */
@Component
public class TemplateFieldMapper {

    private static final Logger log = LoggerFactory.getLogger(TemplateFieldMapper.class);

    /** field_key -> exportContext에서 값을 찾을 때 시도할 후보 키 목록 (우선순위 순). */
    private static final Map<String, List<String>> ALIAS_TABLE = buildAliasTable();

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Path templatesDir;

    public TemplateFieldMapper() {
        // 프로젝트 루트/templates 를 가리킨다. 백엔드(backend/)에서 실행되므로 한 단계 위로 올라간다.
        this.templatesDir = Path.of("..", "templates");
    }

    /** 결과: values(Python에 넘길 JSON) + 채우지 못한 필드 목록(필수 이슈 생성용). */
    public record MappingResult(Map<String, Object> values, List<UnfilledField> unfilledFields) {}

    public record UnfilledField(String fieldKey, String fieldName, String description) {}

    /**
     * @param docType templates/{docType}_template.json 의 docType (예: "simplified_export_declaration")
     */
    @SuppressWarnings("unchecked")
    public MappingResult mapToValues(String docType, Map<String, Object> exportContext) {
        Map<String, Object> templateSchema = loadTemplateSchema(docType);
        if (templateSchema == null) {
            throw new IllegalStateException("템플릿 스키마를 찾을 수 없습니다: " + docType);
        }

        List<Map<String, Object>> fields = (List<Map<String, Object>>) templateSchema.getOrDefault("fields", List.of());
        Map<String, Object> values = new LinkedHashMap<>();
        List<UnfilledField> unfilled = new ArrayList<>();

        for (Map<String, Object> field : fields) {
            mapField(field, exportContext, values, unfilled);
        }

        log.info("[TemplateFieldMapper] '{}' 매핑 완료: 채운 필드 {}건, 미채움 {}건",
                docType, values.size(), unfilled.size());
        return new MappingResult(values, unfilled);
    }

    /** 사용자가 재검토 화면에서 직접 입력한 서식 필드 값을 기본 매핑 결과보다 우선 적용한다. */
    @SuppressWarnings("unchecked")
    public MappingResult mapToValues(String docType, Map<String, Object> exportContext,
                                     Map<String, String> fieldOverrides) {
        MappingResult base = mapToValues(docType, exportContext);
        if (fieldOverrides == null || fieldOverrides.isEmpty()) return base;
        Map<String, Object> schema = loadTemplateSchema(docType);
        List<Map<String, Object>> fields = schema != null
                ? (List<Map<String, Object>>) schema.getOrDefault("fields", List.of()) : List.of();
        Map<String, Object> values = new LinkedHashMap<>(base.values());
        Set<String> overriddenKeys = new HashSet<>();
        for (Map.Entry<String, String> override : fieldOverrides.entrySet()) {
            applyOverride(fields, values, override.getKey(), override.getValue(), overriddenKeys);
        }
        return new MappingResult(values, base.unfilledFields().stream()
                .filter(field -> !overriddenKeys.contains(field.fieldKey())).toList());
    }

    @SuppressWarnings("unchecked")
    private boolean applyOverride(List<Map<String, Object>> fields, Map<String, Object> values,
                                  String requestedField, String value, Set<String> overriddenKeys) {
        String requested = normalizeField(requestedField);
        for (Map<String, Object> field : fields) {
            String key = String.valueOf(field.get("field_key"));
            String name = String.valueOf(field.getOrDefault("field_name", key));
            if (normalizeField(key).equals(requested) || normalizeField(name).equals(requested)) {
                values.put(key, value);
                overriddenKeys.add(key);
                return true;
            }
            List<Map<String, Object>> children = (List<Map<String, Object>>) field.getOrDefault("fields", List.of());
            if (!children.isEmpty()) {
                Object existing = values.get(key);
                List<Map<String, Object>> rows = existing instanceof List<?> list
                        ? (List<Map<String, Object>>) list : new ArrayList<>();
                if (rows.isEmpty()) rows.add(new LinkedHashMap<>());
                values.put(key, rows);
                if (applyOverride(children, rows.get(0), requestedField, value, overriddenKeys)) return true;
            }
        }
        return false;
    }

    private String normalizeField(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9가-힣]+", "");
    }

    @SuppressWarnings("unchecked")
    private void mapField(Map<String, Object> field, Map<String, Object> exportContext,
                           Map<String, Object> values, List<UnfilledField> unfilled) {
        String fieldKey = String.valueOf(field.get("field_key"));
        String dataType = String.valueOf(field.getOrDefault("data_type", "string"));
        boolean isArray = "array".equals(dataType) || Boolean.TRUE.equals(field.get("is_repeated"));

        if (isArray) {
            List<Map<String, Object>> subFields = (List<Map<String, Object>>) field.getOrDefault("fields", List.of());
            Object itemsSource = resolveArraySource(exportContext);
            List<Map<String, Object>> itemValues = new ArrayList<>();

            List<Map<String, Object>> sourceItems = normalizeToItemList(itemsSource);
            if (sourceItems.isEmpty()) {
                sourceItems = List.of(Map.of()); // 최소 1개 빈 항목을 만들어 하위 필드 매핑을 시도
            }
            for (Map<String, Object> sourceItem : sourceItems) {
                Map<String, Object> itemValue = new LinkedHashMap<>();
                for (Map<String, Object> sub : subFields) {
                    mapField(sub, mergeContexts(exportContext, sourceItem), itemValue, unfilled);
                }
                itemValues.add(itemValue);
            }
            values.put(fieldKey, itemValues);
            return;
        }

        Object resolved = resolveScalarValue(fieldKey, exportContext);
        if (resolved != null) {
            values.put(fieldKey, resolved);
        } else {
            unfilled.add(new UnfilledField(fieldKey,
                    String.valueOf(field.getOrDefault("field_name", fieldKey)),
                    String.valueOf(field.getOrDefault("description", ""))));
        }
    }

    /** exportContext에서 items/품목 배열로 쓸만한 소스를 찾는다. 없으면 exportContext 자체를 단일 품목으로 취급한다. */
    @SuppressWarnings("unchecked")
    private Object resolveArraySource(Map<String, Object> exportContext) {
        for (String key : List.of("items", "item_list")) {
            Object v = exportContext.get(key);
            if (v != null) return v;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> normalizeToItemList(Object itemsSource) {
        if (itemsSource instanceof List<?> list) {
            List<Map<String, Object>> result = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    result.add((Map<String, Object>) m);
                }
            }
            return result;
        }
        return List.of();
    }

    private Map<String, Object> mergeContexts(Map<String, Object> base, Map<String, Object> override) {
        Map<String, Object> merged = new LinkedHashMap<>(base);
        merged.putAll(override);
        return merged;
    }

    /** ALIAS_TABLE에 등록된 후보 키들을 순서대로 exportContext(중첩 Map 포함)에서 찾아본다. */
    @SuppressWarnings("unchecked")
    private Object resolveScalarValue(String fieldKey, Map<String, Object> exportContext) {
        List<String> candidates = ALIAS_TABLE.getOrDefault(fieldKey, List.of(fieldKey));
        for (String candidate : candidates) {
            Object value = lookupPath(exportContext, candidate);
            if (value != null && !(value instanceof String s && s.isBlank())) {
                return value;
            }
        }
        return null;
    }

    /** "exporter_info.name" 같은 점(.) 경로를 중첩 Map에서 찾는다. */
    @SuppressWarnings("unchecked")
    private Object lookupPath(Map<String, Object> root, String path) {
        String[] parts = path.split("\\.");
        Object current = root;
        for (String part : parts) {
            if (!(current instanceof Map<?, ?> map)) return null;
            current = map.get(part);
            if (current == null) return null;
        }
        return current;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> loadTemplateSchema(String docType) {
        Path file = templatesDir.resolve(docType + "_template.json");
        try {
            if (Files.isRegularFile(file)) {
                return objectMapper.readValue(Files.readString(file), Map.class);
            }
        } catch (IOException e) {
            log.warn("[TemplateFieldMapper] 파일시스템에서 템플릿 로드 실패({}), classpath로 재시도: {}", file, e.getMessage());
        }
        // 파일시스템 경로가 배포 환경과 다를 수 있어 classpath(resources/templates/)도 시도한다.
        try (InputStream is = new ClassPathResource("templates/" + docType + "_template.json").getInputStream()) {
            return objectMapper.readValue(is, new TypeReference<>() {});
        } catch (IOException e) {
            log.error("[TemplateFieldMapper] 템플릿 스키마를 찾을 수 없습니다: {}", docType, e);
            return null;
        }
    }

    /**
     * field_key -> exportContext 후보 키 매핑. 여러 문서 타입에서 공통으로 쓰이는 개념 위주로 정의한다.
     * (예: 어느 서식이든 "수출자"에 대응하는 field_key는 문서마다 이름이 다를 수 있어 여기 다 등록해둔다.)
     */
    private static Map<String, List<String>> buildAliasTable() {
        Map<String, List<String>> table = new HashMap<>();
        table.put("exporter", List.of("exporter_info.name", "exporter", "export_country"));
        table.put("seller", List.of("exporter_info.name", "seller"));
        table.put("buyer", List.of("importer_info.name", "buyer", "importer"));
        table.put("consignee", List.of("importer_info.name", "consignee"));
        table.put("address", List.of("exporter_info.address", "address"));
        table.put("representative", List.of("exporter_info.contact", "representative"));
        table.put("destination_country", List.of("import_country", "destination_country"));
        table.put("port_of_loading", List.of("departure_port", "port_of_loading"));
        table.put("item_description", List.of("item_name", "product_description", "item_description"));
        table.put("model_standard", List.of("product_description", "model_standard"));
        table.put("quantity", List.of("quantity"));
        table.put("unit_value", List.of("unit_price", "unit_value"));
        table.put("value", List.of("total_price", "value"));
        table.put("hs_code", List.of("hs_code"));
        table.put("manufacturer", List.of("exporter_info.name", "manufacturer"));
        table.put("total_weight", List.of("total_weight"));
        table.put("net_weight", List.of("net_weight"));
        table.put("freight", List.of("freight"));
        table.put("payment_type", List.of("payment_terms", "payment_type"));
        table.put("business_license", List.of("business_license"));
        table.put("declaration_date", List.of("created_at", "declaration_date"));
        return table;
    }
}
