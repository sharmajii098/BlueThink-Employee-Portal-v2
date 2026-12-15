package EmployeeManagementSystem.messaging.kafka;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/** A dedicated relay thread; does not turn on unrelated scheduled jobs. */
@Component
public class EmployeeOutboxRelay implements SmartLifecycle {
    private static final Logger log = LoggerFactory.getLogger(EmployeeOutboxRelay.class);
    private final EmployeeCreationOutbox outbox;
    private final boolean enabled;
    private volatile ScheduledExecutorService executor;

    public EmployeeOutboxRelay(EmployeeCreationOutbox outbox,
            @Value("${bluethink.employee-outbox.relay-enabled:true}") boolean enabled) {
        this.outbox = outbox;
        this.enabled = enabled;
    }

    @Override public boolean isAutoStartup() { return enabled; }
    @Override public int getPhase() { return Integer.MAX_VALUE - 100; }
    @Override public boolean isRunning() { var e=executor; return e != null && !e.isShutdown(); }

    @Override public synchronized void start() {
        if (!enabled || isRunning()) return;
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "employee-outbox-relay"); t.setDaemon(true); return t;
        });
        executor.scheduleWithFixedDelay(() -> {
            try {
                for (int n=0; n<16 && !Thread.currentThread().isInterrupted(); n++) {
                    if (!outbox.dispatchOne()) break;
                }
            } catch (RuntimeException ex) {
                // No SQL arguments, recipient data or Kafka exception messages in logs.
                log.warn("Employee outbox relay deferred ({})", ex.getClass().getSimpleName());
            }
        }, 5, 2, TimeUnit.SECONDS);
    }

    @Override public synchronized void stop() {
        ScheduledExecutorService e=executor;
        if (e == null) return;
        e.shutdownNow();
        try { if (!e.awaitTermination(10, TimeUnit.SECONDS)) log.warn("Employee outbox relay still stopping"); }
        catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        finally { executor=null; }
    }
}
