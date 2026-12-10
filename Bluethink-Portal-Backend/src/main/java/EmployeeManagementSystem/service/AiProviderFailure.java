package EmployeeManagementSystem.service;

public final class AiProviderFailure
        extends AiModelUnavailableException {

    public enum Kind {
        RATE_LIMIT,
        CONFIGURATION,
        UNAVAILABLE,
        TIMEOUT,
        INVALID_RESPONSE,
        CONNECTION,
        INTERRUPTED
    }

    private final Kind kind;

    public AiProviderFailure(Kind kind) {

        super(message(kind), null);

        this.kind=kind;
    }

    public Kind kind() {
        return kind;
    }

    public static AiProviderFailure fromHttp(int status) {

        if(status==429)
            return new AiProviderFailure(Kind.RATE_LIMIT);

        if(status==401 || status==403)
            return new AiProviderFailure(Kind.CONFIGURATION);

        if(status==408 || status==504)
            return new AiProviderFailure(Kind.TIMEOUT);

        if(status>=500 && status<=599)
            return new AiProviderFailure(Kind.UNAVAILABLE);

        return new AiProviderFailure(Kind.INVALID_RESPONSE);
    }

    public static AiProviderFailure fromTransport(
            Throwable failure) {

        Throwable current=failure;

        for(int depth=0;
            current!=null && depth<16;
            depth++,current=current.getCause()) {

            if(current instanceof
                    java.net.http.HttpTimeoutException
                || current instanceof
                    java.util.concurrent.TimeoutException
                || current instanceof
                    java.net.SocketTimeoutException)

                return new AiProviderFailure(Kind.TIMEOUT);

            if(current instanceof InterruptedException)

                return new AiProviderFailure(Kind.INTERRUPTED);
        }

        return new AiProviderFailure(Kind.CONNECTION);
    }

    public int httpStatus() {

        return switch(kind) {

            case RATE_LIMIT, UNAVAILABLE,
                 INTERRUPTED -> 503;

            case TIMEOUT -> 504;

            case CONFIGURATION,
                 INVALID_RESPONSE,
                 CONNECTION -> 502;
        };
    }

    public boolean countsTowardCircuit() {
        return kind!=Kind.INTERRUPTED;
    }

    private static String message(Kind kind) {

        return switch(kind) {

            case RATE_LIMIT ->
                "AI provider is temporarily rate limited. Please try again later.";

            case CONFIGURATION ->
                "AI provider configuration requires administrator attention.";

            case UNAVAILABLE ->
                "AI provider is temporarily unavailable. Please try again later.";

            case TIMEOUT ->
                "AI provider request timed out. Please try again.";

            case INVALID_RESPONSE ->
                "AI provider returned an invalid response.";

            case CONNECTION ->
                "AI provider connection failed. Please try again later.";

            case INTERRUPTED ->
                "AI request was interrupted. Please try again.";
        };
    }
}