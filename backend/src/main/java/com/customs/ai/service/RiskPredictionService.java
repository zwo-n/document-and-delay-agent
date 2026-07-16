package com.customs.ai.service;

import com.customs.ai.aws.BedrockKnowledgeBaseClient;
import com.customs.ai.model.Prediction;
import com.customs.ai.model.Project;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.provider.AIProvider;
import com.customs.ai.provider.HskRelatedLawsProvider;
import com.customs.ai.repository.DocumentRepository;
import com.customs.ai.repository.PredictionRepository;
import com.customs.ai.repository.ProjectRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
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

    private static final Logger log = LoggerFactory.getLogger(RiskPredictionService.class);
    private static final DateTimeFormatter TS = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private static final Map<String, Integer> SCORE_WEIGHTS = Map.of(
            "missing_docs", 30,
            "cross_doc_mismatch", 25,
            "regulation_issue", 20,
            "origin_fta_unclear", 15,
            "past_correction", 15,
            "transport_delay", 10
    );

    private final AIProvider aiProvider;
    private final HskRelatedLawsProvider hskRelatedLawsProvider;
    private final BedrockKnowledgeBaseClient knowledgeBaseClient;
    private final DocumentRepository documentRepository;
    private final ProjectRepository projectRepository;
    private final PredictionRepository predictionRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${ai.provider:mock}")
    private String aiProviderType;

    public RiskPredictionService(AIProvider aiProvider,
                                  HskRelatedLawsProvider hskRelatedLawsProvider,
                                  BedrockKnowledgeBaseClient knowledgeBaseClient,
                                  DocumentRepository documentRepository,
                                  ProjectRepository projectRepository,
                                  PredictionRepository predictionRepository) {
        this.aiProvider = aiProvider;
        this.hskRelatedLawsProvider = hskRelatedLawsProvider;
        this.knowledgeBaseClient = knowledgeBaseClient;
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

        // 과거 이력 기반 점수
        String hsPrefix = (project.getHsCode() != null && project.getHsCode().length() >= 4)
                ? project.getHsCode().substring(0, 4) : "";
        List<Project> pastCases = projectRepository.findPastCorrectionsByCountryAndHsPrefix(
                project.getCountry(), hsPrefix.isEmpty() ? null : hsPrefix);

        if (!pastCases.isEmpty()) {
            score += SCORE_WEIGHTS.get("past_correction");
            reasons.add(String.format("과거 유사 건(%d건)에서 보완 요청 이력 있음", pastCases.size()));
        }

        // 세관장확인 대상 + 필요서류 누락 가산
        boolean isCustomsConfirmationTarget = hskRelatedLawsProvider.isRequirementTarget(project.getHsCode());
        List<String> relatedLaws = hskRelatedLawsProvider.getRelatedLawNames(project.getHsCode());
        int missingDocCount = (int) highIssues.stream()
                .filter(i -> "missing_required_document".equals(String.valueOf(i.get("issue_type"))))
                .count();

        if (isCustomsConfirmationTarget && missingDocCount > 0) {
            score += missingDocCount * 15;
            reasons.add(String.format("세관장확인 대상 품목이며, 필요서류 %d건 미제출 (관련법령: %s)",
                    missingDocCount, String.join(", ", relatedLaws)));
        }

        // 규제 품목 가산
        if (isRegulatedItem(hsPrefix)) {
            score += 10;
            reasons.add("규제 품목으로 추가 심사 가능성 있음");
        }

        String riskLevel;
        int finalScore = Math.min(score, 100);
        if (finalScore >= 60) riskLevel = "high";
        else if (finalScore >= 30) riskLevel = "medium";
        else riskLevel = "low";

        // Bedrock LLM 종합 판단 시도
        if ("bedrock".equals(aiProviderType)) {
            try {
                Map<String, Object> bedrockResult = predictWithBedrock(project, issues, highIssues, mediumIssues,
                        finalScore, riskLevel, reasons, isCustomsConfirmationTarget, relatedLaws, missingDocCount);
                if (bedrockResult != null) {
                    savePrediction(project, bedrockResult);
                    return bedrockResult;
                }
            } catch (Exception e) {
                log.warn("Bedrock 지연 예측 실패, 규칙 기반 결과로 fallback: {}", e.getMessage());
            }
        }

        Map<String, String> durationRanges = Map.of(
                "low", "3~5 영업일",
                "medium", "5~10 영업일",
                "high", "10~20 영업일 (보완 요청 가능성 높음)"
        );
        Map<String, Integer> expectedDaysMap = Map.of("low", 4, "medium", 7, "high", 15);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("risk_score", finalScore);
        result.put("risk_level", riskLevel);
        result.put("reasons", reasons);
        result.put("expected_issues", highIssues.stream().map(i -> String.valueOf(i.get("message"))).limit(3).collect(Collectors.toList()));
        result.put("expected_duration", durationRanges.get(riskLevel));
        result.put("total_issues", issues.size());
        result.put("high_severity_count", highIssues.size());
        result.put("medium_severity_count", mediumIssues.size());
        result.put("customs_confirmation_target", isCustomsConfirmationTarget);
        result.put("related_laws", relatedLaws);
        result.put("missing_doc_count", missingDocCount);

        savePrediction(project, result);
        return result;
    }

    private void savePrediction(Project project, Map<String, Object> result) {
        double riskRatio = ((Number) result.getOrDefault("risk_score", 0)).doubleValue() / 100.0;
        String riskLevel = (String) result.getOrDefault("risk_level", "low");
        Map<String, Integer> expectedDaysMap = Map.of("low", 4, "medium", 7, "high", 15);
        @SuppressWarnings("unchecked")
        List<String> reasons = (List<String>) result.getOrDefault("reasons", List.of());
        String reasonSummary = reasons.isEmpty() ? "특이사항 없음" : String.join(" / ", reasons);

        Prediction prediction = Prediction.builder()
                .projectId(project.getProjectId())
                .risk(riskRatio)
                .expectedDays(expectedDaysMap.getOrDefault(riskLevel, 7))
                .reason(reasonSummary)
                .modelVersion("rule-based-v2")
                .createdAt(LocalDateTime.now().format(TS))
                .build();
        predictionRepository.save(prediction);
    }

    private Map<String, Object> predictWithBedrock(Project project, List<Map<String, Object>> issues,
            List<Map<String, Object>> highIssues, List<Map<String, Object>> mediumIssues,
            int ruleScore, String ruleLevel, List<String> ruleReasons,
            boolean isCustomsTarget, List<String> relatedLaws, int missingDocCount) {

        // ③ KB(Knowledge Base) 검색: HS코드/국가 기반으로 관련 규제·인허가 요건 조회 (RAG)
        // KB에는 법령/규정/필요서류/인증 요건 등이 저장돼 있으므로, 해당 품목·국가의
        // 규제 조건을 가져와서 FM이 "이 규제 때문에 지연 가능성이 있다"고 판단할 수 있게 한다.
        String kbQuery = String.format("%s %s 수출 규제 요건 필수 인증 서류 제출 조건",
                project.getItem() != null ? project.getItem() : "",
                project.getCountry() != null ? project.getCountry() : "");
        if (project.getHsCode() != null && !project.getHsCode().isBlank()) {
            kbQuery = "HS " + project.getHsCode() + " " + kbQuery;
        }
        List<String> kbResults = knowledgeBaseClient.retrieve(kbQuery, 3);
        String kbContext = kbResults.isEmpty()
                ? "(관련 규정 검색 결과 없음)"
                : String.join("\n---\n", kbResults);

        StringBuilder sb = new StringBuilder();
        sb.append("당신은 수출입 통관 지연 위험도를 예측하는 전문가입니다.\n");
        sb.append("아래 수출 건 정보와 검증 결과를 종합하여 지연 위험도를 판단하세요.\n\n");
        sb.append(String.format("=== 수출 건 정보 ===\n- 수출국: %s\n- 수입국: %s\n- 품목명: %s\n- HS Code: %s\n",
                project.getExportCountry(), project.getCountry(), project.getItem(), project.getHsCode()));
        sb.append(String.format("\n=== 검증 결과 ===\n- 미해결 이슈: %d건 (HIGH %d, MEDIUM %d)\n- 규칙 기반 위험 점수: %d/100\n",
                issues.size(), highIssues.size(), mediumIssues.size(), ruleScore));

        if (isCustomsTarget) {
            sb.append(String.format("\n=== 세관장확인 대상 ===\n- 관련법령: %s\n- 미제출 서류: %d건\n",
                    String.join(", ", relatedLaws), missingDocCount));
        }

        // KB 검색 결과를 참고자료로 포함 (규제 요건/인증 조건 → 지연 가능성 판단 근거)
        sb.append("\n=== 관련 규제 요건 (Knowledge Base 검색 결과) ===\n");
        sb.append(kbContext);
        sb.append("\n");

        sb.append("\n=== 출력 형식 (JSON만 반환) ===\n");
        sb.append("{\"risk_level\":\"low|medium|high\",\"risk_score\":0-100,\"reasons\":[\"사유1\",\"사유2\"],\"recommendations\":[\"권고1\"]}\n");

        String llmResponse = aiProvider.invoke(sb.toString());
        if (llmResponse == null || llmResponse.isBlank()) return null;

        try {
            String json = llmResponse;
            if (json.contains("{")) {
                json = json.substring(json.indexOf("{"));
                json = json.substring(0, json.lastIndexOf("}") + 1);
            }
            Map<String, Object> llmResult = objectMapper.readValue(json, new TypeReference<>() {});
            if (llmResult.containsKey("risk_level")) {
                llmResult.putIfAbsent("rule_based_score", ruleScore);
                llmResult.putIfAbsent("total_issues", issues.size());
                llmResult.putIfAbsent("high_severity_count", highIssues.size());
                llmResult.putIfAbsent("medium_severity_count", mediumIssues.size());
                llmResult.putIfAbsent("customs_confirmation_target", isCustomsTarget);
                llmResult.putIfAbsent("related_laws", relatedLaws);
                llmResult.putIfAbsent("missing_doc_count", missingDocCount);
                String rl = (String) llmResult.getOrDefault("risk_level", ruleLevel);
                Map<String, String> durations = Map.of("low", "3~5 영업일", "medium", "5~10 영업일", "high", "10~20 영업일 (보완 요청 가능성 높음)");
                llmResult.putIfAbsent("expected_duration", durations.getOrDefault(rl, "5~10 영업일"));
                return llmResult;
            }
        } catch (Exception e) {
            log.debug("Bedrock 응답 파싱 실패: {}", llmResponse);
        }
        return null;
    }

    private boolean isRegulatedItem(String hsPrefix) {
        if (hsPrefix == null || hsPrefix.isEmpty()) return false;
        Set<String> regulatedPrefixes = Set.of(
                "3301", "3302", "3303", "3304", "3305", "3306", "3307",
                "3003", "3004",
                "2106", "2202",
                "2801", "2802", "2803", "2804", "2805",
                "9301", "9302", "9303", "9304",
                "8541", "8542"
        );
        return regulatedPrefixes.contains(hsPrefix);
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
