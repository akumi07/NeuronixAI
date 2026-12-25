package com.neuronix.otp;

record OtpIssued(String email, OtpPurpose purpose, String code) {

    /** Keeps the code out of logs. */
    @Override
    public String toString() {
        return "OtpIssued[" + purpose + "]";
    }
}
