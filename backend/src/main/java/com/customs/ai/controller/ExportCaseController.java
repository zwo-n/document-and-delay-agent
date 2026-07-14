package com.customs.ai.controller;

import com.customs.ai.dto.*;
import com.customs.ai.model.Prediction;
import com.customs.ai.model.Project;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.provider.OCRProvider;
import com.customs.ai.service.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.*;

@RestController
@RequestMapping("/api/export-cases")
public class ExportCaseController {

    private final ProjectService projectService;
    private final DocumentService documentService;
    private final RiskPredictionService riskPredictionService;
    private final ReportService reportService;
    private final HistoryService historyService;
    private final NotificationService notificationService;
    private final OCRProvider ocrProvider;

    public ExportCaseController(ProjectService projectService,
                                 DocumentService documentService,
                                 RiskPredictionService riskPredictionService,
                                 ReportService reportService,
                                 HistoryService historyService,
                                 NotificationService notificationService,
                                 OCRProvider ocrProvider) {
        this.projectService = projectService;
        this.documentService = documentService;
        this.riskPredictionService = riskPredictionService;
        this.reportService = reportService;
        this.historyService = historyService;
        this.notificationService = notificationService;
        this.ocrProvider = ocrProvider;
    }

    // === CRUD Endpoints ===

    @PostMapping("")
    public Map<String, Object> createExportCase(@RequestBody ExportCaseCreateRequest request) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("title", request.getTitle());
        data.put("export_country", request.getExportCountry());
        data.put("import_country", request.getImportCountry());
        data.put("item_name", request.getItemName());
        if (request.getHsCode() != null) data.put("hs_code", request.getHsCode());
        if (request.getProductDescription() != null) data.put("product_description", request.getProductDescription());
        if (request.getQuantity() != null) data.put("quantity", request.getQuantity());
        if (request.getUnit() != null) data.put("unit", request.getUnit());
        if (request.getTotalPrice() != null) data.put("total_price", request.getTotalPrice());
        if (request.getCurrency() != null) data.put("currency", request.getCurrency());
        if (request.getOriginCountry() != null) data.put("origin_country", request.getOriginCountry());
        if (request.getTransportMode() != null) data.put("transport_mode", request.getTransportMode());
        if (request.getDeparturePort() != null) data.put("departure_port", request.getDeparturePort());
        if (request.getArrivalPort() != null) data.put("arrival_port", request.getArrivalPort());
        if (request.getExporterInfo() != null) data.put("exporter_info", request.getExporterInfo());
        if (request.getImporterInfo() != null) data.put("importer_info", request.getImporterInfo());
        if (request.getNotes() != null) data.put("notes", request.getNotes());
        Project p = projectService.create(data);
        return projectToDict(p);
    }

    @GetMapping("")
    public List<Map<String, Object>> listExportCases() {
        return projectService.getAll().stream().map(this::projectToDict).toList();
    }

    @GetMapping("/{caseId}")
    public Map<String, Object> getExportCase(@PathVariable String caseId) {
        return projectService.getById(caseId)
                .map(this::projectToDict)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "수출 건을 찾을 수 없습니다."));
    }

    @PutMapping("/{caseId}")
    public Map<String, Object> updateExportCase(@PathVariable String caseId, @RequestBody ExportCaseUpdateRequest request) {
        Map<String, Object> data = new LinkedHashMap<>();
        if (request.getTitle() != null) data.put("title", request.getTitle());
        if (request.getExportCountry() != null) data.put("export_country", request.getExportCountry());
        if (request.getImportCountry() != null) data.put("import_country", request.getImportCountry());
        if (request.getItemName() != null) data.put("item_name", request.getItemName());
        if (request.getHsCode() != null) data.put("hs_code", request.getHsCode());
        if (request.getProductDescription() != null) data.put("product_description", request.getProductDescription());
        if (request.getQuantity() != null) data.put("quantity", request.getQuantity());
        if (request.getUnit() != null) data.put("unit", request.getUnit());
        if (request.getTotalPrice() != null) data.put("total_price", request.getTotalPrice());
        if (request.getCurrency() != null) data.put("currency", request.getCurrency());
        if (request.getOriginCountry() != null) data.put("origin_country", request.getOriginCountry());
        if (request.getTransportMode() != null) data.put("transport_mode", request.getTransportMode());
        if (request.getDeparturePort() != null) data.put("departure_port", request.getDeparturePort());
        if (request.getArrivalPort() != null) data.put("arrival_port", request.getArrivalPort());
        if (request.getExporterInfo() != null) data.put("exporter_info", request.getExporterInfo());
        if (request.getImporterInfo() != null) data.put("importer_info", request.getImporterInfo());
        if (request.getNotes() != null) data.put("notes", request.getNotes());
        if (request.getStatus() != null) data.put("status", request.getStatus());
        return projectService.update(caseId, data)
                .map(this::projectToDict)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "수출 건을 찾을 수 없습니다."));
    }

    // === Document Recommendation ===

    @PostMapping("/{caseId}/recommend-documents")
    public List<Map<String, Object>> recommendDocuments(@PathVariable String caseId) {
        Project p = getProjectOrThrow(caseId);
        List<ProjectDocument> docs = documentService.recommendDocuments(p);
        return docs.stream().map(this::documentToMap).toList();
    }

    @GetMapping("/{caseId}/required-documents")
    public List<Map<String, Object>> getRequiredDocuments(@PathVariable String caseId) {
        return documentService.getDocuments(caseId).stream()
                .filter(d -> !ProjectDocument.GENERAL_DOCUMENT_TYPE.equals(d.getDocumentType()))
                .map(this::documentToMap).toList();
    }

    @PostMapping("/{caseId}/required-documents")
    public Map<String, Object> addRequiredDocument(@PathVariable String caseId,
                                                    @RequestBody RequiredDocumentCreateRequest request) {
        getProjectOrThrow(caseId);
        ProjectDocument doc = documentService.addManualDocument(
                caseId, request.getDocumentType(), request.getRequired(), request.getReason());
        return documentToMap(doc);
    }

    @DeleteMapping("/{caseId}/required-documents/{documentType}")
    public Map<String, Object> deleteRequiredDocument(@PathVariable String caseId, @PathVariable String documentType) {
        boolean deleted = documentService.deleteDocument(caseId, documentType);
        if (!deleted) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "서류 항목을 찾을 수 없습니다.");
        }
        return Map.of("deleted", true, "document_type", documentType);
    }

    // === Document Generation ===

    @PostMapping("/{caseId}/generate-documents")
    public List<Map<String, Object>> generateDocuments(@PathVariable String caseId) {
        Project p = getProjectOrThrow(caseId);
        List<ProjectDocument> docs = documentService.generateDocuments(p);
        return docs.stream().map(this::documentToMap).toList();
    }

    /** 필요 서류 목록의 특정 한 항목만 생성 (행별 "서류 생성" 버튼) */
    @PostMapping("/{caseId}/generate-documents/{documentType}")
    public Map<String, Object> generateSingleDocument(@PathVariable String caseId, @PathVariable String documentType) {
        Project p = getProjectOrThrow(caseId);
        ProjectDocument doc = documentService.generateSingleDocument(p, documentType);
        return documentToMap(doc);
    }

    @GetMapping("/{caseId}/documents")
    public List<Map<String, Object>> getDocuments(@PathVariable String caseId) {
        return documentService.getDocuments(caseId).stream()
                .filter(d -> d.getGeneratedS3Key() != null)
                .map(this::documentToMap).toList();
    }

    @PutMapping("/{caseId}/documents/{documentType}")
    public Map<String, Object> updateDocument(@PathVariable String caseId, @PathVariable String documentType,
                                               @RequestBody DocumentUpdateRequest body) {
        return documentService.updateGeneratedContent(caseId, documentType, body.getContent())
                .map(this::documentToMap)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "문서를 찾을 수 없습니다."));
    }

    // === File Upload + OCR ===

    @PostMapping("/{caseId}/upload-document")
    public Map<String, Object> uploadDocument(@PathVariable String caseId,
                                              @RequestParam("file") MultipartFile file,
                                              @RequestParam(value = "document_type", required = false) String documentType) throws IOException {
        getProjectOrThrow(caseId);

        byte[] content = file.getBytes();
        String contentType = file.getContentType() != null ? file.getContentType() : "";
        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "unknown";

        // Bedrock Converse Provider일 경우 파일 바이트를 ThreadLocal로 전달
        com.customs.ai.provider.impl.BedrockConverseOCRProvider.setFileBytes(content);
        String ocrText;
        try {
            ocrText = ocrProvider.extractText(fileName, contentType);
        } finally {
            com.customs.ai.provider.impl.BedrockConverseOCRProvider.clearFileBytes();
        }

        ProjectDocument doc = documentService.uploadOriginal(caseId, documentType, fileName, contentType, content, ocrText);
        return documentToMap(doc);
    }

    @GetMapping("/{caseId}/uploaded-documents")
    public List<Map<String, Object>> getUploadedDocuments(@PathVariable String caseId) {
        return documentService.getDocuments(caseId).stream()
                .filter(d -> d.getS3Key() != null)
                .map(this::documentToMap).toList();
    }

    // === Validation ===

    @PostMapping("/{caseId}/validate")
    public List<Map<String, Object>> validateCase(@PathVariable String caseId) {
        Project p = getProjectOrThrow(caseId);
        projectService.update(caseId, Map.of("status", "review_pending"));
        List<Map<String, Object>> issues = documentService.validate(p);
        return issues;
    }

    @GetMapping("/{caseId}/issues")
    public List<Map<String, Object>> getIssues(@PathVariable String caseId) {
        return documentService.getIssues(caseId);
    }

    /** issueRef 형식: "{documentType}#{index}" (검토 결과 배열 내 위치) */
    @PostMapping("/{caseId}/issues/{issueRef}/fix")
    public Map<String, Object> fixIssue(@PathVariable String caseId, @PathVariable String issueRef) {
        String[] parts = issueRef.split("#");
        if (parts.length != 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "잘못된 이슈 참조입니다.");
        }
        String documentType = parts[0];
        int index;
        try {
            index = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "잘못된 이슈 참조입니다.");
        }
        return documentService.applyFix(caseId, documentType, index)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "이슈를 찾을 수 없습니다."));
    }

    // === Risk Prediction ===

    @PostMapping("/{caseId}/predict-risk")
    public Map<String, Object> predictRisk(@PathVariable String caseId) {
        Project p = getProjectOrThrow(caseId);
        return riskPredictionService.predict(p);
    }

    @GetMapping("/{caseId}/prediction")
    public Map<String, Object> getPrediction(@PathVariable String caseId) {
        return riskPredictionService.getPrediction(caseId)
                .map(this::predictionToMap)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "예측 결과가 없습니다."));
    }

    // === Report ===

    @PostMapping("/{caseId}/generate-report")
    public Map<String, Object> generateReport(@PathVariable String caseId) {
        Project p = getProjectOrThrow(caseId);
        Project updated = reportService.generateReport(p);
        String riskLevel = riskPredictionService.getPrediction(caseId)
                .map(this::riskLevelLabel)
                .orElse(null);
        notificationService.notifyReviewCompleted(caseId, updated.getTitle(), riskLevel);
        Map<String, Object> result = projectToDict(updated);
        result.put("report_content", reportService.getReportContent(updated));
        return result;
    }

    /** Predictions.risk(0~1 비율)를 low/medium/high 등급 문자열로 환산한다 (알림 메시지용). */
    private String riskLevelLabel(Prediction pr) {
        double risk = pr.getRisk() != null ? pr.getRisk() : 0;
        if (risk >= 0.5) return "high";
        if (risk >= 0.25) return "medium";
        return "low";
    }

    @GetMapping("/{caseId}/report")
    public Map<String, Object> getReport(@PathVariable String caseId) {
        Project p = getProjectOrThrow(caseId);
        if (p.getReportPath() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "보고서가 없습니다.");
        }
        Map<String, Object> result = projectToDict(p);
        result.put("report_content", reportService.getReportContent(p));
        return result;
    }

    // === Customs History (Projects 테이블에 직접 저장) ===

    @PostMapping("/{caseId}/customs-history")
    public Map<String, Object> createCustomsHistory(@PathVariable String caseId,
                                                     @RequestBody CustomsHistoryCreateRequest request) {
        getProjectOrThrow(caseId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("submitted_at", request.getSubmittedAt());
        data.put("cleared_at", request.getClearedAt());
        data.put("actual_duration_days", request.getActualDurationDays());
        data.put("has_correction_request", request.isHasCorrectionRequest());
        data.put("correction_reason", request.getCorrectionReason());
        data.put("rejected", request.isRejected());
        data.put("memo", request.getMemo());
        return historyService.recordOutcome(caseId, data)
                .map(this::projectToDict)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "수출 건을 찾을 수 없습니다."));
    }

    @GetMapping("/{caseId}/customs-history")
    public Object getCustomsHistory(@PathVariable String caseId) {
        return historyService.getOutcome(caseId).map(this::projectToDict).orElse(null);
    }

    // === Template Search ===

    @GetMapping("/templates/search")
    public List<Map<String, Object>> searchTemplates(
            @RequestParam(value = "import_country", required = false) String importCountry,
            @RequestParam(value = "hs_code", required = false) String hsCode,
            @RequestParam(value = "item_name", required = false) String itemName) {
        return projectService.searchTemplates(importCountry, hsCode, itemName)
                .stream().map(this::projectToDict).toList();
    }

    // === Helper Methods ===

    private Project getProjectOrThrow(String caseId) {
        return projectService.getById(caseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "수출 건을 찾을 수 없습니다."));
    }

    private Map<String, Object> projectToDict(Project p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getProjectId());
        m.put("title", p.getTitle());
        m.put("export_country", p.getExportCountry());
        m.put("import_country", p.getCountry());
        m.put("item_name", p.getItem());
        m.put("hs_code", p.getHsCode());
        m.put("product_description", p.getProductDescription());
        m.put("quantity", p.getQuantity());
        m.put("unit", p.getUnit());
        m.put("total_price", p.getTotalPrice());
        m.put("currency", p.getCurrency());
        m.put("origin_country", p.getOriginCountry());
        m.put("transport_mode", p.getTransportMode());
        m.put("departure_port", p.getDeparturePort());
        m.put("arrival_port", p.getArrivalPort());
        m.put("exporter_info", p.getExporterInfo());
        m.put("importer_info", p.getImporterInfo());
        m.put("notes", p.getNotes());
        m.put("status", p.getStatus());
        m.put("created_at", p.getCreatedAt());
        m.put("updated_at", p.getUpdatedAt());
        m.put("summary", p.getSummary());
        m.put("final_decision", p.getFinalDecision());
        m.put("report_path", p.getReportPath());
        m.put("submitted_at", p.getSubmittedAt());
        m.put("cleared_at", p.getClearedAt());
        m.put("actual_duration_days", p.getActualDurationDays());
        m.put("has_correction_request", p.getHasCorrectionRequest());
        m.put("correction_reason", p.getCorrectionReason());
        m.put("rejected", p.getRejected());
        m.put("memo", p.getMemo());
        return m;
    }

    private Map<String, Object> documentToMap(ProjectDocument d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getDocumentType());
        m.put("document_type", d.getDocumentType());
        m.put("status", d.getStatus());
        m.put("required", d.getRequired());
        m.put("source", d.getSource());
        m.put("s3_key", d.getS3Key());
        m.put("generated_s3_key", d.getGeneratedS3Key());
        m.put("content", d.getGeneratedS3Key() != null ? documentService.getGeneratedContent(d) : null);
        m.put("ocr_text", d.getOcrResult());
        m.put("reason", d.getReason());
        m.put("regulation_reference", d.getRegulationReference());
        m.put("version", d.getVersion());
        m.put("file_name", d.getFileName());
        m.put("file_type", d.getFileType());
        m.put("created_at", d.getCreatedAt());
        m.put("updated_at", d.getUpdatedAt());
        m.put("uploaded_at", d.getCreatedAt());
        return m;
    }

    private Map<String, Object> predictionToMap(Prediction pr) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("project_id", pr.getProjectId());
        m.put("risk", pr.getRisk());
        m.put("expected_days", pr.getExpectedDays());
        m.put("reason", pr.getReason());
        m.put("model_version", pr.getModelVersion());
        m.put("created_at", pr.getCreatedAt());
        return m;
    }
}
