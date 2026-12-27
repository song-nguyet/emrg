package ai.emrg.companion

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ChatStreamEventsTest {
    @Test
    fun disconnectAfterCollectionStartsEmitsConnectionLostImmediately() = runBlocking {
        val state = MutableStateFlow(RemoteSocketState.AUTHENTICATED)
        val result = async(start = CoroutineStart.UNDISPATCHED) { chatStreamEvents(emptyFlow(), state).first() }

        state.value = RemoteSocketState.CLOSED

        assertSame(CONNECTION_LOST_FRAME, result.await())
    }

    @Test
    fun alreadyDisconnectedStateIsObservedWithoutWaitingForAFrame() = runBlocking {
        val state = MutableStateFlow(RemoteSocketState.FAILED)

        val result = chatStreamEvents(emptyFlow(), state).first()

        assertSame(CONNECTION_LOST_FRAME, result)
    }

    @Test
    fun ordinaryProtocolFramesStillPassThrough() = runBlocking {
        val state = MutableStateFlow(RemoteSocketState.AUTHENTICATED)
        val frames = MutableSharedFlow<ProtocolFrame>(extraBufferCapacity = 1)
        val result = async(start = CoroutineStart.UNDISPATCHED) { chatStreamEvents(frames, state).first() }
        val expected = ProtocolFrame.parse("""{"type":"chat.delta","request_id":"r1","content":"hello","delta":true}""")

        // The outer collector starts immediately, but merge launches child collectors.
        // Wait for the SharedFlow child to subscribe before emitting a non-replayed frame.
        withTimeout(1_000L) { frames.subscriptionCount.first { it > 0 } }
        frames.emit(expected)

        val actual = result.await()
        assertEquals("chat.delta", actual.type)
        assertEquals("r1", actual.requestId)
        assertEquals("hello", actual.content)
    }

    @Test
    fun approvalCleanupRemovesOnlyTheFinishedSession() {
        val approvals = listOf(
            PendingApproval("approval-1", "session-a", "Approve A"),
            PendingApproval("approval-2", "session-b", "Approve B"),
            PendingApproval("approval-3", "session-a", "Approve A2"),
        )

        assertEquals(
            listOf(approvals[1]),
            approvalsWithoutSession(approvals, "session-a"),
        )
    }
}
