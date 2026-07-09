package com.customs.ai.provider.impl;

import com.customs.ai.provider.NotificationProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Mock Notification Provider - 콘솔 로그 기반
 * 실제 배포 시 Amazon SNS Provider로 교체.
 */
@Component
public class MockNotificationProvider implements NotificationProvider {

    private static final Logger log = LoggerFactory.getLogger(MockNotificationProvider.class);

    @Override
    public boolean sendNotification(String recipient, String subject, String message, Map<String, Object> metadata) {
        log.info("[NOTIFICATION] To: {}", recipient);
        log.info("[NOTIFICATION] Subject: {}", subject);
        log.info("[NOTIFICATION] Message: {}", message);
        if (metadata != null) {
            log.info("[NOTIFICATION] Metadata: {}", metadata);
        }
        System.out.println("\n" + "=".repeat(60));
        System.out.println("📧 알림 전송 (Mock)");
        System.out.println("   수신: " + recipient);
        System.out.println("   제목: " + subject);
        System.out.println("   내용: " + message);
        System.out.println("=".repeat(60) + "\n");
        return true;
    }
}
