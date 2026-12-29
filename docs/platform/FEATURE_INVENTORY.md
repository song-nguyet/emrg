## Android CI status correction (2026-12-23)

- [x] Retrieved full job log for run [#50717105969](https://github.com/song-nguyet/emrg/actions/runs/50717105969) on commit `e51d369545ee591ec62d4a2118409289faca2879`.
- [x] Debug APK assembly and shared-signature verification passed.
- [ ] `testDebugUnitTest` did not complete before the 35-minute job timeout; no test report artifact was produced.
- [ ] `lintDebug` was skipped because the Unit tests step did not complete.
- No individual hanging test has been identified. Do not mark the approval-cleanup regression or full Android suite as tested until a successful run provides evidence.

## Android chat approval cleanup and CI timeout (2026-12-21)

- [x] Pending approval UI entries are now cleared for the completed chat session in the transport's `finally` block on all terminal paths.
- [x] Added a JVM regression proving cleanup removes only approvals for the target session and preserves other sessions' approvals.
- [x] Android workflow job timeout raised from 20 to 35 minutes after the prior attempt reached the 20-minute limit during Unit tests. CI execution for this change is pending; no test/build/lint pass is claimed.


## Android stale-generation valid-frame regression (2026-12-06)

- [x] Extended the mock-transport regression to inject a valid `status.result` text frame from a replaced WebSocket; it must be discarded before application delivery, while the active generation remains unchanged.
- [ ] CI and local Gradle verification are pending. Test-only coverage; production transport and security behavior are unchanged.
## Android stale WebSocket upgrade callback regression (2026-12-05)

- [x] Added a JVM mock-transport test for a delayed `onOpen` callback from a socket replaced by reconnect; it asserts the stale socket is cancelled, no authentication frame is sent, and the active connection state is unchanged.
- [ ] CI execution and local Gradle execution are pending. This is regression coverage only; no production transport or security behavior changed.

## Multi-socket credential reissue isolation regression (2026-11-30; CI pending)

- [x] Added a WSS regression with two authenticated sockets for one device and one unrelated device; reissue must close both matching sockets with code 1008 while preserving the unrelated connection until listener shutdown.
- [ ] GitHub Actions validation for this test is pending. No production code or authorization policy changed; no local pytest run was available.

## Credential reissue invalidation regression (2026-11-29; CI passed)

- [x] Added a WSS test for re-pairing the same device: the old credential stops verifying, the new credential verifies, and its already-authenticated idle socket closes with policy code 1008.
- [x] GitHub Actions [#46215405400](https://github.com/song-nguyet/emrg/actions/runs/46215405400) completed successfully: Ubuntu host tests 430 passed; Windows host tests 423 passed, 7 skipped; Electron main/preload, renderer tests, TypeScript check, production build and Node suite-count guard passed. Existing renderer chunk-size warning (>500 KB) remains. No production code or authorization policy changed.

## Immediate WSS credential-change invalidation (2026-11-28)

- [x] Host-service observers fire after successful v1/v2 credential issuance or reissue and revocation, outside the lifecycle lock.
- [x] WSS listener tracks authenticated sockets by device ID and closes all sockets for a changed credential with policy close code 1008; request-time identity checks remain enabled.
- [x] Regression coverage includes v1 redemption/revocation callbacks, v2 redemption callback and immediate closure of an idle authenticated socket after revocation. GitHub Actions [#46097140748](https://github.com/song-nguyet/emrg/actions/runs/46097140748) completed successfully: host tests Ubuntu 429 passed; Windows 422 passed, 7 skipped; Electron main/preload 189 passed, 9 skipped; renderer 785 passed across 49 files; TypeScript, production build and Node suite-count guard passed. The renderer build reports a >500 KB chunk warning.
- [ ] Verify on a physical Android/Windows pair. Already-dispatched host operations are not rolled back by socket closure; Android does not replay the request.

# EMRG Feature Inventory

Test counts are measured, never stored: `uv run --no-sync python3 scripts/check-doc-count.py --measure`.

Source-tree audit inventory. Source-inspected does not mean runtime-tested.

## Current Android/Windows pairing snapshot (2026-11-23; supersedes older milestone notes below)
- Fresh pairing requests only read-only `status` by default. All other requestable scopes are explicit opt-ins; the host's configured scope ceiling and local approval remain authoritative.
- Re-pair preselects the existing host grants plus an explicitly requested additional scope. Legacy placeholder scopes are filtered from requests.
- Electron CompanionPanel exposes host scope-ceiling selection for the one-time pairing code (default unchanged: `status`, `sessions.list`, `chat.send`) and per-request narrowing. Pending approvals default to `status` when requested, otherwise one requested scope; the host approves only a non-empty subset. Main-process IPC bounds the shape, while Python validates the canonical allowlist and requested-set containment.
- Android CI run [#45102656004](https://github.com/herbalblitz/emrg/actions/runs/45102656004) passed APK assembly, shared debug-signature verification, JVM unit tests, lint and artifact upload on commit `b76cfcb5f7a470cc5f57533649eb66c07e90f7db`, including the device-request safety tests. The newer request-correlation/cancellation tests on `c99b2b3bb19cc0f8742056762f56bfb12361e0b7` are awaiting CI. This does not establish physical-device Keystore behavior or Android-to-Windows end-to-end interoperability.

## Windows Companion scope controls (2026-11-22; CI #44979031932 passed)
- [x] Host scope ceiling selection is wired from Electron UI through fixed IPC to the existing `CompanionRuntime.start(scopes=...)` contract; Python remains the canonical validator.
- [x] Per-device approval UI sends a non-empty selected subset through `pairing.decide`; backend rejects scopes not requested by that device.
- [x] Regression tests passed for host ceiling forwarding, least-privilege per-device defaults, empty-selection rejection, and bounded named IPC payloads. CI #44979031932: Ubuntu host 427 passed; Windows host 420 passed, 7 skipped; Electron main/preload 189 passed, 9 skipped; renderer 785 passed; TypeScript, production build and Node-count guard passed.

## Core runtime
- [ ] Agent orchestration/providers
- [x] Daemon WebSocket transport/local auth inspected
- [ ] Lifecycle/reconnect end-to-end tests
- [x] Protocol dataclasses and GUI response-type map partially reviewed
- [x] Android protocol fixtures, frame parser, request-stream reducer, validated task/session command builders added (CI validation pending). Session schemas documented; Android transport not connected.
- [ ] Sessions, tools, approvals, workspace, sandbox
- [ ] Memory, skills, subagents, scheduler, evolution
- [ ] Logs/diagnostics, CLI/TUI

## Desktop GUI (Electron)
- [ ] Onboarding/config; chat/composer; Ask/Auto; streaming/stop
- [ ] Sessions/results/settings/approvals
- [ ] Workspace/file editor; memory/skills/tasks/evolution
- [ ] GitHub/device login; accessibility/localization/themes

## Windows
- [x] Platform-specific shell/daemon branches located in repository
- [ ] Startup/wrappers/process shutdown/restart verified
- [x] Release packaging source and Windows Inno Setup compile smoke test baseline inspected (not clean-install proof)
- [ ] Runtime packaging, installer/PATH/shortcuts/uninstall
- [ ] Sandbox, upgrades/rollback, clean-machine smoke, CI artifact/checksum

## Android
- [x] Native Kotlin/Compose scaffold with interactive mock chat, send/receive and demo/offline state (no real host connection).
- [x] Transport interface includes stream callback; demo mock emits cancellable chunks; Compose renders interim text and Stop cancels request coroutine (CI passed in run `44239121243`).
- [x] Mock transport extracted with tests for demo response and transport failure fallback (CI passed)
- [x] Chat state reducer tests include partial deltas, completion, cancellation preserving partial text and stale-response guards (CI passed in run `44239121243`).
- [x] Activity saved-state snapshot restores chat messages/draft, caps saved history to 60, clears transient sending state.
- [x] Device-local private SharedPreferences snapshot persists chat history/draft across app restarts; malformed snapshot falls back to fresh preview state (CI passed).
- [x] Safe chat error fallback preserves coroutine cancellation (tests added; CI passed)
- [x] CI workflow committed; debug APK build, lint, and unit tests passed in Actions for streaming integration run `44239121243` (`bc1d3bf2`); markdown renderer CI pending
- [x] WSS client primitive with system TLS + pinned host certificate fingerprint, auth-envelope send, protocol/workspace-bound auth-success validation, chat-only scoped frame construction and connection generation guards; dedicated opt-in host WSS listener implements device authentication and bounded scope-gated dispatch.
- [x] Credential-safe QR descriptor parsing: WSS-only, strict allowlist, mandatory <=180-second expiry; endpoint query/user-info/fragment and invalid ports rejected.
- [x] Electron CompanionPanel exposes explicit listener start/stop, QR display/copy, pending device approvals and approve/reject through guarded named IPC (renderer tests, TypeScript check and production build passed in CI #44659155014).
- [x] Android Devices route lists registered devices and revokes other devices through `devices.list` / `devices.revoke` under `devices.manage`; self-revocation is hidden in the UI and rejected by the host. Request exceptions now map to a safe recoverable state, while coroutine cancellation is rethrown (JVM regression tests passed in Android CI #45102656004).
- [x] `CompanionConnection.request` reply correlation/cancellation test seam extracted to `CompanionRequest.kt`; JVM coverage includes request-ID filtering, terminal result/error, refusal, timeout, cancellation, send-exception cleanup and connection-epoch invalidation. Android CI [#45928193631](https://github.com/song-nguyet/emrg/actions/runs/45928193631) passed on `7067c95a28e94ae016df3138ff25f663575c1782`: debug APK assembly, shared signature verification, 195 JVM tests (0 failures), lint, test-report upload and APK artifact upload.
- [ ] Windows-side registered-device registry UI, physical-device Keystore validation and Android-to-Windows end-to-end validation remain open.
- [x] Android authenticated WSS client validates the host's `auth.ok` response and exact approved workspace/scopes (regression tests added; earlier Android CI passed; physical host interoperability remains unverified).
- [x] Compose offline session UI: list/select/create/rename/delete, isolated per-session messages/drafts (CI passed).
- [x] Protocol frame parsing + request-stream state reducer for streaming/tool lifecycle/cancel/error/connection-loss (CI passed in run `44239121243`).
- [x] Offline UI integration for response streaming, partial text display and Stop/cancel action (no live transport; CI passed in run `44239121243`).
- [x] Tool Activity component wired into transient chat state and Compose rendering; lifecycle reducer tests added (CI pending; protocol events not yet connected to live transport).
- [ ] Daemon session synchronization; tool approval UI
- [ ] SAF workspace; memory; skills; tasks; evolution
- [ ] Opt-in notifications; settings/export; accessibility/offline states

## Audit docs
- `PROJECT_AUDIT.md`
- `FEATURE_INVENTORY.md`
- `ROADMAP.md`
- `DAEMON_PROTOCOL_AND_ANDROID_SECURITY.md`
- `NEXT_GENERATION_REBUILD_POLICY.md`
- `CLIENT_PROTOCOL_CONTRACT.md`
- `WINDOWS_PACKAGING_AUDIT.md`
- `ANDROID_REMOTE_PAIRING_SECURITY_DESIGN.md`

- [x] Source-verified session command/reply schemas documented; protocol transport mismatch corrected in module header.

Status: **Source-inspected** = checked code; **Implemented** = code exists; **Tested** = test actually executed and passed.

## Companion security increment

- [x] Host frame schema strictness: duplicate JSON keys, unknown fields and invalid Unicode fail closed; host parser tests passed in CI #44659155014 on Ubuntu and Windows.
- [x] Host v1 and pairing-v2 validators enforce UTF-8-only byte payloads (UTF-16/32 rejected); regression tests passed in CI #44659155014 on Ubuntu and Windows.
- [x] WSS listener emits JSON text frames for auth/status/session/pairing responses; mock transport tests reject accidental binary frames (CI #44659155014: passed on Ubuntu and Windows).
- [x] Registry same-instance thread serialization for credential issue/revoke/read; concurrent-issuance test added. Cross-process lock and Windows ACL hardening are open.
- [x] Host TLS identity generation/persistence, protected TLS context loading, daemon-owned opt-in WSS lifecycle, and transaction-bound v2 QR descriptor creation are integrated in source; latest host security CI #44659155014: passed on Ubuntu and Windows.
- [x] Trusted local React CompanionPanel approval/QR UI is wired through named IPC (renderer CI #44659155014: passed); [ ] Windows-side device-registry management UI and Android-to-Windows live pairing E2E remain open.

## Host TLS identity (implementation status)
- [x] P-256 self-signed certificate generation, exact SAN host binding, SHA-256 fingerprint, bounded validity and certificate-purpose validation.
- [x] Stable identity persistence; no silent regeneration on missing/corrupt state; explicit reset/rotation.
- [x] Windows DPAPI-protected private key and POSIX restrictive file modes; atomic writes.
- [x] TLS context loader, TLS 1.2 minimum, no socket creation; process-local provisioning/context lock.
- [x] Python TLS identity tests cover persistence, corruption, SAN mismatch, key mismatch, atomicity, and DPAPI-backed key file selection (cross-platform CI previously passed).
- [ ] Windows DPAPI/ACL hardening review and physical-device Android Keystore validation remain open.

## Authentication replay defense
- [x] Require client auth nonce minimum length 16 bytes.
- [x] Add process-local per-device replay cache with 10-minute expiry, capacity bound and thread-safe atomic consume.
- [x] Duplicate nonce and cache exhaustion reject authentication.
- [ ] Decide restart persistence or challenge-response requirements and implement transport handshake before production listener.

## Companion TLS trust and auth nonce guard
- [x] Android per-connection exact leaf SHA-256 pin trust manager supports pinned self-signed host certificates; validity dates are enforced during TLS handshake and default hostname verification remains active.
- [x] Host fingerprint string is colon-delimited uppercase bytes for Android QR/parser compatibility.
- [x] Host auth nonce is minimum 16 bytes and consumed once per device with bounded 10-minute process-local replay cache; capacity exhaustion fails closed.
- [x] Android pinned-certificate trust and pairing transport build/JVM tests are covered by Android CI; [ ] physical-device Keystore validation and live host pairing E2E remain open.

## Host QR descriptor generation
- [x] Generate Android-compatible, credential-free v1 pairing descriptor with WSS endpoint and SHA-256 pin.
- [x] Reject endpoint host outside certificate SAN and invalid/insecure endpoint forms.
- [x] Enforce QR expiry at no more than 180 seconds.
- [x] Daemon runtime starts an explicit IP-bound listener, opens a status-only Pairing v2 transaction, and returns a short-lived v2 QR descriptor containing the pairing ID; runtime tests are included in Companion Security CI.
- [x] Integrate v2 descriptor display/copy and pending approval/rejection into React CompanionPanel (renderer CI #44659155014: passed).

## Companion listener safety primitives
- [x] Host Companion defaults disabled; explicit enable gate protects pairing and auth entry points, and disable invalidates outstanding pairing transactions.
- [x] Listener configuration validation rejects hostname/DNS inputs, wildcard binds, multicast/reserved addresses, privileged/out-of-range ports, and unbounded resource/timeout settings.
- [x] Dedicated opt-in WSS listener binds only after explicit host enable; TLS context loads before bind, frame/connection/timeouts bounded, authentication required as first frame, stop closes clients, concurrent starts are rejected, and disable/stop during asynchronous bind closes the late server instead of resurrecting it.
- [x] Host-service disable lifecycle observer stops the listener, closes active WSS clients and invalidates pending pairings; transport tests cover auth + scoped status and disable shutdown.
- [x] Read-only `sessions.list` WSS dispatch uses the approved credential's stored workspace path (never a client-supplied cwd), requires the `sessions.list` scope and returns correlated, allowlisted metadata (max 200 records; bounded text and message counts); tests cover workspace binding, data redaction and unauthorized dispatch.
- [x] Local pairing transaction bounds workspace/device/secret inputs, rejects malformed UTF-8 and invalid scope collections, and validates approval/cancellation IDs and strict boolean decisions; regression tests cover malformed inputs and one-time approval.
- [x] Active WSS device sessions revalidate the authenticated device's current registry authorization before each request; host-service credential issue/reissue and revocation also notify the listener to close matching authenticated sockets immediately, including idle sockets. Registry read failures fail closed; tests cover service notifications and idle-socket revocation.
- [x] Pairing-v2 credential reissue regression covers two simultaneous authenticated sockets for the rotated device and verifies an unrelated device's socket remains open; physical Android and live Windows E2E remain open.
- [x] CI run [#46559228228](https://github.com/song-nguyet/emrg/actions/runs/46559228228) completed successfully: Ubuntu and Windows host-security jobs, Electron main/preload tests, renderer unit tests, TypeScript check, renderer production build and measured Node-suite count guard all passed. No local test execution or physical-device validation was performed.
- [x] WSS session listing returns only bounded, allowlisted metadata; local cwd, transcripts, and arbitrary meta fields are excluded.

## Trusted local Companion control bridge
- [x] Daemon owns a disabled-by-default `CompanionHostService` and an allow-listed `CompanionLocalControl` facade; credential registry path is daemon-owned.
- [x] Authenticated daemon command routes only status, pending pairing list, pairing decision and cancellation; unknown operations and malformed payloads fail closed.
- [x] Electron Main exposes fixed status/pending/decision IPC handlers and validates primary BrowserWindow, top-level frame, and local `file://` origin.
- [x] Preload exposes only named Companion methods; preload API contract test updated.
- [x] Daemon owns explicit listener start/stop, TLS identity provisioning, and v2 QR descriptor generation; Electron Main/Preload expose fixed guarded lifecycle IPC methods.
- [x] React renderer CompanionPanel implements explicit host start/stop, QR descriptor display/copy, pending approval list and approve/reject interactions (renderer CI #44659155014: passed).
- [x] Android Devices screen lists/revokes registered devices using the `devices.manage` scope and two-step confirmation; host rejects self-revoke and audit-logs decisions.
- [ ] Full Electron↔daemon runtime tests, Windows device-registry UI, physical Android Keystore checks and live Android-to-Windows pairing remain open. This is not yet a completed end-to-end pairing implementation.

## Pairing v2 host transaction core
- [x] Host trusted-local pending v2 approval listing is bounded to display/decision metadata and SHA-256 public-key fingerprint; tests assert raw public key, client nonce, challenge bytes, and issued credential are not exposed, and redeemed transactions leave the pending queue.
- [x] Transport-independent Ed25519 device-key-bound pairing transaction with host-local approval, signed challenge fields, one-time redemption, bounded lifetime and host-service lifecycle hooks.
- [x] Unit tests cover approval gating, device/key proof binding, wrong-device and wrong-signature rejection, duplicate request/approval, expiry, cancellation and credential scope issuance.
- [x] Pairing v2 tests run explicitly in Companion Security CI #112; the run passed all seven tests including concurrent one-time redemption and pending-cap/cancel-all regression.

## Android encrypted credential envelope
- [x] Strict canonical standard-Base64 validation, exact separator count, 12-byte IV and minimum 16-byte AES-GCM ciphertext.
- [x] JVM regression tests cover canonical round-trip, malformed separators/whitespace, invalid lengths and noncanonical Base64.
- [ ] Validate actual Android Keystore encryption/decryption and key deletion on supported physical devices.

## Android request lifecycle reliability (2026-11-25)

- [x] `CompanionConnection` tracks a request epoch and invalidates in-flight reply waits when the authenticated socket disconnects, is explicitly closed, or is replaced by a reconnect attempt; epoch validation and send are serialized so a stale request is not emitted on the replacement socket.
- [x] Correlated request helper cancels and joins reply/epoch collectors on all exit paths; late replies from an invalidated connection cannot complete the pending request after the epoch change.
- [x] JVM regression coverage includes connection-epoch invalidation and late reply rejection, plus existing matching request ID, terminal error/result, refusal, timeout, parent cancellation and send-exception cleanup cases.
- [x] Android CI verification completed in [#45928193631](https://github.com/song-nguyet/emrg/actions/runs/45928193631): APK assembly, shared signature verification, all 195 JVM tests, lint and artifact uploads passed. No local Gradle build or physical-device/E2E test was performed.

## Android host policy-close lifecycle integration (2026-12-02; CI pending)

- [x] CompanionConnectionLifecycle is the shared state/epoch gate used by CompanionConnection; authenticated-to-non-authenticated transitions, explicit disconnects, and reconnect attempts invalidate pending request epochs, while the final epoch check and send are serialized.
- [x] Added a mock WebSocket factory seam with the production default still using OkHttp. A JVM integration regression invokes the real pinned-client listener callbacks with test handshake metadata, authenticates, then delivers host close code 1008; it verifies request invalidation, collector cleanup, late-reply rejection, and refusal of subsequent chat sends.
- [ ] Android CI for this regression is pending. This does not prove a physical TLS session, Android Keystore behavior, or live Android-to-Windows interoperability.

## Android transport generation isolation (2026-12-03)

- [x] Regression source added for stale close callbacks from a replaced socket generation; the test asserts the newer connection remains `CONNECTING` when the old listener later reports policy close `1008`.
- [ ] Execution evidence is pending. Do not mark this case Tested until Android JVM CI passes; no physical-device or live Windows interoperability claim is made.


## Android transport generation isolation (2026-12-04)

- [x] Source inspection confirms each asynchronous OkHttp callback (`onOpen`, text/binary `onMessage`, `onClosing`, `onFailure`) compares its captured connection generation before mutating state or forwarding frames.
- [x] JVM regression source now exercises stale `onClosing(1008)`, `onFailure`, binary-message and malformed-text callbacks after reconnect; it asserts the active generation remains `CONNECTING` and receives no stale frame.
- [ ] Do not mark this regression Tested until the Android workflow for code commit `1e1273a6055baced61c7f23ed145b8c6399b4afa` passes. Physical Android Keystore and live Android↔Windows validation remain open.


## Android CI evidence and follow-up (2026-12-08)

- Confirmed Android workflow trigger is correctly configured for pushes to `feat/**` when `android/**` or the workflow changes. The earlier empty workflow lookup used a documentation-only HEAD commit; it did not mean the Android workflow was disabled.
- The earlier run `47600452080` reported APK assembly and signature verification success, followed by Kotlin test compilation failure. The two test-source corrections were committed in `c77cae3` and `da760fc`.
- Follow-up run [`47968495239`](https://github.com/song-nguyet/emrg/actions/runs/47968495239), for `da760fc60e16ca7141d0d467d49e24c22b5e2a87`, failed at **Assemble debug APK**. Signature verification, JVM tests and lint were skipped. Its job summary is available, but detailed Gradle logs could not be retrieved in this run; the build failure cause is unknown.
- Therefore neither the corrected Kotlin tests nor lint have been verified. Status remains **verification pending** until a full workflow completes successfully. No physical-device or live Android–Windows E2E claim is made.


## Android CI dependency-resolution evidence (2026-12-10)

- [x] Retrieved the detailed log for run [#47968495239](https://github.com/song-nguyet/emrg/actions/runs/47968495239): `assembleDebug` failed while resolving transitive dependencies because Maven Central returned HTTP 429 Too Many Requests for multiple artifacts.
- [ ] APK assembly, signature verification, JVM unit tests and lint remain unverified for this run; downstream steps were skipped.
- [ ] A retry of the failed GitHub Actions job was requested and accepted. Record its outcome only after checking the new attempt.
- This is currently an external dependency-repository rate limit, not evidence of a Kotlin source or Gradle configuration defect. No dependency or repository configuration was changed.

## Android CI retry verification (2026-12-11)

- [x] GitHub Actions run [#47968495239](https://github.com/song-nguyet/emrg/actions/runs/47968495239), head `da760fc60e16ca7141d0d467d49e24c22b5e2a87` on `feat/android-windows-platform-audit`, completed successfully on retry after the earlier Maven Central HTTP 429 dependency-resolution failure.
- [x] `assembleDebug` completed successfully; the shared debug APK certificate fingerprint matched the APK certificate fingerprint.
- [x] `testDebugUnitTest` completed successfully (`BUILD SUCCESSFUL`); the test report artifact was uploaded. The job log did not print an aggregate test count, so no count is asserted here.
- [x] `lintDebug` completed successfully (`BUILD SUCCESSFUL`); the debug APK artifact was uploaded.
- [ ] Local Gradle execution, physical Android Keystore validation, and live Android–Windows E2E remain unverified.
- This confirms CI for the code commit above, not for subsequent documentation-only commits. No source, protocol, credential, or daemon network policy changed.


## Android live chat disconnect handling (2026-12-13)

- **Implemented/tested:** connection lifecycle epoch invalidation; protocol reducer's `ConnectionLost` transition for active requests (unit test present).
- **Source-inspected gap:** `CompanionChatTransport.stream` waits for matching frames with a 600-second timeout but does not observe `CompanionConnection.state` or invoke the reducer's `ConnectionLost` action. A disconnect without a terminal frame may therefore leave the active collector waiting until timeout/cancellation.
- **Status:** not fixed; no runtime reproduction or new test execution in this audit. Keep this capability classified as source-inspected, not verified.
- **Next validation:** add a deterministic transport event-source seam and tests for disconnect/policy-close, stale frames after reconnect, explicit Stop propagation, no replay, and collector cleanup. Then run Android JVM tests, APK assembly, and lint in CI.


## Android chat disconnect cancellation integration (2026-12-15)

- [x] Chat stream collection now observes both protocol frames and the authenticated connection state; loss of authentication terminates the collector without waiting for the 600-second chat timeout.
- [x] Pending approvals belonging to the disconnected session are cleared. No prompt replay or reconnect retry was added.
- [x] Added JVM tests for mid-collection disconnect, initially disconnected state, and normal frame pass-through.
- [ ] GitHub Actions validation pending; local Gradle and physical Android↔Windows E2E not run.


## Focused chat lifecycle CI diagnostic (2026-12-24)
- [x] Added a separate GitHub Actions job with a 10-minute bound for `ChatStreamEventsTest` only.
- [x] Focused JUnit report upload runs with `always()` and warns if no report exists.
- [ ] Focused class execution result pending CI.
- [ ] Full `testDebugUnitTest` and `lintDebug` remain unverified for the approval-cleanup commit.
- The focused job is diagnostic, not a substitute for the full Android quality gate.


## Android focused-test collection race (2026-12-26)

- [x] CI log for focused job shows Kotlin compilation completed and `:app:testDebugUnitTest` began, but the job was cancelled at its 10-minute limit; no JUnit report was produced.
- [x] Source review identified a lost-emission race: `ordinaryProtocolFramesStillPassThrough` emitted into a `MutableSharedFlow` before its default-start `async` collector was guaranteed to subscribe. Updated the test collector to start `UNDISPATCHED`, ensuring subscription before the frame is emitted.
- [ ] Re-run focused test, full JVM suite, and Android lint. The change is not yet validated by execution.


## Android SharedFlow subscription barrier (2026-12-27)

- Android workflow [#51886643371](https://github.com/song-nguyet/emrg/actions/runs/51886643371) reached `:app:testDebugUnitTest` in both focused and full jobs, then both were cancelled. Neither job produced a JUnit report; this does not identify an individual test method.
- Review of `chatStreamEvents` shows it merges child flows. `CoroutineStart.UNDISPATCHED` starts the outer collector immediately but does not prove the `MutableSharedFlow` child has subscribed before emission. The pass-through regression now waits, with a bounded 1-second guard, for `frames.subscriptionCount` to become non-zero before emitting. This removes the scheduling assumption without changing production code or wire behavior.
- Validation remains pending: run the focused class, full JVM suite, APK build/signature check and lint on this commit. Do not infer a test-level hang from the cancelled job alone.


## Android chat lifecycle verification (2026-12-28)

- [x] Focused ChatStreamEventsTest completed successfully in Android workflow [#52043520625](https://github.com/song-nguyet/emrg/actions/runs/52043520625) on source/test commit 654f3d9b61291bb0674101b5a8beb00d8fd8e98c.
- [x] Full testDebugUnitTest completed successfully.
- [x] assembleDebug and shared debug-keystore signature verification completed successfully.
- [x] lintDebug completed successfully.
- [x] JUnit test reports and debug APK artifacts were uploaded by the workflow.
- The workflow passed on source/test commit 654f3d9; current branch HEAD at this audit is documentation-only commit 91a608f. No source/workflow changes after the tested commit were found in the inspected branch history.
- No aggregate test count is claimed. Local Gradle, physical Android Keystore, live Android-to-Windows interoperability, and physical-device E2E remain unverified.


## Android Stop cancellation deduplication (2026-12-28)

- [x] ChatScreen Stop no longer sends chat.cancel directly before cancelling the active stream Job.
- [x] Removed the unused CompanionChatTransport.cancelActive entry point; the stream CancellationException handler remains the single sender of best-effort chat.cancel.
- [ ] Dedicated counting/fake-transport regression test pending; CompanionChatTransport still depends on concrete CompanionConnection.
- [ ] Android CI validation for this source change pending. No live host cancellation or physical-device behavior is claimed.

## Android Stop cancellation CI verification (2026-12-29)

- [x] Verified workflow [#52207308061](https://github.com/song-nguyet/emrg/actions/runs/52207308061) for source commit `8a4efd2f3924b4afca1e68d46e3ad23c56cc6c27`: focused chat lifecycle job and full Android job both completed successfully.
- [x] Full JVM Unit Tests, debug APK assembly, shared debug-signature verification, Android Lint, JUnit report upload and APK artifact upload passed in GitHub Actions.
- [x] Stop cancellation is centralized in the stream cancellation handler; the UI no longer invokes a second direct cancel send.
- [ ] Exactly-one-cancel-frame behavior still needs a dedicated counting fake-connection regression. Do not infer that wire-count assertion from the general CI pass.
- [ ] Local Gradle, physical-device Keystore, and live Android/Windows interoperability remain unverified.
