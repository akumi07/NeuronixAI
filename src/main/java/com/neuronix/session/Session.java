package com.neuronix.session;

public record Session(String accessToken, String refreshToken) {

    /** Keeps the tokens out of logs. */
    @Override
    public String toString() {
        return "Session[hidden]";
    }
}
