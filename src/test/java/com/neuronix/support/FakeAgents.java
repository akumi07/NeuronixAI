package com.neuronix.support;

import com.neuronix.agent.AgentRunner;
import com.neuronix.agent.TurnControl;
import com.neuronix.agent.TurnEvent;
import com.neuronix.agent.TurnRequest;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Plays the ai-service. Without a script it uses the single model, as the app does when agents are turned off. */
public class FakeAgents implements AgentRunner {

    private final AgentRunner singleModel;
    public final List<TurnRequest> requests = new CopyOnWriteArrayList<>();
    public final List<Long> forgotten = new CopyOnWriteArrayList<>();
    private volatile AgentRunner script;

    public FakeAgents(AgentRunner singleModel) {
        this.singleModel = singleModel;
    }

    public interface Script {
        TurnEvent.Done run(TurnRequest request, Consumer<TurnEvent> listener, TurnControl control);
    }

    public void play(Script newScript) {
        script = new AgentRunner() {
            @Override
            public TurnEvent.Done run(TurnRequest request, Consumer<TurnEvent> listener, TurnControl control) {
                return newScript.run(request, listener, control);
            }

            @Override
            public void forget(long conversationId) {
            }
        };
    }

    public void reset() {
        script = null;
        requests.clear();
    }

    @Override
    public TurnEvent.Done run(TurnRequest request, Consumer<TurnEvent> listener, TurnControl control) {
        requests.add(request);
        return (script == null ? singleModel : script).run(request, listener, control);
    }

    @Override
    public void forget(long conversationId) {
        forgotten.add(conversationId);
    }
}
