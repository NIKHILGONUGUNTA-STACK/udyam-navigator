package in.udyamnavigator.core.service;

import in.udyamnavigator.core.api.ApiModels.NextQuestionDto;
import in.udyamnavigator.core.rules.RulesModels.FactValue;
import in.udyamnavigator.core.rules.RulesModels.RequiredFactSpec;
import in.udyamnavigator.core.rules.RulesModels.RuleBundle;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * Serves one-at-a-time localized prompts and numeric read-back confirmation prompts
 * strictly from rules/questions.yaml (zero hardcoded regulatory questions in code).
 */
@Service
public class QuestionBankService {
    private static final BigDecimal CRORE = BigDecimal.valueOf(10_000_000L);
    private final RuleBundle bundle;

    public QuestionBankService(RuleBundle bundle) {
        this.bundle = bundle;
    }

    public String normalizeLanguage(String raw) {
        if (raw == null || raw.isBlank()) {
            return "en";
        }
        String lower = raw.trim().toLowerCase();
        if (lower.startsWith("hi")) return "hi";
        if (lower.startsWith("te")) return "te";
        return "en";
    }

    public NextQuestionDto selectNextQuestion(Map<String, FactValue> facts, Map<String, Object> flags, String lang) {
        String baseLang = normalizeLanguage(lang);

        // Priority 1: If any captured required fact is unconfirmed, read it back for confirmation first.
        for (RequiredFactSpec spec : bundle.requiredFacts()) {
            FactValue fv = facts.get(spec.key());
            if (fv != null && fv.value() != null && !fv.confirmed()) {
                return buildConfirmPrompt(spec, fv, baseLang);
            }
        }

        // Priority 2: If an equipment classification ambiguity flag is active, ask the targeted question.
        if (Boolean.TRUE.equals(flags.get("ambiguity_equipment_inclusion"))) {
            String prompt = lookupPrompt("Q-EQUIPMENT-AMBIGUITY", baseLang);
            if (prompt != null) {
                return new NextQuestionDto("Q-EQUIPMENT-AMBIGUITY", "ambiguity_equipment_inclusion", "ask", baseLang, prompt, null);
            }
        }

        // Priority 3: Ask the next missing required fact in YAML order.
        for (RequiredFactSpec spec : bundle.requiredFacts()) {
            FactValue fv = facts.get(spec.key());
            if (fv == null || fv.value() == null) {
                String prompt = lookupPrompt(spec.questionId(), baseLang);
                if (prompt == null) {
                    prompt = "Please provide value for " + spec.key() + ".";
                }
                return new NextQuestionDto(spec.questionId(), spec.key(), "ask", baseLang, prompt, null);
            }
        }

        // Priority 4: Unknown existing registration status must be clarified before recommending Pathway A.
        FactValue existing = facts.get("existing_registration_status");
        if (existing != null && "unknown".equalsIgnoreCase(String.valueOf(existing.value()))) {
            return new NextQuestionDto(
                    "Q-EXISTING-REG",
                    "existing_registration_status",
                    "ask",
                    baseLang,
                    lookupPrompt("Q-EXISTING-REG", baseLang),
                    null
            );
        }

        return null;
    }

    @SuppressWarnings("unchecked")
    private NextQuestionDto buildConfirmPrompt(RequiredFactSpec spec, FactValue fv, String baseLang) {
        Map<String, Object> q = bundle.questions().get(spec.questionId());
        if (q != null && q.get("confirm_template") instanceof Map<?, ?> tmplMap) {
            Object raw = ((Map<String, Object>) tmplMap).getOrDefault(baseLang, tmplMap.get("en"));
            if (raw != null) {
                String rendered = String.valueOf(raw).replace("{value_cr}", formatCrore(fv.value()));
                return new NextQuestionDto(spec.questionId(), spec.key(), "confirm", baseLang, rendered, fv.value());
            }
        }
        String fallback = switch (baseLang) {
            case "hi" -> "आपने " + spec.key() + " = " + fv.value() + " बताया। क्या यह सही है?";
            case "te" -> "మీరు " + spec.key() + " = " + fv.value() + " అని చెప్పారు. ఇది సరైనదేనా?";
            default -> "You provided " + spec.key() + " = " + fv.value() + ". Is that correct?";
        };
        return new NextQuestionDto(spec.questionId(), spec.key(), "confirm", baseLang, fallback, fv.value());
    }

    @SuppressWarnings("unchecked")
    public String lookupPrompt(String questionId, String baseLang) {
        Map<String, Object> q = bundle.questions().get(questionId);
        if (q == null) {
            return null;
        }
        Object promptsObj = q.get("prompts");
        if (promptsObj instanceof Map<?, ?> prompts) {
            Object localized = ((Map<String, Object>) prompts).getOrDefault(baseLang, prompts.get("en"));
            return localized == null ? null : String.valueOf(localized);
        }
        return null;
    }

    private static String formatCrore(Object raw) {
        try {
            BigDecimal bd = new BigDecimal(String.valueOf(raw));
            return bd.divide(CRORE, 2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException ex) {
            return String.valueOf(raw);
        }
    }
}
