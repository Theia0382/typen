plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)  // Compose Compiler Plugin for Kotlin 2.0+
    jacoco
}

// 수식 엔진(Rust 크레이트 typen-formula) 경로 — 아래 cargo 작업과 단위 테스트 배선이 함께 쓴다
val formulaCrateDir = layout.projectDirectory.dir("src/main/rust/typen-formula")
val formulaCargoTargetDir = layout.buildDirectory.dir("rust/target").get().asFile
/** 호스트용 수식 엔진 라이브러리(cargoBuildHost 산출) — 엔진 통합 테스트가 적재한다. */
val formulaHostLibrary = formulaCargoTargetDir.resolve("release/libtypen_formula.so")
/** 수식 엔진 World 에 넣는 폰트가 있는 앱 자산 디렉터리 — Rust 테스트와 엔진 통합 테스트가 읽는다. */
val formulaFontDir = layout.projectDirectory.dir("src/main/assets/fonts")

android {
    namespace = "com.starpiece.typen"
    compileSdk = libs.versions.compileSdk.get().toInt()
    // 수식 엔진(Rust) 교차 빌드에 쓰는 NDK — 16KB 페이지 정렬은 r28 이상 기본
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = "com.starpiece.typen"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // 프레임 측정 빌드(Macrobenchmark 대상) — release 와 같은 코드(R8 없음)를 비디버그 · profileable 로 만든다.
        // debug 앱과 나란히 설치되도록 applicationId 를 분리한다. 판정 정의 · 쓰임은 QA 문서 "프레임 성능 측정".
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            isDebuggable = false
            applicationIdSuffix = ".benchmark"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }

    buildFeatures {
        buildConfig = true  // Enable BuildConfig generation
        compose = true      // Enable Jetpack Compose
    }

    // 프레임 측정 시험 문서(측정 모듈 assets)를 단위 테스트 클래스패스에 연결한다 — 커밋된 바이트를 import 테스트가 그대로 읽는다
    sourceSets {
        getByName("test").resources.directories.add("../benchmark/src/main/assets")
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true  // Mock android.util.Log for unit tests
            all {
                it.maxHeapSize = "2048m"  // OOM 방지
                it.jvmArgs("-XX:MaxMetaspaceSize=512m")

                // 테스트 JVM 은 병렬 수만큼 띄워 끝까지 이어 쓴다 — Robolectric 환경을 JVM 마다 한 번만 준비한다.
                // 클래스가 남긴 상태는 BaseTest 가 치운다. 클래스 사이 오염이 의심되면 forkEvery=1 로 클래스마다
                // 새 JVM 을 띄워 비교한다(결과가 달라지면 오염이다). 병렬 수는 병렬 세션 시 property 로 낮춘다.
                // 기본값의 정본은 이 두 줄이다.
                it.forkEvery = project.providers.gradleProperty("typen.unitTest.forkEvery")
                    .map(String::toLong).getOrElse(0L)
                it.maxParallelForks = project.providers.gradleProperty("typen.unitTest.maxParallelForks")
                    .map(String::toInt).getOrElse(4)

                // 테스트 JVM 의 JDK — Robolectric 은 테스트 JVM 의 JDK 클래스를 바이트코드로 읽고
                // 계측하므로, 어느 JDK 로 도느냐에 따라 하네스 호환이 갈린다. 그래서 daemon 이나 셸의
                // JDK 를 따르지 않고 여기서 고정한다. 기본값의 정본은 이 줄이고, property 로 그 실행
                // 하나만 다른 JDK 로 돌릴 수 있다(교차 확인 · 다음 JDK 전환 전 점검). 설치된 JDK 만
                // 탐지하고 자동 내려받기는 두지 않는다 — 맞는 JDK 가 없으면 테스트 전에 빌드가 멈춘다.
                val unitTestJdk = project.providers.gradleProperty("typen.unitTest.jdk")
                    .map(String::toInt).getOrElse(25)
                it.javaLauncher.set(javaToolchains.launcherFor {
                    languageVersion.set(JavaLanguageVersion.of(unitTestJdk))
                })
                // 그 실행의 테스트 JVM 을 로그에 남긴다 — 결과가 어느 JDK 로 돈 것인지의 증거다.
                // 태스크 자신의 launcher 만 읽는다(configuration cache 직렬화 제약은 아래 gc 주석과 같다).
                it.doFirst {
                    val metadata = (this as Test).javaLauncher.get().metadata
                    logger.lifecycle("단위 테스트 JVM: ${metadata.javaRuntimeVersion} (${metadata.installationPath})")
                }

                // 소스 게이트(소스 텍스트를 읽는 테스트 — 순수성 게이트 · 결선 게이트)와 고지 가드(의존 선언 · 고지 파일을
                // 대조하는 테스트)가 읽는 파일을 테스트 태스크 입력으로 배선한다. 바이트코드를 바꾸지 않는 변경(주석 · KDoc ·
                // 의존 선언 문면 · 고지 문면)에도 테스트가 최신이 아니게 되어 게이트가 다시 돈다(stale-pass 차단). 경로는 구성
                // 시점 값이다(configuration cache 직렬화 제약은 아래 gc 주석과 같다).
                it.inputs.dir(project.layout.projectDirectory.dir("src/main/java"))
                    .withPropertyName("sourceGateMainSources")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
                it.inputs.file(project.layout.projectDirectory.file("build.gradle.kts"))
                    .withPropertyName("licenseGuardBuildScript")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
                it.inputs.file(project.layout.projectDirectory.file("src/main/assets/LICENSE.txt"))
                    .withPropertyName("licenseGuardNotice")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
                it.inputs.files(
                    formulaCrateDir.file("Cargo.lock"),
                    formulaCrateDir.file("notice-excluded.txt"),
                ).withPropertyName("licenseGuardRustCrates").withPathSensitivity(PathSensitivity.RELATIVE)
                // 엔진 판 고정 가드가 읽는 크레이트 선언 · 엔진 판 문면 — 라이브러리 바이트가 그대로인 판 지정 변경에도 다시 돈다
                it.inputs.files(
                    formulaCrateDir.file("Cargo.toml"),
                    formulaCrateDir.file("src/lib.rs"),
                ).withPropertyName("formulaPinGuardCrate").withPathSensitivity(PathSensitivity.RELATIVE)

                // 수식 엔진 통합 테스트가 읽는 호스트용 네이티브 라이브러리 — 만드는 작업(아래 cargoBuildHost)과 Rust 테스트
                // (cargoTestHost)를 먼저 돌리고, 라이브러리를 입력으로 배선해 엔진이 바뀌면 테스트가 다시 돈다(stale-pass 차단).
                // 탐색 경로는 덮어쓰지 않고 앞에 더한다
                it.dependsOn("cargoBuildHost", "cargoTestHost")
                it.inputs.file(formulaHostLibrary)
                    .withPropertyName("formulaHostLibrary")
                    .withPathSensitivity(PathSensitivity.NONE)
                it.systemProperty(
                    "java.library.path",
                    listOfNotNull(formulaHostLibrary.parentFile.absolutePath, System.getProperty("java.library.path"))
                        .joinToString(File.pathSeparator)
                )
                it.systemProperty("typen.formula.fontDir", formulaFontDir.asFile.absolutePath)

                // 렌더 기준 비교(renderbaseline 패키지) — 기준 문서 · 그림의 자리와, 실패한 그림을 남길 자리를 넘긴다. 기준만 바뀌어도
                // 다시 돌도록 입력으로 배선한다(stale-pass 차단). 기준을 다시 쓸 때만
                // -Ptypen.renderBaseline.update=images(기준 그림) · document(기준 문서)를 준다. 갱신 실행은 skipped 로 끝난다.
                val renderBaselineDir = project.layout.projectDirectory.dir("src/test/render-baseline")
                val renderBaselineReportDir = project.layout.buildDirectory.dir("reports/render-baseline").get().asFile
                it.inputs.dir(renderBaselineDir)
                    .withPropertyName("renderBaseline")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
                it.systemProperty("typen.renderBaseline.dir", renderBaselineDir.asFile.absolutePath)
                it.systemProperty("typen.renderBaseline.reportDir", renderBaselineReportDir.absolutePath)
                it.systemProperty(
                    "typen.renderBaseline.update",
                    project.providers.gradleProperty("typen.renderBaseline.update").getOrElse("")
                )
                it.doFirst { renderBaselineReportDir.deleteRecursively() }

                // Heap Dump 자동 생성 (OOM 발생 시)
                it.jvmArgs(
                    "-XX:+HeapDumpOnOutOfMemoryError",
                    "-XX:HeapDumpPath=${project.buildDir}/test-results/heap-dumps/java_pid%p.hprof"
                )

                // GC 로깅 — fork(워커)마다 별도 파일로 분리한다(그 실행의 워커 수 = 이 디렉터리의
                // 파일 수). 디렉터리는 실행 시작 시 비우고 새로 만들어 이전 실행분이 누적되지 않는다.
                // doFirst 클로저는 구성 시점에 계산한 File 만 캡처한다 (project 캡처는
                // configuration cache 직렬화를 깨뜨린다).
                val gcLogDir = project.layout.buildDirectory.dir("test-results/gc").get().asFile
                it.doFirst {
                    gcLogDir.deleteRecursively()
                    gcLogDir.mkdirs()
                }
                it.jvmArgs(
                    "-Xlog:gc*:file=${gcLogDir}/gc-%p.log:time,level,tags"
                )

                // Jacoco 설정 — 계측은 앱 패키지로 한정한다. 리포트(jacocoTestReport)가 앱 클래스만
                // 대상으로 하므로 라이브러리 · Robolectric 클래스 계측은 쓰이지 않는 비용이다
                it.configure<JacocoTaskExtension> {
                    includes = listOf("com.starpiece.typen.*")
                    isIncludeNoLocationClasses = true
                    excludes = listOf("jdk.internal.*")
                }
            }
        }
    }
}

// 텍스트 Run 의 세 인자 생성자(표지 TextRunConstructor — 테스트 전용)는 테스트 컴파일에만 허용한다. main 에서 부르면
// opt-in 오류라, Run 을 다시 만드는 main 코드는 수식 조각 인자를 명시해야 한다.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    if (name.contains("UnitTest") || name.contains("AndroidTest")) {
        compilerOptions.optIn.add("com.starpiece.typen.domain.document.model.TextRunConstructor")
    }
}

// ── 수식 엔진(Rust 크레이트 typen-formula) 빌드 ─────────────────────────────────────────────────────────────
// Android 대상(arm64-v8a)은 cargo-ndk 로 빌드해 빌드 유형마다 jniLibs 생성 원천으로 싣고, 호스트 대상은 엔진 통합 테스트와
// Rust 테스트용으로 빌드한다. Rust 는 debug 앱에서도 release 프로필로 빌드한다(조판 시간 실측은 최적화한 엔진의 값이어야
// 한다). 툴체인 판은 크레이트의 rust-toolchain.toml 이 고정한다. cargo · cargo-ndk 는 ~/.cargo/bin 을 먼저 찾는다 —
// Gradle daemon 의 PATH 에 그 디렉터리가 없을 수 있다.

/**
 * cargo-ndk 로 Android 라이브러리를 빌드해 [jniLibsDir]/<ABI>/ 에 놓는 작업 — 출력 디렉터리는 AGP 가 정하고, 실행마다 비운 뒤
 * 채운다(이름이 바뀌거나 없어진 라이브러리가 남아 APK 에 함께 실리지 않게).
 */
abstract class CargoNdkBuild : Exec() {
    @get:OutputDirectory
    abstract val jniLibsDir: DirectoryProperty
}

val cargoBinDir = File(providers.environmentVariable("HOME").get(), ".cargo/bin")
val cargoExecutable = cargoBinDir.resolve("cargo").takeIf { it.canExecute() }?.absolutePath ?: "cargo"
val cargoSearchPath = listOf(cargoBinDir.absolutePath, providers.environmentVariable("PATH").getOrElse(""))
    .joinToString(File.pathSeparator)
val formulaCrateInputs = listOf("src", "Cargo.toml", "Cargo.lock", "rust-toolchain.toml").map { formulaCrateDir.file(it).asFile }
val androidNdkDir = androidComponents.sdkComponents.ndkDirectory

androidComponents {
    onVariants { variant ->
        val cargoBuildAndroid = tasks.register<CargoNdkBuild>(
            "cargoBuildAndroid${variant.name.replaceFirstChar { it.uppercase() }}"
        ) {
            description = "수식 엔진 Rust 라이브러리를 arm64-v8a 로 빌드한다 (${variant.name})"
            workingDir = formulaCrateDir.asFile
            executable = cargoExecutable
            environment("CARGO_TARGET_DIR", formulaCargoTargetDir.absolutePath)
            environment("PATH", cargoSearchPath)
            inputs.files(formulaCrateInputs).withPropertyName("formulaCrate").withPathSensitivity(PathSensitivity.RELATIVE)
            val outDir = jniLibsDir
            val ndkDir = androidNdkDir
            // cargo-ndk 의 선택지는 cargo 인자 앞에 와야 하므로 인자 전체를 실행 시점 값으로 만든다
            argumentProviders.add(CommandLineArgumentProvider {
                listOf(
                    "ndk", "-t", "arm64-v8a", "--platform", "31", "-o", outDir.get().asFile.absolutePath,
                    "build", "--release", "--locked",
                )
            })
            doFirst {
                outDir.get().asFile.run { deleteRecursively(); mkdirs() }
                (this as Exec).environment("ANDROID_NDK_HOME", ndkDir.get().asFile.absolutePath)
            }
        }
        variant.sources.jniLibs?.addGeneratedSourceDirectory(cargoBuildAndroid, CargoNdkBuild::jniLibsDir)
    }
}

tasks.register<Exec>("cargoBuildHost") {
    description = "수식 엔진 Rust 라이브러리를 호스트용으로 빌드한다 (엔진 통합 테스트 입력, 테스트 진입점 포함)"
    workingDir = formulaCrateDir.asFile
    commandLine(cargoExecutable, "build", "--release", "--locked", "--features", "test-hooks")
    environment("CARGO_TARGET_DIR", formulaCargoTargetDir.absolutePath)
    environment("PATH", cargoSearchPath)
    inputs.files(formulaCrateInputs).withPropertyName("formulaCrate").withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.file(formulaHostLibrary)
}

tasks.register<Exec>("cargoTestHost") {
    description = "수식 엔진 Rust 단위 테스트를 돌린다 (단위 테스트 전체 실행에 함께 걸린다)"
    workingDir = formulaCrateDir.asFile
    commandLine(cargoExecutable, "test", "--release", "--locked", "--features", "test-hooks")
    environment("CARGO_TARGET_DIR", formulaCargoTargetDir.absolutePath)
    environment("PATH", cargoSearchPath)
    inputs.files(formulaCrateInputs).withPropertyName("formulaCrate").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(formulaFontDir).withPropertyName("formulaFonts")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    val okMarker = layout.buildDirectory.file("rust/host/cargo-test.ok").get().asFile
    outputs.file(okMarker)
    doLast { okMarker.writeText("ok\n") }
}

tasks.register<JacocoReport>("jacocoTestReport") {
    // 테스트 실패 시에도 리포트 생성 (dependsOn 제거)

    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(false)
    }

    val fileFilter = listOf(
        "**/R.class",
        "**/R$*.class",
        "**/BuildConfig.*",
        "**/Manifest*.*",
        "**/*Test*.*",
        "android/**/*.*",
        "**/data/binding/*",
        "**/databinding/*"
    )

    val debugTree = fileTree("${project.layout.buildDirectory.get()}/tmp/kotlin-classes/debug") {
        exclude(fileFilter)
    }

    val mainSrc = "${project.projectDir}/src/main/java"

    sourceDirectories.setFrom(files(mainSrc))
    classDirectories.setFrom(files(debugTree))
    executionData.setFrom(fileTree(project.layout.buildDirectory.get()) {
        include("jacoco/testDebugUnitTest.exec")
    })
}

dependencies {
    // ===== Jetpack Compose =====
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    // Compose UI
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")

    // Material 3
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Foundation
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.foundation:foundation-layout")

    // Integration with Activities
    implementation("androidx.activity:activity-compose:1.9.0")

    // ViewModel integration
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")

    // StateFlow integration
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")

    // Compose Tooling (Debug only)
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // Compose Testing
    testImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")

    // ===== Core Android =====
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)

    // Lifecycle & ViewModel
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.ktx)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)

    // Serialization
    implementation(libs.kotlinx.serialization.json)

    // DataStore (typed — 사용자 설정 영속화)
    implementation(libs.androidx.datastore.core)

    // Koin DI
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)

    // 프레임 측정 trace 구간의 trace {} (구간 이름 · 비용은 domain/common/tracing/TraceSectionNames)
    implementation(libs.androidx.tracing.ktx)

    // 기준 프로필 설치 — 프레임 측정의 CompilationMode 가 API 34 이상 기기에서 1.4.0 이상을 요구한다(Compose 전이 판은 1.3.1)
    implementation(libs.androidx.profileinstaller)

    // Navigation Compose
    implementation(libs.androidx.navigation.compose)

    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    // Unit Testing (추가)
    testImplementation("org.mockito.kotlin:mockito-kotlin:5.2.1")
    testImplementation("io.mockk:mockk:1.13.8")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    testImplementation("app.cash.turbine:turbine:1.0.0")
    testImplementation("androidx.arch.core:core-testing:2.2.0") // InstantTaskExecutorRule
    testImplementation("androidx.test:core:1.5.0") // ApplicationProvider for unit tests
    testImplementation("androidx.test.ext:junit:1.1.5") // AndroidJUnit4 for unit tests

    // UI Testing (추가)
    androidTestImplementation("androidx.test.espresso:espresso-contrib:3.5.1")
    androidTestImplementation("androidx.test.espresso:espresso-intents:3.5.1")
    androidTestImplementation(libs.androidx.test.uiautomator)

    // Robolectric (빠른 UI 테스트)
    testImplementation("org.robolectric:robolectric:4.17")

    // Assertion Libraries
    testImplementation("com.google.truth:truth:1.1.5")
    androidTestImplementation("com.google.truth:truth:1.1.5")

    // Koin Test
    testImplementation(libs.koin.test)
    testImplementation(libs.koin.test.junit4)

    // Kotlin Reflection (테마 객체 프로퍼티 반사 열거 — memberProperties 기반 값 추출)
    testImplementation(kotlin("reflect"))
}