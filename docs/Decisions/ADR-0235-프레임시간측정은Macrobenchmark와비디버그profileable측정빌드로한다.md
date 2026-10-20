# ADR-0235: 프레임 시간 측정은 Jetpack Macrobenchmark 와 비디버그 · profileable 측정 빌드로 한다 — R8 없음, 측정 앱 분리, 기준 프로필 컴파일

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-11 |
| 이슈 | DOCUNOTE-44 |
| 관련 모듈 | 테스트 체계 (프레임 성능 측정 수단), 빌드 결선 (`app` 의 `benchmark` 빌드 유형 · `:benchmark` 측정 모듈), Renderer (화면 프레임 성능 목표의 측정 대상) |
| 대체 | — |

## Context

화면 렌더 성능 목표는 "120Hz (프레임 예산 8.3 ms)" 라는 문면으로만 있었고, 잴 도구가 저장소에 없었다. 지금까지의 프레임 수치는 이슈마다 `dumpsys gfxinfo` 를 debug APK 에 직접 돌려 얻었다. 이 방식에는 세 한계가 있었다.

- debug APK 는 debuggable 빌드라 런타임 비용이 붙고, 이 앱은 그 위에 `BuildConfig.DEBUG` 로 켜지는 로그(입력 · 프레임 경로 포함 161 곳)를 낸다. 잰 값이 사용자가 받는 빌드의 값이 아니다.
- 설치 직후의 컴파일 상태(JIT 만인지, 기준 프로필이 반영됐는지)를 통제하지 않아 회차마다 값이 흔들린다.
- gfxinfo 요약은 데드라인 초과량의 분포를 주지 않고, 단계별 타임스탬프(framestats)는 최근 120 프레임만 남는다. adb 입력 주입은 단일 포인터라 pinch 를 구동할 수 없다.

후속 성능 이슈(콘텐츠 재기록 축소 · 재구성 축소 · 주기적 정지 조사)가 같은 조건으로 자기 AC 를 재려면 반복 가능한 측정 수단과 측정 대상 빌드가 먼저 정해져야 했다.

## Decision Drivers

- 사용자가 받는 빌드와 같은 코드를 잰다
- 데드라인 기준 지표의 분포(백분위)를 회차 반복 · 컴파일 상태 통제와 함께 얻는다
- pinch 를 포함한 기준 시나리오를 사람 손 없이 구동한다
- 측정이 사용자의 기기 Library 와 다른 실기기 검증 설치를 건드리지 않는다
- 배포 빌드의 별개 결정(축소 · 최적화 도입)을 측정 도입에 끌어들이지 않는다

## Considered Options

측정 수단:

- A: Jetpack Macrobenchmark 측정 모듈(`com.android.test`, self-instrumenting) — `FrameTimingMetric` 을 주 지표로, 결과는 기기에서 adb 로 회수
- B: adb + `dumpsys gfxinfo` / `framestats` 스크립트 도구화 — 새 Gradle 모듈 없음
- C: 앱 안 JankStats 로그 — 사람이 조작하고 로그를 집계

측정 대상 빌드:

- A: 비디버그 · profileable `benchmark` 빌드 유형 — release 를 바탕으로 debug 키로 서명, R8 을 켜지 않음(현 release 와 같음)
- B: A + R8(축소 · 최적화) — keep 규칙과 축소 회귀 검증을 함께
- C: debug APK

## Decision Outcome

채택: 측정 수단 **A** + 측정 대상 빌드 **A** (사용자 확정).

1. 프레임 시간은 Jetpack Macrobenchmark 측정 모듈 `:benchmark`(측정 APK package `com.starpiece.docunote.macrobenchmark`)로 잰다. 주 지표는 `FrameTimingMetric` 의 `frameOverrunMs` · `frameDurationCpuMs` 다. 결과(JSON · 회차별 Perfetto trace)는 기기의 결과 디렉터리에서 adb 로 회수한다 — 이 저장소는 Gradle 의 기기 결합 태스크(`connectedAndroidTest`)를 쓰지 않는다
2. 측정 대상은 `app` 의 `benchmark` 빌드 유형이다 — release 를 이어받아(`initWith`) 같은 코드를 만들고, 비디버그 · `<profileable android:shell="true"/>` 이며 debug 키로 서명한다. R8 은 켜지 않는다
3. 측정 앱은 applicationId 접미사 `.benchmark` 로 debug 앱과 나란히 설치된다. 측정 모듈의 namespace 를 측정 앱 applicationId 와 다르게 둔다 — 같으면 두 APK 의 package 가 같아 서로를 덮어쓴다
4. 측정 전 컴파일 상태는 `CompilationMode.DEFAULT`(라이브러리 기준 프로필 설치 — 설치 뒤 실사용 상태에 가장 가깝다)로 통제한다. 앱 고유 기준 프로필 생성은 최적화라 이 결정 밖이다

측정 수단 B 는 전 구간에서 Janky 비율 하나만 얻고, 초과량 분포는 framestats 열을 직접 계산해야 하며(그 구현이 곧 오라클 위험), 120 프레임 창이 5 초 시나리오를 다 담지 못하고 pinch 를 구동하지 못한다. C 는 측정자 효과가 있고 반복 조건이 사람 조작에 묶인다. 측정 대상 빌드 C 는 Macrobenchmark 가 거부하는 구성이다(debuggable 대상은 오류). B 는 Macrobenchmark 문서가 권하는 구성이지만, 배포 빌드가 R8 을 쓰지 않는 동안에는 배포되지 않는 코드를 재고, "배포 빌드에 R8 도입"이라는 별개 결정(직렬화 · DI 리플렉션 동작 검증 포함)을 측정 도입에 끌어들인다.

## Consequences

- (+) 사용자가 받는 빌드와 같은 코드를 같은 컴파일 상태 · 같은 회차 수로 반복해 잴 수 있다. 후속 성능 이슈가 같은 조건으로 자기 AC 를 잰다
- (+) 회차별 Perfetto trace 가 함께 남아 원인 조사의 입력이 된다
- (+) 측정 빌드는 release 를 이어받으므로 release 가 축소 · 최적화를 켜면 측정 빌드도 함께 켜진다 — 측정 대상이 배포 빌드에서 갈라지지 않는다
- (−) debug APK 로 잰 과거 수치와 직접 비교할 수 없다 — 후속 이슈의 기준점은 이 측정 체계의 기준선으로 다시 잡는다
- (−) 측정 빌드는 `BuildConfig.DEBUG` 로그를 내지 않는다 — 로그 앵커로 판정하는 실기기 검증은 계속 debug 앱으로 한다
- (−) API 34 이상 기기에서 `CompilationMode.DEFAULT` 는 대상 앱의 기준 프로필 설치 라이브러리(profileinstaller)가 1.4.0 이상이어야 돈다 — 앱이 그 판을 직접 의존하므로 debug · release 앱도 같은 판을 싣는다
- (−) Gradle 모듈 하나 · 빌드 유형 하나 · 측정 APK 설치와 결과 회수 절차가 늘고, 측정 앱은 비디버그라 `run-as` 로 앱 저장소에 접근할 수 없다 — 시험 문서는 앱의 외부 열기 경로로 넣는다

## 근거 기록

- 이슈: [DOCUNOTE-44](https://starpiecenet.atlassian.net/browse/DOCUNOTE-44) / 분석 기점 commit: `9fd8c45af` (dev — 모듈 `:app` 하나, `<profileable>` 없음, release `isMinifyEnabled = false`, `BuildConfig.DEBUG` 분기 161 곳)
- 빌드 호환 확인: AGP 9.4.0 · Gradle 9.6.0 에서 `com.android.test` + `benchmark-macro-junit4` 1.5.0 조합의 `:app:assembleBenchmark :benchmark:assembleBenchmark` 가 성공했다(설계 단계 시험 빌드, 미커밋). 측정 앱 병합 manifest 에 `package="com.starpiece.docunote.benchmark"` · `<profileable android:shell="true" />` · debuggable 속성 없음
- 기기 확인: SM-X910 (Android 16, API 36) 에서 Compose 가 전이로 싣는 profileinstaller 1.3.1 로는 측정이 거부됐고(`isn't supported by the target app's copy of profileinstaller. Please use profileinstaller 1.4.0 or newer for API 34+ support`), 앱이 1.4.1 을 직접 의존한 뒤 한 회차 측정이 프레임 지표를 냈다
- 사용자 확정: 2026-10-11 게이트 ① D1 = A · D2 = A (권장안 승인)
- 등재 판정: 실질 대안 각 3(측정 수단 · 측정 대상 빌드) + 되돌리기 비쌈(Gradle 모듈 · 빌드 유형 · 측정 절차) + "왜 debug 로 재지 않나 · 왜 R8 을 켜지 않았나" 는 6개월 뒤 다시 물을 결정
- 관련 결정: [ADR-0236](/Decisions/ADR-0236-120Hz목표판정은시나리오별frameOverrunMsP95와측정중120Hz유지다) (이 수단이 내는 지표의 판정 정의) · [ADR-0237](/Decisions/ADR-0237-프레임측정은게이트가아니고기준선과성능이슈AC와요청시에만잰다) (측정의 쓰임)
