package com.customs.ai.agent;

import com.customs.ai.aws.BedrockAgentRuntimeClientWrapper;
import com.customs.ai.aws.BedrockAgentRuntimeClientWrapper.AgentInvocationResult;
import com.customs.ai.aws.BedrockAgentRuntimeClientWrapper.FunctionCallRequest;
import com.customs.ai.aws.BedrockAgentRuntimeClientWrapper.ActionResult;
import com.customs.ai.aws.BedrockAgentRuntimeClientWrapper.TraceEvent;
import com.customs.ai.dto.agent.CrossValidationDto;
import com.customs.ai.dto.agent.GeneratedDocumentDto;
import com.customs.ai.dto.agent.ValidationIssueDto;
import com.customs.ai.dto.agenttools.AgentToolDtos.*;
import com.customs.ai.dto.workflow.FieldEdit;
import com.customs.ai.dto.workflow.ReviewResultResponse;
import com.customs.ai.event.AgentEventPublisher;
import com.customs.ai.model.Project;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.repository.DocumentRepository;
import com.customs.ai.repository.ProjectRepository;
import com.customs.ai.service.AgentToolService;
import com.customs.ai.service.DocumentService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 실제 Amazon Bedrock Agent Runtime 기반 Step2 실행부.
 *
 * <p>{@link LegacyExportWorkflowOrchestrator}가 "OCR -> KB검색 -> 누락서류생성 -> 전체검증 ->
 * 문서간비교"를 Java 코드로 고정된 순서로 호출하던 것과 달리, 이 Orchestrator는 그 판단을
 * 전부 Bedrock Agent에게 맡긴다:
 *
 * <ol>
 *   <li>{@code InvokeAgent}로 "이 프로젝트의 서류 준비를 진행해줘" 지시를 보낸다.</li>
 *   <li>Agent가 Action Group 함수(예: {@code ocr_document})를 호출해야 한다고 판단하면
 *       {@code returnControl} 응답이 온다 - 이 클래스가 {@link AgentToolService}(기존 Tool을
 *       그대로 재사용하는 Action Group adapter 로직)를 실제로 실행하고, 그 결과를 다시
 *       Agent에게 돌려준다.</li>
 *   <li>Agent가 더 이상 액션이 필요 없다고 판단하면(completion 텍스트만 오고 returnControl이
 *       없음) 루프를 종료한다.</li>
 *   <li><b>Agent의 텍스트 요약을 그대로 신뢰하지 않는다.</b> 최종 {@link ReviewResultResponse}는
 *       Agent 실행 중 Action Group이 실제로 DynamoDB/S3에 저장한 결과({@link DocumentService},
 *       {@link ProjectDocument#getValidationResult()})를 다시 읽어서 구성한다. Agent 텍스트는
 *       SSE 로그에만 참고용으로 남긴다.</li>
 * </ol>
 *
 * <p>{@link com.customs.ai.controller.ExportWorkflowController}가
 * {@code aws.bedrock.agent.enabled}에 따라 이 클래스와 {@link LegacyExportWorkflowOrchestrator}
 * 중 하나를 선택한다. 이 클래스는 {@link BedrockAgentRuntimeClientWrapper#isEnabled()}가
 * false이면 (Agent 리소스가 아직 없는 경우) 호출되지 않아야 하며, 혹시 호출되면 즉시 예외를
 * 던져 잘못된 상태로 진행되지 않도록 한다.
 */
@Component
public class BedrockAgentWorkflowOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(BedrockAgentWorkflowOrchestrator.class);

    /** Agent와의 한 세션에서 액션 호출이 이 횟수를 넘으면 무한루프로 간주하고 중단한다. */
    private static final int MAX_ACTION_ROUNDS = 15;

    private final BedrockAgentRuntimeClientWrapper agentClient;
    private final AgentToolService agentToolService;
    private final ProjectRepository projectRepository;
    private final DocumentRepository documentRepository;
    private final DocumentService documentService;
    private final WorkflowSessionStore sessionStore;
    private final AgentEventPublisher events;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public BedrockAgentWorkflowOrchestrator(BedrockAgentRuntimeClientWrapper agentClient,
                                             AgentToolService agentToolService,
                                             ProjectRepository projectRepository,
                                             DocumentRepository documentRepository,
                                             DocumentService documentService,
                                             WorkflowSessionStore sessionStore,
                                             AgentEventPublisher events) {
        this.agentClient = agentClient;
        this.agentToolService = agentToolService;
        this.projectRepository = projectRepository;
        this.documentRepository = documentRepository;
        this.documentService = documentService;
        this.sessionStore = sessionStore;
        this.events = events;
    }

    /** Step2 전체 실행: Bedrock Agent에게 판단을 맡기고, 결과는 저장된 데이터에서 재구성한다. */
    public ReviewResultResponse runDocumentReview(String sessionId) {
        Project project = getProjectOrThrow(sessionId);
        WorkflowSession session = sessionStore.getOrCreate(sessionId);
        session.setCurrentStep(WorkflowSession.Step.DOCUMENT_REVIEW);

        events.taskStarted(sessionId, "Bedrock Agent 실행", "업로드 문서 분석 및 서류 준비를 Bedrock Agent에게 위임합니다.");

        try {
            String instruction = String.format(
                    "projectId=%s 수출 건의 서류 준비를 진행해줘. " +
                    "먼저 프로젝트 컨텍스트와 현재 문서 상태를 확인하고, 필요한 순서대로 " +
                    "OCR, 필요서류 확인, 누락 서류 생성, 전체 검증, 문서 간 비교를 수행한 뒤 결과를 요약해줘.",
                    sessionId);

            AgentConversationOutcome outcome = runAgentConversation(sessionId, instruction);
            events.info(sessionId, "Bedrock Agent 최종 응답: " + truncate(outcome.completionText(), 500));

            ensureRequiredDocumentsGenerated(sessionId);

            // Agent의 텍스트를 그대로 믿지 않고, Action Group 실행 중 실제로 저장된 데이터를 다시 읽어 응답을 구성한다.
            List<ProjectDocument> allDocs = documentService.getDocuments(sessionId);
            List<ValidationIssueDto> allIssues = collectStoredIssues(allDocs);
            CrossValidationDto crossValidation = outcome.crossValidation() != null
                    ? outcome.crossValidation() : emptyCrossValidation();

            events.taskCompleted(sessionId, "Bedrock Agent 실행", "검토가 완료되었습니다.");
            session.setCurrentStep(WorkflowSession.Step.AWAITING_DECISION);

            return buildReviewResponse(sessionId, allDocs, allIssues, crossValidation);
        } catch (Exception e) {
            log.error("[BedrockAgentWorkflowOrchestrator] Step2 실행 중 오류 (sessionId={})", sessionId, e);
            events.error(sessionId, "Bedrock Agent 실행 중 오류가 발생했습니다: " + e.getMessage());
            throw e;
        } finally {
            events.complete(sessionId);
        }
    }

    /**
     * Step2-1 재검토. Legacy 경로와 달리 "생성/OCR은 건너뛰고 검증만"을 코드로 강제하지 않고,
     * Agent에게 "수정된 내용을 반영해 재검토해줘"라고 지시해 Agent가 스스로 필요한 것만
     * 다시 수행하도록 한다 (예: 새로 업로드된 파일이 있으면 Agent가 OCR부터 다시 판단).
     */
    public ReviewResultResponse reviseAndReReview(String sessionId, Map<String, String> updatedDocumentContents,
                                                   List<FieldEdit> fieldEdits) {
        Project project = getProjectOrThrow(sessionId);
        WorkflowSession session = sessionStore.getOrCreate(sessionId);

        events.taskStarted(sessionId, "재검토", "수정된 문서를 반영하여 Bedrock Agent에게 재검토를 위임합니다.");

        try {
            if (updatedDocumentContents != null) {
                for (Map.Entry<String, String> entry : updatedDocumentContents.entrySet()) {
                    applyDocumentEdit(sessionId, entry.getKey(), entry.getValue());
                    session.addRevisionNote(String.format("'%s' 문서 수정", entry.getKey()));
                    events.info(sessionId, String.format("'%s' 문서 내용이 수정되었습니다.", entry.getKey()));
                }
            }
            Map<String, Map<String, String>> docxEdits = new LinkedHashMap<>();
            if (fieldEdits != null) {
                for (FieldEdit edit : fieldEdits) {
                    Optional<ProjectDocument> target = documentService.getDocuments(sessionId).stream()
                            .filter(doc -> doc.getDocumentType().equals(edit.getDocumentType()))
                            .findFirst();
                    if (target.isPresent() && target.get().getGeneratedS3Key() != null
                            && isBinaryGeneratedDocument(target.get().getGeneratedS3Key())) {
                        docxEdits.computeIfAbsent(edit.getDocumentType(), ignored -> new LinkedHashMap<>())
                                .put(edit.getField(), edit.getValue());
                    } else {
                        applyFieldEdit(sessionId, edit);
                    }
                    session.addRevisionNote(String.format("'%s'의 '%s' 필드 수정 -> %s",
                            edit.getDocumentType(), edit.getField(), edit.getValue()));
                    events.info(sessionId, String.format("'%s' 문서의 '%s' 필드가 수정되었습니다.",
                            edit.getDocumentType(), edit.getField()));
                }
                docxEdits.forEach((documentType, overrides) ->
                        agentToolService.regeneratePythonDocument(sessionId, documentType, overrides));
            }

            String instruction = String.format(
                    "projectId=%s 수출 건에서 사용자가 문서를 수정했어. 프로젝트 컨텍스트를 다시 확인하고, " +
                    "아직 OCR되지 않은 새 업로드가 있으면 처리한 뒤, 전체 검증과 문서 간 비교를 다시 수행하고 결과를 요약해줘.",
                    sessionId);
            AgentConversationOutcome outcome = runAgentConversation(sessionId, instruction);
            events.info(sessionId, "Bedrock Agent 최종 응답: " + truncate(outcome.completionText(), 500));

            ensureRequiredDocumentsGenerated(sessionId);

            List<ProjectDocument> allDocs = documentService.getDocuments(sessionId);
            List<ValidationIssueDto> allIssues = collectStoredIssues(allDocs);
            CrossValidationDto crossValidation = outcome.crossValidation() != null
                    ? outcome.crossValidation() : emptyCrossValidation();

            events.taskCompleted(sessionId, "재검토", "재검토가 완료되었습니다.");
            session.setCurrentStep(WorkflowSession.Step.AWAITING_DECISION);

            return buildReviewResponse(sessionId, allDocs, allIssues, crossValidation);
        } finally {
            events.complete(sessionId);
        }
    }

    /** 저장된 데이터만으로 결과를 재구성한다 (Legacy와 동일한 의미: 새로고침/재방문 시 재실행 없이 조회만). */
    public ReviewResultResponse buildReviewFromStoredData(String sessionId) {
        List<ProjectDocument> allDocs = documentService.getDocuments(sessionId);
        List<ValidationIssueDto> allIssues = collectStoredIssues(allDocs);
        CrossValidationDto crossValidation = CrossValidationDto.builder()
                .comparedDocuments(allDocs.stream().map(ProjectDocument::getDocumentType).collect(Collectors.toList()))
                .rows(List.of())
                .hasMismatch(false)
                .build();
        return buildReviewResponse(sessionId, allDocs, allIssues, crossValidation);
    }

    // ============================================================
    // Bedrock Agent 대화 루프 (returnControl <-> Action Group 실행)
    // ============================================================

    /**
     * Agent에게 지시를 보내고, Agent가 returnControl로 액션 실행을 요청하는 동안
     * {@link AgentToolService}를 실제로 실행해 결과를 돌려주는 것을 반복한다.
     * Agent가 최종 텍스트 응답을 돌려주면(더 이상 returnControl이 없으면) 그 텍스트를 반환한다.
     */
    private AgentConversationOutcome runAgentConversation(String sessionId, String instruction) {
        if (!agentClient.isEnabled()) {
            throw new IllegalStateException(
                    "Bedrock Agent가 활성화되어 있지 않습니다 (aws.bedrock.agent.enabled=false). " +
                    "LegacyExportWorkflowOrchestrator를 사용하도록 설정을 확인하세요.");
        }

        events.toolStarted(sessionId, "BEDROCK_AGENT", "Bedrock Agent 호출", "Agent에게 워크플로우 실행을 요청합니다.");
        AgentInvocationResult result = agentClient.invokeAgent(sessionId, instruction);
        logTraces(sessionId, result.traces());

        int rounds = 0;
        CrossValidationDto crossValidation = null;
        while (result.isAwaitingActionResults()) {
            if (++rounds > MAX_ACTION_ROUNDS) {
                log.warn("[BedrockAgentWorkflowOrchestrator] Action 호출 라운드가 {}회를 초과해 중단합니다 (sessionId={})",
                        MAX_ACTION_ROUNDS, sessionId);
                throw new IllegalStateException("Bedrock Agent가 최대 액션 호출 횟수를 초과해 작업을 완료하지 못했습니다.");
            }

            List<ActionResult> actionResults = new ArrayList<>();
            for (FunctionCallRequest call : result.returnControl().functionCalls()) {
                ActionResult actionResult = executeFunctionCall(sessionId, call);
                actionResults.add(actionResult);
                if ("compare_documents".equals(call.function())) {
                    Object value = actionResult.resultBody().get("crossValidation");
                    if (value != null) {
                        crossValidation = objectMapper.convertValue(value, CrossValidationDto.class);
                    }
                }
            }

            result = agentClient.continueWithActionResults(sessionId, result.returnControl().invocationId(), actionResults);
            logTraces(sessionId, result.traces());
        }

        if (result.completionText() == null || result.completionText().isBlank()) {
            throw new IllegalStateException("Bedrock Agent가 최종 완료 응답 없이 실행을 종료했습니다.");
        }
        events.toolCompleted(sessionId, "BEDROCK_AGENT", "Bedrock Agent 호출", "Agent 응답을 받았습니다.");
        return new AgentConversationOutcome(result.completionText(), crossValidation);
    }

    private record AgentConversationOutcome(String completionText, CrossValidationDto crossValidation) {}

    /**
     * Agent가 요청한 Action Group 함수 하나를 실제로 실행한다. 함수 이름은
     * {@code action-group-openapi.yaml}의 {@code operationId}와 정확히 일치해야 한다.
     * 여기서 새로운 비즈니스 로직을 만들지 않고, 전부 {@link AgentToolService}(기존 Tool 재사용)에 위임한다.
     */
    private ActionResult executeFunctionCall(String sessionId, FunctionCallRequest call) {
        String function = call.function();
        Map<String, String> p = call.parameters();
        events.toolStarted(sessionId, "AGENT_ACTION", function, String.format("Agent가 '%s' 액션을 실행합니다.", function));

        Map<String, Object> resultBody;
        try {
            resultBody = switch (function) {
                case "load_project_context" -> toMap(agentToolService.loadProjectContext(
                        new LoadProjectContextRequest(p.get("projectId"))));
                case "search_required_documents" -> toMap(agentToolService.searchRequiredDocuments(
                        new SearchRequiredDocumentsRequest(p.get("projectId"))));
                case "ocr_document" -> toMap(agentToolService.ocrDocument(
                        new OcrDocumentRequest(p.get("projectId"), p.get("documentType"), p.get("s3Key"),
                                p.get("fileName"), p.get("contentType"))));
                case "generate_missing_document" -> toMap(agentToolService.generateMissingDocument(
                        new GenerateMissingDocumentRequest(p.get("projectId"), p.get("documentType"))));
                case "validate_project" -> toMap(agentToolService.validateProject(
                        new ValidateProjectRequest(p.get("projectId"))));
                case "validate_document" -> toMap(agentToolService.validateDocument(
                        new ValidateDocumentRequest(p.get("projectId"), p.get("documentType"))));
                case "compare_documents" -> toMap(agentToolService.compareDocuments(
                        new CompareDocumentsRequest(p.get("projectId"), null)));
                case "save_validation_result" -> toMap(agentToolService.saveValidationResult(
                        new SaveValidationResultRequest(p.get("projectId"), p.get("documentType"), parseIssues(p.get("issues")))));
                default -> {
                    log.warn("[BedrockAgentWorkflowOrchestrator] 알 수 없는 액션 함수: {}", function);
                    yield Map.of("error", "알 수 없는 액션입니다: " + function);
                }
            };
            events.toolCompleted(sessionId, "AGENT_ACTION", function, String.format("'%s' 액션 실행 완료", function));
        } catch (Exception e) {
            log.warn("[BedrockAgentWorkflowOrchestrator] 액션 실행 실패 (function={}): {}", function, e.getMessage());
            events.warning(sessionId, String.format("'%s' 액션 실행 중 문제가 발생했습니다: %s", function, e.getMessage()));
            resultBody = Map.of("error", e.getMessage() != null ? e.getMessage() : "알 수 없는 오류");
        }

        return new ActionResult(call.actionGroup(), function, resultBody, call.apiPath(), call.httpMethod());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> toMap(Object dto) {
        return objectMapper.convertValue(dto, Map.class);
    }

    private List<ValidationIssueDto> parseIssues(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        try {
            return objectMapper.readValue(raw,
                    new com.fasterxml.jackson.core.type.TypeReference<List<ValidationIssueDto>>() {});
        } catch (Exception e) {
            throw new IllegalArgumentException("issues는 ValidationIssue JSON 배열이어야 합니다.", e);
        }
    }

    private void logTraces(String sessionId, List<TraceEvent> traces) {
        for (TraceEvent trace : traces) {
            events.info(sessionId, "[Bedrock Agent trace] " + truncate(trace.summary(), 300));
        }
    }

    private String truncate(String text, int maxLen) {
        if (text == null) return "";
        return text.length() > maxLen ? text.substring(0, maxLen) + "..." : text;
    }

    // ============================================================
    // 결과 재구성 (Agent 텍스트를 믿지 않고 DynamoDB/S3에서 다시 읽음)
    // ============================================================

    @SuppressWarnings("unchecked")
    private List<ValidationIssueDto> collectStoredIssues(List<ProjectDocument> allDocs) {
        List<ValidationIssueDto> allIssues = new ArrayList<>();
        for (ProjectDocument doc : allDocs) {
            if (doc.getValidationResult() == null || doc.getValidationResult().isBlank()) continue;
            try {
                List<Map<String, Object>> legacyIssues = objectMapper.readValue(doc.getValidationResult(),
                        new com.fasterxml.jackson.core.type.TypeReference<List<Map<String, Object>>>() {});
                for (Map<String, Object> legacy : legacyIssues) {
                    allIssues.add(ValidationIssueDto.builder()
                            .severity(String.valueOf(legacy.getOrDefault("severity", "medium")).toLowerCase())
                            .issueType(String.valueOf(legacy.getOrDefault("issue_type", "")))
                            .documentType(doc.getDocumentType())
                            .field(String.valueOf(legacy.getOrDefault("field", "")))
                            .message(String.valueOf(legacy.getOrDefault("message", "")))
                            .regulationReference(String.valueOf(legacy.getOrDefault("evidence", "")))
                            .suggestion(String.valueOf(legacy.getOrDefault("suggestion", "")))
                            .autoFixable(Boolean.TRUE.equals(legacy.get("auto_fixable")))
                            .build());
                }
            } catch (Exception e) {
                log.warn("[BedrockAgentWorkflowOrchestrator] 저장된 검증결과 파싱 실패 (documentType={}): {}",
                        doc.getDocumentType(), e.getMessage());
            }
        }
        return allIssues;
    }

    private ReviewResultResponse buildReviewResponse(String sessionId, List<ProjectDocument> allDocs,
                                                       List<ValidationIssueDto> allIssues,
                                                       CrossValidationDto crossValidation) {
        List<ValidationIssueDto> errors = allIssues.stream()
                .filter(i -> "high".equalsIgnoreCase(i.getSeverity())).collect(Collectors.toList());
        List<ValidationIssueDto> warnings = allIssues.stream()
                .filter(i -> !"high".equalsIgnoreCase(i.getSeverity())).collect(Collectors.toList());
        List<String> suggestions = allIssues.stream()
                .map(ValidationIssueDto::getSuggestion)
                .filter(s -> s != null && !s.isBlank())
                .distinct().collect(Collectors.toList());

        String summary = String.format("검토 완료: 문서 %d건, 이슈 %d건 (오류 %d건, 경고 %d건)%s",
                allDocs.size(), allIssues.size(), errors.size(), warnings.size(),
                crossValidation.isHasMismatch() ? ", 문서 간 불일치 발견" : "");

        List<com.customs.ai.dto.workflow.WorkflowDocumentView> documentViews = allDocs.stream()
                .filter(d -> !ProjectDocument.GENERAL_DOCUMENT_TYPE.equals(d.getDocumentType()))
                .map(this::toDocumentView)
                .collect(Collectors.toList());

        return ReviewResultResponse.builder()
                .sessionId(sessionId)
                .newlyGeneratedDocuments(List.of())
                .reviewedDocumentTypes(allDocs.stream().map(ProjectDocument::getDocumentType).collect(Collectors.toList()))
                .stillMissingDocumentTypes(List.of())
                .documents(documentViews)
                .errors(errors)
                .warnings(warnings)
                .crossValidation(crossValidation)
                .suggestions(suggestions)
                .summary(summary)
                .build();
    }

    private CrossValidationDto emptyCrossValidation() {
        return CrossValidationDto.builder()
                .comparedDocuments(List.of())
                .rows(List.of())
                .hasMismatch(false)
                .build();
    }

    private com.customs.ai.dto.workflow.WorkflowDocumentView toDocumentView(ProjectDocument doc) {
        String display = resolveContent(doc);
        return com.customs.ai.dto.workflow.WorkflowDocumentView.builder()
                .documentType(doc.getDocumentType())
                .displayContent(display != null ? display : "(내용 없음)")
                .source(doc.getSource())
                .version(doc.getVersion())
                .hasOriginalFile(doc.getS3Key() != null)
                .downloadAvailable(doc.getS3Key() != null || doc.getGeneratedS3Key() != null)
                .build();
    }

    private String resolveContent(ProjectDocument doc) {
        if (doc.getOcrResult() != null && !doc.getOcrResult().isBlank()) {
            return doc.getOcrResult();
        }
        if (doc.getGeneratedS3Key() != null) {
            if (isBinaryGeneratedDocument(doc.getGeneratedS3Key())) {
                return "양식에 값이 채워진 문서가 생성되었습니다. 다운로드하여 확인하세요.";
            }
            String raw = documentService.getGeneratedContent(doc);
            if (raw == null) return null;
            try {
                Map<String, Object> parsed = objectMapper.readValue(raw,
                        new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
                Object markdown = parsed.get("markdown");
                return markdown != null ? markdown.toString() : raw;
            } catch (Exception e) {
                return raw;
            }
        }
        return null;
    }

    private boolean isBinaryGeneratedDocument(String key) {
        String normalized = key.toLowerCase(java.util.Locale.ROOT);
        return normalized.endsWith(".docx") || normalized.endsWith(".pdf");
    }

    /**
     * Agent가 일부 필수 문서를 생성하지 않고 종료하더라도 빈 추천 레코드를 결과로 내보내지 않는다.
     * 등록된 filler가 있으면 DOCX, 없으면 AgentToolService의 기존 LLM JSON/Markdown 폴백으로 생성한다.
     */
    private void ensureRequiredDocumentsGenerated(String sessionId) {
        List<ProjectDocument> missing = documentService.getDocuments(sessionId).stream()
                .filter(doc -> !ProjectDocument.GENERAL_DOCUMENT_TYPE.equals(doc.getDocumentType()))
                .filter(doc -> Boolean.TRUE.equals(doc.getRequired()))
                .filter(doc -> doc.getS3Key() == null && doc.getGeneratedS3Key() == null)
                .toList();
        if (missing.isEmpty()) return;

        events.info(sessionId, String.format(
                "Agent 실행 후 파일이 없는 필수 문서 %d건을 생성합니다.", missing.size()));
        for (ProjectDocument doc : missing) {
            GenerateMissingDocumentRequest request = new GenerateMissingDocumentRequest();
            request.setProjectId(sessionId);
            request.setDocumentType(doc.getDocumentType());
            agentToolService.generateMissingDocument(request);
        }
    }

    // ============================================================
    // 필드/문서 수정 (Legacy와 동일한 로직)
    // ============================================================

    private void applyDocumentEdit(String sessionId, String documentType, String newContent) {
        Optional<ProjectDocument> docOpt = documentService.getDocuments(sessionId).stream()
                .filter(d -> d.getDocumentType().equals(documentType))
                .findFirst();
        if (docOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "수정할 문서를 찾을 수 없습니다: " + documentType);
        }
        agentToolService.updateDocumentContent(sessionId, documentType, newContent);
    }

    @SuppressWarnings("unchecked")
    private void applyFieldEdit(String sessionId, FieldEdit edit) {
        Optional<ProjectDocument> docOpt = documentService.getDocuments(sessionId).stream()
                .filter(d -> d.getDocumentType().equals(edit.getDocumentType()))
                .findFirst();
        if (docOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "수정할 문서를 찾을 수 없습니다: " + edit.getDocumentType());
        }
        ProjectDocument doc = docOpt.get();
        if (doc.getGeneratedS3Key() == null) {
            return; // 원본 업로드 문서는 필드 단위 수정 대상이 아님 (Legacy와 동일)
        }
        String raw = documentService.getGeneratedContent(doc);
        try {
            Map<String, Object> parsed = raw != null
                    ? objectMapper.readValue(raw, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {})
                    : new LinkedHashMap<>();
            Object jsonField = parsed.get("json");
            Map<String, Object> documentJson = jsonField instanceof Map
                    ? new LinkedHashMap<>((Map<String, Object>) jsonField) : new LinkedHashMap<>();
            Map<String, Object> target = documentJson;
            String wrapperKey = null;
            if (documentJson.size() == 1) {
                Map.Entry<String, Object> only = documentJson.entrySet().iterator().next();
                if (only.getValue() instanceof Map<?, ?> nested) {
                    wrapperKey = only.getKey();
                    target = new LinkedHashMap<>((Map<String, Object>) nested);
                }
            }
            setFieldValue(target, edit.getField(), edit.getValue());
            if (wrapperKey != null) documentJson.put(wrapperKey, target);
            else documentJson = target;
            String markdown = renderMarkdownTable(doc.getDocumentType(), target);
            String payload = objectMapper.writeValueAsString(Map.of("json", documentJson, "markdown", markdown));
            documentService.updateGeneratedContent(sessionId, doc.getDocumentType(), payload);
        } catch (Exception e) {
            log.warn("[BedrockAgentWorkflowOrchestrator] 필드 수정 실패 (documentType={}, field={}): {}",
                    doc.getDocumentType(), edit.getField(), e.getMessage());
            throw new RuntimeException("필드 수정 중 오류가 발생했습니다: " + e.getMessage(), e);
        }
    }

    private void setFieldValue(Map<String, Object> target, String field, String value) {
        if (target.containsKey(field)) {
            target.put(field, value);
            return;
        }
        String normalized = normalizeFieldName(field);
        for (String key : target.keySet()) {
            if (normalizeFieldName(key).equals(normalized)) {
                target.put(key, value);
                return;
            }
        }
        target.put(field, value);
    }

    private String normalizeFieldName(String name) {
        return name == null ? "" : name.trim().toLowerCase().replaceAll("[^a-z0-9가-힣]+", "");
    }

    private String renderMarkdownTable(String documentType, Map<String, Object> fields) {
        StringBuilder md = new StringBuilder("# ").append(documentType)
                .append("\n\n| 항목 | 값 |\n| --- | --- |\n");
        fields.forEach((key, value) -> md.append("| ").append(key).append(" | ")
                .append(value != null ? value : "").append(" |\n"));
        return md.toString();
    }

    private Project getProjectOrThrow(String sessionId) {
        return projectRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "세션(프로젝트)을 찾을 수 없습니다: " + sessionId));
    }
}
