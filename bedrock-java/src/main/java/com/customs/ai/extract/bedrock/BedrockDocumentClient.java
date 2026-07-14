package com.customs.ai.extract.bedrock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.model.ContentBlock;
import software.amazon.awssdk.services.bedrockruntime.model.ConversationRole;
import software.amazon.awssdk.services.bedrockruntime.model.ConverseRequest;
import software.amazon.awssdk.services.bedrockruntime.model.ConverseResponse;
import software.amazon.awssdk.services.bedrockruntime.model.DocumentBlock;
import software.amazon.awssdk.services.bedrockruntime.model.DocumentFormat;
import software.amazon.awssdk.services.bedrockruntime.model.DocumentSource;
import software.amazon.awssdk.services.bedrockruntime.model.InferenceConfiguration;
import software.amazon.awssdk.services.bedrockruntime.model.Message;

import java.util.List;

/**
 * Amazon Bedrock Runtime의 Converse API를 이용해 PDF 문서 + 텍스트 프롬프트를
 * 1회 호출하는 저수준 클라이언트.
 *
 * <p>Python extractor.py의 {@code _get_bedrock_client()} + {@code _converse()}에 대응한다.
 * backend 모듈의 {@code BedrockConverseClient}와 동일한 AWS SDK v2 Converse API 패턴을
 * 사용하지만, 여기서는 Spring 빈이 아니라 CLI에서 직접 생성/해제하는 순수 클래스로 둔다.
 */
public final class BedrockDocumentClient implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(BedrockDocumentClient.class);

    private final BedrockRuntimeClient client;

    public BedrockDocumentClient(String region) {
        this.client = BedrockRuntimeClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
    }

    /**
     * Converse API를 1회 호출하고 모델의 텍스트 응답을 반환한다.
     *
     * @param modelId 호출할 Bedrock 모델 ID
     * @param pdfBytes 첨부할 PDF 원본 바이트. SdkBytes로 감싸 전달하면 SDK가 자동으로
     *                 base64 인코딩해 요청 본문에 담으므로 직접 인코딩할 필요는 없다.
     * @param docName document.name 제약(영숫자/공백/하이픈/괄호/대괄호)을 만족하는 안전한 이름
     * @param prompt 사용자 프롬프트 텍스트
     */
    public String converse(String modelId, byte[] pdfBytes, String docName, String prompt) {
        ContentBlock textBlock = ContentBlock.fromText(prompt);
        ContentBlock documentBlock = ContentBlock.fromDocument(
                DocumentBlock.builder()
                        .format(DocumentFormat.PDF)
                        .name(docName)
                        .source(DocumentSource.builder()
                                .bytes(SdkBytes.fromByteArray(pdfBytes))
                                .build())
                        .build());

        Message message = Message.builder()
                .role(ConversationRole.USER)
                .content(List.of(textBlock, documentBlock))
                .build();

        ConverseRequest request = ConverseRequest.builder()
                .modelId(modelId)
                .messages(message)
                .inferenceConfig(InferenceConfiguration.builder()
                        .maxTokens(4096)
                        .temperature(0f)
                        .build())
                .build();

        long start = System.currentTimeMillis();
        ConverseResponse response = client.converse(request);
        long elapsedMs = System.currentTimeMillis() - start;

        String text = extractText(response);
        log.info("Bedrock Converse 호출 완료 (model={}, elapsed={}ms, responseLength={})",
                modelId, elapsedMs, text.length());
        return text;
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

    @Override
    public void close() {
        client.close();
    }
}
