package ai.emrg.companion

import android.content.Context
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * The single shared live-host connection for the whole app.
 *
 * Owns one [PinnedRemoteWebSocket] and fans its inbound frames out to every screen.
 * Screens never open their own socket: they call [request] for a request/response
 * frame pair, or collect [frames] for streaming frames (chat turns, tool activity).
 * Pairing itself stays in [SecurePairingPanel]; this holder only carries the live
 * socket a successful pairing produced.
 */
internal class CompanionConnection(context: Context) {
    private val credentialStore = AndroidKeystoreCredentialStore(context.applicationContext)

    private val lifecycle = CompanionConnectionLifecycle()
    val state: StateFlow<RemoteSocketState> = lifecycle.state

    private val _pairedHost = MutableStateFlow<PairedHost?>(null)
    val pairedHost: StateFlow<PairedHost?> = _pairedHost.asStateFlow()

    private val _frames = MutableSharedFlow<ProtocolFrame>(extraBufferCapacity = 128)
    /** Every inbound application frame, in arrival order. Buffer is best-effort. */
    val frames: SharedFlow<ProtocolFrame> = _frames.asSharedFlow()

    private val _lastStatusResult = MutableStateFlow<String?>(null)
    val lastStatusResult: StateFlow<String?> = _lastStatusResult.asStateFlow()

    private val _lastSessionsResult = MutableStateFlow<String?>(null)
    val lastSessionsResult: StateFlow<String?> = _lastSessionsResult.asStateFlow()

    val isAuthenticated: Boolean get() = lifecycle.isAuthenticated

    fun hasScope(scope: PairingScope): Boolean =
        lifecycle.isAuthenticated && _pairedHost.value?.scopes?.contains(scope) == true

    fun approvedWorkspaceId(): String? =
        if (lifecycle.isAuthenticated) _pairedHost.value?.approvedWorkspaceId else null

    private val socket: PinnedRemoteWebSocket = PinnedRemoteWebSocket(
        credentialStore = credentialStore,
        listener = object : RemoteSocketListener {
            override fun onState(state: RemoteSocketState, safeMessage: String?) {
                lifecycle.onSocketState(state)
                if (state == RemoteSocketState.AUTHENTICATED) {
                    refreshStatusAndSessions()
                }
                if (state == RemoteSocketState.CLOSED || state == RemoteSocketState.FAILED ||
                    state == RemoteSocketState.AUTH_REJECTED || state == RemoteSocketState.IDENTITY_REJECTED
                ) {
                    // Keep the paired host: the credential is still stored and a
                    // reconnect is possible. Only the live state is gone.
                }
            }

            override fun onFrame(frame: ProtocolFrame) {
                when (frame.type) {
                    "status.result" -> _lastStatusResult.value = frame.raw.toString().take(4096)
                    "sessions.result" -> _lastSessionsResult.value = frame.raw.toString().take(16 * 1024)
                }
                _frames.tryEmit(frame)
            }
        },
    )

    /** Open (or re-open) the pinned socket for an already-paired host. */
    @Synchronized
    fun connect(host: PairedHost) {
        // Invalidate requests from the previous socket before opening a new attempt.
        lifecycle.beginConnect()
        _pairedHost.value = host
        socket.connect(host)
    }

    @Synchronized
    fun disconnect() {
        lifecycle.disconnect()
        socket.close()
    }

    fun close() = disconnect()

    private fun refreshStatusAndSessions() {
        val statusId = java.util.UUID.randomUUID().toString()
        val sessionsId = java.util.UUID.randomUUID().toString()
        // Best-effort: a scope the host did not grant makes the send return false.
        socket.sendStatus(statusId)
        socket.sendSessionsList(sessionsId)
    }

    /**
     * Send a frame, then wait for its `<type>.result` (or an `error` frame) with the
     * same request id. The collector subscribes before [send] runs, so a fast reply
     * cannot be missed. Returns null when the send was refused (unauthenticated or
     * scope not granted) or when no reply arrived within [timeoutMs].
     */
    suspend fun request(
        requestId: String,
        timeoutMs: Long = 30_000,
        send: () -> Boolean,
    ): ProtocolFrame? {
        val expectedEpoch = lifecycle.requestEpoch.value
        return awaitCompanionReply(frames, requestId, timeoutMs, lifecycle.requestEpoch, expectedEpoch) {
            // Serialize the epoch check + send with socket-state and lifecycle changes.
            lifecycle.sendIfCurrent(expectedEpoch, send)
        }
    }

    // ── Typed sends, one per frozen-contract frame. Each delegates to the socket,
    // which enforces authentication + its scope gate before anything is sent. ──

    fun sendStatus(requestId: String): Boolean = socket.sendStatus(requestId)
    fun sendSessionsList(requestId: String): Boolean = socket.sendSessionsList(requestId)
    fun sendTask(command: TaskCommand): Boolean = socket.sendTask(command)
    fun sendChatCancel(requestId: String, sessionId: String?): Boolean =
        socket.sendChatCancel(requestId, sessionId)

    fun sendChatApprove(requestId: String, approvalRequestId: String, sessionId: String?, approved: Boolean): Boolean =
        socket.sendChatApprove(requestId, approvalRequestId, sessionId, approved)

    fun sendSessionsManage(
        requestId: String,
        type: String,
        sessionId: String? = null,
        title: String? = null,
        recordIndex: Int? = null,
        limit: Int? = null,
    ): Boolean = socket.sendSessionsManage(requestId, type, sessionId, title, recordIndex, limit)

    fun sendFilesList(requestId: String, path: String): Boolean = socket.sendFilesList(requestId, path)
    fun sendFilesRead(requestId: String, path: String, startLine: Int? = null, lineLimit: Int? = null): Boolean =
        socket.sendFilesRead(requestId, path, startLine, lineLimit)

    fun sendFilesWrite(requestId: String, path: String, content: String): Boolean =
        socket.sendFilesWrite(requestId, path, content)

    fun sendFilesDelete(requestId: String, path: String): Boolean = socket.sendFilesDelete(requestId, path)

    fun sendTerminalExec(requestId: String, command: String, mode: String, timeoutSeconds: Int, confirmDanger: Boolean): Boolean =
        socket.sendTerminalExec(requestId, command, mode, timeoutSeconds, confirmDanger)

    fun sendTerminalExecCancel(requestId: String, execId: String): Boolean =
        socket.sendTerminalExecCancel(requestId, execId)

    fun sendSandboxSet(requestId: String, mode: String, sessionId: String? = null): Boolean =
        socket.sendSandboxSet(requestId, mode, sessionId)

    fun sendSandboxRoots(requestId: String, op: String, path: String? = null, sessionId: String? = null): Boolean =
        socket.sendSandboxRoots(requestId, op, path, sessionId)

    fun sendMemoryList(requestId: String, scope: String = "agent", sessionId: String? = null): Boolean =
        socket.sendMemoryList(requestId, scope, sessionId)

    fun sendMemoryRead(requestId: String, memoryId: String, scope: String = "agent", sessionId: String? = null): Boolean =
        socket.sendMemoryRead(requestId, memoryId, scope, sessionId)

    fun sendModelsList(requestId: String): Boolean = socket.sendModelsList(requestId)

    fun sendModelsSet(requestId: String, model: String): Boolean = socket.sendModelsSet(requestId, model)

    fun sendRantList(requestId: String, status: String? = null): Boolean =
        socket.sendRantList(requestId, status)

    fun sendRantSubmit(requestId: String, message: String, agent: String? = null): Boolean =
        socket.sendRantSubmit(requestId, message, agent)

    fun sendEvolutionSummary(requestId: String, limit: Int = 5): Boolean =
        socket.sendEvolutionSummary(requestId, limit)

    fun sendTasks(
        requestId: String,
        type: String,
        name: String? = null,
        prompt: String? = null,
        taskType: String? = null,
        agent: String? = null,
        interval: Int? = null,
        enabled: Boolean? = null,
        repo: String? = null,
        description: String? = null,
        sandbox: String? = null,
    ): Boolean = socket.sendTasks(
        requestId, type, name, prompt, taskType, agent, interval, enabled, repo, description, sandbox,
    )

    fun sendSkills(
        requestId: String,
        type: String,
        name: String? = null,
        confirmed: Boolean? = null,
    ): Boolean = socket.sendSkills(requestId, type, name, confirmed)

    fun sendHostsList(requestId: String): Boolean = socket.sendHostsList(requestId)

    fun sendLogsTail(requestId: String, source: String, lines: Int): Boolean =
        socket.sendLogsTail(requestId, source, lines)

    fun sendAuditTail(requestId: String, limit: Int): Boolean = socket.sendAuditTail(requestId, limit)

    fun sendDevicesList(requestId: String): Boolean = socket.sendDevicesList(requestId)

    fun sendDevicesRevoke(requestId: String, deviceId: String): Boolean =
        socket.sendDevicesRevoke(requestId, deviceId)

    fun sendSettingsGet(requestId: String): Boolean = socket.sendSettingsGet(requestId)

    fun sendSettingsSet(requestId: String, patch: JSONObject): Boolean =
        socket.sendSettingsSet(requestId, patch)
}

/** A host error frame surfaced to the user without leaking raw payloads. */
internal fun ProtocolFrame.userErrorMessage(): String {
    if (type != "error") return ""
    val code = raw.optString("code").takeIf { it.isNotBlank() }
    val message = raw.optString("message").takeIf { it.isNotBlank() }
    return listOfNotNull(code, message).joinToString(": ").ifEmpty { "Host returned an error." }
}
