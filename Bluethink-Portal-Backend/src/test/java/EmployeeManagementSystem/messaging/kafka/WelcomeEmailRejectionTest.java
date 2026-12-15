package EmployeeManagementSystem.messaging.kafka;

import jakarta.mail.Address;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class WelcomeEmailRejectionTest {
    @Test void explicitNegativeDataRepliesPermitRetry() {
        for (int code : new int[]{451, 550}) {
            var rejected = new SMTPSendFailedException(".", code, "synthetic rejection", null, null, null, null);
            assertTrue(EmployeeConsumer.explicitDataRejection(new MailSendException(Map.of("synthetic", rejected))));
        }
    }
    @Test void uncertaintyDoesNotPermitRetry() throws Exception {
        assertFalse(EmployeeConsumer.explicitDataRejection(new MessagingException("connection lost")));
        assertFalse(EmployeeConsumer.explicitDataRejection(new SMTPSendFailedException(".", -1, "no reply", null, null, null, null)));
        assertFalse(EmployeeConsumer.explicitDataRejection(new SMTPSendFailedException(".", 250, "accepted", null, null, null, null)));
        assertFalse(EmployeeConsumer.explicitDataRejection(new SMTPSendFailedException(".", 550, "partial", null, new Address[]{new InternetAddress("test@example.invalid")}, null, null)));
    }
}
