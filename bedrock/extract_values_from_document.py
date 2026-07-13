"""
값이 이미 채워진 "완성된" 통관 서류 PDF를 업로드하면, templates/*.json에
정의된 필드 구조(목적 B의 결과물)를 기준으로 실제 값을 추출해
extracted/*.json 으로 저장하는 CLI 스크립트.

batch_test.py(schemas.py의 DOCUMENT_SCHEMAS 기준 값 추출)와는 별도의
경로다. 이 스크립트는 schemas.py를 전혀 참조하지 않고, templates/ 폴더의
필드 구조 JSON을 그대로 추출 스키마로 사용한다. 따라서 아직 schemas.py에
정식으로 반영되지 않은 새 문서 타입(예: 베트남 원산지증명서)도, templates/에
필드 구조 초안만 있으면 바로 값 추출을 시도해볼 수 있다.

추출 결과(extracted/*.json)는 이후 검증(validation) 단계의 입력으로 사용될
수 있도록, template의 field_key를 key로 갖는 형태 그대로 저장한다.

Mock 모드(USE_MOCK=true, 기본값)에서는 실제 AWS 호출 없이 템플릿 필드 구조에
맞는 더미 값을 생성해 저장한다. USE_MOCK=false 로 전환하면 실제 Bedrock
Converse API를 호출해 PDF의 실제 값을 추출한다.

사용 예시 (프로젝트 루트에서):

    # templates/commercial_invoice_template.json 을 기준으로 값 추출
    python3 bedrock/extract_values_from_document.py \\
        --pdf "테스트:검증용 문서/상업송장.pdf" \\
        --template-key commercial_invoice

    # 템플릿 파일 경로를 직접 지정하는 것도 가능
    python3 bedrock/extract_values_from_document.py \\
        --pdf "/path/to/내가업로드한_상업송장.pdf" \\
        --template templates/commercial_invoice_template.json \\
        --output-name my_invoice_case1

결과는 extracted/{output-name 또는 template-key}.json 으로 저장된다.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import time
from typing import Any, Dict, Optional

# bedrock/ 디렉터리를 sys.path에 추가해 extractor를 패키지 설정 없이 바로
# import할 수 있도록 한다. (batch_test.py와 동일한 방식)
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from extractor import extract_values_from_template, is_mock_mode  # noqa: E402


PROJECT_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TEMPLATES_DIR = os.path.join(PROJECT_ROOT, "templates")
EXTRACTED_DIR = os.path.join(PROJECT_ROOT, "extracted")


def _log(message: str) -> None:
    print(message, flush=True)


def _resolve_template_path(template_arg: Optional[str], template_key_arg: Optional[str]) -> str:
    if template_arg:
        return template_arg
    if template_key_arg:
        return os.path.join(TEMPLATES_DIR, f"{template_key_arg}_template.json")
    raise ValueError("--template 또는 --template-key 중 하나는 반드시 지정해야 합니다.")


def _default_output_name(template_key_arg: Optional[str], pdf_path: str) -> str:
    if template_key_arg:
        return template_key_arg
    stem = os.path.splitext(os.path.basename(pdf_path))[0]
    safe = re.sub(r"[^0-9A-Za-z_\-]+", "_", stem).strip("_")
    return safe or "document"


def run(pdf_path: str, template_path: str, output_name: str) -> Dict[str, Any]:
    os.makedirs(EXTRACTED_DIR, exist_ok=True)

    mode_label = "MOCK" if is_mock_mode() else "REAL"
    _log(f"=== 템플릿 기반 값 추출 시작 (모드: {mode_label}) ===")
    _log(f"PDF: {pdf_path}")
    _log(f"템플릿: {template_path}")

    if not os.path.isfile(pdf_path):
        _log(f"[FAIL] PDF 파일을 찾을 수 없습니다: {pdf_path}")
        return {"success": False, "error": "PDF 파일을 찾을 수 없습니다."}

    if not os.path.isfile(template_path):
        _log(f"[FAIL] 템플릿 파일을 찾을 수 없습니다: {template_path}")
        return {"success": False, "error": "템플릿 파일을 찾을 수 없습니다."}

    with open(template_path, "r", encoding="utf-8") as f:
        template_data = json.load(f)

    start = time.time()
    result = extract_values_from_template(pdf_path, template_data)
    elapsed = time.time() - start

    if not result["success"]:
        _log(f"[FAIL] {pdf_path} -> {result['error']} ({elapsed:.2f}s)")
        return result

    output_path = os.path.join(EXTRACTED_DIR, f"{output_name}.json")
    with open(output_path, "w", encoding="utf-8") as f:
        json.dump(result["data"], f, ensure_ascii=False, indent=2)

    _log(f"[OK] {pdf_path} -> {output_path} ({elapsed:.2f}s, mock={result['mock']})")
    _log("=== 값 추출 완료 ===")
    return result


def main() -> int:
    parser = argparse.ArgumentParser(
        description="templates/*.json 필드 구조를 기준으로 완성된 문서 PDF에서 값을 추출한다."
    )
    parser.add_argument("--pdf", required=True, help="값을 추출할 완성된 문서 PDF 경로")
    parser.add_argument(
        "--template", default=None, help="템플릿 JSON 파일 경로 (예: templates/commercial_invoice_template.json)"
    )
    parser.add_argument(
        "--template-key",
        default=None,
        help="templates/{key}_template.json 형태로 템플릿을 찾기 위한 키 (예: commercial_invoice)",
    )
    parser.add_argument(
        "--output-name",
        default=None,
        help="결과 저장 파일명(확장자 제외). 생략 시 template-key 또는 PDF 파일명 기준으로 자동 지정",
    )
    args = parser.parse_args()

    try:
        template_path = _resolve_template_path(args.template, args.template_key)
    except ValueError as exc:
        parser.error(str(exc))
        return 2

    output_name = args.output_name or _default_output_name(args.template_key, args.pdf)

    result = run(args.pdf, template_path, output_name)
    return 0 if result.get("success") else 1


if __name__ == "__main__":
    sys.exit(main())
