package com.customs.ai.agent;

import com.customs.ai.aws.BedrockAgentRuntimeClientWrapper;
import com.customs.ai.aws.BedrockAgentRuntimeClientWrapper.ActionResult;
import com.customs.ai.aws.BedrockAgentRuntimeClientWrapper.AgentInvocationResult;
import com.customs.ai.aws.BedrockAgentRuntimeClientWrapper.FunctionCallRequest;
import com.customs.ai.aws.BedrockAgentRuntimeClientWrapper.ReturnControl;
import com.customs.ai.dto.agent.CrossValidationDto;
import com.customs.ai.dto.agenttools.AgentToolDtos.CompareDocumentsResponse;
import com.customs.ai.dto.agenttools.AgentToolDtos.LoadProjectContextResponse;
import com.customs.ai.dto.workflow.ReviewResultResponse;
import com.customs.ai.event.AgentEventPublisher;
import com.customs.ai.model.Project;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.repository.DocumentRepository;
import com.customs.ai.repository.ProjectRepository;
import com.customs.ai.service.AgentToolService;
import com.customs.ai.service.DocumentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * {@link BedrockAgentWorkflowOrchestrator}의 returnControl 대화 루프와, Agent 텍스트를
 * 신뢰하지 않고 저장된 데이터로 결과를 재구성하는 동작을 검증한다.
 *
 * <p>{@link BedrockAgentRuntimeClientWrapper}는 인터페이스이므로 실제 AWS 리소스 없이
 * mock으로 완전히 대체할 수 있다 (요구사항: "실제 Bedrock Agent 리소스가 없을 때 테스트
 * 가능하도록 인터페이스를 분리한다").
 */
@ExtendWith(MockitoExtension.class)
class BedrockAgentWorkflowOrchestratorTest {

    @Mock private BedrockAgentRuntimeClientWrapper agentClient;
    @Mock private AgentToolService agentToolService;
    @Mock private ProjectRepository projectRepository;
    @Mock private DocumentRepository documentRepository;
    @Mock private DocumentService documentService;

    private WorkflowSessionStore sessionStore;
    private AgentEventPublisher events;
    private BedrockAgentWorkflowOrchestrator orchestrator;

    private static final String SESSION_ID = "proj-123";

    @BeforeEach
    void setUp() {
        sessionStore = new WorkflowSessionStore();
        events = new AgentEventPublisher();
        orchestrator = new BedrockAgentWorkflowOrchestrator(
                agentClient, agentToolService, projectRepository, documentRepository,
                documentService, sessionStore, events);

        Project project = Project.builder().projectId(SESSION_ID).title("테스트 건").build();
        when(projectRepository.findById(SESSION_ID)).thenReturn(Optional.of(project));
    }

    @Test
    void runDocumentReview_agent가_바로_완료응답을_주면_한번만_호출된다() {
        when(agentClient.isEnabled()).thenReturn(true);
        when(agentClient.invokeAgent(eq(SESSION_ID), anyString()))
                .thenReturn(new AgentInvocationResult("모든 서류를 검토했습니다.", List.of(), null));
        when(documentService.getDocuments(SESSION_ID)).thenReturn(List.of());

        ReviewResultResponse result = orchestrator.runDocumentReview(SESSION_ID);

        assertThat(result.getSessionId()).isEqualTo(SESSION_ID);
        verify(agentClient, times(1)).invokeAgent(eq(SESSION_ID), anyString());
        verify(agentClient, never()).continueWithActionResults(any(), any(), any());
    }

    @Test
    void runDocumentReview_returnControl이_오면_action을_실행하고_결과를_돌려준다() {
        when(agentClient.isEnabled()).thenReturn(true);

        ReturnControl returnControl = new ReturnControl("invocation-1",
                List.of(new FunctionCallRequest("customs-actions", "load_project_context",
                        Map.of("projectId", SESSION_ID))));
        AgentInvocationResult firstCall = new AgentInvocationResult("", List.of(), returnControl);
        AgentInvocationResult secondCall = new AgentInvocationResult("검토 완료.", List.of(), null);

        when(agentClient.invokeAgent(eq(SESSION_ID), anyString())).thenReturn(firstCall);
        when(agentClient.continueWithActionResults(eq(SESSION_ID), eq("invocation-1"), any()))
                .thenReturn(secondCall);
        when(agentToolService.loadProjectContext(any()))
                .thenReturn(LoadProjectContextResponse.builder().projectId(SESSION_ID).build());
        when(documentService.getDocuments(SESSION_ID)).thenReturn(List.of());

        ReviewResultResponse result = orchestrator.runDocumentReview(SESSION_ID);

        assertThat(result).isNotNull();
        verify(agentToolService, times(1)).loadProjectContext(any());
        verify(agentClient, times(1)).continueWithActionResults(eq(SESSION_ID), eq("invocation-1"), any());
    }

    @Test
    void runDocumentReview_OpenAPI_returnControl_메타데이터를_ApiResult로_유지한다() {
        when(agentClient.isEnabled()).thenReturn(true);
        ReturnControl returnControl = new ReturnControl("api-invocation-1",
                List.of(new FunctionCallRequest("customs-actions", "load_project_context",
                        Map.of("projectId", SESSION_ID), "/api/agent-tools/load-project-context", "POST")));
        when(agentClient.invokeAgent(eq(SESSION_ID), anyString()))
                .thenReturn(new AgentInvocationResult("", List.of(), returnControl));
        when(agentClient.continueWithActionResults(eq(SESSION_ID), eq("api-invocation-1"), any()))
                .thenReturn(new AgentInvocationResult("검토 완료.", List.of(), null));
        when(agentToolService.loadProjectContext(any()))
                .thenReturn(LoadProjectContextResponse.builder().projectId(SESSION_ID).build());
        when(documentService.getDocuments(SESSION_ID)).thenReturn(List.of());

        orchestrator.runDocumentReview(SESSION_ID);

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<ActionResult>> captor = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(agentClient).continueWithActionResults(eq(SESSION_ID), eq("api-invocation-1"), captor.capture());
        ActionResult result = captor.getValue().get(0);
        assertThat(result.apiPath()).isEqualTo("/api/agent-tools/load-project-context");
        assertThat(result.httpMethod()).isEqualTo("POST");
        assertThat(result.isApiResult()).isTrue();
    }

    @Test
    void runDocumentReview_agent가_비활성화되어있으면_예외를_던진다() {
        when(agentClient.isEnabled()).thenReturn(false);

        assertThrows(IllegalStateException.class, () -> orchestrator.runDocumentReview(SESSION_ID));
        verify(agentClient, never()).invokeAgent(any(), any());
    }

    @Test
    void runDocumentReview_결과는_agent_텍스트가_아니라_저장된_이슈로_구성된다() {
        when(agentClient.isEnabled()).thenReturn(true);
        // Agent는 "문제 없음"이라고 말하지만, 실제 저장된 데이터에는 HIGH 이슈가 있는 상황을 재현한다.
        when(agentClient.invokeAgent(eq(SESSION_ID), anyString()))
                .thenReturn(new AgentInvocationResult("문제 없이 모두 통과했습니다.", List.of(), null));

        ProjectDocument docWithIssue = ProjectDocument.builder()
                .projectId(SESSION_ID)
                .documentType("Commercial Invoice")
                .validationResult("[{\"severity\":\"HIGH\",\"issue_type\":\"missing_field\",\"message\":\"필수 항목 누락\"}]")
                .build();
        when(documentService.getDocuments(SESSION_ID)).thenReturn(List.of(docWithIssue));

        ReviewResultResponse result = orchestrator.runDocumentReview(SESSION_ID);

        // Agent 텍스트("문제 없음")와 무관하게, 저장된 이슈 1건(HIGH)이 errors에 반영되어야 한다.
        assertThat(result.getErrors()).hasSize(1);
        assertThat(result.getErrors().get(0).getMessage()).isEqualTo("필수 항목 누락");
    }
}
