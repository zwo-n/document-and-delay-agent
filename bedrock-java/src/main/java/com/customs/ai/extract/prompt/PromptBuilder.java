package com.customs.ai.extract.prompt;

import com.customs.ai.extract.schema.DocSchema;
import com.customs.ai.extract.schema.DocumentTypeInfo;
import com.customs.ai.extract.schema.FieldSchema;
import com.customs.ai.extract.schema.Schemas;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Iterator;
import java.util.Map;

/**
 * Bedrock 프롬프트 빌드 유틸.
 *
 * <p>Python extractor.py의 목적 A(schemas.py 기준 값 추출), 목적 B(템플릿 구조 추출),
 * 목적 C(templates/*.json 기준 값 추출) 각각의 프롬프트 빌드 함수를 그대로 옮긴 것이다.
 */
public final class PromptBuilder {

    private PromptBuilder() {
    }

    // -----------------------------------------------------------------
    // 목적 A: schemas.py 기준 값 추출 프롬프트
    // -----------------------------------------------------------------

    /** 스키마 dict를 사람이 읽기 쉬운 필드 설명 텍스트로 변환한다. */
    private static String schemaToPromptBlock(DocSchema schema, String indent) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, FieldSchema> entry : schema.entrySet()) {
            String fieldName = entry.getKey();
            FieldSchema spec = entry.getValue();
            String required = spec.isRequired() ? "필수" : "선택";
            String fieldType = spec.getType();
            String desc = spec.getDescription() == null ? "" : spec.getDescription();

            if (!first) {
                sb.append('\n');
            }
            first = false;

            sb.append(indent).append("- ").append(fieldName)
                    .append(" (").append(fieldType).append(", ").append(required).append("): ")
                    .append(desc);

            if ("array".equals(fieldType) && spec.getItemSchema() != null) {
                sb.append('\n').append(indent).append("  각 항목(item)은 다음 필드를 가진다:\n");
                sb.append(schemaToPromptBlock(spec.getItemSchema(), indent + "    "));
            }
        }
        return sb.toString();
    }

    /** 문서 타입에 맞는 추출 지시 프롬프트(문서 설명 + 스키마 + JSON only 지시)를 생성한다. */
    public static String buildPrompt(String docType) {
        DocumentTypeInfo docInfo = Schemas.getDocumentType(docType);
        String schemaBlock = schemaToPromptBlock(docInfo.getSchema(), "");

        return "당신은 한국 통관 서류를 분석하는 전문가입니다.\n"
                + "첨부된 PDF는 '" + docInfo.getLabel() + "' 문서입니다. " + docInfo.getDescription() + "\n\n"
                + "아래 필드 목록에 맞춰 문서에서 정보를 추출하세요.\n"
                + "필드 목록:\n" + schemaBlock + "\n\n"
                + "규칙:\n"
                + "1. 반드시 위 필드명을 key로 사용하는 JSON 객체 하나만 출력하세요.\n"
                + "2. 문서에서 값을 찾을 수 없는 필드는 null로 채우세요.\n"
                + "3. 설명, 마크다운 코드블록, 그 외 어떤 텍스트도 포함하지 말고 JSON만 출력하세요.\n";
    }

    /** 이전 응답이 JSON 파싱에 실패했음을 알리고 재시도를 지시하는 프롬프트를 만든다. */
    public static String buildRetryPrompt(String originalPrompt, String lastRawResponse) {
        return originalPrompt
                + "\n\n이전 응답은 유효한 JSON이 아니었습니다. 이전 응답:\n"
                + lastRawResponse + "\n\n"
                + "다시, 오직 유효한 JSON 객체만 출력하세요. 다른 텍스트는 절대 포함하지 마세요.";
    }

    // -----------------------------------------------------------------
    // 목적 B: 견본 서식에서 필드 구조(템플릿) 추출 프롬프트
    // -----------------------------------------------------------------

    /**
     * 견본 서식 PDF에서 "필드 구조(템플릿)"만 추출하도록 지시하는 프롬프트를 생성한다.
     *
     * <p>buildPrompt()와 목적이 다르므로 완전히 독립된 메서드로 분리했다.
     * (buildPrompt는 특정 doc_type의 스키마에 맞춰 "값"을 추출하는 프롬프트를 만들고,
     * 이 메서드는 스키마가 아직 없는 상태에서 "어떤 필드가 있는지"를 알아내는 프롬프트를 만든다.)
     */
    public static String buildTemplateExtractionPrompt(String docLabel) {
        return "당신은 한국 통관 서류 양식을 분석하는 전문가입니다.\n"
                + "첨부된 PDF는 '" + docLabel + "' 문서의 작성 예시(견본) 서식입니다.\n\n"
                + "이 문서에는 999999, XXXXX, YYYY/MM/DD 와 같은 placeholder 값이나 "
                + "예시로 채워진 실제 값들이 적혀 있을 수 있습니다. "
                + "그 값들은 절대 추출하지 마세요. 오직 \"이 문서를 작성하려면 어떤 "
                + "입력 항목(칼럼)을 채워야 하는지\", 즉 문서의 필드 구조만 추출하세요.\n\n"
                + "각 필드마다 다음 정보를 포함하세요.\n"
                + "- field_name: 필드의 한글 명칭 (문서에 인쇄된 그대로, 예: \"수출자\", \"세번부호\")\n"
                + "- field_key: 영문 snake_case 키 제안 (예: exporter_name, hs_code)\n"
                + "- data_type: string / number / date / array 중 하나로 추정\n"
                + "- description: 이 필드가 어떤 정보를 의미하는지 간단한 설명\n"
                + "- is_repeated: 품명·규격 표처럼 여러 행이 반복되는 항목이면 true, 아니면 false\n\n"
                + "반복되는 섹션(표 형태로 여러 줄이 들어가는 부분, 예: 품목 내역 표)은 "
                + "행 하나하나를 개별 필드로 나열하지 말고, 하나의 array 필드로 묶어서 "
                + "표현하세요. 이때 data_type은 \"array\", is_repeated는 true로 설정하고, "
                + "그 표의 각 열(칼럼)에 해당하는 하위 필드 목록을 \"fields\" 라는 키에 "
                + "위와 동일한 형식(field_name, field_key, data_type, description, "
                + "is_repeated)의 객체 배열로 중첩시켜 표현하세요. array 타입이 아닌 "
                + "필드에는 \"fields\" 키를 포함하지 마세요.\n\n"
                + "출력은 반드시 다음 형식의 JSON 객체 하나만 출력하세요.\n"
                + "{\n"
                + "  \"document_type\": \"문서 종류명\",\n"
                + "  \"fields\": [\n"
                + "    {\n"
                + "      \"field_name\": \"...\",\n"
                + "      \"field_key\": \"...\",\n"
                + "      \"data_type\": \"string|number|date|array\",\n"
                + "      \"description\": \"...\",\n"
                + "      \"is_repeated\": true|false,\n"
                + "      \"fields\": [ ... ]  // data_type이 array인 경우에만 포함\n"
                + "    }\n"
                + "  ]\n"
                + "}\n\n"
                + "규칙:\n"
                + "1. 위 형식의 JSON 객체 하나만 출력하세요.\n"
                + "2. 설명, 마크다운 코드블록, 그 외 어떤 텍스트도 포함하지 말고 JSON만 출력하세요.\n";
    }

    // -----------------------------------------------------------------
    // 목적 C: templates/*.json 필드 구조 기준 값 추출 프롬프트
    // -----------------------------------------------------------------

    /**
     * templates/*.json의 "fields" 배열을 사람이 읽기 쉬운 필드 설명 텍스트로 변환한다.
     *
     * <p>schemaToPromptBlock()과 목적은 같지만, DocSchema(Map) 형태가 아니라
     * templates/*.json의 필드 배열(JsonNode) 형태를 입력으로 받는다는 점이 다르다.
     */
    private static String templateFieldsToPromptBlock(JsonNode fields, String indent) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        Iterator<JsonNode> it = fields.elements();
        while (it.hasNext()) {
            JsonNode field = it.next();
            String fieldKey = field.path("field_key").asText("");
            String fieldName = field.path("field_name").asText("");
            String dataType = field.path("data_type").asText("string");
            String description = field.path("description").asText("");

            if (!first) {
                sb.append('\n');
            }
            first = false;

            sb.append(indent).append("- ").append(fieldKey)
                    .append(" (\"").append(fieldName).append("\", ").append(dataType).append("): ")
                    .append(description);

            JsonNode nestedFields = field.get("fields");
            if ("array".equals(dataType) && nestedFields != null && nestedFields.isArray()
                    && nestedFields.size() > 0) {
                sb.append('\n').append(indent).append("  각 항목(item)은 다음 필드를 가진다:\n");
                sb.append(templateFieldsToPromptBlock(nestedFields, indent + "    "));
            }
        }
        return sb.toString();
    }

    /**
     * templates/*.json 의 필드 구조를 기준으로 "값 추출" 프롬프트를 생성한다.
     *
     * <p>buildPrompt()가 schemas.py의 DOCUMENT_SCHEMAS를 사용하는 것과 대응되지만,
     * 입력이 templates/*.json (목적 B의 결과물) 이라는 점이 다르다.
     */
    public static String buildValueExtractionPromptFromTemplate(JsonNode templateData) {
        String docTypeLabel = templateData.path("document_type").asText("통관 서류");
        JsonNode fields = templateData.has("fields") ? templateData.get("fields")
                : com.customs.ai.extract.core.JsonSupport.NODES.arrayNode();
        String fieldsBlock = templateFieldsToPromptBlock(fields, "");

        return "당신은 한국 통관 서류를 분석하는 전문가입니다.\n"
                + "첨부된 PDF는 '" + docTypeLabel + "' 문서이며, 실제 값이 채워진 완성된 문서입니다.\n\n"
                + "아래 필드 목록에 맞춰 문서에 실제로 적힌 값을 추출하세요.\n"
                + "필드 목록 (형식: field_key (\"필드명\", 데이터타입): 설명):\n" + fieldsBlock + "\n\n"
                + "규칙:\n"
                + "1. 반드시 위 field_key를 key로 사용하는 JSON 객체 하나만 출력하세요.\n"
                + "2. data_type이 array인 필드는 문서에 표/여러 줄로 반복되는 항목들을 원소로 하는 "
                + "JSON 배열로 출력하고, 각 원소는 하위 field_key를 key로 갖는 객체로 표현하세요.\n"
                + "3. 문서에서 값을 찾을 수 없는 필드는 null로 채우세요.\n"
                + "4. 설명, 마크다운 코드블록, 그 외 어떤 텍스트도 포함하지 말고 JSON만 출력하세요.\n";
    }
}
