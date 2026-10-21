# ADR-0309: 도형 그리기 끝점 clamp 는 배치 산식 한 함수가 하고, 사각형 clamp helper 는 domain 에 둔다 — 입력 어댑터는 무clamp 점을 넘긴다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-21 |
| 이슈 | DOCUNOTE-323 |
| 관련 모듈 | Layout (`ElementPagePlacement.drawingEndpoint` · `PointEMU.clampTo`), Shape (`ShapeViewModel.updateDrawing`), Gesture (입력 어댑터 그리기 경로), Rendering (page-local 사상 5단계의 clamp 소비) |
| 대체 | [ADR-0127](/Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트) Decision Outcome 3항의 "어댑터 page 사각형 clamp" · 6항의 "owner 사각형 clamp 는 호출자가 보장" 부분 대체 (끝점이 owner 사각형으로 축별 clamp 된다는 결과와 page-local 사상의 clamp 와 한 helper 를 공유한다는 규칙은 유효). [ADR-0168](/Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영) Decision Outcome 5항의 "입력 어댑터는 끝점을 owner page 사각형으로 clamp 해 넘기고 application 이 그 안쪽 잉크 돌출량만큼 한 번 더 clamp" 부분 대체 (두 단계의 결과 기하와 확정 시 평행 이동은 유효) |

## Context

도형 그리기의 끝점은 두 단계로 페이지 안에 머물렀다. 입력 어댑터가 owner 기준으로 사상한 점을 owner 페이지 사각형으로 축별 clamp 해 넘기고, 도형 ViewModel 이 그 점으로 잰 선 잉크 돌출량만큼 안쪽 사각형으로 한 번 더 clamp 했다. 둘째 단계는 배치 산식 object 밖의 `coerceIn` 손 조립이었고, 배치 산식 object 는 "배치 경로는 모두 이 object 의 함수로 판정 · 집행한다" 고 규정한다. 경계 막힘 하이라이트([ADR-0308](/Decisions/ADR-0308-element조작이페이지벽에막히면막힌변의접촉구간을고정파랑네온으로잠깐밝힌다))는 그리기 끝점이 어느 변에 막혔는지를 clamp 전 포인터로 재야 한다. 어댑터가 먼저 페이지로 자르면 돌출량이 0 인 도형이 페이지 밖으로 나가도 받은 점은 이미 변 위라 막힘이 보이지 않는다. 한편 첫 단계의 사각형 clamp 는 화면 역변환(page-local 사상 5단계)과 한 helper(`PointEMU.clampTo`, presentation)를 공유해야 한다는 규칙이 있고, domain 은 presentation 을 볼 수 없다.

## Decision Drivers

- 막힌 변을 clamp 전 포인터로 잴 수 있어야 한다
- 배치 경계 산식은 한 object 에만 있다
- 사각형 clamp 산식은 한 helper 에만 있다 — 화면 역변환과 그리기가 공유
- 그리기 끝점의 결과 기하는 바뀌지 않는다
- domain 은 Android · presentation 에 의존하지 않는다

## Considered Options

- 끝점 clamp 자리: A 어댑터 clamp 유지 + 막힘 판정만 추가 / B 두 단계 clamp 를 배치 산식 한 함수로 옮기고 어댑터는 무clamp 점을 넘김
- 사각형 clamp helper: A presentation 에 두고 domain 함수에 같은 `coerceIn` 을 다시 씀 / B helper 를 domain 좌표 타입으로 내리고 화면 역변환 · 그리기가 함께 씀

## Decision Outcome

채택: 자리 B · helper B. A 는 어댑터가 먼저 잘라 돌출량 0 도형의 막힘을 보지 못하거나(자리), 같은 산식의 두 번째 사본을 만든다(helper).

1. `ElementPagePlacement.drawingEndpoint(pointer, page, outsetAt)` 가 끝점을 정한다 — clamp 전 owner page-local 포인터를 페이지 사각형으로 축별 clamp 하고, 그 점으로 잰 돌출량만큼 안쪽 사각형으로 한 번 더 축별 clamp 한다(안쪽 사각형이 퇴화하면 시작 쪽 변에서 돌출량 안쪽 한 점). 막힌 변은 포인터가 안쪽 사각형 밖인 쪽이다. 결과 점은 이전 두 단계와 같다.
2. 입력 어댑터는 owner 기준 무clamp 점을 그대로 `ShapeViewModel.updateDrawing` 에 넘긴다. owner page 미발견 프레임만 건너뛴다(그대로).
3. 도형 ViewModel 은 끝점 clamp 를 손으로 조립하지 않고 1 의 함수를 부른다 — 돌출량 산식(도형 종류 · 그리는 기하 · 스타일)은 람다로 넘긴다.
4. 사각형 축별 clamp helper 는 domain 좌표 타입의 멤버 `PointEMU.clampTo(RectEMU)` 다. page-local 사상 5단계와 1 의 첫 단계가 이 helper 하나를 쓴다.
5. 확정 시 만든 도형을 페이지 안으로 평행 이동해 추가하는 규칙은 그대로다.

## Consequences

- (+) 그리기 끝점도 배치 산식 object 의 함수로 판정 · 집행된다 — 규정 문면과 코드가 일치한다
- (+) 그리기 끝점의 막힌 변을 판정과 같은 자리에서 낸다
- (+) 사각형 clamp 산식이 계속 한 곳이다(domain)
- (−) `updateDrawing` 의 입력 의미가 "owner 사각형으로 clamp 된 점" 에서 "clamp 전 점" 으로 바뀐다 — 어댑터가 넘기는 좌표를 단언하는 테스트가 함께 바뀐다
- (−) 화면 역변환이 쓰는 helper 가 presentation 에서 domain 으로 옮겨 간다

## 근거 기록

- 이슈: [DOCUNOTE-323](https://starpiecenet.atlassian.net/browse/DOCUNOTE-323) / 분석 기점 commit: `299a5d240` (`presentation/compose/screens/layers/EditorInputLayer.kt:3586-3591` 어댑터 clamp, `application/viewmodel/ShapeViewModel.kt:253-271` 돌출량 안쪽 clamp, `presentation/rendering/InputCoordinateResolver.kt:486-487` 사각형 clamp helper, `presentation/rendering/ViewportManager.kt:586 · 845 · 912` helper 의 화면 역변환 소비, `domain/layout/ElementPagePlacement.kt:20-24` 배치 산식 단일 소재 규정)
- 결정: 2026-10-21 Planning (방침 — 경계 막힘 하이라이트의 그리기 끝점 막힘 판정에 필요한 자리 이전, 결과 기하 불변)
- 등재 판정: 실질 대안(끝점 clamp 자리 A/B · helper 자리 A/B) + 입력 어댑터 · Shape application · Layout domain · 화면 역변환을 가로지르는 모듈 횡단 + 기존 결정 두 건의 부분 대체 + "왜 어댑터가 끝점을 자르지 않나" 6개월 뒤 질문
