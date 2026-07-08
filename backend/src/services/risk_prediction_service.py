from sqlalchemy.orm import Session
from typing import Dict, Any, List
from src.models.export_case import ExportCase
from src.models.validation_issue import ValidationIssue
from src.models.customs_history import CustomsHistory


class RiskPredictionService:
    """
    지연 위험도 예측 서비스 (규칙 기반)

    AWS 매핑: 향후 Amazon SageMaker 모델로 고도화 가능
    """

    # 점수 가중치
    SCORE_WEIGHTS = {
        "missing_docs": 30,          # 필수 서류 누락
        "cross_doc_mismatch": 25,    # 서류 간 핵심 정보 불일치
        "regulation_issue": 20,      # 품목별 추가 규제 존재
        "origin_fta_unclear": 15,    # 원산지/FTA 정보 불명확
        "past_correction": 15,       # 과거 유사 건 보완 요청 발생
        "transport_delay": 10,       # 운송/항만 지연 정보
    }

    def predict(self, db: Session, case: ExportCase) -> Dict[str, Any]:
        """지연 위험도 예측"""
        score = 0
        reasons = []

        # 1. ValidationIssue 기반 점수 계산
        issues = db.query(ValidationIssue).filter(
            ValidationIssue.export_case_id == case.id,
            ValidationIssue.resolved == False
        ).all()

        high_issues = [i for i in issues if i.severity == "high"]
        medium_issues = [i for i in issues if i.severity == "medium"]

        # 심각도별 점수
        for issue in high_issues:
            if "missing" in issue.issue_type:
                score += self.SCORE_WEIGHTS["missing_docs"]
                reasons.append(f"필수 항목 누락: {issue.message}")
            elif "mismatch" in issue.issue_type:
                score += self.SCORE_WEIGHTS["cross_doc_mismatch"]
                reasons.append(f"서류 간 불일치: {issue.message}")

        for issue in medium_issues:
            if "cosmetics" in issue.issue_type or "regulation" in issue.issue_type:
                score += self.SCORE_WEIGHTS["regulation_issue"]
                reasons.append(f"규제 확인 필요: {issue.message}")
            elif "origin" in issue.issue_type or "fta" in issue.issue_type:
                score += self.SCORE_WEIGHTS["origin_fta_unclear"]
                reasons.append(f"원산지/FTA 확인 필요: {issue.message}")

        # 2. 과거 이력 기반 점수
        hs_prefix = case.hs_code[:4] if case.hs_code else ""
        past_cases = db.query(CustomsHistory).join(ExportCase).filter(
            ExportCase.import_country == case.import_country,
            ExportCase.hs_code.like(f"{hs_prefix}%") if hs_prefix else True,
            CustomsHistory.has_correction_request == True,
        ).all()

        if past_cases:
            score += self.SCORE_WEIGHTS["past_correction"]
            reasons.append(f"과거 유사 건({len(past_cases)}건)에서 보완 요청 이력 있음")

        # 3. 위험도 분류
        if score >= 50:
            risk_level = "high"
        elif score >= 25:
            risk_level = "medium"
        else:
            risk_level = "low"

        # 4. 예상 소요 시간
        duration_ranges = {
            "low": "3~5 영업일",
            "medium": "5~10 영업일",
            "high": "10~20 영업일 (보완 요청 가능성 높음)",
        }

        return {
            "risk_score": min(score, 100),
            "risk_level": risk_level,
            "reasons": reasons,
            "expected_issues": [i.message for i in high_issues[:3]],
            "expected_duration": duration_ranges[risk_level],
            "total_issues": len(issues),
            "high_severity_count": len(high_issues),
            "medium_severity_count": len(medium_issues),
        }
