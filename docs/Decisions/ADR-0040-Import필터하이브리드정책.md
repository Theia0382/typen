# ADR-0040: Import picker MIME 필터 하이브리드 정책 (allowlist 안내 + 사후 검증 필수 결합)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-08-30 |
| 이슈 | DOCUNOTE-224 |
| 관련 모듈 | Library, Document Management, Navigation |
| 대체 | — |

## Context

Library 의 Import 는 SAF picker 에서 `.dnote` 파일을 **선택 불가(회색)** 로 표시했다. 원인은 호출부가 vendor MIME 배열 하나만 넘기는 것이다 — `ActivityResultContracts.OpenDocument()` 계약에 `arrayOf(DnoteFormat.MIME_TYPE)` 를 launch 한다 (`LibraryScreen.kt:164-165, :291`; vendor MIME `application/vnd.docunote.document+zip` 은 `DnoteFormat.kt:44`).

그 아래에 세 겹의 구조적 사실이 있다.

1. **필터 레버가 하나뿐이다.** activity 1.9.3 AAR bytecode 실측상 `OpenDocument.createIntent` 는 `ACTION_OPEN_DOCUMENT` 에 `EXTRA_MIME_TYPES=input` 을 싣고 `setType("*/*")` 를 고정하며 category 를 붙이지 않는다. picker 의 활성/비활성을 가르는 값은 launch 배열 단 하나다. 대안 contract 도 해법이 아니다 — `GetContent` 는 MIME 을 단일 String 으로 더 좁히고, `CreateDocument` 는 Export 측 계약이다.
2. **앱은 제공자의 MIME 보고에 개입할 수 없다.** `.dnote` 는 플랫폼 `MimeTypeMap` 에 등록되지 않은 사설 확장자이고, 앱 manifest 에는 `DocumentsProvider`/`FileProvider` 선언이 없다 (`AndroidManifest.xml:5-57` 전문에 `<provider>` 부재). 따라서 제공자가 vendor MIME 을 보고하지 않는 파일은 **구조적으로** 비활성이 된다. 삼성 파일 매니저가 vendor MIME 을 인식하지 않는다는 사실은 DOCUNOTE-127 시점에 이미 알려져 있었고, 그 지식은 ACTION_VIEW 채널에만 적용됐다. 결함 자체는 DOCUNOTE-137 구현 중 설계의 "vendor + `*/*` 양 모드" 를 승인 게이트 없이 한쪽으로 축소하면서 들어왔다 (도입 커밋 `2af7f107`).
3. **선택 게이트에서 채널 비대칭을 해소할 방법이 없다.** ACTION_VIEW 는 manifest 의 `mimeType="*/*"` + `pathPattern` 폴백으로 확장자 기반 수신을 선언한다 (`AndroidManifest.xml:43-54`). 이는 manifest DSL 전용 선언 자산이며 `ACTION_OPEN_DOCUMENT` 에는 확장자 인자라는 개념 자체가 없다. 비대칭의 실체는 "폴백 누락" 이 아니라 **필터 표현력의 플랫폼 격차**이고, 대칭 회복은 선택 게이트가 아니라 **사후 검증**에서만 가능하다.

동시에 그 사후 검증 자리가 비어 있었다. `importFromStream` 의 유일한 거부 게이트는 ZIP 안 아무 위치의 `manifest.json` entry 를 찾아 디코드하는 검사뿐이라 (`LocalLibraryRepository.kt:974-977` ↔ `LibraryIndexStore.kt:200-232`), 첫 entry `mimetype` 도 그 내용도 보지 않는다. `DnoteManifest` 는 전 필드 기본값을 갖고 (`DnoteManifest.kt:56-70`) 파싱은 `ignoreUnknownKeys` 이므로, **내용이 `{}` 인 `manifest.json` 하나를 품은 임의 ZIP 이 Import 성공으로 수용된다**. 게다가 파일 복사(`:985-988`)가 인덱스 등재(`:1003-1005`)보다 앞서고 이후 본문 로드 실패는 경고 로그로만 삼켜지므로(`:1012-1018`), 결과는 "Import 완료" 안내 + 열리지 않는 카드다. 즉 필터를 넓히는 어떤 선택지든 **사후 검증 강화 없이는 채택할 수 없다**.

## Decision Drivers

- Highest 버그의 즉시 해소 — 사용자가 자기 앱이 Export 한 `.dnote` 조차 다시 선택하지 못한다 (`LibraryScreen.kt:203, :297` Export ↔ `:291` Import 의 왕복 단절).
- 제공자 보고값은 코드로 확정 불가하다 — 어떤 제공자가 `.dnote` 에 무엇을 붙이는지는 실기기 관측만이 정한다. allowlist 성립 여부가 여기에 직접 걸린다.
- picker 소음의 최소화 — 필터가 넓을수록 무관한 파일이 활성화되고, 잘못된 선택의 도달성이 커진다.
- 선택 게이트는 **안내**일 뿐 형식 판정이 될 수 없다 — 표현력 격차가 구조적이므로 판정 권위를 게이트에 둘 수 없다.
- 재발 방지 — "같은 지식을 한쪽 채널에만 적용" 한 비대칭이 결함의 원천이었다.

## Considered Options

- **A**: `EXTRA_MIME_TYPES` allowlist 확장 단독 — vendor + `application/octet-stream` + `application/zip`. 1줄 변경이고 누수 범위가 "제공자가 타입을 못 붙인 파일" 에 한정돼 picker 소음이 가장 작다. 그러나 제공자가 그 셋 밖의 값을 보고하면 여전히 비활성이며(코드로 확정 불가), 약한 backstop 을 그대로 두면 오선택의 조용한 실패가 남는다.
- **B**: `*/*` 단독 + 사후 검증 필수 결합. 제공자 구현 편차에 무의존한 결정론적 동작이고 DOCUNOTE-127 이 문서화한 해법 사다리의 종점이다. 대신 모든 파일이 활성화돼 picker 소음이 최대이고, 클라우드 전용 가상 문서까지 노출된다.
- **C**: 하이브리드 — A 의 3종 allowlist + B 급 사후 검증. 검증 비용은 B 와 동일하면서 picker 소음은 A 수준으로 낮다. 남는 것은 A 의 미달 위험뿐이다.

## Decision Outcome

채택: **C — 하이브리드**. picker 필터는 `arrayOf(DnoteFormat.MIME_TYPE, "application/octet-stream", "application/zip")` 3종 allowlist 로 넓히고, **그 확장은 사후 검증 강화와 필수로 결합한다**.

핵심은 두 조항이다.

1. **검증 없는 allowlist 단독 확장은 금지한다.** 필터를 넓히는 순간 비 `.dnote` 선택이 도달 가능해지므로, allowlist 확장과 사후 검증은 분리 가능한 두 개선이 아니라 하나의 결정이다.
2. **allowlist 는 안내이지 판정이 아니다.** 형식 판정의 권위는 전적으로 사후 검증에 있다. 선택 게이트는 사용자가 고를 대상을 좁혀 주는 편의일 뿐이며, 그 목록의 정확성에 안전성을 걸지 않는다.

B 를 택하지 않은 이유는 소음이다 — C 는 B 와 같은 결정론적 안전성을 사후 검증에서 얻으면서, 활성화되는 파일 집합을 "제공자가 타입을 못 붙였거나 ZIP 으로 본 파일" 로 좁힌다. A 를 택하지 않은 이유는 안전성이다 — 넓힌 필터를 약한 backstop 위에 얹는 것이 곧 이 결함의 반복이다.

## Consequences

- (+) 자체 왕복이 복구된다 — 앱이 Export 한 `.dnote` 를 앱의 Import picker 가 다시 선택할 수 있다.
- (+) 사후 검증은 **Data 레이어 `importFromStream` 내부**에 놓인다. SAF 와 ACTION_VIEW 두 진입점이 이미 domain 인터페이스 단일 지점으로 수렴하므로, 검증이 두 채널을 자동으로 함께 덮는다 — 결함의 원천이었던 채널 비대칭이 구조적으로 재발 불가해진다.
- (+) 거부는 앱 저장 영역에 어떤 흔적도 남기기 전에 끝난다 — 검증 전량을 파일 복사(`writeAtomic`) 이전에 배치해, 거부된 파일이 자가 복구 스캔에 흡수돼 되살아나는 경로를 배치만으로 차단한다.
- (−) **공개 예외 계약이 바뀐다.** Import 거부 예외가 `IllegalArgumentException` 에서 `DocumentException` 계열의 형식 예외로 이동한다 (IAE 의 하위가 아니다). `LibraryRepository` 의 `@throws` KDoc 과 호출측 처리가 동반 개정된다.
- (−) **allowlist 미달 위험이 남는다.** 제공자가 `application/octet-stream`·`application/zip` 이 아닌 값을 보고하면 picker 는 여전히 비활성이며, 그 값은 코드로 확정할 수 없다. 따라서 이 결정의 성립 확인은 **실기기 picker 관측이 1차 근거**이고, 자동 테스트는 배열 내용과 결선만 지킬 수 있다.
- (−) **가상 문서 노출이 남는다.** `OpenDocument` 가 `CATEGORY_OPENABLE` 을 붙이지 않으므로 클라우드 전용 문서가 picker 에 남을 수 있고, 권한 만료·다운로드 실패도 상존한다. 이 경로는 Repository 진입 이전의 비형식 실패라 형식 거부 문면으로 설명되지 않으며, 사용자 안내가 형식/비형식을 구분해야 한다.
- (−) picker 소음을 일부 받아들인다 — 타입이 붙지 않은 파일과 ZIP 이 함께 활성화된다. 이 비용은 B 대비 작지만 0 이 아니다.
- (+, 후속 보강) 위 (−) 가상 문서 노출 귀결은 구조적으로 축소됐다. picker intent 에 `CATEGORY_OPENABLE` 을 부여하는 `ActivityResultContracts.OpenDocument` 서브클래스를 도입해(`app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/OpenableOpenDocument.kt:OpenableOpenDocument`), byte stream 으로 열 수 없는 가상 문서를 선택 단계에서 배제한다. 잔여는 남는다 — 제공자가 그 문서를 openable 로 보고하는 경우, 권한 만료, 다운로드 실패. 이들은 여전히 Repository 진입 이전의 비형식 실패이며 형식 거부와 구분된 문면으로 안내된다. 결정의 역전이 아니라 같은 결정의 잔여 위험 축소이므로 본 ADR 의 상태는 그대로다.

## 근거 기록

- Worklog: [Iter01 Investigation](/Worklogs/2xx/22x/DOCUNOTE-224/Iter01-Investigation-01-SAFImport필터dnote선택불가조사) §2.1~§2.4(계약 bytecode 실측·비대칭 실체·backstop false-accept)·§5 D1(선택지 원문) · [Iter01 Planning](/Worklogs/2xx/22x/DOCUNOTE-224/Iter01-Planning-01-SAFImport하이브리드필터사후검증설계) §1·§2.1(3단 게이트 설계)·§2.9
- 결함 도입 커밋: `2af7f107` (DOCUNOTE-137 — 설계의 양 모드를 vendor 단독으로 축소)
- 관련 결정: [ADR-0004](/Docs/Decisions/ADR-0004-dnote자체포맷채택) (vendor MIME `application/vnd.docunote.document+zip` 확정 — 본 결정은 그 MIME 의 **picker 필터 용도를 한정**할 뿐 포맷 식별자로서의 지위를 뒤집지 않는다) · [ADR-0006](/Docs/Decisions/ADR-0006-SAF앱전용내부저장소) (외부 I/O 는 SAF Import/Export 로만 — 본 결정은 그 Import 경계의 필터·검증 정책이다)
