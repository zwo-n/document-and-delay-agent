package com.customs.ai.provider;

import java.util.List;
import java.util.Map;

/**
 * 규정 검색 추상 인터페이스.
 * AWS 매핑: Amazon Bedrock Knowledge Base + OpenSearch Serverless Vector Store
 * 나중에 Bedrock Knowledge Base로 교체 가능.
 */
public interface RegulationSearchProvider {

    /** 국가, 품목, HS Code 기반 관련 규정 검색 */
    List<Map<String, Object>> searchRegulations(String importCountry, String itemCategory, String hsCode);

    /** 필요 서류 목록 조회 */
    List<Map<String, Object>> getRequiredDocuments(String exportCountry, String importCountry, String itemCategory, String hsCode);
}
