/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.background

/** The two kinds of background request iOS offers: a long one for a sync, and a short one for a quick start. */
enum class RequestKind { PROCESSING, REFRESH }

/**
 * One background request to submit: no earlier than [earliestBeginMillis] (epoch milliseconds), and with the device
 * conditions it asks iOS to wait for ([needsNetwork], [needsPower]).
 */
data class RequestSpec(
    val kind: RequestKind,
    val earliestBeginMillis: Long,
    val needsNetwork: Boolean,
    val needsPower: Boolean,
)

/**
 * What to ask iOS for after a background run. iOS decides when a request runs, so these are earliest times, not
 * schedules: a request is best effort, and the next run follows the result of this one.
 */
object BackgroundPlan {
    const val PROCESSING_DELAY_MILLIS = 60 * 60 * 1000L
    const val PROCESSING_DONE_DELAY_MILLIS = 6 * PROCESSING_DELAY_MILLIS
    const val REFRESH_DELAY_MILLIS = 15 * 60 * 1000L

    /**
     * The requests after [result]: nothing when the iPhone is not paired or has no photo access (the app asks again
     * when it opens). After a finished sync the next long run is six hours away; a run that was stopped or failed asks
     * for one in an hour, and an incomplete one also a short refresh. With [onlyWhileCharging], the long run waits for
     * power. With [manualOnly] (manual sync only) there is no request at all.
     */
    fun nextRequests(
        result: BackgroundResult,
        nowMillis: Long,
        onlyWhileCharging: Boolean,
        manualOnly: Boolean = false,
    ): List<RequestSpec> {
        if (manualOnly) return emptyList()
        val refresh = RequestSpec(
            RequestKind.REFRESH,
            nowMillis + REFRESH_DELAY_MILLIS,
            needsNetwork = true,
            needsPower = false,
        )
        return when (result) {
            BackgroundResult.NOT_PAIRED, BackgroundResult.NO_ACCESS -> emptyList()

            BackgroundResult.DONE -> listOf(processing(nowMillis + PROCESSING_DONE_DELAY_MILLIS, onlyWhileCharging))

            BackgroundResult.INCOMPLETE ->
                listOf(processing(nowMillis + PROCESSING_DELAY_MILLIS, onlyWhileCharging), refresh)

            BackgroundResult.NO_WIFI, BackgroundResult.FAILED ->
                listOf(processing(nowMillis + PROCESSING_DELAY_MILLIS, onlyWhileCharging))
        }
    }

    /**
     * The request asked for when the app goes to the background: a long run in an hour, in case none is pending. None
     * with [manualOnly].
     */
    fun afterBackground(nowMillis: Long, onlyWhileCharging: Boolean, manualOnly: Boolean = false): List<RequestSpec> =
        if (manualOnly) emptyList() else listOf(processing(nowMillis + PROCESSING_DELAY_MILLIS, onlyWhileCharging))

    private fun processing(earliestBeginMillis: Long, onlyWhileCharging: Boolean) = RequestSpec(
        RequestKind.PROCESSING,
        earliestBeginMillis,
        needsNetwork = true,
        needsPower = onlyWhileCharging,
    )
}
