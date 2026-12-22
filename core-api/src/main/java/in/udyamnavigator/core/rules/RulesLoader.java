package in.udyamnavigator.core.rules;

import in.udyamnavigator.core.rules.RulesModels.*;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Loads and validates the journey rule bundle from YAML files so journeys stay swappable
 * and misconfigured bundles fail fast at startup.
 */
public final class RulesLoader {
    private RulesLoader() {}

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readYaml(Path path) throws IOException {
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException("Missing required rules file: " + path);
        }
        Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        try (InputStream in = Files.newInputStream(path)) {
            Object loaded = yaml.load(in);
            if (!(loaded instanceof Map<?, ?> map)) {
                throw new IllegalStateException("Expected YAML mapping in " + path);
            }
            return (Map<String, Object>) map;
        }
    }

    @SuppressWarnings("unchecked")
    public static RuleBundle loadFromDirectory(Path rulesDir) throws IOException {
        Map<String, Object> udyam = readYaml(rulesDir.resolve("udyam.yaml"));
        Map<String, Object> reqsDoc = readYaml(rulesDir.resolve("requirements.yaml"));
        Map<String, Object> escDoc = readYaml(rulesDir.resolve("escalations.yaml"));
        Map<String, Object> qDoc = readYaml(rulesDir.resolve("questions.yaml"));

        Map<String, Map<String, Object>> questions =
                (Map<String, Map<String, Object>>) qDoc.getOrDefault("questions", Map.of());

        List<RequiredFactSpec> requiredFacts = new ArrayList<>();
        for (Map<String, Object> f : requireList(udyam, "required_facts")) {
            List<String> vals = ((List<?>) f.getOrDefault("values", List.of()))
                    .stream().map(String::valueOf).toList();
            requiredFacts.add(new RequiredFactSpec(
                    requireString(f, "key", "required_facts"),
                    requireString(f, "type", "required_facts"),
                    List.copyOf(vals),
                    requireString(f, "question_id", "required_facts"),
                    Boolean.TRUE.equals(f.get("confirm_always"))
            ));
        }

        Map<String, Object> th = requireMap(udyam, "thresholds");
        ThresholdsSpec thresholds = new ThresholdsSpec(
                parseBracket(requireMap(th, "micro")),
                parseBracket(requireMap(th, "small")),
                parseBracket(requireMap(th, "medium")),
                new SourceRef(
                        String.valueOf(th.getOrDefault("source_id", "")),
                        requireString(th, "source_title", "thresholds"),
                        requireString(th, "source_url", "thresholds"),
                        requireString(th, "effective_date", "thresholds")
                )
        );

        List<PathwayRule> pathways = new ArrayList<>();
        for (Map<String, Object> p : requireList(udyam, "pathways")) {
            pathways.add(new PathwayRule(
                    requireString(p, "id", "pathways"),
                    requireString(p, "rule_id", "pathways"),
                    requireString(p, "name", "pathways"),
                    requireString(p, "when", "pathways"),
                    requireString(p, "pathway_status", "pathways"),
                    requireString(p, "summary", "pathways"),
                    new SourceRef(
                            String.valueOf(p.getOrDefault("source_id", "")),
                            requireString(p, "source_title", "pathways"),
                            requireString(p, "source_url", "pathways"),
                            requireString(p, "effective_date", "pathways")
                    )
            ));
        }

        List<RequirementRule> requirements = new ArrayList<>();
        for (Map<String, Object> r : requireList(reqsDoc, "requirements")) {
            List<RequirementStatusRule> statusRules = new ArrayList<>();
            for (Map<String, Object> sr : requireList(r, "status_rules")) {
                statusRules.add(new RequirementStatusRule(
                        requireString(sr, "rule_id", "status_rules"),
                        requireString(sr, "if", "status_rules"),
                        RequirementStatus.valueOf(requireString(sr, "status", "status_rules")),
                        requireString(sr, "reason", "status_rules")
                ));
            }
            requirements.add(new RequirementRule(
                    requireString(r, "id", "requirements"),
                    requireString(r, "label", "requirements"),
                    requireString(r, "checklist_category", "requirements"),
                    requireString(r, "document_type", "requirements"),
                    new SourceRef(
                            String.valueOf(r.getOrDefault("source_id", "")),
                            requireString(r, "source_title", "requirements"),
                            requireString(r, "source_url", "requirements"),
                            requireString(r, "effective_date", "requirements")
                    ),
                    List.copyOf(statusRules)
            ));
        }

        List<EscalationRule> escalations = new ArrayList<>();
        for (Map<String, Object> e : requireList(escDoc, "escalations")) {
            escalations.add(new EscalationRule(
                    requireString(e, "code", "escalations"),
                    requireString(e, "trigger", "escalations"),
                    requireString(e, "severity", "escalations"),
                    requireString(e, "reason", "escalations"),
                    requireString(e, "suggested_authority", "escalations"),
                    requireString(e, "suggested_question", "escalations")
            ));
        }

        RuleBundle bundle = new RuleBundle(
                requireString(udyam, "journey_id", "udyam.yaml"),
                requireString(udyam, "version", "udyam.yaml"),
                requireString(udyam, "effective_date", "udyam.yaml"),
                requireString(udyam, "disclaimer", "udyam.yaml"),
                List.copyOf(requiredFacts),
                thresholds,
                List.copyOf(pathways),
                List.copyOf(requirements),
                List.copyOf(escalations),
                Collections.unmodifiableMap(new LinkedHashMap<>(questions))
        );
        validate(bundle);
        return bundle;
    }

    public static void validate(RuleBundle bundle) {
        if (!bundle.disclaimer().contains("MOCK") || !bundle.disclaimer().contains("does not file")) {
            throw new IllegalStateException("Rule bundle disclaimer must state guidance-only and MOCK notice.");
        }
        if (bundle.requiredFacts().isEmpty()) {
            throw new IllegalStateException("Rule bundle must define at least one required fact.");
        }
        if (bundle.pathways().isEmpty()) {
            throw new IllegalStateException("Rule bundle must define at least one pathway.");
        }

        // Verify strictly increasing positive MSME brackets.
        ThresholdBracket mi = bundle.thresholds().micro();
        ThresholdBracket sm = bundle.thresholds().small();
        ThresholdBracket md = bundle.thresholds().medium();
        if (mi.investmentMaxInr() <= 0 || mi.investmentMaxInr() >= sm.investmentMaxInr()
                || sm.investmentMaxInr() >= md.investmentMaxInr()) {
            throw new IllegalStateException("Investment thresholds must be strictly increasing and positive.");
        }
        if (mi.turnoverMaxInr() <= 0 || mi.turnoverMaxInr() >= sm.turnoverMaxInr()
                || sm.turnoverMaxInr() >= md.turnoverMaxInr()) {
            throw new IllegalStateException("Turnover thresholds must be strictly increasing and positive.");
        }

        Set<String> factKeys = new HashSet<>();
        for (RequiredFactSpec f : bundle.requiredFacts()) {
            if (!factKeys.add(f.key())) {
                throw new IllegalStateException("Duplicate required_fact key: " + f.key());
            }
            if (!bundle.questions().containsKey(f.questionId())) {
                throw new IllegalStateException("Missing question_id in questions.yaml: " + f.questionId());
            }
        }

        Set<String> pathwayIds = new HashSet<>();
        for (PathwayRule p : bundle.pathways()) {
            if (!pathwayIds.add(p.id())) {
                throw new IllegalStateException("Duplicate pathway id: " + p.id());
            }
            RuleExpressionEvaluator.validateSyntax(p.when());
        }

        Set<String> reqIds = new HashSet<>();
        for (RequirementRule r : bundle.requirements()) {
            if (!reqIds.add(r.id())) {
                throw new IllegalStateException("Duplicate requirement id: " + r.id());
            }
            for (RequirementStatusRule sr : r.statusRules()) {
                RuleExpressionEvaluator.validateSyntax(sr.condition());
            }
        }

        Set<String> escCodes = new HashSet<>();
        for (EscalationRule e : bundle.escalations()) {
            if (!escCodes.add(e.code())) {
                throw new IllegalStateException("Duplicate escalation code: " + e.code());
            }
            RuleExpressionEvaluator.validateSyntax(e.trigger());
        }
    }

    private static ThresholdBracket parseBracket(Map<String, Object> map) {
        return new ThresholdBracket(
                ((Number) Objects.requireNonNull(map.get("investment_max_inr"), "investment_max_inr")).longValue(),
                ((Number) Objects.requireNonNull(map.get("turnover_max_inr"), "turnover_max_inr")).longValue()
        );
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> requireMap(Map<String, Object> parent, String key) {
        Object val = parent.get(key);
        if (!(val instanceof Map<?, ?> m)) {
            throw new IllegalStateException("Missing or invalid YAML mapping for key: " + key);
        }
        return (Map<String, Object>) m;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> requireList(Map<String, Object> parent, String key) {
        Object val = parent.get(key);
        if (!(val instanceof List<?> list)) {
            throw new IllegalStateException("Missing or invalid YAML list for key: " + key);
        }
        return (List<Map<String, Object>>) list;
    }

    private static String requireString(Map<String, Object> parent, String key, String section) {
        Object val = parent.get(key);
        if (val == null || String.valueOf(val).isBlank()) {
            throw new IllegalStateException("Missing or blank field '" + key + "' in " + section);
        }
        return String.valueOf(val);
    }
}
