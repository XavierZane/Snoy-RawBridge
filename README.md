<div align="center">
  <img src="./icon.svg" alt="Sony RAWBridge" width="112" />
  <h1>Sony RAWBridge</h1>
  <a href="./README.md">简体中文</a> · <a href="./README_EN.md">English</a>
</div>

Sony RAWBridge 让你在 Android 手机上浏览索尼相机里的照片，选好后再通过 USB 导入 RAW 和 JPEG 原片。浏览和导入只使用 **MTP**，无需联网。已在 Sony α7 III（ILCE-7M3）上验证有线浏览和 RAW 导入。

**[下载 1.1.0 正式版 APK](https://github.com/XavierZane/Snoy-RawBridge/releases/download/v1.1.0/Sony-RAWBridge-1.1.0.apk)** · [使用文档](使用文档.md) · [更新说明](RELEASE_NOTES_v1.1.0.md) · [反馈问题](https://github.com/XavierZane/Snoy-RawBridge/issues)

需要排查相机连接或导入问题时，可下载 [1.1.0 Debug APK](https://github.com/XavierZane/Snoy-RawBridge/releases/download/v1.1.0/Sony-RAWBridge-1.1.0-debug.apk)。调试版可与正式版共存，分享 USB 日志前请检查文件名和路径等个人信息。

## 快速开始

1. 准备支持 USB Host / OTG 的 Android 8.0 及以上手机和一根可传数据的 USB 线。
2. 在**相机**上将 USB 连接模式设为 **MTP**，连接手机，打开应用并允许 USB 访问。手机端自动检测，默认配置即可浏览。
3. 在主页轻点照片查看预览。点右上角的多选图标，勾选照片，点「已选 X 张」核对，再点「导入所选」。
4. 在「记录」查看结果和保存路径。默认按导入日期和格式存放，例如 `Pictures/RAWBridge/2026-12-31/RAW/`。

## 功能与限制

| 功能 | 当前行为 |
| --- | --- |
| 图库 | 每行 2、3 或 5 张，默认 3 张，记住上次选择。按全部、RAW、JPEG 或已选筛选。 |
| 预览 | 点按全屏，双击或双指缩放，放大后可拖动。清晰度取决于相机提供的缩略图。 |
| 拍摄方向 | 预览缺少方向标记时，尝试读取原片开头的 4 KB。无法读取时维持原预览方向。 |
| 选片 | 支持逐张勾选、全选当前筛选结果、跨格式查看已选和完成多选后继续预览。 |
| 导入 | 仅在确认导入后传输完整原片。显示批次进度、成功和失败数，可停止导入。保存时遇到同名文件会另取文件名。 |
| 记录 | 可筛选最近 100 条文件记录，展开查看保存路径或失败原因。清空记录会保留已保存的照片。 |
| 缓存 | 浏览过的缩略图默认跨连接保留。可查看占用、手动清除或开启断开后清理。格式化存储卡后若复用文件名，请手动清理一次。 |
| 配置 | 可更改保存目录、日期归档、格式分目录和缓存策略，主题可跟随系统或选择浅色、深色。 |

重连仍需读取相机目录，扫描期间会逐步显示照片。缓存不能单独作为离线图库。当前不支持视频导入、无线传输或远程拍摄。Android 10 及以上使用 MediaStore 保存，Android 8–9 使用应用专属外部图片目录。部分相册无法显示 RAW，可在「记录」中核对文件路径。

## 本地开发

使用 JDK 17、Android SDK 36 和项目内的 Gradle Wrapper。Windows 下连接调试设备后可运行以下命令。macOS 和 Linux 使用 `./gradlew` 并将路径分隔符改为 `/`。

```powershell
.\gradlew.bat :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
.\gradlew.bat :app:testDebugUnitTest :transfer-backend:testDebugUnitTest :app:lintDebug :transfer-backend:lintDebug
```

- Debug 包名为 `com.rawbridge.app.debug`，正式包名为 `com.rawbridge.app`。更新同一包名需要相同签名。
- 运行 `.\gradlew.bat :app:connectedDebugAndroidTest` 在已解锁的测试设备上执行界面测试。
- 发布时运行 `.\gradlew.bat "-PsignPublishedDebug=true" :app:assembleRelease :app:assembleDebug` 构建正式版和 Debug 两个 APK。该命令需要本地 `keystore.properties` 和对应密钥库，以便用户覆盖升级两个公开版本。日常开发省略该参数，使用默认调试签名。

## 代码结构

- `app/` 包含 Kotlin、Jetpack Compose、Material 3 界面，使用 Coil 显示预览，使用 DataStore 保存界面偏好。
- `transfer-backend/` 通过 Android USB Host 和 USB Bulk 实现 MTP 会话，负责目录扫描、预览缓存、前台导入服务、媒体保存及 Room 历史记录。
- `gradle/` 包含构建工具和依赖版本目录。`icon.svg` 为图标源文件。

## 项目与许可

[XavierZane / Snoy-RawBridge](https://github.com/XavierZane/Snoy-RawBridge) 使用 [Apache License 2.0](LICENSE)。
