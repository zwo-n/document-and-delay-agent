package com.customs.ai.dto.workflow;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** Step3 Prediction Agent 결과. RiskPredictionService.predict()의 결과를 그대로 옮겨 담는다. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PredictionResultResponse {
    private String sessionId;
    private Integer riskScore;
    private String riskLevel;
    private List<String> reasons;
    private List<String> expectedIssues;
    private String expectedDuration;
    private Integer totalIssues;
    private Integer highSeverityCount;
    private Integer mediumSeverityCount;
}
