package com.customs.ai.service;

import com.customs.ai.provider.NotificationProvider;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

@Service
public class NotificationService {

    private final NotificationProvider provider;

    public NotificationService(NotificationProvider provider) {
        this.provider = provider;
    }

    public void notifyReviewCompleted(String projectId, String caseTitle, String riskLevel) {
        String subject = "[검토 완료] " + caseTitle;
        String message = String.format(
                "수출 건 '%s' (ID: %s)의 서류 검토가 완료되었습니다.\n지연 위험도: %s\n상세 내용은 시스템에서 확인해주세요.",
                caseTitle, projectId, riskLevel);
        // Map.of()는 값에 null이 오면 NPE를 던지므로, riskLevel이 없을 수 있는
        // 이 호출부에서는 null을 허용하는 HashMap을 사용한다.
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("project_id", projectId);
        metadata.put("risk_level", riskLevel);
        provider.sendNotification("user@example.com", subject, message, metadata);
    }

    public void notifyStatusChange(String projectId, String caseTitle, String newStatus) {
        String subject = "[상태 변경] " + caseTitle;
        String message = String.format(
                "수출 건 '%s' (ID: %s)의 상태가 '%s'로 변경되었습니다.", caseTitle, projectId, newStatus);
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("project_id", projectId);
        metadata.put("status", newStatus);
        provider.sendNotification("user@example.com", subject, message, metadata);
    }
}
