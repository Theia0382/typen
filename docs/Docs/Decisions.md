# Decisions — ADR 원장

아키텍처 결정 기록(ADR)의 인덱스다. 원장은 append-only 이며, 번호 `ADR-NNNN` 은 전 프로젝트 전역 유일하고 재사용하지 않는다.

결정이 뒤집히면 기존 ADR 을 고치지 않고 새 ADR 을 등재한 뒤, 구 ADR 의 상태를 `Superseded by` 로 표시한다. 등재 기준은 "실질 대안이 2개 이상이었고, 되돌리기 비싸거나 모듈 횡단 규약이거나 6개월 뒤 이유를 묻게 될 결정" 이며, 지역적 구현 선택은 등재하지 않는다.

구 결정의 **일부만** 대체되는 경우에는 상태를 `Superseded by` 로 바꾸지 않는다 — 나머지가 여전히 유효하기 때문이다. 이때는 상태 열에 `Accepted (Decision Outcome N항 — ADR-NNNN 로 부분 대체)` 형태로 대체 범위를 부기하고, 새 ADR 의 Consequences 가 그 범위를 명시한다.

작성 규약: [ADR 템플릿](/Docs/Decisions/adr-template)

## 원장

`상태` 열이 `Accepted` 인 행이 현재 유효한 결정 집합이다.

| 번호 | 제목 | 상태 | 결정일 | 모듈 | 등재 사유 |
|---|---|---|---|---|---|
| [ADR-0001](/Docs/Decisions/ADR-0001-클린아키텍처MVVM채택) | 클린 아키텍처 + MVVM 채택 | Accepted | 2025-10-07 | 전 모듈 | 소급 — 모듈 횡단 규약 + 되돌리기 최고가 |
| [ADR-0002](/Docs/Decisions/ADR-0002-JetpackCompose전면전환) | Jetpack Compose 전면 전환 | Accepted | 2025-11-05 | UI, Rendering, Library, Navigation | 소급 — 대안 명기(Android View 유지) + 되돌리기 비쌈 |
| [ADR-0003](/Docs/Decisions/ADR-0003-KotlinxSerialization채택) | Kotlinx Serialization 채택 (Gson 폐기) | Accepted | 2025-10-14 | Document Management | 소급 — 역전 이력(Gson 채택 → 7일 뒤 전환) + `.dnote` 호환에 결착 |
| [ADR-0004](/Docs/Decisions/ADR-0004-dnote자체포맷채택) | 자체 `.dnote` 포맷 채택 (.docx 호환 폐기) | Accepted | 2026-04-26 | Document Management, Library, Export | 소급 — 역전 이력(.docx 유지 권고 → 26분 뒤 .dnote) + 되돌리기 최고가 |
| [ADR-0005](/Docs/Decisions/ADR-0005-자체벡터브러시엔진채택) | 자체 벡터 브러시 엔진 채택 (Ink API 폐기) | Accepted | 2025-11-25 | Handwriting, Rendering, Export | 소급 — 역전 이력(채택 다음 날 폐기 결정) + 시각 일관성 품질 목표 직결 |
| [ADR-0006](/Docs/Decisions/ADR-0006-SAF앱전용내부저장소) | SAF 기반 외부 I/O + 앱 전용 내부 저장소 | Accepted | 2026-04-29 | Document Management, Library | 소급 — 저장 경계는 되돌리기 비쌈(기존 문서 마이그레이션 유발) |
| [ADR-0007](/Docs/Decisions/ADR-0007-앱내장폰트채택) | 앱 내장 폰트 + FontFamily enum 채택 | Accepted | 2026-04-29 | Rendering, Export, Text Editor | 소급 — 시각 일관성 품질 목표 직결, APK 약 25MB 비용 확정 |
| [ADR-0008](/Docs/Decisions/ADR-0008-KoinDI채택) | Koin DI 채택 | Accepted | 2025-11-19 | DI / Logging, 전 모듈(배선) | 소급 — 대안 명기(Hilt) + 배선 전면 교체 비용 |
| [ADR-0009](/Docs/Decisions/ADR-0009-EMU정수좌표단위채택) | EMU 정수 좌표 단위 채택 (ISO/IEC 29500) | Accepted | 2025-10-07 | Layout, 전 모듈 | 소급 — 전 모듈 횡단 규약 |
| [ADR-0010](/Docs/Decisions/ADR-0010-element좌표owner페이지로컬EMU) | element geometry = owner page-local 절대 EMU | Accepted | 2026-07-07 | Layout, Element Control, Rendering, Gesture | 소급 — 2회 역전(대안이 실제 채택됐다 되돌려짐) |
| [ADR-0011](/Docs/Decisions/ADR-0011-가역Viewport변환계약) | 가역 Viewport 변환 계약 (keystone ①) | Accepted | 2026-05-31 | Layout, Rendering | 소급 — 모듈 횡단 keystone 계약 |
| [ADR-0012](/Docs/Decisions/ADR-0012-명령dispatchSSoT) | 명령 dispatch SSoT (keystone ②) | Accepted | 2026-05-31 | Element Control, Text Editor, UI | 소급 — 모듈 횡단 keystone 계약 |
| [ADR-0013](/Docs/Decisions/ADR-0013-ViewportCenterPivot채택) | Viewport center-pivot 채택 (origin=0 봉인 폐기) | Accepted | 2026-06-04 | Layout, Rendering, Gesture | 소급 — 역전 + 실제 오답 권고 사례 보유(재발 방지 실익 최대) |
| [ADR-0014](/Docs/Decisions/ADR-0014-제스처엔진presentation귀속) | 제스처 엔진 presentation 귀속 (3단 분리) | Accepted | 2026-06-01 | Gesture, Element Control | 소급 — 대안 명기(InputMode 도메인화) + 무문서 모듈 결정 선등재 |
| [ADR-0015](/Docs/Decisions/ADR-0015-3층문서위계채택HLD폐기) | 3층 문서 위계 채택 + HLD 폐기 (2층 명칭 "Spec" 유지) | Accepted | 2026-08-09 | 문서 체계 | 대안 2 + 문서군 전체 재편 (D1 흡수) |
| [ADR-0016](/Docs/Decisions/ADR-0016-설계문서무버전단일파일체제) | 설계 문서의 무버전 단일 파일 + git 이력 체제 | Accepted | 2026-08-09 | 문서 체계 | 대안 3 + 워크스페이스 규약 파기 (전 위계 횡단) |
| [ADR-0017](/Docs/Decisions/ADR-0017-신설문서군버전계보미도입) | 신설 문서군에 버전 계보를 도입하지 않음 | Accepted | 2026-08-09 | 문서 체계 | 대안 2 + 신설 문서군 전체의 관리 방식 규정 |
| [ADR-0018](/Docs/Decisions/ADR-0018-결정근거의소유자는ADR) | 결정 근거의 소유자는 ADR (Spec 은 링크 절만) | Accepted | 2026-08-09 | 문서 체계 | 대안 3 + 2층 템플릿 필수 절 구성을 좌우 |
| [ADR-0019](/Docs/Decisions/ADR-0019-프리셋의도채널의Presentation귀속) | 프리셋 의도 채널의 Presentation 귀속 (도메인 preset 필드 비영속) | Accepted | 2026-08-02 | Layout, Text Editor, UI | 소급 — 실질 대안 3개 + 되돌리기 비쌈(v2 최소 시그니처·.dnote 스키마) + 역전 오판이 실제 버그(DOCUNOTE-219)로 발현 |
| [ADR-0020](/Docs/Decisions/ADR-0020-색상스와치접근성계약) | 색상 스와치의 접근성 계약 (48dp 터치 슬롯 · 슬롯/시각 분리 · 비색 신호 · 이름 노출) | Accepted | 2026-08-10 | UI 조립 (Toolbar) | 실질 대안 3개 + 모듈 횡단 규약(색 표면 전종) + Docs 에 접근성 주제 SSoT 부재 |
| [ADR-0021](/Docs/Decisions/ADR-0021-색상선택표면하이브리드형식) | 색상 선택 표면의 하이브리드 형식 (인라인 프리셋 + 팝업 전체 팔레트 + 임의 색 허용) | Accepted | 2026-08-10 | UI 조립 (Toolbar) | 실질 대안 3개(형식) + 되돌리기 비쌈(6표면·회귀 가드·미러 자산 동시 이동) + 6개월 뒤 이유를 묻게 될 UX 구조 결정 |
| [ADR-0022](/Docs/Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화) | Editor 기본 focus 재획득의 편집형 양보 조건화 | Accepted | 2026-08-11 | Text Editor, UI 조립 (Toolbar) | 실질 대안 3개(조건화 / 별도 window 분리 / focus 경계 재편) + 인코딩 축 2개 + 모듈 횡단 규약(focus 소유·키 라우팅 전제) + 선행 소유자 결정(DOCUNOTE-208, 원장 미등재)의 부분 조정 추적성 |
| [ADR-0023](/Docs/Decisions/ADR-0023-오버플로cover불변식합집합모델확정) | 오버플로 페이지 cover 불변식의 합집합 모델 확정 (I-PP3) | Accepted | 2026-08-14 | Document Model, Layout, 저장·직렬화 | 실질 대안 3개(검증기 정합화 / 표시 경계 모델 승격 / 자동 생성 개조) + 모듈 횡단 규약(5개 게이트가 공유하는 cover 모델) + 되돌리기 비쌈(wire·렌더 파이프라인 파급) + 오구현이 실제 데이터 유실로 발현 |
| [ADR-0024](/Docs/Decisions/ADR-0024-gesture경로document신선도의provider승격) | gesture 경로 document 신선도의 provider 승격 | Accepted | 2026-08-14 | Gesture, Rendering, Layout, UI 조립 (Editor) | 실질 대안 3개(소비점 한정 유지 / 제스처 단위 스냅샷 / 전면 provider 승격) + 모듈 횡단 규약(제스처 계층 전체의 신선도 계약 + backing source 필수 조건) + 선행 미채택 판단(DOCUNOTE-213, 좌표 사상 한정)의 전제가 실증 결함으로 무너져 확대 재결정 |
| [ADR-0025](/Docs/Decisions/ADR-0025-오버플로자식EphemeralPage식별자의reflow간안정성) | 오버플로 자식 EphemeralPage 식별자의 reflow 간 안정성 (순번 재사용) | Accepted | 2026-08-17 | Layout, Document Model, Rendering, UI 조립 (Editor) | 실질 대안 2개(도메인 안정화 / presentation 복합 키 흡수) + 모듈 횡단 규약(사이드바 채널·커서·점프 요청이 공유하는 식별자 어휘의 수명) + 되돌리기 비쌈(`.dnote` 저장본에 식별자 계열이 고착) + 폐기 예정 식별자 재사용 허용은 6개월 뒤 이유를 묻게 될 규정 |
| [ADR-0026](/Docs/Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유) | viewport 경계 clip 의 Editor 합성층 소유 (캔버스 콘텐츠는 viewport rect 를 넘지 않는다) | Accepted | 2026-08-18 | Rendering, UI 조립 (Editor), Layout, Gesture | 실질 대안 3개(Editor 합성층 소유 / Renderer 층 분배 / 호출부 주입) + 모듈 횡단 규약(렌더 경계·팝업 clamp 경계·viewport 크기 SSoT 가 공유하는 rect + hit-test 게이트 파급) + 6개월 뒤 이유를 묻게 될 결정("자연 clip" 오인 전제로 동일 지식이 이미 한 번 소실된 전례) |
| [ADR-0027](/Docs/Decisions/ADR-0027-caret점멸이산토글구동채택) | caret 점멸의 이산 토글 구동 채택 (연속 크로스페이드 폐기) | Accepted | 2026-08-18 | Rendering, UI 조립 (Editor) | 실질 대안 4개 + UX 정책(플랫폼 표준 점멸 회귀) + 유휴 성능 계약과 결착 — 6개월 뒤 이유를 묻게 될 결정 |
| [ADR-0028](/Docs/Decisions/ADR-0028-caret무효화격리철회및소비측단독격리) | caret 무효화 격리 철회 — draw 무효화 격리는 소비측 단독 배치 | Accepted | 2026-08-18 | Rendering, UI 조립 (Editor) | 실질 대안 3개(격리 철회 / 무효화 간선 신설 / 항상 마운트) + 모듈 횡단 규약(격리 layer 배치 원칙 자체 — 이후 저빈도 토글 표면 전반에 적용) + 되돌리기 비쌈(재부여가 곧 표시 고착 회귀의 재도입) + "왜 caret 만 격리가 없는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0029](/Docs/Decisions/ADR-0029-격상실패표면화및관측성정책) | 격상 실패의 사용자 표면화와 관측성 (Snackbar + invariantId 채록, 재시도 미도입) | Accepted | 2026-08-19 | Text Editor, UI 조립 (Editor), Layout | 실질 대안 3개(표면화+채록 / 채록만 / 재시도 제공) + 모듈 횡단 규약(Layout 이 Editor 로 위임한 실패 표면화 정책의 최초 정의 — 이후 실패 outcome 전반의 표시·채록 기준) + "왜 재시도가 없는가 / 왜 무음이 아닌가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0030](/Docs/Decisions/ADR-0030-격상산출물의배치와읽기순서보존계약) | 격상 산출물의 배치·읽기 순서 보존 계약 (split 동형 동반 이관) | Accepted | 2026-08-20 | Layout, Document Model, Text Editor, Rendering | 실질 대안 3개(동반 이관 / 배치 불변식 재정의 / 표시 순서 분리) + 모듈 횡단 규약(시각 페이지 순서의 유일 권위를 화면·PDF·썸네일·페이지 번호가 공유하며, 격상이 그 순서를 보존한다는 계약) + 되돌리기 비쌈(Spec·불변식 서술·가드 동반 이동) + 종전 배치가 Spec 에 계약으로 명문화돼 있던 만큼 "왜 뒤집었는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0031](/Docs/Decisions/ADR-0031-커서식별자계약과소비시점재해석) | 커서 식별자 계약 — paragraphId 권위·pageId 파생, 소비 시점 재해석 | Accepted | 2026-08-26 | Text Editor, Layout, UI 조립 (Editor) | 실질 대안 3개(소비 시점 재해석 / fail-soft 강등만 / 원천 전량 재배치) + 모듈 횡단 규약(editor·layout·application 을 가로지르는 식별자 권위/파생 구분과 소비자 작성 규칙) + FATAL 크래시의 근본 구조라 "왜 pageId 를 믿지 않는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0032](/Docs/Decisions/ADR-0032-페이지삭제의파괴적명령화와자식승계의미론) | 페이지 삭제의 파괴적 명령화와 자식 승계 의미론 (합치기와 병존, 마지막 페이지 보호) | Accepted (Decision Outcome 5항 — [ADR-0035](/Docs/Decisions/ADR-0035-페이지분할병합기능제외) 로 부분 대체) | 2026-08-26 | Text Editor, Layout, Document Model, UI 조립 (Editor) | 실질 대안 3개(파괴적 삭제 명령 신설 / 합치기 결선만 / 백스페이스 의미론 확장) + 모듈 횡단 규약(명령 표면·격상·되돌리기·사용자 표면이 공유하는 페이지 소멸 계약) + 조사 단계 권고(합치기 결선만)의 역전 + "왜 백스페이스로는 안 지워지나 · 왜 파괴적인데 자식은 승계되나 · 왜 마지막 페이지는 못 지우나" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0033](/Docs/Decisions/ADR-0033-분할overlay분배의분할선과좌표계규약) | 분할 overlay 분배의 분할선과 좌표계 규약 (이관 문단 top · 자식 표시 국면 분배 생략 · 경계 분할 정규형 인코딩) | Accepted | 2026-08-26 | Layout, Text Editor, Document Model | 실질 대안 3개(엔진 본문 내 처리 / 시그니처 확장 / Editor 가 anchor 상시 전달) + 모듈 횡단 규약(editor 의 인코딩과 layout 의 국면 판별이 하나의 프로토콜을 공유하며, 시그니처가 불변이라 컴파일러가 위반을 잡지 못한다) + 되돌리기 비쌈(분할선 리터럴을 봉인한 기존 가드 다수의 의도적 재기준화를 동반) + "왜 캐럿 줄이 아니라 이관 문단의 top 인가 · 왜 문단 중간만 예외인가 · 왜 기존 봉인을 뒤집은 것이 회귀가 아닌가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0034](/Docs/Decisions/ADR-0034-여백프리셋의도채널의owner전환재seed) | 여백 프리셋 의도 채널의 owner 페이지 전환 재-seed (ADR-0019 트리거 확장) | Accepted | 2026-08-27 | Layout, Text Editor, UI | 실질 대안 3개(전역 sticky 유지 / owner 전환 재-seed / PageId→MarginPreset 맵 페이지별 보존) + 기존 ADR 이 명문화한 재-seed 트리거의 확장이라는 모듈 횡단 UI 규약 + 구현 불변 2건(전환으로만 발화 · 직전 owner 도 복원 대상)을 컴파일러가 잡지 못해 위반 시 DOCUNOTE-219 결함이 재발 + "왜 페이지를 옮기면 명시 선택이 리셋되는가" 는 6개월 뒤 되묻게 될 질문 |
| [ADR-0035](/Docs/Decisions/ADR-0035-페이지분할병합기능제외) | 페이지 분할·병합 기능 제외 (도메인 계약 존치 + 정리 예약) | Accepted | 2026-08-27 | Text Editor, Layout, Document Model, UI 조립 (Editor) | 실질 대안 3개(제외 / 존치·수리 / 분할만 동작 재정의) + 하루 전 확정(ADR-0032 의 합치기 병존 조항)의 역전 + 되돌리기 비싼 제품 범위 결정(기능 제거는 사용자 멘탈 모델·명세·테스트 전반을 되돌려야 함) + "왜 이 노트 앱에는 페이지 나누기·합치기가 없는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0036](/Docs/Decisions/ADR-0036-페이지표시슬라이스단일생산자계약) | 페이지 표시 슬라이스 단일 생산자 계약 (fit 1 · 슬라이스 1 · 소비자 3) | Accepted | 2026-08-27 | Layout, Rendering, Text Editor | 실질 대안 2개(슬라이스 질의 신설 / 잘린 lineLayout 반환) + 소비 범위 하위선택 2개(렌더만 / hit-test·캐럿까지) + 모듈 횡단 규약(렌더·hit-test·캐럿이 하나의 표시 슬라이스 생산자를 공유하고 렌더러는 좌표 산식을 재유도하지 않는다) + 되돌리기 비쌈(두 모듈 공개 인터페이스 동시 변경 + 텍스트 렌더 전면 재검) + "왜 렌더러가 문단을 통째로 그리지 않는가 · 왜 fit 산식이 하나뿐인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0037](/Docs/Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약) | 커서에서 페이지 식별자 소거 — 2-tuple 커서와 소비 시점 산출 계약 | Accepted | 2026-08-27 | Text Editor, Layout, UI 조립 (Editor), Image | 실질 대안 3개(재해석 규약 유지·강화 / 원천 재배치 전량 / 필드 제거) + 하위선택 2축(overlay 대상의 nullable 대 sealed 이원화 · promote 분할 매핑의 좌측 id 보존 대 반환 표면 노출) + 모듈 횡단 규약(editor·layout·application·presentation 이 공유하는 커서 형과 overlay 귀속 권위) + 되돌리기 비쌈(도메인 자료형·명령 계약·엔진 반환 표면 동시 개정 + 커서 조립 지점 전량 이동) + 선행 ADR-0031 이 스스로 남긴 잔여 위험의 종결이라 "왜 커서에 페이지가 없는가 · 왜 이미지만 대상 산출이 다른가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0038](/Docs/Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅) | 표시 경계의 자기정합 — 매체·로드 진입점의 재-layout 채택과 소비측 경계 스냅 | Accepted | 2026-08-28 | Layout, Rendering, Export, Library, Document Model, UI 조립 (Editor) | 실질 대안 3개(채택+스냅 병행 / 채택 단독 / 스냅 단독) + 하위선택 2개(진입점 각자 채택 대 스택 팩토리 반환) + 모듈 횡단 규약(화면·PDF·썸네일·로드가 공유하는 "렌더 대상 = 소비 엔진 자신의 layout 산출" 규칙과 저장 경계의 파생 힌트 강등) + 되돌리기 비쌈(매체 페이지 분할 정책 변경 — 내보낸 쪽수가 편집기와 달라질 수 있음) + **ADR-0036 전제 보완** (Decision Outcome 2 의 "같은 생산자 → 구조적 정합" 과 Consequences 의 "세 매체 동시 정합" 이 반증됐고, 0036 은 append-only 이므로 그 정정을 본 ADR 이 소유한다 — 0036 만 읽는 독자를 위한 역참조 동선) + "왜 매체가 저장된 경계를 믿지 않는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0039](/Docs/Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리) | 레이아웃 측정 정준 DPI 의 별도 이슈 분리 (기기·매체 무관 줄바꿈 결정론의 이연) | Accepted | 2026-08-28 | Layout, Rendering, Export, Library | 실질 대안 3개(별도 이슈 분리 / 본 이슈 포함 / 영구 수용) + 제품 목표(멀티 디바이스 시각 일관성)의 텍스트 축 처분을 확정 + 미채택 결정이라 코드에 흔적이 남지 않아 이 원장 행이 유일한 재개봉 지점 + "왜 PDF 쪽수가 편집기와 다른가 · 왜 기기마다 줄바꿈이 다른가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0040](/Docs/Decisions/ADR-0040-Import필터하이브리드정책) | Import picker MIME 필터 하이브리드 정책 (allowlist 안내 + 사후 검증 필수 결합) | Accepted | 2026-08-30 | Library, Document Management, Navigation | 실질 대안 3개(allowlist 단독 / `*/*` 단독 / 하이브리드) + 조사 단계 권고(`*/*` 단독)의 역전 + 되돌리기 비싼 채널 정책(필터를 좁히면 사용자가 자기 파일을 다시 못 고르고, 넓히면 검증 없이는 조용한 실패가 열린다 — 앞선 축소가 정확히 이 결함을 낳았다) + 모듈 횡단 규약("선택 게이트는 안내이지 판정이 아니며 형식 판정 권위는 Data 사후 검증이 단독 소유" 를 SAF·ACTION_VIEW 두 진입 채널에 공통 부과) + "왜 picker 가 .dnote 아닌 파일까지 보여주는가 · 왜 vendor MIME 을 정해 놓고 그것만으로 거르지 않는가" 는 6개월 뒤 반드시 다시 제기될 질문 |

## 번호 부여에 관한 기록

`ADR-0001` ~ `ADR-0015` 는 소급 등재분이다. 번호는 원장 신설 시점에 확정된 목록 순서를 따르며(선행 산출물이 ADR 링크를 담을 수 있도록 파일명 슬러그를 미리 고정했다), **결정일의 시간순과 완전히 일치하지 않는다** — 확인 가능한 1차 근거로 결정일을 실측한 결과 일부 항목의 실제 순서가 목록 순서와 달랐다. 번호는 전역 유일·영구 재사용 금지이므로 재부여하지 않는다. 시간순 조회는 결정일 열을 기준으로 한다.

소급분의 결정일은 **확인 가능한 1차 근거의 최초 기록일**이며 결정이 내려진 시각 자체는 아닐 수 있다. 각 ADR 의 "근거 기록" 절이 그 근거를 건별로 명시한다.
