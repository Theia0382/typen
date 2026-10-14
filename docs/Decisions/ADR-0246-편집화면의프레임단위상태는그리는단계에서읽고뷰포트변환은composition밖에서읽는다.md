# ADR-0246: 편집 화면의 프레임 단위 상태는 그리는 단계에서 읽고 뷰포트 변환은 composition 밖에서 읽는다 — 상위 Composable 은 전이 값만 구독한다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (3항의 배율 · 이동 · 변환 원점을 블록형 graphicsLayer 가 layer 속성 갱신 단계에서 읽는 부분 · 5항 — [ADR-0248](/Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다) 로, 3항의 나머지(padded 크기와 content origin 배치의 가시 크기를 layout 블록이 읽는 부분) — [ADR-0250](/Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다) 로 부분 대체) |
| 결정일 | 2026-10-11 |
| 이슈 | DOCUNOTE-309 |
| 관련 모듈 | UI 조립 (Editor 화면 · 콘텐츠 캔버스), Rendering (화면 합성층) |
| 대체 | — |

## Context

편집 화면에는 조작하는 동안 프레임마다 새 값이 나오는 상태가 넷 있다 — 선택 도형 · 이미지 element(이동 · 크기 · 회전 · crop 드래그), 도형 그리기 미리보기, 이미지 배치 고스트, 뷰포트 변환(pan · zoom). Editor 화면 루트 Composable 은 선택 element 를 본문에서 읽어 툴바 패널의 스타일 · 도형 종류를 파생했고, 콘텐츠 캔버스 Composable 은 네 상태를 모두 본문에서 읽었다. 그래서 값이 바뀌는 프레임마다 두 본문(각각 1,800 · 2,000 줄 규모)이 다시 구성됐다.

측정 기준선(SM-X910, 비디버그 측정 빌드, 시나리오별 5 회차)에서 UI 스레드 프레임 시간 P50 가운데 Compose 재구성 처리(`Recomposer:recompose`)의 몫은 element 드래그 1.80 / 4.03 ms, pan 0.83 / 2.91 ms, pinch 0.70 / 2.63 ms 였다. element 드래그는 한 프레임에 composition 구성 처리(`Compose:recompose`)가 셋 열렸다. 다만 같은 프레임의 RenderThread 비용(P50 4.5 ~ 6.1 ms)은 재구성과 무관해, 재구성을 없애도 120Hz 판정(frameOverrunMs P95 ≤ 0)이 달성에 이를 것으로 보지는 않았다.

뷰포트 변환의 읽기를 옮기면 변환 노드(inner Box)의 modifier 형태가 바뀐다. 그 노드는 정변환 권위(`TransformState.graphicsLayerSpec` 단일 산출 — 배율 · 이동 · center-pivot 변환 원점 · 노드 예산 절사한 padded 치수)를 layer 로 인코딩하는 자리이고, 콘텐츠 앵커 노드의 조상 clip 소유가 viewport 하나뿐이라는 봉인 가드가 그 조상 체인의 modifier 원소를 관측한다. 람다형 `graphicsLayer { }` 는 clip 값을 관측면에 싣지 않아 그 봉인이 "판정 불능"으로 실패한다.

## Decision Drivers

- 화면 120Hz 목표 — 조작 프레임의 UI 스레드 재구성 비용을 그 상태를 그리는 노드의 다시 그리기 · layer 갱신 · 배치로 줄인다
- 정변환 산식 · center-pivot · 노드 예산 절사 · viewport clip 소유를 바꾸지 않는다 — 읽는 단계만 옮긴다
- 콘텐츠 Canvas 재기록 계기(가시 페이지 집합 · 문서 변경 등)와 그 계기를 싣는 목록 정체성을 그대로 둔다
- 조작 중 element 의 렌더 인계(레이어가 그리고 본문 Canvas 는 같은 id 를 합성에서 제외)가 한 프레임 안에서 같은 값을 본다
- 봉인 가드가 관측하지 못하는 형태(배치 단계 layer 블록)를 프로덕션에 새로 들이지 않는다

## Considered Options

- **A**: 뷰포트 변환까지 포함한다 — 변환을 layer 속성 갱신 단계(블록형 `graphicsLayer`) · layout 단계(크기 · 배치 블록) · 파생 상태(가시 페이지 · 현재 페이지)에서 읽고, 선택 element · 도형 미리보기 · 배치 고스트는 그리는 레이어의 그리기 단계에서 읽는다
- **B**: element 드래그 · 도형 그리기 · 배치 고스트만 고치고 변환 축은 후속으로 둔다 — keystone 표면은 그대로지만 pan · pinch 프레임의 캔버스 재구성이 남는다
- **C**: pan 만 — 이동 성분만 composition 밖으로 옮기고 배율 의존 읽기(padded 치수 · 메뉴 gap)는 composition 에 둔다 — pinch 재구성이 남고, graphicsLayer 인자를 두 단계에서 나눠 읽어 단일 산출의 표현이 갈라진다. 이동만 layer 블록으로 옮겨도 봉인 관측 문제는 A 와 같다

상위 Composable 의 전이 값 구독 형태로는 ViewModel 이 `map { }.distinctUntilChanged()` 흐름을 공개하는 안, presentation 이 같은 흐름 사상을 기억해 따로 수집하는 안도 검토했다. 둘 다 같은 element 를 두 수집 경로로 읽어 한 프레임 안에서 패널 표시값과 스타일 편집의 builder base 가 갈릴 수 있고, 앞의 안은 Application 공개 API 를 늘린다. 같은 collect State 에서 파생 상태(`derivedStateOf`)로 좁히면 단일 수집을 유지한다.

## Decision Outcome

채택: **A**. 산출 함수(`graphicsLayerSpec` · `visibleSize` · `getPageViewports` · `screenToContent`)와 그 입력 · 결과는 그대로 두고, 프레임 단위 값을 읽는 단계만 옮긴다.

1. **상위는 전이 값만** — Editor 화면 루트와 콘텐츠 캔버스 본문은 프레임 단위 상태의 값을 읽지 않는다. 필요한 전이 값(선택 id · 패널 스타일 · 도형 종류 · owner 페이지 · 가시 페이지 목록 · 현재 페이지)만 같은 State 의 파생 상태로 구독하므로, 그 값이 바뀐 프레임에만 다시 구성된다.
2. **값 전체는 그리는 단계에서** — 도형 · 이미지 레이어, 배치 고스트, 배치 dim 은 프레임 단위 값을 provider 로 받아 그리기 단계에서 읽는다. 바뀌면 그 노드만 다시 그린다.
3. **뷰포트 변환은 composition 밖에서** — 배율 · 이동 · 변환 원점은 블록형 `graphicsLayer` 가 layer 속성 갱신 단계에서, padded 크기와 content origin 배치의 가시 크기는 layout 블록의 측정 람다가 읽는다. content origin 배치는 layer 를 만들지 않는 배치(값형 offset 과 같은 `placeRelative`)로 하고, 정수 px 원점과 세 노드의 한 값 공유를 유지한다.
4. **가시 페이지 목록의 정체성은 그대로** — 목록 산출을 파생 상태 안으로 옮기고, 같은 페이지 · 같은 원점이면 직전 인스턴스를 쓰는 판정([ADR-0240](/Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다))을 그 안에서 쓴다. 콘텐츠 Canvas 그리기 람다는 목록 값을 캡처하므로 재기록 계기는 바뀌지 않는다. ADR-0240 이 파생 State 를 "본문이 어차피 변환을 읽어 재구성되므로 독자 절감이 없다"며 택하지 않은 전제를 이 결정이 없앤다 — 0240 의 결정 문면은 그대로다.
5. **조상 clip 봉인의 관측은 블록을 실행해 얻는다** — 봉인 가드는 람다형 `graphicsLayer` 원소의 블록을 관측용 scope 에서 실행해 clip 값을 읽는다. 실행이 실패하면 판정 불능으로 남긴다.

## Consequences

- (+) element 드래그 · 도형 그리기 · 배치 고스트 · pan · pinch 프레임에 Editor 화면 루트와 콘텐츠 캔버스 본문이 다시 구성되지 않는다(가시 페이지 집합 · 현재 페이지 · 조작 mode 가 바뀌는 프레임은 예외). 재구성 횟수는 앱 trace 구간으로 실기기 측정과 단위 테스트가 같이 센다.
- (+) 프레임 단위 상태를 어느 단계에서 읽는지가 한 규칙이 된다 — 새 프레임 단위 상태도 그리는 레이어의 그리기 단계나 layout · layer 블록에서 읽는다.
- (−) 이미지 crop 드래그 프레임에는 루트가 계속 다시 구성된다 — 패널 이미지 스타일은 스타일 편집의 builder base 라 crop 을 포함한 전체 스타일로 파생해야 하고, crop 은 프레임마다 바뀐다.
- (−) 변환 노드의 modifier 형태가 값형에서 블록형 · layout 블록으로 바뀐다. 정변환 산식은 같지만 노드 형태를 관측하는 가드(조상 clip 봉인 · 소스 게이트 계수)가 함께 바뀐다. 봉인의 관측은 블록 실행 시점 값이며, 관측 scope 와 실제 layer scope 의 입력 차이(노드 크기 등)에 기대는 블록은 봉인의 사각이 될 수 있다.
- (−) 재구성이 줄어도 RenderThread 비용은 그대로라 120Hz 판정은 미달로 남을 수 있다 — 판정 · 수치는 실기기 측정으로만 적는다.

## 근거 기록

- 이슈: [DOCUNOTE-309](https://starpiecenet.atlassian.net/browse/DOCUNOTE-309) / commit: 설계 기점 dev `7f0cdc876`
