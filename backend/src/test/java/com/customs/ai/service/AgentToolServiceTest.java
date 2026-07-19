package com.customs.ai.service;

import com.customs.ai.dto.agent.CrossValidationDto;
import com.customs.ai.dto.agent.GeneratedDocumentDto;
import com.customs.ai.dto.agent.ValidationIssueDto;
import com.customs.ai.dto.agenttools.AgentToolDtos.*;
import com.customs.ai.event.AgentEventPublisher;
import com.customs.ai.model.Project;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.repository.ProjectRepository;
import com.customs.ai.tool.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Bedrock Agent Action Group operation 하나가 들어왔을 때, {@link AgentToolService}가
 * 기존 Tool/S3/Storage 컴포넌트에 어떻게 위임하는지 action별로 검증한다.
 *
 * <p>실제 AWS Bedrock Agent, S3, Python 프로세스는 호출하지 않는다. 여기서는 "Agent가
 * 어떤 action을 선택했다"는 전제에서 Java adapter가 올바른 기존 Tool을 부르는지만 본다.
 */
@ExtendWith(MockitoExtension.class)
class AgentToolServiceTest {

    @Mock private ProjectRepository projectRepository;
    @Mock private DocumentService documentService;
    @Mock private KnowledgeSearchTool knowledgeSearchTool;
    @Mock private OCRTool ocrTool;
    @Mock private ValidationTool validationTool;
    @Mock private ConsistencyValidationTool consistencyValidationTool;
    @Mock private GenerateDocumentTool generateDocumentTool;
    @Mock private PythonDocumentGeneratorTool pythonGeneratorTool;
    @Mock private DocxToPdfConverter docxToPdfConverter;
    @Mock private StorageTool storageTool;
    @Mock private S3StorageService s3StorageService;

    private AgentToolService service;

    private static final String PROJECT_ID = "proj-1";

    @BeforeEach
    void setUp() {
        service = new AgentToolService(
                projectRepository,
                documentService,
                knowledgeSearchTool,
                ocrTool,
                validationTool,
                consistencyValidationTool,
                generateDocumentTool,
                pythonGeneratorTool,
                docxToPdfConverter,
                storageTool,
                s3StorageService,
                new AgentEventPublisher());
    }

    @Test
    void load_project_context는_Project와_문서상태를_읽어_Agent에게_준다() {
        Project project = project();
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(documentService.getDocuments(PROJECT_ID)).thenReturn(List.of(
                ProjectDocument.builder().projectId(PROJECT_ID).documentType("Commercial Invoice").status("UPLOADED").build(),
                ProjectDocument.builder().projectId(PROJECT_ID).documentType(ProjectDocument.GENERAL_DOCUMENT_TYPE).status("VALIDATED").build()));

        LoadProjectContextResponse response = service.loadProjectContext(new LoadProjectContextRequest(PROJECT_ID));

        assertThat(response.getProjectId()).isEqualTo(PROJECT_ID);
        assertThat(response.getImportCountry()).isEqualTo("일본");
        assertThat(response.getItemName()).isEqualTo("립스틱");
        assertThat(response.getDocuments())
                .containsEntry("Commercial Invoice", "UPLOADED")
                .doesNotContainKey(ProjectDocument.GENERAL_DOCUMENT_TYPE);
        assertThat(response.getDocumentFiles()).singleElement().satisfies(file -> {
            assertThat(file.getDocumentType()).isEqualTo("Commercial Invoice");
            assertThat(file.isNeedsOcr()).isFalse();
        });
    }

    @Test
    void load_project_context는_OCR에_필요한_S3_메타데이터를_Agent에게_준다() {
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project()));
        when(documentService.getDocuments(PROJECT_ID)).thenReturn(List.of(
                ProjectDocument.builder()
                        .projectId(PROJECT_ID)
                        .documentType("Commercial Invoice")
                        .status("UPLOADED")
                        .source("MANUAL")
                        .s3Key("original/invoice.pdf")
                        .fileName("invoice.pdf")
                        .fileType("application/pdf")
                        .build()));

        LoadProjectContextResponse response = service.loadProjectContext(new LoadProjectContextRequest(PROJECT_ID));

        assertThat(response.getDocumentFiles()).singleElement().satisfies(file -> {
            assertThat(file.getS3Key()).isEqualTo("original/invoice.pdf");
            assertThat(file.getFileName()).isEqualTo("invoice.pdf");
            assertThat(file.getContentType()).isEqualTo("application/pdf");
            assertThat(file.isNeedsOcr()).isTrue();
        });
    }

    @Test
    void update_document_content는_업로드문서의_OCR텍스트를_보존된_메타데이터와_함께_갱신한다() {
        ProjectDocument uploaded = ProjectDocument.builder()
                .projectId(PROJECT_ID).documentType("Commercial Invoice")
                .s3Key("original/invoice.pdf").fileName("invoice.pdf").fileType("application/pdf")
                .build();
        when(documentService.getDocuments(PROJECT_ID)).thenReturn(List.of(uploaded));

        service.updateDocumentContent(PROJECT_ID, "Commercial Invoice", "사용자가 수정한 내용");

        verify(storageTool).saveOcrResult(PROJECT_ID, "Commercial Invoice", "invoice.pdf",
                "application/pdf", "original/invoice.pdf", "사용자가 수정한 내용");
    }

    @Test
    void search_required_documents는_추천서류와_이미_제공된_서류를_비교해_누락목록을_만든다() {
        Project project = project();
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        ProjectDocument invoice = ProjectDocument.builder()
                .projectId(PROJECT_ID).documentType("Commercial Invoice").required(true).reason("상업송장 필요").source("AI").build();
        ProjectDocument packing = ProjectDocument.builder()
                .projectId(PROJECT_ID).documentType("Packing List").required(true).reason("포장정보 필요").source("AI").build();
        ProjectDocument uploadedInvoice = ProjectDocument.builder()
                .projectId(PROJECT_ID).documentType("Commercial Invoice").s3Key("original/invoice.pdf").source("MANUAL").build();

        when(documentService.recommendDocuments(project)).thenReturn(List.of(invoice, packing, uploadedInvoice));
        when(documentService.getDocuments(PROJECT_ID)).thenReturn(List.of(invoice, packing, uploadedInvoice));

        SearchRequiredDocumentsResponse response = service.searchRequiredDocuments(new SearchRequiredDocumentsRequest(PROJECT_ID));

        assertThat(response.getRequiredDocuments()).extracting(SearchRequiredDocumentsResponse.RequiredDocument::getDocumentType)
                .contains("Commercial Invoice", "Packing List");
        assertThat(response.getAlreadyProvidedDocumentTypes()).contains("Commercial Invoice");
        assertThat(response.getMissingRequiredDocumentTypes()).containsExactly("Packing List");
    }

    @Test
    void ocr_document는_S3_key로_원본을_다운로드하고_OCRTool_결과를_저장한다() {
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project()));
        byte[] bytes = "fake-pdf".getBytes();
        when(s3StorageService.download("original/invoice.pdf")).thenReturn(bytes);
        when(ocrTool.extractText("invoice.pdf", "application/pdf", bytes))
                .thenReturn(new OCRTool.OcrResult("invoice text", true, OCRTool.DocumentKind.IMAGE_PDF));

        OcrDocumentResponse response = service.ocrDocument(new OcrDocumentRequest(
                PROJECT_ID, "Commercial Invoice", "original/invoice.pdf", "invoice.pdf", "application/pdf"));

        assertThat(response.isUsedOcr()).isTrue();
        assertThat(response.getDocumentKind()).isEqualTo("IMAGE_PDF");
        assertThat(response.getExtractedTextPreview()).isEqualTo("invoice text");
        verify(storageTool).saveOcrResult(PROJECT_ID, "Commercial Invoice", "invoice.pdf",
                "application/pdf", "original/invoice.pdf", "invoice text");
    }

    @Test
    void generate_missing_document는_Python지원_문서면_PythonGenerator와_StorageTool을_사용한다(@TempDir Path tempDir) throws Exception {
        Project project = project();
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(pythonGeneratorTool.supports("간이수출신고서")).thenReturn(true);

        Path docx = tempDir.resolve("generated.docx");
        Files.write(docx, "docx-bytes".getBytes());

        ValidationIssueDto requiredIssue = ValidationIssueDto.builder()
                .severity("high")
                .field("사업자등록번호")
                .message("직접 입력 필요")
                .required(true)
                .build();
        GeneratedDocumentDto generated = GeneratedDocumentDto.builder()
                .documentType("간이수출신고서")
                .json(Map.of("hs_code", "3304.10"))
                .build();
        when(pythonGeneratorTool.generate(eq("간이수출신고서"), anyMap()))
                .thenReturn(new PythonDocumentGeneratorTool.PythonGenerationResult(generated, docx, List.of(requiredIssue)));
        when(docxToPdfConverter.convertToPdf(docx)).thenReturn(Optional.empty());
        when(storageTool.saveGeneratedFile(eq(PROJECT_ID), eq(generated), any(byte[].class), isNull()))
                .thenReturn(GeneratedDocumentDto.builder()
                        .documentType("간이수출신고서")
                        .s3Key("generated/docx/export.docx")
                        .build());

        GenerateMissingDocumentResponse response = service.generateMissingDocument(
                new GenerateMissingDocumentRequest(PROJECT_ID, "간이수출신고서"));

        assertThat(response.isGeneratedViaPython()).isTrue();
        assertThat(response.getGeneratedS3Key()).isEqualTo("generated/docx/export.docx");
        assertThat(response.getRequiredFieldIssues()).containsExactly(requiredIssue);
        verify(storageTool).saveValidationResult(PROJECT_ID, "간이수출신고서", List.of(requiredIssue));
        verify(generateDocumentTool, never()).generate(anyString(), anyMap(), anyList());
    }

    @Test
    void generate_missing_document는_Python미지원_문서면_KB검색후_LLM생성경로를_사용한다() {
        Project project = project();
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(pythonGeneratorTool.supports("Certificate of Origin")).thenReturn(false);
        when(knowledgeSearchTool.searchForGeneration("한국", "일본", "립스틱", "3304.10", "Certificate of Origin"))
                .thenReturn(List.of("원산지증명서 작성 근거"));

        GeneratedDocumentDto generated = GeneratedDocumentDto.builder()
                .documentType("Certificate of Origin")
                .json(Map.of("origin_country", "한국"))
                .markdown("# Certificate of Origin")
                .build();
        when(generateDocumentTool.generate(eq("Certificate of Origin"), anyMap(), eq(List.of("원산지증명서 작성 근거"))))
                .thenReturn(generated);
        when(storageTool.saveGeneratedDocument(PROJECT_ID, generated))
                .thenReturn(GeneratedDocumentDto.builder()
                        .documentType("Certificate of Origin")
                        .s3Key("generated/coo.json")
                        .build());

        GenerateMissingDocumentResponse response = service.generateMissingDocument(
                new GenerateMissingDocumentRequest(PROJECT_ID, "Certificate of Origin"));

        assertThat(response.isGeneratedViaPython()).isFalse();
        assertThat(response.getGeneratedS3Key()).isEqualTo("generated/coo.json");
        verify(generateDocumentTool).generate(eq("Certificate of Origin"), anyMap(), eq(List.of("원산지증명서 작성 근거")));
        verify(storageTool).saveGeneratedDocument(PROJECT_ID, generated);
    }

    @Test
    void validate_project는_규칙기반_ValidationTool을_실행한다() {
        Project project = project();
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        ValidationIssueDto issue = ValidationIssueDto.builder()
                .severity("high")
                .message("HS Code 오류")
                .build();
        when(validationTool.validateProject(project)).thenReturn(List.of(issue));

        ValidateProjectResponse response = service.validateProject(new ValidateProjectRequest(PROJECT_ID));

        assertThat(response.getIssues()).containsExactly(issue);
        assertThat(response.getHighSeverityCount()).isEqualTo(1);
        verify(validationTool).validateProject(project);
    }

    @Test
    void validate_document는_문서내용과_KB근거로_LLM검증후_결과를_저장한다() {
        Project project = project();
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        ProjectDocument doc = ProjectDocument.builder()
                .projectId(PROJECT_ID)
                .documentType("Commercial Invoice")
                .ocrResult("invoice content")
                .build();
        when(documentService.getDocuments(PROJECT_ID)).thenReturn(List.of(doc));
        when(knowledgeSearchTool.searchForValidation("한국", "일본", "립스틱", "3304.10", "Commercial Invoice"))
                .thenReturn(List.of("검증 근거"));

        ValidationIssueDto issue = ValidationIssueDto.builder()
                .severity("medium")
                .message("라벨 조건 확인 필요")
                .build();
        when(validationTool.validate("Commercial Invoice", "invoice content", List.of("검증 근거")))
                .thenReturn(List.of(issue));

        ValidateDocumentResponse response = service.validateDocument(
                new ValidateDocumentRequest(PROJECT_ID, "Commercial Invoice"));

        assertThat(response.isSavedToStorage()).isTrue();
        assertThat(response.getIssues()).containsExactly(issue);
        verify(storageTool).saveValidationResult(PROJECT_ID, "Commercial Invoice", List.of(issue));
    }

    @Test
    void compare_documents는_생성문서_JSON을_정답지와_비교한다() {
        Project project = project();
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        ProjectDocument generatedDoc = ProjectDocument.builder()
                .projectId(PROJECT_ID)
                .documentType("Commercial Invoice")
                .generatedS3Key("generated/invoice.json")
                .build();
        when(documentService.getDocuments(PROJECT_ID)).thenReturn(List.of(generatedDoc));
        when(documentService.getGeneratedContent(generatedDoc))
                .thenReturn("{\"json\":{\"hs_code\":\"3304.10\",\"quantity\":10},\"markdown\":\"# invoice\"}");

        CrossValidationDto comparison = CrossValidationDto.builder()
                .comparedDocuments(List.of("Commercial Invoice"))
                .rows(List.of())
                .hasMismatch(false)
                .build();
        when(consistencyValidationTool.compareWithAnswerKey(anyMap(), anyMap())).thenReturn(comparison);

        CompareDocumentsResponse response = service.compareDocuments(new CompareDocumentsRequest(PROJECT_ID, null));

        assertThat(response.getCrossValidation()).isSameAs(comparison);

        ArgumentCaptor<Map<String, String>> answerKeyCaptor = ArgumentCaptor.forClass(Map.class);
        ArgumentCaptor<Map<String, Map<String, Object>>> docsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(consistencyValidationTool).compareWithAnswerKey(answerKeyCaptor.capture(), docsCaptor.capture());

        assertThat(answerKeyCaptor.getValue()).containsEntry("HS Code", "3304.10");
        assertThat(docsCaptor.getValue()).containsKey("Commercial Invoice");
    }

    @Test
    void save_validation_result는_StorageTool에_그대로_저장한다() {
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project()));
        ValidationIssueDto issue = ValidationIssueDto.builder()
                .severity("low")
                .message("확인 필요")
                .build();

        SaveValidationResultResponse response = service.saveValidationResult(
                new SaveValidationResultRequest(PROJECT_ID, "Packing List", List.of(issue)));

        assertThat(response.isSaved()).isTrue();
        assertThat(response.getIssueCount()).isEqualTo(1);
        verify(storageTool).saveValidationResult(PROJECT_ID, "Packing List", List.of(issue));
    }

    private Project project() {
        return Project.builder()
                .projectId(PROJECT_ID)
                .title("일본 립스틱 수출")
                .exportCountry("한국")
                .country("일본")
                .item("립스틱")
                .hsCode("3304.10")
                .quantity(10)
                .totalPrice(1000.0)
                .currency("USD")
                .originCountry("한국")
                .exporterInfo("{\"name\":\"PNU Exporter\",\"address\":\"Busan\"}")
                .importerInfo("{\"name\":\"Tokyo Buyer\"}")
                .build();
    }
}
