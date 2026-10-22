# ADR-0127: 그리기 drag 의 owner 기준 연속 사상 — 손글씨는 page 밖으로 연장하고 표시만 자르며, 도형은 owner 사각형으로 축별 clamp 하고, 시작은 페이지 사각형 안에서만

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome 3항의 끝점 clamp 사각형 — [ADR-0168](/Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영) 로 부분 대체(owner page 사각형 안쪽 잉크 돌출량만큼) · 1항의 "문서 세로 extent 밖 프레임만 건너뛴다" 와 Consequences "(=)" 행의 "문서 세로 extent 밖 처분" — [ADR-0172](/Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성) 로 부분 대체(문서 밖 프레임도 owner 기준 연속 사상 — 건너뛰는 프레임은 owner 미발견뿐) · 3항의 "어댑터 page 사각형 clamp" 와 6항의 "owner 사각형 clamp 는 호출자가 보장" — [ADR-0309](/Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다) 로 부분 대체(어댑터는 무clamp 점을 넘기고 owner 사각형 clamp 는 배치 산식 함수가 한다 — clamp helper 는 domain 으로 옮겨 page-local 사상과 계속 공유) · 3항의 축별 clamp 결과 · helper 공유와 나머지 항은 유효) |
| 결정일 | 2026-09-21 |
| 이슈 | DOCUNOTE-258 |
| 관련 모듈 | Gesture (입력 어댑터), Handwriting, Shape, Rendering (프리뷰 clip) |
| 대체 | [ADR-0121](/Decisions/ADR-0121-그리기지우기drag경로의ownerband구속과이탈프레임skip) 의 Decision Outcome **1항**(그리기 좌표 소비 skip 부분)·**2항**(이탈 프레임 = `hit == null` 동형)·**4항**(호출자 전제 "이탈 프레임을 넘기지 않는다")과 Consequences 의 "in-band clamp 규약과 대칭"·"page 를 가로지르는 한 획은 그릴 수 없다" 행 **부분 대체** (1항의 지우기 skip·3항과 나머지 Consequences 는 유효하므로 ADR-0121 은 Accepted 로 남는다) |

## Context
앞선 결정은 그리기·지우기 drag 가 첫 hit band 를 벗어난 프레임을 건너뛰게 했다. 실기기에서 사용자는 두 귀결을 결함으로 판정했다 — 도형 끝점이 두 축 모두 경계에서 멈추고, 손글씨는 이탈 직전 점과 재진입 점이 경계선을 따라 납작하게 이어져 그린 형태(U 의 바닥)가 사라진다. 그 결정의 근거였던 "in-band 에서 page 경계로 clamp 되는 규약" 은 텍스트 hit 용 band-local 사상 API 한 곳의 내부 단계였고, 그 clamp 를 규약으로 읽더라도 자연 일반화는 band 를 벗어나면 정지가 아니라 owner 사각형으로의 축별 clamp 다. 도메인·직렬화·PDF·썸네일 경로는 이미 page 밖 좌표를 수용하며 committed element 는 owner page 사각형으로 clip 되어 그려진다. 한편 그리기 시작은 band 를 Y 로만 고르고 X 를 절단하므로 page 옆 빈 canvas 에서도 시작됐다 — 연장 정책 아래서는 첫 점만 경계에 붙고 나머지가 보이지 않는 획이 생긴다.

## Decision Drivers
- 손글씨의 가치는 그린 경로 자체의 보존이다 — 어떤 clamp 도 형태를 왜곡한다. 도형은 두 점의 매개 기하라 끝점 clamp 가 종류를 보존한다.
- 좌표는 owner page 기준 page-local 절대 EMU 이며 그 계약은 in-page 를 요구하지 않는다. band 원점의 좌표를 owner 공간에 섞지 않는다(사상 API 한 곳).
- 보이지 않는 곳에서 시작되는 element 를 만들지 않는다 — 텍스트 tap·element 첫 선택이 이미 페이지 사각형 밖을 "여백" 으로 처분하므로 같은 술어·같은 처분을 쓴다.
- 그리는 동안의 표시와 커밋 뒤의 표시가 같아야 한다(영구-실시간 시각 동등성) — 프리뷰도 owner 사각형으로 자르되 rect 산출점은 committed clip 과 공유한다.
- 지우개는 가시 대상 한정 조작이고 커서 산출 경로가 음수 좌표에 실패하므로 앞선 결정을 유지한다.

## Considered Options
- 손글씨: A owner-local 무clamp 연장 + 렌더 clip / B owner 사각형 축별 clamp(납작 바닥 재생산) / C 이탈 프레임 skip 유지.
- 도형: A owner 사각형 축별 clamp / B 무clamp 연장 + 렌더 clip(잘려 보이는 도형 생성) / C 두 축 동결 유지.
- 시작 정의역: A 페이지 사각형 안 down 만(밖은 여백 tap 처분) / B band 안이면 X 절단 좌표로 시작 / C 시작은 허용하되 커밋 시 가시성 필터.

## Decision Outcome
채택: 손글씨 A · 도형 A · 시작 A (사용자 확정 2026-09-21, 게이트 ①).
1. 그리기 drag 의 좌표는 매 프레임 owner page 기준 연속 사상이다 — band 재해석 없음. 문서 세로 extent 밖 프레임만 건너뛴다.
2. 손글씨는 사상 결과를 절단 없이 누적한다 — page 밖(음수 포함) 좌표가 stroke 에 남으며, 표시는 committed·프리뷰 모두 owner page 사각형으로 잘린다. 프리뷰 clip rect 의 산출점은 committed clip 과 같은 함수·같은 dpi 다.
3. 도형 끝점은 owner page 사각형으로 축별 clamp 한다 — 이탈한 축만 경계에 고정되고 다른 축은 포인터를 따른다. band 안에서는 항등이다. clamp 산식은 page-local 사상의 clamp 와 한 helper 를 공유한다.
4. 그리기·지우기의 시작은 페이지 사각형 안 down 에서만 일어난다 — 밖 down 은 여백 tap 과 같은 처분(선택 소거 + IME 세션 종료 통지)으로 끝나고 아무 element 도 만들지 않는다. 이 처분은 [ADR-0105](/Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료) 가 정한 페이지 밖 tap 정의역(포인터 종류 무관)의 적용이지 새 결정이 아니며, 통지는 down 시점이다.
5. 지우개는 앞선 결정 그대로다 — 이탈 프레임은 지우기·커서 갱신을 건너뛰고 커서를 숨기며, 대상 page 는 첫 hit band 로 고정된다. page 밖으로 나간 stroke 구간은 가시 구간을 지우면 element 전체가 제거된다.
6. application 시그니처는 무변경 — live 상태의 좌표계 전제(owner 기준, page 밖 허용 / owner 사각형 clamp)는 호출자가 보장한다.

## Consequences
- (+) 손글씨는 page 를 넘나들어도 그린 형태 그대로 커밋된다(납작 구간 0). 도형은 한 축이 경계에 붙은 채 다른 축이 손가락을 따른다.
- (+) 시작이 항상 page 안이라 보이는 잉크가 없는 element 는 생기지 않는다. 텍스트 tap·element 첫 선택·그리기 시작이 같은 "페이지 사각형" 술어를 쓴다.
- (−) 같은 band 의 수평 page-out 거동이 바뀐다 — 가장자리에 붙어 그려지던 선이 밖으로 나가 보이지 않는다(그리는 동안도 같다). page 밖 좌표가 문서에 남는다(도메인·직렬화 계약 안).
- (−) page 밖으로 나간 획의 bbox 가 넓어져, 그 bbox 의 page 안 슬랩이 아래 도형의 첫 선택을 가리는 범위가 커질 수 있다(기존 동작의 정도 변화).
- (−) page 옆 빈 canvas 에서 펜을 대도 그리기·지우기가 시작되지 않는다 — 그 시작은 X 절단 좌표로 가장자리에 붙던 우발 경로였다. 그 down 은 여백 tap 으로 처분되어 IME 세션을 끝낸다.
- (=) 게이트된 down 의 IME 세션 종료는 down 시점이다 — 앞선 거동(폐기되는 stroke 의 release 시점 종료)과 결과가 같고, 이후 무시되는 drag 동안 뷰포트 리사이즈가 1회 생길 수 있으나 live 상태가 없어 좌표 어긋남은 없다.
- (=) 지우개의 이탈 프레임 처분, 문서 세로 extent 밖 처분, 2-finger 취소·up 종료, 프리뷰의 owner pageTop 주입은 바뀌지 않는다.

## 근거 기록
- Worklog: [Iter02 Investigation-01](https://starpiecenet.atlassian.net/browse/DOCUNOTE-258) · [Iter02 Planning-01](https://starpiecenet.atlassian.net/browse/DOCUNOTE-258)
- 사용자 확정(2026-09-21, 게이트 ①): D4=A · D5=A · D7=A · C5·C7 · P8·P9. Planning 방침 P14(게이트된 down 의 여백 tap 처분 정렬 — ADR-0105 정의역 적용).
- 관련 ADR: [ADR-0010](/Decisions/ADR-0010-element좌표owner페이지로컬EMU) · [ADR-0014](/Decisions/ADR-0014-제스처엔진presentation귀속) · [ADR-0026](/Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유)(viewport clip 소유 — 페이지 로컬 clip 의 rect 산출점 공유) · [ADR-0121](/Decisions/ADR-0121-그리기지우기drag경로의ownerband구속과이탈프레임skip)(부분 대체 대상) · [ADR-0122](/Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정)(같은 페이지 사각형 술어) · [ADR-0105](/Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료)(페이지 밖 tap 의 세션 종료 정의역 — 게이트된 down 의 처분 근거)
- 관련 문서: [handwriting Spec](/Specs/handwriting/docunote-handwriting-spec) §4.3·§5.5 · [shape Spec](/Specs/shape/docunote-shape-spec) §4.4 · [editor Spec](/Specs/editor/docunote-editor-spec) §24.5
