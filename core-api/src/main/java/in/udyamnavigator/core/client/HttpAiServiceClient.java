package in.udyamnavigator.core.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import in.udyamnavigator.core.rules.RulesModels.FactValue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
public class HttpAiServiceClient implements AiServiceClient {
    private static final Logger log = LoggerFactory.getLogger(HttpAiServiceClient.class);
    private final RestClient restClient;

    public HttpAiServiceClient(
            @Value("${udyam.ai-service-url}") String aiServiceUrl,
            @Value("${udyam.ai-timeout-ms:5000}") long timeoutMs
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.restClient = RestClient.builder()
                .baseUrl(aiServiceUrl)
                .requestFactory(factory)
                .build();
    }

    @Override
    public GuardOutcome checkGuard(String text, String language) {
        try {
            GuardWireResponse resp = restClient.post()
                    .uri("/guard")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", text, "language", language))
                    .retrieve()
                    .body(GuardWireResponse.class);
            if (resp == null) {
                return unavailableGuard();
            }
            return new GuardOutcome(resp.allowed(), resp.category(), resp.reply(), resp.escalate(), false);
        } catch (Exception ex) {
            log.warn("AI service /guard unavailable: {}", ex.getMessage());
            return unavailableGuard();
        }
    }

    @Override
    public ExtractOutcome extractFacts(String transcript, String language, String expectedFactKey) {
        try {
            Map<String, Object> body = expectedFactKey == null
                    ? Map.of("transcript", transcript, "language", language)
                    : Map.of("transcript", transcript, "language", language, "expected_fact_key", expectedFactKey);

            ExtractWireResponse resp = restClient.post()
                    .uri("/extract")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(ExtractWireResponse.class);
            if (resp == null) {
                return unavailableExtract(language);
            }
            return new ExtractOutcome(
                    resp.facts() == null ? Map.of() : resp.facts(),
                    resp.unclear() == null ? List.of() : resp.unclear(),
                    resp.flags() == null ? Map.of() : resp.flags(),
                    resp.detectedLanguage() == null ? language : resp.detectedLanguage(),
                    resp.providerMode() == null ? "unknown" : resp.providerMode(),
                    resp.latencyMs(),
                    false
            );
        } catch (Exception ex) {
            log.warn("AI service /extract unavailable: {}", ex.getMessage());
            return unavailableExtract(language);
        }
    }

    private static GuardOutcome unavailableGuard() {
        return new GuardOutcome(true, "IN_SCOPE", "", false, true);
    }

    private static ExtractOutcome unavailableExtract(String language) {
        return new ExtractOutcome(Map.of(), List.of(), Map.of(), language, "unavailable", 0.0, true);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    private record GuardWireResponse(boolean allowed, String category, String reply, boolean escalate) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    private record ExtractWireResponse(
            Map<String, FactValue> facts,
            List<String> unclear,
            Map<String, Boolean> flags,
            String detectedLanguage,
            String providerMode,
            double latencyMs
    ) {}
}
