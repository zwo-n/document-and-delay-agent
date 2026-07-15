"""
generated/bill_of_lading.docx 를 다시 열어, 표0(12행 x 12그리드컬럼, 선하증권
단일 표) 안의 값 슬롯이 실제로 채워졌는지 / placeholder가 남았는지 및
원본 예시 텍스트(anchor)가 잔존하는지를 셀/문단 단위로 확인한다.

이 문서는 다른 참고 문서들과 달리 X/9 placeholder가 아니라 "예시 값
문자열"(ABC TRADING CO. LTD., WONIS JIN 등)을 anchor로 썼기 때문에,
clear_placeholder_patterns()가 잡지 못하는 잔존 anchor 텍스트를 별도로
검사한다.
"""

import json
import re
import sys

sys.path.insert(0, "bedrock")

import docx  # noqa: E402
from document_fillers._docx_utils import DEFAULT_PLACEHOLDER_PATTERNS, format_value  # noqa: E402

GENERATED_PATH = "generated/bill_of_lading.docx"
MOCK_VALUES_PATH = "mock_data/bill_of_lading_sample_values.json"
DUMP_PATH = "generated/bill_of_lading_verification.json"

_COMPILED_PATTERNS = [re.compile(p) for p in DEFAULT_PLACEHOLDER_PATTERNS]

# fill()이 anchor로 사용한 원본 예시 텍스트 목록. 값이 제공된 필드에서는
# 이 anchor가 더 이상 문서에 남아있으면 안 된다(치환 실패를 뜻함).
_SAMPLE_ANCHORS = {
    "shipper_exporter": "ABC TRADING CO. LTD.",
    "consignee": "TO ORDER OF XYZ BANK",
    "notify_party": "ABC IMPORT CORP.",
    "bl_number": "; But 1004",
    "place_of_receipt_sample": "BUSAN, KOREA\nBOSTON",
    "vessel_name": "WONIS JIN",
    "voyage_number": "1234E",
    "container_number": "ISCU1104",
    "package_details": "1 CNTR",
    "goods_description": "LIGHT BULBS",
    "gross_weight": "4,631 KGS",
    "measurement": "58,000 CBM",
    "issue_details": "May 21, 2007, Seoul",
}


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

    cargo = (values.get("cargo_details") or [{}])[0]

    slots = [
        ("row0.col0.shipper_exporter", rows[0].cells[0].text, format_value(values.get("shipper_exporter")), "ABC TRADING CO. LTD."),
        ("row1.col0.consignee", rows[1].cells[0].text, format_value(values.get("consignee")), "TO ORDER OF XYZ BANK"),
        ("row2.col0.notify_party", rows[2].cells[0].text, format_value(values.get("notify_party")), "ABC IMPORT CORP."),
        ("row0.col4.bl_number", rows[0].cells[4].text, format_value(values.get("bl_number")), "; But 1004"),
        ("row3.col1.place_of_receipt", rows[3].cells[1].text, format_value(values.get("place_of_receipt")), None),
        ("row4.col0.vessel_name", rows[4].cells[0].text, format_value(values.get("vessel_name")), "WONIS JIN"),
        ("row4.col1.voyage_number", rows[4].cells[1].text, format_value(values.get("voyage_number")), "1234E"),
        ("row5.col0.ports", rows[5].cells[0].text, "BUSAN, KOREA LOS ANGELES, USA LOS ANGELES, USA LOS ANGELES, USA", None),
        ("row7.col0.container_number", rows[7].cells[0].text, format_value(cargo.get("container_number")), "ISCU1104"),
        ("row7.col2.package_details", rows[7].cells[2].text, format_value(cargo.get("package_details")), "1 CNTR"),
        ("row7.col6.goods_description", rows[7].cells[6].text, format_value(cargo.get("goods_description")).split("\n")[0], "LIGHT BULBS"),
        ("row7.col8.gross_weight", rows[7].cells[8].text, format_value(cargo.get("gross_weight")), "4,631 KGS"),
        ("row7.col10.measurement", rows[7].cells[10].text, format_value(cargo.get("measurement")), "58,000 CBM"),
        ("row9.col5.issue_details", rows[9].cells[5].text, format_value(values.get("issue_details")), "May 21, 2007, Seoul"),
        ("row3.col0.pre_carriage", rows[3].cells[0].text, format_value(values.get("pre_carriage")), None),
        ("row4.col4.vessel_flag", rows[4].cells[4].text, format_value(values.get("vessel_flag")), None),
        ("row8.col0.freight_charges", rows[8].cells[0].text, format_value(values.get("freight_charges")), None),
        ("row10.col1.original_bl_count", rows[10].cells[1].text, format_value(values.get("original_bl_count")), None),
    ]

    results = []
    filled_count = 0
    anchor_leftover_count = 0
    for label, cell_text, expected, anchor in slots:
        if not expected:
            filled = None
        else:
            filled = expected in cell_text
            if filled:
                filled_count += 1
        anchor_leftover = bool(anchor) and bool(expected) and anchor in cell_text
        if anchor_leftover:
            anchor_leftover_count += 1
        results.append(
            {
                "slot": label,
                "expected_value": expected,
                "filled": filled,
                "anchor": anchor,
                "anchor_leftover": anchor_leftover,
                "placeholders_remaining": _scan_placeholders(cell_text),
            }
        )

    required_slots = [r for r in results if r["expected_value"]]
    with_placeholder = [r for r in results if r["placeholders_remaining"]]

    dump = {
        "total_tables_in_doc": total_tables,
        "table_used": {"index": 0, "rows": len(rows), "cols": len(table.columns)},
        "slots": results,
        "skipped_cells": [
            {
                "cell": "row8.col11 (Collect/Prepaid checkbox image cell)",
                "reason": "templates/bill_of_lading_template.json 에 Prepaid/Collect 선택을 "
                "표현할 필드가 없음. 셀에 <w:drawing> 도형이 있어 값을 넣으려면 "
                "insert_paragraph_before()로 별도 문단을 분리해야 하나, 대응 필드 부재로 스킵.",
            },
            {
                "cell": "row0/row2 textbox '22-1' (서식 규격 번호)",
                "reason": "<w:txbxContent> 안의 순수 텍스트박스로 표가 아니며 "
                "템플릿에 대응 필드가 없는 고정 양식 코드. 건드리지 않음.",
            },
        ],
    }
    with open(DUMP_PATH, "w", encoding="utf-8") as f:
        json.dump(dump, f, ensure_ascii=False, indent=2)

    print(f"total_tables_in_doc={total_tables} (used=1)")
    print(f"table0 rows={len(rows)} cols={len(table.columns)}")
    print(f"required_value_slots={len(required_slots)} filled={filled_count}")
    print(f"anchor_leftover_count={anchor_leftover_count}")
    print(f"placeholder_remaining_count={len(with_placeholder)}")
    print("---- slot detail ----")
    for r in results:
        status = "N/A(optional-empty)" if r["filled"] is None else str(r["filled"])
        print(
            r["slot"],
            "filled=" + status,
            "anchor_leftover=" + str(r["anchor_leftover"]),
            "placeholders=" + str(len(r["placeholders_remaining"])),
        )
    for c in dump["skipped_cells"]:
        print("skipped:", c["cell"], "-", c["reason"])
    print(f"raw dump saved to {DUMP_PATH}")


if __name__ == "__main__":
    main()
