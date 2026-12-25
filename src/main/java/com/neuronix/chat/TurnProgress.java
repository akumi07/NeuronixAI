package com.neuronix.chat;

import com.neuronix.agent.AgentName;
import com.neuronix.agent.TurnEvent;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Collects what has been answered so far, in case the turn stops early, and passes every event on. */
@Getter
@RequiredArgsConstructor
class TurnProgress implements Consumer<TurnEvent> {

    private final StringBuilder text = new StringBuilder();
    private final List<AgentName> stages = new ArrayList<>();
    private final Consumer<TurnEvent> next;
    private AgentName agent;
    private String routeReason;

    @Override
    public void accept(TurnEvent event) {
        switch (event) {
            case TurnEvent.Token token -> text.append(token.text());
            case TurnEvent.Route route -> {
                agent = route.agent();
                routeReason = route.routeReason();
            }
            case TurnEvent.Stage stage when "completed".equals(stage.status()) -> stages.add(stage.agent());
            default -> { }
        }
        next.accept(event);
    }
}
