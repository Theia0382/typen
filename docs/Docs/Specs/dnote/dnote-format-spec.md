# Docunote File Format (.dnote) Specification v2.7

## 메타데이터

| 항목 | 내용 |
|------|------|
| Version | 2.7 |
| Date | 2026-06-11 |
| Status | Stable |
| Editor | android-developer (Claude) |
| Scope | `.dnote` v2.7 컨테이너 / `document.json` schema / 다형 직렬화 정책 |
| Reference Domain Model | [Domain Model Specification v0.8](/Docs/Specs/domain-model/docunote-domain-model-spec) |

---

## 1. Overview

### 1.1 형식 목적

`.dnote` v2.7 는 **Docunote 의 Page-First Domain Model** 을 손실 없이 영속화하기 위한 자체 파일 형식입니다. 본 명세는 ZIP 컨테이너 구조 + `document.json` 의 schema + sealed class 다형 직렬화 정책을 정의합니다.

직렬화 대상 모델은 [Domain Model Specification v0.8](/Docs/Specs/domain-model/docunote-domain-model-spec) 에 정의된 `Document → Page (PermanentPage / EphemeralPage) → TextFlow / FlowRange → Paragraph → Run` 계층과 `PageElement` (sealed: StrokeElement / ShapeElement / ImageElement) 자유 배치 element 입니다.

### 1.2 호환성 범위

| 시나리오 | 지원 |
|---|:---:|
| Docunote v2.7 ↔ Docunote v2.7 (양방향) | O |
| Docunote v2.7 ↔ Docunote v2.3~v2.6 (Loose Major 호환, forward / backward) | O |
| Docunote → PDF (단방향, Export) | O |
| Docunote ↔ MS Word/.docx | X |
| Docunote ↔ Google Docs | X |

### 1.3 설계 원칙

- **단순성 (KISS)**: ZIP + JSON 2-tier (XML 트리 회피)
- **무결성**: SHA-256 체크섬 (manifest 에 명시) + ZIP CRC32
- **Forward compatibility**: `Json.ignoreUnknownKeys = true` 로 미지정 필드 무시 → 미래 minor 추가 안전 흡수
- **신뢰성**: Atomic write (cache → 사용자 URI 복사)
- **자기 식별**: EPUB 방식 magic bytes (mimetype entry 0)
- **도메인 모델 1:1 직렬화**: `document.json` 은 Domain Model 의 직렬화 형식. 논리 변환 없음 (sealed class discriminator + value class inline + EMU 좌표 그대로)
- **Permanent-scoped TextFlow 영속화**: 텍스트 흐름은 PermanentPage 단위로 nested 직렬화. EphemeralPage 는 자기 흐름을 보유하지 않고 `flowRange` 만 직렬화 (표시 시 그대로 소비되는 값이 아니라 로드 후 재-layout 으로 대체되는 파생 힌트 — §6.4)

### 1.4 단위 / 좌표

| 항목 | 단위 | 비고 |
|------|------|------|
| 모든 좌표 / 기하 값 | EMU (English Metric Unit) | `914,400 EMU = 1 inch`, `360,000 EMU = 1 cm` |
| `RectEMU.left / top / right / bottom` | EMU (Long) | Page 좌상단 원점 |
| `PointEMU.x / y` | EMU (Long) | Page-local |
| `PageSize.widthEmu / heightEmu` | EMU (Long) | ISO 216 표준 또는 사용자 정의 |
| `PageMargins.left / top / right / bottom` | EMU (Long) | 양수만 의미가 있으나 타입은 Long |
| `ParagraphFormat.leftIndent / rightIndent / firstLineIndent` | EMU (Long) | `firstLineIndent` 음수 가능 (내어쓰기) |
| `ParagraphFormat.spaceBefore / spaceAfter` | EMU (Long) | 0 이상 (default 0, `ignoreUnknownKeys` 로 미지원 reader 안전 흡수) |
| Stroke 점 좌표 (`StrokePoint.x / y`) | EMU (Long) | Page-local |

---

## 2. File Identification

### 2.1 확장자

- 확장자 (dot 제외): `dnote`
- 확장자 (dot 포함): `.dnote`

### 2.2 MIME Type

- 값: `application/vnd.docunote.document+zip`
- RFC 6838 vendor tree (`vnd.docunote`) 사용
- ZIP 컨테이너이므로 `+zip` structured syntax suffix 부여

### 2.3 Magic Bytes

`.dnote` 파일은 다음 두 가지 검사로 식별됩니다 (EPUB 방식):

1. **ZIP local file header**: `PK\x03\x04` (4 bytes, offset 0)
2. **첫 ZIP entry**: 이름이 `mimetype` 이며, STORED (무압축), 내용이 정확히 `application/vnd.docunote.document+zip` (UTF-8, 끝 개행 trim 허용)

### 2.4 식별 정책

- **확장자 우선** (빠른 경로, I/O 없음): 확장자가 `.dnote` 면 magic 검증 생략
- **확장자 폴백** (정확한 경로): 확장자가 다르면 magic bytes 검증
- 파일명을 신뢰할 수 없는 문맥(가져오기 검증 게이트의 임시 파일 등)에서는 확장자 우선을 적용하지 않고 Magic Bytes 검사만으로 판정한다

---

## 3. Container Structure (ZIP)

### 3.1 Entry Order (필수)

`.dnote` ZIP 컨테이너는 다음 순서로 entry 를 가져야 합니다:

1. `mimetype` — STORED, 첫 entry, 매직 바이트 역할
2. `media/*` — STORED, 미디어 바이너리 (이미지 등, 0개 이상)
3. `document.json` — DEFLATED level 6, 도메인 직렬화 결과
4. `manifest.json` — DEFLATED level 6, 마지막 entry, parts 인덱스 + 체크섬

순서 정책 근거:
- `mimetype` 첫 entry: EPUB 호환 (file(1) 식별 용이)
- `media/*` 먼저: 큰 binary 를 앞에 배치하여 streaming reader 친화
- `manifest.json` 마지막: writer 가 모든 part 의 SHA-256 누적 후 작성 가능 (1-pass)

### 3.2 ZIP 인코딩

- ZIP entry name 인코딩: UTF-8
- ZIP general purpose bit 11 (UTF-8 flag) 설정

### 3.3 압축 정책

| Part | 압축 |
|------|:---:|
| `mimetype` | STORED |
| `manifest.json` | DEFLATED level 6 |
| `document.json` | DEFLATED level 6 |
| `media/*` | STORED |

DEFLATE level 6 근거: 압축비/속도 균형. `media/*` 는 PNG/JPEG/WebP 등 이미 압축된 형식 → 재압축 비효율로 STORED.

---

## 4. mimetype Entry

| 항목 | 값 |
|------|------|
| Entry name | `mimetype` |
| 압축 방식 | `STORED` (no compression) |
| 위치 | ZIP 첫 entry |
| 인코딩 | UTF-8 |
| 내용 | `application/vnd.docunote.document+zip` |
| 끝 개행 | 없음 (writer); reader 는 `\n`/`\r` trim 허용 |

`STORED` entry 는 ZIP 사양상 작성 전에 다음 필드를 미리 설정해야 합니다:

- `ZipEntry.size` = byte length
- `ZipEntry.compressedSize` = byte length (STORED 이므로 동일)
- `ZipEntry.crc` = CRC32 of bytes

---

## 5. manifest.json

### 5.1 위치 및 압축

- Entry name: `manifest.json`
- 압축: DEFLATED level 6
- 위치: ZIP 마지막 entry

### 5.2 스키마

```json
{
  "format": "dnote",
  "formatVersion": "2.6",
  "appVersion": "0.x",
  "displayName": "회의 노트 2026-05-03",
  "createdAt": "2026-05-03T15:00:00.000Z",
  "modifiedAt": "2026-05-03T18:30:00.000Z",
  "parts": [
    {
      "name": "document.json",
      "type": "application/json",
      "required": true,
      "checksum": "sha256:e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
    },
    {
      "name": "media/img-9b6f2c4e-1a3d-4ab5-9c11-2d3e4f5a6b7c.png",
      "type": "image/png",
      "required": false,
      "checksum": "sha256:..."
    }
  ]
}
```

### 5.3 필드 정의

| 필드 | 타입 | 필수 | 검증 규칙 | 비고 |
|------|------|:---:|------|------|
| `format` | string | O | `== "dnote"` (정확히 일치, 대소문자 구분) | 다른 ZIP 기반 형식과 식별 |
| `formatVersion` | string | O | `^(0\|[1-9]\d*)\.(0\|[1-9]\d*)$` | "Major.Minor" 형식. v2.7 schema 는 항상 `"2.6"`. Loose Major 호환 — v2.x reader 는 `"2.x"` 모두 수용 |
| `appVersion` | string | O | 비어있을 수 있음 | `BuildConfig.VERSION_NAME` |
| `displayName` | string | X (기본 `""`) | 비어있을 수 있음 | `Document.metadata.displayName` (SSoT) 의 직렬화 사본. DocumentRepository 가 `save` 시점에 자동 동기화 (§5.6). 라이브러리 그리드 fast path 와 인덱스 자가 복구에 사용 |
| `createdAt` | string | O | ISO-8601 UTC | writer 가 `Instant.now().toString()` 주입 |
| `modifiedAt` | string | O | ISO-8601 UTC | 저장 시점 갱신 |
| `parts` | array | O | 빈 배열 허용 | document.json + media/* 의 메타데이터 |

### 5.4 parts 항목 (DnotePartEntry)

| 필드 | 타입 | 필수 | 검증 규칙 |
|------|------|:---:|------|
| `name` | string | O | 비어있지 않음. ZIP entry 이름과 정확히 일치 |
| `type` | string | O | 비어있지 않음. MIME 타입 (예: `application/json`, `image/png`) |
| `required` | boolean | X (기본 false) | `true` → 누락 시 손상으로 판정. `false` → 누락 허용 (forward compat) |
| `checksum` | string | O | `"sha256:" + 64자 hex 소문자` (총 71자) |

### 5.5 자기 참조 회피

- `manifest.json` **자체** 의 체크섬은 `parts` 에 포함하지 않음 (자기 참조 불가)
- `mimetype` entry 의 체크섬도 `parts` 에 포함하지 않음 (관례, 내용 고정 + magic 검증으로 대체)

### 5.6 displayName 정책 — SSoT 와 동기화 책임

#### 5.6.1 SSoT (Single Source of Truth)

**`Document.metadata.displayName` (Domain Model) 이 displayName 의 단일 진북** 입니다. `manifest.json` 의 `displayName` 은 SSoT 의 직렬화 사본으로, 라이브러리 그리드 / 외부 공유 시점에 `document.json` 전체 파싱 없이 displayName 을 빠르게 읽기 위한 캐시 역할만 합니다.

#### 5.6.2 동기화 책임자 — DocumentRepository

`manifest.json.displayName` 은 **DocumentRepository (Data Layer) 가 `save` 시점에 자동 동기화** 합니다. writer 는 `Document.metadata.displayName` 만 다루며, manifest 의 displayName 필드를 별도로 다루지 않습니다.

```kotlin
// DocumentRepository (Data Layer) save 흐름
suspend fun save(uri: Uri, document: Document) {
    val displayName = document.metadata?.displayName ?: ""

    val manifest = Manifest(
        formatVersion = "2.6",
        displayName = displayName,        // SSoT 로부터 자동 동기화
        parts = listOf(
            DnotePartEntry("document.json", documentChecksum),
            // ...
        )
    )
    // mimetype / manifest.json / document.json / media/ 를 ZIP 에 기록
}
```

#### 5.6.3 책임 분배 (SRP)

| 컴포넌트 | 책임 | manifest.json.displayName 직접 변경? |
|---------|------|:---:|
| **사용자 / Editor / Library UI** | `Document.metadata.displayName` 변경 (rename / 입력 등) | X |
| **Application Layer (ViewModel / Use Case)** | `Document.metadata` 갱신 후 `DocumentRepository.save()` 호출 | X |
| **DocumentRepository (Data Layer)** | save 시점에 SSoT → manifest.json.displayName 자동 동기화 | O (유일) |
| **manifest.json reader (Library 빠른 리스팅)** | manifest 의 displayName 필드 읽기 (read-only) | X |

**SRP**: manifest.json 의 displayName 직접 변경 권한은 DocumentRepository 단일 컴포넌트만 보유합니다. Editor / Library / 사용자 입력 path 는 `Document.metadata.displayName` 만 다룹니다 — 이로써 displayName 변경의 진입점이 단일화되고 동기화 누락을 정적으로 방지합니다.

#### 5.6.4 reader 우선순위 — document.json 우선

`document.json` 과 `manifest.json` 의 displayName 이 모두 존재하는 경우 reader 의 우선순위는 다음과 같습니다.

1. **`document.json` 의 `metadata.displayName` 이 `null` 이 아닌 값으로 존재** → 이 값을 사용 (SSoT)
2. **그 외** (`metadata` 자체가 없거나 `displayName` 이 `null`) → `manifest.json` 의 `displayName` 사용 (캐시 fallback)

#### 5.6.5 Library 빠른 리스팅 — manifest.json 단독 읽기

라이브러리 그리드 / 그리드 카드 표시 시 reader 는 **`manifest.json` 만 읽고 `document.json` 디시리얼라이즈를 건너뛸 수 있습니다**. document.json 은 일반적으로 manifest 보다 훨씬 큰 크기이므로 이 fast path 는 라이브러리 그리드 렌더의 핵심 성능 정책입니다.

이 fast path 가 정확하게 동작하려면 §5.6.2 의 자동 동기화가 필수입니다 — manifest.json.displayName 이 SSoT 와 동기화되어 있지 않으면 그리드에 stale 이름이 표시됩니다.

#### 5.6.6 불일치 발생 시 자가 복구

reader 가 두 값의 불일치를 감지한 경우 (외부 도구가 manifest 만 변경했거나 부분 쓰기 / 외부 corruption 등):

- **표시 시점**: §5.6.4 의 우선순위에 따라 `document.json` 의 값을 사용 (SSoT 우선)
- **자가 복구**: 다음 `DocumentRepository.save()` 시점에 SSoT 기준으로 manifest.json 이 자동 재기록되어 정합성 회복

reader 는 불일치를 즉시 수정하기 위해 추가 쓰기를 발생시키지 않습니다 (read-only 동작은 read-only 유지).

### 5.7 formatVersion

- v2.7 schema 의 manifest 는 항상 `"formatVersion": "2.6"`.
- reader 는 `formatVersion` 의 major 값으로 분기합니다 (§8.3 formatVersion bump 정책).
- v2.7 reader 는 v2.3~v2.6 .dnote 도 Loose Major 호환으로 정상 로드. v2.3~v2.6 reader 는 본 명세 schema 로 저장된 .dnote (wire `"2.6"`) 도 동일하게 Loose Major 호환으로 로드 (`ignoreUnknownKeys` 로 `ImageElement.style` 등 신규 필드 흡수).
- 문서 명세 버전과 wire `formatVersion` 은 독립 lineage 입니다 — 본 명세 (문서 v2.7) 가 기술하는 wire schema 의 `formatVersion` 은 `"2.6"` 이며, 1:1 재정렬하지 않습니다.

---

## 6. document.json

### 6.1 최상위 구조 (Document)

```kotlin
@Serializable
class Document(
    val id: DocumentId,
    val pages: List<Page>,
    val metadata: DocumentMetadata? = null
) {
    // Domain Model invariant 는 reader 검증에서 확인 (§9)
}
```

JSON 형식:

```json
{
  "id": "doc-uuid-1",
  "pages": [
    { "type": "permanent", "id": "page-uuid-1", ... },
    { "type": "ephemeral", "id": "page-uuid-2", ... },
    { "type": "ephemeral", "id": "page-uuid-3", ... }
  ],
  "metadata": {
    "displayName": "회의 노트 2026-05-03",
    "createdAt": "2026-05-03T15:00:00Z",
    "modifiedAt": "2026-05-03T18:30:00Z"
  }
}
```

| 필드 | 타입 | 필수 | 비고 |
|------|------|:---:|------|
| `id` | string | O | `DocumentId.raw` (value class inline) |
| `pages` | array | O | `List<Page>` polymorphic JSON array (§6.2) |
| `metadata` | object \| null | X | `DocumentMetadata` 직렬화. `null` 허용 |

`pages` 는 PermanentPage 다음에 그 자식 EphemeralPage 들이 자연 순서로 평탄 배치됩니다 (Domain Model invariant I-D4).

### 6.2 Page (sealed class) — Polymorphic

#### 6.2.1 Polymorphic Discriminator 정책

`Page` 는 `sealed class` 이며, `kotlinx.serialization` 의 sealed polymorphism 으로 직렬화됩니다. discriminator 키와 자식 식별자는 다음과 같이 명시 고정합니다.

```kotlin
val json = Json {
    classDiscriminator = "type"   // 명시 고정 (default "class" 대체)
    ignoreUnknownKeys = true      // forward compatibility
    encodeDefaults = true
}
```

| Kotlin 클래스 | `@SerialName` discriminator | JSON `"type"` 값 |
|---|---|---|
| `PermanentPage` | `@SerialName("permanent")` | `"permanent"` |
| `EphemeralPage` | `@SerialName("ephemeral")` | `"ephemeral"` |

#### 6.2.2 PermanentPage

```kotlin
@Serializable
@SerialName("permanent")
class PermanentPage(
    override val id: PageId,
    override val pageSettings: PageSettings,
    override val overlays: List<PageElement>,
    val flow: TextFlow,
    val ephemeralPageIds: List<PageId> = emptyList()
) : Page()
```

JSON 예시:

```json
{
  "type": "permanent",
  "id": "page-uuid-1",
  "pageSettings": {
    "pageSize": { "widthEmu": 7560000, "heightEmu": 10692000 },
    "margins": { "top": 1440000, "right": 1440000, "bottom": 1440000, "left": 1440000 },
    "orientation": "Portrait"
  },
  "flow": {
    "paragraphs": [
      { "id": "para-uuid-1", "format": { ... }, "runs": [ ... ] }
    ]
  },
  "ephemeralPageIds": ["page-uuid-2", "page-uuid-3"],
  "overlays": [
    { "type": "stroke", "id": "elem-uuid-1", "bounds": { ... }, "zOrder": 0, ... }
  ]
}
```

| 필드 | 타입 | 필수 | 비고 |
|------|------|:---:|------|
| `type` | string | O | discriminator, 항상 `"permanent"` |
| `id` | string | O | `PageId.raw` |
| `pageSettings` | object | O | §6.7 |
| `flow` | object | O | §6.3 — 자기 텍스트 흐름. **항상 존재** (빈 흐름이라도 보유, nullable 아님) |
| `ephemeralPageIds` | array<string> | X (기본 `[]`) | 자식 EphemeralPage 의 PageId 들. 흐름 sequence 순서로 정렬 |
| `overlays` | array | X (기본 `[]`) | `List<PageElement>` polymorphic (§6.6) |

#### 6.2.3 EphemeralPage

```kotlin
@Serializable
@SerialName("ephemeral")
class EphemeralPage(
    override val id: PageId,
    override val pageSettings: PageSettings,
    override val overlays: List<PageElement>,
    val flowRange: FlowRange
) : Page()
```

JSON 예시:

```json
{
  "type": "ephemeral",
  "id": "page-uuid-2",
  "pageSettings": {
    "pageSize": { "widthEmu": 7560000, "heightEmu": 10692000 },
    "margins": { "top": 1440000, "right": 1440000, "bottom": 1440000, "left": 1440000 },
    "orientation": "Portrait"
  },
  "overlays": [],
  "flowRange": { "startParaIndex": 5, "startCharInPara": 0, "endParaIndex": 8, "endCharInPara": 0 }
}
```

| 필드 | 타입 | 필수 | 비고 |
|------|------|:---:|------|
| `type` | string | O | discriminator, 항상 `"ephemeral"` |
| `id` | string | O | `PageId.raw` |
| `pageSettings` | object | O | §6.7 — 부모 PermanentPage `pageSettings` 의 사본 (snapshot, 불변) |
| `overlays` | array | O | **invariant: 빈 배열 `[]`**. 비어있지 않으면 wellformedness 위반 (§9.1) |
| `flowRange` | object | O | §6.4 — 부모 PermanentPage `flow.paragraphs` 의 char-level viewport (표시 경계의 정본이 아니라 파생 힌트 — §6.4) |

EphemeralPage 는 자기 흐름 (`flow`) 을 보유하지 않습니다 (`flow` 필드 없음 — 직렬화 형태에 존재 자체가 없음).

### 6.3 TextFlow

```kotlin
@Serializable
class TextFlow(
    val paragraphs: List<Paragraph>
)
```

JSON:

```json
{
  "paragraphs": [
    { "id": "para-uuid-1", "format": { ... }, "runs": [ ... ] },
    { "id": "para-uuid-2", "format": { ... }, "runs": [ ... ] }
  ]
}
```

| 필드 | 타입 | 필수 | 비고 |
|------|------|:---:|------|
| `paragraphs` | array | O | 빈 배열 허용 (빈 흐름) |

`TextFlow` 는 `PermanentPage.flow` 안에 nested 직렬화됩니다. 별도의 `TextFlowId` 는 존재하지 않으며 (Domain Model spec §3.5), PermanentPage.id 가 흐름의 owner 식별 역할을 합니다.

### 6.4 FlowRange

```kotlin
@Serializable
data class FlowRange(
    val startParaIndex: Int,
    val startCharInPara: Int,
    val endParaIndex: Int,
    val endCharInPara: Int   // exclusive (사전적 비교 기준)
)
```

JSON:

```json
{ "startParaIndex": 5, "startCharInPara": 0, "endParaIndex": 8, "endCharInPara": 0 }
```

| 필드 | 타입 | 필수 | 비고 |
|------|------|:---:|------|
| `startParaIndex` | integer | O | 시작 paragraph 인덱스 (inclusive, 0-based) |
| `startCharInPara` | integer | O | 시작 paragraph 안 char offset (inclusive, 0-based). paragraph 의 textLength 안 |
| `endParaIndex` | integer | O | 종료 paragraph 인덱스 |
| `endCharInPara` | integer | O | 종료 paragraph 안 char offset (exclusive, 사전적 비교 기준). `(startParaIndex, startCharInPara) == (endParaIndex, endCharInPara)` 면 빈 범위 (자동 소멸 트리거) |

paragraph 가 단일 페이지 안에 들어가는 정상 케이스에서는 `flowRange` 가 paragraph 경계로 정렬됩니다 (`startCharInPara == 0`, `endCharInPara == 0`). paragraph 한 페이지 초과 케이스에서는 `flowRange` 가 paragraph 안의 줄 분할 위치 char offset 을 가리킵니다.

빈 범위 (`(startParaIndex, startCharInPara) == (endParaIndex, endCharInPara)`) 직렬화 자체는 합법입니다 — 자동 소멸은 LayoutEngine 단계에서 처리됩니다.

**지위 — wire 필드와 표시 권위의 분리**: `flowRange` 는 그것을 직렬화한 엔진의 line 격자를 기준으로 절단된 값입니다. 이 필드 자체·wire 포맷·`DnoteFormatVersion` 은 이 절이 규정하는 그대로이고, **소비 시점의 표시 권위**는 별도 층이 갖습니다: reader 가 열어들인 `flowRange` 는 표시 시 그대로 쓰이지 않고, 매체 export·화면 로드가 자기 엔진으로 재-layout 한 산출로 대체되거나([Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) §3.6, [ADR-0038](/Docs/Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅)), 재-layout 을 거치지 않은 경로에서는 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §13.5 의 `computePageTextSlice` 경계 스냅이 소비 격자 기준으로 재해석합니다. §9.1 의 W-7~W-9 wellformedness 검증(사전적 비교·부모 char range 유효성·인접 자식 정렬)은 이 필드 자신의 내부 정합만 다루는 저장 시점 규정이라 표시 권위와 층이 다르며, 검증 결정론은 그 층 안에서 닫혀 있습니다.

### 6.5 Paragraph + Run

#### 6.5.1 Paragraph

```kotlin
@Serializable
class Paragraph(
    val id: ParagraphId,
    val format: ParagraphFormat,
    val runs: List<Run>
)
```

JSON:

```json
{
  "id": "para-uuid-1",
  "format": {
    "alignment": "LEFT",
    "leftIndent": 0,
    "rightIndent": 0,
    "firstLineIndent": 0,
    "lineSpacing": 1.0,
    "spaceBefore": 0,
    "spaceAfter": 0
  },
  "runs": [
    { "id": "run-uuid-1", "text": "안녕하세요", "format": { ... } },
    { "id": "run-uuid-2", "text": " 반갑습니다", "format": { ... } }
  ]
}
```

| 필드 | 타입 | 필수 | 비고 |
|------|------|:---:|------|
| `id` | string | O | `ParagraphId.raw` |
| `format` | object | O | §6.5.3 |
| `runs` | array | O | 빈 배열 허용 |

`Paragraph` 는 `TextFlow.paragraphs` 안에서 사용되는 텍스트 흐름의 단위입니다.

#### 6.5.2 Run

```kotlin
@Serializable
class Run(
    val id: RunId,
    val text: String,
    val format: TextFormat
)
```

JSON:

```json
{
  "id": "run-uuid-1",
  "text": "Hello World",
  "format": {
    "fontFamily": "SANS_SERIF",
    "fontSize": 22,
    "bold": false,
    "italic": false,
    "underline": false,
    "strikethrough": false,
    "color": -16777216
  }
}
```

| 필드 | 타입 | 필수 | 비고 |
|------|------|:---:|------|
| `id` | string | O | `RunId.raw` |
| `text` | string | O | 빈 문자열 허용 |
| `format` | object | O | §6.5.4 |

#### 6.5.3 ParagraphFormat

```kotlin
@Serializable
data class ParagraphFormat(
    val alignment: TextAlignment = TextAlignment.LEFT,
    val leftIndent: Long = 0L,        // EMU
    val rightIndent: Long = 0L,       // EMU
    val firstLineIndent: Long = 0L,   // EMU (음수 가능: 내어쓰기)
    val lineSpacing: Float = 1.0f,    // 배수 (1.0 = 100%)
    val spaceBefore: Long = 0L,       // EMU (0 이상)
    val spaceAfter: Long = 0L         // EMU (0 이상)
)

@Serializable
enum class TextAlignment {
    @SerialName("LEFT") LEFT,
    @SerialName("CENTER") CENTER,
    @SerialName("RIGHT") RIGHT,
    @SerialName("JUSTIFY") JUSTIFY
}
```

JSON:

```json
{
  "alignment": "LEFT",
  "leftIndent": 0,
  "rightIndent": 0,
  "firstLineIndent": 0,
  "lineSpacing": 1.0,
  "spaceBefore": 0,
  "spaceAfter": 0
}
```

#### 6.5.4 TextFormat

```kotlin
@Serializable
data class TextFormat(
    @Serializable(with = FontFamilySerializer::class)
    val fontFamily: FontFamily = FontFamily.SANS_SERIF,
    val fontSize: Int = 22,           // half-points (22 = 11pt)
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val color: Int = 0xFF000000.toInt()  // ARGB
)

@Serializable
enum class FontFamily {
    @SerialName("SANS_SERIF") SANS_SERIF,
    @SerialName("SERIF") SERIF,
    @SerialName("MONOSPACE") MONOSPACE
}
```

JSON:

```json
{
  "fontFamily": "SANS_SERIF",
  "fontSize": 22,
  "bold": true,
  "italic": false,
  "underline": false,
  "strikethrough": false,
  "color": -16777216
}
```

`fontFamily` 는 `FontFamilySerializer` 가 String enum name 으로 직렬화합니다. `fontSize` 는 ISO/IEC 29500 관례에 따라 half-points 단위 (22 = 11pt).

### 6.6 PageElement (sealed interface) — Polymorphic

#### 6.6.1 Polymorphic Discriminator 정책

`PageElement` 는 `sealed interface` 이며, `Page.overlays` 안에서 polymorphic JSON array 로 직렬화됩니다. discriminator 정책은 `Page` 와 동일한 `"type"` 키를 공유합니다.

| Kotlin 클래스 | `@SerialName` discriminator | JSON `"type"` 값 |
|---|---|---|
| `StrokeElement` | `@SerialName("stroke")` | `"stroke"` |
| `ShapeElement` | `@SerialName("shape")` | `"shape"` |
| `ImageElement` | `@SerialName("image")` | `"image"` |

공통 필드:

```kotlin
sealed interface PageElement {
    val id: ElementId
    val bounds: RectEMU
    val zOrder: Int
}
```

| 필드 | 타입 | 필수 | 비고 |
|------|------|:---:|------|
| `type` | string | O | discriminator |
| `id` | string | O | `ElementId.raw` |
| `bounds` | object | O | §6.10 (RectEMU) |
| `zOrder` | integer | O | 같은 Page overlay 안 렌더 순서 (작을수록 아래) |

#### 6.6.2 StrokeElement

손글씨 스트로크 element. 결정론적 Brush 기반 벡터 데이터를 인라인 직렬화합니다.

```kotlin
@Serializable
@SerialName("stroke")
class StrokeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val penType: PenType,
    val color: Int,             // ARGB
    val baseWidth: Float,       // points
    val points: List<StrokePoint>
) : PageElement

@Serializable
data class StrokePoint(
    val x: Long,                // EMU (Page-local)
    val y: Long,                // EMU
    val pressure: Float,        // 0.0 ~ 1.0
    val timestamp: Long
)

@Serializable
enum class PenType {
    @SerialName("PEN") PEN,
    @SerialName("PRESSURE_PEN") PRESSURE_PEN,
    @SerialName("HIGHLIGHTER") HIGHLIGHTER,
    @SerialName("ERASER") ERASER
}
```

JSON:

```json
{
  "type": "stroke",
  "id": "elem-uuid-1",
  "bounds": { "left": 1000000, "top": 2000000, "right": 1500000, "bottom": 2300000 },
  "zOrder": 0,
  "penType": "PRESSURE_PEN",
  "color": -16777216,
  "baseWidth": 2.0,
  "points": [
    { "x": 1000000, "y": 2000000, "pressure": 0.5, "timestamp": 1730000000000 },
    { "x": 1050000, "y": 2010000, "pressure": 0.7, "timestamp": 1730000000016 }
  ]
}
```

`BrushProfile` 은 `PenType` 으로부터 결정론적으로 도출 가능한 SSoT 이므로 직렬화에 포함하지 않습니다 — reader 가 `PenType` 만 읽고 BrushProfile 을 복원합니다.

#### 6.6.3 ShapeElement

기하 도형 element (선 / 사각형 / 타원 / 다각형 / 화살표 등).

```kotlin
@Serializable
@SerialName("shape")
class ShapeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val shapeType: ShapeType,
    val geometry: ShapeGeometry,
    val style: ShapeStyle = ShapeStyle.DEFAULT,
    val transform: ElementTransform = ElementTransform.IDENTITY
) : PageElement

@Serializable
enum class ShapeType(
    val minVertices: Int,
    val isClosed: Boolean,
    val supportsText: Boolean
) {
    @SerialName("LINE") LINE(minVertices = 2, isClosed = false, supportsText = false),
    @SerialName("ARROW") ARROW(minVertices = 2, isClosed = false, supportsText = false),
    @SerialName("RECTANGLE") RECTANGLE(minVertices = 2, isClosed = true, supportsText = false),
    @SerialName("ELLIPSE") ELLIPSE(minVertices = 2, isClosed = true, supportsText = false),
    @SerialName("POLYGON") POLYGON(minVertices = 3, isClosed = true, supportsText = false),
    @SerialName("TEXT_BOX") TEXT_BOX(minVertices = 2, isClosed = true, supportsText = true)
}

@Serializable
data class ShapeGeometry(
    val vertices: List<PointEMU>,
    val controlPoints: List<PointEMU> = emptyList()
)

@Serializable
data class ShapeStyle(
    val lineStyle: LineStyle = LineStyle(),
    val fillStyle: FillStyle = FillStyle()
)

@Serializable
enum class LineCap {
    @SerialName("BUTT") BUTT,
    @SerialName("ROUND") ROUND,
    @SerialName("SQUARE") SQUARE
}

@Serializable
enum class LineJoin {
    @SerialName("MITER") MITER,
    @SerialName("ROUND") ROUND,
    @SerialName("BEVEL") BEVEL
}

@Serializable
enum class LineDash {
    @SerialName("SOLID") SOLID,
    @SerialName("DASH") DASH,
    @SerialName("DOT") DOT,
    @SerialName("DASH_DOT") DASH_DOT
}

@Serializable
enum class FillType {
    @SerialName("NONE") NONE,
    @SerialName("SOLID") SOLID
}

@Serializable
data class LineStyle(
    val color: Int = 0xFF000000.toInt(),
    val width: Float = 2.0f,
    val dashPattern: LineDash = LineDash.SOLID,
    val capStyle: LineCap = LineCap.ROUND,
    val joinStyle: LineJoin = LineJoin.ROUND
)

@Serializable
data class FillStyle(
    val type: FillType = FillType.NONE,
    val color: Int = 0xFFFFFFFF.toInt(),
    val alpha: Int = 255
)

@Serializable
data class ElementTransform(
    val offsetX: Long = 0L,
    val offsetY: Long = 0L,
    val rotation: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f
)
```

JSON 예시 (사각형):

```json
{
  "type": "shape",
  "id": "elem-uuid-2",
  "bounds": { "left": 500000, "top": 500000, "right": 2500000, "bottom": 1500000 },
  "zOrder": 1,
  "shapeType": "RECTANGLE",
  "geometry": {
    "vertices": [
      { "x": 500000, "y": 500000 },
      { "x": 2500000, "y": 1500000 }
    ],
    "controlPoints": []
  },
  "style": {
    "lineStyle": { "color": -16777216, "width": 2.0, "dashPattern": "SOLID", "capStyle": "ROUND", "joinStyle": "ROUND" },
    "fillStyle": { "type": "NONE", "color": -1, "alpha": 255 }
  },
  "transform": { "offsetX": 0, "offsetY": 0, "rotation": 0.0, "scaleX": 1.0, "scaleY": 1.0 }
}
```

#### 6.6.4 ImageElement

이미지 element. 이미지 바이너리는 `media/` 파트로 분리되며, 모델은 `referenceKey` 만 보유합니다 (인라인 data 없음). 실 이미지 픽셀 크기는 `referenceKey` 가 가리키는 media 파트에서 디코딩 시점에 결정되며, 모델은 `bounds` (Page-local EMU 시각 크기) 만 보유합니다.

```kotlin
@Serializable
@SerialName("image")
class ImageElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val referenceKey: String,        // "media/img-{UUID}.{ext}"
    val mimeType: String,            // "image/png" / "image/jpeg" / "image/webp"
    val transform: ElementTransform = ElementTransform.IDENTITY,
    val style: ImageStyle = ImageStyle.DEFAULT
) : PageElement

@Serializable
data class ImageStyle(
    val border: LineStyle? = null,   // null = 테두리 없음
    val crop: ImageCrop? = null      // null = crop 없음 (예약 필드)
) {
    companion object {
        val DEFAULT = ImageStyle()   // 테두리 없음, crop 없음
    }
}

@Serializable
data class ImageCrop(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
)
```

- **`style.border`** ([LineStyle](#663-shapeelement) 재사용 — ShapeElement 외곽선과 동일 wire 형상): 이미지 영구 테두리. `null` = 테두리 없음. `width` 는 Points 단위 (렌더링 시 매체 DPI 변환).
- **`style.crop`**: 소스 이미지 crop 영역 — **wire 자리만 정의된 예약 필드**. reader / writer 는 값을 보존하되 렌더링 · 편집은 미적용. `null` = crop 없음. 좌표는 정규화 분율 (0.0 ~ 1.0, 전체 이미지 = `(0, 0, 1, 1)`) 로, 소스 픽셀 해상도와 무관. 의미 계약 (적용 시점 기준): `0.0 <= left < right <= 1.0`, `0.0 <= top < bottom <= 1.0`.
- **`style` 기본값 (`ImageStyle.DEFAULT`) 은 backward 호환의 필수 장치**: `style` 키가 없는 구버전 .dnote 디코드 시 기본값 (테두리 없음 / crop 없음) 이 적용됩니다.

JSON (writer 는 `encodeDefaults` + `explicitNulls` 로 `style` 키를 항상 기록하며, `border` / `crop` 부재는 명시적 `null` 로 직렬화):

```json
{
  "type": "image",
  "id": "elem-uuid-3",
  "bounds": { "left": 1000000, "top": 3000000, "right": 4000000, "bottom": 5000000 },
  "zOrder": 2,
  "referenceKey": "media/img-elem-uuid-3.png",
  "mimeType": "image/png",
  "transform": { "offsetX": 0, "offsetY": 0, "rotation": 0.0, "scaleX": 1.0, "scaleY": 1.0 },
  "style": { "border": null, "crop": null }
}
```

테두리 설정 예시 (`color` 는 ARGB Int 의 부호 있는 십진 표기 — ShapeElement `lineStyle` wire 와 동일 규약):

```json
{
  "type": "image",
  "id": "elem-uuid-4",
  "bounds": { "left": 1000000, "top": 3000000, "right": 4000000, "bottom": 5000000 },
  "zOrder": 3,
  "referenceKey": "media/img-elem-uuid-4.png",
  "mimeType": "image/png",
  "transform": { "offsetX": 0, "offsetY": 0, "rotation": 0.0, "scaleX": 1.0, "scaleY": 1.0 },
  "style": {
    "border": { "color": -16777216, "width": 3.0, "dashPattern": "DASH", "capStyle": "ROUND", "joinStyle": "ROUND" },
    "crop": null
  }
}
```

`referenceKey` 는 `media/` 디렉토리 안 ZIP entry name 과 정확히 일치합니다 (§7).

### 6.7 PageSettings

```kotlin
@Serializable
data class PageSettings(
    val pageSize: PageSize,
    val margins: PageMargins,
    val orientation: Orientation = Orientation.Portrait
)

@Serializable
data class PageSize(
    val widthEmu: Long,
    val heightEmu: Long
)

@Serializable
data class PageMargins(
    val left: Long,
    val top: Long,
    val right: Long,
    val bottom: Long
)

@Serializable
enum class Orientation {
    @SerialName("Portrait") Portrait,
    @SerialName("Landscape") Landscape
}
```

JSON (A4 / 40mm 사방 / portrait):

```json
{
  "pageSize": { "widthEmu": 7560000, "heightEmu": 10692000 },
  "margins": { "top": 1440000, "right": 1440000, "bottom": 1440000, "left": 1440000 },
  "orientation": "Portrait"
}
```

ISO 216 (A4 / A5 / B5 등) 표준과 사용자 정의 모두 EMU 값으로 직렬화됩니다 (preset 정보는 별도 필드 없이 EMU 값 자체로 표현). EphemeralPage 의 `pageSettings` 는 부모 PermanentPage `pageSettings` 의 사본이므로 동일 값으로 직렬화됩니다.

### 6.8 DocumentMetadata

```kotlin
@Serializable
data class DocumentMetadata(
    val displayName: String? = null,
    val createdAt: Instant? = null,
    val modifiedAt: Instant? = null
)
```

JSON:

```json
{
  "displayName": "회의 노트 2026-05-02",
  "createdAt": "2026-05-02T15:00:00Z",
  "modifiedAt": "2026-05-02T18:30:00Z"
}
```

| 필드 | 타입 | 필수 | 비고 |
|------|------|:---:|------|
| `displayName` | string \| null | X | nullable. 라이브러리 표시 이름 |
| `createdAt` | string \| null | X | ISO-8601 (`kotlinx.datetime.Instant`). nullable |
| `modifiedAt` | string \| null | X | ISO-8601 (`kotlinx.datetime.Instant`). nullable |

`Document.metadata` 자체가 nullable 입니다 — `null` 이면 JSON 에서 `"metadata": null` 또는 키 부재.

### 6.9 식별자 (value class)

모든 식별자는 `@JvmInline value class` 로 정의되며, 직렬화는 underlying `String` 으로 inline 처리됩니다.

```kotlin
@JvmInline
@Serializable
value class DocumentId(val raw: String)

@JvmInline
@Serializable
value class PageId(val raw: String)

@JvmInline
@Serializable
value class ElementId(val raw: String)

@JvmInline
@Serializable
value class ParagraphId(val raw: String)

@JvmInline
@Serializable
value class RunId(val raw: String)
```

JSON 표현은 단순 string (객체 wrapping 없음):

```json
"id": "page-uuid-1"
```

`raw` 의 권장 값 형식은 RFC 4122 UUID v4 문자열입니다. 단, reader 는 임의의 비어있지 않은 string 을 허용합니다 (writer 는 UUID v4 권장).

| 식별자 | 유일 범위 |
|--------|----------|
| `DocumentId` | 앱 전역 (라이브러리 차원) |
| `PageId` | Document 안 |
| `ElementId` | Document 안 |
| `ParagraphId` | TextFlow 안 |
| `RunId` | Paragraph 안 |

### 6.10 좌표 / 기하 타입 (RectEMU / PointEMU)

Domain Layer 의 `RectEMU` / `PointEMU` 는 `@Serializable data class` 로 정의되며, 직렬화 / 역직렬화는 다음 wire format 으로 수행됩니다.

```kotlin
@Serializable
data class RectEMU(
    val left: Long,
    val top: Long,
    val right: Long,
    val bottom: Long
)

@Serializable
data class PointEMU(
    val x: Long,
    val y: Long
)
```

JSON:

```json
{ "left": 1000000, "top": 2000000, "right": 1500000, "bottom": 2300000 }
```

```json
{ "x": 1500000, "y": 2300000 }
```

| 타입 | 필드 | 의미 |
|------|------|------|
| `RectEMU` | `left` / `top` / `right` / `bottom` | EMU 단위 (`Long`). Page 좌상단 = `(0, 0)` 기준 절대 좌표. `right >= left && bottom >= top` 보장 |
| `PointEMU` | `x` / `y` | EMU 단위 (`Long`) |

좌표 단위는 EMU (`Long`). `width` / `height` / `centerX` / `centerY` 는 `RectEMU` 의 파생 속성으로, 직렬화에는 포함되지 않습니다 (`right - left` 등으로 reader 가 도출).

---

## 7. media/ 디렉토리

### 7.1 referenceKey 명명 규칙

- 형식: `media/img-{UUID}.{ext}`
- `{UUID}` = `UUID.randomUUID()` 로 발급된 고유 식별자
- `{ext}` = §7.2 의 mimeType → 확장자 매핑
- 예: `media/img-9b6f2c4e-1a3d-4ab5-9c11-2d3e4f5a6b7c.png`

`ImageElement.referenceKey` 의 값은 ZIP entry name 과 **정확히 일치** 해야 합니다.

### 7.2 지원 MIME / 확장자

| MIME | 확장자 |
|------|------|
| `image/png` | `png` |
| `image/jpeg` | `jpg` |
| `image/webp` | `webp` |

지원되지 않는 mimeType 은 writer 단계에서 거부됩니다.

### 7.3 압축

- **STORED** (무압축) — PNG/JPEG/WebP 는 이미 압축된 형식
- STORED 작성 요구사항: `size`, `compressedSize`, `crc` 사전 설정 필수

### 7.4 무결성

- 각 미디어 entry 의 SHA-256 은 manifest.parts 에 명시
- `required = false` 정책 (Loose) — 누락 자체는 manifest 차원에서 허용. 단 `ImageElement.referenceKey` 가 가리키는 entry 가 ZIP 안에 없으면 wellformedness 위반 (§9.1)

---

## 8. Polymorphic Discriminator 정책

### 8.1 sealed class @SerialName 매핑

본 명세에서 사용하는 sealed 다형 직렬화의 단일 진실 공급원 (SSoT) 매핑은 다음과 같습니다.

| sealed | 자식 | `@SerialName` | discriminator |
|---|---|---|---|
| `Page` | `PermanentPage` | `"permanent"` | `"type"` |
| `Page` | `EphemeralPage` | `"ephemeral"` | `"type"` |
| `PageElement` | `StrokeElement` | `"stroke"` | `"type"` |
| `PageElement` | `ShapeElement` | `"shape"` | `"type"` |
| `PageElement` | `ImageElement` | `"image"` | `"type"` |

discriminator 키는 모든 sealed 계층에서 **공통으로 `"type"`** 을 사용합니다 (`Json.classDiscriminator = "type"` 명시).

### 8.2 Forward Compatibility — ignoreUnknownKeys

```kotlin
val json = Json {
    classDiscriminator = "type"
    ignoreUnknownKeys = true   // 핵심 정책: 미지정 필드 무시
    encodeDefaults = true      // default 값도 명시 인코딩 (호환성 유지)
}
```

- **알 수 없는 필드**: 미래 minor 가 추가한 신규 필드 (예: `Run.fontVariant`) 는 v2.7 reader 가 무시하고 통과합니다.
- **알 수 없는 sealed 자식 (`"type"` 값)**: v2.7 reader 가 모르는 discriminator 값 (예: 미래 v2.x 가 추가한 `"chart"`) 을 만나면 `kotlinx.serialization.SerializationException` 이 발생합니다. 본 명세에서는 알 수 없는 자식의 fallback 정책을 정의하지 않습니다 (확장 정책 §8.4).
- **JSON number 의 Int/Long 폭**: kotlinx-serialization 의 JSON number 는 Int / Long 폭에 무관하게 동일 wire format (decimal 정수 표기) 으로 직렬화됩니다. Int 디코더와 Long 디코더 사이의 자연 호환으로 양방향 forward / backward compat 이 자동 보장됩니다.
- **default 명시 인코딩**: writer 는 `encodeDefaults = true` 로 기본값도 명시 인코딩하여, 향후 reader 가 default 변경 (예: `lineSpacing = 1.0` → `1.15`) 을 안전하게 흡수합니다.
- **명시적 null 직렬화**: `explicitNulls` 는 kotlinx.serialization JSON 기본값 (`true`) 을 별도 설정 없이 사용합니다 — nullable 필드의 null 값이 키 생략이 아닌 명시적 `null` 로 직렬화됩니다 (§6.6.4 `ImageStyle.border` / `crop` 의 null 명시 wire 형상의 근거).

### 8.3 formatVersion bump 정책

| 변경 유형 | bump |
|------|:---:|
| 새 필드 추가 (default 있음) | minor (예: 새 default 필드 추가) |
| sealed 신규 자식 추가 (예: `"chart"`) | minor |
| JSON number 폭 변경 (Int ↔ Long, 실사용 범위 변동 없음) | minor (예: 좌표 타입 Int ↔ Long 폭 변경) |
| 기존 필드 제거 / 시맨틱 변경 / discriminator 키 변경 | **major** (`2.x` → `3.0`) |
| `referenceKey` 형식 변경 | **major** |
| ZIP entry 순서 또는 압축 방식 breaking 변경 | **major** |

버전 SSoT 는 `manifest.formatVersion` 단독입니다 (`document.json` 에는 `schemaVersion` 필드가 없음). reader 는 `manifest.formatVersion` 의 major 만 호환성 판정에 사용하며, minor 차이는 `ignoreUnknownKeys` 로 안전하게 흡수합니다 — Loose Major 검증을 통과하는 한 v2.x reader 는 v2.x 의 다른 minor 에서 작성된 .dnote 도 안전하게 로드합니다.

### 8.4 확장 정책

알 수 없는 sealed 자식 (`"type"` 값) 의 fallback 처리 (`Unknown` 자식 / soft-fail / skip) 는 v2.7 schema 에서 미정의이며 향후 schema bump 시 정의합니다.

---

## 9. Wellformedness 검증

### 9.1 Reader 검증 항목

reader 는 역직렬화 후 다음 invariant 를 검증해야 합니다 (Domain Model spec §5 와 직결).

| ID | 검증 항목 | 위반 처리 |
|----|----------|----------|
| **W-1** | `manifest.formatVersion` 의 major 일치 (v2.x reader 는 `"2.x"` 만 수용, minor 차이는 `ignoreUnknownKeys` 로 흡수). `document.json` 은 `schemaVersion` 필드를 보유하지 않으며, 버전 SSoT 는 `manifest.formatVersion` 단독 | major 불일치 시 `UnsupportedFormatVersionException` |
| **W-2** | `pages.first()` 가 PermanentPage (Domain I-D2) | wellformedness 위반 |
| **W-3** | 모든 `EphemeralPage` 가 정확히 1 개의 `PermanentPage.ephemeralPageIds` 에 등록 (Domain I-D3) | wellformedness 위반 |
| **W-4** | `PermanentPage.ephemeralPageIds` 순서가 `pages` 평탄 순서와 일치 (Domain I-D4) | wellformedness 위반 |
| **W-5** | Document 안 모든 `PageId` / `ElementId` 유일 (Domain I-D6) | wellformedness 위반 |
| **W-6** | `EphemeralPage.overlays.isEmpty()` (Domain I-EP1) | wellformedness 위반 |
| **W-7** | `EphemeralPage.flowRange` 의 `(startParaIndex, startCharInPara) <= (endParaIndex, endCharInPara)` 사전적 비교 (Domain I-EP3) | wellformedness 위반 |
| **W-8** | `EphemeralPage.flowRange` 의 char range 가 부모 `PermanentPage.flow.paragraphs` 안 유효 — `endParaIndex <= flow.paragraphs.size` 이며, `endParaIndex < flow.paragraphs.size` 인 경우 `endCharInPara <= flow.paragraphs[endParaIndex].textLength`, `endParaIndex == flow.paragraphs.size` 인 경우 `endCharInPara == 0`. 동일 패턴 start (Domain I-EP4) | wellformedness 위반 |
| **W-9** | 자식 EphemeralPage 들의 `flowRange` 가 char-level 순서대로 정렬, 겹침 없음, gap 없음 — 인접 EphemeralPage 의 `(endParaIndex, endCharInPara)` == 다음 EphemeralPage 의 `(startParaIndex, startCharInPara)` (Domain I-PP4) | wellformedness 위반 |
| **W-10** | 모든 `ImageElement.referenceKey` 가 ZIP `media/*` entry 와 1:1 매칭 | 누락 시 손상 |
| **W-11** | manifest.parts 의 `required = true` entry 가 ZIP 에 존재 + SHA-256 일치 | 손상 |
| **W-12** | 각 Paragraph 인스턴스가 정확히 하나의 TextFlow 의 `paragraphs` 에만 등장 — 객체 동일성 (IdentityHashMap 기반) (Domain I-TF4) | wellformedness 위반 |
| **W-13** | Document 안 모든 `ParagraphId` 유일 (Domain I-D7) | wellformedness 위반 |
| **W-14** | Document 안 모든 `RunId` 유일 (Domain I-D8) | wellformedness 위반 |

invariant 위반 시 reader 는 `CorruptedContainerException` 또는 도메인 검증 실패 예외 (`DeserializationException`) 로 보고합니다.

**W-7~W-9 의 적용 범위**: W-7~W-9 는 `flowRange` 필드 자신의 내부 정합(사전적 비교·부모 char range 유효성·인접 자식 간 정렬)을 **저장 시점(직렬화)** 에서만 검증합니다. §6.4 가 규정하는 표시 권위 — 소비 시점에 재-layout 산출 또는 경계 스냅이 결정하는 실제 표시 line 범위 — 는 다른 층의 문제이므로, 한쪽이 다른 쪽의 검증 결정론에 관여하지 않습니다.

### 9.2 Writer 보장 항목

writer 는 직렬화 시 다음을 보장해야 합니다.

| ID | 보장 항목 |
|----|----------|
| **WR-1** | `manifest.formatVersion = "2.6"` 주입 (`document.json` 에는 `schemaVersion` 필드 없음 — 버전 SSoT 는 `manifest.formatVersion` 단독). `flowRange` wire format 은 4 필드 (`startParaIndex` / `startCharInPara` / `endParaIndex` / `endCharInPara`) 로 직렬화. 좌표 타입 (`RectEMU` / `PointEMU`) 은 Long 으로 직렬화 (JSON number 자연 호환 — v2.3 reader 도 정상 디코딩) |
| **WR-2** | manifest `formatVersion = "2.6"`, `format = "dnote"` 주입 |
| **WR-3** | 모든 sealed class polymorphism 에 `classDiscriminator = "type"` 적용 |
| **WR-4** | `encodeDefaults = true` 로 default 값도 명시 인코딩 |
| **WR-5** | `ImageElement.referenceKey` 와 `media/*` entry name 정확 일치 |
| **WR-6** | manifest.parts 의 모든 `document.json` / `media/*` entry 에 SHA-256 명시 |
| **WR-7** | ZIP entry 순서 (mimetype → media/* → document.json → manifest.json) 준수 |
| **WR-8** | atomic write (cache → 사용자 URI 복사) |

writer 는 직렬화 전 Domain Model invariant (§9.1 의 Domain 항목들) 을 만족하는 상태에서만 직렬화를 호출하는 것이 호출자 계약입니다. invariant 가 깨진 모델의 직렬화는 수행하지 않습니다 (호출자 버그).

### 9.3 복구 전용 read 표면 — 검증 생략 (wire 무변경)

저장 실패 편집 스냅샷의 격리 보존·복구(Editor Spec §21)는 본 wire 형식을 **그대로** 재사용합니다 — 복구 사이드카는 본 §3~§8 이 정의하는 컨테이너 구조·`document.json` schema 그대로의 `.dnote` 컨테이너 사본이며, 새 스키마 필드나 별도 포맷을 도입하지 않습니다.

유일한 차이는 reader 측 검증 단계입니다. 복구 전용 read 진입점(`DnoteDocumentSerializer.deserializeForRecovery`)은 §9.1 의 W-1~W-14 항목 중 **Domain Model invariant 검증(W-2~W-9, W-12~W-14 — `DocumentValidator.validate` 호출)만 생략**합니다. 컨테이너 구조 검증(W-1 버전 · W-10 media 매칭 · W-11 체크섬)은 표준 reader 와 동일하게 수행됩니다 — 생략되는 것은 "역직렬화된 `Document` 가 도메인 관계 invariant 를 만족하는가" 뿐이며, "ZIP/JSON 이 손상되지 않았는가" 는 그대로 검사합니다.

이 read 표면은 저장 실패 시점 편집이 저장 게이트(§9.2 의 writer 호출자 계약)를 통과하지 못한 일시적 상태를 포함할 수 있다는 전제에서 존재합니다 — 그 상태를 표준 reader 로 읽으면 wellformedness 위반으로 거부되어 편집 내용 자체를 잃습니다. 이 표면의 소비자는 정확히 하나(복구 스냅샷 저장소)로 격리되며, 표준 로드 경로가 이 표면을 경유하는 것은 검증 게이트 우회이므로 금지됩니다. 반환된 `Document` 는 표준 로드 문서와 동일하게 재-layout 경로를 거쳐 표시 경계류 위반을 정규화한 뒤 편집 세션에 주입됩니다(Editor Spec §21.4) — 재-layout 으로 치유되지 않는 위반은 이후 표준 저장 게이트에서 다시 검증됩니다.

---

## 10. 본 명세의 범위

본 명세는 `.dnote` v2.7 의 **컨테이너 구조 + `document.json` schema + 다형 직렬화 정책** 만 정의합니다. 다음은 별도 명세 영역입니다.

- **Domain Model 자체 명세**: 클래스 시그니처 / invariant / 격상 알고리즘 의미 → [Domain Model Specification v0.8](/Docs/Specs/domain-model/docunote-domain-model-spec)
- **LayoutEngine 알고리즘**: boundary 검출 / EphemeralPage 자동 생성 / Reflow / 자식 재인덱싱 atomicity
- **Editor 호출 패턴**: 격상 트리거 detection / 인스턴스 교체 / cursor / selection 보존
- **RenderingPipeline 합성 알고리즘**: PermanentPage.flow + EphemeralPage.flowRange 결합 시각화
- **Reader / Writer 구현 명세**: 구체 클래스 / stream pipeline / 예외 매핑 / atomic write 구현 상세

---

## 11. 참고

### 11.1 관련 명세

- [Domain Model Specification v0.8](/Docs/Specs/domain-model/docunote-domain-model-spec) — 직렬화 대상 모델 정의 (1차 참조)
- [Editor Specification](/Docs/Specs/editor/docunote-editor-spec) §21 — §9.3 복구 전용 read 표면의 소비자(저장 실패 스냅샷 복구 사슬)

### 11.2 관련 표준

- **ZIP**: PKWARE APPNOTE v6.3.x (UTF-8 entry name, general purpose bit 11)
- **EMU 단위**: ISO/IEC 29500 (`914,400 EMU = 1 inch`, `360,000 EMU = 1 cm`)
- **ISO 216**: 페이지 크기 표준 (A4 = 210 × 297 mm = 7,560,000 × 10,692,000 EMU)
- **RFC 4122**: UUID v4 (식별자 raw 권장 형식)
- **RFC 6838**: vendor MIME tree (`application/vnd.docunote.document+zip`)
- **ISO-8601**: timestamp 표현 (`createdAt` / `modifiedAt`)

---

## 12. 관련 ADR

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0044](/Docs/Decisions/ADR-0044-복구전용검증우회read표면격리) | 복구 전용 검증 우회 read 표면의 신설과 단일 지점 격리 | §9.3 이 규정하는 `deserializeForRecovery` — 컨테이너 구조 검증은 유지하고 Domain Model invariant 검증(§9.1 의 일부 W 항목)만 생략하는 reader 변형의 결정 근거 |
| [ADR-0047](/Docs/Decisions/ADR-0047-writeAtomic전역fsync내구성계약) | writeAtomic 전역 fsync — 저장 경로의 파일 내구성 계약 | §9.2 WR-8 이 규정하는 atomic write 는 `.dnote` 를 사용자 SAF URI 로 복사하는 Export 경로다 — 앱 전용 저장소(`filesDir/library/`) 내부의 본문 write 경로는 이와 구분되는 `LocalFileManager.writeAtomic`(저장·직렬화 모듈 — `data/file`) 이 소유하며, 그 경로가 rename 전 파일 내용 fsync 를 보장하게 된 근거가 본 ADR 이다(디렉터리 엔트리 durability 는 범위 밖) |

---

**문서 종료**
