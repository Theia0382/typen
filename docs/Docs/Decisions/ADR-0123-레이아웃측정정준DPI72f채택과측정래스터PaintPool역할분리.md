# ADR-0123: 레이아웃 측정 정준 DPI 72f 채택과 측정·래스터 PaintPool 역할 분리

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-09-21 |
| 이슈 | DOCUNOTE-270 |
| 관련 모듈 | Layout, Rendering, Export, Library, DI |
| 대체 | Supersedes [ADR-0039](/Docs/Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리) |

## Context

텍스트의 줄바꿈과 페이지 수용 경계(fit)는 `Paint` 의 px 도메인에서 측정된다 — `textSize = pt × (dpi / 72)` px 로 설정된 Paint 가 `breakText`·advance 를 내고, 그 px 가 EMU 로 역변환되어 line 경계가 된다. 측정에 쓰이는 `PaintPool` 인스턴스는 하나이고, 같은 인스턴스를 텍스트 래스터(`TextRenderer`)도 쓴다. 그래서 측정 DPI 는 언제나 매체 DPI 와 같았다 — 화면은 기기 density × 160(실측 기기 280), PDF·썸네일은 72f. 결과로 같은 문서의 줄당 문자 수가 매체 사이('1' 반복 11pt: 화면 62 / PDF 61)와 기기 density 사이에서 달라진다. 앱 내장 폰트([ADR-0007](/Docs/Decisions/ADR-0007-앱내장폰트채택))와 결정론적 브러시로 세운 "멀티 디바이스 시각 일관성" 이 텍스트 축에서는 성립하지 않았고, [ADR-0039](/Docs/Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리) 는 이 발산을 닫는 방향("측정을 고정 기준 DPI 의 Paint 로, 매체 DPI 는 래스터화에만")을 확인하되 착수를 별도 이슈로 이연하며 재개봉 조건을 "기기 무관 동일 줄바꿈이 제품 요건으로 올라오면" 으로 적었다. 그 조건이 발동했다 — 본 이슈의 목표가 제품 목표의 텍스트 축 완성이다. 본 결정은 0039 의 이연을 종료하는 것이지, 당시 이연이 옳지 않았다는 판정이 아니다.

발산의 기제는 실기기 spike 로 확정됐다. 비선형(기본 플래그) Paint 에서 HWUI 는 `textSize` 를 정수 ppem 으로 절사한 뒤 힌팅이 advance 를 정수 px 로 반올림한다 — 72dpi 에서는 11pt → T = 11.0 이라 절사 손실이 없고, 280dpi 에서는 42.78 → 42 로 advance 가 −1.8% 왜곡된다. 따라서 "어느 DPI 를 정준으로 삼는가" 는 "어느 격자에서 half-pt 크기가 정확히 표현되는가" 와 결합된 문제다.

이 결정은 [ADR-0099](/Docs/Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택) 를 재개봉하지 않는다. 0099 는 옵션 C("콘텐츠 픽셀의 기준 DPI 를 화면 배율에서 분리")를 세 갈래 사유로 기각했다 — 예산 초과 자체가 사라지지 않음 · DPI 단일 권위 규약과 시각 일관성 규약을 바꿈 · 텍스트 래스터가 확대를 타게 됨. 이 중 "DPI 단일 권위 규약 변경" 은 본 결정이 의도적으로 수행하는 변경이다(Overview §5.1 의 "매체 차이는 DPI 스칼라 하나" 를 측정 정준 DPI / 래스터 DPI 두 역할로 분리). 그러나 기각의 결정적 사유인 "텍스트 래스터가 확대를 탐" 과 "예산 초과 미해소" 는 본 설계에 해당하지 않는다 — 고정하는 것은 **측정** 격자뿐이고 래스터는 매체 DPI 에 그대로 두므로 화면 글리프는 여전히 화면 배율로 그려지며, 노드 extent 는 래스터 DPI 로 산출되어 0099 옵션 A 의 예산 절사도 무접촉이다. 캔버스 `scale` 트릭은 어느 경우에도 쓰지 않는다([ADR-0125](/Docs/Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인)).

`.dnote` wire 에는 격자 정보를 싣지 않는다 — [ADR-0023](/Docs/Decisions/ADR-0023-오버플로cover불변식합집합모델확정) 의 기각 기준("파일에 격자 정보")을 승계한다. 저장된 line 경계·`flowRange` 는 [ADR-0038](/Docs/Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅) 규정 3 대로 파생 힌트로 남고, 소비 시점 재-layout(규정 1)이 언제나 우선한다.

## Decision Drivers

- 제품 목표 — 앱 내장 폰트·결정론적 브러시가 보장하는 시각 일관성을 텍스트 줄바꿈·페이지네이션 축까지 확장한다. 수용 증거는 "서로 다른 래스터 DPI 로 조립한 엔진들의 `layoutDocument` 산출 chain 이 동일함".
- 정확성 — EMU ↔ px 역변환에 float 오차가 없어야 한다. 72dpi 의 1px = 12,700 EMU 정수(1 pt = 12,700 EMU 와 동치).
- 정확성 — half-pt wire 크기(`fontSize` 단위) 전부가 FreeType 26.6 고정소수점에 정확히 표현되어야 절사 손실이 0 이다. T = pt 인 격자는 72dpi 뿐이다.
- PDF 와의 정합 — PDF 좌표계는 1pt = 1/72 inch 라 72dpi 측정 공간은 PDF pt 공간과 같다. PDF 매체에서는 측정 Paint 와 래스터 Paint 의 크기가 같아 측정↔래스터 드리프트가 정확히 0 이다.
- 120Hz 예산 — 측정 풀은 프레임 경로 밖(레이아웃 시점)이라 인스턴스 하나가 늘어도 프레임 비용이 0 이어야 한다.
- SSoT — 정준값은 한 심볼이 소유하고, 값이 같은 다른 상수(`PDF_DPI`·`THUMBNAIL_DPI`·`MIN_DPI`)와 import 관계를 맺지 않는다. 각 72 는 서로 다른 역할이다.

## Considered Options

- **A**: 정준 측정 DPI = **72f**. EMU/px 12,700 정수, 측정 공간 = PDF pt 공간, half-pt 크기 전부 26.6 정확. 선형 advance([ADR-0124](/Docs/Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택))와 결합하면 격자 거칠기라는 유일한 약점이 소멸한다.
- **B**: 160f(`DEFAULT_DPI` 재사용). EMU/px 5,715 정수이고 테스트 리터럴이 불변이나, 어떤 매체도 160 으로 측정·래스터하지 않아 세 매체 산출이 전부 바뀌고 화면 계열에 체계적으로 가깝지도 않다.
- **C**: 화면 계열 고정값(320f 등). 격자가 가장 정밀하나 특정 density 기기에서만 드리프트 0 이고 "왜 그 값인가" 를 원장에 적을 근거가 없다.

측정/래스터 분리 형상은 **PaintPool 인스턴스 2벌**(측정 풀 = 정준 DPI 고정 / 래스터 풀 = 매체 DPI)로 확정했다 — 캐시 키에 DPI 를 넣는 "키 확장" 은 한 인스턴스가 두 격자를 섞어 들고 있게 되어 배제했다.

## Decision Outcome

채택: **A**. 정준 측정 DPI 를 `72f` 로 고정하고, 그 값은 `presentation/layout` 의 `CanonicalLayoutDpi.DPI` 하나가 소유한다. `PaintPool` 은 역할(`PaintPoolRole.MEASUREMENT` / `RASTER`)을 생성 인자로 받아 인스턴스 2벌로 나뉜다 — 측정 풀은 생성 시 DPI 가 정준값과 같음을 강제하고, `AndroidTextMeasurement` 는 측정 풀의 DPI 만 읽으며(별도 DPI 인자 폐지), `TextRenderer` 는 래스터 풀만 받는다. 화면 · PDF · 썸네일 조립 3곳은 동형이고, 도메인 인터페이스(`ITextMeasurement`·`ILineBreaker`)는 시그니처 무변경이다. 매체 차이는 이제 **래스터** DPI 스칼라 하나로만 나타난다.

정준 격자에서 산출된 문서의 줄바꿈·쪽수는 매체와 기기 사이에서 같다(Layout Spec 규칙 5). 예외는 앱 내장 폰트 서브셋 밖 글리프(시스템 fallback)와 단어 분절축([ADR-0073](/Docs/Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재))이다.

## Consequences

- (+) 텍스트 줄바꿈·페이지네이션이 기기 density 와 매체에 무관해진다 — 0039 Consequences 의 "(−) 기기·매체 간 페이지네이션 발산은 남는다" 가 닫힌다. 내보낸 PDF 의 쪽수가 편집기 쪽수와 같다.
- (+) EMU 역변환 오차 0, half-pt 크기의 26.6 절사 손실 0 — 측정 격자가 폰트 outline 의 선형 배율과 정확히 맞물린다.
- (+) 측정 풀은 레이아웃 시점에만 쓰이므로 프레임 경로에는 인스턴스가 추가되지 않는다.
- (−) 전 사용자 문서의 줄바꿈이 한 번 바뀐다(크기·문자에 따라 ±수 %, 화면·PDF 양쪽). 흡수 방식은 [ADR-0126](/Docs/Decisions/ADR-0126-구문서의로드재레이아웃자동흡수와앱내무고지).
- (−) Overview §5.1 의 횡단 규약이 "DPI 스칼라 하나" 에서 "측정 정준 DPI + 래스터 DPI" 두 역할로 바뀐다 — 0099 가 기각 사유로 든 "DPI 단일 권위 규약 변경" 이 의도적으로 수행된 것이며, 0099 의 나머지 두 사유(래스터 확대·예산 미해소)는 해당하지 않는다.
- (−) 화면(280dpi 등)에서는 측정 Paint 와 래스터 Paint 의 크기가 달라 미세 드리프트가 남는다 — 상한과 처분은 [ADR-0125](/Docs/Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인).
- (−) 같은 값 72 를 가진 심볼이 셋(`CanonicalLayoutDpi.DPI` · `PDF_DPI` · `THUMBNAIL_DPI`)이 된다 — 역할이 다르므로 서로 import 하지 않는 규율을 KDoc 과 Overview §5.2 가 명시한다.

## 근거 기록

- Worklog: [Iter01 Investigation 01](/Worklogs/2xx/27x/DOCUNOTE-270/Iter01-Investigation-01-레이아웃측정정준DPI도입조사) §3(기제)·§4.1(D1 후보 표)·§4.3(P1 분리 형상)·§9.2(0039/0099 판정) · [Iter01 Investigation 02](/Worklogs/2xx/27x/DOCUNOTE-270/Iter01-Investigation-02-spike실측D2D3확정) §4(정수 ppem 절사 모델)·§9.2(D1 최종 권장) · [Iter01 Planning 01](/Worklogs/2xx/27x/DOCUNOTE-270/Iter01-Planning-01-정준DPI측정래스터풀분리설계) §2.1·§2.3
- 관련 결정: [ADR-0039](/Docs/Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리)(대체) · [ADR-0038](/Docs/Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅)(규정 1~3 보존) · [ADR-0099](/Docs/Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택)(무재개봉 — Context) · [ADR-0023](/Docs/Decisions/ADR-0023-오버플로cover불변식합집합모델확정)(wire 격자 정보 배제 기준 승계)
- spike commit: `eb386f7d` (topic 브랜치 `feature/DOCUNOTE-270-canonical-layout-dpi`)
