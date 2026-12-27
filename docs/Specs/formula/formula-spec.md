# 수식 Spec

## 메타데이터

| 항목 | 내용 |
|---|---|
| Date | 2026-10-18 |
| Status | Draft |
| Scope | 수식 — typst 수식 소스 하나를 엔진과 무관한 조판 결과로 바꾸는 조판 포트와 그 결과 모델, 내장 typst 엔진(Rust 네이티브 라이브러리)을 감싼 어댑터(감싸기 형상 · 샌드박스 · 작업자 · 시간 제한 · 실패 종류), 조판 결과를 Canvas 에 그리는 수식 렌더러, 엔진 판 · 수식 폰트 고정과 엔진 고지 생성 |
| Bounded Context | 수식 (`core/document/formula` · `core/formula` · `presentation/formula/panel` · `application/formula` · Rust 크레이트 `core/formula/src/main/rust/typen-formula`) — 인라인 수식 · 블록 수식 문단으로 문서 모델 · 레이아웃 · 렌더 스택 · 편집 엔진 · 편집 화면 열기에 결선되어 있다(§1.2) |
| Related | [Renderer Spec](../renderer/renderer-spec.md), [LayoutEngine Spec](../layout-engine/layout-engine-spec.md), [Domain Model Spec](../domain-model/domain-model-spec.md), [Editor Spec](../editor/editor-spec.md), [typen Format Spec](../file-format/file-format-spec.md), [Foundation Spec](../foundation/foundation-spec.md), [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목(`##` · `###` · `####`)에는 등급을 표기한다. 무표기 절은 금지된다 — 예외는 문서 머리의 메타데이터 표와 본 "§0 표기 규약" 절 자신뿐이다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "수식 Spec §N" 이 성립하기 위한 전제)
- 규칙 ID 는 접두 `FML-INV` 를 쓰며 본 문서의 이력 전체에서 전역 유일하다 — 폐기된 ID 도 재사용하지 않고, 의미가 바뀌면 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) §4.2 모듈 표이며, 본 문서는 자기 모듈의 의존 관계를 §2.2 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반(`{경로.kt:심볼}`)으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다. Rust · 빌드 파일은 경로만 적는다.
- 길이 · 위치 단위 EMU 와 그 환산의 유일 권위는 [Overview](../../Overview.md) §5.1 · §5.2 를 따른다.

---

## 1. Purpose 와 경계 [계약]

코드 대응(대표 앵커 — 조판 포트 · 어댑터 · 렌더러): `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetter.kt:FormulaTypesetter` · `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:TypstFormulaTypesetter` · `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/rendering/FormulaRendererImpl.kt:FormulaRendererImpl`

### 1.1 목적 [계약]

typst 수식 문법으로 쓴 수식 하나를 조판해 그림과 크기를 얻고, 그 그림을 화면 · PDF · 썸네일에 같은 결과로 그린다. 조판은 고정 판의 typst 공식 엔진이 하고, 앱은 그 결과를 엔진과 무관한 값(조판 결과)으로 받아 앱 렌더러로 그린다 — 엔진의 출력 파일 형식(PDF · SVG · PNG)은 쓰지 않는다.

모듈은 세 부분이다. domain 은 조판 포트와 조판 결과 모델을 둔다(Android 비의존). presentation 은 포트의 유일한 구현인 typst 엔진 어댑터(JNI · 레코드 해독 · 작업자)와 수식 렌더러를 둔다. Rust 크레이트는 엔진을 감싸 수식 하나를 컴파일하고 결과를 레코드로 돌려주는 네이티브 라이브러리다.

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaLayout` · `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/engine/TypstNative.kt:TypstNative` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/FormulaRenderer.kt:FormulaRenderer`

### 1.2 경계와 범위 밖 [계약]

**본 문서가 소유하는 것**: 조판 포트 · 결과 모델의 계약(§2 · §3), 엔진 내장 · 감싸기 · 샌드박스 · 실패(§3 · §4), 작업자 수명과 시간 제한(§5), 레코드 형식의 위치(§6), 수식 렌더러의 그리기 규칙(§7), 엔진 판 · 수식 폰트 고정과 엔진 고지 생성(§8).

**결선 현황**: 인라인 수식과 블록 수식(수식 하나만 담은 문단)이 결선되어 있다 — 결선의 계약은 각 소비 모듈 문서가 소유한다.

| 결선 | 소유 문서 |
|---|---|
| 문서 모델 — 수식은 문단 텍스트의 개체 대체 문자(U+FFFC) 1 자이고, 그 Run 이 수식 조각(소스 · 표시 형식 · 저장된 조판 결과)을 싣는다. 블록 수식은 블록 표시 형식 수식 Run 하나만 담은 문단이다(I-PA4) | [Domain Model Spec](../domain-model/domain-model-spec.md) §3.7 · §3.8 |
| `.typen` 저장 — Run 의 선택 키 `formula`(형식 4.1) | [typen Format Spec](../file-format/file-format-spec.md) §6.5.2 |
| 레이아웃 — 수식 측정(유효 결과 또는 결정적 자리 표지) · 수식 segment · 줄 높이 · hit, 블록 수식 문단은 수식 한 줄 · 문단 정렬 · 줄 단위 페이지 넘김 | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §22 |
| 렌더 스택 — 텍스트 렌더러가 수식 segment 를 수식 렌더러 · 자리 표지로 그림 | [Renderer Spec](../renderer/renderer-spec.md) |
| 편집 엔진 — 수식 넣기 · 바꾸기(같은 표시 형식이면 내용, 다르면 인라인 ↔ 블록 전환) · 지우기 명령, 글자 크기 서식의 명령 안 재조판(FML-INV17 예외), 블록 수식 문단의 넣는 자리 · 안의 입력 · 나누기 · 경계 병합 · 범위 접합 · 문단 서식 | [Editor Spec](../editor/editor-spec.md) §35 · §36 |
| 편집 화면 열기 · 복구 읽기 — 결과가 없거나 무효인 수식 채움 · 엔진 선적재(`application/formula`) | 본 문서 §2.1 · FML-INV17 | 
| 수식 편집 패널 — 넣기 · 재편집(INSERT "수식 넣기" · 수식 box 안 손가락 tap), 미리보기 단계 조판(작업 스레드 · 최신 요청 하나 · 인터럽트 없음), 성공한 조판마다 문서 반영 · 패널 세션 되돌리기 1 단위(`application/formula` · `presentation/formula/panel`) | [Editor Spec](../editor/editor-spec.md) §35.7 · §10.6 · 본 문서 FML-INV17 |
| 수식 복사 · 붙여넣기 — 평문 `$소스$` · `$ 소스 $` 와 클립 설명 extras 의 앱 전용 표현, 붙여넣기 준비의 조각 결과 채움(작업 스레드 · 명령 밖) · 표현 결과 형상 검사 | [Editor Spec](../editor/editor-spec.md) §24.4 · §37 · 본 문서 FML-INV17 · FML-INV18 |

문법 조각 단위 라이브 미리보기(커서가 머문 조각만 소스로 보이는 편집)는 없다 — 패널은 소스 칸 전체와 그 조판 그림을 따로 보인다.

**다음은 소유 문서로 위임한다.**

| 대상 | 정본 |
|---|---|
| 렌더 스택 조립 · 매체 문맥 · sub-renderer 목록 | [Renderer Spec](../renderer/renderer-spec.md) §5 · §11 |
| 폰트 자산 경로 상수의 소유(`FontResolver`) | [Renderer Spec](../renderer/renderer-spec.md) §9.2 |
| pt ↔ EMU · EMU → px 환산 권위(`CoordinateSystem`) | [Overview](../../Overview.md) §5.2 |
| 번들 고지 정본(`LICENSE.txt`)과 오픈소스 라이선스 화면 | [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) |
| 로깅 추상 · 비디버그 기록 수준 | [Foundation Spec](../foundation/foundation-spec.md) |

코드 대응: `core/typography/src/main/kotlin/com/starpiece/typen/core/typography/FontResolver.kt:ASSET_FORMULA_MATH` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/CoordinateSystem.kt:pointToEMURounded`

### 1.3 종단 시나리오 [계약]

**수식 하나 조판** — 호출자는 동기로 기다리고, 엔진 계산은 어댑터가 소유한 작업자 스레드에서 돈다.

```mermaid
sequenceDiagram
    participant C as 호출자
    participant A as 엔진 어댑터
    participant W as 작업자 스레드
    participant E as typst 엔진 (Rust)
    C->>A: typeset(소스, 표시 형식, 반 포인트 크기)
    A->>A: 첫 호출이면 라이브러리 적재 (실패 → 엔진 없음)
    A->>W: 요청 · 무효 판정 키 제출 (현재 작업자가 없으면 새로)
    W->>E: (첫 요청이면) World 생성 — 폰트 바이트 둘
    W->>E: 조판 (감싼 문서 컴파일)
    E-->>W: 레코드 v1 (성공 · 소스 오류 · 패닉)
    W->>W: 해독 (pt → EMU) · 엔진 패닉이면 World 해제 (§5.3)
    W-->>A: 조판 결과 · 실패
    A-->>C: 성공 (조판 결과) / 실패 (종류 · 진단)
    Note over A,W: 시간 제한을 넘기면 기다림만 끊고 작업자를 버려 교체 (§5)
```

코드 대응: `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:TypstFormulaTypesetter` · `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/engine/FormulaRecordDecoder.kt:FormulaRecordDecoder`

---

## 2. 공개 인터페이스 [계약]

코드 대응(대표 앵커): `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetter.kt:FormulaTypesetter`

### 2.1 Inbound — 제공하는 API [계약]

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| 조판 포트 `typeset(요청) → 결과` | 동기. 실패는 예외가 아니라 결과의 실패 종류로. 기다리는 중 인터럽트는 예외로 다시 던진다. 부르는 자리는 FML-INV17. 운영 소비자: 편집 엔진(글자 크기 서식) · 편집 화면 열기 채움 · 수식 편집 패널(미리보기 단계 — 인터럽트하지 않는다, §5.2) · 붙여넣기 준비의 조각 결과 채움. DI 는 typst 어댑터를 앱 수명 single 로 등록한다 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetter.kt:FormulaTypesetter` · `app/src/main/java/com/starpiece/typen/di/PresentationModule.kt:presentationModule` |
| 조판 요청 (소스 · 표시 형식 · 반 포인트 크기) | 크기는 문자 서식과 같은 반 포인트 단위(22 = 11pt), 양수 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetter.kt:FormulaRequest` |
| 표시 형식 (인라인 / 블록) | 블록은 display 형식 — 큰 연산자 · 극한 · 분수 크기가 인라인과 다르다. 블록 표시 형식 수식은 수식 하나만 담은 블록 수식 문단에만 있다(Domain Model I-PA4) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetter.kt:FormulaDisplay` |
| 조판 결과 · 실패 종류 · 진단 | §3 FML-INV2 · FML-INV7 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetResult.kt:FormulaTypesetResult` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetResult.kt:FormulaFailureKind` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetResult.kt:FormulaDiagnostic` |
| 조판 결과 모델 (크기 · 항목 · 무효 판정 키) | §3 FML-INV2 · FML-INV13 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaLayout` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaItem` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaLayoutKey` |
| typst 엔진 어댑터 (앱 구성: 폰트 원천 · 로거) | 포트의 유일한 구현 | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:TypstFormulaTypesetter` |
| 수식 World 폰트 원천 (자산 · 바이트 · digest) | 경로는 `FontResolver` 상수 둘뿐. 폰트 정체(digest 만)는 domain 포트로 따로 두어 레이아웃의 유효 판정이 같은 인스턴스를 받는다 | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/FormulaFontSource.kt:FormulaFontSource` · `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/FormulaFontSource.kt:FormulaFontAssets` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaFontIdentity.kt:FormulaFontIdentity` |
| 무효 판정 키의 digest 산식 (소스 · 바이트 SHA-256 소문자 16 진) | 어댑터 · 수식 조각의 유효 판정이 같은 한 곳을 쓴다 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaDigests.kt:FormulaDigests` |
| 편집 화면 열기 채움 `fill(문서)` · 엔진 선적재 `warmUp(문서)` | 작업 스레드에서만. `fill` 은 결과가 없거나 무효인 수식만 조판해 채운 문서(없으면 같은 인스턴스, 수식 하나마다 호출 코루틴 취소 확인), 채운 결과는 다음 편집 저장에 실린다. `warmUp` 은 수식이 든 문서에서 작은 요청 하나로 엔진 적재 · World 생성을 끝낸다 | `app/src/main/java/com/starpiece/typen/application/formula/FormulaOpenFill.kt:FormulaOpenFill` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/FormulaLayoutFill.kt:FormulaLayoutFill` |
| 수식 렌더러 `render(Canvas, 결과, 원점 x, baseline y, 글자 색, 매체 문맥)` | 원점은 그 Canvas 좌표(매체 px). 상태 없음 · 조판 안 함. 운영 소비자: 텍스트 렌더러(렌더 스택 조립기가 넘김, DI single) | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/FormulaRenderer.kt:FormulaRenderer` · `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/rendering/FormulaRendererImpl.kt:FormulaRendererImpl` |
| 글리프 폰트 대응 | 결과의 폰트 순번 → 같은 자산의 `android.graphics.fonts.Font` | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/rendering/FormulaGlyphFonts.kt:FormulaGlyphFonts` |

### 2.2 Outbound — 의존하는 타 모듈 API [계약]

| 의존 API | 소유 모듈 (Spec) | 코드 대응 |
|---|---|---|
| 부호 있는 pt → EMU 반올림 · EMU → px | [Domain Model Spec](../domain-model/domain-model-spec.md) §3.13.6 (변환 함수 · 입력 정의역) · [Overview](../../Overview.md) §5.2 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/CoordinateSystem.kt:pointToEMURounded` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/CoordinateSystem.kt:emuToPixel` |
| 반 포인트 → pt | [Domain Model Spec](../domain-model/domain-model-spec.md) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/FontSizePresets.kt:fromHalfPoints` |
| 수식 폰트 · 본문 폰트 자산 경로 | [Renderer Spec](../renderer/renderer-spec.md) §9.2 | `core/typography/src/main/kotlin/com/starpiece/typen/core/typography/FontResolver.kt:ASSET_FORMULA_MATH` · `core/typography/src/main/kotlin/com/starpiece/typen/core/typography/FontResolver.kt:ASSET_NOTO_SANS_CJK_REGULAR` |
| 매체 문맥 (dpi) | [Renderer Spec](../renderer/renderer-spec.md) §3.2 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/RenderMediaContext.kt:RenderMediaContext` |
| 선 끝 · 연결 → Paint 대응 | [Renderer Spec](../renderer/renderer-spec.md) §5.6 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/LinePaintConfigurator.kt:paintCap` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/LinePaintConfigurator.kt:paintJoin` |
| 래스터 텍스트 플래그 | [Renderer Spec](../renderer/renderer-spec.md) §9.1 | `core/typography/src/main/kotlin/com/starpiece/typen/core/typography/PaintPoolRole.kt:PaintPoolRole` |
| 선 끝 · 연결 어휘 | [Shape Spec](../shape/shape-spec.md) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/shape/ShapeStyle.kt:LineCap` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/shape/ShapeStyle.kt:LineJoin` |
| 수식 편집 진입 — 반영 명령(넣기 · 교체 · 삭제) dispatch · 패널 세션 group · 새 수식 서식 · 수식 조회 | [Editor Spec](../editor/editor-spec.md) §13.5 · §35.7 · §10.6 | `app/src/main/java/com/starpiece/typen/application/viewmodel/EditorViewModel.kt:dispatchFormulaEdit` · `app/src/main/java/com/starpiece/typen/domain/editor/EditorCommand.kt:RemoveFormula` · `app/src/main/java/com/starpiece/typen/domain/editor/FormulaTarget.kt:FormulaTarget` |
| 화면 dpi · 미리보기 렌더 | [Renderer Spec](../renderer/renderer-spec.md) §3.2 | `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/DpiConstants.kt:DpiConstants` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/FormulaRenderer.kt:FormulaRenderer` |
| 로깅 | [Foundation Spec](../foundation/foundation-spec.md) | `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:Logger` |

---

## 3. 핵심 규칙 [계약]

코드 대응(대표 앵커): `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaLayout`

| ID | 규칙 | 코드 대응 |
|---|---|---|
| FML-INV1 | **감싸기 형상** — 엔진에 넘기는 문서는 쪽 크기 자동 · 여백 0, 글자 = 수식 폰트 · 본문 폰트 · 요청 크기 · 기본 색은 표지 색 `rgb(1, 2, 3)` · 글자 위아래 경계 `bounds`(잉크), 그리고 수식 하나를 담은 `#box($소스$)`(블록은 `#box($ 소스 $)`)다. 수식 크기 · baseline 은 그 box 프레임에서 잰다 — box 없이는 단순 수식의 baseline 이 페이지 프레임에 녹아 사라지고, 기본 글자 경계로는 분모 · 첨자가 크기 밖으로 나간다. 감싸기 문자열의 정본은 Rust 쪽 한 곳이다 | `core/formula/src/main/rust/typen-formula/src/wrap.rs` |
| FML-INV2 | **결과 좌표계** — 모든 길이 · 위치는 EMU, +y 는 아래. 최상위 항목의 원점은 수식의 왼쪽 baseline 점, 그룹 안 항목은 그룹 좌표계 기준이고 그룹 변환(위치 포함)이 부모 좌표로 옮긴다. ascent · descent 는 잉크 경계(baseline 위 · 아래)다. 항목은 글리프 묶음 · 도형(선 · 사각형 · 곡선) · 그룹(변환 · clip 곡선)뿐이다 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaLayout` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaTransform` |
| FML-INV3 | **실제 크기로 조판** — 요청 크기(반 포인트)를 pt 로 바꿔 그 크기로 조판한다. 정규화 크기 · 배율 방식은 쓰지 않는다(`#` 코드의 절대 길이가 비례를 깬다). 크기는 무효 판정 키에 든다 | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:TypstFormulaTypesetter` |
| FML-INV4 | **환산 한 곳** — 엔진은 pt 를 내고, 해독기가 부호 있는 대칭 반올림(0.5 는 0 에서 먼 쪽)으로만 EMU 로 바꾼다. 어댑터 · 렌더러는 12,700 을 직접 쓰지 않는다 | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/engine/FormulaRecordDecoder.kt:FormulaRecordDecoder` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/CoordinateSystem.kt:pointToEMURounded` |
| FML-INV5 | **칠** — 불투명 표지 색으로 칠해진 글리프 · 선 · 채움은 "색을 정하지 않음"(렌더 시점의 글자 색), 그 밖의 단색은 소스가 정한 색 그대로다. `#line` · `#rect` 같은 도형 함수는 색을 정하지 않아도 typst 기본값 검정이다. 표지 색과 똑같은 색을 소스가 쓰면 글자 색으로 그려진다 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaPaint` · `core/formula/src/main/rust/typen-formula/src/record.rs` |
| FML-INV6 | **지원 밖 내용은 소스 오류** — 이미지, 단색이 아닌 칠(그라디언트 · 타일링), 글자 외곽선, box 밖으로 빠져나간 내용(쪽이 둘 이상이거나 최상위 그림이 box 하나가 아님)은 조판하지 않고 소스 오류로 돌려준다 — 조용히 버려 소스와 다른 그림을 내지 않는다 | `core/formula/src/main/rust/typen-formula/src/record.rs` |
| FML-INV7 | **실패 종류 넷** — 소스 오류(문법 · 평가 오류 · FML-INV6), 시간 초과(기기 속도에 따라 갈림), 엔진 패닉(엔진 결함 — Rust 패닉 · World 생성 실패 · 엔진 호출 예외 · 형식에 맞지 않는 레코드 포함), 엔진 없음(이 기기에서 네이티브 라이브러리를 적재하지 못함 — 기기 사정). 진단은 엔진 원문 메시지와 요청 소스의 UTF-16 범위(소스 밖이면 없음)다 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetResult.kt:FormulaFailureKind` |
| FML-INV8 | **시간 제한** — 호출당 1 초. 엔진 계산은 멈출 수 없으므로 시간 제한은 기다림을 끊고, 그 작업자는 버려 교체한다. 버린 작업자는 하나까지 — 버린 계산이 아직 돌 때 또 시간 초과가 나면 그 계산이 끝날 때까지 이후 요청은 정상 수식이어도 곧바로 시간 초과다(§5) | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:DEFAULT_TIMEOUT_MILLIS` |
| FML-INV9 | **샌드박스** — 엔진 World 는 파일 읽기(`#read` · 경로 이미지 · 플러그인 · 패키지 매니페스트)를 항상 접근 거부로, 날짜를 없음으로 돌려준다. 패키지 내려받기 기능은 넣지 않는다. 그 밖의 `#` 코드는 수식 안에서 그대로 쓴다 | `core/formula/src/main/rust/typen-formula/src/world.rs` |
| FML-INV10 | **엔진 판 고정** — typst 는 정확 판 0.15.1(`Cargo.toml` 정확 지정 · `Cargo.lock` 의 typst 패키지 전부 · 엔진 판 문면 `"typst 0.15.1"`)이고, Rust 툴체인은 1.99.1 로 고정한다. 판을 올리는 것은 그 자체로 결정이다 | `core/formula/src/main/rust/typen-formula/Cargo.toml` · `core/formula/src/main/rust/typen-formula/src/lib.rs` · `core/formula/src/main/rust/typen-formula/rust-toolchain.toml` |
| FML-INV11 | **결정론 범위** — 같은 요청 · 같은 엔진 판 · 같은 폰트 바이트면 같은 결과다(같은 World · 새 World 모두). 호스트(x86_64)와 기기(arm64)의 결과가 같다는 것은 관측 사실(소수 4 자리 pt 요약)일 뿐 보장이 아니다 — 테스트 오라클은 호스트 결과를 기기 결과와 비교하지 않는다 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetter.kt:FormulaTypesetter` |
| FML-INV12 | **폰트 한 원천** — 엔진 World 에 등록하는 폰트 바이트(수식 폰트 New Computer Modern Math Book · 본문 Noto Sans KR Regular)와 렌더러의 글리프 폰트는 같은 자산 파일에서 온다(같은 바이트여야 글리프 ID 가 맞다). 경로는 `FontResolver` 상수 둘뿐이다. 수식 폰트 바이트는 typst-assets 0.15.1 의 파일 그대로다 | `core/typography/src/main/kotlin/com/starpiece/typen/core/typography/FontResolver.kt:ASSET_FORMULA_MATH` · `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/rendering/FormulaGlyphFonts.kt:FormulaGlyphFonts` |
| FML-INV13 | **무효 판정 키** — 소스 UTF-8 의 SHA-256 · 표시 형식 · 반 포인트 크기 · 폰트 digest(등록한 두 폰트 바이트를 등록 순서대로 이은 것의 SHA-256) · 엔진 판(기록용 — 엔진 판이 달라도 키로 결과를 버리지 않는다). 저장된 결과는 엔진 판을 뺀 넷이 지금 수식 · 글자 크기 · 폰트와 같을 때만 유효하다 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaLayoutKey` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaDigests.kt:FormulaDigests` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/FormulaPiece.kt:validLayout` |
| FML-INV14 | **렌더러 그리기** — §7 | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/rendering/FormulaRendererImpl.kt:FormulaRendererImpl` |
| FML-INV15 | (폐기 — 글자 크기 서식의 예외를 담아 FML-INV16 이 대체) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetter.kt:FormulaTypesetter` |
| FML-INV16 | (폐기 — 붙여넣기 준비의 조판 자리를 담아 FML-INV17 이 대체) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetter.kt:FormulaTypesetter` |
| FML-INV17 | **포트 호출 자리** — 레이아웃은 조판 포트를 부르지 않고 저장된 결과(유효할 때) 또는 결정적 자리 표지의 크기만 읽는다. 편집 명령도 부르지 않는다 — 예외는 글자 크기를 바꾸는 서식 명령 하나로, 크기가 바뀐 수식만 그 명령 안에서 동기로 다시 조판한다(조판이 글자 크기에 정확히 비례함이 확인되지 않았다). 그 밖의 조판은 명령 · 레이아웃 밖(편집 화면 열기 · 복구 읽기의 채움, 수식 편집 패널의 미리보기 단계, 붙여넣기 준비의 조각 결과 채움 — 셋 다 작업 스레드)에서 끝내고 명령은 끝난 결과를 받는다. 붙여넣기 준비는 문서에 들어가기 전의 클립보드 조각에서 결과가 없거나 무효인 수식만 그 수식 서식의 크기로 조판한다(문서 채움과 같은 판정 · 조판 — [ADR-0295](../../Decisions/ADR-0295-수식이든조각의붙여넣기는작업스레드에서준비하고메인에서적용한다.md)). 패널은 진행 중인 조판을 인터럽트하지 않는다(인터럽트는 작업자를 버린다 — §5.2) | `app/src/main/java/com/starpiece/typen/domain/editor/engine/Formatting.kt:retypesetResizedFormulas` · `app/src/main/java/com/starpiece/typen/application/formula/FormulaOpenFill.kt:FormulaOpenFill` · `app/src/main/java/com/starpiece/typen/application/formula/FormulaPanelViewModel.kt:FormulaPanelViewModel` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/fragment/FlowFragmentLayoutFill.kt:fillInvalid` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/FormulaLayoutFill.kt:filledPiece` |
| FML-INV18 | **붙여넣기 표현의 결과 형상 검사** — 클립보드 앱 전용 표현에서 해독한 조판 결과는 렌더러로 바로 가는 값의 형상을 검사하고, 어긋나면 그 결과만 버린다(수식은 남고 붙여넣기 준비가 다시 조판한다). 검사: 그룹 중첩 깊이 ≤ 64(렌더러 재귀의 기술 가드 — 엔진은 항등이 아닌 변환 · clip 그룹만 남겨 깊이는 사용자가 겹친 변환 · clip 수와 같고, 실제 엔진 코퍼스 74 결과의 최대가 4) · 변환 계수와 선 이음 한계가 유한 · 글자 크기 > 0 · 선 굵기 ≥ 0 · 점선 간격 각각 ≥ 0. advance · ascent · descent 부호는 보지 않는다(잉크 경계라 정상 수식에서 음수일 수 있다). `.typen` 가져오기의 결과는 이 검사를 거치지 않는다 — [ADR-0296](../../Decisions/ADR-0296-붙여넣기표현의조판결과는해독때구조를검사하고어긋난결과만버려다시조판한다.md) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayoutChecks.kt:isWellFormed` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayoutChecks.kt:MAX_GROUP_DEPTH` |

---

## 4. 엔진 내장 [계약]

코드 대응(대표 앵커): `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/engine/TypstNative.kt:TypstNative`

### 4.1 네이티브 라이브러리와 빌드 [계약]

엔진은 Rust 크레이트 `typen-formula`(라이브러리 이름 `typen_formula`)다. 수식 모듈(`core/formula`)의 빌드가 cargo-ndk 로 소스에서 빌드해 `arm64-v8a` 라이브러리 하나를 빌드 유형마다 jniLibs 생성 원천으로 싣는다(Rust 는 debug 앱에서도 release 프로필 — 크기 최적화 · LTO · strip · `panic = "unwind"`). 16KB 페이지 정렬은 NDK r28 이상 기본이다(NDK 판은 버전 카탈로그가 고정). 엔진을 쓰는 모듈의 단위 테스트 작업은 호스트용 라이브러리(테스트 진입점 기능 포함)에 의존하고 그 라이브러리를 입력으로 받으며, 수식 모듈의 단위 테스트 작업은 Rust 단위 테스트 작업에도 의존한다 — 엔진이 바뀌면 엔진 통합 테스트가 다시 돈다.

코드 대응: `core/formula/build.gradle.kts` · `gradle/libs.versions.toml` · `build-logic/src/main/kotlin/FormulaEngine.kt` · `core/formula/src/main/rust/typen-formula/Cargo.toml` · `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/engine/TypstNative.kt:TypstNative`

### 4.2 적재 [계약]

라이브러리는 첫 조판 요청에서 한 번 적재하고 결과를 기억한다. 적재하지 못하면(라이브러리가 없는 ABI 의 기기 — x86_64 에뮬레이터 · 32 비트 기기) 그 뒤 모든 요청이 엔진 없음(FML-INV7)이고, 진단에 적재 실패 원인이 실린다. 적재와 World 생성 시간은 info 로그로 남는다.

코드 대응: `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/engine/TypstNative.kt:load` · `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:TypstFormulaTypesetter`

### 4.3 JNI 경계와 패닉 [계약]

JNI 진입점은 넷이다 — World 생성(폰트 바이트 둘 → 핸들, 실패 0) · 조판(핸들 · 소스 · 표시 형식 정수 · pt 크기 → 레코드) · World 해제 · 엔진 판. 모든 진입점은 Rust 패닉을 잡는다 — 조판 중 패닉은 엔진 패닉 레코드로, 그 밖의 진입점은 실패 값으로 돌려주고 예외를 던지지 않는다. 표시 형식 정수(0 인라인 · 1 블록)의 대응은 앱 쪽 한 곳이다. 호스트 테스트 빌드에만 있는 패닉 표지 소스가 실제 진입점의 패닉 경계와 앱 쪽 World 교체를 함께 시험한다(Android 라이브러리에는 없다).

코드 대응: `core/formula/src/main/rust/typen-formula/src/jni.rs` · `core/formula/src/main/rust/typen-formula/src/test_hooks.rs` · `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/engine/TypstNative.kt:displayCode`

### 4.4 엔진 메모리 [계약]

엔진의 전역 메모이제이션 캐시는 조판이 끝날 때마다 비우기를 한 번 돌려, 직전 10 번의 비우기 동안 한 번도 다시 쓰이지 않은 항목을 버린다 — 서로 다른 수식 6,000 회 반복 조판에서 상주 메모리가 첫 1,000 회 뒤 평탄하다(호스트 실측).

코드 대응: `core/formula/src/main/rust/typen-formula/src/record.rs`

---

## 5. 작업자 수명 [계약]

코드 대응(대표 앵커): `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:TypstFormulaTypesetter`

### 5.1 작업자와 World [계약]

엔진 World 는 작업자 스레드 하나가 소유하고 그 스레드에서만 만들고 쓰고 해제한다. 요청은 그 작업자에 직렬로 들어간다. 상태 전이는 잠금 하나로 직렬화한다 — 포트는 여러 스레드에서 부를 수 있다.

코드 대응: `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:TypstFormulaTypesetter`

### 5.2 시간 초과와 교체 [계약]

상태는 현재 작업자 0 · 1 개와 버린 작업자 0 · 1 개다 — 동시에 엔진을 계산 중인 작업자는 최대 2 개다. 작업자 스레드를 바꾸는 것은 시간 초과와 인터럽트뿐이고(엔진 패닉은 World 만 바꾼다 — §5.3), 바뀐 작업자는 언제나 버린 작업자 자리로 간다. 엔진이 조판 안에서 쓰는 공용 병렬 풀(기기 코어 수만큼)은 작업자와 별개이며 이 상한의 세는 대상이 아니다.

1. 호출자는 시간 제한(FML-INV8)까지 기다린다.
2. 시간 초과가 나면 — 버린 작업자가 없거나 이미 끝났으면 현재 작업자를 버린 작업자로 옮긴다(돌던 계산이 끝나면 World 를 해제하고 스레드가 끝난다). 다음 요청은 새 작업자 · 새 World 로 받는다.
3. 버린 작업자가 아직 돌고 있으면 새 작업자를 만들지 않고 현재 작업자를 "막힘" 으로 둔다. 막힌 동안의 요청은 기다리지 않고 곧바로 시간 초과다.
4. 다음 요청 입구에서 버린 작업자가 끝났음을 보면 그 자리를 비우고, 막힌 작업자가 아직 돌고 있으면 버린 작업자로 옮기고, 이미 끝났으면 막힘만 풀어 그대로 쓴다.
5. 기다리는 중 호출 스레드가 인터럽트되면 작업자는 시간 초과와 같이 처분하고 인터럽트 예외를 다시 던진다 — 결과 종류로 바꾸지 않아 호출자의 취소가 보존된다.

코드 대응: `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:DEFAULT_TIMEOUT_MILLIS`

### 5.3 패닉 뒤 World 교체 [계약]

엔진 패닉(패닉 레코드 · 형식에 맞지 않는 레코드 · World 생성 실패 · 엔진 호출 예외)이면 그 요청을 처리한 작업자가 자기 스레드에서 World 를 해제하고 현재 작업자로 남는다 — 다음 요청(그 작업자에 이미 줄 선 요청 포함)은 새 World 로 받는다. 패닉 뒤 그 World 의 내부 상태를 믿지 않는다. 처분은 작업자 안에서 일어나므로 호출자가 이미 떠난 요청(시간 초과 · 인터럽트)의 패닉에도 같다. 엔진의 공유 상태는 World 아니면 프로세스 전역이라 작업자 스레드를 바꿔도 더 격리되는 것이 없다 — 스레드는 그대로 둔다. JVM `Error` 는 World 만 해제하고 다시 던지며 호출자는 엔진 패닉 실패를 받는다.

코드 대응: `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:TypstFormulaTypesetter`

---

## 6. 결과 레코드 [위임]

엔진이 JNI 로 돌려주는 바이트 형식(레코드 v1 — 마법 수 · 판 · 상태 · 항목 태그 · 칠 · geometry · 진단 · 패닉)의 정본은 Rust 크레이트 `src/record.rs` 의 머리 주석이고, 앱 쪽 해독기가 그 형식을 따른다. 레코드는 프로세스 안의 JNI 경계에서만 쓰이며 저장되지 않는다. 형식에 맞지 않는 레코드는 엔진 패닉(FML-INV7)이다.

---

## 7. 렌더 [계약]

코드 대응(대표 앵커): `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/rendering/FormulaRendererImpl.kt:FormulaRendererImpl`

### 7.1 그리기 규칙 [계약]

- 원점: 렌더 시작에 Canvas 를 (원점 x, baseline y) 로 옮기고, 그 뒤로는 수식 좌표(EMU → px — 매체 dpi)만 쓴다. 끝에 되돌린다.
- 글리프 묶음: `drawGlyphs` 한 번. 글자 크기 · 위치는 EMU → px, 색은 칠(FML-INV5), 텍스트 플래그는 본문 래스터와 같은 래스터 역할 값(글리프 위치를 정수 px 로 스냅하지 않는다).
- 도형: 도형 원점으로 옮긴 뒤 선 · 곡선은 경로로(두께 · 선 끝 · 연결 · miter · 점선), 채운 사각형은 사각형으로 그린다. 선 끝 · 연결 대응은 도형 · 이미지 테두리와 같은 한 곳(§2.2). 점선 간격은 EMU → px 이고 개수가 홀수면 목록을 두 번 이어 짝수로 만든다(SVG · PDF 와 같은 규칙).
- 그룹: 변환을 이어 붙이고(선형 부분은 그대로, 평행 이동만 EMU → px), clip 이 있으면 그 경로로 자른 뒤 자식을 그린다.
- 렌더러는 상태가 없다 — 화면 · PDF · 썸네일 · 수식 편집 패널 미리보기가 같은 구현을 쓰고 매체 차이는 dpi 하나다(미리보기는 화면 매체로 화면 dpi 의 1.5 배 · 상한 있음). 렌더 호출마다 `Paint` 하나 · 글리프 위치 배열 · 경로 · 점선 효과를 새로 만든다(호출당 할당 — 텍스트 렌더러가 수식 segment 마다 부르므로 수식이 많은 문서에서는 프레임 경로 할당이 수식 수에 비례한다).

코드 대응: `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/rendering/FormulaRendererImpl.kt:FormulaRendererImpl` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/LinePaintConfigurator.kt:paintCap`

### 7.2 PDF 기록 [계약]

수식 글리프는 PDF(Android 플랫폼 PDF 문서 API)에서 `drawGlyphs` 그대로 **Type 3 폰트**로 기록된다 — 수식 폰트 · 본문 폰트가 각각 임베딩된 서브셋(유니코드 대응 포함)이고 래스터 이미지는 없다. 선 · 곡선은 경로다. 화면과 PDF 는 같은 EMU 배치를 매체 dpi 로만 바꿔 그리므로 선 위치가 일치하고, 글리프 가장자리의 차이는 두 매체 래스터라이저의 안티에일리어싱 차이뿐이다(SM-X910 실기기 판정).

코드 대응: `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/rendering/FormulaRendererImpl.kt:FormulaRendererImpl`

### 7.3 확대 [계약]

편집 화면 확대는 다시 그리지 않고 변환 layer 의 배율로 건다 — 수식은 배율 1 의 dpi 로 기록되고, 확대 화면에서는 기록된 글리프 · 경로가 그 배율로 다시 래스터화되어 배율 4 에서도 가장자리 전이가 배율 1 과 같은 폭으로 선명하다(SM-X910 실기기 판정).

코드 대응: `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/rendering/FormulaRendererImpl.kt:FormulaRendererImpl`

---

## 8. 고정 · 고지 [계약]

코드 대응(대표 앵커): `core/formula/src/main/rust/typen-formula/Cargo.lock`

### 8.1 판 · 폰트 고정 가드 [계약]

단위 테스트가 엔진 판(FML-INV10)과 수식 폰트 바이트(FML-INV12 — SHA-256 · 크기)를 고정한다. 판 지정 · 엔진 판 문면 · 잠금 파일은 단위 테스트 작업의 입력이라 그 문면만 바뀌어도 가드가 다시 돈다.

코드 대응: `core/formula/src/test/kotlin/com/starpiece/typen/core/formula/FormulaEnginePinGuardTest.kt:FormulaEnginePinGuardTest`

### 8.2 엔진 고지 생성 [계약]

엔진 라이브러리에 링크되는 Rust 크레이트(대상 플랫폼 빌드가 실제로 컴파일하는 것 — proc-macro · 빌드 전용 · 다른 플랫폼 · 켜지지 않은 선택 의존 제외)의 고지는 번들 고지 정본의 PART 4 로 생성한다 — 크레이트마다 고른 라이선스(선택 표현은 Apache-2.0 → MIT → 첫 선택지) · 저작권 줄 · 출처, 라이선스 전문은 종류마다 한 번(실제 크레이트의 파일에서), NOTICE 파일 전문. 뺀 잠금 파일 패키지는 사유와 함께 제외 목록에 함께 생성한다. PART 4 머리에는 잠금 파일 SHA-256 이 실리고, 단위 테스트가 그 digest 와 "PART 4 목록 ∪ 제외 목록 = 잠금 파일 패키지 전체" 를 본다. 수식 폰트는 PART 1 항목으로(GUST Font License · LaTeX Project Public License 1.3c 전문, 묶음 중 한 파일만 수정 없이 실음 · 완전한 원본 출처) 싣는다.

코드 대응: `tools/rust_crate_notice.py` · `core/formula/src/main/rust/typen-formula/notice-excluded.txt` · `app/src/main/assets/LICENSE.txt` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/BundledLicenseNoticeGuardTest.kt:BundledLicenseNoticeGuardTest`

---

## 9. 모듈 용어 [계약]

코드 대응(대표 앵커): `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaLayout`

| 용어 | 정의 | 코드 대응 |
|---|---|---|
| 수식 | typst 수식 문법으로 쓴 소스 하나(`$` 없이) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetter.kt:FormulaRequest` |
| 표시 형식 | 인라인(텍스트 줄 안) / 블록(display 형식) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetter.kt:FormulaDisplay` |
| 조판 결과 | 수식 하나의 그림(글리프 묶음 · 도형 · 그룹)과 크기(advance · ascent · descent) — 엔진과 무관한 EMU 값 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaLayout` |
| 무효 판정 키 | 조판 결과를 만든 입력(소스 · 표시 형식 · 크기 · 폰트 digest · 엔진 판) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt:FormulaLayoutKey` |
| 표지 색 | 감싸기의 기본 글자 색 `rgb(1, 2, 3)` — 이 색의 칠은 "색을 정하지 않음" 으로 읽는다 | `core/formula/src/main/rust/typen-formula/src/wrap.rs` |
| 감싸기 | 수식 하나를 엔진이 컴파일할 문서로 만드는 형상(FML-INV1) | `core/formula/src/main/rust/typen-formula/src/wrap.rs` |
| 작업자 | 엔진 World 를 소유하고 조판을 직렬로 도는 스레드 하나 | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:TypstFormulaTypesetter` |
| 버린 작업자 | 시간 초과 · 인터럽트로 내려놓았지만 계산이 끝날 때까지 도는 작업자(최대 1) | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:TypstFormulaTypesetter` |
| 막힘 | 버린 작업자가 아직 도는데 현재 작업자도 시간을 넘긴 상태 — 이후 요청은 곧바로 시간 초과 | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt:TypstFormulaTypesetter` |
| 레코드 | 엔진이 JNI 로 돌려주는 조판 결과 바이트(§6) | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/engine/FormulaRecordDecoder.kt:FormulaRecordDecoder` | 
| 수식 편집 패널 | 수식을 넣고 고치는 편집 위치 카드 — 위 미리보기 그림 · 아래 소스 칸, 성공한 조판마다 문서에 반영([Editor Spec](../editor/editor-spec.md) §35.7) | `app/src/main/java/com/starpiece/typen/application/formula/FormulaPanelViewModel.kt:FormulaPanelViewModel` |
| 미리보기 단계 조판 | 패널이 소스 · 표시 형식이 바뀔 때마다 작업 스레드에서 도는 조판 — 대기는 최신 요청 하나, 진행 중 조판은 인터럽트하지 않고 끝까지 기다리며 지금 입력과 다른 요청의 결과는 쓰지 않는다 | `app/src/main/java/com/starpiece/typen/application/formula/FormulaPanelViewModel.kt:FormulaPanelViewModel` |

---

## 10. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0279](../../Decisions/ADR-0279-수식은고정버전typst공식엔진을네이티브로내장해조판하고Frame을앱렌더러가그린다.md) | 수식은 고정 버전 typst 공식 엔진을 네이티브로 내장해 조판하고 Frame 을 앱 렌더러가 그린다 | §1 · §3 FML-INV9 · FML-INV10 · FML-INV12 · §4 · §7 · §8 |
| [ADR-0280](../../Decisions/ADR-0280-수식의조판결과는문서에저장되는그림의정본이고고칠때만다시조판한다.md) | 수식의 조판 결과는 문서에 저장되는 그림의 정본이고 고칠 때만 다시 조판한다 | §3 FML-INV13 · FML-INV17 (결과 없는 수식을 채우는 자리는 ADR-0287 이 부분 대체) |
| [ADR-0281](../../Decisions/ADR-0281-수식은텍스트흐름안의원자이고인라인은대체문자1자블록은수식하나의문단이며수식끼리독립이다.md) | 수식은 텍스트 흐름 안의 원자다 | §1.2 결선 현황(인라인 · 블록 수식 문단 — 문서 모델 · 레이아웃 · 렌더 · 편집) · §2.1 표시 형식 |
| [ADR-0282](../../Decisions/ADR-0282-수식은편집패널에서넣고고치며조판은패널미리보기단계에서끝내레이아웃과편집명령이엔진을기다리지않는다.md) | 조판은 패널 미리보기 단계에서 끝내 레이아웃과 편집 명령이 엔진을 기다리지 않는다 | §3 FML-INV17. "확정하면 넣는다" 항은 [ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) 가 성공한 조판마다 반영으로 부분 대체한다(§1.2 결선 현황) |
| [ADR-0283](../../Decisions/ADR-0283-수식이섞인선택의복사는한클립에앱전용표현과평문typst소스를함께싣는다.md) | 수식이 섞인 선택의 복사는 한 클립에 앱 전용 표현과 평문 typst 소스를 함께 싣는다 | FML-INV17(붙여넣기 준비의 조판 자리) · [Editor Spec](../editor/editor-spec.md) §37 |
| [ADR-0284](../../Decisions/ADR-0284-수식소스가정한색은그색으로그리고색을정하지않은부분만글자색을따른다.md) | 수식 소스가 정한 색은 그 색으로 그리고 색을 정하지 않은 부분만 글자 색을 따른다 | §3 FML-INV5 · FML-INV6 · §7.1 |
| [ADR-0285](../../Decisions/ADR-0285-수식조판의시간제한은기다림을끊고계산중인작업자를버려교체하며버린작업자는하나까지둔다.md) | 수식 조판의 시간 제한은 기다림을 끊고 계산 중인 작업자를 버려 교체하며 버린 작업자는 하나까지 둔다 | §3 FML-INV8 · §5 |
| [ADR-0286](../../Decisions/ADR-0286-수식조각은Run의선택키로싣고형식을41로올린다.md) | 수식 조각은 Run 의 선택 키로 싣고 형식을 4.1 로 올린다 | §1.2 결선 현황(`.typen` 저장) |
| [ADR-0287](../../Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md) | 결과가 없거나 무효인 수식은 편집 화면 열기에서만 채우고 다음 편집 저장에 싣는다 | §2.1 열기 채움 · §3 FML-INV17 — 대상은 문서에 든 수식이다. 문서에 들어가기 전의 클립보드 조각 채움은 ADR-0283 · ADR-0295 의 붙여넣기 준비다 |
| [ADR-0288](../../Decisions/ADR-0288-블록수식문단은커서자리에넣고안의입력은이웃새문단으로보내며경계병합은빈쪽만지우고서식은넣은자리서식에서가운데정렬로둔다.md) | 블록 수식 문단은 커서 자리에서 나눠 넣고 그 안에서 친 글자는 이웃 새 문단으로 보낸다 | §1.2 결선 현황(블록 수식 문단의 편집 규칙 — 계약은 Editor Spec §36) | 
| [ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 수식 편집 패널은 성공한 조판마다 문서에 반영하고 패널 세션을 되돌리기 한 단위로 묶는다 | §1.2 결선 현황(수식 편집 패널) · §3 FML-INV17(미리보기 단계) · §9 |
| [ADR-0290](../../Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) | 수식 box 안 손가락 tap 은 caret 을 놓지 않고 그 수식의 편집 패널을 연다 | §1.2 결선 현황(패널 진입) |
| [ADR-0291](../../Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md) | 수식 편집 패널이 앱 안에서 닫히면 연 시점에 켜져 있던 문서 입력 세션을 다시 켠다 | §1.2 결선 현황(계약은 Editor Spec §18.8) |
| [ADR-0293](../../Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md) | 수식이 섞인 선택의 앱 전용 표현은 클립 설명의 extras 에 싣는다 | §1.2 결선 현황(수식 복사 · 붙여넣기 — 계약은 Editor Spec §24.4 · §37.5) |
| [ADR-0294](../../Decisions/ADR-0294-붙여넣은수식은복사한수식의서식을유지하고같이붙인텍스트는넣는자리서식을따른다.md) | 붙여 넣은 수식은 복사한 수식의 서식을 유지하고 같이 붙인 텍스트는 넣는 자리 서식을 따른다 | FML-INV17(붙여넣기 준비는 수식 서식 크기로 판정 · 조판) |
| [ADR-0295](../../Decisions/ADR-0295-수식이든조각의붙여넣기는작업스레드에서준비하고메인에서적용한다.md) | 수식이 든 조각의 붙여넣기는 작업 스레드에서 준비하고 메인에서 적용한다 | §3 FML-INV17 |
| [ADR-0296](../../Decisions/ADR-0296-붙여넣기표현의조판결과는해독때구조를검사하고어긋난결과만버려다시조판한다.md) | 붙여넣기 표현의 조판 결과는 해독 때 구조를 검사하고 어긋난 결과만 버려 다시 조판한다 | §3 FML-INV18 |

---

## 11. 관련 코드 위치 [계약]

| 목적 | 경로 |
|---|---|
| 조판 포트 · 요청 · 표시 형식 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetter.kt` |
| 결과 · 실패 종류 · 진단 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaTypesetResult.kt` |
| 조판 결과 모델 · 무효 판정 키 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayout.kt` |
| typst 엔진 어댑터 · 작업자 | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/TypstFormulaTypesetter.kt` |
| 수식 World 폰트 원천 · digest | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/FormulaFontSource.kt` |
| 폰트 정체 포트 · digest 산식 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaFontIdentity.kt` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaDigests.kt` |
| 엔진 없는 조판기(편집 엔진 생성자 기본값) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/UnavailableFormulaTypesetter.kt` |
| 문서 단위 결과 채움 · 재조판 · 수식 조각 단위 채움 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/FormulaLayoutFill.kt` |
| 붙여넣기 조각 결과 채움 · 결과 형상 검사 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/fragment/FlowFragmentLayoutFill.kt` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/formula/FormulaLayoutChecks.kt` |
| 편집 화면 열기 채움 · 엔진 선적재 | `app/src/main/java/com/starpiece/typen/application/formula/FormulaOpenFill.kt` | 
| 수식 편집 패널 보유자 · 상태 | `app/src/main/java/com/starpiece/typen/application/formula/FormulaPanelViewModel.kt` · `app/src/main/java/com/starpiece/typen/application/formula/FormulaPanelState.kt` |
| 수식 편집 패널 카드 · 창 호스트 | `app/src/main/java/com/starpiece/typen/presentation/formula/panel/FormulaPanelCard.kt` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/FormulaPanelHost.kt` |
| JNI 선언 · 적재 | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/engine/TypstNative.kt` |
| 엔진 seam | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/engine/FormulaEngineBinding.kt` |
| 레코드 해독 | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/engine/FormulaRecordDecoder.kt` |
| 수식 렌더러 interface | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/FormulaRenderer.kt` |
| 수식 렌더러 구현 · 글리프 폰트 | `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/rendering/FormulaRendererImpl.kt` · `core/formula/src/main/kotlin/com/starpiece/typen/core/formula/rendering/FormulaGlyphFonts.kt` |
| Rust 크레이트 | `core/formula/src/main/rust/typen-formula/` |
| 수식 폰트 자산 | `core/typography/src/main/assets/fonts/NewCMMath-Book.otf` |
| 엔진 고지 생성 | `tools/rust_crate_notice.py` |
| 실기기 계측 하니스 | `app/src/androidTest/java/com/starpiece/typen/presentation/formula/FormulaDeviceHarnessTest.kt` |
