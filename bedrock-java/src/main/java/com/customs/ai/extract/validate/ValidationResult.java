package com.customs.ai.extract.validate;

import java.util.List;

/**
 * 문서 추출 결과에 대한 검증 결과.
 *
 * <p>Python validator.py의 {@code validate_extraction()}이 반환하는
 * {@code {"doc_type", "valid", "missing_fields"}} dict에 대응한다.
 */
public final class ValidationResult {

    private final String docType;
    private final boolean valid;
    private final List<String> missingFields;

    public ValidationResult(String docType, boolean valid, List<String> missingFields) {
        this.docType = docType;
        this.valid = valid;
        this.missingFields = missingFields;
    }

    public String getDocType() {
        return docType;
    }

    public boolean isValid() {
        return valid;
    }

    public List<String> getMissingFields() {
        return missingFields;
    }
}
