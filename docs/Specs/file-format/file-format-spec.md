# .typen 형식 Spec

## 메타데이터

| 항목 | 내용 |
|------|------|
| Date | 2026-06-11 |
| Status | Stable |
| Scope | `.typen` 컨테이너 / `document.json` schema / 다형 직렬화 정책 — wire 형식 한정. 구현(직렬화기 · 파일 I/O · 저장소)은 [Storage Spec](../storage/storage-spec.md) |
| Bounded Context | `core/storage/serializer/typen` |
| Related | [Domain Model Spec](../domain-model/domain-model-spec.md), [Storage Spec](../storage/storage-spec.md), [Library Spec](../library/library-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절의 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목에는 등급을 표기한다. 무표기 절은 금지된다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 ".typen 형식 Spec §N" 이 성립하기 위한 전제)
- 모델 계층의 invariant ID (`I-D…` / `I-PP…` / `I-EP…` / `I-FP…` / `I-TF…`) 는 [Domain Model Spec](../domain-model/domain-model-spec.md) 이 정의하며 본 문서는 인용만 한다. 본 문서 자체 invariant 는 wellformedness 검증 항목 `W-1`~`W-16`(§9.1) 와 writer 보장 항목 `WR-1`~`WR-9`(§9.2) 이다. ID 의 의미가 바뀌면 재정의하지 않고 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) 의 모듈 지도이며, 본 문서는 자기 모듈의 의존 관계를 §13.2 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반 (`{경로.kt:심볼}`) 으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다.

---

## 1. Overview [목표 설계]

### 1.1 형식 목적 [목표 설계]

`.typen` 은 **Typen 의 Page-First Domain Model** 을 손실 없이 영속화하기 위한 자체 파일 형식입니다. 본 명세는 ZIP 컨테이너 구조 + `document.json` 의 schema + sealed class 다형 직렬화 정책을 정의합니다.

직렬화 대상 모델은 [Domain Model Spec](../domain-model/domain-model-spec.md) 에 정의된 `Document → Page (PermanentPage / EphemeralPage) → TextFlow / FlowRange → Paragraph → Run` 계층과 `PageElement` (sealed: StrokeElement / ShapeElement / ImageElement) 자유 배치 element 입니다.

### 1.2 호환성 범위 [위임]

| 시나리오 | 지원 |
|---|:---:|
| 현행 writer(wire `"4.1"`) ↔ 현행 reader (양방향) | O |
| 현행 reader ← wire `"2.3"`~`"2.7"` 파일 (2.x reader 로 읽기 — 다음 저장이 4.1 로 쓴다, §18) | O |
| 현행 reader ← wire `"3.x"` 파일 (3.0 컨테이너 reader 로 읽기 — 이미지 crop 오프셋 키가 없어 0, 다음 저장이 4.1 로 쓴다, §6.6.4) | O |
| 현행 reader ← wire `"4.x"` 파일 (Loose Major 호환 — minor 무관) | O |
| wire 4.0 앱 ← wire `"4.1"` 파일 | △ (같은 Major 라 연다 — Run 의 `formula` 키를 모르므로 수식(인라인 · 블록)을 U+FFFC 글자로 읽고, 그 앱이 다시 저장하면 수식을 잃는다 — [ADR-0286](../../Decisions/ADR-0286-수식조각은Run의선택키로싣고형식을41로올린다.md), §6.5.2) |
| wire 2.x 앱 ← wire `"3.0"` · `"4.x"` 파일 | X (Major 불일치로 거부 — 의도된 대가, ADR-0215 5항) |
| wire 3.x 앱 ← wire `"4.x"` 파일 | X (Major 불일치로 거부 — 이미지 crop 값의 뜻이 바뀌어 구 앱이 잘못 그리거나 고쳐 저장하지 않게, [ADR-0277](../../Decisions/ADR-0277-이미지crop은source분율공간의평행사변형으로표현하고형식을40으로올리며committed렌더를한경로로둔다.md)) |
| Typen → PDF (단방향, Export) | O |
| Typen ↔ MS Word/.docx | X |
| Typen ↔ Google Docs | X |

### 1.3 설계 원칙 [목표 설계]

- **단순성 (KISS)**: ZIP + JSON 2-tier (XML 트리 회피)
- **무결성**: SHA-256 체크섬 (manifest 에 명시) + ZIP CRC32
- **Forward compatibility**: `Json.ignoreUnknownKeys = true` 로 미지정 필드 무시 → 미래 minor 추가 안전 흡수
- **신뢰성**: 파일 쓰기의 원자성 · 내구성은 형식이 아니라 쓰는 쪽이 정한다 — 앱 저장소 안의 `.typen` 쓰기는 원자 교체와 파일 내용 fsync 를 거치고, 사용자가 고른 외부 위치로의 내보내기는 원자적이지 않다([Storage Spec](../storage/storage-spec.md) §3 · §6)
- **자기 식별**: EPUB 방식 magic bytes (mimetype entry 0)
- **도메인 모델 1:1 직렬화**: `document.json` 은 Domain Model 의 직렬화 형식. 논리 변환 없음 (sealed class discriminator + value class inline + EMU 좌표 그대로) — 구세대 키와 겹침 층 값의 reader 관용 정규화는 이 원칙의 예외이며 §8.2 가 규정한다. 획 · 이미지 element 는 모델이 원본 대신 원본 키 · LOD 를 가지므로(원본은 본문 저장소 — [Domain Model Spec](../domain-model/domain-model-spec.md) §12) overlay 직렬화기가 원본 대신 원본 키 이름(이미지는 LOD 크기도)을 싣고 원본 · LOD 는 `document.json` 밖 항목에 둔다(3.0 — §6.6 · §16). wire 2.x 는 획 점을 `document.json` 안에 인라인으로 싣는다(§6.6.2 · §18)
- **페이지 단위 원본 항목 (3.0)**: 획 원본 · 획 LOD 는 페이지마다 이진 레코드 항목 하나로, 이미지 LOD 는 이미지마다 항목 하나로 `document.json` 밖에 둔다. 열기는 구조와 LOD 만 읽고 원본은 필요할 때 항목 단위로 읽으며, 저장은 메모리에 없는 원본의 옛 항목 바이트를 그대로 옮길 수 있다(§16 · §17)
- **Permanent-scoped TextFlow 영속화**: 텍스트 흐름은 PermanentPage 단위로 nested 직렬화. EphemeralPage 는 자기 흐름을 보유하지 않고 `flowRange` 만 직렬화 (표시 시 그대로 소비되는 값이 아니라 로드 후 재-layout 으로 대체되는 파생 힌트 — §6.4)

### 1.4 단위 / 좌표 [목표 설계]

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

## 2. File Identification [목표 설계]

### 2.1 확장자 [목표 설계]

- 확장자 (dot 제외): `typen`
- 확장자 (dot 포함): `.typen`

### 2.2 MIME Type [목표 설계]

- 값: `application/vnd.typen.document+zip`
- RFC 6838 vendor tree (`vnd.typen`) 사용
- ZIP 컨테이너이므로 `+zip` structured syntax suffix 부여

### 2.3 Magic Bytes [목표 설계]

`.typen` 파일은 다음 두 가지 검사로 식별됩니다 (EPUB 방식):

1. **ZIP local file header**: `PK\x03\x04` (4 bytes, offset 0)
2. **첫 ZIP entry**: 이름이 `mimetype` 이며, STORED (무압축), 내용이 정확히 `application/vnd.typen.document+zip` (UTF-8, 끝 개행 trim 허용 — 내용은 MIME 길이 + 2 바이트까지만 읽으므로 그보다 긴 내용은 불일치)

### 2.4 식별 정책 [목표 설계]

- **Magic Bytes 검사 하나로 판정한다** — 파일 이름 · 확장자는 보지 않는다. 앱의 식별 문맥(Import 의 스테이징 파일 · 3.0 열기)은 모두 파일 이름을 믿지 않는 문맥이다
- 첫 entry 는 이름을 먼저 보고(이름이 `mimetype` 이 아니면 내용을 읽지 않는다) 내용은 판정에 필요한 만큼만 읽는다 — magic 판정과 2.x reader 가 같은 판정 지점을 쓴다

---

## 3. Container Structure (ZIP) [목표 설계]

### 3.1 Entry Order (필수) [계약]

entry 순서의 강제력은 reader 와 writer 에서 다릅니다.

- **reader 가 강제하는 부분은 첫 entry뿐입니다** — 이름이 `mimetype` 이고 내용이 §2.3 매직 바이트와 정확히 일치해야 합니다 (위반 시 `InvalidTypenFormatException`). 그 밖의 항목은 reader 가 이름으로 조회할 뿐 순서를 검사하지 않습니다 — 3.0 reader 는 중앙 디렉터리로 찾고, 2.x reader 는 항목을 모두 읽어 이름 맵으로 찾습니다.
- **나머지 순서는 writer 보장 항목입니다 (WR-7, §9.2)** — writer(3.0)는 다음 순서로 entry 를 씁니다:

1. `mimetype` — STORED, 첫 entry, 매직 바이트 역할
2. `media/*` — STORED, 이미지 원본 바이너리 (0개 이상)
3. `lod/*.webp` — STORED, 부호화된 이미지 LOD (이미지마다 하나, 디코드할 수 없는 이미지는 없음 — §16)
4. 페이지마다 `pages/{pageId}/strokes` · `pages/{pageId}/lod` — STORED, 그 페이지 획의 원본 · LOD 레코드 항목 (획이 없는 페이지는 없음 — §16 · §17)
5. `document.json` — DEFLATED level 6, 도메인 직렬화 결과 (구조)
6. `manifest.json` — DEFLATED level 6, 마지막 entry, parts 인덱스 + 체크섬

wire 2.x 파일은 1 · 2 · 5 · 6 만 담는다(획 점은 `document.json` 안 — §18).

순서 정책 근거:
- `mimetype` 첫 entry: EPUB 호환 (file(1) 식별 용이) + reader 강제 검사 대상
- 원본 · LOD 항목 먼저: 큰 binary 를 앞에 배치하여 streaming reader 친화
- `manifest.json` 마지막: writer 가 모든 part 의 SHA-256 누적 후 작성 가능 (1-pass)

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/FormatDetector.kt:verifyMagic`(3.0 reader 첫 entry 강제) · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/FormatDetector.kt:verifyFirstEntry`(첫 entry 판정 지점 — magic 판정 · 2.x reader 공통) · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v2/TypenV2Reader.kt:readAllEntries`(2.x reader 첫 entry 강제) · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Writer.kt:write`(writer 순서 보장)

### 3.2 ZIP 인코딩 [목표 설계]

- ZIP entry name 인코딩: UTF-8
- ZIP general purpose bit 11 (UTF-8 flag) 설정

### 3.3 압축 정책 [목표 설계]

| Part | 압축 |
|------|:---:|
| `mimetype` | STORED |
| `manifest.json` | DEFLATED level 6 |
| `document.json` | DEFLATED level 6 |
| `media/*` | STORED |
| `lod/*.webp` (3.0) | STORED |
| `pages/{pageId}/strokes` · `pages/{pageId}/lod` (3.0) | STORED |

DEFLATE level 6 근거: 압축비/속도 균형. `media/*` · `lod/*.webp` 는 PNG/JPEG/WebP 등 이미 압축된 형식 → 재압축 비효율로 STORED. 획 원본 · LOD 항목은 저장이 옛 항목 바이트를 해석 없이 옮겨 쓸 수 있게 STORED 로 둔다 — 크기 · CRC 가 중앙 디렉터리에 있어 옮기기 전에 항목 머리를 쓸 수 있다([ADR-0222](../../Decisions/ADR-0222-획본문LOD의이진부호와무압축항목.md)).

---

## 4. mimetype Entry [목표 설계]

| 항목 | 값 |
|------|------|
| Entry name | `mimetype` |
| 압축 방식 | `STORED` (no compression) |
| 위치 | ZIP 첫 entry |
| 인코딩 | UTF-8 |
| 내용 | `application/vnd.typen.document+zip` |
| 끝 개행 | 없음 (writer); reader 는 `\n`/`\r` trim 허용 — 내용 전체가 MIME 길이 + 2 바이트 이내일 때 |

`STORED` entry 는 ZIP 사양상 작성 전에 다음 필드를 미리 설정해야 합니다:

- `ZipEntry.size` = byte length
- `ZipEntry.compressedSize` = byte length (STORED 이므로 동일)
- `ZipEntry.crc` = CRC32 of bytes

---

## 5. manifest.json [목표 설계]

### 5.1 위치 및 압축 [목표 설계]

- Entry name: `manifest.json`
- 압축: DEFLATED level 6
- 위치: ZIP 마지막 entry

### 5.2 스키마 [계약]

```json
{
  "format": "typen",
  "formatVersion": "4.1",
  "appVersion": "0.x",
  "displayName": "회의 노트 2026-05-03",
  "createdAt": "2026-05-03T15:00:00.000Z",
  "modifiedAt": "2026-05-03T15:00:00.000Z",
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
    },
    {
      "name": "lod/img-9b6f2c4e-1a3d-4ab5-9c11-2d3e4f5a6b7c.png.webp",
      "type": "image/webp",
      "required": true,
      "checksum": "sha256:..."
    },
    {
      "name": "pages/page-uuid-1/strokes",
      "type": "application/vnd.typen.strokes",
      "required": true,
      "checksum": "sha256:..."
    },
    {
      "name": "pages/page-uuid-1/lod",
      "type": "application/vnd.typen.stroke-lod",
      "required": true,
      "checksum": "sha256:..."
    }
  ]
}
```

writer(`TypenDocumentSerializer.serialize`)는 `createdAt` 과 `modifiedAt` 에 매 저장마다 같은 `Instant.now()` 값을 주입합니다 — 두 필드가 다른 시각을 갖는 것은 이 모델의 정상 상태가 아닙니다 (문서의 최초 생성 시각은 `Document.metadata` 가 별도로 보유하며, manifest 의 두 필드는 그 값을 승계하지 않습니다).

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenManifest.kt:TypenManifest`

### 5.3 필드 정의 [계약]

모델(`TypenManifest`)의 전 필드는 Kotlin default 값을 가지므로, "필수" 는 단일 축이 아니라 writer 와 reader 에서 의미가 갈립니다 — writer 는 항상 실값을 채우고, reader 는 필드 부재 시 default 로 관용 처리합니다 (`ignoreUnknownKeys` + Kotlin default 흡수).

| 필드 | 타입 | writer 의무 | reader 관용 (부재 시) | 검증 규칙 | 비고 |
|------|------|:---:|------|------|------|
| `format` | string | O | 기본값 `"typen"` | `== "typen"` (정확히 일치, 대소문자 구분) | 다른 ZIP 기반 형식과 식별 |
| `formatVersion` | string | O | 기본값 = 현행 wire 버전(`TypenFormatVersion.CURRENT`) | `^(0\|[1-9]\d*)\.(0\|[1-9]\d*)$` | "Major.Minor" 형식. 현행 writer 는 항상 `"4.1"`. reader 는 Major 로 판을 고른다 — `"2.x"` · `"3.x"` · `"4.x"` 수용 |
| `appVersion` | string | O | 기본값 `""` | 비어있을 수 있음 | 파일을 쓴 앱의 판. DI 가 앱의 `BuildConfig.VERSION_NAME` 을 직렬화기에 넘긴다 |
| `displayName` | string | O | 기본값 `""` | 비어있을 수 있음 | `Document.metadata.displayName` (SSoT) 의 직렬화 사본. DocumentRepository 가 `save` 시점에 자동 동기화 (§5.6). Library 가 문서 파일에서 항목을 만들 때(인덱스 스캔 재구성 · orphan 흡수) 표시명으로 읽는다 — 가져오기는 열린 문서의 `metadata.displayName`(이 필드의 원본)을 쓴다 — Library 그리드는 이 필드를 읽지 않는다 (§5.6.5) |
| `createdAt` | string | O | 기본값 `""` | ISO-8601 UTC | writer 가 `Instant.now().toString()` 주입 |
| `modifiedAt` | string | O | 기본값 `""` | ISO-8601 UTC | 저장 시점 갱신 — writer 는 `createdAt` 과 동일 시각 주입 (§5.2) |
| `parts` | array | O | 기본값 빈 배열 | 빈 배열 허용 | document.json + media/* (+ 3.0 의 lod/* · pages/*) 의 메타데이터 |

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenManifest.kt:TypenManifest`

### 5.4 parts 항목 (TypenPartEntry) [목표 설계]

| 필드 | 타입 | 필수 | 검증 규칙 |
|------|------|:---:|------|
| `name` | string | O | 비어있지 않음. ZIP entry 이름과 정확히 일치 |
| `type` | string | O | 비어있지 않음. MIME 타입 (예: `application/json`, `image/png`) |
| `required` | boolean | X (기본 false) | `true` → 누락 시 손상으로 판정. `false` → 누락 허용 (forward compat) |
| `checksum` | string | O | `"sha256:" + 64자 hex 소문자` (총 71자) |

### 5.5 자기 참조 회피 [목표 설계]

- `manifest.json` **자체** 의 체크섬은 `parts` 에 포함하지 않음 (자기 참조 불가)
- `mimetype` entry 의 체크섬도 `parts` 에 포함하지 않음 (관례, 내용 고정 + magic 검증으로 대체)

### 5.6 displayName 정책 — SSoT 와 동기화 책임 [목표 설계]

#### 5.6.1 SSoT (Single Source of Truth) [목표 설계]

**`Document.metadata.displayName` (Domain Model) 이 displayName 의 단일 진북** 입니다. `manifest.json` 의 `displayName` 은 SSoT 의 직렬화 사본으로, `document.json` 전체 파싱 없이 displayName 을 읽기 위한 캐시 역할만 합니다 (읽는 쪽은 §5.6.5).

#### 5.6.2 동기화 책임자 — DocumentRepository [계약]

`manifest.json.displayName` 은 **`TypenDocumentSerializer.serialize` 가 `Document.metadata.displayName` 에서 자동 추출해 기록** 하며, 그 트리거는 `DocumentRepository.saveDocument` 저장 경로입니다 — 추출 주체(직렬화기)와 트리거 경로(저장소)는 서로 다른 컴포넌트입니다. 호출처는 `saveDocument` 호출 **전에** `Document.metadata` 를 갱신해야 하며(`serialize` 는 외부 displayName 인자를 받지 않습니다), manifest 의 displayName 필드를 별도로 다루지 않습니다.

```kotlin
// TypenDocumentSerializer.serialize — manifest.displayName 추출·기록 지점
// (트리거는 DocumentRepository.saveDocument 저장 경로)
fun serialize(document: Document, output: OutputStream) {
    val displayName = document.metadata?.displayName ?: ""    // SSoT 추출

    val now = Instant.now().toString()
    val manifest = TypenManifest(
        formatVersion = TypenFormat.CURRENT_FORMAT_VERSION,
        displayName = displayName,        // SSoT 의 직렬화 사본
        createdAt = now,
        modifiedAt = now,                 // createdAt 과 동일 시각 (§5.2)
        parts = listOf(
            TypenPartEntry(
                name = "document.json",
                type = "application/json",
                checksum = documentChecksum
            ),
            // ...
        )
    )
    // mimetype / manifest.json / document.json / media/ 를 ZIP 에 기록
}
```

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt:serialize` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenPartEntry.kt:TypenPartEntry` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/repository/LocalDocumentRepository.kt:saveDocument` (트리거 경로)

#### 5.6.3 책임 분배 (SRP) [목표 설계]

| 컴포넌트 | 책임 | manifest.json.displayName 직접 변경? |
|---------|------|:---:|
| **사용자 / Editor / Library UI** | `Document.metadata.displayName` 변경 (rename / 입력 등) | X |
| **Application Layer (ViewModel / Use Case)** | `Document.metadata` 갱신 후 `DocumentRepository.saveDocument()` 호출 | X |
| **Library 저장소의 생성 · 이름 변경 · 편집 저장** | 쓰는 문서의 `Document.metadata.displayName` 을 항목 표시명으로 맞춘 뒤 문서 저장소에 넘김 — 편집 저장도 받은 문서의 표시명을 그대로 쓰지 않고 항목 표시명으로 맞춘다([Library Spec](../library/library-spec.md) LIB-INV15) | X |
| **저장 경로 (Data Layer — `DocumentRepository.saveDocument` → `TypenDocumentSerializer.serialize`)** | 저장 시점에 SSoT → manifest.json.displayName 자동 추출·기록 (기록 주체는 직렬화기, 트리거는 저장소) | O (유일) |
| **manifest.json reader (Library 항목 재구성 — §5.6.5)** | manifest 의 displayName 필드 읽기 (read-only) | X |

**SRP**: manifest.json 의 displayName 기록 권한은 저장 경로의 직렬화기(`TypenDocumentSerializer.serialize`) 단일 지점만 보유합니다. Editor / Library / 사용자 입력 path 는 `Document.metadata.displayName` 만 다룹니다 — 이로써 displayName 변경의 진입점이 단일화되고 동기화 누락을 정적으로 방지합니다.

#### 5.6.4 reader 우선순위 — document.json 우선 [목표 설계]

본 절은 단일 reader 구현이 강제하는 규칙이 아니라 manifest·document 두 값을 함께 읽는 소비자가 따르는 정책입니다 — 이를 구현하는 정본 reader 는 없습니다.

`document.json` 과 `manifest.json` 의 displayName 이 모두 존재하는 경우 reader 의 우선순위는 다음과 같습니다.

1. **`document.json` 의 `metadata.displayName` 이 `null` 이 아닌 값으로 존재** → 이 값을 사용 (SSoT)
2. **그 외** (`metadata` 자체가 없거나 `displayName` 이 `null`) → `manifest.json` 의 `displayName` 사용 (캐시 fallback)

#### 5.6.5 manifest.json 단독 읽기 — Library 항목 재구성 [계약]

`manifest.json` 만 해석하고 `document.json` 디시리얼라이즈를 건너뛰는 부분 파싱은 Library 가 문서 파일에서 항목을 만들 때 씁니다 — 인덱스 스캔 재구성, reconcile 의 orphan 흡수입니다([Library Spec](../library/library-spec.md) §5.3 · §5.4). Library 그리드는 manifest 를 읽지 않습니다 — 카드는 Library 인덱스의 항목 값을 표시합니다([Library Spec](../library/library-spec.md) §11.2 · §11.3). 현행 부분 파싱은 ZIP 항목을 앞에서부터 차례로 읽으므로, 마지막 항목인 manifest(§3.1)에 닿기 전에 앞선 media · `document.json` 항목의 바이트를 읽어 넘깁니다 — 건너뛰는 것은 `document.json` 의 해석뿐입니다.

`manifest.json.displayName` 이 SSoT 와 어긋나 있으면 이 부분 파싱으로 만든 항목이 어긋난 표시명을 갖습니다 — §5.6.2 의 자동 동기화가 이를 막습니다. Import 는 이 부분 파싱을 쓰지 않습니다 — 스테이징 파일을 문서로 열어 표시명 인자를 받으면 그 인자를, 없으면 문서의 `metadata.displayName` 을 쓰고, 그것도 비었으면 기본 표시명을 쓰며, 등재 파일은 그 표시명을 manifest 에 실어 다시 씁니다(스캔 재구성의 "비면 id" 규칙은 Import 에 적용하지 않습니다, [Library Spec](../library/library-spec.md) §7.2).

코드 대응: `app/src/main/java/com/starpiece/typen/data/library/index/LibraryIndexStore.kt:readManifest` · `app/src/main/java/com/starpiece/typen/data/library/index/LibraryIndexStore.kt:parseManifestFromTypen` · `app/src/main/java/com/starpiece/typen/data/library/index/LibraryIndexStore.kt:rebuildFromScan` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:observeAll`

#### 5.6.6 불일치 발생 시 자가 복구 [목표 설계]

reader 가 두 값의 불일치를 감지한 경우 (외부 도구가 manifest 만 변경했거나 부분 쓰기 / 외부 corruption 등):

- **표시 시점**: §5.6.4 의 우선순위에 따라 `document.json` 의 값을 사용 (SSoT 우선)
- **자가 복구**: 다음 `DocumentRepository.saveDocument()` 시점에 SSoT 기준으로 manifest.json 이 자동 재기록되어 정합성 회복

reader 는 불일치를 즉시 수정하기 위해 추가 쓰기를 발생시키지 않습니다 (read-only 동작은 read-only 유지).

### 5.7 formatVersion [계약]

- 현행 writer 의 manifest 는 항상 `"formatVersion": "4.1"`. 4.1 은 4.0 에 Run 의 선택 키 `formula`(수식 — 인라인 수식과 블록 수식 문단, §6.5.2)를 더한 minor 다.
- reader 는 `formatVersion` 의 Major 로 판을 고릅니다 — `3` · `4` 면 3.0 컨테이너 reader(§16 — 4.x 는 컨테이너 구조가 3.0 과 같고 이미지 crop 의 뜻이 다르며 4.1 은 Run 의 수식 키가 더해졌다, §6.6.4 · §6.5.2), `2` 이면 2.x reader(§18), 그 밖이면 `UnsupportedFormatVersionException`. 3.0 컨테이너 reader 가 받는 Major 집합은 한 곳(`TypenV3Reader.MAJORS`)에 두고 판 선택 · 2.x reader 의 거부 · Import 검사가 그것을 쓴다. Minor 는 판 선택에 쓰지 않습니다(Loose Major — §8.3).
- 3.0 컨테이너 reader 는 중앙 디렉터리로 manifest 를 먼저 읽어 판을 고르므로, manifest 를 읽을 수 없는 파일(ZIP 아님 · manifest 없음 · 해석 실패)은 2.x 순차 reader 가 분류합니다. 2.x reader 가 Major 3 · 4 manifest 를 만나면(중앙 디렉터리를 읽지 못한 3.0 컨테이너) 손상으로 거부합니다.
- wire 3.x 앱은 4.x 파일을 Major 불일치로 거부합니다(§1.2). wire 4.0 앱은 4.1 파일을 열되 수식 키를 버린다(§1.2 · §6.5.2).
- wire `"2.6"` 이하 reader 는 `pageSettings` 의 `orientation` 키 부재를 자기 기본값으로 읽고 `pageSize` 를 원값 그대로 소비하므로, 가로 page 도 실효 치수 그대로 같은 그림을 냅니다 (forward — §6.7). wire 2.x 앱은 3.0 파일을 Major 불일치로 거부합니다.

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt:openCommon` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v2/TypenV2Reader.kt:verifyMajor` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/version/TypenFormatVersion.kt:CURRENT`

---

## 6. document.json [계약]

`document.json` 은 [Domain Model Spec](../domain-model/domain-model-spec.md) 이 정의하는 모델 계층을 논리 변환 없이 1:1 로 담는 본문 part 입니다 — 대표 심볼은 `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/Document.kt:Document` 이며, 하위 절 §6.1~§6.10 이 타입별 wire 형상을 규정합니다.

### 6.1 최상위 구조 (Document) [계약]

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

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/Document.kt:Document`

### 6.2 Page (sealed class) — Polymorphic [계약]

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/Page.kt:Page`

#### 6.2.1 Polymorphic Discriminator 정책 [계약]

`Page` 는 `sealed class` 이며, `kotlinx.serialization` 의 sealed polymorphism 으로 직렬화됩니다. discriminator 키와 자식 식별자는 writer/reader 공용 `Json` 인스턴스(§8.2)로 다음과 같이 명시 고정합니다.

```kotlin
fun createDefaultJson(): Json = Json {
    prettyPrint = false
    ignoreUnknownKeys = true                                  // forward compatibility
    encodeDefaults = true
    classDiscriminator = "type"                                // 명시 고정 (default "class" 대체)
    classDiscriminatorMode = ClassDiscriminatorMode.POLYMORPHIC // sealed type 만 discriminator 추가
}
```

| Kotlin 클래스 | `@SerialName` discriminator | JSON `"type"` 값 |
|---|---|---|
| `PermanentPage` | `@SerialName("permanent")` | `"permanent"` |
| `EphemeralPage` | `@SerialName("ephemeral")` | `"ephemeral"` |

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt:createDefaultJson` (§8.2 와 동일 설정 — 본 절은 `Page` sealed 자식 discriminator 에 한정 서술)

#### 6.2.2 PermanentPage [계약]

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
    "margins": { "top": 1440000, "right": 1440000, "bottom": 1440000, "left": 1440000 }
  },
  "flow": {
    "paragraphs": [
      { "id": "para-uuid-1", "format": { ... }, "runs": [ ... ] }
    ]
  },
  "ephemeralPageIds": ["page-uuid-2", "page-uuid-3"],
  "overlays": [
    { "type": "stroke", "id": "elem-uuid-1", "bounds": { ... }, "zOrder": 1, ... }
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
| `overlays` | array | O | `List<PageElement>` polymorphic (§6.6). 생성자 기본값 없음 — writer 는 빈 배열이라도 명시 기록. **배열 순서는 같은 `zOrder` 안의 렌더 순서다** — 앞 원소가 아래 (§6.6.1) |

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/PermanentPage.kt:PermanentPage`

#### 6.2.3 EphemeralPage [계약]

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
    "margins": { "top": 1440000, "right": 1440000, "bottom": 1440000, "left": 1440000 }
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

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/EphemeralPage.kt:EphemeralPage`

### 6.3 TextFlow [계약]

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

`TextFlow` 는 `PermanentPage.flow` 안에 nested 직렬화됩니다. 별도의 TextFlowId 타입은 존재하지 않으며 (Domain Model spec §3.5), PermanentPage.id 가 흐름의 owner 식별 역할을 합니다.

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/TextFlow.kt:TextFlow`

### 6.4 FlowRange [계약]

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

**지위 — wire 필드와 표시 권위의 분리**: `flowRange` 는 그것을 직렬화한 엔진의 line 격자를 기준으로 절단된 값입니다. 이 필드 자체·wire 포맷·`TypenFormatVersion` 은 이 절이 규정하는 그대로이고, **소비 시점의 표시 권위**는 별도 층이 갖습니다: reader 가 열어들인 `flowRange` 는 표시 시 그대로 쓰이지 않고, 매체 export·화면 로드가 자기 엔진으로 재-layout 한 산출로 대체되거나([Domain Model Spec](../domain-model/domain-model-spec.md) §3.6, [ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md)), 재-layout 을 거치지 않은 경로에서는 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §13.5 의 `computePageTextSlice` 경계 스냅이 소비 격자 기준으로 재해석합니다. §9.1 의 W-7~W-9 wellformedness 검증(사전적 비교·부모 char range 유효성·인접 자식 정렬)은 이 필드 자신의 내부 정합만 다루는 저장 시점 규정이라 표시 권위와 층이 다르며, 검증 결정론은 그 층 안에서 닫혀 있습니다. 저장 시점의 line 격자는 두 세대로 갈립니다 — 정준 측정 격자([LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.4.2 규칙 5)로 산출하는 앱이 저장한 값은 전 엔진(화면 · PDF · 썸네일) 공통 line 경계이나, 그 격자를 쓰지 않는 구 앱이 저장한 값은 그 엔진 고유의 외래 격자일 수 있으며, **wire 는 두 세대를 구별하지 않습니다**(격자 식별자 없음 · `TypenFormatVersion` 불변). 소비 시점 재-layout 이 두 세대를 같은 방식으로 대체하므로 reader 는 세대를 판별하지 않고, 재-layout 된 chain 은 사용자 편집 뒤 저장으로만 파일에 실립니다([ADR-0126](../../Decisions/ADR-0126-구문서의로드재레이아웃자동흡수와앱내무고지.md)).

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/FlowRange.kt:FlowRange`

### 6.5 Paragraph + Run [계약]

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/Paragraph.kt:Paragraph` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/Run.kt:Run`

#### 6.5.1 Paragraph [계약]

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
| `runs` | array | O | 빈 배열 허용. `formula.display` 가 `"BLOCK"` 인 Run 이 있으면 그 Run 하나뿐이어야 한다(블록 수식 문단 — Domain Model I-PA4, 위반 문서는 로드 실패) |

`Paragraph` 는 `TextFlow.paragraphs` 안에서 사용되는 텍스트 흐름의 단위입니다.

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/Paragraph.kt:Paragraph`

#### 6.5.2 Run [계약]

```kotlin
class Run(                       // wire 는 대리 형상 RunWire 를 거친다(Run 직렬화기 한 곳)
    val id: RunId,
    val text: String,
    val format: TextFormat,
    val formula: FormulaPiece?   // 4.1 — 없으면 키를 쓰지 않는다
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
| `text` | string | O | 빈 문자열 허용. 수식 Run 이면 U+FFFC 1 자 |
| `format` | object | O | §6.5.4 |
| `formula` | object | X | 4.1 — 수식 조각(인라인 수식 · 블록 수식 문단의 수식). 텍스트 Run 은 키를 쓰지 않는다(`encodeDefaults` 와 무관하게 — 텍스트 Run 의 wire 는 4.0 과 바이트까지 같다). 키가 없으면 텍스트 Run. 있으면 `text` 가 U+FFFC 1 자가 아닌 문서는 로드 실패다(Domain Model I-R3) |

수식 Run JSON:

```json
{
  "id": "run-uuid-2",
  "text": "\ufffc",
  "format": { "fontFamily": "SANS_SERIF", "fontSize": 24, "bold": false, "italic": false, "underline": false, "strikethrough": false, "color": -16777216 },
  "formula": { "source": "pi r^2", "display": "INLINE", "layout": null }
}
```

**수식 조각 (`formula`)**

| 필드 | 타입 | 필수 | 비고 |
|------|------|:---:|------|
| `source` | string | O | typst 수식 소스(`$` 없이) |
| `display` | string | O | `"INLINE"` · `"BLOCK"` — `"BLOCK"` 은 그 Run 하나만 담은 블록 수식 문단에만 온다(§6.5.1 · I-PA4). 형식 판은 4.1 그대로다 |
| `layout` | object \| null | O | 저장된 조판 결과 — 기본값이 없는 필수 키라 결과가 없으면 `null` 을 쓴다. 무효 판정 키가 어긋나면 reader 는 값을 그대로 두고, 레이아웃은 쓰지 않으며, 편집 화면 열기가 다시 조판한다([수식 Spec](../formula/formula-spec.md) FML-INV13 · [ADR-0287](../../Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md)) |

**조판 결과 (`layout`)** — 길이 · 위치는 모두 EMU 정수(+y 아래, 원점은 수식의 왼쪽 baseline 점).

| 필드 | 타입 | 비고 |
|------|------|------|
| `advance` · `ascent` · `descent` | number | 폭 · baseline 위 · 아래 잉크 경계 |
| `items` | array | 항목 — `type` 으로 갈래: `"glyphs"`(`font` `"MATH"` · `"TEXT"`, `size`, `glyphIds` · `xs` · `ys` 같은 길이의 배열, `paint`) · `"shape"`(`x` · `y`, `geometry`, `fill` · `stroke` null 가능, `fillRule` `"NON_ZERO"` · `"EVEN_ODD"`) · `"group"`(`transform` `{sx, ky, kx, sy, tx, ty}` — 선형 부분은 실수 · 평행 이동은 EMU, `clip`, `items`) |
| `key` | object | 무효 판정 키 `{sourceDigest, display, fontSizeHalfPoints, fontDigest, engineVersion}` — digest 는 SHA-256 소문자 16 진 |

- `paint` — `{"type":"run"}`(렌더 시점의 글자 색) · `{"type":"solid","argb":<Int>}`.
- `geometry` — `{"type":"line","dx","dy"}` · `{"type":"rect","width","height"}` · `{"type":"curve","commands":[…]}`, 곡선 명령은 `type` `"moveTo"` · `"lineTo"`(`x` · `y`) · `"cubicTo"`(`x1` ~ `y3`) · `"close"`.
- `group.clip` 은 곡선만 오는 자리라 **`type` 키 없이** `{"commands":[…]}` 다(null 가능).
- `stroke` — `{paint, thickness, cap, join, miterLimit, dash, dashPhase}`, `cap` · `join` 은 도형 선 끝 · 연결 enum 이름(§6.6.3).

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/Run.kt:RunSerializer` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/FormulaPiece.kt:FormulaPiece` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaLayout`

#### 6.5.3 ParagraphFormat [계약]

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

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/TextFormat.kt:ParagraphFormat`(`ParagraphFormat`/`TextAlignment` 동일 파일)

#### 6.5.4 TextFormat [계약]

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
    SANS_SERIF, SERIF, MONOSPACE
}
```

`FontFamily` 자체는 `@SerialName` 을 갖지 않습니다 — wire 문자열은 `fontFamily` 프로퍼티에 부착된 `FontFamilySerializer`(enum name 을 String 으로 그대로 왕복)가 산출하며, 결과 값은 `@SerialName` 을 붙였을 때와 동일(`"SANS_SERIF"`/`"SERIF"`/`"MONOSPACE"`)합니다.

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

`fontFamily` 는 `FontFamilySerializer` 가 String enum name 으로 직렬화합니다. 읽을 때는 대소문자와 무관하게 enum 이름으로 먼저 해석하고, 아니면 글꼴 이름(`sans-serif` · `Arial` · `serif` · `Courier` 등)을 enum 으로 사상하며, 모르는 이름은 `SANS_SERIF` 로 읽습니다(구 문서의 글꼴 이름 호환). 이 직렬화기는 글꼴 enum 과 같은 domain 패키지에 있습니다 — wire 버전 값의 직렬화기와 같은 배치 규칙입니다. `fontSize` 는 ISO/IEC 29500 관례에 따라 half-points 단위 (22 = 11pt).

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/TextFormat.kt:TextFormat` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/FontFamilySerializer.kt:FontFamilySerializer` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/FontFamily.kt:fromAndroidFontFamily`

### 6.6 PageElement (sealed interface) — Polymorphic [계약]

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/PageElement.kt:PageElement`

#### 6.6.1 Polymorphic Discriminator 정책 [계약]

`PageElement` 는 `sealed interface` 이며, `Page.overlays` 안에서 JSON 객체 array 로 직렬화됩니다. 판별 키는 `Page` 와 동일한 `"type"`(문서 JSON 의 `classDiscriminator`)을 공유하며 객체 맨 앞에 옵니다. `PageElement` 는 kotlinx 생성 직렬화기를 쓰지 않는다 — overlay 직렬화기(3.0 `OverlayWireV3Serializer` · 2.x 읽기 `OverlayWireSerializer`, `Page.overlays` 의 contextual 결선)가 갈래 이름을 앞에 두고 갈래 필드를 이어 쓰며, 읽을 때 `"type"` 으로 갈래를 고른다(모르는 갈래 · `"type"` 없음은 실패, 갈래 객체의 모르는 키는 무시 — 결선의 정본은 [Storage Spec](../storage/storage-spec.md) §8.1).

| Kotlin 클래스 | 갈래 이름을 쓰는 곳 | JSON `"type"` 값 |
|---|---|---|
| `StrokeElement` | overlay 직렬화기 | `"stroke"` |
| `ShapeElement` | overlay 직렬화기 (`@SerialName("shape")` 는 같은 값을 적어 둔 것) | `"shape"` |
| `ImageElement` | overlay 직렬화기 | `"image"` |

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
| `type` | string | O | 갈래 이름 — 객체 맨 앞 |
| `id` | string | O | `ElementId.raw` |
| `bounds` | object | O | §6.10 (RectEMU) |
| `zOrder` | integer | O | 같은 Page overlay 안 렌더 순서 (작을수록 아래). 같은 값끼리는 `overlays` 배열 순서가 렌더 순서다 (앞 원소가 아래) |

**`zOrder` writer 정책 — 겹침 층 값**: writer 는 `zOrder` 에 element 종류가 속한 겹침 층 값만 기록합니다 — `"shape"` · `"image"` 는 `0`(도형·이미지 층), `"stroke"` 는 `1`(손글씨 층) ([Domain Model Spec](../domain-model/domain-model-spec.md) §3.9 · I-PE3). 같은 층 안의 앞뒤는 `overlays` 배열 순서로 표현하며(I-PE4), 층 값을 지킨 파일의 렌더 순서는 위 표의 규정("`zOrder` 오름차순, 같은 값은 배열 순서") 그대로입니다. reader 는 값 범위를 강제하지 않습니다 — 층 값을 어긴 파일(모든 element 를 `0` 으로 쓴 구 writer 의 파일 포함)은 로드 시 겹침 층 관용 정규화로 흡수하며, 층 안의 앞뒤는 파일의 렌더 순서를 보존하되 손글씨는 도형·이미지 위로 옵니다 (§8.2).

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/PageElement.kt:PageElement` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/StackingTier.kt:StackingTier` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/OverlayWireV3Serializer.kt:OverlayWireV3Serializer` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/OverlayWireSerializer.kt:OverlayWireSerializer` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/OverlayWireTypes.kt:OverlayWireTypes`

#### 6.6.2 StrokeElement [계약]

손글씨 스트로크 element. 모델의 `StrokeElement` 는 점 대신 원본 키 · LOD 를 가지며 점(원본)은 원점(`bounds` 좌상단) 기준 상대 EMU 로 본문 저장소에 있다.

**3.0** — `document.json` 의 획 객체는 점 대신 원본 키 이름(`body`)을 싣는다. 점은 그 획이 속한 페이지의 본문 항목(`pages/{pageId}/strokes`)에, LOD 는 LOD 항목(`pages/{pageId}/lod`)에 같은 이름의 레코드로 있다(§16 · §17). 한 컨테이너 안에서 두 획 객체가 같은 `body` 를 가지면 손상이다.

```json
{
  "type": "stroke",
  "id": "elem-uuid-1",
  "bounds": { "left": 1000000, "top": 2000000, "right": 1500000, "bottom": 2300000 },
  "zOrder": 1,
  "penType": "PRESSURE_PEN",
  "color": -16777216,
  "baseWidth": 2.0,
  "body": "stroke-6f1c2d3e-4a5b-4c6d-8e9f-0a1b2c3d4e5f"
}
```

**wire 2.x** — 점을 인라인 직렬화한다. writer(2.x — 지금은 테스트 지원만)는 원본의 상대 점에 원점을 `Long` 으로 더한 **page-local 절대 EMU** 를 쓰고, reader 는 절대 점에서 원점을 빼 원본으로 고정하고 LOD 를 만든다. 아래 형상(`StrokeWire`)이 wire 2.x 그대로다.

```kotlin
// wire 형상 (overlay 직렬화기 내부)
@Serializable
class StrokeWire(
    val id: ElementId,
    val bounds: RectEMU,
    val zOrder: Int,
    val penType: PenType,
    val color: Int,             // ARGB
    val baseWidth: Float,       // points
    val points: List<StrokePoint>   // page-local 절대 EMU
)

@Serializable
data class StrokePoint(
    val x: Long,                             // EMU (Page-local)
    val y: Long,                             // EMU
    val pressure: Float,                     // 0.0 ~ 1.0
    val timestamp: Long = System.currentTimeMillis()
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
  "zOrder": 1,
  "penType": "PRESSURE_PEN",
  "color": -16777216,
  "baseWidth": 2.0,
  "points": [
    { "x": 1000000, "y": 2000000, "pressure": 0.5, "timestamp": 1730000000000 },
    { "x": 1050000, "y": 2010000, "pressure": 0.7, "timestamp": 1730000000016 }
  ]
}
```

`StrokePoint.timestamp` 는 생성자 기본값(`System.currentTimeMillis()`)을 가지므로 JSON 에 키가 없어도 reader 가 기본값으로 흡수합니다 — 나머지 3 필드(`x` / `y` / `pressure`)는 기본값이 없어 키 부재 시 역직렬화가 실패합니다. writer 는 `encodeDefaults = true`(§8.2) 로 4 필드를 항상 명시 기록합니다.

`BrushProfile` 은 `PenType` 으로부터 결정론적으로 도출 가능한 SSoT 이므로 직렬화에 포함하지 않습니다 — reader 가 `PenType` 만 읽고 BrushProfile 을 복원합니다. wire 2.x 는 LOD 를 싣지 않습니다 — reader 가 점에서 만든다(3.0 은 LOD 항목에 싣는다).

**점 범위 (2.x reader)**: 점에서 원점을 뺀 상대 좌표가 `Long` 을 넘거나, LOD 좌표(`Int`)에 담을 수 없으면 손상 문서로 거부합니다(`DeserializationException`) — 잘라서 모양을 바꾸지 않는다. `bounds` 는 점의 최소 · 최대이므로 정상 파일의 상대 좌표는 0 이상이고 획 폭 · 높이 이하다.

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/StrokeElement.kt:StrokeElement` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/OverlayWireV3Serializer.kt:StrokeWire3` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/OverlayWireSerializer.kt:StrokeWire` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/stroke/StrokePoint.kt:StrokePoint` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/stroke/PenType.kt:PenType`

#### 6.6.3 ShapeElement [계약]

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
    @SerialName("RECTANGLE") RECTANGLE(minVertices = 2, isClosed = true, supportsText = false),
    @SerialName("ELLIPSE") ELLIPSE(minVertices = 2, isClosed = true, supportsText = false),
    @SerialName("ARROW") ARROW(minVertices = 2, isClosed = false, supportsText = false),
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
  "zOrder": 0,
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

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/ShapeElement.kt:ShapeElement` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/shape/ShapeType.kt:ShapeType` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/shape/ShapeGeometry.kt:ShapeGeometry` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/shape/ShapeStyle.kt:ShapeStyle` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/ElementTransform.kt:ElementTransform`

#### 6.6.4 ImageElement [계약]

이미지 element. 이미지 바이너리는 `media/` 파트로 분리되며, wire 의 element 는 참조 문자열 `referenceKey` 를 싣습니다 (인라인 data 없음). 메모리의 모델은 그 자리에 원본 키(`raw` = 참조 문자열)와 LOD 를 둡니다([Image Spec](../image/image-spec.md) §13). 실 이미지 픽셀 크기는 그 바이트를 디코딩하는 시점에 결정되며, 모델은 `bounds` (Page-local EMU 시각 크기) 만 보유합니다.

**3.0** — 이미지 객체는 아래 2.x 필드에 LOD 정보 `lod` 를 더 싣는다: 부호화된 LOD 면 `{"widthPx": w, "heightPx": h, "undecodable": false}`(바이트는 `lod/{media 파일 이름}.webp` 항목 — §16), 원본을 디코드할 수 없으면 `{"widthPx": null, "heightPx": null, "undecodable": true}`(LOD 항목 없음). 원본 바이트는 읽기가 원본을 처음 찾을 때 media 항목에서 읽는다.

```json
{
  "type": "image",
  "id": "elem-uuid-3",
  "bounds": { "left": 1000000, "top": 3000000, "right": 4000000, "bottom": 5000000 },
  "zOrder": 0,
  "referenceKey": "media/img-elem-uuid-3.png",
  "mimeType": "image/png",
  "transform": { "offsetX": 0, "offsetY": 0, "rotation": 0.0, "scaleX": 1.0, "scaleY": 1.0 },
  "style": { "border": null, "crop": null },
  "lod": { "widthPx": 512, "heightPx": 384, "undecodable": false }
}
```

**wire 2.x** — LOD 는 wire 에 싣지 않고 reader 가 원본 바이트로 만든다. 원본 바이트는 읽을 때 같은 컨테이너의 media 파트에서 그 읽기의 본문 저장소에 고정됩니다. 아래 형상(`ImageWire`)이 두 판에 공통인 필드다.

```kotlin
// wire 형상 (overlay 직렬화기 내부) — 모델 ImageElement 의 body.raw 가 referenceKey
@Serializable
class ImageWire(
    val id: ElementId,
    val bounds: RectEMU,
    val zOrder: Int,
    val referenceKey: String,        // "media/img-{UUID}.{ext}"
    val mimeType: String,            // 새로 넣는 이미지는 "image/png" / "image/jpeg" / "image/webp" (그 밖 문자열도 읽는다 — §7.2)
    val transform: ElementTransform = ElementTransform.IDENTITY,
    val style: ImageStyle = ImageStyle.DEFAULT
)

@Serializable
data class ImageStyle(
    val border: LineStyle? = null,   // null = 테두리 없음
    val crop: ImageCrop? = null      // null = crop 없음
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
    val bottom: Float = 1f,
    val topRightDy: Float = 0f,       // 4.0
    val bottomLeftDx: Float = 0f      // 4.0
)
```

- **`style.border`** ([LineStyle](#663-shapeelement-계약) 재사용 — ShapeElement 외곽선과 동일 wire 형상): 이미지 영구 테두리. `null` = 테두리 없음. `width` 는 Points 단위 (렌더링 시 매체 DPI 변환).
- **`style.crop`**: crop 평행사변형 — crop rect 의 왼쪽 위 · 오른쪽 위 · 왼쪽 아래 꼭짓점이 놓인 source 분율(이미지 원본 전체를 0..1 로 정규화) 좌표. `null` = crop 없음. wire 형상은 `Float` 6개(`left` · `top` · `right` · `bottom` · `topRightDy` · `bottomLeftDx`)이며 소스 픽셀 해상도와 무관합니다. TL = `(left, top)` · TR = `(right, top + topRightDy)` · BL = `(left + bottomLeftDx, bottom)`. **4.0 에서 뜻이 바뀌었다**([ADR-0277](../../Decisions/ADR-0277-이미지crop은source분율공간의평행사변형으로표현하고형식을40으로올리며committed렌더를한경로로둔다.md)) — 3.x 의 네 값은 축 정렬 사각형(`left < right` · `top < bottom`)이었고, 4.0 은 꼭짓점이라 순서 계약이 풀린다(source 가 180° 돌면 `left = 1 · right = 0`). 두 오프셋이 0 이면 3.x 와 같은 뜻이고, 오프셋 키가 없는 3.0 파일은 기본값 0 으로 읽힌다. writer 는 `encodeDefaults` 로 오프셋 0 도 기록한다. **reader/writer 는 crop 의 의미 계약을 강제하지 않고 계약 범위 밖 값도 non-throw 로 보존합니다** — 이것이 본 명세가 규정하는 전부이며, 의미 계약(덮임)·advisory 진단 정책·렌더/편집 소비 경로의 정본은 [Image Spec](../image/image-spec.md) §2.4 · §5.1 입니다.
- **`style` 기본값 (`ImageStyle.DEFAULT`) 은 backward 호환의 필수 장치**: `style` 키가 없는 구버전 .typen 디코드 시 기본값 (테두리 없음 / crop 없음) 이 적용됩니다.

JSON (writer 는 `encodeDefaults` + `explicitNulls` 로 `style` 키를 항상 기록하며, `border` / `crop` 부재는 명시적 `null` 로 직렬화):

```json
{
  "type": "image",
  "id": "elem-uuid-3",
  "bounds": { "left": 1000000, "top": 3000000, "right": 4000000, "bottom": 5000000 },
  "zOrder": 0,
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
  "zOrder": 0,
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

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/ImageElement.kt:ImageElement` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/OverlayWireV3Serializer.kt:ImageWire3` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/OverlayWireV3Serializer.kt:ImageLodWire` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/OverlayWireSerializer.kt:ImageWire` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/ImageStyle.kt:ImageStyle` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/ImageStyle.kt:ImageCrop`

### 6.7 PageSettings [계약]

```kotlin
@Serializable(with = PageSettingsSerializer::class)
data class PageSettings(
    val pageSize: PageSize = PageSize.A4,
    val margins: PageMargins = PageMargins.DEFAULT_40MM
) {
    /** `pageSize` 를 바꾸는 유일 관문 — `margins` 를 새 치수 대비 clamp 해 (치수, 여백) 을 함께 생성한다. */
    fun withPageSize(newPageSize: PageSize): PageSettings
}

@Serializable
data class PageSize(
    val widthEmu: Long,
    val heightEmu: Long
) {
    /** 실효 방향의 유일 파생 술어 — 정사각(`widthEmu == heightEmu`)은 wide 가 아니다. */
    val isWide: Boolean
    /** 폭·높이 교환 — 정사각에서는 항등. */
    fun transposed(): PageSize
}

@Serializable
data class PageMargins(
    val left: Long,
    val top: Long,
    val right: Long,
    val bottom: Long
) {
    /**
     * 4면 일괄 clamp — 축별 합이 `치수 − minContentEmu` 를 넘을 때만 그 축 양면을
     * `max(0, (치수 − minContentEmu) / 2)` 로 cap 한다. 로드·전치는 기본값을 쓴다.
     */
    fun clampedTo(pageSize: PageSize, minContentEmu: Long = I_P2_MIN_CONTENT_EMU): PageMargins

    companion object {
        const val I_P2_MIN_CONTENT_EMU: Long = 1L
    }
}
```

JSON (A4 / 40mm 사방):

```json
{
  "pageSize": { "widthEmu": 7560000, "heightEmu": 10692000 },
  "margins": { "top": 1440000, "right": 1440000, "bottom": 1440000, "left": 1440000 }
}
```

가로 page 는 `widthEmu > heightEmu` 인 **실효 치수** 로 직렬화됩니다 — 방향을 담는 별도 키가 없습니다. reader 는 구세대 wire 의 `orientation` 키를 만나면 값이 `"Landscape"` 이고 `widthEmu <= heightEmu` 일 때만 `pageSize` 를 전치하고 `margins` 를 새 치수 대비 clamp 해 로드하며, 그 밖의 값·키 부재에서는 항등입니다 (매 로드 멱등 — 이미 전치된 값을 다시 전치하지 않습니다). writer 는 이 키를 기록하지 않습니다.

ISO 216 (A4 / A5 / B5 등) 표준과 사용자 정의 모두 EMU 값으로 직렬화됩니다 (preset 정보는 별도 필드 없이 EMU 값 자체로 표현). 정사각을 포함한 임의 치수도 같은 두 값으로 표현됩니다. EphemeralPage 의 `pageSettings` 는 부모 PermanentPage `pageSettings` 의 사본이므로 동일 값으로 직렬화됩니다.

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/PageSettings.kt:PageSettings` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/PageSettings.kt:PageSettingsSerializer`

### 6.8 DocumentMetadata [계약]

```kotlin
@Serializable
data class DocumentMetadata(
    val displayName: String? = null,
    @Serializable(with = InstantIso8601Serializer::class)
    val createdAt: java.time.Instant? = null,
    @Serializable(with = InstantIso8601Serializer::class)
    val modifiedAt: java.time.Instant? = null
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
| `createdAt` | string \| null | X | ISO-8601 (`java.time.Instant`, `InstantIso8601Serializer` round-trip). nullable |
| `modifiedAt` | string \| null | X | ISO-8601 (`java.time.Instant`, 동일 serializer). nullable |

`Document.metadata` 자체가 nullable 입니다 — `null` 이면 JSON 에서 `"metadata": null` 또는 키 부재. `kotlinx.datetime` 은 사용하지 않습니다 — `libs.versions.toml` 에 미의존이며, `java.time.Instant` 는 JVM 표준 라이브러리로 minSdk 31 에서 desugaring 없이 지원됩니다.

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/DocumentMetadata.kt:DocumentMetadata` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/DocumentMetadata.kt:InstantIso8601Serializer`

### 6.9 식별자 (value class) [계약]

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

`raw` 의 권장 값 형식은 RFC 4122 UUID v4 문자열이나, 이는 **writer 권장 사항이며 강제 지점이 없습니다** — `Identifiers.kt` 의 5 종 value class 는 `init` 검증을 두지 않고 `DocumentValidator` 도 문자열 blank 검사를 수행하지 않으므로, reader 는 빈 문자열을 포함한 임의 string 을 거부하지 않습니다 (유일 범위 중복만이 §9.1 W 항목으로 검증됩니다).

5 종 식별자의 유일 범위 정본은 [Domain Model Spec](../domain-model/domain-model-spec.md) §3.12 입니다 — `DocumentId`(앱 전역) / `PageId`·`ElementId`(Document 안, I-D6) / `ParagraphId`·`RunId`(Document 안, I-D7·I-D8 — 좁은 범위 TextFlow 안·Paragraph 안 (I-TF3·I-PA2) 은 각 모델의 `init` 이 별도로 강제).

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/Identifiers.kt:DocumentId`

### 6.10 좌표 / 기하 타입 (RectEMU / PointEMU) [계약]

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
| `RectEMU` | `left` / `top` / `right` / `bottom` | EMU 단위 (`Long`). Page 좌상단 = `(0, 0)` 기준 절대 좌표. `RectEMU` 는 `right >= left && bottom >= top` 를 검사하지 않으며(값 범위 검증이 없다 — 음수는 owner page 밖 돌출), 실사용 산출 경로(`StrokeElement.create` 등 min/max 기반 factory)가 이를 자연 만족시킵니다 |
| `PointEMU` | `x` / `y` | EMU 단위 (`Long`) |

좌표 단위는 EMU (`Long`). `width` / `height` / `centerX` / `centerY` 는 `RectEMU` 의 파생 속성으로, 직렬화에는 포함되지 않습니다 (`right - left` 등으로 reader 가 도출).

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/RectEMU.kt:RectEMU` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/PointEMU.kt:PointEMU`

---

## 7. media/ 디렉토리 [목표 설계]

### 7.1 referenceKey 명명 규칙 [목표 설계]

- 형식: `media/img-{UUID}.{ext}`
- `{UUID}` = `UUID.randomUUID()` 로 발급된 고유 식별자
- `{ext}` = §7.2 의 형식 → 확장자 매핑
- 예: `media/img-9b6f2c4e-1a3d-4ab5-9c11-2d3e4f5a6b7c.png`
- 규칙의 정의는 domain 의 `TypenMedia`(접두 `media/` · `entryName`)이고, 새 이미지의 이름은 원본 키 발급(`BodyKeys.newMedia(format)`)이 이 규칙으로 만든다. 직렬화 계층의 `TypenFormat.MEDIA_DIRECTORY_PREFIX` 는 그 값을 가리킨다

이미지 element 의 `referenceKey`(모델 원본 키의 `raw`) 값은 ZIP entry name 과 **정확히 일치** 해야 합니다.

### 7.2 MIME / 확장자 [계약]

writer 와 reader 는 이미지 `mimeType` 을 검사하지 않습니다 — writer 는 `ImageElement.mimeType` 을 그 media entry 의 manifest part `type` 에 그대로 쓰고, 어떤 값이든 거부하지 않습니다([Storage Spec](../storage/storage-spec.md) §8.2). reader 도 part `type` 이나 entry 이름의 확장자로 이미지를 거부하지 않습니다.

새로 넣는 이미지는 아래 세 형식(`MediaFormat`) 중 하나로만 들어갑니다 — 삽입 쪽이 고른 바이트의 형식을 디코더로 판별해(문서 선택기가 알려 준 MIME 은 쓰지 않는다) 셋 중 하나면 바이트를 그대로, 그 밖에 디코드되는 형식(GIF · BMP · HEIF · AVIF 등)은 셋 중 하나로 다시 부호화해 받습니다([ADR-0270](../../Decisions/ADR-0270-삽입이미지의원본형식은PNGJPEGWebP로닫고바이트로판별하며그밖형식은다시부호화한다.md), [Image Spec](../image/image-spec.md) §3.2). 그 형식이 `mimeType`(곧 part `type`)과 referenceKey 의 `{ext}`(§7.1)를 정하므로 새 이미지의 이름 · type 은 바이트 형식과 일치합니다.

| 형식 | `mimeType` | 확장자 |
|------|------|------|
| PNG | `image/png` | `png` |
| JPEG | `image/jpeg` | `jpg` |
| WebP | `image/webp` | `webp` |

이 앱의 이전 판이 쓴 문서에는 표 밖 MIME 의 이미지(예: GIF · HEIC 바이트가 `png` 확장자 · 그 MIME 으로 기록된 항목)가 있을 수 있습니다 — 위 첫 문단대로 그대로 읽고, 저장할 때도 다시 쓰지 않습니다(이름 · type 그대로). 그런 항목의 확장자는 바이트 형식을 보장하지 않습니다.

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Writer.kt:writeMedia` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/OverlayWireSerializer.kt:ImageWire` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/body/BodyKey.kt:newMedia` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/format/MediaFormat.kt:MediaFormat` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/format/TypenMedia.kt:TypenMedia` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/intake/BitmapImageIntake.kt:BitmapImageIntake`

### 7.3 압축 [목표 설계]

- **STORED** (무압축) — PNG/JPEG/WebP 는 이미 압축된 형식
- STORED 작성 요구사항: `size`, `compressedSize`, `crc` 사전 설정 필수

### 7.4 무결성 [목표 설계]

- 각 미디어 entry 의 SHA-256 은 manifest.parts 에 명시
- `required = false` 정책 (Loose) — 누락 자체는 manifest 차원에서 허용. 단 이미지 element 의 `referenceKey` 가 가리키는 entry 가 ZIP 안에 없으면 wellformedness 위반 (§9.1)

---

## 8. Polymorphic Discriminator 정책 [목표 설계]

### 8.1 sealed class @SerialName 매핑 [목표 설계]

본 명세에서 사용하는 sealed 다형 직렬화의 단일 진실 공급원 (SSoT) 매핑은 다음과 같습니다.

| sealed | 자식 | 갈래 이름 | discriminator |
|---|---|---|---|
| `Page` | `PermanentPage` | `"permanent"` | `"type"` |
| `Page` | `EphemeralPage` | `"ephemeral"` | `"type"` |
| `PageElement` | `StrokeElement` | `"stroke"` | `"type"` |
| `PageElement` | `ShapeElement` | `"shape"` | `"type"` |
| `PageElement` | `ImageElement` | `"image"` | `"type"` |
| `FormulaItem` | `Glyphs` · `Shape` · `Group` | `"glyphs"` · `"shape"` · `"group"` | `"type"` |
| `FormulaPaint` | `RunColor` · `Solid` | `"run"` · `"solid"` | `"type"` |
| `FormulaGeometry` | `Line` · `Rect` · `Curve` | `"line"` · `"rect"` · `"curve"` | `"type"` |
| `FormulaCurveCommand` | `MoveTo` · `LineTo` · `CubicTo` · `Close` | `"moveTo"` · `"lineTo"` · `"cubicTo"` · `"close"` | `"type"` |

discriminator 키는 모든 sealed 계층에서 **공통으로 `"type"`** 을 사용합니다 (`Json.classDiscriminator = "type"` 명시). 갈래 이름은 `Page` 자식 · 수식 조판 결과 계층(4.1 — §6.5.2)은 `@SerialName` 이, `PageElement` 자식은 overlay 직렬화기가 쓰고 읽는다(§6.6.1). 수식 그룹의 `clip` 은 곡선만 오는 자리라 갈래 키 없이 실린다(§6.5.2).

### 8.2 Forward Compatibility — ignoreUnknownKeys [계약]

```kotlin
fun createDefaultJson(): Json = Json {
    prettyPrint = false
    ignoreUnknownKeys = true                                  // 핵심 정책: 미지정 필드 무시
    encodeDefaults = true                                     // default 값도 명시 인코딩 (호환성 유지)
    classDiscriminator = "type"
    classDiscriminatorMode = ClassDiscriminatorMode.POLYMORPHIC  // sealed type 만 discriminator 추가
}
```

- **알 수 없는 필드**: 미래 minor 가 추가한 신규 필드 (예: `Run.fontVariant`) 는 현행 reader 가 무시하고 통과합니다.
- **알 수 없는 sealed 자식 (`"type"` 값)**: 현행 reader 가 모르는 discriminator 값 (예: 미래 v2.x 가 추가한 `"chart"`) 을 만나면 `kotlinx.serialization.SerializationException` 이 발생합니다 (`classDiscriminatorMode = POLYMORPHIC` — sealed type 이 아닌 JSON object 에는 discriminator 를 강제하지 않으면서도, 미등록 sealed 자식은 strict-fail — `PageElement` 갈래는 overlay 직렬화기가 모르는 갈래 이름 · 갈래 이름 없음에 같은 예외를 던진다, §6.6.1). 본 명세에서는 알 수 없는 자식의 fallback 정책을 정의하지 않습니다 (확장 정책 §8.4).
- **JSON number 의 Int/Long 폭**: kotlinx-serialization 의 JSON number 는 Int / Long 폭에 무관하게 동일 wire format (decimal 정수 표기) 으로 직렬화됩니다. Int 디코더와 Long 디코더 사이의 자연 호환으로 양방향 forward / backward compat 이 자동 보장됩니다.
- **default 명시 인코딩**: writer 는 `encodeDefaults = true` 로 기본값도 명시 인코딩하여, 향후 reader 가 default 변경 (예: `lineSpacing = 1.0` → `1.15`) 을 안전하게 흡수합니다.
- **prettyPrint 비활성**: `prettyPrint = false` — 파일 크기 최적화 (디버깅보다 효율 우선).
- **구세대 키 관용 정규화**: `ignoreUnknownKeys` 가 버리기 전에 타입 serializer 가 읽어 정규화하는 키는 `pageSettings.orientation` 하나입니다 (§6.7 — 실효 치수 전치 + 여백 clamp). 그 밖의 미지 키는 그대로 무시합니다.
- **겹침 층 관용 정규화**: `document.json` 을 역직렬화한 직후, reader 는 각 `PermanentPage.overlays` 를 겹침 층 규칙(§6.6.1)으로 정규화합니다. `zOrder` 가 겹침 층 값과 다른 element 가 하나라도 있는 page 는, 파일의 `zOrder` 로 구한 렌더 순서(오름차순, 같은 값은 배열 순서)를 층별로 보존한 채 배열을 그 순서로 다시 쓰고 각 element 의 `zOrder` 를 층 값으로 맞춥니다 — 모든 element 가 `0` 인 파일은 배열 순서가 그대로이고 손글씨만 `1` 이 됩니다. 이미 층 값을 지킨 page 는 그대로 통과합니다. 정규화는 메모리 안에서만 일어나며 reader 는 파일을 다시 쓰지 않습니다 — 정규형은 그 문서를 다시 저장하는 쓰기(편집 뒤 저장 · 이름 변경처럼 읽은 뒤 저장하는 경로)에만 실립니다. 표준 read(`open`)와 복구 전용 read(`openForRecovery`, §9.3)가 두 판의 reader 에서 같은 정규화를 거치며, 관계 invariant 검증(§9.1)은 정규화된 문서에 대해 수행됩니다. 정규화 규칙(층 배정 · 순서 보존 · 인스턴스 보존)의 정본은 [Domain Model Spec](../domain-model/domain-model-spec.md) §3.9 이며, 본 절은 그 적용 지점이 reader(두 판 각각의 `document.json` 해석 직후)라는 사실만 규정합니다.
- **명시적 null 직렬화**: `explicitNulls` 는 kotlinx.serialization JSON 기본값 (`true`) 을 별도 설정 없이 사용합니다 — nullable 필드의 null 값이 키 생략이 아닌 명시적 `null` 로 직렬화됩니다 (§6.6.4 `ImageStyle.border` / `crop` 의 null 명시 wire 형상의 근거).

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt:createDefaultJson` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Reader.kt:read` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v2/TypenV2Reader.kt:read`(겹침 층 관용 정규화 적용 지점) · `core/document/src/main/kotlin/com/starpiece/typen/core/document/OverlayStackNormalization.kt:normalizedStacking`

### 8.3 formatVersion bump 정책 [목표 설계]

| 변경 유형 | bump |
|------|:---:|
| 새 필드 추가 (default 있음) | minor (예: 새 default 필드 추가 — `4.0` → `4.1` Run 의 선택 키 `formula`, 같은 Major 구 reader 는 키를 버려 다시 저장하면 수식을 잃는다 — [ADR-0286](../../Decisions/ADR-0286-수식조각은Run의선택키로싣고형식을41로올린다.md)) |
| sealed 신규 자식 추가 (예: `"chart"`) | minor — §8.4 가 fallback 을 정의하지 않으므로 같은 Major 의 구 reader 는 새 종류를 **담은** 문서를 strict-fail 한다(§8.2) |
| JSON number 폭 변경 (Int ↔ Long, 실사용 범위 변동 없음) | minor (예: 좌표 타입 Int ↔ Long 폭 변경) |
| 기존 필드 제거 — 구 reader 가 부재 키를 자기 기본값으로 읽어 같은 결과를 내고, 신 reader 가 구 키를 관용 정규화(§8.2)로 흡수하는 경우 | minor |
| writer 가 기존 필드에 기록하는 값의 범위만 좁히고 구 reader 가 그 파일로 같은 렌더를 내는 경우, 그리고 좁힌 범위를 벗어난 값을 신 reader 가 관용 정규화(§8.2)로 흡수하는 경우 (예: `zOrder` 의 겹침 층 값 — §6.6.1) | 없음 |
| 위 조건을 채우지 못하는 필드 제거 / 시맨틱 변경 / discriminator 키 변경 | **major** (`2.x` → `3.0`, `3.0` → `4.0` — 이미지 crop 네 값이 꼭짓점으로 뜻이 바뀌고 오프셋 둘이 더해짐, [ADR-0277](../../Decisions/ADR-0277-이미지crop은source분율공간의평행사변형으로표현하고형식을40으로올리며committed렌더를한경로로둔다.md)) |
| `referenceKey` 형식 변경 | **major** |
| 원본을 `document.json` 밖 항목으로 옮기는 변경 (2.x → 3.0: 획 점 → 페이지 본문 항목 · LOD 항목, 이미지 LOD 항목 — §16) | **major** |
| ZIP entry 순서 또는 압축 방식 breaking 변경 | **major** |

버전 SSoT 는 `manifest.formatVersion` 단독입니다 (`document.json` 에는 `schemaVersion` 필드가 없음). reader 는 `manifest.formatVersion` 의 major 로 판을 고르며(§5.7), minor 차이는 `ignoreUnknownKeys` 로 안전하게 흡수합니다 — 같은 major 의 다른 minor 에서 작성된 .typen 도 안전하게 로드합니다 — 단 모르는 sealed 자식을 담은 문서는 예외입니다(§8.2). 현행 앱은 major 2 · 3 · 4 를 읽고 4.1 만 씁니다.

### 8.4 확장 정책 [목표 설계]

알 수 없는 sealed 자식 (`"type"` 값) 의 fallback 처리 (`Unknown` 자식 / soft-fail / skip) 는 본 명세 schema 에서 미정의이며 향후 schema bump 시 정의합니다.

---

## 9. Wellformedness 검증 [목표 설계]

### 9.1 Reader 검증 항목 [목표 설계]

reader 는 역직렬화 후 다음 invariant 를 검증해야 합니다 (Domain Model spec §5 와 직결).

| ID | 검증 항목 | 위반 처리 |
|----|----------|----------|
| **W-1** | `manifest.formatVersion` 의 major 가 앱이 읽는 판(2 · 3 · 4) — minor 차이는 `ignoreUnknownKeys` 로 흡수. `document.json` 은 `schemaVersion` 필드를 보유하지 않으며, 버전 SSoT 는 `manifest.formatVersion` 단독 | 그 밖의 major 면 `UnsupportedFormatVersionException` |
| **W-2** | `pages.first()` 가 PermanentPage (Domain I-D2) | wellformedness 위반 |
| **W-3** | 모든 `EphemeralPage` 가 정확히 1 개의 `PermanentPage.ephemeralPageIds` 에 등록 (Domain I-D3) | wellformedness 위반 |
| **W-4** | `PermanentPage.ephemeralPageIds` 순서가 `pages` 평탄 순서와 일치 (Domain I-D4) | wellformedness 위반 |
| **W-5** | Document 안 모든 `PageId` / `ElementId` 유일 (Domain I-D6) | wellformedness 위반 |
| **W-6** | `EphemeralPage.overlays.isEmpty()` (Domain I-EP1) | wellformedness 위반 |
| **W-7** | `EphemeralPage.flowRange` 의 `(startParaIndex, startCharInPara) <= (endParaIndex, endCharInPara)` 사전적 비교 (Domain I-EP3) | wellformedness 위반 |
| **W-8** | `EphemeralPage.flowRange` 의 char range 가 부모 `PermanentPage.flow.paragraphs` 안 유효 — `endParaIndex <= flow.paragraphs.size` 이며, `endParaIndex < flow.paragraphs.size` 인 경우 `endCharInPara <= flow.paragraphs[endParaIndex].textLength`, `endParaIndex == flow.paragraphs.size` 인 경우 `endCharInPara == 0`. 동일 패턴 start (Domain I-EP4) | wellformedness 위반 |
| **W-9** | 자식 EphemeralPage 들의 `flowRange` 가 char-level 순서대로 정렬, 겹침 없음, gap 없음 — 인접 EphemeralPage 의 `(endParaIndex, endCharInPara)` == 다음 EphemeralPage 의 `(startParaIndex, startCharInPara)` (Domain I-PP4) | wellformedness 위반 |
| **W-10** | 모든 이미지 element 의 `referenceKey` 마다 그 이름의 ZIP entry 가 존재 — 참조에서 entry 로 가는 방향만 검사하며, 어느 `ImageElement` 도 참조하지 않는 `media/*` entry 는 허용한다(문서에 실리지도 않는다) | 누락 시 손상 (`CorruptedContainerException`) |
| **W-11** | manifest.parts 의 `required = true` entry 가 ZIP 에 존재 + SHA-256 일치 | 손상 |
| **W-12** | 각 Paragraph 인스턴스가 정확히 하나의 TextFlow 의 `paragraphs` 에만 등장 — 객체 동일성 (IdentityHashMap 기반) (Domain I-TF4) | wellformedness 위반 |
| **W-13** | Document 안 모든 `ParagraphId` 유일 (Domain I-D7) | wellformedness 위반 |
| **W-14** | Document 안 모든 `RunId` 유일 (Domain I-D8) | wellformedness 위반 |
| **W-15** | (3.0) 모든 획 객체의 `body` 가 서로 다르고, 각 `body` 마다 같은 이름의 LOD 레코드가 그 페이지들의 `pages/{pageId}/lod` 항목에 있다 — 열 때 검사한다. 본문 레코드(`pages/{pageId}/strokes`)는 그 원본을 읽을 때 항목 SHA-256 · 레코드 부호와 함께 검사한다(§16.3) | 손상 (`CorruptedContainerException` — 원본 읽기에서는 `BodyUnavailableException` 의 원인) |
| **W-16** | (3.0) 부호화된 LOD(`lod.undecodable == false`)를 가진 이미지 element 마다 `lod/{media 파일 이름}.webp` 항목이 있고 SHA-256 이 맞다 — 열 때 검사한다 | 손상 |

invariant 위반 시 reader 는 `CorruptedContainerException` 또는 도메인 검증 실패 예외 (`DeserializationException`) 로 보고합니다.

**W-7~W-9 의 적용 범위**: W-7~W-9 는 `flowRange` 필드 자신의 내부 정합(사전적 비교·부모 char range 유효성·인접 자식 간 정렬)을 **저장 시점(직렬화)** 에서만 검증합니다. §6.4 가 규정하는 표시 권위 — 소비 시점에 재-layout 산출 또는 경계 스냅이 결정하는 실제 표시 line 범위 — 는 다른 층의 문제이므로, 한쪽이 다른 쪽의 검증 결정론에 관여하지 않습니다.

### 9.2 Writer 보장 항목 [목표 설계]

writer 는 직렬화 시 다음을 보장해야 합니다.

| ID | 보장 항목 |
|----|----------|
| **WR-1** | `manifest.formatVersion = "4.1"` 주입 (`document.json` 에는 `schemaVersion` 필드 없음 — 버전 SSoT 는 `manifest.formatVersion` 단독). `flowRange` wire format 은 4 필드 (`startParaIndex` / `startCharInPara` / `endParaIndex` / `endCharInPara`) 로 직렬화. 좌표 타입 (`RectEMU` / `PointEMU`) 은 Long 으로 직렬화 (JSON number 자연 호환 — v2.3 reader 도 정상 디코딩) |
| **WR-2** | manifest `formatVersion = "4.1"`, `format = "typen"` 주입 |
| **WR-3** | 모든 sealed class polymorphism 에 `classDiscriminator = "type"` 적용 |
| **WR-4** | `encodeDefaults = true` 로 default 값도 명시 인코딩 |
| **WR-5** | 이미지 element 의 `referenceKey`(모델 원본 키의 `raw`) 와 `media/*` entry name 정확 일치 |
| **WR-6** | manifest.parts 의 모든 `document.json` / `media/*` / `lod/*.webp` / `pages/*` entry 에 SHA-256 명시 |
| **WR-7** | ZIP entry 순서 (mimetype → media/* → lod/*.webp → 페이지마다 strokes · lod → document.json → manifest.json — §3.1) 준수 |
| **WR-8** | 형식 보장 항목이 아니다 — 형식은 파일 쓰기의 원자성 · 내구성을 규정하지 않는다. 앱 저장소 안의 `.typen` 쓰기는 저장·직렬화 모듈의 원자 쓰기가 맡고([Storage Spec](../storage/storage-spec.md) §3 · §6), 사용자가 고른 외부 위치로의 `.typen` 내보내기는 원자적이지 않다([Storage Spec](../storage/storage-spec.md) §3 INV-ST7) |
| **WR-9** | (3.0) 획의 본문 · LOD 레코드는 그 획이 지금 속한 페이지의 항목에 들어간다 — 획마다 본문 · LOD 레코드가 하나씩, 같은 순서로. 같은 원본 키 이름의 획 둘은 쓰지 않는다(writer 거부) |

writer 는 직렬화 전 Domain Model invariant (§9.1 의 Domain 항목들) 을 만족하는 상태에서만 직렬화를 호출하는 것이 호출자 계약입니다. invariant 가 깨진 모델의 직렬화는 수행하지 않습니다 (호출자 버그).

### 9.3 복구 전용 read 표면 — 검증 생략 (wire 무변경) [목표 설계]

저장 실패 편집 스냅샷의 격리 보존·복구(Editor Spec §21)는 본 wire 형식을 **그대로** 재사용합니다 — 복구 사이드카는 본 §3~§8 이 정의하는 컨테이너 구조·`document.json` schema 그대로의 `.typen` 컨테이너 사본이며, 새 스키마 필드나 별도 포맷을 도입하지 않습니다.

유일한 차이는 reader 측 검증 단계입니다. 복구 전용 read 진입점(`TypenDocumentSerializer.openForRecovery`)은 §9.1 의 W-1~W-14 항목 중 **Domain Model invariant 검증(W-2~W-9, W-12~W-14 — `DocumentValidator.validate` 호출)만 생략**합니다. 컨테이너 구조 검증(W-1 버전 · W-10 media 매칭 · W-11 체크섬)은 표준 reader 와 동일하게 수행됩니다 — 생략되는 것은 "역직렬화된 `Document` 가 도메인 관계 invariant 를 만족하는가" 뿐이며, "ZIP/JSON 이 손상되지 않았는가" 는 그대로 검사합니다.

이 read 표면은 저장 실패 시점 편집이 저장 게이트(§9.2 의 writer 호출자 계약)를 통과하지 못한 일시적 상태를 포함할 수 있다는 전제에서 존재합니다 — 그 상태를 표준 reader 로 읽으면 wellformedness 위반으로 거부되어 편집 내용 자체를 잃습니다. 이 표면의 소비자는 정확히 하나(복구 스냅샷 저장소)로 격리되며, 표준 로드 경로가 이 표면을 경유하는 것은 검증 게이트 우회이므로 금지됩니다. 반환된 `Document` 는 표준 로드 문서와 동일하게 재-layout 경로를 거쳐 표시 경계류 위반을 정규화한 뒤 편집 세션에 주입됩니다(Editor Spec §21.4) — 재-layout 으로 치유되지 않는 위반은 이후 표준 저장 게이트에서 다시 검증됩니다.

---

## 10. 본 명세의 범위 [위임]

본 명세는 `.typen` 의 **컨테이너 구조 + `document.json` schema + 다형 직렬화 정책** 만 정의합니다. 다음은 별도 명세 영역입니다.

- **Domain Model 자체 명세**: 클래스 시그니처 / invariant / 격상 알고리즘 의미 → [Domain Model Spec](../domain-model/domain-model-spec.md)
- **LayoutEngine 알고리즘**: boundary 검출 / EphemeralPage 자동 생성 / Reflow / 자식 재인덱싱 atomicity
- **Editor 호출 패턴**: 격상 트리거 detection / 인스턴스 교체 / cursor / selection 보존
- **RenderingPipeline 합성 알고리즘**: PermanentPage.flow + EphemeralPage.flowRange 결합 시각화
- **Reader / Writer 구현 명세**: 구체 클래스 / stream pipeline / 예외 매핑 / atomic write 구현 상세 → [Storage Spec](../storage/storage-spec.md)

---

## 11. 참고 [위임]

### 11.1 관련 명세 [위임]

- [Domain Model Spec](../domain-model/domain-model-spec.md) — 직렬화 대상 모델 정의 (1차 참조)
- [Editor Specification](../editor/editor-spec.md) §21 — §9.3 복구 전용 read 표면의 소비자(저장 실패 스냅샷 복구 사슬)

### 11.2 관련 표준 [위임]

- **ZIP**: PKWARE APPNOTE v6.3.x (UTF-8 entry name, general purpose bit 11)
- **EMU 단위**: ISO/IEC 29500 (`914,400 EMU = 1 inch`, `360,000 EMU = 1 cm`)
- **ISO 216**: 페이지 크기 표준 (A4 = 210 × 297 mm = 7,560,000 × 10,692,000 EMU)
- **RFC 4122**: UUID v4 (식별자 raw 권장 형식)
- **RFC 6838**: vendor MIME tree (`application/vnd.typen.document+zip`)
- **ISO-8601**: timestamp 표현 (`createdAt` / `modifiedAt`)

---

## 12. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0044](../../Decisions/ADR-0044-복구전용검증우회read표면격리.md) | 복구 전용 검증 우회 read 표면의 신설과 단일 지점 격리 | §9.3 이 규정하는 `openForRecovery` — 컨테이너 구조 검증은 유지하고 Domain Model invariant 검증(§9.1 의 일부 W 항목)만 생략하는 reader 변형의 결정 근거 |
| [ADR-0047](../../Decisions/ADR-0047-writeAtomic전역fsync내구성계약.md) | writeAtomic 전역 fsync — 저장 경로의 파일 내구성 계약 | 형식은 파일 쓰기의 원자성 · 내구성을 규정하지 않는다(§9.2 WR-8). 앱 전용 저장소(`filesDir/library/`) 안의 `.typen` 쓰기는 저장·직렬화 모듈의 원자 쓰기 `LocalFileManager.writeAtomic` 이 맡으며, 그 경로가 rename 전 파일 내용 fsync 를 보장하는 근거가 본 ADR 이다(디렉터리 엔트리 durability 는 범위 밖 — [Storage Spec](../storage/storage-spec.md) §3 INV-ST2 · §6). 사용자가 고른 외부 위치로의 `.typen` 내보내기는 이 원자 쓰기를 거치지 않는다([Storage Spec](../storage/storage-spec.md) §3 INV-ST7) |
| [ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) | 표시 경계의 자기정합 — 매체·로드 진입점의 재-layout 채택과 소비측 경계 스냅 | §6.4 가 규정하는 `flowRange` 의 지위 근거 — wire 필드 자체·직렬화·`TypenFormatVersion` 은 불변이지만, 소비 시점의 표시 권위는 이 결정에 따라 매체·로드 진입점의 재-layout 산출로 대체된다. §9.1 W-7~W-9 는 그 상위 소비 결정과 무관하게 이 필드 자신의 저장 시점 내부 정합만 검증한다 |
| [ADR-0089](../../Decisions/ADR-0089-페이지방향의실효치수저장모델채택.md) | 페이지 방향의 실효 치수 저장 모델 채택 — 방향 필드 폐지와 파생 술어 강등 | §6.7 의 `PageSettings` wire 형상(방향 키 없음 · 가로 page 는 `widthEmu > heightEmu`)과 §8.2 의 구세대 키 관용 정규화, §8.3 이 그 필드 제거를 minor 로 판정하는 근거 |
| [ADR-0126](../../Decisions/ADR-0126-구문서의로드재레이아웃자동흡수와앱내무고지.md) | 구 문서의 로드 재-layout 자동 흡수와 앱 내 무고지 — 릴리스 노트 고지, 자동 재저장 없음 | §6.4 가 규정하는 `flowRange` 두 세대(정준 측정 격자의 앱 산출 = 전 엔진 공통 line 경계 / 구 앱 산출 = 외래 격자)를 wire 가 구별하지 않는 근거 — 격자 식별자 · 세대 마커를 wire 에 싣지 않고(`TypenFormatVersion` 불변, [ADR-0023](../../Decisions/ADR-0023-오버플로cover불변식합집합모델확정.md) 의 격자 정보 배제 기준 승계) 소비 시점 재-layout([ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) 규정 1)이 두 세대를 같은 방식으로 대체하며, 재-layout 된 chain 은 사용자 편집 뒤 자동 저장으로만 파일에 실린다(열기만으로 파일을 다시 쓰지 않음). §9.1 W-7~W-9 는 세대와 무관하게 이 필드 자신의 저장 시점 내부 정합만 검증한다 |
| [ADR-0132](../../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | overlay 겹침 순서의 겹침 층 모델 — zOrder = 층 값(도형·이미지 0 · 손글씨 1) + 층 안 리스트 순서, 구 문서의 reader 관용 정규화 | §6.6.1 의 `zOrder` writer 정책(겹침 층 값만 기록)과 §6.2.2 · §6.6.1 이 명문화한 `overlays` 배열 순서(같은 `zOrder` 안의 렌더 순서), §8.2 겹침 층 관용 정규화의 적용 지점(reader 의 `document.json` 해석 직후 · 파일 재기록 없음), §8.3 이 이 변화를 bump 없음으로 분류하는 근거 — 필드 · 스키마 · `TypenFormatVersion` 은 이 결정으로 바뀌지 않으며, 검증기는 층 값을 강제하지 않는다(§9.1 에 해당 W 항목 없음) |
| [ADR-0215](../../Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 문서 원본의 문서 값 밖 보유와 페이지 단위 컨테이너 형식 3.0 | 형식 3.0 — 원본을 페이지 단위 항목으로, 구조와 LOD 만 읽는 열기, 2.x 앱의 3.0 거부(§1.2 · §16 · §18) |
| [ADR-0277](../../Decisions/ADR-0277-이미지crop은source분율공간의평행사변형으로표현하고형식을40으로올리며committed렌더를한경로로둔다.md) | 이미지 crop 은 source 분율 공간의 평행사변형으로 표현하고 .typen 형식을 4.0 으로 올리며 committed 렌더를 한 경로로 둔다 | 형식 4.0 — 이미지 crop 의 뜻 변경과 오프셋 둘(§6.6.4), 3.0 컨테이너 reader 의 Major 3 · 4 판 선택(§5.7), 3.x 앱의 4.0 거부(§1.2), bump 정책 major 예(§8.3) |
| [ADR-0286](../../Decisions/ADR-0286-수식조각은Run의선택키로싣고형식을41로올린다.md) | 수식 조각은 Run 의 선택 키로 싣고 형식을 4.1 로 올린다 | 형식 4.1 — Run 의 `formula` 키 · 수식 조각 · 조판 결과 wire(§6.5.2), 4.0 앱의 4.1 수용과 수식 손실(§1.2), bump 정책 minor 예(§8.3) |
| [ADR-0222](../../Decisions/ADR-0222-획본문LOD의이진부호와무압축항목.md) | 획 본문 · LOD 의 이진 부호와 무압축 항목 | §17 레코드 이진 부호 · §3.3 본문 · LOD 항목 STORED · 옮겨 쓰기 |
| [ADR-0224](../../Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md) | 저장은 메모리에 있는 원본을 새로 부호화하고 메모리에 없는 원본만 옮겨 쓴다 | 옮겨 쓴 레코드 · 항목도 §17 의 같은 부호 판이어야 한다(writer 가 판을 확인 — §16.4) |
| [ADR-0270](../../Decisions/ADR-0270-삽입이미지의원본형식은PNGJPEGWebP로닫고바이트로판별하며그밖형식은다시부호화한다.md) | 삽입 이미지의 원본 형식은 PNG · JPEG · WebP 로 닫고 바이트로 판별하며 그 밖 형식은 다시 부호화한다 | §7.2 의 새 이미지 형식 · 이름 · type 규칙(첫 문단의 writer · reader 무검사는 유지) · §7.1 이름 규칙의 정의 위치 |
| [ADR-0229](../../Decisions/ADR-0229-외부dnote검사는Import게이트한곳에서두ZIP해석의대조로한다.md) | 외부 .typen 검사는 Import 게이트 한 곳에서 두 ZIP 해석의 대조로 한다 | §2.3 · §2.4 의 첫 entry 판정 지점(이름 먼저 · 짧은 내용 읽기)과 magic 단일 식별 — reader 가 입력 크기 검사를 하지 않는 경계 |

---
| [ADR-0312](../../Decisions/ADR-0312-제품이름Typen과패키지파일형식식별자변경.md) | 제품 이름 Typen 과 패키지 · 파일 형식 식별자 변경 | §1 형식 식별 — 확장자 `.typen` · 형식 식별자 `"typen"` · vendor MIME `application/vnd.typen.*` 의 근거. 형식 판 번호와 판별 읽기 호환은 바뀌지 않는다 |

## 13. 공개 인터페이스 [계약]

본 명세가 규정하는 wire 형식의 공개 표면은 `.typen` 직렬화기 하나로 수렴합니다 — 대표 심볼은 `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt:TypenDocumentSerializer` 이며, 진입 표면(§13.1)과 직렬화 대상 모델 의존(§13.2)으로 나누어 규정합니다.

### 13.1 Inbound — wire 형식의 진입 표면 [계약]

`.typen` wire 형식을 실제로 읽고 쓰는 코드 표면입니다 — `DocumentSerializer`(`core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/DocumentSerializer.kt:DocumentSerializer`) 인터페이스와 그 `.typen` 구현체(`TypenDocumentSerializer`)의 공개 API, 그리고 그 앞단의 형식 식별 진입점입니다.

| 메서드 | 시그니처 | 역할 |
|---|---|---|
| `serialize` | `fun serialize(document: Document, origins: BodyOrigins, output: OutputStream)` | `Document` 를 wire 4.1(3.0 컨테이너)으로 쓴다 — 획 · 이미지 원본은 `origins`(그 문서의 원본 출처)에서 얻는다(메모리 원본은 부호화, 메모리에 없는 원본은 옛 항목 바이트를 옮김 — [Storage Spec](../storage/storage-spec.md) §8.2). §9.2 의 WR-1 ~ WR-7 · WR-9 를 지킨다 — WR-5 는 element 마다 원본을 얻어 쓰고 얻지 못하면 실패하므로 성립하며, 같은 이미지 이름에 서로 다른 원본 · LOD 가 실린 문서와 같은 원본 키 이름의 획 둘은 쓰지 않고 실패한다. WR-8 은 형식 보장 항목이 아니다 |
| `open` | `fun open(file: File, mode: OpenMode): OpenedDocument` | manifest Major 로 판을 골라 연다(§5.7) — 3.0 은 구조 · LOD 만 읽고 원본은 열린 컨테이너의 세션이 필요할 때 읽는다(§16.3), 2.x 는 전체를 읽어 원본을 고정한다(§18). §8.2 겹침 층 관용 정규화 + §9.1 wellformedness 검증(`DocumentValidator.validate` 자동 호출). `mode` 는 읽은 원본을 남기는 편집 세션 · 남기지 않는 단발 연산 |
| `openForRecovery` | `fun openForRecovery(file: File, mode: OpenMode = EDIT): OpenedDocument` | §9.3 이 규정하는 복구 전용 read 표면 — 컨테이너 구조 검증(W-1 · W-10 · W-11 · W-15 · W-16)과 §8.2 겹침 층 관용 정규화는 수행하고 Domain Model invariant 검증(W-2~W-9, W-12~W-14)만 생략 |
| `FormatDetector.verifyMagic` | `internal fun verifyMagic(input: InputStream)` | §2.3 magic bytes 검사(ZIP 로컬 헤더 · 첫 entry 이름 · 내용 — 첫 entry 의 STORED 여부는 검사하지 않는다). 실패는 `InvalidTypenFormatException`. 3.0 열기와 Import 검사 게이트가 파일 이름을 믿지 않고 부르는 식별 진입점이다 |
| `FormatDetector.verifyHead` | `internal fun verifyHead(head: ByteArray, length: Int, ended: Boolean)` | 스테이징 복사가 받은 앞부분(로컬 헤더 고정부 30 바이트 + 첫 이름)으로 서명 · 첫 이름만 미리 판정 — 판정 reason 은 같은 입력의 `verifyMagic` 과 같다 |
| `TypenFormat.CURRENT_FORMAT_VERSION` | `val CURRENT_FORMAT_VERSION: TypenFormatVersion` | writer 가 주입하는 현행 wire 버전 (§5.7·§8.3 의 SSoT — 현재 `"4.1"`) |

이 표면을 부르는 생산 코드는 문서 저장소(`serialize` · `open` — [Storage Spec](../storage/storage-spec.md) §2.1 · §7), 복구 사이드카 저장소(`serialize` · `openForRecovery` — [Library Spec](../library/library-spec.md) §9.2), Import 의 스테이징 복사 · 검사 게이트(`verifyHead` · `verifyMagic` — [Library Spec](../library/library-spec.md) §7.1)입니다. import 수용/거부 판정 권위와 그 게이트 규칙의 정본은 [Overview](../../Overview.md) §5.2 가 소유하며(게이트의 순서 · 예외는 [Library Spec](../library/library-spec.md) §7 — 본 문서의 Bounded Context 밖입니다), 본 문서는 그 판정이 소비하는 wire 표면만 규정합니다.

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt:serialize` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt:open` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt:openForRecovery` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/DocumentSerializer.kt:OpenMode` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/FormatDetector.kt:verifyMagic` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/FormatDetector.kt:verifyHead` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenFormat.kt:CURRENT_FORMAT_VERSION` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Writer.kt:collectImages` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/repository/LocalDocumentRepository.kt:saveDocument` · `app/src/main/java/com/starpiece/typen/data/library/SidecarRecoverySnapshotStore.kt:record` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:importFromStream`

### 13.2 Outbound — 직렬화 대상 모델 [계약]

본 명세는 [Domain Model Spec](../domain-model/domain-model-spec.md) 이 정의하는 타입만 직렬화 대상으로 삼습니다 — 논리 변환 없이 1:1 직렬화합니다 (§1.3).

| 의존 대상 | 소유 모듈 | 관계 |
|---|---|---|
| `Document` / `Page`(`PermanentPage` / `EphemeralPage`) / `TextFlow` / `FlowRange` / `Paragraph` / `Run` / `PageElement`(`StrokeElement` / `ShapeElement` / `ImageElement`) | Domain Model ([Domain Model Spec](../domain-model/domain-model-spec.md)) | 직렬화 대상 — §6 이 이 계층의 wire 형상을 규정 |
| `DocumentValidator.validate` | Domain Model | reader 가 deserialize 직후 자동 호출하는 관계 invariant 검증 (§9.1) |
| `normalizedStacking` | Domain Model ([Domain Model Spec](../domain-model/domain-model-spec.md) §3.9) | reader 가 `document.json` 역직렬화 직후 호출하는 겹침 층 관용 정규화 (§8.2) — 규칙은 Domain Model 이 소유하고 본 형식은 적용 지점만 제공 |
| `TypenFormatVersion` | Document Model ([Domain Model Spec](../domain-model/domain-model-spec.md), 패키지 `core/document/version`) | wire 버전 SSoT — manifest 의 유일한 버전 필드 (§5.7·§8.3) |

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/validation/DocumentValidator.kt:validate` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/OverlayStackNormalization.kt:normalizedStacking` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/version/TypenFormatVersion.kt:TypenFormatVersion`

## 14. 모듈 용어 [계약]

| 용어 | 정의 (이 컨텍스트에서의 의미) | 코드 대응 |
|---|---|---|
| part | manifest.json 의 `parts` 배열 항목 1개 — ZIP entry(`document.json` · `media/*` · `lod/*.webp` · `pages/*`) 의 이름·타입·필수 여부·체크섬을 담는 메타데이터 (§5.4) | `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenPartEntry.kt:TypenPartEntry` |
| manifest | `.typen` ZIP 의 마지막 entry(`manifest.json`) — 형식 식별자·버전·displayName 캐시·parts 인덱스를 담는 최상위 스키마 (§5) | `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenManifest.kt:TypenManifest` |
| discriminator | sealed 다형 직렬화의 JSON 판별 키 — 본 명세 전 sealed 계층에서 공통으로 `"type"`(overlay 갈래 이름도 같은 키를 읽어 쓴다) (§8.1) | `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt:createDefaultJson` |
| referenceKey | `ImageElement` 가 자신이 참조하는 `media/*` entry 이름을 가리키는 식별자(모델의 원본 키 `raw`) — ZIP entry name 과 정확히 일치해야 함 (§7.1, W-10) | `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/OverlayWireSerializer.kt:ImageWire` |
| Loose Major 호환 | reader 가 `manifest.formatVersion` 의 major 로만 판을 고르고 minor 차이는 `ignoreUnknownKeys` 로 안전 흡수하는 호환성 정책 (§1.2·§5.7·§8.3, W-1) | `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt:openCommon` |
| 본문 항목 · LOD 항목 | (3.0) 페이지 하나의 획 원본 · 획 LOD 를 레코드로 담은 `pages/{pageId}/strokes` · `pages/{pageId}/lod` (§16.1) | `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Entries.kt:TypenV3Entries` |
| 레코드 | (3.0) 본문 · LOD 항목 안의 획 하나 — 원본 키 이름과 payload. 앞뒤 레코드와 무관하게 바이트 그대로 옮길 수 있다 (§17) | `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/RecordEntryCodec.kt:RecordEntryCodec` |
| 이미지 LOD 항목 | (3.0) 이미지 하나의 부호화된 LOD — `lod/{media 파일 이름}.webp` (§16.1) | `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Entries.kt:imageLod` |
| wellformedness | 역직렬화된 `Document` 가 만족해야 하는 관계 invariant 전체 — reader 가 `DocumentValidator.validate` 로 검증하는 대상 (§9.1) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/validation/DocumentValidator.kt:validate` |

컨텍스트 횡단 용어 (EMU, page-local 좌표, 결정론성 등) 의 정의는 [Overview](../../Overview.md) 가 소유하며 여기서 중복 정의하지 않습니다.

## 15. 관련 코드 위치 [계약]

| 코드 위치 | 역할 |
|---|---|
| `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt` | wire 형식 진입 파사드 (§3~§9) — `serialize` / `open` / `openForRecovery` / `createDefaultJson` |
| `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/` | 3.0 writer · reader · overlay 형상 · 레코드 부호 · 항목 이름 (§16 · §17) |
| `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v2/TypenV2Reader.kt` | 2.x reader (§18) |
| `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenManifest.kt` | manifest.json 최상위 스키마 (§5.2·§5.3) |
| `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenPartEntry.kt` | parts 배열 항목 스키마 (§5.4) |
| `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenFormat.kt` | 형식 상수 SSoT — 확장자·MIME·entry 이름·체크섬 규칙 (§2·§7.4). 확장자 · MIME · media 접두는 domain 정의를 가리킨다 |
| `core/document/src/main/kotlin/com/starpiece/typen/core/document/format/MediaFormat.kt` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/format/TypenMedia.kt` | 새 이미지의 형식 집합 · media 항목 이름 규칙 (§7.1 · §7.2) |
| `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/FormatDetector.kt` | magic bytes 단일 식별 · 첫 entry 판정 지점 · 스테이징 앞부분 판정 (§2.3 · §2.4) |
| `core/document/src/main/kotlin/com/starpiece/typen/core/document/version/TypenFormatVersion.kt` | wire 버전 값 타입 · 현행 버전 (§5.7·§8.3) |
| `core/document/src/main/kotlin/com/starpiece/typen/core/document/version/TypenFormatVersionSerializer.kt` | `TypenFormatVersion` ↔ JSON String 커스텀 Serializer |
| `core/document/src/main/kotlin/com/starpiece/typen/core/document/validation/DocumentValidator.kt` | reader 가 deserialize 직후 호출하는 관계 invariant 검증 (§9.1) |
| `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/PageSettings.kt` | `PageSettings` wire 서로게이트 KSerializer + 구세대 `orientation` 키 정규화 (§6.7·§8.2) |
| `core/document/src/main/kotlin/com/starpiece/typen/core/document/OverlayStackNormalization.kt` | 겹침 층 관용 정규화 규칙 — 두 판의 reader 가 호출 (§6.6.1·§8.2) |
| `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/` | 직렬화 대상 도메인 모델 전체 (§13.2 Outbound) |
| `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt` | `importFromStream` — 본 wire 표면의 대표 Import 소비자 (판정 권위는 [Overview](../../Overview.md) §5.2) |

## 16. 3.0 컨테이너 항목 [계약]

형식 4.x 는 이 절의 컨테이너 구조를 그대로 쓴다 — 이 절과 §17 의 "3.0" 은 컨테이너 세대 이름이며 wire Major 3 · 4 를 함께 가리킨다(§5.7).

코드 대응(대표 앵커 — 항목 이름 · writer · reader): `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Entries.kt:TypenV3Entries` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Writer.kt:write` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Reader.kt:read`

### 16.1 항목 [계약]

| 항목 | 이름 | 압축 | part `type` | `required` | 내용 |
|---|---|---|---|---|---|
| 이미지 원본 | `media/img-{UUID}.{ext}` | STORED | element 의 mimeType | `false` | 원본 바이트 (2.x 와 같음 — §7) |
| 이미지 LOD | `lod/img-{UUID}.{ext}.webp` | STORED | `image/webp` | `true` | 부호화된 LOD 바이트 — media 이름의 파일 부분에 `.webp` 를 붙인다(원래 확장자를 남겨 media 이름과 1:1). 디코드할 수 없는 이미지는 항목이 없다 |
| 페이지 획 원본 | `pages/{pageId}/strokes` | STORED | `application/vnd.typen.strokes` | `true` | 그 페이지 획의 원본 레코드(§17.2) — overlay 순서 |
| 페이지 획 LOD | `pages/{pageId}/lod` | STORED | `application/vnd.typen.stroke-lod` | `true` | 그 페이지 획의 LOD 레코드(§17.3) — 원본 항목과 같은 순서 |

획이 없는 페이지는 페이지 항목이 없다. `document.json` 의 획 객체는 `body`(원본 키 이름 — 레코드의 key), 이미지 객체는 `lod`(§6.6.4)를 싣는다.

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Entries.kt:pageStrokes` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Entries.kt:pageLod` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Entries.kt:imageLod` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/OverlayWireV3Serializer.kt:StrokeWire3` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/OverlayWireV3Serializer.kt:ImageWire3`

### 16.2 쓰기 [계약]

writer 는 §3.1 순서로 항목을 쓰고, 모든 항목(mimetype · manifest 제외)의 SHA-256 을 manifest parts 에 적는다. 획의 레코드는 그 획이 지금 속한 페이지의 항목에 들어간다(WR-9). 이미지는 원본 키 이름마다 media 항목 하나 · LOD 항목 하나(부호화된 LOD 일 때)를 쓴다.

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Writer.kt:write` · `core/storage/src/test/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3ContainerTest.kt:strokeMovedToAnotherPage_isWrittenIntoItsNewPageEntry_fromTheOldEntryBytes`

### 16.3 읽기 [계약]

reader(3.0)는 열 때 첫 entry(magic), 필수 part 존재, 획 LOD 항목 전부, `document.json`, 부호화 LOD 를 가진 이미지의 LOD 항목을 읽어 SHA-256 을 대조한다(W-11 · W-15 · W-16). 획 원본 항목 · media 항목은 읽지 않는다 — 원본을 처음 찾을 때 그 항목을 통째로 읽어 SHA-256 을 대조하고 레코드를 해석한다. 그래서 본문 항목 하나의 손상은 열기를 막지 않고 그 페이지 원본의 읽기만 실패시킨다(구현의 세션 · 지연 읽기 — [Storage Spec](../storage/storage-spec.md) §13). ZIP 의 STORED 항목 CRC 는 읽기가 검사하지 않으므로 지연 읽기의 무결성은 manifest 체크섬이 보장한다.

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Reader.kt:read` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/session/ContainerSession.kt:readVerified`

### 16.4 옮겨 쓰기 [계약]

저장은 메모리에 없는 원본을 옛 컨테이너의 레코드(획) · 항목(이미지) 바이트 그대로 옮겨 쓸 수 있다 — 레코드는 앞뒤 레코드와 무관한 자기완결 바이트라 다른 페이지 항목으로도 옮길 수 있다. 옮기는 획 레코드의 부호 판(§17.1)이 현행과 다르면 writer 가 거부한다. 옮긴 이미지 항목의 손상은 받는 쪽 ZIP 의 CRC(옛 중앙 디렉터리 값)와 새 SHA-256 누적이 잡는다([ADR-0222](../../Decisions/ADR-0222-획본문LOD의이진부호와무압축항목.md) · [ADR-0224](../../Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md)).

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Writer.kt:strokePayload` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Writer.kt:writeMedia`

## 17. 레코드 이진 부호 [계약]

코드 대응(대표 앵커): `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/RecordEntryCodec.kt:RecordEntryCodec` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/StrokeBodyCodec.kt:StrokeBodyCodec` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/StrokeLodCodec.kt:StrokeLodCodec` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/VarInt.kt:VarInt`

### 17.1 항목 틀 [계약]

```
항목   = 매직 4 B (ASCII) · 부호 판 1 B · 레코드 수 varint · 레코드 × 수
레코드 = keyLen varint · key UTF-8 · payloadLen varint · payload
```

- 매직: 획 원본 항목 `DNSB`, 획 LOD 항목 `DNSL`. 부호 판: `1`. 다른 매직 · 판은 손상이다
- varint: 부호 없는 LEB128(7 bit 씩, 최상위 비트 = 이어짐), 최대 10 바이트 — 열 번째 바이트는 비트 0 만 실을 수 있고(64 bit) 그 밖의 비트나 이어짐 표시를 실으면 손상이다
- zigzag(부호 있는 값 → 부호 없는 값): 0 → 0, −1 → 1, 1 → 2, −2 → 3 …
- 레코드 수 · 길이가 항목에 남은 바이트를 넘거나 항목 끝에 남는 바이트가 있으면 손상이다

### 17.2 획 원본 payload [계약]

```
payload = n varint · n × ( zigzag Δx · zigzag Δy · pressure f32 big-endian 4 B · zigzag Δt )
```

x · y 는 원점(`bounds` 좌상단) 상대 EMU(`Long`), 차분의 기준은 직전 점(첫 점은 0). 필압은 `Float` 비트를 그대로, 시각은 직전 점과의 차분이다 — 원본을 비트 단위로 되살린다(관용 정규화 없음).

### 17.3 획 LOD payload [계약]

```
payload = n varint · n × ( zigzag Δx · zigzag Δy · pressureStep u8 )
```

x · y 는 LOD 의 원점 상대 EMU(`Int`), 차분의 기준은 직전 점. 되살린 좌표가 `Int` 범위를 넘으면 손상이다.

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/StrokeBodyCodec.kt:encodePayload` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/StrokeLodCodec.kt:encodePayload` · `core/storage/src/test/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/StrokeRecordCodecTest.kt`

## 18. 2.x 읽기 호환 [계약]

현행 앱은 wire 2.x(`"2.3"` ~ `"2.7"`)를 읽는다 — 2.x reader 는 전 항목을 메모리로 읽어 §3 ~ §9 의 2.x 규칙(획 점은 `document.json` 안 page-local 절대 EMU, LOD 는 reader 가 만든다 — §6.6.2 · §6.6.4)대로 해석하고 원본을 메모리 저장소에 고정한다. 앱은 2.x 를 쓰지 않는다 — 2.x 로 연 문서의 다음 저장이 4.1 을 쓴다(열기만으로 파일을 다시 쓰지 않는다). 2.x writer 는 테스트 지원(2.x 읽기 경로 검증의 입력 생성)으로만 남는다.

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v2/TypenV2Reader.kt:read` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/OverlayWireSerializer.kt:OverlayWireSerializer` · `core/storage/src/testFixtures/kotlin/com/starpiece/typen/core/storage/testing/Typen27TestWriter.kt:Typen27TestWriter` · `core/storage/src/test/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3ContainerTest.kt:v2Document_openedAndSaved_becomesV3WithTheSameContent`

---

**문서 종료**
