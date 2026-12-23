export type LanguageCode = "en" | "hi" | "te";

export type RequirementStatus =
  | "APPLICABLE"
  | "CONDITIONAL"
  | "INAPPLICABLE"
  | "UNRESOLVED";

export const MANDATORY_DISCLAIMER =
  "Udyam Navigator is a guidance tool. It does not file applications, does not approve or certify anything, and its output is not legal advice. Please confirm details on the official Udyam portal or with the relevant authority. This draft is a MOCK and has not been submitted.";

export interface FactValue {
  value: unknown;
  source: "voice" | "doc" | "manual" | "text";
  confidence: number;
  confirmed: boolean;
}

export interface RequirementResult {
  id: string;
  label: string;
  status: RequirementStatus;
  reason: string;
  source: {
    id?: string;
    title: string;
    url: string;
    effective_date?: string;
    unverified?: boolean;
  };
}

export interface EscalationResult {
  code: string;
  severity?: string;
  reason: string;
  suggested_authority?: string;
  suggested_question?: string;
}

export interface EvaluationResult {
  rules_version: string;
  status: "EVALUATED" | "NEED_FACTS" | "UNRESOLVED";
  pathway: string | null;
  pathway_status: string | null;
  category: string | null;
  category_basis: {
    by_investment: string | null;
    by_turnover: string | null;
  } | null;
  requirements: RequirementResult[];
  missing: Array<{ type: string; key: string; question_id: string }>;
  escalations: EscalationResult[];
  unverified_sources: string[];
  has_unverified_sources: boolean;
  rule_trace: string[];
  rule_ids: string[];
  disclaimer: string;
}

export interface NextQuestion {
  question_id: string;
  fact_key: string;
  mode: "ask" | "confirm";
  language: string;
  prompt: string;
  candidate_value: unknown;
}

export interface StatusChange {
  field: string;
  before: string | null;
  after: string | null;
}

export interface GuardNotice {
  allowed: boolean;
  category: string;
  reply: string;
  escalate: boolean;
}

export interface MessageItem {
  id: string;
  role: "user" | "assistant" | "system";
  text: string;
  language: string;
  source: string;
  created_at: string;
}

export interface SessionView {
  session_id: string;
  language: string;
  business_label: string | null;
  workflow_state: string;
  rules_version: string;
  facts: Record<string, FactValue>;
  flags: Record<string, unknown>;
  next_question: NextQuestion | null;
  evaluation: EvaluationResult;
  messages: MessageItem[];
  last_diff: StatusChange[];
  guard_notice: GuardNotice | null;
  ai_unavailable: boolean;
  disclaimer: string;
  created_at: string;
  updated_at: string;
}

export interface AuditRecord {
  id: string;
  session_id: string;
  event_time: string;
  event_type: string;
  facts_snapshot: Record<string, unknown>;
  rules_version: string;
  rule_ids: string[];
  sources: string[];
  status_changes: StatusChange[];
  escalations: EscalationResult[];
}

export interface CitationItem {
  passage_id: string;
  title: string;
  url: string;
  page: number | null;
}

export interface ExplanationItem {
  requirement_id: string;
  status: string;
  explanation: string;
  citations: CitationItem[];
  unverified_citations: string[];
  citation_coverage: number;
  grounded: boolean;
  refused: boolean;
  escalate: boolean;
  ai_unavailable: boolean;
  retrieved_passage_count: number;
  disclaimer: string;
}

export interface ExplainSessionResponse {
  session_id: string;
  workflow_state: string;
  explanations: ExplanationItem[];
  disclaimer: string;
}

export interface ChecklistItem {
  requirement_id: string;
  label: string;
  checklist_category: string;
  document_type: string;
  requirement_status: string;
  state: "present" | "missing" | "conditional" | "inapplicable";
  reason: string;
  source: { id?: string; title: string; url: string };
}

export interface ChecklistResponse {
  session_id: string;
  rules_version: string;
  pathway: string | null;
  category: string | null;
  present_count: number;
  missing_count: number;
  conditional_count: number;
  inapplicable_count: number;
  items: ChecklistItem[];
  disclaimer: string;
}

export interface DraftOrEscalation {
  session_id: string;
  workflow_state: string;
  kind: "MOCK_DRAFT" | "ESCALATION_NOTE";
  watermark: string;
  rules_version: string;
  pathway: string | null;
  category: string | null;
  summary: string;
  mock_application_fields: Record<string, unknown>;
  missing_checklist_items: string[];
  escalations: EscalationResult[];
  open_questions: string[];
  suggested_authority: string;
  generated_at: string;
  disclaimer: string;
}
