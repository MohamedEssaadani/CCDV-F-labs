package dev.ccdf.lab03;

/**
 * What one judge request produced.
 *
 * @param verdict the judge's answer, only when the status is OK
 * @param detail  why there is no verdict, null when the status is OK
 */
record JudgeCall(Call.Status status, Verdict verdict, String detail) {
}
