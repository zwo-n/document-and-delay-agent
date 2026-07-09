package com.customs.ai.service;

import com.customs.ai.entity.*;
import com.customs.ai.provider.AIProvider;
import com.customs.ai.repository.*;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ReportService {

    private final AIProvider aiProvider;
    private final RiskPredictionService riskService;
    private final ValidationIssueRepository issueRepository;
    private final RequiredDocumentRepository requiredDocRepository;
    private final GeneratedDocumentRepository generatedDocRepository;
    private final ReviewReportRepository reportRepository;

    public ReportService(AIProvider aiProvider,
                         RiskPredictionService riskService,
                         ValidationIssueRepository issueRepository,
                         RequiredDocumentRepository requiredDocRepository,
                         GeneratedDocumentRepository generatedDocRepository,
                         ReviewReportRepository reportRepository) {
        this.aiProvider = aiProvider;
        this.riskService = riskService;
        this.issueRepository = issueRepository;
        this.requiredDocRepository = requiredDocRepository;
        this.generatedDocRepository = generatedDocRepository;
        this.reportRepository = reportRepository;
    }

    public ReviewReport generateReport(ExportCase exportCase) {
        List<ValidationIssue> issues = issueRepository.findByExportCaseId(exportCase.getId());
        List<RequiredDocument> requiredDocs = requiredDocRepository.findByExportCaseId(exportCase.getId());
        List<GeneratedDocument> generatedDocs = generatedDocRepository.findByExportCaseId(exportCase.getId());

        // 위험도 예측
        Map<String, Object> risk = riskService.predict(exportCase);

        // AI로 요약 생성
        List<Map<String, Object>> issuesData = issues.stream().map(i -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("severity", i.getSeverity());
            m.put("issue_type", i.getIssueType());
            m.put("message", i.getMessage());
            return m;
        }).collect(Collectors.toList());

        Map<String, Object> caseData = new LinkedHashMap<>();
        caseData.put("title", exportCase.getTitle());
        caseData.put("export_country", exportCase.getExportCountry());
        caseData.put("import_country", exportCase.getImportCountry());

        String summary = aiProvider.generateReportSummary(caseData, issuesData);

        // 최종 판정
        long unresolvedHigh = issues.stream()
                .filter(i -> "high".equals(i.getSeverity()) && !Boolean.TRUE.equals(i.getResolved()))
                .count();
        String riskLevel = (String) risk.get("risk_level");

        String finalDecision;
        if (unresolvedHigh > 0) {
            finalDecision = "needs_correction";
        } else if ("high".equals(riskLevel)) {
            finalDecision = "needs_correction";
        } else if ("medium".equals(riskLevel)) {
            finalDecision = "submittable_with_caution";
        } else {
            finalDecision = "submittable";
        }

        // 보고서 본문 (Markdown)
        String reportContent = buildReportMarkdown(exportCase, requiredDocs, generatedDocs, issues, risk, finalDecision);

        // 기존 보고서 덮어쓰기
        Optional<ReviewReport> existing = reportRepository.findByExportCaseId(exportCase.getId());
        if (existing.isPresent()) {
            ReviewReport report = existing.get();
            report.setSummary(summary);
            report.setRiskScore(((Number) risk.get("risk_score")).doubleValue());
            report.setRiskLevel(riskLevel);
            report.setFinalDecision(finalDecision);
            report.setReportContent(reportContent);
            return reportRepository.save(report);
        }

        ReviewReport report = ReviewReport.builder()
                .exportCaseId(exportCase.getId())
                .summary(summary)
                .riskScore(((Number) risk.get("risk_score")).doubleValue())
                .riskLevel(riskLevel)
                .finalDecision(finalDecision)
                .reportContent(reportContent)
                .build();
        return reportRepository.save(report);
    }

    public Optional<ReviewReport> getReport(Long caseId) {
        return reportRepository.findByExportCaseId(caseId);
    }

    private String buildReportMarkdown(ExportCase c, List<RequiredDocument> requiredDocs,
                                        List<GeneratedDocument> generatedDocs,
                                        List<ValidationIssue> issues,
                                        Map<String, Object> risk, String finalDecision) {
        Map<String, String> decisionLabels = Map.of(
                "submittable", "✅ 제출 가능",
                "submittable_with_caution", "⚠️ 주의사항 확인 후 제출 가능",
                "needs_correction", "❌ 수정 필요",
                "not_ready", "❌ 제출 불가"
        );

        long highCount = issues.stream().filter(i -> "high".equals(i.getSeverity())).count();
        long mediumCount = issues.stream().filter(i -> "medium".equals(i.getSeverity())).count();
        long lowCount = issues.stream().filter(i -> "low".equals(i.getSeverity())).count();

        StringBuilder md = new StringBuilder();
        md.append("# 서류 검토 보고서\n\n");
        md.append("## 수출 건 기본 정보\n");
        md.append("- **제목**: ").append(c.getTitle()).append("\n");
        md.append("- **수출국**: ").append(c.getExportCountry()).append("\n");
        md.append("- **수입국**: ").append(c.getImportCountry()).append("\n");
        md.append("- **품목**: ").append(c.getItemName()).append("\n");
        md.append("- **HS Code**: ").append(c.getHsCode() != null ? c.getHsCode() : "N/A").append("\n");
        md.append("- **수량**: ").append(c.getQuantity()).append(" ").append(c.getUnit() != null ? c.getUnit() : "").append("\n");
        md.append("- **금액**: ").append(c.getCurrency() != null ? c.getCurrency() : "USD").append(" ");
        md.append(String.format("%,.2f", c.getTotalPrice() != null ? c.getTotalPrice() : 0.0)).append("\n\n");

        md.append("## 필요 서류 추천 (").append(requiredDocs.size()).append("건)\n");
        md.append("| 서류 유형 | 필수 여부 | 사유 |\n");
        md.append("|-----------|----------|------|\n");
        for (RequiredDocument doc : requiredDocs) {
            md.append("| ").append(doc.getDocumentType())
              .append(" | ").append(Boolean.TRUE.equals(doc.getRequired()) ? "필수" : "선택")
              .append(" | ").append(doc.getReason()).append(" |\n");
        }

        md.append("\n## 생성된 서류 (").append(generatedDocs.size()).append("건)\n");
        for (GeneratedDocument doc : generatedDocs) {
            md.append("- ").append(doc.getDocumentType()).append(" (v").append(doc.getVersion()).append(")\n");
        }

        md.append("\n## 검토 결과 요약\n");
        md.append("- **총 이슈**: ").append(issues.size()).append("건\n");
        md.append("- **높음**: ").append(highCount).append("건\n");
        md.append("- **중간**: ").append(mediumCount).append("건\n");
        md.append("- **낮음**: ").append(lowCount).append("건\n\n");

        md.append("## 발견된 문제 목록\n");
        md.append("| 심각도 | 유형 | 내용 | 수정 제안 | 자동수정 |\n");
        md.append("|--------|------|------|----------|--------|\n");
        for (ValidationIssue issue : issues) {
            String badge = switch (issue.getSeverity()) {
                case "high" -> "🔴 높음";
                case "medium" -> "🟡 중간";
                case "low" -> "🟢 낮음";
                default -> issue.getSeverity();
            };
            md.append("| ").append(badge)
              .append(" | ").append(issue.getIssueType())
              .append(" | ").append(issue.getMessage())
              .append(" | ").append(issue.getSuggestion() != null ? issue.getSuggestion() : "-")
              .append(" | ").append(Boolean.TRUE.equals(issue.getAutoFixable()) ? "가능" : "불가")
              .append(" |\n");
        }

        md.append("\n## 지연 위험도\n");
        md.append("- **위험 점수**: ").append(risk.get("risk_score")).append("점\n");
        md.append("- **위험 등급**: ").append(risk.get("risk_level")).append("\n");
        md.append("- **예상 소요 시간**: ").append(risk.get("expected_duration")).append("\n\n");

        md.append("## 최종 판정\n");
        md.append("**").append(decisionLabels.getOrDefault(finalDecision, finalDecision)).append("**\n\n");
        md.append("---\n");
        md.append("*검토 완료 시간: ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append(" UTC*\n\n");
        md.append("⚠️ 본 서비스는 실제 법률/통관 판단을 대체하지 않는 검토 보조 도구입니다.\n");

        return md.toString();
    }
}
