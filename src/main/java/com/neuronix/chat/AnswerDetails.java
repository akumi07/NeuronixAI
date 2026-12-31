package com.neuronix.chat;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.neuronix.agent.AgentName;
import com.neuronix.agent.TurnEvent;

import java.util.List;

/**
 * Saved as JSON with the answer. New fields must be optional, because old answers do not have them.
 *
 * @param stages         finished steps of a team task
 * @param team           who should work on the task, in order
 * @param steps          a record of every step, also failed ones
 * @param unfinishedFrom where the text of the step begins that was not finished; the text before it stays when the
 *                       answer is continued
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AnswerDetails(
        List<Citation> citations,
        List<TurnEvent.Source> sources,
        List<AgentName> stages,
        List<AgentName> team,
        List<TurnEvent.Step> steps,
        Integer unfinishedFrom
) {

    static final AnswerDetails NONE = new AnswerDetails(List.of(), List.of(), List.of(), List.of(), List.of(), null);

    /**
     * @param number       the [1] in the answer
     * @param documentName kept here, because the document may be renamed or deleted later
     */
    public record Citation(int number, Long documentId, String documentName, int page, String snippet) {
    }
}
