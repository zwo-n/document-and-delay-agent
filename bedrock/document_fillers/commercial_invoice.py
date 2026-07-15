"""
"최종본 생성용 문서/상업송장.docx" (Commercial Invoice) 서식에 값을 채워 넣는 filler.

templates/commercial_invoice_template.json 의 field_key 구조를 따르는 values(dict)를
받아, 해당 레이아웃 기준 docx(python-docx Document 인스턴스)를 in-place로 수정한다.

=== 참고 문서 구조 (python-docx로 직접 열어 확인) ===
표가 1개 있고, 총 9개 행(<w:tr>)으로 구성된다. 왼쪽 열은 세로로 병합(vMerge)된
라벨 셀(①Seller, ②Consignee 등)이고, 오른쪽 열도 마찬가지로 세로 병합된 라벨
셀(⑦Invoice No. and date 등)이다. 8번째 행(인덱스 7)은 품목(goods) 표의 헤더로,
"Shipping Marks / No.&kind of packages / Goods description / Quantity /
Unit price / Amount" 6개 라벨이 tab으로 구분되어 하나의 셀(3개 그리드 컬럼에
걸쳐 gridSpan=3으로 병합)에 들어있다.

=== simplified_export_declaration과의 차이 (스코프에 영향을 주는 두 가지) ===
1. 라벨 셀에 값을 넣을 빈 문단이 준비되어 있지 않다 (간이수출신고서는 라벨
   문단 다음에 빈 문단이 있어 거기에 값을 바로 썼다). 이 서식은 라벨 하나만
   있는 문단뿐이라, 라벨은 그대로 두고 그 아래에 값 전용 문단을 새로 추가한다
   (append_text_paragraph). 그 결과 완성된 문서는 "①Seller"와 값이 같은 셀
   안에서 줄바꿈으로 분리된 두 줄로 보인다.
2. 품목 표에 데이터를 넣을 행이 헤더 행 하나뿐이라, 품목(goods_details) 개수만큼
   헤더 행과 동일한 셀 구조(gridSpan=3)의 행을 복제해서 추가한다
   (clone_table_row). 헤더가 tab으로 6개 라벨을 나열하는 방식과 동일하게,
   데이터도 tab으로 구분한 한 줄로 채운다 (그리드가 실제로 6개 컬럼으로
   나뉘어 있지 않아, 열 단위 정렬까지는 재현하지 못하는 한계가 있다).

=== 스코프 제한 ===
- goods_details가 여러 건이면 그만큼 행이 늘어나지만, 표 전체 높이가 늘어나는
  것 외의 페이지 나눔/서식 조정은 하지 않는다.
- "Signed by" 아래에는 순번 표시로 추정되는 문단이 원래 있었으나(원 안에 숫자가
  들어간 기호를 표시하려다 'Microsoft Yi Baiti' 폰트의 이(彝) 문자 코드포인트로
  깨져 저장된 것으로 보임), 실제 정보가 없고 폰트가 없는 환경에서 깨져 보일
  위험이 있어 remove_paragraph()로 제거한다.
"""

from __future__ import annotations

from typing import Any, Dict, List

from ._docx_utils import (
    append_text_paragraph,
    clear_row_text,
    clone_table_row,
    format_value,
    remove_paragraph,
    set_paragraph_text,
)

# 품목 표 헤더 행의 인덱스 (참고 문서 기준 table.rows[7]).
_GOODS_HEADER_ROW_INDEX = 7


def _get(values: Dict[str, Any], key: str) -> str:
    return format_value(values.get(key))


def _get_items(values: Dict[str, Any]) -> List[Dict[str, Any]]:
    items = values.get("goods_details") or []
    return items if isinstance(items, list) else []


def fill(doc, values: Dict[str, Any]) -> None:
    """상업송장.docx (python-docx Document) 를 values로 채운다 (in-place)."""

    tables = doc.tables
    if not tables:
        raise ValueError(
            "표를 찾을 수 없습니다. 참고 문서(상업송장.docx)가 변경되었을 수 있습니다."
        )

    table = tables[0]
    if len(table.rows) < 9:
        raise ValueError(
            "예상한 행 구조(최소 9행)를 찾을 수 없습니다. "
            "참고 문서(상업송장.docx)가 변경되었을 수 있습니다."
        )

    # --- 라벨 셀 아래에 값 문단을 추가한다 (라벨 자체는 지우지 않고 보존) ---
    append_text_paragraph(table.rows[0].cells[0], _get(values, "seller"))  # ①Seller
    append_text_paragraph(table.rows[0].cells[1], _get(values, "invoice_info"))  # ⑦Invoice No. and date
    append_text_paragraph(table.rows[1].cells[1], _get(values, "lc_info"))  # ⑧L/C No. and date
    append_text_paragraph(table.rows[2].cells[0], _get(values, "consignee"))  # ②Consignee
    append_text_paragraph(table.rows[2].cells[1], _get(values, "buyer"))  # ⑨Buyer(if other than consignee)
    append_text_paragraph(table.rows[3].cells[1], _get(values, "other_references"))  # Other references
    append_text_paragraph(table.rows[4].cells[0], _get(values, "departure_date"))  # ③Departure date

    # ④Vessel/flight \t ⑤From: 한 셀에 라벨 두 개가 탭으로 나열되어 있어,
    # 값도 같은 구조(탭 구분)로 한 줄에 채운다.
    append_text_paragraph(
        table.rows[5].cells[0],
        f"{_get(values, 'vessel_flight')}\t{_get(values, 'departure_place')}",
    )
    append_text_paragraph(table.rows[5].cells[1], _get(values, "terms"))  # Terms of delivery and payment
    append_text_paragraph(table.rows[6].cells[0], _get(values, "destination"))  # ⑥To

    # --- Signed by 행을 먼저 붙잡아 둔다. ---
    # 품목 표에 새 행을 삽입하면 그 뒤에 있던 "Signed by" 행의 인덱스(원래 8)가
    # 뒤로 밀린다. 인덱스로 다시 찾으면(예: table.rows[8]) 삽입한 품목 행 중
    # 하나를 가리키게 되므로, 삽입 전에 _Row 객체 참조를 미리 얻어둔다.
    signed_by_row = table.rows[_GOODS_HEADER_ROW_INDEX + 1]

    # --- 품목 표: 헤더 행만 있고 데이터 행이 없어, 품목 개수만큼 행을 복제해 추가한다. ---
    header_row = table.rows[_GOODS_HEADER_ROW_INDEX]
    previous_row = header_row
    for item in _get_items(values):
        new_row = clone_table_row(table, previous_row)
        clear_row_text(new_row)
        line = "\t".join(
            [
                format_value(item.get("shipping_marks")),
                format_value(item.get("package_info")),
                format_value(item.get("description")),
                format_value(item.get("quantity")),
                format_value(item.get("unit_price")),
                format_value(item.get("amount")),
            ]
        )
        set_paragraph_text(new_row.cells[0].paragraphs[0], line)
        previous_row = new_row

    # --- Signed by: 깨진 순번 기호 문단을 제거하고, 라벨 다음에 서명 문단을 추가 ---
    signed_by_cell = signed_by_row.cells[2]
    for paragraph in list(signed_by_cell.paragraphs):
        if paragraph.text.strip() and paragraph.text.strip() != "Signed by":
            remove_paragraph(paragraph)
    append_text_paragraph(signed_by_cell, _get(values, "signature"))
