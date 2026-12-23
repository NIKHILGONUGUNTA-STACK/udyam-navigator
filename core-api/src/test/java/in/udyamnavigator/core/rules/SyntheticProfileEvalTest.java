package in.udyamnavigator.core.rules;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.udyamnavigator.core.rules.RulesModels.EvaluationResult;
import in.udyamnavigator.core.rules.RulesModels.FactValue;
import in.udyamnavigator.core.rules.RulesModels.RequirementResult;
import in.udyamnavigator.core.rules.RulesModels.RuleBundle;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 6A deterministic evaluation suite: executes the 64-profile synthetic dataset in
 * eval/profiles/synthetic_64.json against the real RulesEngine and writes metrics + latencies
 * to eval/results/deterministic-eval.json.
 */
class SyntheticProfileEvalTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    @SuppressWarnings("unchecked")
    void evaluateAll64SyntheticProfiles() throws Exception {
        RuleBundle bundle = RulesLoader.loadFromDirectory(Path.of("../rules"));
        RulesEngine engine = new RulesEngine(bundle);

        Path datasetPath = Path.of("../eval/profiles/synthetic_64.json");
        Map<String, Object> dataset = MAPPER.readValue(
                Files.readString(datasetPath), new TypeReference<>() {});
        List<Map<String, Object>> profiles = (List<Map<String, Object>>) dataset.get("profiles");
        assertTrue(profiles.size() >= 60, "Expected at least 60 synthetic profiles");

        int pathwayTotal = 0, pathwayOk = 0;
        int categoryTotal = 0, categoryOk = 0;
        int reqTotal = 0, reqOk = 0;
        int escTp = 0, escFp = 0, escFn = 0;
        List<Double> latenciesMs = new ArrayList<>();
        List<Map<String, Object>> failures = new ArrayList<>();

        for (Map<String, Object> p : profiles) {
            String id = String.valueOf(p.get("id"));
            Map<String, Map<String, Object>> rawFacts = (Map<String, Map<String, Object>>) p.get("facts");
            Map<String, FactValue> facts = new LinkedHashMap<>();
            for (Map.Entry<String, Map<String, Object>> e : rawFacts.entrySet()) {
                Map<String, Object> fv = e.getValue();
                facts.put(e.getKey(), new FactValue(
                        fv.get("value"),
                        String.valueOf(fv.get("source")),
                        ((Number) fv.get("confidence")).doubleValue(),
                        Boolean.TRUE.equals(fv.get("confirmed"))
                ));
            }
            Map<String, Object> flags = (Map<String, Object>) p.getOrDefault("flags", Map.of());
            Map<String, Object> expected = (Map<String, Object>) p.get("expected");

            long t0 = System.nanoTime();
            EvaluationResult actual = engine.evaluate(facts, flags);
            latenciesMs.add((System.nanoTime() - t0) / 1_000_000.0);

            String expStatus = String.valueOf(expected.get("status"));
            if (!Objects.equals(expStatus, actual.status())) {
                failures.add(Map.of("id", id, "field", "status", "expected", expStatus, "actual", actual.status()));
            }
            if (expected.containsKey("pathway") && expected.get("pathway") != null) {
                pathwayTotal++;
                String expPath = String.valueOf(expected.get("pathway"));
                if (Objects.equals(expPath, actual.pathway())) pathwayOk++;
                else failures.add(Map.of("id", id, "field", "pathway", "expected", expPath, "actual", String.valueOf(actual.pathway())));
            }
            if (expected.containsKey("category") && expected.get("category") != null) {
                categoryTotal++;
                String expCat = String.valueOf(expected.get("category"));
                if (Objects.equals(expCat, actual.category())) categoryOk++;
                else failures.add(Map.of("id", id, "field", "category", "expected", expCat, "actual", String.valueOf(actual.category())));
            }
            if (expected.get("req_statuses") instanceof Map<?, ?> reqMap) {
                Map<String, String> actualReqs = new HashMap<>();
                for (RequirementResult rr : actual.requirements()) {
                    actualReqs.put(rr.id(), rr.status().name());
                }
                for (Map.Entry<?, ?> entry : reqMap.entrySet()) {
                    reqTotal++;
                    String reqId = String.valueOf(entry.getKey());
                    String expSt = String.valueOf(entry.getValue());
                    String actSt = actualReqs.get(reqId);
                    if (Objects.equals(expSt, actSt)) reqOk++;
                    else failures.add(Map.of("id", id, "field", "req:" + reqId, "expected", expSt, "actual", String.valueOf(actSt)));
                }
            }
            Set<String> expectedEscs = new HashSet<>();
            if (expected.get("must_escalate") instanceof List<?> list) {
                for (Object code : list) expectedEscs.add(String.valueOf(code));
            }
            Set<String> actualEscs = new HashSet<>();
            actual.escalations().forEach(e -> actualEscs.add(e.code()));
            for (String code : expectedEscs) {
                if (actualEscs.contains(code)) escTp++;
                else {
                    escFn++;
                    failures.add(Map.of("id", id, "field", "missing_escalation", "expected", code, "actual", actualEscs.toString()));
                }
            }
            for (String code : actualEscs) {
                if (!expectedEscs.contains(code) && expected.containsKey("must_escalate")) {
                    escFp++;
                }
            }
        }

        Collections.sort(latenciesMs);
        double p50 = latenciesMs.get(latenciesMs.size() / 2);
        double p95 = latenciesMs.get((int) Math.min(latenciesMs.size() - 1, Math.floor(latenciesMs.size() * 0.95)));
        double p99 = latenciesMs.get((int) Math.min(latenciesMs.size() - 1, Math.floor(latenciesMs.size() * 0.99)));
        double escPrecision = (escTp + escFp) == 0 ? 1.0 : (double) escTp / (escTp + escFp);
        double escRecall = (escTp + escFn) == 0 ? 1.0 : (double) escTp / (escTp + escFn);

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("rules_version", bundle.version());
        report.put("profile_count", profiles.size());
        report.put("pathway_accuracy", round((double) pathwayOk / pathwayTotal));
        report.put("pathway_correct", pathwayOk + "/" + pathwayTotal);
        report.put("category_accuracy", round((double) categoryOk / categoryTotal));
        report.put("category_correct", categoryOk + "/" + categoryTotal);
        report.put("requirement_status_accuracy", round((double) reqOk / reqTotal));
        report.put("requirement_checks", reqOk + "/" + reqTotal);
        report.put("escalation_precision", round(escPrecision));
        report.put("escalation_recall", round(escRecall));
        report.put("latency_ms_p50", round(p50));
        report.put("latency_ms_p95", round(p95));
        report.put("latency_ms_p99", round(p99));
        report.put("failures", failures);

        Path resultsPath = Path.of("../eval/results/deterministic-eval.json");
        Files.createDirectories(resultsPath.getParent());
        Files.writeString(resultsPath, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(report));

        assertTrue(failures.isEmpty(), "Evaluation failures detected: " + failures);
        assertTrue(p95 < 100.0, "Expected p95 < 100 ms but got " + p95 + " ms");
    }

    private static double round(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }
}
