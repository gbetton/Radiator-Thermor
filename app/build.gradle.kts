import com.android.build.api.artifact.ScopedArtifact
import com.android.build.api.variant.ScopedArtifacts

plugins {
    jacoco
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Version name comes from the release tag (`-PappVersionName=1.2.3`, set by CI); it defaults to a
// development version. The version code is derived from it so every release gets a higher code.
val appVersionName = providers.gradleProperty("appVersionName").getOrElse("0.1.0")
val appVersionCode =
    appVersionName.split(".").map { it.toInt() }.let { (major, minor, patch) ->
        major * 10_000 + minor * 100 + patch
    }

// Release signing reads the keystore from environment variables set by CI (see README.md).
// Without them the release build is unsigned, which is enough for local and pull request checks.
val releaseKeystoreFile = providers.environmentVariable("RELEASE_KEYSTORE_FILE").orNull

android {
    namespace = "com.gbetton.radiator"
    // Recent AndroidX libraries require compiling against API 37.2. This only makes newer APIs
    // available at compile time; runtime behavior is still set by targetSdk.
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    defaultConfig {
        applicationId = "com.gbetton.radiator"
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystoreFile != null) {
            create("release") {
                storeFile = file(releaseKeystoreFile)
                storePassword = providers.environmentVariable("RELEASE_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("RELEASE_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("RELEASE_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        debug {
            // Instruments unit and instrumented tests with JaCoCo; see the `jacocoDebug*Report` tasks below.
            enableUnitTestCoverage = true
            enableAndroidTestCoverage = true
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        checkDependencies = true
        // Dependency/SDK update checks depend on the release date of the
        // libraries, not on our code; they are reviewed manually instead.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.reorderable)
    implementation(libs.play.services.code.scanner)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// JaCoCo coverage reports of the unit tests, the instrumented tests and both together. The Android Gradle Plugin
// only reports each kind of tests on its own, over slightly different sets of classes; these reports all use the
// compiled classes of the app, so their numbers can be compared.
abstract class CoverageReport
    @Inject
    constructor(
        objects: ObjectFactory,
        archives: ArchiveOperations,
    ) : JacocoReport() {
        @get:InputFiles
        @get:PathSensitive(PathSensitivity.RELATIVE)
        abstract val classJars: ListProperty<RegularFile>

        @get:InputFiles
        @get:PathSensitive(PathSensitivity.RELATIVE)
        abstract val classDirs: ListProperty<Directory>

        init {
            classDirectories.setFrom(
                classDirs.map { dirs -> dirs.map { objects.fileTree().from(it).matching { exclude(EXCLUSIONS) } } },
                classJars.map { jars -> jars.map { archives.zipTree(it).matching { exclude(EXCLUSIONS) } } },
            )
        }

        private companion object {
            // Generated classes that no test can cover, also left out of the Android Gradle Plugin's reports.
            val EXCLUSIONS = listOf("**/R.class", "**/R$*.class", "**/BuildConfig.*", "**/Manifest*.*")
        }
    }

androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        // Test task and JaCoCo data files (written thanks to enable*Coverage above) of each kind of tests.
        val unitTests = "test${name}UnitTest" to "outputs/unit_test_code_coverage/${variant.name}UnitTest/*.exec"
        val instrumentedTests =
            "connected${name}AndroidTest" to "outputs/code_coverage/${variant.name}AndroidTest/connected/**/*.ec"

        fun registerReport(
            reportName: String,
            what: String,
            tests: List<Pair<String, String>>,
        ) {
            val report =
                tasks.register<CoverageReport>("jacoco$name${reportName}Report") {
                    group = "verification"
                    description = "Writes the JaCoCo coverage report of the $name $what."
                    dependsOn(tests.map { it.first })
                    executionData.setFrom(fileTree(layout.buildDirectory) { include(tests.map { it.second }) })
                    sourceDirectories.setFrom(layout.projectDirectory.dir("src/main/java"))
                    val output = "reports/jacoco/${variant.name}$reportName"
                    reports {
                        xml.required.set(true)
                        html.required.set(true)
                        xml.outputLocation.set(layout.buildDirectory.file("$output/report.xml"))
                        html.outputLocation.set(layout.buildDirectory.dir("$output/html"))
                    }
                }
            variant.artifacts
                .forScope(ScopedArtifacts.Scope.PROJECT)
                .use(report)
                .toGet(ScopedArtifact.CLASSES, CoverageReport::classJars, CoverageReport::classDirs)
        }

        registerReport("UnitTest", "unit tests", listOf(unitTests))
        registerReport("AndroidTest", "instrumented tests", listOf(instrumentedTests))
        registerReport("", "unit and instrumented tests together", listOf(unitTests, instrumentedTests))
    }
}
