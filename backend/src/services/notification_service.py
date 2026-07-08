from src.providers.notification_provider import NotificationProvider


class NotificationService:

    def __init__(self, notification_provider: NotificationProvider):
        self.provider = notification_provider

    async def notify_review_completed(self, case_id: int, case_title: str, risk_level: str):
        """검토 완료 알림"""
        subject = f"[검토 완료] {case_title}"
        message = (
            f"수출 건 '{case_title}' (ID: {case_id})의 서류 검토가 완료되었습니다.\n"
            f"지연 위험도: {risk_level}\n"
            f"상세 내용은 시스템에서 확인해주세요."
        )
        await self.provider.send_notification(
            recipient="user@example.com",
            subject=subject,
            message=message,
            metadata={"case_id": case_id, "risk_level": risk_level},
        )

    async def notify_status_change(self, case_id: int, case_title: str, new_status: str):
        """상태 변경 알림"""
        subject = f"[상태 변경] {case_title}"
        message = f"수출 건 '{case_title}' (ID: {case_id})의 상태가 '{new_status}'로 변경되었습니다."
        await self.provider.send_notification(
            recipient="user@example.com",
            subject=subject,
            message=message,
            metadata={"case_id": case_id, "status": new_status},
        )
