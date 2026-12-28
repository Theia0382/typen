# ADR-0272: 로그는 로깅 포트와 Android 구현 객체 하나로 내고 비디버그 빌드는 info 이상을 낸다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome 1항의 화면 쪽이 Android 구현 객체를 직접 부르는 것과 2항의 생성자 기본값을 무동작 구현으로 두는 것 — [ADR-0321](ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) 로 부분 대체) |
| 결정일 | 2026-10-16 |
| 이슈 | DOCUNOTE-315 |
| 관련 모듈 | DI·로깅 기반 (로깅 포트 · Android 구현 · 컨테이너 로거), 저장·직렬화 · Library (data 로그 발신자), Handwriting · Shape · Image (ViewModel 로그 발신자), UI 조립 · Export · Image · Library (presentation 로그 호출) |
| 대체 | — |

## Context

앱의 로그 수단이 두 갈래였다. domain 과 application 일부는 Android 비의존 로깅 포트(`Logger`)를 생성자로 받아 쓰고, 포트의 Android 구현은 error 만 비디버그 빌드에 내보냈다. 나머지 41 파일 246곳(data 77 · application 43 · presentation 126)은 플랫폼 로그(`android.util.Log`)를 직접 불렀고, 그중 110곳은 디버그 가드가 없어 release 와 측정 빌드(benchmark — `BuildConfig.DEBUG` 거짓)에서도 실행됐다. data 는 77곳 가운데 75곳이 가드 없이 실행됐고 디버그 수준 로그 13곳도 그중에 있었다. release 빌드는 코드 축소가 꺼져 있어 로그를 걷어내는 단계도 없다. Koin 컨테이너 로거는 빌드와 무관하게 DEBUG 수준이라 인스턴스 해석마다 로그를 냈다.

그래서 같은 수준의 로그가 어느 계층에서 어떤 수단으로 남기느냐에 따라 release 에 나가기도 하고 안 나가기도 했다. 원인은 계층별 로깅 수단과 빌드별 출력 규칙이 정해지지 않아, 출력 규칙이 포트의 Android 구현 한 곳이 아니라 호출 자리마다 흩어진 것이다. 포트의 `warning` 은 예외 인자가 없어, 예외를 싣는 경고(data 24곳)는 포트로 옮길 수도 없었다.

presentation 은 포트의 Android 구현이 사는 계층이고, 직접 호출 파일 27개 가운데 DI 가 만드는 클래스는 6개뿐이다. 나머지는 Composable · `object` · 최상위 함수 · Activity 라 생성자 주입 경로가 없고, Composable 이 Koin 전역 컨텍스트를 직접 조회하는 것은 소스 게이트로 금지돼 있다.

## Decision Drivers

- 빌드별 출력 규칙을 코드 한 곳에 두어, 규칙을 바꿀 때 고칠 곳이 하나여야 한다
- data · application · domain 은 presentation 을 import 하지 않는다(레이어 방향) — 이 세 계층에 쓸 수 있는 수단은 domain 의 포트뿐이다
- presentation 의 주입 경로 없는 자리(Composable · `object` · 최상위 함수)에 새 주입 경로를 만드는 비용
- 앱은 원격 로그 수집이 없는 로컬 전용이라 release 로그는 adb · bugreport 로만 보인다 — 복구 가능한 실패(인덱스 손상 백업 · 사이드카 읽기 실패 등)의 현장 흔적과, 경고에 실리는 경로 · SAF URI 의 노출이 맞선다
- 측정 빌드는 디버그 로그를 내지 않는다는 기존 결정([ADR-0235](ADR-0235-프레임시간측정은Macrobenchmark와비디버그profileable측정빌드로한다.md))을 지킨다

## Considered Options

presentation 의 로깅 수단:
- A: 정적 로그 진입점 — `presentation/logging` 의 Android 구현 객체 하나만 플랫폼 로그를 참조하고, presentation 은 그 객체를 직접 부른다
- B: 직접 호출 유지 + 가드 게이트 — 플랫폼 로그를 계속 부르되 error 외 호출을 디버그 가드 안에 두도록 소스 게이트로 강제한다. 출력 규칙이 포트 구현과 가드 게이트 두 곳에 남는다
- C: 포트 주입 — presentation 도 생성자 · 파라미터 · CompositionLocal 로 포트를 받는다. 주입 경로 신설과 시그니처 변경이 가장 넓다

비디버그 빌드(release · 측정 빌드)의 출력 수준:
- A: error 만 — 현행 포트 계약 그대로
- B: warning · error
- C: info · warning · error — Android `Log` 문서의 관례(info · warning · error 는 남긴다)와 같다

정적 진입점의 형태(A 채택 시):
- 포트 구현을 `object` 로 바꿔 진입점을 겸하게 한다
- 별도 진입점 객체를 두고 포트 구현이 그것에 위임한다 — 같은 일을 두 이름이 한다

## Decision Outcome

채택: presentation 수단 A, 비디버그 출력 C, 진입점은 포트 구현 객체가 겸한다.

1. 플랫폼 로그를 참조하는 코드는 `presentation/logging/AndroidLogger.kt` 한 파일뿐이다. 그 파일의 `AndroidLogger` 는 로깅 포트를 구현하는 `object` 이고, presentation 은 이 객체를 직접 부른다
2. domain · data · application 의 로그 발신자는 로깅 포트를 생성자로 받는다. DI 가 만드는 발신자는 실 구현을 DI 결선에서 받는다 — 이 결정으로 포트를 받게 된 data 저장소 · 직렬화기 · 파일 연산과 세 ViewModel 은 생성자 기본값을 무동작 구현으로 두고(결선 누락은 소스 게이트가 잡는다), 기본값 없이 받는 기존 발신자는 그대로 둔다. 소유 클래스가 안에서 만드는 구성요소는 기본값 없이 받는다
3. 빌드별 출력 하한은 같은 파일의 상수 하나다 — 디버그 빌드는 모든 수준, 비디버그 빌드는 info 이상을 플랫폼 로그로 낸다. 출력 여부는 수준으로만 정하며, info 이상의 호출을 디버그 가드 안에 두지 않는다. 디버그 가드는 debug 이하 로그의 문자열 조립 비용을 피할 때만 쓴다
4. Koin 컨테이너 로거 수준은 같은 하한을 따른다 — 디버그 빌드 DEBUG, 비디버그 빌드 INFO
5. 포트의 `warning` · `debug` 는 `error` 와 같이 선택 예외 인자를 받는다

출력 규칙이 코드 한 곳에 모이는 것이 목적이고, A 는 그 일을 주입 경로 없이 한다. B 는 규칙이 두 곳에 남고, C 는 같은 효과에 비해 변경 면이 가장 크다. 비디버그 출력은 사용자가 C 를 택했다 — 복구 가능한 실패의 흔적을 release 에 남긴다.

## Consequences

- (+) 빌드별 출력 규칙(하한 상수)과 플랫폼 로그 참조가 한 파일에 있다. 하한을 바꾸면 모든 계층의 로그와 Koin 로그가 함께 바뀐다
- (+) data · application 의 로그를 순수 JVM 테스트에서 기록용 포트 구현으로 단언할 수 있다
- (+) release 와 측정 빌드에서 debug 이하 로그가 수단과 무관하게 나가지 않는다 — data 의 가드 없는 디버그 로그(절대 경로를 싣는 것 포함)와 Koin 의 해석 로그가 사라진다. 측정 빌드가 디버그 로그를 내지 않는다는 ADR-0235 의 귀결이 계속 성립한다
- (+) 예외를 싣는 경고 · 디버그 로그도 포트와 Android 구현 객체로 옮겨 스택 트레이스를 지킨다
- (−) release 에 info · warning 이 나간다 — 경고에 실리는 파일 경로 · SAF URI 가 adb · bugreport 로 보인다. 지금 포트를 거치던 info · warning(레이아웃 엔진의 격자 발산 · 이음매 불일치 경고 포함)과 디버그 가드 안에 있던 경고 · 오류도 release 에 나간다. 이들은 이상 분기 · 명령 단위 사건에서만 실행된다
- (−) 측정 빌드도 info 이상과 Koin INFO 기동 로그를 낸다 — 기동 1회 · 이상 분기뿐이라 프레임 측정 영향은 없다고 보지만 측정으로 확인한 값은 아니다
- (−) presentation 로그는 Robolectric 섀도로만 관측된다(지금과 같다). 단위 테스트는 디버그 변형이라 `AndroidLogger` 가 빌드 플래그를 출력 구현에 넘기는지는 소스 문면 게이트로만 지킨다
- (−) 기본값 무동작 구현을 둔 DI 생성 클래스는 결선을 빠뜨려도 컴파일된다 — 소스 게이트가 그 공백을 메운다

## 근거 기록

- 이슈: [DOCUNOTE-315](https://starpiecenet.atlassian.net/browse/DOCUNOTE-315) / commit: 등재 시점 topic 기점 `04c076328`
- 관련 결정: [ADR-0235](ADR-0235-프레임시간측정은Macrobenchmark와비디버그profileable측정빌드로한다.md)(측정 빌드는 디버그 로그를 내지 않는다 — 결정 보존) · [ADR-0008](ADR-0008-KoinDI채택.md)(Koin 채택 — 컨테이너 로거 수준만 정한다)
- 후속 기록 (2026-12-27): 플랫폼 로그를 참조하는 파일 하나가 `platform/logging/android` 모듈의 `AndroidLogger.kt` 로, 로깅 포트가 `platform/logging/api` 로 갔다. 컨테이너 로거 수준을 Koin 수준으로 옮기는 함수는 `app` 의 DI 패키지로 갔고 같은 하한을 읽는다([#47](https://github.com/Theia0382/typen/issues/47), commit: 12b4c767b · f07da61c2)
