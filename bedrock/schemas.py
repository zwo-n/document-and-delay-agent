"""
문서 타입별 추출 스키마 정의.

- BASE_SCHEMA: 모든 통관 서류가 공통으로 갖는 필드 (문서번호, 발행일, 발행기관 등)
- DOCUMENT_SCHEMAS: 문서 타입(key)별 전체 스키마. BASE_SCHEMA를 복사한 뒤
  문서별 고유 필드를 확장(extend)하는 구조.
- 필드 스펙 형식:
    {
        "type": "string" | "number" | "array" | "object",
        "required": bool,
        "description": "필드 설명 (한글)",
        # type == "array" 인 경우, 배열 원소의 스키마를 item_schema에 정의
        "item_schema": { ... 위와 동일한 필드 스펙 dict ... },
    }

우선 상업송장(commercial_invoice) / 포장명세서(packing_list) /
수출신고서·수출신고필증(export_declaration) 3개만 상세 필드를 채웠고,
나머지 6개 문서는 공통 필드만 가진 기본 틀만 정의했다.
"""

from __future__ import annotations

import copy
from typing import Any, Dict


FieldSchema = Dict[str, Any]
DocSchema = Dict[str, FieldSchema]


# ---------------------------------------------------------------------------
# 공통(Base) 필드
# ---------------------------------------------------------------------------

BASE_SCHEMA: DocSchema = {
    "document_number": {
        "type": "string",
        "required": True,
        "description": "문서번호 (해당 서류에 부여된 고유 식별 번호. 예: 송장번호/신고번호/증명서번호 등)",
    },
    "issue_date": {
        "type": "string",
        "required": True,
        "description": "발행일 (YYYY-MM-DD 형식)",
    },
    "issuer": {
        "type": "string",
        "required": False,
        "description": "발행기관 또는 발행인",
    },
    "remarks": {
        "type": "string",
        "required": False,
        "description": "기타 특기사항 / 비고",
    },
}


def extend_schema(*extra_fields: DocSchema) -> DocSchema:
    """BASE_SCHEMA를 복사한 뒤 문서별 고유 필드로 확장한 스키마를 반환한다."""

    schema = copy.deepcopy(BASE_SCHEMA)
    for extra in extra_fields:
        schema.update(copy.deepcopy(extra))
    return schema


# ---------------------------------------------------------------------------
# 상세 스키마 (3종)
# ---------------------------------------------------------------------------

_INVOICE_ITEM_SCHEMA: DocSchema = {
    "hs_code": {"type": "string", "required": False, "description": "HS Code (품목분류번호)"},
    "description": {"type": "string", "required": True, "description": "품명/품목 설명"},
    "quantity": {"type": "number", "required": True, "description": "수량"},
    "unit": {"type": "string", "required": False, "description": "수량 단위 (예: EA, SET, KG)"},
    "unit_price": {"type": "number", "required": False, "description": "단가"},
    "amount": {"type": "number", "required": True, "description": "금액 (수량 x 단가)"},
    "origin_country": {"type": "string", "required": False, "description": "원산지 국가"},
}

COMMERCIAL_INVOICE_SCHEMA: DocSchema = extend_schema(
    {
        "invoice_number": {
            "type": "string",
            "required": True,
            "description": "송장번호 (document_number와 동일한 값이어도 무방)",
        },
        "invoice_date": {
            "type": "string",
            "required": True,
            "description": "송장 발행일 (YYYY-MM-DD)",
        },
        "seller_name": {"type": "string", "required": True, "description": "수출자(판매자) 상호"},
        "seller_address": {"type": "string", "required": False, "description": "수출자(판매자) 주소"},
        "buyer_name": {"type": "string", "required": True, "description": "수입자(구매자) 상호"},
        "buyer_address": {"type": "string", "required": False, "description": "수입자(구매자) 주소"},
        "incoterms": {
            "type": "string",
            "required": False,
            "description": "인코텀즈 조건 (예: FOB, CIF, EXW)",
        },
        "currency": {"type": "string", "required": True, "description": "결제 통화 (예: USD, KRW)"},
        "payment_terms": {"type": "string", "required": False, "description": "결제 조건 (예: T/T 30 days)"},
        "port_of_loading": {"type": "string", "required": False, "description": "선적항/출발지"},
        "port_of_discharge": {"type": "string", "required": False, "description": "도착항/목적지"},
        "total_amount": {"type": "number", "required": True, "description": "총 금액"},
        "items": {
            "type": "array",
            "required": True,
            "description": "품목 리스트",
            "item_schema": _INVOICE_ITEM_SCHEMA,
        },
    }
)


_PACKING_ITEM_SCHEMA: DocSchema = {
    "item_name": {"type": "string", "required": True, "description": "품명"},
    "hs_code": {"type": "string", "required": False, "description": "HS Code (품목분류번호)"},
    "quantity": {"type": "number", "required": True, "description": "수량"},
    "unit": {"type": "string", "required": False, "description": "수량 단위"},
    "package_type": {"type": "string", "required": False, "description": "포장 형태 (예: Carton, Pallet)"},
    "package_count": {"type": "number", "required": False, "description": "포장 개수(박스 수 등)"},
    "net_weight": {"type": "number", "required": False, "description": "순중량"},
    "gross_weight": {"type": "number", "required": False, "description": "총중량"},
}

PACKING_LIST_SCHEMA: DocSchema = extend_schema(
    {
        "packing_list_number": {
            "type": "string",
            "required": True,
            "description": "포장명세서 번호 (document_number와 동일한 값이어도 무방)",
        },
        "shipper_name": {"type": "string", "required": True, "description": "송하인(수출자) 상호"},
        "shipper_address": {"type": "string", "required": False, "description": "송하인(수출자) 주소"},
        "consignee_name": {"type": "string", "required": True, "description": "수하인(수입자) 상호"},
        "consignee_address": {"type": "string", "required": False, "description": "수하인(수입자) 주소"},
        "vessel_name": {"type": "string", "required": False, "description": "선박명/항공기명"},
        "voyage_no": {"type": "string", "required": False, "description": "항차 번호"},
        "port_of_loading": {"type": "string", "required": False, "description": "선적항"},
        "port_of_discharge": {"type": "string", "required": False, "description": "도착항"},
        "total_packages": {"type": "number", "required": False, "description": "총 포장 개수"},
        "total_gross_weight": {"type": "number", "required": False, "description": "총 중량"},
        "total_net_weight": {"type": "number", "required": False, "description": "총 순중량"},
        "weight_unit": {"type": "string", "required": False, "description": "중량 단위 (예: KG)"},
        "total_volume": {"type": "number", "required": False, "description": "총 부피(CBM 등)"},
        "volume_unit": {"type": "string", "required": False, "description": "부피 단위"},
        "items": {
            "type": "array",
            "required": True,
            "description": "포장 품목 리스트",
            "item_schema": _PACKING_ITEM_SCHEMA,
        },
    }
)


_EXPORT_DECLARATION_ITEM_SCHEMA: DocSchema = {
    "item_name": {"type": "string", "required": True, "description": "품명"},
    "hs_code": {"type": "string", "required": True, "description": "HS Code (품목분류번호)"},
    "quantity": {"type": "number", "required": True, "description": "수량"},
    "unit": {"type": "string", "required": False, "description": "수량 단위"},
    "unit_price": {"type": "number", "required": False, "description": "단가"},
    "amount": {"type": "number", "required": True, "description": "금액"},
}

EXPORT_DECLARATION_SCHEMA: DocSchema = extend_schema(
    {
        "declaration_number": {
            "type": "string",
            "required": True,
            "description": "수출신고번호 (document_number와 동일한 값이어도 무방)",
        },
        "declaration_date": {"type": "string", "required": True, "description": "신고일 (YYYY-MM-DD)"},
        "exporter_name": {"type": "string", "required": True, "description": "수출자(신고인) 상호"},
        "exporter_registration_number": {
            "type": "string",
            "required": False,
            "description": "수출자 사업자등록번호/통관고유번호",
        },
        "manufacturer_name": {"type": "string", "required": False, "description": "제조자 상호"},
        "destination_country": {"type": "string", "required": True, "description": "수출(도착)국가"},
        "customs_office": {"type": "string", "required": False, "description": "통관 세관명"},
        "export_type": {"type": "string", "required": False, "description": "수출 종류/신고구분"},
        "payment_method": {"type": "string", "required": False, "description": "결제 방법"},
        "transport_method": {"type": "string", "required": False, "description": "운송 방법"},
        "currency": {"type": "string", "required": True, "description": "결제 통화"},
        "total_amount": {"type": "number", "required": True, "description": "총 금액"},
        "items": {
            "type": "array",
            "required": True,
            "description": "수출 품목 리스트",
            "item_schema": _EXPORT_DECLARATION_ITEM_SCHEMA,
        },
    }
)


# ---------------------------------------------------------------------------
# 기본 틀만 정의한 나머지 6개 문서 (담당자가 이후 상세화)
# ---------------------------------------------------------------------------

PRICE_DECLARATION_SCHEMA: DocSchema = extend_schema()
SIMPLIFIED_EXPORT_DECLARATION_SCHEMA: DocSchema = extend_schema()
TARIFF_REDUCTION_APPLICATION_SCHEMA: DocSchema = extend_schema()
DOMESTIC_MANUFACTURE_CERTIFICATE_SCHEMA: DocSchema = extend_schema()
BILL_OF_LADING_SCHEMA: DocSchema = extend_schema()
CERTIFICATE_OF_ORIGIN_SCHEMA: DocSchema = extend_schema()


# ---------------------------------------------------------------------------
# 문서 타입 레지스트리
# ---------------------------------------------------------------------------

DOCUMENT_SCHEMAS: Dict[str, Dict[str, Any]] = {
    "commercial_invoice": {
        "label": "상업송장",
        "description": "수출자가 수입자에게 발행하는 상업송장(Commercial Invoice). 거래 품목, 금액, 결제 조건 등을 포함한다.",
        "schema": COMMERCIAL_INVOICE_SCHEMA,
    },
    "packing_list": {
        "label": "포장명세서",
        "description": "선적 화물의 포장 단위별 품목, 수량, 중량 등을 명시하는 포장명세서(Packing List).",
        "schema": PACKING_LIST_SCHEMA,
    },
    "export_declaration": {
        "label": "수출신고서·수출신고필증",
        "description": "관세청에 제출하는 수출신고서 및 수리된 수출신고필증. 신고인, 품목, HS Code, 금액 등을 포함한다.",
        "schema": EXPORT_DECLARATION_SCHEMA,
    },
    "price_declaration": {
        "label": "가격신고서",
        "description": "수출 물품의 가격을 신고하는 가격신고서.",
        "schema": PRICE_DECLARATION_SCHEMA,
    },
    "simplified_export_declaration": {
        "label": "간이수출신고서",
        "description": "소액/간이 수출 건에 대해 간소화된 절차로 제출하는 간이수출신고서.",
        "schema": SIMPLIFIED_EXPORT_DECLARATION_SCHEMA,
    },
    "tariff_reduction_application": {
        "label": "관세감면신청서",
        "description": "관세 감면을 신청하기 위해 제출하는 관세감면신청서.",
        "schema": TARIFF_REDUCTION_APPLICATION_SCHEMA,
    },
    "domestic_manufacture_certificate": {
        "label": "국내제조(포괄)확인서",
        "description": "물품이 국내에서 제조되었음을 포괄적으로 확인하는 국내제조(포괄)확인서.",
        "schema": DOMESTIC_MANUFACTURE_CERTIFICATE_SCHEMA,
    },
    "bill_of_lading": {
        "label": "선하증권",
        "description": "해상 운송 계약 및 화물 인수를 증명하는 선하증권(Bill of Lading).",
        "schema": BILL_OF_LADING_SCHEMA,
    },
    "certificate_of_origin": {
        "label": "원산지증명서",
        "description": "수출 물품의 원산지를 증명하는 원산지증명서(Certificate of Origin).",
        "schema": CERTIFICATE_OF_ORIGIN_SCHEMA,
    },
}


# 배치 테스트에서 사용할 "테스트:검증용 문서/" 폴더의 파일명 -> 문서 타입 key 매핑.
# 실제 파일명과 반드시 일치해야 한다 (괄호, 쉼표, 공백 포함).
FILENAME_TO_DOC_TYPE: Dict[str, str] = {
    "상업송장.pdf": "commercial_invoice",
    "포장명세서.pdf": "packing_list",
    "수출신고서, 수출신고필증.pdf": "export_declaration",
    "가격신고서.pdf": "price_declaration",
    "간이수출신고서.pdf": "simplified_export_declaration",
    "관세감면신청서.pdf": "tariff_reduction_application",
    "국내제조(포괄)확인서.pdf": "domestic_manufacture_certificate",
    "선하증권(Bill of Lading).pdf": "bill_of_lading",
    "원산지증명서.pdf": "certificate_of_origin",
}


def get_document_type(doc_type: str) -> Dict[str, Any]:
    """doc_type key에 해당하는 {label, description, schema} 딕셔너리를 반환한다."""

    if doc_type not in DOCUMENT_SCHEMAS:
        raise KeyError(f"알 수 없는 문서 타입입니다: {doc_type}")
    return DOCUMENT_SCHEMAS[doc_type]


def get_schema(doc_type: str) -> DocSchema:
    """doc_type key에 해당하는 필드 스키마 dict를 반환한다."""

    return get_document_type(doc_type)["schema"]


def list_doc_types() -> list[str]:
    """정의된 모든 문서 타입 key 목록을 반환한다."""

    return list(DOCUMENT_SCHEMAS.keys())
