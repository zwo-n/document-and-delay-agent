"""
AWS Bedrock 연결 헬스체크 스크립트.

AWS 계정 로그인/자격증명/리전/권한 문제가 해결된 후 이 스크립트를 먼저
실행해서 bedrock-runtime 호출이 정상적으로 되는지 확인한다.

실행 방법 (프로젝트 루트에서):
    python3 check_aws_connection.py

확인 항목:
    1. boto3 자격증명(Credentials)이 로드되는지 (AWS_REGION, AWS_ACCESS_KEY_ID 등)
    2. bedrock (관리) 클라이언트로 사용 가능한 파운데이션 모델 목록을 조회할 수 있는지
       -> bedrock:ListFoundationModels 권한 확인
    3. bedrock-runtime 클라이언트로 BEDROCK_MODEL_ID에 대해 가벼운 Converse 호출이
       성공하는지 -> bedrock:InvokeModel 권한 및 모델 접근(access) 확인
"""

from __future__ import annotations

import os
import sys

try:
    from dotenv import load_dotenv

    load_dotenv()
except ImportError:
    pass

DEFAULT_MODEL_ID = "anthropic.claude-3-5-sonnet-20241022-v2:0"


def get_model_id() -> str:
    return os.getenv("BEDROCK_MODEL_ID", DEFAULT_MODEL_ID)


def get_region() -> str:
    return os.getenv("AWS_REGION", "us-east-1")


def check_credentials() -> bool:
    import boto3

    session = boto3.Session()
    credentials = session.get_credentials()

    if credentials is None:
        print("[FAIL] AWS 자격증명을 찾을 수 없습니다. (.env 또는 AWS 프로파일 확인)")
        return False

    frozen = credentials.get_frozen_credentials()
    masked_key = f"{frozen.access_key[:4]}...{frozen.access_key[-4:]}" if frozen.access_key else "N/A"
    print(f"[OK] 자격증명 로드 성공 (access_key={masked_key}, region={get_region()})")
    return True


def check_list_foundation_models() -> bool:
    import boto3
    from botocore.exceptions import ClientError, NoCredentialsError

    try:
        client = boto3.client("bedrock", region_name=get_region())
        response = client.list_foundation_models()
        model_count = len(response.get("modelSummaries", []))
        print(f"[OK] bedrock:ListFoundationModels 성공 (사용 가능 모델 {model_count}개)")
        return True
    except NoCredentialsError:
        print("[FAIL] 자격증명이 없어 ListFoundationModels 호출 실패")
        return False
    except ClientError as exc:
        print(f"[FAIL] ListFoundationModels 호출 실패: {exc}")
        return False


def check_invoke_model() -> bool:
    import boto3
    from botocore.exceptions import ClientError, NoCredentialsError

    model_id = get_model_id()

    try:
        client = boto3.client("bedrock-runtime", region_name=get_region())
        response = client.converse(
            modelId=model_id,
            messages=[{"role": "user", "content": [{"text": "healthcheck: reply with OK"}]}],
            inferenceConfig={"maxTokens": 16, "temperature": 0},
        )
        text = ""
        for block in response["output"]["message"]["content"]:
            if "text" in block:
                text += block["text"]
        print(f"[OK] bedrock-runtime Converse 호출 성공 (model={model_id}, 응답='{text.strip()}')")
        return True
    except NoCredentialsError:
        print("[FAIL] 자격증명이 없어 Converse 호출 실패")
        return False
    except ClientError as exc:
        print(f"[FAIL] Converse 호출 실패 (model={model_id}): {exc}")
        return False


def main() -> int:
    print("=== AWS Bedrock 연결 헬스체크 ===")

    try:
        import boto3  # noqa: F401
    except ImportError:
        print("[FAIL] boto3가 설치되어 있지 않습니다. `pip install -r requirements.txt` 를 실행하세요.")
        return 1

    ok = True
    ok &= check_credentials()
    ok &= check_list_foundation_models()
    ok &= check_invoke_model()

    print("=== 헬스체크 완료 ===")
    if ok:
        print("모든 항목이 정상입니다. USE_MOCK=false 로 설정해 실제 모드로 전환할 수 있습니다.")
        return 0

    print("일부 항목이 실패했습니다. 위 로그를 참고해 자격증명/리전/권한을 확인하세요.")
    return 1


if __name__ == "__main__":
    sys.exit(main())
