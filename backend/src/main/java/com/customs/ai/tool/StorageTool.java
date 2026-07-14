package com.customs.ai.tool;

import com.customs.ai.dto.agent.GeneratedDocumentDto;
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
import java.util.Optional;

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

    private String slug(String type) {
        if (type == null) return "document";
        String s = type.trim().toLowerCase()
                .replaceAll("[^a-z0-9가-힣]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
        return s.isEmpty() ? "document" : s;
    }
}
