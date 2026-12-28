# ADR-0320: 새 Android 모듈은 AGP 내장 Kotlin 으로 컴파일하고 테스트 환경 도구는 전용 모듈에 둔다

| 항목 | 내용 |
|---|---|
| 상태 | Superseded by [ADR-0324](ADR-0324-앱코드를합친뒤Android모듈은내장Kotlin으로컴파일하고테스트도구는앱의테스트소스에둔다.md) |
| 결정일 | 2026-12-27 |
| 이슈 | #47 |
| 관련 모듈 | 테스트 체계 (Robolectric 공용 베이스와 도구), Android 라이브러리 모듈의 빌드 설정 |
| 대체 | [ADR-0317](ADR-0317-공용테스트도구는타입의모듈에두고저장소전체소스검사는전용모듈에둔다.md) 의 Decision Outcome 1항(다루는 타입이 없는 테스트 환경 도구의 자리) 부분 대체 |

## Context

앱에서 Android 라이브러리 모듈을 처음 나누면서 두 가지를 정해야 했다.

**Kotlin 을 컴파일하는 방법.** `app` 은 AGP 의 내장 Kotlin 을 끄고(`android.builtInKotlin=false`) Kotlin Android 플러그인(`org.jetbrains.kotlin.android`)을 쓴다. 이 설정은 AGP 10 에서 없어진다. 이 구성에서는 Android 모듈의 test fixtures 에 Kotlin 파일을 두어도 컴파일하는 작업이 없다. 빌드는 성공하고 산출물에 클래스가 0개다.

**Robolectric 테스트의 공용 베이스.** 모든 Robolectric 테스트는 `BaseTest` 를 상속한다. main Looper · Koin · MockK · Compose 디스패처에 남은 상태를 테스트마다 치우는 도구다. 여러 모듈이 쓰는 테스트 도구는 "다루는 타입의 모듈에 test fixtures 로 둔다"는 규칙이 있는데, `BaseTest` 는 이 앱의 어느 타입도 다루지 않아 자리가 나오지 않는다.

## Decision Drivers

- 새 모듈의 테스트 도구를 Kotlin test fixtures 로 둘 수 있다
- 없어질 방식을 새 모듈에 늘리지 않는다
- 모듈을 나누는 일과 `app` 의 빌드 방식을 바꾸는 일을 섞지 않는다
- 어느 Android 모듈의 테스트도 상관없는 모듈에 기대지 않고 공용 베이스를 쓴다

## Considered Options

**Kotlin 컴파일**

- A: 새 Android 모듈만 내장 Kotlin 으로 한다. `app` 과 `benchmark` 는 그대로 둔다. 실험 옵션 없이 test fixtures 가 되지만, 한동안 두 방식이 함께 있다
- B: `app` 과 `benchmark` 까지 지금 바꾼다. 방식이 하나가 되지만, 모듈을 나누는 일과 관계없는 변경이 앱 빌드에 들어간다
- C: 지금 플러그인에 실험 옵션(`android.experimental.enableTestFixturesKotlinSupport`)을 켠다. 모든 모듈의 방식이 지금과 같지만, 옵션이 꺼지면 test fixtures 가 조용히 빠지고 AGP 10 전에 새 모듈까지 다시 바꿔야 한다

**공용 베이스의 자리**

- D: 가장 아래 Android 모듈의 test fixtures. 모듈이 늘지 않지만, 그 모듈을 쓰지 않는 모듈의 테스트도 의존해야 한다
- E: 테스트 환경 도구만 담는 모듈 `core/testing`. 앱에 들어가지 않는 모듈이 하나 는다

## Decision Outcome

채택: **A · E** (사용자 확정).

1. 새 Android 모듈은 AGP 내장 Kotlin 으로 컴파일한다. 설정은 `build-logic` 의 `typen.android-library` 하나에 있고, 모듈의 빌드 파일은 이것을 적용한다. `app` 과 `benchmark` 는 지금 방식을 쓴다
2. 다루는 타입이 없는 테스트 환경 도구(`BaseTest` 와 그것이 거는 규칙)는 `core/testing` 의 `src/main` 에 둔다. Robolectric 의 SDK 를 정하는 `robolectric.properties` 도 이 모듈의 리소스 하나뿐이다. 다른 모듈은 테스트 구성에서만 의존한다
3. 다루는 타입이 있는 도구는 [ADR-0317](ADR-0317-공용테스트도구는타입의모듈에두고저장소전체소스검사는전용모듈에둔다.md) 대로 그 타입의 모듈에 test fixtures 로 둔다. 소스 텍스트를 다루는 도구의 자리(`source-gate`)도 그대로다

전용 모듈이라 다른 모듈에 내보일 것이 도구뿐이므로 test fixtures 가 아니라 `src/main` 에 둔다.

## Consequences

- (+) Android 모듈에서도 Kotlin test fixtures 를 쓴다. 모듈의 `internal` 을 제품 코드로 공개하지 않고 시험용 조립 함수만 내보일 수 있다
- (+) Robolectric 테스트의 정리 규칙과 SDK 설정이 모든 모듈에서 하나다
- (−) `app` 과 새 모듈의 컴파일 산출물 자리가 다르다. 산출물을 읽는 도구(테스트 집계 · 커버리지)는 두 자리를 모두 알아야 한다
- (−) 커버리지 실행 기록의 자리도 다르다. 라이브러리 모듈의 기록이 보고서에서 빠졌는데 대상 줄 수는 그대로여서 드러나지 않았다. 테스트를 돌린 모듈의 클래스나 기록이 없으면 보고서 작업이 멈추게 했다
- (−) `app` 과 `benchmark` 를 내장 Kotlin 으로 바꾸는 일이 남는다. AGP 10 으로 올리기 전에 해야 한다

## 근거 기록

- 이슈: [#47](https://github.com/Theia0382/typen/issues/47) (상위 [#44](https://github.com/Theia0382/typen/issues/44)) / commit: 7a911253c (공통 빌드 설정) · f07da61c2 (`core/testing`) · 4585a22d1 (커버리지 실행 기록의 자리)
