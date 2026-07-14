package com.customs.ai.tool;

import com.customs.ai.agent.PromptTemplate;
import com.customs.ai.aws.BedrockConverseClient;
import com.customs.ai.dto.agent.ValidationIssueDto;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Document Agent Tool: 단일 문서 검증.
 *
 * <p>{@link KnowledgeSearchTool}이 찾아온 규정/요건 자료를 근거로 서류 하나의
 * 내용을 검증한다. 요구사항에 명시된 11개 항목(필수 항목 누락, 규정 위반,
 * 잘못된 값, 국가별 제출 조건, 라벨 조건, 인증서 필요 여부, HS Code 조건,
 * 금지 성분 여부, 원산지 정보, 날짜 형식, 수량/단위 형식)을 모두 프롬프트에
 * 명시해 Bedrock이 빠짐없이 확인하도록 한다.
 */
@Component
public class ValidationTool {

    private static final Logger log = LoggerFactory.getLogger(ValidationTool.class);

    private final BedrockConverseClient bedrockClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ValidationTool(BedrockConverseClient bedrockClient) {
        this.bedrockClient = bedrockClient;
    }

    /**
     * @param documentType         검증 대상 서류 종류
     * @param documentContent      검증할 문서 내용 (생성된 JSON/Markdown 또는 OCR 텍스트)
     * @param knowledgeBaseContext KnowledgeSearchTool이 찾아온 근거 자료
     */
    public List<ValidationIssueDto> validate(String documentType, String documentContent,
                                              List<String> knowledgeBaseContext) {
        if (documentContent == null || documentContent.isBlank()) {
            log.warn("[ValidationTool] 검증 대상 내용이 비어있어 검증을 건너뜁니다 (documentType={})", documentType);
            return Collections.emptyList();
        }

        String prompt = PromptTemplate.validateDocument(documentType, documentContent, knowledgeBaseContext);
        log.info("[ValidationTool] '{}' 문서 검증 요청 (참고자료 {}건)", documentType, knowledgeBaseContext.size());

        String response = bedrockClient.converse(prompt);
        return parseIssues(documentType, response);
    }

    @SuppressWarnings("unchecked")
    private List<ValidationIssueDto> parseIssues(String documentType, String response) {
        try {
            String json = extractJsonArray(response);
            List<Map<String, Object>> parsed = objectMapper.readValue(json, new TypeReference<>() {});

            List<ValidationIssueDto> issues = new ArrayList<>();
            for (Map<String, Object> m : parsed) {
                issues.add(ValidationIssueDto.builder()
                        .severity(String.valueOf(m.getOrDefault("severity", "medium")))
                        .issueType(String.valueOf(m.getOrDefault("issueType", "unknown")))
                        .documentType(documentType)
                        .field(String.valueOf(m.getOrDefault("field", "")))
                        .message(String.valueOf(m.getOrDefault("message", "")))
                        .regulationReference(String.valueOf(m.getOrDefault("regulationReference", "")))
                        .suggestion(String.valueOf(m.getOrDefault("suggestion", "")))
                        .autoFixable(Boolean.TRUE.equals(m.get("autoFixable")))
                        .build());
            }
            return issues;
        } catch (Exception e) {
            log.warn("[ValidationTool] 검증 응답 파싱 실패 (documentType={}): {}", documentType, e.getMessage());
            return Collections.emptyList();
        }
    }

    private String extractJsonArray(String response) {
        int start = response.indexOf('[');
        int end = response.lastIndexOf(']');
        if (start < 0 || end < 0 || end < start) {
            throw new IllegalArgumentException("응답에서 JSON 배열을 찾을 수 없습니다.");
        }
        return response.substring(start, end + 1);
    }
}
