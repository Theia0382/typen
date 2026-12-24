# ADR-0205: 단위 테스트 JVM 은 빌드 설정의 Java toolchain 으로 고정하고 property 로 한 실행만 다른 JDK 로 돌린다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-07 |
| 이슈 | DOCUNOTE-318 |
| 관련 모듈 | 테스트 체계, 빌드 결선 (`app/build.gradle.kts` 단위 테스트 설정), 에이전트 운영 절차 (testing skill) |
| 대체 | — |

## Context

JVM 단위 테스트 중 Robolectric 테스트는 테스트 JVM 이 적재하는 JDK 클래스를 Robolectric 샌드박스가 바이트코드 수준에서 읽고 계측한다. 그래서 테스트 JVM 의 JDK 메이저 버전이 Robolectric(과 그 안의 ASM)이 아는 범위를 넘으면, 하네스가 클래스를 읽지 못해 Robolectric 테스트 전체가 실패한다. 실측: Robolectric 4.11.1(ASM 9.6) + JDK 25 에서 전체 627 클래스 · 5,701 테스트 중 Robolectric 241 클래스 1,910 건이 모두 같은 지점(`ClassReader` 의 `Unsupported class file major version 69`)에서 실패했고, Robolectric 을 쓰지 않는 386 클래스는 모두 통과했다.

개발 호스트(Fedora 44)의 배포판 JDK 는 25 뿐이다. 이 결정 전에는 코드 저장소에 JDK 고정이 없었고(`gradle.properties` 의 `org.gradle.java.home` 없음, Gradle Daemon JVM criteria 파일 없음, toolchain 선언 없음), 에이전트 운영 절차(testing skill)의 셸 스크립트가 `JAVA_HOME` 을 Temurin 21 로 바꿔 Gradle 을 띄우는 방식으로만 테스트 JVM 을 21 에 묶었다. 이 고정은 비공개 절차에만 있어 직접 `./gradlew` · IDE 실행에는 적용되지 않았다.

Robolectric 4.17(ASM 9.10.1)로 올리면 JDK 21 · 25 모두에서 같은 결과로 통과한다. 남는 질문은 "테스트 JVM 의 JDK 를 어디에 무엇으로 고정하는가" 이다. 고정이 없으면 테스트 JVM 은 Gradle 을 띄운 JDK 를 따른다(Android Gradle 플러그인의 기본값 — toolchain 을 정하지 않으면 단위 테스트는 Gradle 을 실행하는 JDK 로 돈다). 배포판 업그레이드가 그 JDK 를 예고 없이 바꾸고, 바뀐 JDK 를 하네스가 못 읽으면 이번과 같은 전멸이 원인이 간접적인 모습(ASM 오류)으로 드러난다.

## Decision Drivers

- 문제가 생기는 바로 그 JVM(Robolectric 이 도는 테스트 JVM)을 고정한다
- 고정의 정본은 공개 저장소의 빌드 설정 한 곳에 두고, 모든 호출 경로(에이전트 절차 · 직접 `./gradlew` · IDE)에 같이 적용한다
- 다른 JDK 로 한 번 돌려 보는 교차 확인(JDK 회귀 확인, 다음 JDK 전환 전 사전 점검)을 커밋 대상 파일 편집 없이 한다
- 맞는 JDK 가 없으면 조용히 다른 JDK 로 떨어지지 않고 멈춘다
- 앱 산출물의 결정론은 바이트코드 대상(Java 11)이 이미 보장하므로 컴파일 JVM 까지 묶을 필요는 없다

## Considered Options

- A: 고정 제거 — 호스트 기본 JDK 를 그대로 쓴다
- B: 에이전트 운영 절차의 셸 고정을 JDK 25 로 바꾼다
- C: 코드 저장소에 Gradle Daemon JVM criteria(`gradle/gradle-daemon-jvm.properties`, `toolchainVersion=25`)를 두어 daemon · 컴파일 · 테스트 JVM 을 모두 고정한다
- D: 빌드 설정의 단위 테스트 태스크에서 `javaLauncher` 를 Java toolchain(기본 25)으로 고정하고, Gradle property `docunote.unitTest.jdk` 로 덮을 수 있게 한다

## Decision Outcome

채택: **D** (사용자 확정 — DOCUNOTE-318 승인 게이트 ①).

1. 단위 테스트 태스크의 테스트 JVM 은 `app/build.gradle.kts` 단위 테스트 설정의 Java toolchain 이 정한다. 기본 메이저 버전과 property 이름(`docunote.unitTest.jdk`)의 정본은 그 빌드 설정이며, 다른 문서는 값을 옮겨 적지 않는다
2. property 를 준 실행 한 번만 다른 JDK 로 돈다. toolchain 자동 내려받기 resolver 는 두지 않는다 — 맞는 JDK 가 설치되어 있지 않으면 toolchain 탐지 실패로 테스트 태스크 전에 멈춘다
3. 테스트 태스크는 실행마다 실제로 쓴 테스트 JVM(버전 · 설치 경로)을 빌드 로그에 남긴다
4. Gradle daemon · 컴파일 JVM 은 고정하지 않는다 — 호스트 기본 JDK 를 따른다

A 는 배포판 업그레이드가 테스트 JVM 을 예고 없이 바꾼다. B 는 고정이 비공개 절차에만 있어 직접 `./gradlew` · IDE 가 갈라질 수 있다. C 는 결정론은 D 와 같지만 criteria 가 `JAVA_HOME` · `org.gradle.java.home` 보다 우선해, 다른 JDK 로 한 번 돌리려면 커밋 대상 파일을 고쳐야 한다. D 는 고정 대상을 테스트 JVM 으로 좁히고 교차 실행을 property 하나로 연다. 기존 단위 테스트 격리 설정(`docunote.unitTest.forkEvery` · `docunote.unitTest.maxParallelForks`)과 같은 형식이다.

## Consequences

- (+) 테스트 JVM 의 JDK 가 공개 빌드 설정 한 곳에서 정해지고 모든 호출 경로에 적용된다
- (+) `-Pdocunote.unitTest.jdk=<버전>` 한 번으로 다른 JDK 회귀 확인 · 다음 JDK 전환 점검을 한다
- (+) 맞는 JDK 가 없으면 원인이 바로 보이는 실패(toolchain 탐지 실패)로 멈춘다
- (−) daemon · 컴파일 JVM 은 호스트 기본 JDK 를 따른다 — 호스트 JDK 가 Gradle · Kotlin 이 못 도는 버전으로 바뀌면 그때 빌드가 실패한다(산출물 바이트코드는 Java 11 고정이라 바뀌지 않는다)
- (−) 배포판 업그레이드로 고정한 메이저 버전이 사라지면 빌드 설정의 기본값을 손으로 올려야 한다
- 귀결: 이 고정이 있는 브랜치에서 에이전트 운영 절차는 테스트 JVM 의 JDK 를 따로 정하지 않고 빌드 설정을 가리킨다
- 귀결: 테스트 JVM 의 JDK 는 단위 테스트 정상 완주 기준선의 측정 조건이다 — 기본값을 바꾸면 기준선을 다시 잰다(테스트 실행 정책)

## 근거 기록

- 이슈: [DOCUNOTE-318](https://starpiecenet.atlassian.net/browse/DOCUNOTE-318) / 기점 commit: `1c055685f`(dev — 고정 없음 · Robolectric 4.11.1)
- 실측 근거(이슈 Investigation): JDK 25 + 4.11.1 전체 실행 실패 1,910 · 원인 1종 / 4.17 에서 JDK 25 · 21 모두 실패 1(하네스 동작 변화를 감시하는 탐침) / daemon criteria 21 이 테스트 JVM 까지 고정함 / 테스트 태스크 toolchain(기본 21)에서 daemon 25 인데 4.11.1 통과, 같은 빌드에 property 25 를 주면 22/22 실패 — 테스트 JVM 만 property 로 갈림
- 확정 경로: 승인 게이트 ① D1 = D (2026-10-07)
- 관련 결정: [ADR-0144](ADR-0144-단위테스트클래스당JVM격리와외부워치독hang상한.md) (단위 테스트 클래스당 JVM 격리 — 같은 단위 테스트 설정의 property 형식)
- 후속 기록 (2026-12-24): 단위 테스트 설정의 정본이 `app/build.gradle.kts` 에서 모든 모듈이 함께 쓰는 `build-logic/src/main/kotlin/typen.unit-test.gradle.kts` 로 옮겨졌다([#46](https://github.com/Theia0382/typen/issues/46)). 이 이동으로 바뀐 것은 자리뿐이다
