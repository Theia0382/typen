import org.gradle.api.Project

/**
 * 표준 개발 환경의 표지 — `tools/dev-env/run.sh` 가 컨테이너에 넣는 환경 변수 `TYPEN_DEV_ENV` 의 값이다. 컨테이너 밖에서는 빈 문자열이다.
 * 값의 종류와 뜻의 정본은 그 스크립트의 머리 주석이다.
 *
 * Gradle 의 provider 로 읽으므로 configuration cache 의 입력이 된다 — 다른 값으로 구성한 결과를 다시 쓰지 않는다.
 */
val Project.devEnv: String get() = providers.environmentVariable("TYPEN_DEV_ENV").getOrElse("")
