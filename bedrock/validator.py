"""
추출된 JSON 데이터가 스키마의 필수 필드를 모두 채웠는지 검증하는 유틸.

extractor.py가 반환하는 결과(dict)의 "data" 필드를 그대로 넣어 사용할 수 있고,
Mock 모드로 생성한 더미 데이터로도 곧바로 테스트할 수 있다.
"""

from __future__ import annotations

from typing import Any, Dict, List

from schemas import DocSchema, get_schema


def _is_empty(value: Any) -> bool:
    """None, 빈 문자열, 빈 리스트/딕셔너리를 '값이 없음'으로 취급한다."""

    if value is None:
        return True
    if isinstance(value, str) and value.strip() == "":
        return True
    if isinstance(value, (list, dict)) and len(value) == 0:
        return True
    return False


def find_missing_fields(data: Dict[str, Any], schema: DocSchema, prefix: str = "") -> List[str]:
    """스키마의 required 필드 중 data에서 비어있거나 없는 필드의 경로 목록을 반환한다.

    array 타입 필드는 최소 1개 항목이 있는지, 그리고 각 항목 내부의 필수 필드도
    재귀적으로 검사한다. (경로 예: "items[0].quantity")
    """

    missing: List[str] = []

    for field_name, spec in schema.items():
        path = f"{prefix}{field_name}"
        value = data.get(field_name) if isinstance(data, dict) else None

        if spec.get("required") and _is_empty(value):
            missing.append(path)
            continue

        field_type = spec.get("type", "string")
        if field_type == "array" and "item_schema" in spec and isinstance(value, list):
            for idx, item in enumerate(value):
                if not isinstance(item, dict):
                    continue
                missing.extend(
                    find_missing_fields(item, spec["item_schema"], prefix=f"{path}[{idx}].")
                )

    return missing


def validate_extraction(doc_type: str, data: Dict[str, Any]) -> Dict[str, Any]:
    """doc_type에 해당하는 스키마 기준으로 data를 검증한다.

    반환값:
        {
            "doc_type": str,
            "valid": bool,               # 필수 필드 누락이 없으면 True
            "missing_fields": list[str], # 누락된 필드 경로 목록
        }
    """

    schema = get_schema(doc_type)

    if data is None:
        schema_required = [name for name, spec in schema.items() if spec.get("required")]
        return {"doc_type": doc_type, "valid": False, "missing_fields": schema_required}

    missing_fields = find_missing_fields(data, schema)
    return {
        "doc_type": doc_type,
        "valid": len(missing_fields) == 0,
        "missing_fields": missing_fields,
    }
