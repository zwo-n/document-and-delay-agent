"""
"최종본 생성용 문서/관세감면신청서.docx" (관세감면(분납)/용도세율적용 신청서) 서식에
값을 채워 넣는 filler.

templates/tariff_reduction_application_template.json 의 field_key 구조를 따르는
values(dict)를 받아, 해당 레이아웃 기준 docx(python-docx Document 인스턴스)를
in-place로 수정한다.

=== 참고 문서 구조 (다른 필러들과의 핵심 차이) ===
이 서식은 표(<w:tbl>)가 하나도 없다. 모든 라벨과 placeholder가 일반 문단
(paragraph) 텍스트 안에 같은 줄로 섞여 있다 (예: "①수입신고번호: XXXXX-XX-XXXXXXX-X").
그래서 commercial_invoice/simplified_export_declaration처럼 표의 특정 셀을
찾아가는 방식이 아니라, doc.paragraphs를 인덱스로 찾아가 문단 텍스트 중
placeholder 부분(X 연속, 9 연속, YYYY/MM/DD)만 정밀하게 치환하는 방식을 쓴다.

=== "신청내용"(application_details) 반복 구조 ===
"신청내용" 섹션은 원본 서식에 이미 "란 1"과 "란 2" 두 세트가 완전히 동일한
내용으로 복제되어 있다 (간이수출신고서의 반복 사본과 같은 발상). 이 필러는
application_details 배열의 앞 2개 항목까지만 그 두 세트에 채우고, 그 이상은
채우지 않는다 (서식 자체에 3번째 사본이 없어 늘리려면 문단을 복제해야 하는데,
이 문서 타입에서는 필요성이 낮다고 판단해 범위를 2건으로 제한했다). 두 세트는
문단 인덱스가 정확히 24칸 차이로 반복되는 구조라는 것을 직접 문서를 열어
확인했다 (_ROW_OFFSET).

=== 숫자 placeholder 중복 문제와 해결 ===
"⑫수량 : 9,999,999,999 XXX ⑬신고가격 : $9,999,999,999 ⑭감면액 : \\999,999,999,999"
한 문단 안에 수량(quantity)과 신고가격(declared_price)이 정확히 같은 숫자
placeholder 문자열("9,999,999,999")을 공유한다. `str.replace(old, new, 1)`을
두 번 순서대로 호출하면 왼쪽에서부터 하나씩 순서대로 치환되므로("$" 접두사가
붙은 두 번째 것도 "$"는 그대로 남고 숫자 부분만 바뀜), 정규식 없이도 안전하게
구분해서 채울 수 있다. 감면액은 자릿수가 달라("999,999,999,999", 12자리) 서로
헷갈릴 일이 없다.

=== 스코프 제한 ===
- application_details가 2건을 넘으면 3번째 이후 항목은 채우지 않는다 (원본
  서식에 3번째 반복 사본이 없음).
- 이 서식에는 템플릿에 없는 필드(수출예정세관/수출지/감면대상별표/비고 등,
  재수출조건부·별표 감면 전용 항목)의 placeholder도 있다. 이 필러는 그 항목들을
  건드리지 않고 그대로 두며, generate_document.py가 fill() 이후 호출하는
  clear_placeholder_patterns()가 남은 placeholder를 일괄 정리한다.
- 일부 라벨(⑥용도, ⑦사후관리 세관 등 후반부 항목)의 순번 표시가 원본 서식에서
  전혀 무관한 폰트의 코드포인트(Private Use Area, 예: '\\uf000')로 깨져 있다.
  Commercial Invoice의 "Signed by" 사례와 같은 유형의 문제이지만, 여기서는
  라벨 문단 자체에 값도 같은 줄로 채워 넣어야 해서 문단을 통째로 지울 수 없다.
  값 채우기에는 영향이 없으므로 이번 범위에서는 그대로 두었다.
"""

from __future__ import annotations

import re
from typing import Any, Dict, List

from ._docx_utils import format_value, replace_in_paragraph, set_paragraph_text

# "신청내용" 첫 번째 사본(란1)의 시작 문단 인덱스와, 각 필드가 그로부터 몇 번째
# 문단에 있는지의 상대 오프셋. 참고 문서(관세감면신청서.docx)를 python-docx로
# 직접 열어 확인한 값이다 (doc.paragraphs 기준, 표가 없어 전부 본문 문단).
_ROW1_BASE = 10
# 란2가 란1보다 몇 개 문단 뒤에서 시작하는지 (란1 신청구분 문단=10, 란2
# 신청구분 문단=34 -> 24칸 차이. 두 사본이 완전히 동일한 구조로 복제되어 있어
# 이 오프셋만 더하면 란2의 같은 필드 문단을 그대로 찾을 수 있다).
_ROW_OFFSET = 24
# 서식에 미리 준비된 반복 사본 수 (란1, 란2). application_details가 이보다
# 많으면 3번째 이후는 채우지 않는다.
_MAX_APPLICATION_DETAILS = 2

# 란 하나 안에서 각 필드가 _ROW1_BASE(또는 그 + _ROW_OFFSET)로부터 떨어진
# 상대 문단 오프셋.
_OFFSET_APPLICATION_TYPE_ROW = 0   # "999 란 ⑤신청구분\t: [ X ] (A : ..., B : ..., ...)"
_OFFSET_REDUCTION_CODE = 1        # "⑥감면분납부호 : [XXXXXXXXXXXX]"
_OFFSET_HS_AND_NAME = 2           # "⑦H.S부호 : 9999999999\t⑧품\t명 : XXX..."
_OFFSET_SPECIFICATION = 3         # "⑨규\t격 : XXX..."
_OFFSET_MODEL_NAME = 4            # "⑩모 델 명: XXX..."
_OFFSET_SERIAL_NUMBER = 5         # "⑪제조일련번호 : XXX..."
_OFFSET_QUANTITY_PRICE_REDUCTION = 6  # "⑫수량 : 9,999,999,999 XXX ⑬신고가격 : $9,999,999,999 ⑭감면액 : \999,999,999,999"
_OFFSET_INSTALLATION_LOCATION = 7  # "⑮사용(설치)장소 : (주소)XXX..." (주소 첫 줄만 채움, 우편/전화는 미채움)
_OFFSET_PURPOSE = 10              # "6\uf000용\t도 : XXX..."
_OFFSET_POST_MANAGEMENT_CUSTOMS = 12  # "7\uf000사후관리 세관 : XXX"


def _get(d: Dict[str, Any], key: str) -> str:
    return format_value(d.get(key))


def _replace_first_x_run(paragraph, value: str) -> bool:
    """문단 텍스트에서 첫 번째로 나오는 "X 2개 이상 연속" 구간을 value로 치환한다.

    관세감면신청서의 대부분의 필드는 한 문단에 X placeholder가 딱 하나만
    있어서(예: "⑨규\t격 : XXXXX...XXX"), 정확한 X 개수를 문자 단위로 세는
    대신 정규식으로 첫 매칭 구간만 찾아 바꾸는 방식이 더 안전하다 (참고 문서가
    조금이라도 수정되어 X 개수가 달라져도 깨지지 않는다).
    """

    text = paragraph.text
    match = re.search(r"X{2,}", text)
    if not match:
        return False
    new_text = text[: match.start()] + value + text[match.end() :]
    set_paragraph_text(paragraph, new_text)
    return True


def _fill_application_detail(paragraphs: List[Any], base: int, row_number: int, item: Dict[str, Any]) -> None:
    """"신청내용" 한 세트(란1 또는 란2)를 item(application_details의 원소 하나)으로 채운다."""

    # ⑤신청구분: "999 란 ⑤신청구분\t: [ X ] (A : 관세면제, B : 관세감면, C : 분할납부, D : 용도세율적용)"
    # "999"는 란 번호(몇 번째 신청 항목인지) placeholder, "[ X ]"는 A/B/C/D 중 선택된 구분 코드.
    row_paragraph = paragraphs[base + _OFFSET_APPLICATION_TYPE_ROW]
    row_text = row_paragraph.text
    row_text = row_text.replace("999", str(row_number), 1)
    row_text = row_text.replace("[ X ]", f"[ {_get(item, 'application_type')} ]", 1)
    set_paragraph_text(row_paragraph, row_text)

    # ⑥감면분납부호
    replace_in_paragraph(
        paragraphs[base + _OFFSET_REDUCTION_CODE],
        "[XXXXXXXXXXXX]",
        f"[{_get(item, 'reduction_installment_code')}]",
    )

    # ⑦H.S부호 + ⑧품명: 한 문단에 숫자 placeholder(H.S부호)와 문자 placeholder(품명)가 같이 있다.
    hs_paragraph = paragraphs[base + _OFFSET_HS_AND_NAME]
    hs_text = hs_paragraph.text.replace("9999999999", _get(item, "hs_code"), 1)
    match = re.search(r"X{2,}", hs_text)
    if match:
        hs_text = hs_text[: match.start()] + _get(item, "product_name") + hs_text[match.end() :]
    set_paragraph_text(hs_paragraph, hs_text)

    # ⑨규격, ⑩모델명, ⑪제조일련번호: 각각 문단 하나에 X placeholder가 하나뿐이라 공용 헬퍼로 처리.
    _replace_first_x_run(paragraphs[base + _OFFSET_SPECIFICATION], _get(item, "specification"))
    _replace_first_x_run(paragraphs[base + _OFFSET_MODEL_NAME], _get(item, "model_name"))
    _replace_first_x_run(paragraphs[base + _OFFSET_SERIAL_NUMBER], _get(item, "serial_number"))

    # ⑫수량/⑬신고가격/⑭감면액: 수량과 신고가격이 동일한 숫자 placeholder 문자열을 공유하므로
    # (모듈 docstring 참고), str.replace(..., 1)을 순서대로 호출해 왼쪽부터 하나씩 채운다.
    qpr_paragraph = paragraphs[base + _OFFSET_QUANTITY_PRICE_REDUCTION]
    qpr_text = qpr_paragraph.text
    qpr_text = qpr_text.replace("9,999,999,999", format_value(item.get("quantity")), 1)
    qpr_text = qpr_text.replace("9,999,999,999", format_value(item.get("declared_price")), 1)
    qpr_text = qpr_text.replace("999,999,999,999", format_value(item.get("reduction_amount")), 1)
    set_paragraph_text(qpr_paragraph, qpr_text)

    # ⑮사용(설치)장소: 주소 placeholder가 두 문단(줄바꿈)에 걸쳐 있는데, 이 필드는 템플릿상
    # 문자열 하나라 첫 줄에만 값을 채운다. 두 번째 줄(우편/전화 placeholder)은 건드리지 않고
    # generate_document.py의 clear_placeholder_patterns()가 일괄 정리하도록 둔다.
    _replace_first_x_run(paragraphs[base + _OFFSET_INSTALLATION_LOCATION], _get(item, "installation_location"))

    # ⑥용도, ⑦사후관리 세관 (후반부 라벨, 순번 표시가 깨진 폰트로 되어 있으나 값 채우기와는 무관)
    _replace_first_x_run(paragraphs[base + _OFFSET_PURPOSE], _get(item, "purpose"))
    _replace_first_x_run(
        paragraphs[base + _OFFSET_POST_MANAGEMENT_CUSTOMS], _get(item, "post_management_customs")
    )


def fill(doc, values: Dict[str, Any]) -> None:
    """관세감면신청서.docx (python-docx Document) 를 values로 채운다 (in-place)."""

    paragraphs = doc.paragraphs
    if len(paragraphs) < 60:
        raise ValueError(
            "예상한 문단 구조(최소 60개 문단)를 찾을 수 없습니다. "
            "참고 문서(관세감면신청서.docx)가 변경되었을 수 있습니다."
        )

    # ①수입신고번호 / ②신고일자 (한 문단에 같이 있음)
    header_paragraph = paragraphs[3]
    replace_in_paragraph(header_paragraph, "XXXXX-XX-XXXXXXX-X", _get(values, "import_declaration_number"))
    replace_in_paragraph(header_paragraph, "YYYY/MM/DD", _get(values, "declaration_date"))

    # ③신청인: 템플릿상 상호/성명/주소/통관고유부호/사업자등록번호를 모두 포함한 단일 문자열
    # 필드라, 라벨 뒤 전체를 통째로 교체한다 (라벨 자체는 보존).
    set_paragraph_text(paragraphs[5], "③신  청  인 : " + _get(values, "applicant"))

    # ④사업의 종류
    _replace_first_x_run(paragraphs[6], _get(values, "business_type"))

    # 신청내용 (란1, 란2에 순서대로 채움. 서식에 준비된 사본이 2개뿐이라 그 이상은 채우지 않음)
    details = values.get("application_details") or []
    for i, item in enumerate(details[:_MAX_APPLICATION_DETAILS]):
        base = _ROW1_BASE + _ROW_OFFSET * i
        _fill_application_detail(paragraphs, base, i + 1, item)

    # ※승인일자 / ※담당자
    replace_in_paragraph(paragraphs[58], "YYYY/MM/DD", _get(values, "approval_date"))
    _replace_first_x_run(paragraphs[59], _get(values, "handler"))
