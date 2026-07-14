package com.customs.ai.provider.impl;

import com.customs.ai.provider.AIProvider;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.model.InvokeModelRequest;
import software.amazon.awssdk.services.bedrockruntime.model.InvokeModelResponse;

import jakarta.annotation.PostConstruct;
import java.util.*;

/**
 * Amazon Bedrock (Claude) AI Provider.
 * application.properties에서 ai.provider=bedrock 으로 설정하면 활성화.
 */
@Component
@ConditionalOnProperty(name = "ai.provider", havingValue = "bedrock")
public class BedrockAIProvider implements AIProvider {

    private static final Logger log = LoggerFactory.getLogger(BedrockAIProvider.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${aws.bedrock.region:us-east-1}")
    private String region;

    @Value("${aws.bedrock.model-id:anthropic.claude-3-5-sonnet-20241022-v2:0}")
    private String modelId;

    @Value("${aws.bedrock.guardrail-id:}")
    private String guardrailId;

    @Value("${aws.bedrock.guardrail-version:}")
    private String guardrailVersion;

    private BedrockRuntimeClient client;

    @PostConstruct
    public void init() {
        this.client = BedrockRuntimeClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
        log.info("Bedrock AI Provider 초기화 완료 (region={}, model={})", region, modelId);
    }

    @Override
    public String generateDocument(String documentType, Map<String, Object> context) {
        String prompt = String.format("""
                당신은 수출입 통관 서류 작성 전문가입니다.
                아래 수출 건 정보를 바탕으로 '%s' 서류를 JSON 형식으로 작성해주세요.
                
                수출 건 정보:
                %s
                
                JSON 형식으로만 응답하세요. 설명 없이 JSON만 반환하세요.
                """, documentType, toJsonSafe(context));

        return invokeModel(prompt);
    }

    @Override
    public Map<String, Object> analyzeDocument(String documentContent, List<String> rules) {
        String prompt = String.format("""
                당신은 수출입 서류 검토 전문가입니다.
                아래 서류 내용을 검토하고 규칙 위반 사항을 찾아주세요.
                
                서류 내용:
                %s
                
                검토 규칙:
                %s
                
                JSON 형식으로 응답: {"status": "...", "issues_found": N, "details": "..."}
                """, documentContent, String.join("\n", rules));

        String response = invokeModel(prompt);
        try {
            return objectMapper.readValue(response, new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of("status", "error", "details", response);
        }
    }

    @Override
    public String generateSuggestion(Map<String, Object> issue) {
        String prompt = String.format("""
                당신은 수출입 통관 전문가입니다.
                아래 검증 이슈에 대한 구체적인 수정 방법을 한국어로 간결하게 제안해주세요.
                
                이슈 정보:
                - 유형: %s
                - 메시지: %s
                - 근거: %s
                
                수정 제안을 2~3문장으로 작성하세요.
                """,
                issue.getOrDefault("issue_type", ""),
                issue.getOrDefault("message", ""),
                issue.getOrDefault("evidence", ""));

        return invokeModel(prompt);
    }

    @Override
    public String generateReportSummary(Map<String, Object> caseData, List<Map<String, Object>> issues) {
        String prompt = String.format("""
                당신은 수출입 통관 심사 보고서 작성 전문가입니다.
                아래 수출 건 정보와 검증 이슈를 종합하여 보고서 요약문을 작성해주세요.
                
                수출 건:
                %s
                
                검증 이슈 (%d건):
                %s
                
                요약문을 3~5문장으로 작성하세요. 핵심 문제점과 권고사항을 포함하세요.
                """, toJsonSafe(caseData), issues.size(), toJsonSafe(issues));

        return invokeModel(prompt);
    }

    @Override
    public String invoke(String prompt) {
        return invokeModel(prompt);
    }

    @Override
    public HsCodeValidationResult validateHsCode(String itemName, String hsCode,
                                                  String hsCodeDescription, List<String> categoryNames) {
        String prompt = String.format("""
                당신은 관세 분류 전문가입니다.
                아래 정보를 바탕으로 품목명과 HS Code가 일치하는지 판단해주세요.
                
                [입력]
                - 수출 품목명: %s
                - 신고 HS Code: %s
                - HS Code 공식 품목명: %s
                - 해당 류(4자리)에 속하는 대표 품목들: %s
                
                [판단 기준]
                - 품목명이 해당 HS Code의 범위에 포함되면 "match"
                - 명백히 다른 류에 해당하면 "mismatch"
                - 판단하기 어려우면 "uncertain"
                
                [출력 형식] JSON만 반환하세요:
                {"judgment": "match|mismatch|uncertain", "reason": "판단 사유 1~2문장"}
                """, itemName, hsCode, hsCodeDescription, String.join(", ", categoryNames));

        String response = invokeModel(prompt);
        try {
            Map<String, String> parsed = objectMapper.readValue(response, new TypeReference<>() {});
            String judgment = parsed.getOrDefault("judgment", "uncertain");
            String reason = parsed.getOrDefault("reason", "LLM 응답 파싱 완료");
            return new HsCodeValidationResult(judgment, reason);
        } catch (Exception e) {
            log.warn("HS Code 검증 응답 파싱 실패: {}", response, e);
            return new HsCodeValidationResult("uncertain", "AI 응답을 파싱할 수 없습니다: " + response);
        }
    }

    @SuppressWarnings("unchecked")
    private String invokeModel(String prompt) {
        try {
            Map<String, Object> requestBody = new LinkedHashMap<>();
            requestBody.put("anthropic_version", "bedrock-2023-05-31");
            requestBody.put("max_tokens", 2048);
            requestBody.put("temperature", 0);
            requestBody.put("messages", List.of(
                    Map.of("role", "user", "content", prompt)
            ));

            String jsonBody = objectMapper.writeValueAsString(requestBody);

            InvokeModelRequest request = InvokeModelRequest.builder()
                    .modelId(modelId)
                    .contentType("application/json")
                    .accept("application/json")
                    .body(SdkBytes.fromUtf8String(jsonBody))
                    .guardrailIdentifier(guardrailId != null && !guardrailId.isBlank() ? guardrailId : null)
                    .guardrailVersion(guardrailId != null && !guardrailId.isBlank() ? guardrailVersion : null)
                    .build();

            InvokeModelResponse response = client.invokeModel(request);
            String responseBody = response.body().asUtf8String();

            Map<String, Object> parsed = objectMapper.readValue(responseBody, new TypeReference<>() {});
            List<Map<String, Object>> content = (List<Map<String, Object>>) parsed.get("content");
            if (content != null && !content.isEmpty()) {
                return (String) content.get(0).get("text");
            }
            return responseBody;
        } catch (Exception e) {
            log.error("Bedrock 호출 실패", e);
            return "{\"error\": \"Bedrock 호출 실패: " + e.getMessage() + "\"}";
        }
    }

    private String toJsonSafe(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return obj.toString();
        }
    }
}
