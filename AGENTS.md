# Repository Guidelines

## Workflow at a glance

The rules a change is most often wrong about, kept here because agents load this file truncated.
The sections they point at — Branching & Commit Workflow, Merge gate, Android packaging
preferences — have the detail.

1. **Every change reaches `dev` through its own pull request** from a `<type>/<slug>` branch cut
   from `origin/dev`. There is no local integration branch: do not merge feature branches into a
   local `dev`, or into a dated batch branch such as `feature/dev-2026-12-05`, to sync later. A local
   `dev`, if there is one, only ever fast-forwards to `origin/dev`.
2. **The user reviews a finished change on its branch before anything leaves the machine.** Hand it
   over locally — the diff, what was verified, and a `devRelease` build on the phone when it is
   visible — and wait; do not merge it into a local `dev` meanwhile. Once the user approves the
   branch, push it and open the pull request: that approval is the go-ahead to merge on green CI
   (Merge gate). Changes CI asks for afterwards are shown to the user again before merging.
3. **Iterating on a phone uses the development identity**: `./gradlew :app:installDevRelease` (or
   `installDebug`) installs `io.github.nodyssey.dev` beside the real app. It takes no version.
4. **A test version is a build handed to somebody else.** Cut `test/<versionName>` from `origin/dev`,
   commit only the `gradle.properties` bump, and push the `v<versionName>` tag; `release.yml` signs
   and publishes the prerelease. Every test build has a tag, and none is built from uncommitted or
   unpushed code.
5. **Before the release pull request (`dev` → `main`) merges**, the Apple checks pass on `dev`:
   `gh workflow run ios-test.yml --repo weishiair/nodyssey --ref dev -f platform=ios -f checks_only=true`.
   The tag comes after the merge.
6. Never push to `dev` or `main` directly, never force-push or rewrite a pushed branch, and never
   commit APKs, IPAs, keystores or credentials.

## Project Structure & Module Organization

Two application shells over four libraries, plus two modules that exist only to exercise the others:

| Module | What it is | Kotlin targets |
| --- | --- | --- |
| `:app` | The Android shell: `MainActivity`, the dependency graph (`DefaultAppContainer`), WorkManager workers, notifications, image pickers, Coil setup — the parts that name a platform rather than a screen | Android |
| `:iosapp` | The iOS shell — what `:app` is for Android, on the other platform: entry point, `IosAppContainer`, `BGTaskScheduler`, plus the Xcode project that links it | iOS |
| `:ui` | Every screen, ViewModel and the navigation graph (`io.github.nodyssey.ui`, plus `Navigation.kt` and the entry files beside it), and the app's ~1,150 strings as Compose resources | Android, JVM, iOS |
| `:shared` | The business core below the screens: domain model, site parsers, network layer, Room schema, repositories — see below | Android, JVM, iOS, macOS |
| `:designsys` | The Compose theme and components that carry no NodeSeek knowledge (`io.github.plaza.designsys`) | Android, JVM, iOS |
| `:richtext` | The `RichNode` tree, the Markdown reader that produces one, and the ANSI decoder — four files with no dependency beyond kotlinx-serialization, split out so `:designsys` can render posts without resolving SQLite and Paging | Android, JVM, iOS, macOS |
| `:gallery` | `:designsys` in a desktop window (`./gradlew :gallery:run`); CI composes it headlessly via `jvmTest` | JVM |
| `:smoke` | A `com.android.test` module that installs `:app`'s R8-minified build on the CI emulator and checks it starts — the only place the optimized build is ever executed | Android |

`:app` is thin on purpose: production Kotlin under `app/src/main/java/io/github/nodyssey/` is the Activity, `di/`, `platform/` (the Android shells behind `:shared`'s interfaces), `notifications/`, and a `data/` of platform shells (WorkManager wiring, the filesystem, Coil's caches, DNS/proxy testers) plus the image-host protocol layer. The screens moved to `:ui` in step D1; the site's URL vocabulary, its CSS selectors, its parsers, the domain model, the network layer, the Room schema and every repository moved to `:shared` in steps A5–A7 — all under their original package names.

This repository briefly held a second application, a multi-instance client for the bbs1org forum software. It now lives in [Plaza](https://github.com/5151561/plaza) with a **copy** of `:designsys` and of `:core` as it then was, rather than a dependency on the ones here — the sharing was one-directional and stable, and a publish-and-bump cycle would have cost more than the occasional manual port. Nothing you change in the library modules reaches that app. If a fix matters to both, apply it on both sides by hand.

The dependency arrows run one way only: the shells depend on `:ui`, `:ui` on `:designsys` and `:shared` (both `api`), `:designsys` and `:shared` each on `:richtext` — and `:designsys` can see neither `:shared` nor any shell, which is what keeps site-specific types out of it by compilation rather than by review. `:designsys` and `:richtext` hold what is not specific to any one forum; anything site-specific belongs in the module that knows the site:

- `:designsys` (`designsys/src/commonMain/kotlin/io/github/plaza/designsys/`) — a Kotlin Multiplatform module since step B3, building for Android, the desktop JVM and both iOS targets. Its Compose dependencies are `org.jetbrains.compose` rather than androidx, which changes the build file and not the source: the package names are androidx's either way, and on Android those coordinates resolve to the androidx artifacts. The platform-named files are in `androidMain`, the JVM ones (`java.net` exception classification, `java.text.BreakIterator`) in `jvmCommonMain`, and its strings are Compose resources in `commonMain/composeResources` — not `res/values`, so nothing in `:app` can override them.

  It holds the Compose theme (`PlazaTheme`, `MaterialExpressiveTheme` underneath), the shared components, the Markdown editor, the emoji panel and `richtext/` — the post *renderer*, drawing the tree the `:richtext` module defines. Components take their copy and their colours as parameters: `StatusView` is told what the state says, `TonalTag` and `BadgeChip` are told which tone to wear, `EmojiPanel` is handed its groups and a slot that fetches a sticker, and `RichContent` is handed slots for the two nodes it cannot draw alone — a live poll, and whatever a particular forum does with a code block. In this app that wrapper is `PostRichContent`, and every screen goes through it.
- `:ui` (`ui/src/commonMain/kotlin/io/github/nodyssey/`) — the screens, one package per area under `ui/`, each pairing a `*Route`/`*Screen` with its ViewModel; the navigation keys, `MainNavigation` and the per-region entry files (`TabEntries.kt`, `SettingsEntries.kt`, `AccountEntries.kt`, `SpaceEntries.kt`, `ToolsEntries.kt`, `ThreadEntries.kt`, `SessionEntries.kt`, sharing one `StackEntryScope` per tab stack); and `NodysseyRoot`, the whole of what a platform shell calls. A screen talks to a repository interface off `AppContainer` and never to the storage or transport underneath it — `:shared` cannot help exposing those on its api face, so the rule is machine-checked by `UiImportBoundaryTest` in this module's `androidHostTest` (as is the "no new hard-coded Chinese literals" ratchet, `HardcodedChineseLiteralTest`).
- `:shared` (`shared/src/`) — the business core, and since step A5 the whole non-visual half of the app below the repositories: the domain model (`io.github.nodyssey.model`), the site's URL vocabulary and its parsers (`io.github.nodyssey.core`, written against Ksoup rather than jsoup), the Room schema and every DAO (`io.github.nodyssey.data.local`), the repositories themselves (`io.github.nodyssey.data`), and `io.github.plaza.core` — clocks and dispatchers, HTTP against a scraped forum, the cookie store the sign-in browser and the HTTP client share, and the update check. The rich-text tree and the ANSI decoder moved on to `:richtext` in step D1, re-exported here as `api` because `PostContent` holds a `RichNode`. **The `@SerialName` on every `RichNode` is stored inside cached rows; moving those types between packages is safe, renaming a discriminator is not** (`PostDetailCacheTest.every node discriminator still decodes` is the guard). Everything a particular site knows about itself reaches it as a `SiteConfig` value, never as an import; `NodeSeekSite.CONFIG` is the one this app passes.

  **Nothing in `commonMain` may know it is on Android.** The network layer is the shape that rule forces: `HttpTransport` — one call, one answer, no platform types — is `commonMain` along with `SiteHtmlClient` and `NodeSeekJsonClient` written against it, `OkHttpTransport` is `androidMain`, and `NSUrlSessionTransport` is `appleMain`. Four source sets carry the platform halves: `androidMain` (OkHttp, `CookieManager`, `WebSettings`, `PackageManager`), `jvmCommonMain` (what Android and the desktop JVM answer identically — `java.time`, `System.currentTimeMillis`, `Dispatchers.IO`), `appleMain` (`NSURLSession`, `NSHTTPCookieStorage`, and the Application Support paths the database and the settings files are opened at) and `jvmMain`. The Room processor runs for every target — see the `dependencies` block at the end of `shared/build.gradle.kts`, which has to come *after* `kotlin { }` because that is when those configuration names exist. It builds for Android, the desktop JVM, `iosArm64`, `iosSimulatorArm64` and `macosArm64`; the Apple targets only build on a Mac, so `./gradlew :shared:macosArm64Test` is a local gate that CI's Linux jobs cannot run — the release workflow's macOS job runs it once per tag. See `docs/kmp-migration-plan.md`.

  There used to be a third library module, `:core`, holding the Android network shell. Step A5 moved it in here and deleted it — the package names (`io.github.plaza.core.*`) did not change, so neither did any import site.

  Four things stayed behind on purpose, each an interface here and an implementation up in `:app`: the cache store, the offline file store, `OfflineImageSource` and `AppUpdateRepository`. What they have in common is bytes — a picture, an APK, a directory — and `HttpTransport` hands back decoded text. `imagehost/` is the one whole package that did not come down: six upload protocols whose progress ring needs a callback while the request is still in flight, which is a change to a contract every other caller shares.

`:gallery` (`gallery/src/jvmMain/kotlin/`) is not part of that boundary and not part of the app: it is `:designsys` in a desktop window and nothing else. `./gradlew :gallery:run` opens it; `:gallery:jvmTest` composes the same content headlessly, which is what CI runs. It exists so that "the design system draws with no Android under it" fails the build rather than waiting for somebody to remember to check. Nothing ships it and nothing depends on it.

Shared Android configuration lives in `build-logic/` as five convention plugins (`plaza.android.application`, `plaza.android.library`, `plaza.android.compose`, `plaza.kmp.library`, `plaza.dependency-locking`); a module's own build file should carry only what genuinely differs. **Which targets a KMP module declares is not one of those things** — it is a decision about that module, so `iosArm64()` / `macosArm64()` are in `shared/build.gradle.kts` and `jvm()` is in `designsys/build.gradle.kts`. Both modules declare their own `jvmCommon` source set the same way, through `applyDefaultHierarchyTemplate`'s custom-hierarchy overload — never `dependsOn` by hand, which switches the default template off for the whole module and takes `androidHostTest`, `jvmTest` and `appleMain` with it. Android `res/` resources exist only in `:app` now; the KMP modules keep their strings and drawables as Compose resources in `commonMain/composeResources`. JVM and Robolectric tests mirror production packages under `src/test/java`; the KMP modules use `src/commonTest/kotlin` instead, plus `src/androidHostTest/kotlin` for the tests that need a JVM class or an Android manifest on purpose. Captured HTML lives in `shared/src/commonTest/resources/fixtures` — read as generated Kotlin constants by the common tests, and as ordinary resources by the `:app` tests, which take that directory as a resource root. Instrumented tests belong in `app/src/androidTest` (debug variant); the R8 smoke against the minified variant lives in `:smoke`, whose `src/main` *is* its tests, the way a Macrobenchmark module's is. Room schemas are versioned in each module's `schemas/` — only `:shared` has one, since the `@Database` class moved there in step A6. `:app` still runs `NodeSeekDatabaseMigrationTest`, and its debug assets point at that directory rather than holding a copy; architecture and design context lives in `docs/`.

## Languages and Resources

The app ships three languages — 简体中文, 繁體中文 and English — and the Simplified strings are the
originals. They live in the unqualified directory of each module, which makes them the fallback for
every language there is no bundle for, and they are the only copy carrying comments: a translation
file says what a string *is* in that language and nothing about why it exists.

Three resource systems are involved and each keeps its own copy of the same three languages:
`ui/src/commonMain/composeResources/values{,-en,-zh-rTW}` (1,384 strings, the screens),
`designsys/src/commonMain/composeResources/values{,-en,-zh-rTW}` (44, the shared components) and
`app/src/main/res/values{,-en,-zh-rTW}` (17, the launcher label, the launcher shortcuts and what
the notification worker posts). A key present only in the unqualified file is not a gap — it falls back, which is right for a
format string that is only punctuation and for a proper noun.

**Traditional Chinese is keyed by region — `values-zh-rTW` — and not by the script that names it.**
Compose Resources prefers a `zh` item carrying no region over the unqualified default for *every*
Chinese environment, so a `values-b+zh+Hant` bundle would be handed to Simplified readers on any
platform that reports no script. That failure is the wrong language rather than a fallback; keyed by
region, the same gap resolves to the default, which is Simplified. The other half of that trade is
`isTraditionalChineseTag` in `:shared`, which is what turns a `zh-Hant-HK` device into the `zh-TW`
this bundle answers to. Both halves go the day Compose Resources can alias one bundle to several
qualifiers.

设置 › 外观 › 语言 stores an `AppLanguage` in the settings SSOT, and `NodysseyRoot` puts it into
force through two calls that answer two different questions. `ProvideAppLanguage` is the screen:
Compose Resources resolves a bundle through `LocalComposeEnvironment`, which is `internal`, so the
Android actual reaches it sideways by providing a `Configuration` carrying the new locale — that
invalidates the default environment, which has to read the configuration to report a theme
qualifier, and it re-reads the process locale on the way back. The result is a recomposition rather
than an `Activity.recreate()`: no black frame, and the scroll position and back stack survive.
`AppLanguageRecompositionTest` is what pins that, because it rests on somebody else's implementation
detail and a compile error would never catch its going away. iOS and the desktop JVM have no such
lever, take effect at the next launch, and say so on the settings screen through
`appLanguageAppliesOnRestart`.

`ApplyAppLanguage` is the other half and covers only what the platform draws on the app's behalf:
the notification channel names and bodies `:app` posts out of `res/values-…`, what a WebView
reports, `Accept-Language`, number formats. It is hand-rolled over `LocaleList.setDefault` and a
`SharedPreferences` mirror rather than `LocaleManager`, and `AndroidAppLanguage` states at length
why — API 33, an AppCompat backport this app cannot use, and `SYSTEM` needing to be narrowed to a
bundle the app actually ships. Note that `LocaleManager` would buy nothing on screen even after a
`minSdk` bump: the platform applies a per-app language by handing the activity a configuration
change, and it is `ProvideAppLanguage` that turns one of those into new strings.

Every Robolectric suite that reads a string pins the process locale to Simplified Chinese, because
Compose Resources resolves against `Locale.current` — the *process* default, which Robolectric never
sets — so without the pin the language of a test run would be the language of the machine running it.
That is `RobolectricApp.beforeTest` in `:ui` and `:app`, and `DesignsysTestApp` in `:designsys`.

## Build, Test, and Development Commands

The project requires JDK 21 and Android SDK 37. Use the checked-in Gradle wrapper:

- `./gradlew :app:assembleDebug` builds the debug APK.
- `./gradlew :app:installDebug` and `./gradlew :app:installDevRelease` put a development build on a connected phone as `io.github.nodyssey.dev` ("Nodyssey Dev"): beside the installed fork build rather than over it, with data of its own. `devRelease` is the release build — R8, resource shrinking, the two phone ABIs, not debuggable — signed with the debug key; use it whenever feel or performance is the question, which `debug` cannot answer. The two share a key, replace each other in place, and neither takes a version bump.
- `./gradlew testDebugUnitTest testAndroidHostTest jvmTest` runs JVM, Robolectric, Room, Paging, and Compose tests. Unqualified on purpose — `:app:testDebugUnitTest` compiles the library modules but runs none of their tests. The second name is the KMP modules': they have no build types, so `testDebugUnitTest` does not exist there and their tests would be silently skipped. The third is a different platform rather than another name for the same one — it runs the common tests again on the desktop JVM, and it is what executes `:gallery`.
- `./gradlew :gallery:run` opens the design system in a desktop window. Not a gate; it is how a change to `:designsys` gets looked at without an emulator.
- `./gradlew :ui:testAndroidHostTest -PrenderUi --tests '*XxxScreenRenderTest'` renders a screen to `ui/build/outputs/renders/*.png` for a pull request to carry. Off by default — the render classes skip themselves — and nothing is committed; see `ui/src/androidHostTest/kotlin/io/github/nodyssey/render/ScreenRender.kt`.
- `./gradlew :shared:macosArm64Test` runs the same common tests on Kotlin/Native. Mac only — the everyday CI jobs run on Linux and never execute it, so it stays a local gate; the release workflow's macOS job runs it once per tag as a backstop. It is what catches common code that only the JVM accepts. It needs a full Xcode rather than the Command Line Tools: if `xcode-select -p` answers `/Library/Developer/CommandLineTools`, the link step fails inside `CurrentXcode.xcrun`, and the fix is to prefix the command with `DEVELOPER_DIR=` pointing at whichever Xcode is installed — not to change `xcode-select` globally. Do not hardcode `/Applications/Xcode.app`: a `DEVELOPER_DIR` naming a path that does not exist overrides a working default and produces the same failure it was meant to avoid.
- UIKit tests need a booted simulator: `device=$(bash .github/scripts/boot-ios-test-simulator.sh)` then `./gradlew :designsys:iosSimulatorArm64Test :ui:iosSimulatorArm64Test "-Pnodyssey.iosTestDevice=$device"`. Kotlin's standalone mode omits system services such as the pasteboard server. Shut down the test device with `xcrun simctl shutdown "$device"` before optimized app linking; CI does this even after a failed test.
- `./gradlew :app:lintDebug` runs Android lint with warnings treated as errors. `checkDependencies` is on, so this one invocation also covers the libraries the app depends on.
- `./gradlew spotlessCheck` verifies formatting; `./gradlew spotlessApply` fixes it.
- `./gradlew resolveAndLockAll --write-locks` refreshes every module's `gradle.lockfile` after dependency changes. Commit all of them.

Before submitting, run the same gates as `.github/workflows/ci.yml`. After builds, run `./gradlew --stop` so Gradle daemons do not remain in memory.

### Android packaging preferences

- A request to build an APK means the optimized **Release** APK: R8 and resource shrinking on,
  `arm64-v8a` + `armeabi-v7a`, no LeakCanary. The expected size is about 10–12 MB; do not substitute
  an all-ABI Debug APK unless explicitly requested.
- The next `versionCode` is one above the highest any tag has used. The tags are the record, because
  every build that leaves the machine has one; this prints the highest:

  ```bash
  git fetch --tags origin
  for t in $(git tag -l 'v*'); do git show "$t:gradle.properties" 2>/dev/null; done | sed -n 's/^nodyssey\.versionCode=//p' | sort -n | tail -1
  ```

  At stable `1.4.1` that is 216. The untagged local test builds from before this rule used codes up
  to 215, all below it. Subsequent tests increment both `-test.N` and Android `versionCode`; never
  reuse an older code.
- Keep the version in `gradle.properties`, name the artifact `nodyssey-v<versionName>.apk`, and
  publish test tags as GitHub prereleases. Legacy `-dev.N` tags remain supported.
- The fork's normal install identity is `io.github.nodyssey.debug`, selected with
  `-Pnodyssey.echRelease=true`, and its existing signing key. Do not silently replace either with
  a temporary package ID or another certificate. If the matching key is unavailable, explain that
  limitation; an unsigned APK is not an installable deliverable.
- Iterating on your own phone is what `devRelease` is for, not a test version. A `-test.N` build is
  one handed to somebody else, so it is the only kind that takes a new `versionCode`, a tag and a
  prerelease.
- On the configured Windows machine, keep the signing files outside the checkout under
  `%USERPROFILE%\.nodyssey\signing`. The four signing variables are saved in the Windows user's
  environment. If an already running terminal or agent has not inherited them, dot-source
  `$env:USERPROFILE\.nodyssey\signing\load-signing.ps1` before invoking Gradle. Never print passwords.
- The published signing certificate's SHA-256 is
  `71218866231eae5bf61a1192b2df0180d6d65d55e6aa08f0e52176dbcad197f8`.
  Compare fingerprints rather than the certificate's `Android Debug` display name.
- Before delivery, inspect the APK's version, application ID, ABIs, non-debuggable flag, signature
  and actual size. See `docs/ech-fork.md` for the build command.

## Dependencies & Official APIs

`gradle/libs.versions.toml` is the single source of truth for every version, and it is kept current
on purpose: AGP 9.4.1 / Kotlin 2.4.20 / Compose BOM 2026.09.00 / Material 3 1.5.0-alpha29 /
Compose Multiplatform 1.13.0-alpha01 (Material 3 and the adaptive libraries are separate version lines,
1.13.0-alpha01 and 1.3.0-rc01) / Navigation 3 / OkHttp 5 / Coil 3 / Room 2.8 / Paging 3.5 /
coroutines 1.11 / kotlinx-datetime 0.8 / Ksoup 0.2, on JDK 21, compileSdk 37, minSdk 26, targetSdk 36. Never inline a version in a build
file, and run `./gradlew resolveAndLockAll --write-locks` after any dependency change. The SDK levels
and the JDK now live in the `build-logic` convention plugins rather than in a module's build file.

**Every module names Compose as `org.jetbrains.compose`, `:app` included** (step B4). The package
names are androidx's either way, so no source file cares; on Android each of those coordinates is an
empty pointer aar that depends on the androidx artifact of the same name. Which androidx version it
asks for is the pointer's choice, and for material3, the adaptive libraries and material-icons it is
older than this catalog — the `constraints` block at the end of `app/build.gradle.kts` is what holds
those three forward, so read it before changing any of the four version lines above. The androidx
Compose BOM is no longer on `implementation` anywhere: it versions `ui-test-junit4`,
`ui-test-manifest` and `ui-tooling`, and nothing else. Those three are the exception to the rule
above, and what they have in common is an AndroidManifest — the one thing a multiplatform artifact
cannot carry, and in `ui-tooling`'s case one that declares a class it does not ship.

Before writing code against any of these libraries, find out what the **pinned** version actually
offers — read its release notes or the resolved sources, do not code from memory of an older
release. Recalled API shapes go stale faster than this catalog does. Prefer the newest supported
API the pinned version provides over the older one that still compiles, and delete the workarounds a
version bump makes obsolete instead of leaving them beside the new API.

Implement each feature with the method the official component already provides; do not route around
it with a hand-rolled equivalent. In practice:

- Theming and motion come from `MaterialExpressiveTheme` with `MotionScheme.expressive()` inside
  `:designsys`'s `theme/Theme.kt` (`PlazaTheme` is the entry). Take animation specs from
  `MaterialTheme.motionScheme`; do not hand-write `tween`/`spring` at call sites.
- Use Material 3 components and their slot/parameter APIs rather than re-implementing a component
  out of `Box`/`Row`. Same rule for Navigation 3 back stacks, Paging 3 sources and mediators, Room
  queries and migrations, DataStore, WorkManager, and Coil loaders.
- Only hand-roll when the official API genuinely cannot express the requirement. When that happens,
  say so in a comment at the site: which API was tried, what it could not do, and the condition
  under which the workaround should be removed.

Material 3 stays on a 1.5 alpha because that is where these APIs are public, and Compose
Multiplatform is on an alpha with it — the `composeMultiplatform` comment in the catalog says why.
Treat every bump of those as behavioural: run the full UI, lint, and release gates before trusting it.

## Coding Style & Naming Conventions

Use four-space indentation, LF endings, UTF-8, and trailing commas in multiline Kotlin. Spotless with ktlint is authoritative; rule overrides are in the root `build.gradle.kts`. Name classes and Composables in `PascalCase`, functions and properties in `camelCase`, and tests as readable backtick sentences. Preserve the repository’s UDF flow: Repository → ViewModel → immutable `UiState` → Compose. Keep CSS selectors centralized in `:shared`'s `core/html/Selectors.kt`, inject dispatchers and clocks, and never swallow coroutine cancellation.

## Testing Guidelines

Name test files `*Test.kt` and place them beside the corresponding package. Parser tests must use committed fixtures, never the live NodeSeek site. Add a regression test for a logic bug fix and update committed Room schemas whenever entities or migrations change. No numeric coverage target exists; changed behavior should have focused tests.

A test earns its place by failing on a realistic logic bug. Before writing one, name the bug in the production code it would catch; if the only change that can turn it red is a design change, it does not belong in this repository.

- **Do not test how something looks or reads**: dp sizes, bounds, colours, type, spacing, "stays whole at 2× text", screenshot goldens, the wording of a string, or that a label is displayed.
- **Do not test a pass-through**: a state field drawn behind a bare `if`, a click handed to a callback unchanged, a fake answering what it was told, a constant equal to itself, a setting written and read back through a store that does nothing to it.
- **Do test what breaks for a user**: parsers against fixtures; algorithms (paging, merging, version comparison, URL building, signing); state machines (optimistic update and rollback, error classification and the recovery it offers); scroll and page restoration; persistence and migrations; sign-out cleanup; and UI branches with a consequence — a signed-out reader sent to sign in, a confirmation before spending.
- **An assertion must be able to fail.** Check that the fixture does not make the branch under test come out the same either way, and that the assertion is narrower than "not empty" or "some error".
- **Tests written to drive an implementation are scaffolding.** Delete them before the change is delivered unless they also clear the bar above.
- **"Covered elsewhere" is a claim to check.** Before deleting a test because another one covers it, confirm that the other test still exists and exercises the same branch.

## Branching & Commit Workflow

Branches are the unit of review: one feature per branch, one purpose per branch, and test snapshots
are disposable.

### Branch model

- `main` is the stable line. Only `dev` merges here, at release time; release tags are cut from it.
  Never put a test version bump on `main`.
- `dev` is the integration line for the next release. Feature and fix branches merge here, each
  through its own pull request, and test snapshots are cut from here. It exists on GitHub only: a
  local `dev` is a mirror that fast-forwards to `origin/dev` and is never merged into. Keep its
  `gradle.properties` at the latest stable version — the release preparation pull request moves it,
  and the test branch owns any test bump.
- Feature and fix branches use `<type>/<slug>`, with `type` one of `feature`, `fix`, `ios`,
  `android` or `docs` (for example `feature/original-thread-layout`). One feature per branch; do not
  mix an Android screen change and an iOS fix unless the user asked for a combined build. Legacy
  names such as `ios/port-wa-fixes` and `codex/terminal-reports` stay.
- Test snapshots use `test/<versionName>` (`test/1.3.5-test.5`) and exist to hand a build to
  somebody else; your own phone runs `devRelease` instead. Cut one from `origin/dev` **after** its
  features are merged — or from a combined commit the user explicitly asked for — and commit only
  `gradle.properties` (both `versionCode` and `versionName`). Tag that commit `v<versionName>` and
  push the tag: `release.yml` checks the tag against `gradle.properties`, signs with the release key
  and publishes the prerelease. Build one locally only when CI cannot, and then from the committed,
  tagged state. Never merge the test branch back, and never use it to integrate features; delete it
  after publishing if you like — the tag keeps it.
- Do not commit another branch's or another agent's uncommitted work. Run `git status` first; when
  the tree is mixed, stage explicit paths instead of `git add -A`.

### Commits

- One logical change per commit. Use the history's short imperative subject in Chinese or English
  (`修复正文图片排版`, `Add offline cache`); the body says why and lists what was verified.
- Keep version bumps and test-build preparation in their own commit, on the test branch — not with
  the feature.
- Before committing: run `spotlessCheck`, the focused tests for the touched module, and
  `git diff --check`. Report any known pre-existing failures instead of hiding them.
- Never commit build outputs, APKs, keystores, signing files, passwords, or credentials. See
  Security & Configuration.

### Push, merge and pull requests

- Push only when the user asks, when the task explicitly includes publishing, or to open the pull
  request for a branch the user has approved (Workflow at a glance, rule 2). Never force-push or
  rewrite a shared branch; never reset, rename or delete a branch without saying where its commits
  went.
- **Nothing reaches `dev` or `main` by a direct push** — not a one-line fix, not docs, not a CI
  tweak, not a change already tried on a real device. Every change lands as a merged pull request
  from a `<type>/<slug>` branch. `ci.yml` runs on pull requests, pushes to `main` and manual
  dispatch only, so a commit pushed straight to `dev` is checked by nothing: `c7cc18e2` went in
  that way, and the emulator crash it caused showed up later as a 30-minute `device-test` hang on
  an unrelated pull request.
- Feature and fix branches merge into `dev` through a pull request. `dev` merges into `main` through
  a separate release pull request, once the accumulated test builds are good. Test branches are
  snapshots and are not PR'd.
- Release flow: `feature/*` → `dev` → `test/A` → `test/B` (repeat) → `dev` → `main` → tag. A test
  build that finds a bug gets a `fix/*` branch into `dev`, then the next `test/N`; never patch the
  test branch and merge it back.
- Before the release pull request merges, dispatch the Apple checks on `dev` and wait for them to
  pass: `gh workflow run ios-test.yml --repo weishiair/nodyssey --ref dev -f platform=ios -f checks_only=true`
  runs `:shared:macosArm64Test`, the simulator tests and an iOS compile without building a package.
  Otherwise the tag's own `ios` job is the first thing to run them, after the Android release is
  already public: `v1.4.0` and `v1.4.1` were both published with that job failing.
- A pull request explains the problem and solution, links relevant issues, lists verification
  commands, and includes before/after screenshots for UI changes. Call out schema, dependency-lock,
  session, or scraping-selector changes explicitly.

### Merge gate

A pull request merges only when all of these hold:

1. `build` and `device-test` are green on the pull request's **current head**. A pass on an earlier
   head, a local run, or a sibling pull request does not count; after pushing to the branch, wait
   for the new run.
2. A cancelled or timed-out check is a failure until its log says otherwise. Rerun only when the log
   shows an infrastructure cause — a dependency download error (`MavenArtifactFetcher`,
   `Repository MavenRepo is disabled`), a runner that was never acquired, a system dialog such as
   "Quickstep isn't responding" covering the app — and say in the pull request which job was rerun
   and why. The same failure twice in a row is not infrastructure; reproduce it locally instead.
3. A check GitHub cannot run (the macOS iOS job when no runner is acquired) is replaced by the same
   Gradle tasks run on a Mac, with the commands and results pasted into the pull request, which also
   says that the GitHub job did not run.
4. If the base branch moved since CI ran and touched the same files or feature, merge the base into
   the branch (never rebase a pushed branch) and let CI run again. A long-lived integration branch
   such as `ios/native-experience` is refreshed from `dev` this way, through its own pull request,
   before its pull request into `dev`.
5. An agent merges only with the user's go-ahead for that pull request or batch, and says so before
   merging anything into `dev` or `main`.

Real-device testing complements CI; it never replaces it. When something on `dev` turns out broken,
the fix goes through a `fix/*` pull request like any other change; to check `dev` itself, dispatch
CI on it (`gh workflow run ci.yml --ref dev`).

## Security & Configuration

Never commit cookies, credentials, local SDK paths, or captured authenticated data. Keep requests conservative, share session state only through the existing WebView/OkHttp cookie bridge, and treat changes to allowed WebView domains as security-sensitive.
