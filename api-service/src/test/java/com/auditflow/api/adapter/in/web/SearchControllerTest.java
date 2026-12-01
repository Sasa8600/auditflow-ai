package com.auditflow.api.adapter.in.web;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.config.SecurityConfig;
import com.auditflow.api.config.UploadProperties;
import com.auditflow.api.domain.search.SearchHit;
import java.util.List;
import java.util.Map;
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
@WebMvcTest(controllers = SearchController.class)
@EnableConfigurationProperties(UploadProperties.class)
@TestPropertySource(
        properties = {"auditflow.upload.default-tenant=t-default", "auditflow.upload.allowed-content-types=text/xml"})
class SearchControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private SearchDocumentsUseCase search;

    @Test
    void returnsHitsWithBothRanksForDefaultTenant() throws Exception {
        when(search.search("t-default", "2026/0042", 5))
                .thenReturn(List.of(new SearchHit(
                        "c-1", "doc-1", 0, "Invoice 2026/0042", Map.of("fileName", "f.xml"), 0.03, 1, null)));

        mvc.perform(post("/api/v1/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"2026/0042\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].documentId").value("doc-1"))
                .andExpect(jsonPath("$[0].fileName").value("f.xml"))
                .andExpect(jsonPath("$[0].vectorRank").value(1))
                .andExpect(jsonPath("$[0].keywordRank").doesNotExist());
    }

    @Test
    void rejectsBlankQueryAndTooLargeTopK() throws Exception {
        mvc.perform(post("/api/v1/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\" \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"x\",\"topK\":50}"))
                .andExpect(status().isBadRequest());
    }
}
