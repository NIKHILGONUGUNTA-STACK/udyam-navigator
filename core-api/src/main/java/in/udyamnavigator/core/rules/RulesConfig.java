package in.udyamnavigator.core.rules;

import in.udyamnavigator.core.rules.RulesModels.RuleBundle;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.nio.file.Path;

@Configuration
public class RulesConfig {

    @Bean
    public RuleBundle ruleBundle(@Value("${udyam.rules-dir:../rules}") String rulesDir) throws IOException {
        return RulesLoader.loadFromDirectory(Path.of(rulesDir));
    }

    @Bean
    public RulesEngine rulesEngine(RuleBundle ruleBundle) {
        return new RulesEngine(ruleBundle);
    }
}
