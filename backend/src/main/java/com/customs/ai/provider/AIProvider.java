package com.customs.ai.provider;

import java.util.List;
import java.util.Map;

/**
 * AI 서비스 추상 인터페이스.
 * AWS 매핑: Amazon Bedrock Foundation Models
 * 나중에 Amazon Bedrock으로 교체 가능.
 */
public interface AIProvider {

    /** 수출 정보 기반으로 서류 초안 생성 */
    String generateDocument(String documentType, Map<String, Object> context);

    /** 서류 내용 분석 및 검토 */
    Map<String, Object> analyzeDocument(String documentContent, List<String> rules);

    /** 검토 결과 기반 수정 제안 생성 */
    String generateSuggestion(Map<String, Object> issue);

    /** 검토 보고서 요약 생성 */
    String generateReportSummary(Map<String, Object> caseData, List<Map<String, Object>> issues);

    /**
     * 범용 프롬프트 호출 (지연 예측 등 자유 형식 프롬프트에 사용).
     * Bedrock 연동 시 직접 Claude에 프롬프트를 보내고 응답을 받음.
     * Mock에서는 빈 문자열 반환.
     */
    default String invoke(String prompt) {
        return "";
    }

    /**
     * HS Code와 품목명의 일치 여부를 판정.
     * 로컬 데이터 조회로는 자연어 수준의 매칭이 어렵기 때문에 LLM에 위임.
     */
    default HsCodeValidationResult validateHsCode(String itemName, String hsCode,
                                                   String hsCodeDescription, List<String> categoryNames) {
        return new HsCodeValidationResult("uncertain", "AI 검증 미지원 (Mock 모드)");
    }

    /** HS Code 검증 결과 레코드 */
    record HsCodeValidationResult(String judgment, String reason) {}
}
