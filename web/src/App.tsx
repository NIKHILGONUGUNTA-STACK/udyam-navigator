import { useEffect, useState } from "react";
import { DisclaimerBanner } from "./components/DisclaimerBanner";
import { StatusTag } from "./components/StatusTag";
import type { LanguageCode } from "./types";

const LANGUAGES: Array<{ code: LanguageCode; label: string; speakLabel: string }> = [
  { code: "en", label: "English", speakLabel: "Speak" },
  { code: "hi", label: "हिन्दी", speakLabel: "बोलें" },
  { code: "te", label: "తెలుగు", speakLabel: "మాట్లాడండి" },
];

export function App() {
  const [language, setLanguage] = useState<LanguageCode>("en");
  const [apiStatus, setApiStatus] = useState<string>("checking...");
  const [rulesVersion, setRulesVersion] = useState<string>("—");

  useEffect(() => {
    fetch("/api/health")
      .then((res) => (res.ok ? res.json() : Promise.reject(res.statusText)))
      .then((data) => {
        setApiStatus(data.status === "ok" ? "connected" : "unavailable");
        if (data.rules_version) {
          setRulesVersion(data.rules_version);
        }
      })
      .catch(() => setApiStatus("offline (start core-api on :8080)"));
  }, []);

  const currentLang = LANGUAGES.find((l) => l.code === language) ?? LANGUAGES[0];

  return (
    <div className="min-h-screen bg-bg text-ink">
      <header className="border-b border-line bg-bg">
        <div className="mx-auto flex max-w-5xl items-center justify-between gap-4 px-4 py-3">
          <div>
            <h1 className="text-[24px] font-semibold leading-tight text-ink">
              Udyam Navigator
            </h1>
            <p className="text-xs text-muted">
              Guidance tool — does not file or approve registrations.
            </p>
          </div>
          <div className="text-right text-xs text-muted">
            <div>API: {apiStatus}</div>
            <div>Rules: {rulesVersion}</div>
          </div>
        </div>
      </header>

      <main className="mx-auto grid max-w-5xl grid-cols-1 gap-6 px-4 py-6 lg:grid-cols-2">
        {/* Left column: Start / Conversation */}
        <section className="space-y-4 rounded border border-line p-4">
          <h2 className="text-[18px] font-semibold text-ink">Start</h2>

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

          <p className="text-base text-muted">
            Speak your business details in English, Hindi, Telugu, or code-mixed speech to see
            your Udyam registration pathway, checklist, and mock draft.
          </p>

          <div className="flex flex-col gap-3 sm:flex-row sm:items-center">
            <button
              type="button"
              className="min-h-[48px] rounded border border-primary bg-primary px-6 py-3 text-base font-semibold text-white"
            >
              {currentLang.speakLabel}
            </button>
            <button
              type="button"
              className="min-h-[44px] px-2 text-base text-ink underline underline-offset-4"
            >
              Type instead
            </button>
          </div>
        </section>

        {/* Right column: Status legend / Phase 0 preview */}
        <section className="space-y-4 rounded border border-line p-4">
          <h2 className="text-[18px] font-semibold text-ink">Requirement Status Key</h2>
          <p className="text-sm text-muted">
            Every requirement is evaluated deterministically from versioned YAML rules and shown
            with both a glyph and a label.
          </p>
          <div className="flex flex-wrap gap-2">
            <StatusTag status="APPLICABLE" />
            <StatusTag status="CONDITIONAL" />
            <StatusTag status="INAPPLICABLE" />
            <StatusTag status="UNRESOLVED" />
          </div>
          <div className="rounded border border-line bg-surface p-3 text-sm text-muted">
            Phase 0 setup scaffold is ready. Voice intake, fact confirmation, grounded
            explanations, checklist, mock draft, decision pack export, and audit view connect in
            Phases 1–5.
          </div>
        </section>
      </main>

      <footer className="mx-auto max-w-5xl px-4 pb-8">
        <DisclaimerBanner />
      </footer>
    </div>
  );
}

export default App;
