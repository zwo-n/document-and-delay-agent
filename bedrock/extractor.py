"""
Bedrock(Claude) 기반 통관 서류 정보 추출 모듈.

- call_bedrock(): 실제 Amazon Bedrock Converse API 호출 (boto3 bedrock-runtime)
- call_bedrock_mock(): 동일한 입출력 형태를 갖는 Mock 함수 (AWS 미연동 상태에서 개발/테스트용)
- extract_document(): 환경변수 USE_MOCK 값에 따라 위 두 함수 중 하나로 위임하는 진입점

두 함수 모두 다음과 같은 동일한 인터페이스를 가진다.

    입력: pdf_path (str), doc_type (str, schemas.DOCUMENT_SCHEMAS 의 key)
    출력: {
        "doc_type": str,
        "success": bool,
        "data": dict | None,       # 추출된 필드 (실패 시 None)
        "error": str | None,       # 실패 시 에러 메시지
        "mock": bool,              # Mock 여부
        "raw_response": str | None # 모델의 원본 텍스트 응답 (Mock인 경우 None)
    }

이렇게 반환 형태를 통일해두면, 나중에 USE_MOCK 값만 바꿔도 batch_test.py 등
호출부 코드를 전혀 수정할 필요가 없다.
"""

from __future__ import annotations

import json
import os
import random
import re
import time
from typing import Any, Dict, Optional

from schemas import DocSchema, get_document_type, get_schema

try:
    from dotenv import load_dotenv

    load_dotenv()
except ImportError:  # python-dotenv 미설치 시에도 동작은 하도록 함
    pass


DEFAULT_MODEL_ID = "anthropic.claude-3-5-sonnet-20241022-v2:0"
MAX_JSON_RETRIES = 1  # 파싱 실패 시 재시도 횟수 (요구사항: 1회 재시도)


# ---------------------------------------------------------------------------
# 환경설정 헬퍼
# ---------------------------------------------------------------------------

def is_mock_mode() -> bool:
    """환경변수 USE_MOCK 값을 읽어 Mock 모드 여부를 반환한다. 기본값은 true (안전한 기본값)."""

    value = os.getenv("USE_MOCK", "true").strip().lower()
    return value in ("1", "true", "yes", "y")


def get_model_id() -> str:
    return os.getenv("BEDROCK_MODEL_ID", DEFAULT_MODEL_ID)


def get_region() -> str:
    return os.getenv("AWS_REGION", "us-east-1")


# ---------------------------------------------------------------------------
# 공통: 프롬프트 빌드
# ---------------------------------------------------------------------------

def _schema_to_prompt_block(schema: DocSchema, indent: str = "") -> str:
    """스키마 dict를 사람이 읽기 쉬운 필드 설명 텍스트로 변환한다."""

    lines = []
    for field_name, spec in schema.items():
        required = "필수" if spec.get("required") else "선택"
        field_type = spec.get("type", "string")
        desc = spec.get("description", "")
        lines.append(f"{indent}- {field_name} ({field_type}, {required}): {desc}")
        if field_type == "array" and "item_schema" in spec:
            lines.append(f"{indent}  각 항목(item)은 다음 필드를 가진다:")
            lines.append(_schema_to_prompt_block(spec["item_schema"], indent=indent + "    "))
    return "\n".join(lines)


def build_prompt(doc_type: str) -> str:
    """문서 타입에 맞는 추출 지시 프롬프트(문서 설명 + 스키마 + JSON only 지시)를 생성한다."""

    doc_info = get_document_type(doc_type)
    schema_block = _schema_to_prompt_block(doc_info["schema"])

    return (
        f"당신은 한국 통관 서류를 분석하는 전문가입니다.\n"
        f"첨부된 PDF는 '{doc_info['label']}' 문서입니다. {doc_info['description']}\n\n"
        f"아래 필드 목록에 맞춰 문서에서 정보를 추출하세요.\n"
        f"필드 목록:\n{schema_block}\n\n"
        "규칙:\n"
        "1. 반드시 위 필드명을 key로 사용하는 JSON 객체 하나만 출력하세요.\n"
        "2. 문서에서 값을 찾을 수 없는 필드는 null로 채우세요.\n"
        "3. 설명, 마크다운 코드블록, 그 외 어떤 텍스트도 포함하지 말고 JSON만 출력하세요.\n"
    )


# ---------------------------------------------------------------------------
# JSON 파싱 유틸
# ---------------------------------------------------------------------------

def _extract_json(text: str) -> Dict[str, Any]:
    """모델 응답 텍스트에서 JSON 객체를 추출해 파싱한다.

    모델이 코드블록(```json ... ```)으로 감싸서 응답하는 경우를 방어적으로 처리한다.
    파싱 불가능하면 json.JSONDecodeError를 그대로 발생시킨다.
    """

    cleaned = text.strip()
    fence_match = re.search(r"```(?:json)?\s*(.*?)\s*```", cleaned, re.DOTALL)
    if fence_match:
        cleaned = fence_match.group(1).strip()

    # 코드블록도 없고 JSON 앞뒤에 잡텍스트가 섞인 경우, 첫 '{' ~ 마지막 '}' 구간만 시도
    if not cleaned.startswith("{"):
        brace_start = cleaned.find("{")
        brace_end = cleaned.rfind("}")
        if brace_start != -1 and brace_end != -1 and brace_end > brace_start:
            cleaned = cleaned[brace_start : brace_end + 1]

    return json.loads(cleaned)


# ---------------------------------------------------------------------------
# 실제 Bedrock 호출
# ---------------------------------------------------------------------------

def _get_bedrock_client():
    import boto3  # 지연 임포트: Mock 모드에서는 boto3가 없어도 동작하도록

    return boto3.client("bedrock-runtime", region_name=get_region())


def _converse(client, model_id: str, pdf_bytes: bytes, doc_name: str, prompt: str) -> str:
    """Converse API를 1회 호출하고 모델의 텍스트 응답을 반환한다."""

    response = client.converse(
        modelId=model_id,
        messages=[
            {
                "role": "user",
                "content": [
                    {"text": prompt},
                    {
                        "document": {
                            "format": "pdf",
                            # name 필드는 영숫자/공백/하이픈/괄호만 허용되므로 안전한 값으로 고정
                            "name": doc_name,
                            # boto3(botocore)는 blob 타입 필드를 자동으로 base64 인코딩해
                            # 요청 본문에 담아 전송한다. 따라서 여기서는 원본 바이트를 그대로
                            # 전달하면 되고, 우리가 직접 base64.b64encode()를 호출할 필요는 없다.
                            "source": {"bytes": pdf_bytes},
                        }
                    },
                ],
            }
        ],
        inferenceConfig={"maxTokens": 4096, "temperature": 0},
    )

    output_message = response["output"]["message"]
    text_parts = [block["text"] for block in output_message["content"] if "text" in block]
    return "\n".join(text_parts)


def call_bedrock(pdf_path: str, doc_type: str) -> Dict[str, Any]:
    """실제 Amazon Bedrock Converse API를 호출해 PDF에서 정보를 추출한다.

    JSON 파싱에 실패하면 모델에게 오류를 알리고 1회 재시도한다.
    """

    if not os.path.isfile(pdf_path):
        return {
            "doc_type": doc_type,
            "success": False,
            "data": None,
            "error": f"파일을 찾을 수 없습니다: {pdf_path}",
            "mock": False,
            "raw_response": None,
        }

    try:
        get_schema(doc_type)  # doc_type 유효성 검증 (없으면 KeyError)
    except KeyError as exc:
        return {
            "doc_type": doc_type,
            "success": False,
            "data": None,
            "error": str(exc),
            "mock": False,
            "raw_response": None,
        }

    with open(pdf_path, "rb") as f:
        pdf_bytes = f.read()

    doc_name = re.sub(r"[^0-9A-Za-z \-\(\)\[\]]", " ", os.path.splitext(os.path.basename(pdf_path))[0]).strip() or "Document"
    prompt = build_prompt(doc_type)
    model_id = get_model_id()

    client = _get_bedrock_client()

    last_raw_response: Optional[str] = None
    last_error: Optional[str] = None

    for attempt in range(MAX_JSON_RETRIES + 1):
        try:
            if attempt == 0:
                raw_response = _converse(client, model_id, pdf_bytes, doc_name, prompt)
            else:
                # 재시도: 이전 응답이 JSON으로 파싱되지 않았음을 알리고 다시 요청
                retry_prompt = (
                    prompt
                    + "\n\n이전 응답은 유효한 JSON이 아니었습니다. 이전 응답:\n"
                    + f"{last_raw_response}\n\n"
                    "다시, 오직 유효한 JSON 객체만 출력하세요. 다른 텍스트는 절대 포함하지 마세요."
                )
                raw_response = _converse(client, model_id, pdf_bytes, doc_name, retry_prompt)

            last_raw_response = raw_response
            data = _extract_json(raw_response)
            return {
                "doc_type": doc_type,
                "success": True,
                "data": data,
                "error": None,
                "mock": False,
                "raw_response": raw_response,
            }
        except json.JSONDecodeError as exc:
            last_error = f"JSON 파싱 실패: {exc}"
            continue
        except Exception as exc:  # boto3 클라이언트 오류 등
            last_error = f"Bedrock 호출 실패: {exc}"
            break

    return {
        "doc_type": doc_type,
        "success": False,
        "data": None,
        "error": last_error,
        "mock": False,
        "raw_response": last_raw_response,
    }


# ---------------------------------------------------------------------------
# Mock 호출
# ---------------------------------------------------------------------------

def _mock_value_for_field(field_name: str, spec: Dict[str, Any], index: int = 0) -> Any:
    field_type = spec.get("type", "string")

    if field_type == "number":
        return round(random.uniform(1, 1000), 2)

    if field_type == "array":
        item_schema = spec.get("item_schema", {})
        item_count = random.randint(1, 3)
        return [_mock_data_for_schema(item_schema, index=i) for i in range(item_count)]

    if field_type == "object":
        return {}

    # string (기본값)
    if "date" in field_name:
        return "2026-01-15"
    if field_name in ("document_number", "invoice_number", "packing_list_number", "declaration_number"):
        return f"TEST-{index + 1:03d}"
    return f"MOCK-{field_name.upper()}-{index + 1}"


def _mock_data_for_schema(schema: DocSchema, index: int = 0) -> Dict[str, Any]:
    return {
        field_name: _mock_value_for_field(field_name, spec, index=index)
        for field_name, spec in schema.items()
    }


def call_bedrock_mock(pdf_path: str, doc_type: str) -> Dict[str, Any]:
    """실제 AWS 호출 없이, 스키마에 맞는 더미 JSON을 생성해 반환한다.

    call_bedrock()과 동일한 입출력 형태를 가지므로, 호출부에서는 두 함수를
    구분 없이 바꿔 쓸 수 있다. PDF 파일 존재 여부는 확인하지만 내용은 읽지 않는다.
    """

    if not os.path.isfile(pdf_path):
        return {
            "doc_type": doc_type,
            "success": False,
            "data": None,
            "error": f"파일을 찾을 수 없습니다: {pdf_path}",
            "mock": True,
            "raw_response": None,
        }

    try:
        schema = get_schema(doc_type)
    except KeyError as exc:
        return {
            "doc_type": doc_type,
            "success": False,
            "data": None,
            "error": str(exc),
            "mock": True,
            "raw_response": None,
        }

    # 약간의 처리 시간을 흉내내어 배치 테스트 로그의 소요 시간 측정이 의미있게 보이도록 함
    time.sleep(random.uniform(0.05, 0.2))

    data = _mock_data_for_schema(schema)
    return {
        "doc_type": doc_type,
        "success": True,
        "data": data,
        "error": None,
        "mock": True,
        "raw_response": None,
    }


# ---------------------------------------------------------------------------
# 진입점: USE_MOCK 환경변수에 따라 자동 분기
# ---------------------------------------------------------------------------

def extract_document(pdf_path: str, doc_type: str) -> Dict[str, Any]:
    """USE_MOCK 환경변수 값에 따라 call_bedrock 또는 call_bedrock_mock을 호출한다."""

    if is_mock_mode():
        return call_bedrock_mock(pdf_path, doc_type)
    return call_bedrock(pdf_path, doc_type)
