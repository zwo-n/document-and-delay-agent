package com.customs.ai.extract.schema;

/**
 * 알 수 없는 doc_type(schemas.py의 DOCUMENT_SCHEMAS에 등록되지 않은 key)을
 * 조회했을 때 발생시키는 예외.
 *
 * <p>Python의 {@code get_document_type()}이 발생시키는
 * {@code KeyError(f"알 수 없는 문서 타입입니다: {doc_type}")}에 대응한다.
 */
public class UnknownDocumentTypeException extends RuntimeException {

    public UnknownDocumentTypeException(String docType) {
        super("알 수 없는 문서 타입입니다: " + docType);
    }
}
