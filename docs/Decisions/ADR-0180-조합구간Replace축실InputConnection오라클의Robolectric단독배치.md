# ADR-0180: 조합 구간 Replace 축 실 InputConnection 오라클의 Robolectric 단독 배치 — 바인딩된 IME 없는 계층에서 고정, 실 IME 반응은 자동 오라클 밖

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-02 |
| 이슈 | DOCUNOTE-284 |
| 관련 모듈 | 테스트 체계 (JVM 단위 테스트 · instrumented — 계층 역할 분담), UI 조립 (Editor — IME 입력 통로, 검증 대상) |
| 대체 | — |

## Context

편집 화면의 한글 입력은 IME 가 화면 밖 Compose 텍스트 필드의 `InputConnection` 에 `setComposingText` · `commitText` · `finishComposingText` 를 보내고, 필드가 값 변경을 앱의 IME coordinator 에 넘기면 coordinator 가 이전 값과의 text diff 를 편집 명령으로 바꿔 문서에 반영하는 경로다. 조합 구간 안의 자모→음절 전이(`"ㄱ"` → `"가"`)는 diff 가 Replace 가 되어 "앞 글자 삭제 + 새 글자 삽입" 으로 바뀐다.

이 경로를 실 `InputConnection` 으로 구동하는 instrumented 하니스가 있었으나, 하니스는 시스템 입력기 관리자(IMM)와의 연결 절차 밖에서 입력 연결을 직접 얻는 **두 번째 writer** 다. 기기에 바인딩된 실 IME(삼성 HoneyBoard)는 하니스가 연 조합 중간 상태를 통보로 보고 자기가 만들지 않은 조합이라 닫아 버렸고, 그 결과 문서가 `"가"` 가 아니라 `"ㄱ가"` 가 되는 하니스 결함이 났다. 이를 피하려고 두 `setComposingText` 를 배치(`beginBatchEdit` … `endBatchEdit`)로 묶자 두 호출이 값 변경 한 번으로 접혀 coordinator 가 Replace 를 보지 않게 됐고, Replace 의 명령 사상을 망가뜨려도 그 케이스는 통과했다(판별력 0).

Replace 의 diff 산출 · 명령 사상 · coordinator 의 수락과 문서 도달은 coordinator 를 직접 호출하는 JVM 테스트와 순수 diff 테스트가 이미 지킨다 — 같은 사상 변이에 기존 JVM 테스트 8건이 실패한다. 비어 있던 것은 **실 입력 연결이 조합 갱신을 하나로 접지 않고 호출마다 조합이 유지된 값으로 coordinator 에 전달하는 구간**이다. Robolectric 에서도 루트 Compose View 의 `onCreateInputConnection` 으로 Compose 의 실 입력 연결(래퍼를 거쳐 텍스트 필드의 `RecordingInputConnection`)을 얻어 구동할 수 있고, 배치 없는 조합 시퀀스가 Replace 를 coordinator 에 도착시키며 사상 변이를 판별한다는 것이 실측됐다. Robolectric 에는 바인딩된 IME 가 없어 위의 리셋이 끼어들지 않는다.

## Decision Drivers

- 공백 구간(실 입력 연결 → 텍스트 필드 → coordinator 의 호출마다 전달)을 판별력 있게 고정해야 한다
- 회귀 가드는 정기적으로 돌아야 한다 — instrumented 스위트는 정기 실행 단계가 없고, 가드로 지정된 이슈의 실기기 검증 단계에서만 돈다
- 두 번째 writer 리셋은 하니스 구조에서 오는 문제라, 기기 계층에서 피하려면 "한 UI 블록 안의 두 호출 사이에는 IME 통보가 끼어들 수 없다" 는 기기 실측 전 가설에 기대야 한다
- 실기기는 1대이고 세션 간 락 경합이 있으며, 다른 입력기(Gboard) 바인딩에서의 하니스 거동은 아직 확인되지 않았다

## Considered Options

- A: **Robolectric 단독** — JVM 단위 테스트 소스에 Compose 실 입력 연결을 구동하는 케이스를 둔다(배치 없는 조합 시퀀스 + 도착 순서 전제 단언). 실기기 단계 없음
- B: **실기기 단독** — instrumented 하니스에 배치 없이 한 UI 블록에 묶은 조합 시퀀스 케이스를 더한다. 리셋 둔감성은 기기 실행에서 처음 판정되는 가설이고, 사상 변이 RED 도 기기에서 재야 한다
- C: **A + B**

## Decision Outcome

채택: **A** (사용자 확정 — 설계 단계 권장안과 같다).

1. 조합 구간 Replace 축의 실 입력 연결 오라클은 Robolectric 단위 테스트 한 클래스가 갖는다. 배치 없는 시퀀스(자모→음절 · 3단 조합 · `commitText` 로 덮어 확정 · 음절→자모 되돌림)마다 문서 텍스트와, coordinator 에 도착한 값의 순서(텍스트 · 조합 구간)를 수기 리터럴로 단언한다. 도착 순서 단언은 조합 갱신이 하나로 접히면 문서가 맞아도 실패하므로, 이 구간을 지키는 근거는 이 단언이다
2. 판별력은 커밋하지 않는 두 probe 로 확인한다 — Replace 명령 사상 변이(문서 단언 실패) · 입력을 배치로 접기(문서 단언 통과 · 도착 단언 실패)
3. 이슈 수용 기준의 "HoneyBoard 바인딩 기기에서 통과(두 번째 writer 리셋에 둔감함을 실기기로 확인)" 는 "리셋의 원천(바인딩된 IME)이 없는 계층에서 고정한다" 로 재정의한다. 이 계층은 리셋에 둔감함을 실증하는 것이 아니라 문제 자체를 성립시키지 않는다
4. instrumented 하니스의 배치 케이스는 실행을 바꾸지 않고 "배치 원자화 시퀀스" 로 이름과 문서를 다시 귀속한다
5. 테스트 전략 문서의 계층 표에서 instrumented 의 IME 몫을 "실 IME 가 IMM 연결 절차로 붙은 입력 세션" 으로 좁히고, Robolectric 계층이 Compose 입력 필드의 실 입력 연결 구현체를 구동한 편집 전달(바인딩된 IME 없이)을 증명할 수 있고 실 IME 의 반응은 증명하지 못한다는 것을 적는다

B 는 리셋 둔감성이 기기 가설에 기대고, 정기 실행되지 않아 누군가 클래스를 지정해 돌릴 때만 가드가 작동한다. 또 B 의 하니스도 두 번째 writer 라서 B 가 얻는 것은 "실 IME 가 붙은 기기에서 하니스가 연 조합의 Replace" 이지 "실 IME 가 연 조합의 Replace" 가 아니다 — 제품 경로(IMM 연결 절차로 IME 가 쥔 입력 연결)는 A · B 어느 쪽도 자동으로 재지 않는다. C 는 B 의 위험과 기기 비용을 그대로 더한다.

## Consequences

- (+) 실 입력 연결 → coordinator 의 조합 갱신 전달 구간이 전체 단위 테스트 실행마다 판별력 있게 돈다
- (+) 기기 · 락 · 기기 전역 입력기 설정에 의존하지 않는다
- (−) 실 IME 의 반응(리셋 · 통보 처리)과 실 IME 가 연 조합의 전달은 자동 오라클이 재지 않는다 — 실기기 manual 로그가 유일한 근거로 남는다
- (−) Compose 라이브러리가 편집 적용 시점이나 배치 의미를 바꾸면 도착 순서 단언이 실패한다. 의도한 신호지만 라이브러리 갱신 때 리터럴을 재검토하는 비용이 생긴다
- (−) Robolectric 에서 루트 View 의 `onCreateInputConnection` 을 직접 부르는 것은 IMM 연결 절차를 건너뛴다 — 입력 연결 생성 계약(편집기 정보 비트 등)은 계속 instrumented 의 몫이다
- (=) instrumented 하니스 전체의 현재 코드 기준 기기 통과는 이 결정으로 확인되지 않는다. 기기 실행은 그 축(실 IME 세션)을 바꾸거나 확인하는 작업의 몫이다

## 근거 기록

- Worklog: [DOCUNOTE-284 Iter01 Investigation 01](/Worklogs/2xx/28x/DOCUNOTE-284/Iter01-Investigation-01-실IC채널Replace축오라클선택지조사) — 공백 기제 · Robolectric spike(배치 없는 시퀀스의 Replace 도착 · 배치판 판별력 0) · 기존 JVM 테스트 8건의 판별력 중첩 실측 · 선택지 / [DOCUNOTE-284 Iter01 Planning 01](/Worklogs/2xx/28x/DOCUNOTE-284/Iter01-Planning-01-Robolectric실IC오라클설계) — 오라클 리터럴 원장 · probe 설계 · 런타임 입력 연결 구현체 실측
- 선행 기록: instrumented 하니스 IC-1 의 배치 원자화 commit `400e7da1` / [DOCUNOTE-272 Finalize 보충](/Worklogs/2xx/27x/DOCUNOTE-272/Iter01-Implementation-12-Finalize보충실기기확정과IC1처분) — HoneyBoard 리셋 경위와 Replace 축 공백의 최초 지적
