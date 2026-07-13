package com.customs.ai.service;

import com.customs.ai.model.Prediction;
import com.customs.ai.model.Project;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.repository.DocumentRepository;
import com.customs.ai.repository.PredictionRepository;
import com.customs.ai.repository.ProjectRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 지연 위험도 예측 서비스 (규칙 기반, Delay Prediction Process).
 * AWS 매핑: 향후 Amazon SageMaker 모델로 고도화 가능.
 * 결과는 DynamoDB Predictions 테이블(project_id PK)에 저장한다.
 * 과거 유사 건 조회는 Projects 테이블의 country_item GSI를 사용한다
 * (기존 JPA의 CustomsHistory 조인을 대체).
 */
@Service
public class RiskPredictionService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private static final Map<String, Integer> SCORE_WEIGHTS = Map.of(
            "missing_docs", 30,
            "cross_doc_mismatch", 25,
            "regulation_issue", 20,
            "origin_fta_unclear", 15,
            "past_correction", 15,
            "transport_delay", 10
    );

    private final DocumentRepository documentRepository;
    private final ProjectRepository projectRepository;
    private final PredictionRepository predictionRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public RiskPredictionService(DocumentRepository documentRepository,
                                  ProjectRepository projectRepository,
                                  PredictionRepository predictionRepository) {
        this.documentRepository = documentRepository;
        this.projectRepository = projectRepository;
        this.predictionRepository = predictionRepository;
    }

    /** 위험도를 계산해 Predictions 테이블에 저장하고 결과를 반환한다. */
    public Map<String, Object> predict(Project project) {
        int score = 0;
        List<String> reasons = new ArrayList<>();

        List<Map<String, Object>> issues = collectUnresolvedIssues(project.getProjectId());
        List<Map<String, Object>> highIssues = issues.stream()
                .filter(i -> "HIGH".equalsIgnoreCase(String.valueOf(i.get("severity")))).collect(Collectors.toList());
        List<Map<String, Object>> mediumIssues = issues.stream()
                .filter(i -> "MEDIUM".equalsIgnoreCase(String.valueOf(i.get("severity")))).collect(Collectors.toList());

        for (Map<String, Object> issue : highIssues) {
            String issueType = String.valueOf(issue.get("issue_type"));
            String message = String.valueOf(issue.get("message"));
            if (issueType.contains("missing")) {
                score += SCORE_WEIGHTS.get("missing_docs");
                reasons.add("필수 항목 누락: " + message);
            } else if (issueType.contains("mismatch")) {
                score += SCORE_WEIGHTS.get("cross_doc_mismatch");
                reasons.add("서류 간 불일치: " + message);
            }
        }

        for (Map<String, Object> issue : mediumIssues) {
            String issueType = String.valueOf(issue.get("issue_type"));
            String message = String.valueOf(issue.get("message"));
            if (issueType.contains("cosmetics") || issueType.contains("regulation")) {
                score += SCORE_WEIGHTS.get("regulation_issue");
                reasons.add("규제 확인 필요: " + message);
            } else if (issueType.contains("origin") || issueType.contains("fta")) {
                score += SCORE_WEIGHTS.get("origin_fta_unclear");
                reasons.add("원산지/FTA 확인 필요: " + message);
            }
        }

        // 과거 이력 기반 점수 (Projects.country_item GSI 활용)
        String hsPrefix = (project.getHsCode() != null && project.getHsCode().length() >= 4)
                ? project.getHsCode().substring(0, 4) : "";
        List<Project> pastCases = projectRepository.findPastCorrectionsByCountryAndHsPrefix(
                project.getCountry(), hsPrefix.isEmpty() ? null : hsPrefix);

        if (!pastCases.isEmpty()) {
            score += SCORE_WEIGHTS.get("past_correction");
            reasons.add(String.format("과거 유사 건(%d건)에서 보완 요청 이력 있음", pastCases.size()));
        }

        String riskLevel;
        if (score >= 50) riskLevel = "high";
        else if (score >= 25) riskLevel = "medium";
        else riskLevel = "low";

        Map<String, String> durationRanges = Map.of(
                "low", "3~5 영업일",
                "medium", "5~10 영업일",
                "high", "10~20 영업일 (보완 요청 가능성 높음)"
        );
        Map<String, Integer> expectedDaysMap = Map.of(
                "low", 4,
                "medium", 7,
                "high", 15
        );

        int finalScore = Math.min(score, 100);
        double riskRatio = finalScore / 100.0;
        String reasonSummary = reasons.isEmpty() ? "특이사항 없음" : String.join(" / ", reasons);

        Prediction prediction = Prediction.builder()
                .projectId(project.getProjectId())
                .risk(riskRatio)
                .expectedDays(expectedDaysMap.get(riskLevel))
                .reason(reasonSummary)
                .modelVersion("rule-based-v1")
                .createdAt(LocalDateTime.now().format(TS))
                .build();
        predictionRepository.save(prediction);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("risk_score", finalScore);
        result.put("risk_level", riskLevel);
        result.put("reasons", reasons);
        result.put("expected_issues", highIssues.stream().map(i -> String.valueOf(i.get("message"))).limit(3).collect(Collectors.toList()));
        result.put("expected_duration", durationRanges.get(riskLevel));
        result.put("total_issues", issues.size());
        result.put("high_severity_count", highIssues.size());
        result.put("medium_severity_count", mediumIssues.size());
        return result;
    }

    public Optional<Prediction> getPrediction(String projectId) {
        return predictionRepository.findByProjectId(projectId);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> collectUnresolvedIssues(String projectId) {
        List<Map<String, Object>> all = new ArrayList<>();
        for (ProjectDocument doc : documentRepository.findByProjectId(projectId)) {
            if (doc.getValidationResult() == null) continue;
            try {
                List<Map<String, Object>> issues = objectMapper.readValue(doc.getValidationResult(), List.class);
                for (Map<String, Object> issue : issues) {
                    if (!Boolean.TRUE.equals(issue.get("resolved"))) {
                        all.add(issue);
                    }
                }
            } catch (Exception ignored) {}
        }
        return all;
    }
}
