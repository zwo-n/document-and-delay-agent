"""
generated/simplified_export_declaration.docx 를 다시 열어, 문서 내 표 전체
(본문 직계 표 doc.tables 35개 + 도형/텍스트박스 <w:txbxContent> 안에 있는 표
30개 = 총 65개)를 셀 단위로 순회 검증한다. 3단계에서 발견된 "fill()이
doc.tables만 순회해서 도형 안 30개 표를 놓쳤다"는 문제를 고친 뒤, 그 30개
표까지 포함해 값이 실제로 채워졌는지 / placeholder가 남았는지 확인하기 위한
검증 스크립트다 (기존 _survey_*.py / _dump_*.py와 동일한 실행 방식이며, 표
순회 자체는 _docx_utils.py의 기존 함수를 그대로 재사용한다).

- 표 목록: bedrock/document_fillers/simplified_export_declaration.py의
  _iter_all_fillable_tables()를 그대로 재사용한다 (fill()이 채우는 범위와
  이 검증 스크립트가 스캔하는 범위를 일치시키기 위해 별도 순회 로직을 새로
  작성하지 않음).
- 표 분류는 filler와 동일한 _classify_table()을 재사용한다 (판정 기준 일치 보장).
- "채워짐" 판정: 그 표 kind/language에서 fill()이 실제로 넣도록 되어있는
  값들이 표 전체 텍스트에 모두 등장하는지로 판단한다 (missing_values가 비면 filled).
- placeholder 잔존 여부는 _docx_utils.DEFAULT_PLACEHOLDER_PATTERNS를 그대로
  재사용해 표 단위로 스캔한다.
- raw dump(표별 전체 텍스트, missing/placeholder 목록)는
  generated/simplified_export_declaration_verification.json 으로 저장하고,
  터미널에는 요약만 출력한다.
"""

import json
import os
import re
import sys

sys.path.insert(0, "bedrock")

import docx  # noqa: E402
from document_fillers._docx_utils import (  # noqa: E402
    DEFAULT_PLACEHOLDER_PATTERNS,
    format_value,
    unique_cells,
)
from document_fillers.simplified_export_declaration import (  # noqa: E402
    _classify_table,
    _iter_all_fillable_tables,
)

GENERATED_PATH = "generated/simplified_export_declaration.docx"
MOCK_VALUES_PATH = "mock_data/simplified_export_declaration_sample_values.json"
DUMP_PATH = "generated/simplified_export_declaration_verification.json"

_COMPILED_PATTERNS = [re.compile(p) for p in DEFAULT_PLACEHOLDER_PATTERNS]


def _table_full_text(table) -> str:
    return "\n".join(cell.text for cell in unique_cells(table))


def _scan_table_placeholders(table):
    found = []
    for cell in unique_cells(table):
        for paragraph in cell.paragraphs:
            text = paragraph.text
            if not text:
                continue
            for pattern in _COMPILED_PATTERNS:
                found.extend(match.group(0) for match in pattern.finditer(text))
    return found


def _expected_values_for(kind: str, lang: str, values: dict, item: dict, rows: int = 0):
    if kind == "main":
        base = [
            format_value(values.get("declarant")),
            format_value(values.get("declaration_number")),
            format_value(values.get("customs_division")),
            format_value(values.get("declaration_date")),
            format_value(values.get("cs_type")),
            format_value(values.get("exporter")),
            format_value(values.get("port_of_loading")),
            format_value(values.get("clearance_code")),
            format_value(values.get("seller")),
            format_value(values.get("buyer")),
        ]
        if lang == "KO":
            base += [
                format_value(values.get("transaction_type")),
                format_value(values.get("payment_type")),
                format_value(values.get("destination_country")),
                format_value(values.get("address")),
                format_value(values.get("representative")),
                format_value(values.get("postal_code")),
                format_value(values.get("business_license")),
            ]
        return base

    if kind == "manufacturer":
        base = [format_value(item.get("manufacturer"))]
        if lang == "KO":
            base.append(format_value(item.get("drawback_applicant")))
        return base

    if kind == "item":
        base = [
            format_value(item.get("model_standard")),
            format_value(item.get("quantity")),
            format_value(item.get("unit_value")),
            format_value(item.get("value")),
            format_value(item.get("hs_code")),
            format_value(item.get("net_weight")),
        ]
        # rows>=9 인 표(본문 9행 표, cols=17/18)만 total_weight/total_package/
        # freight/purchase_order_no/shipping_no 행(row4~6)이 실제로 존재한다.
        # cols=7(도형 안 4행 축약 표)은 그 행 자체가 없어 기대값에서 제외한다
        # (구조상 없는 필드를 "missing"으로 잘못 집계하지 않기 위함).
        if rows >= 9:
            base += [
                format_value(values.get("total_weight")),
                format_value(values.get("total_package")),
                format_value(values.get("freight")),
                format_value(values.get("purchase_order_no")),
                format_value(values.get("shipping_no")),
            ]
        return base

    return []


def main() -> None:
    doc = docx.Document(GENERATED_PATH)
    tables = _iter_all_fillable_tables(doc)

    with open(MOCK_VALUES_PATH, "r", encoding="utf-8") as f:
        values = json.load(f)
    item = (values.get("items") or [{}])[0]

    body_count = len(doc.tables)

    results = []
    for i, table in enumerate(tables):
        kind, lang = _classify_table(table)
        full_text = _table_full_text(table)
        expected = [v for v in _expected_values_for(kind, lang, values, item, rows=len(table.rows)) if v and len(v) >= 2]
        missing = [v for v in expected if v not in full_text]
        placeholders = sorted(set(_scan_table_placeholders(table)))
        origin = "body" if i < body_count else "floating_shape"

        results.append(
            {
                "index": i,
                "origin": origin,
                "kind": kind,
                "lang": lang,
                "rows": len(table.rows),
                "cols": len(table.columns),
                "expected_count": len(expected),
                "missing_values": missing,
                "placeholders_remaining": placeholders,
                "full_text": full_text,
            }
        )

    os.makedirs(os.path.dirname(DUMP_PATH) or ".", exist_ok=True)
    with open(DUMP_PATH, "w", encoding="utf-8") as f:
        json.dump(results, f, ensure_ascii=False, indent=2)

    total = len(results)
    body_results = [r for r in results if r["origin"] == "body"]
    floating_results = [r for r in results if r["origin"] == "floating_shape"]

    unknown = [r for r in results if r["kind"] == "unknown"]
    classified = [r for r in results if r["kind"] != "unknown"]
    filled = [r for r in classified if not r["missing_values"]]
    partial = [r for r in classified if r["missing_values"]]
    with_placeholder = [r for r in results if r["placeholders_remaining"]]

    floating_filled = [r for r in floating_results if r["kind"] != "unknown" and not r["missing_values"]]
    floating_with_placeholder = [r for r in floating_results if r["placeholders_remaining"]]

    print(f"total_tables={total} (body={len(body_results)} floating_shape={len(floating_results)})")
    print(f"classified(main/manufacturer/item)={len(classified)} unknown={len(unknown)}")
    print(f"filled(no missing values)={len(filled)}")
    print(f"partial_or_not_filled={len(partial)} indices={[r['index'] for r in partial]}")
    print(f"unknown_indices={[r['index'] for r in unknown]}")
    print(f"placeholder_remaining_count={len(with_placeholder)} indices={[r['index'] for r in with_placeholder]}")
    print(
        f"floating_shape tables: total={len(floating_results)} filled={len(floating_filled)} "
        f"placeholder_remaining={len(floating_with_placeholder)} "
        f"placeholder_indices={[r['index'] for r in floating_with_placeholder]}"
    )
    print("---- per-table (index origin kind lang missing_count placeholder_count) ----")
    for r in results:
        print(
            r["index"],
            r["origin"],
            r["kind"],
            r["lang"],
            "missing=" + str(len(r["missing_values"])),
            "placeholders=" + str(len(r["placeholders_remaining"])),
        )
    print(f"raw dump saved to {DUMP_PATH}")


if __name__ == "__main__":
    main()
