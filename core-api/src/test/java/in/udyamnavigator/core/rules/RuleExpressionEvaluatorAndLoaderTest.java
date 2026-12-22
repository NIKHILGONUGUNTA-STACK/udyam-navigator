package in.udyamnavigator.core.rules;

import in.udyamnavigator.core.rules.RulesModels.*;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RuleExpressionEvaluatorAndLoaderTest {

    @Test
    void precedenceParenthesesAndNegation() {
        Map<String, Object> ctx = Map.of("a", true, "b", false, "n", 10L);
        assertTrue(RuleExpressionEvaluator.evaluate("a or b and false", ctx));
        assertFalse(RuleExpressionEvaluator.evaluate("(a or b) and false", ctx));
        assertTrue(RuleExpressionEvaluator.evaluate("not b and n >= 10", ctx));
        assertTrue(RuleExpressionEvaluator.evaluate("n != 11 and n <= 10 and n < 11 and n > 9", ctx));
    }

    @Test
    void rejectsMalformedOrUnsafeExpressions() {
        assertThrows(IllegalArgumentException.class, () -> RuleExpressionEvaluator.validateSyntax(""));
        assertThrows(IllegalArgumentException.class, () -> RuleExpressionEvaluator.validateSyntax("'unterminated"));
        assertThrows(IllegalArgumentException.class, () -> RuleExpressionEvaluator.validateSyntax("a == 1 extra"));
        assertThrows(IllegalArgumentException.class, () -> RuleExpressionEvaluator.validateSyntax("(a == 1"));
        assertThrows(IllegalArgumentException.class,
                () -> RuleExpressionEvaluator.validateSyntax("T(java.lang.Runtime).getRuntime()"));
        assertThrows(IllegalArgumentException.class, () -> RuleExpressionEvaluator.validateSyntax("a == 1.2.3"));
    }

    @Test
    void loaderRejectsInvertedThresholdsAndMissingQuestionRefs() throws IOException {
        RuleBundle valid = RulesLoader.loadFromDirectory(Path.of("../rules"));
        ThresholdsSpec badThresholds = new ThresholdsSpec(
                new ThresholdBracket(500L, 1000L),
                new ThresholdBracket(400L, 2000L),
                new ThresholdBracket(600L, 3000L),
                valid.thresholds().source()
        );
        RuleBundle inverted = new RuleBundle(
                valid.journeyId(), valid.version(), valid.effectiveDate(), valid.disclaimer(),
                valid.requiredFacts(), badThresholds, valid.pathways(), valid.requirements(),
                valid.escalations(), valid.questions()
        );
        assertThrows(IllegalStateException.class, () -> RulesLoader.validate(inverted));

        RuleBundle missingQuestion = new RuleBundle(
                valid.journeyId(), valid.version(), valid.effectiveDate(), valid.disclaimer(),
                List.of(new RequiredFactSpec("k", "boolean", List.of(), "Q-DOES-NOT-EXIST", false)),
                valid.thresholds(), valid.pathways(), valid.requirements(),
                valid.escalations(), valid.questions()
        );
        assertThrows(IllegalStateException.class, () -> RulesLoader.validate(missingQuestion));

        RuleBundle noMockDisclaimer = new RuleBundle(
                valid.journeyId(), valid.version(), valid.effectiveDate(), "Approved!",
                valid.requiredFacts(), valid.thresholds(), valid.pathways(), valid.requirements(),
                valid.escalations(), valid.questions()
        );
        assertThrows(IllegalStateException.class, () -> RulesLoader.validate(noMockDisclaimer));
    }
}
