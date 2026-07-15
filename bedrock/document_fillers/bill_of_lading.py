"""
"최종본 생성용 문서/선하증권(Bill of Lading).docx" 서식에 값을 채워 넣는
filler.

templates/bill_of_lading_template.json 의 field_key 구조를 따르는
values(dict)를 받아, 해당 레이아웃 기준 docx(python-docx Document 인스턴스)를
in-place로 수정한다.

=== 이 문서만의 특이한 스코프: "빈 서식"이 아니라 "예시가 채워진 샘플 문서" ===
다른 참고 문서들(간이수출신고서, 가격신고서 등)은 XXXXXXXX/999999/YYYY/MM/DD
같은 미채움 placeholder를 남겨둔 "빈 서식"이었지만, 이 참고 문서는 애초에
실제 값처럼 보이는 예시 데이터(ABC TRADING CO. LTD., WONIS JIN, TO ORDER OF
XYZ BANK 등)가 이미 채워져 있는 "샘플로 작성된 선하증권"이다
(scan_placeholder_patterns() 결과 0건, 즉 X/9 반복 패턴은 전혀 없다). 따라서
이 filler는 X-placeholder를 값으로 바꾸는 대신, 원본에 있는 그 예시 값
문자열 자체를 "치환 대상 anchor 문자열"로 취급해 replace_in_paragraph()로
교체한다(간이수출신고서가 "XXXXXXXX"를 anchor로 쓴 것과 원리는 같고, anchor가
X 반복이 아니라 실제 예시 텍스트라는 점만 다르다). 참고 문서 파일이 바뀌면
이 anchor 상수들도 다시 확인해서 갱신해야 한다.

라벨만 있고 예시 값이 전혀 없는 셀(Pre-Carrage by, Flag, Freight and Charges,
No. of original B/L)은 라벨 문단 뒤에 새 문단을 추가하는 방식(국내제조
(포괄)확인서 filler와 동일한 패턴)을 쓴다.

=== 체크리스트 확인 결과 (분석 단계에서 원본 XML로 직접 확인) ===
a) 도형/텍스트박스 안 표 여부: document.xml의 <w:tbl> 재귀 전체 개수(1)와
   doc.tables 개수(1)가 정확히 일치한다. <w:txbxContent>는 2개 있지만 둘 다
   표가 아니라 페이지 구석의 "22-1"(서식 규격 번호) 텍스트박스이고 값을 채울
   필드가 아니므로 fill()에서 건드리지 않는다.
b) 반복 표(사본/영문판) 여부: 표가 1개뿐이라 사본 자체가 없다. 다만 화물
   상세(cargo_details) 데이터 행이 표 안에 1행(row7)만 미리 그려져 있어,
   values["cargo_details"]의 첫 번째 원소만 반영한다(간이수출신고서의
   items 배열과 동일한 서식 제약).
c) X/9 반복 placeholder 여부: 0건(위에서 설명한 대로 이 문서는 애초에
   예시 텍스트로 채워져 있다). 대신 그 예시 텍스트를 anchor로 삼아
   replace_in_paragraph로 치환한다.
d) 이미지/그림 여부: row8 col11("Collect", 운임 Collect/Prepaid 선택
   체크박스)의 문단에 <w:drawing>/<w:pict> 도형과 텍스트 run "Collect"가
   공존한다. 하지만 templates/bill_of_lading_template.json에는 Prepaid/
   Collect 선택을 표현할 필드가 없어(freight_charges는 운임 조건 전체를
   표현하는 별개의 자유서술 필드), 이번 구현에서는 이 셀 자체를 채우지
   않는다(구조상 스킵). 만약 향후 이 체크박스에 대응하는 필드가 추가된다면,
   이 문단은 절대 set_paragraph_text로 직접 덮어쓰면 안 되고(도형이 삭제될
   위험) insert_paragraph_before()로 새 문단을 만들어 그 안에 값을 써야
   한다(_run_has_graphic으로 이미 확인됨).
e) clear_placeholder_patterns/set_paragraph_text/replace_in_paragraph는
   전부 _docx_utils에서 그대로 가져와 재사용했다.

=== 표0 좌표 및 anchor 매핑 (python-docx row/col index, 12행 x 12그리드컬럼) ===
- row0 col0 para0: "① Shipper/Exporter\\nABC TRADING CO. LTD.\\n1. PIL-DONG,
  JUNG-KU, SEOUL, KOREA" -> anchor "ABC TRADING CO. LTD.\\n1. PIL-DONG,
  JUNG-KU, SEOUL, KOREA" 를 shipper_exporter 값으로 교체.
- row1 col0 para0: anchor "TO ORDER OF XYZ BANK" -> consignee.
- row2 col0 para0: anchor "ABC IMPORT CORP.\\nP.O.BOX 1, BOSTON, USA" ->
  notify_party.
- row0 col4 para0: "⑪ B/L No. ; But 1004" -> anchor "; But 1004" 를
  ": " + bl_number 로 교체.
- row3 col0 para0: "Pre-Carrage by" (예시 값 없음) -> pre_carriage 값이
  있으면 새 문단 추가.
- row3 col1 para0: anchor "BUSAN, KOREA" -> place_of_receipt.
- row4 col0 para0: anchor "WONIS JIN" -> vessel_name.
- row4 col1 para0: anchor "1234E" -> voyage_number.
- row4 col4 para0: "⑫ Flag" (예시 값 없음) -> vessel_flag 값이 있으면 새
  문단 추가.
- row5 col0 para1: "BUSAN, KOREA BOSTON, USA BOSTON, USA BOSTON, USA" 전체를
  loading_port/discharge_port/delivery_place/final_destination 4개 값을
  공백으로 이어붙인 문자열로 교체(원본이 4개 항목을 구분자 없이 한 줄에
  나열하는 구조라 그대로 따른다).
- row7 col0 (cargo_details[0]): para0 anchor "ISCU1104" -> container_number,
  para1(원본에 빈 문단)에 seal_number를 채운다.
- row7 col2: anchor "1 CNTR" -> package_details.
- row7 col6: 문단 2개(para0="LIGHT BULBS", para1="(64,000 PCS)")를
  goods_description 값을 "\\n" 기준으로 나눠 각각 교체.
- row7 col8: anchor "4,631 KGS" -> gross_weight.
- row7 col10: anchor "58,000 CBM"(para0) -> measurement.
- row8 col0 para0: "⑱ Freight and Charges" (예시 값 없음) -> freight_charges
  값이 있으면 새 문단 추가.
- row9 col5 (issue_details): 문단 1개에 "Place and Date of Issue\\nMay 21,
  2007, Seoul\\nSignature" 세 줄이 모두 들어있다(라벨 두 줄 + 예시 값 한 줄이
  전부 같은 문단, 줄바꿈으로만 구분). anchor "May 21, 2007, Seoul"만
  replace_in_paragraph로 issue_details 값으로 치환하고, 앞뒤 라벨 줄은
  건드리지 않는다.
- row10 col1 para0: "No. of original B/L" (예시 값 없음) -> original_bl_count
  값이 있으면 새 문단 추가.
"""

from __future__ import annotations

from typing import Any, Dict, List

from ._docx_utils import format_value, replace_in_paragraph, set_paragraph_text


def _get(values: Dict[str, Any], key: str) -> str:
    return format_value(values.get(key))


def _get_first_cargo(values: Dict[str, Any]) -> Dict[str, Any]:
    cargo_details = values.get("cargo_details") or []
    if isinstance(cargo_details, list) and cargo_details:
        return cargo_details[0]
    return {}


def _replace_anchor(paragraph, old: str, new: str) -> None:
    """new가 비어 있지 않을 때만 anchor 문자열(old)을 new로 치환한다.

    new가 빈 문자열이면 원본 예시 값을 그대로 남겨두지 않고 아무 것도 하지
    않는다(이 필드는 이번 mock 데이터에 값이 없다는 뜻이며, 원본 예시 텍스트를
    지워서 빈 칸으로 만드는 것보다 값이 없을 때는 손대지 않는 편이 더
    안전하다고 판단했다. 어차피 clear_placeholder_patterns는 X/9 패턴만
    정리하므로 이 문서의 예시 텍스트에는 영향을 주지 않는다).
    """

    if not new:
        return
    replace_in_paragraph(paragraph, old, new)


def _append_paragraph(cell, text: str) -> None:
    """cell 끝에 새 문단을 추가해 text를 담는다 (라벨 전용 셀, 예시 값이
    없는 필드에 사용). text가 비어 있으면 아무 것도 하지 않는다.
    """

    if not text:
        return
    cell.add_paragraph(text)


def fill(doc, values: Dict[str, Any]) -> None:
    """선하증권(Bill of Lading).docx (python-docx Document) 를 values로
    채운다 (in-place). 이 문서는 표가 1개뿐이라 표 전체를 그대로 사용한다.
    """

    if len(doc.tables) < 1:
        raise ValueError(
            "예상한 표 구조(최소 1개 표)를 찾을 수 없습니다. "
            "참고 문서(선하증권(Bill of Lading).docx)가 변경되었을 수 있습니다."
        )

    table = doc.tables[0]
    if len(table.rows) < 12 or len(table.columns) < 12:
        raise ValueError(
            "표0의 예상 구조(최소 12행 x 12열)를 찾을 수 없습니다. "
            "참고 문서(선하증권(Bill of Lading).docx)가 변경되었을 수 있습니다."
        )

    rows = table.rows
    cargo = _get_first_cargo(values)

    # --- Shipper/Exporter, Consignee, Notify Party ---
    _replace_anchor(
        rows[0].cells[0].paragraphs[0],
        "ABC TRADING CO. LTD.\n1. PIL-DONG, JUNG-KU, SEOUL, KOREA",
        _get(values, "shipper_exporter"),
    )
    _replace_anchor(rows[1].cells[0].paragraphs[0], "TO ORDER OF XYZ BANK", _get(values, "consignee"))
    _replace_anchor(
        rows[2].cells[0].paragraphs[0],
        "ABC IMPORT CORP.\nP.O.BOX 1, BOSTON, USA",
        _get(values, "notify_party"),
    )

    # --- B/L No. ---
    bl_number = _get(values, "bl_number")
    if bl_number:
        replace_in_paragraph(rows[0].cells[4].paragraphs[0], "; But 1004", ": " + bl_number)

    # --- Pre-Carriage by / Place of Receipt ---
    _append_paragraph(rows[3].cells[0], _get(values, "pre_carriage"))
    _replace_anchor(rows[3].cells[1].paragraphs[0], "BUSAN, KOREA", _get(values, "place_of_receipt"))

    # --- Ocean Vessel / Voyage No. / Flag ---
    _replace_anchor(rows[4].cells[0].paragraphs[0], "WONIS JIN", _get(values, "vessel_name"))
    _replace_anchor(rows[4].cells[1].paragraphs[0], "1234E", _get(values, "voyage_number"))
    _append_paragraph(rows[4].cells[4], _get(values, "vessel_flag"))

    # --- Port of Loading / Port of Discharge / Place of Delivery / Final
    # Destination (한 문단에 공백으로 이어붙인 4개 값) ---
    port_values = [
        _get(values, "loading_port"),
        _get(values, "discharge_port"),
        _get(values, "delivery_place"),
        _get(values, "final_destination"),
    ]
    if any(port_values):
        set_paragraph_text(rows[5].cells[0].paragraphs[1], " ".join(v for v in port_values if v))

    # --- 화물 상세 (cargo_details[0]) ---
    container_number = format_value(cargo.get("container_number"))
    if container_number:
        replace_in_paragraph(rows[7].cells[0].paragraphs[0], "ISCU1104", container_number)

    seal_number = format_value(cargo.get("seal_number"))
    if seal_number:
        set_paragraph_text(rows[7].cells[0].paragraphs[1], seal_number)

    package_details = format_value(cargo.get("package_details"))
    if package_details:
        replace_in_paragraph(rows[7].cells[2].paragraphs[0], "1 CNTR", package_details)

    goods_description = format_value(cargo.get("goods_description"))
    if goods_description:
        lines = goods_description.split("\n")
        goods_cell = rows[7].cells[6]
        if lines:
            set_paragraph_text(goods_cell.paragraphs[0], lines[0])
        if len(lines) > 1 and len(goods_cell.paragraphs) > 1:
            set_paragraph_text(goods_cell.paragraphs[1], lines[1])

    gross_weight = format_value(cargo.get("gross_weight"))
    if gross_weight:
        replace_in_paragraph(rows[7].cells[8].paragraphs[0], "4,631 KGS", gross_weight)

    measurement = format_value(cargo.get("measurement"))
    if measurement:
        replace_in_paragraph(rows[7].cells[10].paragraphs[0], "58,000 CBM", measurement)

    # --- Freight and Charges ---
    _append_paragraph(rows[8].cells[0], _get(values, "freight_charges"))

    # --- Place and Date of Issue (한 문단에 라벨 2줄 + 예시 값 1줄이 전부
    # 들어있으므로, anchor 치환으로 예시 값 줄만 바꾸고 라벨 줄은 보존한다) ---
    issue_details = _get(values, "issue_details")
    if issue_details:
        replace_in_paragraph(rows[9].cells[5].paragraphs[0], "May 21, 2007, Seoul", issue_details)

    # --- No. of original B/L ---
    _append_paragraph(rows[10].cells[1], _get(values, "original_bl_count"))
