import React from 'react';

interface TransportLoadingAnimationProps {
  /** 세션의 운송방식 자유입력 텍스트 (예: "해상", "항공"). 없거나 애매하면 기본값(배)으로 통일한다. */
  transportMode?: string | null;
}

/**
 * "위험 예측" 로딩 화면용 순수 CSS 애니메이션. 지도/좌표 데이터 없이,
 * 운송수단 아이콘이 화면을 가로질러 좌→우로 이동했다가 되돌아오는 것을 반복한다.
 * 로딩이 5초 미만으로 짧으므로 애니메이션은 마운트 즉시 시작해야 한다 (딜레이 없음).
 */
export default function TransportLoadingAnimation({ transportMode }: TransportLoadingAnimationProps) {
  const icon = resolveIcon(transportMode);

  return (
    <div style={track}>
      <style>{`
        /*
         * transform은 하나의 속성이라, 키프레임에서 translateX/scaleX만 지정하면
         * 인라인 style의 translateY(-50%)가 애니메이션 동안 통째로 덮어써진다.
         * 그래서 각 키프레임에 translateY(-50%)를 함께 명시해 세로 중심을
         * 점선(dashedLine)의 y축에 계속 맞춘다.
         */
        @keyframes transport-move {
          0%   { left: 0%; transform: translateY(-50%) translateX(0) scaleX(1); }
          48%  { left: 100%; transform: translateY(-50%) translateX(-100%) scaleX(1); }
          50%  { left: 100%; transform: translateY(-50%) translateX(-100%) scaleX(-1); }
          98%  { left: 0%; transform: translateY(-50%) translateX(0) scaleX(-1); }
          100% { left: 0%; transform: translateY(-50%) translateX(0) scaleX(1); }
        }
        .transport-icon {
          animation: transport-move 3.2s ease-in-out infinite;
          animation-delay: 0s;
        }
      `}</style>
      <div style={dashedLine} />
      <span className="transport-icon" style={iconStyle}>{icon}</span>
    </div>
  );
}

/** 운송방식 텍스트가 명확히 항공을 가리킬 때만 비행기, 그 외(해상/미지정/애매함)는 기본값인 배로 통일한다. */
function resolveIcon(transportMode?: string | null): string {
  const mode = (transportMode || '').trim();
  if (/항공|비행|air|flight/i.test(mode)) return '✈️';
  return '🚢';
}

const track: React.CSSProperties = {
  position: 'relative',
  width: '100%',
  maxWidth: 280,
  height: 40,
  margin: '0 auto 16px',
};

const dashedLine: React.CSSProperties = {
  position: 'absolute',
  top: '50%',
  left: 0,
  right: 0,
  height: 0,
  borderTop: '2px dashed #c5cae9',
  transform: 'translateY(-50%)',
};

const iconStyle: React.CSSProperties = {
  position: 'absolute',
  top: '50%',
  fontSize: 26,
  transform: 'translateY(-50%)',
  lineHeight: 1,
};
