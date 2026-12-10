# Video → Audio

一款适用于 Android 的离线批量转换工具：从视频中提取声音（也可重新编码音频文件），并保存为真正的 MP3 或 AAC 文件——全部在设备上完成。

**其他语言：** [English](README.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Русский](README.ru.md) · [हिन्दी](README.hi.md)

| 主界面 | 正在转换 | 设置 | 首次启动 |
|---|---|---|---|
| <img src="docs/screenshots/zh_1_main.png" width="200"> | <img src="docs/screenshots/zh_2_progress.png" width="200"> | <img src="docs/screenshots/zh_3_settings.png" width="200"> | <img src="docs/screenshots/zh_4_language.png" width="200"> |

## 功能

- **批量转换：** 一次选择多个视频或音频文件（MP4、MKV、AVI、MOV、WebM、MP3、AAC/M4A、FLAC、OGG 等）。
- **真正的 MP3 编码**，使用 LAME 编码器（128、192、256 或 320 kbit/s），或输出 **AAC**（文件更小，兼容 M4A）。
- 按开始和结束时间**剪切**，并按任意分钟数**分割**成多个部分。
- 通过 Android 系统文件选择器指定**任意目标文件夹**；绝不会覆盖已有文件。
- **进度条**显示百分比、已用时间和预计剩余时间。
- **可在后台继续运行**：以前台服务形式运行并显示进度通知
  （Android 15 及更高版本将此类后台工作限制为每天约 6 小时）。
- **11 种语言：** English、Deutsch、中文（普通话）、हिन्दी、Español、Français、العربية、বাংলা、Português、Русский、اردو。
  首次启动时选择语言，之后可在设置中更改。
- **详细的调试日志**（.txt 文件，每次使用生成一个）：安装后的前 24 小时始终启用，之后仅在每次启动后的第一分钟内记录。
  可在设置中立即启用，或设定每次启动后的记录时长（以分钟计或永久）。可通过菜单查看或保存。
- **重置**和**退出**按钮。
- **注重隐私：** 没有网络权限，没有全局存储权限，没有任何跟踪。

## 系统要求

- Android 7.0（API 24）或更高版本
- ARM64 设备（`arm64-v8a`）——几乎所有现有 Android 手机都符合

## 安装

从 [Releases](../../releases) 页面下载 APK，在手机上打开即可。可能需要允许从此来源安装应用。

## 从源代码构建

需要：JDK 17、Android SDK 35、NDK 27.2.12479018、CMake 3.22.1。

```bash
./gradlew assembleRelease
```

如果没有 `keystore.properties` 文件，发布版 APK 将使用本地调试密钥签名。
如需使用自己的密钥，请在项目文件夹中创建 `keystore.properties`：

```properties
storeFile=path/to/your.jks
storePassword=…
keyAlias=…
keyPassword=…
```

测试：`./gradlew testReleaseUnitTest` · 截图：`./gradlew testReleaseUnitTest -Pscreenshots=true`

## 工作原理

每个选中的文件都会被复制到应用的私有缓存中。Android 的 `MediaCodec` 解码第一条音轨；随后 PCM 音频由 LAME（MP3）或 Android 的 AAC 编码器进行编码。
结果通过存储访问框架（Storage Access Framework）写入所选文件夹，所有临时文件随即删除。

## 许可证

GPL-3.0——见 [LICENSE](LICENSE)。第三方组件（LAME、AndroidLame 封装）：见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
