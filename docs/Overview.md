# Typen Overview

Typen 시스템 전체의 조망 문서다. 제품 목표·시스템 경계·모듈 지도·횡단 규약을 한 곳에 모으고, 그 아래 상세는 모듈 Spec 과 코드에 위임한다. 문서 위계에서의 자리와 갱신 규율은 §7 이 스스로 선언한다.

본문은 모듈명과 문서 링크까지만 내려간다 — 클래스 구조·알고리즘·API 시그니처는 여기서 서술하지 않는다. 코드에 직접 대응하는 것은 **§4 모듈 표의 코드 패키지 경로 열**과 **§5 표의 코드 대응 열** 둘뿐이며, 이 둘은 문서 게이트의 기계 검사 대상이다.

경로 표기: §4 의 코드 패키지 경로는 앱 패키지 `com.starpiece.typen` 아래의 **패키지 디렉토리**이고(앱 코드는 모두 Gradle 모듈 `app` 에 있다 — §4.3), §5 의 코드 대응은 코드 저장소 루트 기준 **파일 경로 + 심볼**(`{경로.kt:심볼}`)이다.

---

## 1. 소개와 목표

### 1.1 제품 정체성

Typen 은 정형화된 텍스트 편집과 자유로운 손글씨를 하나의 문서에서 결합하는 Android 태블릿 노트 앱이다. 문서는 텍스트 흐름(페이지에 분배되는 단락·런)과 그 위의 오버레이(손글씨 스트로크·도형·이미지)를 함께 담으며, 두 레이어는 독립적으로 편집되지만 하나의 파일(`.typen`)으로 저장되고 하나의 파이프라인으로 렌더된다. 텍스트 앱의 구조와 손글씨 앱의 자유도를 동시에 요구하는 사용 맥락(강의 노트, 아이디어 스케치, 회의 메모)이 대상이다.

### 1.2 품질 목표

| 목표 | 수치·기준 | 근거 ADR |
|---|---|---|
| 멀티 디바이스 시각 일관성 | 같은 문서는 기기·매체(화면 / PDF / 썸네일)와 무관하게 동일한 시각 결과 | [ADR-0005](Decisions/ADR-0005-자체벡터브러시엔진채택.md), [ADR-0007](Decisions/ADR-0007-앱내장폰트채택.md) |
| 렌더 성능 | 120Hz (프레임 예산 8.3ms) — 시나리오별 실기기 측정으로 판정한다(판정 정의 · 기준선: [프레임 성능 측정](QA/프레임성능측정.md)). 현행 기준선은 120Hz 가 유지된 시나리오 모두 미달이다 | [ADR-0235](Decisions/ADR-0235-프레임시간측정은Macrobenchmark와비디버그profileable측정빌드로한다.md), [ADR-0236](Decisions/ADR-0236-120Hz목표판정은시나리오별frameOverrunMsP95와측정중120Hz유지다.md) |
| 메모리 | 같은 회차 Library 유휴 대비 증분 PSS(GC 직후) 512 MiB 이하 — 기준 문서의 측정 시점마다 판정한다(판정 정의 · 측정 조건 · 기준선: [메모리 측정](QA/메모리측정.md)). 현행 기준선은 달성이다 | [ADR-0251](Decisions/ADR-0251-메모리품질목표의지표는Library유휴대비증분PSS이고수치는기준선뒤에정한다.md), [ADR-0252](Decisions/ADR-0252-메모리측정은dumpsysmeminfo와반복전후힙덤프의호스트비교로한다.md) |
| 오프라인 데이터 무결성 | 네트워크 의존 0(권한 선언 0건), 저장은 원자적 쓰기 + 체크섬 | [ADR-0004](Decisions/ADR-0004-dnote자체포맷채택.md), [ADR-0006](Decisions/ADR-0006-SAF앱전용내부저장소.md) |
| 좌표 재현성 | 정수 EMU 단일 단위 — 부동소수 누적 오차 없음 | [ADR-0009](Decisions/ADR-0009-EMU정수좌표단위채택.md), [ADR-0010](Decisions/ADR-0010-element좌표owner페이지로컬EMU.md) |
| 구조 유지보수성 | 모듈 경계와 층 의존 단방향을 구조 검사로 지킴(§4.4) + keystone 계약 2건(§5.4)의 단일 권위 유지 | [ADR-0001](Decisions/ADR-0001-클린아키텍처MVVM채택.md), [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md), [ADR-0011](Decisions/ADR-0011-가역Viewport변환계약.md), [ADR-0012](Decisions/ADR-0012-명령dispatchSSoT.md) |

렌더 성능은 측정 체계와 기준선이 있으나 목표에 미달이고, 메모리는 측정 체계와 기준선이 있고 현행 기준선(기준 기기)이 증분 PSS 목표를 달성한다. 이 문서는 측정되지 않은 값을 달성으로 적지 않는다.

### 1.3 제약

| 제약 | 내용 |
|---|---|
| 플랫폼 | Android 12(API 31) 이상. target · compile SDK 의 판은 [버전 카탈로그](../gradle/libs.versions.toml) |
| 폼팩터 | 태블릿 전용(10인치 이상), 가로 방향 고정(`screenOrientation="landscape"`) |
| 입력 | 스타일러스 펜 + 하드웨어 키보드 전제 |
| 네트워크 | 없음 — 매니페스트에 권한 선언이 하나도 없다 |
| 배포 | 단일 APK · 단일 프로세스 · 로컬 전용 (컨테이너·서버 구성 없음) |
| 자산 | 앱 내장 폰트 6종(약 25MB, SIL OFL 1.1) · 수식 폰트 New Computer Modern Math Book 1종(약 1.4MB, GUST Font License) · 수식 엔진 네이티브 라이브러리(typst 0.15.1 을 담은 Rust 라이브러리, `arm64-v8a` 하나 · 약 20MB — 다른 ABI 의 기기에서는 수식 조판이 "엔진 없음" 으로 실패한다) |
| 구성 변경 | 회전·화면 크기와 하드웨어 키보드 연결/해제(D-pad 클래스로 분류되는 키보드 커버가 함께 바꾸는 navigation 축 포함 — `configChanges="orientation\|screenSize\|keyboard\|keyboardHidden\|navigation"`)는 Activity 가 자체 처리해 재생성하지 않는다. 그 밖의 구성 변경(시스템 글꼴 크기·언어·야간 모드·density 등)은 재생성을 수용하며, 그때 보장되는 것은 ViewModel 보유 상태와 `rememberSaveable` 상태다 — 뷰포트 위치는 Library 가 영속한 뷰포트 앵커로 초기 배치에서 복원되고(배율은 진입 맞춤), 그 밖의 composition 상태(뷰포트 배율·IME 조합 버퍼 등)는 보장 밖 ([ADR-0055](Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md) · [ADR-0104](Decisions/ADR-0104-Dpad클래스키보드navigation축자체처리와관측축선언경계적용.md) · [ADR-0155](Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md)) |

---

## 2. 시스템 컨텍스트

```mermaid
flowchart LR
    U["사용자<br/>스타일러스·하드웨어 키보드"]
    EXT["타 앱<br/>ACTION_VIEW 로 .typen 전달"]
    APK["Typen<br/>단일 APK · 단일 프로세스"]
    SAF["Android SAF<br/>사용자 지정 위치 선택"]
    PDFV["PDF 뷰어·인쇄"]
    subgraph STORE["앱 전용 저장 경계"]
        LIB[("filesDir/library<br/>.typen 원본 + 인덱스")]
        PREF[("filesDir/datastore<br/>사용자 설정")]
        CACHE[("cacheDir<br/>썸네일 캐시")]
    end
    U --> APK
    EXT --> APK
    APK --> U
    APK --> SAF
    SAF --> APK
    APK --> PDFV
    APK --> LIB
    LIB --> APK
    APK --> PREF
    PREF --> APK
    APK --> CACHE
    CACHE --> APK
```

### 2.1 외부 이웃

| 이웃 | 교환 데이터 | 방향 |
|---|---|---|
| 사용자 | 펜 입력(필압 포함) · 키 입력 · 터치 제스처 / 화면 렌더 결과 | 양방향 |
| Android SAF | `.typen` Import(읽기 — openable 문서 한정 · MIME allowlist 안내 + 가져오기 시 형식 검증), `.typen` · PDF Export(쓰기) | 양방향 |
| 타 앱 (ACTION_VIEW) | `.typen` URI — vendor MIME `application/vnd.typen.document+zip` + 확장자 폴백. 수용 판정은 SAF 와 동일한 가져오기 형식 검증 | 인바운드 |
| PDF 뷰어·인쇄 앱 | Export 된 PDF 파일 | 아웃바운드 |
| 앱 전용 내부 저장소 (`filesDir/library`) | `.typen` 원본 + 라이브러리 인덱스. 외부 앱·파일 매니저에 노출되지 않는다 | 양방향 |
| 앱 전용 내부 저장소 (`filesDir/datastore`) | 사용자 설정 파일 하나(`user_preferences.json` — 팔레트 최근 사용 색 · 앱 기본 페이지 배열 축). 문서와 무관한 앱 전역 값이라 `.typen` 에 실리지 않고 라이브러리 인덱스의 스캔 대상도 아니다. 클라우드 백업 · 기기 전송에 포함된다 | 양방향 |
| 캐시 (`cacheDir`) | 썸네일 비트맵 — 소실돼도 재생성 가능한 파생 데이터 | 양방향 |
| 네트워크 | 없음 | — |

저장 경계는 단일 프로세스 앱이라 별도의 컨테이너 층을 이루지 않으므로 여기 시스템 컨텍스트에 흡수해 그린다. 외부 세계와 앱 데이터가 만나는 지점은 SAF 와 ACTION_VIEW 두 곳뿐이며, 그 밖의 경로로는 앱이 관리하는 문서에 도달할 수 없다.

두 진입 채널은 형식 수용 여부를 각자 판정하지 않는다 — 진입 시점의 MIME · 확장자 선언은 고를 대상을 좁히는 안내이고, 수용 판정의 권위는 §5.2 가 지정한 가져오기 형식 검증 하나가 단독으로 갖는다.

---

## 3. 해결 전략

| 품질 목표 | 전략 | 근거 ADR |
|---|---|---|
| 시각 일관성 | 시스템 폰트를 쓰지 않고 폰트를 앱에 내장한다 (OEM 별 폰트 차이 제거) | [ADR-0007](Decisions/ADR-0007-앱내장폰트채택.md) |
| 시각 일관성 | 손글씨를 플랫폼 잉크 API 가 아니라 결정론적 벡터 브러시로 생성한다 (같은 입력 → 같은 path) | [ADR-0005](Decisions/ADR-0005-자체벡터브러시엔진채택.md) |
| 시각 일관성 | 수식은 고정 판 typst 공식 엔진을 앱에 내장해 조판하고, 엔진과 무관한 조판 결과를 앱 렌더러가 그린다 — 같은 엔진 판 · 같은 폰트 바이트면 같은 결과다 | [ADR-0279](Decisions/ADR-0279-수식은고정버전typst공식엔진을네이티브로내장해조판하고Frame을앱렌더러가그린다.md) |
| 시각 일관성 | 화면 · PDF · 썸네일이 같은 렌더 파이프라인을 매체별 스택으로 재사용하고, 텍스트 측정은 정준 DPI 로 고정하며 매체 차이는 래스터 DPI 스칼라 하나로 국한한다 (§5.2) | [ADR-0123](Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) |
| 데이터 무결성 | 문서 구조를 표현할 수 있는 자체 ZIP 컨테이너(`.typen`)을 쓰고, 알 수 없는 키를 무시하는 Loose 호환으로 스키마를 진화시킨다 | [ADR-0004](Decisions/ADR-0004-dnote자체포맷채택.md), [ADR-0003](Decisions/ADR-0003-KotlinxSerialization채택.md) |
| 데이터 무결성 | 쓰기는 임시 파일 → 최종 위치 이동의 원자적 절차 + 체크섬으로 부분 기록을 배제한다 | [ADR-0006](Decisions/ADR-0006-SAF앱전용내부저장소.md) |
| 좌표 재현성 | 전 모듈이 정수 EMU 하나만 쓰고, 변환 상수와 위치 계산을 단일 권위에 모은다 (§5.2) | [ADR-0009](Decisions/ADR-0009-EMU정수좌표단위채택.md) |
| 좌표 재현성 | element 기하는 소유 페이지 기준 page-local 절대 EMU 로 저장한다 | [ADR-0010](Decisions/ADR-0010-element좌표owner페이지로컬EMU.md) |
| 메모리 | 획 · 이미지 원본을 문서 값 밖 본문 저장소에 두고 element 는 원본 키 · LOD 만 갖는다 — 원본이 메모리에 없어도 화면은 LOD 로 그린다. 편집 화면은 3.0 원본을 열 때 올리지 않고(진입은 검증만 — 2.x 는 열 때 전부 고정이고 편집이 현행 형식으로 저장된 뒤부터 내릴 수 있다) 보이는 페이지는 언제나 원본, 그 밖은 힙 상한의 1/16 예산 안에서 가까운 순으로 원본을 메모리에 두며, 편집 세션이 끝나면 원본과 편집 비트맵 캐시를 놓는다. `.typen` 3.0 컨테이너(현행 형식 4.1 이 그대로 쓴다)는 원본을 페이지 단위 항목으로 두어 열 때 구조 · LOD 만 읽고 원본은 열린 파일에서 필요할 때 읽으며, 저장은 메모리에 없는 원본의 옛 항목 바이트를 옮긴다. 2.x 는 읽기만 한다 | [ADR-0215](Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md), [ADR-0220](Decisions/ADR-0220-LOD는원본이생기는순간만든다.md), [ADR-0221](Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md), [ADR-0222](Decisions/ADR-0222-획본문LOD의이진부호와무압축항목.md), [ADR-0224](Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md), [ADR-0217](Decisions/ADR-0217-원본상주범위와LOD표시.md), [ADR-0225](Decisions/ADR-0225-원본상주바이트예산은힙상한의16분의1.md), [ADR-0226](Decisions/ADR-0226-편집화면진입은전본문항목을검증만하고손상이면열지않는다.md), [ADR-0230](Decisions/ADR-0230-편집비트맵캐시는편집세션해제때비운다.md) |
| 렌더 성능 | 가시 viewport 만 렌더하고, 줄 레이아웃 · 페이지 경계 · Paint / Typeface 를 캐시·풀링한다 (§5.5) | — |
| 유지보수성 | 앱 패키지 아래의 폴더를 모듈로 삼아 다른 모듈은 루트만 쓰게 하고, 모듈 안에서 층의 의존을 안쪽으로만 둔다. 엔티티 · 유스케이스 층은 Android 를 모르고, 문서 엔티티는 문서 모듈 밖으로 나가지 않는다 (§4.4) | [ADR-0001](Decisions/ADR-0001-클린아키텍처MVVM채택.md), [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) |
| 유지보수성 | 모듈 경계는 컴파일된 클래스를 읽는 구조 검사가 지키고, 아직 고치지 못한 위반은 예외 목록으로 줄여 간다 (§4.4) | [ADR-0322](Decisions/ADR-0322-구조규칙은컴파일된클래스와import로검사하고위반은예외목록으로줄여간다.md) |
| 유지보수성 | 뷰포트 변환과 편집 명령을 각각 단일 권위로 고정한다 (keystone 계약 2건, §5.4) | [ADR-0011](Decisions/ADR-0011-가역Viewport변환계약.md), [ADR-0012](Decisions/ADR-0012-명령dispatchSSoT.md) |
| 유지보수성 | 제스처를 판정 · 라우팅 · 실행 3단으로 분리해 판정부를 순수하게 유지한다 | [ADR-0014](Decisions/ADR-0014-제스처엔진presentation귀속.md) |
| 개발 생산성 | UI 는 Compose 전면 채택, 의존 배선은 Koin | [ADR-0002](Decisions/ADR-0002-JetpackCompose전면전환.md), [ADR-0008](Decisions/ADR-0008-KoinDI채택.md) |

---

## 4. 모듈 지도

```mermaid
flowchart TB
    subgraph PRES["Presentation"]
        UI["UI 조립<br/>화면 조립·내비게이션·IME"]
        GE["제스처 엔진<br/>포인터 입력의 순수 판정"]
        RP["렌더 파이프라인<br/>z-order 합성·viewport 렌더"]
        EX["Export<br/>PDF 출력"]
    end
    subgraph APPL["Application"]
        APP["명령 dispatch·화면 상태<br/>편집 명령의 단일 관문"]
    end
    subgraph DOM["Domain"]
        ED["Editor<br/>편집 동작·커서/선택"]
        LY["Layout<br/>좌표·페이지 계산 SSoT"]
        DM["Document Model<br/>문서 구조·불변식 소유"]
        VP["Viewport<br/>뷰포트 변환·화면 좌표"]
        HW["Handwriting<br/>결정론적 브러시"]
        SH["Shape<br/>도형 모델·스타일"]
        IM["Image<br/>이미지 element·crop"]
        LB["Library<br/>다중 문서 관리·썸네일"]
        PF["사용자 설정<br/>앱 전역 설정 영속"]
        FM["수식<br/>조판 포트·typst 엔진·수식 렌더러"]
    end
    subgraph DAT["Data"]
        DS["저장·직렬화<br/>.typen 컨테이너·문서 저장소"]
        FS["파일 연산<br/>원자 쓰기·공간 부족 판별"]
    end
    BASE["DI·로깅 기반<br/>모듈 배선·로깅 추상"]
    UI --> APP
    UI --> GE
    UI --> RP
    UI --> ED
    UI --> VP
    UI --> DM
    UI --> HW
    UI --> LB
    UI --> FM
    GE --> VP
    GE --> DM
    APP --> DM
    APP --> ED
    APP --> LB
    RP --> DM
    RP --> LY
    RP --> VP
    EX --> RP
    EX --> DM
    LB --> UI
    LB --> RP
    LB --> VP
    LB --> DM
    LB --> FS
    ED --> DM
    ED --> LY
    LY --> DM
    VP --> DM
    HW --> DM
    HW --> RP
    SH --> DM
    SH --> RP
    IM --> RP
    IM --> DM
    DS --> DM
    PF --> VP
    FM --> RP
    FM --> DM
    FM --> ED
```

### 4.1 지도를 읽는 법

- **화살표는 실측 import 의존이다.** 코드 저장소의 `import com.starpiece.typen.*` 줄을 §4.2 표의 코드 패키지 경로로 모듈 단위로 집계해 그렸고, 이 절의 건수도 같은 집계다 — 코드가 바뀌면 다시 잰다. `document` 루트(길이 값 타입과 그 환산 포함)나 `document/model` 을 import 하면 Document Model 로 센다 — 획 · 도형 · 이미지 · 수식의 값 타입과 좌표도 이 모듈의 코드다. 그 타입의 책임과 계약은 §4.2 표대로 각 모듈이 가진다. 화살표는 의존이 **있다**는 사실만 뜻하며, 관계의 성격(제공 / 소비 / 준수 등)을 분류하지 않는다.
- **가독을 위해 모듈 쌍 import 5건 이상만 그린다.** 임계 미만 의존(각 1~4건)이 더 있다 — 예: 렌더 파이프라인 → 손글씨 · 도형 · 이미지(렌더 스택 조립 함수가 구현을 만든다), 명령 dispatch → Image · Shape(삽입 배치와 도형 생성) · Viewport, UI 조립 → Export · 사용자 설정 · Layout, Library → 저장·직렬화(문서 직렬화기와 컨테이너 형식 상수 — 2건), 저장·직렬화 → 파일 연산(문서 저장소 — 2건). 의존 관계의 정본은 코드이며 지도는 조망용 요약이다.
- **사용자 설정으로 들어가는 화살표는 없다.** 모듈 밖에서 이 모듈을 import 하는 것은 UI 조립(편집 화면 호스트가 최근 사용 색 · 앱 기본 페이지 배열 축 · 회전 스냅의 앱 수명 보유자를 얻는 3건)과 배선 모듈뿐이고, 이 모듈이 모듈 밖에서 import 하는 것은 로깅 추상과 Viewport 의 페이지 배열 축(축 값 타입과 그 companion 의 저장 문자열 사상 — 5건, PF → VP)이다. 순수 정책 · 저장소 포트(Domain)를 저장소 구현(Data)과 앱 수명 보유자(Application)가 쓰는 관계는 모듈 내부 구조라 그리지 않는다.
- **수식은 인라인 수식과 블록 수식 문단으로 결선되어 있다.** 수식의 결과 모델과 조판 포트는 문서 모듈에 있고(`document` 루트), 이 지도의 수식은 엔진 어댑터 · 렌더러 · 편집 패널과 열기 채움이다. 모듈 밖에서 이것을 import 하는 것은 UI 조립(편집 화면 열기 채움 · 수식 편집 패널의 보유자 · 상태 · 카드 결선 — 8건, UI → FM)과 배선 모듈이다. 조판 포트의 기본값과 결과 구조 검사는 문서 모듈에 있어 Editor 와 저장·직렬화는 이것을 import 하지 않는다. 수식이 import 하는 것은 Document Model(결과 모델 · 수식 조각 · 문서 값 · 좌표 환산 — 60건, FM → DM), Editor(수식 편집 패널의 반영 명령 · 결과 · 수식 자리 · 선택 순서 — 7건, FM → ED. 편집 ViewModel 을 받는 1건은 명령 dispatch 쪽), 렌더 파이프라인(sub-renderer interface · 매체 문맥 · 선 Paint 구성 · 패널 미리보기의 수식 렌더러 — 6건, FM → RP), Layout(폰트 해석기 · 래스터 역할 — 3건, 임계 미만) · Viewport(패널 미리보기의 화면 밀도 — 1건) · 로깅 추상이다.
- **APP → LB 는 자동 저장 오케스트레이션이 만든다.** `application/autosave` 의 `AutoSaveController`/`AutoSaveDeps`/`SavingState` 가 `LibraryRepository`·`SaveFailureStore`·`RecoverySnapshotStore`(저장 실패 시점 편집 스냅샷의 격리 보존 포트)·`LibraryItem`·`SaveFailureReason`(저장 실패 원인 — 분류 · 진단 코드) 을 import 한다(13건).
- **DI·로깅 기반은 화살표를 그리지 않는다.** 배선 모듈은 거의 모든 모듈을 참조하므로 선을 그리면 지도가 읽히지 않는다.
- **Document Model 에서 나가는 화살표는 없다.** 하위 모듈 `document/model` 은 같은 모듈의 다른 하위 모듈을 쓰지 못한다(§4.4 — 쓰면 구조 검사가 실패한다). 문서 모듈 밖으로 열린 의존은 의존 표대로 `files` · `logging` 이다 — `files` 는 문서 루트의 문서 예외(`DocumentException.fromFileFailure`)가 파일 연산의 실패를 문서 예외로 바꾸는 한 곳(1건)에서 쓴다. 문서 루트의 레이아웃 엔진 포트가 하위 모듈 `document/layout` 루트의 결과 타입을 쓰는 4건(부모 루트가 하위 모듈 루트를 쓰는 것)도 임계 미만이다. 좌표 값 타입과 변형 표현도 이 모듈에 있어, Layout · Viewport · 수식은 문서 모델을 한 방향으로만 쓴다(정의 정본은 §4.2 하단 참조 — 각각 Domain Model Spec §3.13 · Shape Spec §2.6).
- **일부 모듈은 여러 레이어에 걸친다** (Library · Image · Handwriting · Shape · Export · 사용자 설정 · Layout · 제스처 엔진 · 수식). 지도에서는 주 소재 레이어에 두고, 실제 분포는 아래 표의 코드 패키지 경로 열이 보여준다.
- 모듈 내부 구조(클래스 · 협력 관계)는 그리지 않는다. 그 지식은 모듈 Spec 과 코드가 소유한다.

### 4.2 모듈 표

책임 분배의 정본은 이 표다. 모듈 Spec 은 타 모듈의 책임을 서술하지 않고 자기 모듈의 의존만 표현한다.

| 모듈 | 책임 요약 | 코드 패키지 경로 | 문서 |
|---|---|---|---|
| UI 조립 | 화면 조립 · 내비게이션 · 진입점 · IME 연동 · 표시 서식 유틸 · 문서 선택기 · 외부 열기의 가져오기 · 내보내기 결선 · 사용자가 확인한 문서 연산의 앱 수명 실행과 결과 알림 | `presentation/compose`, `presentation/view`, `presentation/util`, `presentation/saf`, `application/operation`, `core/ui`(테마 · 공용 컴포넌트 · 결과 알림) | [UI 조립 Spec](Specs/ui-assembly/ui-assembly-spec.md) (합성 · 상태 소유 · 명령 경로 · 결선). 화면의 행동 계약은 기능 Spec 이 소유하며 위임 목록은 그 문서 §1.2 가 가진다 — 그중 색상 팔레트 최근 사용 색(팝업 행의 표시 · 탭 커밋 · 커스텀 색 편집 팝업 닫힘과 스포이드 고르기의 기록)은 [Editor Spec](Specs/editor/editor-spec.md) §29 가 규정 |
| 제스처 엔진 | 포인터 입력의 순수 판정(잡기 · 이동 · 확정 · 진행 조작 종료). 액션 실행은 하지 않는다 | `presentation/gesture`, `presentation/input`, `domain/common/input` | [Gesture Spec](Specs/gesture/gesture-spec.md) |
| 렌더 파이프라인 | 텍스트 · 손글씨 · 도형 · 이미지의 z-order 합성, viewport / 페이지 / 문서 단위 렌더, 뷰포트 변환 소비, 렌더 스택 조립(화면 · PDF · 썸네일이 함께 쓰는 조립 함수 하나) | `core/rendering` | [Renderer Spec](Specs/renderer/renderer-spec.md) |
| Viewport | 문서 좌표와 화면 좌표 사이의 변환 상태(확대 · 이동 — 가역 뷰포트 변환의 유일 권위), 화면 중앙 앵커, 페이지 배열 축과 그 저장 문자열, 화면 px 좌표 값과 page-local → content px 위치 합성, 표면 contain 배치, 화면 밀도. 문서의 값만 쓰고 문서 엔티티를 모른다 | `viewport` | [Renderer Spec](Specs/renderer/renderer-spec.md) (뷰포트 변환 · 앵커 · 배열 축의 계약) |
| Export | 문서를 PDF 로 출력 — 렌더 스택 조립 함수의 격리 조립으로 화면과 시각 동등성 유지, 페이지 박스 정책 | `domain/export`, `presentation/export` | [Export Spec](Specs/export/export-spec.md) |
| 명령 dispatch·화면 상태 | 모든 편집 · 변형 · 서식 변경이 통과하는 단일 관문과 화면 상태 보유, element 변형 제어, 자동 저장 오케스트레이션(dirty 판정 · debounce · 직렬화 · 실패 표면화), 편집 화면의 원본 상주 관리(보이는 페이지와 바이트 예산으로 원본을 올리고 내림 · 진입 검증) | `application/viewmodel`, `application/viewstate`, `application/autosave`, `application/residency` | [Editor Spec](Specs/editor/editor-spec.md) (dispatch · ViewModel 통합 범위, §12 auto-save 협력) |
| Editor | 텍스트 편집 동작, 커서 · 선택 영역, 격상 트리거 판정, Undo / Redo 대상 명령 처리 | `domain/editor` | [Editor Spec](Specs/editor/editor-spec.md) |
| Layout | 좌표 변환 · 페이지 분배 · 줄바꿈 · hit test 계산의 SSoT(줄바꿈 알고리즘과 수식 자리의 상자 산식 포함), 그리고 텍스트 측정 · Paint / Typeface 자원의 Android 구현 | `document`(좌표 · 길이 값 타입과 환산), `document/layout`(계산 · 줄바꿈), `typography`(텍스트 측정의 Android 구현 · 폰트 파일) | [LayoutEngine Spec](Specs/layout-engine/layout-engine-spec.md) |
| Document Model | 문서 구조(Document → Page → 텍스트 흐름 → 오버레이)와 불변식 · 검증의 소유, 획 · 이미지 원본의 원본 키 · LOD · 본문 저장소(`document/model/domain/body`) | `document`(루트 — 다른 모듈이 쓰는 값 · 포트), `document/model` | [Domain Model Spec](Specs/domain-model/domain-model-spec.md) |
| Handwriting | 스트로크 모델 · 브러시 종류 · 필압 처리 · 결정론적 path 생성과 렌더 | `document`(획 값 · 브러시 프로필), `document/model`(획 element · 곡선 기하), `domain/handwriting`, `core/rendering/handwriting` | [Handwriting Spec](Specs/handwriting/handwriting-spec.md) |
| Shape | 도형 6종 모델 · 스타일(선 · 채우기 · cap / join) · 변형 · 렌더 | `document`(도형 값 · 스타일), `document/model`(도형 element), `domain/shape`, `core/rendering/shape` | [Shape Spec](Specs/shape/shape-spec.md) |
| Image | 이미지 element 모델 · 이미지 원본 · LOD(원본은 본문 저장소) · crop · 테두리 · 비트맵 캐시 | `document`(이미지 값 · LOD 포트), `document/model`(이미지 element), `domain/image`, `core/rendering/image` | [Image Spec](Specs/image/image-spec.md) |
| Library | 다중 문서 관리(CRUD · Import / Export) · 자가 복구 인덱스 · 썸네일 생성과 캐시 · 저장 실패 사실 기록(SaveFailureStore) · 저장 실패 시점 편집 스냅샷 격리 보존(RecoverySnapshotStore — 본 `.typen` 과 분리된 사이드카) · 항목별 마지막 뷰포트 앵커의 앱 로컬 영속(ViewportAnchorStore — 본 `.typen` 과 분리된 사이드카)과 그 앱 수명 보유(ViewportAnchorController) · 항목별 페이지 배열 축(이 문서만의 방향)의 앱 로컬 영속(PageFlowAxisStore — 사이드카)과 그 앱 수명 보유(PageFlowAxisController) | `domain/library`, `data/library`, `application/library`(Library 화면 상태 보유자 포함), `presentation/library`, 썸네일 메모리 캐시는 Library 화면 패키지 `presentation/compose/screens/library` | [Library Spec](Specs/library/library-spec.md) — 저장 실패 스냅샷 복구 사슬의 재진입 게이트·표출 계약은 [Editor Spec](Specs/editor/editor-spec.md) §21 이, 뷰포트 앵커의 캡처·초기 배치 복원은 [Renderer Spec](Specs/renderer/renderer-spec.md) §24 가 규정 |
| 저장·직렬화 | `.typen` 컨테이너 읽기 / 쓰기(4.1 쓰기 · 2.x / 3.x · 4.x 읽기 — 4.x 는 3.0 컨테이너), 체크섬, 문서 저장소 구현(파일 연산의 실패를 문서 예외로 바꾼다), 열린 3.0 컨테이너의 세션과 세션 본문 저장소, 클립보드 앱 전용 표현(흐름 조각) 직렬화 | `document/storage` | [Storage Spec](Specs/storage/storage-spec.md) (문서 저장소 · 파일 연산 · 원자 쓰기 · 직렬화기 구현). wire 형식은 [.typen 형식 Spec](Specs/file-format/file-format-spec.md) |
| 파일 연산 | 문서 형식과 무관한 원자 쓰기 · 읽기 · 삭제 · 존재 확인 · 원자 교체 이동, 쓰기 실패의 공간 부족 판별. 자기 예외(파일 없음 · 공간 부족 · 그 밖의 입출력 실패)를 던지고 경로 배치를 모른다 | `files` | [Storage Spec](Specs/storage/storage-spec.md) (파일 연산 · 원자 쓰기) |
| 사용자 설정 | 문서와 무관하게 앱 재시작을 넘어 유지되는 앱 전역 값의 영속(팔레트 최근 사용 색 · 문서별 값이 없는 문서를 여는 앱 기본 페이지 배열 축) — 목록 규칙의 순수 정책과 설정별 저장소 포트, 사용자 설정 파일의 typed DataStore 구현, 관찰 공유 · 기록 수명 · I/O 예외 흡수를 맡는 설정별 앱 수명 보유자. 문서 상태가 아니며 편집 명령을 거치지 않는다 | `domain/preferences`, `data/preferences`, `application/preferences` | [사용자 설정 Spec](Specs/preferences/preferences-spec.md) (목록 규칙 · 영속 · 앱 수명 보유자). 팔레트 최근 사용 색의 표시 · 기록 시점 · 공급 경로는 [Editor Spec](Specs/editor/editor-spec.md) §29 가 규정 |
| DI·로깅 기반 | Koin 모듈 배선과 편집기 스코프, 로깅 추상과 그 Android 구현 | `di`, `platform/logging` (`platform/logging/api`, `platform/logging/android`) | [Foundation Spec](Specs/foundation/foundation-spec.md) |
| 수식 | typst 수식 소스 하나를 엔진과 무관한 조판 결과로 바꾸는 조판 포트와 결과 모델 · 폰트 정체 · digest 산식, 내장 typst 엔진(Rust 네이티브 라이브러리 — 샌드박스 · 작업자 · 시간 제한 · 실패 종류)을 감싼 어댑터, 조판 결과를 Canvas 에 그리는 수식 렌더러, 편집 화면 열기의 결과 채움 · 엔진 선적재, 수식 편집 패널(미리보기 단계 조판 · 문서 반영 보유자와 카드), 엔진 판 · 수식 폰트 고정과 엔진 고지 생성. 인라인 수식 · 블록 수식 문단의 문서 모델 · 레이아웃 · 렌더 · 편집 계약은 각 모듈 Spec 이 소유한다 | `document`(조판 포트 · 결과 모델), `formula`(엔진 어댑터 · 수식 렌더러), `presentation/formula`(편집 패널), `application/formula`, Rust 크레이트 `app/src/main/rust/typen-formula` | [수식 Spec](Specs/formula/formula-spec.md) |

문서 열의 "문서 없음" 은 공백의 명시다 — 공백은 지도에 있어야 발견된다. 그런 모듈의 정본은 코드와 KDoc 뿐이며, Spec 신설은 [Specs 인덱스](Specs.md)가 관리한다.

좌표 값 타입(`PointEMU`·`RectEMU`·`PointPx`·`RectPx`)의 정의 정본은 [Domain Model Spec](Specs/domain-model/domain-model-spec.md) §3.13 이다. 코드는 EMU 쪽이 `document` 루트에, 픽셀 쪽이 `viewport` 에 있다 — 뒤쪽은 문서 소유와 코드 패키지가 갈리는 사례 중 하나다(그 밖에 Renderer Spec §9.1·§9.2 가 `typography` 의 `PaintPool`·`FontResolver` 를, Shape Spec §2.6·§2.7 이 `document` 루트의 `ElementTransform`·`RectEMU` 확장을 규정한다).

`domain/common` 은 모듈이 아니라 상위 패키지다 — `domain/common/input`(포인터 종류 어휘)은 제스처 엔진에 속하고, `domain/common/tracing`(프레임 측정 구간의 이름)은 명령 dispatch 와 UI 조립이 함께 쓴다.

### 4.3 Gradle 모듈

위 표의 모듈은 책임의 구분이고, 앱 코드는 모두 Gradle 모듈 하나(`app`)에 있다([ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md)). 모듈 사이의 경계는 컴파일러가 아니라 구조 검사가 지킨다(§4.4). 빌드 방식 · 테스트 도구의 자리 · 컴파일러가 하던 보장을 대신하는 검사는 [ADR-0324](Decisions/ADR-0324-앱코드를합친뒤Android모듈은내장Kotlin으로컴파일하고테스트도구는앱의테스트소스에둔다.md) 가 정한다. 모듈 목록의 정본은 `settings.gradle.kts` 다.

| Gradle 모듈 | 담는 것 | 의존하는 모듈 | 앱에 들어가는가 |
|---|---|---|---|
| `app` | 앱 코드 전부(앱 패키지 아래의 모듈 폴더와 진입점), 폰트 자산, 수식 엔진의 Rust 크레이트, 단위 · 계측 테스트와 테스트 도구 | 테스트 구성에서 `source-gate` 의 test fixtures | 들어간다 |
| `source-gate` | 저장소 전체의 소스 · 빌드 파일을 읽는 테스트 | 없음 | 아니다 |
| `benchmark` | 프레임 측정(패키지 `macrobenchmark`) | `app` 을 설치해 잰다 | 아니다 |

허용하는 프로젝트 의존은 `app` 이 `source-gate` 의 test fixtures 를 테스트 구성에서 쓰는 것 하나다 — 의존 규칙 검사(`source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/ModuleDependencyRuleTest.kt:ModuleDependencyRuleTest`)가 빌드 파일로 본다.

**경로 표기** — 이 문서와 Spec 이 `domain/editor` · `document/model` 처럼 짧게 적은 것은 앱 패키지 `com.starpiece.typen` 아래의 패키지 경로다. 파일 경로는 저장소 루트부터 적는다.

### 4.4 목표 모듈과 구조 검사

앱 코드는 Gradle 모듈 하나에 두고 앱 패키지 바로 아래의 폴더를 모듈로 삼는다. 모듈의 틀 · 층 · 루트 · 문서 엔티티의 경계 · 의존을 받는 방법의 규칙은 [ADR-0321](Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md)이, 규칙을 검사하는 방법과 아직 고치지 못한 위반을 다루는 방법은 [ADR-0322](Decisions/ADR-0322-구조규칙은컴파일된클래스와import로검사하고위반은예외목록으로줄여간다.md)가 정한다. 이 절은 옮기면서 바뀌는 것 — 목표 모듈과 의존 표, 지금의 위반 수 — 을 적는다.

배치표(옮기지 않은 패키지의 자리와 의존 표)의 정본은 `app/src/test/java/com/starpiece/typen/architecture/TypenModuleLayout.kt:TypenModuleLayout`, 예외 목록과 루트로 갈 이름의 정본은 `app/src/test/resources/architecture/` 다. 아래 의존 표와 수는 구조 검사가 그 둘과 대조한다.

```
com/starpiece/typen/
  TypenApplication.kt …   진입점(앱 패키지 바로 아래의 파일)
  di/                     앱의 조립
  document/               문서 — 하위 모듈 model · layout · storage · editing · residency
  editor/                 편집 화면 — 하위 모듈은 편집 화면을 나눌 때 정한다
  library/  export/  preferences/  licenses/
  rendering/  viewport/  typography/  formula/  files/  ui/  logging/
```

모듈마다 루트(폴더 바로 아래)에 다른 모듈이 쓰는 데이터와 인터페이스를 두고, 그 아래에 층 폴더 `domain` · `application` · `adapter` · `di` 를 둔다. 하위 모듈을 가진 모듈은 루트와 하위 모듈만 둔다. 새 틀로 옮긴 모듈은 `document` 의 하위 모듈 `model` · `layout` · `storage` 와 `viewport` · `typography` · `formula` · `files` 이고 "지금의 자리" 열이 그 폴더다(배치표에 줄이 없다). 그 밖의 모듈은 아직 옛 패키지에 있고 "지금의 자리" 열이 그 자리다. 진입점은 `TypenApplication.kt` · `presentation/view` · `presentation/compose/navigation` · `di` 다.

| 모듈 | 책임 | 지금의 자리 |
|---|---|---|
| `logging` | 로그 인터페이스와 그 Android 구현 | `platform/logging/api` · `platform/logging/android` |
| `document` | 열린 문서를 쥐고 명령을 받고 조회에 답한다. 문서 엔티티는 이 모듈 밖으로 나가지 않는다 | 아래 하위 모듈 |
| └ `model` | 문서 엔티티와 형제 하위 모듈이 쓰는 값, 문서 규칙 · 본문 저장소 · 검증 | `document/model` (새 틀) |
| └ `layout` | 페이지 분배 · 줄바꿈 · 줄 배치 · hit test · 배치와 자르기 산식 | `document/layout` (새 틀) |
| └ `storage` | `.typen` 읽기 / 쓰기, 문서 저장소, 열린 컨테이너의 세션 | `document/storage` (새 틀) |
| └ `editing` | 편집 명령과 Undo 이력 | `domain/editor` |
| └ `residency` | 편집 화면의 원본 상주 관리 | `application/residency` |
| `typography` | 텍스트 측정의 Android 구현, 폰트 · Paint 자원 — 서식과 문자열만 받는다 | `typography` (새 틀) |
| `viewport` | 문서 좌표와 화면 좌표 사이의 변환 상태와 화면 배치 값 — 확대 · 이동 변환, 화면 중앙 앵커, 페이지 배열 축, 화면 px 좌표 | `viewport` (새 틀) |
| `rendering` | 렌더 파이프라인과 종류별 렌더러, 렌더 스택 조립 | `core/rendering` |
| `formula` | 내장 typst 엔진의 어댑터와 수식 렌더러 | `formula` (새 틀) |
| `files` | 문서 형식과 무관한 파일 연산 — 원자 쓰기 · 읽기 · 삭제 · 원자 이동 · 공간 부족 판별. 자기 예외를 던진다 | `files` (새 틀) |
| `ui` | 테마와 둘 이상의 화면이 쓰는 화면 부품 | `core/ui` |
| `export` | PDF 내보내기 | `domain/export` · `presentation/export` |
| `preferences` | 문서와 무관한 앱 전역 사용자 설정 | `domain` · `application` · `data` 의 `preferences` |
| `licenses` | 오픈소스 라이선스 화면 | `presentation/compose/screens/licenses` |
| `library` | 문서 목록 · 가져오기 · 내보내기 · 썸네일, 사용자가 확인한 연산을 끝까지 실행하는 실행기 | `domain/library` · `data/library` · `application/operation` · Library 화면과 상태 보유자 · 썸네일 생성 · 문서 선택기 결선 |
| `editor` | 편집 화면 | 그 밖의 `domain` · `application` · `presentation` |

**의존 표** — 모듈(하위 모듈은 `모듈/하위 모듈`)이 쓰는 모듈이다. 지금의 의존이라 표에 없는 의존이 생기거나 쓰지 않게 된 줄이 남으면 구조 검사가 실패한다. 진입점과 앱의 `di` 는 모든 모듈을 쓴다.

```text
logging             → 없음
files               → logging
viewport            → document
document            → files, logging
document/model      → 없음
document/layout     → document/model
document/storage    → document/model
document/editing    → document/layout, document/model
document/residency  → document/model
typography          → document
rendering           → document, logging, typography, viewport
formula             → document, logging, rendering, typography
ui                  → document, logging, typography
export              → document, logging, rendering
preferences         → logging, viewport
licenses            → ui
library             → document, export, files, logging, rendering, ui, viewport
editor              → document, export, library, logging, preferences, rendering, ui, viewport
```

목표에서는 의존이 줄어든다 — 예: `ui` 가 `document` 를 쓰는 것은 가져오기 실패 문면이 문서 예외를 가리기 때문이고, 아래의 결과 알림을 옮기면 없어진다.

**자리를 정한 공용 코드** — 코드는 그 모듈을 옮기는 일이 옮긴다.

- 결과 알림: 알림의 종류와 문면은 `library` 와 `editor` 가 저마다 갖고, `ui` 의 루트에는 글을 띄우는 인터페이스만 둔다
- 화면을 떠나도 끝까지 실행하는 연산 실행기: `library`
- 문서 형식과 무관한 파일 연산(원자 쓰기 · 읽기 · 삭제 · 원자 이동 · 공간 부족 판별): 모듈 `files`. `logging` 만 쓰고 자기 예외를 가진다. 문서 예외로 바꾸는 규칙은 `document` 루트의 `DocumentException.fromFileFailure` 한 곳이고, 문서 저장소와 Library 가져오기가 쓴다. Library 의 `.typen` 디렉터리와 항목 파일 이름은 Library 의 `LibraryFiles` 가 정한다([ADR-0328](Decisions/ADR-0328-줄바꿈은문서레이아웃에화면기하는viewport모듈에파일연산은files모듈에둔다.md))

**지금의 위반** — 규칙마다 예외 목록(`app/src/test/resources/architecture/exceptions/` 의 규칙 이름 파일)의 줄 수다. 목록은 줄어들기만 한다.

| 규칙 | 지키는 것 | 예외 |
|---|---|---:|
| `module-dependency` | 모듈 사이의 의존이 의존 표와 같다 | 0 |
| `module-root` | 다른 모듈은 루트만 쓰고, 하위 모듈은 형제와 부모의 루트만 쓴다 | 179 |
| `root-content` | 루트에는 데이터와 인터페이스만 두고, 최상위 모듈의 루트는 문서 엔티티를 드러내지 않는다 | 22 |
| `entity-boundary` | 문서 엔티티는 `document` 밖에서 쓰지 않는다 | 181 |
| `layer-direction` | 층의 의존은 안쪽으로만 흐르고, 엔티티 · 유스케이스 층은 Android 를 모른다 | 3 |
| `adapter-isolation` | 같은 모듈의 어댑터끼리 서로 부르지 않는다 | 1 |
| `global-object` | 함수를 가진 `object` 를 직접 쓰지 않는다 | 105 |
| `free-function` | 다른 파일의 최상위 함수 · 확장 함수 · Composable · 계산하는 속성을 쓰지 않고, 최상위 인라인 함수 · 속성은 `private` 으로만 둔다 | 326 |
| `di-container` | 화면은 DI 컨테이너를 쓰지 않는다 | 5 |
| `preview-placement` | 제품 소스에 미리보기를 두지 않는다 | 9 |

루트로 갈 이름(`app/src/test/resources/architecture/root-names.txt`) — 아직 옮기지 않은 모듈에서 다른 모듈이 써도 되는 데이터 · 인터페이스다. 모듈을 옮기는 일이 이름을 루트 폴더로 옮기며 줄을 지운다.

| 목록 | 줄 |
|---|---:|
| `root-names` | 61 |

**목록을 고치는 법** — 구조 검사(`app/src/test/java/com/starpiece/typen/architecture/ArchitectureRulesTest.kt:ArchitectureRulesTest`)가 실패하면 더할 줄과 지울 줄을 보여 주고, 규칙마다 지금의 위반 전부를 빌드 보고서 폴더(app/build/reports/architecture)의 규칙 이름 파일에 쓴다. 위반을 고쳤으면 목록에서 줄을 지우고 위반 표의 수를 줄인다. 파일을 옮겼으면 줄의 경로를 새 경로로 고친다. 고칠 수 없는 위반을 목록에 더하면 위반 표의 수도 올린다 — 수가 목록과 다르면 검사가 실패한다.

---

## 5. 횡단 개념

### 5.1 좌표 체계

전 모듈은 **정수 EMU** 하나를 좌표 단위로 쓴다 (ISO/IEC 29500). 기준 상수는 1 inch = 914,400 · 1 cm = 360,000 · 1 mm = 36,000 · 1 pt = 12,700 EMU 이며, 이 값들과 EMU ↔ 픽셀 / 포인트 변환의 유일 권위는 §5.2 표가 지정한다. 길이는 단위마다 값 타입(`Emu` · `Px` · `Pt`)으로 나타내 단위가 다른 길이를 섞은 코드는 컴파일되지 않고, 단위 사이는 그 타입의 환산 멤버로만 오간다 — 정수 EMU · px · pt 의 수를 담는 선언은 저장 필드와 점 · 사각형의 성분까지 모두 이 타입이다 ([ADR-0329](Decisions/ADR-0329-길이는단위마다값타입으로나타내고환산은그타입의멤버가맡는다.md)). 매체(화면 · PDF · 썸네일)의 차이는 **래스터** 변환에 들어가는 DPI 스칼라 하나로만 나타나고, 텍스트 측정(줄바꿈 · fit · caret)은 매체 무관 **정준 DPI** 에서 수행한다 — 두 DPI 는 역할이 다른 별개 권위이며 §5.2 표가 각각 지정한다 ([ADR-0123](Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md)).

문서 좌표는 여러 공간을 거친다(Domain EMU ↔ TextBlock-local EMU ↔ page-local EMU ↔ content px ↔ screen px ↔ Compose Offset). **공간 체인의 정본은 [Renderer Spec](Specs/renderer/renderer-spec.md) §1.5 · §8.5 이며 여기서 중복 정의하지 않는다.**

**페이지 표면 extent 는 저장된 `PageSettings.pageSize` 실효 치수 하나다** — 가로 페이지는 `widthEmu > heightEmu` 로 저장될 뿐 별도 방향 규약이 없고, 방향은 두 치수의 대소에서 파생된다. 화면 · PDF · 썸네일 전 매체가 이 하나의 값을 배경 · 콘텐츠 clip · 페이지 박스의 extent 로 함께 소비한다 ([ADR-0089](Decisions/ADR-0089-페이지방향의실효치수저장모델채택.md)). 전 매체 소비 규약의 정본은 [Renderer Spec](Specs/renderer/renderer-spec.md) §21, 모델 표현의 정본은 [Domain Model Spec](Specs/domain-model/domain-model-spec.md) §3.10 이며 여기서 중복 정의하지 않는다.

**page 는 content px 공간에서 페이지 배열 축(§5.6)을 따라 주축으로 누적되고, 교차축으로는 크기가 다른 page 가 문서 최대 교차축 길이의 중심축에 가운데 정렬된다.** 배열 축은 상하(주축 세로 · 교차축 가로)와 좌우(주축 가로 · 교차축 세로) 둘이며, 좌우는 상하의 거울이다. page-local `(0, 0)` 이 content px 공간에서 갖는 위치가 **페이지 원점**(§5.6)이다 — 교차축 성분은 `(M − m) / 2`(M = 전 page 최대 교차축 길이 = 캔버스 교차축 크기, m = 그 page 의 교차축 길이), 주축 성분은 앞 page 주축 길이와 그 사이 **페이지 간격**(§5.6)의 누적이다. 상하 배열이면 가로 `(W − w) / 2`(W = 최대 폭, w = 그 page 폭) · 세로 높이와 간격의 누적이고, 좌우 배열이면 가로 폭과 간격의 누적 · 세로 `(H − h) / 2` 다. 간격은 이웃한 page 사이에만 있고 문서 길이(1.5 mm)라 원점은 문서와 dpi 만의 함수다. 교차축이 가장 긴 page 의 원점 교차축 성분은 0 이고 그 축 길이가 모두 같은 문서는 전 page 가 0 이며, content-global 좌표 = page-local 좌표 + 페이지 원점이다. 이 배치는 Editor 화면 한정이다 — PDF 는 page 마다 전용 표면, 썸네일은 첫 page 단독 표면이라 원점 항 · 페이지 간격이 없고 배열 축과 무관하다. 원점은 zoom · pan 과 무관한 page 별 평행 이동이라 §5.4 의 가역 Viewport 변환에 닿지 않는다. 배열 축은 원점 산출점의 생성 인자이고 축마다 불변 인스턴스가 하나씩 있어, 원점의 단일 순회는 각 인스턴스 안에서 유일 산출점이다. 계약의 소유자는 [Renderer Spec](Specs/renderer/renderer-spec.md) §3.4 · §21 이며 여기서 중복 정의하지 않는다 ([ADR-0145](Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) — 상하 배열의 가로 중심축 정렬과 원점 권위, [ADR-0200](Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) — 배열 축의 선택 · 영속 · 전환과 좌우 배열의 거울 기하, [ADR-0090](Decisions/ADR-0090-페이지별상이레이아웃공식화와좌측정렬X원점공유.md) — 페이지별 상이 레이아웃 · 최대 크기 캔버스, [ADR-0310](Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) — 이웃 페이지 사이 간격과 간격 안 포인터의 소속).

**뷰포트 writer 는 배열 축을 역할(주축 · 교차축)로 읽는다.** 이동 범위 제한(pan 경계)은 주축으로는 화면 중앙이 문서 주축 범위 안에 있게 하고(page 가장자리가 화면 중앙까지 온다 — 배율 무관), 교차축으로는 문서가 화면 교차축 길이의 `CROSS_AXIS_EDGE_MARGIN_FACTOR`(12%) 여유를 두고 들어가면 가운데에 고정하고 아니면 양 끝에 그만큼 회색이 보이는 자리까지 민다 ([ADR-0201](Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md)). 페이지 점프는 대상 page 를 주축 가운데에 두고 교차축 위치와 배율을 보존한다. 커서 추종과 되돌림 노출은 대상 사각형을 두 축 모두에서 여백 밴드 안으로 최소 이동시키고 배율을 보존한다 ([ADR-0202](Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md)). 모든 writer 의 결과는 이동 범위 제한을 거친다. 산식의 정본은 [Renderer Spec](Specs/renderer/renderer-spec.md) §11.9.1(이동 범위 제한) · §16.1(점프) · §20(추종) · §23(되돌림 노출)이며 여기서 중복 정의하지 않는다.

**element 기하는 소유 페이지 기준 page-local 절대 EMU 다** — 저장 표현은 조작 중에도 이 공간을 유지한다 ([ADR-0010](Decisions/ADR-0010-element좌표owner페이지로컬EMU.md)). 예외는 손글씨 획의 점이다 — 점은 element 밖 원본(과 LOD)에 그 획의 원점(`bounds` 좌상단) 기준 상대 EMU 로 저장되고, 절대 위치는 원점과 상대 좌표를 `Long` 으로 한 번 더한 값이며 픽셀 변환은 그 절대 값에 한 번 한다 — 화면 전용 강조 글로우만 원점을 따로 옮겨 그린다([Domain Model Spec](Specs/domain-model/domain-model-spec.md) §12.2 I-SP2). `.typen` 2.x wire 의 점은 page-local 절대 EMU 이고, 3.0 은 원본의 상대 EMU 를 페이지 레코드 항목에 그대로 담는다.

조작 중(커밋 전) 프리뷰 렌더도 같은 공간 규약을 따른다 — 진행 중 stroke·도형 프리뷰와 ERASER 시각 커서의 geometry 는 owner page-local 절대 EMU 이고, owner 페이지 원점은 렌더 시점에 §5.2 가 지정한 산출원에서 별도 주입된다 (정본: Renderer Spec §18).

**TextBlock-local EMU ↔ page-local EMU 변환의 권위**는 `LayoutEngine.computePageTextSlice`(배치 Y)·`computeContentArea`(원점)이고, 가산 규칙의 정본은 [LayoutEngine Spec](Specs/layout-engine/layout-engine-spec.md) §1.4 다 — Renderer Spec §1.5 · §8.5 체인 표는 이 권위를 지정만 한다 ([ADR-0059](Decisions/ADR-0059-좌표공간체인TextBlocklocal편입과가산규칙소유.md)).

**커서 위치의 권위는 `Cursor.paragraphId`(+`charOffset`) 하나다** — 커서는 페이지 정체를 보유하지 않는다(논리 위치 2-tuple + 시각 축 1비트 힌트 — 페이지·라인 정체는 소비 시점 산출). 페이지 정체는 소비 시점에 산출된다. 페이지 정체가 필요한 소비자는 fail-loud 로 필드를 직접 조회하지 않고 **소비 시점에 paragraphId 로 재해석**한다 — 소유 페이지는 `Document.findOwningPermanentPage`, 표시 페이지는 §5.2 가 지정한 `LayoutEngine.resolveCaretPosition` 이 각각의 산출 권위다. 계약의 정본은 [ADR-0031](Decisions/ADR-0031-커서식별자계약과소비시점재해석.md)·[ADR-0037](Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md)·[ADR-0106](Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화.md) 이며 여기서 중복 정의하지 않는다.

### 5.2 SSoT 지정

| 값 · 규약 | 유일 권위 | 코드 대응 |
|---|---|---|
| EMU 변환 상수 (inch / cm / mm / pt) | `Emu` 의 동반 객체 상수 `Emu.PER_INCH` · `PER_CM` · `PER_MM` · `PER_PT` | `app/src/main/java/com/starpiece/typen/document/Length.kt:PER_INCH` · `:PER_CM` · `:PER_MM` · `:PER_PT` |
| 길이 단위 환산 (EMU ↔ px ↔ pt 의 스칼라 · 길이 환산 — 좌표 공간을 바꾸지 않는 비례식이라 위치와 길이 어디에나 쓴다. 길이는 단위마다 값 타입 `Emu` · `Px` · `Pt` 이고 환산은 그 타입의 멤버다. 원점 가산이 필요한 위치 계산은 아래 위치 계산 행. 산식 · 반올림 · 입력 정의역의 정본은 [Domain Model Spec](Specs/domain-model/domain-model-spec.md) §3.13.6) ([ADR-0329](Decisions/ADR-0329-길이는단위마다값타입으로나타내고환산은그타입의멤버가맡는다.md)) | `Emu.toPx` · `Px.toEmu` · `Pt.toEmu` · `Pt.toPx` | `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` · `:Px` · `:Pt` |
| density ↔ DPI 등식 (× 160 — 분모 160 은 mdpi 기준 DPI 의 정의 `Px.DEFAULT_DPI` 를 다시 부른다) | `ScreenDensity` | `app/src/main/java/com/starpiece/typen/viewport/ScreenDensity.kt:ScreenDensity` |
| 위치 계산 (page-local EMU 점 · 사각형을 그 page 원점 위 content px 에 놓는 합성 — 원점 가산과 EMU → px 환산을 한 번에. 그 역방향으로 content px 사각형을 page 원점으로 옮긴 캔버스의 page-local px 로 — 원점 빼기만. 스칼라 · 길이 환산은 위 길이 단위 환산 행) ([ADR-0254](Decisions/ADR-0254-pagelocal좌표를content픽셀에놓는위치계산은공개위치합성함수하나가맡는다.md)) | 위치 합성 함수 `PointPx.fromPageLocal` · `RectPx.fromPageLocal` · `RectPx.toPageLocal` | `app/src/main/java/com/starpiece/typen/viewport/PointPx.kt:fromPageLocal` · `app/src/main/java/com/starpiece/typen/viewport/RectPx.kt:fromPageLocal` · `:toPageLocal` |
| 텍스트 hit test (page-local EMU 점 → 커서 위치) | `LayoutEngine.hitTestText` | `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:hitTestText` |
| 레이아웃 측정 정준 DPI (72) — 텍스트 줄바꿈 · fit · caret 측정 격자, 화면 · PDF · 썸네일 공통 | `CanonicalLayoutDpi.DPI` (PDF · 썸네일 래스터 DPI 와 값이 같으나 역할이 다른 별개 권위 — 서로 import 하지 않는다) | `app/src/main/java/com/starpiece/typen/typography/adapter/android/CanonicalLayoutDpi.kt:CanonicalLayoutDpi` |
| PDF 래스터 DPI (72) | `PdfFormat.RASTER_DPI` | `app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt:RASTER_DPI` |
| 썸네일 래스터 DPI (72) | `CanvasThumbnailGenerator.THUMBNAIL_DPI` | `app/src/main/java/com/starpiece/typen/presentation/library/thumbnail/CanvasThumbnailGenerator.kt:THUMBNAIL_DPI` |
| 이미지 삽입 원본 크기 DPI (96) — 고른 이미지의 픽셀 크기를 문서 안 크기(EMU)로 환산하는 고정값, 기기 · 표시 크기 설정과 무관. 래스터 · 측정 DPI 와 역할이 다른 별개 권위다 ([ADR-0269](Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md)) | `ImagePlacement.NATURAL_SIZE_DPI` | `app/src/main/java/com/starpiece/typen/domain/image/ImagePlacement.kt:NATURAL_SIZE_DPI` |
| 화면 래스터 DPI (density × 160 — 편집 화면 렌더 경로의 유일한 dpi 출처. 렌더러는 dpi 를 생성 인자로 받지 않고 매 렌더의 매체 문맥 dpi 를 읽는다) ([ADR-0255](Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md)) | 콘텐츠 캔버스가 `LocalDensity` 로 산출해 매체 문맥(`RenderMediaContext.dpi`)에 싣는 값 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` |
| PDF 페이지 박스 (실효 치수 EMU → 정수 point — 가장 가까운 정수, 정확히 .5 는 올림) ([ADR-0263](Decisions/ADR-0263-PDF페이지박스는실효치수를정수반올림한pt다.md)) | `PdfFormat.pageBoxPoint` (정수 반올림 환산은 `Emu.toWholePoints`) | `app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt:pageBoxPoint` · `app/src/main/java/com/starpiece/typen/document/Length.kt:toWholePoints` |
| 렌더 스택 조립 (측정 사슬 · 재-layout · sub-renderer · 페이지 렌더러 · 파이프라인의 구성 — 화면 · PDF · 썸네일 공통, 매체 차이는 이미지 비트맵 캐시 인자 하나) ([ADR-0262](Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md)) | `RenderStackAssembler` (편집 화면 `assemble`, PDF · 썸네일 `assembleIsolated`) | `app/src/main/java/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:RenderStackAssembler` |
| 뷰포트 정변환 (zoom · pan) | `TransformState` | `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:TransformState` |
| 화면 길이 환산 (표시 시점 배율 나눗셈 — 화면 dp 로 규정된 길이를 content 좌표계에 그리는 소비자(텍스트 선택 핸들 · element 선택 핸들과 테두리 · crop chrome · 페이지 chrome 테두리 — 이것만 화면 px 상수)는 content px 로, 문서 좌표계에 놓는 소비자(텍스트 컨텍스트 메뉴 하단 핸들 여유 · element 핸들 hit 반경 · 회전 핸들 오프셋 · element 메뉴 세로 gap)는 page-local EMU 로 받는다 — EMU 환산은 content px 환산 결과를 EMU 로 바꾼다. 점 좌표의 역변환이 아니라 **길이** 환산이므로 viewport offset · transformOrigin 항은 개입하지 않는다) | `screenLengthToContentPx` · `screenLengthToPageLocalEmu` | `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:screenLengthToContentPx` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:screenLengthToPageLocalEmu` |
| 시스템 터치 취소 판별 (모든 포인터가 떨어졌고 그 떨어짐이 이미 소비된 이벤트 — 편집 캔버스 입력 어댑터 · 그리기 경로 · 팔레트 창 · 스포이드 카드 · 값 조절 슬라이더 래치가 공유하며, 소비자는 판정식을 따로 두지 않는다. 시스템 취소는 진행 중 조작을 확정하지 않는다 — [ADR-0174](Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md)) | `isSystemPointerCancel` | `app/src/main/java/com/starpiece/typen/core/ui/util/SystemPointerCancel.kt:isSystemPointerCancel` |
| 편집 명령 진입점 | `EditorViewModel.dispatch` | `app/src/main/java/com/starpiece/typen/application/viewmodel/EditorViewModel.kt:dispatch` |
| element 기하 공간 | `PageElement.bounds` (owner page-local 절대 EMU) | `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:bounds` |
| overlay 합성 순서 (겹침 층 → 층 안 `overlays` 리스트 순서 — 렌더 · 첫 선택 hit(역순) · 순서 조정의 이웃 · 되돌림 대조가 공유하며 화면 · PDF · 썸네일 공통. 소비자는 정렬 규칙을 따로 두지 않는다) | `inCompositionOrder` | `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:inCompositionOrder` |
| 겹침 층 배정 (element 종류 → `zOrder` 값 — 도형·이미지 0 · 손글씨 1. 생산자와 `.typen` 로드 정규화가 이 배정을 따른다) | `StackingTier` | `app/src/main/java/com/starpiece/typen/document/StackingTier.kt:StackingTier` |
| 페이지 표면 extent (실효 치수 — 방향은 `widthEmu > heightEmu` 파생, 화면 · PDF · 썸네일 전 매체 공통) | `PageSettings.pageSize` | `app/src/main/java/com/starpiece/typen/document/PageSettings.kt:PageSize` |
| 도형·이미지 배치 경계 (잉크 경계를 페이지 사각형 안으로 넣는 최소 평행 이동 · 리사이즈·crop 의 초과량 비악화 판정과 벽 따라 미끄러짐(벽 쪽으로 미는 성분만 멈추는 축 기준 풀이) — 조작 · 스타일 변경 커밋 · 도형 그리기 확정 · 이미지 삽입 배치 · 용지 변경이 소비하며, 도형·이미지를 페이지에 놓는 소비자는 경계 산식을 따로 두지 않는다) | `ElementPagePlacement` | `app/src/main/java/com/starpiece/typen/document/ElementPagePlacement.kt:ElementPagePlacement` |
| 선 잉크 돌출량 (도형 외곽선 · 이미지 테두리 잉크가 표시 rect 밖으로 나가는 폭의 보수적 상한 — 배치 판정 입력인 잉크 경계 `inkBoundsEmu` 와 그리기 끝점 clamp 가 쓰며, miter 한도는 렌더러 Paint 구성이 같은 상수를 쓴다) | `LineStyle.outsetEmu` · `LineStyle.shapeOutsetEmu` | `app/src/main/java/com/starpiece/typen/document/ShapeStyle.kt:LineStyle` |
| 페이지 원점 (content px 2D — 주축은 page 주축 길이와 페이지 간격의 누적 · 교차축 문서 최대 교차축 길이 중심축 정렬, 상하 배열이면 세로 누적 · 가로 최대 폭 중심축 정렬. 간격 값과 소속 띠 경계의 출처는 `PageGap` 하나다. committed 렌더 · 입력 정·역변환 · 진행 중 프리뷰 owner 원점 · 조작 중 element 의 page 재귀속 원점 차 · 커서 추종과 되돌림 노출의 목표 사각형 · 뷰포트 앵커의 초기 배치 · 배열 전환 · 페이지 명령 뒤 화면 유지 목표점이 공통으로 소비하며, 소비자는 원점을 손으로 누적하거나 원점 차를 손으로 환산하지 않는다. 페이지 점프는 주축 성분만 쓰고, 커서 추종 · 되돌림 노출은 두 성분을 함께 쓴다) | `ViewportManagerImpl` 의 단일 순회가 산출한다(캐시 없음 — 배열 축은 생성 인자이며 축마다 불변 인스턴스 하나) — 가시 page 에는 `PageViewport` 가 운반하고, 비가시 page 를 포함한 조회는 `InputCoordinateResolver.pageOriginContentPx` 가, 두 page 원점의 차는 `InputCoordinateResolver.pageOriginDeltaEmu` 가 노출한다. 세 값은 같은 순회에서 나온다 | `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:ViewportManagerImpl` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginContentPx` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginDeltaEmu` · `app/src/main/java/com/starpiece/typen/core/rendering/PageViewport.kt:PageViewport` · `app/src/main/java/com/starpiece/typen/core/rendering/PageGap.kt:PageGap` |
| 문서 불변식 검증 | `DocumentValidator` | `app/src/main/java/com/starpiece/typen/document/model/DocumentValidator.kt:DocumentValidator` |
| `.typen` wire 버전 | `TypenFormatVersion` | `app/src/main/java/com/starpiece/typen/document/model/TypenFormatVersion.kt:TypenFormatVersion` |
| 폰트 해석 (Typeface · fallback chain) | `FontResolver` | `app/src/main/java/com/starpiece/typen/typography/adapter/android/FontResolver.kt:FontResolver` |
| 수식 폰트 자산 경로 (수식 엔진에 등록하는 폰트 바이트와 수식 렌더러의 글리프 폰트가 함께 읽는 경로 — 같은 바이트여야 글리프 ID 가 맞는다) | `FontResolver.ASSET_FORMULA_MATH` · `FontResolver.ASSET_NOTO_SANS_CJK_REGULAR` | `app/src/main/java/com/starpiece/typen/typography/adapter/android/FontResolver.kt:ASSET_FORMULA_MATH` |
| 부호 있는 pt → EMU 반올림 (0.5 는 0 에서 먼 쪽 — 수식 조판 결과처럼 baseline 기준 음수 위치를 담는 값. 음수를 거부하는 `Pt.toEmu` 와 별개 계약이고 상수 `Emu.PER_PT` 를 공유한다) | `Emu.fromRoundedPoints` | `app/src/main/java/com/starpiece/typen/document/Length.kt:fromRoundedPoints` |
| EphemeralPage 식별자 수명 (reflow 간 안정성) | `FlowPagination.autoCreateForPermanentPage` (LayoutEngine 구현 협력 객체) | `app/src/main/java/com/starpiece/typen/document/layout/domain/engine/FlowPagination.kt:autoCreateForPermanentPage` |
| 시각 페이지 순서 (화면 · PDF · 썸네일 · 페이지 번호) | `Document.pages` 리스트 인덱스 | `app/src/main/java/com/starpiece/typen/document/model/Document.kt:pages` |
| cursor 표시 페이지 권위 산출 (paragraphId → 표시 페이지 사상 — caret 렌더 · 커서 추종 목표 밴드 · 소비 시점 산출. 커서는 페이지 필드를 보유하지 않는다(논리 위치 2-tuple + 시각 축 1비트 힌트). page-local → content px 위치는 위 위치 계산 행 소관) | `LayoutEngine.resolveCaretPosition` | `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:resolveCaretPosition` |
| 페이지 표시 슬라이스 산출 (page → 표시 문단의 line 범위 · 배치 Y · 부분 높이 — 렌더 · hit test · caret/selection 이 공유하는 생산자. 위 `resolveCaretPosition` 행이 소비하는 배치 Y 자체가 이 행의 산출물이며, 위치 계산 행(위치 합성 함수)과는 층위가 다르다. TextBlock-local → page-local 가산의 권위(§5.1)) | `LayoutEngine.computePageTextSlice` | `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:computePageTextSlice` |
| char 경계 → line 경계 변환 (fit 생산 · 표시 슬라이스 소비 · 이음매 감지가 공유) | `ParagraphLineLayout.findLineBoundaryIndex` | `app/src/main/java/com/starpiece/typen/document/ParagraphLineLayout.kt:findLineBoundaryIndex` |
| 줄 가로 배치 (줄 시작 X — 정렬 기준 폭 = 본문 폭 · 첫 줄 들여쓰기, 양쪽 정렬 분배 단위와 간격. 줄 레이아웃 생성 지점이 줄바꿈 직후 한 번 적용하고, 렌더러(화면 · PDF · 썸네일) · caret · 선택 · hit test · 상하 이웃 · 적중 게이트가 같은 값을 소비하며 소비자는 정렬 산식을 따로 두지 않는다 — [ADR-0264](Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다.md)) | `LineHorizontalPlacement` | `app/src/main/java/com/starpiece/typen/document/layout/domain/engine/LineHorizontalPlacement.kt:LineHorizontalPlacement` |
| 시각 라인 이웃 해상과 목표 X 역매핑 (표시 슬라이스 순회로 위/아래 인접 시각 라인을 찾아 goal X — 줄 가로 배치를 포함한 contentArea-local 시각 열 — 를 그 라인의 charOffset 으로 역매핑 — 위 `hitTestText` 행(page-local EMU 점 입력)·`resolveCaretPosition` 행(표시 페이지 권위)과 층위가 다르다. 이 행은 라인 격자 안 이동만 소유하고 페이지 정체·Y 는 산출하지 않는다 — 다만 산출 charOffset 의 **표시 페이지 정합**을 같은 엔진 인스턴스 안에서 재확인해, 위 `resolveCaretPosition` 행의 권위가 고르는 같은 표시 페이지로 해상되도록 후보 라인 안에서 보정한다(재확인은 귀속 불일치 전건에 발동하고 보장은 경계 스냅 EMPTY 축에서 성립한다 — 격자 발산의 dup/loss 축은 역매핑값 그대로. 편집·렌더 엔진은 재생성 시 재바인딩으로 같은 인스턴스를 공유하므로 '다른 인스턴스의 해상' 은 아래 렌더·install 행이 소유한다). 권위를 소비할 뿐 신설하지 않는다. goal X 의 보유처는 Application 의 transient 슬롯이며 이 표의 권위 대상이 아니다) | `LayoutEngine.resolveVerticalNeighbor` | `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:resolveVerticalNeighbor` |
| 렌더·install 대상 문서 산출 (매체 export·화면 로드 진입점이 재-layout 산출을 폐기하지 않고 그대로 렌더·hold·install 대상으로 채택 — 진입점마다 다른 엔진이 만든 `flowRange` chain 을 그대로 그려 생기는 교차 엔진 이중 렌더·결락을 구조로 배제한다. 재생성 시 신규 scope 엔진으로 재-layout 한 산출을 `adoptRelayout` 으로 채택하면서 편집 엔진의 `LayoutEngine` 참조를 같은 엔진으로 재바인딩해 편집·질의·렌더가 한 세대를 공유한다([ADR-0066](Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md)). 세션 안에서 편집 세대와 렌더 세대가 갈리는 구간은 재생성 직후 첫 composition 1프레임(신세대 렌더 × 구세대 각인 문서)뿐이다. 부모 boundary metric 의 산출 원본 자기 검증([layout-engine Spec §3.4.2](Specs/layout-engine/layout-engine-spec.md))은 같은 측정 밀도 안의 정합 장치이며 격자 발산의 처분이 아니다) | 렌더 스택 조립 함수(`RenderStackAssembler` — 매체마다 재-layout 산출을 스택의 렌더 대상으로 싣는다) · Editor scope 의 두 경로 — 로드(`EditorDependencies` factory 가 조립 산출의 문서를 담고 그것을 install 대상으로 채택) 와 재생성(같은 scope 재진입 시 `EditorScreenHost` 가 신규 scope 엔진으로 재-layout 한 산출을 `adoptRelayout` 으로 채택) | `app/src/main/java/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:assemble` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:EditorDependencies` (조립은 `app/src/main/java/com/starpiece/typen/di/ViewModelModule.kt` 의 scoped factory) · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` → `app/src/main/java/com/starpiece/typen/application/viewmodel/EditorViewModel.kt:adoptRelayout` · `app/src/main/java/com/starpiece/typen/domain/editor/EditorEngine.kt:rebindLayoutEngine` |
| import 수용 / 거부(형식) 판정 권위 (SAF · ACTION_VIEW 두 진입 채널 공통 — 스테이징 복사의 앞부분 판정 → ZIP 검사 게이트(두 ZIP 해석 대조 · 선언 크기 정직성 · 이름 · 앱이 메모리에 올릴 수 없는 크기의 기술 상한) → 열기 → 본문 선검증을 라이브러리 쓰기 이전에 통과한 것만, 열린 문서를 현행 형식으로 다시 써서 등재된다. 정상 문서를 거르는 크기 정책은 없다. 진입 채널의 MIME allowlist · 확장자 선언은 안내이지 판정이 아니다) | `LocalLibraryRepository.importFromStream` | `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:importFromStream` |
| 문서 기본 문자 서식 (12pt) | `TextFormat.DOCUMENT_DEFAULT` | `app/src/main/java/com/starpiece/typen/document/TextFormat.kt:DOCUMENT_DEFAULT` |
| 콘텐츠 캔버스 노드 extent 예산 (Compose `Constraints` 비트 한계) | `ContentCanvasNodeExtentBudget` | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/ContentCanvasNodeExtentBudget.kt:ContentCanvasNodeExtentBudget` |

**우선순위 규칙**: 이 표의 지정이 현행 Spec 의 지목과 어긋나면 **이 표가 우선**하며, 해당 Spec 은 개정 대기 상태로 본다.

Import 의 선택 게이트와 형식 판정을 분리하는 정책의 근거는 [ADR-0040](Decisions/ADR-0040-Import필터하이브리드정책.md) 이 소유한다.

### 5.3 결정론성

같은 입력은 어느 기기에서도 같은 시각 결과를 내야 한다. 이를 위해 텍스트는 **앱 내장 폰트**만 쓰고(시스템 폰트 미사용), 손글씨는 **결정론적 벡터 브러시**가 입력점에서 path 를 생성한다(플랫폼 잉크 API 미사용). 두 축이 함께 성립해야 PDF Export 와 썸네일이 화면과 같은 그림이 된다 — 어느 한쪽이 기기 의존이면 결정론은 무너진다. 매체가 공유하는 것은 렌더 파이프라인이 그리는 문서뿐이다 — 페이지 테두리 · 선택 · caret 같은 화면 표시 효과는 편집 화면의 형제 레이어가 그리며 PDF · 썸네일에 나타나지 않는다(경계 규칙의 정본: [Renderer Spec](Specs/renderer/renderer-spec.md) §27, [ADR-0238](Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md)).

텍스트 줄바꿈 · 페이지네이션은 **정준 측정 DPI 와 선형 advance** 로 기기 · 매체 무관하다 — 같은 문서는 어느 기기 · 매체(화면 · PDF · 썸네일)에서도 같은 line 격자와 쪽수를 낸다 ([ADR-0123](Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md), [ADR-0124](Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택.md)). 예외는 앱 내장 폰트 서브셋 밖 글리프(시스템 fallback)와 단어 분절축([ADR-0073](Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재.md))이다. 줄 가로 배치(정렬 · 첫 줄 들여쓰기 · 양쪽 정렬 간격)도 이 격자 위의 정수 산술이라 같은 범위에서 기기 · 매체 무관하다 — 양쪽 정렬 분배 단위의 결합 표지 판정만 서브셋 밖 글리프 예외와 같은 범위에서 갈릴 수 있다([ADR-0264](Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다.md)).

수식은 고정 판 typst 엔진이 조판한다 — 같은 수식 요청 · 같은 엔진 판 · 같은 폰트 바이트면 같은 조판 결과다([ADR-0279](Decisions/ADR-0279-수식은고정버전typst공식엔진을네이티브로내장해조판하고Frame을앱렌더러가그린다.md)). 호스트(x86_64)와 기기(arm64)의 결과가 같다는 것은 관측 사실이지 보장이 아니다. 조판 시간 제한은 기기 속도에 따라 갈리는 실패(시간 초과)를 만든다([수식 Spec](Specs/formula/formula-spec.md) §3 FML-INV7 · FML-INV8). 수식이 든 줄의 격자는 문서에 저장된 조판 결과의 EMU 로 정한다 — 레이아웃은 엔진을 부르지 않고, 결과가 유효하면 그 크기, 결과가 없거나 무효면 결정적 자리 표지(소스 텍스트를 정준 측정 격자로 잰 크기)를 쓴다. 그래서 같은 문서는 조판 완료 시점 · 매체와 무관하게 같은 줄 격자 · 쪽수를 낸다 — 편집 화면 열기가 결과 없는 수식을 채우면 그 문서 값이 바뀌므로 격자도 바뀔 수 있다([ADR-0287](Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md), [LayoutEngine Spec](Specs/layout-engine/layout-engine-spec.md) §22).

이미지를 넣을 때의 기본 크기도 기기 · 표시 크기 설정과 무관하다 — 픽셀 크기를 고정 96 dpi 로 환산한다([ADR-0269](Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md)).

### 5.4 keystone 계약 2건

두 계약은 모듈을 가로지르며, 위반이 조용한 시각 · 상태 붕괴로 나타나므로 단일 권위를 문서와 테스트가 함께 강제한다.

- **가역 Viewport 변환** — 뷰포트 정변환의 유일 권위는 `TransformState` 이고, 렌더 합성 · 입력 좌표 해석 · 컬링은 모두 이 권위를 소비한다. 역변환은 정변환의 역이어야 하며 가역성은 단위 테스트가 강제한다. 합성층 노드 치수는 플랫폼 예산으로 절사된 파생값이고 좌표 공간 자체는 절사되지 않는다 — 변환 layer 의 원점(pivot)은 노드 치수와 무관한 화면 px 라 절사가 정변환에 닿지 않는다. → [ADR-0011](Decisions/ADR-0011-가역Viewport변환계약.md), [ADR-0013](Decisions/ADR-0013-ViewportCenterPivot채택.md)(pivot 정책), [ADR-0099](Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택.md)(노드 extent 예산)
- **명령 dispatch SSoT** — 모든 편집 · 변형 · 스타일 변경은 명령으로 표현되어 `EditorViewModel.dispatch` 단일 관문을 통과한다. 제스처 엔진은 판정만 하고 실행은 Application 이 명령으로 수행한다. 이 관문을 우회하면 Undo / 스냅숏 / 자동 저장 통합이 손실된다. → [ADR-0012](Decisions/ADR-0012-명령dispatchSSoT.md), [ADR-0014](Decisions/ADR-0014-제스처엔진presentation귀속.md)

### 5.5 캐싱과 원자적 쓰기

| 항목 | 코드 대응 |
|---|---|
| 줄 레이아웃 캐시 | `app/src/main/java/com/starpiece/typen/document/layout/domain/cache/LineLayoutCache.kt:LineLayoutCache` |
| 페이지 경계 캐시 | `app/src/main/java/com/starpiece/typen/document/layout/domain/cache/PageBoundaryCache.kt:PageBoundaryCache` |
| Paint 풀 · Typeface LRU | `app/src/main/java/com/starpiece/typen/typography/adapter/android/PaintPool.kt:PaintPool` |
| 이미지 비트맵 캐시 (원본 · LOD 비트맵 — hit 는 원본 키 인스턴스 정체성) | `app/src/main/java/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:ImageBitmapCache` |
| 본문 저장소 (획 · 이미지 원본 — 원본 키를 약하게 쥐고 고정, 문서와 한 쌍인 열기 수명) | `app/src/main/java/com/starpiece/typen/document/model/domain/body/MemoryBodyStore.kt:MemoryBodyStore` |
| 썸네일 메모리 캐시 (Library 화면 소유 — 항목 id · 썸네일 완료 시각을 키로 한 비트맵 LRU) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/library/ThumbnailBitmapCache.kt:ThumbnailBitmapCache` |
| 썸네일 디스크 캐시 (Library 저장소 소유 — 항목별 부호화 파일) | `app/src/main/java/com/starpiece/typen/data/library/thumbnail/LibraryThumbnailLifecycle.kt:thumbnailDir` |
| 원자적 파일 이동 (tmp → 최종) | `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:moveReplacing` |
| 원자적 쓰기 내구성 (rename 전 파일 fsync) | `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:writeAtomic` |
| 사용자 설정 원자적 쓰기 (DataStore 자체 경로 — scratch 기록 → 파일 fsync → 원자 이동) | `app/src/main/java/com/starpiece/typen/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore` |

캐시는 전부 파생 데이터다 — 비워도 정확성이 달라지지 않아야 하며, 달라진다면 그것은 캐시가 아니라 숨은 상태다. 화면처럼 캐시가 채워질 때까지 다른 표현(편집 화면 이미지의 LOD)으로 그리고 채워지면 다시 그리는 경우는 정지 화면 단위로 읽는다 — 비우면 다시 채워질 때까지의 프레임이 달라지고 정지 화면은 같다([ADR-0247](Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)). 썸네일 두 캐시의 생성 · 무효화 · 확보는 [Library Spec](Specs/library/library-spec.md) §6 이 정한다.

**원자적 쓰기 내구성**: `writeAtomic` 은 tmp 파일에 쓴 내용을 rename 하기 전 `fsync` 로 디스크 내구성을 확정한다(`AtomicFile.finishWrite` 순서 동형) — 본문 · 인덱스 · 마커 · 복구 스냅샷 사이드카 · 뷰포트 앵커 사이드카 등 이 경로를 공유하는 소비자 전체에 일괄 적용된다. 보장 범위는 **파일 내용 1 회 fsync 뿐**이며, 디렉터리 엔트리(rename) 자체의 durability 는 목표 밖이다(과잉 주장 방지). SAF 사용자 URI 로의 export 복사(`.typen` Export)는 `ContentResolver` 스트림 API 한계로 이 원자 교체 정책을 공유하지 않는다 — 별도 경로다. 원자 쓰기의 절차와 소비자 전체 목록, 원자 교체만 쓰는 경로(썸네일), 원자 쓰기를 거치지 않는 파일 쓰기의 정본은 [Storage Spec](Specs/storage/storage-spec.md) §6 이다.

사용자 설정 파일(`filesDir/datastore/user_preferences.json`)은 `writeAtomic` 을 거치지 않고 DataStore 자체 쓰기 경로를 쓴다 — 같은 디렉터리의 scratch 파일(`.tmp`)에 기록하고 파일 내용을 fsync 한 뒤 최종 파일로 원자 이동하며, 디렉터리 엔트리는 fsync 하지 않는다. 보장 범위가 `writeAtomic` 과 같은 등급이므로, 앱의 원자적 쓰기 경로는 둘이지만 보장은 약해지지 않는다 ([ADR-0146](Decisions/ADR-0146-사용자설정영속계층의typedDataStore채택과문서저장경계밖앱전역설정파일.md)).

### 5.6 컨텍스트 횡단 용어

두 개 이상 모듈에서 쓰이고 정의가 하나인 용어만 여기 둔다. 모듈 안에서만 쓰이는 용어의 본가는 각 모듈 Spec 의 용어 절이다.

| 용어 | 정의 | 코드 대응 |
|---|---|---|
| EMU | 전 모듈 공통 정수 좌표 단위 (1 inch = 914,400) | `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` |
| 길이 값 타입 (`Emu` · `Px` · `Pt`) | 단위마다 하나인 길이 타입 — `Emu` 는 정수 EMU(`Long`), `Px` 는 매체 픽셀(`Float`, DPI 는 담지 않는다), `Pt` 는 타이포그래피 포인트(`Float`). 위치와 길이를 가리지 않고(원점이 있는 좌표도 그 원점에서 잰 길이다), 단위가 다른 길이는 섞으면 컴파일되지 않으며 환산 멤버로만 오간다. 정수 EMU · px · pt 의 수를 담는 선언(저장 필드 · 점 · 사각형 성분 포함)은 모두 이 타입이고 JSON 에는 감싼 수를 그대로 쓴다 (정의 정본: [Domain Model Spec](Specs/domain-model/domain-model-spec.md) §3.13.6, [ADR-0329](Decisions/ADR-0329-길이는단위마다값타입으로나타내고환산은그타입의멤버가맡는다.md)) | `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` · `:Px` · `:Pt` |
| page-local 좌표 | 소유 페이지의 좌상단을 원점으로 하는 절대 EMU 좌표 | `app/src/main/java/com/starpiece/typen/document/RectEMU.kt:RectEMU` |
| 원본 · 원본 키 | 획의 점 목록 · 이미지의 원본 바이트(원본)와 그것을 가리키는 키 — 원본은 element 밖 본문 저장소가 원본 키로 쥐고, element 는 원본 키와 LOD 만 가진다. 원본 키의 같음은 인스턴스 정체성이다 (정의 정본: [Domain Model Spec](Specs/domain-model/domain-model-spec.md) §12 · §11) | `app/src/main/java/com/starpiece/typen/document/BodyKey.kt:BodyKey` |
| LOD | 원본에서 만든 저용량 상세판 — 획은 솎은 정수 상대 점 · 필압 단계, 이미지는 긴 변을 줄여 인코딩한 이미지 또는 디코드 불가 표지. 원본이 생기는 순간 만들고, 원본이 메모리에 없을 때(이미지는 원본 비트맵이 준비되기 전에도) 화면만 쓴다(PDF · 썸네일은 원본으로만) (정의 정본: [Domain Model Spec](Specs/domain-model/domain-model-spec.md) §12.3) | `app/src/main/java/com/starpiece/typen/document/model/StrokeLodFactory.kt:StrokeLodFactory` |
| 원본 상주 관리자 · 상주 계획 | 편집 세션에서 어느 페이지의 원본을 메모리에 둘지 정하고 저장소에 내리기 · 올리기를 시키는 관리자(편집 ViewModel 소유)와, 그 판단인 순수 함수 — 보이는 페이지는 언제나 원본, 그 밖은 가까운 순으로 바이트 예산까지. 3.0 열기 · 편집 진입은 원본을 올리지 않는다 (정의 정본: [Editor Spec](Specs/editor/editor-spec.md) §33 · [Domain Model Spec](Specs/domain-model/domain-model-spec.md) §12.5) | `app/src/main/java/com/starpiece/typen/application/residency/ResidencyController.kt:ResidencyController` · `app/src/main/java/com/starpiece/typen/document/model/ResidencyPlan.kt:plan` |
| 페이지 원점 | page-local `(0, 0)` 이 Editor 화면의 content px 공간에서 갖는 위치 — 주축 성분은 앞 page 주축 길이와 그 사이 페이지 간격의 누적, 교차축 성분은 문서 최대 교차축 길이 중심축 정렬(`(M − m) / 2`)이다(상하 배열이면 가로 `(W − w) / 2` · 세로 높이와 간격의 누적). page-local 좌표에 더하면 content-global 좌표가 된다 (§5.1, 산출 권위 §5.2, 계약 정본: [Renderer Spec](Specs/renderer/renderer-spec.md) §3.4) | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginContentPx` |
| 위치 합성 함수 | page-local EMU 점 · 사각형을 그 페이지 원점 위 content px 에 놓는 순수 함수 — 원점과 dpi 를 인자로 받아 EMU → px 환산과 원점 가산을 한 번에 하며, 음수 page-local(owner page 밖 돌출)을 거부하지 않는다. 역방향(content px 사각형 → page 원점으로 옮긴 캔버스의 page-local px, 원점 빼기만)은 `RectPx.toPageLocal` 하나가 맡는다. 화면 레이어의 위치 계산은 모두 이것을 부르고, 원점이 필요 없는 스칼라 · 길이 환산은 길이 값 타입의 환산 멤버(`Emu.toPx` 등)를 쓴다 (§5.2) | `app/src/main/java/com/starpiece/typen/viewport/PointPx.kt:fromPageLocal` · `app/src/main/java/com/starpiece/typen/viewport/RectPx.kt:fromPageLocal` · `:toPageLocal` |
| 페이지 배열 축 | Editor 화면에서 page 가 이어지는 방향 — 상하(위에서 아래로) · 좌우(왼쪽에서 오른쪽으로) 두 값이며 사용자가 고르는 스크롤 방향이다. 화면 배치(원점 · 컬링 · 소속 판정 · 이동 범위 제한 · 페이지 점프 · 현재 페이지)에만 쓰이고, page-local 좌표 · 문서 모델 · PDF · 썸네일 · 페이지 패널은 축과 무관하다. 유효 축은 문서별 값이 있으면 그것, 없으면 앱 기본값이다 (§5.1, [ADR-0200](Decisions/ADR-0200-페이지배열축의선택과영속과전환.md), 배치 정본: [Renderer Spec](Specs/renderer/renderer-spec.md) §21) | `app/src/main/java/com/starpiece/typen/viewport/PageFlowAxis.kt:PageFlowAxis` |
| 주축 · 교차축 | 페이지 배열 축에서 page 가 누적되는 축(**주축**)과 그에 직교하는 축(**교차축**) — 상하 배열은 주축 Y · 교차축 X, 좌우 배열은 주축 X · 교차축 Y. **문서 주축 범위 밖**은 page 소속 판정이 실패하는 문서 양 끝 바깥이고, **교차축 회색**은 소속은 성립하나 교차축이 작은 page 옆이라 페이지 사각형 밖인 곳이며, **페이지 간격**(아래 행)도 소속은 성립하나 페이지 사각형 밖이다 — 페이지 사각형 밖은 이 세 형상이다 | `app/src/main/java/com/starpiece/typen/viewport/PageFlowAxis.kt:PageFlowAxis` |
| 페이지 간격 | Editor 화면에서 이웃한 두 page 사이에만 두는 주축 간격 — 문서 길이 1.5 mm(54,000 EMU)를 page 치수와 같은 dpi 로 content px 환산하므로 기기 밀도와 무관하게 용지 대비 같은 비율이고 화면에서는 배율을 따른다. 첫 page 앞 · 마지막 page 뒤에는 없고 PDF · 썸네일에도 없다. 간격 안 포인터는 간격 중간점으로 나뉘어 가까운 page 에 속하고(소속 띠) 그 page 변으로 접히며, 페이지 사각형 밖으로 처분된다 (계약 정본: [Renderer Spec](Specs/renderer/renderer-spec.md) §3.4 · §11.9.2, 처분: [Editor Spec](Specs/editor/editor-spec.md) §24.5) | `app/src/main/java/com/starpiece/typen/core/rendering/PageGap.kt:PageGap` |
| 실효 치수 | 페이지가 보유하는 실제 너비 · 높이. 가로 페이지는 `widthEmu > heightEmu` 로 저장되며 방향은 별도 필드가 아니라 `PageSize.isWide` 파생이다 (정의 정본: [Domain Model Spec](Specs/domain-model/domain-model-spec.md) §3.10 · §11) | `app/src/main/java/com/starpiece/typen/document/PageSettings.kt:PageSize` |
| TextBlock-local EMU | PermanentPage contentArea 좌상단을 원점으로 하는 EMU 좌표 — 문단 배치 Y 의 공간 (코드 용어 contentArea-local). page-local 과의 가산 규칙 정본은 [LayoutEngine Spec](Specs/layout-engine/layout-engine-spec.md) §1.4 | `app/src/main/java/com/starpiece/typen/document/PageTextSlice.kt:topYInContent` |
| owner page | element 가 귀속된 페이지 — 기하의 원점을 정의한다 | `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:PageElement` |
| PageElement | 페이지 오버레이 요소의 공통 타입 (스트로크 · 도형 · 이미지) | `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:PageElement` |
| 겹침 층 | 페이지 오버레이 요소의 합성 1차 구분 — 도형·이미지 층이 아래, 손글씨 층이 위이고 텍스트는 둘 다보다 아래다. 층은 `zOrder` 값(도형·이미지 0 · 손글씨 1)으로 실리고 같은 층 안의 앞뒤는 `overlays` 리스트 순서다 (정의 정본: [Domain Model Spec](Specs/domain-model/domain-model-spec.md) §3.9 · §11) | `app/src/main/java/com/starpiece/typen/document/StackingTier.kt:StackingTier` |
| 잉크 경계 | 도형·이미지의 표시 rect(회전·이동이 반영된 축 정렬 외접 사각형)를 도형 외곽선 · 이미지 테두리 선 잉크의 축 방향 최대 돌출량(보수적 상한)만큼 사방으로 넓힌 page-local EMU 사각형 — 도형·이미지를 페이지 안에 두는 배치 판정의 입력이며, 표시 rect 를 쓰는 소비자(선택 메뉴 anchor · 되돌림 강조 · 뷰포트 착지 · hit)와 구별된다 (정의 정본: [Domain Model Spec](Specs/domain-model/domain-model-spec.md) §3.9 · §11, 돌출량 산식: [Shape Spec](Specs/shape/shape-spec.md) §2.8) | `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:inkBoundsEmu` |
| PermanentPage | 사용자가 만든 페이지 — 문서 구조에 영속한다 | `app/src/main/java/com/starpiece/typen/document/model/PermanentPage.kt:PermanentPage` |
| EphemeralPage | 넘침으로 자동 생성되는 페이지 — 레이아웃 결과로만 존재한다 | `app/src/main/java/com/starpiece/typen/document/model/EphemeralPage.kt:EphemeralPage` |
| 경계 스냅 | char 경계를 소비 엔진의 line 격자로 정규화하는 절단 — fit 생산과 표시 슬라이스 소비가 같은 변환을 쓴다 | `app/src/main/java/com/starpiece/typen/document/ParagraphLineLayout.kt:findLineBoundaryIndex` |
| 뷰포트 변환 | 문서 좌표 ↔ 화면 좌표의 zoom · pan 변환 (가역, §5.4) | `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:TransformState` |
| 뷰포트 앵커 | 편집 화면 중앙이 가리키던 페이지 지점 — 페이지 id · 그 페이지의 평탄 순번 · page-local EMU 점이며 배율은 담지 않는다. 화면 이탈 때 캡처해 Library 가 항목별로 영속하고, 재열기 · 재생성 때 초기 배치의 목표점이 된다 (정의 정본: [Renderer Spec](Specs/renderer/renderer-spec.md) §24, 영속 · 보유: [Library Spec](Specs/library/library-spec.md) §15) | `app/src/main/java/com/starpiece/typen/viewport/ViewportAnchor.kt:ViewportAnchor` |
| 결정론적 브러시 | 같은 입력점 · 같은 설정이면 항상 같은 path 를 내는 스트로크 생성 | `app/src/main/java/com/starpiece/typen/document/BrushProfile.kt:calculateWidth` |
| keystone 계약 | 모듈을 가로지르며 위반이 조용한 붕괴로 나타나 단일 권위를 문서와 테스트가 함께 강제하는 계약 (§5.4) | — |
| SSoT | 어떤 값 · 규약의 정의가 존재하는 유일한 위치 (§5.2) | — |
| 측정 정준 DPI | 텍스트 줄바꿈 · fit · caret 측정에 쓰는 Paint 격자의 DPI (72) — 기기 · 매체와 무관하게 고정된 값이며 래스터 DPI 와 역할이 다르다 (§5.2) | `app/src/main/java/com/starpiece/typen/typography/adapter/android/CanonicalLayoutDpi.kt:CanonicalLayoutDpi` |
| 래스터 DPI | EMU → 매체 단위(화면 px · PDF point · 썸네일 px) 래스터 변환에 쓰는 매체별 DPI — 화면은 density × 160, PDF · 썸네일은 72. 렌더러는 이 값을 생성 인자로 받지 않고 매 렌더의 매체 문맥에서 읽는다. 측정 격자에는 관여하지 않는다 (§5.2) | `app/src/main/java/com/starpiece/typen/core/rendering/RenderMediaContext.kt:RenderMediaContext` |
| 시스템 터치 취소 | 플랫폼이 진행 중 포인터를 끊은 것(HOME · 최근 앱 · 시스템 제스처 · 손바닥 거부 등) — 실제 손 뗌과 달리 떨어짐이 이미 소비된 채 도착하며, 진행 중 조작을 확정하지 않는다 (판별 §5.2, 정의 정본: [Gesture Spec](Specs/gesture/gesture-spec.md) §4.3 · §13) | `app/src/main/java/com/starpiece/typen/core/ui/util/SystemPointerCancel.kt:isSystemPointerCancel` |

### 5.7 element 종류 확장

`PageElement` 의 종류 분기는 포괄 갈래(`else`) 없이 써서 새 종류의 누락을 컴파일 오류로 드러내고, 종류 집합이 바뀌면 단위 테스트가 실패해 [element 종류 추가 가이드](Guidelines/element종류추가가이드.md)를 가리킨다 — 컴파일이 잡지 못하는 참여 지점과 그 누락 증상은 가이드가 소유한다.

---

## 6. 아키텍처 결정

**결정의 이유는 이 문서가 소유하지 않는다.** 왜 그렇게 정했는지, 어떤 대안이 있었는지, 무엇이 뒤집혔는지는 ADR 원장이 소유하며, 이 문서는 결정의 **결과**만 서술하고 근거는 링크한다.

→ **[ADR 인덱스 (Decisions)](Decisions.md)**

원장은 append-only 다. 결정이 뒤집히면 기존 ADR 을 고치지 않고 새 ADR 을 등재한 뒤 구 ADR 의 상태를 `Superseded by` 로 표시한다. 따라서 원장을 시간순으로 읽으면 현재 구조뿐 아니라 **왜 다른 구조가 아니게 되었는지**도 따라갈 수 있다.

---

## 7. 문서 체계에서의 자리와 갱신 규율

### 7.1 3층 위계

| 층 | 문서 | 소유 지식 |
|---|---|---|
| 1층 | 본 Overview | 시스템 조망 — 목표 · 경계 · 모듈 지도 · 횡단 규약 |
| 2층 | [모듈 Spec](Specs.md) | 모듈이 무엇을 보장하는가 — 공개 인터페이스 · 규칙 · 불변식 |
| 3층 | KDoc · 테스트 · 코드 | 클래스 구조 · 알고리즘 상세 · API 실 시그니처 |
| 원장 | [ADR](Decisions.md) | 결정과 그 이유 (append-only) |

**3층은 이 체계의 1급 산출물이다.** 클래스 구조 · 알고리즘 상세 · API 실 시그니처의 정본은 KDoc · 테스트 · 코드이며, 1 · 2층 문서는 3층이 소유한 지식을 중복 기재하지 않는다. KDoc 은 현재 상태만 반영한다 — 이력은 git log 와 Worklog 가 갖는다.

문서군의 이력 관리도 같은 원리를 따른다. 설계 · 정의 문서는 버전 파일 계보를 두지 않고 무버전 단일 파일 + git 이력으로 관리하며, 불변 원칙은 기록 유형(Worklog · ADR)에만 적용된다. 과거 세대 문서는 [Archives](Archives.md) 로 옮겨 동결 보존한다 — 사료이지 현행 규범이 아니다.

### 7.2 본 문서의 갱신 트리거

> 본 문서는 다음 변경에만 갱신된다: 모듈 신설 · 폐지 · 의존 방향 변경(§4), 횡단 규약 · SSoT 지정 · keystone 계약 변경(§5), 품질 목표 · 제약 변경(§1 · §3). 클래스 · 알고리즘 · API 시그니처 변경은 본 문서의 갱신 사유가 아니다 — 그 지식은 2층 Spec 과 3층 코드가 소유한다.

이 비대칭이 유지 비용을 낮추는 본체다. 변경이 없으면 갱신 의무도 없고, 있으면 그 이슈 안에서 함께 갱신된다.
