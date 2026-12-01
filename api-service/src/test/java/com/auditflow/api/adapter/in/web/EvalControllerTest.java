package com.auditflow.api.adapter.in.web;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auditflow.api.application.port.in.EvaluateUseCase;
import com.auditflow.api.config.SecurityConfig;
import com.auditflow.api.config.UploadProperties;
import com.auditflow.api.domain.eval.EvalRun;
import com.auditflow.api.domain.eval.EvalScores;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@Import(SecurityConfig.class)
@WebMvcTest(controllers = EvalController.class)
@EnableConfigurationProperties(UploadProperties.class)
@TestPropertySource(
        properties = {"auditflow.upload.default-tenant=t-default", "auditflow.upload.allowed-content-types=text/xml"})
class EvalControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private EvaluateUseCase evals;

    private static EvalRun run(boolean judged) {
        Instant now = Instant.parse("2026-12-01T10:00:00Z");
        return new EvalRun(
                "run-1",
                "t-default",
                now,
                now.plusSeconds(30),
                "ollama",
                "qwen2.5:7b",
                judged,
                new EvalScores(1.0, 0.9, 1.0, null, null, 1200, 2500),
                List.of());
    }

    @Test
    void runsGoldenSetWithoutJudgeWhenAsked() throws Exception {
        when(evals.run("t-default", false)).thenReturn(run(false));

        mvc.perform(post("/api/v1/evals/run").param("judge", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.judged").value(false))
                .andExpect(jsonPath("$.scores.routingAccuracy").value(1.0))
                .andExpect(jsonPath("$.scores.p95LatencyMs").value(2500));
    }

    @Test
    void latestReturns404WhenNoRunYet() throws Exception {
        when(evals.latest("t-default")).thenReturn(Optional.empty());
        mvc.perform(get("/api/v1/evals/latest")).andExpect(status().isNotFound());

        when(evals.latest("t-default")).thenReturn(Optional.of(run(true)));
        mvc.perform(get("/api/v1/evals/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("run-1"));
    }
}
