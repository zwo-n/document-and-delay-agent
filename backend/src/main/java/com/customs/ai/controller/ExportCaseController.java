package com.customs.ai.controller;

import com.customs.ai.dto.*;
import com.customs.ai.entity.*;
import com.customs.ai.provider.OCRProvider;
import com.customs.ai.repository.UploadedDocumentRepository;
import com.customs.ai.service.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

@RestController
@RequestMapping("/api/export-cases")
public class ExportCaseController {

    private final ExportCaseService exportCaseService;
    private final DocumentGenerationService documentGenerationService;
    private final RegulationSearchService regulationSearchService;
    private final ValidationService validationService;
    private final RiskPredictionService riskPredictionService;
    private final ReportService reportService;
    private final HistoryService historyService;
    private final NotificationService notificationService;
    private final OCRProvider ocrProvider;
    private final UploadedDocumentRepository uploadedDocumentRepository;

    @Value("${app.upload-dir:uploads}")
    private String uploadDir;

    public ExportCaseController(ExportCaseService exportCaseService,
                                 DocumentGenerationService documentGenerationService,
                                 RegulationSearchService regulationSearchService,
                                 ValidationService validationService,
                                 RiskPredictionService riskPredictionService,
                                 ReportService reportService,
                                 HistoryService historyService,
                                 NotificationService notificationService,
                                 OCRProvider ocrProvider,
                                 UploadedDocumentRepository uploadedDocumentRepository) {
        this.exportCaseService = exportCaseService;
        this.documentGenerationService = documentGenerationService;
        this.regulationSearchService = regulationSearchService;
        this.validationService = validationService;
        this.riskPredictionService = riskPredictionService;
        this.reportService = reportService;
        this.historyService = historyService;
        this.notificationService = notificationService;
        this.ocrProvider = ocrProvider;
        this.uploadedDocumentRepository = uploadedDocumentRepository;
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
        ExportCase c = exportCaseService.create(data);
        return caseToDict(c);
    }

    @GetMapping("")
    public List<Map<String, Object>> listExportCases() {
        return exportCaseService.getAll().stream().map(this::caseToDict).toList();
    }

    @GetMapping("/{caseId}")
    public Map<String, Object> getExportCase(@PathVariable Long caseId) {
        return exportCaseService.getById(caseId)
                .map(this::caseToDict)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "수출 건을 찾을 수 없습니다."));
    }

    @PutMapping("/{caseId}")
    public Map<String, Object> updateExportCase(@PathVariable Long caseId, @RequestBody ExportCaseUpdateRequest request) {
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
        return exportCaseService.update(caseId, data)
                .map(this::caseToDict)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "수출 건을 찾을 수 없습니다."));
    }

    // === Document Recommendation ===

    @PostMapping("/{caseId}/recommend-documents")
    public List<Map<String, Object>> recommendDocuments(@PathVariable Long caseId) {
        ExportCase c = getCaseOrThrow(caseId);
        List<RequiredDocument> docs = regulationSearchService.recommendDocuments(c);
        return docs.stream().map(this::requiredDocToMap).toList();
    }

    @GetMapping("/{caseId}/required-documents")
    public List<Map<String, Object>> getRequiredDocuments(@PathVariable Long caseId) {
        return regulationSearchService.getRequiredDocuments(caseId).stream()
                .map(this::requiredDocToMap).toList();
    }

    @PostMapping("/{caseId}/required-documents")
    public Map<String, Object> addRequiredDocument(@PathVariable Long caseId,
                                                    @RequestBody RequiredDocumentCreateRequest request) {
        getCaseOrThrow(caseId);
        RequiredDocument doc = regulationSearchService.addManualDocument(
                caseId, request.getDocumentType(), request.getRequired(), request.getReason());
        return requiredDocToMap(doc);
    }

    @DeleteMapping("/{caseId}/required-documents/{docId}")
    public Map<String, Object> deleteRequiredDocument(@PathVariable Long caseId, @PathVariable Long docId) {
        boolean deleted = regulationSearchService.deleteRequiredDocument(caseId, docId);
        if (!deleted) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "서류 항목을 찾을 수 없습니다.");
        }
        return Map.of("deleted", true, "id", docId);
    }

    // === Document Generation ===

    @PostMapping("/{caseId}/generate-documents")
    public List<Map<String, Object>> generateDocuments(@PathVariable Long caseId) {
        ExportCase c = getCaseOrThrow(caseId);
        List<GeneratedDocument> docs = documentGenerationService.generateDocuments(c);
        return docs.stream().map(this::generatedDocToMap).toList();
    }

    /** 필요 서류 목록의 특정 한 항목만 생성 (행별 "서류 생성" 버튼) */
    @PostMapping("/{caseId}/generate-documents/{documentType}")
    public Map<String, Object> generateSingleDocument(@PathVariable Long caseId, @PathVariable String documentType) {
        ExportCase c = getCaseOrThrow(caseId);
        GeneratedDocument doc = documentGenerationService.generateSingleDocument(c, documentType);
        return generatedDocToMap(doc);
    }

    @GetMapping("/{caseId}/documents")
    public List<Map<String, Object>> getDocuments(@PathVariable Long caseId) {
        return documentGenerationService.getDocuments(caseId).stream()
                .map(this::generatedDocToMap).toList();
    }

    @PutMapping("/{caseId}/documents/{docId}")
    public Map<String, Object> updateDocument(@PathVariable Long caseId, @PathVariable Long docId,
                                               @RequestBody DocumentUpdateRequest body) {
        return documentGenerationService.updateDocument(docId, body.getContent())
                .map(doc -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", doc.getId());
                    m.put("document_type", doc.getDocumentType());
                    m.put("content", doc.getContent());
                    m.put("version", doc.getVersion());
                    return m;
                })
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "문서를 찾을 수 없습니다."));
    }

    // === File Upload + OCR ===

    @PostMapping("/{caseId}/upload-document")
    public Map<String, Object> uploadDocument(@PathVariable Long caseId,
                                              @RequestParam("file") MultipartFile file,
                                              @RequestParam(value = "document_type", required = false) String documentType) throws IOException {
        getCaseOrThrow(caseId);

        Path uploadPath = Paths.get(uploadDir).toAbsolutePath();
        Files.createDirectories(uploadPath);

        String ext = "";
        String origName = file.getOriginalFilename();
        if (origName != null && origName.contains(".")) {
            ext = origName.substring(origName.lastIndexOf("."));
        }
        String storedName = UUID.randomUUID().toString().replace("-", "") + ext;
        Path filePath = uploadPath.resolve(storedName);
        file.transferTo(filePath.toFile());

        String ocrText = ocrProvider.extractText(filePath.toString(), file.getContentType() != null ? file.getContentType() : "");

        UploadedDocument doc = UploadedDocument.builder()
                .exportCaseId(caseId)
                .fileName(origName != null ? origName : "unknown")
                .fileType(file.getContentType())
                .filePath(filePath.toString())
                .documentType(documentType)
                .ocrText(ocrText)
                .build();
        doc = uploadedDocumentRepository.save(doc);

        return uploadedDocToMap(doc);
    }

    @GetMapping("/{caseId}/uploaded-documents")
    public List<Map<String, Object>> getUploadedDocuments(@PathVariable Long caseId) {
        return uploadedDocumentRepository.findByExportCaseId(caseId).stream()
                .map(this::uploadedDocToMap).toList();
    }

    // === Validation ===

    @PostMapping("/{caseId}/validate")
    public List<Map<String, Object>> validateCase(@PathVariable Long caseId) {
        ExportCase c = getCaseOrThrow(caseId);
        c.setStatus("review_pending");
        exportCaseService.update(caseId, Map.of("status", "review_pending"));
        List<ValidationIssue> issues = validationService.validate(c);
        return issues.stream().map(this::issueToMap).toList();
    }

    @GetMapping("/{caseId}/issues")
    public List<Map<String, Object>> getIssues(@PathVariable Long caseId) {
        return validationService.getIssues(caseId).stream().map(this::issueToMap).toList();
    }

    @PostMapping("/{caseId}/issues/{issueId}/fix")
    public Map<String, Object> fixIssue(@PathVariable Long caseId, @PathVariable Long issueId) {
        return validationService.applyFix(issueId)
                .map(this::issueToMap)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "이슈를 찾을 수 없습니다."));
    }

    // === Risk Prediction ===

    @PostMapping("/{caseId}/predict-risk")
    public Map<String, Object> predictRisk(@PathVariable Long caseId) {
        ExportCase c = getCaseOrThrow(caseId);
        return riskPredictionService.predict(c);
    }

    // === Report ===

    @PostMapping("/{caseId}/generate-report")
    public Map<String, Object> generateReport(@PathVariable Long caseId) {
        ExportCase c = getCaseOrThrow(caseId);
        ReviewReport report = reportService.generateReport(c);
        notificationService.notifyReviewCompleted(caseId, c.getTitle(), report.getRiskLevel());
        return reportToMap(report);
    }

    @GetMapping("/{caseId}/report")
    public Map<String, Object> getReport(@PathVariable Long caseId) {
        return reportService.getReport(caseId)
                .map(this::reportToMap)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "보고서가 없습니다."));
    }

    // === Customs History ===

    @PostMapping("/{caseId}/customs-history")
    public Map<String, Object> createCustomsHistory(@PathVariable Long caseId,
                                                     @RequestBody CustomsHistoryCreateRequest request) {
        getCaseOrThrow(caseId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("submitted_at", request.getSubmittedAt());
        data.put("cleared_at", request.getClearedAt());
        data.put("actual_duration_days", request.getActualDurationDays());
        data.put("has_correction_request", request.isHasCorrectionRequest());
        data.put("correction_reason", request.getCorrectionReason());
        data.put("rejected", request.isRejected());
        data.put("final_document_path", request.getFinalDocumentPath());
        data.put("memo", request.getMemo());
        CustomsHistory history = historyService.create(caseId, data);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", history.getId());
        result.put("export_case_id", history.getExportCaseId());
        result.put("actual_duration_days", history.getActualDurationDays());
        result.put("has_correction_request", history.getHasCorrectionRequest());
        result.put("correction_reason", history.getCorrectionReason());
        result.put("memo", history.getMemo());
        return result;
    }

    @GetMapping("/{caseId}/customs-history")
    public Object getCustomsHistory(@PathVariable Long caseId) {
        return historyService.getByCase(caseId).map(h -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", h.getId());
            m.put("submitted_at", h.getSubmittedAt() != null ? h.getSubmittedAt().toString() : null);
            m.put("cleared_at", h.getClearedAt() != null ? h.getClearedAt().toString() : null);
            m.put("actual_duration_days", h.getActualDurationDays());
            m.put("has_correction_request", h.getHasCorrectionRequest());
            m.put("correction_reason", h.getCorrectionReason());
            m.put("rejected", h.getRejected());
            m.put("memo", h.getMemo());
            return (Object) m;
        }).orElse(null);
    }

    // === Template Search ===

    @GetMapping("/templates/search")
    public List<Map<String, Object>> searchTemplates(
            @RequestParam(value = "import_country", required = false) String importCountry,
            @RequestParam(value = "hs_code", required = false) String hsCode,
            @RequestParam(value = "item_name", required = false) String itemName) {
        return exportCaseService.searchTemplates(importCountry, hsCode, itemName)
                .stream().map(this::caseToDict).toList();
    }

    // === Helper Methods ===

    private ExportCase getCaseOrThrow(Long caseId) {
        return exportCaseService.getById(caseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "수출 건을 찾을 수 없습니다."));
    }

    private Map<String, Object> caseToDict(ExportCase c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("title", c.getTitle());
        m.put("export_country", c.getExportCountry());
        m.put("import_country", c.getImportCountry());
        m.put("item_name", c.getItemName());
        m.put("hs_code", c.getHsCode());
        m.put("product_description", c.getProductDescription());
        m.put("quantity", c.getQuantity());
        m.put("unit", c.getUnit());
        m.put("total_price", c.getTotalPrice());
        m.put("currency", c.getCurrency());
        m.put("origin_country", c.getOriginCountry());
        m.put("transport_mode", c.getTransportMode());
        m.put("departure_port", c.getDeparturePort());
        m.put("arrival_port", c.getArrivalPort());
        m.put("exporter_info", c.getExporterInfo());
        m.put("importer_info", c.getImporterInfo());
        m.put("notes", c.getNotes());
        m.put("status", c.getStatus());
        m.put("created_at", c.getCreatedAt() != null ? c.getCreatedAt().toString() : null);
        m.put("updated_at", c.getUpdatedAt() != null ? c.getUpdatedAt().toString() : null);
        return m;
    }

    private Map<String, Object> issueToMap(ValidationIssue i) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", i.getId());
        m.put("export_case_id", i.getExportCaseId());
        m.put("document_id", i.getDocumentId());
        m.put("severity", i.getSeverity());
        m.put("issue_type", i.getIssueType());
        m.put("message", i.getMessage());
        m.put("evidence", i.getEvidence());
        m.put("suggestion", i.getSuggestion());
        m.put("auto_fixable", i.getAutoFixable());
        m.put("resolved", i.getResolved());
        return m;
    }

    private Map<String, Object> requiredDocToMap(RequiredDocument d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("document_type", d.getDocumentType());
        m.put("required", d.getRequired());
        m.put("reason", d.getReason());
        m.put("regulation_reference", d.getRegulationReference());
        m.put("source", d.getSource());
        return m;
    }

    private Map<String, Object> uploadedDocToMap(UploadedDocument d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("file_name", d.getFileName());
        m.put("file_type", d.getFileType());
        m.put("document_type", d.getDocumentType());
        m.put("ocr_text", d.getOcrText());
        m.put("uploaded_at", d.getUploadedAt().toString());
        return m;
    }

    private Map<String, Object> generatedDocToMap(GeneratedDocument d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("document_type", d.getDocumentType());
        m.put("content", d.getContent());
        m.put("version", d.getVersion());
        m.put("created_at", d.getCreatedAt().toString());
        return m;
    }

    private Map<String, Object> reportToMap(ReviewReport r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("summary", r.getSummary());
        m.put("risk_score", r.getRiskScore());
        m.put("risk_level", r.getRiskLevel());
        m.put("final_decision", r.getFinalDecision());
        m.put("report_content", r.getReportContent());
        m.put("created_at", r.getCreatedAt().toString());
        return m;
    }
}
