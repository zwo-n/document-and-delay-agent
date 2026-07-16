package com.customs.ai.aws.impl;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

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
}
