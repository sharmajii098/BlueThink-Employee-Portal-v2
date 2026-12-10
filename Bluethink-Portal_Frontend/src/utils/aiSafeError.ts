/**
 * Fixed public messages for conversational AI failures.
 *
 * Never accept or display provider response bodies,
 * exception messages, stack traces, credentials,
 * database details or internal service URLs.
 *
 * Cooldown handling remains separate.
 */

const GENERIC_FAILURE =
    "AI request could not be completed. Please try again later.";

export function safeAiChatError(
    status: unknown,
    code: unknown = undefined
): string {

    // Provider codes are accepted only with their expected
    // HTTP status. Never display a server-supplied message.
    if (status === 502) {
        switch (code) {
            case "PROVIDER_CONFIGURATION":
                return "AI provider configuration requires administrator attention.";
            case "PROVIDER_INVALID_RESPONSE":
                return "AI returned an invalid response. Please try again later.";
            case "PROVIDER_CONNECTION":
                return "AI provider connection failed. Please try again later.";
        }
    }

    if (status === 503) {
        switch (code) {
            case "PROVIDER_RATE_LIMIT":
                return "AI provider is temporarily rate limited. Your question is preserved; please try again later.";
            case "PROVIDER_UNAVAILABLE":
                return "AI provider is temporarily unavailable. Your question is preserved.";
            case "PROVIDER_INTERRUPTED":
                return "AI request was interrupted. Your question is preserved; please try again.";
        }
    }

    if (status === 504 && code === "PROVIDER_TIMEOUT") {
        return "AI provider request timed out. Your question is preserved; please try again.";
    }

    switch (status) {

        case 400:
            return "Please check your question and avoid sharing sensitive information.";

        case 401:
            return "Your session has expired. Please sign in again.";

        case 403:
            return "You do not have permission to access this information.";

        case 413:
            return "Your AI request is too large. Please shorten your question.";

        case 422:
            return "Your question could not be processed. Please check it and try again.";

        case 429:
            return "Too many AI requests. Please wait before trying again.";

        case 502:
            return "AI service could not complete your request. Please try again later.";

        case 503:
            return "AI model is busy or temporarily unavailable. Your question is preserved; please try again later.";

        case 504:
            return "AI request timed out. Your question is preserved; please try again later.";

        case 500:
            return GENERIC_FAILURE;
    }

    // An unknown HTTP response must not be mistaken
    // for a different client-side error.
    if (status !== undefined && status !== null) {

        return GENERIC_FAILURE;
    }

    switch (code) {

        case "ECONNABORTED":
        case "ETIMEDOUT":
            return "AI request timed out. Your question is preserved; please try again later.";

        case "ERR_NETWORK":
            return "Unable to connect to BlueThink AI. Please check your connection and try again.";

        case "ERR_CANCELED":
            return "Request cancelled. Your question is preserved in the input.";

        case "AI_INVALID_RESPONSE":
            return "AI returned an unsupported response. Please try again later.";

        default:
            return GENERIC_FAILURE;
    }
}