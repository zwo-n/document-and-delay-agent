package com.customs.ai.aws.impl;

import com.customs.ai.aws.BedrockAgentRuntimeClientWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockagentruntime.BedrockAgentRuntimeAsyncClient;
import software.amazon.awssdk.services.bedrockagentruntime.model.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * {@link BedrockAgentRuntimeClientWrapper}의 실제 AWS 구현체.
 *
 * <p>{@code InvokeAgent}는 이벤트 스트림 응답이라 동기 클라이언트({@code BedrockAgentRuntimeClient})에는
 * 존재하지 않고, 비동기 클라이언트({@code BedrockAgentRuntimeAsyncClient})로만 호출할 수 있다.
 * 이 클래스는 그 비동기 스트리밍 API를 감싸서, 호출부(Orchestrator)에는 "다 받은 뒤의 결과"만
 * 동기적으로 반환하는 단순한 인터페이스를 제공한다 (Orchestrator가 리액티브 스트림을 직접
 * 다룰 필요가 없도록).
 */
@Component
public class DefaultBedrockAgentRuntimeClientWrapper implements BedrockAgentRuntimeClientWrapper {

    private static final Logger log = LoggerFactory.getLogger(DefaultBedrockAgentRuntimeClientWrapper.class);

    @Value("${aws.bedrock.agent.enabled:false}")
    private boolean enabled;

    @Value("${aws.bedrock.agent.region:ap-northeast-2}")
    private String region;

    @Value("${aws.bedrock.agent.agent-id:}")
    private String agentId;

    @Value("${aws.bedrock.agent.agent-alias-id:}")
    private String agentAliasId;

    private BedrockAgentRuntimeAsyncClient client;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 호출 1건당 최대 대기 시간. Agent가 여러 Action Group 함수를 순차 호출하면 꽤 오래 걸릴 수 있다. */
    private static final long INVOKE_TIMEOUT_SECONDS = 120;

    @PostConstruct
    public void init() {
        if (!isEnabled()) {
            log.info("BedrockAgentRuntimeClientWrapper: aws.bedrock.agent.enabled=false 이거나 " +
                    "agent-id/agent-alias-id가 설정되지 않아 비활성 상태로 시작합니다. " +
                    "LegacyExportWorkflowOrchestrator가 대신 사용됩니다.");
            return;
        }
        this.client = BedrockAgentRuntimeAsyncClient.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.create())
                .build();
        log.info("BedrockAgentRuntimeClientWrapper 초기화 완료 (region={}, agentId={}, agentAliasId={})",
                region, agentId, agentAliasId);
    }

    @PreDestroy
    public void shutdown() {
        if (client != null) {
            client.close();
        }
    }

    @Override
    public boolean isEnabled() {
        return enabled && agentId != null && !agentId.isBlank()
                && agentAliasId != null && !agentAliasId.isBlank();
    }

    @Override
    public AgentInvocationResult invokeAgent(String sessionId, String inputText) {
        requireEnabled();
        InvokeAgentRequest request = InvokeAgentRequest.builder()
                .agentId(agentId)
                .agentAliasId(agentAliasId)
                .sessionId(sessionId)
                .inputText(inputText)
                .enableTrace(true)
                .build();
        return doInvoke(request);
    }

    @Override
    public AgentInvocationResult continueWithActionResults(String sessionId, String invocationId,
                                                             List<ActionResult> actionResults) {
        requireEnabled();
        List<InvocationResultMember> resultMembers = actionResults.stream()
                .map(this::toInvocationResultMember)
                .toList();

        InvokeAgentRequest request = InvokeAgentRequest.builder()
                .agentId(agentId)
                .agentAliasId(agentAliasId)
                .sessionId(sessionId)
                .enableTrace(true)
                .sessionState(SessionState.builder()
                        .invocationId(invocationId)
                        .returnControlInvocationResults(resultMembers)
                        .build())
                .build();
        return doInvoke(request);
    }

    private InvocationResultMember toInvocationResultMember(ActionResult result) {
        String bodyJson;
        try {
            bodyJson = objectMapper.writeValueAsString(result.resultBody());
        } catch (Exception e) {
            bodyJson = "{\"error\": \"결과 직렬화 실패: " + e.getMessage() + "\"}";
        }
        if (result.isApiResult()) {
            boolean failed = result.resultBody().containsKey("error");
            ApiResult.Builder apiResult = ApiResult.builder()
                    .actionGroup(result.actionGroup())
                    .apiPath(result.apiPath())
                    .httpMethod(result.httpMethod())
                    .httpStatusCode(failed ? 500 : 200)
                    .responseBody(Map.of("application/json", ContentBody.builder().body(bodyJson).build()));
            if (failed) apiResult.responseState(ResponseState.REPROMPT);
            return InvocationResultMember.builder().apiResult(apiResult.build()).build();
        }

        FunctionResult.Builder functionResult = FunctionResult.builder()
                .actionGroup(result.actionGroup())
                .function(result.function())
                .responseBody(Map.of("TEXT", ContentBody.builder().body(bodyJson).build()));
        if (result.resultBody().containsKey("error")) functionResult.responseState(ResponseState.REPROMPT);
        return InvocationResultMember.builder().functionResult(functionResult.build()).build();
    }

    /**
     * 이벤트 스트림 응답을 끝까지 수신해서(청크 텍스트 누적, trace 수집, returnControl 감지)
     * 하나의 결과로 합친다. AWS SDK의 InvokeAgent는 Publisher/Subscriber 기반 비동기
     * API이지만, 이 워크플로우에서는 Agent 응답을 다 받은 뒤에야 다음 단계로 진행할 수
     * 있으므로 future.get()으로 동기 대기한다.
     */
    private AgentInvocationResult doInvoke(InvokeAgentRequest request) {
        StringBuilder completion = new StringBuilder();
        List<TraceEvent> traces = new ArrayList<>();
        java.util.concurrent.atomic.AtomicReference<ReturnControl> returnControlRef = new java.util.concurrent.atomic.AtomicReference<>();

        InvokeAgentResponseHandler handler = InvokeAgentResponseHandler.builder()
                .subscriber(new InvokeAgentResponseHandler.Visitor() {
                    @Override
                    public void visitChunk(PayloadPart event) {
                        if (event.bytes() != null) {
                            completion.append(event.bytes().asString(StandardCharsets.UTF_8));
                        }
                    }

                    @Override
                    public void visitTrace(TracePart event) {
                        traces.add(new TraceEvent("TRACE", summarizeTrace(event)));
                    }

                    @Override
                    public void visitReturnControl(ReturnControlPayload event) {
                        returnControlRef.set(toReturnControl(event));
                    }
                })
                .build();

        try {
            client.invokeAgent(request, handler).get(INVOKE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.error("[BedrockAgentRuntimeClientWrapper] InvokeAgent 호출 실패 (sessionId={})",
                    request.sessionId(), e);
            throw new RuntimeException("Bedrock Agent 호출 중 오류가 발생했습니다: " + e.getMessage(), e);
        }

        return new AgentInvocationResult(completion.toString(), traces, returnControlRef.get());
    }

    private ReturnControl toReturnControl(ReturnControlPayload payload) {
        List<FunctionCallRequest> calls = new ArrayList<>();
        if (payload.hasInvocationInputs()) {
            for (InvocationInputMember input : payload.invocationInputs()) {
                FunctionInvocationInput fn = input.functionInvocationInput();
                if (fn != null) {
                    Map<String, String> params = new LinkedHashMap<>();
                    if (fn.hasParameters()) {
                        for (FunctionParameter p : fn.parameters()) {
                            params.put(p.name(), p.value());
                        }
                    }
                    calls.add(new FunctionCallRequest(fn.actionGroup(), fn.function(), params));
                    continue;
                }

                ApiInvocationInput api = input.apiInvocationInput();
                if (api == null) continue;
                Map<String, String> params = extractApiParameters(api);
                calls.add(new FunctionCallRequest(api.actionGroup(), functionNameForPath(api.apiPath()), params,
                        api.apiPath(), api.httpMethod()));
            }
        }
        return new ReturnControl(payload.invocationId(), calls);
    }

    private Map<String, String> extractApiParameters(ApiInvocationInput api) {
        Map<String, String> params = new LinkedHashMap<>();
        if (api.hasParameters()) {
            for (ApiParameter parameter : api.parameters()) {
                params.put(parameter.name(), parameter.value());
            }
        }
        ApiRequestBody requestBody = api.requestBody();
        if (requestBody != null && requestBody.hasContent()) {
            for (PropertyParameters content : requestBody.content().values()) {
                if (content == null || !content.hasProperties()) continue;
                for (Parameter property : content.properties()) {
                    params.put(property.name(), property.value());
                }
            }
        }
        return params;
    }

    private String functionNameForPath(String apiPath) {
        if (apiPath == null || apiPath.isBlank()) return "";
        String path = apiPath.endsWith("/") ? apiPath.substring(0, apiPath.length() - 1) : apiPath;
        String lastSegment = path.substring(path.lastIndexOf('/') + 1);
        return lastSegment.replace('-', '_');
    }

    private String summarizeTrace(TracePart event) {
        // Trace 객체 구조가 복잡하고(orchestrationTrace/preProcessingTrace/... 등 다단계 union)
        // SSE 로그에는 "어떤 단계였는지" 정도만 보여주면 충분하므로 toString()의 첫 200자만 요약한다.
        String raw = event.trace() != null ? String.valueOf(event.trace()) : "";
        return raw.length() > 200 ? raw.substring(0, 200) + "..." : raw;
    }

    private void requireEnabled() {
        if (!isEnabled()) {
            throw new IllegalStateException(
                    "Bedrock Agent가 활성화되어 있지 않습니다 (aws.bedrock.agent.enabled=false 또는 agent-id/agent-alias-id 미설정).");
        }
    }
}
