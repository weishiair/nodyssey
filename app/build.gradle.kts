import java.util.Properties
import java.util.zip.ZipFile

plugins {
    id("plaza.android.application")
    id("plaza.android.compose")
    alias(libs.plugins.kotlin.serialization)
}

/*
 * Release signing, supplied by the environment.
 *
 * The keystore is not in the repository and neither is its password, so a clone without them still
 * builds: with nothing set, `assembleRelease` produces the unsigned APK it always did and signing
 * stays a manual apksigner step. `.github/workflows/release.yml` is what fills these in — it decodes
 * the keystore from a secret into a file on the runner and points this at it.
 *
 * Read through `providers` rather than `System.getenv` so the configuration cache records them as
 * inputs instead of baking today's values into a cache entry that outlives them.
 */
val keystoreFile = providers.environmentVariable("NODYSSEY_KEYSTORE_FILE").orNull?.let(::File)?.takeIf { it.isFile }
val keystorePassword = providers.environmentVariable("NODYSSEY_KEYSTORE_PASSWORD").orNull
val keystoreKeyAlias = providers.environmentVariable("NODYSSEY_KEY_ALIAS").orNull
val keystoreKeyPassword = providers.environmentVariable("NODYSSEY_KEY_PASSWORD").orNull
val hasReleaseSigning =
    keystoreFile != null && keystorePassword != null && keystoreKeyAlias != null && keystoreKeyPassword != null

// Opt-in personal distribution: retain the test app's ID so a release APK can replace it in place.
// The build type remains release, so debug-only tools such as LeakCanary are not packaged.
val echRelease = providers.gradleProperty("nodyssey.echRelease").orNull == "true"

/*
 * The identity both development builds install under, `debug` and `devRelease` alike: a package of
 * its own, so iterating on a phone never replaces the copy that is actually used there, or runs a
 * migration against its database. The two are signed with different keys, and Android refuses to
 * replace an APK with one whose signature differs; a separate id is what lets them coexist.
 *
 * `.debug` would be the obvious suffix and is taken — `echRelease` above ships the fork under it, so
 * a debug build there collided with the very install it was meant to sit beside. Safe to suffix
 * because nothing pins the package name: the manifest authorities are `${applicationId}`,
 * `buildConfig` is off, AGP derives the instrumentation test id from this value, and the static
 * shortcuts are generated per variant (`GenerateShortcuts` below). The launcher label that tells the
 * two apart on the home screen is in `src/devIdentity/res`.
 */
val devApplicationIdSuffix = ".dev"

/*
 * Writes one variant's `res/xml/shortcuts.xml` from `src/main/res/xml/shortcuts.xml`, with
 * `${applicationId}` replaced by that variant's applicationId. The generated directory takes
 * precedence over `src/main/res`, whose copy stays a resource so that lint still sees the icons and
 * labels the shortcuts name.
 *
 * A static shortcut's `targetPackage` has to be a literal — manifest placeholders do not reach
 * resource files — and the app installs under three ids: `io.github.nodyssey`, the fork's
 * `io.github.nodyssey.debug` (`echRelease`) and the development `.dev`. Hand-kept copies per build type
 * covered only the build types, and `echRelease` is a property, so every published fork build shipped
 * shortcuts naming a package that was not its own: the launcher answered that the app is not
 * installed, or opened the official one where it sat beside it. Taking the id from AGP per variant
 * means no build can name another package, and a template that writes one literally fails the build.
 */
abstract class GenerateShortcuts : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val template: RegularFileProperty

    @get:Input
    abstract val applicationId: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val placeholder = "\${applicationId}"
        val text = template.get().asFile.readText()
        val packages = Regex("""android:targetPackage="([^"]*)"""").findAll(text).map { it.groupValues[1] }.toList()
        check(packages.isNotEmpty() && packages.all { it == placeholder }) {
            "Every android:targetPackage in ${template.get().asFile} must be $placeholder, found $packages"
        }
        val output = outputDirectory.get().asFile.resolve("xml/shortcuts.xml")
        output.parentFile.mkdirs()
        output.writeText(text.replace(placeholder, applicationId.get()))
    }
}

// Local JVM tests need the desktop JNI binary, not the Android AAR's copy of the same classes.
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    exclude(group = "org.conscrypt", module = "conscrypt-android")
}

android {
    namespace = "io.github.nodyssey"
    defaultConfig {
        applicationId = "io.github.nodyssey"
        // Select the JUnit 4 runner explicitly on every supported Android version.
        // The ECH workflow also rejects successful invocations that discover zero tests.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Declared in `gradle.properties`; see the note there for why not here. Read through
        // `providers` so the configuration cache records the property as an input.
        versionCode = providers.gradleProperty("nodyssey.versionCode").get().toInt()
        versionName = providers.gradleProperty("nodyssey.versionName").get()
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = keystoreFile
                storePassword = keystorePassword
                keyAlias = keystoreKeyAlias
                keyPassword = keystoreKeyPassword
                // Stated rather than inherited, so the shipped APK carries the same schemes as every
                // version before it: minSdk 26 has no use for v1 JAR signing, v2 and v3 are what the
                // v1.0.0 and v1.0.1 downloads verify with.
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = devApplicationIdSuffix
        }

        release {
            // Null without the environment above, which leaves the release APK unsigned — the state
            // this project shipped 1.0.0 and 1.0.1 from. Assigned here rather than in
            // `plaza.android.application` because the config it names is declared just above, which
            // is after the convention plugin has already run.
            signingConfig = signingConfigs.findByName("release")
            if (echRelease) {
                applicationIdSuffix = ".debug"
                isDebuggable = false
            }

            /*
             * The two ABIs a phone can actually be. Everything else in this file ships on every
             * architecture; this build type does not, because since `libavif` arrived the native
             * libraries are the largest thing in the APK and three quarters of them are dead weight
             * on any given device.
             *
             * Measured on v1.2.18-dev.4: `libavif_android.so` is 1.74 MB for x86_64, 1.08 MB for
             * x86, 0.83 MB for arm64-v8a and 0.63 MB for armeabi-v7a, and AGP packages `.so` files
             * STORED, so each one costs its full size in the download. Dropping the two x86 slices
             * takes the release APK from 8.35 MB to 5.51 MB without removing a single feature: no
             * phone this app installs on is x86, and the only x86_64 target in the project is the CI
             * emulator.
             *
             * Which is why this is on `release` and not in `plaza.android.application`. The emulator
             * gates run the `minified` and `nonMinified` build types, and those are created with
             * `initWith(release)` inside that convention plugin — before this block runs, so they
             * copy the ABI-complete configuration and keep installing on x86_64. Moving these three
             * lines into the plugin's own `release { }` would silently take x86_64 away from
             * `:smoke` and `:benchmark` and leave nothing to install.
             */
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
        }

        /*
         * The release build under the development identity, for what a debug build cannot show on a
         * phone: scrolling, animation and recomposition only feel like the shipped app with R8,
         * resource shrinking and a non-debuggable runtime, and `debug` has none of them and carries
         * LeakCanary besides.
         *
         * Created here rather than beside `minified` in `plaza.android.application` so `initWith`
         * copies this module's `release`, ABI filters included. Debug-signed, so it needs no keystore
         * and replaces a `debug` install in place; profileable, so Studio's profiler can attach.
         */
        create("devRelease") {
            initWith(getByName("release"))
            applicationIdSuffix = devApplicationIdSuffix
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            isProfileable = true
        }
    }

    listOf("debug", "devRelease").forEach {
        sourceSets[it].res.directories.add(file("src/devIdentity/res").path)
    }

    // Room's schema JSON moved to `:shared` with the `@Database` class in step A6, and
    // `NodeSeekDatabaseMigrationTest` stayed here — it is a test about the file on an installed
    // Android device, and Robolectric plus Room's Android `MigrationTestHelper` are what read it.
    // The helper looks the schemas up through the debug `AssetManager`, so this points at the
    // directory rather than keeping a second copy of it, for the same reason as the line below.
    sourceSets["debug"].assets.directories.add(project(":shared").projectDir.resolve("schemas").path)
    // The captured pages moved to `:shared` with the parsers that read them, and a handful of tests
    // left here — the challenge detector, two repositories, the reply composer — still read the same
    // captures. Pointed at rather than copied: two copies of a 100KB capture drift, and the one that
    // drifts is whichever the failing test is not reading.
    sourceSets["test"].resources.directories.add(project(":shared").projectDir.resolve("src/commonTest/resources").path)

    // The repository test doubles, for the same reason and by the same means — see the note in
    // `ui/build.gradle.kts`, which points at the same directory. What is left here that needs them
    // is the handful of tests whose subject is an Android shell: the offline file store, the image
    // cache, the six image-host clients.
    sourceSets["test"].kotlin.directories.add(
        project(":shared").projectDir.resolve("src/androidHostTest/kotlin/io/github/nodyssey/data/doubles").path,
    )
}

// AGP packages the backportable profile in assets/dexopt. ART also looks for a
// native profile in assets/art-profile when installing a standalone APK.
@CacheableTask
abstract class EmbedArtProfile : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val profileOutputs: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun embed() {
        val index = checkNotNull(profileOutputs.asFileTree.singleOrNull { it.name == "dex-metadata-map.properties" }) {
            "Expected one dex-metadata-map.properties from ${name.replaceFirst("embed", "compile")}"
        }
        val profiles = Properties()
        index.inputStream().use { profiles.load(it) }
        // API 31 is the first mapping for ART's 015 format. Older mappings use a different layout.
        val relativePath = checkNotNull(profiles.getProperty("31")) {
            "Missing API 31 in $index. Available keys: ${profiles.stringPropertyNames()}"
        }
        val metadata = index.resolveSibling(relativePath)
        val profile = ZipFile(metadata).use { zip ->
            val entry = checkNotNull(zip.getEntry("primary.prof")) { "Missing primary.prof in $metadata" }
            zip.getInputStream(entry).use { it.readBytes() }
        }
        val header = "pro\u0000015\u0000".encodeToByteArray()
        check(profile.size > header.size && profile.copyOf(header.size).contentEquals(header)) {
            "Expected an ART 015 profile in $metadata"
        }
        val output = outputDirectory.file("art-profile/baseline.prof").get().asFile
        output.parentFile.mkdirs()
        output.writeBytes(profile)
    }
}

androidComponents {
    onVariants { variant ->
        val generateShortcuts =
            tasks.register<GenerateShortcuts>("generate${variant.name.replaceFirstChar(Char::uppercaseChar)}Shortcuts") {
                template.set(layout.projectDirectory.file("src/main/res/xml/shortcuts.xml"))
                applicationId.set(variant.applicationId)
            }
        variant.sources.res?.addGeneratedSourceDirectory(generateShortcuts, GenerateShortcuts::outputDirectory)

        if (variant.isMinifyEnabled) {
            val name = variant.name.replaceFirstChar(Char::uppercaseChar)
            // AGP exposes no public dex metadata artifact. Drop this task lookup once
            // AGP packages the native profile or publishes its metadata through Artifacts.
            val compiledProfile = tasks.named { it == "compile${name}ArtProfile" }
            val embed = tasks.register<EmbedArtProfile>("embed${name}ArtProfile") {
                profileOutputs.from(compiledProfile)
            }
            variant.sources.assets?.addGeneratedSourceDirectory(embed, EmbedArtProfile::outputDirectory)
        }
    }
}

dependencies {
    // The screens. Everything under `io.github.nodyssey.ui` lives here since step D1, and so do the
    // 1,056 strings and the five preset avatars they draw — as Compose Resources rather than
    // `app/src/main/res`, which is why this module's `R` now holds only what the *platform* reads.
    implementation(project(":ui"))

    // The Compose theme and the components that carry no NodeSeek knowledge. The dependency only
    // goes this way: `:designsys` cannot see this module, which is what keeps site-specific types out
    // of it by compilation rather than by review.
    implementation(project(":designsys"))

    // The business core: the domain model, the parsers, and — since step A5 — the network layer
    // this app talks to nodeseek.com through. `HtmlSource`, `JsonApi` and `HttpTransport` are
    // `commonMain`; the `OkHttpClient` assembled below and the `OkHttpTransport` it is wrapped in are
    // that module's `androidMain`. What it needs to know about nodeseek.com reaches it as
    // `NodeSeekSite.CONFIG`, never as an import.
    implementation(project(":shared"))

    // The androidx Compose BOM, and it no longer governs what ships: everything below that used to
    // take its version from here is named as `org.jetbrains.compose` now, and the androidx artifacts
    // underneath those come with versions of their own. What is left for it are the two test
    // artifacts that are still androidx because they have no multiplatform counterpart, so it is
    // applied to the configurations those are declared on and nowhere else.
    val composeBom = platform(libs.androidx.compose.bom)
    debugImplementation(composeBom)
    androidTestImplementation(composeBom)

    // What compiles `src/main/baseline-prof.txt` on devices that never see Play: a sideloaded
    // install gets no cloud profile, so without this the committed profile would only help the
    // benchmark that measures it. See `:benchmark` for how the file is produced.
    implementation(libs.androidx.profileinstaller)

    // Core Android dependencies
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.core)

    // Arch Components
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // Compose, as `org.jetbrains.compose` — the swap `:designsys` made in B3, arriving here in B4.
    // The package names are androidx's either way, so not one import in this module changes; what
    // changes is that no module in the repository still asks for Compose by an Android-only
    // coordinate, which was the precondition for `ui/` moving into `commonMain` in step D1.
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    // NavigationSuiteScaffold: the bar becomes a rail once the window is wide enough, which
    // targetSdk 36 makes unavoidable — large screens can no longer be told to stay phone-shaped.
    implementation(libs.compose.material3.adaptive.navigation.suite)
    implementation(libs.compose.material.icons.core)
    // Tooling, and the one Compose line that stayed androidx. `org.jetbrains.compose.ui:ui-tooling`
    // is the same empty pointer as the rest, except that its aar also carries an AndroidManifest
    // declaring `org.jetbrains.androidx.compose.ui.tooling.PreviewActivity` — a class that ships in
    // none of its artifacts. Swapping this line put an `exported` activity into the merged debug
    // manifest naming a class not present in any dex (checked by grepping the built APK). Nothing
    // launches it, but it buys nothing either: the classes come from androidx underneath either way.
    debugImplementation(libs.androidx.compose.ui.tooling)
    // Instrumented tests
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    // Installs itself through a ContentProvider; no code names it. Debug-only by construction —
    // `debugImplementation` keeps it off every release classpath, which the lockfile can prove.
    debugImplementation(libs.leakcanary)

    // Local tests: jUnit and coroutines.
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    // Robolectric runs the Room, Paging and Compose tests on the JVM, so CI needs no emulator.
    // `ui-test-manifest` is already a debugImplementation above, which is what these need.
    testImplementation(composeBom)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.paging.testing)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    // `TestListenableWorkerBuilder`, which is how the worker tests run `doWork` against fakes
    // without a WorkManager instance behind them.
    testImplementation(libs.androidx.work.testing)

    // Instrumented tests: jUnit rules and runners
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)

    // Navigation
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    // The list-detail scene strategy, on the multiplatform coordinate for the same reason as the
    // Compose block above. Navigation 3 itself stays androidx, and step D1 confirmed it can:
    // `navigation3-runtime` publishes a real desktop variant. `navigation3-ui` does not — it is
    // android plus a jvm *stub* — so `:ui` takes the `org.jetbrains.androidx.navigation3` mirror for
    // that half, which the adaptive line below was already dragging in.
    implementation(libs.compose.material3.adaptive.navigation3)

    // Networking: OkHttp shares its cookie jar with the WebView used for login.
    implementation(libs.okhttp)
    // 加密 DNS: the `Dns` implementation behind `AppDns`. See `core/net/AppDns.kt`.
    implementation(libs.okhttp.dnsoverhttps)
    implementation(libs.okhttp.brotli)
    // Standalone ECH for Android 8–16; Android 17 retains its native TLS implementation.
    implementation(libs.conscrypt.android)
    testImplementation(libs.conscrypt.openjdk)
    testImplementation(libs.okhttp.tls)

    implementation(libs.kotlinx.serialization.json)

    // Settings SSOT
    implementation(libs.androidx.datastore.preferences)

    // Background notification polling: the site has no push, so a periodic worker checks unread.
    implementation(libs.androidx.work.runtime)

    // Paging drives the list straight off the database via a RemoteMediator. Room, the entities and
    // the DAOs are `:shared` since step A6, and `paging-common` arrives with them; these two are the
    // Android half — the `PagingDataAdapter` machinery and the Compose collector.
    implementation(libs.androidx.paging.runtime)
    implementation(libs.androidx.paging.compose)

    // Custom Tabs: forum posts are full of outbound links, and handing each one to the system
    // browser puts a task switch between the reader and the thread they were in.
    implementation(libs.androidx.browser)

    // Images: avatars, inline stickers and post attachments.
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.network.cache.control)
    // The site's generated default avatars are SVG served from a `.png` path.
    implementation(libs.coil.svg)
    implementation(libs.androidsvg)
    /*
     * AVIF in software, for the phones whose own decoder cannot do it.
     *
     * Android decodes AVIF from 12 (API 31) — where the device ships an AV1 decoder, which a run of
     * Huawei models does not, so every AVIF in a thread is a broken image on them. This is
     * AOMediaCodec's own libavif build: BSD-2, no transitive dependency, and its own consumer
     * ProGuard rules for the JNI bindings. It costs 0.6–1.8MB of native code per ABI — the release
     * APK is universal and carries all four, an install off the bundle carries one — which is why
     * `AvifImageDecoder` only ever reaches for it after the platform has been seen to fail.
     */
    implementation(libs.libavif.android)

    // Keep the Android icons at their final release (the multiplatform artifact requests
    // 1.7.6). Adaptive has a separate release line from Compose UI and Material 3.
    constraints {
        implementation(libs.androidx.material3.adaptive.navigation3)
        implementation(libs.androidx.compose.material.icons.core)
    }
}
