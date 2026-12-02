package ai.emrg.companion

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Serializes socket-state changes with the final request epoch check and send.
 *
 * A host policy close (including code 1008 after credential rotation/revocation)
 * transitions an authenticated socket to CLOSED and invalidates every in-flight
 * request. This class does not reconnect or replay commands.
 */
internal class CompanionConnectionLifecycle {
    private val _state = MutableStateFlow(RemoteSocketState.CLOSED)
    private val _requestEpoch = MutableStateFlow(0L)

    val state: StateFlow<RemoteSocketState> = _state.asStateFlow()
    val requestEpoch: StateFlow<Long> = _requestEpoch.asStateFlow()
    val isAuthenticated: Boolean
        get() = _state.value == RemoteSocketState.AUTHENTICATED

    @Synchronized
    fun onSocketState(next: RemoteSocketState) {
        if (_state.value == RemoteSocketState.AUTHENTICATED &&
            next != RemoteSocketState.AUTHENTICATED
        ) {
            _requestEpoch.value += 1
        }
        _state.value = next
    }

    /** Invalidate work from the previous socket before a reconnect attempt starts. */
    @Synchronized
    fun beginConnect() {
        _requestEpoch.value += 1
    }

    /** Explicit disconnect invalidates work even if the socket is already closing. */
    @Synchronized
    fun disconnect() {
        _requestEpoch.value += 1
        _state.value = RemoteSocketState.CLOSED
    }

    /** Keep the epoch check and transport send atomic against lifecycle callbacks. */
    @Synchronized
    fun sendIfCurrent(expectedEpoch: Long, send: () -> Boolean): Boolean =
        _requestEpoch.value == expectedEpoch && send()
}
