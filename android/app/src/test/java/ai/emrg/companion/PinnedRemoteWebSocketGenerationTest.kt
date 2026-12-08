package ai.emrg.companion

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Test

class PinnedRemoteWebSocketGenerationTest {
    private class Credentials : CredentialStore {
        override fun put(alias: String, credential: String) = Unit
        override fun get(alias: String): String = "test-credential"
        override fun delete(alias: String) = Unit
    }

    private class Socket(private val request: Request) : WebSocket {
        val sentTextFrames = mutableListOf<String>()
        var cancelled = false
        override fun request(): Request = request
        override fun queueSize(): Long = 0
        override fun send(text: String): Boolean = true.also { sentTextFrames += text }
        override fun send(bytes: ByteString): Boolean = true
        override fun close(code: Int, reason: String?): Boolean = true
        override fun cancel() { cancelled = true }
    }

    private class Factory : RemoteWebSocketFactory {
        val listeners = mutableListOf<WebSocketListener>()
        val sockets = mutableListOf<Socket>()
        override fun open(client: OkHttpClient, request: Request, listener: WebSocketListener): WebSocket {
            listeners += listener
            return Socket(request).also(sockets::add)
        }
    }

    @Test
    fun staleOnOpenCancelsOldSocketWithoutStartingAuthentication() {
        val certificateStream = javaClass.classLoader!!.getResourceAsStream("companion-test-cert.pem")
            ?: throw AssertionError("test certificate fixture missing")
        val certificate = certificateStream.use {
            java.security.cert.CertificateFactory.getInstance("X.509")
                .generateCertificate(it) as java.security.cert.X509Certificate
        }
        val host = PairedHost(
            endpoint = "wss://host.example",
            hostFingerprintSha256 = PinnedRemoteWebSocket.certificateFingerprint(certificate),
            deviceId = "android-generation-open-test",
            credentialAlias = "credential",
            scopes = setOf(PairingScope.SEND_CHAT),
            approvedWorkspaceId = "workspace-approved",
            approvedCwd = "/approved",
        )
        val states = mutableListOf<RemoteSocketState>()
        val factory = Factory()
        val remote = PinnedRemoteWebSocket(
            credentialStore = Credentials(),
            listener = object : RemoteSocketListener {
                override fun onState(state: RemoteSocketState, safeMessage: String?) {
                    states += state
                }
                override fun onFrame(frame: ProtocolFrame) = Unit
            },
            webSocketFactory = factory,
        )

        remote.connect(host)
        val oldListener = factory.listeners.single()
        val oldSocket = factory.sockets.single()
        remote.connect(host)
        val stateCountAfterReconnect = states.size

        val staleUpgrade = Response.Builder()
            .request(oldSocket.request())
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .code(101)
            .message("Switching Protocols")
            .build()
        oldListener.onOpen(oldSocket, staleUpgrade)

        assertEquals("A replaced socket must be cancelled when its delayed onOpen arrives", true, oldSocket.cancelled)
        assertEquals("A stale onOpen must not send an auth frame", 0, oldSocket.sentTextFrames.size)
        assertEquals(stateCountAfterReconnect, states.size)
        assertEquals(RemoteSocketState.CONNECTING, states.last())
    }

    @Test
    fun callbacksFromReplacedSocketCannotMutateTheNewConnectionGeneration() {
        val certificateStream = javaClass.classLoader!!.getResourceAsStream("companion-test-cert.pem")
            ?: throw AssertionError("test certificate fixture missing")
        val certificate = certificateStream.use {
            java.security.cert.CertificateFactory.getInstance("X.509")
                .generateCertificate(it) as java.security.cert.X509Certificate
        }
        val host = PairedHost(
            endpoint = "wss://host.example",
            hostFingerprintSha256 = PinnedRemoteWebSocket.certificateFingerprint(certificate),
            deviceId = "android-generation-test",
            credentialAlias = "credential",
            scopes = setOf(PairingScope.SEND_CHAT),
            approvedWorkspaceId = "workspace-approved",
            approvedCwd = "/approved",
        )
        val states = mutableListOf<RemoteSocketState>()
        var receivedFrames = 0
        val listener = object : RemoteSocketListener {
            override fun onState(state: RemoteSocketState, safeMessage: String?) {
                states += state
            }
            override fun onFrame(frame: ProtocolFrame) {
                receivedFrames += 1
            }
        }
        val factory = Factory()
        val remote = PinnedRemoteWebSocket(
            credentialStore = Credentials(),
            listener = listener,
            webSocketFactory = factory,
        )

        remote.connect(host)
        val oldListener = factory.listeners.single()
        val oldSocket = factory.sockets.first()
        remote.connect(host)
        val activeSocket = factory.sockets.last()
        assertEquals(2, factory.listeners.size)
        assertEquals(RemoteSocketState.CONNECTING, states.last())
        val stateCountAfterReconnect = states.size

        // Every asynchronous callback family must be fenced by the captured generation.
        oldListener.onClosing(oldSocket, 1008, "stale credential revoked")
        oldListener.onFailure(oldSocket, IllegalStateException("stale socket failure"), null)
        oldListener.onMessage(oldSocket, "stale binary frame".encodeUtf8())
        oldListener.onMessage(oldSocket, "{not-json}")
        oldListener.onMessage(oldSocket, """{"type":"status.result","request_id":"stale-request"}""")

        assertEquals(
            "Callbacks from a replaced socket must not mutate the active connection state",
            RemoteSocketState.CONNECTING,
            states.last(),
        )
        assertEquals(stateCountAfterReconnect, states.size)
        assertEquals("Stale frames must not reach application subscribers", 0, receivedFrames)
        // The current socket remains the one owned by the active generation.
        assertEquals(activeSocket, factory.sockets.last())
    }
}
