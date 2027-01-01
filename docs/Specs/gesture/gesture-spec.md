# Gesture Spec

## 메타데이터

| 항목 | 내용 |
|---|---|
| Date | 2026-09-25 |
| Status | Draft |
| Scope | 제스처 엔진 — 포인터 입력의 순수 판정(상태 기계 · 전이표 · 2-finger 승격 · 진행 조작 종료 · 취소), 입출력 어휘, 2-펌프와 long-press deadline, tap 사슬, 입력 모드와 진입 라우팅, 엔진-어댑터 경계 계약(이벤트 합성 · 액션 실행 의무 · 어댑터 상주 판정과 그 production 도달성) |
| Bounded Context | 제스처 엔진 (`presentation/gesture` · `presentation/input` · `domain/common/input`) — 판정만 하고 실행하지 않는다 |
| Related | [Editor Spec](../editor/editor-spec.md), [Renderer Spec](../renderer/renderer-spec.md), [Handwriting Spec](../handwriting/handwriting-spec.md), [Shape Spec](../shape/shape-spec.md), [Image Spec](../image/image-spec.md), [Domain Model Spec](../domain-model/domain-model-spec.md), [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목(`##` · `###` · `####`)에는 등급을 표기한다. 무표기 절은 금지된다 — 예외는 문서 머리의 메타데이터 표와 본 "§0 표기 규약" 절 자신뿐이다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "gesture Spec §N" 이 성립하기 위한 전제)
- 규칙 ID 는 접두 `INV-G` 를 쓰며 본 문서의 이력 전체에서 전역 유일하다 — 폐기된 ID 도 재사용하지 않고, 의미가 바뀌면 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) §4.2 모듈 표이며, 본 문서는 자기 모듈의 의존 관계를 §2.2 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반(`{경로.kt:심볼}`)으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다.
- 전이 표기 — `→ S [a, b]` 는 "다음 상태 S, 산출 액션 목록 a, b (순서 유의)" 다. **유지** 는 직전 상태를 그대로 두고 `[None]` 만 산출하는 전이다.
- **화면 px** 는 입력 어댑터 노드가 받는 포인터 좌표다 — viewport 의 zoom · pan 이 적용된 뒤의 화면 공간이며, 좌표 공간 체인의 정본은 [Renderer Spec](../renderer/renderer-spec.md) §1.5 · §8.5 다.
- **production 도달** 은 앱의 실제 입력 경로(입력 어댑터)가 그 전이 · 액션 · 분기를 일으킬 수 있는지를 뜻한다. 엔진에 정의돼 있으나 어댑터가 일으키지 않는 표면은 "도달 불가" 로 적는다.

---

## 1. Purpose 와 경계 [계약]

코드 대응(대표 앵커 — 판정 SAM): `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureEngine.kt:GestureEngine`

### 1.1 목적 [계약]

편집 캔버스 위의 포인터 입력(손가락 · 스타일러스 · 지우개 입력 · 마우스)을 "무엇을 하려는가" 로 판정한다 — tap · long-press · 드래그 · pan · pinch · element 조작 · 텍스트 선택 드래그 · 다중 tap 을 가르고, 두 번째 손가락이나 취소가 진행 중 조작과 부딪칠 때의 처분을 정한다.

판정은 순수 함수(제스처 엔진)가 내리고, 입력 어댑터가 플랫폼 포인터 이벤트를 엔진 어휘로 합성해 넣은 뒤 엔진이 낸 액션을 실행 계층 명령으로 옮긴다 — 판정(엔진) → 라우팅(어댑터) → 실행(application)의 3단 분리다([ADR-0014](../../Decisions/ADR-0014-제스처엔진presentation귀속.md)). 본 문서는 엔진과, 엔진과 어댑터 사이의 경계 계약을 규정한다.

입력 어댑터는 넷으로 나뉜다([ADR-0315](../../Decisions/ADR-0315-편집입력의실행은책임별처리기가하고액션라우터와그리기루프는하나씩이다.md)).

- **수신부**(`EditorInputLayer` · `pumpLoop`) — 이벤트를 받고, 컨텍스트를 굳히고, 진입 전이가 낸 상태로 경로를 고른다
- **액션 라우터**(`GestureActionRouter`) — 엔진이 낸 액션을 처리기에 나눠 주고 입력을 소비할지 정한다. 포괄 갈래 없는 분기 하나라 액션 종류를 더하고 처리를 빠뜨리면 컴파일되지 않는다
- **그리기 루프**(`runDrawing`) — 펜 · 지우개 · 도형 · 올가미가 함께 쓰는 이벤트 루프(§9.2)
- **처리기** 일곱(텍스트 · element · 올가미 · 이미지 배치 · 펜 · 지우개 · 도형) — 실행 계층을 부른다. 자기에게 필요한 것만 받고, 다른 처리기 · 라우터 · 플랫폼 포인터 이벤트를 모른다

입력 어댑터는 캔버스 조립과 그리기 층을 참조하지 않는다 — 의존은 캔버스에서 입력으로 한 방향이다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:DefaultGestureEngine` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureActionRouter.kt:GestureActionRouter` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:runDrawing` · `app/src/test/java/com/starpiece/typen/presentation/compose/screens/input/InputPackageBoundaryGateTest.kt:InputPackageBoundaryGateTest`

### 1.2 경계와 범위 밖 [계약]

**엔진이 하지 않는 것**: 액션 실행(명령 dispatch · controller 호출), 포인터 이벤트 소비, 타이머, viewport 변이, 좌표 역변환(화면 px → page-local EMU), 시간 측정. 엔진이 받는 좌표는 화면 px 뿐이고 EMU 값은 down 시점에 어댑터가 굳힌 grab base 하나다(INV-G7).

**어댑터 상주 판정 목록** — 엔진 밖, 입력 어댑터 안에서 내려지는 판정이다. 본 문서가 각 판정의 규칙을 소유하며, 엔진의 해당 어휘가 production 에서 도달하지 않는 까닭이 이 목록에 있다(§6.4). gesture 첫 down 의 경로 판정은 이 목록에 없다 — 엔진 진입 전이가 내린다(§11.1, [ADR-0261](../../Decisions/ADR-0261-제스처진입판정은엔진의대기상태누르기전이하나가내리고그리기진행은그리기경로가소유한다.md)).

| # | 판정 | 규정 절 | 코드 대응 |
|---|---|---|---|
| 1 | 진입 라우팅의 실행 — 엔진 진입 전이가 낸 상태로 경로(그리기 상태 → 손글씨 · 지우개 · 도형 · 올가미 경로, 의도 미확정 대기 · 배치 → 엔진 펌프, `Idle` → 무시)를 고르고, 포인터 종류로 실행 인자(지우개 입력의 지우개 끝 설정 · 손가락 펜 손가락의 판정 추적기 — 13항)를 고른다. 경로를 판정하지는 않는다 | §11.1 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer` |
| 2 | 첫 프레임 두 손가락 — 첫 프레임에 이미 세는 Touch 포인터(§4.2)가 둘 이상이면 진입 라우팅보다 먼저 그 프레임을 엔진 `Idle` 에 `MultiFingerMove` 로 넣는다(정상 입력 스트림에서는 생기지 않는 방어 경로 — §6.4) | §6.4 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:pumpLoop` |
| 3 | hit 해상 — down 지점의 hit 종류와 grab base 를 정한다 | §5.3 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputHitResolver.kt:resolveHit` |
| 4 | tap 사슬 — 이 down 이 직전 tap 을 잇는지(시간 창 · 거리 · 상한) | §10 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TapChain.kt:nextTapCount` |
| 5 | long-press deadline — 첫 펌프를 deadline 으로 감싸 `Timeout` 을 주입한다 | §8 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:pumpLoop` |
| 6 | `Cancel` 합성 — 선택 드래그의 미성립 · 외부 소거에서 취소 이벤트를 만든다 | §4.2 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextInputHandler.kt:dragTo` |
| 7 | tick 재주입 — 선택 드래그 중 정지한 포인터의 이동 이벤트를 다시 넣는다 | §4.2 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:edgeTickPointer` |
| 8 | 그리기 경로의 핸드오프 — 그리기 루프가 두 번째 손가락(세는 Touch 2개 이상 — 손가락으로 그리는 중이면 시작 창 안일 때만) 프레임을 돌려주고, 어댑터가 진입 판정이 낸 그리기 상태(`Handwriting` · `ShapeDrawing` · `Lassoing`)와 그 프레임으로 엔진 펌프를 연다. 창이 닫힌 뒤 손가락은 무시한다 | §9.2 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:runDrawing` |
| 9 | 배치 점 해상 — 배치 누르기가 페이지 사각형 안인지(밖이면 그 gesture 전체 무시), 끌기의 고스트 페이지(주축 band · 문서 밖은 가까운 끝 페이지)와 무절단 page-local 점 | §7.1 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PlacementInputHandler.kt:startPoint` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PlacementInputHandler.kt:movePoint` |
| 10 | 시스템 터치 취소 판별 — 모든 포인터가 떨어졌고 그 떨어짐이 이미 소비된 이벤트를 손 뗌보다 먼저 `Cancel` 로 분류하고, 그리기 경로는 같은 판별로 진행 중 그리기를 취소한다 | §4.3 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:classifyGestureEvent` · `app/src/main/java/com/starpiece/typen/core/ui/util/SystemPointerCancel.kt:isSystemPointerCancel` |
| 11 | 잔여 펌프 seed — 엔진이 모르는 조기 종결(long-press 유지 arm 미성립 · 비-Touch 무시 · 그리기 시작 게이트 미통과 · 선택 드래그 외부 소거) 뒤 이 gesture 의 포인터가 남아 있으면 `Lingering` 으로 펌프를 잇는다 | §8.5 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer` |
| 12 | 다중 포인터 셈법 — 두 손가락 판정은 세는 Touch 포인터 수(추적 포인터가 스타일러스 · 지우개 입력으로 눌린 동안 0), 위치 · 손 뗌은 추적 포인터(첫 down) | §4.2 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PointerTally.kt:countedTouchCount` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PointerTally.kt:remainingPointerCount` |
| 13 | 손가락 펜 손가락의 판정 — 엔진 진입 판정이 손가락 펜 켬의 손가락 down 을 hit 에 따라 직행(텍스트 선택 핸들 · 선택된 element — 의도 미확정 대기)과 손글씨로 가르면, 손글씨로 간 손가락의 그리기 경로가 시간 · 이동으로 잉크 · 점 · tap · long-press 를 판정해 tap · long-press 면 그리던 것을 거두고 엔진의 `SingleTouch` 에 손 뗌 · 타임아웃으로 넘긴다 | §17 | `app/src/main/java/com/starpiece/typen/presentation/gesture/FingerPenTouch.kt:FingerPenTouch` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:FingerPenJudge` |

**위임** — 아래는 본 문서의 범위 밖이며 정본을 따른다.

| 대상 | 정본 |
|---|---|
| 텍스트 선택 명령의 의미(`SelectWordAt` · `SelectTextUnitAt` · `AlignSelectionFocus` · `ExtendSelection`)와 표면(하이라이트 · 핸들 기하 · 잡기 오프셋 · 메뉴 · 소거 트리거) | [Editor Spec](../editor/editor-spec.md) §24 |
| tap 의 caret 배치 · IME 세션 전이 | [Editor Spec](../editor/editor-spec.md) §9.5 · §18.8 |
| 입력 역변환(화면 px → page-local EMU)과 가역 viewport 변환 | [Renderer Spec](../renderer/renderer-spec.md) §8.6 · §11.9 |
| 텍스트 선택 드래그의 가장자리 자동 스크롤 산식 · 시각 · 무장 조건 | [Renderer Spec](../renderer/renderer-spec.md) §22 |
| 손글씨 · 지우개 라이브 수명과 그리기 경로의 시작 게이트 · 좌표 사상 | [Handwriting Spec](../handwriting/handwriting-spec.md) §4.3 |
| 도형 그리기 라이브 수명 | [Shape Spec](../shape/shape-spec.md) §4.4 |
| element 변형 산식(이동 · 크기 조절 · 회전 · 자르기) | [Shape Spec](../shape/shape-spec.md) §4 · [Image Spec](../image/image-spec.md) §4 |
| element 선택 chrome 의 화면 규격과 핸들 겹침 최근접 판정 | [Editor Spec](../editor/editor-spec.md) §27 |
| 첫 선택 hit 의 후보 술어 | [Editor Spec](../editor/editor-spec.md) §28.4 |
| 입력 어댑터의 화면 조립 배선(마운트 · 결선 · 상태 소유) | [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §11 · §14 |

### 1.3 종단 시나리오 [계약]

**① 본문 tap** — caret 배치.

```mermaid
sequenceDiagram
    participant U as 사용자
    participant A as 입력 어댑터
    participant E as 제스처 엔진
    participant V as EditorViewModel
    U->>A: 손가락 down
    A->>A: 컨텍스트 굳히기 (hit=Text · tapCount 판정)
    A->>E: PointerDown
    E-->>A: → SingleTouch [None]
    A->>A: 진입 라우팅 — 엔진 펌프
    U->>A: deadline 전 up
    A->>E: PointerUp
    E-->>A: → Idle [TextTap]
    A->>V: dispatch MoveCursor
    A->>A: tap 기록 (사슬 연장)
```

**② long-press 유지 드래그** — 단어 선택 뒤 손을 떼지 않고 끌어 확장.

```mermaid
sequenceDiagram
    participant U as 사용자
    participant A as 입력 어댑터
    participant E as 제스처 엔진
    participant V as EditorViewModel
    U->>A: 단어 위 down 후 정지
    A->>E: PointerDown
    E-->>A: → SingleTouch [None]
    A->>A: deadline 경과
    A->>E: Timeout
    E-->>A: → SelectionDragging [TextLongPress]
    A->>V: dispatch SelectWordAt
    V-->>A: WordSelected
    A->>A: 드래그 성립 (끝 핸들 · 잡기 오프셋)
    U->>A: 끌기
    A->>E: PointerMove
    E-->>A: [SelectionDragTo]
    A->>V: dispatch ExtendSelection
    U->>A: up
    A->>E: PointerUp
    E-->>A: → Idle [SelectionDragEnd]
```

**③ element 조작 중 2-finger 승격** — 조작 원복 뒤 pinch 연속.

```mermaid
sequenceDiagram
    participant U as 사용자
    participant A as 입력 어댑터
    participant E as 제스처 엔진
    participant C as ElementTransformController
    U->>A: element 위 down 후 slop 초과 이동
    A->>E: PointerMove
    E-->>A: → ElementManipulating [ElementGrab, ElementDragTo]
    A->>C: beginTransform · move
    U->>A: 두 번째 손가락
    A->>E: MultiFingerMove
    E-->>A: → ZoomPan [ElementCancel, ViewportTransform]
    A->>C: cancelTransform (원복)
    A->>A: viewport 적용
    U->>A: 모든 손가락 up
    A->>E: PointerUp
    E-->>A: → Idle [None]
```

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromSingleTouch` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:promoteToZoomPan` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureActionRouter.kt:GestureActionRouter`

---

## 2. 공개 인터페이스 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureEngine.kt:process`

### 2.1 Inbound — 제공하는 API [계약]

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| `GestureEngine.process(prev, event, ctx)` | 직전 상태 · 입력 이벤트 · down 시점 컨텍스트로 다음 전이(`GestureTransition` = 새 상태 + 액션 1~2개)를 판정한다. 순수 함수(INV-G2). 기본 구현은 `DefaultGestureEngine` 하나이며 어댑터가 `remember` 로 보유한다 | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureEngine.kt:process` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:DefaultGestureEngine` |
| `GestureState` | 상태 11종(§6.1) | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt:GestureState` |
| `GestureEvent` | 입력 이벤트 6종(§4.1) | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureEvent.kt:GestureEvent` |
| `GestureAction` | 출력 액션 25종(§7.1) | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureAction.kt:GestureAction` |
| `GestureContext` | down 시점 1회 굳히는 판정 컨텍스트 8 필드(§5.1) — `cropSessionActive`(이미지 자르기 세션 여부) 포함 | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureContext.kt:GestureContext` |
| `HitTarget` · `GrabBase` | down 시점 hit 어휘 6종(§5.2)과 element grab base | `app/src/main/java/com/starpiece/typen/presentation/gesture/HitTarget.kt:HitTarget` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GrabBase.kt:GrabBase` |
| `GestureTransition` | 전이 결과 — 새 상태와 순서 유의 액션 목록 | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureTransition.kt:GestureTransition` |
| `shouldExitPump(state, phase)` · `PumpPhase` | 펌프 종료 술어의 단일 권위(§8.1) | `app/src/main/java/com/starpiece/typen/presentation/gesture/PumpDecision.kt:shouldExitPump` · `app/src/main/java/com/starpiece/typen/presentation/gesture/PumpDecision.kt:PumpPhase` |
| `ProgressTermination.actionsFor(prev)` | 진행 조작 종료 액션 표 — 진행 상태 → 종료 액션 하나, 그 밖 → 없음. 2-finger 승격과 취소가 함께 쓴다(§9.1) | `app/src/main/java/com/starpiece/typen/presentation/gesture/ProgressTermination.kt:actionsFor` |
| `InputMode` | 입력 모드 3종 `TextInput` · `ShapeDrawing` · `Lasso`(§11.1) | `app/src/main/java/com/starpiece/typen/presentation/input/InputMode.kt:InputMode` |
| `ModeSelectionGuard.shouldDeselectOnEnter(mode)` | 진입한 모드가 element 선택을 해제해야 하는가(§11.1) | `app/src/main/java/com/starpiece/typen/presentation/input/ModeSelectionGuard.kt:shouldDeselectOnEnter` |
| `DrawingYieldWindow.isOpen(elapsedMillis, downPos, pos, touchSlopPx)` | 손가락 그리기의 시작 창이 열려 있는가 — 첫 down 뒤 `WINDOW_MILLIS`(값은 §9.2) 이내이고 그리는 손가락이 첫 down 위치에서 touch slop 을 넘지 않았을 때(§9.2). 호출자가 프레임마다 누적 논리곱으로 붙든다 | `app/src/main/java/com/starpiece/typen/presentation/gesture/DrawingYieldWindow.kt:DrawingYieldWindow` |
| `DrawingYieldWindow.isOpenForLasso(elapsedMillis)` | 올가미 경로의 시작 창이 열려 있는가 — 시간만 본다(첫 down 뒤 `WINDOW_MILLIS` 이내, §9.2). `isOpen` 의 시간 조건도 이 함수다 | `app/src/main/java/com/starpiece/typen/presentation/gesture/DrawingYieldWindow.kt:DrawingYieldWindow` |
| `FingerPenTouch.classify(elapsedMillis, movedBeyondSlop, released, longPressMillis)` · `FingerPenTouch.routesToEngine(hit)` · `FingerPenTouch.TAP_MAX_MILLIS` | 손가락 펜 켬의 손가락 판정(잉크 · 점 · tap · long-press — 판정표는 §17)과 판정 없이 엔진 경로로 가는 hit 술어(텍스트 선택 핸들 · 선택된 element). tap 한도 150 ms | `app/src/main/java/com/starpiece/typen/presentation/gesture/FingerPenTouch.kt:FingerPenTouch` |
| `ShapeToolRelease.shouldRelease(previousCompleted, completed, mode)` | 도형 도구의 1회성 무장을 풀어야 하는가 — 그리기 완결 횟수가 늘었고 도형 도구가 무장돼 있을 때만(§11.1) | `app/src/main/java/com/starpiece/typen/presentation/input/ShapeToolRelease.kt:shouldRelease` |
| `PointerKind` | 플랫폼 비의존 포인터 종류 `Touch` · `Stylus` · `Eraser` · `Mouse` · `Unknown` — 어댑터가 첫 down 의 플랫폼 포인터 종류와 그 프레임의 버튼 상태로 해상한다(측면 버튼을 누른 스타일러스는 `Eraser`, 그 밖은 1:1) | `app/src/main/java/com/starpiece/typen/domain/common/input/PointerKind.kt:PointerKind` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureBoundaryConversions.kt:resolveInputPointerKind` |

엔진 어휘의 소비자는 입력 어댑터 하나다(패키지 `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/`). `InputMode` 는 Editor 화면과 툴바 · 캔버스 레이어가 함께 소비한다.

### 2.2 Outbound — 의존하는 타 모듈 API [계약]

엔진 어휘가 의존하는 타입:

| 의존 API | 소유 모듈 (Spec) | 코드 대응 |
|---|---|---|
| `PointPx` (화면 px 좌표) · `PointEMU` (grab base 좌표) | [Domain Model Spec](../domain-model/domain-model-spec.md) §3.13 | `app/src/main/java/com/starpiece/typen/viewport/PointPx.kt:PointPx` · `app/src/main/java/com/starpiece/typen/document/PointEMU.kt:PointEMU` |
| `Px` (touch slop 같은 화면 px 길이) | [Domain Model Spec](../domain-model/domain-model-spec.md) §3.13.6 | `app/src/main/java/com/starpiece/typen/document/Length.kt:Px` |
| `HandlePosition` (잡은 element 핸들) | [Shape Spec](../shape/shape-spec.md) | `app/src/main/java/com/starpiece/typen/document/HandlePosition.kt:HandlePosition` |
| `SelectionEdge` (잡은 텍스트 선택 끝) | [Editor Spec](../editor/editor-spec.md) §24.9 | `app/src/main/java/com/starpiece/typen/domain/editor/SelectionEdge.kt:SelectionEdge` |
| `PageId` · `ElementId` | [Domain Model Spec](../domain-model/domain-model-spec.md) §3.12 | `app/src/main/java/com/starpiece/typen/document/Identifiers.kt:PageId` · `app/src/main/java/com/starpiece/typen/document/Identifiers.kt:ElementId` |

경계 계약(§4 · §7)이 지목하는 어댑터의 실행처:

| 의존 API | 소유 모듈 (Spec) | 코드 대응 |
|---|---|---|
| `TextInteractionSession` (텍스트 명령 · 명령 결과 · 선택 읽기 · 선택 소거 — `EditorViewModel` 이 구현한다) | [Editor Spec](../editor/editor-spec.md) §13.5 · §24 | `app/src/main/java/com/starpiece/typen/application/viewmodel/TextInteractionSession.kt:TextInteractionSession` |
| `ElementControllerSet` · `ElementTransformController` (element 선택 해상 · 변형 수명) | [Shape Spec](../shape/shape-spec.md) §4 · [Image Spec](../image/image-spec.md) §4 | `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementControllerSet.kt:ElementControllerSet` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt:ElementTransformController` |
| `InputCoordinateResolver` · `PageLocalHit` (입력 역변환 · 정변환) | [Renderer Spec](../renderer/renderer-spec.md) §11.9 | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:InputCoordinateResolver` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:PageLocalHit` |
| `TransformState` · `ViewportCalculator.constrainTransform` (viewport 변환 · 경계 제한) | [Renderer Spec](../renderer/renderer-spec.md) §8.6 · §11.9.1 | `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:TransformState` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:constrainTransform` |
| `HandwritingViewModel` (라이브 스트로크 · 지우개) | [Handwriting Spec](../handwriting/handwriting-spec.md) §4.3 | `app/src/main/java/com/starpiece/typen/application/viewmodel/HandwritingViewModel.kt:HandwritingViewModel` |
| `ShapeViewModel` (도형 그리기) | [Shape Spec](../shape/shape-spec.md) §4.4 | `app/src/main/java/com/starpiece/typen/application/viewmodel/ShapeViewModel.kt:ShapeViewModel` |
| `LassoSelectionController` (올가미 진행 경로 · 판정 · 묶음 선택 · 묶음 이동 · 메뉴 신호) | [Editor Spec](../editor/editor-spec.md) §38 | `app/src/main/java/com/starpiece/typen/application/viewmodel/element/LassoSelectionController.kt:LassoSelectionController` |
| 지우개 끝 설정 (지우개 입력이 쓰는 지우개 설정 — Editor 화면이 산출해 넘긴다) | [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §17.3 | `app/src/main/java/com/starpiece/typen/presentation/compose/toolbar/PenToolMemory.kt:eraserTipConfig` |
| 배치 모드 provider · 배치 콜백 3종(고스트 · 고스트 거두기 · 확정 — 이미지 ViewModel 의 배치 API 로 결선) | [Image Spec](../image/image-spec.md) §4.4 · §12 · 결선 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §11.2 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureSession.kt:PlacementGestureSession` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:updatePlacementGhost` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:commitPlacement` |

---

## 3. 핵심 규칙 [계약]

| ID | 규칙 | 코드 대응 |
|---|---|---|
| INV-G1 | **(폐지 — INV-G10 으로 대체)** 플랫폼 비의존 — 엔진 패키지는 `androidx` · `android` 를 import 하지 않고, 좌표 · 포인터 어휘는 domain 타입(`PointPx` · `PointEMU` · `PointerKind`)만 쓴다. 엔진의 presentation 의존은 동위 패키지의 `InputMode` 하나다. 자동 게이트는 엔진 패키지의 `androidx` import 부재를 검사한다 | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureContext.kt:GestureContext` · `app/src/test/java/com/starpiece/typen/presentation/gesture/GesturePurityGateTest.kt:GesturePurityGateTest` |
| INV-G2 | **참조 투명성** — 같은 `(prev, event, ctx)` 는 언제나 같은 전이를 낸다. 엔진은 소비 · 타이머 · dispatch · viewport 변이를 하지 않는다 | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureEngine.kt:process` |
| INV-G3 | **전이 closure** — 모든 상태 × 이벤트 조합이 전이를 반환하고 액션 목록은 비지 않는다(1~2개). 무동작은 `[None]` 단독이며, 동작을 담은 목록에는 `None` 이 섞이지 않는다 | `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:noOp` · `app/src/test/java/com/starpiece/typen/presentation/gesture/GestureInvariantTest.kt:GestureInvariantTest` |
| INV-G4 | **판정 우선순위** — `MultiFingerMove`(2-finger 승격) > `Cancel` > 상태별 전이 > 미정의 조합(유지). 앞의 둘은 모든 상태에서 상태별 전이보다 먼저 매칭된다 | `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:process` |
| INV-G5 | **(폐지 — INV-G9 로 대체)** terminal ⟹ Idle — terminal 액션 14종(INV-G11 의 11종 + `ElementContextMenu` + 폐지된 그리기 정상 종료 액션 2종 — 획 확정 · 도형 확정) 중 하나라도 산출하는 전이는 2-finger 승격을 제외하고 `Idle` 로 끝난다 | `app/src/test/java/com/starpiece/typen/presentation/gesture/GestureInvariantTest.kt:GestureInvariantTest` |
| INV-G6 | **진행 조작 종료 선행** — 2-finger 승격의 액션은 `[진행 조작 종료 액션(있으면), ViewportTransform]` 순서이며 `ViewportTransform` 이 언제나 마지막이다 | `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:promoteToZoomPan` |
| INV-G7 | **좌표 단위 비대칭** — 이벤트 · 상태 · 액션이 싣는 진행 좌표는 모두 화면 px 이고, EMU 값은 element grab base(`GrabBase`) 하나다. EMU 변환은 어댑터가 실행 시점에 한다 | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt:GestureState` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GrabBase.kt:GrabBase` |
| INV-G8 | **grab base 두 성분 동일 좌표계** — `GrabBase(pageId, point)` 의 두 성분은 같은 좌표계 쌍이다. 선택된 element 의 재-grab(핸들 · 본체)은 `(owner page, owner-local 무절단 좌표)`, 미선택 element 의 첫 선택은 `(down 이 hit 한 page, 그 page-local 좌표)` 다 — 두 성분이 섞이면 grab 시점 content-global 승격이 두 page 누적 높이 차만큼 어긋난다 | `app/src/main/java/com/starpiece/typen/presentation/gesture/GrabBase.kt:GrabBase` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputHitResolver.kt:resolveHit` |
| INV-G9 | **(폐지 — INV-G11 로 대체)** terminal ⟹ Idle — terminal 액션 13종(INV-G11 의 11종 + 폐지된 그리기 정상 종료 액션 2종 — 획 확정 · 도형 확정) 중 하나라도 산출하는 전이는 2-finger 승격을 제외하고 `Idle` 로 끝난다. `ElementContextMenu` 는 잔여 대기 `Lingering` 진입 신호라 집합에 없다(메뉴를 띄운 손가락이 남아 있다 — §8.5) | `app/src/test/java/com/starpiece/typen/presentation/gesture/GestureInvariantTest.kt:GestureInvariantTest` |
| INV-G10 | **플랫폼 비의존 · 의존 방향** — 제스처 모듈 세 패키지(`presentation/gesture` · `presentation/input` · `domain/common/input`)는 `android` · `androidx` 를 import 하지 않고 코드에서 정규화 이름으로도 쓰지 않으며, 좌표 · 길이 · 포인터 어휘는 domain 타입(`PointPx` · `PointEMU` · `Px` · `PointerKind`)만 쓴다. presentation 안의 의존은 `presentation/gesture` → `presentation/input`(`InputMode`) 하나이고, `presentation/input` 은 presentation 을, `domain/common/input` 은 presentation · application · data 를 import 하지 않는다. 자동 게이트가 세 디렉터리 전부를 검사하고(파일 수 하한 포함), 게이트가 읽는 소스는 단위 테스트 태스크의 입력으로 배선한다 | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureContext.kt:GestureContext` · `app/src/test/java/com/starpiece/typen/presentation/gesture/GesturePurityGateTest.kt:GesturePurityGateTest` |
| INV-G11 | **(폐지 — INV-G12 로 대체)** terminal ⟹ Idle — terminal 액션 11종(`ElementTap` · `TextTap` · `Deselect` · `ElementRelease` · `SelectionDragEnd` · `TextMultiTap` · `StrokeCancel` · `ShapeDrawCancel` · `ElementCancel` · `PlacementEnd` · `PlacementCancel`) 중 하나라도 산출하는 전이는 2-finger 승격을 제외하고 `Idle` 로 끝난다. `ElementContextMenu` 는 잔여 대기 `Lingering` 진입 신호라 집합에 없고(§8.5), 그리기의 정상 종료는 엔진이 내지 않는다 — 그리기 진행은 그리기 경로가 소유한다(§9.2) | `app/src/test/java/com/starpiece/typen/presentation/gesture/GestureInvariantTest.kt:GestureInvariantTest` |
| INV-G12 | **terminal ⟹ Idle** — terminal 액션 12종(`ElementTap` · `TextTap` · `Deselect` · `ElementRelease` · `SelectionDragEnd` · `TextMultiTap` · `StrokeCancel` · `ShapeDrawCancel` · `LassoCancel` · `ElementCancel` · `PlacementEnd` · `PlacementCancel`) 중 하나라도 산출하는 전이는 2-finger 승격을 제외하고 `Idle` 로 끝난다. `ElementContextMenu` · `BundleContextMenu` 는 long-press 에서 잔여 대기 `Lingering` 진입 신호라 집합에 없고(§8.5 — `BundleContextMenu` 는 손 뗌에서 `Idle` 로도 나지만 같은 이유로 집합 밖이다), 그리기 · 올가미의 정상 종료는 엔진이 내지 않는다 — 진행은 그리기 경로가 소유한다(§9.2) | `app/src/test/java/com/starpiece/typen/presentation/gesture/GestureInvariantTest.kt:GestureInvariantTest` |

---

## 4. 입력 어휘와 어댑터의 이벤트 합성 [계약]

코드 대응(대표 앵커 — 펌프 프레임 분류): `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:classifyGestureEvent`

### 4.1 이벤트 6종 [계약]

좌표는 모두 화면 px 다.

| 이벤트 | 필드 | 어댑터의 생산 시점 |
|---|---|---|
| `PointerDown` | 위치 · 포인터 종류 | gesture 당 1회 — 첫 프레임 두 손가락이 아니면 컨텍스트 굳히기(§5) 뒤 `Idle` 에 넣는다. 그 전이가 down 의 경로를 정한다(진입 라우팅 — §11.1) |
| `PointerMove` | 위치 | 세는 Touch 포인터가 2개 미만이고 이 gesture 의 포인터가 남은 펌프 프레임(§4.2), 그리고 tick 재주입 |
| `PointerUp` | 위치 | 이 gesture 의 포인터가 남지 않은 펌프 프레임 — 눌린 Touch 포인터도, 눌린 추적 포인터도 없다(§4.2) |
| `MultiFingerMove` | 무게중심 · 배율 비 · 이동량 | 세는 **Touch** 포인터(§4.2 — 추적 포인터가 스타일러스 · 지우개 입력으로 눌린 동안 0)가 2개 이상인 펌프 프레임 — 세 값은 그 프레임의 Touch 포인터만으로 플랫폼 산식으로 구한다 |
| `Timeout` | — | long-press deadline 경과(§8.2) — long-press 위치는 엔진이 `SingleTouch` 의 down 위치에서 읽는다 |
| `Cancel` | — | 어댑터 생산 3조건(§4.2) — 시스템 터치 취소 · 선택 드래그 미성립 · 외부 소거 |

필압은 엔진 어휘에 없다 — 그리기 경로가 플랫폼 포인터에서 직접 읽는다([Handwriting Spec](../handwriting/handwriting-spec.md) §4.3). 그리기 경로 핸드오프(§9.2) · 첫 프레임 두 손가락은 `PointerDown` 이 아니라 이미 받은 프레임을 분류한 이벤트로 엔진에 들어간다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureEvent.kt:PointerDown` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureEvent.kt:MultiFingerMove` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureEvent.kt:Timeout` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureEvent.kt:Cancel`

### 4.2 합성 규칙 [계약]

**펌프 프레임 분류** — 어댑터는 펌프가 받은 포인터 이벤트를 먼저 시스템 터치 취소인지 보고(§4.3 — 모든 포인터가 떨어졌고 그 떨어짐이 이미 소비됨 → `Cancel`), 아니면 **다중 포인터 셈법**으로 분류한다([ADR-0207](../../Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md)): **세는 Touch** 포인터(눌린 Touch 포인터 수 — 단 추적 포인터가 스타일러스 · 지우개 입력으로 눌린 동안은 0)가 2개 이상 → `MultiFingerMove`(배율 · 이동 · 중심은 Touch 포인터만으로), **남은 포인터 수**(눌린 Touch 포인터 수 + 추적 포인터가 Touch 가 아닌 종류로 눌려 있으면 1)가 0 → `PointerUp`, 그 밖 → `PointerMove`. **추적 포인터**는 이 gesture 의 첫 down 포인터이고, `PointerUp` · `PointerMove` 의 위치와 실행에 넘기는 변화는 추적 포인터의 것이다(그 프레임에 없으면 첫 변화). 귀결: 스타일러스 · 지우개 입력이 눌린 동안 닿은 손가락은 하나든 둘이든 세지 않고(스타일러스 획 · 도형 · 배치 끌기, 그리기 시작 게이트를 못 넘은 스타일러스 포함 — 스타일러스를 뗀 뒤 남은 손가락은 다시 센다), 손가락 조작 중 닿은 스타일러스는 Touch 가 아니라 세지 않으며, 마우스 추적 중 손가락은 센다. 배치 모드의 스타일러스 · 마우스 끌기는 그 포인터가 눌린 동안 손 뗌이 아니다(남은 포인터 수는 세지 않은 손가락도 센다). 정상 대기 프레임 · tick 경합 중 실 이벤트 프레임 · 이미 받은 프레임(그리기 경로 핸드오프 · 첫 프레임 두 손가락)이 같은 분류 함수 하나를 쓴다. 펌프는 `PointerDown` 을 만들지 않는다.

**tick 재주입** — 상태가 `SelectionDragging` 이고 가장자리 자동 스크롤의 무장 조건이 서 있으며 직전 포인터 위치가 가장자리 밴드 안이면, 어댑터는 다음 포인터 이벤트를 상한 시간 동안만 기다리고 오지 않으면 **직전 포인터 위치의 `PointerMove`** 를 엔진에 다시 넣는다. 엔진은 이를 보통의 이동으로 판정해 `SelectionDragTo` 를 내며 tick · 시간 · 가장자리를 모른다. 밴드 · 속도 · 시각 · 무장 조건의 정본은 [Renderer Spec](../renderer/renderer-spec.md) §22 다. 선택 드래그 진행 프레임(`SelectionDragTo` 실행 — 실 이동 · tick 공통)의 가장자리 스크롤 write 가 **어댑터가 엔진이 산출한 `ViewportTransform` 없이 viewport 를 쓰는 유일한 경로**다 — 다른 viewport write 는 전부 엔진 산출 `ViewportTransform` 의 실행(§7.1)이다([ADR-0117](../../Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리.md)).

**`Cancel` 생산 3조건** — 어댑터는 시스템 터치 취소(§4.3 — 모든 상태에서 도달)와 다음 두 경우에 `Cancel` 을 만든다. 아래 두 경우는 상태가 `SelectionDragging` 일 때만 성립한다.

| # | 조건 | 처분 |
|---|---|---|
| ⓐ | long-press `Timeout` 이 `SelectionDragging` 을 냈으나 드래그가 성립하지 않았다 — 단어 선택 결과가 `WordSelected` 가 아니거나(단어 부재 · 미해상 · dispatch 미발생), 핸들 기하가 사라져 잡기 오프셋을 구하지 못했다 | 어댑터가 `Cancel` 을 넣어 `Idle` 로 내린다. 산출 액션 `[SelectionDragEnd]` 도 실행하지만 드래그가 성립하지 않아 무동작이다. 어댑터는 그 순간 엔진 상태를 직접 덮어쓰지 않고 이벤트 주입으로만 바꾼다. `Idle` 로 내린 뒤 손가락이 남아 있으면 이어서 잔여 펌프를 연다(§8.5) |
| ⓑ | 선택 드래그 진행 프레임이 grab 미성립(잡은 끝 · 오프셋 부재)이나 외부 소거(자기 dispatch 산물이 아닌 collapse · IME 세션 비활성 — [Editor Spec](../editor/editor-spec.md) §24.9 "외부 소거 관측")를 관측했다 | 그 프레임은 dispatch 하지 않고 세션에 취소 표지를 세운다. 펌프는 다음 반복 첫머리에서 새 포인터 이벤트를 기다리지 않고 `Cancel` 을 넣으며, 산출 액션을 실행한다 |

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:classifyGestureEvent` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PointerTally.kt:countedTouchCount` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PointerTally.kt:trackedChange` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PointerTally.kt:remainingPointerCount` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:edgeTickPointer` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:pumpLoop` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextInputHandler.kt:dragTo` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputViewportWriter.kt:InputViewportWriter`

### 4.3 시스템 터치 취소의 사상 [계약]

시스템이 진행 중 포인터를 취소하면(HOME · 최근 앱 · 제스처 내비게이션 back 스와이프 · 기기의 손바닥 거부 · 누른 채 입력 장치가 바뀜 등 — 플랫폼 `ACTION_CANCEL`) Compose 는 이것을 포인터 이벤트로 바꾸지 않고, hit 경로 위 pointer input 노드마다 직전 눌린 포인터 전부를 떼어진 상태로 바꾼 이벤트를 **이미 소비된 상태로** 합성해 보낸다. 실제 손 뗌의 떨어짐은 소비되지 않은 채 도착한다. 어댑터는 이 표지로 시스템 취소를 가르고(`isSystemPointerCancel` — 모든 포인터가 떨어졌고, 눌려 있던 포인터의 떨어짐이 이미 소비됨) **진행 중 조작을 확정하지 않고 끝낸다**([ADR-0174](../../Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md)). 입력 어댑터는 hit 경로 맨 아래(자식 없음)이고 상위 노드에 pointer input 이 없으며 Main pass 에서 받으므로 실제 손 뗌을 이 판별보다 먼저 소비하는 노드가 없다.

- **엔진 경로**: 분류(§4.2)가 손 뗌보다 먼저 `Cancel` 을 낸다 — 엔진의 취소 전이(§9.1)가 처분한다: `SingleTouch` 는 `[None]`(tap · 선택 · 해제 · 다중 tap 없음), `ElementManipulating` 은 `ElementCancel`(변형 원복 — 끌기로 처음 선택된 element 는 선택이 남는다, crop 세션이면 그 핸들 끌기만 원복하고 세션 유지), `SelectionDragging` 은 `SelectionDragEnd`(확장분 유지 — [ADR-0114](../../Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md)), `ImagePlacing` 은 `PlacementCancel`(고스트만 거둠 — 배치 모드 유지), `Panning` · `ZoomPan` · `Lingering` 은 종료.
- **그리기 경로**(§11.1): 손 뗌 판정(`changedToUp` — 미소비 떨어짐만 본다)보다 먼저 같은 판별을 본다 — 손글씨는 라이브 획 취소, 도형은 라이브 도형 취소(도형 도구 무장은 유지 — §11.1), 지우개는 라이브 상태 취소(커서는 그리기의 끝 처리가 내린다. 손가락 지우개가 판정 대기 동안 미뤄 둔 지우기는 재생하지 않고 버리며 — §9.2 시작 창 · §17, 취소 판정이 재생보다 먼저다 — 이미 지운 획은 되살리지 않고, 같은 끝 처리가 문지르기 끝을 확정해 그 문지르기의 되돌리기 한 단위로 남는다 — [Editor Spec](../editor/editor-spec.md) §10.7). 소비 없이 gesture 를 끝내므로 다음 터치는 새 gesture 로 시작한다.
- **입력 장치 전환**: 포인터가 눌린 동안 MotionEvent 포인터 index 0 의 도구 종류나 입력 소스가 직전 이벤트와 달라지면 Compose 가 진행 gesture 를 취소한다 — 같은 시스템 취소 사상(모든 포인터가 떨어졌고 그 떨어짐이 이미 소비된 합성 이벤트)으로 처분된다. 먼저 닿은 포인터가 떨어져 종류가 다른 포인터가 index 0 을 이으면 그 프레임에서 이 취소가 일어난다(예: 스타일러스 획 중 손바닥을 댄 채 스타일러스를 먼저 뗌).
- **디버그 앵커**: 엔진 경로는 실 이벤트가 `Cancel` 로 분류된 프레임에 `classify system cancel state=<상태>`, 그리기 경로는 `… system pointer cancel` 을 남긴다.
- 판별식은 `isSystemPointerCancel` 하나다 — 같은 판별을 색 편집 팝업의 HSV 면 · 모달 카드 창(색상 팔레트 · 수식 편집 패널 공용) 바깥 탭 · 스포이드 카드의 고르기 떼기 · 값 조절 슬라이더 래치도 쓴다([Editor Spec](../editor/editor-spec.md) §18.9 · §29.3 · §35.7).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:classifyGestureEvent` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:pumpLoop` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:runDrawing` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PenInputHandler.kt:PenInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EraserInputHandler.kt:EraserInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ShapeInputHandler.kt:ShapeInputHandler` · `app/src/main/java/com/starpiece/typen/core/ui/util/SystemPointerCancel.kt:isSystemPointerCancel`

---

## 5. 컨텍스트와 hit 어휘 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureContext.kt:GestureContext`

### 5.1 컨텍스트 8 필드 [계약]

어댑터는 첫 down 에서 컨텍스트를 **한 번** 굳히고 그 gesture 동안 바꾸지 않는다. 문서 · viewport transform · 선택 상태는 굳히지 않고 실행 시점마다 provider 로 새로 읽는다([ADR-0024](../../Decisions/ADR-0024-gesture경로document신선도의provider승격.md)). 예외는 끌기에 걸치지 않는 한 번의 텍스트 조작(tap · 해제 tap · long-press · 다중 tap)이다 — 편집형 칸 확정 훅을 부르는 그 자리 바로 앞(실행 갈래 첫머리, 손가락 펜 켬의 손가락은 잉크 경로 첫머리 — §17 넘겨받기)에서 문서를 한 번 읽어 그 조작의 화면 → 페이지 사상과 좌표 명령의 해석 기준 문서에 함께 쓰고, 다중 tap 은 사슬 첫 tap 이 읽은 문서를 잇는다(§10 · [Editor Spec](../editor/editor-spec.md) §24.1 "해석 기준 문서" · §24.10, [ADR-0273](../../Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md)).

| 필드 | 값의 출처 | 엔진의 판독 |
|---|---|---|
| `inputMode` | 현재 입력 모드(§11.1) | `Idle` `PointerDown` 의 도형 갈래(진입 판정) — production 도달 |
| `fingerAsPenEnabled` | 손가락-펜 설정 | `Idle` `PointerDown` 의 손글씨 갈래(진입 판정) — production 도달. 손가락 펜 손가락의 직행 hit(§17)는 이 갈래에서 빠져 `SingleTouch` 로 간다 |
| `shapeAvailable` | 도형 ViewModel 배선 여부 | `Idle` `PointerDown` 의 도형 갈래(진입 판정) — production 도달 |
| `hitTarget` | down 지점 hit(§5.3) | `SingleTouch` 의 Move · Up · Timeout 분기 |
| `touchSlop` | 플랫폼 touch slop(화면 px) | `SingleTouch` 의 slop 판정 — down 위치에서의 거리가 이 값을 **넘으면** 이동으로 본다 |
| `tapCount` | tap 사슬 판정(§10), 기본 1 | `SingleTouch` 의 Up 분기(2 이상이면 다중 tap) |
| `placementActive` | 이미지 배치 모드 여부(대기 이미지 있음 — [Image Spec](../image/image-spec.md) §12), 기본 false | `Idle` `PointerDown` 의 지우개 입력 갈래 조건 · 배치 갈래(진입 판정) — production 도달. 참이면 도형 도구 무장이 아닌 한 포인터 종류와 무관하게 `ImagePlacing` 을 연다 |
| `cropSessionActive` | 이미지 자르기 세션 여부(이미지 controller mode `CROPPING` — [Image Spec](../image/image-spec.md) §4.4), 기본 false | `SingleTouch` 의 Timeout · `Element` 분기 — production 도달. 참이고 hit 가 선택 element(자르는 이미지의 핸들 · 본체 — `selected`)면 메뉴 없이 `SingleTouch` 에 머문다(§6.2) |

hit 는 배치 모드가 아닌 **손가락** down 에서만 해상한다 — 진입 판정이 hit 를 읽는 곳은 손가락 펜 손가락의 직행 판정이고, 의도 미확정 대기의 손가락 규칙(§6.2)이 hit 로 분기한다. 도형 도구가 무장된 손가락 down 도 해상한다(부작용 없는 조회 — 결과는 도형 경로에서 쓰이지 않는다). 스타일러스 · 지우개 입력 · 마우스와 배치 모드의 down 은 해상하지 않고 `hitTarget = Empty` 로 굳힌다 — 배치 누르기는 element · 텍스트 hit 와 무관하다. `tapCount` 는 진입 라우팅 앞의 모든 down 에서 판정한다. 손가락 펜 손가락의 판정 뒤 넘기기(§17)는 down 에서 굳힌 이 컨텍스트를 쓴다. hit 해상 없이 펌프를 여는 경로(첫 프레임 두 손가락 · 그리기 경로 핸드오프 · 무시 · 그리기 경로 뒤 잔여 펌프)의 컨텍스트는 `hitTarget = Empty` · `tapCount = 1` 이고 `placementActive` 는 그 down 에서 읽은 값이다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureContext.kt:tapCount` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureContext.kt:touchSlop` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureContext.kt:placementActive` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromIdle`

### 5.2 hit 6종 [계약]

hit 는 식별 키와 grab base 만 담는다 — controller · 선택 람다를 담지 않아 구조 비교가 성립한다(INV-G2). hit 판정은 부작용이 없고, 선택 · 조작 개시는 액션 실행 시점에 일어난다(§7.1).

| hit | 뜻 |
|---|---|
| `Element(elementId, grabbedHandle, grabBase, selected)` | 도형 · 이미지 위. `grabbedHandle` 은 **이미 선택된** element 의 핸들을 잡았을 때만 non-null 이고, 그 밖은 본체 grab 이다. `grabBase` 는 INV-G8 쌍이다. `selected` 는 hit 된 element 가 이미 선택돼 있었는지다 — §5.3 1 · 4 단계가 참, 5 단계가 거짓이며 핸들 grab 은 언제나 참이다(생성 시 강제). 엔진의 의도 판정은 읽지 않고, 손가락 펜 손가락의 직행 술어(§17)만 읽는다 |
| `Text` | 페이지 hit 성립 · element miss · 선택된 element 없음 — caret 배치가 가능한 곳 |
| `TextWithElementSelected` | 페이지 hit 성립 · element miss · 선택된 element 있음 — 해제와 텍스트 처분이 함께 필요한 곳 |
| `Empty` | 페이지 hit 실패(문서 주축 범위 밖 — 선택 element 의 핸들 위는 제외, §5.3 1단계), 또는 hit 해상 없이 펌프를 여는 경로(§5.1) |
| `SelectionHandle(edge)` | 텍스트 선택 핸들 위 — 잡은 끝만 싣는다(오프셋은 grab 시점에 새로 구한다) |
| `Bundle(grabBase)` | 올가미 모드 손가락 down 이 올가미 묶음 경계(합집합 잉크 경계를 element 핸들 hit 반경만큼 넓힌 사각형) 안 — `grabBase` 는 `(묶음 소유 page, owner-local 무절단 좌표)` 쌍(INV-G8)이다 |

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/HitTarget.kt:Element` · `app/src/main/java/com/starpiece/typen/presentation/gesture/HitTarget.kt:selected` · `app/src/main/java/com/starpiece/typen/presentation/gesture/HitTarget.kt:TextWithElementSelected` · `app/src/main/java/com/starpiece/typen/presentation/gesture/HitTarget.kt:SelectionHandle` · `app/src/main/java/com/starpiece/typen/presentation/gesture/HitTarget.kt:Empty` · `app/src/main/java/com/starpiece/typen/presentation/gesture/HitTarget.kt:Bundle`

### 5.3 hit 해상 순서 [계약]

어댑터의 hit 해상은 다음 순서로 첫 성립을 택한다. element 판정 단계는 element 조작 controller 가 배선된 경우에만 수행한다.

1. **element 핸들** — 선택된 도형의 핸들, 이어서 선택된 이미지의 핸들(전역 단일 선택이라 두 순서는 결과에 영향이 없다). 판정 좌표는 선택 element 의 owner page 기준 **무절단** page-local 좌표라 owner page 밖으로 돌출한 핸들도 잡힌다([ADR-0122](../../Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md)) — 문서 주축 범위 밖(상하 배열은 첫 페이지 위 · 마지막 페이지 아래, 좌우 배열은 첫 페이지 왼쪽 · 마지막 페이지 오른쪽)으로 돌출한 핸들도 포함한다([ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md)). hit 반경과 회전 핸들 오프셋은 화면 dp 규격을 현재 배율로 역보정한 EMU 이고, hit 반경 안 후보 중 핸들 중심까지 거리가 최소인 것을 택하며 동률이면 핸들 집합의 순회 순서가 앞선 쪽을 택한다 — 규격과 겹침 판정의 정본은 [Editor Spec](../editor/editor-spec.md) §27 이다.
2. **텍스트 선택 핸들** — 두 핸들의 시각 anchor 를 화면 px 로 정변환해 원 중심을 구하고, down 지점과의 유클리드 거리가 hit 반경(`SelectionHandleMetrics`, 화면 dp 고정) 이내인 후보 중 더 가까운 쪽을 택한다. 동률이면 **끝(End)** 을 택한다. 핸들이 표시되지 않는 상태(선택이 collapsed 이거나 `TextInput` 이 아님)면 건너뛴다.
3. **페이지 hit** — down 지점을 page-local 로 역변환한다. 실패하면(문서 주축 범위 밖 — 페이지가 이어지는 축의 문서 양 끝 바깥) `Empty`. 교차축 회색(작은 페이지 옆)은 hit 이 성립한다 — 그 줄의 페이지다. 이웃 페이지 사이 간격도 hit 이 성립한다 — 간격 중간점 기준 가까운 페이지이고, hit 에 간격 표지(`PageLocalHit.inPageGap`)가 실린다.
4. **선택 element 본체 재-grab** — 이미 선택된 element 의 본체를 1 과 같은 owner 기준 무절단 좌표로 판정한다. grab base 는 `(owner page, owner-local)` 쌍이다. 3 뒤에 있으므로 문서 주축 범위 밖 down 은 여기에 닿지 않는다 — 문서 밖에서는 핸들만 잡히고 본체는 잡히지 않는다.
5. **미선택 element 첫 선택** — 지금 선택 중인 element 는 후보가 아니다(그 hit 는 위의 핸들 · 본체 재-grab 이 라이브 기하로 정한다 — 이미지 자르기 세션처럼 커밋 전 문서 기하가 라이브 기하와 다를 때 다시 잡히지 않는다). 페이지 hit 의 page 에서 page-keyed 로 찾되, 찾은 경우에도 down 이 그 페이지 사각형 **안**일 때만 성립한다([ADR-0122](../../Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md)). 후보 술어와 합성 역순 탐색의 정본은 [Editor Spec](../editor/editor-spec.md) §28.4 다. grab base 는 `(hit 한 page, page-local)` 쌍이다.
6. **element miss · 선택 존재** — 도형 또는 이미지가 선택돼 있으면 `TextWithElementSelected`.
7. 그 밖 — `Text`.

hit 해상은 `tapCount` 와 무관하다 — 다중 tap 의 보호는 hit 단계가 아니라 엔진의 Up 판정에 있다(§10).

**올가미 모드의 손가락** — 현재 선택만 본다(올가미 모드에는 탭 첫 선택 · 텍스트 처분이 없다): 묶음 선택이 있고 down 이 묶음 경계를 화면 hit 반경([Editor Spec](../editor/editor-spec.md) §27 의 element 핸들 hit 반경)만큼 넓힌 사각형 안이면 `Bundle`, 아니면 위 순서의 결과 중 선택된 `Element`(1 · 4 단계)만 그대로, 그 밖은 `Empty`. 일반 해상은 한 곳(`resolveHit`)이고 올가미 모드 해상은 그것을 감싼다. 스타일러스는 올가미 모드에서도 hit 해상 없이 `Empty` 다(§11.1 갈래 2′).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputHitResolver.kt:resolveHit` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputHitResolver.kt:resolveSelectionHandle` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputHitResolver.kt:resolveSelfHandle` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputHitResolver.kt:resolveSelfBody` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/model/SelectionHandleGeometry.kt:SelectionHandleMetrics` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputHitResolver.kt:resolveLassoModeHit`

---

## 6. 상태 기계와 전이표 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:process`

### 6.1 상태 11종 [계약]

| 상태 | 뜻 | 실린 값 (화면 px) |
|---|---|---|
| `Idle` | 대기 | — |
| `SingleTouch` | 한 포인터 접촉 뒤 의도 미확정 — slop 초과 이동 · deadline · up 중 먼저 오는 것이 후속을 가른다 | down 위치 |
| `Panning` | 한 손가락 pan | 직전 위치 |
| `ZoomPan` | 두 손가락 이상 pinch + pan | — |
| `Handwriting` | 손글씨 · 지우개 그리기 — 진입 판정 결과이자 두 번째 손가락 핸드오프의 진행 상태. 진행(이동 · 손 뗌 · 확정)은 그리기 경로가 소유한다(§9.2) | — |
| `ShapeDrawing` | 도형 그리기 — 진입 판정 결과이자 핸드오프의 진행 상태. 진행은 도형 그리기 경로가 소유한다 | — |
| `Lassoing` | 올가미 그리기 — 진입 판정 결과이자 핸드오프의 진행 상태. 진행(점 누적 · 손 뗌 판정)은 올가미 경로가 소유한다 | — |
| `ElementManipulating` | element 이동 · 크기 조절 · 회전 · 자르기 | — (잡은 element · grab base 는 액션과 어댑터의 조작 세션이 싣는다) |
| `SelectionDragging` | 텍스트 선택 확장 드래그(핸들 grab · long-press 유지) | — (잡은 끝은 액션과 어댑터의 선택 세션이 싣는다) |
| `ImagePlacing` | 이미지 배치 고스트 끌기(배치 모드의 누르기 — [Image Spec](../image/image-spec.md) §12) | — (배치 점은 액션과 어댑터의 배치 세션이 싣는다) |
| `Lingering` | 잔여 대기 — gesture 의 의도 조작은 끝났는데 손가락이 아직 닿아 있다(§8.5). 두 손가락(세는 Touch 2개 이상 — §4.2)은 viewport 승격, 한 손가락 잔여 이동은 pan 대상일 때만 pan | 기준점 · pan 대상 여부 |

**진행 상태**는 2-finger 승격 · 취소 때 종료 액션을 요구하는 여섯 — `Handwriting` · `ShapeDrawing` · `Lassoing` · `ElementManipulating` · `SelectionDragging` · `ImagePlacing` 이다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt:SingleTouch` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt:ZoomPan` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt:Lassoing` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt:ElementManipulating` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt:SelectionDragging` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt:ImagePlacing` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt:Lingering`

### 6.2 전이표 [계약]

판정 우선순위는 INV-G4 다 — `MultiFingerMove` 와 `Cancel` 열은 모든 상태에서 상태별 전이보다 먼저 적용되는 전역 규칙이다(§9.1). 셀 단위 단언의 열거는 테스트(`GestureEngineTest`)에 있다.

| 상태 \ 이벤트 | `PointerDown` | `PointerMove` | `PointerUp` | `Timeout` | `MultiFingerMove` | `Cancel` | production 도달 |
|---|---|---|---|---|---|---|---|
| `Idle` | 아래 7갈래(진입 판정) | 유지 | 유지 | 유지 | → `ZoomPan` `[ViewportTransform]` | → `Idle` `[None]` | `PointerDown` 의 6갈래 전부, `MultiFingerMove`(첫 프레임 두 손가락) |
| `SingleTouch` | 유지 | slop 이내 유지 · 초과는 hit 분기(아래 표) | hit 분기 | hit 분기 | → `ZoomPan` `[ViewportTransform]` | → `Idle` `[None]` | Move · Up · Timeout · MultiFingerMove · Cancel(시스템 취소) |
| `Panning` | 유지 | → `Panning` `[ViewportTransform(배율 1, 직전 대비 증분)]` | → `Idle` `[None]` | 유지 | → `ZoomPan` `[ViewportTransform]` | → `Idle` `[None]` | Move · Up · MultiFingerMove · Cancel(시스템 취소) |
| `ZoomPan` | 유지 | 유지 | → `Idle` `[None]` | 유지 | → `ZoomPan` `[ViewportTransform]` | → `Idle` `[None]` | MultiFingerMove · Move · Up · Cancel(시스템 취소) |
| `Handwriting` | 유지 | 유지 | 유지 | 유지 | → `ZoomPan` `[StrokeCancel, ViewportTransform]` | → `Idle` `[StrokeCancel]` | 진입(`Idle` 1 · 4 갈래) · `MultiFingerMove`(그리기 경로 핸드오프 — §9.2) |
| `ShapeDrawing` | 유지 | 유지 | 유지 | 유지 | → `ZoomPan` `[ShapeDrawCancel, ViewportTransform]` | → `Idle` `[ShapeDrawCancel]` | 진입(`Idle` 2 갈래) · `MultiFingerMove`(그리기 경로 핸드오프 — §9.2) |
| `Lassoing` | 유지 | 유지 | 유지 | 유지 | → `ZoomPan` `[LassoCancel, ViewportTransform]` | → `Idle` `[LassoCancel]` | 진입(`Idle` 2′ 갈래) · `MultiFingerMove`(올가미 경로 핸드오프 — §9.2) |
| `ElementManipulating` | 유지 | → `ElementManipulating` `[ElementDragTo]` | → `Idle` `[ElementRelease]` | 유지 | → `ZoomPan` `[ElementCancel, ViewportTransform]` | → `Idle` `[ElementCancel]` | Move · Up · MultiFingerMove · Cancel(시스템 취소) |
| `SelectionDragging` | 유지 | → `SelectionDragging` `[SelectionDragTo]` | → `Idle` `[SelectionDragEnd]` | 유지 | → `ZoomPan` `[SelectionDragEnd, ViewportTransform]` | → `Idle` `[SelectionDragEnd]` | Move(tick 재주입 포함) · Up · MultiFingerMove · Cancel |
| `ImagePlacing` | 유지 | → `ImagePlacing` `[PlacementMove]` | → `Idle` `[PlacementEnd]` | 유지 | → `ZoomPan` `[PlacementCancel, ViewportTransform]` | → `Idle` `[PlacementCancel]` | Move · Up · MultiFingerMove · Cancel(시스템 취소) |
| `Lingering` | 유지 | pan 대상 ∧ 기준점에서 slop 초과 → `Panning` `[ViewportTransform(배율 1, 기준점 대비 증분)]` · 그 밖 유지 | → `Idle` `[None]` | 유지 | → `ZoomPan` `[ViewportTransform]` | → `Idle` `[None]` | Move · Up · MultiFingerMove · Cancel(시스템 취소) |

`ZoomPan` 의 `PointerMove` 는 세는 Touch 포인터가 2개 미만으로 줄어든 프레임이다 — 무시되며, 남은 손가락으로 pan 이 이어지지 않는다. 남은 포인터 수가 0 이 되어야(§4.2) `PointerUp` 으로 끝난다.

**`Idle` 의 `PointerDown` 7갈래** (첫 매칭 — **진입 판정**. 입력 계층은 이 전이가 낸 상태로 down 의 경로를 고른다 — §11.1):

| # | 조건 | 전이 | 입력 계층의 경로 |
|---|---|---|---|
| 1 | 이벤트 포인터 종류가 `Eraser`(지우개 입력 — 지우개 끝 · 측면 버튼을 누른 스타일러스) ∧ ¬`ctx.placementActive` — 입력 모드보다 먼저 | → `Handwriting` `[None]` | 지우개 경로(지우개 끝 설정) |
| 2 | `ctx.inputMode` 가 `ShapeDrawing` ∧ `ctx.shapeAvailable` — 포인터 종류 무관, 배치 모드보다 먼저 | → `ShapeDrawing` `[None]` | 도형 그리기 경로 |
| 2′ | `ctx.inputMode` 가 `Lasso` — 배치 모드 · 손글씨보다 먼저. 포인터 종류가 `Stylus` 면 → `Lassoing`, `Touch` ∧ hit 가 현재 선택(`Bundle` · `Element(selected)`)이면 → `SingleTouch(위치)`, `Touch` 면 → `Lassoing`, 그 밖은 유지 | → `Lassoing` · `SingleTouch` · `Idle` `[None]` | 올가미 경로(손가락이면 판정 추적기) · 엔진 펌프(선택 조작 · 메뉴) |
| 3 | `ctx.placementActive` | → `ImagePlacing` `[PlacementStart(위치)]` — 포인터 종류 무관 | 엔진 펌프(배치 끌기) |
| 4 | 이벤트 포인터 종류가 `Stylus`, 또는 `Touch` ∧ `ctx.fingerAsPenEnabled` ∧ hit 가 직행 대상이 아님(`FingerPenTouch.routesToEngine` 거짓 — §17) | → `Handwriting` `[None]` | 손글씨 경로(현재 펜 설정 — 손가락이면 판정 추적기) |
| 5 | 이벤트 포인터 종류가 `Touch` | → `SingleTouch(위치)` `[None]` | 엔진 펌프 — 손가락 펜 꺼짐 손가락과 손가락 펜 손가락의 직행 hit |
| 6 | 그 밖(`Mouse` · `Unknown`) | 유지 | 무시(포인터가 남으면 잔여 대기 — §8.5) |

모든 갈래가 production 에서 도달한다(갈래 번호는 올가미 갈래를 2′ 로 끼워 기존 번호를 지킨다). 그리기 상태(1 · 2 · 2′ · 4)는 진입 판정 결과일 뿐 그리기 진행 액션을 내지 않는다 — 진행은 그리기 경로가 소유한다. 배치 갈래(3)보다 뒤인 4 · 5 · 6 은 배치 모드에서 닿지 않는다. 배치 모드에 들어가면 화면이 입력 모드를 텍스트 입력으로 되돌리므로 2 와 3 이 함께 성립하는 down 은 production 에서 지속되지 않는다. 진입 전이가 내는 상태는 `Handwriting` · `ShapeDrawing` · `Lassoing` · `ImagePlacing` · `SingleTouch` · `Idle` 여섯뿐이고 액션은 `ImagePlacing` 이면 `[PlacementStart(위치)]`, 그 밖은 `[None]` 이다 — 입력 계층은 나머지 상태를 받으면 실패한다.

**`SingleTouch` 의 hit 분기** — 모든 Up 은 `Idle` 로 끝난다. Timeout 은 텍스트 long-press · 핸들이면 `SelectionDragging`, element · 빈 곳이면 잔여 대기 `Lingering` 으로 들어간다 — 단 이미지 자르기 세션(`ctx.cropSessionActive`)의 자르는 이미지(선택 element — `selected`)는 메뉴 없이 `SingleTouch` 에 머문다(이어 끌면 element 끌기, 떼면 tap — [ADR-0276](../../Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md) 결정 8).

| hit | `PointerMove` slop 초과 | `PointerUp` | `Timeout` |
|---|---|---|---|
| `Element` | → `ElementManipulating` `[ElementGrab, ElementDragTo]` | → `Idle` `[ElementTap]` · 올가미 모드면 `[ElementContextMenu]`(선택을 탭하면 메뉴를 다시 — 올가미 모드의 손가락 `Element` hit 는 언제나 선택된 것이다) | → `Lingering(down 위치, pan 아님)` `[ElementContextMenu]` · `ctx.cropSessionActive` ∧ `selected` 면 → `SingleTouch` 잔류 `[None]` |
| `Text` | → `Panning` `[ViewportTransform(배율 1, down 대비 증분)]` | → `Idle` `[TextMultiTap(위치, tapCount)]` (tapCount ≥ 2) · `[TextTap(위치)]` (그 밖) | → `SelectionDragging` `[TextLongPress(down 위치)]` |
| `TextWithElementSelected` | → `Panning` `[ViewportTransform]` | → `Idle` `[Deselect]` (tapCount 무관) | → `SelectionDragging` `[ElementDeselect, TextLongPress(down 위치)]` |
| `SelectionHandle(edge)` | → `SelectionDragging` `[SelectionHandleGrab, SelectionDragTo]` (tapCount 무관) | → `Idle` `[TextMultiTap(위치, tapCount)]` (tapCount ≥ 2) · `[None]` (그 밖) | → `SelectionDragging` `[SelectionHandleGrab]` |
| `Empty` | → `Panning` `[ViewportTransform]` | → `Idle` `[Deselect]` | → `Lingering(down 위치, pan)` `[None]` |
| `Bundle` | → `ElementManipulating` `[BundleGrab, ElementDragTo]` | → `Idle` `[BundleContextMenu]` | → `Lingering(down 위치, pan 아님)` `[BundleContextMenu]` |

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromIdle` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromSingleTouch` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromPanning` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromZoomPan` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromElementManipulating` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromSelectionDragging` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromImagePlacing` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromLingering` · `app/src/test/java/com/starpiece/typen/presentation/gesture/GestureEngineTest.kt:GestureEngineTest`

### 6.3 SingleTouch 의 이탈과 종료 [계약]

`SingleTouch` 는 slop 초과 이동 · deadline · up 중 먼저 온 것 하나로 이탈한다. 이동으로 이탈하면 long-press 는 더 이상 발화하지 않고(§8.1), Timeout 으로 이탈하면 이후 이동은 그 Timeout 이 들어간 상태(`SelectionDragging` · `Lingering`)의 규칙을 따른다 — 이미지 자르기 세션의 자르는 이미지 Timeout 은 이탈하지 않아(`SingleTouch` 잔류) 이후 이동 · up 이 `SingleTouch` 의 규칙(element 끌기 · tap)을 따른다. `SingleTouch` 에서 두 번째 손가락이 닿으면(세는 Touch 2개 이상 — §4.2, 닿은 스타일러스는 세지 않는다) hit 와 무관하게 `ZoomPan` 으로 승격한다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromSingleTouch` · `app/src/main/java/com/starpiece/typen/presentation/gesture/PumpDecision.kt:shouldExitPump`

### 6.4 production 도달성 [계약]

진입 판정은 엔진이 내리므로(§11.1) `Idle` `PointerDown` 의 일곱 갈래는 모두 production 에서 도달한다. 그리기 진행(이동 · 손 뗌 · 확정)은 그리기 경로가 소유하고 엔진을 거치지 않으므로, 엔진 표면 중 다음은 production 에서 도달하지 않는다 — 엔진 어휘로만 존재한다.

| 표면 | 도달하지 않는 까닭 |
|---|---|
| 상태 `Handwriting` · `ShapeDrawing` · `Lassoing` 행의 `PointerDown` · `PointerMove` · `PointerUp` · `Timeout` 셀(흡수) | 진입 전이로 이 상태가 나면 입력 계층은 엔진 펌프가 아니라 그리기 경로로 간다(§11.1). 이 상태로 엔진 펌프를 여는 길은 그리기 경로 핸드오프(§9.2) 하나이고, 그 첫 프레임이 `MultiFingerMove` 라 곧바로 `ZoomPan` 으로 떠난다. 이 상태로 펌프를 잘못 열면 손 뗌도 흡수돼 `Idle` 에 닿지 않는다 — 입력 계층의 라우팅 테스트(`EntryRoutingTest`)가 이 오배선을 가둔다 |
| `Idle` 의 `PointerDown` · `MultiFingerMove` 밖 이벤트 | 펌프는 `Idle` 에서 돌지 않는다. `Idle` 의 `MultiFingerMove` 는 첫 프레임 두 손가락(§1.2 2항)이 넣지만, `ACTION_DOWN` 은 포인터 하나만 싣고 Compose 는 MotionEvent 하나를 포인터 이벤트 하나로 옮기므로 정상 입력 스트림에서는 이 첫 프레임이 생기지 않는다 — 방어 경로다 |
| `Idle` 이 아닌 상태의 `PointerDown` | 펌프 분류(§4.2)는 `PointerDown` 을 만들지 않는다 |
| `SingleTouch` 밖의 `Timeout` | deadline 은 `SingleTouch` 잔류 구간에만 걸린다(§8.1) — `ImagePlacing` 에는 deadline 이 걸리지 않는다 |
| `Idle` 의 `Cancel` | 펌프는 `Idle` 에서 돌지 않는다 — 펌프가 도는 상태(§6.2 도달 열)의 `Cancel` 은 시스템 터치 취소로 도달한다(§4.3 — `SelectionDragging` 은 §4.2 ⓐ ⓑ 로도). 입력 코루틴이 취소될 때의 배치 고스트 정리는 엔진이 아니라 어댑터가 한다(§8.1) |

엔진이 `InputMode` 를 판독하는 곳은 `Idle` `PointerDown` 2 · 2′ 갈래와 `SingleTouch` 의 `Element` 손 뗌(올가미 모드면 메뉴)이며 production 에서 도달한다 — 입력 모드의 효과는 진입 판정을 거쳐 나타난다([ADR-0014](../../Decisions/ADR-0014-제스처엔진presentation귀속.md) 의 귀속 근거).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:pumpLoop` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromIdle` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:cancelAll`

---

## 7. 출력 어휘와 실행 의무 [계약]

코드 대응(대표 앵커 — 액션 라우팅): `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureActionRouter.kt:GestureActionRouter`

### 7.1 액션 25종의 실행처와 소비 [계약]

엔진은 "무엇을 하라" 만 내고 입력 소스를 모른다. 어댑터는 한 전이의 액션을 **목록 순서대로** 하나씩 실행하며 재판정하지 않는다. 문서 변경은 전부 실행처 내부의 명령 dispatch 로 수렴한다([ADR-0012](../../Decisions/ADR-0012-명령dispatchSSoT.md)).

| 액션 | 어댑터의 실행 | 소비 |
|---|---|---|
| `ViewportTransform(centroid, factor, panDelta)` | 무게중심을 viewport 중앙 pivot 기준으로 보정한 zoom → `panDelta` 부호 반전 pan → 경계 제한(`constrainTransform`) 결과를 viewport 콜백으로 반영한다([ADR-0013](../../Decisions/ADR-0013-ViewportCenterPivot채택.md)). viewport 계산기가 배선되지 않았거나 viewport 가 아직 측정되지 않았으면 적용하지 않는다 | 적용했을 때만 — 세는 Touch 포인터(§4.2)가 2개 이상인 프레임은 그 프레임의 변화 전부, 그 밖은 해당 변화 |
| `TextTap(pos)` | 편집형 칸 확정 훅(문서 조작 직전) 뒤, `pos` 를 page-local 로 역변환한 지점이 페이지 사각형 안이고 그 아래 글자가 수식이면(지점 아래 수식 질의 — 사각형 밖 판정이 질의보다 먼저다, [Editor Spec](../editor/editor-spec.md) §35.7) `MoveCursor` 없이 수식 tap 통지(그 수식 자리)만 올린다 — 호출자가 수식 편집 패널을 연다. tap 통지 · 세션 활성 · tap 기록이 없다([ADR-0290](../../Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md)). 그 밖에는 `pos` 를 page-local 로 역변환해 `MoveCursor` 를 dispatch 하고 tap 통지를 올린다. 역변환 실패(문서 주축 범위 밖)나 페이지 사각형 밖(페이지 사이 간격 · 교차축 회색 — 지점이 페이지 변으로 접혀 변에 닿은 수식을 짚어도 수식 tap 이 아니다)이면 dispatch 없이 선택을 접고 페이지 밖 통지를 올린다([Editor Spec](../editor/editor-spec.md) §24.5 "여백 tap"). dispatch 했으면 tap 을 기록한다(§10) | 소비 |
| `TextLongPress(pos)` | dispatch 직전 훅 → 단어 단위 지점 선택(`SelectWordAt`) → 결과가 `WordSelected` 면 끝(End)을 잡은 드래그를 성립시킨다. 역변환 실패 · 페이지 사각형 밖이면 dispatch 하지 않는다 | 소비(down) |
| `TextMultiTap(pos, count)` | `count` 2 → 문장, 3 이상 → 문단으로 지점 선택(`SelectTextUnitAt`)을 dispatch 한다. dispatch 했으면 tap 을 기록하고, dispatch 가 없으면(역변환 실패 · 페이지 사각형 밖) `TextTap` 과 같은 단일 tap 처분으로 떨어진다(§10) | 소비 |
| `SelectionHandleGrab(hit)` | 잡은 끝을 focus 로 맞추는 `AlignSelectionFocus` 를 1회 dispatch 하고, 이 gesture 의 down 위치로 잡기 오프셋을 구해 드래그를 성립시킨다 | 소비 |
| `SelectionDragTo(pos)` | 외부 소거 관측 → 가장자리 자동 스크롤 → 잡기 오프셋 보상 `ExtendSelection` dispatch. 드래그 미성립 · 외부 소거면 dispatch 없이 `Cancel` 을 예약한다(§4.2 ⓑ) | 소비 |
| `SelectionDragEnd` | 드래그 진행 신호를 내린다 — 확장분은 유지되고 원복하지 않는다. 드래그가 성립하지 않았으면 무동작 | 없음 |
| `ElementGrab(hit)` | controller 를 해상한다 — 핸들 grab 과 선택 element 재-grab 은 선택된 controller 를 직접, 첫 선택은 선택 해상 뒤 선택 진입. 이어 변형을 시작한다(`beginTransform`) | 소비(controller 배선 시) |
| `ElementDragTo(pos)` | `pos` 를 실행 시점에 역변환해 잡은 핸들에 따라 이동 · 자르기 · 크기 조절 · 회전을 controller 에 위임한다 | 소비 |
| `ElementRelease` | 변형 확정(`finishTransform`) | 소비 |
| `ElementCancel` | 변형 원복(`cancelTransform`) | 없음 — 2-finger 승격이면 같은 프레임의 `ViewportTransform` 이 소비하고, 시스템 취소면 떨어짐이 이미 소비돼 있다 |
| `ElementTap(hit)` | `ElementGrab` 과 같은 해상 · 개시 뒤 곧바로 확정 — 이동이 없어 문서는 바뀌지 않고 선택만 성립한다 | 없음 |
| `ElementContextMenu(hit)` | 선택을 선행한 뒤 컨텍스트 메뉴 신호를 올린다(`requestContextMenu`) | 없음 |
| `ElementDeselect` | element 선택 전부 해제(`deselectAll`) — 커서는 움직이지 않는다 | 없음 |
| `BundleGrab(hit)` | 묶음을 이 gesture 가 끄는 대상으로 삼고, grab 앵커(content-global — `ElementGrab` 과 같은 승격)와 포인터 band 를 정한 뒤 묶음 이동을 시작한다(`beginMove`). 이후 `ElementDragTo` · `ElementRelease` · `ElementCancel` 은 끄는 대상(element 하나 또는 묶음)으로 간다. 묶음이면 누적 변위로 `moveBy`, band 가 바뀌어 소유 페이지와 다르면 원점 차로 `rebaseOwner`(단일 element 와 같은 band 판정 함수), 확정 `finishMove`, 원복 `cancelMove`([Editor Spec](../editor/editor-spec.md) §38.4) | 소비 |
| `BundleContextMenu` | 묶음 메뉴 신호를 올린다(`requestMenu`) | 없음 |
| `Deselect` | element 선택 전부 해제 후 up 위치에 `TextTap` 과 같은 caret 처분(수식 tap 분기는 없다 — 첫 tap 이 해제, 다음 tap 이 수식 패널) | 소비 |
| `PlacementStart(pos)` | `pos` 가 페이지 사각형 안이면(문서 주축 범위 안 · 페이지 사이 간격 아님 · 교차축 회색 아님 — 도형 그리기 시작 게이트와 같은 판정) 배치 세션을 열고 그 페이지 · page-local 점으로 고스트 콜백을 올린다. 밖이면 이 gesture 전체를 비활성으로 둔다 — 이후 안으로 끌어 들어와도 고스트를 만들지 않고, 떼도 확정하지 않는다(배치 모드는 유지) | 소비 |
| `PlacementMove(pos)` | 세션이 활성일 때만 — `pos` 의 주축 band 페이지(교차축 회색이어도 그 줄의 페이지, 페이지 사이 간격이면 간격 중간점 기준 가까운 페이지, 문서 주축 범위 밖이면 가까운 끝 페이지 — `InputCoordinateResolver.screenPixelToNearestPageLocalEMU`, [ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md), element 이동과 같은 band 판정)와 그 페이지 기준 **무절단** page-local 점으로 고스트 콜백을 올린다. 페이지를 찾지 못한 프레임은 건너뛴다 | 소비 |
| `PlacementEnd` | 세션이 활성이면 마지막 고스트 점으로 확정 콜백을 올린다 — 확정은 떼는 순간의 현재 문서로 다시 구한다([Image Spec](../image/image-spec.md) §12.1) | 소비 |
| `PlacementCancel` | 세션이 활성이면 고스트만 거둔다 — 배치 모드는 유지된다 | 없음 — 2-finger 승격이면 같은 프레임의 `ViewportTransform` 이 소비하고, 시스템 취소면 떨어짐이 이미 소비돼 있다 |
| `StrokeCancel` | 진행 획을 취소하고 지우개 커서를 내린다(`cancelLiveStroke` · `clearEraserCursor` — 둘 다 멱등, 놓음 · 소멸로 센다 — §17 의 거둠이 아니다). 그리기 경로 핸드오프의 승격에서 산출된다(§9.2) | 없음 — 같은 프레임의 `ViewportTransform` 이 소비한다 |
| `ShapeDrawCancel` | 진행 도형을 거둔다(`cancelDrawing` — 취소라 도형 도구 무장은 유지, §11.1). 그리기 경로 핸드오프의 승격에서 산출된다 | 없음 — 같은 프레임의 `ViewportTransform` 이 소비한다 |
| `LassoCancel` | 진행 올가미 경로를 거둔다(`updateLassoPath(null)` — 아무것도 고르지 않는다). 올가미 경로 핸드오프의 승격에서 산출된다 | 없음 — 같은 프레임의 `ViewportTransform` 이 소비한다 |
| `None` | 무동작 | 없음 |

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputViewportWriter.kt:InputViewportWriter` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureActionRouter.kt:GestureActionRouter` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputViewportWriter.kt:viewportCascade` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextInputHandler.kt:moveCursor` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextInputHandler.kt:selectText` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextInputHandler.kt:beginDrag` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextInputHandler.kt:endDrag` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ElementInputHandler.kt:grab` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ElementInputHandler.kt:ElementDrag` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ElementInputHandler.kt:contextMenu` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/LassoInputHandler.kt:grabBundle` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/LassoInputHandler.kt:BundleDrag` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureSession.kt:PlacementGestureSession` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PlacementInputHandler.kt:startPoint` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PlacementInputHandler.kt:movePoint`

### 7.2 순서가 유의한 액션 조합 [계약]

한 전이가 액션 둘을 낼 때 순서는 계약이다.

| 조합 | 산출 셀 | 순서의 뜻 |
|---|---|---|
| `[진행 조작 종료 액션, ViewportTransform]` | 진행 상태의 `MultiFingerMove` | 진행 조작을 먼저 끝낸 뒤 viewport 조작으로 잇는다(INV-G6) |
| `[ElementDeselect, TextLongPress]` | `SingleTouch` · `TextWithElementSelected` 의 `Timeout` | element 선택 중 본문 long-press — 엔진이 **해제 → 텍스트 처분** 을 이 순서로 내고, 실행층은 재판정 없이 순서대로 실행한다. 해제 뒤 텍스트 처분의 내용(메뉴 신호 소거 · 자르기 세션 커밋 · 결과 3갈래 · 히트 성립 범위)은 [Editor Spec](../editor/editor-spec.md) §24.1 · §24.5 다([ADR-0081](../../Decisions/ADR-0081-element선택중본문longpress의해제후단어선택.md)) |
| `[ElementGrab, ElementDragTo]` | `SingleTouch` · `Element` 의 slop 초과 | 조작을 연 뒤 첫 진행 좌표를 적용한다 |
| `[SelectionHandleGrab, SelectionDragTo]` | `SingleTouch` · `SelectionHandle` 의 slop 초과 | 드래그를 연 뒤 첫 진행 좌표를 적용한다 |

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureTransition.kt:GestureTransition` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureAction.kt:ElementDeselect` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureAction.kt:TextLongPress`

### 7.3 실행층의 모드 무관 [계약]

- 액션 실행은 `InputMode` 를 읽지 않는다 — 실행 단계에 모드 게이팅이 없다. 입력 모드의 효과는 엔진의 진입 판정(§11.1)에만 있다. 하이라이트 · 메뉴 표출이 `TextInput` 에 결합되는 표면 쪽 게이팅은 [Editor Spec](../editor/editor-spec.md) §24 다.
- 지점 기반 선택 · tap 은 역변환에 실패하면 dispatch 하지 않는다. 페이지 사각형 밖의 지점 선택(long-press · 다중 tap)도 dispatch 하지 않는다 — 같은 지점의 tap 이 IME 세션을 끝내는 것과 모순을 만들지 않는다([ADR-0105](../../Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료.md)).
- long-press 실행은 down 을 소비한다 — 유지 드래그가 이어지든 §4.2 ⓐ 의 `Cancel` 로 끝나든 같다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureActionRouter.kt:GestureActionRouter` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextInputHandler.kt:selectText`

---

## 8. 2-펌프와 long-press deadline [계약]

코드 대응(대표 앵커 — 펌프 종료 술어): `app/src/main/java/com/starpiece/typen/presentation/gesture/PumpDecision.kt:shouldExitPump`

### 8.1 2-펌프 [계약]

`PointerDown` 뒤 상태가 `SingleTouch` 면 어댑터는 입력을 두 펌프로 나눠 돈다.

- **첫 펌프** — gesture 시작 때 한 번 건 **절대 deadline**(플랫폼 long-press timeout)으로 감싼다. deadline 은 멈춘 손가락의 slop 이내 흔들림으로 다시 시작되지 않는다. 상태가 `SingleTouch` 를 떠나는 즉시 반환한다.
- **둘째 펌프** — deadline 밖에서 `Idle` 도달까지 돈다. 드래그 · pan · zoom · element 조작 · 선택 드래그 · 잔여 대기가 여기서 진행되므로, deadline 을 넘기는 일상 조작이 강제 종료되거나 늦은 long-press 를 발화하지 않는다.

종료 술어는 `shouldExitPump(state, phase)` 하나다 — `Idle` 이면 언제나 종료, 첫 펌프 단계면 `SingleTouch` 가 아닌 상태에서도 종료. 첫 프레임 두 손가락 · 그리기 경로 핸드오프 · 잔여 펌프는 둘째 펌프 단계로 돈다 — 앞의 둘은 이미 받은 프레임부터 분류한다.

**gesture 정리 구간** — 어댑터는 첫 down 뒤 gesture 본문 전체를 정리 구간으로 감싸, 정상 종료든 입력 코루틴 취소든 끝에서 ① 선택 드래그 진행 신호를 내리고 ② 배치 세션이 활성이면 고스트를 거두고 ③ 끌고 있던 element · 묶음을 끌기 전으로 되돌린다. 셋 다 진행 중이 아니면 무동작이라 정상 종료에서 돌아도 거동이 같다 — 손을 떼어 확정했거나 이미 취소된 element · 묶음은 끄는 대상이 비어 있어 되돌리지 않는다. 실행 상태는 gesture 당 하나이고 이 gesture 의 모든 펌프가 공유한다.

`PointerDown` 뒤 상태가 `ImagePlacing` 이면 첫 펌프 · deadline 을 건너뛰고 둘째 펌프만 돈다 — 배치 누르기에는 long-press 가 없다. 펌프가 코루틴 취소로 끝나면 엔진은 `PlacementCancel` 을 내지 않으므로, gesture 정리 구간이 배치 세션이 활성이면 고스트를 거둔다(손가락 없는 고스트가 남지 않는다 — 배치 모드는 유지).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/PumpDecision.kt:PumpPhase` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:pumpLoop` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer`

### 8.2 long-press deadline 의 주입 [계약]

첫 펌프가 `SingleTouch` 에 머문 채 deadline 을 넘기면 어댑터는 `Timeout` 을 엔진에 넣고(long-press 위치는 엔진이 `SingleTouch` 의 down 위치에서 읽는다) 그 액션을 down 변화로 실행한다. 판정 대기로 간 손가락 펜 손가락(직행이 아닌 것 — §17)은 첫 펌프가 아니라 그리기 경로가 같은 기기 long-press 시간으로 절대 deadline 을 걸고, long-press 판정이면 `SingleTouch(down 위치)` 에 같은 `Timeout` 을 넣는다 — 이후 처리는 아래와 같다(§17). 이어 §4.2 ⓐ 를 검사해 드래그가 성립하지 않은 `SelectionDragging` 을 `Idle` 로 내린다(그 취소 전이의 액션도 down 변화로 실행한다) — 이때 손가락이 남아 있으면 잔여 펌프(pan 대상)를 연다(§8.5). 그 밖에 결과가 `Idle` 이면 gesture 를 끝내고, 아니면(`SelectionDragging` · `Lingering` · 자르기 세션의 `SingleTouch` 잔류) 둘째 펌프로 잇는다 — 둘째 펌프는 deadline 이 없어 Timeout 이 다시 오지 않는다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureEvent.kt:Timeout`

### 8.3 선택 드래그의 두 진입점 [계약]

| 진입점 | 트리거 | 진입 조건 |
|---|---|---|
| 핸들 직접 grab | 텍스트 선택 핸들 위 `Timeout`(잡은 채 대기), 또는 핸들 위 slop 초과 이동 | hit 이 `SelectionHandle` |
| long-press 유지 드래그 | 본문(`Text`) 또는 element 선택 중 본문(`TextWithElementSelected`) 위 `Timeout` 뒤 손을 떼지 않고 이어짐 | 단어 선택 결과가 **`WordSelected`** 일 때만 성립한다 — 단어가 없어 caret 만 놓였거나(`WordAbsentCaretPlaced`) 미해상 · dispatch 미발생이면 어댑터가 `Cancel` 을 넣어 대기 중인 arm 을 즉시 내린다(§4.2 ⓐ) |

두 진입점은 같은 `SelectionDragging` 으로 수렴하며, 이후 진행 · 종료는 완전히 같은 처리를 공유한다. long-press 유지 드래그의 arm 은 언제나 **끝(End)** 을 잡은 것으로 시작한다 — 단어 선택 직후 focus 가 그 단어의 끝이다. 두 진입점 모두 잡기 오프셋의 기준인 down 위치가 같은 뜻(이 gesture 의 down 위치)이다. 잡기 오프셋 산식 · 명령 경로 · 교차 · 흐름 경계는 [Editor Spec](../editor/editor-spec.md) §24.9 다([ADR-0114](../../Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md)).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt:SelectionDragging` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureAction.kt:SelectionHandleGrab` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureAction.kt:SelectionDragTo` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureAction.kt:SelectionDragEnd` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureSession.kt:SelectionDragSession`

### 8.4 핸들 위 tap · long-press [계약]

- 핸들 위에서 slop 이내로 손을 떼면(tapCount < 2) **무동작**이다 — 선택이 그대로 유지된다.
- 핸들 위 `Timeout` 은 잡은 채 대기(grab)다 — 느리게 누른 뒤 끄는 조작이 죽지 않는다.
- 어느 쪽도 caret 배치나 단어 선택을 내지 않는다. 핸들 위 다중 tap(tapCount ≥ 2)은 §10 이다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromSingleTouch` · `app/src/main/java/com/starpiece/typen/presentation/gesture/HitTarget.kt:SelectionHandle`

### 8.5 조기 종결 뒤 잔여 포인터 [계약]

gesture 의 의도 조작이 끝났는데 손가락이 아직 닿아 있으면 그 손가락은 **잔여 대기**(`Lingering`)로 이어진다([ADR-0208](../../Decisions/ADR-0208-그리기경로와조기종결뒤남은포인터의엔진승격양보.md)). 두 손가락(세는 Touch 2개 이상 — §4.2)은 언제나 viewport 조작(pinch · pan)으로 승격하고, 한 손가락 잔여 이동은 **pan 대상**일 때만 기준점에서 slop 을 넘으면 pan 으로 잇는다(그 밖은 흡수). 손을 떼면 아무 일 없이 끝난다 — tap 이 아니다.

| 경우 | 잔여 대기를 여는 쪽 | pan 대상 |
|---|---|---|
| a. long-press `Timeout` — `Empty`(빈 곳) | 엔진 — `Timeout` 이 `Lingering` 을 낸다(§6.2) | 예 |
| b. long-press `Timeout` — `Element`(컨텍스트 메뉴 표출 — 이미지 자르기 세션의 자르는 이미지는 해당 없음, `SingleTouch` 잔류) | 엔진 — `[ElementContextMenu]` 와 함께 | 아니오 — 메뉴를 띄운 손가락의 미끄러짐이 화면을 옮기지 않는다 |
| c. long-press 유지 arm 미성립(§4.2 ⓐ — 단어 미성립 · 미해상 · 잡기 기준점 부재) — 손가락 펜 손가락의 long-press 판정(§17)도 같다 | 어댑터 — `Cancel` 로 `Idle` 에 내린 뒤 잔여 펌프 | 예 — 손가락 펜 켬에서도 이 잔여 이동은 pan 이다(잉크가 아니다) |
| d. 진입 판정의 무시(마우스 · Unknown — 엔진 진입 전이 `Idle`) | 어댑터 | 아니오 |
| e. 그리기 경로의 시작 게이트 미통과 · hit miss(첫 지점이 문서 주축 범위 밖이거나 페이지 사각형 밖 — 게이트의 정본은 [Handwriting Spec](../handwriting/handwriting-spec.md) §4.3 · [Shape Spec](../shape/shape-spec.md) §4.4) | 어댑터 | 아니오 |
| g. 선택 드래그 외부 소거(§4.2 ⓑ — 둘째 펌프가 손 뗌 없이 `Idle` 로 끝남) | 어댑터 | 아니오 |

어댑터가 여는 경우(c · d · e · g)는 **남은 포인터 수**(§4.2 — 눌린 Touch 포인터 수 + 추적 포인터가 비-Touch 로 눌려 있으면 1)가 1 이상일 때만 연다 — 포인터 없이 잔여 펌프를 열면 다음 gesture 의 down 을 그 펌프가 삼킨다. 그래서 d 의 마우스가 눌린 채 손가락 둘이 닿으면 pinch 가 된다. e 의 스타일러스가 눌린 동안 닿은 손가락은 세지 않아(§4.2) pinch 가 되지 않고, 스타일러스를 뗀 뒤 남은 손가락은 다시 센다. 기준점은 a · b · c 가 down 위치, d · e 가 첫 down 위치, g 가 추적 포인터의 마지막 위치다. 잔여 펌프는 엔진 상태를 어댑터가 정해 펌프를 시작하는 지점이다(§1.2 11항).

그리기 경로가 손 뗌으로 끝난 뒤에는 추적 포인터가 떨어져 있어 남은 포인터 수가 남은 Touch 수다 — 스타일러스 획 중 손바닥을 댄 채 스타일러스를 먼저 떼면 어댑터는 그 손바닥으로 e 와 같은 잔여 대기를 연다(한 손가락 이동 흡수 · 두 번째 Touch 는 pinch). 다만 손바닥이 index 0 을 잇는 다음 프레임에서 입력 장치 전환 취소(§4.3)가 이 잔여 대기를 끝낸다. 그리기 경로의 두 번째 손가락은 잔여 대기가 아니라 핸드오프다 — 손가락으로 그리는 중이면 시작 창 안일 때만이고, 창이 닫힌 뒤 닿은 손가락은 무시되어 그리던 손가락을 뗄 때 위의 잔여 대기(pan 대상 아님)로 이어진다(§9.2).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PointerTally.kt:remainingPointerCount` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt:Lingering` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromLingering` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromSingleTouch`

---

## 9. 2-finger 승격 · 진행 조작 종료 · 취소 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/typen/presentation/gesture/ProgressTermination.kt:ProgressTermination`

### 9.1 엔진 규칙과 처분 [계약]

**2-finger 승격** — 모든 상태에서 `MultiFingerMove` 는 `ZoomPan` 으로 승격하고 `[종료 액션(있으면), ViewportTransform]` 을 낸다(INV-G4 · INV-G6). 종료 액션은 직전 상태가 정하며, 그 표는 승격과 취소가 함께 쓰는 `ProgressTermination.actionsFor` 하나다.

| 직전 상태 | 종료 액션 | 뜻 |
|---|---|---|
| `SelectionDragging` | `SelectionDragEnd` | 드래그를 즉시 끝낸다 — **확장분은 유지되고 원복하지 않으며**, 같은 gesture 안에서 pinch/pan 이 이어진다 |
| `ElementManipulating` | `ElementCancel` | 조작을 원복한 뒤 pinch/pan |
| `ImagePlacing` | `PlacementCancel` | 고스트만 거둔 뒤 pinch/pan — 배치 모드는 유지되어 손을 떼고 다시 누르면 배치한다 |
| `Handwriting` · `ShapeDrawing` | `StrokeCancel` · `ShapeDrawCancel` | 진행 획 · 도형 폐기(그리기 경로 핸드오프 — §9.2). 도형 도구 무장은 유지 |
| `Lassoing` | `LassoCancel` | 진행 올가미 폐기 — 아무것도 고르지 않는다(올가미 경로 핸드오프 — §9.2) |
| 그 밖(`Idle` · `SingleTouch` · `Panning` · `ZoomPan` · `Lingering`) | 없음 | `Panning` 은 그대로 zoom 으로 이어진다 |

**취소** — 모든 상태에서 `Cancel` 은 `Idle` 로 복귀하며, 진행 상태면 위 표와 같은 종료 액션 하나를, 아니면 `[None]` 을 낸다. production 의 `Cancel` 은 시스템 터치 취소(§4.3 — 진행 중 조작을 확정하지 않는다)와 선택 드래그의 어댑터 생산 두 경우(§4.2)로 들어온다. 선택 드래그 종료는 어느 경우든 확장분을 유지한다.

**포인터 종류** — 승격은 세는 **Touch** 포인터 수로만 일어난다(§4.2 · [ADR-0207](../../Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md)). 스타일러스 · 지우개 입력이 눌린 동안은 손가락이 하나든 둘이든 승격하지 않는다 — 스타일러스 조작을 손가락이 빼앗지 않는다. 마우스 추적 중 두 손가락은 승격한다.

**그리기 경로** — 손글씨 · 지우개 · 도형 · 올가미 경로(§11.1)의 두 번째 손가락은 §9.2 의 핸드오프(손가락으로 그리는 중이면 시작 창 안일 때만)로 이 승격 규칙을 그대로 탄다. 시스템 터치 취소는 그리기 경로가 같은 취소 함수로 스스로 처분한다(§4.3).

**코루틴 취소** — 시스템 터치 취소(§4.3 — 코루틴은 살아 있고 합성 이벤트가 도착한다)와 다르다. 어댑터의 입력 코루틴은 손가락-펜 설정 · 입력 모드 · 펜 설정 · element controller 묶음 · 올가미 controller · 페이지 배열 축이 바뀌면 다시 시작된다. 이때 진행 중이던 조작은 모두 정리된다 — gesture 정리 구간(§8.1)이 선택 드래그 진행 신호 · 배치 고스트 · element 변형과 묶음 이동(끌기 전으로 원복)을, 그리기 루프가 자기 정리 구간에서 라이브 획 · 라이브 도형(도형 도구 무장 유지) · 진행 올가미 · 지우개 커서를 취소한다(획 · 커서는 놓음 · 소멸로 센다 — §17 의 거둠이 아니다. 손가락 지우개가 판정 대기 동안 미뤄 둔 지우기는 재생하지 않고 버린다 — §9.2 시작 창 · §17). 그리기 경로의 정리는 손 뗌 · 시스템 취소 · 핸드오프 어느 것으로도 끝나지 않았을 때만 한다 — 핸드오프의 정리는 엔진의 취소 액션 몫이다. tap 사슬은 코루틴과 함께 사라진다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/ProgressTermination.kt:actionsFor` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:promoteToZoomPan` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:cancelAll` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:runDrawing` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PenInputHandler.kt:PenInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EraserInputHandler.kt:EraserInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ShapeInputHandler.kt:ShapeInputHandler` · `app/src/main/java/com/starpiece/typen/application/viewmodel/HandwritingViewModel.kt:cancelLiveStroke` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ShapeViewModel.kt:cancelDrawing`

### 9.2 그리기 경로의 2-finger 양보 [계약]

손가락으로 그리는 중(손가락-펜 손글씨 · 손가락 지우개 · 손가락 도형 · 손가락 올가미) **두 손가락을 거의 함께 대면** — 시작 창 안에 두 번째 손가락이 닿으면 — 진행 중 그리기를 취소하고 **같은 gesture 안에서 viewport 조작(pinch · pan)으로 이어진다** — 선택 드래그 · element 조작의 승격(§9.1)과 같은 거동이다([ADR-0208](../../Decisions/ADR-0208-그리기경로와조기종결뒤남은포인터의엔진승격양보.md)). 손가락을 펜으로 쓰는 설정이나 도형 도구가 켜진 상태에서도 두 손가락으로 화면을 확대 · 이동하는 조작은 사용자가 요구해 확정한 거동이다.

**그리기 루프** — 네 그리기 경로는 루프 하나를 함께 쓴다([ADR-0315](../../Decisions/ADR-0315-편집입력의실행은책임별처리기가하고액션라우터와그리기루프는하나씩이다.md)). 프레임마다 시작 창 갱신 → 시작 창 안 두 번째 손가락 → 시스템 터치 취소(§4.3) → 손가락 판정(§17) → 손 뗌 · 이동 순서로 보고, 처리기에는 시작 · 이동 · 놓음 · 거둠 · 취소와 판정 결과만 넘긴다. 경로마다 다른 셋 — 이동이 시작 창을 닫는지, 시작하지 못한 down 을 곧바로 처분하는지, tap 판정을 엔진에 넘기는지 — 은 처리기가 값으로 알린다. 셋 다 올가미만 다르다.

**시작 창** — 첫 손가락이 닿은 순간에는 두 손가락 확대 · 이동인지 그리기인지 알 수 없다(첫 down 프레임은 포인터 하나). 그래서 첫 down 뒤 `DrawingYieldWindow.WINDOW_MILLIS`(100 ms) 이내이고 그리는 손가락이 첫 down 위치에서 touch slop 을 넘지 않은 동안을 "함께 댐" 으로 본다(`DrawingYieldWindow.isOpen` — 경과는 추적 포인터 change 와 첫 down 의 `uptimeMillis` 차, 거리는 유클리드). 그리기 경로는 프레임마다 두 손가락 판정보다 먼저 창을 갱신하고 누적 논리곱으로 붙든다 — 한 번 닫히면 제자리로 돌아와도 다시 열리지 않는다. **올가미 경로의 창은 시간만 본다**(`DrawingYieldWindow.isOpenForLasso`) — 올가미는 잉크를 남기지 않아, 첫 손가락이 창 안에서 slop 을 넘어 올가미를 그리기 시작했어도 창 안에 두 번째 손가락이 오면 진행 올가미를 거두고 viewport 로 넘긴다. 올가미 손가락이 시작 게이트(§11.1)를 통과하지 못하면(페이지 밖 회색 · 문서 밖) 그 처분(선택 해제 · 회색이면 IME 끄기)을 시작 창 동안 미룬다 — 창 안에 두 번째 손가락이 오면 처분 없이 핸드오프하고, 손을 떼거나 창이 닫힌 뒤 첫 입력 프레임에서 처분한다(그 프레임은 소비하지 않아 남은 손가락은 다음 프레임부터 §8.5 잔여 대기). 시스템 터치 취소면 처분하지 않고, 스타일러스는 곧바로 처분한다([ADR-0305](../../Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md)). **창이 닫힌 뒤 닿은 손가락은 무시한다** — 그리기는 추적 포인터로 이어지고 viewport 는 움직이지 않는다(그리던 조작을 빼앗지 않는다 — [ADR-0208](../../Decisions/ADR-0208-그리기경로와조기종결뒤남은포인터의엔진승격양보.md) 1항). 무시된 손가락을 댄 채 그리던 손가락을 떼면 그리기가 확정되고, 남은 손가락으로 pan 대상이 아닌 잔여 대기가 열린다(§8.5 e 와 같다). 창은 추적 포인터가 Touch 일 때만 적용한다 — 스타일러스 · 지우개 입력 추적은 손가락을 세지 않아(§4.2) 양보하지 않고, 도형 경로의 마우스 · Unknown 추적은 두 번째 손가락에서 시점과 무관하게 양보한다. **손가락 지우개는 손가락 판정(§17)이 나기 전까지 지우지 않는다** — 커서만 움직이고 지울 (중심 · 반경)을 입력 순서대로 쌓는다. 판정이 잉크로 난 프레임(그 프레임이 owner band 밖이어도)과 점으로 난 손 뗌에서 쌓인 순서대로 지우고, tap · long-press 판정이면 버리고 커서를 거둔다. 창이 닫히는 것만으로는 지우지 않는다. 창 안 두 번째 손가락(양보) · 시스템 터치 취소(§4.3) · 입력 코루틴 취소(§9.1)에서도 쌓인 지우기를 버린다 — 두 손가락을 함께 대면 아무것도 지우지 않고 viewport 조작이 된다(그리던 것을 빼앗지 않는 대신 의도하지 않은 지우기도 남기지 않는다 — [ADR-0208](../../Decisions/ADR-0208-그리기경로와조기종결뒤남은포인터의엔진승격양보.md)). 시스템 취소는 재생보다 먼저 판정한다. 지우개 도구를 고른 스타일러스와 지우개 입력(지우개 끝 · 측면 버튼)은 창이 없어 첫 프레임부터 바로 지운다.

**핸드오프** — 그리기 경로는 세는 Touch 포인터가 2개 이상이고 시작 창이 열려 있는(손가락 추적일 때) 프레임에서 그리기를 **스스로 취소하지 않고** 아직 처리하지 않은 그 프레임을 돌려준다. 본문은 이 down 의 진입 판정이 낸 그리기 상태(손글씨 · 지우개는 `Handwriting`, 도형은 `ShapeDrawing`, 올가미는 `Lassoing` — 실린 값 없음)에서 둘째 펌프를 열고 그 프레임부터 분류한다 — `MultiFingerMove` 이므로 엔진의 승격이 `[StrokeCancel · ShapeDrawCancel · LassoCancel 중 하나, ViewportTransform]` 을 내고, 어댑터는 취소 액션을 실제 취소로 실행한 뒤(§7.1) viewport 를 쓴다. 취소의 유일한 계기가 엔진의 액션이고 viewport 쓰기도 엔진 산출이다 — 어댑터의 viewport write 예외는 여전히 §4.2 의 가장자리 스크롤 하나다. 핸드오프와 취소 실행 사이에는 대기 지점이 없어 코루틴 취소가 끼어들지 않는다.

이후는 `ZoomPan` 규칙이다 — 그리기는 같은 gesture 안에서 다시 시작하지 않는다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/DrawingYieldWindow.kt:DrawingYieldWindow` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:runDrawing` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:DrawingHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:DrawPathEnd` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:awaitOutsideStartOrSettle` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PenInputHandler.kt:PenInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EraserInputHandler.kt:EraserInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ShapeInputHandler.kt:ShapeInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/LassoInputHandler.kt:LassoInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:pumpLoop` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureActionRouter.kt:GestureActionRouter` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:promoteToZoomPan`

---

## 10. tap 사슬과 다중 tap 판정 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TapChain.kt:TapChain`

**사슬 상태** — 어댑터는 완결된 tap 사슬 `TapChain(누적 횟수, 마지막 tap 의 up 시각, up 위치, 해석 문서)` 하나를 입력 코루틴 수명 동안 gesture 사이에 유지한다. 코루틴이 다시 시작되면 사라진다. 해석 문서는 사슬 첫 tap 이 위치를 해석한 문서이며, 사슬을 이은 down 의 다중 tap 이 그 문서로 위치를 해석한다([Editor Spec](../editor/editor-spec.md) §24.10) — 판정에는 쓰이지 않는다.

**판정** — 매 down 에서 직전 사슬을 꺼내 비운 뒤(소비), 다음 규칙으로 이 down 의 `tapCount` 를 정해 컨텍스트에 싣는다.

- 사슬이 없으면 1.
- 직전 up 부터 이 down 까지의 간격이 창 `[doubleTapMinTimeMillis, doubleTapTimeoutMillis]`(플랫폼 설정) 밖이면 1.
- 직전 up 위치와 이 down 위치의 거리가 `DOUBLE_TAP_SLOP_DP`(100 dp — 플랫폼 Compose 설정에 대응 값이 없어 어댑터 상수로 둔다, 화면 px 로 1회 환산)를 넘으면 1.
- 그 밖이면 `min(누적 + 1, MAX_TAP_COUNT)` — 상한 3 이므로 넷째 이후 tap 도 3 이다.

**사슬 갱신** — gesture 가 끝날 때, 그 gesture 가 **tap 으로 끝났으면** — `TextTap` · `Deselect` 가 `MoveCursor` 를 실제로 dispatch 했거나 `TextMultiTap` 이 지점 선택 명령을 dispatch 했으면 — `TapChain(이 gesture 의 tapCount, up 시각, up 위치, 해석 문서)` 로 잇고, 아니면 끊는다. 첫 프레임 두 손가락과 진입 라우팅의 그리기 · 무시 경로(지우개 입력 · 도형 · 손글씨 · 무시)는 down 에서 사슬을 비운 채 끝나므로 끊긴다. 단 손가락 펜 손가락은 down 에서 이 down 의 `tapCount` 를 판정해 두고, 판정이 tap · long-press 로 엔진에 넘긴 gesture 와 직행 gesture 는 엔진 경로와 같은 규칙으로 사슬을 갱신한다(§17) — 손가락 펜 켬에서도 빠른 tap 두 번 · 세 번이 단위 선택이 된다. 드래그 · pan · zoom · 핸들 grab · long-press · element 조작 · 배치 누르기 · 페이지 밖 tap 도 사슬을 끊는다 — 다음 tap 은 새 사슬 1 부터다.

**엔진의 몫** — 엔진은 시간을 모른다. 컨텍스트의 `tapCount` 정수만 받아, `SingleTouch` 의 Up 에서 hit 가 `Text` 또는 `SelectionHandle` 이고 `tapCount ≥ 2` 면 `TextMultiTap(위치, tapCount)` 하나를 낸다(§6.2). `TextWithElementSelected` · `Empty` 의 Up 은 `tapCount` 와 무관하게 `Deselect` 다.

**핸들 위 다중 tap = 단위 선택(Up 판정)** — 텍스트 선택 핸들 위에서 `tapCount ≥ 2` 인 채 slop 이내로 손을 떼면 `TextMultiTap` 이 성립한다 — 셋째 tap 이 둘째 tap 으로 생긴 핸들 위에 떨어져도 단위 선택이 되며, 이 보호는 hit 단계가 아니라 Up 판정에 있다. 같은 지점에서 slop 을 넘는 이동이 있으면 `tapCount` 와 무관하게 핸들 드래그(§8.3)로 간다 — 더블탭 직후 창 안의 핸들 드래그가 pan 으로 둔갑하지 않는다.

**미발생 다중 tap** — `TextMultiTap` 실행이 지점 선택 명령을 dispatch 하지 못하면(역변환 실패 · 페이지 사각형 밖) 단일 tap 처분으로 떨어지며, 이 낙하는 사슬을 잇지 않는다 — 같은 두 조건에서는 단일 tap 처분도 `MoveCursor` 를 dispatch 하지 않는다. 낙하의 처분 내용은 [Editor Spec](../editor/editor-spec.md) §24.10 · §24.5 다.

횟수 → 단위(2 → 문장, 3 이상 → 문단)의 사상과 단위 선택 명령의 의미는 [Editor Spec](../editor/editor-spec.md) §24.10 이다([ADR-0116](../../Decisions/ADR-0116-더블탭트리플탭텍스트단위선택escalation과단일tap즉시배치재판정.md)).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TapChain.kt:TapNote` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TapChain.kt:nextTapCount` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TapChain.kt:MAX_TAP_COUNT` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TapChain.kt:DOUBLE_TAP_SLOP_DP` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureContext.kt:tapCount` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureAction.kt:TextMultiTap`

---

## 11. 입력 모드와 진입 라우팅 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/typen/presentation/input/InputMode.kt:InputMode`

### 11.1 입력 모드 · 모드 전환 정책 · 진입 라우팅 [계약]

**입력 모드** — `TextInput` · `ShapeDrawing` · `Lasso` 3종이다. element(도형 · 이미지) 단일 선택 · 조작은 별도 모드가 아니라 `TextInput` 에서 hit 우선으로 흡수된다(§5.3). `Lasso`(올가미 모드)에서는 선택이 올가미 결과로만 생긴다 — 그 선택의 조작은 손가락이 한다([ADR-0298](../../Decisions/ADR-0298-올가미는입력모드이고올가미모드에서스타일러스는언제나올가미를그리며선택조작은손가락이한다.md), [Editor Spec](../editor/editor-spec.md) §38.2). 상태 소유자는 Editor 화면이다 — 화면이 저장 가능한 상태로 보유하고, 저장 복원은 인식할 수 없는 값을 `TextInput` 으로 되돌린다. ViewModel · domain 은 입력 모드를 보유하지 않는다.

**모드 전환 정책** — `ModeSelectionGuard.shouldDeselectOnEnter(mode)` 는 진입한 모드가 `TextInput` 이 아니면 참이다. 화면은 입력 모드 변화를 키로 한 효과 하나에서 이 술어가 참일 때 element 선택을 해제한다 — 모드를 바꾸는 곳이 여럿이어도 같은 정책이 한 번 적용된다. 올가미 모드를 떠나는 전이는 그 모드에서 만든 묶음 선택과 단일 선택을 함께 푼다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §12.4). 텍스트 선택의 소거는 이 정책 밖이다([Editor Spec](../editor/editor-spec.md) §24.5 "`InputMode` 전환" 행).

**도형 도구의 1회성 무장** — `ShapeDrawing` 은 도형 하나를 그리면 풀려 `TextInput` 으로 돌아간다. `ShapeToolRelease.shouldRelease(previousCompleted, completed, mode)` 는 도형 그리기 완결 횟수가 직전 관찰값보다 늘었고 모드가 `ShapeDrawing` 일 때만 참이다 — 완결은 손을 떼어 그리기를 마친 것(확정 · 너무 작음 폐기 · 확정 실패 복귀)이고, 취소(두 번째 손가락 핸드오프 · 시스템 터치 취소 · 입력 코루틴 취소)는 완결이 아니라 무장을 소비하지 않는다([ADR-0210](../../Decisions/ADR-0210-도형도구1회성무장의그리기완결소비와취소유지.md)). 완결 횟수의 정본은 [Shape Spec](../shape/shape-spec.md) §4.2, 해제 효과의 결선은 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §12.4 다.

**진입 라우팅** — 어댑터는 gesture 의 첫 down 에서 컨텍스트를 굳힌 뒤(§5) 그 down 을 엔진 `Idle` 에 `PointerDown` 으로 넣고, 진입 전이가 낸 상태로 경로를 고른다. 경로를 가르는 판정은 엔진의 `Idle` `PointerDown` 7갈래(§6.2) 하나이고, 어댑터는 고른 경로를 실행할 뿐이다 — 포인터 종류는 실행 인자(지우개 입력의 지우개 끝 설정 · 손가락 펜 손가락의 판정 추적기)를 고를 때만 본다([ADR-0261](../../Decisions/ADR-0261-제스처진입판정은엔진의대기상태누르기전이하나가내리고그리기진행은그리기경로가소유한다.md)). 단 첫 프레임에 이미 세는 Touch 포인터(§4.2)가 2개 이상이면(배치 모드 포함) 진입 라우팅보다 먼저 그 프레임을 엔진 `Idle` 에 `MultiFingerMove` 로 넣어 `ZoomPan` 으로 간다 — 정상 입력 스트림에서는 생기지 않는 방어 경로다(§6.4).

| # | 진입 갈래(§6.2 — 첫 매칭) | 진입 상태 | 경로와 실행 |
|---|---|---|---|
| 1 | 포인터 종류가 `Eraser`(지우개 입력 — 스타일러스 지우개 끝, 또는 접촉 시작에 측면 버튼(`BUTTON_STYLUS_PRIMARY`)을 누른 스타일러스. 첫 down 에서 한 번 해상하고 획 도중 버튼 변화는 보지 않는다) ∧ 배치 모드 아님 | `Handwriting` | 텍스트 선택을 접고 지우개 경로 — 펜 설정 · 입력 모드와 무관하게 **지우개 끝 설정**(지금 지우개를 고르면 적용될 크기 · 필압 반영)으로 지운다. 도형 도구가 무장돼 있어도 지우고 무장은 그대로다([ADR-0209](../../Decisions/ADR-0209-스타일러스지우개끝의입력모드우선과지우개도구설정.md)) |
| 2 | 입력 모드가 `ShapeDrawing` ∧ 도형 ViewModel 배선 | `ShapeDrawing` | 도형 그리기 경로 — 지우개 입력 외 포인터 종류 무관 |
| 2′ | 입력 모드가 `Lasso` | `Lassoing` · `SingleTouch` · `Idle` | 스타일러스는 언제나 올가미 경로(현재 선택 위에서 시작해도 새 올가미 — 판정 추적기 없음, 길게 눌러도 메뉴 없음). 손가락은 현재 선택 위(`Bundle` · 선택된 `Element`)면 hit 를 굳힌 엔진 펌프(조작 · 메뉴), 그 밖이면 판정 추적기를 붙인 올가미 경로 — tap · 점은 아무것도 고르지 않는 올가미, 정지 long-press 는 경로를 거두고 붙여넣기 메뉴 요청([Editor Spec](../editor/editor-spec.md) §38.6). 그 밖 포인터는 처리하지 않는다. 텍스트 선택을 접는다 |
| 3 | 배치 모드(대기 이미지 있음 — 첫 down 에서 provider 로 1회 읽는다) | `ImagePlacing` | 엔진 펌프 — 포인터 종류와 무관하게 누른 곳에 배치한다(§7.1 `PlacementStart`) |
| 4 | 포인터 종류가 `Stylus`, 또는 `Touch` ∧ 손가락-펜 설정 ∧ hit 가 직행 대상이 아님 | `Handwriting` | 텍스트 선택을 접고([Editor Spec](../editor/editor-spec.md) §24.5 "잉크 스트로크 시작" 행 — [ADR-0080](../../Decisions/ADR-0080-텍스트선택수명의맥락이탈트리거확장.md)) 손글씨 경로(현재 펜 설정). 펜 설정이 지우개면 지우개 경로. 손가락-펜 손가락은 판정 추적기를 붙인다 — 판정과 넘기기는 §17 |
| 5 | 포인터 종류가 `Touch` | `SingleTouch` | hit 를 굳힌 엔진 펌프 — 손가락-펜 꺼짐 손가락과, 손가락-펜 손가락 중 텍스트 선택 핸들 · 선택된 element 위 down(직행 — 선택을 접지 않는다, §17) |
| 6 | 그 밖(`Mouse` · `Unknown`) | `Idle` | 처리하지 않는다 — 포인터가 남아 있으면 잔여 대기(§8.5 d) |

**배치 모드** — 배치 모드에서는 1 이 성립하지 않고 4 · 5 · 6 은 3 보다 뒤라 닿지 않는다. 2′ 는 3 보다 먼저 서지만, 배치 모드에 들어가면 화면이 입력 모드를 `TextInput` 으로 되돌리므로 함께 성립하지 않는다. 스타일러스 · 지우개 입력 · 손가락-펜 · 마우스도 3 이 받는다. 2 는 3 보다 먼저 서지만, 배치 모드에 들어가면 화면이 입력 모드를 `TextInput` 으로 되돌리므로 2 와 3 이 함께 성립하는 down 은 production 에서 지속되지 않는다([Image Spec](../image/image-spec.md) §12.3). 배치 모드에서는 텍스트 선택을 접는 1 · 4 의 예외도 일어나지 않는다.

그리기 경로(1 · 2 · 2′ · 4)의 시작 게이트(네 경로가 그리기 루프의 같은 게이트를 쓴다 — 올가미 손가락은 게이트 미통과 처분을 시작 창 동안 미룬다, §9.2) · owner 사상 · 지우기는 [Handwriting Spec](../handwriting/handwriting-spec.md) §4.3 · [Shape Spec](../shape/shape-spec.md) §4.4 이고, 그 경로의 두 번째 손가락은 §9.2 의 핸드오프, 일찍 끝난 뒤 남은 손가락은 §8.5 다.

**Touch 전용** — 스타일러스 · 지우개 입력 포인터는 진입 갈래 1 · 4(도형 도구면 2, 올가미 모드면 2′ 의 올가미)에서 그리기 경로로 가므로 엔진의 의도 판정에 닿지 않는다(배치 모드는 예외 — 위). 올가미 모드의 선택 조작 · 메뉴도 손가락 표면이다 — 스타일러스는 선택 위에서도 올가미를 그린다. 텍스트 선택 핸들 grab · element 선택 · 조작 · pan · long-press 는 손가락 조작 표면이다. 손가락 펜 켬의 손가락도 직행 hit · 짧은 tap · 정지 long-press 로 이 표면에 닿는다(§17) — 한 손가락 이동은 잉크라 pan 이 아니다(§8.5 c 의 잔여 이동은 예외).

**마우스의 현행** — 마우스 포인터(키보드 커버 터치패드 포함)는 진입 갈래 6 에서 처리하지 않는다 — 캔버스 위 클릭 · 끌기로 caret 을 놓거나 화면을 옮길 수 없다(버튼을 누른 채 두 손가락이 닿으면 pinch — §8.5 d). 도형 도구가 무장돼 있으면 2 에서 도형을 그린다. 배치 모드에서는 무시되지 않고 클릭한 곳에 이미지를 배치한다. 지원은 §16 [목표 설계]다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/input/InputMode.kt:TextInput` · `app/src/main/java/com/starpiece/typen/presentation/input/InputMode.kt:ShapeDrawing` · `app/src/main/java/com/starpiece/typen/presentation/input/InputMode.kt:Lasso` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/LassoInputHandler.kt:LassoInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:runDrawing` · `app/src/main/java/com/starpiece/typen/presentation/input/ModeSelectionGuard.kt:shouldDeselectOnEnter` · `app/src/main/java/com/starpiece/typen/presentation/input/ShapeToolRelease.kt:shouldRelease` · `app/src/main/java/com/starpiece/typen/presentation/compose/toolbar/PenToolMemory.kt:eraserTipConfig` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorToolState.kt:InputModeSaver` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromIdle` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PenInputHandler.kt:PenInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureBoundaryConversions.kt:resolveInputPointerKind` · `app/src/test/java/com/starpiece/typen/presentation/compose/screens/layers/EntryRoutingTest.kt:EntryRoutingTest`

### 11.2 포인터 종류 정책 [계약]

| 포인터 | 처분 |
|---|---|
| 손가락(Touch) | 올가미 모드면 현재 선택 위는 그 조작 · 메뉴, 그 밖은 올가미(손가락-펜 설정 무관 — §11.1 갈래 2′). 그 밖 모드에서 손가락-펜 꺼짐이면 엔진의 의도 판정(tap · long-press · pan · element 조작 · 선택 드래그), 켬이면 손글씨 — 단 짧은 tap · 정지 long-press · 텍스트 선택 핸들 · 선택된 element 위 down 은 손가락 조작으로 돌아간다(§17). 도형 도구 무장이면 손가락-펜과 무관하게 도형. 두 손가락 판정에서 세는 유일한 종류다(§4.2) — 단 스타일러스 · 지우개 입력이 눌린 동안은 세지 않는다. 손가락으로 그리는 중 두 번째 손가락은 시작 창 안일 때만 확대 · 이동으로 넘어가고(올가미는 시간만 — 페이지 밖에서 시작해도 같다), 그 뒤에는 무시된다(§9.2) |
| 손바닥 | 플랫폼은 손바닥을 Touch 로 보낸다(기기의 손바닥 거부가 걸러내지 못했을 때). 스타일러스 · 지우개 입력이 눌린 동안은 손바닥을 세지 않아 획이 이어지고 위치에도 섞이지 않는다. 손가락 조작 중에는 손가락과 같이 센다 — 손가락으로 그리는 중이면 시작 창 밖의 손바닥은 무시된다 |
| 스타일러스 펜 끝(Stylus) | 손글씨(도형 도구 무장이면 도형, 올가미 모드면 언제나 올가미). 펜이 눌린 동안 닿은 손가락은 세지 않는다 — 획 · 도형 · 배치 끌기를 손가락이 빼앗지 않는다. 손가락 조작 중 닿은 펜은 두 손가락으로 세지 않는다 |
| 스타일러스 지우개 끝(Eraser) | 펜 설정 · 입력 모드와 무관하게 지우개 끝 설정으로 지운다(§11.1 진입 갈래 1). 배치 모드에서만 다른 포인터처럼 배치한다. 눌린 동안 손가락은 세지 않는다 |
| 측면 버튼을 누른 스타일러스 | 접촉 시작에 측면 버튼(`BUTTON_STYLUS_PRIMARY`)이 눌려 있으면 지우개 끝과 같다(지우개 입력 — `PointerKind.Eraser`). 둘째 버튼은 보지 않고, 획 도중 누름 · 뗌으로는 바뀌지 않는다 |
| 마우스 · 키보드 커버 터치패드(Mouse) | 현행 처리하지 않는다(§11.1 진입 갈래 6 · 도형 도구 무장이면 도형 · 배치 모드는 배치). 지원은 §16 [목표 설계] |
| 그 밖(Unknown) | 마우스와 같다 |

확정 근거: 지우개 끝이 달린 스타일러스 · 측면 버튼으로 지우는 스타일러스와 키보드 커버 터치패드를 지원 대상 입력 장치로 둔다는 사용자 확정 결정 · 두 손가락 판정은 Touch 수로만 하고 스타일러스가 눌린 동안 손가락은 세지 않는다는 결정([ADR-0207](../../Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md)) · 지우개 끝은 입력 모드보다 먼저라는 결정([ADR-0209](../../Decisions/ADR-0209-스타일러스지우개끝의입력모드우선과지우개도구설정.md)).

코드 대응: `app/src/main/java/com/starpiece/typen/domain/common/input/PointerKind.kt:PointerKind` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureBoundaryConversions.kt:resolveInputPointerKind` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PointerTally.kt:countedTouchCount` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer`

---

## 12. 확장 경계 [목표 설계]

엔진이 새 입력 소스를 전면 재설계 없이 흡수하도록 두는 세 경계다([ADR-0014](../../Decisions/ADR-0014-제스처엔진presentation귀속.md) Decision Outcome 의 OCP 경계).

1. **출력 어휘는 입력 소스를 모른다** — `GestureAction` 은 터치 · 펜 · 마우스를 구분하지 않고 의도만 싣는다. 새 입력 소스는 어댑터가 흡수한다.
2. **viewport 입력은 손가락 개수가 아니라 의도로 격리한다** — viewport 조작은 "몇 손가락인가" 가 아니라 "viewport 를 옮기려 한다" 로 판정 · 산출된다.
3. **컨텍스트 메뉴 트리거는 보조 액션으로 추상한다** — 메뉴 표출은 트리거(long-press)와 분리된 액션 신호다.

현행과의 관계: 1 과 3 은 성립한다(액션은 포인터 종류를 싣지 않고, `ElementContextMenu` · `ElementDeselect` 가 보조 액션이다). 2 는 출력에서만 성립한다 — `ViewportTransform` 은 무게중심 · 배율 · 이동량만 실어 한 손가락 pan 과 두 손가락 pinch 가 같은 액션이지만, 입력 이벤트 `MultiFingerMove` 와 어댑터의 분류(§4.2)는 세는 Touch 포인터 수로 정해진다.

---

## 13. 모듈 용어 [계약]

| 용어 | 정의 (이 컨텍스트에서의 의미) | 코드 대응 |
|---|---|---|
| grab base | down 시점에 한 번 굳힌 element 조작의 기준점 `(PageId, PointEMU)` — 두 성분이 같은 좌표계 쌍이다(INV-G8) | `app/src/main/java/com/starpiece/typen/presentation/gesture/GrabBase.kt:GrabBase` |
| 진입 라우팅 | 어댑터가 첫 down 을 엔진 `Idle` 에 넣고 진입 전이가 낸 상태로 경로(지우개 · 도형 · 올가미 · 손글씨 경로, 엔진 펌프, 무시)를 고르는 것(§11.1) — 경로 판정은 엔진의 `Idle` `PointerDown` 7갈래(§6.2) 하나이고 어댑터는 실행만 한다 | `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:fromIdle` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer` |
| 진행 상태 | 2-finger 승격 · 취소 때 종료 액션을 요구하는 상태 — `Handwriting` · `ShapeDrawing` · `Lassoing` · `ElementManipulating` · `SelectionDragging` · `ImagePlacing`. 상태별 종료 액션은 종료 액션 표 하나가 정한다(§9.1) | `app/src/main/java/com/starpiece/typen/presentation/gesture/ProgressTermination.kt:actionsFor` |
| terminal 액션 | 산출하면 그 전이가 `Idle` 로 끝나는 액션 12종(INV-G12) — 2-finger 승격의 종료 액션은 예외로 `ZoomPan` 에 머문다 | `app/src/test/java/com/starpiece/typen/presentation/gesture/GestureInvariantTest.kt:GestureInvariantTest` |
| 2-펌프 | long-press deadline 으로 감싼 첫 펌프와 deadline 밖 둘째 펌프로 나눈 입력 펌프(§8.1) | `app/src/main/java/com/starpiece/typen/presentation/gesture/PumpDecision.kt:PumpPhase` |
| tap 사슬 | 연속 tap 의 누적 횟수와 사슬 첫 tap 의 해석 문서를 gesture 사이에 이어 가는 어댑터 상태(§10) — 엔진은 그 결과인 `tapCount` 정수만 안다 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TapChain.kt:TapChain` |
| 액션 라우터 | 엔진이 낸 액션을 처리기에 나눠 주고 입력 소비를 정하는 어댑터의 분기 하나(§1.1 · §7.1) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureActionRouter.kt:GestureActionRouter` |
| 처리기 | 책임 하나의 실행을 맡는 어댑터 부품 — 텍스트 · element · 올가미 · 이미지 배치 · 펜 · 지우개 · 도형. 서로를 모르고 플랫폼 포인터 이벤트를 받지 않는다(§1.1) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextInputHandler.kt:TextInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ElementInputHandler.kt:ElementInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/LassoInputHandler.kt:LassoInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PlacementInputHandler.kt:PlacementInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PenInputHandler.kt:PenInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EraserInputHandler.kt:EraserInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ShapeInputHandler.kt:ShapeInputHandler` |
| 그리기 루프 | 네 그리기 경로가 함께 쓰는 이벤트 루프(§9.2) — 프레임을 보는 순서가 이 한 곳에 있다 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:runDrawing` |
| 어댑터 상주 판정 | 엔진 밖, 입력 어댑터 안에서 내려지는 판정 — §1.2 목록 13항 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer` |
| 배치 세션 | 배치 누르기 한 번의 어댑터 상태 — 누르기가 페이지 안이었는지(활성)와 마지막 고스트 점. 엔진의 배치 액션 4종을 콜백으로 옮긴다(§7.1) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureSession.kt:PlacementGestureSession` |
| 시스템 터치 취소 | 플랫폼이 진행 중 포인터를 취소한 것 — Compose 가 "모든 포인터가 떨어졌고 그 떨어짐이 이미 소비됨" 이벤트로 합성해 보낸다. 어댑터가 `Cancel` 로 분류해 진행 중 조작을 확정하지 않는다(§4.3). 선택 드래그의 어댑터 생산 `Cancel`(§4.2 ⓐ ⓑ) · 입력 코루틴 취소(§9.1)와 다르다 | `app/src/main/java/com/starpiece/typen/core/ui/util/SystemPointerCancel.kt:isSystemPointerCancel` |
| 주축 · 교차축 | 페이지 배열 축(상하 · 좌우)에서 페이지가 이어지는 축과 그에 직교하는 축 — 상하 배열은 주축 Y · 교차축 X, 좌우 배열은 그 반대다. **문서 주축 범위 밖**은 페이지 hit 이 실패하는 곳(§5.3 3단계)이고, **교차축 회색**은 hit 은 성립하나 작은 페이지 옆이라 페이지 사각형 밖인 곳이고, **페이지 간격**은 이웃한 두 페이지 사이라 hit 은 성립하나(간격 중간점 기준 가까운 페이지) 페이지 사각형 밖인 곳이다. **주축 band** 는 주축 위치로만 고른 페이지다(교차축 회색이어도 그 줄의 페이지, 간격이면 가까운 페이지). 정의 정본: [Overview](../../Overview.md) §5.6 | `app/src/main/java/com/starpiece/typen/viewport/PageFlowAxis.kt:PageFlowAxis` |
| 잔여 대기 | gesture 의 의도 조작이 끝났는데 손가락이 남아 있는 상태 `Lingering` — 두 손가락(세는 Touch 2개 이상)은 viewport 승격, 한 손가락 잔여 이동은 pan 대상일 때만 pan(§8.5) | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt:Lingering` |
| 추적 포인터 | 이 gesture 의 첫 down 포인터 — 위치 · 손 뗌을 이 포인터에서 읽고, 그리기 경로는 필압도 이 포인터에서 읽는다(§4.1 · §4.2) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PointerTally.kt:trackedChange` |
| 남은 포인터 수 | 눌린 Touch 포인터 수 + 추적 포인터가 비-Touch 로 눌려 있으면 1 — 0 이면 손 뗌, 1 이상이면 잔여 펌프를 열 수 있다(§4.2 · §8.5) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PointerTally.kt:remainingPointerCount` |
| 핸드오프 | 그리기 경로가 두 번째 손가락 프레임(손가락으로 그리는 중이면 시작 창 안)을 돌려주고, 어댑터가 진입 판정이 낸 그리기 상태와 그 프레임으로 엔진 펌프를 여는 것(§9.2) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:DrawPathEnd` |
| 지우개 끝 설정 | 지우개 입력(스타일러스 지우개 끝 · 측면 버튼을 누른 스타일러스)이 쓰는 지우개 설정 — 지금 지우개를 고르면 적용될 크기 · 필압 반영(§11.1). 산출 · 전달의 정본은 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §17.3 | `app/src/main/java/com/starpiece/typen/presentation/compose/toolbar/PenToolMemory.kt:eraserTipConfig` |
| 시작 창 | 손가락 그리기에서 두 번째 손가락을 viewport 로 넘기는 구간 — 첫 down 뒤 `DrawingYieldWindow.WINDOW_MILLIS` 이내(값은 §9.2) ∧ 그리는 손가락이 touch slop 을 넘지 않음(올가미 경로는 시간만), 한 번 닫히면 다시 열리지 않는다(§9.2) | `app/src/main/java/com/starpiece/typen/presentation/gesture/DrawingYieldWindow.kt:DrawingYieldWindow` |
| 지우개 입력 | `PointerKind.Eraser` — 스타일러스 지우개 끝, 또는 접촉 시작에 측면 버튼을 누른 스타일러스(§11.1 진입 갈래 1) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureBoundaryConversions.kt:resolveInputPointerKind` |
| 세는 Touch | 두 손가락 판정이 세는 Touch 포인터 수 — 눌린 Touch 포인터 수, 단 추적 포인터가 스타일러스 · 지우개 입력으로 눌린 동안 0(§4.2) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PointerTally.kt:countedTouchCount` |
| 판정 대기 | 손가락 펜 켬의 손가락 그리기에서 잉크 · 점 · tap · long-press 가 아직 정해지지 않은 구간 — 잉크는 그리고, 손가락 지우개는 지우기를 미룬다(§17) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:FingerPenJudge` |
| 직행 | 손가락 펜 켬의 손가락 down 이 텍스트 선택 핸들 · 선택된 element 위라 판정 없이 엔진 경로로 가는 것(§17) | `app/src/main/java/com/starpiece/typen/presentation/gesture/FingerPenTouch.kt:routesToEngine` |
| 거둠 | 손가락 펜 판정이 tap · long-press 로 나 그리던 획 · 지우개 커서를 문서에 남기지 않고 지우는 것 — 놓음(확정 · 취소)이 아니라 IME 세션을 끄지 않는다(§17). 두 번째 손가락 · 시스템 터치 취소 · 입력 코루틴 취소의 획 · 커서 취소는 거둠이 아니라 놓음이다 | `app/src/main/java/com/starpiece/typen/application/viewmodel/HandwritingViewModel.kt:withdrawLiveStroke` |
| 올가미 모드 | 입력 모드 `Lasso` — 스타일러스는 언제나 올가미, 손가락은 현재 선택 위면 그 조작 · 메뉴, 그 밖은 올가미(§11.1 갈래 2′) | `app/src/main/java/com/starpiece/typen/presentation/input/InputMode.kt:Lasso` |
| 올가미 경로 | 진입 갈래 2′ 의 `Lassoing` 이 고르는 그리기 경로 — 소유 페이지 기준 점을 누적해 미리보기에 내고, 손 뗌에서 판정하며, 손가락이면 판정 추적기로 tap · 점 · long-press 를 가른다. 시작 게이트 · 핸드오프는 다른 그리기 경로와 같고, 시작 창은 시간만 보며 게이트를 통과하지 못한 손가락의 처분은 창 동안 미룬다(§9.2) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/LassoInputHandler.kt:LassoInputHandler` |
| 묶음 hit | 올가미 모드 손가락 down 이 묶음 경계를 element 핸들 hit 반경만큼 넓힌 사각형 안 — `HitTarget.Bundle`(§5.2) | `app/src/main/java/com/starpiece/typen/presentation/gesture/HitTarget.kt:Bundle` |

---

## 14. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0010](../../Decisions/ADR-0010-element좌표owner페이지로컬EMU.md) | element geometry = owner page-local 절대 EMU | grab base 의 page-local EMU 좌표(INV-G7 · INV-G8) |
| [ADR-0011](../../Decisions/ADR-0011-가역Viewport변환계약.md) | 가역 Viewport 변환 계약 (keystone ①) | `ViewportTransform` 실행과 입력 역변환이 거치는 가역 변환(§7.1) — 정본 [Renderer Spec](../renderer/renderer-spec.md) §8.6 |
| [ADR-0012](../../Decisions/ADR-0012-명령dispatchSSoT.md) | 명령 dispatch SSoT (keystone ②) | 엔진은 판정만 하고 문서 변경은 실행처의 dispatch 로 수렴한다(§1.1 · §7.1) |
| [ADR-0013](../../Decisions/ADR-0013-ViewportCenterPivot채택.md) | Viewport center-pivot 채택 | `ViewportTransform` 의 zoom pivot 을 viewport 중앙 기준으로 보정하는 실행(§7.1) |
| [ADR-0014](../../Decisions/ADR-0014-제스처엔진presentation귀속.md) | 제스처 엔진 presentation 귀속 (판정 / 라우팅 / 실행 3단 분리) | 엔진의 배치 · 순수성(INV-G10) · 3단 분리(§1.1) · 확장 경계(§12)의 결정 근거. 이 결정이 근거로 든 "엔진이 `InputMode` 에 의존한다" 는 그 의존이 걸린 분기(`Idle` `PointerDown` 의 도형 갈래 — 진입 판정)가 production 에서 도달해 성립한다(§6.4 · §11.1) |
| [ADR-0024](../../Decisions/ADR-0024-gesture경로document신선도의provider승격.md) | gesture 경로 document 신선도의 provider 승격 | down 에 굳히는 것은 컨텍스트 8 필드뿐이고 문서 · viewport 는 실행 시점마다 provider 로 새로 읽는다(§5.1) |
| [ADR-0080](../../Decisions/ADR-0080-텍스트선택수명의맥락이탈트리거확장.md) | 텍스트 선택 수명의 맥락 이탈 트리거 확장 | 진입 라우팅의 손글씨 · 지우개 경로가 텍스트 선택을 접는 예외(§11.1) |
| [ADR-0081](../../Decisions/ADR-0081-element선택중본문longpress의해제후단어선택.md) | 요소 선택 중 본문 길게 누르기의 해제 후 단어 선택 | `TextWithElementSelected` hit 와 `[ElementDeselect, TextLongPress]` 순서(§5.2 · §7.2) |
| [ADR-0105](../../Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료.md) | IME 세션 활성 축 도입 | tap 실행의 통지와 페이지 밖 지점 선택의 무시(§7.1 · §7.3) — 세션 규칙 정본 [Editor Spec](../editor/editor-spec.md) §18.8. 판정으로 거둔 획 · 커서를 비활성 계기에서 빼는 부분은 [ADR-0214](../../Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) 로 부분 대체 |
| [ADR-0114](../../Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md) | 텍스트 선택 핸들 드래그 확장 모델과 드래그 중 메뉴 프레임 게이트 | `SelectionDragging` 상태 · `SelectionHandle` hit · 두 진입점 · 핸들 위 tap/long-press · 승격 · 취소 시 확장 유지(§8.3 · §8.4 · §9.1) |
| [ADR-0116](../../Decisions/ADR-0116-더블탭트리플탭텍스트단위선택escalation과단일tap즉시배치재판정.md) | 더블탭 · 트리플탭 텍스트 단위 선택 | tap 사슬 규칙, 판정기의 시간 비인지(`tapCount` 정수만), 핸들 위 다중 tap 의 Up 판정(§10). 단일 tap 즉시 배치의 수식 box 예외(§7.1 `TextTap`)는 [ADR-0290](../../Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) 이 부분 대체 |
| [ADR-0117](../../Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리.md) | 텍스트 선택 드래그의 뷰포트 가장자리 자동 스크롤 | tick 재주입(엔진은 tick 을 모른다)과 어댑터 viewport write 예외의 유일성(§4.2) |
| [ADR-0120](../../Decisions/ADR-0120-가장자리자동스크롤tick의시각을주입시계의실경과로.md) | 가장자리 자동 스크롤 tick 의 시각을 주입 시계의 실 경과로 | tick 재주입 프레임의 시각(§4.2) — 정본 [Renderer Spec](../renderer/renderer-spec.md) §22 |
| [ADR-0121](../../Decisions/ADR-0121-그리기지우기drag경로의ownerband구속과이탈프레임skip.md) | 그리기 · 지우기 drag 경로의 owner band 구속 | 진입 라우팅 뒤 그리기 경로의 지우기 이탈 프레임 처분 — 정본 [Handwriting Spec](../handwriting/handwriting-spec.md) §4.3 |
| [ADR-0122](../../Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md) | 선택 element 의 page-agnostic 조작 도달성 | hit 해상의 핸들 · 본체 재-grab 과 첫 선택의 페이지 사각형 한정(§5.3), grab base 의 owner 쌍(INV-G8) |
| [ADR-0127](../../Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트.md) | 그리기 drag 의 owner 기준 연속 사상 | 그리기 경로의 시작 게이트와 좌표 사상 — 정본 [Handwriting Spec](../handwriting/handwriting-spec.md) §4.3 · [Shape Spec](../shape/shape-spec.md) §4.4 |
| [ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) | 문서 위·아래 밖 포인터의 연속 좌표와 선택 핸들 도달성 | §5.3 1단계 핸들 판정이 문서 밖에서도 성립(본체 4단계는 3단계 뒤라 문서 안 한정 — 순서 무변경), `Empty` 행의 핸들 예외, §7.1 `PlacementMove` 가 문서 밖에서 가까운 끝 페이지로 이어지는 규칙(적용) |
| [ADR-0128](../../Decisions/ADR-0128-element선택chrome의화면dp고정과핸들겹침최근접판정.md) | element 선택 chrome 의 화면 dp 고정과 핸들 겹침 최근접 판정 | hit 해상 1 단계의 dp → EMU 환산과 최근접 판정(§5.3) — 규격 정본 [Editor Spec](../editor/editor-spec.md) §27 |
| [ADR-0133](../../Decisions/ADR-0133-첫선택hit의합성역순과선택가능후보한정.md) | 첫 선택 hit 의 합성 역순과 선택 가능 후보 한정 | hit 해상 5 단계(§5.3) — 후보 술어 정본 [Editor Spec](../editor/editor-spec.md) §28.4 |
| [ADR-0165](../../Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) | 이미지 삽입의 탭 배치 모드와 누른 페이지 대상 | 상태 `ImagePlacing` · 배치 액션 4종 · 컨텍스트 `placementActive`(§5.1 · §6 · §7.1), 배치 모드의 진입 갈래 순서(§11.1), 2-finger 승격의 고스트 거두기와 배치 모드 유지(§9.1 — 5항 중 스타일러스 · 지우개 입력으로 끄는 경우는 [ADR-0207](../../Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md) 로 부분 대체: 손가락을 세지 않는다), 페이지 밖 누르기 무시(§7.1) — 배치 규칙 정본 [Image Spec](../image/image-spec.md) §12 |
| [ADR-0174](../../Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md) | 시스템 터치 취소의 진행 조작 비확정과 소비 표지 단일 판별 | §4.3 사상(시스템 취소 = `Cancel` · 그리기 경로 취소), §4.2 분류 순서와 `Cancel` 생산 3조건, §6.2 · §6.4 도달성, §9.1 취소 문단, §1.2 10항 |
| [ADR-0149](../../Decisions/ADR-0149-제스처판정규칙의제스처Spec소유와어댑터상주판정공시.md) | 제스처 판정 규칙의 제스처 Spec 소유와 어댑터 상주 판정 공시 | 본 문서의 범위(판정 규칙 · 엔진-어댑터 경계 계약) · 어댑터 상주 판정 목록(§1.2) · 전이표 소유(§6.2) · 도달성 공시(§6.4) |
| [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) | 페이지 배열 축(상하 · 좌우)의 선택 · 영속 · 전환 | 페이지 hit 실패 · 페이지 사각형 밖 · 배치 band 가 축 이름이 아니라 주축 · 교차축으로 서술되는 근거(§5.2 `Empty` · §5.3 · §7.1 `TextTap` · `PlacementStart` · `PlacementMove` · §8 그리기 시작 게이트) — 좌우 배열은 상하 배열의 거울이다. 축이 바뀌면 어댑터의 입력 세션이 다시 시작된다(입력 모드 변경과 같은 처분). 엔진 상태 기계 · 액션 어휘는 축을 모른다 |
| [ADR-0207](../../Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md) | 다중 포인터 판정의 Touch 포인터 수 기준 | §4.2 펌프 프레임 분류(세는 Touch — 스타일러스 · 지우개 입력 중 손가락 제외 · 추적 포인터 · 남은 포인터 수), §8.5 e 귀결, §9.1 포인터 종류, §11.2 정책 표, §1.2 12항. [ADR-0165](../../Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) 5항의 스타일러스 · 지우개 입력 끌기 부분을 부분 대체 |
| [ADR-0208](../../Decisions/ADR-0208-그리기경로와조기종결뒤남은포인터의엔진승격양보.md) | 그리기 경로와 조기 종결 뒤 남은 포인터의 엔진 승격 양보 | §9.2 시작 창 · 핸드오프 · 창 밖 무시 · 손가락 지우개 지우기 지연(양보 · 취소 폐기 — 재생 시점은 [ADR-0214](../../Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) 로 부분 대체: 창 닫힘이 아니라 판정), §8.5 잔여 대기 · 상태 `Lingering`(§6), §6.4 도달성, §7.1 취소 2종 실행, INV-G9(현행 INV-G11), §1.2 2 · 8 · 11항 |
| [ADR-0209](../../Decisions/ADR-0209-스타일러스지우개끝의입력모드우선과지우개도구설정.md) | 스타일러스 지우개 끝의 입력 모드 우선과 지우개 도구 설정 | §11.1 진입 갈래 1행(지우개 입력 — 지우개 끝 · 측면 버튼), §2.1 `PointerKind` 해상, `Idle` 2 갈래(§6.2), §11.2 정책 표 |
| [ADR-0210](../../Decisions/ADR-0210-도형도구1회성무장의그리기완결소비와취소유지.md) | 도형 도구 1회성 무장의 그리기 완결 소비와 취소 유지 | §11.1 도형 도구의 1회성 무장(`ShapeToolRelease`) — 완결 횟수 정본 [Shape Spec](../shape/shape-spec.md) §4.2 |
| [ADR-0214](../../Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) | 손가락 펜 손가락의 시간 · 거리 의도 판정 | §17 판정표 · 잉크 즉시 표시와 거둠 · 직행 · 손가락 지우개 · 거둠은 놓음 아님, §5.2 `selected`, §6.2 · §6.4 `Idle` 4 갈래, §8.2 · §8.5 c, §9.2 지우개 재생 시점, §10 사슬 갱신, §11 진입 라우팅 · 포인터 정책, §1.2 13항 |
| [ADR-0261](../../Decisions/ADR-0261-제스처진입판정은엔진의대기상태누르기전이하나가내리고그리기진행은그리기경로가소유한다.md) | 제스처 진입 판정은 엔진의 대기 상태 누르기 전이 하나가 내리고 그리기 진행은 그리기 경로가 소유한다 | §11.1 진입 라우팅 · §6.2 `Idle` 진입 갈래(결정 당시 6갈래 — 올가미 갈래 2′ 는 ADR-0298)와 입력 계층의 경로 · §6.4 그리기 상태 셀 흡수 · §7.1 액션(결정 당시 22종) · §9.1 종료 액션 표 · §9.2 핸드오프의 진입 상태 · INV-G10 · INV-G11 · §1.2 1항 |
| [ADR-0273](../../Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md) | 편집형 칸 확정이 레이아웃을 바꾼 뒤의 텍스트 좌표 조작은 화면에 그려진 확정 전 레이아웃으로 위치를 해석한다 | §5.1 문서 provider 의 예외(한 번의 텍스트 조작이 칸 확정 훅 바로 앞에서 포착 — 손가락 펜 켬의 손가락은 잉크 경로 첫머리) · §17 넘겨받은 tap · long-press 의 해석 문서 · §10 tap 사슬이 잇는 사슬 첫 tap 의 해석 문서 — 해석 규칙 정본 [Editor Spec](../editor/editor-spec.md) §24.1 · §24.10 |
| [ADR-0276](../../Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md) | 이미지 자르기 모드의 회전은 crop rect 를 돌리고 이미지는 화면에 고정하며, crop rect 드래그는 source 안에서 옮긴다 | 컨텍스트 `cropSessionActive`(§5.1) · `SingleTouch` Timeout 의 자르기 세션 갈래(§6.2 · §6.3 · §8.2 · §8.5) · 첫 선택 후보에서 선택 중 element 제외(§5.3) |
| [ADR-0290](../../Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) | 수식 box 안 손가락 tap 은 caret 을 놓지 않고 그 수식의 편집 패널을 연다 | §7.1 `TextTap` 실행(수식 tap 분기) · `Deselect` 행(분기 없음) |
| [ADR-0297](../../Decisions/ADR-0297-지우개한번의문지르기를되돌리기한단위로묶는다.md) | 지우개 한 번의 문지르기를 되돌리기 한 단위로 묶는다 | §4.3 그리기 경로의 지우개 취소 — 이미 지운 획은 되살리지 않고 끝 확정으로 그 문지르기의 한 단위로 남는다 |
| [ADR-0298](../../Decisions/ADR-0298-올가미는입력모드이고올가미모드에서스타일러스는언제나올가미를그리며선택조작은손가락이한다.md) | 올가미는 입력 모드이고 올가미 모드에서 스타일러스는 언제나 올가미를 그리며 선택 조작은 손가락이 한다 | `Idle` 2′ 갈래 · `Lassoing` · `LassoCancel` · `Bundle` hit · 올가미 모드 `Element` 손 뗌 메뉴(§5.2 · §5.3 · §6 · §7.1 · §9 · §11.1 · §11.2), INV-G12 |
| [ADR-0300](../../Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) | 묶음 선택은 한 페이지 소유이며 이동은 비악화 벽과 포인터 기준 페이지 전환을 따르고 변경은 다건 원자 명령 하나다 | `BundleGrab` 실행의 묶음 이동 · 포인터 band 전환(§7.1) — 정본 [Editor Spec](../editor/editor-spec.md) §38.4 |
| [ADR-0305](../../Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md) | 올가미 경로의 시작 창은 시간만으로 닫고, 손가락의 페이지 밖 시작은 시작 창 동안 처분을 미룬다 | §9.2 시작 창(올가미 예외 — ADR-0208 결정 1 · 4 를 올가미 손가락에 한해 부분 대체) · §11.1 시작 게이트 처분 시점 · §17 손가락 행 · 용어 표 |
| [ADR-0310](../../Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 편집 화면의 이웃 페이지 사이에 간격을 두고, 간격 안 포인터는 가까운 페이지의 사각형 밖으로 처분한다 | §5.3 3단계 간격 hit · §7.1 `TextTap`(수식 질의 앞 사각형 밖 판정) · `PlacementStart` · `PlacementMove` 의 간격 처분, 주축 · 교차축 용어의 페이지 간격 |
| [ADR-0315](../../Decisions/ADR-0315-편집입력의실행은책임별처리기가하고액션라우터와그리기루프는하나씩이다.md) | 편집 입력의 실행은 책임별 처리기가 하고 액션 라우터와 그리기 루프는 하나씩이다 | §1.1 어댑터의 네 부분 · §7.1 액션 라우터 · §9.2 그리기 루프 |
| [ADR-0329](../../Decisions/ADR-0329-길이는단위마다값타입으로나타내고환산은그타입의멤버가맡는다.md) | 길이는 단위마다 값 타입으로 나타내고 환산은 그 타입의 멤버가 맡는다 | 엔진 어휘의 길이 타입(touch slop `Px` — §2.2 Outbound · INV-G10) |

---

## 15. 관련 코드 위치 [계약]

| 목적 | 경로 |
|---|---|
| 엔진 패키지 | `app/src/main/java/com/starpiece/typen/presentation/gesture/` |
| 판정 SAM · 기본 구현 | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureEngine.kt` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt` |
| 상태 · 이벤트 · 액션 어휘 | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureState.kt` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureEvent.kt` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureAction.kt` |
| 컨텍스트 · hit · grab base · 전이 결과 | `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureContext.kt` · `app/src/main/java/com/starpiece/typen/presentation/gesture/HitTarget.kt` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GrabBase.kt` · `app/src/main/java/com/starpiece/typen/presentation/gesture/GestureTransition.kt` |
| 진행 조작 종료 액션 표 · 펌프 종료 술어 | `app/src/main/java/com/starpiece/typen/presentation/gesture/ProgressTermination.kt` · `app/src/main/java/com/starpiece/typen/presentation/gesture/PumpDecision.kt` |
| 입력 모드 · 모드 전환 정책 · 도형 도구 해제 판정 | `app/src/main/java/com/starpiece/typen/presentation/input/InputMode.kt` · `app/src/main/java/com/starpiece/typen/presentation/input/ModeSelectionGuard.kt` · `app/src/main/java/com/starpiece/typen/presentation/input/ShapeToolRelease.kt` |
| 포인터 종류 | `app/src/main/java/com/starpiece/typen/domain/common/input/PointerKind.kt` |
| 경계 변환(플랫폼 입력 → 엔진 어휘) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureBoundaryConversions.kt` |
| 시스템 터치 취소 판별(화면 공용) | `app/src/main/java/com/starpiece/typen/core/ui/util/SystemPointerCancel.kt` |
| 입력 어댑터 패키지 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/` |
| 진입 라우팅 실행 · 잔여 펌프 · gesture 정리 구간 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt` |
| 펌프 · 이벤트 분류 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt` |
| 액션 라우터 · gesture 실행 상태 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureActionRouter.kt` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureSession.kt` |
| 그리기 루프 · 처리기 계약 · 손가락 판정 추적기 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt` |
| 처리기 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextInputHandler.kt` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ElementInputHandler.kt` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/LassoInputHandler.kt` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PlacementInputHandler.kt` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PenInputHandler.kt` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EraserInputHandler.kt` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ShapeInputHandler.kt` |
| 공통 자리 — 좌표 변환 · viewport 쓰기 · hit 해상 · tap 사슬 · 페이지 전환 추적 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ScreenPageMapping.kt` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputViewportWriter.kt` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputHitResolver.kt` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TapChain.kt` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PageBandTracker.kt` |
| 다중 포인터 셈법 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PointerTally.kt` |
| 시작 창 · slop 이동 술어(엔진과 공용) | `app/src/main/java/com/starpiece/typen/presentation/gesture/DrawingYieldWindow.kt` |
| 손가락 펜 손가락 판정 · 직행 술어 | `app/src/main/java/com/starpiece/typen/presentation/gesture/FingerPenTouch.kt` |
| 올가미 묶음 선택 · 이동(묶음 hit · 묶음 액션의 실행처) | `app/src/main/java/com/starpiece/typen/application/viewmodel/element/LassoSelectionController.kt` |

---

## 16. 마우스 포인터 지원 [목표 설계]

마우스 포인터(키보드 커버 터치패드 포함)는 **지원 대상 입력이다** — 캔버스 위 클릭 · 끌기가 무시되지 않는다. 클릭 · 끌기 · 휠 · 보조 버튼이 어떤 의도(caret 배치 · 텍스트 선택 · pan · element 조작)로 판정되는지는 아직 정하지 않았다. 현행은 §11.2 다.

확정 근거: 키보드 커버 터치패드를 지원 대상 입력 장치로 둔다는 사용자 확정 결정.

---

## 17. 손가락 펜 손가락의 의도 판정 [계약]

손가락을 펜으로 쓰는 설정이 켜지면 손가락은 펜이다. 다만 텍스트 · element 조작의 표면은 손가락뿐이라, 그리지 않은 짧은 누르기와 화면 위 조작물은 손가락 조작으로 돌려준다([ADR-0214](../../Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md)). 적용 대상은 손가락 펜 켬의 손가락 down 중 배치 모드 · 도형 도구 무장 · 올가미 모드(손가락 펜 설정과 무관하게 올가미 갈래가 먼저다 — §11.1 갈래 2′, 올가미 경로의 손가락 판정은 같은 판정표를 쓴다) · 지우개 입력 포인터가 아닌 것이다(§11.1 진입 갈래 4 · 5) — 스타일러스 · 손가락 펜 꺼짐 손가락 · 마우스는 무관하다.

**직행** — 어댑터는 먼저 hit 를 해상하고(§5.3) tap 사슬의 `tapCount` 를 판정해 컨텍스트를 굳힌다. hit 가 텍스트 선택 핸들이거나 이미 선택된 element(핸들 · 본체 — `Element.selected`)면 판정 없이 엔진 경로로 간다(`FingerPenTouch.routesToEngine`) — 손가락 펜 꺼짐 손가락과 같은 의도 판정이고, 잉크가 아니므로 텍스트 선택을 접지 않는다. 엔진의 `Idle` 4 갈래도 같은 술어로 이 hit 를 손글씨에서 뺀다(§6.2). 미선택 element 위 down 은 직행이 아니다 — 끌면 잉크다(그림 위 주석).

**판정 대기** — 그 밖의 down 은 텍스트 선택을 접고(잉크 스트로크 시작 — [Editor Spec](../editor/editor-spec.md) §24.5) 손글씨 경로(펜 설정이 지우개면 지우개 경로)로 간다. 잉크는 판정과 무관하게 down 에서 바로 그린다. 그리기 경로는 프레임마다 첫 down 기준 경과 · 이동 누적 · 손 뗌으로 다음 판정표를 위에서부터 적용하고, 한 번 정해지면 다시 판정하지 않는다(`FingerPenTouch.classify`).

| 조건 | 판정 |
|---|---|
| 첫 down 위치에서 touch slop 을 넘은 적이 있다(`movedBeyondSlop`) | 잉크 |
| 손 뗌 ∧ 경과 ≤ `TAP_MAX_MILLIS`(150 ms) | tap |
| 손 뗌(그 밖) | 점 |
| 경과 ≥ 기기 long-press 시간(`longPressTimeoutMillis` — 접근성 설정 반영) | long-press |
| 그 밖 | 대기 |

long-press 는 첫 down 기준 **절대 deadline** 이다 — 판정 대기 동안 그리기 경로는 다음 프레임을 남은 시간(기기 long-press 시간 − 마지막으로 본 프레임의 경과)까지만 기다리고, 그 안에 프레임이 오지 않으면 long-press 다. 남은 시간은 줄어들 뿐 늘지 않아 정지 hold 중 slop 이내 떨림이 deadline 을 재시작하지 않는다. 기기 long-press 시간이 150 ms 이하로 설정돼 있으면 정지 hold 는 손을 떼기 전에 long-press 가 된다(기기 설정이 먼저다).

프레임 처리 순서는 시작 창 갱신 → 시작 창 안 두 번째 손가락의 핸드오프(§9.2 — 판정보다 먼저) → 시스템 터치 취소(§4.3) → 판정 → 손 뗌 · 이동 처리다.

**판정별 처분**

| 판정 | 펜(손글씨) | 지우개 |
|---|---|---|
| 잉크 | 판정을 끝내고 그리기를 잇는다 | 미뤄 둔 지우기를 입력 순서대로 재생하고 이후 바로 지운다(§9.2) |
| 점 | 손 뗌 위치를 직전 점의 필압으로 획의 마지막 점으로 더한 뒤 확정한다 — 정지 중 프레임이 없어 점이 하나뿐이면 확정이 버리기 때문이다 | 미뤄 둔 지우기를 재생한 뒤 손 뗌 처리(콕 찍어 지우기) |
| tap | 그리던 획을 거두고 손 뗌 프레임을 **소비하지 않은 채** 넘긴다 | 미뤄 둔 지우기를 버리고 커서를 거둔 뒤 넘긴다 |
| long-press | 그리던 획을 거두고 넘긴다 | 미뤄 둔 지우기를 버리고 커서를 거둔 뒤 넘긴다 |

**넘겨받기** — tap 이면 어댑터는 `SingleTouch(down 위치)` 에서 그 손 뗌 프레임부터 펌프를 돌려 엔진의 `SingleTouch` `PointerUp` 규칙(§6.2 — caret 배치 · 다중 tap 단위 선택 · element 선택 · 해제)이 결과를 낸다. 손 뗌을 소비하면 펌프가 시스템 취소로 분류하므로(§4.2) 소비하지 않는다. long-press 면 같은 `SingleTouch` 에 `Timeout` 을 넣어 §8.2 와 같이 처리한다 — 단어 선택 · 메뉴, 이어 끌면 선택 확장(§8.3), arm 이 성립하지 않으면 잔여 대기(§8.5 c — pan 대상). 두 경우 모두 down 에서 굳힌 컨텍스트(hit · `tapCount`)를 쓰고, 마무리는 엔진 경로와 같아 tap 사슬을 갱신한다(§10). 넘겨받은 tap · 해제 tap · long-press 의 위치는 잉크 경로 첫머리가 편집형 칸 확정 훅 바로 앞에서 잡은 문서 — 손가락이 닿은 순간 화면에 그려진 문서 — 로 해석하고, tap 사슬에도 그 문서가 남는다 — 사슬을 이은 down 의 다중 tap 은 엔진 경로와 같이 사슬 첫 tap 의 문서를 잇는다(§10 · §5.1 · [ADR-0273](../../Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md)). tap · long-press 의 결과 규칙은 엔진 하나다 — 어댑터는 판정 결과를 엔진 이벤트로 옮길 뿐이다. 거둠 · 반환 · 엔진 처리 사이에 대기 지점이 없다.

**거둠은 놓음이 아니다** — 거둔 획 · 커서는 문서에 아무것도 남기지 않고, IME 세션 비활성 계기(획 놓음 · 지우개 커서 소멸)로 세지 않는다 — 같은 gesture 의 tap · long-press 가 켠 세션과 만든 선택이 그대로다. 세는 규칙의 정본은 [Handwriting Spec](../handwriting/handwriting-spec.md) §4.3(API 는 §2.8), 화면의 관측 결선은 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §13.3, 세션 규칙의 정본은 [Editor Spec](../editor/editor-spec.md) §18.8 이다.

**범위 밖** — 한 손가락 이동은 잉크다. 손가락 펜 켬에서 한 손가락 pan 은 §8.5 c 의 잔여 이동뿐이고, 화면 이동은 두 손가락으로 한다(§9.2). 시작 창 · 핸드오프 · 창 밖 두 번째 손가락 무시는 그대로다. 그리기 시작 게이트(페이지 사각형 밖 down · 문서 밖 down)에서 끝난 gesture 는 판정하지 않는다(§8.5 e).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/gesture/FingerPenTouch.kt:FingerPenTouch` · `app/src/main/java/com/starpiece/typen/presentation/gesture/FingerPenTouch.kt:classify` · `app/src/main/java/com/starpiece/typen/presentation/gesture/FingerPenTouch.kt:routesToEngine` · `app/src/main/java/com/starpiece/typen/presentation/gesture/FingerPenTouch.kt:TAP_MAX_MILLIS` · `app/src/main/java/com/starpiece/typen/presentation/gesture/DefaultGestureEngine.kt:isHandwriting` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:FingerPenJudge` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:DrawPathEnd` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt:runDrawing` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PenInputHandler.kt:PenInputHandler` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EraserInputHandler.kt:EraserInputHandler` · `app/src/test/java/com/starpiece/typen/presentation/gesture/FingerPenTouchTest.kt:FingerPenTouchTest` · `app/src/test/java/com/starpiece/typen/presentation/compose/screens/layers/FingerPenGestureRoutingTest.kt:FingerPenGestureRoutingTest`
