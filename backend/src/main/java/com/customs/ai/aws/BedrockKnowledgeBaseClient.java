package com.customs.ai.aws;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockagentruntime.BedrockAgentRuntimeClient;
import software.amazon.awssdk.services.bedrockagentruntime.model.*;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Amazon Bedrock Knowledge Base 검색(Retrieve API) 호출을 전담하는 저수준 클라이언트.
 *
 * <p>{@link com.customs.ai.tool.KnowledgeSearchTool}이 이 클라이언트를 통해서만
 * Knowledge Base에 접근한다. Retrieve API와 RetrieveAndGenerate API 둘 다 지원하며,
 * 요구사항에 따라 Agent/Tool 계층은 두 API의 세부 요청/응답 구조를 알 필요 없이
 * "질의를 주면 관련 문서 조각(들)이 온다"는 인터페이스만 사용한다.
 */
@Component
public class BedrockKnowledgeBaseClient {

    private static final Logger log = LoggerFactory.getLogger(BedrockKnowledgeBaseClient.class);

    @Value("${aws.bedrock.knowledge-base-id:}")
    private String knowledgeBaseId;

    @Value("${aws.bedrock.region:ap-northeast-2}")
    private String region;

    @Value("${aws.bedrock.model-arn:arn:aws:bedrock:ap-northeast-2::foundation-model/anthropic.claude-3-haiku-20240307-v1:0}")
    private String modelArn;

    private BedrockAgentRuntimeClient client;

    @PostConstruct
    public void init() {
        this.client = BedrockAgentRuntimeClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
        log.info("BedrockKnowledgeBaseClient 초기화 완료 (KB ID: {})", knowledgeBaseId);
    }

    public boolean isAvailable() {
        return client != null && knowledgeBaseId != null && !knowledgeBaseId.isBlank();
    }

    /** Knowledge Base에서 질의와 관련된 문서 조각(청크) 텍스트 목록을 검색한다 (순수 벡터 검색, Retrieve API). */
    public List<String> retrieve(String query, int maxResults) {
        if (!isAvailable()) {
            log.warn("Knowledge Base가 설정되지 않아 검색을 건너뜁니다 (query: {})", query);
            return Collections.emptyList();
        }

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

            RetrieveResponse response = client.retrieve(request);

            List<String> results = response.retrievalResults().stream()
                    .map(KnowledgeBaseRetrievalResult::content)
                    .filter(Objects::nonNull)
                    .map(RetrievalResultContent::text)
                    .filter(t -> t != null && !t.isBlank())
                    .collect(Collectors.toList());

            log.info("KB Retrieve 완료 (query='{}') -> {}건", query, results.size());
            return results;
        } catch (Exception e) {
            log.warn("KB Retrieve 실패 (query: {}): {}", query, e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * Knowledge Base 검색 결과를 근거로 Bedrock 모델이 직접 답변을 합성하는 RetrieveAndGenerate API.
     * 문서 생성/검증처럼 "검색 + 요약/판단"을 한 번에 하고 싶을 때 사용한다.
     *
     * @return 모델이 생성한 답변 텍스트. 실패 시 빈 문자열.
     */
    public String retrieveAndGenerate(String query) {
        if (!isAvailable()) {
            log.warn("Knowledge Base가 설정되지 않아 RetrieveAndGenerate를 건너뜁니다 (query: {})", query);
            return "";
        }

        try {
            RetrieveAndGenerateRequest request = RetrieveAndGenerateRequest.builder()
                    .input(RetrieveAndGenerateInput.builder().text(query).build())
                    .retrieveAndGenerateConfiguration(RetrieveAndGenerateConfiguration.builder()
                            .type(RetrieveAndGenerateType.KNOWLEDGE_BASE)
                            .knowledgeBaseConfiguration(KnowledgeBaseRetrieveAndGenerateConfiguration.builder()
                                    .knowledgeBaseId(knowledgeBaseId)
                                    .modelArn(modelArn)
                                    .build())
                            .build())
                    .build();

            RetrieveAndGenerateResponse response = client.retrieveAndGenerate(request);
            String text = response.output() != null ? response.output().text() : "";
            log.info("KB RetrieveAndGenerate 완료 (query='{}') -> {}자", query, text.length());
            return text;
        } catch (Exception e) {
            log.warn("KB RetrieveAndGenerate 실패 (query: {}): {}", query, e.getMessage());
            return "";
        }
    }
}
