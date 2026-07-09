package com.customs.ai.service;

import com.customs.ai.entity.CustomsHistory;
import com.customs.ai.entity.ExportCase;
import com.customs.ai.entity.ValidationIssue;
import com.customs.ai.repository.CustomsHistoryRepository;
import com.customs.ai.repository.ValidationIssueRepository;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 지연 위험도 예측 서비스 (규칙 기반)
 * AWS 매핑: 향후 Amazon SageMaker 모델로 고도화 가능
 */
@Service
public class RiskPredictionService {

    private static final Map<String, Integer> SCORE_WEIGHTS = Map.of(
            "missing_docs", 30,
            "cross_doc_mismatch", 25,
            "regulation_issue", 20,
            "origin_fta_unclear", 15,
            "past_correction", 15,
            "transport_delay", 10
    );

    private final ValidationIssueRepository issueRepository;
    private final CustomsHistoryRepository historyRepository;

    public RiskPredictionService(ValidationIssueRepository issueRepository,
                                  CustomsHistoryRepository historyRepository) {
        this.issueRepository = issueRepository;
        this.historyRepository = historyRepository;
    }

    public Map<String, Object> predict(ExportCase exportCase) {
        int score = 0;
        List<String> reasons = new ArrayList<>();

        // 1. ValidationIssue 기반 점수 계산
        List<ValidationIssue> issues = issueRepository.findByExportCaseIdAndResolved(exportCase.getId(), false);

        List<ValidationIssue> highIssues = issues.stream()
                .filter(i -> "high".equals(i.getSeverity())).collect(Collectors.toList());
        List<ValidationIssue> mediumIssues = issues.stream()
                .filter(i -> "medium".equals(i.getSeverity())).collect(Collectors.toList());

        for (ValidationIssue issue : highIssues) {
            if (issue.getIssueType().contains("missing")) {
                score += SCORE_WEIGHTS.get("missing_docs");
                reasons.add("필수 항목 누락: " + issue.getMessage());
            } else if (issue.getIssueType().contains("mismatch")) {
                score += SCORE_WEIGHTS.get("cross_doc_mismatch");
                reasons.add("서류 간 불일치: " + issue.getMessage());
            }
        }

        for (ValidationIssue issue : mediumIssues) {
            if (issue.getIssueType().contains("cosmetics") || issue.getIssueType().contains("regulation")) {
                score += SCORE_WEIGHTS.get("regulation_issue");
                reasons.add("규제 확인 필요: " + issue.getMessage());
            } else if (issue.getIssueType().contains("origin") || issue.getIssueType().contains("fta")) {
                score += SCORE_WEIGHTS.get("origin_fta_unclear");
                reasons.add("원산지/FTA 확인 필요: " + issue.getMessage());
            }
        }

        // 2. 과거 이력 기반 점수
        String hsPrefix = (exportCase.getHsCode() != null && exportCase.getHsCode().length() >= 4)
                ? exportCase.getHsCode().substring(0, 4) : "";
        List<CustomsHistory> pastCases = historyRepository.findSimilarWithCorrections(
                exportCase.getImportCountry(), hsPrefix.isEmpty() ? null : hsPrefix);

        if (!pastCases.isEmpty()) {
            score += SCORE_WEIGHTS.get("past_correction");
            reasons.add(String.format("과거 유사 건(%d건)에서 보완 요청 이력 있음", pastCases.size()));
        }

        // 3. 위험도 분류
        String riskLevel;
        if (score >= 50) {
            riskLevel = "high";
        } else if (score >= 25) {
            riskLevel = "medium";
        } else {
            riskLevel = "low";
        }

        // 4. 예상 소요 시간
        Map<String, String> durationRanges = Map.of(
                "low", "3~5 영업일",
                "medium", "5~10 영업일",
                "high", "10~20 영업일 (보완 요청 가능성 높음)"
        );

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("risk_score", Math.min(score, 100));
        result.put("risk_level", riskLevel);
        result.put("reasons", reasons);
        result.put("expected_issues", highIssues.stream().map(ValidationIssue::getMessage).limit(3).collect(Collectors.toList()));
        result.put("expected_duration", durationRanges.get(riskLevel));
        result.put("total_issues", issues.size());
        result.put("high_severity_count", highIssues.size());
        result.put("medium_severity_count", mediumIssues.size());
        return result;
    }
}
