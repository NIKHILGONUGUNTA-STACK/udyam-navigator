import type { FormEvent } from "react";
import { useEffect, useRef, useState } from "react";
import {
  createSession,
  explainRequirements,
  generateDraft,
  getAudit,
  getChecklist,
  getHealth,
  getPackJsonUrl,
  getPackPdfUrl,
  importProfile,
  submitUtterance,
  submitVoice,
  updateFact,
} from "./api";
import { DisclaimerBanner } from "./components/DisclaimerBanner";
import { StatusTag } from "./components/StatusTag";
import type {
  AuditRecord,
  ChecklistResponse,
  DraftOrEscalation,
  ExplanationItem,
  FactValue,
  LanguageCode,
  SessionView,
} from "./types";
import {
  speakCaption,
  startAudioRecording,
  stopSpeaking,
  type RecordingHandle,
  type VoiceState,
} from "./voice";

const LANGUAGES: Array<{ code: LanguageCode; label: string }> = [
  { code: "en", label: "English" },
  { code: "hi", label: "हिन्दी" },
  { code: "te", label: "తెలుగు" },
];

const FACT_LABELS: Record<string, string> = {
  existing_registration_status: "Existing registration",
  entity_type: "Entity type",
  has_pan: "Has PAN",
  has_gstin: "Has GSTIN",
  activity_type: "Activity type",
  investment_inr: "Investment (INR)",
  turnover_inr: "Turnover (INR)",
  signatory_mobile_linked_to_aadhaar: "Signatory mobile linked to Aadhaar",
  is_informal: "Informal micro-enterprise",
};

const FACT_ORDER = Object.keys(FACT_LABELS);

const ENUM_OPTIONS: Record<string, string[]> = {
  existing_registration_status: ["none", "udyam", "uam", "em2", "unknown"],
  entity_type: [
    "proprietorship",
    "partnership",
    "huf",
    "company",
    "llp",
    "cooperative",
    "trust",
    "other",
    "unknown",
  ],
  has_pan: ["true", "false", "unknown"],
  has_gstin: ["true", "false", "unknown"],
  activity_type: ["manufacturing", "services", "trading", "unknown"],
  signatory_mobile_linked_to_aadhaar: ["yes", "no", "unknown"],
  is_informal: ["true", "false"],
};

function formatFactValue(key: string, value: unknown): string {
  if (value === null || value === undefined) return "—";
  if (key === "investment_inr" || key === "turnover_inr") {
    const num = Number(value);
    if (!Number.isNaN(num)) {
      const cr = num / 10_000_000;
      return `₹${Number(cr.toFixed(2))} cr (₹${num.toLocaleString("en-IN")})`;
    }
  }
  return String(value);
}

function parseFactInput(key: string, raw: string): unknown {
  if (key === "is_informal") return raw === "true";
  if (key === "investment_inr" || key === "turnover_inr") {
    const num = Number(raw);
    return Number.isFinite(num) ? Math.round(num) : raw;
  }
  return raw;
}

export function App() {
  const [language, setLanguage] = useState<LanguageCode>("en");
  const [apiStatus, setApiStatus] = useState<string>("checking...");
  const [rulesVersion, setRulesVersion] = useState<string>("—");
  const [session, setSession] = useState<SessionView | null>(null);
  const [audit, setAudit] = useState<AuditRecord[]>([]);
  const [rightTab, setRightTab] = useState<"result" | "checklist" | "pack" | "audit">("result");
  const [checklist, setChecklist] = useState<ChecklistResponse | null>(null);
  const [draft, setDraft] = useState<DraftOrEscalation | null>(null);
  const [inputText, setInputText] = useState<string>("");
  const [businessLabel, setBusinessLabel] = useState<string>("");
  const [editingKey, setEditingKey] = useState<string | null>(null);
  const [editValue, setEditValue] = useState<string>("");
  const [importJson, setImportJson] = useState<string>("");
  const [showImport, setShowImport] = useState<boolean>(false);
  const [busy, setBusy] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [explanations, setExplanations] = useState<Record<string, ExplanationItem>>({});
  const [voiceState, setVoiceState] = useState<VoiceState>("idle");
  const [audioLevel, setAudioLevel] = useState<number>(0);
  const [ttsMuted, setTtsMuted] = useState<boolean>(false);
  const [lastCaption, setLastCaption] = useState<string>("");
  const recordingRef = useRef<RecordingHandle | null>(null);

  useEffect(() => {
    return () => {
      recordingRef.current?.cancel();
      stopSpeaking();
    };
  }, []);

  useEffect(() => {
    getHealth()
      .then((data) => {
        setApiStatus(data.status === "ok" ? "connected" : "unavailable");
        if (data.rules_version) setRulesVersion(data.rules_version);
      })
      .catch(() => setApiStatus("offline"));
  }, []);

  async function refreshAudit(sessionId: string) {
    try {
      const records = await getAudit(sessionId);
      setAudit(records);
    } catch {
      // keep existing audit view
    }
  }

  function announceAssistant(view: SessionView, slow = false) {
    const lastAssistant = [...view.messages].reverse().find((m) => m.role === "assistant");
    if (!lastAssistant) return;
    setLastCaption(lastAssistant.text);
    if (!ttsMuted) {
      speakCaption(
        lastAssistant.text,
        language,
        slow,
        () => setVoiceState("speaking"),
        () => setVoiceState("idle")
      );
    }
  }

  async function handleToggleRecord() {
    if (!session) return;
    setError(null);
    if (voiceState === "listening" && recordingRef.current) {
      setVoiceState("processing");
      setBusy(true);
      try {
        const blob = await recordingRef.current.stop();
        recordingRef.current = null;
        const updated = await submitVoice(session.session_id, blob, language);
        setSession(updated);
        if (updated.last_diff.length > 0) setExplanations({});
        await refreshAudit(updated.session_id);
        setVoiceState("idle");
        announceAssistant(updated);
      } catch (err) {
        setVoiceState("idle");
        setError(err instanceof Error ? err.message : "Could not process audio");
      } finally {
        setBusy(false);
      }
      return;
    }

    try {
      stopSpeaking();
      const handle = await startAudioRecording(setAudioLevel);
      recordingRef.current = handle;
      setVoiceState("listening");
    } catch (err) {
      setVoiceState("idle");
      setError(err instanceof Error ? err.message : "Could not access microphone");
    }
  }

  async function refreshChecklist(sessionId: string) {
    try {
      setChecklist(await getChecklist(sessionId));
    } catch {
      // keep existing checklist view
    }
  }

  async function handleGenerateDraft() {
    if (!session) return;
    setBusy(true);
    setError(null);
    try {
      const resp = await generateDraft(session.session_id);
      setDraft(resp);
      setSession((prev) => (prev ? { ...prev, workflow_state: resp.workflow_state } : prev));
      await refreshAudit(session.session_id);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not generate draft");
    } finally {
      setBusy(false);
    }
  }

  async function handleStartSession() {
    setBusy(true);
    setError(null);
    try {
      const created = await createSession(language, businessLabel.trim() || undefined);
      setSession(created);
      setExplanations({});
      setChecklist(null);
      setDraft(null);
      setRulesVersion(created.rules_version);
      setRightTab("result");
      await refreshAudit(created.session_id);
      announceAssistant(created);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Could not start session");
    } finally {
      setBusy(false);
    }
  }

  async function handleSendText(e: FormEvent) {
    e.preventDefault();
    if (!session || !inputText.trim()) return;
    setBusy(true);
    setError(null);
    try {
      const updated = await submitUtterance(session.session_id, inputText.trim(), language);
      setSession(updated);
      if (updated.last_diff.length > 0) {
        setExplanations({});
      }
      setInputText("");
      await refreshAudit(updated.session_id);
      announceAssistant(updated);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not submit message");
    } finally {
      setBusy(false);
    }
  }

  async function handleConfirmFact(key: string, value: unknown, resolveConflict = false) {
    if (!session) return;
    setBusy(true);
    setError(null);
    try {
      const updated = await updateFact(session.session_id, key, {
        value,
        source: "manual",
        confidence: 1.0,
        confirmed: true,
        resolve_conflict: resolveConflict,
      });
      setSession(updated);
      setExplanations({});
      setDraft(null);
      setEditingKey(null);
      await refreshAudit(updated.session_id);
      await refreshChecklist(updated.session_id);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not update fact");
    } finally {
      setBusy(false);
    }
  }

  async function handleExplain(requirementId?: string) {
    if (!session) return;
    setBusy(true);
    setError(null);
    try {
      const resp = await explainRequirements(session.session_id, requirementId);
      setExplanations((prev) => {
        const next = { ...prev };
        for (const item of resp.explanations) {
          next[item.requirement_id] = item;
        }
        return next;
      });
      setSession((prev) =>
        prev ? { ...prev, workflow_state: resp.workflow_state } : prev
      );
      await refreshAudit(session.session_id);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not retrieve explanation");
    } finally {
      setBusy(false);
    }
  }

  async function handleImportProfile(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const parsed = JSON.parse(importJson) as {
        language?: string;
        business_label?: string;
        facts: Record<string, FactValue>;
        flags?: Record<string, unknown>;
      };
      const created = await importProfile({
        language: parsed.language || language,
        business_label: parsed.business_label,
        facts: parsed.facts,
        flags: parsed.flags,
      });
      setSession(created);
      setExplanations({});
      setShowImport(false);
      await refreshAudit(created.session_id);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Invalid profile JSON");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="min-h-screen bg-bg text-ink">
      <header className="border-b border-line bg-bg">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-4 px-4 py-3">
          <div>
            <h1 className="text-[24px] font-semibold leading-tight text-ink">
              Udyam Navigator
            </h1>
            <p className="text-xs text-muted">
              Guidance tool — does not file or approve registrations.
            </p>
          </div>
          <div className="flex items-center gap-4 text-xs text-muted">
            <div>
              <div>API: {apiStatus}</div>
              <div>Rules: {rulesVersion}</div>
            </div>
            {session && (
              <button
                type="button"
                onClick={() => {
                  setSession(null);
                  setAudit([]);
                  setError(null);
                }}
                className="min-h-[44px] rounded border border-ink bg-bg px-3 text-sm font-medium text-ink"
              >
                New session
              </button>
            )}
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-6xl px-4 py-6">
        {error && (
          <div
            role="alert"
            className="mb-4 rounded border border-unresolved bg-surface p-3 text-sm text-unresolved"
          >
            {error}
          </div>
        )}

        {!session ? (
          <section className="mx-auto max-w-xl space-y-4 rounded border border-line p-5">
            <h2 className="text-[18px] font-semibold text-ink">Start a Guidance Session</h2>
            <p className="text-base text-muted">
              Choose your language and enter synthetic business details to determine the Udyam
              pathway, requirement statuses, and audit trace.
            </p>

            <div className="flex flex-wrap gap-2" role="group" aria-label="Language selector">
              {LANGUAGES.map((lang) => {
                const selected = lang.code === language;
                return (
                  <button
                    key={lang.code}
                    type="button"
                    onClick={() => setLanguage(lang.code)}
                    aria-pressed={selected}
                    className={`min-h-[44px] rounded border px-4 py-2 text-base font-medium ${
                      selected
                        ? "border-primary bg-primary text-white"
                        : "border-ink bg-bg text-ink"
                    }`}
                  >
                    {lang.label}
                  </button>
                );
              })}
            </div>

            <div>
              <label htmlFor="biz-label" className="mb-1 block text-sm font-medium text-ink">
                Synthetic business name (optional)
              </label>
              <input
                id="biz-label"
                type="text"
                value={businessLabel}
                onChange={(e) => setBusinessLabel(e.target.value)}
                placeholder="e.g., Synthetic Garment Shop"
                className="min-h-[44px] w-full rounded border border-line px-3 py-2 text-base text-ink"
              />
            </div>

            <div className="flex flex-col gap-3 sm:flex-row sm:items-center">
              <button
                type="button"
                disabled={busy}
                onClick={handleStartSession}
                className="min-h-[48px] rounded border border-primary bg-primary px-6 py-3 text-base font-semibold text-white disabled:opacity-60"
              >
                {busy ? "Starting..." : "Start session (Voice & Text)"}
              </button>
            </div>

            <div className="border-t border-line pt-3">
              <button
                type="button"
                onClick={() => setShowImport((v) => !v)}
                className="min-h-[44px] text-sm text-ink underline underline-offset-4"
              >
                {showImport ? "Hide profile import" : "Import synthetic JSON profile"}
              </button>
              {showImport && (
                <form onSubmit={handleImportProfile} className="mt-2 space-y-2">
                  <textarea
                    rows={6}
                    value={importJson}
                    onChange={(e) => setImportJson(e.target.value)}
                    placeholder='{"business_label":"Synthetic Mill","facts":{"existing_registration_status":{"value":"none","source":"manual","confidence":1,"confirmed":true}}}'
                    className="w-full rounded border border-line p-2 font-mono text-xs text-ink"
                  />
                  <button
                    type="submit"
                    disabled={busy}
                    className="min-h-[44px] rounded border border-ink bg-bg px-4 text-sm font-medium text-ink"
                  >
                    Import &amp; Evaluate
                  </button>
                </form>
              )}
            </div>
          </section>
        ) : (
          <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
            {/* Left column: Conversation & Clarification Loop */}
            <section className="space-y-4 rounded border border-line p-4">
              <div className="flex flex-wrap items-center justify-between gap-2 border-b border-line pb-2">
                <div>
                  <h2 className="text-[18px] font-semibold text-ink">Conversation</h2>
                  <p className="text-xs text-muted">
                    State: <strong className="text-ink">{session.workflow_state}</strong> · Session{" "}
                    {session.session_id.slice(0, 8)}
                  </p>
                </div>
                <div className="flex gap-1" role="group" aria-label="Switch language">
                  {LANGUAGES.map((l) => (
                    <button
                      key={l.code}
                      type="button"
                      onClick={() => setLanguage(l.code)}
                      aria-pressed={language === l.code}
                      className={`min-h-[36px] rounded border px-2 text-xs font-medium ${
                        language === l.code
                          ? "border-primary bg-primary text-white"
                          : "border-line bg-bg text-ink"
                      }`}
                    >
                      {l.label}
                    </button>
                  ))}
                </div>
              </div>

              {session.guard_notice && !session.guard_notice.allowed && (
                <div
                  role="alert"
                  className="rounded border border-unresolved bg-surface p-3 text-sm text-unresolved"
                >
                  <strong>Guard ({session.guard_notice.category}):</strong>{" "}
                  {session.guard_notice.reply}
                </div>
              )}

              {session.ai_unavailable && (
                <div className="rounded border border-conditional bg-surface p-3 text-sm text-conditional">
                  AI extraction service is unreachable — enter or confirm facts directly in the
                  Facts panel.
                </div>
              )}

              <div className="max-h-[360px] space-y-2 overflow-y-auto pr-1">
                {session.messages.map((m) => (
                  <div
                    key={m.id}
                    className={`rounded border p-3 text-sm ${
                      m.role === "user"
                        ? "ml-6 border-ink bg-surface text-ink"
                        : "mr-6 border-line bg-bg text-ink"
                    }`}
                  >
                    <div className="mb-1 text-[11px] uppercase tracking-wide text-muted">
                      {m.role} · {m.language}
                    </div>
                    <div>{m.text}</div>
                  </div>
                ))}
              </div>

              {session.next_question && session.next_question.mode === "confirm" && (
                <div className="space-y-2 rounded border border-ink bg-surface p-3">
                  <p className="text-sm font-medium text-ink">{session.next_question.prompt}</p>
                  <div className="flex flex-wrap gap-2">
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() =>
                        handleConfirmFact(
                          session.next_question!.fact_key,
                          session.next_question!.candidate_value
                        )
                      }
                      className="min-h-[44px] rounded border border-primary bg-primary px-4 text-sm font-semibold text-white"
                    >
                      Yes, correct
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setEditingKey(session.next_question!.fact_key);
                        setEditValue(String(session.next_question!.candidate_value ?? ""));
                      }}
                      className="min-h-[44px] rounded border border-ink bg-bg px-4 text-sm font-medium text-ink"
                    >
                      No, edit
                    </button>
                  </div>
                </div>
              )}

              <div className="space-y-2 rounded border border-line bg-surface p-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex flex-wrap items-center gap-2">
                    <button
                      type="button"
                      disabled={busy && voiceState !== "listening"}
                      onClick={handleToggleRecord}
                      aria-pressed={voiceState === "listening"}
                      className={`min-h-[44px] rounded border px-4 text-sm font-semibold ${
                        voiceState === "listening"
                          ? "border-unresolved bg-unresolved text-white"
                          : "border-primary bg-primary text-white"
                      } disabled:opacity-60`}
                    >
                      {voiceState === "listening" ? "Stop & Send" : "Speak"}
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        if (!ttsMuted) stopSpeaking();
                        setTtsMuted((m) => !m);
                      }}
                      aria-pressed={ttsMuted}
                      className="min-h-[44px] rounded border border-ink bg-bg px-3 text-xs font-medium text-ink"
                    >
                      {ttsMuted ? "Unmute" : "Mute"}
                    </button>
                    <button
                      type="button"
                      disabled={!lastCaption}
                      onClick={() => announceAssistant(session, false)}
                      className="min-h-[44px] rounded border border-line bg-bg px-3 text-xs text-ink disabled:opacity-50"
                    >
                      Repeat
                    </button>
                    <button
                      type="button"
                      disabled={!lastCaption}
                      onClick={() => announceAssistant(session, true)}
                      className="min-h-[44px] rounded border border-line bg-bg px-3 text-xs text-ink disabled:opacity-50"
                    >
                      Slower
                    </button>
                  </div>
                  <span
                    aria-live="polite"
                    className="text-xs font-medium uppercase tracking-wide text-muted"
                  >
                    State: {voiceState}
                  </span>
                </div>
                {/* Waveform-free audio level meter (Section 5.2) */}
                <div
                  role="meter"
                  aria-label="Microphone level"
                  aria-valuemin={0}
                  aria-valuemax={100}
                  aria-valuenow={Math.round(audioLevel * 100)}
                  className="h-2 w-full overflow-hidden rounded border border-line bg-bg"
                >
                  <div
                    className="h-full bg-ink"
                    style={{ width: `${Math.round(audioLevel * 100)}%` }}
                  />
                </div>
              </div>

              <form onSubmit={handleSendText} className="space-y-2">
                <label htmlFor="utterance-input" className="sr-only">
                  Reply in text
                </label>
                <div className="flex gap-2">
                  <input
                    id="utterance-input"
                    type="text"
                    value={inputText}
                    onChange={(e) => setInputText(e.target.value)}
                    placeholder="Type answer (e.g., turnover 8 crore, investment 1 crore)..."
                    className="min-h-[44px] flex-1 rounded border border-line px-3 py-2 text-base text-ink"
                  />
                  <button
                    type="submit"
                    disabled={busy || !inputText.trim()}
                    className="min-h-[44px] rounded border border-primary bg-primary px-5 text-sm font-semibold text-white disabled:opacity-60"
                  >
                    Send
                  </button>
                </div>
                <p className="text-xs text-muted">
                  Synthetic data only. Do not enter real Aadhaar, PAN, bank, or phone numbers.
                </p>
              </form>
            </section>

            {/* Right column: Facts, Evaluation Result, and Read-Only Audit */}
            <section className="space-y-4 rounded border border-line p-4">
              <div className="flex flex-wrap gap-2 border-b border-line pb-2">
                <button
                  type="button"
                  onClick={() => setRightTab("result")}
                  className={`min-h-[40px] rounded border px-3 text-xs font-medium ${
                    rightTab === "result"
                      ? "border-primary bg-primary text-white"
                      : "border-line bg-bg text-ink"
                  }`}
                >
                  Facts &amp; Result
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setRightTab("checklist");
                    void refreshChecklist(session.session_id);
                  }}
                  className={`min-h-[40px] rounded border px-3 text-xs font-medium ${
                    rightTab === "checklist"
                      ? "border-primary bg-primary text-white"
                      : "border-line bg-bg text-ink"
                  }`}
                >
                  Checklist
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setRightTab("pack");
                    void refreshChecklist(session.session_id);
                  }}
                  className={`min-h-[40px] rounded border px-3 text-xs font-medium ${
                    rightTab === "pack"
                      ? "border-primary bg-primary text-white"
                      : "border-line bg-bg text-ink"
                  }`}
                >
                  Draft &amp; Pack
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setRightTab("audit");
                    void refreshAudit(session.session_id);
                  }}
                  className={`min-h-[40px] rounded border px-3 text-xs font-medium ${
                    rightTab === "audit"
                      ? "border-primary bg-primary text-white"
                      : "border-line bg-bg text-ink"
                  }`}
                >
                  Audit ({audit.length})
                </button>
              </div>

              {rightTab === "result" ? (
                <div className="space-y-4">
                  {session.last_diff.length > 0 && (
                    <div className="rounded border border-conditional bg-surface p-3 text-sm text-ink">
                      <strong>Updated after fact change:</strong>
                      <ul className="mt-1 list-disc pl-5 text-xs">
                        {session.last_diff.map((d) => (
                          <li key={d.field}>
                            {d.field}: {d.before ?? "—"} → <strong>{d.after ?? "—"}</strong>
                          </li>
                        ))}
                      </ul>
                    </div>
                  )}

                  {session.evaluation.escalations.length > 0 && (
                    <div
                      role="alert"
                      className="space-y-1 rounded border border-unresolved bg-surface p-3 text-sm text-unresolved"
                    >
                      <strong>Escalations triggered:</strong>
                      <ul className="list-disc pl-5 text-xs text-ink">
                        {session.evaluation.escalations.map((esc) => (
                          <li key={esc.code}>
                            <strong>{esc.code}</strong> ({esc.severity}): {esc.reason}
                          </li>
                        ))}
                      </ul>
                    </div>
                  )}

                  {/* Evaluation summary */}
                  <div className="rounded border border-line bg-surface p-3">
                    <div className="grid grid-cols-2 gap-2 text-sm">
                      <div>
                        <span className="text-xs text-muted">Status</span>
                        <div className="font-semibold text-ink">{session.evaluation.status}</div>
                      </div>
                      <div>
                        <span className="text-xs text-muted">Pathway</span>
                        <div className="font-semibold text-ink">
                          {session.evaluation.pathway
                            ? `${session.evaluation.pathway} (${session.evaluation.pathway_status})`
                            : "—"}
                        </div>
                      </div>
                      <div>
                        <span className="text-xs text-muted">Category</span>
                        <div className="font-semibold text-ink">
                          {session.evaluation.category ?? "—"}
                        </div>
                      </div>
                      <div>
                        <span className="text-xs text-muted">Composite basis</span>
                        <div className="text-xs text-ink">
                          {session.evaluation.category_basis
                            ? `Inv: ${session.evaluation.category_basis.by_investment} / TO: ${session.evaluation.category_basis.by_turnover}`
                            : "—"}
                        </div>
                      </div>
                    </div>

                    {session.evaluation.has_unverified_sources && (
                      <p className="mt-2 text-xs text-conditional">
                        Pending official PDF verification (TODO-VERIFY):{" "}
                        {session.evaluation.unverified_sources.join(", ")}
                      </p>
                    )}

                    <details className="mt-2 text-xs">
                      <summary className="cursor-pointer font-medium text-ink">
                        Rule trace ({session.evaluation.rule_trace.length} steps)
                      </summary>
                      <ul className="mt-1 space-y-0.5 font-mono text-[11px] text-muted">
                        {session.evaluation.rule_trace.map((line, idx) => (
                          <li key={idx}>{line}</li>
                        ))}
                      </ul>
                    </details>
                  </div>

                  {/* Facts table */}
                  <div>
                    <h3 className="mb-2 text-sm font-semibold text-ink">Business Facts</h3>
                    <div className="overflow-x-auto">
                      <table className="w-full border-collapse border border-line text-sm">
                        <thead className="bg-surface text-left text-xs text-muted">
                          <tr>
                            <th className="border border-line px-2 py-1.5">Fact</th>
                            <th className="border border-line px-2 py-1.5">Value</th>
                            <th className="border border-line px-2 py-1.5">State</th>
                            <th className="border border-line px-2 py-1.5">Action</th>
                          </tr>
                        </thead>
                        <tbody>
                          {FACT_ORDER.map((key) => {
                            const fv = session.facts[key];
                            const isEditing = editingKey === key;
                            return (
                              <tr key={key}>
                                <td className="border border-line px-2 py-1.5 text-xs">
                                  {FACT_LABELS[key]}
                                </td>
                                <td className="border border-line px-2 py-1.5 text-xs">
                                  {isEditing ? (
                                    ENUM_OPTIONS[key] ? (
                                      <select
                                        value={editValue}
                                        onChange={(e) => setEditValue(e.target.value)}
                                        className="rounded border border-line px-1 py-1 text-xs"
                                      >
                                        <option value="">Select...</option>
                                        {ENUM_OPTIONS[key].map((opt) => (
                                          <option key={opt} value={opt}>
                                            {opt}
                                          </option>
                                        ))}
                                      </select>
                                    ) : (
                                      <input
                                        type="number"
                                        min={0}
                                        step={1}
                                        value={editValue}
                                        onChange={(e) => setEditValue(e.target.value)}
                                        placeholder="INR (e.g. 140000000)"
                                        className="w-32 rounded border border-line px-1 py-1 text-xs"
                                      />
                                    )
                                  ) : (
                                    <div>
                                      <div>{fv ? formatFactValue(key, fv.value) : "—"}</div>
                                      {fv && (
                                        <div className="text-[11px] text-muted">
                                          {fv.source} · {Math.round(fv.confidence * 100)}%
                                        </div>
                                      )}
                                    </div>
                                  )}
                                </td>
                                <td className="border border-line px-2 py-1.5 text-xs">
                                  {fv?.confirmed ? (
                                    <span className="text-applicable">✓ Confirmed</span>
                                  ) : fv ? (
                                    <span className="text-conditional">◐ Unconfirmed</span>
                                  ) : (
                                    <span className="text-muted">Missing</span>
                                  )}
                                </td>
                                <td className="border border-line px-2 py-1.5 text-xs">
                                  {isEditing ? (
                                    <div className="flex gap-1">
                                      <button
                                        type="button"
                                        disabled={busy || !editValue}
                                        onClick={() =>
                                          handleConfirmFact(
                                            key,
                                            parseFactInput(key, editValue),
                                            Boolean(session.flags.fact_conflict)
                                          )
                                        }
                                        className="rounded border border-primary bg-primary px-2 py-1 text-[11px] text-white"
                                      >
                                        Save
                                      </button>
                                      <button
                                        type="button"
                                        onClick={() => setEditingKey(null)}
                                        className="rounded border border-line px-2 py-1 text-[11px]"
                                      >
                                        Cancel
                                      </button>
                                    </div>
                                  ) : (
                                    <div className="flex gap-1">
                                      {fv && !fv.confirmed && (
                                        <button
                                          type="button"
                                          disabled={busy}
                                          onClick={() => handleConfirmFact(key, fv.value)}
                                          className="rounded border border-primary bg-primary px-2 py-1 text-[11px] text-white"
                                        >
                                          Confirm
                                        </button>
                                      )}
                                      <button
                                        type="button"
                                        onClick={() => {
                                          setEditingKey(key);
                                          setEditValue(fv?.value != null ? String(fv.value) : "");
                                        }}
                                        className="rounded border border-ink px-2 py-1 text-[11px] text-ink"
                                      >
                                        Edit
                                      </button>
                                    </div>
                                  )}
                                </td>
                              </tr>
                            );
                          })}
                        </tbody>
                      </table>
                    </div>
                  </div>

                  {/* Requirements table */}
                  {session.evaluation.requirements.length > 0 && (
                    <div>
                      <div className="mb-2 flex items-center justify-between gap-2">
                        <h3 className="text-sm font-semibold text-ink">Requirements</h3>
                        <button
                          type="button"
                          disabled={busy || session.evaluation.status !== "EVALUATED"}
                          onClick={() => handleExplain()}
                          className="min-h-[36px] rounded border border-ink bg-bg px-3 text-xs font-medium text-ink disabled:opacity-50"
                        >
                          Explain all (cited)
                        </button>
                      </div>
                      <div className="overflow-x-auto">
                        <table className="w-full border-collapse border border-line text-sm">
                          <thead className="bg-surface text-left text-xs text-muted">
                            <tr>
                              <th className="border border-line px-2 py-1.5">Requirement</th>
                              <th className="border border-line px-2 py-1.5">Status</th>
                              <th className="border border-line px-2 py-1.5">Reason &amp; Source</th>
                            </tr>
                          </thead>
                          <tbody>
                            {session.evaluation.requirements.map((r) => {
                              const exp = explanations[r.id];
                              return (
                                <tr key={r.id}>
                                  <td className="border border-line px-2 py-1.5 text-xs">
                                    <div className="font-medium text-ink">{r.label}</div>
                                    <div className="text-[11px] text-muted">{r.id}</div>
                                  </td>
                                  <td className="border border-line px-2 py-1.5">
                                    <StatusTag status={r.status} />
                                  </td>
                                  <td className="border border-line px-2 py-1.5 text-xs">
                                    <div>{r.reason}</div>
                                    <div className="mt-1 flex flex-wrap items-center justify-between gap-2 text-[11px] text-muted">
                                      <span>
                                        Source: {r.source.title} ({r.source.url})
                                      </span>
                                      <button
                                        type="button"
                                        disabled={busy}
                                        onClick={() => handleExplain(r.id)}
                                        className="rounded border border-line bg-bg px-2 py-0.5 text-[11px] text-ink"
                                      >
                                        Explain
                                      </button>
                                    </div>
                                    {exp && (
                                      <div
                                        className={`mt-2 rounded border p-2 text-[11px] ${
                                          exp.refused
                                            ? "border-unresolved bg-surface text-unresolved"
                                            : "border-applicable bg-surface text-ink"
                                        }`}
                                      >
                                        <div className="font-medium">
                                          {exp.refused
                                            ? "Cannot confirm — no official passage retrieved"
                                            : "Grounded explanation"}
                                          {exp.escalate ? " (escalation advised)" : ""}
                                        </div>
                                        <div className="mt-0.5">{exp.explanation}</div>
                                        {exp.citations.length > 0 && (
                                          <div className="mt-1 text-muted">
                                            Cited:{" "}
                                            {exp.citations
                                              .map((c) => `[${c.passage_id}] ${c.title}`)
                                              .join("; ")}
                                          </div>
                                        )}
                                        {exp.unverified_citations.length > 0 && (
                                          <div className="mt-1 text-conditional">
                                            Unverified source citation (TODO-VERIFY):{" "}
                                            {exp.unverified_citations.join(", ")}
                                          </div>
                                        )}
                                      </div>
                                    )}
                                  </td>
                                </tr>
                              );
                            })}
                          </tbody>
                        </table>
                      </div>
                    </div>
                  )}
                </div>
              ) : rightTab === "checklist" ? (
                <div className="space-y-3 text-xs">
                  {!checklist || checklist.items.length === 0 ? (
                    <p className="text-sm text-muted">
                      Complete and confirm required facts to generate your personalised checklist.
                    </p>
                  ) : (
                    <>
                      <div className="flex flex-wrap gap-3 rounded border border-line bg-surface p-2 text-ink">
                        <span>
                          <strong className="text-applicable">✓ Present:</strong>{" "}
                          {checklist.present_count}
                        </span>
                        <span>
                          <strong className="text-unresolved">? Missing:</strong>{" "}
                          {checklist.missing_count}
                        </span>
                        <span>
                          <strong className="text-conditional">◐ Conditional:</strong>{" "}
                          {checklist.conditional_count}
                        </span>
                        <span className="text-muted">
                          – Inapplicable: {checklist.inapplicable_count}
                        </span>
                      </div>
                      <div className="overflow-x-auto">
                        <table className="w-full border-collapse border border-line text-xs">
                          <thead className="bg-surface text-left text-muted">
                            <tr>
                              <th className="border border-line px-2 py-1.5">Item</th>
                              <th className="border border-line px-2 py-1.5">State</th>
                              <th className="border border-line px-2 py-1.5">Notes</th>
                            </tr>
                          </thead>
                          <tbody>
                            {checklist.items.map((item) => (
                              <tr key={item.requirement_id}>
                                <td className="border border-line px-2 py-1.5">
                                  <div className="font-medium text-ink">{item.label}</div>
                                  <div className="text-[11px] text-muted">
                                    {item.document_type} · {item.requirement_id}
                                  </div>
                                </td>
                                <td className="border border-line px-2 py-1.5 uppercase">
                                  {item.state === "present" ? (
                                    <span className="text-applicable">✓ Present</span>
                                  ) : item.state === "missing" ? (
                                    <span className="text-unresolved">? Missing</span>
                                  ) : item.state === "conditional" ? (
                                    <span className="text-conditional">◐ Conditional</span>
                                  ) : (
                                    <span className="text-inapplicable">– Inapplicable</span>
                                  )}
                                </td>
                                <td className="border border-line px-2 py-1.5 text-muted">
                                  {item.reason}
                                </td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    </>
                  )}
                </div>
              ) : rightTab === "pack" ? (
                <div className="space-y-4 text-sm">
                  <div className="flex flex-wrap gap-2">
                    <button
                      type="button"
                      disabled={busy}
                      onClick={handleGenerateDraft}
                      className="min-h-[44px] rounded border border-primary bg-primary px-4 text-xs font-semibold text-white disabled:opacity-60"
                    >
                      Generate draft / escalation note
                    </button>
                    <a
                      href={getPackPdfUrl(session.session_id)}
                      target="_blank"
                      rel="noreferrer"
                      className="inline-flex min-h-[44px] items-center rounded border border-ink bg-bg px-4 text-xs font-medium text-ink"
                    >
                      Download PDF Pack
                    </a>
                    <a
                      href={getPackJsonUrl(session.session_id)}
                      target="_blank"
                      rel="noreferrer"
                      className="inline-flex min-h-[44px] items-center rounded border border-line bg-bg px-4 text-xs font-medium text-ink"
                    >
                      Download JSON Pack
                    </a>
                  </div>

                  {draft ? (
                    <div
                      className={`space-y-2 rounded border p-4 text-xs ${
                        draft.kind === "ESCALATION_NOTE"
                          ? "border-unresolved bg-surface"
                          : "border-ink bg-bg"
                      }`}
                    >
                      <div className="border-b border-line pb-1 text-sm font-bold tracking-wide text-muted">
                        {draft.watermark}
                      </div>
                      <div className="font-semibold text-ink">
                        {draft.kind === "MOCK_DRAFT"
                          ? "Mock Udyam Submission Draft (Not Filed)"
                          : "Escalation Handoff Note"}
                      </div>
                      <p className="text-ink">{draft.summary}</p>
                      <div className="text-muted">
                        <strong>Suggested authority:</strong> {draft.suggested_authority}
                      </div>
                      {draft.missing_checklist_items.length > 0 && (
                        <div className="text-unresolved">
                          <strong>Missing checklist items:</strong>{" "}
                          {draft.missing_checklist_items.join(", ")}
                        </div>
                      )}
                      {Object.keys(draft.mock_application_fields).length > 0 && (
                        <pre className="max-h-56 overflow-auto rounded border border-line bg-surface p-2 text-[11px] text-ink">
                          {JSON.stringify(draft.mock_application_fields, null, 2)}
                        </pre>
                      )}
                    </div>
                  ) : (
                    <p className="text-xs text-muted">
                      Click &ldquo;Generate draft / escalation note&rdquo; to preview the
                      watermarked mock draft (or escalation handoff note if facts are missing,
                      conflicting, or outside MSME limits).
                    </p>
                  )}
                </div>
              ) : (
                <div className="max-h-[540px] space-y-2 overflow-y-auto pr-1">
                  {audit.length === 0 ? (
                    <p className="text-sm text-muted">No audit events yet.</p>
                  ) : (
                    audit.map((a) => (
                      <div key={a.id} className="rounded border border-line p-3 text-xs">
                        <div className="flex flex-wrap justify-between gap-2">
                          <strong className="text-ink">{a.event_type}</strong>
                          <span className="text-muted">
                            {new Date(a.event_time).toLocaleTimeString()} · {a.rules_version}
                          </span>
                        </div>
                        {a.status_changes.length > 0 && (
                          <div className="mt-1 text-conditional">
                            Diff:{" "}
                            {a.status_changes
                              .map((c) => `${c.field}: ${c.before ?? "—"} → ${c.after ?? "—"}`)
                              .join(" | ")}
                          </div>
                        )}
                        <div className="mt-1 text-[11px] text-muted">
                          Rules: {a.rule_ids.join(", ") || "—"}
                        </div>
                      </div>
                    ))
                  )}
                </div>
              )}
            </section>
          </div>
        )}
      </main>

      <footer className="mx-auto max-w-6xl px-4 pb-8">
        <DisclaimerBanner />
      </footer>
    </div>
  );
}

export default App;
