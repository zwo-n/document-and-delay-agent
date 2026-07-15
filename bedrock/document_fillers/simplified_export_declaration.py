"""
"최종본 생성용 문서/간이수출신고서.docx" 서식에 값을 채워 넣는 filler.

templates/simplified_export_declaration_template.json 의 field_key 구조를
따르는 values(dict)를 받아, 해당 레이아웃 기준 docx(python-docx Document
인스턴스)를 in-place로 수정한다.

=== 스코프 ===
참고 서식 "간이수출신고서.docx"는 하나의 신고를 갑지/을지 x (적재전/적재후/
수출이행) x (국문/영문) 총 65개 표(python-docx doc.tables에 잡히는 본문
직계 표 35개 + <w:txbxContent>(도형/텍스트박스) 안에 들어있는 표 30개)로
반복 출력하도록 구성된 다중 페이지 공식 서식이다 (세관 제출용 갑지, 신고인
보관용 을지 등). 도형 안 30개 표는 item(모델·규격/세번부호/순중량/신고가격 등,
4행 x 7열 변형) 18개와 manufacturer(제조자/환급신청인, 1~2행 x 2열 변형) 12개로,
_classify_table()이 이미 처리하는 두 구조와 동일한 종류다. 이 30개는 Word 문서
내부적으로 <w:tbl>이 본문이 아니라 도형(<mc:AlternateContent>의 Choice/Fallback
아래 <w:txbxContent>) 내부에 있어 python-docx의 doc.tables(본문 직계 표만
수집)에는 전혀 나타나지 않는다. fill()이 doc.tables만 순회하던 이전 버전은
이 30개 표에 접근할 수 없어 값이 전혀 채워지지 않았다(표0~2 및 본문 표는
채워져도 도형 안 표는 항상 원본 placeholder 그대로 남는 문제).

_docx_utils.py의 clear_placeholder_patterns()/scan_placeholder_patterns()는
이미 iter_all_paragraphs()를 통해 _iter_floating_shape_tables()(도형 안 표)까지
순회하도록 구현되어 있었으므로, fill()도 동일한 함수를 재사용해 순회 대상을
맞춘다(새 순회 로직을 작성하지 않고 기존 _iter_floating_shape_tables,
_iter_tables_recursive를 그대로 가져다 쓴다).

이제 fill()은 doc.tables(본문) + _iter_floating_shape_tables(doc)(도형 안)를
합친 전체 표(총 65개, 중첩 표가 있으면 _iter_tables_recursive로 그것도 포함)를
순회하며, 각 표를 첫 셀 라벨 키워드로 main(신고자·Declarant)/manufacturer
(제조자·Manufacturer)/item(모델·규격·Model Standard) 3가지 구조 중 하나로
분류(_classify_table, _survey_order2.py에서 검증한 것과 동일한 판별 방식)하고,
표0/1/2에 쓰던 것과 동일한 행/열/문단 인덱스 매핑을 같은 구조의 표 전체에
반복 적용한다. 표의 행/열/문단 수가 예상과 달라 인덱스가 존재하지 않는 경우는
조용히 건너뛰며(_safe_set_paragraph_text, _safe_replace_in_paragraph), 그런
셀과 "unknown"으로 분류된 표는 값을 넣지 않고 generate_document.py가 마지막에
호출하는 clear_placeholder_patterns()가 원본 placeholder(XXXXXXX, 999999,
YYYY/MM/DD 등)를 정리하는 것으로만 처리된다.

영문판 표(라벨이 Declarant/Manufacturer/Model Standard로 표기된 표)는 라벨은
건드리지 않고 값만 국문판과 동일하게 채운다(값 자체를 번역하지 않는다). 다만
main 표 안의 일부 필드(거래구분/결제방법/목적국/주소·대표자·우편번호/
사업자등록번호)는 원본 코드가 값과 한글 라벨 문자열을 한 문단에 통째로 새로
구성해 넣는 방식이라, 이 필드들은 국문표(language == "KO")에서만 적용하고
영문표에서는 건드리지 않는다(한글 라벨이 영문표의 기존 영문 라벨을 덮어쓰는
것을 막기 위함). 이 필드들도 영문표에서는 clear_placeholder_patterns가 처리한다.

또한 items 배열은 이 서식 기준 한 번에 1개 품목만 표현 가능한 구조라
(모델·규격/세번부호/제조자/환급신청인 등이 모두 단일 슬롯), values["items"]의
첫 번째 원소만 반영한다. 두 번째 이후 품목은 이번 구현에서 반영되지 않는다.
"""

from __future__ import annotations

import re
from typing import Any, Dict, List, Optional, Tuple

from ._docx_utils import (
    _iter_floating_shape_tables,
    _iter_tables_recursive,
    _run_has_graphic,
    format_value,
    replace_in_paragraph,
    set_paragraph_text,
    unique_cells,
)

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
_PLACEHOLDER_SHIPPING_NO = "XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"  # 43자 (cols=18 국문 9행 표)
# cols=17(영문 9행 표, 표 idx 17/27 등)의 배송번호 placeholder는 동일한 셀
# 구조인데도 X가 44개로 1개 더 길다(원본 참고 문서 XML로 직접 확인). 43자
# 상수를 그대로 쓰면 44자 중 43자만 substring 매치되어 X 1개가 남으므로
# 표 변형별로 정확한 길이의 상수를 따로 둔다.
_PLACEHOLDER_SHIPPING_NO_EN17 = "XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"  # 44자 (cols=17 영문 9행 표)


def _get(values: Dict[str, Any], key: str) -> str:
    return format_value(values.get(key))


def _get_first_item(values: Dict[str, Any]) -> Dict[str, Any]:
    items = values.get("items") or []
    if isinstance(items, list) and items:
        return items[0]
    return {}


def _find_item_description_paragraphs(doc) -> List[Any]:
    """"품명 · 규격 (란번호/총란수: ...)" 헤더 문단 바로 다음에 오는, 실제 품명
    값이 들어갈 문단을 문서 전체에서 전부 찾아 반환한다 (국문 사본마다 이
    헤더가 반복되므로 첫 번째 매치만이 아니라 전체를 순회한다). 문서 상
    인덱스가 아니라 텍스트 패턴으로 찾으므로, 참고 문서의 문단 순서가 약간
    바뀌어도 더 안정적이다.
    """

    paragraphs = doc.paragraphs
    found: List[Any] = []
    for i, p in enumerate(paragraphs):
        text = p.text
        if "품명" in text and "규격" in text and "란번호" in text:
            if i + 1 < len(paragraphs):
                found.append(paragraphs[i + 1])
    return found


def _classify_table(table) -> Tuple[str, str]:
    """표를 첫 셀의 라벨 키워드로 (구조 종류, 언어) 로 분류한다.

    _survey_order2.py에서 검증한 것과 동일한 판별 방식(첫 unique cell의
    텍스트에 "신고자"/"Declarant" 등이 있는지)을 그대로 재사용하며, 여기에
    언어(KO/EN) 판별만 덧붙인다. 어느 키워드에도 해당하지 않는 표는
    ("unknown", "?") 로 반환되고 fill()에서 건드리지 않는다.

    일부 사본(예: 제조자 표의 국문 라벨)은 "제\t조\t자"처럼 글자 사이에 탭이
    끼어 있는 run 구조라 단순 substring 매칭이 실패한다. 이 문제를 피하기
    위해 공백류 문자(탭/줄바꿈/스페이스)를 제거한 텍스트로 매칭한다.
    """

    cells = list(unique_cells(table))
    raw_text0 = cells[0].text if cells else ""
    text0 = re.sub(r"\s+", "", raw_text0)

    if "신고자" in text0:
        return "main", "KO"
    if "Declarant" in text0:
        return "main", "EN"
    if "제조자" in text0:
        return "manufacturer", "KO"
    if "Manufacturer" in text0:
        return "manufacturer", "EN"
    if "모델" in text0:
        return "item", "KO"
    if re.sub(r"\s+", "", "Model Standard") in text0:
        return "item", "EN"
    return "unknown", "?"


def _safe_cell(table, row_idx: int, cell_idx: int) -> Optional[Any]:
    """table.rows[row_idx].cells[cell_idx] 를 반환하되, 인덱스가 존재하지 않으면
    None을 반환한다. _safe_paragraph와 _safe_set_model_standard_text가 공유하는
    경계 체크 로직이다.
    """

    rows = table.rows
    if row_idx >= len(rows):
        return None
    cells = rows[row_idx].cells
    if cell_idx >= len(cells):
        return None
    return cells[cell_idx]


def _safe_paragraph(table, row_idx: int, cell_idx: int, para_idx: int) -> Optional[Any]:
    """table.rows[row_idx].cells[cell_idx].paragraphs[para_idx] 를 반환하되,
    인덱스가 존재하지 않으면(구조가 예상과 다른 표) None을 반환한다. 표0/1/2
    기준으로 짠 고정 인덱스를 나머지 32개 표에도 그대로 적용하다 보면, 구조가
    조금 다른 표(예: 병합 방식이 달라 열 수가 다른 경우)에서 IndexError가
    날 수 있어 이를 막기 위한 가드다. 값을 채우는 로직 자체(set_paragraph_text/
    replace_in_paragraph)는 그대로 재사용하고, 이 함수는 그 호출 전에 안전하게
    대상 문단을 찾아주는 역할만 한다.
    """

    cell = _safe_cell(table, row_idx, cell_idx)
    if cell is None:
        return None
    paragraphs = cell.paragraphs
    if para_idx >= len(paragraphs):
        return None
    return paragraphs[para_idx]


def _safe_set_paragraph_text(table, row_idx: int, cell_idx: int, para_idx: int, text: str) -> None:
    paragraph = _safe_paragraph(table, row_idx, cell_idx, para_idx)
    if paragraph is not None:
        set_paragraph_text(paragraph, text)


def _safe_replace_in_paragraph(table, row_idx: int, cell_idx: int, para_idx: int, old: str, new: str) -> None:
    paragraph = _safe_paragraph(table, row_idx, cell_idx, para_idx)
    if paragraph is not None:
        replace_in_paragraph(paragraph, old, new)


def _paragraph_is_graphic_only(paragraph) -> bool:
    """문단의 run이 하나 이상 있고, 그 run들이 전부 도형/이미지(<w:drawing>,
    <w:pict>)뿐이라 일반 텍스트 run이 하나도 없는지 확인한다 (_run_has_graphic
    재사용). "모델·규격" 값 셀 중 일부(주로 도형 안 item 표, 표 구조에 따라
    본문 표에도 존재)는 이 상태의 문단 1개만 가지고 있어, 그 문단에 그대로
    값을 쓰면 set_paragraph_text()가 새 run을 도형과 같은 문단에 추가해
    이미지 위에 텍스트가 겹쳐 보인다.
    """

    runs = paragraph.runs
    if not runs:
        return False
    return all(_run_has_graphic(r) for r in runs)


def _set_model_standard_text(cell, text: str) -> None:
    """"모델·규격" 값 셀에 값을 쓴다.

    셀의 첫 문단이 도형만 있는 문단(예: "모델·규격의 개수 및 길이에 따라
    세로길이 가변적"이라는 안내 이미지 하나만 들어있는 문단)이면,
    set_paragraph_text()로 그 문단에 직접 쓰지 않고 그 앞에 새 빈 문단을
    삽입한 뒤(insert_paragraph_before) 그 새 문단에 값을 쓴다. 이렇게 하면
    "빈 문단 + 도형 문단"으로 구성된 다른 사본들과 동일한 구조가 되어, 도형
    문단 자체는 건드리지 않으면서 텍스트가 이미지 위에 겹쳐 보이는 문제를
    피한다. 값을 실제로 쓰는 부분은 항상 기존 set_paragraph_text()를 그대로
    재사용한다(새 문단이든 원래 있던 문단이든 동일).
    """

    if not cell.paragraphs:
        return

    first_paragraph = cell.paragraphs[0]
    if _paragraph_is_graphic_only(first_paragraph):
        new_paragraph = first_paragraph.insert_paragraph_before(style=first_paragraph.style)
        set_paragraph_text(new_paragraph, text)
    else:
        set_paragraph_text(first_paragraph, text)


def _safe_set_model_standard_text(table, row_idx: int, cell_idx: int, text: str) -> None:
    cell = _safe_cell(table, row_idx, cell_idx)
    if cell is not None:
        _set_model_standard_text(cell, text)


def _fill_main_table(main_table, values: Dict[str, Any], language: str) -> None:
    """11행 x 5열 main 표(신고자/신고번호/수출대행자/수출화주/구매자 등) 1개를 채운다.

    표0에 쓰던 것과 동일한 (row, cell, paragraph) 인덱스 매핑을 그대로 쓰며,
    구조가 달라 해당 인덱스가 없는 표는 _safe_* 헬퍼가 조용히 건너뛴다
    (그 경우 값은 들어가지 않고, 남은 placeholder는 clear_placeholder_patterns가
    정리한다).

    한글 라벨을 값과 함께 새 문단으로 통째로 구성해 넣는 필드(거래구분/결제방법/
    목적국/주소·대표자·우편번호/사업자등록번호)는 영문표의 기존 영문 라벨을
    한글로 덮어쓰지 않기 위해 language == "KO" 인 표에만 적용한다. X-placeholder
    치환(replace_in_paragraph)은 placeholder 문자열 자체가 언어와 무관하게
    동일하므로 국문/영문 표 모두에 적용한다.
    """

    # --- row0 (신고자/신고번호/세관·과/신고일자/C·S구분) ---
    _safe_replace_in_paragraph(main_table, 0, 0, 0, _PLACEHOLDER_DECLARANT, _get(values, "declarant"))
    _safe_set_paragraph_text(main_table, 0, 1, 1, _get(values, "declaration_number"))
    _safe_set_paragraph_text(main_table, 0, 2, 1, _get(values, "customs_division"))
    _safe_set_paragraph_text(main_table, 0, 3, 1, _get(values, "declaration_date"))
    _safe_set_paragraph_text(main_table, 0, 4, 1, _get(values, "cs_type"))

    # --- row1-2 병합 (수출대행자) / row1 (거래구분, 결제방법) ---
    _safe_replace_in_paragraph(main_table, 1, 0, 1, _PLACEHOLDER_EXPORTER, _get(values, "exporter"))
    if language == "KO":
        _safe_set_paragraph_text(main_table, 1, 3, 0, f"⑦거래구분 {_get(values, 'transaction_type')}")
        _safe_set_paragraph_text(main_table, 1, 4, 0, f"⑧결제방법\t{_get(values, 'payment_type')}")

    # --- row2-3 병합 (목적국, 적재항) ---
    if language == "KO":
        _safe_set_paragraph_text(main_table, 2, 3, 0, f"⑨목적국 {_get(values, 'destination_country')}")
    _safe_replace_in_paragraph(main_table, 2, 4, 0, _PLACEHOLDER_PORT_OF_LOADING, _get(values, "port_of_loading"))

    # --- row3 (통관고유부호, 수출대행자) ---
    _safe_replace_in_paragraph(main_table, 3, 0, 0, _PLACEHOLDER_CLEARANCE_CODE, _get(values, "clearance_code"))

    # --- row4 (수출화주) / row4-5 병합 (구매자) ---
    _safe_replace_in_paragraph(main_table, 4, 0, 0, _PLACEHOLDER_SELLER, _get(values, "seller"))
    _safe_replace_in_paragraph(main_table, 4, 3, 0, _PLACEHOLDER_BUYER, _get(values, "buyer"))

    # --- row5-6 병합 (주소/대표자/우편번호). 이 셀의 para0(통관고유부호)는
    # 수출화주 자신의 것으로, 현재 템플릿에는 별도 필드로 정의되어 있지 않아 건드리지 않는다. ---
    if language == "KO":
        address_line = (
            f"(주소) {_get(values, 'address')} (대표자) {_get(values, 'representative')}"
            f"\t(우편번호) {_get(values, 'postal_code')}"
        )
        _safe_set_paragraph_text(main_table, 5, 0, 1, address_line)

        # --- row8-9 병합 (사업자등록번호) ---
        _safe_set_paragraph_text(main_table, 8, 0, 0, f"(사업자등록번호) {_get(values, 'business_license')}")


def _fill_manufacturer_table(manufacturer_table, item: Dict[str, Any]) -> None:
    """2행 x 2열 manufacturer 표(제조자/환급신청인) 1개를 채운다.

    표1에 쓰던 것과 동일한 인덱스 매핑을 그대로 쓴다. "환급신청인 X (1:"
    placeholder는 국문 표에만 존재하는 문자열이라 replace_in_paragraph가
    영문 표에서는 자연히 매치되지 않고 그대로 넘어간다(값은 채워지지 않고,
    남은 placeholder는 clear_placeholder_patterns가 정리한다).
    """

    _safe_replace_in_paragraph(
        manufacturer_table, 0, 0, 0, _PLACEHOLDER_MANUFACTURER, format_value(item.get("manufacturer"))
    )
    _safe_replace_in_paragraph(
        manufacturer_table,
        0,
        1,
        0,
        "환급신청인 X (1:",
        f"환급신청인 {format_value(item.get('drawback_applicant'))} (1:",
    )


def _fill_item_table(item_table, values: Dict[str, Any], item: Dict[str, Any]) -> None:
    """item 표(모델·규격/수량/단가/금액/세번부호/총중량 등) 1개를 채운다.

    표2(9행 x 18열)에 쓰던 인덱스 매핑을 기본으로 하지만, quantity/unit_value/
    value/net_weight의 실제 셀 좌표는 표의 열 개수(gridSpan 구성)에 따라
    달라진다는 것을 XML로 직접 확인했다:

    - cols=18 (본문 국문 9행 표, 표2 등): quantity=cell10, unit_value=cell14,
      value=cell17, net_weight=cell8 (기존 좌표 그대로).
    - cols=17 (본문 영문 9행 표, idx 17/27 등): quantity=cell9, unit_value=cell13,
      value=cell15, net_weight=cell7. 열이 하나 적어(18->17) 전부 한 칸씩
      당겨져 있다. 기존 코드가 이 표에도 cols=18 좌표(cell10/14/17)를 그대로
      썼는데, cell10/14/17이 이 표에서는 quantity/unit_value/value가 아니라
      다른 라벨 셀(예: cell10=quantity 병합 범위 안쪽, 등)과 겹쳐 값이
      비거나 라벨을 깨뜨렸다.
    - cols=7 (도형 안 4행 축약 표, item 18개): quantity=cell4, unit_value=cell5,
      value=cell6, net_weight=cell3. row4~6(총중량/운임/주문번호/배송번호)에
      해당하는 행 자체가 없어 그 필드들은 이 변형에서는 채우지 않는다(표에
      없는 필드이므로 계속 스킵 대상).

    row6(주문번호/배송번호)도 마찬가지로 cols=17 표에서는 주문번호 값 셀이
    cell3(cols=18 표는 cell2)이고, 배송번호 placeholder 길이도 44자(cols=18
    표는 43자)로 달라 이 표 변형은 별도 좌표/placeholder 상수
    (_PLACEHOLDER_SHIPPING_NO_EN17)를 쓴다.

    model_standard(row1, cell0)는 세 변형 모두 좌표가 동일하지만, 그 셀의
    첫 문단이 "모델·규격 개수에 따라 세로길이 가변적" 안내 이미지만 있는
    도형 전용 문단인 경우가 있어 _safe_set_model_standard_text()(내부에서
    도형 문단이면 그 앞에 새 문단을 삽입하고, 아니면 그대로 set_paragraph_text)
    를 통해 채운다.
    """

    cols = len(item_table.columns)

    # --- row1 (모델·규격/수량/단가/금액) ---
    _safe_set_model_standard_text(item_table, 1, 0, format_value(item.get("model_standard")))
    if cols == 7:
        _safe_set_paragraph_text(item_table, 1, 4, 0, format_value(item.get("quantity")))
        _safe_set_paragraph_text(item_table, 1, 5, 0, format_value(item.get("unit_value")))
        _safe_set_paragraph_text(item_table, 1, 6, 0, format_value(item.get("value")))
    elif cols == 17:
        _safe_set_paragraph_text(item_table, 1, 9, 0, format_value(item.get("quantity")))
        _safe_set_paragraph_text(item_table, 1, 13, 0, format_value(item.get("unit_value")))
        _safe_set_paragraph_text(item_table, 1, 15, 0, format_value(item.get("value")))
    else:
        _safe_set_paragraph_text(item_table, 1, 10, 0, format_value(item.get("quantity")))
        _safe_set_paragraph_text(item_table, 1, 14, 0, format_value(item.get("unit_value")))
        _safe_set_paragraph_text(item_table, 1, 17, 0, format_value(item.get("value")))

    # --- row2 (세번부호/순중량) ---
    _safe_set_paragraph_text(item_table, 2, 1, 0, format_value(item.get("hs_code")))
    if cols == 7:
        _safe_set_paragraph_text(item_table, 2, 3, 0, format_value(item.get("net_weight")))
    elif cols == 17:
        _safe_set_paragraph_text(item_table, 2, 7, 0, format_value(item.get("net_weight")))
    else:
        _safe_set_paragraph_text(item_table, 2, 8, 0, format_value(item.get("net_weight")))

    # --- row4 (총중량/총포장갯수). cols=7 표는 4행뿐이라 이 행 자체가 없어 스킵된다. ---
    _safe_set_paragraph_text(item_table, 4, 1, 0, _get(values, "total_weight"))
    _safe_set_paragraph_text(item_table, 4, 7, 0, _get(values, "total_package"))

    # --- row5 (운임). cols=7 표는 스킵된다. ---
    _safe_set_paragraph_text(item_table, 5, 1, 0, _get(values, "freight"))

    # --- row6 (주문번호/배송번호). cols=7 표는 스킵된다.
    # cols=17(영문 9행 표)은 주문번호 값 셀 좌표가 cell3(cols=18 국문표는 cell2)이고,
    # 배송번호 placeholder 길이도 44자(국문표는 43자)로 달라 별도 상수를 쓴다. ---
    if cols == 17:
        _safe_replace_in_paragraph(
            item_table, 6, 3, 0, _PLACEHOLDER_PURCHASE_ORDER_NO, _get(values, "purchase_order_no")
        )
        _safe_replace_in_paragraph(item_table, 6, 12, 0, _PLACEHOLDER_SHIPPING_NO_EN17, _get(values, "shipping_no"))
    else:
        _safe_replace_in_paragraph(
            item_table, 6, 2, 0, _PLACEHOLDER_PURCHASE_ORDER_NO, _get(values, "purchase_order_no")
        )
        _safe_replace_in_paragraph(item_table, 6, 13, 0, _PLACEHOLDER_SHIPPING_NO, _get(values, "shipping_no"))


def _iter_all_fillable_tables(doc) -> List[Any]:
    """본문 직계 표(doc.tables) + 도형/텍스트박스 안 표(_iter_floating_shape_tables)를
    모두 합쳐, 중첩 표까지 포함한 전체 표 목록을 반환한다 (총 65개: 본문 35개 +
    도형 안 30개). clear_placeholder_patterns()가 iter_all_paragraphs() 안에서
    쓰는 것과 동일한 두 순회 함수(_iter_tables_recursive, _iter_floating_shape_tables)를
    그대로 재사용해, fill()이 채우는 범위와 clear_placeholder_patterns()가 정리하는
    범위를 일치시킨다.
    """

    tables = list(_iter_tables_recursive(doc.tables))
    tables.extend(_iter_tables_recursive(list(_iter_floating_shape_tables(doc))))
    return tables


def fill(doc, values: Dict[str, Any]) -> None:
    """간이수출신고서.docx (python-docx Document) 를 values로 채운다 (in-place).

    doc.tables(본문 35개) + 도형/텍스트박스 안 표(30개)를 합친 전체 65개 표를
    순회하며 각 표를 _classify_table()로 분류하고, 같은 구조의 표에는 표0/1/2에서
    쓰던 것과 동일한 인덱스 매핑 및 동일한 값을 반복 적용한다. "unknown"으로
    분류된 표나, 인덱스가 존재하지 않아 매핑되지 않는 개별 셀은 값을 넣지 않고
    generate_document.py가 호출하는 clear_placeholder_patterns()가 나중에 원본
    placeholder를 정리한다.
    """

    body_tables = doc.tables
    if len(body_tables) < 3:
        raise ValueError(
            "예상한 표 구조(최소 3개 표)를 찾을 수 없습니다. "
            "참고 문서(간이수출신고서.docx)가 변경되었을 수 있습니다."
        )

    item = _get_first_item(values)

    for table in _iter_all_fillable_tables(doc):
        kind, language = _classify_table(table)
        if kind == "main":
            _fill_main_table(table, values, language)
        elif kind == "manufacturer":
            _fill_manufacturer_table(table, item)
        elif kind == "item":
            _fill_item_table(table, values, item)
        # kind == "unknown": 값을 넣지 않는다. clear_placeholder_patterns()가 정리.

    # --- 품명 (표 밖 문단, "품명 · 규격" 헤더 다음 줄). 국문 사본마다 반복되므로
    # 전체 매치에 동일한 값을 채운다. ---
    for item_description_paragraph in _find_item_description_paragraphs(doc):
        replace_in_paragraph(
            item_description_paragraph, _PLACEHOLDER_ITEM_DESCRIPTION, format_value(item.get("item_description"))
        )
