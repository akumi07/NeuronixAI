package com.neuronix.otp;

import com.neuronix.mail.EmailSender;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Sends codes in the background, so response time does not reveal whether an account exists. */
@Component
@RequiredArgsConstructor
class OtpMailer {

    private static final Logger log = LoggerFactory.getLogger(OtpMailer.class);

    private final EmailSender emailSender;

    @Async
    @TransactionalEventListener
    public void send(OtpIssued otp) {
        String subject = switch (otp.purpose()) {
            case REGISTRATION -> "Your NeuronixAI verification code";
            case PASSWORD_RESET -> "Your NeuronixAI password reset code";
        };
        String text = """
                Your code is %s

                It works once and expires in %d minutes.
                If you didn't ask for it, you can ignore this email.
                """.formatted(otp.code(), OtpService.VALIDITY.toMinutes());
        try {
            emailSender.send(otp.email(), subject, text);
        } catch (RuntimeException exception) {
            // Type only: mail errors can include the address.
            log.error("Could not send a {} email: {}", otp.purpose(), exception.getClass().getSimpleName());
        }
    }
}
