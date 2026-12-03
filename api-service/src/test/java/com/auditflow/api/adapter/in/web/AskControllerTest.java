package com.auditflow.api.adapter.in.web;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auditflow.api.application.port.in.AskQuestionUseCase;
import com.auditflow.api.application.port.out.LlmUnavailableException;
import com.auditflow.api.config.SecurityConfig;
import com.auditflow.api.config.UploadProperties;
import com.auditflow.api.domain.search.Citation;
import com.auditflow.api.domain.search.GroundedAnswer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@Import(SecurityConfig.class)
@WebMvcTest(controllers = AskController.class)
@EnableConfigurationProperties(UploadProperties.class)
@TestPropertySource(
        properties = {"auditflow.upload.default-tenant=t-default", "auditflow.upload.allowed-content-types=text/xml"})
class AskControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AskQuestionUseCase ask;

    @Test
    void returnsAnswerWithCitations() throws Exception {
        when(ask.ask("t-default", "VAT of 2026/0042?"))
                .thenReturn(new GroundedAnswer(
                        "176.00 EUR [1]",
                        List.of(new Citation(1, "doc-a", 0, "f.xml", "Invoice 2026/0042", 0.03, true)),
                        "ollama",
                        "qwen3:8b",
                        1200));

        mvc.perform(post("/api/v1/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"VAT of 2026/0042?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("176.00 EUR [1]"))
                .andExpect(jsonPath("$.citations[0].documentId").value("doc-a"))
                .andExpect(jsonPath("$.citations[0].cited").value(true))
                .andExpect(jsonPath("$.model").value("qwen3:8b"))
                .andExpect(jsonPath("$.cacheHit").value(false));
    }

    @Test
    void modelDownIs503AndBlankQuestionIs400() throws Exception {
        when(ask.ask("t-default", "q")).thenThrow(new LlmUnavailableException("down", null));

        mvc.perform(post("/api/v1/ask").contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"q\"}"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(post("/api/v1/ask").contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"\"}"))
                .andExpect(status().isBadRequest());
    }
}
