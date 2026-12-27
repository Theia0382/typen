// 단위 테스트 JVM 의 공통 설정 — 모든 모듈의 Test 작업에 건다(Android 모듈의 단위 테스트 작업도 Test 다).
// 병렬 수 · 재사용 · JDK 기본값과 property 이름의 정본은 이 파일이다. 한 모듈에만 필요한 입력 · system property 는 그 모듈의
// 빌드 파일에 둔다. 정책의 이유는 QA 문서 "테스트 실행 정책".

plugins {
    jacoco
    `jvm-toolchains`
}

val toolchains = extensions.getByType<JavaToolchainService>()

tasks.withType<Test>().configureEach {
    maxHeapSize = "2048m"  // OOM 방지
    jvmArgs("-XX:MaxMetaspaceSize=512m")

    // 테스트 JVM 은 병렬 수만큼 띄워 끝까지 이어 쓴다 — Robolectric 환경을 JVM 마다 한 번만 준비한다. 클래스가 남긴 상태는
    // core/testing 의 BaseTest 가 치운다. 클래스 사이 오염이 의심되면 forkEvery=1 로 클래스마다 새 JVM 을 띄워 비교한다(결과가
    // 달라지면 오염이다). 병렬 수는 병렬 세션 시 property 로 낮춘다.
    forkEvery = providers.gradleProperty("typen.unitTest.forkEvery").map(String::toLong).getOrElse(0L)
    maxParallelForks = providers.gradleProperty("typen.unitTest.maxParallelForks").map(String::toInt).getOrElse(4)

    // 테스트 JVM 의 JDK — Robolectric 은 테스트 JVM 의 JDK 클래스를 바이트코드로 읽고 계측하므로, 어느 JDK 로 도느냐에 따라
    // 하네스 호환이 갈린다. 그래서 daemon 이나 셸의 JDK 를 따르지 않고 여기서 고정한다. property 로 그 실행 하나만 다른 JDK 로
    // 돌릴 수 있다(교차 확인 · 다음 JDK 전환 전 점검). 설치된 JDK 만 탐지하고 자동 내려받기는 두지 않는다 — 맞는 JDK 가 없으면
    // 테스트 전에 빌드가 멈춘다.
    val unitTestJdk = providers.gradleProperty("typen.unitTest.jdk").map(String::toInt).getOrElse(25)
    javaLauncher.set(toolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(unitTestJdk)) })
    // 그 실행의 테스트 JVM 을 로그에 남긴다 — 결과가 어느 JDK 로 돈 것인지의 증거다.
    // 태스크 자신의 launcher 만 읽는다(configuration cache 직렬화 제약은 아래 gc 주석과 같다).
    doFirst {
        val metadata = (this as Test).javaLauncher.get().metadata
        logger.lifecycle("단위 테스트 JVM: ${metadata.javaRuntimeVersion} (${metadata.installationPath})")
    }

    // Heap Dump 자동 생성 (OOM 발생 시)
    val heapDumpDir = layout.buildDirectory.dir("test-results/heap-dumps").get().asFile
    jvmArgs(
        "-XX:+HeapDumpOnOutOfMemoryError",
        "-XX:HeapDumpPath=$heapDumpDir/java_pid%p.hprof",
    )

    // GC 로깅 — fork(워커)마다 별도 파일로 분리한다(그 실행의 워커 수 = 이 디렉터리의 파일 수). 디렉터리는 실행 시작 시 비우고
    // 새로 만들어 이전 실행분이 누적되지 않는다. doFirst 클로저는 구성 시점에 계산한 File 만 캡처한다 (project 캡처는
    // configuration cache 직렬화를 깨뜨린다).
    val gcLogDir = layout.buildDirectory.dir("test-results/gc").get().asFile
    doFirst {
        gcLogDir.deleteRecursively()
        gcLogDir.mkdirs()
    }
    jvmArgs("-Xlog:gc*:file=$gcLogDir/gc-%p.log:time,level,tags")

    // JaCoCo 계측은 앱 패키지로 한정한다. 리포트(루트의 jacocoTestReport)가 앱 클래스만 대상으로 하므로 라이브러리 · Robolectric
    // 클래스 계측은 쓰이지 않는 비용이다
    configure<JacocoTaskExtension> {
        includes = listOf("com.starpiece.typen.*")
        isIncludeNoLocationClasses = true
        excludes = listOf("jdk.internal.*")
    }
}
