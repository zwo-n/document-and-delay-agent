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


def set_paragraph_text(paragraph, new_text: str) -> None:
    """문단의 전체 텍스트를 new_text로 교체한다 (기존 run 서식은 첫 run 기준으로 유지)."""

    if paragraph.runs:
        paragraph.runs[0].text = new_text
        for run in paragraph.runs[1:]:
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
# - "X"가 2개 이상 연속: 문자열 placeholder (예: XXXXXXXX-9-99-9-99-9의 X 부분)
# - "9"가 3개 이상 연속: 숫자 placeholder (예: 999999). 실제 금액/수량 값에도
#   "99"(2연속)는 흔히 등장할 수 있어(예: 199,900원) 오탐을 줄이기 위해
#   숫자는 3연속 이상만 placeholder로 간주한다.
# - YYYY/MM/DD, YY.MM.DD 류: 날짜 placeholder (구분자 '/', '-', '.' 모두 허용)
DEFAULT_PLACEHOLDER_PATTERNS: List[str] = [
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


def iter_all_paragraphs(doc) -> Iterator[Any]:
    """문서 본문 문단 + 모든 표의 셀(중첩 표 포함) 문단을 모두 순회한다.

    generate_document.py의 validate_generated_document() 등 문서 전체 텍스트를
    검사해야 하는 다른 모듈에서도 재사용할 수 있도록 공개(public) 함수로 둔다.
    """

    for paragraph in doc.paragraphs:
        yield paragraph

    for table in _iter_tables_recursive(doc.tables):
        for cell in unique_cells(table):
            for paragraph in cell.paragraphs:
                yield paragraph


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
