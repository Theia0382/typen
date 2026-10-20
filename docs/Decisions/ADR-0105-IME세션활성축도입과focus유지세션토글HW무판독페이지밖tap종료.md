# ADR-0105: IME 세션 활성 축 도입 — focus 유지 · 세션 토글, 하드웨어 키보드 무판독, 페이지 밖 tap 종료

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome 비활성 전이·비트리거 2항 — [ADR-0109](/Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화) 로 부분 대체 · 비활성 전이 항의 색상 팔레트 모달 창 열림 추가 — [ADR-0153](/Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회) 로 부분 대체 · 비활성 전이 항의 펜 스트로크 cancel · 지우개 시각 커서 소멸 계기에서 손가락 펜 판정(tap · long-press)으로 거둔 잠정 잉크 · 커서를 뺌 — [ADR-0214](/Decisions/ADR-0214-손가락펜손가락의시간거리의도판정) 로 부분 대체 · 활성 전이 항에 수식 편집 패널의 앱 안 닫힘(연 시점 활성일 때) 추가 — [ADR-0291](/Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다) 로 부분 대체) |
| 결정일 | 2026-09-17 |
| 이슈 | DOCUNOTE-254 |
| 관련 모듈 | UI 조립 (Editor), Rendering (EditorCanvas caret 게이트), Gesture 어댑터 (EditorInputLayer), Text Editor (키 라우팅) |
| 대체 | — (supersede 아님. [ADR-0022](/Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화) 의 focus 재획득 규약은 그대로 유효하며, 본 결정은 그 위에 직교하는 축을 더한다. 선행 이슈의 Worklog 방침 하나(하드웨어 키보드 연결 상태 판독 설계)를 대체하나 그 방침은 이 원장에 등재된 적이 없어 상태 행 갱신 대상이 아니다 — Context 참조) |

## Context

편집 화면은 보이지 않는 텍스트 필드(`BasicTextField`) 하나를 IME 통로로 두고, 화면 진입 즉시 그 필드에 focus 를 준다. 그 필드가 기본 focus 소유자여야 조상 노드의 키 preview 가 하드웨어 키(Ctrl+Z, PageDown 등)를 받을 수 있고, 커서 추종·선택 확장·IME 조합 버퍼가 모두 이 필드의 focus 를 전제로 결선돼 있다. 문제는 Compose foundation 의 텍스트 필드가 "focus 를 쥐고 있으며 편집 가능(`enabled && !readOnly`)" 이면 IME 세션을 열고 소프트 키보드 표출을 요청한다는 점이다 — 진입 직후, 도형·손글씨 조작 뒤, 다이얼로그 왕복 뒤처럼 사용자가 텍스트를 입력할 의도가 없는 시점에도 키보드가 올라온다. 하드웨어 키보드가 연결된 태블릿에서는 시스템이 소프트 키보드를 숨기지만, 블루투스 키보드가 슬립하면 시스템 폴백으로 다시 올라온다.

선행 이슈에서는 이 문제를 "하드웨어 키보드 연결 여부를 읽어 소프트 키보드를 억제한다" 는 방침으로 다루려 했다. 그러나 그 방침은 연결 상태 판독(Configuration·InputDevice)이라는 새 관측 축을 앱에 들여오고, 판독 시점과 실제 슬립 사이의 불일치를 앱이 떠안는다.

근본 원인은 "focus 보유 = IME 세션 활성" 이라는 등식이 앱에 단 하나의 상태로만 존재한다는 것이다. focus 는 키 라우팅·커서·선택의 전제라 뗄 수 없고, 세션은 사용자의 텍스트 의도가 있을 때만 있어야 한다. 이 둘을 분리하는 축이 없었다.

## Decision Drivers

- 소프트 키보드는 사용자의 명시적 텍스트 편집 의도(페이지 안 텍스트 tap·long-press) 없이는 표출되지 않아야 한다.
- 하드웨어 키의 커서 비의존 명령(Undo·Redo·페이지 이동)은 텍스트 의도 없이도 동작해야 하므로 focus 는 유지돼야 한다 — Compose 는 활성 focus 노드가 없으면 조상 preview 를 부르지 않는다.
- 앱이 새 관측 축(하드웨어 키보드 연결 상태)을 들이지 않는 편이 단순하다 — 판독 시점 불일치·구성 변경 재생성·OEM 편차를 앱이 떠안지 않는다.
- Compose foundation 1.7.3 의 `CoreTextField` 는 `readOnly` 변화를 snapshotFlow 로 관측해 `startInputSession`/`endInputSession` 을 스스로 호출한다(`writeable = enabled && !readOnly`). 앱이 IMM 의 show/hide 를 직접 부르지 않고도 세션만 켜고 끌 수 있는 물리적 통로다.
- 같은 라이브러리의 `TextFieldKeyInput.process` 는 `editable` 게이트로 문자·Tab 입력을 폐기하므로, 비활성 세션에서 인쇄 가능 문자 키를 앱이 따로 판정할 필요가 없다. `KeyCommand.TAB` 은 `editsText` 라 readOnly 에서 폐기된 뒤 루트 focus 탐색으로 흐르고, 기존 재획득 규약이 focus 를 되찾는다.
- 선택 하이라이트·caret·조합 버퍼·접기 착지 규약 등 선행 결정의 결선은 그대로 두고, 세션 축만 얹을 수 있어야 한다.

## Considered Options

세션 축의 물리(D1):
- A: 진입 시 focus 를 주지 않는 "무 focus 상태" 를 도입한다 — 키 preview 가 죽어 커서 비의존 명령까지 사라지고 재획득 규약 전체를 재협상해야 한다.
- B: focus 는 유지하고 `readOnly = !sessionActive` 로 IME 세션만 토글한다 — 재획득 규약·claim 기제·기존 focus 가드 무접촉.
- C: 앱이 `SoftwareKeyboardController`/IMM 의 show·hide 를 직접 제어한다 — 라이브러리가 자기 세션 상태와 어긋난 hide 를 되돌리는 경로가 있어 안정적이지 않다.

하드웨어 키보드 연결 판독(D2):
- A: 읽지 않는다. 잔존 비용(블루투스 슬립 시 시스템 폴백 키보드)은 페이지 밖 tap 으로 회수한다.
- B: Configuration/InputDevice 를 읽어 연결 시 소프트 키보드를 억제한다.

Active→Inactive 전이 트리거(D3):
- A: 화면 진입만.
- B: 진입 + 도형 도구 선택.
- C: 진입 + 도형 도구 + 손글씨·element 조작.
- D: C + 페이지 밖 tap(tap-to-dismiss).

비활성 세션의 하드웨어 키 처분(D4):
- A: 완전 휴면 + 키로는 전이하지 않는다. 커서 비의존 명령(Undo·Redo·PageUp/Down·Ctrl+Home/End)만 위임하고 커서 의존 키는 삼킨다. 문자 키는 라이브러리 게이트가 폐기, Tab 은 pass-through.
- B: 아무 키나 누르면 세션을 활성화한다 — 하드웨어 키보드 사용자가 문자 키로 즉시 입력을 시작하나, 소프트 키보드도 함께 올라온다.
- C: 커서 의존 키(방향키 등)도 비활성 상태에서 그대로 위임한다 — caret 이 없는데 커서가 움직이는 불가시 조작이 생긴다.

페이지 밖 tap 의 정의역(D6):
- A: 본문 영역 밖 전부(페이지 안 여백 띠 포함).
- B: 페이지 사각형 밖만(문서 세로 extent 밖 ∪ 페이지 위·아래 띠 ∪ 좌우 회색). 페이지 안 여백 띠 tap 은 오늘처럼 텍스트 tap 이다.

## Decision Outcome

채택: **D1=B · D2=A · D3=D · D4=A · D6=B**.

- **세션 축**: `EditorScreen` 이 hoist 하는 Boolean 세션 상태 하나가 IME 세션의 단일 진실이다. 보이지 않는 IME 통로 필드는 계속 focus 를 쥐고 `readOnly = !sessionActive` 로만 세션을 켜고 끈다. 세션 상태는 InputMode·finger-as-pen 과 직교하는 presentation 지역 상태이며 application·domain 은 무접촉이다. 재생성·재열기마다 비활성으로 시작한다(구성 변경 처리 정책의 리셋 성질과 동형 — 타이핑 중 재생성 시 재-tap 이 필요한 trade-off 를 수용).
- **활성 전이**: 페이지 안 텍스트 tap, 페이지 안 long-press(단어 선택 결과 무관 — 단어가 없어 caret 만 놓여도 활성).
- **비활성 전이**: 화면 진입(초기값) / 도형 도구 선택 즉시 / 펜 스트로크·element 조작은 release·cancel 시점(진행 중 전이는 IME 인셋 소멸 → 뷰포트 center-pivot 이동 → 진행 중 좌표 어긋남을 낳는다) / 지우개는 시각 커서 소멸 시점(release·cancel 또는 drag 가 owner page band 를 이탈한 프레임 — band 복귀 뒤 재소멸 시 재전이는 멱등) / 페이지 사각형 밖 tap. 전이 시 IME 조합을 종결하고 텍스트 선택을 접는다 — **비활성 ⇒ 선택 collapsed** 가 불변식이다.
- **비트리거**: 도형 그리기 완료 후 텍스트 모드 자동 복귀, 여백·용지 필드의 편집 종료, 툴바 탭 전환은 세션을 바꾸지 않는다. 여백·용지 필드 왕복 뒤 키보드는 필드 진입 전 세션 상태로 돌아온다.
- **하드웨어 키보드 연결 여부는 읽지 않는다**. 하드웨어 키보드 사용자도 진입·캔버스 조작 뒤 텍스트 입력에는 1 tap 이 필요하다.
- **비활성 세션의 키**: 커서 비의존 명령 5종(Undo·Redo·PageUp/Down·Ctrl+Home/End)만 비활성을 유지한 채 위임한다. 커서 의존 키(방향·Home/End·Backspace/Delete·Enter·Ctrl+A/X/C/V·Cut/Copy/Paste)는 소비만 하고 dispatch 하지 않는다. 인쇄 가능 문자·Space·한글 자모 키는 앱이 판정하지 않고 readOnly 필드가 폐기한다. Tab 은 pass-through(readOnly 필드가 폐기 → 루트 focus 탐색 → 기존 재획득 규약이 되찾는다). 판정은 기존 키 라우팅 결과를 입력으로 받는 순수 함수 하나이며, 키 표를 두 번 갖지 않는다.
- **caret**: 비활성이면 caret 을 그리지 않는다(caret 구동자 슬롯 미마운트). 세션 전이는 커서 추종의 발화 계기가 아니며, 비활성 중 Undo/Redo 로 caret 위치가 화면 밖으로 가면 추종은 그대로 발화한다(AppBar Undo 와 동일).
- **페이지 밖 tap 의 정의역**은 페이지 사각형 밖이다. 판정은 제스처 어댑터의 실행부(순수 함수)에 두고 엔진·HitTarget·GestureAction 은 바꾸지 않는다. 좌표 자원은 기존 resolver 의 owner page-local 변환(clamp 없음)과 그 페이지의 폭이며 신규 산식은 없다. 같은 정의역의 **long-press 는 무시**한다(dispatch 0·세션 무변경) — 같은 회색 지점에서 tap 은 세션을 끝내고 long-press 는 세션을 여는 모순을 두지 않는다.
- **선행 방침의 대체**: 선행 이슈(DOCUNOTE-243)가 Worklog 방침으로 남긴 "하드웨어 키보드 연결 상태 판독" 설계는 본 결정으로 대체된다 — 그 방침은 원장에 등재된 적이 없어 상태 행 갱신은 없다. 블루투스 슬립 시 시스템 폴백 키보드는 현행 그대로이며 회수 수단은 페이지 밖 tap 또는 시스템 Back 이다.
- **선행 결정과의 관계**: focus 재획득의 편집형 양보 조건화([ADR-0022](/Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화))는 무접촉 — 재획득 판정·claim 기제·기존 focus 가드는 그대로이고, 재획득된 필드가 readOnly 인지 여부만 세션 상태가 정한다. 초기 배치 기준 높이의 IME 인셋 이전 측정([ADR-0079](/Decisions/ADR-0079-초기배치기준높이의IME인셋이전측정높이채택))은 결정 불변이며, 전제("진입 직후 IME 가 올라온다")만 "진입 직후 IME 는 올라오지 않고 첫 tap 에 올라온다" 로 바뀐다 — 초기 배치가 IME 이전 높이로 성립한다는 귀결은 그대로다.

## Consequences

- (+) 소프트 키보드는 텍스트 의도가 있을 때만 올라온다. 진입·캔버스 조작·다이얼로그 왕복에서 키보드가 자동 표출되지 않는다.
- (+) focus 체제·재획득 규약·claim 기제·IME 조합 버퍼·선택 대체·접기 착지 규약이 전부 무접촉이다 — 세션 축은 기존 결선 위에 얹힌다.
- (+) 앱은 하드웨어 키보드 연결 상태를 읽지 않는다(소스 게이트가 판독 코드 0 을 봉인). IMM show/hide 를 앱이 만지지 않는다.
- (+) 하드웨어 키의 커서 비의존 명령은 비활성에서도 동작하고, 커서 의존 조작은 caret 없이 일어나지 않는다.
- (−) 하드웨어 키보드 사용자도 진입·캔버스 조작 뒤 텍스트 입력에 1 tap 이 필요하다. 문서를 연 직후 바로 타이핑하면 무시된다.
- (−) 블루투스 키보드 슬립 시 시스템 폴백 키보드는 현행 그대로다(회수는 페이지 밖 tap 또는 시스템 Back).
- (−) 타이핑 중 구성 변경 재생성(밀도·글꼴 배율)이 일어나면 세션이 비활성으로 리셋되어 재-tap 이 필요하다.
- (−) 페이지 밖 tap 은 좌우 회색 또는 위·아래 띠가 화면에 보일 때만 도달한다 — 페이지 폭이 뷰포트를 채우는 배율·다중 페이지 문서에서는 축소하거나 시스템 Back 을 써야 한다.
- (−) 스트로크 중 2-finger 진입, 지우개 drag 의 owner band 이탈, element long-press 타임아웃은 release 이전에 전이가 일어나 진행 중 1회 뷰포트 리사이즈가 생길 수 있다. 한 프레임 안에서 down·up 이 함께 처리되는 스트로크(펜 점 찍기)는 전이가 소실되고 다음 스트로크에서 회복된다.
- (−) 비활성 Tab 은 루트 focus 탐색이 clickable 에 잠깐 착지하는 1 프레임 focus ring 을 남길 수 있다(재획득이 즉시 되찾는다).
- (−) **프레임워크 의존**: Compose foundation 1.7.3 `CoreTextField` 의 `writeable` snapshotFlow(세션 토글 물리)·`TextFieldKeyInput.process` 의 `editable` 게이트(문자 키 폐기)·`KeyCommand.TAB.editsText`(Tab pass-through), compose-ui 1.7.3 `FocusOwnerImpl`(활성 focus 노드가 없으면 조상 preview 불발). Compose BOM 상향 시 이 네 성질을 재실측해야 한다 — KDoc 이 버전·클래스명을 명기한다.

## 근거 기록

- Worklog: [DOCUNOTE-254 1차 Investigation](https://starpiecenet.atlassian.net/browse/DOCUNOTE-254) (현황·근본 원인·물리 모델·보존 축) / [2차 Investigation](https://starpiecenet.atlassian.net/browse/DOCUNOTE-254) (D1~D6 확정 조합·재구성 방침) / [Planning](https://starpiecenet.atlassian.net/browse/DOCUNOTE-254) (설계·Stage 분해·지우개 시점 예외·페이지 밖 long-press 처분)
- 선행 방침의 출처: [DOCUNOTE-243 Issue Worklog](https://starpiecenet.atlassian.net/browse/DOCUNOTE-243) 의 P10(하드웨어 키보드 연결 판독 설계)·R-D3(블루투스 슬립 폴백)
- 관련 명세: [Editor Spec](/Specs/editor/docunote-editor-spec) (IME 세션 활성 축 계약 절과 용어는 이 결정에 따라 개정된다) · [renderer Spec](/Specs/renderer/docunote-renderer-spec) (EditorCanvas 파라미터·커서 추종 비발화 목록)
