import React from 'react';

const STEPS = ['기본정보', 'Agent 진행', '검토 결과', '수정/진행 선택', '위험 예측', '최종 보고서'];

export default function StepProgressBar({ currentStep }: { currentStep: number }) {
  return (
    <div style={{ display: 'flex', alignItems: 'center', padding: '16px 24px', background: 'white', borderBottom: '1px solid #e0e0e0' }}>
      {STEPS.map((label, idx) => {
        const stepNum = idx + 1;
        const active = stepNum === currentStep;
        const done = stepNum < currentStep;
        return (
          <React.Fragment key={label}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
              <div
                style={{
                  width: 26, height: 26, borderRadius: '50%', display: 'flex', alignItems: 'center', justifyContent: 'center',
                  fontSize: 12, fontWeight: 600, color: active || done ? 'white' : '#999',
                  background: done ? '#2e7d32' : active ? '#1a237e' : '#e0e0e0',
                }}
              >
                {done ? '✓' : stepNum}
              </div>
              <span style={{ fontSize: 13, color: active ? '#1a237e' : done ? '#2e7d32' : '#999', fontWeight: active ? 600 : 400 }}>
                {label}
              </span>
            </div>
            {idx < STEPS.length - 1 && (
              <div style={{ flex: 1, height: 1, background: done ? '#2e7d32' : '#e0e0e0', margin: '0 12px' }} />
            )}
          </React.Fragment>
        );
      })}
    </div>
  );
}
