package com.customs.ai.tool;

import com.customs.ai.agent.PromptTemplate;
import com.customs.ai.aws.BedrockConverseClient;
import com.customs.ai.dto.agent.GeneratedDocumentDto;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Document Agent Tool: 문서 생성.
 *
 * <p>{@link KnowledgeSearchTool}이 찾아온 규정/템플릿/필수항목과
 * 수출 건 정보(국가, 품목, HS Code 등)를 근거로 Bedrock에 문서 초안을 요청하고,
 * JSON과 Markdown 두 형식을 함께 받아 {@link GeneratedDocumentDto}로 반환한다.
 * 실제 DynamoDB/S3 저장은 이 Tool의 책임이 아니라 {@link StorageTool}이 담당한다
 * (관심사 분리: 생성과 저장을 별도 Tool로 유지해야 Agent가 "생성만 하고 저장은 나중에"
 * 같은 조합도 자유롭게 구성할 수 있다).
 */
@Component
public class GenerateDocumentTool {

    private static final Logger log = LoggerFactory.getLogger(GenerateDocumentTool.class);

    private final BedrockConverseClient bedrockClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GenerateDocumentTool(BedrockConverseClient bedrockClient) {
        this.bedrockClient = bedrockClient;
    }

    /**
     * @param documentType         생성할 서류 종류 (예: "Commercial Invoice")
     * @param exportContext        국가/품목/HS Code 등 수출 건 정보
     * @param knowledgeBaseContext KnowledgeSearchTool이 찾아온 근거 자료
     */
    public GeneratedDocumentDto generate(String documentType, Map<String, Object> exportContext,
                                          List<String> knowledgeBaseContext) {
        String prompt = PromptTemplate.generateDocument(documentType, exportContext, knowledgeBaseContext);
        log.info("[GenerateDocumentTool] '{}' 문서 생성 요청 (참고자료 {}건)", documentType, knowledgeBaseContext.size());

        String response = bedrockClient.converse(prompt);
        return parseResponse(documentType, response);
    }

    @SuppressWarnings("unchecked")
    private GeneratedDocumentDto parseResponse(String documentType, String response) {
        try {
            String json = extractJsonObject(response);
            Map<String, Object> parsed = objectMapper.readValue(json, new TypeReference<>() {});

            Object jsonField = parsed.get("json");
            Map<String, Object> documentJson = jsonField instanceof Map
                    ? (Map<String, Object>) jsonField
                    : Map.of("raw", String.valueOf(jsonField));

            String markdown = String.valueOf(parsed.getOrDefault("markdown", ""));

            return GeneratedDocumentDto.builder()
                    .documentType(documentType)
                    .json(documentJson)
                    .markdown(markdown)
                    .build();
        } catch (Exception e) {
            log.warn("[GenerateDocumentTool] 응답 파싱 실패, 원문을 markdown으로 대체합니다: {}", e.getMessage());
            return GeneratedDocumentDto.builder()
                    .documentType(documentType)
                    .json(Map.of("error", "파싱 실패", "raw", response))
                    .markdown(response)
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
