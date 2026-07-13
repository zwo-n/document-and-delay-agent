"""
"테스트:검증용 문서/" 폴더의 PDF 9종을 순회하며 Bedrock(또는 Mock)으로
정보를 추출하고, 결과를 output/{문서타입}.json 으로 저장하는 배치 테스트 스크립트.

실행 방법 (프로젝트 루트에서):
    python3 bedrock/batch_test.py

Mock 모드 여부는 extractor.py와 동일하게 환경변수 USE_MOCK 으로 제어된다.
(.env 파일 또는 export USE_MOCK=false 로 설정, 기본값은 true)
"""

from __future__ import annotations

import json
import os
import sys
import time
from typing import Any, Dict

# bedrock/ 디렉터리를 sys.path에 추가해 schemas, extractor, validator를
# 패키지 설정 없이 바로 import할 수 있도록 한다.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from extractor import extract_document, is_mock_mode  # noqa: E402
from schemas import FILENAME_TO_DOC_TYPE  # noqa: E402
from validator import validate_extraction  # noqa: E402


PROJECT_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TEST_DOCS_DIR = os.path.join(PROJECT_ROOT, "테스트:검증용 문서")
OUTPUT_DIR = os.path.join(PROJECT_ROOT, "output")


def _log(message: str) -> None:
    print(message, flush=True)


def run_batch() -> Dict[str, Any]:
    os.makedirs(OUTPUT_DIR, exist_ok=True)

    mode_label = "MOCK" if is_mock_mode() else "REAL"
    _log(f"=== Bedrock 배치 테스트 시작 (모드: {mode_label}) ===")
    _log(f"대상 폴더: {TEST_DOCS_DIR}")

    results = []
    success_count = 0
    fail_count = 0

    for filename, doc_type in FILENAME_TO_DOC_TYPE.items():
        pdf_path = os.path.join(TEST_DOCS_DIR, filename)
        start = time.time()

        if not os.path.isfile(pdf_path):
            elapsed = time.time() - start
            _log(f"[SKIP] {filename} -> 파일 없음 ({elapsed:.2f}s)")
            fail_count += 1
            results.append(
                {
                    "filename": filename,
                    "doc_type": doc_type,
                    "success": False,
                    "error": "파일을 찾을 수 없습니다.",
                    "elapsed_seconds": round(elapsed, 2),
                }
            )
            continue

        result = extract_document(pdf_path, doc_type)
        elapsed = time.time() - start

        if result["success"]:
            success_count += 1
            validation = validate_extraction(doc_type, result["data"])
            output_path = os.path.join(OUTPUT_DIR, f"{doc_type}.json")
            with open(output_path, "w", encoding="utf-8") as f:
                json.dump(result["data"], f, ensure_ascii=False, indent=2)

            status = "OK" if validation["valid"] else "OK(필수필드 누락)"
            _log(
                f"[{status}] {filename} -> {output_path} "
                f"({elapsed:.2f}s, mock={result['mock']})"
            )
            if not validation["valid"]:
                _log(f"         누락 필드: {validation['missing_fields']}")
        else:
            fail_count += 1
            _log(f"[FAIL] {filename} -> {result['error']} ({elapsed:.2f}s)")

        results.append(
            {
                "filename": filename,
                "doc_type": doc_type,
                "success": result["success"],
                "error": result["error"],
                "elapsed_seconds": round(elapsed, 2),
            }
        )

    _log("=== 배치 테스트 완료 ===")
    _log(f"성공: {success_count} / 실패: {fail_count} / 전체: {len(FILENAME_TO_DOC_TYPE)}")

    return {"success_count": success_count, "fail_count": fail_count, "results": results}


if __name__ == "__main__":
    run_batch()
