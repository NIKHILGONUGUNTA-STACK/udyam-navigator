package in.udyamnavigator.core.api;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import in.udyamnavigator.core.domain.WorkflowState;
import in.udyamnavigator.core.rules.RulesModels.EvaluationResult;
import in.udyamnavigator.core.rules.RulesModels.FactValue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ApiModels {
    private ApiModels() {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record CreateSessionRequest(
            @Size(max = 16) String language,
            @Size(max = 255) String businessLabel
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record UtteranceRequest(
            @NotBlank @Size(max = 4000) String text,
            @Size(max = 16) String language,
            @Size(max = 16) String source,
            @DecimalMin("0.0") @DecimalMax("1.0") Double asrConfidence
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record FactUpdateRequest(
            Object value,
            @Size(max = 16) String source,
            @DecimalMin("0.0") @DecimalMax("1.0") Double confidence,
            Boolean confirmed,
            Boolean resolveConflict
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ImportProfileRequest(
            @Size(max = 16) String language,
            @Size(max = 255) String businessLabel,
            Map<String, FactValue> facts,
            Map<String, Object> flags
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record NextQuestionDto(
            String questionId,
            String factKey,
            String mode, // ask | confirm
            String language,
            String prompt,
            Object candidateValue
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record StatusChangeDto(
            String field,
            String before,
            String after
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record GuardNoticeDto(
            boolean allowed,
            String category,
            String reply,
            boolean escalate
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record MessageDto(
            UUID id,
            String role,
            String text,
            String language,
            String source,
            Instant createdAt
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record SessionViewDto(
            UUID sessionId,
            String language,
            String businessLabel,
            WorkflowState workflowState,
            String rulesVersion,
            Map<String, FactValue> facts,
            Map<String, Object> flags,
            NextQuestionDto nextQuestion,
            EvaluationResult evaluation,
            List<MessageDto> messages,
            List<StatusChangeDto> lastDiff,
            GuardNoticeDto guardNotice,
            boolean aiUnavailable,
            String disclaimer,
            Instant createdAt,
            Instant updatedAt
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record AuditRecordDto(
            UUID id,
            UUID sessionId,
            Instant eventTime,
            String eventType,
            Map<String, Object> factsSnapshot,
            String rulesVersion,
            List<String> ruleIds,
            List<String> sources,
            List<StatusChangeDto> statusChanges,
            List<Object> escalations
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ErrorResponseDto(
            String error,
            String message,
            String requestId,
            Instant timestamp
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ExplainSessionRequest(
            @Size(max = 128) String requirementId
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ExplanationItemDto(
            String requirementId,
            String status,
            String explanation,
            List<in.udyamnavigator.core.client.AiServiceClient.CitationDto> citations,
            List<String> unverifiedCitations,
            double citationCoverage,
            boolean grounded,
            boolean refused,
            boolean escalate,
            boolean aiUnavailable,
            int retrievedPassageCount,
            String disclaimer
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record ExplainSessionResponse(
            UUID sessionId,
            WorkflowState workflowState,
            List<ExplanationItemDto> explanations,
            String disclaimer
    ) {}
}
