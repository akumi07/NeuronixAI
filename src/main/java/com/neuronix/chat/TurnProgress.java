package com.neuronix.chat;

import com.neuronix.agent.AgentName;
import com.neuronix.agent.TurnEvent;
import lombok.Getter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Collects what has been answered so far, in case the turn stops early, and passes every event on. */
@Getter
class TurnProgress implements Consumer<TurnEvent> {

    private static final int CHARS_PER_TOKEN = 4;

    private final StringBuilder text = new StringBuilder();
    private final List<AgentName> stages = new ArrayList<>();
    private final List<TurnEvent.Step> steps = new ArrayList<>();
    private final Consumer<TurnEvent> next;
    private AnswerDetails earlier = AnswerDetails.NONE;
    private AgentName agent;
    private String routeReason;
    private List<AgentName> team = List.of();
    /** Where the text of the current step begins. */
    private int unfinishedFrom;
    /** Text from before the interruption that stays. The agents only send what comes after it. */
    private String kept = "";
    private boolean written;
    private TurnEvent.Usage reported;
    private int charactersSinceReport;

    TurnProgress(Turn turn, Consumer<TurnEvent> next) {
        this.next = next;
        if (turn.stopped() != null) {
            Turn.Stopped stopped = turn.stopped();
            text.append(stopped.content());
            kept = stopped.content();
            unfinishedFrom = stopped.unfinishedFrom();
            earlier = stopped.details();
            stages.addAll(orEmpty(earlier.stages()));
            steps.addAll(orEmpty(earlier.steps()));
        }
    }

    @Override
    public void accept(TurnEvent event) {
        switch (event) {
            case TurnEvent.Token token -> {
                text.append(token.text());
                charactersSinceReport += token.text().length();
                written |= !token.text().isBlank();
            }
            case TurnEvent.Route route -> {
                agent = route.agent();
                routeReason = route.routeReason();
                team = route.team();
            }
            case TurnEvent.Resume resume -> {
                keep(resume);
                // The browser has the whole old text, so it needs the length of all that stays.
                next.accept(new TurnEvent.Resume(kept.length(), resume.restarted()));
                return;
            }
            case TurnEvent.Stage stage -> {
                if ("completed".equals(stage.status())) {
                    stages.add(stage.agent());
                    unfinishedFrom = text.length();
                }
                if (stage.result() != null) {
                    steps.add(stage.result());
                }
            }
            case TurnEvent.Usage usage -> {
                reported = usage;
                charactersSinceReport = 0;
                return; // nothing for the browser
            }
            default -> { }
        }
        next.accept(event);
    }

    private void keep(TurnEvent.Resume resume) {
        if (resume.restarted()) {
            unfinishedFrom = 0;
            earlier = AnswerDetails.NONE;
            stages.clear();
            steps.clear();
        }
        int length = resume.restarted() ? 0 : unfinishedFrom + resume.keep();
        text.setLength(Math.clamp(length, 0, text.length()));
        kept = text.toString();
    }

    /** What the turn has cost so far. Null if the agents have not reported anything. */
    TurnEvent.Usage getUsage() {
        return reported == null ? null : new TurnEvent.Usage(
                reported.inputTokens(), reported.outputTokens() + charactersSinceReport / CHARS_PER_TOKEN);
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}
