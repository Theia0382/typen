# ADR-0206: Robolectric 하네스 SDK 는 전역 설정 하나가 정본이고 개별 고정은 사유를 단 허용 목록만 둔다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-07 |
| 이슈 | DOCUNOTE-318 |
| 관련 모듈 | 테스트 체계 (Robolectric 단위 테스트 전반 · `app/src/test/resources/robolectric.properties`) |
| 대체 | — |

## Context

Robolectric 테스트가 흉내 내는 Android 플랫폼 버전(하네스 SDK)은 두 곳에서 정해진다 — 전역 설정 파일 `app/src/test/resources/robolectric.properties` 의 `sdk=` 와, 테스트 클래스 · 메서드의 `@Config(sdk = [...])` 고정이다. 개별 고정이 있으면 전역 값을 덮는다.

이 결정 전에는 하네스 SDK 가 사유 없이 두 갈래였다. Robolectric 테스트 202 파일이 클래스 고정 `sdk = [33]` 으로 SDK 33 에서, 고정이 없는 39 파일이 전역 `sdk=34` 로 SDK 34 에서 돌았다. 33 을 적은 곳은 애노테이션 209곳과 그 형태를 인용한 문서 주석 22곳, 모두 231곳이었다. 갈래를 가르는 기록된 사유는 "당시 Robolectric(4.11.1) 지원 상한 아래의 관행 고정" 하나였는데, Robolectric 4.17 은 SDK 23~37 을 지원하므로 그 사유는 사라졌다. 사유가 있는 개별 고정은 하나뿐이다 — Android 13(API 33) 미만에서만 앱이 복사 확인 Toast 를 띄우는 분기를 재는 메서드 고정 `sdk = [32]` 3곳.

전역 설정 주석은 "targetSdk 와 일치" 라고 적었지만 앱의 targetSdk 는 36 이었다. SDK 36 으로 올리는 실측에서는 테스트 JVM 에 JDK 내부 패키지 개방(`--add-opens` 9종)이 필요했고, 그 조건에서 새로 잡힌 결함은 0건이었다. 반면 클래스 소요 합계는 1,451 s → 1,798 s(+24%), 벽시계는 8분 2초 → 9분 22초로 늘었다(두 회 모두 JDK 25 · 직접 실행). 33 고정을 걷어 전역 34 하나로 모은 조건의 전체 실행은 추가 실패 0건이었고 소요도 늘지 않았다.

## Decision Drivers

- 같은 상수의 사본 231개와 사유 없는 두 갈래를 남기지 않는다 — 하네스 SDK 의 정본은 하나
- 특정 API 수준의 동작을 재야 하는 테스트는 그 테스트만 사유와 함께 고정할 수 있어야 한다
- 전체 단위 테스트 실행은 이후 모든 이슈가 매번 내는 비용이다 — 새로 잡는 것이 없는 비용을 상시로 늘리지 않는다
- JDK 내부 패키지 개방 같은 하네스 우회에 기대지 않는다

## Considered Options

- A: 현행 유지 — 클래스 고정 33 · 전역 34 · 분기 고정 32 그대로, 낡은 사유 문면만 고친다
- B: 클래스 고정 33 을 걷어내 전역 `robolectric.properties` 34 하나로 단일화하고, 분기 실측용 32 고정 3곳만 남긴다
- C: B 와 같이 단일화하되 전역을 36(= targetSdk · compileSdk)으로 올리고 테스트 JVM 에 `--add-opens` 를 더한다

## Decision Outcome

채택: **B** (사용자 확정 — DOCUNOTE-318 승인 게이트 ①).

1. Robolectric 하네스 SDK 의 정본은 `app/src/test/resources/robolectric.properties` 의 `sdk=` 한 줄이다. 이 파일은 테스트 리소스에 하나만 둔다(패키지 경로의 같은 이름 파일로 범위 고정을 만들지 않는다)
2. 클래스 · 메서드 단위 SDK 고정(`@Config` 의 `sdk` · `minSdk` · `maxSdk`)은 특정 API 수준의 프로덕션 분기를 재야 하는 경우에만 두고, 사유와 함께 소스 게이트의 허용 목록에 올린다. 허용 목록 밖의 고정은 소스 게이트가 실패시킨다
3. 전역 값은 34 다. targetSdk 와 맞추는 것을 원칙으로 두지 않는다 — 특정 API 수준의 동작은 2항으로 잰다

A 는 사유가 사라진 두 갈래와 사본 231개를 그대로 남긴다. C 는 하네스 플랫폼이 targetSdk 와 같아지지만 실측상 새로 잡는 결함이 없는데도 모든 전체 실행을 늘리고, JDK 내부 패키지 개방에 기댄다.

## Consequences

- (+) 하네스 SDK 를 바꾸는 곳이 한 줄이 되고, 개별 고정은 모두 사유가 붙은 예외로 보인다
- (+) 같은 갈래가 예시 주석 복사로 다시 생기는 경로를 소스 게이트가 막는다
- (−) 하네스가 targetSdk(36)보다 낮은 플랫폼에서 돈다 — API 35~36 에서 달라진 프레임워크 동작은 JVM 테스트로 관측되지 않고 실기기 검증이 메운다
- (−) 단일화 변경이 200여 파일에 걸친다(일회성)
- 귀결: 전역 값을 바꾸는 것은 모든 Robolectric 테스트의 거동을 바꾸는 결정이다 — 바꿀 때는 전체 실행으로 영향을 재고, 단위 테스트 정상 완주 기준선을 다시 잰다
- 귀결: SDK 를 고르는 `@Config` 속성이 새로 생기거나 허용 목록 사유가 사라지면 소스 게이트의 판정 범위 · 허용 목록을 함께 고친다

## 근거 기록

- 이슈: [DOCUNOTE-318](https://starpiecenet.atlassian.net/browse/DOCUNOTE-318) / 기점 commit: `1c055685f`(dev — 클래스 고정 33 · 전역 34 혼재)
- 실측 근거(이슈 Investigation): 전역 36 + `--add-opens` 9종 전체 실행 — 추가 수정 필요 0(32 고정 유지 시) · 클래스 소요 합계 1,798 s / 33 → 34 단일화 조건 전체 실행 — 추가 실패 0 · 클래스 소요 합계 1,451 s · 벽시계 8분 2초 / 개방 없이 36 — Robolectric 241 클래스 전멸(`SharedSecrets` 접근 거부)
- 확정 경로: 승인 게이트 ① D2 = B (2026-10-07)
- 관련 결정: [ADR-0205](ADR-0205-단위테스트JVM의빌드설정toolchain고정과property교차실행.md) (같은 이슈의 테스트 JVM 고정)
- 후속 기록 (2026-12-27): 하네스 SDK 의 정본인 `robolectric.properties` 가 `core/testing/src/main/resources/` 로 갔다. 모든 모듈의 Robolectric 테스트가 이 파일 하나를 읽는다([#47](https://github.com/Theia0382/typen/issues/47), commit: f07da61c2)
- 후속 기록 (2026-12-28): 앱 코드를 Gradle 모듈 하나로 합치며 `robolectric.properties` 가 `app/src/test/resources/` 로 갔다. 전역 정본이 이 파일 하나인 것은 그대로다([#65](https://github.com/Theia0382/typen/issues/65), commit: d6d67398f)
