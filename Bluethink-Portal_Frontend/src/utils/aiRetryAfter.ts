/**
 * Retry-After handling for the BlueThink AI chat API.
 *
 * The backend emits integer delay-seconds.
 * No timers, network calls or automatic retries
 * are performed by this utility.
 */

export const DEFAULT_RATE_LIMIT_SECONDS = 60;

export const MAX_SUPPORTED_RETRY_AFTER_SECONDS =
    86_400;

function readRetryAfter(headers: unknown): unknown {

    if (
        headers === null ||
        typeof headers !== "object"
    ) {
        return undefined;
    }

    const candidate = headers as Record<string, unknown>;

    try {

        // Supports AxiosHeaders and native Headers.
        if (typeof candidate.get === "function") {

            return candidate.get.call(
                headers,
                "retry-after"
            );
        }

        const matches = Object.entries(candidate)
            .filter(
                ([name]) =>
                    name.toLowerCase() === "retry-after"
            );

        if (matches.length !== 1) {
            return undefined;
        }

        return matches[0][1];

    } catch {

        return undefined;
    }
}

/**
 * Parses the integer delay-seconds format used
 * by the application backend.
 */
export function parseRetryAfterSeconds(
    value: unknown
): number | null {

    let seconds: number;

    if (typeof value === "number") {

        seconds = value;

    } else if (typeof value === "string") {

        const normalized = value.trim();

        if (!/^[0-9]{1,10}$/.test(normalized)) {
            return null;
        }

        seconds = Number(normalized);

    } else {

        return null;
    }

    if (
        !Number.isSafeInteger(seconds) ||
        seconds < 0 ||
        seconds > MAX_SUPPORTED_RETRY_AFTER_SECONDS
    ) {
        return null;
    }

    // Prevent an immediate resubmission loop.
    return Math.max(1, seconds);
}

/**
 * Returns a cooldown duration only for supported
 * rate-limit and service-capacity responses.
 */
export function cooldownSecondsForResponse(
    status: unknown,
    headers: unknown
): number | null {

    if (status !== 429 && status !== 503) {
        return null;
    }

    const seconds = parseRetryAfterSeconds(
        readRetryAfter(headers)
    );

    if (status === 429) {

        return seconds ?? DEFAULT_RATE_LIMIT_SECONDS;
    }

    // A general 503 without Retry-After must not
    // create an arbitrary client-side lockout.
    return seconds;
}

/**
 * Works with timestamps from the same clock.
 * Prefer performance.now() for browser countdowns.
 */
export function cooldownRemainingSeconds(
    deadlineMs: number,
    nowMs: number
): number {

    if (
        !Number.isFinite(deadlineMs) ||
        !Number.isFinite(nowMs)
    ) {
        return 0;
    }

    return Math.max(
        0,
        Math.ceil((deadlineMs - nowMs) / 1000)
    );
}

export function formatCooldown(
    seconds: number
): string {

    const safeSeconds =
        Number.isFinite(seconds)
            ? Math.max(0, Math.ceil(seconds))
            : 0;

    const minutes = Math.floor(safeSeconds / 60);

    const remaining = safeSeconds % 60;

    return (
        String(minutes).padStart(2, "0") +
        ":" +
        String(remaining).padStart(2, "0")
    );
}

/**
 * One cooldown per mounted AI chat provider.
 *
 * Uses a monotonic clock, never submits a message,
 * and performs no network operations.
 */
export class AiChatCooldown {

    private deadlineMs: number | null = null;

    private readonly clock: () => number;

    constructor(clock: () => number = () => performance.now()) {

        this.clock = clock;
    }

    begin(status: unknown, headers: unknown): number {

        const seconds =
            cooldownSecondsForResponse(status, headers);

        if (seconds === null) {
            return 0;
        }

        const now = this.clock();

        const nextDeadline = now + seconds * 1000;

        // A later response must never shorten
        // an already active cooldown.
        this.deadlineMs = Math.max(
            this.deadlineMs ?? nextDeadline,
            nextDeadline
        );

        return this.remainingSeconds();
    }

    remainingSeconds(): number {

        if (this.deadlineMs === null) {
            return 0;
        }

        const remaining = cooldownRemainingSeconds(
            this.deadlineMs,
            this.clock()
        );

        if (remaining === 0) {
            this.deadlineMs = null;
        }

        return remaining;
    }

    clear(): void {

        this.deadlineMs = null;
    }
}
