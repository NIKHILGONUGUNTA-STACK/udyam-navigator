package in.udyamnavigator.core.rules;

import in.udyamnavigator.core.rules.RulesModels.*;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Loads the journey rule bundle from YAML files so journeys stay swappable without code changes.
 */
public final class RulesLoader {
    private RulesLoader() {}

    @SuppressWarnings("unchecked")
    private static Map<String, Object> readYaml(Path path) throws IOException {
        Yaml yaml = new Yaml();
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

        List<RequiredFactSpec> requiredFacts = new ArrayList<>();
        for (Map<String, Object> f : (List<Map<String, Object>>) udyam.getOrDefault("required_facts", List.of())) {
            List<String> vals = ((List<?>) f.getOrDefault("values", List.of()))
                    .stream().map(String::valueOf).toList();
            requiredFacts.add(new RequiredFactSpec(
                    String.valueOf(f.get("key")),
                    String.valueOf(f.get("type")),
                    vals,
                    String.valueOf(f.get("question_id")),
                    Boolean.TRUE.equals(f.get("confirm_always"))
            ));
        }

        Map<String, Object> th = (Map<String, Object>) udyam.get("thresholds");
        ThresholdsSpec thresholds = new ThresholdsSpec(
                parseBracket((Map<String, Object>) th.get("micro")),
                parseBracket((Map<String, Object>) th.get("small")),
                parseBracket((Map<String, Object>) th.get("medium")),
                new SourceRef(
                        String.valueOf(th.getOrDefault("source_id", "")),
                        String.valueOf(th.getOrDefault("source_title", "")),
                        String.valueOf(th.getOrDefault("source_url", "TODO-VERIFY")),
                        String.valueOf(th.getOrDefault("effective_date", "TODO-VERIFY"))
                )
        );

        List<PathwayRule> pathways = new ArrayList<>();
        for (Map<String, Object> p : (List<Map<String, Object>>) udyam.getOrDefault("pathways", List.of())) {
            pathways.add(new PathwayRule(
                    String.valueOf(p.get("id")),
                    String.valueOf(p.get("rule_id")),
                    String.valueOf(p.get("name")),
                    String.valueOf(p.get("when")),
                    String.valueOf(p.get("pathway_status")),
                    String.valueOf(p.get("summary")),
                    new SourceRef(
                            String.valueOf(p.getOrDefault("source_id", "")),
                            String.valueOf(p.getOrDefault("source_title", "")),
                            String.valueOf(p.getOrDefault("source_url", "TODO-VERIFY")),
                            String.valueOf(p.getOrDefault("effective_date", "TODO-VERIFY"))
                    )
            ));
        }

        List<RequirementRule> requirements = new ArrayList<>();
        for (Map<String, Object> r : (List<Map<String, Object>>) reqsDoc.getOrDefault("requirements", List.of())) {
            List<RequirementStatusRule> statusRules = new ArrayList<>();
            for (Map<String, Object> sr : (List<Map<String, Object>>) r.getOrDefault("status_rules", List.of())) {
                statusRules.add(new RequirementStatusRule(
                        String.valueOf(sr.get("rule_id")),
                        String.valueOf(sr.get("if")),
                        RequirementStatus.valueOf(String.valueOf(sr.get("status"))),
                        String.valueOf(sr.get("reason"))
                ));
            }
            requirements.add(new RequirementRule(
                    String.valueOf(r.get("id")),
                    String.valueOf(r.get("label")),
                    String.valueOf(r.get("checklist_category")),
                    String.valueOf(r.get("document_type")),
                    new SourceRef(
                            String.valueOf(r.getOrDefault("source_id", "")),
                            String.valueOf(r.getOrDefault("source_title", "")),
                            String.valueOf(r.getOrDefault("source_url", "TODO-VERIFY")),
                            String.valueOf(r.getOrDefault("effective_date", "TODO-VERIFY"))
                    ),
                    statusRules
            ));
        }

        List<EscalationRule> escalations = new ArrayList<>();
        for (Map<String, Object> e : (List<Map<String, Object>>) escDoc.getOrDefault("escalations", List.of())) {
            escalations.add(new EscalationRule(
                    String.valueOf(e.get("code")),
                    String.valueOf(e.get("trigger")),
                    String.valueOf(e.get("severity")),
                    String.valueOf(e.get("reason")),
                    String.valueOf(e.get("suggested_authority")),
                    String.valueOf(e.get("suggested_question"))
            ));
        }

        Map<String, Map<String, Object>> questions =
                (Map<String, Map<String, Object>>) qDoc.getOrDefault("questions", Map.of());

        return new RuleBundle(
                String.valueOf(udyam.get("journey_id")),
                String.valueOf(udyam.get("version")),
                String.valueOf(udyam.get("effective_date")),
                String.valueOf(udyam.get("disclaimer")),
                requiredFacts,
                thresholds,
                pathways,
                requirements,
                escalations,
                questions
        );
    }

    private static ThresholdBracket parseBracket(Map<String, Object> map) {
        return new ThresholdBracket(
                ((Number) map.get("investment_max_inr")).longValue(),
                ((Number) map.get("turnover_max_inr")).longValue()
        );
    }
}
