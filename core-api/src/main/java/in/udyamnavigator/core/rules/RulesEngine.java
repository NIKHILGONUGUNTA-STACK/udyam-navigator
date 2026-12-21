package in.udyamnavigator.core.rules;

import in.udyamnavigator.core.rules.RulesModels.*;

import java.util.*;

/**
 * Deterministic YAML-driven rules engine for Udyam Navigator.
 * Strictly implements decision order in docs/build-brief.md Section 4.2.
 * Never calls an LLM and never implies approval.
 */
public final class RulesEngine {
    private static final List<String> CATEGORY_ORDER = List.of("MICRO", "SMALL", "MEDIUM", "ABOVE_MEDIUM");
    private final RuleBundle bundle;

    public RulesEngine(RuleBundle bundle) {
        this.bundle = bundle;
    }

    public RuleBundle getBundle() {
        return bundle;
    }

    public EvaluationResult evaluate(Map<String, FactValue> facts, Map<String, Object> flags) {
        List<String> trace = new ArrayList<>();
        List<String> ruleIds = new ArrayList<>();
        List<MissingItem> missing = new ArrayList<>();

        Map<String, Object> ctx = new HashMap<>();
        if (flags != null) {
            ctx.putAll(flags);
        }
        for (Map.Entry<String, FactValue> entry : facts.entrySet()) {
            ctx.put(entry.getKey(), entry.getValue() == null ? null : entry.getValue().value());
        }

        // Step 1: Every required fact must be present and confirmed.
        for (RequiredFactSpec spec : bundle.requiredFacts()) {
            FactValue fv = facts.get(spec.key());
            if (fv == null || fv.value() == null || !fv.confirmed()) {
                missing.add(new MissingItem("fact", spec.key(), spec.questionId()));
            }
        }
        if (!missing.isEmpty()) {
            trace.add("R-NEED-FACTS: missing/unconfirmed=" + missing.stream().map(MissingItem::key).toList());
            ruleIds.add("R-NEED-FACTS");
            return new EvaluationResult(
                    bundle.version(),
                    "NEED_FACTS",
                    null,
                    null,
                    null,
                    null,
                    List.of(),
                    missing,
                    evaluateEscalations(ctx, trace, ruleIds),
                    trace,
                    ruleIds,
                    bundle.disclaimer()
            );
        }

        // Compute composite MSME classification basis from thresholds file.
        double investment = toDouble(ctx.get("investment_inr"));
        double turnover = toDouble(ctx.get("turnover_inr"));
        String byInv = classifyInvestment(investment, bundle.thresholds());
        String byTo = classifyTurnover(turnover, bundle.thresholds());
        String category = maxCategory(byInv, byTo);
        ctx.put("category", category);

        trace.add(String.format(Locale.ROOT, "R-CLASS-INV: %.2f cr -> %s", investment / 10_000_000.0, byInv));
        trace.add(String.format(Locale.ROOT, "R-CLASS-TO: %.2f cr -> %s", turnover / 10_000_000.0, byTo));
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
                requirementResults,
                List.of(),
                escalations,
                trace,
                ruleIds,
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

    private static String classifyInvestment(double investmentInr, ThresholdsSpec th) {
        if (investmentInr <= th.micro().investmentMaxInr()) return "MICRO";
        if (investmentInr <= th.small().investmentMaxInr()) return "SMALL";
        if (investmentInr <= th.medium().investmentMaxInr()) return "MEDIUM";
        return "ABOVE_MEDIUM";
    }

    private static String classifyTurnover(double turnoverInr, ThresholdsSpec th) {
        if (turnoverInr <= th.micro().turnoverMaxInr()) return "MICRO";
        if (turnoverInr <= th.small().turnoverMaxInr()) return "SMALL";
        if (turnoverInr <= th.medium().turnoverMaxInr()) return "MEDIUM";
        return "ABOVE_MEDIUM";
    }

    private static String maxCategory(String a, String b) {
        return CATEGORY_ORDER.indexOf(a) >= CATEGORY_ORDER.indexOf(b) ? a : b;
    }

    private static double toDouble(Object raw) {
        if (raw instanceof Number n) {
            return n.doubleValue();
        }
        return Double.parseDouble(String.valueOf(raw));
    }
}
