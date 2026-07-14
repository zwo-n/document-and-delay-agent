import React, { useEffect, useRef, useState } from 'react';
import type { AgentEvent } from '../types';

const TYPE_STYLE: Record<string, { label: string; color: string; bg: string; icon: string }> = {
  TASK_STARTED: { label: 'TASK', color: '#89b4fa', bg: 'rgba(137,180,250,0.12)', icon: '▶' },
  TASK_COMPLETED: { label: 'TASK', color: '#a6e3a1', bg: 'rgba(166,227,161,0.12)', icon: '✓' },
  TOOL_STARTED: { label: 'TOOL', color: '#89dceb', bg: 'rgba(137,220,235,0.12)', icon: '●' },
  TOOL_COMPLETED: { label: 'TOOL', color: '#a6e3a1', bg: 'rgba(166,227,161,0.12)', icon: '✓' },
  INFO: { label: 'INFO', color: '#cdd6f4', bg: 'transparent', icon: 'ℹ' },
  WARNING: { label: 'WARN', color: '#f9e2af', bg: 'rgba(249,226,175,0.12)', icon: '⚠' },
  ERROR: { label: 'ERROR', color: '#f38ba8', bg: 'rgba(243,139,168,0.14)', icon: '✗' },
};

/**
 * 터미널처럼 로그가 아래로 쌓이는 Agent 실행 로그.
 * 기존엔 이벤트 1건이 4줄(시간/타입뱃지/메시지/구분선)로 늘어져 가독성이 떨어졌던 문제를
 * 한 줄 압축(시간 + 아이콘 + 배지 + 메시지) + 필터 토글로 개선했다.
 */
export default function AgentLogTerminal({ events }: { events: AgentEvent[] }) {
  const containerRef = useRef<HTMLDivElement>(null);
  const [autoScroll, setAutoScroll] = useState(true);
  const [hideInfo, setHideInfo] = useState(false);

  const visibleEvents = hideInfo ? events.filter((e) => e.type !== 'INFO') : events;

  useEffect(() => {
    if (autoScroll && containerRef.current) {
      containerRef.current.scrollTop = containerRef.current.scrollHeight;
    }
  }, [visibleEvents, autoScroll]);

  const handleScroll = () => {
    const el = containerRef.current;
    if (!el) return;
    const nearBottom = el.scrollHeight - el.scrollTop - el.clientHeight < 40;
    setAutoScroll(nearBottom);
  };

  return (
    <div style={{ background: '#11111b', borderRadius: 8, overflow: 'hidden' }}>
      <div style={{
        display: 'flex', justifyContent: 'space-between', alignItems: 'center',
        padding: '8px 14px', borderBottom: '1px solid #1e1e2e', fontSize: 11, color: '#6c7086', fontFamily: 'monospace',
      }}>
        <span>Agent Log ({visibleEvents.length})</span>
        <label style={{ cursor: 'pointer', userSelect: 'none' }}>
          <input type="checkbox" checked={hideInfo} onChange={(e) => setHideInfo(e.target.checked)} style={{ marginRight: 4 }} />
          INFO 숨기기
        </label>
      </div>
      <div
        ref={containerRef}
        onScroll={handleScroll}
        style={{
          color: '#cdd6f4', padding: '8px 14px', fontFamily: 'monospace', fontSize: 12.5,
          height: 320, overflowY: 'auto',
        }}
      >
        {visibleEvents.length === 0 && <div style={{ color: '#6c7086', padding: '8px 0' }}>로그를 기다리는 중...</div>}
        {visibleEvents.map((event) => {
          const style = TYPE_STYLE[event.type] || TYPE_STYLE.INFO;
          const time = event.timestamp?.split('T')[1]?.slice(0, 8) || '';
          return (
            <div
              key={event.eventId}
              style={{
                display: 'flex', alignItems: 'baseline', gap: 8, padding: '3px 6px', borderRadius: 4,
                background: style.bg, marginBottom: 2,
              }}
            >
              <span style={{ color: '#585b70', flexShrink: 0 }}>{time}</span>
              <span style={{ color: style.color, flexShrink: 0, width: 14, textAlign: 'center' }}>{style.icon}</span>
              <span style={{
                color: style.color, fontWeight: 700, flexShrink: 0, fontSize: 11,
                padding: '1px 6px', borderRadius: 3, background: 'rgba(255,255,255,0.06)',
              }}>
                {event.tool || style.label}
              </span>
              <span style={{ color: '#cdd6f4', wordBreak: 'break-word' }}>
                {event.taskLabel && <strong style={{ color: '#f5c2e7' }}>{event.taskLabel}: </strong>}
                {event.message}
              </span>
            </div>
          );
        })}
      </div>
    </div>
  );
}
