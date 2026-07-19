package com.customs.ai.tool;

import com.customs.ai.aws.BedrockKnowledgeBaseClient;
import com.customs.ai.provider.HskRelatedLawsProvider;
import com.customs.ai.provider.RegulationSearchProvider;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.*;

class KnowledgeSearchToolTest {

    private final BedrockKnowledgeBaseClient kbClient = mock(BedrockKnowledgeBaseClient.class);
    private final RegulationSearchProvider regulationSearchProvider = mock(RegulationSearchProvider.class);
    private final HskRelatedLawsProvider hskRelatedLawsProvider = mock(HskRelatedLawsProvider.class);
    private final KnowledgeSearchTool tool = new KnowledgeSearchTool(kbClient, regulationSearchProvider, hskRelatedLawsProvider);

    @Test
    void searchForGeneration은_규칙기반_필요서류와_KB검색결과를_합친다() {
        when(regulationSearchProvider.getRequiredDocuments("한국", "일본", "립스틱", "330410"))
                .thenReturn(List.of(Map.of(
                        "document_type", "Commercial Invoice",
                        "required", true,
                        "reason", "상업송장 필요")));
        when(kbClient.retrieve(contains("Commercial Invoice"), anyInt()))
                .thenReturn(List.of("KB: 상업송장 작성 규칙"));

        List<String> results = tool.searchForGeneration("한국", "일본", "립스틱", "330410", "Commercial Invoice");

        assertThat(results).contains(
                "[필요서류] Commercial Invoice (필수여부: true) - 상업송장 필요",
                "KB: 상업송장 작성 규칙");
    }

    @Test
    void searchForValidation은_필요서류_법령_KB검색결과를_합친다() {
        when(regulationSearchProvider.getRequiredDocuments("한국", "일본", "립스틱", "330410"))
                .thenReturn(List.of(Map.of("document_type", "성분표", "required", true, "reason", "화장품 규정")));
        when(hskRelatedLawsProvider.getRequiredDocuments("330410", false))
                .thenReturn(List.of(new HskRelatedLawsProvider.RequiredDocumentResult(
                        "화장품법", "설명", List.of("성분표"), "식약처")));
        when(kbClient.retrieve(contains("제출 조건"), anyInt()))
                .thenReturn(List.of("KB: 일본 화장품 라벨 조건"));

        List<String> results = tool.searchForValidation("한국", "일본", "립스틱", "330410", "Commercial Invoice");

        assertThat(results).anySatisfy(text -> assertThat(text).contains("[필요서류] 성분표"));
        assertThat(results).anySatisfy(text -> assertThat(text).contains("[세관장확인 법령] 화장품법"));
        assertThat(results).contains("KB: 일본 화장품 라벨 조건");
    }

    @Test
    void search는_자유질의를_KB에_그대로_위임한다() {
        when(kbClient.retrieve("일본 화장품 규정", 5)).thenReturn(List.of("KB chunk"));

        assertThat(tool.search("일본 화장품 규정")).containsExactly("KB chunk");
    }
}
