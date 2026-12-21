import { MANDATORY_DISCLAIMER } from "../types";

export function DisclaimerBanner() {
  return (
    <aside
      role="note"
      aria-label="Guidance disclaimer"
      className="rounded border border-line bg-surface p-3 text-xs text-muted"
    >
      <strong className="text-ink">MOCK, NOT FILED, NOT AN APPROVAL: </strong>
      {MANDATORY_DISCLAIMER}
    </aside>
  );
}
