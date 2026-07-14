"""
docx 필드 채우기(filler) 함수들이 공통으로 사용하는 저수준 유틸리티.

python-docx는 하나의 문단(paragraph)이 여러 개의 run으로 쪼개져 저장되는 경우가
많다 (예: PDF/한글 문서를 docx로 변환할 때 글자 단위로 run이 나뉘는 경우).
"XXXXXXXX-9-99-9-99-9" 같은 placeholder가 여러 run에 걸쳐 있으면 특정 run의
text만 바꿔서는 치환이 되지 않으므로, 이 모듈은 문단의 "전체 텍스트" 기준으로
치환한 뒤 그 결과를 첫 번째 run에 몰아넣고 나머지 run은 비우는 방식을 쓴다.
이 방식은 문단 내 세부 서식(굵기/색상 등이 run마다 다른 경우)을 보존하지는
못하지만, 이번 프로젝트의 참고 문서들은 이런 placeholder 문단에 대해 실질적으로
동일한 서식만 쓰고 있어 실용적인 절충안이다.
"""

from __future__ import annotations

import re
from typing import Any, Iterable, Iterator, List, Optional, Pattern

from docx.oxml.ns import qn
from docx.table import Table
from docx.text.paragraph import Paragraph


def _reset_character_spacing(run) -> None:
    """run의 rPr에 있는 문자 간격(character spacing, <w:spacing>) 설정을 제거한다.

    참고 문서의 라벨 run(예: "제조자" 2~3글자)에는 좁은 칸에 글자를 맞춰 넣기 위해
    강한 음수 자간(예: w:spacing="-77", 약 -3.85pt)이 걸려 있는 경우가 있다.
    set_paragraph_text()가 문단 전체 텍스트를 이 run에 몰아넣으면, 원래 2~3글자에만
    맞춰 튜닝된 음수 자간이 훨씬 긴 교체 문자열 전체에 적용되어 글자가 서로 겹쳐
    보이는 문제가 생긴다 (도형/텍스트박스 문제가 아니라 순수 문자 서식 문제).

    자간은 원본의 특정 glyph 시퀀스 길이에 맞춰 튜닝된 값이므로, 텍스트를 통째로
    교체하는 시점에는 더 이상 유효하지 않다고 보는 것이 안전하다. 따라서
    set_paragraph_text()가 호출될 때마다 무조건 제거한다.
    """

    rPr = run._element.find(qn("w:rPr"))
    if rPr is None:
        return
    spacing = rPr.find(qn("w:spacing"))
    if spacing is not None:
        rPr.remove(spacing)


def _run_has_graphic(run) -> bool:
    """run 안에 도형/이미지/텍스트박스(<w:drawing>, VML <w:pict>) 등 텍스트가
    아닌 그래픽 콘텐츠가 들어있는지 확인한다.

    `run.text = ""`(python-docx의 CT_R.text setter)는 내부적으로
    `clear_content()`를 호출해 `<w:rPr>`를 제외한 run의 모든 자식 요소를
    지운다. run에 텍스트(<w:t>)만 있다면 문제가 없지만, 도형이 함께 들어있는
    run에 대해 호출하면 도형 자체가 통째로 삭제되어 버린다 (예: "모델·규격"
    셀 위에 얹힌 플로팅 텍스트박스가 흔적도 없이 사라지는 문제). 이런 run은
    set_paragraph_text()에서 절대 비우면 안 된다.
    """

    # ".//"(재귀 검색)를 써야 한다: 도형이 <w:r>의 직계 자식이 아니라
    # <mc:AlternateContent><mc:Choice>/<mc:Fallback> 아래에 감싸여 있는 경우가
    # 흔하다 (Word가 신버전 렌더링(Choice)과 구버전 호환용 VML 렌더링(Fallback)을
    # 동시에 저장하기 때문). 직계 자식만 보는 find()로는 이런 run을 그래픽이
    # 없는 일반 텍스트 run으로 오판해 통째로 지워버리게 된다.
    return run._r.find(".//" + qn("w:drawing")) is not None or run._r.find(".//" + qn("w:pict")) is not None


def set_paragraph_text(paragraph, new_text: str) -> None:
    """문단의 전체 텍스트를 new_text로 교체한다 (기존 run 서식은 대표 run 기준으로 유지).

    도형(<w:drawing>)이나 VML 이미지(<w:pict>)를 담고 있는 run은 절대 비우거나
    텍스트를 덮어쓰지 않는다 (_run_has_graphic 참고: run.text 대입이
    clear_content()를 호출해 도형 자체를 삭제해버리기 때문). new_text는
    도형이 없는 run 중 첫 번째 run에 넣고, 그 외 도형이 없는 run들만 비운다.
    문단에 도형이 없는 run이 하나도 없으면(전부 도형뿐인 문단) 새 run을
    추가해 텍스트를 담는다.

    대표 run에 남아있을 수 있는 문자 간격(자간) 설정은 원본 텍스트 길이에 맞춰
    튜닝된 값이라 새 텍스트에는 맞지 않을 수 있으므로 함께 제거한다
    (자간 겹침으로 인한 텍스트 오버랩 방지, 자세한 설명은 _reset_character_spacing 참고).
    """

    text_runs = [run for run in paragraph.runs if not _run_has_graphic(run)]

    if text_runs:
        text_runs[0].text = new_text
        _reset_character_spacing(text_runs[0])
        for run in text_runs[1:]:
            run.text = ""
    else:
        paragraph.add_run(new_text)


def replace_in_paragraph(paragraph, old: str, new: str) -> bool:
    """문단 전체 텍스트에서 old 부분 문자열을 찾아 new로 치환한다.

    old가 문단 텍스트에 없으면 아무 것도 하지 않고 False를 반환한다.
    여러 run에 걸쳐 있는 placeholder도 문단 전체 텍스트 기준으로 매칭하므로
    안전하게 치환할 수 있다.
    """

    text = paragraph.text
    if old not in text:
        return False
    set_paragraph_text(paragraph, text.replace(old, new))
    return True


def replace_in_cell(cell, old: str, new: str) -> bool:
    """셀(table cell) 내 모든 문단을 순회하며 old -> new 치환을 시도한다."""

    replaced = False
    for paragraph in cell.paragraphs:
        if replace_in_paragraph(paragraph, old, new):
            replaced = True
    return replaced


def unique_cells(table) -> Iterator[Any]:
    """병합된 셀은 여러 (row, col) 좌표가 동일한 내부 <w:tc> 요소를 공유한다.

    같은 셀을 중복 처리하지 않도록, 내부 XML 요소(tc) 기준으로 중복 제거한
    셀 목록을 순회한다.

    주의: 중복 판별 키로 `id(cell._tc)`(메모리 주소)를 쓰면 안 된다. `row.cells`가
    매번 새로운 _Cell 래퍼 객체를 생성하기 때문에, 이전 래퍼가 이 함수 실행 중
    가비지 컬렉션되면 파이썬이 그 id를 다른 객체에 재사용할 수 있어 서로 다른
    셀이 "이미 처리한 셀"로 잘못 판정될 수 있다 (실행마다 결과가 달라지는
    비결정적 버그의 원인). 대신 `_tc` 엘리먼트 객체 자체를 set에 담아 강한
    참조를 유지한 채 동일성(identity)으로 비교한다.
    """

    seen = set()
    for row in table.rows:
        for cell in row.cells:
            tc = cell._tc
            if tc in seen:
                continue
            seen.add(tc)
            yield cell


def format_value(value: Any) -> str:
    """숫자는 천 단위 구분 쉼표를 넣어 문자열로, 그 외에는 그대로 str()로 변환한다.

    None은 빈 문자열로 처리한다 (검증되지 않은 값이 None으로 들어와도
    문서 생성 자체가 죽지 않도록 방어).
    """

    if value is None:
        return ""
    if isinstance(value, bool):
        return str(value)
    if isinstance(value, int):
        return f"{value:,}"
    if isinstance(value, float):
        # 소수점 이하가 0이면 정수처럼, 아니면 소수 그대로 표기
        if value == int(value):
            return f"{int(value):,}"
        return f"{value:,}"
    return str(value)


# 프로젝트 참고 문서들에서 공통적으로 쓰이는 미채움(unfilled) placeholder 패턴.
#
# 아래 "그룹 패턴"들을 개별(단일 구간) 패턴보다 먼저 목록에 두는 것이 중요하다.
# "XXXXXXXX-9-99-9-99-9"나 "999,999,999.99" 같은 구조화된 placeholder는 X/9가
# 2~3개 미만인 짧은 구간(예: "9", "99")을 포함할 수 있어, 개별 패턴만 적용하면
# 그 짧은 구간은 놓치고 구분자(하이픈/콤마/점)만 파편으로 남는다
# (예: "-9-99-9-99-9", ",,,", "$,,,,, ₩,,,"). 그룹 패턴이 구분자로 이어진
# X/9 시퀀스 전체를 하나의 placeholder로 인식해 통째로 지우도록 하여 이를 막는다.
#
# - 하이픈으로 구분된 구조화된 placeholder 그룹(통관고유부호, 사업자등록번호,
#   세번부호 등): "XXXXXXXX-9-99-9-99-9", "999-99-99999", "9999.99-9999".
# - 콤마/점으로 구분된 숫자 placeholder 그룹(금액/수량 등): "999,999,999",
#   "9,999,999,999.99", "999.999,999.999". 통화 기호($, ₩, \(원화 역슬래시
#   표기))나 공백이 앞에 붙는 경우도 있어 그 부분도 함께 매칭해 지운다.
# - "X"가 2개 이상 연속: 그 외 단독 문자열 placeholder.
# - "9"가 3개 이상 연속: 그 외 단독 숫자 placeholder. 실제 금액/수량 값에도
#   "99"(2연속)는 흔히 등장할 수 있어(예: 199,900원) 오탐을 줄이기 위해
#   숫자는 3연속 이상만 placeholder로 간주한다.
# - YYYY/MM/DD, YY.MM.DD 류: 날짜 placeholder (구분자 '/', '-', '.' 모두 허용)
DEFAULT_PLACEHOLDER_PATTERNS: List[str] = [
    r"(?<!\d)[$₩￦\\]?\s?(?:X+|9+)(?:[,.-](?:X+|9+)){1,}",
    r"X{2,}",
    r"9{3,}",
    r"YYYY[/\-.]MM[/\-.]DD",
    r"YY[/\-.]MM[/\-.]DD",
]


def _iter_tables_recursive(tables: Iterable) -> Iterator[Any]:
    """표 안에 중첩된 표(nested table)까지 포함해 모든 표를 순회한다."""

    for table in tables:
        yield table
        for cell in unique_cells(table):
            if cell.tables:
                yield from _iter_tables_recursive(cell.tables)


def _iter_floating_shape_tables(doc) -> Iterator[Any]:
    """플로팅 도형/텍스트박스(예: 페이지에 절대 위치로 얹힌 도형) 안에 들어있는
    표를 찾아 docx.table.Table로 감싸서 순회한다.

    참고 문서 중 일부(간이수출신고서.docx의 "모델·규격", "세관기재란" 등)는
    표처럼 보이는 내용이 실제로는 일반 표 셀이 아니라, 문단(<w:p>) 안에
    <mc:AlternateContent>(신버전 Word용 Choice / 구버전용 Fallback 이중 구조)로
    감싸인 플로팅 도형이고, 그 도형의 <w:txbxContent>(도형 내부 콘텐츠) 안에
    또 다른 <w:tbl>이 통째로 들어있는 구조다.

    이런 도형 내부 표는 python-docx의 `doc.tables`(최상위 표 목록)에 전혀
    포함되지 않는 별도의 XML 서브트리라서, `doc.tables`에서 시작하는
    `_iter_tables_recursive()`로는 절대 도달할 수 없다. 이 때문에 이런 도형
    안에 있는 placeholder(예: "모델·규격" 셀의 XXXX 블록)가 clear_placeholder_
    patterns()의 순회에서 완전히 누락되는 문제가 있었다. 이 함수는 문서 본문
    전체에서 <w:txbxContent> 엘리먼트를 직접 찾아 그 바로 아래(direct child)에
    있는 <w:tbl>들을 Table로 감싸서 반환함으로써 그 구멍을 메운다.

    Choice와 Fallback 양쪽에 동일한 내용이 중복 저장되어 있으므로(Word가 실행
    버전에 따라 한쪽만 렌더링), 양쪽 다 순회해서 지워야 어느 Word 버전에서
    열어도 placeholder가 남지 않는다.
    """

    body = doc.element.body
    txbx_contents = body.findall(".//{*}txbxContent")
    for txbx in txbx_contents:
        # 직계 자식(top-level) <w:tbl>만 취한다. 표 안에 중첩된 표는
        # _iter_tables_recursive()가 해당 표의 셀을 통해 알아서 재귀 처리하므로,
        # 여기서 ".//"(모든 하위)로 찾으면 같은 중첩 표를 중복으로 yield하게 된다.
        for tbl_el in txbx.findall("./" + qn("w:tbl")):
            yield Table(tbl_el, doc)


def _iter_floating_shape_paragraphs(doc) -> Iterator[Any]:
    """플로팅 도형/텍스트박스 안에서, 표에 속하지 않고 직접 위치한 문단
    (<w:txbxContent>의 직계 자식 <w:p>)을 찾아 Paragraph로 감싸서 순회한다.

    도형 내부에 표 없이 문단만 있는 경우(예: 단순 안내문 텍스트박스)를 위한
    보충 경로. _iter_floating_shape_tables()가 표 내부는 이미 커버하므로,
    여기서는 txbxContent의 "직계" 문단만 다뤄 중복 순회를 피한다.
    """

    body = doc.element.body
    txbx_contents = body.findall(".//{*}txbxContent")
    for txbx in txbx_contents:
        for p_el in txbx.findall("./" + qn("w:p")):
            yield Paragraph(p_el, doc)


def iter_all_paragraphs(doc) -> Iterator[Any]:
    """문서 본문 문단 + 모든 표의 셀(중첩 표 포함) 문단 + 플로팅 도형/텍스트박스
    내부(표 포함)의 문단까지 전부 순회한다.

    generate_document.py의 validate_generated_document() 등 문서 전체 텍스트를
    검사해야 하는 다른 모듈에서도 재사용할 수 있도록 공개(public) 함수로 둔다.
    """

    for paragraph in doc.paragraphs:
        yield paragraph

    for table in _iter_tables_recursive(doc.tables):
        for cell in unique_cells(table):
            for paragraph in cell.paragraphs:
                yield paragraph

    for table in _iter_tables_recursive(list(_iter_floating_shape_tables(doc))):
        for cell in unique_cells(table):
            for paragraph in cell.paragraphs:
                yield paragraph

    yield from _iter_floating_shape_paragraphs(doc)


def scan_placeholder_patterns(
    doc,
    patterns: Optional[Iterable[str]] = None,
) -> List[str]:
    """문서 전체를 순회하며 placeholder 패턴에 매칭되는 문자열을 찾아 목록으로 반환한다
    (문서는 수정하지 않는다, 읽기 전용 스캔).

    Args:
        doc: python-docx Document 인스턴스.
        patterns: 매칭할 정규식 패턴(문자열) 목록. 생략하면
            DEFAULT_PLACEHOLDER_PATTERNS를 사용한다.

    Returns:
        매칭된 placeholder 문자열 목록 (문서 내 등장 순서, 중복 포함).
    """

    compiled: List[Pattern[str]] = [re.compile(p) for p in (patterns or DEFAULT_PLACEHOLDER_PATTERNS)]
    found: List[str] = []

    for paragraph in iter_all_paragraphs(doc):
        text = paragraph.text
        if not text:
            continue
        for pattern in compiled:
            found.extend(match.group(0) for match in pattern.finditer(text))

    return found


def clear_placeholder_patterns(
    doc,
    patterns: Optional[Iterable[str]] = None,
    replacement: str = "",
) -> int:
    """문서 전체(본문 문단 + 모든 표의 셀, 중첩 표 포함)를 순회하며, 값이 채워지지
    않고 원본 그대로 남아있는 placeholder 패턴을 찾아 replacement로 치환한다.

    simplified_export_declaration 등 일부 filler는 문서 내 일부 사본 페이지만
    채우고 나머지는 원본 placeholder(XXXXXXXX, 999999, YYYY/MM/DD 등)를 그대로
    남겨둔다. 이 함수는 그런 잔여 placeholder를 문서 생성 마지막 단계에서
    일괄적으로 정리(빈 문자열 등으로 치환)하는 용도로 쓴다.

    Args:
        doc: python-docx Document 인스턴스 (in-place로 수정된다).
        patterns: 매칭할 정규식 패턴(문자열) 목록. 생략하면
            DEFAULT_PLACEHOLDER_PATTERNS(연속된 X, 연속된 9, YYYY/MM/DD류 날짜)를
            사용한다.
        replacement: 매칭된 placeholder를 대체할 문자열. 기본값은 빈 문자열("")로,
            placeholder를 지워서 빈 칸으로 남긴다.

    Returns:
        치환이 실제로 일어난 총 횟수 (문단/셀 전체에 걸친 매칭 합계).
    """

    compiled: List[Pattern[str]] = [re.compile(p) for p in (patterns or DEFAULT_PLACEHOLDER_PATTERNS)]
    total_replacements = 0

    def _clean_paragraph(paragraph) -> None:
        nonlocal total_replacements
        text = paragraph.text
        if not text:
            return
        new_text = text
        for pattern in compiled:
            new_text, n = pattern.subn(replacement, new_text)
            total_replacements += n
        if new_text != text:
            set_paragraph_text(paragraph, new_text)

    for paragraph in iter_all_paragraphs(doc):
        _clean_paragraph(paragraph)

    return total_replacements


def find_paragraph_indices(paragraphs: Iterable, *, contains_all: Iterable[str]) -> list:
    """문서 본문 paragraphs 중, 전달된 문자열들을 모두 포함하는 문단의 인덱스 목록을 반환한다."""

    needles = list(contains_all)
    indices = []
    for i, p in enumerate(paragraphs):
        text = p.text
        if all(needle in text for needle in needles):
            indices.append(i)
    return indices
