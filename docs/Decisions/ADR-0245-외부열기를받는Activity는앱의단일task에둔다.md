# ADR-0245: 외부 열기를 받는 Activity 는 앱의 단일 task 에 둔다 — 앱의 유일한 Activity 를 `singleTask` 로 선언해, 다른 앱에서 연 `.dnote` 는 언제나 앱의 기존 task 의 기존 인스턴스가 새 intent 로 받는다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-11 |
| 이슈 | DOCUNOTE-308 |
| 관련 모듈 | UI 조립 (앱 셸 — Activity 구성 · 외부 열기) |
| 대체 | — |

## Context

앱은 Activity 하나 위에서 모든 화면을 합성하고, 그 Activity 는 `singleTop` 으로 선언되어 있었다(`taskAffinity` · `documentLaunchMode` 선언 없음). `singleTop` 은 대상 task 의 맨 위가 이미 그 Activity 일 때만 기존 인스턴스가 새 intent 를 받는다. 파일 관리자 같은 다른 앱이 새 task 플래그 없이 문서 열기 intent 를 보내면, 시스템은 Activity 를 **보내는 앱의 task 위에 새 인스턴스로** 만든다.

그러면 앱 자신의 task 에 Library · Editor 가 살아 있는 채로 다른 task 에 두 번째 인스턴스(별도 내비게이션 호스트 · 별도 화면 상태)가 생긴다. 두 인스턴스에서 같은 문서를 열면 같은 문서의 편집 세션이 두 벌 생기고, 한쪽의 자동 저장이 다른 쪽의 편집분을 덮을 수 있다 — 같은 화면 안의 연타로 같은 문서 Editor 가 두 번 쌓이던 데이터 유실 경로와 같은 모양이다. 또 외부 열기의 백 스택 규칙([ADR-0242](/Decisions/ADR-0242-외부열기성공은Library위로교체해Editor를연다))과 외부 열기 Import 의 앱 수명 이동 요청 대기열([ADR-0241](/Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다))은 인스턴스가 하나일 때만 "어느 화면이 이동을 받는가" 가 정해진다.

## Decision Drivers

- 같은 문서의 편집 세션이 두 벌 생기는 유실 경로를 구조로 닫는다
- 외부 열기의 백 스택 규칙 · 이동 요청 대기열 · 화면 상태 보유자가 단일 인스턴스를 전제로 단순해야 한다
- 다른 앱으로의 back 복귀 관례

## Considered Options

- A: `singleTop` 유지 — 보내는 앱 task 위 인스턴스를 허용하고, 이동 요청 대기열을 Activity 인스턴스별로 바꾼다. 다른 앱에서 연 문서를 back 하면 그 앱으로 바로 돌아가지만, 같은 문서 두 편집 세션 경로가 남고 대기열 · 알림 설계가 인스턴스 축을 따라 복잡해진다
- B: `singleTask` — 외부 열기는 언제나 앱의 기존 task 로 가서 기존 인스턴스가 새 intent 로 받는다. 인스턴스가 하나라 두 편집 세션 경로가 사라지고 외부 열기 백 스택 규칙이 모든 외부 열기에 적용된다. 다른 앱에서 연 뒤 back 이 그 앱으로 바로 돌아가지 않을 수 있다

## Decision Outcome

채택: **B**. 앱의 유일한 Activity 를 `singleTask` 로 선언한다. 앱 task 가 이미 있으면 외부 열기는 그 task 를 앞으로 가져와 기존 인스턴스가 새 intent 로 받고, ADR-0242 규칙으로 [Library, 새 문서 Editor] 가 된다. 앱 task 가 없을 때의 외부 열기는 그 intent 로 앱 task 를 새로 만든다 — 이 task 의 루트 back 은 플랫폼 기본([ADR-0243](/Decisions/ADR-0243-Library루트back은플랫폼기본처분을따른다))에서 Activity 를 끝낸다.

## Consequences

- (+) Activity 인스턴스가 하나다 — 같은 문서를 두 화면에서 편집하는 경로가 구조적으로 사라진다
- (+) 외부 열기 이동 요청 대기열 · Library 상태 보유자가 단일 인스턴스를 전제로 한다
- (+) 최근 앱 목록에서 앱은 한 항목이다
- (−) 다른 앱에서 연 뒤 back 이 그 앱으로 바로 돌아가지 않을 수 있다 — 앱 task 가 앞으로 오고, Library 에서 back 하면 task 가 뒤로 가며 이전 앱이 보인다. 실기기에서 앱이 이미 떠 있던 경우와 처음 시작한 경우를 나눠 확인한다
- (−) 외부 열기 직전에 보던 Editor 는 외부 열기로 걷힌다(ADR-0242 와 같은 귀결 — 편집은 화면 이탈 flush 가 저장한다)

## 근거 기록

- 이슈: [DOCUNOTE-308](https://starpiecenet.atlassian.net/browse/DOCUNOTE-308) / 분석 기점 commit: `2e11a681e` (`AndroidManifest.xml` 의 `MainActivity` `launchMode="singleTop"`, `taskAffinity` · `documentLaunchMode` 없음)
- 사용자 확정: 2026-10-11 (게이트 ② D5 = B — "D5=B. 진행 승인.")
- 등재 판정: 실질 대안 2(`singleTop` 유지 + 인스턴스별 대기열 / `singleTask`) + 매니페스트 task 동작이라 되돌리면 외부 열기 · back 동작이 함께 바뀜 + "왜 다른 앱에서 연 문서가 그 앱 위에 뜨지 않나" 6개월 뒤 질문
- 관련 결정: [ADR-0242](/Decisions/ADR-0242-외부열기성공은Library위로교체해Editor를연다) (외부 열기 성공 시 백 스택 규칙 — 이 결정으로 모든 외부 열기가 그 규칙을 지난다) · [ADR-0241](/Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다) (외부 열기 Import 의 앱 수명 실행과 이동 요청 대기열 — 단일 인스턴스가 소비한다) · [ADR-0243](/Decisions/ADR-0243-Library루트back은플랫폼기본처분을따른다) (외부 열기로 처음 시작한 task 의 루트 back 처분)
