package com.customs.ai.provider.impl;

import com.customs.ai.provider.OCRProvider;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.model.*;

import jakarta.annotation.PostConstruct;
import java.util.*;

/**
 * Bedrock Converse API 기반 PDF 텍스트/구조 추출 Provider.
 * Python extractor.py의 Java 포팅 — PDF를 Claude에 직접 전달하여 내용을 추출.
 * MockOCRProvider 대신 실제 서류 업로드 시 사용.
 */
@Component
@Primary
@ConditionalOnProperty(name = "ocr.provider", havingValue = "bedrock", matchIfMissing = false)
public class BedrockConverseOCRProvider implements OCRProvider {

    private static final Logger log = LoggerFactory.getLogger(BedrockConverseOCRProvider.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${aws.bedrock.region:ap-northeast-2}")
    private String region;

    @Value("${aws.bedrock.ocr-model-id:anthropic.claude-3-5-sonnet-20241022-v2:0}")
    private String modelId;

    private BedrockRuntimeClient bedrockClient;

    // 업로드된 파일의 바이트를 임시 보관 (Thread-local로 컨트롤러→Provider 전달)
    private static final ThreadLocal<byte[]> currentFileBytes = new ThreadLocal<>();

    @PostConstruct
    public void init() {
        this.bedrockClient = BedrockRuntimeClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
        log.info("Bedrock Converse OCR Provider 초기화 완료 (region={}, model={})", region, modelId);
    }

    /**
     * 컨트롤러에서 업로드된 파일 바이트를 설정한다.
     * extractText/extractStructuredData 호출 전에 반드시 호출해야 함.
     */
    public static void setFileBytes(byte[] bytes) {
        currentFileBytes.set(bytes);
    }

    public static void clearFileBytes() {
        currentFileBytes.remove();
    }

    @Override
    public String extractText(String filePath, String fileType) {
        byte[] pdfBytes = currentFileBytes.get();
        if (pdfBytes == null || pdfBytes.length == 0) {
            log.warn("PDF 바이트가 설정되지 않았습니다. filePath={}", filePath);
            return "[No file content available]";
        }

        if (!isPdf(fileType)) {
            log.info("PDF가 아닌 파일 타입: {}. 텍스트 추출 스킵.", fileType);
            return "[Non-PDF file: " + filePath + "]";
        }

        try {
            String prompt = "첨부된 PDF 문서의 내용을 그대로 텍스트로 추출해주세요. "
                    + "표가 있으면 구조를 유지하여 텍스트로 변환하세요. "
                    + "설명 없이 문서 내용만 출력하세요.";

            String result = callConverse(pdfBytes, prompt);
            log.info("PDF 텍스트 추출 완료: {}자 (파일: {})", result.length(), filePath);
            return result;
        } catch (Exception e) {
            log.error("Bedrock Converse 텍스트 추출 실패: {}", e.getMessage());
            return "[Extraction failed: " + e.getMessage() + "]";
        }
    }

    @Override
    public Map<String, Object> extractStructuredData(String filePath, String fileType) {
        byte[] pdfBytes = currentFileBytes.get();
        if (pdfBytes == null || pdfBytes.length == 0) {
            return Map.of("error", "PDF 바이트가 설정되지 않았습니다.", "success", false);
        }

        if (!isPdf(fileType)) {
            return Map.of("error", "PDF가 아닌 파일 타입: " + fileType, "success", false);
        }

        try {
            String prompt = "첨부된 PDF는 통관 서류입니다. 문서에서 모든 필드와 값을 추출하여 "
                    + "JSON 객체 하나로 출력하세요.\n\n"
                    + "규칙:\n"
                    + "1. 문서의 각 항목(필드명: 값)을 key-value로 매핑하세요.\n"
                    + "2. 표가 있으면 배열로 표현하세요.\n"
                    + "3. 값을 찾을 수 없는 필드는 null로 채우세요.\n"
                    + "4. JSON만 출력하세요. 다른 텍스트는 포함하지 마세요.";

            String rawResponse = callConverse(pdfBytes, prompt);
            Map<String, Object> parsed = parseJson(rawResponse);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", true);
            result.put("document_type", detectDocumentType(parsed));
            result.put("fields", parsed);
            result.put("raw_response", rawResponse);

            log.info("PDF 구조화 추출 완료: {} 필드 (파일: {})", parsed.size(), filePath);
            return result;
        } catch (Exception e) {
            log.error("Bedrock Converse 구조화 추출 실패: {}", e.getMessage());
            return Map.of("error", e.getMessage(), "success", false);
        }
    }

    private String callConverse(byte[] pdfBytes, String prompt) {
        DocumentBlock document = DocumentBlock.builder()
                .format(DocumentFormat.PDF)
                .name("uploaded-document")
                .source(DocumentSource.builder()
                        .bytes(SdkBytes.fromByteArray(pdfBytes))
                        .build())
                .build();

        ContentBlock textBlock = ContentBlock.fromText(prompt);
        ContentBlock documentBlock = ContentBlock.fromDocument(document);

        Message message = Message.builder()
                .role(ConversationRole.USER)
                .content(textBlock, documentBlock)
                .build();

        ConverseRequest request = ConverseRequest.builder()
                .modelId(modelId)
                .messages(message)
                .inferenceConfig(InferenceConfiguration.builder()
                        .maxTokens(4096)
                        .temperature(0.0f)
                        .build())
                .build();

        ConverseResponse response = bedrockClient.converse(request);

        return response.output().message().content().stream()
                .filter(block -> block.text() != null)
                .map(ContentBlock::text)
                .reduce("", (a, b) -> a + b);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJson(String text) throws Exception {
        String cleaned = text.trim();
        // 코드블록 제거
        if (cleaned.contains("```")) {
            int start = cleaned.indexOf("```");
            int end = cleaned.lastIndexOf("```");
            if (start != end) {
                cleaned = cleaned.substring(start + 3, end).trim();
                if (cleaned.startsWith("json")) {
                    cleaned = cleaned.substring(4).trim();
                }
            }
        }
        // JSON 객체 추출
        if (!cleaned.startsWith("{")) {
            int braceStart = cleaned.indexOf("{");
            int braceEnd = cleaned.lastIndexOf("}");
            if (braceStart != -1 && braceEnd > braceStart) {
                cleaned = cleaned.substring(braceStart, braceEnd + 1);
            }
        }
        return objectMapper.readValue(cleaned, new TypeReference<>() {});
    }

    private String detectDocumentType(Map<String, Object> fields) {
        String keys = fields.keySet().toString().toLowerCase();
        if (keys.contains("invoice") || keys.contains("송장")) return "commercial_invoice";
        if (keys.contains("packing") || keys.contains("포장")) return "packing_list";
        if (keys.contains("origin") || keys.contains("원산지")) return "certificate_of_origin";
        if (keys.contains("export") || keys.contains("수출")) return "export_declaration";
        return "unknown";
    }

    private boolean isPdf(String fileType) {
        return fileType != null && fileType.toLowerCase().contains("pdf");
    }
}
