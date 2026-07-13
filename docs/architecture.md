# 시스템 아키텍처 (AWS 전환 설계)

> 이 문서는 MVP(Mock Provider 기반)를 실제 AWS 서비스로 전환할 때의 목표 아키텍처를 정의한다.
> 현재 코드(`backend/src/main/java/com/customs/ai/provider`)의 Provider 인터페이스가 아래 각 구성요소에 대응된다.

## 변경 이력

| 날짜 | 변경 내용 |
|------|-----------|
| 최초 | Document/OCR Agent, Validation/Regulation/Report Agent 3개 분리, 원본서류 S3 저장, 배치가 Report Agent → SQS → SNS 순서 |
| 개정 | 아래 "변경 사유" 반영 |

## 변경 사유

1. **OCR: Agent → Process**
   텍스트 추출은 판단/추론이 필요 없는 결정론적 작업이라 Bedrock Agent로 감쌀 이유가 없다.
   Orchestrator가 직접 호출하는 일반 함수(Lambda 등)로 변경하고, 내부에서 Textract를 동기 호출한다.
   실제 구현(`OCRProvider` / `MockOCRProvider`)도 LLM 호출 없이 결정론적 텍스트 반환만 수행하므로 코드와 아키텍처 표현이 일치한다.

2. **원본서류 저장: Amazon S3 → Amazon DynamoDB**
   "나중에 다시 봐야 하는 데이터"이므로 DynamoDB에 저장하도록 변경.
   단, **DynamoDB 아이템은 400KB 제한**이 있어 원본 PDF/이미지 전체를 그대로 넣기 어려울 수 있다.
   - 데모/소용량 파일: base64 인코딩 후 아이템에 직접 저장 (현재 채택안)
   - 대용량 파일이 필요해지면: DynamoDB에는 메타데이터 + OCR 텍스트만 저장하고 바이너리는 별도 저장소로 분리하는 것을 권장 (추후 검토 필요)

3. **Validation Agent + Regulation RAG Agent + Report Generation Agent → Compliance Agent 1개로 통합**
   세 에이전트 모두 동일한 리소스(Bedrock Knowledge Base RAG, DynamoDB 케이스 데이터)를 사용하므로,
   하나의 **Compliance Agent**로 통합하고 내부적으로 action group 3개(`search_regulations`, `validate_documents`, `generate_report`)로 역할을 구분한다.
   실시간 흐름(Orchestrator 직접 호출)과 배치 흐름(SQS 경유)이 **동일한 Compliance Agent를 재사용**한다.

4. **Delay Prediction: Agent 라벨 → Process**
   현재 구현(`RiskPredictionService`)은 가중치 기반 규칙 계산만 수행하며 Bedrock Foundation Model을 호출하지 않는다.
   따라서 OCR과 동일한 기준으로 지금은 "Process"로 표기한다.
   향후 Amazon SageMaker 모델로 고도화되는 시점에 "Delay Prediction Agent"로 승격한다.

5. **배치 흐름 정리**
   기존 "Report Agent → SQS → Review Report → SNS"는 에이전트가 보고서를 먼저 만들고 그 뒤에 큐에 넣는 순서라 SQS의 역할이 없었다.
   `EventBridge(Cron) → SQS(대기열) → Compliance Agent(공용) → Review Report 생성 → DynamoDB 저장 → SNS 완료 알림` 순서로 수정하여
   SQS가 "처리 대기 중인 케이스 ID"를 담는 정상적인 대기열 역할을 하도록 변경했다.
   기존의 "DynamoDB → 배치 컨테이너로 주기적 비동기 조회" 화살표(애매한 폴링)는 제거하고 SQS pull 방식으로 대체했다.

## 아키텍처 다이어그램

![architecture](architecture.png)

다이어그램은 [Diagrams](https://diagrams.mingrammer.com/) 라이브러리로 실제 AWS 서비스 아이콘을 사용해 생성했다.
소스는 [`architecture_diagram.py`](architecture_diagram.py)이며, 구조를 수정하려면 이 파일을 편집한 뒤 아래 명령으로 재생성한다.

```bash
python3 -m venv .venv && source .venv/bin/activate
pip install diagrams
# Graphviz 필요 (macOS: brew install graphviz)
python3 docs/architecture_diagram.py   # docs/architecture_aws.png 생성 후 architecture.png로 교체
```

## 변경 전 → 후 요약

| 항목 | 변경 전 | 변경 후 |
|------|---------|---------|
| OCR | Document/OCR **Agent** | Document/OCR **Process** (일반 함수) |
| 원본서류 저장 | Amazon S3 | Amazon DynamoDB (400KB 제한 주의, 대용량 시 별도 검토) |
| Validation/Regulation/Report | 별도 Agent 3개 | **Compliance Agent 1개** (action group 3개) |
| Delay Prediction | Delay Prediction **Agent** | Delay Prediction **Process** (규칙기반, SageMaker 연동 시 Agent로 승격) |
| 배치 흐름 | Report Agent → SQS → Report → SNS (순서 어색) | EventBridge → SQS → **Compliance Agent(공용)** → Report → DynamoDB → SNS |
| DynamoDB 폴링 | "주기적 비동기 조회" 애매한 화살표 | 제거, SQS pull 방식으로 대체 |

## Provider 인터페이스 ↔ AWS 서비스 매핑 (현재 코드 기준)

| Provider (현재 코드) | 위치 | 대응 AWS 서비스 |
|----------------------|------|------------------|
| `AIProvider` / `MockAIProvider` | `provider/impl/` | Amazon Bedrock Foundation Models (Compliance Agent 내부) |
| `OCRProvider` / `MockOCRProvider` | `provider/impl/` | Amazon Textract (Document/OCR Process) |
| `RegulationSearchProvider` / `LocalRegulationSearchProvider` | `provider/impl/` | Bedrock Knowledge Base + OpenSearch Serverless (Compliance Agent의 search action group) |
| `NotificationProvider` / `MockNotificationProvider` | `provider/impl/` | Amazon SNS |
| `RiskPredictionService` | `service/` | 현재 순수 규칙 기반, 추후 Amazon SageMaker |
| H2 (개발) | `entity/`, `repository/` | Amazon DynamoDB (운영) |

## 참고: FTA 협정문(S3)을 그대로 둔 이유

FTA 협정문은 "원본서류"가 아니라 Bedrock Knowledge Base의 **데이터소스**이며, Knowledge Base는 S3(또는 지원되는 커넥터)를 데이터소스로 요구한다.
따라서 사용자가 업로드하는 원본서류(DynamoDB로 변경)와는 별개로 S3를 유지한다.
