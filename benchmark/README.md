# :benchmark — 性能测量与 Baseline Profile

这个模块从进程外驱动 `:app`，按需在设备上运行。录制 Profile 和测量滚动时，设备需能访问站点。首页没有帖子、详情未载入或列表无法向下滚动时，任务会失败，避免把空页面当成阅读结果。

## 重新生成 Baseline Profile

`app/src/main/baseline-prof.txt` 记录冷启动、浏览首页、阅读帖子和返回首页时执行过的方法。构建开启 R8 的变体（`release`、`devRelease` 和 `minified`）时，`EmbedArtProfile` 从同一变体的 Dex Metadata 中提取 Android 12 格式的 `primary.prof`，在签名前写入 `assets/art-profile/baseline.prof`。支持读取内嵌配置的 ART 可以在单 APK 安装时预编译这些方法。AAB 也会多带一份约 20 KB 的配置。原有的 `assets/dexopt` 配置仍供 `ProfileInstaller` 在启动后提交给系统，等待后台编译。

建议用未安装过该应用的模拟器验证，避免旧编译状态影响结果。用 `adb install -r app/build/outputs/apk/devRelease/app-devRelease.apk` 单独安装开发包，在首次启动前运行 `adb shell dumpsys package io.github.nodyssey.dev`。在 `Dexopt state` 中查看主 APK 的 `status=speed-profile` 和 `reason=install`。若为 `verify`，系统尚未按配置预编译，不支持内嵌配置的旧版 ART 也会出现此结果。若为 `install-dm`，安装时使用了单独的 `.dm` 文件。

启动路径的形状变了（启动旅程多了屏、换了分页库）才需要重录，小改动不用——profile 是提示清单，略旧的清单仍然覆盖绝大多数正确的方法。重录步骤：

1. 起一个 API 33+ 的模拟器（无 root 的 shell 从 33 才被允许读取其他进程的 profile）。
2. 对 **nonMinified** 变体生成——对 R8 构建生成会录到那一次构建的混淆名，提交了也对不上任何未来的构建；提交的 profile 必须说源码名，构建时由当次的 R8 自己翻译：
   ```bash
   ./gradlew :benchmark:connectedNonMinifiedAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=io.github.nodyssey.benchmark.StartupProfileGenerator
   ```
3. 把 `benchmark/build/outputs/connected_android_test_additional_output/` 下拉回的 `*-baseline-prof.txt` **合并**进 `app/src/main/baseline-prof.txt`，不要直接覆盖：`bash benchmark/merge-baseline-profile.sh <拉回的文件>`。一次录制只覆盖一种环境（例如默认预设主题走不到自定义主题色的配色代码），覆盖会丢掉这次没录到、但真实设备会走的规则，即使录制本身成功退出。合并后 review diff 再提交。

## 冷启动与滚动基准

```bash
./gradlew :benchmark:connectedMinifiedAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=io.github.nodyssey.benchmark.StartupBenchmark
```

冷启动在同一台设备上比较无 Profile（纯 JIT）与使用已提交 Profile 的耗时差。`scrollFeedWithBaselineProfile` 和 `scrollThreadWithBaselineProfile` 分别测首页与帖子详情，每项运行 3 次。启动、进入帖子和等待内容载入均在计时前完成；每轮最多向下滑动 3 次，再向上滑动 1 次。

在模块 build 输出的 JSON 中查看 `FrameTimingMetric` 的 `frameDurationCpuMs` 分位数，用 `*.perfetto-trace` 定位慢帧。比较两次结果时使用同一设备、布局和相近的帖子内容。
