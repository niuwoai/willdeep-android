# Public internet pairing (`MTR1:`)

> Status: implemented, not deployed. Android 1.29.0-rc2 (build 132). Shared protocol decision:
> [MuseTerm internet access design](https://github.com/niuwoai/museterm/blob/develop/docs/decisions/2026-12-04-mobile-internet-access.md).

## Pairing code

`MTR1:` + Base45 of exactly 116 bytes:

| bytes | field |
| --- | --- |
| 16 | relay room ID (lowercase hex after `mtr-`) |
| 32 | route token (`Authorization: Bearer` on the outer WebSocket) |
| 32 | one-time gateway claim token (only sent inside TLS) |
| 32 | SHA-256 of the inner gateway certificate DER |
| 4 | expiry, big-endian Unix seconds |

The QR only carries route identifiers and the claim material. It never carries a device
token or a relay origin: the route always resolves to the fixed
`https://j.niuwoai.com/ws/broadcast/<room>`. JSON pairing payloads that try to inject
`public_relay`, or that use an `mtr-` room through the legacy `relay_room` fields, are
rejected, so the old LAN/relay paths and the public path cannot be mixed.

## Transport

1. The phone opens a private loopback listener on `127.0.0.1` with an admission-only
   `SocketFactory`. Each HTTPS/WebSocket connection OkHttp makes through it gets a fresh
   loopback port that the listener previously recorded; any other connection to that port
   is closed immediately. No other app input selects or reuses the loopback endpoint.
2. Each accepted socket opens one outer WebSocket to the fixed relay URL with the route
   token in the `Authorization` header. Outer TLS uses the platform trust store, follows
   no redirects, and disables connection retries. Frames are the shared
   `museterm.pilot-tls.v1` JSON: `open` / `ready` / `data{seq,tls}` / `close{seq}` with an
   unpadded Base64 fragment of at most 8192 bytes and an independent sequence per
   direction. One tunnel admits at most four simultaneous pipes; readiness has an 8 s
   deadline, TLS 15 s, outer text frames are capped at 16 KiB and queued outbound TLS
   bytes at 256 KiB. A new UUID pipe is used for every inner connection; `open` is
   retried but never creates a second pipe.
3. Inside the tunnel, the phone first verifies the gateway certificate against the QR
   SHA-256 during the TLS handshake; a mismatch aborts before any claim request. The
   captured DER is then the only trust anchor for the pinned HTTPS health/claim calls and
   the pinned inner WebSocket, with hostname `127.0.0.1` still verified. Because the code
   does not carry the Mac's gateway port, these inner URLs and the `Host` header use the
   phone's own ephemeral loopback port; the gateway sees the request arrive through the
   host side of the tunnel. Both TLS layers are therefore verified, and the relay only
   sees Base64 TLS records.
4. Received frames that are unknown, wrongly routed, replayed, skipped, sent before
   `ready`, or larger than the limits end that pipe and the local socket. A pipe never
   outlives its inner connection.

## Credentials and lifecycle

- On successful claim the phone stores the route (room + token), the gateway device token,
  and the pinned certificate DER in the existing `EncryptedSharedPreferences`
  (`DeviceTokenStore`). Route and device credentials have separate fields from the legacy
  relay (`relay_room`/`relay_token`) and from LAN pinned credentials. Decoding drops a
  public entry that has a plain `base_url`, fallback endpoints, a missing/invalid
  certificate, or malformed route values.
- The public credential is always treated as restricted (`isRestrictedLan`): the existing
  read-only default, per-session `can_send`/`can_create`, revoke handling, draft/pending
  request reconciliation and "never auto-resend" rules apply unchanged.
- Every reconnect opens a new tunnel and a new pipe. Disconnect, forgetting the host,
  selecting another host, authentication rejection, or app teardown cancels the
  connection job; the tunnel closes its listener and every attached pipe, which releases
  the outer WebSockets.
- The relay route identity ignores the route token, so re-signing a pairing code (which
  rotates the claim token) does not create a duplicate host.

## Entering MuseTerm Control

After the `MTR1:` claim, Android shows connection or chat preparation status until the
first host snapshot. Both `museterm_lan` and `museterm_control` must be JSON `true` to
show MuseTerm Control. The host prepares the chat and includes its ID in both
`active_session_id` and `sessions`. On initial QR pairing, Android opens that chat once.
See the [mobile gateway contract](MOBILE_GATEWAY_REQUIREMENTS.md#museterm-control-space).

## Verification

`./gradlew --offline :app:testDebugUnitTest` covers the shared MAC vector (room 16×0x00,
route 32×0x01, claim 32×0x02, SHA-256(0x30), expiry 2030-01-01T00:00:00Z), MTR1
rejection cases, frame sequence/replay/size limits, admission-only loopback forwarding,
encrypted credential round-trip, the exact-DER pin, and forwarding a pinned health
probe's TLS handshake through a fake relay. `LanChatStateTest` covers the
`museterm_control` contract, the one-time first open after pairing, and clearing on host
switch. Not covered: a real WSS relay, an
actual TLS gateway inside the tunnel, an emulator/device run, and the live
`j.niuwoai.com` service. No production deployment or Daemon change is involved.
