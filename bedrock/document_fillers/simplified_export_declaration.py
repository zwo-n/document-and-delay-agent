"""
"최종본 생성용 문서/간이수출신고서.docx" 서식에 값을 채워 넣는 filler.

templates/simplified_export_declaration_template.json 의 field_key 구조를
따르는 values(dict)를 받아, 해당 레이아웃 기준 docx(python-docx Document
인스턴스)를 in-place로 수정한다.

=== 스코프 제한 (중요) ===
참고 서식 "간이수출신고서.docx"는 하나의 신고를 갑지/을지 x (적재전/적재후/
수출이행) x (국문/영문) 총 11장 가량의 동일 내용 사본으로 반복 출력하도록
구성된 다중 페이지 공식 서식이다 (세관 제출용 갑지, 신고인 보관용 을지 등).
이번 구현은 그중 "갑지(국문), 최초 1페이지"에 해당하는 표만 정확히 채우고,
나머지 반복 사본 페이지는 원본 placeholder(XXXXXXX, 999999, YYYY/MM/DD 등)를
그대로 둔다. 모든 사본까지 동일하게 채우는 것은 각 사본이 Word 문서
내부적으로 서로 다른 <w:tbl> XML 요소로 분리되어 있어(페이지/섹션 경계에서
표가 쪼개짐) 훨씬 큰 작업이 필요하기 때문이며, 최소 1개 문서 타입에 대한
값 입력 → docx 생성 → 레이아웃 비교 검증이라는 완료 기준을 충족하는 데는
1페이지만 채워도 충분하다. 나머지 사본까지 채우는 작업은 후속 작업으로
남겨둔다.

또한 items 배열은 이 서식 기준 한 번에 1개 품목만 표현 가능한 구조라
(모델·규격/세번부호/제조자/환급신청인 등이 모두 단일 슬롯), values["items"]의
첫 번째 원소만 반영한다. 두 번째 이후 품목은 이번 구현에서 반영되지 않는다.
"""

from __future__ import annotations

from typing import Any, Dict, List, Optional

from ._docx_utils import format_value, replace_in_paragraph, set_paragraph_text

# --- 참고 문서 내 placeholder 원문(정확히 일치해야 substring 치환이 성공한다) ---
# 아래 상수들은 "최종본 생성용 문서/간이수출신고서.docx"를 python-docx로 열어
# 실제 run 텍스트를 그대로 이어붙여 확인한 값이다. 참고 문서 파일이 바뀌면
# 이 상수들도 다시 확인해서 갱신해야 한다.
_PLACEHOLDER_DECLARANT = "XXXXXXXXXXXXXXXX"  # 16자
_PLACEHOLDER_EXPORTER = "XXXXXXXXXXXXXXXXXXXXXXXXXXXX"  # 28자 (수출대행자)
_PLACEHOLDER_PORT_OF_LOADING = "XXXXXXXX"  # 8자 (적재항)
_PLACEHOLDER_CLEARANCE_CODE = "XXXXXXXX-9-99-9-99-9"  # 통관고유부호(수출대행자)
_PLACEHOLDER_SELLER = "XXXXXXXXXXXXXXXXXXXXXXXXXXXX"  # 28자 (수출화주)
_PLACEHOLDER_BUYER = "XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"  # 31자 (구매자)
_PLACEHOLDER_MANUFACTURER = "XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"  # 48자
_PLACEHOLDER_ITEM_DESCRIPTION = "XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"  # 50자
_PLACEHOLDER_PURCHASE_ORDER_NO = "XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"  # 36자
_PLACEHOLDER_SHIPPING_NO = "XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"  # 43자


def _get(values: Dict[str, Any], key: str) -> str:
    return format_value(values.get(key))


def _get_first_item(values: Dict[str, Any]) -> Dict[str, Any]:
    items = values.get("items") or []
    if isinstance(items, list) and items:
        return items[0]
    return {}


def _find_item_description_paragraph(doc) -> Optional[Any]:
    """"품명 · 규격 (란번호/총란수: ...)" 헤더 문단 바로 다음에 오는,
    실제 품명 값이 들어갈 문단을 찾는다. (문서 상 인덱스가 아니라 텍스트
    패턴으로 찾으므로, 참고 문서의 문단 순서가 약간 바뀌어도 더 안정적이다.)
    """

    paragraphs = doc.paragraphs
    for i, p in enumerate(paragraphs):
        text = p.text
        if "품명" in text and "규격" in text and "란번호" in text:
            if i + 1 < len(paragraphs):
                return paragraphs[i + 1]
    return None


def fill(doc, values: Dict[str, Any]) -> None:
    """간이수출신고서.docx (python-docx Document) 를 values로 채운다 (in-place)."""

    tables = doc.tables
    if len(tables) < 3:
        raise ValueError(
            "예상한 표 구조(최소 3개 표)를 찾을 수 없습니다. "
            "참고 문서(간이수출신고서.docx)가 변경되었을 수 있습니다."
        )

    main_table = tables[0]  # 11행 x 5열: 신고자/신고번호/수출대행자/수출화주/구매자 등
    manufacturer_table = tables[1]  # 2행 x 2열: 제조자/환급신청인
    item_table = tables[2]  # 9행 x 18열: 모델·규격/수량/단가/금액/세번부호/총중량 등

    item = _get_first_item(values)

    # --- main_table: row0 (신고자/신고번호/세관·과/신고일자/C·S구분) ---
    replace_in_paragraph(main_table.rows[0].cells[0].paragraphs[0], _PLACEHOLDER_DECLARANT, _get(values, "declarant"))
    set_paragraph_text(main_table.rows[0].cells[1].paragraphs[1], _get(values, "declaration_number"))
    set_paragraph_text(main_table.rows[0].cells[2].paragraphs[1], _get(values, "customs_division"))
    set_paragraph_text(main_table.rows[0].cells[3].paragraphs[1], _get(values, "declaration_date"))
    set_paragraph_text(main_table.rows[0].cells[4].paragraphs[1], _get(values, "cs_type"))

    # --- main_table: row1-2 병합 (수출대행자) / row1 (거래구분, 결제방법) ---
    replace_in_paragraph(main_table.rows[1].cells[0].paragraphs[1], _PLACEHOLDER_EXPORTER, _get(values, "exporter"))
    set_paragraph_text(main_table.rows[1].cells[3].paragraphs[0], f"⑦거래구분 {_get(values, 'transaction_type')}")
    set_paragraph_text(main_table.rows[1].cells[4].paragraphs[0], f"⑧결제방법\t{_get(values, 'payment_type')}")

    # --- main_table: row2-3 병합 (목적국, 적재항) ---
    set_paragraph_text(main_table.rows[2].cells[3].paragraphs[0], f"⑨목적국 {_get(values, 'destination_country')}")
    replace_in_paragraph(
        main_table.rows[2].cells[4].paragraphs[0], _PLACEHOLDER_PORT_OF_LOADING, _get(values, "port_of_loading")
    )

    # --- main_table: row3 (통관고유부호, 수출대행자) ---
    replace_in_paragraph(main_table.rows[3].cells[0].paragraphs[0], _PLACEHOLDER_CLEARANCE_CODE, _get(values, "clearance_code"))

    # --- main_table: row4 (수출화주) / row4-5 병합 (구매자) ---
    replace_in_paragraph(main_table.rows[4].cells[0].paragraphs[0], _PLACEHOLDER_SELLER, _get(values, "seller"))
    replace_in_paragraph(main_table.rows[4].cells[3].paragraphs[0], _PLACEHOLDER_BUYER, _get(values, "buyer"))

    # --- main_table: row5-6 병합 (주소/대표자/우편번호). 이 셀의 para0(통관고유부호)는
    # 수출화주 자신의 것으로, 현재 템플릿에는 별도 필드로 정의되어 있지 않아 건드리지 않는다. ---
    address_line = f"(주소) {_get(values, 'address')} (대표자) {_get(values, 'representative')}\t(우편번호) {_get(values, 'postal_code')}"
    set_paragraph_text(main_table.rows[5].cells[0].paragraphs[1], address_line)

    # --- main_table: row8-9 병합 (사업자등록번호) ---
    set_paragraph_text(main_table.rows[8].cells[0].paragraphs[0], f"(사업자등록번호) {_get(values, 'business_license')}")

    # --- manufacturer_table: row0 col0 (제조자), col1 (환급신청인) ---
    replace_in_paragraph(
        manufacturer_table.rows[0].cells[0].paragraphs[0], _PLACEHOLDER_MANUFACTURER, format_value(item.get("manufacturer"))
    )
    replace_in_paragraph(
        manufacturer_table.rows[0].cells[1].paragraphs[0],
        "환급신청인 X (1:",
        f"환급신청인 {format_value(item.get('drawback_applicant'))} (1:",
    )

    # --- item_table: row1 (모델·규격/수량/단가/금액) ---
    set_paragraph_text(item_table.rows[1].cells[0].paragraphs[0], format_value(item.get("model_standard")))
    set_paragraph_text(item_table.rows[1].cells[10].paragraphs[0], format_value(item.get("quantity")))
    set_paragraph_text(item_table.rows[1].cells[14].paragraphs[0], format_value(item.get("unit_value")))
    set_paragraph_text(item_table.rows[1].cells[17].paragraphs[0], format_value(item.get("value")))

    # --- item_table: row2 (세번부호/순중량) ---
    set_paragraph_text(item_table.rows[2].cells[1].paragraphs[0], format_value(item.get("hs_code")))
    set_paragraph_text(item_table.rows[2].cells[8].paragraphs[0], format_value(item.get("net_weight")))

    # --- item_table: row4 (총중량/총포장갯수) ---
    set_paragraph_text(item_table.rows[4].cells[1].paragraphs[0], _get(values, "total_weight"))
    set_paragraph_text(item_table.rows[4].cells[7].paragraphs[0], _get(values, "total_package"))

    # --- item_table: row5 (운임) ---
    set_paragraph_text(item_table.rows[5].cells[1].paragraphs[0], _get(values, "freight"))

    # --- item_table: row6 (주문번호/배송번호) ---
    replace_in_paragraph(item_table.rows[6].cells[2].paragraphs[0], _PLACEHOLDER_PURCHASE_ORDER_NO, _get(values, "purchase_order_no"))
    replace_in_paragraph(item_table.rows[6].cells[13].paragraphs[0], _PLACEHOLDER_SHIPPING_NO, _get(values, "shipping_no"))

    # --- 품명 (표 밖 문단, "품명 · 규격" 헤더 다음 줄) ---
    item_description_paragraph = _find_item_description_paragraph(doc)
    if item_description_paragraph is not None:
        replace_in_paragraph(
            item_description_paragraph, _PLACEHOLDER_ITEM_DESCRIPTION, format_value(item.get("item_description"))
        )
