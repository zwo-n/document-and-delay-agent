package com.customs.ai.aws;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.model.*;

import java.util.List;

/**
 * Amazon Bedrock Runtime의 Converse API 호출을 전담하는 저수준 클라이언트.
 *
 * <p>Document Agent와 각 Tool은 이 클래스를 통해서만 Bedrock 모델을 호출한다.
 * Bedrock SDK 호출 세부사항(요청/응답 마샬링, 예외 처리, 리전/모델ID 설정)을
 * 이 클래스 하나에 모아, Agent/Tool 계층은 "프롬프트를 주면 텍스트가 온다"는
 * 단순한 인터페이스만 알면 되도록 분리한다.
 *
 * <p>Converse API는 Anthropic Claude 외 다른 Bedrock 모델로 교체해도
 * 동일한 요청/응답 구조를 쓸 수 있다는 장점이 있어, InvokeModel(Anthropic 전용
 * body 포맷)을 쓰던 기존 {@code BedrockAIProvider}보다 모델 교체에 유리하다.
 */
@Component
public class BedrockConverseClient {

    private static final Logger log = LoggerFactory.getLogger(BedrockConverseClient.class);

    @Value("${aws.bedrock.region:ap-northeast-2}")
    private String region;

    @Value("${aws.bedrock.model-id:anthropic.claude-3-haiku-20240307-v1:0}")
    private String modelId;

    private BedrockRuntimeClient client;

    @PostConstruct
    public void init() {
        this.client = BedrockRuntimeClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
        log.info("BedrockConverseClient 초기화 완료 (region={}, model={})", region, modelId);
    }

    /** 시스템 프롬프트 없이 사용자 프롬프트 하나만 보내는 가장 단순한 호출. */
    public String converse(String userPrompt) {
        return converse(null, userPrompt);
    }

    /**
     * 시스템 프롬프트 + 사용자 프롬프트로 Converse API를 호출하고 텍스트 응답을 반환한다.
     * 호출 실패 시 예외를 던지지 않고, 에러 내용을 담은 문자열을 반환한다
     * (Agent가 Tool 실행 흐름을 중단하지 않고 계속 진행할 수 있도록).
     */
    public String converse(String systemPrompt, String userPrompt) {
        try {
            ConverseRequest.Builder requestBuilder = ConverseRequest.builder()
                    .modelId(modelId)
                    .messages(Message.builder()
                            .role(ConversationRole.USER)
                            .content(ContentBlock.fromText(userPrompt))
                            .build())
                    .inferenceConfig(InferenceConfiguration.builder()
                            .maxTokens(4096)
                            .temperature(0f)
                            .build());

            if (systemPrompt != null && !systemPrompt.isBlank()) {
                requestBuilder.system(SystemContentBlock.fromText(systemPrompt));
            }

            long start = System.currentTimeMillis();
            ConverseResponse response = client.converse(requestBuilder.build());
            long elapsedMs = System.currentTimeMillis() - start;

            String text = extractText(response);
            log.info("Bedrock Converse 호출 완료 (model={}, elapsed={}ms, responseLength={})",
                    modelId, elapsedMs, text.length());
            return text;
        } catch (Exception e) {
            log.error("Bedrock Converse 호출 실패 (model={})", modelId, e);
            return "{\"error\": \"Bedrock 호출 실패: " + e.getMessage() + "\"}";
        }
    }

    /** 멀티턴 대화(이전 메시지 목록 포함) 호출. Agent가 Tool 실행 결과를 대화 맥락에 이어붙일 때 사용. */
    public String converse(String systemPrompt, List<Message> messages) {
        try {
            ConverseRequest.Builder requestBuilder = ConverseRequest.builder()
                    .modelId(modelId)
                    .messages(messages)
                    .inferenceConfig(InferenceConfiguration.builder()
                            .maxTokens(4096)
                            .temperature(0f)
                            .build());

            if (systemPrompt != null && !systemPrompt.isBlank()) {
                requestBuilder.system(SystemContentBlock.fromText(systemPrompt));
            }

            ConverseResponse response = client.converse(requestBuilder.build());
            return extractText(response);
        } catch (Exception e) {
            log.error("Bedrock Converse(멀티턴) 호출 실패 (model={})", modelId, e);
            return "{\"error\": \"Bedrock 호출 실패: " + e.getMessage() + "\"}";
        }
    }

    private String extractText(ConverseResponse response) {
        Message output = response.output().message();
        StringBuilder sb = new StringBuilder();
        for (ContentBlock block : output.content()) {
            if (block.text() != null) {
                sb.append(block.text());
            }
        }
        return sb.toString();
    }

    public String getModelId() {
        return modelId;
    }
}
