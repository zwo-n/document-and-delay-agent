package com.customs.ai.tool;

import com.customs.ai.aws.BedrockConverseClient;
import com.customs.ai.dto.agent.ValidationIssueDto;
import com.customs.ai.model.Project;
import com.customs.ai.service.DocumentService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;

class ValidationToolTest {

    private final BedrockConverseClient bedrockClient = mock(BedrockConverseClient.class);
    private final DocumentService documentService = mock(DocumentService.class);
    private final ValidationTool tool = new ValidationTool(bedrockClient, documentService);

    @Test
    void validateProject는_DocumentService_legacy이슈를_DTO로_변환한다() {
        Project project = Project.builder().projectId("proj-1").build();
        when(documentService.validate(project)).thenReturn(List.of(Map.of(
                "severity", "HIGH",
                "issue_type", "missing_hs_code",
                "message", "HS Code 누락",
                "evidence", "hs_code empty",
                "suggestion", "HS Code 입력",
                "auto_fixable", false)));

        List<ValidationIssueDto> issues = tool.validateProject(project);

        assertThat(issues).hasSize(1);
        assertThat(issues.get(0).getSeverity()).isEqualTo("high");
        assertThat(issues.get(0).getIssueType()).isEqualTo("missing_hs_code");
        assertThat(issues.get(0).getMessage()).isEqualTo("HS Code 누락");
    }

    @Test
    void validate는_Bedrock응답_JSON배열을_검증이슈로_파싱한다() {
        when(bedrockClient.converse(contains("검증 대상 서류")))
                .thenReturn("""
                        [
                          {
                            "severity": "medium",
                            "issueType": "label",
                            "field": "label",
                            "message": "라벨 조건 확인",
                            "regulationReference": "일본 화장품 규정",
                            "suggestion": "일본어 라벨 확인",
                            "autoFixable": false
                          }
                        ]
                        """);

        List<ValidationIssueDto> issues = tool.validate("Commercial Invoice", "content", List.of("근거"));

        assertThat(issues).hasSize(1);
        assertThat(issues.get(0).getSeverity()).isEqualTo("medium");
        assertThat(issues.get(0).getField()).isEqualTo("label");
    }

    @Test
    void validate는_문서내용이_비어있으면_Bedrock을_호출하지_않는다() {
        assertThat(tool.validate("Commercial Invoice", "", List.of())).isEmpty();
        verifyNoInteractions(bedrockClient);
    }
}
