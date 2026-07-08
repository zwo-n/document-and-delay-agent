"""의존성 주입 설정 - Provider와 Service 인스턴스 생성"""
from src.providers.mock_ai_provider import MockAIProvider
from src.providers.mock_ocr_provider import MockOCRProvider
from src.providers.local_regulation_search_provider import LocalRegulationSearchProvider
from src.providers.mock_notification_provider import MockNotificationProvider

from src.services.export_case_service import ExportCaseService
from src.services.document_generation_service import DocumentGenerationService
from src.services.regulation_search_service import RegulationSearchService
from src.services.validation_service import ValidationService
from src.services.risk_prediction_service import RiskPredictionService
from src.services.report_service import ReportService
from src.services.history_service import HistoryService
from src.services.notification_service import NotificationService

# Provider 인스턴스 (AWS 전환 시 여기만 변경)
ai_provider = MockAIProvider()
ocr_provider = MockOCRProvider()
regulation_provider = LocalRegulationSearchProvider()
notification_provider = MockNotificationProvider()

# Service 인스턴스
export_case_service = ExportCaseService()
document_generation_service = DocumentGenerationService(ai_provider)
regulation_search_service = RegulationSearchService(regulation_provider)
validation_service = ValidationService(ai_provider)
risk_prediction_service = RiskPredictionService()
report_service = ReportService(ai_provider, risk_prediction_service)
history_service = HistoryService()
notification_service = NotificationService(notification_provider)
