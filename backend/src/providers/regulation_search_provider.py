"""
Regulation Search Provider Interface

AWS 매핑: Amazon Bedrock Knowledge Base + OpenSearch Serverless Vector Store
- 국가별/품목별 규정 검색
- RAG 기반 관련 규정 조회
"""
from abc import ABC, abstractmethod
from typing import List, Dict, Any


class RegulationSearchProvider(ABC):
    """규정 검색 추상 인터페이스. 나중에 Bedrock Knowledge Base로 교체 가능."""

    @abstractmethod
    async def search_regulations(
        self, import_country: str, item_category: str, hs_code: str
    ) -> List[Dict[str, Any]]:
        """국가, 품목, HS Code 기반 관련 규정 검색"""
        pass

    @abstractmethod
    async def get_required_documents(
        self, export_country: str, import_country: str, item_category: str, hs_code: str
    ) -> List[Dict[str, Any]]:
        """필요 서류 목록 조회"""
        pass
