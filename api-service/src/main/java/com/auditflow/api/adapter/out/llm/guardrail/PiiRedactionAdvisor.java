package com.auditflow.api.adapter.out.llm.guardrail;

import com.auditflow.api.domain.guardrail.PiiRedactor;
import com.auditflow.api.domain.guardrail.Redaction;
import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.Ordered;

/**
 * Masks personal data in the system and user messages right before the prompt goes to the model.
 * It runs last in the chain (after memory and RAG), so retrieved chunks and the conversation
 * history are redacted too. The number of masked values is put in the advisor context under
 * {@link #REDACTIONS} for the audit trail.
 */
public class PiiRedactionAdvisor implements BaseAdvisor {

    /** Advisor-context key with the number of values masked in this request. */
    public static final String REDACTIONS = "auditflow.piiRedactions";

    /** After memory and RAG advisors, before the model call. */
    static final int ORDER = Ordered.LOWEST_PRECEDENCE - 1000;

    private final PiiRedactor redactor;

    public PiiRedactionAdvisor(PiiRedactor redactor) {
        this.redactor = redactor;
    }

    @Override
    public ChatClientRequest before(ChatClientRequest request, AdvisorChain chain) {
        int masked = 0;
        List<Message> messages = new ArrayList<>();
        for (Message message : request.prompt().getInstructions()) {
            if (message instanceof UserMessage user && user.getText() != null) {
                Redaction redaction = redactor.redact(user.getText());
                masked += redaction.total();
                messages.add(user.mutate().text(redaction.text()).build());
            } else if (message instanceof SystemMessage system && system.getText() != null) {
                Redaction redaction = redactor.redact(system.getText());
                masked += redaction.total();
                messages.add(system.mutate().text(redaction.text()).build());
            } else {
                messages.add(message);
            }
        }
        if (masked == 0) {
            return request.mutate().context(REDACTIONS, 0).build();
        }
        Prompt prompt = request.prompt().mutate().messages(messages).build();
        return request.mutate().prompt(prompt).context(REDACTIONS, masked).build();
    }

    @Override
    public ChatClientResponse after(ChatClientResponse response, AdvisorChain chain) {
        return response;
    }

    @Override
    public int getOrder() {
        return ORDER;
    }
}
