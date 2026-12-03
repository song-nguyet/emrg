package ai.emrg.companion

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.Assert.assertEquals
import org.junit.Test

class PinnedRemoteWebSocketGenerationTest {
    private class Credentials : CredentialStore {
        override fun put(alias: String, credential: String) = Unit
        override fun get(alias: String): String = "test-credential"
        override fun delete(alias: String) = Unit
    }

    private class Socket(private val request: Request) : WebSocket {
        override fun request(): Request = request
        override fun queueSize(): Long = 0
        override fun send(text: String): Boolean = true
        override fun send(bytes: okio.ByteString): Boolean = true
        override fun close(code: Int, reason: String?): Boolean = true
        override fun cancel() = Unit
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
    fun callbackFromReplacedSocketCannotCloseTheNewConnectionGeneration() {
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
        val listener = object : RemoteSocketListener {
            override fun onState(state: RemoteSocketState, safeMessage: String?) {
                states += state
            }
            override fun onFrame(frame: ProtocolFrame) = Unit
        }
        val factory = Factory()
        val remote = PinnedRemoteWebSocket(
            credentialStore = Credentials(),
            listener = listener,
            webSocketFactory = factory,
        )

        remote.connect(host)
        val oldListener = factory.listeners.single()
        remote.connect(host)
        assertEquals(2, factory.listeners.size)
        assertEquals(RemoteSocketState.CONNECTING, states.last())

        oldListener.onClosing(factory.sockets.first(), 1008, "stale credential revoked")

        assertEquals(
            "A callback from the replaced socket must not mutate the active connection state",
            RemoteSocketState.CONNECTING,
            states.last(),
        )
        assertEquals(2, states.count { it == RemoteSocketState.CONNECTING })
    }
}
