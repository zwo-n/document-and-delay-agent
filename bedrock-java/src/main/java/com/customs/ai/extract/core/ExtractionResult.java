package com.customs.ai.extract.core;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 추출/생성 계열 함수들의 공통 반환 형태.
 *
 * <p>Python extractor.py의 각 함수가 반환하는 dict
 * ({@code {"doc_type", "success", "data", "error", "mock", "raw_response"}} 등)에 대응한다.
 * 함수에 따라 일부 필드(docType, mock)는 사용되지 않을 수 있다 (그 경우 null/false로 둔다).
 */
public final class ExtractionResult {

    private final String docType;
    private final boolean success;
    private final JsonNode data;
    private final String error;
    private final boolean mock;
    private final String rawResponse;

    private ExtractionResult(String docType, boolean success, JsonNode data, String error,
                              boolean mock, String rawResponse) {
        this.docType = docType;
        this.success = success;
        this.data = data;
        this.error = error;
        this.mock = mock;
        this.rawResponse = rawResponse;
    }

    public static ExtractionResult success(String docType, JsonNode data, boolean mock, String rawResponse) {
        return new ExtractionResult(docType, true, data, null, mock, rawResponse);
    }

    public static ExtractionResult failure(String docType, String error, boolean mock, String rawResponse) {
        return new ExtractionResult(docType, false, null, error, mock, rawResponse);
    }

    public String getDocType() {
        return docType;
    }

    public boolean isSuccess() {
        return success;
    }

    public JsonNode getData() {
        return data;
    }

    public String getError() {
        return error;
    }

    public boolean isMock() {
        return mock;
    }

    public String getRawResponse() {
        return rawResponse;
    }
}
