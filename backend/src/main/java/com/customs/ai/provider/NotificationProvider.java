package com.customs.ai.provider;

import java.util.Map;

/**
 * 알림 서비스 추상 인터페이스.
 * AWS 매핑: Amazon SNS
 * 나중에 Amazon SNS로 교체 가능.
 */
public interface NotificationProvider {

    /** 알림 전송 */
    boolean sendNotification(String recipient, String subject, String message, Map<String, Object> metadata);
}
