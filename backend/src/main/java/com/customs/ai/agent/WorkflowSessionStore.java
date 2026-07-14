package com.customs.ai.agent;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** WorkflowSession의 인메모리 저장소. */
@Component
public class WorkflowSessionStore {

    private final Map<String, WorkflowSession> sessions = new ConcurrentHashMap<>();

    public WorkflowSession getOrCreate(String sessionId) {
        return sessions.computeIfAbsent(sessionId, WorkflowSession::new);
    }

    public Optional<WorkflowSession> find(String sessionId) {
        return Optional.ofNullable(sessions.get(sessionId));
    }
}
