package com.customs.ai.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Agent 실행 이벤트를 세션(=projectId)별로 기록하고, 연결된 SSE 클라이언트에 실시간으로 push한다.
 *
 * <p>저장은 인메모리로만 한다 (서버 재시작 시 진행 중 세션의 로그는 소실되지만,
 * 워크플로우 자체는 DynamoDB에 결과가 남으므로 재조회는 가능하다). 새 DynamoDB 테이블은
 * 만들지 않기로 결정했다.
 *
 * <p>WebSocket/STOMP 대신 SSE를 쓴 이유: 서버→클라이언트 단방향 스트리밍만 필요하고,
 * Spring MVC 기본 기능({@link SseEmitter})과 브라우저 내장 EventSource만으로 충분해
 * 신규 의존성이 필요 없다.
 */
@Component
public class AgentEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(AgentEventPublisher.class);
    private static final DateTimeFormatter TS = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** sessionId -> 지금까지 발생한 이벤트 전체 (재접속/새로고침 시 replay 용도) */
    private final Map<String, List<AgentEvent>> eventLog = new ConcurrentHashMap<>();

    /** sessionId -> 현재 연결된 SSE emitter 목록 (같은 세션을 여러 탭에서 볼 수 있도록 리스트로 관리) */
    private final Map<String, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    /** 새 SSE 연결을 등록하고, 그동안 쌓인 로그를 즉시 replay한다. */
    public SseEmitter subscribe(String sessionId) {
        SseEmitter emitter = new SseEmitter(0L); // 타임아웃 없음 (워크플로우가 끝날 때 명시적으로 complete)
        emitters.computeIfAbsent(sessionId, k -> new CopyOnWriteArrayList<>()).add(emitter);

        emitter.onCompletion(() -> removeEmitter(sessionId, emitter));
        emitter.onTimeout(() -> removeEmitter(sessionId, emitter));
        emitter.onError(e -> removeEmitter(sessionId, emitter));

        for (AgentEvent past : eventLog.getOrDefault(sessionId, List.of())) {
            sendSafely(emitter, past);
        }
        return emitter;
    }

    public void publish(String sessionId, AgentEventType type, String tool, String taskLabel,
                         String message, Map<String, Object> data) {
        AgentEvent event = AgentEvent.builder()
                .sessionId(sessionId)
                .eventId(UUID.randomUUID().toString())
                .timestamp(LocalDateTime.now().format(TS))
                .type(type)
                .tool(tool)
                .taskLabel(taskLabel)
                .message(message)
                .data(data)
                .build();

        logToCloudWatch(event);

        eventLog.computeIfAbsent(sessionId, k -> new CopyOnWriteArrayList<>()).add(event);

        List<SseEmitter> subscribers = emitters.get(sessionId);
        if (subscribers == null) return;
        for (SseEmitter emitter : subscribers) {
            sendSafely(emitter, event);
        }
    }

    /**
     * Agent 이벤트를 SLF4J로 구조화된 JSON 한 줄 로그로 남긴다.
     *
     * <p>지금까지는 이벤트가 인메모리 리스트에만 쌓여서 서버가 재시작되면 세션 실행 이력이
     * 전부 사라졌다. 이 로그 한 줄이면 배포 환경(EC2 + CloudWatch Agent, 또는 ECS의
     * awslogs 드라이버)에서 별도 코드 변경 없이 CloudWatch Logs에 영구적으로 쌓이게 된다.
     *
     * <p>MDC에 sessionId/eventType/tool을 넣어두면 CloudWatch Logs Insights에서
     * {@code fields sessionId, type, tool, message | filter sessionId = "..."} 같은 쿼리로
     * 특정 케이스의 전체 실행 이력을 재구성하거나, {@code filter type = "ERROR"}로 에러만
     * 모아보는 Metric Filter/Alarm을 구성할 수 있다.
     */
    private void logToCloudWatch(AgentEvent event) {
        MDC.put("sessionId", event.getSessionId());
        MDC.put("eventType", event.getType() != null ? event.getType().name() : "");
        MDC.put("tool", event.getTool() != null ? event.getTool() : "");
        try {
            String json = objectMapper.writeValueAsString(event);
            if (event.getType() == AgentEventType.ERROR) {
                log.error("AGENT_EVENT {}", json);
            } else if (event.getType() == AgentEventType.WARNING) {
                log.warn("AGENT_EVENT {}", json);
            } else {
                log.info("AGENT_EVENT {}", json);
            }
        } catch (Exception e) {
            log.warn("[AgentEventPublisher] 이벤트 로그 직렬화 실패: {}", e.getMessage());
        } finally {
            MDC.remove("sessionId");
            MDC.remove("eventType");
            MDC.remove("tool");
        }
    }

    public void taskStarted(String sessionId, String taskLabel, String message) {
        publish(sessionId, AgentEventType.TASK_STARTED, null, taskLabel, message, null);
    }

    public void taskCompleted(String sessionId, String taskLabel, String message) {
        publish(sessionId, AgentEventType.TASK_COMPLETED, null, taskLabel, message, null);
    }

    public void toolStarted(String sessionId, String tool, String taskLabel, String message) {
        publish(sessionId, AgentEventType.TOOL_STARTED, tool, taskLabel, message, null);
    }

    public void toolCompleted(String sessionId, String tool, String taskLabel, String message) {
        publish(sessionId, AgentEventType.TOOL_COMPLETED, tool, taskLabel, message, null);
    }

    public void info(String sessionId, String message) {
        publish(sessionId, AgentEventType.INFO, null, null, message, null);
    }

    public void warning(String sessionId, String message) {
        publish(sessionId, AgentEventType.WARNING, null, null, message, null);
    }

    public void error(String sessionId, String message) {
        publish(sessionId, AgentEventType.ERROR, null, null, message, null);
    }

    /** 워크플로우 단계가 완전히 끝났을 때 연결된 모든 emitter를 정상 종료한다 (클라이언트의 EventSource도 close됨). */
    public void complete(String sessionId) {
        List<SseEmitter> subscribers = emitters.get(sessionId);
        if (subscribers == null) return;
        for (SseEmitter emitter : subscribers) {
            try {
                emitter.complete();
            } catch (Exception e) {
                log.debug("[AgentEventPublisher] emitter complete 중 무시 가능한 예외: {}", e.getMessage());
            }
        }
        subscribers.clear();
    }

    /** 폴백/디버깅용: 세션의 전체 이벤트 로그를 반환한다. */
    public List<AgentEvent> getEvents(String sessionId) {
        return eventLog.getOrDefault(sessionId, List.of());
    }

    private void sendSafely(SseEmitter emitter, AgentEvent event) {
        try {
            emitter.send(SseEmitter.event().name("agent-event").data(event));
        } catch (IOException e) {
            log.debug("[AgentEventPublisher] SSE 전송 실패, emitter 제거: {}", e.getMessage());
            removeEmitter(event.getSessionId(), emitter);
        }
    }

    private void removeEmitter(String sessionId, SseEmitter emitter) {
        List<SseEmitter> subscribers = emitters.get(sessionId);
        if (subscribers != null) {
            subscribers.remove(emitter);
        }
    }
}
