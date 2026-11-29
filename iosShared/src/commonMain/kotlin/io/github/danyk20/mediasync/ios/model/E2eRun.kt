/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

/** One step of the end-to-end test: a sync that sent [sent] files of [bytes] bytes, or a [Problem] it stopped with. */
sealed interface E2eStep {
    data class Done(val sent: Int, val bytes: Long) : E2eStep

    data class Problem(val text: String) : E2eStep
}

/** What the end-to-end test asks of the sender: pair with the receiver, then sync. */
interface E2eSyncPort {
    /** Pairs with the receiver whose pairing link is [link]; returns the problem text, or `null` when paired. */
    suspend fun pair(link: String): String?

    /** One sync run to the end. */
    suspend fun sync(): E2eStep
}

/** The end-to-end test's report, written as `e2e-result.json` for scripts/ios-e2e.sh to check. */
data class E2eReport(val paired: Boolean, val first: E2eStep.Done?, val second: E2eStep.Done?, val problem: String?) {
    /** The report as one line of JSON. */
    fun toJson(): String = buildString {
        append("{\"paired\":").append(paired)
        append(",\"first\":").append(first.toJsonOrNull())
        append(",\"second\":").append(second.toJsonOrNull())
        append(",\"problem\":").append(problem?.let { quoted(it) } ?: "null")
        append('}')
    }

    private fun E2eStep.Done?.toJsonOrNull(): String = if (this == null) "null" else "{\"sent\":$sent,\"bytes\":$bytes}"

    private companion object {
        const val HEX = 16
        const val UNICODE_ESCAPE_DIGITS = 4

        /** A JSON string: quotes, backslashes and control characters escaped. */
        fun quoted(text: String): String = buildString {
            append('"')
            text.forEach { c ->
                when {
                    c == '"' -> append("\\\"")
                    c == '\\' -> append("\\\\")
                    c == '\n' -> append("\\n")
                    c == '\r' -> append("\\r")
                    c == '\t' -> append("\\t")
                    c < ' ' -> append("\\u").append(c.code.toString(HEX).padStart(UNICODE_ESCAPE_DIGITS, '0'))
                    else -> append(c)
                }
            }
            append('"')
        }
    }
}

/**
 * The end-to-end sequence: pair with the link, sync once, then sync again, which must send nothing. A problem at any
 * step ends the sequence and is reported.
 */
suspend fun runEndToEnd(port: E2eSyncPort, link: String): E2eReport {
    val pairingProblem = port.pair(link)
    if (pairingProblem != null) return E2eReport(paired = false, first = null, second = null, problem = pairingProblem)
    val first = port.sync()
    // The second sync only runs after a successful first one: its nothing-to-send result is the point of the test.
    val second = if (first is E2eStep.Done) port.sync() else null
    val problem = (first as? E2eStep.Problem ?: second as? E2eStep.Problem)?.text
    return E2eReport(
        paired = true,
        first = first as? E2eStep.Done,
        second = second as? E2eStep.Done,
        problem = problem,
    )
}
