# ADR-0125: 측정↔래스터 드리프트의 세그먼트 drawText 유지와 상한 봉인

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-09-21 |
| 이슈 | DOCUNOTE-270 |
| 관련 모듈 | Rendering, Layout |
| 대체 | — |

## Context

측정 격자를 정준 DPI(72f)에 고정하면([ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리)) 화면 매체에서는 측정 Paint(T = 11px@11pt)와 래스터 Paint(T = 42.78px@280dpi)의 크기가 달라진다. 텍스트 렌더러는 줄을 세그먼트(run 경계로 나뉜 조각) 단위로 그린다 — 세그먼트마다 `drawText(text, currentX, baselineY, paint)` 를 부르고 `currentX` 를 측정 EMU 의 px 환산만큼 전진시킨다. 세그먼트 안의 글리프 위치는 래스터 Paint 의 advance 가 정하고, 세그먼트 경계·정렬 기준·캐럿·선택 rect 는 측정 EMU 가 정하므로, 두 advance 의 차 δ 가 줄 끝에서 누적된다. 선형 advance([ADR-0124](/Docs/Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택)) 아래에서 δ 의 원천은 래스터 T 의 26.6 절사(72dpi 의 T 는 정확), advance 의 1/256 px 절사가 T 마다 다르게 떨어지는 것, EMU `toLong` 뿐이다 — 실측 상한은 단독 글리프 문단('1'·'J'·'가')에서 글리프당 ≤ 0.007px, 줄당 ≤ 0.5px@280 이고, 임의 글리프의 항별 도출식 상한은 ≈ 0.03px/글리프다. PDF(72dpi)는 두 Paint 의 T 가 같아 δ = 0 이다. 선형 advance 없이(hinted)는 'J' 66자 줄에서 −86px@280 로 ≈ 4 글리프가 어긋난다 — 그 경우 세그먼트 단위 유지는 불가능하다.

δ 와 별개로 현행에도 있는 항이 하나 더 있다. 줄바꿈기는 `breakText` 를 run 잔여 전체를 컨텍스트로 부르고, 잘린 세그먼트의 폭은 세그먼트만을 컨텍스트로 잰다. 따라서 세그먼트 마지막 글리프가 fit 판정에서는 커닝 advance, 세그먼트 폭에서는 비커닝 advance 로 잡혀 `line.width` 가 본문 폭을 세그먼트마다 ≤ |kern| 만큼 초과할 수 있다('J'+'J' 11pt = 0.4961px@72 = 6,301 EMU). 이 항은 측정↔래스터 사이의 δ 가 아니라 "fit 판정 폭 대 세그먼트 합" 의 잔차이며 정준화·플래그·`getRunAdvance` 와 무관하다.

캔버스 `scale` 로 정준 Paint 를 확대해 그리는 길은 Renderer Spec §1.3("캔버스 변환 트릭 사용 안 함")·`DefaultPageRenderer` KDoc("canvas.scale 접근은 Paint 속성과 충돌")·[ADR-0099](/Docs/Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택) 옵션 C 기각 사유("텍스트 래스터가 확대를 탐")와 정면으로 충돌한다.

## Decision Drivers

- 120Hz 예산 — 프레임 경로(`renderParagraph` 세그먼트 루프)는 코드 무변경이어야 하고, 프레임당 save/scale/restore 나 글리프 배열 유지 비용을 추가하지 않는다.
- 지각 정합 — [ADR-0036](/Docs/Decisions/ADR-0036-페이지표시슬라이스단일생산자계약) 의 취지("탭한 글리프 = 캐럿")를 정준화 뒤에도 지켜야 한다. 선형 advance 아래 δ ≤ 0.5px@280 은 1px 미만이라 사용자 가시 범위 밖이다.
- 계약 보존 — Renderer Spec §1.3 과 ADR-0099 옵션 C 기각 사유는 재개봉하지 않는다.
- 봉인 — δ 의 산식과 상한을 자동 가드로 고정해 이후 플래그·폰트·측정 경로 변경이 상한을 넘으면 즉시 드러나게 한다.

## Considered Options

- **A**: 세그먼트 단위 `drawText` 유지 + δ 산식·상한을 가드로 봉인. 프레임 비용 불변. 선형 advance 전제에서 δ 이론값 ≈ 0.
- **B**: 글리프 단위 배치 — 측정 시 정준 Paint 로 셰이핑한 글리프 위치를 EMU 로 보관하고 래스터는 위치 × d/c 로 `Canvas.drawGlyphs`. δ = 0 을 구조로 보장하나 텍스트 렌더러·측정 계약(`ITextMeasurement` 의 위치 리스트, 글리프 id·Font 캐시)을 함께 재작성하는 규모.
- **C**: 국소 `canvas.scale(d/c)` 뒤 정준 Paint 로 `drawText`. δ = 0 이나 Renderer §1.3·`DefaultPageRenderer` KDoc·ADR-0099 옵션 C 를 역전한다.

## Decision Outcome

채택: **A**. 세그먼트 단위 `drawText` 를 유지하고 프레임 경로는 코드 무변경으로 둔다. 봉인 가드는 두 leg 다 — **leg ①** 렌더 δ: 측정 스택의 line layout 에 대해 래스터 풀(280dpi)의 `getRunAdvance` 합과 `line.width` 의 px 환산 차가 단독 글리프 문단 3종('1'·'J'·'가')에서 줄당 ≤ 0.5px, 한글 혼합 문단에서 ≤ 0.03px × 글리프 수(도출식)이며, 같은 픽스처를 hinted 기본 Paint 로 재산출하면 |δ| ≥ 20px 인 줄이 존재해야 한다(오라클이 플래그 차이를 실제로 감지함을 증명하는 부정 대조). **leg ②** 커닝 경계: 단독 글리프 픽스처 3종에서 `line.width ≤ 본문 폭 + 6,301 EMU × 세그먼트 수` — 세그먼트마다 ≤ |kern| 이므로 세그먼트 수는 경계 수의 보수적 상계이며, `getRunAdvance` 적용 뒤(세그먼트 폭의 정수 px 올림이 사라진 뒤)에 도출로 성립하는 계약이다. 혼합 문단의 커닝 쌍은 산정하지 않았으므로 leg ② 에서 제외한다. hit-test·캐럿 축은 같은 측정 풀 산출이라 별도 자동 가드를 두지 않고 실기기 ink 대비로 닫는다.

B 는 선형 advance 가 δ 를 구조에서 없앤 뒤에는 실익이 없고, C 는 어느 경우에도 배제한다. 선형 advance 가 120Hz 회귀로 되돌려지면(ADR-0124 복귀 경로) 그때 B 로 승격하며 본 ADR 을 supersede 한다.

## Consequences

- (+) 텍스트 렌더러의 프레임 경로가 한 줄도 바뀌지 않는다 — 정준화의 프레임 비용은 래스터 Paint 플래그뿐이다.
- (+) δ 상한이 자동 가드(NATIVE 그래픽 모드, 실 폰트)로 봉인된다. 부정 대조 leg 가 오라클의 비공허성을 함께 증명한다.
- (+) Renderer Spec §1.3 과 ADR-0099 옵션 C 기각 사유가 그대로 보존된다.
- (−) 화면에서 줄 끝·정렬 기준·캐럿·선택 rect 가 ink 경계와 ≤ 0.5px@280(단독 글리프) 어긋난다 — 1px 미만이라 수용한다.
- (−) 커닝 경계 항은 현행 그대로 남는다. 구조적 해소(세그먼트 폭도 run 컨텍스트로 재기, 또는 `breakText` 를 세그먼트 컨텍스트로)는 줄바꿈 결과를 바꾸는 별개 사안이다.
- (−) 0.5px 리터럴은 단독 글리프 픽스처에서만 실측된 값이다. 혼합 문단에 같은 리터럴을 적용하면 false-RED 가 날 수 있어 도출식 상한을 따로 둔다.

## 근거 기록

- Worklog: [Iter01 Investigation 01](/Worklogs/2xx/27x/DOCUNOTE-270/Iter01-Investigation-01-레이아웃측정정준DPI도입조사) §4.4(D3 후보 표·C 선례 충돌) · [Iter01 Investigation 02](/Worklogs/2xx/27x/DOCUNOTE-270/Iter01-Investigation-02-spike실측D2D3확정) §8.2(글리프당 δ)·§8.3(줄 끝 δ)·§8.4(커닝 경계 항) · [Iter01 Planning 01](/Worklogs/2xx/27x/DOCUNOTE-270/Iter01-Planning-01-정준DPI측정래스터풀분리설계) §2.2·§2.5 G3·P19
- 관련 결정: [ADR-0124](/Docs/Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택)(δ 이론값 0 의 전제) · [ADR-0099](/Docs/Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택)(옵션 C 기각 보존) · [ADR-0036](/Docs/Decisions/ADR-0036-페이지표시슬라이스단일생산자계약)(지각 정합 취지)
