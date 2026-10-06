# ADR-0143: 명령 dispatch 본문의 동기 완주 계약 — 비동기 reflow 전환 여지 폐기와 조작 layer 게이트의 mode 단독 복귀

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-09-24 |
| 이슈 | DOCUNOTE-225 |
| 관련 모듈 | Element Control (명령 dispatch · 조작 controller), Text Editor (명령 실행), UI (Editor 화면 조립 — 조작 layer 게이트 · IME 모델 관측 · 선택 메뉴), Rendering (포인터 배치 추종 마크) |
| 대체 | — |

## Context

편집기의 모든 문서 변경은 ViewModel 의 명령 진입점(`EditorViewModel.dispatch`) 하나를 지난다. 이 진입점은 ViewModel 코루틴 스코프에서 명령을 실행한다. 스코프의 디스패처는 main 즉시 실행(`Dispatchers.Main.immediate`)이고, 명령 실행(`EditorEngine.execute`)과 결과 반영에는 중단 지점이 없다. 그래서 main 스레드에서 부른 dispatch 는 그 입력 처리 안에서 문서 · 커서 · 선택 · 문서 버전 · 실행 결과 · 텍스트 선택 메뉴 신호를 모두 반영하고 끝난다.

그런데 문서는 두 방향을 함께 말하고 있었다. Editor Spec 의 ViewModel 통합 절은 "코루틴 컨텍스트에서 dispatch 하면 향후 비동기 reflow 로의 전환 여지를 보존한다" 고 적었고, 텍스트 선택 메뉴 절은 "dispatch 가 비동기라" 를 설계 근거로 들었다. 반면 IME 모델 관측, 편집 엔진의 LayoutEngine 재바인딩, 포인터 배치 추종 마크, long-press 단어 선택의 결과 반환, 전체 선택 메뉴의 선택 접기 예외, 앱 일시정지 때의 선택 접기 — 여섯 곳은 동기 완주를 전제로 설계돼 있었다.

비동기 쪽 인식이 실제 결함을 낳았다. 도형·이미지를 이동 · 리사이즈 · 회전 · crop 하는 동안 편집 화면은 선택 element 의 본체를 합성 캔버스 위 별도 레이어(조작 layer)로 그리고 합성에서는 뺀다. 이 레이어의 켜짐 조건(게이트)은 "조작 mode 중, 또는 놓은 뒤 커밋이 아직 반영되지 않은 동안" 으로 설계돼 있었다 — 커밋이 mode 전이보다 늦게 도착한다는 가정이다. 실제로는 커밋이 mode 전이보다 먼저 끝나므로, 게이트는 이미 커밋된 문서 버전을 기준으로 기다리기 시작해 끝내 풀리지 않았다. 손글씨가 늘 도형·이미지 위에 그려지는 겹침 층이 도입되자([ADR-0132](/Docs/Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화)) 이 잔류가 "놓으면 손글씨 아래로 내려갔다가 곧바로 다시 올라오고, 선택을 해제해야 내려간다" 는 증상으로 드러났다. 게이트가 기댄 도착 순서를 지키는 가드는 없었다.

## Decision Drivers

- 이미 여섯 곳이 동기 완주에 기대고 있다. 한 곳만 비동기를 견뎌도 앱 전체는 견디지 못한다.
- 게이트는 조작 mode 판정 단일 술어(`ElementTransformMode.isTransforming`)의 소비자라고 이미 선언돼 있다. 게이트 입력이 둘이면 그 단일 권위가 깨진다.
- 게이트 입력을 늘리면 이번 결함과 같은 부류(두 신호의 도착 순서 가정)가 다시 생긴다.
- 문서가 두 방향을 동시에 말하면 다음 설계가 틀린 쪽을 전제로 삼는다.

## Considered Options

- A: dispatch 의 동기 완주를 Editor Spec 핵심 규칙(`I-EE9`)으로 계약하고 "비동기 reflow 전환 여지" 문장을 걷어낸다. 조작 layer 게이트는 조작 mode 하나로 되돌린다.
- B: 전환 여지를 존치하고 게이트가 비동기를 견디게 고친다 — 조작 mode 진입 시 문서 버전을 스냅샷해 커밋 도착을 기다리고, 커밋이 없는 종료(취소 · 무변경 crop 종료 · owner 미식별)에는 즉시 해제 분기를 둔다.
- C: 전환 여지를 존치하고 application 이 커밋 완료 신호를 명시로 발행해 게이트가 그것을 기다린다.

## Decision Outcome

채택: **A**.

1. main 스레드에서 부른 dispatch 는 그 입력 처리(main 메시지)를 벗어나기 전에 결과 반영을 끝낸다. 진행 중인 즉시 실행 구간(다른 `Main.immediate` 코루틴이 곧바로 실행되는 구간) 밖에서 부르면 — 포인터 입력 처리 · 콜백 · 코루틴 밖 호출 — 반환 시점에 이미 반영돼 있다. dispatch 본문에는 중단 지점과 스레드 전환을 두지 않는다.
2. 이 규칙은 Editor Spec 핵심 규칙으로 계약하며 keystone(명령 dispatch SSoT) 조항으로 올리지 않는다 — 단일 관문 계약 자체는 바뀌지 않는다. 동기 완주에 기대는 다른 계약들은 이 규칙 하나를 정본으로 인용한다.
3. 조작 layer 게이트는 조작 mode 하나다. 놓는 순간의 커밋은 mode 전이와 같은 입력 처리 안에서 이미 반영되므로, 게이트가 꺼지는 재구성은 커밋된 문서를 본다. 기다림 상태를 두지 않는다. 본체를 그리는 레이어와 합성에서 빼는 목록은 이 값 하나를 함께 읽는다.

근거: B · C 의 비동기 내성은 여섯 의존처가 이미 동기에 기대므로 명목상의 이익뿐이다. 둘 다 게이트 입력을 둘로 늘려 단일 권위를 깨고, 결함과 같은 부류의 순서 가정을 남긴다. A 는 사용자 가시 거동이 B · C 와 같으면서 가장 단순하다.

## Consequences

- (+) 놓은 뒤 잔류와 튐이 사라진다 — 이동 · 리사이즈 · 회전 · 페이지 간 이동 · crop 종료 · 두 손가락 취소 · 같은 종류 element 재선택 경로 전부. 문서 변경마다 다시 시작하던 게이트 effect 2개가 없어진다.
- (+) 동기 완주 전제가 흩어진 서술이 아니라 한 규칙으로 모인다. 규칙은 실 main 루퍼 위 가드 두 벌이 봉인한다 — 텍스트 명령의 dispatch 반환 직후 반영, element 놓기 · 페이지 간 이동 · crop 커밋의 반환 직후 반영.
- (−) dispatch 본문에 중단 지점 · 스레드 전환 · 지연 reflow 를 들이려면 의존처 전부(IME 관측 · 재바인딩 · 추종 마크 · 단어 선택 반환 · 전체 선택 · 일시정지 접기 · 조작 layer 게이트)를 함께 다시 설계하고 이 ADR 을 대체해야 한다. [ADR-0066](/Docs/Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩) 의 (−) 항이 재검토 조건으로 둔 "비동기 reflow 전환 여지를 실제로 쓰게 되면" 은 이 결정으로 닫힌다 — ADR-0066 은 대체하지 않는다.
- (−) 페이지 경계에 걸친 도형·이미지는 놓는 순간 페이지 밖 부분이 잘린다. 조작 layer 는 page bounds clip 을 거치지 않고 합성 경로는 거치기 때문이다. 잔류 결함 아래에서는 선택을 해제할 때 잘렸다.
- (−) owner 를 찾은 뒤 엔진이 무변경(NoOp)을 돌려주는 드문 경우, 본체(커밋된 옛 위치)와 핸들(미리보기 위치)이 어긋나 보인다. 잔류가 이를 가리고 있었을 뿐 새 결함이 아니며, 도달 입력은 조작 중 다른 문서 변경으로 대상 페이지가 사라지는 경우뿐이다.
- [ADR-0083](/Docs/Decisions/ADR-0083-IME버퍼정합의coordinator모델관측재동기) · [ADR-0100](/Docs/Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정) 이 전제로 적은 동기 완주가 이 규칙으로 정본화된다(두 ADR 무대체). [ADR-0132](/Docs/Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화) 의 귀결 "놓는 순간 손글씨 아래로 돌아간다" 를 코드가 다시 지킨다(무대체). 조작 중(crop 세션 포함) 손글씨 위 표시는 그대로다.

## 근거 기록

- Worklog: [Iter02 Investigation 01](/Worklogs/2xx/22x/DOCUNOTE-225/Iter02-Investigation-01-놓은뒤조작layer잔류조사) · [Iter02 Planning 01](/Worklogs/2xx/22x/DOCUNOTE-225/Iter02-Planning-01-조작layer게이트mode단독복귀설계)
- commit: 게이트 도입 `27137234`(DOCUNOTE-199) · 회수 조건 보강 `c46eca8f`(DOCUNOTE-199) · crop 커밋을 같은 게이트가 흡수한다고 본 KDoc `d8d4e323`(DOCUNOTE-213)
- 라이브러리 근거: lifecycle-viewmodel-android 2.8.7 의 `viewModelScope` = `Dispatchers.Main.immediate` + `SupervisorJob`, compose ui-android 1.7.3 의 포인터 입력 코루틴 context = `EmptyCoroutineContext`(`javap -c` 확인)
