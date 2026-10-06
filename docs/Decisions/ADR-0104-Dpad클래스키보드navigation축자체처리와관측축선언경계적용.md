# ADR-0104: D-pad 클래스 하드웨어 키보드의 navigation 축 자체 처리 — 관측 축 선언 경계의 적용 (ADR-0055 보완)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-09-16 |
| 이슈 | DOCUNOTE-275 |
| 관련 모듈 | Navigation, UI 조립 (Editor) |
| 대체 | — |

## Context

Docunote 는 단일 Activity(`MainActivity`) 위에 Compose 화면만 얹은 앱이다. 매니페스트의 `android:configChanges` 는 회전·화면 크기와 하드웨어 키보드 두 비트(`orientation|screenSize|keyboard|keyboardHidden`)를 Activity 자체 처리로 선언하고, 그 밖의 비트는 실제 관측이 생겼을 때 새 결정으로 다루기로 했다 — 선행 결정([ADR-0055](/Docs/Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위))의 Decision Outcome 이 예약한 경계 조항이다. 그 결정 당시 `navigation` 은 fontScale·touchscreen·screenLayout·smallestScreenSize 와 함께 "관측되지 않은 축" 으로 분류됐다.

플랫폼의 `navigation` 플래그 정의는 "A change to the navigation type (trackball or D-pad). Normally, this does not happen." 이고, SDK 의 속성 정의는 "Should never normally happen." 이다. 관측 없이 선언하지 않은 이유였다.

그러나 이 축은 장치 클래스에 따라 결정론적으로 바뀐다. 입력 서브시스템(`EventHub`)은 D-pad 키코드 다섯 개(UP·DOWN·LEFT·RIGHT·CENTER)를 모두 가진 키보드 장치에 DPAD 클래스를 부여하고 그 장치의 소스에 `SOURCE_DPAD` 를 세운다. 윈도 매니저(`DisplayContent.computeScreenConfiguration`)는 화면 구성을 산출할 때마다 `navigation` 을 NONAV 에서 시작해, D-pad 소스 장치가 연결돼 있으면 DPAD 로 유도한다. 그 결과 D-pad 클래스 키보드의 연결은 `keyboard`(NOKEYS→QWERTY)·`hardKeyboardHidden`(YES→NO)·`navigation`(NONAV→DPAD)·`navigationHidden`(YES→NO) 네 값을 동시에 바꾸고, 구성 diff 는 `CONFIG_KEYBOARD | CONFIG_KEYBOARD_HIDDEN | CONFIG_NAVIGATION` 세 비트를 보고한다(`navigationHidden` 은 별도 비트 없이 `CONFIG_KEYBOARD_HIDDEN` 으로 접힌다). 선언 밖 비트가 하나라도 남으면 Activity 는 재생성된다 — 판정은 `(changed & ~handles) != 0` 한 곳이다. 방향키 네 개만 가진 일반 키보드는 DPAD_CENTER 가 없어 이 클래스가 되지 않는다.

관측: Galaxy Tab S9 Ultra(SM-X910)의 북커버 키보드 연결에서 세 비트가 보고되어 MainActivity 가 destroy→create 됐다(PID 유지). 같은 기기의 Logitech K380 블루투스 키보드는 연결·해제 10사이클 18건 전부 keyboard 두 비트만 보고하고 재생성을 일으키지 않았다. 해제 전이는 같은 재유도 규칙으로 코드상 대칭이나(다른 D-pad 소스 장치가 남아 있지 않은 한), 본 결정은 연결 전이의 관측을 근거로 한다.

재생성 1회의 비용은 composition 이탈 시 메인 스레드를 막는 저장 flush, 디스크 전량 재로드, DI scope 재조립과 문서 전체 재-layout, 재-layout 채택, 뷰포트 리셋, IME 조합 종결, 저장 실패 표면 재표출이다. 앱에는 `Configuration.navigation` 을 읽는 코드도, navigation·keyboard 한정자 리소스도, 구성 변경 재조립이 필요한 `AndroidView` 도 없어 이 재생성이 되살리는 상태는 없다. 북커버는 탈착형 액세서리라 태블릿을 커버에서 떼고 붙이는 일상 동작마다 이 비용이 반복된다.

## Decision Drivers

- 선행 결정의 경계 원칙 "실기기에서 관측된 축만 선언한다" 는 관측된 축을 선언하는 쪽으로 작동한다 — 이 축은 이제 관측됐고, 그 결정의 Decision Outcome 이 "그 밖의 비트는 실제 관측이 생겼을 때 새 결정으로 다룬다" 고 예약한 입구가 바로 이것이다.
- Android 17(API 37)부터 시스템은 `CONFIG_NAVIGATION` 을 keyboard 두 비트와 함께 기본적으로 재생성을 일으키지 않는 축으로 다룬다 — 선언은 미래 기본값과 수렴한다.
- 재생성이 되살릴 상태·재취득 의무가 공집합이라 선언의 회귀 표면이 없다(`LocalConfiguration` 직접 판독자 0, 간접 판독자 1 은 uiMode 판독으로 navigation 변경에 불변).
- targetSdk 36 에서 이 축의 재생성을 피하는 수단은 `configChanges` 뿐이다 — `recreateOnConfigChanges` 는 방향이 반대(옛 거동 opt-in)이고 SDK 36 은 mcc·mnc 만 정의한다. `resourcesUnused`·`allKnown` 광역 선언은 관측 없는 전 축을 한 번에 열어 경계 원칙을 전면 역전한다.
- 북커버는 탈착형 액세서리라 일상 동작마다 재생성이 반복된다.

## Considered Options

- A: `configChanges` 에 `navigation` 1토큰을 append 한다 (기존 4토큰 무접촉, `recreateOnConfigChanges` 미선언 유지).
- B: 무처분 — 재생성을 수용하고 선행 결정의 잔여 재생성 경로 열거에 navigation 축을 편입한다.
- C: `navigation|touchscreen` 을 동반 선언한다 (관측 없는 인접 축의 선제 차단).

## Decision Outcome

채택: **A**.

선언은 `orientation|screenSize|keyboard|keyboardHidden|navigation` 이며 기존 네 토큰은 무접촉이고 `recreateOnConfigChanges` 는 미선언이다. touchscreen·screenLayout·smallestScreenSize 는 관측 0건이라 선언하지 않는다. fontScale 은 재생성이 관측되는 축이나 선행 결정이 수용하기로 한 잔여 재생성 경로이자 재생성 주입 수단이며, 본 결정의 대상이 아니다.

B 는 문서 산출물이 A 와 같으면서 북커버 사용자에게 탈착마다 재생성 비용만 남기고, 제품 전제(하드웨어 키보드)와 어긋난 상태를 문서에 고정한다. C 는 관측 없는 축을 여는 경계 원칙의 변경이라 이 결정의 근거로는 정당화되지 않으며, touchscreen 변경을 실기기에서 주입할 확정 수단도 없어 검증 불가 축을 선언하는 셈이다.

## 선행 결정과의 관계

- **재생성 정책 결정** ([ADR-0055](/Docs/Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위)) (보완 — 역전 아님): Decision Outcome(축 1 = A · 축 2 = A · 기존 두 토큰 무접촉 · 그 밖의 비트는 관측 시 새 결정)은 무변경이며, 본 결정은 그 마지막 문장이 예약한 새 결정이다. 그 문서 Decision Drivers 의 "관측되지 않은 축(fontScale · navigation · touchscreen · screenLayout · smallestScreenSize)" 열거와 Consequences 의 "키보드 연결 변동으로 인한 재생성이 사라져" 는 D-pad 클래스 키보드에 대해 좁아지지만 Decision Outcome 이 아니므로 부분 대체가 아니다 — 그 문서의 본문·상태·인덱스 행은 무접촉이다. 잔여 재생성 경로에서 보장하는 것과 리셋을 수용하는 성질의 목록도 그대로다.
- **표시 경계 보존 결정** ([ADR-0058](/Docs/Decisions/ADR-0058-표시경계보존불변식과boundarymetric자기검증)) · **편집 엔진 재바인딩 결정** ([ADR-0066](/Docs/Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩)) (층위 구분): 두 문서가 배제한 "구성 변경 선언 확대" 는 표시 결락·엔진 세대 분리를 수리하는 **대체 수단**으로서의 확대(미관측 축 포함)이며, 두 문서 모두 재생성 경로 계약(install 진입점의 멱등 가드 → 재-layout 채택 → 재바인딩)의 유지를 전제한다. 본 결정은 그 계약을 건드리지 않고 관측된 축 하나를 선언 집합에 얹는다 — 재생성의 발생 빈도만 줄이고, 재생성이 일어났을 때의 표시 정합·재바인딩 보장은 두 문서 그대로다.
- **진입점 재-layout 채택 결정** ([ADR-0038](/Docs/Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅)) (유지): 재생성 경로의 재-layout 채택 계약은 폐기·약화되지 않는다.

## Consequences

- (+) D-pad 클래스 하드웨어 키보드의 연결·해제에서 재생성이 사라져 편집 상태·뷰포트·조합 중인 글자가 유지된다. 외부 문서 열기 진행 중의 무음 소실 창도 이 축에서 닫힌다.
- (+) 선행 결정이 "관측되지 않은 축" 으로 열거한 다섯 축 가운데 navigation 은 자체 처리 축으로 옮겨진다. 잔여 재생성 경로는 시스템 글꼴 크기·언어·야간 모드·density 변경과 프로세스 사망으로 남으며, 그 경로의 보장 범위와 수용된 성질은 선행 결정 그대로다.
- (+) 회귀 가드는 시스템이 파싱한 `ActivityInfo.configChanges` 에 대해 navigation 비트 set 을 단언하고, 커버 축 다섯(orientation·screenSize·keyboard·keyboardHidden·navigation)과 파서가 자동으로 OR 하는 비트(mcc·mnc) 밖의 어떤 비트도 서지 않음을 여집합 한 단언으로 고정한다 — 이름 붙이지 않은 축까지 투기적 선언을 막는다. 관측 0건 세 축(touchscreen·screenLayout·smallestScreenSize)은 가드 주석에서만 이름을 지칭하고 실제 고정은 그 여집합 단언이 한다.
- (−) "왜 navigation 은 선언하고 touchscreen 은 안 하나" 는 같은 경계로 답한다 — touchscreen 은 관측 0건이다. 분할 화면·DeX 의 screenLayout 도 관측 0건이라 이 결정이 다루지 않는다.
- (−) 이 결정이 닫는 것은 재생성의 발생 빈도이며, 재생성이 일어났을 때 남는 비용(composition 이탈 flush·전량 재로드·재-layout·뷰포트 리셋)은 잔여 경로에서 그대로다.
- 검증 수단: 재생성 주입은 여전히 시스템 글꼴 크기 변경(양성 대조군)으로 하고, 이 축의 무재생성은 D-pad 클래스 키보드의 물리 탈착에서 시스템의 재시작 판정 보고가 있음에도 미처리 비트가 비어 있고 onCreate 가 늘지 않음으로 확인한다. 방향키만 가진 블루투스 키보드는 이 축의 무효 시험이다. 하드웨어 키보드는 재생성 주입 수단이 아니다.
- targetSdk 37 상향 시 본 선언은 무해한 중복이 된다.

## 근거 기록

- Worklog: [Iter01 Investigation](/Worklogs/2xx/27x/DOCUNOTE-275/Iter01-Investigation-01-북커버키보드navigation축재생성조사) §3 기전·산식 · §4 선택지 · §7 D1 / [Iter01 Planning](/Worklogs/2xx/27x/DOCUNOTE-275/Iter01-Planning-01-navigation축선언과여집합가드설계) §2.3 가드 · §6.3
- 사용자 확정: 2026-09-16 (D1 = A)
- 관련 결정: [ADR-0055](/Docs/Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위) (보완 대상 — 본문·상태·인덱스 행 무접촉) · [ADR-0058](/Docs/Decisions/ADR-0058-표시경계보존불변식과boundarymetric자기검증) · [ADR-0066](/Docs/Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩) (층위 구분) · [ADR-0038](/Docs/Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅) (재생성 경로의 재-layout 채택 계약 — 유지)
