import axios from 'axios';
import type {
  WorkflowSession, WorkflowSessionCreateData, WorkflowDocument,
  ReviewResult, PredictionResult, FinalReport,
  WorkflowSessionSummary, WorkflowSessionDetail, FieldEdit,
  CustomsHistory, CustomsHistoryInput,
  AgentRequest, AgentResponse,
} from '../types';

const API_BASE = (import.meta as any).env?.VITE_API_URL || 'http://localhost:8000/api';

const api = axios.create({ baseURL: API_BASE });

export const API_ROOT = API_BASE;

// === 첫 화면: 세션 목록/상세 ===

export const listSessions = () =>
  api.get<WorkflowSessionSummary[]>('/workflow/sessions');

export const getSessionDetail = (sessionId: string) =>
  api.get<WorkflowSessionDetail>(`/workflow/sessions/${sessionId}`);

// === Step1: 세션 생성 + 서류 업로드 ===

export const createSession = (data: WorkflowSessionCreateData) =>
  api.post<WorkflowSession>('/workflow/sessions', data);

export const uploadDocument = (sessionId: string, file: File, documentType?: string) => {
  const formData = new FormData();
  formData.append('file', file);
  if (documentType) formData.append('documentType', documentType);
  return api.post<WorkflowDocument>(`/workflow/sessions/${sessionId}/documents`, formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  });
};

export const listDocuments = (sessionId: string) =>
  api.get<WorkflowDocument[]>(`/workflow/sessions/${sessionId}/documents`);

/** 문서 다운로드 URL. <a href>로 그대로 써서 브라우저 기본 다운로드 동작에 맡긴다. */
export const getDocumentDownloadUrl = (sessionId: string, documentType: string) =>
  `${API_ROOT}/workflow/sessions/${sessionId}/documents/${encodeURIComponent(documentType)}/download`;

// === Step2: Document Agent 실행 ===

export const startDocumentReview = (sessionId: string) =>
  api.post<ReviewResult>(`/workflow/sessions/${sessionId}/start`);

/** 새로고침/재방문 시 Step2를 다시 실행하지 않고, 저장된 결과만 다시 조회한다. */
export const getStoredReview = (sessionId: string) =>
  api.get<ReviewResult>(`/workflow/sessions/${sessionId}/review`);

// === Step2-1: 수정 후 재검토 ===

export const reviseAndReReview = (
  sessionId: string,
  options: { updatedDocumentContents?: Record<string, string>; fieldEdits?: FieldEdit[] }
) => api.post<ReviewResult>(`/workflow/sessions/${sessionId}/revise`, options);

// === Step2-2 -> Step3: 그대로 진행 (Prediction Agent) ===

export const proceedToPrediction = (sessionId: string) =>
  api.post<PredictionResult>(`/workflow/sessions/${sessionId}/proceed`);

export const getPrediction = (sessionId: string) =>
  api.get<PredictionResult>(`/workflow/sessions/${sessionId}/prediction`);

// === Step4: 최종 보고서 ===

export const generateFinalReport = (sessionId: string) =>
  api.post<FinalReport>(`/workflow/sessions/${sessionId}/report`);

export const getFinalReport = (sessionId: string) =>
  api.get<FinalReport>(`/workflow/sessions/${sessionId}/report`);

// === 통관 이력: 보고서 완료 후 실제 통관 결과 기입 ===

export const createCustomsHistory = (sessionId: string, data: CustomsHistoryInput) =>
  api.post<CustomsHistory>(`/workflow/sessions/${sessionId}/customs-history`, data);

export const getCustomsHistory = (sessionId: string) =>
  api.get<CustomsHistory | null>(`/workflow/sessions/${sessionId}/customs-history`);

// === 문서 검색 (Document Agent의 KNOWLEDGE_SEARCH Tool을 RAG 검색창으로 사용) ===

/**
 * 자연어 질의를 Document Agent에 보낸다. documentType을 비워두면 Agent가
 * KNOWLEDGE_SEARCH Tool만 선택해서 Knowledge Base(Bedrock KB + 규칙 기반 검색)를
 * 검색하고, 근거 조각들을 response.references에 담아 돌려준다.
 */
export const searchKnowledgeBase = (query: string) =>
  api.post<AgentResponse>('/agent/document', { message: query } as AgentRequest);
