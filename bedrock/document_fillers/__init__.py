"""
doc_type(영문 key)별 docx 필드 채우기(filler) 함수 레지스트리.

각 filler 함수는 (docx.Document 인스턴스, values: dict) -> None 형태로,
templates/{doc_type}_template.json 의 field_key 구조를 따르는 values를 받아
python-docx Document 객체를 in-place로 수정한다(파일 저장은 호출부 책임).

새 문서 타입을 추가하려면:
1. templates/{doc_type}_template.json 이 이미 있어야 한다 (기능 1로 생성).
2. "최종본 생성용 문서/" 에 해당 문서의 레이아웃 기준 docx가 있어야 한다.
3. document_fillers/{doc_type}.py 에 fill(doc, values) 함수를 작성한다.
4. 이 파일의 FILLERS, REFERENCE_DOCX_FILENAMES 에 등록한다.

현재는 simplified_export_declaration(간이수출신고서), commercial_invoice(상업송장),
tariff_reduction_application(관세감면신청서) 3종이 구현되어 있다. 나머지 문서
타입은 아직 filler가 없어 generate_document() 호출 시 NotImplementedError가
발생한다 (팀원 각자 파트에서 추가할 예정).
"""

from __future__ import annotations

from typing import Callable, Dict

from . import bill_of_lading as _bill_of_lading
from . import commercial_invoice as _commercial_invoice
from . import domestic_manufacture_certificate as _domestic_manufacture_certificate
from . import export_declaration as _export_declaration
from . import packing_list as _packing_list
from . import price_declaration as _price_declaration
from . import simplified_export_declaration as _simplified_export_declaration
from . import tariff_reduction_application as _tariff_reduction_application

# doc_type -> "최종본 생성용 문서/" 폴더 내 레이아웃 기준 docx 파일명.
# generate_document()가 이 파일을 열어 템플릿으로 사용한다.
#
# 참고: templates/certificate_of_origin_template.json(원산지증명서, 비FTA)에
# 대응하는 레이아웃 기준 docx가 "최종본 생성용 문서/" 폴더에는 없다
# (해당 폴더에는 "한-중 FTA 원산지증명서.docx"만 존재하며, 이는 별도의
# fta_certificate_of_origin 문서 타입에 해당한다). 따라서 certificate_of_origin은
# 아래 매핑에서 제외했다.
REFERENCE_DOCX_FILENAMES: Dict[str, str] = {
    "simplified_export_declaration": "간이수출신고서.docx",
    "commercial_invoice": "상업송장.docx",
    "packing_list": "포장명세서.docx",
    "export_declaration": "수출신고서, 수출신고필증.docx",
    "price_declaration": "가격신고서.docx",
    "tariff_reduction_application": "관세감면신청서.docx",
    # 원본 "국내제조(포괄)확인서.doc"는 구버전 바이너리(Word 97-2003) 포맷이라
    # python-docx가 직접 열 수 없다(python-docx는 .docx(OOXML)만 지원). Microsoft
    # Word로 열어 표 구조를 보존한 채 .docx로 다시 저장한 사본을 별도 파일로 두고
    # 그 사본을 참조한다. 원본 .doc 파일은 그대로 보존한다.
    "domestic_manufacture_certificate": "국내제조(포괄)확인서.docx",
    "bill_of_lading": "선하증권(Bill of Lading).docx",
}

# doc_type -> fill(doc, values) 함수. REFERENCE_DOCX_FILENAMES에 매핑이 있어도
# filler가 아직 구현되지 않은 문서 타입은 여기에 등록하지 않는다.
FILLERS: Dict[str, Callable] = {
    "simplified_export_declaration": _simplified_export_declaration.fill,
    "commercial_invoice": _commercial_invoice.fill,
    "packing_list": _packing_list.fill,
    "price_declaration": _price_declaration.fill,
    "tariff_reduction_application": _tariff_reduction_application.fill,
    "domestic_manufacture_certificate": _domestic_manufacture_certificate.fill,
    "bill_of_lading": _bill_of_lading.fill,
    "export_declaration": _export_declaration.fill,
}
