"""
templates/{doc_type}_template.json 의 field_key 구조를 따르는 값(dict)을 받아,
"최종본 생성용 문서/" 폴더의 해당 문서 레이아웃 기준 docx에 값을 채워 넣어
최종 .docx 파일을 생성하는 CLI 스크립트.

extract_values_from_document.py(문서 -> 값)와 반대 방향의 파이프라인이다.
이 스크립트는 templates/*.json을 "값 추출 대상 스키마"가 아니라 "이 문서를
작성하려면 어떤 항목이 필요한지"를 사람/코드가 참고하는 문서로만 사용하고,
실제 값 -> docx 채우기 로직은 문서 타입별로 bedrock/document_fillers/{doc_type}.py
에 분리되어 있다 (문서마다 레이아웃이 완전히 다르므로 공통 로직으로 일반화하기
어렵기 때문).

이 단계에는 입력값(values)에 대한 검증(validation) 로직이 없다. values는
이미 검증된 상태로 들어온다고 가정한다 (검증은 다른 팀원의 파트).

사용 예시 (프로젝트 루트에서):

    # mock_data/{doc_type}_sample_values.json 을 읽어 바로 테스트
    python3 bedrock/generate_document.py --doc-type simplified_export_declaration --mock

    # 직접 준비한 값 JSON 파일로 생성
    python3 bedrock/generate_document.py \\
        --doc-type simplified_export_declaration \\
        --values-file /path/to/my_values.json \\
        --output-name my_case_001

결과는 generated/{output-name 또는 doc_type}.docx 로 저장된다.

USE_MOCK 환경변수는 이 스크립트에는 적용되지 않는다 (AWS 호출이 없으므로
Mock/실제 구분이 필요 없다). --mock 플래그는 "mock_data/의 샘플 값을 쓸지"를
뜻하는 별도의 의미이며, 기존 스크립트들의 USE_MOCK(AWS 호출 여부)과는
다른 개념이다.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
from typing import Any, Dict, List

import docx

# bedrock/ 디렉터리를 sys.path에 추가해 document_fillers를 패키지 설정 없이
#바로 import할 수 있도록 한다. (batch_test.py 등과 동일한 방식)
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from document_fillers import FILLERS, REFERENCE_DOCX_FILENAMES  # noqa: E402
from document_fillers._docx_utils import clear_placeholder_patterns, unique_cells  # noqa: E402


PROJECT_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TEMPLATES_DIR = os.path.join(PROJECT_ROOT, "templates")
REFERENCE_DOCS_DIR = os.path.join(PROJECT_ROOT, "최종본 생성용 문서")
GENERATED_DIR = os.path.join(PROJECT_ROOT, "generated")
MOCK_DATA_DIR = os.path.join(PROJECT_ROOT, "mock_data")


def _log(message: str) -> None:
    print(message, flush=True)


def generate_document(doc_type: str, values: Dict[str, Any], output_path: str) -> str:
    """templates/{doc_type}_template.json 의 field_key 구조에 맞춰 들어온 values를
    "최종본 생성용 문서/"의 해당 문서 서식대로 채워 넣어 docx로 생성 후 저장한다.

    Args:
        doc_type: templates/{doc_type}_template.json 파일명과 매칭되는 영문 key.
        values: field_key를 key로 갖는 입력 값 (검증은 이 함수의 책임이 아니다).
        output_path: 생성된 .docx 파일을 저장할 경로.

    Returns:
        생성된 파일 경로 (output_path 그대로 반환).

    Raises:
        KeyError: doc_type에 대한 레이아웃 기준 docx 매핑이 없는 경우.
        NotImplementedError: doc_type에 대한 filler 함수가 아직 구현되지 않은 경우.
        FileNotFoundError: 레이아웃 기준 docx 파일을 찾을 수 없는 경우.
    """

    if doc_type not in REFERENCE_DOCX_FILENAMES:
        raise KeyError(
            f"'{doc_type}'에 대한 레이아웃 기준 문서 매핑이 없습니다. "
            f"bedrock/document_fillers/__init__.py의 REFERENCE_DOCX_FILENAMES를 확인하세요."
        )

    if doc_type not in FILLERS:
        raise NotImplementedError(
            f"'{doc_type}'에 대한 filler 함수가 아직 구현되지 않았습니다. "
            f"bedrock/document_fillers/{doc_type}.py 를 작성하고 FILLERS에 등록하세요."
        )

    reference_filename = REFERENCE_DOCX_FILENAMES[doc_type]
    reference_path = os.path.join(REFERENCE_DOCS_DIR, reference_filename)

    if not os.path.isfile(reference_path):
        raise FileNotFoundError(f"레이아웃 기준 문서를 찾을 수 없습니다: {reference_path}")

    doc = docx.Document(reference_path)
    fill_fn = FILLERS[doc_type]
    fill_fn(doc, values)

    os.makedirs(os.path.dirname(output_path) or ".", exist_ok=True)
    doc.save(output_path)
    return output_path


def _load_values(doc_type: str, values_file: str | None, use_mock: bool) -> Dict[str, Any]:
    if use_mock:
        mock_path = os.path.join(MOCK_DATA_DIR, f"{doc_type}_sample_values.json")
        if not os.path.isfile(mock_path):
            raise FileNotFoundError(
                f"Mock 데이터 파일을 찾을 수 없습니다: {mock_path}\n"
                f"mock_data/{doc_type}_sample_values.json 을 먼저 준비하세요."
            )
        with open(mock_path, "r", encoding="utf-8") as f:
            return json.load(f)

    if not values_file:
        raise ValueError("--mock 을 사용하지 않는 경우 --values-file 을 반드시 지정해야 합니다.")

    if not os.path.isfile(values_file):
        raise FileNotFoundError(f"값 JSON 파일을 찾을 수 없습니다: {values_file}")

    with open(values_file, "r", encoding="utf-8") as f:
        return json.load(f)


def run(doc_type: str, values_file: str | None, output_name: str | None, use_mock: bool) -> Dict[str, Any]:
    os.makedirs(GENERATED_DIR, exist_ok=True)

    source_label = f"mock_data/{doc_type}_sample_values.json" if use_mock else values_file
    _log("=== 문서 생성 시작 ===")
    _log(f"doc_type: {doc_type}")
    _log(f"입력 값 소스: {source_label}")

    try:
        values = _load_values(doc_type, values_file, use_mock)
    except (FileNotFoundError, ValueError) as exc:
        _log(f"[FAIL] {exc}")
        return {"success": False, "error": str(exc)}

    name = output_name or doc_type
    output_path = os.path.join(GENERATED_DIR, f"{name}.docx")

    try:
        result_path = generate_document(doc_type, values, output_path)
    except (KeyError, NotImplementedError, FileNotFoundError, ValueError) as exc:
        _log(f"[FAIL] {exc}")
        return {"success": False, "error": str(exc)}

    _log(f"[OK] {doc_type} -> {result_path}")
    _log("=== 문서 생성 완료 ===")
    return {"success": True, "output_path": result_path}


def main() -> int:
    parser = argparse.ArgumentParser(
        description="templates/*.json 의 field_key 구조를 따르는 값으로 최종 docx 문서를 생성한다."
    )
    parser.add_argument(
        "--doc-type",
        "--doc_type",
        dest="doc_type",
        required=True,
        help="templates/{doc_type}_template.json 파일명과 매칭되는 영문 key (예: simplified_export_declaration)",
    )
    parser.add_argument(
        "--values-file",
        dest="values_file",
        default=None,
        help="field_key 구조를 따르는 입력 값 JSON 파일 경로 (--mock 미사용 시 필수)",
    )
    parser.add_argument(
        "--output-name",
        dest="output_name",
        default=None,
        help="결과 저장 파일명(확장자 제외). 생략 시 doc_type 그대로 사용",
    )
    parser.add_argument(
        "--mock",
        action="store_true",
        help="mock_data/{doc_type}_sample_values.json 을 입력 값으로 사용한다 (검증 로직 담당자 연동 전 테스트용)",
    )
    args = parser.parse_args()

    result = run(args.doc_type, args.values_file, args.output_name, args.mock)
    return 0 if result.get("success") else 1


if __name__ == "__main__":
    sys.exit(main())
