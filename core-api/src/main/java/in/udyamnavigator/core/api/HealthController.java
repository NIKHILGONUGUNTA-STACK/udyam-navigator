package in.udyamnavigator.core.api;

import in.udyamnavigator.core.rules.RulesEngine;
import in.udyamnavigator.core.rules.RulesModels.RuleBundle;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class HealthController {
    private final RulesEngine rulesEngine;

    public HealthController(RulesEngine rulesEngine) {
        this.rulesEngine = rulesEngine;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        RuleBundle bundle = rulesEngine.getBundle();
        return Map.of(
                "status", "ok",
                "service", "core-api",
                "journey_id", bundle.journeyId(),
                "rules_version", bundle.version(),
                "effective_date", bundle.effectiveDate()
        );
    }

    @GetMapping("/rules/version")
    public Map<String, Object> rulesVersion() {
        RuleBundle bundle = rulesEngine.getBundle();
        return Map.of(
                "journey_id", bundle.journeyId(),
                "rules_version", bundle.version(),
                "effective_date", bundle.effectiveDate(),
                "thresholds_source", bundle.thresholds().source()
        );
    }
}
