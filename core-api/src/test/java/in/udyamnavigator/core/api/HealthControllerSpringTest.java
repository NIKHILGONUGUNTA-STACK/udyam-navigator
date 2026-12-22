package in.udyamnavigator.core.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HealthControllerSpringTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void healthEndpointReturnsOkAndRulesVersion() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"))
                .andExpect(jsonPath("$.service").value("core-api"))
                .andExpect(jsonPath("$.journey_id").value("udyam-registration"))
                .andExpect(jsonPath("$.rules_version").value("2025-04-01-r1"));
    }

    @Test
    void rulesVersionUsesSnakeCaseSourceMetadata() throws Exception {
        mockMvc.perform(get("/api/rules/version"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rules_version").value("2025-04-01-r1"))
                .andExpect(jsonPath("$.thresholds_source.effective_date").value("2025-04-01"));
    }

    @Test
    void corsAllowsConfiguredFrontendOrigin() throws Exception {
        mockMvc.perform(options("/api/health")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }
}
