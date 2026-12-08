# GitHub Actions iOS 测试包

手动运行 `.github/workflows/ios-test.yml` 的 **Build Android and iOS test apps**，选择测试分支，
将 `platform` 设为 `ios`。版本仍取自该测试分支的 `gradle.properties`。

排查 Apple 平台的测试失败时，可在 `platform = ios` 下启用 `checks_only`。该模式运行
Native 与 iOS 模拟器回归，并编译真机和模拟器的 iOS 外壳，跳过版本检查与安装包构建；因此可以先在修复分支验证，
通过后再创建带版本号的测试快照。

`v版本号-ios-test.N` 标签对应 iOS 专用测试快照，使用本工作流构建后将 IPA 附加到
GitHub prerelease。常规 Release 工作流的标签过滤器排除该命名空间。

`ios_runner` 默认是 `macos-15`，也可选 `macos-26`。GitHub 的 ARM runner 容量不足、
长时间排队时，可选 `macos-15-intel` 交叉编译同样的 iPhone / 模拟器 arm64 产物。
Intel 无法执行 `macosArm64Test`，该模式明确跳过此项并运行 `:shared:jvmTest`；
同时交叉编译 iOS 测试，并用锁定的 Kotlin/Native 编译器在 Intel 宿主执行仅依赖 Apple 框架的
`AppleSystemProxyTest`，验证 CFNetwork 的直接连接、代理排除和 PAC 解析。
该局部测试不能代替整个模块的 ARM Native 测试。常规 ARM runner 仍保留原生测试门禁。

## 底栏与构建 SDK

所有 iOS 版本都使用 UIKit 的 `UITabBarController` 标签栏，iOS 26 及以上即系统液态玻璃标签栏，
带系统的选中动效、拖动切换和触感。标签栏位置由系统决定，因此 iOS 不提供「底部栏位置」设置；
外壳在布局后量出标签栏高度，帖子阅读操作沿用同一条基线。Android 仍可选低、中、高三档。
运行系统版本和构建 SDK 都影响液态玻璃是否可用。

`1.3.5-ios-test.1` 的成功构建（Actions run `40686456366`）实际使用
`/Applications/Xcode_16.4.app`、`SDKROOT = iphoneos18.5`。`macos-15` 镜像虽安装了
Xcode 26.3，默认仍为 16.4，因此该包在 iOS 27 上仍采用旧设计。把底栏改成透明不会启用液态玻璃，
把所有系统的底栏改成不透明也无法恢复它。

已下载核对该次构建的 IPA：`DTXcode = 1640`、`DTSDKName = iphoneos18.5`，
可执行文件的 `LC_BUILD_VERSION` 同样记录 `sdk = 18.5.0`，并未设置 `UIDesignRequiresCompatibility`。

工作流通过 job 级 `DEVELOPER_DIR` 显式选择镜像中的 Xcode 26.3，让 Kotlin/Native、真机包
和模拟器包使用同一套工具链；开始构建前检查 iOS SDK 至少为 26。打包时再次检查真机包的
`DTSDKName` 和 Mach-O 的 SDK，模拟器脚本也检查最终二进制的 SDK，避免构建成功却退回旧设计。
产物中的 `build-info.txt` 记录 SDK，`binary-platform.txt` 保留二进制检查结果。

若镜像移除了固定的 Xcode，构建应直接失败。更新 `DEVELOPER_DIR` 前先核对 runner 的已安装
软件清单，不能回退到镜像默认版本。

## 玻璃主题：共用颜色，平台绘制材质

「毛玻璃质感」只在 Android 上可选；所有 iOS 都由 UIKit 绘制控件，材质由系统决定，
这个开关在 iOS 上隐藏并按"开"处理，柔化签名和控件间距随之统一。帖子页的等级徽章颜色
是单独的设置「等级徽章颜色：鲜艳 / 自然」，两端共用；没选过时沿用原来毛玻璃给出的效果，
升级后外观不变。iOS 不另存一份主题。
Android 的背景采样、模糊和折射只在 Compose 渲染器启用，iOS 不再运行这套离屏捕获。

材质与布局分开判断：`backdropGlass` 控制 Compose 采样、折射、描边和浮动导航，
`nativeControls` 选择 UIKit 控件（所有 iOS，墨水屏除外），`nativeGlassAvailable` 只决定这些控件
是否使用 iOS 26 的玻璃材质；`frostedGlass` 仍用于共用的柔化签名、控件排列和间距。
两端底部标签和帖子操作共用 58dp 高度带。三档位置从安全区向上留出 16dp、26dp 或 36dp，
楼层定位和回复按钮保持横排。列表尾部、翻页与发帖控件按当前档位为底部控件留出空间。
当前 Compose 的 UIKit interop 不传递父图层透明度，因此原生按钮只同步位移，
不叠加 Compose 淡入淡出；Android 保留位移与淡入淡出。

帖子列表绘制到 Home indicator 区域，安全区只计入悬浮操作行和列表尾部留白。
操作行的安全区留白包含在动画内容内，避免刚入场时按钮先露在屏幕底边。

iOS 26+ 的发帖、私信、下载、转账、楼层定位、回复和发布按钮使用 UIKit 的
`glassButtonConfiguration` / `prominentGlassButtonConfiguration`。翻页栏和消息提示使用
`UIGlassEffect`；帖子顶栏使用 `UINavigationBar`，更多操作使用原生 `UIMenu`，包括收藏待处理时禁用
和追踪选中状态。按钮随发布状态禁用、显示系统进度指示，并随应用明暗主题和字体设置更新。
回复表单、编辑区和阅读卡片保持实底，不在内容上叠玻璃。

底部标签栏使用未着色的系统玻璃，滚动时可以看见后方内容。帖子列表静止时从顶栏下方开始，
滚动时经过顶栏的 UIKit 磨砂背景，状态栏保留实底。可点击标题使用正文前景色、单行尾部省略。
邮箱等内容位于顶栏下方的页面，标题栏和状态栏共用页面底色，按钮继续使用系统玻璃。
翻页栏为 SF Symbols 指定字号，并使用带主题底色的
系统玻璃材质，避免图标过大、页码发蓝和背景文字干扰。

`UIKitView` 使用锁定的 Compose 版本提供的 `placedAsOverlay = true`，让原生玻璃采样下方的
Compose 画布；默认的挖孔方式会令材质后面没有内容。iOS 外壳管理各标签的原生导航栈和切换。
低于 iOS 26 时仍是同一批 UIKit 控件，换用该系统自己的样式：常规与强调按钮为系统灰色或填充胶囊，悬浮在滚动内容之上的非强调按钮与翻页栏、提示条同样叠加 `systemMaterial` 模糊材质，帖子顶栏为带分隔线的磨砂导航栏，标签栏两种滚动状态都用系统默认磨砂背景，
副标题用两行标题视图代替 iOS 26 的 `UINavigationItem.subtitle`。启用墨水屏时回到 Compose 实色控件。
最低 iOS 版本仍为 16。

`UICornerConfiguration`、`UIGlassEffect` 和玻璃按钮配置仅在 `:designsys` 的
`PlazaNativeGlass.h` 中通过 Objective-C `@available(iOS 26.0, *)` 调用。Kotlin 只接收旧系统已有的
`UIVisualEffect`、`UIButtonConfiguration` 和 `UIView` 类型。不能在 Kotlin 中直接引用这些新类再加
版本判断：Kotlin/Native 会生成强链接，iOS 17 等旧系统在加载程序时就会因缺少符号而退出，
尚未执行登录或读取玻璃开关。

GitHub 与 Codemagic 的真机、模拟器打包流程运行 `check-ios-weak-imports.py`，检查最终 Mach-O
中这两个新类及其元类的引用；强链接会让构建失败。`ios-weak-imports.txt` 记录检查结果。

已有的模拟器门禁同时运行 `:designsys:iosSimulatorArm64Test` 与 `:ui:iosSimulatorArm64Test`。
前者回归复用原生按钮后仍调用旧账号动作、发布中又执行一次排队点击的问题，后者继续检查导航。
`:designsys` 的 UIKit cinterop 与完整 iOS 外壳的 Apple 网络 cinterop 均需要 Xcode SDK，
因此 iOS 编译、链接和运行检查需要在 Mac 上执行。

## 真机验收

- iOS 26 / 27 开启毛玻璃：三个主标签显示悬浮玻璃胶囊和选中态。滚动时检查背景折射与文字对比。
- iOS 26 及以上分别核对三档底部栏位置的首页标签和帖子操作是否对齐，切换毛玻璃和旋转后再次确认。
- iOS 26 以下检查固定标签栏、帖子操作和主题设置。
- iOS 17：未登录且玻璃关闭时冷启动；随后登录、开启玻璃并强制退出重启，均应进入应用并使用普通控件。
- 开启玻璃主题，滚动首页和帖子：发帖、翻页、楼层定位和回复按钮后面应有真实滚动内容；翻页栏图标大小协调，页码清楚。
- 滚动帖子时应能看出顶栏后的背景变化，标题和按钮保持清晰。长标题保持单行省略，点击仍能跳到主帖。
- 打开回复编辑器、翻页弹窗和确认对话框，确认底层原生按钮不会越过遮罩显示或接收触控；关闭后恢复。
- 顶栏更多菜单的打开原帖、收藏、刷新、复制链接、分享和追踪应保留原行为；收藏待处理时不能重复操作。
- 发布中连续点击不能重复提交；发布失败后按钮恢复。提示条的撤销、关闭和自动超时保持有效。
- 切换浅色、深色、字体大小和跟随系统后，切换标签并进入帖子再返回，确认文字、材质和显隐正常。
- 使用 VoiceOver 检查图标按钮名称、完整页码、通知播报和撤销操作；开启系统减少透明度、减少动态效果后仍应清楚可用。
- 关闭玻璃主题或开启墨水屏，确认新按钮回到普通样式；徽章、签名颜色与 Android 同一主题对齐。

Windows 上可检查配置、脚本和共享代码；Swift 编译和以上视觉验收需要 macOS / iOS。

## 正式版

`dev` 通过发布 PR 合入 `main` 后，推送 `v版本号` 标签触发 `release.yml`。
Android 签名包发布后，iOS job 使用同一标签编译并附加未签名 IPA。
正式版使用 `macos-15` ARM Mac 与 Xcode 26.3，运行 Kotlin/Native 和 iOS 模拟器回归后再打包。
工作流核对宿主确为 arm64；正式版不能选择 Intel，也不会跳过原生运行测试。手动重跑时可通过
`ios_runner` 选择 `macos-26` ARM Mac。

发布前可在准备分支运行 `ios-test.yml`，选择 `platform = ios`、`checks_only = false`。
该工作流同时接受稳定版本号，先完成原生测试、Release 真机 IPA 和模拟器包验证，将产物保存在
Actions artifacts 中，不创建 GitHub Release。稳定版本的预检同样要求 ARM Mac。

`1.3.10-test.12` 的 ARM Release 链接在 5 GB 堆中耗尽内存，因此打包前停止测试 daemon，
用单 worker、5 GB 堆和 Serial GC 启动独立构建。6 GB 的预检仍在优化链接中运行了 64 分钟，随后主动停止。
`:iosapp` 的 Release framework 通过 Kotlin/Native 的 `-Xdisable-phases` 暂时跳过
`RemoveRedundantCallsToStaticInitializersPhase`，保留初始化调用，其余 Release 优化继续执行。
这可能增加初始化检查的运行开销；待上游约束该分析在完整应用调用图中的内存占用后移除。关闭 Gradle 构建缓存后仍复现 Swift 库路径错配，说明它来自已发布原生依赖的链接参数。
`:ui` 与 `:iosapp` 通过 Kotlin/Native 的 `linkerOpts` 补充 `DEVELOPER_DIR` 中所选 Xcode 的
Swift compatibility 搜索路径，覆盖真机和模拟器。依赖修复绝对路径后可移除此兼容配置。
IPA 旁同时提供 SHA-256 和 `ios-build-v版本号.txt`，记录版本、SDK 与源提交。

推送版本标签会发布安装包和更新清单。需要向 Telegram 频道发送公告和安装包时，
手动运行 Release 工作流并勾选 `notify_telegram`；该选项默认关闭。

官方依据：

- Apple：<https://developer.apple.com/documentation/technologyoverviews/adopting-liquid-glass>
- Actions runner：<https://github.com/actions/runner-images/blob/main/images/macos/macos-15-arm64-Readme.md>
