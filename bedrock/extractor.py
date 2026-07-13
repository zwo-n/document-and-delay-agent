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


def _build_safe_doc_name(doc_type: str) -> str:
    """Bedrock document.name 제약(영숫자/공백/하이픈/괄호/대괄호, 연속 공백 불가)에
    맞는 안전한 문서 이름을 doc_type(schemas.py 의 영문 key)으로부터 생성한다.

    예: "commercial_invoice" -> "commercial-invoice"
        "domestic_manufacture_confirmation" -> "domestic-manufacture-confirmation"

    기존에는 원본 PDF 파일명(한글 포함)을 정규식으로 치환해서 사용했으나,
    "국내제조(포괄)확인서.pdf" 처럼 한글 사이에 괄호가 낀 파일명의 경우
    한글만 공백으로 치환되고 괄호는 남아 "(  )" 같은 연속 공백이 발생해
    Bedrock의 ValidationException을 유발했다.
    doc_type은 schemas.py에서 이미 영문 snake_case 로 정의되어 있으므로
    이를 그대로 안전한 이름의 소스로 사용하면 이런 문제 자체가 발생하지 않는다.
    """

    # snake_case -> kebab-case (허용 문자만 사용)
    safe = doc_type.replace("_", "-").strip()
    # 혹시 모를 비허용 문자가 섞여 있으면 마저 제거하고, 연속 공백/하이픈도 정리
    safe = re.sub(r"[^0-9A-Za-z \-\(\)\[\]]", "", safe)
    safe = re.sub(r"\s{2,}", " ", safe).strip()
    return safe or "Document"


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

    # doc_type(schemas.py 의 영문 key)을 기반으로 안전한 문서 이름 생성.
    # 원본 파일명(한글/특수문자 포함 가능)에 의존하지 않으므로
    # "국내제조(포괄)확인서.pdf" 같은 파일명에서도 항상 안전한 값이 나온다.
    doc_name = _build_safe_doc_name(doc_type)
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


# ===========================================================================
# 목적 B. 템플릿(필드 구조) 추출
# ===========================================================================
#
# 위의 call_bedrock() / call_bedrock_mock() / extract_document() 은 "이미 값이
# 채워진 실제 서류"에서 값을 추출하는 목적(목적 A)이며, 이 섹션과는 완전히
# 별개의 파이프라인이다. 아래 함수들은 "테스트:검증용 문서/" 폴더의 견본
# (placeholder 값으로 채워진) 서식 PDF에서, "이 문서를 작성하려면 어떤
# 항목을 채워야 하는지" 그 필드 구조(템플릿) 자체를 추출하기 위해 사용한다.
#
# 이 결과는 schemas.py의 DOCUMENT_SCHEMAS를 정교화하기 위한 초안(draft)이며,
# 사람이 검토 후 수동으로 schemas.py에 반영하는 용도로만 쓰인다.
#
# 목적 A 관련 함수(call_bedrock, call_bedrock_mock, extract_document,
# build_prompt)는 이 섹션에서 전혀 수정하지 않으며, extract_templates.py
# 에서만 아래 함수들을 사용한다.


def build_template_extraction_prompt(doc_label: str) -> str:
    """견본 서식 PDF에서 "필드 구조(템플릿)"만 추출하도록 지시하는 프롬프트를 생성한다.

    build_prompt()와 목적이 다르므로 완전히 독립된 함수로 분리했다.
    (build_prompt는 특정 doc_type의 스키마에 맞춰 "값"을 추출하는 프롬프트를 만들고,
    이 함수는 스키마가 아직 없는 상태에서 "어떤 필드가 있는지"를 알아내는 프롬프트를 만든다.)
    """

    return (
        f"당신은 한국 통관 서류 양식을 분석하는 전문가입니다.\n"
        f"첨부된 PDF는 '{doc_label}' 문서의 작성 예시(견본) 서식입니다.\n\n"
        "이 문서에는 999999, XXXXX, YYYY/MM/DD 와 같은 placeholder 값이나 "
        "예시로 채워진 실제 값들이 적혀 있을 수 있습니다. "
        "그 값들은 절대 추출하지 마세요. 오직 \"이 문서를 작성하려면 어떤 "
        "입력 항목(칼럼)을 채워야 하는지\", 즉 문서의 필드 구조만 추출하세요.\n\n"
        "각 필드마다 다음 정보를 포함하세요.\n"
        "- field_name: 필드의 한글 명칭 (문서에 인쇄된 그대로, 예: \"수출자\", \"세번부호\")\n"
        "- field_key: 영문 snake_case 키 제안 (예: exporter_name, hs_code)\n"
        "- data_type: string / number / date / array 중 하나로 추정\n"
        "- description: 이 필드가 어떤 정보를 의미하는지 간단한 설명\n"
        "- is_repeated: 품명·규격 표처럼 여러 행이 반복되는 항목이면 true, 아니면 false\n\n"
        "반복되는 섹션(표 형태로 여러 줄이 들어가는 부분, 예: 품목 내역 표)은 "
        "행 하나하나를 개별 필드로 나열하지 말고, 하나의 array 필드로 묶어서 "
        "표현하세요. 이때 data_type은 \"array\", is_repeated는 true로 설정하고, "
        "그 표의 각 열(칼럼)에 해당하는 하위 필드 목록을 \"fields\" 라는 키에 "
        "위와 동일한 형식(field_name, field_key, data_type, description, "
        "is_repeated)의 객체 배열로 중첩시켜 표현하세요. array 타입이 아닌 "
        "필드에는 \"fields\" 키를 포함하지 마세요.\n\n"
        "출력은 반드시 다음 형식의 JSON 객체 하나만 출력하세요.\n"
        "{\n"
        '  "document_type": "문서 종류명",\n'
        '  "fields": [\n'
        "    {\n"
        '      "field_name": "...",\n'
        '      "field_key": "...",\n'
        '      "data_type": "string|number|date|array",\n'
        '      "description": "...",\n'
        '      "is_repeated": true|false,\n'
        '      "fields": [ ... ]  // data_type이 array인 경우에만 포함\n'
        "    }\n"
        "  ]\n"
        "}\n\n"
        "규칙:\n"
        "1. 위 형식의 JSON 객체 하나만 출력하세요.\n"
        "2. 설명, 마크다운 코드블록, 그 외 어떤 텍스트도 포함하지 말고 JSON만 출력하세요.\n"
    )


def _sanitize_template_doc_name(text: str) -> str:
    """doc_name이 명시적으로 주어지지 않았을 때, doc_label로부터 Bedrock
    document.name 제약(영숫자/공백/하이픈/괄호/대괄호, 연속 공백 불가)에
    맞는 안전한 이름을 만들어내는 fallback 함수.

    가능하면 extract_template_structure() 호출부에서 doc_name을 직접
    넘겨주는 것을 권장한다 (한글 라벨만으로는 의미있는 영문 이름을
    안정적으로 만들어내기 어렵기 때문).
    """

    safe = re.sub(r"[^0-9A-Za-z \-\(\)\[\]]", "", text)
    safe = re.sub(r"\s{2,}", " ", safe).strip()
    # 한글 라벨만 있고 괄호/특수문자만 남는 경우(예: "국내제조(포괄)확인서" -> "()")를
    # 방어해, 알파벳/숫자가 하나도 남지 않으면 안전한 기본값으로 대체한다.
    if not re.search(r"[0-9A-Za-z]", safe):
        return "Document Template"
    return safe


def extract_template_structure(
    pdf_path: str, doc_label: str, doc_name: Optional[str] = None
) -> Dict[str, Any]:
    """PDF 견본 서식에서 값이 아닌 "필드 구조(템플릿)"를 추출한다.

    call_bedrock()과 파일 읽기/Converse 호출/JSON 파싱 구조는 유사하지만
    목적(값 추출 vs 구조 추출)이 다르므로 별도 함수로 분리했다. doc_type
    (schemas.py 의 키)이 아직 없는 상태에서도 사용할 수 있도록 doc_label
    (사람이 읽는 한글 문서명)만 입력으로 받는다.

    Args:
        pdf_path: 분석할 견본 서식 PDF 경로.
        doc_label: 문서 종류를 설명하는 한글 라벨 (예: "상업송장 (Commercial Invoice)").
        doc_name: Bedrock document.name 파라미터로 사용할 안전한 영문 이름.
            생략하면 doc_label로부터 안전한 이름을 유추한다 (권장: 호출부에서
            명시적으로 넘길 것).

    Returns:
        {
            "success": bool,
            "data": {"document_type": str, "fields": list[dict]} | None,
            "error": str | None,
            "raw_response": str | None,
        }
    """

    if not os.path.isfile(pdf_path):
        return {
            "success": False,
            "data": None,
            "error": f"파일을 찾을 수 없습니다: {pdf_path}",
            "raw_response": None,
        }

    with open(pdf_path, "rb") as f:
        pdf_bytes = f.read()

    safe_doc_name = doc_name if doc_name else _sanitize_template_doc_name(doc_label)
    prompt = build_template_extraction_prompt(doc_label)
    model_id = get_model_id()

    client = _get_bedrock_client()

    last_raw_response: Optional[str] = None
    last_error: Optional[str] = None

    for attempt in range(MAX_JSON_RETRIES + 1):
        try:
            if attempt == 0:
                raw_response = _converse(client, model_id, pdf_bytes, safe_doc_name, prompt)
            else:
                # 재시도: 이전 응답이 JSON으로 파싱되지 않았음을 알리고 다시 요청
                retry_prompt = (
                    prompt
                    + "\n\n이전 응답은 유효한 JSON이 아니었습니다. 이전 응답:\n"
                    + f"{last_raw_response}\n\n"
                    "다시, 오직 유효한 JSON 객체만 출력하세요. 다른 텍스트는 절대 포함하지 마세요."
                )
                raw_response = _converse(client, model_id, pdf_bytes, safe_doc_name, retry_prompt)

            last_raw_response = raw_response
            data = _extract_json(raw_response)
            return {
                "success": True,
                "data": data,
                "error": None,
                "raw_response": raw_response,
            }
        except json.JSONDecodeError as exc:
            last_error = f"JSON 파싱 실패: {exc}"
            continue
        except Exception as exc:  # boto3 클라이언트 오류 등
            last_error = f"Bedrock 호출 실패: {exc}"
            break

    return {
        "success": False,
        "data": None,
        "error": last_error,
        "raw_response": last_raw_response,
    }


# ===========================================================================
# 목적 C. 템플릿(templates/*.json) 기반 값 추출
# ===========================================================================
#
# 목적 A(call_bedrock 등)는 schemas.py의 DOCUMENT_SCHEMAS(코드로 정의된 스키마)를
# 기준으로 값을 추출하고, 목적 B(extract_template_structure 등)는 견본 서식에서
# 필드 구조 자체를 뽑아 templates/*.json 초안을 만든다.
#
# 이 섹션은 목적 B의 결과물인 templates/*.json (필드 구조)을 "그대로" 추출
# 스키마로 사용해서, 값이 채워진 완성된 문서에서 실제 값을 뽑아내는 세 번째
# 경로다. schemas.py를 사람이 아직 다듬지 않은 문서 타입이라도, templates/에
# 초안만 있으면 바로 값 추출을 시도해볼 수 있다는 점이 목적 A와 다르다.
#
# 목적 A/B의 기존 함수는 이 섹션에서 전혀 수정하지 않으며,
# bedrock/extract_values_from_document.py 에서만 아래 함수들을 사용한다.


def _template_fields_to_prompt_block(fields: list, indent: str = "") -> str:
    """templates/*.json의 "fields" 배열을 사람이 읽기 쉬운 필드 설명 텍스트로 변환한다.

    _schema_to_prompt_block()과 목적은 같지만, DocSchema(dict) 형태가 아니라
    templates/*.json의 필드 리스트(field_name/field_key/data_type/description/
    is_repeated/fields) 형태를 입력으로 받는다는 점이 다르다.
    """

    lines = []
    for field in fields:
        field_key = field.get("field_key", "")
        field_name = field.get("field_name", "")
        data_type = field.get("data_type", "string")
        description = field.get("description", "")
        lines.append(f'{indent}- {field_key} ("{field_name}", {data_type}): {description}')
        if data_type == "array" and field.get("fields"):
            lines.append(f"{indent}  각 항목(item)은 다음 필드를 가진다:")
            lines.append(_template_fields_to_prompt_block(field["fields"], indent=indent + "    "))
    return "\n".join(lines)


def build_value_extraction_prompt_from_template(template_data: Dict[str, Any]) -> str:
    """templates/*.json 의 필드 구조를 기준으로 "값 추출" 프롬프트를 생성한다.

    build_prompt()가 schemas.py의 DOCUMENT_SCHEMAS를 사용하는 것과 대응되지만,
    입력이 templates/*.json (목적 B의 결과물) 이라는 점이 다르다.
    """

    doc_type_label = template_data.get("document_type", "통관 서류")
    fields = template_data.get("fields", [])
    fields_block = _template_fields_to_prompt_block(fields)

    return (
        f"당신은 한국 통관 서류를 분석하는 전문가입니다.\n"
        f"첨부된 PDF는 '{doc_type_label}' 문서이며, 실제 값이 채워진 완성된 문서입니다.\n\n"
        f"아래 필드 목록에 맞춰 문서에 실제로 적힌 값을 추출하세요.\n"
        f"필드 목록 (형식: field_key (\"필드명\", 데이터타입): 설명):\n{fields_block}\n\n"
        "규칙:\n"
        "1. 반드시 위 field_key를 key로 사용하는 JSON 객체 하나만 출력하세요.\n"
        "2. data_type이 array인 필드는 문서에 표/여러 줄로 반복되는 항목들을 원소로 하는 "
        "JSON 배열로 출력하고, 각 원소는 하위 field_key를 key로 갖는 객체로 표현하세요.\n"
        "3. 문서에서 값을 찾을 수 없는 필드는 null로 채우세요.\n"
        "4. 설명, 마크다운 코드블록, 그 외 어떤 텍스트도 포함하지 말고 JSON만 출력하세요.\n"
    )


def extract_values_with_template(
    pdf_path: str, template_data: Dict[str, Any], doc_name: Optional[str] = None
) -> Dict[str, Any]:
    """templates/*.json 의 필드 구조를 기준으로, 완성된 문서 PDF에서 실제 값을 추출한다
    (실제 Amazon Bedrock Converse API 호출).

    call_bedrock()과 파일 읽기/Converse 호출/JSON 파싱(1회 재시도) 구조는 동일하지만,
    schemas.py 대신 templates/*.json 데이터를 직접 인자로 받는다는 점이 다르다.

    Returns:
        {
            "success": bool,
            "data": dict | None,       # field_key를 key로 갖는 추출된 값
            "error": str | None,
            "mock": False,
            "raw_response": str | None,
        }
    """

    if not os.path.isfile(pdf_path):
        return {
            "success": False,
            "data": None,
            "error": f"파일을 찾을 수 없습니다: {pdf_path}",
            "mock": False,
            "raw_response": None,
        }

    with open(pdf_path, "rb") as f:
        pdf_bytes = f.read()

    doc_type_label = template_data.get("document_type", "Document")
    safe_doc_name = doc_name if doc_name else _sanitize_template_doc_name(doc_type_label)
    prompt = build_value_extraction_prompt_from_template(template_data)
    model_id = get_model_id()

    client = _get_bedrock_client()

    last_raw_response: Optional[str] = None
    last_error: Optional[str] = None

    for attempt in range(MAX_JSON_RETRIES + 1):
        try:
            if attempt == 0:
                raw_response = _converse(client, model_id, pdf_bytes, safe_doc_name, prompt)
            else:
                retry_prompt = (
                    prompt
                    + "\n\n이전 응답은 유효한 JSON이 아니었습니다. 이전 응답:\n"
                    + f"{last_raw_response}\n\n"
                    "다시, 오직 유효한 JSON 객체만 출력하세요. 다른 텍스트는 절대 포함하지 마세요."
                )
                raw_response = _converse(client, model_id, pdf_bytes, safe_doc_name, retry_prompt)

            last_raw_response = raw_response
            data = _extract_json(raw_response)
            return {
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
        "success": False,
        "data": None,
        "error": last_error,
        "mock": False,
        "raw_response": last_raw_response,
    }


def _mock_value_for_template_field(field: Dict[str, Any], index: int = 0) -> Any:
    data_type = field.get("data_type", "string")
    field_key = field.get("field_key", "field")

    if data_type == "number":
        return round(random.uniform(1, 1000), 2)

    if data_type == "date":
        return "2026-01-15"

    if data_type == "array":
        nested_fields = field.get("fields", [])
        item_count = random.randint(1, 3)
        return [_mock_data_for_template_fields(nested_fields, index=i) for i in range(item_count)]

    return f"MOCK-{field_key.upper()}-{index + 1}"


def _mock_data_for_template_fields(fields: list, index: int = 0) -> Dict[str, Any]:
    return {
        field.get("field_key", f"field_{i}"): _mock_value_for_template_field(field, index=index)
        for i, field in enumerate(fields)
    }


def extract_values_with_template_mock(pdf_path: str, template_data: Dict[str, Any]) -> Dict[str, Any]:
    """실제 AWS 호출 없이, templates/*.json 필드 구조에 맞는 더미 값을 생성해 반환한다.

    extract_values_with_template()과 동일한 입출력 형태를 가지므로, 호출부에서는
    두 함수를 구분 없이 바꿔 쓸 수 있다. PDF 파일 존재 여부는 확인하지만 내용은 읽지 않는다.
    """

    if not os.path.isfile(pdf_path):
        return {
            "success": False,
            "data": None,
            "error": f"파일을 찾을 수 없습니다: {pdf_path}",
            "mock": True,
            "raw_response": None,
        }

    time.sleep(random.uniform(0.05, 0.2))

    fields = template_data.get("fields", [])
    data = _mock_data_for_template_fields(fields)
    return {
        "success": True,
        "data": data,
        "error": None,
        "mock": True,
        "raw_response": None,
    }


def extract_values_from_template(
    pdf_path: str, template_data: Dict[str, Any], doc_name: Optional[str] = None
) -> Dict[str, Any]:
    """USE_MOCK 환경변수 값에 따라 extract_values_with_template 또는
    extract_values_with_template_mock 을 호출하는 진입점.

    templates/*.json 파일을 로드하는 책임은 호출부(예: 스크립트)에 있으며,
    이 함수는 이미 로드된 template_data(dict)를 받는다.
    """

    if is_mock_mode():
        return extract_values_with_template_mock(pdf_path, template_data)
    return extract_values_with_template(pdf_path, template_data, doc_name=doc_name)
