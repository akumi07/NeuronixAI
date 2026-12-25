package com.neuronix.agent;

/** Stops a running turn from another thread. */
public class TurnControl {

    private boolean stopped;
    private Runnable action = () -> { };

    public void stop() {
        Runnable toRun;
        synchronized (this) {
            stopped = true;
            toRun = action;
        }
        toRun.run();
    }

    public synchronized boolean isStopped() {
        return stopped;
    }

    /** What stop() does from now on. Runs at once if the turn has already been stopped. */
    void onStop(Runnable newAction) {
        synchronized (this) {
            action = newAction;
            if (!stopped) {
                return;
            }
        }
        newAction.run();
    }
}
