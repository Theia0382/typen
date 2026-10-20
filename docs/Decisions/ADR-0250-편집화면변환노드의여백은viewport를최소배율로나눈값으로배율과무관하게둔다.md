# ADR-0250: 편집 화면 변환 노드의 여백은 viewport 를 최소 배율로 나눈 값으로 배율과 무관하게 둔다 — pinch 중 크기 · 배치 불변

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-14 |
| 이슈 | DOCUNOTE-362 |
| 관련 모듈 | UI 조립 (Editor 콘텐츠 캔버스), Rendering (화면 합성층), Layout (TransformState) |
| 대체 | [ADR-0240](/Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다) 2항의 배치 값(가시 크기 offset) · [ADR-0246](/Decisions/ADR-0246-편집화면의프레임단위상태는그리는단계에서읽고뷰포트변환은composition밖에서읽는다) 3항의 content origin 배치 값(가시 크기) 부분 대체 |

## Context

편집 화면은 문서 본문과 오버레이를 변환 노드(inner Box) 아래에 두고, 그 노드에 zoom · pan 변환을 건다. 변환 노드는 문서 누적 크기에 여백을 더한 크기(padded)이고, 콘텐츠 Canvas · 페이지 chrome 레이어 · 콘텐츠 앵커 노드는 그 안의 같은 위치(content origin = 여백만큼 안쪽)에 놓인다. 여백은 어느 방향으로 밀어도 viewport 안이 노드 범위로 덮이게 하는 값이다([ADR-0026](/Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유) — viewport 안 underdraw 차단).

여백은 지금까지 가시 치수(`viewport / scale`)였다. 그래서 배율이 바뀌는 pinch 프레임마다 변환 노드의 측정 크기와 content origin 노드들의 배치가 바뀌었고, Compose UI 1.7.3 은 측정 크기 · 배치 위치가 바뀔 때마다 레이아웃 변화 통지(`onLayoutChange`)를 낸다. 접근성 서비스가 켜진 기기에서는 이 통지마다 화면 전체 semantics 트리를 다시 계산한다 — 변환 layer 의 속성 갱신 통지를 없앤 [ADR-0248](/Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다) 뒤에도 pinch 에는 이 통지가 남는다. 측정(debug, 접근성 서비스 켜짐, 사용자 pinch 약 4 s)에서 재계산이 39 회 났다.

화면 변환식 `screen = (content − offset) × scale + P × (1 − scale)` 은 여백 값과 무관하게 성립한다 — 변환 노드가 viewport 좌상단에 놓이고 content 점 c 가 노드 안 `c + 여백` 에 있으면, 이동을 `(−offset − 여백) × scale` 로 두는 한 여백이 소거된다. 그러므로 여백은 배율과 무관한 값이어도 된다.

[ADR-0240](/Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다) 은 같은 값(viewport / 최소 배율)을 Considered Options D 로 검토해 "정변환 산식을 바꾸고 노드 예산 절사가 훨씬 일찍 발동한다" 며 기각했다. 첫 사유는 ADR-0248 2항이 변환 원점을 노드 크기와 무관한 px 로 바꾸며 대상이 없어졌다 — 이동 산식은 바뀌지만 화면 변환식 · 산출 권위는 그대로다. 둘째 사유(절사 빈도)는 그대로 남는다.

## Decision Drivers

- pinch 중 레이아웃 변화 통지를 없앤다 — 변환 노드의 측정 크기와 content origin 배치가 배율과 무관해야 한다
- 어느 배율 · 어느 방향으로 밀어도 viewport 안이 노드 범위로 덮인다는 여유 cover([ADR-0026](/Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유))를 유지한다
- 화면 변환식 · 산출 권위(`TransformState.graphicsLayerSpec` 단일 산출) · 노드 치수 예산 절사([ADR-0099](/Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택))를 바꾸지 않는다
- content origin 배치(정수 px)와 변환 layer 의 이동량이 같은 값을 써야 한다

## Considered Options

- **A**: 여백 = `ceil(viewport / 최소 배율)` — 최소 배율의 가시 치수 이상이라 모든 배율의 가시 치수를 덮는다. 정수로 올림한다
- **B**: 여백 0 — 변환 노드 = 문서 누적 크기, content origin = (0, 0). 노드 예산 절사가 늘지 않고 구조가 가장 단순하지만, 여유 cover 불변식(ADR-0026)을 폐기해야 한다
- **C**: pinch 를 범위에서 뺀다 — 변환 노드 크기 · 배치를 배율 의존으로 둔다. pinch 의 재계산이 그대로 남는다

## Decision Outcome

채택: **A**.

1. **여백은 배율과 무관하다** — 변환 노드의 여백은 `ceil(viewport / 최소 배율)` 이다. 변환 노드 크기 = `min(문서 누적 크기 + 2 × 여백, 노드 예산)`, content origin 배치 = 여백, 변환 layer 이동 = `(−offset − 여백) × scale`. 세 값은 변환 산출 하나(`graphicsLayerSpec`)가 낸다.
2. **여백은 정수 px 이다** — content origin 노드는 여백만큼 정수 px 로 옮겨 놓고, 변환 layer 의 이동량도 같은 정수 여백을 쓴다. 배치(정수)와 이동량(실수)이 다른 값을 쓰던 때의 1 px 미만 어긋남이 없어진다.
3. **가시 치수의 소비처는 남는다** — pan 경계 clamp · 가시 페이지 컬링 · 배치 dim 의 viewport 덮개 사각형은 계속 가시 치수(`viewport / scale`)를 쓴다. 변환 노드 여백만 가시 치수에서 분리된다.

## Consequences

- (+) pinch 중 변환 노드의 측정 크기 · content origin 배치가 바뀌지 않아 레이아웃 변화 통지가 나지 않는다 — 시제품 실측(debug, 접근성 서비스 켜짐, 사용자 pinch)에서 재계산 39 회 → 0 회. 변환 노드 크기 · 배치는 viewport 크기 · 문서 치수가 바뀔 때만 바뀐다.
- (+) 여유 cover 는 모든 배율에서 지금의 최소 배율 때와 같은 넓이로 유지된다.
- (+) content origin 배치와 변환 이동량이 같은 정수 여백을 써서 정변환이 정확해진다 — 화면이 이전 빌드와 1 px 미만으로 달라진다(이전 빌드의 반올림 오차가 없어진 결과).
- (−) 노드 예산 절사가 모든 배율에서 최소 배율 때와 같은 조건으로 발동한다 — 세로 viewport 1,683 px 이면 문서 누적 높이 약 19,300 px 부터(이전에는 배율 1 에서 약 29,400 px 부터). viewport 폭이 높이보다 크면 가로가 더 이르다 — 폭 2,330 px 면 가로 누적 약 14,100 px 부터(이전 배율 1 에서 약 28,100 px)이고, 가로 누적은 좌우 넘김이면 폭의 합 · 상하 넘김이면 최대 폭이라 폭 넓은 용지 한 장(폭 1,500 mm 는 화면 밀도 약 240 dpi 이상 기기)으로도 넘는다. 절사는 노드 치수에만 걸리고 래스터 절단면이 아니다([ADR-0099](/Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택)) — 긴 문서의 끝 페이지 표시 · 입력은 실기기에서 확인한다.
- (−) [ADR-0240](/Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다) 이 기각한 선택지를 채택한다 — 그 기각 사유 가운데 정변환 산식은 ADR-0248 로 대상이 없어졌고, 절사 빈도는 위 귀결로 수용한다. ADR-0240 의 나머지(가시 페이지 목록 정체성 · 콘텐츠 Canvas 와 앵커 노드의 같은 배치 · 재기록 계기)는 그대로이고, 배치 값만 가시 크기에서 여백으로 바뀐다.

## 근거 기록

- 이슈: [DOCUNOTE-362](https://starpiecenet.atlassian.net/browse/DOCUNOTE-362) / commit: 구현 topic `9bc9539f5`
