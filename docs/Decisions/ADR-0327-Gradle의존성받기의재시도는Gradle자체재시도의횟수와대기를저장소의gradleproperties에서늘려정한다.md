# ADR-0327: Gradle 의존성 받기의 재시도는 Gradle 자체 재시도의 횟수와 대기를 저장소의 gradle.properties 에서 늘려 정한다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-12-31 |
| 이슈 | #74 |
| 관련 모듈 | 저장소 구성 (`gradle.properties` — 모든 Gradle 실행의 의존성 받기), CI |
| 대체 | — |

## Context

CI 가 Maven Central 에서 의존성을 받다가 HTTP 429(요청 과다 거부)로 실패하는 일이 되풀이됐다. 표준 개발 환경으로 옮긴 뒤 첫 `main` 실행은 Gradle 캐시가 비어 있었는데, Robolectric 런타임 jar 에 429 를 받고 테스트 전에 `BUILD FAILED in 1m 24s` 로 끝났다. 캐시가 비거나 빠진 것이 있을 때마다 이 위험이 돌아온다.

Gradle 9.6 은 의존성 받기의 일시적 오류를 이미 다시 시도한다. 메타데이터(POM · module) 와 jar 받기가 모두 같은 처리(`ErrorHandlingModuleComponentRepository`)를 거치고, HTTP 408 · 429 · 5xx 와 소켓 오류 · 시간 초과를 일시적 오류로 본다. 받기 요청 하나만 다시 하므로 테스트는 다시 돌지 않는다. 다만 기본값이 시도 3번, 첫 대기 1초(그 뒤 두 배)라, 3초 안에 풀리지 않는 거부는 넘기지 못한다. 마지막 시도까지 실패하면 그 빌드 동안 저장소를 끈다.

횟수와 대기는 Gradle 의 내부 시스템 속성 `org.gradle.internal.repository.max.tentatives` · `org.gradle.internal.repository.initial.backoff`(ms)가 정한다. 공개 API 가 아니라 Gradle 을 올리면 이름이 바뀔 수 있고, 바뀌면 오류 없이 기본값으로 돈다.

## Decision Drivers

- 받을 것은 저장소 · 재시도 · 캐시를 관리하는 한 경로(Gradle)로 받는다([ADR-0325](ADR-0325-Robolectric런타임은Gradle의존성으로받아테스트JVM이내려받지않게한다.md))
- 테스트 실패를 다시 돌려 가리지 않는다 — 다시 하는 것은 받기뿐이어야 한다
- 로컬 검사와 CI 가 같은 방식으로 돈다([ADR-0326](ADR-0326-개발환경은저장소의이미지정의로정하고로컬검사와CI가매번빌드해쓴다.md)). Maven Central 의 거부는 개발 기기에도 온다

## Considered Options

재시도를 둘 자리

- A: Gradle 자체 재시도의 횟수와 대기를 늘린다 — 메타데이터 · jar · 플러그인 받기 전부, 모든 Gradle 실행에 걸린다. 새 코드가 없다. 내부 속성에 기댄다
- B: CI 에 의존성만 받는 단계를 두고 그 단계를 셸에서 다시 돌린다 — 대기를 분 단위로 줄 수 있지만, Gradle 에 "모든 작업이 쓸 의존성을 받기만 하는" 내장 작업이 없어 새로 써야 하고, 그 작업이 빠뜨린 의존성은 테스트 단계에서 재시도 없이 받는다
- C: A 와 B 를 함께

재시도를 적용할 범위

- A: 프로젝트 `gradle.properties` 의 `systemProp` — 이 저장소를 빌드하는 모든 곳(표준 환경 · CI · 호스트 빌드 · IDE)
- B: CI 의 Gradle 명령 인자에만 — 로컬은 기본값
- C: 표준 개발 환경 이미지의 `GRADLE_OPTS` 에만 — 호스트 빌드 · IDE 는 기본값

## Decision Outcome

채택: 자리 **A** · 범위 **A** (사용자 확정 — #74 Plan 게이트).

1. 의존성 받기의 재시도는 Gradle 자체 재시도를 쓰고, 프로젝트 `gradle.properties` 에서 `org.gradle.internal.repository.max.tentatives=6` · `org.gradle.internal.repository.initial.backoff=2000` 으로 늘린다 — 대기는 2초부터 두 배씩, 마지막 시도까지 합계 약 1분이다
2. 값의 정본은 `gradle.properties` 다. 그 자리의 주석이 재시도 대상 · 대기 규칙 · 내부 속성이라 Gradle 을 올릴 때 이름을 확인해야 한다는 것을 적는다

B(받기 단계)는 받기 경로가 Gradle 밖에 하나 더 생기고, 단계가 덮지 못한 의존성은 여전히 재시도 없이 받는다. 범위 B · C 는 로컬과 CI 의 받기 방식이 갈린다 — ADR-0325 가 CI 에만 받기 단계를 두는 안을 기각한 이유와 같다.

## Consequences

- (+) 모든 Gradle 실행의 받기가 일시적 오류를 약 1분까지 견딘다. 테스트는 다시 돌지 않는다
- (+) 받기 경로가 Gradle 하나로 남는다
- (−) 거부가 1분보다 오래 이어지면 여전히 실패한다. Gradle 은 `Retry-After` 를 보지 않는다
- (−) 내부 속성이라 Gradle 을 올리며 이름이 바뀌면 조용히 기본값(3번 · 1초)으로 돌아간다. 막는 것은 설정 옆 주석뿐이다
- (−) 네트워크가 없는 기기에서 받을 것이 있으면, 연결 거부를 다시 시도해 실패까지 최대 약 1분 걸린다(DNS 실패는 다시 시도하지 않는다, `--offline` 이면 받지 않는다)
- (−) 이미지 빌드의 받기(Docker Hub · dl.google.com · static.rust-lang.org · crates.io)와 cargo 의 crate 받기는 덮지 않는다

## 근거 기록

- 이슈: [#74](https://github.com/Theia0382/typen/issues/74) / commit: ebc49aeb8 (재시도 설정)
- 확인: 로컬 HTTP 서버로 jar 받기의 처음 k 번을 실패시킨 Gradle 9.6.0 실행 — 429 를 5번 받으면 2 · 4 · 8 · 16 · 32초를 기다린 6번째에 성공, 6번 받으면 실패, 설정 없이 3번 받으면 실패(기본값), 503 한 번 · 응답 없이 끊긴 연결 다섯 번은 성공
