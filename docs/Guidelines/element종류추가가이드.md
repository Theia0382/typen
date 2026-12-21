# element 종류 추가 가이드

무버전 단일 파일이다 — 개정 이력의 정본은 git 이력이다.

`PageElement` 에 새 자식 종류를 더할 때 손대거나 결정해야 하는 코드 지점을 안내한다. 이 문서가 소유하는 지식은 세 가지다 — 참여 지점의 행 목록, 각 지점의 누락을 무엇이 잡는가(검출 기제), 빠뜨렸을 때 드러나는 증상. 각 지점이 보장해야 하는 계약은 행이 링크한 Spec 이, 결정의 이유는 [ADR 원장](../Decisions.md)이 소유한다.

새 종류를 선언하면 컴파일 오류가 먼저 몇 곳을 가리키고, 컴파일이 통과한 뒤에는 단위 테스트 하나가 이 문서를 가리키며 실패한다. 그러나 참여 지점의 절반가량은 컴파일도 테스트도 잡지 못하는 **침묵** 지점이다 — 이 문서는 그 지점을 빠짐없이 따라가기 위한 목록이다.

---

## 0. 표기 규약

- **등급** — 모든 절 제목에 등급을 붙인다(머리와 이 절은 예외).
  - **[계약]** — 행과 서술이 코드와 일치함을 실측으로 확인한 절이다. 코드 앵커를 가지며, 문서 게이트 G3 가 앵커 심볼의 소멸·개명을 error 로 잡는다.
  - **[위임]** — 정본이 다른 문서에 있거나 범위 선언·참조 목록만 담는 절이다. 코드 앵커를 두지 않는다.
- **앵커** — 코드 지점은 `경로.kt:심볼` 형식으로 가리킨다. 경로는 코드 저장소 루트부터의 전체 경로이며, 라인 번호는 쓰지 않는다. 같은 줄에서 바로 앞 앵커와 같은 파일의 다른 심볼은 `:심볼` 로 이어 쓴다. 한 심볼 안에서 같은 호출이 반복되는 지점처럼 심볼 하나로 특정할 수 없는 곳은 감싸는 함수 심볼을 앵커로 두고 산문으로 좁힌다.
- **행 형식** — `ID | 지점 (앵커) | 할 일 · 결정 | 빠뜨리면 (증상) | 검출 | 계약 정본` 6열. 증상은 그 행 **하나만** 빠뜨리고 나머지는 모두 채운 상태를 기준으로 한다. 계약 정본은 그 지점의 계약을 담은 Spec 절이며, 계약을 담은 절이 없으면 `—` 이다.
- **검출 어휘** — 그 행을 빠뜨렸을 때 무엇이 먼저 드러내는가.
  - **컴파일** — 포괄 갈래(`else`) 없는 종류 분기이거나 추상 멤버라, 빠뜨리면 빌드되지 않는다.
  - **컴파일(갈래만)** — 갈래가 있어야 빌드되지만, 갈래의 **내용**이 틀리면 조용히 통과한다.
  - **단위 테스트** — 빌드는 되고 기존 단위 테스트가 실패한다.
  - **런타임** — 빌드와 테스트는 통과하고, 실행하면 곧바로 실패한다(예외 · DI 해석 실패).
  - **침묵** — 빌드 · 테스트 · 실행이 모두 통과하고 거동만 틀린다.
  - **산출물** — 새로 만들어야 하는 코드라, 빠뜨리면 그 기능 자체가 없다.
  - `*` 표시 — 새 생성자 인자에 기본값을 두지 않을 때만 그 검출이 성립한다. 기본값(아무것도 하지 않는 구현 등)을 두면 침묵으로 바뀐다.
- **행 ID** — 프로필 문자 + 번호(A1, B21 …). 폐지한 행의 ID 는 결번으로 두고 재사용하지 않는다 — 코드 리뷰·기록이 인용한 ID 의 뜻이 조용히 바뀌는 것을 막는다.

## 1. 범위 [위임]

- **대상** — `PageElement`(sealed)의 새 자식 종류. 페이지 위에 자유 배치되는 overlay element 다.
- **범위 밖**
  - 텍스트 흐름(`Paragraph` / `Run`) 안의 새 요소 종류. 편집 · 레이아웃 · 직렬화 경로가 overlay 와 달라 §2 ~ §6 의 행이 적용되지 않는다 — 텍스트 흐름 원자의 참여 지점은 선례인 수식 Run(인라인 수식 · 블록 수식 문단)으로 §10 이 따로 적는다.
  - 기존 종류 고유 기능의 확장 — 이미지 자르기(crop)와 그 진단, 도형 · 이미지 스타일 편집 패널. 새 종류가 같은 능력을 가져야 하면 그 기능 자체를 선례로 삼아 새로 만든다.
  - 새 겹침 층의 신설. 이 문서는 층을 배정하는 결정 지점(A3)만 가리킨다 — 새 층의 규칙은 [ADR-0132](../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md)의 개정 사안이다.

## 2. 진행 순서 [계약]

1. **프로필 판정** — 새 종류가 어느 프로필에 해당하는지 정한다(§3).
2. **자식 선언과 컴파일 행** — 새 자식을 선언하고(A1) 컴파일 오류가 가리키는 지점(overlay 직렬화기의 쓰기 갈래 A5 포함)을 채운다. 오류가 나는 종류 분기의 KDoc · 주석이 이 문서를 가리킨다. main 과 테스트 소스셋 양쪽의 오류를 모두 해소한다(A14). 오류 지점 가운데 B21 · C1 · C2(원본 확보) · C5 · C6 은 조건 행이다 — 조건에 해당하지 않는 종류는 기존의 "변환 없음" · "미디어 없음" · "원본 없음" 갈래에 합류한다. A5 의 읽기 갈래와 C2 의 필드 선언(원본을 element 밖에 두는 종류의 원본 키 · LOD)은 컴파일 오류로 드러나지 않는다.
3. **단위 테스트** — 컴파일이 통과하면 단위 테스트를 돌린다. 종류 집합 트립와이어(A15)가 이 문서를 가리키며 실패한다. 이제 검출 열이 "컴파일" 이 아닌 행을 해당 프로필마다 전부 확인한다 — 특히 **침묵** 행은 어떤 기제도 대신 확인해 주지 않는다.
4. **wire 전방 호환 결정과 문서 지점** — A6 의 결정(§4.1)을 내리고, 종류를 열거한 문서 서술을 갱신한다(§7).
5. **트립와이어 기대값 갱신** — 마지막 단계다. 기대 종류 집합과 wire 이름 맵에 새 종류를 넣는다(A15).

**손대지 않는 경로** — 아래는 종류를 분기하지 않으므로 새 종류를 위해 고칠 곳이 없다.

- 편집 명령 — overlay 명령(`app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:AddOverlay` · `:ReplaceOverlay` · 다건 `:AddOverlays` · `:RelocateOverlays` 등)이 `PageElement` 를 그대로 받으므로 새 명령이 필요 없다. 새 종류의 문서 변경도 반드시 명령 dispatch 를 거친다 — 문서를 직접 교체하는 우회 경로를 만들지 않는다([ADR-0012](../Decisions/ADR-0012-명령dispatchSSoT.md)).
- 합성 순서 · 순서 조정 · 로드 정규화 — 겹침 층 값과 리스트 순서만 본다(`app/src/main/java/com/starpiece/docunote/domain/document/OverlayComposition.kt:inCompositionOrder`).
- PDF 내보내기 호출부 · 썸네일 생성기 · 되돌림 지점 노출의 대상 산출 · 자동 저장 — 종류 분기가 없다. 되돌림 노출의 착지는 표시 rect(A2)를 경유한다.

종류 집합 트립와이어: `app/src/test/java/com/starpiece/docunote/domain/document/model/PageElementKindTripwireTest.kt:PageElementKindTripwireTest`

## 3. 타입 프로필 [계약]

| 프로필 | 해당 종류 | 행 |
|---|---|---|
| A | 모든 새 종류 | §4 (A1 ~ A24) |
| B | 선택 · 변형 가능한 종류 — 첫 선택 후보 판정(A13)이 조작 controller 를 돌려주는 종류. 현행 도형 · 이미지와 같은 조작 대상이다 | §5 (B1 ~ B22) |
| C | 능력 조건부 — 미디어 바이트를 참조하는 종류, 원본을 element 밖에 두는 종류, 지우개로 지워지는 종류, 새 도구 · 제스처로 만드는 종류 | §6 (C1 ~ C6, 행마다 조건) |

손글씨처럼 조작 대상이 아닌 종류는 §5 를 건너뛴다. B 해당 여부는 A13 에서 내리는 결정과 같다 — `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:controllerFor` 가 `null` 이 아닌 controller 를 돌려주면 B 다.

## 4. 프로필 A — 모든 새 종류 [계약]

| ID | 지점 (앵커) | 할 일 · 결정 | 빠뜨리면 (증상) | 검출 | 계약 정본 |
|---|---|---|---|---|---|
| A1 | 자식 선언과 추상 멤버 — `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:PageElement` · `:withZOrder` (선례 `app/src/main/java/com/starpiece/docunote/domain/document/model/StrokeElement.kt:StrokeElement` · `app/src/main/java/com/starpiece/docunote/domain/document/model/ShapeElement.kt:ShapeElement` · `app/src/main/java/com/starpiece/docunote/domain/document/model/ImageElement.kt:ImageElement`) | `PageElement` 와 같은 패키지에 새 자식을 선언한다(sealed 계승은 같은 모듈 · 패키지로 제한된다). `bounds` 는 owner 페이지의 page-local 절대 EMU 이며 폭 · 높이가 양수다. `withZOrder` 는 요청 값이 현재 값과 같으면 같은 인스턴스를 돌려준다 | 추상 멤버를 구현하지 않으면 빌드되지 않는다 | 컴파일 | [domain-model Spec §3.9](../Specs/domain-model/docunote-domain-model-spec.md) |
| A2 | 표시 rect — `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:displayBoundsEmu` | 종류 갈래를 더한다. 변환이 없는 종류는 `bounds` 그대로, 변환(이동 · 회전 · 스케일)을 가진 종류는 변환을 반영한 외접 사각형이다 — 꼭짓점 변환 산식은 `ElementTransform` 이 소유하므로 새로 쓰지 않는다 | 갈래가 없으면 빌드되지 않는다. 변환을 가진 종류가 `bounds` 를 돌려주면 되돌림 지점 노출의 착지와 강조 폴백 사각형이 이동 · 회전 전 자리를 가리킨다 | 컴파일 | [domain-model Spec §3.9](../Specs/domain-model/docunote-domain-model-spec.md) |
| A3 | 겹침 층 분류 — `app/src/main/java/com/starpiece/docunote/domain/document/model/StackingTier.kt:of` | 새 종류가 속할 겹침 층을 정한다. 기존 두 층(도형 · 이미지 층, 손글씨 층) 가운데 하나에 넣는 것이 기본이다. 새 층이 필요하면 층 모델의 개정이다(§1) | 갈래가 없으면 빌드되지 않는다 | 컴파일 | [domain-model Spec §3.9](../Specs/domain-model/docunote-domain-model-spec.md) |
| A4 | 생산자의 층 값 — 새 종류를 만드는 생산자 (선례 `app/src/main/java/com/starpiece/docunote/domain/document/model/StrokeElement.kt:create` · `app/src/main/java/com/starpiece/docunote/domain/shape/ShapeEngineImpl.kt:buildShape` · `app/src/main/java/com/starpiece/docunote/domain/image/ImageEngineImpl.kt:buildImage`) | 생산자가 `zOrder` 에 A3 에서 정한 층의 값을 직접 쓴다. 호출자가 `zOrder` 를 넘기는 인자는 두지 않는다 | 모델은 층 값을 강제하지 않는다. 세션 동안 합성 순서와 순서 조정의 이웃 판정이 잘못된 층에서 계산되고, 저장 뒤 다시 열면 로드 정규화가 층 값을 바로잡아 **겹침 순서가 바뀌어 보인다** | 침묵 | [domain-model Spec §3.9](../Specs/domain-model/docunote-domain-model-spec.md) |
| A5 | 직렬화 갈래 — 3.0 overlay 직렬화기 `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/v3/OverlayWireV3Serializer.kt:serialize` · `:deserialize` · 갈래 이름 `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/OverlayWireTypes.kt:OverlayWireTypes` (선례: 도형은 자기 `@Serializable` 직렬화기를 그대로, 획 · 이미지는 wire 형상 `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/v3/OverlayWireV3Serializer.kt:StrokeWire3` · `:ImageWire3`) | 갈래 이름 상수를 더하고(기존 이름과 겹치지 않게), 쓰기의 종류 `when` 에 갈래 이름과 갈래 필드를 쓰는 갈래를, 읽기의 갈래 이름 분기에 같은 이름의 갈래를 더한다. 원본을 element 밖에 두는 종류는 wire 형상 클래스를 따로 두고 원본 대신 원본 키 이름을 싣는다(선례 획 · 이미지 — 원본은 C2 · C5 의 항목). 2.x 읽기 직렬화기(`app/src/main/java/com/starpiece/docunote/data/serializer/dnote/OverlayWireSerializer.kt:OverlayWireSerializer`)는 손대지 않는다 — 2.x 문서에는 새 종류가 없다 | 쓰기 갈래가 없으면 빌드되지 않는다. 읽기 갈래는 문자열 분기라 빠뜨려도 빌드된다 — 새 종류를 담은 문서는 쓰기는 되지만 다시 열면 "알 수 없는 갈래" 로 로드 실패한다(같은 세션에서는 보이므로 늦게 드러난다) | 컴파일(쓰기) · 단위 테스트 (읽기 — A15 의 wire 이름 검사는 쓰기만 본다, 왕복 테스트로) | [dnote Spec §6.6.1](../Specs/dnote/dnote-format-spec.md) · [storage Spec §8.1](../Specs/storage/docunote-storage-spec.md) |
| A6 | wire 버전과 전방 호환 — `app/src/main/java/com/starpiece/docunote/domain/document/version/DnoteFormatVersion.kt:CURRENT` | 버전을 올리고 구 앱의 처분을 결정한다(§4.1) | 같은 Major 의 구 앱이 새 종류를 **담은** 문서를 열면 문서 전체가 "손상 또는 미지원 요소" 로 로드 실패한다(외부 열기 · Import 포함). 새 종류가 없는 문서는 정상이다 | 침묵 | [dnote Spec §8.2 ~ §8.4](../Specs/dnote/dnote-format-spec.md) |
| A7 | 렌더 분배 — `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt:dispatchOverlayElement` | 새 sub-renderer 를 호출하는 갈래를 더한다 | 갈래가 없으면 빌드되지 않는다 | 컴파일 | [renderer Spec §4.3](../Specs/renderer/docunote-renderer-spec.md) |
| A8 | 렌더러 주입 — `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt:DefaultPageRenderer` 생성자 + 새 sub-renderer 인터페이스와 구현 (선례 `app/src/main/java/com/starpiece/docunote/presentation/rendering/StrokeRenderer.kt:StrokeRenderer`) | 새 sub-renderer 인터페이스를 선언하고 페이지 렌더러의 생성자 인자로 받는다. 인자에 기본값을 두지 않는다 — 그래야 페이지 렌더러를 생성하는 조립 지점(A9)이 컴파일 오류로 드러난다 | 기본값을 두면 조립 지점에서 빠져도 빌드되어 그 매체에서 새 종류가 그려지지 않는다. 기본값이 없으면 페이지 렌더러를 직접 생성하는 기존 테스트 fixture 도 함께 고쳐야 한다 | 컴파일* | [renderer Spec §11.3](../Specs/renderer/docunote-renderer-spec.md) |
| A9 | 렌더 스택 조립 — `app/src/main/java/com/starpiece/docunote/presentation/rendering/assembly/RenderStackAssembler.kt:assemble` (조립 산출 `app/src/main/java/com/starpiece/docunote/presentation/rendering/assembly/RenderStackAssembler.kt:RenderStack` · 편집 화면 공유 의존 묶음 `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorDependencies.kt:EditorDependencies`) | 새 sub-renderer 구현을 생성해 페이지 렌더러에 넘긴다. 편집 화면이 그 렌더러를 파이프라인 밖에서도 쓰면(선례: 도형 · 이미지 렌더러의 미리보기 · 핸들) 조립 산출과 공유 의존 묶음에 같은 인스턴스를 담는 필드를 더한다. 조립은 편집 화면 · PDF · 썸네일이 함께 쓰는 하나라 매체마다 따로 고치지 않는다 | A8 의 인자에 기본값이 없으면 빌드되지 않는다. 기본값이 있으면 세 매체 모두에서 새 종류가 빠진다. 조립 함수 밖에서 렌더 부품을 따로 생성하면 조립 단일성 소스 게이트(`app/src/test/java/com/starpiece/docunote/presentation/rendering/assembly/RenderStackAssemblySourceGateTest.kt:RenderStackAssemblySourceGateTest`)가 실패한다 | 컴파일* · 단위 테스트(소스 게이트) | [renderer Spec §11.10](../Specs/renderer/docunote-renderer-spec.md) · [export Spec §3](../Specs/export/docunote-export-spec.md) (INV-EX1) |
| A12 | 되돌림 강조 형상 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/RevealBandGeometry.kt:revealBandShapes` | 새 종류의 강조 형상을 정한다. 최소 구현은 표시 rect(A2)를 채우는 사각형 한 줄(`Rect(displayBoundsEmu())`)이다 | 갈래가 없으면 빌드되지 않는다 | 컴파일 | [renderer Spec §23.4](../Specs/renderer/docunote-renderer-spec.md) |
| A13 | 첫 선택 후보 판정 — `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:controllerFor` · `:resolve` | 새 종류가 선택 · 변형 대상인지 정한다 — 대상이면 그 조작 controller, 아니면 `null`(첫 선택 후보가 아니며 위에 있어도 아래 element 를 가리지 않는다). `resolve` 는 대상 종류면 controller 와 선택 진입 action 을, 아니면 `null` 을 돌려준다. 이 결정이 프로필 B 해당 여부다(§3) | 갈래가 없으면 빌드되지 않는다 | 컴파일 | [editor Spec §28.4](../Specs/editor/docunote-editor-spec.md) |
| A14 | 테스트 소스셋의 종류 분기 — `app/src/test/java/com/starpiece/docunote/domain/document/model/PageElementSealedTest.kt:PageElementSealedTest` | 테스트의 종류 `when` 에 갈래를 더하고 새 종류의 케이스를 추가한다 | 테스트 소스셋이 빌드되지 않는다 | 컴파일 (테스트 소스셋) | — |
| A15 | 종류 집합 트립와이어 — `app/src/test/java/com/starpiece/docunote/domain/document/model/PageElementKindTripwireTest.kt:PageElementKindTripwireTest` | 이 문서의 다른 행을 모두 처리한 뒤, 기대 종류 집합과 wire 이름 맵에 새 종류를 넣고, wire 이름 검사가 쓰는 종류별 표본(`sampleOf`)에 새 종류의 표본을 더한다 — 진행 순서의 마지막 단계다(§2) | 두 검사(종류 집합 · wire 이름)가 이 문서를 가리키며 실패한다 | 단위 테스트 | — |
| A16 | 용지 변경의 페이지 안 밀어 넣기 — `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:translatedIntoPage` (선례 `app/src/main/java/com/starpiece/docunote/domain/document/model/ShapeElement.kt:translated` · `app/src/main/java/com/starpiece/docunote/domain/document/model/ImageElement.kt:translated`) | 종류 갈래를 더한다. 변환(이동)을 가진 종류는 자기 offset 이동 사본(`translated`)을 두고, 잉크 경계(A17)를 `ElementPagePlacement.translationInto` 만큼 그 사본으로 옮긴다 — 이동량이 0 이면 같은 인스턴스를 돌려준다. 그 종류의 `rebuildMoved`(B 프로필)도 같은 사본에 위임한다. 페이지 밖으로 이어지는 것이 허용된 종류(선례 손글씨)는 옮기지 않고 같은 인스턴스를 돌려준다 | 갈래가 없으면 빌드되지 않는다. 옮겨야 할 종류가 그대로 돌려주면 용지를 줄이거나 방향을 바꾼 뒤 그 element 가 페이지 밖에 남아 보이지도 선택되지도 않는다. 이동량 0 에서 새 인스턴스를 만들면 되돌림 지점 산출(인스턴스 동일성 대조)이 바뀌지 않은 element 를 변경으로 본다 | 컴파일 (갈래) · 단위 테스트 `app/src/test/java/com/starpiece/docunote/domain/document/model/PageElementTranslatedIntoPageTest.kt:PageElementTranslatedIntoPageTest` | [domain-model Spec §5.2 I-P6](../Specs/domain-model/docunote-domain-model-spec.md) · [editor Spec §30.5](../Specs/editor/docunote-editor-spec.md) |
| A17 | 잉크 경계 — `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:inkBoundsEmu` (선례 `app/src/main/java/com/starpiece/docunote/domain/document/model/ShapeElement.kt:inkOutsetEmu` · `app/src/main/java/com/starpiece/docunote/domain/document/model/ImageElement.kt:inkOutsetEmu`) | 종류 갈래를 더한다. 선을 그리는 종류는 표시 rect(A2)를 선 잉크 돌출량만큼 넓힌다 — 돌출량 산식은 `LineInkExtent` 가 소유하므로 새로 쓰지 않고, 종류별 인자(모서리 비율 · 열린 경로 여부 · 레거시 배율)만 넘기는 `inkOutsetEmu` 를 둔다. 선이 없는 종류는 표시 rect 그대로, 점 열을 곡선으로 이어 잉크 폭으로 그리는 종류(선례 손글씨)는 렌더 곡선 · 끝 캡 · 반폭이 넘지 않는 상한을 element 만으로 산출한다(`strokeInkBoundsEmu` — 렌더 곡선 매개변수는 `StrokeCurveGeometry` 를 공유) — 올가미 판정 전처리와 묶음 이동 벽이 이 경계를 쓴다 | 갈래가 없으면 빌드되지 않는다. 선을 그리는 종류가 표시 rect 를 그대로 돌려주면 벽에 닿은 그 종류의 선 바깥 절반이 페이지 경계에서 잘린다 | 컴파일 (갈래) · 단위 테스트 `app/src/test/java/com/starpiece/docunote/domain/document/model/PageElementInkBoundsTest.kt:PageElementInkBoundsTest` | [domain-model Spec §3.9 · §5.2 I-P6](../Specs/domain-model/docunote-domain-model-spec.md) · [shape Spec §2.8](../Specs/shape/docunote-shape-spec.md) |
| A18 | 평행 이동 — `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:translatedBy` (선례 `app/src/main/java/com/starpiece/docunote/domain/document/model/StrokeElement.kt:translated`) | 종류 갈래를 더한다 — 자기 위치 값만 옮긴 사본. 원본 키 · LOD 를 가진 종류는 원본을 바꾸지 않고 위치 값(획은 `bounds` — 점은 그 좌상단 기준 상대 좌표)만 옮긴다 | 갈래가 없으면 빌드되지 않는다 | 컴파일 | [domain-model Spec §3.9](../Specs/domain-model/docunote-domain-model-spec.md) · [editor Spec §38](../Specs/editor/docunote-editor-spec.md) |
| A19 | 올가미 접촉 판정 — `app/src/main/java/com/starpiece/docunote/domain/layout/engine/LassoHitTest.kt:touches` | 보이는 형상(잉크 · 윤곽 · 회전 사각형)이 올가미 다각형에 일부라도 걸치는지 정하는 갈래를 더한다 | 갈래가 없으면 빌드되지 않는다 | 컴파일 · 단위 테스트 `app/src/test/java/com/starpiece/docunote/domain/layout/engine/LassoHitTestTest.kt:LassoHitTestTest` | [layout-engine Spec §11.4](../Specs/layout-engine/docunote-layout-engine-spec.md) |
| A20 | 올가미 종류 필터 칸 — `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:kindOf` | 새 종류가 속할 필터 칸을 정한다. 새 칸이 필요하면 `LassoKind` 항목과 DRAW 탭 필터 칸을 함께 더한다 | 갈래가 없으면 빌드되지 않는다 | 컴파일 | [editor Spec §38](../Specs/editor/docunote-editor-spec.md) |
| A21 | 결과 선택 갈림 — `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:select` | 올가미 · 붙여넣기 결과가 이 종류 하나일 때 단일 선택으로 갈지(조작 controller 반환) 묶음으로 둘지(`null`) 정한다 — A13 의 결정과 같다 | 갈래가 없으면 빌드되지 않는다 | 컴파일 | [editor Spec §38](../Specs/editor/docunote-editor-spec.md) |
| A22 | element 클립 사본 — `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipboardController.kt:cloned` | 붙여넣기 사본(새 id · 원본 키 고정 — 원본을 element 밖에 두는 종류)을 만드는 갈래를 더한다 | 갈래가 없으면 빌드되지 않는다 | 컴파일 | [editor Spec §38](../Specs/editor/docunote-editor-spec.md) · [ADR-0301](../Decisions/ADR-0301-element클립보드는앱안문서간이고시스템클립보드표지로최신클립을가른다.md) |
| A23 | 묶음 이동 미리보기 본체 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/LassoSelectionLayer.kt:drawBundleBodies` | 이동 중 잡은 element 본체를 그 종류의 sub-renderer 로 그리는 갈래를 더한다(A8 의 렌더러를 쓴다 — 변위는 층의 레이어 이동이 맡는다) | 갈래가 없으면 빌드되지 않는다 | 컴파일 | [editor Spec §38](../Specs/editor/docunote-editor-spec.md) · [ui-assembly Spec §14.2](../Specs/ui-assembly/docunote-ui-assembly-spec.md) |
| A24 | 멈춘 묶음의 페이지 밖 몫 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/LassoSelectionLayer.kt:drawOffPageStrokeBodies` | 새 종류가 페이지 밖에 걸칠 수 있으면(선례 손글씨) 잉크 경계가 기준 페이지 밖일 때 그 종류의 sub-renderer 로 그리는 갈래를, 걸칠 수 없으면(선례 도형 · 이미지 — 배치 규칙으로 페이지 안) 그리지 않는 갈래를 더한다 — 페이지 안 몫은 문서 렌더가 그린다 | 갈래가 없으면 빌드되지 않는다. 페이지 밖에 걸칠 수 있는 종류를 그리지 않는 갈래에 두면 고른 그 종류의 페이지 밖 몫이 보이지 않는다 | 컴파일 (갈래) · 단위 테스트 `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/layers/LassoSelectionLayerTest.kt:LassoSelectionLayerTest` | [editor Spec §38.7](../Specs/editor/docunote-editor-spec.md) · [renderer Spec §23.4](../Specs/renderer/docunote-renderer-spec.md) |

### 4.1 wire 전방 호환 결정 [계약]

reader 는 파일의 wire 버전 Major 로 판(2.x · 3.0)을 고르고 같은 Major 의 다른 minor 를 통과시키며, 모르는 종류 이름을 만나면 문서 전체의 역직렬화를 실패시킨다. 따라서 새 종류를 더하는 변경은 다음 둘 가운데 하나를 명시적으로 택한다.

| 선택지 | 귀결 |
|---|---|
| ⓐ 모르는 종류의 처리(fallback)를 정의한다 | [dnote Spec](../Specs/dnote/dnote-format-spec.md) §8.4 의 확장 정책을 규정하고 reader 에 구현한다. fallback 은 그것을 가진 reader 부터 적용된다 — 이미 배포된 reader 는 새 종류를 담은 문서를 여전히 거부한다 |
| ⓑ 구 앱의 거부를 수용한다 | minor 를 올리고, 같은 Major 의 구 앱이 새 종류를 **담은** 문서를 "손상 또는 미지원 요소" 로 거부하는 것을 받아들인다. 새 종류가 없는 문서는 구 앱에서도 열린다 |

Major 를 올리는 것은 새 종류 추가의 선택지가 아니다 — Major 는 형식 세대 교체(새 reader 가 필요한 구조 변경 — [dnote Spec](../Specs/dnote/dnote-format-spec.md) §8.3)이며, 구 앱이 새 종류가 없는 문서까지 전부 거부하게 된다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/document/version/DnoteFormatVersion.kt:CURRENT` · `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/DnoteDocumentSerializer.kt:openCommon` · `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/v3/OverlayWireV3Serializer.kt:deserialize`. 계약 정본: [dnote Spec §8.2 ~ §8.4](../Specs/dnote/dnote-format-spec.md).

## 5. 프로필 B — 선택·변형 가능한 종류 [계약]

B4 ~ B20 · B22 는 대부분 도형 · 이미지를 나란히 나열하는 코드(쌍 열거 — `a ?: b`, `a || b`, 같은 호출 두 번)다. 종류 분기가 아니라서 컴파일도 테스트도 새 종류의 누락을 잡지 못한다.

| ID | 지점 (앵커) | 할 일 · 결정 | 빠뜨리면 (증상) | 검출 | 계약 정본 |
|---|---|---|---|---|---|
| B1 | 조작 ViewModel · controller · rebuilder — 선례 `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:ShapeViewModel` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ShapeElementRebuilder.kt:ShapeElementRebuilder` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:ElementTransformController` | 새 종류의 ViewModel 을 만들고, 공통 조작 controller 를 새 종류 타입으로 생성하며, 변형 결과로 element 를 다시 만드는 rebuilder 를 구현한다 — rebuilder 의 고유 축(`baseAxisDegrees` — 회전 스냅이 목표에 붙일 화면상 방향의 기준, 회전이 곧 화면상 기울기인 종류는 0)도 이때 정한다(인터페이스 메서드라 빠뜨리면 빌드되지 않는다) | 새 종류를 선택 · 변형할 수단이 없다 | 산출물 | [shape Spec §4](../Specs/shape/docunote-shape-spec.md) · [image Spec §4](../Specs/image/docunote-image-spec.md) |
| B2 | ViewModel 등록과 획득 — `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt:viewModelModule` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorSessionParts.kt:rememberEditorSessionParts` · `:EditorSessionParts` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasBindings.kt:EditorCanvasSession` (부수 검출 가드 `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorInsetSingleCountGuardTest.kt:EditorInsetSingleCountGuardTest` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/PageNavigationGuardHarness.kt:PageNavigationGuardHarness`) | DI 에 ViewModel 정의를 등록하고, 편집 세션 부품 조립(`rememberEditorSessionParts`)이 기존 두 ViewModel 과 같은 방식으로 얻어 세션 부품에 싣는다. 편집 캔버스가 쓰면 캔버스 세션 묶음(`EditorCanvasSession`)에 필드를 더한다 — 묶음 필드에는 기본값이 없어 편집 화면 · 테스트 픽스처의 생성 자리가 컴파일로 드러난다 | Editor 진입 시 DI 정의 부재로 편집 화면이 열리지 않는다 | 단위 테스트 (부수 — 실 DI 모듈 위에 실 Editor 화면 호스트를 조립하는 화면 가드가 ViewModel 획득까지 실행해, 정의 부재 예외로 실패한다. 그 가드들이 조립을 우회하게 바뀌면 런타임으로 돌아간다) | [foundation Spec §4.1](../Specs/foundation/docunote-foundation-spec.md) · [ui-assembly Spec §10](../Specs/ui-assembly/docunote-ui-assembly-spec.md) |
| B3 | 조작 묶음 조립 — `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:ElementControllerSet` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorSessionParts.kt:rememberEditorSessionParts` | 조작 묶음의 생성자에 새 controller 와 선택 · 해제 콜백 인자를 더하고, 편집 세션 부품 조립에서 넘긴다 | controller 인자에 기본값이 없으면 빌드되지 않는다(조작 묶음을 직접 생성하는 기존 테스트 fixture 도 함께 고친다). 선택 · 해제 콜백은 기존 인자처럼 기본값을 두면 빠뜨려도 빌드되고, ViewModel 이 덧씌운 선택 · 해제 부가 동작(도형의 스타일 백업 · 복원 같은)이 호출되지 않는다 | 컴파일* | [ui-assembly Spec §10](../Specs/ui-assembly/docunote-ui-assembly-spec.md) |
| B4 | 교차 종류 선택 해제 — `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:resolve` (각 갈래의 선택 진입 action) | 기존 종류의 갈래마다 새 종류의 해제를 더하고, 새 종류 갈래의 선택 진입 action 은 기존 종류를 모두 해제한 뒤 선택한다. 갈래가 있는지는 A13 이 컴파일로 강제하지만, 그 안의 해제 호출은 강제되지 않는다 | 새 종류를 선택한 채 도형(또는 이미지)을 tap 하면 새 종류의 선택이 풀리지 않아 **두 element 가 동시에 선택**된다 — 핸들 두 벌이 함께 그려지고, 핸들 grab 의 우선순위가 마지막 선택과 무관해진다. 새 갈래 쪽 해제를 빠뜨리면 방향만 바뀐다 | 침묵 | — |
| B5 | 전체 해제 — `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:deselectAll` | 새 종류의 해제를 더한다 | 전체 해제를 부르는 경로 — 텍스트 선택 성립, 텍스트 입력이 아닌 모드 진입, long-press 의 보조 해제, 선택 해제 액션(페이지 밖 tap · element 선택 중 페이지 안 텍스트 tap) — 에서 새 종류의 선택만 남는다 | 침묵 | [ui-assembly Spec §12.4](../Specs/ui-assembly/docunote-ui-assembly-spec.md) |
| B6 | 핸들 grab — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:resolveHit` (안의 `resolveSelfHandle` 호출 — 도형 · 이미지 한 번씩) | 새 종류의 controller 로 한 번 더 호출한다 | 선택한 새 종류의 크기 · 회전 핸들을 잡아도 핸들로 판정되지 않고 본체 · 첫 선택 경로로 떨어져 **크기 조절 · 회전이 되지 않는다** | 침묵 | [gesture Spec §5.3](../Specs/gesture/docunote-gesture-spec.md) |
| B7 | 선택 본체 재-grab — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:resolveHit` (안의 `resolveSelfBody` 호출 — 도형 · 이미지 한 번씩) | 새 종류의 controller 로 한 번 더 호출한다 | 선택된 새 종류가 owner 페이지 밖으로 돌출한 부분을 다시 잡으면 페이지 기준 경로로만 판정되어 빗나간다 | 침묵 | [gesture Spec §5.3](../Specs/gesture/docunote-gesture-spec.md) |
| B8 | 선택 존재 판정 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:hasSelection` | 새 종류의 선택을 OR 항으로 더한다 | 새 종류를 선택한 채 텍스트를 tap 하면 "element 선택 중 텍스트 hit"(`TextWithElementSelected`)가 아닌 일반 텍스트 hit 로 판정되어, element 선택이 풀리지 않은 채 caret 이 놓인다 — 선택 핸들과 caret 이 함께 보인다 | 침묵 | [gesture Spec §5.3](../Specs/gesture/docunote-gesture-spec.md) |
| B9 | grab controller 매핑 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:resolveGrabController` | 선택 id 대조 갈래에 새 종류를 더한다 | B6 을 채워도 핸들 grab 에서 controller 를 찾지 못해 조작이 무반응이다 | 침묵 | [gesture Spec §7.1](../Specs/gesture/docunote-gesture-spec.md) |
| B10 | 조작 상태 수집 · owner 원점 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `:shapeOwnerPageOriginContentPx` · `:imageOwnerPageOriginContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasBindings.kt:EditorCanvasSession`(ViewModel) · `:EditorCanvasCollaborators`(renderer), 그리고 Editor 화면이 세션 묶음을 만드는 자리 | 새 ViewModel · renderer 를 세션 · 협력자 묶음 필드로 캔버스에 넘기고, 조작 mode · 선택 element · 조작 중 owner · owner 원점을 모은다. 선택 element 는 State 로만 수집하고 본문은 그 State 의 파생 상태(선택 id)만 읽는다 — 원값을 본문에서 읽으면 drag 프레임마다 캔버스 전체가 다시 구성된다([ui-assembly Spec UI-INV9](../Specs/ui-assembly/docunote-ui-assembly-spec.md)). 묶음 필드에는 기본값이 없어 묶음을 만드는 자리(편집 화면 · 테스트 픽스처)는 컴파일로 드러나지만, 캔버스 본문의 수집 · owner 원점 산출은 빠뜨려도 빌드된다 | B11 · B12 의 입력이 만들어지지 않는다 — 두 행 증상의 전제다 | 침묵 | [ui-assembly Spec §14.3](../Specs/ui-assembly/docunote-ui-assembly-spec.md) |
| B11 | 조작 중 합성 제외 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:skipElementIds` | 조작 중인 새 종류의 id 를 더한다 | 조작 중에도 본문 합성이 원본을 계속 그려, 레이어 미리보기와 함께 **이중 렌더**(원래 자리의 잔상)가 된다 | 침묵 | [ui-assembly Spec §14.3](../Specs/ui-assembly/docunote-ui-assembly-spec.md) |
| B12 | 선택 · 조작 레이어 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorContentLayers.kt:EditorContentLayers` + 새 레이어 (선례 `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ShapeLayer.kt:ShapeLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImageLayer.kt:ImageLayer`) | 선택 테두리 · 핸들(선택 중 상시)과 조작 중 본체를 그리는 레이어를 만들어 캔버스의 콘텐츠 레이어 단위에 합성한다(캔버스 본문이 수집한 값을 그 단위의 인자로 넘긴다). 레이어는 선택 element 를 provider(`() -> 새 Element?`)로 받아 Canvas draw 블록에서 읽는다(선례 레이어와 같은 형태 — UI-INV9) | 선택해도 **선택 테두리 · 핸들이 그려지지 않고**, drag 동안 미리보기가 없어 element 가 제자리에 멈춰 있다가 놓는 순간 새 위치로 **점프**한다 | 침묵 | [ui-assembly Spec §14.2 · §14.3](../Specs/ui-assembly/docunote-ui-assembly-spec.md) |
| B13 | 메뉴 anchor 기하 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:SelectedElementContextMenuHost` (도형 · 이미지 선택 State 파라미터 쌍과, 안의 `geo` — 선택 element 의 기하를 고르는 `?:` 사슬) | 새 종류의 선택 State 를 host 파라미터로 넘기고 사슬에 더한다. host 파라미터에 기본값이 없으면 호출부를 고치지 않을 때 빌드되지 않는다 | long-press 해도 anchor 기하가 없어 element 메뉴가 **뜨지 않는다** | 침묵 | [ui-assembly Spec §14.4](../Specs/ui-assembly/docunote-ui-assembly-spec.md) |
| B14 | 조작 중 단축키 차단 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:anyElementTransformActive` | 새 종류의 조작 중 여부를 OR 항으로 더한다 | 새 종류를 drag 하는 동안 되돌리기 등의 단축키가 차단되지 않고 dispatch 되어 문서가 교체되고, 놓을 때 낡은 조작 중 상태가 커밋될 수 있다 | 침묵 | — |
| B15 | 메뉴 신호 병합 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:activeContextMenuRequest` | 새 종류의 메뉴 신호를 `?:` 항으로 더한다 | element 메뉴가 뜨지 않고, back 으로 메뉴 닫기와 텍스트 메뉴와의 표출 배제도 빠진다 | 침묵 | [ui-assembly Spec §14.4](../Specs/ui-assembly/docunote-ui-assembly-spec.md) |
| B16 | 삭제 라우팅 · 메뉴 항목 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onSelectedElementDelete` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedElementDeleteRouter.kt:SelectedElementDeleteTarget` · `:resolveSelectedElementDeleteTarget` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedElementMenuAction.kt:selectedElementMenuActionsFor` | 삭제 대상 enum 에 새 항목을, 판정 함수와 명령 허브의 삭제 메서드에 새 종류의 메뉴 신호 인자를, 메뉴 항목 목록에 새 종류의 항목을 더한다 | 메뉴의 삭제가 무반응(대상 없음으로 라우팅)이고 항목 목록도 삭제 하나뿐이다 | 침묵 (enum 항목을 더한 뒤에는 그 enum 을 분기하는 `when` 두 곳만 컴파일로 강제된다 — 판정 함수 인자는 수동) | [ui-assembly Spec §12.2 · §12.3](../Specs/ui-assembly/docunote-ui-assembly-spec.md) |
| B17 | 순서 조정 활성 병합 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:selectedEnabledReorders` | 새 ViewModel 의 활성 집합을 `?:` 항으로 더한다 | INSERT 탭의 "순서" 섹션이 나타나지 않고, 메뉴의 순서 네 항목이 비활성이다 | 침묵 | [editor Spec §28.2 · §28.3](../Specs/editor/docunote-editor-spec.md) |
| B18 | 자르기 · 순서 · 닫기 허브 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onSelectedElementCrop` · `:onSelectedElementReorder` · `:onSelectedElementMenuReorder` · `:onSelectedElementDismiss` | 새 ViewModel 의 호출과 새 종류의 메뉴 신호 소거를 더한다 | 순서 조정이 새 종류에 아무 일도 하지 않고, 메뉴 항목을 실행한 뒤 새 종류의 메뉴 신호가 지워지지 않아 메뉴가 닫히지 않는다 | 침묵 | [ui-assembly Spec §12.2](../Specs/ui-assembly/docunote-ui-assembly-spec.md) · [editor Spec §28.3](../Specs/editor/docunote-editor-spec.md) |
| B19 | 선택 성립 시 텍스트 선택 소거 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SelectionLifecyclePolicy.kt:SelectionLifecycleEffects` · `:onElementSelection` (도형 · 이미지 두 선택 id 를 인자 · key 로 삼는 효과와 그 처분 메서드) | 새 종류의 선택 id 를 효과 열의 인자 · key 와 처분 메서드의 조건에 더하고, Editor 화면의 효과 열 호출에서 넘긴다 | 새 종류를 선택해도 이전 텍스트 선택과 텍스트 메뉴가 남는다 | 침묵 | [ui-assembly Spec §12.4](../Specs/ui-assembly/docunote-ui-assembly-spec.md) |
| B20 | IME 세션 비활성 관측 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:ImeSessionEffects` · `:onElementSelection` (Editor 화면이 효과 열에 넘기는 `elementSelected` 인자) | Editor 화면의 효과 열 호출 인자 `elementSelected` 에 새 종류의 선택을 OR 항으로 더한다(조작 중 여부는 B14 의 항이 공급한다) | 새 종류를 선택하고 놓은 뒤에도 IME 세션이 활성으로 남아 키보드가 유지되고 하드웨어 키 입력이 텍스트로 들어간다 | 침묵 | [editor Spec §18.8](../Specs/editor/docunote-editor-spec.md) |
| B21 | hit 탭 점 역변환 — `app/src/main/java/com/starpiece/docunote/domain/layout/engine/OverlayHitTest.kt:hitTestOverlay` — **조건: 변환(이동 · 회전 · 스케일)을 가진 종류** | 변환을 가진 종류는 탭 점을 그 변환의 역으로 되돌리는 갈래, 없는 종류는 점을 그대로 쓰는 갈래를 둔다. 첫 선택 후보가 아닌 종류(A13 에서 `null`)는 이 갈래가 실행되지 않으므로 점을 그대로 쓰는 한 줄이면 된다 | 갈래가 없으면 빌드되지 않는다. 변환을 가진 종류가 점을 그대로 쓰면 첫 선택이 변환 전 `bounds` 로 판정되어, 이동 · 회전 뒤 보이는 자리를 tap 하면 잡히지 않고 원래 자리(빈 곳처럼 보이는 곳)를 tap 하면 잡힌다 | 컴파일(갈래만) | [layout-engine Spec §11.2](../Specs/layout-engine/docunote-layout-engine-spec.md) |
| B22 | 단일 선택 잘라내기 · 복사 · 삭제 대상 — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/ElementEditActions.kt:ElementEditActions` (안의 단일 선택 읽기 — 도형 · 이미지 선택 id 를 차례로 본다) | 새 종류의 선택 id 를 읽는 갈래와 그 삭제 경로의 메뉴 신호 값을 더한다(삭제 실행은 B16 의 삭제 라우팅을 거친다) | 새 종류를 선택한 채 Ctrl+C · Ctrl+X · Delete 를 누르거나 메뉴 잘라내기 · 복사를 고르면 선택이 없는 것으로 처분되어 아무 일도 없다 | 침묵 | [editor Spec §38.6](../Specs/editor/docunote-editor-spec.md) |

## 6. 프로필 C — 능력 조건부 [계약]

| ID | 지점 (앵커) | 할 일 · 결정 | 빠뜨리면 (증상) | 검출 | 계약 정본 |
|---|---|---|---|---|---|
| C1 | 미디어 항목 수집(저장) — 3.0 writer `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/v3/DnoteV3Writer.kt:collectImages` — **조건: 미디어 바이트를 참조하는 종류** | 미디어를 참조하는 종류는 참조 키(원본 키 이름)마다 처음 만난 element 를 모으는 갈래를 쓰고(writer 가 그 원본 출처로 media · LOD 항목을 쓴다), 참조하지 않는 종류는 기존 빈 갈래에 합류한다 | 갈래가 없으면 빌드되지 않는다. 미디어를 참조하는 종류가 빈 갈래에 합류하면 저장 시 바이트가 컨테이너에 쓰이지 않는다 — 같은 세션에서는 메모리의 원본으로 보이지만, 그 파일을 다시 읽으면(앱 재시작 · 내보낸 파일 · 다른 기기) 로드 시 참조 검사(C2)가 문서를 손상으로 거부한다 | 컴파일(갈래만) | [storage Spec §8.2](../Specs/storage/docunote-storage-spec.md) |
| C2 | 원본 키 · LOD 필드와 로드 — 새 자식 파일 (선례 `app/src/main/java/com/starpiece/docunote/domain/document/model/ImageElement.kt:ImageElement`) · overlay 직렬화기 읽기(A5) · 페이지 단위 원본 확보 `app/src/main/java/com/starpiece/docunote/presentation/rendering/BodyResolution.kt:pageScopedBodies` · 편집 화면 원본 비트맵 보존 범위 `app/src/main/java/com/starpiece/docunote/presentation/rendering/OriginalBitmapRetention.kt:originalBitmapRetentionKeys` — **조건: 원본(미디어 바이트 · 큰 점 목록)을 element 밖에 두는 종류** | 원본 키(`body`)와 LOD(`lod`) 필드를 기본값 없이 선언한다. 읽기 갈래(A5)가 원본 키 이름을 읽기 지역 키 표로 키로 바꾸고 LOD 를 단다(원본은 세션이 필요할 때 읽는다 — 참조 검사 포함). 페이지 단위 원본 확보의 종류 `when` 에 원본 키를 `require` 하는 갈래를 더한다. 편집 화면 원본 비트맵 보존 범위의 종류 `when` 에는 그 원본을 화면이 그리기 밖에서 비트맵으로 디코드하는 종류(선례 이미지)면 원본 키를 보존 집합에 넣는 갈래를, 아니면(선례 획 · 도형) 기존 `Unit` 갈래에 합류한다 | 원본 키 · LOD 에 기본값을 두면 생성 지점이 빠뜨려도 빌드된다(소스 게이트 `ElementBodyFieldSourceGateTest` 가 획 · 이미지만 본다). 원본 확보 갈래는 빠뜨리면 빌드되지 않는다 — 원본만 그리는 PDF · 썸네일이 그 원본을 미리 확보하지 못하면 렌더 도중 실패한다. 보존 범위 갈래도 빠뜨리면 빌드되지 않는다 — 비트맵을 디코드하는 종류가 `Unit` 갈래에 합류하면 보이는 그 element 의 비트맵이 LRU 에서 밀려 디코드 → 다시 그리기가 반복될 수 있다 | 컴파일(원본 확보 · 보존 범위) · 침묵 (필드 선언) | [domain-model Spec §12](../Specs/domain-model/docunote-domain-model-spec.md) · [storage Spec §8.3](../Specs/storage/docunote-storage-spec.md) · [renderer Spec §26](../Specs/renderer/docunote-renderer-spec.md) |
| C5 | 원본 키 집합 · 세션 색인 · 페이지 본문 항목 — 문서의 원본 키 집합 `app/src/main/java/com/starpiece/docunote/domain/document/body/DocumentBodyKeys.kt:bodyKeys` · 세션 항목 색인 `app/src/main/java/com/starpiece/docunote/data/document/session/ContainerSession.kt:ContainerIndex` · 3.0 writer 의 페이지 본문 항목 `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/v3/DnoteV3Writer.kt:write` — **조건: 원본을 element 밖에 두는 종류** | 원본 키 집합에 새 종류의 원본 키를 넣는다(열기의 키 등록 · 편집 화면 진입 검증 · 원본 상주 계획(페이지 하나 몫 `Page.bodyKeys`) · 끌어올림 · Import 선검증이 이 집합을 쓴다 — 분기는 `Page.bodyKeys` 한 곳). 원본이 어느 항목에 있는지 세션 색인에 더한다 — 획처럼 페이지 레코드 항목에 두면 그 항목, 이미지처럼 항목 하나씩이면 그 이름. writer 의 페이지 본문 항목 분기에서 새 종류를 그 항목에 넣을지 정한다(넣으면 레코드 부호 — [dnote Spec §17](../Specs/dnote/dnote-format-spec.md), 아니면 C1 처럼 자기 항목) | 세 분기 모두 포괄 갈래가 없어 빌드되지 않는다. 원본 키 집합에서 빠지면 열기가 그 키를 컨테이너 출처로 등록하지 않아 원본을 찾지 못하고(편집 화면 진입 실패), 색인에서 빠지면 세션이 그 원본의 항목을 모른다 | 컴파일(갈래만) | [storage Spec §13](../Specs/storage/docunote-storage-spec.md) · [dnote Spec §16](../Specs/dnote/dnote-format-spec.md) |
| C6 | element 클립의 원본 수집 — `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipboardController.kt:copy` (작업 스레드의 종류 `when`) — **조건: 원본을 element 밖에 두는 종류** | 복사 때 그 종류의 원본을 원본 키로 꺼내 클립에 담는 갈래를 쓰고, 원본이 없는 종류는 빈 갈래에 합류한다 | 갈래가 없으면 빌드되지 않는다. 원본을 element 밖에 두는 종류가 빈 갈래에 합류하면 다른 문서에 붙인 사본의 원본 키가 그 문서 세션에 없어 그리기 · 저장에서 원본을 찾지 못한다 | 컴파일(갈래만) | [editor Spec §38](../Specs/editor/docunote-editor-spec.md) · [ADR-0301](../Decisions/ADR-0301-element클립보드는앱안문서간이고시스템클립보드표지로최신클립을가른다.md) |
| C3 | 지우개 대상 — `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:eraseStrokeElementsAt` — **조건: 지우개로 지워져야 하는 종류** | 지우개의 후보 수집(현재 손글씨만 거른다)에 새 종류를 넣고 교차 판정을 정한다 | 새 종류가 지우개로 지워지지 않는다 — 지워져야 하는지는 제품 정책의 결정이다 | 침묵 (정책) | [handwriting Spec §4.5](../Specs/handwriting/docunote-handwriting-spec.md) |
| C4 | 새 생성 경로 — `app/src/main/java/com/starpiece/docunote/presentation/input/InputMode.kt:displayName` (입력 모드 항목을 더하면 이 분기가 컴파일로 강제된다) · `app/src/main/java/com/starpiece/docunote/presentation/gesture/DefaultGestureEngine.kt:fromIdle` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:EditorInputLayer` (진입 라우팅의 경로 실행) · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/InsertTab.kt:InsertTab` — **조건: 새 도구 · 제스처로 만드는 종류** | 입력 모드 항목, 엔진의 대기 상태 진입 갈래, 입력 레이어 진입 라우팅의 경로 실행, 툴바의 도구 진입을 더한다 | 새 종류를 만들 수단이 없다. 입력 모드 항목만 더하고 라우팅을 빠뜨리면 그 모드에서도 입력이 기존 경로(손글씨 · 텍스트 · element)로 처리된다 | 산출물 (라우팅은 침묵) | [gesture Spec §11.1](../Specs/gesture/docunote-gesture-spec.md) |

## 7. 문서 지점 [위임]

새 종류를 더하면 element 종류를 열거한 문서 서술도 과소가 된다. 갱신 후보는 아래 두 정규식이 정한다 — 목록보다 정규식이 권위다.

- **K3 — 세 종류 동시 언급**: 한 줄에 손글씨 · 도형 · 이미지를 모두 언급한 줄. 모든 새 종류의 갱신 후보다.
- **K2 — 도형 · 이미지 쌍 열거**: 도형과 이미지를 나란히 적은 줄. 프로필 B 새 종류의 갱신 후보다.

코드 저장소의 `docs/` 를 기준으로 실행한다 — pathspec 이 `docs/` 기준이라 저장소 루트에서 `-C` 없이 실행하면 적중이 0 이 된다. ADR 원장(결정 기록이라 갱신 대상이 아니다)과 이 문서 자신은 제외한다.

```bash
# K3
git -C <저장소 루트>/docs -c core.quotePath=false grep -nE \
  -e '(StrokeElement|Stroke|스트로크|손글씨)' --and \
  -e '(ShapeElement|Shape|도형)' --and \
  -e '(ImageElement|Image|이미지)' \
  -- '*.md' ':!Archives/*' ':!Decisions/*' ':!Decisions.md' \
     ':!Specs/spec-template.md' ':!Guidelines/element종류추가가이드.md'

# K2
git -C <저장소 루트>/docs -c core.quotePath=false grep -nE '도형 ?[·/,] ?이미지|Shape ?[/·] ?Image|shape ?[/·] ?image' \
  -- '*.md' ':!Archives/*' ':!Decisions/*' ':!Decisions.md' \
     ':!Specs/spec-template.md' ':!Guidelines/element종류추가가이드.md'
```

두 식 가운데 하나 이상이 적중하는 현행 문서:

- [문서 진입점](../README.md) · [Overview](../Overview.md) · [QA 인덱스](../QA.md)
- [dnote Spec](../Specs/dnote/dnote-format-spec.md) · [domain-model Spec](../Specs/domain-model/docunote-domain-model-spec.md) · [editor Spec](../Specs/editor/docunote-editor-spec.md) · [export Spec](../Specs/export/docunote-export-spec.md) · [foundation Spec](../Specs/foundation/docunote-foundation-spec.md) · [gesture Spec](../Specs/gesture/docunote-gesture-spec.md) · [handwriting Spec](../Specs/handwriting/docunote-handwriting-spec.md)
- [image Spec](../Specs/image/docunote-image-spec.md) · [layout-engine Spec](../Specs/layout-engine/docunote-layout-engine-spec.md) · [renderer Spec](../Specs/renderer/docunote-renderer-spec.md) · [shape Spec](../Specs/shape/docunote-shape-spec.md) · [ui-assembly Spec](../Specs/ui-assembly/docunote-ui-assembly-spec.md)

같은 두 정규식을 비공개 설정 저장소의 규정 문서(`.claude/product.md` · `.claude/tech-stack.md` · `.claude/structure.md`)와 코드 KDoc(`app/src/`)에도 적용해 갱신 후보를 찾는다.

## 8. 관련 문서 [위임]

**계약 정본 Spec** — 행의 "계약 정본" 열이 가리키는 문서: [domain-model](../Specs/domain-model/docunote-domain-model-spec.md) · [dnote](../Specs/dnote/dnote-format-spec.md) · [renderer](../Specs/renderer/docunote-renderer-spec.md) · [foundation](../Specs/foundation/docunote-foundation-spec.md) · [export](../Specs/export/docunote-export-spec.md) · [library](../Specs/library/docunote-library-spec.md) · [editor](../Specs/editor/docunote-editor-spec.md) · [ui-assembly](../Specs/ui-assembly/docunote-ui-assembly-spec.md) · [gesture](../Specs/gesture/docunote-gesture-spec.md) · [shape](../Specs/shape/docunote-shape-spec.md) · [image](../Specs/image/docunote-image-spec.md) · [layout-engine](../Specs/layout-engine/docunote-layout-engine-spec.md) · [storage](../Specs/storage/docunote-storage-spec.md) · [handwriting](../Specs/handwriting/docunote-handwriting-spec.md)

**관련 ADR**

| ADR | 이 문서와의 관계 |
|---|---|
| [ADR-0010](../Decisions/ADR-0010-element좌표owner페이지로컬EMU.md) | 새 종류의 좌표 공간 — `bounds` 는 owner 페이지의 page-local 절대 EMU(A1) |
| [ADR-0012](../Decisions/ADR-0012-명령dispatchSSoT.md) | 편집 명령이 종류 중립이라 새 명령이 필요 없고 우회 경로를 만들지 않는다(§2) |
| [ADR-0132](../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | 겹침 층 모델 — 새 종류의 층 배정(A3)과 생산자의 층 값(A4). 새 층 신설은 이 결정의 개정 사안이다 |
| [ADR-0133](../Decisions/ADR-0133-첫선택hit의합성역순과선택가능후보한정.md) | 첫 선택 후보 판정의 컴파일 강제(A13) — 선택 이후의 조작 경로(B4 ~ B20)는 이 결정이 다루지 않으며 이 문서가 보완한다 |
| [ADR-0139](../Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유.md) | 표시 rect(A2)와 되돌림 강조 형상(A12)의 종류별 분기 |
| [ADR-0157](../Decisions/ADR-0157-PageElement종류분기의포괄갈래금지와종류집합트립와이어.md) | 종류 분기에 포괄 갈래를 두지 않는 규약과 종류 집합 트립와이어(A15) — 검출 열의 "컴파일" · "컴파일(갈래만)" 과 §2 진행 순서의 근거 |
| [ADR-0158](../Decisions/ADR-0158-element종류추가절차지식의가이드소유와유지트리거.md) | 이 문서가 절차 지식을 소유하는 이유와 유지 트리거 |
| [ADR-0163](../Decisions/ADR-0163-용지변경시도형이미지페이지안밀어넣기와손글씨로드무보정.md) | 용지 변경의 페이지 안 밀어 넣기(A16) — 도형·이미지는 옮기고 손글씨는 옮기지 않는 종류별 처분 |
| [ADR-0168](../Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) | 잉크 경계(A17) — 배치 판정 입력을 표시 rect 에서 선 잉크 돌출량을 더한 경계로 둔 결정 |
| [ADR-0299](../Decisions/ADR-0299-올가미는보이는잉크에일부라도걸친element를고르고종류필터는후보술어로만작동한다.md) | 올가미 접촉 판정 · 종류 필터 칸(A19 · A20) |
| [ADR-0300](../Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) | 잉크 경계의 손글씨 갈래(A17) · 평행 이동(A18) · 묶음 이동 미리보기(A23) |
| [ADR-0301](../Decisions/ADR-0301-element클립보드는앱안문서간이고시스템클립보드표지로최신클립을가른다.md) | element 클립 사본 · 원본 수집(A22 · C6) |
| [ADR-0306](../Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md) | 잉크 경계의 손글씨 갈래(A17) — 렌더 곡선 · 끝 캡 상한을 element 만으로 |
| [ADR-0307](../Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md) | 멈춘 묶음의 페이지 밖 몫(A24) · 이동 중 본체 무clip(A23) |

## 9. 유지 [위임]

- **갱신 트리거** — [문서 진입점](../README.md) §2 문서 갱신 트리거 표의 "`PageElement` 종류 분기(…) 또는 도형·이미지 쌍 열거(…) 신설·제거" 행이 이 문서를 가리킨다. 그런 코드를 더하거나 없애는 변경은 이 문서의 해당 행을 더하거나 고치거나 결번한다.
- **검출 열** — 한 지점의 검출 기제가 바뀌면(쌍 열거를 포괄 갈래 없는 종류 분기로 바꾸는 등) 그 행의 검출 열을 고친다.
- **앵커** — 이 문서는 `§0 표기 규약` 을 가지므로 문서 게이트 G3 의 검사 대상이다. 행이 가리키는 심볼이 사라지거나 이름이 바뀌면 error 로 드러난다.
- **경로** — 컴파일 강제 지점의 KDoc · 주석과 트립와이어의 실패 메시지가 이 문서의 경로(`Guidelines/element종류추가가이드`)를 가리킨다. 파일명을 바꾸면 그 링크도 함께 고친다.
- **행 ID** — 폐지한 행은 결번으로 두고, 새 행은 해당 프로필의 다음 번호를 쓴다(§0). §10 의 행은 접두 `T` 를 쓴다.

## 10. 텍스트 흐름 원자 — 수식 Run 의 참여 지점 [계약]

수식은 overlay element 가 아니라 문단 텍스트 안의 원자 1 자(U+FFFC)이고(블록 수식은 그 원자 하나만 담은 문단), 그 Run 이 수식 조각을 싣는다([domain-model Spec §3.8](../Specs/domain-model/docunote-domain-model-spec.md)). 원자인지는 Run 의 필드(`formula`) 하나로만 정한다 — 같은 대체 문자가 텍스트 Run 에 있으면 글자다. 텍스트 흐름에 새 원자 종류를 더하거나 수식 Run 의 동작을 바꿀 때 아래 지점을 함께 본다. 행 형식 · 검출 어휘는 §0 과 같고 ID 접두는 `T` 다.

| ID | 지점 (앵커) | 할 일 · 결정 | 빠뜨리면 (증상) | 검출 | 계약 정본 |
|---|---|---|---|---|---|
| T1 | Run 재구성 — `app/src/main/java/com/starpiece/docunote/domain/document/model/Run.kt:Run` (생성자 넷째 인자) · `:slice` · `:withFormat` | Run 을 다시 만드는 자리는 원자 필드를 명시하거나 필드를 옮기는 사본(`slice` · `withFormat`)을 쓴다. 텍스트 Run 만 만드는 3 인자 생성자는 테스트 전용이다(main 에서 쓰면 컴파일 오류) | 필드를 버리면 Run 을 다시 만드는 편집(분할 · 서식)에서 수식이 글자가 된다 | 컴파일 | [domain-model Spec §3.8](../Specs/domain-model/docunote-domain-model-spec.md) |
| T2 | 이웃 Run 병합 — `app/src/main/java/com/starpiece/docunote/domain/editor/engine/ParagraphRunEdits.kt:mergeAdjacentSameFormat` | 원자 Run 은 같은 서식 이웃과 합치지 않는다 | 원자와 이웃 글자가 한 Run 이 되어 수식 조각이 사라진다 | 단위 테스트 | [editor Spec §35.2](../Specs/editor/docunote-editor-spec.md) |
| T3 | 경계 입력 — `app/src/main/java/com/starpiece/docunote/domain/editor/engine/ParagraphRunEdits.kt:insert` | 착지 Run 이 원자면 그 Run 에 끼워 넣지 않고 그 서식을 이은 새 텍스트 Run 으로 넣는다 | 수식 뒤에서 친 글자가 수식 Run 의 텍스트에 섞이고, 그 Run 이 수식 조각 없이 다시 만들어져 수식이 조용히 글자로 바뀐다 | 단위 테스트 | [editor Spec §35.2](../Specs/editor/docunote-editor-spec.md) |
| T4 | 측정 질의 — `app/src/main/java/com/starpiece/docunote/domain/layout/ITextMeasurement.kt:measureFormula` · `app/src/main/java/com/starpiece/docunote/domain/layout/FormulaBoxes.kt:measure` | 원자의 크기(advance · ascent · descent)를 측정 포트로 낸다 — 엔진을 부르지 않고 저장된 결과 또는 결정적 자리 표지 | 추상 멤버라 구현마다 빌드되지 않는다 | 컴파일 | [layout-engine Spec §22.1](../Specs/layout-engine/docunote-layout-engine-spec.md) |
| T5 | 줄바꿈 · 줄 높이 — `app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidLineBreaker.kt:calculateLineLayout` · `:finishLine` | 원자는 상자 하나의 segment(`LineSegment.formula`)로 끊고, 원자가 든 줄만 baseline 위 · 아래를 따로 모아 높이를 정한다 | 원자가 U+FFFC 글자 폭 · 텍스트 높이로 잡혀 줄이 겹치거나 잘린다 | 단위 테스트 | [layout-engine Spec §22.2](../Specs/layout-engine/docunote-layout-engine-spec.md) |
| T6 | hit · X 사상 · run 폭 합 — `app/src/main/java/com/starpiece/docunote/domain/layout/engine/LineXGeometry.kt:locateXInLine` · `:measureRunsWidth` | 원자 위 X 는 앞 · 뒤 둘 중 하나(폭의 절반 기준), 폭 합은 상자 advance | 원자 가운데로 caret 이 들어가거나 caret X 가 그림과 어긋난다 | 단위 테스트 | [layout-engine Spec §22.3](../Specs/layout-engine/docunote-layout-engine-spec.md) |
| T7 | 줄 캐시 해시 — `app/src/main/java/com/starpiece/docunote/domain/layout/engine/PageLayoutMetrics.kt:lineLayoutContentHash` | 원자의 크기를 바꾸는 필드(수식은 소스 digest · 표시 형식 · 결과 키)를 해시 입력에 넣는다 | 원자를 고쳐도 옛 줄 레이아웃이 남아 폭 · 높이가 틀린 채 그려진다 | 단위 테스트 | [layout-engine Spec §22.4](../Specs/layout-engine/docunote-layout-engine-spec.md) |
| T8 | 렌더 두 경로 — `app/src/main/java/com/starpiece/docunote/presentation/rendering/TextRendererImpl.kt:renderParagraph` · `:drawJustifiedLine` · `:drawFormula` | 일반 · 양쪽 정렬 두 경로 모두 원자 segment 를 글자 대신 그리고 장식을 건너뛴다 | 한 경로에서 원자가 U+FFFC 글자로 그려지거나 뒤 글자 위치가 밀린다 | 단위 테스트 | [renderer Spec §5.1](../Specs/renderer/docunote-renderer-spec.md) |
| T9 | 서식 적용 · 선택 서식 집계 — `app/src/main/java/com/starpiece/docunote/domain/editor/TextFormatPatch.kt:applyToFormula` · `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionFormat.kt:summarize` | 원자에 쓰는 문자 서식만 반영하고, 툴바 요약도 그 필드만 원자로 센다 | 수식 하나가 섞인 범위의 굵게 표시가 늘 혼합으로 나오거나, 원자에 쓰지 않는 서식이 저장된다 | 단위 테스트 | [editor Spec §35.3](../Specs/editor/docunote-editor-spec.md) |
| T10 | 단위 선택 — `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:selectTextUnit` | hit 가 절반 규칙으로 원자 뒤에 붙었을 때 지점 아래 글자를 원자로 삼는다 | 수식 오른쪽 절반을 길게 누르면 선택 대신 caret 만 놓인다 | 단위 테스트 | [editor Spec §35.5](../Specs/editor/docunote-editor-spec.md) |
| T11 | wire — `app/src/main/java/com/starpiece/docunote/domain/document/model/Run.kt:RunSerializer` | 원자 필드를 선택 키로 싣고 없으면 키를 쓰지 않는다(텍스트 Run 의 wire 무변경). 형식 판 · 구 앱 처분은 §4.1 과 같은 결정이다 | 다시 열면 원자가 글자가 되거나, 텍스트 Run 의 wire 가 바뀌어 구 앱 호환이 깨진다 | 단위 테스트 | [dnote Spec §6.5.2](../Specs/dnote/dnote-format-spec.md) |
| T12 | 결과 채움 — `app/src/main/java/com/starpiece/docunote/domain/document/FormulaLayoutFill.kt:fillInvalid` | 원자의 그림을 만드는 외부 계산(수식 조판)은 레이아웃 · 명령 밖에서 채우고, 바뀐 것이 없으면 인스턴스를 유지한다 | 결과 없는 수식이 편집 화면에서도 자리 표지로만 보인다 | 단위 테스트 | [수식 Spec §2.1](../Specs/formula/docunote-formula-spec.md) |
| T13 | 블록 수식 문단 — `app/src/main/java/com/starpiece/docunote/domain/document/model/Paragraph.kt:isBlockFormula` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/BlockFormulaParagraphs.kt:joinOf` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:insertText` | 문단 하나를 통째 차지하는 원자(블록 수식 — 그 Run 하나만 담은 문단, `Paragraph` 생성자의 I-PA4)를 둘 때, 문단을 만들거나 잇는 편집 경로(삽입 · 문단 나누기 · 한 글자 삭제 · 문단 병합 · 범위 접합)가 블록 판정을 거쳐 처분을 따른다(`BlockFormulaParagraphs`) | 블록 수식과 다른 글자가 한 문단에 섞이는 편집이 I-PA4 예외로 끝나 앱이 멈춘다 | 단위 테스트 | [editor Spec §36](../Specs/editor/docunote-editor-spec.md) |
