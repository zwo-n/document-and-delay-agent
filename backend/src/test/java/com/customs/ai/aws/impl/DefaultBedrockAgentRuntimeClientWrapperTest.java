package com.customs.ai.aws.impl;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.services.bedrockagentruntime.model.*;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * feature flag({@code aws.bedrock.agent.enabled}) 및 agent-id/agent-alias-id 설정 여부에
 * 따라 {@link DefaultBedrockAgentRuntimeClientWrapper#isEnabled()}가 올바르게 판단하는지 검증한다.
 *
 * <p>이 값이 곧 {@code ExportWorkflowController.useBedrockAgent()}의 기준이 되므로,
 * "enabled=false이면 반드시 legacy로 fallback"이라는 요구사항이 여기서 보장되어야 한다.
 * {@code @Value}는 스프링 컨텍스트 없이는 주입되지 않으므로, 필드에 직접 값을 세팅해
 * 스프링 부트를 띄우지 않고도 빠르게 검증한다.
 */
class DefaultBedrockAgentRuntimeClientWrapperTest {

    private DefaultBedrockAgentRuntimeClientWrapper newWrapper(boolean enabled, String agentId, String agentAliasId) {
        DefaultBedrockAgentRuntimeClientWrapper wrapper = new DefaultBedrockAgentRuntimeClientWrapper();
        ReflectionTestUtils.setField(wrapper, "enabled", enabled);
        ReflectionTestUtils.setField(wrapper, "agentId", agentId);
        ReflectionTestUtils.setField(wrapper, "agentAliasId", agentAliasId);
        return wrapper;
    }

    @Test
    void enabled_false이면_agentId가_있어도_비활성() {
        var wrapper = newWrapper(false, "AGENT123", "ALIAS456");
        assertThat(wrapper.isEnabled()).isFalse();
    }

    @Test
    void enabled_true이지만_agentId가_비어있으면_비활성() {
        var wrapper = newWrapper(true, "", "ALIAS456");
        assertThat(wrapper.isEnabled()).isFalse();
    }

    @Test
    void enabled_true이지만_agentAliasId가_null이면_비활성() {
        var wrapper = newWrapper(true, "AGENT123", null);
        assertThat(wrapper.isEnabled()).isFalse();
    }

    @Test
    void enabled_true이고_agentId_agentAliasId가_모두_있으면_활성() {
        var wrapper = newWrapper(true, "AGENT123", "ALIAS456");
        assertThat(wrapper.isEnabled()).isTrue();
    }

    @Test
    void requireEnabled_비활성상태에서_invokeAgent_호출시_예외() {
        var wrapper = newWrapper(false, "", "");
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> wrapper.invokeAgent("session-1", "테스트 지시"));
    }

    @Test
    void OpenAPI_returnControl의_requestBody를_내부_action_요청으로_변환한다() {
        var wrapper = newWrapper(true, "AGENT123", "ALIAS456");
        ApiInvocationInput apiInput = ApiInvocationInput.builder()
                .actionGroup("customs-actions")
                .apiPath("/api/agent-tools/ocr-document")
                .httpMethod("POST")
                .requestBody(ApiRequestBody.builder()
                        .content(Map.of("application/json", PropertyParameters.builder()
                                .properties(
                                        Parameter.builder().name("projectId").type("string").value("proj-1").build(),
                                        Parameter.builder().name("s3Key").type("string").value("original/a.pdf").build())
                                .build()))
                        .build())
                .build();
        ReturnControlPayload payload = ReturnControlPayload.builder()
                .invocationId("inv-1")
                .invocationInputs(InvocationInputMember.builder().apiInvocationInput(apiInput).build())
                .build();

        com.customs.ai.aws.BedrockAgentRuntimeClientWrapper.ReturnControl result =
                ReflectionTestUtils.invokeMethod(wrapper, "toReturnControl", payload);

        assertThat(result).isNotNull();
        assertThat(result.functionCalls()).singleElement().satisfies(call -> {
            assertThat(call.function()).isEqualTo("ocr_document");
            assertThat(call.parameters()).containsEntry("projectId", "proj-1")
                    .containsEntry("s3Key", "original/a.pdf");
            assertThat(call.apiPath()).isEqualTo("/api/agent-tools/ocr-document");
        });
    }

    @Test
    void OpenAPI_action_실행결과는_ApiResult로_Agent에게_반환한다() {
        var wrapper = newWrapper(true, "AGENT123", "ALIAS456");
        var actionResult = new com.customs.ai.aws.BedrockAgentRuntimeClientWrapper.ActionResult(
                "customs-actions", "load_project_context", Map.of("projectId", "proj-1"),
                "/api/agent-tools/load-project-context", "POST");

        InvocationResultMember member = ReflectionTestUtils.invokeMethod(
                wrapper, "toInvocationResultMember", actionResult);

        assertThat(member).isNotNull();
        assertThat(member.apiResult()).isNotNull();
        assertThat(member.functionResult()).isNull();
        assertThat(member.apiResult().apiPath()).isEqualTo("/api/agent-tools/load-project-context");
        assertThat(member.apiResult().responseBody()).containsKey("application/json");
    }
}
