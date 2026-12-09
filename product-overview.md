# Product Overview

> Last updated: 2026-12-09 | Current version: v1.30.0-rc2 (build 134)

## MuseTerm Control

- A MuseTerm host presents a dedicated 1-tab-1-session workspace by setting both `museterm_lan` and `museterm_control` to `true` in its restricted snapshot. Entering a MuseTerm host lands directly on the live terminal tab list with a "New tab" action (when `can_create` is granted), without a separate secondary tab directory screen.
- Selecting any tab opens a conversation bound to that tab's process, displaying the tab's current process/agent badge, live status, terminal control permission (`museterm_terminal_control`), and tab-scoped prompts. Reconnecting or switching saved computers keeps navigation under the user's control.
- `MTR1:` shows connection and chat preparation status until the first host snapshot. Older MuseTerm hosts use the existing restricted view. Ordinary WillDeep pairings retain the existing workspace experience.
- The control space uses native Material 3 colors and typography, the same computer picker, and English and Simplified Chinese resources. While a host prepares a chat the phone shows progress, with a reconnect action if the connection ends.
- An authenticated control snapshot with `museterm_terminal_tabs:true` enables the Mac terminal tab directory. The directory displays titles, terminal state, the selection on Mac, and optional AI metadata. It uses `museterm.tabs.list` and `museterm.tabs.create` with empty payloads and no `session_id`. A correlated `museterm.tabs.updated` returns the current list and separate `can_create` permission. The gateway reports failures through the standard `error` event. The phone clears both the list and its permission on disconnect or host change. Directory rows are read-only and control chats have a separate entry.

## Internet pairing (MTR1)

- A `MTR1:` QR carries a relay room, route token, one-time claim token, the inner gateway certificate SHA-256 and an expiry. The route always uses the fixed `https://j.niuwoai.com/ws/broadcast/<room>` endpoint; a custom relay origin is never accepted.
- Each inner HTTPS/WebSocket connection gets its own private `127.0.0.1` tunnel socket. The tunnel listens only for sockets it issued, relays the shared `museterm.pilot-tls.v1` frames through the existing WSS, and rejects replayed, skipped, oversized or misrouted frames. Outer TLS uses the platform trust store with redirects disabled.
- Inside the tunnel the phone first verifies the gateway certificate against the QR digest, then reuses that DER as the sole pin for the health, claim and WebSocket calls while still checking the `127.0.0.1` hostname. This includes manual connection checks from a scanned `MTR1:` code. The relay only sees Base64 TLS records.
- Route, device token and pinned certificate are stored in encrypted preferences, separate from LAN and legacy relay credentials. Reconnect opens a new tunnel and pipe; disconnect, switching hosts, revocation and app teardown release them.
- Public pairings keep the restricted-chat rules: read-only until the Mac grants `can_send`/`can_create`, no automatic resend, and revocation removes only that host.
- Protocol and verification details: [docs/PUBLIC_RELAY_PAIRING.md](docs/PUBLIC_RELAY_PAIRING.md). Not yet verified against the live relay, a real gateway through the tunnel, or a device.

## Same-network MuseTerm continuation (LAN)

- MuseTerm's default pairing QR uses `MTL2:` Base45 carrying the private IPv4, port, expiry, raw claim token and the DER's SHA-256. The phone verifies the gateway's certificate during the TLS handshake against the digest from the QR. The health and claim requests pin that certificate and still verify the hostname. The older `MTL1:` and JSON codes still work. Pairing-code expiry is decided by the gateway's health and claim responses, not the phone clock.

- Scan a MuseTerm LAN pairing QR that carries a base64 DER `certificate_der`. That certificate becomes the sole trust anchor for the pairing and is stored in encrypted credentials; OkHttp keeps hostname verification and still refuses HTTP/SSL redirects.
- LAN-pinned pairings reject relay and fallback fields/endpoints. The phone connects only to the scanned `base_url`, so a captive or redirected network cannot move the session elsewhere.
- A `state.snapshot` with `museterm_lan:true` marks a restricted host. It is read-only by default. `can_create` only says whether a new chat may be requested; `can_send` applies to the single `active_session_id` of this WebSocket. The snapshot lists only granted sessions and never exposes workspace paths or other devices.
- When the host grants `can_create`, the home screen shows “New chat”. The phone sends `session.create` with a UUID id and an empty payload only; the chat opens only after the host ACK (matching `request_id`, new `session_id`) and the new session appears in a snapshot, read-only until the Mac grants it individually.
- `session.select` switches between granted chats on this WebSocket. Each chat keeps its own history and unsent draft, and sending pauses while a switch waits for the host’s snapshot.
- A create request id is persisted per host, so a lost ACK is reconciled with a read-only `request.status` lookup (`operation:"session.create"`). The phone never repeats the create; `unknown` keeps the pending state and offers a manual status check.
- Restricted hosts hide or disable configuration, attachments, approvals, queues and jobs. The composer is text-only and keeps leading/trailing whitespace verbatim.
- Sending through the WebSocket is not acceptance. The draft and a persistent UUID request id survive disconnect and process death until the host ACKs the matching `request_id`; when the outcome is unknown the phone only performs a read-only `request.status` lookup and never auto-resends.
- Revoking a pairing removes only that host. Approval notifications are not raised for, and cannot be executed against, a restricted LAN host. Disconnecting keeps sessions, histories, drafts, and any pending create request visible; reconnect uses read-only lookups instead of replaying actions.

## Recent changes

- 会话创建等待远端匹配回执后跳转，后续发送固定到新会话；隐藏内部系统消息。
- Android 支持队列完整正文编辑、立即发送、删除与清空；Mac / Rust 网关使用一致的队列消息 ID、正文与旧文本冲突检测。编辑保留已有附件，保存等待宿主确认，失败或断线保留草稿；旧宿主缺少完整正文时不允许编辑截断预览。

队列协议、复跑命令与验收边界：[三端待发队列验证](docs/MOBILE_QUEUE_VERIFICATION.md)。

Official website: [willdeep.com](https://willdeep.com) · [README](README.md) · [Apache-2.0](LICENSE)

## Security update

- Require HTTPS/WSS for network gateways, disable redirects, and permit cleartext only on literal on-device loopback. Existing HTTP pairings require secure re-pairing; credentials are retained during upgrades.
- Remove raw gateway and push-payload error logging. Disable cloud backup and device-transfer extraction for all application data domains.
- Security evidence and authorization boundaries: [docs/SECURITY_REVIEW.md](docs/SECURITY_REVIEW.md).

## Public Android download

- Download the stable signed APK from [GitHub Releases](https://github.com/xurenlu/willdeep-android/releases/latest). Requires Android 13 or later.
- Allow installation from the browser when Android prompts, then scan the current pairing QR code in WillDeep on Mac or the WillDeep CLI.
- Release procedure and signing-key backup requirements: [docs/ANDROID_RELEASE.md](docs/ANDROID_RELEASE.md).

## Project Summary

WillDeep Android is the native mobile companion for the WillDeep Mac desktop app. The phone connects to the computer through a secure relay or a trusted HTTPS gateway, displays Agent session state, and sends control commands. The Mac remains responsible for all Agent execution and safety decisions.

## Core Features

- Identify paired computers with Windows, Linux penguin, or macOS Apple icons matching their saved system labels; unspecified systems retain the generic computer icon across home, picker, and diagnostics.
- Keep conversation text visible while typing by collapsing approvals and queued-message controls into a compact entry that dismisses the keyboard to restore the review dock.

- Read Agent responses at 17sp with 27sp line height, distinct Markdown headings and spaced lists, and horizontally scrollable code blocks. Conversation tabs use a compact segmented control; approvals use consistent primary/secondary buttons and neutral surfaces. The composer keeps its familiar toolbar while reducing empty input space.

- Edit each paired computer's local alias and system label (macOS, Linux, Windows, or unspecified) from the computer picker, even while offline. Labels persist across reconnection and rescanning the same pairing; the original name and a stable short identifier remain visible. New CLI QR codes report the system through an explicit name prefix; legacy QR codes require a manual system label.

- Pair with the Mac Mobile Gateway by scanning a short H5 QR URL such as `?r=<room>&t=<token>`, scanning the legacy JSON payload, or receiving a matching `willdeep://mobile/pair?...` deep link from the H5 page.
- Accept HTTPS LAN/Tailscale fallback endpoints from `fallback_base_urls` or `base_url#tailscale=100.x.x.x` QR hints.
- Show localized invalid-payload errors for malformed QR content or missing required pairing fields.
- Require pairing payload desktop name and expiry fields before sending health or claim requests.
- Reject malformed or unsupported gateway base URLs locally before sending health or claim requests.
- Reject pairing payloads missing an explicit protocol version locally before sending health or claim requests.
- Reject unsupported Mac pairing payload protocol versions locally before sending health or claim requests.
- Reject expired Mac pairing payloads locally before sending health or claim requests.
- Reject malformed Mac pairing payload expiry timestamps locally before sending health or claim requests.
- Check Mac gateway health from either a pairing payload or the saved paired Mac, then display server version plus pairing availability without blocking paired-device diagnostics when new pairing is disabled.
- Store long-lived device tokens securely on Android, migrate the legacy single-Mac credential automatically, recover safely from stale Keystore-encrypted pairing data, and switch between multiple paired remote Macs without rescanning.
- Connect to the Mac gateway over WebSocket.
- Retry Mac gateway health checks, pairing claims, and WebSocket connections against saved secure fallback endpoints when the primary endpoint is unreachable.
- Put the selected remote Mac at the top of the home hierarchy, with a bottom-sheet computer picker, per-device last-response information, and scan/remove controls.
- Browse sessions through All, Working, Needs Confirmation, and Completed filters, grouped by project when project metadata is available or by workspace for older Mac gateways, with the newest three sessions shown by default and per-group expansion for older sessions.
- Switch between all sessions and a single project/workspace from the compact scope control above the filters.
- Keep the mobile app portrait-only and lead the home hierarchy with remote Mac status instead of a decorative page title.
- Surface the Ask WillDeep composer and queued requests directly after pairing so sending Mac Agent tasks is the primary mobile flow.
- Use the mobile composer icon toolbar, attachment entry, top-aligned input, and send button. While the Agent responds, sending adds text and images to the current session queue without stopping the current turn; empty drafts disable the button. Bottom-sheet pickers select approval mode, provider, model, skills, experts, and plugins.
- Render pending tool and patch confirmations directly inside their owning home-session card as well as in the session composer, while leaving changed-file details on the desktop.
- Collect approvals, typed questions, patch reviews, and failed phone commands in a dedicated attention center without removing inline approval controls from their owning home session.
- Provide connection diagnostics for the selected remote Mac, including truthful Mac App response state, measured gateway latency, LAN/Tailscale route classification, multi-Mac switching, the five-second/twenty-second recovery policy, and redacted sharing.
- Split session detail into Conversation, Actions, and Changes tabs while preserving the full composer on the Conversation tab.
- Accept shared plain text from other Android apps, combining shared subject/title and body/URL content before loading it into Ask WillDeep for forwarding to the Mac.
- Import highlighted Android text actions directly into Ask WillDeep for forwarding selected requirements or code snippets to the Mac.
- Automatically resume the Mac gateway connection on app start and foreground return for paired devices.
- Reconnect temporary WebSocket disconnects with bounded backoff and require pairing again when the Mac rejects a revoked token.
- Preserve unsent task text and pending action cards when the WebSocket is unavailable.
- Treat WebSocket/relay connectivity as transport only, mark a Mac online only after a real Mac App event, poll every five seconds, and wait twenty seconds before showing the Mac reconnecting state.
- Explain the relay's stale-token isolation when the server channel is connected but the Mac stays silent, and provide a direct action to scan the Mac's current pairing QR code again.
- Notify the Android user when the Mac needs attention for tool approval, patch review, typed confirmation, or `ask_user` input.
- Let safe approval and patch notifications send direct approve/reject decisions, while requests that need typed input open the matching session for continued conversation.
- Request Android 13+ notification permission and use a high-priority WillDeep attention notification channel.
- Integrate Umeng U-Push as the first real remote-push provider, gated by `UMENG_PUSH_ENABLED`, `UMENG_APPKEY`, and `UMENG_MESSAGE_SECRET` so builds stay safe before credentials and privacy consent are ready.
- Store the Umeng device token locally and optionally register it with the Mac gateway through `push.register` for later server-side attention push delivery.
- Convert Umeng custom attention payloads into the existing Android review/input notification flow.
- Show recent mobile command status so the user can see whether the Mac gateway accepted or rejected a request.
- Send phone-originated coding requests with an optional Mac workspace path in live acceptance so WillDeep edits the intended desktop repository, omitting any stale selected session id when the workspace path is supplied.
- Use localized English and Simplified Chinese UI resources.
- Display gateway status, paired desktop name, protocol version, sessions, selected session, and recent event log.
- Display recent Mac-side conversation messages with lightweight Markdown support for fenced code blocks, bullet and ordered lists, images, and simple tables, follow streaming assistant deltas, and auto-scroll session details to the bottom of the chat.
- Hide the internal vision-model description that the Mac app may append to a user message for non-vision Agent providers, keeping that model-only context out of the visible Android conversation.
- Label hidden assistant thinking, tool activity, and waiting-for-visible-output messages clearly when a raw payload exists, and hide fully empty message rows.
- Show when the Mac is still streaming an assistant response and clear the indicator on `message.done`.
- Track Mac-side changed-file activity for acceptance evidence without rendering changed-file review cards on Android.
- Send `session.list`, `session.create`, `session.select`, `message.send`, and `turn.stop` commands.
- Attach selected mobile run context (`approval_mode`, `provider_id`, `model`, `skills`, `experts`, and `plugins`) to `message.send` payloads for Mac-side handling.
- Restore pending tool and patch approvals from the initial Mac snapshot, then send `tool.decide` or `patch.decide` back to the Mac.
- Require typed `confirm` input before approving danger-tier Mac tool calls that include `requires_confirmation`.
- During strict live acceptance, automatically approve pending Mac tools only when they require neither an answer nor typed confirmation, preserving the existing safety gates.
- During strict live acceptance, run only the live Mac gateway instrumentation test when a live payload is present, preserve partial ack/activity markers, and record host-side target-file changes as fallback evidence when Android receives code activity but misses the exact target-file event.
- Remove completed Mac tool approvals from the approval panel when `tool.updated` reports a non-pending state.
- Remove completed Mac patch proposals from the approval panel when `patch.upsert` reports a non-pending state.
- Answer Mac-side `ask_user` prompts from the Android approval panel.
- Approve or reject pending patch proposals from Android while leaving detailed diff review on the desktop.
- Display Mac background jobs and kill running jobs through the gateway.
- Read text files from the selected Mac session workspace through desktop-mediated `file.read`.
- Display queued Mac requests and control the selected session queue through `queue.update`.

## Technology Stack

- Language: Kotlin
- UI: Jetpack Compose + Material 3
- Concurrency: Kotlin coroutines and Flow
- Networking: OkHttp HTTP and WebSocket
- QR scanning: CameraX preview + ML Kit barcode scanning
- Notifications: Android notification channels with direct approval/rejection actions
- Remote push: Umeng Android SDK (`common` + `asms` + `push`) with custom payload handling
- Storage: AndroidX Security encrypted shared preferences
- Build: Gradle Kotlin DSL, Android Gradle Plugin, Kotlin Compose compiler plugin
- Integration verification: JVM local mock gateway tests, Android instrumented Compose pairing/WebSocket/message streaming/tool and patch approval smoke test, imported-task composer smoke test, optional live Mac gateway connected/message-dispatch/Agent-activity/code-activity/target-file smoke path, connected-device smoke runner with desktop-authenticated fresh pairing payload fetch, plus Ruby stdlib mock gateway script with JSON and Markdown reports

## Gateway API Overview

| Method | Path | Description |
| --- | --- | --- |
| `GET` | `/mobile/health` | Check Mac gateway status, version headers, protocol version, and pairing availability. |
| `POST` | `/mobile/pair/claim` | Claim a short-lived pairing token and receive a device token. |
| `GET` | `/mobile/ws` | Open the authenticated WebSocket command and event channel. |
| WS | `tool.decide` | Approve, reject, or answer Mac-side tool approval requests. |
| WS | `patch.decide` | Approve or reject Mac-side patch proposals. |
| WS | `diff.get` | Request the unified diff for a pending patch proposal. |
| WS | `job.kill` | Ask the Mac to stop a running background job in the selected session. |
| WS | `file.read` | Request a text file from the selected Mac session workspace. |
| WS | `queue.update` | Add, remove, clear, or immediately send queued requests on the Mac. |
| WS | `push.register` | Optionally register the Android Umeng device token with the Mac gateway for remote attention push delivery. |
| WS | `message.append/delta/done` | Display Mac-side conversation updates. |
| WS | `worktree.updated` | Track Mac-side changed-file activity for acceptance and diagnostics without rendering a mobile review panel. |

## Run

```bash
./gradlew :app:assembleDebug
```

Install a debug APK only on a dedicated test device. For the release build, use scripts/security_device_check.rb after a signed in-place installation; it does not uninstall or clear the user application. Historical live smoke commands below require a trusted HTTPS gateway or an explicitly configured on-device loopback route.

## Verification

```bash
ruby scripts/mobile_gateway_mock_integration.rb
ruby scripts/android_connected_smoke_test.rb
MOBILE_GATEWAY_PAIRING_PAYLOAD='{"base_url":"https://gateway.example.com","pairing_token":"...","protocol_version":"mobile-gateway.v1","desktop_name":"WillDeep Mac","expires_at":"2026-06-14T12:02:00Z"}' MOBILE_GATEWAY_LIVE_MESSAGE='Create or update WILLDEEP_ANDROID_LIVE_ACCEPTANCE.md in the current workspace.' MOBILE_GATEWAY_EXPECT_AGENT_ACTIVITY=1 MOBILE_GATEWAY_EXPECT_CODE_ACTIVITY=1 MOBILE_GATEWAY_EXPECTED_TARGET_FILE=WILLDEEP_ANDROID_LIVE_ACCEPTANCE.md ruby scripts/android_connected_smoke_test.rb
REQUIRE_MOBILE_GATEWAY_LIVE_ACCEPTANCE=1 MOBILE_GATEWAY_LIVE_MESSAGE='Create or update WILLDEEP_ANDROID_LIVE_ACCEPTANCE.md in the current workspace.' MOBILE_GATEWAY_EXPECT_AGENT_ACTIVITY=1 MOBILE_GATEWAY_EXPECT_CODE_ACTIVITY=1 MOBILE_GATEWAY_EXPECTED_TARGET_FILE=WILLDEEP_ANDROID_LIVE_ACCEPTANCE.md ruby scripts/android_connected_smoke_test.rb
ruby scripts/mobile_gateway_live_acceptance.rb
./gradlew :app:testDebugUnitTest :app:assembleDebug
./gradlew :app:assembleDebugAndroidTest
```

The JVM client integration test covers the real `MobileGatewayClient` against a local mock gateway. The instrumented Compose smoke test drives pairing, WebSocket connection, initial snapshot display, `message.send`, streamed assistant text, danger-tier `tool.pending` typed confirmation, `tool.decide`, `patch.upsert`, `diff.get`, and `patch.decide` against an in-process gateway mock. The connected-device smoke runner writes `build/android_connected_smoke/report.json` and `build/android_connected_smoke/report.md`, records a skipped report when no Android device is attached, can fetch a fresh desktop-authenticated pairing payload by preferring `POST /mobile/pairing/rotate` and falling back to legacy `GET /mobile/pairing` only for older Mac gateways, validates live pairing payload JSON, required fields, protocol version, an HTTP/HTTPS `base_url` with a host, and a strict ISO8601 expiry timestamp, then checks the Mac gateway `/mobile/health` endpoint for host-side reachability and pairing availability before passing the payload to instrumentation. When no live payload or desktop gateway variables are provided, it can auto-discover WillDeep's default runtime desktop-token file under macOS Application Support and use `http://127.0.0.1:8877` for desktop-authenticated pairing rotation; if a device is attached but no live payload is available, normal smoke records skipped connected-instrumentation steps instead of running a guaranteed-failing device test. Mac gateway HTTP preflights use direct connections so local proxy environment variables cannot divert LAN requests. When devices are attached and a live payload is available, it captures IPv4-redacted Android network diagnostics, checks Android device-side gateway reachability through `adb shell`, clears live smoke logcat markers, filters connected instrumentation to the live Mac gateway test, and collects `WillDeepLiveSmoke` markers after instrumentation. It can pass a fresh Mac pairing payload to a live-gateway instrumentation test through either `MOBILE_GATEWAY_PAIRING_PAYLOAD`, explicit `MOBILE_GATEWAY_DESKTOP_BASE_URL` plus `MOBILE_GATEWAY_DESKTOP_TOKEN`/`MOBILE_GATEWAY_DESKTOP_TOKEN_FILE`, or the default runtime token-file auto-discovery path; reports identify whether the payload came from `env`, `desktop-rotate`, `desktop-get`, or `none`, whether auto-discovery was used, next actions for missing payloads/devices/live messages/activity checks, and `acceptance_evidence` rows for the live payload, Mac health preflight, Android device, device reachability, live instrumentation, `message.send` acknowledgement, post-send Mac Agent activity, post-send Mac code activity, and the requested target file. When `MOBILE_GATEWAY_LIVE_MESSAGE` is also set, the live instrumentation sends a real `message.send` command, waits for Mac acknowledgement, and emits an acknowledgement marker. When `MOBILE_GATEWAY_EXPECT_AGENT_ACTIVITY=1` is also set, it waits for Mac-side Agent activity after the send and does not count a mobile user-message echo as activity; accepted evidence is responding state, assistant output, tool/patch/job updates, or worktree changes. When `MOBILE_GATEWAY_EXPECT_CODE_ACTIVITY=1` is also set, it waits for a stricter code/workspace signal: pending tool, patch proposal, live job, or worktree file change. When `MOBILE_GATEWAY_EXPECTED_TARGET_FILE` is set, it also waits until that path appears in Mac patch or worktree activity, and the host runner records a `host_target_file` fallback when the requested Mac workspace file changes after the Android-originated command. `REQUIRE_MOBILE_GATEWAY_LIVE_ACCEPTANCE=1` turns the runner into the final acceptance gate: it exits non-zero unless live payload, health, Android device, device reachability, live instrumentation, message ack, accepted ack marker, enabled Agent activity check with a concrete Mac activity signal, enabled code activity check with a concrete Mac code signal, configured target file, and target-file signal or host target-file change all pass. `scripts/mobile_gateway_live_acceptance.rb` wraps that final gate into one command, supplies a default workspace-edit request targeting `WILLDEEP_ANDROID_LIVE_ACCEPTANCE.md` with a unique run marker, writes `build/mobile_gateway_live_acceptance/report.json` and `report.md`, mirrors the strict smoke failures for handoff, records Android version, payload source, non-secret request profile, target filename, attached device count, ack/activity/code-activity/target-file markers, host target-file marker, SHA256 hashes for the underlying smoke reports, and adds a Mac Gateway preflight section for default token-file presence plus public health reachability/version/protocol/pairing metadata. Pairing payloads, bearer tokens, and live messages are redacted from reports. The Ruby gateway integration script writes `build/mobile_gateway_mock_integration/report.json` and `build/mobile_gateway_mock_integration/report.md`, verifies that `ack` and `error` envelope IDs correlate with the originating mobile command IDs, and checks that snapshots include pending tools plus patch proposals.

## Known Gaps

- Live Mac gateway testing still requires an attached Android device plus a fresh two-minute Mac pairing payload at run time.
- Project grouping falls back to workspace grouping until the connected Mac gateway includes `project_id` and `project_name` in session/workspace payloads.
- Additional locales beyond English and Simplified Chinese are pending.

## 三端运行配置（1.26.0-rc4）

手机通过 `session.configure` 修改选中会话的审批模式、供应商、模型和上下文选择，宿主校验后回传实际状态。四档为 strict、smart、workspace-write、full-access；只读工作区不开放审批档位选择。详细协议和验收边界见 `docs/MOBILE_RUN_CONTEXT.md`。
