# :benchmark — 性能测量与 Baseline Profile

这个模块从进程外驱动 `:app`，按需在设备上运行。录制 Profile 和测量滚动时，设备需能访问站点。首页没有帖子、详情未载入或列表无法向下滚动时，任务会失败，避免把空页面当成阅读结果。

## 重新生成 Baseline Profile

`app/src/main/baseline-prof.txt` 是提交进仓库的产物，记录冷启动到首页、滚动前几屏、再打开一个帖子往下读几屏这条路径上实际执行过的方法。装机时 `profileinstaller` 把它编译成 AOT，用户第一次冷启动就不再解释执行这条路径。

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
