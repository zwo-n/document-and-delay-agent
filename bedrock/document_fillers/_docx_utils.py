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

from typing import Any, Iterable, Iterator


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
    """

    seen = set()
    for row in table.rows:
        for cell in row.cells:
            tc_id = id(cell._tc)
            if tc_id in seen:
                continue
            seen.add(tc_id)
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


def find_paragraph_indices(paragraphs: Iterable, *, contains_all: Iterable[str]) -> list:
    """문서 본문 paragraphs 중, 전달된 문자열들을 모두 포함하는 문단의 인덱스 목록을 반환한다."""

    needles = list(contains_all)
    indices = []
    for i, p in enumerate(paragraphs):
        text = p.text
        if all(needle in text for needle in needles):
            indices.append(i)
    return indices
