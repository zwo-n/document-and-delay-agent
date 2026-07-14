package com.customs.ai.controller;

import com.customs.ai.event.AgentEvent;
import com.customs.ai.event.AgentEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * Agent 실행 진행상황을 Server-Sent Events로 실시간 전달하는 스트림 엔드포인트.
 * frontend-agent는 이 엔드포인트에 브라우저 내장 EventSource로 연결해
 * AgentStatusPanel(상태)과 AgentLogTerminal(로그)을 동시에 갱신한다.
 */
@RestController
@RequestMapping("/api/workflow/sessions")
public class AgentStreamController {

    private static final Logger log = LoggerFactory.getLogger(AgentStreamController.class);

    private final AgentEventPublisher eventPublisher;

    public AgentStreamController(AgentEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    /** 실시간 이벤트 스트림. 연결 즉시 지금까지 쌓인 로그를 replay한 뒤, 이후 발생하는 이벤트를 push한다. */
    @GetMapping("/{sessionId}/stream")
    public SseEmitter stream(@PathVariable String sessionId) {
        log.info("[AgentStreamController] SSE 연결: sessionId={}", sessionId);
        return eventPublisher.subscribe(sessionId);
    }

    /** 폴백/디버깅용: SSE 연결이 여의치 않을 때 지금까지의 로그를 한 번에 가져온다. */
    @GetMapping("/{sessionId}/events")
    public List<AgentEvent> getEvents(@PathVariable String sessionId) {
        return eventPublisher.getEvents(sessionId);
    }
}
