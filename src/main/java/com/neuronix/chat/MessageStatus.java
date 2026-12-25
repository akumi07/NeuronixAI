package com.neuronix.chat;

public enum MessageStatus {
    /** The agents are working on it. */
    RUNNING,
    COMPLETED,
    /** Stopped early. The user can send "continue". */
    INTERRUPTED
}
