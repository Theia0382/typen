# ADR-0124: 텍스트 측정·래스터 Paint 의 선형 advance 채택 — 측정 풀 LINEAR · 래스터 풀 LINEAR+SUBPIXEL · getRunAdvance

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-09-21 |
| 이슈 | DOCUNOTE-270 |
| 관련 모듈 | Layout (presentation/layout), Rendering |
| 대체 | — |

## Context

측정 DPI 를 72f 로 고정([ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리))해도 Paint 의 advance 가 어떻게 양자화되는가는 별개의 축이다. 실기기 spike(8 플래그 조합 × 3 DPI × 3 글리프)가 확정한 기제는 다음과 같다. 기본 플래그(비선형) Paint 에서 HWUI 는 `textSize` 를 정수 ppem 으로 절사하고(`MinikinUtils` — `isLinearMetrics() ? size : (int) size`), 힌팅이 그 ppem 의 advance 를 정수 px 로 반올림하며, 셰이핑 커닝이 비반올림으로 더해진다. 그 결과 같은 문서의 줄당 문자 수가 DPI 마다 다르다('J' 66/68/71 · '1' 61/62/62 @ 72/160/280). 8 조합은 실질 3등급(DEFAULT / HINTING_OFF / LINEAR)으로 붕괴하며, **DPI 무관 동일 줄바꿈을 주는 최소 플래그 집합은 `LINEAR_TEXT_FLAG` 하나**다 — LINEAR 에서 advance 는 `trunc₂₅₆(a_em × trunc₆₄(T))` 로 em 에 선형(잔차 ≤ 2/256 px)이고 자/줄은 68/68/68 · 60/60/60 · 36/36/36 으로 일치한다. `SUBPIXEL_TEXT_FLAG` 단독은 측정에 무영향(SUBPIXEL ≡ DEFAULT)이고, `HINTING_OFF` 단독은 ppem 절사가 남아 불충분하다.

플래그를 측정 풀에만 켜고 래스터 풀은 기본으로 두면(측정만 선형) 화면의 줄 끝이 측정보다 11~15pt 짧아지고 PDF 는 본문 폭을 6.3pt 초과한다 — 측정과 래스터가 서로 다른 격자를 쓰는 조합은 두 매체 모두에서 가시적이다. 양쪽을 선형으로 두면 PDF 의 드리프트는 정확히 0 이고 화면(280dpi)은 줄당 ≤ 0.5px 다.

또 하나의 양자화 원천이 spike 에서 드러났다 — `Paint.measureText` 는 Java 층에서 `Math.ceil` 을 적용해 세그먼트 폭·캐럿 X 를 측정 DPI 의 정수 px 로 올린다. 72dpi 에서 1px 은 12,700 EMU = 3.9px@280 이라 정준화가 이 잔차를 현행 대비 3.9배로 키운다. `Paint.getRunAdvance` 는 같은 셰이핑 경로에서 올림 없이 float advance 를 돌려준다.

## Decision Drivers

- 결정론 — 정준 격자의 정의 자체가 "플래그 등급" 에 걸려 있다. 선형 advance 는 FreeType 세대·HWUI ppem 절사와 무관한 순수 정수 산술이다(T = 11.0 이 26.6 에 정확).
- 측정↔래스터 정합 — 두 Paint 가 같은 산식의 advance 를 내야 세그먼트 단위 `drawText` 를 유지한 채 드리프트를 구조에서 없앨 수 있다([ADR-0125](/Docs/Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인)).
- 120Hz 예산 — 프레임 경로의 변경은 래스터 Paint 의 플래그뿐이어야 한다. `SUBPIXEL_TEXT_FLAG` 는 Skia 글리프 캐시 변형을 늘릴 수 있어 유일한 신규 위험이다.
- 플랫폼 권고 — `Paint.java` 는 LINEAR 와 함께 SUBPIXEL 을 켜서 글리프 위치의 정수 px 스냅을 막으라고 적는다. spike 의 시각·ink 폭 프록시는 이 조합에서 채록됐다.
- 세그먼트 컨텍스트 보존 — `getRunAdvance` 의 셰이핑 컨텍스트를 세그먼트 `[start, end)` 로 두면 `TextRenderer` 의 세그먼트 `drawText` 와 커닝 경계가 같다.

## Considered Options

- **A**: 기본 플래그 유지(hinted 정수 px advance). 검증된 현행 거동이나 화면 드리프트가 줄 끝 ≈ 4 글리프('J' 66자 줄 −85.5px@280)라 글리프 단위 배치(D3=B)가 필요해진다.
- **B**: 측정 Paint 만 `LINEAR_TEXT`(+SUBPIXEL). C 에 지배당한다 — 화면 −11~−15pt, PDF 본문 폭 초과 +6.3pt.
- **C**: 측정·래스터 Paint 모두 선형 advance. 세 매체 드리프트 이론값 0(PDF 정확히 0), 양자화 없음, 힌팅 동일성 전제 제거.

## Decision Outcome

채택: **C**. `PaintPoolRole` 이 플래그 조합의 SSoT 다 — **측정 풀 = `isLinearText = true`**(필요충분 — SUBPIXEL 은 측정 무영향이라 켜지 않는다), **래스터 풀 = `isLinearText = true ∧ isSubpixelText = true`**. 풀 Paint 생성 시 base 로 설정하고 `configurePaint` 에서 재보장한다(풀 순환 재사용 누수 방지 — `textSkewX` 와 같은 이유). `hinting` 은 기본(ON) 유지 — LINEAR 하에서 advance 에 무영향(LINEAR ≡ HINTING_OFF_LINEAR)이며 글리프 형상 규정은 건드리지 않는다. `AndroidTextMeasurement.measureTextWidth` 는 `measureText` 대신 `getRunAdvance(text, start, end, start, end, false, end)` 를 쓴다 — 등가 전제는 letterSpacing 미설정(풀이 설정하지 않음)과 `isRtl = false`(RTL 스크립트는 내장 폰트 서브셋 밖).

되돌림 경로: 실기기 120Hz 검증이 회귀를 보이면 **1차 fix-up 은 래스터 풀의 SUBPIXEL 제거**(측정·줄바꿈·PDF 무영향, 화면 글리프 위치만 정수 px 스냅). 그래도 회귀면 복귀는 **A + 글리프 단위 배치**(본 ADR 과 ADR-0125 만 supersede, ADR-0123·0126 유지)다. 래스터 LINEAR 만 해제하는 한 줄 복귀는 B 이고 그 수치로 채택 불가하다.

## Consequences

- (+) 줄바꿈이 FreeType 세대·HWUI ppem 절사·힌팅에 무관해진다. 정준 격자가 "72dpi 의 hinted 정수 px" 가 아니라 "선형 advance × pt" 로 정의된다.
- (+) PDF 의 측정↔래스터 드리프트가 정확히 0, 화면은 줄당 ≤ 0.5px@280 — 세그먼트 단위 `drawText` 를 유지할 수 있다.
- (+) 세그먼트 폭·캐럿 X 의 정수 px 올림이 사라진다(`getRunAdvance`).
- (−) 화면 글리프 위치가 정수 px 스냅을 벗어난다(SUBPIXEL) — 시각 품질 프록시는 spike 로 확인했으나 프레임 시간은 실기기 검증 대상이며, 회귀 시 SUBPIXEL 제거가 첫 처분이다.
- (−) 정준 격자의 정의 자체가 바뀌므로(hinted 72 → linear 72) PDF·썸네일 산출도 현행과 달라진다 — 썸네일 렌더 규약 마커가 올라가 디스크 캐시가 전량 재생성된다.
- (−) 결정론의 상한은 유지된다 — 내장 폰트 서브셋 밖 글리프(시스템 fallback)와 단어 분절축은 밖이다.
- (−) Robolectric LEGACY 는 텍스트 플래그 setter 를 shadow 하지 않아 플래그 단언이 관측되지 않는다 — 플래그 봉인 가드는 NATIVE 그래픽 모드에만 둔다.

## 근거 기록

- Worklog: [Iter01 Investigation 02](/Worklogs/2xx/27x/DOCUNOTE-270/Iter01-Investigation-02-spike실측D2D3확정) §3(실측)·§4(모델)·§5(레버 분리)·§8.1(measureText 올림)·§8.3(줄 끝 δ 표)·§9.3(P12·P13) · [Iter01 Investigation 01](/Worklogs/2xx/27x/DOCUNOTE-270/Iter01-Investigation-01-레이아웃측정정준DPI도입조사) §4.2(D2 후보) · [Iter01 Planning 01](/Worklogs/2xx/27x/DOCUNOTE-270/Iter01-Planning-01-정준DPI측정래스터풀분리설계) §2.1.1·§2.1.3·§2.4 R1
- 관련 결정: [ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리) · [ADR-0125](/Docs/Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인) · [ADR-0007](/Docs/Decisions/ADR-0007-앱내장폰트채택)(서브셋 예외 승계)
- spike commit: `eb386f7d` (`CanonicalDpiAdvanceSpikeTest`, 실기기 API 36 채록 — 원시값은 Investigation 02 §12)
