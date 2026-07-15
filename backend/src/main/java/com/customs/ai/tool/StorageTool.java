package com.customs.ai.tool;

import com.customs.ai.dto.agent.GeneratedDocumentDto;
import com.customs.ai.dto.agent.ValidationIssueDto;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.repository.DocumentRepository;
import com.customs.ai.service.S3StorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Document Agent Tool: 저장.
 *
 * <p>GenerateDocumentTool의 생성 결과나 OCRTool의 추출 결과를
 * DynamoDB(Documents 테이블)와 S3(generated/ 또는 original/ 폴더)에 저장한다.
 * 실제 저장 로직은 기존 {@link S3StorageService}/{@link DocumentRepository}를
 * 그대로 재사용하여, Agent 도입으로 저장 방식이 이중화되지 않도록 한다.
 */
@Component
public class StorageTool {

    private static final Logger log = LoggerFactory.getLogger(StorageTool.class);
    private static final DateTimeFormatter TS = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final DocumentRepository documentRepository;
    private final S3StorageService s3StorageService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public StorageTool(DocumentRepository documentRepository, S3StorageService s3StorageService) {
        this.documentRepository = documentRepository;
        this.s3StorageService = s3StorageService;
    }

    /**
     * GenerateDocumentTool이 만든 문서(JSON+Markdown)를 S3(generated/)와 DynamoDB(Documents)에 저장한다.
     * Markdown은 JSON 문서 안에 함께 담아 하나의 파일로 S3에 저장한다 (버전 관리 단순화를 위해 파일 1개로 유지).
     */
    public GeneratedDocumentDto saveGeneratedDocument(String projectId, GeneratedDocumentDto document) {
        try {
            String payload = objectMapper.writeValueAsString(java.util.Map.of(
                    "json", document.getJson(),
                    "markdown", document.getMarkdown()
            ));

            String fileName = projectId + "_" + slug(document.getDocumentType()) + ".json";
            String s3Key = s3StorageService.uploadGenerated(fileName, payload.getBytes(StandardCharsets.UTF_8), "application/json");

            Optional<ProjectDocument> existing = documentRepository.findByProjectIdAndDocumentType(
                    projectId, document.getDocumentType());
            String now = LocalDateTime.now().format(TS);

            ProjectDocument doc = existing.orElseGet(() -> ProjectDocument.builder()
                    .projectId(projectId)
                    .documentType(document.getDocumentType())
                    .required(true)
                    .source("AI")
                    .createdAt(now)
                    .build());

            doc.setGeneratedS3Key(s3Key);
            doc.setStatus("GENERATED");
            doc.setVersion((doc.getVersion() != null ? doc.getVersion() : 0) + 1);
            doc.setUpdatedAt(now);
            documentRepository.save(doc);

            log.info("[StorageTool] 생성 문서 저장 완료: projectId={}, documentType={}, s3Key={}",
                    projectId, document.getDocumentType(), s3Key);

            document.setProjectId(projectId);
            document.setS3Key(s3Key);
            document.setVersion(doc.getVersion());
            return document;
        } catch (Exception e) {
            log.error("[StorageTool] 생성 문서 저장 실패 (projectId={}, documentType={})",
                    projectId, document.getDocumentType(), e);
            throw new RuntimeException("생성 문서 저장 중 오류가 발생했습니다.", e);
        }
    }

    /** OCR 결과를 DynamoDB에 저장한다 (원본 파일은 이미 original/ 에 업로드된 상태를 가정). */
    public ProjectDocument saveOcrResult(String projectId, String documentType, String fileName,
                                          String contentType, String s3Key, String ocrText) {
        String type = (documentType != null && !documentType.isBlank()) ? documentType : ProjectDocument.GENERAL_DOCUMENT_TYPE;
        Optional<ProjectDocument> existing = documentRepository.findByProjectIdAndDocumentType(projectId, type);
        String now = LocalDateTime.now().format(TS);

        ProjectDocument doc = existing.orElseGet(() -> ProjectDocument.builder()
                .projectId(projectId)
                .documentType(type)
                .required(true)
                .source("MANUAL")
                .createdAt(now)
                .build());

        doc.setS3Key(s3Key);
        doc.setFileName(fileName);
        doc.setFileType(contentType);
        doc.setOcrResult(ocrText);
        doc.setStatus("OCR_DONE");
        doc.setUpdatedAt(now);

        ProjectDocument saved = documentRepository.save(doc);
        log.info("[StorageTool] OCR 결과 저장 완료: projectId={}, documentType={}", projectId, type);
        return saved;
    }

    /** 원본 파일을 S3(original/)에 업로드한다. */
    public String uploadOriginal(String projectId, String fileName, byte[] content, String contentType) {
        return s3StorageService.uploadOriginal(projectId + "_" + fileName, content, contentType);
    }

    /**
     * PythonDocumentGeneratorTool이 만든 .docx(+ 있으면 .pdf)를 S3(generated/docx/, generated/pdf/)에
     * 업로드하고 DynamoDB에 저장한다. LLM 생성 경로(saveGeneratedDocument)와 저장 위치를 prefix로만
     * 구분하고 DynamoDB 스키마는 그대로 재사용한다 (generatedS3Key에는 다운로드 시 우선 제공할 파일,
     * 즉 PDF가 있으면 PDF 키, 없으면 docx 키를 저장한다).
     */
    public GeneratedDocumentDto saveGeneratedFile(String projectId, GeneratedDocumentDto document,
                                                   byte[] docxBytes, byte[] pdfBytesOrNull) {
        String baseFileName = projectId + "_" + slug(document.getDocumentType());
        String docxKey = s3StorageService.uploadGeneratedDocx(baseFileName + ".docx", docxBytes);
        String pdfKey = pdfBytesOrNull != null ? s3StorageService.uploadGeneratedPdf(baseFileName + ".pdf", pdfBytesOrNull) : null;
        String primaryKey = pdfKey != null ? pdfKey : docxKey;

        Optional<ProjectDocument> existing = documentRepository.findByProjectIdAndDocumentType(
                projectId, document.getDocumentType());
        String now = LocalDateTime.now().format(TS);

        ProjectDocument doc = existing.orElseGet(() -> ProjectDocument.builder()
                .projectId(projectId)
                .documentType(document.getDocumentType())
                .required(true)
                .source("AI")
                .createdAt(now)
                .build());

        doc.setGeneratedS3Key(primaryKey);
        doc.setStatus("GENERATED");
        doc.setVersion((doc.getVersion() != null ? doc.getVersion() : 0) + 1);
        doc.setUpdatedAt(now);
        documentRepository.save(doc);

        log.info("[StorageTool] Python 생성 문서 저장 완료: projectId={}, documentType={}, docxKey={}, pdfKey={}",
                projectId, document.getDocumentType(), docxKey, pdfKey);

        document.setProjectId(projectId);
        document.setDocxS3Key(docxKey);
        document.setPdfS3Key(pdfKey);
        document.setS3Key(primaryKey);
        document.setVersion(doc.getVersion());
        return document;
    }

    /**
     * ValidationTool/ConsistencyValidationTool이 만든 {@link ValidationIssueDto}(camelCase, severity 소문자)를
     * {@link ProjectDocument#getValidationResult()}가 기존에 쓰던 형식(snake_case, severity 대문자,
     * resolved 플래그 포함)으로 변환해 저장하는 어댑터.
     *
     * <p>이 변환이 없으면 {@code RiskPredictionService}/{@code ReportService}가
     * {@code issue.get("issue_type")}, {@code issue.get("severity")=="HIGH"} 같은 키로
     * 파싱하다가 조용히 실패해서(키 불일치로 null 취급) 위험도 계산과 보고서 생성이
     * Document Agent가 만든 이슈를 하나도 반영하지 못하게 된다. 새 저장 방식을 만드는 게 아니라
     * 기존 저장 형식에 새 데이터 소스를 맞춰 끼워넣는 역할이다.
     */
    public void saveValidationResult(String projectId, String documentType, List<ValidationIssueDto> issues) {
        String type = (documentType != null && !documentType.isBlank()) ? documentType : ProjectDocument.GENERAL_DOCUMENT_TYPE;
        Optional<ProjectDocument> existing = documentRepository.findByProjectIdAndDocumentType(projectId, type);
        String now = LocalDateTime.now().format(TS);

        ProjectDocument doc = existing.orElseGet(() -> ProjectDocument.builder()
                .projectId(projectId)
                .documentType(type)
                .required(true)
                .source("AI")
                .createdAt(now)
                .build());

        List<Map<String, Object>> legacyFormat = issues.stream()
                .map(this::toLegacyIssueFormat)
                .collect(Collectors.toList());

        try {
            doc.setValidationResult(objectMapper.writeValueAsString(legacyFormat));
        } catch (Exception e) {
            log.warn("[StorageTool] 검증 결과 직렬화 실패 (projectId={}, documentType={}): {}", projectId, type, e.getMessage());
            doc.setValidationResult("[]");
        }
        doc.setStatus("VALIDATED");
        doc.setUpdatedAt(now);
        documentRepository.save(doc);

        log.info("[StorageTool] 검증 결과 저장 완료: projectId={}, documentType={}, 이슈 {}건", projectId, type, issues.size());
    }

    private Map<String, Object> toLegacyIssueFormat(ValidationIssueDto issue) {
        Map<String, Object> legacy = new LinkedHashMap<>();
        legacy.put("severity", issue.getSeverity() != null ? issue.getSeverity().toUpperCase() : "MEDIUM");
        legacy.put("issue_type", issue.getIssueType());
        legacy.put("message", issue.getMessage());
        legacy.put("evidence", issue.getRegulationReference());
        legacy.put("suggestion", issue.getSuggestion());
        legacy.put("auto_fixable", issue.isAutoFixable());
        legacy.put("resolved", false);
        legacy.put("field", issue.getField());
        legacy.put("document_type", issue.getDocumentType());
        return legacy;
    }

    private String slug(String type) {
        if (type == null) return "document";
        String s = type.trim().toLowerCase()
                .replaceAll("[^a-z0-9가-힣]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
        return s.isEmpty() ? "document" : s;
    }
}
