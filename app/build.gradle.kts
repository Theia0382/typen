plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)  // Compose Compiler Plugin for Kotlin 2.0+
    jacoco
}

android {
    namespace = "com.starpiece.docunote"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.starpiece.docunote"
        minSdk = 31
        targetSdk = 36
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

                // Jacoco 설정
                it.configure<JacocoTaskExtension> {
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

// ChromeFontScaleHarnessSourceDriftGateTest(app/src/test)는 androidTest 소스셋의 하니스
// 파일 텍스트를 File.readText() 로 직접 읽어 파싱한다. androidTest 소스셋은 이 unit test task 의
// 컴파일 classpath 밖이라 Gradle 이 기본 변경 감지 입력에 그 파일을 포함하지 않는다 — 하니스
// 파일만 바뀌고 다른 입력이 그대로면 이 task 가 UP-TO-DATE 로 스킵돼, 게이트가 최신 하니스 소스를
// 재검사하지 않는 stale-pass 채널이 생긴다. 그 디렉터리 전체를 명시 입력으로 배선해 이 채널을
// 닫는다(향후 같은 패키지에 파일이 추가돼도 자동으로 포함된다).
// design-preview 채널의 게이트(DesignPreviewDocMetaResidueGateTest 등)도 같은 이유로
// `docs/design-preview/`(리포지토리 루트, 이 모듈 밖) 파일을 File.readText() 로 직접 읽는다 —
// 컴파일 classpath 밖이라 그 디렉터리만 바뀌면 동일한 stale-pass 채널이 생긴다. 같은 방식으로
// 명시 입력을 배선해 닫는다.
afterEvaluate {
    tasks.named<Test>("testDebugUnitTest") {
        inputs.dir(layout.projectDirectory.dir("src/androidTest/java/com/starpiece/docunote/presentation/compose/preview"))
            .withPropertyName("chromeFontScalePreviewAndroidTestSources")
            .withPathSensitivity(PathSensitivity.RELATIVE)
        inputs.dir(layout.projectDirectory.dir("../docs/design-preview"))
            .withPropertyName("designPreviewDocsChannel")
            .withPathSensitivity(PathSensitivity.RELATIVE)
    }
}

// 통합 커버리지 측정 태스크: 테스트 실행 + 리포트 생성
tasks.register("testDebugUnitTestCoverage") {
    group = "verification"
    description = "Run unit tests and generate Jacoco coverage report"

    dependsOn("testDebugUnitTest")
    finalizedBy("jacocoTestReport")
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

    // Navigation Compose (DOCUNOTE-132)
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
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")

    // Robolectric (빠른 UI 테스트)
    testImplementation("org.robolectric:robolectric:4.11.1")

    // 결정론 기하 엔진 spike — JVM 내 ES5 산술 실행기(디자인 프리뷰 채널 전용, 프로덕션 미의존)
    testImplementation("org.mozilla:rhino:1.8.0")

    // Assertion Libraries
    testImplementation("com.google.truth:truth:1.1.5")
    androidTestImplementation("com.google.truth:truth:1.1.5")

    // Koin Test
    testImplementation(libs.koin.test)
    testImplementation(libs.koin.test.junit4)

    // Kotlin Reflection (테마 객체 프로퍼티 반사 열거 — memberProperties 기반 값 추출)
    testImplementation(kotlin("reflect"))
}