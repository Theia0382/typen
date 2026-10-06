# ADR-0196: 편집 창 focus 진입의 IME 기본 소유자 리다이렉트 — 앱 바와 Editor 화면을 함께 감싸는 focus 그룹에서 Compose focus 가 빈 상태의 첫 진입을 재획득과 같은 판정식으로 IME 기본 소유자에게 동기 배정하고, 양보 중이면 진입을 취소한다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-06 |
| 이슈 | DOCUNOTE-289 |
| 관련 모듈 | Text Editor (Editor 화면 focus 계약), UI 조립 (편집 진입 호스트 · 앱 바 · Editor 화면) |
| 대체 | — (supersede 아님. [ADR-0022](/Docs/Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화) 의 재획득 규약 · 판정식 · 양보 집계는 바꾸지 않고, 같은 판정식을 빈 focus 상태의 진입에 동기로 적용한다. ADR-0022 가 조건화 대상에서 뺀 두 경로(화면 진입 시 최초 점유 · 캔버스 tap 회수)는 도달 가능한 모든 상태에서 거동이 같다 — Context 말미. [ADR-0105](/Docs/Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료) 의 비활성 세션 Tab 1 프레임 착지와 [ADR-0118](/Docs/Decisions/ADR-0118-IME세션활성전이의지연focus요청과편집재개tap의서식의도보존) 의 활성 전이 focus 요청 시점은 무변경) |

## Context

Editor 화면은 보이지 않는 1 dp 텍스트 필드를 IME 기본 focus 소유자로 둔다. 이 소유자가 focus 를 잃으면, 편집형 필드(LAYOUT 탭의 여백 · 용지 mm 필드)나 색상 팔레트 모달 창이 양보를 요청하고 있지 않은 한 **다음 프레임의 effect** 에서 되찾는다(재획득). 문서 키 라우팅은 "편집 화면 안에서는 늘 누군가 focus 를 쥔다" 는 불변식 위에 서 있다.

하드웨어 키보드가 붙은 태블릿에서 mm 필드에 focus 를 두고 Enter 를 치면 편집기가 라이브러리로 빠졌다. 기제는 다섯 단계다.

1. IME 가 Enter KeyDown 을 소비하지 않고 앱에 넘기면(Gboard 등 — Samsung 키보드는 지금 판에서는 소비한다) Android 가 창을 터치 모드에서 끌어낸다. 그러면 Compose 의 clickable(앱 바의 아이콘 버튼 포함)이 focus 를 받을 수 있게 된다
2. 필드의 완료 처리가 `clearFocus()` 를 부르고, Compose 는 focus 트리를 비운 뒤 Android View 의 `clearFocus()` 까지 내려간다
3. Android 는 터치 모드가 아닌 창에서 View focus 가 비면 곧바로 새 focus 를 배정한다(refocus). Compose 의 초기 focus 탐색이 화면 좌상단 기준으로 후보를 골라 **앱 바의 뒤로가기 버튼**에 focus 를 준다 — 이 모두가 KeyDown 처리 안에서 동기로 끝난다
4. 재획득은 다음 프레임에야 돈다
5. 그 전에 같은 Enter 의 KeyUp 이 오면, focus 를 쥔 clickable 은 KeyUp 하나로도 클릭되므로(Compose 1.7.3) 뒤로가기가 눌린다

Robolectric 실 호스트에서 결정적으로 재현했고(KeyDown 직후 KeyUp → 뒤로가기 1회), 실기기에서는 Gboard 사람 손 Enter 1/3 · adb 주입 3/3 으로 이탈했다. 발현은 키를 누른 시간과 재획득 지연(KeyDown 뒤 약 60~80 ms)의 경쟁이다. 화면 좌상단 clickable 이 focus 를 받는 같은 초기 탐색은 컨텍스트 메뉴 카드에서도 문제였고, 그 카드는 항목들을 focus 그룹으로 묶고 그룹으로의 진입을 취소해 다뤘다.

같은 "빈 focus → refocus" 는 mm 필드의 완료만이 아니라, focus 를 쥔 노드가 컴포지션에서 빠지는 프레임워크 경로에서도 생긴다. 키보드로 도달하는 `clearFocus` 명시 호출은 현재 Activity 창에 mm 필드 완료 1곳뿐이다.

ADR-0022 와의 관계: 이 결정이 진입을 취소하는 상태는 "Activity 창 Compose focus 가 비었고 양보가 1 이상" 인데, 양보 생산자는 mm 필드(그 필드가 focus 를 쥔 동안만 양보)와 색상 팔레트 모달 창 둘뿐이라 이 상태는 팔레트 창이 열린 동안에만 생긴다. 그동안 Activity 창은 문서 · 툴바 · 앱 바 입력을 받지 않고, 화면 진입 시점의 양보는 0 이다. 그래서 ADR-0022 의 무조건 두 경로는 거동이 바뀌지 않는다.

## Decision Drivers

- 결함의 뿌리는 필드 하나가 아니라 "편집 창의 focus 가 비는 순간" 이라는 화면 수준 성질이다 — 필드 단위 처리는 같은 함정을 필드마다 다시 기억해야 하고 프레임워크발 focus 상실은 덮지 못한다
- IME 마다 하드웨어 Enter KeyDown 을 소비하는지가 다르고 같은 IME 판에서도 관측 시점마다 달랐다 — 해결은 IME 거동과 무관해야 한다
- 키보드로 앱 바에 닿는 접근(뒤로가기 · 되돌리기 등)은 유지한다
- 양보 중에는 되찾지 않는다는 ADR-0022 규약과 어긋나지 않아야 하고, 판정식을 둘로 만들지 않는다
- 프로젝트에 같은 초기 탐색을 focus 그룹 단위로 다룬 선례가 있다

## Considered Options

- **A. 필드 단위 인계**: mm 필드 완료 시 `clearFocus()` 대신 IME 기본 소유자에게 focus 를 직접 넘긴다. 이 결함만 닫고 변경이 작지만, 같은 꼴의 필드가 생길 때마다 같은 처리가 필요하고 노드 이탈 경로는 덮지 않으며, 인계 통로가 지나는 툴바 공개 컴포저블 시그니처가 바뀐다
- **B. 편집 창 진입 리다이렉트**: 앱 바까지 감싸는 focus 그룹에서 focus 가 빈 상태의 첫 진입을 IME 기본 소유자로 돌린다
- **C. KeyUp 에서 확정**: 필드가 Enter KeyDown 을 소비만 하고 KeyUp 에서 focus 를 놓는다 — 한 프레임 동안 뒤로가기 focus(강조 깜빡임)가 남고 그 프레임의 다른 키는 같은 문제를 겪는다
- **D. 앱 바 버튼 focus 제외**: 앱 바 버튼에 `canFocus = false` — 초기 탐색이 다음 후보로 넘어갈 뿐이라 그 후보가 무엇인지(계약 밖 기하)에 해소가 맡겨지고, 키보드의 앱 바 접근이 사라진다

## Decision Outcome

채택: **B** (사용자 확정 — 조사 권장안).

- **그룹의 자리**: 편집 진입 호스트의 바깥 Scaffold(앱 바 · Snackbar · Editor 화면을 모두 담는다)에 `focusProperties { enter = … }` + `focusGroup()` 을 건다. 편집 창의 Compose focus 노드는 전부 이 그룹 안이므로, 그룹으로의 진입은 곧 Activity 창 Compose focus 가 빈 상태의 진입이다 — Android refocus · 터치 모드 이탈의 기본 focus 복원, 그리고 그 상태에서 그룹 안 노드에 대한 명시 focus 요청 모두
- **판정**: `enter` 는 재획득 판정식에 "IME 기본 소유자 focus 없음" 을 넣은 값으로 정한다 — 양보 0 이면 IME 기본 소유자, 양보가 있으면 진입 취소. 판정식의 정의처는 하나로 남는다. 취소는 "탐색 계속(기본값)" 이 아니다 — 기본값은 초기 탐색을 그대로 진행시켜 뒤로가기 같은 clickable 이 focus 를 받는다(결함 그 자체). 취소된 진입은 focus 를 비워 두고, 양보가 풀리면 재획득이 되돌린다
- **재획득은 존치한다**: 재획득(다음 프레임)과 진입 리다이렉트(빈 focus 가 배정되는 순간)는 같은 판정의 비동기 · 동기 두 형태다. IME 기본 소유자 자신에 대한 요청(첫 점유 · 재획득 · 세션 활성 전이)도 빈 focus 상태에서는 이 진입을 지나며, 그룹이 같은 요청자를 돌려주므로 그대로 성립한다
- **보유자**: IME 기본 소유자의 focus 요청자와 편집형 양보 카운터는 그룹과 같은 곳(편집 진입 호스트)이 한 홀더로 만들어 Editor 화면에 **기본값 없는 필수 인자**로 내린다. 기본값이 있으면 전달 누락이 컴파일을 통과하고, 그때 그룹은 어느 노드에도 붙지 않은 요청자로 리다이렉트하는데 Compose 1.7.3 은 그것을 예외로 다룬다

A 는 이 필드의 경로만 닫고 같은 꼴의 다음 필드 · 노드 이탈 경로를 남겨 기각했다. C 는 위반 구간을 남기고, D 는 해소를 계약 밖 탐색 기하에 맡기면서 키보드 접근을 없애 기각했다.

## Consequences

- (+) 키보드 모드에서도 focus 가 **비는** 경로의 refocus 가 그 자리에서 IME 기본 소유자로 간다 — mm 필드 완료뿐 아니라 앞으로 생길 `clearFocus` 지점과 focus 노드 이탈 경로가 함께 닫힌다
- (+) 판정식 재사용 — 재획득과 진입이 같은 정의처를 쓴다
- (−) Compose 1.7.3 에서 `focusProperties.enter` 는 실험 API 다. BOM 을 올리면 진입 평가의 거동이 바뀔 수 있다 — 하드웨어 Enter 이탈 가드가 감시한다
- (−) 빈 focus 구간(재획득 전 한 프레임)에 사용자가 다른 필드를 누르면 그 누름은 IME 기본 소유자로 돌려진다 — 다음 누름에서 성립한다. 정상 상태(누군가 focus 를 쥔 상태)의 누름은 영향이 없다
- (−) 그룹이 IME 통로 필드보다 오래 살면(그룹을 로드 중 화면까지 넓히거나 IME 통로 필드를 조건부로 합성하면) 빈 focus 진입에서 예외가 난다 — 그룹과 필드는 같은 컴포지션 단위(편집 콘텐츠)로 함께 생기고 사라져야 한다
- (−) 두 상태의 보유자가 Editor 화면에서 편집 진입 호스트로 옮겨 가고 Editor 화면 시그니처에 인자가 하나 는다
- (0) focus 가 비지 않고 **옮겨 가는** 경로(IME 세션 비활성 중 Tab 이 루트 탐색으로 clickable 에 한 프레임 착지 — ADR-0105 의 수용 비용)는 이 결정의 범위 밖이다
- (0) 별도 창(컨텍스트 메뉴 · 색상 팔레트 모달 창 · 이름 바꾸기 대화상자)은 각자의 focus 트리라 영향이 없다. 팔레트 창의 색상 코드 칸 완료는 창 루트가 창 전체를 덮는 focus 대상이라 refocus 가 루트로 가 같은 결함이 없다(실측)

## 근거 기록

- Worklog: [Iter01 Investigation 01](/Worklogs/2xx/28x/DOCUNOTE-289/Iter01-Investigation-01-mm필드HWEnter이탈조사) — 기제 H1(Compose 1.7.3 · Android 근거), Robolectric 재현 L1~L5, 실기기 R1~R7, 선택지 A~D 와 D1 · commit `febeb7dd6`
- Worklog: [Iter01 Investigation 02](/Worklogs/2xx/28x/DOCUNOTE-289/Iter01-Investigation-02-298붙여넣기되울림추가조사) — 승인 게이트 ① 결과(D1 = B) · commit `118530bab`
- Worklog: [Iter01 Planning 01](/Worklogs/2xx/28x/DOCUNOTE-289/Iter01-Planning-01-편집창진입리다이렉트와상태기반필드전환설계) — 판정 · 보유자 · 진입 범위 설계와 spike(진입 평가 시 양보 0 · KeyDown 직후 IME 기본 소유자 focus · 팔레트 창 무노출)
- 사용자 확정(2026-10-06, 승인 게이트 ①): D1 = B "편집 창 진입 리다이렉트 — 앱 바까지 감싸는 focus 그룹에서 focus 가 빈 상태의 첫 진입을 IME 기본 소유자로 돌린다"
