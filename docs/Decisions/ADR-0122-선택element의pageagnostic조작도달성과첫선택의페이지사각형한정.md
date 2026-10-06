# ADR-0122: 선택 element 의 page-agnostic 조작 도달성 — 핸들·본체 판정은 owner page 기준 unclamped, 첫 선택은 페이지 사각형 안 page-keyed

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome 1항의 정의역 문장("문서 세로 extent 안 전부")과 4항 — 선택 element 의 핸들 판정에 한해 [ADR-0172](/Docs/Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성) 로 부분 대체(핸들은 문서 세로 범위 밖에서도 판정) · 본체 판정의 정의역과 1항의 나머지 · 2 · 3 · 5항은 유효) |
| 결정일 | 2026-09-21 |
| 이슈 | DOCUNOTE-258 (핸들 축은 DOCUNOTE-213 의 선행 확정을 소급 포함) |
| 관련 모듈 | Gesture (입력 어댑터), Element Control (application), Rendering (clip 정책과의 관계) |
| 대체 | — |

## Context

element 기하는 owner page 기준 page-local 절대 EMU 다. committed 본체는 owner page 사각형으로 clip 되어 그려지지만, 선택 element 의 테두리·핸들은 clip 없이 페이지 밖에서도 그려진다. 입력 어댑터의 down 판정은 포인터를 "down 이 떨어진 band(page) 기준 page-local 좌표" 로 사상하며, 이 사상은 band 를 세로 위치로 고르고 X 를 band 폭으로, Y 를 band 높이로 절단한다.

핸들 판정은 앞선 확정으로 선택 element 의 owner page 기준 unclamped 좌표를 쓰게 되어 페이지 밖으로 돌출한 핸들도 잡히지만(그 확정은 원장에 오르지 않았다 — 본 ADR 이 소급 포함한다), 본체 판정은 band 기준 절단 좌표를 owner 기준 bounds 와 직접 비교해 원점이 다른 두 좌표를 같은 공간처럼 다뤘다. 그 결과 owner page 상단부의 element 는 문서의 다른 어느 page 에서든 같은 자리를 누르면 유령 self-hit 가 성립하고(선택 해제 불가·유령 이동·유령 컨텍스트 메뉴), 페이지 밖으로 돌출한 본체는 선택 테두리 안인데도 잡히지 않아 해제됐다. 같은 절단은 page 우측 밖에서도 성립한다 — 경계에 걸친 element 는 같은 행의 page 오른쪽 어디를 눌러도 잡혔고(선택 여부 무관, 첫 선택 경로 포함), 그 grab 은 X 가 page 폭으로 절단된 seed 를 안고 첫 drag 프레임에 X 점프를 냈다.

본체 판정을 owner 기준 unclamped 로 고치면 선택 element 의 유령 hit 는 사라지지만, 절단된 X 로 판정하는 첫 선택 경로가 그대로면 같은 유령 hit 가 그 경로로 옮겨간다 — 첫 선택 경로가 이미 선택된 element 를 다시 잡아 해제를 막는다. 따라서 첫 선택의 정의역을 함께 정해야 했다.

## Decision Drivers

- 사용자가 보는 선택 chrome(테두리·핸들)이 clip 없이 그려지는 이상 그 안쪽이 곧 element 여야 한다 — 핸들은 잡히는데 그 사이 본체는 안 잡히는 비대칭을 두지 않는다.
- 판정 좌표와 grab seed 는 같은 좌표계 쌍이어야 한다(pageId 와 point 의 원점 일치) — 첫 drag 프레임 점프 0.
- 미선택 element 의 본체는 clip 되어 보이지 않으므로, 보이지 않는 곳을 눌러 선택되는 경로를 만들지 않는다 — 페이지 사각형 밖 tap 은 텍스트에 대해 이미 "여백 tap" 으로 무시되며, element 첫 선택에도 같은 술어를 적용한다.
- 좌표 사상은 기존 API 한 곳(owner page-local 사상)만 소비하고 신규 산식을 두지 않는다. 판정 엔진·application 시그니처는 무접촉이다.

## Considered Options

- A: 이미 선택된 element 의 핸들·본체 self-hit 를 owner page 기준 unclamped 좌표로 판정(page-agnostic) + 미선택 element 의 첫 선택은 page-keyed 이되 페이지 사각형 안의 down 에서만.
- B: 본체 self-hit 를 owner band 안으로 한정 — 돌출부는 해제·텍스트 처분. 유령 hit 만 사라지고 돌출부 불인식·수평 X 점프가 남으며 핸들과 비대칭이다.
- C: 첫 선택까지 unclamped 좌표로 판정 — 미선택 element 의 보이지 않는 돌출부가 잡힌다(본체 clip 전제 역전).
- 첫 선택 처분의 세부 대안(A 안 안에서): A-1 페이지 사각형 안 한정 / A-2 첫 선택 경로 무접촉(선택 element 의 수평 유령 hit 가 그 경로에 잔존) / A-3 첫 선택을 unclamped 로(= C).
- 핸들 축의 선행 대안(DOCUNOTE-213): crop 핸들 한정 / 전 핸들 공통 — 후자가 확정됐다.

## Decision Outcome

채택: **A** (사용자 확정 — D1=A 게이트 ①, D3=A 게이트 ② 모두 2026-09-21; 핸들 축은 DOCUNOTE-213 D2=A·D3=B 선행 확정). 선택 chrome 이 보이는 곳이 곧 조작 가능한 곳이라는 한 원칙으로 핸들·본체를 통일하고, 첫 선택은 텍스트와 같은 페이지 사각형 술어로 닫는다.

1. **이미 선택된 element 의 핸들·본체 판정은 owner page 기준 unclamped 좌표로 한다.** 정의역은 문서 세로 extent 안 전부 — 다른 band 위, page 좌우 밖 포함. 핸들이 본체보다 우선한다.
2. **그 재-grab 의 grabBase 는 `(ownerPageId, ownerLocal)` clean 쌍이다.** grab seed 와 rotation center 승격이 같은 owner 를 쓰므로 첫 drag 프레임 점프가 X·Y 모두 0 이다(혼합 용지 포함).
3. **미선택 element 의 첫 선택은 down 이 떨어진 page 의 overlay 에 대해 page-keyed 로 판정하며, 그 page 사각형 안의 down 에서만 일어난다.** 사각형 좌우 밖 down 은 element miss 다 — 선택이 있으면 해제 + 텍스트 처분, 없으면 텍스트 처분(여백 tap)으로 떨어진다. 이 게이트는 page-keyed 판정이 element 를 찾았을 때만 평가한다.
4. **문서 세로 extent 밖 down 은 어느 판정도 하지 않는다.**
5. committed 본체 clip·선택 chrome 무clip·컨텍스트 메뉴 anchor·판정 엔진의 어휘는 바뀌지 않는다.

## Consequences

- (+) 유령 self-hit 소멸 — 다른 page 의 빈 곳 tap 이 선택을 해제하고 캐럿을 놓는다. 돌출부(테두리 안)는 본체가 보이지 않아도 잡히며 첫 drag 프레임 점프가 0 이다.
- (+) 첫 선택이 페이지 사각형 안으로 닫혀, page 밖 tap 이 element 를 잡는 경로가 선택 여부와 무관하게 사라진다 — "페이지 밖으로 나간 element 는 조작으로 닿을 수 없다" 는 계약이 미선택 element 에 대해 회복된다.
- (−) 돌출부 아래 놓인 다른 page 의 텍스트·미선택 element 는 그 자리에서 바로 닿지 않는다 — 먼저 해제해야 한다(핸들과 같은 우선순위, 신규 비대칭 아님).
- (−) page 경계에 걸친 미선택 element 를 page 밖 빈 canvas 에서 눌러 선택하던 우발 도달이 사라진다 — 그 경로는 X 절단 seed 로 첫 프레임 점프를 동반하던 결함 경로였고, 그 element 의 page 안 부분은 여전히 첫 선택으로 닿는다.
- (=) 좌표 사상 산식·저장 표현·렌더 clip 정책은 바뀌지 않는다.

## 근거 기록

- Worklog: [Iter01 Investigation-01](/Worklogs/2xx/25x/DOCUNOTE-258/Iter01-Investigation-01-selfHit좌표공간혼재조사)(§3 기제·유령 hit·돌출부 불인식·수평 절단 · §4.1 D1 대안) · [Iter01 Planning-01](/Worklogs/2xx/25x/DOCUNOTE-258/Iter01-Planning-01-selfHitowner재해석과drag밴드이탈skip설계)(§1.3 D3 배경 · §4 D3 대안 · §6.2 승격 사유)
- 사용자 확정(2026-09-21): D1=A(게이트 ①) · D3=A(게이트 ②). B·C 는 위 Considered Options 의 사유로 기각.
- 핸들 축 선행 확정: [DOCUNOTE-213 Iteration2 Investigation](/Worklogs/Archive/202607/10/212312-DOCUNOTE-213-design-architect-Iteration2-crop핸들버그-Investigation)(D2=A owner 기준 unclamped 사상 · D3=B 전 핸들 공통 적용) · [DOCUNOTE-213 Stage 12](/Worklogs/Archive/202607/10/225909-DOCUNOTE-213-android-developer-Stage12-resolveSelfHandle-Implementation)(핸들 경로 구현) — 당시 원장 미등재, 본 ADR 이 소급 포함.
- 관련 ADR: [ADR-0010](/Docs/Decisions/ADR-0010-element좌표owner페이지로컬EMU)(owner page-local 절대 EMU 계약 — 준수) · [ADR-0014](/Docs/Decisions/ADR-0014-제스처엔진presentation귀속)(판정 좌표 사상은 입력 어댑터 책임) · [ADR-0121](/Docs/Decisions/ADR-0121-그리기지우기drag경로의ownerband구속과이탈프레임skip)(같은 이슈의 그리기·지우기 경로 band 구속 — 선택 element 조작과 정의역이 다르다)
- 관련 문서: [editor Spec](/Docs/Specs/editor/docunote-editor-spec) §26.5
