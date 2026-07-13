# AI 기반 통관 서류 자동 작성 및 검토 서비스

> ⚠️ 본 서비스는 실제 법률/통관 판단을 대체하지 않는 **검토 보조 도구**입니다.

## 프로젝트 개요

수출 정보를 입력하면 국가·품목별 통관 규정에 맞춰 필요 서류를 추천하고, Commercial Invoice/Packing List 등의 통관 서류 초안을 자동 작성합니다. 이후 서류의 누락, 오류, 불일치 등을 검토하고 지연 위험도를 예측합니다.

## 주요 기능

| 기능 | 설명 |
|------|------|
| 서류 추천 | 수출국/수입국/품목/HS Code 기반 필요 서류 목록 추천 |
| 서류 자동 작성 | Commercial Invoice, Packing List 초안 생성 |
| 서류 업로드 + OCR | PDF/이미지 업로드 → 텍스트 추출 |
| 서류 검토 | 누락/불일치/규제 위반 자동 탐지 |
| 수정 제안 | 자동 수정 가능 항목은 원클릭 반영 |
| 지연 위험도 예측 | 규칙 기반 점수화로 low/medium/high 분류 |
| 검토 보고서 | 마크다운 보고서 생성 + 다운로드 |
| 통관 결과 기록 | 실제 결과 입력 → 다음 건 참고용 |
| 템플릿 재사용 | 과거 통관 완료 건을 템플릿으로 활용 |

## 실행 방법

### 백엔드

```bash
cd backend
python3 -m venv venv
source venv/bin/activate
pip install -r requirements.txt
uvicorn main:app --reload --port 8000
```

API 문서: http://localhost:8000/docs

### 프론트엔드

```bash
cd frontend
npm install
npm start
```

접속: http://localhost:3000

## 폴더 구조

```
/backend
  main.py                         # FastAPI 엔트리포인트
  /src
    /models                       # SQLAlchemy 모델 (8개 엔티티)
    /providers                    # Provider 인터페이스 + Mock 구현
      ai_provider.py              # → Amazon Bedrock
      mock_ai_provider.py
      ocr_provider.py             # → Amazon Textract
      mock_ocr_provider.py
      regulation_search_provider.py  # → Bedrock KB + OpenSearch
      local_regulation_search_provider.py
      notification_provider.py    # → Amazon SNS
      mock_notification_provider.py
    /services                     # 비즈니스 로직 (8개 서비스)
    /routes                       # API 라우터
    /data/regulations             # 로컬 규정 데이터 (JSON)
    dependencies.py               # 의존성 주입 (Provider 교체 지점)

/frontend
  /src
    /pages                        # 페이지 컴포넌트 (8개 단계)
    /api/client.ts                # Axios API 클라이언트
    /types/index.ts               # TypeScript 타입 정의
```

## Mock Provider 설명

모든 외부 서비스는 Provider 인터페이스로 추상화되어 있으며, MVP에서는 Mock/Local 구현을 사용합니다.

| Provider | Mock 동작 | 실제 AWS 서비스 |
|----------|----------|----------------|
| AIProvider | 규칙 기반 문서 생성 | Amazon Bedrock (Claude 등) |
| OCRProvider | 샘플 텍스트 반환 | Amazon Textract |
| RegulationSearchProvider | 로컬 JSON 검색 | Bedrock KB + OpenSearch Serverless |
| NotificationProvider | 콘솔 로그 출력 | Amazon SNS |

## AWS 서비스로 확장하는 방법

1. `backend/src/dependencies.py` 파일을 열어 Mock Provider를 실제 AWS Provider로 교체
2. 각 Provider 파일의 주석에 교체 방법이 명시되어 있음

```python
# dependencies.py 에서 교체 예시:
# from src.providers.mock_ai_provider import MockAIProvider
from src.providers.bedrock_ai_provider import BedrockAIProvider  # 새로 구현

ai_provider = BedrockAIProvider(model_id="anthropic.claude-3-sonnet")
```

### AWS 매핑 전체

| 기능 | AWS 서비스 |
|------|-----------|
| 사용자 인증 | Amazon Cognito |
| 원본서류 저장 | Amazon DynamoDB (400KB 아이템 제한 주의, 대용량 시 별도 저장소 검토) |
| OCR | Amazon Textract (Agent가 아닌 일반 Process로 호출) |
| 규정 검색 (RAG) | Bedrock Knowledge Base + OpenSearch Serverless |
| 문서 작성/검토/보고서 AI | Amazon Bedrock Foundation Models (Compliance Agent로 통합) |
| 안전한 응답 제어 | Amazon Bedrock Guardrails |
| 이력 저장 | Amazon DynamoDB |
| 지연 예측 고도화 | Amazon SageMaker (현재는 규칙 기반 Process) |
| 완료 알림 | Amazon SNS |
| 로그/모니터링 | Amazon CloudWatch |

> 상세 아키텍처(에이전트 통합, 배치 흐름 등)는 [docs/architecture.md](docs/architecture.md) 참고.

## 데모 시나리오 (한국 → 일본 화장품 수출)

1. **수출 건 생성**: "🎯 데모 데이터 채우기" 버튼 클릭 (원산지 정보 일부러 누락)
2. **서류 추천**: 화장품 규정 기반으로 성분표, 제조증명서, 원산지 증명서 등 추천
3. **서류 생성**: Commercial Invoice + Packing List 초안 자동 생성
4. **서류 편집**: Packing List 수량을 Invoice와 다르게 수정 (불일치 테스트)
5. **서류 검토**: 수량 불일치, 원산지 누락, 화장품 추가자료 필요 등 탐지
6. **수정 반영**: 자동 수정 가능 항목 원클릭 반영
7. **지연 위험도**: "중간" 또는 "높음" 출력
8. **보고서 생성**: 마크다운 보고서 다운로드
9. **통관 결과 입력**: 실제 결과 기록
10. **템플릿 재사용**: 다음 건 생성 시 과거 건 참고

## 기술 스택

- **Frontend**: React 18 + TypeScript + React Router
- **Backend**: Spring Boot (Java) + JPA
- **Database**: H2 (개발), DynamoDB (운영 전환 가능)
- **원본서류 저장**: 로컬 uploads/ (개발), DynamoDB (운영 전환 대상, S3 아님)

## 샘플 규정 데이터

`backend/src/data/regulations/japan_cosmetics.json`에 한국→일본 화장품 수출 관련 데모 규정 포함:
- 일본 약기법 화장품 수입 규정
- 한일 FTA/RCEP 원산지 증명 요건
- 일본 수입 통관 기본 요건
- HS Code 불일치 주의사항

## Bedrock 문서 추출 모듈 (Document Agent)

`bedrock/` 폴더는 Amazon Bedrock(Claude)을 이용해 통관 서류 PDF에서 구조화된 정보를 추출하는 스크립트 모음입니다. AWS 계정 연동 여부와 무관하게 Mock 모드로 개발/테스트할 수 있도록 설계했습니다.

```
bedrock/
  schemas.py       # 문서 타입별 추출 스키마 (base + 9종 확장)
  extractor.py     # Bedrock 호출 로직 (call_bedrock / call_bedrock_mock)
  batch_test.py    # "테스트:검증용 문서/" 9개 PDF 순회 테스트
  validator.py     # 필수 필드 검증 유틸
check_aws_connection.py   # bedrock-runtime 연결 헬스체크
output/                   # 추출 결과 JSON 저장 위치
```

### Mock 모드로 실행하기 (AWS 계정 없이도 가능)

```bash
cd customs-ai-agent
python3 -m venv venv
source venv/bin/activate
pip install -r requirements.txt

cp .env.example .env   # USE_MOCK=true (기본값) 그대로 사용

python3 bedrock/batch_test.py
```

`output/{문서타입}.json` 형식으로 9개 결과 파일이 생성되고, 콘솔에 성공/실패 여부와 소요 시간이 출력됩니다. Mock 모드에서는 실제 PDF 내용을 읽지 않고 파일 존재 여부만 확인한 뒤, 스키마에 맞춘 더미 값을 채워 반환합니다.

### 실제 Bedrock 모드로 전환하기

1. AWS 계정 로그인 및 Bedrock 모델 액세스 활성화 후, 아래 중 하나로 자격증명을 설정합니다.
   - `.env`에 `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` 직접 입력, 또는
   - `aws configure` 로 기본 프로파일 설정 (이 경우 `.env`의 자격증명 항목은 비워둠)
2. `.env`에서 `USE_MOCK=false` 로 변경하고, 필요 시 `BEDROCK_MODEL_ID` / `AWS_REGION`을 조정합니다.
3. 연결이 정상인지 먼저 확인합니다.
   ```bash
   python3 check_aws_connection.py
   ```
4. 정상 확인 후 동일하게 배치 테스트를 실행하면 실제 Bedrock 호출로 전환됩니다.
   ```bash
   python3 bedrock/batch_test.py
   ```

### 필수 필드 검증

```python
from bedrock.validator import validate_extraction
import json

data = json.load(open("output/commercial_invoice.json", encoding="utf-8"))
print(validate_extraction("commercial_invoice", data))
# {'doc_type': 'commercial_invoice', 'valid': True, 'missing_fields': []}
```

Mock 모드로 생성한 결과에도 동일하게 사용할 수 있습니다.

### 현재 스키마 상세화 상태

| 문서 타입 | 상태 |
|-----------|------|
| 상업송장 (commercial_invoice) | 상세 필드 정의 완료 |
| 포장명세서 (packing_list) | 상세 필드 정의 완료 |
| 수출신고서·수출신고필증 (export_declaration) | 상세 필드 정의 완료 |
| 가격신고서 / 간이수출신고서 / 관세감면신청서 / 국내제조(포괄)확인서 / 선하증권 / 원산지증명서 | 공통(base) 필드만 정의, 추가 필드는 `bedrock/schemas.py`에서 확장 예정 |
