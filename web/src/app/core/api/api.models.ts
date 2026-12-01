/** TypeScript mirrors of the api-service DTOs (docs/api.md). Amounts arrive as JSON numbers. */

export type DocumentStatus = 'RECEIVED' | 'VALIDATED' | 'EXTRACTED' | 'INDEXED' | 'FAILED';

export interface UploadResponse {
  documentId: string;
  status: DocumentStatus;
  duplicate: boolean;
}

export interface DocumentResponse {
  documentId: string;
  fileName: string;
  contentType: string;
  sizeBytes: number;
  sha256: string;
  status: DocumentStatus;
  createdAt: string;
  updatedAt: string;
}

export interface InvoiceSummary {
  documentId: string;
  invoiceNumber: string;
  issueDate: string;
  supplierName: string;
  supplierVat: string;
  customerName: string;
  currency: string;
  totalNet: number;
  totalVat: number;
  totalGross: number;
  source: string;
  confidence: number;
}

export interface Finding {
  documentId: string;
  ruleId: string;
  severity: string;
  field: string;
  explanation: string;
}

export interface SpendBucket {
  key: string;
  currency: string;
  invoices: number;
  totalNet: number;
  totalVat: number;
  totalGross: number;
}

export type AgentType =
  'DOCUMENT_QA' | 'INVOICE_VALIDATOR' | 'COMPLIANCE_CHECKER' | 'SPEND_ANALYST';

export interface Citation {
  index: number;
  documentId: string;
  chunkIndex: number;
  fileName: string;
  snippet: string;
  score: number;
  cited: boolean;
}

/** Events of {@code POST /api/v1/chat}, one per SSE {@code event:} name. */
export type ChatStreamEvent =
  | { type: 'meta'; conversationId: string; agent: AgentType }
  | { type: 'token'; t: string }
  | { type: 'tool'; name: string; arguments: string }
  | {
      type: 'final';
      conversationId: string;
      agent: AgentType;
      answer: string;
      citations: Citation[];
      tools: string[];
    }
  | { type: 'error'; message: string };

export interface ChatMessage {
  type: 'USER' | 'ASSISTANT' | 'SYSTEM' | 'TOOL';
  content: string;
}

export interface AuditEvent {
  id: string;
  occurredAt: string;
  operation: string;
  agent: string | null;
  provider: string;
  model: string;
  promptTokens: number | null;
  completionTokens: number | null;
  latencyMs: number;
  outcome: 'OK' | 'BLOCKED' | 'ERROR';
  piiRedactions: number;
  cacheHit: boolean;
}

export interface EvalScores {
  routingAccuracy: number;
  factRecall: number | null;
  citationRate: number | null;
  relevancyRate: number | null;
  groundednessRate: number | null;
  p50LatencyMs: number;
  p95LatencyMs: number;
}

export interface EvalCaseResult {
  caseId: string;
  routedAgent: AgentType;
  routedCorrectly: boolean;
  factRecall: number | null;
  cited: boolean | null;
  relevant: boolean | null;
  grounded: boolean | null;
  latencyMs: number;
  answer: string | null;
  error: string | null;
}

export interface EvalRun {
  id: string;
  startedAt: string;
  finishedAt: string;
  provider: string;
  model: string | null;
  judged: boolean;
  scores: EvalScores;
  results: EvalCaseResult[];
}
