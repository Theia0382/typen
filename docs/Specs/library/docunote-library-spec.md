# Docunote Library Spec

## 메타데이터

| 항목 | 내용 |
|---|---|
| Date | 2026-09-27 |
| Status | Draft |
| Scope | Library — 다중 문서 관리(생성 · 삭제 · 이름 변경 · 편집 저장 · Import · 내보내기)의 공개 인터페이스와 연산별 실패 계약, 저장소 레이아웃, 인덱스 영속과 자가 복구, 썸네일 수명, Import 게이트의 순서, 저장 실패 산출물 저장소(저장 실패 마커 · 복구 사이드카), 항목별 뷰포트 앵커 저장소와 그 앱 수명 보유자, 항목별 페이지 배열 축 저장소와 그 앱 수명 보유자, 동시성과 스레딩, Library 화면의 행동 계약 |
| Bounded Context | Library (`domain/library` · `data/library` · `application/library` · `presentation/library`) — Library 화면(`presentation/compose/screens/library`)의 행동 계약을 함께 소유하며, 화면이 라우트에 붙는 조립은 UI 조립 모듈이 소유한다 |
| Related | [Editor Spec](../editor/docunote-editor-spec.md), [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md), [Export Spec](../export/docunote-export-spec.md), [Renderer Spec](../renderer/docunote-renderer-spec.md), [.dnote 형식 Spec](../dnote/dnote-format-spec.md), [Domain Model Spec](../domain-model/docunote-domain-model-spec.md), [Image Spec](../image/docunote-image-spec.md), [Storage Spec](../storage/docunote-storage-spec.md), [Foundation Spec](../foundation/docunote-foundation-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목(`##` · `###` · `####`)에는 등급을 표기한다. 무표기 절은 금지된다 — 예외는 문서 머리의 메타데이터 표와 본 "§0 표기 규약" 절 자신뿐이다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "library Spec §N" 이 성립하기 위한 전제)
- 규칙 ID 는 접두 `LIB-INV` 를 쓰며 본 문서의 이력 전체에서 전역 유일하다 — 폐기된 ID 도 재사용하지 않고, 의미가 바뀌면 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) §4.2 모듈 표이며, 본 문서는 자기 모듈의 의존 관계를 §2.2 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반(`{경로.kt:심볼}`)으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다.
- 파일 위치는 앱 전용 내부 저장소 루트(`filesDir`)와 앱 캐시 디렉터리(`cacheDir`) 기준으로 적는다. "라이브러리 디렉터리" 는 `filesDir/library` 다.
- "취소" 는 코루틴 취소를 뜻한다.

---

## 1. Purpose 와 경계 [계약]

코드 대응(대표 앵커 — 도메인 포트 · 구현): `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:LibraryRepository` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:LocalLibraryRepository`

### 1.1 목적 [계약]

사용자의 문서들을 앱 전용 내부 저장소에 보관하고 목록으로 보여 준다. 새 문서 만들기 · 이름 변경 · 삭제 · 다른 앱의 `.dnote` 가져오기(Import) · 밖으로 내보내기(`.dnote` · PDF)가 모두 이 모듈의 저장소 연산을 지나며, 편집 중인 문서의 본문 저장도 이 모듈의 저장 연산 하나로 들어온다. 목록은 인덱스 파일로 영속하고, 인덱스가 없거나 손상되면 문서 파일에서 스스로 다시 만든다. 카드에 보일 썸네일을 만들어 캐시하고, 자동 저장이 실패했을 때 남기는 두 산출물 — 실패 사실 마커와 실패 시점 편집 스냅샷(복구 사이드카) — 의 저장소를 제공한다. 문서마다 마지막으로 보던 화면 지점(뷰포트 앵커)을 `.dnote` 밖의 앱 로컬 사이드카로 보관하고, 편집 화면이 그 앵커를 읽고 기록하는 앱 수명 보유자를 제공한다(§15). 같은 방식으로 문서마다 사용자가 고른 페이지 배열 축(이 문서만의 페이지 넘김 방향 — 상하 또는 좌우)을 `.dnote` 밖의 앱 로컬 사이드카로 보관하고, 그 값을 읽고 기록하는 앱 수명 보유자를 제공한다(§16).

| 층 | 패키지 | 내용 |
|---|---|---|
| domain | `domain/library` | 저장소 포트 · 항목 모델 · 저장 결과 · 저장 실패 산출물 포트 2종과 no-op 구현 · 뷰포트 앵커 포트 · 페이지 배열 축 포트 · 썸네일 생성기 포트 · 기본 표시명 정책. Android 비의존 — 모듈 밖 import 는 문서 모델 · 뷰포트 앵커 값 타입과 페이지 배열 축 값 타입(`domain/layout`) · 코루틴 흐름 · 직렬화 어노테이션 · 표준 입출력 스트림과 파일뿐이다 |
| data | `data/library` | 저장소 구현 · 썸네일 수명 부품(저장소 구현이 만들어 쓰는 내부 부품, §6) · 인덱스 저장소 · 저장 실패 마커 저장소 · 복구 사이드카 저장소 · 뷰포트 앵커 사이드카 저장소 · 페이지 배열 축 사이드카 저장소 · 두 사이드카 저장소가 함께 쓰는 항목별 사이드카 파일 연산(§15.2 · §16.2) |
| application | `application/library` | Library 화면 상태 보유자 · 목록 상태(§11.1) · 뷰포트 앵커의 앱 수명 보유자 · 문서별 페이지 배열 축의 앱 수명 보유자 · 두 보유자가 함께 쓰는 최신값 영속(영속 대기 맵 · 비동기 영속 · 예외 흡수, §15.3 · §16.3) |
| presentation | `presentation/library` | 썸네일 생성기 구현(렌더 스택 격리 조립 호출 · 첫 페이지 렌더 · 부호화) |
| 화면 | `presentation/compose/screens/library` | Library 화면 · 썸네일 메모리 캐시(§6.6) — 패키지는 UI 조립 모듈에 있고, 행동 계약은 본 문서 §11 이 소유한다 |

저장소 구현(data)은 썸네일 생성과 PDF 출력을 도메인 포트로만 알고, 두 구현은 presentation 계층에 있다 — 의존은 domain 포트 방향으로만 흐른다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/library/thumbnail/ThumbnailGenerator.kt:ThumbnailGenerator` · `app/src/main/java/com/starpiece/docunote/presentation/library/thumbnail/CanvasThumbnailGenerator.kt:CanvasThumbnailGenerator` · `app/src/main/java/com/starpiece/docunote/domain/export/PdfExporter.kt:PdfExporter`

### 1.2 경계와 범위 밖 [계약]

**본 문서가 소유하는 것**: 저장소 포트와 연산별 실패 계약(§2), 모듈 불변식(§3), 파일 배치(§4), 인덱스 영속과 자가 복구(§5), 썸네일의 생성 · 확보 · 무효화 수명(§6), Import 게이트의 순서 · 예외 · 파일 무접촉(§7), 내보내기의 Library 쪽 절차(§8), 저장 실패 마커 · 복구 사이드카 저장소의 구현 계약(§9), 잠금 · 디스패처 · 취소 처분(§10), Library 화면의 행동 계약(§11), 항목별 뷰포트 앵커의 영속과 앱 수명 보유(§15), 항목별 페이지 배열 축의 영속과 앱 수명 보유(§16).

| 대상 | 정본 |
|---|---|
| `.dnote` 컨테이너 wire 형식(항목 순서 · manifest 스키마 · 표시명 동기화의 책임자) | [.dnote 형식 Spec](../dnote/dnote-format-spec.md) §3.1 · §5.2 · §5.6.2 |
| 문서 직렬화기 · 원자적 쓰기 · 파일 I/O · 문서 저장소 구현과 문서 예외의 발생 규칙 | [Storage Spec](../storage/docunote-storage-spec.md) §2.1 · §4 · §6 |
| 외부 `.dnote` Import 의 수용 / 거부 판정 권위 | [Overview](../../Overview.md) §5.2 (import 판정 권위 행) — 본 문서는 게이트 순서 · 예외 · 파일 무접촉만 규정한다(§7) |
| 저장 실패 복구 사슬의 기록 시점 · 재진입 게이트 · 표출 · 처분 지점 전체 | [Editor Spec](../editor/docunote-editor-spec.md) §21 — 본 문서는 두 저장소의 구현 계약(§9) |
| 자동 저장의 dirty 판정 · 저장 직렬화 · 실패 표면화 | [Editor Spec](../editor/docunote-editor-spec.md) §12 |
| 썸네일 픽셀 — 대상 페이지 · 래스터 DPI · 표면 치수 · 표면 맞춤 · 부호화 형식 | [Renderer Spec](../renderer/docunote-renderer-spec.md) §6.3 · §12.3 (래스터 DPI 정의 위치 §8.2) — 본 문서는 수명(§6) |
| PDF 생성 — 격리 렌더 스택 · 페이지 박스 · 생성 시퀀스 · 스레드 · 실패 · 취소 · 자원 | [Export Spec](../export/docunote-export-spec.md) §3 · §4 · §5 |
| Library 화면이 라우트에 붙는 자리 · 외부 열기(ACTION_VIEW) 결선 · 표시 서식 유틸 | [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §5 · §6 · §8 |
| 문서 로드가 읽은 원본의 수명 · 열기 방식 | [Image Spec](../image/docunote-image-spec.md) §13 · [Storage Spec](../storage/docunote-storage-spec.md) §13 — Library 의 문서 로드 경로(썸네일 확보 · 이름 변경 · Import 선검증 · PDF 내보내기)는 단발 연산으로 연다: 읽은 원본을 저장소에 남기지 않으므로 원본은 그 연산이 그리는 페이지의 조회 · 쓰는 동안만 쥐어지고(앱 수명 저장소에 남지 않는다), 연산이 끝나면 연 문서를 닫는다 |
| 뷰포트 앵커 값 타입의 의미 · 화면 이탈 캡처 · 초기 배치 복원 | [Renderer Spec](../renderer/docunote-renderer-spec.md) §24 — 본 문서는 영속과 앱 수명 보유(§15) |
| 편집 진입 호스트의 앵커 읽기 · 기록 결선과 구성 변경 재생성의 보장 범위 | [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.1 · §9.5 · §3 |
| 페이지 배열 축의 의미 — 축 값 타입 · 두 축의 배치 기하 · 방향을 바꾸는 순간의 화면 | [Renderer Spec](../renderer/docunote-renderer-spec.md) — 본 문서는 문서별 값의 영속과 앱 수명 보유(§16) |
| 앱 기본 페이지 배열 축(문서별 값이 없는 문서를 여는 축)의 영속 | [사용자 설정 Spec](../preferences/docunote-preferences-spec.md) §6.4 |
| 편집 진입 호스트의 유효 축 해상(문서별 값이 있으면 그것, 없으면 앱 기본값) · 더보기 메뉴의 방향 선택이 문서별 값을 기록하는 결선 | [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.1 · §9.5 · §18.1 |

Editor 화면의 PDF 내보내기는 이 모듈의 저장소를 거치지 않고 편집 중인 메모리 문서를 PDF 출력 포트에 직접 넘긴다([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.5). 선택기 결과의 가져오기 · 내보내기 결선(SAF 결선 컴포넌트)은 UI 조립 모듈에 있다([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §8). Library 의 PDF 내보내기(§8.2)는 저장된 파일을 읽어 출력한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:LibraryRepository` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:exportToPdfStream`

### 1.3 종단 시나리오 [계약]

**① 새 문서** — Library 화면의 새 문서 버튼.

```mermaid
sequenceDiagram
    participant U as Library 화면
    participant M as Library 상태 보유자
    participant R as Library 저장소
    participant D as 문서 저장소
    participant X as 인덱스 저장소
    participant T as 썸네일 작업 (앱 수명 스코프)
    U->>M: createDocument() — 생성 진행 중으로 표시
    M->>R: createDocument() (표시명 없음 · 앱 수명 실행기)
    R->>R: 잠금 획득 · 첫 로드 보장 · UUID 발급 · 기본 표시명 산출
    R->>D: 빈 문서에 표시명 · 시각 메타데이터를 실어 {id}.dnote 원자 쓰기
    R->>R: 크기 측정 · 목록에 항목 추가 (흐름 방출)
    R->>X: 인덱스 저장 (실패는 흡수)
    R-->>T: 썸네일 생성 시작 (기다리지 않음)
    R-->>M: 새 항목
    M-->>U: 생성 완료 사건 (항목 id) — 생성 진행 중 해제
    U->>U: editor/{id} 로 이동
```

**② 편집 저장** — 자동 저장 · 수동 저장이 편집 중인 문서를 저장한다.

```mermaid
sequenceDiagram
    participant A as 자동 저장 컨트롤러
    participant R as Library 저장소
    participant D as 문서 저장소
    participant T as 썸네일 작업 (앱 수명 스코프)
    A->>R: saveDocument(id, 문서, 세션 보유)
    R->>R: 첫 로드 대기 · 잠금 밖 끌어올림 (문서가 참조하지 않지만 아직 쥐어진 옛 원본을 메모리에 고정)
    R->>R: 잠금 획득 (끝날 때까지 유지) · 항목 조회
    alt 항목 없음
        R-->>A: TARGET_ABSENT (본문 무기록)
    else 항목 있음
        R->>R: 쓰는 문서의 표시명을 항목 표시명으로 맞춤
        R->>D: 본문 원자 쓰기 (완료까지 대기)
        R->>R: 세션을 방금 쓴 파일로 재결선 (실패는 경고 — 옛 핸들로 같은 내용을 읽는다)
        R->>R: 수정 시각 · 크기를 담은 목록 스냅샷으로 인덱스 저장 → 목록 공개 (흐름 방출)
        R-->>T: 썸네일 생성 시작 (저장한 문서 · 세션 보유 하나 더 — 생성이 끝나면 놓는다)
        R-->>A: SAVED (본문 · 항목 반영 완료)
        T->>T: 생성 → 원자 교체
        T->>R: 잠금 안에서 썸네일 완료 시각 갱신 → 인덱스 저장 (항목 수정 시각 · 크기는 그대로)
    end
```

**③ Import** — Library 화면의 가져오기 또는 외부 열기.

```mermaid
sequenceDiagram
    participant C as 호출자 (SAF 결선 컴포넌트 — Library 가져오기 · 외부 열기)
    participant R as Library 저장소
    participant D as 문서 저장소
    C->>R: importFromStream(입력 스트림, 표시명 또는 없음)
    R->>R: Import 잠금 획득 (Import 끼리만 줄 선다) · 남은 스테이징 정리
    R->>R: 스테이징 복사 (앞부분이 .dnote 가 아니면 즉시 거부) → ZIP 검사 게이트
    R->>D: 스테이징 파일 열기 (단발 연산) · 본문 선검증 (전 원본 체크섬)
    R->>R: 저장소 잠금 획득 · 첫 로드 보장 · 새 UUID · 표시명
    R->>D: 열린 문서를 {id}.dnote 에 현행 형식으로 다시 써서 등재 (원자 쓰기)
    R->>R: 목록 추가 · 인덱스 저장 · 연 문서로 썸네일 생성 시작 · 저장소 잠금 해제
    R->>R: 스테이징 파일 삭제 (성공 · 실패 공통)
    R-->>C: 새 항목 (게이트 거부 시 예외)
```

**④ 로드와 자가 복구** — 저장소 생성 직후의 초기 로드 작업, 또는 그보다 먼저 잠금을 잡은 첫 변경 연산.

```mermaid
sequenceDiagram
    participant R as Library 저장소
    participant X as 인덱스 저장소
    participant S as 복구 사이드카 저장소
    participant V as 뷰포트 앵커 저장소
    participant P as 페이지 배열 축 저장소
    R->>R: 잠금 획득 · 썸네일 렌더 규약 버전 확인 (불일치면 디스크 캐시 전량 폐기)
    R->>X: 인덱스 로드
    X-->>R: 인덱스 또는 없음 (부재 · 손상)
    opt 없음
        R->>X: 라이브러리 디렉터리 스캔 재구성
    end
    R->>R: reconcile — Missing 제거 (+ 실패 산출물 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 정리) · orphan 흡수 · 경로 재파생
    R->>R: 목록 방출
    opt 스캔 재구성했거나 reconcile 이 바꿨음 (경로 재파생 포함)
        R->>X: 인덱스 저장 (실패는 흡수)
    end
    opt 생존 항목 1개 이상
        R->>S: 생존 항목 밖 복구 사이드카 일괄 회수 (실패는 흡수)
        R->>V: 생존 항목 밖 뷰포트 앵커 사이드카 일괄 회수 (실패는 흡수 — 앞 회수와 독립)
        R->>P: 생존 항목 밖 페이지 배열 축 사이드카 일괄 회수 (실패는 흡수 — 앞 두 회수와 독립)
    end
```

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:createDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importFromStream` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:performLoadAndReconcile`

---

## 2. 공개 인터페이스 [계약]

코드 대응(대표 앵커 — 저장소 포트 · 항목 모델): `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:LibraryRepository` · `app/src/main/java/com/starpiece/docunote/domain/library/model/LibraryItem.kt:LibraryItem`

### 2.1 Inbound — 제공하는 API [계약]

저장소 포트는 스트림만 받는다 — 문서 선택기 Uri 를 스트림으로 바꾸고 스트림을 닫는 일, 문서 선택기 메타데이터에서 표시명을 뽑는 일은 호출자(SAF 결선 컴포넌트 — [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §8)가 한다. 소비자는 Library 화면 상태 보유자(목록 · 생성 · 이름 변경 · 삭제, §11), Library 화면(썸네일 확보), SAF 결선 컴포넌트(Import · 두 내보내기 — Library 가져오기 · 외부 열기 · Library 내보내기), 편집 진입 호스트(항목 조회 · 목록 흐름 · 복구 제안의 조회 · 읽기 · 폐기 · 마커 조회 · 뷰포트 앵커 보유자의 읽기 · 기록 · 페이지 배열 축 보유자의 읽기 · 기록), 자동 저장 컨트롤러(편집 저장 · 마커 · 사이드카의 기록과 소거)다. 복구 스냅샷 포트의 내용 비승계 재기록은 Library 저장소(이름 변경)만 쓴다. 뷰포트 앵커 포트와 페이지 배열 축 포트의 소비자는 각자의 보유자와 Library 저장소(정리 훅 · 로드 회수)뿐이며, 편집 진입 호스트는 포트가 아니라 보유자를 쓴다.

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| `observeAll()` | 항목 목록 흐름 — 구독 즉시 현재 값을 주고, 첫 로드가 끝나기 전에는 빈 목록이다 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:observeAll` |
| `awaitLoaded()` | 첫 로드(인덱스 로드 · 자가 복구)가 끝날 때까지 기다린다 — 이미 끝났으면 바로 돌아온다. 화면이 "불러오는 중" 과 "문서 없음" 을 구분하는 데 쓴다(§11.2). 취소는 전파한다 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:awaitLoaded` |
| `get(itemId)` | 첫 로드를 기다린 뒤 id 로 항목을 찾는다 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:get` |
| `createDocument(displayName)` | 빈 문서를 본문 파일로 쓰고 새 항목을 발급한다(§1.3 ①). 표시명이 없으면 기본 표시명 정책을 쓰고, 있으면 검증 없이 그대로 쓴다 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:createDocument` |
| `delete(itemId)` | 본문 파일 · 썸네일 파일 · 실패 산출물 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 · 인덱스 항목을 지운다 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:delete` |
| `rename(itemId, newName)` | 본문을 단발 연산으로 열어 새 표시명으로 다시 쓴 뒤(manifest 표시명 동기화 — 원본은 메모리에 올리지 않고 옛 항목 바이트를 그대로 옮긴다, 연 문서는 끝나면 닫는다. 같은 항목을 연 다른 편집 세션은 재결선하지 않는다 — LIB-INV20) 항목의 표시명 · 수정 시각 · 크기를 바꾼다. 재기록은 복구 사이드카의 계보를 이월하는 연산 안에서 한다(LIB-INV16). 본문 파일 이름과 경로는 불변이다 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:rename` |
| `saveDocument(itemId, document, bodies)` | 편집 저장의 단일 진입 — 자동 · 수동 저장 모두 이 연산을 지난다. `bodies` 는 그 문서와 한 쌍인 편집 세션 본문 저장소의 보유다(닫는 것은 호출자). 잠금 밖에서 끌어올림을 하고, 쓰는 문서의 표시명을 항목 표시명으로 맞춰 본문을 쓰고(원본은 `bodies` 의 원본 출처 — 메모리 원본은 부호화, 메모리에 없는 원본은 옛 항목 바이트를 옮긴다), 세션을 새 파일로 재결선하고, 항목 수정 시각 · 크기를 반영한 뒤 결과를 `SaveDocumentOutcome` 으로 알린다(§1.3 ② · LIB-INV15 · LIB-INV20) | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:saveDocument` |
| `importFromStream(input, displayName)` | 스테이징 복사 · ZIP 검사 게이트 · 열기 · 본문 선검증을 통과한 입력만 새 id 로, 열린 문서를 현행 형식으로 다시 써서 등재한다. 표시명은 인자 → 문서 metadata 표시명 → 기본 표시명 순이다(§7) | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:importFromStream` |
| `exportToStream(itemId, output)` | 본문 파일 바이트를 출력 스트림으로 복사한다(§8.1) | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:exportToStream` |
| `exportToPdfStream(itemId, output)` | 저장된 본문을 단발 연산으로 열어 PDF 로 출력한다(§8.2) | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:exportToPdfStream` |
| `ensureThumbnail(itemId)` | 썸네일 파일의 절대 경로를 확보한다 — 없으면 만든다. 로드 · 렌더가 실패한 항목은 다시 로드하지 않는다(§6.4). 스트림이 아니라 경로를 돌려주는 것은 소비처가 파일 경로 디코드를 쓰기 때문이며, 소비처는 그 경로를 저장하지 않는다 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:ensureThumbnail` |
| `LibraryItem` | 항목 모델 — 인덱스 wire 를 겸한다(§2.4) | `app/src/main/java/com/starpiece/docunote/domain/library/model/LibraryItem.kt:LibraryItem` |
| `SaveDocumentOutcome` | 편집 저장 결과 — 본문을 쓰고 항목에 반영했다 / 항목이 없어 쓰지 않았다. 예외 없는 복귀가 곧 저장 성공은 아니다 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/SaveDocumentOutcome.kt:SaveDocumentOutcome` |
| `SaveFailureStore` · `SaveFailureRecord` · `NoOpSaveFailureStore` | 저장 실패 사실(시각 · 원인 — 실패 분류와 진단 코드, §12)의 기록 · 해소 · 조회 포트와 no-op 구현(§9.1) | `app/src/main/java/com/starpiece/docunote/domain/library/repository/SaveFailureStore.kt:SaveFailureStore` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/SaveFailureStore.kt:SaveFailureRecord` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/NoOpSaveFailureStore.kt:NoOpSaveFailureStore` |
| `RecoverySnapshotStore` · `RecoverySnapshotMeta` · `NoOpRecoverySnapshotStore` | 실패 시점 편집 문서 전체의 기록(실패 시각 · 원인과 함께) · 제시 판정 · 읽기 · 소거 · 일괄 회수 · 내용 비승계 재기록(계보 이월 — §9.3) 포트와 no-op 구현(§9.2). 제시 메타의 원인은 마커와 같은 실패 원인 값이다 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/RecoverySnapshotStore.kt:RecoverySnapshotStore` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/RecoverySnapshotStore.kt:RecoverySnapshotMeta` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/RecoverySnapshotStore.kt:rewriteMainPreservingLineage` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/NoOpRecoverySnapshotStore.kt:NoOpRecoverySnapshotStore` |
| `SaveFailureKind` · `SaveFailureReason` | 저장 실패 원인 — 사용자 문면을 고르는 분류와 진단 코드의 쌍. 저장 시도의 예외를 분류하고(`from`) 대상 부재 상수(`TARGET_ABSENT`)를 둔다. 실패 마커 · 복구 사이드카 · 세션 내 저장 상태가 이 값을 운반하고, 문면은 표시 계층이 만든다(§12 · [ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md)) | `app/src/main/java/com/starpiece/docunote/domain/library/model/SaveFailureReason.kt:SaveFailureKind` · `app/src/main/java/com/starpiece/docunote/domain/library/model/SaveFailureReason.kt:SaveFailureReason` |
| `ViewportAnchorStore` | 항목별 마지막 뷰포트 앵커의 조회 · 기록 · 지움 · 일괄 회수 포트(§15.1) | `app/src/main/java/com/starpiece/docunote/domain/library/repository/ViewportAnchorStore.kt:ViewportAnchorStore` |
| `ViewportAnchorController` — `record(itemId, anchor)` · `read(itemId)` | 뷰포트 앵커의 앱 수명 보유자 — 기록은 즉시 돌아오고 영속은 앱 수명 스코프에서 비동기로 한다(앵커 없음은 지움). 읽기는 영속이 끝나지 않은 기록을 저장소보다 먼저 본다. 취소 외 예외는 전부 흡수한다(§15.3) | `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:ViewportAnchorController` · `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:record` · `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:read` |
| `PageFlowAxisStore` | 항목별 페이지 배열 축(이 문서만의 방향)의 조회 · 기록 · 지움 · 일괄 회수 포트(§16.1) | `app/src/main/java/com/starpiece/docunote/domain/library/repository/PageFlowAxisStore.kt:PageFlowAxisStore` |
| `PageFlowAxisController` — `record(itemId, axis)` · `read(itemId)` | 문서별 페이지 배열 축의 앱 수명 보유자 — 기록은 즉시 돌아오고 영속은 앱 수명 스코프에서 비동기로 한다. 읽기는 영속이 끝나지 않은 기록을 저장소보다 먼저 보고, 값이 없으면 `null`(호출자가 앱 기본값으로 연다). 취소 외 예외는 전부 흡수한다(§16.3) | `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt:PageFlowAxisController` · `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt:record` · `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt:read` |
| `ThumbnailGenerator.generate(document, bodies, outputFile)` | 문서 첫 페이지를 파일로 저장한다. `bodies` 는 그 문서의 원본 조회다 — 첫 페이지의 획 · 이미지 원본만 확보해(다른 페이지의 본문 항목은 읽지 않는다) 원본으로만 그린다(LOD 를 쓰지 않는다 — [Renderer Spec](../renderer/docunote-renderer-spec.md) §26). 구현은 호출마다 독립 렌더 스택을 조립하고(Editor 의 렌더 인스턴스를 재사용하지 않는다), 예외를 던지지 않고 성패만 돌려준다(원본 확보 실패도 `false`) | `app/src/main/java/com/starpiece/docunote/domain/library/thumbnail/ThumbnailGenerator.kt:ThumbnailGenerator` |
| `DefaultFileNameGenerator` | 기본 표시명 정책 — `새 문서` 가 비어 있으면 그것, 아니면 `새 문서 (n)` 중 n = 2 부터 가장 작은 비어 있는 값 | `app/src/main/java/com/starpiece/docunote/domain/library/naming/DefaultFileNameGenerator.kt:DefaultFileNameGenerator` · `app/src/main/java/com/starpiece/docunote/domain/library/naming/DefaultFileNameGenerator.kt:DefaultFileNameGeneratorImpl` |
| `LibraryScreen(onOpenEditor, onOpenCreated, onOpenLicenses, modifier, viewModel)` | Library destination 화면(§11) — 카드 선택은 `onOpenEditor`, 상태 보유자의 생성 완료 사건은 `onOpenCreated` 로 항목 id 를 넘기고, 앱 바 더보기 메뉴의 "오픈소스 라이선스" 는 `onOpenLicenses` 를 부른다(생성 진행 중에는 부르지 않는다 — §11.4). 상태 보유자 기본값은 그 백 스택 항목의 `koinViewModel()` | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreen` |
| `LibraryViewModel` · `LibraryUiState` · `PendingExport` | Library 화면 상태 보유자 — 목록 상태(첫 로드 전 `Loading` · 뒤로 정렬된 `Ready`) · 생성 진행 중 · 생성 완료 사건 · 내보내기 대기 칸을 들고, 생성 · 이름 변경 · 삭제를 앱 수명 실행기에서 시작한다(§11.1 · §11.6) | `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:LibraryViewModel` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryUiState.kt:LibraryUiState` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryUiState.kt:PendingExport` |
| `ThumbnailBitmapCache` | 카드 썸네일 비트맵의 메모리 캐시(§6.6) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/ThumbnailBitmapCache.kt:ThumbnailBitmapCache` |

### 2.2 Outbound — 의존하는 타 모듈 API [계약]

| 의존 API | 소유 모듈 (Spec) | 코드 대응 |
|---|---|---|
| 문서 저장소 포트 — 빈 문서 생성 · 단발 연산 열기 · 저장 · 삭제 | [Storage Spec](../storage/docunote-storage-spec.md) §2.1 · §4.2 | `app/src/main/java/com/starpiece/docunote/domain/document/repository/DocumentRepository.kt:DocumentRepository` |
| 원자 쓰기 `writeAtomic` · 파일 읽기 `readFile` · 원자 교체 `moveReplacingAtomically` · 라이브러리 디렉터리 `getDefaultDirectory` · 본문 파일 이름 `generateLibraryFileName` · 절대 경로 `getAbsolutePath` | [Storage Spec](../storage/docunote-storage-spec.md) §2.1 · §6 | `app/src/main/java/com/starpiece/docunote/data/file/FileManager.kt:writeAtomic` · `app/src/main/java/com/starpiece/docunote/data/file/FileManager.kt:readFile` · `app/src/main/java/com/starpiece/docunote/data/file/AtomicFileMove.kt:moveReplacingAtomically` · `app/src/main/java/com/starpiece/docunote/data/file/LocalFileManager.kt:getDefaultDirectory` · `app/src/main/java/com/starpiece/docunote/data/file/LocalFileManager.kt:generateLibraryFileName` · `app/src/main/java/com/starpiece/docunote/data/file/LocalFileManager.kt:getAbsolutePath` |
| ZIP 검사 게이트 `DnoteImportInspector.inspect` · 앞부분 판정 `FormatDetector.verifyHead` · 형식 상수 `DnoteFormat`(확장자 · manifest 항목 이름 · vendor MIME — 확장자 · MIME 값은 `DnoteFileType` 을 가리킨다) · manifest 모델 `DnoteManifest` | wire — [.dnote 형식 Spec](../dnote/dnote-format-spec.md) §2 · §5, 구현 — [Storage Spec](../storage/docunote-storage-spec.md) §9 | `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/DnoteImportInspector.kt:inspect` · `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/FormatDetector.kt:verifyHead` · `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/DnoteFormat.kt:DnoteFormat` · `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/DnoteManifest.kt:DnoteManifest` |
| 사이드카 payload 직렬화 `serialize` · 복구 전용 검증 생략 읽기 `openForRecovery` | [.dnote 형식 Spec](../dnote/dnote-format-spec.md) §9.3, 구현 — [Storage Spec](../storage/docunote-storage-spec.md) §7.2 | `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/DnoteDocumentSerializer.kt:serialize` · `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/DnoteDocumentSerializer.kt:openForRecovery` |
| 문서 모델 `Document` · 메타데이터 `DocumentMetadata` · 문서 예외 계층 | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.1 · §3.11 | `app/src/main/java/com/starpiece/docunote/domain/document/model/Document.kt:Document` · `app/src/main/java/com/starpiece/docunote/domain/document/model/DocumentMetadata.kt:DocumentMetadata` · `app/src/main/java/com/starpiece/docunote/domain/exception/DocumentException.kt:DocumentException` |
| 진단 코드 `failureDiagnosticCode` — 저장 실패 원인(`SaveFailureReason.from`)이 예외의 진단 코드를 만든다 | [Storage Spec](../storage/docunote-storage-spec.md) §4.3 | `app/src/main/java/com/starpiece/docunote/domain/exception/FailureDiagnostics.kt:failureDiagnosticCode` |
| PDF 출력 포트 `PdfExporter.export` · PDF 확장자 · MIME 상수 | [Export Spec](../export/docunote-export-spec.md) §2.1 | `app/src/main/java/com/starpiece/docunote/domain/export/PdfExporter.kt:export` · `app/src/main/java/com/starpiece/docunote/presentation/export/PdfFormat.kt:PdfFormat` |
| 썸네일 격리 렌더 — 렌더 스택 격리 조립 `RenderStackAssembler.assembleIsolated`(재-layout 포함) · 렌더 진입 `renderViewport` · 원본 조회(렌더하는 문서와 한 쌍인 본문 저장소 — 획 점 · 이미지 원본) | [Renderer Spec](../renderer/docunote-renderer-spec.md) §6.3 · §11.10 · §12.3 · [Image Spec](../image/docunote-image-spec.md) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/assembly/RenderStackAssembler.kt:assembleIsolated` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipeline.kt:renderViewport` · `app/src/main/java/com/starpiece/docunote/domain/document/body/BodyLookup.kt:BodyLookup` |
| 표시 서식 유틸 — 파일 크기 표기 · 저장 제안 파일명 | [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §8 | `app/src/main/java/com/starpiece/docunote/presentation/util/FileSizeFormatter.kt:formatFileSize` · `app/src/main/java/com/starpiece/docunote/presentation/util/DisplayNameSanitizer.kt:sanitizeForFileName` |
| SAF 결선 컴포넌트 — 가져오기 `importDocument` · 내보내기 `exportLibraryItem` · 대상 처분 `discardTarget`(선택기 결과의 스트림 열기 · 표시명 조회 · 결과 알림 · 실패 대상 처분) | [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §8 | `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:importDocument` · `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:exportLibraryItem` · `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:discardTarget` |
| 앱 수명 연산 실행기 `CompletingOperations` · 결과 알림 포트 `UserNotifier` · 알림 종류 `UserNotice` | UI 조립 — [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §2.1 · UI-INV12 | `app/src/main/java/com/starpiece/docunote/application/operation/CompletingOperations.kt:CompletingOperations` · `app/src/main/java/com/starpiece/docunote/application/notice/UserNotifier.kt:UserNotifier` · `app/src/main/java/com/starpiece/docunote/application/notice/UserNotice.kt:UserNotice` |
| `.dnote` 파일 식별 상수 `DnoteFileType`(확장자 · MIME) — 가져오기 선택기 필터 · 내보내기 제안 파일명 | Domain — wire 의미는 [.dnote 형식 Spec](../dnote/dnote-format-spec.md) §13.1 | `app/src/main/java/com/starpiece/docunote/domain/document/format/DnoteFileType.kt:DnoteFileType` |
| 상태 기반 외곽선 텍스트 필드 `OutlinedStateTextField` — 이름 변경 대화상자 입력(§11.5) | [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §2.1 | `app/src/main/java/com/starpiece/docunote/presentation/compose/components/OutlinedStateTextField.kt:OutlinedStateTextField` |
| 앱 수명 코루틴 스코프 · 캐시 디렉터리 · 배선 | [Foundation Spec](../foundation/docunote-foundation-spec.md) §2.3 · §3 | `app/src/main/java/com/starpiece/docunote/di/DataModule.kt` · `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt` |
| 뷰포트 앵커 값 타입 `ViewportAnchor` 와 그 구성 값 — 페이지 식별자 `PageId` · page-local 점 `PointEMU` | 값 타입의 의미는 [Renderer Spec](../renderer/docunote-renderer-spec.md) §24(코드는 Layout 의 `domain/layout`), 구성 값은 [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.12 · §3.13 | `app/src/main/java/com/starpiece/docunote/domain/layout/ViewportAnchor.kt:ViewportAnchor` · `app/src/main/java/com/starpiece/docunote/domain/document/model/Identifiers.kt:PageId` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/PointEMU.kt:PointEMU` |
| 로깅 포트 `Logger` — 뷰포트 앵커 보유자 · 페이지 배열 축 보유자 · Library 화면 상태 보유자가 흡수한 예외를 남긴다. Library 저장소 · 인덱스 저장소 · 저장 실패 마커 저장소 · 복구 · 뷰포트 앵커 · 페이지 배열 축 사이드카 저장소도 생성자로 받는다(기본값 무동작 구현, DI 결선이 실 구현을 넘긴다). 썸네일 수명 · 사이드카 파일 구성요소는 소유 저장소에게서 기본값 없이 받는다 | [Foundation Spec](../foundation/docunote-foundation-spec.md) §2.1 · §5.1 · §5.3 | `app/src/main/java/com/starpiece/docunote/domain/common/logging/Logger.kt:Logger` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:LocalLibraryRepository` |
| 로그 출력 지점 — Android 구현 객체 `AndroidLogger`. 썸네일 생성기가 생성 완료 · 실패를 남긴다 | [Foundation Spec](../foundation/docunote-foundation-spec.md) §5.3 | `app/src/main/java/com/starpiece/docunote/presentation/logging/AndroidLogger.kt:AndroidLogger` |
| 페이지 배열 축 값 타입 `PageFlowAxis`(상하 · 좌우) | Layout(`domain/layout`) — 의미는 [Renderer Spec](../renderer/docunote-renderer-spec.md) | `app/src/main/java/com/starpiece/docunote/domain/layout/PageFlowAxis.kt:PageFlowAxis` |
| 축 저장 문자열 사상 `PageFlowAxisWire` — `encode` · `decode`(모르는 문자열은 값 없음). 사용자 설정의 앱 기본값([사용자 설정 Spec](../preferences/docunote-preferences-spec.md) §5.1)과 같은 사상이다 | 저장 · 직렬화(`data/serializer`) — [Overview](../../Overview.md) §4.2 | `app/src/main/java/com/starpiece/docunote/data/serializer/PageFlowAxisWire.kt:PageFlowAxisWire` |

### 2.3 연산별 실패 계약 [계약]

실패를 알리는 방식은 연산마다 다르다 — 예외 전파 · `false` · `null` · 흡수(로그만 남기고 계속). 모든 변경 연산 · 썸네일 완료 · reconcile 의 **인덱스 파일 저장 실패는 흡수**되며(LIB-INV2) 아래 표에는 따로 적지 않는다. 인덱스 저장의 흡수는 취소를 흡수하지 않는다. 문서 저장소는 연산 도중 관측한 취소를 문서 예외로 바꾸지 않고 취소로 넘긴다([Storage Spec](../storage/docunote-storage-spec.md) §4.3 · INV-ST11) — 그래서 아래 "취소" 는 Library 연산 안 어느 정지점에서 관측된 취소든 같은 처분이다. 변경 연산(생성 · 이름 변경 · 삭제 · Import)은 첫 영속 쓰기부터 인덱스 저장까지 취소에 면역이라(LIB-INV13), 그 구간에 도착한 취소는 연산을 끝까지 반영한 뒤 전파된다.

| 연산 | 성공 | 실패 · 예외 | 실패 뒤 상태 |
|---|---|---|---|
| `observeAll` | 목록 흐름 | 없음 | — |
| `awaitLoaded` | 첫 로드 완료(이미 끝났으면 바로) | 던지지 않는다 — 취소만 전파. 첫 로드 안의 실패는 로드가 흡수한다(§5.2) | — |
| `get` | 항목 또는 `null`(없음) | 던지지 않는다 — 취소만 전파 | — |
| `createDocument` | 새 항목 | 빈 문서 쓰기 실패 → 문서 저장소 예외를 그대로 전파 / 취소 → 빈 문서 쓰기 전이면 전파, 쓰기를 시작했으면 등록 · 인덱스 저장까지 끝낸 뒤 전파(LIB-INV13) | 쓰기 실패 · 쓰기 전 취소면 목록 · 인덱스 무변경, 본문 파일 없음(원자 쓰기는 실패하면 목적지를 만들지 않는다) |
| `delete` | `true` | 항목 없음 → `false` / 본문 파일이 이미 없음 → 나머지 정리를 계속해 `true`(멱등) / 본문 파일 삭제 실패 → 문서 저장소 예외 전파 / 썸네일 파일 삭제 실패 · 실패 산출물 정리 실패 · 뷰포트 앵커 사이드카 정리 실패 · 페이지 배열 축 사이드카 정리 실패 → 흡수 / 취소 → 본문 삭제 전이면 전파, 시작했으면 정리 · 목록 · 인덱스 저장까지 끝낸 뒤 전파(LIB-INV13) | 본문 파일 삭제 실패 · 본문 삭제 전 취소면 썸네일 · 실패 산출물 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 · 목록 · 인덱스 무변경 |
| `rename` | `true` | 비었거나 공백뿐인 이름 → 인자 오류 예외 / 항목 없음 → `false` / 본문 로드 · 재기록 실패 → `false` / 취소 → 본문 로드 중 · 재기록 전이면 전파, 재기록을 시작했으면 계보 이월 · 목록 · 인덱스 갱신까지 끝낸 뒤 전파(LIB-INV13) | 실패 · 재기록 전 취소면 목록 · 인덱스 무변경, 복구 사이드카 계보도 그대로 — 재기록 뒤 취소로 manifest 와 목록 · 인덱스의 표시명이 갈리지 않는다 |
| `saveDocument` | `SAVED`(본문 쓰기 · 항목 수정 시각 · 크기 반영 완료) | 항목 없음 → `TARGET_ABSENT`(본문 무기록) / 본문 쓰기 실패 → 문서 저장소 예외 전파 / 취소 → 전파(본문 쓰기 · 교체 · 인덱스 저장이 끝난 뒤 관측된 취소도 — 호출자는 "저장하지 않았다" 로 다룬다, [Editor Spec](../editor/docunote-editor-spec.md) §12.3) / 뒤이은 썸네일 생성 실패 → 결과에 영향 없음 | 예외 · 취소 전파와 `TARGET_ABSENT` 이면 항목 목록(수정 시각 · 크기)을 바꾸지 않고 썸네일 생성도 없다. 인덱스 저장 뒤에 관측된 취소면 인덱스 파일에만 새 수정 시각 · 크기가 남는다 — 본문이 이미 새 내용이고 다음 저장이 목록 · 인덱스를 다시 맞춘다(LIB-INV15) |
| `importFromStream` | 새 항목 | 단계별 예외 전파 — §7.3 / 취소 → 등재 쓰기 전(스테이징 · 검사 게이트 · 열기 · 본문 선검증)이면 전파, 등재 쓰기를 시작했으면 등록 · 인덱스 저장까지 끝낸 뒤 전파(LIB-INV13) | 성공 · 실패 모두 스테이징 파일을 지운다. 입력 스트림은 닫지 않는다 — 앞부분이 `.dnote` 가 아니면 거기서 읽기를 멈춘다 |
| `exportToStream` | `true` | 항목 없음 → `false` / 복사 중 읽기 · 쓰기 실패 → `false`(예외 비전파) / 취소 → 전파(잠금 대기 · 복사 어느 단계든) | 출력에 이미 쓴 바이트는 남는다(§8.1). 출력 스트림은 닫지 않는다 |
| `exportToPdfStream` | `true` | 항목 없음 → `false` / 본문 로드 · PDF 출력 단계의 실패 → `false`(예외 비전파) / 취소 → 전파(잠금 대기 · 본문 로드 · 출력의 정지점) | 출력 스트림은 닫지 않는다 |
| `ensureThumbnail` | 썸네일 파일 절대 경로 | 항목 없음 · 본문 로드 실패(메모리 부족 같은 `Error` 포함) · 생성 실패 → `null`(로드 · 생성 실패는 기억해 다음 요청은 로드 없이 `null` — LIB-INV17) / 취소 → 전파 | 취소돼도 이미 시작된 생성은 앱 수명 스코프에서 계속된다(§10.4) |

저장 실패 산출물 포트 · 뷰포트 앵커 포트와 보유자 · 페이지 배열 축 포트와 보유자 · 썸네일 생성기 포트의 예외 계약:

| 포트 연산 | 예외 계약 |
|---|---|
| `SaveFailureStore.record` · `clear` | 던질 수 있다 — 호출자가 흡수한다(기록 실패 · 성공 뒤 정리 실패가 호출자의 주 흐름을 깨지 않는다). 현행 구현의 `clear` 는 삭제 실패를 로그로만 남긴다 |
| `SaveFailureStore.get` | 취소 외에는 던지지 않는다 — 읽기 실패 · 손상된 기록은 `null` |
| `RecoverySnapshotStore.record` · `clear` · `purgeOrphans` | 던질 수 있다 — 호출자가 흡수한다 |
| `RecoverySnapshotStore.findProposable` · `readDocument` | 취소 외에는 던지지 않는다 — 손상은 그 사이드카를 지운 뒤 `null` |
| `RecoverySnapshotStore.rewriteMainPreservingLineage` | 넘긴 쓰기를 정확히 한 번 실행하고, 그 쓰기의 예외 · 취소는 그대로 전파한다(그때는 계보를 옮기지 않는다). 계보 기록 자체의 실패는 흡수한다 — 옮기지 못한 사이드카는 다음 제시 판정이 계보 단절로 지운다 |
| `ViewportAnchorStore.write` · `clear` · `purgeOrphans` | 던질 수 있다 — 호출자(뷰포트 앵커 보유자 · Library 저장소)가 흡수한다. 현행 구현의 `clear` · `purgeOrphans` 는 삭제 실패를 로그로만 남긴다(§15.2) |
| `ViewportAnchorStore.read` | 취소 외에는 던지지 않는다 — 부재 · 읽기 실패 · 해석 불가 · 손상은 `null`(앵커 없음). 손상 파일을 지우지 않는다 |
| `ViewportAnchorController.record` · `read` | 호출자에게 예외를 내지 않는다 — 비동기 영속의 취소 외 실패와 저장소 읽기의 취소 외 실패를 흡수해 로깅 포트에 남기고, 읽기는 `null` 로 강등한다(§15.3). 읽기의 취소는 전파된다 |
| `PageFlowAxisStore.write` · `clear` · `purgeOrphans` | 던질 수 있다 — 호출자(페이지 배열 축 보유자 · Library 저장소)가 흡수한다. 현행 구현의 `clear` · `purgeOrphans` 는 삭제 실패를 로그로만 남긴다(§16.2) |
| `PageFlowAxisStore.read` | 취소 외에는 던지지 않는다 — 부재 · 읽기 실패 · 해석 불가 · 손상 · 모르는 축 문자열은 `null`(값 없음 — 앱 기본값으로 연다). 손상 파일을 지우지 않는다 |
| `PageFlowAxisController.record` · `read` | 호출자에게 예외를 내지 않는다 — 비동기 영속의 취소 외 실패와 저장소 읽기의 취소 외 실패를 흡수해 로깅 포트에 남기고, 읽기는 `null` 로 강등한다(§16.3). 읽기의 취소는 전파된다 |
| `ThumbnailGenerator.generate` | 취소 외에는 던지지 않는다 — 모든 실패를 `false` 로 돌려준다 |

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:delete` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:rename` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:exportToStream` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:exportToPdfStream` · `app/src/test/java/com/starpiece/docunote/data/library/LocalLibraryRepositoryCancellationTest.kt` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:ensureThumbnail` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:ensure` · `app/src/main/java/com/starpiece/docunote/data/library/MarkerFileSaveFailureStore.kt:MarkerFileSaveFailureStore` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:SidecarRecoverySnapshotStore` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:SidecarViewportAnchorStore` · `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:ViewportAnchorController` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:SidecarPageFlowAxisStore` · `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt:PageFlowAxisController` · `app/src/main/java/com/starpiece/docunote/presentation/library/thumbnail/CanvasThumbnailGenerator.kt:generate`

### 2.4 항목 모델 [계약]

| 필드 | 뜻 | 제약 |
|---|---|---|
| `id` | 항목 식별자(UUID) — Editor 라우트 인자이자 본문 파일 이름의 몸통 | 비어 있지 않고 공백만으로 이뤄지지 않는다 |
| `displayName` | 표시명 | 없음 — 항목 사이에 중복될 수 있다 |
| `sourceUri` | 본문 파일의 절대 경로 | 비어 있지 않고 공백만으로 이뤄지지 않는다 |
| `createdAt` | 생성 시각(epoch ms) | 0 이상 |
| `modifiedAt` | 항목 수정 시각(epoch ms) — 카드 수정일 표기와 목록 정렬의 키 | 0 이상이고 `createdAt` 이상 |
| `fileSize` | 본문 파일의 바이트 크기, `null` 은 미측정 | `null` 또는 0 이상 |
| `thumbnailUpdatedAt` | 썸네일 (재)생성 완료 시각 — 카드가 썸네일 재조회의 키로 쓴다(§11.3) | `null` 또는 0 이상 |

모델은 직렬화 가능 타입이고 인덱스 파일이 이 모델을 그대로 직렬화한다 — 필드를 바꾸면 인덱스 wire 가 바뀐다. 선택 필드(`fileSize` · `thumbnailUpdatedAt`)는 기본값 `null` 을 가져 그 필드가 없는 인덱스 항목도 읽힌다. 썸네일 파일 경로는 항목에 두지 않는다 — 카드는 `ensureThumbnail` 이 돌려준 경로를 쓴다. 인덱스 JSON 은 미지 키를 무시하므로(§5.1) 폐기된 필드 키(썸네일 상대 경로 `thumbnailUri` · 미리보기 텍스트 `previewText`)가 남은 구 인덱스도 읽힌다. 제약을 어긴 값은 생성 시점에 인자 오류로 거부되며, 인덱스 로드에서는 손상으로 처리된다(§5.2).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/library/model/LibraryItem.kt:LibraryItem` · `app/src/main/java/com/starpiece/docunote/domain/library/model/LibraryItem.kt:modifiedAt`

---

## 3. 핵심 규칙 [계약]

| ID | 규칙 | 코드 대응 |
|---|---|---|
| LIB-INV1 | **항목 id 는 저장소가 발급하는 UUID 이고, 본문 파일 이름은 `{id}.dnote` 다.** 생성과 Import 는 언제나 새 UUID 를 발급한다 — Import 는 파일 안의 문서 id 와 manifest 를 id 로 쓰지 않는다. 스캔 재구성과 orphan 흡수는 파일 이름(확장자 제외)에서 id 를 되살린다. 표시명은 유일하지 않아도 된다 — 기본 표시명만 기존 표시명과 겹치지 않게 고른다 | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:createDocument` · `app/src/main/java/com/starpiece/docunote/data/file/LocalFileManager.kt:generateLibraryFileName` · `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:buildLibraryItem` |
| LIB-INV2 | **목록의 진실은 메모리 항목 목록이고 인덱스 파일은 그 영속 사본이다.** 변경 연산은 목록을 먼저 바꾸고(흐름 방출) 인덱스를 저장하며(편집 저장은 반대 순서 — LIB-INV15), 인덱스 저장 실패는 흡수한다 — 취소는 흡수하지 않는다. 인덱스 파일과 파일시스템의 어긋남은 다음 기동의 로드에서 reconcile 이 맞춘다(§5.4) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:indexFileOf` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:persistIndex` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:performLoadAndReconcile` |
| LIB-INV3 | **Import 거부는 라이브러리 디렉터리에 본문 파일을 남기지 않는다.** 스테이징 복사의 앞부분 판정 · ZIP 검사 게이트 · 열기 · 본문 선검증을 모두 통과한 뒤에만 Import 가 라이브러리 디렉터리에 쓴다(§7). 그 Import 가 저장소의 첫 로드를 맡았다면 로드가 인덱스 파일을 쓰는 것(스캔 재구성했거나 reconcile 이 바꿨을 때 — §5.4)은 Import 의 쓰기가 아니다. 수용 판정의 권위는 [Overview](../../Overview.md) §5.2 다 | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importFromStream` |
| LIB-INV4 | **편집 저장은 본문 쓰기를 끝낸 뒤에만 썸네일 생성을 시작한다.** 썸네일 성패와 무관하게 본문은 영속된다. `SAVED` 가 뜻하는 범위(본문 쓰기와 항목 반영)는 LIB-INV15 가 정한다 | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:saveDocument` |
| LIB-INV5 | **같은 항목의 썸네일 생성은 한 줄로 선다** — 새 생성은 앞선 생성의 완료를 기다린 뒤 시작한다(§6.2) | `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:launch` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:jobs` |
| LIB-INV6 | **썸네일 갱신은 항목 수정 시각을 바꾸지 않는다** — 썸네일 완료는 썸네일 완료 시각만 갱신한다 | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:commitThumbnail` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:generate` |
| LIB-INV7 | **썸네일 렌더 규약 버전이 기록된 값과 다르면, 로드 경로의 첫 단계에서 썸네일 디스크 캐시를 전량 비운다**(§6.5) — 목록의 첫 방출과 모든 썸네일 생성보다 먼저다. 메모리 캐시는 그때 비어 있다(§6.6) | `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:purgeStaleIfNeeded` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:THUMBNAIL_RENDER_CONTRACT_VERSION` |
| LIB-INV8 | **이름 변경은 본문을 먼저 다시 쓰고, 성공해야 항목을 바꾼다.** 새 표시명은 문서 메타데이터에 실려 manifest 표시명으로 동기화되며([.dnote 형식 Spec](../dnote/dnote-format-spec.md) §5.6.2), 본문 재기록이 실패하면 목록 · 인덱스는 그대로다. 생성도 표시명을 문서 메타데이터에 실어 쓴다. 재기록이 복구 사이드카 계보를 끊지 않는 규칙은 LIB-INV16 이다 | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:rename` |
| LIB-INV9 | **항목이 삭제되거나 Missing 으로 제거되면 그 항목의 저장 실패 마커와 복구 사이드카를 함께 지운다** — 취소에 면역으로 완주하고, 두 소거의 실패는 서로를 막지 않는다. 로드마다 생존 항목 밖의 복구 사이드카를 회수하되 생존 항목이 0개면 건너뛴다(§9.4) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:clearItemSidecars` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:performLoadAndReconcile` |
| LIB-INV10 | **라이브러리 디렉터리에서 `.dnote` 로 끝나는 파일만 문서로 본다**(하위 디렉터리는 보지 않는다). 저장 실패 마커 · 복구 사이드카 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 · 인덱스 파일은 이름이 `.dnote` 로 끝나지 않거나 하위 디렉터리에 있어 스캔 · reconcile 에 잡히지 않는다 | `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:scanDnoteFiles` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:reconcileWithFileSystem` · `app/src/main/java/com/starpiece/docunote/data/library/MarkerFileSaveFailureStore.kt:MARKER_SUFFIX` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:PAYLOAD_SUFFIX` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:ANCHOR_SUFFIX` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:PAGE_FLOW_SUFFIX` |
| LIB-INV11 | **뷰포트 앵커 사이드카는 항목과 수명을 같이한다.** 항목이 삭제되거나 Missing 으로 제거되면 저장 실패 마커 · 복구 사이드카를 지우는 같은 취소 면역 소거 안에서 그 항목의 뷰포트 앵커 사이드카도 지우며, 세 소거의 실패는 서로를 막지 않는다. 로드마다 생존 항목 밖의 앵커 사이드카를 복구 사이드카 회수와 독립으로 회수하고(한쪽 실패가 다른 쪽을 막지 않는다), 생존 항목이 0개면 둘 다 건너뛴다. 이름 변경 · 인덱스 스캔 재구성 · orphan 흡수는 항목 id 를 바꾸지 않으므로 앵커를 유지하고, 생성 · Import 는 새 id 라 앵커가 없다. 앵커 사이드카는 클라우드 백업 · 기기 전송 대상이다(§15.2) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:clearItemSidecars` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:performLoadAndReconcile` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:purgeOrphans` · `app/src/test/java/com/starpiece/docunote/data/library/LocalLibraryRepositoryViewportAnchorHookTest.kt` |
| LIB-INV12 | **저장소 잠금은 `withRepositoryLock` 으로만 열고, 획득 대기 · 보유 · 해제가 잠금 디스패처(기본 IO) 위에서 일어난다** — 호출자 디스패처와 무관하다. Editor 화면이 사라질 때 화면 이탈 flush 가 Main 을 막고 저장 사슬 끝의 이 잠금(편집 저장 전체 — LIB-INV15)을 기다리므로([Editor Spec](../editor/docunote-editor-spec.md) §12.2), 보유자(Main 에서 불린 생성 · 이름 변경 · 삭제)가 Main 을 요구하면 교착한다. 잠금 본문만 다른 디스패처로 옮기는 형태는 해제와 대기자 재개가 호출자 디스패처에 남아 이 규칙을 지키지 못한다. 자동 저장 잠금의 짝 규칙은 Editor Spec §12.1 `I-EE10` 이다 | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:withRepositoryLock` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:lockDispatcher` · `app/src/test/java/com/starpiece/docunote/data/library/LibraryRepositoryLockMainHolderDeadlockGuardTest.kt` |
| LIB-INV13 | **변경 연산(생성 · 이름 변경 · 삭제 · Import)은 첫 영속 쓰기부터 인덱스 저장까지 취소와 무관하게 끝까지 한다.** 첫 영속 쓰기는 생성의 빈 문서 저장 · 이름 변경의 본문 재기록 · 삭제의 본문 삭제 · Import 의 등재 쓰기(열린 문서를 라이브러리 파일에 다시 쓰기)다. 그 직전에 이미 요청된 취소를 확인해, 쓰기를 시작하기 전의 취소는 아무것도 쓰지 않고 전파한다. 시작한 뒤의 취소는 목록 갱신 · 실패 산출물 정리(삭제) · 인덱스 저장까지 반영한 뒤 전파한다 — 다시 시도하는 주체가 없는 연산이 본문 파일과 목록 · 인덱스를 어긋난 채 남기지 않게 한다. 앞 단계(잠금 대기 · 본문 로드 · 스테이징 · 검사 게이트 · 본문 선검증)는 취소 가능하다. 면역 구간은 저장소 잠금 안에 있고 디스패처를 바꾸지 않는다(LIB-INV12). 편집 저장은 이 규칙 밖이다 — 그 호출자가 같은 내용을 다음 저장에서 다시 쓴다([ADR-0191](../../Decisions/ADR-0191-Library변경연산의영속구간취소면역.md)) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:createDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:rename` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:delete` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importFromStream` · `app/src/test/java/com/starpiece/docunote/data/library/LocalLibraryRepositoryCancellationTest.kt` |
| LIB-INV14 | **페이지 배열 축 사이드카는 항목과 수명을 같이한다.** 항목이 삭제되거나 Missing 으로 제거되면 저장 실패 마커 · 복구 사이드카 · 뷰포트 앵커 사이드카를 지우는 같은 취소 면역 소거 안에서 그 항목의 페이지 배열 축 사이드카도 지우며, 네 소거의 실패는 서로를 막지 않는다. 로드마다 생존 항목 밖의 축 사이드카를 복구 사이드카 · 뷰포트 앵커 사이드카 회수와 독립으로 회수하고(어느 한쪽 실패가 다른 회수를 막지 않는다), 생존 항목이 0개면 셋 다 건너뛴다. 이름 변경 · 인덱스 스캔 재구성 · orphan 흡수는 항목 id 를 바꾸지 않으므로 축을 유지하고, 생성 · Import 는 새 id 라 문서별 값이 없다 — 앱 기본값으로 열린다. 축 사이드카는 클라우드 백업 · 기기 전송 대상이다(§16.2) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:clearItemSidecars` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:performLoadAndReconcile` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:purgeOrphans` · `app/src/test/java/com/starpiece/docunote/data/library/LocalLibraryRepositoryPageFlowAxisHookTest.kt` |
| LIB-INV15 | **편집 저장은 항목 조회 · 본문 쓰기 · 항목 반영을 저장소 잠금 한 구간에서 한다.** 쓰는 문서의 표시명을 항목 표시명으로 맞춰 쓰고(manifest 표시명 = 항목 표시명), 본문을 쓴 뒤 항목 수정 시각 `max(그 시각, createdAt)` 과 본문 크기를 담은 목록 스냅샷으로 인덱스를 저장한 다음 목록을 공개한다 — 다른 변경 연산과 반대로 인덱스 저장이 먼저다. 그래서 `SAVED` 는 본문 쓰기와 항목 반영이 모두 끝났다는 뜻이고, 예외 · 취소 · `TARGET_ABSENT` 는 목록을 바꾸지 않는다(인덱스 저장 뒤 관측된 취소는 인덱스 파일에만 새 값을 남긴다 — 본문이 이미 새 내용이고 다음 저장이 다시 맞춘다). 본문 쓰기가 잠금 안이라 같은 항목의 삭제 · 이름 변경과 겹치지 않는다 — 대가로 편집 저장이 쓰는 동안 다른 항목의 Library 연산 · 썸네일 완료 반영이 기다린다. 편집 저장은 LIB-INV13 의 면역 밖이다([ADR-0212](../../Decisions/ADR-0212-편집저장의저장소잠금편입과항목반영.md)) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:withDisplayName` · `app/src/test/java/com/starpiece/docunote/data/library/LocalLibraryRepositorySaveSerializationTest.kt` |
| LIB-INV16 | **이름 변경의 본문 재기록은 복구 사이드카 계보를 이월한다.** 재기록은 편집 내용을 승계하지 않으므로, 복구 스냅샷 저장소의 내용 비승계 재기록 연산 안에서 쓴다 — 쓰기 직전 본 파일이 사이드카 기준선과 같은 세대였으면 쓰기 뒤 세대로 기준선을 옮겨, 다음 제시 판정이 그 사이드카를 계속 제시한다. 이미 계보가 끊긴 사이드카는 옮기지 않는다. 재기록 실패면 아무것도 옮기지 않고, 계보 기록의 실패는 흡수한다. 이월은 이름 변경의 취소 면역 구간 안이다(LIB-INV13)([ADR-0211](../../Decisions/ADR-0211-이름변경재기록의복구사이드카계보이월.md)) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:rename` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:rewriteMainPreservingLineage` · `app/src/test/java/com/starpiece/docunote/data/library/RenameRecoveryLineageTest.kt` |
| LIB-INV17 | **썸네일 로드 · 렌더(원자 교체 포함)가 실패한 항목은 그 실패를 기억한다** — 로드 실패에는 예외뿐 아니라 메모리 부족 같은 `Error` 도 들고, 취소만 실패로 세지 않고 전파한다(확보 밖으로 `Error` 가 새면 Library 카드의 코루틴에서 앱이 종료된다). 썸네일 확보는 기억된 항목의 본문을 다시 로드하지 않고 `null` 을 돌려준다. 기억은 그 항목의 새 생성 요청(생성 · 편집 저장 · Import · 확보) · 생성 성공 · 삭제에서 버리고, 프로세스 메모리에만 둔다(재시작하면 한 번 다시 시도한다) | `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:failed` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:ensure` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:launch` · `app/src/test/java/com/starpiece/docunote/data/library/LocalLibraryRepositoryTest.kt:LLR_ET_10_ensureThumbnail_outOfMemoryLoad_remembersFailure_loadsOnce` |
| LIB-INV18 | **복구 스냅샷 저장소는 자기 연산 전부(기록 · 제시 판정 · 읽기 · 소거 · 일괄 회수 · 내용 비승계 재기록)를 자체 잠금 하나로 직렬화하고, 그 잠금의 획득 대기 · 보유 · 해제는 IO 전환 안쪽에서 일어난다.** 직렬화가 저장 실패 기록과 계보 이월이 서로 끼어 옛 meta 로 새 meta 를 덮거나 옛 기준선 meta 를 남기는 창을 닫는다. 화면 이탈 flush 가 Main 을 막은 채 기다리는 저장 사슬이 기록을 지나므로, 잠금이 Main 을 요구하면 교착한다(LIB-INV12 와 같은 이유 — ADR-0188). 직렬화는 소비자들이 같은 인스턴스(앱 수명 단일 인스턴스)를 공유할 때만 성립하고, 재기록이 잠금을 쥔 채 실행하는 쓰기 안에서 이 저장소를 다시 부르면 교착한다 | `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:lock` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:record` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:rewriteMainPreservingLineage` · `app/src/test/java/com/starpiece/docunote/data/library/RecoverySnapshotLockMainHolderDeadlockGuardTest.kt` |
| LIB-INV19 | **썸네일 생성 작업은 넘겨받은 원본 저장소 보유를 생성이 끝나면 닫는다** — 성공 · 실패 · 취소, 그리고 이미 취소된 앱 수명 스코프 위에서 한 번도 돌지 않은 완료 모두에서. 닫기는 작업의 완료 처리기가 한다(§6.2). 요청한 쪽(생성 · 편집 저장 · Import · 확보)은 보유를 하나 더 만들어 넘기고 자기 보유는 따로 닫는다 — 생성이 쥔 보유가 세션을 연 채 두므로, 요청한 쪽이 먼저 닫아도 생성은 원본을 읽는다 | `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:launch` · `app/src/test/java/com/starpiece/docunote/data/library/LibrarySessionWiringTest.kt:saveThumbnail_holdsTheSessionUntilGenerationEnds` · `app/src/test/java/com/starpiece/docunote/data/library/LibrarySessionWiringTest.kt:thumbnailLaunch_onACancelledScope_neverRuns_butReleasesTheHold` |
| LIB-INV20 | **편집 저장은 쓰기 전에 끌어올리고, 쓴 뒤 재결선한다.** 저장소 잠금 밖에서 그 문서가 참조하지 않지만 아직 쥐어진 컨테이너 원본(Undo 스냅샷 등)을 메모리에 고정하고(본문 항목을 읽을 수 있어 잠금 밖), 본문을 쓴 뒤 저장소 잠금 안에서 세션을 방금 쓴 파일로 재결선한다 — 재결선 실패는 경고만 남긴다(쓰기는 끝났고 세션은 옛 핸들로 같은 내용을 읽는다). 이름 변경은 자기 열기만 쓰고 같은 항목을 연 다른 편집 세션은 재결선하지 않는다 — 그 세션은 다음 저장에서 옛 핸들의 원본을 옮겨 새 이름으로 쓴다([ADR-0223](../../Decisions/ADR-0223-이름변경은열린다른세션을재결선하지않는다.md) · [Storage Spec](../storage/docunote-storage-spec.md) §13.3) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:rename` · `app/src/test/java/com/starpiece/docunote/data/library/LibrarySessionWiringTest.kt:save_removedStrokeStillHeldByUndo_isPinnedBeforeTheFileIsReplaced` · `app/src/test/java/com/starpiece/docunote/data/library/LibrarySessionWiringTest.kt:rename_thenEditorSessionSave_copiesBodiesFromTheOldHandle_andKeepsTheNewName` |
| LIB-INV21 | **Import 는 ZIP 검사 게이트를 통과한 입력만 연다.** 게이트는 스테이징 파일을 로컬 헤더 순차 해석과 중앙 디렉터리 해석으로 각각 실제로 풀어 (이름 · 크기 · CRC-32) 를 세고, 두 열이 같고 중앙 디렉터리의 선언과 같아야 통과시킨다(Import 뒤의 읽기가 두 해석을 다 쓰므로 한쪽만 세면 다른 쪽을 묶지 못한다). 같은 이름 항목, 두 ZIP 구현의 판정이 갈리는 이름(NUL · `/` 시작 · `..` 요소 · UTF-8 로 풀리지 않아 대체 문자가 든 이름)은 손상으로, 앱이 메모리에 올릴 수 없는 크기(항목 하나 · 3.0 열기 즉시 적재분 · 2.x 합계 · 항목 수 · 이름 길이의 기술 상한)는 상한 초과로 거부한다 — 정상 문서를 거르는 크기 정책은 없다. 스테이징 복사는 앞부분으로 `.dnote` 여부를 먼저 보아 아니면 나머지를 읽지 않는다. reader 는 첫 항목 처리 밖에서 이 검사를 하지 않는다 — 신뢰 경계를 넘는 입력은 Import 하나다([ADR-0227](../../Decisions/ADR-0227-외부dnote입력은크기정책없이메모리에올릴수없는크기만기술상한으로거부한다.md) · [ADR-0229](../../Decisions/ADR-0229-외부dnote검사는Import게이트한곳에서두ZIP해석의대조로한다.md)) | `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/DnoteImportInspector.kt:inspect` · `app/src/main/java/com/starpiece/docunote/data/library/ImportStagingCopy.kt:copyToStaging` |
| LIB-INV22 | **Import 는 Import 끼리 줄 서고, 저장소 잠금은 등재 구간만 쥐며, 판과 무관하게 열린 문서를 다시 써서 등재한다.** 남은 스테이징 정리 · 스테이징 복사 · 검사 게이트 · 열기 · 본문 선검증은 Import 잠금 안 · 저장소 잠금 밖이다 — 느린 입력을 복사하는 동안 편집 저장 · 화면 이탈 flush 가 기다리지 않는다. 저장소 잠금 안에서 첫 로드 보장 · 취소 확인 뒤 열린 문서를 문서 저장소의 저장으로 라이브러리 파일에 현행 형식(4.1)으로 쓴다 — 2.x · 3.0 · 4.0 입력은 이때 4.1 이 되고, 원본은 스테이징 컨테이너에서 옮겨 쓰며, manifest 표시명은 항목 표시명이다. 그래서 라이브러리 파일(그리고 그 `.dnote` 내보내기)은 가져온 파일과 내용이 같고 바이트는 다를 수 있다([ADR-0228](../../Decisions/ADR-0228-Import는판과무관하게열린문서를30으로다시써서등재한다.md)) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importFromStream` |
| LIB-INV23 | **Library 화면에서 사용자가 확인한 연산은 화면 수명과 무관하게 끝까지 가고, 결과는 앱 수준 알림으로만 알린다.** 생성 · 이름 변경 · 삭제(상태 보유자)와 가져오기 · 두 내보내기(SAF 결선 컴포넌트)는 앱 수명 실행기에서 돈다 — 화면을 떠나거나 상태 보유자가 정리돼도 연산은 취소되지 않고, 알림은 연산이 끝날 때 보이는 화면 위에 뜬다. 앱 수명 스코프의 취소는 실패로 알리지 않는다. 앱 프로세스가 끝나면(최근 앱 화면에서 task 를 지우는 등) 진행 중인 연산도 결과 알림 없이 함께 끝난다 — 막지 않는 한계다. 라이브러리 파일은 원자 쓰기라 반쯤 쓴 채 남지 않고(§4), 남은 Import 스테이징 파일은 다음 Import 가 지운다(LIB-INV22). 내보내기 대상(사용자가 고른 외부 위치)은 실패 처분(LIB-INV24)이 돌지 못해 빈 채 또는 일부만 쓰인 채 남을 수 있다(§11.6, [ADR-0241](../../Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md)) | `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:LibraryViewModel` · `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:SafDocumentTransfers` · `app/src/test/java/com/starpiece/docunote/application/library/LibraryViewModelTest.kt` |
| LIB-INV24 | **내보내기가 실패하면 호출자가 대상 문서를 처분한다.** 두 내보내기 연산은 대상을 지우거나 되돌리지 않는다(§8.1 · §8.2). 호출자인 SAF 결선 컴포넌트는 출력을 연 뒤 실패면 대상 문서를 지우고(잘라 내기 모드로 열어 이미 비었다), 출력을 열지 못했으면 크기가 정확히 0 일 때만 지운다. 지우지 못했거나 남았는지 모르면 실패 알림이 그 사실을 알린다([ADR-0244](../../Decisions/ADR-0244-내보내기실패시내용이비워진대상문서는지운다.md)) | `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:exportLibraryItem` · `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:discardTarget` · `app/src/test/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfersTest.kt` |

### 3.1 항목 수정 시각의 갱신 사건 [계약]

항목 수정 시각(`modifiedAt`)은 **편집 저장이 성공(`SAVED`)으로 확정된 때 · 문서 생성 · Import · 이름 변경**에서 갱신하고, 썸네일 재생성 완료에서는 바꾸지 않는다. 저장이 실패하거나 취소되거나 `TARGET_ABSENT` 로 끝나면 갱신하지 않는다. 카드의 수정일 표기와 "최근 수정 우선" 정렬(§11.2)이 이 값을 쓰므로, 편집한 문서가 수정일과 목록 순서에 반영된다([ADR-0150](../../Decisions/ADR-0150-Library항목수정시각의갱신사건.md)).

값은 그 사건의 시각이고 `createdAt` 이상으로 올린다(편집 저장 · 이름 변경 — 시계가 생성 시각보다 뒤로 가도 항목 제약을 지킨다). 편집 저장의 갱신은 본문 쓰기와 같은 저장소 잠금 구간에서 하고 인덱스 저장 뒤에 목록을 공개한다(LIB-INV15). 필드별 생산자 전체는 §5.5 가 적는다. 인덱스 재구성 · orphan 흡수가 manifest 시각을 쓰는 경로는 이 규칙이 정하지 않는다 — 다만 writer 는 본문을 쓸 때마다 manifest 수정 시각을 그 쓰기 시각으로 기록하고 생성 · 이름 변경 · 편집 저장이 모두 본문을 쓰므로, 평시 항목 수정 시각과 manifest 수정 시각은 같은 사건(마지막 본문 쓰기)을 가리킨다 — Import 도 열린 문서를 다시 써서 등재하므로 같다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:createDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:rename` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importFromStream` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:commitThumbnail`

---

## 4. 저장소 레이아웃 [계약]

| 위치 | 내용 | 코드 대응 |
|---|---|---|
| `filesDir/library/` | 라이브러리 디렉터리 — 처음 접근할 때 만든다 | `app/src/main/java/com/starpiece/docunote/data/file/LocalFileManager.kt:getDefaultDirectory` |
| `filesDir/library/{id}.dnote` | 본문 파일 | `app/src/main/java/com/starpiece/docunote/data/file/LocalFileManager.kt:generateLibraryFileName` |
| `filesDir/library/library_index.json` | 인덱스 파일(§5.1). 경로는 인덱스 저장소가 주입받은 라이브러리 디렉터리(본문 `.dnote` 스캔과 같은 경로)에서 파생한다 | `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:indexPath` |
| `filesDir/library/library_index.json.corrupted-{epochMillis}` | 손상 인덱스 백업 — 최신 1개만 남긴다(§5.2) | `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:backupCorruptedIndex` |
| `filesDir/library/{id}.dnote.savefail` | 저장 실패 마커(§9.1) | `app/src/main/java/com/starpiece/docunote/data/library/MarkerFileSaveFailureStore.kt:MARKER_SUFFIX` |
| `filesDir/library/recovery/{id}.dnote.recovery` · `{id}.dnote.recovery-meta` | 복구 사이드카 payload · meta(§9.2) — 백업 · 기기 전송 제외(§9.4) | `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:RECOVERY_DIR_NAME` |
| `filesDir/library/{id}.dnote.viewport` | 뷰포트 앵커 사이드카(§15.2) — 백업 · 기기 전송 포함 | `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:ANCHOR_SUFFIX` |
| `filesDir/library/{id}.dnote.pageflow` | 페이지 배열 축 사이드카(§16.2) — 백업 · 기기 전송 포함 | `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:PAGE_FLOW_SUFFIX` |
| `cacheDir/library/thumbnails/{id}.webp` | 썸네일 디스크 캐시 | `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:thumbnailDir` |
| `cacheDir/library/thumbnails/{id}.webp.tmp` | 썸네일 원자 교체 전 스테이징 | `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:thumbnailTmpFileFor` |
| `cacheDir/library/thumbnails/.render-contract` | 썸네일 렌더 규약 버전 마커(§6.5) | `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:THUMBNAIL_RENDER_CONTRACT_MARKER` |
| `cacheDir/dnote-import/import-*.dnote` | Import 스테이징 파일(§7.1) — 연산이 끝나면 지운다. 프로세스가 도중에 죽어 남은 파일은 다음 Import 가 시작할 때 Import 잠금 안에서 지운다(LIB-INV22) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importTmpDir` |

본문 · 인덱스 · 마커 · 복구 사이드카 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 쓰기는 모두 원자 쓰기(임시 파일에 쓰고 목적지로 교체)를 거친다 — 원자 쓰기의 스테이징 위치 · 절차와 내구성 보장은 [Storage Spec](../storage/docunote-storage-spec.md) §6 이 규정한다([ADR-0047](../../Decisions/ADR-0047-writeAtomic전역fsync내구성계약.md)). 썸네일 캐시와 Import 스테이징은 캐시 디렉터리의 파생 · 임시 데이터이며, 썸네일은 사라져도 다시 만든다(§6.4).

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:thumbnailFileFor` · `app/src/main/res/xml/data_extraction_rules.xml`

---

## 5. 인덱스 영속과 자가 복구 [계약]

코드 대응(대표 앵커 — 인덱스 저장소 · 로드 경로): `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:LibraryIndexStore` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:performLoadAndReconcile`

### 5.1 인덱스 파일 [계약]

인덱스 파일은 JSON 객체 하나다 — 스키마 버전(현재 1), 항목 배열(§2.4 모델을 그대로 직렬화), 인덱스 자체의 갱신 시각(ISO-8601 UTC 문자열, 진단용 — 항목 시각과 무관). 인덱스용 JSON 설정은 미지 키 무시 · 기본값 인코딩 · 들여쓰기 출력이다. 저장은 스키마 버전을 현재 값으로, 인덱스 갱신 시각을 저장 시각으로 채워 원자 쓰기로 기록한다. 인덱스 파일에 대한 잠금은 없다 — 호출자인 저장소 구현이 자기 잠금으로 직렬화한다(§10.1).

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexFile.kt:LibraryIndexFile` · `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexFile.kt:CURRENT_SCHEMA_VERSION` · `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:save` · `app/src/main/java/com/starpiece/docunote/di/DataModule.kt`

### 5.2 로드와 손상 처리 [계약]

| 인덱스 파일 상태 | 로드 결과 | 부수 처리 |
|---|---|---|
| 없음 | 없음 → 스캔 재구성(§5.3) | — |
| 읽기 I/O 실패 | 없음 → 스캔 재구성 | 백업하지 않는다 |
| JSON 해석 실패 · 항목 제약 위반 | 없음 → 스캔 재구성 | 손상 백업 |
| 스키마 버전이 현재 값보다 큼 | 없음 → 스캔 재구성 | 손상 백업 |
| 정상 | 인덱스 | — |

손상 백업은 기존 백업(`library_index.json.corrupted-*`)을 먼저 모두 지운 뒤 현재 파일을 `library_index.json.corrupted-{epochMillis}` 로 이름을 바꾼다 — 백업은 최신 1개만 남는다. 이름 바꾸기가 실패하면 로그만 남기고, 그 회차에는 이전 백업도 남지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:load` · `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:backupCorruptedIndex` · `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:deleteExistingCorruptedBackups`

### 5.3 스캔 재구성과 manifest 부분 파싱 [계약]

스캔 재구성은 라이브러리 디렉터리의 `.dnote` 파일(LIB-INV10)마다 manifest 를 부분 파싱해 항목을 만들고, 파싱에 실패한 파일(ZIP 오류 · JSON 오류 · 제약 위반 · I/O 실패)은 건너뛴다. 결과가 빈 목록일 수도 있다.

manifest 부분 파싱은 ZIP 항목을 앞에서부터 차례로 읽어 manifest 항목을 만나면 그것을 해석한다. writer 는 manifest 를 마지막 항목으로 쓰므로([.dnote 형식 Spec](../dnote/dnote-format-spec.md) §3.1) 이 파싱은 앞선 media · 본문 항목을 모두 읽어 넘긴 뒤에 manifest 에 닿는다. manifest 항목이 없으면 손상으로 본다.

manifest 에서 만드는 항목:

| 필드 | 값 |
|---|---|
| `id` | 파일 이름(확장자 제외) |
| `displayName` | manifest 표시명 — 비었거나 공백뿐이면 id |
| `sourceUri` | 파일 절대 경로 |
| `createdAt` · `modifiedAt` | manifest 의 생성 · 수정 시각(ISO-8601 → epoch ms, 해석할 수 없으면 파일 수정 시각). 수정 시각은 생성 시각 이상으로 올린다 |
| `fileSize` | 파일 길이 |

manifest 해석용 JSON 설정은 미지 키를 무시한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:rebuildFromScan` · `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:parseManifestFromDnote` · `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:readManifest` · `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt:buildLibraryItem`

### 5.4 로드 경로와 reconcile [계약]

로드는 저장소 인스턴스(앱 수명 단일 인스턴스)당 한 번이며, 두 진입점 중 먼저 저장소 잠금을 잡는 쪽이 수행한다 — 저장소를 만들 때 앱 수명 스코프에서 시작하는 초기 로드 작업, 또는 그보다 먼저 잠금을 잡은 변경 연산(생성 · 삭제 · 이름 변경 · Import · 두 내보내기의 항목 조회). `get` · `saveDocument` · `ensureThumbnail` 은 로드를 직접 하지 않고, 로드가 끝나지 않았으면 초기 로드 작업을 기다린다. 목록 흐름은 로드 전까지 빈 목록이다.

로드 순서(잠금 안):

1. 썸네일 렌더 규약 버전 확인(§6.5)
2. 인덱스 로드 — 없으면 스캔 재구성
3. reconcile
4. 목록을 reconcile 결과로 방출
5. 인덱스가 스캔 재구성에서 왔거나 reconcile 이 무엇이든 바꿨으면 인덱스 저장(실패 흡수) — 재구성 결과가 빈 목록이어도 저장한다
6. 생존 항목이 1개 이상이면 생존 항목 밖 복구 사이드카 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카를 각자 독립으로 일괄 회수(§9.4)

reconcile:

- **Missing** — 인덱스 항목 중 본문 파일 이름(항목 id 에서 파생한 `{id}.dnote` — 저장된 경로를 보지 않는다)이 라이브러리 디렉터리의 `.dnote` 목록에 없는 항목을 제거하고, 제거한 항목마다 실패 산출물 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카를 지운다(LIB-INV9 · LIB-INV11 · LIB-INV14).
- **orphan** — 라이브러리 디렉터리의 `.dnote` 중 살아남은 항목의 파생 파일 이름에 없는 파일을 manifest 부분 파싱(§5.3)으로 항목에 더한다. 파싱에 실패한 파일은 목록에 올리지 않고 파일은 그대로 둔다.
- **경로 재파생** — 살아남은 항목의 `sourceUri` 가 생성 · Import 와 같은 파생 경로(라이브러리 디렉터리의 `{id}.dnote` 절대 경로)와 다르면 그 값으로 바꾼다 — 인덱스에 저장된 절대 경로의 디렉터리 부분이 실제와 달라져도(다른 사용자 id 로의 백업 복원 등) 항목을 연다. 같으면 그대로 둔다. 시각 · 크기는 고치지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:initJob` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:ensureLoaded` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:ensureLoadedInternal` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:performLoadAndReconcile` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:reconcileWithFileSystem`

### 5.5 항목 필드의 생산자 [계약]

| 필드 | 쓰는 사건과 값 |
|---|---|
| `displayName` | 생성 — 인자 또는 기본 표시명 / Import — §7.2 / 이름 변경 — 새 이름 / 스캔 재구성 · orphan 흡수 — manifest 표시명(비면 id). 편집 저장은 쓰지 않는다 — 대신 쓰는 문서의 표시명을 이 값으로 맞춘다(LIB-INV15) |
| `createdAt` | 생성 · Import — 그 시각 / 스캔 재구성 · orphan 흡수 — manifest 생성 시각 |
| `modifiedAt` | 생성 · Import — 그 시각 / 이름 변경 · 편집 저장(`SAVED`) — 그 시각과 `createdAt` 중 큰 값 / 스캔 재구성 · orphan 흡수 — manifest 수정 시각 |
| `fileSize` | 생성 · Import · 이름 변경 · 편집 저장(`SAVED`) — 본문을 쓴 뒤 그 시점 측정값 / 스캔 재구성 · orphan 흡수 — 파일 길이 |
| `sourceUri` | 생성 · Import — 파생 경로 / 스캔 재구성 · orphan 흡수 — 파일 절대 경로 / 로드의 reconcile — 파생 경로로 재파생(§5.4) |
| `thumbnailUpdatedAt` | 썸네일 완료 — 완료 시각 |

썸네일 완료는 수정 시각 · 크기를 쓰지 않는다(LIB-INV6). 문서 writer 는 저장할 때마다 manifest 의 생성 · 수정 시각을 둘 다 그 쓰기 시각으로 기록하므로, 스캔 재구성 · orphan 흡수로 만든 항목의 수정 시각은 그 파일의 마지막 본문 쓰기 시각이다 — 평시 항목 수정 시각도 본문을 쓰는 사건(생성 · 이름 변경 · 편집 저장)의 시각이라 같은 사건을 가리킨다. 생성 시각은 다르다 — 재구성된 항목의 생성 시각은 마지막 쓰기 시각이 된다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:rename` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:commitThumbnail` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:reconcileWithFileSystem` · `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/DnoteDocumentSerializer.kt:serialize`

---

## 6. 썸네일 수명 [계약]

썸네일 픽셀(대상 페이지 · 래스터 DPI · 표면 치수 · 표면 맞춤 · 부호화 형식)은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §6.3 · §12.3 이 정한다. 본 절은 언제 만들고, 어떻게 한 항목의 생성을 한 줄로 세우며, 언제 버리는지를 정한다. 썸네일 수명은 저장소 구현이 생성자에서 만드는 협력 부품(썸네일 수명 부품)이 소유하고, 저장소는 확보 · 관측 연산을 그 부품에 위임하며 생성 완료의 항목 반영만 자기 잠금 안에서 한다 — 부품은 저장소 잠금을 모른다.

코드 대응(대표 앵커 — 수명 부품 · 생성 등록 · 확보): `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:LibraryThumbnailLifecycle` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:launch` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:ensureThumbnail` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:commitThumbnail`

### 6.1 생성 트리거 [계약]

| 트리거 | 생성에 쓰는 문서 | 기다림 |
|---|---|---|
| 생성 | 방금 쓴 빈 문서 (빈 본문 저장소) | 기다리지 않는다 |
| 편집 저장(`SAVED`) | 저장한 문서 (편집 세션 저장소의 보유 하나 더) | 기다리지 않는다 |
| Import | §7.1 의 4 에서 단발 연산으로 연 문서 (그 열기 저장소의 보유 하나 더 — 스테이징 파일을 지운 뒤에도 열린 핸들로 읽는다) | 기다리지 않는다 |
| 썸네일 확보(디스크 파일이 없을 때) | 본문 파일을 단발 연산으로 연 문서 (그 열기 저장소의 보유 하나 더) | 확보 연산이 생성 완료를 기다린다 |

생성 작업은 문서와 그 원본 저장소의 보유를 함께 받는다 — 원본 키는 그 키를 만든 저장소에서만 찾을 수 있으므로 둘은 한 쌍이다([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §12.4). 생성 작업은 받은 보유를 생성이 끝나면(성공 · 실패 · 취소 — 이미 취소된 스코프 위에서 한 번도 돌지 않은 완료 포함) 닫는다(LIB-INV19). 요청한 쪽은 자기 보유를 따로 닫는다 — 생성이 쥔 보유가 세션을 연 채 둔다.

이름 변경은 썸네일을 다시 만들지 않는다. 생성은 모두 앱 수명 스코프에서 돈다 — 요청한 화면 · 연산이 끝나도 계속된다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:createDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importFromStream` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:ensureThumbnail`

### 6.2 항목별 단일 흐름 [계약]

항목 id 별로 진행 중(또는 대기 중) 생성 작업 하나를 등록부에 둔다. 같은 항목에 새 생성을 요청하면 새 작업이 등록부의 앞 작업을 대체하되, 앞 작업의 완료를 기다린 뒤에 자기 생성을 시작한다 — 앞 작업을 취소하지 않고 순서대로 끝까지 돌며, 마지막 작업이 가장 최근 문서를 그린다. 작업은 끝나면 등록부에서 자기 자신일 때만 빠진다.

작업은 지연 시작으로 만들어 등록부 갱신 안에서는 교체만 하고, 완료 처리기 등록과 시작은 등록부 갱신 밖에서 이 순서로 한다 — 이미 취소된 스코프 위에서 완료 처리기가 그 자리에서 실행되며 등록부를 재귀 갱신하는 것을 막는다. 받은 원본 저장소 보유를 닫는 것도 그 완료 처리기다(생성 블록의 `finally` 가 아니다 — 블록이 한 번도 돌지 않은 완료에서도 닫혀야 한다).

**잠금 규칙**: 생성 작업은 항목 반영(저장소의 완료 반영 — §6.3 ④)에서 저장소 잠금을 잡는다. 따라서 등록된 작업의 완료를 기다리는(join) 코드는 저장소 잠금 밖에서만 부른다. 작업을 시작만 하고 기다리지 않는 호출(생성 · 편집 저장 · Import)은 잠금 안에서 해도 된다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:jobs` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:launch`

### 6.3 생성 1건의 절차 [계약]

1. 썸네일 생성기가 문서(와 그 원본 조회)를 스테이징 파일(`{id}.webp.tmp`)에 쓴다. 실패(`false`)면 그 항목의 실패를 기억하고(LIB-INV17) 스테이징 파일을 지우고 끝 — 항목 · 디스크 파일 무변경.
2. 스테이징 파일을 최종 파일(`{id}.webp`)로 원자 교체한다. 교체가 I/O 오류로 실패하면 흡수하고 실패를 기억하고 스테이징 파일을 지운 뒤 끝 — 생성 작업은 예외 처리기가 없는 앱 수명 스코프에서 돌기 때문에, 여기서 예외가 새면 앱이 종료된다.
3. 교체에 성공했으므로 그 항목의 실패 기억을 버린다. 메모리 캐시는 건드리지 않는다 — 4 의 완료 시각 갱신이 캐시 키를 바꾼다(§6.6).
4. 저장소의 완료 반영 — 저장소 잠금 안에서 항목이 있으면 완료 시각(현재 시각)을 갱신하고 인덱스를 저장한다(실패 흡수). 항목 수정 시각 · 크기는 건드리지 않는다(LIB-INV6). 항목이 사라졌으면(생성 도중 삭제) 수명 부품이 잠금 밖에서 최종 파일을 지운다 — 삭제된 항목은 UUID 라 다시 생기지 않고, 그 id 의 새 생성 요청도 생기지 않는다(편집 저장은 `TARGET_ABSENT`, 확보는 항목 조회 `null`).

썸네일 생성기 구현은 호출마다 렌더 스택 조립 함수의 격리 조립(`assembleIsolated` — 편집 화면 · PDF 와 같은 조립, 새 이미지 비트맵 캐시)으로 스택을 얻는다 — 스택은 받은 문서를 먼저 자기 엔진으로 재-layout 하고 그 산출만 렌더하며([ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md)), 측정 PaintPool 과 래스터 PaintPool 을 역할별로 따로 둔다 — 측정 풀은 조립 함수가 만들고, 래스터 풀은 텍스트 렌더러가 렌더 시점 매체 문맥의 dpi 로 만든다([ADR-0123](../../Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) · [ADR-0255](../../Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md)). 첫 페이지 합성은 화면과 같은 페이지 렌더러를 쓴다. 생성기는 모든 실패를 `false` 로 돌려준다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:generate` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:commitThumbnail` · `app/src/main/java/com/starpiece/docunote/presentation/library/thumbnail/CanvasThumbnailGenerator.kt:generate` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/assembly/RenderStackAssembler.kt:assembleIsolated`

### 6.4 썸네일 확보 [계약]

`ensureThumbnail(itemId)` — 저장소는 첫 로드를 기다린 뒤 썸네일 수명 부품에 위임한다:

1. 그 항목의 생성 작업이 진행 중이면 끝날 때까지 기다린다.
2. 최종 파일이 있으면 그 절대 경로를 돌려준다 — 렌더 없음. 최종 파일은 원자 교체로만 생기고 구세대 파일은 렌더 규약 폐기(§6.5)가 이미 지웠으므로, 파일이 있으면 완결된 현세대 썸네일이다.
3. 없으면 그 항목의 실패가 기억돼 있으면 `null`(로드하지 않는다 — LIB-INV17). 아니면 항목을 찾고(없으면 `null`) 본문을 단발 연산으로 연다(실패하면 — 메모리 부족 같은 `Error` 포함 — 실패를 기억하고 `null`, 취소는 전파). 연 쪽의 보유는 아래 5 의 기다림이 끝나거나(취소 포함) 생성 없이 돌아갈 때 닫는다 — 생성에는 보유를 하나 더 넘기므로 기다림이 취소돼도 생성은 원본을 읽는다.
4. 로드 사이에 다른 요청이 생성을 끝냈을 수 있으므로 1 · 2 를 한 번 더 한다.
5. 그래도 없으면 등록부를 거쳐 생성을 시작하고 완료를 기다린 뒤, 파일이 있으면 경로, 없으면 `null`.

두 요청이 동시에 "없음" 으로 판정하면 렌더가 두 번 순서대로 일어날 수 있다 — 두 렌더 모두 항목별 단일 흐름 안이다. 로드나 렌더가 실패한 문서는 실패를 기억하므로 Library 그리드가 카드를 버렸다 다시 합성해도 본문 로드를 반복하지 않는다. 기억은 그 항목의 새 생성 요청(생성 · 편집 저장 · Import 의 생성 시작, 확보의 생성 시작) · 생성 성공 · 삭제에서 버리고, 프로세스가 다시 시작하면 한 번 다시 시도한다. 그래서 일시적 렌더 실패 뒤에는 다음 편집 저장이나 재시작까지 그 카드가 자리표시로 남는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:ensureThumbnail` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:ensure` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:failed`

### 6.5 무효화와 렌더 규약 버전 [계약]

| 사건 | 디스크 파일 | 메모리 캐시 | 항목 |
|---|---|---|---|
| 재생성 완료 | 원자 교체 | 무접촉 — 새 완료 시각이 새 키라 옛 비트맵은 조회되지 않는다 | 완료 시각 갱신 — 카드가 이 값 변화로 재조회한다(§11.3) |
| 항목 삭제 | 삭제(실패는 흡수) · 실패 기억 해제 | 무접촉 — 조회되지 않은 채 LRU 용량 안에서 밀려난다 | 제거 |
| 렌더 규약 버전 불일치 | 썸네일 디렉터리 전체 삭제 | 무접촉 — 판정이 프로세스의 첫 로드에서 일어나 그때 비어 있다 | 무변경 — 다음 확보가 다시 만든다 |

**렌더 규약 버전**은 같은 문서를 그려도 썸네일 픽셀이 달라지는 변경이 생길 때마다 올리는 정수 상수다 — [Renderer Spec](../renderer/docunote-renderer-spec.md) §6.3 · §12.3 이 정하는 썸네일 매체 정책 · 호출 알고리즘의 변경이 여기에 든다. 올리지 않으면 디스크에 남은 구세대 썸네일이 확보의 빠른 경로(§6.4 2)에 걸려 계속 쓰인다.

판정: 썸네일 디렉터리의 마커 파일 내용이 현재 버전과 같으면 아무것도 하지 않는다. 마커가 없거나(첫 실행 · 마커 도입 전 세대) 다르면 디렉터리를 통째로 지우고, 디렉터리를 다시 만든 뒤 마커에 현재 버전을 쓴다. 어느 단계의 실패든 흡수한다(취소는 전파) — 마커가 기록되지 않으므로 다음 로드에서 같은 판정으로 다시 시도한다. 이 판정은 로드 경로의 첫 단계라(§5.4) 목록의 첫 방출과 모든 생성 시작보다 먼저 끝난다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:purgeStaleIfNeeded` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:THUMBNAIL_RENDER_CONTRACT_VERSION` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:discard` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:delete`

### 6.6 메모리 캐시 [계약]

썸네일 메모리 캐시는 Library 화면의 것이다 — 카드가 디스크 썸네일 파일을 다시 디코드하지 않게 한다. 저장소 · 썸네일 수명 부품은 이 캐시를 알지 않는다(presentation · application 이 data 구체를 import 하지 않는 레이어 경계와 같은 방향).

- **소유 · 수명**: 앱 수명 single 하나(Koin). Library 카드가 조회하고 넣는다(§11.3).
- **키**: (항목 id, 썸네일 완료 시각). 썸네일이 다시 만들어지면 저장소가 완료 시각을 바꾸므로(§6.3 4) 옛 비트맵은 새 키로 조회되지 않는다 — 카드가 항목의 완료 시각 변화로 재조회하면 새 비트맵을 디코드한다.
- **무효화 없음**: 캐시를 비우는 경로가 없다. 재생성 · 삭제로 조회되지 않게 된 비트맵은 개수 기준 LRU(기본 32 항목, 스레드 안전) 용량 안에서 밀려날 때까지 남는다. 렌더 규약 폐기(§6.5)는 프로세스의 첫 로드에서 일어나고 카드는 첫 로드가 끝난 뒤에 그려지므로(§11.2) 그때 캐시는 비어 있다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/ThumbnailBitmapCache.kt:ThumbnailBitmapCache` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/ThumbnailBitmapCache.kt:DEFAULT_MAX_ENTRIES` · `app/src/main/java/com/starpiece/docunote/di/PresentationModule.kt`

---

## 7. Import 게이트 [계약]

외부 `.dnote` 의 수용 / 거부 판정 권위는 [Overview](../../Overview.md) §5.2 의 import 판정 권위 행이다. 문서 선택기의 MIME 목록과 외부 열기의 intent 필터는 안내이지 판정이 아니다([ADR-0040](../../Decisions/ADR-0040-Import필터하이브리드정책.md)). 본 절은 그 판정을 구현하는 게이트의 순서 · 예외 · 파일 무접촉을 규정한다.

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importFromStream`

### 7.1 순서 [계약]

Import 끼리는 Import 잠금 하나로 줄 선다(LIB-INV22). 저장소 잠금은 6 ~ 9 만 쥔다.

1. 남은 스테이징 정리 — `cacheDir/dnote-import/import-*.dnote` 를 지운다(그 시점에 진행 중인 다른 Import 가 없다. 앞선 Import 의 썸네일 생성이 쥔 열린 핸들은 파일이 지워져도 읽는다)
2. **스테이징 복사** — 새 스테이징 파일에 입력 스트림을 복사한다(IO). 앞 38 바이트(로컬 헤더 고정부 + 첫 항목 이름)로 ZIP 서명과 첫 이름이 `mimetype` 인지 먼저 보고 아니면 나머지를 읽지 않고 거부한다. 버퍼마다 취소를 관측하고, 쓰기 쪽 실패는 공간 부족 · 입출력 예외로 분류한다(입력 읽기 실패는 그대로)
3. **ZIP 검사 게이트** — 첫 항목 이름 · mimetype 내용(판정에 필요한 만큼만 읽는다), 두 ZIP 해석의 대조, 선언 크기 정직성, 같은 이름 · 판정이 갈리는 이름, 기술 상한(LIB-INV21 · [Storage Spec](../storage/docunote-storage-spec.md) §9)
4. **열기** — 스테이징 파일을 문서 저장소로 단발 연산으로 연다. manifest 유효성 · 판(2.x · 3.0) · 구조 · 관계 불변식을 여기서 검사한다. 연 문서는 9 의 썸네일 생성에 다시 쓴다(열기는 한 번 — 생성에는 보유를 하나 더 넘긴다). 연 쪽의 보유는 9 까지 끝나거나 그 사이 실패하면 닫는다
5. **본문 선검증** — 문서의 전 원본을 읽어 manifest 체크섬과 대조한다(3.0 은 열기가 본문 항목을 읽지 않으므로 이 읽기가 본문 항목 손상을 잡는다 — 읽은 원본은 남지 않는다). 실패는 원인대로 손상 · 공간 부족 · 입출력 예외로 바꾼다
6. [저장소 잠금] 첫 로드 보장 — 이 Import 가 첫 로드를 맡으면 로드가 인덱스 파일을 쓸 수 있다(§5.4 의 5). 앞 단계의 거부는 이 쓰기와 무관하다. 이어 취소를 확인한다
7. 새 UUID 발급(LIB-INV1) · 표시명 결정(§7.2) · **등재 쓰기** — 열린 문서를 표시명을 실어 문서 저장소의 저장으로 `filesDir/library/{id}.dnote` 에 현행 형식으로 쓴다(원자 쓰기). 판과 무관하다 — 2.x · 3.x · 4.0 은 이때 4.1 이 된다. 원본은 스테이징 컨테이너에서 옮겨 쓴다
8. 항목 발급(생성 · 수정 시각 = 지금, 크기 측정) → 목록 추가 → 인덱스 저장(실패 흡수)
9. 썸네일 생성 시작(저장소 잠금 안 — 시작만)
10. 스테이징 파일 삭제 — 성공 · 실패 모든 경로

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importFromStream` · `app/src/main/java/com/starpiece/docunote/data/library/ImportStagingCopy.kt:copyToStaging` · `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/DnoteImportInspector.kt:inspect` · `app/src/main/java/com/starpiece/docunote/data/library/ImportBodyFailure.kt:importBodyFailure` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importTmpDir`

### 7.2 표시명과 식별 [계약]

- 표시명 인자가 있으면 그대로 쓴다(검증하지 않는다). 없으면 열린 문서의 metadata 표시명(manifest 표시명의 원본)을 쓴다. 그것도 비었거나 공백뿐이면 기본 표시명 정책(§2.1 `DefaultFileNameGenerator` — 기존 표시명과 겹치지 않는 `새 문서` · `새 문서 (n)`)이 고른 이름을 쓴다. 스테이징 파일 이름은 표시명이 되지 않는다(스캔 재구성 · orphan 흡수의 "비면 id" 규칙은 Import 에 적용하지 않는다).
- id 는 언제나 새 UUID 이고, 생성 · 수정 시각은 Import 시각이다 — 파일 안의 manifest 시각은 쓰지 않는다.
- 등재 파일은 열린 문서를 다시 쓴 것이다 — manifest 표시명은 항목 표시명이고 manifest 시각은 그 쓰기 시각이다. 문서 id 는 파일 안의 것을 그대로 둔다(같은 파일을 두 번 가져오면 두 항목의 본문 파일은 같은 문서 id 를 갖는다). 가져온 파일과 내용은 같고 바이트는 다를 수 있다 — manifest 에 없는 항목처럼 앱이 쓰지 않는 바이트는 등재 파일에 들어가지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importFromStream` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:nextDefaultDisplayName`

### 7.3 예외와 파일 무접촉 [계약]

| 단계 | 실패 | 전파되는 예외 |
|---|---|---|
| 2 스테이징 | 앞부분이 `.dnote` 가 아님 · 4 바이트 미만 | `InvalidDnoteFormatException` |
| 2 스테이징 | 입력 읽기 실패 | 표준 입출력 예외 |
| 2 스테이징 | 스테이징 쓰기 실패 | 공간 부족이면 `InsufficientStorageException`, 그 밖은 문서 `IOException` |
| 3 검사 게이트 | 첫 항목 · mimetype 내용 위반 | `InvalidDnoteFormatException` |
| 3 검사 게이트 | ZIP 손상 · 두 해석의 불일치 · 선언 크기 · CRC 불일치 · 같은 이름 · 판정이 갈리는 이름 | `CorruptedContainerException` |
| 3 검사 게이트 | 기술 상한 초과 | `InputTooLargeException` |
| 4 열기 | 로드 실패 | 문서 저장소의 로드 예외 그대로 — 현행 로드는 manifest 누락 · 형식 버전 비호환 · 역직렬화 실패 · 문서 검증 위반을 `DeserializationException` 으로 감싸 원인 사슬에 담고, 파일 없음 · I/O 실패는 문서 예외로 던진다 |
| 5 본문 선검증 | 본문 항목 손상(체크섬 불일치 · 압축 해제 실패 · 누락) | `CorruptedContainerException` |
| 5 본문 선검증 | 본문 읽기의 공간 부족 · 입출력 실패 | `InsufficientStorageException` · 문서 `IOException` |
| 7 등재 쓰기 | 저장 실패 | 문서 저장소의 저장 예외 — `SerializationException` · `IOException` · `InsufficientStorageException`(원자 쓰기의 분류, [Storage Spec](../storage/docunote-storage-spec.md) INV-ST10) |

2 ~ 5 의 거부는 모두 7 보다 앞서므로 거부된 입력은 라이브러리 디렉터리에 Import 의 파일을 남기지 않는다(LIB-INV3 — 첫 로드가 쓴 인덱스 파일은 Import 의 쓰기가 아니다). 7 의 실패는 원자 쓰기 계약대로 목적지를 만들지 않는다. 어느 실패든 목록 · 인덱스는 그대로이고 스테이징 파일은 지워진다. 예외를 사용자 문면으로 분류하는 것은 호출자다([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §8).

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importFromStream` · `app/src/main/java/com/starpiece/docunote/domain/exception/DnoteException.kt:InvalidDnoteFormatException` · `app/src/main/java/com/starpiece/docunote/domain/exception/DnoteException.kt:CorruptedContainerException` · `app/src/main/java/com/starpiece/docunote/domain/exception/DnoteException.kt:InputTooLargeException` · `app/src/main/java/com/starpiece/docunote/domain/exception/DocumentException.kt:DeserializationException` · `app/src/main/java/com/starpiece/docunote/data/repository/LocalDocumentRepository.kt:openForOperation`

---

## 8. Export 위임 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:exportToStream` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:exportToPdfStream`

### 8.1 .dnote 내보내기 [계약]

저장소 잠금 안에서 첫 로드를 보장하고 항목을 찾은 뒤(없으면 `false`), 잠금 밖 IO 에서 본문 파일 바이트를 출력 스트림으로 복사하고 flush 한다. 항목 · 인덱스는 바뀌지 않는다.

**원자성은 없다.** 출력 대상은 호출자가 문서 선택기로 받은 문서 — 선택기가 새로 만든 문서이거나, 사용자가 저장 화면에서 기존 파일을 골라 "바꾸기" 한 그 기존 문서 — 이며, 복사 도중 실패하거나 취소되면 그 대상에 0 바이트 또는 일부만 쓰인 파일이 남는다 — 이 연산은 실패 뒤 대상을 지우거나 되돌리지 않는다. 호출자(SAF 결선 컴포넌트)는 대상을 잘라 내기 모드로 열므로, 기존 문서가 대상이면 실패 시 그 문서의 이전 내용은 이미 비워져 있다(이전 내보내기본을 잃는다). 그래서 호출자가 실패한 대상을 처분한다 — 출력을 연 뒤 실패면 대상 문서를 지우고, 지우지 못했거나 남았는지 모르면 실패 알림에 그 사실을 붙인다([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §8 · [ADR-0244](../../Decisions/ADR-0244-내보내기실패시내용이비워진대상문서는지운다.md)). 실패는 `false`, 취소는 취소로 전파한다(§2.3). 출력 스트림을 닫는 것은 호출자다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:exportToStream`

### 8.2 PDF 내보내기 [계약]

항목 조회는 .dnote 내보내기와 같다. 잠금 밖에서 **저장된 본문 파일**을 단발 연산으로 열고, 문서 · 그 본문 저장소 · 출력 스트림을 PDF 출력 포트에 넘긴 뒤 연 문서를 닫는다 — 포트가 페이지마다 그 페이지 원본만 읽는다. 같은 항목의 편집 저장이 그 사이 파일을 교체해도 내보내기는 연 파일의 핸들로 교체 전 내용을 읽는다([Storage Spec](../storage/docunote-storage-spec.md) INV-ST14). 포트 결과가 실패이거나 로드 · 출력 중 예외가 나면 `false` 다(예외 비전파) — 취소는 실패 값으로 바꾸지 않고 전파한다. PDF 생성 — 격리 렌더 스택 · 페이지 박스 · 생성 시퀀스 · 취소 · 자원 해제 — 은 [Export Spec](../export/docunote-export-spec.md) §3 · §4 · §5 가 규정한다. 출력 스트림을 닫는 것과 실패한 대상의 처분은 §8.1 과 같이 호출자다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:exportToPdfStream` · `app/src/main/java/com/starpiece/docunote/domain/export/PdfExporter.kt:export`

---

## 9. 저장 실패 산출물 저장소 [계약]

저장 실패 마커와 복구 사이드카 두 저장소의 구현 계약 — 파일 배치 · wire · 커밋 순서 · 제시 판정 · 손상 처분 — 을 규정한다. 두 저장소를 언제 기록 · 조회 · 소거하는지(소비 계약)와 처분 지점 전체는 [Editor Spec](../editor/docunote-editor-spec.md) §21 이 규정한다. 두 기록은 서로 독립이다 — 한쪽의 실패가 다른 쪽의 성패를 좌우하지 않는다.

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/data/library/MarkerFileSaveFailureStore.kt:MarkerFileSaveFailureStore` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:SidecarRecoverySnapshotStore`

### 9.1 저장 실패 마커 [계약]

- 위치 `filesDir/library/{id}.dnote.savefail` — 본문과 같은 디렉터리지만 이름이 `.dnote` 로 끝나지 않아 스캔되지 않는다(LIB-INV10).
- wire 는 실패 시각(epoch ms) · 실패 분류 이름(`kind`) · 진단 코드(`diagnostic`)와 구 판독기 호환 키 `reason` 의 JSON 이다. 문서 본문은 어떤 형태로도 담지 않는다.
- 원인의 정본은 `kind` · `diagnostic` 이다. 읽기는 `kind` 가 없거나 모르는 이름이면 분류를 "알 수 없음" 으로 한다(§12 실패 분류). `reason` 은 분류 이름을 쓰기만 하고 읽지 않는다 — 분류 도입 전 빌드의 판독기가 이 키를 기본값 없이 요구하기 때문이며, 분류 도입 전에 기록된 마커의 `reason`(개발자용 예외 메시지 — 절대 경로가 섞일 수 있다)은 어떤 표면에도 다시 나오지 않는다([ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md))
- 기록은 원자 쓰기이며 실패하면 던진다. 해소는 파일이 있으면 지우고, 삭제 실패는 로그만 남긴다. 조회는 파일이 없으면 `null`, 읽기 · 해석의 어떤 실패도 `null` 로 줄인다(취소는 전파).
- 조회는 기록을 지우지 않는다. 기록은 저장 성공 · 문서 삭제 · Missing 제거 때만 해소된다 — 이름 변경은 마커를 건드리지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/MarkerFileSaveFailureStore.kt:record` · `app/src/main/java/com/starpiece/docunote/data/library/MarkerFileSaveFailureStore.kt:get` · `app/src/main/java/com/starpiece/docunote/data/library/MarkerFileSaveFailureStore.kt:SaveFailureMarkerPayload`

### 9.2 복구 사이드카 [계약]

- 위치 `filesDir/library/recovery/` — 항목당 최대 두 파일: payload `{id}.dnote.recovery`(media 를 포함한 완전한 `.dnote` 컨테이너 사본)와 meta `{id}.dnote.recovery-meta`(JSON — 실패 시각 · 실패 분류 이름 · 진단 코드 · 기록 시점 본 파일 수정 시각, 그리고 구 판독기 호환 키 `reason` — 마커와 같은 규칙: 분류 이름을 쓰기만 하고 읽지 않으며, 분류가 없거나 모르면 "알 수 없음". 분류 도입 전에 기록된 meta 도 손상으로 보지 않고 제시한다). 둘 다 이름이 `.dnote` 로 끝나지 않고 하위 디렉터리에 있어 스캔되지 않는다.
- **기록 4단계**: ① 본 파일의 현재 수정 시각을 기준선으로 잡는다(본 파일이 없으면 0) ② 기존 meta 를 먼저 지운다 ③ payload 를 원자 쓰기로 기록한다 ④ meta 를 원자 쓰기로 기록한다. meta 가 있다는 것이 쌍이 유효하다는 커밋 지점이다 — 어느 단계에서 중단돼도 상태는 "meta 없음 = 불완전 쌍" 으로 줄어들고 다음 제시 판정이 그 쌍을 지운다. 항목당 최신 한 세대만 남는다.
- **잠금**: 기록 · 제시 판정 · 읽기 · 소거 · 일괄 회수 · 내용 비승계 재기록(§9.3)은 저장소의 자체 잠금 하나로 직렬화되고, 잠금은 IO 전환 안쪽에서 연다(LIB-INV18). 기록과 계보 이월이 서로의 단계 사이에 끼지 않는다.
- 사이드카에 담기는 문서는 도메인 검증을 통과했다는 보장이 없다. 읽기는 복구 전용 검증 생략 읽기로만 한다([.dnote 형식 Spec](../dnote/dnote-format-spec.md) §9.3 · [ADR-0044](../../Decisions/ADR-0044-복구전용검증우회read표면격리.md)). 읽기는 payload 를 단발 연산으로 열어 전 원본을 읽어 본문 항목까지 검증한 뒤(3.0 열기는 본문 항목을 읽지 않는다) 편집 세션으로 다시 열어 원본을 올리지 않은 채 돌려준다 — 무엇을 메모리에 둘지는 받는 쪽(편집 세션의 원본 상주 관리자 — [Editor Spec](../editor/docunote-editor-spec.md) §33)이 정한다. 어느 단계든 실패하면 두 파일을 지운 뒤 `null`(취소는 전파 — 연 payload 는 닫는다).
- 기록은 받은 원본 출처로 쓴다 — 메모리에 없는 원본은 그 세션의 열린 컨테이너에서 옮긴다. 그래서 항목 파일이 지워졌거나 자기 payload 가 교체된 뒤에도 열린 핸들로 기록할 수 있다([Storage Spec](../storage/docunote-storage-spec.md) INV-ST14).
- 소거는 두 파일을 지운다(실패는 로그만). 일괄 회수는 사이드카 디렉터리의 파일 이름에서 id 를 되살려, 생존 항목 집합 밖의 쌍을 지운다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:record` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:readDocument` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:purgeOrphans` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:RecoverySnapshotWirePayload`

### 9.3 세대 대조와 제시 판정 [계약]

제시 판정(`findProposable`)은 다음 순서로 가르고, 제시하지 않는 경우는 모두 그 사이드카의 두 파일을 지운 뒤 `null` 을 돌려준다.

1. 본 파일이 없음 → 제시 안 함. 수정 시각 비교보다 먼저 판정한다 — 기록 당시에도 본 파일이 없던 기준선 0 과 우연히 같아지는 오판을 막는다.
2. meta 또는 payload 가 없음(불완전 쌍) → 제시 안 함.
3. meta 를 읽거나 해석할 수 없음 → 제시 안 함(취소는 전파).
4. 본 파일의 현재 수정 시각 = 기준선 → 제시(실패 시각 · 원인).
5. 다름 → 제시 안 함(계보 단절).

판정 산식은 저장소 안에 봉인되고 호출자는 결과만 받는다([ADR-0045](../../Decisions/ADR-0045-복구실행의편집세션주입의미론.md)). 본 파일의 수정 시각을 바꾸는 쓰기는 계보 단절로 판정된다 — 이후의 성공 저장(내용이 승계된다), 시계 역행 · 백업 복원이다. 5 의 소거는 디버그 로그(`lineage broken, culling`)를 남긴다.

**내용 비승계 재기록과 계보 이월** — 본 파일을 편집 내용과 무관하게 다시 쓰는 경로(이름 변경 — LIB-INV16)는 `rewriteMainPreservingLineage(itemId, write)` 로 쓴다. 같은 잠금 구간에서:

1. 쓰기 직전 본 파일 · meta · payload 가 모두 있고 meta 를 해석할 수 있으며 기준선 = 본 파일의 현재 수정 시각이면(4 의 제시 조건) 이월 대상으로 잡는다. 해석할 수 없는 meta 는 이월하지 않는다(다음 판정이 3 으로 지운다).
2. 넘겨받은 쓰기를 정확히 한 번 실행한다 — 예외 · 취소는 그대로 전파하고 아무것도 옮기지 않는다.
3. 이월 대상이 있었으면 meta 의 기준선만 쓰기 뒤 본 파일 수정 시각으로 바꿔 원자 쓰기로 기록한다(실패 시각 · 원인은 그대로, 디버그 로그 `lineage carried`). 이 기록의 실패는 흡수한다 — 옮기지 못한 사이드카는 다음 판정이 5 로 지운다.

그래서 복구 사이드카가 남은 문서의 이름을 Library 에서 바꿔도 다음 Editor 진입이 그 사이드카를 제시한다. 이미 계보가 끊긴 사이드카(이름 변경 전에 기준선이 어긋난 것)는 옮기지 않는다. 복구본을 채택한 뒤 첫 저장은 편집 저장이 쓰는 문서의 표시명을 항목 표시명으로 맞추므로(LIB-INV15) manifest 표시명이 이름 변경 전 값으로 돌아가지 않는다([ADR-0211](../../Decisions/ADR-0211-이름변경재기록의복구사이드카계보이월.md) — [ADR-0045](../../Decisions/ADR-0045-복구실행의편집세션주입의미론.md) 결정 3 의 보충).

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:findProposable` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:rewriteMainPreservingLineage` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:rename`

### 9.4 Library 쪽 정리 훅과 백업 제외 [계약]

| 훅 | 동작 |
|---|---|
| 항목 삭제 · Missing 제거 | 마커 해소 → 사이드카 소거 → 뷰포트 앵커 사이드카 소거(§15) → 페이지 배열 축 사이드카 소거(§16)를 취소 불가 문맥에서 차례로 수행한다. 각 소거의 실패는 따로 흡수하고(취소 예외는 다시 던진다), 한 소거의 실패가 나머지를 막지 않는다 |
| 로드 말미 일괄 회수 | 생존 항목 id 집합 밖의 복구 사이드카 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카를 차례로 회수한다 — 세 회수는 따로 흡수해 한 회수의 실패가 다른 회수를 막지 않는다. 생존 항목이 0개면 셋 다 건너뛴다 — 인덱스 로드가 일시적 이상으로 빈 결과를 줬을 때 살아 있는 항목의 사이드카까지 지우는 사고를 막기 위함이며, 그 대가로 라이브러리가 실제로 빈 동안에는 남은 사이드카가 회수되지 않는다. 실패는 흡수하고 다음 로드에서 다시 시도한다 |

처분 지점 전체(저장 성공 · 복구 폐기 · 제시 판정 · 손상 읽기 포함)는 [Editor Spec](../editor/docunote-editor-spec.md) §21.5 다.

**백업 제외**: 사이드카 디렉터리(`library/recovery`)는 클라우드 백업과 기기 전송 양쪽에서 제외된다 — 사이드카 디렉터리 이름 상수와 데이터 추출 규칙의 제외 경로는 함께 바뀌어야 한다([ADR-0049](../../Decisions/ADR-0049-복구사이드카전용디렉토리와백업제외.md)). 라이브러리 디렉터리의 나머지(본문 · 인덱스 · 마커 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카)는 백업 대상이다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:clearItemSidecars` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:performLoadAndReconcile` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:RECOVERY_DIR_NAME` · `app/src/main/res/xml/data_extraction_rules.xml`

---

## 10. 동시성과 스레딩 [계약]

단일 사용자를 가정한다. 저장소 구현은 잠금(코루틴 Mutex) 하나로 항목 목록 · 인덱스 · 로드를 직렬화한다.

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:mutex` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:withRepositoryLock`

### 10.1 저장소 잠금의 범위 [계약]

| 연산 | 잠금 안 | 잠금 밖 |
|---|---|---|
| 로드(§5.4) | 전 과정 | — |
| `createDocument` · `delete` · `rename` | 전 과정 — 본문 쓰기 · 본문 파일 삭제 포함 | 썸네일 생성(시작만 잠금 안) |
| `importFromStream` | 첫 로드 보장 · 등재 쓰기(열린 문서 다시 쓰기) · 항목 발급 · 목록 · 인덱스 저장 · 썸네일 생성 시작(LIB-INV22) | 남은 스테이징 정리 · 스테이징 복사 · 검사 게이트 · 열기 · 본문 선검증(Import 잠금 안 — 편집 저장 · flush 는 이 잠금을 기다리지 않는다) · 썸네일 생성 |
| `saveDocument` | 항목 조회 · 본문 쓰기 · 재결선 · 인덱스 저장 · 목록 공개 · 썸네일 생성 시작(LIB-INV15) | 첫 로드 대기 · 끌어올림(본문 항목을 읽을 수 있어 잠금 진입 전) · 썸네일 생성 |
| `exportToStream` · `exportToPdfStream` | 첫 로드 보장 · 항목 조회 | 바이트 복사 · 단발 세션 열기 · 페이지별 원본 읽기 · PDF 출력 |
| 썸네일 생성 1건 | 완료 반영(완료 시각 갱신 · 인덱스 저장 · 항목 존재 확인) | 렌더 · 부호화 · 원자 교체 · 삭제된 항목의 최종 파일 정리 |
| `get` · `awaitLoaded` · `ensureThumbnail` · `observeAll` | — (첫 로드 대기만 — `observeAll` 은 대기도 없다) | 전부 |

등록된 썸네일 작업을 기다리는 코드는 잠금 밖에서만 부른다(§6.2).

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:commitThumbnail` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:generate`

### 10.2 편집 저장의 본문 쓰기와 호출자 직렬화 [계약]

편집 저장의 본문 쓰기는 저장소 잠금 안이다(LIB-INV15) — 편집 저장과 Library 변경 연산(생성 · 삭제 · 이름 변경 · Import)은 저장소 잠금 하나로 전 항목 직렬화된다. 그래서 같은 항목에서 삭제가 편집 저장의 조회와 본문 쓰기 사이에 끼어 삭제한 본문 파일을 다시 만들거나, 이름 변경이 구 본문을 읽고 편집 저장의 본문을 덮는 창이 없다. 대가로 편집 저장이 본문을 쓰는 동안 다른 항목의 Library 연산 · 썸네일 완료 반영 · 내보내기의 항목 조회가 기다린다 — 동시에 열린 문서는 하나다([ADR-0212](../../Decisions/ADR-0212-편집저장의저장소잠금편입과항목반영.md)). 같은 항목의 편집 저장끼리는 호출자인 자동 저장 컨트롤러가 자기 저장 잠금으로 직렬화한다([Editor Spec](../editor/docunote-editor-spec.md) §12.1). 저장 실패 기록과 이름 변경의 계보 이월은 저장소 잠금이 아니라 복구 스냅샷 저장소의 자체 잠금이 직렬화한다(LIB-INV18).

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveController.kt:saveOnce` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:lock`

### 10.3 디스패처 [계약]

| 작업 | 실행 위치 |
|---|---|
| 초기 로드 작업 | 앱 수명 스코프(SupervisorJob · IO 디스패처) |
| 인덱스 로드 · 스캔 재구성 · manifest 부분 파싱 · 렌더 규약 판정 · 마커 · 복구 사이드카 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 입출력 | IO 로 전환 |
| 인덱스 · 본문 · 마커 · 복구 사이드카 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 쓰기 | 원자 쓰기가 IO 로 전환 |
| 뷰포트 앵커 보유자 · 페이지 배열 축 보유자의 영속 시도 | 앱 수명 스코프에서 돈다(§15.3 · §16.3) |
| Import 스테이징 정리 · 생성 · 복사 · 검사 게이트, .dnote 내보내기 복사 | IO 로 전환 |
| 썸네일 생성 작업(원자 교체 포함) | 앱 수명 스코프에서 썸네일 디스패처(기본 Default)로 돈다. 생성기 구현도 Default 로 전환한다. 그 안의 완료 반영은 저장소 잠금 구간이라 잠금 디스패처에서 돈다(아래 행) |
| 썸네일 확보의 파일 존재 확인 | 확보를 부른 코루틴이 썸네일 디스패처로 전환한다 |
| 저장소 잠금 구간(획득 대기 · 본문 · 해제) | 잠금 디스패처(기본 IO)로 전환 — 호출자 디스패처와 무관하다(LIB-INV12) |
| 복구 스냅샷 저장소 잠금 구간(획득 대기 · 본문 · 해제) | IO 로 전환한 안쪽에서 연다 — 호출자 디스패처와 무관하다(LIB-INV18). 내용 비승계 재기록이 실행하는 호출자의 쓰기도 이 구간 안이다 |
| 본문 파일 크기 측정 · 삭제 시 썸네일 파일 삭제 · reconcile 의 디렉터리 열거 | 잠금 안이라 잠금 디스패처에서 돈다 — 호출자 문맥(Library 화면 상태 보유자의 앱 수명 실행기 등)과 무관하다(첫 로드를 그 연산이 맡으면 reconcile 도 잠금 디스패처에서 돈다) |

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:initJob` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:thumbnailDispatcher` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:withRepositoryLock` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:lockDispatcher` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:safeLength` · `app/src/main/java/com/starpiece/docunote/presentation/library/thumbnail/CanvasThumbnailGenerator.kt:CanvasThumbnailGenerator` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:read` · `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:record` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:read` · `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt:record` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:lock`

### 10.4 취소의 처분 [계약]

| 처분 | 지점 |
|---|---|
| 전파된다 | 변경 연산의 첫 영속 쓰기 전 단계(잠금 대기 · 이름 변경의 본문 로드 · Import 의 스테이징 · 검사 게이트 · 열기 · 본문 선검증), 편집 저장(본문 쓰기 · 인덱스 저장 어디서 관측돼도 목록을 바꾸지 않고 전파 — LIB-INV15), 두 내보내기, 썸네일 확보의 본문 로드, 인덱스 저장 · 렌더 규약 판정 · 사이드카 일괄 회수 · 실패 산출물 소거의 개별 흡수(흡수하는 것은 취소 외 실패뿐이다) |
| 면역이다 | 변경 연산(생성 · 이름 변경 · 삭제 · Import)의 첫 영속 쓰기부터 인덱스 저장까지(LIB-INV13 — 끝까지 반영한 뒤 전파, 이름 변경의 계보 이월 포함), 삭제 · Missing 제거의 실패 산출물 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 정리 — 취소 불가 문맥에서 완주한다 |
| 닿지 않는다 | 썸네일 생성 — 앱 수명 스코프에서 돌고 렌더 · 부호화에는 정지점이 없다. 확보를 요청한 쪽이 취소되면 기다림만 끊기고 생성은 끝까지 간다 |

문서 저장소는 로드 · 쓰기 도중 관측한 취소를 문서 예외로 바꾸지 않으므로([Storage Spec](../storage/docunote-storage-spec.md) INV-ST11), 위 처분은 취소가 문서 저장소 안에서 관측돼도 같다 — 썸네일 확보는 본문 로드 중 취소를 생성 실패(`null`)로 보지 않고 전파한다. 면역 구간에 들어선 변경 연산은 호출 코루틴이 취소되면 결과를 반영한 채 취소를 돌려준다. Library 화면의 사용자 연산은 앱 수명 실행기에서 부르므로 화면을 떠나도 호출 코루틴이 취소되지 않고, 반영된 결과를 실패로 알리지 않는다(§11.6).

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:createDocument` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:rename` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:delete` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importFromStream` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:clearItemSidecars` · `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:ensureThumbnail` · `app/src/test/java/com/starpiece/docunote/data/library/LocalLibraryRepositoryCancellationTest.kt`

---

## 11. Library 화면 [계약]

Library destination 의 행동 계약이다. 화면이 라우트에 붙는 자리와 이동 규칙은 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §5, 크기 표기 · 저장 제안 파일명 · Import 실패 문면의 규칙은 같은 문서 §8 이 규정한다([ADR-0148](../../Decisions/ADR-0148-UI조립Spec단일2부구성과화면행동계약의기능Spec귀속.md)).

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreenContent` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:LibraryViewModel`

### 11.1 구성 [계약]

- **상태 보유자** — `LibraryViewModel`. Library 라우트의 백 스택 항목이 소유하고(시작 destination 이라 Editor 로 이동해도 남는다) 목록 상태 · 생성 진행 중 · 생성 완료 사건 · 두 내보내기 대기 칸을 든다. 생성 · 이름 변경 · 삭제를 시작하는 것도 이것이다(§11.4 · §11.6). 화면은 상태를 그리고 사용자 입력을 상태 보유자 · SAF 결선 컴포넌트에 넘긴다.

- 상단 앱 바 — 제목 "라이브러리", 동작은 가져오기 아이콘(설명 "가져오기")과 그 오른쪽 맨 끝의 더보기 버튼(설명 "더보기") 둘. 더보기 메뉴의 항목은 "오픈소스 라이선스" 하나이고, 항목을 누르면 메뉴를 닫고 동작한다(§11.4).
- 우하단 새 문서 버튼(설명 "새 문서").
- 본문 — 첫 로드 중이면 가운데 진행 표시, 목록이 비면 빈 상태, 아니면 적응형 격자(최소 칸 폭 160 dp, 바깥 여백 12 dp, 칸 사이 12 dp, 항목 id 가 칸의 안정 키).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreenContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryAppBar.kt:LibraryAppBar` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:LibraryViewModel`

### 11.2 목록 · 정렬 · 빈 상태 [계약]

- 상태 보유자는 만들어질 때 한 번 첫 로드를 기다린 뒤(`awaitLoaded`) 목록 흐름을 구독해 목록 상태(`LibraryUiState`)를 만든다 — 첫 로드가 끝나기 전에는 `Loading`, 뒤로는 정렬된 목록의 `Ready` 다. 화면은 그 상태를 수명주기 인지 방식으로 수집한다.
- 정렬은 **항목 수정 시각 내림차순**("최근 수정 우선")이며, 같은 값끼리는 목록 순서를 유지한다. 상태 보유자가 목록이 바뀔 때만 다시 정렬한다. 항목 수정 시각은 편집 저장 · 생성 · Import · 이름 변경에서 올라가므로(§3.1) 편집한 문서와 이름을 바꾼 문서가 맨 앞으로 온다. 그리드는 항목 id 를 키로 스크롤 위치를 유지하므로, 아래쪽으로 스크롤해 있던 사용자는 Editor 에서 돌아온 직후 맨 앞으로 간 카드를 바로 보지 못할 수 있다.
- 빈 상태는 아이콘 · "문서가 없습니다" · "새 문서를 만들어 시작하세요" 이며 별도 버튼은 없다(새 문서 버튼은 늘 보인다).
- 빈 상태는 첫 로드가 끝나고 목록이 빌 때만 보인다 — 로드 중에는 진행 표시다(목록 흐름은 첫 로드 전에도 빈 목록이라, 그것만 보면 둘을 구분하지 못한다).

코드 대응: `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:uiState` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryUiState.kt:LibraryUiState` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreenContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryEmptyState.kt:LibraryEmptyState`

### 11.3 카드 [계약]

- 5:7 비율 카드. 위는 썸네일 영역(남는 높이 전부, 배경은 흰 용지와 구분되는 면 색 `surfaceContainerHighest` — 비트맵이 있으면 비율을 유지해 맞춰 그리고, 없으면 빈 영역. 썸네일은 페이지 밖이 투명이고 페이지 테두리가 없으므로([Renderer Spec](../renderer/docunote-renderer-spec.md) §6.3 · §27) 이 배경이 흰 페이지의 모양을 드러낸다), 아래는 두 줄 — 표시명(한 줄, 넘치면 말줄임) + 더보기 버튼(48 dp) / 크기 + 수정일.
- 크기는 `formatFileSize`([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §8), 수정일은 항목 수정 시각을 `yyyy-MM-dd`(기기 기본 지역 · 시간대)로 쓴다.
- 카드 탭 → 그 항목의 Editor 로 이동한다. 이동은 이동 가드를 지나고([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §5.3), 새 문서를 만드는 중에는 카드 탭을 받지 않는다 — 생성 중 카드로 이동하면 생성 완료 이동이 그 위에 또 쌓인다.
- 더보기 메뉴: 이름 변경 · 내보내기 · PDF로 내보내기 · 구분선 · 삭제(오류 색). 항목을 누르면 메뉴를 닫고 동작한다(§11.4).
- **썸네일 확보**: 항목 id 와 썸네일 완료 시각을 키로 하는 생산 상태다. 키가 바뀔 때마다 ① 메모리 캐시를 (항목 id, 썸네일 완료 시각)으로 조회해 있으면 그것을 보인다 ② 없으면 먼저 보이던 비트맵을 걷어낸 뒤 `ensureThumbnail` 로 경로를 받아 IO 에서 디코드하고, 성공하면 같은 키로 메모리 캐시에 넣고 보인다(§6.6) ③ 경로가 없거나 디코드가 실패하면 빈 영역으로 둔다. 카드는 디스크 경로 · 문서 로드 · 생성기를 직접 다루지 않는다. 카드 자신은 실패를 기억하지 않으므로 다시 합성될 때(스크롤로 다시 들어올 때 등) 확보를 다시 요청하고, 저장소가 실패를 기억한 항목이면 본문을 다시 로드하지 않은 `null` 을 받아 빈 영역으로 둔다(§6.4 · LIB-INV17).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryItemCard.kt:LibraryItemCard` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryItemCard.kt:formatModifiedAt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/ThumbnailBitmapCache.kt:ThumbnailBitmapCache`

### 11.4 액션 결선 [계약]

| 표면 | 계기 | 시작하는 쪽 → 저장소 연산 | 성공 알림 | 실패 알림 |
|---|---|---|---|---|
| 앱 바 더보기 "오픈소스 라이선스" | 탭(이동 가드 — [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §5.3) | 연산 없음 — 오픈소스 라이선스 화면으로 이동한다([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §5.4). 생성 진행 중이면 받지 않는다 — 생성 완료 이동이 그 화면 위에 Editor 를 쌓지 않게 | 없음 | 없음 |
| 새 문서 버튼 | 탭(이동 가드 — [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §5.3) | 상태 보유자 → `createDocument()` — 표시명 없음(기본 표시명). 생성 진행 중이면 받지 않는다 | 없음 — 생성이 끝나면 생성 완료 사건으로 새 항목의 Editor 로 이동한다 | "문서 생성 실패" |
| 앱 바 가져오기 | 탭 → 문서 선택기에서 파일 선택 | SAF 결선 컴포넌트 `importDocument` → 표시명 조회 · `importFromStream` | "Import 완료: {표시명}" | `importFailureMessage` 문면. 취소는 알리지 않는다 |
| 카드 메뉴 "내보내기" | 저장 위치 선택기에서 위치 확정 | SAF 결선 컴포넌트 `exportLibraryItem` → `exportToStream` | "내보내기 완료" — 이름 충돌로 번호가 붙어 저장됐으면 "같은 이름의 파일이 있어 '{실제 이름}'(으)로 저장했습니다"(긴 Toast) | "내보내기 실패" — 대상이 남았을 수 있으면 그 안내를 붙인 긴 Toast |
| 카드 메뉴 "PDF로 내보내기" | 저장 위치 선택기에서 위치 확정 | SAF 결선 컴포넌트 `exportLibraryItem` → `exportToPdfStream` | "PDF 내보내기 완료" — 이름 충돌 안내는 "내보내기" 와 같다 | "PDF 내보내기 실패" — 대상 안내는 "내보내기" 와 같다 |
| 카드 메뉴 "이름 변경" | 대화상자 확인(§11.5) | 상태 보유자 → `rename(id, 정리된 이름)` | 없음 — 카드가 새 이름으로 바뀐다 | "이름 변경 실패" |
| 카드 메뉴 "삭제" | 대화상자 확인(§11.5) | 상태 보유자 → `delete(id)` | 없음 — 카드가 사라진다 | "삭제 실패" |

알림은 모두 앱 수준 Toast 다 — 연산이 끝날 때 보이는 화면 위에 뜬다(§11.6). 문면은 결과 알림 구현이 정한다([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §8).

- **가져오기 선택기**는 열기 가능한 문서만 보이게 하는 문서 열기 선택기이고, MIME 목록은 vendor MIME · `application/octet-stream` · `application/zip` 세 가지다 — 목록은 안내이며 판정은 §7 의 게이트다([ADR-0040](../../Decisions/ADR-0040-Import필터하이브리드정책.md)). 선택을 취소하면 아무것도 하지 않는다. 고른 문서는 SAF 결선 컴포넌트에 넘긴다. 표시명은 선택기 메타데이터의 표시 이름에서 끝의 `.dnote` 를 뗀 값이고(접미 비교는 대소문자를 가린다 — `보고서.DNOTE` 는 그대로 남는다), 조회 실패 · 빈 값이면 표시명 없이 넘긴다(§7.2). 표시명 조회 · 입력 스트림 열기 · Import 는 IO 에서 하며 스트림은 결선 컴포넌트가 닫는다. 표시명은 Import 표시명 함수 `dnoteImportDisplayName` 이 구하며, 외부 열기도 같은 함수를 쓴다([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §6.3).
- **두 내보내기 선택기**는 새 문서 만들기 선택기다 — .dnote 는 일반 바이너리 MIME `application/octet-stream`(`DNOTE_GENERIC_MIME_TYPE`)에 제안 파일명 `{sanitizeForFileName(표시명)}.dnote`(확장자는 `.dnote` 파일 식별 상수), PDF 는 `application/pdf` 에 `{sanitizeForFileName(표시명)}.pdf`(PDF 형식 상수). .dnote 선택기가 형식 MIME(vendor MIME)을 요청하지 않는 것은 그 MIME 이 시스템에 등록돼 있지 않아서다 — 문서 제공자는 제안 이름의 확장자가 요청 MIME 과 맞을 때만 확장자로 보고, 같은 이름의 파일이 있으면 이름부와 확장자 사이에 `" (n)"` 을 붙인다. 형식 MIME 을 요청하면 번호가 확장자 뒤에 붙고(`새 문서.dnote (1)`) 저장 화면이 기존 `.dnote` 파일을 골라 덮어쓰지 못한다([ADR-0213](../../Decisions/ADR-0213-dnote내보내기선택기요청MIME분리와출력잘라내기모드.md)).
- **내보내기 대기 칸**: 메뉴를 누를 때 대상 항목 id 와 제안 파일명을 상태 보유자의 대기 칸(내보내기 종류별로 하나)에 두고 선택기를 연다. 선택기 결과가 오면 먼저 꺼내 비운다 — 선택을 취소해도 비워진다. 대기 칸이 있으면 결선 컴포넌트가 그 항목을 내보내고, 없으면(대기 칸 복원이 실패해 결과만 온 경우) 내보낼 항목을 모르므로 대상을 처분하고 실패를 알린다(`discardTarget`). 출력 대상은 선택기가 새로 만든 문서이거나 사용자가 저장 화면에서 골라 "바꾸기" 한 기존 문서이며, 출력 스트림은 내보내기 출력 열기 함수(`openExportOutputStream` — 잘라 내기 모드)로 연다. 출력 열기 · 연산 · 결과 이름 조회는 IO 에서 하고 스트림은 결선 컴포넌트가 닫는다. 성공하면 스트림을 닫은 뒤 결과 문서의 실제 표시 이름을 조회해 내보내기 결과 안내(`exportResultNotice` — 실제 이름이 제안 파일명에 충돌 번호가 붙은 꼴이면 충돌 안내, 아니면 완료 문면)로 알림을 정한다 — 조회하지 못하면 완료 문면이다. 실패하면 대상 문서를 처분한다(§8.1 · [ADR-0244](../../Decisions/ADR-0244-내보내기실패시내용이비워진대상문서는지운다.md)).
- 알림 문면의 Import 실패 분류는 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §8 이다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreen` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:createDocument` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:beginExport` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:takePendingExport` · `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:importDocument` · `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:exportLibraryItem` · `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:discardTarget` · `app/src/main/java/com/starpiece/docunote/presentation/saf/DnoteImportDisplayName.kt:dnoteImportDisplayName` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/OpenableOpenDocument.kt:OpenableOpenDocument` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/DnoteImportMimeTypes.kt:DNOTE_IMPORT_MIME_TYPES` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/DnoteGenericMimeType.kt:DNOTE_GENERIC_MIME_TYPE` · `app/src/main/java/com/starpiece/docunote/domain/document/format/DnoteFileType.kt:EXTENSION_WITH_DOT` · `app/src/main/java/com/starpiece/docunote/presentation/util/SafDocuments.kt:openExportOutputStream` · `app/src/main/java/com/starpiece/docunote/presentation/util/ExportResultNotice.kt:exportResultNotice` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryItemCard.kt:LibraryItemCard`

### 11.5 대화상자 [계약]

**이름 변경** — 제목 "이름 변경", 한 줄 입력(라벨 "새 이름", 초기값은 현재 표시명), 확인 "확인" · 취소 "취소".

- 입력의 앞뒤 공백을 뗀 값이 비면 오류 표시와 함께 "이름을 입력해 주세요" 를 보이고 확인을 끈다.
- 앞뒤 공백을 뗀 값이 현재 표시명(앞뒤 공백을 뗀 값)과 같아도 확인을 끈다.
- 확인은 앞뒤 공백을 뗀 값을 넘긴다. 취소 · 바깥 탭은 닫기만 한다.
- 붙여넣기는 되돌아가지 않는다 — 입력의 텍스트는 붙여넣기(하드웨어 Ctrl+V · 텍스트 메뉴) · 잘라내기 · 되돌리기 · IME 입력(한글 조합 포함)이 함께 편집하는 한 상태라, 붙여넣은 직후 IME 의 편집 명령(조합 확정 등)이 와도 붙여넣기 전 이름으로 돌아가지 않는다. 결정 근거는 [ADR-0197](../../Decisions/ADR-0197-레거시텍스트필드의상태기반예방전환과붙여넣기되울림종결.md) 가 소유한다.

**삭제 확인** — 제목 "문서 삭제", 본문 `"{표시명}" 을(를) 삭제하시겠습니까?` 와 다음 줄 "이 작업은 되돌릴 수 없습니다.", 확인 "삭제"(오류 색) · 취소 "취소". 취소 · 바깥 탭은 닫기만 한다.

두 대화상자 모두 확인하면 화면이 곧바로 대화상자를 닫고 상태 보유자가 저장소 연산을 앱 수명에서 시작한다 — 결과는 §11.4 의 알림으로만 알린다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/dialogs/RenameDialog.kt:RenameDialog` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/dialogs/DeleteConfirmDialog.kt:DeleteConfirmDialog`

### 11.6 작업 수명과 화면 상태 [계약]

- **앱 수명 완주**: 사용자가 확인한 연산(생성 · 이름 변경 · 삭제 · 가져오기 · 두 내보내기)은 앱 수명 실행기에서 끝까지 간다 — 화면을 떠나거나(Editor 로 이동 · 백그라운드) 상태 보유자가 정리돼도 결과가 같다([ADR-0241](../../Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md)). 결과 알림은 연산 블록 안에서 알림 포트로 내므로, 연산이 끝날 때 보이는 화면이 어느 것이든 그 위에 뜬다. 취소(앱 수명 스코프의 취소)는 실패로 알리지 않는다. 그래서 첫 영속 쓰기를 시작한 변경 연산이 결과를 반영하고도 실패로 알려지는 경우가 없다(LIB-INV13). 저장소 안에서 시작된 썸네일 생성도 앱 수명 스코프라 계속된다. 다만 앱 프로세스가 끝나면 진행 중인 연산도 함께 끝난다(LIB-INV23 — 라이브러리 파일은 반쯤 쓴 채 남지 않고, 내보내기 대상은 빈 채 또는 일부만 쓰인 채 남을 수 있다).
- **화면의 코루틴**: 화면은 연산 코루틴을 띄우지 않는다 — 화면이 띄우는 효과는 생성 완료 사건 수집 하나이고(목록 상태 · 생성 진행 중은 수명 인지 수집으로 그린다), 화면이 보이는 동안(STARTED 이상)만 받는다. 화면이 보이지 않을 때 끝난 생성의 이동은 다시 보일 때 받는다.
- **생성 진행 중**: 상태 보유자가 생성을 시작하면 생성 진행 중이 참이 되고, 생성이 끝나 완료 항목 id 를 생성 완료 사건으로 보낸 뒤 거짓으로 돌아간다. 참인 동안 새 생성 · 카드 탭 · 앱 바 더보기의 라이선스 진입을 받지 않는다(§11.3 · §11.4). 생성이 실패하면 사건 없이 거짓으로 돌아간다.
- **스레드**: 생성 · 이름 변경 · 삭제는 앱 수명 실행기의 문맥에서 저장소를 부르고 저장소가 잠금 구간을 IO 에서 실행한다(§10.3). 가져오기 · 내보내기의 제공자 호출과 스트림 입출력은 SAF 결선 컴포넌트가 IO 에서 한다.
- **재생성 · 프로세스 복원**: 두 내보내기 대기 칸은 상태 보유자의 저장 상태(SavedStateHandle)에 있어, 선택기가 떠 있는 동안의 Activity 재생성과 프로세스 복원을 넘어 남는다. 대화상자 대상(이름 변경 · 삭제)은 화면 상태라 재생성 때 리셋되며, 이것은 수용된 성질이다([ADR-0055](../../Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md)).
- **의존 획득**: 상태 보유자는 `koinViewModel`, SAF 결선 컴포넌트 · 썸네일 메모리 캐시 · 저장소 포트(썸네일 확보)는 `koinInject` 로 얻는다. 화면과 상태 보유자는 data 계층 구체를 참조하지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:LibraryViewModel` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:creating` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:openCreated` · `app/src/main/java/com/starpiece/docunote/application/operation/CompletingOperations.kt:CompletingOperations` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreen` · `app/src/test/java/com/starpiece/docunote/application/library/LibraryViewModelTest.kt`

---

## 12. 모듈 용어 [계약]

| 용어 | 정의 (이 컨텍스트에서의 의미) | 코드 대응 |
|---|---|---|
| 항목 | 라이브러리에 등재된 문서 하나 — 식별자 · 표시명 · 본문 파일 경로 · 시각 · 크기 · 썸네일 필드(§2.4) | `app/src/main/java/com/starpiece/docunote/domain/library/model/LibraryItem.kt:LibraryItem` |
| 라이브러리 디렉터리 | 본문 파일 · 인덱스 · 저장 실패 마커 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 · 사이드카 디렉터리를 담는 `filesDir/library`(§4) | `app/src/main/java/com/starpiece/docunote/data/file/LocalFileManager.kt:getDefaultDirectory` |
| 인덱스 | 항목 목록의 영속 파일 `library_index.json`(§5) | `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexFile.kt:LibraryIndexFile` |
| 자가 복구 | 인덱스가 없거나 손상되면 스캔으로 재구성하고, 로드마다 reconcile 로 파일시스템과 맞추는 것(§5) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:performLoadAndReconcile` |
| Missing | 인덱스에는 있으나 본문 파일이 없는 항목 — 로드에서 제거된다(§5.4) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:reconcileWithFileSystem` |
| orphan 파일 | 라이브러리 디렉터리에 있으나 인덱스에 없는 `.dnote` — 로드에서 manifest 로 흡수된다(§5.4) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:reconcileWithFileSystem` |
| 렌더 규약 버전 | 같은 문서의 썸네일 픽셀이 달라지는 변경마다 올리는 정수 — 기록된 값과 다르면 썸네일 디스크 캐시를 전량 폐기한다(§6.5) | `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:THUMBNAIL_RENDER_CONTRACT_VERSION` |
| Import 검사 게이트 | Import 가 스테이징 파일을 열기 전에 두 ZIP 해석의 대조 · 선언 크기 정직성 · 이름 · 기술 상한을 보는 단계(§7.1 의 3, LIB-INV21) | `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/DnoteImportInspector.kt:DnoteImportInspector` |
| 등재 쓰기 | Import 가 열린 문서를 라이브러리 파일에 현행 형식으로 다시 써서 항목으로 올리는 첫 영속 쓰기(§7.1 의 7, LIB-INV22) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importFromStream` |
| 항목별 단일 흐름 | 같은 항목의 썸네일 생성이 앞선 생성의 완료를 기다려 순서대로 끝까지 도는 규칙(§6.2) | `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:jobs` |
| 썸네일 수명 부품 | 저장소 구현이 생성자에서 만드는 협력 부품 — 항목별 생성 등록부 · 생성 1건 · 확보 · 실패 기억 · 렌더 규약 폐기 · 삭제 정리를 소유한다. 저장소 잠금을 모르고, 생성 완료의 항목 반영은 저장소에 맡긴다(§6) | `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:LibraryThumbnailLifecycle` |
| 실패 기억 | 썸네일 로드 · 렌더(원자 교체 포함)가 실패한 항목을 프로세스 메모리에 적어 두어 확보가 본문을 다시 로드하지 않게 하는 것(LIB-INV17 · §6.4) | `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt:failed` |
| 저장 실패 마커 | 저장 실패 사실(시각 · 실패 원인)만 담는 파일(§9.1) | `app/src/main/java/com/starpiece/docunote/data/library/MarkerFileSaveFailureStore.kt:MarkerFileSaveFailureStore` |
| 복구 사이드카 | 저장 실패 시점 편집 문서 전체 사본(payload)과 그 meta 의 쌍(§9.2) | `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:SidecarRecoverySnapshotStore` |
| 실패 분류 | 저장 실패를 사용자 문면 단위로 나눈 값 — 공간 부족 · 쓰기 실패 · 문서 구조 검증 실패 · 앱 내부 오류(직렬화 등 · 문서 예외 밖의 예외) · 대상 부재 · 알 수 없음(분류가 없거나 모르는 이름의 레코드). 저장 시도의 예외 타입으로 정해지며, 영속은 이름으로 한다 — 이름을 바꾸면 기록된 레코드가 "알 수 없음" 으로 읽힌다([ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md)) | `app/src/main/java/com/starpiece/docunote/domain/library/model/SaveFailureReason.kt:SaveFailureKind` |
| 실패 원인 | 실패 분류와 진단 코드([Storage Spec](../storage/docunote-storage-spec.md) §4.3)의 쌍 — 예외 메시지를 담지 않는다. 대상 부재는 진단 코드가 없다 | `app/src/main/java/com/starpiece/docunote/domain/library/model/SaveFailureReason.kt:SaveFailureReason` |
| 세대 대조 | 사이드카 기록 시점과 현재의 본 파일 수정 시각을 비교해 계보를 판정하는 것(§9.3) | `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:findProposable` |
| 계보 이월 | 본 파일을 편집 내용과 무관하게 다시 쓸 때(이름 변경), 쓰기 직전 제시 가능했던 사이드카의 기준선을 쓰기 뒤 본 파일 수정 시각으로 옮겨 계보를 잇는 것(LIB-INV16 · §9.3) | `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt:rewriteMainPreservingLineage` |
| 실패 산출물 | 한 항목의 저장 실패 마커와 복구 사이드카 — 삭제 · Missing 제거에서 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카와 함께 지운다(§9.4) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:clearItemSidecars` |
| Import 스테이징 파일 | Import 입력을 게이트 판정 전에 복사해 두는 캐시 파일(§7.1) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt:importTmpDir` |
| 뷰포트 앵커 | 편집 화면 중앙이 가리키던 페이지 지점 — 페이지 id · 그 페이지의 평탄 순번 · page-local EMU 점, 배율 없음. 정의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §24 이며, 본 모듈은 항목별로 영속하고 보유한다(§15) | `app/src/main/java/com/starpiece/docunote/domain/layout/ViewportAnchor.kt:ViewportAnchor` |
| 뷰포트 앵커 사이드카 | 한 항목의 마지막 뷰포트 앵커를 담는 앱 로컬 파일 `{id}.dnote.viewport` — 항목당 최대 1개, 문서 본문과 분리(§15.2) | `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:SidecarViewportAnchorStore` |
| 영속 대기 맵 | 뷰포트 앵커 보유자 · 페이지 배열 축 보유자가 각자 가진 최신값 영속 인스턴스 안에서, 영속 시도가 끝나지 않은 항목의 목표(앵커는 기록 또는 지움, 축은 기록)를 담는 메모리 맵 — 읽기가 저장소보다 먼저 본다(§15.3 · §16.3) | `app/src/main/java/com/starpiece/docunote/application/library/LatestValuePersister.kt:pending` |
| 문서별 페이지 배열 축 | 사용자가 그 문서에서 고른 페이지 배열 축(상하 또는 좌우 — 화면 문구 "페이지 넘김") — 이 문서만의 방향이다. 있으면 편집 진입이 그 축으로 열고, 없으면 앱 기본값([사용자 설정 Spec](../preferences/docunote-preferences-spec.md) §6.4)으로 연다. 축의 의미는 [Renderer Spec](../renderer/docunote-renderer-spec.md) 이 정의하며, 본 모듈은 항목별로 영속하고 보유한다(§16) | `app/src/main/java/com/starpiece/docunote/domain/library/repository/PageFlowAxisStore.kt:PageFlowAxisStore` |
| 페이지 배열 축 사이드카 | 한 항목의 문서별 페이지 배열 축을 담는 앱 로컬 파일 `{id}.dnote.pageflow` — 항목당 최대 1개, 문서 본문과 분리(§16.2) | `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:SidecarPageFlowAxisStore` |
| Library 화면 상태 보유자 | Library 라우트 백 스택 항목이 소유하는 ViewModel — 목록 상태 · 생성 진행 중 · 생성 완료 사건 · 두 내보내기 대기 칸을 들고 생성 · 이름 변경 · 삭제를 앱 수명에서 시작한다(§11.1 · §11.6) | `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:LibraryViewModel` |
| 목록 상태 | Library 화면이 그리는 목록 — 첫 로드 전 `Loading`, 뒤로 수정 시각 내림차순 목록의 `Ready`(§11.2) | `app/src/main/java/com/starpiece/docunote/application/library/LibraryUiState.kt:LibraryUiState` |
| 내보내기 대기 칸 | 내보내기 선택기를 연 항목 id 와 제안 파일 이름 — 종류별로 하나, 상태 보유자의 저장 상태에 있어 재생성 · 프로세스 복원을 넘는다(§11.4 · §11.6) | `app/src/main/java/com/starpiece/docunote/application/library/LibraryUiState.kt:PendingExport` |
| 썸네일 메모리 캐시 | Library 화면의 카드 썸네일 비트맵 LRU — 키는 (항목 id, 썸네일 완료 시각), 무효화 경로가 없다(§6.6) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/ThumbnailBitmapCache.kt:ThumbnailBitmapCache` |

---

## 13. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0150](../../Decisions/ADR-0150-Library항목수정시각의갱신사건.md) | Library 항목 수정 시각의 갱신 사건 — 저장 · 생성 · Import · 이름 변경 | 항목 수정 시각의 갱신 규칙(§3.1) — 생산자(§5.5)와 정렬 · 카드 수정일(§11.2 · §11.3), 편집 저장의 갱신(LIB-INV15) |
| [ADR-0148](../../Decisions/ADR-0148-UI조립Spec단일2부구성과화면행동계약의기능Spec귀속.md) | UI 조립 Spec 의 단일 2부 구성과 화면 행동 계약의 기능 Spec 귀속 | Library 화면의 행동 계약을 본 문서가 소유한다(§11) — 라우트 자리는 UI 조립 Spec |
| [ADR-0004](../../Decisions/ADR-0004-dnote자체포맷채택.md) | 자체 `.dnote` 포맷 채택 | 본문 파일 형식과 vendor MIME(§4 · §11.4 가져오기 선택기 목록) — 내보내기 선택기는 이 MIME 을 요청하지 않는다(ADR-0213) |
| [ADR-0006](../../Decisions/ADR-0006-SAF앱전용내부저장소.md) | SAF 기반 외부 I/O + 앱 전용 내부 저장소 | 라이브러리 실체와 인덱스의 위치, 외부 입출력의 문서 선택기 한정(§4 · §7 · §8 · §11.4) |
| [ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) | 표시 경계의 자기정합 — 매체·로드 진입점의 재-layout 채택 | 썸네일 격리 스택이 재-layout 산출만 렌더한다(§6.3) |
| [ADR-0040](../../Decisions/ADR-0040-Import필터하이브리드정책.md) | Import picker MIME 필터 하이브리드 정책 | 선택기 MIME 목록은 안내, 판정은 사후 Import 게이트(§7 · §11.4) |
| [ADR-0043](../../Decisions/ADR-0043-저장실패스냅샷보존의커버경계.md) | 저장 실패 스냅샷 보존의 커버 경계 | 저장 대상 부재를 결과 타입으로 구분하는 `TARGET_ABSENT`(§2.1 · §2.3) |
| [ADR-0044](../../Decisions/ADR-0044-복구전용검증우회read표면격리.md) | 복구 전용 검증 우회 read 표면의 신설과 단일 지점 격리 | 사이드카 읽기가 그 표면의 유일한 소비자다(§9.2) |
| [ADR-0045](../../Decisions/ADR-0045-복구실행의편집세션주입의미론.md) | 복구 실행의 편집 세션 주입 의미론 | 제시 전 세대 대조와 산식의 저장소 내부 봉인(§9.3) — 내용 비승계 재기록의 계보 이월은 ADR-0211 이 보충한다 |
| [ADR-0046](../../Decisions/ADR-0046-복구스냅샷수명정책.md) | 복구 스냅샷의 수명 정책 | 항목당 1세대 · 보존 기한 없음 · 이벤트 훅 소거(§9.2 · §9.4) |
| [ADR-0047](../../Decisions/ADR-0047-writeAtomic전역fsync내구성계약.md) | writeAtomic 전역 fsync — 저장 경로의 파일 내구성 계약 | 본문 · 인덱스 · 마커 · 복구 사이드카 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 · Import 등재 쓰기가 공유하는 원자 쓰기(§4 · §5.1 · §7.1 · §9 · §15.2 · §16.2) |
| [ADR-0048](../../Decisions/ADR-0048-사용자개시1회수동저장액션도입.md) | 사용자 개시 1회 수동 저장 액션의 도입 | 수동 저장도 편집 저장의 단일 진입을 지난다(§2.1) |
| [ADR-0049](../../Decisions/ADR-0049-복구사이드카전용디렉토리와백업제외.md) | 복구 사이드카의 전용 디렉토리 배치와 백업 제외 | 사이드카 디렉터리와 백업 · 기기 전송 제외(§4 · §9.4) |
| [ADR-0052](../../Decisions/ADR-0052-저장경로의취소면역구간.md) | 저장 경로의 취소 면역 구간 | 삭제 · Missing 의 실패 산출물 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 정리가 같은 규율로 취소에 면역이다(§9.4 · §10.4 · LIB-INV11 · LIB-INV14). 변경 연산의 영속 구간 면역은 이 원칙을 넓힌 ADR-0191 이다 |
| [ADR-0055](../../Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md) | Activity 구성 변경 처리 정책과 잔여 재생성 경로의 보장 범위 | Library 화면의 대화상자 대상 리셋의 수용(§11.6). 내보내기 대기 칸 · 내보내기 진행 중 대상 항은 대상이 사라졌다 — 대기 칸은 상태 보유자의 저장 상태로 재생성을 넘고, 진행 중인 내보내기는 앱 수명에서 끝까지 간다([ADR-0241](../../Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md)) |
| [ADR-0123](../../Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) | 레이아웃 측정 정준 DPI 72f 채택과 측정·래스터 PaintPool 역할 분리 | 썸네일 격리 스택의 측정 · 래스터 풀 분리(§6.3) |
| [ADR-0126](../../Decisions/ADR-0126-구문서의로드재레이아웃자동흡수와앱내무고지.md) | 구 문서의 로드 재-layout 자동 흡수와 앱 내 무고지 | Library 는 로드한 문서를 자동으로 다시 저장하지 않는다 — Library 가 로드한 문서로 본문을 다시 쓰는 경로는 사용자가 시작한 이름 변경뿐이다(§2.1 · §6.3). 로드의 경로 재파생 · 재구성 인덱스 저장은 인덱스만 쓴다(§5.4) |
| [ADR-0132](../../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | overlay 겹침 순서의 겹침 층 모델과 구 문서 reader 관용 정규화 | 이름 변경의 본문 재기록은 reader 관용 정규화가 적용된 문서를 쓴다. 썸네일 합성은 같은 합성 순서를 따른다(§6.3) |
| [ADR-0154](../../Decisions/ADR-0154-마지막뷰포트위치의앱로컬항목별사이드카영속과위치전용복원.md) | 마지막 뷰포트 위치의 앱 로컬 항목별 사이드카 영속과 위치 전용 복원 | 뷰포트 앵커를 `.dnote` 밖 항목별 사이드카로 영속하고(배율 없음), 삭제 · Missing 소거 · 로드 회수 · 이름 변경 유지 · 백업 포함의 수명을 따른다(LIB-INV11 · §15) |
| [ADR-0155](../../Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md) | 잔여 재생성 경로에서 뷰포트 위치를 재열기와 같은 영속 경로로 복원 | 구성 변경 재생성의 위치 복원도 같은 보유자 · 사이드카를 지난다 — 보유자의 영속 대기 맵이 쓰기 완료 전의 재생성 읽기에 최신값을 준다(§15.3) |
| [ADR-0188](../../Decisions/ADR-0188-화면이탈동기flush유지와저장사슬잠금구간의Main비의존.md) | 화면 이탈 동기 flush 유지와 저장 사슬 잠금 구간의 Main 비의존 | 저장소 잠금의 획득 대기 · 보유 · 해제를 잠금 디스패처에서 실행한다(LIB-INV12 · §10.3) — 화면 이탈 flush 가 Main 을 막고 이 잠금을 기다리는 사슬에서 Main 에서 불린 Library 연산이 보유자일 때의 교착을 닫는다. 저장 사슬에 새로 놓인 복구 스냅샷 저장소 잠금도 같은 규칙을 따른다(LIB-INV18) |
| [ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md) | 저장 · 로드 실패 문면의 표면별 진단 수준과 분류 운반 | 실패 마커 · 복구 사이드카가 실패 원인(분류 · 진단 코드)을 영속하고 구 판독기 호환 키는 분류 이름만 쓴다(§9.1 · §9.2 · §12) |
| [ADR-0190](../../Decisions/ADR-0190-원자쓰기의공간부족을실제쓰기실패로판별.md) | 원자 쓰기의 공간 부족을 실제 쓰기 실패로 판별 | Import 의 라이브러리 쓰기 실패가 원자 쓰기의 분류(문서 I/O · 저장 공간 부족)로 나간다(§7.3) |
| [ADR-0191](../../Decisions/ADR-0191-Library변경연산의영속구간취소면역.md) | Library 변경 연산의 영속 구간 취소 면역 | 생성 · 이름 변경 · 삭제 · Import 의 첫 영속 쓰기부터 인덱스 저장까지의 취소 면역과 쓰기 전 취소의 무기록(LIB-INV13 · §2.3 · §10.4) |
| [ADR-0194](../../Decisions/ADR-0194-composition범위코루틴결과의메인스레드반영규약.md) | composition 범위 코루틴 결과의 메인 스레드 반영 규약 | Library 화면 · 카드의 composition 범위 코루틴(목록 상태 수집 · 생성 완료 사건 수집 · 썸네일 확보)이 기다린 결과를 메인 스레드에서 반영한다 — 규칙의 정본은 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) UI-INV7 이고, 본 문서 §11.2 · §11.3 · §11.6 은 수집 방식과 IO 구간만 적는다. 생성 · 이름 변경 · 삭제 · Import · 내보내기는 화면 코루틴이 아니라 앱 수명 실행기에서 돈다(§11.6) |
| [ADR-0197](../../Decisions/ADR-0197-레거시텍스트필드의상태기반예방전환과붙여넣기되울림종결.md) | 레거시 텍스트 필드의 상태 기반 예방 전환과 붙여넣기 되울림 종결 | 이름 변경 대화상자 입력의 붙여넣기 비되울림(§11.5) — 입력을 상태 기반 필드로 바꿔 붙여넣기와 IME 명령이 한 상태를 편집하게 한다 |
| [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) | 페이지 배열 축(상하 · 좌우)의 선택 · 영속 · 전환 | 문서별 값을 `.dnote` · 인덱스 · 뷰포트 앵커 사이드카가 아니라 Library 가 소유하는 항목별 전용 사이드카에 두고, 앵커 사이드카와 같은 디렉터리 · 원자 쓰기 · 손상 시 값 없음(앱 기본값으로 강등) · 수명 훅을 따르는 결정(LIB-INV14 · §16) |
| [ADR-0211](../../Decisions/ADR-0211-이름변경재기록의복구사이드카계보이월.md) | 이름 변경 재기록의 복구 사이드카 계보 이월 | 이름 변경의 본문 재기록이 복구 사이드카 계보를 이월하고(LIB-INV16 · §9.3), 복구 스냅샷 저장소가 자기 연산 전부를 IO 안쪽 자체 잠금으로 직렬화하며(LIB-INV18 · §9.2), 편집 저장이 항목 표시명을 manifest 에 실어 복구 채택 뒤 표시명이 되돌아가지 않는다(LIB-INV15) |
| [ADR-0212](../../Decisions/ADR-0212-편집저장의저장소잠금편입과항목반영.md) | 편집 저장의 저장소 잠금 편입과 항목 반영 | 편집 저장이 조회 · 본문 쓰기 · 항목 반영을 저장소 잠금 한 구간에서 하고 `SAVED` 가 반영까지 뜻하며, 인덱스 저장 뒤 목록을 공개한다(LIB-INV15 · §2.3 · §10.1 · §10.2) |
| [ADR-0213](../../Decisions/ADR-0213-dnote내보내기선택기요청MIME분리와출력잘라내기모드.md) | `.dnote` 내보내기 선택기의 요청 MIME 분리와 내보내기 출력의 잘라 내기 모드 | .dnote 내보내기 선택기가 일반 바이너리 MIME 을 요청하고(§11.4), 두 내보내기가 출력 대상을 잘라 내기 모드로 열며 기존 문서를 "바꾸기" 한 대상의 실패 귀결(§8.1 · §11.4) |
| [ADR-0215](../../Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 문서 원본의 문서 값 밖 보유와 페이지 단위 컨테이너 형식 3.0 | 편집 저장 · 이름 변경 · 썸네일 · PDF 내보내기가 문서와 그 원본 저장소를 한 쌍으로 넘기고, Library 단발 연산이 원본을 남기지 않고 연 문서를 닫는 근거(§2.1 · §6.1 · §8.2) |
| [ADR-0222](../../Decisions/ADR-0222-획본문LOD의이진부호와무압축항목.md) | 획 본문 · LOD 의 이진 부호와 무압축 항목 | 이름 변경 · 복구 기록이 원본을 옛 항목 · 레코드 바이트 그대로 옮겨 쓰고(STORED 바이트 복사), Import 선검증이 본문 항목을 읽어 레코드 부호까지 검증하는 근거(§2.1 · §7.1 · §9.2) |
| [ADR-0223](../../Decisions/ADR-0223-이름변경은열린다른세션을재결선하지않는다.md) | 이름 변경은 열린 다른 세션을 재결선하지 않는다 | 이름 변경이 자기 열기만 쓰고 열린 편집 세션은 다음 저장에서 옮겨 가는 근거(LIB-INV20) |
| [ADR-0224](../../Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md) | 저장은 메모리에 있는 원본을 새로 부호화하고 메모리에 없는 원본만 옮겨 쓴다 | 이름 변경 · 복구 기록이 메모리에 없는 원본을 옛 항목에서 옮겨 쓰는 근거(§2.1 · §9.2) |
| [ADR-0221](../../Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md) | 원본 조회는 렌더 매체 문맥이 운반한다 | 썸네일 생성기가 원본 조회를 인자로 받아 썸네일 매체 문맥에 넣는 근거(§2.2) |
| [ADR-0227](../../Decisions/ADR-0227-외부dnote입력은크기정책없이메모리에올릴수없는크기만기술상한으로거부한다.md) | 외부 .dnote 입력은 크기 정책 없이 메모리에 올릴 수 없는 크기만 기술 상한으로 거부한다 | Import 검사 게이트의 기술 상한과 그 거부 문구의 근거(LIB-INV21 · §7.3) |
| [ADR-0228](../../Decisions/ADR-0228-Import는판과무관하게열린문서를30으로다시써서등재한다.md) | Import 는 판과 무관하게 열린 문서를 3.0 으로 다시 써서 등재한다 | 등재 쓰기 · 표시명 · 바이트가 다를 수 있음 · 수정 시각 규칙의 근거(LIB-INV22 · §3.1 · §7.1 · §7.2) |
| [ADR-0229](../../Decisions/ADR-0229-외부dnote검사는Import게이트한곳에서두ZIP해석의대조로한다.md) | 외부 .dnote 검사는 Import 게이트 한 곳에서 두 ZIP 해석의 대조로 한다 | 검사 게이트의 위치와 두 해석 대조 · 이름 판정의 근거(LIB-INV21 · §7.1) |
| [ADR-0238](../../Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md) | 렌더 파이프라인은 문서만 그리고 화면 표시 효과는 형제 레이어가 그린다 | §11.3 카드 썸네일 영역 배경(`surfaceContainerHighest`)과 썸네일 페이지 밖 투명의 근거 — 페이지 테두리가 빠진 썸네일에서 페이지 모양을 카드 배경이 드러낸다. 이 변경으로 썸네일 픽셀이 바뀌어 렌더 규약 버전을 올렸다(§6.5) |
| [ADR-0239](../../Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md) | 원본으로만 그리는 매체의 이미지 디코드 메모리 부족은 출력 실패다 | 썸네일 생성 중 이미지 원본 디코드가 메모리 부족이면 대체 표시를 담은 썸네일을 저장하지 않고 생성 실패로 처리하는 근거(§6 의 실패 기억 경로) |
| [ADR-0241](../../Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md) | 사용자가 확인한 문서 연산은 앱 수명에서 완주하고 결과는 앱 수준 알림으로 뜬다 | §11.4 · §11.6 Library 화면의 생성 · 이름 변경 · 삭제 · 가져오기 · 두 내보내기가 앱 수명 실행기에서 끝까지 가고 결과를 앱 수준 Toast 로 알리는 결선, 상태 보유자 도입(§11.1)의 근거 |
| [ADR-0244](../../Decisions/ADR-0244-내보내기실패시내용이비워진대상문서는지운다.md) | 내보내기 실패 시 내용이 비워진 대상 문서는 지운다 | §8.1 · §8.2 실패한 내보내기의 대상 처분이 호출자 몫이고, §11.4 의 내보내기 실패 알림이 대상 잔존 가능성을 알리는 근거 |
| [ADR-0255](../../Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md) | 렌더 경로의 dpi 는 매체 문맥 하나에서 읽고 렌더러는 dpi 를 생성 인자로 받지 않는다 | 썸네일 격리 스택이 래스터 풀을 만들지 않고 텍스트 렌더러가 썸네일 매체 문맥의 dpi 로 만드는 근거(§6.3) |
| [ADR-0262](../../Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md) | 렌더 스택 조립은 Rendering 모듈의 조립 함수 하나가 맡고 매체 차이는 이미지 비트맵 캐시 인자로만 표현한다 | 썸네일 생성기가 렌더 스택을 따로 조립하지 않고 렌더 스택 조립 함수의 격리 조립(`assembleIsolated`)으로 얻는 근거(§6.3) |
| [ADR-0272](../../Decisions/ADR-0272-로그는로깅포트와Android구현객체하나로내고비디버그빌드는info이상을낸다.md) | 로그는 로깅 포트와 Android 구현 객체 하나로 내고 비디버그 빌드는 info 이상을 낸다 | Library 저장소와 그 저장소들이 로깅 포트를 받고 썸네일 생성기가 Android 구현 객체를 직접 부르는 근거(§2.2) |

---

## 14. 관련 코드 위치 [계약]

| 목적 | 경로 |
|---|---|
| 도메인 포트 · 항목 모델 · 저장 결과 · 저장 실패 산출물 포트 · 실패 원인 · 뷰포트 앵커 포트 · 페이지 배열 축 포트 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/` · `app/src/main/java/com/starpiece/docunote/domain/library/model/LibraryItem.kt` · `app/src/main/java/com/starpiece/docunote/domain/library/model/SaveFailureReason.kt` |
| 기본 표시명 정책 | `app/src/main/java/com/starpiece/docunote/domain/library/naming/DefaultFileNameGenerator.kt` |
| 썸네일 생성기 포트 | `app/src/main/java/com/starpiece/docunote/domain/library/thumbnail/ThumbnailGenerator.kt` |
| 저장소 구현 (CRUD · 편집 저장 · 로드와 reconcile · 썸네일 완료 반영 · Import · 내보내기) | `app/src/main/java/com/starpiece/docunote/data/library/LocalLibraryRepository.kt` |
| 썸네일 수명 부품 (항목별 생성 등록부 · 생성 1건 · 확보 · 실패 기억 · 렌더 규약 폐기 · 삭제 정리) | `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/LibraryThumbnailLifecycle.kt` |
| 인덱스 저장소 · 인덱스 wire | `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexStore.kt` · `app/src/main/java/com/starpiece/docunote/data/library/index/LibraryIndexFile.kt` |
| 저장 실패 마커 · 복구 사이드카 저장소 | `app/src/main/java/com/starpiece/docunote/data/library/MarkerFileSaveFailureStore.kt` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarRecoverySnapshotStore.kt` |
| 뷰포트 앵커 포트 · 사이드카 저장소 · 앱 수명 보유자 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/ViewportAnchorStore.kt` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt` · `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt` |
| 페이지 배열 축 포트 · 사이드카 저장소 · 앱 수명 보유자 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/PageFlowAxisStore.kt` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt` · `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt` |
| 두 사이드카 저장소의 파일 연산 · 두 보유자의 최신값 영속 | `app/src/main/java/com/starpiece/docunote/data/library/ItemSidecarFiles.kt` · `app/src/main/java/com/starpiece/docunote/application/library/LatestValuePersister.kt` |
| 사이드카 백업 제외 규칙 | `app/src/main/res/xml/data_extraction_rules.xml` |
| 썸네일 생성기 구현 · 썸네일 래스터 DPI | `app/src/main/java/com/starpiece/docunote/presentation/library/thumbnail/CanvasThumbnailGenerator.kt` |
| 격리 렌더 스택 조립 (편집 화면 · PDF 공통) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/assembly/RenderStackAssembler.kt` |
| Library 화면 상태 보유자 · 목록 상태 | `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryUiState.kt` |
| Library 화면 (화면 · 카드 · 앱 바 · 빈 상태 · 문서 선택기 계약 · Import MIME 목록 · 썸네일 메모리 캐시) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/` |
| Library 화면 대화상자 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/dialogs/` |

---

## 15. 항목별 뷰포트 앵커 저장소 [계약]

문서마다 마지막으로 보던 화면 지점(뷰포트 앵커)을 앱 로컬로 영속하는 포트 · 사이드카 구현 · 앱 수명 보유자의 계약이다. 앵커 값 타입의 의미, 화면 이탈 때의 캡처 판정, 초기 배치 복원은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §24 가, 편집 진입 호스트가 앵커를 읽고 기록하는 결선은 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.1 · §9.5 가 규정한다. 앵커는 문서 편집이 아니다 — `.dnote` wire · 자동 저장 변경 판정 · 썸네일 · 항목 수정 시각과 무관하고, 편집 명령 관문과 Undo 이력을 거치지 않는다([ADR-0154](../../Decisions/ADR-0154-마지막뷰포트위치의앱로컬항목별사이드카영속과위치전용복원.md)).

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/domain/library/repository/ViewportAnchorStore.kt:ViewportAnchorStore` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:SidecarViewportAnchorStore` · `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:ViewportAnchorController`

### 15.1 포트 [계약]

| 연산 | 계약 |
|---|---|
| `read(itemId)` | 그 항목의 마지막 앵커. 부재 · 읽기 실패 · 해석 불가 · 손상은 `null`(앵커 없음) |
| `write(itemId, anchor)` | 그 항목의 앵커를 최신 1건으로 교체한다 |
| `clear(itemId)` | 그 항목의 앵커를 지운다. 멱등이다 |
| `purgeOrphans(liveItemIds)` | 생존 항목 집합 밖의 앵커를 일괄 지운다 |

예외 계약은 §2.3 이다 — 읽기는 취소 외에는 던지지 않고, 나머지 셋은 던질 수 있으며 호출자가 흡수한다. 포트는 디스크 저장소 접근만 맡는다 — 호출 순서와 최신성을 보장하지 않으며, 진행 중인 기록을 다음 읽기가 먼저 보게 하는 책임은 보유자(§15.3)에 있다. 포트의 소비자는 보유자와 Library 저장소(정리 훅 · 로드 회수 — LIB-INV11)뿐이다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/library/repository/ViewportAnchorStore.kt:read` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/ViewportAnchorStore.kt:write` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/ViewportAnchorStore.kt:clear` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/ViewportAnchorStore.kt:purgeOrphans`

### 15.2 사이드카 파일 [계약]

- 위치 `filesDir/library/{id}.dnote.viewport` — 본문과 같은 디렉터리지만 이름이 `.dnote` 로 끝나지 않아 스캔 · reconcile 에 잡히지 않는다(LIB-INV10). 항목당 파일 하나이며 세대가 없다 — 기록은 교체다.
- 내용은 네 필드의 JSON — 페이지 id 문자열 · 평탄 순번 정수 · page-local 점의 x · y(EMU 정수)다. 배율 필드는 없다. JSON 설정은 저장 실패 마커와 같은 것을 쓴다([Foundation Spec](../foundation/docunote-foundation-spec.md) §2.3 `saveFailureJson`).
- 기록은 원자 쓰기이며([Storage Spec](../storage/docunote-storage-spec.md) §6.2) 실패하면 던진다.
- 읽기는 파일이 없으면 `null` 이고, 읽기 · 해석의 어떤 실패도 `null` 로 줄인다(취소는 전파). 순번이 음수인 기록은 앵커 값 타입의 불변식(순번 0 이상)을 어겨 해석 실패로 떨어진다. 읽기는 손상 파일을 지우지 않는다 — 앵커 없이 진입한 그 세션의 화면 이탈 캡처가 기록이나 지움으로 판정되면 그때 파일이 대체된다([Renderer Spec](../renderer/docunote-renderer-spec.md) §24).
- 지움은 파일이 있으면 지우고, 삭제 실패는 로그만 남긴다. 일괄 회수는 라이브러리 디렉터리의 파일 이름에서 접미사를 벗겨 id 를 되살리고 생존 집합 밖의 파일을 지운다(삭제 실패는 로그만). 본문 파일 · 저장 실패 마커는 접미사가 달라 건드리지 않는다.
- 경로 · 읽기 골격(부재 · 실패 축약 · 취소 전파) · 원자 쓰기 · 지움 · 일괄 회수의 파일 연산은 항목별 사이드카 파일 구성요소 하나가 소유하고, 뷰포트 앵커 사이드카 저장소와 페이지 배열 축 사이드카 저장소(§16.2)가 접미사를 넘겨 함께 쓴다. 각 저장소는 접미사 값과 내용 JSON 의 해석 · 부호화(해석 결과에 딸린 경고 — §16.2 의 모르는 축 문자열 — 포함)만 갖는다.
- 이름 변경은 항목 id 와 본문 경로를 바꾸지 않으므로 사이드카를 건드리지 않는다. 생성 · Import · 외부 열기는 새 id 라 앵커가 없다 — 내보냈다가 다시 가져온 사본은 처음부터 열린다.
- **백업 포함** — 데이터 추출 규칙의 제외 경로는 복구 사이드카 디렉터리뿐이어서(§9.4), 뷰포트 앵커 사이드카는 본문 · 인덱스와 함께 클라우드 백업 · 기기 전송 대상이다. 항목 id 가 보존되므로 복원한 기기에서도 마지막 위치가 그대로 맞는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/ItemSidecarFiles.kt:ItemSidecarFiles` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:ANCHOR_SUFFIX` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:ViewportAnchorWirePayload` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:write` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:read` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:clear` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt:purgeOrphans` · `app/src/main/java/com/starpiece/docunote/di/DataModule.kt:dataModule` · `app/src/main/res/xml/data_extraction_rules.xml` · `app/src/test/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStoreTest.kt` · `app/src/test/java/com/starpiece/docunote/data/library/ItemSidecarFilesTest.kt`

### 15.3 앱 수명 보유자 [계약]

뷰포트 앵커 보유자는 앱 수명 single 이다([Foundation Spec](../foundation/docunote-foundation-spec.md) §4.1). 편집 진입 호스트가 문서 로드 경로에서 읽고, 콘텐츠 캔버스가 화면 이탈 때 올린 캡처 판정 결과로 기록한다. 아래의 영속 대기 맵 · 잠금 · 맵에서 빼기 · 예외 흡수는 최신값 영속 구성요소가 소유하며, 페이지 배열 축 보유자(§16.3)도 같은 구성요소를 쓴다 — 보유자는 목표 상태(기록 또는 지움)와 그것을 저장소에 반영하는 동작만 정한다.

- **기록** `record(itemId, anchor)` — 앵커가 있으면 기록, 없으면(`null`) 지움이 그 항목의 목표다. 호출 즉시(코루틴 디스패치 전) 목표를 영속 대기 맵에 적고 돌아온다. 영속은 앱 수명 스코프에 띄운 시도가 하며, 시도는 그 보유자가 가진 최신값 영속 구성요소 하나의 잠금 안에서 **그 시점에 맵이 가진 그 항목의 최신 목표**를 읽어 저장소에 반영한다 — 기록이면 쓰기, 지움이면 지움, 맵에 없으면 앞선 시도가 이미 반영했으므로 아무것도 하지 않는다. 그래서 같은 항목의 기록이 겹쳐도 시도가 끝나는 순서와 무관하게 마지막에 적힌 목표가 저장소에 남는다.
- **맵에서 빼기** — 시도가 끝나면(성공이든 흡수된 실패든) 그 시도가 읽어 반영한 목표가 아직 맵의 최신값일 때만 그 항목을 맵에서 뺀다(비교 후 제거). 그 사이 새 기록이 목표를 바꿨으면 남겨 두고, 뒤이은 시도가 반영한 뒤 뺀다. 그래서 맵은 영속 시도가 끝나지 않은 항목만 담고, 크기는 진행 중인 기록 수를 넘지 않는다 — 거쳐 간 문서 수에 비례해 늘지 않는다([Foundation Spec](../foundation/docunote-foundation-spec.md) §4.2).
- **읽기** `read(itemId)` — 맵에 그 항목이 있으면 그 목표(지움이면 `null`)를 돌려준다. 없으면 저장소를 읽는다 — 시도가 끝난 뒤에야 맵에서 빠지므로, 맵에 없을 때의 사이드카는 마지막 시도가 이미 반영된 상태다. 그래서 화면 이탈 직후의 재진입과 구성 변경 재생성의 읽기가 비동기 쓰기의 완료를 기다리지 않고도 최신값을 본다([ADR-0155](../../Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md)).
- **예외** — 시도의 취소 외 실패(쓰기 · 지움)와 저장소 읽기의 취소 외 실패는 흡수해 로깅 포트의 `error` 로 남기고, 읽기는 `null`(앵커 없음 — 진입 맞춤 배치)로 강등한다. 취소는 흡수하지 않는다. 쓰기가 실패한 목표도 시도가 끝나면 맵에서 빠지므로, 다음 읽기는 저장소의 직전 상태를 본다.
- **편집 명령 밖** — 보유자는 편집 ViewModel 과 편집 명령을 참조하지 않는다. 앵커 기록은 Undo 이력과 자동 저장 변경 판정에 들어가지 않는다.
- **잔여** — 프로세스가 비정상 종료되면 맵에만 있던 목표는 잃는다. 비동기 쓰기가 직후의 항목 삭제보다 늦게 착지하면 사이드카가 다시 생기지만 다음 로드의 일괄 회수가 거둔다(LIB-INV11) — 항목 id 는 재사용되지 않아 다른 항목을 가리키지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:record` · `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:read` · `app/src/main/java/com/starpiece/docunote/application/library/LatestValuePersister.kt:submit` · `app/src/main/java/com/starpiece/docunote/application/library/LatestValuePersister.kt:read` · `app/src/main/java/com/starpiece/docunote/application/library/LatestValuePersister.kt:pending` · `app/src/main/java/com/starpiece/docunote/application/library/LatestValuePersister.kt:mutex` · `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt:viewModelModule` · `app/src/test/java/com/starpiece/docunote/application/library/ViewportAnchorControllerTest.kt` · `app/src/test/java/com/starpiece/docunote/application/library/LatestValuePersisterTest.kt`

---

## 16. 항목별 페이지 배열 축 저장소 [계약]

문서마다 사용자가 고른 페이지 배열 축(이 문서만의 페이지 넘김 방향 — 상하 또는 좌우)을 앱 로컬로 영속하는 포트 · 사이드카 구현 · 앱 수명 보유자의 계약이다. 항목별 뷰포트 앵커 저장소(§15)와 같은 부류이며 같은 디렉터리 · 같은 원자 쓰기 · 같은 수명 훅을 따른다. 축 값의 의미와 두 축의 배치는 [Renderer Spec](../renderer/docunote-renderer-spec.md) 이, 문서별 값이 없을 때 쓰는 앱 기본값은 [사용자 설정 Spec](../preferences/docunote-preferences-spec.md) §6.4 가, 편집 진입 호스트가 유효 축(문서별 값이 있으면 그것, 없으면 앱 기본값)을 정하고 더보기 메뉴의 방향 선택을 기록하는 결선은 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.1 · §9.5 · §18.1 이 규정한다.

축은 문서 내용이 아니라 보는 방식이다 — `.dnote` 에 실리지 않으며 wire 형식 · 자동 저장 변경 판정 · 썸네일 · 항목 수정 시각과 무관하고, 편집 명령 관문과 Undo 이력을 거치지 않는다. 그래서 내보낸 사본 · 가져온 문서 · 다른 기기로 옮긴 `.dnote` 는 문서별 값 없이 받는 쪽 기본값으로 열린다([ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md)).

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/domain/library/repository/PageFlowAxisStore.kt:PageFlowAxisStore` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:SidecarPageFlowAxisStore` · `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt:PageFlowAxisController`

### 16.1 포트 [계약]

| 연산 | 계약 |
|---|---|
| `read(itemId)` | 그 항목의 문서별 축. 부재 · 읽기 실패 · 해석 불가 · 손상 · 모르는 축 문자열은 `null`(값 없음 — 앱 기본값으로 연다). 취소 외에는 던지지 않는다 — 사이드카 하나가 문서 진입을 막지 않는다 |
| `write(itemId, axis)` | 그 항목의 축을 최신 1건으로 교체한다 |
| `clear(itemId)` | 그 항목의 축을 지운다. 멱등이다 |
| `purgeOrphans(liveItemIds)` | 생존 항목 집합 밖의 축을 일괄 지운다 |

예외 계약은 §2.3 이다 — 읽기는 취소 외에는 던지지 않고, 나머지 셋은 던질 수 있으며 호출자가 흡수한다. 포트는 디스크 저장소 접근만 맡는다 — 진행 중인 기록을 다음 읽기가 먼저 보게 하는 책임은 보유자(§16.3)에 있다. 포트의 소비자는 보유자와 Library 저장소(정리 훅 · 로드 회수 — LIB-INV14)뿐이다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/library/repository/PageFlowAxisStore.kt:read` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/PageFlowAxisStore.kt:write` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/PageFlowAxisStore.kt:clear` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/PageFlowAxisStore.kt:purgeOrphans`

### 16.2 사이드카 파일 [계약]

- 위치 `filesDir/library/{id}.dnote.pageflow` — 본문과 같은 디렉터리지만 이름이 `.dnote` 로 끝나지 않아 인덱스 스캔 재구성 · reconcile 이 문서로 흡수하지 않는다(LIB-INV10). 항목당 파일 하나이며 세대가 없다 — 기록은 교체다.
- 내용은 필드 하나의 JSON `{"axis":"vertical"}` 또는 `{"axis":"horizontal"}` 이다. 축은 열거형이 아니라 축 저장 문자열로 적는다 — 사용자 설정의 앱 기본값과 같은 사상이며, 더 새로운 앱이 축 값을 더해 쓴 사이드카도 옛 앱에서 손상이 아니라 값 없음으로 읽힌다. JSON 설정은 저장 실패 마커와 같은 것을 쓴다([Foundation Spec](../foundation/docunote-foundation-spec.md) §2.3 `saveFailureJson`).
- 기록(원자 쓰기 — 실패하면 던진다) · 읽기 골격(부재 · 읽기 · 해석 실패는 `null`, 취소는 전파) · 지움 · 일괄 회수는 뷰포트 앵커 사이드카와 같은 항목별 사이드카 파일 구성요소가 하며, 그 규칙은 §15.2 가 정본이다. 이 저장소가 갖는 것은 접미사 값 · 축 문자열의 해석 · 부호화 · 모르는 축 문자열의 경고뿐이다.
- 읽기는 해석은 됐으나 모르는 축 문자열도 경고 로그를 남기고 `null` 로 줄인다. 읽기는 손상 파일을 지우지 않는다 — 그 문서에서 방향을 다시 고르면 기록이 파일을 대체한다.
- 일괄 회수는 접미사로 파일을 고르므로 본문 파일 · 저장 실패 마커 · 뷰포트 앵커 사이드카를 건드리지 않는다.
- 이름 변경은 항목 id 와 본문 경로를 바꾸지 않으므로 사이드카를 건드리지 않는다. 생성 · Import · 외부 열기는 새 id 라 문서별 값이 없다 — 앱 기본값으로 열린다.
- **백업 포함** — 데이터 추출 규칙의 제외 경로는 복구 사이드카 디렉터리뿐이어서(§9.4), 페이지 배열 축 사이드카는 본문 · 인덱스와 함께 클라우드 백업 · 기기 전송 대상이다. 항목 id 가 보존되므로 복원한 기기에서도 문서별 방향이 그대로 맞는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/data/library/ItemSidecarFiles.kt:ItemSidecarFiles` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:PAGE_FLOW_SUFFIX` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:PageFlowAxisWirePayload` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:write` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:read` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:clear` · `app/src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt:purgeOrphans` · `app/src/main/java/com/starpiece/docunote/data/serializer/PageFlowAxisWire.kt:decode` · `app/src/main/java/com/starpiece/docunote/di/DataModule.kt:dataModule` · `app/src/main/res/xml/data_extraction_rules.xml` · `app/src/test/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStoreTest.kt:writeThenRead_roundTripsBothAxesWithLiteralPayload` · `:read_absentCorruptOrUnknownValue_isNull` · `:clear_removesSidecarAndIsIdempotent` · `:purgeOrphans_removesOnlyDeadSidecarsAndLeavesOtherFiles` · `app/src/test/java/com/starpiece/docunote/data/library/LocalLibraryRepositoryPageFlowAxisHookTest.kt`

### 16.3 앱 수명 보유자 [계약]

페이지 배열 축 보유자는 앱 수명 single 이다([Foundation Spec](../foundation/docunote-foundation-spec.md) §4.1). 편집 진입 호스트가 문서 로드 경로에서 읽고(값이 없으면 호스트가 앱 기본값으로 연다), 더보기 메뉴에서 방향을 고르면 그 축을 기록한다. 기록 · 영속 대기 맵 · 맵에서 빼기 · 읽기 · 예외 흡수는 뷰포트 앵커 보유자(§15.3)와 같은 최신값 영속 구성요소가 하며, 그 규칙은 §15.3 이 정본이다. 이 보유자에 고유한 것은 아래뿐이다.

- **목표는 기록 하나** — `record(itemId, axis)` 의 목표는 그 축이고, 반영은 저장소 쓰기다. 지움 목표는 없다 — 문서별 값을 지우는 경로는 Library 저장소의 정리 훅 · 로드 회수(LIB-INV14)뿐이다.
- **읽기의 값 없음** — `read(itemId)` 가 `null`(기록 없음 · 저장소 읽기 실패의 강등)이면 호스트가 앱 기본값으로 연다. 방향을 바꾸고 곧바로 다시 들어오거나 구성 변경으로 재생성돼도 영속 대기 맵 덕에 비동기 쓰기의 완료를 기다리지 않고 최신 축을 본다.
- **쓰기 실패의 귀결** — 쓰기가 실패한 축도 시도가 끝나면 맵에서 빠지므로, 화면의 방향은 이미 바뀌었어도 다음 진입은 저장소의 직전 상태로 열릴 수 있다.
- **편집 명령 밖** — 보유자는 편집 ViewModel 과 편집 명령을 참조하지 않는다. 방향 기록은 Undo 이력과 자동 저장 변경 판정에 들어가지 않는다.
- **잔여** — 프로세스가 비정상 종료되면 맵에만 있던 축은 잃는다. 비동기 쓰기가 직후의 항목 삭제보다 늦게 착지하면 사이드카가 다시 생기지만 다음 로드의 일괄 회수가 거둔다(LIB-INV14) — 항목 id 는 재사용되지 않아 다른 항목을 가리키지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt:record` · `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt:read` · `app/src/main/java/com/starpiece/docunote/application/library/LatestValuePersister.kt:LatestValuePersister` · `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt:viewModelModule` · `app/src/test/java/com/starpiece/docunote/application/library/PageFlowAxisControllerTest.kt:readBeforePersistSeesPendingValue` · `:laterRecordWinsWhileEarlierWriteIsBlocked` · `:writeFailureIsAbsorbedAndPendingEntryIsDropped` · `:readFailureIsAbsorbedAsNull`
