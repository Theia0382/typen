# ADR-0061: 시각 라인 이웃 해상의 LayoutEngine 소유 — 복합 질의 계약과 wrap 경계 caret 상한

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome 의 "wrap 경계 caret 상한" 조항 — [ADR-0108](/Decisions/ADR-0108-시각라인caret상한의endCharOffset승격) 로 부분 대체 · 2항의 역매핑 산출 조항은 [ADR-0064](/Decisions/ADR-0064-시각라인이웃산출커서의표시페이지정합보정) 로 이미 부분 대체 · 계약 문면의 목표 X 성립 전제 조항("contentArea-local 은 모든 줄이 `contentArea.left` 에서 시작하므로 라인 시작 기준과 같은 값") — [ADR-0264](/Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다) 로 부분 대체 · 나머지 조항은 유효) |
| 결정일 | 2026-09-02 |
| 이슈 | DOCUNOTE-261 |
| 관련 모듈 | Layout, Text Editor |
| 대체 | — |

## Context

Docunote 의 텍스트는 문단(Paragraph) 단위 모델이지만 화면에는 **시각 라인(wrap 라인)** 으로 그려진다. 한 문단이 여러 wrap 라인으로 접히고, 문단들은 다시 PermanentPage 와 그 자식 EphemeralPage 로 나뉘어 표시된다. 하드웨어 키보드의 Up/Down 방향키는 "위/아래 **시각 라인**의 같은 열" 로 커서를 옮겨야 하는데, 이 지식은 모델 어디에도 없고 레이아웃 계산의 산물이다.

기존 표면에는 이 이동을 만들 재료가 흩어져 있었다 — `getLineLayout`(문단의 라인 격자), `computePageTextSlice`(이 표시 페이지가 어느 line 을 보여주는가), `resolveCaretPosition`(커서의 표시 페이지·화면 사각형), `hitTestText`(화면 좌표 → 문단·offset). 이 조각을 Editor 가 조합하면 라인 열거·경계 전진·X↔offset 역매핑이 Editor 안에 재구현되고, 좌표 산식이 Layout 밖으로 새 나간다. 프로젝트의 횡단 규약은 "모든 좌표 계산은 LayoutEngine / PositionCalculator 를 통해서만" 이고, X↔offset 역매핑 산식은 `LayoutEngineImpl` 의 private 영역(`hitTestInLineLayout` Step 2·3)에만 존재한다.

한편 wrap 경계에는 선재 결함이 있다. 문단의 라인 격자에서 비말단 라인의 `endCharOffset` 은 "다음 라인의 시작" 으로도 읽히므로(affinity 부재), 수직 이동이 그 offset 에 착지하면 caret 이 사용자가 지목한 줄이 아니라 아래 줄에 그려진다. 표시 페이지 경계에서는 같은 offset 이 자식 EphemeralPage 로 귀속되기까지 한다.

## Decision Drivers

- 좌표 산식 SSoT — 라인 격자·X↔offset 은 Layout 이 단독 소유하고 Editor 는 정책만 갖는다.
- 재유도 금지 — 표시 슬라이스의 Y 누적·spacing 산식을 소비측이 다시 만들지 않는다.
- 관측 가능한 실패 — 부분 구현체 위에서 상하 이동이 조용히 무반응으로 퇴화하지 않아야 한다(이 이슈가 고친 결함이 정확히 그 무반응이다).
- wrap 경계 caret 상한 규칙을 한 곳에서만 정의한다.
- 되돌리기 비용 — public 인터페이스·Spec [계약]·조망 문서의 권위 행이 함께 걸린다.

## Considered Options

- **A**: 기존 API 조합을 Editor 가 소유한다(`getLineLayout` + `computeContentArea` + 슬라이스 + 자체 역매핑).
- **B**: LayoutEngine 에 전용 **복합 질의**를 신설해 라인 열거·경계·역매핑을 전부 Layout 안에서 끝낸다.
- **C**: 원시 질의 2개(이웃 라인 식별 / X→offset 역매핑)를 노출하고 조합은 Editor 가 한다.
- **B-1**(B 의 하위 형태): 흐름 횡단 여부를 `crossFlow` 파라미터로 받는다.
- **B-2**(B 의 하위 형태): 진입 라인의 X→offset 역매핑을 `resolveOffsetInLine` 로 따로 병설한다.

## Decision Outcome

채택: **B**.

`LayoutEngine` 에 완전 본문(abstract) 질의 2종을 신설한다.

1. `locateVisualLine(document, paragraphId, charOffset)` — 그 offset 이 놓인 시각 라인의 사실(시작 offset · 그 라인 위 마지막 caret offset · contentArea-local caret X). 문단 미발견이면 `null`.
2. `resolveVerticalNeighbor(document, paragraphId, charOffset, direction, goalXInContent)` — 표시 슬라이스의 non-EMPTY entry 를 순회해 위/아래 인접 시각 라인을 찾고, 목표 X 를 그 라인의 `charOffset` 으로 역매핑한다. 같은 페이지 안에서 찾지 못하면 `Document.pages` 순서로 표시 페이지를 ±1 전진해 부모↔자식 EphemeralPage 경계와 PermanentPage(흐름) 경계를 모두 넘는다. **`null` 은 "그 방향으로 시각 라인이 더 없다"(문서 끝) 한 가지 뜻**이며, 문단 미발견·슬라이스 부재·entry 부재·`visibleLines` EMPTY 는 불변식 위반이므로 fail-loud 다. 이 fail-loud 가 `EditorEngine.execute` 의 outcome 강등 계약의 예외라는 사실은 계약 문면에 남긴다.

두 질의는 **default body 를 두지 않는다**. 인터페이스의 기존 default body 정책은 fallback 이 "합리적 무흠집 default"(빈 영역 hit = null)일 것을 전제하는데, 상하 이동 질의의 null 은 무흠집이 아니라 이 이슈가 고치는 바로 그 무반응이기 때문이다. 부분 구현체(테스트 stub 2 선언)는 명시 override 의무를 진다.

반환 타입에 **표시 페이지 식별자를 싣지 않는다**. 표시 페이지의 권위는 `resolveCaretPosition` 하나로 남는다.

**wrap 경계 caret 상한**은 `ParagraphLineLayout.caretOffsetAtLineEnd(lineIndex)` 한 곳이 정의한다 — 말단 라인은 `endCharOffset`, 비말단 라인은 `max(lineStart, endCharOffset - 1)`. 수직 이동의 착지와 `LineEnd` 커서 명령이 같은 정의를 소비하고, 화면 탭(hit-test) 경로는 무변경이다. 이 상한은 신설 질의의 **산출 계약**이며 파라미터화하지 않는다.

계약 문면은 성립 전제를 함께 적는다 — 목표 X 의 "contentArea-local" 은 현행 렌더가 모든 문단·라인을 `contentArea.left` 에서 시작하기 때문에 "라인 시작 기준" 과 같은 값이며, 정렬·첫 줄 들여쓰기의 X 오프셋 렌더가 도입되면 이 계약과 역매핑을 함께 재검토한다.

하위 형태 B-1·B-2 는 기각한다. `crossFlow` 파라미터는 흐름 횡단 정책이 [ADR-0063](/Decisions/ADR-0063-커서방향이동의PermanentPage흐름횡단) 으로 고정돼 프로덕션 인자가 상수 `true` 로 굳으므로 YAGNI 이고, `resolveOffsetInLine` 병설은 진입 라인 역매핑 권위를 복합 질의가 이미 보유하므로 중복이다. 필요가 생기면 기본값 있는 파라미터를 뒤에 더해도 호출부가 깨지지 않는다.

## Consequences

- (+) 라인 열거·경계 전진·X↔offset 역매핑이 Layout 안에서 끝나고, Editor 는 line 도 Y 도 한 줄 산출하지 않는다.
- (+) X↔offset 산식이 hit-test 와 수직 이동에서 같은 private helper 를 공유해 산식 2벌이 생기지 않는다.
- (+) 표시 슬라이스를 라인 열거로만 쓰고 Y 를 산출하지 않으므로 문단 간격·contentArea 밖·라인 아래 clamp 세 함정이 원천적으로 발생하지 않는다.
- (+) wrap 경계 caret 상한이 단일 정의라 수직 이동과 `LineEnd` 가 어긋날 수 없다.
- (−) 부분 구현체 2 선언이 override 의무를 진다(abstract 채택의 대가).
- (−) LayoutEngine Spec §13.1/§13.5 · Editor Spec §2.2 · 조망 문서의 권위 행이 이 표면에 결착돼 유지 비용이 늘어난다.
- (−) 목표 X 좌표 공간의 성립 전제가 렌더 구현에 의존한다 — 정렬·들여쓰기 X 오프셋이 도입되면 계약 재검토가 필요하다.

## 근거 기록

- Worklog: [DOCUNOTE-261 Iter01 Investigation-01](https://starpiecenet.atlassian.net/browse/DOCUNOTE-261) · [DOCUNOTE-261 Iter01 Planning-01](https://starpiecenet.atlassian.net/browse/DOCUNOTE-261)
