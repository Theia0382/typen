plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)  // Compose Compiler Plugin for Kotlin 2.0+
    jacoco
}

android {
    namespace = "com.starpiece.docunote"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.starpiece.docunote"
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

                // 클래스마다 새 테스트 JVM — Robolectric 샌드박스·androidx 정적 상태가 클래스
                // 경계를 넘지 않게 한다. 오염 진단 전용 단일 JVM 은 forkEvery=0 과
                // maxParallelForks=1 을 함께 준다(forkEvery=0 만 주면 병렬 수만큼의 JVM 이 클래스를
                // 나눠 돈다). 병렬 수는 병렬 세션 시 property 로 낮춘다. 기본값의 정본은 이 두 줄이다.
                it.forkEvery = project.providers.gradleProperty("docunote.unitTest.forkEvery")
                    .map(String::toLong).getOrElse(1L)
                it.maxParallelForks = project.providers.gradleProperty("docunote.unitTest.maxParallelForks")
                    .map(String::toInt).getOrElse(4)

                // 테스트 JVM 의 JDK — Robolectric 은 테스트 JVM 의 JDK 클래스를 바이트코드로 읽고
                // 계측하므로, 어느 JDK 로 도느냐에 따라 하네스 호환이 갈린다. 그래서 daemon 이나 셸의
                // JDK 를 따르지 않고 여기서 고정한다. 기본값의 정본은 이 줄이고, property 로 그 실행
                // 하나만 다른 JDK 로 돌릴 수 있다(교차 확인 · 다음 JDK 전환 전 점검). 설치된 JDK 만
                // 탐지하고 자동 내려받기는 두지 않는다 — 맞는 JDK 가 없으면 테스트 전에 빌드가 멈춘다.
                val unitTestJdk = project.providers.gradleProperty("docunote.unitTest.jdk")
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
                    includes = listOf("com.starpiece.docunote.*")
                    isIncludeNoLocationClasses = true
                    excludes = listOf("jdk.internal.*")
                }
            }
        }
    }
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