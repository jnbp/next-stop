plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    // The code lives in its own package; the application id is the one of the phone app, so
    // both find each other over the Wearable Data Layer (same id and same signing key).
    namespace = "io.github.jnbp.nextstop.wear"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "io.github.jnbp.nextstop"
        // Wear OS 3 and later.
        minSdk = 30
        // Wear OS 6 is API 36; the watch images of the emulator go no higher yet.
        targetSdk = 36
        versionCode = 1_000_009
        versionName = "0.4.2"

        // rv117: the UI walkthrough of the watch (src/androidTest, docs/ui-walkthrough.md).
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    sourceSets {
        // rv117: the made-up phone data of the walkthrough (WatchScenarios), fed in by the
        // walkthrough (androidTest) and checked by the unit tests (test).
        for (set in listOf("test", "androidTest")) {
            getByName(set) {
                java.srcDir("src/walkFixtures/java")
                kotlin.srcDir("src/walkFixtures/java")
            }
        }
    }

    buildTypes {
        release {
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
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    // Play services (wearable) pull in Fragment 1.0, whose FragmentActivity breaks the
    // ActivityResult API the permission request uses; lint stops a release build over it.
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.navigation)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.play.services.wearable)
    implementation(libs.androidx.wear.input)
    implementation(libs.androidx.wear.ongoing)
    implementation(libs.androidx.wear.remote.interactions)
    implementation(libs.guava.listenablefuture)
    implementation(libs.androidx.wear.tiles)
    implementation(libs.androidx.wear.protolayout)
    implementation(libs.androidx.wear.protolayout.expression)
    implementation(libs.androidx.wear.protolayout.material3)
    implementation(libs.androidx.wear.complications.data.source.ktx)
    // rv186: the map picture drawn on the watch itself when no phone draws it (WatchMapRenderer).
    implementation(libs.maplibre.android)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

// rv117: the UI walkthrough of the watch (docs/ui-walkthrough.md, part "Watch"), as the phone's
// (app/build.gradle.kts): "./gradlew :wear:uiWalkthrough" with ANDROID_SERIAL set to the Wear OS
// emulator runs it and gathers its screenshots, report and device log in wear/build/ui-walkthrough.
// Only asked for by its full name (":wear:uiWalkthrough"), so the phone's walkthrough never runs it.
val watchWalkthroughAsked = gradle.startParameter.taskNames.any { it.trimStart(':') == "wear:uiWalkthrough" }
// "-Pnextstop.wear.paired=on": the paired part instead (phone emulator and paired watch emulator):
// the phone starts its simulated trip (see PairedContract in src/walkFixtures), the watch has to show it.
val watchPaired = providers.gradleProperty("nextstop.wear.paired").orNull == "on"
// "-Pnextstop.wear.looks=on": every page in both looks of the app instead (WatchWalkthroughTest.looks).
val watchLooks = providers.gradleProperty("nextstop.wear.looks").orNull == "on"
if (watchWalkthroughAsked) {
    // The run removes the app and its data from the device afterwards, and without a serial it
    // would go to every connected device (the phone too): the watch has to be named.
    require(!providers.environmentVariable("ANDROID_SERIAL").orNull.isNullOrBlank()) {
        "wear:uiWalkthrough: set ANDROID_SERIAL to the Wear OS emulator, or start it with tools/watch-walkthrough.command, which picks the running watch emulator."
    }
    val runnerArguments = android.defaultConfig.testInstrumentationRunnerArguments
    runnerArguments["class"] = "io.github.jnbp.nextstop.wear.walkthrough.WatchWalkthroughTest#" + if (watchPaired) "paired" else if (watchLooks) "looks" else "walkthrough"
    if (watchLooks) runnerArguments["nextstopMode"] = "looks"
    if (watchPaired) {
        runnerArguments["nextstopMode"] = "paired"
        // How long the watch may take to show the phone's trip, in seconds (default 60).
        providers.gradleProperty("nextstop.wear.pairedWait").orNull?.let { runnerArguments["nextstopPairedWait"] = it }
    }
}

val collectWatchWalkthrough = tasks.register<Copy>("collectUiWalkthrough") {
    description = "Copies what the watch walkthrough wrote on the device into build/ui-walkthrough."
    val target = layout.buildDirectory.dir("ui-walkthrough")
    from(layout.buildDirectory.dir("outputs/connected_android_test_additional_output")) {
        include("**/*.png", "**/*.txt", "**/report.json", "**/report.md")
        // rv164: the store pictures of a run of :wear:storeShots are its own (build/outputs/store-shots).
        exclude("**/store-shots/**")
        // Without the folders of the variant and the device: one flat, fixed folder.
        eachFile { path = name }
        includeEmptyDirs = false
    }
    // The device log of the run: where the app's process crashed, the cause is in it.
    from(layout.buildDirectory.dir("outputs/androidTest-results/connected")) {
        include("**/logcat-*-walkthrough.txt", "**/logcat-*-paired.txt", "**/logcat-*-looks.txt")
        eachFile { path = "logcat.txt" }
        includeEmptyDirs = false
    }
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    into(target)
    doFirst { target.get().asFile.listFiles()?.filter { it.isFile }?.forEach { it.delete() } }
    outputs.upToDateWhen { false }
    mustRunAfter("connectedDebugAndroidTest")
}

// rv118: the run installs the watch app on the device ANDROID_SERIAL names and removes it afterwards,
// with its data, and the phone app has the same application id: a wrong serial (the phone emulator,
// a real phone or watch on the cable) would lose that app. So before the run the device has to be
// a running Wear OS emulator ("emulator-..." whose ro.build.characteristics says "watch").
val checkWatchDevice = tasks.register("wearCheckWatchDevice") {
    description = "Checks that ANDROID_SERIAL names a running Wear OS emulator, before the watch walkthrough."
    val adbFile = androidComponents.sdkComponents.adb
    val watchSerial = providers.environmentVariable("ANDROID_SERIAL").orElse("")
    outputs.upToDateWhen { false }
    doLast {
        val serial = watchSerial.get()
        val characteristics = try {
            val process = ProcessBuilder(adbFile.get().asFile.absolutePath, "-s", serial, "shell", "getprop", "ro.build.characteristics")
                .redirectErrorStream(true).start()
            val out = process.inputStream.bufferedReader().readText()
            process.waitFor()
            out.trim()
        } catch (e: Exception) {
            "failed: $e"
        }
        if (!serial.startsWith("emulator-") || !characteristics.contains("watch")) {
            throw GradleException(
                "wear:uiWalkthrough: ANDROID_SERIAL=$serial is not a running Wear OS emulator ($characteristics). " +
                    "Start the watch emulator and use tools/watch-walkthrough.command, or set ANDROID_SERIAL to its serial (Device Manager).",
            )
        }
    }
}

// The paired part: before the test, the phone emulator is asked to start its simulated live trip
// (PairedContract: a broadcast of its developer build); what came of it is written on the watch
// for the test, "skipped <why>" where the phone has no such receiver. After the run it is stopped.
// Everything the actions use is copied into the task first (the configuration cache keeps no
// reference to this script); runQuietly and pairedPhone are local to each action for the same reason.
val pairedPhoneTrip = tasks.register("wearPairedPhoneTrip") {
    description = "Asks the phone emulator to start its simulated live trip, for the paired watch walkthrough."
    val adbFile = androidComponents.sdkComponents.adb
    val watchSerial = providers.environmentVariable("ANDROID_SERIAL")
    val phoneSerial = providers.gradleProperty("nextstop.wear.phone").orElse(providers.environmentVariable("NEXTSTOP_PHONE_SERIAL"))
    val scenarioId = providers.gradleProperty("nextstop.wear.scenario").orElse("berlin-change")
    mustRunAfter(checkWatchDevice)
    outputs.upToDateWhen { false }
    doLast {
        val phonePackage = "io.github.jnbp.nextstop"
        val startAction = "io.github.jnbp.nextstop.debug.SIMULATE_TRIP"
        val statusFile = "/data/local/tmp/nextstop-wear-paired.txt"
        fun runQuietly(vararg command: String): String = try {
            val process = ProcessBuilder(*command).redirectErrorStream(true).start()
            val out = process.inputStream.bufferedReader().readText()
            process.waitFor()
            out
        } catch (e: Exception) {
            "failed: $e"
        }
        val adb = adbFile.get().asFile.absolutePath
        val watch = watchSerial.get()
        // The phone emulator: the one named, else the first running emulator that is neither this watch nor a watch
        // (never a real phone connected by cable).
        val phone = phoneSerial.orNull?.takeIf { it.isNotBlank() }
            ?: runQuietly(adb, "devices").lines().drop(1).map { it.trim().split(Regex("\\s+")) }
                .filter { it.size >= 2 && it[1] == "device" && it[0] != watch && it[0].startsWith("emulator-") }.map { it[0] }
                .firstOrNull { !runQuietly(adb, "-s", it, "shell", "getprop", "ro.build.characteristics").contains("watch") }
        val scenario = scenarioId.get()
        val status = if (phone == null) {
            "skipped no phone emulator running besides the watch $watch"
        } else {
            val receivers = runQuietly(adb, "-s", phone, "shell", "cmd package query-receivers --brief -a $startAction -p $phonePackage")
            if (!receivers.contains(phonePackage)) {
                "skipped the phone app on $phone has no simulated trip (no receiver for $startAction; a developer build of the phone app with TripSimulation is needed)"
            } else {
                // rv118: the simulated trip runs only with the phone app in front (rv116sim): it is opened
                // first and waited for (-W), then asked to start the trip.
                val opened = runQuietly(adb, "-s", phone, "shell", "am start -W -n $phonePackage/.MainActivity")
                logger.lifecycle("wearPairedPhoneTrip: $phone: opened the app: " + opened.trim().lines().firstOrNull { it.startsWith("Status") }.orEmpty())
                val at = runQuietly(adb, "-s", phone, "shell", "date +%s%3N").trim().toLongOrNull() ?: System.currentTimeMillis()
                val said = runQuietly(adb, "-s", phone, "shell", "am broadcast -a $startAction -p $phonePackage --es scenario $scenario")
                logger.lifecycle("wearPairedPhoneTrip: $phone: " + said.trim().lines().lastOrNull())
                // The receiver answers result=1 where it started the trip, 0 where it did not (developer options
                // locked in a release build, or no such scenario).
                if (said.contains("result=0")) {
                    "skipped the phone app on $phone did not start the simulated trip (a debug build or its developer options unlocked is needed, and the scenario $scenario)"
                } else {
                    "started $at $scenario"
                }
            }
        }
        logger.lifecycle("wearPairedPhoneTrip: $status")
        runQuietly(adb, "-s", watch, "shell", "echo '" + status.replace("'", "") + "' > $statusFile")
    }
}

val pairedPhoneTripStop = tasks.register("wearPairedPhoneTripStop") {
    description = "Ends the simulated live trip of the phone emulator after the paired watch walkthrough."
    val adbFile = androidComponents.sdkComponents.adb
    val watchSerial = providers.environmentVariable("ANDROID_SERIAL")
    val phoneSerial = providers.gradleProperty("nextstop.wear.phone").orElse(providers.environmentVariable("NEXTSTOP_PHONE_SERIAL"))
    outputs.upToDateWhen { false }
    doLast {
        fun runQuietly(vararg command: String): String = try {
            val process = ProcessBuilder(*command).redirectErrorStream(true).start()
            val out = process.inputStream.bufferedReader().readText()
            process.waitFor()
            out
        } catch (e: Exception) {
            "failed: $e"
        }
        val adb = adbFile.get().asFile.absolutePath
        val watch = watchSerial.get()
        val phone = phoneSerial.orNull?.takeIf { it.isNotBlank() }
            ?: runQuietly(adb, "devices").lines().drop(1).map { it.trim().split(Regex("\\s+")) }
                .filter { it.size >= 2 && it[1] == "device" && it[0] != watch && it[0].startsWith("emulator-") }.map { it[0] }
                .firstOrNull { !runQuietly(adb, "-s", it, "shell", "getprop", "ro.build.characteristics").contains("watch") }
        if (phone != null) runQuietly(adb, "-s", phone, "shell", "am broadcast -a io.github.jnbp.nextstop.debug.SIMULATE_TRIP_STOP -p io.github.jnbp.nextstop")
        runQuietly(adb, "-s", watch, "shell", "rm -f /data/local/tmp/nextstop-wear-paired.txt")
    }
}

tasks.register("uiWalkthrough") {
    group = "verification"
    description = "Runs the watch walkthrough on the Wear OS emulator (ANDROID_SERIAL); results in build/ui-walkthrough."
    // rv118: only by its full name. A bare "./gradlew uiWalkthrough" means the phone's: there this
    // one does nothing (else it would put the watch app on the phone emulator's serial).
    if (watchWalkthroughAsked) {
        dependsOn("connectedDebugAndroidTest", collectWatchWalkthrough)
    } else {
        doLast { logger.lifecycle("The watch walkthrough runs only as \":wear:uiWalkthrough\" (docs/ui-walkthrough.md, part Watch).") }
    }
}

// Gathered after the run also when a test failed, so there is always something to look at.
if (watchWalkthroughAsked) {
    tasks.configureEach {
        if (name == "connectedDebugAndroidTest") {
            dependsOn(checkWatchDevice)
            finalizedBy(collectWatchWalkthrough)
            if (watchPaired) {
                dependsOn(pairedPhoneTrip)
                finalizedBy(pairedPhoneTripStop)
            }
        }
    }
}

// rv164: the watch's pictures for the store listing and the website (docs/store-shots.md):
// ":wear:storeShots" with ANDROID_SERIAL set to the Wear OS emulator (tools/store-shots.command does
// it) runs WatchWalkthroughTest#storeShots on made-up data and gathers its pictures in
// wear/build/outputs/store-shots/<locale>/watch/NN-key.png with index.json. Full name only, as the walkthrough.
val watchStoreShotsAsked = gradle.startParameter.taskNames.any { it.trimStart(':') == "wear:storeShots" }
if (watchStoreShotsAsked) {
    require(!watchWalkthroughAsked) { "wear:storeShots and wear:uiWalkthrough run one at a time" }
    require(!providers.environmentVariable("ANDROID_SERIAL").orNull.isNullOrBlank()) {
        "wear:storeShots: set ANDROID_SERIAL to the Wear OS emulator, or start it with tools/store-shots.command."
    }
    val runnerArguments = android.defaultConfig.testInstrumentationRunnerArguments
    runnerArguments["class"] = "io.github.jnbp.nextstop.wear.walkthrough.WatchWalkthroughTest#storeShots"
    runnerArguments["nextstopMode"] = "store"
    providers.gradleProperty("nextstop.store.locales").orNull?.let { runnerArguments["nextstopStoreLocales"] = it }
    // rv185: only these pictures ("map", "start-planned", ...), as the phone's nextstop.store.only.
    providers.gradleProperty("nextstop.store.only").orNull?.let { runnerArguments["nextstopStoreOnly"] = it }
}

val collectWatchStoreShots = tasks.register<Copy>("collectStoreShots") {
    description = "Copies the watch's store pictures the run wrote on the device into build/outputs/store-shots."
    val target = layout.buildDirectory.dir("outputs/store-shots")
    from(layout.buildDirectory.dir("outputs/connected_android_test_additional_output")) {
        include("**/store-shots/**")
        eachFile {
            val segments = relativePath.segments
            path = segments.drop(segments.indexOf("store-shots") + 1).joinToString("/")
        }
        includeEmptyDirs = false
    }
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    into(target)
    doFirst { target.get().asFile.deleteRecursively() }
    outputs.upToDateWhen { false }
    mustRunAfter("connectedDebugAndroidTest")
}

tasks.register("storeShots") {
    group = "verification"
    description = "Takes the watch's store pictures on the Wear OS emulator (ANDROID_SERIAL); results in build/outputs/store-shots."
    if (watchStoreShotsAsked) {
        dependsOn("connectedDebugAndroidTest", collectWatchStoreShots)
    } else {
        doLast { logger.lifecycle("The watch's store pictures run only as \":wear:storeShots\" (docs/store-shots.md).") }
    }
}

if (watchStoreShotsAsked) {
    tasks.configureEach {
        if (name == "connectedDebugAndroidTest") {
            dependsOn(checkWatchDevice)
            finalizedBy(collectWatchStoreShots)
        }
    }
}
