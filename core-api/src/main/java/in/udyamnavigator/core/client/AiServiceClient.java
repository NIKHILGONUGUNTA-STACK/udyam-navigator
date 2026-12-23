package in.udyamnavigator.core.client;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import in.udyamnavigator.core.rules.RulesModels.FactValue;

import java.util.List;
import java.util.Map;

/**
 * Stateless boundary to the Python AI service. Never returns pathways or eligibility statuses.
 */
public interface AiServiceClient {

    GuardOutcome checkGuard(String text, String language);

    ExtractOutcome extractFacts(String transcript, String language, String expectedFactKey);

    RetrieveOutcome retrievePassages(String query, String sourceId, int topK);

    ExplainOutcome explainRequirement(
            String requirementId,
            String status,
            String reason,
            String language,
            List<PassageDto> passages
    );

    AsrOutcome transcribeAudio(
            byte[] audioBytes,
            String filename,
            String contentType,
            String languageHint
    );

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record AsrOutcome(
            String transcript,
            String language,
            double confidence,
            boolean lowConfidence,
            boolean vocabBoostApplied,
            String provider,
            double latencyMs,
            boolean serviceUnavailable
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record PassageDto(
            String id,
            String sourceId,
            String title,
            String url,
            String text,
            Integer page,
            Double score,
            String verificationStatus
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record CitationDto(
            String passageId,
            String title,
            String url,
            Integer page
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record RetrieveOutcome(
            List<PassageDto> passages,
            String embeddingProvider,
            double latencyMs,
            boolean serviceUnavailable
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record ExplainOutcome(
            String explanation,
            List<CitationDto> citations,
            List<String> unverifiedCitations,
            double citationCoverage,
            boolean grounded,
            boolean refused,
            boolean escalate,
            String disclaimer,
            double latencyMs,
            boolean serviceUnavailable
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record GuardOutcome(
            boolean allowed,
            String category,
            String reply,
            boolean escalate,
            boolean serviceUnavailable
    ) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record ExtractOutcome(
            Map<String, FactValue> facts,
            List<String> unclear,
            Map<String, Boolean> flags,
            String detectedLanguage,
            String providerMode,
            double latencyMs,
            boolean serviceUnavailable
    ) {}
}
