package com.customs.ai.service;

import com.customs.ai.provider.NotificationProvider;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class NotificationService {

    private final NotificationProvider provider;

    public NotificationService(NotificationProvider provider) {
        this.provider = provider;
    }

    public void notifyReviewCompleted(Long caseId, String caseTitle, String riskLevel) {
        String subject = "[검토 완료] " + caseTitle;
        String message = String.format(
                "수출 건 '%s' (ID: %d)의 서류 검토가 완료되었습니다.\n지연 위험도: %s\n상세 내용은 시스템에서 확인해주세요.",
                caseTitle, caseId, riskLevel);
        provider.sendNotification("user@example.com", subject, message,
                Map.of("case_id", caseId, "risk_level", riskLevel));
    }

    public void notifyStatusChange(Long caseId, String caseTitle, String newStatus) {
        String subject = "[상태 변경] " + caseTitle;
        String message = String.format(
                "수출 건 '%s' (ID: %d)의 상태가 '%s'로 변경되었습니다.", caseTitle, caseId, newStatus);
        provider.sendNotification("user@example.com", subject, message,
                Map.of("case_id", caseId, "status", newStatus));
    }
}
