# 규정 데이터 (Demo Sample)

⚠️ **주의**: 이 디렉토리의 데이터는 **데모/개발용 샘플**입니다.

실제 통관 규정은 각국 관세청, 무역협회, 관세사 등을 통해 최신 정보를 확인해야 합니다.
본 데이터는 서비스 동작 시연을 위한 예시이며, 법적 판단의 근거로 사용할 수 없습니다.

## 파일 목록

- `japan_cosmetics.json`: 한국→일본 화장품 수출 관련 규정 샘플

## AWS 전환 시

이 로컬 JSON 파일들은 나중에 다음으로 교체됩니다:
- **Amazon Bedrock Knowledge Base**: 규정 문서를 벡터화하여 저장
- **OpenSearch Serverless**: 벡터 검색 엔진
- RAG(Retrieval Augmented Generation) 패턴으로 관련 규정 자동 검색
