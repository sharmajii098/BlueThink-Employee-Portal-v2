package EmployeeManagementSystem.messaging.kafka;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.stereotype.Service;

/** Durable, single-welcome-per-employee claim. Never expire a possibly sent claim automatically. */
@Service
public class WelcomeEmailLedger {
    private final DataSource dataSource;

    public WelcomeEmailLedger(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    private Connection autocommitConnection() throws SQLException {
        Connection c = dataSource.getConnection();
        try {
            if (!c.getAutoCommit()) throw new SQLException("Welcome delivery requires an independent autocommit connection");
            return c;
        } catch (SQLException e) {
            c.close();
            throw e;
        }
    }

    /** Returns null only for a previously confirmed SMTP acceptance. */
    public String claim(long employeeId) {
        if (employeeId <= 0) throw new IllegalArgumentException("Invalid employee ID");
        String token = UUID.randomUUID().toString();
        try (Connection c = autocommitConnection()) {
            try (PreparedStatement p = c.prepareStatement("INSERT INTO welcome_email_delivery (employee_id, delivery_state, claim_token, attempt_count) VALUES (?, 'SENDING', ?, 1)")) {
                p.setLong(1, employeeId);
                p.setString(2, token);
                if (p.executeUpdate() != 1) throw new IllegalStateException("Welcome email claim not established");
                return token;
            } catch (SQLException e) {
                if (e.getErrorCode() != 1062 || !"23000".equals(e.getSQLState())) throw e;
            }
            try (PreparedStatement p = c.prepareStatement("UPDATE welcome_email_delivery SET delivery_state='SENDING', claim_token=?, attempt_count=attempt_count+1 WHERE employee_id=? AND delivery_state='RETRYABLE'")) {
                p.setString(1, token);
                p.setLong(2, employeeId);
                if (p.executeUpdate() == 1) return token;
            }
            try (PreparedStatement p = c.prepareStatement("SELECT delivery_state FROM welcome_email_delivery WHERE employee_id=?")) {
                p.setLong(1, employeeId);
                try (var rows = p.executeQuery()) {
                    if (rows.next() && "SENT".equals(rows.getString(1))) return null;
                }
            }
            // An in-flight or uncertain send must not be repeated. Kafka may retry the
            // lookup or dead-letter it; operators reconcile the held delivery record.
            throw new IllegalStateException("Welcome email delivery held for reconciliation or another active claim");
        } catch (SQLException e) {
            throw new IllegalStateException("Welcome email claim database operation failed");
        }
    }

    public void sent(long employeeId, String token) { finish(employeeId, token, "SENT"); }
    public void rejected(long employeeId, String token) { finish(employeeId, token, "RETRYABLE"); }
    public void uncertain(long employeeId, String token) { finish(employeeId, token, "UNKNOWN"); }

    private void finish(long employeeId, String token, String state) {
        try (Connection c = autocommitConnection();
             PreparedStatement p = c.prepareStatement("UPDATE welcome_email_delivery SET delivery_state=?, claim_token=NULL WHERE employee_id=? AND claim_token=? AND delivery_state='SENDING'")) {
            p.setString(1, state);
            p.setLong(2, employeeId);
            p.setString(3, token);
            if (p.executeUpdate() != 1) throw new IllegalStateException("Welcome email delivery state not confirmed");
        } catch (SQLException e) {
            throw new IllegalStateException("Welcome email state database operation failed");
        }
    }
}
