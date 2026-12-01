package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.chat.AgentType;

/** Picks the agent for a message (routing pattern). */
public interface IntentClassifier {

    AgentType classify(String message);
}
