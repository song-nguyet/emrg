package ai.emrg.companion

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import org.json.JSONObject

/**
 * Internal sentinel emitted only by chatStreamEvents when the authenticated
 * connection leaves AUTHENTICATED. It is never accepted from the wire.
 */
internal val CONNECTION_LOST_FRAME = ProtocolFrame(
    type = "__internal_connection_lost",
    requestId = null,
    sessionId = null,
    content = null,
    done = null,
    delta = null,
    cancelled = null,
    error = null,
    toolName = null,
    toolCallId = null,
    callLabel = null,
    arguments = null,
    intent = null,
    raw = JSONObject(),
)

/** Remove only approvals owned by the completed or terminated chat session. */
internal fun approvalsWithoutSession(
    approvals: List<PendingApproval>,
    sessionId: String,
): List<PendingApproval> = approvals.filterNot { it.sessionId == sessionId }

/**
 * Merge inbound protocol frames with authenticated-connection loss notifications.
 * StateFlow's current value closes the race where disconnect happens just before
 * collection starts. No request is replayed and the caller owns terminal handling.
 */
internal fun chatStreamEvents(
    frames: Flow<ProtocolFrame>,
    connectionStates: StateFlow<RemoteSocketState>,
): Flow<ProtocolFrame> = merge(
    frames,
    connectionStates.mapNotNull { state ->
        if (state == RemoteSocketState.AUTHENTICATED) null else CONNECTION_LOST_FRAME
    },
)
