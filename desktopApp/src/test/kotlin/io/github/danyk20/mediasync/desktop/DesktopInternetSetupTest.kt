/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.sync.android.SetupFailure
import io.github.danyk20.mediasync.sync.android.SetupResult
import io.github.danyk20.mediasync.sync.android.SetupStep
import io.github.danyk20.mediasync.transport.rendezvous.HttpRequest
import io.github.danyk20.mediasync.transport.rendezvous.HttpResponse
import io.github.danyk20.mediasync.transport.rendezvous.WorkerDeployer
import io.github.danyk20.mediasync.transport.rendezvous.WorkerScript
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.IOException
import java.net.URLDecoder
import java.nio.file.Path
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** Setting up internet sync on a computer with the user's Cloudflare account, against Cloudflare as faked here. */
class DesktopInternetSetupTest {

    @TempDir
    lateinit var directory: Path

    private val graphs = TestGraphs()

    @AfterEach
    fun shutDownGraphs() = graphs.shutDown()

    private val script = WorkerScript(
        module = "export default {}".encodeToByteArray(),
        compatibilityDate = "2026-10-01",
        vars = emptyMap(),
        durableObjects = mapOf("PAIRS" to "PairMailbox"),
        rateLimits = emptyList(),
        crons = emptyList(),
        migrationTag = "v1",
    )
    private val tokens = mutableListOf<String>()
    private val requests = mutableListOf<HttpRequest>()

    /** What the network throws, if anything. */
    private var failure: Throwable? = null

    /** Cloudflare's answer to a path, or `null` for its default. */
    private var answer: (method: String, path: String) -> Pair<Int, String>? = { _, _ -> null }

    /** Health checks until the Worker answers. */
    private var unansweredHealthChecks = 0

    private fun setup(
        settings: io.github.danyk20.mediasync.core.datastore.SettingsRepository,
        receiver: io.github.danyk20.mediasync.sync.android.ConsumerReceiver,
        bundle: WorkerScript? = script,
    ) = DesktopInternetSetup(
        bundle = { bundle },
        deployer = { token ->
            tokens += token
            WorkerDeployer(token, { request ->
                requests += request
                failure?.let { throw it }
                val path = request.url.path.removePrefix("/client/v4/")
                if (path == "/v1/health") {
                    val status = if (unansweredHealthChecks-- > 0) 404 else 200
                    return@WorkerDeployer HttpResponse(status, emptyMap(), ByteArray(0))
                }
                val (status, result) = answer(request.method, path) ?: (200 to defaultResult(request.method, path))
                val body = if (status < 300) {
                    """{"success":true,"result":$result}"""
                } else {
                    """{"success":false,"errors":$result}"""
                }
                HttpResponse(status, emptyMap(), body.encodeToByteArray())
            })
        },
        settings = settings,
        receiver = receiver,
        startTimeoutMillis = 2_000,
        pollMillis = 10,
    )

    private fun defaultResult(method: String, path: String) = when {
        path == "accounts" -> """[{"id":"acc1"}]"""
        path.endsWith("/workers/scripts") && method == "GET" -> "[]"
        path.endsWith("/turn_keys") -> """{"uid":"u","key":"k"}"""
        path.endsWith("/workers/subdomain") -> """{"subdomain":"anna"}"""
        else -> "{}"
    }

    private val url = "https://mediasync-rendezvous.anna.workers.dev"

    @Test
    fun itDeploysWaitsForTheWorkerAndTurnsInternetSyncOn() = runBlocking<Unit> {
        val graph = graphs.create(directory)
        unansweredHealthChecks = 3
        val steps = mutableListOf<SetupStep>()

        val result = setup(graph.settings, graph.receiver).deploy("  token-123\n") { steps += it }

        result shouldBe SetupResult.Done(url, relay = true)
        steps.last() shouldBe SetupStep.STARTING
        tokens shouldBe listOf("token-123") // As pasted, without the spaces around it.
        graph.settings.rendezvousUrl.first() shouldBe url
    }

    @Test
    fun aTokenPastedWithLineBreaksOrInvisibleCharactersInItStillWorks() = runBlocking<Unit> {
        val graph = graphs.create(directory)

        // Copied from a web page: a line break, a zero-width space and a no-break space inside the token.
        val result = setup(graph.settings, graph.receiver).deploy("Bearer token-\n12​3 \r\n") {}

        result shouldBe SetupResult.Done(url, relay = true)
        tokens shouldBe listOf("token-123")
    }

    @Test
    fun aTokenThatCantBeOneIsInvalidWithoutAskingCloudflare() = runBlocking<Unit> {
        val graph = graphs.create(directory)
        val setup = setup(graph.settings, graph.receiver)

        setup.deploy("tökén-123") {} shouldBe SetupResult.Failed(SetupFailure.INVALID_TOKEN)
        setup.deploy(" \n ") {} shouldBe SetupResult.Failed(SetupFailure.INVALID_TOKEN)
        requests shouldBe emptyList()
    }

    @Test
    fun aTokenCloudflareDoesntKnowIsSaidToBeInvalid() = runBlocking<Unit> {
        val graph = graphs.create(directory)
        answer = { _, path ->
            if (path == "accounts") 403 to """[{"code":9109,"message":"Invalid access token"}]""" else null
        }

        setup(graph.settings, graph.receiver).deploy("token-123") {} shouldBe
            SetupResult.Failed(SetupFailure.INVALID_TOKEN, "account: Invalid access token")
        graph.settings.rendezvousUrl.first() shouldBe null
    }

    @Test
    fun aTokenThatMayNotEditWorkersSaysSo() = runBlocking<Unit> {
        val graph = graphs.create(directory)
        answer = { method, path ->
            if (method == "PUT" && path.endsWith("/scripts/mediasync-rendezvous")) {
                403 to """[{"code":10000,"message":"Authentication error"}]"""
            } else {
                null
            }
        }

        val result = setup(graph.settings, graph.receiver).deploy("token-123") {}

        (result as SetupResult.Failed).reason shouldBe SetupFailure.NOT_ALLOWED
    }

    @Test
    fun aWorkerSlowToStartIsKeptForLater() = runBlocking<Unit> {
        val graph = graphs.create(directory)
        unansweredHealthChecks = Int.MAX_VALUE

        setup(graph.settings, graph.receiver).deploy("token-123") {} shouldBe
            SetupResult.Failed(SetupFailure.NOT_STARTED)
        graph.settings.rendezvousUrl.first() shouldBe url
    }

    @Test
    fun withoutANetworkItSaysCloudflareCantBeReached() = runBlocking<Unit> {
        val graph = graphs.create(directory)
        val offline = DesktopInternetSetup(
            bundle = { script },
            deployer = { WorkerDeployer(it, { throw IOException("No network") }) },
            settings = graph.settings,
            receiver = graph.receiver,
        )

        offline.deploy("token-123") {} shouldBe SetupResult.Failed(SetupFailure.OFFLINE)
    }

    @Test
    fun anUnexpectedErrorIsAFailureNotACrashAndNeverShowsTheToken() = runBlocking<Unit> {
        val graph = graphs.create(directory)
        failure = IllegalStateException("Broken answer for Bearer token-123")

        val result = setup(graph.settings, graph.receiver).deploy("token-123") {}

        result shouldBe SetupResult.Failed(SetupFailure.REFUSED, "IllegalStateException")
        result.toString() shouldNotContain "token-123"
    }

    @Test
    fun theTokenPageAsksForWorkersAndTheRelay() {
        val url = URLDecoder.decode(DesktopInternetSetup.TOKEN_URL, Charsets.UTF_8)

        url shouldContain "https://dash.cloudflare.com/profile/api-tokens?permissionGroupKeys="
        url shouldContain """{"key":"workers_scripts","type":"edit"}"""
        url shouldContain "name=MediaSync"
    }

    @Test
    fun theAppCarriesTheWorkerAsResources() = runBlocking<Unit> {
        val graph = graphs.create(directory)

        DesktopInternetSetup(graph.settings, graph.receiver).available() shouldBe true
    }

    @Test
    fun aBuildWithoutTheWorkerOffersOnlyAnAddress() = runBlocking<Unit> {
        val graph = graphs.create(directory)

        setup(graph.settings, graph.receiver, bundle = null).available() shouldBe false
    }
}
