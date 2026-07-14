package com.customs.ai.agent;

import com.customs.ai.dto.workflow.PredictionResultResponse;
import com.customs.ai.event.AgentEventPublisher;
import com.customs.ai.model.Project;
import com.customs.ai.repository.ProjectRepository;
import com.customs.ai.service.RiskPredictionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/**
 * Prediction Agent. 최종 확정 문서를 기반으로 지연 위험도/예상 통관 기간/위험 원인을 예측한다.
 *
 * <p>기존 {@link RiskPredictionService}(규칙 기반 스코어링 + 선택적 Bedrock 종합판단)를
 * 그대로 재사용하는 얇은 래퍼다. 새로운 예측 로직을 만들지 않고, 진행상황 이벤트 발행만 추가한다.
 * (설계 문서에서 확인했듯 이 서비스는 이미 존재하는 "Delay Prediction Process"이며,
 * 이번 리팩토링에서 별도의 DelayPredictionTool을 새로 만들지 않기로 했다 - Missing Tool Report 참고.)
 */
@Component
public class PredictionAgentOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(PredictionAgentOrchestrator.class);

    private final ProjectRepository projectRepository;
    private final RiskPredictionService riskPredictionService;
    private final WorkflowSessionStore sessionStore;
    private final AgentEventPublisher events;

    public PredictionAgentOrchestrator(ProjectRepository projectRepository,
                                        RiskPredictionService riskPredictionService,
                                        WorkflowSessionStore sessionStore,
                                        AgentEventPublisher events) {
        this.projectRepository = projectRepository;
        this.riskPredictionService = riskPredictionService;
        this.sessionStore = sessionStore;
        this.events = events;
    }

    @SuppressWarnings("unchecked")
    public PredictionResultResponse predict(String sessionId) {
        Project project = projectRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "세션(프로젝트)을 찾을 수 없습니다: " + sessionId));

        WorkflowSession session = sessionStore.getOrCreate(sessionId);
        session.setCurrentStep(WorkflowSession.Step.PREDICTION);

        events.taskStarted(sessionId, "Prediction Agent 실행", "최종 확정 문서를 기반으로 지연 위험도를 예측합니다.");
        try {
            events.toolStarted(sessionId, "RISK_PREDICTION", "지연 위험도 예측", "과거 유사 건, 검증 이슈, 세관장확인 대상 여부를 종합 분석 중");
            Map<String, Object> result = riskPredictionService.predict(project);
            events.toolCompleted(sessionId, "RISK_PREDICTION", "지연 위험도 예측",
                    String.format("위험 등급: %s, 예상 소요: %s", result.get("risk_level"), result.get("expected_duration")));

            if ("high".equals(result.get("risk_level"))) {
                events.warning(sessionId, "지연 위험도가 높음으로 예측되었습니다.");
            }

            events.taskCompleted(sessionId, "Prediction Agent 실행", "예측이 완료되었습니다.");
            return toResponse(sessionId, result);
        } finally {
            events.complete(sessionId);
        }
    }

    public boolean exists(String sessionId) {
        return riskPredictionService.getPrediction(sessionId).isPresent();
    }

    public PredictionResultResponse getExisting(String sessionId) {
        return riskPredictionService.getPrediction(sessionId)
                .map(pr -> PredictionResultResponse.builder()
                        .sessionId(sessionId)
                        .riskScore(pr.getRisk() != null ? (int) Math.round(pr.getRisk() * 100) : null)
                        .riskLevel(levelFromRisk(pr.getRisk()))
                        .reasons(pr.getReason() != null ? List.of(pr.getReason()) : List.of())
                        .expectedIssues(List.of())
                        .expectedDuration(pr.getExpectedDays() != null ? pr.getExpectedDays() + "일" : null)
                        .totalIssues(null)
                        .highSeverityCount(null)
                        .mediumSeverityCount(null)
                        .build())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "예측 결과가 없습니다."));
    }

    @SuppressWarnings("unchecked")
    private PredictionResultResponse toResponse(String sessionId, Map<String, Object> result) {
        return PredictionResultResponse.builder()
                .sessionId(sessionId)
                .riskScore(toInt(result.get("risk_score")))
                .riskLevel((String) result.get("risk_level"))
                .reasons((List<String>) result.getOrDefault("reasons", List.of()))
                .expectedIssues((List<String>) result.getOrDefault("expected_issues", List.of()))
                .expectedDuration((String) result.get("expected_duration"))
                .totalIssues(toInt(result.get("total_issues")))
                .highSeverityCount(toInt(result.get("high_severity_count")))
                .mediumSeverityCount(toInt(result.get("medium_severity_count")))
                .build();
    }

    private Integer toInt(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : null;
    }

    private String levelFromRisk(Double risk) {
        if (risk == null) return "low";
        if (risk >= 0.6) return "high";
        if (risk >= 0.3) return "medium";
        return "low";
    }
}
