package com.neuronix.agent;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/** Written in lower case in JSON, as the contract with the ai-service says. */
public enum AgentName {
    GENERAL, KNOWLEDGE, PLANNING, CODING, RESEARCH;

    @JsonValue
    public String json() {
        return name().toLowerCase(Locale.ROOT);
    }

    @JsonCreator
    static AgentName of(String json) {
        return valueOf(json.toUpperCase(Locale.ROOT));
    }
}
