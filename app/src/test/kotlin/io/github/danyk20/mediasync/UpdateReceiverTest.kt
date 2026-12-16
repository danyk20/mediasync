/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync

import android.content.Context
import dev.zacsweers.metro.createGraphFactory
import io.github.danyk20.mediasync.feature.diagnostics.UpdateResultReceiver
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The system calls the manifest's UpdateResultReceiver after an in-app install. Robolectric builds it through the app's
 * component factory, which can only do so when the app graph contributes it to its receiver map. Without that, the
 * process dies on the install's result (the emulator crash that this test guards against).
 */
@RunWith(RobolectricTestRunner::class)
class UpdateReceiverTest {
    @Test
    fun theAppGraphProvidesTheUpdateResultReceiver() {
        val context: Context = RuntimeEnvironment.getApplication()
        val graph = createGraphFactory<AppGraph.Factory>().create(context)

        val provider = graph.receiverProviders[UpdateResultReceiver::class]
        checkNotNull(provider) { "the app graph doesn't contribute UpdateResultReceiver to its receivers" }
        provider().shouldBeInstanceOf<UpdateResultReceiver>()
    }
}
