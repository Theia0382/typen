# ADR-0055: Activity 구성 변경 처리 정책 — HW 키보드 축 자체 처리와 잔여 재생성 경로의 보장 범위

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome 축 2 의 "수용된 성질" 중 뷰포트 확대 · 이동 상태의 **위치** 항 — [ADR-0155](/Docs/Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원) 로 부분 대체 — 잔여 재생성 경로에서도 위치는 재열기와 같은 영속 앵커로 복원되고 배율은 진입 맞춤으로 리셋) |
| 결정일 | 2026-08-31 |
| 이슈 | DOCUNOTE-243 |
| 관련 모듈 | Navigation, UI 조립 (Editor) |
| 대체 | — |

## Context

Docunote 는 단일 Activity(`MainActivity`) 위에 Compose 화면만 얹은 앱이며, 제품 전제가 "스타일러스 펜 + 하드웨어 키보드" 다. 매니페스트의 `android:configChanges` 는 회전과 화면 크기(`orientation|screenSize`) 두 축만 자체 처리로 선언하고 있었다. 그 결과 블루투스 키보드의 연결·해제는 시스템이 `CONFIG_KEYBOARD` 와 `CONFIG_KEYBOARD_HIDDEN` 두 비트를 함께 보고하는 구성 변경으로 취급돼 Activity 전체 재생성을 일으켰다 — 실기기 52분 편집 세션 로그에서 8회 관측됐고, 키보드 슬립·웨이크나 접점 흔들림처럼 사용자가 "연결을 바꿨다" 고 인지하지 않는 순간에도 발생했다.

이 재생성이 되살리는 상태는 없다. 앱 코드에는 하드웨어 키보드 상태를 읽는 로직도, 키보드 한정자 리소스(`res/values-keyssoft` 류)도, 구성 변경 재조립이 필요한 `AndroidView` 도 하나도 없다. 대신 재생성마다 뷰포트 확대·이동, IME 조합 버퍼, 아직 커밋되지 않은 입력, 현재 보고 있던 페이지가 리셋되고, 디스크 전량 재로드 + 문서 전체 재-layout + 메인 스레드를 막는 저장 flush 가 따라붙었다. 문서 본문(미저장 편집분) 자체는 composition 이탈 시 flush 와 install 진입점의 멱등 가드, 그리고 재-layout 채택 진입로가 이미 지켜 주고 있었으므로, 손실은 "본문" 이 아니라 "화면과 입력의 연속성" 에서 났다.

처리 축을 정해도 잔여 재생성 경로는 남는다. 시스템 글꼴 크기·언어·야간 모드·density 변경처럼 매니페스트에 선언되지 않은 구성 변경과, 프로세스 사망이다. 따라서 "어느 축을 Activity 가 자체 처리할 것인가" 와 "그래도 남는 재생성에서 무엇을 보장하고 무엇을 리셋되는 성질로 수용할 것인가" 를 함께 정해야 했다.

## Decision Drivers

- 플랫폼 권고: Compose 로만 그리는 앱은 구성 변경을 직접 처리하는 편이 정석이다. 나아가 Android 17(targetSdk 37) 부터는 키보드 두 비트가 기본적으로 재생성을 일으키지 않게 바뀌므로, 선언은 미래 기본값과 수렴한다.
- 실기기 로그가 실제로 관측한 비트는 키보드 두 비트뿐이다. 관측되지 않은 축(fontScale · navigation · touchscreen · screenLayout · smallestScreenSize)까지 투기적으로 선언하면 회귀 확인 범위만 넓어진다.
- 재생성 경로의 문서 보존 계약(install 진입점의 멱등 가드 → 재-layout 채택)은 이미 원장에 등재된 계약이다. 폐기·약화 없이 발생 빈도만 줄여야 한다.
- 뷰포트를 저장·복원 대상으로 승격하면 가역 Viewport 변환 keystone 과 120Hz 렌더 effect 사슬에 닿는다 — 이득이 발현하는 경로의 빈도에 견줘 접촉 비용이 크다.

## Considered Options

- 축 1 (하드웨어 키보드 연결 변동) — A: `keyboard|keyboardHidden` 을 선언해 Activity 가 자체 처리한다 / B: 재생성을 수용하고 저장·복원 대상 상태를 넓혀 손실만 줄인다.
- 축 2 (잔여 재생성 경로의 뷰포트) — A: 비-saveable 현행을 유지하고 리셋을 수용된 성질로 기록한다 / B: 뷰포트 변환 상태에 Saver 를 신설하고, 중앙 정렬·재-clamp·페이지 점프 세 write 경로의 순서 가드를 다시 설계한다.

## Decision Outcome

채택: 축 1 = A, 축 2 = A.

선언은 `orientation|screenSize|keyboard|keyboardHidden` 이며 기존 두 토큰은 무접촉이다. 그 밖의 비트는 실제 관측이 생겼을 때 새 결정으로 다룬다.

잔여 재생성 경로에서 보장하는 것은 ViewModel 이 보유한 상태(문서·커서·Undo 히스토리·자동 저장 루프)와 저장·복원 대상으로 선언된 화면 상태, 그리고 내비게이션 백스택이다. 여기에 더해, composition 이탈 시 열려 있던 IME composing Undo group 은 종결시킨다 — 종결하지 않으면 재생성 이후의 편집이 Undo 항목 없이 흡수되기 때문이다.

반대로 다음은 그 경로에서 리셋되는 **수용된 성질**이며, 미충족으로 판정하지 않는다: 뷰포트 확대·이동 상태 / 현재 페이지 채널·점프 요청·인덱스 캐시 / Selection 범위(커서 자체는 보존) / IME 조합 버퍼의 시각 상태(이미 모델에 반영된 문자는 보존) / 여백 mm 입력 필드의 미커밋 값과 그 상류 추적 상태 / 편집형 필드의 focus 양보 claim 과 focus 소유 / 페이지 삭제 확인 다이얼로그 / 진행 중이던 외부 열기(ACTION_VIEW) pending intent / 제스처 엔진 인스턴스 / Library 의 이름 변경·삭제 대상 / Library 의 내보내기·PDF 내보내기 진행 중 대상 id / Editor 의 PDF 내보내기 launcher 와 이미지 picker 전면 상태.

축 1 B 는 Android 17 이후 `recreateOnConfigChanges` 를 명시하지 않으면 유지조차 되지 않는 방향인 데다 재생성 비용이 그대로라 기각했다. 축 2 B 는 이득이 자릿수가 다른 빈도의 경로에서만 발현하는 데 비해 keystone 접촉 비용이 커서 기각했다.

## Consequences

- (+) 키보드 연결 변동으로 인한 재생성이 사라져 편집 상태·뷰포트·조합 중인 글자가 유지된다. 외부 문서 열기 진행 중이나 파일 선택 전면이 떠 있는 동안의 무음 소실 창도 그 축에서 닫힌다.
- (+) 회귀 가드는 매니페스트 소스 문자열이 아니라 시스템이 파싱해 낸 `ActivityInfo.configChanges` 비트를 관측한다 — 선언 문자열의 정방향 재유도가 아니다.
- (−) 시스템 글꼴 크기·언어·야간 모드·density 변경에서는 여전히 재생성되며 위의 수용된 성질이 리셋된다. 뷰포트를 저장·복원 대상으로 올릴지는 그 경로의 실제 불편이 관측될 때 별도로 판단한다.
- (−) "왜 keyboard 는 선언하고 fontScale 은 안 하나" 는 질문은 "실기기에서 관측된 축만 선언한다" 는 이 결정의 경계로 답한다.
- targetSdk 37 상향 시 본 선언은 무해한 중복이 된다 — `recreateOnConfigChanges` 대응은 불필요하다.
- 재생성 검증 수단이 목적별로 갈린다. ViewModel 이 생존하는 구성 변경 재생성은 시스템 글꼴 크기 변경 또는 야간 모드 전환으로 주입한다. 회전은 이 선언과 landscape 고정 때문에 재생성을 일으키지 않으므로 주입 수단이 되지 못하고, 개발자 옵션 "활동 유지 안 함" 은 ViewModel 을 소멸시키므로 프로세스 사망 근사 용도로만 쓴다.

## 근거 기록

- Worklog: [Iter01 Investigation](/Worklogs/2xx/24x/DOCUNOTE-243/Iter01-Investigation-01-BT키보드flap시MainActivity재생성조사) §2.4 손실 지도 · §2.7 · §3 · §5 D1 · §6 P1 / [Iter01 Planning](/Worklogs/2xx/24x/DOCUNOTE-243/Iter01-Planning-01-configChanges키보드축선언과잔여재생성경로설계) §1.6 수용된 성질 표 · §2.6
- 사용자 확정: 2026-08-31 (D1 = Option A, 방침 P1~P10 승인)
- 관련 결정: [ADR-0038](/Docs/Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅) (재생성 경로의 재-layout 채택 계약 — 유지) · [ADR-0053](/Docs/Decisions/ADR-0053-표출정체성과억제해제정체성의분리계약) (composition 재생성을 실효 해제 경로로 보지 않는 전제 — 강화)
