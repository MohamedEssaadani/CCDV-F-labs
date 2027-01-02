package dev.ccdf.lab03;

import java.time.Duration;

/**
 * What one request produced.
 *
 * @param answer the model's answer, only when the status is OK
 * @param detail why there is no answer, null when the status is OK
 */
record Call(Status status, Ticket answer, String detail, long inputTokens, long outputTokens, Duration latency) {

    enum Status {
        OK,
        /** The API answered, but with an unexpected stop_reason or output we cannot read. */
        MODEL_FAILURE,
        /** Rate limit, server or network error: says nothing about the model's accuracy. */
        API_ERROR
    }
}
