package in.udyamnavigator.core.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import in.udyamnavigator.core.rules.RulesModels.FactValue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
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

    @Override
    public RetrieveOutcome retrievePassages(String query, String sourceId, int topK) {
        try {
            Map<String, Object> body = sourceId == null || sourceId.isBlank()
                    ? Map.of("query", query, "top_k", topK)
                    : Map.of("query", query, "source_id", sourceId, "top_k", topK);
            RetrieveWireResponse resp = restClient.post()
                    .uri("/retrieve")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(RetrieveWireResponse.class);
            if (resp == null) {
                return unavailableRetrieve();
            }
            return new RetrieveOutcome(
                    resp.passages() == null ? List.of() : resp.passages(),
                    resp.embeddingProvider() == null ? "unknown" : resp.embeddingProvider(),
                    resp.latencyMs(),
                    false
            );
        } catch (Exception ex) {
            log.warn("AI service /retrieve unavailable: {}", ex.getMessage());
            return unavailableRetrieve();
        }
    }

    @Override
    public ExplainOutcome explainRequirement(
            String requirementId,
            String status,
            String reason,
            String language,
            List<PassageDto> passages
    ) {
        try {
            Map<String, Object> body = Map.of(
                    "requirement_id", requirementId,
                    "status", status,
                    "reason", reason,
                    "language", language,
                    "passages", passages == null ? List.of() : passages
            );
            ExplainWireResponse resp = restClient.post()
                    .uri("/explain")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(ExplainWireResponse.class);
            if (resp == null) {
                return unavailableExplain();
            }
            return new ExplainOutcome(
                    resp.explanation(),
                    resp.citations() == null ? List.of() : resp.citations(),
                    resp.unverifiedCitations() == null ? List.of() : resp.unverifiedCitations(),
                    resp.citationCoverage(),
                    resp.grounded(),
                    resp.refused(),
                    resp.escalate(),
                    resp.disclaimer(),
                    resp.latencyMs(),
                    false
            );
        } catch (Exception ex) {
            log.warn("AI service /explain unavailable: {}", ex.getMessage());
            return unavailableExplain();
        }
    }

    @Override
    public AsrOutcome transcribeAudio(
            byte[] audioBytes,
            String filename,
            String contentType,
            String languageHint
    ) {
        try {
            String safeName = (filename == null || filename.isBlank()) ? "utterance.webm" : filename;
            ByteArrayResource resource = new ByteArrayResource(audioBytes) {
                @Override
                public String getFilename() {
                    return safeName;
                }
            };
            MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
            parts.add("audio", resource);
            if (languageHint != null && !languageHint.isBlank()) {
                parts.add("language", languageHint);
            }
            AsrWireResponse resp = restClient.post()
                    .uri("/asr/transcribe")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(parts)
                    .retrieve()
                    .body(AsrWireResponse.class);
            if (resp == null) {
                return unavailableAsr(languageHint);
            }
            return new AsrOutcome(
                    resp.transcript() == null ? "" : resp.transcript(),
                    resp.language() == null ? (languageHint == null ? "en" : languageHint) : resp.language(),
                    resp.confidence(),
                    resp.lowConfidence(),
                    resp.vocabBoostApplied(),
                    resp.provider() == null ? "unknown" : resp.provider(),
                    resp.latencyMs(),
                    false
            );
        } catch (Exception ex) {
            log.warn("AI service /asr/transcribe unavailable: {}", ex.getMessage());
            return unavailableAsr(languageHint);
        }
    }

    private static AsrOutcome unavailableAsr(String languageHint) {
        return new AsrOutcome("", languageHint == null ? "en" : languageHint, 0.0, true, false, "unavailable", 0.0, true);
    }

    private static GuardOutcome unavailableGuard() {
        return new GuardOutcome(true, "IN_SCOPE", "", false, true);
    }

    private static ExtractOutcome unavailableExtract(String language) {
        return new ExtractOutcome(Map.of(), List.of(), Map.of(), language, "unavailable", 0.0, true);
    }

    private static RetrieveOutcome unavailableRetrieve() {
        return new RetrieveOutcome(List.of(), "unavailable", 0.0, true);
    }

    private static ExplainOutcome unavailableExplain() {
        return new ExplainOutcome(
                "I cannot confirm this requirement right now because the grounding service is unavailable. Please escalate to a human helper / DIC or check the official Udyam portal.",
                List.of(),
                List.of(),
                0.0,
                false,
                true,
                true,
                "",
                0.0,
                true
        );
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

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    private record RetrieveWireResponse(
            List<PassageDto> passages,
            String embeddingProvider,
            double latencyMs
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    private record ExplainWireResponse(
            String explanation,
            List<CitationDto> citations,
            List<String> unverifiedCitations,
            double citationCoverage,
            boolean grounded,
            boolean refused,
            boolean escalate,
            String disclaimer,
            double latencyMs
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    private record AsrWireResponse(
            String transcript,
            String language,
            double confidence,
            boolean lowConfidence,
            boolean vocabBoostApplied,
            String provider,
            double latencyMs
    ) {}
}
