package EmployeeManagementSystem.messaging.kafka;

import jakarta.mail.MessagingException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.springframework.kafka.annotation.BackOff;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import EmployeeManagementSystem.service.EmailTemplates;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;

@Service
public class EmployeeConsumer {
    private final JavaMailSender mailSender;
    private final WelcomeEmailLedger ledger;

    public EmployeeConsumer(JavaMailSender mailSender, WelcomeEmailLedger ledger) {
        this.mailSender = mailSender;
        this.ledger = ledger;
    }

    @RetryableTopic(attempts = "4", backOff = @BackOff(delay = 2000, multiplier = 2.0))
    @KafkaListener(topics = KafkaTopicConfig.EMPLOYEE_CREATED_TOPIC, groupId = "employee-email-group")
    public void consumeEmployeeCreatedEvent(EmployeeEvent event) {
        if (event == null || event.getEmployeeId() == null || event.getEmployeeId() <= 0
                || event.getEmail() == null || event.getEmail().isBlank()) {
            throw new IllegalArgumentException("Invalid welcome email event");
        }
        long id = event.getEmployeeId();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(event.getEmail());
        message.setSubject("Welcome to Employee Management System");
        message.setText("Hi " + event.getFullName() + ",\n\n" +
                "Welcome to our organization!\n\n" +
                "Your employee account has been created successfully.\n\n" +
                "Employee ID: " + id + "\nEmail: " + event.getEmail() + "\n\nRegards,\nHR Team");
        String token = ledger.claim(id);
        if (token == null) return;
        try {
            EmailTemplates.send(mailSender, message);
        } catch (RuntimeException ex) {
            if (explicitDataRejection(ex)) {
                ledger.rejected(id, token);
                throw new IllegalStateException("Welcome email explicitly rejected by SMTP; retry permitted");
            }
            ledger.uncertain(id, token);
            // Do not propagate SMTP exception payloads into Kafka error logs.
            throw new IllegalStateException("Welcome email outcome uncertain; reconciliation required");
        }
        // Separate from the send catch: if persistence fails after SMTP acceptance,
        // leave SENDING in place rather than release the claim or risk a duplicate.
        ledger.sent(id, token);
    }

    /** Only a definite negative final DATA reply from the SMTP provider permits replay. */
    static boolean explicitDataRejection(Throwable failure) {
        var queue = new ArrayDeque<Throwable>();
        var seen = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        queue.add(failure);
        boolean negative = false;
        while (!queue.isEmpty()) {
            Throwable t = queue.removeFirst();
            if (!seen.add(t)) continue;
            if (t instanceof SMTPSendFailedException smtp) {
                var sent = smtp.getValidSentAddresses();
                if (sent != null && sent.length != 0) return false;
                int code = smtp.getReturnCode();
                if (".".equals(smtp.getCommand()) && code >= 400 && code < 600) negative = true;
                else return false;
            }
            if (t instanceof MailSendException mail) {
                for (Exception e : mail.getMessageExceptions()) if (e != null) queue.add(e);
            }
            if (t instanceof MessagingException mail && mail.getNextException() != null) queue.add(mail.getNextException());
            if (t.getCause() != null) queue.add(t.getCause());
        }
        return negative;
    }
}
