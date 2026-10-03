# ADR-0062: 목표 X(goal X)의 Application 보유와 도메인 표면 왕복 — (Document identity, Cursor 값) 쌍 결합 무효화

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome 중 "주입 대상은 커서 이동 명령 하나" 1항 — [ADR-0087](/Docs/Decisions/ADR-0087-키보드선택확장결선과목표X주입대상확장) 로 부분 대체 · "수용된 이탈" 항의 "같은 offset 재탭" 조항 — [ADR-0111](/Docs/Decisions/ADR-0111-커서값동등확장의목표X슬롯흡수) 로 부분 대체 · 쌍 결합 무효화 구조와 나머지 이탈 사례는 유효) |
| 결정일 | 2026-09-02 |
| 이슈 | DOCUNOTE-261 |
| 관련 모듈 | Text Editor, UI 조립 (Editor) |
| 대체 | — |

## Context

커서를 위/아래 시각 라인으로 옮길 때, 착지 열은 "지금 caret 이 놓인 X" 가 아니라 **연속된 수직 이동이 공유하는 목표 X(goal X)** 여야 한다. 긴 줄 → 짧은 줄 → 긴 줄로 내려갈 때 짧은 줄에서 열이 깎이면 다시 원래 열로 돌아오지 못하기 때문이다. 이는 워드프로세서·코드 에디터의 보편 관행이며, 목표 X 는 수직 이동이 아닌 조작(좌우 이동·타이핑·탭)에서 무효화되어야 한다.

문제는 이 값을 **누가 들고 있는가** 다. Docunote 의 편집 엔진(`EditorEngine`)은 `execute(document, cursor, selection, command)` 가 입력만으로 결과를 결정하는 무상태 계약이다 — 엔진 인스턴스에 세션 상태를 두면 같은 입력이 호출 이력에 따라 다른 결과를 내게 되어 테스트·재생성·세대 교차 정합이 모두 흔들린다. 반면 커서에 goal X 를 얹는 방법은 [ADR-0037](/Docs/Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약) 의 `Cursor` 2-tuple 계약과 충돌한다.

무효화 규약도 함께 정해야 한다. 명령별 리셋 표(어떤 명령이 goal X 를 지우는가)를 두면 새 명령이 추가될 때마다 표를 갱신해야 하고, 누락이 조용한 오동작이 된다.

## Decision Drivers

- 편집 엔진 무상태 원칙 — `execute` 는 입력만으로 결정된다.
- `Cursor` 2-tuple 계약(ADR-0037) 유지 — 커서에 제3 필드를 얹지 않는다.
- 무효화 규약이 명령 목록에 의존하지 않을 것(누락이 무증상이 되지 않도록).
- 명령 dispatch SSoT([ADR-0012](/Docs/Decisions/ADR-0012-명령dispatchSSoT)) 안에서 처리 — 우회 진입점을 만들지 않는다.
- Application 계층이 목표 X 를 산출할 수 없다는 구조적 사실 — ViewModel 은 LayoutEngine 을 보유하지 않아 contentArea-local X 를 만들 수 없다.

## Considered Options

- **A**: 편집 엔진이 goal X 를 세션 상태로 보유하고 스스로 무효화한다.
- **B**: Application(ViewModel)이 보유하고, 도메인 표면을 입력·출력 양방향으로 확장해 값을 왕복시킨다.

## Decision Outcome

채택: **B**.

- **입력**: `CursorTarget.Direction(direction, granularity, goalXInContent: Long? = null)`. `null` 이면 엔진이 현재 caret X 에서 캡처한다.
- **출력**: `EditorResult(document, cursor, selection, outcome, goalXInContent: Long? = null)`. 수직 이동의 성공·문서 끝 clamp 결과에만 non-null 이고, 그 외 명령·NoOp 은 `null` 이다. 별도 `ExecutionOutcome` 자식을 만들지 않는다 — goal X 는 결과 분류가 아니라 결과 **값**이며, outcome 을 바꾸면 기존 `Success` 단언과 dispatch 의 NoOp 판정이 함께 흔들린다.
- **보유**: ViewModel 의 `private var verticalGoal` 1-slot(`(Document 인스턴스, Cursor 값, goal X)` 튜플). UI 소비자가 없으므로 StateFlow 로 노출하지 않는 transient 세션 상태다.
- **주입/갱신**: dispatch 의 command 재작성 단계에서 조건을 만족할 때만 목표 X 를 실어 보내고, 결과가 목표 X 를 실어 왔을 때만 슬롯을 덮어쓴다. 주입 대상은 커서 이동 명령 하나이며, 선택 확장 명령은 현재 발행 경로가 없어 결선을 후속 이슈로 남긴다.
- **결과 커서가 해상 대상과 다른 결과에는 목표 X 를 싣지 않는다** — 선택 확장이 페이지 경계에서 focus 를 다른 라인으로 끌어당겨 clamp 한 결과가 대표 사례다. 그 값을 실으면 쌍은 일치하는데 열만 어긋난 상태가 다음 이동에 주입된다.

**무효화는 명령 표가 아니라 쌍 결합이다.** 다음 수직 이동에서 슬롯의 document 가 현재 문서와 **같은 인스턴스**이고 슬롯의 cursor 가 현재 커서와 **값 동등**일 때만 주입하며, 아니면 엔진이 현재 caret X 에서 재캡처한다. 문서를 바꾸는 모든 조작(새 인스턴스 대입, 문서 설치 3 진입점)과 커서를 옮기는 모든 조작이 이 한 조건으로 자동 무효화되므로 리셋 표를 유지할 필요가 없다.

**수용된 이탈**: 커서 값이 원위치로 복귀하는 왕복(좌 → 우, 같은 offset 재탭)과 커서 값이 아예 바뀌지 않는 조작(이미 줄 시작/끝에서의 bare Home/End)에서는 쌍이 계속 일치해 이전 목표 X 가 유지된다. 일부 에디터 관행은 이때 리셋하지만, 그것을 재현하려면 값 동등성 대신 조작 이력을 추적해야 해서 규약이 복잡해진다. 실사용 피해가 없으므로 이탈로 수용하고 문서에 명시한다.

## Consequences

- (+) 편집 엔진이 `private var` 를 갖지 않아 무상태 계약이 유지된다 — 같은 입력은 언제나 같은 결과다.
- (+) 무효화가 구조로 성립해 새 명령이 추가돼도 갱신할 표가 없다.
- (+) `Cursor` 2-tuple 계약(ADR-0037)이 그대로 유지된다.
- (+) dispatch 안에서만 처리되어 명령 SSoT(ADR-0012)를 우회하지 않는다.
- (−) 도메인 타입 2곳(커서 이동 대상·실행 결과)이 확장된다. 둘 다 기본값 `null` 이라 기존 생성 지점은 소스 호환이다.
- (−) ViewModel 이 목표 X 를 얻는 경로가 결과 값 하나로 고정된다 — ViewModel 은 LayoutEngine 을 보유하지 않아 스스로 산출할 수 없다.
- (−) 슬롯이 `Document` 인스턴스를 강참조로 잡아 다음 수직 이동까지 구세대 문서 그래프가 살아 있다. 슬롯은 1개이고 Undo 스택이 이미 문서 스냅샷의 유계 이력을 구조적 공유로 보유하므로 증분은 1 인스턴스다.
- (−) 커서 값이 복귀하는 왕복에서 목표 X 가 되살아난다(수용 이탈).

## 근거 기록

- Worklog: [DOCUNOTE-261 Iter01 Investigation-01](/Worklogs/2xx/26x/DOCUNOTE-261/Iter01-Investigation-01-커서상하이동미구현조사와구현방향) · [DOCUNOTE-261 Iter01 Planning-01](/Worklogs/2xx/26x/DOCUNOTE-261/Iter01-Planning-01-시각라인상하이동과목표X보존설계)
