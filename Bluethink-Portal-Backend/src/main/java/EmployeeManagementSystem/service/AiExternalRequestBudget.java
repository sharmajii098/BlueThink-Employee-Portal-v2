package EmployeeManagementSystem.service;

import java.time.Duration;
import java.util.Objects;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Request-local budget for synchronous external AI calls.
 * Does not transfer authentication or start worker threads.
 */
public final class AiExternalRequestBudget {

    private static final ThreadLocal<Budget> CURRENT =
        new ThreadLocal<>();

    private static final Duration DEFAULT_BUDGET =
        Duration.ofSeconds(45);

    private record Budget(
        long started,
        long duration,
        LongSupplier clock
    ) {}

    private AiExternalRequestBudget() {}

    public static final class DeadlineExceededException
        extends RuntimeException {

        public DeadlineExceededException() {
            super("AI external request budget exhausted");
        }
    }

    public static <T> T execute(Supplier<T> action) {
        return execute(
            DEFAULT_BUDGET,System::nanoTime,action);
    }

    static <T> T execute(
        Duration duration,
        LongSupplier clock,
        Supplier<T> action
    ) {
        Objects.requireNonNull(duration);
        Objects.requireNonNull(clock);
        Objects.requireNonNull(action);

        if(duration.isZero() || duration.isNegative()
            || duration.compareTo(
                Duration.ofSeconds(120))>0) {
            throw new IllegalArgumentException(
                "Invalid AI request budget");
        }

        // Nested operations cannot reset the parent budget.
        if(CURRENT.get()!=null)
            return action.get();

        CURRENT.set(new Budget(
            clock.getAsLong(),
            duration.toNanos(),
            clock));

        try {
            return action.get();
        } finally {
            CURRENT.remove();
        }
    }

    public static Duration limit(Duration requested) {

        Objects.requireNonNull(requested);

        if(requested.isNegative() || requested.isZero())
            throw new IllegalArgumentException(
                "Invalid provider timeout");

        Budget budget=CURRENT.get();

        if(budget==null) return requested;

        long elapsed=
            budget.clock().getAsLong()-budget.started();

        long remaining=
            budget.duration()-Math.max(0L,elapsed);

        if(remaining<=0)
            throw new DeadlineExceededException();

        return Duration.ofNanos(
            Math.min(requested.toNanos(),remaining));
    }
}