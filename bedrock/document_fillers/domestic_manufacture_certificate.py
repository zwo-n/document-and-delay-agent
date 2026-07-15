"""
"최종본 생성용 문서/국내제조(포괄)확인서.docx" 서식에 값을 채워 넣는 filler.

templates/domestic_manufacture_certificate_template.json 의 field_key 구조를
따르는 values(dict)를 받아, 해당 레이아웃 기준 docx(python-docx Document
인스턴스)를 in-place로 수정한다.

=== 원본 파일 형식에 대한 사전 조치 ===
참고 문서 "국내제조(포괄)확인서.doc"는 Word 97-2003 바이너리(Composite
Document File V2) 포맷이라 python-docx(OOXML, .docx만 지원)로 직접 열 수
없다. Microsoft Word로 열어(표 구조를 보존한 채) "국내제조(포괄)확인서.docx"
로 다시 저장한 사본을 만들어 이 filler가 그 사본을 참조하도록
document_fillers/__init__.py의 REFERENCE_DOCX_FILENAMES를 수정했다. 원본
.doc 파일은 그대로 보존되어 있다. (참고: macOS 기본 제공 textutil로
변환하면 표 구조가 통째로 사라지는 문제가 있어 사용하지 않았다.)

=== 체크리스트 확인 결과 (분석 단계에서 원본 XML로 직접 확인) ===
a) 도형/텍스트박스 안 표 여부: document.xml의 <w:tbl> 재귀 전체 개수(1)와
   doc.tables 개수(1)가 정확히 일치하고 <w:txbxContent>도 0개다. 도형 안에
   숨은 표가 없다.
b) 반복 표(사본/영문판) 여부: 이 문서는 표가 1개뿐이고 사본이 없다. 다만
   그 표 1개가 34행 x 16그리드컬럼짜리 복잡한 gridSpan/vMerge 구조라, 데이터
   입력 행(공급물품 명세/재료 명세)마다 실제 gridSpan 구성이 미묘하게 다르다
   (아래 표0 좌표 매핑 참고). 공급물품 데이터 행(예: row13)과 재료 데이터
   행(예: row17)은 겉보기엔 비슷해도 열 경계가 서로 다르므로, 각 섹션의
   데이터 행에서 실제로 확인한 좌표만 사용했다.
c) X/9 반복 placeholder 여부: scan_placeholder_patterns()로 전체 스캔한 결과
   "YYYY/MM/DD" 1건만 발견됐다(작성일 문단 안, 라벨과 값이 한 문단에 있는
   구조). 그 외 X/9 연속 placeholder는 없다(이 서식은 빈 칸/빈 문단으로
   답변 영역을 표현한다). 답변은 substring 치환이 아니라 "빈 답변 셀에 새
   run/문단 추가" 또는 "라벨-값 공존 문단에서 콜론(:) 뒤에 텍스트 추가"
   방식으로 넣는다.
d) 이미지/그림 여부: 표0 전체 셀의 모든 문단을 <w:drawing>/<w:pict> 기준으로
   스캔한 결과 0건이다. 이 필러가 값을 쓰는 위치에는 도형이 전혀 없어
   insert_paragraph_before()로 문단을 분리할 필요가 없었다.
e) clear_placeholder_patterns/set_paragraph_text/replace_in_paragraph는
   전부 _docx_utils에서 그대로 가져와 재사용했다.

=== 표0 좌표 매핑 (python-docx row/col index, 34행 x 16그리드컬럼) ===
- row3 col0: "1.발급번호(Reference No.) :" 라벨(값은 콜론 뒤 같은 문단에
  이어 붙임) / row3 col5: 답변 칸(원본은 빈 문단)
- row4 col5: "년 월 일 부터 ... 년 월 일까지" / "(From YYYY/MM/DD to
  YYYY/MM/DD)" 두 문단. 라벨의 빈칸(연도/월/일) 자체가 손으로 채우는 구조라
  답변은 새 문단을 추가해 별도로 표기한다(라벨 문단의 공백을 정확히 겨냥해
  끼워넣는 방식은 무의미한 공백 문자 수 매칭에 의존하게 되어 더 위험하다고
  판단했다).
- row5~7 (3.공급하는 자 = supplier): row5 col2=상호 라벨/col8=사업자등록번호
  라벨, row6 col2=대표자성명 라벨/col8=전화번호+팩스번호 라벨(문단 2개),
  row7 col2=주소+전자우편주소 라벨(문단 2개). 답변 칸은 각 라벨 셀과 동일한
  셀에 새 문단을 추가한다(원본에 별도 답변 셀이 없고, 라벨 셀 바로 아래에
  펜으로 적어 넣는 구조이기 때문).
- row8~10 (4.공급받는 자 = recipient): row5~7과 동일한 열 구조(col2/col8).
- row12~14: 공급물품 명세(goods_statements) 헤더(row12) + 데이터 행 2개
  (row13, row14, 즉 표 상 미리 그려둔 반복 슬롯은 최대 2행). unique cell
  좌표: col0=연번, col1(gridSpan3)=품목번호, col4(gridSpan3)=품명·규격,
  col7(gridSpan2)=수량 및 단위, col9(gridSpan2)=가격, col11(gridSpan2)=
  주요 생산공정, col13(gridSpan2)="[  ]" 원산지 간이확인 물품 여부 체크박스.
  goods_statements 배열 중 앞의 최대 2개 원소만 이 두 행에 반영하고, 그
  이상은 표에 빈 행이 없어 반영하지 않는다(구조상 스킵).
- row16~22: 재료 명세(material_statements) 헤더(row16) + 데이터 행 6개
  (row17~22). unique cell 좌표: col0(gridSpan2)=공급물품 연번,
  col2(gridSpan3)=재료연번, col5=품목번호, col6(gridSpan2)=원산지재료
  해당여부, col8(gridSpan2)=품명·규격, col10(gridSpan2)=수량 및 단위,
  col12=가격, col13(gridSpan2)=비고. material_statements 배열 중 앞의
  최대 6개 원소만 이 여섯 행에 반영한다.
- row23 col0: 확인 문구 + 서명 블록. 문단 인덱스 6="작성자(Declarer) :
  (서명 또는 인)(Signature)", 7="직위(Title) :", 8="상호 및 주소(Company
  Name/Address) :", 9="작성일(Date) : 년 월 일 (YYYY/MM/DD)". 라벨과 값이
  같은 문단에 공존하므로, 각 문단 뒤에 새 문단을 추가해 값을 표기한다.

goods_statements/material_statements는 템플릿상 배열이지만 표0에 미리
그려진 데이터 행 수가 각각 2행/6행으로 고정돼 있어, 그 이상의 원소는 반영
되지 않는다(간이수출신고서의 items 배열이 표 구조상 1개만 반영 가능했던
것과 같은 종류의 서식 제약).
"""

from __future__ import annotations

from typing import Any, Dict, List

from ._docx_utils import format_value


def _get(values: Dict[str, Any], key: str) -> str:
    return format_value(values.get(key))


def _get_nested(values: Dict[str, Any], parent_key: str, child_key: str) -> str:
    parent = values.get(parent_key) or {}
    if not isinstance(parent, dict):
        return ""
    return format_value(parent.get(child_key))


def _append_paragraph(cell, text: str) -> None:
    """cell 끝에 새 문단을 추가해 text를 담는다.

    text가 비어 있으면 아무 것도 하지 않는다(선택 필드를 빈 문단으로
    어지럽히지 않기 위함). 이 서식의 답변 영역은 원본에 별도 답변 셀이
    없고 라벨 셀 바로 아래에 펜으로 적어 넣는 구조이므로, 라벨 문단은
    그대로 두고 그 아래에 새 문단을 추가하는 방식을 쓴다.
    """

    if not text:
        return
    cell.add_paragraph(text)


def _append_after_colon(paragraph, text: str) -> None:
    """라벨과 ":" 이후 빈 답변 영역이 같은 문단에 공존하는 경우, 그 문단
    끝에 이어서 text를 추가한다 (문단 자체를 새로 만들지 않고 같은 문단의
    끝에 덧붙인다). "1.발급번호(Reference No.) :" 문단처럼 라벨 뒤 빈
    공간이 그 문단의 일부인 구조를 위한 헬퍼다.

    text가 비어 있으면 아무 것도 하지 않는다.
    """

    if not text:
        return
    paragraph.add_run(" " + text)


def _fill_company_block(cell_name, cell_biz, cell_rep, cell_contact, cell_addr, info: Dict[str, Any]) -> None:
    """공급하는 자/공급받는 자 블록(상호/사업자등록번호/대표자성명/전화·팩스/
    주소·이메일) 5개 라벨 셀에 각각 답변 문단을 추가한다.

    cell_contact(전화번호+팩스번호 라벨이 문단 2개로 있는 셀)와
    cell_addr(주소+이메일 라벨이 문단 2개로 있는 셀)는 필드 2개씩을 한
    셀에 순서대로(전화->팩스, 주소->이메일) 추가한다.
    """

    if not isinstance(info, dict):
        info = {}

    _append_paragraph(cell_name, format_value(info.get("company_name")))
    _append_paragraph(cell_biz, format_value(info.get("business_registration_number")))
    _append_paragraph(cell_rep, format_value(info.get("representative_name")))
    _append_paragraph(cell_contact, format_value(info.get("phone_number")))
    _append_paragraph(cell_contact, format_value(info.get("fax_number")))
    _append_paragraph(cell_addr, format_value(info.get("address")))
    _append_paragraph(cell_addr, format_value(info.get("email")))


def _fill_goods_statement_row(row, item: Dict[str, Any]) -> None:
    """공급물품 명세 데이터 행 1개(row12 헤더와 동일한 unique cell 열 구조:
    col0=연번, col1=품목번호, col4=품명·규격, col7=수량 및 단위, col9=가격,
    col11=주요 생산공정, col13=원산지 간이확인 물품 여부)를 채운다.

    col13(원산지 간이확인 물품 여부)은 원본에 이미 "[  ]" 체크박스 placeholder
    텍스트가 있으므로, 그 문단 끝에 값을 이어 붙인다(다른 필드는 원본 셀이
    완전히 빈 문단이라 새 문단을 추가하는 방식을 쓴다).
    """

    cells = row.cells
    _append_paragraph(cells[0], format_value(item.get("serial_number")))
    _append_paragraph(cells[1], format_value(item.get("hs_code")))
    _append_paragraph(cells[4], format_value(item.get("description_specification")))
    _append_paragraph(cells[7], format_value(item.get("quantity_unit")))
    _append_paragraph(cells[9], format_value(item.get("value")))
    _append_paragraph(cells[11], format_value(item.get("production_process")))

    is_simplified = format_value(item.get("is_simplified_origin"))
    if is_simplified:
        checkbox_paragraph = cells[13].paragraphs[0]
        checkbox_paragraph.add_run(" " + is_simplified)


def _fill_material_statement_row(row, item: Dict[str, Any]) -> None:
    """재료 명세 데이터 행 1개(row16 헤더와 동일한 unique cell 열 구조:
    col0=공급물품 연번, col2=재료연번, col5=품목번호, col6=원산지재료
    해당여부, col8=품명·규격, col10=수량 및 단위, col12=가격, col13=비고)를
    채운다.
    """

    cells = row.cells
    _append_paragraph(cells[0], format_value(item.get("goods_serial_number")))
    _append_paragraph(cells[2], format_value(item.get("material_serial_number")))
    _append_paragraph(cells[5], format_value(item.get("hs_code")))
    _append_paragraph(cells[6], format_value(item.get("is_originating_material")))
    _append_paragraph(cells[8], format_value(item.get("description_specification")))
    _append_paragraph(cells[10], format_value(item.get("quantity_unit")))
    _append_paragraph(cells[12], format_value(item.get("value")))
    _append_paragraph(cells[13], format_value(item.get("remarks")))


def fill(doc, values: Dict[str, Any]) -> None:
    """국내제조(포괄)확인서.docx (python-docx Document) 를 values로 채운다
    (in-place). 이 문서는 표가 1개뿐이라 표 전체를 그대로 사용한다.
    """

    if len(doc.tables) < 1:
        raise ValueError(
            "예상한 표 구조(최소 1개 표)를 찾을 수 없습니다. "
            "참고 문서(국내제조(포괄)확인서.docx)가 변경되었을 수 있습니다."
        )

    table = doc.tables[0]
    if len(table.rows) < 24 or len(table.columns) < 15:
        raise ValueError(
            "표0의 예상 구조(최소 24행 x 15열)를 찾을 수 없습니다. "
            "참고 문서(국내제조(포괄)확인서.docx)가 변경되었을 수 있습니다."
        )

    rows = table.rows

    # --- 1. 발급번호 (라벨과 답변이 같은 문단, 콜론 뒤에 값을 이어 붙인다) ---
    reference_number_paragraph = rows[3].cells[0].paragraphs[0]
    _append_after_colon(reference_number_paragraph, _get(values, "reference_number"))

    # --- 2. 국내제조포괄확인기간 (라벨의 빈칸을 정확히 겨냥하지 않고, 답변
    # 칸에 새 문단으로 별도 표기한다) ---
    blanket_period = _get(values, "blanket_period")
    if blanket_period:
        rows[4].cells[5].add_paragraph(blanket_period)

    # --- 3. 공급하는 자 (supplier) ---
    _fill_company_block(
        cell_name=rows[5].cells[2],
        cell_biz=rows[5].cells[8],
        cell_rep=rows[6].cells[2],
        cell_contact=rows[6].cells[8],
        cell_addr=rows[7].cells[2],
        info=values.get("supplier") or {},
    )

    # --- 4. 공급받는 자 (recipient) ---
    _fill_company_block(
        cell_name=rows[8].cells[2],
        cell_biz=rows[8].cells[8],
        cell_rep=rows[9].cells[2],
        cell_contact=rows[9].cells[8],
        cell_addr=rows[10].cells[2],
        info=values.get("recipient") or {},
    )

    # --- 5. 공급물품 명세 (goods_statements, row13/row14 최대 2개 원소만 반영) ---
    goods_statements = values.get("goods_statements") or []
    goods_rows = [rows[13], rows[14]]
    for row, item in zip(goods_rows, goods_statements):
        if isinstance(item, dict):
            _fill_goods_statement_row(row, item)

    # --- 6. 재료 명세 (material_statements, row17~22 최대 6개 원소만 반영) ---
    material_statements = values.get("material_statements") or []
    material_rows = [rows[17], rows[18], rows[19], rows[20], rows[21], rows[22]]
    for row, item in zip(material_rows, material_statements):
        if isinstance(item, dict):
            _fill_material_statement_row(row, item)

    # --- 작성자/직위/상호 및 주소/작성일 (서명 블록, row23 col0 문단6~9) ---
    signature_cell = rows[23].cells[0]
    paragraphs = signature_cell.paragraphs
    if len(paragraphs) > 6:
        _append_after_colon(paragraphs[6], _get(values, "declarer"))
    if len(paragraphs) > 7:
        _append_after_colon(paragraphs[7], _get(values, "title"))
    if len(paragraphs) > 8:
        _append_after_colon(paragraphs[8], _get(values, "company_name_address"))
    if len(paragraphs) > 9:
        _append_after_colon(paragraphs[9], _get(values, "declaration_date"))
