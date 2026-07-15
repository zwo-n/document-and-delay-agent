"""
generated/domestic_manufacture_certificate.docx 를 다시 열어, 표0(34행 x
16그리드컬럼, 국내제조(포괄)확인서 단일 표) 안의 값 슬롯이 실제로 채워졌는지
/ placeholder가 남았는지를 셀/문단 단위로 확인한다.

_verify_all_35_tables.py와 동일한 방식(raw dump는 JSON 파일로만 저장하고
터미널에는 요약만 출력)을 domestic_manufacture_certificate에 맞게 축소한
버전이다.
"""

import json
import re
import sys

sys.path.insert(0, "bedrock")

import docx  # noqa: E402
from document_fillers._docx_utils import DEFAULT_PLACEHOLDER_PATTERNS, format_value  # noqa: E402

GENERATED_PATH = "generated/domestic_manufacture_certificate.docx"
MOCK_VALUES_PATH = "mock_data/domestic_manufacture_certificate_sample_values.json"
DUMP_PATH = "generated/domestic_manufacture_certificate_verification.json"

_COMPILED_PATTERNS = [re.compile(p) for p in DEFAULT_PLACEHOLDER_PATTERNS]


def _scan_placeholders(text: str):
    found = []
    for pattern in _COMPILED_PATTERNS:
        found.extend(m.group(0) for m in pattern.finditer(text))
    return found


def main() -> None:
    doc = docx.Document(GENERATED_PATH)
    total_tables = len(doc.tables)
    table = doc.tables[0]
    rows = table.rows

    with open(MOCK_VALUES_PATH, "r", encoding="utf-8") as f:
        values = json.load(f)

    supplier = values.get("supplier") or {}
    recipient = values.get("recipient") or {}
    goods_statements = values.get("goods_statements") or []
    material_statements = values.get("material_statements") or []

    slots = [
        ("row3.col0.reference_number", rows[3].cells[0].text, format_value(values.get("reference_number"))),
        ("row4.col5.blanket_period", rows[4].cells[5].text, format_value(values.get("blanket_period"))),
        ("row5.col2.supplier.company_name", rows[5].cells[2].text, format_value(supplier.get("company_name"))),
        (
            "row5.col8.supplier.business_registration_number",
            rows[5].cells[8].text,
            format_value(supplier.get("business_registration_number")),
        ),
        (
            "row6.col2.supplier.representative_name",
            rows[6].cells[2].text,
            format_value(supplier.get("representative_name")),
        ),
        ("row6.col8.supplier.phone_number", rows[6].cells[8].text, format_value(supplier.get("phone_number"))),
        ("row6.col8.supplier.fax_number", rows[6].cells[8].text, format_value(supplier.get("fax_number"))),
        ("row7.col2.supplier.address", rows[7].cells[2].text, format_value(supplier.get("address"))),
        ("row7.col2.supplier.email", rows[7].cells[2].text, format_value(supplier.get("email"))),
        ("row8.col2.recipient.company_name", rows[8].cells[2].text, format_value(recipient.get("company_name"))),
        (
            "row8.col8.recipient.business_registration_number",
            rows[8].cells[8].text,
            format_value(recipient.get("business_registration_number")),
        ),
        (
            "row9.col2.recipient.representative_name",
            rows[9].cells[2].text,
            format_value(recipient.get("representative_name")),
        ),
        ("row9.col8.recipient.phone_number", rows[9].cells[8].text, format_value(recipient.get("phone_number"))),
        ("row9.col8.recipient.fax_number", rows[9].cells[8].text, format_value(recipient.get("fax_number"))),
        ("row10.col2.recipient.address", rows[10].cells[2].text, format_value(recipient.get("address"))),
        ("row10.col2.recipient.email", rows[10].cells[2].text, format_value(recipient.get("email"))),
        ("row23.col0.declarer", rows[23].cells[0].text, format_value(values.get("declarer"))),
        ("row23.col0.title", rows[23].cells[0].text, format_value(values.get("title"))),
        (
            "row23.col0.company_name_address",
            rows[23].cells[0].text,
            format_value(values.get("company_name_address")),
        ),
        ("row23.col0.declaration_date", rows[23].cells[0].text, format_value(values.get("declaration_date"))),
    ]

    results = []
    filled_count = 0
    for label, cell_text, expected in slots:
        filled = bool(expected) and expected in cell_text
        if expected:
            if filled:
                filled_count += 1
        results.append(
            {
                "slot": label,
                "expected_value": expected,
                "filled": filled if expected else None,
                "placeholders_remaining": _scan_placeholders(cell_text),
            }
        )
    required_slots = [r for r in results if r["expected_value"]]

    goods_rows_idx = [13, 14]
    goods_results = []
    goods_filled = 0
    for i, item in enumerate(goods_statements[: len(goods_rows_idx)]):
        row = rows[goods_rows_idx[i]]
        expected_fields = [
            format_value(item.get("serial_number")),
            format_value(item.get("hs_code")),
            format_value(item.get("description_specification")),
            format_value(item.get("quantity_unit")),
            format_value(item.get("value")),
            format_value(item.get("production_process")),
        ]
        row_text = "\n".join(c.text for c in row.cells)
        missing = [v for v in expected_fields if v and v not in row_text]
        if not missing:
            goods_filled += 1
        goods_results.append({"index": i, "row": goods_rows_idx[i], "missing_fields": missing})
    goods_skipped_count = max(0, len(goods_statements) - len(goods_rows_idx))

    material_rows_idx = [17, 18, 19, 20, 21, 22]
    material_results = []
    material_filled = 0
    for i, item in enumerate(material_statements[: len(material_rows_idx)]):
        row = rows[material_rows_idx[i]]
        expected_fields = [
            format_value(item.get("goods_serial_number")),
            format_value(item.get("material_serial_number")),
            format_value(item.get("hs_code")),
            format_value(item.get("is_originating_material")),
            format_value(item.get("description_specification")),
            format_value(item.get("quantity_unit")),
            format_value(item.get("value")),
        ]
        row_text = "\n".join(c.text for c in row.cells)
        missing = [v for v in expected_fields if v and v not in row_text]
        if not missing:
            material_filled += 1
        material_results.append({"index": i, "row": material_rows_idx[i], "missing_fields": missing})
    material_skipped_count = max(0, len(material_statements) - len(material_rows_idx))

    with_placeholder = [r for r in results if r["placeholders_remaining"]]

    dump = {
        "total_tables_in_doc": total_tables,
        "table_used": {"index": 0, "rows": len(rows), "cols": len(table.columns)},
        "scalar_slots": results,
        "goods_statements_results": goods_results,
        "material_statements_results": material_results,
        "skipped_cells": [
            {
                "cell": f"goods_statements[{len(goods_rows_idx)}:] ({goods_skipped_count}건)",
                "reason": "표에 미리 그려진 공급물품 명세 데이터 행이 2행뿐이라 "
                "그 이상의 원소는 반영할 행이 없음.",
            }
            if goods_skipped_count
            else None,
            {
                "cell": f"material_statements[{len(material_rows_idx)}:] ({material_skipped_count}건)",
                "reason": "표에 미리 그려진 재료 명세 데이터 행이 6행뿐이라 "
                "그 이상의 원소는 반영할 행이 없음.",
            }
            if material_skipped_count
            else None,
        ],
    }
    dump["skipped_cells"] = [c for c in dump["skipped_cells"] if c]

    with open(DUMP_PATH, "w", encoding="utf-8") as f:
        json.dump(dump, f, ensure_ascii=False, indent=2)

    print(f"total_tables_in_doc={total_tables} (used=1)")
    print(f"table0 rows={len(rows)} cols={len(table.columns)}")
    print(f"scalar_required_slots={len(required_slots)} filled={filled_count}")
    print(f"goods_statements: provided={len(goods_statements)} rows_available={len(goods_rows_idx)} filled={goods_filled} skipped={goods_skipped_count}")
    print(f"material_statements: provided={len(material_statements)} rows_available={len(material_rows_idx)} filled={material_filled} skipped={material_skipped_count}")
    print(f"placeholder_remaining_count={len(with_placeholder)}")
    print("---- scalar slot detail ----")
    for r in results:
        status = "N/A(optional-empty)" if r["filled"] is None else str(r["filled"])
        print(r["slot"], "filled=" + status, "placeholders=" + str(len(r["placeholders_remaining"])))
    print("---- goods_statements detail ----")
    for r in goods_results:
        print(f"goods#{r['index']} (row{r['row']})", "missing_fields=" + str(r["missing_fields"]))
    print("---- material_statements detail ----")
    for r in material_results:
        print(f"material#{r['index']} (row{r['row']})", "missing_fields=" + str(r["missing_fields"]))
    for c in dump["skipped_cells"]:
        print("skipped:", c["cell"], "-", c["reason"])
    print(f"raw dump saved to {DUMP_PATH}")


if __name__ == "__main__":
    main()
