# Docunote - High-Level Design (HLD)

## 1. 문서 정보
**프로젝트명**: Docunote
**문서 버전**: 0.5
**작성일**: 2025-10-07
**작성자**: [작성자명]
**기획 문서 참조**: Docunote 기획 문서 v0.1

### 1.1 버전 변경 이력
| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-04 | 초기 HLD 문서 작성 |
| 0.2 | 2025-10-07 | .docx 구조 완전 준수 원칙 추가, 파일 형식 결정 반영 |
| 0.3 | 2025-10-07 | 입력 플로우에 레이아웃 모듈 관여 명시화, PositionCalculator 통합 |
| 0.4 | 2025-10-07 | 플로우차트를 Mermaid 다이어그램으로 변환 (가독성 개선) |
| 0.5 | 2025-10-07 | 섹션 6 재구조화: .docx 및 렌더링 관련 내용 계층적으로 통합 |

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

---

## 3. 시스템 아키텍처

### 3.1 전체 아키텍처 개요

```mermaid
flowchart TD
    subgraph P[Presentation Layer]
        UI[UI Components<br/>Activity, Fragment, Compose]
    end

    subgraph A[Application Layer]
        VM[ViewModels, Use Cases]
    end

    subgraph D[Domain Layer]
        BL[Business Logic<br/>Domain Models]
    end

    subgraph DA[Data Layer]
        R[Repository, Local Storage,<br/>File System]
    end

    P --> A
    A --> D
    D --> DA
```

**아키텍처 패턴**: Clean Architecture + MVVM
- 각 레이어는 독립적이며 하위 레이어에만 의존
- 비즈니스 로직을 UI와 데이터 소스로부터 분리

### 3.2 주요 모듈 구성

#### 3.2.1 문서 관리 모듈 (Document Management Module)
**책임**:
- 문서 생성, 열기, 저장, 삭제
- 문서 메타데이터 관리
- 파일 시스템 I/O
- .docx 파일 구조 직렬화/역직렬화

**주요 컴포넌트**:
- DocumentRepository: 문서 CRUD 인터페이스
- FileManager: 파일 저장/로드 처리
- DocumentSerializer: 문서 직렬화/역직렬화 (.docx ZIP + XML)

#### 3.2.2 텍스트 편집 모듈 (Text Editor Module)
**책임**:
- 텍스트 입력 및 편집
- 서식 적용 (폰트, 스타일, 정렬 등)
- 단락 및 줄 간격 관리

**주요 컴포넌트**:
- TextEditorEngine: 텍스트 편집 핵심 로직
- TextFormatManager: 서식 관리
- ParagraphManager: 단락 구조 관리
- TextRenderer: 텍스트 렌더링

**주요 데이터 모델**:
- Document: 전체 문서 구조 (Section 컬렉션)
- Section: 섹션 단위 데이터 (페이지 설정 포함)
- Paragraph: 단락 단위 데이터 (Run/Drawing/Math 컬렉션)
- Run: 텍스트 조각과 서식 정보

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

#### 3.2.5 이미지 모듈 (Image Module)
**책임**:
- 이미지 삽입 및 로드
- 이미지 변형 (크기, 회전, 자르기)
- 이미지 최적화

**주요 컴포넌트**:
- ImageLoader: 이미지 로드 및 캐싱
- ImageTransformer: 이미지 변형 처리
- ImageRenderer: 이미지 렌더링

#### 3.2.6 수식 모듈 (Math Formula Module)
**책임**:
- LaTeX 입력 처리
- 수식 렌더링
- 인라인/블록 수식 배치

**주요 컴포넌트**:
- LaTeXParser: LaTeX 문법 파싱
- FormulaRenderer: 수식 렌더링 (라이브러리 활용)
- FormulaLayoutManager: 수식 배치 관리

#### 3.2.7 레이아웃 모듈 (Layout Module)
**책임**:
- Section 기반 페이지 레이아웃 관리
- 요소 배치 및 위치 계산
- 페이지 단위 구조 유지

**주요 컴포넌트**:
- SectionManager: Section 단위 레이아웃 관리
- LayoutEngine: 요소 배치 로직
- CoordinateSystem: 좌표 시스템 관리
- PositionCalculator: 화면↔문서 좌표 변환, Hit Test, 위치 매핑

#### 3.2.8 렌더링 모듈 (Rendering Module)
**책임**:
- 통합 렌더링 파이프라인
- 레이어 합성 (텍스트 + 손글씨 + 도형 + 이미지)
- 성능 최적화 (더블 버퍼링, 부분 렌더링)

**주요 컴포넌트**:
- CompositeRenderer: 전체 렌더링 조정
- LayerManager: 레이어 순서 및 관리
- ViewportManager: 화면 영역 관리 및 줌/패닝

#### 3.2.9 UI 모듈 (User Interface Module)
**책임**:
- 사용자 인터페이스 구성
- 도구 모음 관리
- 페이지 미리보기

**주요 컴포넌트**:
- MainEditorView: 중앙 편집 화면
- ToolbarManager: 우측 사이드바 도구 모음
- PageThumbnailView: 좌측 페이지 미리보기
- TabNavigator: 탭 전환 관리

#### 3.2.10 모듈 간 의존성

**입력 처리 의존성**:
```mermaid
flowchart TD
    UI[UI Module]
    UI -->|좌표 변환 요청| LC[Layout Module<br/>PositionCalculator]

    TE[Text Editor<br/>Module]
    TE -->|위치 조회| LC
    TE -->|Document 업데이트| DOC[Document]

    DOC --> LE[LayoutEngine<br/>.invalidate]

    LC -->|좌표 변환| HW[Handwriting<br/>Module]
    HW -->|Document 업데이트| DOC

    style LC fill:#e1f5ff
    style LE fill:#fff4e1
```

**핵심 원칙**:
- UI → PositionCalculator (모든 좌표 변환)
- TextEditor/Handwriting → PositionCalculator (위치 정보 조회)
- 모든 입력 모듈 → LayoutEngine (레이아웃 무효화)
- PositionCalculator는 다른 모듈에 의존성 없음 (순수 계산)

---

## 4. 데이터 흐름

### 4.1 문서 로드 플로우
```mermaid
flowchart TD
    A[사용자] --> B[UI]
    B --> C[DocumentRepository]
    C --> D[FileManager]
    D --> E[파일 시스템]
    E --> F[문서 데이터]
    F --> G[DocumentSerializer]
    G --> H[Domain Models 생성]
    H --> I[각 모듈로 데이터 분배]
    I --> J[렌더링 모듈]
    J --> K[화면 표시]
```

**프로세스 설명**:
1. 사용자가 UI를 통해 문서 열기 요청
2. DocumentRepository가 FileManager에 파일 로드 지시
3. FileManager가 파일 시스템에서 .docx 파일 읽기
4. DocumentSerializer가 ZIP 압축 해제 및 XML 파싱 수행
5. Domain Models (Document → Section → Paragraph → Run) 생성
6. 각 모듈로 필요한 데이터 분배
7. 렌더링 모듈이 화면에 문서 표시

### 4.2 텍스트 입력 플로우
```mermaid
flowchart TD
    A[사용자 화면 터치<br/>화면 좌표 x, y] --> B[UI Layer]
    B --> C[PositionCalculator.hitTest<br/>x, y]
    C --> D[좌표 변환<br/>픽셀 → EMU<br/>문서 구조 매핑]
    D --> E[반환: Section, Paragraph,<br/>Run, 로컬 오프셋]
    E --> F[TextEditorEngine.setCursor<br/>paragraph, run, offset]
    F --> G[커서 위치 설정]
    G --> H[사용자 텍스트 입력]
    H --> I[TextEditorEngine.insertText]
    I --> J[Document 업데이트<br/>Run에 텍스트 추가]
    J --> K[LayoutEngine.invalidate<br/>paragraph]
    K --> L[영향받는 Paragraph<br/>레이아웃 재계산]
    L --> M[TextRenderer]
    M --> N[화면 갱신]
```

**핵심 설계 포인트**:
- **PositionCalculator의 역할**: 사용자가 화면을 터치한 픽셀 좌표를 문서의 논리적 구조(Section, Paragraph, Run)로 매핑합니다. 이는 디바이스 해상도와 무관하게 동일한 문서 위치를 찾아내기 위해 필수적입니다.
- **LayoutEngine 무효화**: 텍스트 삽입으로 인해 해당 Paragraph의 레이아웃(줄 바꿈, 높이 등)이 변경될 수 있으므로, LayoutEngine에 재계산을 요청합니다. 이를 통해 후속 Paragraph들의 위치도 자동으로 조정됩니다.

### 4.3 손글씨 입력 플로우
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

**핵심 설계 포인트**:
- **EMU 좌표계 즉시 변환**: 모든 터치 이벤트는 즉시 EMU(English Metric Unit) 좌표계로 변환됩니다. 이는 다음과 같은 이유로 중요합니다:
  - **디바이스 독립성**: 서로 다른 해상도의 기기에서도 동일한 문서 좌표를 사용
  - **.docx 표준 준수**: ISO/IEC 29500 표준은 EMU를 기본 단위로 사용
  - **확대/축소 무관성**: 화면 줌 레벨과 무관하게 일관된 문서 좌표 유지
- **모든 터치 이벤트마다 변환 필요**: 손글씨는 연속적인 좌표 스트림이므로, 각 터치 이동 이벤트마다 PositionCalculator를 호출하여 정확한 문서 좌표를 얻어야 합니다.
- **LayoutEngine 무효화**: DrawingElement가 추가되면 Paragraph의 높이가 변경될 수 있으므로 레이아웃 재계산이 필요합니다.

### 4.4 레이어 합성 플로우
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

---

## 5. 기술 스택

### 5.1 개발 환경
- **언어**: Kotlin
- **최소 SDK**: Android 12 (API 31)
- **타겟 SDK**: Android 16 (API 36)
- **빌드 시스템**: Gradle with Kotlin DSL

### 5.2 핵심 라이브러리 및 프레임워크

#### UI
- **Jetpack Compose**: 현대적 UI 구성 (검토 필요: 복잡한 캔버스 작업에 적합한지)
- **Custom View**: 복잡한 렌더링이 필요한 경우 대안

#### 아키텍처
- **Jetpack ViewModel**: MVVM 패턴 구현
- **Kotlin Coroutines**: 비동기 작업 처리
- **Flow**: 반응형 데이터 스트림

#### 그래픽 및 렌더링
- **Canvas API**: 2D 그래픽 렌더링
- **Path API**: 벡터 드로잉
- **Matrix API**: 변형 처리
- **SurfaceView / TextureView**: 고성능 렌더링 (검토 필요)

#### 손글씨 및 터치
- **MotionEvent**: 터치 입력 처리
- **Stylus API**: 필압 감지

#### 수식 렌더링
- **MathView** 또는 **KaTeX-Android**: LaTeX 렌더링 (라이브러리 선정 필요)

#### 파일 처리
- **Storage Access Framework**: 파일 시스템 접근
- **Zip4j** 또는 **java.util.zip**: .docx ZIP 구조 처리
- **Kotlinx Serialization** 또는 **XML 파서**: .docx XML 직렬화/역직렬화

#### 이미지 처리
- **Coil** 또는 **Glide**: 이미지 로딩 및 캐싱
- **Android Graphics API**: 이미지 변형

#### 테스트
- **JUnit**: 단위 테스트
- **Espresso**: UI 테스트
- **MockK**: 모킹

---

## 6. 주요 설계 결정사항

### 6.1 아키텍처 패턴
**결정**: Clean Architecture + MVVM
**이유**:
- 관심사 분리로 유지보수성 향상
- 테스트 용이성
- 각 모듈의 독립성 확보

### 6.2 문서 구조 및 파일 형식

#### 6.2.1 .docx 형식 선택
**결정**: .docx 형식 완전 준수 (ISO/IEC 29500)

**이유**:
- MS Word, Google Docs 등과의 호환성 확보
- 표준 기반 문서 구조로 장기 유지보수성 향상
- 문서 교환 및 협업 가능성 확보
- 손글씨 및 도형은 .docx의 DrawingML 구조로 표현

**구현 복잡도**:
- ZIP 압축/해제 처리 필요
- Office Open XML 표준 XML 파싱/생성 필요
- 초기 구현 복잡도는 높으나 장기적 이점이 큼

**구현 상세**: 아래 하위 섹션(6.2.2~6.2.7)에서 .docx 구조의 상세한 구현 방식을 설명합니다.

#### 6.2.2 문서 계층 구조
```
Document (최상위)
└── Section (섹션)
    ├── 페이지 설정 (PageSettings)
    │   ├── 용지 크기, 여백
    │   ├── 방향 (가로/세로)
    │   └── 열 설정
    └── Paragraph (단락)
        ├── Run (텍스트 조각 + 서식)
        ├── DrawingElement (손글씨/도형)
        └── MathElement (수식)
```

#### 6.2.3 핵심 설계 원칙

**Section 기반 레이아웃**:
- 페이지 설정은 Section 단위로 관리
- Section 경계에서 페이지 설정 변경 가능
- 문서 전체가 아닌 Section별 독립적 레이아웃

**Paragraph 중심 편집**:
- 모든 콘텐츠는 Paragraph에 속함
- Paragraph는 Run, DrawingElement, MathElement의 컬렉션
- 단락 서식 (정렬, 줄 간격, 들여쓰기)은 Paragraph 속성

**Run 단위 서식**:
- 텍스트 서식은 Run 단위로 적용
- Run은 동일한 서식을 가진 텍스트 조각
- 폰트, 크기, 색상, 스타일 등은 Run 속성

**혼합 콘텐츠 지원**:
- Paragraph 내 텍스트(Run) + 손글씨(DrawingElement) + 수식(MathElement) 혼재 가능
- 각 요소는 Paragraph 내 순서 보장
- 렌더링 시 Paragraph 순서대로 요소 배치

**위치 계산 시스템**:
- 글로벌 화면 좌표 → (Section, Paragraph, Run/Drawing, 로컬 위치) 변환
- PositionCalculator가 모든 좌표 변환 담당
- 각 모듈은 PositionCalculator를 통해서만 위치 계산

#### 6.2.4 파일 저장 형식

**.docx = ZIP 압축 파일**:
```
document.docx (ZIP)
├── _rels/
├── docProps/
├── word/
│   ├── document.xml (문서 구조 및 내용)
│   ├── styles.xml (스타일 정의)
│   ├── drawings/ (손글씨/도형 DrawingML)
│   └── media/ (이미지 파일)
└── [Content_Types].xml
```

**document.xml 구조**:
- `<w:document>` → `<w:body>` → `<w:sectPr>` (Section 설정)
- `<w:p>` (Paragraph) → `<w:r>` (Run) | `<w:drawing>` | `<m:oMath>`

#### 6.2.5 위치 계산 시스템

**좌표 변환의 중앙화**:
- 모든 좌표 변환은 PositionCalculator를 통해서만 수행
- 각 모듈이 직접 좌표 계산을 수행하지 않음 (단일 책임 원칙)
- 좌표계 일관성 보장 및 유지보수성 확보

**입력 플로우에서의 역할**:
- 텍스트 입력: 화면 터치 좌표 → (Section, Paragraph, Run, 오프셋) 매핑
- 손글씨 입력: 화면 터치 좌표 → 문서 EMU 좌표 변환
- 도형 입력: 화면 드래그 좌표 → 문서 EMU 경계 변환
- 이미지 삽입: 화면 위치 → 문서 내 삽입 위치 판단

**좌표계 관리**:
- 화면 좌표계: 픽셀 단위, 기기 해상도 의존적
- 문서 좌표계: EMU 단위 (1 EMU = 1/914,400 inch), 디바이스 독립적
- 변환 시 Section별 페이지 설정 (여백, 용지 크기, 확대/축소) 반영

#### 6.2.6 호환성 목표

**읽기 호환성**:
- MS Word에서 생성한 .docx 파일 로드 가능
- Google Docs에서 내보낸 .docx 파일 로드 가능
- 지원하지 않는 요소는 무시하고 로드

**쓰기 호환성**:
- Docunote에서 저장한 .docx를 MS Word에서 열기 가능
- Docunote에서 저장한 .docx를 Google Docs에서 열기 가능
- 손글씨/도형은 DrawingML로 저장되어 이미지처럼 표시

#### 6.2.7 v0.x 구현 범위

**포함**:
- Document → Section → Paragraph → Run 계층 구조
- Section 기반 페이지 설정
- Paragraph 내 Run, DrawingElement, MathElement
- .docx ZIP 구조 읽기/쓰기
- 기본 XML 직렬화/역직렬화

**제외** (v1.0 이후):
- 표 (Table) 구조
- 머리글/바닥글 (Header/Footer)
- 각주/미주 (Footnote/Endnote)
- 복잡한 스타일 상속 구조
- 변경 내용 추적 (Track Changes)

### 6.3 렌더링 및 레이어 설계

**목적**: 다중 레이어(텍스트, 손글씨, 도형, 이미지) 합성 및 고성능 렌더링 전략

**핵심 목표**:
- 텍스트와 손글씨의 독립적 관리 및 자연스러운 합성
- 벡터 기반 드로잉으로 확대/축소 품질 유지
- 120Hz 주사율 지원을 위한 렌더링 최적화

#### 6.3.1 레이어 구조
**결정**: 텍스트를 기본 레이어로, 손글씨를 상위 레이어로 구성

**이유**:
- 기획 요구사항에 명시된 구조
- 텍스트와 손글씨의 독립적 관리 가능
- 레이어 순서 변경 유연성 확보

**구현 방식**:
- 각 레이어는 독립적인 Canvas 또는 Bitmap에 렌더링
- CompositeRenderer가 레이어 순서에 따라 합성 (4.4 레이어 합성 플로우 참조)
- Paragraph 내에서 요소 순서는 .docx 구조를 따름 (6.2.3 참조)

**레이어 간 상호작용**:
- 텍스트 레이어는 문서 구조(Document → Section → Paragraph)를 제공
- 손글씨는 특정 Paragraph에 DrawingElement로 첨부
- 각 레이어의 좌표계는 PositionCalculator로 통합 (6.2.5 참조)

#### 6.3.2 벡터 기반 드로잉
**결정**: Path API를 활용한 벡터 기반 스트로크 저장

**이유**:
- 확대/축소 시 품질 유지
- 파일 크기 효율성
- 편집 및 변형 용이

**.docx 통합**:
- 벡터 경로는 .docx DrawingML 형식으로 저장 (6.2.4 참조)
- DrawingElement는 Paragraph 내부에 포함되어 문서 구조에 통합
- EMU 좌표계 사용으로 디바이스 독립성 보장

**구현 기술**:
- Android Path API를 사용한 벡터 경로 표현
- 필압 정보는 Path의 너비 변화로 표현 (가변 너비 다각형 근사)
- Catmull-Rom spline으로 부드러운 곡선 생성

#### 6.3.3 렌더링 최적화
**결정**: 부분 렌더링 + 더블 버퍼링

**이유**:
- 120Hz 주사율 지원 필요
- 대용량 문서 성능 확보
- 손글씨 입력 시 지연 최소화

---

## 7. 비기능 요구사항 대응

### 7.1 성능
**요구사항**: 120Hz 지원, 스냅드래곤 8 Gen 2+ 버벅임 없음

**대응 전략**:
- GPU 가속 활용
- 렌더링 최적화 (뷰포트 기반 부분 렌더링)
- 백그라운드 스레드에서 무거운 작업 처리
- 효율적인 메모리 관리

### 7.2 데이터 일관성
**요구사항**: 모든 기기에서 동일한 레이아웃

**대응 전략**:
- .docx 표준 기반 절대 좌표 시스템
- Section 단위 고정 페이지 크기 정의
- 디바이스 독립적 단위 사용 (포인트, EMU)

### 7.3 확장성
**요구사항**: 향후 기능 추가 대비

**대응 전략**:
- 모듈 간 느슨한 결합
- 인터페이스 기반 설계
- .docx 표준 준수로 기능 추가 용이

---

## 8. 인터페이스 설계

### 8.1 모듈 간 인터페이스

#### DocumentRepository Interface
```kotlin
interface DocumentRepository {
    suspend fun createDocument(): Document
    suspend fun loadDocument(path: String): Document
    suspend fun saveDocument(document: Document, path: String)
    suspend fun deleteDocument(path: String)
}
```

#### TextEditorEngine Interface
```kotlin
interface TextEditorEngine {
    fun insertText(position: Int, text: String)
    fun deleteText(start: Int, end: Int)
    fun applyFormat(start: Int, end: Int, format: TextFormat)
    fun getDocument(): Document
}
```

#### StrokeEngine Interface
```kotlin
interface StrokeEngine {
    fun startStroke(x: Float, y: Float, pressure: Float)
    fun continueStroke(x: Float, y: Float, pressure: Float)
    fun endStroke()
    fun getCurrentDrawingElement(): DrawingElement
}
```

#### PositionCalculator Interface
```kotlin
interface PositionCalculator {
    /**
     * 화면 좌표에서 문서 요소 찾기 (Hit Test)
     * @param screenX 화면 픽셀 X 좌표
     * @param screenY 화면 픽셀 Y 좌표
     * @return 문서 위치 정보 (Section, Paragraph, Run, 로컬 오프셋)
     */
    fun hitTest(screenX: Float, screenY: Float): DocumentPosition

    /**
     * 화면 좌표를 문서 EMU 좌표로 변환
     * @param screenX 화면 픽셀 X 좌표
     * @param screenY 화면 픽셀 Y 좌표
     * @return EMU 좌표 + 소속 Section/Paragraph
     */
    fun screenToDocument(screenX: Float, screenY: Float): DocumentCoordinate

    /**
     * 문서 EMU 좌표를 화면 픽셀 좌표로 변환
     * @param documentX EMU X 좌표
     * @param documentY EMU Y 좌표
     * @return 화면 픽셀 좌표
     */
    fun documentToScreen(documentX: Int, documentY: Int): ScreenCoordinate
}

data class DocumentPosition(
    val section: Section,
    val paragraph: Paragraph,
    val run: Run?,
    val localOffset: Int
)

data class DocumentCoordinate(
    val section: Section,
    val paragraph: Paragraph,
    val x_EMU: Int,
    val y_EMU: Int
)

data class ScreenCoordinate(
    val x: Float,
    val y: Float
)
```

### 8.2 외부 인터페이스
- **파일 시스템**: Storage Access Framework 사용
- **PDF 내보내기**: v1.0에서 구현 예정

---

## 9. 보안 고려사항

### 9.1 데이터 보안
- 로컬 저장만 지원 (v0.x)
- 파일 시스템 권한 최소화
- 민감한 데이터 암호화 (선택적, v1.0 고려)

### 9.2 권한 관리
- 필요 권한:
  - READ_EXTERNAL_STORAGE
  - WRITE_EXTERNAL_STORAGE
  - (선택적) CAMERA (이미지 촬영 시)

---

## 10. 제약사항 및 가정

### 10.1 제약사항
- 안드로이드 태블릿 전용 (스마트폰 미지원)
- 가로 모드 고정
- 로컬 저장만 지원
- 인터넷 연결 불필요

### 10.2 가정
- 사용자는 스타일러스 펜 사용
- 최소 화면 크기: 10인치
- 충분한 저장 공간 확보
- 기기 성능: 스냅드래곤 8 Gen 2 이상

---

## 11. 향후 확장 고려사항

### 11.1 v1.0 추가 기능
- 표 및 차트 모듈
- PDF 내보내기 모듈
- 머리글/바닥글 모듈
- 각주/미주 지원

### 11.2 장기 로드맵
- 클라우드 동기화 모듈
- 협업 기능
- 음성 메모
- OCR 통합

---

## 12. 리스크 및 대응 방안

### 12.1 기술적 리스크

**리스크 1**: 120Hz 성능 달성 실패
**대응**: 초기 프로토타입에서 성능 측정, 필요시 렌더링 전략 재검토

**리스크 2**: .docx 형식 구현 복잡도
**대응**: 초기에는 기본 구조만 구현, v0.x에서 점진적 확장

**리스크 3**: LaTeX 렌더링 라이브러리 부재
**대응**: 여러 라이브러리 평가, 최악의 경우 간단한 수식만 지원

### 12.2 일정 리스크
**대응**: MVP 기능 우선 구현, 점진적 기능 추가

---

**문서 버전**: 0.5
**다음 단계**: Low-Level Design (LLD) 작성
**검토 필요 사항**:
- 수식 렌더링 라이브러리 선정
- UI 프레임워크 선택 (Compose vs Custom View)
- .docx XML 파싱/생성 라이브러리 평가
