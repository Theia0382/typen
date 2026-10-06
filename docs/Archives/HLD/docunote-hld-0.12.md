# Docunote - High-Level Design (HLD)

## 1. 문서 정보
**프로젝트명**: Docunote
**문서 버전**: 0.12
**작성일**: 2025-10-14
**작성자**: design-architect (Claude)
**기준 문서**: HLD 0.11
**반영 LLD**:
- 문서 관리 모듈 LLD v0.2-MVP
- 텍스트 편집 모듈 LLD v0.2-MVP
- 렌더링 모듈 LLD v0.2-MVP
- UI 모듈 LLD v0.3-MVP
- 레이아웃 모듈 LLD v0.2-MVP

### 1.1 버전 변경 이력
| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-04 | 초기 HLD 문서 작성 |
| 0.2 | 2025-10-07 | .docx 구조 완전 준수 원칙 추가, 파일 형식 결정 반영 |
| 0.3 | 2025-10-07 | 입력 플로우에 레이아웃 모듈 관여 명시화, PositionCalculator 통합 |
| 0.4 | 2025-10-07 | 플로우차트를 Mermaid 다이어그램으로 변환 (가독성 개선) |
| 0.5 | 2025-10-07 | 섹션 6 재구조화: .docx 및 렌더링 관련 내용 계층적으로 통합 |
| 0.6 | 2025-10-07 | 섹션 8.1 인터페이스 설계 보완: 누락된 모듈 인터페이스 추가 및 기존 인터페이스 개선 |
| 0.7 | 2025-10-07 | 핵심 도메인 모델 (8.2.1), 문서 저장 플로우 (4.5), 에러 처리 전략 (섹션 13), 이벤트 시스템 (8.1.9), Undo/Redo 고려사항 (11.3) 추가 |
| 0.8 | 2025-10-07 | 성능 최적화 섹션 개선: 메모리 관리 전략 (7.4) 추가 |
| 0.9 | 2025-10-07 | 핵심 인터페이스 보완: 파일 관리 인터페이스 추가 (8.1.10), 렌더러 인터페이스 추가 (8.1.11) |
| 0.10 | 2025-10-07 | 7.4 메모리 관리 전략 섹션을 HLD 수준으로 재작성 (구현 코드 405줄 삭제, 전략/정책 테이블 중심으로 변경, 526줄→144줄) |
| 0.11 | 2025-10-07 | 8.1.12 UI 모듈 인터페이스 추가 (MainEditorView, ToolbarManager, PageThumbnailView, TabNavigator) |
| **0.12** | **2025-10-14** | **Phase 1 완료 및 실제 구현 반영** |

### 1.2 v0.12 주요 변경사항 (2025-10-14)

**1. Font Family 시스템 추가**
- FontFamily enum 도입 (SANS_SERIF, SERIF, MONOSPACE)
- TextFormat 데이터 모델 변경: `String fontFamily` → `FontFamily fontFamily`
- UI 모듈에 Font Family 선택 Spinner 추가
- Android Typeface 매핑 로직 표준화

**2. 직렬화 라이브러리 변경**
- Gson → Kotlinx Serialization 마이그레이션
- 타입 안전성 강화 및 Kotlin 네이티브 지원
- @Serializable 어노테이션 기반 직렬화
- 부모 참조 자동 복원 (Reflection 사용)

**3. Storage Access Framework (SAF) 통합**
- 사용자 저장 위치 선택 가능 (Android 11+ Scoped Storage 대응)
- ContentResolver 기반 URI I/O
- CREATE_DOCUMENT 및 OPEN_DOCUMENT 지원
- 권한 불필요한 파일 접근

**4. Phase 1.5+ 아키텍처 개선**
- Clean Architecture 원칙 강화 (SRP, OCP, DIP)
- Run 레벨 정밀 Hit Test 구현 (Paragraph → Run + 문자 offset)
- Baseline 캐싱 시스템 (RenderingPipeline)
- Paint 생성 책임 완전 분리 (TextRenderer 전담)
- 커서 메트릭 계산 TextRenderer 완전 위임

**5. Rendering 패턴 개선**
- Font Variants (Android Typeface 스타일 조합 우선)
- Text Decorations (Paint 속성으로 밑줄 처리)
- 하이브리드 렌더링 패턴 (Document vs IME 책임 분리)
- Composing 텍스트 렌더링 지원 (한글 조합 중 텍스트)

**6. 레이아웃 정확도 개선**
- 첫 Paragraph 오프셋 30pt 적용 (LayoutConstants)
- 하드코딩 제거 및 상수 중앙화
- 문서 높이 계산 메서드 추가 (`getDocumentHeight()`)
- Points → Pixels 직접 변환 함수 추가

**7. 성능 최적화**
- DPI 멤버 변수화 (반복 계산 제거)
- Run-level hit test 알고리즘 구현
- 문자 단위 정확한 offset 계산
- Baseline 캐싱으로 중복 계산 방지

**8. MVP Pattern 도입 (UI 모듈)**
- EditorView 인터페이스 정의
- EditorPresenter 클래스 추가
- Activity 비즈니스 로직 분리
- 테스트 용이성 향상

---

## 2. 시스템 개요

### 2.1 목적
정형화된 텍스트 편집과 자유로운 손글씨를 결합한 안드로이드 태블릿용 노트 애플리케이션

### 2.2 핵심 아키텍처 원칙
- **레이어 분리**: 텍스트 레이어와 손글씨 레이어의 독립성 유지
- **모듈화**: 각 기능을 독립적인 모듈로 구성
- **확장성**: 향후 기능 추가를 고려한 설계
- **성능 우선**: 120Hz 주사율 지원, 실시간 렌더링
- **.docx 구조 완전 준수**: ISO/IEC 29500 표준 기반 문서 구조 설계
- **Clean Architecture 준수**: SRP, OCP, DIP 원칙 철저히 준수 (Phase 1.5+ 강화)

---

## 3. 시스템 아키텍처

### 3.1 전체 아키텍처 개요

```mermaid
flowchart TD
    subgraph P[Presentation Layer]
        UI[UI Components<br/>Activity, Fragment, Views<br/>MVP Pattern]
    end

    subgraph A[Application Layer]
        VM[ViewModels, Use Cases<br/>StateFlow, Commands]
    end

    subgraph D[Domain Layer]
        BL[Business Logic<br/>Domain Models, Entities<br/>Clean Architecture]
    end

    subgraph DA[Data Layer]
        R[Repository, Local Storage,<br/>File System, SAF]
    end

    P --> A
    A --> D
    D --> DA
```

**아키텍처 패턴**: Clean Architecture + MVVM + MVP (UI Layer)
- 각 레이어는 독립적이며 하위 레이어에만 의존
- 비즈니스 로직을 UI와 데이터 소스로부터 분리
- **v0.12 개선**: UI Layer에 MVP Pattern 추가 (EditorView, EditorPresenter)

### 3.2 주요 모듈 구성

#### 3.2.1 문서 관리 모듈 (Document Management Module)
**책임**:
- 문서 생성, 열기, 저장, 삭제
- 문서 메타데이터 관리
- 파일 시스템 I/O (**SAF 지원**)
- .docx 파일 구조 직렬화/역직렬화 (**Kotlinx Serialization**)

**주요 컴포넌트**:
- DocumentRepository: 문서 CRUD 인터페이스
- FileManager: 파일 저장/로드 처리
- DocumentSerializer: 문서 직렬화/역직렬화 (**Kotlinx Serialization 기반**)
- **FontFamilySerializer**: FontFamily enum 커스텀 Serializer (역호환성)

**v0.12 주요 변경**:
- **FontFamily enum 추가**: SANS_SERIF, SERIF, MONOSPACE 타입 안전성
- **Kotlinx Serialization 전환**: Gson 대체, Kotlin 네이티브 라이브러리 사용
- **SAF 통합**: ContentResolver 기반 URI I/O, 사용자 저장 위치 선택 가능
- **Document.createEmpty()**: 기본 구조를 가진 빈 문서 생성 헬퍼
- **ParagraphElement sealed interface**: 타입 안전성 강화
- **Phase 1.5+ 최적화**: `Paragraph.mapToRun()`, `mapFromRun()` 메서드 추가

#### 3.2.2 텍스트 편집 모듈 (Text Editor Module)
**책임**:
- 텍스트 입력 및 편집
- 서식 적용 (폰트, 스타일, 정렬, **Font Family** 등)
- 단락 및 줄 간격 관리
- **IME Composing 텍스트 처리** (한글 조합 중)

**주요 컴포넌트**:
- TextEditorEngine: 텍스트 편집 핵심 로직
- TextFormatManager: 서식 관리
- ParagraphManager: 단락 구조 관리
- TextRenderer: 텍스트 렌더링 (**Paint 생성 전담**)
- **CursorManager**: 커서 위치 및 상태 관리

**주요 데이터 모델**:
- Document: 전체 문서 구조 (Section 컬렉션)
- Section: 섹션 단위 데이터 (페이지 설정 포함)
- Paragraph: 단락 단위 데이터 (Run/Drawing/Math 컬렉션)
- Run: 텍스트 조각과 서식 정보
- **TextFormat**: 텍스트 서식 (FontFamily enum, fontSize, bold, italic, underline, color)
- **SimpleTextFormat**: Presentation 레이어 서식 표현 (FontFamily enum 포함)

**v0.12 주요 변경**:
- **Font Family 지원**: FontFamily enum 적용, Android Typeface 매핑
- **Phase 1.5+ 개선**: Paragraph 기반 커서 시스템, Run 자동 관리
- **Underline 기능 구현**: Paint 속성 (`isUnderlineText`) 사용
- **하이브리드 렌더링 패턴**: Composing 텍스트 렌더링 위임

#### 3.2.3 손글씨 모듈 (Handwriting Module)
**책임**:
- 터치 입력 감지 및 처리
- 벡터 기반 드로잉 경로 생성
- 필압 감지 및 처리
- 손글씨 레이어 관리

**주요 컴포넌트**:
- StrokeEngine: 스트로크 생성 및 관리
- PressureSensitivityHandler: 필압 처리
- HandwritingRenderer: 손글씨 렌더링
- PenToolManager: 펜 종류별 동작 구현

**주요 데이터 모델**:
- Stroke: 개별 스트로크 데이터 (벡터 경로, 필압 정보)
- DrawingElement: Paragraph 내 손글씨 요소 (.docx 구조 준수)
- PenType: 펜 종류 (기본, 필압 감지, 형광펜)

**v0.12 상태**: Phase 2 구현 예정

#### 3.2.4 도형 모듈 (Shape Module)
**책임**:
- 도형 생성 및 편집
- 도형 변형 (이동, 크기 조절, 회전)
- 도형 렌더링

**주요 컴포넌트**:
- ShapeFactory: 도형 생성
- ShapeTransformer: 도형 변형 처리
- ShapeRenderer: 도형 렌더링

**주요 데이터 모델**:
- Shape: 도형 기본 클래스
- Line, Polygon, Arrow, TextBox: 구체적 도형 타입

**v0.12 상태**: Phase 2 구현 예정

#### 3.2.5 이미지 모듈 (Image Module)
**책임**:
- 이미지 삽입 및 로드
- 이미지 변형 (크기, 회전, 자르기)
- 이미지 최적화

**주요 컴포넌트**:
- ImageLoader: 이미지 로드 및 캐싱
- ImageTransformer: 이미지 변형 처리
- ImageRenderer: 이미지 렌더링

**v0.12 상태**: Phase 3 구현 예정

#### 3.2.6 수식 모듈 (Math Formula Module)
**책임**:
- LaTeX 입력 처리
- 수식 렌더링
- 인라인/블록 수식 배치

**주요 컴포넌트**:
- LaTeXParser: LaTeX 문법 파싱
- FormulaRenderer: 수식 렌더링 (라이브러리 활용)
- FormulaLayoutManager: 수식 배치 관리

**v0.12 상태**: Phase 3 구현 예정

#### 3.2.7 레이아웃 모듈 (Layout Module)
**책임**:
- Section 기반 페이지 레이아웃 관리
- 요소 배치 및 위치 계산
- 페이지 단위 구조 유지
- **정밀 Hit Test** (Run 레벨 + 문자 offset)
- **문서 높이 계산** (스크롤 범위 결정)

**주요 컴포넌트**:
- SectionManager: Section 단위 레이아웃 관리
- LayoutEngine: 요소 배치 로직, **문서 높이 계산**
- CoordinateSystem: 좌표 시스템 관리, **Points → Pixels 직접 변환**
- PositionCalculator: 화면↔문서 좌표 변환, **Run 레벨 Hit Test**, 위치 매핑
- **LayoutConstants**: 하드코딩 제거, 레이아웃 상수 중앙 관리

**v0.12 주요 변경**:
- **Run 레벨 정밀 Hit Test 구현**: `findRunAt()`, `getOffsetInRun()` 메서드
- **문자 단위 정확한 offset 계산**: Paint 기반 문자 폭 측정
- **문서 높이 계산**: `getDocumentHeight()` 메서드 추가 (스크롤 범위 결정)
- **LayoutConstants 신규 추가**: `FIRST_PARAGRAPH_OFFSET_PT`, `DEFAULT_LINE_HEIGHT_PT`, `DEFAULT_FONT_SIZE_PT`
- **하드코딩 제거**: 레이아웃 상수 중앙화
- **Points → Pixels 직접 변환**: `CoordinateSystem.pointsToPixels()` 추가
- **화면 크기 동적 설정**: `PositionCalculator.setScreenSize()` 추가
- **TextRenderer 통합**: Paint 생성 로직 일관성 유지
- **Font Family 지원**: `FontFamily.toAndroidFontFamily()` 확장 함수 사용

#### 3.2.8 렌더링 모듈 (Rendering Module)
**책임**:
- 통합 렌더링 파이프라인
- 레이어 합성 (텍스트 + 손글씨 + 도형 + 이미지)
- 성능 최적화 (더블 버퍼링, 부분 렌더링, **Baseline 캐싱**)
- **IME Composing 텍스트 렌더링**

**주요 컴포넌트**:
- **RenderingPipeline**: 전체 렌더링 조정 (v0.11: RenderingEngine → v0.12: RenderingPipeline)
- **TextRenderer**: Run 단위 텍스트 렌더링, **Paint 생성 전담**, **Composing 텍스트 렌더링**
- CursorRenderer: 커서 렌더링 및 깜박임 애니메이션
- ViewportManager: 화면 영역 관리
- **RenderCache**: 무효화 추적 및 통계 (Paragraph 단위)
- LayerManager: 레이어 순서 및 관리 (Phase 2)

**v0.12 주요 변경**:
- **RenderingEngine → RenderingPipeline**: 클래스명 변경, 역할 명확화
- **Baseline 캐싱 시스템**: `calculateBaselineY()`, `getBaselineY()` 메서드 추가
- **하이브리드 렌더링 패턴**: `renderDocumentOnly()` vs `renderDocument()`
- **Paint 생성 책임 완전 분리**: TextRenderer 전담 (SRP 원칙)
- **커서 메트릭 계산 완전 위임**: TextRenderer가 `measureHeightPixel()`, `measureAscentPixel()` 제공
- **Font Family 렌더링**: Typeface 생성 로직 최적화 (스타일 플래그 먼저 계산)
- **Underline 렌더링**: Paint 속성 (`isUnderlineText`) 사용
- **Composing 텍스트 렌더링**: `renderComposingText()` 메서드 추가
- **DPI 멤버 변수화**: 반복 계산 제거 (`actualDPI`)
- **CursorRenderer 개선**: `showImmediately()`, `hide()`, `isVisible()` 메서드 추가
- **ViewportManager 개선**: Lambda 기반 bounds 조회, 편의 메서드 추가
- **RenderCache 추가**: Paragraph 단위 무효화 추적, 캐시 통계 제공

#### 3.2.9 UI 모듈 (User Interface Module)
**책임**:
- 사용자 인터페이스 구성
- 도구 모음 관리
- 페이지 미리보기
- **MVP Pattern 구현** (EditorView, EditorPresenter)

**주요 컴포넌트**:
- MainEditorView: 중앙 편집 화면
- ToolbarManager: 우측 사이드바 도구 모음
- **HomeTabView**: HOME 탭 도구 UI (**Font Family Spinner 추가**)
- PageThumbnailView: 좌측 페이지 미리보기 (Phase 2)
- TabNavigator: 탭 전환 관리
- **EditorView (Interface)**: MVP Pattern View 인터페이스
- **EditorPresenter**: MVP Pattern Presenter (Activity 비즈니스 로직 분리)
- **EditorViewModel**: MVVM 상태 관리 (**FontFamily, composingText 추가**)

**v0.12 주요 변경**:
- **Font Family UI 추가**: HomeTabView에 `spinner_font_family` 추가
- **MVP Pattern 도입**: EditorView 인터페이스, EditorPresenter 클래스
- **SAF 통합**: EditorActivity에 CREATE_DOCUMENT, OPEN_DOCUMENT Launcher
- **Composing 텍스트 상태**: `EditorViewModel.composingText` StateFlow 추가
- **저장/불러오기 메서드**: `saveDocumentToUri()`, `loadDocumentFromUri()` 추가
- **InvisibleIMEEditText**: 한글 조합 텍스트 처리 (Phase 1.5+)
- **리소스 파일 정비**: strings.xml, arrays.xml, tab_home.xml 업데이트

#### 3.2.10 모듈 간 의존성

**입력 처리 의존성** (v0.12 업데이트):
```mermaid
flowchart TD
    UI[UI Module<br/>MVP Pattern]
    UI -->|좌표 변환 요청| LC[Layout Module<br/>PositionCalculator<br/>Run-level hit test]

    TE[Text Editor<br/>Module]
    TE -->|위치 조회| LC
    TE -->|Document 업데이트| DOC[Document]

    DOC --> LE[LayoutEngine<br/>.invalidate]

    LC -->|좌표 변환| HW[Handwriting<br/>Module]
    HW -->|Document 업데이트| DOC

    TR[TextRenderer<br/>Paint 생성 전담]
    TE -.->|Paint 생성 위임| TR
    LC -.->|Paint 생성 위임| TR

    style LC fill:#e1f5ff
    style LE fill:#fff4e1
    style TR fill:#ffe1f5
```

**핵심 원칙**:
- UI → PositionCalculator (모든 좌표 변환, **Run 레벨 정밀도**)
- TextEditor/Handwriting → PositionCalculator (위치 정보 조회)
- 모든 입력 모듈 → LayoutEngine (레이아웃 무효화)
- PositionCalculator는 다른 모듈에 의존성 없음 (순수 계산)
- **TextRenderer → Paint 생성 전담** (Clean Architecture SRP 원칙)
- **PositionCalculator → TextRenderer 패턴 사용** (Paint 생성 로직 일관성)

---

## 4. 데이터 흐름

### 4.1 문서 로드 플로우 (v0.12 업데이트)
```mermaid
flowchart TD
    A[사용자] --> B[UI<br/>SAF Dialog]
    B --> C[ContentResolver<br/>URI 기반 I/O]
    C --> D[파일 시스템]
    D --> E[문서 데이터<br/>.json 또는 .docx]
    E --> F[DocumentSerializer<br/>Kotlinx Serialization]
    F --> G[Domain Models 생성<br/>FontFamily enum]
    G --> H[부모 참조 복원<br/>Reflection]
    H --> I[각 모듈로 데이터 분배]
    I --> J[렌더링 모듈<br/>RenderingPipeline]
    J --> K[화면 표시]
```

**v0.12 프로세스 설명**:
1. 사용자가 UI를 통해 문서 열기 요청 → **SAF Dialog 표시**
2. **ContentResolver를 통해 URI로 파일 접근** (권한 불필요)
3. FileManager가 파일 시스템에서 .json 파일 읽기 (Phase 2: .docx)
4. **DocumentSerializer (Kotlinx Serialization)** 가 JSON 파싱
5. Domain Models (Document → Section → Paragraph → Run) 생성, **FontFamily enum 자동 변환**
6. **Reflection으로 부모 참조 자동 복원** (`parentDocument`, `parentSection`, `parentParagraph`)
7. 각 모듈로 필요한 데이터 분배
8. **RenderingPipeline**이 화면에 문서 표시 (**Baseline 캐싱** 포함)

**참고**: 문서 저장 플로우는 로드 플로우의 역방향입니다 (4.5 참조).

### 4.2 텍스트 입력 플로우 (v0.12 업데이트)
```mermaid
flowchart TD
    A[사용자 화면 터치<br/>화면 좌표 x, y] --> B[UI Layer<br/>MVP Pattern]
    B --> C[PositionCalculator.hitTest<br/>x, y<br/>Run-level 정밀도]
    C --> D[좌표 변환<br/>픽셀 → EMU<br/>문서 구조 매핑<br/>findRunAt + getOffsetInRun]
    D --> E[반환: Section, Paragraph,<br/>Run, 문자 offset]
    E --> F[TextEditorEngine.setCursor<br/>paragraph, run, offset]
    F --> G[커서 위치 설정<br/>Run + 문자 단위 정확도]
    G --> H[사용자 텍스트 입력]
    H --> I[TextEditorEngine.insertText]
    I --> J[Document 업데이트<br/>Run에 텍스트 추가<br/>Run 자동 병합/분할]
    J --> K[LayoutEngine.invalidate<br/>paragraph<br/>Baseline 캐시 제거]
    K --> L[영향받는 Paragraph<br/>레이아웃 재계산]
    L --> M[TextRenderer<br/>Paint 생성 전담<br/>Font Family 적용]
    M --> N[화면 갱신<br/>Baseline 재캐싱]
```

**v0.12 핵심 설계 포인트**:
- **Run 레벨 정밀 Hit Test**: `findRunAt()` 메서드로 정확한 Run 찾기
- **문자 단위 offset 계산**: `getOffsetInRun()` 메서드로 클릭 위치에 가장 가까운 offset 계산
- **Paint 생성 일관성**: PositionCalculator와 TextRenderer가 동일한 Paint 생성 로직 사용
- **Font Family 적용**: FontFamily enum → Android Typeface 변환
- **Baseline 캐싱**: LayoutEngine 무효화 시 Baseline 캐시도 함께 제거, 렌더링 시 재캐싱
- **Run 자동 관리**: TextEditorEngine이 Run 병합/분할 자동 처리

### 4.3 손글씨 입력 플로우 (v0.11 동일)
```mermaid
flowchart TD
    A[터치 시작<br/>x, y, pressure] --> B[UI Layer]
    B --> C[PositionCalculator.screenToDocument<br/>x, y]
    C --> D[화면 좌표 → 문서 EMU 좌표 변환]
    D --> E[반환: Section, Paragraph,<br/>documentX_EMU, documentY_EMU]
    E --> F[StrokeEngine.startStroke<br/>documentX, documentY, pressure,<br/>targetParagraph]
    F --> G[터치 이동 이벤트 반복]
    G --> H[각 좌표를<br/>PositionCalculator로 변환]
    H --> I[StrokeEngine.continueStroke<br/>documentX, documentY, pressure]
    I --> J{터치 종료?}
    J -->|계속| G
    J -->|종료| K[StrokeEngine.endStroke]
    K --> L[Stroke 생성<br/>벡터 경로 + 필압 정보<br/>EMU 좌표계]
    L --> M[DrawingElement 생성<br/>.docx DrawingML 구조로 변환]
    M --> N[targetParagraph.addElement<br/>drawingElement]
    N --> O[LayoutEngine.invalidate<br/>paragraph]
    O --> P[레이아웃 재계산]
    P --> Q[HandwritingRenderer]
    Q --> R[화면 갱신]
```

**v0.12 상태**: Phase 2 구현 예정

### 4.4 레이어 합성 플로우 (v0.11 동일)
```mermaid
flowchart LR
    A[각 모듈의<br/>렌더링 결과] --> B[LayerManager]
    B --> C[CompositeRenderer]
    C --> D[최종 화면]
```

**프로세스 설명**:
1. 각 모듈(텍스트, 손글씨, 도형, 이미지)이 독립적으로 렌더링 수행
2. LayerManager가 레이어 순서 관리 (텍스트 → 손글씨 → 도형 순)
3. CompositeRenderer가 모든 레이어를 합성하여 최종 화면 생성

**v0.12 상태**: Phase 2 구현 예정 (Phase 1은 단일 레이어 텍스트만)

### 4.5 문서 저장 플로우 (v0.12 업데이트)

**목적**: Document 객체를 JSON 형식 (Phase 1) 또는 .docx 형식 (Phase 2)으로 직렬화하여 파일 시스템에 저장

```mermaid
flowchart TD
    A[사용자 저장 요청] --> B[DocumentRepository.saveDocument]
    B --> C{Document 검증}
    C -->|실패| D[에러 처리]
    C -->|성공| E[DocumentSerializer<br/>Kotlinx Serialization]
    E --> F[Document → JSON 변환<br/>FontFamily enum 직렬화]
    F --> G[ContentResolver<br/>URI 기반 쓰기<br/>SAF]
    G --> H[파일 시스템 저장]
    H --> I[저장 완료]

    D --> J[사용자 알림]
```

**v0.12 플로우 단계**:

1. **저장 요청 및 검증**
   - 사용자가 저장 버튼 클릭 → **SAF Dialog 표시** (CREATE_DOCUMENT)
   - DocumentRepository.saveDocument(document, uri) 호출
   - Document 구조 검증 (순환 참조, null 체크)

2. **문서 직렬화 (DocumentSerializer - Kotlinx Serialization)**
   - Document 객체 → JSON 구조로 변환
   - **FontFamily enum → 문자열** 직렬화 (FontFamilySerializer)
   - @Transient 필드 제외 (부모 참조)
   - Pretty print 활성화 (디버깅 용이)

3. **SAF 기반 파일 저장**
   - **ContentResolver로 URI 접근** (권한 불필요)
   - OutputStream으로 JSON 데이터 쓰기
   - 원자적 쓰기 보장 (임시 파일 → 교체)

4. **저장 완료 알림**
   - UI에 저장 완료 피드백
   - 에러 발생 시 사용자에게 명확한 메시지 표시

**Phase 2 확장 계획**:
- JSON → .docx ZIP 구조로 전환
- document.xml 생성 (Section, Paragraph, Run → XML)
- DrawingML 변환 (DrawingElement → XML)
- Office Math 변환 (MathElement → OMML)
- 미디어 파일 추출 (ImageElement → media/)
- styles.xml 생성 (StyleDefinitions)

**에러 처리**:
- Document 검증 실패 → InvalidDocumentException
- 저장 공간 부족 → InsufficientStorageException
- 파일 쓰기 권한 없음 → PermissionDeniedException (SAF 사용 시 발생 안 함)
- JSON 직렬화 실패 → SerializationException

**성능 고려사항**:
- 대용량 문서: 백그라운드 스레드에서 직렬화 수행 (Dispatchers.IO)
- 진행률 표시: Phase 2에서 ZIP 압축 단계에서 진행률 콜백 제공
- 자동 저장: Phase 2에서 변경 사항 추적하여 증분 저장 최적화

---

## 5. 기술 스택

### 5.1 개발 환경
- **언어**: Kotlin
- **최소 SDK**: Android 12 (API 31)
- **타겟 SDK**: Android 16 (API 36)
- **빌드 시스템**: Gradle with Kotlin DSL

### 5.2 핵심 라이브러리 및 프레임워크

#### UI
- **Custom Views**: 복잡한 렌더링 (MainEditorView)
- **XML Layouts**: 도구 패널 및 기본 UI
- **MVP Pattern**: EditorView, EditorPresenter

#### 아키텍처
- **Jetpack ViewModel**: MVVM 패턴 구현
- **Kotlin Coroutines**: 비동기 작업 처리
- **StateFlow / SharedFlow**: 반응형 데이터 스트림

#### 그래픽 및 렌더링
- **Canvas API**: 2D 그래픽 렌더링
- **Path API**: 벡터 드로잉 (Phase 2: 손글씨)
- **Matrix API**: 변형 처리
- **Paint**: 텍스트 및 도형 스타일링

#### 손글씨 및 터치
- **MotionEvent**: 터치 입력 처리
- **Stylus API**: 필압 감지 (Phase 2)

#### 수식 렌더링
- **Phase 3**: LaTeX 렌더링 라이브러리 선정 필요

#### 파일 처리
- **Storage Access Framework (SAF)**: 파일 시스템 접근 (Phase 1 구현 완료)
- **Kotlinx Serialization**: JSON 직렬화/역직렬화 (Phase 1 구현 완료)
- **Zip4j** 또는 **java.util.zip**: .docx ZIP 구조 처리 (Phase 2)
- **XML 파서**: .docx XML 직렬화/역직렬화 (Phase 2)

#### 이미지 처리
- **Coil** 또는 **Glide**: 이미지 로딩 및 캐싱 (Phase 3)
- **Android Graphics API**: 이미지 변형

#### 테스트
- **JUnit**: 단위 테스트
- **Espresso**: UI 테스트
- **MockK**: 모킹

**v0.12 기술 스택 변경사항**:
- **Gson → Kotlinx Serialization**: JSON 직렬화 라이브러리 변경
- **SAF 통합**: ContentResolver 기반 파일 I/O
- **MVP Pattern 추가**: UI Layer 아키텍처 보강

---

## 6. 주요 설계 결정사항

### 6.1 아키텍처 패턴
**결정**: Clean Architecture + MVVM + MVP (UI Layer)
**이유**:
- 관심사 분리로 유지보수성 향상
- 테스트 용이성
- 각 모듈의 독립성 확보
- **v0.12**: UI Layer에 MVP Pattern 추가로 비즈니스 로직 분리 강화

### 6.2 문서 구조 및 파일 형식

#### 6.2.1 .docx 형식 선택 (Phase 2 목표)
**결정**: .docx 형식 완전 준수 (ISO/IEC 29500)

**이유**:
- MS Word, Google Docs 등과의 호환성 확보
- 표준 기반 문서 구조로 장기 유지보수성 향상
- 문서 교환 및 협업 가능성 확보
- 손글씨 및 도형은 .docx의 DrawingML 구조로 표현

**Phase 1 간소화 (v0.12 구현 완료)**:
- **JSON 형식 사용**: Kotlinx Serialization 기반
- **SAF 지원**: 사용자 저장 위치 선택 가능
- **역호환성**: 기존 String fontFamily → FontFamily enum 자동 변환

**구현 복잡도**:
- Phase 1: JSON 직렬화 (간단)
- Phase 2: ZIP 압축/해제, XML 파싱/생성 (복잡)
- 초기 구현 복잡도는 높으나 장기적 이점이 큼

#### 6.2.2 문서 계층 구조 (v0.12 업데이트)
```
Document (최상위, Kotlinx Serialization)
├── Section (섹션, 페이지 설정 포함)
│   ├── PageSettings (페이지 크기, 여백, 방향)
│   └── Paragraph (단락)
│       ├── ParagraphFormat (정렬, 들여쓰기, 줄 간격)
│       └── ParagraphElement (sealed interface, 타입 안전성)
│           ├── Run (텍스트 조각)
│           │   └── TextFormat (FontFamily enum, fontSize, bold, italic, underline, color)
│           ├── DrawingElement (손글씨/도형, Phase 2)
│           ├── MathElement (수식, Phase 3)
│           └── ImageElement (이미지, Phase 3)
```

**v0.12 주요 변경**:
- **FontFamily enum**: SANS_SERIF, SERIF, MONOSPACE (타입 안전성)
- **sealed interface ParagraphElement**: when 표현식 타입 체크 강제
- **@Serializable 어노테이션**: Kotlinx Serialization 적용
- **@Transient**: 부모 참조 직렬화 제외 (순환 참조 방지)
- **Reflection 복원**: 역직렬화 후 부모 참조 자동 설정

#### 6.2.3 폰트 서식 시스템 (v0.12 신규)

**Font Variants vs Text Decorations 가이드라인**:

| 서식 속성 | 분류 | 구현 방법 | 이유 |
|----------|------|-----------|------|
| **Bold** | Font Variant | `Typeface.BOLD` | Android 시스템 폰트 변형 |
| **Italic** | Font Variant | `Typeface.ITALIC` | Android 시스템 폰트 변형 |
| **Bold + Italic** | Font Variant | `Typeface.BOLD_ITALIC` | 조합 스타일 지원 |
| **Underline** | Text Decoration | `Paint.isUnderlineText` | Paint 속성 |
| **Font Family** | Font Variant | `Typeface.create(familyName, style)` | 폰트 패밀리 + 스타일 조합 |

**폰트 패밀리 시스템**:
- **FontFamily enum**: SANS_SERIF, SERIF, MONOSPACE
- **Android Typeface 매핑**:
  - `SANS_SERIF` → `"sans-serif"` (고딕)
  - `SERIF` → `"serif"` (명조)
  - `MONOSPACE` → `"monospace"` (고정폭)
- **확장 함수**: `FontFamily.toAndroidFontFamily()` → `String`
- **역호환성**: `FontFamily.fromAndroidFontFamily(String)` → `FontFamily`
- **UI 표시**: `FontFamily.toDisplayName()` → 한글 이름 ("고딕", "명조", "고정폭")

**Typeface 생성 로직 (v0.12 최적화)**:
```kotlin
// 1. 스타일 플래그 계산 (먼저)
val style = when {
    format.bold && format.italic -> Typeface.BOLD_ITALIC
    format.bold -> Typeface.BOLD
    format.italic -> Typeface.ITALIC
    else -> Typeface.NORMAL
}

// 2. 폰트 패밀리와 스타일을 함께 적용 (한 번에)
typeface = Typeface.create(
    format.fontFamily.toAndroidFontFamily(),  // FontFamily enum → String
    style  // NORMAL, BOLD, ITALIC, BOLD_ITALIC
)

// 3. 폰트 크기 설정 (Half-points → Pixels)
val fontSizeInPoints = format.fontSize / 2.0f
textSize = fontSizeInPoints * (dpi / CoordinateSystem.POINTS_PER_INCH)

// 4. 밑줄 설정 (Paint 속성)
isUnderlineText = format.underline
```

**설계 근거**:
- **타입 안전성**: enum 사용으로 컴파일 타임 오류 방지
- **런타임 오류 방지**: "Arial" vs "arial" 오타 문제 제거
- **Android 표준 준수**: 시스템 폰트 패밀리 사용
- **확장 용이성**: 새 폰트 패밀리 추가 시 enum에 추가만 하면 됨
- **IDE 지원**: 자동완성 및 리팩토링 지원
- **Clean Architecture**: Domain 레이어 enum, Presentation 레이어 UI 표시

#### 6.2.4 좌표 시스템 (v0.12 업데이트)
**좌표 단위**: EMU (English Metric Unit)
- 1 inch = 914,400 EMU
- 1 cm = 360,000 EMU
- 1 pt = 12,700 EMU (**타이포그래피 단위**)
- **POINTS_PER_INCH = 72f** (Adobe/DTP 표준, v0.12 추가)

**변환 함수 (v0.12 추가)**:
- `pixelToEMU(pixel, dpi)`: 화면 픽셀 → EMU
- `emuToPixel(emu, dpi)`: EMU → 화면 픽셀
- `pointToEMU(point)`: 포인트 → EMU
- `emuToPoint(emu)`: EMU → 포인트
- **`pointsToPixels(points, dpi)`: 포인트 → 픽셀 (v0.12 신규, 타이포그래피 편의성)**

**DPI 계산 (v0.12 개선)**:
- `screenDensity × 160` (Android 기본 DPI 160)
- `PositionCalculator.getDPI()` 메서드로 캡슐화
- **DPI 멤버 변수화**: `actualDPI` lazy 초기화로 반복 계산 제거

**하드코딩 제거 (v0.12 신규)**:
- **LayoutConstants object**: 레이아웃 상수 중앙 관리
  - `FIRST_PARAGRAPH_OFFSET_PT = 30f`: 첫 Paragraph 추가 오프셋
  - `DEFAULT_LINE_HEIGHT_PT = 14.0f`: 빈 Paragraph 기본 줄 높이
  - `DEFAULT_FONT_SIZE_PT = 14.0f`: 기본 폰트 크기

### 6.3 렌더링 전략 (v0.12 업데이트)

#### 6.3.1 Paint 생성 책임 분리 (v0.12 핵심 개선)
**Phase 1.5+ 아키텍처 원칙**: "모든 Paint 생성은 TextRenderer 전담"

**Clean Architecture 원칙 적용**:
- **SRP (Single Responsibility Principle)**: TextRenderer가 Paint 생성 단일 책임
- **OCP (Open/Closed Principle)**: Paint 로직 변경 시 TextRenderer만 수정
- **DIP (Dependency Inversion Principle)**: 다른 모듈은 TextRenderer 인터페이스에만 의존

**Before (v0.11)**:
```kotlin
// MainEditorView에서 Paint 직접 생성 (SRP 위반)
val paint = Paint().apply {
    typeface = Typeface.create(fontFamily, style)
    textSize = fontSize
}
```

**After (v0.12 - Phase 1.5+)**:
```kotlin
// TextRenderer에 위임 (SRP 준수)
val cursorHeight = pipeline.textRenderer.measureHeightPixel(vm.currentFormat)
```

**효과**:
- **DRY 원칙 준수**: 중복 제거
- **유지보수성 향상**: 1곳만 수정
- **일관성 보장**: 모든 Paint가 동일한 로직으로 생성
- **테스트 용이성**: TextRenderer만 테스트하면 됨

#### 6.3.2 Baseline 캐싱 시스템 (v0.12 신규)
**목적**: Composing 텍스트 위치 계산 시 baseline 재사용으로 일관성 보장

**방안 B 구현**:
```kotlin
// RenderingPipeline
private val baselineCache = mutableMapOf<Paragraph, Float>()

fun renderParagraph(canvas: Canvas, paragraph: Paragraph, bounds: RectEMU) {
    val baselineY = calculateBaselineY(paragraph, bounds)
    baselineCache[paragraph] = baselineY  // 자동 캐싱
    // ... Run 렌더링
}

fun getBaselineY(paragraph: Paragraph): Float? {
    return baselineCache[paragraph]  // 캐시 조회
}

fun invalidate(paragraph: Paragraph) {
    renderCache.invalidate(paragraph)
    baselineCache.remove(paragraph)  // 캐시 제거
}
```

**효과**:
- **계산 일관성 보장**: Composing 텍스트가 정확한 위치에 렌더링
- **중복 계산 방지**: baseline 한 번 계산 후 재사용
- **자동 캐시 무효화**: 문서 변경 시 자동 제거

#### 6.3.3 하이브리드 렌더링 패턴 (v0.12 신규)
**목적**: Document 영속 콘텐츠와 IME 일시적 UI 상태 렌더링 책임 분리

**패턴 A (권장)**: MainEditorView가 렌더링 순서 완전 제어
```kotlin
override fun onDraw(canvas: Canvas) {
    // 1. Document 렌더링 (Pipeline 위임)
    pipeline.renderDocumentOnly(canvas, document) { p -> vm.getParagraphBounds(p) }

    // 2. IME 상태 렌더링 (View 제어)
    if (vm.composingText.isNotEmpty()) {
        val baselineY = pipeline.getBaselineY(paragraph) ?: fallback
        pipeline.textRenderer.renderComposingText(canvas, vm.composingText, vm.currentFormat, x, baselineY)
    }

    // 3. 커서 렌더링 (View 제어)
    renderCursor(canvas, vm, vm.getCursorPosition())
}
```

**패턴 B**: Pipeline이 통합 렌더링
```kotlin
override fun onDraw(canvas: Canvas) {
    pipeline.renderDocument(canvas, document, cursorPosition) { p -> vm.getParagraphBounds(p) }
}
```

**선택 기준**:
- 패턴 A: Composing 텍스트 항상 커서 앞에 렌더링 (권장)
- 패턴 B: 간단한 통합 렌더링

#### 6.3.4 레이어 구조 (v0.11 동일, Phase 2 예정)
**Phase 1 (현재)**: 단일 레이어 (텍스트만)
**Phase 2**: 2개 레이어 (텍스트 + 손글씨)
**Phase 3**: 5개 레이어 (텍스트 + 손글씨 + 도형 + 이미지 + 수식)

### 6.4 입력 모드 (v0.11 동일)
**Phase 1**: 텍스트 입력만
**Phase 2**: 손글씨 모드 추가
**Phase 3**: 도형 그리기 모드, 선택 모드 추가

### 6.5 데이터 직렬화 (v0.12 변경)

#### Before (v0.11): Gson
```kotlin
dependencies {
    implementation("com.google.code.gson:gson:2.10.1")
}
```

#### After (v0.12): Kotlinx Serialization
```kotlin
dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.0")
}

plugins {
    kotlin("plugin.serialization") version "1.9.20"
}
```

**변경 이유**:
- **Kotlin 네이티브**: Kotlin 전용 라이브러리, Reflection 최소화
- **타입 안전성**: Compile-time 체크, Runtime 오류 감소
- **Multiplatform 지원**: 향후 iOS/Web 확장 가능성
- **경량화**: Gson 대비 작은 라이브러리 크기
- **커스텀 Serializer**: FontFamilySerializer로 역호환성 보장

**주요 기능**:
- **@Serializable**: 직렬화 대상 클래스 마킹
- **@Transient**: 부모 참조 제외 (순환 참조 방지)
- **Custom Serializer**: FontFamily enum ↔ String 양방향 변환
- **Pretty Print**: `prettyPrint = true`, 디버깅 용이
- **Unknown Keys 무시**: `ignoreUnknownKeys = true`, 역호환성

### 6.6 파일 접근 방식 (v0.12 변경)

#### Before (v0.11): External Storage 직접 접근
```kotlin
val file = File(context.getExternalFilesDir(null), "document.json")
file.writeText(json)
```

#### After (v0.12): Storage Access Framework (SAF)
```kotlin
// 1. 저장 다이얼로그 표시
val createDocument = registerForActivityResult(
    ActivityResultContracts.CreateDocument("application/json")
) { uri -> handleSaveResult(uri) }

createDocument.launch("document.json")

// 2. ContentResolver로 URI에 쓰기
context.contentResolver.openOutputStream(uri)?.use { output ->
    output.write(jsonData)
}
```

**변경 이유**:
- **Android 11+ Scoped Storage 대응**: 권한 불필요
- **사용자 경험 개선**: 저장 위치 선택 가능
- **보안 강화**: 앱 전용 영역 외 접근 통제
- **표준 준수**: Android 권장 방식

---

## 7. 성능 최적화

### 7.1 렌더링 성능 (v0.12 업데이트)

**Phase 1 목표** (v0.12 구현 완료):
- 30Hz+ FPS (MVP 기준)
- 렌더링 시간 <33ms per frame
- **DPI 멤버 변수화**: 반복 계산 제거
- **Baseline 캐싱**: 중복 계산 방지
- **Paint 생성 중앙화**: 일관성 및 캐싱 준비

**Phase 1 최적화 기법 (v0.12 구현 완료)**:
- **뷰포트 기반 부분 렌더링**: ViewportManager로 가시 Paragraph만 렌더링
- **단순 무효화 추적**: RenderCache로 Paragraph 단위 무효화
- **DPI 캐싱**: `actualDPI` lazy 초기화로 한 번만 계산
- **Baseline 캐싱**: `baselineCache`로 계산 일관성 및 성능 향상
- **Run 레벨 정밀도**: 정확한 커서 위치로 UX 향상

**Phase 2 최적화 계획**:
- 60Hz FPS 목표
- Paint 풀링: 서식별 Paint 재사용
- 더티 렉트 캐싱: 변경 영역만 재렌더링
- 레이어별 무효화: 텍스트/손글씨 독립 관리

**Phase 3 최적화 계획**:
- 120Hz FPS 목표
- 더블 버퍼링
- Hardware Acceleration (RenderScript/Vulkan)
- 공간 인덱싱 (R-Tree)

### 7.2 메모리 관리

**메모리 최적화 전략** (v0.11 동일):

| 항목 | 전략 | 목표 |
|------|------|------|
| Document 모델 | Weak references for caches | 메모리 누수 방지 |
| Bitmap 캐싱 | LRU Cache with size limit | 메모리 효율 |
| Undo/Redo | Command 패턴, 제한된 히스토리 | 메모리 제한 |
| 대용량 문서 | 페이지 단위 로딩 (Phase 3) | 메모리 절약 |
| 렌더링 버퍼 | 재사용 가능한 버퍼 풀 | 할당 최소화 |

**v0.12 메모리 관리 개선**:
- **Kotlin Serialization**: Reflection 최소화로 메모리 효율 향상
- **sealed interface**: 타입 체크 최적화
- **lazy 초기화**: DPI 계산 지연 로딩

### 7.3 배터리 최적화

**최적화 전략** (v0.11 동일):

| 항목 | 전략 | 근거 |
|------|------|------|
| 백그라운드 작업 | WorkManager 사용 | Android 권장 방식 |
| 렌더링 주기 | 변경 시에만 재렌더링 | 불필요한 CPU 사용 방지 |
| 센서 사용 | 필요 시에만 활성화 | 배터리 절약 |
| Wake Lock | 최소한으로 사용 | 배터리 절약 |

### 7.4 네트워크 최적화
**Phase 1**: 네트워크 기능 없음 (로컬 전용)
**Phase 2+**: 클라우드 동기화 시 최적화 필요

---

## 8. 인터페이스 설계

### 8.1 주요 인터페이스

#### 8.1.1 DocumentRepository

```kotlin
/**
 * 문서 저장소 인터페이스 (v0.12 업데이트)
 */
interface DocumentRepository {
    suspend fun createDocument(): Document
    suspend fun loadDocument(path: String): Document
    suspend fun saveDocument(document: Document, path: String)
    suspend fun deleteDocument(path: String)

    // v0.12 추가: SAF 지원
    suspend fun saveDocumentToUri(uri: Uri, context: Context): Result<Unit>
    suspend fun loadDocumentFromUri(uri: Uri, context: Context): Result<Document>
}
```

**구현 클래스**: `LocalDocumentRepository`

**v0.12 변경사항**:
- SAF URI 기반 저장/불러오기 메서드 추가
- Result 타입 사용으로 에러 처리 명확화

#### 8.1.2 TextEditorEngine

```kotlin
/**
 * 텍스트 편집 엔진 인터페이스 (v0.11 동일)
 */
interface TextEditorEngine {
    fun insertText(text: String)
    fun deleteText(direction: DeleteDirection)
    fun moveCursor(direction: CursorDirection)
    fun setCursor(paragraph: Paragraph, run: Run?, offset: Int)
    fun applyFormat(format: TextFormat)
    fun getCursorPosition(): DocumentPosition?
    fun getSelectedText(): String?
}
```

**v0.12 상태**: Phase 1 구현 완료 (Font Family 지원 포함)

#### 8.1.3 LayoutEngine (v0.12 업데이트)

```kotlin
/**
 * 레이아웃 엔진 인터페이스 (v0.12 업데이트)
 */
interface LayoutEngine {
    fun calculateLayout(document: Document)
    fun invalidate(paragraph: Paragraph)
    fun getParagraphBounds(paragraph: Paragraph): RectEMU
    fun isLayoutValid(): Boolean

    /**
     * v0.12 추가: 문서 전체 높이 계산 (스크롤 범위 결정)
     */
    fun getDocumentHeight(): Int
}
```

**v0.12 변경사항**:
- `getDocumentHeight()` 메서드 추가

#### 8.1.4 PositionCalculator (v0.12 업데이트)

```kotlin
/**
 * 좌표 변환 및 위치 매핑 인터페이스 (v0.12 업데이트)
 */
interface PositionCalculator {
    fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate
    fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate

    /**
     * v0.12 개선: Run 레벨 정밀 Hit Test
     * Paragraph → Run + 문자 offset 정확도 향상
     */
    fun hitTest(screenX: Float, screenY: Float): DocumentPosition

    // v0.12 추가: 내부 헬퍼 메서드 (public으로 노출 가능)
    fun getDPI(): Float
    fun setScreenSize(width: Float, height: Float)
}
```

**v0.12 변경사항**:
- `hitTest()` 정밀도 향상: Run + 문자 offset 반환
- `getDPI()`, `setScreenSize()` 메서드 추가

#### 8.1.5 StrokeEngine (v0.11 동일, Phase 2 예정)

```kotlin
interface StrokeEngine {
    fun startStroke(x: Int, y: Int, pressure: Float)
    fun continueStroke(x: Int, y: Int, pressure: Float)
    fun endStroke(): Stroke
    fun cancelStroke()
}
```

#### 8.1.6 ShapeFactory (v0.11 동일, Phase 2 예정)

```kotlin
interface ShapeFactory {
    fun createLine(start: Point, end: Point): Line
    fun createPolygon(points: List<Point>): Polygon
    fun createArrow(start: Point, end: Point): Arrow
    fun createTextBox(bounds: Rect): TextBox
}
```

#### 8.1.7 RenderingPipeline (v0.12 변경)

```kotlin
/**
 * 렌더링 파이프라인 인터페이스 (v0.12: RenderingEngine → RenderingPipeline)
 */
interface RenderingPipeline {
    /**
     * v0.12 신규: Document만 렌더링 (커서/IME 제외)
     */
    fun renderDocumentOnly(
        canvas: Canvas,
        document: Document,
        getParagraphBounds: (Paragraph) -> RectEMU
    )

    /**
     * v0.12 개선: Document + 커서 통합 렌더링
     */
    fun renderDocument(
        canvas: Canvas,
        document: Document,
        cursorPosition: DocumentPosition? = null,
        getParagraphBounds: (Paragraph) -> RectEMU
    )

    fun renderParagraph(canvas: Canvas, paragraph: Paragraph, bounds: RectEMU)
    fun renderCursor(canvas: Canvas, cursorPosition: DocumentPosition, getParagraphBounds: (Paragraph) -> RectEMU)

    fun invalidate(paragraph: Paragraph)
    fun invalidateAll()
    fun updateViewport(viewport: Rect)

    fun startCursorBlink()
    fun stopCursorBlink()

    // v0.12 추가
    fun showCursorImmediately()
    fun calculateBaselineY(paragraph: Paragraph, bounds: RectEMU): Float
    fun getBaselineY(paragraph: Paragraph): Float?
    fun getCacheStatistics(): CacheStatistics
    fun cleanup()
}
```

**v0.12 주요 변경**:
- 인터페이스명 변경: `RenderingEngine` → `RenderingPipeline`
- 하이브리드 렌더링 패턴: `renderDocumentOnly()` 추가
- Baseline 캐싱: `calculateBaselineY()`, `getBaselineY()` 추가
- 커서 제어 강화: `showCursorImmediately()` 추가
- 통계 및 정리: `getCacheStatistics()`, `cleanup()` 추가

#### 8.1.8 TextRenderer (v0.12 업데이트)

```kotlin
/**
 * 텍스트 렌더러 인터페이스 (v0.12 업데이트)
 */
interface TextRenderer {
    fun renderRun(canvas: Canvas, run: Run, x: Float, y: Float)

    /**
     * v0.12 신규: Composing 텍스트 렌더링 (IME)
     */
    fun renderComposingText(
        canvas: Canvas,
        text: String,
        format: SimpleTextFormat,
        x: Float,
        y: Float,
        showUnderline: Boolean = true
    )

    fun measureText(run: Run, dpi: Float): SizeEMU
    fun measureHeight(run: Run, dpi: Float): Int
    fun measureWidth(run: Run, dpi: Float): Int

    /**
     * v0.12 신규: 커서 메트릭 계산 (TextRenderer 완전 위임)
     */
    fun measureHeightPixel(format: SimpleTextFormat): Float
    fun measureHeightPixel(run: Run): Float
    fun measureAscentPixel(format: SimpleTextFormat): Float
    fun measureAscentPixel(run: Run): Float
}
```

**v0.12 주요 변경**:
- **Paint 생성 전담**: Clean Architecture SRP 원칙
- Composing 텍스트 렌더링 지원
- 커서 메트릭 계산 메서드 추가
- Font Family 렌더링 로직 포함

#### 8.1.9 EventDispatcher (v0.11 동일)

```kotlin
interface EventDispatcher {
    fun <T : Event> subscribe(eventType: KClass<T>, handler: (T) -> Unit)
    fun <T : Event> unsubscribe(eventType: KClass<T>, handler: (T) -> Unit)
    fun <T : Event> dispatch(event: T)
}
```

#### 8.1.10 FileManager (v0.11 동일)

```kotlin
interface FileManager {
    suspend fun readFile(path: String): ByteArray
    suspend fun writeFile(path: String, data: ByteArray)
    suspend fun deleteFile(path: String)
    suspend fun fileExists(path: String): Boolean
}
```

#### 8.1.11 DocumentSerializer (v0.12 업데이트)

```kotlin
/**
 * 문서 직렬화 인터페이스 (v0.12 업데이트)
 */
interface DocumentSerializer {
    fun serialize(document: Document): ByteArray
    fun deserialize(data: ByteArray): Document
}
```

**구현 클래스**: `JsonDocumentSerializer` (Kotlinx Serialization 기반)

**v0.12 변경사항**:
- Gson → Kotlinx Serialization 전환
- FontFamilySerializer 커스텀 Serializer 추가
- Reflection 기반 부모 참조 복원

#### 8.1.12 UI 모듈 인터페이스 (v0.12 업데이트)

```kotlin
/**
 * MainEditorView 인터페이스 (v0.11 동일)
 */
interface MainEditorView {
    fun renderDocument()
    fun updateCursor()
    fun handleTouch(event: MotionEvent): Boolean
    fun setZoomLevel(zoom: Float)
}

/**
 * ToolbarManager 인터페이스 (v0.12 업데이트)
 */
interface ToolbarManager {
    fun selectTab(tab: ToolbarTab)
    fun getCurrentTab(): ToolbarTab
    fun updateFormatState(format: SimpleTextFormat)  // FontFamily 포함
    fun updateAlignmentState(alignment: TextAlignment)
}

/**
 * EditorView 인터페이스 (v0.12 신규 - MVP Pattern)
 */
interface EditorView {
    fun showDocument(document: Document)
    fun updateCursorPosition(position: DocumentPosition?)
    fun showError(message: String)
    fun showProgress(message: String)
    fun hideProgress()
    fun requestRender()
}

/**
 * EditorPresenter 클래스 (v0.12 신규 - MVP Pattern)
 */
class EditorPresenter(
    private val view: EditorView,
    private val viewModel: EditorViewModel
) {
    fun attachView()
    fun detachView()
    fun onSaveRequested()
    fun onLoadRequested()
    fun onFormatChanged(format: SimpleTextFormat)
}
```

**v0.12 주요 변경**:
- `EditorView` 인터페이스 추가 (MVP Pattern)
- `EditorPresenter` 클래스 추가 (비즈니스 로직 분리)
- `ToolbarManager.updateFormatState()` FontFamily 포함

### 8.2 주요 데이터 모델

#### 8.2.1 핵심 도메인 모델 (v0.12 업데이트)

```kotlin
/**
 * Document (v0.12 업데이트: Kotlinx Serialization)
 */
@Serializable
data class Document(
    val id: String = UUID.randomUUID().toString(),
    private val _sections: MutableList<Section> = mutableListOf()
) {
    val sections: List<Section> get() = _sections.toList()

    fun addSection(section: Section, index: Int = _sections.size)
    fun removeSection(section: Section): Boolean
    fun removeSectionAt(index: Int): Section
    fun getSectionAt(index: Int): Section?
    fun validate(): Boolean
    fun isEmpty(): Boolean
    fun getTotalTextLength(): Int
    fun getText(): String
    fun getSectionCount(): Int
    fun getTotalParagraphCount(): Int

    companion object {
        // v0.12 추가: 기본 구조를 가진 빈 문서 생성
        fun createEmpty(): Document
    }
}

/**
 * Section (v0.12 업데이트: @Transient 부모 참조)
 */
@Serializable
data class Section(
    val id: String = UUID.randomUUID().toString(),
    var pageSettings: PageSettings = PageSettings(),
    private val _paragraphs: MutableList<Paragraph> = mutableListOf()
) {
    @Transient
    var parentDocument: Document? = null  // 순환 참조 방지

    val paragraphs: List<Paragraph> get() = _paragraphs.toList()

    fun addParagraph(paragraph: Paragraph, index: Int = _paragraphs.size)
    fun removeParagraph(paragraph: Paragraph): Boolean
    fun removeParagraphAt(index: Int): Paragraph
    fun getParagraphAt(index: Int): Paragraph?
    fun validate(): Boolean
    fun isEmpty(): Boolean
    fun getTotalTextLength(): Int
    fun getText(): String
}

/**
 * Paragraph (v0.12 업데이트: mapToRun, mapFromRun 추가)
 */
@Serializable
data class Paragraph(
    val id: String = UUID.randomUUID().toString(),
    var format: ParagraphFormat = ParagraphFormat(),
    private val _elements: MutableList<ParagraphElement> = mutableListOf()
) {
    @Transient
    var parentSection: Section? = null

    val elements: List<ParagraphElement> get() = _elements.toList()
    val runs: List<Run> get() = _elements.filterIsInstance<Run>()

    fun addElement(element: ParagraphElement, index: Int = _elements.size)
    fun removeElement(element: ParagraphElement): Boolean
    fun removeElementAt(index: Int): ParagraphElement
    fun getRunAt(index: Int): Run?
    fun getElementAt(index: Int): ParagraphElement?
    fun getText(): String
    fun isEmpty(): Boolean
    fun validate(): Boolean

    // v0.12 추가: Phase 1.5+ 최적화
    fun getTextLength(): Int  // getText().length → sumOf 최적화
    fun mapToRun(paragraphOffset: Int): Pair<Run?, Int>  // Paragraph offset → (Run, Run offset)
    fun mapFromRun(run: Run, runOffset: Int): Int  // (Run, Run offset) → Paragraph offset
}

/**
 * ParagraphElement (v0.12 업데이트: sealed interface)
 */
@Serializable
sealed interface ParagraphElement {
    val id: String
    fun validate(): Boolean
}

/**
 * Run (v0.12 업데이트: @Transient 부모 참조)
 */
@Serializable
data class Run(
    override val id: String = UUID.randomUUID().toString(),
    var text: String = "",
    var format: TextFormat = TextFormat()
) : ParagraphElement {
    @Transient
    var parentParagraph: Paragraph? = null

    fun insertText(offset: Int, newText: String)
    fun deleteText(start: Int, end: Int)
    fun split(offset: Int): Run
    fun canMergeWith(other: Run): Boolean
    fun mergeWith(other: Run)
    override fun validate(): Boolean = true
}

/**
 * TextFormat (v0.12 업데이트: FontFamily enum)
 */
@Serializable
data class TextFormat(
    @Serializable(with = FontFamilySerializer::class)
    val fontFamily: FontFamily = FontFamily.SANS_SERIF,  // v0.12: String → enum
    val fontSize: Int = 22,  // Half-points: 22 = 11pt
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,  // v0.12: Underline 지원
    val color: Int = 0xFF000000.toInt()  // ARGB
) {
    fun getFontSizeInPoints(): Float = fontSize / 2.0f

    companion object {
        fun withFontSizeInPoints(points: Float): TextFormat {
            return TextFormat(fontSize = (points * 2).toInt())
        }
    }
}

/**
 * FontFamily (v0.12 신규)
 */
@Serializable
enum class FontFamily {
    SANS_SERIF,
    SERIF,
    MONOSPACE;

    fun toAndroidFontFamily(): String {
        return when (this) {
            SANS_SERIF -> "sans-serif"
            SERIF -> "serif"
            MONOSPACE -> "monospace"
        }
    }

    fun toDisplayName(): String {
        return when (this) {
            SANS_SERIF -> "고딕"
            SERIF -> "명조"
            MONOSPACE -> "고정폭"
        }
    }

    companion object {
        fun fromAndroidFontFamily(familyName: String): FontFamily {
            return when (familyName.lowercase()) {
                "sans-serif", "sans serif", "arial", "helvetica" -> SANS_SERIF
                "serif", "times", "times new roman", "georgia" -> SERIF
                "monospace", "mono", "courier", "courier new", "consolas" -> MONOSPACE
                else -> SANS_SERIF  // 기본값
            }
        }
    }
}

/**
 * ParagraphFormat (v0.11 동일)
 */
@Serializable
data class ParagraphFormat(
    val alignment: TextAlignment = TextAlignment.LEFT,
    val leftIndent: Int = 0,  // EMU 단위
    val rightIndent: Int = 0,
    val firstLineIndent: Int = 0,
    val lineSpacing: Float = 1.0f  // 배수 (1.0 = 100%, 1.5 = 150%)
)

/**
 * TextAlignment (v0.11 동일)
 */
@Serializable
enum class TextAlignment {
    LEFT,
    CENTER,
    RIGHT,
    JUSTIFY
}

/**
 * PageSettings (v0.11 동일)
 */
@Serializable
data class PageSettings(
    val pageWidth: Int = 11_906_000,  // A4 가로 (210mm)
    val pageHeight: Int = 16_838_000,  // A4 세로 (297mm)
    val marginTop: Int = 1_440_000,  // 1 inch (25.4mm)
    val marginBottom: Int = 1_440_000,
    val marginLeft: Int = 1_440_000,
    val marginRight: Int = 1_440_000,
    val orientation: PageOrientation = PageOrientation.PORTRAIT
) {
    fun getContentWidth(): Int = pageWidth - marginLeft - marginRight
    fun getContentHeight(): Int = pageHeight - marginTop - marginBottom
}

/**
 * DocumentPosition (v0.12 업데이트: Run + offset 정밀도)
 */
data class DocumentPosition(
    val section: Section,
    val paragraph: Paragraph,
    val run: Run?,  // v0.12: 정확한 Run 참조
    val offset: Int  // v0.12: 문자 단위 정확한 offset
) {
    fun isValid(): Boolean = offset >= 0

    fun isAtParagraphStart(): Boolean {
        return offset == 0 && (run == null || run == paragraph.runs.firstOrNull())
    }

    companion object {
        fun empty(section: Section, paragraph: Paragraph): DocumentPosition {
            return DocumentPosition(section, paragraph, null, 0)
        }
    }
}
```

**v0.12 주요 변경사항**:
- **Kotlinx Serialization**: @Serializable, @Transient 어노테이션 적용
- **FontFamily enum**: SANS_SERIF, SERIF, MONOSPACE 타입 안전성
- **sealed interface ParagraphElement**: when 표현식 타입 체크 강제
- **Paragraph 최적화**: `mapToRun()`, `mapFromRun()`, `getTextLength()` 메서드 추가
- **DocumentPosition 정밀도**: Run + 문자 offset 정확도 향상
- **Document.createEmpty()**: 기본 구조 빈 문서 생성 헬퍼

---

## 9. 보안 및 프라이버시

### 9.1 데이터 보안
- **Phase 1**: 로컬 저장만, **SAF로 권한 관리**
- **Phase 2+**: 암호화 저장 고려
- **Phase 3+**: 클라우드 동기화 시 전송 암호화 (TLS)

### 9.2 사용자 프라이버시
- **Phase 1**: 네트워크 접근 없음
- **Phase 2+**: 분석 데이터 수집 시 사용자 동의 필요
- **Phase 3+**: GDPR 준수

---

## 10. 테스트 전략

### 10.1 단위 테스트
- **Domain Layer**: Document, Section, Paragraph, Run 로직
- **ViewModel**: 상태 관리 로직
- **Serializer**: JSON 직렬화/역직렬화 (v0.12: Kotlinx Serialization)
- **TextRenderer**: Paint 생성 로직 (v0.12)
- **PositionCalculator**: Run 레벨 hit test (v0.12)

### 10.2 통합 테스트
- **파일 I/O**: DocumentRepository + FileManager + SAF (v0.12)
- **렌더링 파이프라인**: RenderingPipeline + TextRenderer + Baseline 캐싱 (v0.12)
- **레이아웃 시스템**: LayoutEngine + PositionCalculator + 문서 높이 계산 (v0.12)

### 10.3 UI 테스트 (Espresso)
- **텍스트 입력**: 화면 터치 → 커서 이동 → 텍스트 삽입
- **서식 적용**: Bold, Italic, Underline, Font Family 변경 (v0.12)
- **저장/불러오기**: SAF Dialog → 파일 선택 → 저장/로드 (v0.12)

### 10.4 성능 테스트
- **렌더링 FPS**: 30Hz+ 유지 (Phase 1), 60Hz (Phase 2), 120Hz (Phase 3)
- **메모리 사용량**: 대용량 문서 (1000 Paragraph) 테스트
- **배터리 소모**: 1시간 연속 사용 시나리오

---

## 11. 향후 확장 계획

### 11.1 Phase 2: 손글씨 및 .docx 완전 지원
- 손글씨 입력 모드 전환
- DrawingElement 직렬화 (DrawingML)
- .docx ZIP 구조 지원
- LayerManager 구현
- 60Hz 렌더링 목표

### 11.2 Phase 3: 고급 기능
- 도형, 이미지, 수식 지원
- 줌/팬 제스처
- 드래그 선택
- Undo/Redo 완전 구현
- 120Hz 렌더링 목표

### 11.3 Phase 4: 협업 및 클라우드
- 클라우드 동기화
- 멀티 디바이스 지원
- 실시간 협업 편집
- 버전 히스토리

---

## 12. 문서 승인 및 검토

**작성자**: design-architect (Claude)
**검토자**: (검토 후 추가)
**승인자**: (승인 후 추가)
**승인일**: (승인 후 추가)

---

## 13. 변경 이력 상세 (v0.11 → v0.12)

### 13.1 아키텍처 개선
1. **Clean Architecture 강화**: SRP, OCP, DIP 원칙 철저히 준수
2. **MVP Pattern 도입**: UI Layer 비즈니스 로직 분리
3. **Paint 생성 책임 완전 분리**: TextRenderer 전담

### 13.2 데이터 모델 변경
1. **FontFamily enum**: String → enum, 타입 안전성 강화
2. **sealed interface ParagraphElement**: 타입 체크 강제
3. **@Serializable, @Transient**: Kotlinx Serialization 적용
4. **Document.createEmpty()**: 기본 구조 빈 문서 생성 헬퍼

### 13.3 직렬화 시스템
1. **Gson → Kotlinx Serialization**: Kotlin 네이티브, 타입 안전성
2. **FontFamilySerializer**: 커스텀 Serializer, 역호환성
3. **Reflection 부모 참조 복원**: 자동 복원 로직

### 13.4 파일 I/O
1. **SAF 통합**: ContentResolver URI 기반 I/O
2. **CREATE_DOCUMENT / OPEN_DOCUMENT**: 사용자 저장 위치 선택
3. **권한 불필요**: Android 11+ Scoped Storage 대응

### 13.5 레이아웃 모듈
1. **Run 레벨 정밀 Hit Test**: `findRunAt()`, `getOffsetInRun()`
2. **문서 높이 계산**: `getDocumentHeight()` 메서드
3. **LayoutConstants**: 하드코딩 제거, 상수 중앙화
4. **Points → Pixels 변환**: `pointsToPixels()` 함수

### 13.6 렌더링 모듈
1. **RenderingEngine → RenderingPipeline**: 클래스명 변경
2. **Baseline 캐싱 시스템**: `calculateBaselineY()`, `getBaselineY()`
3. **하이브리드 렌더링 패턴**: `renderDocumentOnly()` vs `renderDocument()`
4. **Paint 생성 중앙화**: TextRenderer 전담
5. **커서 메트릭 계산 위임**: `measureHeightPixel()`, `measureAscentPixel()`
6. **Composing 텍스트 렌더링**: `renderComposingText()` 메서드
7. **Font Family 렌더링**: Typeface 생성 로직 최적화
8. **Underline 렌더링**: Paint 속성 (`isUnderlineText`)
9. **DPI 멤버 변수화**: `actualDPI` lazy 초기화
10. **CursorRenderer 개선**: `showImmediately()`, `hide()`, `isVisible()`
11. **ViewportManager 개선**: Lambda 기반 bounds 조회
12. **RenderCache 추가**: Paragraph 단위 무효화 추적

### 13.7 UI 모듈
1. **Font Family UI**: HomeTabView에 Spinner 추가
2. **MVP Pattern**: EditorView 인터페이스, EditorPresenter 클래스
3. **SAF 통합**: EditorActivity에 Launcher 추가
4. **Composing 텍스트 상태**: `EditorViewModel.composingText`
5. **저장/불러오기 메서드**: `saveDocumentToUri()`, `loadDocumentFromUri()`
6. **InvisibleIMEEditText**: 한글 조합 텍스트 처리
7. **리소스 파일 정비**: strings.xml, arrays.xml, tab_home.xml

### 13.8 성능 최적화
1. **DPI 캐싱**: 반복 계산 제거
2. **Baseline 캐싱**: 중복 계산 방지
3. **Run 레벨 정밀도**: 정확한 커서 위치
4. **Paint 생성 중앙화**: 일관성 및 캐싱 준비

---

**문서 종료**
