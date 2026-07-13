package com.customs.ai.provider;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 규정 원문 텍스트 제공 인터페이스.
 * 서류 내용 검증 시 규정 원문을 컨텍스트로 제공하기 위한 추상 계층.
 */
public interface RegulationTextProvider {

    Optional<String> getRegulationText(String lawName);

    Map<String, String> getRegulationTextsByHsCode(String hsCode, boolean isImport);

    Optional<String> getFieldValidationRule(String category, String fieldName);

    List<ContentValidationResult> validateDocumentContent(
            String documentContent, List<String> regulationTexts, String documentType);

    boolean isAvailable();

    record ContentValidationResult(
            String severity,
            String issueType,
            String message,
            String regulationReference,
            String suggestion,
            int errorScore
    ) {}
}
