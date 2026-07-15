"""
"최종본 생성용 문서/포장명세서.docx" 서식에 값을 채워 넣는 filler.

templates/packing_list_template.json 의 field_key 구조를 따르는 values(dict)를
받아, 해당 레이아웃 기준 docx(python-docx Document 인스턴스)를 in-place로
수정한다.

=== 참고 문서 구조 (분석 단계에서 XML로 직접 확인) ===
간이수출신고서.docx와 달리 이 문서는 구조가 단순하다.

- doc.tables == 1개, document.xml 안의 <w:tbl> 재귀 전체 개수도 1개로 정확히
  일치한다. <w:txbxContent>(도형/텍스트박스) 요소도 0개다. 즉 도형 안에
  숨어있는 표가 없다(체크리스트 a 해당 없음).
- 사본(국문판/영문판 등) 반복도 없어 표 변형(gridSpan 차이) 문제도 없다
  (체크리스트 b 해당 없음).
- 이 문서는 애초에 "빈 서식"이라 XXXXXXXX/999999/YYYY.MM.DD류 placeholder
  자체가 존재하지 않는다(scan_placeholder_patterns 결과 0건, 체크리스트 c
  해당 없음). 라벨(①Seller, ②Consignee 등)만 있고 그 옆/아래에 실제 값이
  들어갈 placeholder 문자열이 없으므로, 가치 채우기는 substring 치환이 아니라
  "라벨 문단 뒤에 새 문단을 추가"하는 방식으로 진행한다.
- <w:drawing>, <w:pict>, blip, oleObject 전부 0건으로 이미지/도형은 없다
  (체크리스트 d 해당 없음). "Signed by" 옆의 "ꊉꊘ"(U+A289, U+A298, 이족문자
  폰트 "Microsoft Yi Baiti"로 렌더링되는 도장 대체 글리프)는 진짜 그림이
  아니라 특수 폰트 텍스트이므로 clear_placeholder_patterns 대상도 아니고
  건드릴 필요도 없다. 값은 그 문단들 뒤에 새 문단을 추가해서 넣는다(항상
  라벨/도장 문단 자체는 그대로 두고 새 문단만 덧붙이는 방식으로, 간이수출
  신고서 필러의 "도형 문단은 건드리지 않고 앞/뒤에 새 문단을 추가" 원칙을
  그대로 따른다).

표는 9행 x 7열(tblGrid 폭 1777/1851/561/1492/1250/1435/1265 twips, 누적
1777/3628/4189/5681/6931/8366/9631)이며 셀 구성은 다음과 같다.

- row0: col0-2(gridSpan3)=①Seller, col3-6(gridSpan4)=⑦Invoice No. and date
- row1-2: col0-2(gridSpan3, vMerge)=②Consignee(세로 병합, 실제 콘텐츠는
  row1에 있음). row1 col3-6(gridSpan4)=⑧Buyer(if other than consignee)
- row2-5: col3-6(gridSpan4, vMerge)=⑨Other references(세로 병합, 실제
  콘텐츠는 row2에 있음)
- row3: col0-2=③Departure date
- row4: col0-2=④Vessel/flight[tab]⑤From (한 문단에 탭으로 라벨 2개 결합)
- row5: col0-2=⑥To
- row6: 헤더 행. col0=⑩Shipping Marks, col1=⑪No.&kind of packages,
  col2-3(gridSpan2)=⑫Goods description, col4=⑬Quantity or net weight,
  col5=⑭Gross Weight, col6=⑮Measurement
- row7: col0-6(gridSpan7) 통짜 빈 셀 1개. 품목별 개별 행이 미리 그려져 있는
  게 아니라, 이 큰 셀 안에 탭으로 열을 맞춰 여러 줄(품목마다 한 문단)을
  채우는 방식의 서식이다. 열 경계에 맞춘 탭 스톱(1777/3628/5681/6931/8366,
  = header row의 col1/col2/col4/col5/col6 시작 위치)을 지정해 넣는다.
- row8: col0-3(gridSpan4)은 라벨/값 없이 원본부터 비어있는 여백 칸(템플릿에도
  대응 필드가 없다, 서식상 의도된 빈 칸이므로 건드리지 않는다). col4-6
  (gridSpan3)="Signed by" + 도장 대체 글리프 문단 2개.

품명 등 상세(packing_details) 배열은 값이 여러 개(N개) 들어올 수 있는 유일한
반복 필드이며, row7의 통짜 셀에 항목당 한 문단씩 추가한다. 그 외 스칼라
필드는 모두 단일 슬롯이라 값이 1개만 반영된다.
"""

from __future__ import annotations

from typing import Any, Dict, List

from docx.enum.text import WD_TAB_ALIGNMENT
from docx.shared import Twips

from ._docx_utils import format_value

# row7(품목 상세 통짜 셀) 안에서 header row(row6)의 열 경계에 맞춰 값을 정렬하기
# 위한 탭 스톱 위치(twips). tblGrid 누적 폭 1777/3628/4189/5681/6931/8366/9631
# 중, "Goods description"이 col2-3을 gridSpan2로 합쳐 쓰므로 그 다음 열
# 경계(col2 시작=3628)에서 바로 그 다음 열 경계(col4 시작=5681)로 건너뛴다.
_PACKING_DETAIL_TAB_STOPS_TWIPS: List[int] = [1777, 3628, 5681, 6931, 8366]

# "④Vessel/flight[tab]⑤From" 라벨 문단에 실제로 걸려있는 탭 스톱 위치(twips).
# 원본 문서 XML에서 그대로 확인한 값이며, 값 문단도 라벨과 동일한 위치에서
# 탭이 끊기도록 이 값을 재사용한다.
_VESSEL_FROM_TAB_STOP_TWIPS = 2308


def _get(values: Dict[str, Any], key: str) -> str:
    return format_value(values.get(key))


def _add_value_paragraph(cell, text: str, *, tab_stops_twips: List[int] | None = None) -> None:
    """cell의 마지막에 새 문단을 추가해 text를 담는다 (라벨 문단은 그대로 둔다).

    text가 비어 있으면 아무 것도 하지 않는다(값이 없는 선택 필드를 빈 문단으로
    어지럽히지 않기 위함). 새 문단은 cell의 기존 첫 문단(라벨)과 같은 스타일을
    사용해 서식을 맞춘다.
    """

    if not text:
        return

    label_paragraph = cell.paragraphs[0] if cell.paragraphs else None
    style = label_paragraph.style if label_paragraph is not None else None

    new_paragraph = cell.add_paragraph(style=style)
    if tab_stops_twips:
        for pos in tab_stops_twips:
            new_paragraph.paragraph_format.tab_stops.add_tab_stop(Twips(pos), WD_TAB_ALIGNMENT.LEFT)
    new_paragraph.add_run(text)


def _fill_packing_details(cell, packing_details: List[Dict[str, Any]]) -> None:
    """row7(품목 상세 통짜 셀)에 packing_details 배열 항목마다 한 문단씩 추가한다.

    각 문단은 header row(row6)의 열 경계에 맞춘 탭 스톱을 사용해 Shipping
    Marks / No.&kind of packages / Goods description / Quantity or net weight /
    Gross Weight / Measurement 6개 값을 탭으로 구분해 담는다.
    """

    for detail in packing_details:
        line = "\t".join(
            [
                format_value(detail.get("shipping_marks")),
                format_value(detail.get("package_info")),
                format_value(detail.get("goods_description")),
                format_value(detail.get("quantity_or_net_weight")),
                format_value(detail.get("gross_weight")),
                format_value(detail.get("measurement")),
            ]
        )
        _add_value_paragraph(cell, line, tab_stops_twips=_PACKING_DETAIL_TAB_STOPS_TWIPS)


def fill(doc, values: Dict[str, Any]) -> None:
    """포장명세서.docx (python-docx Document) 를 values로 채운다 (in-place).

    이 문서는 표가 1개뿐이고 반복 사본/도형 안 표가 없어 간이수출신고서
    filler처럼 여러 표를 순회하며 분류할 필요가 없다. 각 필드가 어느
    (row, col)에 있는지는 분석 단계에서 XML로 직접 확인한 고정 좌표를 쓴다.
    병합된 셀(vMerge/gridSpan)은 실제 콘텐츠가 있는 첫 행/열 좌표만 사용한다
    (그 외 좌표는 python-docx 상 동일한 내부 <w:tc> 엘리먼트를 공유하므로 값을
    두 번 추가하지 않기 위해 건드리지 않는다).
    """

    table = doc.tables[0]
    if len(table.rows) < 9 or len(table.columns) < 7:
        raise ValueError(
            "예상한 표 구조(9행 x 7열)를 찾을 수 없습니다. "
            "참고 문서(포장명세서.docx)가 변경되었을 수 있습니다."
        )

    rows = table.rows

    # --- row0: ①Seller / ⑦Invoice No. and date ---
    _add_value_paragraph(rows[0].cells[0], _get(values, "seller"))
    _add_value_paragraph(rows[0].cells[3], _get(values, "invoice_info"))

    # --- row1: ②Consignee(세로 병합, 콘텐츠는 row1에 있음) / ⑧Buyer ---
    _add_value_paragraph(rows[1].cells[0], _get(values, "consignee"))
    _add_value_paragraph(rows[1].cells[3], _get(values, "buyer"))

    # --- row2: ⑨Other references(세로 병합, 콘텐츠는 row2에 있음) ---
    _add_value_paragraph(rows[2].cells[3], _get(values, "other_references"))

    # --- row3: ③Departure date ---
    _add_value_paragraph(rows[3].cells[0], _get(values, "departure_date"))

    # --- row4: ④Vessel/flight[tab]⑤From. 라벨과 동일한 탭 위치를 써서 값도
    # vessel_flight[tab]departure_place 형태로 정렬한다. ---
    vessel_from_line = "\t".join([_get(values, "vessel_flight"), _get(values, "departure_place")])
    if vessel_from_line.strip("\t"):
        _add_value_paragraph(
            rows[4].cells[0], vessel_from_line, tab_stops_twips=[_VESSEL_FROM_TAB_STOP_TWIPS]
        )

    # --- row5: ⑥To ---
    _add_value_paragraph(rows[5].cells[0], _get(values, "destination"))

    # --- row7: 품목 상세(packing_details) 통짜 셀. row6은 헤더라 건드리지 않는다. ---
    packing_details = values.get("packing_details") or []
    if isinstance(packing_details, list) and packing_details:
        _fill_packing_details(rows[7].cells[0], packing_details)

    # --- row8: col0-3은 원본부터 라벨/값 없이 비어있는 여백 칸(서식상 의도된
    # 빈 칸)이라 건드리지 않는다. col4-6="Signed by" + 도장 글리프 뒤에 서명값을
    # 새 문단으로 추가한다. ---
    _add_value_paragraph(rows[8].cells[4], _get(values, "signature"))
