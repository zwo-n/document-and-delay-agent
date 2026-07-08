"""
Mock AI Provider - 로컬 개발/데모용

실제 배포 시 Amazon Bedrock Provider로 교체.
교체 방법: BedrockAIProvider 클래스를 만들어 AIProvider를 구현하고,
의존성 주입에서 MockAIProvider 대신 BedrockAIProvider를 주입.
"""
import json
from typing import Dict, Any
from src.providers.ai_provider import AIProvider


class MockAIProvider(AIProvider):

    async def generate_document(self, document_type: str, context: Dict[str, Any]) -> str:
        """Mock: 입력 정보 기반으로 서류 초안 JSON 생성"""
        if document_type == "commercial_invoice":
            return json.dumps(self._generate_commercial_invoice(context), ensure_ascii=False)
        elif document_type == "packing_list":
            return json.dumps(self._generate_packing_list(context), ensure_ascii=False)
        else:
            return json.dumps({"document_type": document_type, "content": "Generated content", "data": context}, ensure_ascii=False)

    async def analyze_document(self, document_content: str, rules: list) -> Dict[str, Any]:
        """Mock: 규칙 기반 분석 결과 반환"""
        return {
            "status": "analyzed",
            "issues_found": len(rules),
            "details": "Mock analysis completed"
        }

    async def generate_suggestion(self, issue: Dict[str, Any]) -> str:
        """Mock: 이슈 기반 수정 제안 반환"""
        suggestions = {
            "missing_origin": "원산지 정보를 입력해주세요. 수출 건의 originCountry 필드에 제조국가를 기재합니다.",
            "quantity_mismatch": "Invoice와 Packing List의 수량을 일치시켜주세요. 기준 문서를 선택하여 통일합니다.",
            "missing_item_name": "품목명을 입력해주세요. HS Code에 맞는 정확한 품목명을 기재합니다.",
            "missing_hs_code": "HS Code를 입력해주세요. 품목 분류에 맞는 코드를 조회하여 기재합니다.",
            "cosmetics_additional_docs": "화장품 수출의 경우 성분표, 제조증명서, 라벨링 자료가 필요할 수 있습니다.",
            "missing_price": "가격 정보를 입력해주세요. 총 거래 금액과 통화를 기재합니다.",
            "missing_importer": "수입자 정보를 입력해주세요. 수입자명, 주소, 연락처를 기재합니다.",
        }
        issue_type = issue.get("issue_type", "")
        return suggestions.get(issue_type, f"해당 문제({issue_type})를 확인하고 수정해주세요.")

    async def generate_report_summary(self, case_data: Dict[str, Any], issues: list) -> str:
        """Mock: 보고서 요약 생성"""
        high_count = sum(1 for i in issues if i.get("severity") == "high")
        medium_count = sum(1 for i in issues if i.get("severity") == "medium")
        low_count = sum(1 for i in issues if i.get("severity") == "low")

        title = case_data.get("title", "")
        export_country = case_data.get("export_country", "")
        import_country = case_data.get("import_country", "")

        return (
            f"수출 건 '{title}' ({export_country} → {import_country}) 검토 결과: "
            f"총 {len(issues)}건의 이슈 발견 (높음: {high_count}, 중간: {medium_count}, 낮음: {low_count}). "
            f"{'제출 전 수정이 필요합니다.' if high_count > 0 else '경미한 사항 확인 후 제출 가능합니다.'}"
        )

    def _generate_commercial_invoice(self, ctx: Dict[str, Any]) -> Dict:
        return {
            "document_type": "Commercial Invoice",
            "invoice_number": f"INV-{ctx.get('case_id', '001')}",
            "date": ctx.get("created_at", "2026-01-01"),
            "exporter": ctx.get("exporter_info", {}),
            "importer": ctx.get("importer_info", {}),
            "item_name": ctx.get("item_name", ""),
            "hs_code": ctx.get("hs_code", ""),
            "product_description": ctx.get("product_description", ""),
            "quantity": ctx.get("quantity", 0),
            "unit": ctx.get("unit", ""),
            "unit_price": round(ctx.get("total_price", 0) / max(ctx.get("quantity", 1), 1), 2),
            "total_price": ctx.get("total_price", 0),
            "currency": ctx.get("currency", "USD"),
            "origin_country": ctx.get("origin_country", ""),
            "transport_mode": ctx.get("transport_mode", ""),
            "departure_port": ctx.get("departure_port", ""),
            "arrival_port": ctx.get("arrival_port", ""),
            "terms": "FOB",
        }

    def _generate_packing_list(self, ctx: Dict[str, Any]) -> Dict:
        quantity = ctx.get("quantity", 0)
        return {
            "document_type": "Packing List",
            "packing_list_number": f"PL-{ctx.get('case_id', '001')}",
            "date": ctx.get("created_at", "2026-01-01"),
            "exporter": ctx.get("exporter_info", {}),
            "importer": ctx.get("importer_info", {}),
            "item_name": ctx.get("item_name", ""),
            "quantity": quantity,
            "unit": ctx.get("unit", ""),
            "net_weight_kg": round(quantity * 0.5, 2),
            "gross_weight_kg": round(quantity * 0.6, 2),
            "number_of_packages": max(1, quantity // 10),
            "package_type": "Carton Box",
            "dimensions": "40x30x30 cm",
        }
