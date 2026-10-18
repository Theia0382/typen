# ADR-0278: 화면 dim 은 테마 scrim 에 두 단계 농도를 씌운 정의 하나와 구멍 뚫기 그리기 하나로 두고, 이미지 자르기 모드는 source rect 밖을 2단계 · source rect 안 crop rect 밖을 1단계로 어둡게 한다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-17 |
| 이슈 | DOCUNOTE-324 |
| 관련 모듈 | UI (테마 — dim 단계 · 색 해상), Rendering (구멍 뚫기 그리기 · crop 미리보기), Image (이미지 배치 dim · 자르기 미리보기), 색상 팔레트 · 스포이드 (창 dim) |
| 대체 | — |

## Context

앱이 직접 그리는 화면 dim 은 네 곳이었다. 색상 팔레트 모달 창의 scrim(테마 scrim × 0.2, 상수 하나), 스포이드 카드(팔레트 상수를 참조해 고를 영역 밖을 어둡게 — Compose `Path` EvenOdd), 이미지 배치 모드(테마 scrim × 0.2 를 따로 정의한 상수, 같은 EvenOdd 그리기를 한 번 더 구현), 이미지 자르기 미리보기(검정 50% 고정 색, 테마 무관, source rect 안 · crop rect 밖을 축 정렬 띠 넷으로)다. 같은 0.2 가 상수 둘로, 구멍 뚫기가 두 번 구현되어 있었고, 자르기 dim 은 색 · 농도 · 방식이 모두 달랐다.

자르기 모드에서 crop rect 를 돌릴 수 있게 되면서(ADR-0276) source rect 가 crop rect 에 대해 기울어, 축 정렬 띠 넷은 기운 source rect 에 맞지 않게 되었다. 사용자는 자르기 중인 source 와 자를 범위를 함께 강조하도록 source rect 밖을 강하게, source rect 와 crop rect 사이를 약하게 어둡게 하고, 다른 dim 코드도 함께 통합하라고 요구했다. Material 대화상자의 플랫폼 dim 은 앱이 색 · 농도를 정하지 않으므로 대상이 아니다.

## Decision Drivers

- 같은 지식(농도 · 색 출처 · 구멍 뚫기)은 한 곳에 둔다
- 팔레트 · 스포이드 · 이미지 배치의 화면은 바뀌지 않아야 한다
- 렌더러는 테마를 모른다 — 색은 호출하는 화면 레이어가 해상해 넘긴다
- 자르기 미리보기는 렌더러의 Android Canvas 에서 그리고, 2단계 dim 은 긴 문서 끝까지 덮어야 한다

## Considered Options

- 단계: A 소비자마다 상수 / B 단계 이름 둘(1단계 · 2단계)을 한 곳에서 정의
- 그리기 표면: A Compose `DrawScope` 로 통일(렌더러가 Compose 에 의존) / B Android Canvas 함수 하나(Compose 레이어는 `nativeCanvas` 로 부름)
- 자르기 dim: A source rect 안 · crop rect 밖만 한 단계(현행 범위) / B source rect 밖 2단계 + source rect 안 · crop rect 밖 1단계
- 2단계 농도 시작값: A 1단계를 두 번 겹친 0.36 / B 지금 자르기 dim 농도 0.5

## Decision Outcome

채택: 단계 B · 그리기 B · 자르기 B · 시작값 B.

1. **단계 정의 하나** — dim 색은 테마 `scrim` 이고, 농도는 1단계 0.2 · 2단계 0.5 두 이름을 테마 모듈 한 곳에서 정의한다. 색 해상도 그 곁의 함수 하나다. 팔레트 모달 · 스포이드 · 이미지 배치는 1단계를 쓴다(값 0.2 그대로 — 화면 불변).
2. **구멍 뚫기 그리기 하나** — "바깥 도형을 칠하되 구멍들을 뺀다(EvenOdd)" 를 렌더 모듈의 Android Canvas 함수 하나로 두고, 스포이드 · 이미지 배치 · 자르기 미리보기가 쓴다.
3. **자르기 모드 dim** — source rect 밖(편집 캔버스의 나머지 — 다른 페이지 내용 · 다른 element 포함)은 2단계, source rect 안 · crop rect 밖은 1단계, crop rect 안은 없다. 2단계의 바깥 사각형은 이미지 배치 dim 과 같은 출처(문서 누적 치수 + viewport 여유)라 긴 문서 끝까지 덮는다. 그리는 순서는 2단계 dim → source 이미지 → 1단계 dim 이다. 화면 전용이며 PDF · 썸네일에는 나타나지 않는다.
4. **2단계 농도** — 0.5, 상수 하나다(실기기 체감으로 확정 — 사용자 "적당함").

근거: 소비자별 상수는 "같은 값" 을 주석으로만 묶어 한쪽만 바뀌는 drift 를 남긴다. Compose 통일은 렌더러가 Compose 에 의존하게 해 층을 거스르고, Android Canvas 함수는 Compose 레이어가 이미 `nativeCanvas` 로 렌더러를 부르는 경로에 그대로 맞는다. 자르기 dim B 는 사용자 요구 그대로다. 시작값 0.5 는 지금 자르기 dim 의 농도라 체감 기준이 있다.

## Consequences

- (+) dim 농도를 바꾸는 곳이 하나이고, 구멍 뚫기의 구현이 하나다.
- (+) 자르기 미리보기의 dim 이 기운 source rect 에서도 맞고, 테마 scrim 을 따른다.
- (−) 자르기 모드에서 source rect 안 · crop rect 밖이 지금(검정 50%)보다 밝아지고(1단계), source rect 밖이 새로 어두워진다.
- (−) source rect 경계에서 2단계 구멍과 이미지 가장자리 안티앨리어싱이 겹쳐 가는 선이 비칠 수 있다 — 실기기 확인 대상이다.
- (·) 팔레트 창 dim 의 "테마 scrim · 알파 0.2 · 상태바 제외"([ADR-0153](/Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회) 2항), 스포이드 카드의 "팔레트와 같은 dim"([ADR-0173](/Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드) 4항), 이미지 배치의 "페이지 바깥 dim"([ADR-0165](/Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상) 1항)은 값 · 색 · 범위가 그대로다 — 이 결정은 그 정의의 위치를 한 곳으로 모은다.

## 근거 기록

- 이슈: [DOCUNOTE-324](https://starpiecenet.atlassian.net/browse/DOCUNOTE-324) / commit: 등재 시점 topic 기점 `b0bdfa63d` (`PaletteModalWindow.PaletteModalScrimAlpha` · `ImagePlacementDimLayer.PLACEMENT_DIM_ALPHA` · `EyedropperCard.drawDimWithHoles` · `ImageRendererImpl.CROP_DIM_COLOR_ARGB` · `ImageRendererImpl.drawCropDim`)
- 사용자 요구(2026-10-17): "소스 사각형 외 부분을 강하게 dim하고(2단계 dim) 소스와 크롭 사이 부분을 약하게 dim(1단계 dim) … 동시에 다른 dim 코드들도 같이 통합"
- 관련 결정: [ADR-0276](/Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다)(자르기 모드 crop rect 회전 — crop rect 에 대해 기운 source rect) · [ADR-0153](/Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회) · [ADR-0173](/Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드) · [ADR-0165](/Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상) (값 · 범위 유지)
