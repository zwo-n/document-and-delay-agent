package com.customs.ai.service;

import com.customs.ai.agent.DocumentAgentOrchestrator;
import com.customs.ai.dto.agent.AgentRequest;
import com.customs.ai.dto.agent.AgentResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Document Agent 서비스 계층.
 *
 * <p>Controller와 Agent(orchestration) 사이를 분리하는 얇은 파사드다.
 * 요구사항의 "controller / service / agent / tool" 계층 구조를 따르기 위해,
 * Controller는 이 Service만 알고 {@link DocumentAgentOrchestrator}(agent 계층)에는
 * 직접 의존하지 않는다. 예외를 잡아 로그를 남기고 표준 에러 응답으로 변환하는
 * 책임도 이 계층이 담당한다.
 */
@Service
public class DocumentAgentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentAgentService.class);

    private final DocumentAgentOrchestrator orchestrator;

    public DocumentAgentService(DocumentAgentOrchestrator orchestrator) {
        this.orchestrator = orchestrator;
    }

    public AgentResponse handle(AgentRequest request) {
        try {
            return orchestrator.handle(request);
        } catch (Exception e) {
            log.error("Document Agent 처리 실패 (message={})", request.getMessage(), e);
            return errorResponse(e);
        }
    }

    public AgentResponse handleWithFile(AgentRequest request, String fileName, String contentType, byte[] fileContent) {
        try {
            return orchestrator.handleWithFile(request, fileName, contentType, fileContent);
        } catch (Exception e) {
            log.error("Document Agent 파일 처리 실패 (message={}, file={})", request.getMessage(), fileName, e);
            return errorResponse(e);
        }
    }

    private AgentResponse errorResponse(Exception e) {
        return AgentResponse.builder()
                .summary("요청을 처리하는 중 오류가 발생했습니다: " + e.getMessage())
                .build();
    }
}
