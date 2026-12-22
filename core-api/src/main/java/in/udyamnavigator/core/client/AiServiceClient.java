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
