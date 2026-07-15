"""
"최종본 생성용 문서/가격신고서.docx" 서식에 값을 채워 넣는 filler.

templates/price_declaration_template.json 의 field_key 구조를 따르는
values(dict)를 받아, 해당 레이아웃 기준 docx(python-docx Document 인스턴스)를
in-place로 수정한다.

=== 스코프 ===
참고 문서 "가격신고서.docx"는 doc.tables가 8개다. 그중 이 프로젝트의
templates/price_declaration_template.json이 다루는 필드(가격신고서(A) -
실제거래가격/제1방법의 1~9번 항목: 납세의무자/수입신고번호/판매자/구매자/
송품장/계약/구매주문서 정보 + 특수관계 여부 + 처분·사용 제한 여부)는 전부
표0(16행 x 3열, "가 격 신 고 서 (A)" 표) 안에만 존재한다.

나머지 7개 표(표1: 연락처/잠정가격신고, 표2: 가격신고 상세 내용(13~26번
금액 산출근거), 표3~4: 가격신고서(B) - 기타 가격(제2~6방법) 및 그 연락처,
표5~7: 제2~3/4/5~6방법별 계산근거 상세)는 템플릿에 대응 필드가 정의되어
있지 않아 이번 구현 범위 밖이다(fill()이 건드리지 않고, 원본 그대로 둔다).

=== 체크리스트 확인 결과 (분석 단계에서 원본 XML로 직접 확인) ===
a) 도형/텍스트박스 안 표 여부: document.xml의 <w:tbl> 재귀 전체 개수(8)와
   doc.tables 개수(8)가 정확히 일치하고 <w:txbxContent>도 0개다. 즉 도형
   안에 숨은 표가 없다. _iter_floating_shape_tables()를 쓸 필요가 없다.
b) 반복 표(사본/영문판) 여부: 표0("가격신고서(A)", cols=3)과 표3("가격신고서
   (B)", cols=4)은 겉보기엔 비슷한 헤더 섹션(1~6번 항목)을 갖고 있지만 실제
   열 개수(3 vs 4)와 그에 따른 gridSpan 구성이 다른 별개의 표다(사본이 아니라
   "제1방법"과 "제2~6방법" 각각의 서로 다른 서식 페이지). 이번 구현은
   템플릿 필드가 표0에만 대응되므로 표3은 건드리지 않으며, 표0에서 확인한
   좌표를 표3에 재사용하지 않는다.
c) X/9 반복 placeholder 여부: 문서 전체를 scan_placeholder_patterns()로
   스캔한 결과 0건이다. 이 서식은 애초에 빈 칸(빈 문단)으로 되어 있어 X/9
   placeholder 자체가 없다. 값은 substring 치환이 아니라 "빈 답변 셀/문단에
   새 문단을 추가"하는 방식으로 넣는다.
d) 이미지/그림 여부: 표0 안에서 <w:drawing>/<w:pict>가 있는 문단들을 전부
   확인했으나(예: 표 제목 "가 격 신 고 서 (A)...", "④ 이익분할법..." 등),
   전부 실제로는 텍스트 run과 함께 있는 "빈 워터마크형 배경 도형"이고, 이
   필러가 실제로 값을 쓰는 답변 셀(수입신고번호/판매자/구매자/송품장 등,
   row3/5/7/9/11/13 col0-1)에는 도형이 전혀 없다(문단 자체가 완전히 빈
   문단, num_runs=0). 따라서 이번 구현에서는 도형이 있는 문단을 직접
   건드리는 경로가 없고, set_paragraph_text()를 그대로 안전하게 쓸 수 있다.
e) clear_placeholder_patterns/set_paragraph_text/replace_in_paragraph는
   전부 _docx_utils에서 그대로 가져와 재사용하고 새 로직을 중복 작성하지
   않았다.

=== 표0 좌표 매핑 (unique cell 기준, python-docx row/col index) ===
- row2 col0: "1. 납세의무자 상호 및 사업자등록번호" 라벨 / row3 col0: 답변 칸(빈 문단)
- row2 col1(gridSpan2): "※ 수입신고번호" 라벨 / row3 col1: 답변 칸(빈 문단)
- row4 col0: "2. 판매자의 이름과 주소" 라벨 / row5 col0: 답변 칸
- row6 col0: "3. 구매자의 이름과 주소" 라벨 / row7 col0: 답변 칸
- row8 col0: "4. 송품장번호와 발행일" 라벨 / row9 col0: 답변 칸
- row10 col0: "5. 계약번호와 계약일" 라벨 / row11 col0: 답변 칸
- row12 col0(gridSpan2): "6. 구매주문서 번호와 주문일" 라벨 / row13 col0: 답변 칸
- row14 col1: 특수관계 여부/유형/가격영향 질문 3개가 한 셀에 문단 17개로
  뭉쳐 있다(para0="(a)...특수관계에 해당합니까?", para2="질문7(a)에서...
  어느 특수관계에 해당합니까?", para11="특수관계가...가격 결정에 영향을
  미쳤습니까?"). 답변은 옆 셀(row14 col2)의 대응 문단
  (para0="□ 예\t□ 아니오", para2="[ ①～⑧ 택1 ]", para16="□ 예\t□ 아니오")
  바로 다음에 새 문단을 추가해 넣는다.
- row15 col1: 처분/사용 제한 여부(a)와 가격조건(b) 질문 2개. 답변은
  row15 col2의 para0(제한 여부 "□ 예\t□ 아니오")과 para4(가격조건
  "□ 예\t□ 아니오") 바로 다음에 새 문단을 추가해 넣는다.

special_relationship_info/restrictions는 템플릿상 is_repeated=true이지만
표0 구조상 이 서식은 한 신고서에 각각 1세트만 표현 가능하므로(체크박스가
문단 하나씩만 존재), 첫 번째 원소만 반영한다(간이수출신고서의 items 배열도
동일한 이유로 첫 원소만 반영했던 것과 같은 처리 방식).
"""

from __future__ import annotations

from typing import Any, Dict, List, Optional

from ._docx_utils import format_value


def _get(values: Dict[str, Any], key: str) -> str:
    return format_value(values.get(key))


def _get_first(values: Dict[str, Any], key: str) -> Dict[str, Any]:
    items = values.get(key) or []
    if isinstance(items, list) and items:
        return items[0]
    return {}


def _fill_blank_cell(cell, text: str) -> None:
    """답변 칸(원본에는 완전히 빈 문단 1개만 있는 셀)에 text를 채운다.

    셀의 첫 문단이 비어 있으면(원본 상태) 그 문단에 직접 쓰고, 이미 뭔가
    쓰여 있다면(재실행 등으로 이미 채워진 경우) 덮어쓰지 않고 새 문단을
    추가한다. text가 비어 있으면 아무 것도 하지 않는다(선택 필드를 빈
    문단으로 어지럽히지 않기 위함).
    """

    if not text:
        return

    if cell.paragraphs and not cell.paragraphs[0].text:
        cell.paragraphs[0].add_run(text)
    else:
        cell.add_paragraph(text)


def _insert_answer_after(cell, para_idx: int, text: str) -> None:
    """cell.paragraphs[para_idx] 문단 바로 다음에 text를 담은 새 문단을 삽입한다.

    질문/체크박스 라벨 문단 자체는 건드리지 않고, 그 바로 아래에 답변을
    삽입해 원본 라벨 서식을 보존한다. 인덱스가 존재하지 않으면(구조가
    예상과 다른 경우) 조용히 건너뛴다.
    """

    if not text:
        return

    paragraphs = cell.paragraphs
    if para_idx >= len(paragraphs):
        return

    anchor = paragraphs[para_idx]
    # insert_paragraph_before()는 호출한 문단 "앞"에 새 문단을 삽입한다.
    # 답변을 anchor "다음"에 놓으려면, anchor의 다음 문단 앞에 삽입해야
    # 한다. anchor가 셀의 마지막 문단이면 그냥 셀 끝에 추가한다.
    next_idx = para_idx + 1
    if next_idx < len(paragraphs):
        new_paragraph = paragraphs[next_idx].insert_paragraph_before(style=anchor.style)
    else:
        new_paragraph = cell.add_paragraph(style=anchor.style)
    new_paragraph.add_run(text)


def fill(doc, values: Dict[str, Any]) -> None:
    """가격신고서.docx (python-docx Document) 를 values로 채운다 (in-place).

    표0(16행 x 3열, "가격신고서(A)")에만 값을 넣는다. 나머지 7개 표는
    템플릿에 대응 필드가 없어 건드리지 않는다.
    """

    if len(doc.tables) < 1:
        raise ValueError(
            "예상한 표 구조(최소 1개 표)를 찾을 수 없습니다. "
            "참고 문서(가격신고서.docx)가 변경되었을 수 있습니다."
        )

    table = doc.tables[0]
    if len(table.rows) < 16 or len(table.columns) < 3:
        raise ValueError(
            "표0의 예상 구조(16행 x 3열)를 찾을 수 없습니다. "
            "참고 문서(가격신고서.docx)가 변경되었을 수 있습니다."
        )

    rows = table.rows

    # --- 1~6번: 납세의무자/수입신고번호/판매자/구매자/송품장/계약/구매주문서 ---
    _fill_blank_cell(rows[3].cells[0], _get(values, "taxpayer_info"))
    _fill_blank_cell(rows[3].cells[1], _get(values, "import_declaration_number"))
    _fill_blank_cell(rows[5].cells[0], _get(values, "seller_info"))
    _fill_blank_cell(rows[7].cells[0], _get(values, "buyer_info"))
    _fill_blank_cell(rows[9].cells[0], _get(values, "invoice_info"))
    _fill_blank_cell(rows[11].cells[0], _get(values, "contract_info"))
    _fill_blank_cell(rows[13].cells[0], _get(values, "purchase_order_info"))

    # --- 특수관계 여부/유형/가격영향 (row14 col2, 문단 인덱스 0/2/16 다음에 삽입) ---
    #
    # 주의: _insert_answer_after()는 매 호출 시 cell.paragraphs를 다시 읽어
    # 현재 상태 기준으로 para_idx를 해석한다. 같은 셀에 여러 번 삽입하면
    # 앞선 삽입이 그 뒤에 있는 문단들의 인덱스를 전부 한 칸씩 밀기 때문에,
    # 인덱스가 작은 것부터 순서대로 호출하면 나중 호출의 para_idx가 원본
    # 기준 좌표를 더 이상 가리키지 않게 되어 답변이 엉뚱한 위치(예: 질문
    # 라벨보다 앞)에 삽입되는 문제가 있었다. 인덱스가 "큰 것부터" 역순으로
    # 처리하면, 아직 처리하지 않은 더 작은 인덱스는 그 뒤에 일어나는 삽입의
    # 영향을 받지 않으므로 항상 원본 좌표 그대로 유효하다.
    special = _get_first(values, "special_relationship_info")
    answer_cell_relationship = rows[14].cells[2]
    _insert_answer_after(answer_cell_relationship, 16, format_value(special.get("price_influence")))
    _insert_answer_after(answer_cell_relationship, 2, format_value(special.get("relationship_type")))
    _insert_answer_after(answer_cell_relationship, 0, format_value(special.get("has_special_relationship")))

    # --- 처분/사용 제한 여부 및 가격조건 (row15 col2, 문단 인덱스 0/4 다음에 삽입) ---
    # 위와 동일한 이유로 인덱스가 큰 4번을 먼저 처리한다.
    restriction = _get_first(values, "restrictions")
    answer_cell_restriction = rows[15].cells[2]
    _insert_answer_after(answer_cell_restriction, 4, format_value(restriction.get("has_price_conditions")))
    _insert_answer_after(answer_cell_restriction, 0, format_value(restriction.get("has_restrictions")))
