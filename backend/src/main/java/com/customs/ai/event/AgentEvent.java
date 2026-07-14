package com.customs.ai.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Agent 진행상황 이벤트 하나. SSE로 프론트에 그대로 JSON 직렬화되어 전달된다.
 * frontend-agent의 AgentStatusPanel(진행 상태 ●/✓)과 AgentLogTerminal(터미널 로그)이
 * 동일한 이벤트 스트림을 각자의 방식으로 렌더링한다.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentEvent {

    private String sessionId;
    private String eventId;

    /** ISO-8601 타임스탬프 */
    private String timestamp;

    private AgentEventType type;

    /** 관련된 Tool 이름 (ToolName enum 값). TASK_*, INFO 등에는 없을 수 있다. */
    private String tool;

    /** 사람이 읽는 작업 라벨 (예: "일본 화장품 규정 검색") */
    private String taskLabel;

    /** 상세 메시지 */
    private String message;

    /** 부가 데이터 (선택) */
    private Map<String, Object> data;
}
