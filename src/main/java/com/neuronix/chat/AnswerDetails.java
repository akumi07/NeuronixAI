package com.neuronix.chat;

import com.neuronix.agent.AgentName;
import com.neuronix.agent.TurnEvent;

import java.util.List;

/** Saved as JSON with the answer. New fields must be optional, because old answers do not have them. */
public record AnswerDetails(List<Citation> citations, List<TurnEvent.Source> sources, List<AgentName> stages) {

    static final AnswerDetails NONE = new AnswerDetails(List.of(), List.of(), List.of());

    /**
     * @param number       the [1] in the answer
     * @param documentName kept here, because the document may be renamed or deleted later
     */
    public record Citation(int number, Long documentId, String documentName, int page, String snippet) {
    }
}
