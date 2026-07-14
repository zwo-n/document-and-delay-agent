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
import software.amazon.awssdk.services.bedrockagentruntime.model.KnowledgeBaseQuery;
import software.amazon.awssdk.services.bedrockagentruntime.model.KnowledgeBaseRetrievalConfiguration;
import software.amazon.awssdk.services.bedrockagentruntime.model.KnowledgeBaseVectorSearchConfiguration;
import software.amazon.awssdk.services.bedrockagentruntime.model.RetrieveRequest;
import software.amazon.awssdk.services.bedrockagentruntime.model.RetrieveResponse;
import software.amazon.awssdk.services.bedrockagentruntime.model.KnowledgeBaseRetrievalResult;

import jakarta.annotation.PostConstruct;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Bedrock Knowledge Base 기반 규정 텍스트 제공자.
 * S3 knowledge-base/ 폴더의 규정 PDF/TXT를 KB가 인덱싱하고,
 * 이 Provider가 Retrieve API로 관련 규정을 검색하여 서류 검증에 사용.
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
        log.info("Knowledge Base 규정 텍스트 제공자 초기화 완료 (KB ID: {})", knowledgeBaseId);
    }

    @Override
    public Optional<String> getRegulationText(String lawName) {
        if (lawName == null || lawName.isBlank()) return Optional.empty();

        String query = lawName + " 관련 규정 조항 및 요건";
        List<String> results = retrieveFromKB(query, 3);

        if (results.isEmpty()) return Optional.empty();
        return Optional.of(String.join("\n\n---\n\n", results));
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
        String query = category + " " + fieldName + " 기재 규칙 요건";
        List<String> results = retrieveFromKB(query, 2);
        if (results.isEmpty()) return Optional.empty();
        return Optional.of(String.join("\n\n", results));
    }

    @Override
    public List<ContentValidationResult> validateDocumentContent(
            String documentContent, List<String> regulationTexts, String documentType) {

        if (documentContent == null || documentContent.isBlank() || regulationTexts.isEmpty()) {
            return Collections.emptyList();
        }

        String regulationContext = String.join("\n\n---\n\n", regulationTexts);

        String prompt = String.format("""
                당신은 수출입 서류 검증 전문가입니다.
                아래 규정 원문을 기반으로, 제출된 서류의 내용이 규정에 적합한지 검증하세요.

                === 규정 원문 ===
                %s

                === 검증 대상 서류 (%s) ===
                %s

                === 출력 형식 (JSON 배열만 반환) ===
                이슈가 없으면 빈 배열 [] 을 반환하세요.
                이슈가 있으면:
                [{"severity": "high|medium|low", "issueType": "필드명_오류유형", "message": "문제 설명", "regulationReference": "근거 규정", "suggestion": "수정 제안", "errorScore": 0}]
                """, regulationContext, documentType, documentContent);

        String response = aiProvider.invoke(prompt);
        return parseValidationResponse(response);
    }

    @Override
    public boolean isAvailable() {
        return agentRuntimeClient != null && knowledgeBaseId != null && !knowledgeBaseId.isBlank();
    }

    // ===== 내부 =====

    private List<String> retrieveFromKB(String query, int maxResults) {
        try {
            RetrieveRequest request = RetrieveRequest.builder()
                    .knowledgeBaseId(knowledgeBaseId)
                    .retrievalQuery(KnowledgeBaseQuery.builder().text(query).build())
                    .retrievalConfiguration(KnowledgeBaseRetrievalConfiguration.builder()
                            .vectorSearchConfiguration(KnowledgeBaseVectorSearchConfiguration.builder()
                                    .numberOfResults(maxResults)
                                    .build())
                            .build())
                    .build();

            RetrieveResponse response = agentRuntimeClient.retrieve(request);

            List<String> results = response.retrievalResults().stream()
                    .map(KnowledgeBaseRetrievalResult::content)
                    .filter(Objects::nonNull)
                    .map(c -> c.text())
                    .filter(t -> t != null && !t.isBlank())
                    .collect(Collectors.toList());

            log.info("=== KB 검색 결과 (query: '{}') → {}건 반환 ===", query, results.size());
            for (int i = 0; i < results.size(); i++) {
                String preview = results.get(i).length() > 200
                        ? results.get(i).substring(0, 200) + "..."
                        : results.get(i);
                log.info("  [KB 결과 {}] {}", i + 1, preview);
            }

            return results;
        } catch (Exception e) {
            log.warn("Knowledge Base 검색 실패 (query: {}): {}", query, e.getMessage());
            return Collections.emptyList();
        }
    }

    @SuppressWarnings("unchecked")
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
            log.debug("규정 검증 응답 파싱 실패: {}", response);
            return Collections.emptyList();
        }
    }
}
