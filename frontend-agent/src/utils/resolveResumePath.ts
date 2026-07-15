import type { WorkflowSessionDetail } from '../types';

/** 세션 상세 플래그를 보고 어느 화면으로 이어서 진행할지 결정한다. (SessionListPage, LandingPage 공용) */
export function resolveResumePath(sessionId: string, detail: WorkflowSessionDetail): string {
  if (detail.reportAvailable) return `/sessions/${sessionId}/report`;
  if (detail.predictionAvailable) return `/sessions/${sessionId}/prediction`;
  if (detail.hasReviewedIssues) return `/sessions/${sessionId}/review`;
  if (detail.documentCount > 0) return `/sessions/${sessionId}/progress`;
  return `/sessions/${sessionId}/progress`;
}
