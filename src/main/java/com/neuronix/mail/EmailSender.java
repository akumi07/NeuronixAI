package com.neuronix.mail;

public interface EmailSender {

    void send(String to, String subject, String text);
}
