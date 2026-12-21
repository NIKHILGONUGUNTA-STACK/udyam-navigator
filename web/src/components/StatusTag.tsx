import type { RequirementStatus } from "../types";

const STATUS_META: Record<
  RequirementStatus,
  { glyph: string; label: string; colorClass: string }
> = {
  APPLICABLE: {
    glyph: "✓",
    label: "Applicable",
    colorClass: "border-applicable text-applicable",
  },
  CONDITIONAL: {
    glyph: "◐",
    label: "Conditional",
    colorClass: "border-conditional text-conditional",
  },
  INAPPLICABLE: {
    glyph: "–",
    label: "Inapplicable",
    colorClass: "border-inapplicable text-inapplicable",
  },
  UNRESOLVED: {
    glyph: "?",
    label: "Unresolved",
    colorClass: "border-unresolved text-unresolved",
  },
};

interface StatusTagProps {
  status: RequirementStatus;
}

export function StatusTag({ status }: StatusTagProps) {
  const meta = STATUS_META[status];
  return (
    <span
      className={`inline-flex items-center gap-1 rounded border px-2 py-0.5 text-sm font-medium ${meta.colorClass}`}
      aria-label={`Status: ${meta.label}`}
    >
      <span aria-hidden="true">{meta.glyph}</span>
      <span>{meta.label}</span>
    </span>
  );
}
