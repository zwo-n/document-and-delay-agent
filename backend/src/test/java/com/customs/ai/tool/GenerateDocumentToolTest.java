package com.customs.ai.tool;

import com.customs.ai.aws.BedrockConverseClient;
import com.customs.ai.dto.agent.GeneratedDocumentDto;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GenerateDocumentToolTest {

    private final BedrockConverseClient bedrockClient = mock(BedrockConverseClient.class);
    private final GenerateDocumentTool tool = new GenerateDocumentTool(bedrockClient);

    @Test
    void generate는_Bedrock응답의_json과_markdown을_파싱한다() {
        when(bedrockClient.converse(contains("Commercial Invoice")))
                .thenReturn("""
                        {
                          "json": {"invoice_no": "INV-1", "hs_code": "330410"},
                          "markdown": "# Commercial Invoice"
                        }
                        """);

        GeneratedDocumentDto result = tool.generate(
                "Commercial Invoice",
                Map.of("item_name", "립스틱"),
                List.of("작성 근거"));

        assertThat(result.getDocumentType()).isEqualTo("Commercial Invoice");
        assertThat(result.getJson()).containsEntry("invoice_no", "INV-1");
        assertThat(result.getMarkdown()).isEqualTo("# Commercial Invoice");
    }

    @Test
    void generate는_Bedrock응답파싱에_실패하면_raw_markdown으로_보존한다() {
        when(bedrockClient.converse(contains("Commercial Invoice"))).thenReturn("not-json-response");

        GeneratedDocumentDto result = tool.generate("Commercial Invoice", Map.of(), List.of());

        assertThat(result.getJson()).containsEntry("error", "파싱 실패");
        assertThat(result.getMarkdown()).isEqualTo("not-json-response");
    }
}
