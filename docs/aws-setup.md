# AWS 리소스 생성 가이드

백엔드(`application.properties`)가 참조하는 실제 AWS 리소스를 생성하기 위한 명령어 모음이다.
전부 `ap-northeast-2` 리전 기준이며, 실행 전 `aws configure`로 자격증명이 설정되어 있어야 한다
(로컬 개발 시 `AWS_PROFILE` 환경변수 또는 `~/.aws/credentials` 프로필 사용, 코드에는 키를 넣지 않는다).

## 1. S3 버킷 폴더 구조

버킷 자체(`customs-ai-pbl-8-379995600109-ap-northeast-2-an`)는 이미 존재한다고 가정한다.
S3는 폴더를 미리 만들 필요가 없지만(첫 업로드 시 자동 생성), 빈 폴더를 명시적으로 표시해두고 싶다면:

```bash
BUCKET=customs-ai-pbl-8-379995600109-ap-northeast-2-an

aws s3api put-object --bucket "$BUCKET" --key "knowledge-base/"
aws s3api put-object --bucket "$BUCKET" --key "original/"
aws s3api put-object --bucket "$BUCKET" --key "generated/"
aws s3api put-object --bucket "$BUCKET" --key "report/"
```

## 2. DynamoDB 테이블 3개 생성

### Projects (PK: project_id, GSI: CountryItemIndex)

```bash
aws dynamodb create-table \
  --table-name Projects \
  --attribute-definitions \
      AttributeName=project_id,AttributeType=S \
      AttributeName=country_item,AttributeType=S \
      AttributeName=created_at,AttributeType=S \
  --key-schema AttributeName=project_id,KeyType=HASH \
  --global-secondary-indexes '[
    {
      "IndexName": "CountryItemIndex",
      "KeySchema": [
        {"AttributeName": "country_item", "KeyType": "HASH"},
        {"AttributeName": "created_at", "KeyType": "RANGE"}
      ],
      "Projection": {"ProjectionType": "ALL"}
    }
  ]' \
  --billing-mode PAY_PER_REQUEST \
  --region ap-northeast-2
```

### Documents (PK: project_id, SK: document_type)

```bash
aws dynamodb create-table \
  --table-name Documents \
  --attribute-definitions \
      AttributeName=project_id,AttributeType=S \
      AttributeName=document_type,AttributeType=S \
  --key-schema \
      AttributeName=project_id,KeyType=HASH \
      AttributeName=document_type,KeyType=RANGE \
  --billing-mode PAY_PER_REQUEST \
  --region ap-northeast-2
```

### Predictions (PK: project_id)

```bash
aws dynamodb create-table \
  --table-name Predictions \
  --attribute-definitions AttributeName=project_id,AttributeType=S \
  --key-schema AttributeName=project_id,KeyType=HASH \
  --billing-mode PAY_PER_REQUEST \
  --region ap-northeast-2
```

## 3. 생성 확인

```bash
aws dynamodb list-tables --region ap-northeast-2

aws dynamodb describe-table --table-name Projects --region ap-northeast-2 \
  --query 'Table.{Status:TableStatus,GSI:GlobalSecondaryIndexes[0].IndexStatus}'
```

`TableStatus`와 `GSI` 상태가 모두 `ACTIVE`가 될 때까지 (보통 1분 이내) 대기한다.

## 4. IAM 권한 (최소 범위)

애플리케이션이 사용하는 IAM 사용자/역할에는 아래 권한이 필요하다.
`Resource`는 실제 계정 ID/리전으로 맞춰서 좁혀서 사용할 것.

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "S3Access",
      "Effect": "Allow",
      "Action": ["s3:GetObject", "s3:PutObject", "s3:DeleteObject", "s3:ListBucket"],
      "Resource": [
        "arn:aws:s3:::customs-ai-pbl-8-379995600109-ap-northeast-2-an",
        "arn:aws:s3:::customs-ai-pbl-8-379995600109-ap-northeast-2-an/*"
      ]
    },
    {
      "Sid": "DynamoDbAccess",
      "Effect": "Allow",
      "Action": [
        "dynamodb:GetItem", "dynamodb:PutItem", "dynamodb:DeleteItem",
        "dynamodb:Query", "dynamodb:Scan", "dynamodb:UpdateItem"
      ],
      "Resource": [
        "arn:aws:dynamodb:ap-northeast-2:*:table/Projects",
        "arn:aws:dynamodb:ap-northeast-2:*:table/Projects/index/*",
        "arn:aws:dynamodb:ap-northeast-2:*:table/Documents",
        "arn:aws:dynamodb:ap-northeast-2:*:table/Predictions"
      ]
    },
    {
      "Sid": "CloudWatchLogsAccess",
      "Effect": "Allow",
      "Action": [
        "logs:CreateLogGroup",
        "logs:CreateLogStream",
        "logs:PutLogEvents",
        "logs:PutRetentionPolicy",
        "logs:DescribeLogGroups",
        "logs:DescribeLogStreams"
      ],
      "Resource": "arn:aws:logs:ap-northeast-2:*:log-group:/customs-ai-agent/*"
    }
  ]
}
```

`CloudWatchLogsAccess`는 `backend/src/main/resources/logback-spring.xml`(`ca.pjer:logback-awslogs-appender`)이
애플리케이션 로그를 로그 그룹 `/customs-ai-agent/backend`로 직접 전송하는 데 필요한 최소 권한이다.
CloudWatch Agent나 EC2 배포 없이도, 로컬 실행 중에도 이 권한만 있으면 로그가 CloudWatch Logs에 쌓인다.

## 5. 로컬 실행 시 자격증명 설정

코드는 `DefaultCredentialsProvider`를 사용하므로(코드에 키 하드코딩 없음), 아래 중 하나로 설정한다.

```bash
# 방법 A: 프로필 사용 (권장)
aws configure --profile customs-ai
export AWS_PROFILE=customs-ai

# 방법 B: 환경변수
export AWS_ACCESS_KEY_ID=...
export AWS_SECRET_ACCESS_KEY=...
export AWS_REGION=ap-northeast-2
```

배포 환경(ECS/EC2)에서는 IAM Role을 붙이면 별도 설정 없이 동일한 `DefaultCredentialsProvider`가 자동으로 인식한다.

## 6. 정리(삭제) 명령어 - 주의

테스트 후 리소스를 정리해야 할 경우 (되돌릴 수 없는 작업이므로 신중히 실행):

```bash
aws dynamodb delete-table --table-name Projects --region ap-northeast-2
aws dynamodb delete-table --table-name Documents --region ap-northeast-2
aws dynamodb delete-table --table-name Predictions --region ap-northeast-2
```

S3 버킷 내용은 `original/`, `generated/`, `report/` 하위에 실제 업로드 파일이 쌓이므로
삭제 시 `aws s3 rm s3://<bucket>/<prefix> --recursive` 명령이 필요하며, 버킷 자체 삭제는 이 문서 범위 밖이다.
