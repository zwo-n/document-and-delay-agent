import json
from sqlalchemy.orm import Session
from typing import List
from src.models.export_case import ExportCase
from src.models.generated_document import GeneratedDocument
from src.models.validation_issue import ValidationIssue
from src.providers.ai_provider import AIProvider


class ValidationService:

    def __init__(self, ai_provider: AIProvider):
        self.ai_provider = ai_provider

    async def validate(self, db: Session, case: ExportCase) -> List[ValidationIssue]:
        """서류 검토 수행"""
        # 기존 미해결 이슈 삭제
        db.query(ValidationIssue).filter(
            ValidationIssue.export_case_id == case.id,
            ValidationIssue.resolved == False
        ).delete()
        db.commit()

        issues = []

        # 1. 기본 정보 검증
        issues.extend(self._validate_basic_info(case))

        # 2. 서류 간 교차 검증
        documents = db.query(GeneratedDocument).filter(
            GeneratedDocument.export_case_id == case.id
        ).all()
        issues.extend(self._validate_cross_documents(case, documents))

        # 3. 국가/품목별 규제 검증
        issues.extend(self._validate_regulations(case))

        # DB 저장
        saved_issues = []
        for issue_data in issues:
            issue = ValidationIssue(
                export_case_id=case.id,
                **issue_data,
            )
            db.add(issue)
            saved_issues.append(issue)

        # 상태 업데이트
        if any(i["severity"] == "high" for i in issues):
            case.status = "needs_correction"
        else:
            case.status = "review_completed"
        db.commit()

        for issue in saved_issues:
            db.refresh(issue)

        return saved_issues

    def get_issues(self, db: Session, case_id: int) -> List[ValidationIssue]:
        return db.query(ValidationIssue).filter(ValidationIssue.export_case_id == case_id).all()

    async def apply_fix(self, db: Session, issue_id: int) -> ValidationIssue:
        """자동 수정 적용"""
        issue = db.query(ValidationIssue).filter(ValidationIssue.id == issue_id).first()
        if issue and issue.auto_fixable:
            issue.resolved = True
            db.commit()
            db.refresh(issue)
        return issue

    def _validate_basic_info(self, case: ExportCase) -> List[dict]:
        issues = []

        if not case.origin_country:
            issues.append({
                "severity": "high",
                "issue_type": "missing_origin",
                "message": "원산지 정보가 누락되었습니다.",
                "evidence": "ExportCase.origin_country 필드가 비어있음",
                "suggestion": "원산지(제조국) 정보를 입력해주세요.",
                "auto_fixable": False,
            })

        if not case.item_name:
            issues.append({
                "severity": "high",
                "issue_type": "missing_item_name",
                "message": "품목명이 누락되었습니다.",
                "evidence": "ExportCase.item_name 필드가 비어있음",
                "suggestion": "수출 품목명을 정확히 입력해주세요.",
                "auto_fixable": False,
            })

        if not case.hs_code:
            issues.append({
                "severity": "high",
                "issue_type": "missing_hs_code",
                "message": "HS Code가 누락되었습니다.",
                "evidence": "ExportCase.hs_code 필드가 비어있음",
                "suggestion": "품목에 맞는 HS Code를 조회하여 입력해주세요.",
                "auto_fixable": False,
            })

        if not case.total_price or case.total_price <= 0:
            issues.append({
                "severity": "high",
                "issue_type": "missing_price",
                "message": "가격 정보가 누락되거나 0입니다.",
                "evidence": f"total_price = {case.total_price}",
                "suggestion": "총 거래 금액을 입력해주세요.",
                "auto_fixable": False,
            })

        if not case.importer_info:
            issues.append({
                "severity": "medium",
                "issue_type": "missing_importer",
                "message": "수입자 정보가 누락되었습니다.",
                "evidence": "ExportCase.importer_info 필드가 비어있음",
                "suggestion": "수입자명, 주소, 연락처를 입력해주세요.",
                "auto_fixable": False,
            })

        return issues

    def _validate_cross_documents(self, case: ExportCase, documents: List[GeneratedDocument]) -> List[dict]:
        issues = []

        invoice = None
        packing_list = None
        for doc in documents:
            if doc.document_type == "commercial_invoice":
                invoice = json.loads(doc.content) if doc.content else {}
            elif doc.document_type == "packing_list":
                packing_list = json.loads(doc.content) if doc.content else {}

        if invoice and packing_list:
            inv_qty = invoice.get("quantity", 0)
            pl_qty = packing_list.get("quantity", 0)
            if inv_qty != pl_qty and inv_qty > 0 and pl_qty > 0:
                issues.append({
                    "severity": "high",
                    "issue_type": "quantity_mismatch",
                    "message": f"Commercial Invoice와 Packing List의 수량이 불일치합니다. (Invoice: {inv_qty}, Packing List: {pl_qty})",
                    "evidence": f"Invoice quantity={inv_qty}, Packing List quantity={pl_qty}",
                    "suggestion": "기준 문서를 선택하여 수량을 일치시켜주세요.",
                    "auto_fixable": True,
                })

            inv_item = invoice.get("item_name", "")
            pl_item = packing_list.get("item_name", "")
            if inv_item and pl_item and inv_item.lower() != pl_item.lower():
                issues.append({
                    "severity": "medium",
                    "issue_type": "item_name_mismatch",
                    "message": f"서류 간 품목명이 다릅니다. (Invoice: {inv_item}, Packing List: {pl_item})",
                    "evidence": f"Invoice item_name='{inv_item}', Packing List item_name='{pl_item}'",
                    "suggestion": "품목명을 통일해주세요.",
                    "auto_fixable": True,
                })

        return issues

    def _validate_regulations(self, case: ExportCase) -> List[dict]:
        issues = []

        # 화장품 관련 검증
        cosmetic_keywords = ["cosmetic", "cream", "lotion", "화장품", "크림", "로션", "serum", "moisturizer"]
        item_text = f"{case.item_name or ''} {case.product_description or ''}".lower()

        is_cosmetic = any(kw in item_text for kw in cosmetic_keywords)
        is_japan = (case.import_country or "").lower() in ["japan", "일본", "jp"]

        if is_cosmetic and is_japan:
            issues.append({
                "severity": "medium",
                "issue_type": "cosmetics_additional_docs",
                "message": "일본으로 화장품 수출 시 성분표, 제조증명서, 라벨링 자료가 필요할 수 있습니다.",
                "evidence": f"수입국: {case.import_country}, 품목: {case.item_name}",
                "suggestion": "일본 화장품 수입 규정에 따라 제품 성분 목록, 제조자 정보, 라벨링 정보를 준비해주세요.",
                "auto_fixable": False,
            })

        # HS Code와 품목 불일치 가능성
        if case.hs_code and case.item_name:
            # 간단한 규칙: 화장품인데 HS Code가 33xx가 아닌 경우
            if is_cosmetic and not case.hs_code.startswith("33"):
                issues.append({
                    "severity": "medium",
                    "issue_type": "hs_code_mismatch",
                    "message": f"품목이 화장품으로 보이나 HS Code({case.hs_code})가 33류가 아닙니다. 확인이 필요합니다.",
                    "evidence": f"item_name='{case.item_name}', hs_code='{case.hs_code}'",
                    "suggestion": "HS Code가 품목과 일치하는지 확인해주세요. 화장품류는 보통 3303~3307에 해당합니다.",
                    "auto_fixable": False,
                })

        return issues
