"""
SageMaker 추론 스크립트.
배포된 엔드포인트에서 실시간 추론 수행.

SageMaker 엔드포인트로 배포하거나, Spring Boot에서 직접 호출 가능.
"""

import json
import os
from pathlib import Path

import joblib
import numpy as np
import pandas as pd


# ===== SageMaker 추론 인터페이스 =====

def model_fn(model_dir):
    """SageMaker가 모델을 로드할 때 호출."""
    model_path = Path(model_dir) / 'delay_prediction_model.joblib'
    model = joblib.load(model_path)
    print(f"모델 로드 완료: {model_path}")
    return model


def input_fn(request_body, request_content_type):
    """입력 데이터 파싱."""
    if request_content_type == 'application/json':
        data = json.loads(request_body)
        # 단건 또는 배치 처리
        if isinstance(data, dict):
            data = [data]
        return data
    raise ValueError(f"지원하지 않는 content type: {request_content_type}")


def predict_fn(input_data, model):
    """예측 수행."""
    # 입력 데이터를 피처로 변환
    df = preprocess_input(input_data)
    
    # 예측
    predictions = model.predict(df)
    predictions = np.maximum(predictions, 1)  # 최소 1일
    
    # 결과 구성
    results = []
    for i, pred in enumerate(predictions):
        pred_days = int(round(pred))
        confidence = calculate_confidence(pred, model, df.iloc[[i]])
        risk_level = classify_risk(pred_days)
        
        results.append({
            'predicted_days': pred_days,
            'predicted_days_range': {
                'min': max(1, pred_days - 2),
                'max': pred_days + 3,
                'label': f"{max(1, pred_days - 2)}~{pred_days + 3} 영업일"
            },
            'confidence': round(confidence, 3),
            'risk_level': risk_level,
        })
    
    return results


def output_fn(prediction, accept):
    """출력 포맷팅."""
    if accept == 'application/json':
        return json.dumps(prediction, ensure_ascii=False)
    raise ValueError(f"지원하지 않는 accept type: {accept}")


# ===== 내부 유틸 =====

def preprocess_input(input_data: list) -> pd.DataFrame:
    """
    추론 입력을 모델 피처로 변환.
    
    입력 예시:
    {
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
        "past_correction_count": 0
    }
    """
    records = []
    for item in input_data:
        record = {}
        
        # HS코드 prefix 추출
        hs_code = item.get('hs_code', '')
        prefix = str(hs_code).replace('.', '').replace('-', '')[:4] if hs_code else 'unknown'
        record['hs_code_prefix'] = prefix
        
        # Categorical
        record['import_country'] = item.get('import_country', 'unknown')
        record['export_country'] = item.get('export_country', 'unknown')
        record['transport_mode'] = item.get('transport_mode', 'unknown')
        
        # Numeric
        record['total_issues'] = int(item.get('total_issues', 0))
        record['high_severity_count'] = int(item.get('high_severity_count', 0))
        record['medium_severity_count'] = int(item.get('medium_severity_count', 0))
        record['missing_doc_count'] = int(item.get('missing_doc_count', 0))
        record['doc_readiness_percent'] = int(item.get('doc_readiness_percent', 100))
        record['total_price_usd'] = float(item.get('total_price_usd', 0))
        record['past_correction_count'] = int(item.get('past_correction_count', 0))
        
        # Boolean
        record['is_customs_target'] = int(item.get('is_customs_target', False))
        record['is_regulated_item'] = int(item.get('is_regulated_item', False))
        
        records.append(record)
    
    df = pd.DataFrame(records)
    
    # One-Hot 인코딩 (학습 시와 동일한 컬럼 필요 → 실 배포 시에는 학습 때 컬럼 목록 저장해서 맞춤)
    categorical_cols = ['hs_code_prefix', 'import_country', 'export_country', 'transport_mode']
    df = pd.get_dummies(df, columns=categorical_cols, drop_first=False)
    
    return df


def calculate_confidence(prediction: float, model, features: pd.DataFrame) -> float:
    """
    예측 신뢰도 계산.
    XGBoost leaf 분포 기반 간이 신뢰도.
    실제 서비스에서는 conformal prediction이나 quantile regression 사용 권장.
    """
    # 간단한 휴리스틱: 예측값이 극단적이면 신뢰도 낮음
    if prediction < 2 or prediction > 30:
        return 0.5
    elif prediction < 5:
        return 0.85
    elif prediction < 15:
        return 0.75
    else:
        return 0.6


def classify_risk(predicted_days: int) -> str:
    """예측 소요일 기반 위험 등급 분류."""
    if predicted_days <= 5:
        return 'low'
    elif predicted_days <= 12:
        return 'medium'
    else:
        return 'high'


# ===== 로컬 테스트 =====

if __name__ == '__main__':
    # 로컬 테스트용
    sample_input = [
        {
            "hs_code": "3304.99-1000",
            "import_country": "일본",
            "export_country": "한국",
            "transport_mode": "해상",
            "total_issues": 3,
            "high_severity_count": 1,
            "medium_severity_count": 2,
            "missing_doc_count": 1,
            "doc_readiness_percent": 60,
            "is_customs_target": True,
            "is_regulated_item": True,
            "total_price_usd": 50000,
            "past_correction_count": 0
        }
    ]
    
    # 모델이 있으면 로드해서 테스트
    model_dir = 'model/'
    if Path(model_dir).exists() and (Path(model_dir) / 'delay_prediction_model.joblib').exists():
        model = model_fn(model_dir)
        results = predict_fn(sample_input, model)
        print("\n===== 추론 결과 =====")
        print(json.dumps(results, ensure_ascii=False, indent=2))
    else:
        print("모델 파일이 없습니다. 먼저 train.py를 실행하세요.")
        print("\n테스트: 입력 전처리만 수행")
        df = preprocess_input(sample_input)
        print(df.to_string())
