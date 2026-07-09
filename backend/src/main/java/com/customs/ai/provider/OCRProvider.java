package com.customs.ai.provider;

import java.util.Map;

/**
 * OCR 서비스 추상 인터페이스.
 * AWS 매핑: Amazon Textract
 * 나중에 Amazon Textract로 교체 가능.
 */
public interface OCRProvider {

    /** 파일에서 텍스트 추출 */
    String extractText(String filePath, String fileType);

    /** 파일에서 구조화된 데이터 추출 (테이블, 필드 등) */
    Map<String, Object> extractStructuredData(String filePath, String fileType);
}
