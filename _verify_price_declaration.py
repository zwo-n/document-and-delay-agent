"""
generated/price_declaration.docx 를 다시 열어, 표0(16행 x 3열, "가격신고서(A)")
안의 값 슬롯이 실제로 채워졌는지 / placeholder가 남았는지를 셀/문단 단위로
확인한다. 나머지 표1~7은 이번 filler 구현 범위 밖(템플릿에 대응 필드 없음)이라
검증 대상에서 제외하고 그 사실을 skipped_tables로 명시한다.

_verify_all_35_tables.py와 동일한 방식(raw dump는 JSON 파일로만 저장하고
터미널에는 요약만 출력)을 price_declaration에 맞게 축소한 버전이다.
"""

import json
import re
import sys

sys.path.insert(0, "bedrock")

import docx  # noqa: E402
from document_fillers._docx_utils import DEFAULT_PLACEHOLDER_PATTERNS, format_value  # noqa: E402

GENERATED_PATH = "generated/price_declaration.docx"
MOCK_VALUES_PATH = "mock_data/price_declaration_sample_values.json"
DUMP_PATH = "generated/price_declaration_verification.json"

_COMPILED_PATTERNS = [re.compile(p) for p in DEFAULT_PLACEHOLDER_PATTERNS]


def _scan_placeholders(text: str):
    found = []
    for pattern in _COMPILED_PATTERNS:
        found.extend(m.group(0) for m in pattern.finditer(text))
    return found


def main() -> None:
    doc = docx.Document(GENERATED_PATH)
    total_tables = len(doc.tables)
    table0 = doc.tables[0]
    rows = table0.rows

    with open(MOCK_VALUES_PATH, "r", encoding="utf-8") as f:
        values = json.load(f)

    special = (values.get("special_relationship_info") or [{}])[0]
    restriction = (values.get("restrictions") or [{}])[0]

    slots = [
        ("row3.col0.taxpayer_info", rows[3].cells[0].text, format_value(values.get("taxpayer_info"))),
        (
            "row3.col1.import_declaration_number",
            rows[3].cells[1].text,
            format_value(values.get("import_declaration_number")),
        ),
        ("row5.col0.seller_info", rows[5].cells[0].text, format_value(values.get("seller_info"))),
        ("row7.col0.buyer_info", rows[7].cells[0].text, format_value(values.get("buyer_info"))),
        ("row9.col0.invoice_info", rows[9].cells[0].text, format_value(values.get("invoice_info"))),
        ("row11.col0.contract_info", rows[11].cells[0].text, format_value(values.get("contract_info"))),
        (
            "row13.col0.purchase_order_info",
            rows[13].cells[0].text,
            format_value(values.get("purchase_order_info")),
        ),
        (
            "row14.col2.has_special_relationship",
            rows[14].cells[2].text,
            format_value(special.get("has_special_relationship")),
        ),
        ("row14.col2.relationship_type", rows[14].cells[2].text, format_value(special.get("relationship_type"))),
        ("row14.col2.price_influence", rows[14].cells[2].text, format_value(special.get("price_influence"))),
        (
            "row15.col2.has_restrictions",
            rows[15].cells[2].text,
            format_value(restriction.get("has_restrictions")),
        ),
        (
            "row15.col2.has_price_conditions",
            rows[15].cells[2].text,
            format_value(restriction.get("has_price_conditions")),
        ),
    ]

    results = []
    filled_count = 0
    optional_empty_count = 0
    for label, cell_text, expected in slots:
        if not expected:
            optional_empty_count += 1
            filled = None
        else:
            filled = expected in cell_text
            if filled:
                filled_count += 1
        results.append(
            {
                "slot": label,
                "expected_value": expected,
                "filled": filled,
                "placeholders_remaining": _scan_placeholders(cell_text),
                "cell_text": cell_text,
            }
        )

    required_slots = [r for r in results if r["expected_value"]]

    dump = {
        "total_tables_in_doc": total_tables,
        "table_used": {"index": 0, "rows": len(rows), "cols": len(table0.columns)},
        "slots": results,
        "skipped_tables": [
            {
                "indices": list(range(1, total_tables)),
                "reason": "templates/price_declaration_template.json 에 대응 필드가 없는 표"
                "(연락처/잠정가격신고, 가격신고 상세 산출근거, 가격신고서(B) 및 그 연락처, "
                "제2~6방법 계산근거). 이번 filler 구현 범위 밖.",
            }
        ],
        "skipped_cells": [
            {
                "cell": "row7.col0 (buyer_info)",
                "reason": "mock 값이 빈 문자열(구매자=수하인과 동일 케이스로 설정). "
                "필드 자체는 정상적으로 매핑되어 있으나 이번 mock 데이터에서 값이 없어 미채움.",
            }
        ],
    }
    with open(DUMP_PATH, "w", encoding="utf-8") as f:
        json.dump(dump, f, ensure_ascii=False, indent=2)

    with_placeholder = [r for r in results if r["placeholders_remaining"]]

    print(f"total_tables_in_doc={total_tables} (used=1, skipped={total_tables - 1})")
    print(f"table0 rows={len(rows)} cols={len(table0.columns)}")
    print(f"required_value_slots={len(required_slots)} filled={filled_count}")
    print(f"optional_empty_slots(no expected value in mock)={optional_empty_count}")
    print(f"placeholder_remaining_count={len(with_placeholder)}")
    print("---- slot detail (slot filled placeholder_count) ----")
    for r in results:
        status = "N/A(optional-empty)" if r["filled"] is None else str(r["filled"])
        print(r["slot"], "filled=" + status, "placeholders=" + str(len(r["placeholders_remaining"])))
    print(f"raw dump saved to {DUMP_PATH}")


if __name__ == "__main__":
    main()
