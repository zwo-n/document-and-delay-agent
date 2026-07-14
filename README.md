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

## 템플릿(templates/) 기반 문서 처리 CLI

`bedrock/extract_templates.py`로 만든 `templates/*.json`(문서별 필드 구조 초안)을 활용해, 아래 세 가지 상황을 각각 CLI 스크립트로 지원합니다.

```
bedrock/
  extract_template_from_document.py   # [기능 1] 템플릿 예시 문서 → templates/*.json 생성
  extract_values_from_document.py     # [기능 2] 완성된 문서 → templates/*.json 기준 값 추출
  generate_document.py                # [기능 3] 입력 값 → 최종본 docx 생성
  document_fillers/                   # [기능 3] doc_type별 docx 필드 채우기 함수 모음
templates/            # 문서 타입별 필드 구조(칼럼명/타입) 정의 (기능 1의 결과물)
extracted/            # 완성된 문서에서 뽑아낸 실제 값 (기능 2의 결과물, 검증 단계 입력으로 사용)
generated/            # 값을 채워 생성한 최종 docx (기능 3의 결과물)
mock_data/            # 기능 3 테스트용 샘플 입력 값 JSON (검증 로직 연동 전 임시 데이터)
```

세 스크립트 모두 내부적으로 `bedrock/extractor.py`의 함수를 사용하며, 기존 `call_bedrock()`(값 추출, schemas.py 기준) 및 `extract_template_structure()`(템플릿 구조 추출)는 전혀 수정하지 않고 별도 함수(`extract_template_from_document` 계열, `extract_values_with_template` 계열)로 분리했습니다.

### 기능 1. 템플릿 예시 문서 업로드 → 칼럼명/타입 추출 (`templates/`에 저장)

아직 견본 서식이 없는 새로운 문서 타입(예: 베트남 원산지증명서)이 생겼을 때, PDF 견본 한 건을 넣으면 그 문서의 필드 구조(칼럼명, 영문 키, 데이터 타입, 반복 여부)를 추출해 `templates/{key}_template.json`으로 저장합니다.

```bash
python3 bedrock/extract_template_from_document.py \
  --pdf "/path/to/베트남_원산지증명서_견본.pdf" \
  --label "베트남 원산지증명서 (Vietnam Certificate of Origin)" \
  --key vietnam_certificate_of_origin
```

- `--label`: 문서 종류를 설명하는 라벨. 프롬프트에 그대로 들어가 모델이 문서 종류를 이해하는 데 쓰입니다.
- `--key`: 결과 파일명(`templates/{key}_template.json`)과 Bedrock에 전달되는 문서 이름에 쓰이는 영문 키. 생략하면 `--label`에서 영문/숫자만 뽑아 자동으로 유추하지만, 라벨이 한글로만 되어 있으면 유의미한 키를 만들 수 없으므로 직접 지정하는 것을 권장합니다.
- 실제 Amazon Bedrock Converse API를 호출합니다 (Mock 모드 없음). 새 서식을 분석해 스키마 초안을 만드는 1회성 작업이라 실제 문서 내용을 읽어야 의미가 있기 때문입니다. AWS 자격증명이 `.env`에 설정되어 있어야 합니다.
- "테스트:검증용 문서/" 폴더의 기존 9종 PDF를 한 번에 재처리하려면 `bedrock/extract_templates.py`를 그대로 사용하면 됩니다. 이 스크립트는 그 배치 스크립트의 범용(단일 파일) 버전입니다.

### 기능 2. 완성된 문서 업로드 → templates/ 형식대로 값 추출 (`extracted/`에 저장, 검증 단계 입력)

값이 실제로 채워진 완성된 문서를 업로드하면, `templates/*.json`에 정의된 필드 구조를 기준으로 실제 값을 추출해 `extracted/{output-name}.json`으로 저장합니다. 이 결과를 뒷단 검증(validation) 로직의 입력으로 바로 사용할 수 있습니다.

```bash
# templates/commercial_invoice_template.json 을 기준으로 값 추출
python3 bedrock/extract_values_from_document.py \
  --pdf "테스트:검증용 문서/상업송장.pdf" \
  --template-key commercial_invoice

# 템플릿 파일 경로를 직접 지정하는 것도 가능
python3 bedrock/extract_values_from_document.py \
  --pdf "/path/to/내가업로드한_상업송장.pdf" \
  --template templates/commercial_invoice_template.json \
  --output-name my_invoice_case1
```

- `--template-key`: `templates/{key}_template.json`을 찾기 위한 키. `--template`으로 파일 경로를 직접 줘도 됩니다.
- `--output-name`: 결과 파일명(확장자 제외). 생략하면 `--template-key` 또는 PDF 파일명 기준으로 자동 지정됩니다.
- `USE_MOCK` 환경변수로 Mock/실제 모드가 전환되는, 기존 `batch_test.py`와 동일한 패턴입니다.
  - `USE_MOCK=true` (기본값): AWS 호출 없이 템플릿 필드 구조에 맞는 더미 값을 생성해 저장. PDF 내용은 읽지 않고 존재 여부만 확인합니다.
  - `USE_MOCK=false`: 실제 Bedrock Converse API를 호출해 PDF에 적힌 실제 값을 추출합니다.
- 결과 JSON은 템플릿의 `field_key`를 key로 사용하며, `data_type`이 `array`인 필드는 하위 `field_key`를 가진 객체 배열로 채워집니다.

```bash
# Mock 모드로 빠르게 동작 확인
USE_MOCK=true python3 bedrock/extract_values_from_document.py \
  --pdf "테스트:검증용 문서/상업송장.pdf" \
  --template-key commercial_invoice
# -> extracted/commercial_invoice.json 생성, 콘솔에 [OK] .../ (mock=True) 로그 출력
```

> 참고: `output/*.json`(schemas.py의 `DOCUMENT_SCHEMAS` 기준, `batch_test.py`가 생성)과 `extracted/*.json`(templates/*.json 기준, 이 스크립트가 생성)은 서로 다른 필드 이름 체계를 가질 수 있습니다. 아직 `schemas.py`에 상세 필드가 반영되지 않은 문서 타입(가격신고서 등 6종)은 `extracted/` 경로로 먼저 값을 추출해보고, 이후 `schemas.py`를 다듬을 때 참고 자료로 활용하면 됩니다.

### 기능 3. 입력 값 → 최종본 docx 문서 생성 (`generated/`에 저장)

기능 2(또는 별도의 검증 로직)를 통해 확보한 값을, `templates/{doc_type}_template.json`의 `field_key` 구조 그대로 입력받아 `최종본 생성용 문서/`의 레이아웃 기준 docx에 채워 넣어 최종 문서를 생성합니다. **이 단계는 입력 값에 대한 검증(validation)을 하지 않습니다.** 이미 검증된 값이 들어온다고 가정하고 문서 생성만 수행하며, 검증은 별도 담당자의 파트입니다.

```bash
# mock_data/{doc_type}_sample_values.json 을 읽어 바로 테스트 (검증 로직 연동 전)
python3 bedrock/generate_document.py --doc-type simplified_export_declaration --mock

# 실제(또는 검증을 마친) 값 JSON 파일로 생성
python3 bedrock/generate_document.py \
  --doc-type simplified_export_declaration \
  --values-file /path/to/my_values.json \
  --output-name my_case_001
```

- `--doc-type`: `templates/{doc_type}_template.json` 파일명과 매칭되는 영문 key.
- `--values-file`: `templates/{doc_type}_template.json`의 `field_key` 구조(중첩 array 포함)를 따르는 값 JSON 파일. `--mock`을 쓰지 않는 경우 필수입니다.
- `--mock`: `mock_data/{doc_type}_sample_values.json`을 입력 값으로 사용합니다. 검증 로직 담당자가 아직 값을 넘겨주기 전에도, 동일한 형태의 샘플 데이터로 문서 생성 로직만 먼저 테스트할 수 있습니다.
- `--output-name`: 결과 파일명(확장자 제외). 생략하면 `--doc-type` 그대로 사용합니다.
- 결과는 `generated/{output-name 또는 doc-type}.docx`로 저장됩니다.
- doc_type별 실제 채우기 로직은 `bedrock/document_fillers/{doc_type}.py`에 분리되어 있습니다 (문서마다 표/문단 레이아웃이 완전히 다르므로 공통 로직으로 일반화하지 않았습니다). 새 문서 타입을 추가하려면:
  1. `templates/{doc_type}_template.json`이 이미 있어야 합니다 (기능 1로 생성).
  2. `최종본 생성용 문서/`에 해당 문서의 레이아웃 기준 docx가 있어야 합니다.
  3. `bedrock/document_fillers/{doc_type}.py`에 `fill(doc, values)` 함수를 작성합니다.
  4. `bedrock/document_fillers/__init__.py`의 `REFERENCE_DOCX_FILENAMES`, `FILLERS`에 등록합니다.
- 현재 `simplified_export_declaration`(간이수출신고서) 1종만 filler가 구현되어 있습니다. 나머지 문서 타입은 `REFERENCE_DOCX_FILENAMES`에 레이아웃 기준 docx 매핑만 등록되어 있고 `FILLERS`에는 없어, `generate_document()` 호출 시 `NotImplementedError`가 발생합니다 (팀원 각자 파트에서 추가할 예정).

> **간이수출신고서 filler의 스코프 제한**: 참고 서식 `간이수출신고서.docx`는 하나의 신고를 갑지/을지 × (적재전/적재후/수출이행) × (국문/영문) 총 11장 가량의 동일 내용 사본으로 반복 출력하는 다중 페이지 서식입니다. 현재 구현은 "갑지(국문) 최초 1페이지"에 해당하는 표만 정확히 채우고, 나머지 반복 사본은 원본 placeholder를 그대로 둡니다. 또한 `items` 배열은 이 서식이 한 번에 1개 품목만 표현 가능한 구조라 첫 번째 원소만 반영합니다.

```bash
# Mock 데이터로 빠르게 동작 확인
python3 bedrock/generate_document.py --doc-type simplified_export_declaration --mock
# -> generated/simplified_export_declaration.docx 생성
# 최종본 생성용 문서/간이수출신고서.docx 와 나란히 열어 표/문단 레이아웃이 동일한지,
# mock_data/simplified_export_declaration_sample_values.json 의 값이 올바른 위치에
# 채워졌는지 비교해서 확인할 수 있습니다.
```
