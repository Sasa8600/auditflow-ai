package com.auditflow.api.adapter.in.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auditflow.api.application.port.in.AuditUseCase;
import com.auditflow.api.application.port.in.EvaluateUseCase;
import com.auditflow.api.application.port.in.QueryInvoicesUseCase;
import com.auditflow.api.config.SecurityConfig;
import com.auditflow.api.config.UploadProperties;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Role rules and tenant-from-token with {@code auditflow.security.enabled=true}. */
@Import(SecurityConfig.class)
@WebMvcTest(controllers = {InvoiceController.class, EvalController.class, AuditController.class})
@EnableConfigurationProperties(UploadProperties.class)
@TestPropertySource(
        properties = {
            "auditflow.security.enabled=true",
            "auditflow.upload.default-tenant=t-default",
            "auditflow.upload.allowed-content-types=text/xml"
        })
class SecurityRulesTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder decoder;

    @MockitoBean
    private QueryInvoicesUseCase invoices;

    @MockitoBean
    private EvaluateUseCase evals;

    @MockitoBean
    private AuditUseCase audit;

    private static JwtRequestPostProcessor token(String tenant, String... roles) {
        return jwt().jwt(j -> {
                    j.claim("realm_access", Map.of("roles", List.of(roles)));
                    if (tenant != null) {
                        j.claim("tenant_id", tenant);
                    }
                })
                .authorities(SecurityConfig.roles("realm_access.roles"));
    }

    @Test
    void anonymousIsRejectedButHealthIsOpen() throws Exception {
        mvc.perform(get("/api/v1/invoices")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isNotFound());
    }

    @Test
    void userReadsInvoicesOfTheTenantInTheTokenNotTheHeader() throws Exception {
        when(invoices.find(any(), any())).thenReturn(List.of());

        mvc.perform(get("/api/v1/invoices").header("X-Tenant-Id", "t-evil").with(token("t-7", "user")))
                .andExpect(status().isOk());

        verify(invoices).find(eq("t-7"), any());
    }

    @Test
    void tokenWithoutTenantIsForbidden() throws Exception {
        mvc.perform(get("/api/v1/invoices").with(token(null, "user"))).andExpect(status().isForbidden());
    }

    @Test
    void auditAndEvalResultsNeedAuditorAndRunningEvalsNeedsAdmin() throws Exception {
        when(audit.recent(any(), anyInt())).thenReturn(List.of());
        when(evals.latest(any())).thenReturn(Optional.empty());

        mvc.perform(get("/api/v1/audit").with(token("t-7", "user"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/audit").with(token("t-7", "auditor"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/evals/latest").with(token("t-7", "auditor"))).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/evals/run").with(token("t-7", "auditor"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/evals/run").param("judge", "false").with(token("t-7", "admin")))
                .andExpect(status().isOk());
        verify(evals).run("t-7", false);
    }
}
