package com.customs.ai.controller;

import com.customs.ai.dto.agenttools.AgentToolDtos.*;
import com.customs.ai.service.AgentToolService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Bedrock Agent Action Group이 호출하는 REST 경계({@code /api/agent-tools/**})가
 * {@code action-group-openapi.yaml}에 정의된 경로/요청/응답과 일치하게 동작하는지 검증한다.
 *
 * <p>실제 Tool 로직(KnowledgeSearchTool 등)은 {@link AgentToolService} 단위에서 이미
 * 재사용되고 있으므로, 여기서는 HTTP 경계(경로, JSON 직렬화)만 검증한다.
 */
@WebMvcTest(AgentToolsController.class)
class AgentToolsControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockBean private AgentToolService agentToolService;

    @Test
    void loadProjectContext_요청을_받으면_AgentToolService에_위임한다() throws Exception {
        when(agentToolService.loadProjectContext(any())).thenReturn(
                LoadProjectContextResponse.builder()
                        .projectId("proj-1")
                        .itemName("화장품")
                        .documents(Map.of())
                        .build());

        mockMvc.perform(post("/api/agent-tools/load-project-context")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(new LoadProjectContextRequest("proj-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectId").value("proj-1"))
                .andExpect(jsonPath("$.itemName").value("화장품"));
    }

    @Test
    void ocrDocument_요청을_받으면_s3Key_기반으로_위임한다() throws Exception {
        when(agentToolService.ocrDocument(any())).thenReturn(
                OcrDocumentResponse.builder()
                        .documentType("Commercial Invoice")
                        .usedOcr(true)
                        .documentKind("IMAGE_PDF")
                        .extractedTextPreview("추출된 텍스트")
                        .extractedTextLength(100)
                        .build());

        OcrDocumentRequest request = new OcrDocumentRequest(
                "proj-1", "Commercial Invoice", "original/proj-1_invoice.pdf", "invoice.pdf", "application/pdf");

        mockMvc.perform(post("/api/agent-tools/ocr-document")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedOcr").value(true))
                .andExpect(jsonPath("$.documentKind").value("IMAGE_PDF"));
    }

    @Test
    void generateMissingDocument_요청을_받으면_생성결과를_반환한다() throws Exception {
        when(agentToolService.generateMissingDocument(any())).thenReturn(
                GenerateMissingDocumentResponse.builder()
                        .documentType("간이수출신고서")
                        .generatedViaPython(true)
                        .generatedS3Key("generated/docx/proj-1_export.docx")
                        .pdfAvailable(false)
                        .requiredFieldIssues(List.of())
                        .build());

        mockMvc.perform(post("/api/agent-tools/generate-missing-document")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(
                                new GenerateMissingDocumentRequest("proj-1", "간이수출신고서"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generatedViaPython").value(true))
                .andExpect(jsonPath("$.generatedS3Key").value("generated/docx/proj-1_export.docx"));
    }

    @Test
    void validateProject_요청을_받으면_이슈목록을_반환한다() throws Exception {
        when(agentToolService.validateProject(any())).thenReturn(
                ValidateProjectResponse.builder().issues(List.of()).highSeverityCount(0).build());

        mockMvc.perform(post("/api/agent-tools/validate-project")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(new ValidateProjectRequest("proj-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.highSeverityCount").value(0));
    }
}
