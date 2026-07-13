# 팀원 로컬 개발 환경 설정 가이드

AWS 리소스(S3 버킷, DynamoDB 테이블 3개)는 이미 팀 계정에 만들어져 있습니다.
**각자 새로 만들 필요 없고, 아래대로 본인 컴퓨터에 접속 정보만 등록하면 됩니다.**

## 1. 사전 준비물

- AWS 팀 관리자에게 받은 본인 계정의 **Access Key ID / Secret Access Key**
  (IAM 사용자 이름은 각자 다름, `team05` 그룹에 이미 포함되어 있음)
- AWS CLI 설치 여부 확인:
  ```bash
  aws --version
  ```
  설치 안 되어 있으면: `brew install awscli` (macOS) 또는 https://aws.amazon.com/cli/ 참고

## 2. AWS 자격증명 등록 (한 번만 하면 됨)

터미널에서:

```bash
aws configure
```

아래 4개를 순서대로 입력합니다.

```
AWS Access Key ID [None]: <본인 access key 입력>
AWS Secret Access Key [None]: <본인 secret key 입력>
Default region name [None]: ap-northeast-2
Default output format [None]: json
```

완료되면 `~/.aws/credentials`, `~/.aws/config` 파일에 저장됩니다 (코드에는 절대 안 들어감).

## 3. 접속 확인

```bash
aws sts get-caller-identity
```

아래처럼 본인 계정 정보가 나오면 정상입니다.

```json
{
    "UserId": "...",
    "Account": "379995600109",
    "Arn": "arn:aws:iam::379995600109:user/본인아이디"
}
```

에러가 나면 키를 잘못 입력했거나 region 설정이 빠진 경우입니다. `aws configure list`로 현재 설정을 다시 확인하세요.

## 4. 리소스 접근 확인 (선택)

```bash
# S3 버킷 폴더 확인
aws s3 ls s3://customs-ai-pbl-8-379995600109-ap-northeast-2-an/

# DynamoDB 테이블 목록 확인
aws dynamodb list-tables --region ap-northeast-2
```

`Documents`, `Predictions`, `Projects` 3개 테이블과 `knowledge-base/`, `original/`, `generated/`, `report/` 4개 폴더가 보이면 정상입니다.

## 5. 백엔드 실행

```bash
cd backend
./gradlew bootRun
```

Spring Boot가 `DefaultCredentialsProvider`를 사용하므로, 위에서 등록한 자격증명을 자동으로 찾아 씁니다.
코드에서 별도로 키를 설정할 필요는 없습니다 (`backend/src/main/resources/application.properties`에는 버킷 이름/테이블 이름/리전만 있음).

## 주의사항

- **모든 팀원이 같은 S3 버킷과 DynamoDB 테이블을 공유**합니다. 내가 만든 테스트 데이터가 다른 사람 화면에도 보일 수 있으니, 테스트 후에는 만든 데이터를 정리해주세요.
- Access Key는 절대 git에 커밋하거나 슬랙/카톡 등에 평문으로 올리지 마세요. `.gitignore`에 `.aws/`나 자격증명 파일이 포함되지 않도록 이미 설정되어 있지만, 개인 실수로 커밋하지 않도록 주의합니다.
- 키가 유출된 것 같으면 즉시 팀 관리자에게 알려서 IAM 콘솔에서 키를 폐기(rotate)해야 합니다.

---

# 배포 시 AWS 정보는 어떻게 관리하나

로컬 개발과 배포(운영) 환경의 근본적인 차이는 **"자격증명을 어디서 어떻게 넘겨주느냐"** 입니다.
코드(`AwsConfig.java`)는 항상 `DefaultCredentialsProvider`만 사용하므로 코드 변경은 필요 없고,
**실행 환경이 자격증명을 자동으로 제공하도록 인프라를 구성**하는 방식입니다.

## 로컬 vs 배포 비교

| 항목 | 로컬 개발 (지금) | 배포 (운영) |
|------|----------------|-------------|
| 자격증명 | 개인 IAM 사용자의 Access Key (`~/.aws/credentials`) | **IAM Role** (키 없음) |
| 저장 위치 | 각자 컴퓨터 | 서버가 자동으로 발급받음 (메모리에만, 자동 만료/갱신) |
| 코드 수정 필요? | 없음 | 없음 (동일한 `DefaultCredentialsProvider`가 자동 인식) |

## 왜 배포할 때 Access Key를 그대로 쓰면 안 되나

- Access Key는 만료가 없어서 유출되면 계속 악용 가능 (실제로 이런 사고로 큰 비용 청구되는 사례가 흔함)
- 서버 이미지나 설정 파일에 키를 넣으면 유출 경로가 늘어남
- AWS가 권장하는 방식은 **IAM Role**: 서버(EC2/ECS/Lambda)에 역할을 "붙여주기"만 하면, SDK가 자동으로 임시 자격증명을 발급받아 쓰고 주기적으로 갱신함. 키를 사람이 관리할 필요가 없음

## 배포 시 실제로 해야 하는 것 (개념)

1. **IAM Role 생성** (Access Key 발급 아님)
   - S3 버킷 읽기/쓰기, DynamoDB 3개 테이블 읽기/쓰기 권한만 가진 Role을 하나 만듦 (`docs/aws-setup.md`의 IAM 정책 예시 참고)

2. **서버에 Role을 연결**
   - EC2에 배포 → EC2 인스턴스에 "IAM 인스턴스 프로필"로 위 Role 연결
   - ECS/Fargate에 배포 → Task Definition의 "Task Role"로 위 Role 지정
   - Lambda에 배포 → Lambda 함수의 "실행 역할(Execution Role)"로 지정

3. **비밀번호/키가 필요한 다른 값**(있다면)은 AWS Secrets Manager 또는 Parameter Store에 저장하고, 서버가 IAM Role 권한으로 그 값을 읽어오게 함. 이번 프로젝트는 AWS 자격증명 자체 외에 별도 비밀값은 없음.

4. **region/버킷명/테이블명**은 지금처럼 `application.properties`에 두거나, 배포 환경별로 다르면 환경변수로 오버라이드 (Spring Boot는 `application.properties` 값을 환경변수로 덮어쓸 수 있음, 예: `AWS_S3_BUCKET=...`).

즉, 배포할 때는 "누가 어떤 키를 갖고 있느냐"가 아니라 **"어떤 서버가 어떤 Role을 달고 있느냐"**로 관리 방식이 바뀝니다.
지금 코드는 이미 이 전환에 대응하도록 짜여 있어서(`DefaultCredentialsProvider`), 배포 시점에 코드를 고칠 필요 없이 인프라 설정만 바꾸면 됩니다.

## 배포 담당자용 체크리스트 (EC2에 백엔드 올리는 경우, 가장 흔한 학교 프로젝트 케이스)

이 프로젝트 규모(학교 PBL)에서 제일 간단한 배포 방식은 **EC2 인스턴스 하나에 Spring Boot jar를 올려서 실행**하는 것입니다. 순서대로 따라하면 됩니다.

### 1) IAM Role 생성 (콘솔)

1. AWS 콘솔 → IAM → 역할(Roles) → **역할 생성**
2. 신뢰할 수 있는 엔터티: **AWS 서비스** → 사용 사례: **EC2** 선택
3. 권한 정책: 아래 인라인 정책을 새로 만들어 연결 (`docs/aws-setup.md`의 정책 예시와 동일하게, S3 버킷+DynamoDB 3개 테이블로 범위를 좁힘)
4. 역할 이름 예: `customs-ai-ec2-role` 로 생성 완료

### 2) EC2 인스턴스에 Role 연결

- **인스턴스를 새로 만드는 경우**: 인스턴스 생성 화면의 "IAM 인스턴스 프로필" 항목에서 위에서 만든 `customs-ai-ec2-role` 선택
- **이미 떠있는 인스턴스에 붙이는 경우**: EC2 콘솔 → 인스턴스 선택 → 작업(Actions) → 보안(Security) → **IAM 역할 수정** → `customs-ai-ec2-role` 선택

### 3) 서버에서 확인

EC2에 SSH 접속 후, **access key를 따로 설정하지 않고도** 아래 명령이 성공하면 Role이 잘 붙은 것입니다.

```bash
aws sts get-caller-identity
```

`Arn`이 `arn:aws:sts::379995600109:assumed-role/customs-ai-ec2-role/...` 형태로 나오면 정상 (IAM 사용자가 아니라 Role로 인증된 것).

### 4) 애플리케이션 배포

```bash
# 로컬에서 빌드
cd backend
./gradlew bootJar

# 생성된 jar를 EC2로 전송 (scp 예시)
scp -i <키페어.pem> build/libs/*.jar ec2-user@<EC2 퍼블릭 IP>:~/app.jar

# EC2에서 실행
ssh -i <키페어.pem> ec2-user@<EC2 퍼블릭 IP>
java -jar app.jar
```

`application.properties`는 코드에 이미 포함되어 있으므로 별도 설정 파일을 옮길 필요는 없습니다.
포트(`server.port=8000`)를 외부에서 접속하려면 EC2 보안 그룹(Security Group)에서 해당 포트를 인바운드 허용해야 합니다.

### 5) 프론트엔드 배포 (참고)

프론트(React/Vite)는 백엔드와 별개로 정적 파일이라, 보통 **S3 정적 웹 호스팅 + CloudFront** 또는 **Vercel/Netlify** 중 하나를 씁니다. 이 프로젝트 스코프에서는 아직 정해진 방식이 없으므로, 백엔드 배포 후 팀에서 논의해 결정하면 됩니다.

### 배포 후 계속 신경 써야 할 것

- EC2를 계속 켜두면 요금이 계속 나갑니다. 테스트 끝나면 인스턴스를 **중지(Stop)**하거나, 완전히 끝났으면 **종료(Terminate)**하세요.
- IAM Role 권한은 필요한 만큼만 (S3 이 버킷, DynamoDB 이 3개 테이블) 유지하고, 나중에 다른 서비스가 필요해지면 그때 권한을 추가하는 방식을 권장합니다.
