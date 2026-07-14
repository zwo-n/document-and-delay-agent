package com.customs.ai.event;

/**
 * Agent가 프론트엔드에 진행상황을 알리는 이벤트 종류.
 * Tool이 나중에 추가되어도 프론트는 이 타입 기준으로 범용 렌더링을 하므로 수정이 필요 없다.
 */
public enum AgentEventType {

    /** 하나의 논리적 작업 단계 시작 (예: "Step2 검토 시작") */
    TASK_STARTED,

    /** 작업 단계 완료 */
    TASK_COMPLETED,

    /** 개별 Tool 실행 시작 (예: KNOWLEDGE_SEARCH 호출) */
    TOOL_STARTED,

    /** 개별 Tool 실행 완료 */
    TOOL_COMPLETED,

    /** 일반 정보성 로그 */
    INFO,

    /** 경고 (예: HS Code 불일치 발견) */
    WARNING,

    /** 오류 */
    ERROR
}
