# ADR-0243: Library 루트의 back 은 플랫폼 기본 처분을 따른다 — 앱이 항상 활성인 back 콜백으로 Activity 를 끝내지 않고, 처리할 앱 콜백이 없는 back 은 시스템에 맡긴다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-11 |
| 이슈 | DOCUNOTE-308 |
| 관련 모듈 | UI 조립 (앱 셸 — back 처리) |
| 대체 | — |

## Context

Activity 는 생성 때 항상 활성인 back 콜백을 등록해 `finish()` 만 했다. 합성 쪽 처리기(내비게이션 호스트 · Editor 화면의 메뉴 닫기 등)가 나중에 등록되어 먼저 받으므로, 이 콜백은 백 스택에 이전 항목이 없는 Library 루트에서만 실행되어 Activity 를 끝냈다. 그 결과 런처에서 띄운 앱에서도 루트 back 이 Activity 를 파괴했다 — 다음 진입은 Activity 생성 경로(비-saveable 화면 상태 소실)였고, Android 13+ 의 back-to-home 예측 애니메이션도 막혔다.

플랫폼 기본(처리할 콜백이 없는 back)은 task 루트에서 시스템에 처분을 넘긴다. 시스템은 task 를 뒤로 보내거나(Activity 유지) Activity 를 끝낸다. 뒤로 보내는 조건은 버전마다 다르다 — 현행 AOSP 는 "기점 Activity 이고, task 의 마지막 Activity 이고, 홈에서 띄운 MAIN intent" 일 때만 뒤로 보내고, Android 12 는 "기점 Activity 이고, 홈에서 띄운 MAIN intent 이거나 런처 Activity" 일 때 뒤로 보냈다. 외부 열기(VIEW intent)로 시작한 task 에서는 플랫폼 기본도 Activity 를 끝낸다.

## Decision Drivers

- 루트 back 에 앱 고유의 의미를 둘 제품 요구가 없다
- 플랫폼 관례(back-to-home 예측 애니메이션 포함)와 재진입 비용(Activity 유지 vs 재생성)
- 앱 수명에서 도는 연산(ADR-0241)은 Activity 가 끝나도 계속되므로 루트 back 처분이 연산 결과를 바꾸지 않는다

## Considered Options

- A: 플랫폼 기본 — Activity 의 항상 활성 back 콜백을 걷어 내고 처분을 시스템에 맡긴다. 런처에서 띄운 task 면 task 를 뒤로 보내 Activity 와 화면 상태가 유지되고, 외부 열기로 시작한 task 면 Activity 를 끝낸다
- B: 현행 — `finish()` 로 언제나 Activity 를 끝낸다. 테스트 무변경이지만 재진입이 Activity 생성 경로이고 예측 애니메이션이 막힌다

## Decision Outcome

채택: **A**. Activity 는 back 콜백을 등록하지 않는다. back 은 합성 쪽 처리기(내비게이션 호스트의 pop, 화면별 닫기 처리기)가 받고, 받을 처리기가 없는 Library 루트의 back 은 시스템의 기본 처분을 따른다.

이 결정 뒤 "외부 열기 뒤 첫 back 에서 Activity 가 끝나지 않는다" 같은 Activity 상태 오라클은 판별력이 기기 Android 버전의 플랫폼 규칙에 기대게 된다 — 백 스택 깊이는 화면에 보이는 destination 으로 잰다.

## Consequences

- (+) 런처에서 띄운 앱의 루트 back 이 Android 12+ 관례와 같다 — 홈으로 가고, 다시 열면 Activity · 스크롤 위치가 그대로다. back-to-home 예측 애니메이션이 동작한다
- (−) 런처에서 띄운 task 에서는 앱을 "종료" 하는 back 이 없다(최근 앱에서 지우면 종료)
- (−) 외부 열기로 시작한 task 에서는 지금과 같이 Activity 가 끝난다 — 유지 이점은 런처 진입에 한정된다
- (−) 루트 back 의 결과가 기기 Android 버전의 플랫폼 규칙을 따르므로 실기기에서 버전과 함께 확인한다

## 근거 기록

- 이슈: [DOCUNOTE-308](https://starpiecenet.atlassian.net/browse/DOCUNOTE-308) / 분석 기점 commit: `2e11a681e` (`MainActivity.setupBackPressHandler` 의 `OnBackPressedCallback(true)` 가 `finish()` 만 함, 매니페스트에 `enableOnBackInvokedCallback` 선언 없음)
- 사용자 확정: 2026-10-11 (게이트 ① D2 = A — "D 전 항목 권장안 승인한다.")
- 등재 판정: 실질 대안 2(플랫폼 기본 / 현행 `finish()`) + "왜 back 으로 앱이 끝나지 않나 · 왜 외부 열기로 연 task 에서는 끝나나" 6개월 뒤 질문
- 관련 결정: [ADR-0241](/Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다) (사용자 확인 연산의 앱 수명 실행 — Activity 가 끝나도 연산은 계속된다)
