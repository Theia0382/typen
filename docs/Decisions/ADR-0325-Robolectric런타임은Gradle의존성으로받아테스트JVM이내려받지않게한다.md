# ADR-0325: Robolectric 런타임은 Gradle 의존성으로 받아 테스트 JVM 이 내려받지 않게 한다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-12-29 |
| 이슈 | #56 |
| 관련 모듈 | 테스트 체계 (Robolectric 단위 테스트 전반 · `gradle/libs.versions.toml` · `app/build.gradle.kts`) |
| 대체 | — |

## Context

Robolectric 테스트는 흉내 내는 Android 플랫폼마다 런타임 jar(`org.robolectric:android-all-instrumented`, SDK 하나에 약 150 MB)가 필요하다. 이 결정 전에는 Robolectric 이 테스트 JVM 안에서 Maven Central 에서 그 jar 를 받아 `~/.m2` 에 두었다. 이 내려받기는 Gradle 의 저장소 · 재시도 설정과 Gradle 캐시를 쓰지 않는다.

CI(GitHub Actions)의 `build-test` job 은 2026-12-22 ~ 12-29 의 시도 23번 중 6번이 코드와 무관하게 실패했다. 6번 모두 Maven Central 에서 받다가 실패했고, HTTP 코드가 남은 5번은 429(요청 과다 거부)였다. 6번 중 4번은 Robolectric 이 테스트 중에 런타임을 받다가 실패한 것이다 — 테스트 클래스 31 ~ 345개가 시작하자마자 런타임 jar 를 받지 못해 실패했고, 메시지가 남은 3번은 `Failed to fetch maven artifact org.robolectric:android-all-instrumented:14-robolectric-10818077-i7` 였다. 런타임 캐시가 빗나간 실행에서만 일어났는데, 런타임과 무관한 빌드 파일을 해시하는 캐시 키 때문에 캐시는 거의 늘 빗나갔다.

Robolectric 에는 시스템 속성 `robolectric.dependency.dir` 이 있다. 이 속성을 주면 그 폴더에서만 jar 를 찾고 내려받는 경로를 아예 쓰지 않는다(`LegacyDependencyResolver` 가 `LocalDependencyResolver` 를 고른다). 폴더에 jar 가 없으면 `Path is not a file` 로 실패한다. 런타임의 판 문자열(SDK 34 는 `14-robolectric-10818077-i7`)의 정본은 Robolectric 의 `DefaultSdkProvider` 이고, 테스트가 쓰는 SDK 는 `robolectric.properties` 와 소스 게이트의 허용 목록이 정한다([ADR-0206](ADR-0206-Robolectric하네스SDK의전역설정단일정본과사유동반개별고정.md)).

## Decision Drivers

- 테스트 결과가 테스트 도중의 네트워크 상태에 달려 있으면 안 된다 — 코드와 무관한 실패가 merge 를 막는다
- 받을 것이 있으면 테스트 전에, 저장소 · 재시도 · 캐시를 관리하는 한 경로(Gradle)로 받는다
- 로컬과 CI 가 같은 경로로 돈다
- 런타임 선언이 테스트가 쓰는 SDK 와 어긋나면 조용히 지나가지 않는다

## Considered Options

- A: 런타임 jar 를 Gradle 의존성으로 선언해 테스트 작업 전에 받아 한 폴더에 모으고, `robolectric.dependency.dir` 로 그 폴더를 넘긴다. 로컬 · CI 공통
- B: CI 에만 테스트 전 단계를 두어 jar 를 받아(재시도 포함) 캐시하고, CI 에서만 `robolectric.dependency.dir` 을 준다. 로컬은 지금처럼 Robolectric 이 받는다
- C: 지금처럼 Robolectric 이 받게 두고, CI 캐시 키만 Robolectric 버전과 SDK 로 고치며 테스트 결과와 상관없이 저장한다

## Decision Outcome

채택: **A** (사용자 확정 — #56 Plan 게이트 D2).

1. 테스트가 쓰는 SDK 마다 런타임 jar 의 좌표를 버전 카탈로그(`gradle/libs.versions.toml`)의 묶음 `robolectric-runtime` 에 둔다. 판 문자열은 이 파일에만 적고, Robolectric 을 올릴 때 함께 고친다
2. `app` 의 빌드 설정이 그 묶음을 해석 전용 설정으로 받아 `app/build/robolectric-runtime/` 에 모으고, 단위 테스트 작업이 그 작업에 의존하며 시스템 속성 `robolectric.dependency.dir` 로 그 폴더를 받는다. 테스트 JVM 은 런타임을 내려받지 않는다
3. 묶음에 테스트가 쓰는 SDK 의 jar 가 없으면 그 SDK 의 테스트가 `Path is not a file` 로 실패한다. 이 실패가 어긋남을 알린다 — 좌표를 따로 대조하는 검사는 두지 않는다

B 는 판 문자열이 CI 설정에 들어가고, 로컬과 CI 의 런타임 경로가 갈린다. C 는 캐시가 빗나가는 실행(처음 실행 · 캐시 만료)에서 여전히 테스트 중에 받는다.

## Consequences

- (+) 테스트 JVM 에 내려받는 경로가 없다. 런타임은 Gradle 이 테스트 작업 전에 받고, CI 의 Gradle 캐시에 함께 들어간다 — 런타임만 따로 캐시하는 단계와 그 키가 필요 없다
- (+) 로컬과 CI 가 같은 선언을 따른다. 저장소가 정의하는 개발 환경(컨테이너 이미지)이 생겨도 같은 선언을 쓴다
- (−) 판 문자열을 Robolectric 밖에 한 번 더 적는다. Robolectric 을 올리면 함께 고쳐야 하고, 빠뜨리면 전체 단위 테스트가 그 SDK 에서 실패한다
- (−) 로컬은 이미 `~/.m2` 에 있는 런타임을 Gradle 캐시로 한 번 더 받고(SDK 둘에 약 292 MiB), worktree 마다 `app/build/robolectric-runtime/` 에 같은 크기의 사본을 둔다
- (−) 테스트가 더는 쓰지 않는 SDK 의 좌표가 남으면 실패하지 않고 그 jar 를 계속 받는다

## 근거 기록

- 이슈: [#56](https://github.com/Theia0382/typen/issues/56) / commit: 50698a016
