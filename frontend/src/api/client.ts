import axios from 'axios';
import type {
  ExportCase, ExportCaseCreateData, RequiredDocument, GeneratedDocument,
  UploadedDocument, ValidationIssue, RiskPrediction, ReviewReport, CustomsHistory
} from '../types';

const API_BASE = (import.meta as any).env?.VITE_API_URL || 'http://localhost:8000/api';

const api = axios.create({ baseURL: API_BASE });

// === Export Cases ===
export const exportCasesAPI = {
  list: () => api.get<ExportCase[]>('/export-cases'),
  get: (id: number) => api.get<ExportCase>(`/export-cases/${id}`),
  create: (data: ExportCaseCreateData) => api.post<ExportCase>('/export-cases', data),
  update: (id: number, data: Partial<ExportCase>) => api.put<ExportCase>(`/export-cases/${id}`, data),
};

// === Document Recommendation (필요 서류 목록) ===
export const recommendDocuments = (caseId: number) =>
  api.post<RequiredDocument[]>(`/export-cases/${caseId}/recommend-documents`);

export const getRequiredDocuments = (caseId: number) =>
  api.get<RequiredDocument[]>(`/export-cases/${caseId}/required-documents`);

export const addRequiredDocument = (caseId: number, data: { document_type: string; required?: boolean; reason?: string }) =>
  api.post<RequiredDocument>(`/export-cases/${caseId}/required-documents`, data);

export const deleteRequiredDocument = (caseId: number, docId: number) =>
  api.delete(`/export-cases/${caseId}/required-documents/${docId}`);

// === Document Generation ===
export const generateDocuments = (caseId: number) =>
  api.post<GeneratedDocument[]>(`/export-cases/${caseId}/generate-documents`);

export const generateSingleDocument = (caseId: number, documentType: string) =>
  api.post<GeneratedDocument>(`/export-cases/${caseId}/generate-documents/${encodeURIComponent(documentType)}`);

export const getDocuments = (caseId: number) =>
  api.get<GeneratedDocument[]>(`/export-cases/${caseId}/documents`);

export const updateDocument = (caseId: number, docId: number, content: string) =>
  api.put(`/export-cases/${caseId}/documents/${docId}`, { content });

// === Upload ===
export const uploadDocument = (caseId: number, file: File, documentType?: string) => {
  const formData = new FormData();
  formData.append('file', file);
  if (documentType) formData.append('document_type', documentType);
  return api.post<UploadedDocument>(`/export-cases/${caseId}/upload-document`, formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  });
};

export const getUploadedDocuments = (caseId: number) =>
  api.get<UploadedDocument[]>(`/export-cases/${caseId}/uploaded-documents`);

// === Validation ===
export const validateCase = (caseId: number) =>
  api.post<ValidationIssue[]>(`/export-cases/${caseId}/validate`);

export const getIssues = (caseId: number) =>
  api.get<ValidationIssue[]>(`/export-cases/${caseId}/issues`);

export const fixIssue = (caseId: number, issueId: number) =>
  api.post<ValidationIssue>(`/export-cases/${caseId}/issues/${issueId}/fix`);

// === Risk Prediction ===
export const predictRisk = (caseId: number) =>
  api.post<RiskPrediction>(`/export-cases/${caseId}/predict-risk`);

// === Report ===
export const generateReport = (caseId: number) =>
  api.post<ReviewReport>(`/export-cases/${caseId}/generate-report`);

export const getReport = (caseId: number) =>
  api.get<ReviewReport>(`/export-cases/${caseId}/report`);

// === Customs History ===
export const createCustomsHistory = (caseId: number, data: any) =>
  api.post(`/export-cases/${caseId}/customs-history`, data);

export const getCustomsHistory = (caseId: number) =>
  api.get<CustomsHistory | null>(`/export-cases/${caseId}/customs-history`);

// === Templates ===
export const searchTemplates = (params: { import_country?: string; hs_code?: string; item_name?: string }) =>
  api.get<ExportCase[]>('/export-cases/templates/search', { params });
