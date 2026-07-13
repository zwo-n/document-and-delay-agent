"""
데이터 전처리 스크립트.
DynamoDB Predictions 테이블에서 내보낸 데이터를 학습용 피처로 변환.
"""

import json
import pandas as pd
import numpy as np
from pathlib import Path
import argparse


# ===== 피처 정의 =====

CATEGORICAL_FEATURES = [
    'hs_code_prefix',      # HS코드 4자리
    'import_country',      # 수입국
    'export_country',      # 수출국
    'transport_mode',      # 운송방식
]

NUMERIC_FEATURES = [
    'total_issues',            # 검증 이슈 총 수
    'high_severity_count',     # 높음 이슈 수
    'medium_severity_count',   # 중간 이슈 수
    'missing_doc_count',       # 누락 필요서류 수
    'doc_readiness_percent',   # 서류 준비율
    'total_price_usd',         # 거래 금액
    'past_correction_count',   # 과거 보정 요청 횟수
]

BOOLEAN_FEATURES = [
    'is_customs_target',   # 세관장확인 대상
    'is_regulated_item',   # 규제 품목
]

TARGET = 'actual_days'  # 실제 소요일 (라벨)


def load_raw_data(input_path: str) -> pd.DataFrame:
    """
    DynamoDB에서 내보낸 JSON 데이터를 DataFrame으로 로드.
    
    예상 데이터 형태 (DynamoDB Predictions 테이블):
    {
        "project_id": "...",
        "hs_code": "3304.99-1000",
        "import_country": "일본",
        "export_country": "한국",
        "transport_mode": "해상",
        "total_issues": 3,
        "high_severity_count": 1,
        "medium_severity_count": 2,
        "missing_doc_count": 1,
        "doc_readiness_percent": 60,
        "is_customs_target": true,
        "is_regulated_item": true,
        "total_price_usd": 50000,
        "past_correction_count": 0,
        "predicted_days": 7,
        "actual_days": 9,           # <-- 실적 데이터 (수동 입력 또는 시스템 기록)
        "created_at": "2026-07-01"
    }
    """
    path = Path(input_path)
    
    if path.suffix == '.json':
        with open(path, 'r', encoding='utf-8') as f:
            data = json.load(f)
        df = pd.DataFrame(data)
    elif path.suffix == '.csv':
        df = pd.read_csv(path)
    else:
        raise ValueError(f"지원하지 않는 형식: {path.suffix}")
    
    print(f"원본 데이터 로드: {len(df)}건")
    return df


def extract_features(df: pd.DataFrame) -> pd.DataFrame:
    """원본 데이터에서 학습용 피처를 추출."""
    
    processed = pd.DataFrame()
    
    # HS코드에서 4자리 prefix 추출
    if 'hs_code' in df.columns:
        processed['hs_code_prefix'] = df['hs_code'].apply(
            lambda x: str(x).replace('.', '').replace('-', '')[:4] if pd.notna(x) else 'unknown'
        )
    
    # Categorical 피처 복사
    for feat in CATEGORICAL_FEATURES:
        if feat in df.columns:
            processed[feat] = df[feat].fillna('unknown')
        elif feat != 'hs_code_prefix':  # 이미 위에서 처리
            processed[feat] = 'unknown'
    
    # Numeric 피처 복사
    for feat in NUMERIC_FEATURES:
        if feat in df.columns:
            processed[feat] = pd.to_numeric(df[feat], errors='coerce').fillna(0)
        else:
            processed[feat] = 0
    
    # Boolean 피처 복사
    for feat in BOOLEAN_FEATURES:
        if feat in df.columns:
            processed[feat] = df[feat].astype(int)
        else:
            processed[feat] = 0
    
    # 타겟 변수
    if TARGET in df.columns:
        processed[TARGET] = pd.to_numeric(df[TARGET], errors='coerce')
        # 타겟이 없는 행 제거
        processed = processed.dropna(subset=[TARGET])
    
    print(f"피처 추출 완료: {len(processed)}건, 피처 {len(processed.columns)}개")
    return processed


def encode_categoricals(df: pd.DataFrame) -> pd.DataFrame:
    """Categorical 피처를 One-Hot 인코딩."""
    
    # 빈도 낮은 카테고리 → 'other'로 통합
    for feat in CATEGORICAL_FEATURES:
        if feat in df.columns:
            value_counts = df[feat].value_counts()
            rare_values = value_counts[value_counts < 5].index
            df[feat] = df[feat].replace(rare_values, 'other')
    
    # One-Hot 인코딩
    df_encoded = pd.get_dummies(df, columns=CATEGORICAL_FEATURES, drop_first=False)
    
    print(f"인코딩 후 피처 수: {len(df_encoded.columns)}")
    return df_encoded


def create_sample_data(output_path: str, n_samples: int = 100):
    """
    학습 데이터가 없을 때 테스트용 더미 데이터 생성.
    실제 서비스에서는 DynamoDB에서 데이터를 가져와야 함.
    """
    np.random.seed(42)
    
    countries = ['일본', '미국', '중국', '독일', '베트남']
    transport_modes = ['해상', '항공', '육로']
    hs_prefixes = ['3304', '3303', '0207', '8471', '6109', '2106', '4407']
    
    data = []
    for _ in range(n_samples):
        total_issues = np.random.randint(0, 8)
        high_count = np.random.randint(0, min(3, total_issues + 1))
        medium_count = np.random.randint(0, total_issues - high_count + 1)
        missing_docs = np.random.randint(0, 4)
        is_customs = np.random.choice([0, 1], p=[0.4, 0.6])
        is_regulated = np.random.choice([0, 1], p=[0.6, 0.4])
        
        # 실제 소요일 시뮬레이션 (피처와 상관관계 반영)
        base_days = 3
        base_days += high_count * 3
        base_days += medium_count * 1.5
        base_days += missing_docs * 2.5
        base_days += is_customs * 2
        base_days += is_regulated * 1.5
        noise = np.random.normal(0, 1.5)
        actual_days = max(1, int(base_days + noise))
        
        data.append({
            'hs_code': f"{np.random.choice(hs_prefixes)}.{np.random.randint(10,99)}-{np.random.randint(1000,9999)}",
            'import_country': np.random.choice(countries),
            'export_country': '한국',
            'transport_mode': np.random.choice(transport_modes),
            'total_issues': total_issues,
            'high_severity_count': high_count,
            'medium_severity_count': medium_count,
            'missing_doc_count': missing_docs,
            'doc_readiness_percent': max(0, 100 - total_issues * 10 - missing_docs * 15),
            'is_customs_target': is_customs,
            'is_regulated_item': is_regulated,
            'total_price_usd': np.random.randint(1000, 500000),
            'past_correction_count': np.random.randint(0, 3),
            'actual_days': actual_days,
        })
    
    output_file = Path(output_path) / 'sample_predictions.json'
    output_file.parent.mkdir(parents=True, exist_ok=True)
    
    with open(output_file, 'w', encoding='utf-8') as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
    
    print(f"샘플 데이터 생성: {n_samples}건 → {output_file}")
    return output_file


def main():
    parser = argparse.ArgumentParser(description='통관 지연 예측 모델 데이터 전처리')
    parser.add_argument('--input', type=str, help='입력 데이터 경로 (JSON 또는 CSV)')
    parser.add_argument('--output', type=str, default='data/processed/', help='출력 디렉토리')
    parser.add_argument('--generate-sample', action='store_true', help='샘플 데이터 생성')
    parser.add_argument('--sample-size', type=int, default=500, help='샘플 데이터 크기')
    args = parser.parse_args()
    
    output_dir = Path(args.output)
    output_dir.mkdir(parents=True, exist_ok=True)
    
    if args.generate_sample:
        sample_file = create_sample_data(str(output_dir), args.sample_size)
        args.input = str(sample_file)
    
    if not args.input:
        print("--input 또는 --generate-sample을 지정하세요.")
        return
    
    # 데이터 로드 → 피처 추출 → 인코딩 → 저장
    df = load_raw_data(args.input)
    df_features = extract_features(df)
    df_encoded = encode_categoricals(df_features)
    
    # Train/Test 분할 (시계열이므로 시간순 분할)
    split_idx = int(len(df_encoded) * 0.8)
    train_df = df_encoded[:split_idx]
    test_df = df_encoded[split_idx:]
    
    train_df.to_csv(output_dir / 'train.csv', index=False)
    test_df.to_csv(output_dir / 'test.csv', index=False)
    
    print(f"전처리 완료: Train {len(train_df)}건, Test {len(test_df)}건")
    print(f"저장 위치: {output_dir}")


if __name__ == '__main__':
    main()
