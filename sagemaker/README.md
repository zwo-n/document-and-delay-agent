# SageMaker 통관 지연 예측 모델

## 개요
DynamoDB Predictions 테이블에 쌓인 실적 데이터를 기반으로
통관 지연일수를 예측하는 ML 모델.

## 사용 시점
- 데이터가 500건 이상 축적된 후 학습 시작 가능
- 현재는 Bedrock(규칙기반 + LLM) 방식으로 예측 중
- 데이터 충분히 쌓이면 SageMaker 모델로 전환

## 구조
```
sagemaker/
├── train.py              # 학습 스크립트
├── inference.py          # 추론 스크립트 (엔드포인트 배포용)
├── preprocess.py         # 데이터 전처리
├── requirements.txt      # Python 의존성
└── README.md
```

## 입력 피처
| 피처 | 설명 | 타입 |
|------|------|------|
| hs_code_prefix | HS코드 4자리 | categorical |
| import_country | 수입국 | categorical |
| export_country | 수출국 | categorical |
| transport_mode | 운송방식 (해상/항공/육로) | categorical |
| total_issues | 검증 이슈 총 수 | numeric |
| high_severity_count | 높음 이슈 수 | numeric |
| medium_severity_count | 중간 이슈 수 | numeric |
| missing_doc_count | 누락 필요서류 수 | numeric |
| doc_readiness_percent | 서류 준비율 (%) | numeric |
| is_customs_target | 세관장확인 대상 여부 | boolean |
| is_regulated_item | 규제 품목 여부 | boolean |
| total_price_usd | 거래 금액 (USD) | numeric |
| past_correction_count | 과거 보정 요청 횟수 | numeric |

## 출력
| 필드 | 설명 |
|------|------|
| predicted_days | 예상 통관 소요일 |
| confidence | 예측 신뢰도 (0~1) |
| risk_level | 위험 등급 (low/medium/high) |

## 실행 방법
```bash
# 로컬 테스트
pip install -r requirements.txt
python preprocess.py --input data/raw_predictions.json --output data/processed/
python train.py --data data/processed/ --output model/

# SageMaker 학습 (AWS CLI)
aws sagemaker create-training-job ...
```
