import axios from 'axios';
import type {
  ExportCase, ExportCaseCreateData, ProjectDocument,
  ValidationIssue, RiskPrediction, ReviewReport, CustomsHistory
} from '../types';

const API_BASE = (import.meta as any).env?.VITE_API_URL || 'http://localhost:8000/api';

const api = axios.create({ baseURL: API_BASE });

// === Export Cases (Projects 테이블) ===
export const exportCasesAPI = {
  list: () => api.get<ExportCase[]>('/export-cases'),
  get: (id: string) => api.get<ExportCase>(`/export-cases/${id}`),
  create: (data: ExportCaseCreateData) => api.post<ExportCase>('/export-cases', data),
  update: (id: string, data: Partial<ExportCase>) => api.put<ExportCase>(`/export-cases/${id}`, data),
};

// === Document Recommendation (필요 서류 목록) ===
export const recommendDocuments = (caseId: string) =>
  api.post<ProjectDocument[]>(`/export-cases/${caseId}/recommend-documents`);

export const getRequiredDocuments = (caseId: string) =>
  api.get<ProjectDocument[]>(`/export-cases/${caseId}/required-documents`);

export const addRequiredDocument = (caseId: string, data: { document_type: string; required?: boolean; reason?: string }) =>
  api.post<ProjectDocument>(`/export-cases/${caseId}/required-documents`, data);

export const deleteRequiredDocument = (caseId: string, documentType: string) =>
  api.delete(`/export-cases/${caseId}/required-documents/${encodeURIComponent(documentType)}`);

// === Document Generation ===
export const generateDocuments = (caseId: string) =>
  api.post<ProjectDocument[]>(`/export-cases/${caseId}/generate-documents`);

export const generateSingleDocument = (caseId: string, documentType: string) =>
  api.post<ProjectDocument>(`/export-cases/${caseId}/generate-documents/${encodeURIComponent(documentType)}`);

export const getDocuments = (caseId: string) =>
  api.get<ProjectDocument[]>(`/export-cases/${caseId}/documents`);

export const updateDocument = (caseId: string, documentType: string, content: string) =>
  api.put<ProjectDocument>(`/export-cases/${caseId}/documents/${encodeURIComponent(documentType)}`, { content });

// === Upload ===
export const uploadDocument = (caseId: string, file: File, documentType?: string) => {
  const formData = new FormData();
  formData.append('file', file);
  if (documentType) formData.append('document_type', documentType);
  return api.post<ProjectDocument>(`/export-cases/${caseId}/upload-document`, formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  });
};

export const getUploadedDocuments = (caseId: string) =>
  api.get<ProjectDocument[]>(`/export-cases/${caseId}/uploaded-documents`);

// === Validation ===
export const validateCase = (caseId: string) =>
  api.post<ValidationIssue[]>(`/export-cases/${caseId}/validate`);

export const getIssues = (caseId: string) =>
  api.get<ValidationIssue[]>(`/export-cases/${caseId}/issues`);

/** issueRef: "{document_type}#{_index}" (ValidationIssue._index 참조) */
export const fixIssue = (caseId: string, issueRef: string) =>
  api.post<ValidationIssue>(`/export-cases/${caseId}/issues/${encodeURIComponent(issueRef)}/fix`);

// === Risk Prediction ===
export const predictRisk = (caseId: string) =>
  api.post<RiskPrediction>(`/export-cases/${caseId}/predict-risk`);

// === Report ===
export const generateReport = (caseId: string) =>
  api.post<ReviewReport>(`/export-cases/${caseId}/generate-report`);

export const getReport = (caseId: string) =>
  api.get<ReviewReport>(`/export-cases/${caseId}/report`);

// === Customs History (Projects 테이블에 직접 저장) ===
export const createCustomsHistory = (caseId: string, data: any) =>
  api.post(`/export-cases/${caseId}/customs-history`, data);

export const getCustomsHistory = (caseId: string) =>
  api.get<CustomsHistory | null>(`/export-cases/${caseId}/customs-history`);

// === Templates ===
export const searchTemplates = (params: { import_country?: string; hs_code?: string; item_name?: string }) =>
  api.get<ExportCase[]>('/export-cases/templates/search', { params });
