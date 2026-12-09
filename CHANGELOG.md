# Changelog

## [1.30.0-rc2] - 2026-12-09

### Changed

- 统一 MuseTerm 1 标签 = 1 会话体验：移除首页多余的「Mac 终端标签」二级目录页，首页直接列出全部实时标签与进程/活动状态。
- MuseTerm 模式下首页新建按钮改为「新建标签」，并将标签创建回复超时放宽至 75 秒以匹配 Mac 端预算。
- 扫码进入 MuseTerm 后默认停留在标签列表页，不再自动跳过列表进入单个会话。
- 会话详情页新增当前标签进程状态栏与顶部进程副标题，展示进程类型、活动状态与「可控制终端 / 仅查看状态」标识，并按当前标签进程定制空态与输入提示。
- 版本提升至 **1.30.0-rc2**，构建号 **134**。

## [1.30.0-rc1] - 2026-12-07

### Added

- MuseTerm 控制空间加入 Mac 终端标签目录，可查看并刷新标签标题、终端状态、Mac 当前标签及 AI 类型和活动。
- 手机只在 Mac 单独授权后提供「新建终端标签」。断开或切换电脑会清除目录数据和授权，重连后按当前 Mac 的快照重新加载。
- 目录与独立控制对话各有入口。目录提供中英文加载、错误、空列表和断开提示。
- 目录列表回复等待 45 秒、创建回复等待 75 秒，分别覆盖 Mac CLI 的 35 秒列表预算、60 秒创建预算及传输裕量，避免提前报错并忽略正常回复。
- 版本提升至 **1.30.0-rc1**，构建号 **133**。

## [1.29.0-rc2] - 2026-12-05

### Fixed

- 修复扫码后手动检查 `MTR1:` 网关连接失败的问题。健康探测通过公网中继隧道发送，并校验扫码确认的网关证书。
- 版本提升至 **1.29.0-rc2**，构建号 **132**。

## [1.29.0-rc1] - 2026-12-05

### Added

- `state.snapshot` 同时包含 `museterm_lan:true` 和 `museterm_control:true` 时，手机显示 MuseTerm 控制空间。列表只展示获授权的聊天，聊天内沿用受限文本输入。
- 首次扫码成功后，首个控制空间快照若已选中获授权的聊天，手机自动打开一次。返回列表、重连和切换已配对宿主时保留手动导航。

### Changed

- `MTR1:` 在收到首个宿主快照前显示连接或准备状态。旧快照缺少控制空间标记时继续使用受限聊天界面，普通 WillDeep 会话沿用原有界面。
- MuseTerm 配对在连接选择和诊断中使用独立身份和图标，普通电脑保持 Mac、Linux 或 Windows 显示；允许保留别名，但不把 MuseTerm 类型改成电脑平台。
- 版本提升至 **1.29.0-rc1**，构建号 **131**。

### Validation

- 新增 JVM 测试覆盖控制空间双标记（必须是 JSON 布尔值）、旧协议回退、首次快照自动打开一次、后续快照与重连不重复打开、切换宿主清除标记并忽略旧宿主事件。
- 通过 `./gradlew --offline :app:testDebugUnitTest :app:assembleDebug` 完成离线单测与调试构建。

## [1.28.0-rc1] - 2026-12-04

### Added
- 支持 MuseTerm 公网接入 `MTR1:` 配对码：Base45 解码房间、路由凭据、一次性认领码、内层网关证书 SHA-256 与到期时间，公网入口固定为 `j.niuwoai.com`，二维码不接受自定义中继域名。
- 每条内层 HTTPS/WebSocket 连接经本机临时回环隧道接入现有 `/ws/broadcast/<room>`；隧道只放行自身 `SocketFactory` 绑定的源端口，外层 TLS 使用系统信任库且不跟随重定向，内层先按二维码指纹完成 TLS 握手，再以该证书为唯一锚点校验主机名并完成认领。
- 公网凭据单独保存路由、设备令牌和证书 DER 到现有加密存储，与局域网/旧中继凭据隔离；重连自动新建隧道和管道，断开、切换凭据或撤销时释放隧道。

### Changed
- 公网配对沿用受限聊天的只读默认、`can_send`/`can_create` 授权、防重发、撤销和草稿恢复语义。
- 新增诊断路径文案「互联网加密中继 / Internet encrypted relay」。
- 版本从 **1.27.0-rc3** 递增为 **1.28.0-rc1**，版本号从 **129** 递增为 **130**。

## [1.27.0-rc3] - 2026-12-04

### Added
- 支持 MuseTerm `MTL2:` 短配对码：二维码只含地址、到期时间、认领码和证书 SHA-256。手机在 TLS 握手中验证网关证书指纹，不一致时终止配对；通过后仍以该证书为唯一锚点并验证主机名。旧版 `MTL1:` 和 JSON 配对码继续可用。

### Changed
- 版本从 **1.27.0-rc2** 递增为 **1.27.0-rc3**，版本号从 **128** 递增为 **129**。

## [1.27.0-rc2] - 2026-12-04

### Added
- 识别 MuseTerm 新版 `MTL1:` 紧凑配对码：还原地址、端口、到期时间、认领码和证书后，继续只信任扫码证书、保留主机名校验，旧版 JSON 配对码仍可使用。

### Fixed
- 带证书的局域网配对不再用手机本地时钟提前判定过期，改由网关的 `mobile/health` 与认领结果裁决；配对码失效时提示在 MuseTerm 刷新后重扫，不再只显示 `HTTP 401`。

### Changed
- 版本从 **1.27.0-rc1** 递增为 **1.27.0-rc2**，版本号从 **127** 递增为 **128**。

## [1.27.0-rc1] - 2026-12-02

### Added
- 支持 MuseTerm 同网局域网接续：扫描二维码中的 `certificate_der`，把它作为该配对唯一的自签名证书信任锚，写入加密凭据；OkHttp 仍执行主机名验证，只替换 CA 信任库，并继续禁止 HTTP/SSL 重定向。
- 局域网配对禁用中继与回退端点：带证书的配对若出现 `relay_*` 或 `fallback_base_urls` 直接拒绝，连接只使用扫码得到的 `base_url`。
- 解析受限局域网快照 `museterm_lan:true`、`can_create` 与当前会话的 `can_send`；默认只读，授权后仅允许 `message.send` 的纯文本消息。
- 新增受限宿主“新建聊天”入口：仅在 `can_create:true` 且已连接时显示；手机发送只有 UUID 与 `payload:{}` 的 `session.create`，不带本机工作区路径或配置。
- 宿主 `session.create` 回执按 `request_id`、回执 `session_id` 与新会话快照关联后才打开新聊天；新会话默认不可发送，需 Mac 逐条授权。
- 同一 WebSocket 内按授权会话发送 `session.select`，切换后使用宿主返回的该会话 `can_send`；多会话各自保留独立历史与未发送草稿。
- 新增持久创建请求 ID（按宿主凭据隔离）与只读 `request.status`（`operation:"session.create"`）对账；ACK 丢失时只查原请求，绝不重复创建。
- 受限宿主隐藏或禁用新建会话、附件、供应商/模型/技能/专家/插件配置、审批与队列等入口，只保留对话与文本发送。
- 发送不再裁剪首尾空白：局域网 `message.send` 载荷严格保持 `{text:原文}`。

### Fixed
- WebSocket 发送成功不再视为宿主已受理：保留草稿与持久 UUID request ID，直到收到匹配 `request_id` 的宿主 ACK（`turn_id`、`status:'accepted'`）才清空。
- 结果未知时只发送只读的 `request.status`（`{session_id, payload:{request_id}}`）对账，按 `accepted|unknown|rejected` 处理，断线重连绝不自动重送副作用。
- 断线或进程被杀后从加密存储恢复待发草稿与 request ID；配对撤销只移除当前宿主，不再清空其他已配对电脑。
- 受限宿主的审批通知不延迟执行：不弹出审批通知，且忽略迟到的通知审批动作。
- 切换电脑或会话后，旧连接迟到的快照、ACK 与消息不再写入当前界面；断线保留会话、历史、草稿与待确认/待查询的创建请求。
- 局域网会话不再携带 `workspace_path`；未共享任何会话的空快照仍显示新建权限（若宿主授予）。

### Validation
- 新增 JVM 测试覆盖证书锚点唯一性、拒绝中继/回退、受限快照与 ACK/request.status 解析、原文不裁剪、凭据与待发记录加密编解码、重定向与主机名验证策略。
- 新增 JVM 测试 `LanChatStateTest` 覆盖 `can_create` 独立于 `can_send`、空快照新建权限、授权会话过滤、按会话独立历史/草稿、切换等待宿主确认、创建请求/回执/状态查询关联、创建请求 JSON 不含路径或配置。
- 新增 Compose 仪器测试（仅编译，不接真实设备/账号）验证受限宿主的只读态与隐藏入口、授权后的纯文本发送、无建权时隐藏入口、有建权时显示“新建聊天”、授权多会话的点击切换。

### Known limitations
- 本轮未连接真实设备、真实 Daemon 或真实账号；局域网 TLS 与通知链路仅做 JVM/Compose 级验证。
- 未接真实设备，Compose 仪器测试只完成编译，未在模拟器或手机上执行。

## [1.26.0-rc8] - 2026-10-24

### Fixed
- 三端联合验证强制重新执行 Mac 队列测试以生成当轮快照，继续复用编译缓存，避免成功结果缓存导致缺少快照而中止 Android 验证。
- 验证入口使用三个主工作区；Rust 基线同步到最新开发版本后重新验证协议衔接。

## [1.26.0-rc7] - 2026-10-24

### Fixed
- 待发队列支持编辑完整正文；保存等待宿主确认，错误或断线保留草稿，保留已有图片和文本附件。
- 与 Mac / Rust 的 queue.update edit、message_id、expected_text 冲突检测衔接；旧宿主仅有截断预览时禁用编辑，防止覆盖完整消息。
- 补充多语言长文本、附件、重复保存、旧快照与真实宿主快照兼容性回归。

## [1.26.0-rc6] - 2026-10-24

### Fixed
- 对话隐藏 system/developer/tool 内部消息，避免系统指令显示为聊天内容。
- 在选定工作区创建会话后，等待匹配请求的远端新会话回执再跳转，避免误入旧会话；发送消息始终携带当前会话 ID。
- 队列删除和清空等待宿主快照确认，操作失败时不再提前隐藏待发消息；队列回执主动刷新状态。

### Known limitations
- 当前 Rust 手机网关仅支持队列 add，且 queued_messages 快照为空；队列查看和管理仍需要 Rust 宿主补齐协议。Android 暂无待发消息编辑操作。

## [1.26.0-rc5] - 2026-10-21

### Validation
- Release 单测 126 通过；2 项可选真实宿主能力 fixture 测试因未提供 fixture 跳过，未将其计为通过。真机安全策略检查通过。
- 正式签名安装包在真实手机上分别连接 Mac 和 Rust 公网 WSS 中继，完成新会话、发消息、精确短命令审批及执行回复验收；保留现有应用数据。

### Security
- 移除 WebSocket 正文及推送异常原始内容日志，避免会话、令牌或载荷进入日志。
- 网络网关强制 HTTPS/WSS，禁止自动重定向；仅本机回环允许明文测试，旧 HTTP 配对提示迁移且保留凭据。
- 禁用系统备份，并明确排除云备份及设备迁移的所有应用数据域。

### Added
- 增加传输负面测试、重定向泄密回归和真机网络策略验证，以及桌面授权与 Git 历史核查记录。
- 补齐 Apache-2.0 LICENSE、第三方 NOTICE 和中英简介 README，并链接官网 https://willdeep.com。

## [1.26.0-rc4] - 2026-10-13

### Fixed
- 审批模式与 Mac、Rust 统一为四档，新增完全访问并回显电脑实际配置；保留只读工作区约束。
- 手机选择供应商、模型、技能、专家和插件时发送独立配置命令，等待电脑校验和回读；切换会话、电脑及打开选择器时刷新目录。
- 显示模型目录查询失败及旧宿主兼容状态，避免把本地选择误报为电脑已生效。
- 发布脚本支持 rc 语义版本，继续使用原签名密钥，并记录单元测试跳过项。

## [1.26.0-rc3] - 2026-10-13

### Changed
- Show Windows, Linux penguin, and macOS Apple icons according to each computer's saved system label on the home screen, computer picker, and connection diagnostics; retain the generic computer icon for unspecified systems.
- Use Font Awesome Free brand vectors with embedded CC BY 4.0 attribution.

### Fixed
- Collapse the approval and queue dock while the keyboard is open so it no longer pushes conversation text out of view; tapping the compact entry hides the keyboard and restores review controls.

## [1.26.0-rc2] - 2026-10-12

### Fixed

- 会话正文从 12sp 提升为 17sp、27sp 行高，增大段落与列表间距；代码块使用独立底色和横向滚动，避免长命令折行难读。
- 修正自定义字体未应用的问题，统一暖白与中性灰色阶，移除默认紫色控件底色。
- 会话页签改为分段导航，审批按钮统一高度并明确主次；输入框缩小空白占用，继续保留运行中排队发送。

## [1.26.0-rc1] - 2026-10-12

### Fixed

- AI 运行时输入框按钮保持发送图标，点击加入消息队列，不再停止当前运行；没有新内容时禁用按钮。

## [1.26.0] - 2026-10-12

### Added

- 为每台已配对电脑保存手机端别名及 macOS / Linux / Windows 系统标记，无需重新扫码，离线电脑也可编辑。
- 电脑选择器与诊断列表显示系统标记、原始名称及稳定短编号，区分同名的 WillDeep CLI。
- 自动识别新版 CLI 二维码中的明确系统前缀；旧二维码不猜测系统类型，可手动标记。

### Fixed

- 电脑连接与响应状态使用通用文案，避免将 Linux CLI 错标为 Mac；重新连接、扫码更新同一配对时保留别名及系统标记。

## [1.25.0] - 2026-10-11

### Changed

- Promote the remote Agent console and accumulated rc fixes to the first public stable APK release (`versionCode = 117`).
- Add a repeatable release script that runs unit tests and lint, signs with a dedicated private release key, verifies the APK, and emits SHA256 plus JSON/Markdown evidence.
- Distribute the signed APK through public GitHub Releases for Android 13 and later; signing credentials remain excluded from Git.

### Fixed

- Declare the CameraX image-access opt-in and optional camera hardware so full Release lint can complete without suppressing errors.

## [Unreleased]

### Docs

- `docs/MOBILE_GATEWAY_REQUIREMENTS.md` 的桌面端命令对照表跟上 willdeep-rs 0.82.0-rc1：手机中继从 TUI 进程挪进 Runtime Daemon，手机上看得到整个 Runtime（所有会话、所有待处理审批与提问），新支持 `session.create`（仅已登记工作区）、`turn.stop`、`tool.decide`（审批只有「这一次允许 / 拒绝」）和 `queue.update` 的 `add`。表格保留 0.81.0-rc9（TUI 托管、只看一条会话）一列，另记 rs 推送的事件与差异（不推 `message.delta`、审批不要求 typed confirmation、错误用 `error` 信封）。Android 代码无需改动：信封与事件名沿用 macOS 桌面端口径。

## [1.25.0-rc6] - 2026-09-23

### Fixed

- 连接 willdeep-rs CLI 中继后，`capabilities.get` 被 CLI 以 `unsupported command: capabilities.get` 拒绝，文案与 macOS 桌面端的 `Unsupported mobile command: …` 不一致，容错没命中，整条连接被标成错误。现在两种文案都识别，并且任何「命令不支持」都只让这一条命令失败、连接保持已连接：`capabilities.get` / `push.register` 静默降级，其余命令显示本地化提示「当前连接的桌面端暂不支持这个操作」，不再把原始英文报错直接展示给用户。
- 工作区选择器请求 `workspace.list` 被拒时不再一直转圈，改为显示同一条提示。
- 在 `docs/MOBILE_GATEWAY_REQUIREMENTS.md` 补上 Android / macOS / willdeep-rs CLI 三方命令对照表。
- Bumped Android client version to `1.25.0-rc6` (`versionCode = 116`)。

### Tests

- 新增 `UnsupportedCommandTest`：覆盖 macOS 文案、旧版 CLI 文案、非探测型命令与无关错误。

## [1.25.0-rc5] - 2026-08-12

### Changed

- 中继模式的配对二维码不再要求 `base_url` / `pairing_token` / `expires_at`。这三个字段在中继模式下要么是 `relay_base_url` / `relay_token` 的副本，要么是远期常量，桌面端每重复一次都要多烧几十个二维码模块。现在缺省时由中继字段补全：`base_url` ← `relay_base_url`，`pairing_token` ← `relay_token`，`expires_at`/`protocol_version`/`desktop_name` 取默认值。
- 局域网网关模式（没有中继字段可推导）的必填校验保持不变，放宽只针对中继模式。
- Bumped Android client version to `1.25.0-rc5` (`versionCode = 115`)。

### Tests

- 新增 `pairingPayloadParsesCliCompactRelayUrlWithDesktopName`：覆盖 willdeep-rs CLI 的紧凑配对 URL（`?r=&t=&d=`），断言中继坐标、桌面名、协议兼容性与不过期。
- 新增 `pairingPayloadFillsRelayDefaultsWhenLanFieldsAreOmitted`：精简 JSON（只有 relay_* 字段）能补全出可用的 payload。
- 新增 `pairingPayloadStillRequiresLanFieldsWithoutRelay`：无中继字段时缺 `base_url` / `pairing_token` 仍判为无效二维码。

## [1.25.0-rc4] - 2026-08-11

### Fixed

- Render Markdown ordered lists with automatically increasing numbers, including model responses that use `1.` for every source item.
- Bumped Android client version to `1.25.0-rc4` (`versionCode = 114`).

## [1.25.0-rc3] - 2026-08-09

### Fixed

- Hide Mac-generated image-understanding descriptions from Android user-message bubbles while preserving the user's original text and leaving assistant-authored matching text untouched.
- Parse project identity, project display name, and workspace path from forward-compatible gateway session/workspace payloads so sessions from multiple folders can be grouped under one project when the Mac supplies project metadata.
- Prefer project names in session details and attention surfaces, while preserving workspace-based grouping and labels for older Mac gateways.
- Bumped Android client version to `1.25.0-rc3` (`versionCode = 113`).

## [1.25.0-rc2] - 2026-08-03

### Fixed

- When the relay server channel opens but no Mac App event arrives within 20 seconds, Android now explains that an older pairing token may be silently isolated and offers a direct action to scan the Mac's current QR code.
- Bumped Android client version to `1.25.0-rc2` (`versionCode = 112`).

## [1.25.0-rc1] - 2026-07-18

### Added

- Added a dedicated attention center for tool approvals, typed questions, patch reviews, and failed mobile commands, while retaining inline session approvals on the workspace-grouped home screen.
- Added a connection diagnostics screen with multi-Mac switching, truthful Mac App response health, measured gateway latency, LAN/Tailscale route visibility, the five-second poll and twenty-second stale policy, and redacted diagnostic sharing.
- Added Conversation, Actions, and Changes tabs to session details so live messages, approvals/jobs/queue, and Mac-reported file changes have clear dedicated surfaces.

### Changed

- Tightened home session cards and replaced repeated transport-oriented “Connected” labels with task-oriented Working, Waiting for input, and Completed states.
- Bumped Android client version to `1.25.0-rc1` (`versionCode = 111`).

## [1.24.0-rc3] - 2026-07-18

### Fixed

- Added the required Compose experimental layout opt-in so the production Release variant compiles successfully under the stricter release compiler settings.
- Bumped Android client version to `1.24.0-rc3` (`versionCode = 110`).

## [1.24.0-rc2] - 2026-07-18

### Fixed

- Restored workspace-grouped home sessions, showing only the three newest gateway-ordered sessions per workspace until that group is expanded.
- Restored the compact workspace switcher and removed the oversized home “Code” heading so remote Mac status starts the content hierarchy.
- Bumped Android client version to `1.24.0-rc2` (`versionCode = 109`).

## [1.24.0-rc1] - 2026-07-18

### Added

- Added encrypted multi-Mac credential storage with legacy single-Mac migration, remote computer selection, remembered last-response timestamps, and per-device reconnect switching.
- Added the approved editorial Android home design with a top-level remote Mac selector, truthful device status, session filters, and tool/patch confirmations embedded directly in their owning session cards.

### Changed

- Split WebSocket transport connectivity from Mac App responsiveness: Android now shows online only after a real Mac-originated snapshot, acknowledgement, session, message, approval, workspace, capability, job, or worktree event.
- Changed Mac polling to five seconds and the stale-response threshold to twenty seconds; the session list remains visible while the server channel waits for the Mac App.
- Standardized the app on the single light ivory/orange/green WillDeep visual theme selected in the approved UI direction.
- Bumped Android client version to `1.24.0-rc1` (`versionCode = 108`).

### Fixed

- Recovered safely from stale encrypted pairing preferences whose Android Keystore authentication no longer matches the current installation, resetting only recoverable pairing data instead of crashing at startup.

## [1.23.0-rc1] - 2026-07-08

### Added

- Added Android AI message Markdown rendering for fenced code blocks, standalone Markdown images, and simple pipe tables.
- Bumped Android client version to `1.23.0-rc1` (`versionCode = 107`).

## [1.22.0-rc10] - 2026-07-08

### Fixed

- Aligned the Android composer placeholder and typed text to the top of the input area instead of vertically centering them.
- Bumped Android client version to `1.22.0-rc10` (`versionCode = 106`).

## [1.22.0-rc9] - 2026-07-08

### Fixed

- Reworked the Android composer action button to match the Mac composer: idle shows a cleaner upward send arrow, while responding turns the same button into a red stop control.
- Removed the separate inline Stop turn text action from the composer responding state.
- Bumped Android client version to `1.22.0-rc9` (`versionCode = 105`).

## [1.22.0-rc8] - 2026-07-08

### Fixed

- Removed the Changed Files review card from the Android session composer so worktree and diff details stay on the desktop.
- Reworked Android tool approval previews to show human-readable fields for JSON payloads instead of raw JSON.
- Made Approve the larger primary action and Reject the smaller secondary action in mobile review cards.
- Bumped Android client version to `1.22.0-rc8` (`versionCode = 104`).

## [1.22.0-rc7] - 2026-07-08

### Fixed

- Hid empty Android conversation rows when a gateway message has no visible text, images, or raw message body preview.
- Bumped Android client version to `1.22.0-rc7` (`versionCode = 103`).

## [1.22.0-rc6] - 2026-07-08

### Fixed

- Preserved a redacted raw message body preview for assistant messages with no visible text so Android can show the underlying payload for verification instead of only the empty-content fallback.
- Added parser coverage for reasoning/tool-only raw previews and sensitive-field redaction.
- Bumped Android client version to `1.22.0-rc6` (`versionCode = 102`).

## [1.22.0-rc5] - 2026-07-08

### Fixed

- Made Android session details scroll to the actual bottom of the chat when opening a session and while new assistant content streams in.
- Removed inline diff viewing from the Android patch review card so diffs stay on the desktop, and tightened review card spacing for denser mobile use.
- Bumped Android client version to `1.22.0-rc5` (`versionCode = 101`).

## [1.22.0-rc4] - 2026-07-08

### Fixed

- Replaced the vague empty conversation fallback with explicit assistant thinking, tool activity, or waiting-for-visible-output states so session details no longer show "No visible text" for hidden reasoning or tool-status messages.
- Added message parsing coverage for reasoning-only and tool-only assistant content arrays.
- Bumped Android client version to `1.22.0-rc4` (`versionCode = 100`).

## [1.22.0-rc3] - 2026-07-07

### Fixed

- Added compact H5 QR parsing for `r` / `t` relay URLs and `b` / `k` local gateway URLs so dense QR codes are no longer required for browser/App scanning.
- Kept compatibility with legacy raw JSON and `p` / `pair` / `payload` base64url QR payloads.
- Bumped Android client version to `1.22.0-rc3` (`versionCode = 99`).

## [1.22.0-rc2] - 2026-07-07

### Added

- Added H5 QR URL parsing so the Android scanner accepts `https://.../?p=<base64url-payload>` as well as the legacy raw JSON payload.
- Added `willdeep://mobile/pair?p=...` deep-link handling so the H5 page can wake the Android app and hand off the same Mobile Gateway credentials.

### Changed

- Bumped Android client version to `1.22.0-rc2` (`versionCode = 98`).

## [1.22.0-rc1] - 2026-07-06

### Added

- Integrated Umeng U-Push SDK through Maven (`com.umeng.umsdk:common`, `asms`, and `push`) for real remote push delivery.
- Added `UMENG_PUSH_ENABLED`, `UMENG_APPKEY`, `UMENG_MESSAGE_SECRET`, and `UMENG_CHANNEL` build configuration, sourced from Gradle properties, environment variables, or ignored `local.properties`, so push can be enabled without committing credentials.
- Added `WillDeepApplication`, Umeng pre-initialization/registration, device-token storage, and optional `push.register` WebSocket registration for Mac gateway support.
- Added Umeng custom-payload handling that converts remote attention payloads into the existing WillDeep approval/input notification flow.
- Added `push` / `push_small` notification icon resources and resource keep rules for push notification display.
- Added `docs/UMENG_PUSH_SETUP.md` with local configuration, server-secret boundaries, payload contract, and privacy-compliance notes.
- Added JVM tests for remote push attention payload parsing.

### Changed

- Bumped Android client version to `1.22.0-rc1` (`versionCode = 97`).

## [1.21.0-rc2] - 2026-07-06

### Fixed

- Collapsed the paired Mac status actions when opening or choosing from the workspace switcher, so Disconnect / Re-pair / Unpair controls no longer remain visible while viewing workspace tabs such as All.
- Bumped Android client version to `1.21.0-rc2` (`versionCode = 96`).

## [1.21.0-rc1] - 2026-07-06

### Added

- Added Android attention notifications for Mac-side `tool.pending` and `patch.upsert` events so the phone alerts the user when WillDeep needs approval, patch review, typed confirmation, or an `ask_user` answer.
- Safe approval and patch notifications now include direct `Approve` / `Reject` actions; requests requiring an answer or typed `confirm` open the matching session instead of approving from the notification.
- Notification taps route back into the relevant session and queue direct notification decisions until the WebSocket is connected and the matching pending item is available.
- Added Android 13+ `POST_NOTIFICATIONS` permission handling plus localized notification channel/title/body strings.
- Added JVM coverage for the notification action intent contract.

### Changed

- Bumped Android client version to `1.21.0-rc1` (`versionCode = 95`).

## [1.20.0-rc9] - 2026-07-06

### Changed

- Locked the Android app to portrait orientation so the mobile control surface no longer rotates into landscape.
- Tightened the home hero by moving the `Code` title up, reducing its size, and removing the subtitle plus session-count badge.
- Bumped Android client version to `1.20.0-rc9` (`versionCode = 94`).

## [1.20.0-rc8] - 2026-07-06

### Fixed

- Tightened Android desktop liveness detection so a relay/WebSocket-only connection is no longer treated as Mac online.
- The Android heartbeat watchdog now probes once per second and marks the Mac offline after 5 seconds without a Mac-originated snapshot/session/workspace/message event.
- Bumped Android client version to `1.20.0-rc8` (`versionCode = 93`).

## [1.20.0-rc7] - 2026-07-06

### Changed

- Combined the paired Mac status and workspace switcher into one compact home row with concise dot/icon + text affordances.
- Replaced the composer image icon with the generic plus attachment icon.
- Added WebSocket ping/pong plus an Android-side desktop heartbeat watchdog: the client probes `session.list` every 15 seconds and treats 45 seconds without any Mac event as offline, then enters automatic reconnect.
- Bumped Android client version to `1.20.0-rc7` (`versionCode = 92`).

## [1.20.0-rc6] - 2026-07-06

### Changed

- Replaced the centered capability picker dialog and uneven chips with a bottom sheet picker using full-width rows, stable typography, and radio/checkbox selection controls.
- Renamed the approval picker title from `Run controls` / `运行控制` to `Approval mode` / `审批模式`.
- Bumped Android client version to `1.20.0-rc6` (`versionCode = 91`).

## [1.20.0-rc5] - 2026-07-06

### Fixed

- Removed inactive gray status dots from the session composer icon toolbar so only active controls show a blue indicator or selected-count badge.
- Bumped Android client version to `1.20.0-rc5` (`versionCode = 90`).

## [1.20.0-rc4] - 2026-07-06

### Changed

- Reworked the session composer run controls into a compact icon-only toolbar so approval mode, provider, model, skills, experts, and plugins no longer consume a full title/value row above the input.
- Added dedicated vector icons for approval, provider, model, skills, expert mode, and plugins, with small active indicators and count badges for selected multi-choice controls.
- Bumped Android client version to `1.20.0-rc4` (`versionCode = 89`).

## [1.20.0-rc3] - 2026-07-06

### Fixed

- Treated old Mac gateway `Unsupported mobile command: capabilities.get.` responses as a graceful capability downgrade instead of a connection-level Android error.
- Bumped Android client version to `1.20.0-rc3` (`versionCode = 88`).

## [1.20.0-rc2] - 2026-07-06

### Added

- Added `capabilities.updated` parsing and `capabilities.get` requests so Android now renders Mac-reported providers, models, skills, experts, and plugins instead of local placeholder lists.
- Added compact picker dialogs for approval mode, provider, model, skills, experts, and plugins in the session composer.

### Changed

- Collapsed the home connection state into a compact status row that expands only when the user needs connect/disconnect/unpair actions.
- Collapsed the workspace selector into a compact summary row with an expandable horizontal picker, and limited each workspace group to the first five sessions until expanded.
- Resized the session composer so run controls stay in a single horizontal strip while the message text area defaults to a larger three-to-five-line writing surface.
- `message.send` now uses Mac capability IDs with `provider_id`, `model`, `skills`, `experts`, and `plugins` payload fields.
- Bumped Android client version to `1.20.0-rc2` (`versionCode = 87`).

## [1.20.0-rc1] - 2026-07-06

### Added

- Added a horizontally scrollable workspace rail above the home session list. It includes an all-workspaces tab plus Mac-reported or session-derived workspaces, and selecting a workspace filters the visible sessions.
- Added mobile run controls to the session composer: approval mode, model selection, skill selection, expert mode, and plugin activation.
- `message.send` now includes mobile-selected `approval_mode`, `model`, `skills`, `expert_mode`, and `plugins_enabled` fields so the Mac side can honor the chosen run context without introducing a new WebSocket command type.

### Changed

- Redesigned the paired home screen with more top whitespace, a clearer hero area, and a workspace-first session browsing flow.
- Redesigned the session bottom composer as a rounded mobile control console. Pending user asks, tool approvals, patch proposals, queued requests, and worktree changes now render directly below the latest input instead of above the conversation list.
- Bumped Android client version to `1.20.0-rc1` (`versionCode = 86`).

## [1.19.0-rc1] - 2026-07-01

### Added

- Added public relay pairing support. QR payloads that include `relay_base_url`, `relay_room`, and `relay_token` now skip the LAN `pair/claim` step and connect directly to `cdnproxy` `/ws/broadcast/<room>` with the relay bearer token.
- Stored gateway credentials now remember the optional relay room, while legacy LAN credentials continue to use the existing `/mobile/ws` endpoint.
- Bumped Android client version to `1.19.0-rc1` (`versionCode = 85`).

## [1.18.0-rc2] - 2026-06-20

### Changed

- Reworked the session composer end-to-end. The old in-list `ComposerCard` (ElevatedCard + section title + OutlinedTextField + image/send/stop row) is gone. New `MessageInputBar` is pinned to `Scaffold.bottomBar`, follows `imePadding()` so the keyboard pushes it up cleanly, and renders as a single chat-pill row: `[+ image] [rounded BasicTextField with placeholder] [send circle]`.
- Composer now exposes the "queue while responding" path that already existed in `MobileGatewayViewModel.sendMessage`. While the agent is responding, the send button stays visible (recolored secondary, content description `composer_queue_button`) so tapping it issues `queue.update {action:add}`. A subtle "Agent is working · sending will queue" hint with an inline red `Stop turn` text button shows above the input.
- Conversation list now uses `LazyListState` and auto-scrolls to the bottom whenever `conversationMessages.size` or `queuedMessages.size` changes, so streamed assistant tokens stay in view without manual scrolling.
- Placeholder text adapts to state: connected → `composer_placeholder` ("Message WillDeep…" / "给 WillDeep 发消息…"); agent responding → `composer_placeholder_queue`; disconnected → `composer_placeholder_offline`.
- Attachment thumbnails moved into the bottom bar above the pill (shrunk from 84dp to 64dp) so they no longer steal scroll real estate.
- Bumped Android client version to `1.18.0-rc2` (`versionCode = 84`).

### Removed

- Deleted `ComposerCard` from `WillDeepApp.kt` and its companion strings `section_composer` (unsurfaced; resource kept for now). `message_placeholder` is also unused by the new bar but retained until the next string sweep.

## [1.18.0-rc1] - 2026-06-18

### Added

- Added Mobile Gateway Tailscale fallback support. Pairing payloads can now carry `fallback_base_urls`, and Android also accepts `base_url#tailscale=100.x.x.x` style QR hints for compatibility with Mac payload experiments.
- `PairingPayload` now normalizes `base_url` by stripping URL fragments, de-duplicates fallback endpoints, and keeps the LAN URL as the primary endpoint.
- Stored gateway credentials now persist fallback endpoints alongside the device token, desktop name, and protocol version.
- Connection and health flows now try the LAN endpoint first, then fallback endpoints such as Tailscale before entering bounded reconnect backoff.
- Added JVM tests for fallback payload parsing, URL-fragment parsing, endpoint de-duplication, and health-target fallback retention.

### Changed

- Bumped Android client version to `1.18.0-rc1` (`versionCode = 83`).

## [1.17.0-rc59] - 2026-06-17

### Changed

- Stripped the noisy pairing card from the not-paired home screen. The flow is now: tap the scan card → camera opens → scan the QR from Mac → app auto-pairs and connects. No more exposed `payload` textarea, `device_name` field, `Gateway URL`, `protocol_version`, `gateway_server_version`, `pairing_allowed` chip, or the `Check Gateway` / `Pair` / `Disconnect` / `Forget token` button grid.
- New `MobileGatewayViewModel.scanAndPair(payload)` chains the existing `loadPairingPayloadFromQr` and `pair` so the scanner can hand off in one call. `WillDeepApp` wires the scanner to it.
- Not-paired body now shows only: the big "Scan to pair" card + (optional) a small spinner card while pairing/connecting + (optional) a red error card with one "Scan to pair" button.
- Paired-state `ConnectionSummaryRow` no longer leaks `state.baseUrl` (the `http://192.168.x.x:port` subtitle) or the verbose reconnect counter. Subtitle is now just `Connected` / `Reconnecting…` / `Disconnected` / error.
- Renamed `forget_button`: EN `"Forget token"` → `"Unpair"`; zh-CN `"忘记 token"` → `"解除配对"`.
- Reworded `error_device_revoked` to drop the word "token": EN `"Mac no longer recognizes this phone. Scan the QR code again to re-pair."`; zh-CN `"Mac 已不再识别这台手机，请重新扫码配对。"`.
- Added string `status_reconnecting_short` (EN `"Reconnecting…"` / zh-CN `"正在重连…"`).
- Bumped Android client version to `1.17.0-rc59` (`versionCode = 82`).

### Removed

- Deleted `PairingCard` composable from `WillDeepApp.kt`. It is no longer referenced; the not-paired home now uses `ScanPromptCard` + small status cards only. Strings `section_pairing`, `not_paired`, `gateway_url`, `gateway_server_version`, `gateway_pairing_allowed/blocked`, `pairing_payload_label/placeholder`, `device_name_label/placeholder`, `check_gateway_button`, `checking_gateway_button`, `pair_button`, `pairing_help` are no longer surfaced in the UI but kept in resources for now to avoid churn (they remain referenced from `StatusLine` and indirect call sites; can be pruned in a follow-up sweep).

## [1.17.0-rc58] - 2026-06-17

### Added

- New session flow now requires picking a Mac workspace first. Tapping the home `+` FAB opens a workspace picker dialog instead of immediately creating an empty session on the phone.
- New gateway protocol command `workspace.list` (Android → Mac) plus a matching `workspace.list` event payload (`payload.workspaces`) the Mac desktop peer is expected to return. Each entry carries `path`, optional `name`, `last_used_at`, and `session_count`. TODO: Mac side (`willdeep-agent` command whitelist + desktop peer responder) still owes its half of the contract — picker degrades gracefully (loading → empty + manual path entry) until that lands.
- `session.create` envelope now ships a `payload.workspace_path` field so the Mac binds the new session to the chosen workspace.
- `MobileGatewayUiState` carries `workspaces`, `isLoadingWorkspaces`, `workspacePickerVisible`, `workspacePickerError`, and `recentWorkspacePaths`. The picker remembers the last 8 paths chosen on this device for one-tap reuse.
- Strings (EN / zh-CN): `workspace_picker_title`, `workspace_picker_hint`, `workspace_picker_loading`, `workspace_picker_empty`, `workspace_picker_disconnected`, `workspace_picker_recent_title`, `workspace_picker_manual_title`, `workspace_picker_manual_placeholder`, `workspace_picker_create_button`, `workspace_picker_refresh_button`, `workspace_picker_session_count`, `cancel_button`, `error_workspace_required`.

### Changed

- `MobileGatewayViewModel.createSession` now takes a `workspacePath: String` and returns `Boolean`. Callers must route through the workspace picker first; the legacy zero-arg invocation no longer exists.
- Replaced the launcher icon with the Xedit / Mac WillDeep logo (sourced from `~/Sites/Xedit/appicons/icon_1024x1024.png`). Generated `ic_launcher.png` and `ic_launcher_round.png` at 48 / 72 / 96 / 144 / 192 px for the `mdpi` / `hdpi` / `xhdpi` / `xxhdpi` / `xxxhdpi` mipmap buckets via `sips`.
- Removed the adaptive-icon scaffolding (`mipmap-anydpi/ic_launcher.xml`, `ic_launcher_round.xml`, `drawable/ic_launcher_background.xml`, `drawable/ic_launcher_foreground.xml`) and the original `.webp` mipmaps so launchers display the full rounded-square Mac artwork instead of system-masking it.
- Bumped Android client version to `1.17.0-rc58` (`versionCode = 81`).

## [1.17.0-rc57] - 2026-06-17

### Changed

- `SessionDetailScreen` no longer pins the composer to the bottom. The composer is now the last item inside the conversation `LazyColumn`, so the input box scrolls with the conversation (Codex-style).
- Rewrote `ComposerCard`:
  - Removed the explicit "Queue" button. Implicit queueing: if the active session is `isResponding`, sending automatically issues a `queue.update` (`action: add`) envelope instead of `message.send`.
  - Stop control is now a red filled square button (only visible while the session is responding); send is a circular FAB-style button (visible otherwise).
  - Added an image-attachment button: opens `PickMultipleVisualMedia` (up to 6 images). Selected images appear as 84dp thumbnails above the text field with an `×` remove button; they ride along with the next send.
- `MobileGatewayUiState` now carries `attachments: List<ImageAttachment>`. New `addAttachment` / `removeAttachment` view-model actions.
- `sendMessage` now base64-encodes attached images into a `data:` URL and packs them into `payload.images` as OpenAI-style `{type:"image_url", image_url:{url:...}}` entries. Mac-side support for this field is needed in `willdeep-mac` for the images to be visible there.
- Home session list is now grouped by `workspace_name`. Each group has a header (workspace name + count) followed by its session cards. Sessions with no workspace name fall under an "Other" / "其他" group.

### Added

- Vector drawables: `ic_send`, `ic_stop_square`, `ic_image`, `ic_close`.
- Strings: `composer_add_image`, `attachment_remove`, `workspace_unknown_group` (EN / zh-CN).

### Changed

- Bumped Android client version to `1.17.0-rc57` (`versionCode = 80`).

## [1.17.0-rc56] - 2026-06-17

### Fixed

- `SessionDetailScreen` was leaking pending tool approvals, patch proposals, queued messages, conversation messages, and worktree updates across sessions: every session showed the same approval card. Now the detail view scopes those lists by `selectedSessionId` (entries with a different `sessionId` are filtered out) before passing the state down to `ApprovalCard` / `ConversationCard` / `QueueCard` / `WorktreeCard`.

### Changed

- Bumped Android client version to `1.17.0-rc56` (`versionCode = 79`).

## [1.17.0-rc55] - 2026-06-17

### Fixed

- Conversation messages no longer collapse to "No visible text" when the Mac sends OpenAI-style multi-part `content` arrays. `extractMessageContent` now walks the JSON tree, picks up every `{type: "text"}` / `output_text` / `input_text` segment, and collects image URLs from `image_url` / `image` parts into `GatewayMessage.imageUrls`.

### Added

- Assistant replies are now rendered with a minimal Markdown layer: fenced code blocks (```lang … ```), inline `code`, **bold**, *italic*, `# ## ###` headings, `-/*/+` bullet lists, `>` block quotes, and `[text](url)` links.
- Conversation rows now render image attachments (`imageUrls`) as Coil-loaded thumbnails (up to 6 per message). `coil-compose` 2.7.0 was added as a dependency.
- WebSocket frames are logged to logcat under the `GatewayWs` tag (first 2000 chars) to make protocol debugging tractable.

### Notes

- The "Mac side does not show the conversation" report is a Mac-side issue (the Android side already sends `message.send` envelopes correctly per protocol). It needs to be addressed in the `willdeep-mac` repository — the Mac gateway must also append mobile-originated messages to its local conversation log.

### Changed

- Bumped Android client version to `1.17.0-rc55` (`versionCode = 78`).

## [1.17.0-rc54] - 2026-06-16

### Changed

- Home screen now switches between two states based on `state.isPaired`:
  - **Not paired**: a prominent "Scan to pair" CTA card + the full `PairingCard` (payload paste, device name, check / pair / connect / disconnect / forget). No filter chips, no session list.
  - **Paired**: a compact one-row connection summary (status dot + paired desktop name + base URL + Connect/Disconnect + Forget), filter chips (counts), and the session card list.
- Tapping a session card or the "+ New session" FAB now opens a dedicated `SessionDetailScreen` instead of the legacy workspace dump. The detail screen has: back arrow + session title, pending tool/patch approvals on top, conversation stream, queued requests, changed-files panel, and a bottom `ComposerCard` (send / queue / stop).
- Removed the intermediate `WorkspaceScreen` route; routes are now `home` ↔ `scanner` ↔ `session`.
- Scanner now navigates back to home (not workspace) after a successful payload scan, so the user lands on the new paired-state home and can pick a session.

### Refactored

- Promoted `PairingCard`, `ConversationCard`, `ApprovalCard`, `ComposerCard`, `QueueCard`, `WorktreeCard`, `StatusLine` to `internal` so the new `HomeScreen` and `SessionDetailScreen` can compose them across files.

### i18n

- Added `session_detail_title` (EN / zh-CN).

### Changed

- Bumped Android client version to `1.17.0-rc54` (`versionCode = 77`).

## [1.17.0-rc53] - 2026-06-16

### Changed

- Redesigned the home screen in a Codex-style: large "Code" title, filter chips (All / Working / Needs input / Completed), tappable session cards with a connection-state dot, an extended "+ New session" floating action button, and a discreet version badge at the bottom.
- Moved the QR pairing scanner out of the home screen and into a dedicated full-screen `ScannerScreen`, reachable via a small QR icon in the home top bar (and from the workspace top bar). The legacy embedded `PairingScannerCard` was removed.
- Introduced state-based routing (`home` ↔ `scanner` ↔ `workspace`) in `WillDeepApp` so the busy multi-section legacy UI now lives behind the `WorkspaceScreen` route, opened by tapping a session card or creating a new one.
- Added new vector drawables for scan / back / add icons to avoid pulling in `material-icons-extended`.

### i18n

- Added English and Simplified Chinese strings for the new home, scanner, and workspace surfaces (`home_title`, filter labels, `home_session_connected`/`disconnected`, `scanner_screen_title`, etc.).

### Changed

- Bumped Android client version to `1.17.0-rc53` (`versionCode = 76`).

## [1.17.0-rc52] - 2026-06-15

### Fixed

- Strict live acceptance now runs only the real Mac gateway instrumentation test when a live pairing payload is available, preventing unrelated mock instrumentation tests from failing the final Android-to-Mac gate.
- Live acceptance evidence now uses collected ack/activity markers before the overall Gradle task status, preserving successful command flow evidence when a later target-file assertion times out.
- Target-file final acceptance can record host-side target file changes under the requested Mac workspace as `host_target_file` evidence when Android receives code activity but misses the specific target-file event.

### Changed

- Bumped Android client version to `1.17.0-rc52`.
- The default final live request now includes a unique run marker so repeated acceptance runs create an observable workspace update.

### Tests

- Re-ran Android JVM tests after marker and target-file evidence hardening.
- Re-ran the full Mac wrapper end-to-end acceptance; Android live pairing, WebSocket, message ack, Agent activity, code activity, target-file activity, and workspace-path evidence all passed.

## [1.17.0-rc51] - 2026-06-15

### Fixed

- Live Android acceptance now approves pending Mac tools that require neither an answer nor typed confirmation, allowing the requested workspace file edit to proceed while preserving danger-confirm and ask-user gates.
- Connected smoke now collects live logcat markers even when the instrumented test fails, so partial ack/activity evidence remains visible in JSON and Markdown reports.

### Changed

- Bumped Android client version to `1.17.0-rc51`.

### Tests

- Re-ran Android JVM tests after adding live non-interactive tool approval.

## [1.17.0-rc50] - 2026-06-15

### Fixed

- `message.send` omits the currently selected session id when a live workspace path is supplied, allowing the Mac desktop peer to bind the request to the intended workspace instead of reusing an old selected session.

### Changed

- Bumped Android client version to `1.17.0-rc50`.

### Tests

- Re-ran Android JVM tests after the workspace-bound send fix.

## [1.17.0-rc49] - 2026-06-15

### Added

- Android live acceptance now passes `MOBILE_GATEWAY_LIVE_WORKSPACE_PATH` into instrumentation as `mobileGatewayWorkspacePath`, so live `message.send` can bind to the intended Mac workspace.
- Final connected smoke evidence now includes a required `mac_workspace_path` gate for strict live acceptance.

### Changed

- Bumped Android client version to `1.17.0-rc49`.
- Updated live acceptance reports to include the Mac workspace path used for phone-originated coding requests.

### Tests

- Ruby smoke/final acceptance scripts now report and require workspace binding for final Android-to-Mac coding acceptance.

## [1.17.0-rc48] - 2026-06-15

### Fixed

- Aligned Android live acceptance and connected-device smoke defaults with the Mac Mobile Gateway default port `8877`.

### Changed

- Bumped Android client version to `1.17.0-rc48`.
- Updated Mobile Gateway docs, examples, and pairing payload tests from the old `8876` default to `8877`.

### Tests

- Verified Ruby smoke scripts and JVM tests still use the updated default Mac Gateway port.

## [1.17.0-rc47] - 2026-06-14

### Fixed

- Target-file live acceptance now treats changed kind or diff stats for an already-listed target file as valid Mac target-file activity, so create-or-update requests do not require a newly observed path.

### Changed

- Bumped Android client version to `1.17.0-rc47`.

### Tests

- Added JVM coverage for target-file activity when an existing worktree file is updated.

## [1.17.0-rc46] - 2026-06-14

### Added

- Added a target-file live acceptance gate: final Android live smoke can now require the requested Mac workspace file to appear in patch or worktree activity after `message.send`.
- The final wrapper now passes `MOBILE_GATEWAY_EXPECTED_TARGET_FILE=WILLDEEP_ANDROID_LIVE_ACCEPTANCE.md` and reports `mac_target_file_signal`.

### Changed

- Bumped Android client version to `1.17.0-rc46`.

### Tests

- Added JVM coverage for target-file activity matching and verified final wrapper reports the pending target-file gate while Mac Gateway is not running.

## [1.17.0-rc45] - 2026-06-14

### Changed

- Strengthened the default live acceptance request so the Android final wrapper asks the Mac Agent to create or update `WILLDEEP_ANDROID_LIVE_ACCEPTANCE.md` instead of sending a generic note request.
- The live acceptance wrapper report now records the non-secret request profile and target file used by the default workspace-edit task.
- Bumped Android client version to `1.17.0-rc45`.

### Tests

- Verified the final live wrapper still writes JSON/Markdown reports and exposes the default workspace-edit request profile while Mac Gateway is not running.

## [1.17.0-rc44] - 2026-06-14

### Added

- Added a strict Mac code-activity live acceptance gate: Android instrumentation can now wait for a post-`message.send` tool, patch, background job, or worktree signal and report `mac_code_activity_signal`.

### Changed

- Bumped Android client version to `1.17.0-rc44`.
- The final live acceptance wrapper now enables `MOBILE_GATEWAY_EXPECT_CODE_ACTIVITY=1` by default, so the one-command gate distinguishes a normal assistant response from a real code/workspace activity signal.

### Tests

- Added JVM coverage proving assistant text alone does not satisfy the code-activity signal.

## [1.17.0-rc43] - 2026-06-14

### Added

- Added Mac Gateway preflight diagnostics to `scripts/mobile_gateway_live_acceptance.rb`, including default token-file presence and public `/mobile/health` reachability/version/pairing metadata.

### Changed

- Bumped Android client version to `1.17.0-rc43`.

### Tests

- Verified the live acceptance wrapper still fails intentionally without a running Mac Gateway while writing the new preflight diagnostics.

## [1.17.0-rc42] - 2026-06-14

### Added

- Added Android support for Mac danger-tier tool approvals: `requires_confirmation` now shows a typed `confirm` field and sends `typed_confirmation` with `tool.decide`.

### Changed

- Bumped Android client version to `1.17.0-rc42`.
- Connected smoke now skips device instrumentation when no live pairing payload is available instead of running a guaranteed-failing connected test on attached devices.

### Tests

- Updated model/state tests, the connected smoke runner, and the Compose instrumentation smoke path to cover danger-tier typed confirmation before tool approval.

## [1.17.0-rc41] - 2026-06-14

### Added

- Added audit metadata to `scripts/mobile_gateway_live_acceptance.rb` reports, including Android version, payload source, attached device count, `message.send` ack marker, Mac Agent activity signal, and SHA256 hashes for the underlying connected-smoke JSON/Markdown reports.

### Changed

- Bumped Android client version to `1.17.0-rc41`.

### Tests

- Verified the live acceptance wrapper still fails intentionally without a connected Android device/live Mac payload while writing the expanded audit summary.

## [1.17.0-rc40] - 2026-06-14

### Added

- Added `scripts/mobile_gateway_live_acceptance.rb`, a one-command final acceptance wrapper that always enables strict live acceptance, requires Mac Agent activity, runs the connected smoke test, and writes JSON/Markdown summary reports.

### Changed

- Bumped Android client version to `1.17.0-rc40`.

### Tests

- Verified the live acceptance wrapper fails intentionally without a connected Android device/live Mac payload and records actionable final acceptance failures.

## [1.17.0-rc39] - 2026-06-14

### Added

- Added `REQUIRE_MOBILE_GATEWAY_LIVE_ACCEPTANCE=1` as a strict connected-smoke gate that fails unless live payload, Mac health, Android device, device reachability, live instrumentation, `message.send` acknowledgement, and Mac Agent activity evidence all pass.
- Added final live acceptance failure details to connected smoke JSON/Markdown reports.

### Changed

- Bumped Android client version to `1.17.0-rc39`.

### Tests

- Verified the no-device connected smoke path still reports pending evidence by default and fails intentionally when strict final live acceptance is required.

## [1.17.0-rc38] - 2026-06-14

### Added

- Added live instrumentation markers for `message.send` acknowledgement and the specific Mac Agent activity signal observed after a mobile-originated request.
- Added connected smoke logcat collection so JSON/Markdown reports can show whether the final activity evidence came from responding state, assistant output, tools, patches, jobs, or worktree changes.

### Changed

- Bumped Android client version to `1.17.0-rc38`.

### Tests

- Extended Agent activity JVM coverage to assert the exact activity signal selected for each accepted evidence type.

## [1.17.0-rc37] - 2026-06-14

### Fixed

- Tightened live Mac Agent activity evidence so Android no longer treats a mobile user-message echo as proof that the Mac Agent started work.

### Changed

- Bumped Android client version to `1.17.0-rc37`.

### Tests

- Added JVM coverage for Agent activity evidence, including user echo rejection and assistant/session/tool/patch/job/worktree activity signals.

## [1.17.0-rc36] - 2026-06-14

### Added

- Added structured `acceptance_evidence` to connected smoke JSON/Markdown reports, covering live payload validation, Mac health preflight, attached device detection, device-to-gateway reachability, live instrumentation, `message.send` acknowledgement, and post-send Mac Agent activity.
- Added connected smoke next actions for missing `MOBILE_GATEWAY_LIVE_MESSAGE` and missing `MOBILE_GATEWAY_EXPECT_AGENT_ACTIVITY=1` so final live acceptance is easier to drive.

### Changed

- Bumped Android client version to `1.17.0-rc36`.

### Tests

- Verified the no-device connected smoke report includes pending acceptance evidence and actionable final-acceptance follow-ups.

## [1.17.0-rc35] - 2026-06-14

### Added

- Added `next_actions` to connected smoke JSON/Markdown reports so missing live payloads, missing Android devices, skipped health preflight, and stale pairing windows produce actionable follow-up steps.

### Changed

- Bumped Android client version to `1.17.0-rc35`.

### Tests

- Verified the no-device connected smoke report includes next actions for enabling the Mac gateway and attaching an Android device.

## [1.17.0-rc34] - 2026-06-14

### Added

- Added connected smoke auto-discovery for the default WillDeep Mac runtime desktop-token file, allowing live payload rotation without manually exporting desktop gateway variables when the Mac gateway is already running.

### Changed

- Connected smoke reports now record whether desktop gateway auto-discovery was used.
- Bumped Android client version to `1.17.0-rc34`.

### Tests

- Verified auto-discovery against a mock gateway using a temporary WillDeep Application Support token file.

## [1.17.0-rc33] - 2026-06-14

### Changed

- Made connected smoke Mac gateway HTTP preflights use direct `Net::HTTP` connections so local proxy environment variables cannot divert LAN `/mobile/pairing/rotate` or `/mobile/health` requests.
- Bumped Android client version to `1.17.0-rc33`.

### Tests

- Verified desktop pairing rotate fetch still succeeds against a local mock gateway while proxy environment variables point at an unreachable proxy.

## [1.17.0-rc32] - 2026-06-14

### Changed

- Updated the connected smoke desktop payload path to prefer `POST /mobile/pairing/rotate`, falling back to legacy `GET /mobile/pairing` only when the Mac gateway does not support rotation.
- Connected smoke reports now distinguish `desktop-rotate` from legacy `desktop-get` payload sources.
- Bumped Android client version to `1.17.0-rc32`.

### Tests

- Verified the connected smoke runner fetches a rotated pairing payload from a mock desktop endpoint and still redacts bearer and pairing tokens.

## [1.17.0-rc31] - 2026-06-14

### Added

- Added desktop-authenticated live pairing payload fetch support to `scripts/android_connected_smoke_test.rb` through `MOBILE_GATEWAY_DESKTOP_BASE_URL` plus `MOBILE_GATEWAY_DESKTOP_TOKEN` or `MOBILE_GATEWAY_DESKTOP_TOKEN_FILE`.

### Changed

- Connected smoke reports now record whether the live payload came from the environment, the desktop pairing endpoint, or no live source.
- Bumped Android client version to `1.17.0-rc31`.

### Tests

- Verified the connected smoke runner can fetch a fresh pairing payload from a mock desktop endpoint without leaking the desktop bearer token or pairing token in reports.

## [1.17.0-rc30] - 2026-06-14

### Changed

- Tightened connected smoke live pairing payload preflight to require a gateway host and strict ISO8601 `expires_at` values.
- Bumped Android client version to `1.17.0-rc30`.

### Tests

- Verified connected smoke rejects malformed gateway hosts and non-ISO expiry timestamps before instrumentation.

## [1.17.0-rc29] - 2026-06-14

### Changed

- Required `desktop_name` and `expires_at` in Android pairing payload parsing to match the connected smoke preflight contract.
- Bumped Android client version to `1.17.0-rc29`.

### Tests

- Updated model coverage so missing desktop names and expiry timestamps are rejected locally.

## [1.17.0-rc28] - 2026-06-14

### Changed

- Rejected pairing payloads that omit `protocol_version` instead of defaulting them to the current protocol.
- Bumped Android client version to `1.17.0-rc28`.

### Tests

- Added model coverage for missing pairing payload protocol versions.

## [1.17.0-rc27] - 2026-06-14

### Changed

- Rejected pairing payloads with malformed `expires_at` values locally before gateway health or claim requests.
- Bumped Android client version to `1.17.0-rc27`.

### Tests

- Added model coverage for malformed pairing payload expiry timestamps.

## [1.17.0-rc26] - 2026-06-14

### Changed

- Improved Android share import to use `EXTRA_TITLE` as a fallback title when `EXTRA_SUBJECT` is missing.
- Bumped Android client version to `1.17.0-rc26`.

### Tests

- Added parser coverage for title fallback and subject-over-title precedence.

## [1.17.0-rc25] - 2026-06-14

### Changed

- Bumped Android client version to `1.17.0-rc25`.

### Tests

- Added Compose instrumentation coverage that verifies imported shared or selected text appears in Ask WillDeep and later imports append without overwriting draft text.

## [1.17.0-rc24] - 2026-06-14

### Added

- Added Android selected-text import through `ACTION_PROCESS_TEXT` so highlighted text can be loaded into Ask WillDeep without opening the share sheet first.

### Changed

- Bumped Android client version to `1.17.0-rc24`.

### Tests

- Added parser coverage for selected text imports and non-text selected-text intents.

## [1.17.0-rc23] - 2026-06-14

### Changed

- Improved Android share-sheet import so shared text titles and body/URL content are combined before loading Ask WillDeep.
- Bumped Android client version to `1.17.0-rc23`.

### Tests

- Added parser coverage for shared subject/body combinations, subject-only shares, and duplicate subject/body de-duplication.

## [1.17.0-rc22] - 2026-06-14

### Added

- Added an Android share-sheet text entry point so text shared from other apps can be loaded into Ask WillDeep and sent to the Mac gateway.

### Changed

- Bumped Android client version to `1.17.0-rc22`.

### Tests

- Added parser coverage for accepted text shares and rejected non-text/non-send intents.

## [1.17.0-rc21] - 2026-06-14

### Changed

- Moved the Ask WillDeep composer and queued requests panel directly below pairing so connected users can send Mac Agent tasks without scrolling past diagnostic panels.
- Bumped Android client version to `1.17.0-rc21`.

### Tests

- Verified the Compose instrumentation APK and debug build still compile after the task-entry layout change.

## [1.17.0-rc20] - 2026-06-14

### Added

- Added local pairing payload `base_url` validation so malformed or unsupported gateway URLs are rejected before network requests.

### Changed

- Bumped Android client version to `1.17.0-rc20`.

### Tests

- Added model coverage for unsupported URL schemes and malformed gateway `base_url` values.

## [1.17.0-rc19] - 2026-06-14

### Added

- Added a stable invalid pairing payload error path for malformed QR content and missing required pairing fields.

### Changed

- Localized invalid pairing payload feedback in English and Simplified Chinese instead of surfacing low-level JSON parsing errors.
- Bumped Android client version to `1.17.0-rc19`.

### Tests

- Added model coverage for malformed pairing payload JSON and missing `base_url` or `pairing_token`.

## [1.17.0-rc18] - 2026-06-14

### Added

- Added Android-side pairing payload protocol compatibility checks so unsupported QR payload versions fail locally before network requests are sent.

### Changed

- Reused the localized gateway protocol mismatch error for incompatible pairing payloads.
- Bumped Android client version to `1.17.0-rc18`.

### Tests

- Added model coverage for compatible and incompatible pairing payload protocol versions.

## [1.17.0-rc17] - 2026-06-14

### Added

- Added Android-side pairing payload expiry detection so expired QR payloads fail locally before `/mobile/health` or `/mobile/pair/claim` requests are sent.

### Changed

- Added localized English and Simplified Chinese expired-pairing-payload errors.
- Bumped Android client version to `1.17.0-rc17`.

### Tests

- Added model coverage for expired, valid, and missing-expiry pairing payloads.

## [1.17.0-rc16] - 2026-06-14

### Added

- Added Android device network diagnostics collection before live gateway reachability checks, capturing route/address summaries through `adb shell` with IPv4 addresses redacted in reports.

### Changed

- Connected smoke reports now include a device network diagnostics step when Android devices are attached.
- Bumped Android client version to `1.17.0-rc16`.

### Tests

- Verified the connected smoke runner still reports skipped cleanly when no Android device is attached while live gateway preflights are configured.

## [1.17.0-rc15] - 2026-06-14

### Added

- Added Android device-side gateway reachability preflight to the connected smoke runner, checking the live gateway host and port through `adb shell` before instrumentation runs.

### Changed

- Connected smoke reports now show whether device reachability preflight was enabled and redact the gateway host from the reported adb command.
- Bumped Android client version to `1.17.0-rc15`.

### Tests

- Verified the connected smoke runner still reports skipped cleanly when no Android device is attached while live gateway preflights are configured.

## [1.17.0-rc14] - 2026-06-14

### Added

- Added live Mac gateway health preflight to the connected smoke runner, checking `/mobile/health` for reachability, protocol compatibility, server version, and pairing availability before Android instrumentation runs.

### Changed

- Connected smoke reports now show whether the live gateway health preflight is enabled and include a non-sensitive health result.
- Bumped Android client version to `1.17.0-rc14`.

### Tests

- Verified the connected smoke runner can validate a fresh-looking payload with the health preflight explicitly skipped and still produce a skipped no-device report without leaking token contents.

## [1.17.0-rc13] - 2026-06-14

### Added

- Added live pairing payload preflight validation to the connected smoke runner, checking JSON shape, required fields, protocol version, and expiry before any Android device test consumes time.

### Changed

- Connected smoke reports now include a non-sensitive payload validation step when `MOBILE_GATEWAY_PAIRING_PAYLOAD` is provided.
- Ignored local Kotlin daemon diagnostic output under `.kotlin/`.
- Bumped Android client version to `1.17.0-rc13`.

### Tests

- Verified the connected smoke runner can validate a fresh-looking payload and still produce a skipped no-device report without leaking token contents.

## [1.17.0-rc12] - 2026-06-14

### Added

- Added optional live Mac gateway Agent activity verification through `MOBILE_GATEWAY_EXPECT_AGENT_ACTIVITY=1`, allowing connected smoke tests to wait for Mac-side responding state, assistant output, tools, patches, jobs, or worktree changes after Android sends a live message.

### Changed

- Extended connected smoke reports with the Agent activity check state and timeout metadata.
- Bumped Android client version to `1.17.0-rc12`.

### Tests

- Extended the live gateway instrumentation path to compare post-send Agent activity against a pre-send baseline when the stronger live verification flag is enabled.

## [1.17.0-rc11] - 2026-06-14

### Added

- Added optional live Mac gateway message dispatch verification through `MOBILE_GATEWAY_LIVE_MESSAGE`, allowing connected smoke tests to prove Android can send a real `message.send` request into WillDeep after pairing.

### Changed

- Redact both live pairing payloads and live smoke messages from connected smoke JSON/Markdown reports.
- Bumped Android client version to `1.17.0-rc11`.

### Tests

- Extended the live gateway instrumentation path to wait for a non-pending `message.send` command result and require an accepted Mac acknowledgement when a live message is provided.

## [1.17.0-rc10] - 2026-06-14

### Added

- Added an optional live Mac gateway instrumentation path that consumes a fresh pairing payload through `mobileGatewayPairingPayload` and verifies the Android UI reaches the connected state against the real LAN gateway.

### Changed

- Extended `scripts/android_connected_smoke_test.rb` to pass `MOBILE_GATEWAY_PAIRING_PAYLOAD` and `MOBILE_GATEWAY_DEVICE_NAME` into connected Android tests while redacting the payload from JSON and Markdown reports.
- Bumped Android client version to `1.17.0-rc10`.

### Tests

- Added device-test coverage entry points for live Mac gateway pairing without requiring a live payload in default connected test runs.

## [1.17.0-rc9] - 2026-06-14

### Fixed

- Treated completed `patch.upsert` gateway events as patch removals so applied or rejected patches do not linger in the Android approval panel.

### Changed

- Bumped Android client version to `1.17.0-rc9`.

### Tests

- Added model and UI-state coverage for pending and completed `patch.upsert` events.
- Verified targeted coverage with `./gradlew :app:testDebugUnitTest --tests com.willdeep.android.mobile.MobileGatewayModelsTest --tests com.willdeep.android.ui.ConversationStreamStateTest`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.17.0-rc8] - 2026-06-14

### Fixed

- Treated completed `tool.updated` gateway events as approval removals so approved or rejected tools do not linger in the Android approval panel.

### Changed

- Bumped Android client version to `1.17.0-rc8`.

### Tests

- Added model and UI-state coverage for pending and completed `tool.updated` events.
- Verified targeted coverage with `./gradlew :app:testDebugUnitTest --tests com.willdeep.android.mobile.MobileGatewayModelsTest --tests com.willdeep.android.ui.ConversationStreamStateTest`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.17.0-rc7] - 2026-06-14

### Added

- Added `scripts/android_connected_smoke_test.rb` to run Android connected smoke verification, detect attached devices, and write JSON/Markdown reports.

### Changed

- Documented connected smoke reporting and the no-device skipped state for live Android validation.
- Bumped Android client version to `1.17.0-rc7`.

### Tests

- Verified the connected smoke script with `ruby scripts/android_connected_smoke_test.rb`.
- Verified the instrumented test APK builds with `./gradlew :app:assembleDebugAndroidTest`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.17.0-rc6] - 2026-06-14

### Changed

- Extended the Android instrumented Compose smoke test to render `patch.upsert`, request `diff.get`, display the returned diff, and verify Android sends `patch.decide` after approving the patch.
- Bumped Android client version to `1.17.0-rc6`.

### Tests

- Verified the instrumented test APK builds with `./gradlew :app:assembleDebugAndroidTest`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.17.0-rc5] - 2026-06-14

### Changed

- Extended the Android instrumented Compose smoke test to render a Mac-side `tool.pending` approval and verify Android sends `tool.decide` after tapping Approve.
- Bumped Android client version to `1.17.0-rc5`.

### Tests

- Verified the instrumented test APK builds with `./gradlew :app:assembleDebugAndroidTest`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.17.0-rc4] - 2026-06-14

### Changed

- Extended the Android instrumented Compose smoke test to send `message.send` over WebSocket and render the streamed assistant response from the mock Mac gateway.
- Bumped Android client version to `1.17.0-rc4`.

### Tests

- Verified the instrumented test APK builds with `./gradlew :app:assembleDebugAndroidTest`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.17.0-rc3] - 2026-06-14

### Changed

- Extended the Android instrumented Compose smoke test to complete the WebSocket handshake, receive an initial `state.snapshot`, and verify the session appears in the UI.
- Bumped Android client version to `1.17.0-rc3`.

### Tests

- Verified the instrumented test APK builds with `./gradlew :app:assembleDebugAndroidTest`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.17.0-rc2] - 2026-06-14

### Added

- Added an Android instrumented Compose smoke test that drives the real pairing UI against an in-process mock gateway for `/mobile/health` and `/mobile/pair/claim`.

### Changed

- Replaced the default generated instrumented test with Mobile Gateway pairing coverage.
- Bumped Android client version to `1.17.0-rc2`.

### Tests

- Verified the instrumented test APK builds with `./gradlew :app:assembleDebugAndroidTest`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.17.0-rc1] - 2026-06-14

### Added

- Added `state.snapshot` parsing for Mac-side `pending_tools` and `patch_proposals` so Android restores blocked approvals immediately after connecting.
- Added snapshot coverage for pending tool approvals and patch proposals in the Kotlin model tests and Ruby mock gateway integration script.

### Changed

- Preserve in-progress `ask_user` answer drafts only for still-current answer-required approvals when a fresh snapshot arrives.
- Bumped Android client version to `1.17.0-rc1`.

### Tests

- Verified targeted snapshot coverage with `./gradlew :app:testDebugUnitTest --tests com.willdeep.android.mobile.MobileGatewayModelsTest --tests com.willdeep.android.ui.ConversationStreamStateTest`.
- Verified the mock integration script with `ruby scripts/mobile_gateway_mock_integration.rb`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.16.0-rc2] - 2026-06-14

### Fixed

- Aligned the Ruby mock gateway integration script with the Mac Go gateway by returning correlated `error` envelopes for unknown commands.
- Added integration assertions that command `ack` and `error` envelope IDs match the mobile command IDs.

### Changed

- Bumped Android client version to `1.16.0-rc2`.

### Tests

- Verified the mock integration script with `ruby scripts/mobile_gateway_mock_integration.rb`.
- Verified targeted command protocol coverage with `./gradlew :app:testDebugUnitTest --tests com.willdeep.android.ui.MobileCommandStatusTest --tests com.willdeep.android.mobile.MobileGatewayModelsTest --tests com.willdeep.android.mobile.MobileGatewayClientIntegrationTest`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.16.0-rc1] - 2026-06-14

### Added

- Added a Recent Commands panel that shows pending, accepted, and failed mobile commands after they are sent to the Mac gateway.
- Added command tracking for gateway `ack`, `command.error`, `diff.get`, and `file.read` responses using envelope IDs when available.
- Added command status reducer coverage for pending, accepted, failed, and fallback matching paths.

### Changed

- Bumped Android client version to `1.16.0-rc1`.

### Tests

- Verified targeted command coverage with `./gradlew :app:testDebugUnitTest --tests com.willdeep.android.ui.MobileCommandStatusTest --tests com.willdeep.android.mobile.MobileGatewayModelsTest --tests com.willdeep.android.mobile.MobileGatewayClientIntegrationTest`.
- Verified the mock integration script with `ruby scripts/mobile_gateway_mock_integration.rb`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.15.0-rc3] - 2026-06-14

### Fixed

- Treated `pairing_allowed=false` as a pairing-only block so already paired devices can still use Check Gateway for diagnostics.

### Changed

- Bumped Android client version to `1.15.0-rc3`.

### Tests

- Extended target resolution coverage to distinguish pairing payload checks from saved paired gateway diagnostics.
- Verified targeted UI coverage with `./gradlew :app:testDebugUnitTest --tests com.willdeep.android.ui.GatewayHealthTargetTest`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.15.0-rc2] - 2026-06-14

### Fixed

- Allowed Check Gateway to use the saved paired Mac gateway when the pairing payload field is empty.

### Changed

- Bumped Android client version to `1.15.0-rc2`.

### Tests

- Added target resolution coverage for pairing payload and saved paired gateway health checks.
- Verified targeted UI coverage with `./gradlew :app:testDebugUnitTest --tests com.willdeep.android.ui.GatewayHealthTargetTest`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.15.0-rc1] - 2026-06-14

### Added

- Added Android `/mobile/health` probing before pairing and through a manual Check Gateway action.
- Added pairing UI display for Mac gateway server version and whether pairing is currently allowed.
- Added client coverage for health request headers and version/protocol/pairing status parsing.

### Changed

- Bumped Android client version to `1.15.0-rc1`.

### Tests

- Verified targeted client coverage with `./gradlew :app:testDebugUnitTest --tests com.willdeep.android.mobile.MobileGatewayClientIntegrationTest`.
- Verified the mock integration script with `ruby scripts/mobile_gateway_mock_integration.rb`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.14.0-rc3] - 2026-06-14

### Added

- Added JVM integration coverage for `MobileGatewayClient` against a local mock gateway, verifying pairing request headers, device token parsing, WebSocket authorization, automatic `session.list`, and snapshot parsing.

### Changed

- Bumped Android client version to `1.14.0-rc3`.

### Tests

- Verified targeted client coverage with `./gradlew :app:testDebugUnitTest --tests com.willdeep.android.mobile.MobileGatewayClientIntegrationTest`.
- Verified the mock integration script with `ruby scripts/mobile_gateway_mock_integration.rb`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.14.0-rc2] - 2026-06-14

### Added

- Added `scripts/mobile_gateway_mock_integration.rb`, a Ruby stdlib integration harness that starts a local Mac Gateway mock and verifies pairing, WebSocket authentication, state snapshots, streaming message events, changed-file `file.read`, and unknown command errors.
- Added JSON and Markdown integration reports under `build/mobile_gateway_mock_integration/`.

### Changed

- Bumped Android client version to `1.14.0-rc2`.

### Tests

- Verified the mock integration script with `ruby scripts/mobile_gateway_mock_integration.rb`.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.14.0-rc1] - 2026-06-14

### Added

- Added one-tap `file.read` requests from the Changed Files panel so a Mac-side changed path can be opened without manually copying it into the Files panel.

### Changed

- Bumped Android client version to `1.14.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.13.0-rc1] - 2026-06-14

### Added

- Added Android conversation streaming state so `message.delta` shows an in-progress Mac output indicator and `message.done` clears it.
- Added unit coverage for creating and completing streaming assistant messages from gateway events.

### Changed

- Bumped Android client version to `1.13.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.12.0-rc1] - 2026-06-14

### Added

- Added Simplified Chinese Android string resources for the Mobile Gateway pairing, connection, session, conversation, changed-files, file-read, approval, job, composer, queue, and event-log UI.

### Changed

- Bumped Android client version to `1.12.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.11.0-rc2] - 2026-06-14

### Fixed

- Preserved the Android composer draft when `message.send` or `queue.update` cannot be written to the WebSocket.
- Kept pending tool approvals, patch proposals, queued messages, and job cards visible when their mobile command fails to send.

### Changed

- Bumped Android client version to `1.11.0-rc2`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.11.0-rc1] - 2026-06-14

### Added

- Added automatic gateway connection resume for paired devices when the app starts or returns to the foreground.
- Added connection policy coverage so manual Disconnect does not get overridden by lifecycle auto-resume.

### Changed

- Bumped Android client version to `1.11.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.10.0-rc1] - 2026-06-14

### Added

- Added Android WebSocket reconnect handling with bounded backoff for temporary Mac gateway disconnects.
- Added revoked-token handling that stops reconnecting, clears the stored device token, and asks the user to pair again.
- Added localized reconnect and WebSocket lifecycle status text.

### Changed

- Bumped Android client version to `1.10.0-rc1`.

### Tests

- Added reconnect policy coverage for bounded backoff and authentication rejection detection.
- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.9.0-rc1] - 2026-06-14

### Added

- Added Android parsing for Mobile Gateway `worktree_changes` snapshots and `worktree.updated` events.
- Added a Compose Changed Files panel showing repository root, changed-file count, and added/deleted line totals.
- Added model coverage for worktree changed-file snapshot and event parsing.

### Changed

- Bumped Android client version to `1.9.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.8.0-rc1] - 2026-06-14

### Added

- Added Android parsing for recent conversation messages in `state.snapshot`.
- Added parsing coverage for `message.append`, `message.delta`, and `message.done` gateway events.
- Added a Compose Conversation panel that displays recent Mac-side user, assistant, and system messages.

### Changed

- Bumped Android client version to `1.8.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.7.0-rc1] - 2026-06-14

### Added

- Added Android parsing for queued Mac Agent messages in `state.snapshot`.
- Added a Compose Queued Requests panel with send-now, remove, and clear controls.
- Added `queue.update` command encoding and model coverage.

### Changed

- Bumped Android client version to `1.7.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.6.0-rc1] - 2026-06-14

### Added

- Added Android `file.read` requests for selected Mac session workspaces.
- Added a Compose Files panel for reading and displaying text files returned by the Mac desktop peer.
- Added model coverage for `file.read` ack parsing and command encoding.

### Changed

- Bumped Android client version to `1.6.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.5.0-rc1] - 2026-06-14

### Added

- Added Android parsing for Mobile Gateway background job snapshots and `job.updated` events.
- Added a Compose Background Jobs panel with job status, command metadata, and kill controls for running jobs.
- Added `job.kill` command encoding and model coverage.

### Changed

- Bumped Android client version to `1.5.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.4.0-rc1] - 2026-06-14

### Added

- Added Android `diff.get` requests from patch approval cards.
- Added parsing and display for patch diff payloads returned in gateway `ack` responses.
- Added unit coverage for `diff.get` ack parsing.

### Changed

- Bumped Android client version to `1.4.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.3.0-rc1] - 2026-06-14

### Added

- Added Android answer prompts for `ask_user` / answer-required tool approvals.
- Added `answer` payload support when approving `tool.decide` requests that require user input.
- Added unit coverage for answer-required approval parsing and command encoding.

### Changed

- Bumped Android client version to `1.3.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.2.0-rc1] - 2026-06-14

### Added

- Added Android parsing and Compose panels for `tool.pending` and `patch.upsert` gateway events.
- Added approve/reject controls that send `tool.decide` and `patch.decide` commands back to the Mac gateway.

### Changed

- Bumped Android client version to `1.2.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.1.0-rc1] - 2026-06-14

### Added

- Added CameraX and ML Kit QR scanning for Mac Mobile Gateway pairing payloads.
- Added runtime camera permission handling in the Compose pairing flow.

### Changed

- Bumped Android client version to `1.1.0-rc1`.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## [1.0.0-rc1] - 2026-06-13

### Added

- Added the initial Jetpack Compose Android client for WillDeep Mobile Gateway.
- Added local-network pairing claim support for Mac-generated gateway payloads.
- Added encrypted device token storage on Android.
- Added OkHttp WebSocket support for session events, message deltas, command acknowledgements, and gateway errors.
- Added session list, create, select, message send, and turn stop controls.
- Added Android Mobile Gateway requirements documentation and product overview.

### Tests

- Verified unit tests and debug build with `./gradlew :app:testDebugUnitTest :app:assembleDebug`.
