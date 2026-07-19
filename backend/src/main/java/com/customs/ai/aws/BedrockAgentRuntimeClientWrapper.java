package com.customs.ai.aws;

import java.util.List;
import java.util.Map;

/**
 * Amazon Bedrock Agent Runtime의 {@code InvokeAgent} 호출을 감싸는 인터페이스.
 *
 * <p>실제 구현({@link com.customs.ai.aws.impl.DefaultBedrockAgentRuntimeClientWrapper})은
 * AWS SDK의 {@code BedrockAgentRuntimeAsyncClient}(InvokeAgent는 이벤트 스트림 응답이라
 * 동기 클라이언트에는 없다)를 사용해 실제 Bedrock Agent 리소스를 호출한다.
 *
 * <p>인터페이스로 분리한 이유: (1) 실제 Bedrock Agent 리소스(agent-id/agent-alias-id)가
 * 아직 없는 개발 단계에서도 {@link com.customs.ai.agent.BedrockAgentWorkflowOrchestrator}를
 * 단위 테스트로 검증할 수 있어야 하고, (2) {@code aws.bedrock.agent.enabled=false}인 배포
 * 환경(Agent 리소스를 아직 안 만든 경우)에서는 이 클래스가 전혀 호출되지 않아야 하므로
 * 실제 AWS 클라이언트 초기화 시점(빈 생성)과 호출 시점을 분리해 안전하게 두기 위함이다.
 */
public interface BedrockAgentRuntimeClientWrapper {

    /** {@code aws.bedrock.agent.enabled=true}이고 agent-id/agent-alias-id가 모두 설정되어 있으면 true. */
    boolean isEnabled();

    /**
     * 새 대화(세션)를 시작하거나 이어서, Agent에게 자연어 지시를 보낸다.
     *
     * @param sessionId Bedrock Agent 세션 ID로 그대로 사용한다 (여기서는 워크플로우의
     *                   projectId/sessionId를 그대로 재사용해, 같은 케이스는 항상 같은
     *                   Agent 세션으로 매핑되게 한다).
     * @param inputText Agent에게 보낼 프롬프트. returnControl 결과를 이어붙일 때는
     *                   {@link #continueWithActionResults}를 사용하고 이 메서드는 최초
     *                   호출에만 사용한다.
     */
    AgentInvocationResult invokeAgent(String sessionId, String inputText);

    /**
     * Agent가 {@code returnControl}로 액션 실행을 요청했을 때, 우리 쪽에서 Action Group
     * adapter({@link com.customs.ai.controller.AgentToolsController} 뒤의
     * {@link com.customs.ai.service.AgentToolService})를 실행한 결과를 Agent에게 돌려주고
     * 대화를 이어간다.
     *
     * @param sessionId          최초 호출과 동일한 세션 ID
     * @param invocationId       직전 {@link AgentInvocationResult#returnControl()}에 담겨온 invocationId
     * @param actionResults      함수 이름 -&gt; 실행 결과(JSON 직렬화 가능한 Map) 목록
     */
    AgentInvocationResult continueWithActionResults(String sessionId, String invocationId,
                                                      List<ActionResult> actionResults);

    /** returnControl로 실행해야 하는 함수 호출 요청 하나. */
    record FunctionCallRequest(String actionGroup, String function, Map<String, String> parameters,
                               String apiPath, String httpMethod) {
        public FunctionCallRequest(String actionGroup, String function, Map<String, String> parameters) {
            this(actionGroup, function, parameters, null, null);
        }

        public boolean isApiInvocation() {
            return apiPath != null && !apiPath.isBlank();
        }
    }

    /** continueWithActionResults에 넘길, 우리가 실행한 함수의 결과. */
    record ActionResult(String actionGroup, String function, Map<String, Object> resultBody,
                        String apiPath, String httpMethod) {
        public ActionResult(String actionGroup, String function, Map<String, Object> resultBody) {
            this(actionGroup, function, resultBody, null, null);
        }

        public boolean isApiResult() {
            return apiPath != null && !apiPath.isBlank();
        }
    }

    /** trace 로그 한 줄 (SSE로 그대로 흘려보내기 위한 단순 문자열 표현). */
    record TraceEvent(String kind, String summary) {}

    /**
     * InvokeAgent 한 번의 호출 결과.
     *
     * <p>Agent가 최종 답변을 완료했으면 {@code completionText}가 채워지고
     * {@code returnControl}은 null이다. 반대로 Agent가 Action Group 함수를 호출해야
     * 한다고 판단했으면 {@code returnControl}이 채워지고 {@code completionText}는
     * 비어 있을 수 있다 - 이 경우 호출부가 함수를 실행한 뒤
     * {@link #continueWithActionResults}로 대화를 이어가야 한다.
     */
    record AgentInvocationResult(String completionText, List<TraceEvent> traces,
                                  ReturnControl returnControl) {
        public boolean isAwaitingActionResults() {
            return returnControl != null && !returnControl.functionCalls().isEmpty();
        }
    }

    record ReturnControl(String invocationId, List<FunctionCallRequest> functionCalls) {}
}
