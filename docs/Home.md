# Docunote Wiki

Docunote 는 Android 태블릿 전용 하이브리드 노트 앱이다. 구조화된 텍스트 편집과 자유로운 손글씨를 한 문서 안에서 함께 다루고, 앱 내장 폰트와 결정론적 벡터 브러시로 디바이스가 달라도 같은 시각 결과를 보장한다. 문서는 자체 ZIP 컨테이너 `.dnote` 로 저장되며, 네트워크 없이 로컬에서만 동작한다. 가로 방향 태블릿 전용이고 스타일러스와 하드웨어 키보드를 함께 쓰는 사용을 전제한다.

Docunote 의 현행 설계·정의 문서 전량이 여기서 도달 가능하다. 문서는 3층 위계와 결정 원장으로 구성되며, 각 층은 소유하는 지식이 다르다. 같은 지식을 두 층이 함께 적지 않는다.

## 1. 문서 위계

주요 문서: [Overview](Overview.md) · [Specs 인덱스](Specs.md) · [Decisions 인덱스](Decisions.md) · [QA](QA.md) · [Guidelines](Guidelines.md)

```mermaid
flowchart TB
    OV["1층 — Overview<br/>시스템 조망 · 모듈 지도 · 횡단 규약"]
    SP["2층 — 모듈 Spec (도메인당 1파일)<br/>이 모듈이 무엇을 보장하는가"]
    CD["3층 — 코드 최근접 (KDoc · 테스트 · 코드)<br/>클래스 구조 · 알고리즘 · 실 시그니처"]
    AD["ADR 원장<br/>왜 그렇게 결정했는가"]
    OV -->|상세 위임| SP
    SP -->|상세 위임| CD
    AD -.->|근거| OV
    AD -.->|근거| SP
```

| 층 | 소유 지식 | 소유하지 않는 것 | 위치 |
|---|---|---|---|
| 1층 Overview | 품질 목표·제약, 시스템 컨텍스트, 모듈 경계와 의존 방향, 횡단 규약(좌표·SSoT·결정론성·keystone), 횡단 용어 | 클래스·알고리즘·API 시그니처 | [Overview](Overview.md) |
| 2층 Spec | 모듈의 공개 인터페이스 계약, 불변식·핵심 규칙, 모듈 내 알고리즘 규정, 모듈 용어 | 타 모듈의 책임 분배(1층 소관), 결정의 이유(원장 소관) | [Specs 인덱스](Specs.md) |
| 3층 코드 최근접 | 클래스 구조, 알고리즘 상세, 실제 시그니처, 테스트가 고정한 동작 | — (여기가 정본이다) | 코드 저장소의 KDoc·테스트 |
| ADR 원장 | 결정의 맥락·대안·채택 근거·귀결 | 현재 무엇이 보장되는가(2층 소관) | [Decisions 인덱스](Decisions.md) |

**3층 규약**: 클래스 구조·알고리즘 상세·API 실 시그니처의 정본은 KDoc·테스트·코드이며, 이들은 본 문서 체계의 3층으로서 1급 산출물이다. 1·2층 문서는 3층이 소유한 지식을 중복 기재하지 않는다. KDoc 은 현재 상태만 반영한다(이력은 git log·Worklog).

**버전 관리**: 현행 문서는 전 위계에서 무버전 단일 파일이다. 개정은 파일을 직접 고치고, 이력은 git 이 소유한다. 파일명에 버전을 붙이지 않으며, 문서 간 상호 참조는 언제나 현행 파일을 가리킨다. 불변 원칙은 기록 유형(Worklog·ADR)에만 적용된다 — 근거는 [ADR-0016](Decisions/ADR-0016-설계문서무버전단일파일체제.md)·[ADR-0017](Decisions/ADR-0017-신설문서군버전계보미도입.md).

**작성 규약**: [Spec 템플릿](Specs/spec-template.md) · [ADR 템플릿](Decisions/adr-template.md)

**절 등급 표기**: 신 템플릿을 적용한 Spec 은 절마다 `[계약]`(코드와의 일치가 실측 검증됨 — 구현 근거로 인용 가능) / `[목표 설계]`(설계 의도 — 구현 근거로 인용 금지) / `[위임]`(정본이 다른 문서에 있음)을 표기한다. `§0 표기 규약` 절이 없는 문서는 아직 이 표기가 도입되지 않은 것이며, 문서 단위로 "전면 미검증" 취급한다 ([Specs 인덱스](Specs.md)의 Status 열 참조).

## 2. 문서 갱신 트리거 (파생본)

문서 갱신은 소비가 아니라 **변경 영향**이 결정한다. 코드·설계 변경이 아래 표의 트리거에 해당하면, 해당 문서 갱신은 그 이슈의 산출물에 포함된다 (별도 문서 이슈로 이연하지 않는다).

> 이 표의 집행 SSoT 는 워크플로 문서(`.claude/workflow.md` — 비공개 설정 저장소)이며 본 표는 그 파생본이다. 두 표가 어긋나면 워크플로 문서가 우선한다. Wiki 열람자는 워크플로 문서에 접근할 수 없으므로 여기에 전문을 싣는다. 명령 경로는 코드 저장소 루트 기준이다(이 Wiki 트리는 코드 저장소의 `docs/`).

| 트리거 (변경 유형) | 갱신 대상 |
|---|---|
| 모듈 공개 인터페이스(제공 API) 변경 | 해당 모듈 Spec 의 Inbound 절 + 의존측 모듈 Spec 의 Outbound 절 |
| 모듈 신설·폐지·의존 방향 변경 | Overview §4 모듈 지도 + 본 문서 §3 현행 문서 표 + `_Sidebar` |
| 횡단 규약(EMU·좌표 공간·DPI SSoT·결정론성) 변경 | Overview §5 + 소유 Spec 의 해당 절 |
| keystone 계약 변경 | Overview §5 + 소유 Spec + ADR (역전이면 supersede) |
| 도메인 용어 신설·rename | 해당 Spec 의 모듈 용어 표 + (횡단 용어면) Overview §5 용어 표 |
| 불변식·핵심 규칙 변경 | 해당 Spec 의 핵심 규칙 절 (ID 재사용 금지 — 새 ID 부여) |
| 사용자 확정 결정 (ADR 선별 기준 충족) | ADR 신설(번호는 등재 직전 `tools/adr_ledger.py --next`, 만든 직후 커밋) + [Decisions 인덱스](Decisions.md) 원장 표 행(주제 · 등재 사유) + `tools/adr_ledger.py --write` + 관련 모듈 Spec 의 "관련 ADR" 절 |
| 결정 역전 | 새 ADR(번호는 `tools/adr_ledger.py --next`) + 구 ADR 의 상태·대체 행 Superseded 표기 + 원장 표 행 + `tools/adr_ledger.py --write` |
| Spec 개정 | 해당 Spec 파일 직접 개정 + Status 가 바뀌면 [Specs 인덱스](Specs.md) 행 |
| QA 문서(수동 검증 매트릭스·테스트 실행 정책·테스트 전략) 발행·개정 | [QA 인덱스](QA.md) 행 (신설이면 본 문서 §3 현행 문서 표 행도) |
| `PageElement` 종류 분기(`is`·`when`·`filterIsInstance`) 또는 도형·이미지 쌍 열거(ViewModel·controller·선택 상태의 나란한 나열) 신설·제거 | [element 종류 추가 가이드](Guidelines/element종류추가가이드.md) 해당 행 |
| 문서 파일 이동·개명·폐기 | [Archives 인덱스](Archives.md) 등재 + 문서 게이트 실행으로 링크·등재 잔존 검증 |
| 문서 규약 변경 (템플릿·등급 표기·앵커 형식·트리거 표) | [Spec 템플릿](Specs/spec-template.md)·[ADR 템플릿](Decisions/adr-template.md) + 문서 게이트(`tools/docs_gate.py`)의 검사 규칙(원장 검사는 `tools/adr_ledger.py`) + **본 표(파생본)** |

표에 **없는** 변경(클래스 내부 구조·알고리즘 상세·비공개 시그니처)은 문서 갱신 의무가 없다 — 3층(KDoc·테스트)이 코드와 함께 갱신된다. 이 비대칭이 유지비용 절감의 본체다.

## 3. 현행 문서 전량

| 문서 | 층 | 역할 |
|---|---|---|
| [Overview](Overview.md) | 1층 | 품질 목표·시스템 컨텍스트·모듈 지도·횡단 개념 |
| [Specs 인덱스](Specs.md) | 2층 인덱스 | 도메인별 현행 Spec 과 Status, Spec 없는 모듈 목록 |
| [dnote Spec](Specs/dnote/dnote-format-spec.md) | 2층 | `.dnote` 컨테이너와 `document.json` schema, 다형 직렬화 정책 |
| [domain-model Spec](Specs/domain-model/docunote-domain-model-spec.md) | 2층 | 문서 모델의 정적 구조 — 클래스·시그니처·불변식·책임 분배 |
| [editor Spec](Specs/editor/docunote-editor-spec.md) | 2층 | 편집 동적 동작 — 입력 반영·격상·페이지 삽입/삭제·IME·Undo/Redo·명령 dispatch, Editor 화면 focus 계약, 툴바 탭 패널 정적 구조 계약, 저장 실패 스냅샷 격리 보존·복구 제안 계약 |
| [export Spec](Specs/export/docunote-export-spec.md) | 2층 | PDF 출력 — 출력 포트 계약 · 내보내기마다 조립하는 격리 렌더 스택과 재-layout 렌더 대상 · 페이지 박스 산출 · PDF 생성 시퀀스 · 스레드·실패·취소·자원 처분 |
| [foundation Spec](Specs/foundation/docunote-foundation-spec.md) | 2층 | DI·로깅 기반 — 컨테이너 기동 · 정의 종류별 인스턴스 수명 배치 · 편집 스코프와 앱 수명 코루틴 스코프의 계약 · 이름 붙은 한정자 · 로깅 포트와 그 Android 구현의 빌드별 출력 · 계층별 로깅 수단 |
| [formula Spec](Specs/formula/docunote-formula-spec.md) | 2층 | 수식 — 조판 포트와 엔진과 무관한 조판 결과 모델, 내장 typst 엔진 어댑터(감싸기 · 샌드박스 · 작업자 · 시간 제한 · 실패 종류), 수식 렌더러, 엔진 판 · 수식 폰트 고정과 엔진 고지 생성 |
| [gesture Spec](Specs/gesture/docunote-gesture-spec.md) | 2층 | 포인터 입력의 순수 판정 — 상태 기계·전이표·2-finger 승격·진행 조작 종료·tap 사슬·입력 모드와 진입 라우팅, 엔진-어댑터 경계 계약 |
| [handwriting Spec](Specs/handwriting/docunote-handwriting-spec.md) | 2층 | 스트로크 모델과 결정론적 Brush 알고리즘, 손글씨 렌더 |
| [image Spec](Specs/image/docunote-image-spec.md) | 2층 | 이미지 element 모델·원본 · LOD·변형/crop·렌더 |
| [layout-engine Spec](Specs/layout-engine/docunote-layout-engine-spec.md) | 2층 | 레이아웃 계산·EphemeralPage 생성/소멸·격상 atomicity·Hit Test·캐싱 |
| [library Spec](Specs/library/docunote-library-spec.md) | 2층 | 다중 문서 관리 — 저장소 연산별 실패 계약 · 저장소 레이아웃 · 인덱스 영속과 자가 복구 · 썸네일 수명 · Import 게이트 · 저장 실패 산출물 저장소(마커 · 복구 사이드카) · 항목별 사이드카 저장소(뷰포트 앵커 · 페이지 배열 축) · 동시성, Library 화면의 행동 계약 |
| [preferences Spec](Specs/preferences/docunote-preferences-spec.md) | 2층 | 사용자 설정 — 앱 전역 설정의 영속(사용자 설정 파일 · 손상 교체 · 쓰기 직렬화), 최근 사용 색 목록 규칙, 앱 기본 페이지 배열 축의 저장 · 읽기 규칙, 관찰 공유 · 기록 수명 · 입출력 예외 흡수를 맡는 설정별 앱 수명 보유자 |
| [renderer Spec](Specs/renderer/docunote-renderer-spec.md) | 2층 | 렌더 진입점과 합성 순서·매체별 처리·좌표 공간 체인·Viewport 변환 |
| [shape Spec](Specs/shape/docunote-shape-spec.md) | 2층 | 도형 element 모델·ShapeEngine·스타일·렌더 |
| [storage Spec](Specs/storage/docunote-storage-spec.md) | 2층 | 저장·직렬화 구현 — 문서 저장소와 파일 연산의 계약 · 원자 쓰기와 검증 게이트 · 문서 예외의 발생과 매핑 · 스레딩과 호출자 직렬화 · 원자 쓰기 소비자 · 로드 파이프라인 · 이미지 바이트 결선 · 입력 견고성. wire 형식은 dnote Spec |
| [ui-assembly Spec](Specs/ui-assembly/docunote-ui-assembly-spec.md) | 2층 | 화면 조립 — 앱 셸(단일 Activity·합성 루트·라우트와 백 스택·외부 열기·테마·표시 서식 유틸)과 Editor 화면 조립(편집 진입 호스트·컴포지션 트리·상태 소유·명령 경로·IME 배치·콘텐츠 캔버스 레이어 스택·뷰포트 writer 중재·툴바 호스팅·표면 목록). 화면의 행동 계약은 기능 Spec 에 위임 |
| [Decisions 인덱스](Decisions.md) | 원장 | 아키텍처 결정 원장 — 주제별 · 번호순 (ADR 개별 문서는 이 원장이 등재) |
| [QA 인덱스](QA.md) | How-to | 테스트 실행·검증 문서 인덱스 — 테스트 실행 정책 · 테스트 전략 · 프레임 성능 측정 · 메모리 측정 등재, 현행 수동 검증 문서 없음 |
| [테스트 실행 정책](QA/테스트실행정책.md) | How-to | JVM 단위 테스트 전체 실행의 격리 경계·hang 상한·정상 완주 기준선 |
| [테스트 전략](QA/테스트전략.md) | How-to | 무엇을 테스트 증거로 인정하는가 — 테스트 계층별 역할·증거 등급·guard-first·오라클 규약·false-green 차단·결과 보고·커버리지 |
| [프레임 성능 측정](QA/프레임성능측정.md) | How-to | 120Hz 목표의 판정 정의·측정 조건·시나리오와 유효성 구간·재구성 구간(기록)·결과 해석·비게이트 쓰임·현행 기준선 |
| [메모리 측정](QA/메모리측정.md) | How-to | 메모리 목표의 지표 정의(유휴 대비 증분 PSS)·측정 조건·기준 문서·시나리오·누수 판정·결과 해석·비게이트 쓰임·현행 기준선 |
| [Guidelines 인덱스](Guidelines.md) | How-to | 개발 가이드 목록 |
| [에러 처리 가이드](Guidelines/에러처리가이드.md) | How-to | 레이어별 예외 타입·Fail-Fast·계약 문서화 관용구 |
| [element 종류 추가 가이드](Guidelines/element종류추가가이드.md) | How-to | PageElement 새 종류의 편집·결정 지점과 누락 증상, 검출 기제(컴파일·테스트·침묵) |
| [Archives 인덱스](Archives.md) | 사료 | 동결 사료군 안내 |

**이 표에 없는 현행 문서** (의도적 비등재 — 각각 소유 인덱스가 등재한다):

| 대상 | 등재처 |
|---|---|
| 진입점 2종 (`Home` — 본 문서 · `_Sidebar`) | 위계상 진입점 자신이라 표의 대상이 아니다 |
| 템플릿 2종 ([Spec 템플릿](Specs/spec-template.md) · [ADR 템플릿](Decisions/adr-template.md)) | §1 작성 규약 |
| ADR 개별 문서 | [Decisions 인덱스](Decisions.md) |

## 4. Archives

[Archives](Archives.md) 는 동결 사료다. **현행 규범이 아니며 인용을 금지한다.** 폐기된 HLD 20파일과 구버전 Spec 45파일, 무효 판정된 가이드·계획, 현행성을 잃은 QA 매트릭스 3파일이 그 아래에 보존되어 있다. 사료가 규범과 섞이지 않도록 물리적으로 격리한 것이며, 그 안의 "최신" 표기와 규범 서술은 전부 무효다.

## 5. 저장소

- 코드 · 문서: [docunote](https://gitlab.starpiece.net/docunote/docunote) — 이 Wiki 의 원본은 코드 저장소의 `docs/` 다. 문서는 코드와 같은 브랜치에서 고치고 `dev` 로 merge 된다
- Wiki: [docunote.wiki](https://gitlab.starpiece.net/docunote/docunote.wiki) — `dev` 의 `docs/` 를 그대로 옮긴 읽기 전용 미러다. push 때 게시되므로 진행 중인 이슈의 문서는 merge 와 게시 전까지 여기 나타나지 않는다. 이 저장소에 직접 커밋하지 않는다 — 다음 게시가 멈춘다
