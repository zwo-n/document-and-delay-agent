// 백엔드 dto/workflow, dto/agent, event 패키지와 1:1 대응하는 타입들.

export interface WorkflowSessionCreateData {
  title: string;
  exportCountry: string;
  importCountry: string;
  itemName: string;
  hsCode?: string;
  productDescription?: string;
  quantity?: number;
  unit?: string;
  totalPrice?: number;
  currency?: string;
  originCountry?: string;
  transportMode?: string;
  departurePort?: string;
  arrivalPort?: string;
  exporterInfo?: string;
  importerInfo?: string;
  notes?: string;
}

export interface WorkflowSession {
  sessionId: string;
  title: string;
  status: string;
}

/** 첫 화면(목록)에 보여줄 세션 요약. */
export interface WorkflowSessionSummary {
  sessionId: string;
  title: string;
  exportCountry: string;
  importCountry: string;
  itemName: string;
  hsCode: string | null;
  status: string;
  createdAt: string;
  reportAvailable: boolean;
  customsHistoryAvailable: boolean;
}

/** 세션 상세. "이어서 진행" 버튼을 어디로 보낼지 판단할 플래그들을 포함한다. */
export interface WorkflowSessionDetail {
  sessionId: string;
  title: string;
  exportCountry: string;
  importCountry: string;
  itemName: string;
  hsCode: string | null;
  quantity: number | null;
  unit: string | null;
  totalPrice: number | null;
  currency: string | null;
  status: string;
  createdAt: string;
  documentCount: number;
  hasReviewedIssues: boolean;
  predictionAvailable: boolean;
  reportAvailable: boolean;
  customsHistoryAvailable: boolean;
}

/** Step4 이후 실제 통관 결과 기입 (customs-history). */
export interface CustomsHistory {
  submittedAt: string | null;
  clearedAt: string | null;
  actualDurationDays: number | null;
  hasCorrectionRequest: boolean;
  correctionReason: string | null;
  rejected: boolean;
  memo: string | null;
}

export interface CustomsHistoryInput {
  submittedAt?: string | null;
  clearedAt?: string | null;
  actualDurationDays?: number | null;
  hasCorrectionRequest?: boolean;
  correctionReason?: string | null;
  rejected?: boolean;
  memo?: string | null;
}

/** 이슈 목록의 "수정" 버튼에서 발생하는 필드 단위 수정 요청. */
export interface FieldEdit {
  documentType: string;
  field: string;
  value: string;
}

export interface WorkflowDocument {
  documentType: string;
  status: string | null;
  required: boolean | null;
  source: 'AI' | 'MANUAL' | null;
  s3Key: string | null;
  generatedS3Key: string | null;
  content: string | null;
  ocrText: string | null;
  reason: string | null;
  version: number | null;
  fileName: string | null;
  fileType: string | null;
}

export interface ValidationIssue {
  severity: 'high' | 'medium' | 'low' | string;
  issueType: string;
  documentType: string;
  field: string;
  message: string;
  regulationReference: string;
  suggestion: string;
  autoFixable: boolean;
}

export interface GeneratedDocument {
  documentType: string;
  json: Record<string, unknown>;
  markdown: string;
  projectId: string | null;
  s3Key: string | null;
  version: number | null;
}

export interface CrossValidationRow {
  field: string;
  valuesByDocument: Record<string, string>;
  matched: boolean;
  note: string;
}

export interface CrossValidation {
  comparedDocuments: string[];
  rows: CrossValidationRow[];
  hasMismatch: boolean;
}

/** 문서 하나의 현재 내용 뷰 (수정이 반영됐는지 바로 확인 + 다운로드용). */
export interface WorkflowDocumentView {
  documentType: string;
  displayContent: string;
  source: 'AI' | 'MANUAL' | null;
  version: number | null;
  hasOriginalFile: boolean;
}

export interface ReviewResult {
  sessionId: string;
  newlyGeneratedDocuments: GeneratedDocument[];
  reviewedDocumentTypes: string[];
  stillMissingDocumentTypes: string[];
  documents: WorkflowDocumentView[];
  errors: ValidationIssue[];
  warnings: ValidationIssue[];
  crossValidation: CrossValidation | null;
  suggestions: string[];
  summary: string;
}

export interface PredictionResult {
  sessionId: string;
  riskScore: number | null;
  riskLevel: string | null;
  reasons: string[];
  expectedIssues: string[];
  expectedDuration: string | null;
  totalIssues: number | null;
  highSeverityCount: number | null;
  mediumSeverityCount: number | null;
}

export interface FinalReport {
  sessionId: string;
  finalDecision: string | null;
  reportContent: string | null;
  finalDocuments: GeneratedDocument[];
  prediction: PredictionResult | null;
  revisionHistory: string[];
}

// === Agent 실시간 이벤트 (SSE) ===

export type AgentEventType =
  | 'TASK_STARTED'
  | 'TASK_COMPLETED'
  | 'TOOL_STARTED'
  | 'TOOL_COMPLETED'
  | 'INFO'
  | 'WARNING'
  | 'ERROR';

export interface AgentEvent {
  sessionId: string;
  eventId: string;
  timestamp: string;
  type: AgentEventType;
  tool: string | null;
  taskLabel: string | null;
  message: string;
  data: Record<string, unknown> | null;
}
