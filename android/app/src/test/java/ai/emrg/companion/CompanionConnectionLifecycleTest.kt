package ai.emrg.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionConnectionLifecycleTest {
    @Test
    fun authenticatedToNonAuthenticatedTransitionAdvancesEpochOnlyOnce() {
        val lifecycle = CompanionConnectionLifecycle()
        lifecycle.onSocketState(RemoteSocketState.AUTHENTICATING)
        lifecycle.onSocketState(RemoteSocketState.AUTHENTICATED)
        val authenticatedEpoch = lifecycle.requestEpoch.value

        lifecycle.onSocketState(RemoteSocketState.CLOSED)
        assertEquals(authenticatedEpoch + 1, lifecycle.requestEpoch.value)
        assertEquals(RemoteSocketState.CLOSED, lifecycle.state.value)

        lifecycle.onSocketState(RemoteSocketState.FAILED)
        assertEquals(authenticatedEpoch + 1, lifecycle.requestEpoch.value)
    }

    @Test
    fun connectAndExplicitDisconnectEachInvalidateThePreviousEpoch() {
        val lifecycle = CompanionConnectionLifecycle()
        val initial = lifecycle.requestEpoch.value

        lifecycle.beginConnect()
        assertEquals(initial + 1, lifecycle.requestEpoch.value)

        lifecycle.onSocketState(RemoteSocketState.AUTHENTICATED)
        lifecycle.disconnect()
        assertEquals(initial + 2, lifecycle.requestEpoch.value)
        assertEquals(RemoteSocketState.CLOSED, lifecycle.state.value)
    }

    @Test
    fun staleEpochCannotInvokeTransportSend() {
        val lifecycle = CompanionConnectionLifecycle()
        lifecycle.beginConnect()
        val capturedEpoch = lifecycle.requestEpoch.value
        var sendCalled = false

        assertTrue(lifecycle.sendIfCurrent(capturedEpoch) {
            sendCalled = true
            true
        })
        assertTrue(sendCalled)

        lifecycle.beginConnect()
        sendCalled = false
        assertFalse(lifecycle.sendIfCurrent(capturedEpoch) {
            sendCalled = true
            true
        })
        assertFalse(sendCalled)
    }
}
