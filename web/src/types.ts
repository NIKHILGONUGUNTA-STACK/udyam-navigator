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
  source: "voice" | "doc" | "manual";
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
  };
}

export interface EvaluationResult {
  rules_version: string;
  status: "EVALUATED" | "NEED_FACTS";
  pathway: string | null;
  pathway_status: string | null;
  category: string | null;
  category_basis: {
    by_investment: string | null;
    by_turnover: string | null;
  } | null;
  requirements: RequirementResult[];
  missing: Array<{ type: string; key: string; question_id: string }>;
  escalations: Array<{ code: string; reason: string; severity?: string }>;
  rule_trace: string[];
  disclaimer: string;
}
