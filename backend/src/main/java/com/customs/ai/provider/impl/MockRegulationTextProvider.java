package com.customs.ai.provider.impl;

import com.customs.ai.provider.RegulationTextProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 규정 텍스트 제공자의 Mock 구현.
 * S3에서 텍스트 추출이 완료되기 전까지 사용.
 */
@Component
@ConditionalOnProperty(name = "regulation.provider", havingValue = "mock", matchIfMissing = true)
public class MockRegulationTextProvider implements RegulationTextProvider {

    private static final Logger log = LoggerFactory.getLogger(MockRegulationTextProvider.class);

    public MockRegulationTextProvider() {
        log.info("Mock 규정 텍스트 제공자 초기화 (서류 내용 검증 비활성 상태)");
    }

    @Override
    public Optional<String> getRegulationText(String lawName) {
        return Optional.empty();
    }

    @Override
    public Map<String, String> getRegulationTextsByHsCode(String hsCode, boolean isImport) {
        return Collections.emptyMap();
    }

    @Override
    public Optional<String> getFieldValidationRule(String category, String fieldName) {
        return Optional.empty();
    }

    @Override
    public List<ContentValidationResult> validateDocumentContent(
            String documentContent, List<String> regulationTexts, String documentType) {
        return Collections.emptyList();
    }

    @Override
    public boolean isAvailable() {
        return false;
    }
}
