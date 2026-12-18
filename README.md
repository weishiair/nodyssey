<div align="center">

# Nodyssey Air

**一个为 NodeSeek 而生的开源跨平台客户端（Android / iOS）**

原生流畅的阅读体验，内置 DoH / ECH 直连与本地优选线路，并集成服务器探针、NodeSeek 邮箱、VPS 剩余价值计算器与多账号工具。在支持的网络环境下，**不配置代理也能尝试直连 NodeSeek**。

[下载 Android / iOS](https://github.com/weishiair/nodyssey/releases/latest) · [项目介绍页](https://weishiair.github.io/nodyssey/) · [功能与更新](CHANGELOG.md) · [反馈问题](https://github.com/weishiair/nodyssey/issues) · [Telegram 交流群](https://t.me/+JGCIMJmPrj0wZGVh)

[![Release](https://img.shields.io/github/v/release/weishiair/nodyssey?label=Release&color=1b6ef3)](https://github.com/weishiair/nodyssey/releases)
[![Downloads](https://img.shields.io/github/downloads/weishiair/nodyssey/total?label=Downloads&color=1b6ef3)](https://github.com/weishiair/nodyssey/releases)
[![CI](https://img.shields.io/github/actions/workflow/status/weishiair/nodyssey/ci.yml?branch=main&label=CI&logo=githubactions)](https://github.com/weishiair/nodyssey/actions/workflows/ci.yml)
[![License](https://img.shields.io/github/license/weishiair/nodyssey?label=License)](LICENSE)

</div>

> 本项目（**Nodyssey Air**）是基于 [Nodyssey](https://github.com/5151561/nodyssey) 的非官方开源衍生分支，与官方原版 Nodyssey 及 NodeSeek 站方均无隶属关系。保留原项目署名，并遵循 GPL-3.0 许可证。

## 界面预览

### Android

| 首页列表 · 纯白玻璃 | 帖子详情 · 浅色 | 首页列表 · 中性深色 | 帖子详情 · 深色玻璃 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/readme/feed-light.png" alt="Android 纯白液态玻璃首页列表" width="210" /> | <img src="docs/screenshots/readme/thread-light.png" alt="Android 浅色帖子详情与连续阅读" width="210" /> | <img src="docs/screenshots/readme/feed-dark.png" alt="Android 中性深色液态玻璃首页列表" width="210" /> | <img src="docs/screenshots/readme/thread-dark.png" alt="Android 深色帖子详情与悬浮控件" width="210" /> |

| 服务器探针 | NodeSeek 邮箱 | 个人主页与入口 | 主题与配色预设 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/readme/probe-light.png" alt="Android 服务器探针总览与节点状态" width="210" /> | <img src="docs/screenshots/readme/mail-light.png" alt="Android NodeSeek 邮箱收件箱与验证码复制" width="210" /> | <img src="docs/screenshots/readme/profile-light.png" alt="Android 个人主页与多账号、社区工具入口" width="210" /> | <img src="docs/screenshots/readme/theme-dark.png" alt="Android 深色模式与多套配色预设" width="210" /> |

### iOS

| 首页列表 · 原生液态玻璃 | 帖子详情 · 深色玻璃 | 服务器探针 · 浅色 | 原生 UIKit 设置 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/readme/ios/feed-light.png" alt="iOS 首页列表与系统原生液态玻璃底栏" width="210" /> | <img src="docs/screenshots/readme/ios/thread-dark.png" alt="iOS 深色帖子详情与原生液态玻璃控件" width="210" /> | <img src="docs/screenshots/readme/ios/probe-light.png" alt="iOS 服务器探针总览与节点状态" width="210" /> | <img src="docs/screenshots/readme/ios/settings-light.png" alt="iOS 原生 UIKit 分组设置页与 SF Symbols" width="210" /> |

<sub>以上界面预览均使用示例帖子、节点与账号数据渲染（Android 来自 Compose 渲染测试，iOS 来自 iPhone 模拟器原生渲染）；实际界面可能因设备、主题设置与系统版本而有所不同。更多双端浅/深色预览见 [项目介绍页](https://weishiair.github.io/nodyssey/)。</sub>

## 免代理直连与网络诊断

Nodyssey Air 双端内置加密 DNS（DoH）与 ECH 支持：DoH 通过加密连接解析域名，ECH 在服务端及客户端条件满足时保护 TLS 握手中的域名信息。配合内置的 **Weishiair DoH（ECH）** 与 **NodeSeek 本地优选线路**（自动对比日本与美西候选节点并记住当前网络下的更快线路），可以在部分网络中尝试不配代理直连 NodeSeek。

**开始使用：**

1. 打开 **设置 → 加密 DNS**（网络一栏），启用加密 DNS。
2. 选择 **Weishiair DoH（ECH）** 并保存；首次启用时为默认预设，已有配置会完整保留。
3. 如要尝试直连，在 **设置 → 代理** 中确认未启用论坛代理；遇到连接异常可打开 **网络自检** 对比原生与内置网页出口 IP、查看或复制脱敏失败诊断。

> **连接能力取决于网络环境。** DoH/ECH 不是 VPN，也不保证所有网络都能直连；目标 IP 不可达等问题仍可能导致连接失败。检测到系统 VPN 或启用应用内代理时，请求会按代理链路优先；登录 WebView 与原生请求的网络栈独立（Android 登录与人机验证支持复用已保存的 App 内代理，含带认证的 HTTP / SOCKS5）。
>
> Android 8–16 使用内置 Conscrypt 实现 ECH，Android 17 及以上使用系统实现；iOS 通过独立的 Rust 原生网络库支持 DoH / ECH 与本地优选线路。详见 [分支网络说明](docs/ech-fork.md) 与 [iOS 网络实现](docs/ios-doh-ech.md)。

## 流畅的阅读与视觉质感

- **原生渲染与长帖性能**：帖子、热评前置、投票、NodeQuality 与终端原貌测评报告（等宽对齐、支持缩放与全屏）及矢量 SVG 均原生绘制；复用阅读索引并按需加载正文图片，长帖跳楼、只看楼主与刷新更跟手。
- **连续阅读与互动增强**：上下翻页无缝接续回复、楼层胶囊直跳、跨页「只看楼主」、引用块回跳原楼层并高亮；支持单条评论同时回复多楼层、楼主付费置顶评论，以及回复作者等级与注册天数按需开关。
- **液态玻璃与丰富外观**：默认纯白与中性深色方案，附清爽蓝、薄荷绿、暖米色、柔雾紫、动态取色与墨水屏模式；支持液态玻璃（Android 实时背景采样与连续曲率胶囊 / iOS 26+ 系统液态玻璃）、标准/紧凑界面密度、轻卡片/通栏/原版三种回复样式、底部栏样式与高度调节，以及已读帖子整块染色。
- **手感与看图细节**：Android 支持屏幕刷新率调节（60–165Hz）、三档滚动阻尼与共享元素转场独立开关；支持超长图高清缩放、全屏看图长按菜单、上传动态 WebP 保留动画，以及六种图床支持。

## 围绕 NodeSeek 的实用工具

- **服务器探针**：支持接入 **Komari**、**极简探针**、**CF-Server-Monitor**（Android 支持手动 Turnstile 验证）与 **Lite** 面板（支持公开、账号密码 + 两步验证及 API Key）。提供多面板并发刷新、仪表卡片 / 紧凑列表切换、三网多线路实时延迟与丢包迷你趋势线，以及可拖动查值的多线路对比历史曲线。
- **NodeSeek 邮箱（seek.li）**：支持 API Key 与网页登录态双模式、全部邮箱汇总与切换、搜索、未读筛选、星标、文件夹与标签同步；支持 HTML 邮件排版与附件保存、验证码自动识别一键复制、别名管理、写信与草稿恢复，以及前后台新邮件提醒。
- **多账号与双端自动签到**：支持保存并无感热切换多个账号，隔离登录态、草稿与浏览历史；每个账号可独立配置 Android / iOS 后台自动签到。Android 还支持 **NodeSeek / DeepFlood** 免重启切换。
- **社区工具箱**：内置 **VPS 剩余价值计算器**（多币种参考汇率、溢折价计算与分享卡片）、**抽奖助手**（开奖提醒、中奖查询与记录管理）、**NodeImage 图床一键授权**、星辰/鸡腿购买邀请码，以及轻气泡私信与防诈提醒。

## iOS 原生体验与大屏适配

- **深度原生化 iOS**：设置、通知、表单、导航栏、标签栏、弹窗、菜单与底部面板全面采用系统原生控件与 SF Symbols（iOS 26+ 使用系统液态玻璃，iOS 16–18 使用对应系统磨砂样式）；支持动图与 Fluent 3D 立体表情动态播放、离线看图与仅 Wi-Fi 策略、剪贴板帖子链接识别，以及应用内 IPA 更新提醒。
- **iPad 与宽屏平板**：横屏支持「双栏 / 整页」布局切换与挤压式分栏过渡，列表、私信与帖子详情并排阅读并在旋转后保留状态；兼容 Android 折叠屏铰链避让。

<sub>部分功能受系统能力影响存在平台差异，请以应用内实际界面为准。</sub>

## 下载与安装

前往 [GitHub Releases](https://github.com/weishiair/nodyssey/releases/latest) 下载最新正式版：

| 平台 | 文件 | 安装说明 |
| --- | --- | --- |
| Android 8.0+ | `nodyssey-v版本号.apk` | 包名 `io.github.nodyssey.debug`，可与官方版共存；使用本分支既有签名，可直接覆盖升级并保留数据。 |
| iOS 16.0+ | `nodyssey-v版本号.ipa` | **未签名**，需使用自己的签名方式安装；应用内支持检查新版本更新提醒。 |
| 开发排障 | `mapping-v版本号.txt` | Android 崩溃堆栈反混淆对照表，普通用户无需下载。 |

应用内更新仅跟随本分支（`weishiair.github.io/nodyssey/`），不会替换为上游版本。历史版本与完整变更记录见 [Releases](https://github.com/weishiair/nodyssey/releases) 与 [CHANGELOG.md](CHANGELOG.md)。

## 构建与参与

Android 构建需要 JDK 21 和 Android SDK 37.1：

```bash
./gradlew :app:assembleDebug
```

模块划分与架构见 [docs/architecture.md](docs/architecture.md) 与 [docs/README.md](docs/README.md)；iOS 构建流程见 [docs/ios-build.md](docs/ios-build.md)。

- 使用中遇到问题？请在 [Issues](https://github.com/weishiair/nodyssey/issues/new/choose) 反馈，附上版本号、设备信息与脱敏诊断；**切勿公开密码、Cookie、API Key 等敏感信息**。
- 欢迎加入 [Telegram 交流群](https://t.me/+JGCIMJmPrj0wZGVh) 交流体验与获取测试动态。
- 提交代码前请阅读 [CONTRIBUTING.md](CONTRIBUTING.md)。
- 也可以访问项目的 [介绍页](https://weishiair.github.io/nodyssey/)。

## 致谢与许可证

- [5151561/nodyssey](https://github.com/5151561/nodyssey)（GPL-3.0）：本分支基于原项目开发。
- [tyrad/nodeseek](https://github.com/tyrad/nodeseek)（MIT）：iOS 客户端和站点结构的参考。
- [mrzhiin/seekmate](https://github.com/mrzhiin/seekmate)（MIT）：部分 JSON 端点的发现来源。
- [Woodll / Nodeseek Pro](https://greasyfork.org/zh-CN/scripts/567109-nodeseek-pro)（GPL-3.0）：作者等级与注册天数标签、等级渐变配色的参考。
- [eddielee214/nodyssey-wa](https://github.com/eddielee214/nodyssey-wa)：iPad 展示与部分 iOS 修复思路参考。
- [edge-smart-doh](https://github.com/1molchuan/edge-smart-doh)：内置 DoH 服务的基础。

本项目遵循 [GPL-3.0](LICENSE) 许可证，感谢上游作者、所有贡献者与参与测试的社区朋友。
