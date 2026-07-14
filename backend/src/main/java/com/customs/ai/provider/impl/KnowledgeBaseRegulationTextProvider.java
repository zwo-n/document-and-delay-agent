package com.customs.ai.provider.impl;

import com.customs.ai.provider.AIProvider;
import com.customs.ai.provider.HskRelatedLawsProvider;
import com.customs.ai.provider.RegulationTextProvider;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockagentruntime.BedrockAgentRuntimeClient;
import software.amazon.awssdk.services.bedrockagentruntime.model.*;

import jakarta.annotation.PostConstruct;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Bedrock Knowledge Base 기반 규정 텍스트 제공자.
 * RetrieveAndGenerate API를 사용하여 검색+생성을 한 번에 처리.
 * 응답에 규정 원문 출처(citation)가 자동 포함됨.
 */
@Component
@ConditionalOnProperty(name = "regulation.provider", havingValue = "kb")
public class KnowledgeBaseRegulationTextProvider implements RegulationTextProvider {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseRegulationTextProvider.class);

    private final AIProvider aiProvider;
    private final HskRelatedLawsProvider hskRelatedLawsProvider;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${aws.bedrock.knowledge-base-id}")
    private String knowledgeBaseId;

    @Value("${aws.bedrock.region:ap-northeast-2}")
    private String region;

    @Value("${aws.bedrock.model-id:anthropic.claude-3-haiku-20240307-v1:0}")
    private String modelId;

    private BedrockAgentRuntimeClient agentRuntimeClient;

    public KnowledgeBaseRegulationTextProvider(AIProvider aiProvider,
                                               HskRelatedLawsProvider hskRelatedLawsProvider) {
        this.aiProvider = aiProvider;
        this.hskRelatedLawsProvider = hskRelatedLawsProvider;
    }

    @PostConstruct
    public void init() {
        this.agentRuntimeClient = BedrockAgentRuntimeClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
        log.info("Knowledge Base 규정 텍스트 제공자 초기화 완료 (KB ID: {}, Model: {})", knowledgeBaseId, modelId);
    }

    @Override
    public Optional<String> getRegulationText(String lawName) {
        if (lawName == null || lawName.isBlank()) return Optional.empty();

        String query = lawName + " 관련 규정 조항 및 요건을 알려주세요.";
        RagResult result = retrieveAndGenerate(query);

        if (result.answer().isBlank()) return Optional.empty();
        return Optional.of(result.answer());
    }

    @Override
    public Map<String, String> getRegulationTextsByHsCode(String hsCode, boolean isImport) {
        List<String> lawNames = hskRelatedLawsProvider.getRelatedLawNames(hsCode);
        Map<String, String> result = new LinkedHashMap<>();
        for (String lawName : lawNames) {
            getRegulationText(lawName).ifPresent(text -> result.put(lawName, text));
        }
        return result;
    }

    @Override
    public Optional<String> getFieldValidationRule(String category, String fieldName) {
        String query = category + "에서 " + fieldName + " 항목의 기재 규칙과 요건을 알려주세요.";
        RagResult result = retrieveAndGenerate(query);
        if (result.answer().isBlank()) return Optional.empty();
        return Optional.of(result.answer());
    }

    @Override
    public List<ContentValidationResult> validateDocumentContent(
            String documentContent, List<String> regulationTexts, String documentType) {

        if (documentContent == null || documentContent.isBlank()) {
            return Collections.emptyList();
        }

        // RetrieveAndGenerate로 규정 검색 + 서류 검증을 한 번에 수행
        String query = String.format(
                "아래 %s 서류 내용을 관련 수출입 규정에 따라 검증해주세요. " +
                "규정 위반 사항이 있으면 JSON 배열로 반환하세요. " +
                "이슈가 없으면 빈 배열 []을 반환하세요.\n\n" +
                "=== 서류 내용 ===\n%s\n\n" +
                "=== 출력 형식 ===\n" +
                "[{\"severity\": \"high|medium|low\", \"issueType\": \"오류유형\", " +
                "\"message\": \"문제 설명\", \"regulationReference\": \"근거 규정 원문\", " +
                "\"suggestion\": \"수정 제안\", \"errorScore\": 0}]",
                documentType, documentContent);

        RagResult result = retrieveAndGenerate(query);

        if (result.answer().isBlank()) {
            return Collections.emptyList();
        }

        // 응답 파싱 + 출처 텍스트를 regulationReference에 보강
        List<ContentValidationResult> issues = parseValidationResponse(result.answer());

        // 출처가 있으면 각 이슈의 regulationReference에 추가
        if (!result.citations().isEmpty() && !issues.isEmpty()) {
            String citationText = result.citations().stream()
                    .limit(2)
                    .collect(Collectors.joining(" | "));

            issues = issues.stream().map(issue -> new ContentValidationResult(
                    issue.severity(),
                    issue.issueType(),
                    issue.message(),
                    issue.regulationReference().isBlank() ? citationText : issue.regulationReference(),
                    issue.suggestion(),
                    issue.errorScore()
            )).collect(Collectors.toList());
        }

        return issues;
    }

    @Override
    public boolean isAvailable() {
        return agentRuntimeClient != null && knowledgeBaseId != null && !knowledgeBaseId.isBlank();
    }

    // ===== 내부 =====

    private RagResult retrieveAndGenerate(String query) {
        try {
            // 모델 ARN 구성
            String modelArn = String.format("arn:aws:bedrock:%s::foundation-model/%s", region, modelId);

            // KB 설정
            KnowledgeBaseRetrieveAndGenerateConfiguration kbConfig =
                    KnowledgeBaseRetrieveAndGenerateConfiguration.builder()
                            .knowledgeBaseId(knowledgeBaseId)
                            .modelArn(modelArn)
                            .build();

            RetrieveAndGenerateConfiguration ragConfig = RetrieveAndGenerateConfiguration.builder()
                    .type(RetrieveAndGenerateType.KNOWLEDGE_BASE)
                    .knowledgeBaseConfiguration(kbConfig)
                    .build();

            // 요청 빌드
            RetrieveAndGenerateRequest.Builder requestBuilder = RetrieveAndGenerateRequest.builder()
                    .input(RetrieveAndGenerateInput.builder().text(query).build())
                    .retrieveAndGenerateConfiguration(ragConfig);

            RetrieveAndGenerateResponse response = agentRuntimeClient.retrieveAndGenerate(requestBuilder.build());

            // 응답 텍스트
            String answer = response.output().text();

            // 출처(citations) 추출
            List<String> citations = new ArrayList<>();
            if (response.citations() != null) {
                for (Citation citation : response.citations()) {
                    if (citation.retrievedReferences() != null) {
                        for (RetrievedReference ref : citation.retrievedReferences()) {
                            if (ref.content() != null && ref.content().text() != null) {
                                String refText = ref.content().text();
                                if (refText.length() > 150) {
                                    refText = refText.substring(0, 150) + "...";
                                }
                                citations.add(refText);
                            }
                        }
                    }
                }
            }

            log.info("=== RetrieveAndGenerate 결과 (query: '{}') ===", 
                    query.length() > 80 ? query.substring(0, 80) + "..." : query);
            log.info("  응답 길이: {}자, 출처: {}건", answer.length(), citations.size());
            for (int i = 0; i < Math.min(citations.size(), 3); i++) {
                log.info("  [출처 {}] {}", i + 1, citations.get(i));
            }

            return new RagResult(answer, citations);
        } catch (Exception e) {
            log.warn("RetrieveAndGenerate 실패 (query: {}): {}", 
                    query.length() > 50 ? query.substring(0, 50) + "..." : query, e.getMessage());
            return new RagResult("", Collections.emptyList());
        }
    }

    private List<ContentValidationResult> parseValidationResponse(String response) {
        try {
            String json = response;
            if (json.contains("[")) {
                json = json.substring(json.indexOf("["));
                json = json.substring(0, json.lastIndexOf("]") + 1);
            }
            List<Map<String, Object>> parsed = objectMapper.readValue(json, new TypeReference<>() {});
            return parsed.stream().map(m -> new ContentValidationResult(
                    (String) m.getOrDefault("severity", "medium"),
                    (String) m.getOrDefault("issueType", "unknown"),
                    (String) m.getOrDefault("message", ""),
                    (String) m.getOrDefault("regulationReference", ""),
                    (String) m.getOrDefault("suggestion", ""),
                    m.containsKey("errorScore") ? ((Number) m.get("errorScore")).intValue() : 0
            )).collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("규정 검증 응답 파싱 실패 (원본 응답): {}", response);
            return Collections.emptyList();
        }
    }

    private record RagResult(String answer, List<String> citations) {}
}
