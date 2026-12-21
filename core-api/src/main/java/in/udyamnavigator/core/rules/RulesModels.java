package in.udyamnavigator.core.rules;

import java.util.List;
import java.util.Map;

/**
 * Immutable data records for the YAML-driven deterministic rules engine.
 */
public final class RulesModels {
    private RulesModels() {}

    public enum RequirementStatus {
        APPLICABLE,
        CONDITIONAL,
        INAPPLICABLE,
        UNRESOLVED
    }

    public record FactValue(
            Object value,
            String source,
            double confidence,
            boolean confirmed
    ) {}

    public record SourceRef(
            String id,
            String title,
            String url,
            String effectiveDate
    ) {}

    public record RequiredFactSpec(
            String key,
            String type,
            List<String> values,
            String questionId,
            boolean confirmAlways
    ) {}

    public record ThresholdBracket(
            long investmentMaxInr,
            long turnoverMaxInr
    ) {}

    public record ThresholdsSpec(
            ThresholdBracket micro,
            ThresholdBracket small,
            ThresholdBracket medium,
            SourceRef source
    ) {}

    public record PathwayRule(
            String id,
            String ruleId,
            String name,
            String when,
            String pathwayStatus,
            String summary,
            SourceRef source
    ) {}

    public record RequirementStatusRule(
            String ruleId,
            String condition,
            RequirementStatus status,
            String reason
    ) {}

    public record RequirementRule(
            String id,
            String label,
            String checklistCategory,
            String documentType,
            SourceRef source,
            List<RequirementStatusRule> statusRules
    ) {}

    public record EscalationRule(
            String code,
            String trigger,
            String severity,
            String reason,
            String suggestedAuthority,
            String suggestedQuestion
    ) {}

    public record RuleBundle(
            String journeyId,
            String version,
            String effectiveDate,
            String disclaimer,
            List<RequiredFactSpec> requiredFacts,
            ThresholdsSpec thresholds,
            List<PathwayRule> pathways,
            List<RequirementRule> requirements,
            List<EscalationRule> escalations,
            Map<String, Map<String, Object>> questions
    ) {}

    public record CategoryBasis(
            String byInvestment,
            String byTurnover
    ) {}

    public record RequirementResult(
            String id,
            String label,
            RequirementStatus status,
            String reason,
            SourceRef source
    ) {}

    public record MissingItem(
            String type,
            String key,
            String questionId
    ) {}

    public record EscalationResult(
            String code,
            String severity,
            String reason,
            String suggestedAuthority,
            String suggestedQuestion
    ) {}

    public record EvaluationResult(
            String rulesVersion,
            String status,
            String pathway,
            String pathwayStatus,
            String category,
            CategoryBasis categoryBasis,
            List<RequirementResult> requirements,
            List<MissingItem> missing,
            List<EscalationResult> escalations,
            List<String> ruleTrace,
            List<String> ruleIds,
            String disclaimer
    ) {}
}
