/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.consumer

/**
 * Where the browser's answer to a Cloudflare sign-in comes back to, on platforms that can't take it from an App Link
 * (the desktop listens on a loopback address, see docs/PLAN.md §8.4). [listen] starts waiting for the answer at
 * [redirectUri] and calls [onAnswer] with the address the browser came back to, or with `null` when nothing came
 * before the listener gave up. It returns how to stop listening, or `null` when the platform answers another way
 * (Android's redirect activity hands the answer to [CloudflareSignIn.receive]). It throws [java.io.IOException] when it
 * can't listen, such as when the port is in use.
 */
fun interface SignInListener {
    fun listen(redirectUri: String, onAnswer: (String?) -> Unit): (() -> Unit)?

    companion object {
        /** No listener: the platform hands the answer over itself. */
        val None = SignInListener { _, _ -> null }
    }
}
