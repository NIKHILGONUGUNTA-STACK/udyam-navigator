package in.udyamnavigator.core.api;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import in.udyamnavigator.core.api.ApiModels.AuditRecordDto;
import in.udyamnavigator.core.api.ApiModels.StatusChangeDto;
import in.udyamnavigator.core.domain.WorkflowState;
import in.udyamnavigator.core.rules.RulesModels.CategoryBasis;
import in.udyamnavigator.core.rules.RulesModels.EscalationResult;
import in.udyamnavigator.core.rules.RulesModels.FactValue;
import in.udyamnavigator.core.rules.RulesModels.RequirementResult;
import in.udyamnavigator.core.rules.RulesModels.SourceRef;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Response records for Phase 5 outputs: Checklist, Mock Draft / Escalation Note,
 * and Decision Pack (JSON + PDF) covering all 10 sections of docs/build-brief.md Section 10.
 */
public final class OutputModels {
    private OutputModels() {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ChecklistItemDto(
            String requirementId,
            String label,
            String checklistCategory,
            String documentType,
            String requirementStatus,
            String state, // present | missing | conditional | inapplicable
            String reason,
            SourceRef source
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ChecklistResponseDto(
            UUID sessionId,
            String rulesVersion,
            String pathway,
            String category,
            int presentCount,
            int missingCount,
            int conditionalCount,
            int inapplicableCount,
            List<ChecklistItemDto> items,
            String disclaimer
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record DraftOrEscalationDto(
            UUID sessionId,
            WorkflowState workflowState,
            String kind, // MOCK_DRAFT | ESCALATION_NOTE
            String watermark,
            String rulesVersion,
            String pathway,
            String category,
            String summary,
            Map<String, Object> mockApplicationFields,
            List<String> missingChecklistItems,
            List<EscalationResult> escalations,
            List<String> openQuestions,
            String suggestedAuthority,
            Instant generatedAt,
            String disclaimer
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record PackCoverDto(
            String businessLabel,
            UUID sessionId,
            Instant generatedAt,
            String rulesVersion,
            String language,
            String watermark
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record PackDeterminationDto(
            String status,
            String pathway,
            String pathwayStatus,
            String category,
            CategoryBasis categoryBasis,
            List<String> ruleTrace,
            List<String> ruleIds,
            boolean hasUnverifiedSources,
            List<String> unverifiedSources
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record OpenQuestionDto(
            String id,
            String factOrRequirement,
            String prompt
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record AuditSummaryDto(
            int totalEvents,
            List<StatusChangeDto> statusChangesAndDiffs,
            List<AuditRecordDto> events
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record DecisionPackDto(
            PackCoverDto cover,
            Map<String, FactValue> confirmedFacts,
            PackDeterminationDto determination,
            List<RequirementResult> requirements,
            ChecklistResponseDto checklist,
            List<OpenQuestionDto> openQuestions,
            DraftOrEscalationDto draftOrEscalation,
            List<EscalationResult> escalations,
            AuditSummaryDto auditSummary,
            String disclaimer
    ) {}
}
