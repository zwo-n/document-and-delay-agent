package com.customs.ai.controller;

import com.customs.ai.agent.BedrockAgentWorkflowOrchestrator;
import com.customs.ai.agent.LegacyExportWorkflowOrchestrator;
import com.customs.ai.agent.PredictionAgentOrchestrator;
import com.customs.ai.agent.WorkflowSession;
import com.customs.ai.agent.WorkflowSessionStore;
import com.customs.ai.aws.BedrockAgentRuntimeClientWrapper;
import com.customs.ai.dto.workflow.*;
import com.customs.ai.model.Project;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.service.DocumentService;
import com.customs.ai.service.HistoryService;
import com.customs.ai.service.NotificationService;
import com.customs.ai.service.ProjectService;
import com.customs.ai.service.ReportService;
import com.customs.ai.service.S3StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * AI 기반 수출 서류 생성/검토 워크플로우 (Step1~4) API. 새 frontend-agent 전용.
 *
 * <p>기존 {@code /api/export-cases/**}와 {@code /api/agent/document/**}는 그대로 두고
 * 손대지 않는다 (기존 frontend가 계속 그 API를 쓰고 있음). 이 컨트롤러는 그 기존
 * Service/Tool들을 재사용해 Step1~4 순서로 조립하는 새 진입점이다.
 */
@RestController
@RequestMapping("/api/workflow/sessions")
public class ExportWorkflowController {

    private static final Logger log = LoggerFactory.getLogger(ExportWorkflowController.class);

    private final ProjectService projectService;
    private final DocumentService documentService;
    private final LegacyExportWorkflowOrchestrator legacyWorkflowOrchestrator;
    private final BedrockAgentWorkflowOrchestrator bedrockAgentWorkflowOrchestrator;
    private final BedrockAgentRuntimeClientWrapper agentClient;
    private final PredictionAgentOrchestrator predictionOrchestrator;
    private final ReportService reportService;
    private final NotificationService notificationService;
    private final WorkflowSessionStore sessionStore;
    private final S3StorageService s3StorageService;
    private final HistoryService historyService;

    public ExportWorkflowController(ProjectService projectService,
                                     DocumentService documentService,
                                     LegacyExportWorkflowOrchestrator legacyWorkflowOrchestrator,
                                     BedrockAgentWorkflowOrchestrator bedrockAgentWorkflowOrchestrator,
                                     BedrockAgentRuntimeClientWrapper agentClient,
                                     PredictionAgentOrchestrator predictionOrchestrator,
                                     ReportService reportService,
                                     NotificationService notificationService,
                                     WorkflowSessionStore sessionStore,
                                     S3StorageService s3StorageService,
                                     HistoryService historyService) {
        this.projectService = projectService;
        this.documentService = documentService;
        this.legacyWorkflowOrchestrator = legacyWorkflowOrchestrator;
        this.bedrockAgentWorkflowOrchestrator = bedrockAgentWorkflowOrchestrator;
        this.agentClient = agentClient;
        this.predictionOrchestrator = predictionOrchestrator;
        this.reportService = reportService;
        this.notificationService = notificationService;
        this.sessionStore = sessionStore;
        this.s3StorageService = s3StorageService;
        this.historyService = historyService;
    }

    /**
     * {@code aws.bedrock.agent.enabled=true}이고 Bedrock Agent 리소스(agent-id/agent-alias-id)가
     * 설정되어 있으면 새 Bedrock Agent 기반 실행부를 쓰고, 그렇지 않으면
     * {@link LegacyExportWorkflowOrchestrator}(고정 파이프라인)로 fallback한다.
     * 이 메서드가 이 컨트롤러에서 유일한 분기점이라, frontend-agent가 호출하는
     * API 계약({@code POST /api/workflow/sessions/{sessionId}/start} 등)은 전혀 바뀌지 않는다.
     */
    private boolean useBedrockAgent() {
        return agentClient.isEnabled();
    }

    // === 첫 화면: 세션(수출 건) 목록 ===

    /** 첫 화면에 보여줄 전체 워크플로우 세션 목록. Project 테이블을 그대로 재사용한다 (별도 저장소 없음). */
    @GetMapping
    public List<WorkflowSessionSummary> listSessions() {
        return projectService.getAll().stream()
                .map(p -> WorkflowSessionSummary.builder()
                        .sessionId(p.getProjectId())
                        .title(p.getTitle())
                        .exportCountry(p.getExportCountry())
                        .importCountry(p.getCountry())
                        .itemName(p.getItem())
                        .hsCode(p.getHsCode())
                        .status(p.getStatus())
                        .createdAt(p.getCreatedAt())
                        .reportAvailable(p.getReportPath() != null)
                        .customsHistoryAvailable(hasCustomsHistory(p))
                        .build())
                .toList();
    }

    /** 세션 상세 (목록에서 특정 건 클릭 시). "이어서 진행" 버튼을 어디로 보낼지 판단할 플래그를 함께 내려준다. */
    @GetMapping("/{sessionId}")
    public WorkflowSessionDetail getSession(@PathVariable String sessionId) {
        Project p = getProjectOrThrow(sessionId);
        List<ProjectDocument> docs = documentService.getDocuments(sessionId);
        boolean hasReviewedIssues = docs.stream().anyMatch(d -> d.getValidationResult() != null && !d.getValidationResult().isBlank());

        return WorkflowSessionDetail.builder()
                .sessionId(p.getProjectId())
                .title(p.getTitle())
                .exportCountry(p.getExportCountry())
                .importCountry(p.getCountry())
                .itemName(p.getItem())
                .hsCode(p.getHsCode())
                .quantity(p.getQuantity())
                .unit(p.getUnit())
                .totalPrice(p.getTotalPrice())
                .currency(p.getCurrency())
                .status(p.getStatus())
                .createdAt(p.getCreatedAt())
                .documentCount(docs.size())
                .hasReviewedIssues(hasReviewedIssues)
                .predictionAvailable(predictionOrchestrator.exists(sessionId))
                .reportAvailable(p.getReportPath() != null)
                .customsHistoryAvailable(hasCustomsHistory(p))
                .build();
    }

    /** submitted_at/cleared_at/보완요청 중 하나라도 채워져 있으면 이미 통관 결과를 기입한 것으로 본다. */
    private boolean hasCustomsHistory(Project p) {
        return p.getSubmittedAt() != null || p.getClearedAt() != null || Boolean.TRUE.equals(p.getHasCorrectionRequest());
    }

    /** 저장된 문서/이슈로 검토 결과 화면을 다시 구성한다 (새로고침/재방문 시 Step2를 다시 실행하지 않고 조회만). */
    @GetMapping("/{sessionId}/review")
    public ReviewResultResponse getReview(@PathVariable String sessionId) {
        getProjectOrThrow(sessionId);
        return useBedrockAgent()
                ? bedrockAgentWorkflowOrchestrator.buildReviewFromStoredData(sessionId)
                : legacyWorkflowOrchestrator.buildReviewFromStoredData(sessionId);
    }

    // === Step1: 기본정보 입력 ===

    @PostMapping
    public WorkflowSessionResponse createSession(@RequestBody WorkflowSessionCreateRequest request) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("title", request.getTitle());
        data.put("export_country", request.getExportCountry());
        data.put("import_country", request.getImportCountry());
        data.put("item_name", request.getItemName());
        data.put("hs_code", request.getHsCode());
        data.put("product_description", request.getProductDescription());
        data.put("quantity", request.getQuantity());
        data.put("unit", request.getUnit());
        data.put("total_price", request.getTotalPrice());
        data.put("currency", request.getCurrency());
        data.put("origin_country", request.getOriginCountry());
        data.put("transport_mode", request.getTransportMode());
        data.put("departure_port", request.getDeparturePort());
        data.put("arrival_port", request.getArrivalPort());
        data.put("exporter_info", request.getExporterInfo());
        data.put("importer_info", request.getImporterInfo());
        data.put("notes", request.getNotes());

        Project project = projectService.create(data);
        sessionStore.getOrCreate(project.getProjectId());
        // 업로드 화면에 들어가기 전에 국가·품목·HS Code 기준 전체 필수 문서를 확정한다.
        // 이전에는 기본 2종만 생성하고 Agent 실행 후에야 추천을 수행해 업로드 화면에
        // Commercial Invoice와 Packing List만 보이는 문제가 있었다.
        documentService.recommendDocuments(project);
        log.info("[ExportWorkflowController] 새 워크플로우 세션 생성: sessionId={}", project.getProjectId());

        return WorkflowSessionResponse.builder()
                .sessionId(project.getProjectId())
                .title(project.getTitle())
                .status(project.getStatus())
                .build();
    }

    /** Step1 준비 서류 업로드 (다중 파일, 종류 지정 가능). OCR은 여기서 하지 않고 Step2에서 일괄 수행한다. */
    @PostMapping("/{sessionId}/documents")
    public Map<String, Object> uploadDocument(@PathVariable String sessionId,
                                               @RequestParam("file") MultipartFile file,
                                               @RequestParam(value = "documentType", required = false) String documentType) throws IOException {
        getProjectOrThrow(sessionId);
        byte[] content = file.getBytes();
        String contentType = file.getContentType() != null ? file.getContentType() : "";
        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "unknown";

        // Step1은 "현재 준비한 서류 업로드"만 담당한다. OCR은 Step2 Document Agent가 일괄 수행.
        ProjectDocument doc = documentService.uploadOriginal(sessionId, documentType, fileName, contentType, content, null);
        return documentToMap(doc);
    }

    @GetMapping("/{sessionId}/documents")
    public List<Map<String, Object>> listDocuments(@PathVariable String sessionId) {
        getProjectOrThrow(sessionId);
        return documentService.getDocuments(sessionId).stream().map(this::documentToMap).toList();
    }

    /**
     * 생성/업로드된 문서 하나를 다운로드한다.
     * - 원본 파일이 있는(업로드한) 문서: S3 original/에 저장된 바이너리를 원래 파일명/타입 그대로 반환.
     * - Python 문서 생성기(PythonDocumentGeneratorTool)가 만든 문서: generatedS3Key가
     *   generated/docx/*.docx 또는 generated/pdf/*.pdf를 가리키므로, 그 바이너리를 그대로 반환한다.
     * - LLM 자유생성(GenerateDocumentTool) 문서: generatedS3Key가 JSON(.json)을 가리키므로,
     *   그 안의 markdown 필드를 꺼내 .md 파일로 반환한다 (JSON 원본도 필요하면
     *   추후 ?format=json 쿼리 파라미터로 확장 가능하나, 지금은 다운로드=검토용 텍스트로 충분하다고 판단).
     */
    @GetMapping("/{sessionId}/documents/{documentType}/download")
    public ResponseEntity<ByteArrayResource> downloadDocument(@PathVariable String sessionId,
                                                               @PathVariable String documentType) {
        getProjectOrThrow(sessionId);
        Optional<ProjectDocument> docOpt = documentService.getDocuments(sessionId).stream()
                .filter(d -> d.getDocumentType().equals(documentType))
                .findFirst();
        ProjectDocument doc = docOpt.orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "문서를 찾을 수 없습니다: " + documentType));

        if (doc.getS3Key() != null) {
            byte[] content = s3StorageService.download(doc.getS3Key());
            String fileName = doc.getFileName() != null ? doc.getFileName() : documentType;
            MediaType mediaType = doc.getFileType() != null
                    ? MediaType.parseMediaType(doc.getFileType()) : MediaType.APPLICATION_OCTET_STREAM;
            return buildDownloadResponse(content, fileName, mediaType);
        }

        if (doc.getGeneratedS3Key() != null) {
            String key = doc.getGeneratedS3Key();
            if (key.endsWith(".docx")) {
                byte[] content = s3StorageService.download(key);
                String fileName = safeFileName(documentType) + ".docx";
                return buildDownloadResponse(content, fileName,
                        MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
            }
            if (key.endsWith(".pdf")) {
                byte[] content = s3StorageService.download(key);
                String fileName = safeFileName(documentType) + ".pdf";
                return buildDownloadResponse(content, fileName, MediaType.APPLICATION_PDF);
            }

            String markdown = extractMarkdown(documentService.getGeneratedContent(doc));
            String fileName = safeFileName(documentType) + ".md";
            return buildDownloadResponse(markdown.getBytes(StandardCharsets.UTF_8), fileName,
                    MediaType.parseMediaType("text/markdown; charset=UTF-8"));
        }

        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "다운로드할 파일이 없습니다: " + documentType);
    }

    private ResponseEntity<ByteArrayResource> buildDownloadResponse(byte[] content, String fileName, MediaType mediaType) {
        ByteArrayResource resource = new ByteArrayResource(content);
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString())
                .contentLength(content.length)
                .body(resource);
    }

    private String extractMarkdown(String rawGeneratedJson) {
        if (rawGeneratedJson == null) return "";
        try {
            Map<String, Object> parsed = new com.fasterxml.jackson.databind.ObjectMapper()
                    .readValue(rawGeneratedJson, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
            Object markdown = parsed.get("markdown");
            return markdown != null ? markdown.toString() : rawGeneratedJson;
        } catch (Exception e) {
            return rawGeneratedJson;
        }
    }

    private String safeFileName(String documentType) {
        return documentType.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    // === Step2: Document Agent 실행 + SSE 로그는 AgentStreamController가 담당 ===

    @PostMapping("/{sessionId}/start")
    public ReviewResultResponse start(@PathVariable String sessionId) {
        getProjectOrThrow(sessionId);
        return useBedrockAgent()
                ? bedrockAgentWorkflowOrchestrator.runDocumentReview(sessionId)
                : legacyWorkflowOrchestrator.runDocumentReview(sessionId);
    }

    // === Step2-1: 수정 후 재검토 ===

    @PostMapping("/{sessionId}/revise")
    public ReviewResultResponse revise(@PathVariable String sessionId, @RequestBody(required = false) ReviseRequest request) {
        getProjectOrThrow(sessionId);
        Map<String, String> updates = request != null ? request.getUpdatedDocumentContents() : null;
        List<FieldEdit> fieldEdits = request != null ? request.getFieldEdits() : null;
        return useBedrockAgent()
                ? bedrockAgentWorkflowOrchestrator.reviseAndReReview(sessionId, updates, fieldEdits)
                : legacyWorkflowOrchestrator.reviseAndReReview(sessionId, updates, fieldEdits);
    }

    // === Step2-2 -> Step3: 그대로 진행 (Prediction Agent) ===

    @PostMapping("/{sessionId}/proceed")
    public PredictionResultResponse proceed(@PathVariable String sessionId) {
        getProjectOrThrow(sessionId);
        return predictionOrchestrator.predict(sessionId);
    }

    @GetMapping("/{sessionId}/prediction")
    public PredictionResultResponse getPrediction(@PathVariable String sessionId) {
        getProjectOrThrow(sessionId);
        return predictionOrchestrator.getExisting(sessionId);
    }

    // === Step4: 최종 보고서 ===

    @PostMapping("/{sessionId}/report")
    public FinalReportResponse generateReport(@PathVariable String sessionId) {
        Project project = getProjectOrThrow(sessionId);
        WorkflowSession session = sessionStore.getOrCreate(sessionId);
        session.setCurrentStep(WorkflowSession.Step.FINAL_REPORT);

        Project updated = reportService.generateReport(project);
        String riskLevel = predictionOrchestrator.getExisting(sessionId).getRiskLevel();
        notificationService.notifyReviewCompleted(sessionId, updated.getTitle(), riskLevel);

        List<Map<String, Object>> finalDocs = documentService.getDocuments(sessionId).stream()
                .filter(d -> d.getGeneratedS3Key() != null)
                .map(this::documentToMap)
                .toList();

        return FinalReportResponse.builder()
                .sessionId(sessionId)
                .finalDecision(updated.getFinalDecision())
                .reportContent(reportService.getReportContent(updated))
                .finalDocuments(List.of()) // GeneratedDocumentDto 변환은 필요 시 확장 (지금은 문서 목록은 /documents로 별도 조회)
                .prediction(predictionOrchestrator.getExisting(sessionId))
                .revisionHistory(session.getRevisionHistorySnapshot())
                .build();
    }

    @GetMapping("/{sessionId}/report")
    public FinalReportResponse getReport(@PathVariable String sessionId) {
        Project project = getProjectOrThrow(sessionId);
        if (project.getReportPath() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "보고서가 없습니다.");
        }
        WorkflowSession session = sessionStore.getOrCreate(sessionId);
        return FinalReportResponse.builder()
                .sessionId(sessionId)
                .finalDecision(project.getFinalDecision())
                .reportContent(reportService.getReportContent(project))
                .finalDocuments(List.of())
                .prediction(predictionOrchestrator.getExisting(sessionId))
                .revisionHistory(session.getRevisionHistorySnapshot())
                .build();
    }

    // === 통관 이력: 보고서 완료 후 실제 통관 결과를 기입 ===

    @PostMapping("/{sessionId}/customs-history")
    public CustomsHistoryResponse createCustomsHistory(@PathVariable String sessionId,
                                                         @RequestBody CustomsHistoryRequest request) {
        getProjectOrThrow(sessionId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("submitted_at", request.getSubmittedAt());
        data.put("cleared_at", request.getClearedAt());
        data.put("actual_duration_days", request.getActualDurationDays());
        data.put("has_correction_request", request.isHasCorrectionRequest());
        data.put("correction_reason", request.getCorrectionReason());
        data.put("rejected", request.isRejected());
        data.put("memo", request.getMemo());

        Project updated = historyService.recordOutcome(sessionId, data)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "세션을 찾을 수 없습니다: " + sessionId));
        return toCustomsHistoryResponse(updated);
    }

    @GetMapping("/{sessionId}/customs-history")
    public CustomsHistoryResponse getCustomsHistory(@PathVariable String sessionId) {
        getProjectOrThrow(sessionId);
        return historyService.getOutcome(sessionId).map(this::toCustomsHistoryResponse).orElse(null);
    }

    private CustomsHistoryResponse toCustomsHistoryResponse(Project p) {
        return CustomsHistoryResponse.builder()
                .submittedAt(p.getSubmittedAt())
                .clearedAt(p.getClearedAt())
                .actualDurationDays(p.getActualDurationDays())
                .hasCorrectionRequest(Boolean.TRUE.equals(p.getHasCorrectionRequest()))
                .correctionReason(p.getCorrectionReason())
                .rejected(Boolean.TRUE.equals(p.getRejected()))
                .memo(p.getMemo())
                .build();
    }

    // === helper ===

    private Project getProjectOrThrow(String sessionId) {
        return projectService.getById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "세션(프로젝트)을 찾을 수 없습니다: " + sessionId));
    }

    private Map<String, Object> documentToMap(ProjectDocument d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("documentType", d.getDocumentType());
        m.put("status", d.getStatus());
        m.put("required", d.getRequired());
        m.put("source", d.getSource());
        m.put("s3Key", d.getS3Key());
        m.put("generatedS3Key", d.getGeneratedS3Key());
        m.put("content", d.getGeneratedS3Key() != null ? documentService.getGeneratedContent(d) : null);
        m.put("ocrText", d.getOcrResult());
        m.put("reason", d.getReason());
        m.put("version", d.getVersion());
        m.put("fileName", d.getFileName());
        m.put("fileType", d.getFileType());
        return m;
    }
}
