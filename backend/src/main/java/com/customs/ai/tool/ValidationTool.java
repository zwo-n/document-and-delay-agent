package com.customs.ai.tool;

import com.customs.ai.agent.PromptTemplate;
import com.customs.ai.aws.BedrockConverseClient;
import com.customs.ai.dto.agent.ValidationIssueDto;
import com.customs.ai.model.Project;
import com.customs.ai.service.DocumentService;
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
 * Document Agent Tool: 문서 검증.
 *
 * <p>두 가지 검증 경로를 제공한다.
 * <ul>
 *   <li>{@link #validateProject}: 팀원이 만든 {@link DocumentService#validate(Project)} 기반.
 *       HS Code 유효성(로컬 DB 12469건)+AI 품목매칭, 세관장확인 법령 기반 필수서류 체크,
 *       Cross-document 수량/품목명 대조, Knowledge Base 규정 원문 검증까지 규칙+KB 조합으로
 *       수행하므로 순수 LLM 판단보다 신뢰도가 높다. <b>기본으로 이 경로를 사용해야 한다.</b></li>
 *   <li>{@link #validate}: 기존 LLM 자유검증 경로. {@link KnowledgeSearchTool}이 찾아온
 *       규정/요건 자료를 근거로 서류 하나의 내용을 프롬프트 기반으로 검증한다.
 *       팀원 로직이 다루지 않는 항목(라벨 조건, 국가별 제출조건 등 자유형식 규정 텍스트 대조)의
 *       보완 용도로 계속 사용한다.</li>
 * </ul>
 */
@Component
public class ValidationTool {

    private static final Logger log = LoggerFactory.getLogger(ValidationTool.class);

    private final BedrockConverseClient bedrockClient;
    private final DocumentService documentService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ValidationTool(BedrockConverseClient bedrockClient, DocumentService documentService) {
        this.bedrockClient = bedrockClient;
        this.documentService = documentService;
    }

    /**
     * 팀원의 규칙+KB 기반 검증 파이프라인({@link DocumentService#validate}) 을 그대로 실행하고,
     * 결과(legacy snake_case Map)를 Document Agent의 {@link ValidationIssueDto}로 변환해 반환한다.
     * 이 메서드는 문서 하나가 아니라 프로젝트(케이스) 전체를 검증한다 (팀원 로직의 특성).
     */
    public List<ValidationIssueDto> validateProject(Project project) {
        List<Map<String, Object>> legacyIssues = documentService.validate(project);
        log.info("[ValidationTool] validateProject: 프로젝트 '{}' 검증 완료, 이슈 {}건", project.getProjectId(), legacyIssues.size());
        return legacyIssues.stream().map(this::fromLegacyIssue).toList();
    }

    /** DocumentService.validate()가 만드는 legacy 형식(severity 대문자, issue_type snake_case)을 ValidationIssueDto로 변환한다. */
    private ValidationIssueDto fromLegacyIssue(Map<String, Object> legacy) {
        return ValidationIssueDto.builder()
                .severity(String.valueOf(legacy.getOrDefault("severity", "MEDIUM")).toLowerCase())
                .issueType(String.valueOf(legacy.getOrDefault("issue_type", "unknown")))
                .documentType(String.valueOf(legacy.getOrDefault("document_type", "GENERAL")))
                .field("") // legacy 형식엔 필드명이 없고 evidence(근거 설명)만 있음
                .message(String.valueOf(legacy.getOrDefault("message", "")))
                .regulationReference(String.valueOf(legacy.getOrDefault("evidence", "")))
                .suggestion(String.valueOf(legacy.getOrDefault("suggestion", "")))
                .autoFixable(Boolean.TRUE.equals(legacy.get("auto_fixable")))
                .required(false)
                .build();
    }

    /**
     * (기존 LLM 자유검증 경로, 유지) 팀원 로직이 다루지 않는 자유형식 규정 텍스트 대조가 필요할 때 사용.
     *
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
