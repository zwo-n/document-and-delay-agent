"""
Notification Provider Interface

AWS 매핑: Amazon SNS
- 검토 완료 알림
- 작업 상태 변경 알림
"""
from abc import ABC, abstractmethod
from typing import Dict, Any


class NotificationProvider(ABC):
    """알림 서비스 추상 인터페이스. 나중에 Amazon SNS로 교체 가능."""

    @abstractmethod
    async def send_notification(self, recipient: str, subject: str, message: str, metadata: Dict[str, Any] = None) -> bool:
        """알림 전송"""
        pass
