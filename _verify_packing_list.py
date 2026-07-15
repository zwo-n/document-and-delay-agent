"""
generated/packing_list.docx 를 다시 열어, 표(doc.tables[0], 9행 x 7열) 안의
각 값 셀이 실제로 채워졌는지 / placeholder가 남았는지를 셀 단위로 확인한다.

_verify_all_35_tables.py와 동일한 방식(raw dump는 JSON 파일로만 저장하고
터미널에는 요약만 출력)을 packing_list(표 1개, 값 슬롯 9개)에 맞게 축소한
버전이다.
"""

import json
import sys

sys.path.insert(0, "bedrock")

import docx  # noqa: E402
from document_fillers._docx_utils import DEFAULT_PLACEHOLDER_PATTERNS, format_value  # noqa: E402
import re  # noqa: E402

GENERATED_PATH = "generated/packing_list.docx"
MOCK_VALUES_PATH = "mock_data/packing_list_sample_values.json"
DUMP_PATH = "generated/packing_list_verification.json"

_COMPILED_PATTERNS = [re.compile(p) for p in DEFAULT_PLACEHOLDER_PATTERNS]


def _scan_placeholders(text: str):
    found = []
    for pattern in _COMPILED_PATTERNS:
        found.extend(m.group(0) for m in pattern.finditer(text))
    return found


def main() -> None:
    doc = docx.Document(GENERATED_PATH)
    table = doc.tables[0]
    rows = table.rows

    with open(MOCK_VALUES_PATH, "r", encoding="utf-8") as f:
        values = json.load(f)

    # (label, cell_text, expected_value_str) 슬롯 목록. row8 col0-3(빈 여백 칸)은
    # 애초에 값이 없는 서식상 의도된 빈 칸이라 검증 대상에서 제외한다.
    slots = [
        ("row0.seller", rows[0].cells[0].text, format_value(values.get("seller"))),
        ("row0.invoice_info", rows[0].cells[3].text, format_value(values.get("invoice_info"))),
        ("row1.consignee", rows[1].cells[0].text, format_value(values.get("consignee"))),
        ("row1.buyer", rows[1].cells[3].text, format_value(values.get("buyer"))),
        ("row2.other_references", rows[2].cells[3].text, format_value(values.get("other_references"))),
        ("row3.departure_date", rows[3].cells[0].text, format_value(values.get("departure_date"))),
        ("row4.vessel_flight_from", rows[4].cells[0].text, format_value(values.get("vessel_flight"))),
        ("row5.destination", rows[5].cells[0].text, format_value(values.get("destination"))),
        ("row8.signature", rows[8].cells[4].text, format_value(values.get("signature"))),
    ]

    packing_details_text = rows[7].cells[0].text
    packing_details = values.get("packing_details") or []

    results = []
    filled_count = 0
    for label, cell_text, expected in slots:
        is_placeholder_only = bool(expected) and expected not in cell_text
        filled = bool(expected) and expected in cell_text
        if filled:
            filled_count += 1
        results.append(
            {
                "slot": label,
                "expected_present": bool(expected),
                "filled": filled,
                "placeholders_remaining": _scan_placeholders(cell_text),
                "cell_text": cell_text,
            }
        )

    # packing_details(반복 필드)는 항목별로 6개 값이 모두 들어갔는지 확인한다.
    detail_results = []
    detail_filled = 0
    for i, detail in enumerate(packing_details):
        expected_fields = [
            format_value(detail.get("shipping_marks")),
            format_value(detail.get("package_info")),
            format_value(detail.get("goods_description")),
            format_value(detail.get("quantity_or_net_weight")),
            format_value(detail.get("gross_weight")),
            format_value(detail.get("measurement")),
        ]
        missing = [v for v in expected_fields if v and v not in packing_details_text]
        if not missing:
            detail_filled += 1
        detail_results.append({"index": i, "missing_fields": missing})

    total_slots = len(slots) + len(packing_details)
    total_filled = filled_count + detail_filled

    dump = {
        "table_rows": len(rows),
        "table_cols": len(table.columns),
        "scalar_slots": results,
        "packing_details_cell_text": packing_details_text,
        "packing_details_results": detail_results,
        "skipped_cells": [
            {
                "cell": "row8.cols0-3 (gridSpan4)",
                "reason": "원본 문서 자체에 라벨/값 없이 비어있는 서식상 의도된 여백 칸. "
                "templates/packing_list_template.json 에도 대응 필드가 없음.",
            }
        ],
    }
    with open(DUMP_PATH, "w", encoding="utf-8") as f:
        json.dump(dump, f, ensure_ascii=False, indent=2)

    print(f"table_count=1 (rows={len(rows)}, cols={len(table.columns)})")
    print(f"total_value_slots={total_slots} filled={total_filled}")
    print(f"scalar_slots_filled={filled_count}/{len(slots)}")
    print(f"packing_details_rows_filled={detail_filled}/{len(packing_details)}")
    print("---- scalar slot detail ----")
    for r in results:
        print(r["slot"], "filled=" + str(r["filled"]), "placeholders=" + str(len(r["placeholders_remaining"])))
    print("---- packing_details detail ----")
    for r in detail_results:
        print("detail#" + str(r["index"]), "missing_fields=" + str(r["missing_fields"]))
    print("skipped_cells: row8.cols0-3 (gridSpan4) - 서식상 의도된 빈 여백 칸, 대응 필드 없음")
    print(f"raw dump saved to {DUMP_PATH}")


if __name__ == "__main__":
    main()
