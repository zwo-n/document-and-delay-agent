"""
SageMaker 학습 스크립트.
XGBoost 기반 통관 지연일수 예측 모델 학습.

SageMaker 학습 Job에서 실행되거나, 로컬에서 직접 실행 가능.
"""

import argparse
import os
import json
from pathlib import Path

import pandas as pd
import numpy as np
import joblib
from sklearn.model_selection import cross_val_score
from sklearn.metrics import mean_absolute_error, mean_squared_error, r2_score
import xgboost as xgb


TARGET = 'actual_days'


def load_data(data_dir: str):
    """학습/테스트 데이터 로드."""
    train_path = Path(data_dir) / 'train.csv'
    test_path = Path(data_dir) / 'test.csv'
    
    train_df = pd.read_csv(train_path)
    test_df = pd.read_csv(test_path)
    
    X_train = train_df.drop(columns=[TARGET])
    y_train = train_df[TARGET]
    X_test = test_df.drop(columns=[TARGET])
    y_test = test_df[TARGET]
    
    print(f"Train: {X_train.shape}, Test: {X_test.shape}")
    return X_train, y_train, X_test, y_test


def train_model(X_train, y_train, X_test, y_test, hyperparams: dict):
    """XGBoost 회귀 모델 학습."""
    
    model = xgb.XGBRegressor(
        n_estimators=hyperparams.get('n_estimators', 200),
        max_depth=hyperparams.get('max_depth', 6),
        learning_rate=hyperparams.get('learning_rate', 0.1),
        subsample=hyperparams.get('subsample', 0.8),
        colsample_bytree=hyperparams.get('colsample_bytree', 0.8),
        min_child_weight=hyperparams.get('min_child_weight', 3),
        reg_alpha=hyperparams.get('reg_alpha', 0.1),
        reg_lambda=hyperparams.get('reg_lambda', 1.0),
        random_state=42,
        objective='reg:squarederror',
        eval_metric='mae'
    )
    
    # 학습 (early stopping)
    model.fit(
        X_train, y_train,
        eval_set=[(X_test, y_test)],
        verbose=50
    )
    
    return model


def evaluate_model(model, X_test, y_test):
    """모델 성능 평가."""
    y_pred = model.predict(X_test)
    
    # 예측값을 최소 1일로 클리핑
    y_pred = np.maximum(y_pred, 1)
    
    mae = mean_absolute_error(y_test, y_pred)
    rmse = np.sqrt(mean_squared_error(y_test, y_pred))
    r2 = r2_score(y_test, y_pred)
    
    # 비즈니스 지표: 3일 이내 정확도
    within_3_days = np.mean(np.abs(y_test - y_pred) <= 3) * 100
    
    metrics = {
        'mae': round(mae, 2),
        'rmse': round(rmse, 2),
        'r2': round(r2, 4),
        'within_3_days_accuracy': round(within_3_days, 1),
        'test_samples': len(y_test)
    }
    
    print("\n===== 모델 평가 결과 =====")
    print(f"MAE (평균 절대 오차): {mae:.2f}일")
    print(f"RMSE: {rmse:.2f}일")
    print(f"R² Score: {r2:.4f}")
    print(f"3일 이내 정확도: {within_3_days:.1f}%")
    
    return metrics


def get_feature_importance(model, feature_names):
    """피처 중요도 추출."""
    importance = model.feature_importances_
    feat_imp = sorted(zip(feature_names, importance), key=lambda x: x[1], reverse=True)
    
    print("\n===== 피처 중요도 (Top 10) =====")
    for name, imp in feat_imp[:10]:
        print(f"  {name}: {imp:.4f}")
    
    return {name: float(imp) for name, imp in feat_imp}


def save_model(model, metrics, feature_importance, output_dir: str):
    """모델과 메타데이터 저장."""
    output_path = Path(output_dir)
    output_path.mkdir(parents=True, exist_ok=True)
    
    # 모델 저장
    model_file = output_path / 'delay_prediction_model.joblib'
    joblib.dump(model, model_file)
    print(f"\n모델 저장: {model_file}")
    
    # 메타데이터 저장
    metadata = {
        'model_type': 'XGBRegressor',
        'target': TARGET,
        'metrics': metrics,
        'feature_importance': feature_importance,
        'hyperparameters': model.get_params(),
    }
    
    meta_file = output_path / 'model_metadata.json'
    with open(meta_file, 'w', encoding='utf-8') as f:
        json.dump(metadata, f, ensure_ascii=False, indent=2, default=str)
    print(f"메타데이터 저장: {meta_file}")


def main():
    parser = argparse.ArgumentParser(description='통관 지연 예측 모델 학습')
    parser.add_argument('--data', type=str, default='data/processed/', help='전처리된 데이터 디렉토리')
    parser.add_argument('--output', type=str, default='model/', help='모델 출력 디렉토리')
    parser.add_argument('--n-estimators', type=int, default=200)
    parser.add_argument('--max-depth', type=int, default=6)
    parser.add_argument('--learning-rate', type=float, default=0.1)
    
    # SageMaker 환경 변수 지원
    parser.add_argument('--model-dir', type=str, default=os.environ.get('SM_MODEL_DIR', 'model/'))
    parser.add_argument('--train', type=str, default=os.environ.get('SM_CHANNEL_TRAIN', ''))
    
    args = parser.parse_args()
    
    # SageMaker 환경이면 SM 변수 사용
    data_dir = args.train if args.train else args.data
    output_dir = args.model_dir if args.model_dir != 'model/' else args.output
    
    hyperparams = {
        'n_estimators': args.n_estimators,
        'max_depth': args.max_depth,
        'learning_rate': args.learning_rate,
        'subsample': 0.8,
        'colsample_bytree': 0.8,
    }
    
    print("===== 통관 지연 예측 모델 학습 시작 =====")
    print(f"데이터: {data_dir}")
    print(f"출력: {output_dir}")
    print(f"하이퍼파라미터: {hyperparams}")
    
    # 데이터 로드
    X_train, y_train, X_test, y_test = load_data(data_dir)
    
    # 모델 학습
    model = train_model(X_train, y_train, X_test, y_test, hyperparams)
    
    # 평가
    metrics = evaluate_model(model, X_test, y_test)
    
    # 피처 중요도
    feature_importance = get_feature_importance(model, X_train.columns.tolist())
    
    # 저장
    save_model(model, metrics, feature_importance, output_dir)
    
    print("\n===== 학습 완료 =====")


if __name__ == '__main__':
    main()
