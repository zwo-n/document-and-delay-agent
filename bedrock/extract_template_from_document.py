"""
값이 채워지지 않은(또는 placeholder로 채워진) "템플릿 예시" 문서 PDF를 한 건
업로드하면, 그 문서의 칼럼명(필드명)과 데이터 타입 등 필드 구조를 추출해
templates/{key}_template.json 으로 저장하는 CLI 스크립트.

extract_templates.py는 "테스트:검증용 문서/" 폴더의 정해진 9종 PDF를 한 번에
순회하는 배치 스크립트인 반면, 이 스크립트는 임의의 PDF 한 건을 인자로 받아
템플릿 구조를 추출하는 범용 CLI다. 내부적으로 extractor.py의
extract_template_structure() (목적 B, 값 추출과 무관)를 그대로 재사용한다.

이 스크립트는 실제 Amazon Bedrock Converse API를 호출한다 (Mock 모드
없음). 새로운 서식을 분석해 스키마 초안을 만드는 1회성 분석 작업이므로,
실제 문서 내용을 읽어야만 의미가 있기 때문이다 (extract_templates.py와
동일한 정책).

사용 예시 (프로젝트 루트에서):

    python3 bedrock/extract_template_from_document.py \\
        --pdf "/path/to/베트남_원산지증명서_견본.pdf" \\
        --label "베트남 원산지증명서 (Vietnam Certificate of Origin)" \\
        --key vietnam_certificate_of_origin

결과는 templates/{key}_template.json 으로 저장된다.
--key 를 생략하면 --label 로부터 안전한 영문 키를 자동으로 유추하지만,
의미 있는 키를 얻으려면 --key 를 직접 지정하는 것을 권장한다.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import time
from typing import Any, Dict

# bedrock/ 디렉터리를 sys.path에 추가해 extractor를 패키지 설정 없이 바로
# import할 수 있도록 한다. (batch_test.py, extract_templates.py와 동일한 방식)
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from extractor import extract_template_structure  # noqa: E402


PROJECT_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TEMPLATES_DIR = os.path.join(PROJECT_ROOT, "templates")


def _log(message: str) -> None:
    print(message, flush=True)


def _guess_key_from_label(label: str) -> str:
    """--key 가 생략된 경우, 라벨에서 영문/숫자만 추출해 snake_case 키를 유추한다.

    라벨이 한글로만 되어 있으면 의미 있는 키를 만들 수 없으므로, 이 경우에는
    --key 를 직접 지정하도록 안내하는 것이 좋다 (이 함수는 최후의 fallback).
    """

    ascii_part = re.sub(r"[^0-9A-Za-z]+", "_", label).strip("_")
    if ascii_part:
        return ascii_part.lower()
    return "document"


def run(pdf_path: str, doc_label: str, key: str) -> Dict[str, Any]:
    os.makedirs(TEMPLATES_DIR, exist_ok=True)

    _log("=== 템플릿(필드 구조) 추출 시작 ===")
    _log(f"PDF: {pdf_path}")
    _log(f"문서 라벨: {doc_label}")
    _log(f"저장 키: {key}")

    if not os.path.isfile(pdf_path):
        _log(f"[FAIL] PDF 파일을 찾을 수 없습니다: {pdf_path}")
        return {"success": False, "error": "PDF 파일을 찾을 수 없습니다."}

    doc_name = key.replace("_", "-")
    start = time.time()
    result = extract_template_structure(pdf_path, doc_label, doc_name=doc_name)
    elapsed = time.time() - start

    if not result["success"]:
        _log(f"[FAIL] {pdf_path} -> {result['error']} ({elapsed:.2f}s)")
        return result

    output_path = os.path.join(TEMPLATES_DIR, f"{key}_template.json")
    with open(output_path, "w", encoding="utf-8") as f:
        json.dump(result["data"], f, ensure_ascii=False, indent=2)

    field_count = len(result["data"].get("fields", [])) if isinstance(result["data"], dict) else 0
    _log(f"[OK] {pdf_path} -> {output_path} (필드 {field_count}개, {elapsed:.2f}s)")
    _log("=== 템플릿 추출 완료 ===")
    return result


def main() -> int:
    parser = argparse.ArgumentParser(
        description="템플릿 예시 문서 PDF에서 필드 구조(칼럼명/타입)를 추출해 templates/에 저장한다."
    )
    parser.add_argument("--pdf", required=True, help="분석할 템플릿 예시 문서 PDF 경로")
    parser.add_argument(
        "--label", required=True, help="문서 종류를 설명하는 한글 라벨 (예: \"상업송장 (Commercial Invoice)\")"
    )
    parser.add_argument(
        "--key",
        default=None,
        help="templates/{key}_template.json 저장 파일명에 쓰일 영문 키 (예: commercial_invoice). "
        "생략 시 --label 로부터 자동 유추",
    )
    args = parser.parse_args()

    key = args.key or _guess_key_from_label(args.label)

    result = run(args.pdf, args.label, key)
    return 0 if result.get("success") else 1


if __name__ == "__main__":
    sys.exit(main())
