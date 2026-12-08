package ai.emrg.companion

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.CipherSuite
import okhttp3.Handshake
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.TlsVersion
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

class PinnedRemoteWebSocketTest {
    private class TestCredentialStore : CredentialStore {
        override fun put(alias: String, credential: String) = Unit
        override fun get(alias: String): String = "credential-test"
        override fun delete(alias: String) = Unit
    }

    private class RecordingWebSocket(private val request: Request) : WebSocket {
        val sentText = mutableListOf<String>()
        val closeCalls = mutableListOf<Pair<Int, String?>>()

        override fun request(): Request = request
        override fun queueSize(): Long = 0L
        override fun send(text: String): Boolean {
            sentText += text
            return true
        }
        override fun send(bytes: ByteString): Boolean = true
        override fun close(code: Int, reason: String?): Boolean {
            closeCalls += code to reason
            return true
        }
        override fun cancel() = Unit
    }

    private class RecordingWebSocketFactory : RemoteWebSocketFactory {
        lateinit var listener: WebSocketListener
        lateinit var webSocket: RecordingWebSocket

        override fun open(client: OkHttpClient, request: Request, listener: WebSocketListener): WebSocket {
            this.listener = listener
            webSocket = RecordingWebSocket(request)
            return webSocket
        }
    }
    private class EncodedCertificate(private val bytes: ByteArray) : Certificate("test") {
        override fun getEncoded(): ByteArray = bytes
        override fun verify(key: java.security.PublicKey) = Unit
        override fun verify(key: java.security.PublicKey, sigProvider: String) = Unit
        override fun toString(): String = "test certificate"
        override fun getPublicKey(): java.security.PublicKey? = null
    }

    @Test fun authSuccessRequiresProtocolAndApprovedWorkspace() {
        val host = PairedHost(
            endpoint = "wss://host.example",
            hostFingerprintSha256 = "AA:".repeat(31) + "AA",
            deviceId = "phone",
            credentialAlias = "cred",
            scopes = setOf(PairingScope.SEND_CHAT),
            approvedWorkspaceId = "workspace-expected",
            approvedCwd = "/approved"
        )
        val matching = ProtocolFrame.parse("""{"type":"auth.ok","protocol":"1.0","workspace_id":"workspace-expected","scopes":["chat.send"]}""")
        val wrongWorkspace = ProtocolFrame.parse("""{"type":"auth.ok","protocol":"1.0","workspace_id":"other","scopes":["chat.send"]}""")
        val missingProtocol = ProtocolFrame.parse("""{"type":"auth.ok","workspace_id":"workspace-expected","scopes":["chat.send"]}""")
        assertEquals(true, PinnedRemoteWebSocket.isValidAuthSuccess(matching, host))
        assertEquals(false, PinnedRemoteWebSocket.isValidAuthSuccess(wrongWorkspace, host))
        assertEquals(false, PinnedRemoteWebSocket.isValidAuthSuccess(missingProtocol, host))
        val missingScopes = ProtocolFrame.parse("""{"type":"auth.ok","protocol":"1.0","workspace_id":"workspace-expected"}""")
        val extraScope = ProtocolFrame.parse("""{"type":"auth.ok","protocol":"1.0","workspace_id":"workspace-expected","scopes":["chat.send","sessions.list"]}""")
        val duplicateScope = ProtocolFrame.parse("""{"type":"auth.ok","protocol":"1.0","workspace_id":"workspace-expected","scopes":["chat.send","chat.send"]}""")
        val desktopAlias = ProtocolFrame.parse("""{"type":"auth_ok","protocol":"1.0","workspace_id":"workspace-expected","scopes":["chat.send"]}""")
        assertEquals(false, PinnedRemoteWebSocket.isValidAuthSuccess(missingScopes, host))
        assertEquals(false, PinnedRemoteWebSocket.isValidAuthSuccess(extraScope, host))
        assertEquals(false, PinnedRemoteWebSocket.isValidAuthSuccess(duplicateScope, host))
        assertEquals(false, PinnedRemoteWebSocket.isValidAuthSuccess(desktopAlias, host))
        val numericProtocol = ProtocolFrame.parse("""{"type":"auth.ok","protocol":1.0,"workspace_id":"workspace-expected","scopes":["chat.send"]}""")
        val numericWorkspace = ProtocolFrame.parse("""{"type":"auth.ok","protocol":"1.0","workspace_id":123,"scopes":["chat.send"]}""")
        assertEquals(false, PinnedRemoteWebSocket.isValidAuthSuccess(numericProtocol, host))
        assertEquals(false, PinnedRemoteWebSocket.isValidAuthSuccess(numericWorkspace, host))
    }


    @Test fun authSuccessRequiresExactReadOnlyScopeSet() {
        val host = PairedHost(
            endpoint = "wss://host.example",
            hostFingerprintSha256 = "BB:".repeat(31) + "BB",
            deviceId = "phone",
            credentialAlias = "cred",
            scopes = setOf(PairingScope.READ_STATUS, PairingScope.LIST_SESSIONS),
            approvedWorkspaceId = "workspace-read",
        )
        val valid = ProtocolFrame.parse("""{"type":"auth.ok","protocol":"1.0","workspace_id":"workspace-read","scopes":["status","sessions.list"]}""")
        val missing = ProtocolFrame.parse("""{"type":"auth.ok","protocol":"1.0","workspace_id":"workspace-read","scopes":["status"]}""")
        assertEquals(true, PinnedRemoteWebSocket.isValidAuthSuccess(valid, host))
        assertEquals(false, PinnedRemoteWebSocket.isValidAuthSuccess(missing, host))
    }

    @Test fun statusAndSessionListFramesAreNarrowAndWorkspaceBound() {
        val status = PinnedRemoteWebSocket.companionStatusFrame("status-1")
        assertEquals("status", status.getString("type"))
        assertEquals("status-1", status.getString("request_id"))
        assertEquals(false, status.has("workspace_id"))
        assertEquals(false, status.has("cwd"))

        val sessions = PinnedRemoteWebSocket.companionSessionsListFrame("sessions-1", "workspace-1")
        assertEquals("sessions.list", sessions.getString("type"))
        assertEquals("sessions-1", sessions.getString("request_id"))
        assertEquals("workspace-1", sessions.getString("workspace_id"))
        assertEquals(false, sessions.has("cwd"))
        assertEquals(false, sessions.has("path"))

        for (badId in listOf("", "x".repeat(129))) {
            try {
                PinnedRemoteWebSocket.companionStatusFrame(badId)
                throw AssertionError("invalid request ID should be rejected")
            } catch (_: IllegalArgumentException) { }
        }
        try {
            PinnedRemoteWebSocket.companionSessionsListFrame("r", "")
            throw AssertionError("empty workspace should be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun chatFrameUsesCompanionAllowlistAndHostApprovedWorkspace() {
        val command = TaskCommand("request-9", "/approved/path", "hi", "session-2", listOf("shell"), "now")
        val frame = PinnedRemoteWebSocket.companionChatFrame(command, "workspace-3")
        assertEquals("chat.send", frame.getString("type"))
        assertEquals("request-9", frame.getString("request_id"))
        assertEquals("workspace-3", frame.getString("workspace_id"))
        assertEquals("hi", frame.getString("prompt"))
        assertEquals("session-2", frame.getString("session_id"))
        assertEquals(false, frame.has("cwd"))
        assertEquals(false, frame.has("tools"))
        assertEquals(false, frame.has("timestamp"))
    }

    @Test fun chatFrameRequiresApprovedWorkspace() {
        val command = TaskCommand("r", "/approved/path", "hi")
        try {
            PinnedRemoteWebSocket.companionChatFrame(command, "")
            throw AssertionError("empty workspace should be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun chatFrameRejectsOversizedOrBlankIdentifiers() {
        val badId = TaskCommand("r".repeat(129), "/w", "prompt")
        val badSession = TaskCommand("r", "/w", "prompt", " ")
        for (command in listOf(badId, badSession)) {
            try {
                PinnedRemoteWebSocket.companionChatFrame(command, "workspace")
                throw AssertionError("invalid frame should be rejected")
            } catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun authFrameIncludesRequiredProtocolAndFreshNonce() {
        val first = PinnedRemoteWebSocket.createAuthFrame("device-7", "credential-test")
        val second = PinnedRemoteWebSocket.createAuthFrame("device-7", "credential-test")
        assertEquals("auth", first.getString("type"))
        assertEquals("1.0", first.getString("protocol"))
        assertEquals("device-7", first.getString("device_id"))
        assertEquals("credential-test", first.getString("credential"))
        assertEquals(true, first.getString("client_nonce").isNotBlank())
        assertEquals(false, first.getString("client_nonce") == second.getString("client_nonce"))
    }

    @Test fun certificateFingerprintUsesSha256ColonHexFormat() {
        val fingerprint = PinnedRemoteWebSocket.certificateFingerprint(EncodedCertificate(byteArrayOf(1, 2, 3)))
        assertEquals("03:90:58:C6:F2:C0:CB:49:2C:53:3B:0A:4D:14:EF:77:CC:0F:78:AB:CC:CE:D5:28:7D:84:A1:A2:01:1C:FB:81", fingerprint)
    }

    private fun testCertificate(): X509Certificate {
        val stream = PinnedRemoteWebSocketTest::class.java.classLoader!!.getResourceAsStream("companion-test-cert.pem")
            ?: throw AssertionError("test certificate fixture missing")
        return stream.use {
            CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
        }
    }

    @Test fun exactPinTrustManagerAcceptsOnlyMatchingLeafCertificate() {
        val certificate = testCertificate()
        val expected = PinnedRemoteWebSocket.certificateFingerprint(certificate)
        val manager = ExactPinTrustManager(expected)
        manager.checkServerTrusted(arrayOf(certificate), "ECDSA")
        assertTrue(manager.acceptedIssuers.isEmpty())
    }

    @Test fun exactPinTrustManagerRejectsWrongFingerprint() {
        val certificate = testCertificate()
        val wrongPin = "00".repeat(32)
        val manager = ExactPinTrustManager(wrongPin)
        try {
            manager.checkServerTrusted(arrayOf(certificate), "ECDSA")
            fail("pin mismatch must fail TLS trust")
        } catch (_: java.security.cert.CertificateException) { }
    }

    @Test fun exactPinTrustManagerRejectsExpiredPinnedCertificate() {
        val stream = PinnedRemoteWebSocketTest::class.java.classLoader!!
            .getResourceAsStream("companion-expired-test-cert.pem")
            ?: throw AssertionError("expired test certificate fixture missing")
        val certificate = stream.use {
            CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
        }
        val manager = ExactPinTrustManager(PinnedRemoteWebSocket.certificateFingerprint(certificate))
        try {
            manager.checkServerTrusted(arrayOf(certificate), "ECDSA")
            fail("expired certificate must be rejected")
        } catch (_: java.security.cert.CertificateException) { }
    }

    @Test fun exactPinTrustManagerRejectsMissingCertificate() {
        val manager = ExactPinTrustManager("11".repeat(32))
        try {
            manager.checkServerTrusted(emptyArray(), "ECDSA")
            fail("missing cert must fail")
        } catch (_: java.security.cert.CertificateException) { }
    }

    @Test fun pinManagerRejectsMalformedFingerprint() {
        try {
            ExactPinTrustManager("not-a-pin")
            fail("invalid pin must be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun applicationFramesAreRejectedUntilAuthenticationCompletes() {
        assertEquals(true, PinnedRemoteWebSocket.isAllowedFrameInAuthState(false, "auth.ok"))
        assertEquals(false, PinnedRemoteWebSocket.isAllowedFrameInAuthState(false, "auth_ok"))
        assertEquals(false, PinnedRemoteWebSocket.isAllowedFrameInAuthState(false, "auth.error"))
        assertEquals(false, PinnedRemoteWebSocket.isAllowedFrameInAuthState(false, "auth_error"))
        assertEquals(false, PinnedRemoteWebSocket.isAllowedFrameInAuthState(false, "auth_rejected"))
        assertEquals(false, PinnedRemoteWebSocket.isAllowedFrameInAuthState(false, "sessions.result"))
        assertEquals(false, PinnedRemoteWebSocket.isAllowedFrameInAuthState(false, "chat.delta"))

        assertEquals(true, PinnedRemoteWebSocket.isAllowedFrameInAuthState(true, "status.result"))
        assertEquals(true, PinnedRemoteWebSocket.isAllowedFrameInAuthState(true, "sessions.result"))
        assertEquals(true, PinnedRemoteWebSocket.isAllowedFrameInAuthState(true, "chat.delta"))
        assertEquals(false, PinnedRemoteWebSocket.isAllowedFrameInAuthState(true, "auth.ok"))
        assertEquals(false, PinnedRemoteWebSocket.isAllowedFrameInAuthState(true, "auth_ok"))
        assertEquals(false, PinnedRemoteWebSocket.isAllowedFrameInAuthState(true, "auth.error"))
        assertEquals(false, PinnedRemoteWebSocket.isAllowedFrameInAuthState(true, "auth_rejected"))
    }

    @Test fun reconnectAndRefreshActionsFollowSocketStateNotDisplayText() {
        assertEquals(false, canReconnectRemoteHost(RemoteSocketState.CONNECTING))
        assertEquals(false, canReconnectRemoteHost(RemoteSocketState.TLS_IDENTITY_VERIFIED))
        assertEquals(false, canReconnectRemoteHost(RemoteSocketState.AUTHENTICATING))
        assertEquals(false, canReconnectRemoteHost(RemoteSocketState.AUTHENTICATED))
        assertEquals(true, canReconnectRemoteHost(RemoteSocketState.CLOSED))
        assertEquals(true, canReconnectRemoteHost(RemoteSocketState.FAILED))
        assertEquals(true, canReconnectRemoteHost(RemoteSocketState.AUTH_REJECTED))
        assertEquals(true, canReconnectRemoteHost(RemoteSocketState.IDENTITY_REJECTED))

        assertEquals(true, canRefreshRemoteHost(RemoteSocketState.AUTHENTICATED))
        assertEquals(false, canRefreshRemoteHost(RemoteSocketState.CONNECTING))
        assertEquals(false, canRefreshRemoteHost(RemoteSocketState.CLOSED))
        assertEquals(false, canRefreshRemoteHost(RemoteSocketState.FAILED))
    }

    @Test fun inboundRemoteFramesRespectTheHostMessageByteLimit() {
        assertEquals(true, isRemoteFrameWithinLimit("x".repeat(MAX_REMOTE_FRAME_BYTES)))
        assertEquals(false, isRemoteFrameWithinLimit("x".repeat(MAX_REMOTE_FRAME_BYTES + 1)))
        // The limit is in UTF-8 bytes, not Kotlin character count.
        assertEquals(false, isRemoteFrameWithinLimit("é".repeat(MAX_REMOTE_FRAME_BYTES / 2 + 1)))
    }

    @Test fun batchCFramesAreNarrowAndWorkspaceBound() {
        val hosts = PinnedRemoteWebSocket.companionHostsListFrame("hosts-1", "workspace-1")
        assertEquals("hosts.list", hosts.getString("type"))
        assertEquals("hosts-1", hosts.getString("request_id"))
        assertEquals("workspace-1", hosts.getString("workspace_id"))
        assertEquals(false, hosts.has("cwd"))

        val logs = PinnedRemoteWebSocket.companionLogsTailFrame("logs-1", "workspace-1", "daemon", 100)
        assertEquals("logs.tail", logs.getString("type"))
        assertEquals("daemon", logs.getString("source"))
        assertEquals(100, logs.getInt("lines"))

        val audit = PinnedRemoteWebSocket.companionAuditTailFrame("audit-1", "workspace-1", 400)
        assertEquals("audit.tail", audit.getString("type"))
        assertEquals(400, audit.getInt("limit"))

        val devices = PinnedRemoteWebSocket.companionDevicesListFrame("devices-1", "workspace-1")
        assertEquals("devices.list", devices.getString("type"))

        val revoke = PinnedRemoteWebSocket.companionDevicesRevokeFrame("revoke-1", "workspace-1", "device-9")
        assertEquals("devices.revoke", revoke.getString("type"))
        assertEquals("device-9", revoke.getString("device_id"))

        val settingsGet = PinnedRemoteWebSocket.companionSettingsGetFrame("settings-1", "workspace-1")
        assertEquals("settings.get", settingsGet.getString("type"))

        val patch = org.json.JSONObject().put("llm.model", "gemini-3.8-flash")
        val settingsSet = PinnedRemoteWebSocket.companionSettingsSetFrame("settings-2", "workspace-1", patch)
        assertEquals("settings.set", settingsSet.getString("type"))
        assertEquals("gemini-3.8-flash", settingsSet.getJSONObject("patch").getString("llm.model"))
    }

    @Test fun batchCFramesRejectOutOfContractValues() {
        for (bad in listOf(
            { PinnedRemoteWebSocket.companionLogsTailFrame("r", "w", "gateway", 100) },
            { PinnedRemoteWebSocket.companionLogsTailFrame("r", "w", "daemon", 0) },
            { PinnedRemoteWebSocket.companionLogsTailFrame("r", "w", "daemon", 401) },
            { PinnedRemoteWebSocket.companionAuditTailFrame("r", "w", 0) },
            { PinnedRemoteWebSocket.companionAuditTailFrame("r", "w", 401) },
            { PinnedRemoteWebSocket.companionDevicesRevokeFrame("r", "w", "") },
            { PinnedRemoteWebSocket.companionSettingsSetFrame("r", "w", org.json.JSONObject()) },
        )) {
            try {
                bad()
                fail("out-of-contract Batch C frame should be rejected")
            } catch (_: IllegalArgumentException) { }
        }
    }


    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun hostPolicyCloseInvalidatesAuthenticatedRequestAndRejectsLateReply() = runTest {
        val certificate = testCertificate()
        val host = PairedHost(
            endpoint = "wss://host.example",
            hostFingerprintSha256 = PinnedRemoteWebSocket.certificateFingerprint(certificate),
            deviceId = "android-policy-close",
            credentialAlias = "credential",
            scopes = setOf(PairingScope.SEND_CHAT),
            approvedWorkspaceId = "workspace-approved",
            approvedCwd = "/approved",
        )
        val lifecycle = CompanionConnectionLifecycle()
        val frames = MutableSharedFlow<ProtocolFrame>(extraBufferCapacity = 4)
        val socketListener = object : RemoteSocketListener {
            override fun onState(state: RemoteSocketState, safeMessage: String?) {
                lifecycle.onSocketState(state)
            }

            override fun onFrame(frame: ProtocolFrame) {
                frames.tryEmit(frame)
            }
        }
        val factory = RecordingWebSocketFactory()
        val remote = PinnedRemoteWebSocket(
            credentialStore = TestCredentialStore(),
            listener = socketListener,
            webSocketFactory = factory,
        )

        lifecycle.beginConnect()
        remote.connect(host)
        val handshake = Handshake.get(
            TlsVersion.TLS_1_3,
            CipherSuite.TLS_AES_128_GCM_SHA256,
            listOf(certificate),
            emptyList(),
        )
        val response = Response.Builder()
            .request(factory.webSocket.request())
            .protocol(Protocol.HTTP_1_1)
            .code(101)
            .message("Switching Protocols")
            .handshake(handshake)
            .build()
        factory.listener.onOpen(factory.webSocket, response)
        factory.listener.onMessage(
            factory.webSocket,
            """{"type":"auth.ok","protocol":"1.0","workspace_id":"workspace-approved","scopes":["chat.send"]}""",
        )

        assertEquals(RemoteSocketState.AUTHENTICATED, lifecycle.state.value)
        assertEquals(1, factory.webSocket.sentText.size)
        val requestEpoch = lifecycle.requestEpoch.value
        val pending = async {
            awaitCompanionReply(frames, "pending-request", 30_000, lifecycle.requestEpoch, requestEpoch) {
                lifecycle.sendIfCurrent(requestEpoch) { true }
            }
        }
        runCurrent()
        assertEquals(1, frames.subscriptionCount.value)

        // This is the exact callback path used when the host closes an idle socket
        // after credential reissue/revocation. The request must stop before a late reply.
        factory.listener.onClosing(factory.webSocket, 1008, "device credential changed")
        runCurrent()

        assertNull(pending.await())
        assertEquals(RemoteSocketState.CLOSED, lifecycle.state.value)
        assertEquals(requestEpoch + 1, lifecycle.requestEpoch.value)
        assertEquals(0, frames.subscriptionCount.value)
        assertEquals(listOf(1008 to null), factory.webSocket.closeCalls)
        assertFalse(remote.sendTask(TaskCommand("new-request", "/approved", "must not send")))

        assertTrue(frames.tryEmit(ProtocolFrame.parse("""{"type":"status.result","request_id":"pending-request"}""")) )
        assertEquals(0, frames.subscriptionCount.value)
    }

    @Test fun missingFrameTypeIsRejectedInEveryAuthenticationState() {
        assertEquals(false, PinnedRemoteWebSocket.isAllowedFrameInAuthState(false, null))
        assertEquals(false, PinnedRemoteWebSocket.isAllowedFrameInAuthState(true, null))
    }
}
