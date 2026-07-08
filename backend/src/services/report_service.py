import json
from datetime import datetime
from sqlalchemy.orm import Session
from src.models.export_case import ExportCase
from src.models.validation_issue import ValidationIssue
from src.models.required_document import RequiredDocument
from src.models.generated_document import GeneratedDocument
from src.models.review_report import ReviewReport
from src.providers.ai_provider import AIProvider
from src.services.risk_prediction_service import RiskPredictionService


class ReportService:

    def __init__(self, ai_provider: AIProvider, risk_service: RiskPredictionService):
        self.ai_provider = ai_provider
        self.risk_service = risk_service

    async def generate_report(self, db: Session, case: ExportCase) -> ReviewReport:
        """검토 보고서 생성"""
        issues = db.query(ValidationIssue).filter(ValidationIssue.export_case_id == case.id).all()
        required_docs = db.query(RequiredDocument).filter(RequiredDocument.export_case_id == case.id).all()
        generated_docs = db.query(GeneratedDocument).filter(GeneratedDocument.export_case_id == case.id).all()

        # 위험도 예측
        risk = self.risk_service.predict(db, case)

        # AI로 요약 생성
        issues_data = [{"severity": i.severity, "issue_type": i.issue_type, "message": i.message} for i in issues]
        case_data = {"title": case.title, "export_country": case.export_country, "import_country": case.import_country}
        summary = await self.ai_provider.generate_report_summary(case_data, issues_data)

        # 최종 판정
        unresolved_high = sum(1 for i in issues if i.severity == "high" and not i.resolved)
        if unresolved_high > 0:
            final_decision = "needs_correction"
        elif risk["risk_level"] == "high":
            final_decision = "needs_correction"
        elif risk["risk_level"] == "medium":
            final_decision = "submittable_with_caution"
        else:
            final_decision = "submittable"

        # 보고서 본문 (Markdown)
        report_content = self._build_report_markdown(case, required_docs, generated_docs, issues, risk, final_decision)

        # 기존 보고서 덮어쓰기
        existing = db.query(ReviewReport).filter(ReviewReport.export_case_id == case.id).first()
        if existing:
            existing.summary = summary
            existing.risk_score = risk["risk_score"]
            existing.risk_level = risk["risk_level"]
            existing.final_decision = final_decision
            existing.report_content = report_content
            db.commit()
            db.refresh(existing)
            return existing

        report = ReviewReport(
            export_case_id=case.id,
            summary=summary,
            risk_score=risk["risk_score"],
            risk_level=risk["risk_level"],
            final_decision=final_decision,
            report_content=report_content,
        )
        db.add(report)
        db.commit()
        db.refresh(report)
        return report

    def get_report(self, db: Session, case_id: int):
        return db.query(ReviewReport).filter(ReviewReport.export_case_id == case_id).first()

    def _build_report_markdown(self, case, required_docs, generated_docs, issues, risk, final_decision) -> str:
        decision_labels = {
            "submittable": "✅ 제출 가능",
            "submittable_with_caution": "⚠️ 주의사항 확인 후 제출 가능",
            "needs_correction": "❌ 수정 필요",
            "not_ready": "❌ 제출 불가",
        }

        md = f"""# 서류 검토 보고서

## 수출 건 기본 정보
- **제목**: {case.title}
- **수출국**: {case.export_country}
- **수입국**: {case.import_country}
- **품목**: {case.item_name}
- **HS Code**: {case.hs_code or 'N/A'}
- **수량**: {case.quantity} {case.unit or ''}
- **금액**: {case.currency or 'USD'} {case.total_price or 0:,.2f}

## 필요 서류 추천 ({len(required_docs)}건)
| 서류 유형 | 필수 여부 | 사유 |
|-----------|----------|------|
"""
        for doc in required_docs:
            md += f"| {doc.document_type} | {'필수' if doc.required else '선택'} | {doc.reason} |\n"

        md += f"""
## 생성된 서류 ({len(generated_docs)}건)
"""
        for doc in generated_docs:
            md += f"- {doc.document_type} (v{doc.version})\n"

        md += f"""
## 검토 결과 요약
- **총 이슈**: {len(issues)}건
- **높음**: {sum(1 for i in issues if i.severity == 'high')}건
- **중간**: {sum(1 for i in issues if i.severity == 'medium')}건
- **낮음**: {sum(1 for i in issues if i.severity == 'low')}건

## 발견된 문제 목록
| 심각도 | 유형 | 내용 | 수정 제안 | 자동수정 |
|--------|------|------|----------|---------|
"""
        for issue in issues:
            severity_badge = {"high": "🔴 높음", "medium": "🟡 중간", "low": "🟢 낮음"}.get(issue.severity, issue.severity)
            md += f"| {severity_badge} | {issue.issue_type} | {issue.message} | {issue.suggestion or '-'} | {'가능' if issue.auto_fixable else '불가'} |\n"

        md += f"""
## 지연 위험도
- **위험 점수**: {risk['risk_score']}점
- **위험 등급**: {risk['risk_level']}
- **예상 소요 시간**: {risk['expected_duration']}

## 최종 판정
**{decision_labels.get(final_decision, final_decision)}**

---
*검토 완료 시간: {datetime.utcnow().strftime('%Y-%m-%d %H:%M:%S')} UTC*

⚠️ 본 서비스는 실제 법률/통관 판단을 대체하지 않는 검토 보조 도구입니다.
"""
        return md
