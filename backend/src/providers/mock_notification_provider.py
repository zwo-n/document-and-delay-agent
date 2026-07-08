"""
Mock Notification Provider - 콘솔 로그 기반

실제 배포 시 Amazon SNS Provider로 교체.
교체 방법: SNSNotificationProvider를 만들어 NotificationProvider를 구현하고,
boto3 sns client의 publish()를 호출.
"""
import logging
from typing import Dict, Any
from src.providers.notification_provider import NotificationProvider

logger = logging.getLogger(__name__)


class MockNotificationProvider(NotificationProvider):

    async def send_notification(self, recipient: str, subject: str, message: str, metadata: Dict[str, Any] = None) -> bool:
        """Mock: 콘솔에 알림 로그 출력"""
        logger.info(f"[NOTIFICATION] To: {recipient}")
        logger.info(f"[NOTIFICATION] Subject: {subject}")
        logger.info(f"[NOTIFICATION] Message: {message}")
        if metadata:
            logger.info(f"[NOTIFICATION] Metadata: {metadata}")
        print(f"\n{'='*60}")
        print(f"📧 알림 전송 (Mock)")
        print(f"   수신: {recipient}")
        print(f"   제목: {subject}")
        print(f"   내용: {message}")
        print(f"{'='*60}\n")
        return True
