# ADR-0324: 앱 코드를 합친 뒤 Android 모듈은 내장 Kotlin 으로 컴파일하고 테스트 도구는 앱의 테스트 소스에 둔다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-12-28 |
| 이슈 | #65 |
| 관련 모듈 | 전 모듈 (빌드 설정), 테스트 체계 (테스트 도구의 자리 · 실행 환경 · 소스 검사) |
| 대체 | Supersedes [ADR-0320](ADR-0320-새Android모듈은AGP내장Kotlin으로컴파일하고테스트환경도구는전용모듈에둔다.md) · [ADR-0317](ADR-0317-공용테스트도구는타입의모듈에두고저장소전체소스검사는전용모듈에둔다.md) 의 Decision Outcome 1항의 여러 모듈이 쓰는 테스트 도구의 자리 · 4항 부분 대체 · [ADR-0319](ADR-0319-platform묶음을두고로깅을인터페이스와Android구현모듈로나눈다.md) 의 Decision Outcome 3항의 로깅 두 Gradle 모듈 · 5항 부분 대체 |

## Context

앱 코드는 Gradle 모듈 하나에 두기로 했고, `core` · `platform` 아래의 Gradle 모듈 10개를 `app` 으로 합쳤다. Gradle 모듈의 경계에 기대던 것들의 자리를 다시 정해야 했다.

- **Kotlin 컴파일 방식** — Android 라이브러리 모듈은 AGP 내장 Kotlin 으로, `app` 과 `benchmark` 는 옛 Kotlin Android 플러그인(`org.jetbrains.kotlin.android`)으로 컴파일했다. `gradle.properties` 는 내장 Kotlin 을 끄는 설정(`android.builtInKotlin=false`)과 그 짝인 새 DSL 을 끄는 설정(`android.newDsl=false`)을 두었다. 옛 플러그인이 새 DSL 과 맞지 않아서다. AGP 10 은 두 설정을 없앤다
- **테스트 도구의 자리** — 여러 모듈의 테스트가 쓰는 도구는 그 타입의 모듈의 test fixtures 에, 다루는 타입이 없는 테스트 환경 도구(Robolectric 공용 베이스 · SDK 설정)는 전용 모듈 `core/testing` 에 두었다. 합치면 테스트가 있는 Gradle 모듈이 `app` 하나가 된다
- **컴파일러가 하던 보장** — 문서 모델 · 레이아웃 · 로그 인터페이스는 순수 Kotlin 모듈이라 Android 를 쓰면 컴파일되지 않았다. `internal` 생성자는 다른 모듈에서 본문 키를 만들거나 렌더 스택을 조립 함수 밖에서 만드는 것을 막았다. 합치면 둘 다 컴파일러가 막지 않는다
- **옮긴 Robolectric 테스트의 환경** — 라이브러리 모듈의 테스트는 `android.app.Application` 으로 돌았고, `app` 에서는 매니페스트를 끄지 않은 테스트가 `TypenApplication`(시작 때 Koin 을 띄운다)으로 돈다

## Decision Drivers

- 없어질 설정을 남기지 않는다 — 설정이 있던 이유가 사라지면 함께 걷는다
- 합친 뒤에도 컴파일러가 막던 경계가 검사로 남는다. 보장이 한 커밋 동안이라도 끊기지 않는다
- 테스트 도구는 쓰는 곳에 둔다. 쓰는 곳이 하나면 따로 내보일 장치를 두지 않는다
- 앱의 단위 테스트는 하나의 환경 규칙을 따른다

## Considered Options

**Kotlin 컴파일**

- A: 이번에는 바꾸지 않는다. 합친 코드도 옛 플러그인으로 컴파일하고, 전환은 따로 한다
- B: 이번에 `app` · `benchmark` 를 내장 Kotlin 으로 바꾼다. 새 DSL 을 끄는 설정은 남기거나(B1) 함께 걷는다(B2)

**옮긴 Robolectric 테스트의 환경**

- A: `app` 의 기본 환경(`TypenApplication`)으로 돌리고 깨지는 테스트를 고친다
- B: 옮긴 테스트마다 `@Config(application = Application::class)` 를 달아 지금 환경을 지킨다
- C: `robolectric.properties` 에서 전역으로 `android.app.Application` 을 쓴다. `app` 의 기존 테스트 76개의 환경도 바뀐다

**테스트 도구의 자리**

- `app` 의 테스트 소스(`src/test`)에 합친다. `app` 에 test fixtures 를 두는 길도 있지만, 쓰는 곳이 `app` 의 테스트 하나라 따로 내보일 이유가 없다

## Decision Outcome

채택: Kotlin 컴파일 **B2**, 테스트 환경 **A** (사용자 확정).

1. Android 모듈(`app` · `benchmark`)은 AGP 내장 Kotlin 으로 컴파일한다. `gradle.properties` 에 내장 Kotlin 과 새 DSL 을 끄는 설정을 두지 않는다. JVM 대상은 `compileOptions` 를 따른다
2. Gradle 모듈은 `app` · `benchmark` · `source-gate` 셋이다. 앱에 들어가지 않는 것은 `benchmark` · `source-gate` 둘이고, 둘 다 앱의 코드를 쓰지 않는다. 허용하는 프로젝트 의존은 `source-gate` 의 test fixtures 를 테스트 구성에서 쓰는 것 하나다 — `source-gate` 의 `ModuleDependencyRuleTest` 가 빌드 파일로 검사한다
3. 테스트가 쓰는 도구(시험용 저장소 · 시험용 렌더러 · Robolectric 공용 베이스와 규칙)는 `app` 의 테스트 소스에 둔다. Robolectric 하네스 SDK 의 정본 `robolectric.properties` 는 `app/src/test/resources/` 하나다. 소스 텍스트를 다루는 도구는 지금처럼 `source-gate` 의 test fixtures 에 둔다
4. 앱의 단위 테스트는 `app` 의 기본 Robolectric 환경으로 돈다. 옮긴 테스트에 Application 을 따로 지정하지 않는다
5. 컴파일러가 하던 보장은 검사가 맡는다
   - 엔티티 층(문서 모델 · 레이아웃 · 로그 인터페이스)이 Android 를 쓰지 않는 것: 구조 검사의 `layer-direction`. 로그 인터페이스와 Android 구현의 구분도 Gradle 모듈이 아니라 배치표의 층과 이 규칙이 지킨다
   - 본문 키를 발급 자리 밖에서 만들지 않는 것: `source-gate` 의 `BodyKeySourceGateTest` 가 앱 main 전체를 본다
   - 렌더 스택을 조립 함수 밖에서 만들지 않는 것: `source-gate` 의 `RenderStackAssemblySourceGateTest` 의 생성 토큰
   - 그 밖의 `internal` 선언: 다른 모듈에서 쓰면 구조 검사의 `module-root` 가 잡는다. 앱의 `di` 와 진입점은 모든 모듈의 안쪽을 쓸 수 있으므로 막지 않는다
   - JDK API 수준은 앱의 나머지 코드와 같다 — 문서 모델 · 레이아웃 · 로그 인터페이스에 걸리던 순수 Kotlin 모듈의 `-Xjdk-release=11` 제한은 없어졌다(순수 Kotlin 모듈 `source-gate` 에는 남는다)
6. 소스 검사의 빈 스캔 하한은 남은 Gradle 모듈마다 그대로 둔다. 전체 개수의 하한으로는 작은 모듈 하나가 통째로 빠진 것을 알 수 없다

[ADR-0320](ADR-0320-새Android모듈은AGP내장Kotlin으로컴파일하고테스트환경도구는전용모듈에둔다.md) 의 결정(새 Android 모듈의 컴파일 방식 · 테스트 환경 도구의 전용 모듈 · 타입의 모듈에 두는 test fixtures)은 모두 이 결정으로 바뀐다. [ADR-0317](ADR-0317-공용테스트도구는타입의모듈에두고저장소전체소스검사는전용모듈에둔다.md) 에서는 1항의 여러 모듈이 쓰는 테스트 도구의 자리와 4항이 바뀌고, 소스 텍스트 도구와 저장소 전체 소스 검사를 `source-gate` 에 두는 것(1 · 2 · 3항의 나머지)은 그대로다. [ADR-0319](ADR-0319-platform묶음을두고로깅을인터페이스와Android구현모듈로나눈다.md) 에서는 로깅을 두 Gradle 모듈로 나누는 것(3항)과 앱에 들어가지 않는 모듈 셋(5항)이 바뀐다.

## Consequences

- (+) 컴파일 방식이 하나가 되고, AGP 10 이 없앨 설정이 저장소에 없다. 빌드 로그의 옛 variant API 경고도 사라졌다
- (+) 전체 단위 테스트의 벽시계가 줄었다 — 테스트 작업이 `app` 하나와 `source-gate` 하나가 되었다
- (+) 단위 테스트의 실행 환경 규칙이 `app` 의 규칙 하나다
- (−) `internal` 이 앱 안에서는 아무것도 막지 않는다. 지킬 이유가 있는 생성자는 소스 게이트가 덮지만, 예외 목록에 이미 그 이름의 줄이 있는 파일과 `di` · 진입점에서는 생성자 호출이 새 위반으로 드러나지 않는다
- (−) 기기에 없는 JDK API 를 쓰는 것을 컴파일러가 막던 범위가 줄었다. Android Lint 의 API 검사는 아직 CI 에 없다
- (−) 옮긴 Robolectric 테스트도 시작마다 `TypenApplication` 이 앱 전체의 Koin 그래프를 띄운다

## 근거 기록

- 이슈: [#65](https://github.com/Theia0382/typen/issues/65) (상위 [#44](https://github.com/Theia0382/typen/issues/44)) / commit: 74c0cd9f7 (내장 Kotlin) · cbc017c44 (경계를 소스 검사로) · d6d67398f (모듈 합치기)
- 내장 Kotlin 전환은 빌드 스크립트를 고치지 않고 `assembleDebug` · `:benchmark:assembleBenchmark` · `compileDebugAndroidTestKotlin` · 전체 단위 테스트를 통과했다. Kotlin 플러그인 판(2.2.10)과 클래스의 Kotlin 메타데이터는 그대로다
- 컴파일러 보장의 대체는 변이로 확인했다 — 엔티티 층 세 파일에 Android import 를 넣으면 `layer-direction` 의 새 위반이 셋 나고 어댑터 층 파일에 넣으면 나지 않는다, 앱의 화면 파일에서 `StrokeBodyKey("x")` 를 부르면 키 발급 게이트가, `di` 에서 `RenderStack(…)` 을 부르면 조립 게이트가 실패한다
- 옮긴 Robolectric 테스트는 `TypenApplication` 환경에서 Koin 을 두 번 시작하던 테스트 하나(`StuckComposeDispatcherRuleTest`)만 고치고 모두 통과했다
- 전체 단위 테스트(같은 호스트, 다른 세션의 테스트 워커 없음, 따뜻한 상태 3회의 중앙값): 합치기 전 116 s(892 클래스 · 7,552 테스트, 테스트 작업 11개) → 합친 뒤 86 s(886 클래스 · 7,537 테스트, 테스트 작업 2개). 테스트 수의 차이는 합치며 지운 검사(모듈 의존 규칙의 문서 모듈 검사 · 순수 Kotlin 모듈 목록 견본)와 불변 클래스 목록의 대조 테스트([ADR-0323](ADR-0323-Compose안정성은컴파일러의판정만쓴다.md))다
