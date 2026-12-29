## Android CI timeout evidence (2026-12-23)

- Retrieved the full job log for Android workflow run [#50717105969](https://github.com/song-nguyet/emrg/actions/runs/50717105969), head `e51d369545ee591ec62d4a2118409289faca2879` on `feat/android-windows-platform-audit`.
- `assembleDebug` completed successfully in 2m 1s and the shared debug-keystore certificate fingerprint matched the APK certificate fingerprint.
- `testDebugUnitTest` started and reached the Gradle test task, but the job was cancelled at 35 minutes (the configured job timeout). No JUnit report files or artifacts were produced; `lintDebug` and APK artifact upload were skipped.
- The available log does not identify an individual test class or method. Treat this as a test-suite timeout, not a confirmed test-level deadlock. Do not increase the timeout again without first isolating test execution.
- Next diagnostic: run the newly added chat lifecycle test class separately with a bounded timeout, then partition the remaining test classes to identify the slow/hung class. Keep Android CI status pending until a complete test and lint run succeeds.

## Android chat approval cleanup and CI timeout (2026-12-21)

- Chat-turn finalization now removes pending approval UI entries for that session on every exit path (success, timeout, user cancellation, send failure, or connection loss), rather than only on connection loss. Approvals belonging to other sessions remain intact.
- Added a focused JVM regression for session-scoped approval cleanup. This does not change the wire protocol, approval authorization, or host-side policy.
- Android workflow timeout increased from 20 to 35 minutes because the prior run reached its 20-minute job limit during the Unit tests step. This is a diagnostic allowance, not evidence that the test suite passes; inspect test reports and optimize any slow/hung tests if the longer run still does not complete.


## Stale-generation valid-frame regression (2026-12-06)

- Extended the Android mock-WebSocket generation test to deliver a syntactically valid `status.result` frame from a replaced socket, in addition to malformed text and binary frames. The stale callback must not reach application subscribers or change the active connection state.
- Test-only change. No protocol, TLS, credential, authorization, reconnect, or production transport behavior changed. GitHub Actions and local Gradle results remain unverified for this change.
## Stale WebSocket upgrade callback regression (2026-12-05)

- Added a JVM mock-transport regression for the delayed `onOpen` callback from a socket replaced by reconnect. The old socket must be cancelled immediately; it must not send the authentication frame or mutate the active generation's state.
- This adds coverage for the pre-authentication upgrade callback alongside the existing stale close/failure/message callback cases. Production behavior, TLS pinning, authentication, protocol frames and reconnect policy are unchanged.
- CI and local Gradle execution have not yet been verified for this commit.

## Multi-socket credential reissue isolation regression (2026-11-30; CI pending)

- Added a WSS regression with two authenticated idle sockets for the same device plus a third socket for an unrelated device. Reissuing the first device's credential must close both matching sockets with policy code 1008, leave the unrelated socket authenticated and connected, and clear tracking after each handler exits.
- The test also verifies that the previous credential no longer verifies and the newly issued credential does. This is test-only coverage; no listener, credential, network-bind or authorization behavior changed. CI validation for this commit is pending; no local pytest run was available.

## Credential reissue socket invalidation regression (2026-11-29; CI passed)

- Added a WSS regression test that authenticates an idle socket with the current device credential, re-pairs the same device through the host-approved v1 flow, and verifies that the old credential no longer authenticates while the new credential does.
- The test asserts that the already-authenticated idle socket is closed with policy code 1008 and that listener connection tracking is cleared. This verifies the documented reissue path, not only revocation. GitHub Actions [#46215405400](https://github.com/song-nguyet/emrg/actions/runs/46215405400) completed successfully: Ubuntu host tests 430 passed; Windows host tests 423 passed, 7 skipped; Electron main/preload, renderer tests, TypeScript check, renderer production build and Node suite-count guard all passed. The build emitted the existing >500 KB chunk-size warning. No local pytest run was available. No production code or transport policy changed.

## Immediate WSS credential-change invalidation (2026-11-28)

- `CompanionHostService` now emits device-change notifications after successful v1/v2 credential issuance or reissue and after revocation; callbacks run outside the host lifecycle lock.
- `CompanionWssListener` tracks authenticated sockets by device ID and closes matching sockets with policy code 1008 when that device credential changes, without waiting for another client request. Request-time registry checks remain as defense in depth.
- Added host-service tests for v1 redemption/revocation notifications, v2 redemption notification, and a WSS regression test proving an idle authenticated socket closes immediately after revocation.
- This closes the transport and invalidates Android's connection epoch, but it cannot roll back a host operation that was already dispatched before the credential change. No automatic request replay is introduced. GitHub Actions [#46097140748](https://github.com/song-nguyet/emrg/actions/runs/46097140748) completed successfully: host tests passed on Ubuntu (429 passed) and Windows (422 passed, 7 skipped), including the new callback and idle-socket regressions; Electron main/preload tests passed (189 passed, 9 skipped, 0 failed); renderer tests passed (785 across 49 files); TypeScript check, production build and Node suite-count guard passed. The renderer build emitted a chunk-size warning (>500 KB). No local pytest run was available.

# Android + Windows Implementation Roadmap

Test counts are measured, never stored: `uv run --no-sync python3 scripts/check-doc-count.py --measure`.

Target: preserve all original EMRG features while delivering robust Android and Windows experiences.

## Verified implementation status (2026-11-24; supersedes older historical notes below)
- Android has a native Compose companion UI, QR/manual pairing descriptor flow, Android Keystore-backed device credentials, pinned WSS host authentication, and reconnect/refresh/disconnect state handling.
- The Windows daemon has an opt-in dedicated WSS companion listener, local pairing approval UI/IPC, TLS identity provisioning, and QR descriptor display.
- The currently implemented remote WSS operations are scope-gated per paired device: status, session listing/management, live chat (with approval round-trip), tool-activity monitoring, files read/write, terminal exec (capped at workspace-write unless the host opts a device into danger), sandbox management, and device listing/revocation. Pairing approval remains local to Windows.
- Host-service credential issue/reissue and revocation now notify the WSS listener; matching authenticated sockets are closed immediately, including idle sockets. Per-request registry revalidation remains defense in depth. A host operation already dispatched before revocation is not rolled back; the client connection is closed and pending reply waits are invalidated rather than automatically retried.
- Android chat/session and device-management screens use the live companion transport only when paired with the corresponding granted scopes; DemoTransport remains for previews/tests.
- Fresh Android pairing defaults to the read-only `status` scope; additional capabilities require explicit selection, and the host-configured scope ceiling plus host-local approval remain authoritative. Re-pair preselects existing grants and any explicitly requested additional scope.
- Electron CompanionPanel exposes a host-selected scope ceiling for the pairing code created by each listener start (default remains `status`, `sessions.list`, and `chat.send`) and per-device approval narrowing. The Python runtime/local-control validators remain authoritative for canonical scopes and requested-set containment.
- Android request correlation and connection-epoch lifecycle tests passed in [#45928193631](https://github.com/song-nguyet/emrg/actions/runs/45928193631) on `7067c95a28e94ae016df3138ff25f663575c1782`: debug APK assembly, shared debug-signature verification, all 195 JVM tests (0 failures), Android lint and APK/test-report artifact uploads succeeded. The test now checks exception type/message rather than object identity, because coroutine stack-trace recovery may propagate a distinct exception instance. This is GitHub Actions evidence only; no local Gradle build, physical-device Keystore check or Android↔Windows E2E validation was performed.
- Remaining release gates include physical Android↔Windows pairing/reconnect validation, Android Keystore device validation, Windows clean-machine install/upgrade/uninstall and lifecycle smoke tests, Gradle wrapper/reproducible builds, and parity work for chat/tools/providers/settings/memory/skills/scheduling/evolution/diagnostics.
- Older notes later in this file describe earlier milestones and may say that the listener or transport was not yet implemented. Treat those statements as historical snapshots, not the current state.

## Android request lifecycle CI verification (2026-11-27; passed)
- The send-exception test was corrected to assert propagated exception type/message instead of object identity; coroutine stack-trace recovery can produce a distinct exception instance. The test still checks that the reply collector is removed, and the epoch test opts into `ExperimentalCoroutinesApi`.
- Android CI [#45928193631](https://github.com/song-nguyet/emrg/actions/runs/45928193631) passed on code commit `7067c95a28e94ae016df3138ff25f663575c1782`: `assembleDebug`, shared debug-signature verification, 195 JVM tests with 0 failures, `lintDebug`, and both test-report and APK artifact uploads.
- The test correction did not change production request logic, protocol frames, authorization or retry behavior. No local Gradle build or physical Android↔Windows validation was performed.

## Android device-management request reliability (2026-11-23; CI #45102656004 passed)
- Source review found that `DevicesScreen` awaited `CompanionConnection.request` without an exception boundary. An ordinary transport/request exception could escape the Compose coroutine and leave the refresh indicator stuck.
- Added a small request-outcome helper that converts ordinary exceptions into a generic recoverable UI failure, without displaying raw exception details. `CancellationException` is deliberately rethrown so navigation/lifecycle cancellation is not misreported as a host failure.
- Added JVM tests for success, ordinary transport failure and cancellation propagation. GitHub Actions #45102656004 passed APK assembly, shared-signature verification, JVM unit tests, lint and artifact upload on `b76cfcb5f7a470cc5f57533649eb66c07e90f7db`. The wire protocol, device authorization and host-side revocation semantics are unchanged.

## Android request correlation and lifecycle test seam (2026-11-24; CI pending)
- Extracted the shared request/reply wait from `CompanionConnection.request` into `awaitCompanionReply`, retaining subscribe-before-send behavior and the existing request-ID plus terminal-frame matching rule.
- Added JVM tests for unrelated/progress-frame filtering, matching result/error replies, send refusal, timeout, parent cancellation and send-exception cleanup.
- This is a transport-neutral test seam only: it does not change WSS frames, authorization, retry policy or remote operations. CI for commit `c99b2b3bb19cc0f8742056762f56bfb12361e0b7` is pending; no local Gradle run is available.

## Host scope configuration and approval UI (2026-11-22; CI #44979031932 passed)

- The Electron host UI passes a bounded, explicit scope ceiling for the one-time pairing code returned by `CompanionRuntime.start`; omission still preserves the prior three-scope default for older callers.
- Each pending device request can be approved for a non-empty subset only. The UI preselects `status` when present (otherwise one requested scope), and the host service rejects any subset outside the signed request.
- Main-process IPC accepts only the named fields and bounded unique scope arrays; the daemon's canonical 20-scope registry remains the allowlist authority.
- GitHub Actions #44979031932 passed: host security tests 427/427 on Ubuntu and 420 passed with 7 skipped on Windows; Electron main/preload suite 189 passed with 9 skipped; renderer 785/785 passed; TypeScript check, production build and measured Node test-count guard passed.

## Companion remote-chat integration gate (verified 2026-11-20)

**Status update (2026-11-20, same day): the gates below are now satisfied by the 20-screen expansion — `emrg/server/companion_chat.py` reuses the daemon task path via an injected in-process `daemon_accessor` (one-line `daemon.py` wiring, no loopback socket), `CompanionStreamHub` is the bounded per-session event sink with replay, `chat.send` is host-consented through the scope grant, and tests cover scope/workspace/session validation, queueing, cancellation and disconnect. The `not_implemented` response for `chat.send` is removed; the analysis below is kept as the design record of why the boundary is shaped this way.**

Remote chat must reuse the daemon's existing task/session engine; it must not create a second LLM/tool runner inside the WSS listener. The current source has a clear but incomplete boundary:

- `CompanionRuntime` owns the WSS listener and provisions a pairing transaction with only `status` and `sessions.list` scopes. It currently has no daemon task-dispatch callback.
- `CompanionWssListener._session` authenticates the device and validates each frame, but deliberately answers `chat.send` with `not_implemented`. The regression test proves that even a synthetic `chat.send` credential cannot dispatch execution.
- The daemon's existing `_handle_client` task path owns the canonical behavior: safe session-ID validation, `TaskRequest` construction, session creation, input-history recording, sandbox-tier resolution, per-session queueing, cancellation handles, and `_run_tool_loop_locked` lifecycle.
- The existing task loop streams through daemon `_broadcast` to local websocket subscribers. A remote companion needs an explicit, bounded event sink keyed by request/session; simply invoking the tool loop from WSS would not deliver the Android stream and risks bypassing lifecycle bookkeeping.

Required implementation sequence before enabling `SEND_CHAT`:

1. Extract a daemon-owned submission API that reuses the same validation, session lock/queue, sandbox resolution, input-history, cancellation, and terminal-frame behavior as the local task path. Keep local websocket transport concerns outside this API.
2. Inject that API into `CompanionRuntime` / `CompanionWssListener` as a narrow callback. Resolve workspace and cwd only from the approved credential record; never accept a remote path, tool list, sandbox tier, or arbitrary execution options.
3. Define a bounded remote event subscription for one authenticated request: request/session binding, ordered text/tool/status events, explicit terminal state, disconnect cancellation policy, output/frame limits, and timeout/backpressure behavior.
4. Add host-local consent for the `chat.send` scope. Pairing must not grant it implicitly; scope changes/revocation must invalidate existing sockets as they do now.
5. Add tests for unauthorized scope, mismatched workspace/session, unsafe session ID, queueing, duplicate request IDs, concurrent sends, cancellation, disconnect, output bounds, stale socket/revocation, and proof that no arbitrary cwd/tools/sandbox values cross the boundary.
6. Only then wire Android chat UI to the live stream and run Android/Windows CI plus physical-device end-to-end tests.

Until all gates pass, keep remote chat disabled and preserve the explicit `not_implemented` response. Do not report the Android app as live-chat capable merely because WSS authentication and read-only status/session listing work.

### Daemon task-path source audit (2026-11-20)

A closer source pass confirms why a thin `_run_tool_loop_locked` call from WSS is not a safe implementation:

- The canonical client path in `EmrgServer._handle_client` constructs `TaskRequest`, resolves the `Session` from the accepted cwd, appends input history, applies `resolve_client_tier`, and publishes `_session_cancel` / `_session_turn_task` handles before the tool loop starts.
- `_run_tool_loop_locked` owns turn start/end timestamps, terminal-frame fallback, busy-lock release, cancel-handle cleanup, and pending-queue disposition. These are daemon invariants, not transport details.
- Pending work is not an independent FIFO worker: `_session_pending` is injected at round boundaries by the running turn, while terminal cleanup emits `queued_requeue` only after a normal end and otherwise drops queued requests with `queued_cancelled`. A remote submission API must preserve that behavior rather than invent a second queue or silently strand queued turns.
- `_broadcast` currently routes daemon events to session subscribers and filters them by the active task cwd. A remote adapter needs a bounded, request-scoped event sink with explicit subscription lifecycle; exposing the raw local broadcast stream would risk cross-request/session leakage and would not define remote backpressure.
- The host credential supplies the authoritative `workspace_id` and `cwd`. The client frame parser normalizes `chat.send` to request ID, workspace, optional session ID and prompt; it deliberately does not accept remote cwd, tools, or sandbox values. The eventual daemon API must keep those exclusions and derive the session/tool/sandbox policy on the host.

Implementation decision: do not enable or dispatch `chat.send` until the submission API and remote event sink are designed together. The current explicit `not_implemented` response is safer than invoking the loop without correct queue, cancellation, event, and disconnect semantics. This audit is documentation/source inspection only; no executable behavior changed.

## Principles
1. Python runtime/provider/tools/memory/skills/subagents/scheduler/session/sandbox remains source of truth.
2. Preserve Electron desktop; rebuild weak components only after evidence and parity review.
3. Android is native Kotlin/Compose companion initially; no unsafe direct local-runtime port.
4. Protocol-first, security-first, incremental parity; never overclaim completeness.

## Milestones
### M0 — Audit
- [x] Initial repository/component inventory.
- [x] Inspect daemon transport/auth and remote-access boundary.
- [x] Extract session command/reply payloads and inspect daemon event lifecycle; Windows packaging baseline documented separately.

### M1 — Protocol
- [x] Enforce UTF-8-only decoding for byte-oriented v1 and pairing-v2 JSON frames; reject UTF-16/UTF-32 payloads before schema validation (regression tests passed in Companion security CI #44659155014 on Ubuntu and Windows).
- [x] Document local authentication/task fields and source-verified session command/reply schemas.
- [x] Record protocol/documentation transport mismatch.
- [x] Correct protocol.py module documentation to state that it models JSON payloads, not transport framing.
- [x] Android protocol JSON fixtures + Kotlin frame parser tests for malformed/optional/unknown frames, streaming, tool lifecycle and terminal events (CI passed run 44239121243).

## Android request invalidation on connection changes (2026-11-25)

- `CompanionConnection` now maintains a monotonic request epoch. Epoch capture and the final send are serialized against explicit connect/disconnect and socket-state callbacks, so a request captured on an old epoch cannot be emitted through a newly paired socket. The reply helper checks the epoch before sending and while waiting.
- `awaitCompanionReply` subscribes to the correlated reply stream and epoch before sending. It returns `null` when the epoch changes, prefers invalidation over a late reply if both become ready together, and cancels/joins both collectors on success, refusal, timeout, send exception, or parent cancellation.
- JVM tests cover disconnect/reconnect invalidation and a late same-request-ID reply, in addition to request correlation, timeout, refusal, cancellation and send-exception cleanup.
- The send-exception cleanup test initially used `assertSame` for the exception instance. CI #45927838908 showed coroutine stack-trace recovery can produce a distinct instance with the same exception type/message; the assertion was corrected in `7067c95a28e94ae016df3138ff25f663575c1782`. CI #45928193631 passed all 195 JVM tests, lint, APK assembly and signature verification.

## Pairing v2 multi-socket credential rotation regression (2026-12-01)

- Added a WSS integration regression that keeps two authenticated sockets open for one device and a third socket open for another device while a host-approved P-256 pairing-v2 transaction reissues the first device's credential.
- The test drives the real pairing-v2 request/challenge/host-approval/redeem path, verifies the old credential is invalid and the new credential is valid, and asserts both old sockets close with policy code 1008 while the unrelated device remains connected.
- This is host-side mocked-WebSocket coverage only; it does not replace Android Keystore or physical Android-to-Windows E2E validation. GitHub Actions [run #46559228228](https://github.com/song-nguyet/emrg/actions/runs/46559228228) completed successfully: Ubuntu and Windows host-security jobs, Electron main/preload tests, renderer unit tests, TypeScript check, renderer production build, and the measured Node-suite count guard all passed. No local test execution or physical-device validation was performed.


## Android host policy-close request invalidation (2026-12-02; CI pending)

- Extracted CompanionConnectionLifecycle as the shared state/epoch gate used by CompanionConnection; authenticated-to-non-authenticated socket transitions, explicit disconnects, and reconnect attempts invalidate the request epoch. The final epoch check and send execute under the same monitor.
- Added a narrow RemoteWebSocketFactory seam whose production default still delegates to OkHttp. The JVM mock-transport regression drives the actual PinnedRemoteWebSocket listener callbacks through a test-certificate handshake, auth.ok, and host onClosing(1008).
- The regression verifies the pending correlated request returns null, its frame collector is removed, the epoch advances, late same-ID replies cannot complete it, and new chat sends are refused after the policy close. No automatic replay or reconnect was added.
- CI is pending for the code commit. This is a JVM callback/mock-transport test, not a physical TLS connection, Android Keystore validation, or live Android-to-Windows E2E test.

## Android stale-socket callback guard (2026-12-03)

- [x] Added a JVM regression test proving a delayed `onClosing(1008)` callback from a replaced WebSocket generation cannot change the active connection state.
- [ ] Android CI execution, Gradle build, lint, physical-device Keystore validation, and live Android–Windows E2E remain pending. The test is committed but has not been executed in this environment.


## Android stale WebSocket callback-family regression (2026-12-04)

- Expanded the generation-isolation JVM regression to deliver four callbacks from the replaced socket after reconnect: policy `onClosing(1008)`, `onFailure`, binary `onMessage`, and malformed text `onMessage`.
- The test asserts that none of these stale callbacks changes the active generation's `CONNECTING` state or forwards an application frame. The production listener already checks its captured generation before processing each callback; no production behavior, protocol, retry, credential, TLS or authorization policy changed.
- GitHub Actions validation for code commit `1e1273a6055baced61c7f23ed145b8c6399b4afa` must be checked before marking this regression tested. No local Gradle execution or physical-device test was available.


## Android CI failure investigation (2026-12-08)

- GitHub Actions run for Android test commit `53cbd5add73c2789ce0a3ab047caa9dc616b1461` was retrieved (run `47600452080`). APK assembly and shared debug-signature verification passed; `testDebugUnitTest` failed at Kotlin test compilation, so lint and APK artifact upload were skipped.
- Compiler findings: deprecated `ByteString.encodeUtf8` companion call in `PinnedRemoteWebSocketGenerationTest.kt`, and an unresolved `frame(...)` helper in the policy-close late-reply assertion in `PinnedRemoteWebSocketTest.kt`.
- Fixed the late-reply fixture to parse an explicit `ProtocolFrame` JSON object and migrated the byte-string test to the Okio `String.encodeUtf8()` extension. These are test-only corrections; no production protocol, transport, TLS, credential, scope, or daemon binding behavior changed.
- Re-run verification is required before marking the regressions Tested. Physical Android Keystore and live Android–Windows E2E remain open.


## Android CI follow-up correction (2026-12-09)

- Rechecked Android workflow run [#47968495239](https://github.com/song-nguyet/emrg/actions/runs/47968495239), triggered by code commit `da760fc60e16ca7141d0d467d49e24c22b5e2a87`. The job failed at **Assemble debug APK**; shared-signature verification, JVM unit tests, lint, and APK upload were skipped. This run therefore provides no evidence that the two test-source corrections compile or pass.
- This supersedes the previous assumption that the rerun reached Kotlin test compilation. The workflow job summary exposes the failed step but the connector could not retrieve its detailed build log, so the underlying Gradle failure remains undiagnosed. Do not attribute this failure to either test-source change without the log.
- Next gate: obtain the full `assembleDebug` log (or reproduce it in a Gradle-capable checkout), fix only the evidenced build issue, then rerun the complete Android workflow. No production source, transport, TLS, credential, or daemon bind behavior changed in this documentation correction.


## Android build dependency-resolution incident (2026-12-10)

- Retrieved the full job log for Android workflow run [#47968495239](https://github.com/song-nguyet/emrg/actions/runs/47968495239). The failure was not a Kotlin or Gradle configuration error: dependency resolution received HTTP 429 (Too Many Requests) from Maven Central for multiple transitive artifacts, including Error Prone annotations, Dagger, jose4j, SLF4J, JDOM, commons-codec and JavaWriter.
- This is an external repository rate-limit/transient dependency-fetch failure during `assembleDebug`. It occurred before APK assembly completed; signature verification, JVM unit tests and lint were skipped. No source-level root cause has been demonstrated.
- Requested GitHub Actions to rerun only the failed job for run #47968495239. The rerun request was accepted; its eventual result must be checked separately. No Gradle repository mirror, dependency version, retry policy, source, TLS, credential, or daemon binding was changed.
- Keep Android build/test/lint status **pending** until a successful complete workflow provides evidence. Do not classify the HTTP 429 as an application defect.

## Android CI retry verification (2026-12-11)

- [x] GitHub Actions run [#47968495239](https://github.com/song-nguyet/emrg/actions/runs/47968495239), head `da760fc60e16ca7141d0d467d49e24c22b5e2a87` on `feat/android-windows-platform-audit`, completed successfully on retry after the earlier Maven Central HTTP 429 dependency-resolution failure.
- [x] `assembleDebug` completed successfully; the shared debug APK certificate fingerprint matched the APK certificate fingerprint.
- [x] `testDebugUnitTest` completed successfully (`BUILD SUCCESSFUL`); the test report artifact was uploaded. The job log did not print an aggregate test count, so no count is asserted here.
- [x] `lintDebug` completed successfully (`BUILD SUCCESSFUL`); the debug APK artifact was uploaded.
- [ ] Local Gradle execution, physical Android Keystore validation, and live Android–Windows E2E remain unverified.
- This confirms CI for the code commit above, not for subsequent documentation-only commits. No source, protocol, credential, or daemon network policy changed.


## Android chat disconnect audit (2026-12-13; source-inspected, regression pending)

- Reviewed `CompanionChatTransport.stream`, `CompanionConnection`, `CompanionConnectionLifecycle`, and `ProtocolStreamReducer` on `feat/android-windows-platform-audit`.
- Confirmed the lifecycle increments `requestEpoch` and publishes CLOSED/FAILED/auth-rejected states when an authenticated socket becomes non-authenticated. The reducer already defines `ProtocolStreamAction.ConnectionLost` and has a unit test proving only active requests fail.
- The live chat collector currently waits on `connection.frames.first { ... }` under a 10-minute timeout. It does not collect `connection.state` or dispatch `ConnectionLost`; therefore the reducer's tested connection-loss behavior is not wired into this live transport path. If the socket closes without a terminal frame, this collector can remain suspended until timeout or caller cancellation. This is a source-level control-flow finding, not a reproduced runtime failure.
- No production code changed in this audit. Before implementing, add a deterministic test seam around the stream event source and race frame collection against lifecycle state; ensure parent `CancellationException` is propagated and no prompt is replayed. Test disconnect, host policy close/revocation, late delta/terminal frame after reconnect, explicit Stop, and collector cleanup.
- Android CI evidence remains the successful retry for code commit `da760fc60e16ca7141d0d467d49e24c22b5e2a87` recorded above; it does not cover a chat-disconnect fix. Local Gradle and physical Android–Windows E2E remain unverified.


## Android chat disconnect cancellation integration (2026-12-15)

- Connected the chat frame collector to the authenticated connection state. A transition away from `AUTHENTICATED` now completes the collector with a local-only sentinel instead of waiting for the 10-minute chat timeout when no terminal frame arrives.
- Pending approvals for the affected session are cleared on connection loss. User cancellation behavior and the no-replay policy remain unchanged.
- Added JVM coverage for disconnect after collection starts, an already-disconnected initial state, and ordinary protocol-frame pass-through.
- This change is committed to the feature branch; GitHub Actions validation is pending. Local Gradle execution and physical Android↔Windows E2E were not available in this run.


## Focused chat lifecycle CI diagnostic (2026-12-24)
- Added an independent 10-minute GitHub Actions job that runs only `ai.emrg.companion.ChatStreamEventsTest` using Gradle's test filter.
- The existing full Android job remains unchanged at 35 minutes; the focused job is diagnostic evidence only and does not replace the complete Unit Test or lint gates.
- The focused job uploads its JUnit report even when the test step fails or times out. This should distinguish a slow chat lifecycle test class from a broader suite-level bottleneck.
- No Gradle execution result is claimed by this commit. Await the workflow triggered by this change before changing production code or splitting more test classes.


## Android focused-test collection race (2026-12-26)

- The focused `ChatStreamEventsTest` job on run [#51494145534](https://github.com/song-nguyet/emrg/actions/runs/51494145534), attempt 2, compiled production and test Kotlin sources and entered `:app:testDebugUnitTest`, then was cancelled at the focused job's 10-minute limit. No JUnit report was produced.
- Source inspection found `ordinaryProtocolFramesStillPassThrough` launched collection with default `async` and immediately emitted into a `MutableSharedFlow` with no replay. A `SharedFlow` does not retain emissions when there are no subscribers, so the test could lose its frame before the collector starts and wait indefinitely. Changed the collector to `CoroutineStart.UNDISPATCHED`, matching the deterministic subscription ordering used by the disconnect test. This is a test-only synchronization fix; production transport and protocol are unchanged.
- Re-run focused test and full suite before marking validation complete. No test result is claimed by this source change.


## Android SharedFlow subscription barrier (2026-12-27)

- Android workflow [#51886643371](https://github.com/song-nguyet/emrg/actions/runs/51886643371) reached `:app:testDebugUnitTest` in both focused and full jobs, then both were cancelled. Neither job produced a JUnit report; this does not identify an individual test method.
- Review of `chatStreamEvents` shows it merges child flows. `CoroutineStart.UNDISPATCHED` starts the outer collector immediately but does not prove the `MutableSharedFlow` child has subscribed before emission. The pass-through regression now waits, with a bounded 1-second guard, for `frames.subscriptionCount` to become non-zero before emitting. This removes the scheduling assumption without changing production code or wire behavior.
- Validation remains pending: run the focused class, full JVM suite, APK build/signature check and lint on this commit. Do not infer a test-level hang from the cancelled job alone.


## Android chat lifecycle CI verification (2026-12-28)

- GitHub Actions run [#52043520625](https://github.com/song-nguyet/emrg/actions/runs/52043520625) completed successfully on 2026-12-27 for source/test commit 654f3d9b61291bb0674101b5a8beb00d8fd8e98c on feat/android-windows-platform-audit.
- The focused ChatStreamEventsTest job completed successfully; the full Android job also completed successfully. Confirmed steps: assembleDebug, shared debug-keystore signature verification, testDebugUnitTest, JUnit report upload, lintDebug, and debug APK artifact upload.
- The successful workflow used source commit 654f3d9. The current branch HEAD is later documentation-only commit 91a608f84c1037d1762ede2ff790e6b2455052c5; no Android source or workflow changes followed the tested source commit in the commits inspected for this run.
- This closes the focused chat lifecycle and full Android CI timeout investigation for the tested source snapshot. No aggregate test count is asserted because the retrieved job summary did not expose one.
- Still not verified: local Gradle execution, physical Android Keystore behavior, live Android-to-Windows interoperability, and physical-device E2E. Continue with transport-level integration tests for Stop/disconnect/late-frame cleanup; do not infer those runtime guarantees from the unit-test workflow alone.


## Android Stop cancellation deduplication (2026-12-28)

- Source review found the ChatScreen Stop action called CompanionChatTransport.cancelActive() and then cancelled the active stream Job. The stream's CancellationException handler already sends chat.cancel, so the UI path could send the same cancellation twice.
- Removed the eager UI-side cancel call and the now-unused cancelActive method. The stream lifecycle remains the single owner of best-effort chat.cancel when its coroutine is cancelled. No wire schema, authorization, reconnect, or daemon behavior changed.
- This is a source-level duplicate-send correction. A dedicated transport fake/counting test was not added because CompanionChatTransport currently depends on the concrete Android-backed CompanionConnection; adding that seam is the next testability task. CI validation for the change is pending.

## Android Stop cancellation verification (2026-12-29)

- [x] Android workflow [#52207308061](https://github.com/song-nguyet/emrg/actions/runs/52207308061) completed successfully for source commit `8a4efd2f3924b4afca1e68d46e3ad23c56cc6c27` on `feat/android-windows-platform-audit`.
- [x] Focused chat lifecycle tests completed successfully.
- [x] Full `:app:testDebugUnitTest`, debug APK assembly, shared debug-signature verification, `:app:lintDebug`, JUnit report upload and APK artifact upload completed successfully.
- [x] The Stop path change that removes the UI-side duplicate cancel send and leaves the stream cancellation handler as the single best-effort `chat.cancel` sender is included in the tested source commit.
- [ ] A dedicated counting/fake-connection assertion for exactly one cancel frame is still not present. The CI pass verifies the existing suite, not that specific wire-count contract.
- [ ] Local Gradle, physical Android Keystore, live Windows pairing and Android-to-Windows E2E remain unverified.
