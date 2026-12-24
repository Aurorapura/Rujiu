<div align="center">

# 如旧 · RuJiu

**把你自己导出的聊天记录，做成一群还记得你的人。**

一个本地优先的 Android 原生「微信聊天人物模拟」应用。  
导入你导出的聊天记录，生成可编辑的人物档案，在 1:1 聊天和群聊里，重新遇见记忆里的 ta。

<sub>Android 10+ · Kotlin + Jetpack Compose · 本地优先 · BYOK · MIT</sub>

<br>

[下载 Android APK](https://github.com/Aurorapura/Rujiu/releases/download/v0.1.0/Rujiu-0.1.0.apk)　·　[下载 Windows 导出助手](https://github.com/Aurorapura/Rujiu/releases/download/v0.1.0/RujiuHelper-v0.1.0-win-x64.zip)　·　[全部 Releases](https://github.com/Aurorapura/Rujiu/releases)

</div>

> **AI 模拟 · 不是本人。** 请善待回忆，也善待自己。

<table>
  <tr>
    <td align="center"><img src="docs/assets/screenshots/01-main.png" width="210" alt="如旧 App 消息列表" /><br /><sub>消息</sub></td>
    <td align="center"><img src="docs/assets/screenshots/02-persona.png" width="210" alt="如旧 App 人物档案" /><br /><sub>人物档案</sub></td>
    <td align="center"><img src="docs/assets/screenshots/03-chat.png" width="210" alt="如旧 App 单聊" /><br /><sub>聊天</sub></td>
    <td align="center"><img src="docs/assets/screenshots/04-chat-dark.png" width="210" alt="如旧 App 深色模式" /><br /><sub>深色模式</sub></td>
  </tr>
</table>

## 这是什么

如旧把你导出的聊天记录（文字、表情、图片、语音等）变成本地人物档案，再让 AI 按“最像”的语气和你聊天。它不是微信插件：不登录微信、不读取或解密微信数据库，只处理你主动导入的导出文件。

- **不需要账号**，没有云端同步、广告或遥测。
- **BYOK（Bring Your Own Key）**：模型连接由你填写，兼容 OpenAI 风格的 `chat/completions` 服务；默认配置 DeepSeek。
- **本地优先**：数据库加密、数据留在设备上；只有你主动发起的模型请求和「从电脑导入」的局域网传输会联网。
- 灵感来自 Apple HIG 的克制与动效语言，聊天结构沿用微信的熟悉感。

## 下载安装

| 平台 | 下载 | 说明 |
| --- | --- | --- |
| Android 10+（API 29+） | [Rujiu-0.1.0.apk](https://github.com/Aurorapura/Rujiu/releases/download/v0.1.0/Rujiu-0.1.0.apk) | 主应用，约 11.6 MB；当前为本地自用签名，不是应用商店签名 |
| Windows 10/11 x64 | [RujiuHelper-v0.1.0-win-x64.zip](https://github.com/Aurorapura/Rujiu/releases/download/v0.1.0/RujiuHelper-v0.1.0-win-x64.zip) | 电脑端导出/中转助手，约 43 MB，自带 .NET 运行时，无需另装 .NET 9 |

Android 包使用 debug keystore 作本地自用签名，因此首次安装需要在系统设置中允许“安装未知来源应用”。SHA-256 校验文件见 [dist/Rujiu-0.1.0.apk.sha256](dist/Rujiu-0.1.0.apk.sha256) 与 [dist/RujiuHelper-v0.1.0-win-x64.zip.sha256](dist/RujiuHelper-v0.1.0-win-x64.zip.sha256)，Release 中也附有同样内容。

Windows 助手本身不包含 WeFlow CLI：它需要本机的 [WeFlow CLI](https://www.npmjs.com/package/weflow-cli) 1.37.0 已完成初始化，并且 PATH 上有 Node.js（或设置 `RUJIU_NODE_EXE`）。详细用法见 [desktop/RujiuHelper/README.md](desktop/RujiuHelper/README.md)。

## 快速开始

1. 安装 Android APK，在「消息」页点「导入聊天记录」。
2. 选择从微信导出的聊天文件，确认候选会话、选择「哪个是我」并确认成员，等待本地解析完成。
3. 打开人物，生成人物档案；语气、习惯、关系与系统提示词都可以编辑。
4. 进入「我的 → 模型连接」，填写 OpenAI 兼容服务的 Base URL、模型名和 API Key（可先点「测试连接」），然后开始聊天。
5. 可选：在 Windows 上打开导出助手，选择会话 → 生成一次性二维码 / 链接 → 手机「导入聊天记录 → 从电脑导入」扫码或粘贴链接。手机和电脑需在同一个 Wi‑Fi。

> 第一次请求模型前，如旧不会发送任何内容到外部。导入只在本机解析；之后调用模型时，请求会包含生成回复所需的档案、近期消息与相关记忆。请根据自己的隐私边界选择服务商。

## 功能

- **多种导入格式**：WeFlow（JSON / ZIP）、WeChatMsg / 留痕（JSON、带表头的 CSV / HTML 表格）、chatlog JSON，以及标准 JSON v1；支持 ZIP 内的媒体。
- **人物档案**：AI 从聊天中提取语气、口头禅、关系与聊法；档案和系统提示词可手动修改，重新生成前会确认覆盖。
- **上下文管理**：稳定人设（L1）、长期记忆（L2）、本轮检索（L3）、近期原文（L4）与滚动摘要（L5）分层管理；上下文预算可见，裁剪顺序固定。
- **1:1 聊天**：流式回复、多气泡节奏、打字状态、引用、重新生成、删除、停止与重试。
- **群聊**：导入群或自建群，可以 @ 成员；不是每轮所有人都回复，群聊与单聊的记忆相互隔离。
- **主动消息**：可关闭；避开静音时段、限频，连续未回会停；点通知可回到对应会话。
- **隐私**：SQLCipher 加密数据库、Android Keystore 保护 API Key、关闭系统备份、无账号、无广告、无遥测；可一键清除所有数据并回到首次使用状态。
- **Windows 导出助手**：列出本机 WeFlow 会话，导出为 WeFlow v1 JSON，通过同一 Wi‑Fi 的一次性二维码 / 链接发给手机；链接 15 分钟有效，成功下载一次后失效。

## 支持的导入格式

| 来源 | 形式 |
| --- | --- |
| WeFlow | JSON / ZIP（JSON 可为消息数组或 `messages` 封装，支持 v1 长整型 `localType` 与 `senderDisplay`） |
| WeChatMsg / 留痕 | JSON，或带表头的 CSV / HTML 表格（需能识别日期、发送者和消息内容） |
| chatlog | JSON 导出 |
| 标准 JSON v1 | `schema: "personachat.import.v1"`，含 `chat` 与 `messages`；支持 30 类富消息字段 |

微信本身不提供聊天记录文件导出。如旧不破解、不读取微信本地数据库；你需要先用自己选择的导出工具生成文件，并自行确认其使用方式和合规性。ZIP 导入会跳过损坏条目并拒绝路径穿越；0 条消息的“成功”不会被接受。

## 隐私与安全

- **不登录、不联网同步**：没有账号系统、云端同步、埋点、广告或崩溃上报 SDK。
- **本地存储**：数据库使用 SQLCipher 加密，密钥由 Android Keystore 保护；`allowBackup=false`，并排除备份/数据提取。
- **API Key**：只保存在本机 Keystore 加密值中，不写入日志或数据库。密钥和请求内容不会出现在应用日志里（错误摘要会脱敏）。
- **网络出口**：Model Gateway 只连接你填写的 OpenAI 兼容服务（HTTPS；本机开发地址除外）；「从电脑导入」只用你主动开启的局域网临时地址，并且只接受私网 IPv4 与精确的 `/import/<token>` 路径。
- **清除数据**：设置中的「清除所有数据」会清空数据库、人物、消息、记忆、摘要、用量、导入临时文件与配置，并回到首次使用状态。

第三方导出工具（WeFlow、WeChatMsg、chatlog 等）与本项目相互独立；请自行阅读它们的说明与许可。

## 从源码构建

### Android

需要 **JDK 17**、**Android SDK**：`compileSdk 37`（minor 1）、`targetSdk 36`、`minSdk 29`，以及 Android build-tools 37.0.0。Gradle wrapper 与版本目录已包含在仓库中。

```bash
git clone https://github.com/Aurorapura/Rujiu.git
cd Rujiu
./gradlew :app:assembleDebug
# Windows: gradlew.bat :app:assembleDebug
```

可用的任务：

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew spotlessCheck
./gradlew :app:assembleRelease
```

如 SDK 不在默认位置，在项目根目录创建 `local.properties`：

```properties
sdk.dir=/absolute/path/to/Android/Sdk
```

仓库的 `gradle.properties` 已保留 `android.overridePathCheck=true`，以兼容含中文或空格的开发路径。`local.properties`、`build/`、`app/build/` 与签名文件均被 `.gitignore` 忽略。

### Windows 导出助手

需要 .NET 9 SDK（仅从源码构建时需要；下载的 Release 压缩包已自带运行时）：

```powershell
dotnet build .\desktop\RujiuHelper\RujiuHelper.csproj -c Release
.\desktop\RujiuHelper\bin\Release\net9.0-windows\RujiuHelper.exe
```

详见 [desktop/RujiuHelper/README.md](desktop/RujiuHelper/README.md)。

## 项目结构

```text
app/                         Android 应用（Kotlin + Jetpack Compose）
  src/main/java/app/rujiu/android/
    design/                 设计 token、主题与组件
    ingest/                 格式识别、解析、ZIP 与导入流水线
    persona/ memory/        人物档案、上下文管理
    chat/ group/            单聊、群聊
    gateway/                BYOK 模型接入与“最像”预设
    privacy/ proactive/     隐私、清理、主动消息
    onboarding/ startup/   首启与启动状态机
  src/test/                  JVM 单元测试（不需要模拟器）
desktop/RujiuHelper/        Windows 的 WinForms 导出助手（C#）
docs/assets/                应用截图与赞助收款码
dist/Rujiu-0.1.0.apk.sha256  APK 校验文件（APK 在 Releases）
gradle/                     Gradle wrapper 与版本目录
```

`build/`、`app/build/`、`local.properties` 以及本机测试日志不会提交到仓库。

## 测试与状态

v0.1.0 的自动验证结果（2026-12-24）：

- **232 / 232** 个 JVM 单元测试通过（44 个测试类，0 failures / 0 errors / 0 skipped）
- Android lint **0 error**（11 个 warning）；Spotless 通过
- `assembleDebug` 与 `assembleRelease` 构建成功；Release APK 使用 APK Signature Scheme v2 签名
- 设备验收覆盖了真实 WeFlow 导出文件导入（419 条消息）、Windows 助手局域网导入、模型连接与 1:1 实际模型回复；模拟器覆盖了主要页面、深色模式、2.0 大字号、键盘吸底与崩溃恢复页

**已知边界**：这还是一个早期版本，完整的多机型 / 长期稳定性验证仍有限；群聊真实多轮、主动消息通知与深链等在真机上的覆盖还不完全。崩溃恢复只处理 JVM 未捕获异常，不包含 native 崩溃或 ANR。「像本人」是主观体验，内置的「最像」档只是合理初值，需要你用自己的聊天记录和更多轮对话校准。欢迎提 Issue 反馈。

## 相关项目

- [WeFlow CLI](https://www.npmjs.com/package/weflow-cli)：Windows 导出助手依赖的聊天导出工具（独立项目）
- WeChatMsg / 留痕、chatlog：如旧支持的另外两类导出格式

如旧与微信 / 腾讯没有任何关联，也不是微信插件。

## 许可

[MIT](LICENSE) © 2026 棠春

## 赞助支持

如旧是一个开源、无广告、无遥测的本地优先项目。如果它帮到了你，欢迎用支付宝扫码随意赞助，支持后续维护与更新；赞助完全自愿，不影响任何功能。

<div align="center">
  <img src="docs/assets/alipay-donation-qr.jpg" alt="支付宝赞助收款码" width="360" />
  <br />
  <sub>感谢你让如旧继续被维护 ❤️</sub>
</div>
