package com.customs.ai.controller;

import com.customs.ai.dto.agenttools.AgentToolDtos.*;
import com.customs.ai.service.AgentToolService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.*;

/**
 * Agent Tool 수동 호출/디버깅용 HTTP adapter.
 *
 * <p>운영 Agent 경로는 Action Group의 RETURN_CONTROL 응답을
 * {@link com.customs.ai.agent.BedrockAgentWorkflowOrchestrator}가 받아
 * {@link AgentToolService}를 프로세스 내부에서 직접 실행한다. 따라서 Bedrock 서비스가
 * 이 Controller에 HTTP callback을 보내지는 않는다. schema 파일은
 * {@code resources/bedrock-agent/action-group-openapi.yaml}에 있고, 이 컨트롤러의
 * 각 엔드포인트 경로/요청/응답과 정확히 대응해야 한다.
 *
 * <p>실제 로직은 전부 {@link AgentToolService}(그리고 그 안에서 재사용하는 기존 Tool
 * 클래스들)에 위임한다 - 이 컨트롤러는 "Bedrock Agent가 호출 가능한 REST 형태로 감싸는" 역할만
 * 한다.
 *
 * <p>이 엔드포인트는 로컬 검증과 운영 점검을 위해 기존 API 호환 형태로 유지한다.
 */
@RestController
@RequestMapping("/api/agent-tools")
public class AgentToolsController {

    private static final Logger log = LoggerFactory.getLogger(AgentToolsController.class);

    private final AgentToolService agentToolService;

    public AgentToolsController(AgentToolService agentToolService) {
        this.agentToolService = agentToolService;
    }

    @PostMapping("/load-project-context")
    public LoadProjectContextResponse loadProjectContext(@RequestBody LoadProjectContextRequest request) {
        log.info("[AgentToolsController] load_project_context: projectId={}", request.getProjectId());
        return agentToolService.loadProjectContext(request);
    }

    @PostMapping("/search-required-documents")
    public SearchRequiredDocumentsResponse searchRequiredDocuments(@RequestBody SearchRequiredDocumentsRequest request) {
        log.info("[AgentToolsController] search_required_documents: projectId={}", request.getProjectId());
        return agentToolService.searchRequiredDocuments(request);
    }

    @PostMapping("/ocr-document")
    public OcrDocumentResponse ocrDocument(@RequestBody OcrDocumentRequest request) {
        log.info("[AgentToolsController] ocr_document: projectId={}, documentType={}, s3Key={}",
                request.getProjectId(), request.getDocumentType(), request.getS3Key());
        return agentToolService.ocrDocument(request);
    }

    @PostMapping("/generate-missing-document")
    public GenerateMissingDocumentResponse generateMissingDocument(@RequestBody GenerateMissingDocumentRequest request) {
        log.info("[AgentToolsController] generate_missing_document: projectId={}, documentType={}",
                request.getProjectId(), request.getDocumentType());
        return agentToolService.generateMissingDocument(request);
    }

    @PostMapping("/validate-project")
    public ValidateProjectResponse validateProject(@RequestBody ValidateProjectRequest request) {
        log.info("[AgentToolsController] validate_project: projectId={}", request.getProjectId());
        return agentToolService.validateProject(request);
    }

    @PostMapping("/validate-document")
    public ValidateDocumentResponse validateDocument(@RequestBody ValidateDocumentRequest request) {
        log.info("[AgentToolsController] validate_document: projectId={}, documentType={}",
                request.getProjectId(), request.getDocumentType());
        return agentToolService.validateDocument(request);
    }

    @PostMapping("/compare-documents")
    public CompareDocumentsResponse compareDocuments(@RequestBody CompareDocumentsRequest request) {
        log.info("[AgentToolsController] compare_documents: projectId={}, documentTypes={}",
                request.getProjectId(), request.getDocumentTypes());
        return agentToolService.compareDocuments(request);
    }

    @PostMapping("/save-validation-result")
    public SaveValidationResultResponse saveValidationResult(@RequestBody SaveValidationResultRequest request) {
        log.info("[AgentToolsController] save_validation_result: projectId={}, documentType={}, issues={}",
                request.getProjectId(), request.getDocumentType(),
                request.getIssues() != null ? request.getIssues().size() : 0);
        return agentToolService.saveValidationResult(request);
    }
}
