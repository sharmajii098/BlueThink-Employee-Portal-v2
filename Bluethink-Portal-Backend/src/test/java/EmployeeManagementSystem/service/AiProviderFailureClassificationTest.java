package EmployeeManagementSystem.service;

import org.junit.jupiter.api.Test;
import java.net.http.HttpTimeoutException;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

class AiProviderFailureClassificationTest {

    @Test
    void rateLimitIsTemporaryUnavailable() {

        var failure=AiProviderFailure.fromHttp(429);

        assertEquals(
            AiProviderFailure.Kind.RATE_LIMIT,
            failure.kind());

        assertEquals(503,failure.httpStatus());
    }

    @Test
    void credentialsAreClassifiedSafely() {

        for(int status:new int[]{401,403}) {

            var failure=AiProviderFailure.fromHttp(status);

            assertEquals(
                AiProviderFailure.Kind.CONFIGURATION,
                failure.kind());

            assertEquals(502,failure.httpStatus());
            assertNull(failure.getCause());
        }
    }

    @Test
    void upstreamOutagesAreClassified() {

        for(int status:new int[]{500,502,503}) {

            var failure=AiProviderFailure.fromHttp(status);

            assertEquals(
                AiProviderFailure.Kind.UNAVAILABLE,
                failure.kind());

            assertEquals(503,failure.httpStatus());
        }
    }

    @Test
    void timeoutReturnsGatewayTimeout() {

        for(var failure:new AiProviderFailure[] {

            AiProviderFailure.fromHttp(408),

            AiProviderFailure.fromHttp(504),

            AiProviderFailure.fromTransport(
                new TimeoutException()),

            AiProviderFailure.fromTransport(
                new ExecutionException(
                    new HttpTimeoutException(
                        "Synthetic timeout")))

        }) {

            assertEquals(
                AiProviderFailure.Kind.TIMEOUT,
                failure.kind());

            assertEquals(504,failure.httpStatus());
        }
    }

    @Test
    void invalidProviderResponseIsRejected() {

        var failure=AiProviderFailure.fromHttp(400);

        assertEquals(
            AiProviderFailure.Kind.INVALID_RESPONSE,
            failure.kind());

        assertEquals(502,failure.httpStatus());
    }

    @Test
    void sensitiveTransportDetailsAreNotRetained() {

        var failure=AiProviderFailure.fromTransport(
            new IOException(
                "Synthetic-secret-credential"));

        assertEquals(
            AiProviderFailure.Kind.CONNECTION,
            failure.kind());

        assertFalse(failure.getMessage()
            .contains("Synthetic-secret-credential"));

        assertNull(failure.getCause());
    }

    @Test
    void interruptedRequestsAreNotProviderOutages() {

        var failure=AiProviderFailure.fromTransport(
            new InterruptedException());

        assertEquals(
            AiProviderFailure.Kind.INTERRUPTED,
            failure.kind());

        assertFalse(failure.countsTowardCircuit());
        assertEquals(503,failure.httpStatus());
    }

    @Test
    void providerFailuresRemainBackwardCompatible() {

        for(var kind:AiProviderFailure.Kind.values()) {

            assertInstanceOf(
                AiModelUnavailableException.class,
                new AiProviderFailure(kind));
        }
    }

    @Test
    void providerOutageStillOpensCircuit() {

        var breaker=new AiModelCircuitBreaker(3,30);

        for(int i=0;i<3;i++) {

            assertThrows(AiProviderFailure.class,
                ()->breaker.execute(()->{
                    throw AiProviderFailure.fromHttp(503);
                }));
        }

        assertThrows(
            AiModelCircuitOpenException.class,
            ()->breaker.execute(()->"not called"));
    }

    @Test
    void interruptionDoesNotOpenCircuit() {

        var breaker=new AiModelCircuitBreaker(3,30);

        for(int i=0;i<5;i++) {

            assertThrows(AiProviderFailure.class,
                ()->breaker.execute(()->{
                    throw new AiProviderFailure(
                        AiProviderFailure.Kind.INTERRUPTED);
                }));
        }

        assertEquals(
            "available",
            breaker.execute(()->"available"));
    }
}