package in.udyamnavigator.core.rules;

import in.udyamnavigator.core.rules.RulesModels.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Deterministic YAML-driven rules engine for Udyam Navigator.
 * Strictly implements decision order in docs/build-brief.md Section 4.2.
 * Fails safe on invalid, missing, unconfirmed, or unknown critical facts.
 * Never calls an LLM and never implies approval.
 */
public final class RulesEngine {
    private static final BigDecimal CRORE = BigDecimal.valueOf(10_000_000L);
    private static final List<String> CATEGORY_ORDER = List.of("MICRO", "SMALL", "MEDIUM", "ABOVE_MEDIUM");
    private final RuleBundle bundle;

    public RulesEngine(RuleBundle bundle) {
        RulesLoader.validate(Objects.requireNonNull(bundle, "bundle must not be null"));
        this.bundle = bundle;
    }

    public RuleBundle getBundle() {
        return bundle;
    }

    public EvaluationResult evaluate(Map<String, FactValue> facts, Map<String, Object> flags) {
        Map<String, FactValue> safeFacts = facts == null ? Map.of() : facts;
        List<String> trace = new ArrayList<>();
        List<String> ruleIds = new ArrayList<>();
        List<MissingItem> missing = new ArrayList<>();
        Set<String> unverifiedSources = new LinkedHashSet<>();

        Map<String, Object> ctx = new HashMap<>();
        if (flags != null) {
            ctx.putAll(flags);
        }

        // Step 1: Validate presence, confirmation, type, and enum constraints for every required fact.
        for (RequiredFactSpec spec : bundle.requiredFacts()) {
            FactValue fv = safeFacts.get(spec.key());
            if (fv == null || fv.value() == null || !fv.confirmed()) {
                missing.add(new MissingItem("fact", spec.key(), spec.questionId()));
                continue;
            }
            if (!isValidFactValue(spec, fv.value())) {
                missing.add(new MissingItem("invalid_fact", spec.key(), spec.questionId()));
                trace.add("R-INVALID-FACT: " + spec.key());
                ruleIds.add("R-INVALID-FACT");
                continue;
            }
            ctx.put(spec.key(), fv.value());
        }

        if (!missing.isEmpty()) {
            trace.add("R-NEED-FACTS: missing/unconfirmed/invalid=" + missing.stream().map(MissingItem::key).toList());
            ruleIds.add("R-NEED-FACTS");
            return new EvaluationResult(
                    bundle.version(),
                    "NEED_FACTS",
                    null,
                    null,
                    null,
                    null,
                    List.of(),
                    List.copyOf(missing),
                    List.copyOf(evaluateEscalations(ctx, trace, ruleIds)),
                    List.copyOf(unverifiedSources),
                    !unverifiedSources.isEmpty(),
                    List.copyOf(trace),
                    List.copyOf(ruleIds),
                    bundle.disclaimer()
            );
        }

        // Fail safe: never silently route an unknown existing-registration status onto Pathway A.
        String existingReg = String.valueOf(ctx.get("existing_registration_status"));
        if ("unknown".equalsIgnoreCase(existingReg)) {
            trace.add("R-UNKNOWN-REG: existing_registration_status is unknown; halting before Pathway A");
            ruleIds.add("R-UNKNOWN-REG");
            return new EvaluationResult(
                    bundle.version(),
                    "UNRESOLVED",
                    null,
                    "UNRESOLVED",
                    null,
                    null,
                    List.of(),
                    List.of(new MissingItem("unresolved_fact", "existing_registration_status", "Q-EXISTING-REG")),
                    List.copyOf(evaluateEscalations(ctx, trace, ruleIds)),
                    List.copyOf(unverifiedSources),
                    !unverifiedSources.isEmpty(),
                    List.copyOf(trace),
                    List.copyOf(ruleIds),
                    bundle.disclaimer()
            );
        }

        // Compute composite MSME classification basis from thresholds file (exact BigDecimal math).
        BigDecimal investment = parseNonNegativeDecimal(ctx.get("investment_inr"));
        BigDecimal turnover = parseNonNegativeDecimal(ctx.get("turnover_inr"));
        String byInv = classifyInvestment(investment, bundle.thresholds());
        String byTo = classifyTurnover(turnover, bundle.thresholds());
        String category = maxCategory(byInv, byTo);
        ctx.put("category", category);

        if (bundle.thresholds().source().isUnverified()) {
            unverifiedSources.add(bundle.thresholds().source().id());
        }

        trace.add(String.format(Locale.ROOT, "R-CLASS-INV: %s cr -> %s", formatCr(investment), byInv));
        trace.add(String.format(Locale.ROOT, "R-CLASS-TO: %s cr -> %s", formatCr(turnover), byTo));
        trace.add("R-MAX: " + category);
        ruleIds.add("R-CLASS-INV");
        ruleIds.add("R-CLASS-TO");
        ruleIds.add("R-MAX");

        // Steps 2-6: First matching pathway rule in YAML order.
        PathwayRule matchedPathway = null;
        for (PathwayRule p : bundle.pathways()) {
            if (RuleExpressionEvaluator.evaluate(p.when(), ctx)) {
                matchedPathway = p;
                break;
            }
        }
        if (matchedPathway == null) {
            throw new IllegalStateException("No pathway rule matched in rules version " + bundle.version());
        }
        ctx.put("pathway", matchedPathway.id());
        if (matchedPathway.source().isUnverified()) {
            unverifiedSources.add(matchedPathway.source().id());
        }
        trace.add(matchedPathway.ruleId() + ": Pathway " + matchedPathway.id() + " (" + matchedPathway.pathwayStatus() + ")");
        ruleIds.add(matchedPathway.ruleId());

        // Step 7: Evaluate each requirement in requirements.yaml.
        List<RequirementResult> requirementResults = new ArrayList<>();
        for (RequirementRule rr : bundle.requirements()) {
            RequirementStatus status = RequirementStatus.UNRESOLVED;
            String reason = "No requirement rule matched; escalated for verification.";
            String firedRuleId = rr.id() + "-DEFAULT-UNRESOLVED";
            for (RequirementStatusRule sr : rr.statusRules()) {
                if (RuleExpressionEvaluator.evaluate(sr.condition(), ctx)) {
                    status = sr.status();
                    reason = sr.reason();
                    firedRuleId = sr.ruleId();
                    break;
                }
            }
            if (rr.source().isUnverified()) {
                unverifiedSources.add(rr.source().id());
            }
            trace.add(firedRuleId + ": " + rr.id() + " -> " + status);
            ruleIds.add(firedRuleId);
            requirementResults.add(new RequirementResult(rr.id(), rr.label(), status, reason, rr.source()));
        }

        // Step 8: Deterministic escalation rules.
        List<EscalationResult> escalations = evaluateEscalations(ctx, trace, ruleIds);

        return new EvaluationResult(
                bundle.version(),
                "EVALUATED",
                matchedPathway.id(),
                matchedPathway.pathwayStatus(),
                category,
                new CategoryBasis(byInv, byTo),
                List.copyOf(requirementResults),
                List.of(),
                List.copyOf(escalations),
                List.copyOf(unverifiedSources),
                !unverifiedSources.isEmpty(),
                List.copyOf(trace),
                List.copyOf(ruleIds),
                bundle.disclaimer()
        );
    }

    private List<EscalationResult> evaluateEscalations(
            Map<String, Object> ctx,
            List<String> trace,
            List<String> ruleIds
    ) {
        List<EscalationResult> results = new ArrayList<>();
        for (EscalationRule er : bundle.escalations()) {
            if (RuleExpressionEvaluator.evaluate(er.trigger(), ctx)) {
                results.add(new EscalationResult(
                        er.code(),
                        er.severity(),
                        er.reason(),
                        er.suggestedAuthority(),
                        er.suggestedQuestion()
                ));
                trace.add(er.code() + ": triggered");
                ruleIds.add(er.code());
            }
        }
        return results;
    }

    private static boolean isValidFactValue(RequiredFactSpec spec, Object value) {
        return switch (spec.type()) {
            case "number_inr" -> parseNonNegativeDecimal(value) != null;
            case "boolean" -> value instanceof Boolean
                    || "true".equalsIgnoreCase(String.valueOf(value))
                    || "false".equalsIgnoreCase(String.valueOf(value));
            case "enum" -> spec.values().isEmpty()
                    || spec.values().stream().anyMatch(allowed -> allowed.equalsIgnoreCase(String.valueOf(value)));
            default -> true;
        };
    }

    private static BigDecimal parseNonNegativeDecimal(Object raw) {
        if (raw == null) {
            return null;
        }
        BigDecimal val;
        if (raw instanceof BigDecimal bd) {
            val = bd;
        } else if (raw instanceof Integer || raw instanceof Long || raw instanceof Short || raw instanceof Byte) {
            val = BigDecimal.valueOf(((Number) raw).longValue());
        } else if (raw instanceof Float || raw instanceof Double) {
            double d = ((Number) raw).doubleValue();
            if (!Double.isFinite(d)) {
                return null;
            }
            val = BigDecimal.valueOf(d);
        } else {
            try {
                val = new BigDecimal(String.valueOf(raw).trim());
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return val.compareTo(BigDecimal.ZERO) >= 0 ? val : null;
    }

    private static String classifyInvestment(BigDecimal investmentInr, ThresholdsSpec th) {
        if (investmentInr.compareTo(BigDecimal.valueOf(th.micro().investmentMaxInr())) <= 0) return "MICRO";
        if (investmentInr.compareTo(BigDecimal.valueOf(th.small().investmentMaxInr())) <= 0) return "SMALL";
        if (investmentInr.compareTo(BigDecimal.valueOf(th.medium().investmentMaxInr())) <= 0) return "MEDIUM";
        return "ABOVE_MEDIUM";
    }

    private static String classifyTurnover(BigDecimal turnoverInr, ThresholdsSpec th) {
        if (turnoverInr.compareTo(BigDecimal.valueOf(th.micro().turnoverMaxInr())) <= 0) return "MICRO";
        if (turnoverInr.compareTo(BigDecimal.valueOf(th.small().turnoverMaxInr())) <= 0) return "SMALL";
        if (turnoverInr.compareTo(BigDecimal.valueOf(th.medium().turnoverMaxInr())) <= 0) return "MEDIUM";
        return "ABOVE_MEDIUM";
    }

    private static String maxCategory(String a, String b) {
        return CATEGORY_ORDER.indexOf(a) >= CATEGORY_ORDER.indexOf(b) ? a : b;
    }

    private static String formatCr(BigDecimal inr) {
        return inr.divide(CRORE, 2, RoundingMode.HALF_UP).toPlainString();
    }
}
