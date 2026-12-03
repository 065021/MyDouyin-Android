# MyDouyin-Android

基于开源项目 [margbug01/MyDouyin](https://github.com/margbug01/MyDouyin) 重构的原生 Android 客户端（Kotlin + Jetpack Compose + Media3 ExoPlayer + 内嵌纯 Go 协议与媒体代理核心），通过 GitHub Actions 云端自动编译 `arm64-v8a` 安装包。

## 核心架构

- **原生安卓 UI 层（Kotlin + Jetpack Compose）**：
  - 采用 Material 3 设计与「极净瓷白 / 纯黑黑洞」双主题及模式动态强调色。
  - 使用 AndroidX Media3 `ExoPlayer` 硬件解码播放 HLS / fMP4 / MP4 视频与直播流，支持横屏全屏切换、倍速播放与原生 Canvas 弹幕渲染。
- **内嵌 Go 协议与流式媒体代理层（`core/` -> `libmydouyin_core.so`）**：
  - 直接复用原项目纯 Go 核心包（`internal/dy`、`internal/hg`、`internal/bili`、`internal/media`、`internal/hub`、`internal/sign`、`internal/netproxy`），通过 `cgo -buildmode=c-shared` 编译为 `arm64-v8a` JNI 动态库内嵌进 APK。
  - 在本地回环端口（`127.0.0.1`）提供带随机 Token 校验的 REST API 与流媒体代理：支持红果短剧 CENC (`AES-128-CTR`) 流式解密、B站 DASH 音视频轨转封装 HLS、FLV 直播流切片、防盗链 Header 注入与图片代理。

## 已重构支持的功能模式

1. **抖音（Douyin）**：上下滑动推荐视频流（`VerticalPager`）、图文图集、精选分类、直播间播放、弹幕、评论与二级回复、WebView 扫码/网页登录自动同步 Cookie。
2. **红果短剧（Hongguo）**：推荐列表、排行榜、短剧搜索、详情选集、连续剧集自动连播、CENC 加密视频流式解密播放、弹幕与评论。
3. **哔哩哔哩（Bilibili）**：推荐、分区、热门、排行榜、直播、DASH 高清播放与画质切换、横屏全屏、分P与合集选集、分段弹幕、评论、一键三连/点赞/投币、官方二维码扫码登录。
4. **跨端功能**：跨平台统一搜索、跨端观看历史记录（`history.json`）、主题与弹幕/倍速设置、Go 核心运行状态诊断。

## GitHub Actions 云端构建 APK

仓库已配置 [`.github/workflows/android-build.yml`](.github/workflows/android-build.yml)，每次推送至 `main` 分支、手动触发 `workflow_dispatch` 或推送 `v*` 标签时会自动执行：

1. 安装 Go `1.27.x`、JDK 21 与 Android NDK `27.2.12479018`。
2. 校验 Go 核心代码（`go mod tidy && go vet`）并交叉编译 `app/src/main/jniLibs/arm64-v8a/libmydouyin_core.so`（支持 16KB Page Size 对齐）。
3. 使用 Gradle 8.11.1 构建 Debug 与已签名 Release APK。
4. 上传构建产物 `MyDouyin-Android-APKs`（包含 `MyDouyin-Android-arm64-debug.apk` 与 `MyDouyin-Android-arm64-release.apk`）；若推送 `v*` 标签则自动创建 GitHub Release。

### 下载构建产物

打开仓库页面的 **Actions** -> 选择最新的 **Build Android APK** 成功记录 -> 在底部的 **Artifacts** 下载 `MyDouyin-Android-APKs` 解压即可安装。

### 自定义 Release 签名（可选）

未配置 Secrets 时，CI 会自动生成临时自签名 PKCS12 证书完成签名以便直接安装测试。如需使用自己的固定签名证书，请在仓库 **Settings -> Secrets and variables -> Actions** 中添加：

- `KEYSTORE_BASE64`（`.keystore` 文件的 Base64 编码）
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

## 开源致谢与协议

- 上游桌面版项目：[margbug01/MyDouyin](https://github.com/margbug01/MyDouyin)
- 遵循 [Apache-2.0 License](LICENSE) 开源。本项目仅作为个人开源技术学习与客户端重构，与抖音、红果短剧、哔哩哔哩等平台无任何官方关联。
