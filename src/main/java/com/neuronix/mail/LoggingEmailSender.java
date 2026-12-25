package com.neuronix.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Prints emails instead of sending them. Limited to the dev profile, because emails contain one-time codes. */
@Component
@Profile("dev")
@ConditionalOnProperty(name = "app.mail.mode", havingValue = "log")
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public void send(String to, String subject, String text) {
        log.info("DEV EMAIL (not sent)\nTo: {}\nSubject: {}\n\n{}", to, subject, text);
    }
}
