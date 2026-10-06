# ADR-0059: 좌표 공간 체인의 TextBlock-local 편입과 가산 규칙 소유

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-09-02 |
| 이슈 | DOCUNOTE-234 |
| 관련 모듈 | 렌더 파이프라인, Layout, Document Model, 문서 체계 |
| 대체 | — ([ADR-0036](/Docs/Decisions/ADR-0036-페이지표시슬라이스단일생산자계약) 보완 — supersede 아님) |

## Context

렌더 파이프라인의 좌표 규약은 문서 좌표가 거치는 공간들을 하나의 체인으로 정의하고, "각 인접 변환의 권위(SSoT)는 단 하나이며 어떤 모듈도 인접 변환을 손으로 재구현하지 않는다"(불변식 INV-A)를 선언한다. 그런데 그 체인은 다섯 공간 — Document 절대 EMU · 페이지 좌상단 원점 EMU · content 픽셀 · screen 픽셀 · Compose Offset — 으로만 이루어져 있었고, **문단 배치 Y 가 실제로 사는 공간**(PermanentPage 의 contentArea 좌상단을 원점으로 하는 EMU. 문서 용어 TextBlock-local, 코드 용어 contentArea-local)은 표에 행이 없었다. 두 공간을 잇는 변환 `pageLocal.y = contentArea.top + topYInContent` 는 렌더 절의 의사코드 산문에만 있었고, 같은 규칙 문장이 레이아웃 엔진 명세의 다른 두 절에도 중복돼 있었다. 결과적으로 체인 표는 자신이 선언한 INV-A 를 스스로 어겼고, 1층 조망 문서는 이 공백을 "권위 미지정 · 개정 대기" 로 명시한 상태였다.

코드는 이미 답을 갖고 있다. 배치 Y 의 유일 생산자는 `LayoutEngine.computePageTextSlice`(ADR-0036 의 단일 생산자 계약)이고 원점 생산자는 `LayoutEngine.computeContentArea` 다. 정방향 가산은 네 곳에서 일어나는데 그중 셋이 `LayoutEngineImpl` 안이고 렌더 측은 한 곳이며, 역방향(감산)은 hit test 경로 한 곳으로 전부 LayoutEngine 안에 있다. 반면 문서는 이 공간의 정의를 부재 필드(`Paragraph.bounds` · `Run baseline` — 실제 모델에 없는 필드)에 얹어 서술하고 있었다.

## Decision Drivers

- INV-A(인접 변환의 권위 단일)를 체인 표의 **전 행**에서 성립시킨다.
- ADR-0036 의 단일 생산자 계약과 정합한다 — 규칙의 소유는 생산자 쪽이 자연스럽다.
- 1층 조망 문서가 세운 위계("공간 체인의 정본은 렌더 명세이며 여기서 중복 정의하지 않는다")를 깨지 않는다.
- 코드 실측: 가산 4곳 중 3곳 + 역방향 전부가 LayoutEngine 안이다.
- 부재 필드 위에 얹힌 정의를 실존 심볼(`PageTextSlice.topYInContent` · `ParagraphLineLayout.baselineOffset`)로 교체한다.
- 문서 규약: 컨텍스트 횡단 용어의 정의 본가는 1층 횡단 개념 절이며, 모듈 명세의 용어 절은 그것을 중복 정의하지 않는다.

## Considered Options

- **A**: 체인 표에 TextBlock-local 행을 1개 추가하고 권위를 `computePageTextSlice`(+`computeContentArea`)로 지정한다. 하위 공간(슬라이스-local · line-local)은 위임으로 남기고, 가산·감산 규칙의 정본은 레이아웃 엔진 명세 한 곳으로 둔다.
- **B**: A 에 더해 슬라이스-local · line-local 하위 공간까지 렌더 명세의 하위 절로 끌어올려 명시한다.
- **C**(기각): 행을 추가하지 않고 의사코드 산문에 권위만 적는다 — INV-A 와 표의 모순이 그대로 남는다.

## Decision Outcome

채택: **A**.

1. 체인은 **6 공간**이며, 표의 각 행은 인접 변환의 **권위 심볼**과 **규칙 정본의 위치**만 지정한다. 6 공간이 5개 인접 변환으로 빈틈·중복 없이 닫히도록, 기존 첫 행(Document 절대 EMU)의 "다음 공간" 을 TextBlock-local 로 갱신한다 — 갱신 없이 행만 추가하면 페이지 좌상단 원점 EMU 에 도달하는 경로가 둘이 되어 INV-A 위반이 형태만 바꿔 존속한다.
2. **용어의 정의**는 1층 횡단 용어 표가 소유하고, **TextBlock-local ↔ page-local 가산·감산 규칙**은 레이아웃 엔진 명세의 좌표계 절이 유일 소유한다. 규칙은 생산자 소관이다. 두 소유가 갈리므로 레이아웃 엔진 명세의 모듈 용어 표와 렌더 명세의 체인 표는 정의를 복제하지 않고 링크만 둔다.
3. 소비자(렌더 · caret · selection · 페이지 분할선 · hit test)는 권위의 호출자로 열거될 뿐 규칙을 재정의하지 않는다.
4. 문서 용어는 TextBlock-local 을 유지하고 코드 용어 contentArea-local 을 병기한다.

## Consequences

- (+) INV-A 가 체인 표의 전 행에서 성립하고, 1층 조망 문서의 "알려진 공백" 항목이 해소된다.
- (+) 가산 규칙 문장이 문서 전체에서 한 곳에만 존재한다.
- (+) 부재 필드 위에 얹혀 있던 정의가 실존 심볼로 교체되어, 그 절들을 `[계약]` 등급으로 세울 수 있게 된다.
- (−) 렌더 명세의 한 행이 산식을 담지 않고 링크로만 규칙을 가리켜, 독자가 두 문서를 오간다.
- (−) 용어 정의(1층)와 규칙 정본(레이아웃 엔진 명세)이 갈려, 개정 시 두 문서를 함께 봐야 한다.
- (−) 레이아웃 엔진 명세의 모듈 용어 표에서 이 용어 행이 사라진다 — 같은 표가 이미 "횡단 용어의 정의는 1층이 소유하며 여기서 중복 정의하지 않는다" 를 선언하고 있으므로 그 규율의 준수다.

## 근거 기록

- Worklog: [Investigation](/Worklogs/2xx/23x/DOCUNOTE-234/Iter01-Investigation-01-legacySpec신템플릿개정조사) §2.1 (a) · §6 D4, [Planning](/Worklogs/2xx/23x/DOCUNOTE-234/Iter01-Planning-01-legacySpec7종신템플릿개정설계) §2.4.1 · §4.5-2
- 코드(worktree `chore/DOCUNOTE-234-legacy-spec-template-revision @ 342c7b4f`): `app/src/main/java/com/starpiece/docunote/domain/layout/model/PageTextSlice.kt` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt`
