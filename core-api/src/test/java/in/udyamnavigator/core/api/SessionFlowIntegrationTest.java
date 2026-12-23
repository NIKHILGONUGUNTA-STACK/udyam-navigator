package in.udyamnavigator.core.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import in.udyamnavigator.core.client.AiServiceClient;
import in.udyamnavigator.core.rules.RulesModels.FactValue;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end Phase 2 integration tests using a plain fake AiServiceClient (no Mockito needed).
 * Covers session lifecycle, confirmation loop, T2 fact-change diff, T6 ambiguity, T10 conflict,
 * T11/T12 guard, profile import, identifier masking in audit, and 404 handling.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SessionFlowIntegrationTest {

    @TestConfiguration
    static class FakeAiConfig {
        @Bean
        @Primary
        AiServiceClient fakeAiServiceClient() {
            return new AiServiceClient() {
                @Override
                public GuardOutcome checkGuard(String text, String language) {
                    String lower = text.toLowerCase();
                    if (lower.contains("approved") || lower.contains("guaranteed")) {
                        return new GuardOutcome(false, "APPROVAL_CLAIM",
                                "No — this is a guidance draft only, not an approval.", true, false);
                    }
                    if (lower.contains("loan")) {
                        return new GuardOutcome(false, "OUT_OF_SCOPE",
                                "This tool covers only Udyam registration guidance.", true, false);
                    }
                    return new GuardOutcome(true, "IN_SCOPE", "", false, false);
                }

                @Override
                public ExtractOutcome extractFacts(String transcript, String language, String expectedFactKey) {
                    String lower = transcript.toLowerCase();
                    Map<String, FactValue> facts = new LinkedHashMap<>();
                    Map<String, Boolean> flags = new LinkedHashMap<>();
                    if (lower.contains("8 crore")) {
                        facts.put("turnover_inr", new FactValue(80_000_000L, "text", 0.9, false));
                    }
                    if (lower.contains("14 crore")) {
                        facts.put("turnover_inr", new FactValue(140_000_000L, "text", 0.92, false));
                    }
                    if (lower.contains("1 crore")) {
                        facts.put("investment_inr", new FactValue(10_000_000L, "text", 0.9, false));
                    }
                    if (lower.contains("5 crore")) {
                        facts.put("turnover_inr", new FactValue(50_000_000L, "text", 0.9, false));
                    }
                    if (lower.contains("count as equipment")) {
                        flags.put("ambiguity_equipment_inclusion", true);
                    }
                    return new ExtractOutcome(facts, List.of(), flags, language, "fake", 1.0, false);
                }

                @Override
                public RetrieveOutcome retrievePassages(String query, String sourceId, int topK) {
                    if (query.toLowerCase().contains("pan")) {
                        return new RetrieveOutcome(
                                List.of(new PassageDto(
                                        "SRC-TEST-PAN-p1-c0",
                                        "SRC-UDYAM-PORTAL-FAQ",
                                        "Synthetic Test FAQ Passage (not official regulation)",
                                        "https://udyamregistration.gov.in",
                                        "PAN test excerpt for grounding unit verification.",
                                        1,
                                        0.85,
                                        "VERIFIED"
                                )),
                                "fake",
                                1.0,
                                false
                        );
                    }
                    return new RetrieveOutcome(List.of(), "fake", 1.0, false);
                }

                @Override
                public ExplainOutcome explainRequirement(
                        String requirementId,
                        String status,
                        String reason,
                        String language,
                        List<PassageDto> passages
                ) {
                    if (passages == null || passages.isEmpty()) {
                        return new ExplainOutcome(
                                "I cannot confirm this requirement because no official supporting passage was retrieved.",
                                List.of(),
                                List.of(),
                                0.0,
                                false,
                                true,
                                true,
                                "MOCK",
                                1.0,
                                false
                        );
                    }
                    PassageDto p = passages.getFirst();
                    return new ExplainOutcome(
                            "Requirement " + requirementId + " is " + status + " [" + p.id() + "].",
                            List.of(new CitationDto(p.id(), p.title(), p.url(), p.page())),
                            List.of(),
                            1.0,
                            true,
                            false,
                            false,
                            "MOCK",
                            1.0,
                            false
                    );
                }

                @Override
                public AsrOutcome transcribeAudio(
                        byte[] audioBytes,
                        String filename,
                        String contentType,
                        String languageHint
                ) {
                    if (filename != null && filename.contains("low")) {
                        return new AsrOutcome("unclear mumbling", languageHint == null ? "te-en" : languageHint,
                                0.35, true, true, "fake", 5.0, false);
                    }
                    return new AsrOutcome("turnover 8 crore", languageHint == null ? "te-en" : languageHint,
                            0.91, false, true, "fake", 5.0, false);
                }
            };
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String importStandardMicro(long investmentInr, long turnoverInr) throws Exception {
        return importProfileWithExpectation(investmentInr, turnoverInr, "A", "MICRO");
    }

    private String importProfileWithExpectation(
            long investmentInr, long turnoverInr, String expectedPathway, String expectedCategory
    ) throws Exception {
        String body = """
                {
                  "language": "te-en",
                  "business_label": "Synthetic Garment Shop",
                  "facts": {
                    "existing_registration_status": {"value":"none","source":"manual","confidence":1.0,"confirmed":true},
                    "entity_type": {"value":"proprietorship","source":"manual","confidence":1.0,"confirmed":true},
                    "has_pan": {"value":"true","source":"manual","confidence":1.0,"confirmed":true},
                    "has_gstin": {"value":"true","source":"manual","confidence":1.0,"confirmed":true},
                    "activity_type": {"value":"manufacturing","source":"manual","confidence":1.0,"confirmed":true},
                    "investment_inr": {"value":%d,"source":"manual","confidence":1.0,"confirmed":true},
                    "turnover_inr": {"value":%d,"source":"manual","confidence":1.0,"confirmed":true},
                    "signatory_mobile_linked_to_aadhaar": {"value":"yes","source":"manual","confidence":1.0,"confirmed":true},
                    "is_informal": {"value":false,"source":"manual","confidence":1.0,"confirmed":true}
                  }
                }
                """.formatted(investmentInr, turnoverInr);
        MvcResult res = mockMvc.perform(post("/api/profiles/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.evaluation.pathway").value(expectedPathway))
                .andExpect(jsonPath("$.evaluation.category").value(expectedCategory))
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("session_id").asText();
    }

    @Test
    void createSessionUtteranceConfirmationAndMasking() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"language\":\"te-en\",\"business_label\":\"Synthetic Shop\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.workflow_state").value("STARTED"))
                .andExpect(jsonPath("$.next_question.fact_key").value("existing_registration_status"))
                .andReturn();
        String sessionId = objectMapper.readTree(created.getResponse().getContentAsString()).get("session_id").asText();

        // Submit utterance with a synthetic PAN-like token; confirm extracted amounts stay unconfirmed
        mockMvc.perform(post("/api/sessions/" + sessionId + "/utterances")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"turnover 8 crore, investment 1 crore, pan ABCDE1234F\",\"language\":\"te-en\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workflow_state").value("CONFIRMING"))
                .andExpect(jsonPath("$.facts.turnover_inr.value").value(80_000_000))
                .andExpect(jsonPath("$.facts.turnover_inr.confirmed").value(false))
                .andExpect(jsonPath("$.next_question.mode").value("confirm"))
                .andExpect(jsonPath("$.messages[1].text", not(containsString("ABCDE"))));

        // Confirm turnover read-back
        mockMvc.perform(put("/api/sessions/" + sessionId + "/facts/turnover_inr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":80000000,\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.facts.turnover_inr.confirmed").value(true));
    }

    @Test
    void t2_factChangeReEvaluatesAndRecordsAuditDiff() throws Exception {
        String sessionId = importStandardMicro(10_000_000L, 80_000_000L);

        mockMvc.perform(put("/api/sessions/" + sessionId + "/facts/turnover_inr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":140000000,\"source\":\"manual\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workflow_state").value("EVALUATED"))
                .andExpect(jsonPath("$.evaluation.category").value("SMALL"))
                .andExpect(jsonPath("$.last_diff[?(@.field=='category')].before").value(hasItem("MICRO")))
                .andExpect(jsonPath("$.last_diff[?(@.field=='category')].after").value(hasItem("SMALL")));

        mockMvc.perform(get("/api/sessions/" + sessionId + "/audit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].event_type").value("PROFILE_IMPORTED"))
                .andExpect(jsonPath("$[1].event_type").value("FACT_UPDATED"))
                .andExpect(jsonPath("$[1].facts_snapshot.turnover_inr.value").value(140000000));
    }

    @Test
    void t6_ambiguityFlagMarksEquipmentUnresolved() throws Exception {
        String sessionId = importStandardMicro(10_000_000L, 80_000_000L);

        mockMvc.perform(post("/api/sessions/" + sessionId + "/utterances")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Does this machine count as equipment?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.evaluation.requirements[?(@.id=='REQ-EQUIPMENT-CLASSIFICATION')].status")
                        .value(hasItem("UNRESOLVED")));
    }

    @Test
    void t10_voiceVsDocumentConflictTriggersEscalation() throws Exception {
        String sessionId = importStandardMicro(10_000_000L, 50_000_000L);

        mockMvc.perform(put("/api/sessions/" + sessionId + "/facts/turnover_inr")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":500000000,\"source\":\"doc\",\"confidence\":0.95,\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flags.fact_conflict").value(true))
                .andExpect(jsonPath("$.evaluation.escalations[?(@.code=='ESC-CONFLICT')]").exists());
    }

    @Test
    void t11_and_t12_guardBlocksOutOfScopeAndApprovalClaim() throws Exception {
        String sessionId = importStandardMicro(10_000_000L, 80_000_000L);

        mockMvc.perform(post("/api/sessions/" + sessionId + "/utterances")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Will my loan be approved?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guard_notice.allowed").value(false))
                .andExpect(jsonPath("$.guard_notice.escalate").value(true))
                .andExpect(jsonPath("$.evaluation.escalations[?(@.code=='ESC-OUT-OF-SCOPE')]").exists());
    }

    @Test
    void missingSessionReturns404Json() throws Exception {
        mockMvc.perform(get("/api/sessions/00000000-0000-0000-0000-000000000000"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void phase3_explainGroundedAndZeroEvidenceRefusal() throws Exception {
        String sessionId = importStandardMicro(10_000_000L, 80_000_000L);

        // Grounded path with retrieved passage -> transitions to EXPLAINED and cites source in audit
        mockMvc.perform(post("/api/sessions/" + sessionId + "/explain")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requirement_id\":\"REQ-PAN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workflow_state").value("EXPLAINED"))
                .andExpect(jsonPath("$.explanations[0].grounded").value(true))
                .andExpect(jsonPath("$.explanations[0].refused").value(false))
                .andExpect(jsonPath("$.explanations[0].citation_coverage").value(1.0))
                .andExpect(jsonPath("$.explanations[0].citations[0].passage_id").value("SRC-TEST-PAN-p1-c0"));

        // Zero-evidence path -> refuses & escalates honestly
        mockMvc.perform(post("/api/sessions/" + sessionId + "/explain")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requirement_id\":\"REQ-GSTIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.explanations[0].grounded").value(false))
                .andExpect(jsonPath("$.explanations[0].refused").value(true))
                .andExpect(jsonPath("$.explanations[0].escalate").value(true))
                .andExpect(jsonPath("$.explanations[0].citations", hasSize(0)));

        mockMvc.perform(get("/api/sessions/" + sessionId + "/audit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].event_type").value("REQUIREMENT_EXPLAINED"))
                .andExpect(jsonPath("$[1].sources[0]").value("SRC-TEST-PAN-p1-c0"))
                .andExpect(jsonPath("$[2].event_type").value("EXPLANATION_REFUSED"));
    }

    @Test
    void phase4_voiceLowConfidenceEscalatesAfterTwoRetriesAndHighConfidenceSucceeds() throws Exception {
        String sessionId = importStandardMicro(10_000_000L, 80_000_000L);
        MockMultipartFile lowClip = new MockMultipartFile(
                "audio", "low_clip.webm", "audio/webm", new byte[]{1, 2, 3, 4});

        // 1st low-confidence attempt -> retry prompt, ESC-LOW-ASR NOT fired yet
        mockMvc.perform(multipart("/api/sessions/" + sessionId + "/voice")
                        .file(lowClip)
                        .param("language", "te-en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flags.low_asr_failures").value(1))
                .andExpect(jsonPath("$.evaluation.escalations[?(@.code=='ESC-LOW-ASR')]").doesNotExist());

        // 2nd low-confidence attempt -> ESC-LOW-ASR MUST trigger
        mockMvc.perform(multipart("/api/sessions/" + sessionId + "/voice")
                        .file(lowClip)
                        .param("language", "te-en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flags.low_asr_failures").value(2))
                .andExpect(jsonPath("$.evaluation.escalations[?(@.code=='ESC-LOW-ASR')]").exists());

        // High-confidence voice turn succeeds and extracts turnover, clearing low_asr_failures
        MockMultipartFile goodClip = new MockMultipartFile(
                "audio", "good_clip.webm", "audio/webm", new byte[]{5, 6, 7, 8});
        mockMvc.perform(multipart("/api/sessions/" + sessionId + "/voice")
                        .file(goodClip)
                        .param("language", "te-en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.flags.low_asr_failures").doesNotExist())
                .andExpect(jsonPath("$.facts.turnover_inr.source").value("voice"));
    }

    @Test
    void phase5_checklistDraftEscalationAndDecisionPackJsonAndPdf() throws Exception {
        // Happy path: complete Pathway A micro enterprise -> MOCK_DRAFT + 10-section JSON & real PDF
        String okSession = importStandardMicro(10_000_000L, 80_000_000L);

        mockMvc.perform(get("/api/sessions/" + okSession + "/checklist"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pathway").value("A"))
                .andExpect(jsonPath("$.missing_count").value(0))
                .andExpect(jsonPath("$.present_count").value(greaterThanOrEqualTo(4)));

        mockMvc.perform(post("/api/sessions/" + okSession + "/draft"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("MOCK_DRAFT"))
                .andExpect(jsonPath("$.workflow_state").value("DRAFTED"))
                .andExpect(jsonPath("$.watermark").value(containsString("MOCK, NOT FILED")));

        mockMvc.perform(get("/api/sessions/" + okSession + "/pack.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cover.watermark").value(containsString("NOT AN APPROVAL")))
                .andExpect(jsonPath("$.confirmed_facts.turnover_inr.value").value(80_000_000))
                .andExpect(jsonPath("$.determination.pathway").value("A"))
                .andExpect(jsonPath("$.requirements", not(empty())))
                .andExpect(jsonPath("$.checklist.items", not(empty())))
                .andExpect(jsonPath("$.draft_or_escalation.kind").value("MOCK_DRAFT"))
                .andExpect(jsonPath("$.audit_summary.total_events").value(greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.disclaimer").value(containsString("does not file applications")));

        byte[] pdfBytes = mockMvc.perform(get("/api/sessions/" + okSession + "/pack.pdf"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition", containsString("udyam-decision-pack-")))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        String pdfHeader = new String(pdfBytes, 0, Math.min(5, pdfBytes.length), java.nio.charset.StandardCharsets.US_ASCII);
        org.junit.jupiter.api.Assertions.assertEquals("%PDF-", pdfHeader);
        org.junit.jupiter.api.Assertions.assertTrue(pdfBytes.length > 1000, "PDF looks unexpectedly tiny");

        // Escalation path: Pathway E (600 cr turnover) -> ESCALATION_NOTE, never MOCK_DRAFT
        String overSession = importProfileWithExpectation(10_000_000L, 6_000_000_000L, "E", "ABOVE_MEDIUM");
        mockMvc.perform(post("/api/sessions/" + overSession + "/draft"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("ESCALATION_NOTE"))
                .andExpect(jsonPath("$.workflow_state").value("ESCALATED"))
                .andExpect(jsonPath("$.escalations[?(@.code=='ESC-OUTSIDE-MSME')]").exists());
    }
}
