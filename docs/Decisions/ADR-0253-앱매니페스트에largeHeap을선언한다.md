# ADR-0253: 앱 매니페스트에 largeHeap 을 선언한다 — 힙 상한이 기기의 큰 힙 값이 되고, 원본 상주 예산이 그 값에 비례한다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-14 |
| 이슈 | DOCUNOTE-45 |
| 관련 모듈 | 앱 셸 (매니페스트 `<application>`), Element Control (Application — 원본 상주 예산의 입력), DI (힙 상한 읽기) |
| 대체 | — |

## Context

Android 는 앱 프로세스의 Java 힙에 두 상한을 둔다 — 기본 상한 `dalvik.vm.heapgrowthlimit` 과, 매니페스트 `<application android:largeHeap="true">` 를 선언한 앱에 주는 큰 상한 `dalvik.vm.heapsize` 다. `Runtime.maxMemory()` 는 선언이 없으면 앞의 값, 있으면 뒤의 값을 돌려준다. 두 값이 같은 기기에서는 선언이 아무것도 바꾸지 않는다.

앱은 이 선언을 하지 않았다. 앱의 원본 상주 예산(보이는 페이지 밖에 미리 올려 두는 획 · 이미지 원본의 상한)은 `Runtime.maxMemory()` 의 1/16 이다([ADR-0225](/Decisions/ADR-0225-원본상주바이트예산은힙상한의16분의1)) — 힙 상한이 바뀌면 예산도 함께 바뀐다. 기준 기기 SM-X910 은 두 값이 모두 512 MiB 라 선언의 효과가 없다. 지원 최소 사양 기기(RAM 2 GB)의 두 값은 잰 기록이 없다.

메모리 품질 목표를 실측하는 이슈에서, 사용자는 기준 기기에서 효과가 없다는 것을 알고도 선언을 넣기로 했다 — 큰 문서를 다룰 때 두 값이 다른 기기에서 OOM 여유를 얻고, 기준 기기에는 영향이 없다는 판단이다.

## Decision Drivers

- 규모 목표(문서당 10,000 단락 · 획 100,000 개) 문서는 Java 힙에 상주하는 몫(텍스트 모델 · 획 LOD · element 머리)이 문서 크기에 비례한다 — 힙 상한이 작은 기기에서 OOM 여유가 먼저 바닥난다
- 기준 기기의 측정 · 거동은 바뀌지 않아야 한다
- 힙 상한에 비례하는 값(원본 상주 예산)의 거동이 선언 하나로 어떻게 달라지는지 남아 있어야 한다

## Considered Options

- A: `android:largeHeap="true"` 를 선언한다
- B: 선언하지 않는다 — 힙 상한은 기기의 기본 상한(`heapgrowthlimit`)이다

## Decision Outcome

채택: **A** (사용자 지시 — 2026-10-14).

1. 앱 매니페스트의 `<application>` 에 `android:largeHeap="true"` 를 둔다. debug · release · 측정 빌드가 같은 매니페스트를 쓴다
2. 원본 상주 예산의 산식(힙 상한 ÷ 16)은 바뀌지 않는다 — 입력인 힙 상한이 `largeHeap` 선언 아래의 `Runtime.maxMemory()`, 곧 기기의 `dalvik.vm.heapsize` 가 된다

B 는 기준 기기에서 A 와 같고, 두 상한이 다른 기기에서 큰 문서의 OOM 여유를 기본 상한 안에 묶는다.

## Consequences

- (+) `heapgrowthlimit` 이 `heapsize` 보다 작은 기기에서 Java 힙의 천장이 높아져, 큰 문서를 열 때 OOM 여유가 늘어난다
- (+) 기준 기기(SM-X910 — 두 값 모두 512 MiB)에서는 힙 상한 · 원본 상주 예산 · 측정값이 그대로다
- (−) 두 상한이 다른 기기에서는 원본 상주 예산이 비례해 커진다(예: 기본 256 MiB · 큰 힙 512 MiB 기기에서 16 MiB → 32 MiB) — 그 기기의 상주분만큼 메모리를 더 쓰고, 빠른 스크롤 뒤 LOD 가 보이는 빈도는 줄어든다
- (−) GC 사이의 힙 크기는 살아 있는 객체량과 런타임의 힙 성장 설정이 정하므로 선언만으로 늘지 않는다. 다만 살아 있는 객체가 기본 상한을 넘는 상황에서는 OOM 대신 힙이 더 커지고, 시스템의 메모리 압박(백그라운드 앱 정리) 쪽으로 비용이 옮겨 간다
- (−) 선언의 효과는 기기마다 다르다 — 기준 기기 한 대로는 그 효과를 측정할 수 없다

## 근거 기록

- 이슈: [DOCUNOTE-45](https://starpiecenet.atlassian.net/browse/DOCUNOTE-45) / 분석 기점 commit: `5d9d6d709` (dev — 매니페스트에 `largeHeap` 없음, 원본 상주 예산은 DI 가 `Runtime.getRuntime().maxMemory()` 를 읽어 ÷ 16)
- 기기 확인: SM-X910 `getprop dalvik.vm.heapgrowthlimit` = `512m`, `dalvik.vm.heapsize` = `512m`
- 사용자 지시: 2026-10-14 게이트 ① — "추가로 largeheap 그냥 넣어놓자. 테스트 기기에서는 의미 없다지만 넣어서 나쁠 건 없잖아?"
- 등재 판정: 실질 대안 2(선언 / 미선언) + 힙 상한을 입력으로 쓰는 원본 상주 예산(ADR-0225)과 맞물린 모듈 횡단 영향 + "기준 기기에서 효과가 없는데 왜 선언했나" 는 6개월 뒤 다시 물을 결정
- 관련 결정: [ADR-0225](/Decisions/ADR-0225-원본상주바이트예산은힙상한의16분의1) (힙 상한에 비례하는 예산 — 산식 무변경) · [ADR-0251](/Decisions/ADR-0251-메모리품질목표의지표는Library유휴대비증분PSS이고수치는기준선뒤에정한다) (메모리 품질 목표)
