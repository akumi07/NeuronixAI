package com.neuronix.chat.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.neuronix.agent.AgentName;
import com.neuronix.agent.TurnEvent;
import com.neuronix.chat.AnswerDetails;
import com.neuronix.chat.Message;
import com.neuronix.chat.MessageStatus;

import java.time.LocalDateTime;
import java.util.List;

/**
 * @param agent       who answered, missing for messages of the user
 * @param routeReason why this agent was chosen
 * @param stages      finished steps of a task that several agents worked on
 * @param team        everyone who should work on it, in order
 * @param steps       time, tokens and result of every step
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record MessageResponse(
        Long id,
        String role,
        String content,
        LocalDateTime createdAt,
        MessageStatus status,
        AgentName agent,
        String routeReason,
        List<AnswerDetails.Citation> citations,
        List<TurnEvent.Source> sources,
        List<AgentName> stages,
        List<AgentName> team,
        List<TurnEvent.Step> steps
) {
    public static MessageResponse of(Message message) {
        AnswerDetails details = message.getDetails();
        return new MessageResponse(message.getId(), message.getRole(), message.getContent(), message.getCreatedAt(),
                message.getStatus(), message.getAgent(), message.getRouteReason(),
                details == null ? null : details.citations(),
                details == null ? null : details.sources(),
                details == null ? null : details.stages(),
                details == null ? null : details.team(),
                details == null ? null : details.steps());
    }
}
