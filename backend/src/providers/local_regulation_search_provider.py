"""
Local Regulation Search Provider - 로컬 JSON/Markdown 기반 검색

실제 배포 시 Amazon Bedrock Knowledge Base + OpenSearch Serverless로 교체.
교체 방법: BedrockKBSearchProvider를 만들어 RegulationSearchProvider를 구현하고,
bedrock-agent-runtime의 retrieve API를 호출.
"""
import json
import os
from typing import List, Dict, Any
from src.providers.regulation_search_provider import RegulationSearchProvider


DATA_DIR = os.path.join(os.path.dirname(os.path.dirname(__file__)), "data", "regulations")


class LocalRegulationSearchProvider(RegulationSearchProvider):

    def __init__(self):
        self.regulations = self._load_regulations()

    def _load_regulations(self) -> List[Dict[str, Any]]:
        """로컬 JSON 규정 파일 로드"""
        regulations = []
        if os.path.exists(DATA_DIR):
            for filename in os.listdir(DATA_DIR):
                if filename.endswith(".json"):
                    filepath = os.path.join(DATA_DIR, filename)
                    with open(filepath, "r", encoding="utf-8") as f:
                        data = json.load(f)
                        if isinstance(data, list):
                            regulations.extend(data)
                        else:
                            regulations.append(data)
        return regulations

    async def search_regulations(
        self, import_country: str, item_category: str, hs_code: str
    ) -> List[Dict[str, Any]]:
        """키워드 매칭 기반 규정 검색"""
        results = []
        hs_prefix = hs_code[:4] if hs_code else ""

        for reg in self.regulations:
            score = 0
            if reg.get("country", "").lower() == import_country.lower():
                score += 3
            if item_category and item_category.lower() in reg.get("item_category", "").lower():
                score += 2
            if hs_prefix and reg.get("hs_code_prefix", "").startswith(hs_prefix):
                score += 2
            if score > 0:
                results.append({**reg, "_relevance_score": score})

        results.sort(key=lambda x: x["_relevance_score"], reverse=True)
        return results

    async def get_required_documents(
        self, export_country: str, import_country: str, item_category: str, hs_code: str
    ) -> List[Dict[str, Any]]:
        """규정 기반 필요 서류 목록 생성"""
        # 기본 필수 서류
        docs = [
            {
                "document_type": "Commercial Invoice",
                "required": True,
                "reason": "수출입 거래의 기본 필수 서류",
                "regulation_reference": "관세법 시행령",
            },
            {
                "document_type": "Packing List",
                "required": True,
                "reason": "포장 명세 확인을 위한 기본 서류",
                "regulation_reference": "관세법 시행령",
            },
        ]

        # 국가/품목별 추가 서류
        regulations = await self.search_regulations(import_country, item_category, hs_code)
        for reg in regulations:
            additional_docs = reg.get("required_documents", [])
            for doc in additional_docs:
                if doc not in [d["document_type"] for d in docs]:
                    docs.append({
                        "document_type": doc,
                        "required": True,
                        "reason": reg.get("reason", f"{import_country} 수입 규정에 따른 필수 서류"),
                        "regulation_reference": reg.get("source", ""),
                    })

        # 원산지 증명서 (FTA 관련)
        fta_countries = ["japan", "usa", "eu", "china", "vietnam", "australia"]
        if import_country.lower() in fta_countries or import_country == "일본":
            docs.append({
                "document_type": "Certificate of Origin",
                "required": True,
                "reason": f"FTA 적용 시 원산지 증명 필요 ({export_country}-{import_country})",
                "regulation_reference": "한일 FTA / RCEP 협정",
            })

        return docs
