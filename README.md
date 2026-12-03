# MyDouyin-Android v2.0

基于开源项目 [margbug01/MyDouyin](https://github.com/margbug01/MyDouyin) 重构的原生 Android 客户端。v2.0 升级为 **Rust 共享核心 + 精简红果协议桥接 + iOS 18 (Cupertino) 风格原生界面 + 120Hz 高刷防碰撞弹幕引擎 + 一键唤起本机 App 登录**，并通过 GitHub Actions 云端自动构建 `arm64-v8a` APK。

## 核心架构

1. **跨平台 Rust 共享内核（`rust-core/` -> `libmydouyin_rust.so`）**
   - 原生实现抖音签名（`SM3` + `a_bogus`）与完整 Web API、B 站签名（`WBI` + Protobuf 弹幕解码 + 动态 MPEG-DASH `.mpd` 代理 + 二维码生成）、异步流媒体/图片代理与跨端观看历史（`history.json`）。
   - 同时暴露标准 C-ABI（[`rust-core/include/mydouyin_core.h`](rust-core/include/mydouyin_core.h)）与 `staticlib` 编译目标，后续移植 iOS 时可直接打包为 `.xcframework` 供 SwiftUI 复用。
2. **精简红果短剧 Go 桥接（`hg-bridge/` -> `libhg_bridge.so`）**
   - 仅保留红果短剧协议与 `CENC (AES-128-CTR)` 流式解密代理（与上游 `openhongguo` 保持 100% 同步），挂接在 Rust 网关之后统一提供服务。
3. **iOS 18 (Cupertino) 风格原生界面**
   - 遵循 Apple HIG 浅色（`#F2F2F7`）与 OLED 纯黑深色（`#000000`）双主题，提供毛玻璃导航栏与底栏、弹簧分段控制器、分组设置卡片、圆角弹窗（`CupertinoSheet`）与触觉反馈。
4. **一键唤起本机 App 授权登录**
   - **B 站**：检测本机已安装的 `tv.danmaku.bili` / 国际版 / 概念版，支持点击「打开哔哩哔哩 App 一键授权」直接拉起确认页完成登录。
   - **抖音**：支持「截屏二维码并打开抖音」一键保存登录页至相册并拉起抖音扫一扫，同时保留内置 WebView 自动同步 Cookie。
5. **120Hz VSYNC 零重组防碰撞弹幕引擎**
   - 通过 `PlaybackClock` 亚毫秒级时间插值 + `withFrameNanos` 仅驱动 `Canvas` 绘制层，配合物理防追尾分轨调度器（`DanmakuScheduler`），支持调节弹幕透明度、字号、滚动速度与显示区域。

## GitHub Actions 云端构建

推送代码至 `main` 分支后，[`.github/workflows/android-build.yml`](.github/workflows/android-build.yml) 自动执行：
- `cargo test` 单元测试（SM3、a_bogus、WBI、Protobuf 弹幕、DASH MPD）
- 交叉编译 `libmydouyin_rust.so` 与 `libhg_bridge.so`（`arm64-v8a`，16KB Page Size 对齐）
- Gradle 编译 `MyDouyin-Android-arm64-debug.apk` 与已签名 `MyDouyin-Android-arm64-release.apk`，并上传至 **Actions -> Artifacts -> `MyDouyin-Android-APKs`**。

## 开源致谢

- 上游项目：[margbug01/MyDouyin](https://github.com/margbug01/MyDouyin)
- 遵循 [Apache-2.0 License](LICENSE) 开源。
