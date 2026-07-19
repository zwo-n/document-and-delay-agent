package com.customs.ai.tool;

import com.customs.ai.aws.BedrockConverseClient;
import com.customs.ai.dto.agent.CrossValidationDto;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ConsistencyValidationToolTest {

    private final BedrockConverseClient bedrockClient = mock(BedrockConverseClient.class);
    private final ConsistencyValidationTool tool = new ConsistencyValidationTool(bedrockClient);

    @Test
    void compare는_Bedrock응답을_문서간비교표로_파싱한다() {
        when(bedrockClient.converse(contains("비교 대상 문서")))
                .thenReturn("""
                        {
                          "rows": [
                            {
                              "field": "수량",
                              "valuesByDocument": {"Invoice": "10", "Packing List": "9"},
                              "matched": false,
                              "note": "수량 불일치"
                            }
                          ]
                        }
                        """);

        CrossValidationDto result = tool.compare(Map.of(
                "Invoice", "quantity 10",
                "Packing List", "quantity 9"));

        assertThat(result.isHasMismatch()).isTrue();
        assertThat(result.getRows()).hasSize(1);
        assertThat(result.getRows().get(0).getField()).isEqualTo("수량");
    }

    @Test
    void compareWithAnswerKey는_LLM없이_JSON필드를_정답지와_비교한다() {
        CrossValidationDto result = tool.compareWithAnswerKey(
                Map.of("HS Code", "330410", "수량", "10"),
                Map.of("Commercial Invoice", Map.of(
                        "invoice", Map.of("hs_code", "330410", "quantity", 10))));

        assertThat(result.isHasMismatch()).isFalse();
        assertThat(result.getRows()).extracting(CrossValidationDto.FieldComparisonRow::getField)
                .contains("HS Code", "수량");
    }

    @Test
    void compareWithAnswerKey는_문서값이_다르면_mismatch를_표시한다() {
        CrossValidationDto result = tool.compareWithAnswerKey(
                Map.of("수량", "10"),
                Map.of("Packing List", Map.of("quantity", "9")));

        assertThat(result.isHasMismatch()).isTrue();
        assertThat(result.getRows().get(0).isMatched()).isFalse();
    }
}
