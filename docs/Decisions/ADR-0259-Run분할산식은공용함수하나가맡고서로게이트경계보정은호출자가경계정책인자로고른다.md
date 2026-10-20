# ADR-0259: Run 분할 산식은 공용 함수 하나가 맡고 서로게이트 경계 보정은 호출자가 경계 정책 인자로 고른다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-15 |
| 이슈 | DOCUNOTE-327 |
| 관련 모듈 | Domain Model (`domain/document` 공용 함수), Text Editor (문단 나눔 · 흐름 범위 삭제의 문단 분할), Layout (격상의 문단 범위 추출) |
| 대체 | — |

## Context

문단의 Run 목록을 문자 offset 에서 좌 · 우로 가르는 산식이 두 곳에 있었다. 편집 엔진은 Enter 의 문단 나눔과 흐름 범위 삭제의 양끝 분할에, 레이아웃 엔진은 격상(오버플로 페이지를 사용자 페이지로 바꾸는 연산)의 문단 범위 추출에 이 산식을 쓴다. 두 구현은 분류 순서(`runEnd <= offset` 이면 좌, `runStart >= offset` 이면 우, 그 밖이면 가로질러 새 RunId 둘)와 RunId 승계 · 발급 규칙까지 같았다.

다른 점은 둘이다. 레이아웃 쪽은 가르는 위치가 UTF-16 서로게이트 쌍 한가운데면 쌍 앞으로 한 칸 당긴다. 편집 쪽은 당기지 않고, 대신 offset 범위를 검사한다. 편집 엔진은 커서 좌우 이동 · 하드웨어 Backspace · Delete 를 모두 UTF-16 코드 유닛 한 칸으로 처리하므로, 편집 쪽 분할에만 보정을 켜면 분할 지점에서만 쌍이 보존되고 나머지 연산은 여전히 쌍을 가른다. 흐름 범위 삭제는 접합점을 보정 전 offset 으로 돌려주므로, 분할만 한 칸 당기면 접합점 커서가 실제 접합 위치와 한 칸 어긋난다. 편집기의 서로게이트 처리는 커서 · 삭제 · 분할을 함께 정해야 하는 동작 변경이다(별도 이슈 [DOCUNOTE-366](https://starpiecenet.atlassian.net/browse/DOCUNOTE-366)).

레이아웃 패키지는 편집 패키지를 import 하지 않고, 두 엔진은 문서 모델 패키지 `domain/document` 에 이미 의존한다.

## Decision Drivers

- SSoT — 같은 산식은 한 곳에 둔다. 두 벌이면 한쪽만 고쳐지는 일이 되풀이된다
- 동작 불변 — 이 정리로 두 엔진의 결과가 바뀌지 않아야 한다
- 의도된 차이의 가시성 — 보정 차이가 우연이 아니라 호출자의 선택임이 코드에 드러나야 한다
- 의존 방향 — 레이아웃이 편집 패키지에 기대지 않아야 한다

## Considered Options

- A: 단일 소유 + 보정은 호출자 선택 — 산식 하나를 두 엔진이 함께 쓰고, 서로게이트 보정은 레이아웃 호출만 켠다
- B: 두 벌 유지 + 차이 명시 — 양쪽 KDoc 에 차이와 이유를 적는다
- C: 단일 소유 + 편집에도 보정 — 편집 쪽 분할에도 보정을 켠다(동작 변경)

## Decision Outcome

채택: **A** (사용자 확정).

1. Run 분할 산식 `splitRunsAtCharOffset(runs, charOffset, boundary)` 와 서로게이트 위치 보정 `adjustForSurrogatePair` 는 `domain/document` 의 공용 함수 하나씩이다 — 두 엔진이 이미 의존하는 모델 패키지라 의존 방향이 늘지 않는다
2. 분할 위치 규칙은 명시 인자 `RunSplitBoundary` 다 — `CodeUnit`(받은 offset 그대로)과 `SurrogatePairSafe`(쌍 한가운데면 쌍 앞으로 한 칸). 레이아웃의 문단 범위 추출은 `SurrogatePairSafe`, 편집 엔진은 `CodeUnit` 을 넘긴다
3. offset 범위 검사(`0..문단 길이`)는 공용 함수에 넣지 않고 편집 엔진의 문단 분할 호출에 남긴다 — 레이아웃 쪽에 새 검사가 걸리지 않게 한다
4. 두 엔진의 분할 결과(Run 텍스트 · 서식 · RunId 승계와 발급)는 바뀌지 않는다
5. 서식 적용은 적용 범위와 겹치는 Run 을 최대 세 조각으로 직접 가르는 다른 모양이라 이 함수의 소비자가 아니다

## Consequences

- (+) Run 분할 산식이 한 곳에 있고, 보정 차이는 호출 지점의 인자 이름으로 읽힌다
- (+) 편집기의 서로게이트 정책을 바꿀 때 바꿀 자리(편집 호출의 경계 정책 인자)가 하나로 정해져 있다
- (−) 편집 엔진은 여전히 서로게이트 쌍을 가를 수 있다 — 커서 · 삭제와 함께 바꾸는 별도 이슈가 처리한다
- (−) 모델 패키지가 두 엔진이 쓰는 편집 보조 함수를 하나 더 갖는다

## 근거 기록

- 이슈: [DOCUNOTE-327](https://starpiecenet.atlassian.net/browse/DOCUNOTE-327) / commit: 등재 시점 topic 기점 `1e73ce513`
- 후속 이슈: [DOCUNOTE-366](https://starpiecenet.atlassian.net/browse/DOCUNOTE-366)(편집기 서로게이트 처리)
