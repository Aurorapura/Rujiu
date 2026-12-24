# 如旧 · 电脑导出助手

> **直接使用**：从 [Releases](https://github.com/Aurorapura/Rujiu/releases) 下载 `RujiuHelper-v0.1.0-win-x64.zip`，解压后双击 `RujiuHelper.exe`。压缩包自带 .NET 运行时，无需安装 .NET SDK；但仍需本机已安装并初始化 WeFlow CLI，且 PATH 中有 Node.js。

Windows 可选小工具：用本机已经初始化的 [WeFlow CLI](https://www.npmjs.com/package/weflow-cli) 列出会话，选一个私聊或群聊导出 WeFlow v1 JSON，再在同一 Wi-Fi 下用一次性二维码 / 链接交给手机上的「如旧 → 导入聊天记录 → 从电脑导入」。手机仍会先展示候选会话并要求你确认「我是谁」，确认前不会写入。

它不直接读取微信数据库，不调用任何云端服务；临时 HTTP 服务只监听本机局域网地址，链接 15 分钟有效，成功下载一次即失效。

## 依赖

- Windows 10/11；本机用 .NET 9 SDK 9.0.305 构建（`RujiuHelper.csproj` 目标 `net9.0-windows`，WinForms）。
- [WeFlow CLI](https://www.npmjs.com/package/weflow-cli) 1.37.0，且已在本机完成一次 `weflow-cli init` 读取授权。可选 `RUJIU_WEFLOW_CLI` 指向 `cli.cjs` 的绝对路径；否则尝试程序旁的 `weflow-cli/` 和开发树 `build/weflow-inspect/package/cli.cjs`。
- PATH 中的 `node.exe`；或 `RUJIU_NODE_EXE` 指向 node.exe。
- NuGet 包 `QRCoder` 1.6.0（首次构建恢复）。

## 构建与运行

```powershell
dotnet build .\desktop\RujiuHelper\RujiuHelper.csproj -c Release
.\desktop\RujiuHelper\bin\Release\net9.0-windows\RujiuHelper.exe
```

若 Windows 的 .NET apphost 无法启动（旧系统上可能退出码 `0xc0000602`），用 `dotnet .\desktop\RujiuHelper\bin\Release\net9.0-windows\RujiuHelper.dll` 启动。项目里设置了 `CETCompat=false`，这是针对旧 Windows 10 上 .NET 9 apphost 的兼容项；禁用后本机 exe 可正常启动。

无界面的自检（需本机 WeFlow 已初始化）：

```powershell
.\desktop\RujiuHelper\bin\Release\net9.0-windows\RujiuHelper.exe --self-test
# 自检日志默认写入 %TEMP%\rujiu-helper-selftest.log
```

## 使用

1. 打开助手：左侧选择会话，右侧点「导出并生成二维码」。
2. 手机连同一个 Wi-Fi，打开「如旧 → 导入聊天记录 → 从电脑导入」。
3. 扫二维码，或复制链接粘贴到手机输入框，确认「接收聊天记录」。
4. 手机进入「选择会话 → 确认我是谁 → 开始导入」；导入成功后可回到消息列表。

如果 Windows 防火墙弹窗，请允许「专用网络」。选择别的 Wi-Fi 地址（下拉框）可改二维码里的主机地址。关闭窗口后临时链接立即失效。

## 文件与安全

- 导出文件在临时目录 `RujiuHelper\exports\<时间>-<guid>\` 下生成；如果系统临时目录不可写会回退到程序目录。**关闭助手后请自行删除这个目录里的导出 JSON**，仓库与 README 不携带任何真实聊天内容。
- 临时链接带 24 字节随机 token，15 分钟过期，首次成功下载后失效；同 Wi-Fi 的其他人不拿到链接就无法访问。它只适合个人局域网，不要转发到公网。
- 助手自身只处理 WeFlow CLI 导出的 JSON；不会绕过微信登录或读取微信数据库，不发送遥测。
