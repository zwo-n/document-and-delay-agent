package com.customs.ai.tool;

import com.customs.ai.dto.agent.GeneratedDocumentDto;
import com.customs.ai.dto.agent.ValidationIssueDto;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.repository.DocumentRepository;
import com.customs.ai.service.S3StorageService;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StorageToolTest {

    private final DocumentRepository documentRepository = mock(DocumentRepository.class);
    private final S3StorageService s3StorageService = mock(S3StorageService.class);
    private final StorageTool tool = new StorageTool(documentRepository, s3StorageService);

    @Test
    void saveGeneratedDocument는_JSON_Markdown_payload를_S3와_DynamoDB에_저장한다() {
        when(s3StorageService.uploadGenerated(anyString(), any(byte[].class), eq("application/json")))
                .thenReturn("generated/proj_invoice.json");
        when(documentRepository.findByProjectIdAndDocumentType("proj-1", "Commercial Invoice"))
                .thenReturn(Optional.empty());
        when(documentRepository.save(any(ProjectDocument.class))).thenAnswer(inv -> inv.getArgument(0));

        GeneratedDocumentDto result = tool.saveGeneratedDocument("proj-1", GeneratedDocumentDto.builder()
                .documentType("Commercial Invoice")
                .json(Map.of("invoice_no", "INV-1"))
                .markdown("# Invoice")
                .build());

        assertThat(result.getS3Key()).isEqualTo("generated/proj_invoice.json");
        assertThat(result.getVersion()).isEqualTo(1);

        verify(s3StorageService).uploadGenerated(contains("commercial_invoice"), any(byte[].class), eq("application/json"));
        verify(documentRepository).save(argThat(doc ->
                "Commercial Invoice".equals(doc.getDocumentType())
                        && "GENERATED".equals(doc.getStatus())
                        && "generated/proj_invoice.json".equals(doc.getGeneratedS3Key())));
    }

    @Test
    void saveGeneratedFile은_DOCX와_PDF를_저장하고_PDF를_primaryKey로_쓴다() {
        when(s3StorageService.uploadGeneratedDocx(anyString(), any(byte[].class))).thenReturn("generated/docx/doc.docx");
        when(s3StorageService.uploadGeneratedPdf(anyString(), any(byte[].class))).thenReturn("generated/pdf/doc.pdf");
        when(documentRepository.findByProjectIdAndDocumentType("proj-1", "간이수출신고서"))
                .thenReturn(Optional.empty());
        when(documentRepository.save(any(ProjectDocument.class))).thenAnswer(inv -> inv.getArgument(0));

        GeneratedDocumentDto result = tool.saveGeneratedFile("proj-1",
                GeneratedDocumentDto.builder().documentType("간이수출신고서").build(),
                "docx".getBytes(StandardCharsets.UTF_8),
                "pdf".getBytes(StandardCharsets.UTF_8));

        assertThat(result.getDocxS3Key()).isEqualTo("generated/docx/doc.docx");
        assertThat(result.getPdfS3Key()).isEqualTo("generated/pdf/doc.pdf");
        assertThat(result.getS3Key()).isEqualTo("generated/pdf/doc.pdf");
    }

    @Test
    void saveValidationResult는_DTO를_legacy_format으로_저장한다() {
        ProjectDocument doc = ProjectDocument.builder()
                .projectId("proj-1")
                .documentType("Commercial Invoice")
                .build();
        when(documentRepository.findByProjectIdAndDocumentType("proj-1", "Commercial Invoice"))
                .thenReturn(Optional.of(doc));
        when(documentRepository.save(any(ProjectDocument.class))).thenAnswer(inv -> inv.getArgument(0));

        ValidationIssueDto issue = ValidationIssueDto.builder()
                .severity("high")
                .issueType("missing_required_field")
                .documentType("Commercial Invoice")
                .field("사업자등록번호")
                .message("필수 입력")
                .regulationReference("template")
                .suggestion("입력 필요")
                .required(true)
                .build();

        tool.saveValidationResult("proj-1", "Commercial Invoice", List.of(issue));

        assertThat(doc.getValidationResult()).contains("\"severity\":\"HIGH\"");
        assertThat(doc.getValidationResult()).contains("\"issue_type\":\"missing_required_field\"");
        assertThat(doc.getValidationResult()).contains("\"field\":\"사업자등록번호\"");
        assertThat(doc.getValidationResult()).contains("\"document_type\":\"Commercial Invoice\"");
    }
}
