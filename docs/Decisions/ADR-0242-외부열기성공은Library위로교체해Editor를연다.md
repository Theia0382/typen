# ADR-0242: 외부 열기 성공은 Library 위로 교체해 Editor 를 연다 — 다른 앱에서 연 `.dnote` 의 Import 가 끝나면 백 스택을 Library 까지 걷고 새 Editor 를 올려, 결과 백 스택은 언제나 [Library, 새 문서 Editor] 다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-11 |
| 이슈 | DOCUNOTE-308 |
| 관련 모듈 | UI 조립 (앱 셸 — 라우트와 백 스택 · 외부 열기) |
| 대체 | — |

## Context

다른 앱(파일 관리자 등)에서 `.dnote` 를 열면 앱은 그 파일을 Library 로 Import 한 뒤 Editor 로 이동한다. 이동은 지금 백 스택 위에 새 Editor 를 쌓았다. Editor 를 보던 중 외부 열기를 반복하면 백 스택이 [Library, A, B, C, …] 로 깊어지고, Editor 항목마다 편집 ViewModel(문서 · Undo 이력)이 메모리에 남았다. Library 로 돌아가려면 back 을 그만큼 눌러야 했다.

외부 열기는 다른 앱에서 "이 파일을 연다" 는 새 맥락이다. Library 의 카드로 문서를 여는 경로는 언제나 [Library, Editor] 모양이다. 백 스택 항목을 걷어 내도 그 Editor 의 편집은 화면 이탈 flush 가 저장한다.

## Decision Drivers

- 메모리 — Editor 항목마다 문서 · Undo 이력이 산다. 메모리 목표(< 200MB) 축이다
- back 횟수와 예측 가능성 — 외부 열기 뒤 back 한 번이면 Library
- 걷어 낸 Editor 의 편집 보존 — 화면 이탈 flush 로 이미 보장된다

## Considered Options

- A: 현행 — 지금 백 스택 위에 새 Editor 를 쌓는다. 외부 열기 전에 보던 Editor 로 back 해 돌아갈 수 있지만 반복하면 항목이 쌓인다
- B: Library 위로 교체 — Library 까지 걷은 뒤 새 Editor 를 올린다. 백 스택 깊이가 일정하고 back 한 번에 Library 다. 외부 열기 전에 보던 Editor 로는 back 으로 돌아갈 수 없다(Library 에서 다시 연다)

## Decision Outcome

채택: **B**. 외부 열기 Import 가 성공할 때마다 백 스택을 Library(시작 destination, 걷지 않음)까지 걷고 새 문서의 Editor 를 올린다. 결과 백 스택은 언제나 [Library, 새 문서 Editor] 다. 이 규칙은 한 자리(내비게이션 헬퍼)에서만 정의하고, 외부 열기 소비가 그것을 부른다.

여러 외부 열기가 겹치면 각 Import 가 끝난 순서대로 이 규칙을 적용해 마지막에 끝난 문서가 화면에 남는다. 이 결정은 외부 열기 intent 가 앱의 기존 Activity 인스턴스에 도착할 때의 백 스택을 정한다 — 외부 열기를 받는 Activity 의 task(보내는 앱 task 위 새 인스턴스 허용 여부)는 별도 결정이다.

## Consequences

- (+) 외부 열기를 반복해도 백 스택 깊이와 Editor 항목 수가 일정하다 — Editor 항목은 하나
- (+) back 한 번에 Library — 카드로 연 경로와 같은 모양
- (−) 외부 열기 전에 보던 Editor 로 back 으로 돌아갈 수 없다. 그 Editor 의 편집은 화면 이탈 flush 로 저장되고 Library 에서 다시 열 수 있다

## 근거 기록

- 이슈: [DOCUNOTE-308](https://starpiecenet.atlassian.net/browse/DOCUNOTE-308) / 분석 기점 commit: `2e11a681e` (외부 열기 성공 시 `navController.navigate(AppRoutes.editor(item.id))` 가 지금 백 스택 위에 쌓음)
- 사용자 확정: 2026-10-11 (게이트 ① D1 = B — "D 전 항목 권장안 승인한다.")
- 등재 판정: 실질 대안 2(현행 쌓기 / Library 위 교체) + "왜 외부 열기 전에 보던 Editor 로 돌아갈 수 없나" 6개월 뒤 질문
- 관련 결정: [ADR-0241](/Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다) (외부 열기 Import 의 앱 수명 실행과 이동 요청 대기열 — 이 결정은 그 요청을 소비할 때의 백 스택 규칙)
