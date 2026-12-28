# Decisions — ADR 원장

아키텍처 결정 기록(ADR)의 원장이다. 프로젝트 결정만 기록하고 개발 작업 절차의 결정은 등재하지 않는다 — [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md). 번호 `ADR-NNNN` 은 전 프로젝트 전역 유일하고 재사용하지 않는다. 등재 기준은 "실질 대안이 2개 이상이었고, 되돌리기 비싸거나 모듈 횡단 규약이거나 6개월 뒤 이유를 묻게 될 결정" 이며, 지역적 구현 선택은 등재하지 않는다.

결정이 뒤집히면 기존 ADR 을 고치지 않고 새 ADR 을 등재한 뒤, 구 ADR 머리 표의 상태 행을 `Superseded by` 로 바꾼다. 구 결정의 **일부만** 대체되는 경우에는 상태를 `Superseded by` 로 바꾸지 않는다 — 나머지가 여전히 유효하기 때문이다. 이때는 구 ADR 머리 표의 상태 행에 `Accepted (Decision Outcome N항 — ADR-NNNN 로 부분 대체)` 형태로 대체 범위를 부기하고, 새 ADR 의 대체 행과 Consequences 가 그 범위를 명시한다. **대체 범위 상세의 정본은 구 ADR 머리 표의 상태 행**이며, 이 원장의 상태 칸은 그 행에서 생성한 요약이다.

ADR 본문은 등재 이슈가 종결되기 전까지만 정정한다. 종결 뒤에는 머리 표 상태 · 대체 행 갱신, `## 근거 기록` 말미의 "후속 기록" 덧붙임, 결정 문면을 바꾸지 않는 형식 정정(링크 경로 · 앵커 · 오탈자)만 허용한다 — [ADR-0182](Decisions/ADR-0182-ADR본문수정가능범위.md). 작성 규약: [ADR 템플릿](Decisions/adr-template.md)

## 찾는 법

- **주제로**: [주제](#주제) 어휘에서 주제를 고르고 [주제별 결정](#주제별-결정)의 같은 이름 절을 본다. ADR 하나는 1~3개 주제 절에 나온다(`소속` 열 — 주 / 보조)
- **모듈로**: [모듈별 경로](#모듈별-경로)에서 Spec 을 골라 그 Spec 의 "관련 ADR" 절을 본다. 그 절은 ADR 마다 Spec 의 어느 절을 규정하는지 적는다
- **번호 · 결정일 · 상태로**: [원장](#원장) 표. `상태` 칸이 `Accepted` 로 시작하는 행이 현재 유효한 결정 집합이다

## 원장 갱신 절차

1. ADR 파일을 만들거나, 대체 관계가 생기면 구 ADR 의 상태 · 대체 행을 고친다. 새 번호는 등재 직전 `python3 tools/adr_ledger.py --next` 로 정하고(로컬 모든 브랜치의 최대 + 1 — 병행 이슈의 ADR 은 merge 전까지 각자의 브랜치에만 있다), ADR 파일을 만든 직후 커밋한다
2. 새 ADR 이면 [원장](#원장) 표에 행을 쓰고 **주제**(아래 어휘에서 1~3개, 쉼표 구분, 첫째가 주 주제)와 **등재 사유** 칸을 채운다. 번호 칸은 `ADR-NNNN` 이면 되고, 제목 · 상태 · 결정일 칸은 비워 둔다. 어휘에 맞는 주제가 없으면 같은 커밋에서 [주제](#주제) 표에 행을 추가한다(이름에 쉼표를 쓰지 않는다)
3. `python3 tools/adr_ledger.py --write` 를 실행한다 — 번호 · 제목 · 상태 · 결정일 칸과 주제별 절 · 모듈별 경로 표를 ADR 파일 · Spec 에서 다시 만든다

원장 정합(행 대응 · 머리 표 · 주제 · 생성 영역 최신성 · 관계 대칭)은 문서 게이트 G9 가 검사한다.

## 주제

| 주제 | 범위 |
|---|---|
| 아키텍처 · 기반 기술 | 레이어 구조, 프레임워크 · 라이브러리 채택, DI, 명령 dispatch, 모듈 귀속과 공통 계약 |
| 좌표 · 단위 | EMU, 좌표 공간 체인, element geometry 기준 |
| 뷰포트 · 화면 배치 | 확대 · 이동 변환, 초기 배치, 페이지 원점 · 정렬, 위치 복원, 캔버스 extent |
| 페이지 구조 · 오버플로 | 사용자 페이지와 오버플로 페이지, 격상, 분할 · 병합, 표시 슬라이스, cover 불변식 |
| 텍스트 레이아웃 · 측정 | 줄바꿈 · 측정 DPI, 폰트, 시각 라인, caret 상한, 퇴화 구성 |
| 커서 | 커서 식별 · 형상, affinity, 방향 이동, 목표 X |
| 커서 추종 스크롤 | 커서 변화에 따른 화면 추종 |
| 텍스트 선택 | long-press · 핸들 · 탭 단위 선택, 전체 선택, 컨텍스트 메뉴, 선택 수명 |
| 텍스트 편집 명령 | 선택 대체 · 삭제, 클립보드, Run 착지, 서식 carrier · 의도 |
| IME · 키보드 입력 | IME 버퍼 정합, 세션 활성 축, EditorInfo, 하드웨어 키보드 · 구성 변경 |
| focus · 편집형 필드 | Editor focus 재획득, 편집형 필드 양보 · claim, 별도 window 의 focus, 드롭다운 확정 |
| 페이지 명령 | 페이지 삽입 · 삭제와 대상 페이지 권위 |
| 페이지 설정 | 용지 · 여백 · 방향, 프리셋 의도 채널, 페이지별 레이아웃 |
| 저장 · 복구 | 자동 저장, 저장 실패 표면화 · 재시도, 복구 스냅샷, 파일 내구성 |
| 문서 파일 · Library | `.typen` 포맷 · 직렬화, 저장 경계 · SAF, Import / Export, Library 항목 |
| 앱 셸 · 내비게이션 | Activity · task, 라우트와 백 스택, back 처리, 외부 열기 진입, 사용자 확인 연산의 실행 수명과 결과 알림 |
| Undo · Redo | 되돌리기 단위 · 사슬, 되돌림 지점 산출 · 노출 · 강조 |
| 도형 · 이미지 조작 | 선택 · hit, 변형, 배치 경계(벽 규칙), 겹침 순서, 선택 chrome, element 종류 |
| 손글씨 · 그리기 | 브러시 엔진, 그리기 drag 경로, 지우개, DRAW 탭 도구 상태 |
| 이미지 삽입 | 배치 모드 · 기본 크기 |
| 수식 | 수식 조판 엔진 · 수식 폰트, 수식의 문서 자리, 조판 결과 저장, 수식 편집 · 복사 · 붙여넣기 |
| 색상 팔레트 | 스와치, 팝업 형식 · 창 모달, 커스텀 색, 최근 사용 색, 스포이드 |
| 입력 제스처 공통 | 제스처 엔진 귀속 · 판정 규칙, 제스처 경로 신선도, 시스템 터치 취소 |
| 렌더링 층 | 화면 합성층 소유, caret 점멸, clip, 선택 하이라이트 층, 측정 · 래스터 드리프트 |
| 문서 체계 | 문서 위계 · 버전 체계 · Spec 구성 · 가이드 · ADR 원장 규약 |
| 테스트 체계 | 테스트 계층 · 실행 격리 · 커버리지 정책 · 디자인 정합 수단 · 테스트 seam |
| 성능 측정 | 프레임 · 메모리 성능의 측정 수단 · 측정 빌드 · 판정 정의 · 측정의 쓰임 |
| 저장소 구성 | 저장소 구성 · 브랜치 · worktree 위치, 문서 원본 위치와 Wiki 게시 |

## 모듈별 경로

Spec 이 있는 모듈은 그 Spec 의 "관련 ADR" 절이 모듈별 결정 목록이다. Spec 이 없는 영역(문서 체계, 테스트 체계, 저장소 구성)은 [주제별 결정](#주제별-결정)의 같은 이름 절을 본다.

<!-- ADR-LEDGER MODULES BEGIN -->
| 모듈 Spec | 관련 ADR 절 |
|---|---|
| [Domain Model Spec](Specs/domain-model/domain-model-spec.md) | §9 관련 ADR |
| [Editor Spec](Specs/editor/editor-spec.md) | §17 관련 ADR |
| [Export Spec](Specs/export/export-spec.md) | §7 관련 ADR |
| [.typen 형식 Spec](Specs/file-format/file-format-spec.md) | §12 관련 ADR |
| [수식 Spec](Specs/formula/formula-spec.md) | §10 관련 ADR |
| [Foundation Spec](Specs/foundation/foundation-spec.md) | §7 관련 ADR |
| [Gesture Spec](Specs/gesture/gesture-spec.md) | §14 관련 ADR |
| [Handwriting Spec](Specs/handwriting/handwriting-spec.md) | §10 관련 ADR |
| [Image Spec](Specs/image/image-spec.md) | §10 관련 ADR |
| [LayoutEngine Spec](Specs/layout-engine/layout-engine-spec.md) | §18 관련 ADR |
| [Library Spec](Specs/library/library-spec.md) | §13 관련 ADR |
| [사용자 설정 Spec](Specs/preferences/preferences-spec.md) | §8 관련 ADR |
| [Renderer Spec](Specs/renderer/renderer-spec.md) | §17 관련 ADR |
| [Shape Spec](Specs/shape/shape-spec.md) | §10 관련 ADR |
| [Storage Spec](Specs/storage/storage-spec.md) | §11 관련 ADR |
| [UI 조립 Spec](Specs/ui-assembly/ui-assembly-spec.md) | §20 관련 ADR |
<!-- ADR-LEDGER MODULES END -->

## 주제별 결정

<!-- ADR-LEDGER TOPICS BEGIN -->
### 아키텍처 · 기반 기술

47건 (주 21 · 보조 26)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0001](Decisions/ADR-0001-클린아키텍처MVVM채택.md) | 클린 아키텍처 + MVVM 채택 | Accepted · 부분 대체 → [ADR-0316](Decisions/ADR-0316-최상위를Gradle모듈로나누고계층은모듈안에둔다.md) · [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 2025-10-07 | 주 |
| [ADR-0002](Decisions/ADR-0002-JetpackCompose전면전환.md) | Jetpack Compose 전면 전환 | Accepted | 2025-11-05 | 주 |
| [ADR-0003](Decisions/ADR-0003-KotlinxSerialization채택.md) | Kotlinx Serialization 채택 (Gson 폐기) | Accepted | 2025-10-14 | 주 |
| [ADR-0008](Decisions/ADR-0008-KoinDI채택.md) | Koin DI 채택 | Accepted | 2025-11-19 | 주 |
| [ADR-0012](Decisions/ADR-0012-명령dispatchSSoT.md) | 명령 dispatch SSoT (keystone ②) | Accepted | 2026-05-31 | 주 |
| [ADR-0143](Decisions/ADR-0143-명령dispatch본문의동기완주계약과비동기전환여지폐기.md) | 명령 dispatch 본문의 동기 완주 계약 | Accepted | 2026-09-24 | 주 |
| [ADR-0146](Decisions/ADR-0146-사용자설정영속계층의typedDataStore채택과문서저장경계밖앱전역설정파일.md) | 사용자 설정 영속 계층 | Accepted | 2026-09-25 | 주 |
| [ADR-0194](Decisions/ADR-0194-composition범위코루틴결과의메인스레드반영규약.md) | composition 범위 코루틴 결과의 메인 스레드 반영 규약 | Accepted | 2026-10-06 | 주 |
| [ADR-0225](Decisions/ADR-0225-원본상주바이트예산은힙상한의16분의1.md) | 원본 상주 바이트 예산은 힙 상한의 1/16 | Accepted | 2026-10-10 | 주 |
| [ADR-0231](Decisions/ADR-0231-상주재계획계기는원본구성변화와저장소의고정전환신호다.md) | 상주 재계획 계기는 원본 구성 변화와 저장소의 고정 전환 신호다 | Accepted | 2026-10-10 | 주 |
| [ADR-0232](Decisions/ADR-0232-상주계획은지연계획과저장소세대로검증하는페이지기억을쓴다.md) | 상주 계획은 지연 계획과 저장소 세대로 검증하는 페이지 기억을 쓴다 | Accepted | 2026-10-11 | 주 |
| [ADR-0253](Decisions/ADR-0253-앱매니페스트에largeHeap을선언한다.md) | 앱 매니페스트에 largeHeap 을 선언한다 | Accepted | 2026-10-14 | 주 |
| [ADR-0258](Decisions/ADR-0258-편집엔진공개인터페이스는프로덕션소비자가쓰는멤버로한정하고UndoRedo는명령실행으로만들어간다.md) | 편집 엔진 공개 인터페이스는 프로덕션 소비자가 쓰는 멤버로 한정하고 Undo · Redo 는 명령 실행으로만 들어간다 | Accepted | 2026-10-15 | 주 |
| [ADR-0260](Decisions/ADR-0260-편집명령의실행속성은편집엔진의전수분기하나가소유하고명령타입에두지않는다.md) | 편집 명령의 실행 속성은 편집 엔진의 전수 분기 하나가 소유하고 명령 타입에 두지 않는다 | Accepted | 2026-10-15 | 주 |
| [ADR-0262](Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md) | 렌더 스택 조립은 Rendering 모듈의 조립 함수 하나가 맡고 매체 차이는 이미지 비트맵 캐시 인자로만 표현한다 | Accepted | 2026-10-16 | 주 |
| [ADR-0272](Decisions/ADR-0272-로그는로깅포트와Android구현객체하나로내고비디버그빌드는info이상을낸다.md) | 로그는 로깅 포트와 Android 구현 객체 하나로 내고 비디버그 빌드는 info 이상을 낸다 | Accepted · 부분 대체 → [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 2026-10-16 | 주 |
| [ADR-0275](Decisions/ADR-0275-번들서드파티고지의정본은APK자산LICENSEtxt하나이고앱화면은그전문을보인다.md) | 번들 서드파티 고지의 정본은 APK 자산 LICENSE.txt 하나이고 앱 화면은 그 전문을 보인다 | Accepted · 부분 대체 → [ADR-0312](Decisions/ADR-0312-제품이름Typen과패키지파일형식식별자변경.md) | 2026-10-17 | 주 |
| [ADR-0316](Decisions/ADR-0316-최상위를Gradle모듈로나누고계층은모듈안에둔다.md) | 최상위를 Gradle 모듈로 나누고 계층은 모듈 안에 둔다 | Superseded → [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 2026-12-24 | 주 |
| [ADR-0318](Decisions/ADR-0318-Compose를쓰지않는모듈의불변클래스는목록으로알린다.md) | Compose 를 쓰지 않는 모듈의 불변 클래스는 목록으로 알린다 | Accepted | 2026-12-24 | 주 |
| [ADR-0319](Decisions/ADR-0319-platform묶음을두고로깅을인터페이스와Android구현모듈로나눈다.md) | platform 묶음을 두고 로깅을 인터페이스와 Android 구현 모듈로 나눈다 | Accepted · 부분 대체 → [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 2026-12-27 | 주 |
| [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 앱 패키지 아래의 폴더를 모듈로 삼고 모듈 안에서 층을 나눈다 | Accepted | 2026-12-28 | 주 |
| [ADR-0004](Decisions/ADR-0004-dnote자체포맷채택.md) | 자체 `.dnote` 포맷 채택 (.docx 호환 폐기) | Accepted · 부분 대체 → [ADR-0312](Decisions/ADR-0312-제품이름Typen과패키지파일형식식별자변경.md) | 2026-04-26 | 보조 |
| [ADR-0005](Decisions/ADR-0005-자체벡터브러시엔진채택.md) | 자체 벡터 브러시 엔진 채택 (Android Ink API 폐기) | Accepted | 2025-11-25 | 보조 |
| [ADR-0006](Decisions/ADR-0006-SAF앱전용내부저장소.md) | SAF 기반 외부 I/O + 앱 전용 내부 저장소 | Accepted | 2026-04-29 | 보조 |
| [ADR-0007](Decisions/ADR-0007-앱내장폰트채택.md) | 앱 내장 폰트 + FontFamily enum 채택 | Accepted | 2026-04-29 | 보조 |
| [ADR-0011](Decisions/ADR-0011-가역Viewport변환계약.md) | 가역 Viewport 변환 계약 (keystone ①) | Accepted | 2026-05-31 | 보조 |
| [ADR-0014](Decisions/ADR-0014-제스처엔진presentation귀속.md) | 제스처 엔진 presentation 귀속 (판정 / 라우팅 / 실행 3단 분리) | Accepted | 2026-06-01 | 보조 |
| [ADR-0066](Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md) | 편집 엔진 LayoutEngine 참조의 재생성 시 재바인딩 | Accepted | 2026-09-03 | 보조 |
| [ADR-0157](Decisions/ADR-0157-PageElement종류분기의포괄갈래금지와종류집합트립와이어.md) | PageElement 종류 분기의 포괄 갈래 금지와 종류 집합 트립와이어 | Accepted | 2026-09-27 | 보조 |
| [ADR-0203](Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) | 이미지 원본 바이트의 문서 값 운반과 도달성 회수 | Accepted · 부분 대체 → [ADR-0215](Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 2026-10-07 | 보조 |
| [ADR-0204](Decisions/ADR-0204-렌더파이프라인전역캐시무효화진입점의폐지.md) | 렌더 파이프라인 전역 캐시 무효화 진입점의 폐지 | Accepted · 부분 대체 → [ADR-0230](Decisions/ADR-0230-편집비트맵캐시는편집세션해제때비운다.md) | 2026-10-07 | 보조 |
| [ADR-0215](Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 문서 원본의 문서 값 밖 보유와 페이지 단위 컨테이너 형식 3.0 | Accepted · 부분 대체 → [ADR-0224](Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md) | 2026-10-09 | 보조 |
| [ADR-0217](Decisions/ADR-0217-원본상주범위와LOD표시.md) | 원본 상주 범위와 LOD 표시 | Accepted · 부분 대체 → [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 2026-10-09 | 보조 |
| [ADR-0219](Decisions/ADR-0219-이미지긴변상한산식의Domain단일권위와표본정확축소디코드.md) | 이미지 긴 변 상한 산식의 Domain 단일 권위와 표본 + 정확 축소 디코드 | Accepted · 부분 대체 → [ADR-0239](Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md) · [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 2026-10-09 | 보조 |
| [ADR-0221](Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md) | 원본 조회는 렌더 매체 문맥이 운반한다 | Accepted | 2026-10-09 | 보조 |
| [ADR-0229](Decisions/ADR-0229-외부dnote검사는Import게이트한곳에서두ZIP해석의대조로한다.md) | 외부 .dnote 검사는 Import 게이트 한 곳에서 두 ZIP 해석의 대조로 한다 | Accepted | 2026-10-10 | 보조 |
| [ADR-0230](Decisions/ADR-0230-편집비트맵캐시는편집세션해제때비운다.md) | 편집 비트맵 캐시는 편집 세션 해제 때 비운다 | Accepted · 부분 대체 → [ADR-0249](Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md) | 2026-10-10 | 보조 |
| [ADR-0241](Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md) | 사용자가 확인한 문서 연산은 앱 수명에서 완주하고 결과는 앱 수준 알림으로 뜬다 | Accepted | 2026-10-11 | 보조 |
| [ADR-0249](Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md) | 편집 이미지 비트맵 캐시는 지금 편집 세션의 해제에서만 전부 비운다 | Accepted | 2026-10-14 | 보조 |
| [ADR-0254](Decisions/ADR-0254-pagelocal좌표를content픽셀에놓는위치계산은공개위치합성함수하나가맡는다.md) | page-local 좌표를 content 픽셀에 놓는 위치 계산은 공개 위치 합성 함수 하나가 맡는다 | Accepted | 2026-10-14 | 보조 |
| [ADR-0255](Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md) | 렌더 경로의 dpi 는 매체 문맥 하나에서 읽고 렌더러는 dpi 를 생성 인자로 받지 않는다 | Accepted | 2026-10-14 | 보조 |
| [ADR-0256](Decisions/ADR-0256-LayoutEngine은역할인터페이스의합성으로두고소비자는쓰는역할타입만받는다.md) | LayoutEngine 은 역할 인터페이스의 합성으로 두고 소비자는 쓰는 역할 타입만 받는다 | Accepted | 2026-10-15 | 보조 |
| [ADR-0279](Decisions/ADR-0279-수식은고정버전typst공식엔진을네이티브로내장해조판하고Frame을앱렌더러가그린다.md) | 수식은 고정 버전 typst 공식 엔진을 네이티브로 내장해 조판하고 엔진의 Frame 을 앱 렌더러가 그린다 | Accepted | 2026-10-18 | 보조 |
| [ADR-0312](Decisions/ADR-0312-제품이름Typen과패키지파일형식식별자변경.md) | 제품 이름 Typen 과 패키지 · 파일 형식 식별자 변경 | Accepted | 2026-12-21 | 보조 |
| [ADR-0317](Decisions/ADR-0317-공용테스트도구는타입의모듈에두고저장소전체소스검사는전용모듈에둔다.md) | 공용 테스트 도구는 타입의 모듈에 두고 저장소 전체 소스 검사는 전용 모듈에 둔다 | Accepted · 부분 대체 → [ADR-0320](Decisions/ADR-0320-새Android모듈은AGP내장Kotlin으로컴파일하고테스트환경도구는전용모듈에둔다.md) · [ADR-0322](Decisions/ADR-0322-구조규칙은컴파일된클래스와import로검사하고위반은예외목록으로줄여간다.md) | 2026-12-24 | 보조 |
| [ADR-0320](Decisions/ADR-0320-새Android모듈은AGP내장Kotlin으로컴파일하고테스트환경도구는전용모듈에둔다.md) | 새 Android 모듈은 AGP 내장 Kotlin 으로 컴파일하고 테스트 환경 도구는 전용 모듈에 둔다 | Accepted | 2026-12-27 | 보조 |
| [ADR-0322](Decisions/ADR-0322-구조규칙은컴파일된클래스와import로검사하고위반은예외목록으로줄여간다.md) | 구조 규칙은 컴파일된 클래스와 import 로 검사하고 위반은 예외 목록으로 줄여 간다 | Accepted | 2026-12-28 | 보조 |

### 좌표 · 단위

10건 (주 5 · 보조 5)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0009](Decisions/ADR-0009-EMU정수좌표단위채택.md) | EMU 정수 좌표 단위 채택 (ISO/IEC 29500) | Accepted | 2025-10-07 | 주 |
| [ADR-0010](Decisions/ADR-0010-element좌표owner페이지로컬EMU.md) | element geometry = owner page-local 절대 EMU | Accepted | 2026-07-07 | 주 |
| [ADR-0059](Decisions/ADR-0059-좌표공간체인TextBlocklocal편입과가산규칙소유.md) | 좌표 공간 체인의 TextBlock-local 편입과 가산 규칙 소유 | Accepted | 2026-09-02 | 주 |
| [ADR-0254](Decisions/ADR-0254-pagelocal좌표를content픽셀에놓는위치계산은공개위치합성함수하나가맡는다.md) | page-local 좌표를 content 픽셀에 놓는 위치 계산은 공개 위치 합성 함수 하나가 맡는다 | Accepted | 2026-10-14 | 주 |
| [ADR-0263](Decisions/ADR-0263-PDF페이지박스는실효치수를정수반올림한pt다.md) | PDF 페이지 박스는 실효 치수를 정수 반올림한 pt 다 | Accepted | 2026-10-16 | 주 |
| [ADR-0033](Decisions/ADR-0033-분할overlay분배의분할선과좌표계규약.md) | 분할 overlay 분배의 분할선과 좌표계 규약 | Superseded → [ADR-0035](Decisions/ADR-0035-페이지분할병합기능제외.md) | 2026-08-26 | 보조 |
| [ADR-0269](Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md) | 이미지 삽입 원본 크기는 기기와 무관한 고정 96 dpi 로 환산한다 | Accepted | 2026-10-16 | 보조 |
| [ADR-0304](Decisions/ADR-0304-획강조글로우면경로는획원점기준좌표로펼쳐같은모양이면재사용하고위치는그릴때옮긴다.md) | 획 강조 글로우 면 경로는 획 원점 기준 좌표로 펼쳐 같은 모양이면 재사용하고, 위치는 그릴 때 옮긴다 | Accepted | 2026-10-21 | 보조 |
| [ADR-0309](Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 도형 그리기 끝점 clamp 는 배치 산식 한 함수가 하고, 사각형 clamp helper 는 domain 에 둔다 | Accepted | 2026-10-21 | 보조 |
| [ADR-0310](Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 편집 화면의 이웃 페이지 사이에 간격을 두고, 간격 안 포인터는 가까운 페이지의 사각형 밖으로 처분한다 | Accepted | 2026-10-24 | 보조 |

### 뷰포트 · 화면 배치

28건 (주 14 · 보조 14)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0011](Decisions/ADR-0011-가역Viewport변환계약.md) | 가역 Viewport 변환 계약 (keystone ①) | Accepted | 2026-05-31 | 주 |
| [ADR-0013](Decisions/ADR-0013-ViewportCenterPivot채택.md) | Viewport center-pivot 채택 (origin=0 봉인 폐기) | Accepted | 2026-06-04 | 주 |
| [ADR-0076](Decisions/ADR-0076-축소퇴화밴드의문서전체세로중앙수렴.md) | 축소 퇴화 구간의 문서 전체 세로 중앙 수렴 | Superseded → [ADR-0201](Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md) | 2026-09-04 | 주 |
| [ADR-0079](Decisions/ADR-0079-초기배치기준높이의IME인셋이전측정높이채택.md) | 초기 배치 기준 높이의 IME 인셋 이전 측정 높이 채택 | Accepted | 2026-09-04 | 주 |
| [ADR-0099](Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택.md) | 콘텐츠 캔버스 노드 extent 의 플랫폼 예산 절사 채택 | Accepted | 2026-09-12 | 주 |
| [ADR-0145](Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) | 폭이 다른 페이지의 가로 중심축 정렬과 페이지 원점 2D 단일 권위 | Accepted · 부분 대체 → [ADR-0162](Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환.md) · [ADR-0202](Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) · [ADR-0310](Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 2026-09-25 | 주 |
| [ADR-0154](Decisions/ADR-0154-마지막뷰포트위치의앱로컬항목별사이드카영속과위치전용복원.md) | 마지막 뷰포트 위치의 앱 로컬 항목별 사이드카 영속과 위치 전용 복원 | Accepted | 2026-09-27 | 주 |
| [ADR-0155](Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md) | 잔여 재생성 경로에서 뷰포트 위치를 재열기와 같은 영속 경로로 복원 | Accepted | 2026-09-27 | 주 |
| [ADR-0156](Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정.md) | 사용자 변형 래치가 거짓인 구간의 기준 변환은 초기 배치 반영 여부로 가른다 | Accepted | 2026-09-27 | 주 |
| [ADR-0200](Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) | 페이지 배열 축(상하 · 좌우)의 선택 · 영속 · 전환 | Accepted · 부분 대체 → [ADR-0310](Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 2026-10-07 | 주 |
| [ADR-0201](Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md) | pan 경계의 주축 화면 중앙 한계와 교차축 여유 중앙 수렴 | Accepted | 2026-10-07 | 주 |
| [ADR-0257](Decisions/ADR-0257-편집화면뷰포트writer는중재기하나가코드에적힌순서로처리한다.md) | 편집 화면 뷰포트 writer 는 중재기 하나가 코드에 적힌 순서로 처리한다 | Accepted | 2026-10-15 | 주 |
| [ADR-0292](Decisions/ADR-0292-수식편집패널이열린동안편집화면크기를연순간그대로고정해키보드로줄지않게한다.md) | 수식 편집 패널이 열린 동안 편집 화면 크기를 연 순간 그대로 고정해 키보드로 줄지 않게 한다 | Accepted | 2026-10-19 | 주 |
| [ADR-0310](Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 편집 화면의 이웃 페이지 사이에 간격을 두고, 간격 안 포인터는 가까운 페이지의 사각형 밖으로 처분한다 | Accepted | 2026-10-24 | 주 |
| [ADR-0026](Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유.md) | viewport 경계 clip 의 Editor 합성층 소유 (캔버스 콘텐츠는 viewport rect 를 넘지 않는다) | Accepted | 2026-08-18 | 보조 |
| [ADR-0055](Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md) | Activity 구성 변경 처리 정책 | Accepted · 부분 대체 → [ADR-0155](Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md) | 2026-08-31 | 보조 |
| [ADR-0090](Decisions/ADR-0090-페이지별상이레이아웃공식화와좌측정렬X원점공유.md) | 페이지별 상이 레이아웃의 공식 승인과 좌측 정렬·X 원점 공유 규약 | Accepted · 부분 대체 → [ADR-0135](Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) · [ADR-0145](Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) · [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-09 | 보조 |
| [ADR-0117](Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리.md) | 텍스트 선택 드래그의 뷰포트 가장자리 자동 스크롤 | Accepted · 부분 대체 → [ADR-0120](Decisions/ADR-0120-가장자리자동스크롤tick의시각을주입시계의실경과로.md) | 2026-09-18 | 보조 |
| [ADR-0202](Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) | 커서 추종 · 되돌림 노출의 양축 최소 이동 | Accepted | 2026-10-07 | 보조 |
| [ADR-0208](Decisions/ADR-0208-그리기경로와조기종결뒤남은포인터의엔진승격양보.md) | 그리기 경로와 조기 종결 뒤 남은 포인터의 엔진 승격 양보 | Accepted · 부분 대체 → [ADR-0214](Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) · [ADR-0305](Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md) | 2026-10-08 | 보조 |
| [ADR-0234](Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md) | 페이지 명령 뒤 커서 보존과 적용 전 화면 중앙 자리 유지 | Accepted | 2026-10-11 | 보조 |
| [ADR-0240](Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다.md) | 콘텐츠 Canvas 재기록은 가시 페이지 집합 · 문서 변경으로 한정한다 | Accepted · 부분 대체 → [ADR-0250](Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md) | 2026-10-11 | 보조 |
| [ADR-0246](Decisions/ADR-0246-편집화면의프레임단위상태는그리는단계에서읽고뷰포트변환은composition밖에서읽는다.md) | 편집 화면의 프레임 단위 상태는 그리는 단계에서 읽고 뷰포트 변환은 composition 밖에서 읽는다 | Accepted · 부분 대체 → [ADR-0248](Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다.md) · [ADR-0250](Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md) | 2026-10-11 | 보조 |
| [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 편집 화면 원본 이미지 비트맵은 그리기 밖에서 디코드하고 준비 전에는 LOD 를 그린다 | Accepted | 2026-10-14 | 보조 |
| [ADR-0248](Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다.md) | 편집 화면의 뷰포트 변환은 명시 GraphicsLayer 속성으로 배치 단계에서 반영한다 | Accepted | 2026-10-14 | 보조 |
| [ADR-0250](Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md) | 편집 화면 변환 노드의 여백은 viewport 를 최소 배율로 나눈 값으로 배율과 무관하게 둔다 | Accepted | 2026-10-14 | 보조 |
| [ADR-0305](Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md) | 올가미 경로의 시작 창은 시간만으로 닫고, 손가락의 페이지 밖 시작은 시작 창 동안 처분을 미룬다 | Accepted | 2026-10-21 | 보조 |
| [ADR-0311](Decisions/ADR-0311-편집화면페이지chrome은그림자없이용지바로바깥화면1px테두리만그린다.md) | 편집 화면 페이지 chrome 은 그림자 없이 용지 바로 바깥의 화면 1 px 테두리만 그린다 | Accepted | 2026-10-24 | 보조 |

### 페이지 구조 · 오버플로

12건 (주 7 · 보조 5)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0023](Decisions/ADR-0023-오버플로cover불변식합집합모델확정.md) | 오버플로 페이지 cover 불변식의 합집합 모델 확정 | Accepted | 2026-08-14 | 주 |
| [ADR-0025](Decisions/ADR-0025-오버플로자식EphemeralPage식별자의reflow간안정성.md) | 오버플로 자식 EphemeralPage 식별자의 reflow 간 안정성 (순번 재사용) | Accepted | 2026-08-17 | 주 |
| [ADR-0029](Decisions/ADR-0029-격상실패표면화및관측성정책.md) | 격상 실패의 사용자 표면화와 관측성 (Snackbar + invariantId 채록, 재시도 미도입) | Accepted | 2026-08-19 | 주 |
| [ADR-0030](Decisions/ADR-0030-격상산출물의배치와읽기순서보존계약.md) | 격상 산출물의 배치·읽기 순서 보존 계약 (split 동형 동반 이관) | Accepted | 2026-08-20 | 주 |
| [ADR-0033](Decisions/ADR-0033-분할overlay분배의분할선과좌표계규약.md) | 분할 overlay 분배의 분할선과 좌표계 규약 | Superseded → [ADR-0035](Decisions/ADR-0035-페이지분할병합기능제외.md) | 2026-08-26 | 주 |
| [ADR-0035](Decisions/ADR-0035-페이지분할병합기능제외.md) | 페이지 분할·병합 기능 제외 | Accepted | 2026-08-27 | 주 |
| [ADR-0036](Decisions/ADR-0036-페이지표시슬라이스단일생산자계약.md) | 페이지 표시 슬라이스 단일 생산자 계약 | Accepted | 2026-08-27 | 주 |
| [ADR-0032](Decisions/ADR-0032-페이지삭제의파괴적명령화와자식승계의미론.md) | 페이지 삭제의 파괴적 명령화와 자식 승계 의미론 | Accepted · 부분 대체 → [ADR-0035](Decisions/ADR-0035-페이지분할병합기능제외.md) | 2026-08-26 | 보조 |
| [ADR-0038](Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) | 표시 경계의 자기정합 | Accepted | 2026-08-28 | 보조 |
| [ADR-0058](Decisions/ADR-0058-표시경계보존불변식과boundarymetric자기검증.md) | 표시 경계 보존 불변식(I-LE3)과 boundary metric 의 산출 원본 자기 검증 (ADR-0038·0055 보완) | Accepted | 2026-09-01 | 보조 |
| [ADR-0059](Decisions/ADR-0059-좌표공간체인TextBlocklocal편입과가산규칙소유.md) | 좌표 공간 체인의 TextBlock-local 편입과 가산 규칙 소유 | Accepted | 2026-09-02 | 보조 |
| [ADR-0259](Decisions/ADR-0259-Run분할산식은공용함수하나가맡고서로게이트경계보정은호출자가경계정책인자로고른다.md) | Run 분할 산식은 공용 함수 하나가 맡고 서로게이트 경계 보정은 호출자가 경계 정책 인자로 고른다 | Accepted | 2026-10-15 | 보조 |

### 텍스트 레이아웃 · 측정

26건 (주 18 · 보조 8)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0007](Decisions/ADR-0007-앱내장폰트채택.md) | 앱 내장 폰트 + FontFamily enum 채택 | Accepted | 2026-04-29 | 주 |
| [ADR-0038](Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) | 표시 경계의 자기정합 | Accepted | 2026-08-28 | 주 |
| [ADR-0039](Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리.md) | 레이아웃 측정 정준 DPI 의 별도 이슈 분리 (기기·매체 무관 줄바꿈 결정론의 이연) | Superseded → [ADR-0123](Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) | 2026-08-28 | 주 |
| [ADR-0058](Decisions/ADR-0058-표시경계보존불변식과boundarymetric자기검증.md) | 표시 경계 보존 불변식(I-LE3)과 boundary metric 의 산출 원본 자기 검증 (ADR-0038·0055 보완) | Accepted | 2026-09-01 | 주 |
| [ADR-0061](Decisions/ADR-0061-시각라인이웃해상의LayoutEngine소유.md) | 시각 라인 이웃 해상의 LayoutEngine 소유 | Accepted · 부분 대체 → [ADR-0064](Decisions/ADR-0064-시각라인이웃산출커서의표시페이지정합보정.md) · [ADR-0108](Decisions/ADR-0108-시각라인caret상한의endCharOffset승격.md) · [ADR-0264](Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다.md) | 2026-09-02 | 주 |
| [ADR-0066](Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md) | 편집 엔진 LayoutEngine 참조의 재생성 시 재바인딩 | Accepted | 2026-09-03 | 주 |
| [ADR-0096](Decisions/ADR-0096-퇴화구성의강제1줄진행채택.md) | 퇴화 구성의 강제 1줄 진행 채택 | Accepted · 부분 대체 → [ADR-0102](Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장.md) | 2026-09-09 | 주 |
| [ADR-0102](Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장.md) | 강제 1줄·1문자의 페이지 경계 가시성 | Accepted · 부분 대체 → [ADR-0265](Decisions/ADR-0265-적중게이트의텍스트extent는그페이지가시줄상자의합집합이다.md) | 2026-09-15 | 주 |
| [ADR-0108](Decisions/ADR-0108-시각라인caret상한의endCharOffset승격.md) | 시각 라인 caret 상한의 `endCharOffset` 승격 | Accepted | 2026-09-17 | 주 |
| [ADR-0112](Decisions/ADR-0112-퇴화구성upstreamcaretX의본문폭초과수용.md) | 퇴화 구성 upstream caret X 의 본문 폭 초과 수용 | Accepted | 2026-09-18 | 주 |
| [ADR-0123](Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) | 레이아웃 측정 정준 DPI 72f 채택과 측정·래스터 PaintPool 역할 분리 | Accepted | 2026-09-21 | 주 |
| [ADR-0124](Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택.md) | 텍스트 측정·래스터 Paint 의 선형 advance 채택 | Accepted | 2026-09-21 | 주 |
| [ADR-0125](Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인.md) | 측정↔래스터 드리프트의 세그먼트 drawText 유지와 상한 봉인 | Accepted | 2026-09-21 | 주 |
| [ADR-0126](Decisions/ADR-0126-구문서의로드재레이아웃자동흡수와앱내무고지.md) | 구 문서의 로드 재-layout 자동 흡수와 앱 내 무고지 | Accepted | 2026-09-21 | 주 |
| [ADR-0256](Decisions/ADR-0256-LayoutEngine은역할인터페이스의합성으로두고소비자는쓰는역할타입만받는다.md) | LayoutEngine 은 역할 인터페이스의 합성으로 두고 소비자는 쓰는 역할 타입만 받는다 | Accepted | 2026-10-15 | 주 |
| [ADR-0264](Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다.md) | 줄 가로 배치는 도메인 단일 산식이 정하고 렌더와 레이아웃 질의가 같은 값을 소비한다 | Accepted | 2026-10-16 | 주 |
| [ADR-0265](Decisions/ADR-0265-적중게이트의텍스트extent는그페이지가시줄상자의합집합이다.md) | 적중 게이트의 텍스트 extent 는 그 페이지 가시 줄 상자의 합집합이다 | Accepted | 2026-10-16 | 주 |
| [ADR-0266](Decisions/ADR-0266-줄간격으로늘어난공간은글자위에두고caret은글자높이선택은줄박스를쓴다.md) | 줄 간격으로 늘어난 공간은 글자 위에 두고 caret 은 글자 높이, 선택은 줄 박스를 쓴다 | Accepted | 2026-10-16 | 주 |
| [ADR-0036](Decisions/ADR-0036-페이지표시슬라이스단일생산자계약.md) | 페이지 표시 슬라이스 단일 생산자 계약 | Accepted | 2026-08-27 | 보조 |
| [ADR-0064](Decisions/ADR-0064-시각라인이웃산출커서의표시페이지정합보정.md) | 시각 라인 이웃 산출 커서의 표시 페이지 정합 | Accepted · 부분 대체 → [ADR-0108](Decisions/ADR-0108-시각라인caret상한의endCharOffset승격.md) | 2026-09-02 | 보조 |
| [ADR-0067](Decisions/ADR-0067-단어경계산식의플랫폼BreakIterator위임.md) | 단어 경계 산식의 플랫폼 BreakIterator 위임 | Superseded → [ADR-0073](Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재.md) | 2026-09-03 | 보조 |
| [ADR-0073](Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재.md) | 단어 경계 산식의 플랫폼 BreakIterator 위임 | Accepted | 2026-09-04 | 보조 |
| [ADR-0280](Decisions/ADR-0280-수식의조판결과는문서에저장되는그림의정본이고고칠때만다시조판한다.md) | 수식의 조판 결과는 문서에 저장되는 그림의 정본이고 고칠 때만 다시 조판한다 | Accepted · 부분 대체 → [ADR-0287](Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md) | 2026-10-18 | 보조 |
| [ADR-0281](Decisions/ADR-0281-수식은텍스트흐름안의원자이고인라인은대체문자1자블록은수식하나의문단이며수식끼리독립이다.md) | 수식은 텍스트 흐름 안의 원자다 | Accepted | 2026-10-18 | 보조 |
| [ADR-0282](Decisions/ADR-0282-수식은편집패널에서넣고고치며조판은패널미리보기단계에서끝내레이아웃과편집명령이엔진을기다리지않는다.md) | 수식은 편집 패널에서 넣고 고치며, 조판은 패널 미리보기 단계에서 끝내 레이아웃과 편집 명령이 엔진을 기다리지 않는다 | Accepted · 부분 대체 → [ADR-0289](Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 2026-10-18 | 보조 |
| [ADR-0287](Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md) | 결과가 없거나 무효인 수식은 편집 화면 열기에서만 채우고 다음 편집 저장에 싣는다 | Accepted | 2026-10-18 | 보조 |

### 커서

18건 (주 9 · 보조 9)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0031](Decisions/ADR-0031-커서식별자계약과소비시점재해석.md) | 커서 식별자 계약 | Accepted | 2026-08-26 | 주 |
| [ADR-0037](Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md) | 커서에서 페이지 식별자 소거 | Accepted · 부분 대체 → [ADR-0106](Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화.md) · [ADR-0107](Decisions/ADR-0107-affinity정의역의페이지fit경계포함.md) · [ADR-0165](Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) | 2026-08-27 | 주 |
| [ADR-0062](Decisions/ADR-0062-목표X의Application보유와도메인표면왕복.md) | 목표 X(goal X)의 Application 보유와 도메인 표면 왕복 | Accepted · 부분 대체 → [ADR-0087](Decisions/ADR-0087-키보드선택확장결선과목표X주입대상확장.md) · [ADR-0111](Decisions/ADR-0111-커서값동등확장의목표X슬롯흡수.md) | 2026-09-02 | 주 |
| [ADR-0063](Decisions/ADR-0063-커서방향이동의PermanentPage흐름횡단.md) | 커서 방향 이동의 PermanentPage 흐름 횡단 | Accepted · 부분 대체 → [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 2026-09-02 | 주 |
| [ADR-0064](Decisions/ADR-0064-시각라인이웃산출커서의표시페이지정합보정.md) | 시각 라인 이웃 산출 커서의 표시 페이지 정합 | Accepted · 부분 대체 → [ADR-0108](Decisions/ADR-0108-시각라인caret상한의endCharOffset승격.md) | 2026-09-02 | 주 |
| [ADR-0106](Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화.md) | wrap 경계 커서 affinity 축 도입 | Accepted | 2026-09-17 | 주 |
| [ADR-0107](Decisions/ADR-0107-affinity정의역의페이지fit경계포함.md) | affinity 정의역의 페이지 fit 경계 포함 | Accepted | 2026-09-17 | 주 |
| [ADR-0111](Decisions/ADR-0111-커서값동등확장의목표X슬롯흡수.md) | 커서 값 동등 확장의 목표 X 슬롯 흡수 | Accepted | 2026-09-18 | 주 |
| [ADR-0273](Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md) | 편집형 칸 확정이 레이아웃을 바꾼 뒤의 텍스트 좌표 조작은 화면에 그려진 확정 전 레이아웃으로 위치를 해석한다 | Accepted | 2026-10-16 | 주 |
| [ADR-0027](Decisions/ADR-0027-caret점멸이산토글구동채택.md) | caret 점멸의 이산 토글 구동 채택 (연속 크로스페이드 폐기) | Accepted | 2026-08-18 | 보조 |
| [ADR-0028](Decisions/ADR-0028-caret무효화격리철회및소비측단독격리.md) | caret 무효화 격리 철회 | Accepted | 2026-08-18 | 보조 |
| [ADR-0061](Decisions/ADR-0061-시각라인이웃해상의LayoutEngine소유.md) | 시각 라인 이웃 해상의 LayoutEngine 소유 | Accepted · 부분 대체 → [ADR-0064](Decisions/ADR-0064-시각라인이웃산출커서의표시페이지정합보정.md) · [ADR-0108](Decisions/ADR-0108-시각라인caret상한의endCharOffset승격.md) · [ADR-0264](Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다.md) | 2026-09-02 | 보조 |
| [ADR-0087](Decisions/ADR-0087-키보드선택확장결선과목표X주입대상확장.md) | 키보드 선택 확장 결선과 목표 X 주입 대상의 확장 | Accepted · 부분 대체 → [ADR-0088](Decisions/ADR-0088-전체선택범위의표시페이지단위한정.md) · [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 2026-09-08 | 보조 |
| [ADR-0108](Decisions/ADR-0108-시각라인caret상한의endCharOffset승격.md) | 시각 라인 caret 상한의 `endCharOffset` 승격 | Accepted | 2026-09-17 | 보조 |
| [ADR-0110](Decisions/ADR-0110-파괴적명령대상의표시페이지산출이affinity를따름.md) | 파괴적 명령 대상의 표시 페이지 산출이 affinity 를 따름 | Accepted · 부분 대체 → [ADR-0165](Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) · [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-18 | 보조 |
| [ADR-0112](Decisions/ADR-0112-퇴화구성upstreamcaretX의본문폭초과수용.md) | 퇴화 구성 upstream caret X 의 본문 폭 초과 수용 | Accepted | 2026-09-18 | 보조 |
| [ADR-0264](Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다.md) | 줄 가로 배치는 도메인 단일 산식이 정하고 렌더와 레이아웃 질의가 같은 값을 소비한다 | Accepted | 2026-10-16 | 보조 |
| [ADR-0266](Decisions/ADR-0266-줄간격으로늘어난공간은글자위에두고caret은글자높이선택은줄박스를쓴다.md) | 줄 간격으로 늘어난 공간은 글자 위에 두고 caret 은 글자 높이, 선택은 줄 박스를 쓴다 | Accepted | 2026-10-16 | 보조 |

### 커서 추종 스크롤

6건 (주 6 · 보조 0)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0071](Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외.md) | 커서 추종 스크롤의 트리거 범위와 포인터 배치 제외 | Accepted · 부분 대체 → [ADR-0100](Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md) · [ADR-0234](Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md) | 2026-09-04 | 주 |
| [ADR-0072](Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리.md) | 커서 추종의 edge 정렬 채택과 페이지 점프 세로 중앙의 원리 분리 | Accepted · 부분 대체 → [ADR-0075](Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입.md) | 2026-09-04 | 주 |
| [ADR-0075](Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입.md) | 커서 추종의 비율 여백 밴드 채택과 edge 정렬 여백 항 도입 | Accepted · 부분 대체 → [ADR-0079](Decisions/ADR-0079-초기배치기준높이의IME인셋이전측정높이채택.md) | 2026-09-04 | 주 |
| [ADR-0100](Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md) | 미해상 tap 접기 착지의 추종 마크 제외 | Accepted | 2026-09-14 | 주 |
| [ADR-0202](Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) | 커서 추종 · 되돌림 노출의 양축 최소 이동 | Accepted | 2026-10-07 | 주 |
| [ADR-0234](Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md) | 페이지 명령 뒤 커서 보존과 적용 전 화면 중앙 자리 유지 | Accepted | 2026-10-11 | 주 |

### 텍스트 선택

28건 (주 16 · 보조 12)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0067](Decisions/ADR-0067-단어경계산식의플랫폼BreakIterator위임.md) | 단어 경계 산식의 플랫폼 BreakIterator 위임 | Superseded → [ADR-0073](Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재.md) | 2026-09-03 | 주 |
| [ADR-0068](Decisions/ADR-0068-텍스트선택표면의자체ComposePopup채택.md) | 텍스트 선택 표면의 자체 Compose Popup 채택 | Accepted | 2026-09-03 | 주 |
| [ADR-0069](Decisions/ADR-0069-영길이단어범위의커서배치와붙여넣기전용메뉴.md) | 영-길이 단어 범위의 커서 배치와 붙여넣기 전용 메뉴 | Accepted · 부분 대체 → [ADR-0077](Decisions/ADR-0077-텍스트컨텍스트메뉴의선택결속생명주기.md) · [ADR-0088](Decisions/ADR-0088-전체선택범위의표시페이지단위한정.md) | 2026-09-03 | 주 |
| [ADR-0073](Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재.md) | 단어 경계 산식의 플랫폼 BreakIterator 위임 | Accepted | 2026-09-04 | 주 |
| [ADR-0077](Decisions/ADR-0077-텍스트컨텍스트메뉴의선택결속생명주기.md) | 텍스트 컨텍스트 메뉴의 선택 결속 생명주기 | Accepted · 부분 대체 → [ADR-0080](Decisions/ADR-0080-텍스트선택수명의맥락이탈트리거확장.md) | 2026-09-04 | 주 |
| [ADR-0080](Decisions/ADR-0080-텍스트선택수명의맥락이탈트리거확장.md) | 텍스트 선택 수명의 맥락 이탈 트리거 확장 | Accepted | 2026-09-07 | 주 |
| [ADR-0081](Decisions/ADR-0081-element선택중본문longpress의해제후단어선택.md) | 요소 선택 중 본문 길게 누르기의 해제 후 단어 선택 | Accepted | 2026-09-07 | 주 |
| [ADR-0087](Decisions/ADR-0087-키보드선택확장결선과목표X주입대상확장.md) | 키보드 선택 확장 결선과 목표 X 주입 대상의 확장 | Accepted · 부분 대체 → [ADR-0088](Decisions/ADR-0088-전체선택범위의표시페이지단위한정.md) · [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 2026-09-08 | 주 |
| [ADR-0088](Decisions/ADR-0088-전체선택범위의표시페이지단위한정.md) | 전체 선택의 범위 | Accepted · 부분 대체 → [ADR-0093](Decisions/ADR-0093-파괴적페이지명령대상권위의선택인지표시페이지통일.md) · [ADR-0136](Decisions/ADR-0136-전체선택의걸친시각페이지전구간확장.md) | 2026-09-09 | 주 |
| [ADR-0114](Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md) | 텍스트 선택 핸들 드래그 확장 모델과 드래그 중 컨텍스트 메뉴의 프레임 게이트 | Accepted · 부분 대체 → [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 2026-09-18 | 주 |
| [ADR-0115](Decisions/ADR-0115-비collapsed텍스트선택성립시element선택대칭해제.md) | 비어 있지 않은 텍스트 선택이 성립하면 요소 선택을 해제하는 대칭 규칙 | Accepted | 2026-09-18 | 주 |
| [ADR-0116](Decisions/ADR-0116-더블탭트리플탭텍스트단위선택escalation과단일tap즉시배치재판정.md) | 더블탭·트리플탭 텍스트 단위 선택(escalation) | Accepted · 부분 대체 → [ADR-0290](Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) | 2026-09-18 | 주 |
| [ADR-0117](Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리.md) | 텍스트 선택 드래그의 뷰포트 가장자리 자동 스크롤 | Accepted · 부분 대체 → [ADR-0120](Decisions/ADR-0120-가장자리자동스크롤tick의시각을주입시계의실경과로.md) | 2026-09-18 | 주 |
| [ADR-0120](Decisions/ADR-0120-가장자리자동스크롤tick의시각을주입시계의실경과로.md) | 가장자리 자동 스크롤 tick 의 Δt 시각을 주입 시계의 실 경과로 | Accepted | 2026-09-20 | 주 |
| [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 흐름 횡단 텍스트 선택의 개방과 범위 편집의 흐름별 구간 처리 | Accepted | 2026-09-23 | 주 |
| [ADR-0136](Decisions/ADR-0136-전체선택의걸친시각페이지전구간확장.md) | 전체 선택의 걸친 시각 페이지 확장 | Accepted | 2026-09-23 | 주 |
| [ADR-0070](Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속.md) | 선택 하이라이트 렌더의 전용 레이어 귀속과 화면 엔진 세대 결속 | Accepted | 2026-09-03 | 보조 |
| [ADR-0078](Decisions/ADR-0078-컨텍스트메뉴Popup의nonfocusable전역규약.md) | 컨텍스트 메뉴 Popup 의 non-focusable 전역 규약 | Accepted · 부분 대체 → [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) · [ADR-0289](Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 2026-09-04 | 보조 |
| [ADR-0086](Decisions/ADR-0086-선택대체semantics의도메인단일transaction.md) | 선택 대체 semantics 의 도메인 단일 transaction | Accepted · 부분 대체 → [ADR-0094](Decisions/ADR-0094-선택대체뒤되돌리기사슬의후방흡수허용.md) · [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 2026-09-08 | 보조 |
| [ADR-0097](Decisions/ADR-0097-선택소거착지의Document순서시작점규약.md) | 선택 소거 착지의 Document 순서 시작점 규약 | Accepted | 2026-09-11 | 보조 |
| [ADR-0119](Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) | 편집형 claim 획득의 문서 선택 보존과 색상 코드 유효값의 선택 범위 즉시 적용 | Accepted · 부분 대체 → [ADR-0152](Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) | 2026-09-18 | 보조 |
| [ADR-0135](Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) | 선택 중 페이지 단위 비파괴 명령의 대상 | Accepted · 부분 대체 → [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-23 | 보조 |
| [ADR-0187](Decisions/ADR-0187-선택범위서식의툴바표시와혼합규칙.md) | 선택 범위 서식의 툴바 표시와 혼합 규칙 | Accepted | 2026-10-04 | 보조 |
| [ADR-0267](Decisions/ADR-0267-여러문단선택의정렬줄간격표시는모두같을때만보이고섞이면꺼짐빈칸이다.md) | 여러 문단 선택의 정렬 · 줄 간격 표시는 모두 같을 때만 보이고 섞이면 꺼짐 · 빈 칸이다 | Accepted | 2026-10-16 | 보조 |
| [ADR-0268](Decisions/ADR-0268-HOME탭앵커열기의줄간격칸편집중값제자리확정.md) | HOME 탭 앵커 열기는 줄 간격 칸의 편집 중 값을 focus 를 놓지 않고 그 자리에서 확정한다 | Accepted | 2026-10-16 | 보조 |
| [ADR-0271](Decisions/ADR-0271-편집형칸편집중문서조작이탈은조작이커서를옮기기전에칸의편집을확정한다.md) | 편집형 칸 편집 중 문서 조작 이탈은 조작이 커서 · 선택을 옮기기 전에 칸의 편집을 확정한다 | Accepted | 2026-10-16 | 보조 |
| [ADR-0273](Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md) | 편집형 칸 확정이 레이아웃을 바꾼 뒤의 텍스트 좌표 조작은 화면에 그려진 확정 전 레이아웃으로 위치를 해석한다 | Accepted | 2026-10-16 | 보조 |
| [ADR-0290](Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) | 수식 box 안 손가락 tap 은 caret 을 놓지 않고 그 수식의 편집 패널을 연다 | Accepted | 2026-10-19 | 보조 |

### 텍스트 편집 명령

23건 (주 11 · 보조 12)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0041](Decisions/ADR-0041-빈문단문자서식carrier불변식.md) | 빈 문단 문자 서식 carrier Run 불변식 (엔진의 문단 생성·소거 경로 전량 승계) | Accepted | 2026-08-30 | 주 |
| [ADR-0042](Decisions/ADR-0042-서식토글의도의Enter생존.md) | 서식 토글 의도(pendingFormat)의 Enter 생존 (문맥 이탈 해제는 유지) | Accepted | 2026-08-30 | 주 |
| [ADR-0074](Decisions/ADR-0074-텍스트클립보드host결선의CompositionLocalseam채택.md) | 텍스트 클립보드 host 결선의 CompositionLocal seam 채택 | Accepted | 2026-09-04 | 주 |
| [ADR-0086](Decisions/ADR-0086-선택대체semantics의도메인단일transaction.md) | 선택 대체 semantics 의 도메인 단일 transaction | Accepted · 부분 대체 → [ADR-0094](Decisions/ADR-0094-선택대체뒤되돌리기사슬의후방흡수허용.md) · [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 2026-09-08 | 주 |
| [ADR-0094](Decisions/ADR-0094-선택대체뒤되돌리기사슬의후방흡수허용.md) | 선택 대체 뒤 되돌리기 사슬의 후방 흡수 허용 | Accepted | 2026-09-09 | 주 |
| [ADR-0095](Decisions/ADR-0095-Run경계착지정책의단일소유.md) | Run 경계 착지 정책의 단일 소유 | Accepted | 2026-09-09 | 주 |
| [ADR-0097](Decisions/ADR-0097-선택소거착지의Document순서시작점규약.md) | 선택 소거 착지의 Document 순서 시작점 규약 | Accepted | 2026-09-11 | 주 |
| [ADR-0187](Decisions/ADR-0187-선택범위서식의툴바표시와혼합규칙.md) | 선택 범위 서식의 툴바 표시와 혼합 규칙 | Accepted | 2026-10-04 | 주 |
| [ADR-0259](Decisions/ADR-0259-Run분할산식은공용함수하나가맡고서로게이트경계보정은호출자가경계정책인자로고른다.md) | Run 분할 산식은 공용 함수 하나가 맡고 서로게이트 경계 보정은 호출자가 경계 정책 인자로 고른다 | Accepted | 2026-10-15 | 주 |
| [ADR-0267](Decisions/ADR-0267-여러문단선택의정렬줄간격표시는모두같을때만보이고섞이면꺼짐빈칸이다.md) | 여러 문단 선택의 정렬 · 줄 간격 표시는 모두 같을 때만 보이고 섞이면 꺼짐 · 빈 칸이다 | Accepted | 2026-10-16 | 주 |
| [ADR-0295](Decisions/ADR-0295-수식이든조각의붙여넣기는작업스레드에서준비하고메인에서적용한다.md) | 수식이 든 조각의 붙여넣기는 작업 스레드에서 준비하고 메인에서 적용한다 | Accepted | 2026-10-20 | 주 |
| [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 흐름 횡단 텍스트 선택의 개방과 범위 편집의 흐름별 구간 처리 | Accepted | 2026-09-23 | 보조 |
| [ADR-0137](Decisions/ADR-0137-선택중새페이지첫문단서식원천은선택시작점.md) | 선택 중 새 페이지 삽입의 첫 문단 문자 서식 원천 | Accepted | 2026-09-23 | 보조 |
| [ADR-0192](Decisions/ADR-0192-IME조합갱신의단일대체명령과조합중서식변경의조합구간즉시적용.md) | IME 조합 갱신의 단일 대체 명령과 조합 중 서식 변경의 조합 구간 즉시 적용 | Accepted | 2026-10-04 | 보조 |
| [ADR-0260](Decisions/ADR-0260-편집명령의실행속성은편집엔진의전수분기하나가소유하고명령타입에두지않는다.md) | 편집 명령의 실행 속성은 편집 엔진의 전수 분기 하나가 소유하고 명령 타입에 두지 않는다 | Accepted | 2026-10-15 | 보조 |
| [ADR-0281](Decisions/ADR-0281-수식은텍스트흐름안의원자이고인라인은대체문자1자블록은수식하나의문단이며수식끼리독립이다.md) | 수식은 텍스트 흐름 안의 원자다 | Accepted | 2026-10-18 | 보조 |
| [ADR-0283](Decisions/ADR-0283-수식이섞인선택의복사는한클립에앱전용표현과평문typst소스를함께싣는다.md) | 수식이 섞인 선택의 복사는 한 클립에 앱 전용 표현과 평문 typst 소스를 함께 싣는다 | Accepted | 2026-10-18 | 보조 |
| [ADR-0288](Decisions/ADR-0288-블록수식문단은커서자리에넣고안의입력은이웃새문단으로보내며경계병합은빈쪽만지우고서식은넣은자리서식에서가운데정렬로둔다.md) | 블록 수식 문단은 커서 자리에서 나눠 넣고 그 안에서 친 글자는 이웃 새 문단으로 보낸다 | Accepted | 2026-10-19 | 보조 |
| [ADR-0289](Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 수식 편집 패널은 성공한 조판마다 문서에 반영하고 패널 세션을 되돌리기 한 단위로 묶는다 | Accepted | 2026-10-19 | 보조 |
| [ADR-0293](Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md) | 수식이 섞인 선택의 앱 전용 표현은 클립 설명의 extras 에 싣는다 | Accepted | 2026-10-20 | 보조 |
| [ADR-0294](Decisions/ADR-0294-붙여넣은수식은복사한수식의서식을유지하고같이붙인텍스트는넣는자리서식을따른다.md) | 붙여 넣은 수식은 복사한 수식의 서식을 유지하고 같이 붙인 텍스트는 넣는 자리 서식을 따른다 | Accepted | 2026-10-20 | 보조 |
| [ADR-0296](Decisions/ADR-0296-붙여넣기표현의조판결과는해독때구조를검사하고어긋난결과만버려다시조판한다.md) | 붙여넣기 표현의 조판 결과는 해독 때 구조를 검사하고 어긋난 결과만 버려 다시 조판한다 | Accepted | 2026-10-20 | 보조 |
| [ADR-0301](Decisions/ADR-0301-element클립보드는앱안문서간이고시스템클립보드표지로최신클립을가른다.md) | element 클립보드는 앱 안 문서 간이고 시스템 클립보드 표지로 최신 클립을 가른다 | Accepted | 2026-10-20 | 보조 |

### IME · 키보드 입력

20건 (주 13 · 보조 7)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0055](Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md) | Activity 구성 변경 처리 정책 | Accepted · 부분 대체 → [ADR-0155](Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md) | 2026-08-31 | 주 |
| [ADR-0082](Decisions/ADR-0082-IME배치경계안의앱버퍼변이결과불신뢰.md) | IME 배치 경계 안의 앱 버퍼 변이 결과 불신뢰 | Accepted | 2026-09-07 | 주 |
| [ADR-0083](Decisions/ADR-0083-IME버퍼정합의coordinator모델관측재동기.md) | IME 버퍼 정합의 소유 | Accepted · 부분 대체 → [ADR-0092](Decisions/ADR-0092-재동기트리거의버퍼모델tail정합정밀화.md) | 2026-09-07 | 주 |
| [ADR-0084](Decisions/ADR-0084-IME통로필드의EditorInfo계약유지.md) | IME 통로 필드의 EditorInfo 계약 유지 | Accepted | 2026-09-07 | 주 |
| [ADR-0085](Decisions/ADR-0085-기대상태불일치의제거동반한정거부.md) | IME 값 거부 조건의 제거 동반 한정 | Accepted | 2026-09-08 | 주 |
| [ADR-0092](Decisions/ADR-0092-재동기트리거의버퍼모델tail정합정밀화.md) | 재동기 트리거의 버퍼↔모델 tail 정합 정밀화 | Accepted | 2026-09-09 | 주 |
| [ADR-0104](Decisions/ADR-0104-Dpad클래스키보드navigation축자체처리와관측축선언경계적용.md) | D-pad 클래스 하드웨어 키보드의 navigation 축 자체 처리 | Accepted | 2026-09-16 | 주 |
| [ADR-0105](Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료.md) | IME 세션 활성 축 도입 | Accepted · 부분 대체 → [ADR-0109](Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) · [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) · [ADR-0214](Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) · [ADR-0291](Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md) | 2026-09-17 | 주 |
| [ADR-0109](Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) | 소프트 키보드 하강의 IME 세션 즉시 종료와 서식 표면의 IME 중립화 | Accepted · 부분 대체 → [ADR-0119](Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) · [ADR-0152](Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) · [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) | 2026-09-18 | 주 |
| [ADR-0118](Decisions/ADR-0118-IME세션활성전이의지연focus요청과편집재개tap의서식의도보존.md) | IME 세션 활성 전이의 지연 focus 요청과 편집 재개 tap 의 서식 의도 보존 | Accepted | 2026-09-18 | 주 |
| [ADR-0192](Decisions/ADR-0192-IME조합갱신의단일대체명령과조합중서식변경의조합구간즉시적용.md) | IME 조합 갱신의 단일 대체 명령과 조합 중 서식 변경의 조합 구간 즉시 적용 | Accepted | 2026-10-04 | 주 |
| [ADR-0197](Decisions/ADR-0197-레거시텍스트필드의상태기반예방전환과붙여넣기되울림종결.md) | 레거시 텍스트 필드의 상태 기반 예방 전환과 붙여넣기 되울림 종결 | Accepted | 2026-10-06 | 주 |
| [ADR-0291](Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md) | 수식 편집 패널이 앱 안에서 닫히면 연 시점에 켜져 있던 문서 입력 세션을 다시 켠다 | Accepted | 2026-10-19 | 주 |
| [ADR-0079](Decisions/ADR-0079-초기배치기준높이의IME인셋이전측정높이채택.md) | 초기 배치 기준 높이의 IME 인셋 이전 측정 높이 채택 | Accepted | 2026-09-04 | 보조 |
| [ADR-0180](Decisions/ADR-0180-조합구간Replace축실InputConnection오라클의Robolectric단독배치.md) | 조합 구간 Replace 축 실 InputConnection 오라클의 Robolectric 단독 배치 | Accepted | 2026-10-02 | 보조 |
| [ADR-0193](Decisions/ADR-0193-IME조합구간표지의화면전용레이어와caret동형밑줄.md) | IME 조합 구간 표지의 화면 전용 레이어와 caret 동형 밑줄 | Accepted | 2026-10-05 | 보조 |
| [ADR-0196](Decisions/ADR-0196-편집창focus진입의IME기본소유자리다이렉트.md) | 편집 창 focus 진입의 IME 기본 소유자 리다이렉트 | Accepted | 2026-10-06 | 보조 |
| [ADR-0214](Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) | 손가락 펜 손가락의 시간 · 거리 의도 판정 | Accepted | 2026-10-09 | 보조 |
| [ADR-0295](Decisions/ADR-0295-수식이든조각의붙여넣기는작업스레드에서준비하고메인에서적용한다.md) | 수식이 든 조각의 붙여넣기는 작업 스레드에서 준비하고 메인에서 적용한다 | Accepted | 2026-10-20 | 보조 |
| [ADR-0301](Decisions/ADR-0301-element클립보드는앱안문서간이고시스템클립보드표지로최신클립을가른다.md) | element 클립보드는 앱 안 문서 간이고 시스템 클립보드 표지로 최신 클립을 가른다 | Accepted | 2026-10-20 | 보조 |

### focus · 편집형 필드

10건 (주 7 · 보조 3)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0022](Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화.md) | Editor 기본 focus 재획득의 편집형 양보 조건화 | Accepted · 부분 대체 → [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) · [ADR-0289](Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 2026-08-11 | 주 |
| [ADR-0078](Decisions/ADR-0078-컨텍스트메뉴Popup의nonfocusable전역규약.md) | 컨텍스트 메뉴 Popup 의 non-focusable 전역 규약 | Accepted · 부분 대체 → [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) · [ADR-0289](Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 2026-09-04 | 주 |
| [ADR-0113](Decisions/ADR-0113-편집형필드focus중앵커열기확정과색상코드필드유효값즉시확정.md) | 편집형 필드 focus 중 드롭다운 앵커 열기의 편집 중 값 확정과 색상 코드 필드의 유효값 즉시 확정 | Accepted · 부분 대체 → [ADR-0119](Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) · [ADR-0268](Decisions/ADR-0268-HOME탭앵커열기의줄간격칸편집중값제자리확정.md) | 2026-09-18 | 주 |
| [ADR-0119](Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) | 편집형 claim 획득의 문서 선택 보존과 색상 코드 유효값의 선택 범위 즉시 적용 | Accepted · 부분 대체 → [ADR-0152](Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) | 2026-09-18 | 주 |
| [ADR-0196](Decisions/ADR-0196-편집창focus진입의IME기본소유자리다이렉트.md) | 편집 창 focus 진입의 IME 기본 소유자 리다이렉트 | Accepted | 2026-10-06 | 주 |
| [ADR-0268](Decisions/ADR-0268-HOME탭앵커열기의줄간격칸편집중값제자리확정.md) | HOME 탭 앵커 열기는 줄 간격 칸의 편집 중 값을 focus 를 놓지 않고 그 자리에서 확정한다 | Accepted | 2026-10-16 | 주 |
| [ADR-0271](Decisions/ADR-0271-편집형칸편집중문서조작이탈은조작이커서를옮기기전에칸의편집을확정한다.md) | 편집형 칸 편집 중 문서 조작 이탈은 조작이 커서 · 선택을 옮기기 전에 칸의 편집을 확정한다 | Accepted | 2026-10-16 | 주 |
| [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) | 색상 팔레트 두 팝업의 창 모달과 팔레트 IME 중립 철회 | Accepted · 부분 대체 → [ADR-0173](Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) | 2026-09-27 | 보조 |
| [ADR-0197](Decisions/ADR-0197-레거시텍스트필드의상태기반예방전환과붙여넣기되울림종결.md) | 레거시 텍스트 필드의 상태 기반 예방 전환과 붙여넣기 되울림 종결 | Accepted | 2026-10-06 | 보조 |
| [ADR-0273](Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md) | 편집형 칸 확정이 레이아웃을 바꾼 뒤의 텍스트 좌표 조작은 화면에 그려진 확정 전 레이아웃으로 위치를 해석한다 | Accepted | 2026-10-16 | 보조 |

### 페이지 명령

9건 (주 6 · 보조 3)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0032](Decisions/ADR-0032-페이지삭제의파괴적명령화와자식승계의미론.md) | 페이지 삭제의 파괴적 명령화와 자식 승계 의미론 | Accepted · 부분 대체 → [ADR-0035](Decisions/ADR-0035-페이지분할병합기능제외.md) | 2026-08-26 | 주 |
| [ADR-0093](Decisions/ADR-0093-파괴적페이지명령대상권위의선택인지표시페이지통일.md) | 파괴적 페이지 명령의 대상 권위 | Accepted · 부분 대체 → [ADR-0097](Decisions/ADR-0097-선택소거착지의Document순서시작점규약.md) · [ADR-0136](Decisions/ADR-0136-전체선택의걸친시각페이지전구간확장.md) · [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-09 | 주 |
| [ADR-0098](Decisions/ADR-0098-페이지삭제확인문면의대상번호표기.md) | 페이지 삭제 확인 문면의 대상 번호 표기 | Accepted · 부분 대체 → [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-11 | 주 |
| [ADR-0110](Decisions/ADR-0110-파괴적명령대상의표시페이지산출이affinity를따름.md) | 파괴적 명령 대상의 표시 페이지 산출이 affinity 를 따름 | Accepted · 부분 대체 → [ADR-0165](Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) · [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-18 | 주 |
| [ADR-0137](Decisions/ADR-0137-선택중새페이지첫문단서식원천은선택시작점.md) | 선택 중 새 페이지 삽입의 첫 문단 문자 서식 원천 | Accepted | 2026-09-23 | 주 |
| [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 페이지 단위 명령의 대상은 사이드바 하이라이트 페이지다 | Accepted | 2026-10-11 | 주 |
| [ADR-0035](Decisions/ADR-0035-페이지분할병합기능제외.md) | 페이지 분할·병합 기능 제외 | Accepted | 2026-08-27 | 보조 |
| [ADR-0135](Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) | 선택 중 페이지 단위 비파괴 명령의 대상 | Accepted · 부분 대체 → [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-23 | 보조 |
| [ADR-0234](Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md) | 페이지 명령 뒤 커서 보존과 적용 전 화면 중앙 자리 유지 | Accepted | 2026-10-11 | 보조 |

### 페이지 설정

11건 (주 8 · 보조 3)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0019](Decisions/ADR-0019-프리셋의도채널의Presentation귀속.md) | 프리셋 의도 채널의 Presentation 귀속 (도메인 preset 필드 비영속) | Accepted | 2026-08-02 | 주 |
| [ADR-0034](Decisions/ADR-0034-여백프리셋의도채널의owner전환재seed.md) | 여백 프리셋 의도 채널의 owner 페이지 전환 재-seed | Accepted · 부분 대체 → [ADR-0135](Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) · [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-08-27 | 주 |
| [ADR-0089](Decisions/ADR-0089-페이지방향의실효치수저장모델채택.md) | 페이지 방향의 실효 치수 저장 모델 채택 | Accepted | 2026-09-09 | 주 |
| [ADR-0090](Decisions/ADR-0090-페이지별상이레이아웃공식화와좌측정렬X원점공유.md) | 페이지별 상이 레이아웃의 공식 승인과 좌측 정렬·X 원점 공유 규약 | Accepted · 부분 대체 → [ADR-0135](Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) · [ADR-0145](Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) · [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-09 | 주 |
| [ADR-0091](Decisions/ADR-0091-임의페이지치수입력UI노출과용지의도채널수명.md) | 임의 페이지 치수 입력 UI 노출 | Accepted · 부분 대체 → [ADR-0101](Decisions/ADR-0101-용지치수와여백의제품실용범위채택.md) · [ADR-0135](Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) · [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-09 | 주 |
| [ADR-0101](Decisions/ADR-0101-용지치수와여백의제품실용범위채택.md) | 용지 치수와 여백의 제품 실용 범위 채택 | Accepted · 부분 대체 → [ADR-0103](Decisions/ADR-0103-용지치수범위재설정과프리셋적용값사전고지.md) | 2026-09-14 | 주 |
| [ADR-0103](Decisions/ADR-0103-용지치수범위재설정과프리셋적용값사전고지.md) | 용지 치수 범위 100~1,500mm 재설정 | Accepted | 2026-09-15 | 주 |
| [ADR-0135](Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) | 선택 중 페이지 단위 비파괴 명령의 대상 | Accepted · 부분 대체 → [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-23 | 주 |
| [ADR-0163](Decisions/ADR-0163-용지변경시도형이미지페이지안밀어넣기와손글씨로드무보정.md) | 용지 변경 시 도형·이미지의 페이지 안 밀어 넣기 | Accepted · 부분 대체 → [ADR-0164](Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md) · [ADR-0168](Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) | 2026-09-29 | 보조 |
| [ADR-0164](Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md) | 페이지 설정이 바뀐 항목의 되돌림 대상은 그 페이지 전체 | Accepted | 2026-09-29 | 보조 |
| [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 페이지 단위 명령의 대상은 사이드바 하이라이트 페이지다 | Accepted | 2026-10-11 | 보조 |

### 저장 · 복구

26건 (주 17 · 보조 9)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0043](Decisions/ADR-0043-저장실패스냅샷보존의커버경계.md) | 저장 실패 스냅샷 보존의 커버 경계 (실패 트리거 전용 기록 · 킬/크래시 창 수용 · 미저장 성공은 관측만) | Accepted | 2026-08-30 | 주 |
| [ADR-0044](Decisions/ADR-0044-복구전용검증우회read표면격리.md) | 복구 전용 검증 우회 read 표면의 신설과 단일 지점 격리 | Accepted | 2026-08-30 | 주 |
| [ADR-0045](Decisions/ADR-0045-복구실행의편집세션주입의미론.md) | 복구 실행의 편집 세션 주입 의미론 (clean 마킹 우회 · 제시 전 세대 대조 전제) | Accepted | 2026-08-30 | 주 |
| [ADR-0046](Decisions/ADR-0046-복구스냅샷수명정책.md) | 복구 스냅샷의 수명 정책 (보존 기한 없음 · 항목당 1세대 · 진입 전 필수 선택) | Accepted | 2026-08-30 | 주 |
| [ADR-0047](Decisions/ADR-0047-writeAtomic전역fsync내구성계약.md) | writeAtomic 전역 fsync | Accepted · 부분 대체 → [ADR-0190](Decisions/ADR-0190-원자쓰기의공간부족을실제쓰기실패로판별.md) | 2026-08-30 | 주 |
| [ADR-0048](Decisions/ADR-0048-사용자개시1회수동저장액션도입.md) | 사용자 개시 1회 수동 저장 액션의 도입 (자동 재시도 루프는 여전히 미도입) | Accepted | 2026-08-30 | 주 |
| [ADR-0049](Decisions/ADR-0049-복구사이드카전용디렉토리와백업제외.md) | 복구 사이드카의 전용 디렉토리 배치와 백업 제외 (복구 스냅샷은 기기 간 이동하지 않는다) | Accepted | 2026-08-30 | 주 |
| [ADR-0050](Decisions/ADR-0050-사용자개시저장의장수명scope실행계약.md) | 사용자 개시 저장의 장수명 scope 실행 계약 (사용자 의사가 확인된 저장은 시작되면 완주한다) | Accepted | 2026-08-31 | 주 |
| [ADR-0052](Decisions/ADR-0052-저장경로의취소면역구간.md) | 저장 경로의 취소 면역 구간 (성공 소거 사슬 · 실패 기록에서 확정 재전이까지) | Accepted | 2026-08-31 | 주 |
| [ADR-0053](Decisions/ADR-0053-표출정체성과억제해제정체성의분리계약.md) | 표출 정체성과 억제 해제 정체성의 분리 계약 (저장 실패 Snackbar) | Accepted · 부분 대체 → [ADR-0057](Decisions/ADR-0057-억제기준선의표출기간추적.md) | 2026-08-31 | 주 |
| [ADR-0054](Decisions/ADR-0054-저장실패재시도표면의이중화AppBar팝업중개.md) | 저장 실패 재시도 표면의 이중화 | Accepted · 부분 대체 → [ADR-0189](Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md) | 2026-08-31 | 주 |
| [ADR-0056](Decisions/ADR-0056-저장실패Snackbar의상주표출계약.md) | 저장 실패 Snackbar 의 상주 표출 계약 (action 은 continuation 을 재개하지 않는다) | Accepted | 2026-08-31 | 주 |
| [ADR-0057](Decisions/ADR-0057-억제기준선의표출기간추적.md) | 억제 기준선의 표출 기간 추적 (ADR-0053 Decision Outcome 3항 캡처 시점 부분 대체) | Accepted | 2026-08-31 | 주 |
| [ADR-0188](Decisions/ADR-0188-화면이탈동기flush유지와저장사슬잠금구간의Main비의존.md) | 화면 이탈 동기 flush 유지와 저장 사슬 잠금 구간의 Main 비의존 | Accepted | 2026-10-04 | 주 |
| [ADR-0189](Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md) | 저장 · 로드 실패 문면의 표면별 진단 수준과 분류 운반 | Accepted | 2026-10-04 | 주 |
| [ADR-0190](Decisions/ADR-0190-원자쓰기의공간부족을실제쓰기실패로판별.md) | 원자 쓰기의 공간 부족을 실제 쓰기 실패로 판별 | Accepted | 2026-10-04 | 주 |
| [ADR-0211](Decisions/ADR-0211-이름변경재기록의복구사이드카계보이월.md) | 이름 변경 재기록의 복구 사이드카 계보 이월 | Accepted | 2026-10-08 | 주 |
| [ADR-0191](Decisions/ADR-0191-Library변경연산의영속구간취소면역.md) | Library 변경 연산의 영속 구간 취소 면역 | Accepted | 2026-10-04 | 보조 |
| [ADR-0212](Decisions/ADR-0212-편집저장의저장소잠금편입과항목반영.md) | 편집 저장의 저장소 잠금 편입과 항목 반영 | Accepted | 2026-10-08 | 보조 |
| [ADR-0215](Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 문서 원본의 문서 값 밖 보유와 페이지 단위 컨테이너 형식 3.0 | Accepted · 부분 대체 → [ADR-0224](Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md) | 2026-10-09 | 보조 |
| [ADR-0218](Decisions/ADR-0218-Undo이력원본의메모리보유와Undo깊이상한.md) | Undo 이력 원본의 메모리 보유와 Undo 깊이 상한 | Accepted | 2026-10-09 | 보조 |
| [ADR-0223](Decisions/ADR-0223-이름변경은열린다른세션을재결선하지않는다.md) | 이름 변경은 열린 다른 세션을 재결선하지 않는다 | Accepted | 2026-10-10 | 보조 |
| [ADR-0224](Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md) | 저장은 메모리에 있는 원본을 새로 부호화하고 메모리에 없는 원본만 옮겨 쓴다 | Accepted | 2026-10-10 | 보조 |
| [ADR-0226](Decisions/ADR-0226-편집화면진입은전본문항목을검증만하고손상이면열지않는다.md) | 편집 화면 진입은 전 본문 항목을 검증만 하고 손상이면 열지 않는다 | Accepted | 2026-10-10 | 보조 |
| [ADR-0227](Decisions/ADR-0227-외부dnote입력은크기정책없이메모리에올릴수없는크기만기술상한으로거부한다.md) | 외부 .dnote 입력은 크기 정책 없이 메모리에 올릴 수 없는 크기만 기술 상한으로 거부한다 | Accepted | 2026-10-10 | 보조 |
| [ADR-0231](Decisions/ADR-0231-상주재계획계기는원본구성변화와저장소의고정전환신호다.md) | 상주 재계획 계기는 원본 구성 변화와 저장소의 고정 전환 신호다 | Accepted | 2026-10-10 | 보조 |

### 문서 파일 · Library

33건 (주 20 · 보조 13)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0004](Decisions/ADR-0004-dnote자체포맷채택.md) | 자체 `.dnote` 포맷 채택 (.docx 호환 폐기) | Accepted · 부분 대체 → [ADR-0312](Decisions/ADR-0312-제품이름Typen과패키지파일형식식별자변경.md) | 2026-04-26 | 주 |
| [ADR-0006](Decisions/ADR-0006-SAF앱전용내부저장소.md) | SAF 기반 외부 I/O + 앱 전용 내부 저장소 | Accepted | 2026-04-29 | 주 |
| [ADR-0040](Decisions/ADR-0040-Import필터하이브리드정책.md) | Import picker MIME 필터 하이브리드 정책 (allowlist 안내 + 사후 검증 필수 결합) | Accepted | 2026-08-30 | 주 |
| [ADR-0150](Decisions/ADR-0150-Library항목수정시각의갱신사건.md) | Library 항목 수정 시각의 갱신 사건 | Accepted | 2026-09-25 | 주 |
| [ADR-0191](Decisions/ADR-0191-Library변경연산의영속구간취소면역.md) | Library 변경 연산의 영속 구간 취소 면역 | Accepted | 2026-10-04 | 주 |
| [ADR-0203](Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) | 이미지 원본 바이트의 문서 값 운반과 도달성 회수 | Accepted · 부분 대체 → [ADR-0215](Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 2026-10-07 | 주 |
| [ADR-0212](Decisions/ADR-0212-편집저장의저장소잠금편입과항목반영.md) | 편집 저장의 저장소 잠금 편입과 항목 반영 | Accepted | 2026-10-08 | 주 |
| [ADR-0213](Decisions/ADR-0213-dnote내보내기선택기요청MIME분리와출력잘라내기모드.md) | `.dnote` 내보내기 선택기의 요청 MIME 분리와 내보내기 출력의 잘라 내기 모드 | Accepted | 2026-10-08 | 주 |
| [ADR-0215](Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 문서 원본의 문서 값 밖 보유와 페이지 단위 컨테이너 형식 3.0 | Accepted · 부분 대체 → [ADR-0224](Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md) | 2026-10-09 | 주 |
| [ADR-0220](Decisions/ADR-0220-LOD는원본이생기는순간만든다.md) | LOD 는 원본이 생기는 순간 만든다 | Accepted | 2026-10-09 | 주 |
| [ADR-0222](Decisions/ADR-0222-획본문LOD의이진부호와무압축항목.md) | 획 본문 · LOD 의 이진 부호와 무압축 항목 | Accepted | 2026-10-10 | 주 |
| [ADR-0223](Decisions/ADR-0223-이름변경은열린다른세션을재결선하지않는다.md) | 이름 변경은 열린 다른 세션을 재결선하지 않는다 | Accepted | 2026-10-10 | 주 |
| [ADR-0224](Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md) | 저장은 메모리에 있는 원본을 새로 부호화하고 메모리에 없는 원본만 옮겨 쓴다 | Accepted | 2026-10-10 | 주 |
| [ADR-0226](Decisions/ADR-0226-편집화면진입은전본문항목을검증만하고손상이면열지않는다.md) | 편집 화면 진입은 전 본문 항목을 검증만 하고 손상이면 열지 않는다 | Accepted | 2026-10-10 | 주 |
| [ADR-0227](Decisions/ADR-0227-외부dnote입력은크기정책없이메모리에올릴수없는크기만기술상한으로거부한다.md) | 외부 .dnote 입력은 크기 정책 없이 메모리에 올릴 수 없는 크기만 기술 상한으로 거부한다 | Accepted | 2026-10-10 | 주 |
| [ADR-0228](Decisions/ADR-0228-Import는판과무관하게열린문서를30으로다시써서등재한다.md) | Import 는 판과 무관하게 열린 문서를 3.0 으로 다시 써서 등재한다 | Accepted | 2026-10-10 | 주 |
| [ADR-0229](Decisions/ADR-0229-외부dnote검사는Import게이트한곳에서두ZIP해석의대조로한다.md) | 외부 .dnote 검사는 Import 게이트 한 곳에서 두 ZIP 해석의 대조로 한다 | Accepted | 2026-10-10 | 주 |
| [ADR-0244](Decisions/ADR-0244-내보내기실패시내용이비워진대상문서는지운다.md) | 내보내기가 실패하면 내용이 비워진 대상 문서는 지운다 | Accepted | 2026-10-11 | 주 |
| [ADR-0277](Decisions/ADR-0277-이미지crop은source분율공간의평행사변형으로표현하고형식을40으로올리며committed렌더를한경로로둔다.md) | 이미지 crop 은 source 분율 공간의 평행사변형으로 표현하고 .dnote 형식을 4.0 으로 올리며, committed 렌더를 clip 과 행렬의 한 경로로 둔다 | Accepted | 2026-10-17 | 주 |
| [ADR-0312](Decisions/ADR-0312-제품이름Typen과패키지파일형식식별자변경.md) | 제품 이름 Typen 과 패키지 · 파일 형식 식별자 변경 | Accepted | 2026-12-21 | 주 |
| [ADR-0003](Decisions/ADR-0003-KotlinxSerialization채택.md) | Kotlinx Serialization 채택 (Gson 폐기) | Accepted | 2025-10-14 | 보조 |
| [ADR-0126](Decisions/ADR-0126-구문서의로드재레이아웃자동흡수와앱내무고지.md) | 구 문서의 로드 재-layout 자동 흡수와 앱 내 무고지 | Accepted | 2026-09-21 | 보조 |
| [ADR-0188](Decisions/ADR-0188-화면이탈동기flush유지와저장사슬잠금구간의Main비의존.md) | 화면 이탈 동기 flush 유지와 저장 사슬 잠금 구간의 Main 비의존 | Accepted | 2026-10-04 | 보조 |
| [ADR-0200](Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) | 페이지 배열 축(상하 · 좌우)의 선택 · 영속 · 전환 | Accepted · 부분 대체 → [ADR-0310](Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 2026-10-07 | 보조 |
| [ADR-0211](Decisions/ADR-0211-이름변경재기록의복구사이드카계보이월.md) | 이름 변경 재기록의 복구 사이드카 계보 이월 | Accepted | 2026-10-08 | 보조 |
| [ADR-0238](Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md) | 렌더 파이프라인은 문서만 그리고 화면 표시 효과는 형제 레이어가 그린다 | Accepted · 부분 대체 → [ADR-0311](Decisions/ADR-0311-편집화면페이지chrome은그림자없이용지바로바깥화면1px테두리만그린다.md) | 2026-10-11 | 보조 |
| [ADR-0239](Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md) | 원본으로만 그리는 매체의 이미지 디코드 메모리 부족은 출력 실패다 | Accepted · 부분 대체 → [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 2026-10-11 | 보조 |
| [ADR-0241](Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md) | 사용자가 확인한 문서 연산은 앱 수명에서 완주하고 결과는 앱 수준 알림으로 뜬다 | Accepted | 2026-10-11 | 보조 |
| [ADR-0263](Decisions/ADR-0263-PDF페이지박스는실효치수를정수반올림한pt다.md) | PDF 페이지 박스는 실효 치수를 정수 반올림한 pt 다 | Accepted | 2026-10-16 | 보조 |
| [ADR-0270](Decisions/ADR-0270-삽입이미지의원본형식은PNGJPEGWebP로닫고바이트로판별하며그밖형식은다시부호화한다.md) | 삽입 이미지의 원본 형식은 PNG · JPEG · WebP 로 닫고 바이트로 판별하며 그 밖 형식은 다시 부호화한다 | Accepted | 2026-10-16 | 보조 |
| [ADR-0280](Decisions/ADR-0280-수식의조판결과는문서에저장되는그림의정본이고고칠때만다시조판한다.md) | 수식의 조판 결과는 문서에 저장되는 그림의 정본이고 고칠 때만 다시 조판한다 | Accepted · 부분 대체 → [ADR-0287](Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md) | 2026-10-18 | 보조 |
| [ADR-0286](Decisions/ADR-0286-수식조각은Run의선택키로싣고형식을41로올린다.md) | 수식 조각은 Run 의 선택 키로 싣고 .dnote 형식을 4.1 로 올린다 | Accepted | 2026-10-18 | 보조 |
| [ADR-0287](Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md) | 결과가 없거나 무효인 수식은 편집 화면 열기에서만 채우고 다음 편집 저장에 싣는다 | Accepted | 2026-10-18 | 보조 |

### 앱 셸 · 내비게이션

5건 (주 4 · 보조 1)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0241](Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md) | 사용자가 확인한 문서 연산은 앱 수명에서 완주하고 결과는 앱 수준 알림으로 뜬다 | Accepted | 2026-10-11 | 주 |
| [ADR-0242](Decisions/ADR-0242-외부열기성공은Library위로교체해Editor를연다.md) | 외부 열기 성공은 Library 위로 교체해 Editor 를 연다 | Accepted | 2026-10-11 | 주 |
| [ADR-0243](Decisions/ADR-0243-Library루트back은플랫폼기본처분을따른다.md) | Library 루트의 back 은 플랫폼 기본 처분을 따른다 | Accepted | 2026-10-11 | 주 |
| [ADR-0245](Decisions/ADR-0245-외부열기를받는Activity는앱의단일task에둔다.md) | 외부 열기를 받는 Activity 는 앱의 단일 task 에 둔다 | Accepted | 2026-10-11 | 주 |
| [ADR-0275](Decisions/ADR-0275-번들서드파티고지의정본은APK자산LICENSEtxt하나이고앱화면은그전문을보인다.md) | 번들 서드파티 고지의 정본은 APK 자산 LICENSE.txt 하나이고 앱 화면은 그 전문을 보인다 | Accepted · 부분 대체 → [ADR-0312](Decisions/ADR-0312-제품이름Typen과패키지파일형식식별자변경.md) | 2026-10-17 | 보조 |

### Undo · Redo

18건 (주 11 · 보조 7)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0129](Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로.md) | 되돌림 지점의 산출 권위를 복원 전후 문서 identity diff 로 | Accepted · 부분 대체 → [ADR-0142](Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선.md) | 2026-09-22 | 주 |
| [ADR-0130](Decisions/ADR-0130-UndoRedo프레임의뷰포트배치소유를커서추종에서되돌림노출로이전.md) | Undo·Redo 프레임의 뷰포트 배치 소유를 커서 추종에서 되돌림 노출로 이전 | Accepted · 부분 대체 → [ADR-0202](Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) | 2026-09-22 | 주 |
| [ADR-0131](Decisions/ADR-0131-되돌림강조의채움페이드형상과시간축Layer소유.md) | 되돌림 강조의 채움·페이드 형상과 시간 축 Layer 소유 | Accepted | 2026-09-22 | 주 |
| [ADR-0138](Decisions/ADR-0138-0자되돌림대상의측정폭caret줄밴드와미해상침묵.md) | 0 자 텍스트 되돌림 대상의 기하 해상 | Accepted | 2026-09-23 | 주 |
| [ADR-0139](Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유.md) | 되돌림 강조 형상의 element 종류별 정책과 표시 기하의 합성층 소유 | Accepted · 부분 대체 → [ADR-0141](Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지.md) · [ADR-0203](Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) | 2026-09-23 | 주 |
| [ADR-0140](Decisions/ADR-0140-텍스트되돌림대상의실제로바뀐문자범위하나와사라진조각.md) | 텍스트 되돌림 대상의 입도 | Accepted | 2026-09-23 | 주 |
| [ADR-0141](Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지.md) | 도형 renderer 의 선 폭 여유 입력 | Accepted | 2026-09-23 | 주 |
| [ADR-0142](Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선.md) | 되돌림 대상 선택의 문서 전역 식별과 비구조 항목의 요소 우선 | Accepted · 부분 대체 → [ADR-0164](Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md) | 2026-09-23 | 주 |
| [ADR-0164](Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md) | 페이지 설정이 바뀐 항목의 되돌림 대상은 그 페이지 전체 | Accepted | 2026-09-29 | 주 |
| [ADR-0218](Decisions/ADR-0218-Undo이력원본의메모리보유와Undo깊이상한.md) | Undo 이력 원본의 메모리 보유와 Undo 깊이 상한 | Accepted | 2026-10-09 | 주 |
| [ADR-0297](Decisions/ADR-0297-지우개한번의문지르기를되돌리기한단위로묶는다.md) | 지우개 한 번의 문지르기를 되돌리기 한 단위로 묶는다 | Accepted | 2026-10-20 | 주 |
| [ADR-0094](Decisions/ADR-0094-선택대체뒤되돌리기사슬의후방흡수허용.md) | 선택 대체 뒤 되돌리기 사슬의 후방 흡수 허용 | Accepted | 2026-09-09 | 보조 |
| [ADR-0202](Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) | 커서 추종 · 되돌림 노출의 양축 최소 이동 | Accepted | 2026-10-07 | 보조 |
| [ADR-0258](Decisions/ADR-0258-편집엔진공개인터페이스는프로덕션소비자가쓰는멤버로한정하고UndoRedo는명령실행으로만들어간다.md) | 편집 엔진 공개 인터페이스는 프로덕션 소비자가 쓰는 멤버로 한정하고 Undo · Redo 는 명령 실행으로만 들어간다 | Accepted | 2026-10-15 | 보조 |
| [ADR-0260](Decisions/ADR-0260-편집명령의실행속성은편집엔진의전수분기하나가소유하고명령타입에두지않는다.md) | 편집 명령의 실행 속성은 편집 엔진의 전수 분기 하나가 소유하고 명령 타입에 두지 않는다 | Accepted | 2026-10-15 | 보조 |
| [ADR-0289](Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 수식 편집 패널은 성공한 조판마다 문서에 반영하고 패널 세션을 되돌리기 한 단위로 묶는다 | Accepted | 2026-10-19 | 보조 |
| [ADR-0300](Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) | 묶음 선택은 한 페이지 소유이며 이동은 비악화 벽과 포인터 기준 페이지 전환을 따르고 변경은 다건 원자 명령 하나다 | Accepted · 부분 대체 → [ADR-0306](Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md) | 2026-10-20 | 보조 |
| [ADR-0303](Decisions/ADR-0303-획강조글로우는기하산출때최대화면배율정밀도의면경로로펼쳐두고그리기는채우기만한다.md) | 획 강조 글로우는 기하 산출 때 최대 화면 배율 정밀도의 면 경로로 펼쳐 두고, 그리기는 채우기만 한다 | Accepted | 2026-10-21 | 보조 |

### 도형 · 이미지 조작

33건 (주 21 · 보조 12)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0122](Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md) | 선택 element 의 page-agnostic 조작 도달성 | Accepted · 부분 대체 → [ADR-0172](Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) | 2026-09-21 | 주 |
| [ADR-0128](Decisions/ADR-0128-element선택chrome의화면dp고정과핸들겹침최근접판정.md) | element 선택 chrome 의 화면 dp 고정과 핸들 겹침 최근접 판정 | Accepted | 2026-09-22 | 주 |
| [ADR-0132](Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | overlay 겹침 순서의 겹침 층 모델 | Accepted | 2026-09-23 | 주 |
| [ADR-0133](Decisions/ADR-0133-첫선택hit의합성역순과선택가능후보한정.md) | 첫 선택 hit 의 합성 역순과 선택 가능 후보 한정 | Accepted | 2026-09-23 | 주 |
| [ADR-0157](Decisions/ADR-0157-PageElement종류분기의포괄갈래금지와종류집합트립와이어.md) | PageElement 종류 분기의 포괄 갈래 금지와 종류 집합 트립와이어 | Accepted | 2026-09-27 | 주 |
| [ADR-0162](Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환.md) | 도형·이미지 배치 경계의 owner 페이지 사각형 한정 | Accepted · 부분 대체 → [ADR-0167](Decisions/ADR-0167-리사이즈crop벽따라미끄러짐과허용영역2D투영.md) · [ADR-0168](Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) · [ADR-0169](Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장.md) · [ADR-0310](Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 2026-09-29 | 주 |
| [ADR-0163](Decisions/ADR-0163-용지변경시도형이미지페이지안밀어넣기와손글씨로드무보정.md) | 용지 변경 시 도형·이미지의 페이지 안 밀어 넣기 | Accepted · 부분 대체 → [ADR-0164](Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md) · [ADR-0168](Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) | 2026-09-29 | 주 |
| [ADR-0167](Decisions/ADR-0167-리사이즈crop벽따라미끄러짐과허용영역2D투영.md) | 리사이즈·crop 의 벽 따라 미끄러짐 | Superseded → [ADR-0169](Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장.md) | 2026-09-29 | 주 |
| [ADR-0168](Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) | 배치 판정 입력의 잉크 경계 | Accepted · 부분 대체 → [ADR-0300](Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) · [ADR-0309](Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 2026-09-29 | 주 |
| [ADR-0169](Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장.md) | 리사이즈·crop 의 벽 따라 미끄러짐 | Accepted · 부분 대체 → [ADR-0171](Decisions/ADR-0171-crop벽따라미끄러짐의단일규칙적용과원본끝포화의창산식소유.md) | 2026-09-30 | 주 |
| [ADR-0170](Decisions/ADR-0170-다각형리사이즈의거울상뒤집힘.md) | 다각형 리사이즈의 거울상 뒤집힘 | Accepted | 2026-09-30 | 주 |
| [ADR-0171](Decisions/ADR-0171-crop벽따라미끄러짐의단일규칙적용과원본끝포화의창산식소유.md) | crop 벽 따라 미끄러짐의 단일 규칙 적용 | Accepted | 2026-09-30 | 주 |
| [ADR-0172](Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) | 문서 위·아래 밖 포인터의 연속 좌표 | Accepted | 2026-09-30 | 주 |
| [ADR-0210](Decisions/ADR-0210-도형도구1회성무장의그리기완결소비와취소유지.md) | 도형 도구의 1회성 무장은 그리기 완결에서만 소비하고 취소에서는 유지한다 | Accepted | 2026-10-08 | 주 |
| [ADR-0274](Decisions/ADR-0274-도형이미지회전은화면상각도를90도배수에자석형으로붙이고Shift와설정으로끈다.md) | 도형·이미지 회전은 화면상 각도를 90° 배수에 자석형으로 붙이고 Shift 와 설정으로 끈다 | Accepted | 2026-10-17 | 주 |
| [ADR-0276](Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md) | 이미지 자르기 모드의 회전은 crop rect 를 돌리고 이미지는 화면에 고정하며, crop rect 는 잡은 크기를 상한으로 줄었다 커지고, crop rect 안을 끌면 크기를 지킨 채 source rect 안에서 옮긴다 | Accepted | 2026-10-17 | 주 |
| [ADR-0299](Decisions/ADR-0299-올가미는보이는잉크에일부라도걸친element를고르고종류필터는후보술어로만작동한다.md) | 올가미는 보이는 잉크에 일부라도 걸친 element 를 고르고 종류 필터는 후보 술어로만 작동한다 | Accepted | 2026-10-20 | 주 |
| [ADR-0300](Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) | 묶음 선택은 한 페이지 소유이며 이동은 비악화 벽과 포인터 기준 페이지 전환을 따르고 변경은 다건 원자 명령 하나다 | Accepted · 부분 대체 → [ADR-0306](Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md) | 2026-10-20 | 주 |
| [ADR-0301](Decisions/ADR-0301-element클립보드는앱안문서간이고시스템클립보드표지로최신클립을가른다.md) | element 클립보드는 앱 안 문서 간이고 시스템 클립보드 표지로 최신 클립을 가른다 | Accepted | 2026-10-20 | 주 |
| [ADR-0306](Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md) | 획 잉크 경계는 LOD 렌더 곡선의 제어점 상한으로 element 만으로 산출한다 | Accepted | 2026-10-21 | 주 |
| [ADR-0308](Decisions/ADR-0308-element조작이페이지벽에막히면막힌변의접촉구간을파랑네온으로잠깐밝힌다.md) | element 조작이 페이지 벽에 막히면 막힌 변의 접촉 구간을 파랑 네온으로 잠깐 밝힌다 | Accepted | 2026-10-21 | 주 |
| [ADR-0010](Decisions/ADR-0010-element좌표owner페이지로컬EMU.md) | element geometry = owner page-local 절대 EMU | Accepted | 2026-07-07 | 보조 |
| [ADR-0081](Decisions/ADR-0081-element선택중본문longpress의해제후단어선택.md) | 요소 선택 중 본문 길게 누르기의 해제 후 단어 선택 | Accepted | 2026-09-07 | 보조 |
| [ADR-0115](Decisions/ADR-0115-비collapsed텍스트선택성립시element선택대칭해제.md) | 비어 있지 않은 텍스트 선택이 성립하면 요소 선택을 해제하는 대칭 규칙 | Accepted | 2026-09-18 | 보조 |
| [ADR-0127](Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트.md) | 그리기 drag 의 owner 기준 연속 사상 | Accepted · 부분 대체 → [ADR-0168](Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) · [ADR-0172](Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) · [ADR-0309](Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 2026-09-21 | 보조 |
| [ADR-0141](Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지.md) | 도형 renderer 의 선 폭 여유 입력 | Accepted | 2026-09-23 | 보조 |
| [ADR-0203](Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) | 이미지 원본 바이트의 문서 값 운반과 도달성 회수 | Accepted · 부분 대체 → [ADR-0215](Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 2026-10-07 | 보조 |
| [ADR-0277](Decisions/ADR-0277-이미지crop은source분율공간의평행사변형으로표현하고형식을40으로올리며committed렌더를한경로로둔다.md) | 이미지 crop 은 source 분율 공간의 평행사변형으로 표현하고 .dnote 형식을 4.0 으로 올리며, committed 렌더를 clip 과 행렬의 한 경로로 둔다 | Accepted | 2026-10-17 | 보조 |
| [ADR-0298](Decisions/ADR-0298-올가미는입력모드이고올가미모드에서스타일러스는언제나올가미를그리며선택조작은손가락이한다.md) | 올가미는 입력 모드이고 올가미 모드에서 스타일러스는 언제나 올가미를 그리며 선택 조작은 손가락이 한다 | Accepted | 2026-10-20 | 보조 |
| [ADR-0302](Decisions/ADR-0302-묶음이동미리보기는grab시점기하를한번기록하고레이어이동으로옮기며비용은같은문서단일element끌기대비로판정한다.md) | 묶음 이동 미리보기는 grab 시점 기하를 한 번 기록하고 레이어 이동으로 옮기며, 비용은 같은 문서 단일 element 끌기 대비로 판정한다 | Accepted · 부분 대체 → [ADR-0307](Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md) | 2026-10-21 | 보조 |
| [ADR-0305](Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md) | 올가미 경로의 시작 창은 시간만으로 닫고, 손가락의 페이지 밖 시작은 시작 창 동안 처분을 미룬다 | Accepted | 2026-10-21 | 보조 |
| [ADR-0307](Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md) | 고른 획의 페이지 밖 몫은 묶음 선택 층이 같은 잉크로 그린다 | Accepted | 2026-10-21 | 보조 |
| [ADR-0309](Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 도형 그리기 끝점 clamp 는 배치 산식 한 함수가 하고, 사각형 clamp helper 는 domain 에 둔다 | Accepted | 2026-10-21 | 보조 |

### 손글씨 · 그리기

24건 (주 9 · 보조 15)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0005](Decisions/ADR-0005-자체벡터브러시엔진채택.md) | 자체 벡터 브러시 엔진 채택 (Android Ink API 폐기) | Accepted | 2025-11-25 | 주 |
| [ADR-0121](Decisions/ADR-0121-그리기지우기drag경로의ownerband구속과이탈프레임skip.md) | 그리기·지우기 drag 경로의 owner band 구속 | Accepted · 부분 대체 → [ADR-0127](Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트.md) | 2026-09-21 | 주 |
| [ADR-0127](Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트.md) | 그리기 drag 의 owner 기준 연속 사상 | Accepted · 부분 대체 → [ADR-0168](Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) · [ADR-0172](Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) · [ADR-0309](Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 2026-09-21 | 주 |
| [ADR-0177](Decisions/ADR-0177-지우개크기조절의지름라벨필압스위치와잉크가장자리히트.md) | 지우개 크기 조절 | Accepted · 부분 대체 → [ADR-0300](Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) | 2026-10-02 | 주 |
| [ADR-0178](Decisions/ADR-0178-도구전환시도구별마지막두께기억.md) | 도구 전환 시 도구별 마지막 두께 기억 | Accepted | 2026-10-02 | 주 |
| [ADR-0179](Decisions/ADR-0179-DRAW탭두께크기슬라이더의시스템터치취소처분.md) | DRAW 탭 펜 두께 · 지우개 크기 슬라이더의 시스템 터치 취소 | Accepted | 2026-10-02 | 주 |
| [ADR-0209](Decisions/ADR-0209-스타일러스지우개끝의입력모드우선과지우개도구설정.md) | 스타일러스 지우개 끝은 입력 모드보다 먼저 지우개로 동작하고 크기 · 필압은 지우개 도구 설정을 쓴다 | Accepted | 2026-10-08 | 주 |
| [ADR-0216](Decisions/ADR-0216-획LOD의element별벡터형태.md) | 획 LOD의 element 별 벡터 형태 | Accepted | 2026-10-09 | 주 |
| [ADR-0309](Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 도형 그리기 끝점 clamp 는 배치 산식 한 함수가 하고, 사각형 clamp helper 는 domain 에 둔다 | Accepted | 2026-10-21 | 주 |
| [ADR-0132](Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | overlay 겹침 순서의 겹침 층 모델 | Accepted | 2026-09-23 | 보조 |
| [ADR-0172](Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) | 문서 위·아래 밖 포인터의 연속 좌표 | Accepted | 2026-09-30 | 보조 |
| [ADR-0207](Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md) | 다중 포인터 판정은 눌린 Touch 포인터 수로 센다 | Accepted | 2026-10-08 | 보조 |
| [ADR-0208](Decisions/ADR-0208-그리기경로와조기종결뒤남은포인터의엔진승격양보.md) | 그리기 경로와 조기 종결 뒤 남은 포인터의 엔진 승격 양보 | Accepted · 부분 대체 → [ADR-0214](Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) · [ADR-0305](Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md) | 2026-10-08 | 보조 |
| [ADR-0214](Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) | 손가락 펜 손가락의 시간 · 거리 의도 판정 | Accepted | 2026-10-09 | 보조 |
| [ADR-0220](Decisions/ADR-0220-LOD는원본이생기는순간만든다.md) | LOD 는 원본이 생기는 순간 만든다 | Accepted | 2026-10-09 | 보조 |
| [ADR-0222](Decisions/ADR-0222-획본문LOD의이진부호와무압축항목.md) | 획 본문 · LOD 의 이진 부호와 무압축 항목 | Accepted | 2026-10-10 | 보조 |
| [ADR-0261](Decisions/ADR-0261-제스처진입판정은엔진의대기상태누르기전이하나가내리고그리기진행은그리기경로가소유한다.md) | 제스처 진입 판정은 엔진의 대기 상태 누르기 전이 하나가 내리고 그리기 진행은 그리기 경로가 소유한다 | Accepted | 2026-10-15 | 보조 |
| [ADR-0297](Decisions/ADR-0297-지우개한번의문지르기를되돌리기한단위로묶는다.md) | 지우개 한 번의 문지르기를 되돌리기 한 단위로 묶는다 | Accepted | 2026-10-20 | 보조 |
| [ADR-0298](Decisions/ADR-0298-올가미는입력모드이고올가미모드에서스타일러스는언제나올가미를그리며선택조작은손가락이한다.md) | 올가미는 입력 모드이고 올가미 모드에서 스타일러스는 언제나 올가미를 그리며 선택 조작은 손가락이 한다 | Accepted | 2026-10-20 | 보조 |
| [ADR-0299](Decisions/ADR-0299-올가미는보이는잉크에일부라도걸친element를고르고종류필터는후보술어로만작동한다.md) | 올가미는 보이는 잉크에 일부라도 걸친 element 를 고르고 종류 필터는 후보 술어로만 작동한다 | Accepted | 2026-10-20 | 보조 |
| [ADR-0306](Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md) | 획 잉크 경계는 LOD 렌더 곡선의 제어점 상한으로 element 만으로 산출한다 | Accepted | 2026-10-21 | 보조 |
| [ADR-0307](Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md) | 고른 획의 페이지 밖 몫은 묶음 선택 층이 같은 잉크로 그린다 | Accepted | 2026-10-21 | 보조 |
| [ADR-0308](Decisions/ADR-0308-element조작이페이지벽에막히면막힌변의접촉구간을파랑네온으로잠깐밝힌다.md) | element 조작이 페이지 벽에 막히면 막힌 변의 접촉 구간을 파랑 네온으로 잠깐 밝힌다 | Accepted | 2026-10-21 | 보조 |
| [ADR-0315](Decisions/ADR-0315-편집입력의실행은책임별처리기가하고액션라우터와그리기루프는하나씩이다.md) | 편집 입력의 실행은 책임별 처리기가 하고 액션 라우터와 그리기 루프는 하나씩이다 | Accepted | 2026-12-24 | 보조 |

### 이미지 삽입

7건 (주 4 · 보조 3)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0165](Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) | 이미지 삽입의 탭 배치 모드 | Accepted · 부분 대체 → [ADR-0207](Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md) | 2026-09-29 | 주 |
| [ADR-0166](Decisions/ADR-0166-이미지기본크기의본문영역맞춤축소.md) | 이미지 기본 크기의 본문 영역 맞춤 축소 | Accepted · 부분 대체 → [ADR-0269](Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md) | 2026-09-29 | 주 |
| [ADR-0269](Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md) | 이미지 삽입 원본 크기는 기기와 무관한 고정 96 dpi 로 환산한다 | Accepted | 2026-10-16 | 주 |
| [ADR-0270](Decisions/ADR-0270-삽입이미지의원본형식은PNGJPEGWebP로닫고바이트로판별하며그밖형식은다시부호화한다.md) | 삽입 이미지의 원본 형식은 PNG · JPEG · WebP 로 닫고 바이트로 판별하며 그 밖 형식은 다시 부호화한다 | Accepted | 2026-10-16 | 주 |
| [ADR-0219](Decisions/ADR-0219-이미지긴변상한산식의Domain단일권위와표본정확축소디코드.md) | 이미지 긴 변 상한 산식의 Domain 단일 권위와 표본 + 정확 축소 디코드 | Accepted · 부분 대체 → [ADR-0239](Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md) · [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 2026-10-09 | 보조 |
| [ADR-0220](Decisions/ADR-0220-LOD는원본이생기는순간만든다.md) | LOD 는 원본이 생기는 순간 만든다 | Accepted | 2026-10-09 | 보조 |
| [ADR-0278](Decisions/ADR-0278-화면dim은테마scrim에두단계농도를씌운정의하나와구멍뚫기그리기하나로둔다.md) | 화면 dim 은 테마 scrim 에 두 단계 농도를 씌운 정의 하나와 구멍 뚫기 그리기 하나로 두고, 이미지 자르기 모드는 source rect 밖을 2단계 · source rect 안 crop rect 밖을 1단계로 어둡게 한다 | Accepted | 2026-10-17 | 보조 |

### 수식

18건 (주 15 · 보조 3)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0279](Decisions/ADR-0279-수식은고정버전typst공식엔진을네이티브로내장해조판하고Frame을앱렌더러가그린다.md) | 수식은 고정 버전 typst 공식 엔진을 네이티브로 내장해 조판하고 엔진의 Frame 을 앱 렌더러가 그린다 | Accepted | 2026-10-18 | 주 |
| [ADR-0280](Decisions/ADR-0280-수식의조판결과는문서에저장되는그림의정본이고고칠때만다시조판한다.md) | 수식의 조판 결과는 문서에 저장되는 그림의 정본이고 고칠 때만 다시 조판한다 | Accepted · 부분 대체 → [ADR-0287](Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md) | 2026-10-18 | 주 |
| [ADR-0281](Decisions/ADR-0281-수식은텍스트흐름안의원자이고인라인은대체문자1자블록은수식하나의문단이며수식끼리독립이다.md) | 수식은 텍스트 흐름 안의 원자다 | Accepted | 2026-10-18 | 주 |
| [ADR-0282](Decisions/ADR-0282-수식은편집패널에서넣고고치며조판은패널미리보기단계에서끝내레이아웃과편집명령이엔진을기다리지않는다.md) | 수식은 편집 패널에서 넣고 고치며, 조판은 패널 미리보기 단계에서 끝내 레이아웃과 편집 명령이 엔진을 기다리지 않는다 | Accepted · 부분 대체 → [ADR-0289](Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 2026-10-18 | 주 |
| [ADR-0283](Decisions/ADR-0283-수식이섞인선택의복사는한클립에앱전용표현과평문typst소스를함께싣는다.md) | 수식이 섞인 선택의 복사는 한 클립에 앱 전용 표현과 평문 typst 소스를 함께 싣는다 | Accepted | 2026-10-18 | 주 |
| [ADR-0284](Decisions/ADR-0284-수식소스가정한색은그색으로그리고색을정하지않은부분만글자색을따른다.md) | 수식 소스가 정한 색은 그 색으로 그리고 색을 정하지 않은 부분만 글자 색을 따른다 | Accepted | 2026-10-18 | 주 |
| [ADR-0285](Decisions/ADR-0285-수식조판의시간제한은기다림을끊고계산중인작업자를버려교체하며버린작업자는하나까지둔다.md) | 수식 조판의 시간 제한은 기다림을 끊고 계산 중인 작업자를 버려 교체하며 버린 작업자는 하나까지 둔다 | Accepted | 2026-10-18 | 주 |
| [ADR-0286](Decisions/ADR-0286-수식조각은Run의선택키로싣고형식을41로올린다.md) | 수식 조각은 Run 의 선택 키로 싣고 .dnote 형식을 4.1 로 올린다 | Accepted | 2026-10-18 | 주 |
| [ADR-0287](Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md) | 결과가 없거나 무효인 수식은 편집 화면 열기에서만 채우고 다음 편집 저장에 싣는다 | Accepted | 2026-10-18 | 주 |
| [ADR-0288](Decisions/ADR-0288-블록수식문단은커서자리에넣고안의입력은이웃새문단으로보내며경계병합은빈쪽만지우고서식은넣은자리서식에서가운데정렬로둔다.md) | 블록 수식 문단은 커서 자리에서 나눠 넣고 그 안에서 친 글자는 이웃 새 문단으로 보낸다 | Accepted | 2026-10-19 | 주 |
| [ADR-0289](Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 수식 편집 패널은 성공한 조판마다 문서에 반영하고 패널 세션을 되돌리기 한 단위로 묶는다 | Accepted | 2026-10-19 | 주 |
| [ADR-0290](Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) | 수식 box 안 손가락 tap 은 caret 을 놓지 않고 그 수식의 편집 패널을 연다 | Accepted | 2026-10-19 | 주 |
| [ADR-0293](Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md) | 수식이 섞인 선택의 앱 전용 표현은 클립 설명의 extras 에 싣는다 | Accepted | 2026-10-20 | 주 |
| [ADR-0294](Decisions/ADR-0294-붙여넣은수식은복사한수식의서식을유지하고같이붙인텍스트는넣는자리서식을따른다.md) | 붙여 넣은 수식은 복사한 수식의 서식을 유지하고 같이 붙인 텍스트는 넣는 자리 서식을 따른다 | Accepted | 2026-10-20 | 주 |
| [ADR-0296](Decisions/ADR-0296-붙여넣기표현의조판결과는해독때구조를검사하고어긋난결과만버려다시조판한다.md) | 붙여넣기 표현의 조판 결과는 해독 때 구조를 검사하고 어긋난 결과만 버려 다시 조판한다 | Accepted | 2026-10-20 | 주 |
| [ADR-0291](Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md) | 수식 편집 패널이 앱 안에서 닫히면 연 시점에 켜져 있던 문서 입력 세션을 다시 켠다 | Accepted | 2026-10-19 | 보조 |
| [ADR-0292](Decisions/ADR-0292-수식편집패널이열린동안편집화면크기를연순간그대로고정해키보드로줄지않게한다.md) | 수식 편집 패널이 열린 동안 편집 화면 크기를 연 순간 그대로 고정해 키보드로 줄지 않게 한다 | Accepted | 2026-10-19 | 보조 |
| [ADR-0295](Decisions/ADR-0295-수식이든조각의붙여넣기는작업스레드에서준비하고메인에서적용한다.md) | 수식이 든 조각의 붙여넣기는 작업 스레드에서 준비하고 메인에서 적용한다 | Accepted | 2026-10-20 | 보조 |

### 색상 팔레트

15건 (주 8 · 보조 7)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0020](Decisions/ADR-0020-색상스와치접근성계약.md) | 색상 스와치의 접근성 계약 (48dp 터치 슬롯 · 슬롯/시각 분리 · 비색 신호 · 이름 노출) | Accepted · 부분 대체 → [ADR-0151](Decisions/ADR-0151-최근사용색행의좁은터치슬롯과팝업폭고정.md) | 2026-08-10 | 주 |
| [ADR-0021](Decisions/ADR-0021-색상선택표면하이브리드형식.md) | 색상 선택 표면의 하이브리드 형식 (인라인 프리셋 + 팝업 전체 팔레트 + 임의 색 허용) | Accepted · 부분 대체 → [ADR-0109](Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) | 2026-08-10 | 주 |
| [ADR-0147](Decisions/ADR-0147-색상팔레트최근사용색의절닫힘기록과앱전역RGB목록.md) | 색상 팔레트 최근 사용 색 | Accepted · 부분 대체 → [ADR-0152](Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) · [ADR-0173](Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) | 2026-09-25 | 주 |
| [ADR-0151](Decisions/ADR-0151-최근사용색행의좁은터치슬롯과팝업폭고정.md) | 색상 팔레트 최근 사용 색 행의 좁은 터치 슬롯 | Accepted | 2026-09-27 | 주 |
| [ADR-0152](Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) | 커스텀 색 편집 팝업과 닫힐 때만 기록 | Accepted · 부분 대체 → [ADR-0174](Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md) | 2026-09-27 | 주 |
| [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) | 색상 팔레트 두 팝업의 창 모달과 팔레트 IME 중립 철회 | Accepted · 부분 대체 → [ADR-0173](Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) | 2026-09-27 | 주 |
| [ADR-0173](Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) | 색상 팔레트 스포이드 | Accepted · 부분 대체 → [ADR-0175](Decisions/ADR-0175-스포이드고르기도중두번째포인터가닿은제스처의무효.md) | 2026-10-01 | 주 |
| [ADR-0175](Decisions/ADR-0175-스포이드고르기도중두번째포인터가닿은제스처의무효.md) | 스포이드 고르기 도중 두 번째 포인터가 닿은 제스처의 무효 | Accepted | 2026-10-01 | 주 |
| [ADR-0109](Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) | 소프트 키보드 하강의 IME 세션 즉시 종료와 서식 표면의 IME 중립화 | Accepted · 부분 대체 → [ADR-0119](Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) · [ADR-0152](Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) · [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) | 2026-09-18 | 보조 |
| [ADR-0113](Decisions/ADR-0113-편집형필드focus중앵커열기확정과색상코드필드유효값즉시확정.md) | 편집형 필드 focus 중 드롭다운 앵커 열기의 편집 중 값 확정과 색상 코드 필드의 유효값 즉시 확정 | Accepted · 부분 대체 → [ADR-0119](Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) · [ADR-0268](Decisions/ADR-0268-HOME탭앵커열기의줄간격칸편집중값제자리확정.md) | 2026-09-18 | 보조 |
| [ADR-0119](Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) | 편집형 claim 획득의 문서 선택 보존과 색상 코드 유효값의 선택 범위 즉시 적용 | Accepted · 부분 대체 → [ADR-0152](Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) | 2026-09-18 | 보조 |
| [ADR-0146](Decisions/ADR-0146-사용자설정영속계층의typedDataStore채택과문서저장경계밖앱전역설정파일.md) | 사용자 설정 영속 계층 | Accepted | 2026-09-25 | 보조 |
| [ADR-0187](Decisions/ADR-0187-선택범위서식의툴바표시와혼합규칙.md) | 선택 범위 서식의 툴바 표시와 혼합 규칙 | Accepted | 2026-10-04 | 보조 |
| [ADR-0238](Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md) | 렌더 파이프라인은 문서만 그리고 화면 표시 효과는 형제 레이어가 그린다 | Accepted · 부분 대체 → [ADR-0311](Decisions/ADR-0311-편집화면페이지chrome은그림자없이용지바로바깥화면1px테두리만그린다.md) | 2026-10-11 | 보조 |
| [ADR-0278](Decisions/ADR-0278-화면dim은테마scrim에두단계농도를씌운정의하나와구멍뚫기그리기하나로둔다.md) | 화면 dim 은 테마 scrim 에 두 단계 농도를 씌운 정의 하나와 구멍 뚫기 그리기 하나로 두고, 이미지 자르기 모드는 source rect 밖을 2단계 · source rect 안 crop rect 밖을 1단계로 어둡게 한다 | Accepted | 2026-10-17 | 보조 |

### 입력 제스처 공통

18건 (주 10 · 보조 8)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0014](Decisions/ADR-0014-제스처엔진presentation귀속.md) | 제스처 엔진 presentation 귀속 (판정 / 라우팅 / 실행 3단 분리) | Accepted | 2026-06-01 | 주 |
| [ADR-0024](Decisions/ADR-0024-gesture경로document신선도의provider승격.md) | gesture 경로 document 신선도의 provider 승격 | Accepted · 부분 대체 → [ADR-0273](Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md) | 2026-08-14 | 주 |
| [ADR-0174](Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md) | 시스템 터치 취소는 진행 중 조작을 확정하지 않는다 | Accepted | 2026-10-01 | 주 |
| [ADR-0207](Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md) | 다중 포인터 판정은 눌린 Touch 포인터 수로 센다 | Accepted | 2026-10-08 | 주 |
| [ADR-0208](Decisions/ADR-0208-그리기경로와조기종결뒤남은포인터의엔진승격양보.md) | 그리기 경로와 조기 종결 뒤 남은 포인터의 엔진 승격 양보 | Accepted · 부분 대체 → [ADR-0214](Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) · [ADR-0305](Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md) | 2026-10-08 | 주 |
| [ADR-0214](Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) | 손가락 펜 손가락의 시간 · 거리 의도 판정 | Accepted | 2026-10-09 | 주 |
| [ADR-0261](Decisions/ADR-0261-제스처진입판정은엔진의대기상태누르기전이하나가내리고그리기진행은그리기경로가소유한다.md) | 제스처 진입 판정은 엔진의 대기 상태 누르기 전이 하나가 내리고 그리기 진행은 그리기 경로가 소유한다 | Accepted | 2026-10-15 | 주 |
| [ADR-0298](Decisions/ADR-0298-올가미는입력모드이고올가미모드에서스타일러스는언제나올가미를그리며선택조작은손가락이한다.md) | 올가미는 입력 모드이고 올가미 모드에서 스타일러스는 언제나 올가미를 그리며 선택 조작은 손가락이 한다 | Accepted | 2026-10-20 | 주 |
| [ADR-0305](Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md) | 올가미 경로의 시작 창은 시간만으로 닫고, 손가락의 페이지 밖 시작은 시작 창 동안 처분을 미룬다 | Accepted | 2026-10-21 | 주 |
| [ADR-0315](Decisions/ADR-0315-편집입력의실행은책임별처리기가하고액션라우터와그리기루프는하나씩이다.md) | 편집 입력의 실행은 책임별 처리기가 하고 액션 라우터와 그리기 루프는 하나씩이다 | Accepted | 2026-12-24 | 주 |
| [ADR-0149](Decisions/ADR-0149-제스처판정규칙의제스처Spec소유와어댑터상주판정공시.md) | 제스처 판정 규칙의 제스처 Spec 소유와 어댑터 상주 판정 공시 | Accepted | 2026-09-25 | 보조 |
| [ADR-0179](Decisions/ADR-0179-DRAW탭두께크기슬라이더의시스템터치취소처분.md) | DRAW 탭 펜 두께 · 지우개 크기 슬라이더의 시스템 터치 취소 | Accepted | 2026-10-02 | 보조 |
| [ADR-0209](Decisions/ADR-0209-스타일러스지우개끝의입력모드우선과지우개도구설정.md) | 스타일러스 지우개 끝은 입력 모드보다 먼저 지우개로 동작하고 크기 · 필압은 지우개 도구 설정을 쓴다 | Accepted | 2026-10-08 | 보조 |
| [ADR-0210](Decisions/ADR-0210-도형도구1회성무장의그리기완결소비와취소유지.md) | 도형 도구의 1회성 무장은 그리기 완결에서만 소비하고 취소에서는 유지한다 | Accepted | 2026-10-08 | 보조 |
| [ADR-0274](Decisions/ADR-0274-도형이미지회전은화면상각도를90도배수에자석형으로붙이고Shift와설정으로끈다.md) | 도형·이미지 회전은 화면상 각도를 90° 배수에 자석형으로 붙이고 Shift 와 설정으로 끈다 | Accepted | 2026-10-17 | 보조 |
| [ADR-0276](Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md) | 이미지 자르기 모드의 회전은 crop rect 를 돌리고 이미지는 화면에 고정하며, crop rect 는 잡은 크기를 상한으로 줄었다 커지고, crop rect 안을 끌면 크기를 지킨 채 source rect 안에서 옮긴다 | Accepted | 2026-10-17 | 보조 |
| [ADR-0290](Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) | 수식 box 안 손가락 tap 은 caret 을 놓지 않고 그 수식의 편집 패널을 연다 | Accepted | 2026-10-19 | 보조 |
| [ADR-0310](Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 편집 화면의 이웃 페이지 사이에 간격을 두고, 간격 안 포인터는 가까운 페이지의 사각형 밖으로 처분한다 | Accepted | 2026-10-24 | 보조 |

### 렌더링 층

38건 (주 25 · 보조 13)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0026](Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유.md) | viewport 경계 clip 의 Editor 합성층 소유 (캔버스 콘텐츠는 viewport rect 를 넘지 않는다) | Accepted | 2026-08-18 | 주 |
| [ADR-0027](Decisions/ADR-0027-caret점멸이산토글구동채택.md) | caret 점멸의 이산 토글 구동 채택 (연속 크로스페이드 폐기) | Accepted | 2026-08-18 | 주 |
| [ADR-0028](Decisions/ADR-0028-caret무효화격리철회및소비측단독격리.md) | caret 무효화 격리 철회 | Accepted | 2026-08-18 | 주 |
| [ADR-0070](Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속.md) | 선택 하이라이트 렌더의 전용 레이어 귀속과 화면 엔진 세대 결속 | Accepted | 2026-09-03 | 주 |
| [ADR-0193](Decisions/ADR-0193-IME조합구간표지의화면전용레이어와caret동형밑줄.md) | IME 조합 구간 표지의 화면 전용 레이어와 caret 동형 밑줄 | Accepted | 2026-10-05 | 주 |
| [ADR-0204](Decisions/ADR-0204-렌더파이프라인전역캐시무효화진입점의폐지.md) | 렌더 파이프라인 전역 캐시 무효화 진입점의 폐지 | Accepted · 부분 대체 → [ADR-0230](Decisions/ADR-0230-편집비트맵캐시는편집세션해제때비운다.md) | 2026-10-07 | 주 |
| [ADR-0217](Decisions/ADR-0217-원본상주범위와LOD표시.md) | 원본 상주 범위와 LOD 표시 | Accepted · 부분 대체 → [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 2026-10-09 | 주 |
| [ADR-0219](Decisions/ADR-0219-이미지긴변상한산식의Domain단일권위와표본정확축소디코드.md) | 이미지 긴 변 상한 산식의 Domain 단일 권위와 표본 + 정확 축소 디코드 | Accepted · 부분 대체 → [ADR-0239](Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md) · [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 2026-10-09 | 주 |
| [ADR-0221](Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md) | 원본 조회는 렌더 매체 문맥이 운반한다 | Accepted | 2026-10-09 | 주 |
| [ADR-0230](Decisions/ADR-0230-편집비트맵캐시는편집세션해제때비운다.md) | 편집 비트맵 캐시는 편집 세션 해제 때 비운다 | Accepted · 부분 대체 → [ADR-0249](Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md) | 2026-10-10 | 주 |
| [ADR-0238](Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md) | 렌더 파이프라인은 문서만 그리고 화면 표시 효과는 형제 레이어가 그린다 | Accepted · 부분 대체 → [ADR-0311](Decisions/ADR-0311-편집화면페이지chrome은그림자없이용지바로바깥화면1px테두리만그린다.md) | 2026-10-11 | 주 |
| [ADR-0239](Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md) | 원본으로만 그리는 매체의 이미지 디코드 메모리 부족은 출력 실패다 | Accepted · 부분 대체 → [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 2026-10-11 | 주 |
| [ADR-0240](Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다.md) | 콘텐츠 Canvas 재기록은 가시 페이지 집합 · 문서 변경으로 한정한다 | Accepted · 부분 대체 → [ADR-0250](Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md) | 2026-10-11 | 주 |
| [ADR-0246](Decisions/ADR-0246-편집화면의프레임단위상태는그리는단계에서읽고뷰포트변환은composition밖에서읽는다.md) | 편집 화면의 프레임 단위 상태는 그리는 단계에서 읽고 뷰포트 변환은 composition 밖에서 읽는다 | Accepted · 부분 대체 → [ADR-0248](Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다.md) · [ADR-0250](Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md) | 2026-10-11 | 주 |
| [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 편집 화면 원본 이미지 비트맵은 그리기 밖에서 디코드하고 준비 전에는 LOD 를 그린다 | Accepted | 2026-10-14 | 주 |
| [ADR-0248](Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다.md) | 편집 화면의 뷰포트 변환은 명시 GraphicsLayer 속성으로 배치 단계에서 반영한다 | Accepted | 2026-10-14 | 주 |
| [ADR-0249](Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md) | 편집 이미지 비트맵 캐시는 지금 편집 세션의 해제에서만 전부 비운다 | Accepted | 2026-10-14 | 주 |
| [ADR-0250](Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md) | 편집 화면 변환 노드의 여백은 viewport 를 최소 배율로 나눈 값으로 배율과 무관하게 둔다 | Accepted | 2026-10-14 | 주 |
| [ADR-0255](Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md) | 렌더 경로의 dpi 는 매체 문맥 하나에서 읽고 렌더러는 dpi 를 생성 인자로 받지 않는다 | Accepted | 2026-10-14 | 주 |
| [ADR-0278](Decisions/ADR-0278-화면dim은테마scrim에두단계농도를씌운정의하나와구멍뚫기그리기하나로둔다.md) | 화면 dim 은 테마 scrim 에 두 단계 농도를 씌운 정의 하나와 구멍 뚫기 그리기 하나로 두고, 이미지 자르기 모드는 source rect 밖을 2단계 · source rect 안 crop rect 밖을 1단계로 어둡게 한다 | Accepted | 2026-10-17 | 주 |
| [ADR-0302](Decisions/ADR-0302-묶음이동미리보기는grab시점기하를한번기록하고레이어이동으로옮기며비용은같은문서단일element끌기대비로판정한다.md) | 묶음 이동 미리보기는 grab 시점 기하를 한 번 기록하고 레이어 이동으로 옮기며, 비용은 같은 문서 단일 element 끌기 대비로 판정한다 | Accepted · 부분 대체 → [ADR-0307](Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md) | 2026-10-21 | 주 |
| [ADR-0303](Decisions/ADR-0303-획강조글로우는기하산출때최대화면배율정밀도의면경로로펼쳐두고그리기는채우기만한다.md) | 획 강조 글로우는 기하 산출 때 최대 화면 배율 정밀도의 면 경로로 펼쳐 두고, 그리기는 채우기만 한다 | Accepted | 2026-10-21 | 주 |
| [ADR-0304](Decisions/ADR-0304-획강조글로우면경로는획원점기준좌표로펼쳐같은모양이면재사용하고위치는그릴때옮긴다.md) | 획 강조 글로우 면 경로는 획 원점 기준 좌표로 펼쳐 같은 모양이면 재사용하고, 위치는 그릴 때 옮긴다 | Accepted | 2026-10-21 | 주 |
| [ADR-0307](Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md) | 고른 획의 페이지 밖 몫은 묶음 선택 층이 같은 잉크로 그린다 | Accepted | 2026-10-21 | 주 |
| [ADR-0311](Decisions/ADR-0311-편집화면페이지chrome은그림자없이용지바로바깥화면1px테두리만그린다.md) | 편집 화면 페이지 chrome 은 그림자 없이 용지 바로 바깥의 화면 1 px 테두리만 그린다 | Accepted | 2026-10-24 | 주 |
| [ADR-0102](Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장.md) | 강제 1줄·1문자의 페이지 경계 가시성 | Accepted · 부분 대체 → [ADR-0265](Decisions/ADR-0265-적중게이트의텍스트extent는그페이지가시줄상자의합집합이다.md) | 2026-09-15 | 보조 |
| [ADR-0125](Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인.md) | 측정↔래스터 드리프트의 세그먼트 drawText 유지와 상한 봉인 | Accepted | 2026-09-21 | 보조 |
| [ADR-0216](Decisions/ADR-0216-획LOD의element별벡터형태.md) | 획 LOD의 element 별 벡터 형태 | Accepted | 2026-10-09 | 보조 |
| [ADR-0225](Decisions/ADR-0225-원본상주바이트예산은힙상한의16분의1.md) | 원본 상주 바이트 예산은 힙 상한의 1/16 | Accepted | 2026-10-10 | 보조 |
| [ADR-0232](Decisions/ADR-0232-상주계획은지연계획과저장소세대로검증하는페이지기억을쓴다.md) | 상주 계획은 지연 계획과 저장소 세대로 검증하는 페이지 기억을 쓴다 | Accepted | 2026-10-11 | 보조 |
| [ADR-0262](Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md) | 렌더 스택 조립은 Rendering 모듈의 조립 함수 하나가 맡고 매체 차이는 이미지 비트맵 캐시 인자로만 표현한다 | Accepted | 2026-10-16 | 보조 |
| [ADR-0264](Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다.md) | 줄 가로 배치는 도메인 단일 산식이 정하고 렌더와 레이아웃 질의가 같은 값을 소비한다 | Accepted | 2026-10-16 | 보조 |
| [ADR-0266](Decisions/ADR-0266-줄간격으로늘어난공간은글자위에두고caret은글자높이선택은줄박스를쓴다.md) | 줄 간격으로 늘어난 공간은 글자 위에 두고 caret 은 글자 높이, 선택은 줄 박스를 쓴다 | Accepted | 2026-10-16 | 보조 |
| [ADR-0277](Decisions/ADR-0277-이미지crop은source분율공간의평행사변형으로표현하고형식을40으로올리며committed렌더를한경로로둔다.md) | 이미지 crop 은 source 분율 공간의 평행사변형으로 표현하고 .dnote 형식을 4.0 으로 올리며, committed 렌더를 clip 과 행렬의 한 경로로 둔다 | Accepted | 2026-10-17 | 보조 |
| [ADR-0284](Decisions/ADR-0284-수식소스가정한색은그색으로그리고색을정하지않은부분만글자색을따른다.md) | 수식 소스가 정한 색은 그 색으로 그리고 색을 정하지 않은 부분만 글자 색을 따른다 | Accepted | 2026-10-18 | 보조 |
| [ADR-0308](Decisions/ADR-0308-element조작이페이지벽에막히면막힌변의접촉구간을파랑네온으로잠깐밝힌다.md) | element 조작이 페이지 벽에 막히면 막힌 변의 접촉 구간을 파랑 네온으로 잠깐 밝힌다 | Accepted | 2026-10-21 | 보조 |
| [ADR-0314](Decisions/ADR-0314-렌더회귀의호스트화소비교와무허용오차.md) | 렌더 회귀는 호스트에서 기준 그림과 화소 단위로 비교하고 허용 오차를 두지 않는다 | Accepted | 2026-12-23 | 보조 |
| [ADR-0318](Decisions/ADR-0318-Compose를쓰지않는모듈의불변클래스는목록으로알린다.md) | Compose 를 쓰지 않는 모듈의 불변 클래스는 목록으로 알린다 | Accepted | 2026-12-24 | 보조 |

### 문서 체계

14건 (주 13 · 보조 1)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0015](Decisions/ADR-0015-3층문서위계채택HLD폐기.md) | 3층 문서 위계 채택 + HLD 폐기 (2층 명칭 "Spec" 유지) | Accepted | 2026-08-09 | 주 |
| [ADR-0016](Decisions/ADR-0016-설계문서무버전단일파일체제.md) | 설계 문서의 무버전 단일 파일 + git 이력 체제 (버전 파일 편집 금지 조항 파기) | Accepted · 부분 대체 → [ADR-0060](Decisions/ADR-0060-코드KDoc의Spec인용무버전화.md) | 2026-08-09 | 주 |
| [ADR-0017](Decisions/ADR-0017-신설문서군버전계보미도입.md) | 신설 문서군(Overview · 인덱스 · ADR)에 버전 계보를 도입하지 않음 | Accepted | 2026-08-09 | 주 |
| [ADR-0018](Decisions/ADR-0018-결정근거의소유자는ADR.md) | 결정 근거(rationale)의 소유자는 ADR | Accepted | 2026-08-09 | 주 |
| [ADR-0060](Decisions/ADR-0060-코드KDoc의Spec인용무버전화.md) | 코드 KDoc 의 Spec 인용 무버전화 (ADR-0016 Decision Outcome 3항 코드 KDoc 부분 대체) | Accepted · 부분 대체 → [ADR-0065](Decisions/ADR-0065-세대표지와Spec버전자칭식별자무버전화.md) | 2026-09-02 | 주 |
| [ADR-0065](Decisions/ADR-0065-세대표지와Spec버전자칭식별자무버전화.md) | 제품·모델 세대 표지와 Spec 버전 자칭 식별자의 무버전화 | Accepted | 2026-09-02 | 주 |
| [ADR-0148](Decisions/ADR-0148-UI조립Spec단일2부구성과화면행동계약의기능Spec귀속.md) | UI 조립 Spec 의 단일 2부 구성과 화면 행동 계약의 기능 Spec 귀속 | Accepted | 2026-09-25 | 주 |
| [ADR-0149](Decisions/ADR-0149-제스처판정규칙의제스처Spec소유와어댑터상주판정공시.md) | 제스처 판정 규칙의 제스처 Spec 소유와 어댑터 상주 판정 공시 | Accepted | 2026-09-25 | 주 |
| [ADR-0158](Decisions/ADR-0158-element종류추가절차지식의가이드소유와유지트리거.md) | element 종류 추가 절차 지식의 How-to 가이드 소유와 유지 트리거 | Accepted | 2026-09-27 | 주 |
| [ADR-0181](Decisions/ADR-0181-ADR원장주제축조회모델.md) | ADR 원장의 주제 축 조회 모델 | Accepted | 2026-10-03 | 주 |
| [ADR-0182](Decisions/ADR-0182-ADR본문수정가능범위.md) | ADR 본문 수정 가능 범위 | Accepted · 부분 대체 → [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | 2026-10-03 | 주 |
| [ADR-0198](Decisions/ADR-0198-Worklog비공개저장소이전과문서트리평탄화.md) | Worklog 의 비공개 설정 저장소 이전과 문서 트리 평탄화 | Accepted | 2026-10-06 | 주 |
| [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | ADR 원장은 프로젝트 결정만 기록한다 | Accepted | 2026-10-07 | 주 |
| [ADR-0183](Decisions/ADR-0183-단일코드저장소통합과Wiki단방향미러.md) | 단일 코드 저장소 통합 | Accepted · 부분 대체 → [ADR-0198](Decisions/ADR-0198-Worklog비공개저장소이전과문서트리평탄화.md) · [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | 2026-10-03 | 보조 |

### 테스트 체계

20건 (주 15 · 보조 5)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0051](Decisions/ADR-0051-테스트가요구하는프로덕션seam허용원칙.md) | 테스트가 요구하는 프로덕션 seam 의 허용 원칙 (존재를 재는 소스 게이트는 실행 의미에 눈이 멀다) | Accepted | 2026-08-31 | 주 |
| [ADR-0144](Decisions/ADR-0144-단위테스트클래스당JVM격리와외부워치독hang상한.md) | 단위 테스트 클래스당 JVM 격리와 외부 워치독 hang 상한 | Superseded → [ADR-0313](Decisions/ADR-0313-단위테스트JVM재사용과원인테스트검사.md) | 2026-09-24 | 주 |
| [ADR-0159](Decisions/ADR-0159-테스트규범정본의Wiki테스트전략문서소유와에이전트문서의한줄규칙링크.md) | 테스트 규범의 정본은 Wiki 테스트 전략 문서 | Accepted · 부분 대체 → [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | 2026-09-29 | 주 |
| [ADR-0160](Decisions/ADR-0160-라인커버리지의비게이트측정과이슈종결단계측정시점.md) | 라인 커버리지는 게이트가 아니다 | Accepted · 부분 대체 → ADR-0185 · [ADR-0186](Decisions/ADR-0186-라인커버리지정기측정폐지와계측범위한정.md) · [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | 2026-09-29 | 주 |
| [ADR-0161](Decisions/ADR-0161-라인커버리지의수치목표미설정.md) | 라인 커버리지에 수치 목표를 두지 않는다 | Accepted | 2026-09-29 | 주 |
| [ADR-0176](Decisions/ADR-0176-chrome디자인정합수단에서HTML디자인프리뷰채널폐지.md) | chrome 디자인 정합 수단에서 HTML 디자인 프리뷰 채널 폐지 | Accepted | 2026-10-01 | 주 |
| [ADR-0180](Decisions/ADR-0180-조합구간Replace축실InputConnection오라클의Robolectric단독배치.md) | 조합 구간 Replace 축 실 InputConnection 오라클의 Robolectric 단독 배치 | Accepted | 2026-10-02 | 주 |
| [ADR-0186](Decisions/ADR-0186-라인커버리지정기측정폐지와계측범위한정.md) | 라인 커버리지는 정기 측정하지 않는다 | Accepted · 부분 대체 → [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | 2026-10-04 | 주 |
| [ADR-0205](Decisions/ADR-0205-단위테스트JVM의빌드설정toolchain고정과property교차실행.md) | 단위 테스트 JVM 은 빌드 설정의 Java toolchain 으로 고정하고 property 로 한 실행만 다른 JDK 로 돌린다 | Accepted | 2026-10-07 | 주 |
| [ADR-0206](Decisions/ADR-0206-Robolectric하네스SDK의전역설정단일정본과사유동반개별고정.md) | Robolectric 하네스 SDK 는 전역 설정 하나가 정본이고 개별 고정은 사유를 단 허용 목록만 둔다 | Accepted | 2026-10-07 | 주 |
| [ADR-0313](Decisions/ADR-0313-단위테스트JVM재사용과원인테스트검사.md) | 단위 테스트 JVM 을 재사용하고 새는 상태는 원인 테스트에서 검사로 잡는다 | Accepted | 2026-12-23 | 주 |
| [ADR-0314](Decisions/ADR-0314-렌더회귀의호스트화소비교와무허용오차.md) | 렌더 회귀는 호스트에서 기준 그림과 화소 단위로 비교하고 허용 오차를 두지 않는다 | Accepted | 2026-12-23 | 주 |
| [ADR-0317](Decisions/ADR-0317-공용테스트도구는타입의모듈에두고저장소전체소스검사는전용모듈에둔다.md) | 공용 테스트 도구는 타입의 모듈에 두고 저장소 전체 소스 검사는 전용 모듈에 둔다 | Accepted · 부분 대체 → [ADR-0320](Decisions/ADR-0320-새Android모듈은AGP내장Kotlin으로컴파일하고테스트환경도구는전용모듈에둔다.md) · [ADR-0322](Decisions/ADR-0322-구조규칙은컴파일된클래스와import로검사하고위반은예외목록으로줄여간다.md) | 2026-12-24 | 주 |
| [ADR-0320](Decisions/ADR-0320-새Android모듈은AGP내장Kotlin으로컴파일하고테스트환경도구는전용모듈에둔다.md) | 새 Android 모듈은 AGP 내장 Kotlin 으로 컴파일하고 테스트 환경 도구는 전용 모듈에 둔다 | Accepted | 2026-12-27 | 주 |
| [ADR-0322](Decisions/ADR-0322-구조규칙은컴파일된클래스와import로검사하고위반은예외목록으로줄여간다.md) | 구조 규칙은 컴파일된 클래스와 import 로 검사하고 위반은 예외 목록으로 줄여 간다 | Accepted | 2026-12-28 | 주 |
| [ADR-0194](Decisions/ADR-0194-composition범위코루틴결과의메인스레드반영규약.md) | composition 범위 코루틴 결과의 메인 스레드 반영 규약 | Accepted | 2026-10-06 | 보조 |
| [ADR-0235](Decisions/ADR-0235-프레임시간측정은Macrobenchmark와비디버그profileable측정빌드로한다.md) | 프레임 시간 측정은 Jetpack Macrobenchmark 와 비디버그 · profileable 측정 빌드로 한다 | Accepted | 2026-10-11 | 보조 |
| [ADR-0237](Decisions/ADR-0237-프레임측정은게이트가아니고기준선과성능이슈AC와요청시에만잰다.md) | 프레임 측정은 게이트가 아니다 | Accepted | 2026-10-11 | 보조 |
| [ADR-0252](Decisions/ADR-0252-메모리측정은dumpsysmeminfo와반복전후힙덤프의호스트비교로한다.md) | 메모리 측정은 adb 의 dumpsys meminfo(GC 직후)와 반복 전후 힙 덤프의 호스트 비교로 한다 | Accepted | 2026-10-14 | 보조 |
| [ADR-0257](Decisions/ADR-0257-편집화면뷰포트writer는중재기하나가코드에적힌순서로처리한다.md) | 편집 화면 뷰포트 writer 는 중재기 하나가 코드에 적힌 순서로 처리한다 | Accepted | 2026-10-15 | 보조 |

### 성능 측정

8건 (주 5 · 보조 3)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0235](Decisions/ADR-0235-프레임시간측정은Macrobenchmark와비디버그profileable측정빌드로한다.md) | 프레임 시간 측정은 Jetpack Macrobenchmark 와 비디버그 · profileable 측정 빌드로 한다 | Accepted | 2026-10-11 | 주 |
| [ADR-0236](Decisions/ADR-0236-120Hz목표판정은시나리오별frameOverrunMsP95와측정중120Hz유지다.md) | 120Hz 목표의 판정은 시나리오별 frameOverrunMs P95 ≤ 0 이고, 측정 중 화면 주기 120Hz 유지가 전제다 | Accepted | 2026-10-11 | 주 |
| [ADR-0237](Decisions/ADR-0237-프레임측정은게이트가아니고기준선과성능이슈AC와요청시에만잰다.md) | 프레임 측정은 게이트가 아니다 | Accepted | 2026-10-11 | 주 |
| [ADR-0251](Decisions/ADR-0251-메모리품질목표의지표는Library유휴대비증분PSS이고수치는기준선뒤에정한다.md) | 메모리 품질 목표의 지표는 같은 회차 Library 유휴 대비 증분 PSS 다 | Accepted | 2026-10-14 | 주 |
| [ADR-0252](Decisions/ADR-0252-메모리측정은dumpsysmeminfo와반복전후힙덤프의호스트비교로한다.md) | 메모리 측정은 adb 의 dumpsys meminfo(GC 직후)와 반복 전후 힙 덤프의 호스트 비교로 한다 | Accepted | 2026-10-14 | 주 |
| [ADR-0302](Decisions/ADR-0302-묶음이동미리보기는grab시점기하를한번기록하고레이어이동으로옮기며비용은같은문서단일element끌기대비로판정한다.md) | 묶음 이동 미리보기는 grab 시점 기하를 한 번 기록하고 레이어 이동으로 옮기며, 비용은 같은 문서 단일 element 끌기 대비로 판정한다 | Accepted · 부분 대체 → [ADR-0307](Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md) | 2026-10-21 | 보조 |
| [ADR-0303](Decisions/ADR-0303-획강조글로우는기하산출때최대화면배율정밀도의면경로로펼쳐두고그리기는채우기만한다.md) | 획 강조 글로우는 기하 산출 때 최대 화면 배율 정밀도의 면 경로로 펼쳐 두고, 그리기는 채우기만 한다 | Accepted | 2026-10-21 | 보조 |
| [ADR-0304](Decisions/ADR-0304-획강조글로우면경로는획원점기준좌표로펼쳐같은모양이면재사용하고위치는그릴때옮긴다.md) | 획 강조 글로우 면 경로는 획 원점 기준 좌표로 펼쳐 같은 모양이면 재사용하고, 위치는 그릴 때 옮긴다 | Accepted | 2026-10-21 | 보조 |

### 저장소 구성

3건 (주 1 · 보조 2)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0183](Decisions/ADR-0183-단일코드저장소통합과Wiki단방향미러.md) | 단일 코드 저장소 통합 | Accepted · 부분 대체 → [ADR-0198](Decisions/ADR-0198-Worklog비공개저장소이전과문서트리평탄화.md) · [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | 2026-10-03 | 주 |
| [ADR-0186](Decisions/ADR-0186-라인커버리지정기측정폐지와계측범위한정.md) | 라인 커버리지는 정기 측정하지 않는다 | Accepted · 부분 대체 → [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | 2026-10-04 | 보조 |
| [ADR-0198](Decisions/ADR-0198-Worklog비공개저장소이전과문서트리평탄화.md) | Worklog 의 비공개 설정 저장소 이전과 문서 트리 평탄화 | Accepted | 2026-10-06 | 보조 |
<!-- ADR-LEDGER TOPICS END -->

## 원장

`상태` 칸이 `Accepted` 로 시작하는 행이 현재 유효한 결정 집합이다. 번호 · 제목 · 상태 · 결정일 칸은 ADR 파일에서 생성하고, 주제 · 등재 사유 칸은 이 표가 정본이다.

| 번호 | 제목 | 상태 | 결정일 | 주제 | 등재 사유 |
|---|---|---|---|---|---|
| [ADR-0001](Decisions/ADR-0001-클린아키텍처MVVM채택.md) | 클린 아키텍처 + MVVM 채택 | Accepted · 부분 대체 → [ADR-0316](Decisions/ADR-0316-최상위를Gradle모듈로나누고계층은모듈안에둔다.md) · [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 2025-10-07 | 아키텍처 · 기반 기술 | 소급 — 모듈 횡단 규약 + 되돌리기 최고가 |
| [ADR-0002](Decisions/ADR-0002-JetpackCompose전면전환.md) | Jetpack Compose 전면 전환 | Accepted | 2025-11-05 | 아키텍처 · 기반 기술 | 소급 — 대안 명기(Android View 유지) + 되돌리기 비쌈 |
| [ADR-0003](Decisions/ADR-0003-KotlinxSerialization채택.md) | Kotlinx Serialization 채택 (Gson 폐기) | Accepted | 2025-10-14 | 아키텍처 · 기반 기술, 문서 파일 · Library | 소급 — 역전 이력(Gson 채택 → 7일 뒤 전환) + `.dnote` 호환에 결착 |
| [ADR-0004](Decisions/ADR-0004-dnote자체포맷채택.md) | 자체 `.dnote` 포맷 채택 (.docx 호환 폐기) | Accepted · 부분 대체 → [ADR-0312](Decisions/ADR-0312-제품이름Typen과패키지파일형식식별자변경.md) | 2026-04-26 | 문서 파일 · Library, 아키텍처 · 기반 기술 | 소급 — 역전 이력(.docx 유지 권고 → 26분 뒤 .dnote) + 되돌리기 최고가 |
| [ADR-0005](Decisions/ADR-0005-자체벡터브러시엔진채택.md) | 자체 벡터 브러시 엔진 채택 (Android Ink API 폐기) | Accepted | 2025-11-25 | 손글씨 · 그리기, 아키텍처 · 기반 기술 | 소급 — 역전 이력(채택 다음 날 폐기 결정) + 시각 일관성 품질 목표 직결 |
| [ADR-0006](Decisions/ADR-0006-SAF앱전용내부저장소.md) | SAF 기반 외부 I/O + 앱 전용 내부 저장소 | Accepted | 2026-04-29 | 문서 파일 · Library, 아키텍처 · 기반 기술 | 소급 — 저장 경계는 되돌리기 비쌈(기존 문서 마이그레이션 유발) |
| [ADR-0007](Decisions/ADR-0007-앱내장폰트채택.md) | 앱 내장 폰트 + FontFamily enum 채택 | Accepted | 2026-04-29 | 텍스트 레이아웃 · 측정, 아키텍처 · 기반 기술 | 소급 — 시각 일관성 품질 목표 직결, APK 약 25MB 비용 확정 |
| [ADR-0008](Decisions/ADR-0008-KoinDI채택.md) | Koin DI 채택 | Accepted | 2025-11-19 | 아키텍처 · 기반 기술 | 소급 — 대안 명기(Hilt) + 배선 전면 교체 비용 |
| [ADR-0009](Decisions/ADR-0009-EMU정수좌표단위채택.md) | EMU 정수 좌표 단위 채택 (ISO/IEC 29500) | Accepted | 2025-10-07 | 좌표 · 단위 | 소급 — 전 모듈 횡단 규약 |
| [ADR-0010](Decisions/ADR-0010-element좌표owner페이지로컬EMU.md) | element geometry = owner page-local 절대 EMU | Accepted | 2026-07-07 | 좌표 · 단위, 도형 · 이미지 조작 | 소급 — 2회 역전(대안이 실제 채택됐다 되돌려짐) |
| [ADR-0011](Decisions/ADR-0011-가역Viewport변환계약.md) | 가역 Viewport 변환 계약 (keystone ①) | Accepted | 2026-05-31 | 뷰포트 · 화면 배치, 아키텍처 · 기반 기술 | 소급 — 모듈 횡단 keystone 계약 |
| [ADR-0012](Decisions/ADR-0012-명령dispatchSSoT.md) | 명령 dispatch SSoT (keystone ②) | Accepted | 2026-05-31 | 아키텍처 · 기반 기술 | 소급 — 모듈 횡단 keystone 계약 |
| [ADR-0013](Decisions/ADR-0013-ViewportCenterPivot채택.md) | Viewport center-pivot 채택 (origin=0 봉인 폐기) | Accepted | 2026-06-04 | 뷰포트 · 화면 배치 | 소급 — 역전 + 실제 오답 권고 사례 보유(재발 방지 실익 최대) |
| [ADR-0014](Decisions/ADR-0014-제스처엔진presentation귀속.md) | 제스처 엔진 presentation 귀속 (판정 / 라우팅 / 실행 3단 분리) | Accepted | 2026-06-01 | 입력 제스처 공통, 아키텍처 · 기반 기술 | 소급 — 대안 명기(InputMode 도메인화) + 무문서 모듈 결정 선등재 |
| [ADR-0015](Decisions/ADR-0015-3층문서위계채택HLD폐기.md) | 3층 문서 위계 채택 + HLD 폐기 (2층 명칭 "Spec" 유지) | Accepted | 2026-08-09 | 문서 체계 | 대안 2 + 문서군 전체 재편 (D1 흡수) |
| [ADR-0016](Decisions/ADR-0016-설계문서무버전단일파일체제.md) | 설계 문서의 무버전 단일 파일 + git 이력 체제 (버전 파일 편집 금지 조항 파기) | Accepted · 부분 대체 → [ADR-0060](Decisions/ADR-0060-코드KDoc의Spec인용무버전화.md) | 2026-08-09 | 문서 체계 | 대안 3 + 워크스페이스 규약 파기 (전 위계 횡단) |
| [ADR-0017](Decisions/ADR-0017-신설문서군버전계보미도입.md) | 신설 문서군(Overview · 인덱스 · ADR)에 버전 계보를 도입하지 않음 | Accepted | 2026-08-09 | 문서 체계 | 대안 2 + 신설 문서군 전체의 관리 방식 규정 |
| [ADR-0018](Decisions/ADR-0018-결정근거의소유자는ADR.md) | 결정 근거(rationale)의 소유자는 ADR | Accepted | 2026-08-09 | 문서 체계 | 대안 3 + 2층 템플릿 필수 절 구성을 좌우 |
| [ADR-0019](Decisions/ADR-0019-프리셋의도채널의Presentation귀속.md) | 프리셋 의도 채널의 Presentation 귀속 (도메인 preset 필드 비영속) | Accepted | 2026-08-02 | 페이지 설정 | 소급 — 실질 대안 3개 + 되돌리기 비쌈(v2 최소 시그니처·.dnote 스키마) + 역전 오판이 실제 버그(DOCUNOTE-219)로 발현 |
| [ADR-0020](Decisions/ADR-0020-색상스와치접근성계약.md) | 색상 스와치의 접근성 계약 (48dp 터치 슬롯 · 슬롯/시각 분리 · 비색 신호 · 이름 노출) | Accepted · 부분 대체 → [ADR-0151](Decisions/ADR-0151-최근사용색행의좁은터치슬롯과팝업폭고정.md) | 2026-08-10 | 색상 팔레트 | 실질 대안 3개 + 모듈 횡단 규약(색 표면 전종) + Docs 에 접근성 주제 SSoT 부재 |
| [ADR-0021](Decisions/ADR-0021-색상선택표면하이브리드형식.md) | 색상 선택 표면의 하이브리드 형식 (인라인 프리셋 + 팝업 전체 팔레트 + 임의 색 허용) | Accepted · 부분 대체 → [ADR-0109](Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) | 2026-08-10 | 색상 팔레트 | 실질 대안 3개(형식) + 되돌리기 비쌈(6표면·회귀 가드·미러 자산 동시 이동) + 6개월 뒤 이유를 묻게 될 UX 구조 결정 |
| [ADR-0022](Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화.md) | Editor 기본 focus 재획득의 편집형 양보 조건화 | Accepted · 부분 대체 → [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) · [ADR-0289](Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 2026-08-11 | focus · 편집형 필드 | 실질 대안 3개(조건화 / 별도 window 분리 / focus 경계 재편) + 인코딩 축 2개 + 모듈 횡단 규약(focus 소유·키 라우팅 전제) + 선행 소유자 결정(DOCUNOTE-208, 원장 미등재)의 부분 조정 추적성 |
| [ADR-0023](Decisions/ADR-0023-오버플로cover불변식합집합모델확정.md) | 오버플로 페이지 cover 불변식의 합집합 모델 확정 | Accepted | 2026-08-14 | 페이지 구조 · 오버플로 | 실질 대안 3개(검증기 정합화 / 표시 경계 모델 승격 / 자동 생성 개조) + 모듈 횡단 규약(5개 게이트가 공유하는 cover 모델) + 되돌리기 비쌈(wire·렌더 파이프라인 파급) + 오구현이 실제 데이터 유실로 발현 |
| [ADR-0024](Decisions/ADR-0024-gesture경로document신선도의provider승격.md) | gesture 경로 document 신선도의 provider 승격 | Accepted · 부분 대체 → [ADR-0273](Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md) | 2026-08-14 | 입력 제스처 공통 | 실질 대안 3개(소비점 한정 유지 / 제스처 단위 스냅샷 / 전면 provider 승격) + 모듈 횡단 규약(제스처 계층 전체의 신선도 계약 + backing source 필수 조건) + 선행 미채택 판단(DOCUNOTE-213, 좌표 사상 한정)의 전제가 실증 결함으로 무너져 확대 재결정 |
| [ADR-0025](Decisions/ADR-0025-오버플로자식EphemeralPage식별자의reflow간안정성.md) | 오버플로 자식 EphemeralPage 식별자의 reflow 간 안정성 (순번 재사용) | Accepted | 2026-08-17 | 페이지 구조 · 오버플로 | 실질 대안 2개(도메인 안정화 / presentation 복합 키 흡수) + 모듈 횡단 규약(사이드바 채널·커서·점프 요청이 공유하는 식별자 어휘의 수명) + 되돌리기 비쌈(`.dnote` 저장본에 식별자 계열이 고착) + 폐기 예정 식별자 재사용 허용은 6개월 뒤 이유를 묻게 될 규정 |
| [ADR-0026](Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유.md) | viewport 경계 clip 의 Editor 합성층 소유 (캔버스 콘텐츠는 viewport rect 를 넘지 않는다) | Accepted | 2026-08-18 | 렌더링 층, 뷰포트 · 화면 배치 | 실질 대안 3개(Editor 합성층 소유 / Renderer 층 분배 / 호출부 주입) + 모듈 횡단 규약(렌더 경계·팝업 clamp 경계·viewport 크기 SSoT 가 공유하는 rect + hit-test 게이트 파급) + 6개월 뒤 이유를 묻게 될 결정("자연 clip" 오인 전제로 동일 지식이 이미 한 번 소실된 전례) |
| [ADR-0027](Decisions/ADR-0027-caret점멸이산토글구동채택.md) | caret 점멸의 이산 토글 구동 채택 (연속 크로스페이드 폐기) | Accepted | 2026-08-18 | 렌더링 층, 커서 | 실질 대안 4개 + UX 정책(플랫폼 표준 점멸 회귀) + 유휴 성능 계약과 결착 — 6개월 뒤 이유를 묻게 될 결정 |
| [ADR-0028](Decisions/ADR-0028-caret무효화격리철회및소비측단독격리.md) | caret 무효화 격리 철회 | Accepted | 2026-08-18 | 렌더링 층, 커서 | 실질 대안 3개(격리 철회 / 무효화 간선 신설 / 항상 마운트) + 모듈 횡단 규약(격리 layer 배치 원칙 자체 — 이후 저빈도 토글 표면 전반에 적용) + 되돌리기 비쌈(재부여가 곧 표시 고착 회귀의 재도입) + "왜 caret 만 격리가 없는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0029](Decisions/ADR-0029-격상실패표면화및관측성정책.md) | 격상 실패의 사용자 표면화와 관측성 (Snackbar + invariantId 채록, 재시도 미도입) | Accepted | 2026-08-19 | 페이지 구조 · 오버플로 | 실질 대안 3개(표면화+채록 / 채록만 / 재시도 제공) + 모듈 횡단 규약(Layout 이 Editor 로 위임한 실패 표면화 정책의 최초 정의 — 이후 실패 outcome 전반의 표시·채록 기준) + "왜 재시도가 없는가 / 왜 무음이 아닌가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0030](Decisions/ADR-0030-격상산출물의배치와읽기순서보존계약.md) | 격상 산출물의 배치·읽기 순서 보존 계약 (split 동형 동반 이관) | Accepted | 2026-08-20 | 페이지 구조 · 오버플로 | 실질 대안 3개(동반 이관 / 배치 불변식 재정의 / 표시 순서 분리) + 모듈 횡단 규약(시각 페이지 순서의 유일 권위를 화면·PDF·썸네일·페이지 번호가 공유하며, 격상이 그 순서를 보존한다는 계약) + 되돌리기 비쌈(Spec·불변식 서술·가드 동반 이동) + 종전 배치가 Spec 에 계약으로 명문화돼 있던 만큼 "왜 뒤집었는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0031](Decisions/ADR-0031-커서식별자계약과소비시점재해석.md) | 커서 식별자 계약 | Accepted | 2026-08-26 | 커서 | 실질 대안 3개(소비 시점 재해석 / fail-soft 강등만 / 원천 전량 재배치) + 모듈 횡단 규약(editor·layout·application 을 가로지르는 식별자 권위/파생 구분과 소비자 작성 규칙) + FATAL 크래시의 근본 구조라 "왜 pageId 를 믿지 않는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0032](Decisions/ADR-0032-페이지삭제의파괴적명령화와자식승계의미론.md) | 페이지 삭제의 파괴적 명령화와 자식 승계 의미론 | Accepted · 부분 대체 → [ADR-0035](Decisions/ADR-0035-페이지분할병합기능제외.md) | 2026-08-26 | 페이지 명령, 페이지 구조 · 오버플로 | 실질 대안 3개(파괴적 삭제 명령 신설 / 합치기 결선만 / 백스페이스 의미론 확장) + 모듈 횡단 규약(명령 표면·격상·되돌리기·사용자 표면이 공유하는 페이지 소멸 계약) + 조사 단계 권고(합치기 결선만)의 역전 + "왜 백스페이스로는 안 지워지나 · 왜 파괴적인데 자식은 승계되나 · 왜 마지막 페이지는 못 지우나" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0033](Decisions/ADR-0033-분할overlay분배의분할선과좌표계규약.md) | 분할 overlay 분배의 분할선과 좌표계 규약 | Superseded → [ADR-0035](Decisions/ADR-0035-페이지분할병합기능제외.md) | 2026-08-26 | 페이지 구조 · 오버플로, 좌표 · 단위 | 실질 대안 3개(엔진 본문 내 처리 / 시그니처 확장 / Editor 가 anchor 상시 전달) + 모듈 횡단 규약(editor 의 인코딩과 layout 의 국면 판별이 하나의 프로토콜을 공유하며, 시그니처가 불변이라 컴파일러가 위반을 잡지 못한다) + 되돌리기 비쌈(분할선 리터럴을 봉인한 기존 가드 다수의 의도적 재기준화를 동반) + "왜 캐럿 줄이 아니라 이관 문단의 top 인가 · 왜 문단 중간만 예외인가 · 왜 기존 봉인을 뒤집은 것이 회귀가 아닌가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0034](Decisions/ADR-0034-여백프리셋의도채널의owner전환재seed.md) | 여백 프리셋 의도 채널의 owner 페이지 전환 재-seed | Accepted · 부분 대체 → [ADR-0135](Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) · [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-08-27 | 페이지 설정 | 실질 대안 3개(전역 sticky 유지 / owner 전환 재-seed / PageId→MarginPreset 맵 페이지별 보존) + 기존 ADR 이 명문화한 재-seed 트리거의 확장이라는 모듈 횡단 UI 규약 + 구현 불변 2건(전환으로만 발화 · 직전 owner 도 복원 대상)을 컴파일러가 잡지 못해 위반 시 DOCUNOTE-219 결함이 재발 + "왜 페이지를 옮기면 명시 선택이 리셋되는가" 는 6개월 뒤 되묻게 될 질문 |
| [ADR-0035](Decisions/ADR-0035-페이지분할병합기능제외.md) | 페이지 분할·병합 기능 제외 | Accepted | 2026-08-27 | 페이지 구조 · 오버플로, 페이지 명령 | 실질 대안 3개(제외 / 존치·수리 / 분할만 동작 재정의) + 하루 전 확정(ADR-0032 의 합치기 병존 조항)의 역전 + 되돌리기 비싼 제품 범위 결정(기능 제거는 사용자 멘탈 모델·명세·테스트 전반을 되돌려야 함) + "왜 이 노트 앱에는 페이지 나누기·합치기가 없는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0036](Decisions/ADR-0036-페이지표시슬라이스단일생산자계약.md) | 페이지 표시 슬라이스 단일 생산자 계약 | Accepted | 2026-08-27 | 페이지 구조 · 오버플로, 텍스트 레이아웃 · 측정 | 실질 대안 2개(슬라이스 질의 신설 / 잘린 lineLayout 반환) + 소비 범위 하위선택 2개(렌더만 / hit-test·캐럿까지) + 모듈 횡단 규약(렌더·hit-test·캐럿이 하나의 표시 슬라이스 생산자를 공유하고 렌더러는 좌표 산식을 재유도하지 않는다) + 되돌리기 비쌈(두 모듈 공개 인터페이스 동시 변경 + 텍스트 렌더 전면 재검) + "왜 렌더러가 문단을 통째로 그리지 않는가 · 왜 fit 산식이 하나뿐인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0037](Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md) | 커서에서 페이지 식별자 소거 | Accepted · 부분 대체 → [ADR-0106](Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화.md) · [ADR-0107](Decisions/ADR-0107-affinity정의역의페이지fit경계포함.md) · [ADR-0165](Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) | 2026-08-27 | 커서 | 실질 대안 3개(재해석 규약 유지·강화 / 원천 재배치 전량 / 필드 제거) + 하위선택 2축(overlay 대상의 nullable 대 sealed 이원화 · promote 분할 매핑의 좌측 id 보존 대 반환 표면 노출) + 모듈 횡단 규약(editor·layout·application·presentation 이 공유하는 커서 형과 overlay 귀속 권위) + 되돌리기 비쌈(도메인 자료형·명령 계약·엔진 반환 표면 동시 개정 + 커서 조립 지점 전량 이동) + 선행 ADR-0031 이 스스로 남긴 잔여 위험의 종결이라 "왜 커서에 페이지가 없는가 · 왜 이미지만 대상 산출이 다른가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0038](Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) | 표시 경계의 자기정합 | Accepted | 2026-08-28 | 텍스트 레이아웃 · 측정, 페이지 구조 · 오버플로 | 실질 대안 3개(채택+스냅 병행 / 채택 단독 / 스냅 단독) + 하위선택 2개(진입점 각자 채택 대 스택 팩토리 반환) + 모듈 횡단 규약(화면·PDF·썸네일·로드가 공유하는 "렌더 대상 = 소비 엔진 자신의 layout 산출" 규칙과 저장 경계의 파생 힌트 강등) + 되돌리기 비쌈(매체 페이지 분할 정책 변경 — 내보낸 쪽수가 편집기와 달라질 수 있음) + **ADR-0036 전제 보완** (Decision Outcome 2 의 "같은 생산자 → 구조적 정합" 과 Consequences 의 "세 매체 동시 정합" 이 반증됐고, 0036 은 append-only 이므로 그 정정을 본 ADR 이 소유한다 — 0036 만 읽는 독자를 위한 역참조 동선) + "왜 매체가 저장된 경계를 믿지 않는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0039](Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리.md) | 레이아웃 측정 정준 DPI 의 별도 이슈 분리 (기기·매체 무관 줄바꿈 결정론의 이연) | Superseded → [ADR-0123](Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) | 2026-08-28 | 텍스트 레이아웃 · 측정 | 실질 대안 3개(별도 이슈 분리 / 본 이슈 포함 / 영구 수용) + 제품 목표(멀티 디바이스 시각 일관성)의 텍스트 축 처분을 확정 + 미채택 결정이라 코드에 흔적이 남지 않아 이 원장 행이 유일한 재개봉 지점 + "왜 PDF 쪽수가 편집기와 다른가 · 왜 기기마다 줄바꿈이 다른가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0040](Decisions/ADR-0040-Import필터하이브리드정책.md) | Import picker MIME 필터 하이브리드 정책 (allowlist 안내 + 사후 검증 필수 결합) | Accepted | 2026-08-30 | 문서 파일 · Library | 실질 대안 3개(allowlist 단독 / `*/*` 단독 / 하이브리드) + 조사 단계 권고(`*/*` 단독)의 역전 + 되돌리기 비싼 채널 정책(필터를 좁히면 사용자가 자기 파일을 다시 못 고르고, 넓히면 검증 없이는 조용한 실패가 열린다 — 앞선 축소가 정확히 이 결함을 낳았다) + 모듈 횡단 규약("선택 게이트는 안내이지 판정이 아니며 형식 판정 권위는 Data 사후 검증이 단독 소유" 를 SAF·ACTION_VIEW 두 진입 채널에 공통 부과) + "왜 picker 가 .dnote 아닌 파일까지 보여주는가 · 왜 vendor MIME 을 정해 놓고 그것만으로 거르지 않는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0041](Decisions/ADR-0041-빈문단문자서식carrier불변식.md) | 빈 문단 문자 서식 carrier Run 불변식 (엔진의 문단 생성·소거 경로 전량 승계) | Accepted | 2026-08-30 | 텍스트 편집 명령 | 실질 대안 4개(carrier Run 시드 / Application 의도 채널 재시드 / 입력 시점 lazy 조회 / Paragraph mark 서식 필드) + 선행 확정 2건의 부분 번복(빈 캐리어 Run 기각 · 멀티라인 전파 관측 — 둘 다 원장 미등재라 본 ADR 이 번복 근거를 소유) + 모듈 횡단 규약(엔진의 문단 생성·소거 경로 전량이 하나의 승계 산식과 정리 규칙을 공유하며, 툴바 표시·빈 줄 높이·저장본이 그 운반체를 원천으로 삼는다) + 되돌리기 비쌈(`.dnote` 저장본 형상이 바뀌어 시간이 갈수록 회수 비용이 오른다) + "왜 빈 문단에 빈 Run 이 들어 있는가 · 왜 기각됐던 방식을 다시 쓰는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0042](Decisions/ADR-0042-서식토글의도의Enter생존.md) | 서식 토글 의도(pendingFormat)의 Enter 생존 (문맥 이탈 해제는 유지) | Accepted | 2026-08-30 | 텍스트 편집 명령 | 실질 대안 3개(문서 서식만 승계 / 의도의 Enter 생존 / 명령 payload 주입) + 선행 확정 해제 정책의 부분 번복(원장 미등재 — Spec 계약 문면 개정 동반) + 기존 원장 규범과의 경계 확정(ADR-0034 가 기각한 "전역 sticky" 와 구별되는 선을 Enter 의 분류로 그으며, 그 선을 넘는 변경은 supersede 대상) + "왜 Enter 를 넘으면 방금 켠 굵게가 살아 있는데 캐럿을 옮기면 사라지는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0043](Decisions/ADR-0043-저장실패스냅샷보존의커버경계.md) | 저장 실패 스냅샷 보존의 커버 경계 (실패 트리거 전용 기록 · 킬/크래시 창 수용 · 미저장 성공은 관측만) | Accepted | 2026-08-30 | 저장 · 복구 | 실질 대안 3개(실패 트리거 전용 / 예방 스냅샷 병행 / 화면 정지 flush 완료 보장) + 미저장 성공 축 대안 2개(반환형 승격 / 예외 승격) + 제품 보장의 경계 확정("원인 불문" 이 어디까지인가 — 킬/크래시 창과 삭제 문서 편집분을 명시 비보존으로 수용) + 저장 포트 공개 반환형 변경이라 되돌리기 비쌈 + "왜 앱이 죽으면 못 살리나 · 왜 삭제한 문서의 편집분은 안 남나" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0044](Decisions/ADR-0044-복구전용검증우회read표면격리.md) | 복구 전용 검증 우회 read 표면의 신설과 단일 지점 격리 | Accepted | 2026-08-30 | 저장 · 복구 | 실질 대안 2개(복구 전용 우회 표면 신설 / 사이드카에도 동일 검증 게이트) + 모듈 횡단 규약(직렬화기의 "저장된 것은 열린다" 대칭에 예외를 내고, 그 예외의 호출 지점 집합을 구조 게이트로 봉인) + 되돌리기 비쌈(표준 역직렬화가 공유 구현 위에 재조립됨) + "왜 검증을 건너뛰는 읽기 경로가 존재하는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0045](Decisions/ADR-0045-복구실행의편집세션주입의미론.md) | 복구 실행의 편집 세션 주입 의미론 (clean 마킹 우회 · 제시 전 세대 대조 전제) | Accepted | 2026-08-30 | 저장 · 복구 | 실질 대안 2개(편집 세션 주입 / 병치 복구 — 본 파일 즉시 덮어쓰기는 채택 불가로 배제) + 모듈 횡단 규약(주입 진입로의 clean 마킹 계약과 제시 전 세대 대조가 editor·application·data 를 가로지름) + 오구현이 곧 복구본 재유실 또는 역전 유실이라 컴파일러가 잡지 못하는 불변식 2건 보유 + "왜 복구본은 저장된 상태로 표시하지 않는가 · 왜 낡은 스냅샷을 버리는가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0046](Decisions/ADR-0046-복구스냅샷수명정책.md) | 복구 스냅샷의 수명 정책 (보존 기한 없음 · 항목당 1세대 · 진입 전 필수 선택) | Accepted | 2026-08-30 | 저장 · 복구 | 실질 대안 3개(필수 선택 modal / 미선택 허용 non-modal / 보존 기한 만료) + UX 정책 확정(진입 마찰을 받아들여 미선택 소거 경로를 구조로 제거) + 수명 규칙이 이슈 목적과 직결(만료·무통보 소거는 자기부정) + "왜 자동 만료가 없나 · 왜 문서를 열자마자 선택을 강요하나" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0047](Decisions/ADR-0047-writeAtomic전역fsync내구성계약.md) | writeAtomic 전역 fsync | Accepted · 부분 대체 → [ADR-0190](Decisions/ADR-0190-원자쓰기의공간부족을실제쓰기실패로판별.md) | 2026-08-30 | 저장 · 복구 | 실질 대안 2개(rename-only 유지 / 전역 fsync) + 저장 경로 전역의 횡단 규약(본문·인덱스·마커·복사 4소비자 일괄, 기준점 이동) + 보장 범위의 한정 명문화(파일 내용 한정 · 디렉터리 비동기화) + 자동 검증 불가라 실기기가 1차 근거 + "왜 저장이 조금 느려졌나 · 어디까지 내구한가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0048](Decisions/ADR-0048-사용자개시1회수동저장액션도입.md) | 사용자 개시 1회 수동 저장 액션의 도입 (자동 재시도 루프는 여전히 미도입) | Accepted | 2026-08-30 | 저장 · 복구 | 실질 대안 2개(미도입 유지 / 사용자 개시 1회 수동 저장) + 기존 원장 규범과의 경계 확정(ADR-0029 의 재시도 기각을 "자동이냐 사용자 개시냐 · 실패가 결정론적이냐" 두 축으로 갈라 적용 범위를 좁힘 — supersede 아님) + ADR-0029 가 스스로 명시한 재검토 조건(결정론성 전제 파기)의 최초 발동 + "왜 저장 버튼은 없는데 실패 알림에는 저장 액션이 있나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0049](Decisions/ADR-0049-복구사이드카전용디렉토리와백업제외.md) | 복구 사이드카의 전용 디렉토리 배치와 백업 제외 (복구 스냅샷은 기기 간 이동하지 않는다) | Accepted | 2026-08-30 | 저장 · 복구 | 실질 대안 2개(전용 하위 디렉토리 / 형제 접미사) + 데이터 이동성 정책의 확정(복구 스냅샷은 백업·기기 전송 대상이 아니다 — 본 `.dnote` 는 종전대로 전량 백업) + 배치 형태가 백업 제외 표현 가능 여부를 결정하므로 되돌리기 비쌈 + 마커와 배치가 갈리는 이유를 이 결정만이 소유 + "왜 새 기기에는 복구 스냅샷이 없나 · 왜 마커와 배치가 다른가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0050](Decisions/ADR-0050-사용자개시저장의장수명scope실행계약.md) | 사용자 개시 저장의 장수명 scope 실행 계약 (사용자 의사가 확인된 저장은 시작되면 완주한다) | Accepted | 2026-08-31 | 저장 · 복구 | 실질 대안 3개(장수명 scope 위임 / 표출 정체성 key 투영 단독 / 수동 저장 위임 API 신설) + 모듈 횡단 실행 컨텍스트 규약(사용자 개시 저장과 화면 정지 flush 가 "시작되면 완주한다" 는 하나의 계약을 공유) + ADR-0048 의 실행 계약 보완(무엇을 제공하나 ↔ 어떤 수명에서 실행되나 — 본문 무수정·supersede 아님) + 수명 역전·예외 흡수·ANR 경합을 알면서 받아들인 비용이라 컴파일러가 지키지 못함 + "왜 수동 저장만 composition scope 밖에서 도는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0051](Decisions/ADR-0051-테스트가요구하는프로덕션seam허용원칙.md) | 테스트가 요구하는 프로덕션 seam 의 허용 원칙 (존재를 재는 소스 게이트는 실행 의미에 눈이 멀다) | Accepted | 2026-08-31 | 테스트 체계 | 실질 대안 2개(seam 추출 + 실행 오라클 / 강화 소스 게이트 한정) + 프로젝트 원칙 축(테스트 가능성이 프로덕션 구조 변경을 정당화하는가 — 조사 단계가 명시적으로 사용자 판단 축으로 올린 쟁점) + 소스 게이트 판별력 0 이 완료 오판·실기기 반려로 실증된 직후의 증거 등급 재정의 + private effect 의 실행 검증이 필요한 이후 지점의 선례 + "왜 테스트 때문에 프로덕션 파일이 늘었나 · 왜 소스 게이트로는 부족한가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0052](Decisions/ADR-0052-저장경로의취소면역구간.md) | 저장 경로의 취소 면역 구간 (성공 소거 사슬 · 실패 기록에서 확정 재전이까지) | Accepted | 2026-08-31 | 저장 · 복구 | 실질 대안 3개(면역 구간 지정 / 미해소 기록 + 재시도 훅 / 호출 컨텍스트만 수정) + 계층 횡단 처분(오케스트레이터의 저장 뒤처리와 저장소 계층의 동형 소거가 같은 취소 처분을 공유) + 컨트롤러 전역 `CancellationException` rethrow 정책의 **명시 예외** 신설 + 실패 알림 정책이 전적으로 의존하는 신설 불변식 I-8 과 그 예외 2 종(프로세스 강제 종료 / 저장소 자체 CE)의 소유처 + 축소형 대안 기각 근거(사이드카 기록을 구간 밖에 두면 I-8 붕괴)와 비용(정지 flush 의 메인 스레드 대기창 증가)을 알면서 받아들인 처분 + "왜 취소된 저장이 계속 쓰는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0053](Decisions/ADR-0053-표출정체성과억제해제정체성의분리계약.md) | 표출 정체성과 억제 해제 정체성의 분리 계약 (저장 실패 Snackbar) | Accepted · 부분 대체 → [ADR-0057](Decisions/ADR-0057-억제기준선의표출기간추적.md) | 2026-08-31 | 저장 · 복구 | 실질 대안 3개(seam 루프 내 재무장 / 표출 정체성 편입 / 재표출 미도입) + 판별자 축 대안 2개(편집 단위 version / 시도 단위 시각) + Application 층 상태 축 — 투영 순수 함수 — 표출 seam 3층이 분담하는 모듈 횡단 계약(투영 identity 의 소유를 정한 ADR 이 원장에 부재) + 억제·재표출 정책을 제어 흐름에서 값으로 들어올리는 구조 처분이라 되돌리기 비쌈 + "왜 dismiss 했는데 다시 뜨나 · 왜 같은 실패는 다시 안 뜨나" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0054](Decisions/ADR-0054-저장실패재시도표면의이중화AppBar팝업중개.md) | 저장 실패 재시도 표면의 이중화 | Accepted · 부분 대체 → [ADR-0189](Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md) | 2026-08-31 | 저장 · 복구 | ADR-0048 의 사용자 확정 문면("표출 위치는 Snackbar 액션")의 범위를 두 표면으로 확장하므로 원장 등재가 필수(선별 대상 아님 — 본문 무수정 보완, 선례 ADR-0050) + 실질 대안 4개(직접 트리거 / 팝업 중개 / 미채택 / 상주 배너) + 재시도 수단의 유일 거처가 transient surface 인 구조를 제거하는 UX 정책 확정 + "왜 저장 버튼은 없는데 에러 아이콘은 눌리나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0055](Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md) | Activity 구성 변경 처리 정책 | Accepted · 부분 대체 → [ADR-0155](Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md) | 2026-08-31 | IME · 키보드 입력, 뷰포트 · 화면 배치 | 실질 대안 2개가 두 축에 각각 존재(하드웨어 키보드 축: Activity 자체 처리 / 재생성 수용 + 저장·복원 대상 확대, 잔여 재생성 경로 축: 뷰포트 비-saveable 유지 / Saver 승격 + write 경로 순서 가드 재설계) + 단일 Activity 라 전 화면 횡단 규약 + Activity 구성 변경 정책을 소유한 ADR 이 원장에 부재 + "왜 keyboard 는 선언하고 fontScale 은 안 하나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0056](Decisions/ADR-0056-저장실패Snackbar의상주표출계약.md) | 저장 실패 Snackbar 의 상주 표출 계약 (action 은 continuation 을 재개하지 않는다) | Accepted | 2026-08-31 | 저장 · 복구 | 실질 대안 4개(상주형 / dismiss 제거 / 등장 구간 게이트 / 수용) + 투영 — seam — host content — hoist 위임 4 지점의 책임 분담 계약(모듈 횡단) + 게이트·하네스·Spec·AC 재범위를 동반해 되돌리기 비쌈 + 라이브러리 기본 배치의 인접 오탭을 수용 잔여로 확정한 UX 정책 + "왜 Snackbar 가 탭해도 안 사라지나" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0057](Decisions/ADR-0057-억제기준선의표출기간추적.md) | 억제 기준선의 표출 기간 추적 (ADR-0053 Decision Outcome 3항 캡처 시점 부분 대체) | Accepted | 2026-08-31 | 저장 · 복구 | ADR-0053 Decision Outcome 3항 "표출 개시 시점 캡처" 의 실질 변경이라 원장 등재 필수(결정 역전 행 — 부분 대체) + 실질 대안 2개(기간 추적 / 동결 명시화) + 판별자 축·재무장 기구 무역전 + "왜 X 를 눌렀는데 다시 뜨나 / 안 뜨나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0058](Decisions/ADR-0058-표시경계보존불변식과boundarymetric자기검증.md) | 표시 경계 보존 불변식(I-LE3)과 boundary metric 의 산출 원본 자기 검증 (ADR-0038·0055 보완) | Accepted | 2026-09-01 | 텍스트 레이아웃 · 측정, 페이지 구조 · 오버플로 | 실질 대안 4개(규범 없음 / 도메인 자기 검증 / 편집 엔진 세대 통일 / 내용 해시 키) + 모듈 횡단 규약(fit 생산 · 표시 슬라이스 소비 · 엔진 세대 · 관측이 공유하는 이음매 보존 계약) + ADR-0038 규정 1 의 보장 범위 보완과 ADR-0055 잔여 재생성 경로 열거의 공백 보완(둘 다 본문 무수정 — 보완 선례 ADR-0050/0054) + 캐시 정합의 책임을 호출자 규율에서 구조로 옮기는 기준점 이동이라 되돌리기 비쌈 + "왜 렌더 엔진이 자기 캐시를 믿지 않는가 · 왜 재생성 뒤 편집 엔진을 갈아끼우지 않았는가" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0059](Decisions/ADR-0059-좌표공간체인TextBlocklocal편입과가산규칙소유.md) | 좌표 공간 체인의 TextBlock-local 편입과 가산 규칙 소유 | Accepted | 2026-09-02 | 좌표 · 단위, 페이지 구조 · 오버플로 | 실질 대안 2개(체인 행 추가 + 생산자 규칙 소유 / 하위 공간까지 렌더 명세에 명시) + keystone 좌표 규약이자 4문서 횡단(렌더 · Layout · Document Model · 조망) + 부재 필드에 얹힌 정의를 실존 심볼로 옮기는 기준점 이동 + "왜 체인 표에는 산식이 없고 레이아웃 명세에 있나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0060](Decisions/ADR-0060-코드KDoc의Spec인용무버전화.md) | 코드 KDoc 의 Spec 인용 무버전화 (ADR-0016 Decision Outcome 3항 코드 KDoc 부분 대체) | Accepted · 부분 대체 → [ADR-0065](Decisions/ADR-0065-세대표지와Spec버전자칭식별자무버전화.md) | 2026-09-02 | 문서 체계 | 실질 대안 3개(무수정 / 오도 2파일만 / 전량) + ADR-0016 Decision Outcome 3항의 실질 변경이라 원장 등재 필수(부분 대체 행) + 전 모듈 횡단 인용 규약 + 절 번호 보존 부하를 1.47배로 올리는 귀결 |
| [ADR-0061](Decisions/ADR-0061-시각라인이웃해상의LayoutEngine소유.md) | 시각 라인 이웃 해상의 LayoutEngine 소유 | Accepted · 부분 대체 → [ADR-0064](Decisions/ADR-0064-시각라인이웃산출커서의표시페이지정합보정.md) · [ADR-0108](Decisions/ADR-0108-시각라인caret상한의endCharOffset승격.md) · [ADR-0264](Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다.md) | 2026-09-02 | 텍스트 레이아웃 · 측정, 커서 | 실질 대안 5개(기존 API 조합 Editor 소유 / 전용 복합 질의 / 원시 질의 2개 + 복합 질의의 하위 형태 2종) + 모듈 횡단 규약(좌표 산식 SSoT 를 Layout 안에 유지하는 계약 — Editor 는 line·Y 를 산출하지 않는다) + public 표면·Spec [계약]·조망 권위 행이 함께 걸려 되돌리기 비쌈 + "왜 상하 이동이 화면 좌표 재질의가 아닌가 · 왜 부분 구현체에 기본 구현을 주지 않았나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0062](Decisions/ADR-0062-목표X의Application보유와도메인표면왕복.md) | 목표 X(goal X)의 Application 보유와 도메인 표면 왕복 | Accepted · 부분 대체 → [ADR-0087](Decisions/ADR-0087-키보드선택확장결선과목표X주입대상확장.md) · [ADR-0111](Decisions/ADR-0111-커서값동등확장의목표X슬롯흡수.md) | 2026-09-02 | 커서 | 실질 대안 2개(편집 엔진 세션 상태 / Application 보유 + 표면 확장) + 편집 엔진 무상태 원칙의 기준점 확정 + 무효화 규약이 모듈 횡단(도메인이 산출 · Application 이 보유 · Presentation 무관여) + ADR-0037 의 커서 2-tuple 계약과의 경합을 처분 + "왜 커서에 목표 X 가 없나 · 왜 좌우 왕복에서 열이 되살아나나" 는 6개월 뒤 반드시 다시 제기될 질문 |
| [ADR-0063](Decisions/ADR-0063-커서방향이동의PermanentPage흐름횡단.md) | 커서 방향 이동의 PermanentPage 흐름 횡단 | Accepted · 부분 대체 → [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 2026-09-02 | 커서 | 실질 대안 3개(흐름 안 한정 / 상하만 횡단 / 전부 횡단) + 되돌리기 비싼 사용자 가시 UX 정책 + 흐름 격리 불변식의 적용 범위를 변이 명령으로 한정하는 모듈 횡단 해석 + "왜 Backspace 는 페이지를 못 넘는데 좌측 이동은 넘나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0064](Decisions/ADR-0064-시각라인이웃산출커서의표시페이지정합보정.md) | 시각 라인 이웃 산출 커서의 표시 페이지 정합 | Accepted · 부분 대체 → [ADR-0108](Decisions/ADR-0108-시각라인caret상한의endCharOffset승격.md) | 2026-09-02 | 커서, 텍스트 레이아웃 · 측정 | 실질 대안 3개(다음 후보 전진 / 후보 라인 안 보정 / 보정 후 전진) + 표시 귀속과 구조 귀속을 잇는 모듈 횡단 이음매 계약 + public 계약 문면·Spec [계약] 3절·조망 권위 행에 결착돼 되돌리기 비쌈 + ADR-0061 역매핑 조항의 부분 대체 + "왜 상하 이동이 표시 페이지를 재확인하나 · 왜 발산 형상에서 열이 우측으로 밀리나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0065](Decisions/ADR-0065-세대표지와Spec버전자칭식별자무버전화.md) | 제품·모델 세대 표지와 Spec 버전 자칭 식별자의 무버전화 | Accepted | 2026-09-02 | 문서 체계 | 실질 대안 3개(보존 / 주석만 / 주석+식별자) + ADR-0060 화이트리스트 범위와 wire 보존 판별자의 실질 변경이라 원장 등재 필수(부분 대체 행) + 전 모듈 횡단 명명·인용 규약(선행 "테스트 함수명 변경 금지" 규칙의 범위 축소) + "왜 v0.x 는 지우고 wire 세대는 남겼나 · 왜 함수명 3건만 바꿨나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0066](Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md) | 편집 엔진 LayoutEngine 참조의 재생성 시 재바인딩 | Accepted | 2026-09-03 | 텍스트 레이아웃 · 측정, 아키텍처 · 기반 기술 | 실질 대안 5개(참조 재바인딩 / 인스턴스 교체 + Undo 스택 승격 / 명령별 엔진 인자 / holder 타입 / 별건 분리) + 표시 경계 보존 결정이 예고한 별도 결정의 이행(기각 근거 하나가 실기기 관측으로 무효화) + 재생성 경로 보장 목록 편입의 모듈 횡단 규약 + 편집 엔진 공개 표면·Spec 계약 절·조망 권위 행에 결착돼 되돌리기 비쌈 + "왜 편집 엔진에 가변 필드가 있나 · 왜 install 진입로 중 재-layout 채택만 재바인딩하나 · 왜 default body 가 없나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0067](Decisions/ADR-0067-단어경계산식의플랫폼BreakIterator위임.md) | 단어 경계 산식의 플랫폼 BreakIterator 위임 | Superseded → [ADR-0073](Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재.md) | 2026-09-03 | 텍스트 선택, 텍스트 레이아웃 · 측정 | 실질 대안 2개(플랫폼 위임 / 결정론적 자체 문자 클래스 산식) + 제품의 결정론적 시각 일관성 목표를 텍스트 분절축에 어디까지 적용할지를 처음 확정 + 역전 시 산식 전량 교체와 조망 문서의 결정론 절 개정을 동반해 되돌리기 비쌈 + "왜 선택 단위가 기기마다 다를 수 있나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0068](Decisions/ADR-0068-텍스트선택표면의자체ComposePopup채택.md) | 텍스트 선택 표면의 자체 Compose Popup 채택 | Accepted | 2026-09-03 | 텍스트 선택 | 실질 대안 3개(플랫폼 텍스트 툴바 / 자체 팝업 별도 구현 / 자체 팝업 골격 공용화) + 배치 계약과 회귀 가드 자산이 자체 팝업에 결착돼 되돌리기 비쌈 + 두 메뉴가 배치 규칙을 공유하는 모듈 내 횡단 규약 + "왜 플랫폼 툴바를 안 썼나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0069](Decisions/ADR-0069-영길이단어범위의커서배치와붙여넣기전용메뉴.md) | 영-길이 단어 범위의 커서 배치와 붙여넣기 전용 메뉴 | Accepted · 부분 대체 → [ADR-0077](Decisions/ADR-0077-텍스트컨텍스트메뉴의선택결속생명주기.md) · [ADR-0088](Decisions/ADR-0088-전체선택범위의표시페이지단위한정.md) | 2026-09-03 | 텍스트 선택 | 실질 대안 3개(커서만 배치 / 무반응 / 커서 배치 + 붙여넣기 전용 메뉴) + 조사 권고의 사용자 역전 + 명령 결과 어휘·메뉴 신호 종류·항목 집합·기준 사각형 공급원이 이 결정에 결착돼 되돌리기 비쌈 + "왜 빈 곳 길게 누르기가 붙여넣기 메뉴인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0070](Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속.md) | 선택 하이라이트 렌더의 전용 레이어 귀속과 화면 엔진 세대 결속 | Accepted | 2026-09-03 | 렌더링 층, 텍스트 선택 | 실질 대안 3개(전용 레이어 + 화면 엔진 질의 / 렌더 파이프라인 편입 / 커서 레이어 확장) + 겹침 순서 배정이 도형·이미지·렌더러 세 명세를 횡단 + 파이프라인 배제가 PDF·썸네일 매체 정책과 결착 + 기하 공급 엔진 세대를 커서와 통일하는 모듈 횡단 규약 + "왜 선택은 PDF 에 안 나오고 커서처럼 별 레이어인가 · 왜 ViewModel 이 아니라 화면 엔진에서 질의하나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0071](Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외.md) | 커서 추종 스크롤의 트리거 범위와 포인터 배치 제외 | Accepted · 부분 대체 → [ADR-0100](Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md) · [ADR-0234](Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md) | 2026-09-04 | 커서 추종 스크롤 | 실질 대안 4개(텍스트 편집 명령만 / caret 좌표 변화 전체 / 전체−포인터 배치 / 리사이즈 포함) + 사용자 조작 뒤 처분(즉시 / 억제 창) 2개 + 트리거를 명령 열거가 아니라 좌표 변화 단일 사실로 환원하는 모듈 횡단 규약 + 렌더러 계약의 "범위 밖" 선언을 뒤집어 계약 절을 신설하므로 되돌리기 비쌈 + "왜 탭은 화면을 안 움직이나 · 왜 소프트 키보드로 가려도 안 따라오나 · 왜 열자마자는 안 움직이나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0072](Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리.md) | 커서 추종의 edge 정렬 채택과 페이지 점프 세로 중앙의 원리 분리 | Accepted · 부분 대체 → [ADR-0075](Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입.md) | 2026-09-04 | 커서 추종 스크롤 | 실질 대안 3개(세로 중앙 재사용 / edge 정렬 최소 이동 / 비율 여백) + "밖" 판정 3개(완전 포함 / 교차 / 여백 밴드) + 조사 권고(세로 중앙)의 사용자 역전 + 배율 무관 산식을 배율 의존 산식으로 갈라 두 배치 원리가 공존하게 되므로 계약 문서에 대칭 명시가 필요한 모듈 횡단 규약 + "왜 점프는 가운데인데 추종은 가장자리인가 · 왜 배율에 따라 값이 달라지나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0073](Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재.md) | 단어 경계 산식의 플랫폼 BreakIterator 위임 | Accepted | 2026-09-04 | 텍스트 선택, 텍스트 레이아웃 · 측정 | 실질 대안 2개(플랫폼 위임 / 결정론적 자체 문자 클래스 산식 — ADR-0067 승계) + 원장이 소유한 근거 문장의 사실 오류(되짚기가 구제하는 상황의 기제)를 전문 재등재로 정정해 Accepted 집합이 참인 기제를 싣게 함 — 결정 역전도 부분 대체도 아닌 1회 처분이며 그 사실을 ADR 본문이 밝힌다 + 분절축 결정론 범위 선언을 현행 결정으로 유지 + "왜 선택 단위가 기기마다 다를 수 있나 · 왜 공백 위를 눌러도 앞 단어가 잡히나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0074](Decisions/ADR-0074-텍스트클립보드host결선의CompositionLocalseam채택.md) | 텍스트 클립보드 host 결선의 CompositionLocal seam 채택 | Accepted | 2026-09-04 | 텍스트 편집 명령 | 실질 대안 3개(테스트 측 분담 / CompositionLocal seam / 주입 컨테이너 완전 이관) + 편집 화면 호스트를 띄우는 **모든** 자리에 제공 의무를 지우는 UI 조립 횡단 규약 + 구체 Activity 의존을 걷어내 실 화면 검증의 대역 교체 자리를 처음 세운 결정 + 코드베이스 최초의 자체 CompositionLocal 이라 이후 선례가 됨 + "왜 주입 컨테이너가 아니라 CompositionLocal 인가 · 왜 기본값이 무동작이 아니라 즉시 실패인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0075](Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입.md) | 커서 추종의 비율 여백 밴드 채택과 edge 정렬 여백 항 도입 | Accepted · 부분 대체 → [ADR-0079](Decisions/ADR-0079-초기배치기준높이의IME인셋이전측정높이채택.md) | 2026-09-04 | 커서 추종 스크롤 | 실질 대안 2×2(정렬 목표점 3개 — 가장자리 / 비율 여백 / 고정 픽셀 · "밖" 판정 2개 — 완전 포함 유지 / 여백 밴드 대칭 적용) + 앞선 결정이 기각한 여백안을 실기기 체감으로 역전한 결정 + 계약 산식과 술어를 함께 개정해 렌더러·레이아웃·편집 화면 조립을 가로지르는 규약 + 무조건 불변식이던 "정렬은 경계 제한을 넘지 않는다" 를 조건부 3분기로 바꿔 되돌리기 비쌈 + "왜 커서가 가장자리에 붙지 않나 · 왜 하필 10% 인가 · 왜 키보드는 여백이 아니라 화면 축소로 다루나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0076](Decisions/ADR-0076-축소퇴화밴드의문서전체세로중앙수렴.md) | 축소 퇴화 구간의 문서 전체 세로 중앙 수렴 | Superseded → [ADR-0201](Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md) | 2026-09-04 | 뷰포트 · 화면 배치 | 소급 — 지금도 유효 + 경계 제한·초기 배치·페이지 점프·커서 추종이 공유하는 세로 중앙 배치 산식의 소비자를 하나 더 늘리는 렌더링 모듈 횡단 규약이라 되돌리기 비쌈(값 선택이 설계 결정이었던 적이 없고 원장 기록이 0 이었다는 사실 자체가 등재 사유다) + "왜 축소하면 문서 전체가 가운데인가 · 왜 경계에서 화면이 튀지 않아야 하나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0077](Decisions/ADR-0077-텍스트컨텍스트메뉴의선택결속생명주기.md) | 텍스트 컨텍스트 메뉴의 선택 결속 생명주기 | Accepted · 부분 대체 → [ADR-0080](Decisions/ADR-0080-텍스트선택수명의맥락이탈트리거확장.md) | 2026-09-04 | 텍스트 선택 | 실질 대안 3개(닫기 ⇒ 접기 / 선택 결속 파생 / 창 focus 만 해제) + 실기기에서 사용자가 표시 규칙 자체를 역전시킨 결정(밖 누르기는 메뉴만 닫고 선택은 남긴다 → 선택·메뉴가 함께 사라진다) + 메뉴 수명을 선택 수명에 결착시켜 소거 트리거 전량과 회귀 세트가 함께 움직이므로 되돌리기 비쌈 + ADR-0069 의 종류 결정 입력을 넓히는 부분 대체 + "왜 서식을 눌러도 메뉴가 안 사라지나 · 왜 되돌리기로 메뉴가 다시 뜨나 · 왜 복사하면 선택까지 풀리나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0078](Decisions/ADR-0078-컨텍스트메뉴Popup의nonfocusable전역규약.md) | 컨텍스트 메뉴 Popup 의 non-focusable 전역 규약 | Accepted · 부분 대체 → [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) · [ADR-0289](Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 2026-09-04 | focus · 편집형 필드, 텍스트 선택 | 실질 대안 2개(골격 전역 고정 / 텍스트 메뉴 한정 손잡이) + 기각 축 2개(팝업→편집 화면 키 포워딩 · 화면 안 겹침 요소로 이전) + 텍스트·요소 메뉴가 공유하는 골격의 창 속성을 고정하는 모듈 횡단 focus 규약 + IME·키 라우팅 통로의 전제를 문서화해 되돌리기 비쌈 + "왜 메뉴가 떠 있으면 타이핑이 막혔나 · 왜 요소 메뉴 밖 첫 탭이 뒤로 통과하나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0079](Decisions/ADR-0079-초기배치기준높이의IME인셋이전측정높이채택.md) | 초기 배치 기준 높이의 IME 인셋 이전 측정 높이 채택 | Accepted | 2026-09-04 | 뷰포트 · 화면 배치, IME · 키보드 입력 | 실질 대안 3축(재산출 억제 방식 3개 — 기준 높이 분리 / 사용자 변형 래치 / 축소 무반응 · 배선 3개 — 캔버스 직접 재조회 / 호스트 파생 하향 / 캔버스 자체 여백 · 전달 형태 2개 — 값 / 지연 람다) + 실기기 관측(맞춤 배율 −41.6% 급락)이 선행 결정의 수용 항을 결함으로 뒤집은 역전 + 화면 세로 치수를 기준 높이와 유효 높이 둘로 가르는 렌더링·편집 화면 조립 횡단 규약이라 되돌리기 비쌈 + "왜 키보드가 떠도 배율이 안 변하나 · 왜 초기 배치만 다른 높이를 보나 · 왜 값이 아니라 람다로 넘기나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0080](Decisions/ADR-0080-텍스트선택수명의맥락이탈트리거확장.md) | 텍스트 선택 수명의 맥락 이탈 트리거 확장 | Accepted | 2026-09-07 | 텍스트 선택 | 실질 대안 3축(되돌리기 시행 지점 2개 — 도메인 반환 / 애플리케이션 층 재-dispatch · 잉크 범위 3개 — 펜 누름 전부 / 잉크 성립 시 / 획 종료 · 앱 전환 이벤트 2개 — `ON_PAUSE` / `ON_STOP`) + 실기기에서 사용자가 선행 결정이 필연적 귀결로 수용한 항(되돌리기 재표출)을 결함으로 뒤집은 역전 + 소거 트리거 열거가 텍스트 편집·손글씨 입력·화면 생명주기를 가로지르는 규약이라 되돌리기 비쌈 + 되돌리기 계약을 "문서와 커서만 되돌린다" 로 좁혀 도메인 반환 계약·복원 계열 문면이 함께 움직임 + "판정은 순수 제스처 엔진이 액션 어휘로" 원칙의 명시된 예외를 하나 세움 + "왜 되돌리면 선택이 사라지나 · 왜 잉크가 안 그려진 펜 누름에도 선택이 풀리나 · 왜 앱에 다녀오면 선택만 없어지나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0081](Decisions/ADR-0081-element선택중본문longpress의해제후단어선택.md) | 요소 선택 중 본문 길게 누르기의 해제 후 단어 선택 | Accepted | 2026-09-07 | 텍스트 선택, 도형 · 이미지 조작 | 실질 대안 3개(새 히트 변이 + 어댑터가 처분 판정 / 새 히트 변이 + 엔진이 두 액션 순서 방출 / 히트 해상의 선택-존재 분기 제거) + 선행 이슈에서 짧게 누르기 수정의 **부수 결정**으로 굳은 차단 규칙을 철회하는 역전 + 순수 제스처 엔진의 공개 어휘(히트 1종·액션 1종)를 늘려 카탈로그·불변식 매트릭스·참조 투명성 검사가 함께 움직이므로 되돌리기 비쌈 + "선택 없는 요소는 메뉴 신호를 가질 수 없다" 의 소유자를 해제 지점 하나로 모으는 모듈 횡단 규약 + "왜 요소가 선택된 채 본문을 길게 누르면 선택이 풀리나 · 왜 어댑터가 아니라 엔진이 두 액션을 내나 · 왜 페이지 밖은 여전히 무동작인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0082](Decisions/ADR-0082-IME배치경계안의앱버퍼변이결과불신뢰.md) | IME 배치 경계 안의 앱 버퍼 변이 결과 불신뢰 | Accepted | 2026-09-07 | IME · 키보드 입력 | 실질 대안 6개(에코 억제 / Enter 를 IME 로 통과 / 입력 연결 앱 소유 / 프레임 지연 / 자동 교정 억제 / 상태 기반 입력 전면 이전) + 실기기 5/5 재현·대조군 6/6 무재현으로 기제를 확정한 뒤의 채택 + "앱은 IME 배치 경계를 볼 수 없으므로 그 안에서 앱이 만든 버퍼 변이의 결과를 신뢰하지 않는다" 는 편집 화면 IME 통로 전체를 가로지르는 규약이라 되돌리기 비쌈 + 선행 라우팅 계약(하드웨어·소프트 키 직접 처리)과 개행 정규화 도메인 소유·버퍼 쓰기 3불변식의 무기록 근거를 함께 편입 + 플랫폼 제약(앱 발 재시작 창의 무음 폐기)을 결함이 아니라 수용으로 판정한 귀결을 원장이 소유 + "왜 조합 중 Enter 만 문장이 두 줄이 됐나 · 왜 앱이 확정한 텍스트가 다시 들어오나 · 왜 그 창의 입력이 사라지는데 고치지 않나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0083](Decisions/ADR-0083-IME버퍼정합의coordinator모델관측재동기.md) | IME 버퍼 정합의 소유 | Accepted · 부분 대체 → [ADR-0092](Decisions/ADR-0092-재동기트리거의버퍼모델tail정합정밀화.md) | 2026-09-07 | IME · 키보드 입력 | 실질 대안 3개(호출자마다 사전 훅 / 사후 관측 + 순수 술어 / 위치 인지형 명령 신설) + 실기기에서 스큐 손상 3갈래(문단 병합 · 잉여 음절 · 무효 삭제)가 실증된 뒤의 채택 + 모델을 바꾸는 경로 전건(되돌리기·다시하기·페이지 설정·문서 교체·복구 주입·IME 자체 커서 이동)을 호출자 열거 없이 한 술어로 덮는 모듈 횡단 규약이라 되돌리기 비쌈 + 명령 dispatch SSoT keystone 의 경계를 "어댑터 소유 버퍼의 자기 정합은 명령이 아니다" 로 명시(대체 아님) + 선행 이슈가 다른 목적으로 기각했던 비동기 관측과 결론은 같되 이유가 다름을 기록 + 버퍼 쓰기 3불변식의 정본 문면을 원장이 소유 + "왜 되돌리기 뒤 첫 입력이 문단을 합쳤나 · 왜 한 타를 버리는 것이 옳은가 · 왜 재동기를 명령으로 만들지 않았나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0084](Decisions/ADR-0084-IME통로필드의EditorInfo계약유지.md) | IME 통로 필드의 EditorInfo 계약 유지 | Accepted | 2026-09-07 | IME · 키보드 입력 | 실질 대안 3개(기본값 계약 유지 + 가드 2층 / 액션 채널 결선 / 입력 연결 소유로 채널 수렴) + 유력 후보였던 액션 채널 가설을 실기기 계측(옵션 비트 세션 불변 · Enter 전량 키 채널 · 소프트 Enter 3/3 키보드 유지)으로 기각한 이력 + 키보드 옵션 미지정이 사실상의 계약인데 무기록이라 무심한 지정 한 줄이 없던 채널을 여는 조용한 회귀 경로였던 사실 자체가 등재 사유 + 코드 변경 0 이라 원장이 소유하는 것이 기각 이력뿐인 전형 + "소프트 Enter 는 왜 안 들어왔나 · 왜 액션을 결선하지 않기로 했나 · 왜 옵션 비트 전체가 아니라 3종만 단언하나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0085](Decisions/ADR-0085-기대상태불일치의제거동반한정거부.md) | IME 값 거부 조건의 제거 동반 한정 | Accepted | 2026-09-08 | IME · 키보드 입력 | 실질 대안 2개(기대 상태 불일치 단독 거부 / 제거 동반 시에만 거부) + 선행 결정이 자기 범위 밖으로 명시적으로 유보한 처분을 채우는 보완(대체 아님) + 문서 세대 표식이 텍스트 무관 변경(페이지 설정·여백·오버레이)에도 전진한다는 과립도 사실을 방어선 설계에 반영해 "정상 조작 뒤 첫 자모 상시 유실" 을 제거한 판단 + "앱이 IME 입력을 언제 거부하는가" 는 편집 화면 IME 통로 전체를 가로지르는 규칙이라 되돌리기 비쌈 + 순수 삽입을 통과시킨 대가(불일치 신호 소비·버퍼 stale 잔존·잔여 방어가 접미 내용 일치 단독)를 수용으로 판정한 귀결을 원장이 소유 + "왜 모델이 밖에서 바뀐 뒤의 삽입은 그냥 넣나 · 왜 제거만 거부하나 · 세대 표식을 좁히면 되지 않나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0086](Decisions/ADR-0086-선택대체semantics의도메인단일transaction.md) | 선택 대체 semantics 의 도메인 단일 transaction | Accepted · 부분 대체 → [ADR-0094](Decisions/ADR-0094-선택대체뒤되돌리기사슬의후방흡수허용.md) · [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 2026-09-08 | 텍스트 편집 명령, 텍스트 선택 | 실질 대안 2개(도메인 단일 transaction / 어댑터 2-dispatch 합성) + 되돌리기 1단위·자동 저장·조합 그룹이 모두 이 소재 하나에 결착 + 텍스트 변경 4명령의 semantics 를 넓히는 모듈 횡단 변경(domain·application·presentation·IME 어댑터)이라 되돌리기 비쌈 + 실행부 안이 아니라 실행 관문 프롤로그를 고른 이유(재귀 경로 재발화 차단·기본값 인자 축퇴 벡터 회피)가 코드만 봐서는 복원되지 않음 + 선택 생존 중 IME 통로 버퍼가 비어 있다는 불변식을 같은 결정에 묶은 판단 + "왜 어댑터가 아니라 엔진인가 · 왜 실행부 인자가 아니라 프롤로그인가 · 왜 재배치 2회를 수용했나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0087](Decisions/ADR-0087-키보드선택확장결선과목표X주입대상확장.md) | 키보드 선택 확장 결선과 목표 X 주입 대상의 확장 | Accepted · 부분 대체 → [ADR-0088](Decisions/ADR-0088-전체선택범위의표시페이지단위한정.md) · [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 2026-09-08 | 텍스트 선택, 커서 | 실질 대안 2개(주입 대상 확장 / 선택 확장 중 열 이탈 수용) + ADR-0062 가 "발행 경로가 없어 후속으로 남긴다" 고 명문화한 축의 종결이라 원장이 그 이행을 소유해야 함(부분 대체 표기 동반) + 슬롯 형상·무효화 규약·도메인 표면을 바꾸지 않고 성립한다는 판단의 근거(결과 커서에 선택 focus 가 실린다)가 코드만 봐서는 복원되지 않음 + 선택 생산자가 둘이 되어 컨텍스트 메뉴 표출 빈도가 달라지는 귀결을 수용으로 판정 + "왜 Shift 수직 이동도 열을 기억하나 · 왜 슬롯 키를 focus 로 재정의하지 않았나 · 왜 Ctrl+A 는 빠졌나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0088](Decisions/ADR-0088-전체선택범위의표시페이지단위한정.md) | 전체 선택의 범위 | Accepted · 부분 대체 → [ADR-0093](Decisions/ADR-0093-파괴적페이지명령대상권위의선택인지표시페이지통일.md) · [ADR-0136](Decisions/ADR-0136-전체선택의걸친시각페이지전구간확장.md) | 2026-09-09 | 텍스트 선택 | 실질 대안 3개(문서 전체 / 흐름 전체 / 시각 페이지) + 하위 결정 1건(끝점의 문단 구분 포함 여부 — 2개 대안, 같은 원장 항으로 흡수) + 선행 목표 설계가 상정하던 "흐름 전체" 를 사용자 가시 단위로 뒤집은 **기준점 이동** + 선택의 의미를 정하는 결정이라 명령 semantics·메뉴 항목 계약·흐름 횡단 후속 이슈의 전제가 함께 움직여 되돌리기 비쌈 + domain(명령·범위 산식)·application(활성 술어)·presentation(메뉴·키) 을 가로지르는 규약 + ADR-0087·ADR-0069 두 건을 부분 대체 + "왜 페이지 단위인가 · 왜 흐름이 아닌가 · 문서 전체는 왜 안 되나 · 왜 지운 자리에 빈 줄이 남나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0089](Decisions/ADR-0089-페이지방향의실효치수저장모델채택.md) | 페이지 방향의 실효 치수 저장 모델 채택 | Accepted | 2026-09-09 | 페이지 설정 | 실질 대안 3개(미지원 제거 / 방향 플래그 유지 + 소비자 17계열 전환 / 실효 치수 저장) + 조사 권고(미지원)를 사용자 원칙("정사각형 페이지를 원한다고 해도 그렇게 만들어줘야 한다" — 모델이 세로 정준을 가정 금지)으로 역전한 **기준점 이동** + 저장 형식 세대·도메인 모델·전 매체 extent 계약이 함께 움직여 되돌리기 비쌈 + 방향 개념을 모델에서 없애고 치수 대소 파생으로 강등하는 모듈 횡단 좌표 규약 + 선행 이슈가 지목한 "소비자 전환" 방향과 그 SSoT 함수의 사후 무효를 원장이 소유(선행 판단은 미등재라 대체 대상 없음) + "왜 가로를 골랐는데 배경만 가로였나 · 왜 방향 필드를 지웠나 · 왜 정사각은 세로 취급인가 · 왜 필드 제거인데 minor 인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0090](Decisions/ADR-0090-페이지별상이레이아웃공식화와좌측정렬X원점공유.md) | 페이지별 상이 레이아웃의 공식 승인과 좌측 정렬·X 원점 공유 규약 | Accepted · 부분 대체 → [ADR-0135](Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) · [ADR-0145](Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) · [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-09 | 페이지 설정, 뷰포트 · 화면 배치 | 실질 대안 2축(지위 2개 — 공식 기능 승인 / 문서 단위 단일 레이아웃 · 가로 배치 2개 — 좌측 정렬 X 원점 공유 / 페이지별 가로 중앙 정렬) + 이미 도달 가능하나 의도인지 사고인지 무기록이던 상태를 제품 규약으로 확정 + X 원점 공유가 렌더·화면 이동·적중 판정·요소 이동을 가로지르는 좌표 규약이라 되돌리기 비쌈 + 승계·합치기 규칙과 초기 맞춤 기준(폭 최대 / 높이 첫 페이지)이 코드에만 있던 사실을 원장·명세가 소유 + 선행 이슈의 커서 소유 페이지 단위 적용·맞춤 기준 미결을 처음 등재(미등재라 대체 대상 없음) + "왜 페이지마다 용지가 다를 수 있나 · 왜 좁은 페이지가 왼쪽에 붙나 · 왜 합치면 설정이 사라지나 · 왜 첫 페이지만 딱 맞게 열리나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0091](Decisions/ADR-0091-임의페이지치수입력UI노출과용지의도채널수명.md) | 임의 페이지 치수 입력 UI 노출 | Accepted · 부분 대체 → [ADR-0101](Decisions/ADR-0101-용지치수와여백의제품실용범위채택.md) · [ADR-0135](Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) · [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-09 | 페이지 설정 | 실질 대안 2개(본 이슈 범위 밖 / 노출) + 노출 형태의 하위 대안 2개(사용자 정의 상태에서 방향 컨트롤 유지 / 숨김) + 계획 권고(범위 밖)를 사용자 원칙("정사각형 페이지를 원한다고 해도 그렇게 만들어줘야 한다")으로 역전한 **기준점 이동** + 선행 결정이 "모델 경로는 열려 있으나 UI 경로는 후속 결정 사항" 으로 명시 유보한 축의 종결(보완 — 결정을 뒤집지 않아 대체 표기 없음) + 용지 목록의 열거 계약·제품 설명 문서·페이지 설정 명세·입력 범위 정책이 함께 움직여 되돌리기 비쌈 + 두 의도 채널의 수명을 지속형/일회성으로 가르면서 owner 전환 재판정은 공유하는 규약 + "왜 용지 목록에 사용자 정의가 있나 · 왜 사용자 정의에서 방향 컨트롤이 사라지나 · 왜 여백은 남는데 용지는 닫히나 · 왜 입력 상한이 그 값인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0092](Decisions/ADR-0092-재동기트리거의버퍼모델tail정합정밀화.md) | 재동기 트리거의 버퍼↔모델 tail 정합 정밀화 | Accepted | 2026-09-09 | IME · 키보드 입력 | 실질 대안 3개(현행 + 조합 활성 예외 / tail 정합 치환 / 현행 유지 + 한계 명문) + 실기기 반려(페이지 전체 대체 뒤 첫 음절이 두 글자로 갈라짐)가 선행 결정의 트리거 항을 결함으로 뒤집은 부분 역전 + 재동기 1회가 입력 세션 재시작을 부르는 비대칭 비용 때문에 트리거의 정밀도가 곧 데이터·UX 안전이라 되돌리기 비쌈 + 개행·붙여넣기·병합·대체를 원인 열거 없이 한 규칙으로 덮는 IME 통로 횡단 규약 + 창 정규화 필수성과 창 상한 집행자 규율을 새 술어에도 관철한 판단 + "왜 문단이 바뀌었는데 되돌리지 않나 · 왜 같은 문단인데 되돌리나 · 왜 우연 일치를 수용하나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0093](Decisions/ADR-0093-파괴적페이지명령대상권위의선택인지표시페이지통일.md) | 파괴적 페이지 명령의 대상 권위 | Accepted · 부분 대체 → [ADR-0097](Decisions/ADR-0097-선택소거착지의Document순서시작점규약.md) · [ADR-0136](Decisions/ADR-0136-전체선택의걸친시각페이지전구간확장.md) · [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-09 | 페이지 명령 | 실질 대안 3개(다이얼로그 대상 표기 / 권위 통일 / 선택 중 비활성) + 선행 결정이 "확인 절차가 방어한다" 로 수용한 항을 실기기가 결함으로 뒤집은 부분 역전(확인 문면은 대상을 밝히지 않고 무음 즉시 삭제 갈래가 존재) + 파괴 연산의 대상 판정이라 오대상의 회수 수단이 되돌리기뿐이라 되돌리기 비쌈 + 게이팅(application)과 실행(domain)과 전체 선택이 같은 합성 지점을 공유하게 하는 모듈 횡단 규약 + backward 선택에서 대상이 드래그 시작 장이 아니게 되는 귀결을 수용으로 판정 + "왜 커서가 아니라 선택 시작점인가 · 왜 선택이 없을 때만 캐럿 위치인가 · 왜 다이얼로그에 장 번호를 안 적나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0094](Decisions/ADR-0094-선택대체뒤되돌리기사슬의후방흡수허용.md) | 선택 대체 뒤 되돌리기 사슬의 후방 흡수 허용 | Accepted | 2026-09-09 | 텍스트 편집 명령, Undo · Redo | 실질 대안 3개(현행 유지 / 부기 2축 분리 / 첫 1회 특례) + 선행 결정이 한 축 부기의 귀결로 함께 끊었던 후방 반쪽을 실기기 반려로 뒤집은 부분 역전 + 되돌리기 입도는 사용자 인지 단위 계약이라 명령별 비대칭이 생기면 설명 불가라 되돌리기 비쌈 + 파괴 계열(선택 위 Backspace·메뉴 삭제)과 삽입 계열의 입도를 가르는 규약 + 조합 묶음 확정 지점이 부기 의무를 지게 되는 경계 상호작용을 같은 결정에 묶음 + "왜 앞은 막고 뒤는 여나 · 왜 Backspace 는 안 여나 · 왜 Enter 항은 실효가 없나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0095](Decisions/ADR-0095-Run경계착지정책의단일소유.md) | Run 경계 착지 정책의 단일 소유 | Accepted | 2026-09-09 | 텍스트 편집 명령 | 실질 대안 2개(index 형제 신설 + 실행부 수렴 / 실행부 분기만 뒤집고 등가 가드) + 경계 정책 사본 둘이 갈려 툴바 표시와 착지 서식이 어긋난 실기기 반려의 근본 처분 + 서식 승계 규칙은 조회·삽입·측정이 공유하는 도메인 규약이라 되돌리기 비쌈 + carrier 우선 수령 예외 분기 제거의 등가 논증과 도달 불가 형상의 거동 변화 수용을 원장이 소유 + 적용 범위를 "경계에서의 서식 승계" 로 한정해 전방 규칙·override 배치 분기의 존치를 명시 + "왜 조회 함수를 파생으로 만들었나 · 왜 빈 조각 예외를 지웠나 · 왜 등가 가드로 충분하지 않나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0096](Decisions/ADR-0096-퇴화구성의강제1줄진행채택.md) | 퇴화 구성의 강제 1줄 진행 채택 | Accepted · 부분 대체 → [ADR-0102](Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장.md) | 2026-09-09 | 텍스트 레이아웃 · 측정 | 실질 대안 4개(엔진 강제 1줄 / dispatch 층 fail-safe / 상류 하한 차단 / 강제 1줄 + 페이지 수 상한) + 명세가 "미지원" 으로 규정하던 구성을 계약으로 뒤집는 결정이라 그 규정을 전제하던 소비자 계약(빈 fit 범위·본문 영역 안 null 적중)이 함께 사라져 되돌리기 비쌈 + 화면 입력 개방과 구세대 문서 정규화가 도달 경로를 셋으로 넓혀 선행 규정의 근거(좁은 도달 경로)가 소멸한 사실을 원장이 소유 + 페이지 수가 줄 수에 비례하며 상한이 없다는 귀결을 증거(실기기 관찰) 조건부로 수용하고 상한 안을 커버리지 계약 훼손으로 기각한 판단 + 무고지 정규화 처분이 "그래도 열린다" 에 결착돼 있다는 결정 간 의존 + "왜 담기지도 않는 줄을 놓나 · 왜 상한을 안 두나 · 왜 여백 하한으로 막지 않나 · 왜 잘려 보이는 것이 정상인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0097](Decisions/ADR-0097-선택소거착지의Document순서시작점규약.md) | 선택 소거 착지의 Document 순서 시작점 규약 | Accepted | 2026-09-11 | 텍스트 편집 명령, 텍스트 선택 | 실질 대안 3개(툴바 탭 트리거 제외 / 착지를 Document 순서 시작점으로 전환 / 경계 잔류 수용 명문화) + 선행 결정이 "캐럿이 그 장에 그려지므로 수용" 으로 받아들인 접힘 뒤 경계 잔류를 실기기(툴바 탭 전환 뒤 페이지 삭제가 하이라이트한 장 대신 다음 장을 지움)가 결함으로 뒤집은 부분 역전 + 소거 트리거의 착지가 텍스트 편집 명령 계약([계약] 절)이라 되돌리기 비쌈 + 파괴 대상·전체 선택·접기 세 소비자가 한 기준점 함수를 공유하게 하는 모듈 횡단 규약 + 이상 경로의 fallback 을 권위 산출과 같은 쪽으로 승계한 판단과 Compose 텍스트 필드 복사 관례(선택 끝 착지)로부터의 의도적 이탈을 원장이 소유 + "왜 접으면 커서가 앞으로 가나 · 왜 복사 뒤 캐럿이 단어 앞인가 · 왜 탭 전환 뒤 화면이 움직이나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0098](Decisions/ADR-0098-페이지삭제확인문면의대상번호표기.md) | 페이지 삭제 확인 문면의 대상 번호 표기 | Accepted · 부분 대체 → [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-11 | 페이지 명령 | 실질 대안 2개(대상 번호 표기 / 무표기 유지) + 선행 결정이 권위 통일의 대체재로서 기각한 표기안을 확인 갈래 한정 보완재로 채택하는 관계 정리(기각 근거인 무음 갈래 미커버는 유지 — 대체 표기 없음) + 파괴 연산의 확인 문면이 되돌리기 이전의 방어선이라 되돌리기 비용은 낮아도 제품 규약 + 번호 사상의 소유(도메인 조회 하나)와 소유 위치(ViewModel 파생 — 화면 재해상 금지)·낙하 규칙(해상 실패면 번호 없음)을 원장이 소유 + "왜 번호를 적나 · 왜 선행 결정이 기각한 안을 다시 택했나 · 왜 패널 순번과 같은가 · 왜 빈 페이지는 번호 없이 지워지나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0099](Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택.md) | 콘텐츠 캔버스 노드 extent 의 플랫폼 예산 절사 채택 | Accepted | 2026-09-12 | 뷰포트 · 화면 배치 | 실질 대안 4개(노드 치수 산출점 clamp / 노드 치수의 문서 extent 분리(가상화) / 콘텐츠 픽셀 기준 DPI 분리 / 강제 1줄 + 페이지 수 상한) + keystone 결선(가역 Viewport 변환의 정변환 권위가 예산 스칼라를 입력으로 받는다) + 모듈 횡단(예산 상수는 presentation 소유, 값은 domain 산출점에 인자 주입) + 되돌리기 비쌈(산출점 시그니처·합성층 노드 바인딩·명세 계약 조항·실노드 측정 앵커의 의미가 함께 움직인다) + "왜 clamp 인가 · 왜 가상화가 아닌가 · 왜 페이지 수 상한이 아닌가" 는 6개월 뒤 묻게 될 질문 |
| [ADR-0100](Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md) | 미해상 tap 접기 착지의 추종 마크 제외 | Accepted | 2026-09-14 | 커서 추종 스크롤 | 실질 대안 2개(마크 유지 / 마크 제외) + 선행 결정의 제외 신호 정의("포인터 경유")를 정의역 정밀화("찍은 지점에 놓은 커서")로 부분 대체하는 관계 정리 + 추종 분류(렌더러 명세)와 판별 신호원(편집기 명세의 미해상 술어)이 두 명세를 횡단하는 규약 + "왜 여백을 찍었는데 화면이 앞 장으로 가나 · 왜 해상된 tap 은 안 움직이나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0101](Decisions/ADR-0101-용지치수와여백의제품실용범위채택.md) | 용지 치수와 여백의 제품 실용 범위 채택 | Accepted · 부분 대체 → [ADR-0103](Decisions/ADR-0103-용지치수범위재설정과프리셋적용값사전고지.md) | 2026-09-14 | 페이지 설정 | 실질 대안 5개(기술 봉투 유도 유지 / 제품 실용 범위 + 본문 양축 보장 / 여백 절대 상한 단독 / 페이지 수 상한 / 도메인 불변식 강화) + 실기기 자원 축 관찰이 "제품으로서 범위가 너무 넓다" 로 선행 결정의 유도 원칙을 뒤집은 **기준점 이동** + 선행 결정의 범위 유도 근거를 부분 대체하고 퇴화 구성 결정과는 supersede 가 아닌 **도달 경로 축소** 관계를 원장이 소유 + 절사 산식의 소유(모델)와 제품 수치의 소유(화면)를 가르는 모듈 횡단 규약 + 페이지 설정 명세·모델 명세 시그니처·제품 설명 문서·실기기 픽스처 6건이 함께 움직여 되돌리기 비쌈 + "왜 50 인가 · 왜 1,189 인가 · 왜 20 mm 인가 · 왜 범위 밖 파일은 그대로 열리나 · 왜 안 만진 면이 줄었나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0102](Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장.md) | 강제 1줄·1문자의 페이지 경계 가시성 | Accepted · 부분 대체 → [ADR-0265](Decisions/ADR-0265-적중게이트의텍스트extent는그페이지가시줄상자의합집합이다.md) | 2026-09-15 | 텍스트 레이아웃 · 측정, 렌더링 층 | 실질 대안 2축(렌더 3개 — clip 을 페이지 경계로 / 강제 1줄 페이지의 줄 재배치 / 상류 본문 하한 차단 · 적중 3개 — 본문 영역 유지 / 본문 영역 ∪ (텍스트 extent ∩ 페이지 경계) / 페이지 경계 전체) + 실기기 판정이 선행 결정의 수용 항("강제된 줄은 잘려 보인다")을 결함으로 뒤집은 **부분 역전** + "텍스트가 여백에 그려지는 것" 을 계약으로 승격해 렌더 잘라내기 규정·적중 계약·여백 탭 정의역·명세 용어가 함께 움직여 되돌리기 비쌈 + 렌더(presentation)와 적중(domain)이 페이지 경계 산식 하나를 공유하게 하는 모듈 횡단 규약 + 적중 게이트의 가로 성분을 본문 폭이 아니라 줄 폭 최댓값(실제로는 문단 전체 최댓값)으로 잡은 판단과 그 편차·귀결을 원장이 소유 + "왜 여백에 글자가 그려지나 · 왜 여백을 눌러도 커서가 안 가나 · 왜 페이지 경계에서는 여전히 잘리나 · 왜 정렬 때문에 게이트가 더 넓나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0103](Decisions/ADR-0103-용지치수범위재설정과프리셋적용값사전고지.md) | 용지 치수 범위 100~1,500mm 재설정 | Accepted | 2026-09-15 | 페이지 설정 | 실질 대안 2축(범위 3개 — 선행 범위 유지 / 고정점 하한 + 용도 천장 상한 / 프리셋 적용 거부 · 고지 4개 — 무고지 / 두 드롭다운 / 여백만 / 드롭다운 밖 안내) + 선행 결정의 하한 근거("가장 좁은 여백 프리셋")가 사용자가 실제로 부딪히는 경로(기본·넓게)를 참조하지 않았다는 사실이 범위 수치를 뒤집은 **부분 역전** + 하한을 카탈로그 파생 고정점으로 정의해 여백 프리셋 카탈로그·용지 범위·본문 하한이 하나의 부등식으로 묶여 되돌리기 비쌈 + 라벨이 약속한 값과 발행값의 불일치를 "고르기 전에 예고" 로 처분하며 예고 산식을 발행 산식과 같게 못 박은 모듈 횡단 규약 + 선행 원장의 퇴화 임계 산정(56.7pt)을 39.15pt 로 정정해 퇴화 도달 폰트 프리셋이 1종이 아니라 2종임을 원장이 소유 + "왜 100 인가 · 왜 1,500 인가 · 왜 기본 여백이 더 이상 안 줄어드나 · 왜 어떤 항목에만 안내 줄이 뜨나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0104](Decisions/ADR-0104-Dpad클래스키보드navigation축자체처리와관측축선언경계적용.md) | D-pad 클래스 하드웨어 키보드의 navigation 축 자체 처리 | Accepted | 2026-09-16 | IME · 키보드 입력 | 실질 대안 3개(navigation 선언 / 무처분 + 잔여 경로 열거 편입 / navigation·touchscreen 동반 선언) + 단일 Activity 라 전 화면 횡단 + 선행 결정이 "실제 관측이 생겼을 때 새 결정" 으로 예약한 경계 조항의 적용(Decision Outcome 무변경 — 보완, 선례 ADR-0058·0066) + 플랫폼 문서가 "정상적으로는 일어나지 않는다" 고 적은 축이 장치 클래스(D-pad 5키코드)에 따라 결정론적으로 일어난다는 기전을 원장이 소유 + "왜 navigation 은 선언하고 touchscreen 은 안 하나 · 왜 북커버는 재생성됐는데 블루투스 키보드는 아니었나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0105](Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료.md) | IME 세션 활성 축 도입 | Accepted · 부분 대체 → [ADR-0109](Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) · [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) · [ADR-0214](Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) · [ADR-0291](Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md) | 2026-09-17 | IME · 키보드 입력 | 실질 대안 5축(세션 물리 3개 — 무 focus 상태 / focus 유지 + readOnly 토글 / 앱의 IMM 직접 제어 · 하드웨어 키보드 판독 2개 · 비활성 전이 트리거 4개 · 비활성 키 처분 3개 · 페이지 밖 tap 정의역 2개) + "focus 보유 = IME 세션" 등식을 두 축으로 가르는 편집기 focus 체제의 규약이라 되돌리기 비쌈 + UI 조립·Rendering(caret 게이트)·Gesture 어댑터(페이지 밖 판정)·키 라우팅 4모듈 횡단 + 선행 이슈의 하드웨어 키보드 판독 방침을 대체하고 선행 focus 재획득 결정과의 직교 관계를 원장이 소유 + 라이브러리 물리(foundation 1.7.3 writeable/editable 게이트·compose-ui 1.7.3 focus preview) 의존을 명시해 BOM 상향 시 재실측 의무를 남김 + "왜 진입하면 키보드가 안 올라오나 · 왜 하드웨어 키보드가 있어도 한 번 눌러야 하나 · 왜 회색을 누르면 키보드가 내려가는데 길게 누르면 아무 일도 없나 · 왜 비활성에서 방향키는 안 되고 Ctrl+Z 는 되나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0106](Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화.md) | wrap 경계 커서 affinity 축 도입 | Accepted | 2026-09-17 | 커서 | 실질 대안 3개(커서 필드 / 질의 인자 전용 / 축 미도입 clamp 유지) + 커서 조립·비교·질의 표면 전량에 걸려 되돌리기 비쌈 + "커서에 세 번째 필드를 왜 얹었나"·"왜 저장하지 않나"·"왜 질의 인자에 기본값이 없나" 는 6개월 뒤 다시 제기될 질문 + 외부 선례 4종(CodeMirror assoc · VS Code PositionAffinity · Gecko CaretAssociationHint · Flutter TextAffinity)과의 정렬 근거를 원장이 소유 |
| [ADR-0107](Decisions/ADR-0107-affinity정의역의페이지fit경계포함.md) | affinity 정의역의 페이지 fit 경계 포함 | Accepted | 2026-09-17 | 커서 | 실질 대안 2개(wrap 경계 한정 / 페이지 fit 포함)이고 **조사 권장(한정)의 사용자 역전** + 승인된 규약(ADR-0037 4항 경계 수렴)을 다시 여는 결정 + 표시 페이지 산출이 축에 의존하게 되는 계약 변경이라 되돌리기 비쌈 + "왜 좁은 형상 때문에 불변식 위반 검출 지점의 위험을 감수했나" 는 6개월 뒤 재론될 질문 |
| [ADR-0108](Decisions/ADR-0108-시각라인caret상한의endCharOffset승격.md) | 시각 라인 caret 상한의 `endCharOffset` 승격 | Accepted | 2026-09-17 | 텍스트 레이아웃 · 측정, 커서 | 실질 대안 2개(상한 유지 + 축 병존 / 상한 승격)이고 모듈 횡단 산출 계약(레이아웃 질의 ↔ 편집 불변식)이며 선택 끝점이 한 글자 넓어지는 사용자 가시 귀결 동반 + 선행 두 결정의 상한 조항을 부분 대체하므로 범위가 원장에 기록되어야 함 |
| [ADR-0109](Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) | 소프트 키보드 하강의 IME 세션 즉시 종료와 서식 표면의 IME 중립화 | Accepted · 부분 대체 → [ADR-0119](Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) · [ADR-0152](Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) · [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) | 2026-09-18 | IME · 키보드 입력, 색상 팔레트 | 실질 대안 5축(하강 처분 3개 — 무관측 / 유예 타이머 / 즉시 종료 · 일시 하강 처분 4개 — 문맥 신호 / 유예 흡수 / 앱이 재표출 / 원천 제거 · 앱 이탈 2개 · 색상 코드 필드 소재 3개 · 편집형 필드 종료 시점 3개) + 선행 결정의 트리거 집합을 **부분 대체**하므로 범위가 원장에 기록되어야 함 + 세션·캐럿·선택·키 배달·별도 창 속성이 한 규칙 집합에 묶여 되돌리기 비쌈 + 서식 표면의 IME 중립을 계약으로 세워 UI 조립·Rendering(caret)·Text Editor(선택 소거) 를 가로지르는 모듈 횡단 규약 + "왜 뒤로 가기를 누르면 커서가 사라지나 · 왜 드롭다운·팔레트에서는 안 사라지나 · 왜 색상 코드를 칠 때만 선택이 풀리나 · 왜 여백을 고치고 나면 키보드가 안 돌아오나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0110](Decisions/ADR-0110-파괴적명령대상의표시페이지산출이affinity를따름.md) | 파괴적 명령 대상의 표시 페이지 산출이 affinity 를 따름 | Accepted · 부분 대체 → [ADR-0165](Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) · [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-18 | 페이지 명령, 커서 | 실질 대안 2개(축을 따른다 / 두 소비자에서 Downstream 정규화)이고 **파괴적·비가역 명령의 대상**(이미지가 들어가는 장 · 지워지는 장)이 바뀌는 UX 정책 + 선행 결정(ADR-0107)이 스스로 범위 밖으로 남긴 소비자 처분의 확정 + "왜 페이지 경계에서 이미지가 앞 장에 들어가나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0111](Decisions/ADR-0111-커서값동등확장의목표X슬롯흡수.md) | 커서 값 동등 확장의 목표 X 슬롯 흡수 | Accepted | 2026-09-18 | 커서 | 실질 대안 2개(흡수 / 슬롯 비교만 축 무감으로 좁힘) + 선행 결정(ADR-0062)의 "수용된 이탈" 조항을 **부분 대체**하므로 범위가 원장에 기록되어야 함 + "왜 같은 자리를 다시 찍었는데 열이 초기화되나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0112](Decisions/ADR-0112-퇴화구성upstreamcaretX의본문폭초과수용.md) | 퇴화 구성 upstream caret X 의 본문 폭 초과 수용 | Accepted | 2026-09-18 | 텍스트 레이아웃 · 측정, 커서 | 실질 대안 3개(수용 / caret X clamp / 정의역 제외) + 좌표 SSoT 에 조건 분기를 들일지의 횡단 규약 판단이며 퇴화 구성 선례(ADR-0096·ADR-0102)와의 정합이 근거 + "왜 caret 이 본문 밖에 서나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0113](Decisions/ADR-0113-편집형필드focus중앵커열기확정과색상코드필드유효값즉시확정.md) | 편집형 필드 focus 중 드롭다운 앵커 열기의 편집 중 값 확정과 색상 코드 필드의 유효값 즉시 확정 | Accepted · 부분 대체 → [ADR-0119](Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) · [ADR-0268](Decisions/ADR-0268-HOME탭앵커열기의줄간격칸편집중값제자리확정.md) | 2026-09-18 | focus · 편집형 필드, 색상 팔레트 | 실질 대안 4축(앵커 열기 3개 — 자기 탭 focus 보유 시만 해제 / 확정 트리거 아님 확정 / 유예 확정 · 적용 범위 2개 · 색상 코드 확정 시점 2개 · 선행 결정과의 관계 3개) + 서식 표면 편집형 필드의 확정 시점을 계약으로 세우는 모듈 규약이라 되돌리기 비쌈 + 선행 결정(ADR-0109)과 정의역이 다른 병립 관계를 원장이 소유 + "왜 드롭다운을 열면 값이 확정되나 · 왜 글꼴 크기 메뉴는 아닌가 · 왜 색상 코드는 완료를 안 눌러도 반영되나 · 왜 도형 색을 코드로 고치면 되돌리기가 여러 번인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0114](Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md) | 텍스트 선택 핸들 드래그 확장 모델과 드래그 중 컨텍스트 메뉴의 프레임 게이트 | Accepted · 부분 대체 → [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 2026-09-18 | 텍스트 선택 | 실질 대안 4축(진입점 2개 · 크기 기준 2개 · 드래그 중 메뉴 3개 · 교차 2개) + 제스처 판정기의 종결 셀을 진행 상태로 바꾸는 계약 변경이라 되돌리기 비쌈 + 판정(Gesture)·역할 정렬 명령(Text Editor)·핸들 레이어(Rendering)·메뉴 게이트(UI 조립) 모듈 횡단 + "왜 명령이 둘인가 · 왜 길게 누르기 메뉴가 손을 뗄 때 뜨나 · 왜 영-길이 프레임에 드래그가 안 끝나나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0115](Decisions/ADR-0115-비collapsed텍스트선택성립시element선택대칭해제.md) | 비어 있지 않은 텍스트 선택이 성립하면 요소 선택을 해제하는 대칭 규칙 | Accepted | 2026-09-18 | 텍스트 선택, 도형 · 이미지 조작 | 실질 대안 2개(현행 유지 / 대칭 규칙) + 텍스트·요소 선택 상호 배제라는 모듈 횡단 불변식의 방향 확정 + 세션 축 아래 도달 경로가 없는데도 두는 이유("왜 있는데 안 보이나")는 6개월 뒤 다시 제기될 질문 |
| [ADR-0116](Decisions/ADR-0116-더블탭트리플탭텍스트단위선택escalation과단일tap즉시배치재판정.md) | 더블탭·트리플탭 텍스트 단위 선택(escalation) | Accepted · 부분 대체 → [ADR-0290](Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) | 2026-09-18 | 텍스트 선택 | 실질 대안 4축(포함 여부 2개 — 조사 권장 역전 · 단위 사상 3개 · 글자 위 게이트 2개 · 단일 tap 시간 모델 2개) + 판정기 입력 어휘(탭 횟수)와 도메인 명령·경계 산식을 함께 여는 모듈 횡단 + 단어 경계 위임 결정(ADR-0073)의 문장 확장이라 되돌리기 비쌈 + "왜 더블탭이 단어가 아니라 문장인가 · 왜 첫 tap 을 기다리지 않나 · 왜 여백을 세 번 두드려도 문단이 안 잡히나 · 왜 판정기가 시간을 모르나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0117](Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리.md) | 텍스트 선택 드래그의 뷰포트 가장자리 자동 스크롤 | Accepted · 부분 대체 → [ADR-0120](Decisions/ADR-0120-가장자리자동스크롤tick의시각을주입시계의실경과로.md) | 2026-09-18 | 텍스트 선택, 뷰포트 · 화면 배치 | 실질 대안 5축(포함 여부 2개 — 조사 권장 역전 · 기제 2개 · 밴드·속도 3개 · 활성 조건 3개 · 추종 규칙과의 문서 형태 2개) + **기준점 이동**("선택 활성 중 뷰포트 정지" 관측 사실의 변경 — 커서 추종 결정군 ADR-0071·0072·0075 와 병립, 무대체) + 판정기 의도 산출 밖의 유일한 어댑터 뷰포트 write 경로(ADR-0014 경계의 예외)를 원장이 소유해야 함 + "왜 선택 중인데 화면이 흐르나 · 왜 밴드 안에서 시작하면 안 흐르나 · 왜 판정기가 tick 을 모르나 · 왜 dp/s 인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0118](Decisions/ADR-0118-IME세션활성전이의지연focus요청과편집재개tap의서식의도보존.md) | IME 세션 활성 전이의 지연 focus 요청과 편집 재개 tap 의 서식 의도 보존 | Accepted | 2026-09-18 | IME · 키보드 입력 | 실질 대안 6축(하강 처분 2 + 기각 선례 · 원천 제거 형태 3 · 적용 범위 2 · 서식 의도 2 · 규칙 변경 형태 5 + 별도 이슈 후보 1 · 선택 범위 즉시 적용은 범위 밖) + "세션 활성 ⇒ 문서 IME 필드 focus" 불변식 · 명령 어휘 필드 · 서식 의도 해제 정책 예외를 계약으로 세우는 모듈 횡단 규약이라 되돌리기 비쌈 + 선행 결정 3건(ADR-0022·0109·0113)과의 해석·확장·병립 관계를 원장이 소유 + "왜 tap 콜백이 focus 를 요청하지 않나 · 왜 HEX 색이 tap 뒤에도 살아남나 · 왜 long-press 는 아닌가 · 왜 Bold 도 살아남나 · 왜 여백을 고치면 사라지나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0119](Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) | 편집형 claim 획득의 문서 선택 보존과 색상 코드 유효값의 선택 범위 즉시 적용 | Accepted · 부분 대체 → [ADR-0152](Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) | 2026-09-18 | focus · 편집형 필드, 색상 팔레트, 텍스트 선택 | 실질 대안 4축(선택 범위 즉시 적용 여부 2 + 별도 이슈 후보 1 · 적용 범위 2 · 해제 관측 형 2 · caret 1회성 신호 처분 2) + 선행 결정 2건(ADR-0109·0113)의 부분 대체 범위를 원장이 소유 + "세션 비활성 ∧ 양보 0 ⇒ 선택 collapsed" 선택 소거 불변식을 바꾸는 모듈 규약이라 되돌리기 비쌈 + "왜 색상 코드 필드에 들어가도 선택이 안 접히나 · 왜 여백 필드도 그런가 · 왜 되돌리면 선택이 접히나 · 왜 뒤로 가기가 두 번인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0120](Decisions/ADR-0120-가장자리자동스크롤tick의시각을주입시계의실경과로.md) | 가장자리 자동 스크롤 tick 의 Δt 시각을 주입 시계의 실 경과로 | Accepted | 2026-09-20 | 텍스트 선택 | 실질 대안 3개(명목 Δt 유지 / 주입 시계의 실 경과 / vsync 프레임 발화) + 실기기 계측(실 tick 주기 10~11 ms · 8 Hz +30 ms 정지 → 실효 속도 59~64 %)이 선행 결정의 Driver "시간당 이동량은 트리거 빈도와 무관" 을 깨뜨린 데 대한 정정 + 사용자 확정 상수 1,500 dp/s 의 체감이 달라지는 UX 사안 + 선행 결정(ADR-0117) 적분 항의 부분 대체 범위를 원장이 소유 + "왜 tick 상한은 8 ms 인데 한 스텝이 8 ms 분이 아닌가 · 왜 시계를 인자로 주입하나 · 왜 vsync 발화로 옮기지 않았나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0121](Decisions/ADR-0121-그리기지우기drag경로의ownerband구속과이탈프레임skip.md) | 그리기·지우기 drag 경로의 owner band 구속 | Accepted · 부분 대체 → [ADR-0127](Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트.md) | 2026-09-21 | 손글씨 · 그리기 | 실질 대안 3개(이탈 프레임 skip / owner-local 무clamp 연장 / 포인터 page 추종·획 분할) + 모듈 횡단 규약(Handwriting `LiveStrokeState.points`·Shape `LiveShapeState.end` 의 좌표계를 입력 어댑터가 보장하는 호출자 규약 + 지우개 시각 커서 선행 결정과 지우기 프레임 집합의 일치) + "왜 획이 page 경계에서 멈추나 · 왜 지우개가 다른 page 를 안 지우나 · 왜 재진입 점이 경계점에서 곧장 이어지나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0122](Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md) | 선택 element 의 page-agnostic 조작 도달성 | Accepted · 부분 대체 → [ADR-0172](Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) | 2026-09-21 | 도형 · 이미지 조작 | 실질 대안 2축(본체 판정 3개: page-agnostic / owner band 한정 / 첫 선택까지 unclamped · 첫 선택 처분 3개: 페이지 사각형 한정 / 무접촉 / unclamped) + 모듈 횡단 규약(어댑터 판정 좌표계 · `containsBody` 의 owner-local 전제 · 렌더 clip 정책과 조작 도달성의 관계) + 핸들 축 선행 확정(DOCUNOTE-213, 원장 미등재)의 소급 포함 + 가드 11 leg·Spec [계약] 문면과 결합해 되돌리기 비쌈 + "왜 잘려 보이지 않는 본체가 잡히나 · 왜 미선택 돌출부는 안 잡히나 · 왜 page 옆 빈 곳 tap 이 걸친 element 를 선택하지 않나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0123](Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) | 레이아웃 측정 정준 DPI 72f 채택과 측정·래스터 PaintPool 역할 분리 | Accepted | 2026-09-21 | 텍스트 레이아웃 · 측정 | 실질 대안 3개(72f / 160f / 화면 계열 고정값) + 분리 형상 대안(인스턴스 2벌 / 캐시 키 확장) + 모듈 횡단 규약 역전(Overview §5.1 "매체 차이는 DPI 스칼라 하나" → 측정 정준 DPI + 래스터 DPI 두 역할 — ADR-0099 옵션 C 기각 사유 중 'DPI 단일 권위 규약 변경' 만 의도적으로 수행, '래스터 확대·예산 미해소' 는 해당 없음을 Context 가 명시) + 되돌리기 비쌈(전 문서 줄바꿈 변경) + ADR-0039 재개봉 조건 발동에 따른 Supersede + "왜 72 인가 · 왜 인스턴스 2벌인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0124](Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택.md) | 텍스트 측정·래스터 Paint 의 선형 advance 채택 | Accepted | 2026-09-21 | 텍스트 레이아웃 · 측정 | 실질 대안 3개(기본 플래그 / 측정만 선형 / 측정·래스터 모두 선형) + 기준점 이동(정준 격자의 정의가 hinted 정수 px 에서 선형 advance 로 — PDF·썸네일 산출까지 바뀜) + 실기기 spike 실측 근거(8 조합 → 3 등급, LINEAR 단독이 필요충분) + 되돌림 경로 명시(SUBPIXEL 제거 → A + 글리프 배치) + "왜 LINEAR 인가 · 왜 SUBPIXEL 은 래스터만인가 · 왜 measureText 를 버렸나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0125](Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인.md) | 측정↔래스터 드리프트의 세그먼트 drawText 유지와 상한 봉인 | Accepted | 2026-09-21 | 텍스트 레이아웃 · 측정, 렌더링 층 | 실질 대안 3개(세그먼트 유지+봉인 / 글리프 단위 drawGlyphs 배치 / 캔버스 scale) + Renderer Spec §1.3·ADR-0099 옵션 C 기각 사유 보존(캔버스 scale 배제) + 120Hz 프레임 경로 무변경 + δ 상한(단독 글리프 ≤ 0.5px@280 · 도출식 0.03px/글리프 · 커닝 경계 항)의 가드 봉인 + "왜 drawGlyphs 로 안 갔나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0126](Decisions/ADR-0126-구문서의로드재레이아웃자동흡수와앱내무고지.md) | 구 문서의 로드 재-layout 자동 흡수와 앱 내 무고지 | Accepted | 2026-09-21 | 텍스트 레이아웃 · 측정, 문서 파일 · Library | 실질 대안 3개(무고지 / 앱 1회 고지 / 문서별 고지) + 자동 재저장 배제(dirty 규율) + wire 불변(ADR-0023 격자 정보 배제 기준 승계) + 사용자 시간(pre-release 모집단) + **ADR-0036 Consequences 보완**(cold 엔진 fit 어긋남 서술을 구 앱 산출 문서 한정으로 — 0036 본문 무수정, 0038 선례) + "왜 재저장 안 하나 · 왜 앱 안에서 고지하지 않나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0127](Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트.md) | 그리기 drag 의 owner 기준 연속 사상 | Accepted · 부분 대체 → [ADR-0168](Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) · [ADR-0172](Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) · [ADR-0309](Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 2026-09-21 | 손글씨 · 그리기, 도형 · 이미지 조작 | 실질 대안 3축(손글씨 3 — 무clamp 연장+clip / owner 사각형 clamp / skip 유지 · 도형 3 — 축별 clamp / 무clamp 연장+clip / 두 축 동결 · 시작 정의역 3 — 페이지 사각형 안 / X 절단 시작 / 커밋 시 가시성 필터) + 실기기 판정이 선행 결정(ADR-0121)의 그리기 항을 뒤집은 **부분 역전**(지우개 항 유효) + 모듈 횡단 규약(어댑터의 owner 기준 연속 사상 규칙 · Handwriting `LiveStrokeState.points`·Shape `LiveShapeState.end` 의 좌표계 전제 — page 밖 허용 / owner 사각형 clamp · Rendering 프리뷰 clip 의 rect 산출점을 committed clip 과 공유) + 시작 게이트가 텍스트 tap·element 첫 선택과 같은 페이지 사각형 술어·같은 여백 tap 처분(ADR-0105 정의역)을 쓴다는 결정 간 의존 + "왜 획은 page 를 넘어가고 도형은 붙나 · 왜 page 옆에서 시작이 안 되나 · 왜 밖으로 나간 잉크는 안 보이나 · 왜 지우개는 그대로인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0128](Decisions/ADR-0128-element선택chrome의화면dp고정과핸들겹침최근접판정.md) | element 선택 chrome 의 화면 dp 고정과 핸들 겹침 최근접 판정 | Accepted | 2026-09-22 | 도형 · 이미지 조작 | 실질 대안 3개(화면 dp 고정 / EMU 오프셋 확대 / 판정 순서 재배열) + 보이는 크기·잡히는 크기·회전 오프셋 세 값의 단위와 배율 결합식을 한 dp 원천으로 통합하는 모듈 횡단 규약(domain 판정 인자 · 어댑터 환산 · 렌더 chrome · 메뉴 gap) + ADR-0114 텍스트 핸들 dp 규약의 **부분 확장**(대체 아님)과 ADR 미등재 선행 결정(DOCUNOTE-199 고배율 hit 하한) 폐기 범위를 원장이 소유 + 불변식(오프셋 ≥ hit 반경 + 시각 반지름)·리터럴 재산정 결합으로 되돌리기 비쌈 + "왜 축소해도 핸들이 안 작아지나 · 왜 고배율에서 잡기 면적이 줄었나 · 왜 작은 도형은 본체가 안 잡히나 · 왜 메뉴 위아래 간격이 다른가 · 왜 겹치면 가까운 쪽인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0129](Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로.md) | 되돌림 지점의 산출 권위를 복원 전후 문서 identity diff 로 | Accepted · 부분 대체 → [ADR-0142](Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선.md) | 2026-09-22 | Undo · Redo | 실질 대안 3개(복원 커서 / 이력 항목 각인 / 전후 diff) + 되돌리기 비쌈(각인안은 Undo 스냅샷 자료형·push 시그니처라는 계약 표면) + 모듈 횡단(domain→application→presentation 단방향 신호) + 비텍스트 항목을 커서 경로로는 원리적으로 덮을 수 없다는 구조적 근거 + 조합 취소(IME composing cancel) 제외라는 정의역 한정 + "왜 이력 항목에 각인하지 않았나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0130](Decisions/ADR-0130-UndoRedo프레임의뷰포트배치소유를커서추종에서되돌림노출로이전.md) | Undo·Redo 프레임의 뷰포트 배치 소유를 커서 추종에서 되돌림 노출로 이전 | Accepted · 부분 대체 → [ADR-0202](Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) | 2026-09-22 | Undo · Redo | 실질 대안 2개(단일 경로 / 이원 경로) + 커서 추종 명세 `[계약]` 문면 개정을 수반(발화 문장 교체 + 무동작 규칙 말미 추가 + 신설 절) + ADR-0105 가 진술한 거동은 보존하되 그 **소유 경로**가 바뀜 + ADR-0117 정의역 분리 선례의 연장 + 기준점 이동(지금까지 조용하던 비텍스트 되돌림이 화면을 움직임) + ADR-0076 미해소 구간의 명시 수용 + "왜 Undo 프레임에서 추종을 껐나 · 왜 도형 모드에서도 움직이나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0131](Decisions/ADR-0131-되돌림강조의채움페이드형상과시간축Layer소유.md) | 되돌림 강조의 채움·페이드 형상과 시간 축 Layer 소유 | Accepted | 2026-09-22 | Undo · Redo | 실질 대안 3개(이산 소멸 / 채움+페이드 / 아웃라인 펄스) + 시간 축 기제 대안 2개(프레임 클록+순수 곡선 / 프레임워크 애니메이션 API) + 사용자 가시 정책 + 캔버스 Layer 트리에 시간 축 자산이 **처음** 들어와 이후 유사 자산의 검증 규율 기준점이 됨 + 120Hz 예산과 결선된 판단 + ADR-0028 이 철회한 격리를 재부여하지 않는다는 결정 간 의존 + 연타 취소·재시작 규약(잔여 알파 미승계) + "왜 프레임워크 애니메이션이 아닌가 · 왜 격리 layer 를 안 줬나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0132](Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | overlay 겹침 순서의 겹침 층 모델 | Accepted | 2026-09-23 | 도형 · 이미지 조작, 손글씨 · 그리기 | 실질 대안 3개(zOrder 값 = 층 / type 도출 / 리스트 분할) + 한 칸 대안 3개 + 전이 적용 지점 대안 3개 + domain·렌더·hit·wire writer 정책 횡단 + 구 문서 겹침 변화(손글씨 상승, 무고지 — ADR-0126 준용)로 되돌리기 비쌈 + `.dnote` 호환 분류(bump 없음)의 선례 + "왜 zOrder 가 0/1 뿐인가 · 왜 이미지를 손글씨 위로 못 올리나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0133](Decisions/ADR-0133-첫선택hit의합성역순과선택가능후보한정.md) | 첫 선택 hit 의 합성 역순과 선택 가능 후보 한정 | Accepted | 2026-09-23 | 도형 · 이미지 조작 | 실질 대안 2개(손글씨 가림막 / 선택 가능 후보 한정) + 합성 순서와 다른 사용자 가시 거동 + 손글씨 선택 기능 도입 시 개정 지점 + "왜 손글씨 위를 tap 했는데 아래 이미지가 잡히나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0134](Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 흐름 횡단 텍스트 선택의 개방과 범위 편집의 흐름별 구간 처리 | Accepted | 2026-09-23 | 텍스트 선택, 텍스트 편집 명령 | 실질 대안 3개(구조 보존·비접합 / 빈 중간 페이지 제거 / 접합) + 선택 차단 처분 대안 2개(플래그 전환 / 철거) + 흐름 격리 불변식의 적용 범위(변이 명령은 흐름을 잇지 않는다)를 범위 편집까지 확정하는 모듈 횡단 규약 + 되돌리기 비싼 사용자 가시 UX(페이지 존치·빈 줄 잔존) + ADR-0063·0086·0087·0114 부분 대체 + "왜 지웠는데 페이지가 안 붙나 · 왜 잘라 붙이면 원래대로 안 돌아오나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0135](Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) | 선택 중 페이지 단위 비파괴 명령의 대상 | Accepted · 부분 대체 → [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 2026-09-23 | 페이지 설정, 페이지 명령, 텍스트 선택 | 실질 대안 3개(커서 소유 / 선택 시작점 소유 / 걸친 전 페이지 일괄) + 사용자 확정 규약(ADR-0090 적용 형태 1항)의 대상 정의를 선택 국면에서 개정 + 여백·용지 의도 채널 재판정 기준(ADR-0034·0091) 동반 개정 + ADR-0093 선택 인지 기준점의 비파괴 명령 확장 + "왜 선택 중 LAYOUT 이 커서가 아닌 장을 보여 주나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0136](Decisions/ADR-0136-전체선택의걸친시각페이지전구간확장.md) | 전체 선택의 걸친 시각 페이지 확장 | Accepted | 2026-09-23 | 텍스트 선택 | 실질 대안 4개(현행 한 장 / 문서 전체 / 점진 확장 / 걸친 장 전부 — 사용자 제시안) + 발동 기준 대안 2개(흐름 횡단 / 시각 페이지 2장 이상) + 한 흐름 안 두 장 선택의 전체 선택 거동이 시작 장 축소에서 두 장 확장으로 바뀌는 **기준점 이동** + 명령 semantics(domain 합성 지점)·메뉴 활성 술어(application)·키·메뉴(presentation)를 가로지르는 규약 + ADR-0088(결정 C·2항 국면 한정·6항·Consequences)·ADR-0093(전체 선택 범위 산출 부분) 부분 대체 + "왜 여러 장을 걸친 뒤 전체 선택하면 걸친 장이 다 잡히나 · 왜 흐름 경계를 기준으로 삼지 않았나 · 왜 다시 눌러도 문서 전체로 안 가나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0137](Decisions/ADR-0137-선택중새페이지첫문단서식원천은선택시작점.md) | 선택 중 새 페이지 삽입의 첫 문단 문자 서식 원천 | Accepted | 2026-09-23 | 페이지 명령, 텍스트 편집 명령 | 실질 대안 2개(커서 기준 유지 / 선택 시작점) + 툴바 표시 일치(ADR-0041 승계 근거)와 선택 중 기준점 단일화(ADR-0135) 사이의 원칙 우선순위 선택 + 한 흐름 안 선택에서도 새 페이지 첫 입력 서식이 바뀌는 사용자 체감 **기준점 이동** + ADR-0135 4항이 별도 결정으로 넘긴 축의 종결(ADR-0041·ADR-0086 과의 관계를 원장이 소유 — 대체 없음) + "왜 새 페이지 첫 글자 서식이 커서가 아니라 선택 시작 글자에서 오나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0138](Decisions/ADR-0138-0자되돌림대상의측정폭caret줄밴드와미해상침묵.md) | 0 자 텍스트 되돌림 대상의 기하 해상 | Accepted | 2026-09-23 | Undo · Redo | 실질 대안 4개(페이지 본문 승격 / caret 줄 × 본문 폭 / 고정 폭 / 측정 폭 × caret 줄) + 문자 그대로의 이전 레이아웃 rect 안 기각(좌표 세대 혼합) + 잔여 처분 대안 2개(침묵+채록 / 페이지 폴백 — fail-loud vs fail-soft 원칙) + 도메인 계약(문단 범위가 사라진 텍스트 운반)과 레이아웃 공개 질의 신설로 되돌리기 비쌈 + domain·layout·합성층 횡단 + "왜 이전 레이아웃 rect 를 안 썼나 · 왜 모르면 아무 데도 안 가리키나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0139](Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유.md) | 되돌림 강조 형상의 element 종류별 정책과 표시 기하의 합성층 소유 | Accepted · 부분 대체 → [ADR-0141](Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지.md) · [ADR-0203](Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) | 2026-09-23 | Undo · Redo | 실질 대안 4개(전부 외접 사각형 / 전부 회전 사각형 / 종류별 정책 / 사각형 + 시각 완화) + 도메인 계약 형태 변경(사각형 → element)으로 되돌리기 비쌈(되돌리면 도메인이 표시 rect 를 고르는 층위 혼입 재발) + 도메인·합성층·Shape·Handwriting 횡단 + 매체 격리 판정(renderer 재사용 ≠ 파이프라인 진입) + "왜 강조가 사각형이 아닌가 · 왜 합성층이 renderer 를 부르나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0140](Decisions/ADR-0140-텍스트되돌림대상의실제로바뀐문자범위하나와사라진조각.md) | 텍스트 되돌림 대상의 입도 | Accepted | 2026-09-23 | Undo · Redo | 실질 대안 4개(문단 단위 유지 / 문자 단위 단일 범위 / 줄 단위 반올림 / 문자 단위 다중 범위) + 도메인 산출 알고리즘(구분자 포함 한 열의 공통 앞·뒤 제거)과 운반값 의미(사라진 조각)·폴백 정의역이 함께 바뀌어 되돌리기 비쌈 + domain·합성층 횡단 + ADR-0138 폴백의 정의역 확장(무수정 — 대체 없음) + "왜 문단 전체가 아닌가 · 왜 떨어진 편집은 덮는 범위인가" 는 6개월 뒤 다시 제기될 질문. 글자가 바뀌지 않는 문단 분할·병합의 범위 처리는 고정하지 않음(명세 소관) |
| [ADR-0141](Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지.md) | 도형 renderer 의 선 폭 여유 입력 | Accepted | 2026-09-23 | Undo · Redo, 도형 · 이미지 조작 | 실질 대안 2개(renderer 선 폭 여유 입력 / 화살촉 산식 공유 함수 + 강조 쪽 화살표 분기) + ADR-0139 3항 일부(인터페이스 비확장)의 역전 — 부분 대체 + 공개 인터페이스 시그니처 변경이라 되돌리기 비쌈 + Rendering·Shape 횡단 + 폭 종속 기하의 단일 권위 판단 + "왜 렌더 호출이 여유를 받나 · 왜 폭을 바꾼 스타일 사본이 아닌가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0142](Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선.md) | 되돌림 대상 선택의 문서 전역 식별과 비구조 항목의 요소 우선 | Accepted · 부분 대체 → [ADR-0164](Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md) | 2026-09-23 | Undo · Redo | 실질 대안 3개(문서 순서 첫 대상 유지 / 모든 항목 요소 우선 / 비구조 항목만 요소 우선) + 표시 자리 운반 형식(EphemeralPage 식별자 기각 — ADR-0129 축) + ADR-0129 의 다중 변경 문장 부분 대체 + 대상 모델 필드 신설로 되돌리기 비쌈 + domain·합성층 횡단 + "왜 격상 되돌림은 획을 먼저 보나 · 왜 페이지 삭제에서는 아닌가 · 왜 식별자 대신 순번인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0143](Decisions/ADR-0143-명령dispatch본문의동기완주계약과비동기전환여지폐기.md) | 명령 dispatch 본문의 동기 완주 계약 | Accepted | 2026-09-24 | 아키텍처 · 기반 기술 | 실질 대안 3개(동기 완주 계약 + mode 단독 게이트 / 비동기 내성 게이트 + 전환 여지 존치 / 명시 커밋 신호) + 의존처 7곳 횡단 — 되돌리면 IME 관측 · 재바인딩 · 추종 마크 · 선택 표면 · 조작 layer 를 함께 재설계 + ADR-0066 (−) 항의 재검토 조건을 닫음 + "왜 dispatch 에 suspend 를 넣으면 안 되나 · 왜 조작 layer 게이트에 대기가 없나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0144](Decisions/ADR-0144-단위테스트클래스당JVM격리와외부워치독hang상한.md) | 단위 테스트 클래스당 JVM 격리와 외부 워치독 hang 상한 | Superseded → [ADR-0313](Decisions/ADR-0313-단위테스트JVM재사용과원인테스트검사.md) | 2026-09-24 | 테스트 체계 | 실질 대안 3개(격리: 단일 JVM / 배치 fork / 클래스당 fork) + 상한 기제 2개(외부 워치독 / JVM 내부 수명 상한) + 2025-10-30 `forkEvery` 제거를 되돌려 6개월 뒤 이유를 묻게 될 결정 + 전 테스트 실행 경로의 실행 모델(되돌리면 샌드박스 정적 상태 누수 연쇄 재발) |
| [ADR-0145](Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) | 폭이 다른 페이지의 가로 중심축 정렬과 페이지 원점 2D 단일 권위 | Accepted · 부분 대체 → [ADR-0162](Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환.md) · [ADR-0202](Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) · [ADR-0310](Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 2026-09-25 | 뷰포트 · 화면 배치 | 실질 대안 4축(가로 배치 기하 3개 — 문서 최대 폭 중심축 / 뷰포트 폭 기준 / 화면 중앙 부유 · 원점 표현 2개 — 2D 단일 / 가로 스칼라 추가 · 최대 폭 변화 시 기준점 2개 — 좌단 / 중심축 · 뷰포트 이동 시 가로 처분 3개 — 보존 / 세 경로 가로 최소 이동 / 페이지 점프만) + 사용자 확정 규약(ADR-0090 적용 형태 3항 가로 배치)의 부분 역전 + 렌더·입력 역변환·요소 재귀속·뷰포트 재-clamp 를 가로지르는 좌표 규약이라 되돌리기 비쌈 + "왜 좁은 페이지가 가운데 오나 · 왜 확대 중 용지를 바꿔도 다른 페이지가 안 움직이나 · 왜 점프해도 좁은 페이지가 가로로 안 따라오나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0146](Decisions/ADR-0146-사용자설정영속계층의typedDataStore채택과문서저장경계밖앱전역설정파일.md) | 사용자 설정 영속 계층 | Accepted | 2026-09-25 | 아키텍처 · 기반 기술, 색상 팔레트 | 실질 대안 3개(DataStore / 기존 원자 쓰기 + JSON / SharedPreferences) + 하위선택 3축(아티팩트 · 형식 · 스코프) + 되돌리기 비쌈(첫 신규 영속 라이브러리 · 디스크 형식 · 앱의 두 번째 원자적 쓰기 경로) + 모듈 신설(후속 사용자 설정이 인용할 기준점) + "왜 DataStore 인가 · 왜 `library/` 밖인가 · 왜 백업에 들어가나 · 왜 테스트가 DI 재시작 전에 앱 스코프를 취소하나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0147](Decisions/ADR-0147-색상팔레트최근사용색의절닫힘기록과앱전역RGB목록.md) | 색상 팔레트 최근 사용 색 | Accepted · 부분 대체 → [ADR-0152](Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) · [ADR-0173](Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) | 2026-09-25 | 색상 팔레트 | 실질 대안 4축(기록 시점 3 · 공유 범위 3 · 개수 3 · 기록 대상 2) + ADR-0021 이 이연한 선택지의 수행이라 원장이 연결을 소유 + 기록 지점을 트리거 열거가 아닌 절 소멸 한 사건에 결속한 구조 규칙 + "왜 만든 색이 바로 안 보이나 · 왜 여러 색을 만들었는데 하나만 남나 · 왜 팔레트에 있는 색은 안 뜨나 · 왜 형광펜에도 같은 색이 뜨나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0148](Decisions/ADR-0148-UI조립Spec단일2부구성과화면행동계약의기능Spec귀속.md) | UI 조립 Spec 의 단일 2부 구성과 화면 행동 계약의 기능 Spec 귀속 | Accepted | 2026-09-25 | 문서 체계 | 실질 대안 3개(단일 2부 / 두 Spec / editor Spec 흡수) + 화면 계약 귀속 2개(기능 Spec / 조립 Spec) + 모듈 횡단 규약(어느 Spec 이 화면 행동 계약을 소유하는가 — 새 기능 화면에도 적용) + "왜 Navigation Spec 이 따로 없나 · 왜 Library 화면 계약이 Library Spec 에 있나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0149](Decisions/ADR-0149-제스처판정규칙의제스처Spec소유와어댑터상주판정공시.md) | 제스처 판정 규칙의 제스처 Spec 소유와 어댑터 상주 판정 공시 | Accepted | 2026-09-25 | 문서 체계, 입력 제스처 공통 | 실질 대안 3개(전면 유지 + 위임 / 판정 규칙만 이관 / 전면 이관) + 표현 하위선택 2축(전이표 소유 · 도달성 공시) + 모듈 횡단 규약(판정 규칙의 거처 — 제스처 · UI 조립 · editor 세 Spec 의 경계) + 되돌리면 KDoc 재앵커와 editor 절 재작성이 따르는 비싼 결정 |
| [ADR-0150](Decisions/ADR-0150-Library항목수정시각의갱신사건.md) | Library 항목 수정 시각의 갱신 사건 | Accepted | 2026-09-25 | 문서 파일 · Library | 실질 대안 3개(mtime 관례 / 이름 변경 포함 / 미결정) + 카드 "수정일" · "최근 수정 우선" 정렬의 의미를 정하는 UX 정책 + 편집 저장 회귀를 고치는 결함 작업의 완료 기준이라 되돌리기 비쌈 + "왜 이름 변경이 수정일을 바꾸나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0151](Decisions/ADR-0151-최근사용색행의좁은터치슬롯과팝업폭고정.md) | 색상 팔레트 최근 사용 색 행의 좁은 터치 슬롯 | Accepted | 2026-09-27 | 색상 팔레트 | 실질 대안 3개 + 변형 1(카드 가변 폭 / 6칸 고정 폭 / 최근 행 슬롯 축소 / 그리드 6열) + 색 표면 전종의 접근성 계약(ADR-0020 1항 · 수용 비용 1)을 한 행에 한해 부분 대체하므로 범위가 원장에 기록되어야 함 + "왜 최근 행만 스와치가 작고 붙어 있나 · 왜 팝업이 넓어지지 않나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0152](Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) | 커스텀 색 편집 팝업과 닫힐 때만 기록 | Accepted · 부분 대체 → [ADR-0174](Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md) | 2026-09-27 | 색상 팔레트 | 실질 대안 9축(편집기의 자리 3 — 인라인 + 재선택 폐기 / 화면 안 차단층 / 편집 팝업 · 구성 2 · 적용 시점 3 · 바깥 tap 2 · 닫힌 뒤 세션 2 · 일시정지 2 · 배치 3 + 뒤집힘 2 · 하단 여백 2 · 바깥 판정 시점 3 · 자동 focus 2) + 선행 결정 3건(ADR-0109 · 0119 · 0147)의 부분 대체 범위를 원장이 소유 + 기록 규칙이 Spec [계약] · 가드 · 실기기 기대값에 결속되어 되돌리기 비쌈 + "왜 편집기가 팝업이고 확인 · 취소가 없나 · 왜 닫힐 때만 기록하나 · 왜 팝업이 트리거를 덮나 · 왜 키보드 간격이 여백과 다른가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0153](Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) | 색상 팔레트 두 팝업의 창 모달과 팔레트 IME 중립 철회 | Accepted · 부분 대체 → [ADR-0173](Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) | 2026-09-27 | 색상 팔레트, focus · 편집형 필드 | 실질 대안 다축(모달 범위 2 · 세션 종료 통로 2 · 카드 교체 2 · 양보 중 하강 2 · 창 형식 4 · 키보드 가림 기제 3 · frame 정합 4 · 첫 relayout 위치 4 · 시스템 바 6 · dim 표출 시점 2 · dim 알파 2 · 전이 2) + 서식 표면 IME 중립 계약(ADR-0109)의 부분 역전과 focus 무보유 원칙(ADR-0078) · 편집형 양보 규약(ADR-0022) · 비활성 전이(ADR-0105)의 부분 대체 — Toolbar · Editor 세션을 가로지르는 모듈 횡단 규약 + 창 형상 가드 · 소스 게이트 · 실기기 기대값이 함께 움직여 되돌리기 비쌈 + 라이브러리 · 플랫폼 창 관리자 성질에 기대어 상향 시 재실측 의무를 남김 + "왜 팔레트를 열면 키보드가 내려가고 선택이 접히나 · 왜 이 창만 focus 를 갖나 · 왜 대화상자 창에 속성을 일곱이나 거나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0154](Decisions/ADR-0154-마지막뷰포트위치의앱로컬항목별사이드카영속과위치전용복원.md) | 마지막 뷰포트 위치의 앱 로컬 항목별 사이드카 영속과 위치 전용 복원 | Accepted | 2026-09-27 | 뷰포트 · 화면 배치 | 실질 대안 다축(저장 위치 2 — 앱 로컬 / `.dnote` 내부 · 앱 로컬 그릇 3 · 복원 범위 2 · 커서 3) + `.dnote` wire · 도메인 모델 · 앱 로컬 파일 계약에 결속되어 되돌리기 비쌈 + Library · Rendering · UI 조립 횡단 + "왜 배율은 돌아오지 않나 · 왜 내보낸 사본은 처음부터 · 왜 커서는 문서 처음인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0155](Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md) | 잔여 재생성 경로에서 뷰포트 위치를 재열기와 같은 영속 경로로 복원 | Accepted | 2026-09-27 | 뷰포트 · 화면 배치 | 결정 역전(부분 — ADR-0055 가 수용된 성질로 둔 뷰포트 위치 리셋) + 실질 대안 3(단일 영속 경로 / Saved State 별도 경로 / 재생성 제외 분기) + 단일 Activity 의 재생성 보장 범위라 전 화면 횡단 |
| [ADR-0156](Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정.md) | 사용자 변형 래치가 거짓인 구간의 기준 변환은 초기 배치 반영 여부로 가른다 | Accepted | 2026-09-27 | 뷰포트 · 화면 배치 | 실질 대안 4(재산출 유지 / 앵커 1회 소비 / 문서 변경마다 재commit / 초기 배치 반영 판정) + 세 writer 가 공유하는 기준 변환 계약(Renderer · UI 조립 횡단) + "래치가 거짓인데 왜 현재 변환이 기준인가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0157](Decisions/ADR-0157-PageElement종류분기의포괄갈래금지와종류집합트립와이어.md) | PageElement 종류 분기의 포괄 갈래 금지와 종류 집합 트립와이어 | Accepted | 2026-09-27 | 도형 · 이미지 조작, 아키텍처 · 기반 기술 | 실질 대안 3(문서만 / 거동 무변경 가드 / 조작 경로 레지스트리 리팩터) + 종류 분기 전반(domain · data · application · presentation)의 모듈 횡단 규약 + "왜 element 종류는 OCP 레지스트리가 아닌가" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0158](Decisions/ADR-0158-element종류추가절차지식의가이드소유와유지트리거.md) | element 종류 추가 절차 지식의 How-to 가이드 소유와 유지 트리거 | Accepted | 2026-09-27 | 문서 체계 | 실질 대안 소유 3 + 기각 후보 1(Overview 목록 / Guidelines 가이드 / KDoc 목록 / 관련 Spec) · 유지 2(트리거 행 / 없음) + 문서 위계 · 트리거 표 횡단 + "왜 체크리스트가 Spec 이 아니라 Guidelines 에 있고 트리거 행이 있는가" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0159](Decisions/ADR-0159-테스트규범정본의Wiki테스트전략문서소유와에이전트문서의한줄규칙링크.md) | 테스트 규범의 정본은 Wiki 테스트 전략 문서 | Accepted · 부분 대체 → [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | 2026-09-29 | 테스트 체계 | 실질 대안 2(Wiki 정본 + 에이전트 쪽 한 줄 규칙 / 에이전트 쪽 정본 + Wiki 파생본 — Wiki 정본 · 에이전트 무접촉은 두 정본 방치) + 에이전트 정의 · skill · 워크플로 문서와 Wiki QA 문서를 가로지르는 규범 소유 규약 + "왜 테스트 규범은 Wiki 에 있고 에이전트 문서엔 한 줄뿐인가" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0160](Decisions/ADR-0160-라인커버리지의비게이트측정과이슈종결단계측정시점.md) | 라인 커버리지는 게이트가 아니다 | Accepted · 부분 대체 → ADR-0185 · [ADR-0186](Decisions/ADR-0186-라인커버리지정기측정폐지와계측범위한정.md) · [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | 2026-09-29 | 테스트 체계 | 실질 대안 3(AC 커버리지 정의 + 목표 삭제 / 목표 유지 · 참고 명시 / 측정 게이트) + 사용자 수정 2회(측정 · 비게이트 → 측정 시점 종결 단계) + 기술 스택 문서 품질 목표의 지위 변경 · 워크플로 종결 단계와 testing skill 횡단 + "왜 라인 커버리지는 게이트가 아니고 종결 단계에서 재나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0161](Decisions/ADR-0161-라인커버리지의수치목표미설정.md) | 라인 커버리지에 수치 목표를 두지 않는다 | Accepted | 2026-09-29 | 테스트 체계 | 실질 대안 2(목표 전부 삭제 / 도메인 계층 60% 참고 목표 유지 — 두 목표 유지는 측정 단위 없는 목표를 남겨 약함) + 설계 권장안(참고 목표 유지)과 다른 사용자 확정 + ADR-0160 이 후속 처분으로 남긴 항목의 결말이자 기술 스택 문서 · ADR-0001 동인에 오래 적혀 있던 도메인 계층 60% 목표의 폐지라 "왜 커버리지에 목표가 없나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0162](Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환.md) | 도형·이미지 배치 경계의 owner 페이지 사각형 한정 | Accepted · 부분 대체 → [ADR-0167](Decisions/ADR-0167-리사이즈crop벽따라미끄러짐과허용영역2D투영.md) · [ADR-0168](Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) · [ADR-0169](Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장.md) · [ADR-0310](Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 2026-09-29 | 도형 · 이미지 조작 | 실질 대안 3축(이동 경계 3개 — 자유 / 완전 이탈만 금지 / 페이지 사각형 축별 clamp · 적용 시점 2개 — 조작 중 clamp + 포인터 기준 전환 / 놓을 때 밀어 넣기 · 회전 2개 — 놓는 순간 평행 이동 / 예외 허용) + 사용자 확정 규약(ADR-0145 적용 형태 4항 요소 재귀속)의 부분 역전 + 입력 어댑터의 페이지 전환 판정 · 조작 controller 의 live 기하와 커밋 · 도메인 순수 산식을 가로지르는 규약 + "왜 도형이 페이지 끝에 걸리나 · 왜 페이지를 넘기면 한 번 움직이나 · 왜 회전은 놓을 때 움직이나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0163](Decisions/ADR-0163-용지변경시도형이미지페이지안밀어넣기와손글씨로드무보정.md) | 용지 변경 시 도형·이미지의 페이지 안 밀어 넣기 | Accepted · 부분 대체 → [ADR-0164](Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md) · [ADR-0168](Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) | 2026-09-29 | 도형 · 이미지 조작, 페이지 설정 | 실질 대안 2축(용지 변경 3개 — 무보정 / 같은 명령에서 밀어 넣기 / 무보정 + 찾아 되돌리는 수단 · 기존 문서 3개 — 무처분 / 완전 이탈만 로드 정규화 / 전부 정규화) + 편집 명세의 무보정 계약 역전 + 편집 명령 · 도메인 모델 불변식 횡단 + "왜 용지를 바꾸면 도형은 움직이고 손글씨는 안 움직이나 · 왜 로드는 보정하지 않나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0164](Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md) | 페이지 설정이 바뀐 항목의 되돌림 대상은 그 페이지 전체 | Accepted | 2026-09-29 | Undo · Redo, 페이지 설정 | 실질 대안 2개(요소 우선 유지 — 밀려난 요소만 강조 / 페이지 설정 변경 우선 — 페이지 전체) + 사용자 확정 규약(ADR-0142 3항 비구조 항목 요소 우선)의 부분 역전 + 같은 이슈에서 등재한 ADR-0163 적용 형태 3항 되돌림 노출 문장의 부분 대체 + "왜 용지 변경 되돌림은 밀려난 도형 대신 페이지 전체를 보나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0165](Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) | 이미지 삽입의 탭 배치 모드 | Accepted · 부분 대체 → [ADR-0207](Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md) | 2026-09-29 | 이미지 삽입 | 실질 대안 3축(대상·기준점 4개 — 커서 표시 페이지 본문 좌상단 / 커서 줄 아래 / 화면 중앙 / 누른 곳 배치 모드 · 밖 누르기 3개 — 무시 / 가장 가까운 페이지 / 취소 · 삽입 직후 2개 — 선택 / 비선택) + 사용자 확정 규약의 역전(ADR-0110 1항 대체 · ADR-0037 2항 해상형 갈래와 4항 전제의 이미지 삽입 적용 부분 대체) + 제스처 엔진 상태 · 입력 어댑터 · application 상태 · 편집 명령 대상 타입을 가로지르는 규약 + "왜 이미지는 누른 곳에 들어가고 페이지 명령은 커서 페이지인가 · 왜 배치 모드만 두 손가락 이동이 되나 · 왜 이미지만 삽입 후 선택되나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0166](Decisions/ADR-0166-이미지기본크기의본문영역맞춤축소.md) | 이미지 기본 크기의 본문 영역 맞춤 축소 | Accepted · 부분 대체 → [ADR-0269](Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md) | 2026-09-29 | 이미지 삽입 | 실질 대안 3개(현행 크기 유지 / 본문 영역 맞춤 축소 / 기기 무관 고정 DPI 크기 + 맞춤) + 결정론적 시각 일관성 원칙과 삽입 경로 DPI 결속 결정의 경계에 걸림 + "왜 큰 사진은 본문 폭으로 줄고 작은 이미지는 기기마다 크기가 다른가" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0167](Decisions/ADR-0167-리사이즈crop벽따라미끄러짐과허용영역2D투영.md) | 리사이즈·crop 의 벽 따라 미끄러짐 | Superseded → [ADR-0169](Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장.md) | 2026-09-29 | 도형 · 이미지 조작 | 실질 대안 3개(벽 따라 미끄러짐 — 2D 투영 / 비율 멈춤 / 순차 축 유지 + 절사만 수정) + 사용자 확정 규약(ADR-0162 적용 형태 5항 탐색 절차)의 부분 역전 + 조작 controller 와 도메인 배치 산식을 가로지르는 경계 정지 규약 + "왜 회전 도형은 벽을 따라 미끄러지나 · 왜 축별로 먼저 멈추지 않나 · 왜 벽 쪽으로만 밀면 안 움직이나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0168](Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) | 배치 판정 입력의 잉크 경계 | Accepted · 부분 대체 → [ADR-0300](Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) · [ADR-0309](Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 2026-09-29 | 도형 · 이미지 조작 | 실질 대안 3축(반영 범위 3개 — 도형 외곽선 / + 이미지 테두리 / + 화살표 머리 · 그리기 2개 — 반영 / 현행 · 스타일 변경 2개 — 커밋 평행 이동 / 잘림 허용) + 사용자 확정 규약 3건(ADR-0162 1 · 2 · 6 · 7항 · ADR-0127 3항 · ADR-0163 1항)의 부분 역전 + 도메인 산출점 · 조작 판정 · 그리기 · 스타일 커밋 · 렌더러 miter 상수를 가로지르는 규약 + "왜 두꺼운 선은 벽에서 더 떨어지나 · 왜 색만 바꿨는데 도형이 움직이나 · 왜 화살표 머리는 잘리나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0169](Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장.md) | 리사이즈·crop 의 벽 따라 미끄러짐 | Accepted · 부분 대체 → [ADR-0171](Decisions/ADR-0171-crop벽따라미끄러짐의단일규칙적용과원본끝포화의창산식소유.md) | 2026-09-30 | 도형 · 이미지 조작 | 실질 대안 다축(벽 규칙 2개 — 2D 투영 / 축 기준 1D · 멈출 성분 3개 — 벽의 축 / 가장 세게 미는 성분 / 벽의 축 + 2배 문턱 · 접촉 중 전환 3개 · 이동 한도 4개 · crop 원본 끝 3개) + ADR-0167 결정(2D 투영)의 역전 · ADR-0162 5항 대체 승계 + Layout 도메인 산식 · 조작 controller · crop helper 를 가로지르는 경계 정지 규약 + "왜 벽에 닿은 꼭짓점이 손가락 반대로 가나 · 왜 같은 곳에 놓아도 결과가 다른가 · 왜 드물게 손가락보다 뒤처지나 · 왜 crop 은 벽이 있을 때만 원본 끝에서 멈추나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0170](Decisions/ADR-0170-다각형리사이즈의거울상뒤집힘.md) | 다각형 리사이즈의 거울상 뒤집힘 | Accepted | 2026-09-30 | 도형 · 이미지 조작 | 실질 대안 3개(거울처럼 뒤집힘 / 0 에서 멈춤 / 원래 모양으로 돌아감 — 현행) + 2026-03 부터 있던 방어 동작을 걷은 결정 + "왜 다각형은 뒤집히는데 이미지 꼭짓점은 0 에서 접히나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0171](Decisions/ADR-0171-crop벽따라미끄러짐의단일규칙적용과원본끝포화의창산식소유.md) | crop 벽 따라 미끄러짐의 단일 규칙 적용 | Accepted | 2026-09-30 | 도형 · 이미지 조작 | 실질 대안 2개(crop 세 갈래 helper 구현 / 공통 규칙 하나 + 회귀 가드) + 사용자 확정("S17 생략.")으로 ADR-0169 적용 형태의 crop 항목과 뒤처짐 서술을 부분 역전 + Layout 도메인 산식 · 조작 controller · crop geometry 를 가로지르는 산식 소유 규약 + "왜 crop 에는 원본 끝 제약이 없나 · 왜 원본 끝과 벽에 함께 걸리면 멈추나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0172](Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) | 문서 위·아래 밖 포인터의 연속 좌표 | Accepted | 2026-09-30 | 도형 · 이미지 조작, 손글씨 · 그리기 | 실질 대안 다축(element 조작 3 — 연속 좌표 / 포인터 Y clamp / 현행 폐기 · 손글씨 2 — 이어서 연장 / 현행 skip · 선택 chrome 3 — 핸들만 / 핸들 + 본체 / 현행 · 계약 위치 3 — 변환 한 곳 / 소비자별 재계산 / 무제한 함수 병설 · 문서 밖 band 2 — 끝 페이지 / 미갱신) + 사용자 확정 결정 두 건(ADR-0122 1 · 4항 · ADR-0127 1항)의 부분 역전과 원장 미등재 확정(문서 밖 drag = 이동 정지)의 역전 + 입력 좌표 변환 · 입력 어댑터 · hit 해상 · 그리기 · 손글씨를 가로지르는 계약 분리(판정용 band null / 좌표용 연속) + "왜 문서 밖에서도 element 가 움직이나 · 왜 문서 밖 핸들은 잡히는데 본체는 안 잡히나 · 왜 좌표 변환은 null 을 안 내는데 페이지 hit 는 내나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0173](Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) | 색상 팔레트 스포이드 | Accepted · 부분 대체 → [ADR-0175](Decisions/ADR-0175-스포이드고르기도중두번째포인터가닿은제스처의무효.md) | 2026-10-01 | 색상 팔레트 | 실질 대안 다축(집는 색 3 — 화면 그대로 / 효과 없는 문서 색 / 요소 선언 색 · 모드의 자리 2 — 편집 화면 입력 모드 / 팔레트 창 안 카드 · 진입과 복귀 4 · 조작 3 · 모드 중 입력 2 · 고를 영역 3 · 취소 뒤 2 · 기록 2) + 사용자 확정 ADR 두 건(ADR-0153 1 · 2 · 3 · 9 · 10 · 11항 · ADR-0147 5항)의 부분 역전 + 팔레트 창 골격 · 편집 캔버스 공급자 · 렌더 경로 · 최근 색 기록을 가로지르는 규약 + "왜 스포이드는 선택 하이라이트 색을 안 집나 · 왜 고르는 동안 화면을 못 옮기나 · 왜 페이지 밖은 못 고르나 · 왜 고른 뒤 팔레트가 남나 · 왜 페이지 가장자리에서 회색이 집히나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0174](Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md) | 시스템 터치 취소는 진행 중 조작을 확정하지 않는다 | Accepted | 2026-10-01 | 입력 제스처 공통 | 실질 대안 다축(처분 범위 3 — 배치만 / 전체 / 현행 수용 · 값 조절 컨트롤 2 — 넷 모두 버림 / 넷 모두 적용 · 판별 3 — 소비 표지 / + 위치·시각 불변 / 플랫폼 직접 관찰 · 엔진 연결 2 · 슬라이더 실현 2 — 바깥 관찰 래치 / Material 대체) + 사용자 확정 결정 두 건(게이트 ③ 전체 고침 · D6=A)과 사용자 확정 ADR-0152(2항 확정 정의 · 4항 예시)의 부분 역전 + 입력 어댑터 · 그리기 경로 · 팔레트 창 · INSERT 탭 슬라이더를 가로지르는 단일 판정식 규약 + "왜 HOME 하면 끌던 이미지가 안 들어가고 element 가 제자리로 가나 · 왜 슬라이더 값이 되돌아가나 · 왜 지우개로 지운 획은 남나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0175](Decisions/ADR-0175-스포이드고르기도중두번째포인터가닿은제스처의무효.md) | 스포이드 고르기 도중 두 번째 포인터가 닿은 제스처의 무효 | Accepted | 2026-10-01 | 색상 팔레트 | 실질 대안 2개(두 번째 포인터가 닿은 제스처 무효 / 첫 포인터 떼기에서 고름 — 현행) + 사용자 확정 ADR-0173 5항("그 동안 다른 포인터는 버린다")의 부분 역전 + 고르기 가드의 오라클 반전 · Spec [계약] 문면 · 실기기 기대값이 함께 움직여 되돌리기 비쌈 + "왜 두 손가락이 닿으면 색이 안 골라지나 · 왜 끌다가 다른 손가락이 닿으면 다시 눌러야 하나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0176](Decisions/ADR-0176-chrome디자인정합수단에서HTML디자인프리뷰채널폐지.md) | chrome 디자인 정합 수단에서 HTML 디자인 프리뷰 채널 폐지 | Accepted | 2026-10-01 | 테스트 체계 | 실질 대안 3개(전면 제거 / 경합만 수정 · 동결 존치 / 축소 — 수동 도구 강등은 전면 제거에 지배) + Epic 2 가 정한 chrome 정합 수단 분담(생성 HTML 프리뷰 + 실기기 스크린샷)과 동결 결정(모두 Worklog 결정)을 거두고 테스트 전략의 계층 하나를 지우는 횡단 결정 + 복원하면 그 사이 UI 를 다시 미러하고 원장을 재채록해야 해 되돌리기 비쌈 + "왜 디자인 미리보기 수단이 없나 · 왜 테스트 계층 표에 ⑦ 이 없나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0177](Decisions/ADR-0177-지우개크기조절의지름라벨필압스위치와잉크가장자리히트.md) | 지우개 크기 조절 | Accepted · 부분 대체 → [ADR-0300](Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) | 2026-10-02 | 손글씨 · 그리기 | 실질 대안 다축(라벨 2 — 내부 값 / 원 지름 · 필압 3 — 제외 / 스위치 기본 끔 / 항상 · 닿음 기준 2 — 중심선 / 잉크 가장자리 · 산식 자리 2 · 스위치 자리 2 · 필압 계수 2 · 판정 반폭 2) + 사용자 확정 결정 세 건(게이트 ① D1 · D3 · D4) + domain 산식 두 객체 · application 히트 · 입력 어댑터 · DRAW 탭 라벨을 가로지르는 산식 소유 규약(커서 원 = 지워지는 범위) + "왜 지우개 숫자는 4씩 오르나 · 왜 원이 잉크에 닿기만 해도 지워지나 · 왜 필압 스위치가 꺼져 있나 · 왜 획 끝 뾰족한 데는 늦게 지워지나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0178](Decisions/ADR-0178-도구전환시도구별마지막두께기억.md) | 도구 전환 시 도구별 마지막 두께 기억 | Accepted | 2026-10-02 | 손글씨 · 그리기 | 실질 대안 3개(초기화 / 지우개만 / 4도구) + 수명 2(화면 상태 / 앱 전역 영속) + 사용자 확정(게이트 ① D2 = C · C-1) + 펜 3종의 현행 거동까지 바꾸는 정책 + ADR-0021 "도구 전환 시 색" 항과 짝을 이루는 원리(대체 아님 — 두께로 확장) + "왜 두께는 도구를 오가도 남나 · 왜 앱을 다시 켜면 사라지나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0179](Decisions/ADR-0179-DRAW탭두께크기슬라이더의시스템터치취소처분.md) | DRAW 탭 펜 두께 · 지우개 크기 슬라이더의 시스템 터치 취소 | Accepted | 2026-10-02 | 손글씨 · 그리기, 입력 제스처 공통 | 실질 대안 2개(즉시 적용 유지 / 끌기 전 값) + 실현 2개(화면 안 값 + 손 뗌 1회 / 즉시 적용 + 시작 값 복원) + 사용자 확정(게이트 ① D5 = B) + ADR-0174 4항이 값 조절 컨트롤을 "넷" 으로 열거해 DRAW 슬라이더가 빠진 원장 공백을 메우는 적용 범위 확장(대체 아님 — ADR-0174 상태 무변경) + "왜 HOME 하면 펜 두께가 되돌아가나 · 왜 펜 두께는 손을 떼야 적용되나 · 왜 배치 모드가 손을 뗄 때 끝나나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0180](Decisions/ADR-0180-조합구간Replace축실InputConnection오라클의Robolectric단독배치.md) | 조합 구간 Replace 축 실 InputConnection 오라클의 Robolectric 단독 배치 | Accepted | 2026-10-02 | 테스트 체계, IME · 키보드 입력 | 실질 대안 3개(Robolectric 단독 / 실기기 단독 / 둘 다) + 사용자 확정(게이트 ① D1 = A — 수용 기준의 실기기 통과 항 재정의 동반) + 테스트 전략 계층 표에서 instrumented 의 IME 몫을 좁히고 Robolectric 계층의 몫을 넓히는 계층 역할 분담 개정의 근거(같은 표의 계층 개정을 원장에 둔 ADR-0176 과 같은 성격) + "왜 Replace 축의 실 입력 연결 오라클이 기기에 없나 · 왜 HoneyBoard 기기 통과를 확인하지 않았나 · 실 IME 가 연 조합은 무엇이 지키나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0181](Decisions/ADR-0181-ADR원장주제축조회모델.md) | ADR 원장의 주제 축 조회 모델 | Accepted | 2026-10-03 | 문서 체계 | 실질 대안 다축(탐색 축 3 — 주제만 / 주제 + 정규화 모듈 / 주제 + 모듈 + 유형 · 정본 위치 3 — 수기 인덱스 / 머리 표 주제 행 + 전면 생성 / 인덱스 수기 칸 + 머리 표 유래 칸 생성 · 주제 수 2 — 1개 / 1~3개 · 화면 구성 3 — 한 파일 세 층 / 주제별 하위 페이지 / 주제 절만) + 사용자 확정(게이트 ① D1 = A · D2 = C · D3 = B · D4 = A) + ADR 인덱스 · ADR 템플릿 · 문서 게이트 · 에이전트 등재 절차를 가로지르는 원장 조회 규약 + 180건 소급 분류와 생성 도구가 얹혀 되돌리기 비쌈 + "왜 인덱스에 모듈 열이 없나 · 왜 주제와 등재 사유만 손으로 쓰나 · 왜 ADR 파일에는 주제가 없나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0182](Decisions/ADR-0182-ADR본문수정가능범위.md) | ADR 본문 수정 가능 범위 | Accepted · 부분 대체 → [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | 2026-10-03 | 문서 체계 | 실질 대안 2개(종결 뒤 후속 기록 덧붙임 허용 / 종결 뒤 본문 완전 불변) + 형식 정정 항 2(허용 / 불허) + 사용자 확정(게이트 ① D5 = A · C-4 허용) + ADR 전건 · ADR 템플릿 · 워크스페이스 규범 · workflow skill 의 불변 규율을 가로지르는 기록 수명 규약(ADR-0016 1항 보완) + "왜 등재 뒤에도 ADR 본문이 바뀌었나 · 언제부터 고칠 수 없나 · 어디까지 덧붙일 수 있나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0183](Decisions/ADR-0183-단일코드저장소통합과Wiki단방향미러.md) | 단일 코드 저장소 통합 | Accepted · 부분 대체 → [ADR-0198](Decisions/ADR-0198-Worklog비공개저장소이전과문서트리평탄화.md) · [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | 2026-10-03 | 저장소 구성, 문서 체계 | 실질 대안 다축(저장소 구성 2 — 세 저장소 유지 / 코드 저장소 통합 + 루트 안 비공개 설정 저장소 · Wiki 디렉터리 3 — `wiki/` / `docs/` / `docs/wiki/` · 링크 형식 3 — 현행 유지 / 참조 문서만 변환 / 전부 변환) + 사용자 확정(이슈 생성 전 확정-1 ~ 확정-9 · 게이트 ① D1 = B · D2 = A) + Wiki 전체 이력 3,555 커밋을 코드 이력에 합치고 첫 push 에 싣는 되돌리기 비싼 구조 변경 + 코드 · 문서 · 에이전트 설정 · worktree · 문서 게이트 경로를 가로지르는 저장소 규약 + "왜 Wiki 를 직접 고치지 않나 · 왜 저장소 화면에서 문서 링크가 깨지나 · 왜 `.claude` 는 git 이 둘인가" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0186](Decisions/ADR-0186-라인커버리지정기측정폐지와계측범위한정.md) | 라인 커버리지는 정기 측정하지 않는다 | Accepted · 부분 대체 → [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | 2026-10-04 | 테스트 체계, 저장소 구성 | 실질 대안 3축 각 3개(정기 측정 — 폐지 · 요청 시 진단 / 완료 판정 실행 뒤 리포트만 / 현행 유지 + 비용 최적화 · JaCoCo agent — 상시 부착 범위 무한정 / 기본 꺼짐 + property / 상시 부착 + 앱 패키지 한정 · dev 기준 문서 게이트 — merge-tree 결과의 임시 디렉터리 / 게이트 전용 시험 merge worktree / 폐지) + 사용자 확정(선택지 A — "A, DOCUNOTE-319로 진행해." · 승인 게이트 ① 의 범위 확장 승인) + ADR-0160 3항 나머지 · ADR-0185 2항 일부의 부분 대체 + workflow skill · worktree skill · testing skill · 테스트 전략 · 테스트 실행 정책 · 빌드 결선을 가로지르는 종결 절차와 테스트 실행 구성 + "왜 커버리지를 이슈마다 재지 않나 · 왜 JaCoCo 에 includes 가 있나 · dev 기준 문서 게이트는 어디서 도나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0187](Decisions/ADR-0187-선택범위서식의툴바표시와혼합규칙.md) | 선택 범위 서식의 툴바 표시와 혼합 규칙 | Accepted | 2026-10-04 | 텍스트 편집 명령, 색상 팔레트, 텍스트 선택 | 실질 대안 3축 각 3개(혼합 토글 — 꺼짐 표시 · 누르면 전체 켬 / 혼합 전용 표시 / 꺼짐 표시 · 첫 글자 값 반전 · 혼합 글자 크기 — 빈 칸 / "혼합" 문구 / 첫 글자 크기 · 혼합 글자 색 — 정해진 색 없음 트리거 / 첫 글자 색 트리거 / 첫 글자 색 + 선택 표시) + 사용자 확정(D1~D3 = A, 토글 4종의 섞임 표시 요구 해석) + 도메인 선택 범위 요약 · Editor 화면 표시 파생 · 펜 · 도형 · 이미지와 공유하는 색 선택 표면을 가로지르는 규약 + 색 트리거 칩(ADR-0021)에 혼합 상태를 더함 + "왜 섞인 범위에서 굵게가 꺼져 보이나 · 왜 크기 칸이 비었나 · 왜 편집 시작값이 삽입 서식과 다른가" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0188](Decisions/ADR-0188-화면이탈동기flush유지와저장사슬잠금구간의Main비의존.md) | 화면 이탈 동기 flush 유지와 저장 사슬 잠금 구간의 Main 비의존 | Accepted | 2026-10-04 | 저장 · 복구, 문서 파일 · Library | 실질 대안 3개(저장 사슬 잠금 구간의 Main 분리 + 화면 이탈 동기 flush 유지 / 화면 이탈 flush 비동기화 + 같은 항목 접근의 진행 중 저장 대기 장벽 / 동기 대기 시간 상한 + 비동기 이양) + 실현 형태 3개(잠금 소유자의 실행 위치 보장 / 호출자 전환 / 잠금 본문만 IO) + 사용자 확정(게이트 ① D1 = A · 방침 P2) + 자동 저장 컨트롤러 · Library 저장소 두 잠금 소유자를 가로지르는 실행 위치 규약(호출자 디스패처 비의존) + ADR-0052 귀결 (−) 셋째 항의 "유계" 대기를 앞선 보유자의 남은 작업으로 한정하는 근거(대체 아님) + "왜 화면을 떠날 때 Main 을 막는 runBlocking 을 그대로 두었나 · 왜 저장소 잠금은 IO 에서만 여나 · 왜 화면 이탈이 여전히 잠깐 멈추나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0189](Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md) | 저장 · 로드 실패 문면의 표면별 진단 수준과 분류 운반 | Accepted | 2026-10-04 | 저장 · 복구 | 실질 대안 3개(모든 표면 분류 문면만 / 모든 표면 분류 문면 + 진단 코드 / 한 줄 알림은 분류 문면만 · 상세 표면은 분류 문면 + 진단 코드) + 사용자 확정(게이트 ① D1 = C) + ADR-0054 (1) "에러 전문 보기" 문면 규정의 부분 대체 + domain(분류 · 진단 코드) · data(마커 · 사이드카 기록 형식) · application(자동 저장 상태) · presentation(문면 사상 · 네 표면) · 에러 처리 가이드를 가로지르는 규약 + 영속 기록 형식 변경이라 되돌리기 비쌈 + "왜 Snackbar 에는 진단 코드가 없고 상세에만 있나 · 왜 사유를 문장이 아니라 분류로 저장하나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0190](Decisions/ADR-0190-원자쓰기의공간부족을실제쓰기실패로판별.md) | 원자 쓰기의 공간 부족을 실제 쓰기 실패로 판별 | Accepted | 2026-10-04 | 저장 · 복구 | 실질 대안 3개(사후 검사 폐지 + 실제 쓰기 · 동기화 실패 판별 / + 직전 크기 기준 쓰기 전 추정 검사 / + 고정 최소 여유 임계) + 사용자 확정(게이트 ① D2 = A · AC2 문구 수정) + ADR-0047 셋째 항(동기화 실패 원형 전파 · 여유 공간 점검 불변)의 부분 대체 + Storage Spec 불변식 역전 + 원자 쓰기 소비자 여섯 곳과 문서 저장소 · 사용자 문면 분류를 가로지르는 예외 계약 + "왜 쓰기 전에 여유 공간을 확인하지 않나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0191](Decisions/ADR-0191-Library변경연산의영속구간취소면역.md) | Library 변경 연산의 영속 구간 취소 면역 | Accepted | 2026-10-04 | 문서 파일 · Library, 저장 · 복구 | 실질 대안 3개(첫 영속 쓰기부터 인덱스 저장까지 면역 / 쓰기도 취소 가능 · 불일치 수용 / 현행 유지 · 작업 수명 정리와 함께) + 사용자 확정(게이트 ① D3 = A) + ADR-0052 원칙의 Library 변경 연산 확장(대체 아님) + Library 저장소 네 변경 연산과 문서 저장소 · 인덱스 저장소를 가로지르는 취소 처분이자 전역 취소 재던짐 정책의 명시 예외 + "왜 취소된 이름 변경이 끝까지 쓰고 나서 취소되나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0192](Decisions/ADR-0192-IME조합갱신의단일대체명령과조합중서식변경의조합구간즉시적용.md) | IME 조합 갱신의 단일 대체 명령과 조합 중 서식 변경의 조합 구간 즉시 적용 | Accepted | 2026-10-04 | IME · 키보드 입력, 텍스트 편집 명령 | 실질 대안 다축(수정 기제 3 — 도메인 단일 대체 명령 / ViewModel 이 조합 동안 대기 서식 유지 / Presentation 선택 확장 + 삽입 · 명령 형태 2 — 새 변형 / 삽입 명령에 대체 폭 필드 · 조합 중 서식 변경 4 — 다음 갱신에서 적용 / 누르는 즉시 조합 구간 / 조합 먼저 확정 / 누른 뒤 새 글자부터 · 조합 구간 적용 수단 3 — 어댑터의 구간 명령 + 재기준선 / 모델 선택 경유 / 거부 규칙 완화) + 사용자 확정(게이트 ① D1 = A-1 · C-1) + 편집 명령 계약 · 편집 엔진 · 대기 서식 · IME 사상 · IME 버퍼 정합 재기준선 · 툴바 서식 라우팅을 가로지르는 규약 + "왜 조합 중 굵게가 이미 친 자모까지 바꾸나 · 왜 IME 대체가 삽입 명령이 아닌 별도 명령인가 · 왜 자동 수정 단어가 대체되는 첫 글자 서식을 따르나 · 왜 팔레트 창의 색은 조합 중 음절에 안 걸리나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0193](Decisions/ADR-0193-IME조합구간표지의화면전용레이어와caret동형밑줄.md) | IME 조합 구간 표지의 화면 전용 레이어와 caret 동형 밑줄 | Accepted | 2026-10-05 | 렌더링 층, IME · 키보드 입력 | 실질 대안 다축(표시 경로 4 — 화면 전용 레이어 / 입력 필드 가시화 / 렌더 파이프라인 진입점 인자 / 모델 상태 · 판정 2 — 조합 중 서식 적용 판정 재사용 / 버퍼 단독 · 모양 3 — caret 동형 검정 밑줄 / 글자색 · 글꼴 밑줄 재현 / 배경 음영 · 세로 위치 2 — 줄 박스 아래 끝 / 글자 아래 끝) + 사용자 확정(게이트 ① D1 = A · D2 = A · C-1) + ADR-0070 전용 레이어 원칙의 조합 표지 확장(대체 아님) · ADR-0192 조합 구간 판정의 소비자 추가 + IME 버퍼 · 화면 합성층 · 매체 출력 정책을 가로지르는 규약 + "왜 표지가 글자색이 아니라 검정인가 · 왜 글자 아래가 아니라 줄 아래 끝인가 · 왜 PDF 에 안 나오나 · 왜 어떤 순간엔 밑줄이 안 보이나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0194](Decisions/ADR-0194-composition범위코루틴결과의메인스레드반영규약.md) | composition 범위 코루틴 결과의 메인 스레드 반영 규약 | Accepted | 2026-10-06 | 아키텍처 · 기반 기술, 테스트 체계 | 실질 대안 다축(해법 위치 3 — 프로덕션이 결과를 메인 즉시 실행 문맥에서 받음 / 테스트 effect 디스패처 교체 / 디스패처 주입 · 적용 범위 2 — Editor 진입 호스트 4지점 / presentation 의 같은 형태 지점 전부 + 핵심 규칙 + 구조 게이트) + 사용자 확정(게이트 ① D1 = A · D2 = B) + presentation 전반의 composition 범위 코루틴(Editor 진입 호스트 · Library 화면 · 외부 열기)을 묶는 모듈 횡단 규약 + "왜 화면 코드가 테스트 하니스의 디스패처 사정 때문에 메인 복귀를 명시하나" 는 6개월 뒤 다시 제기될 질문 |
| [ADR-0196](Decisions/ADR-0196-편집창focus진입의IME기본소유자리다이렉트.md) | 편집 창 focus 진입의 IME 기본 소유자 리다이렉트 | Accepted | 2026-10-06 | focus · 편집형 필드, IME · 키보드 입력 | 실질 대안 4(A 필드 단위 인계 / B 편집 창 진입 리다이렉트 / C KeyUp 에서 확정 / D 앱 바 버튼 focus 제외) + 사용자 확정(게이트 ① D1 = B) + ADR-0022 재획득 판정식의 진입 확장(대체 아님 — 무조건 두 경로 불변) + 편집 진입 호스트 · 앱 바 · Editor 화면을 가로지르는 focus 결선과 상태 보유자 이동 + "왜 호스트 Scaffold 에 focus 그룹이 있나 · 왜 양보 중엔 진입을 취소하나 · 왜 Editor 화면이 focus 홀더를 필수로 받나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0197](Decisions/ADR-0197-레거시텍스트필드의상태기반예방전환과붙여넣기되울림종결.md) | 레거시 텍스트 필드의 상태 기반 예방 전환과 붙여넣기 되울림 종결 | Accepted | 2026-10-06 | IME · 키보드 입력, focus · 편집형 필드 | 실질 대안 2(A 두 칸 레거시 유지 · 별도 처분 / B 상태 기반 예방 전환 + DOCUNOTE-298 종결) + 사용자 확정(게이트 ① D2 = B — 조사 권장 A 와 다름 · C-2 판정 기준) + 색상 코드 칸 선례의 남은 두 칸 확장(대체 아님) + Editor LAYOUT 탭 · Library 대화상자 · 공용 외곽선 컴포넌트를 가로지르는 전환 + "왜 실기기에서 재현된 적 없는데 바꿨나 · 왜 Material 외곽선 필드 대신 공용 컴포저블인가 · 왜 298 판정이 Robolectric 1차인가" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0198](Decisions/ADR-0198-Worklog비공개저장소이전과문서트리평탄화.md) | Worklog 의 비공개 설정 저장소 이전과 문서 트리 평탄화 | Accepted | 2026-10-06 | 문서 체계, 저장소 구성 | 실질 대안 다축(작업 기록 위치 4 — 현행 코드 저장소 / 비공개 설정 저장소 / 별도 비공개 저장소 / 로컬 미추적 · 기존분 2 — 이전 후 삭제 / 삭제만 · 남은 링크 2 — Jira 이슈 / 평문 · 문서 도구 위치 2 — `docs/` 루트 / `tools/` · 문서 인덱스 2 — 유지 / Home 통합 · 종결 순서 2 — 유지 / merge 뒤 Issue Worklog) + 사용자 확정(2026-10-06 확정 방향 4건 · 승인 게이트 ① D1 = B · D2 = B) + 작업 기록 3,968 파일 이전 · 문서 트리 전 경로와 링크 수천 줄 · 코드 KDoc · 문서 도구를 함께 바꾸는 되돌리기 비싼 구조 변경 + ADR-0183 4항 · 귀결과 ADR-0185 1항 커밋 위치의 부분 대체, 문서 체계 · 저장소 · 에이전트 운영 절차를 가로지르는 규약 + "왜 Worklog 가 공개 저장소에 없나 · 왜 ADR 근거 기록이 Jira 이슈를 가리키나 · 왜 문서 트리에 `Docs/` 단계가 없나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md) | ADR 원장은 프로젝트 결정만 기록한다 | Accepted | 2026-10-07 | 문서 체계 | 실질 대안 다축(순수 절차 ADR 3 — 비공개 이전 결번 / Deprecated / 유지, 일부 절차 ADR 3 — 상태 행 효력 분리 / 통째 이전 / 정책만 재등재, 정정 기간 2 — Issue Worklog 커밋 / merge) + 문서 체계 규약(원장의 기록 범위 · 결번) + "왜 원장에 작업 절차 결정이 없나 · 왜 ADR-0184 · 0185 · 0195 가 결번인가" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0200](Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) | 페이지 배열 축(상하 · 좌우)의 선택 · 영속 · 전환 | Accepted · 부분 대체 → [ADR-0310](Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 2026-10-07 | 뷰포트 · 화면 배치, 문서 파일 · Library | 실질 대안 다축(저장 범위 4 — 앱 전역 / 문서별 / 기본값 + 문서별 / `.dnote` · 문서별 저장 자원 3 — 앵커 사이드카 / 인덱스 필드 / 전용 사이드카 · 바꾸는 자리 3 · 메뉴 대상 3 · 전환 순간 3 · 현재 페이지 2) + 사용자 확정(2026-10-07) + 모듈 횡단(Layout · Rendering · Library · User Preferences · UI 조립) + "왜 방향이 `.dnote` 밖 사이드카인가 · 왜 현재 페이지가 가시 길이 최대가 아닌가" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0201](Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md) | pan 경계의 주축 화면 중앙 한계와 교차축 여유 중앙 수렴 | Accepted | 2026-10-07 | 뷰포트 · 화면 배치 | 실질 대안(주축 여유 4% / 50% / 고정 dp · 교차축 여유 4% / 12% / 고정 dp) + 사용자 확정(2026-10-07) + 되돌리기 비쌈(모든 뷰포트 writer 의 착지값 · 상하 배열 진입 화면) + [ADR-0076](Decisions/ADR-0076-축소퇴화밴드의문서전체세로중앙수렴.md) 전체 대체 |
| [ADR-0202](Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) | 커서 추종 · 되돌림 노출의 양축 최소 이동 | Accepted | 2026-10-07 | 커서 추종 스크롤, Undo · Redo, 뷰포트 · 화면 배치 | 실질 대안 3(좌우만 양축 / 주축만 / 두 배열 양축) + 사용자 확정 결정 역전([ADR-0145](Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) 6항 · [ADR-0130](Decisions/ADR-0130-UndoRedo프레임의뷰포트배치소유를커서추종에서되돌림노출로이전.md) 의 가로 위치 보존) |
| [ADR-0203](Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) | 이미지 원본 바이트의 문서 값 운반과 도달성 회수 | Accepted · 부분 대체 → [ADR-0215](Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 2026-10-07 | 문서 파일 · Library, 도형 · 이미지 조작, 아키텍처 · 기반 기술 | 실질 대안 3개(A 전역 저장소 + 보유자 참조 계수 / B 바이트를 이미지 element 에 싣고 도달성으로 회수 / C 소유 범위별 저장소 인스턴스) + 기각 2(디스크 이전 · 문서 값 수준 미디어 표) + 사용자 확정(게이트 ① D1 = B · C-1) + ADR-0139 1항 한 문장의 부분 대체 + 도메인 모델 · 직렬화 · 렌더 3매체 · 이미지 배치 · Library 를 가로지르는 구조이자 되돌리기 비쌈(element 생성 8곳 · 테스트 106곳 운반) + "왜 이미지 element 가 바이트를 들고 다니나 · 왜 바이트 저장소가 없나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0204](Decisions/ADR-0204-렌더파이프라인전역캐시무효화진입점의폐지.md) | 렌더 파이프라인 전역 캐시 무효화 진입점의 폐지 | Accepted · 부분 대체 → [ADR-0230](Decisions/ADR-0230-편집비트맵캐시는편집세션해제때비운다.md) | 2026-10-07 | 렌더링 층, 아키텍처 · 기반 기술 | 실질 대안 3개(A 이미지 표면만 정리 · 무효화 진입점은 예약 진입점으로 문면 실태화 / B 렌더 파이프라인 무효화 경로 전체 삭제 · 레이아웃 엔진 진입점 유지 / C B + 레이아웃 엔진 진입점 삭제) + 사용자 확정(게이트 ① D2 = B) + Rendering · Image · Layout(Paint 풀) 공개 표면을 함께 바꾸는 모듈 횡단 + "왜 렌더 파이프라인에 캐시 무효화 진입점이 없나 · 왜 비트맵 캐시를 비우는 API 가 없나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0205](Decisions/ADR-0205-단위테스트JVM의빌드설정toolchain고정과property교차실행.md) | 단위 테스트 JVM 은 빌드 설정의 Java toolchain 으로 고정하고 property 로 한 실행만 다른 JDK 로 돌린다 | Accepted | 2026-10-07 | 테스트 체계 | 실질 대안 4(고정 제거 / 절차 셸 고정 25 / Gradle Daemon JVM criteria 로 빌드 전체 고정 / 테스트 태스크 Java toolchain + property 교차 실행) + 사용자 확정(게이트 ① D1 = D) + 공개 빌드 설정의 프로젝트 결정 + "왜 daemon criteria 가 아니고 테스트 JVM 만인가" 6개월 뒤 질문 |
| [ADR-0206](Decisions/ADR-0206-Robolectric하네스SDK의전역설정단일정본과사유동반개별고정.md) | Robolectric 하네스 SDK 는 전역 설정 하나가 정본이고 개별 고정은 사유를 단 허용 목록만 둔다 | Accepted | 2026-10-07 | 테스트 체계 | 실질 대안 3(현행 33 · 34 혼재 유지 / 전역 34 단일화 / 전역 36 단일화 + `--add-opens`) + 사용자 확정(게이트 ① D2 = B) + Robolectric 테스트 전체에 걸친 횡단 규약 + "왜 targetSdk 36 이 아닌가" 6개월 뒤 질문 |
| [ADR-0207](Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md) | 다중 포인터 판정은 눌린 Touch 포인터 수로 센다 | Accepted | 2026-10-08 | 입력 제스처 공통, 손글씨 · 그리기 | 실질 대안 3(A Touch 수로만 / B 펜이 닿아 있으면 승격 없음 / C 종류 무관 개수 + 명문화) + 펜 중 제외 범위 3(비-Touch 전부 / 스타일러스 · 지우개 입력 전부 / 진행 조작 중만) + 사용자 확정(게이트 ① D2 = A 의 Touch 셈법 위에 확인 C-4 = B · 게이트 ① D8 = B) + 입력 어댑터의 판정 지점 다섯(프레임 분류 · 그리기 경로 · 초기 동시 두 손가락 · viewport 소비 · 잔여 펌프)과 배치 모드 끌기가 공유하는 횡단 규약 + ADR-0165 5항 부분 대체 + "왜 손바닥이 닿아도 획이 안 끊기나 · 왜 펜을 댄 채 두 손가락이 화면을 못 움직이나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0208](Decisions/ADR-0208-그리기경로와조기종결뒤남은포인터의엔진승격양보.md) | 그리기 경로와 조기 종결 뒤 남은 포인터의 엔진 승격 양보 | Accepted · 부분 대체 → [ADR-0214](Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) · [ADR-0305](Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md) | 2026-10-08 | 입력 제스처 공통, 뷰포트 · 화면 배치, 손글씨 · 그리기 | 실질 대안 다축(그리기 경로 2 — 승격 핸드오프 / 엔진 이관, 두 번째 손가락 시점 4 — 시작 창 핸드오프 / 지연 시작 / 진행 중 무시 / 확정 후 양보, 조기 종결 3 — 한 손가락 pan 범위 a · c / + e / 없음) + 사용자 확정(게이트 ① D1 = A · D3 = A · g 확인 · D7 = A) + 사용자 확정 요구(DOCUNOTE-158)의 회귀 복구 + 엔진 상태 신설과 어댑터 seed 지점이 생기는 구조 결정 — "왜 그리기 루프가 어댑터에 남고 엔진 상태를 seed 하나" 는 정리 이슈(DOCUNOTE-312)까지 다시 물을 결정 |
| [ADR-0209](Decisions/ADR-0209-스타일러스지우개끝의입력모드우선과지우개도구설정.md) | 스타일러스 지우개 끝은 입력 모드보다 먼저 지우개로 동작하고 크기 · 필압은 지우개 도구 설정을 쓴다 | Accepted | 2026-10-08 | 손글씨 · 그리기, 입력 제스처 공통 | 실질 대안 2(지우개 끝 우선 / 입력 모드 우선) + 크기 원천 2(지우개 도구 설정 / 현재 펜 설정) + 측면 버튼 2(접촉 시작 측면 버튼을 지우개 입력으로 / 별도 이슈) + 사용자 확정(게이트 ① D4 = A · C-1 · C-3 = B) + 입력 경계 변환 · pre-gate 순서 · 엔진 대기 분기 순서 · 도구 기억 하향을 함께 정하는 규약 + "왜 도형 도구 중에도 지우개 끝 · 측면 버튼은 지우나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0210](Decisions/ADR-0210-도형도구1회성무장의그리기완결소비와취소유지.md) | 도형 도구의 1회성 무장은 그리기 완결에서만 소비하고 취소에서는 유지한다 | Accepted | 2026-10-08 | 도형 · 이미지 조작, 입력 제스처 공통 | 실질 대안 2(취소는 모두 유지 / 두 손가락 양보만 유지) + 사용자 확정(게이트 ① D5 = A) + UI 조립 Spec [계약] 결선 행 변경 + "왜 취소 뒤에도 도형 도구가 남나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0211](Decisions/ADR-0211-이름변경재기록의복구사이드카계보이월.md) | 이름 변경 재기록의 복구 사이드카 계보 이월 | Accepted | 2026-10-08 | 저장 · 복구, 문서 파일 · Library | 실질 대안 2(계보 이월 / 복구 대기 중 이름 변경 차단) + 사용자 확정(게이트 ① D1 = A) + Library 재기록 · Editor 복구 제안 · 자동 저장 기록을 가로지르는 계보 규약과 저장 사슬 새 잠금의 실행 위치 규칙 + "왜 이름을 바꿔도 복구 제안이 남나 · 왜 복구 스냅샷 저장소에 잠금이 있나" 6개월 뒤 질문 |
| [ADR-0212](Decisions/ADR-0212-편집저장의저장소잠금편입과항목반영.md) | 편집 저장의 저장소 잠금 편입과 항목 반영 | Accepted | 2026-10-08 | 문서 파일 · Library, 저장 · 복구 | 실질 대안(직렬화 단위 3 — 저장소 잠금 / 항목별 잠금 / 현행 유지, 반영 시점 3 — 잠금 안 동기 / 비동기 / 썸네일 완료 편승) + 사용자 확정(확인 요청 C-1 답) + 편집 저장 · Library 변경 연산 · 화면 이탈 flush 대기를 가로지르는 잠금 범위 규약 + "왜 편집 저장이 다른 항목의 Library 연산까지 막나" 6개월 뒤 질문 |
| [ADR-0213](Decisions/ADR-0213-dnote내보내기선택기요청MIME분리와출력잘라내기모드.md) | `.dnote` 내보내기 선택기의 요청 MIME 분리와 내보내기 출력의 잘라 내기 모드 | Accepted | 2026-10-08 | 문서 파일 · Library | 실질 대안 3(A 내보내기 선택기 요청 MIME 분리 / B 사후 개명 교정 / C 수용) + 사용자 확정(게이트 ① D1 = A · C-1 플랫폼 번호 형식 수용) + Library · Editor 진입 호스트 · Export 의 세 내보내기 경로를 가로지르는 출력 규약(요청 MIME · `"wt"` 출력 모드) + "왜 형식 MIME 이 아니라 일반 바이너리 MIME 을 요청하나 · 왜 `"wt"` 인가" 6개월 뒤 질문 |
| [ADR-0214](Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) | 손가락 펜 손가락의 시간 · 거리 의도 판정 | Accepted | 2026-10-09 | 입력 제스처 공통, 손글씨 · 그리기, IME · 키보드 입력 | 실질 대안 다축(판정 축 2 — 별도 진입 / 시간 · 거리 판정, 짧은 손 뗌 3 — 시간 / 위치 / 언제나 tap, long-press 시간 2 — 짧은 상수 / 기기 설정, 선택 element 2 — 조작 / 잉크, 손가락 지우개 2 — 판정 적용 / 비적용, 세션 계기 3 — 놓음 사건 / 1 회 무시 깃발 / 순서 보장) + 사용자 확정(게이트 ① D1 · D2 = A · D3 기기 설정 · D4 = A · D5 = A · C-2) + 제스처 순수 판정 · 엔진 갈래 · 입력 어댑터 · Handwriting ViewModel · Editor IME 세션 관찰을 가로지르는 입력 판정 규약 + ADR-0105 · ADR-0208 부분 대체 + "왜 빠른 점찍기가 tap 인가 · 왜 잉크를 늦추지 않고 거두나" 는 6개월 뒤 다시 물을 결정 |
| [ADR-0215](Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 문서 원본의 문서 값 밖 보유와 페이지 단위 컨테이너 형식 3.0 | Accepted · 부분 대체 → [ADR-0224](Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md) | 2026-10-09 | 문서 파일 · Library, 아키텍처 · 기반 기술, 저장 · 복구 | 실질 대안 3(A 페이지 단위 wire 3.0 · 임의 접근 / B wire 유지 + 앱 캐시 전개 / C 이미지 원본만 지연) + 기각 2(element 안 지연 핸들 · 페이지 단위 핸들) + 사용자 확정(게이트 ① D1 = A) + ADR-0203 의 2 · 3항과 1 · 4 · 5 · 6항 일부 부분 대체 + 형식 major 상향으로 되돌리기 비쌈 + 도메인 모델 · 직렬화 · 저장 · Library · 렌더 · Export 를 가로지르는 구조 + "왜 element 가 원본을 갖지 않나 · 왜 3.0 인가" 6개월 뒤 질문 |
| [ADR-0216](Decisions/ADR-0216-획LOD의element별벡터형태.md) | 획 LOD의 element 별 벡터 형태 | Accepted | 2026-10-09 | 손글씨 · 그리기, 렌더링 층 | 실질 대안 3(A element 별 벡터 LOD / B 페이지 래스터 LOD / C 근거리 벡터 + 원거리 래스터) + 사용자 확정(게이트 ① D2 = A) + 상주 표현이 렌더 · 지우개 · 저장 형식을 가로지르는 규약 + "왜 페이지 래스터가 아니라 획별 벡터 LOD인가" 6개월 뒤 질문 |
| [ADR-0217](Decisions/ADR-0217-원본상주범위와LOD표시.md) | 원본 상주 범위와 LOD 표시 | Accepted · 부분 대체 → [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 2026-10-09 | 렌더링 층, 아키텍처 · 기반 기술 | 실질 대안 상주 범위 3(± 1 장 / ± 2 장 / 보이는 페이지 + 바이트 예산) · LOD 표시 2(원본 부재 때만 / 배율 구간 밉맵) + 사용자 확정(게이트 ① D3 = C · D5 = A) + 결정론 예외를 두지 않는 선택이자 렌더 · 상주 관리 · Export · 썸네일을 가로지르는 규약 + "왜 축소 화면에서도 원본을 그리나 · 왜 장 수가 아니라 바이트 예산인가" 6개월 뒤 질문 |
| [ADR-0218](Decisions/ADR-0218-Undo이력원본의메모리보유와Undo깊이상한.md) | Undo 이력 원본의 메모리 보유와 Undo 깊이 상한 | Accepted | 2026-10-09 | Undo · Redo, 저장 · 복구 | 실질 대안 3(A 이력 원본 메모리 보유 / B 세션 저널 파일 / C 깊이 상한) + 사용자 확정(게이트 ① D4 = A + 깊이 상한) + 사용자에게 보이는 Undo 정책 변경 + 편집 엔진 · 저장의 컨테이너 교체 · 복구를 가로지르는 고정 규칙 + "왜 Undo 가 무한하지 않나 · 왜 이력을 파일로 내리지 않나" 6개월 뒤 질문 |
| [ADR-0219](Decisions/ADR-0219-이미지긴변상한산식의Domain단일권위와표본정확축소디코드.md) | 이미지 긴 변 상한 산식의 Domain 단일 권위와 표본 + 정확 축소 디코드 | Accepted · 부분 대체 → [ADR-0239](Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md) · [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 2026-10-09 | 렌더링 층, 이미지 삽입, 아키텍처 · 기반 기술 | 실질 대안 디코드 형태 4(A 표본 + 정확 축소 / B inDensity 디코드 중 축소 / C ImageDecoder 목표 크기 — EXIF 방향 적용 / D 표본만) · 산식 자리 2(Domain 단일 권위 / 소비자별 사본) + 사용자 확정(게이트 ① 방침 승인 · Epic DOCUNOTE-345 D6 = A 시각 변화 수용 승계) + 삽입 배치 · 비트맵 캐시(편집 · PDF · 썸네일) · 이미지 LOD 를 가로지르는 단일 산식 규약 + "왜 디코드가 2048 로 줄어 확대하면 흐린가 · 왜 ImageDecoder 를 쓰지 않아 EXIF 방향이 적용되지 않나" 6개월 뒤 질문 |
| [ADR-0220](Decisions/ADR-0220-LOD는원본이생기는순간만든다.md) | LOD 는 원본이 생기는 순간 만든다 | Accepted | 2026-10-09 | 문서 파일 · Library, 손글씨 · 그리기, 이미지 삽입 | 실질 대안 3(A 원본이 생길 때 바로 / B 컨테이너 출처가 되기 전까지 한 번 채우는 칸 / C 획 A · 이미지 B) + 사용자 확정(게이트 ① D1 = A) + 비용 위치(열기 vs 저장 잠금 안)와 문서 값 불변성이 갈리는 규칙이 2.x reader · 획 확정 · 이미지 배치 · 컨테이너 형식 · 상주 관리를 가로지름 + "왜 2.x 문서를 열 때 이미지를 모두 디코드하나" 6개월 뒤 질문 |
| [ADR-0221](Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md) | 원본 조회는 렌더 매체 문맥이 운반한다 | Accepted | 2026-10-09 | 렌더링 층, 아키텍처 · 기반 기술 | 실질 대안 3(A 렌더 매체 문맥 + 문서 값 보유자의 위임 조회 / B 렌더러 생성 때 주입 / C 저장소가 바뀔 때마다 문맥 재생성) + 사용자 확정(게이트 ① 방침 P1 승인) + 렌더 · Application · Export · Library 썸네일을 가로지르는 결선 규약이자 원본을 내리는 뒤 단계가 기대는 자리 + "왜 매체 문맥이 원본 조회를 들고 다니나" 6개월 뒤 질문 |
| [ADR-0222](Decisions/ADR-0222-획본문LOD의이진부호와무압축항목.md) | 획 본문 · LOD 의 이진 부호와 무압축 항목 | Accepted | 2026-10-10 | 문서 파일 · Library, 손글씨 · 그리기 | 실질 대안 표현 2(A 이진 부호 / B 점 JSON) · 압축 4(A STORED 무압축 / B STORED + 앱 압축 / C DEFLATED 재압축 / D DEFLATED 그대로 옮기는 ZIP 직접 구현) + 사용자 확정(게이트 ① D1 = A · D2 = A) + 파일 형식이라 되돌리기 비쌈 + 직렬화 · 저장 · Library · 복구를 가로지르는 형식 규약 + "왜 획만 이진인가 · 왜 압축하지 않나" 6개월 뒤 질문 |
| [ADR-0223](Decisions/ADR-0223-이름변경은열린다른세션을재결선하지않는다.md) | 이름 변경은 열린 다른 세션을 재결선하지 않는다 | Accepted | 2026-10-10 | 문서 파일 · Library, 저장 · 복구 | 실질 대안 2(A 옛 핸들 유지 · 등록부 없음 / B 항목 → 열린 세션 등록부로 재결선) + 사용자 확정(게이트 ① C-2 — Jira 범위 문장과 다른 처분 확인) + 세션 수명 · Library 이름 변경 · 저장을 가로지르는 결선 규약 + "왜 이름 변경이 열린 세션을 재결선하지 않나" 6개월 뒤 질문 |
| [ADR-0224](Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md) | 저장은 메모리에 있는 원본을 새로 부호화하고 메모리에 없는 원본만 옮겨 쓴다 | Accepted | 2026-10-10 | 문서 파일 · Library, 저장 · 복구 | 실질 대안 2(A 메모리 우선 — 메모리에 없는 원본만 옮겨 쓰기 / B 출처대로 옮겨 쓰기 + 메모리 대체) + 사용자 확정(게이트 ② D4 = A) + ADR-0215 4항 저장 문장의 부분 대체 + writer · 컨테이너 세션 · 편집 저장 · 복구 기록 · 상주 관리를 가로지르는 규칙 + "왜 컨테이너에 있는 원본을 옮기지 않고 다시 부호화하나" 6개월 뒤 질문 |
| [ADR-0225](Decisions/ADR-0225-원본상주바이트예산은힙상한의16분의1.md) | 원본 상주 바이트 예산은 힙 상한의 1/16 | Accepted | 2026-10-10 | 아키텍처 · 기반 기술, 렌더링 층 | 실질 대안 3(고정 16 MiB / 힙 상한의 1/16 / 고정 64 MiB) + 사용자 확정(게이트 ① D1 = B) + ADR-0217 5항이 미룬 예산 값을 채움 + 기기마다 미리 올리는 범위 · LOD 빈도가 달라지는 선택 + "왜 1/16 · 왜 힙 비례인가" 6개월 뒤 질문 |
| [ADR-0226](Decisions/ADR-0226-편집화면진입은전본문항목을검증만하고손상이면열지않는다.md) | 편집 화면 진입은 전 본문 항목을 검증만 하고 손상이면 열지 않는다 | Accepted | 2026-10-10 | 문서 파일 · Library, 저장 · 복구 | 실질 대안 3(진입 검증 / 검증 없음 / 백그라운드 검증 + 읽기 전용) + 사용자 확정(게이트 ① D3 = A) + 손상 문서의 사용자 거동 규약이 편집 화면 진입 · 저장의 옮겨 쓰기 · 복구 기록 · 상주 관리를 가로지름 + "지연 열기를 들였는데 왜 진입이 전 항목을 읽나" 6개월 뒤 질문 |
| [ADR-0227](Decisions/ADR-0227-외부dnote입력은크기정책없이메모리에올릴수없는크기만기술상한으로거부한다.md) | 외부 .dnote 입력은 크기 정책 없이 메모리에 올릴 수 없는 크기만 기술 상한으로 거부한다 | Accepted | 2026-10-10 | 문서 파일 · Library, 저장 · 복구 | 실질 대안 3(A 메모리에 올릴 수 없는 크기만 거부하는 기술 상한 / B 상한 없음 · 메모리 부족 문구 / C 정상 문서도 거르는 크기 정책) + 문구 2(전용 / 기존 문구 재사용) + 사용자 확정(게이트 ① D5 = A · D3 = A, 크기 정책 D1 · D2 철회) + 검사 게이트 · 문서 예외 계층 · Library Import · UI 문면을 가로지르는 규칙 + "왜 사진 많은 문서를 막지 않나 · 왜 256 MiB 인가" 6개월 뒤 질문 |
| [ADR-0228](Decisions/ADR-0228-Import는판과무관하게열린문서를30으로다시써서등재한다.md) | Import 는 판과 무관하게 열린 문서를 3.0 으로 다시 써서 등재한다 | Accepted | 2026-10-10 | 문서 파일 · Library | 실질 대안 3(A 판 무관 다시 쓰기 / B 2.x 만 변환 · 3.0 바이트 복사 / C 바이트 복사) + 사용자 확정(Epic 345 게이트 ② D8 = A · 게이트 ① D4 = A) + 라이브러리 파일 계약(가져온 바이트 = 라이브러리 바이트) 변경이라 되돌리기 비쌈 + Library · writer · 내보내기를 가로지르는 규칙 + "왜 내보낸 파일이 가져온 파일과 바이트가 다른가" 6개월 뒤 질문 |
| [ADR-0229](Decisions/ADR-0229-외부dnote검사는Import게이트한곳에서두ZIP해석의대조로한다.md) | 외부 .dnote 검사는 Import 게이트 한 곳에서 두 ZIP 해석의 대조로 한다 | Accepted | 2026-10-10 | 문서 파일 · Library, 아키텍처 · 기반 기술 | 실질 대안 3(A Import 게이트 한 곳 · 두 ZIP 해석 대조 / B reader 공통부 검사 / C ZIP 레코드 직접 파싱) + 게이트 ① 통과(방침) + 검사 게이트 · reader · 컨테이너 세션 · 복구 읽기 · Library Import 를 가로지르는 경계 규칙 + "왜 reader 에는 검사가 없나 · 왜 게이트는 파일을 두 번 푸나" 6개월 뒤 질문 |
| [ADR-0230](Decisions/ADR-0230-편집비트맵캐시는편집세션해제때비운다.md) | 편집 비트맵 캐시는 편집 세션 해제 때 비운다 | Accepted · 부분 대체 → [ADR-0249](Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md) | 2026-10-10 | 렌더링 층, 아키텍처 · 기반 기술 | 실질 대안 2(편집 세션 해제 때 비움 / 비우지 않음) + 사용자 확정(D4 = A) + ADR-0204 적용 형태 2항의 부분 대체 + Image · DI · Rendering 의 캐시 수명 계약을 함께 바꿈 + "왜 앱 수명 캐시를 편집 세션마다 비우나 · 왜 등록이 DI 에 있나" 6개월 뒤 질문 |
| [ADR-0231](Decisions/ADR-0231-상주재계획계기는원본구성변화와저장소의고정전환신호다.md) | 상주 재계획 계기는 원본 구성 변화와 저장소의 고정 전환 신호다 | Accepted | 2026-10-10 | 아키텍처 · 기반 기술, 저장 · 복구 | 실질 대안 4(원본 구성 + 저장소 고정 전환 신호 / 원본 구성 + 저장 호출자 통지 / debounce / 문서 값의 모든 변화) + 사용자 확정(게이트 ① 방침 P10 승인 — 신호 경로는 설계 위임) + Domain 본문 저장소 포트 · Data 세션 저장소 · Application 상주 관리자를 가로지르는 계기 규약 + "왜 글자 입력은 상주 계획을 다시 세우지 않나 · 왜 본문 저장소 포트가 고정 전환 횟수를 내나" 6개월 뒤 질문 |
| [ADR-0232](Decisions/ADR-0232-상주계획은지연계획과저장소세대로검증하는페이지기억을쓴다.md) | 상주 계획은 지연 계획과 저장소 세대로 검증하는 페이지 기억을 쓴다 | Accepted | 2026-10-11 | 아키텍처 · 기반 기술, 렌더링 층 | 실질 대안 2(지연 계획만 / 지연 계획 + 저장소 세대로 검증하는 페이지 기억) + 사용자 확정(게이트 ① D5 = B) + Domain 본문 저장소 포트 · Data 세션 저장소 · Application 상주 관리자를 가로지르는 세대 규약 + "왜 관리자가 페이지 기억을 갖나 · 왜 포트가 세대를 내나 · 왜 저장 직후는 일부만 버리나" 6개월 뒤 질문 |
| [ADR-0233](Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 페이지 단위 명령의 대상은 사이드바 하이라이트 페이지다 | Accepted | 2026-10-11 | 페이지 명령, 페이지 설정 | 실질 대안 3(ViewModel 입력 채널 / 호출 시점 인자 / 엔진 뷰포트 질의) + 사용자 확정(2026-10-03 방향 · 게이트 ① 전체 선택 커서 기준 유지 · 새 페이지 삽입 하이라이트 기준) + Text Editor 명령 계약 · Application 파생 상태 · UI 조립 결선을 가로지르는 대상 권위 규약 + ADR-0093 · 0135 · 0090 · 0034 · 0091 · 0110 의 대상 조항 부분 대체 + "왜 페이지 삭제와 전체 선택의 기준이 다른가" 6개월 뒤 질문 |
| [ADR-0234](Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md) | 페이지 명령 뒤 커서 보존과 적용 전 화면 중앙 자리 유지 | Accepted | 2026-10-11 | 커서 추종 스크롤, 뷰포트 · 화면 배치, 페이지 명령 | 실질 대안(삭제 뒤 커서 A / B / B′ · LAYOUT 뒤 화면 A / B / C) + 사용자 확정(게이트 ① D3 = B′ · D4 = A) + Text Editor 커서 정책 · Application 요청 생산 · Rendering 추종 계약을 가로지르는 규약 + ADR-0071 제외 신호 문장 부분 대체 + "왜 페이지를 지웠는데 커서가 그대로인가 · 왜 LAYOUT 뒤에는 추종하지 않나" 6개월 뒤 질문 |
| [ADR-0235](Decisions/ADR-0235-프레임시간측정은Macrobenchmark와비디버그profileable측정빌드로한다.md) | 프레임 시간 측정은 Jetpack Macrobenchmark 와 비디버그 · profileable 측정 빌드로 한다 | Accepted | 2026-10-11 | 성능 측정, 테스트 체계 | 실질 대안 각 3(측정 수단 — Macrobenchmark 모듈 / adb + gfxinfo 스크립트 / 앱 안 JankStats · 측정 대상 빌드 — 비디버그 profileable · R8 없음 / 같은 빌드 + R8 / debug APK) + 사용자 확정(게이트 ① D1 = A · D2 = A) + 되돌리기 비쌈(Gradle 측정 모듈 · 빌드 유형 · 측정 앱 분리) + "왜 debug 로 재지 않나 · 왜 R8 을 켜지 않았나" 6개월 뒤 질문 |
| [ADR-0236](Decisions/ADR-0236-120Hz목표판정은시나리오별frameOverrunMsP95와측정중120Hz유지다.md) | 120Hz 목표의 판정은 시나리오별 frameOverrunMs P95 ≤ 0 이고, 측정 중 화면 주기 120Hz 유지가 전제다 | Accepted | 2026-10-11 | 성능 측정 | 실질 대안 3(`frameOverrunMs` P95 / `frameDurationCpuMs` P95 ≤ 8.33 ms / `frameOverrunMs` P99) + 사용자 확정(게이트 ① D3 = A) + 기준점 이동(목표 문면이 판정 가능한 정의가 됨) + 시스템 개요 · Renderer Spec · 후속 성능 이슈 AC 를 가로지르는 판정 규약 |
| [ADR-0237](Decisions/ADR-0237-프레임측정은게이트가아니고기준선과성능이슈AC와요청시에만잰다.md) | 프레임 측정은 게이트가 아니다 | Accepted | 2026-10-11 | 성능 측정, 테스트 체계 | 실질 대안 3(비게이트 · 요청 시 / 렌더 · 제스처 이슈마다 측정 + 회귀 판정 / 주기 측정) + 사용자 확정(게이트 ① D4 = A) + 사용자 시간(실기기 단계 길이) + "왜 렌더를 바꿔도 프레임을 재지 않나" 6개월 뒤 질문 |
| [ADR-0238](Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md) | 렌더 파이프라인은 문서만 그리고 화면 표시 효과는 형제 레이어가 그린다 | Accepted · 부분 대체 → [ADR-0311](Decisions/ADR-0311-편집화면페이지chrome은그림자없이용지바로바깥화면1px테두리만그린다.md) | 2026-10-11 | 렌더링 층, 문서 파일 · Library, 색상 팔레트 | 실질 대안(그림자 · 테두리 자리 2 — 형제 레이어 / 파이프라인 안 매체 분기, 테두리 위아래 2, 썸네일 표면 3, 카드 바탕 3, 대체 표시 2) + 사용자 확정(게이트 ① 자리 A · 썸네일 표면 투명 · 대체 표시 문서 렌더, Planning 추가 결정 카드 바탕 `surfaceContainerHighest` · 인접 경계선은 페이지 간격 이슈로 분리) + Rendering · UI 조립 · Library · Export 를 가로지르는 문서 렌더 / 화면 효과 경계 규약 + "왜 배경 렌더러는 그림자를 그리지 않나 · 왜 썸네일 밖이 투명인가" 6개월 뒤 질문 |
| [ADR-0239](Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md) | 원본으로만 그리는 매체의 이미지 디코드 메모리 부족은 출력 실패다 | Accepted · 부분 대체 → [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 2026-10-11 | 렌더링 층, 문서 파일 · Library | 실질 대안 2(현행 대체 표시로 성공 / 원본 매체 출력 실패) + 사용자 확정(게이트 ① 원본 매체 출력 실패 · 화면 현행) + ADR-0219 적용 형태 4항의 매체 한정 부분 대체 + Image · Rendering · Export · Library 를 가로지르는 실패 처리 규약 + "왜 PDF 는 이미지 하나 때문에 통째로 실패하나" 6개월 뒤 질문 |
| [ADR-0240](Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다.md) | 콘텐츠 Canvas 재기록은 가시 페이지 집합 · 문서 변경으로 한정한다 | Accepted · 부분 대체 → [ADR-0250](Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md) | 2026-10-11 | 렌더링 층, 뷰포트 · 화면 배치 | 실질 대안 6(목록 정체성 + 배율 무관 콘텐츠 Canvas 기하 / 목록 정체성만 / 격리 layer translation / 배율 무관 padded 상수 / offscreen 래스터 캐시 / 인접 페이지 prefetch) + 정변환 keystone · 격리 배치(ADR-0028) · 노드 예산(ADR-0099) 을 유지한 채 화면 합성층의 재기록 계기를 정함 + "왜 콘텐츠 Canvas 가 콘텐츠 앵커와 같은 offset 배치이고 가시 페이지 목록을 재사용하나" 6개월 뒤 질문 |
| [ADR-0241](Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md) | 사용자가 확인한 문서 연산은 앱 수명에서 완주하고 결과는 앱 수준 알림으로 뜬다 | Accepted | 2026-10-11 | 앱 셸 · 내비게이션, 문서 파일 · Library, 아키텍처 · 기반 기술 | 실질 대안 3(상태 보유자 수명 / 앱 수명 / 화면 수명 유지 + 취소 비표시) + 사용자 확정(게이트 ① D3 = B) + Library · UI 조립(앱 셸 · Editor 진입 호스트) · Export 호출을 가로지르는 실행 수명 규약 + ADR-0050 원칙의 적용 범위 확장(대체 아님) + "왜 내보내기 결과 Toast 가 Editor 위에 뜨나 · 왜 위로 이동해도 PDF 가 끝나나" 6개월 뒤 질문 |
| [ADR-0242](Decisions/ADR-0242-외부열기성공은Library위로교체해Editor를연다.md) | 외부 열기 성공은 Library 위로 교체해 Editor 를 연다 | Accepted | 2026-10-11 | 앱 셸 · 내비게이션 | 실질 대안 2(현행 쌓기 / Library 위 교체) + 사용자 확정(게이트 ① D1 = B) + "왜 외부 열기 전에 보던 Editor 로 돌아갈 수 없나" 6개월 뒤 질문 |
| [ADR-0243](Decisions/ADR-0243-Library루트back은플랫폼기본처분을따른다.md) | Library 루트의 back 은 플랫폼 기본 처분을 따른다 | Accepted | 2026-10-11 | 앱 셸 · 내비게이션 | 실질 대안 2(플랫폼 기본 / 현행 `finish()`) + 사용자 확정(게이트 ① D2 = A) + "왜 back 으로 앱이 끝나지 않나 · 왜 외부 열기로 연 task 에서는 끝나나" 6개월 뒤 질문 |
| [ADR-0244](Decisions/ADR-0244-내보내기실패시내용이비워진대상문서는지운다.md) | 내보내기가 실패하면 내용이 비워진 대상 문서는 지운다 | Accepted | 2026-10-11 | 문서 파일 · Library | 실질 대안 3(삭제 시도 / 남기고 안내 / 현행) + 사용자 확정(게이트 ① D4 = A) + 사용자 파일을 지우는 동작 + Library · Editor 의 세 내보내기 경로를 가로지르는 실패 처분 규약 + "왜 실패한 내보내기 파일이 사라졌나 · 왜 어떤 실패는 파일을 남기나" 6개월 뒤 질문 |
| [ADR-0245](Decisions/ADR-0245-외부열기를받는Activity는앱의단일task에둔다.md) | 외부 열기를 받는 Activity 는 앱의 단일 task 에 둔다 | Accepted | 2026-10-11 | 앱 셸 · 내비게이션 | 실질 대안 2(`singleTop` 유지 + 인스턴스별 대기열 / `singleTask`) + 사용자 확정(게이트 ② D5 = B) + 매니페스트 task 동작이라 되돌리면 외부 열기 · back 동작이 함께 바뀜 + "왜 다른 앱에서 연 문서가 그 앱 위에 뜨지 않나" 6개월 뒤 질문 |
| [ADR-0246](Decisions/ADR-0246-편집화면의프레임단위상태는그리는단계에서읽고뷰포트변환은composition밖에서읽는다.md) | 편집 화면의 프레임 단위 상태는 그리는 단계에서 읽고 뷰포트 변환은 composition 밖에서 읽는다 | Accepted · 부분 대체 → [ADR-0248](Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다.md) · [ADR-0250](Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md) | 2026-10-11 | 렌더링 층, 뷰포트 · 화면 배치 | 실질 대안 3(변환 축 포함 / 제외 / pan 만) + 상위 구독 형태 대안 2(ViewModel 파생 흐름 공개 / presentation 흐름 사상) + 변환 노드 modifier 형태(keystone 표면)와 조상 clip 봉인 관측 축을 바꿔 되돌리기 비쌈 + Editor 화면 · 콘텐츠 캔버스 · 레이어를 가로지르는 읽기 단계 규칙 + "왜 레이어가 값이 아니라 provider 를 받고 변환 노드가 블록형 graphicsLayer 인가" 6개월 뒤 질문 |
| [ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 편집 화면 원본 이미지 비트맵은 그리기 밖에서 디코드하고 준비 전에는 LOD 를 그린다 | Accepted | 2026-10-14 | 렌더링 층, 뷰포트 · 화면 배치 | 실질 대안 디코드 자리 3(그리기 밖 작업자 + 준비 전 LOD / 동기 유지 + 비용 절감 / 상주 관리자 선디코드) · 화면 원본 메모리 부족 처분 2(대체 표시 / LOD 유지) · 보존 범위 3(보이는 사진 보존 + 50 MiB LRU / 상한 확대 / 이웃 미리 디코드) + 사용자 확정(게이트 ① D1 보존 범위 정의 · C-1 · C-2 승인) + ADR-0217 LOD 표시 문면 · ADR-0219 4항 · ADR-0239 2항의 편집 화면 몫 부분 대체 + Image · Rendering · UI 조립을 가로지르는 렌더 규칙 + "왜 원본이 메모리에 있는데 사진이 잠깐 흐리게 보이나 · 왜 화면 밖 사진의 비트맵을 일부만 남기나" 6개월 뒤 질문 |
| [ADR-0248](Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다.md) | 편집 화면의 뷰포트 변환은 명시 GraphicsLayer 속성으로 배치 단계에서 반영한다 | Accepted | 2026-10-14 | 렌더링 층, 뷰포트 · 화면 배치 | 실질 대안 3(명시 GraphicsLayer / 그리기 단계 변환 / 캔버스 별도 ComposeView) + 사용자 확정(게이트 ① D1 = A) + 변환 노드의 반영 메커니즘(keystone 표면)과 조상 clip 봉인 관측 경로를 바꿔 되돌리기 비쌈 + Compose 비공개 거동(명시 layer 통지 우회 · live 좌표 행렬)에 기대 판본 상향 때 재확인 필요 + "왜 변환 노드가 블록형 graphicsLayer 가 아니라 배치 단계에서 명시 layer 에 쓰나" 6개월 뒤 질문 |
| [ADR-0249](Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md) | 편집 이미지 비트맵 캐시는 지금 편집 세션의 해제에서만 전부 비운다 | Accepted | 2026-10-14 | 렌더링 층, 아키텍처 · 기반 기술 | 실질 대안 처분 3(세션 표지 / 해제 뒤 준비 신호 1 회 / 세션별 캐시) · 판별 수단 2(요청의 세션 표지 / 해제 때 보존 범위 밖 요청 버림) + 사용자 확정(확인 요청 C-3 승인) + ADR-0230 적용 형태 1 · 2항의 부분 대체 + Image · DI · Rendering · UI 조립의 캐시 수명 계약을 함께 바꿈 + "왜 앞 편집 세션의 해제가 캐시를 다 비우지 않나" 6개월 뒤 질문 |
| [ADR-0250](Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md) | 편집 화면 변환 노드의 여백은 viewport 를 최소 배율로 나눈 값으로 배율과 무관하게 둔다 | Accepted | 2026-10-14 | 렌더링 층, 뷰포트 · 화면 배치 | 실질 대안 3(viewport / 최소 배율 여백 / 여백 0 / pinch 범위 제외) + 사용자 확정(게이트 ① D2 = B · 게이트 ② D5 = A) + 변환 노드 크기 · content origin 배치 산식(keystone 표면)과 노드 예산 절사 빈도를 바꿔 되돌리기 비쌈 + ADR-0240 이 기각한 선택지를 채택해 "왜 그때 기각한 여백을 지금 쓰나" 6개월 뒤 질문 |
| [ADR-0251](Decisions/ADR-0251-메모리품질목표의지표는Library유휴대비증분PSS이고수치는기준선뒤에정한다.md) | 메모리 품질 목표의 지표는 같은 회차 Library 유휴 대비 증분 PSS 다 | Accepted | 2026-10-14 | 성능 측정 | 실질 대안 지표 3(유휴 대비 증분 PSS / GC 직후 Java 힙 / 전체 앱 PSS 절대값) · 수치 3(200 MiB 유지 / 기준선 뒤 결정 / 힙 상한 비례) + 사용자 확정(게이트 ① D1 = A · D2 = B — 수치는 권장안 역전) + 품질 목표 · Renderer 성능 목표 · Foundation 상태 크기 상한 근거가 함께 쓰는 모듈 횡단 정의 + "왜 전체 앱 PSS 가 아닌가 · 왜 수치를 비워 뒀나" 6개월 뒤 질문 |
| [ADR-0252](Decisions/ADR-0252-메모리측정은dumpsysmeminfo와반복전후힙덤프의호스트비교로한다.md) | 메모리 측정은 adb 의 dumpsys meminfo(GC 직후)와 반복 전후 힙 덤프의 호스트 비교로 한다 | Accepted | 2026-10-14 | 성능 측정, 테스트 체계 | 실질 대안 3(adb dumpsys meminfo + 힙 덤프 호스트 비교 / Macrobenchmark 메모리 시나리오 / LeakCanary 병행) + 사용자 확정(게이트 ① D4 = A) + 측정 도구 · QA 문서 · 실기기 절차가 함께 쓰는 규약 + "프레임은 Macrobenchmark 인데 왜 메모리는 adb 절차인가" 6개월 뒤 질문 |
| [ADR-0253](Decisions/ADR-0253-앱매니페스트에largeHeap을선언한다.md) | 앱 매니페스트에 largeHeap 을 선언한다 | Accepted | 2026-10-14 | 아키텍처 · 기반 기술 | 실질 대안 2(largeHeap 선언 / 미선언) + 사용자 지시(게이트 ①) + 힙 상한을 입력으로 쓰는 원본 상주 예산(ADR-0225)과 맞물린 모듈 횡단 영향 + "기준 기기에서 효과가 없는데 왜 선언했나" 6개월 뒤 질문 |
| [ADR-0254](Decisions/ADR-0254-pagelocal좌표를content픽셀에놓는위치계산은공개위치합성함수하나가맡는다.md) | page-local 좌표를 content 픽셀에 놓는 위치 계산은 공개 위치 합성 함수 하나가 맡는다 | Accepted | 2026-10-14 | 좌표 · 단위, 아키텍처 · 기반 기술 | 실질 대안 4(명목 권위 확장 / 등재 정정 + 손 조립 등재 / 폐지 + 공개 위치 합성 함수 / 등재만 정정) + 사용자 확정(게이트 ① D1 = C) + Layout · Rendering · UI 조립 · Handwriting 의 위치 계산 진입점과 domain 의존 경계를 함께 바꿔 모듈 횡단 + "왜 위치 계산 권위가 domain 이 아니라 presentation 의 순수 함수인가" 6개월 뒤 질문 |
| [ADR-0255](Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md) | 렌더 경로의 dpi 는 매체 문맥 하나에서 읽고 렌더러는 dpi 를 생성 인자로 받지 않는다 | Accepted | 2026-10-14 | 렌더링 층, 아키텍처 · 기반 기술 | 실질 대안 2(공시만 / 렌더러 dpi 를 매체 문맥 하나로) + 텍스트 래스터 풀 형태 대안 3(스코프 dpi 유지 / 획득 인자 dpi / 렌더러가 문맥 dpi 인스턴스 소유) + 사용자 확정(게이트 ① D2 = B) + 도형 · 이미지 · 손글씨 · 텍스트 렌더러와 세 렌더 스택 · DI 의 dpi 계약을 함께 바꿔 되돌리기 비쌈 + ADR-0123 형태와의 관계를 6개월 뒤 묻게 됨 |
| [ADR-0256](Decisions/ADR-0256-LayoutEngine은역할인터페이스의합성으로두고소비자는쓰는역할타입만받는다.md) | LayoutEngine 은 역할 인터페이스의 합성으로 두고 소비자는 쓰는 역할 타입만 받는다 | Accepted | 2026-10-15 | 텍스트 레이아웃 · 측정, 아키텍처 · 기반 기술 | 실질 대안 2(인터페이스 유지 / 역할 인터페이스 + 합성 유지) + 사용자 확정(게이트 ① D2 = B) + 렌더러 · 화면 질의 · 이미지 배치 소비자와 편집 엔진 · 렌더 스택 · DI 의 엔진 의존 타입을 함께 정해 모듈 횡단 + "왜 렌더러는 좁은 타입을 받는데 렌더 스택 · 편집 의존 묶음의 보유 필드는 합성 타입인가" 를 6개월 뒤 묻게 됨 |
| [ADR-0257](Decisions/ADR-0257-편집화면뷰포트writer는중재기하나가코드에적힌순서로처리한다.md) | 편집 화면 뷰포트 writer 는 중재기 하나가 코드에 적힌 순서로 처리한다 | Accepted | 2026-10-15 | 뷰포트 · 화면 배치, 테스트 체계 | 실질 대안 3(구조로 고정 — 중재기 / 선언 순서 계약 유지 + 검증 교체 / 문서화만) + 사용자 확정(게이트 ① D2 = A) + 뷰포트 keystone 변환의 writer 실행 구조와 UI 조립 · Renderer Spec 의 순서 계약을 함께 바꿔 되돌리기 비쌈 + "왜 효과 선언 순서가 아니라 중재기인가" 6개월 뒤 질문 |
| [ADR-0258](Decisions/ADR-0258-편집엔진공개인터페이스는프로덕션소비자가쓰는멤버로한정하고UndoRedo는명령실행으로만들어간다.md) | 편집 엔진 공개 인터페이스는 프로덕션 소비자가 쓰는 멤버로 한정하고 Undo · Redo 는 명령 실행으로만 들어간다 | Accepted | 2026-10-15 | 아키텍처 · 기반 기술, Undo · Redo | 실질 대안 4(16멤버 유지 / 실행 · 질의 역할 인터페이스 + 합성 / 미사용 질의 4개만 제거 / 미사용 6멤버 제거) + 사용자 확정(게이트 ① D1 = D) + 편집 엔진 공개 계약(editor Spec §13.1)을 줄이고 Undo · Redo 진입을 명령 실행 하나로 모아 되돌리기 비쌈 + "왜 편집 엔진에 caret 좌표 질의나 `undo()` 가 없는가" 를 6개월 뒤 묻게 됨 |
| [ADR-0259](Decisions/ADR-0259-Run분할산식은공용함수하나가맡고서로게이트경계보정은호출자가경계정책인자로고른다.md) | Run 분할 산식은 공용 함수 하나가 맡고 서로게이트 경계 보정은 호출자가 경계 정책 인자로 고른다 | Accepted | 2026-10-15 | 텍스트 편집 명령, 페이지 구조 · 오버플로 | 실질 대안 3(단일 소유 + 호출자 경계 정책 / 두 벌 유지 + 차이 명시 / 단일 소유 + 편집에도 보정) + 사용자 확정(게이트 ① D3 = A) + 편집 엔진 · 레이아웃 엔진이 함께 쓰는 산식의 소재(`domain/document`)와 경계 정책 인자를 정해 모듈 횡단 + "왜 편집기 분할은 서로게이트 쌍을 보정하지 않는가" 를 6개월 뒤 묻게 됨 |
| [ADR-0260](Decisions/ADR-0260-편집명령의실행속성은편집엔진의전수분기하나가소유하고명령타입에두지않는다.md) | 편집 명령의 실행 속성은 편집 엔진의 전수 분기 하나가 소유하고 명령 타입에 두지 않는다 | Accepted | 2026-10-15 | 아키텍처 · 기반 기술, 텍스트 편집 명령, Undo · Redo | 실질 대안 3(속성별 전수 분기 넷 / 명령 타입에 속성 선언 / 엔진의 전수 분기 하나) + 사용자 승인(게이트 ① 방침) + 새 편집 명령을 더하는 모든 이슈가 따르는 확장 규약 + "왜 Undo · debounce 속성이 `EditorCommand` 에 없는가" 를 6개월 뒤 묻게 됨 |
| [ADR-0261](Decisions/ADR-0261-제스처진입판정은엔진의대기상태누르기전이하나가내리고그리기진행은그리기경로가소유한다.md) | 제스처 진입 판정은 엔진의 대기 상태 누르기 전이 하나가 내리고 그리기 진행은 그리기 경로가 소유한다 | Accepted | 2026-10-15 | 입력 제스처 공통, 손글씨 · 그리기 | 실질 대안 3(그리기 진행까지 엔진 이관 / 진입 판정 순수 함수 분리 / 엔진 대기 상태 누르기 전이를 진입 라우팅의 단일 권위로) + 사용자 확정(게이트 ① D1 = C) + 엔진-어댑터 경계 계약(진입 라우팅 · 엔진 어휘 · gesture Spec 전이표)을 함께 바꿔 되돌리기 비쌈 + "왜 엔진이 그리기 진행을 판정하지 않는가" 6개월 뒤 질문 |
| [ADR-0262](Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md) | 렌더 스택 조립은 Rendering 모듈의 조립 함수 하나가 맡고 매체 차이는 이미지 비트맵 캐시 인자로만 표현한다 | Accepted | 2026-10-16 | 아키텍처 · 기반 기술, 렌더링 층 | 실질 대안 3(세 조립을 조립 함수 하나로 / 격리 두 조립만 합치고 구성 동등 가드 / 세 조립 유지 + 가드만) + 사용자 확정(게이트 ① D1 = A) + 편집 스코프 DI · PDF · 썸네일 세 매체의 렌더 그래프 조립 자리와 편집 의존 묶음을 함께 바꿔 모듈 횡단 + "왜 편집 화면 렌더 부품은 DI 로 주입되지 않는가 · 왜 매체 래스터 DPI 상수가 스택 팩토리가 아니라 매체 소비자에 있는가" 를 6개월 뒤 묻게 됨 |
| [ADR-0263](Decisions/ADR-0263-PDF페이지박스는실효치수를정수반올림한pt다.md) | PDF 페이지 박스는 실효 치수를 정수 반올림한 pt 다 | Accepted | 2026-10-16 | 좌표 · 단위, 문서 파일 · Library | 실질 대안 3(버림 / 반올림 / 올림) + 반올림 산식 대안 2(실수 환산 뒤 반올림 / 정수 half-up) + 이슈 수용 기준("PDF 박스 반올림 정합")과 게이트 ① 방침 확정 + 내보낸 모든 PDF 의 페이지 박스와 Export Spec 불변식을 바꿔 되돌리기 비쌈 + "왜 A4 PDF 가 841 이 아니라 842 pt 이고 박스가 렌더 extent 보다 큰 띠를 칠하지 않는가" 를 6개월 뒤 묻게 됨 |
| [ADR-0264](Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다.md) | 줄 가로 배치는 도메인 단일 산식이 정하고 렌더와 레이아웃 질의가 같은 값을 소비한다 | Accepted | 2026-10-16 | 텍스트 레이아웃 · 측정, 렌더링 층, 커서 | 실질 대안 다축(양쪽 정렬 범위 3 — 제외 / 글자 사이 균등 분배 / 공백 분배 · 첫 줄 들여쓰기 3 — 줄 시작 X 포함 / 포함 + 게이트 유지 / 제외 · 배치 소재 3 — 줄바꿈기 / 렌더 · 질의 매번 / 줄 레이아웃 생성 지점 · 양쪽 정렬 그리기 2 — 글자 간격 Paint / 단위별 drawText) + 사용자 확정(게이트 ① D1 = B · D5 = A · D6 = A) + 렌더 · 레이아웃 질의 · PDF · 썸네일이 같은 줄 시작 X 를 소비하는 모듈 횡단 규약 + 렌더러 명세 장식 계약 개정 + ADR-0061 성립 전제 조항 부분 대체 |
| [ADR-0265](Decisions/ADR-0265-적중게이트의텍스트extent는그페이지가시줄상자의합집합이다.md) | 적중 게이트의 텍스트 extent 는 그 페이지 가시 줄 상자의 합집합이다 | Accepted | 2026-10-16 | 텍스트 레이아웃 · 측정 | 실질 대안 3(가시 줄 상자 합집합 / 문단 전체 최대 줄 폭 유지 / 들여쓰기 제외) + 사용자 확정(게이트 ① D6 = A — 재개봉 금지 목록의 예외 승인) + ADR-0102 4항 부분 대체(결정 역전) + "왜 extent 를 문단 최대 폭에서 줄 상자로 바꿨나" 를 6개월 뒤 묻게 됨 |
| [ADR-0266](Decisions/ADR-0266-줄간격으로늘어난공간은글자위에두고caret은글자높이선택은줄박스를쓴다.md) | 줄 간격으로 늘어난 공간은 글자 위에 두고 caret 은 글자 높이, 선택은 줄 박스를 쓴다 | Accepted | 2026-10-16 | 텍스트 레이아웃 · 측정, 커서, 렌더링 층 | 실질 대안 3(늘어난 공간 글자 아래 · 줄 박스 / 글자 위 · 줄 박스 / 글자 위 · caret 글자 높이 · 선택 줄 박스) + 사용자 확정(게이트 ① D2 = C) + 줄바꿈기 · caret · 조합 밑줄 · caret 소비자를 함께 정하는 편집 기하 횡단 + ADR-0193 귀결 (−) 해소 |
| [ADR-0267](Decisions/ADR-0267-여러문단선택의정렬줄간격표시는모두같을때만보이고섞이면꺼짐빈칸이다.md) | 여러 문단 선택의 정렬 · 줄 간격 표시는 모두 같을 때만 보이고 섞이면 꺼짐 · 빈 칸이다 | Accepted | 2026-10-16 | 텍스트 편집 명령, 텍스트 선택 | 실질 대안 2(커서 문단 값 / 모두 같을 때만 표시 · 섞이면 꺼짐 · 빈 칸) + 사용자 확정(게이트 ① D4 = B) + ADR-0187 혼합 표시 원칙의 문단 서식 확장과 표시 · 적용 범위 단일 함수를 6개월 뒤 묻게 됨 |
| [ADR-0268](Decisions/ADR-0268-HOME탭앵커열기의줄간격칸편집중값제자리확정.md) | HOME 탭 앵커 열기는 줄 간격 칸의 편집 중 값을 focus 를 놓지 않고 그 자리에서 확정한다 | Accepted | 2026-10-16 | focus · 편집형 필드, 텍스트 선택 | 실질 대안 3(LAYOUT 탭과 같은 focus 해제 → blur 확정 / 제자리 확정 · focus · 양보 · 선택 유지 / HOME 앵커 확정 규약 미적용) + 사용자 확정(구현 중 범위 안 조정 승인) + ADR-0113 의 글꼴 크기 앵커 제외 항 · 앵커 직접 확정 금지 문면의 HOME 탭 부분 대체(결정 역전) + 탭마다 앵커 확정 기제가 다른 이유를 6개월 뒤 묻게 됨 |
| [ADR-0269](Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md) | 이미지 삽입 원본 크기는 기기와 무관한 고정 96 dpi 로 환산한다 | Accepted | 2026-10-16 | 이미지 삽입, 좌표 · 단위 | 실질 대안 환산 기준 3(호출 시점 기기 dpi / 고정 dpi / 이미지 메타데이터 dpi) · 값 3(96 / 160 / 72) + 사용자 확정(게이트 ① D1 = B · D2 = A) + ADR-0166 의 "기기 dpi 의존은 남긴다" · 4항 부분 대체 + 문서 안 삽입 크기를 바꿔 되돌리기 비쌈 + 결정론성 · DPI 권위 횡단 규약 + "왜 이미지가 96 dpi 크기로 들어가고 표시 크기 설정과 무관한가" 를 6개월 뒤 묻게 됨 |
| [ADR-0270](Decisions/ADR-0270-삽입이미지의원본형식은PNGJPEGWebP로닫고바이트로판별하며그밖형식은다시부호화한다.md) | 삽입 이미지의 원본 형식은 PNG · JPEG · WebP 로 닫고 바이트로 판별하며 그 밖 형식은 다시 부호화한다 | Accepted | 2026-10-16 | 이미지 삽입, 문서 파일 · Library | 실질 대안 처분 3(원본 그대로 수용 / 세 형식만 받기 / 세 형식으로 다시 부호화) · MIME 출처 2(제공자 값 / 바이트 판별) + 사용자 확정(게이트 ① D3 = C · 방침 확정) + `.dnote` 가 담는 이미지 형식 집합과 media 이름 규칙이라는 Image · dnote · Domain Model 횡단 규약 + 세 형식 밖 원본을 보존하지 않아 되돌리기 비쌈 + "왜 HEIC 사진이 JPEG 로 바뀌어 들어가고 옛 문서에는 .png 이름의 HEIC 가 있나" 를 6개월 뒤 묻게 됨 |
| [ADR-0271](Decisions/ADR-0271-편집형칸편집중문서조작이탈은조작이커서를옮기기전에칸의편집을확정한다.md) | 편집형 칸 편집 중 문서 조작 이탈은 조작이 커서 · 선택을 옮기기 전에 칸의 편집을 확정한다 | Accepted | 2026-10-16 | focus · 편집형 필드, 텍스트 선택 | 실질 대안 3(tap 처리 전 확정 · 편집 시작 선택에 적용 / tap 한 커서 문단에 적용 / 편집 취소) + 사용자 확정 + 입력 계층 실행 직전 훅과 편집형 칸 일반(LAYOUT mm 칸 포함)의 이탈 거동을 바꿔 되돌리기 비쌈 + 문서 tap 이 왜 칸을 먼저 확정하는지 6개월 뒤 묻게 됨 |
| [ADR-0272](Decisions/ADR-0272-로그는로깅포트와Android구현객체하나로내고비디버그빌드는info이상을낸다.md) | 로그는 로깅 포트와 Android 구현 객체 하나로 내고 비디버그 빌드는 info 이상을 낸다 | Accepted · 부분 대체 → [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 2026-10-16 | 아키텍처 · 기반 기술 | 실질 대안 presentation 수단 3(정적 진입점 / 직접 호출 + 가드 게이트 / 포트 주입) · 비디버그 출력 수준 3(error 만 / warning 이상 / info 이상) + 사용자 확정(게이트 ① D1 = A · D2 = C) + domain · data · application · presentation 전 계층의 로그 수단과 release · 측정 빌드 출력이라는 모듈 횡단 규약 + "왜 release 에 경고가 나가고 presentation 만 Android 구현 객체를 직접 부르는가" 를 6개월 뒤 묻게 됨 |
| [ADR-0273](Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md) | 편집형 칸 확정이 레이아웃을 바꾼 뒤의 텍스트 좌표 조작은 화면에 그려진 확정 전 레이아웃으로 위치를 해석한다 | Accepted | 2026-10-16 | 커서, 텍스트 선택, focus · 편집형 필드 | 실질 대안 3(확정 전 레이아웃으로 해석 / 확정 뒤 레이아웃 유지 / 확정한 조작은 커서를 옮기지 않음) + 실현 대안 2(좌표 명령에 해석 기준 문서 / 입력 계층의 위치 선해상) + 사용자 확정 + 편집 엔진 좌표 명령 세 갈래의 공개 형태와 입력 계층의 명령 생성을 함께 바꾸는 모듈 횡단 규약 + 왜 좌표 명령이 문서를 싣는지 6개월 뒤 묻게 됨 |
| [ADR-0274](Decisions/ADR-0274-도형이미지회전은화면상각도를90도배수에자석형으로붙이고Shift와설정으로끈다.md) | 도형·이미지 회전은 화면상 각도를 90° 배수에 자석형으로 붙이고 Shift 와 설정으로 끈다 | Accepted | 2026-10-17 | 도형 · 이미지 조작, 입력 제스처 공통 | 실질 대안 다축(목표 간격 3 — 90° / 45° / 15° · 사상 3 — 자석형 / 연속형 / 단계형 · 해제 3 — Shift / 없음 / 설정 토글 · 시각 피드백 3 · 선 · 화살표 기준 2 — 저장 회전 / 화면상 방향 · 회전 산출 구조 2 — grab 기준 재계산 / 증분 + 원시 누적) + 사용자 확정(게이트 ① D1 = A · D2 = A · D3 = A + C · D4 = A · D5 = B) + Layout 산식 · 조작 controller · element 재구성 계약 · 입력 어댑터 · 사용자 설정을 가로지르는 규약 + "왜 목표 근처 각도는 Shift 없이 못 만들고 선은 저장 회전이 0 이 아닌가" 를 6개월 뒤 묻게 됨 |
| [ADR-0275](Decisions/ADR-0275-번들서드파티고지의정본은APK자산LICENSEtxt하나이고앱화면은그전문을보인다.md) | 번들 서드파티 고지의 정본은 APK 자산 LICENSE.txt 하나이고 앱 화면은 그 전문을 보인다 | Accepted · 부분 대체 → [ADR-0312](Decisions/ADR-0312-제품이름Typen과패키지파일형식식별자변경.md) | 2026-10-17 | 아키텍처 · 기반 기술, 앱 셸 · 내비게이션 | 실질 대안 고지 범위 3(폰트 · 아이콘만 / 런타임 라이브러리 수기 묶음 기재 / 고지 생성 플러그인) · 화면 형태 2(전문 한 장 / 목록 + 상세) + 사용자 확정(게이트 ① D1 = B · D2 = A) + "왜 고지 생성 플러그인을 쓰지 않았나 · 왜 목록 화면이 아닌가" 를 6개월 뒤 묻게 됨 |
| [ADR-0276](Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md) | 이미지 자르기 모드의 회전은 crop rect 를 돌리고 이미지는 화면에 고정하며, crop rect 는 잡은 크기를 상한으로 줄었다 커지고, crop rect 안을 끌면 크기를 지킨 채 source rect 안에서 옮긴다 | Accepted | 2026-10-17 | 도형 · 이미지 조작, 입력 제스처 공통 | 실질 대안 다축(회전 대상 3 — 이미지 전체 / crop rect 만 / 이미지만 · 덮지 못할 때 3 — 이미지 확대 / crop rect 축소 / 빈 모서리 · 상한 기억 시점 2 · 범위 2 · 스냅 축 3 — 화면 축 / 둘 다 / 이미지 축 · 놓은 뒤 핸들 자리 2 · 페이지 밖 3 — 놓는 순간 함께 이동 / crop rect 만 이동 / 끝낼 때 이동 · crop rect 끌기 2 · 이동 경계 2 — 가장 가까운 점 / 벽 따라 미끄러짐 · 자르기 중 길게 누르기 2 — 메뉴 없음 / crop rect 안만 · 막는 범위 2 — 자르는 이미지만 / 모든 element · crop rect 밖 down 2 — 선택 밖 / 무동작) + 사용자 확정(D1 = B — crop rect 회전으로 정정 · D2 = B · C-2 · D3 = A · D5 = B · D6 = A · D7 이미지 축만 · D9 = A · D10 = A · D11 자르는 이미지만, crop rect 드래그 요구) + 조작 상태 머신 · 입력 어댑터 · crop 산식 · 렌더를 함께 바꾸는 모듈 횡단 + 왜 crop rect 가 회전 중 줄어드는지 · 왜 돌아 있는 이미지에서 화면 수평에 붙지 않는지 6개월 뒤 묻게 됨 |
| [ADR-0277](Decisions/ADR-0277-이미지crop은source분율공간의평행사변형으로표현하고형식을40으로올리며committed렌더를한경로로둔다.md) | 이미지 crop 은 source 분율 공간의 평행사변형으로 표현하고 .dnote 형식을 4.0 으로 올리며, committed 렌더를 clip 과 행렬의 한 경로로 둔다 | Accepted | 2026-10-17 | 문서 파일 · Library, 도형 · 이미지 조작, 렌더링 층 | 실질 대안 다축(표현 3 — 분율 + 기울기 / 평행사변형 / EMU affine · 형식 bump 2 — minor 정책 예외 / major · 무-crop 접기 2 · committed 렌더 2 — 경로 둘 / 한 경로) + 되돌리기 비쌈(`.dnote` 형식 Major 4.0 — 구 앱 열기 거부, 저장된 문서의 표현) + 모델 · 형식 · 산식 · 세 매체 렌더를 함께 바꾸는 모듈 횡단 + 사용자 확정(리사이즈는 crop rect 기준) + 왜 crop 이 평행사변형인지 · 왜 major 인지 6개월 뒤 묻게 됨 |
| [ADR-0278](Decisions/ADR-0278-화면dim은테마scrim에두단계농도를씌운정의하나와구멍뚫기그리기하나로둔다.md) | 화면 dim 은 테마 scrim 에 두 단계 농도를 씌운 정의 하나와 구멍 뚫기 그리기 하나로 두고, 이미지 자르기 모드는 source rect 밖을 2단계 · source rect 안 crop rect 밖을 1단계로 어둡게 한다 | Accepted | 2026-10-17 | 렌더링 층, 색상 팔레트, 이미지 삽입 | 실질 대안 다축(단계 2 — 소비자별 상수 / 단계 정의 하나 · 그리기 표면 2 — Compose 통일 / Android Canvas 함수 · 자르기 dim 2 — 한 단계 / 두 단계 · 2단계 시작값 2 — 0.36 / 0.5) + 팔레트 · 스포이드 · 이미지 배치 · 자르기 미리보기 네 소비자의 모듈 횡단 규약 + 사용자 요구(dim 2단계 · 통합) + 왜 dim 정의가 테마에 있고 그리기가 렌더 모듈에 있는지 6개월 뒤 묻게 됨 |
| [ADR-0279](Decisions/ADR-0279-수식은고정버전typst공식엔진을네이티브로내장해조판하고Frame을앱렌더러가그린다.md) | 수식은 고정 버전 typst 공식 엔진을 네이티브로 내장해 조판하고 엔진의 Frame 을 앱 렌더러가 그린다 | Accepted | 2026-10-18 | 수식, 아키텍처 · 기반 기술 | 실질 대안 엔진 3(typst 공식 엔진 내장 / 자체 Kotlin 조판기 / LaTeX 변환 + RaTeX) · 결과 수신 4(Frame 레코드 / SVG / PNG / PDF) · 수식 폰트 3 · 네이티브 라이브러리 공급 3 + 사용자 확정(게이트 ① D2 = A · D4 = A · D10 = A) + 빌드 체계 · APK 크기 · 수식 모듈 신설이라 되돌리기 비쌈 + "왜 typst 를 다시 구현하지 않고 Rust 엔진을 넣었나 · 왜 결정론을 엔진 고정으로 얻나" 를 6개월 뒤 묻게 됨 |
| [ADR-0280](Decisions/ADR-0280-수식의조판결과는문서에저장되는그림의정본이고고칠때만다시조판한다.md) | 수식의 조판 결과는 문서에 저장되는 그림의 정본이고 고칠 때만 다시 조판한다 | Accepted · 부분 대체 → [ADR-0287](Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md) | 2026-10-18 | 수식, 문서 파일 · Library, 텍스트 레이아웃 · 측정 | 실질 대안 3(저장 안 함 / 엔진 판이 다르면 재조판 / 고칠 때만 재조판) + 사용자 확정(게이트 ① D9 = C) + `.dnote` wire · 레이아웃 · 결정론 규약을 가로지름 + 문서 데이터라 되돌리기 비쌈 + "왜 조판 결과를 캐시가 아니라 문서에 저장하고 엔진 판으로 무효화하지 않나" 를 6개월 뒤 묻게 됨 |
| [ADR-0281](Decisions/ADR-0281-수식은텍스트흐름안의원자이고인라인은대체문자1자블록은수식하나의문단이며수식끼리독립이다.md) | 수식은 텍스트 흐름 안의 원자다 | Accepted | 2026-10-18 | 수식, 텍스트 편집 명령, 텍스트 레이아웃 · 측정 | 실질 대안 블록 수식 자리 3(문단 / `PageElement` 새 종류 / 둘 다) · 수식 사이 정의 공유 2(수식마다 독립 / 문서 머리말) + 사용자 확정(게이트 ① D5 = A · D8 = A) + 문서 모델 · 레이아웃 · 편집 엔진 · wire 를 가로지르는 규약 + "왜 블록 수식이 element 가 아니라 문단이고 수식끼리 매크로를 공유할 수 없나" 를 6개월 뒤 묻게 됨 |
| [ADR-0282](Decisions/ADR-0282-수식은편집패널에서넣고고치며조판은패널미리보기단계에서끝내레이아웃과편집명령이엔진을기다리지않는다.md) | 수식은 편집 패널에서 넣고 고치며, 조판은 패널 미리보기 단계에서 끝내 레이아웃과 편집 명령이 엔진을 기다리지 않는다 | Accepted · 부분 대체 → [ADR-0289](Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 2026-10-18 | 수식, 텍스트 레이아웃 · 측정 | 실질 대안 3(편집 패널 / 패널 + 본문 `$…$` 타이핑 변환 / 본문 인라인 펼침) + 사용자 확정(게이트 ① D6 = A) + UI · 편집 명령 · 레이아웃을 가로지르는 "레이아웃은 엔진을 부르지 않는다" 규약 + "왜 본문에서 `$` 로 수식을 바로 쓰지 못하나" 를 6개월 뒤 묻게 됨 |
| [ADR-0283](Decisions/ADR-0283-수식이섞인선택의복사는한클립에앱전용표현과평문typst소스를함께싣는다.md) | 수식이 섞인 선택의 복사는 한 클립에 앱 전용 표현과 평문 typst 소스를 함께 싣는다 | Accepted | 2026-10-18 | 수식, 텍스트 편집 명령 | 실질 대안 3(평문만 / 붙여넣기 `$…$` 인식 / 앱 전용 표현 + 평문 병기) + 사용자 확정(게이트 ① D7 = C) + 클립보드 host · 선택 텍스트 추출 · 붙여넣기 명령을 가로지름 + "왜 다른 앱에서 붙인 `$…$` 는 수식이 되지 않나" 를 6개월 뒤 묻게 됨 |
| [ADR-0284](Decisions/ADR-0284-수식소스가정한색은그색으로그리고색을정하지않은부분만글자색을따른다.md) | 수식 소스가 정한 색은 그 색으로 그리고 색을 정하지 않은 부분만 글자 색을 따른다 | Accepted | 2026-10-18 | 수식, 렌더링 층 | 실질 대안 2(소스 지정 색 유지 / 수식 전체 글자 색) + 사용자 확정(게이트 ① D1 = A) + 칠이 문서에 저장되는 조판 결과의 형상이라 되돌리기 비쌈 + "왜 툴바 글자 색이 어떤 수식 부분에는 듣지 않나" 를 6개월 뒤 묻게 됨 |
| [ADR-0285](Decisions/ADR-0285-수식조판의시간제한은기다림을끊고계산중인작업자를버려교체하며버린작업자는하나까지둔다.md) | 수식 조판의 시간 제한은 기다림을 끊고 계산 중인 작업자를 버려 교체하며 버린 작업자는 하나까지 둔다 | Accepted | 2026-10-18 | 수식 | 실질 대안 4(작업자 교체 / 별도 프로세스 / 엔진 패치 / 줄 세움) + 게이트 ① 방침 승인 + "시간 초과는 다시 시도할 실패" 규약이 문서 로드 조판 · 편집 패널을 가로지름 + "왜 정상 수식이 시간 초과로 실패할 수 있나" 를 6개월 뒤 묻게 됨 |
| [ADR-0286](Decisions/ADR-0286-수식조각은Run의선택키로싣고형식을41로올린다.md) | 수식 조각은 Run 의 선택 키로 싣고 .dnote 형식을 4.1 로 올린다 | Accepted | 2026-10-18 | 수식, 문서 파일 · Library | 실질 대안 3(minor 선택 키 / major / 옛 reader 해석 실패 유도) + 사용자 확정(게이트 ① D1 = A) + `.dnote` wire · 형식 판 정책을 가로지름 + 4.0 이 같은 처지에서 major 를 택한 선례와 반대라 "왜 major 가 아닌가" 를 6개월 뒤 묻게 됨 |
| [ADR-0287](Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md) | 결과가 없거나 무효인 수식은 편집 화면 열기에서만 채우고 다음 편집 저장에 싣는다 | Accepted | 2026-10-18 | 수식, 문서 파일 · Library, 텍스트 레이아웃 · 측정 | 실질 대안 3(편집 화면만 채움 · 다음 저장 / 편집 화면 채움 · 즉시 저장 / 모든 경로 채움) + 사용자 확정(게이트 ① D2 = A) + 편집 화면 · Library · Document Management 경계와 레이아웃 규칙을 가로지름 + "왜 Library 썸네일 · PDF 에 자리 표지가 보이나" 를 6개월 뒤 묻게 됨 |
| [ADR-0288](Decisions/ADR-0288-블록수식문단은커서자리에넣고안의입력은이웃새문단으로보내며경계병합은빈쪽만지우고서식은넣은자리서식에서가운데정렬로둔다.md) | 블록 수식 문단은 커서 자리에서 나눠 넣고 그 안에서 친 글자는 이웃 새 문단으로 보낸다 | Accepted | 2026-10-19 | 수식, 텍스트 편집 명령 | 실질 대안 넷 축 각 2 ~ 3(넣는 자리 · 안의 입력 · 경계 병합 · 문단 서식) + 사용자 확정(게이트 ① D1 = A · D2 = A · D3 = A · D4 = B) + 문서 모델 불변식과 편집 엔진의 문단 연산 전부를 가로지름 + 저장 문서의 형상을 정하는 불변식이라 되돌리기 비쌈 + "왜 수식 앞에서 친 글자가 위 줄로 가나 · 왜 Backspace 가 커서만 옮기나" 를 6개월 뒤 묻게 됨 |
| [ADR-0289](Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 수식 편집 패널은 성공한 조판마다 문서에 반영하고 패널 세션을 되돌리기 한 단위로 묶는다 | Accepted | 2026-10-19 | 수식, 텍스트 편집 명령, Undo · Redo | 실질 대안 다축(반영 시점 3 — 확정 1 회 / 성공 조판마다 · 실패와 빈 소스는 닫힘 처분 / 실패도 즉시 · 패널 형태 3 — 편집 위치 카드 모달 창 / 비모달 도킹 / 툴바 영역 · 취소 2 · 실패 반영 2 · 인라인 ↔ 블록 전환 2) + 사용자 확정(게이트 ① D1 = A · D3 = B · D5 = B · D6 = A + 실시간 반영 · D7 = A) + UI · 수식 · 편집 명령 · 되돌리기 묶음 · 뷰포트 중재를 가로지름 + ADR-0282 의 확정 항 부분 대체 + "왜 패널에 확정 · 취소 버튼이 없고, 왜 오류 동안 문서가 옛 그림을 보이나" 를 6개월 뒤 묻게 됨 |
| [ADR-0290](Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) | 수식 box 안 손가락 tap 은 caret 을 놓지 않고 그 수식의 편집 패널을 연다 | Accepted | 2026-10-19 | 수식, 텍스트 선택, 입력 제스처 공통 | 실질 대안 3(즉시 열기 / 선택 후 재 tap / 길게 누르기 + 메뉴) + 사용자 확정(게이트 ① D2 = A) + Gesture 실행처 · 편집 엔진 질의 · UI 진입을 가로지름 + ADR-0116 단일 tap 항 부분 대체 + "왜 수식 위를 탭하면 caret 이 놓이지 않나" 를 6개월 뒤 묻게 됨 |
| [ADR-0291](Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md) | 수식 편집 패널이 앱 안에서 닫히면 연 시점에 켜져 있던 문서 입력 세션을 다시 켠다 | Accepted | 2026-10-19 | IME · 키보드 입력, 수식 | 실질 대안 2(연 시점 활성이면 재개 / 언제나 비활성) + 사용자 확정(게이트 ① D4 = A) + IME 세션 축의 활성 전이 규약 변경 · ADR-0105 활성 전이 항 부분 대체 + "왜 팔레트를 닫으면 키보드가 안 뜨는데 수식 패널을 닫으면 뜨나" 를 6개월 뒤 묻게 됨 |
| [ADR-0292](Decisions/ADR-0292-수식편집패널이열린동안편집화면크기를연순간그대로고정해키보드로줄지않게한다.md) | 수식 편집 패널이 열린 동안 편집 화면 크기를 연 순간 그대로 고정해 키보드로 줄지 않게 한다 | Accepted | 2026-10-19 | 뷰포트 · 화면 배치, 수식 | 실질 대안 3(카드가 움직이는 문서를 따라감 / 패널이 열린 동안 문서 고정 / 따라감 + 편집 위치 노출 스크롤) + 사용자 확정(Iteration 02 게이트 ① D8 = B) + 편집 화면 창 인셋 계약("소프트 키보드가 뜨면 편집 화면 전체가 그 위로 줄어든다")에 패널 열림 예외를 두는 모듈 횡단 규약 + "왜 패널이 열린 동안만 편집 화면이 키보드로 줄지 않나" 를 6개월 뒤 묻게 됨 |
| [ADR-0293](Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md) | 수식이 섞인 선택의 앱 전용 표현은 클립 설명의 extras 에 싣는다 | Accepted | 2026-10-20 | 수식, 텍스트 편집 명령 | 실질 대안 3(클립 설명 extras / 앱 메모리 + 표지 / ContentProvider URI) + 사용자 확정(게이트 ① D1 = A) + 클립보드 host · 선택 영역 추출 · 직렬화를 가로지름 + "왜 앱을 다시 켜도 수식이 오나 · 왜 다른 앱이 표현을 받을 수 있나" 를 6개월 뒤 묻게 됨 |
| [ADR-0294](Decisions/ADR-0294-붙여넣은수식은복사한수식의서식을유지하고같이붙인텍스트는넣는자리서식을따른다.md) | 붙여 넣은 수식은 복사한 수식의 서식을 유지하고 같이 붙인 텍스트는 넣는 자리 서식을 따른다 | Accepted | 2026-10-20 | 수식, 텍스트 편집 명령 | 실질 대안 2(넣는 자리 서식 / 복사한 서식 유지) + 사용자 확정(게이트 ① D2 = B) + 앱 전용 표현 · 붙여넣기 명령 · 넣기 전 조판을 가로지름 + "왜 텍스트는 서식을 잃는데 붙여 넣은 수식은 크기 · 색이 유지되나" 를 6개월 뒤 묻게 됨 |
| [ADR-0295](Decisions/ADR-0295-수식이든조각의붙여넣기는작업스레드에서준비하고메인에서적용한다.md) | 수식이 든 조각의 붙여넣기는 작업 스레드에서 준비하고 메인에서 적용한다 | Accepted | 2026-10-20 | 텍스트 편집 명령, 수식, IME · 키보드 입력 | 실질 대안 2(메인 동기 / 작업 스레드 준비 · 메인 적용) + 사용자 확정(게이트 ② D3 = B) + Element Control · UI · 수식 · IME 규율을 가로지르는 붙여넣기 순서 계약 + 조판 포트 호출 자리 규약 확장 + "왜 수식 붙여넣기는 한 프레임 늦게 오고 진입 때 선택을 쓰나" 를 6개월 뒤 묻게 됨 |
| [ADR-0296](Decisions/ADR-0296-붙여넣기표현의조판결과는해독때구조를검사하고어긋난결과만버려다시조판한다.md) | 붙여넣기 표현의 조판 결과는 해독 때 구조를 검사하고 어긋난 결과만 버려 다시 조판한다 | Accepted | 2026-10-20 | 수식, 텍스트 편집 명령 | 실질 대안 2(`.dnote` 가져오기와 같은 신뢰 / 해독 때 구조 검사) + 사용자 확정(게이트 ② C-3) + 수식 결과 모델 · 클립 조각 해독 · 렌더러 전제를 가로지르는 다른 앱 입력의 신뢰 경계 규약 + "왜 붙여넣기 결과만 검사하고 `.dnote` 가져오기는 안 하나 · 왜 어긋나면 결과만 버리나" 를 6개월 뒤 묻게 됨 |
| [ADR-0297](Decisions/ADR-0297-지우개한번의문지르기를되돌리기한단위로묶는다.md) | 지우개 한 번의 문지르기를 되돌리기 한 단위로 묶는다 | Accepted | 2026-10-20 | Undo · Redo, 손글씨 · 그리기 | 실질 대안 다축(묶는 방식 4 — 소유자 묶음 / 손 뗌에 한 명령 / 디바운스 흡수 / 프레임당 다건 명령 · 여는 때 2 · 열림 판정 3 — 스택 소유자 질의 / ViewModel 플래그 / 같은 소유자 시작 멱등화 · 취소 끝 2 · 실행 순서 2) + 손글씨 · 편집 엔진 · 편집 ViewModel · 입력 어댑터를 가로지르는 되돌리기 단위 규약 + "왜 지우개만 제스처 단위로 묶고, 왜 취소로 끝나도 남기나" 를 6개월 뒤 묻게 됨 |
| [ADR-0298](Decisions/ADR-0298-올가미는입력모드이고올가미모드에서스타일러스는언제나올가미를그리며선택조작은손가락이한다.md) | 올가미는 입력 모드이고 올가미 모드에서 스타일러스는 언제나 올가미를 그리며 선택 조작은 손가락이 한다 | Accepted | 2026-10-20 | 입력 제스처 공통, 손글씨 · 그리기, 도형 · 이미지 조작 | 실질 대안(도구 형태 A/B · 붙여넣기 진입 A/B/C · 스타일러스 선택 조작 여부) + 사용자 확정(게이트 ① D2 = A · D15 = B 손가락 한정 · P15 = A) + 입력 라우팅이라 되돌리기 비쌈 + 제스처 · UI 조립 · element 제어 횡단 |
| [ADR-0299](Decisions/ADR-0299-올가미는보이는잉크에일부라도걸친element를고르고종류필터는후보술어로만작동한다.md) | 올가미는 보이는 잉크에 일부라도 걸친 element 를 고르고 종류 필터는 후보 술어로만 작동한다 | Accepted | 2026-10-20 | 도형 · 이미지 조작, 손글씨 · 그리기 | 실질 대안(걸침 기준 A/B/C · 형상 기하 A/B · 필터 자리 A/B/C) + 사용자 확정(게이트 ① D1 = B · D11 = A · D12 = A · D14 = B · P14) + "왜 외접 사각형이 아닌가 · 왜 잉크 반폭을 넣었나" 를 6개월 뒤 묻게 됨 |
| [ADR-0300](Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) | 묶음 선택은 한 페이지 소유이며 이동은 비악화 벽과 포인터 기준 페이지 전환을 따르고 변경은 다건 원자 명령 하나다 | Accepted · 부분 대체 → [ADR-0306](Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md) | 2026-10-20 | 도형 · 이미지 조작, Undo · Redo | 실질 대안(이동 규칙 A/B · Undo 단위 구현 · 선택 상태 형태) + 사용자 확정(게이트 ① D3 = A · D4 = A · D5 = A · D9 = B · D10 = B) + 도형 · 이미지 배치 경계 규칙(ADR-0162)의 적용 확장 + element 제어 · 편집 명령 · Layout 횡단 |
| [ADR-0301](Decisions/ADR-0301-element클립보드는앱안문서간이고시스템클립보드표지로최신클립을가른다.md) | element 클립보드는 앱 안 문서 간이고 시스템 클립보드 표지로 최신 클립을 가른다 | Accepted | 2026-10-20 | 도형 · 이미지 조작, 텍스트 편집 명령, IME · 키보드 입력 | 실질 대안(범위 A/B/C · 위치 A/B/C · 키 A/B/C · 메뉴 A/B/C) + 사용자 확정(게이트 ① D6 = A + 보강 · D7 = B · D8 = B · D13 = A) + 텍스트 클립보드 · 메뉴 · 키 라우팅 · 본문 저장소 횡단 규약 |
| [ADR-0302](Decisions/ADR-0302-묶음이동미리보기는grab시점기하를한번기록하고레이어이동으로옮기며비용은같은문서단일element끌기대비로판정한다.md) | 묶음 이동 미리보기는 grab 시점 기하를 한 번 기록하고 레이어 이동으로 옮기며, 비용은 같은 문서 단일 element 끌기 대비로 판정한다 | Accepted · 부분 대체 → [ADR-0307](Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md) | 2026-10-21 | 렌더링 층, 성능 측정, 도형 · 이미지 조작 | 실질 대안(표시 구조 A/B/C/D · 목표 기준 2 · 측정 수단 2) + 사용자 확정(게이트 ① D17 = A · D18 = A · D19 = A) + 편집 화면 표시 층 · 미리보기 값 · 측정 모듈 횡단 + "왜 텍스처를 쓰지 않았나 · 왜 되돌림 강조와 달리 layer 를 두었나" 6개월 뒤 질문 |
| [ADR-0303](Decisions/ADR-0303-획강조글로우는기하산출때최대화면배율정밀도의면경로로펼쳐두고그리기는채우기만한다.md) | 획 강조 글로우는 기하 산출 때 최대 화면 배율 정밀도의 면 경로로 펼쳐 두고, 그리기는 채우기만 한다 | Accepted | 2026-10-21 | 렌더링 층, 성능 측정, Undo · Redo | 실질 대안(A 면 경로 미리 펼침 — 정밀도 배율 1 / 최대 배율 / 배율마다 · B 오프스크린 텍스처 · C 끄는 동안 강조 끔 · D 그대로) + 사용자 확정(D20 = A) + 되돌림 강조와 묶음 선택 층이 공유하는 렌더 형상 계약 변경 + "왜 글로우를 선으로 그리지 않고 미리 면으로 펼쳐 두나 · 왜 최대 배율로 펼치나" 6개월 뒤 질문 |
| [ADR-0304](Decisions/ADR-0304-획강조글로우면경로는획원점기준좌표로펼쳐같은모양이면재사용하고위치는그릴때옮긴다.md) | 획 강조 글로우 면 경로는 획 원점 기준 좌표로 펼쳐 같은 모양이면 재사용하고, 위치는 그릴 때 옮긴다 | Accepted | 2026-10-21 | 렌더링 층, 좌표 · 단위, 성능 측정 | 실질 대안(A 획 원점 기준 경로 재사용 · B page-local 경로 + 원점 키 · C id 키 + 경로 offset · D 그대로, 첫 펼침 main / 작업 스레드) + 사용자 확정(D21 = C · D22 = A, 방침 P24) + Domain 획 점 좌표 규칙의 적용 범위(화면 강조 예외)와 Rendering 강조 계약 횡단 + "왜 강조 글로우만 원점 · 상대를 따로 변환하나 · 왜 원본 인스턴스가 키인가" 6개월 뒤 질문 |
| [ADR-0305](Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md) | 올가미 경로의 시작 창은 시간만으로 닫고, 손가락의 페이지 밖 시작은 시작 창 동안 처분을 미룬다 | Accepted | 2026-10-21 | 입력 제스처 공통, 뷰포트 · 화면 배치, 도형 · 이미지 조작 | 실질 대안(A 회색 시작에도 시작 창 / B A + 올가미 창은 시간만 / C 창 없이 언제든 양보) + 사용자 확정(게이트 ① D24 = B) + 그리기 경로 공통 규칙(ADR-0208 시작 창 · 게이트 미통과 처분)의 올가미 예외 + "왜 올가미만 slop 으로 창을 닫지 않나" 6개월 뒤 질문 |
| [ADR-0306](Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md) | 획 잉크 경계는 LOD 렌더 곡선의 제어점 상한으로 element 만으로 산출한다 | Accepted | 2026-10-21 | 도형 · 이미지 조작, 손글씨 · 그리기 | 실질 대안(A LOD 곡선 껍질 / B 그린 점 원천 / C 획 머리 저장 / D 캡 몫만) + 사용자 확정(게이트 ① D25 = A) + 문서 모델 경계 산출 · 손글씨 렌더 매개변수 횡단 + "왜 원본이 아니라 LOD 로 경계를 정하나" 6개월 뒤 질문 |
| [ADR-0307](Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md) | 고른 획의 페이지 밖 몫은 묶음 선택 층이 같은 잉크로 그린다 | Accepted | 2026-10-21 | 렌더링 층, 도형 · 이미지 조작, 손글씨 · 그리기 | 실질 대안(표시 A 같은 잉크 / B 옅은 잉크 · 끄는 동안 A clip 해제 / B 유지) + 사용자 확정(게이트 ① D26 = A · D27 = A, 방침 P25) + 묶음 이동 미리보기 결정(ADR-0302)의 부분 역전 + "왜 선택 중에는 인쇄되지 않는 페이지 밖 잉크를 보이나" 6개월 뒤 질문 |
| [ADR-0308](Decisions/ADR-0308-element조작이페이지벽에막히면막힌변의접촉구간을파랑네온으로잠깐밝힌다.md) | element 조작이 페이지 벽에 막히면 막힌 변의 접촉 구간을 파랑 네온으로 잠깐 밝힌다 | Accepted | 2026-10-21 | 도형 · 이미지 조작, 렌더링 층, 손글씨 · 그리기 | 실질 대안(범위 · 표시 · 색 · 대상 조작 · 묶음 이동 각 A/B/C, 접촉 구간 A/B · 맞닿은 변 빛 방향 A/B/C, 구간 끝 모양 A/B · 어두운 테마 빛 색 A/B/C) + 사용자 확정(게이트 ① D1 = C · D2 = C · D3 = A · D4 = B · D5 = A, 게이트 ② D6 = A · D7 = A, 표시 재설계 게이트 ① D8 = A · D9 = A) + 판정(Layout) · 상태(Element Control · Shape) · 표시(UI) 모듈 횡단 + "왜 경고색이 아니라 선택 chrome 파랑인가 · 왜 변 전체가 아니라 막힌 곳 주변인가" 6개월 뒤 질문 |
| [ADR-0309](Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 도형 그리기 끝점 clamp 는 배치 산식 한 함수가 하고, 사각형 clamp helper 는 domain 에 둔다 | Accepted | 2026-10-21 | 손글씨 · 그리기, 도형 · 이미지 조작, 좌표 · 단위 | 실질 대안(끝점 clamp 자리 A/B · 사각형 clamp helper 자리 A/B) + 입력 어댑터 · Shape application · Layout domain · 화면 역변환 모듈 횡단 + ADR-0127 · ADR-0168 의 clamp 자리 항 부분 대체 + "왜 어댑터가 그리기 끝점을 자르지 않나" 6개월 뒤 질문 |
| [ADR-0310](Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 편집 화면의 이웃 페이지 사이에 간격을 두고, 간격 안 포인터는 가까운 페이지의 사각형 밖으로 처분한다 | Accepted | 2026-10-24 | 뷰포트 · 화면 배치, 좌표 · 단위, 입력 제스처 공통 | 실질 대안(단위 A EMU / B content px / C dp · 값 3 안 · 간격 안 소속 A 가까운 페이지 / B null / C 앞 페이지 · 현재 페이지 2 안 · 사각형 밖 주축 판정 3 안) + 사용자 확정(게이트 ① D1 = B · D2 = content px 16 → 같은 날 Implementation 중 문서 길이 1.5 mm · dpi 환산으로 정정) + 원점 순회 · 역변환 계약(Rendering) · 현재 페이지 파생(UI 조립) · 사각형 밖 술어(입력 어댑터) 횡단 + ADR-0145 · ADR-0200 · ADR-0162 의 원점 · 전환 서술 부분 대체 + "왜 dp · content px 가 아니라 문서 길이인가 · 왜 간격 안 탭이 페이지 밖인가" 6개월 뒤 질문 |
| [ADR-0311](Decisions/ADR-0311-편집화면페이지chrome은그림자없이용지바로바깥화면1px테두리만그린다.md) | 편집 화면 페이지 chrome 은 그림자 없이 용지 바로 바깥의 화면 1 px 테두리만 그린다 | Accepted | 2026-10-24 | 렌더링 층, 뷰포트 · 화면 배치 | 실질 대안(테두리 A 현행 / B 화면 1 px / C 없앰 · 자리 3 안 · 그림자 유지 / 없앰) + 사용자 확정(게이트 ① D3 = B, Planning 실기기 확인 뒤 D5 용지 바로 바깥 · D6 그림자 없음) + 실기기 화소 실측 근거 + ADR-0238 의 chrome 시각 값 항 부분 대체 + "왜 hairline 이 아니라 배율로 나눈 띠인가 · 왜 그림자가 없나" 6개월 뒤 질문 |
| [ADR-0312](Decisions/ADR-0312-제품이름Typen과패키지파일형식식별자변경.md) | 제품 이름 Typen 과 패키지 · 파일 형식 식별자 변경 | Accepted | 2026-12-21 | 문서 파일 · Library, 아키텍처 · 기반 기술 | 실질 대안 3개(보이는 이름만 / 코드 식별자까지 / 파일 형식까지) + 되돌리기 비쌈(패키지 · 파일 형식 식별자 · applicationId) + 6개월 뒤 이유를 묻게 될 결정(상표) |
| [ADR-0313](Decisions/ADR-0313-단위테스트JVM재사용과원인테스트검사.md) | 단위 테스트 JVM 을 재사용하고 새는 상태는 원인 테스트에서 검사로 잡는다 | Accepted | 2026-12-23 | 테스트 체계 | 실질 대안 3개(클래스당 JVM / N 클래스 묶음 / JVM 재사용) + ADR-0144 를 뒤집어 6개월 뒤 이유를 묻게 될 결정 + 멈췄을 때 나머지 클래스가 완주하는 성질을 포기하는 trade-off |
| [ADR-0314](Decisions/ADR-0314-렌더회귀의호스트화소비교와무허용오차.md) | 렌더 회귀는 호스트에서 기준 그림과 화소 단위로 비교하고 허용 오차를 두지 않는다 | Accepted | 2026-12-23 | 테스트 체계, 렌더링 층 | 실질 대안(비교하는 곳 3 · 허용 오차 3 · 기준의 형태 2 · 갱신 시점 2) + 모듈 횡단 규약(렌더를 바꾸는 모든 PR 이 기준을 갱신) + "왜 허용 오차가 없나 · 왜 실기기에서 비교하지 않나" 6개월 뒤 질문 |
| [ADR-0315](Decisions/ADR-0315-편집입력의실행은책임별처리기가하고액션라우터와그리기루프는하나씩이다.md) | 편집 입력의 실행은 책임별 처리기가 하고 액션 라우터와 그리기 루프는 하나씩이다 | Accepted | 2026-12-24 | 입력 제스처 공통, 손글씨 · 그리기 | 실질 대안 3(처리기마다 자기 루프 / 루프 하나와 결과만 받는 처리기 / 프레임 분류 함수만 공유) + 사용자 확정 + 모듈 횡단 규약(처리기가 모르는 것 · 입력과 캔버스의 의존 방향) + "왜 그리기 루프가 하나인가 · 새 조작은 어디에 두나" 6개월 뒤 질문 |
| [ADR-0316](Decisions/ADR-0316-최상위를Gradle모듈로나누고계층은모듈안에둔다.md) | 최상위를 Gradle 모듈로 나누고 계층은 모듈 안에 둔다 | Superseded → [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 2026-12-24 | 아키텍처 · 기반 기술 | 실질 대안(패키지 이름 2 · ADR 이 정하는 범위 2) + 사용자 확정(게이트 ① D2 = A · D5 = B) + 전 모듈 규약 + 되돌리기 비쌈(패키지 이름) + ADR-0001 부분 대체 + "왜 기능끼리 의존하지 않나 · 왜 목록이 ADR 에 없나" 6개월 뒤 질문 |
| [ADR-0317](Decisions/ADR-0317-공용테스트도구는타입의모듈에두고저장소전체소스검사는전용모듈에둔다.md) | 공용 테스트 도구는 타입의 모듈에 두고 저장소 전체 소스 검사는 전용 모듈에 둔다 | Accepted · 부분 대체 → [ADR-0320](Decisions/ADR-0320-새Android모듈은AGP내장Kotlin으로컴파일하고테스트환경도구는전용모듈에둔다.md) · [ADR-0322](Decisions/ADR-0322-구조규칙은컴파일된클래스와import로검사하고위반은예외목록으로줄여간다.md) | 2026-12-24 | 테스트 체계, 아키텍처 · 기반 기술 | 실질 대안(테스트 도구의 자리 2 · 소스 검사의 자리 2) + 사용자 확정(게이트 ① D3 = A · D4 = A) + 모듈 횡단 규약(새 모듈의 테스트 도구와 검사의 자리) |
| [ADR-0318](Decisions/ADR-0318-Compose를쓰지않는모듈의불변클래스는목록으로알린다.md) | Compose 를 쓰지 않는 모듈의 불변 클래스는 목록으로 알린다 | Accepted | 2026-12-24 | 아키텍처 · 기반 기술, 렌더링 층 | 실질 대안 3개(목록 / Compose 컴파일러 적용 / 패키지 단위) + 모듈 횡단 규약(Compose 를 쓰지 않는 모듈을 나눌 때마다) + "왜 클래스를 하나씩 적나" 6개월 뒤 질문 |
| [ADR-0319](Decisions/ADR-0319-platform묶음을두고로깅을인터페이스와Android구현모듈로나눈다.md) | platform 묶음을 두고 로깅을 인터페이스와 Android 구현 모듈로 나눈다 | Accepted · 부분 대체 → [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 2026-12-27 | 아키텍처 · 기반 기술 | 실질 대안 3(common · android 모듈 / core 에 로깅 둘을 나란히 / platform 묶음) + 사용자 확정(게이트 ① D1 = 대체안) + 전 모듈 규약(의존 방향의 바닥 · 테스트 전용 모듈의 의존) + ADR-0316 부분 대체 + "왜 common 이 없나 · platform 에는 무엇을 넣나" 6개월 뒤 질문 |
| [ADR-0320](Decisions/ADR-0320-새Android모듈은AGP내장Kotlin으로컴파일하고테스트환경도구는전용모듈에둔다.md) | 새 Android 모듈은 AGP 내장 Kotlin 으로 컴파일하고 테스트 환경 도구는 전용 모듈에 둔다 | Accepted | 2026-12-27 | 테스트 체계, 아키텍처 · 기반 기술 | 실질 대안(Kotlin 컴파일 3 · 공용 베이스의 자리 2) + 사용자 확정(게이트 ① D2 = A · 공용 베이스의 자리는 D1 의 대체안) + 모듈 횡단 규약(새 Android 모듈의 빌드 방식 · 테스트 환경 도구의 자리) + ADR-0317 부분 대체 + "왜 app 만 컴파일 방식이 다른가" 6개월 뒤 질문 |
| [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 앱 패키지 아래의 폴더를 모듈로 삼고 모듈 안에서 층을 나눈다 | Accepted | 2026-12-28 | 아키텍처 · 기반 기술 | 실질 대안(구조 2 · 층 폴더 이름 2 · 엔티티의 경계 2 · 최상위 함수 3 · 다른 모듈이 쓰는 Composable 2 · 미리보기 2) + 사용자 확정(#44 게이트 ① · #64 게이트 ① · ②) + 전 모듈 규약 + 되돌리기 비쌈(모듈 틀 · 패키지) + ADR-0316 대체와 ADR-0001 · 0319 · 0272 부분 대체 + "왜 Gradle 모듈로 나누지 않나 · 왜 최상위 함수를 쓰지 않나" 6개월 뒤 질문 |
| [ADR-0322](Decisions/ADR-0322-구조규칙은컴파일된클래스와import로검사하고위반은예외목록으로줄여간다.md) | 구조 규칙은 컴파일된 클래스와 import 로 검사하고 위반은 예외 목록으로 줄여 간다 | Accepted | 2026-12-28 | 테스트 체계, 아키텍처 · 기반 기술 | 실질 대안(읽는 것 3 · 검사의 자리 2 · 옮기기 전 루트 3) + 사용자 확정(#64 게이트 ① 옮기기 전 루트) + 전 모듈 규약(구조 검사와 예외 목록) + ADR-0317 부분 대체 + "왜 클래스 파일을 읽나 · 예외 목록은 어떻게 줄이나" 6개월 뒤 질문 |

## 결번

공개 원장에서 뺀 번호다. 파일은 이 저장소에 없고, 번호는 재사용하지 않는다 — [ADR-0199](Decisions/ADR-0199-ADR원장의프로젝트결정한정과작업절차결정분리.md).

| 번호 | 제목 | 사유 |
|---|---|---|
| ADR-0184 | 병행 이슈의 ADR 번호는 로컬 전 브랜치 스캔으로 정한다 | 작업 절차 결정 — 비공개 설정 저장소로 이전 |
| ADR-0185 | 이슈 종결 순서 | 작업 절차 결정 — 비공개 설정 저장소로 이전 |
| ADR-0195 | 수정 가드의 판별력은 검증자가 기점 재현으로 판정한다 | 작업 절차 결정 — 비공개 설정 저장소로 이전 |

## 번호 부여에 관한 기록

`ADR-0001` ~ `ADR-0015` 는 소급 등재분이다. 번호는 원장 신설 시점에 확정된 목록 순서를 따르며(선행 산출물이 ADR 링크를 담을 수 있도록 파일명 슬러그를 미리 고정했다), **결정일의 시간순과 완전히 일치하지 않는다** — 확인 가능한 1차 근거로 결정일을 실측한 결과 일부 항목의 실제 순서가 목록 순서와 달랐다. 번호는 전역 유일·영구 재사용 금지이므로 재부여하지 않는다. 시간순 조회는 결정일 열을 기준으로 한다.

소급분의 결정일은 **확인 가능한 1차 근거의 최초 기록일**이며 결정이 내려진 시각 자체는 아닐 수 있다. 각 ADR 의 "근거 기록" 절이 그 근거를 건별로 명시한다.
