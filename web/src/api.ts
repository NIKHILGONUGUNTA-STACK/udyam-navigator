import type {
  AuditRecord,
  ChecklistResponse,
  DraftOrEscalation,
  ExplainSessionResponse,
  FactValue,
  SessionView,
} from "./types";

const BASE = "/api";

async function parseJson<T>(res: Response): Promise<T> {
  if (!res.ok) {
    let msg = `Request failed (${res.status})`;
    try {
      const body = (await res.json()) as { message?: string };
      if (body.message) msg = body.message;
    } catch {
      // keep default message
    }
    throw new Error(msg);
  }
  return (await res.json()) as T;
}

export async function getHealth(): Promise<{
  status: string;
  rules_version?: string;
}> {
  const res = await fetch(`${BASE}/health`);
  return parseJson(res);
}

export async function createSession(
  language: string,
  businessLabel?: string
): Promise<SessionView> {
  const res = await fetch(`${BASE}/sessions`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      language,
      business_label: businessLabel || undefined,
    }),
  });
  return parseJson(res);
}

export async function submitUtterance(
  sessionId: string,
  text: string,
  language: string
): Promise<SessionView> {
  const res = await fetch(`${BASE}/sessions/${sessionId}/utterances`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ text, language, source: "text" }),
  });
  return parseJson(res);
}

export async function submitVoice(
  sessionId: string,
  audioBlob: Blob,
  language: string
): Promise<SessionView> {
  const form = new FormData();
  form.append("audio", audioBlob, "utterance.webm");
  form.append("language", language);
  const res = await fetch(`${BASE}/sessions/${sessionId}/voice`, {
    method: "POST",
    body: form,
  });
  return parseJson(res);
}

export async function updateFact(
  sessionId: string,
  factKey: string,
  payload: {
    value: unknown;
    source?: FactValue["source"];
    confidence?: number;
    confirmed?: boolean;
    resolve_conflict?: boolean;
  }
): Promise<SessionView> {
  const res = await fetch(`${BASE}/sessions/${sessionId}/facts/${factKey}`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });
  return parseJson(res);
}

export async function importProfile(payload: {
  language: string;
  business_label?: string;
  facts: Record<string, FactValue>;
  flags?: Record<string, unknown>;
}): Promise<SessionView> {
  const res = await fetch(`${BASE}/profiles/import`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });
  return parseJson(res);
}

export async function getAudit(sessionId: string): Promise<AuditRecord[]> {
  const res = await fetch(`${BASE}/sessions/${sessionId}/audit`);
  return parseJson(res);
}

export async function explainRequirements(
  sessionId: string,
  requirementId?: string
): Promise<ExplainSessionResponse> {
  const res = await fetch(`${BASE}/sessions/${sessionId}/explain`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(requirementId ? { requirement_id: requirementId } : {}),
  });
  return parseJson(res);
}

export async function getChecklist(sessionId: string): Promise<ChecklistResponse> {
  const res = await fetch(`${BASE}/sessions/${sessionId}/checklist`);
  return parseJson(res);
}

export async function generateDraft(sessionId: string): Promise<DraftOrEscalation> {
  const res = await fetch(`${BASE}/sessions/${sessionId}/draft`, {
    method: "POST",
  });
  return parseJson(res);
}

export function getPackJsonUrl(sessionId: string): string {
  return `${BASE}/sessions/${sessionId}/pack.json`;
}

export function getPackPdfUrl(sessionId: string): string {
  return `${BASE}/sessions/${sessionId}/pack.pdf`;
}
