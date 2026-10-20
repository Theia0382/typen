package com.starpiece.docunote.macrobenchmark

/**
 * 측정 대상 앱 식별 — 측정 앱 applicationId 와 `.dnote` MIME.
 *
 * 앱 쪽 값의 사본이다. 측정 APK 는 앱 코드를 참조하지 않는다. applicationId 는 `app/build.gradle.kts` 의
 * `benchmark` 빌드 유형(`applicationIdSuffix = ".benchmark"`), MIME 은 앱 manifest 의 외부 열기 필터 값이다.
 */
internal object TargetApp {
    const val PACKAGE = "com.starpiece.docunote.benchmark"
    const val DNOTE_MIME = "application/vnd.docunote.document+zip"
}
