import java.io.StringReader
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// public-transport-enabler (GPL-3.0) comes from JitPack, which builds it from GitHub. Should that
// fail, set nextstop.pte=false in gradle.properties: the app then builds without the library and
// shows that source as "not included in this build".
val withPte = providers.gradleProperty("nextstop.pte").orNull?.toBoolean() ?: true

// Keys built into the app, from secrets.properties in the project root (gitignored; see
// secrets.properties.example and docs/keys.md). A missing file or key gives an empty string:
// the app then works with the keys the user enters. Read through a provider so the
// configuration cache notices a changed file.
val secrets = Properties().apply {
    providers.fileContents(rootProject.layout.projectDirectory.file("secrets.properties"))
        .asText.orNull?.let { load(StringReader(it)) }
}

/**
 * A secret as a Java string literal for a BuildConfig field: from secrets.properties, else from
 * the Gradle property nextstop.<key> (e.g. nextstop.vbbAccessId; only ever in the user's own
 * ~/.gradle/gradle.properties or on the command line, never in the project's gradle.properties,
 * which is committed), else from the environment variable NEXTSTOP_<KEY_IN_SNAKE_CASE> (for CI,
 * e.g. NEXTSTOP_VBB_ACCESS_ID), else [fallback].
 */
fun secretField(key: String, fallback: String = ""): String {
    val env = "NEXTSTOP_" + key.replace(Regex("([a-z])([A-Z])"), "\$1_\$2").uppercase()
    val value = secrets.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
        ?: providers.gradleProperty("nextstop.$key").orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: providers.environmentVariable(env).orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: fallback
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}

// The system of the official VBB API a build asks unless vbbBaseUrl (secrets.properties) or
// nextstop.vbbBaseUrl says otherwise: the demo system, for development. The production system
// (https://vbb.hafas.cloud/api/fahrinfo/latest) is for an access id the VBB has enabled for it.
val vbbTestUrl = "https://vbb.demo.hafas.cloud/api/fahrinfo/latest"

// True only when a release build may carry the VBB access id (see buildTypes.release); never for a build that is published.
val vbbIdInRelease = providers.gradleProperty("nextstop.vbbIdInRelease").orNull?.trim() == "true"

// Station packs (docs/regions.md). nextstop.regionPacksUrl: the one address the downloadable
// packs and their manifest.json lie under (https, e.g. a release of the GitHub repository);
// empty, the default: the app asks no host and shows downloads as not available.
// nextstop.bundledRegions: the regions whose packs go into the APK, as ids separated by commas
// ("berlin,brandenburg"), "all" (the default: Berlin and every pack under
// src/main/assets/osm-regions, as before) or "none" (every region is a download; see
// docs/regions.md). Berlin's files (osm-berlin.json, its walks and ways, osm-change-positions.ndjson)
// lie at the top of the assets and go in only where "berlin" is among the regions.
val regionPacksUrl = providers.gradleProperty("nextstop.regionPacksUrl").orNull?.trim() ?: ""
val bundledRegions = providers.gradleProperty("nextstop.bundledRegions").orNull?.trim()?.takeIf { it.isNotEmpty() } ?: "all"

/**
 * The asset patterns that leave the packs of the regions not in [bundled] out of the APK: every
 * file of a pack ends in "-<region>.json" or "-<region>.ndjson", and Berlin's boarding positions
 * are "osm-change-positions.ndjson". The first entries are the patterns the Android Gradle
 * Plugin uses when none are set.
 */
fun unbundledAssetPatterns(bundled: String): List<String> {
    if (bundled == "all") return emptyList()
    val keep = if (bundled == "none") emptySet() else bundled.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    val all = (file("src/main/assets/osm-regions").list() ?: emptyArray())
        .filter { it.startsWith("osm-") && it.endsWith(".json") && !it.startsWith("osm-change-positions-") }
        .map { it.removePrefix("osm-").removeSuffix(".json") } + "berlin"
    val unknown = keep - all.toSet()
    require(unknown.isEmpty()) { "nextstop.bundledRegions names regions without a pack in src/main/assets/osm-regions: $unknown" }
    val defaults = listOf("!.svn", "!.git", "!.ds_store", "!*.scc", ".*", "<dir>_*", "!CVS", "!thumbs.db", "!picasa.ini", "!*~")
    val berlin = if ("berlin" in keep) emptyList() else listOf("!osm-change-positions.ndjson")
    return defaults + all.filter { it !in keep }.sorted().flatMap { listOf("!*-$it.json", "!*-$it.ndjson") } + berlin
}

android {
    namespace = "io.github.jnbp.nextstop"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "io.github.jnbp.nextstop"
        minSdk = 31
        targetSdk = 37
        versionCode = 9
        versionName = "0.4.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Built-in keys (see BuiltInKeys.kt); a key entered in the settings wins over them.
        buildConfigField("String", "ACCESSIBILITY_CLOUD_TOKEN", secretField("accessibilityCloudToken"))
        buildConfigField("String", "VBB_ACCESS_ID", secretField("vbbAccessId"))
        buildConfigField("String", "VBB_BASE_URL", secretField("vbbBaseUrl", vbbTestUrl))
        buildConfigField("String", "FASTA_CLIENT_ID", secretField("fastaClientId"))
        buildConfigField("String", "FASTA_API_KEY", secretField("fastaApiKey"))
        // Where the downloadable station packs lie; see above.
        buildConfigField("String", "REGION_PACKS_BASE_URL", "\"" + regionPacksUrl.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
    }

    // The packs of regions left out of the APK (nextstop.bundledRegions); nothing changes for "all".
    unbundledAssetPatterns(bundledRegions).takeIf { it.isNotEmpty() }?.let { patterns ->
        androidResources {
            ignoreAssetsPatterns.addAll(patterns)
        }
    }

    // rv145: two builds of the phone app from the same code (docs/play-release.md, docs/github-release.md):
    // "play", the bundle for Google Play, which updates through Play's In-App Updates (src/play);
    // "github", the APK attached to each GitHub release, without any library of Google Play,
    // which looks for a newer release itself once a day (src/github). Same applicationId and the
    // same versionCode for both: an install of one is replaced only by the same flavour (the
    // signing keys differ, see docs/github-release.md). "play" is the default variant (playDebug).
    flavorDimensions += "store"
    productFlavors {
        create("play") {
            dimension = "store"
            isDefault = true
        }
        create("github") {
            dimension = "store"
        }
    }

    buildTypes {
        release {
            // The VBB asks that an access id never ships in app code handed to others (docs/keys.md):
            // the release build, and "staging" made from it, leave the id out unless it is asked
            // for on purpose with -Pnextstop.vbbIdInRelease=true (the owner's own device only).
            if (!vbbIdInRelease) buildConfigField("String", "VBB_ACCESS_ID", "\"\"")
            // No R8 for now: optimising only some packages (packageScope) moved Kotlin classes
            // into the obfuscated namespace while our own subclasses stayed outside, so the
            // release build crashed at start with IllegalAccessError (kotlin.collections /
            // kotlin.text). Turn it back on only together with a run of the staging variant.
            optimization {
                enable = false
            }
        }
        // The release build (same optimisation) signed with the debug key, to run and test it
        // from Android Studio before a bundle goes to Play: pick "staging" in Build Variants.
        create("staging") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // The source over public-transport-enabler, or its stand-in without the library (see below).
    sourceSets {
        getByName("main") {
            // With AGP 9's built-in Kotlin, Kotlin files are compiled from the kotlin source
            // directories: both are set so the folder is picked up either way.
            val pteDir = if (withPte) "src/pte/java" else "src/nopte/java"
            java.srcDir(pteDir)
            kotlin.srcDir(pteDir)
        }
        // rv115: the pairs of the selection check and how a run picks them (SelectionPool.kt):
        // searched by the walkthrough (androidTest), the picking checked by the unit tests (test).
        for (set in listOf("test", "androidTest")) {
            getByName(set) {
                java.srcDir("src/selectionPlan/java")
                kotlin.srcDir("src/selectionPlan/java")
            }
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.maplibre.android)
    // One OkHttp for MapLibre (asks for 4.12) and public-transport-enabler (asks for 5.4): see
    // the okhttp entry in libs.versions.toml.
    implementation(platform(libs.okhttp.bom))
    // Its own client for MapLibre, which counts the downloads of the map (see ui/MapNetwork.kt).
    implementation(libs.okhttp)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.metrics.performance)
    implementation(libs.play.services.wearable)
    implementation(libs.androidx.wear.remote.interactions)
    implementation(libs.kotlinx.coroutines.play.services)
    // rv145: Google Play In-App Updates, only in the Play build; the GitHub build has none of it.
    "playImplementation"(libs.play.app.update.ktx)
    // rv172: app-update brings an androidx.fragment older than 1.3 along, too old for the Activity Result API
    // that PlayUpdateChecker uses (registerForActivityResult needs fragment 1.3+; lint vital stops
    // the Play bundle otherwise, InvalidFragmentVersionForActivityResult). The same version as the watch.
    "playImplementation"(libs.androidx.fragment)
    // Berlin data through Öffi's library (GPL-3.0, see README), unless nextstop.pte=false.
    // Android has org.json and kxml2 itself: the copies the library asks for would clash with them.
    if (withPte) {
        implementation(libs.public.transport.enabler) {
            exclude(group = "org.json", module = "json")
            exclude(group = "net.sf.kxml", module = "kxml2")
        }
    }
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// The UI walkthrough (docs/ui-walkthrough.md): "./gradlew :app:uiWalkthrough" runs it on the
// connected device or emulator and gathers its screenshots and report in app/build/ui-walkthrough.
// The test writes them into the folder the plugin names (additionalTestOutputDir); the plugin
// copies that folder from the device into build/outputs after the run, one folder per device.
val uiWalkthroughAsked = gradle.startParameter.taskNames.any { it.substringAfterLast(':') == "uiWalkthrough" }
// rv98: the part of build/ui-walkthrough a run fills and empties: the walkthrough its files at the
// top, the selection check (-Pnextstop.walkthrough=selection) its folder "selection". Never the other.
val uiWalkthroughSelection = providers.gradleProperty("nextstop.walkthrough").orNull == "selection"
// rv145: the flavour the walkthrough runs on: "play" (the default) or, with
// "-Pnextstop.walkthrough.store=github", the GitHub build (its switch "Nach Updates suchen").
val uiWalkthroughStore = providers.gradleProperty("nextstop.walkthrough.store").orNull?.trim()?.takeIf { it.isNotEmpty() } ?: "play"
require(uiWalkthroughStore == "play" || uiWalkthroughStore == "github") { "nextstop.walkthrough.store must be play or github, not $uiWalkthroughStore" }
val uiWalkthroughTestTask = "connected" + uiWalkthroughStore.replaceFirstChar { it.uppercase() } + "DebugAndroidTest"
if (uiWalkthroughAsked) {
    // The run removes the app and its data from the device afterwards, and without a serial it
    // would go to every connected device: the one to run on has to be named.
    require(!providers.environmentVariable("ANDROID_SERIAL").orNull.isNullOrBlank()) {
        "uiWalkthrough: set ANDROID_SERIAL to the emulator to run on, or start it with tools/ui-walkthrough.sh, which picks the running phone emulator."
    }
    // Only the walkthrough, not every instrumented test. r66: "-Pnextstop.walkthrough=selection"
    // runs its part 2 instead, the selection check (docs/ui-walkthrough.md). rv115: which pairs,
    // "-Pnextstop.selection=": nothing (the eleven fixed pairs and three of the pool by the date,
    // about 35 minutes), "fixed" (the eleven only, about 27), "wide" (the fixed and the whole
    // pool, about 90, before a release) or "pairs:01direct,p20paris"; the older
    // "-Pnextstop.selection.pairs=01direct,07walk" is "pairs:". "-Pnextstop.selection.full=true"
    // holds every level of every pair (about 8 minutes a pair).
    val runnerArguments = android.defaultConfig.testInstrumentationRunnerArguments
    if (uiWalkthroughSelection) {
        runnerArguments["class"] = "io.github.jnbp.nextstop.walkthrough.UiWalkthroughTest#selectionCheck"
        runnerArguments["nextstopMode"] = "selection"
        providers.gradleProperty("nextstop.selection").orNull?.let { runnerArguments["nextstopSelection"] = it }
        providers.gradleProperty("nextstop.selection.full").orNull?.let { runnerArguments["nextstopSelectionFull"] = it }
        providers.gradleProperty("nextstop.selection.pairs").orNull?.let { runnerArguments["nextstopSelectionPairs"] = it }
    } else {
        runnerArguments["class"] = "io.github.jnbp.nextstop.walkthrough.UiWalkthroughTest#walkthrough"
        // rv116: "-Pnextstop.walkthrough.sim=off" leaves out the simulated live trip (on by default).
        providers.gradleProperty("nextstop.walkthrough.sim").orNull?.let { runnerArguments["nextstopWalkthroughSim"] = it }
        // rv132 review: "-Pnextstop.walkthrough.clips=report" only tells texts cut that are new (fact "clipped"), never fails a step for them.
        providers.gradleProperty("nextstop.walkthrough.clips").orNull?.let { runnerArguments["nextstopWalkthroughClips"] = it }
    }
}

// r66: the analysis of a selection check (SelectionCheckRunTest): "./gradlew :app:testPlayDebugUnitTest
// --tests '*SelectionCheckRunTest' -Pnextstop.selection.dir=app/build/ui-walkthrough/selection"
// writes selection-check.md into that folder. Without the property that test does nothing.
providers.gradleProperty("nextstop.selection.dir").orNull?.let { selectionDir ->
    tasks.withType<Test>().configureEach {
        systemProperty("nextstop.selection.dir", rootProject.file(selectionDir).absolutePath)
        // The folder changes with every run of the selection check: never "up to date".
        outputs.upToDateWhen { false }
    }
}

val collectUiWalkthrough = tasks.register<Copy>("collectUiWalkthrough") {
    description = "Copies what the UI walkthrough wrote on the device into build/ui-walkthrough."
    val selection = uiWalkthroughSelection
    val target = layout.buildDirectory.dir("ui-walkthrough")
    from(layout.buildDirectory.dir("outputs/connected_android_test_additional_output")) {
        include("**/*.png", "**/*.txt", "**/report.json", "**/report.md", "**/*.nsgz", "**/manifest.tsv")
        // rv164: the store pictures of a run of :app:storeShots are its own (build/outputs/store-shots).
        exclude("**/store-shots/**")
        // Without the folders of the variant and the device: one flat, fixed folder; the
        // selection check (r66) in its subfolder "selection". Only the files of this run's part.
        eachFile {
            val inSelection = relativePath.segments.dropLast(1).lastOrNull() == "selection"
            if (inSelection != selection) {
                exclude()
            } else {
                path = if (inSelection) "selection/$name" else name
            }
        }
        includeEmptyDirs = false
    }
    // rv98: the device log of the run, which the plugin keeps per test: where the app's process
    // crashed ("Process crashed", a native crash too), the cause is in it, as logcat.txt of the part.
    from(layout.buildDirectory.dir("outputs/androidTest-results/connected")) {
        include(if (selection) "**/logcat-*-selectionCheck.txt" else "**/logcat-*-walkthrough.txt")
        eachFile { path = if (selection) "selection/logcat.txt" else "logcat.txt" }
        includeEmptyDirs = false
    }
    // With two devices connected, the files of the one copied last stay.
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    into(target)
    // rv98: empties only this run's part (it was a Sync, which also removed the results of the
    // other part: a walkthrough after a selection check lost the folder "selection").
    doFirst {
        val root = target.get().asFile
        if (selection) {
            root.resolve("selection").deleteRecursively()
        } else {
            root.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
        }
    }
    outputs.upToDateWhen { false }
    mustRunAfter(uiWalkthroughTestTask)
}

tasks.register("uiWalkthrough") {
    group = "verification"
    description = "Runs the UI walkthrough on the connected device; results in build/ui-walkthrough."
    dependsOn(uiWalkthroughTestTask, collectUiWalkthrough)
}

// Gathered after the run also when a test failed, so there is always something to look at.
if (uiWalkthroughAsked) {
    tasks.configureEach {
        if (name == uiWalkthroughTestTask) finalizedBy(collectUiWalkthrough)
    }
}

// rv164: the pictures for the store listing and the website (docs/store-shots.md): "./gradlew
// :app:storeShots" with ANDROID_SERIAL set to a phone emulator (tools/store-shots.command does it
// all) runs UiWalkthroughTest#storeShots on demo data and gathers its pictures in
// app/build/outputs/store-shots/<locale>/<theme>/NN-key.png with index.json and report.json.
// "-Pnextstop.store.locales=de-DE" / "-Pnextstop.store.themes=dark" narrow the passes,
// "-Pnextstop.store.from=…" / "-Pnextstop.store.to=…" change the search (public stations only).
val storeShotsAsked = gradle.startParameter.taskNames.any { it.substringAfterLast(':') == "storeShots" }
val storeShotsTestTask = "connectedPlayDebugAndroidTest"
if (storeShotsAsked) {
    require(!uiWalkthroughAsked) { "storeShots and uiWalkthrough run one at a time" }
    require(!providers.environmentVariable("ANDROID_SERIAL").orNull.isNullOrBlank()) {
        "storeShots: set ANDROID_SERIAL to the phone emulator, or start it with tools/store-shots.command, which picks or starts it."
    }
    val runnerArguments = android.defaultConfig.testInstrumentationRunnerArguments
    runnerArguments["class"] = "io.github.jnbp.nextstop.walkthrough.UiWalkthroughTest#storeShots"
    runnerArguments["nextstopMode"] = "store"
    providers.gradleProperty("nextstop.store.locales").orNull?.let { runnerArguments["nextstopStoreLocales"] = it }
    providers.gradleProperty("nextstop.store.themes").orNull?.let { runnerArguments["nextstopStoreThemes"] = it }
    providers.gradleProperty("nextstop.store.from").orNull?.let { runnerArguments["nextstopStoreFrom"] = it }
    providers.gradleProperty("nextstop.store.to").orNull?.let { runnerArguments["nextstopStoreTo"] = it }
    // rv176: "-Pnextstop.store.only=regions" takes only the pictures of the regions (start, settings, regions).
    providers.gradleProperty("nextstop.store.only").orNull?.let { runnerArguments["nextstopStoreOnly"] = it }
}

val collectStoreShots = tasks.register<Copy>("collectStoreShots") {
    description = "Copies the store pictures the run wrote on the device into build/outputs/store-shots."
    val target = layout.buildDirectory.dir("outputs/store-shots")
    from(layout.buildDirectory.dir("outputs/connected_android_test_additional_output")) {
        include("**/store-shots/**")
        // Without the folders of the variant and the device: store-shots/<locale>/<theme>/NN-key.png.
        eachFile {
            val segments = relativePath.segments
            val at = segments.indexOf("store-shots")
            path = segments.drop(at + 1).joinToString("/")
        }
        includeEmptyDirs = false
    }
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    into(target)
    doFirst { target.get().asFile.deleteRecursively() }
    outputs.upToDateWhen { false }
    mustRunAfter(storeShotsTestTask)
}

tasks.register("storeShots") {
    group = "verification"
    description = "Takes the store and website pictures on the connected phone emulator; results in build/outputs/store-shots."
    dependsOn(storeShotsTestTask, collectStoreShots)
}

if (storeShotsAsked) {
    tasks.configureEach {
        if (name == storeShotsTestTask) finalizedBy(collectStoreShots)
    }
}
