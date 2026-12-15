package EmployeeManagementSystem.messaging.kafka;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** At-least-once publication. The welcome-email ledger handles redelivery. */
@Service
public class EmployeeCreationOutbox {
    private final DataSource dataSource;
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, EmployeeEvent> kafka;
    private final TransactionTemplate relayTransaction;

    public EmployeeCreationOutbox(DataSource dataSource,
            KafkaTemplate<String, EmployeeEvent> kafka, PlatformTransactionManager transactionManager) {
        this.dataSource = Objects.requireNonNull(dataSource);
        this.jdbc = new JdbcTemplate(dataSource);
        this.kafka = Objects.requireNonNull(kafka);
        this.relayTransaction = new TransactionTemplate(transactionManager);
        this.relayTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.relayTransaction.setTimeout(90);
    }

    /** Must participate in the caller's employee transaction; no independent connection. */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void enqueue(EmployeeEvent event) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.hasResource(dataSource)
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Employee event requires the employee write transaction");
        }
        if (event == null || event.getEmployeeId() == null || event.getEmployeeId() <= 0) {
            throw new IllegalArgumentException("Invalid employee event identity");
        }
        if (jdbc.update("INSERT INTO employee_created_outbox (employee_id,full_name,email) VALUES (?,?,?)",
                event.getEmployeeId(), event.getFullName(), event.getEmail()) != 1) {
            throw new IllegalStateException("Employee event was not recorded");
        }
    }

    private record Pending(long id, String name, String email, int attempts) {}

    /** One short independent transaction locks one due row, never an employee row. */
    public boolean dispatchOne() {
        return Boolean.TRUE.equals(relayTransaction.execute(status -> {
            if (!TransactionSynchronizationManager.hasResource(dataSource)) {
                throw new IllegalStateException("Outbox relay transaction has no shared data source");
            }
            List<Pending> due = jdbc.query("""
                    SELECT employee_id, full_name, email, attempt_count
                    FROM employee_created_outbox
                    WHERE delivery_state='PENDING' AND next_attempt_at <= CURRENT_TIMESTAMP(6)
                    ORDER BY next_attempt_at, employee_id LIMIT 1 FOR UPDATE SKIP LOCKED
                    """, (rs, row) -> new Pending(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4)));
            if (due.isEmpty()) return false;
            Pending p = due.get(0);
            // Kafka clients in use default to acks=all. Reject an explicitly weaker policy.
            if (kafka.isTransactional()) {
                throw new IllegalStateException("Outbox relay requires a nontransactional acknowledged Kafka producer");
            }
            Object configuredAcks = kafka.getProducerFactory().getConfigurationProperties().get("acks");
            if (configuredAcks != null && !"all".equalsIgnoreCase(configuredAcks.toString())
                    && !"-1".equals(configuredAcks.toString())) {
                throw new IllegalStateException("Employee outbox requires Kafka acks=all");
            }
            try {
                var result = kafka.send(KafkaTopicConfig.EMPLOYEE_CREATED_TOPIC, Long.toString(p.id()),
                        new EmployeeEvent(p.id(), p.name(), p.email())).get(10, TimeUnit.SECONDS);
                if (result == null || result.getRecordMetadata() == null
                        || result.getRecordMetadata().offset() < 0) {
                    throw new IllegalStateException("Kafka acknowledgement missing");
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                // Roll back; shutdown must never mark a possibly published event complete.
                throw new IllegalStateException("Employee outbox relay interrupted");
            } catch (ExecutionException | TimeoutException | RuntimeException ex) {
                int seconds = Math.min(300, 2 << Math.min(8, p.attempts()));
                int updated = jdbc.update("""
                        UPDATE employee_created_outbox SET attempt_count=LEAST(attempt_count+1,2147483647),
                        next_attempt_at=TIMESTAMPADD(SECOND, ?, CURRENT_TIMESTAMP(6)), last_failure='KAFKA_NOT_CONFIRMED'
                        WHERE employee_id=? AND delivery_state='PENDING'
                        """, seconds, p.id());
                if (updated != 1) throw new IllegalStateException("Outbox retry state not recorded");
                return true;
            }
            // A crash between acknowledgement and this commit can cause a replay, not a lost event.
            // Keep only the ID and delivery metadata once the payload is no longer needed.
            int updated = jdbc.update("""
                    UPDATE employee_created_outbox SET delivery_state='PUBLISHED',
                    published_at=CURRENT_TIMESTAMP(6), attempt_count=LEAST(attempt_count+1,2147483647),
                    full_name=NULL,email=NULL,last_failure=NULL
                    WHERE employee_id=? AND delivery_state='PENDING'
                    """, p.id());
            if (updated != 1) throw new IllegalStateException("Outbox acknowledgement not recorded");
            return true;
        }));
    }
}
