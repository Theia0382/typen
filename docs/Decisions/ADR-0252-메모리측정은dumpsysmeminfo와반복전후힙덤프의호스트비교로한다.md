# ADR-0252: 메모리 측정은 adb 의 dumpsys meminfo(GC 직후)와 반복 전후 힙 덤프의 호스트 비교로 한다 — 앱 · 측정 모듈 코드를 바꾸지 않고, 게이트가 아니다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-14 |
| 이슈 | DOCUNOTE-45 |
| 관련 모듈 | 테스트 체계 (메모리 측정 수단 · 쓰임), 저장소 도구 (`tools/memory_report.py` · `tools/dnote_testdoc.py`), Renderer (성능 목표의 메모리 행) |
| 대체 | — |

## Context

메모리 품질 목표의 지표는 같은 회차 Library 유휴 대비 증분 PSS(GC 직후)로 정해졌다([ADR-0251](/Decisions/ADR-0251-메모리품질목표의지표는Library유휴대비증분PSS이고수치는기준선뒤에정한다)). 이 지표를 반복해서 잴 수단과, 메모리 누수(장시간 사용 뒤 남는 객체)를 가를 수단이 저장소에 없었다. 앞선 이슈들은 이슈마다 debug APK 에 `dumpsys meminfo` 를 직접 돌렸고, 원문을 남기지 않아 열(PSS · Heap Alloc)을 나중에 확정할 수 없는 기록도 생겼다.

프레임 시간은 이미 Jetpack Macrobenchmark 측정 모듈과 비디버그 · profileable 측정 빌드로 잰다. 같은 모듈의 메모리 지표(Macrobenchmark 1.5.0 `MemoryUsageMetric` · `MemoryCountersMetric`)는 RSS 계열(`RssAnon` · `RssFile` · `RssShmem`) · 힙 크기 · GPU 메모리와 페이지 폴트 · 회수 횟수를 준다 — PSS 도, Dalvik · Native · Graphics 행 분해도, GC 강제 시점도 주지 않는다. 증분 PSS 는 `dumpsys meminfo` 에서만 확실히 얻는다.

## Decision Drivers

- 지표(증분 PSS · 행 분해)를 그대로 얻는다
- 누수를 사람의 인상이 아니라 반복 전후의 객체 수로 가른다
- 측정 원문을 해석하는 규칙이 한 곳에 있다 — 열 위치 · 산식을 측정자마다 다시 만들지 않는다
- 앱 동작 · 의존성을 측정 때문에 바꾸지 않는다

## Considered Options

- A: adb 절차 — 측정은 `dumpsys meminfo`(GC 직후), 누수는 반복 시나리오 앞뒤의 힙 덤프를 호스트에서 비교(앱 클래스별 인스턴스 수). 절차 · 조건 · 판정 정의는 QA 문서, 실행은 실기기 검증 담당
- B: Macrobenchmark 메모리 시나리오 — 측정 모듈에 열기 · 넘김 · 닫기 반복 시나리오와 메모리 지표를 더하고, 누수는 A 와 같은 힙 덤프 비교. 지표가 PSS 를 주지 않아 지표를 RSS 계열로 바꾸거나 `dumpsys meminfo` 를 따로 곁들여야 한다
- C: A + LeakCanary(debug 의존성) 상시 감시 — 새 의존성, 문서 데이터 · 캐시 무한 성장 같은 누수는 감지하지 못한다

## Decision Outcome

채택: **A** (사용자 확정).

1. 메모리 시점마다 GC 를 강제한 뒤 `dumpsys meminfo <패키지>` 원문을 받는다. 회차는 3 이상(사용자 조작이 드는 시점 — 최저 배율 — 은 문서마다 1)이고 회차 중앙값으로 기록한다
2. 누수는 반복 시나리오(열기 → 넘김 · 편집 → 닫기를 한 주기로 여러 번)의 첫 주기 뒤와 마지막 주기 뒤 힙 덤프를 표준 HPROF 로 바꿔 호스트에서 비교한다. 판정 규칙은 둘이다 — Library 유휴에서 문서 열기 수명 객체가 남지 않는다, 주기 수에 비례해 늘어나는 앱 클래스가 없다. 걸린 클래스는 누수 후보이고 참조 경로를 확인해 판정한다
3. 원문 해석(열 찾기 · 증분 · 중앙값 · 증가율)과 힙 덤프 비교는 저장소 도구 `tools/memory_report.py` 하나가 하고, 기준 문서는 `tools/dnote_testdoc.py` 가 결정론적으로 만든다. QA 메모리 측정 문서가 절차 · 조건 · 판정 정의의 문면을 갖고, 실행 정본은 도구다
4. 앱 코드 · 측정 모듈 코드는 측정 때문에 바꾸지 않는다
5. 측정 대상 빌드는 프레임 측정과 같은 비디버그 측정 빌드를 먼저 쓴다. 그 빌드에서 GC 강제가 안 되면 PSS 측정 전부를, 힙 덤프만 안 되면 누수 판정만 debug 빌드로 하고 어느 경로였는지를 측정 조건으로 적는다 — 한 기준선 안의 PSS 측정은 빌드를 섞지 않는다
6. 메모리 측정은 게이트가 아니다. 기준선을 남기고, 이후에는 메모리를 바꾸는 이슈의 AC 와 요청이 있을 때 잰다 — 측정이 실기기 조작 절차라 이슈마다 돌 수 없고, 프레임 측정의 쓰임([ADR-0237](/Decisions/ADR-0237-프레임측정은게이트가아니고기준선과성능이슈AC와요청시에만잰다))과 같은 성격이다

B 는 이 수단이 내는 지표가 결정된 지표(증분 PSS)가 아니어서, 지표를 바꾸거나 결국 `dumpsys meminfo` 를 곁들여야 한다 — 측정 코드 · 시험 문서 assets 만 늘어난다. C 는 새 의존성을 들이면서도 이 이슈가 판정하려는 누수(문서 데이터 · 캐시의 반복 누적)를 보지 못한다.

## Consequences

- (+) 지표의 행 분해(Dalvik · Native · Graphics 와 그 하위 행)를 그대로 얻어 초과가 나오면 어느 축인지 바로 가린다
- (+) 해석 규칙이 도구 하나에 있어 측정자 · 이슈가 바뀌어도 같은 원문에서 같은 값이 나온다
- (−) 측정은 사람 · 에이전트의 실기기 조작 절차라 회귀 자동화가 아니다 — 자동화는 실측 결과가 필요를 보이면 그때 더한다
- (−) 힙 덤프 비교는 인스턴스 수만 보고 보유 크기(dominator)는 계산하지 않는다 — 원인 추적은 덤프를 사람이 분석 도구로 연다
- (−) 비디버그 측정 빌드에서 GC 강제 · 덤프가 막히면 측정이 debug 빌드로 내려가 debug 런타임 몫이 섞인다 — 그 경로를 측정 조건으로 적고, 다른 경로의 수치와 섞어 비교하지 않는다

## 근거 기록

- 이슈: [DOCUNOTE-45](https://starpiecenet.atlassian.net/browse/DOCUNOTE-45) / 분석 기점 commit: `5d9d6d709` (dev — 측정 모듈 `benchmark/` 에 메모리 지표 사용 0 건, 메모리 측정 QA 문서 없음, 생성기는 2.7 만 씀)
- Macrobenchmark 메모리 지표 확인: Gradle 캐시의 `benchmark-macro` 1.5.0 classes.jar 를 `javap` · 질의 문자열로 확인 — `MemoryUsageMetric` 하위 지표 `HeapSize` · `RssAnon` · `RssFile` · `RssShmem` · `Gpu`, `MemoryCountersMetric` 페이지 폴트 · 회수 · 압축 횟수
- 사용자 확정: 2026-10-14 게이트 ① D4 = A. 5항(측정 빌드와 대체 경로)은 같은 게이트에 함께 보고된 기술 방침, 6항(비게이트)은 설계 검증이 A 의 귀결(수동 실기기 절차)과 ADR-0237 의 선례로 정한 처분이다 — 둘 다 설계 승인(게이트 ②) 보고에 함께 올린다
- 등재 판정: 실질 대안 3(adb 절차 / Macrobenchmark 시나리오 / LeakCanary 병행) + "프레임은 Macrobenchmark 인데 왜 메모리는 adb 절차인가 · 왜 LeakCanary 가 없나" 는 6개월 뒤 다시 물을 결정 + 측정 도구 · QA 문서 · 실기기 검증 절차가 함께 쓰는 규약
- 기준선 실측(2026-10-14, SM-X910 · Android 16): 비디버그 측정 빌드의 `am dumpheap -g` 는 `SecurityException: Process not debuggable`, `kill -10` 은 `Operation not permitted`, `am send-trim-memory` 는 앱이 전면이면 거부되어 GC 를 강제할 수 없었다 — 결정 5 에 따라 PSS 측정 전부와 누수 판정을 debug 빌드로 했다. 대조 덤프(편집 화면을 연 상태)에서 결정 2 의 첫 규칙이 편집 세션 객체로 걸려 보고 도구의 클래스 이름 해석이 실제 덤프에서 맞음을 확인했다
- 관련 결정: [ADR-0251](/Decisions/ADR-0251-메모리품질목표의지표는Library유휴대비증분PSS이고수치는기준선뒤에정한다) (이 수단이 재는 지표) · [ADR-0235](/Decisions/ADR-0235-프레임시간측정은Macrobenchmark와비디버그profileable측정빌드로한다) (먼저 쓰는 측정 빌드) · [ADR-0237](/Decisions/ADR-0237-프레임측정은게이트가아니고기준선과성능이슈AC와요청시에만잰다) (같은 성격의 쓰임)
