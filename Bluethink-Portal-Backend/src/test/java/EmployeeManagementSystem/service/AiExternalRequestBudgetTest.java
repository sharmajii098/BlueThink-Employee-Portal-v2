package EmployeeManagementSystem.service;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AiExternalRequestBudgetTest {

    @Test
    void standaloneProviderRetainsConfiguredTimeout() {
        assertEquals(Duration.ofSeconds(35),
            AiExternalRequestBudget.limit(
                Duration.ofSeconds(35)));
    }

    @Test
    void sequentialCallsShareRemainingBudget() {

        AtomicLong clock=new AtomicLong(0);

        AiExternalRequestBudget.execute(
            Duration.ofSeconds(45),clock::get,()->{

                assertEquals(Duration.ofSeconds(35),
                    AiExternalRequestBudget.limit(
                        Duration.ofSeconds(35)));

                clock.set(
                    Duration.ofSeconds(30).toNanos());

                assertEquals(Duration.ofSeconds(15),
                    AiExternalRequestBudget.limit(
                        Duration.ofSeconds(35)));

                return null;
            });
    }

    @Test
    void expiredBudgetRejectsAdditionalRequests() {

        AtomicLong clock=new AtomicLong(0);

        AiExternalRequestBudget.execute(
            Duration.ofSeconds(45),clock::get,()->{

                clock.set(
                    Duration.ofSeconds(46).toNanos());

                assertThrows(
                    AiExternalRequestBudget
                        .DeadlineExceededException.class,
                    ()->AiExternalRequestBudget.limit(
                        Duration.ofSeconds(35)));

                return null;
            });
    }

    @Test
    void nestedOperationsCannotResetBudget() {

        AtomicLong clock=new AtomicLong(0);

        AiExternalRequestBudget.execute(
            Duration.ofSeconds(45),clock::get,()->{

                clock.set(
                    Duration.ofSeconds(40).toNanos());

                return AiExternalRequestBudget.execute(
                    ()->{
                        assertEquals(
                            Duration.ofSeconds(5),
                            AiExternalRequestBudget.limit(
                                Duration.ofSeconds(35)));
                        return null;
                    });
            });
    }

    @Test
    void requestBudgetIsRemovedAfterFailure() {

        assertThrows(IllegalStateException.class,
            ()->AiExternalRequestBudget.execute(()->{
                throw new IllegalStateException(
                    "Synthetic failure");
            }));

        assertEquals(Duration.ofSeconds(35),
            AiExternalRequestBudget.limit(
                Duration.ofSeconds(35)));
    }

    @Test
    void localDeadlineDoesNotOpenProviderCircuit() {

        var breaker=new AiModelCircuitBreaker(1,30);

        assertThrows(
            AiExternalRequestBudget
                .DeadlineExceededException.class,
            ()->breaker.execute(()->{
                throw new AiExternalRequestBudget
                    .DeadlineExceededException();
            }));

        assertEquals("CLOSED",breaker.snapshot().state());
        assertEquals(0,
            breaker.snapshot().consecutiveFailures());
    }

    @Test
    void independentRequestsDoNotShareExpiredBudget() {

        AtomicLong clock=new AtomicLong(0);

        AiExternalRequestBudget.execute(
            Duration.ofSeconds(45),clock::get,()->{
                clock.set(
                    Duration.ofSeconds(60).toNanos());
                return null;
            });

        AiExternalRequestBudget.execute(
            Duration.ofSeconds(45),clock::get,()->{

                assertEquals(Duration.ofSeconds(35),
                    AiExternalRequestBudget.limit(
                        Duration.ofSeconds(35)));

                return null;
            });
    }
}