# Docunote File Format (.dnote) Specification v1.1

## 메타데이터

| 항목 | 내용 |
|------|------|
| Version | 1.1 |
| Date | 2026-04-28 |
| Status | Stable (Phase 2.5 채택) |
| Editor | android-developer (Claude) |
| Related Issues | DOCUNOTE-120 (결정), DOCUNOTE-121 ~ 129 (v1.0 구현), DOCUNOTE-134 (v1.1 manifest.displayName) |
| Related HLD | [Master HLD v1.2](/Docs/HLD/Master/docunote-master-hld-v1.2) §6.2 |
| Reference Implementation | `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/` |
| Previous Version | [v1.0](/Docs/Specs/dnote/dnote-format-spec-v1.0) |

---

## 1. Overview

### 1.1 형식 목적

`.dnote` 는 **Docunote 독자 파일 형식**입니다. ISO/IEC 29500 (.docx) 와 같은 외부 표준을 채택하지 않고, Docunote 의 도메인 모델 (Document → Section → Paragraph → ParagraphElement) 과 손글씨/도형 등 고유 기능을 손실 없이 직렬화/역직렬화하는 것을 목표로 합니다.

### 1.2 호환성 범위

| 시나리오 | 지원 |
|---|:---:|
| Docunote ↔ Docunote (양방향) | O |
| Docunote → PDF (단방향, Export) | O (DOCUNOTE-99 예정) |
| Docunote ↔ MS Word/.docx | X |
| Docunote ↔ Google Docs | X |

### 1.3 채택 근거 (DOCUNOTE-120)

- ISO/IEC 29500 (5,000+ 페이지) 완전 준수의 **비용 대비 ROI 낮음** (노트 앱 컨텍스트)
- **손글씨/브러시 프로파일** 등 Docunote 고유 기능은 .docx DrawingML 로 손실 없이 매핑 불가
- **양방향 외부 호환** (.docx open & save) 의 사용자 가치보다 **단방향 PDF Export** 가 사용자 시나리오에 적합
- Docunote ↔ Docunote 자체 교환에 집중 → 형식 단순화 + 신뢰성 향상

### 1.4 설계 원칙

- **단순성 (KISS)**: ZIP + JSON 2-tier (XML 트리 회피)
- **무결성**: SHA-256 체크섬 (manifest 에 명시)
- **Forward compatibility**: 알 수 없는 part / 필드 무시
- **신뢰성**: Atomic write (cache → 사용자 URI 복사)
- **자기 식별**: EPUB 방식 magic bytes (mimetype entry 0)

---

## 2. File Identification

### 2.1 확장자

- 확장자 (dot 제외): `dnote`
- 확장자 (dot 포함): `.dnote`
- 코드 SSoT: `DnoteFormat.EXTENSION` / `DnoteFormat.EXTENSION_WITH_DOT`

### 2.2 MIME Type

- 값: `application/vnd.docunote.document+zip`
- 코드 SSoT: `DnoteFormat.MIME_TYPE`
- RFC 6838 vendor tree (`vnd.docunote`) 사용
- ZIP 컨테이너이므로 `+zip` structured syntax suffix 부여

### 2.3 Magic Bytes

`.dnote` 파일은 다음 두 가지 검사로 식별됩니다 (EPUB 방식):

1. **ZIP local file header**: `PK\x03\x04` (4 bytes, offset 0)
2. **첫 ZIP entry**: 이름이 `mimetype` 이며, STORED (무압축), 내용이 정확히 `application/vnd.docunote.document+zip` (UTF-8, 끝 개행 trim)

이를 통해 `file(1)` 등 표준 도구가 .docx / .epub / .dnote 를 구별할 수 있습니다.

코드 참조: `FormatDetector.detectByMagic()`

### 2.4 식별 정책 (DOCUNOTE-120 D15)

- **확장자 우선** (빠른 경로, I/O 없음): 확장자가 `.dnote` 면 magic 검증 생략
- **확장자 폴백** (정확한 경로): 확장자가 다르면 magic bytes 검증 (JSON 등으로 잘못 명명된 .dnote 파일 자동 복구)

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
- 코드: `ZipOutputStream(out, Charsets.UTF_8)`

### 3.3 reader 자원 관리

- `InputStream` 은 reader 가 close 하지 않음 (호출자 계약, `DocumentSerializer` 인터페이스 준수)
- 내부 `ZipInputStream` 은 `NoCloseInputStream` 으로 underlying 보호
- `ZipInputStream` 자체는 `Inflater` 자원 해제를 위해 try-finally 로 명시적 close

---

## 4. mimetype Entry

### 4.1 사양

| 항목 | 값 |
|------|------|
| Entry name | `mimetype` |
| 압축 방식 | `STORED` (no compression) |
| 위치 | ZIP 첫 entry (offset 0 부근, central directory 무관하게 식별 가능) |
| 인코딩 | UTF-8 |
| 내용 | `application/vnd.docunote.document+zip` |
| 끝 개행 | 없음 (writer); reader 는 `\n`/`\r` trim 허용 |

### 4.2 STORED 작성 요구사항

`STORED` entry 는 ZIP 사양상 작성 전에 다음 필드를 미리 설정해야 합니다:

- `ZipEntry.size` = byte length
- `ZipEntry.compressedSize` = byte length (STORED 이므로 동일)
- `ZipEntry.crc` = CRC32 of bytes

코드 참조: `DnoteDocumentSerializer.writeMimetypeEntry()`

### 4.3 EPUB 관례 차용 근거

- 표준 도구 (`file(1)`, `unzip -p`) 로 컨테이너 형식 즉시 식별
- ZIP central directory 파싱 없이 처음 ~76 bytes 만으로 검증 가능
- DRM/암호화 없는 단순 식별 메커니즘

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
  "formatVersion": "1.1",
  "appVersion": "0.x",
  "displayName": "회의록 2026-04-28",
  "createdAt": "2026-04-28T10:23:45.123Z",
  "modifiedAt": "2026-04-28T10:24:12.456Z",
  "parts": [
    {
      "name": "document.json",
      "type": "application/json",
      "required": true,
      "checksum": "sha256:e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
    },
    {
      "name": "media/image-abc123-...-uuid.png",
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
| `format` | string | O | `== "dnote"` (정확히 일치, 대소문자 구분) | 다른 ZIP 기반 형식과 식별. `DnoteManifest.init` 에서 require |
| `formatVersion` | string | O | `^(0\|[1-9]\d*)\.(0\|[1-9]\d*)$` | "Major.Minor" 형식. Patch 미사용. `DnoteFormatVersionSerializer` 가 String ↔ `DnoteFormatVersion` 변환 |
| `appVersion` | string | O | 비어있을 수 있음 (Loose) | `BuildConfig.VERSION_NAME` (예: "0.1.0") |
| `displayName` | string | X (기본 `""`, **v1.1 추가**) | 비어있을 수 있음 (Loose) | 라이브러리 표시 이름. v1.0 파일 로드 시 필드 부재는 `ignoreUnknownKeys=true` 와 결합되어 안전. 빈 문자열은 "displayName 미설정" 시그널 (자가 복구 시 fileName/UUID 등으로 fallback) |
| `createdAt` | string | O | ISO-8601 UTC, 모델 검증 없음 | writer 는 `Instant.now().toString()` 주입 |
| `modifiedAt` | string | O | ISO-8601 UTC, 모델 검증 없음 | 저장 시점 갱신 |
| `parts` | array | O | 빈 배열 허용 (Loose) | document.json + media/* 의 메타데이터 |

### 5.6 displayName 활용 (DOCUNOTE-134, v1.1)

라이브러리 항목의 사용자 표시 이름을 `.dnote` 자체에 영속화하여 다음을 가능하게 합니다.

- **자가 복구**: `library_index.json` 손상/누락 시 `.dnote` 디렉토리 스캔 + manifest 부분 파싱으로 LibraryItem 복원
- **외부 공유**: `.dnote` 파일을 외부에 공유해도 displayName 메타데이터 보존
- **인덱스 SSoT 보강**: 인덱스와 `.dnote` 모두에 displayName 보유 (rename 시 양쪽 동시 갱신)

코드 참조:
- `LibraryIndexStore.parseManifestFromDnote()` - manifest 부분 파싱으로 displayName 복원
- `LocalLibraryRepository.rename()` - 인덱스 + .dnote manifest 동시 갱신
- `LocalLibraryRepository.createDocument()` - 새 .dnote 작성 시 displayName 주입

### 5.4 parts 항목 (DnotePartEntry)

| 필드 | 타입 | 필수 | 검증 규칙 |
|------|------|:---:|------|
| `name` | string | O | 비어있지 않음. ZIP entry 이름과 정확히 일치 |
| `type` | string | O | 비어있지 않음. MIME 타입 (예: `application/json`, `image/png`) |
| `required` | boolean | X (기본 false) | `true` → 누락 시 `CorruptedContainerException`. `false` → 누락 허용 (forward compat) |
| `checksum` | string | O | `"sha256:" + 64자 hex 소문자` (총 71자) |

### 5.5 자기 참조 회피

- `manifest.json` **자체** 의 체크섬은 `parts` 에 포함하지 않음 (자기 참조 불가)
- `mimetype` entry 의 체크섬도 `parts` 에 포함하지 않음 (관례, 내용 고정 + magic 검증으로 대체)
- 무결성 보장: ZIP CRC32 + JSON 파싱 무결성으로 충분

코드 참조: `DnoteDocumentSerializer.writeManifestEntry()`

---

## 6. document.json

### 6.1 위치 및 압축

- Entry name: `document.json`
- 압축: DEFLATED level 6
- 필수: `required = true` (manifest.parts 에 명시)

### 6.2 도메인 직렬화

`document.json` 은 `Document` 도메인 모델의 kotlinx.serialization JSON 직렬화 결과입니다:

- `Document` → 루트 객체
- `Section` (List), `Paragraph` (List), `ParagraphElement` (sealed interface)
- 좌표는 EMU (English Metric Unit) 단위
- 양방향 부모 참조 (`Section.parent`, `Paragraph.parent` 등) 는 `@Transient` 로 직렬화 제외 → 역직렬화 후 `ParentReferenceRestorer` 가 일괄 복원

### 6.3 ParagraphElement 다형 직렬화

`ParagraphElement` 는 sealed interface 로, 다음 4 가지 구현체를 가집니다:

| Kotlin 클래스 | `@SerialName` | 비고 |
|---|---|---|
| `Run` | `"run"` | 텍스트 + 서식 |
| `DrawingElement` | `"drawing"` | 손글씨 (스트로크 List) |
| `ShapeElement` | `"shape"` | 도형 (Phase 3) |
| `ImageElement` | `"image"` | 이미지 참조 (`imageData = referenceKey`) |

JSON discriminator 키: `"type"` (DOCUNOTE-128 결정으로 명시화)

```json
{
  "elements": [
    { "type": "run", "text": "안녕", "format": { ... } },
    { "type": "drawing", "strokes": [ ... ] },
    { "type": "image", "imageData": "media/image-abc.png", "mimeType": "image/png", ... }
  ]
}
```

코드 SSoT: `DnoteDocumentSerializer.createDefaultJson()` 의 `classDiscriminator = "type"` 명시.

### 6.4 ImageElement 와 미디어 분리

`ImageElement.imageData` 필드는 두 가지 형태를 가질 수 있습니다:

- **메모리 (in-RAM)**: Base64 인코딩된 이미지 byte (직렬화 전 도메인 상태)
- **파일 (in-.dnote)**: `media/` 디렉토리 내 ZIP entry 의 reference key (예: `"media/image-{uuid}.png"`)

writer 는 직렬화 시 `extractAndReplaceImages()` 로 Base64 → referenceKey 치환합니다 (Document deep-copy, 원본 무변경). reader 는 `restoreImages()` 로 referenceKey → Base64 복원합니다.

**referenceKey 형식 SSoT** (DOCUNOTE-120 P2):
- `"${MEDIA_DIRECTORY_PREFIX}image-${ImageElement.id}.${extension}"`
- 확장자: `image/png` → `png`, `image/jpeg` → `jpg`, `image/webp` → `webp`
- referenceKey == ZIP media entry name (정확히 일치)

### 6.5 Forward Compatibility

- `Json.ignoreUnknownKeys = true` → 새로 추가된 필드는 reader 가 무시
- `Json.encodeDefaults = true` → 기본값도 명시적 인코딩 (호환성)
- 알 수 없는 `ParagraphElement` `type` 값 → `kotlinx.serialization.SerializationException` → `DeserializationException` (도메인 역직렬화 실패) wrap

---

## 7. Media Parts

### 7.1 위치

- 디렉토리 prefix: `media/` (trailing slash 포함)
- 코드 SSoT: `DnoteFormat.MEDIA_DIRECTORY_PREFIX`

### 7.2 명명 규칙

- 형식: `media/image-{uuid}.{ext}`
- `{uuid}` = `ImageElement.id` (도메인 모델 ID, 예: UUID 문자열)
- `{ext}` = 6.4 의 확장자 매핑
- 예: `media/image-9b6f2c4e-1a3d-...-abc.png`

### 7.3 압축

- **STORED** (무압축)
- 근거: PNG/JPEG/WebP 는 이미 압축된 형식 → 재압축 비효율 (오버헤드만 증가)
- STORED 작성 요구사항: `size`, `compressedSize`, `crc` 사전 설정 필수

### 7.4 무결성

- 각 미디어 entry 의 SHA-256 은 manifest.parts 에 명시
- `required = false` 정책 (Loose):
  - 누락 허용 (manifest 에는 있으나 ZIP entry 가 없는 경우)
  - 단, `restoreImages()` 가 referenceKey → entry 매핑 시 누락 발견하면 `CorruptedContainerException`

### 7.5 Phase 1 지원 형식

| MIME | 확장자 |
|------|------|
| `image/png` | `png` |
| `image/jpeg` | `jpg` |
| `image/webp` | `webp` |

지원되지 않는 mimeType → `IllegalArgumentException` (writer)

---

## 8. Format Version

### 8.1 버전 체계

- 형식: **Semver Major.Minor** (Patch 미사용)
- 정규식: `^(0|[1-9]\d*)\.(0|[1-9]\d*)$`
- 코드 SSoT: `DnoteFormatVersion.CURRENT = DnoteFormatVersion(1, 1)` (v1.1 시점)

### 8.2 호환성 정책 (Loose)

```
reader.isCompatibleWith(file) := reader.major == file.major
```

- **같은 Major**: 호환 (Minor 차이 무관)
- **다른 Major**: 비호환 → `UnsupportedFormatVersionException`

이 정책은 `Json.ignoreUnknownKeys = true` 와 결합하여 reader 가 newer minor 버전도 안전하게 로드할 수 있도록 합니다 (forward compat).

### 8.3 버전 증가 규칙

| 변경 유형 | 증가 |
|------|------|
| 필드 추가 (default 있음) | Minor |
| ParagraphElement 신규 type 추가 | Minor (reader 는 unknown 무시 또는 deserialization 실패) |
| 필드 제거 / 시맨틱 변경 / discriminator 변경 | **Major** |
| referenceKey 형식 변경 | **Major** |
| ZIP entry 순서 또는 압축 방식 변경 | Minor 또는 Major (영향 평가) |

### 8.4 코드 참조

- `DnoteFormatVersion.parse()`: 형식 검증 + 파싱
- `DnoteFormatVersion.isCompatibleWith()`: 호환성 판정
- `DnoteFormatVersionSerializer`: kotlinx.serialization 커스텀 (String "Major.Minor" ↔ DnoteFormatVersion)

### 8.5 형식 버전 변경 이력

| 버전 | 변경 내용 | 호환성 영향 |
|:---:|------|------|
| **1.0** | 초기 형식 (DOCUNOTE-120) | - |
| **1.1** | `manifest.displayName: String = ""` 필드 추가 (DOCUNOTE-134, 라이브러리 메타 영속화) | Loose (Major 일치) 정책으로 1.0 ↔ 1.1 양방향 호환. 1.0 reader 는 `ignoreUnknownKeys=true` 로 displayName 필드 무시. 1.1 reader 는 1.0 파일의 displayName 필드 부재 시 기본값 `""` 사용 |

---

## 9. Compression

| Part | 압축 |
|------|:---:|
| `mimetype` | STORED |
| `manifest.json` | DEFLATED level 6 |
| `document.json` | DEFLATED level 6 |
| `media/*` | STORED |

DEFLATE level 6 근거 (DOCUNOTE-120 D6): `Deflater.DEFAULT_COMPRESSION` 으로 압축비/속도 균형. 노트 앱은 저장이 빈번하므로 max(level=9) 회피.

---

## 10. Integrity

### 10.1 체크섬 형식

- 알고리즘: SHA-256
- 표현: `"sha256:" + 64자 hex 소문자`
- 예: `"sha256:e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"`
- 코드 SSoT: `DnoteFormat.CHECKSUM_ALGORITHM_PREFIX`, `DnoteFormat.CHECKSUM_HEX_LENGTH`

### 10.2 체크섬 적용 범위

| Part | 체크섬 명시 |
|------|:---:|
| `mimetype` | X (관례, 내용 고정) |
| `manifest.json` | X (자기 참조 회피) |
| `document.json` | O (`required = true`) |
| `media/*` | O (`required = false`) |

### 10.3 검증 단계 (reader)

1. ZIP CRC32 검증 (Java `ZipInputStream` 자동)
2. mimetype entry 이름 + 내용 일치 검증
3. manifest.json 파싱 + `format == "dnote"` 검증
4. formatVersion Major 일치 검증
5. manifest.parts 각 항목에 대해:
   - `required == true` 이고 entry 누락 → `CorruptedContainerException`
   - 존재하는 entry 의 SHA-256 == manifest 의 expected → 불일치 시 `CorruptedContainerException`

코드 참조: `DnoteDocumentSerializer.deserialize()` Stage 1~7

### 10.4 1-pass + DigestOutputStream Tee (writer)

writer 는 이중 통과 (compute checksum → write) 를 회피하기 위해 다음 패턴 사용:

```kotlin
val digest = MessageDigest.getInstance("SHA-256")
val tee = DigestOutputStream(NoCloseOutputStream(zip), digest)
json.encodeToStream(document, tee)  // 쓰기와 동시에 SHA-256 누적
val checksum = "sha256:" + digest.digest().toLowerHex()
```

이를 통해 document.json 을 두 번 직렬화하지 않고도 manifest.parts 에 체크섬을 명시할 수 있습니다.

---

## 11. Forward Compatibility

### 11.1 알 수 없는 part

- manifest.parts 에 명시되지 않은 ZIP entry 가 있어도 reader 는 무시 (예외 없음)
- 단, ImageElement 가 참조하는 referenceKey 의 entry 가 없으면 `CorruptedContainerException`

### 11.2 알 수 없는 필드

- `Json.ignoreUnknownKeys = true` 적용 → reader 는 새로 추가된 필드를 안전하게 무시
- writer 는 `encodeDefaults = true` 로 기본값도 명시 인코딩 → 향후 reader 가 default 변경에 대비

### 11.3 알 수 없는 ParagraphElement type

- `Json.classDiscriminator = "type"` + sealed interface
- reader 가 모르는 `"type"` 값 → `kotlinx.serialization.SerializationException` → `DeserializationException` (도메인 역직렬화 실패) wrap
- 알 수 없는 type 을 무시할지 / 실패할지는 도메인 정책 (현재는 실패)

### 11.4 알 수 없는 part name 패턴

- 향후 `attachments/`, `thumbnails/` 등 새 디렉토리 추가 가능
- reader 는 모르는 디렉토리의 entry 를 무시

---

## 12. Atomic Write

### 12.1 정책

문서 저장 시 다음 절차를 따릅니다:

1. 앱 cache 디렉토리에 임시 파일 생성 (`{cacheDir}/dnote-write-{uuid}.tmp`)
2. ZIP 컨테이너 전체를 임시 파일에 작성 + 닫기
3. 사용자 SAF URI 로 임시 파일 복사 (ContentResolver)
4. 임시 파일 삭제

### 12.2 실패 처리

- 1~2 단계 실패: 임시 파일 삭제 시도, 사용자 파일 무변경
- 3 단계 실패: **임시 파일 보존** (사용자 데이터 보호 — 수동 복구 가능)
- 사용자에게 실패 위치 + 임시 파일 경로 보고

### 12.3 근거 (DOCUNOTE-120 D17)

- SAF URI 직접 쓰기 시 중간 실패 → 사용자 파일이 잘린 상태로 남음 (데이터 손실)
- cache 디렉토리는 앱 전용 + 항상 file path 접근 가능 → ZipOutputStream 등 표준 stream API 사용 가능
- 복사 단계는 ContentResolver 의 단일 atomic operation 으로 위임

---

## 13. Examples

### 13.1 최소 .dnote 파일 (이미지 없음)

```
my-document.dnote (ZIP)
├── mimetype          (STORED, "application/vnd.docunote.document+zip")
├── document.json     (DEFLATED, 빈 Document)
└── manifest.json     (DEFLATED)
```

manifest.json:
```json
{
  "format": "dnote",
  "formatVersion": "1.1",
  "appVersion": "0.1.0",
  "displayName": "회의록 2026-04-28",
  "createdAt": "2026-04-28T10:00:00Z",
  "modifiedAt": "2026-04-28T10:00:00Z",
  "parts": [
    {
      "name": "document.json",
      "type": "application/json",
      "required": true,
      "checksum": "sha256:e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
    }
  ]
}
```

document.json (예시):
```json
{
  "id": "doc-001",
  "sections": [
    {
      "id": "sec-001",
      "pageSettings": { ... },
      "paragraphs": [
        {
          "id": "para-001",
          "format": { ... },
          "elements": [
            { "type": "run", "id": "run-001", "text": "Hello", "format": { ... } }
          ]
        }
      ]
    }
  ]
}
```

### 13.2 미디어 포함 파일

```
notes.dnote (ZIP)
├── mimetype                            (STORED)
├── media/image-abc123-uuid-xyz.png     (STORED)
├── document.json                       (DEFLATED)
└── manifest.json                       (DEFLATED)
```

document.json 일부:
```json
{
  "elements": [
    {
      "type": "image",
      "id": "abc123-uuid-xyz",
      "imageData": "media/image-abc123-uuid-xyz.png",
      "mimeType": "image/png",
      ...
    }
  ]
}
```

manifest.json 일부:
```json
{
  "parts": [
    { "name": "document.json", "type": "application/json", "required": true, "checksum": "sha256:..." },
    { "name": "media/image-abc123-uuid-xyz.png", "type": "image/png", "required": false, "checksum": "sha256:..." }
  ]
}
```

### 13.3 손글씨 포함 파일

document.json 일부:
```json
{
  "elements": [
    {
      "type": "drawing",
      "id": "drw-001",
      "strokes": [
        {
          "points": [
            { "xEmu": 12345, "yEmu": 67890, "pressure": 0.5 },
            ...
          ],
          "brush": { ... }
        }
      ]
    }
  ]
}
```

손글씨는 별도 media entry 없이 document.json 내에 인라인 직렬화됩니다 (벡터 데이터, 압축 효율 양호).

---

## 14. Reference Implementation

### 14.1 코드 위치

| 파일 | 책임 |
|------|------|
| `data/serializer/dnote/DnoteFormat.kt` | 상수 SSoT (확장자, MIME, entry 이름, 체크섬 prefix 등) |
| `data/serializer/dnote/DnoteFormatVersion.kt` | Semver Major.Minor 모델 + Comparable + 호환성 판정 |
| `data/serializer/dnote/DnoteFormatVersionSerializer.kt` | kotlinx.serialization 커스텀 (String ↔ Version) |
| `data/serializer/dnote/DnoteManifest.kt` | manifest.json 스키마 + 검증 |
| `data/serializer/dnote/DnotePartEntry.kt` | parts 항목 스키마 + 체크섬 검증 |
| `data/serializer/dnote/FormatDetector.kt` | 형식 감지 (확장자 + magic, EPUB 방식) |
| `data/serializer/dnote/DnoteDocumentSerializer.kt` | Document ↔ .dnote ZIP 직렬화기 (DocumentSerializer 구현) |
| `data/serializer/dnote/io/NoCloseInputStream.kt` | ZipInputStream 의 underlying close 차단 |
| `data/serializer/dnote/io/NoCloseOutputStream.kt` | ZipOutputStream / DigestOutputStream tee 의 underlying close 차단 |
| `data/serializer/dnote/internal/ImageData.kt` | writer 내부: referenceKey + mimeType + bytes 묶음 |
| `data/serializer/dnote/internal/ParentReferenceRestorer.kt` | 역직렬화 후 양방향 부모 참조 복원 (Reflection) |

절대 경로:
- `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/data/serializer/dnote/`

### 14.2 의존 도메인 예외

- `domain/exception/InvalidDnoteFormatException` (Reason enum: EMPTY_FILE, NOT_A_ZIP, MISSING_MIMETYPE_ENTRY, MIMETYPE_CONTENT_MISMATCH)
- `domain/exception/CorruptedContainerException`
- `domain/exception/UnsupportedFormatVersionException`
- `domain/exception/SerializationException`
- `domain/exception/DeserializationException`

### 14.3 Json 설정 (SSoT)

```kotlin
fun createDefaultJson(): Json = Json {
    prettyPrint = false           // 파일 크기 최적화
    ignoreUnknownKeys = true      // forward compat
    encodeDefaults = true         // 호환성 (default 명시)
    classDiscriminator = "type"   // ParagraphElement 다형 직렬화 (DOCUNOTE-128)
}
```

코드 위치: `DnoteDocumentSerializer.createDefaultJson()`

---

## 15. 부록 A: DnoteFormat 상수 목록

| 상수 | 값 | 용도 |
|------|------|------|
| `EXTENSION` | `"dnote"` | 확장자 (dot 제외) |
| `EXTENSION_WITH_DOT` | `".dnote"` | 확장자 (dot 포함, intent filter 등) |
| `MIME_TYPE` | `"application/vnd.docunote.document+zip"` | MIME 타입 |
| `MIMETYPE_ENTRY_NAME` | `"mimetype"` | EPUB 방식 첫 entry 이름 |
| `MANIFEST_ENTRY_NAME` | `"manifest.json"` | manifest entry 이름 |
| `DOCUMENT_ENTRY_NAME` | `"document.json"` | document entry 이름 |
| `MEDIA_DIRECTORY_PREFIX` | `"media/"` | 미디어 디렉토리 prefix (trailing slash 포함) |
| `FORMAT_IDENTIFIER` | `"dnote"` | manifest.format 필드 값 |
| `CHECKSUM_ALGORITHM_PREFIX` | `"sha256:"` | 체크섬 prefix |
| `CHECKSUM_HEX_LENGTH` | `64` | SHA-256 hex 길이 |
| `CURRENT_FORMAT_VERSION` | `DnoteFormatVersion(1, 1)` | 현재 형식 버전 (v1.1 시점) |

---

## 16. 부록 B: 관련 결정 사항 (DOCUNOTE-120)

| Decision | 요약 |
|------|------|
| D1 | .docx 완전 준수 폐기 → .dnote 자체 형식 채택 |
| D2 | 호환성 범위 = Docunote ↔ Docunote 양방향, 외부는 PDF Export 단방향 |
| D3 | ZIP 컨테이너 + JSON parts (XML 회피) |
| D4 | mimetype entry (EPUB 방식, 첫 entry, STORED) |
| D5 | manifest.json 스키마 (format/formatVersion/parts) |
| D6 | DEFLATE level 6 (균형) |
| D7 | media/* STORED (이미지 재압축 회피) |
| D8 | 무결성 = SHA-256, manifest.parts 에 명시 |
| D9 | manifest 자체 + mimetype 은 parts 제외 (자기 참조 회피) |
| D10 | 1-pass + DigestOutputStream tee (writer) |
| D11 | required=false 기본 (Loose, forward compat 친화) |
| D12 | Semver Major.Minor (Loose, Major 일치 호환) |
| D13 | ignoreUnknownKeys=true + encodeDefaults=true |
| D14 | classDiscriminator = "type" 명시 (DOCUNOTE-128) |
| D15 | FormatDetector 정책 = 확장자 우선 + magic 폴백 |
| D16 | NoCloseInputStream/NoCloseOutputStream 으로 호출자 close 계약 보호 |
| D17 | Atomic write (cache → SAF URI 복사, 실패 시 tmp 보존) |

---

## 17. 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|------|
| **v1.1** | **2026-04-28** | **manifest 에 `displayName: String = ""` 필드 추가 (DOCUNOTE-134). 라이브러리 메타데이터 인덱스 영속화 및 자가 복구를 위해 도입. Loose 호환성 (Major 일치) 정책으로 v1.0 ↔ v1.1 양방향 forward compat 유지 (`ignoreUnknownKeys=true` + `encodeDefaults=true` + 기본값 `""`).** |
| v1.0 | 2026-04-28 | 초기 작성. DOCUNOTE-120 결정사항 + DOCUNOTE-121 ~ 129 구현 기반. Master HLD v1.2 §6.2 의 상세 명세 분리. |

---

**문서 종료**
