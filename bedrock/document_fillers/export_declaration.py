"""
"최종본 생성용 문서/수출신고서, 수출신고필증.docx" 서식에 값을 채워 넣는
filler.

templates/export_declaration_template.json 의 field_key 구조를 따르는
values(dict)를 받아, 해당 레이아웃 기준 docx(python-docx Document 인스턴스)를
in-place로 수정한다.

=== 스코프 ===
참고 서식은 간이수출신고서.docx와 마찬가지로 신고서(갑지/을지) x (적재전/
수출이행) x (국문/영문) 조합으로 반복되는 다중 페이지 공식 서식이다. 다만
간이수출신고서보다 표 변형(열 개수)이 훨씬 다양하다:

- main 표(신고자/신고번호/세관.과/신고일자/신고구분/C·S구분/수출대행자/
  수출화주 등을 담는 표): cols=12(표0), cols=9(표6, 여러 필드가 한 셀에 뭉친
  압축형), cols=13(표10), cols=11(표13/17, 영문), cols=6(표2/7/11/15/19,
  1행짜리 요약 헤더 - 신고자/신고번호/세관과/신고일자/신고구분/C·S구분
  6개 값만 표현 가능하고 수출대행자/수출화주는 이 변형에 존재하지 않음).
- item 표(품명/거래품명/모델·규격/성분/수량/단가/금액/세번부호를 담는 표):
  cols=14(표3/4/5/8/9/12, 본문 6개 + 도형 안 6개 = 총 12개), cols=23(표1),
  cols=21(표14), cols=20(표18), cols=12(표16).

=== 체크리스트 확인 결과 (분석 단계에서 원본 XML로 직접 확인) ===
a) 도형/텍스트박스 안 표 여부: document.xml의 <w:tbl> 재귀 전체 개수(27)와
   doc.tables 개수(21) 사이에 6개 차이가 있다. <w:txbxContent> 8개 중 6개
   안에 cols=14 item 표가 각각 1개씩 들어있다(_iter_floating_shape_tables로
   확인). 이 6개는 doc.tables에 전혀 나타나지 않아, fill()이 doc.tables만
   순회하면 이 6개 표는 항상 원본 placeholder 그대로 남는다. 간이수출신고서
   filler와 동일하게 _iter_floating_shape_tables + _iter_tables_recursive를
   합친 전체 표 목록을 순회 대상으로 쓴다.
b) 반복 표(사본/영문판) 여부: main 표 5가지 열 개수 변형, item 표 5가지 열
   개수 변형이 있으며, 각 변형의 실제 값 셀 열 좌표를 XML로 직접 찍어 확인한
   결과 서로 다르다(아래 _ITEM_COL_COORDS 참고). item 표는 열 개수별로
   그룹핑해 각 그룹 전용 좌표를 쓰고 한 변형의 좌표를 다른 변형에 재사용하지
   않았다. main 표는 열 개수가 5가지나 되어 좌표를 전부 하드코딩하는 대신,
   "라벨 텍스트 다음에 오는 X/9 anchor를 찾아 치환"하는 방식(_fill_label_
   value_in_table)을 썼다. 이 방식은 열 개수/셀 좌표가 달라도 라벨 문자열
   (예: "1 신고자", "①Declarant")이 유일하게 식별되므로 변형별로 안전하게
   동작하며, cols=6 요약 표처럼 애초에 특정 라벨(수출대행자/수출화주)이
   존재하지 않는 변형에서는 단순히 매치가 안 되어 아무 것도 하지 않는다
   (좌표를 잘못 재사용해 다른 필드를 덮어쓰는 사고를 원천적으로 방지).
c) X/9 반복 placeholder 길이가 변형별로 다른 문제: 신고자 anchor는 KO 26자,
   Declarant(EN) 24자, 수출대행자/수출화주/Exporter/Seller는 공통 28자로
   실제로 다르다는 것을 XML로 확인했다. _fill_label_value_in_table과
   _replace_first_x_run은 길이를 하드코딩하지 않고, 매 호출마다 해당 문단의
   실제 텍스트에서 정규식으로 anchor 길이를 그때그때 계산해 치환하므로
   변형별 길이 차이를 자동으로 처리한다(고정 길이 상수를 쓰지 않아 애초에
   이 버그 유형이 발생할 수 없는 방식).
d) 이미지/그림 여부: item 표의 세번부호 값 셀, main 표의 신고자/수출대행자
   값 문단에 <w:drawing>/<w:pict> 도형이 실제로 걸려 있다(주로 배경
   워터마크/서명란 장식용). 하지만 확인 결과 이 문단들은 전부 "도형 + 텍스트
   run"이 공존하는 문단이지 "도형만 있는" 문단은 아니었다(_run_has_graphic
   기준 텍스트 run이 항상 존재). 재사용하는 set_paragraph_text/
   replace_in_paragraph는 애초에 도형이 있는 run은 절대 비우지 않고 텍스트
   run만 교체하도록 구현되어 있어(_docx_utils._run_has_graphic 참고) 이
   문서에서도 안전하게 그대로 쓸 수 있었다. "도형만 있는 문단"은 발견되지
   않아 insert_paragraph_before()로 문단을 분리하는 경로는 필요하지 않았다.
e) clear_placeholder_patterns/set_paragraph_text/replace_in_paragraph는
   전부 _docx_utils에서 그대로 가져와 재사용했다.

=== 필드 매핑 ===
main 표 라벨(_KO_MAIN_LABELS/_EN_MAIN_LABELS)은 "1 신고자"/"①Declarant"
처럼 라벨 텍스트 자체로 필드를 식별하며, 같은 문단 안에 라벨+anchor가 붙어
있는 경우(신고자/수출대행자/수출화주 등)와 라벨만 있는 문단 다음에 anchor가
단독 문단으로 오는 경우(신고번호/세관.과/신고일자 등) 둘 다
_fill_label_value_in_table()이 처리한다.

item 표는 열 개수(cols)로 분류해 _ITEM_COL_COORDS의 좌표를 쓴다. 품명/
거래품명(item_name/trade_name)은 모든 열 개수 변형에서 공통적으로 표의
row0, cell0 안에 문단 2개(품명 anchor, 거래품명 anchor)로 들어있어 열 개수와
무관하게 동일한 (row=0, cell=0, para=0/1) 좌표를 쓴다.

제조자(Manufacturer)/구매자(Buyer)는 원본 문서에는 존재하지만 templates/
export_declaration_template.json에 대응 필드가 없어 이번 구현에서는 값을
넣지 않는다(구조상 스킵). items 배열은 이 서식 기준 한 번에 1개 품목만
표현 가능한 구조라(모델·규격/세번부호 등이 모두 단일 슬롯) values["items"]의
첫 번째 원소만 반영한다(간이수출신고서와 동일한 제약).
"""

from __future__ import annotations

import re
from typing import Any, Dict, List, Optional, Tuple

from ._docx_utils import (
    _iter_floating_shape_tables,
    _iter_tables_recursive,
    format_value,
    replace_in_paragraph,
    set_paragraph_text,
    unique_cells,
)

# --- main 표 필드 라벨(언어별). 값은 라벨 문자열 자체이며, anchor(X/9 반복)는
# _fill_label_value_in_table()이 매 호출 시 실제 문단 텍스트에서 정규식으로
# 찾아내므로 길이를 하드코딩하지 않는다. ---
_KO_MAIN_LABELS: Dict[str, str] = {
    "declarant": "1 신고자",
    "declaration_number": "⑤신고번호",
    "customs_division": "⑥세관.과",
    "declaration_date": "⑦신고일자",
    "declaration_type": "⑧신고구분",
    "cs_type": "⑨C/S구분",
    "export_agent": "2 수 출 대 행 자",
    "exporter": "수 출 화 주",
}
_EN_MAIN_LABELS: Dict[str, str] = {
    "declarant": "①Declarant",
    "declaration_number": "⑤Declaration Number",
    "customs_division": "⑥Customs.Division",
    "declaration_date": "⑦Declaration Date",
    "declaration_type": "⑧D e c l a r a t i o n Type",
    "cs_type": "⑨C/S Type",
    "export_agent": "②Exporter",
    "exporter": "Seller",
}

# 라벨 뒤에 붙는 anchor(X 반복, 9 반복, 날짜 Y 등) 패턴. 그룹1이 실제로
# 치환할 anchor 부분이며, 그 앞의 공백/탭(그룹0 나머지)은 그대로 보존한다.
_ANCHOR_PATTERN = re.compile(r"[\s\t]*([9XY][9XY/.\-]*)")

# item 표 열 개수(cols)별 값 셀 좌표. row는 model_spec/ingredient/quantity/
# unit_price/amount가 전부 row2, hs_code는 row3로 모든 변형에서 동일하다
# (분석 단계에서 5개 변형 전부 XML로 직접 확인). col은 변형마다 다르므로
# 그룹별로 따로 둔다.
_ITEM_COL_COORDS: Dict[int, Dict[str, int]] = {
    14: {"ingredient": 7, "quantity": 10, "unit_price": 11, "amount": 13, "hscode": 1},
    23: {"ingredient": 9, "quantity": 15, "unit_price": 19, "amount": 21, "hscode": 1},
    21: {"ingredient": 9, "quantity": 13, "unit_price": 16, "amount": 18, "hscode": 1},
    20: {"ingredient": 9, "quantity": 13, "unit_price": 15, "amount": 17, "hscode": 1},
    12: {"ingredient": 6, "quantity": 8, "unit_price": 9, "amount": 11, "hscode": 1},
}


def _get(values: Dict[str, Any], key: str) -> str:
    return format_value(values.get(key))


def _get_first_item(values: Dict[str, Any]) -> Dict[str, Any]:
    items = values.get("items") or []
    if isinstance(items, list) and items:
        return items[0]
    return {}


def _classify_table(table) -> Tuple[str, str]:
    """표를 첫 셀의 라벨 키워드로 (구조 종류, 언어) 로 분류한다.

    간이수출신고서 filler의 _classify_table과 동일한 방식(공백류 문자를
    제거한 텍스트로 매칭)을 재사용한다. 이 문서는 manufacturer 구조가
    템플릿에 없어 "main"/"item"/"unknown" 3가지로만 분류한다.
    """

    cells = list(unique_cells(table))
    raw_text0 = cells[0].text if cells else ""
    text0 = re.sub(r"\s+", "", raw_text0)

    if "신고자" in text0:
        return "main", "KO"
    if "Declarant" in text0:
        return "main", "EN"
    if "품명" in text0:
        return "item", "KO"
    if re.sub(r"\s+", "", "ItemDescription") in text0:
        return "item", "EN"
    return "unknown", "?"


def _fill_label_value_in_table(table, label: str, value: str) -> None:
    """table 안의 모든 unique cell을 순회하며 label 텍스트를 찾아 그 자리에
    값을 채운다.

    두 가지 문서 구조를 모두 처리한다:
    1. 라벨과 anchor(X/9 반복)가 같은 문단에 붙어있는 경우(예: "1 신고자
       XXXXXXXXXXXXXXXXXXXXXXXXXX") - 라벨 뒤에 오는 anchor 부분만 정확히
       찾아 치환하고, 앞의 라벨 텍스트와 공백/탭은 그대로 보존한다.
    2. 라벨만 있는 문단 바로 다음에, 전체가 anchor뿐인 문단이 오는 경우
       (예: 문단0="⑤신고번호", 문단1="99999-99-9999999") - 다음 문단
       전체를 값으로 교체한다.

    label이 문서에 없는 변형(예: cols=6 요약 표에는 수출대행자/수출화주
    라벨 자체가 없음)에서는 아무 것도 하지 않고 조용히 넘어간다. value가
    비어 있으면 아무 것도 하지 않는다.
    """

    if not value:
        return

    for cell in unique_cells(table):
        paragraphs = cell.paragraphs
        for i, p in enumerate(paragraphs):
            text = p.text
            idx = text.find(label)
            if idx < 0:
                continue

            after = text[idx + len(label) :]
            m = _ANCHOR_PATTERN.match(after)
            if m and m.group(1):
                old_span = label + after[: m.end()]
                new_span = label + after[: m.start(1)] + value
                if replace_in_paragraph(p, old_span, new_span):
                    return

            if i + 1 < len(paragraphs):
                next_text = paragraphs[i + 1].text.strip()
                if next_text and re.fullmatch(r"[9XY][9XY/.\-]*", next_text):
                    set_paragraph_text(paragraphs[i + 1], value)
                    return


def _fill_main_table(table, values: Dict[str, Any], language: str) -> None:
    """main 표(신고자/신고번호/세관.과/신고일자/신고구분/C·S구분/수출대행자/
    수출화주) 1개를 채운다. 라벨 목록은 언어별로 다르고, 실제 좌표 탐색은
    _fill_label_value_in_table()이 라벨 문자열 기준으로 동적으로 수행한다.
    """

    labels = _KO_MAIN_LABELS if language == "KO" else _EN_MAIN_LABELS
    for field_key, label in labels.items():
        _fill_label_value_in_table(table, label, _get(values, field_key))


def _replace_first_x_run(paragraph, value: str) -> bool:
    """문단 텍스트에서 처음 나오는 X 10개 이상 연속 구간(anchor)을 찾아
    value로 치환한다. anchor 길이를 하드코딩하지 않고 매 호출 시 실제
    문단 텍스트에서 정규식으로 찾으므로, 품명/거래품명 anchor 길이가 표
    변형마다 달라도(예: 50자) 항상 정확한 길이만큼만 치환한다.
    """

    if not value:
        return False
    m = re.search(r"X{10,}", paragraph.text)
    if not m:
        return False
    return replace_in_paragraph(paragraph, m.group(0), value)


def _safe_cell(table, row_idx: int, cell_idx: int) -> Optional[Any]:
    rows = table.rows
    if row_idx >= len(rows):
        return None
    cells = rows[row_idx].cells
    if cell_idx >= len(cells):
        return None
    return cells[cell_idx]


def _safe_set_paragraph_text(table, row_idx: int, cell_idx: int, para_idx: int, text: str) -> None:
    cell = _safe_cell(table, row_idx, cell_idx)
    if cell is None:
        return
    paragraphs = cell.paragraphs
    if para_idx >= len(paragraphs):
        return
    set_paragraph_text(paragraphs[para_idx], text)


def _fill_item_table(table, item: Dict[str, Any]) -> None:
    """item 표(품명/거래품명/모델·규격/성분/수량/단가/금액/세번부호) 1개를
    채운다.

    품명/거래품명은 모든 열 개수 변형에서 공통적으로 row0, cell0 안의
    문단 2개(품명, 거래품명)에 있고, 각 문단의 X anchor 길이도 실제로 다를
    수 있어(_replace_first_x_run이 매번 정규식으로 재확인) 하드코딩하지
    않는다.

    모델·규격/성분/수량/단가/금액(row2)과 세번부호(row3)의 열 좌표는 표의
    열 개수(cols)에 따라 _ITEM_COL_COORDS에서 가져온다. 이 딕셔너리에 없는
    열 개수(예상 밖의 새 변형)는 좌표를 알 수 없으므로 조용히 건너뛴다
    (그 표는 값이 채워지지 않고, generate_document.py가 호출하는
    clear_placeholder_patterns()가 나중에 원본 placeholder를 정리한다).
    """

    header_cell = _safe_cell(table, 0, 0)
    if header_cell is not None:
        paragraphs = header_cell.paragraphs
        if len(paragraphs) > 0:
            _replace_first_x_run(paragraphs[0], format_value(item.get("item_name")))
        if len(paragraphs) > 1:
            _replace_first_x_run(paragraphs[1], format_value(item.get("trade_name")))

    cols = len(table.columns)
    coords = _ITEM_COL_COORDS.get(cols)
    if coords is None:
        return

    _safe_set_paragraph_text(table, 2, 0, 0, format_value(item.get("model_spec")))
    _safe_set_paragraph_text(table, 2, coords["ingredient"], 0, format_value(item.get("ingredient")))
    _safe_set_paragraph_text(table, 2, coords["quantity"], 0, format_value(item.get("quantity")))
    _safe_set_paragraph_text(table, 2, coords["unit_price"], 0, format_value(item.get("unit_price")))
    _safe_set_paragraph_text(table, 2, coords["amount"], 0, format_value(item.get("amount")))
    _safe_set_paragraph_text(table, 3, coords["hscode"], 0, format_value(item.get("hs_code")))


def _iter_all_fillable_tables(doc) -> List[Any]:
    """본문 직계 표(doc.tables) + 도형/텍스트박스 안 표(_iter_floating_shape_tables)를
    모두 합쳐, 중첩 표까지 포함한 전체 표 목록을 반환한다 (총 27개: 본문 21개 +
    도형 안 6개). 간이수출신고서 filler와 동일한 재사용 원칙에 따라 새 순회
    로직을 작성하지 않고 기존 _iter_tables_recursive, _iter_floating_shape_tables를
    그대로 가져다 쓴다.
    """

    tables = list(_iter_tables_recursive(doc.tables))
    tables.extend(_iter_tables_recursive(list(_iter_floating_shape_tables(doc))))
    return tables


def fill(doc, values: Dict[str, Any]) -> None:
    """수출신고서, 수출신고필증.docx (python-docx Document) 를 values로
    채운다 (in-place).

    doc.tables(본문 21개) + 도형/텍스트박스 안 표(6개)를 합친 전체 27개
    표를 순회하며 각 표를 _classify_table()로 분류하고, main/item 각각의
    전용 채우기 함수를 적용한다. "unknown"으로 분류된 표(예: 세관기재란
    등 템플릿에 없는 부가 정보 표)는 값을 넣지 않고 generate_document.py가
    호출하는 clear_placeholder_patterns()가 나중에 원본 placeholder를
    정리한다.
    """

    body_tables = doc.tables
    if len(body_tables) < 1:
        raise ValueError(
            "예상한 표 구조(최소 1개 표)를 찾을 수 없습니다. "
            "참고 문서(수출신고서, 수출신고필증.docx)가 변경되었을 수 있습니다."
        )

    item = _get_first_item(values)

    for table in _iter_all_fillable_tables(doc):
        kind, language = _classify_table(table)
        if kind == "main":
            _fill_main_table(table, values, language)
        elif kind == "item":
            _fill_item_table(table, item)
        # kind == "unknown": 값을 넣지 않는다. clear_placeholder_patterns()가 정리.
