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
}
