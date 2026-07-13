package com.customs.ai.service;

import com.customs.ai.model.Project;
import com.customs.ai.model.ProjectDocument;
import com.customs.ai.provider.AIProvider;
import com.customs.ai.repository.DocumentRepository;
import com.customs.ai.repository.ProjectRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 검토 보고서 생성 서비스 (Report Agent).
 * 결과 PDF(현재는 마크다운을 .md로 대체 저장)는 S3 report/ 에 올리고,
 * summary/final_decision/report_path는 Projects 테이블에 업데이트한다.
 */
@Service
public class ReportService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final AIProvider aiProvider;
    private final RiskPredictionService riskService;
    private final DocumentRepository documentRepository;
    private final ProjectRepository projectRepository;
    private final S3StorageService s3StorageService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ReportService(AIProvider aiProvider,
                          RiskPredictionService riskService,
                          DocumentRepository documentRepository,
                          ProjectRepository projectRepository,
                          S3StorageService s3StorageService) {
        this.aiProvider = aiProvider;
        this.riskService = riskService;
        this.documentRepository = documentRepository;
        this.projectRepository = projectRepository;
        this.s3StorageService = s3StorageService;
    }

    public Project generateReport(Project project) {
        List<ProjectDocument> documents = documentRepository.findByProjectId(project.getProjectId());
        List<Map<String, Object>> issues = collectIssues(documents);

        // 위험도 예측 (Predictions 테이블에도 저장됨)
        Map<String, Object> risk = riskService.predict(project);

        // AI 요약 생성
        Map<String, Object> caseData = new LinkedHashMap<>();
        caseData.put("title", project.getTitle());
        caseData.put("export_country", project.getExportCountry());
        caseData.put("import_country", project.getCountry());
        String summary = aiProvider.generateReportSummary(caseData, issues);

        // 최종 판정
        long unresolvedHigh = issues.stream()
                .filter(i -> "HIGH".equalsIgnoreCase(String.valueOf(i.get("severity")))
                        && !Boolean.TRUE.equals(i.get("resolved")))
                .count();
        String riskLevel = (String) risk.get("risk_level");

        String finalDecision;
        if (unresolvedHigh > 0) {
            finalDecision = "수정 필요";
        } else if ("high".equals(riskLevel)) {
            finalDecision = "수정 필요";
        } else if ("medium".equals(riskLevel)) {
            finalDecision = "주의 후 제출 가능";
        } else {
            finalDecision = "제출 가능";
        }

        String reportContent = buildReportMarkdown(project, documents, issues, risk, finalDecision);
        String fileName = "report_" + project.getProjectId() + ".md";
        String reportKey = s3StorageService.uploadReport(fileName, reportContent.getBytes(StandardCharsets.UTF_8), "text/markdown");

        project.setSummary(summary);
        project.setFinalDecision(finalDecision);
        project.setReportPath(reportKey);
        project.setUpdatedAt(LocalDateTime.now().format(TS));
        return projectRepository.save(project);
    }

    /** report_path에 저장된 보고서 본문을 읽어온다. */
    public String getReportContent(Project project) {
        if (project.getReportPath() == null) return null;
        return new String(s3StorageService.download(project.getReportPath()), StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> collectIssues(List<ProjectDocument> documents) {
        List<Map<String, Object>> all = new ArrayList<>();
        for (ProjectDocument doc : documents) {
            if (doc.getValidationResult() == null) continue;
            try {
                List<Map<String, Object>> issues = objectMapper.readValue(doc.getValidationResult(), List.class);
                all.addAll(issues);
            } catch (Exception ignored) {}
        }
        return all;
    }

    private String buildReportMarkdown(Project p, List<ProjectDocument> documents,
                                        List<Map<String, Object>> issues,
                                        Map<String, Object> risk, String finalDecision) {
        long highCount = issues.stream().filter(i -> "HIGH".equalsIgnoreCase(String.valueOf(i.get("severity")))).count();
        long mediumCount = issues.stream().filter(i -> "MEDIUM".equalsIgnoreCase(String.valueOf(i.get("severity")))).count();
        long lowCount = issues.stream().filter(i -> "LOW".equalsIgnoreCase(String.valueOf(i.get("severity")))).count();

        List<ProjectDocument> requiredDocs = documents.stream()
                .filter(d -> !ProjectDocument.GENERAL_DOCUMENT_TYPE.equals(d.getDocumentType()))
                .collect(Collectors.toList());

        StringBuilder md = new StringBuilder();
        md.append("# 서류 검토 보고서\n\n");
        md.append("## 수출 건 기본 정보\n");
        md.append("- **제목**: ").append(p.getTitle()).append("\n");
        md.append("- **수출국**: ").append(p.getExportCountry()).append("\n");
        md.append("- **수입국**: ").append(p.getCountry()).append("\n");
        md.append("- **품목**: ").append(p.getItem()).append("\n");
        md.append("- **HS Code**: ").append(p.getHsCode() != null ? p.getHsCode() : "N/A").append("\n");
        md.append("- **수량**: ").append(p.getQuantity()).append(" ").append(p.getUnit() != null ? p.getUnit() : "").append("\n");
        md.append("- **금액**: ").append(p.getCurrency() != null ? p.getCurrency() : "USD").append(" ");
        md.append(String.format("%,.2f", p.getTotalPrice() != null ? p.getTotalPrice() : 0.0)).append("\n\n");

        md.append("## 서류 목록 (").append(requiredDocs.size()).append("건)\n");
        md.append("| 서류 유형 | 필수 여부 | 상태 | 사유 |\n");
        md.append("|-----------|----------|------|------|\n");
        for (ProjectDocument doc : requiredDocs) {
            md.append("| ").append(doc.getDocumentType())
              .append(" | ").append(Boolean.TRUE.equals(doc.getRequired()) ? "필수" : "선택")
              .append(" | ").append(doc.getStatus() != null ? doc.getStatus() : "대기")
              .append(" | ").append(doc.getReason() != null ? doc.getReason() : "-").append(" |\n");
        }

        md.append("\n## 검토 결과 요약\n");
        md.append("- **총 이슈**: ").append(issues.size()).append("건\n");
        md.append("- **높음**: ").append(highCount).append("건\n");
        md.append("- **중간**: ").append(mediumCount).append("건\n");
        md.append("- **낮음**: ").append(lowCount).append("건\n\n");

        md.append("## 발견된 문제 목록\n");
        md.append("| 심각도 | 유형 | 내용 | 수정 제안 | 자동수정 |\n");
        md.append("|--------|------|------|----------|--------|\n");
        for (Map<String, Object> issue : issues) {
            String severity = String.valueOf(issue.get("severity"));
            String badge = switch (severity.toUpperCase()) {
                case "HIGH" -> "🔴 높음";
                case "MEDIUM" -> "🟡 중간";
                case "LOW" -> "🟢 낮음";
                default -> severity;
            };
            md.append("| ").append(badge)
              .append(" | ").append(issue.get("issue_type"))
              .append(" | ").append(issue.get("message"))
              .append(" | ").append(issue.getOrDefault("suggestion", "-"))
              .append(" | ").append(Boolean.TRUE.equals(issue.get("auto_fixable")) ? "가능" : "불가")
              .append(" |\n");
        }

        md.append("\n## 지연 위험도\n");
        md.append("- **위험 점수**: ").append(risk.get("risk_score")).append("점\n");
        md.append("- **위험 등급**: ").append(risk.get("risk_level")).append("\n");
        md.append("- **예상 소요 시간**: ").append(risk.get("expected_duration")).append("\n\n");

        md.append("## 최종 판정\n");
        md.append("**").append(finalDecision).append("**\n\n");
        md.append("---\n");
        md.append("*검토 완료 시간: ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append(" UTC*\n\n");
        md.append("⚠️ 본 서비스는 실제 법률/통관 판단을 대체하지 않는 검토 보조 도구입니다.\n");

        return md.toString();
    }
}
