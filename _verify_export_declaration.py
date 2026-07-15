"""
generated/export_declaration.docx 를 다시 열어, 문서 내 표 전체(본문 직계 표
doc.tables 21개 + 도형/텍스트박스 <w:txbxContent> 안에 있는 표 6개 = 총 27개)를
셀 단위로 순회 검증한다. _verify_all_35_tables.py와 동일한 방식(raw dump는
JSON 파일로만 저장하고 터미널에는 요약만 출력)을 export_declaration에 맞게
작성한 버전이다.

- 표 목록: bedrock/document_fillers/export_declaration.py의
  _iter_all_fillable_tables()를 그대로 재사용한다.
- 표 분류: filler와 동일한 _classify_table()을 재사용한다.
- "채워짐" 판정: 그 표 kind/language에서 fill()이 실제로 넣도록 되어있는
  값들이 표 전체 텍스트에 모두 등장하는지로 판단한다.
- placeholder 잔존 여부는 _docx_utils.DEFAULT_PLACEHOLDER_PATTERNS를 재사용해
  표 단위로 스캔한다.
"""

import json
import re
import sys

sys.path.insert(0, "bedrock")

import docx  # noqa: E402
from document_fillers._docx_utils import (  # noqa: E402
    DEFAULT_PLACEHOLDER_PATTERNS,
    format_value,
    unique_cells,
)
from document_fillers.export_declaration import (  # noqa: E402
    _classify_table,
    _iter_all_fillable_tables,
    _ITEM_COL_COORDS,
)

GENERATED_PATH = "generated/export_declaration.docx"
MOCK_VALUES_PATH = "mock_data/export_declaration_sample_values.json"
DUMP_PATH = "generated/export_declaration_verification.json"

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


def _expected_values_for(kind: str, lang: str, values: dict, item: dict, cols: int):
    if kind == "main":
        base = [
            format_value(values.get("declarant")),
            format_value(values.get("declaration_type")),
            format_value(values.get("cs_type")),
        ]
        if cols != 6:
            base.append(format_value(values.get("export_agent")))
            if lang == "KO":
                base.append(format_value(values.get("exporter")))
        return base

    if kind == "item":
        base = [
            format_value(item.get("item_name")),
            format_value(item.get("trade_name")),
        ]
        if cols in _ITEM_COL_COORDS:
            base += [
                format_value(item.get("model_spec")),
                format_value(item.get("ingredient")),
                format_value(item.get("quantity")),
                format_value(item.get("unit_price")),
                format_value(item.get("amount")),
                format_value(item.get("hs_code")),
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
        cols = len(table.columns)
        expected = [v for v in _expected_values_for(kind, lang, values, item, cols) if v and len(v) >= 2]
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
                "cols": cols,
                "expected_count": len(expected),
                "missing_values": missing,
                "placeholders_remaining": placeholders,
                "full_text": full_text,
            }
        )

    import os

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

    print(f"total_tables={total} (body={len(body_results)} floating_shape={len(floating_results)})")
    print(f"classified(main/item)={len(classified)} unknown={len(unknown)}")
    print(f"filled(no missing values)={len(filled)}")
    print(f"partial_or_not_filled={len(partial)} indices={[r['index'] for r in partial]}")
    print(f"unknown_indices={[r['index'] for r in unknown]}")
    print(f"placeholder_remaining_count={len(with_placeholder)} indices={[r['index'] for r in with_placeholder]}")
    print("---- per-table (index origin kind lang cols missing_count placeholder_count) ----")
    for r in results:
        print(
            r["index"],
            r["origin"],
            r["kind"],
            r["lang"],
            "cols=" + str(r["cols"]),
            "missing=" + str(len(r["missing_values"])),
            "placeholders=" + str(len(r["placeholders_remaining"])),
        )
    print(f"raw dump saved to {DUMP_PATH}")


if __name__ == "__main__":
    main()
