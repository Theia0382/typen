# ADR-0121: 그리기·지우기 drag 경로의 owner band 구속 — 첫 hit band 를 벗어난 프레임은 좌표 소비·지우기·커서 갱신을 모두 건너뛴다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome **1항**(그리기 좌표 소비 skip 부분)·**2항**·**4항** 과 Consequences 의 "in-band clamp 규약과 대칭"·"page 를 가로지르는 한 획은 그릴 수 없다" 항 — [ADR-0127](/Docs/Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트) 로 부분 대체 · 1항의 지우기 skip·3항과 나머지 Consequences 는 유효) |
| 결정일 | 2026-09-21 |
| 이슈 | DOCUNOTE-258 |
| 관련 모듈 | Gesture (입력 어댑터), Handwriting, Shape |
| 대체 | — |

## Context

도형 그리기·손글씨·지우개는 모두 포인터가 처음 닿은 page(첫 hit band)를 owner 로 1회 각인하고, 진행 중 상태(`LiveShapeState.end` · `LiveStrokeState.points` · 지우기 대상 page)와 종료 시 커밋 대상을 그 단일 owner 로 소비한다. 입력 어댑터는 drag 프레임마다 포인터를 "그 프레임에 눌린 page 기준 page-local 좌표" 로 사상하며, 이 사상은 band 를 세로 위치로 고르고 X·Y 를 그 page 의 폭·높이로 절단한다 — 즉 in-band 좌표는 page 경계에 clamp 된다.

포인터가 owner band 를 벗어나 다른 page 위로 가면 사상은 **다른 page 기준** page-local 좌표를 돌려주는데, 세 경로는 그 좌표를 owner 좌표계인 것처럼 그대로 소비했다. 귀결은 셋 다 같다 — 도형 끝점이 owner page 상단으로 튀고, 손글씨 점이 상단으로 튀어 커밋된 stroke 에 남으며, 다른 page 를 문지르는데 시작 page 의 stroke 가 지워졌다(지우기는 owner page 의 overlay 를 중심점과 교차 검사한다). 지우개의 **시각 커서**는 앞선 결정에서 이미 "band 이탈 프레임에는 갱신하지 않고 즉시 숨긴다" 로 처분됐지만, 지우기 자체와 도형·손글씨 좌표 소비는 미개봉 상태로 남아 있었다. element 기하는 owner page 기준 page-local 절대 EMU 라는 좌표 계약 위에서, 다른 원점의 좌표를 owner 공간에 얹는 것은 계약 위반이다.

## Decision Drivers

- element·live 상태의 모든 좌표는 owner page 기준 page-local 절대 EMU 다 — 다른 page 원점의 좌표가 owner 공간에 섞이면 안 된다.
- in-band 에서 좌표가 page 경계로 clamp 되는 기존 규약과 어긋나지 않아야 한다 — band 안에서는 경계에서 멈추는데 band 를 넘으면 밖으로 이어지는 비대칭을 만들지 않는다.
- 지우개 시각 커서가 이미 "이탈 프레임 즉시 숨김" 이므로 시각과 실제 지우기가 같은 프레임 집합에서만 일어나야 시각=히트 정직성이 성립한다.
- application ViewModel 은 band 를 모른다 — 처분은 입력 어댑터 한 곳에서 끝나고 `updateDrawing` · `continueLiveStroke` · `eraseStrokeElementsAt` 시그니처는 바뀌지 않는다(판정·라우팅·실행 3단 분리).
- 세 경로가 한 뿌리라 한 번에, 같은 규칙으로 닫는다.

## Considered Options

- A: **band 이탈 프레임 skip** — `hit.pageId` 가 각인된 owner 와 다르면 그 프레임을 `hit == null`(문서 세로 extent 밖)과 같이 건너뛴다. 도형 끝점·stroke 마지막 점은 마지막 in-band 좌표에 머물고, 재진입 프레임부터 같은 live 상태에 이어진다(끊김이 아니다). 지우개는 지우기와 커서 갱신을 모두 건너뛰고 커서는 숨긴 채 둔다.
- B: owner page-local unclamped 좌표로 계속 그리기 — band 를 넘어도 owner 원점 기준으로 좌표를 연장해 도형·획이 page 밖으로 이어진다. in-band 는 경계에 clamp 되는데 band 를 넘으면 밖으로 나가는 비대칭이 생기고, 지우개는 "owner page 의 overlay 를 owner 밖 좌표로 검사" 하는 무의미한 판정이 된다.
- C: 포인터가 든 page 를 추종 — 이탈 시 owner 를 바꾸거나 획을 page 별로 분할한다. 단일 owner 각인·단일 커밋 대상이라는 live 상태 모델을 바꾸는 큰 변경이며, 한 획이 두 element 로 갈라지는 결과를 사용자가 원한다는 근거가 없다.

## Decision Outcome

채택: **A** (사용자 확정 — 범위 결정 D2=A 로 세 경로를 본 이슈에 편입하고, 처분 방침 P6 를 함께 확정). 지우개 커서에 이미 적용된 규칙을 좌표 소비·지우기까지 같은 프레임 집합으로 넓히는 최소 변경이며, in-band clamp 규약·owner page-local 절대 EMU 계약·3단 분리를 모두 지킨다.

1. 도형 그리기·손글씨·지우개 drag 는 첫 hit band 를 owner 로 각인하고, 그 band 를 벗어난 프레임에서는 좌표 소비(`updateDrawing` · `continueLiveStroke`)와 지우기(`eraseStrokeElementsAt`)를 모두 건너뛴다.
2. 이탈 프레임은 `hit == null` 프레임과 동형이다 — live 상태는 유지되고(취소 아님), 마지막 in-band 점이 보존되며, 재진입 프레임의 점이 그 뒤에 이어진다. 손글씨의 경계점–재진입점 구간은 다른 세그먼트와 같은 보간 규칙을 따른다.
3. 지우개 시각 커서는 이탈 프레임에서 숨긴다(앞선 결정 유지). 지우기 대상 page 는 첫 hit band 로 고정되며 그 band 안의 프레임에만 적용된다 — 다른 page 의 stroke 를 지우려면 펜을 떼고 그 page 에서 다시 시작한다.
4. application 시그니처는 무변경이다 — `LiveStrokeState.points` · `LiveShapeState.end` 가 전부 `ownerPageId` 기준이라는 사실은 호출자(입력 어댑터)가 보장한다.

## Consequences

- (+) 도형 끝점·손글씨 점이 owner page 상단으로 튀는 결함과, 다른 page 를 문지를 때 시작 page 의 stroke 가 지워지는 결함이 같은 규칙으로 소멸한다.
- (+) 지우개의 시각(커서)과 실제 지우기가 같은 프레임 집합에서만 일어난다 — 시각=히트 정직성이 이탈 프레임에도 성립한다.
- (+) in-band clamp 규약과 대칭이다 — band 안에서는 경계에서 멈추고, band 를 넘어도 경계에서 멈춘다.
- (−) 펜이 다른 page 위에 있는 동안 획·도형 끝점은 경계에 멈춰 있고, 돌아오면 경계점에서 재진입점으로 곧장 이어진다 — page 를 가로지르는 한 획은 그릴 수 없다(owner 단일 각인의 귀결).
- (−) 지우개를 한 번에 두 page 에 걸쳐 문지를 수 없다 — page 마다 펜을 다시 대야 한다.
- (=) 문서 세로 extent 밖(`hit == null`)의 기존 처분, 2-finger 진입·up 의 취소·종료 경로, live 프리뷰의 owner pageTop 해석은 바뀌지 않는다.

## 근거 기록

- Worklog: [Iter01 Investigation-01](/Worklogs/2xx/25x/DOCUNOTE-258/Iter01-Investigation-01-selfHit좌표공간혼재조사)(§2.7 동일 패턴 3곳 전수 · §4.4 처분 대안 · D2/P6) · [Iter01 Planning-01](/Worklogs/2xx/25x/DOCUNOTE-258/Iter01-Planning-01-selfHitowner재해석과drag밴드이탈skip설계)(§2.2 세 지점 설계 · 하네스 X 가드 · ADR 처분)
- 사용자 확정(2026-09-21, 게이트 ①): D2=A(세 경로 본 이슈 편입 — B 별도 이슈 / C 지우개 제외 기각) · P6(skip — owner-local 무clamp 연장 기각).
- 선행 결정: 지우개 시각 커서의 이탈 프레임 숨김 — [DOCUNOTE-250 Iter01 Planning-01](/Worklogs/2xx/25x/DOCUNOTE-250/Iter01-Planning-01-프리뷰owner귀속SSoT와격상실패표면화설계) §2.5.1 · [DOCUNOTE-250 Iter01 Implementation-05](/Worklogs/2xx/25x/DOCUNOTE-250/Iter01-Implementation-05-Stage5ERASER축히트반경정합)(지우기 대상 고정은 그 시점에 미개봉으로 남겼다 — 본 결정이 닫는다).
- 관련 ADR: [ADR-0010](/Docs/Decisions/ADR-0010-element좌표owner페이지로컬EMU)(owner page-local 절대 EMU 계약 — 준수) · [ADR-0014](/Docs/Decisions/ADR-0014-제스처엔진presentation귀속)(처분은 입력 어댑터에, application 은 band 비인지) · [ADR-0026](/Docs/Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유)(viewport 경계 clip 의 소유 — live 프리뷰 레이어의 clip 정책 무접촉)
- 관련 문서: [handwriting Spec](/Docs/Specs/handwriting/docunote-handwriting-spec) §4.3 · [shape Spec](/Docs/Specs/shape/docunote-shape-spec) §4.4
