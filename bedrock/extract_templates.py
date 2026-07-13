"""
"테스트:검증용 문서/" 폴더의 견본 서식 PDF 9종에서 "필드 구조(템플릿)"를
추출하는 배치 스크립트.

batch_test.py(값 추출, output/*.json)와는 완전히 별도의 파이프라인이다.
이 스크립트는 extractor.py의 extract_template_structure()를 사용해
"이 문서를 작성하려면 어떤 항목을 채워야 하는지"를 추출하고,
templates/{영문파일명}_template.json 으로 저장한다.

이 결과는 schemas.py의 DOCUMENT_SCHEMAS를 정교하게 채우기 위한 초안(draft)이며,
사람이 검토한 뒤 수동으로 schemas.py에 반영하는 용도로만 쓰인다.
이 스크립트는 schemas.py를 전혀 참조하지 않고, 파일명↔한글 라벨↔영문 키
매핑을 이 파일 내부에서 독립적으로 관리한다.

실제 Amazon Bedrock Converse API를 호출하므로 AWS 자격증명/권한이
필요하다 (Mock 모드는 지원하지 않는다. batch_test.py의 값 추출
파이프라인과 달리, 이 스크립트는 스키마 초안을 만들기 위한 1회성
분석 작업이므로 실제 문서 내용을 읽어야만 의미가 있다).

실행 방법 (프로젝트 루트에서):
    python3 bedrock/extract_templates.py
"""

from __future__ import annotations

import json
import os
import sys
import time
from typing import Any, Dict, Tuple

# bedrock/ 디렉터리를 sys.path에 추가해 extractor를 패키지 설정 없이 바로
# import할 수 있도록 한다. (batch_test.py와 동일한 방식)
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from extractor import extract_template_structure  # noqa: E402


PROJECT_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TEST_DOCS_DIR = os.path.join(PROJECT_ROOT, "테스트:검증용 문서")
TEMPLATES_DIR = os.path.join(PROJECT_ROOT, "templates")


# 파일명 -> (한글 라벨, 영문 키) 매핑.
# 영문 키는 결과 저장 파일명({영문키}_template.json)과 Bedrock document.name
# (하이픈으로 치환)에 사용된다. 이 매핑은 extract_templates.py 전용이며
# schemas.py의 FILENAME_TO_DOC_TYPE과는 독립적으로 관리한다 (값 추출
# 파이프라인과 완전히 분리하기 위함). 값은 실제로 동일해도 되고 달라도 무방하다.
FILENAME_TO_LABEL: Dict[str, Tuple[str, str]] = {
    "상업송장.pdf": ("상업송장 (Commercial Invoice)", "commercial_invoice"),
    "포장명세서.pdf": ("포장명세서 (Packing List)", "packing_list"),
    "수출신고서, 수출신고필증.pdf": (
        "수출신고서·수출신고필증 (Export Declaration)",
        "export_declaration",
    ),
    "가격신고서.pdf": ("가격신고서 (Price Declaration)", "price_declaration"),
    "간이수출신고서.pdf": (
        "간이수출신고서 (Simplified Export Declaration)",
        "simplified_export_declaration",
    ),
    "관세감면신청서.pdf": (
        "관세감면신청서 (Tariff Reduction Application)",
        "tariff_reduction_application",
    ),
    "국내제조(포괄)확인서.pdf": (
        "국내제조(포괄)확인서 (Domestic Manufacture Certificate)",
        "domestic_manufacture_certificate",
    ),
    "선하증권(Bill of Lading).pdf": (
        "선하증권 (Bill of Lading)",
        "bill_of_lading",
    ),
    "원산지증명서.pdf": (
        "원산지증명서 (Certificate of Origin)",
        "certificate_of_origin",
    ),
}


def _log(message: str) -> None:
    print(message, flush=True)


def run_batch() -> Dict[str, Any]:
    os.makedirs(TEMPLATES_DIR, exist_ok=True)

    _log("=== Bedrock 템플릿(필드 구조) 추출 시작 ===")
    _log(f"대상 폴더: {TEST_DOCS_DIR}")

    results = []
    success_count = 0
    fail_count = 0

    for filename, (doc_label, english_key) in FILENAME_TO_LABEL.items():
        pdf_path = os.path.join(TEST_DOCS_DIR, filename)
        doc_name = english_key.replace("_", "-")
        start = time.time()

        if not os.path.isfile(pdf_path):
            elapsed = time.time() - start
            _log(f"[SKIP] {filename} -> 파일 없음 ({elapsed:.2f}s)")
            fail_count += 1
            results.append(
                {
                    "filename": filename,
                    "english_key": english_key,
                    "success": False,
                    "error": "파일을 찾을 수 없습니다.",
                    "elapsed_seconds": round(elapsed, 2),
                }
            )
            continue

        result = extract_template_structure(pdf_path, doc_label, doc_name=doc_name)
        elapsed = time.time() - start

        if result["success"]:
            success_count += 1
            output_path = os.path.join(TEMPLATES_DIR, f"{english_key}_template.json")
            with open(output_path, "w", encoding="utf-8") as f:
                json.dump(result["data"], f, ensure_ascii=False, indent=2)

            field_count = len(result["data"].get("fields", [])) if isinstance(result["data"], dict) else 0
            _log(
                f"[OK] {filename} -> {output_path} "
                f"(필드 {field_count}개, {elapsed:.2f}s)"
            )
        else:
            fail_count += 1
            _log(f"[FAIL] {filename} -> {result['error']} ({elapsed:.2f}s)")

        results.append(
            {
                "filename": filename,
                "english_key": english_key,
                "success": result["success"],
                "error": result["error"],
                "elapsed_seconds": round(elapsed, 2),
            }
        )

    _log("=== 템플릿 추출 완료 ===")
    _log(f"성공: {success_count} / 실패: {fail_count} / 전체: {len(FILENAME_TO_LABEL)}")

    return {"success_count": success_count, "fail_count": fail_count, "results": results}


if __name__ == "__main__":
    run_batch()
