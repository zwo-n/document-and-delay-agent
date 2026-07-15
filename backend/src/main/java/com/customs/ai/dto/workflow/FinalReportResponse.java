package com.customs.ai.dto.workflow;

import com.customs.ai.dto.agent.GeneratedDocumentDto;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** Step4 최종 보고서. ReportService가 만든 Markdown 본문 + 워크플로우 단계별 요약을 함께 담는다. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FinalReportResponse {
    private String sessionId;
    private String finalDecision;
    private String reportContent;
    private List<GeneratedDocumentDto> finalDocuments;
    private PredictionResultResponse prediction;
    private List<String> revisionHistory;
}
