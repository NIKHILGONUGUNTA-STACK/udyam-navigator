package in.udyamnavigator.core.rules;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.util.List;
import java.util.Map;

/**
 * Immutable data records for the YAML-driven deterministic rules engine.
 * Response records serialize to snake_case to match docs/build-brief.md Section 4.4.
 */
public final class RulesModels {
    private RulesModels() {}

    public enum RequirementStatus {
        APPLICABLE,
        CONDITIONAL,
        INAPPLICABLE,
        UNRESOLVED
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record FactValue(
            Object value,
            String source,
            double confidence,
            boolean confirmed
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record SourceRef(
            String id,
            String title,
            String url,
            String effectiveDate
    ) {
        public boolean isUnverified() {
            return (url != null && url.contains("TODO-VERIFY"))
                    || (effectiveDate != null && effectiveDate.contains("TODO-VERIFY"));
        }
    }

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

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record CategoryBasis(
            String byInvestment,
            String byTurnover
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record RequirementResult(
            String id,
            String label,
            RequirementStatus status,
            String reason,
            SourceRef source
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record MissingItem(
            String type,
            String key,
            String questionId
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record EscalationResult(
            String code,
            String severity,
            String reason,
            String suggestedAuthority,
            String suggestedQuestion
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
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
            List<String> unverifiedSources,
            boolean hasUnverifiedSources,
            List<String> ruleTrace,
            List<String> ruleIds,
            String disclaimer
    ) {}
}
