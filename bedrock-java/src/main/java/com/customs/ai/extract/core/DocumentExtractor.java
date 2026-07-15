package com.customs.ai.extract.core;

import com.customs.ai.extract.bedrock.BedrockDocumentClient;
import com.customs.ai.extract.bedrock.DocumentNameSanitizer;
import com.customs.ai.extract.config.EnvConfig;
import com.customs.ai.extract.mock.MockDataGenerator;
import com.customs.ai.extract.prompt.PromptBuilder;
import com.customs.ai.extract.schema.DocSchema;
import com.customs.ai.extract.schema.Schemas;
import com.customs.ai.extract.schema.UnknownDocumentTypeException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Bedrock(Claude) 기반 통관 서류 정보 추출의 진입점.
 *
 * <p>Python bedrock/extractor.py 전체를 옮긴 것이다. 세 가지 목적의 파이프라인을 모두 포함한다.
 *
 * <ul>
 *   <li>목적 A: {@link #extractDocument}, {@link #callBedrock}, {@link #callBedrockMock} -
 *       schemas.py의 DOCUMENT_SCHEMAS 기준 값 추출.
 *   <li>목적 B: {@link #extractTemplateStructure} - 견본 서식에서 필드 구조(템플릿) 추출.
 *   <li>목적 C: {@link #extractValuesFromTemplate}, {@link #extractValuesWithTemplate},
 *       {@link #extractValuesWithTemplateMock} - templates/*.json 필드 구조 기준 값 추출.
 * </ul>
 *
 * <p>USE_MOCK 환경변수 값에 따라 실제 Bedrock 호출과 Mock 호출 중 하나로 위임하는 진입점
 * 함수들을 두어, 호출부 코드가 Mock/실제 여부를 신경 쓰지 않도록 한다.
 */
public final class DocumentExtractor {

    private static final int MAX_JSON_RETRIES = 1;

    private DocumentExtractor() {
    }

    // -----------------------------------------------------------------
    // 목적 A: schemas.py 기준 값 추출
    // -----------------------------------------------------------------

    /** USE_MOCK 환경변수 값에 따라 callBedrock 또는 callBedrockMock을 호출한다. */
    public static ExtractionResult extractDocument(String pdfPath, String docType) {
        if (EnvConfig.isMockMode()) {
            return callBedrockMock(pdfPath, docType);
        }
        return callBedrock(pdfPath, docType);
    }

    /**
     * 실제 Amazon Bedrock Converse API를 호출해 PDF에서 정보를 추출한다.
     * JSON 파싱에 실패하면 모델에게 오류를 알리고 1회 재시도한다.
     */
    public static ExtractionResult callBedrock(String pdfPath, String docType) {
        Path path = Path.of(pdfPath);
        if (!Files.isRegularFile(path)) {
            return ExtractionResult.failure(docType, "파일을 찾을 수 없습니다: " + pdfPath, false, null);
        }

        DocSchema schema;
        try {
            schema = Schemas.getSchema(docType);
        } catch (UnknownDocumentTypeException e) {
            return ExtractionResult.failure(docType, e.getMessage(), false, null);
        }

        byte[] pdfBytes;
        try {
            pdfBytes = Files.readAllBytes(path);
        } catch (IOException e) {
            return ExtractionResult.failure(docType, "파일 읽기 실패: " + e.getMessage(), false, null);
        }

        String docName = DocumentNameSanitizer.buildSafeDocName(docType);
        String prompt = PromptBuilder.buildPrompt(docType);
        String modelId = EnvConfig.getModelId();

        String lastRawResponse = null;
        String lastError = null;

        try (BedrockDocumentClient client = new BedrockDocumentClient(EnvConfig.getRegion())) {
            for (int attempt = 0; attempt <= MAX_JSON_RETRIES; attempt++) {
                String rawResponse;
                try {
                    if (attempt == 0) {
                        rawResponse = client.converse(modelId, pdfBytes, docName, prompt);
                    } else {
                        String retryPrompt = PromptBuilder.buildRetryPrompt(prompt, lastRawResponse);
                        rawResponse = client.converse(modelId, pdfBytes, docName, retryPrompt);
                    }
                } catch (Exception e) {
                    lastError = "Bedrock 호출 실패: " + e.getMessage();
                    break;
                }

                lastRawResponse = rawResponse;
                try {
                    JsonNode data = JsonExtractor.extractJson(rawResponse);
                    return ExtractionResult.success(docType, data, false, rawResponse);
                } catch (JsonProcessingException e) {
                    lastError = "JSON 파싱 실패: " + e.getMessage();
                }
            }
        }

        return ExtractionResult.failure(docType, lastError, false, lastRawResponse);
    }

    /**
     * 실제 AWS 호출 없이, 스키마에 맞는 더미 JSON을 생성해 반환한다.
     * callBedrock()과 동일한 입출력 형태를 가지므로, 호출부에서는 두 함수를 구분 없이 바꿔 쓸 수 있다.
     */
    public static ExtractionResult callBedrockMock(String pdfPath, String docType) {
        Path path = Path.of(pdfPath);
        if (!Files.isRegularFile(path)) {
            return ExtractionResult.failure(docType, "파일을 찾을 수 없습니다: " + pdfPath, true, null);
        }

        DocSchema schema;
        try {
            schema = Schemas.getSchema(docType);
        } catch (UnknownDocumentTypeException e) {
            return ExtractionResult.failure(docType, e.getMessage(), true, null);
        }

        sleepRandomly();

        JsonNode data = MockDataGenerator.mockDataForSchema(schema, 0);
        return ExtractionResult.success(docType, data, true, null);
    }

    // -----------------------------------------------------------------
    // 목적 B: 견본 서식에서 필드 구조(템플릿) 추출
    // -----------------------------------------------------------------

    /**
     * PDF 견본 서식에서 값이 아닌 "필드 구조(템플릿)"를 추출한다.
     * 실제 Amazon Bedrock Converse API만 호출하며(Mock 모드 없음), 스키마 초안을 만들기 위한
     * 1회성 분석 작업이므로 실제 문서 내용을 읽어야만 의미가 있기 때문이다.
     *
     * @param pdfPath 분석할 견본 서식 PDF 경로
     * @param docLabel 문서 종류를 설명하는 한글 라벨 (예: "상업송장 (Commercial Invoice)")
     * @param docName Bedrock document.name 파라미터로 사용할 안전한 영문 이름.
     *                null이면 docLabel로부터 안전한 이름을 유추한다.
     */
    public static ExtractionResult extractTemplateStructure(String pdfPath, String docLabel, String docName) {
        Path path = Path.of(pdfPath);
        if (!Files.isRegularFile(path)) {
            return ExtractionResult.failure(null, "파일을 찾을 수 없습니다: " + pdfPath, false, null);
        }

        byte[] pdfBytes;
        try {
            pdfBytes = Files.readAllBytes(path);
        } catch (IOException e) {
            return ExtractionResult.failure(null, "파일 읽기 실패: " + e.getMessage(), false, null);
        }

        String safeDocName = docName != null ? docName : DocumentNameSanitizer.sanitizeTemplateDocName(docLabel);
        String prompt = PromptBuilder.buildTemplateExtractionPrompt(docLabel);
        String modelId = EnvConfig.getModelId();

        String lastRawResponse = null;
        String lastError = null;

        try (BedrockDocumentClient client = new BedrockDocumentClient(EnvConfig.getRegion())) {
            for (int attempt = 0; attempt <= MAX_JSON_RETRIES; attempt++) {
                String rawResponse;
                try {
                    if (attempt == 0) {
                        rawResponse = client.converse(modelId, pdfBytes, safeDocName, prompt);
                    } else {
                        String retryPrompt = PromptBuilder.buildRetryPrompt(prompt, lastRawResponse);
                        rawResponse = client.converse(modelId, pdfBytes, safeDocName, retryPrompt);
                    }
                } catch (Exception e) {
                    lastError = "Bedrock 호출 실패: " + e.getMessage();
                    break;
                }

                lastRawResponse = rawResponse;
                try {
                    JsonNode data = JsonExtractor.extractJson(rawResponse);
                    return ExtractionResult.success(null, data, false, rawResponse);
                } catch (JsonProcessingException e) {
                    lastError = "JSON 파싱 실패: " + e.getMessage();
                }
            }
        }

        return ExtractionResult.failure(null, lastError, false, lastRawResponse);
    }

    // -----------------------------------------------------------------
    // 목적 C: templates/*.json 필드 구조 기준 값 추출
    // -----------------------------------------------------------------

    /** USE_MOCK 환경변수 값에 따라 extractValuesWithTemplate 또는 extractValuesWithTemplateMock을 호출한다. */
    public static ExtractionResult extractValuesFromTemplate(String pdfPath, JsonNode templateData, String docName) {
        if (EnvConfig.isMockMode()) {
            return extractValuesWithTemplateMock(pdfPath, templateData);
        }
        return extractValuesWithTemplate(pdfPath, templateData, docName);
    }

    /**
     * templates/*.json 의 필드 구조를 기준으로, 완성된 문서 PDF에서 실제 값을 추출한다
     * (실제 Amazon Bedrock Converse API 호출).
     */
    public static ExtractionResult extractValuesWithTemplate(String pdfPath, JsonNode templateData, String docName) {
        Path path = Path.of(pdfPath);
        if (!Files.isRegularFile(path)) {
            return ExtractionResult.failure(null, "파일을 찾을 수 없습니다: " + pdfPath, false, null);
        }

        byte[] pdfBytes;
        try {
            pdfBytes = Files.readAllBytes(path);
        } catch (IOException e) {
            return ExtractionResult.failure(null, "파일 읽기 실패: " + e.getMessage(), false, null);
        }

        String docTypeLabel = templateData.path("document_type").asText("Document");
        String safeDocName = docName != null ? docName : DocumentNameSanitizer.sanitizeTemplateDocName(docTypeLabel);
        String prompt = PromptBuilder.buildValueExtractionPromptFromTemplate(templateData);
        String modelId = EnvConfig.getModelId();

        String lastRawResponse = null;
        String lastError = null;

        try (BedrockDocumentClient client = new BedrockDocumentClient(EnvConfig.getRegion())) {
            for (int attempt = 0; attempt <= MAX_JSON_RETRIES; attempt++) {
                String rawResponse;
                try {
                    if (attempt == 0) {
                        rawResponse = client.converse(modelId, pdfBytes, safeDocName, prompt);
                    } else {
                        String retryPrompt = PromptBuilder.buildRetryPrompt(prompt, lastRawResponse);
                        rawResponse = client.converse(modelId, pdfBytes, safeDocName, retryPrompt);
                    }
                } catch (Exception e) {
                    lastError = "Bedrock 호출 실패: " + e.getMessage();
                    break;
                }

                lastRawResponse = rawResponse;
                try {
                    JsonNode data = JsonExtractor.extractJson(rawResponse);
                    return ExtractionResult.success(null, data, false, rawResponse);
                } catch (JsonProcessingException e) {
                    lastError = "JSON 파싱 실패: " + e.getMessage();
                }
            }
        }

        return ExtractionResult.failure(null, lastError, false, lastRawResponse);
    }

    /**
     * 실제 AWS 호출 없이, templates/*.json 필드 구조에 맞는 더미 값을 생성해 반환한다.
     * extractValuesWithTemplate()과 동일한 입출력 형태를 가지므로, 호출부에서는
     * 두 함수를 구분 없이 바꿔 쓸 수 있다.
     */
    public static ExtractionResult extractValuesWithTemplateMock(String pdfPath, JsonNode templateData) {
        Path path = Path.of(pdfPath);
        if (!Files.isRegularFile(path)) {
            return ExtractionResult.failure(null, "파일을 찾을 수 없습니다: " + pdfPath, true, null);
        }

        sleepRandomly();

        JsonNode fields = templateData.get("fields");
        JsonNode data = MockDataGenerator.mockDataForTemplateFields(fields, 0);
        return ExtractionResult.success(null, data, true, null);
    }

    /** 약간의 처리 시간을 흉내내어 배치 테스트 로그의 소요 시간 측정이 의미있게 보이도록 함. */
    private static void sleepRandomly() {
        try {
            long millis = 50 + (long) (Math.random() * 150);
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
