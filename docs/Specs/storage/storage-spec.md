# Storage Spec

## 메타데이터

| 항목 | 내용 |
|---|---|
| Date | 2026-09-27 |
| Status | Draft |
| Scope | 저장·직렬화 구현 — 문서 저장소(생성 · 로드 · 저장 · 삭제)와 그 검증 게이트, 경로 기반 파일 연산(`files` 모듈)과 원자 쓰기 · 원자 교체, 문서 예외의 발생과 매핑, 스레딩과 호출자 직렬화, 원자 쓰기의 소비자 목록, 로드 파이프라인(2.x 전체 읽기 · 3.0 지연 읽기), 획 · 이미지 원본 결선, 입력 견고성, 열린 3.0 컨테이너의 세션과 세션 본문 저장소. `.typen` wire 형식 자체는 [.typen 형식 Spec](../file-format/file-format-spec.md) 이 소유한다 |
| Bounded Context | 저장·직렬화 (`document/storage`) — 문서 저장소 포트(`document` 루트의 `DocumentRepository`)의 연산 계약을 함께 규정한다 |
| Related | [.typen 형식 Spec](../file-format/file-format-spec.md), [Domain Model Spec](../domain-model/domain-model-spec.md), [Library Spec](../library/library-spec.md), [Editor Spec](../editor/editor-spec.md), [Image Spec](../image/image-spec.md), [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md), [Export Spec](../export/export-spec.md), [Foundation Spec](../foundation/foundation-spec.md), [사용자 설정 Spec](../preferences/preferences-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목(`##` · `###` · `####`)에는 등급을 표기한다. 무표기 절은 금지된다 — 예외는 문서 머리의 메타데이터 표와 본 "§0 표기 규약" 절 자신뿐이다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "storage Spec §N" 이 성립하기 위한 전제)
- 규칙 ID 는 접두 `INV-ST` 를 쓰며 본 문서의 이력 전체에서 전역 유일하다 — 폐기된 ID 도 재사용하지 않고, 의미가 바뀌면 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) §4.2 모듈 표이며, 본 문서는 자기 모듈의 의존 관계를 §2.2 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반(`{경로.kt:심볼}`)으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다.
- 파일 위치는 앱 전용 내부 저장소 루트(`filesDir`)와 앱 캐시 디렉터리(`cacheDir`) 기준으로 적는다. "라이브러리 디렉터리" 는 `filesDir/library` 다.
- "문서 예외" 는 `document` 루트의 `DocumentException` 계층을 뜻한다. 그중 도메인 `IOException` · `FileNotFoundException` 은 같은 이름의 JDK 예외와 다른 타입이며, 본 문서는 JDK 쪽(`java.io.IOException` 과 그 하위)을 "표준 입출력 예외" 라 부른다.
- "취소" 는 코루틴 취소를 뜻한다.

---

## 1. Purpose 와 경계 [계약]

코드 대응(대표 앵커 — 문서 저장소 · 파일 포트 · 직렬화 포트): `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:LocalDocumentRepository` · `app/src/main/java/com/starpiece/typen/files/FileManager.kt:FileManager` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/DocumentSerializer.kt:DocumentSerializer`

### 1.1 목적 [계약]

문서 한 개를 파일에서 읽고 파일로 쓴다. 쓰기는 임시 파일에 전부 쓴 뒤 목적지를 한 번에 교체해, 쓰는 도중 실패하거나 앱이 멈춰도 목적지가 반쯤 쓰인 파일이 되지 않게 한다. 쓰기는 언제나 `.typen` 4.1(3.0 컨테이너)이다. 읽기는 `.typen` 컨테이너를 해석하고 무결성 · 형식 버전 · 문서 불변식을 확인한 문서만 돌려준다 — 2.x 는 전체를 읽고, 3.0 컨테이너(wire 3.x · 4.x)는 구조 · LOD 만 읽고 획 · 이미지 원본은 컨테이너에 둔 채 연다(원본은 필요할 때 읽고 그때 검증한다). 3.0 컨테이너로 연 문서의 원본 저장소는 열린 컨테이너를 쥔 세션이다(§13). 실패는 문서 예외 몇 종으로 모아 호출자에게 넘긴다.

| 층 | 패키지 | 내용 |
|---|---|---|
| domain | `document`(`DocumentRepository`) | 문서 저장소 포트 — Android 비의존. 포트는 문서 모듈 루트(`document`)에 있고 구현은 이 모듈이며, 연산 계약은 본 문서가 규정한다 |
| data | `document/storage/adapter/typen/repository` | 문서 저장소 구현 — 검증 게이트와 예외 매핑 |
| (모듈 밖) | `files` | 경로 기반 파일 연산의 포트(`FileManager`)와 구현, 원자 교체, 쓰기 실패의 공간 부족 판별 — 문서 형식과 경로 배치를 모르는 최상위 모듈이다. 그 연산 계약은 본 문서가 규정한다(§2.1 · §3 · §6) |
| data | `document/storage/adapter/typen/serializer` | 직렬화 포트, `.typen` 직렬화기(판 분기 파사드 · 2.x reader · 3.0 reader · 3.0 writer · 레코드 부호) · 형식 식별 · 형식 상수 · manifest 모델 |
| data | `document/storage/adapter/typen/session` | 열린 3.0 컨테이너의 세션(핸들 · 항목 색인 · 검증 읽기)과 세션 본문 저장소(§13) |

파일 연산은 자기 예외(`FileOperationException` — 파일 없음 · 공간 부족 · 그 밖의 입출력 실패)를 던지고, 문서 저장소가 그것을 문서 예외로 바꾼다(§4.2). 바꾸는 규칙은 문서 예외 쪽의 `DocumentException.fromFileFailure` 한 곳이며 Library 가져오기도 같은 규칙을 쓴다([ADR-0328](../../Decisions/ADR-0328-줄바꿈은문서레이아웃에화면기하는viewport모듈에파일연산은files모듈에둔다.md)).

다른 모듈은 이 하위 모듈(`document/storage`)의 코드를 쓰지 않고 문서 루트의 포트(`DocumentRepository` 등)로만 쓴다 — 이 경계는 구조 검사가 지키고 지금의 위반은 예외 목록에 있다([ADR-0321](../../Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) 4항 · [ADR-0322](../../Decisions/ADR-0322-구조규칙은컴파일된클래스와import로검사하고위반은예외목록으로줄여간다.md)).

코드 대응: `app/src/main/java/com/starpiece/typen/document/DocumentRepository.kt:DocumentRepository` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:LocalFileManager` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:TypenDocumentSerializer`

### 1.2 경계와 범위 밖 [계약]

**본 문서가 소유하는 것**: 문서 저장소와 파일 연산의 공개 계약(§2.1), 원자 쓰기 · 검증 게이트 · 스트림 소유권 · 경로 규칙 · 세션 규칙(§3), 문서 예외의 발생과 매핑(§4), 디스패처 · 취소 관측 · 호출자 직렬화(§5), 원자 쓰기의 절차와 소비자(§6), 로드 파이프라인의 단계와 실패(§7), 획 · 이미지 원본의 직렬화 결선 · 쓰기의 원본 출처 · 읽기의 원본 등록과 LOD(§8), 입력 크기에 대한 거동(§9), 컨테이너 세션과 세션 본문 저장소(§13).

| 대상 | 정본 |
|---|---|
| `.typen` wire 형식 — 컨테이너 구조 · 항목 순서 · manifest · `document.json` 스키마 · 다형 판별 · 호환 정책 · wellformedness 항목, 직렬화 진입 표면의 wire 의미 | [.typen 형식 Spec](../file-format/file-format-spec.md) §3 ~ §9 · §13.1 |
| 문서 모델 · 관계 불변식과 그 검증 · 겹침 층 정규화 규칙 | [Domain Model Spec](../domain-model/domain-model-spec.md) §3 · §5 · §3.9 |
| 문서 예외 타입의 정의 | Document Model — [Overview](../../Overview.md) §4.2 가 `document` 루트를 배정한다. 본 문서는 이 모듈이 언제 어느 예외를 던지는가만 규정한다(§4) |
| 자동 저장 오케스트레이션 — dirty 판정 · debounce · 저장 직렬화 · 실패 표면화 · 취소된 시도의 처분 | [Editor Spec](../editor/editor-spec.md) §12 · §21 |
| 라이브러리 인덱스 · 항목 · Import 게이트 · 썸네일 · 저장 실패 마커 · 복구 사이드카 · 내보내기 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 | [Library Spec](../library/library-spec.md) §4 ~ §10 · §15 · §16 — 이 모듈의 문서 저장소 · 원자 쓰기 · 직렬화기를 쓴다 |
| 획 · 이미지 원본의 보유와 수명 | [Domain Model Spec](../domain-model/domain-model-spec.md) §12 · [Image Spec](../image/image-spec.md) §13 — 이 모듈은 받은 원본 조회에서 원본을 찾아 쓰고, 읽은 원본을 새 본문 저장소에 고정한다(§8) |
| 로드한 문서의 재-layout 과 렌더 · install 대상 문서 산출 | [Overview](../../Overview.md) §5.2 (렌더·install 대상 문서 산출 행) |
| 단일 인스턴스 배선 · 앱 수명 스코프 | [Foundation Spec](../foundation/foundation-spec.md) §4.1 · §3 |
| 예외를 사용자 문면으로 분류하기 | 호출자 — Import 는 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §8, Editor 로드 실패는 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9.2, 자동 저장 실패는 [Editor Spec](../editor/editor-spec.md) §12.3 |

파일 연산은 파일 경로만 받는다. 사용자가 문서 선택기로 고른 외부 위치(SAF 문서)의 스트림을 여는 것은 이 모듈이 아니다 — Import 와 `.typen` · PDF 내보내기는 호출자가 연 스트림을 Library 가 받아 처리한다([Library Spec](../library/library-spec.md) §7 · §8).

코드 대응: `app/src/main/java/com/starpiece/typen/files/FileManager.kt:writeAtomic` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:importFromStream` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:exportToStream`

### 1.3 종단 시나리오 [계약]

**저장 한 번** — 호출자(편집 저장이면 Library 저장소)가 문서 · 그 문서의 원본 출처(본문 저장소 — [Domain Model Spec](../domain-model/domain-model-spec.md) §12.4) · 목적지 경로를 넘긴다. 저장 앞뒤의 끌어올림 · 재결선(§13.3)은 호출자 몫이다.

```mermaid
sequenceDiagram
    participant C as 호출자 (Library 저장소)
    participant R as LocalDocumentRepository
    participant V as DocumentValidator
    participant F as LocalFileManager
    participant S as TypenDocumentSerializer (3.0 writer)
    C->>R: saveDocument(document, origins, path)
    R->>R: IO 디스패처로 전환
    R->>V: validate(document) — 위반이면 파일 무접촉으로 InvalidDocumentException
    R->>F: writeAtomic(path, writer)
    F->>F: 목적지 부모 디렉터리 확보 · 임시 파일 발급 (cacheDir/typen-tmp)
    F->>S: writer(임시 파일 스트림) = serialize(document, origins, 스트림)
    S->>S: mimetype → media → 이미지 LOD → 페이지마다 획 본문 · 획 LOD → document.json → manifest.json
    S->>S: 원본마다 originOf — 메모리 원본은 부호화, 메모리에 없는 컨테이너 원본은 옛 항목 바이트를 옮긴다 (§8.2)
    F->>F: flush · 파일 내용 fsync · 스트림 닫기 (쓰기 · 동기화 실패는 공간 부족 / 입출력 실패로 분류)
    F->>F: 임시 파일을 path 로 원자 교체 (rename — writeAtomic 과 moveReplacing 이 함께 쓰는 절차)
    F-->>R: 정상 복귀 (실패면 임시 파일을 지우고 파일 연산 예외)
    R-->>C: 정상 복귀 (파일 연산 예외는 문서 예외로 — §4.2)
```

**로드 한 번** — 호출자(Editor 진입 호스트 · Library 저장소)가 경로와 열기 방식(편집 세션 `openDocument` · 단발 연산 `openForOperation`)을 고르고, 문서와 그 본문 저장소의 한 쌍(`OpenedDocument`)을 받는다.

```mermaid
sequenceDiagram
    participant C as 호출자
    participant R as LocalDocumentRepository
    participant F as LocalFileManager
    participant S as TypenDocumentSerializer
    participant V as DocumentValidator
    C->>R: openDocument(path) / openForOperation(path)
    R->>R: IO 디스패처로 전환
    R->>F: fileExists(path) — 없으면 FileNotFoundException
    R->>F: readFile(path, reader)
    F->>S: reader(파일) = open(파일, 열기 방식)
    S->>S: 중앙 디렉터리로 manifest 를 읽어 Major 로 reader 를 고른다 (§7.1)
    S->>S: 3.0 — 첫 항목 mimetype · 필수 part · 획 LOD 항목 · document.json 검증 읽기, 원본 키 등록 → 세션 (본문 항목은 읽지 않는다)
    S->>S: 2.x — 전 항목을 메모리로 읽어 체크섬 · document.json 해석 · 원본 고정 → 메모리 저장소
    S->>V: validate — 표준 읽기의 마지막 단계
    S-->>F: 문서 + 본문 저장소
    F-->>R: 문서 + 본문 저장소
    R->>V: validate — 반환 전 재검증 (실패하면 연 문서를 닫는다)
    R-->>C: OpenedDocument(문서, 본문 저장소)
    Note over C: 재-layout 은 호출하는 쪽의 진입점이 한다 (Overview §5.2)
```

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:openDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:openForOperation` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:writeAtomic` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:readFile` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:serialize` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:open`

---

## 2. 공개 인터페이스 [계약]

코드 대응(대표 앵커 — 문서 저장소 포트 · 파일 포트): `app/src/main/java/com/starpiece/typen/document/DocumentRepository.kt:DocumentRepository` · `app/src/main/java/com/starpiece/typen/files/FileManager.kt:FileManager`

### 2.1 Inbound — 제공하는 API [계약]

문서 저장소의 소비자는 Library 저장소(생성 · 삭제 · 편집 저장 · Import 등재 쓰기, 단발 연산 열기 — 이름 변경 · Import 선검증 · 썸네일 확보 · PDF 내보내기)와 Editor 진입 호스트(편집 세션 열기)다. 파일 포트는 문서 저장소 · Library 저장소 · 인덱스 저장소 · 저장 실패 마커 저장소 · 복구 사이드카 저장소 · 뷰포트 앵커 사이드카 저장소 · 페이지 배열 축 사이드카 저장소 · 썸네일 수명 부품이 받는다. 경로 배치는 Library 의 `LibraryFiles` 가 정한다(INV-ST6). 모든 구현은 DI 가 앱 수명 단일 인스턴스로 결선한다.

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| `DocumentRepository.createDocument()` (suspend) | 첫 페이지 하나에 빈 문단 · 빈 run 하나를 가진 새 문서를 만들어 돌려준다. 파일을 쓰지 않는다. Default 디스패처로 전환하며, 취소 외에는 예외가 없다 | `app/src/main/java/com/starpiece/typen/document/DocumentRepository.kt:createDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:createDocument` |
| `DocumentRepository.openDocument(path)` (suspend) | 경로의 `.typen` 을 표준 읽기 · **편집 세션**으로 열어 관계 불변식을 통과한 문서와 그 본문 저장소의 한 쌍(`OpenedDocument(document, bodies)` — 닫기는 연 쪽, [Domain Model Spec](../domain-model/domain-model-spec.md) §12.4)을 돌려준다(§7). 3.0 은 원본을 읽지 않고 연다 — 컨테이너 원본을 상주로 올려 두는 것은 저장소의 `load`(원본 상주 관리자)뿐이고, `require` · `verify` 로 읽은 원본은 남지 않는다(§13.2). 실패는 `FileNotFoundException` · `DeserializationException` · `InvalidDocumentException` · 도메인 `IOException` 으로만 나가고, 검증이 실패하거나 연 뒤 취소되면 연 문서를 닫고 던진다(INV-ST16). 취소는 문서 예외로 바뀌지 않고 그대로 전파된다(§4.2 · INV-ST11). 파일을 바꾸지 않는다 | `app/src/main/java/com/starpiece/typen/document/DocumentRepository.kt:openDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:openDocument` |
| `DocumentRepository.openForOperation(path)` (suspend) | `openDocument` 와 같되 **단발 연산** 저장소를 돌려준다 — 읽은 원본을 남기지 않고, 페이지 순서로 도는 연산을 위해 마지막으로 읽은 본문 항목 하나만 둔다(§13.2). Library 의 이름 변경 · Import 선검증 · 썸네일 확보 · PDF 내보내기가 쓴다 | `app/src/main/java/com/starpiece/typen/document/DocumentRepository.kt:openForOperation` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:openForOperation` |
| `DocumentRepository.saveDocument(document, origins, path)` (suspend) | 관계 불변식을 검증한 뒤 원자 쓰기로 경로에 `.typen` 4.1 을 쓴다(§6.1). 획 · 이미지 원본은 `origins`(그 문서의 원본 출처)에서 얻는다 — 메모리 원본은 부호화하고 메모리에 없는 컨테이너 원본은 옛 항목 바이트를 옮긴다(§8.2 · INV-ST15). 원본을 얻을 수 없으면 `BodyUnavailableException` 이 writer 예외로 나간다. 재결선은 하지 않는다(호출자 몫 — §13.3). 정상 복귀는 목적지가 새 내용으로 교체됐다는 뜻이다. 실패는 `InvalidDocumentException` · `SerializationException`(직렬화 실패 · 런타임 예외) · `InsufficientStorageException`(쓰기가 공간 부족으로 실패) · 도메인 `IOException`(그 밖의 쓰기 · 이동 실패) 으로만 나가며, 실패하면 목적지는 이전 상태 그대로다(§3 INV-ST3 · INV-ST10). 취소는 문서 예외로 바뀌지 않고 그대로 전파된다 — 쓰기 · 교체가 끝난 뒤 관측된 취소도 취소다(INV-ST11) | `app/src/main/java/com/starpiece/typen/document/DocumentRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:saveDocument` |
| `DocumentRepository.deleteDocument(path)` (suspend) | 경로의 파일을 지운다 — 없으면 `FileNotFoundException`, 그 밖의 실패는 도메인 `IOException`. 취소는 그대로 전파된다(INV-ST11) | `app/src/main/java/com/starpiece/typen/document/DocumentRepository.kt:deleteDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:deleteDocument` |
| `FileManager.writeAtomic(path, writer)` (suspend) | writer 가 쓴 바이트로 목적지를 원자 교체한다(§6.1 · INV-ST1 ~ INV-ST3). writer 는 일반 함수이며, writer 에 넘긴 스트림은 콜백이 끝나면 이 연산이 닫는다. 쓰기 · 동기화 단계의 표준 입출력 실패는 공간 부족이면 `FileOperationException.NoSpace`, 그 밖이면 `FileOperationException.Failed` 로 분류해 내보낸다(INV-ST10). 부모 디렉터리 생성 · 이동 실패는 `Failed` 다 | `app/src/main/java/com/starpiece/typen/files/FileManager.kt:writeAtomic` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:writeAtomic` |
| `FileManager.readFile(path, reader)` (suspend) | 경로가 존재하는 일반 파일인지 확인한 뒤 reader 에 그 파일을 넘기고 reader 의 반환값을 돌려준다 — 3.0 reader 는 파일을 ZipFile 로 열어 중앙 디렉터리로 항목을 찾는다. reader 가 연 자원은 reader 가 돌려준 값이 소유한다(열린 문서의 세션). 예외 사상은 §4.2 — reader 안의 표준 입출력 예외만 파일 연산 예외로 바꾸고 그 밖은 그대로 지나간다 | `app/src/main/java/com/starpiece/typen/files/FileManager.kt:readFile` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:readFile` |
| `FileManager.deleteFile(path)` (suspend) | 일반 파일 하나를 지운다 — 디렉터리는 지우지 않는다. 없으면 `FileOperationException.NotFound`, 그 밖의 실패는 `Failed` | `app/src/main/java/com/starpiece/typen/files/FileManager.kt:deleteFile` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:deleteFile` |
| `FileManager.fileExists(path)` (suspend) | 경로가 존재하는 일반 파일이면 `true`, 디렉터리 · 부재는 `false`. 취소 외에는 예외가 없다 | `app/src/main/java/com/starpiece/typen/files/FileManager.kt:fileExists` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:fileExists` |
| `FileManager.moveReplacing(src, dst)` (suspend) | 원자 교체(§3 INV-ST1) — 원자 쓰기의 마지막 단계와 같은 절차다. 원자 이동 미지원으로 일반 이동에 폴백하면 경고 로그를 남긴다. 이동 실패는 `FileOperationException.Failed`(원인 보존)이며 처분은 호출자 몫이다 — 썸네일 교체는 흡수한다(§6.3) | `app/src/main/java/com/starpiece/typen/files/FileManager.kt:moveReplacing` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:moveReplacing` |
| `StorageFailureClassifier.isNoSpaceLeft(failure)` · `causeChain(failure)` · `classifyWrite(path, failure)` | 쓰기 실패의 공간 부족 판별 · 원인 사슬 순회 · 원자 쓰기의 쓰기 실패 분류(INV-ST10). 원자 쓰기와 Library 가져오기(스테이징 복사 · 본문 실패 판정)가 같은 규칙을 쓴다 | `app/src/main/java/com/starpiece/typen/files/StorageFailureClassifier.kt:StorageFailureClassifier` · `app/src/main/java/com/starpiece/typen/files/adapter/local/AndroidStorageFailureClassifier.kt:AndroidStorageFailureClassifier` |
| `LibraryFiles.getDefaultDirectory()` · `generateLibraryFileName(id)` · `getAbsolutePath(fileName)` | 라이브러리 디렉터리 · 본문 파일 이름 · 라이브러리 디렉터리 아래 절대 경로(§3 INV-ST6). Library 의 코드이며 파일 연산은 이것을 모른다 | `app/src/main/java/com/starpiece/typen/data/library/LibraryFiles.kt:getDefaultDirectory` · `app/src/main/java/com/starpiece/typen/data/library/LibraryFiles.kt:generateLibraryFileName` · `app/src/main/java/com/starpiece/typen/data/library/LibraryFiles.kt:getAbsolutePath` |
| `DocumentException.fromFileFailure(failure)` | 파일 연산 예외를 문서 예외로 바꾸는 규칙의 한 곳(§4.2) — `NotFound` → 도메인 `FileNotFoundException`, `NoSpace` → `InsufficientStorageException`, `Failed` → 도메인 `IOException`. 메시지는 옮기고, 원인은 파일 연산 예외가 아닌 그 아래의 첫 원인이다(§4.3). Document Model 의 코드다 | `app/src/main/java/com/starpiece/typen/document/DocumentException.kt:fromFileFailure` |
| `JsonFlowFragmentCodec.encode(fragment)` · `decode(encoded)` (포트 `FlowFragmentCodec` 구현) | 클립보드 앱 전용 표현 — 흐름 조각([Editor Spec](../editor/editor-spec.md) §37)을 wire `{"version":1,"fragment":…}` 문자열로. Json 설정은 `.typen` 정본 설정(모르는 키 무시 · `type` discriminator)을 재사용해 수식 조각이 `.typen` 수식 Run 과 같은 스키마다. 해독은 예외를 내지 않는다 — 잘못된 JSON · 다른 판 · 조각 불변식 위반 · 재귀 한계(깊은 중첩)는 `null`(평문 붙여넣기로 강등), 해독한 수식의 조판 결과가 형상 검사([Formula Spec](../formula/formula-spec.md) FML-INV18)에 어긋나면 그 결과만 버린다. 클립 표현 판은 `.typen` 형식 판과 독립이다([ADR-0293](../../Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md) · [ADR-0296](../../Decisions/ADR-0296-붙여넣기표현의조판결과는해독때구조를검사하고어긋난결과만버려다시조판한다.md)) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/clipboard/JsonFlowFragmentCodec.kt:JsonFlowFragmentCodec` |

직렬화기(`DocumentSerializer` 와 그 `.typen` 구현 · 형식 식별 · 형식 상수)도 이 모듈의 코드이지만, 그 진입 표면과 wire 의미는 [.typen 형식 Spec](../file-format/file-format-spec.md) §13.1 이 규정하므로 위 표에 다시 적지 않는다. 본 문서는 그 표면의 스트림 소유권(§3 INV-ST5) · 예외(§4 · §7.1) · 스레딩(§5) · 원본 결선(§8) · 메모리 거동(§9) · 세션(§13)만 덧붙인다. 세션 본문 저장소는 Domain 포트(`BodyStore` — 조회 · 고정 · 적재 · 출처 · 보유 공유, [Domain Model Spec](../domain-model/domain-model-spec.md) §12)의 Data 구현이며, 소비자는 그 포트로만 쓴다(§13).

DI 결선: `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule`

### 2.2 Outbound — 의존하는 타 모듈 API [계약]

| 의존 API | 소유 모듈 (Spec) | 코드 대응 |
|---|---|---|
| 문서 모델 `Document` · 빈 문서 생성 `createEmpty` | [Domain Model Spec](../domain-model/domain-model-spec.md) §3.1 | `app/src/main/java/com/starpiece/typen/document/model/Document.kt:Document` · `app/src/main/java/com/starpiece/typen/document/model/Document.kt:createEmpty` |
| 관계 불변식 검증 `DocumentValidator.validate` · 위반 예외 `DomainInvariantViolation` | [Domain Model Spec](../domain-model/domain-model-spec.md) §5 | `app/src/main/java/com/starpiece/typen/document/model/DocumentValidator.kt:validate` · `app/src/main/java/com/starpiece/typen/document/DomainInvariantViolation.kt:DomainInvariantViolation` |
| 문서 예외 계층 `DocumentException` 과 하위 10종 | Document Model — [Overview](../../Overview.md) §4.2 | `app/src/main/java/com/starpiece/typen/document/DocumentException.kt:DocumentException` · `app/src/main/java/com/starpiece/typen/document/TypenException.kt:InvalidTypenFormatException` |
| 겹침 층 로드 정규화 `normalizedStacking` | [Domain Model Spec](../domain-model/domain-model-spec.md) §3.9 — 적용 지점은 [.typen 형식 Spec](../file-format/file-format-spec.md) §8.2 | `app/src/main/java/com/starpiece/typen/document/model/Document.kt:normalizedStacking` |
| wire 버전 `TypenFormatVersion` — 현행 값 `CURRENT`(4.1) | Document Model — [.typen 형식 Spec](../file-format/file-format-spec.md) §5.7 · §8.3 | `app/src/main/java/com/starpiece/typen/document/model/TypenFormatVersion.kt:TypenFormatVersion` · `app/src/main/java/com/starpiece/typen/document/model/TypenFormatVersion.kt:CURRENT` |
| 원본 키 · 원본 · LOD · 원본 조회 / 고정 / 적재 / 출처 포트 · 옮겨 쓸 부호 `EncodedBody` · 메모리 본문 저장소 · 문서의 원본 키 집합 · 열기 결과 `OpenedDocument` | [Domain Model Spec](../domain-model/domain-model-spec.md) §12 | `app/src/main/java/com/starpiece/typen/document/BodyLookup.kt:BodyStore` · `app/src/main/java/com/starpiece/typen/document/BodyOrigins.kt:BodyOrigins` · `app/src/main/java/com/starpiece/typen/document/BodyOrigins.kt:EncodedBody` · `app/src/main/java/com/starpiece/typen/document/model/domain/body/MemoryBodyStore.kt:MemoryBodyStore` · `app/src/main/java/com/starpiece/typen/document/model/Document.kt:bodyKeys` · `app/src/main/java/com/starpiece/typen/document/model/StrokeLodFactory.kt:StrokeLodFactory` · `app/src/main/java/com/starpiece/typen/document/model/OpenedDocument.kt:OpenedDocument` |
| 이미지 LOD 인코더 포트 `ImageLodEncoder`(구현은 `core/rendering`) · 원본 바이트 래퍼 `MediaBytes` | [Image Spec](../image/image-spec.md) §13 | `app/src/main/java/com/starpiece/typen/document/ImageLodEncoder.kt:ImageLodEncoder` · `app/src/main/java/com/starpiece/typen/document/MediaBytes.kt:MediaBytes` |
| wire 형식의 진입 표면 — `serialize` · `open` · `openForRecovery` · 형식 식별 · 형식 상수 · manifest 모델 | [.typen 형식 Spec](../file-format/file-format-spec.md) §13.1 (wire 의미 — 코드는 이 모듈) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:TypenDocumentSerializer` · `app/src/main/java/com/starpiece/typen/document/FormatDetector.kt:FormatDetector` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenFormat.kt:TypenFormat` · `app/src/main/java/com/starpiece/typen/document/TypenManifest.kt:TypenManifest` |
| 단일 인스턴스 배선 | [Foundation Spec](../foundation/foundation-spec.md) §4.1 | `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` |
| 앱의 판 — 직렬화기가 manifest 의 `appVersion` 에 적는다. 생성자가 기본값 없이 받고 DI 가 앱의 판을 넘긴다. 이 모듈은 앱의 빌드 값을 읽지 않는다 | [.typen 형식 Spec](../file-format/file-format-spec.md) §5 (필드의 의미) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:TypenDocumentSerializer` · `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` |
| 로깅 포트 `Logger` — 파일 연산(원자 이동 포함)과 문서 직렬화기(3.0 writer · 두 reader · 컨테이너 세션 · 세션 본문 저장소)가 받는다. 파일 연산과 직렬화기는 생성자 기본값 없이 받고 DI 결선이 실 구현을 넘기며, 그 안의 구성요소는 소유자에게서 기본값 없이 받는다 | [Foundation Spec](../foundation/foundation-spec.md) §5.3 · §3 FND-INV7 | `app/src/main/java/com/starpiece/typen/platform/logging/api/Logger.kt:Logger` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:LocalFileManager` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:TypenDocumentSerializer` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:ContainerSession` |

---

## 3. 핵심 규칙 [계약]

| ID | 규칙 | 코드 대응 |
|---|---|---|
| INV-ST1 | **목적지는 rename 한 번으로 교체된다.** 원자 쓰기는 내용을 `cacheDir/typen-tmp/{UUID}.tmp` 에 모두 쓴 뒤 목적지로 옮기며, 이동은 원자 이동과 기존 파일 교체(`ATOMIC_MOVE` · `REPLACE_EXISTING`)를 먼저 시도한다. 이 정상 경로에서 목적지를 읽는 쪽은 어느 시점에도 빈 파일이나 일부만 쓰인 파일을 보지 않는다 — 이전 내용 전체 또는 새 내용 전체만 보인다. 파일시스템이 원자 이동을 지원하지 않으면 원자성이 없는 교체 이동으로 물러서며(경고 로그) 그 경로는 원자성을 보장하지 않는다. 원자 교체의 정의는 한 함수이며 원자 쓰기와 썸네일 교체가 공유한다(§6) | `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:moveReplacing` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:newTmpFile` · `app/src/test/java/com/starpiece/typen/files/adapter/local/LocalFileManagerTest.kt:writeAtomic_path_concurrentReads_neverObserveEmptyOrPartialContent` |
| INV-ST2 | **내구성은 파일 내용 한 번의 fsync 로 한정된다.** writer 가 반환한 뒤, 임시 파일 스트림을 닫기 전에 flush 와 파일 서술자 동기화를 한 번 하고 그다음에 이동한다(플랫폼 AtomicFile 의 쓰기 마무리와 같은 순서). 이동 결과인 디렉터리 엔트리는 동기화하지 않는다 — 보장은 "이동이 성공했다면 그 내용은 이미 디스크에 있다" 까지다([ADR-0047](../../Decisions/ADR-0047-writeAtomic전역fsync내구성계약.md)). 동기화 실패는 쓰기 단계의 다른 표준 입출력 실패와 같은 분류를 탄다(INV-ST10). 이 보장은 원자 쓰기의 전 소비자(§6.2)에 같게 적용되고, 원자 교체만 쓰는 썸네일(§6.3)에는 적용되지 않는다 | `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:writeAtomic` · `app/src/test/java/com/starpiece/typen/files/adapter/local/LocalFileManagerTest.kt:writeAtomic_fdSyncIsCalledAfterWriterInsideUseBlockBeforeMove` |
| INV-ST3 | **실패하면 목적지는 바뀌지 않고 임시 파일은 최선 노력으로 지운다.** writer 예외 · 쓰기 · 동기화 실패 · 이동 실패 어느 경우든 목적지는 이전 상태 그대로다(없었다면 만들어지지 않는다). 이동이 성공하지 않은 모든 경로에서 임시 파일 삭제를 시도하며, 삭제가 실패해도 로그만 남기고 새 예외를 만들지 않는다 | `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:writeAtomic` · `app/src/test/java/com/starpiece/typen/files/adapter/local/LocalFileManagerTest.kt:writeAtomic_path_writerThrows_deletesTmpAndDoesNotCreateTarget` |
| INV-ST4 | **검증 게이트.** 문서 저장소는 저장 전에 관계 불변식 검증을 통과한 문서만 직렬화한다 — 위반이면 파일을 건드리지 않고 `InvalidDocumentException` 을 던진다. 표준 읽기는 직렬화기 안에서 마지막 단계로 같은 검증을 하고, 문서 저장소가 반환 전에 한 번 더 검증한다 — 현행 직렬화기 조합에서는 뒤의 검증이 실패하는 경로가 없다. 검증 없이 쓰는 직렬화 호출과 검증을 생략하는 복구 읽기는 호출 지점이 고정돼 있다 — 직렬화는 문서 저장소(검증 뒤)와 복구 사이드카 저장소 두 곳, 복구 읽기는 복구 사이드카 저장소 한 곳이며, 구조 게이트 테스트가 생산 코드에서 그 밖의 실호출이 없음을 검사한다([ADR-0044](../../Decisions/ADR-0044-복구전용검증우회read표면격리.md)) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:open` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:openForRecovery` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/RecoverySnapshotCallSiteGateTest.kt` |
| INV-ST5 | **스트림은 연 쪽이 닫는다.** 파일 연산은 자기가 연 스트림을 콜백이 끝나면 닫으며, 콜백은 받은 스트림을 닫지 않는다. 직렬화기와 형식 식별은 받은 스트림을 닫지 않는다 — 안에서 만든 ZIP 스트림은 하위 스트림을 닫지 않는 래퍼 위에 얹어 자기만 닫는다 | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/DocumentSerializer.kt:DocumentSerializer` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/io/NoCloseOutputStream.kt:NoCloseOutputStream` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/io/NoCloseInputStream.kt:NoCloseInputStream` · `app/src/test/java/com/starpiece/typen/files/adapter/local/LocalFileManagerTest.kt:writeAtomic_path_outputStreamIsClosedAfterCallback` |
| INV-ST6 | **경로와 이름.** 라이브러리 디렉터리는 `filesDir/library` 이며 `LibraryFiles` 가 그 값을 처음 쓸 때(디렉터리 조회 · 절대 경로 조립) 만든다. 본문 파일 이름은 `{id}.typen`, 절대 경로는 라이브러리 디렉터리 아래로 조립한다. 이 배치는 Library 가 정한다 — 파일 연산은 경로 배치와 문서 형식을 모르고 받은 경로만 쓴다. 원자 쓰기의 임시 파일은 호출마다 새 UUID 이름을 받아 동시 쓰기끼리 겹치지 않는다. Library 저장소는 `LibraryFiles` 를 주입받고, 인덱스 · 마커 · 복구 사이드카 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 저장소는 디렉터리 제공 함수(복구 사이드카는 본문 파일 이름 함수도)를 배선에서 `LibraryFiles` 로부터 받는다. 인덱스 파일 경로도 인덱스 저장소가 받은 디렉터리 제공 함수에서 파생한다([Library Spec](../library/library-spec.md) §4) | `app/src/main/java/com/starpiece/typen/data/library/LibraryFiles.kt:getDefaultDirectory` · `app/src/main/java/com/starpiece/typen/data/library/LibraryFiles.kt:generateLibraryFileName` · `app/src/main/java/com/starpiece/typen/data/library/LibraryFiles.kt:getAbsolutePath` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:tmpDir` · `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` |
| INV-ST7 | **원자성은 경로 목적지에만 성립한다.** 파일 포트는 경로만 받는다. 사용자가 고른 외부 위치로 나가는 `.typen` 내보내기는 이 모듈의 원자 쓰기를 거치지 않는 바이트 복사이며 원자성이 없다([Library Spec](../library/library-spec.md) §8.1) | `app/src/main/java/com/starpiece/typen/files/FileManager.kt:FileManager` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:exportToStream` |
| INV-ST8 | (폐기 — INV-ST10 이 대체, [ADR-0190](../../Decisions/ADR-0190-원자쓰기의공간부족을실제쓰기실패로판별.md)) | — |
| INV-ST9 | (폐기 — 글꼴 직렬화기가 domain 으로 옮겨 계층 경계 예외가 사라졌다. 글꼴 이름 해석 규칙은 wire 의미라 [.typen 형식 Spec](../file-format/file-format-spec.md) §6.5 의 글꼴 필드 설명이 소유한다) | — |
| INV-ST10 | **쓰기 · 동기화 실패는 실제 실패로 분류한다 — 여유 공간을 미리 조회하지 않는다.** 원자 쓰기는 임시 파일 열기 · writer · flush · 동기화에서 난 표준 입출력 예외를 파일 연산 예외로 바꿔 내보낸다 — 원인 사슬에 errno 가 `ENOSPC` · `EDQUOT` 인 원소가 있거나(errno 원소는 errno 로만 판정) 그 밖 원소의 메시지에 같은 토큰이 있으면 `FileOperationException.NoSpace`, 아니면 `FileOperationException.Failed` 이며 둘 다 원인을 보존한다. 판별이 안 되면 `Failed` 다. 문서 저장소는 이것을 `InsufficientStorageException` · 도메인 `IOException` 으로 바꾸고 판별한 표준 입출력 예외를 원인으로 둔다(§4.2 · §4.3). 여유 공간을 따로 조회하지 않으므로 공간이 충분한 쓰기는 공간 부족으로 실패하지 않는다 — 문서 크기는 스트림 직렬화라 쓰기 전에 알 수 없고, 쓰기 뒤 조회는 임시 파일이 이미 차지한 공간을 뺀 여유와 비교하게 된다([ADR-0190](../../Decisions/ADR-0190-원자쓰기의공간부족을실제쓰기실패로판별.md)). writer 가 던진 문서 예외 · 런타임 예외는 분류하지 않고 그대로 나간다 | `app/src/main/java/com/starpiece/typen/files/StorageFailureClassifier.kt:classifyWrite` · `app/src/main/java/com/starpiece/typen/files/adapter/local/AndroidStorageFailureClassifier.kt:isNoSpaceLeft` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:writeAtomic` · `app/src/main/java/com/starpiece/typen/document/DocumentException.kt:fromFileFailure` · `app/src/test/java/com/starpiece/typen/files/adapter/local/LocalFileManagerTest.kt:writeAtomic_writerThrowsErrnoNoSpace_classifiedAsNoSpace` · `app/src/test/java/com/starpiece/typen/files/adapter/local/AndroidStorageFailureClassifierTest.kt` · `app/src/test/java/com/starpiece/typen/document/model/domain/exception/DocumentExceptionFromFileFailureTest.kt` |
| INV-ST11 | **문서 저장소는 연산 도중 관측한 취소를 문서 예외로 바꾸지 않는다.** 로드 · 저장 · 삭제의 광역 예외 처리는 취소를 먼저 그대로 다시 던진다 — 파일 연산의 디스패처 전환에서 관측된 취소도, 쓰기 · 교체가 끝난 뒤 복귀에서 관측된 취소도 호출자에게 취소로 도착한다(§4.3 · §4.4). 그래서 자동 저장 컨트롤러는 취소된 저장 시도를 실패로 기록하지 않는다([ADR-0052](../../Decisions/ADR-0052-저장경로의취소면역구간.md)) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:openDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:deleteDocument` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepositoryFailureClassificationTest.kt:saveDocument_cancelledDuringWrite_propagatesCancellationAfterReplacingTarget` · `app/src/test/java/com/starpiece/typen/application/autosave/AutoSaveRealRepositoryCancellationTest.kt:loopSaveCancelledDuringWrite_recordsNoFailure` |
| INV-ST12 | **3.0 은 열 때 본문을 읽지 않고, 본문 항목은 읽을 때 검증한다.** 3.0 열기는 첫 항목 · 필수 part 존재 · manifest · 획 LOD 항목 · 이미지 LOD 항목(원본 키마다 한 번) · `document.json` 만 읽어 SHA-256 을 대조한다. 획 본문 항목 · media 항목은 원본을 처음 읽을 때 읽고 그때 SHA-256 을 대조한다 — 손상이면 그 원본의 읽기만 `BodyUnavailableException`(원인 `CorruptedContainerException`)으로 실패하고 다른 원본 · 문서 구조는 영향이 없다. 원본이 꼭 있어야 하는 소비자는 그 실패를 자기 실패로 처분한다(편집 화면 진입 · 복구 읽기 · Import 선검증은 전 원본을 읽어 검증하고(`verify`) 열기 실패로 — §7.2 · [Library Spec](../library/library-spec.md) §7.1 · [ADR-0226](../../Decisions/ADR-0226-편집화면진입은전본문항목을검증만하고손상이면열지않는다.md)) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/TypenV3Reader.kt:read` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:readVerified` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStoreTest.kt:corruptedPageEntry_failsOnlyThatPage` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/TypenV3ContainerTest.kt:v3Container_hasPageEntries_andOpenReadsNoBodyEntry` |
| INV-ST13 | **세션은 마지막 보유가 닫힐 때 컨테이너를 닫는다.** 세션 본문 저장소의 보유(handle)는 나눌 수 있고(`share`), 보유마다 닫기는 한 번만 센다. 모든 보유가 닫히면 열린 ZipFile 을 닫되, 진행 중인 항목 읽기가 있으면 그 읽기가 끝난 뒤 닫는다. 닫힌 보유는 컨테이너를 더 읽지 않는다 — 메모리 원본은 그대로 `peek` 되고, 컨테이너를 읽어야 하는 `require` · `load` · `verify` · `originOf` 는 `BodyUnavailableException`, `share` 는 IllegalStateException 이다(§13.2). 닫힘의 단위는 핸들 대여다 — 닫기 요청 뒤에도 진행 중인 읽기 · 대여가 남아 있으면 핸들은 열려 있고 새 읽기 · 대여를 받으며, 마지막 대여가 끝날 때 닫힌다(INV-ST17) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:share` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:close` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:close` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStoreTest.kt:holders_closeTheContainerOnlyWhenTheLastOneCloses` |
| INV-ST14 | **열린 핸들은 파일이 교체 · 삭제돼도 연 때의 바이트를 읽는다.** 원자 교체 · 삭제는 경로의 디렉터리 엔트리만 바꾸므로, 그 전에 연 ZipFile 은 옛 내용을 계속 읽는다(기기의 libcore 에서 확인 — [ADR-0222](../../Decisions/ADR-0222-획본문LOD의이진부호와무압축항목.md)의 전제). 그래서 저장 · 이름 변경 · 복구 기록이 파일을 바꾸는 동안 같은 파일을 연 다른 세션(Library PDF · 다른 편집 세션 · 복구 세션)의 읽기는 바꾸기 전 내용으로 끝난다 | `app/src/test/java/com/starpiece/typen/data/library/LibrarySessionWiringTest.kt:libraryPdf_overlappingAnEditorSave_readsThePreReplacementContent` · `app/src/androidTest/java/com/starpiece/typen/data/serializer/typen/ZipPlatformBehaviorTest.kt` |
| INV-ST15 | **저장은 메모리 원본을 새로 부호화하고, 메모리에 없는 원본만 옛 항목 바이트를 옮긴다.** 원본 출처(`originOf`)가 메모리면(고정 · 상주) 부호화해 쓰고, 컨테이너에만 있으면 그 항목(이미지) · 레코드(획) 바이트를 해석 없이 옮긴다 — 옮긴 이미지 항목은 받는 쪽 ZIP 의 CRC 와 SHA-256 누적이 손상을 잡는다([ADR-0224](../../Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md)). 옮기기가 실패하면 저장이 실패하고 목적지는 바뀌지 않는다(INV-ST3) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/TypenV3Writer.kt:write` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:originOf` · `app/src/test/java/com/starpiece/typen/data/library/LibrarySessionWiringTest.kt:rename_rewritesBodyEntriesByteForByte` |
| INV-ST16 | **연 문서를 돌려주지 못하면 닫는다.** 문서 저장소는 열기 뒤 관계 불변식 재검증이 실패하거나, 연 뒤 호출자 취소로 돌려줄 값이 버려지면 연 문서를 닫고 던진다 — 3.0 세션의 열린 핸들을 남기지 않는다. reader 도 열린 ZipFile 을 연 뒤 검증이 실패하면 닫고 던진다 | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:openDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/TypenV3Reader.kt:read` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepositoryFailureClassificationTest.kt` |
| INV-ST17 | **위치 조회는 핸들 대여를 함께 시작한다.** 세션 본문 저장소가 원본의 컨테이너 위치(세션 · 항목)를 구할 때, 위치를 구하는 저장소 잠금 안에서 그 세션의 대여(`ContainerSession.lease`)를 시작하고 항목을 다 읽은 뒤 놓는다. 재결선은 같은 잠금 안에서 세션을 바꾸고 옛 세션 닫기는 잠금 밖에서 하므로, 위치를 받은 읽기는 옛 세션을 대여한 채 끝까지 읽거나(INV-ST14 — 저장된 키는 같은 원본이다) 새 세션에서 찾는다 — 닫힌 세션을 위치로 받는 경합이 없다. 대여는 진행 중 읽기 수를 늘리고, 닫기 요청 뒤 마지막 대여 · 읽기가 끝날 때 핸들이 닫힌다. 핸들이 이미 닫혔으면(닫기 요청 + 대여 · 읽기 0) 대여를 거절한다 | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:lease` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:rebindTo` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSessionLeaseTest.kt` |
| INV-ST18 | **컨테이너 원본을 상주로 남기는 것은 편집 세션의 `load` 뿐이고, 내리는 것은 `evictExcept` 다.** 편집 세션 저장소에서 `require` · `verify` · 저장의 출처 조회(`originOf`) · 끌어올림의 읽기는 상주 맵에 넣지 않는다 — 남기지 않는 읽기는 대신 마지막으로 읽은 본문 항목 하나를 둬 같은 항목의 다음 획을 다시 읽지 않는다(축출된 페이지를 획마다 저장 · PDF 로 읽을 때 항목은 한 번). `evictExcept(keep)` 는 상주 맵에서만 지우고 고정 맵은 건드리지 않으며 내린 수를 돌려준다. 무게 조회(`weightOf` · `pinnedBytes`)는 원본을 읽지 않고 핸들도 빌리지 않는다 — 컨테이너에만 있는 획은 그 페이지 본문 항목 크기 × `STROKE_ENTRY_MEMORY_FACTOR` ÷ 그 항목의 획 수, 이미지는 항목 크기이고, 항목 크기는 세션 색인이 세션을 만들 때 중앙 디렉터리에서 읽어 둔 값이다(§13.1). 마지막 보유가 닫혀 세션이 없으면 무게를 모르는 키(`NONE`)로 둔다 | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:require` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:evictExcept` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:weightOf` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStoreRetentionTest.kt` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStoreResidencyTest.kt` |

---

## 4. 예외 모델 [계약]

코드 대응(대표 앵커 — 문서 예외 계층 · 문서 저장소의 매핑): `app/src/main/java/com/starpiece/typen/document/DocumentException.kt:DocumentException` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:LocalDocumentRepository`

### 4.1 이 모듈이 던지는 예외 [계약]

문서 예외는 모두 `Exception` 의 하위이며 표준 입출력 예외의 하위가 아니다. 결과 타입(`Result`)은 쓰지 않는다 — 실패는 예외로만 나간다.

| 예외 | 이 모듈에서의 뜻 | 원인 보존 |
|---|---|---|
| `FileNotFoundException` (도메인) | 로드 · 삭제의 대상 파일이 없다 — 존재 확인, 또는 파일 연산의 `NotFound` | 원인을 받지 않는다 |
| `IOException` (도메인) | 파일 연산의 `Failed`(부모 디렉터리 생성 · 쓰기 · 동기화 · 이동 · 읽기 · 삭제 — 쓰기 · 동기화는 공간 부족이 아닐 때, INV-ST10), 그리고 문서 저장소가 분류하지 못한 나머지 | 다른 예외를 감쌀 때 보존 — 파일 연산 예외에서 바꿀 때는 그 아래의 원래 원인 |
| `InsufficientStorageException` | 파일 연산의 `NoSpace` — 원자 쓰기의 쓰기 · 동기화가 공간 부족으로 실패했다고 판별됨(INV-ST10) | 보존 — 판별한 표준 입출력 예외 |
| `InvalidDocumentException` | 저장 전 관계 불변식 위반, 또는 로드 반환 전 재검증 위반 | 보존 — `DomainInvariantViolation` |
| `SerializationException` (도메인) | 직렬화 실패, 그리고 원자 쓰기 도중 writer 가 던진 런타임 예외(§4.2) — 입출력 실패는 포함하지 않는다 | 보존 |
| `DeserializationException` | `document.json` 해석 실패, 그리고 읽기 단계에서 난 그 밖의 예외 전부(§4.2) | 보존 |
| `InvalidTypenFormatException` | 첫 항목 검사 실패 — 사유 4종(ZIP 아님 · 빈 파일 · mimetype 항목 누락 · mimetype 내용 불일치). 2.x 역직렬화는 "ZIP 아님" 을 내지 않는다 — 그 사유는 magic 판정(`verifyMagic` — 3.0 열기 · Import 검사 게이트)과 스테이징 복사의 앞부분 판정만 낸다(§7.1 · §9) | magic 판정의 ZIP 해석 실패만 원인을 담는다 |
| `CorruptedContainerException` | 컨테이너 손상 — ZIP 항목 해석 실패 · 잘림 · 압축 해제 실패, manifest 부재 · 해석 실패, 필수 part 부재 · 체크섬 불일치(체크섬 없는 항목 포함), `document.json` 부재, 참조된 이미지 항목 부재, 3.0 의 레코드 부호 손상(매직 · 판 · 길이) · 같은 원본 키 이름의 획 둘 · LOD 없는 획, 중앙 디렉터리를 읽지 못한 3.0 파일 | 해석 실패 · 잘림 · 압축 해제 실패에서만 원인을 담는다 |
| `UnsupportedFormatVersionException` | manifest 형식 버전의 major 가 앱이 읽는 판(2 · 3 · 4) 밖이다 | 원인 없음 |
| `InputTooLargeException` | 외부 입력이 앱이 메모리에 올릴 수 없는 크기라 거부됨 — Import 검사 게이트만 던진다(§9, 상한 종류는 `limit`). reader 는 던지지 않는다 | 원인 없음 |

3.0 의 본문 항목은 열기가 읽지 않으므로 그 손상은 열기의 예외가 아니다 — 그 원본을 읽을 때 `BodyUnavailableException`(Domain 예외 — 문서 예외 계층 밖, 원인 `CorruptedContainerException`)으로 난다(INV-ST12). 저장의 writer 가 원본을 얻지 못할 때도 같은 예외이며, 문서 저장소는 그것을 writer 의 런타임 예외로 `SerializationException` 에 감싼다(§4.2).

역직렬화는 도메인 불변식 위반(`DomainInvariantViolation`)을 감싸지 않고 던진다 — `document.json` 을 모델로 만드는 시점의 단일 인스턴스 검사(§7.1 의 7)와 표준 읽기 마지막 단계의 관계 불변식 검증(§7.1 의 9) 두 곳에서 난다. 이것은 문서 예외가 아니며, 문서 저장소가 `DeserializationException` 으로 감싸 원인 사슬에 남긴다(§4.2).

코드 대응: `app/src/main/java/com/starpiece/typen/document/DocumentException.kt:IOException` · `app/src/main/java/com/starpiece/typen/document/DocumentException.kt:InsufficientStorageException` · `app/src/main/java/com/starpiece/typen/document/DocumentException.kt:DeserializationException` · `app/src/main/java/com/starpiece/typen/document/TypenException.kt:CorruptedContainerException` · `app/src/main/java/com/starpiece/typen/document/TypenException.kt:UnsupportedFormatVersionException`

### 4.2 단계별 매핑 [계약]

**파일 연산** — 파일 연산(`files` 모듈)은 문서 예외를 모르고 자기 예외만 낸다.

| 연산 | 조건 | 나가는 예외 |
|---|---|---|
| 원자 쓰기 | 목적지 부모 디렉터리를 만들 수 없다 | `FileOperationException.Failed` |
| | 임시 파일 열기 · writer · flush · 동기화에서 난 표준 입출력 예외 | 공간 부족으로 판별되면 `NoSpace`, 아니면 `Failed` (INV-ST10) |
| | writer 가 던진 문서 예외 · 런타임 예외 | 그대로 |
| | 이동 실패(표준 입출력 예외) | `Failed` |
| 파일 읽기 | 파일이 없다 | `NotFound` |
| | 일반 파일이 아니다 | `Failed` |
| | reader 안의 표준 `FileNotFoundException` | `NotFound` |
| | reader 안의 그 밖의 표준 입출력 예외 | `Failed` |
| | 그 밖의 예외(reader 가 던진 문서 예외 · 도메인 불변식 위반 · 런타임 예외) | 그대로 |
| 삭제 | 파일이 없다 | `NotFound` |
| | 일반 파일이 아니다 · 삭제가 거부됐다 · 그 밖의 예외 | `Failed` |

**파일 연산 예외 → 문서 예외** — 규칙은 `DocumentException.fromFileFailure` 한 곳이다: `NotFound` → 도메인 `FileNotFoundException`, `NoSpace` → `InsufficientStorageException`, `Failed` → 도메인 `IOException`. 문서 저장소의 세 연산과 Library 가져오기(스테이징 복사)가 이 규칙을 쓴다.

**문서 저장소**

| 연산 | 받은 예외 · 조건 | 호출자가 받는 예외 |
|---|---|---|
| 로드 (편집 세션 · 단발 연산 공통) | 존재 확인에서 파일이 없다 | `FileNotFoundException` |
| | 파일 읽기의 파일 연산 예외 | 문서 예외로 바꾼다(위 규칙) |
| | 파일 읽기의 `DeserializationException` · 도메인 `FileNotFoundException` · 도메인 `IOException` (reader 가 던진 것) | 그대로 |
| | 파일 읽기의 그 밖의 예외 — `InvalidTypenFormatException` · `CorruptedContainerException` · `UnsupportedFormatVersionException` · 도메인 불변식 위반 | `DeserializationException` |
| | 반환 전 재검증 위반 | 연 문서를 닫고 `InvalidDocumentException` — 현행 직렬화기에서는 도달하지 않는다(INV-ST16) |
| | 그 밖 | 도메인 `IOException` |
| 저장 | 저장 전 검증 위반 | `InvalidDocumentException` (파일 무접촉) |
| | 원자 쓰기의 파일 연산 예외 — `NoSpace` · `Failed` | 문서 예외로 바꾼다(위 규칙) — `InsufficientStorageException` · 도메인 `IOException` |
| | 원자 쓰기의 `SerializationException` · `InsufficientStorageException` · 도메인 `IOException` (writer 가 던진 것) | 그대로 |
| | 원자 쓰기의 표준 입출력 예외(파일 포트 계약 밖 구현에 대한 방어 — `LocalFileManager` 결선에서는 도달하지 않는다) | 도메인 `IOException` |
| | 원자 쓰기의 그 밖의 예외 — writer 의 런타임 예외 | `SerializationException` |
| | 그 밖 | 도메인 `IOException` |
| 삭제 | 존재 확인에서 파일이 없다 | `FileNotFoundException` |
| | 삭제의 파일 연산 예외 — `NotFound` · `Failed` | 문서 예외로 바꾼다(위 규칙) — 도메인 `FileNotFoundException` · `IOException` |
| | 그 밖 | 도메인 `IOException` |

세 연산 모두 어느 단계에서 관측된 취소든 위 표의 문서 예외로 바꾸지 않고 취소 그대로 전파한다(INV-ST11 · §4.3). 저장 실패의 분류는 원인을 따른다 — 쓰기 · 동기화 단계의 입출력 실패는 공간 부족이면 `InsufficientStorageException`, 아니면 도메인 `IOException` 이고(INV-ST10 — 원자 쓰기가 가른 `NoSpace` · `Failed` 를 문서 저장소가 바꾼다), `SerializationException` 은 직렬화기 자신의 직렬화 실패와 writer 의 런타임 예외에만 쓰인다. 직렬화기 자신은 kotlinx 직렬화 실패만 도메인 `SerializationException` 으로 감싸고 스트림 쓰기 실패는 표준 입출력 예외로 그대로 둔다 — 원자 쓰기가 그것을 분류한다.

코드 대응: `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:writeAtomic` · `app/src/main/java/com/starpiece/typen/files/StorageFailureClassifier.kt:classifyWrite` · `app/src/main/java/com/starpiece/typen/document/DocumentException.kt:fromFileFailure` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:readFile` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:deleteFile` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:openDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:deleteDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:serialize`

### 4.3 원인 보존 · 메시지 · 취소 [계약]

**원인 보존** — 감싸는 예외는 원래 예외를 원인 사슬에 담는다. 로드에서 난 도메인 불변식 위반은 `DeserializationException` 의 원인 사슬에 남고, Editor 진입 호스트가 그 사슬로 실패를 분류하고 진단 코드(불변식 ID 포함)를 만들어 표시한다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9.2). 이 사슬이 끊기면 로드 실패 분류 · 진단이 조용히 사라진다. 파일 연산 예외를 문서 예외로 바꿀 때는 파일 연산 예외를 사슬에 넣지 않고 그 아래의 원래 원인(공간 부족을 판별한 표준 입출력 예외 등)을 원인으로 둔다 — 진단 코드가 파일 연산의 자리와 무관하게 같다([ADR-0328](../../Decisions/ADR-0328-줄바꿈은문서레이아웃에화면기하는viewport모듈에파일연산은files모듈에둔다.md)).

**메시지** — 파일 연산과 문서 저장소가 만드는 메시지는 진단용 영문이며 절대 경로나 문서 식별자를 담는다. 컨테이너 해석 단계의 메시지는 한국어 진단 문장이다. 어느 쪽도 사용자 문면이 아니다 — 사용자 문면은 호출자가 예외 **타입**으로 고르고, 메시지는 로그에만 남는다(§1.2 · [ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md)).

**진단 코드** — 사용자 표면에 실패 단서를 실을 때는 예외 메시지 대신 진단 코드를 쓴다. 진단 코드(`failureDiagnosticCode`)는 원인 사슬의 앞에서부터 최대 4원소를, 같은 인스턴스를 두 번 지나지 않게 따라가며 각 원소를 도메인 불변식 위반이면 그 불변식 ID, 아니면 클래스 단순 이름(이름 없는 익명 클래스는 건너뜀)으로 바꿔 ` ← ` 로 이은 문자열이고 120자에서 자른다(예: `IOException ← ErrnoException`, `DeserializationException ← I-PP3`). **예외 메시지는 읽지 않는다** — 절대 경로 · 문서 식별자가 사용자 표면에 섞이지 않게 구조로 막는다. 실을 원소가 없으면 진단 코드가 없다. 진단 코드는 이 모듈이 던지는 예외 계층(Document Model 소유)과 같은 자리에 정의되며, 저장 실패 원인([Library Spec](../library/library-spec.md) §12 실패 분류)과 로드 실패 문면([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9.2)이 쓴다.

**취소** — 이 모듈은 디스패처 전환 경계에서만 취소를 관측한다(§5.2). 문서 저장소의 광역 예외 처리는 취소를 먼저 그대로 다시 던지므로, 연산 안 어느 디스패처 전환에서 관측된 취소든 호출자에게 취소로 도착한다(INV-ST11) — 문서 예외로 바뀌지 않는다. 빈 문서 생성도 취소를 그대로 전파한다. 로드가 문서를 연 뒤 복귀에서 취소가 관측되면 돌려줄 값이 버려지므로, 연 문서를 그 자리에서 닫고 취소를 던진다(INV-ST16).

원자 쓰기 블록은 정지점이 없어 도중의 취소 요청이 직렬화 · 동기화 · 이동을 멈추지 않는다 — 그래서 원자 쓰기의 복귀에서 관측된 취소는 목적지 교체까지 끝난 뒤일 수 있고, 그 경우 파일은 새 내용으로 바뀌었는데 호출자는 취소를 받는다. 호출자는 이 취소를 "저장하지 않았다" 로 다룬다(§4.4) — 파일 내용과 어긋나지 않는 이유는 그 호출자가 같은 내용을 다음 저장에서 다시 쓰기 때문이다.

귀결 — 자동 저장 컨트롤러는 취소를 받으면 저장 시도를 "저장하지 않음" 으로 되돌리고 실패로 기록하지 않으며([Editor Spec](../editor/editor-spec.md) §12.3), Library 의 썸네일 확보는 본문 로드 중 취소를 생성 실패가 아니라 취소로 전파한다([Library Spec](../library/library-spec.md) §10.4). 다시 시도하는 주체가 없는 Library 변경 연산은 첫 영속 쓰기부터 취소에 면역이다 — 그 처분은 Library 저장소가 소유한다(LIB-INV13 · [ADR-0191](../../Decisions/ADR-0191-Library변경연산의영속구간취소면역.md)).

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:openDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:deleteDocument` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepositoryTest.kt:openDocument_invariantViolation_wrapsAsDeserializationExceptionPreservingCause` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepositoryFailureClassificationTest.kt:openDocument_cancelledDuringRead_propagatesCancellation` · `app/src/main/java/com/starpiece/typen/document/DocumentException.kt:failureDiagnosticCode` · `app/src/main/java/com/starpiece/typen/application/autosave/AutoSaveController.kt:saveOnce`

### 4.4 취소된 저장 시도의 처분 [계약]

취소된 저장 시도는 실패로 기록되지 않고 "저장하지 않았다" 로 되돌린다 — [ADR-0052](../../Decisions/ADR-0052-저장경로의취소면역구간.md) Decision Outcome 의 "저장 시도 자체는 여전히 취소 가능하며(취소된 시도는 '저장하지 않았다' 로 되돌린다)" 가 이 의도의 확정 출처다. 이 모듈에서는 문서 저장소가 연산 도중 관측한 취소를 문서 예외로 바꾸지 않고 취소로 호출자에게 넘겨(INV-ST11) 이 의도가 성립한다 — 실 저장 스택을 낀 자동 저장 루프의 쓰기 중 취소가 실패 마커 · 복구 사이드카를 남기지 않는 것이 가드로 고정돼 있다.

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:saveDocument` · `app/src/test/java/com/starpiece/typen/application/autosave/AutoSaveRealRepositoryCancellationTest.kt:loopSaveCancelledDuringWrite_recordsNoFailure`

---

## 5. 스레딩과 호출자 직렬화 [계약]

코드 대응(대표 앵커 — 디스패처 전환 지점): `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:LocalDocumentRepository` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:LocalFileManager`

### 5.1 디스패처 [계약]

이 모듈의 연산은 호출 스레드를 가리지 않는다 — 비동기 연산은 안에서 디스패처를 바꾸므로 Main 에서 불러도 되며, 그동안 호출 코루틴은 정지한다.

| 연산 | 실행 위치 |
|---|---|
| 빈 문서 생성 | Default 로 전환 |
| 문서 저장소의 로드 · 저장 · 삭제 | IO 로 전환 |
| 파일 연산 5종 (원자 교체 이동 포함) | 각자 IO 로 전환 — 문서 저장소 안에서 부르면 같은 디스패처로의 중첩 전환이다 |
| 직렬화 · 열기 · 복구 읽기 · 형식 식별 · Import 검사 게이트 | 동기 — 부른 스레드에서 끝까지 돈다. 이 모듈 안에서는 원자 쓰기 · 파일 읽기의 IO 블록 안에서 돈다. Import 검사 게이트는 Library 저장소가 IO 로 전환해 부른다 |
| 세션 본문 저장소의 컨테이너 읽기(`require` · `load` · `verify` · `pinRetainedOutside`) | IO 로 전환 — 메모리에 있으면 전환 없이 돌려준다. `originOf` · `rebindTo` 는 동기다(쓰기 · 저장소 잠금 안에서 부른다 — §13.3). `evictExcept` · `weightOf` · `pinnedBytes` · `residencyGeneration` 은 IO 없는 동기다(맵 조작 · 세션 색인에 읽어 둔 항목 크기 · 잠금 안 횟수 — INV-ST18 · §13.2) |
| 원자 쓰기 안의 원자 교체 | 동기 — 원자 쓰기의 IO 블록 안에서 돈다. 썸네일 교체는 파일 연산 `moveReplacing` 이 IO 로 전환한다([Library Spec](../library/library-spec.md) §10.3) |

직렬화기는 상태를 갖지 않는다 — 보유하는 것은 JSON 설정 · 이미지 LOD 인코더(상태 없음)와 그것으로 만든 2.x reader · 3.0 reader · 3.0 writer 뿐이며, 앱 수명 단일 인스턴스를 동시 호출이 공유한다. 쓰기용 · 읽기용 JSON 은 원본 출처 · 읽기 지역 키 표 · 항목 접근을 쥐므로 호출마다 지역 값으로 만든다(§8.1). 세션 본문 저장소는 상태를 가지며(원본 맵 · 보유 계수 · 쥔 컨테이너) 자체 잠금으로 동시 호출을 직렬화한다(§13.2).

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:createDocument` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:writeAtomic` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:createDefaultJson` · `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule`

### 5.2 정지점과 취소 관측 [계약]

문서 저장소 연산의 정지점은 바깥 디스패처 전환과, 그 안에서 부르는 파일 연산의 디스패처 전환뿐이다. 원자 쓰기의 writer 와 파일 읽기의 reader 는 일반 함수라서, 한 번 시작한 직렬화 · 역직렬화 · 동기화 · 이동은 취소 요청과 무관하게 끝까지 돈다. 취소는 각 디스패처 전환의 진입과 복귀에서 관측된다 — 복귀 시점에는 블록이 정상 완주했어도 그 사이 취소 요청이 있었다면 전환은 취소 예외로 끝난다. 관측된 취소는 문서 예외로 바뀌지 않고 취소로 호출자에게 도착한다(§4.3 · INV-ST11).

코드 대응: `app/src/main/java/com/starpiece/typen/files/FileManager.kt:writeAtomic` · `app/src/main/java/com/starpiece/typen/files/FileManager.kt:readFile` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:saveDocument`

### 5.3 호출자 직렬화 [계약]

이 모듈에는 잠금이 없다. 같은 목적지로의 원자 쓰기가 겹치면 각자 다른 임시 파일에 쓰고 각자 목적지를 교체하므로 마지막 이동이 이긴다 — 읽는 쪽은 어느 쓰기의 온전한 내용만 본다(INV-ST1). 같은 문서의 저장끼리 순서를 맞추는 것과 저장 · 삭제 · 이름 변경이 겹치지 않게 하는 것은 호출자 몫이다 — 편집 저장끼리는 자동 저장 컨트롤러의 저장 잠금이([Editor Spec](../editor/editor-spec.md) §12.1), 편집 저장과 Library 연산은 Library 저장소의 잠금 하나가 직렬화한다(편집 저장의 본문 쓰기도 그 잠금 안 — [Library Spec](../library/library-spec.md) §10.1 · §10.2 · LIB-INV15).

코드 대응: `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:newTmpFile` · `app/src/main/java/com/starpiece/typen/application/autosave/AutoSaveController.kt:saveOnce` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:mutex`

---

## 6. 원자적 쓰기 경로 목록 [계약]

코드 대응(대표 앵커 — 원자 쓰기 · 원자 교체): `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:writeAtomic` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:moveReplacing`

### 6.1 원자 쓰기의 절차 [계약]

1. IO 로 전환한다.
2. 목적지 부모 디렉터리가 없으면 만든다 — 만들지 못하면 `FileOperationException.Failed`.
3. 임시 파일 `cacheDir/typen-tmp/{UUID}.tmp` 를 발급한다(디렉터리가 없으면 만든다).
4. 임시 파일에 출력 스트림을 열어 writer 를 부르고, writer 가 돌아오면 flush 와 파일 내용 동기화를 한 뒤 스트림을 닫는다(INV-ST2).
5. 4 에서 난 표준 입출력 예외를 `NoSpace` / `Failed` 로 분류해 던진다(INV-ST10). 여유 공간은 따로 조회하지 않는다.
6. 임시 파일을 목적지로 원자 교체한다(INV-ST1). 이동 실패는 `Failed` 로 감싼다.
7. 6 이 성공하지 않은 모든 경로에서 임시 파일 삭제를 시도한다(INV-ST3).

코드 대응: `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:writeAtomic` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:newTmpFile` · `app/src/test/java/com/starpiece/typen/files/adapter/local/LocalFileManagerTest.kt:writeAtomic_path_createsParentDirectoryAutomatically`

### 6.2 원자 쓰기의 소비자 [계약]

아래가 원자 쓰기의 생산 코드 호출 전부다. 모두 INV-ST1 ~ INV-ST3 의 보장을 받는다.

| 소비자 | 목적지 | writer 가 쓰는 것 | 정본 |
|---|---|---|---|
| 문서 저장소의 저장 — 문서 생성 · 편집 저장 · 이름 변경의 본문 쓰기가 모두 이 경로다 | `filesDir/library/{id}.typen` | 직렬화기 출력(검증 뒤) | §1.3 · [Library Spec](../library/library-spec.md) §2.3 |
| Import 등재 쓰기 | `filesDir/library/{새 id}.typen` | 스테이징 파일을 연 문서를 현행 형식으로 다시 쓴 바이트 — 문서 저장소의 저장(위 편집 저장과 같은 직렬화). 원본은 스테이징 컨테이너에서 옮겨 쓴다 | [Library Spec](../library/library-spec.md) §7.1 |
| 인덱스 저장 | `filesDir/library/library_index.json` | 인덱스 JSON | [Library Spec](../library/library-spec.md) §5.1 |
| 저장 실패 마커 기록 | `filesDir/library/{id}.typen.savefail` | 마커 JSON | [Library Spec](../library/library-spec.md) §9.1 |
| 복구 사이드카 기록 | `filesDir/library/recovery/{id}.typen.recovery` · `{id}.typen.recovery-meta` | payload 는 직렬화기 출력(검증 없음 — INV-ST4), meta 는 JSON — 원자 쓰기 두 번 | [Library Spec](../library/library-spec.md) §9.2 |
| 뷰포트 앵커 기록 | `filesDir/library/{id}.typen.viewport` | 앵커 JSON | [Library Spec](../library/library-spec.md) §15.2 |
| 페이지 배열 축 기록 | `filesDir/library/{id}.typen.pageflow` | 축 JSON | [Library Spec](../library/library-spec.md) §16.2 |

같은 원자 쓰기와 같은 직렬화기를 쓰므로, 저장 매체에 원인이 있는 실패(공간 부족 등)와 직렬화 단계의 실패는 뒤이은 복구 사이드카 기록에서도 같이 일어날 수 있다.

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:importFromStream` · `app/src/main/java/com/starpiece/typen/data/library/index/LibraryIndexStore.kt:save` · `app/src/main/java/com/starpiece/typen/data/library/MarkerFileSaveFailureStore.kt:record` · `app/src/main/java/com/starpiece/typen/data/library/SidecarRecoverySnapshotStore.kt:record` · `app/src/main/java/com/starpiece/typen/data/library/SidecarViewportAnchorStore.kt:write` · `app/src/main/java/com/starpiece/typen/data/library/SidecarPageFlowAxisStore.kt:write`

### 6.3 원자 교체만 쓰는 경로 [계약]

썸네일은 원자 쓰기를 거치지 않는다 — 썸네일 생성기가 `cacheDir/library/thumbnails/{id}.webp.tmp` 에 직접 부호화해 쓴 뒤, Library 저장소의 썸네일 수명 부품이 원자 교체(`FileManager.moveReplacing`)로 `{id}.webp` 를 바꾼다. 동기화가 없어 내구성 보장(INV-ST2)은 없고, 교체 실패는 그 부품이 흡수한다. 썸네일은 사라지면 다시 만드는 파생 데이터다([Library Spec](../library/library-spec.md) §6.3 · §6.4).

코드 대응: `app/src/main/java/com/starpiece/typen/data/library/thumbnail/LibraryThumbnailLifecycle.kt:generate` · `app/src/main/java/com/starpiece/typen/files/FileManager.kt:moveReplacing`

### 6.4 원자 쓰기를 거치지 않는 파일 쓰기 [계약]

다음 쓰기는 이 모듈의 원자 쓰기 · 원자 교체를 쓰지 않는다 — Import 스테이징 파일로의 입력 복사([Library Spec](../library/library-spec.md) §7.1), 사용자가 고른 외부 위치로의 `.typen` 내보내기 바이트 복사([Library Spec](../library/library-spec.md) §8.1), PDF 출력([Export Spec](../export/export-spec.md) §5), 사용자 설정 파일 쓰기(DataStore 자체 쓰기 경로 — 파일 규칙은 [사용자 설정 Spec](../preferences/preferences-spec.md) §5, 내구 보장 등급은 [Overview](../../Overview.md) §5.5).

코드 대응: `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:importFromStream` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:exportToStream` · `app/src/main/java/com/starpiece/typen/domain/export/PdfExporter.kt:export` · `app/src/main/java/com/starpiece/typen/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore`

---

## 7. 로드 파이프라인 [계약]

코드 대응(대표 앵커 — 판 분기 · 두 reader): `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:open` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/TypenV3Reader.kt:TypenV3Reader` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v2/TypenV2Reader.kt:TypenV2Reader`

### 7.1 단계 [계약]

문서 저장소의 로드는 아래 순서로 돈다. 3 이하는 직렬화기 안의 단계이며, 여기서 난 예외는 문서 저장소가 §4.2 대로 사상한다. 각 단계가 검사하는 wire 규칙의 정본은 [.typen 형식 Spec](../file-format/file-format-spec.md) §3 ~ §9 · §16 · §17 이다.

| # | 단계 | 실패 |
|---|---|---|
| 1 | (문서 저장소) IO 로 전환하고 파일 존재를 확인한다 | 없으면 `FileNotFoundException` |
| 2 | (파일 연산) 일반 파일인지 확인하고 reader 에 파일을 넘긴다 | 일반 파일이 아니면 도메인 `IOException` |
| 3 | (판 분기) 파일을 ZipFile 로 열어 중앙 디렉터리로 manifest 를 읽고 그 형식 버전의 Major 로 reader 를 고른다 — 3 · 4 면 3.0 컨테이너 reader(4a ~ — Major 집합은 `TypenV3Reader.MAJORS` 하나), 2 이면 핸들을 닫고 2.x reader(4b ~), 그 밖이면 닫고 거부. ZIP 으로 열 수 없거나 manifest 가 없거나 해석되지 않으면 2.x 순차 reader 에 넘겨 그 분류(빈 파일 · mimetype 누락 · 손상)를 받는다 | Major 가 2 · 3 · 4 밖 → `UnsupportedFormatVersionException` |
| 4a | (3.0) 첫 항목을 magic 판정(`verifyMagic`)으로 확인한다(ZIP 헤더 · 첫 항목 `mimetype` 이름 · 내용). manifest 의 필수 part 가 모두 있는지 본다 | 첫 항목 검사 실패 → `InvalidTypenFormatException`. 필수 part 없음 → `CorruptedContainerException` |
| 5a | (3.0) 획 LOD 항목(`pages/{pageId}/lod`)을 모두 검증 읽기(SHA-256)로 읽어 획 원본 키 이름 → LOD 표를 만든다 | 체크섬 불일치 · 체크섬 없음 · 레코드 부호 손상 · 같은 키의 LOD 둘 → `CorruptedContainerException` |
| 6a | (3.0) `document.json` 을 검증 읽기로 읽어 문서로 해석한다 — 획은 원본 키 이름을 읽기 지역 키 표로 키로 바꾸고 5a 의 LOD 를 단다, 이미지는 media 항목 존재를 확인하고 키를 공유하며 이미지 LOD 항목(있으면)을 키당 한 번 검증 읽기로 읽는다. 이어 겹침 층 관용 정규화 | 해석 실패(모르는 갈래 포함) → `DeserializationException`. 같은 원본 키 이름의 획 둘 · LOD 없는 획 · media 항목 없음 → `CorruptedContainerException`. 단일 인스턴스 검사 위반 → `DomainInvariantViolation` |
| 7a | (3.0, 표준 읽기만) 관계 불변식을 검증한다 | `DomainInvariantViolation` — 감싸지 않는다 |
| 8a | (3.0) 구조로 항목 색인을 만들어 세션을 열고, 문서의 모든 원본 키를 컨테이너 출처로 등록한 세션 본문 저장소(편집 세션 · 단발 연산 — 열기 방식대로)를 돌려준다. 본문 항목은 읽지 않는다(INV-ST12). 4a ~ 7a 가 실패하면 연 ZipFile 을 닫고 던진다(INV-ST16) | — |
| 4b | (2.x) 앞 4 바이트로 길이를 확인한 뒤 ZIP 항목을 끝까지 차례로 읽어 이름 → 바이트 맵에 모두 담는다(§9). 첫 항목은 이름이 `mimetype` 이고 내용(끝 개행 제외)이 vendor MIME 과 같아야 한다 | 4 바이트 미만 → `InvalidTypenFormatException`(빈 파일). 첫 항목 이름 다름 · 항목 없음 → 같은 예외(mimetype 항목 누락). 내용 다름 → 같은 예외(mimetype 내용 불일치). ZIP 항목 해석 실패 · 잘림 → `CorruptedContainerException` |
| 5b | (2.x) manifest 를 해석하고 Major 가 2 인지 본다 | 없음 · 해석 실패 → `CorruptedContainerException`. Major 3 · 4(중앙 디렉터리를 읽지 못한 3.0 컨테이너) → `CorruptedContainerException`. 그 밖 → `UnsupportedFormatVersionException` |
| 6b | (2.x) manifest 가 나열한 part 마다 존재와 SHA-256 을 검사한다 — 필수 part 가 없으면 실패, 선택 part 가 없으면 건너뛴다. 나열되지 않은 항목은 검사하지 않는다 | `CorruptedContainerException` |
| 7b | (2.x) 메모리 본문 저장소를 만들고 `document.json` 을 문서로 해석한 뒤 겹침 층 관용 정규화를 적용한다. 해석이 획마다 점을 원본으로 고정하고 획 LOD 를, 이미지 참조 키마다 media 항목 바이트를 원본으로 고정하고 이미지 LOD 를 만든다(§8.3) | 항목 없음 · 이미지 참조 키의 media 항목 없음 → `CorruptedContainerException`. 해석 실패 · 획 점의 원점 기준 상대 좌표가 `Long` 또는 `Int` 를 넘음 → `DeserializationException`. 단일 인스턴스 검사 위반 → `DomainInvariantViolation` |
| 8b | (2.x, 표준 읽기만) 관계 불변식을 검증한다 — 7b · 8b 가 실패하면 저장소를 닫고 던진다 | `DomainInvariantViolation` — 감싸지 않는다 |
| 9 | (파일 연산) 문서와 본문 저장소를 돌려준다 | 직렬화기에서 난 표준 입출력 예외는 도메인 예외로(§4.2) |
| 10 | (문서 저장소) 관계 불변식을 한 번 더 검증하고 `OpenedDocument` 로 돌려준다 | 연 문서를 닫고 `InvalidDocumentException` — 현행 직렬화기에서는 7a · 8b 가 먼저 실패하므로 도달하지 않는다 |

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:openCommon` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:probeManifest` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/TypenV3Reader.kt:read` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/OverlayWireV3Serializer.kt:Reader` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v2/TypenV2Reader.kt:read` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v2/TypenV2Reader.kt:readAllEntries` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v2/TypenV2Reader.kt:verifyChecksums` · `app/src/main/java/com/starpiece/typen/document/TypenManifest.kt:parse` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:openDocument`

### 7.2 표준 읽기와 복구 읽기 [계약]

표준 읽기(`open`)와 복구 읽기(`openForRecovery`)는 판 분기 · 두 reader 를 공유하고, 복구 읽기만 관계 불변식 검증(7a · 8b)을 건너뛴다 — 모델 생성 시점의 단일 인스턴스 검사는 복구 읽기에서도 그대로 적용된다. 표준 읽기의 생산 호출자는 문서 저장소 하나이고, 복구 읽기의 생산 호출자는 복구 사이드카 저장소 하나다(INV-ST4). 복구 읽기는 열기 방식을 받는다(기본 편집 세션) — 복구 사이드카 저장소는 단발 연산으로 열어 전 원본을 읽어 본문 항목까지 검증한 뒤(INV-ST12 — 손상 payload 판정) 편집 세션으로 다시 열어 원본을 올리지 않은 채 돌려준다. 원본을 올리는 것은 받는 쪽(편집 세션의 원본 상주 관리자 — [Editor Spec](../editor/editor-spec.md) §33)이다([Library Spec](../library/library-spec.md) §9.2). 복구 읽기는 문서 저장소를 거치지 않으므로 1 · 10 과 §4.2 의 문서 저장소 사상이 없다 — 복구 사이드카 저장소가 파일 읽기로 직접 부르고 실패를 스스로 처리한다. 복구 읽기가 생략하는 검증의 wire 수준 의미는 [.typen 형식 Spec](../file-format/file-format-spec.md) §9.3 이 규정한다.

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:open` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:openForRecovery` · `app/src/main/java/com/starpiece/typen/data/library/SidecarRecoverySnapshotStore.kt:readDocument`

### 7.3 로드가 하지 않는 것 [계약]

- **파일을 다시 쓰지 않는다.** 겹침 층 정규화 결과는 메모리 안에만 있고, 파일에 실리는 것은 그 문서를 다시 저장하는 쓰기뿐이다([ADR-0132](../../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) · [ADR-0126](../../Decisions/ADR-0126-구문서의로드재레이아웃자동흡수와앱내무고지.md)). 2.x · 3.x · 4.0 파일도 열기만으로는 현행 형식(4.1)으로 바뀌지 않는다 — 다음 저장이 4.1 을 쓴다.
- **재-layout 을 하지 않는다.** 파일에 저장된 line 경계와 `flowRange` 는 그대로 문서에 담겨 나가며, 재-layout 은 문서를 받은 쪽의 진입점이 한다([Overview](../../Overview.md) §5.2 렌더·install 대상 문서 산출 행).
- **3.0 은 원본을 올리지 않는다.** 획 본문 · media 항목은 원본을 처음 읽을 때 읽는다(INV-ST12). 무엇을 언제 올릴지는 소비자가 정한다 — 편집 화면은 원본 상주 관리자가 보이는 페이지부터 바이트 예산 안에서([Editor Spec](../editor/editor-spec.md) §33 — 진입은 검증만), 페이지 단위 매체(PDF · 썸네일)는 그 페이지만([Export Spec](../export/export-spec.md) · [Renderer Spec](../renderer/renderer-spec.md)).
- **2.x 는 스트림 단위로 점진 해석하지 않는다.** 모든 항목을 메모리에 올린 뒤 해석한다(§9).

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/TypenV3Reader.kt:read` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v2/TypenV2Reader.kt:read` · `app/src/main/java/com/starpiece/typen/document/model/Document.kt:normalizedStacking`

---

## 8. 원본 결선 — 획 · media 원본 [계약]

코드 대응(대표 앵커 — overlay element 의 직렬화 결선): `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:composeDocumentJson` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/OverlayWireV3Serializer.kt:OverlayWireV3Serializer` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/OverlayWireSerializer.kt:OverlayWireSerializer`

### 8.1 결선 [계약]

획 · 이미지 원본은 element 밖, 그 문서의 본문 저장소에 있다([Domain Model Spec](../domain-model/domain-model-spec.md) §12). 그래서 overlay element(`PageElement`)는 kotlinx 의 생성 직렬화기를 쓰지 않고, Page 의 `overlays` 는 contextual 값이다 — 합성 지점 하나(`composeDocumentJson`)가 기본 JSON 설정에 overlay 직렬화기를 결선한다. 결선이 없는 JSON 은 Page 를 encode · decode 하지 못한다.

| 판 | overlay 직렬화기 | 쓰기 | 읽기 |
|---|---|---|---|
| 3.0 | `OverlayWireV3Serializer` | 획은 원본 키 이름(`body`), 이미지는 원본 키 이름(`referenceKey`)과 LOD 크기(`lod` — 부호화된 LOD 의 픽셀 크기 또는 디코드 불가 표시)를 쓴다. 원본 자체는 `document.json` 밖 항목이다(§8.2) | 읽기 지역 키 표 · 획 LOD 표 · media 항목 존재 확인 · 이미지 LOD 항목 읽기를 쥔 읽기 상태(`Reader`)로 키를 등록한다 — 원본은 읽지 않는다 |
| 2.x | `OverlayWireSerializer` | 쓰지 않는다(쓰기는 3.0 하나 — 부르면 `SerializationException`) | 항목 맵 · 읽기 지역 키 표 · 메모리 저장소 · 이미지 LOD 인코더를 쥔 읽기 상태로 원본을 고정한다(§8.3) |

두 직렬화기 모두 객체 맨 앞에 갈래 이름(`"type"` 키 = 문서 JSON 의 `classDiscriminator`, 값 `shape` · `stroke` · `image` — 정의 한 곳 `OverlayWireTypes`)을 두고 갈래 필드를 이어 쓰며, 도형은 자기 직렬화기 그대로다. 읽기는 모르는 갈래 이름 · 갈래 이름 없음이면 실패하고, 갈래 객체의 모르는 키는 문서 JSON 설정대로 무시한다(wire 의미의 정본은 [.typen 형식 Spec](../file-format/file-format-spec.md) §6.6 · §16). 읽기 상태는 읽기 호출마다 지역 값으로 만든다. 직렬화기의 생성 인자는 이미지 LOD 인코더(`ImageLodEncoder` — 구현은 Presentation, DI 가 결선, 2.x 읽기만 쓴다)와 JSON 설정이다.

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:composeDocumentJson` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:documentReadJson` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/OverlayWireTypes.kt:OverlayWireTypes` · `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule`

### 8.2 쓰기 — 원본 출처와 정합 [계약]

쓰기(3.0 writer)는 원본을 원본 출처(`BodyOrigins.originOf`)에서 얻는다 — 메모리 원본(`InMemory`)은 부호화해 쓰고, 컨테이너에만 있는 원본(`Stored`)은 옛 항목 · 레코드 바이트를 해석 없이 옮긴다(INV-ST15). 원본을 얻을 수 없으면 `BodyUnavailableException`.

- **이미지** — 모든 페이지 overlay 의 이미지 element 를 페이지 순서 · overlay 순서로 훑어 원본 키 이름마다 처음 만난 element 하나로 media 항목 하나를 쓴다(STORED, part type = 그 element 의 mimeType, SHA-256). 메모리 원본은 바이트를 한 번 읽어 CRC-32 · SHA-256 을 먼저 구한 뒤 쓰고, 옮기는 원본은 중앙 디렉터리의 크기 · CRC 로 항목을 열고 SHA-256 을 누적하며 옮긴다 — 옛 항목이 손상됐으면 받는 쪽 ZIP 의 CRC 검사가 쓰기를 실패시킨다. 부호화된 이미지 LOD 는 `lod/{media 파일 이름}.webp` 항목으로 쓴다
- **같은 이미지 이름에 서로 다른 원본 · LOD 가 실리면 쓰지 않는다** — 다른 원본 키 인스턴스는 두 원본이 메모리에 있고 내용이 같을 때만 한 항목으로 쓰고, 그 밖이면 `SerializationException`(한쪽을 조용히 버리면 그 이미지가 다른 이미지로 바뀐다). 정상 경로에서는 나오지 않는다 — 한 컨테이너에서 읽은 같은 이름은 원본 키 하나를 공유하고, 새 이미지의 키는 UUID 로 발급한다
- **획** — 페이지마다 그 페이지 overlay 의 획을 순서대로 모아 본문 항목(`pages/{pageId}/strokes`)과 LOD 항목(`pages/{pageId}/lod`)을 레코드 이진 부호로 쓴다(STORED). 획이 어느 페이지에 있었든 지금 그 획이 속한 페이지 항목에 들어간다. 같은 원본 키 이름의 획 element 둘 → `SerializationException`(앱은 획 키를 공유하지 않는다). 옮기는 획 레코드의 부호 판이 현행과 다르면 `SerializationException`
- **참조와 항목은 언제나 일치한다** — 쓰기는 element 마다 원본을 얻어 쓰고 얻지 못하면 실패하므로, 원본 항목을 빠뜨린 컨테이너를 내는 경로가 없다([.typen 형식 Spec](../file-format/file-format-spec.md) WR-5)
- **mimeType 을 검사하지 않는다** — element 가 가진 값을 그대로 part type 에 쓴다
- **원본 출처 집계를 디버그 로그로 남긴다** — 쓰기마다 메모리 · 옮김 획 수와 이미지 수(`v3 written:` 태그 `TypenV3Writer`)

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/TypenV3Writer.kt:write` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/TypenV3Writer.kt:collectImages` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/TypenV3Writer.kt:writeMedia` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/TypenV3Writer.kt:strokePayload` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/RecordEntryCodec.kt:RecordEntryCodec` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/TypenV3ContainerTest.kt`

### 8.3 읽기 — 원본 등록 · 원본 고정 · LOD [계약]

**3.0** — `document.json` 해석이 원본을 읽지 않고 키만 등록한다. 획은 원본 키 이름을 읽기 지역 키 표로 키로 바꾸고(같은 이름 둘 → 손상) 획 LOD 항목의 LOD 를 단다(없으면 손상). 이미지는 같은 이름의 element 들이 키 하나를 공유하고, media 항목이 없으면 `CorruptedContainerException`, LOD 는 이미지 LOD 항목(부호화)이나 디코드 불가 표시를 키당 한 번 읽는다. 원본은 세션이 처음 읽을 때 읽어 검증한다(§13.2). 참조되지 않은 본문 · media 항목이 있어도 거부하지 않는다.

**2.x** — `document.json` 해석이 overlay 갈래마다 원본을 그 읽기의 메모리 저장소에 고정한다.

- **획** — 점을 원점(`bounds` 좌상단) 기준 상대 좌표로 바꿔(`Long` 뺄셈 — 넘치면 `DeserializationException`) 원본으로 고정하고 새 원본 키를 발급한다. LOD 는 그 원본으로 만들며, 상대 좌표가 `Int` 를 넘으면 LOD 를 만들 수 없어 `DeserializationException`(손상 문서)이다.
- **이미지** — 참조 키를 읽기 지역 키 표로 원본 키로 바꾼다 — 같은 참조 키는 원본 키 하나를 공유한다. 참조 키를 처음 만날 때 media 항목 바이트를 원본으로 고정하고 이미지 LOD 를 만든다(디코드할 수 없으면 `Undecodable` — 문서는 열린다). 항목이 없으면 `CorruptedContainerException` 으로 거부한다 — 해석 안에서 던지지만 해석 실패(`DeserializationException`)로 감싸지 않는다.

2.x 의 LOD 를 열 때 만드는 것은 [ADR-0220](../../Decisions/ADR-0220-LOD는원본이생기는순간만든다.md) 이 정한다 — 이미지가 많은 문서는 여는 시간이 그만큼 든다. 참조 검사는 해석 단계 안이라 겹침 층 정규화와 관계 불변식 검증보다 앞이다. 읽은 원본은 반환된 본문 저장소가 원본 키로 쥐며, 그 수명은 키를 쥔 값의 도달성이다([Domain Model Spec](../domain-model/domain-model-spec.md) §12.4) — 로드가 앱 수명 저장소에 원본을 올리지 않는다.

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/OverlayWireV3Serializer.kt:Reader` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/OverlayWireSerializer.kt:OverlayWireSerializer` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v2/TypenV2Reader.kt:parseDocument`

---

## 9. 입력 견고성 [계약]

외부에서 들어온 `.typen` 은 reader 에 닿기 전에 Import 검사 게이트(`TypenImportInspector`)를 지난다([Library Spec](../library/library-spec.md) §7.1 · LIB-INV21). reader 는 첫 항목 처리(아래 셋째 항목) 밖에서 입력 크기 · 개수에 상한을 두지 않는다 — 신뢰 경계를 넘는 `.typen` 입력은 Import 스테이징 파일 하나이고, 라이브러리 파일은 앱이 쓴 것(Import 도 열린 문서를 다시 써서 등재한다)이다([ADR-0229](../../Decisions/ADR-0229-외부dnote검사는Import게이트한곳에서두ZIP해석의대조로한다.md)).

- **Import 검사 게이트는 두 ZIP 해석을 대조한다.** Import 뒤의 읽기는 해석이 둘이다 — 3.0 열기 · 컨테이너 세션은 중앙 디렉터리(ZipFile), 2.x reader 는 로컬 헤더 순차(ZipInputStream). 게이트는 두 해석으로 각각 항목을 실제로 풀어 (이름 · 크기 · CRC-32) 를 세고(버퍼 하나로 흘려 보낸다 — 항목을 메모리에 쌓지 않는다), 두 열이 같고 중앙 디렉터리의 선언 크기 · CRC 와 같아야 통과시킨다. 그래서 통과한 파일은 두 해석이 같은 항목 · 같은 바이트를 보고, 선언 크기만큼 버퍼를 먼저 잡는 ZipFile 읽기의 할당이 실제 내용 크기로 묶인다. 어긋나면 `CorruptedContainerException` 이다
- **이름 판정** — 같은 이름 항목, 그리고 두 ZIP 구현(기기 libcore · 호스트 JDK)의 판정이 갈리는 이름(NUL 이 든 이름 · `/` 로 시작하는 이름 · 경로 요소가 정확히 `..` 인 이름 · UTF-8 로 풀리지 않아 대체 문자가 든 이름)을 게이트가 스스로 손상으로 거부한다 — 어느 구현에서든 같은 판정에 이른다
- **기술 상한** — 항목 하나의 풀린 크기, 3.0 열기 즉시 적재분(manifest · 구조 · 페이지 LOD · 이미지 LOD)의 합, 2.x(또는 판 미상) 전 항목 합, 항목 수, 이름 길이. 값은 정상 문서가 닿지 않는 "앱이 메모리에 올릴 수 없는 크기" 이고(정본 `ImportLimits.DEFAULT`), 넘으면 `InputTooLargeException` — 정상 문서를 거르는 크기 정책은 없다([ADR-0227](../../Decisions/ADR-0227-외부dnote입력은크기정책없이메모리에올릴수없는크기만기술상한으로거부한다.md))
- **첫 항목은 이름을 먼저 보고 mimetype 내용은 판정에 필요한 만큼만 읽는다.** magic 판정(`verifyMagic` — 3.0 열기 · 게이트)과 2.x reader 가 같은 판정 지점(`verifyFirstEntry`)을 쓴다 — 이름이 `mimetype` 이 아니면 내용을 읽지 않고, 내용은 vendor MIME 길이 + 개행 2 바이트까지만 읽어 그보다 길면 불일치다. 첫 항목의 압축 방식은 검사하지 않는다. 2.x 는 로컬 헤더 서명 값을 보지 않는다(앞 4 바이트는 길이만)
- **스테이징 복사의 앞부분 판정** — 복사가 앞 38 바이트(로컬 헤더 고정부 + 첫 항목 이름)로 서명 · 첫 이름을 먼저 보고(`verifyHead`) 아니면 나머지를 읽지 않는다 — ZIP 이 아닌 거대 파일을 끝까지 복사하지 않는다
- **3.0 은 중앙 디렉터리로 항목을 찾는다.** 열기는 manifest · 구조 · LOD 항목만 읽고, 본문 항목은 읽을 때 하나씩 읽는다(INV-ST12). 한 항목은 통째로 메모리에 읽는다
- **2.x 는 항목 맵에 모든 항목을 올린다.** 모든 항목을 끝까지 메모리로 읽은 뒤에야 manifest 를 해석한다. reader 는 같은 이름 항목을 거르지 않는다(뒤 항목이 앞 항목을 덮는다 — Import 를 지난 파일에는 없다)
- **항목 이름은 맵 키 · 항목 찾기로만 쓰인다** — 파일시스템에 풀리지 않으므로 경로처럼 생긴 이름이 디스크에 닿지 않는다
- **메모리 부족은 문서 예외로 바뀌지 않는다** — 문서 저장소의 예외 처리는 `Exception` 에 한정되므로 메모리 부족 오류는 그대로 호출자에게 올라간다(Import 문면은 그것을 "너무 커서" 로 분류한다 — [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §8)

코드 대응: `app/src/main/java/com/starpiece/typen/document/TypenImportInspector.kt:inspect` · `app/src/main/java/com/starpiece/typen/document/TypenImportInspector.kt:ImportLimits` · `app/src/main/java/com/starpiece/typen/document/FormatDetector.kt:verifyMagic` · `app/src/main/java/com/starpiece/typen/document/FormatDetector.kt:verifyFirstEntry` · `app/src/main/java/com/starpiece/typen/document/FormatDetector.kt:verifyHead` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v2/TypenV2Reader.kt:readAllEntries` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:readVerified` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:openDocument`

---

## 10. 모듈 용어 [계약]

| 용어 | 정의 (이 컨텍스트에서의 의미) | 코드 대응 |
|---|---|---|
| 문서 저장소 | 문서 한 개를 경로에서 읽고 쓰는 포트와 구현 — 검증 게이트와 예외 매핑을 지닌다(§2.1 · §4.2) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt:LocalDocumentRepository` |
| 파일 포트 | 경로 기반 원자 쓰기 · 파일 읽기 · 삭제 · 존재 확인 · 원자 교체 이동 5 연산(§2.1) — 파일 연산 모듈(`files`)의 루트 인터페이스 | `app/src/main/java/com/starpiece/typen/files/FileManager.kt:FileManager` |
| 원자 쓰기 | 임시 파일에 모두 쓰고 파일 내용을 동기화한 뒤 목적지를 원자 교체하는 쓰기(§6.1) | `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:writeAtomic` |
| 원자 교체 | 원본을 목적지로 rename 해 목적지를 한 번에 바꾸는 이동(INV-ST1) | `app/src/main/java/com/starpiece/typen/files/FileManager.kt:moveReplacing` |
| 임시 파일 | 원자 쓰기가 내용을 먼저 쓰는 `cacheDir/typen-tmp/{UUID}.tmp` — 성공하면 목적지가 되고 실패하면 지운다 | `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:newTmpFile` |
| 내구성 확정 | 이동 전 임시 파일 내용의 fsync 한 번(INV-ST2) | `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:writeAtomic` |
| 쓰기 실패 분류 | 원자 쓰기의 쓰기 · 동기화 단계 표준 입출력 실패를 공간 부족(`FileOperationException.NoSpace`) / 그 밖(`Failed`)으로 나누는 것 — 실제 실패만이 판별 근거다(INV-ST10). 문서 예외로는 `InsufficientStorageException` / 도메인 `IOException` 이 된다 | `app/src/main/java/com/starpiece/typen/files/StorageFailureClassifier.kt:classifyWrite` |
| 파일 연산 예외 | 파일 연산이 던지는 자기 예외 `FileOperationException` — 파일 없음(`NotFound`) · 공간 부족(`NoSpace`) · 그 밖의 입출력 실패(`Failed`). 문서 예외로 바꾸는 규칙은 `DocumentException.fromFileFailure` 한 곳이다(§4.2) | `app/src/main/java/com/starpiece/typen/files/FileOperationException.kt:FileOperationException` |
| 진단 코드 | 원인 사슬의 클래스 이름 · 불변식 ID 로 만든 짧은 실패 단서 — 예외 메시지는 담지 않는다(§4.3) | `app/src/main/java/com/starpiece/typen/document/DocumentException.kt:failureDiagnosticCode` |
| 표준 읽기 · 복구 읽기 | 관계 불변식 검증까지 하는 열기 · 그 검증만 건너뛰는 열기(§7.2) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:open` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:openForRecovery` |
| 항목 맵 | 2.x reader 가 해석 전에 모든 ZIP 항목을 이름 → 바이트로 메모리에 담은 것(§7.1 · §9) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v2/TypenV2Reader.kt:readAllEntries` |
| 판 분기 | 중앙 디렉터리의 manifest Major 로 3.0 컨테이너 reader(Major 3 · 4) · 2.x reader 를 고르는 직렬화기의 열기 관문 하나(§7.1 의 3) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:openCommon` |
| 지연 읽기 | 3.0 열기가 본문 항목을 읽지 않고, 원본을 처음 읽을 때 그 항목을 읽어 검증하는 것(INV-ST12) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:SessionBodyStore` |
| 컨테이너 세션 | 열린 3.0 파일 하나 — ZipFile 핸들 · 항목 색인(원본 키 이름 → 항목) · 검증 읽기(§13.1) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:ContainerSession` |
| 세션 본문 저장소 | 한 열기의 본문 저장소 — 메모리(고정 · 상주)와 컨테이너에서 원본을 찾고, 보유를 나눠 쥔다(§13.2) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:SessionBodyStore` |
| 편집 세션 · 단발 연산 | `load` 가 읽은 원본을 남기는(상주) 열기 · 어떤 읽기도 원본을 남기지 않는 열기. 남기지 않는 읽기는 두 열기 모두 마지막 본문 항목 하나를 둔다(§2.1 · INV-ST18) | `app/src/main/java/com/starpiece/typen/document/OpenMode.kt:OpenMode` |
| 원본 출처 | 저장이 원본을 메모리에서 얻는가(`InMemory`) · 옛 컨테이너 항목에서 옮기는가(`Stored`)(§8.2 · INV-ST15) | `app/src/main/java/com/starpiece/typen/document/BodyOrigins.kt:BodyOrigins` |
| 끌어올림 · 재결선 | 저장 전에 문서 밖에서 아직 쥐어진 컨테이너 원본을 메모리에 고정하는 것 · 저장 뒤 세션이 새 파일을 읽게 바꾸는 것(§13.3) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:pinRetainedOutside` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:rebindTo` |
| 무검증 직렬화 | 관계 불변식 검증 없이 문서를 컨테이너로 쓰는 직렬화기 호출 — 호출 지점이 고정된다(INV-ST4) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenDocumentSerializer.kt:serialize` |
| 표준 입출력 예외 | JDK 의 `java.io.IOException` 과 그 하위 — 도메인 `IOException` 과 다른 타입(§0 · §4.2) | `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt:readFile` |
| Import 검사 게이트 | 외부 `.typen` 을 열기 전에 두 ZIP 해석의 대조 · 선언 크기 정직성 · 이름 · 기술 상한을 보는 검사(§9) | `app/src/main/java/com/starpiece/typen/document/TypenImportInspector.kt:TypenImportInspector` |
| 기술 상한 | 정상 문서가 닿지 않는, 앱이 메모리에 올릴 수 없는 크기의 상한 — 크기 정책이 아니다(§9) | `app/src/main/java/com/starpiece/typen/document/TypenImportInspector.kt:ImportLimits` |
| 열기 즉시 적재분 | 3.0 을 열 때 한꺼번에 메모리에 오르는 항목 — manifest · `document.json` · 페이지 LOD · 이미지 LOD. 본문 항목은 들지 않는다(§9 기술 상한의 합계 대상) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/DefaultTypenImportInspector.kt:isEager` |

컨텍스트 횡단 용어의 정의는 [Overview](../../Overview.md) §5.6 이 소유하며 여기서 중복 정의하지 않는다.

---

## 11. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0003](../../Decisions/ADR-0003-KotlinxSerialization채택.md) | Kotlinx Serialization 채택 (Gson 폐기) | manifest · `document.json` 직렬화가 kotlinx 로 수행되고, 글꼴 필드의 구 이름 호환을 커스텀 직렬화기가 맡는다(이름 해석 규칙은 [.typen 형식 Spec](../file-format/file-format-spec.md) §6.5 의 글꼴 필드 설명) |
| [ADR-0004](../../Decisions/ADR-0004-dnote자체포맷채택.md) | 자체 `.typen` 포맷 채택 (.docx 호환 폐기) | 결정이 정한 atomic write(임시 파일 → 최종 위치)와 SHA-256 체크섬을 이 모듈이 구현한다(§6.1 · §7.1) |
| [ADR-0006](../../Decisions/ADR-0006-SAF앱전용내부저장소.md) | SAF 기반 외부 I/O + 앱 전용 내부 저장소 | 라이브러리 디렉터리 `filesDir/library`(INV-ST6), 파일 연산의 경로 한정과 외부 입출력의 호출자 소관(§1.2 · INV-ST7) |
| [ADR-0043](../../Decisions/ADR-0043-저장실패스냅샷보존의커버경계.md) | 저장 실패 스냅샷 보존의 커버 경계 | 복구 사이드카가 본 저장과 같은 원자 쓰기 · 직렬화기를 써서, 저장 매체 원인 실패와 직렬화 단계 실패가 사이드카 기록에서 재현될 수 있다(§6.2) |
| [ADR-0044](../../Decisions/ADR-0044-복구전용검증우회read표면격리.md) | 복구 전용 검증 우회 read 표면의 신설과 단일 지점 격리 | 복구 읽기 · 무검증 직렬화의 호출 지점 고정과 구조 게이트(INV-ST4 · §7.2) |
| [ADR-0047](../../Decisions/ADR-0047-writeAtomic전역fsync내구성계약.md) | writeAtomic 전역 fsync — 저장 경로의 파일 내구성 계약 | 이동 전 파일 내용 fsync 한 번, 디렉터리 엔트리 비동기화(INV-ST2 · §6.1). 셋째 항(동기화 실패 원형 전파 · 여유 공간 점검)은 ADR-0190 이 부분 대체했다 |
| [ADR-0048](../../Decisions/ADR-0048-사용자개시1회수동저장액션도입.md) | 사용자 개시 1회 수동 저장 액션의 도입 | 수동 저장은 같은 저장 경로를 한 번 더 부를 뿐 이 모듈에 별도 진입점이 없다. 결정이 전제한 일시적 입출력 실패는 이 모듈에서 도메인 `IOException`(공간 부족이면 `InsufficientStorageException`)으로 분류된다(§4.2 · INV-ST10) |
| [ADR-0050](../../Decisions/ADR-0050-사용자개시저장의장수명scope실행계약.md) | 사용자 개시 저장의 장수명 scope 실행 계약 | 이 모듈은 호출 스코프를 가리지 않고 안에서 디스패처를 바꾸므로 저장을 어느 수명의 스코프에서 부를지는 호출자가 정한다(§5.1) |
| [ADR-0052](../../Decisions/ADR-0052-저장경로의취소면역구간.md) | 저장 경로의 취소 면역 구간 | 취소된 저장 시도의 처분(§4.4)의 확정 출처 — 문서 저장소가 취소를 문서 예외로 바꾸지 않아 이 결정이 저장소 계층에서 성립한다(INV-ST11 · §4.3) |
| [ADR-0126](../../Decisions/ADR-0126-구문서의로드재레이아웃자동흡수와앱내무고지.md) | 구 문서의 로드 재-layout 자동 흡수와 앱 내 무고지 | 로드는 파일을 다시 쓰지 않고 저장된 line 경계를 그대로 넘긴다 — 재-layout 은 소비 진입점이 한다(§7.3) |
| [ADR-0132](../../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | overlay 겹침 순서의 겹침 층 모델과 구 문서 reader 관용 정규화 | 정규화의 적용 지점이 reader 의 `document.json` 해석 직후(두 판 각각)이며 표준 · 복구 읽기가 함께 거치고, 파일에 다시 쓰지 않는다(§7.1 · §7.3) |
| [ADR-0157](../../Decisions/ADR-0157-PageElement종류분기의포괄갈래금지와종류집합트립와이어.md) | PageElement 종류 분기의 포괄 갈래 금지와 종류 집합 트립와이어 | §8.2 의 이미지 바이트 수집과 §8.1 overlay 직렬화기의 쓰기 갈래가 종류 전체 분기로 쓰여, 새 종류가 미디어 참조 여부 · wire 갈래를 정해야 컴파일되는 근거 |
| [ADR-0203](../../Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) | 이미지 원본 바이트의 문서 값 운반과 도달성 회수 | (부분 대체 — ADR-0215) 같은 참조 키 다른 바이트 거부(§8.2), 읽기가 앱 수명 저장소에 바이트를 올리지 않는 원칙(§8.3)이 유지된 항의 근거 |
| [ADR-0215](../../Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 문서 원본의 문서 값 밖 보유와 페이지 단위 컨테이너 형식 3.0 | 문서 저장소 · 직렬화기가 문서와 원본 출처를 함께 받고 열기 결과가 문서 · 본문 저장소의 한 쌍이며, 형식 3.0(페이지 단위 본문 항목 · 지연 읽기)과 세션의 근거(§2.1 · §7 · §8 · §13). 4항의 저장 문장은 ADR-0224 가 부분 대체 |
| [ADR-0222](../../Decisions/ADR-0222-획본문LOD의이진부호와무압축항목.md) | 획 본문 · LOD 의 이진 부호와 무압축 항목 | 페이지 본문 · LOD 항목의 레코드 부호, 본문 · LOD 항목 STORED, 옮겨 쓰기의 표준 API 바이트 복사(§8.2 · INV-ST15) |
| [ADR-0223](../../Decisions/ADR-0223-이름변경은열린다른세션을재결선하지않는다.md) | 이름 변경은 열린 다른 세션을 재결선하지 않는다 | 다른 세션은 옛 핸들로 읽고 자기 다음 저장에서 옮겨 간다 — 세션 등록부가 없다(§13.3 · INV-ST14) |
| [ADR-0224](../../Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md) | 저장은 메모리에 있는 원본을 새로 부호화하고 메모리에 없는 원본만 옮겨 쓴다 | 쓰기의 원본 출처 규칙(INV-ST15 · §8.2) |
| [ADR-0227](../../Decisions/ADR-0227-외부dnote입력은크기정책없이메모리에올릴수없는크기만기술상한으로거부한다.md) | 외부 .typen 입력은 크기 정책 없이 메모리에 올릴 수 없는 크기만 기술 상한으로 거부한다 | Import 검사 게이트의 기술 상한 · `InputTooLargeException`(§4.1 · §9) |
| [ADR-0228](../../Decisions/ADR-0228-Import는판과무관하게열린문서를30으로다시써서등재한다.md) | Import 는 판과 무관하게 열린 문서를 3.0 으로 다시 써서 등재한다 | 원자 쓰기 소비자의 Import 등재 쓰기(§6.2) |
| [ADR-0229](../../Decisions/ADR-0229-외부dnote검사는Import게이트한곳에서두ZIP해석의대조로한다.md) | 외부 .typen 검사는 Import 게이트 한 곳에서 두 ZIP 해석의 대조로 한다 | reader 는 상한을 두지 않고 Import 검사 게이트가 두 해석을 대조 · 이름을 판정하는 근거(§9) |
| [ADR-0220](../../Decisions/ADR-0220-LOD는원본이생기는순간만든다.md) | LOD 는 원본이 생기는 순간 만든다 | 2.x 읽기가 획 · 이미지 LOD 를 여는 순간 만드는 근거(§8.3) |
| [ADR-0217](../../Decisions/ADR-0217-원본상주범위와LOD표시.md) | 원본 상주 범위와 LOD 표시 | 세션 본문 저장소의 축출이 상주 원본만 내리고 고정 원본을 남기는 규칙(INV-ST18 · §13.2) |
| [ADR-0225](../../Decisions/ADR-0225-원본상주바이트예산은힙상한의16분의1.md) | 원본 상주 바이트 예산은 힙 상한의 1/16 | 세션 본문 저장소가 원본을 읽지 않고 무게를 아는 규칙(`weightOf` · `pinnedBytes` — INV-ST18 · §13.2) — 예산 계획의 입력 |
| [ADR-0226](../../Decisions/ADR-0226-편집화면진입은전본문항목을검증만하고손상이면열지않는다.md) | 편집 화면 진입은 전 본문 항목을 검증만 하고 손상이면 열지 않는다 | 원본을 남기지 않는 검증 읽기(`verify`)와 그 소비자(INV-ST12 · §13.2) |
| [ADR-0231](../../Decisions/ADR-0231-상주재계획계기는원본구성변화와저장소의고정전환신호다.md) | 상주 재계획 계기는 원본 구성 변화와 저장소의 고정 전환 신호다 | 세션 본문 저장소의 끌어올림 · 재결선이 고정 전환 횟수를 올리는 규칙(§13.2 · §13.3) |
| [ADR-0232](../../Decisions/ADR-0232-상주계획은지연계획과저장소세대로검증하는페이지기억을쓴다.md) | 상주 계획은 지연 계획과 저장소 세대로 검증하는 페이지 기억을 쓴다 | 세션 본문 저장소의 `residencyGeneration` 증가 규칙과 `evictExcept` 반환값(§13.2) |
| [ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md) | 저장 · 로드 실패 문면의 표면별 진단 수준과 분류 운반 | 사용자 문면은 예외 타입으로 고르고 메시지는 로그에만, 상세 표면의 진단 코드 정의(§4.3) |
| [ADR-0190](../../Decisions/ADR-0190-원자쓰기의공간부족을실제쓰기실패로판별.md) | 원자 쓰기의 공간 부족을 실제 쓰기 실패로 판별 | 쓰기 · 동기화 실패의 분류와 여유 공간 사후 검사 폐지(INV-ST10 · §4.2 · §6.1) — 원자 쓰기가 낳는 예외의 종류(2항)는 [ADR-0328](../../Decisions/ADR-0328-줄바꿈은문서레이아웃에화면기하는viewport모듈에파일연산은files모듈에둔다.md) 로 부분 대체 |
| [ADR-0191](../../Decisions/ADR-0191-Library변경연산의영속구간취소면역.md) | Library 변경 연산의 영속 구간 취소 면역 | 문서 저장소는 취소를 그대로 넘기고, 다시 시도하는 주체가 없는 Library 변경 연산의 면역은 Library 저장소가 소유한다(§4.3) |
| [ADR-0272](../../Decisions/ADR-0272-로그는로깅포트와Android구현객체하나로내고비디버그빌드는info이상을낸다.md) | 로그는 로깅 포트와 Android 구현 객체 하나로 내고 비디버그 빌드는 info 이상을 낸다 | 파일 연산(원자 이동 포함)과 문서 직렬화기가 로깅 포트를 받는 근거(§2.1 · §2.2) |
| [ADR-0293](../../Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md) | 수식이 섞인 선택의 앱 전용 표현은 클립 설명의 extras 에 싣는다 | §2.1 클립보드 앱 전용 표현 코덱 |
| [ADR-0328](../../Decisions/ADR-0328-줄바꿈은문서레이아웃에화면기하는viewport모듈에파일연산은files모듈에둔다.md) | 줄바꿈은 문서 레이아웃에, 화면 기하는 viewport 모듈에, 파일 연산은 files 모듈에 둔다 | 파일 연산이 문서 형식과 무관한 모듈 `files` 의 코드이고 자기 예외를 던지며, 문서 예외로 바꾸는 규칙이 `DocumentException.fromFileFailure` 한 곳이고 원래 원인을 원인으로 두는 근거, Library 의 경로 배치가 `LibraryFiles` 인 근거(§1.1 · §2.1 · INV-ST6 · INV-ST10 · §4.2 · §4.3) |

---

## 12. 관련 코드 위치 [계약]

| 목적 | 경로 |
|---|---|
| 문서 저장소 포트 · 구현 | `app/src/main/java/com/starpiece/typen/document/DocumentRepository.kt` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepository.kt` |
| 파일 포트 · 구현 | `app/src/main/java/com/starpiece/typen/files/FileManager.kt` · `app/src/main/java/com/starpiece/typen/files/adapter/local/LocalFileManager.kt` |
| 파일 연산 예외 · 쓰기 실패 판별 | `app/src/main/java/com/starpiece/typen/files/FileOperationException.kt` · `app/src/main/java/com/starpiece/typen/files/StorageFailureClassifier.kt` · `app/src/main/java/com/starpiece/typen/files/adapter/local/AndroidStorageFailureClassifier.kt` |
| 파일 연산 예외 → 문서 예외 | `app/src/main/java/com/starpiece/typen/document/DocumentException.kt` |
| Library 의 경로 배치 | `app/src/main/java/com/starpiece/typen/data/library/LibraryFiles.kt` |
| 컨테이너 세션 · 세션 본문 저장소 | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt` |
| 판별 reader · writer · 레코드 부호 · 3.0 항목 이름 | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v2/` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/v3/` |
| 직렬화 포트 · 글꼴 직렬화기(domain 소재) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/DocumentSerializer.kt` · `app/src/main/java/com/starpiece/typen/document/FontFamily.kt` |
| 진단 코드 | `app/src/main/java/com/starpiece/typen/document/DocumentException.kt` |
| `.typen` 직렬화기 · 형식 상수 · manifest · part · 형식 식별 | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/` |
| 하위 스트림을 닫지 않는 래퍼 · 체크섬 표기 · overlay element 직렬 형상(2.x 읽기 · 갈래 이름) | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/io/` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/TypenChecksum.kt` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/OverlayWireSerializer.kt` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/OverlayWireTypes.kt` |
| 문서 예외 (Document Model 소유 — 이 모듈이 던지는 타입) | `app/src/main/java/com/starpiece/typen/document/DocumentException.kt` · `app/src/main/java/com/starpiece/typen/document/TypenException.kt` |
| 클립보드 앱 전용 표현 코덱 | `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/serializer/clipboard/JsonFlowFragmentCodec.kt` |
| 배선 | `app/src/main/java/com/starpiece/typen/di/DataModule.kt` |
| 테스트 — 세션 · Library 결선(열린 핸들 · 끌어올림 · 재결선 · 보유) | `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStoreTest.kt` · `app/src/test/java/com/starpiece/typen/data/library/LibrarySessionWiringTest.kt` · `app/src/androidTest/java/com/starpiece/typen/data/serializer/typen/ZipPlatformBehaviorTest.kt` |
| 테스트 — 원자 쓰기 · 문서 저장소 · 직렬화기 · 복구 읽기 호출 지점 게이트 | `app/src/test/java/com/starpiece/typen/files/adapter/local/LocalFileManagerTest.kt` · `app/src/test/java/com/starpiece/typen/files/adapter/local/AndroidStorageFailureClassifierTest.kt` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepositoryTest.kt` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/repository/LocalDocumentRepositoryFailureClassificationTest.kt` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/serializer/typen/` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/RecoverySnapshotCallSiteGateTest.kt` |

---

## 13. 컨테이너 세션 [계약]

코드 대응(대표 앵커 — 세션 · 세션 본문 저장소): `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:ContainerSession` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:SessionBodyStore`

### 13.1 세션 [계약]

3.0 컨테이너로 연 파일 하나는 세션 하나가 쥔다 — 열린 ZipFile 핸들, 구조로 만든 항목 색인(획 원본 키 이름 → 그 획이 있는 페이지의 본문 항목, 이미지 원본 키 이름 집합, 항목 → 체크섬, 원본 항목 → 원래 크기), 검증 읽기. 원본 항목(획 본문 항목 · 이미지 항목)의 크기는 세션을 만들 때(열기 · 재결선) 중앙 디렉터리에서 한 번 읽어 색인에 둔다 — 세션이 열린 동안 파일이 바뀌지 않으므로 무게 추정이 핸들을 빌리지 않고 쓴다(INV-ST18). 색인은 키 인스턴스가 아니라 이름(문자열)만 쥔다. 검증 읽기는 항목 바이트를 통째로 읽어 manifest 의 SHA-256 과 대조한다(체크섬 없음 · 항목 없음 · 불일치 · 압축 해제 실패 → `CorruptedContainerException`) — ZipFile 은 STORED 항목의 CRC 를 검사하지 않으므로 지연 읽기의 검증은 이것 하나다. 옮겨 쓰기용으로 항목의 크기 · CRC 와 바이트 그대로의 복사도 준다. 항목 읽기는 핸들을 빌려 쓰고, 닫기 요청은 진행 중 읽기가 끝난 뒤 핸들을 닫는다 — 실제로 닫을 때 디버그 로그(`container closed:` 태그 `ContainerSession`)를 남긴다.

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:readEntryVerified` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:readVerified` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:copyEntryTo` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:close` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:ContainerIndex` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:entrySizeIn`

### 13.2 세션 본문 저장소 [계약]

세션 본문 저장소는 Domain 포트 `BodyStore` 의 구현이다. 원본을 세 출처에서 찾는다.

| 출처 | 뜻 | 저장이 쓰는 법 |
|---|---|---|
| 고정 | 새 · 바뀐 원본, 끌어올린 옛 원본, 2.x 로 연 전 원본 | 메모리에서 부호화 |
| 상주 | 컨테이너에서 읽어 올려 둔 원본(편집 세션만) | 메모리에서 부호화 |
| 컨테이너 | 컨테이너에만 있는 원본 | 옛 항목 바이트를 옮긴다 |

- **키는 약하게 쥔다** — 세 맵은 키 정체성의 약한 참조 맵이라, 원본의 수명은 그 키를 쥔 값(문서 · Undo 스냅샷)의 도달성이다. 컨테이너에서 읽는 것은 열기가 등록한 키 인스턴스뿐이다 — 다른 열기의 같은 이름 키는 찾지 않는다
- **읽기는 항목 단위다** — 획 하나를 읽어도 그 페이지 본문 항목 전체를 읽어 검증한다. 적재(`load`) · 검증(`verify`)은 키를 항목별로 묶어 항목마다 한 번 읽고(항목마다 대여 하나 — INV-ST17), 모두 메모리에 있으면 컨테이너를 읽지 않는다
- **편집 세션 · 단발 연산** — 편집 세션은 `load` 가 읽은 원본을 상주시키고(원본 상주 관리자만 부른다 — [Editor Spec](../editor/editor-spec.md) §33), 단발 연산은 어떤 읽기도 남기지 않는다. 남기지 않는 읽기(`require` · `verify` · 출처 조회 · 끌어올림)는 두 모드 모두 마지막으로 읽은 본문 항목 하나를 둔다 — 페이지 순서 연산 · 획마다 출처를 묻는 저장이 같은 항목을 다시 읽지 않게(INV-ST18)
- **축출 · 무게 · 고정 전환 · 세대** — `evictExcept(keep)` 는 상주 원본 가운데 `keep` 밖을 내리고 고정 원본은 남기며 내린 수를 돌려준다. `weightOf` · `pinnedBytes` 는 원본을 읽지 않고 무게를 안다(INV-ST18). `pinTransitions` 는 문서 변경 없는 고정 ↔ 상주 전환 횟수다 — 끌어올림 · 재결선이 올린다(§13.3). `residencyGeneration` 은 그 밖의 맵 변경 호출 횟수다 — `load` 호출마다(보유의 `load` 가 일찍 돌아가거나 실패해도 `finally` 에서), 하나 이상 내린 `evictExcept`, `pin` 마다, 실제로 고정한 `pinIfAbsent`(고정 · 상주 어느 쪽에도 없을 때만 — 있으면 그대로 두고 세대도 올리지 않는다), 상주 원본을 고정으로 옮긴 끌어올림에서 1 씩(잠금 안). `verify` 는 같은 읽기를 쓰지만 올리지 않는다. 모든 보유가 같은 값을 본다([ADR-0232](../../Decisions/ADR-0232-상주계획은지연계획과저장소세대로검증하는페이지기억을쓴다.md))
- **출처** — `originOf` 는 메모리에 있으면 `InMemory`, 아니면 `Stored`(획은 레코드 payload 바이트 · 판, 이미지는 크기 · CRC · 복사 스트림)
- **보유** — 보유(handle) 하나가 이 객체다. `share` 가 같은 저장소의 보유를 하나 더 만들고, 마지막 보유가 닫힐 때 세션을 닫는다(INV-ST13). 2.x 로 연 저장소는 컨테이너가 없는 같은 구현이다(전 원본 고정)

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:load` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:verify` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:evictExcept` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:residencyGeneration` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:originOf` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:share` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:forContainer` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:inMemory` · `app/src/test/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStoreTest.kt`

### 13.3 끌어올림 · 재결선 [계약]

저장이 파일을 교체하면 옛 컨테이너에만 있던 원본은 다시 읽을 곳이 없어진다. 그래서 편집 저장의 호출자(Library 저장소)는 쓰기 전에 **끌어올림**(`pinRetainedOutside(문서의 원본 키)`)으로 컨테이너 출처 키 가운데 그 문서가 참조하지 않지만 아직 누가 쥔 키(Undo 스냅샷 등)의 원본을 읽어 고정한다 — 본문 항목을 읽을 수 있어 저장소 잠금 밖에서 한다. 쓰기가 끝나면 **재결선**(`rebindTo(경로, 쓴 문서)`)으로 새 파일을 열어(manifest 만 읽는다) 세션을 바꾸고 옛 세션을 닫는다 — 쓴 문서의 키는 고정 → 상주로 옮기고 컨테이너 출처 키를 그 문서의 키로 바꾼다. 진행 중이던 옛 읽기는 옛 핸들로 끝난다(INV-ST14). 끌어올림이 원본을 하나라도 옮겼으면(중간 읽기가 실패해도 그때까지 옮긴 만큼) 고정 전환 횟수(`pinTransitions`)를 하나 올리고, 재결선은 세션을 바꾼 뒤 언제나 하나 올린다 — 문서 값이 바뀌지 않아도 상주 계획이 다시 돈다([ADR-0231](../../Decisions/ADR-0231-상주재계획계기는원본구성변화와저장소의고정전환신호다.md)). 끌어올림이 상주 원본을 고정으로 옮겼으면 세대(`residencyGeneration`)도 하나 올린다(재결선은 세대를 올리지 않는다). 재결선이 실패해도 저장은 끝났으므로 세션은 옛 핸들로 같은 내용을 계속 읽는다(전환 횟수는 오르지 않는다). 이름 변경 같은 다른 연산이 파일을 바꿔도 열린 다른 세션은 재결선하지 않는다 — 그 세션은 옛 핸들로 읽고 자기 다음 저장에서 새 파일로 옮겨 간다([ADR-0223](../../Decisions/ADR-0223-이름변경은열린다른세션을재결선하지않는다.md)).

코드 대응: `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:pinRetainedOutside` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/SessionBodyStore.kt:rebindTo` · `app/src/main/java/com/starpiece/typen/document/storage/adapter/typen/session/ContainerSession.kt:openWritten` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:saveDocument` · `app/src/test/java/com/starpiece/typen/data/library/LibrarySessionWiringTest.kt:save_removedStrokeStillHeldByUndo_isPinnedBeforeTheFileIsReplaced` · `app/src/test/java/com/starpiece/typen/data/library/LibrarySessionWiringTest.kt:rename_thenEditorSessionSave_copiesBodiesFromTheOldHandle_andKeepsTheNewName`
