package in.udyamnavigator.core.rules;

import in.udyamnavigator.core.rules.RulesModels.*;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Test-first specification for the deterministic rules engine (docs/build-brief.md Section 9).
 * Any rule change without updating these tests is a bug (Section 0 Rule 5).
 */
class RulesEngineTest {
    private static final long CR = 10_000_000L;
    private static RuleBundle bundle;
    private static RulesEngine engine;

    @BeforeAll
    static void loadRules() throws IOException {
        bundle = RulesLoader.loadFromDirectory(Path.of("../rules"));
        engine = new RulesEngine(bundle);
    }

    private static FactValue confirmed(Object value) {
        return new FactValue(value, "manual", 1.0, true);
    }

    private static Map<String, FactValue> baseFacts() {
        Map<String, FactValue> facts = new HashMap<>();
        facts.put("existing_registration_status", confirmed("none"));
        facts.put("entity_type", confirmed("proprietorship"));
        facts.put("has_pan", confirmed("true"));
        facts.put("has_gstin", confirmed("true"));
        facts.put("activity_type", confirmed("manufacturing"));
        facts.put("investment_inr", confirmed(8_000_000L));   // 0.8 cr
        facts.put("turnover_inr", confirmed(60_000_000L));    // 6 cr
        facts.put("signatory_mobile_linked_to_aadhaar", confirmed("yes"));
        facts.put("is_informal", confirmed(false));
        return facts;
    }

    private static RequirementResult req(EvaluationResult res, String id) {
        return res.requirements().stream()
                .filter(r -> r.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing requirement " + id));
    }

    @Test
    @DisplayName("T1: Standard micro -> Pathway A, MICRO")
    void t1_standardMicro() {
        EvaluationResult res = engine.evaluate(baseFacts(), Map.of());
        assertEquals("EVALUATED", res.status());
        assertEquals("A", res.pathway());
        assertEquals("MICRO", res.category());
        assertEquals("MICRO", res.categoryBasis().byInvestment());
        assertEquals("MICRO", res.categoryBasis().byTurnover());
        assertEquals(RequirementStatus.APPLICABLE, req(res, "REQ-PAN").status());
        assertTrue(res.disclaimer().contains("MOCK"));
    }

    @Test
    @DisplayName("T2: Fact change (turnover 8 cr -> 14 cr) changes MICRO -> SMALL")
    void t2_factChangeMicroToSmall() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("investment_inr", confirmed(1 * CR));
        facts.put("turnover_inr", confirmed(8 * CR));
        EvaluationResult first = engine.evaluate(facts, Map.of());
        assertEquals("A", first.pathway());
        assertEquals("MICRO", first.category());

        facts.put("turnover_inr", confirmed(14 * CR));
        EvaluationResult second = engine.evaluate(facts, Map.of());
        assertEquals("A", second.pathway());
        assertEquals("SMALL", second.category());
        assertNotEquals(first.category(), second.category());
    }

    @Test
    @DisplayName("T3: Composite rule (investment 2 cr MICRO, turnover 40 cr SMALL) -> SMALL")
    void t3_compositeRuleTurnoverDecides() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("investment_inr", confirmed(2 * CR));
        facts.put("turnover_inr", confirmed(40 * CR));
        EvaluationResult res = engine.evaluate(facts, Map.of());
        assertEquals("SMALL", res.category());
        assertEquals("MICRO", res.categoryBasis().byInvestment());
        assertEquals("SMALL", res.categoryBasis().byTurnover());
    }

    @Test
    @DisplayName("T4: Threshold edge (turnover exactly 10 cr -> MICRO; 10.01 cr -> SMALL)")
    void t4_thresholdEdge() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("turnover_inr", confirmed(10 * CR));
        assertEquals("MICRO", engine.evaluate(facts, Map.of()).category());

        facts.put("turnover_inr", confirmed(100_100_000L)); // 10.01 cr
        assertEquals("SMALL", engine.evaluate(facts, Map.of()).category());
    }

    @Test
    @DisplayName("T5: Missing info (PAN not available) -> REQ-PAN UNRESOLVED")
    void t5_missingPan() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("has_pan", confirmed("false"));
        EvaluationResult res = engine.evaluate(facts, Map.of());
        assertEquals(RequirementStatus.UNRESOLVED, req(res, "REQ-PAN").status());
    }

    @Test
    @DisplayName("T5b: Unconfirmed required fact returns NEED_FACTS with next question")
    void t5b_unconfirmedFactReturnsNeedFacts() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("turnover_inr", new FactValue(8 * CR, "voice", 0.9, false));
        EvaluationResult res = engine.evaluate(facts, Map.of());
        assertEquals("NEED_FACTS", res.status());
        assertFalse(res.missing().isEmpty());
        assertEquals("turnover_inr", res.missing().getFirst().key());
        assertEquals("Q-TURNOVER", res.missing().getFirst().questionId());
    }

    @Test
    @DisplayName("T6: Ambiguous equipment inclusion -> REQ-EQUIPMENT-CLASSIFICATION UNRESOLVED with source")
    void t6_ambiguousEquipment() {
        EvaluationResult res = engine.evaluate(
                baseFacts(),
                Map.of("ambiguity_equipment_inclusion", true)
        );
        RequirementResult equip = req(res, "REQ-EQUIPMENT-CLASSIFICATION");
        assertEquals(RequirementStatus.UNRESOLVED, equip.status());
        assertNotNull(equip.source());
        assertFalse(equip.source().url().isBlank());
    }

    @Test
    @DisplayName("T7: Not met (turnover 600 cr) -> Pathway E, NOT_MET, escalated")
    void t7_outsideMsmeFold() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("turnover_inr", confirmed(600 * CR));
        EvaluationResult res = engine.evaluate(facts, Map.of());
        assertEquals("E", res.pathway());
        assertEquals("NOT_MET", res.pathwayStatus());
        assertTrue(res.escalations().stream().anyMatch(e -> e.code().equals("ESC-OUTSIDE-MSME")));
    }

    @Test
    @DisplayName("T8: Duplicate PAN already registered -> Pathway C, ESC-DUP-PAN")
    void t8_duplicateUdyam() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("existing_registration_status", confirmed("udyam"));
        EvaluationResult res = engine.evaluate(facts, Map.of("identifier_mismatch", true));
        assertEquals("C", res.pathway());
        assertEquals(RequirementStatus.APPLICABLE, req(res, "REQ-EXISTING-UDYAM-RETRIEVE").status());
        assertTrue(res.escalations().stream().anyMatch(e -> e.code().equals("ESC-DUP-PAN")));
        assertTrue(res.escalations().stream().anyMatch(e -> e.code().equals("ESC-ID-MISMATCH")));
    }

    @Test
    @DisplayName("T9: Legacy UAM holder -> Pathway D")
    void t9_legacyUam() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("existing_registration_status", confirmed("uam"));
        EvaluationResult res = engine.evaluate(facts, Map.of());
        assertEquals("D", res.pathway());
        assertEquals(RequirementStatus.CONDITIONAL, req(res, "REQ-UAM-MIGRATION").status());
        assertTrue(res.escalations().stream().anyMatch(e -> e.code().equals("ESC-LEGACY-VERIFY")));
    }

    @Test
    @DisplayName("T10: Conflict flag triggers ESC-CONFLICT escalation")
    void t10_conflictEscalation() {
        EvaluationResult res = engine.evaluate(baseFacts(), Map.of("fact_conflict", true));
        assertTrue(res.escalations().stream().anyMatch(e -> e.code().equals("ESC-CONFLICT")));
    }

    @Test
    @DisplayName("T11/T12: Out-of-scope flag triggers ESC-OUT-OF-SCOPE escalation")
    void t11_outOfScopeEscalation() {
        EvaluationResult res = engine.evaluate(baseFacts(), Map.of("out_of_scope_query", true));
        assertTrue(res.escalations().stream().anyMatch(e -> e.code().equals("ESC-OUT-OF-SCOPE")));
    }

    @Test
    @DisplayName("Pathway B (UAP): informal micro enterprise without PAN/GSTIN -> CONDITIONAL")
    void pathwayB_informalMicro() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("is_informal", confirmed(true));
        facts.put("has_pan", confirmed("false"));
        facts.put("has_gstin", confirmed("false"));
        EvaluationResult res = engine.evaluate(facts, Map.of());
        assertEquals("B", res.pathway());
        assertEquals("CONDITIONAL", res.pathwayStatus());
        assertEquals(RequirementStatus.CONDITIONAL, req(res, "REQ-PAN").status());
    }

    @Test
    @DisplayName("Engine executes in well under 100 ms (Section 3.1 F5)")
    void performanceUnder100ms() {
        Map<String, FactValue> facts = baseFacts();
        long startNs = System.nanoTime();
        for (int i = 0; i < 1000; i++) {
            engine.evaluate(facts, Map.of());
        }
        double avgMs = (System.nanoTime() - startNs) / 1_000_000.0 / 1000.0;
        assertTrue(avgMs < 10.0, "Expected average <10 ms per eval but took " + avgMs + " ms");
    }

    @Test
    @DisplayName("All classification boundaries (investment & turnover, exact vs +1 rupee)")
    void allClassificationBoundaries() {
        Map<String, FactValue> facts = baseFacts();
        // Investment boundaries with micro turnover
        facts.put("turnover_inr", confirmed(1 * CR));
        facts.put("investment_inr", confirmed(25_000_000L));
        assertEquals("MICRO", engine.evaluate(facts, Map.of()).category());
        facts.put("investment_inr", confirmed(25_000_001L));
        assertEquals("SMALL", engine.evaluate(facts, Map.of()).category());
        facts.put("investment_inr", confirmed(250_000_000L));
        assertEquals("SMALL", engine.evaluate(facts, Map.of()).category());
        facts.put("investment_inr", confirmed(250_000_001L));
        assertEquals("MEDIUM", engine.evaluate(facts, Map.of()).category());
        facts.put("investment_inr", confirmed(1_250_000_000L));
        assertEquals("MEDIUM", engine.evaluate(facts, Map.of()).category());
        facts.put("investment_inr", confirmed(1_250_000_001L));
        EvaluationResult invOver = engine.evaluate(facts, Map.of());
        assertEquals("E", invOver.pathway());
        assertEquals("NOT_MET", invOver.pathwayStatus());

        // Turnover boundaries with micro investment
        facts.put("investment_inr", confirmed(1 * CR));
        facts.put("turnover_inr", confirmed(100_000_000L));
        assertEquals("MICRO", engine.evaluate(facts, Map.of()).category());
        facts.put("turnover_inr", confirmed(100_000_001L));
        assertEquals("SMALL", engine.evaluate(facts, Map.of()).category());
        facts.put("turnover_inr", confirmed(1_000_000_000L));
        assertEquals("SMALL", engine.evaluate(facts, Map.of()).category());
        facts.put("turnover_inr", confirmed(1_000_000_001L));
        assertEquals("MEDIUM", engine.evaluate(facts, Map.of()).category());
        facts.put("turnover_inr", confirmed(5_000_000_000L));
        assertEquals("MEDIUM", engine.evaluate(facts, Map.of()).category());
        facts.put("turnover_inr", confirmed(5_000_000_001L));
        assertEquals("E", engine.evaluate(facts, Map.of()).pathway());
    }

    @Test
    @DisplayName("Fail safe: unknown existing_registration_status never routes to Pathway A")
    void unknownExistingRegistrationHaltsFailSafe() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("existing_registration_status", confirmed("unknown"));
        EvaluationResult res = engine.evaluate(facts, Map.of());
        assertEquals("UNRESOLVED", res.status());
        assertNull(res.pathway());
        assertEquals("UNRESOLVED", res.pathwayStatus());
        assertTrue(res.escalations().stream().anyMatch(e -> e.code().equals("ESC-UNKNOWN-REG")));
    }

    @Test
    @DisplayName("Fail safe: negative, NaN, Infinity, non-numeric, and invalid enum values rejected")
    void invalidInputsFailSafe() {
        for (Object badNumber : new Object[]{-1L, Double.NaN, Double.POSITIVE_INFINITY, "abc"}) {
            Map<String, FactValue> facts = baseFacts();
            facts.put("turnover_inr", confirmed(badNumber));
            EvaluationResult res = engine.evaluate(facts, Map.of());
            assertEquals("NEED_FACTS", res.status(), "Failed for value: " + badNumber);
            assertEquals("invalid_fact", res.missing().getFirst().type());
            assertEquals("turnover_inr", res.missing().getFirst().key());
        }

        Map<String, FactValue> badEnum = baseFacts();
        badEnum.put("activity_type", confirmed("manufactring"));
        EvaluationResult enumRes = engine.evaluate(badEnum, Map.of());
        assertEquals("NEED_FACTS", enumRes.status());
        assertEquals("invalid_fact", enumRes.missing().getFirst().type());
        assertEquals("activity_type", enumRes.missing().getFirst().key());
    }

    @Test
    @DisplayName("Null facts and null flags do not throw NullPointerException")
    void nullSafety() {
        EvaluationResult res = engine.evaluate(null, null);
        assertEquals("NEED_FACTS", res.status());
        assertFalse(res.missing().isEmpty());
    }

    @Test
    @DisplayName("Decision order: legacy EM-II/UAM takes precedence over Pathway E (Section 4.2)")
    void decisionOrderLegacyBeforeOutsideFold() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("existing_registration_status", confirmed("em2"));
        facts.put("turnover_inr", confirmed(600 * CR));
        EvaluationResult res = engine.evaluate(facts, Map.of());
        assertEquals("D", res.pathway());
        assertEquals(RequirementStatus.CONDITIONAL, req(res, "REQ-UAM-MIGRATION").status());
    }

    @Test
    @DisplayName("Informal SMALL enterprise without PAN/GSTIN stays Pathway A (not B) with PAN UNRESOLVED")
    void informalSmallNotRoutedToUap() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("is_informal", confirmed(true));
        facts.put("has_pan", confirmed("false"));
        facts.put("has_gstin", confirmed("false"));
        facts.put("turnover_inr", confirmed(14 * CR));
        EvaluationResult res = engine.evaluate(facts, Map.of());
        assertEquals("A", res.pathway());
        assertEquals("SMALL", res.category());
        assertEquals(RequirementStatus.UNRESOLVED, req(res, "REQ-PAN").status());
    }

    @Test
    @DisplayName("Trading activity is CONDITIONAL and non-linked Aadhaar mobile is UNRESOLVED")
    void tradingAndNoAadhaarMobileStatuses() {
        Map<String, FactValue> facts = baseFacts();
        facts.put("activity_type", confirmed("trading"));
        facts.put("signatory_mobile_linked_to_aadhaar", confirmed("no"));
        EvaluationResult res = engine.evaluate(facts, Map.of());
        assertEquals(RequirementStatus.CONDITIONAL, req(res, "REQ-ACTIVITY-NIC").status());
        assertEquals(RequirementStatus.UNRESOLVED, req(res, "REQ-AADHAAR-MOBILE").status());
    }

    @Test
    @DisplayName("Retry-count escalation triggers fire at >= 2 only")
    void retryCountEscalations() {
        EvaluationResult one = engine.evaluate(
                baseFacts(),
                Map.of("ambiguity_unresolved_attempts", 1, "low_asr_failures", 1)
        );
        assertTrue(one.escalations().stream().noneMatch(e -> e.code().equals("ESC-AMBIGUITY")));
        assertTrue(one.escalations().stream().noneMatch(e -> e.code().equals("ESC-LOW-ASR")));

        EvaluationResult two = engine.evaluate(
                baseFacts(),
                Map.of("ambiguity_unresolved_attempts", 2, "low_asr_failures", 2)
        );
        assertTrue(two.escalations().stream().anyMatch(e -> e.code().equals("ESC-AMBIGUITY")));
        assertTrue(two.escalations().stream().anyMatch(e -> e.code().equals("ESC-LOW-ASR")));
    }

    @Test
    @DisplayName("Unverified TODO-VERIFY sources are surfaced transparently and output lists are immutable")
    void unverifiedSourcesAndImmutability() {
        EvaluationResult res = engine.evaluate(baseFacts(), Map.of());
        assertTrue(res.hasUnverifiedSources());
        assertFalse(res.unverifiedSources().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> res.requirements().clear());
        assertThrows(UnsupportedOperationException.class, () -> res.ruleTrace().clear());
    }
}
