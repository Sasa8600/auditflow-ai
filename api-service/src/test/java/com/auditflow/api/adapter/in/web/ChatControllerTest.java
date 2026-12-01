package com.auditflow.api.adapter.in.web;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.auditflow.api.application.ConversationNotFoundException;
import com.auditflow.api.application.port.in.ChatUseCase;
import com.auditflow.api.config.SecurityConfig;
import com.auditflow.api.config.UploadProperties;
import com.auditflow.api.domain.chat.AgentType;
import com.auditflow.api.domain.chat.ChatEvent;
import com.auditflow.api.domain.chat.ChatMessage;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import reactor.core.publisher.Flux;

@Import(SecurityConfig.class)
@WebMvcTest(controllers = ChatController.class)
@EnableConfigurationProperties(UploadProperties.class)
@TestPropertySource(
        properties = {"auditflow.upload.default-tenant=t-default", "auditflow.upload.allowed-content-types=text/xml"})
class ChatControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatUseCase chat;

    @Test
    void streamsNamedServerSentEvents() throws Exception {
        when(chat.chat("t-default", null, "Spend?"))
                .thenReturn(Flux.just(
                        new ChatEvent.Started("c-1", AgentType.SPEND_ANALYST),
                        new ChatEvent.ToolCall("monthly_spend_summary", "{}"),
                        new ChatEvent.Token("300 EUR"),
                        new ChatEvent.Completed("c-1", AgentType.SPEND_ANALYST, "300 EUR", List.of(), List.of()),
                        new ChatEvent.Failed("x")));

        var result = mvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content("{\"message\":\"Spend?\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("event:meta")))
                .andExpect(content().string(Matchers.containsString("event:tool")))
                .andExpect(content().string(Matchers.containsString("event:token\ndata:{\"t\":\"300 EUR\"}")))
                .andExpect(content().string(Matchers.containsString("event:final")))
                .andExpect(content().string(Matchers.containsString("event:error")));
    }

    @Test
    void historyDeleteAndUnknownConversation() throws Exception {
        when(chat.history("t-default", "c-1")).thenReturn(List.of(new ChatMessage("USER", "hi")));
        when(chat.history("t-default", "nope")).thenThrow(new ConversationNotFoundException("nope"));

        mvc.perform(get("/api/v1/conversations/c-1"))
                .andExpect(jsonPath("$[0].content").value("hi"));
        mvc.perform(delete("/api/v1/conversations/c-1")).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/conversations/nope")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/chat").contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"\"}"))
                .andExpect(status().isBadRequest());
    }
}
