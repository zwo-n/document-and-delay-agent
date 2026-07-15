package com.customs.ai.tool;

/**
 * Document Agent가 선택할 수 있는 Tool 식별자.
 * {@link com.customs.ai.agent.DocumentAgentOrchestrator}가 이 값을 기준으로
 * 어떤 Tool 구현체를 실행할지 라우팅한다.
 */
public enum ToolName {

    /** Knowledge Base에서 규정/템플릿/필수항목 등을 검색 */
    KNOWLEDGE_SEARCH,

    /** 검색 결과를 근거로 문서를 생성 (JSON + Markdown) */
    GENERATE_DOCUMENT,

    /** 업로드된 파일의 텍스트를 추출 (필요한 경우에만 OCR 사용) */
    OCR,

    /** 문서 하나의 내용을 검증 */
    VALIDATION,

    /** 여러 문서 간 내용을 상호 대조 */
    CONSISTENCY_VALIDATION,

    /** 생성/업로드 결과를 DynamoDB/S3에 저장 */
    STORAGE
}
