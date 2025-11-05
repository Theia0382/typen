# Docunote - High-Level Design (HLD)

## 1. 문서 정보
**프로젝트명**: Docunote
**문서 버전**: 0.11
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
| 0.6 | 2025-10-07 | 섹션 8.1 인터페이스 설계 보완: 누락된 모듈 인터페이스 추가 및 기존 인터페이스 개선 |
| 0.7 | 2025-10-07 | 핵심 도메인 모델 (8.2.1), 문서 저장 플로우 (4.5), 에러 처리 전략 (섹션 13), 이벤트 시스템 (8.1.9), Undo/Redo 고려사항 (11.3) 추가 |
| 0.8 | 2025-10-07 | 성능 최적화 섹션 개선: 메모리 관리 전략 (7.4) 추가 |
| 0.9 | 2025-10-07 | 핵심 인터페이스 보완: 파일 관리 인터페이스 추가 (8.1.10), 렌더러 인터페이스 추가 (8.1.11) |
| 0.10 | 2025-10-07 | 7.4 메모리 관리 전략 섹션을 HLD 수준으로 재작성 (구현 코드 405줄 삭제, 전략/정책 테이블 중심으로 변경, 526줄→144줄) |
| 0.11 | 2025-10-07 | 8.1.12 UI 모듈 인터페이스 추가 (MainEditorView, ToolbarManager, PageThumbnailView, TabNavigator) |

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

**참고**: 문서 저장 플로우는 로드 플로우의 역방향입니다 (4.5 참조).
- 로드: 파일 시스템 → ZIP 해제 → XML 파싱 → Domain Models
- 저장: Domain Models → XML 생성 → ZIP 압축 → 파일 시스템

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

### 4.5 문서 저장 플로우

**목적**: Document 객체를 .docx 형식으로 직렬화하여 파일 시스템에 저장

```mermaid
flowchart TD
    A[사용자 저장 요청] --> B[DocumentRepository.saveDocument]
    B --> C{Document 검증}
    C -->|실패| D[에러 처리]
    C -->|성공| E[DocumentSerializer]
    E --> F[Document → XML 변환]
    F --> G[document.xml 생성<br/>Section, Paragraph, Run]
    G --> H[DrawingML 변환<br/>DrawingElement → XML]
    H --> I[Math 변환<br/>MathElement → Office Math XML]
    I --> J[미디어 파일 추출<br/>ImageElement → media/]
    J --> K[styles.xml 생성<br/>StyleDefinitions]
    K --> L[ZIP 압축<br/>모든 XML + 미디어]
    L --> M[FileManager.write]
    M --> N[파일 시스템 저장]
    N --> O[메타데이터 업데이트<br/>modifiedAt, fileSize]
    O --> P[저장 완료]

    D --> Q[사용자 알림]
```

**플로우 단계**:

1. **저장 요청 및 검증**
   - 사용자가 저장 버튼 클릭 또는 자동 저장 트리거
   - DocumentRepository.saveDocument(document, path) 호출
   - Document 구조 검증 (순환 참조, null 체크)

2. **문서 직렬화 (DocumentSerializer)**
   - Document 객체 → .docx XML 구조로 변환
   - ISO/IEC 29500 표준 준수 확인

3. **document.xml 생성**
   - Document → Section → Paragraph → Run 계층을 XML로 변환
   - EMU 좌표를 .docx 좌표계로 변환
   - 텍스트 서식 정보 포함

4. **DrawingML 변환**
   - DrawingElement (손글씨, 도형) → DrawingML XML 형식
   - Android Path → .docx 벡터 경로 형식 변환
   - 압력 정보를 경로 너비 변화로 인코딩

5. **Office Math 변환**
   - MathElement → Office Math XML (OMML) 형식
   - LaTeX → OMML 변환 (라이브러리 활용 또는 자체 변환기)

6. **미디어 파일 추출**
   - ImageElement의 이미지를 media/ 폴더로 복사
   - 파일명: image1.png, image2.jpg 등
   - document.xml에서 rId로 참조

7. **styles.xml 생성**
   - StyleDefinitions → styles.xml 변환
   - 기본 스타일 및 명명된 스타일 포함

8. **ZIP 압축**
   - 모든 XML 파일 + media/ 폴더를 ZIP으로 압축
   - .docx 파일은 ZIP 형식 (확장자만 .docx)
   - 표준 .docx 디렉토리 구조 준수:
     ```
     [Content_Types].xml
     _rels/.rels
     word/
       document.xml
       styles.xml
       _rels/document.xml.rels
       media/
         image1.png
         image2.jpg
     ```

9. **파일 저장**
   - FileManager를 통해 파일 시스템에 쓰기
   - 임시 파일에 쓴 후 원자적 교체 (데이터 손실 방지)

10. **메타데이터 업데이트**
    - DocumentMetadata.modifiedAt 갱신
    - DocumentMetadata.fileSize 계산

11. **저장 완료 알림**
    - UI에 저장 완료 피드백
    - 에러 발생 시 사용자에게 명확한 메시지 표시

**에러 처리**:
- Document 검증 실패 → InvalidDocumentException
- 저장 공간 부족 → InsufficientStorageException
- 파일 쓰기 권한 없음 → PermissionDeniedException
- XML 직렬화 실패 → SerializationException

**성능 고려사항**:
- 대용량 문서: 백그라운드 스레드에서 직렬화 수행
- 진행률 표시: ZIP 압축 단계에서 진행률 콜백 제공
- 자동 저장: 변경 사항 추적하여 증분 저장 최적화

**연관 인터페이스**:
- DocumentRepository.saveDocument() (섹션 8.1.1)
- DocumentSerializer (미정의 - LLD에서 상세화 필요)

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

### 7.4 메모리 관리 전략
**요구사항**: 120Hz 성능 유지 및 안정성 보장

**목적**:
- 섹션 7.1의 120Hz 성능 목표 달성을 위한 메모리 최적화
- 섹션 13.3.1의 반응적 OOM 처리 이전에 선제적 메모리 관리
- 대용량 문서 및 이미지 처리 시 안정적인 메모리 사용

#### 7.4.1 메모리 예산 (Memory Budget)

**타겟 디바이스**: 8GB RAM 태블릿

**앱 최대 메모리**: 512MB
- Android 시스템은 앱당 힙 크기 제한 (디바이스별 상이, 일반적으로 256MB~512MB)
- 512MB를 안전한 최대치로 설정

**메모리 분배 전략**:
```
총 예산: 512MB
├─ 렌더링 버퍼: 150MB (3 페이지 × 50MB)
│  └─ 현재 페이지 + 이전/다음 페이지 프리로드
├─ 이미지 캐시: 200MB (LRU 캐시)
│  └─ 압축된 이미지 및 썸네일
├─ 문서 데이터: 100MB
│  └─ Document 객체, 텍스트, 벡터 경로
├─ 시스템 예비: 62MB
   └─ UI, 프레임워크, 임시 객체
```

**메모리 모니터링 정책**:

| 항목 | 값 | 설명 |
|------|-----|------|
| 최대 힙 크기 | 512MB | 앱 메모리 상한 |
| 경고 임계값 | 80% (410MB) | 예방적 정리 시작 |
| 심각 임계값 | 90% (461MB) | 긴급 정리 모드 |
| 체크 주기 | 60 프레임 (0.5초) | 렌더링 루프 통합 |
| 리스너 패턴 | 이벤트 기반 | 각 캐시 컴포넌트에 통지 |

**구현 고려사항** (상세 내용은 LLD 참조):
- Runtime.getRuntime() 활용한 힙 메모리 추적
- 메모리 압박 시 리스너를 통한 각 컴포넌트 통지
- 렌더링 프레임마다 주기적 체크로 오버헤드 최소화

#### 7.4.2 이미지 최적화 전략

**목적**: 이미지 메모리 사용량 최소화 및 렌더링 성능 향상

**최적화 정책**:

| 전략 | 목표 | 방법 | 적용 시점 |
|------|------|------|-----------|
| 자동 리사이징 | 최대 2048×2048px | 뷰포트 기반 다운샘플링 | 이미지 로드 시 |
| 압축 적용 | 85% 품질 유지 | WebP(Android 12+) 또는 JPEG | 파일 저장 시 |
| 지연 로딩 | 뷰포트 밖 최소화 | 100×100px 썸네일만 유지 | 스크롤 이벤트 |
| 샘플링 비율 계산 | 뷰포트의 2배 제한 | BitmapFactory.inSampleSize | 디코딩 전 |
| 컬러 포맷 최적화 | 메모리 50% 절감 | RGB_565 (투명도 불필요 시) | 이미지 로드 시 |

**자동 리사이징 정책**:
- 최대 해상도: 2048×2048 픽셀
- 뷰포트 크기의 2배 이상 이미지는 자동 다운샘플링
- 예: 화면이 1920×1080이면 3840×2160 이상 이미지는 축소

**지연 로딩 (Lazy Loading)**:
- 뷰포트 밖의 이미지는 썸네일만 로드 (100×100 픽셀)
- 스크롤하여 뷰포트에 진입 시 전체 해상도 로드
- 뷰포트를 벗어나면 다시 썸네일로 전환

**구현 세부사항은 LLD 참조**: 이미지 모듈 LLD에서 BitmapFactory 옵션, 압축 형식 선택 로직 등 상세 구현 명시

#### 7.4.3 렌더링 버퍼 관리

**페이지 기반 버퍼 풀 전략**:
- 현재 페이지 ± 1 페이지만 버퍼 유지 (총 3 페이지)
- 범위 밖 버퍼는 자동 제거 및 리소스 해제
- 메모리 압박 시 버퍼 할당 건너뛰기

**더블 버퍼링 크기 제한**:
- 화면 크기의 1.5배로 제한 (예: 1920×1080 화면 → 2880×1620 버퍼)
- 메모리 압박 시 싱글 버퍼로 폴백 (tearing 발생 가능하지만 안정성 우선)

**버퍼 메모리 계산 예시**:
```
화면: 1920×1080, 150 DPI
버퍼 크기: 2880×1620 (1.5배)
ARGB_8888: 4 bytes per pixel
메모리 사용: 2880 × 1620 × 4 = 18.7MB per buffer
3 페이지 버퍼: 56MB (예산 150MB 이내)
```

**버퍼 관리 정책**:

| 상황 | 동작 | 목적 |
|------|------|------|
| 페이지 전환 | 현재 ± 1 범위 밖 버퍼 제거 | 메모리 예산 준수 |
| 메모리 압박 감지 | 버퍼 할당 스킵 | OOM 방지 |
| 할당 실패 | 즉시 폴백 (싱글 버퍼) | 앱 안정성 우선 |
| 백그라운드 진입 | 모든 버퍼 해제 | 시스템 리소스 반환 |

**구현 세부사항은 LLD 참조**: 렌더링 모듈 LLD에서 PageBufferPool 클래스 구현 상세화

#### 7.4.4 벡터 경로 최적화

**Douglas-Peucker 간소화 전략**:
- 목적: 손글씨 경로 점 개수 축소
- 목표: 시각적 차이 < 1px 유지
- 알고리즘: Douglas-Peucker (재귀적 선분 단순화)

**적응적 간소화 정책**:

| 줌 레벨 | Epsilon 값 | 설명 |
|---------|-----------|------|
| < 0.5x | 2.0px | 많이 축소됨 → 세밀함 불필요 |
| 0.5x ~ 1.0x | 1.0px | 보통 줌 레벨 |
| > 1.0x | 0.5px | 확대됨 → 세밀함 유지 |

**경로 렌더링 캐싱 전략**:
- LRU 캐시 100개 제한
- 자주 렌더링되는 경로의 비트맵 결과 저장
- 캐시 히트 시 재계산 비용 제거 → 프레임 타이밍 안정화

**메모리 트레이드오프**:
- 경로 간소화: 메모리 절감 vs 시각적 품질 유지
- 캐시 저장: 메모리 사용 vs 렌더링 속도 향상
- 줌 레벨별 적응적 조정으로 균형 확보

**구현 세부사항은 LLD 참조**: 손글씨 모듈 LLD에서 PathSimplifier, PathRenderCache 클래스 구현

#### 7.4.5 캐시 관리 정책

**통합 캐시 전략**:

| 캐시 종류 | 최대 크기 | 정리 방식 | 압박 시 대응 |
|----------|----------|-----------|--------------|
| 이미지 캐시 | 200MB | LRU | 50% 축소 (100MB) |
| 페이지 버퍼 | 150MB (3 페이지) | 현재 ± 1 유지 | 현재 페이지만 유지 |
| 경로 렌더링 캐시 | 100개 제한 | LRU | 전체 삭제 |
| 폰트 캐시 | 제한 없음 | 30초 미사용 | 전체 해제 |

**이미지 캐시 (LRU)**:
- 최대 200MB 제한, 초과 시 가장 오래된 항목부터 제거
- 메모리 압박 시 50% 축소 (100MB로)
- 심각 압박 시 전체 삭제

**렌더링 캐시**:
- 최근 3 페이지의 렌더링 결과만 캐시
- 페이지 전환 시 오래된 캐시 자동 삭제

**폰트 캐시**:
- 현재 사용 중인 폰트만 메모리 유지
- 30초간 미사용 폰트는 메모리 해제 후 필요 시 파일에서 재로드
- 메모리 압박 시 전체 정리

**캐시 일관성 보장**:
- 각 캐시는 독립적으로 LRU 정책 적용
- MemoryCleanupListener를 통해 중앙 메모리 모니터와 통합
- 캐시 간 우선순위: 이미지 > 렌더링 > 폰트 순으로 정리

**구현 세부사항은 LLD 참조**: 각 모듈 LLD에서 캐시 구현 클래스 상세화 (ImageMemoryCache, FontCache 등)

#### 7.4.6 메모리 모니터링 및 자동 정리

**Android 시스템 통합**:
- ComponentCallbacks2.onTrimMemory() 콜백 활용
- 시스템 메모리 이벤트에 반응하여 적극적 정리
- 백그라운드 진입 시 UI 관련 캐시 전체 해제

**메모리 압박 레벨별 대응 전략**:

```mermaid
flowchart TD
    A[메모리 사용률 체크] --> B{사용률 판단}
    B -->|< 70%| C[정상 동작]
    B -->|70-80%| D[예방적 정리]
    B -->|80-90%| E[적극적 정리]
    B -->|> 90%| F[긴급 정리]

    D --> D1[미사용 폰트 정리]
    D --> D2[오래된 버퍼 해제]

    E --> E1[이미지 캐시 50% 축소]
    E --> E2[페이지 버퍼 축소]
    E --> E3[경로 캐시 정리]

    F --> F1[모든 캐시 삭제]
    F --> F2[GC 요청]
    F --> F3[저해상도 모드 전환]
```

**자동 정리 정책 요약**:

| 메모리 사용률 | 레벨 | 대응 조치 | 목적 |
|--------------|------|-----------|------|
| < 70% | 정상 | 없음 | 일반 동작 유지 |
| 70-80% | 예방 | 미사용 폰트 정리, 오래된 버퍼 해제 | 압박 방지 |
| 80-90% | 경고 | 이미지 캐시 50%, 페이지 버퍼 축소 | 메모리 확보 |
| > 90% | 심각 | 모든 캐시 삭제, GC 요청, 저해상도 모드 | OOM 방지 |
| 시스템 이벤트 | - | onTrimMemory() 레벨별 대응 | 시스템 협력 |

**실시간 메모리 추적**:
- 렌더링 루프에서 주기적 체크 (60프레임마다, 약 0.5초)
- 프레임 카운트 기반 간격 조정으로 오버헤드 최소화
- 압박 감지 시 즉시 리스너 통지

**시스템 이벤트 통합**:
- TRIM_MEMORY_UI_HIDDEN: 렌더링 캐시 전체 삭제
- TRIM_MEMORY_RUNNING_MODERATE/LOW: 이미지 캐시 50% 축소
- TRIM_MEMORY_RUNNING_CRITICAL: 모든 캐시 삭제 + 명시적 GC

**구현 세부사항은 LLD 참조**: MemoryMonitor, MemoryCleanupListener 인터페이스 및 각 모듈의 리스너 구현

#### 7.4.7 120Hz 성능 목표와의 연계

**메모리 관리가 성능에 미치는 영향**:

| 메모리 전략 | 성능 기여 | 메커니즘 |
|------------|----------|----------|
| 메모리 예산 준수 | GC 빈도 감소 | 힙 압박 최소화 → GC pause 감소 → 프레임 드랍 방지 |
| 이미지/경로 캐시 | 재렌더링 비용 절감 | 캐시 히트 시 계산 생략 → 120Hz 유지 |
| 버퍼 풀 관리 | 일관된 프레임 타이밍 | 비트맵 할당 오버헤드 제거 → 예측 가능한 성능 |
| 벡터 경로 간소화 | 렌더링 속도 향상 | 점 개수 축소 → Canvas.drawPath() 시간 단축 |

**성능 벤치마크 목표**:
```
120Hz 유지 조건 (프레임당 8.3ms 예산):
- GC pause < 8ms
- 이미지 로드 < 16ms (2 프레임)
- 페이지 버퍼 할당 < 4ms (캐시 히트 시 0ms)
- 벡터 경로 렌더링 < 6ms
```

**메모리 관리 품질 지표**:
- 메모리 사용률 평균 < 70%
- 메모리 압박 이벤트 < 분당 1회
- OOM 발생률 < 0.1% (섹션 13.3.1 폴백 메커니즘)
- GC로 인한 프레임 드랍 < 1% (120Hz 기준)

**성능 모니터링**:
- 메모리 사용률 실시간 추적
- GC 이벤트 로깅 및 분석
- 프레임 타이밍 측정 (systrace, perfetto 활용)
- 메모리 누수 감지 (LeakCanary 등)

**연관 섹션**:
- 7.1: 120Hz 성능 목표
- 13.3.1: OOM 에러 처리 및 폴백 메커니즘

---

## 8. 인터페이스 설계

### 8.1 핵심 모듈 인터페이스

#### 8.1.1 문서 관리 모듈 (DocumentRepository)

**책임**: 문서 파일 CRUD 및 메타데이터 관리

```kotlin
interface DocumentRepository {
    /**
     * 새 문서 생성
     * @return 빈 Document 객체
     */
    suspend fun createDocument(): Document

    /**
     * 파일에서 문서 로드
     * @param path 문서 파일 경로
     * @return 로드된 Document 객체
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws InvalidDocumentException 파일 형식이 올바르지 않은 경우
     */
    suspend fun loadDocument(path: String): Document

    /**
     * 문서를 파일로 저장
     * @param document 저장할 Document 객체
     * @param path 저장 경로
     * @throws IOException 저장 실패 시
     */
    suspend fun saveDocument(document: Document, path: String)

    /**
     * 문서 파일 삭제
     * @param path 삭제할 파일 경로
     */
    suspend fun deleteDocument(path: String)

    /**
     * 문서 메타데이터 조회
     * @param path 문서 파일 경로
     * @return 문서 메타데이터
     */
    suspend fun getDocumentMetadata(path: String): DocumentMetadata

    /**
     * 디렉터리 내 문서 목록 조회
     * @param directory 검색할 디렉터리 경로
     * @return 문서 정보 리스트
     */
    suspend fun listDocuments(directory: String): List<DocumentInfo>
}

/**
 * 문서 메타데이터
 */
data class DocumentMetadata(
    val path: String,
    val title: String,
    val createdAt: Long,
    val modifiedAt: Long,
    val fileSize: Long
)

/**
 * 문서 목록 정보
 */
data class DocumentInfo(
    val path: String,
    val title: String,
    val modifiedAt: Long
)
```

#### 8.1.2 텍스트 편집 모듈 (TextEditorEngine)

**책임**: 텍스트 편집, 서식 적용, 커서 및 선택 영역 관리

**중요 변경 사항**: `position: Int` → `DocumentPosition` 타입으로 변경하여 문서 구조와 직접 연결

```kotlin
interface TextEditorEngine {
    // === 커서 관리 ===

    /**
     * 커서 위치 설정
     * @param position 문서 내 위치 (Section, Paragraph, Run, 오프셋 포함)
     */
    fun setCursor(position: DocumentPosition)

    /**
     * 현재 커서 위치 조회
     * @return 현재 커서 위치
     */
    fun getCursor(): DocumentPosition

    /**
     * 커서 이동
     * @param direction 이동 방향
     * @param offset 이동 거리 (문자 단위)
     */
    fun moveCursor(direction: CursorDirection, offset: Int)

    // === 텍스트 편집 ===

    /**
     * 현재 커서 위치에 텍스트 삽입
     * @param text 삽입할 텍스트
     */
    fun insertText(text: String)

    /**
     * 특정 위치에 텍스트 삽입
     * @param position 삽입 위치
     * @param text 삽입할 텍스트
     */
    fun insertTextAt(position: DocumentPosition, text: String)

    /**
     * 텍스트 범위 삭제
     * @param start 시작 위치
     * @param end 종료 위치
     */
    fun deleteText(start: DocumentPosition, end: DocumentPosition)

    /**
     * 텍스트 범위 교체
     * @param start 시작 위치
     * @param end 종료 위치
     * @param newText 새 텍스트
     */
    fun replaceText(start: DocumentPosition, end: DocumentPosition, newText: String)

    // === 서식 적용 ===

    /**
     * 텍스트 범위에 서식 적용
     * @param start 시작 위치
     * @param end 종료 위치
     * @param format 적용할 서식
     */
    fun applyFormat(start: DocumentPosition, end: DocumentPosition, format: TextFormat)

    /**
     * 특정 위치의 서식 조회
     * @param position 조회할 위치
     * @return 해당 위치의 텍스트 서식
     */
    fun getFormatAt(position: DocumentPosition): TextFormat

    // === 선택 영역 관리 ===

    /**
     * 텍스트 선택 영역 설정
     * @param start 선택 시작 위치
     * @param end 선택 종료 위치
     */
    fun setSelection(start: DocumentPosition, end: DocumentPosition)

    /**
     * 현재 선택 영역 조회
     * @return 선택 영역 (없으면 null)
     */
    fun getSelection(): TextSelection?

    /**
     * 선택 영역 해제
     */
    fun clearSelection()

    // === 문서 조회 ===

    /**
     * 현재 편집 중인 문서 조회
     * @return Document 객체
     */
    fun getDocument(): Document

    // === 실행 취소/재실행 ===

    /**
     * 마지막 작업 실행 취소
     * @return 실행 취소 성공 여부
     */
    fun undo(): Boolean

    /**
     * 실행 취소한 작업 재실행
     * @return 재실행 성공 여부
     */
    fun redo(): Boolean
}

/**
 * 커서 이동 방향
 */
enum class CursorDirection {
    LEFT,              // 왼쪽으로 1문자
    RIGHT,             // 오른쪽으로 1문자
    UP,                // 위 줄로
    DOWN,              // 아래 줄로
    LINE_START,        // 줄 시작
    LINE_END,          // 줄 끝
    PARAGRAPH_START,   // 단락 시작
    PARAGRAPH_END      // 단락 끝
}

/**
 * 텍스트 선택 영역
 */
data class TextSelection(
    val start: DocumentPosition,
    val end: DocumentPosition
)

/**
 * 텍스트 서식
 */
data class TextFormat(
    val fontFamily: String = "맑은 고딕",
    val fontSize: Float = 11f,  // 포인트 단위
    val color: Int = 0xFF000000.toInt(),
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false
)
```

#### 8.1.3 손글씨 모듈 (StrokeEngine)

**책임**: 손글씨 스트로크 생성, 펜 도구 관리

**중요 개선 사항**: `startStroke()`에 `targetParagraph` 파라미터 추가, 좌표 이름 명시화 (EMU 단위)

```kotlin
interface StrokeEngine {
    /**
     * 스트로크 시작 (문서 EMU 좌표계)
     * @param documentX_EMU 문서 X 좌표 (EMU 단위)
     * @param documentY_EMU 문서 Y 좌표 (EMU 단위)
     * @param pressure 필압 (0.0~1.0)
     * @param targetParagraph 스트로크가 속할 단락
     */
    fun startStroke(
        documentX_EMU: Int,
        documentY_EMU: Int,
        pressure: Float,
        targetParagraph: Paragraph
    )

    /**
     * 스트로크 계속 (터치 이동 시 호출)
     * @param documentX_EMU 문서 X 좌표 (EMU)
     * @param documentY_EMU 문서 Y 좌표 (EMU)
     * @param pressure 필압 (0.0~1.0)
     */
    fun continueStroke(
        documentX_EMU: Int,
        documentY_EMU: Int,
        pressure: Float
    )

    /**
     * 스트로크 종료 (터치 업 시 호출)
     * @return 생성된 DrawingElement (문서에 자동 추가됨)
     */
    fun endStroke(): DrawingElement

    // === 펜 도구 관리 ===

    /**
     * 펜 종류 설정
     * @param penType 펜 종류 (기본, 필압 감지, 형광펜)
     */
    fun setPenType(penType: PenType)

    /**
     * 현재 펜 종류 조회
     * @return 현재 설정된 펜 종류
     */
    fun getPenType(): PenType

    /**
     * 펜 색상 설정
     * @param color ARGB 색상 값
     */
    fun setPenColor(color: Int)

    /**
     * 펜 두께 설정
     * @param width 펜 두께 (EMU 단위)
     */
    fun setPenWidth(width: Float)

    // === 스트로크 편집 ===

    /**
     * 스트로크 삭제
     * @param drawingElement 삭제할 DrawingElement
     */
    fun deleteStroke(drawingElement: DrawingElement)

    /**
     * 스트로크 변형 (이동, 크기 조절, 회전)
     * @param drawingElement 변형할 DrawingElement
     * @param transform 변형 행렬
     */
    fun transformStroke(drawingElement: DrawingElement, transform: Matrix)
}

/**
 * 펜 종류
 */
enum class PenType {
    BASIC,           // 기본 펜 (균일한 두께)
    PRESSURE,        // 필압 감지 펜 (가변 두께)
    HIGHLIGHTER      // 형광펜 (반투명)
}
```

#### 8.1.4 도형 모듈 (ShapeEngine)

**책임**: 도형 생성, 변형, 스타일 관리

```kotlin
interface ShapeEngine {
    /**
     * 도형 생성
     * @param type 도형 종류
     * @param bounds 도형 영역 (문서 EMU 좌표)
     * @param targetParagraph 도형이 속할 단락
     * @return 생성된 Shape 객체
     */
    fun createShape(
        type: ShapeType,
        bounds: RectEMU,
        targetParagraph: Paragraph
    ): Shape

    /**
     * 도형 변형 (이동, 크기 조절, 회전)
     * @param shape 변형할 도형
     * @param transform 변형 행렬
     */
    fun transformShape(shape: Shape, transform: Matrix)

    /**
     * 도형 삭제
     * @param shape 삭제할 도형
     */
    fun deleteShape(shape: Shape)

    /**
     * 도형 스타일 설정
     * @param shape 스타일을 적용할 도형
     * @param style 도형 스타일 (선 색상, 두께, 채우기 등)
     */
    fun setShapeStyle(shape: Shape, style: ShapeStyle)

    /**
     * 도형 스타일 조회
     * @param shape 조회할 도형
     * @return 현재 도형 스타일
     */
    fun getShapeStyle(shape: Shape): ShapeStyle
}

/**
 * 도형 종류
 */
enum class ShapeType {
    LINE,          // 직선
    POLYLINE,      // 꺾은선
    POLYGON,       // 다각형 (닫힌 경로)
    RECTANGLE,     // 사각형
    ELLIPSE,       // 타원
    ARROW,         // 화살표
    TEXT_BOX       // 텍스트 상자
}

/**
 * 도형 스타일
 */
data class ShapeStyle(
    val strokeColor: Int,              // 선 색상 (ARGB)
    val strokeWidth: Float,            // 선 두께 (EMU)
    val fillColor: Int? = null,        // 채우기 색상 (null이면 투명)
    val dashPattern: FloatArray? = null // 점선 패턴 (null이면 실선)
)
```

#### 8.1.5 이미지 모듈 (ImageEngine)

**책임**: 이미지 삽입, 변형, 로드 및 캐싱

```kotlin
interface ImageEngine {
    /**
     * 이미지 삽입
     * @param paragraph 이미지가 속할 단락
     * @param imageUri 이미지 URI (파일 또는 content URI)
     * @param position 삽입 위치 (문서 좌표)
     * @return 생성된 ImageElement
     * @throws IOException 이미지 로드 실패 시
     */
    suspend fun insertImage(
        paragraph: Paragraph,
        imageUri: Uri,
        position: DocumentCoordinate
    ): ImageElement

    /**
     * 이미지 변형 (이동, 크기 조절, 회전)
     * @param image 변형할 이미지 요소
     * @param transform 변형 행렬
     */
    fun transformImage(image: ImageElement, transform: Matrix)

    /**
     * 이미지 자르기
     * @param image 자를 이미지 요소
     * @param cropRect 자르기 영역 (이미지 좌표계, 픽셀 단위)
     */
    fun cropImage(image: ImageElement, cropRect: Rect)

    /**
     * 이미지 삭제
     * @param image 삭제할 이미지 요소
     */
    fun deleteImage(image: ImageElement)

    /**
     * 이미지 로드 및 캐싱
     * @param imageUri 이미지 URI
     * @return 로드된 Bitmap
     * @throws IOException 이미지 로드 실패 시
     */
    suspend fun loadImage(imageUri: Uri): Bitmap

    /**
     * 이미지 캐시 지우기
     */
    fun clearCache()
}
```

#### 8.1.6 수식 모듈 (FormulaEngine)

**책임**: LaTeX 파싱 및 수식 렌더링

```kotlin
interface FormulaEngine {
    /**
     * LaTeX 문자열 파싱 및 유효성 검사
     * @param latex LaTeX 문자열
     * @return 수식 요소 (파싱 실패 시 null)
     */
    fun parseLatex(latex: String): MathElement?

    /**
     * 수식 렌더링
     * @param mathElement 렌더링할 수식 요소
     * @return 렌더링된 Bitmap
     */
    fun renderFormula(mathElement: MathElement): Bitmap

    /**
     * 수식 삽입
     * @param paragraph 수식이 속할 단락
     * @param latex LaTeX 문자열
     * @param isInline 인라인 수식 여부 (false = 블록 수식)
     * @return 생성된 수식 요소 (파싱 실패 시 null)
     */
    fun insertFormula(
        paragraph: Paragraph,
        latex: String,
        isInline: Boolean
    ): MathElement?

    /**
     * 수식 수정
     * @param mathElement 수정할 수식 요소
     * @param newLatex 새 LaTeX 문자열
     * @return 수정 성공 여부
     */
    fun updateFormula(mathElement: MathElement, newLatex: String): Boolean

    /**
     * 수식 삭제
     * @param mathElement 삭제할 수식 요소
     */
    fun deleteFormula(mathElement: MathElement)

    /**
     * LaTeX 문법 유효성 검사
     * @param latex 검사할 LaTeX 문자열
     * @return 유효 여부
     */
    fun validateLatex(latex: String): Boolean

    /**
     * 수식 크기 계산
     * @param mathElement 계산할 수식 요소
     * @return 수식의 화면 크기 (EMU)
     */
    fun calculateFormulaSize(mathElement: MathElement): RectEMU
}
```

#### 8.1.7 레이아웃 모듈 (LayoutEngine, PositionCalculator)

**LayoutEngine - 책임**: 레이아웃 계산 및 무효화 관리

**중요**: 4.2, 4.3 데이터 흐름에서 사용되는 핵심 인터페이스

```kotlin
interface LayoutEngine {
    /**
     * 단락 레이아웃 무효화 및 재계산 요청
     * 텍스트/손글씨/도형 추가/삭제 시 호출하여 레이아웃 재계산 트리거
     * @param paragraph 변경된 단락
     */
    fun invalidate(paragraph: Paragraph)

    /**
     * 섹션 전체 레이아웃 무효화
     * 섹션 설정 변경(페이지 크기, 여백 등) 시 호출
     * @param section 변경된 섹션
     */
    fun invalidate(section: Section)

    /**
     * 문서 전체 레이아웃 계산
     * 문서 로드 후 최초 1회 호출
     * @param document 계산할 문서
     */
    fun calculateLayout(document: Document)

    /**
     * 특정 단락의 화면 영역 반환
     * @param paragraph 조회할 단락
     * @return 문서 좌표계 기준 영역 (EMU)
     */
    fun getParagraphBounds(paragraph: Paragraph): RectEMU

    /**
     * 특정 Run의 화면 영역 반환
     * @param run 조회할 Run
     * @return 문서 좌표계 기준 영역 (EMU)
     */
    fun getRunBounds(run: Run): RectEMU

    /**
     * 레이아웃 계산 완료 여부 확인
     * @return 레이아웃 유효 여부 (무효화된 경우 false)
     */
    fun isLayoutValid(): Boolean

    /**
     * 특정 위치가 속한 페이지 번호 계산
     * @param documentY_EMU 문서 Y 좌표 (EMU)
     * @return 페이지 번호 (1부터 시작)
     */
    fun getPageNumber(documentY_EMU: Int): Int
}
```

**PositionCalculator - 책임**: 좌표 변환 및 위치 매핑 (기존 인터페이스 유지)**

```kotlin
interface PositionCalculator {
    /**
     * 화면 좌표에서 문서 요소 찾기 (Hit Test)
     * 텍스트 입력 시 터치 위치로 커서 설정에 사용
     * @param screenX 화면 픽셀 X 좌표
     * @param screenY 화면 픽셀 Y 좌표
     * @return 문서 위치 정보 (Section, Paragraph, Run, 로컬 오프셋)
     */
    fun hitTest(screenX: Float, screenY: Float): DocumentPosition

    /**
     * 화면 좌표를 문서 EMU 좌표로 변환
     * 손글씨/도형 입력 시 터치 좌표를 문서 좌표로 변환에 사용
     * @param screenX 화면 픽셀 X 좌표
     * @param screenY 화면 픽셀 Y 좌표
     * @return EMU 좌표 + 소속 Section/Paragraph
     */
    fun screenToDocument(screenX: Float, screenY: Float): DocumentCoordinate

    /**
     * 문서 EMU 좌표를 화면 픽셀 좌표로 변환
     * 렌더링 시 문서 요소의 화면 위치 계산에 사용
     * @param documentX EMU X 좌표
     * @param documentY EMU Y 좌표
     * @return 화면 픽셀 좌표
     */
    fun documentToScreen(documentX: Int, documentY: Int): ScreenCoordinate
}
```

#### 8.1.8 렌더링 모듈 (RenderingEngine, LayerManager, ViewportManager)

**RenderingEngine - 책임**: 문서 렌더링 총괄

```kotlin
interface RenderingEngine {
    /**
     * 렌더링할 문서 설정
     * @param document 렌더링 대상 문서
     */
    fun setDocument(document: Document)

    /**
     * 화면 렌더링 수행
     * @param viewport 화면 영역 (픽셀 좌표)
     * @param zoomLevel 확대/축소 비율 (1.0 = 100%)
     */
    fun render(viewport: Rect, zoomLevel: Float)

    /**
     * 부분 영역 무효화 (다시 그리기 필요)
     * 특정 영역만 변경된 경우 성능 최적화를 위해 사용
     * @param region 무효화할 영역 (픽셀 좌표)
     */
    fun invalidate(region: Rect)

    /**
     * 전체 화면 무효화
     * 문서 전체 변경 또는 줌/패닝 시 호출
     */
    fun invalidateAll()

    /**
     * 레이어 관리자 조회
     * @return LayerManager 인스턴스
     */
    fun getLayerManager(): LayerManager

    /**
     * 뷰포트 관리자 조회
     * @return ViewportManager 인스턴스
     */
    fun getViewportManager(): ViewportManager

    /**
     * 렌더링 성능 통계 조회 (디버그 용도)
     * @return FPS, 렌더링 시간 등의 통계 정보
     */
    fun getRenderingStats(): RenderingStats
}

/**
 * 렌더링 통계 정보
 */
data class RenderingStats(
    val fps: Float,                // 초당 프레임 수
    val averageRenderTime: Long,   // 평균 렌더링 시간 (밀리초)
    val invalidatedRegions: Int    // 무효화된 영역 수
)
```

**LayerManager - 책임**: 렌더링 레이어 순서 관리

```kotlin
interface LayerManager {
    /**
     * 레이어 추가
     * @param layer 추가할 레이어
     */
    fun addLayer(layer: RenderLayer)

    /**
     * 레이어 제거
     * @param layer 제거할 레이어
     */
    fun removeLayer(layer: RenderLayer)

    /**
     * 레이어 순서 설정
     * @param order 레이어 순서 리스트 (앞쪽이 아래, 뒤쪽이 위)
     */
    fun setLayerOrder(order: List<RenderLayer>)

    /**
     * 현재 레이어 순서 조회
     * @return 레이어 순서 리스트
     */
    fun getLayerOrder(): List<RenderLayer>

    /**
     * 특정 레이어 표시/숨김 설정
     * @param layer 대상 레이어
     * @param visible 표시 여부
     */
    fun setLayerVisibility(layer: RenderLayer, visible: Boolean)
}

/**
 * 렌더링 레이어 종류
 */
enum class RenderLayer {
    TEXT,          // 텍스트 레이어 (가장 아래)
    HANDWRITING,   // 손글씨 레이어
    SHAPE,         // 도형 레이어
    IMAGE,         // 이미지 레이어
    FORMULA        // 수식 레이어 (가장 위)
}
```

**ViewportManager - 책임**: 화면 영역 및 줌/패닝 관리

```kotlin
interface ViewportManager {
    /**
     * 줌 레벨 설정
     * @param level 줌 레벨 (0.5 = 50%, 1.0 = 100%, 2.0 = 200%)
     */
    fun setZoom(level: Float)

    /**
     * 현재 줌 레벨 조회
     * @return 줌 레벨
     */
    fun getZoom(): Float

    /**
     * 화면 이동 (패닝)
     * @param dx X축 이동 거리 (픽셀)
     * @param dy Y축 이동 거리 (픽셀)
     */
    fun pan(dx: Float, dy: Float)

    /**
     * 현재 뷰포트 영역 조회
     * @return 화면 영역 (픽셀 좌표)
     */
    fun getViewport(): Rect

    /**
     * 특정 문서 위치로 스크롤
     * @param documentY_EMU 이동할 문서 Y 좌표 (EMU)
     * @param animated 애니메이션 적용 여부
     */
    fun scrollTo(documentY_EMU: Int, animated: Boolean = true)

    /**
     * 특정 단락이 화면에 보이도록 스크롤
     * @param paragraph 표시할 단락
     */
    fun scrollToParagraph(paragraph: Paragraph)
}
```

#### 8.1.9 이벤트 및 상태 관리

**목적**: 문서 변경, 렌더링 상태, 커서 위치 등의 이벤트를 모듈 간 전파하여 UI 갱신 및 동기화 유지

**핵심 설계 원칙**:
- 반응형 프로그래밍: Kotlin Flow 기반 상태 스트림
- 느슨한 결합: Observer 패턴으로 모듈 간 의존성 최소화
- 타입 안전성: sealed class 기반 이벤트 타입
- 성능: 변경된 부분만 전파 (델타 이벤트)

---

**DocumentChangeListener - 문서 변경 이벤트**

```kotlin
/**
 * 문서 변경 이벤트 리스너
 * TextEditor, Handwriting, Shape 모듈이 문서 변경 시 이벤트 발생
 */
interface DocumentChangeListener {
    /**
     * 단락 추가 이벤트
     * @param paragraph 추가된 단락
     * @param index 삽입 위치 (Section 내)
     */
    fun onParagraphAdded(paragraph: Paragraph, index: Int)

    /**
     * 단락 삭제 이벤트
     * @param paragraph 삭제된 단락
     */
    fun onParagraphRemoved(paragraph: Paragraph)

    /**
     * 단락 내용 변경 이벤트 (텍스트/손글씨/도형 추가/삭제)
     * @param paragraph 변경된 단락
     * @param changeType 변경 유형
     */
    fun onParagraphContentChanged(paragraph: Paragraph, changeType: ContentChangeType)

    /**
     * 섹션 설정 변경 이벤트 (페이지 크기, 여백 등)
     * @param section 변경된 섹션
     */
    fun onSectionSettingsChanged(section: Section)

    /**
     * 문서 전체 로드 완료 이벤트
     * @param document 로드된 문서
     */
    fun onDocumentLoaded(document: Document)
}

/**
 * 문서 내용 변경 유형
 */
sealed class ContentChangeType {
    data class TextInserted(val run: Run, val offset: Int, val length: Int) : ContentChangeType()
    data class TextDeleted(val run: Run, val offset: Int, val length: Int) : ContentChangeType()
    data class FormatChanged(val run: Run, val format: TextFormat) : ContentChangeType()
    data class DrawingAdded(val element: DrawingElement) : ContentChangeType()
    data class DrawingRemoved(val element: DrawingElement) : ContentChangeType()
    data class ImageAdded(val element: ImageElement) : ContentChangeType()
    data class ImageRemoved(val element: ImageElement) : ContentChangeType()
    data class MathAdded(val element: MathElement) : ContentChangeType()
    data class MathRemoved(val element: MathElement) : ContentChangeType()
}
```

---

**RenderingStateFlow - 렌더링 상태 스트림**

```kotlin
/**
 * 렌더링 상태 Flow
 * RenderingEngine이 상태 변경 시 emit
 */
interface RenderingStateFlow {
    /**
     * 렌더링 상태 Flow
     * UI에서 collect하여 진행률 표시 등에 활용
     */
    val renderingState: StateFlow<RenderingState>

    /**
     * 렌더링 시작
     */
    fun startRendering()

    /**
     * 렌더링 완료
     */
    fun finishRendering()

    /**
     * 렌더링 에러
     * @param error 에러 정보
     */
    fun errorRendering(error: RenderingException)
}

/**
 * 렌더링 상태
 */
sealed class RenderingState {
    object Idle : RenderingState()
    data class Rendering(val progress: Float) : RenderingState()
    object Completed : RenderingState()
    data class Error(val exception: RenderingException) : RenderingState()
}
```

---

**DocumentStateFlow - 문서 상태 스트림**

```kotlin
/**
 * 문서 상태 Flow
 * DocumentRepository가 문서 로드/저장 상태 emit
 */
interface DocumentStateFlow {
    /**
     * 문서 상태 Flow
     */
    val documentState: StateFlow<DocumentState>

    /**
     * 로드 시작
     */
    fun startLoading(path: String)

    /**
     * 로드 완료
     */
    fun finishLoading(document: Document)

    /**
     * 저장 시작
     */
    fun startSaving(path: String)

    /**
     * 저장 완료
     */
    fun finishSaving()

    /**
     * 에러 발생
     */
    fun error(exception: DocunoteException)
}

/**
 * 문서 상태
 */
sealed class DocumentState {
    object Idle : DocumentState()
    data class Loading(val path: String, val progress: Float = 0f) : DocumentState()
    data class Loaded(val document: Document) : DocumentState()
    data class Saving(val path: String, val progress: Float = 0f) : DocumentState()
    object Saved : DocumentState()
    data class Error(val exception: DocunoteException) : DocumentState()
}
```

---

**CursorPositionFlow - 커서 위치 스트림**

```kotlin
/**
 * 커서 위치 변경 Flow
 * TextEditorEngine이 커서 이동 시 emit
 */
interface CursorPositionFlow {
    /**
     * 커서 위치 Flow
     * UI에서 커서 렌더링에 활용
     */
    val cursorPosition: StateFlow<DocumentPosition?>

    /**
     * 선택 영역 Flow
     */
    val selection: StateFlow<TextSelection?>

    /**
     * 커서 위치 업데이트
     */
    fun updateCursor(position: DocumentPosition)

    /**
     * 선택 영역 업데이트
     */
    fun updateSelection(selection: TextSelection?)
}
```

---

**LayoutInvalidationListener - 레이아웃 무효화 이벤트**

```kotlin
/**
 * 레이아웃 무효화 이벤트 리스너
 * LayoutEngine이 레이아웃 재계산 완료 시 알림
 */
interface LayoutInvalidationListener {
    /**
     * 단락 레이아웃 재계산 완료
     * @param paragraph 재계산된 단락
     * @param newBounds 새 영역 (EMU)
     */
    fun onParagraphLayoutUpdated(paragraph: Paragraph, newBounds: RectEMU)

    /**
     * 섹션 레이아웃 재계산 완료
     * @param section 재계산된 섹션
     */
    fun onSectionLayoutUpdated(section: Section)

    /**
     * 문서 전체 레이아웃 재계산 완료
     * @param document 재계산된 문서
     */
    fun onDocumentLayoutUpdated(document: Document)
}
```

---

**이벤트 시스템 아키텍처**

```mermaid
flowchart LR
    subgraph Producers[이벤트 생성자]
        TE[TextEditorEngine]
        HW[StrokeEngine]
        SH[ShapeEngine]
        DR[DocumentRepository]
        LE[LayoutEngine]
    end

    subgraph EventBus[이벤트 버스]
        DCL[DocumentChangeListener]
        RSF[RenderingStateFlow]
        DSF[DocumentStateFlow]
        CPF[CursorPositionFlow]
        LIL[LayoutInvalidationListener]
    end

    subgraph Consumers[이벤트 소비자]
        RE[RenderingEngine]
        UI[UI Layer]
        VM[ViewModel]
    end

    TE -->|문서 변경| DCL
    TE -->|커서 이동| CPF
    HW -->|문서 변경| DCL
    SH -->|문서 변경| DCL
    DR -->|로드/저장 상태| DSF
    LE -->|레이아웃 재계산| LIL

    DCL -->|변경 알림| RE
    DCL -->|변경 알림| VM
    RSF -->|렌더링 상태| UI
    DSF -->|문서 상태| UI
    CPF -->|커서 위치| UI
    LIL -->|레이아웃 갱신| RE
```

---

**사용 시나리오 예시**

**시나리오 1: 텍스트 입력 시 이벤트 흐름**
```kotlin
// 1. TextEditorEngine: 텍스트 삽입
fun insertText(text: String) {
    val run = currentParagraph.getCurrentRun()
    run.insertText(cursorOffset, text)

    // 2. 문서 변경 이벤트 발생
    documentChangeListener.onParagraphContentChanged(
        currentParagraph,
        ContentChangeType.TextInserted(run, cursorOffset, text.length)
    )

    // 3. 커서 위치 업데이트
    cursorPosition.updateCursor(newPosition)

    // 4. 레이아웃 무효화 요청
    layoutEngine.invalidate(currentParagraph)
}

// 5. LayoutEngine: 레이아웃 재계산 후 이벤트 발생
private fun recalculateLayout(paragraph: Paragraph) {
    val newBounds = calculateBounds(paragraph)
    layoutInvalidationListener.onParagraphLayoutUpdated(paragraph, newBounds)
}

// 6. RenderingEngine: 레이아웃 변경 감지 후 렌더링
private val layoutListener = object : LayoutInvalidationListener {
    override fun onParagraphLayoutUpdated(paragraph: Paragraph, newBounds: RectEMU) {
        invalidate(documentToScreen(newBounds))
        render()
    }
}
```

**시나리오 2: 문서 로드 시 상태 전파**
```kotlin
// ViewModel
viewModelScope.launch {
    documentRepository.documentState.collect { state ->
        when (state) {
            is DocumentState.Loading -> showLoadingProgress(state.progress)
            is DocumentState.Loaded -> {
                renderingEngine.setDocument(state.document)
                hideLoadingProgress()
            }
            is DocumentState.Error -> showErrorDialog(state.exception)
        }
    }
}
```

---

**구현 가이드라인**:

1. **이벤트 발생 시점**:
   - 문서 변경: 변경 직후 즉시 발생
   - 레이아웃 재계산: 계산 완료 후 발생
   - 상태 변경: 상태 전환 시 즉시 emit

2. **성능 최적화**:
   - 연속적인 변경은 debounce 적용 (예: 타이핑 시 100ms)
   - 대량 변경은 배치 이벤트로 통합
   - 불필요한 이벤트 필터링 (distinctUntilChanged)

3. **에러 처리**:
   - 이벤트 처리 중 예외 발생 시 앱 크래시 방지
   - 에러 로깅 및 사용자 알림

4. **테스트**:
   - Flow turbine 라이브러리로 Flow 테스트
   - 이벤트 순서 및 타이밍 검증

#### 8.1.10 파일 관리 인터페이스

**목적**: .docx 파일의 저장/로드를 위한 핵심 파일 I/O 및 직렬화 인터페이스 정의

**설계 배경**:
- Document Management Module의 핵심 컴포넌트 (섹션 3.2.1)
- 문서 로드 플로우(4.1)와 저장 플로우(4.5)에서 사용
- ISO/IEC 29500 표준 준수를 위한 직렬화/역직렬화 담당
- DocumentRepository (8.1.1)가 내부적으로 이 인터페이스들을 사용

---

**FileManager - 파일 시스템 I/O**

```kotlin
/**
 * 파일 시스템 기본 입출력 인터페이스
 *
 * 책임:
 * - 안드로이드 Storage Access Framework를 통한 파일 읽기/쓰기
 * - 파일 존재 여부 확인 및 메타데이터 조회
 * - 디렉터리 생성 및 파일 목록 조회
 *
 * 사용 위치:
 * - DocumentRepository.loadDocument() → FileManager.readFile()
 * - DocumentRepository.saveDocument() → FileManager.writeFile()
 * - 문서 로드 플로우(4.1) 단계 3: 파일 시스템에서 .docx 읽기
 * - 문서 저장 플로우(4.5) 단계 9: 파일 시스템에 쓰기
 */
interface FileManager {
    /**
     * 파일 읽기
     * @param path 파일 경로
     * @return 파일 내용 (바이트 배열)
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws IOException 읽기 실패 시
     */
    suspend fun readFile(path: String): ByteArray

    /**
     * 파일 쓰기
     * @param path 저장 경로
     * @param data 저장할 데이터
     * @throws IOException 쓰기 실패 시
     * @throws InsufficientStorageException 저장 공간 부족 시
     */
    suspend fun writeFile(path: String, data: ByteArray)

    /**
     * 파일 삭제
     * @param path 삭제할 파일 경로
     * @throws IOException 삭제 실패 시
     */
    suspend fun deleteFile(path: String)

    /**
     * 파일 존재 여부 확인
     * @param path 확인할 파일 경로
     * @return 파일 존재 여부
     */
    suspend fun fileExists(path: String): Boolean

    /**
     * 파일 크기 조회
     * @param path 파일 경로
     * @return 파일 크기 (바이트)
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     */
    suspend fun getFileSize(path: String): Long

    /**
     * 디렉터리 내 파일 목록 조회
     * @param directory 검색할 디렉터리 경로
     * @return 파일 경로 리스트
     * @throws IOException 조회 실패 시
     */
    suspend fun listFiles(directory: String): List<String>

    /**
     * 디렉터리 생성
     * @param path 생성할 디렉터리 경로
     * @throws IOException 생성 실패 시
     */
    suspend fun createDirectory(path: String)
}
```

---

**DocumentSerializer - .docx 직렬화/역직렬화**

```kotlin
/**
 * Document 객체 ↔ .docx 파일 형식 변환 인터페이스
 *
 * 책임:
 * - Document 도메인 모델을 ISO/IEC 29500 표준 .docx XML로 변환
 * - .docx ZIP 구조 생성 및 파싱
 * - DrawingML(손글씨/도형), Office Math(수식), 이미지 직렬화
 *
 * .docx 구조 (섹션 6.2.4 참조):
 * document.docx (ZIP)
 * ├── word/document.xml      ← Document → Section → Paragraph → Run 구조
 * ├── word/styles.xml        ← StyleDefinitions
 * ├── word/media/            ← ImageElement 파일들
 * └── [Content_Types].xml
 *
 * 사용 위치:
 * - 문서 로드 플로우(4.1) 단계 4: XML 파싱 → Domain Models 생성
 * - 문서 저장 플로우(4.5) 단계 2-7: Domain Models → XML 변환 → ZIP 압축
 */
interface DocumentSerializer {
    /**
     * Document 객체를 .docx 파일로 직렬화
     *
     * 프로세스 (문서 저장 플로우 4.5 참조):
     * 1. Document → XML 변환 (document.xml)
     * 2. DrawingElement → DrawingML XML 변환
     * 3. MathElement → Office Math XML 변환
     * 4. ImageElement → media/ 폴더 추출
     * 5. StyleDefinitions → styles.xml 변환
     * 6. 모든 XML + 미디어를 ZIP으로 압축
     *
     * @param document 직렬화할 Document 객체
     * @return .docx 파일 데이터 (ZIP 형식 바이트 배열)
     * @throws SerializationException 직렬화 실패 시
     * @throws InvalidDocumentException Document 구조가 올바르지 않은 경우
     */
    suspend fun serialize(document: Document): ByteArray

    /**
     * .docx 파일을 Document 객체로 역직렬화
     *
     * 프로세스 (문서 로드 플로우 4.1 참조):
     * 1. ZIP 압축 해제
     * 2. document.xml 파싱 → Document → Section → Paragraph → Run 생성
     * 3. DrawingML XML → DrawingElement 변환
     * 4. Office Math XML → MathElement 변환
     * 5. media/ 폴더 → ImageElement 변환
     * 6. styles.xml → StyleDefinitions 파싱
     *
     * @param data .docx 파일 데이터 (ZIP 형식)
     * @return 파싱된 Document 객체
     * @throws InvalidDocumentException .docx 구조가 올바르지 않은 경우
     * @throws DeserializationException 역직렬화 실패 시
     */
    suspend fun deserialize(data: ByteArray): Document

    /**
     * .docx 파일 구조 검증
     *
     * 검증 항목:
     * - ZIP 형식 유효성
     * - 필수 파일 존재 ([Content_Types].xml, word/document.xml)
     * - XML 스키마 유효성 (ISO/IEC 29500 준수)
     *
     * @param data 검증할 .docx 파일 데이터
     * @return 유효한 .docx 구조 여부
     */
    fun validateDocxStructure(data: ByteArray): Boolean

    /**
     * Section 단위 직렬화 (부분 저장 시 사용)
     *
     * 용도:
     * - 대용량 문서의 증분 저장 최적화
     * - Section별 독립 저장/로드
     *
     * @param section 직렬화할 Section 객체
     * @return Section XML 데이터
     * @throws SerializationException 직렬화 실패 시
     */
    suspend fun serializeSection(section: Section): ByteArray

    /**
     * Section 단위 역직렬화 (부분 로드 시 사용)
     *
     * @param data Section XML 데이터
     * @return 파싱된 Section 객체
     * @throws DeserializationException 역직렬화 실패 시
     */
    suspend fun deserializeSection(data: ByteArray): Section
}
```

---

**ISO/IEC 29500 표준 준수**:

이 인터페이스들은 .docx 파일 형식의 국제 표준인 ISO/IEC 29500 (Office Open XML)을 준수합니다:

- **EMU 좌표계**: 모든 위치 정보는 EMU(English Metric Unit) 단위로 저장 (1 EMU = 1/914,400 inch)
- **DrawingML**: 손글씨 및 도형은 DrawingML 형식으로 직렬화
- **Office Math**: 수식은 OMML(Office Math Markup Language) 형식 사용
- **표준 디렉터리 구조**: ZIP 내부는 표준 .docx 폴더 구조 준수 (6.2.4 참조)

**호환성 목표** (섹션 6.2.6 참조):
- MS Word에서 생성한 .docx 읽기 가능
- Docunote에서 저장한 .docx를 MS Word/Google Docs에서 열기 가능
- 손글씨/도형은 DrawingML로 저장되어 다른 앱에서 이미지처럼 표시

**연관 컴포넌트**:
- DocumentRepository (8.1.1): 이 인터페이스들을 조합하여 문서 CRUD 구현
- 문서 로드 플로우 (4.1): deserialize() 사용
- 문서 저장 플로우 (4.5): serialize() 사용
- Document, Section, Paragraph 도메인 모델 (8.2.1): 직렬화 대상 객체

---

#### 8.1.11 렌더러 인터페이스

**목적**: 각 모듈의 렌더링 로직을 캡슐화하고 Rendering Module과의 협력을 정의하는 인터페이스

**설계 배경**:
- Clean Architecture 원칙에 따라 각 모듈은 자신의 렌더링 로직을 소유
- Rendering Module(섹션 3.2.8)은 전체 레이어 합성만 담당
- 각 렌더러는 해당 모듈 내부에 위치하여 모듈 독립성 유지
- CompositeRenderer만 Rendering Module에 위치하여 전체 조정 담당

##### 1. TextRenderer

**목적**: 텍스트 및 포맷팅 렌더링 (Text Editor Module 소유)

```kotlin
interface TextRenderer {
    /**
     * 단락 전체를 주어진 경계 내에 렌더링
     * @param canvas Android Canvas 객체
     * @param paragraph 렌더링할 단락 도메인 모델
     * @param bounds EMU 좌표계 기준 렌더링 영역
     */
    fun render(canvas: Canvas, paragraph: Paragraph, bounds: RectEMU)

    /**
     * Run의 텍스트 크기 측정 (레이아웃 계산용)
     * @param run 측정할 Run 객체
     * @return EMU 단위 크기
     */
    fun measureText(run: Run): Size

    /**
     * 개별 Run을 지정 위치에 렌더링
     * @param canvas Android Canvas 객체
     * @param run 렌더링할 Run 객체
     * @param position EMU 좌표계 기준 렌더링 시작 위치
     */
    fun renderRun(canvas: Canvas, run: Run, position: Point)
}
```

**주요 책임**:
- 폰트, 크기, 색상, 볼드/이탤릭 등 텍스트 스타일 적용
- 단락 정렬(왼쪽/가운데/오른쪽/양쪽) 처리
- 줄 간격, 단락 간격 반영
- 글머리 기호 및 번호 매기기 렌더링

**모듈 위치**: Text Editor Module (섹션 3.2.2)

##### 2. HandwritingRenderer

**목적**: 벡터 기반 손글씨 스트로크 렌더링 (Handwriting Module 소유)

```kotlin
interface HandwritingRenderer {
    /**
     * 손글씨 요소 전체 렌더링
     * @param canvas Android Canvas 객체
     * @param drawing 렌더링할 DrawingElement 도메인 모델
     */
    fun render(canvas: Canvas, drawing: DrawingElement)

    /**
     * 개별 스트로크를 Path와 Paint로 렌더링
     * @param canvas Android Canvas 객체
     * @param path Android Path 객체 (벡터 경로)
     * @param paint 펜 속성(색상, 두께, 투명도)
     */
    fun renderStroke(canvas: Canvas, path: Path, paint: Paint)
}
```

**주요 책임**:
- Android Path API를 사용한 벡터 스트로크 렌더링
- 펜 종류별 렌더링 (일반 펜, 압력 펜, 형광펜)
- 압력 감지 데이터 반영 (스트로크 두께 변화)
- 부드러운 곡선 보간 (Catmull-Rom spline)

**모듈 위치**: Handwriting Module (섹션 3.2.3)

##### 3. ShapeRenderer

**목적**: 기하학적 도형 렌더링 (Shape Module 소유)

```kotlin
interface ShapeRenderer {
    /**
     * 도형 요소 전체 렌더링
     * @param canvas Android Canvas 객체
     * @param shape 렌더링할 Shape 도메인 모델
     */
    fun render(canvas: Canvas, shape: Shape)

    /**
     * 직선 렌더링
     */
    fun renderLine(canvas: Canvas, line: Line)

    /**
     * 다각선(연결된 선분들) 렌더링
     */
    fun renderPolyline(canvas: Canvas, polyline: Polyline)

    /**
     * 사각형 렌더링
     */
    fun renderRectangle(canvas: Canvas, rectangle: Rectangle)

    /**
     * 화살표 렌더링
     */
    fun renderArrow(canvas: Canvas, arrow: Arrow)
}
```

**주요 책임**:
- 도형별 벡터 렌더링 로직
- 선 스타일(실선, 점선, 색상, 두께) 적용
- 채우기 색상 및 투명도 처리
- 화살촉 방향 및 스타일 렌더링

**모듈 위치**: Shape Module (섹션 3.2.4)

##### 4. ImageRenderer

**목적**: 이미지 렌더링 및 변환 처리 (Image Module 소유)

```kotlin
interface ImageRenderer {
    /**
     * 이미지 요소 렌더링 (변환 적용 포함)
     * @param canvas Android Canvas 객체
     * @param image 렌더링할 ImageElement 도메인 모델
     */
    fun render(canvas: Canvas, image: ImageElement)

    /**
     * 이미지 파일 비동기 로드
     * @param path 이미지 파일 경로
     * @return Android Bitmap 객체
     */
    suspend fun loadImage(path: String): Bitmap

    /**
     * 이미지 변환 적용 (회전, 크기 조정, 크롭)
     * @param bitmap 원본 이미지
     * @param transform 변환 행렬
     * @return 변환된 Bitmap
     */
    fun applyTransform(bitmap: Bitmap, transform: Matrix): Bitmap
}
```

**주요 책임**:
- 이미지 파일 로드 및 메모리 캐싱
- 회전, 크기 조정, 크롭 변환 적용
- 고해상도 이미지의 효율적 렌더링
- 이미지 경계 및 그림자 효과

**모듈 위치**: Image Module (섹션 3.2.5)

##### 5. FormulaRenderer

**목적**: LaTeX 수식 렌더링 (Math Formula Module 소유)

```kotlin
interface FormulaRenderer {
    /**
     * 수식을 렌더링하여 Canvas에 직접 그리기
     * @param canvas Android Canvas 객체
     * @param formula 렌더링할 MathElement 도메인 모델
     * @return 렌더링된 수식의 Bitmap (캐싱용)
     */
    suspend fun render(canvas: Canvas, formula: MathElement): Bitmap

    /**
     * 수식을 미리 렌더링하여 캐시에 저장
     * @param formula 렌더링할 MathElement
     * @return 렌더링된 Bitmap
     */
    suspend fun renderToCache(formula: MathElement): Bitmap

    /**
     * 수식의 크기 측정 (레이아웃 계산용)
     * @param formula 측정할 MathElement
     * @return EMU 단위 크기
     */
    fun measureFormula(formula: MathElement): Size
}
```

**주요 책임**:
- LaTeX 문법 파싱 및 수식 렌더링
- 인라인 수식과 블록 수식의 다른 렌더링 방식
- 수식 이미지 캐싱 (성능 최적화)
- 수식 크기 측정 (텍스트 레이아웃 통합용)

**모듈 위치**: Math Formula Module (섹션 3.2.6)

**특이사항**: suspend 함수 사용 - LaTeX 렌더링은 계산 집약적이므로 비동기 처리 필요

##### 6. CompositeRenderer

**목적**: 모든 렌더러를 조정하고 레이어를 합성 (Rendering Module 소유)

```kotlin
interface CompositeRenderer {
    /**
     * 여러 렌더 레이어를 하나의 Bitmap으로 합성
     * @param layers 합성할 레이어 목록 (z-order 순서)
     * @return 합성된 최종 Bitmap
     */
    fun composeLayers(layers: List<RenderLayer>): Bitmap

    /**
     * 합성된 결과를 Canvas에 렌더링
     * @param canvas Android Canvas 객체
     * @param viewport 현재 화면에 보이는 영역 (스크롤/줌 반영)
     */
    fun renderToCanvas(canvas: Canvas, viewport: Rect)

    /**
     * 레이어 순서 최적화 (성능 향상)
     * @param layers 원본 레이어 목록
     * @return 최적화된 순서의 레이어 목록
     */
    fun optimizeLayerOrder(layers: List<RenderLayer>): List<RenderLayer>
}
```

**주요 책임**:
- 텍스트, 손글씨, 도형, 이미지, 수식 레이어를 z-order에 따라 합성
- 뷰포트 기반 부분 렌더링 (스크롤 최적화)
- 레이어 캐싱 및 dirty region 추적
- 120Hz 목표 성능 달성을 위한 렌더링 최적화

**모듈 위치**: Rendering Module (섹션 3.2.8)

**핵심 차이점**: 다른 렌더러들은 각자 모듈에 위치하지만, CompositeRenderer만 Rendering Module에 위치하여 전체 조정 담당

##### 렌더러 간 협력 구조

**계층적 렌더링 파이프라인**:

1. **각 모듈의 렌더러**가 자신의 도메인 객체를 RenderLayer로 렌더링
   - TextRenderer → Text 레이어
   - HandwritingRenderer → Handwriting 레이어
   - ShapeRenderer → Shape 레이어
   - ImageRenderer → Image 레이어
   - FormulaRenderer → Formula 레이어

2. **CompositeRenderer**가 모든 레이어를 받아 합성
   - z-order 정렬 (배경 → 텍스트 → 손글씨 → 전경)
   - 레이어별로 해당 렌더러 호출
   - 최종 Bitmap 생성 및 Canvas에 렌더링

**Clean Architecture 준수**:
- 각 렌더러는 자신의 모듈 내부에 위치 (의존성 역전 원칙)
- Rendering Module은 인터페이스만 의존 (구현체 주입)
- 모듈 간 직접 의존 없음 (인터페이스를 통한 협력)

**연관 섹션**:
- 3.2.8 (Rendering Module): CompositeRenderer 구현체 위치
- 4.6 (렌더링 플로우): 전체 렌더링 파이프라인 흐름
- 8.1.8 (레이아웃 인터페이스): 렌더링 전 레이아웃 계산

#### 8.1.12 UI 모듈 인터페이스

**목적**: 사용자 인터페이스 구성 요소의 인터페이스 정의 및 UI 모듈과 다른 모듈 간의 협력 명세

**설계 배경**:
- Clean Architecture 원칙에 따라 UI 계층(View Layer)의 인터페이스를 명확히 정의
- MVVM 패턴의 View 역할을 담당하는 UI 컴포넌트들
- Android 태블릿 환경(가로 방향, 대형 화면)에 최적화된 인터페이스 설계
- 비즈니스 로직과 UI 관심사의 철저한 분리
- 테스트 용이성 확보 (인터페이스를 통한 Mock 가능)

**모듈 위치**: UI Module (섹션 3.2.9)

##### 1. MainEditorView

**목적**: 메인 편집 캔버스 및 사용자 상호작용 처리

```kotlin
interface MainEditorView {
    /**
     * 문서 전체를 화면에 렌더링
     * @param document 렌더링할 Document 도메인 모델
     */
    fun renderDocument(document: Document)

    /**
     * 터치 이벤트 처리 (텍스트 입력, 손글씨, 도형 등)
     * @param event Android MotionEvent 객체
     * @return 이벤트 처리 여부 (true: 소비됨, false: 전파)
     */
    fun handleTouchEvent(event: MotionEvent): Boolean

    /**
     * 줌 레벨 설정 (확대/축소)
     * @param zoom 줌 배율 (1.0 = 100%, 2.0 = 200%)
     */
    fun setZoomLevel(zoom: Float)

    /**
     * 특정 문서 위치로 스크롤 이동
     * @param position 이동할 문서 내 논리적 위치
     */
    fun scrollTo(position: DocumentPosition)

    /**
     * 현재 화면에 보이는 영역 반환 (뷰포트)
     * @return 픽셀 단위 화면 영역
     */
    fun getCurrentViewport(): Rect

    /**
     * 화면 무효화 및 재렌더링 요청
     */
    fun invalidate()

    /**
     * 현재 커서 위치 표시
     * @param position 커서가 위치할 문서 위치
     */
    fun showCursor(position: DocumentPosition)

    /**
     * 커서 숨김
     */
    fun hideCursor()
}
```

**주요 책임**:
- 문서 전체 렌더링 (RenderingEngine 협력)
- 터치 이벤트 처리 및 적절한 모듈로 라우팅
- 줌 및 스크롤 제어
- 커서 표시 및 선택 영역 관리
- 뷰포트 관리 (부분 렌더링 최적화용)

**협력 모듈**:
- RenderingEngine: 실제 렌더링 수행
- LayoutEngine: 문서 위치 → 화면 좌표 변환
- TextEditorEngine, StrokeEngine 등: 각종 입력 이벤트 전달

**태블릿 최적화 고려사항**:
- 대형 화면 해상도에서의 부드러운 스크롤 (120Hz 지원)
- 멀티터치 제스처 지원 (줌, 패닝)
- 스타일러스 펜 입력 최적화

##### 2. ToolbarManager

**목적**: 툴바 탭 구조 관리 및 도구 상태 제어

```kotlin
interface ToolbarManager {
    /**
     * 특정 툴바 탭으로 전환
     * @param tab 전환할 탭 (HOME, INSERT, VIEW)
     */
    fun showTab(tab: ToolbarTab)

    /**
     * 툴바 전체 상태 설정
     * @param state 툴바 상태 객체 (활성화된 도구, 선택 상태 등)
     */
    fun setToolbarState(state: ToolbarState)

    /**
     * 도구 클릭 리스너 등록
     * @param listener 도구 클릭 시 호출될 콜백
     */
    fun registerToolClickListener(listener: ToolClickListener)

    /**
     * 특정 도구의 활성화/비활성화 설정
     * @param tool 대상 도구
     * @param enabled true: 활성화, false: 비활성화
     */
    fun updateToolState(tool: Tool, enabled: Boolean)

    /**
     * 현재 활성화된 탭 반환
     * @return 현재 탭
     */
    fun getCurrentTab(): ToolbarTab

    /**
     * 도구 상태 변경 Flow 제공 (Reactive)
     * @return ToolbarState를 방출하는 Flow
     */
    fun observeToolbarState(): Flow<ToolbarState>
}

/**
 * 툴바 탭 종류
 */
enum class ToolbarTab {
    HOME,    // 폰트, 서식, 정렬, 단락 설정
    INSERT,  // 손글씨, 도형, 이미지, 수식 삽입
    VIEW     // 줌, 페이지 보기 모드, 미리보기
}

/**
 * 툴바 상태 데이터
 */
data class ToolbarState(
    val currentTab: ToolbarTab,
    val activeTool: Tool?,              // 현재 선택된 도구 (예: 펜, 형광펜)
    val enabledTools: Set<Tool>,        // 활성화된 도구 목록
    val fontFamily: String?,            // 현재 폰트 (HOME 탭)
    val fontSize: Int?,                 // 현재 폰트 크기 (HOME 탭)
    val textColor: Int?,                // 현재 텍스트 색상 (HOME 탭)
    val penColor: Int?,                 // 현재 펜 색상 (INSERT 탭)
    val penThickness: Float?            // 현재 펜 두께 (INSERT 탭)
)

/**
 * 도구 클릭 리스너
 */
interface ToolClickListener {
    /**
     * 도구 클릭 시 호출
     * @param tool 클릭된 도구
     */
    fun onToolClicked(tool: Tool)
}

/**
 * 도구 종류 (예시)
 */
enum class Tool {
    // HOME 탭
    TEXT_BOLD, TEXT_ITALIC, TEXT_UNDERLINE,
    ALIGN_LEFT, ALIGN_CENTER, ALIGN_RIGHT, ALIGN_JUSTIFY,
    BULLET_LIST, NUMBERED_LIST,

    // INSERT 탭
    PEN, PRESSURE_PEN, HIGHLIGHTER,
    LINE, POLYLINE, RECTANGLE, ARROW, TEXT_BOX,
    IMAGE, FORMULA,

    // VIEW 탭
    ZOOM_IN, ZOOM_OUT, FIT_WIDTH, FIT_PAGE,
    PAGE_THUMBNAIL, FULLSCREEN
}
```

**주요 책임**:
- 툴바 탭 전환 (HOME, INSERT, VIEW)
- 각 탭별 도구 목록 표시
- 선택된 도구 상태 관리
- 도구 활성화/비활성화 제어
- 도구 클릭 이벤트를 ViewModel로 전달

**협력 모듈**:
- ViewModel: 도구 클릭 이벤트 수신 및 비즈니스 로직 실행
- TextEditorEngine, StrokeEngine 등: 도구에 따른 모드 변경

**태블릿 최적화 고려사항**:
- 우측 사이드바 형태 (가로 방향 레이아웃에 적합)
- 대형 화면에서의 충분한 터치 영역
- 탭별 도구 그룹화로 가독성 향상

##### 3. PageThumbnailView

**목적**: 페이지 썸네일 목록 표시 및 페이지 네비게이션

```kotlin
interface PageThumbnailView {
    /**
     * 페이지(섹션) 목록 설정
     * @param pages 표시할 섹션 목록 (각 섹션은 하나 이상의 페이지로 구성)
     */
    fun setPages(pages: List<Section>)

    /**
     * 특정 페이지 선택 표시
     * @param pageIndex 선택할 페이지 인덱스 (0부터 시작)
     */
    fun selectPage(pageIndex: Int)

    /**
     * 페이지 썸네일 이미지 업데이트
     * @param pageIndex 업데이트할 페이지 인덱스
     * @param thumbnail 썸네일 Bitmap 이미지
     */
    fun updateThumbnail(pageIndex: Int, thumbnail: Bitmap)

    /**
     * 페이지 선택 리스너 등록
     * @param listener 페이지 선택 시 호출될 콜백
     */
    fun registerPageSelectListener(listener: PageSelectListener)

    /**
     * 특정 페이지로 스크롤 이동
     * @param pageIndex 이동할 페이지 인덱스
     */
    fun scrollToPage(pageIndex: Int)

    /**
     * 썸네일 뷰 표시/숨김
     * @param visible true: 표시, false: 숨김
     */
    fun setVisible(visible: Boolean)
}

/**
 * 페이지 선택 리스너
 */
interface PageSelectListener {
    /**
     * 페이지 선택 시 호출
     * @param pageIndex 선택된 페이지 인덱스
     * @param section 선택된 섹션 객체
     */
    fun onPageSelected(pageIndex: Int, section: Section)
}
```

**주요 책임**:
- 전체 페이지 썸네일 목록 표시
- 현재 페이지 선택 상태 표시
- 페이지 선택 시 메인 뷰 이동
- 썸네일 이미지 갱신 (문서 변경 시)
- 효율적인 썸네일 렌더링 (지연 로딩, 캐싱)

**협력 모듈**:
- RenderingEngine: 페이지 썸네일 생성
- LayoutEngine: 페이지 경계 정보 제공
- ViewModel: 페이지 선택 이벤트 처리

**태블릿 최적화 고려사항**:
- 좌측 사이드바 형태 (세로 스크롤)
- 적절한 썸네일 크기 (가독성과 성능 균형)
- 많은 페이지에 대한 가상화 스크롤 (RecyclerView 활용)

##### 4. TabNavigator

**목적**: 툴바 탭 네비게이션 제어 및 탭 간 전환 관리

```kotlin
interface TabNavigator {
    /**
     * 특정 탭으로 전환
     * @param tab 전환할 탭
     */
    fun switchToTab(tab: ToolbarTab)

    /**
     * 탭 변경 리스너 등록
     * @param listener 탭 변경 시 호출될 콜백
     */
    fun registerTabChangeListener(listener: TabChangeListener)

    /**
     * 현재 활성화된 탭 반환
     * @return 현재 탭
     */
    fun getCurrentTab(): ToolbarTab

    /**
     * 특정 탭의 활성화/비활성화 설정
     * @param tab 대상 탭
     * @param enabled true: 활성화, false: 비활성화
     */
    fun setTabEnabled(tab: ToolbarTab, enabled: Boolean)

    /**
     * 탭 변경 상태 Flow 제공 (Reactive)
     * @return ToolbarTab을 방출하는 Flow
     */
    fun observeTabChanges(): Flow<ToolbarTab>
}

/**
 * 탭 변경 리스너
 */
interface TabChangeListener {
    /**
     * 탭 전환 시 호출
     * @param previousTab 이전 탭
     * @param currentTab 현재 탭
     */
    fun onTabChanged(previousTab: ToolbarTab, currentTab: ToolbarTab)
}
```

**주요 책임**:
- 툴바 탭 전환 제어
- 탭 변경 이벤트 알림
- 탭 활성화 상태 관리
- 탭 변경에 따른 UI 업데이트 트리거

**협력 모듈**:
- ToolbarManager: 탭 전환 시 도구 목록 갱신
- ViewModel: 탭 변경에 따른 모드 전환 처리

**태블릿 최적화 고려사항**:
- 명확한 탭 구분 (아이콘 + 텍스트)
- 탭 전환 애니메이션
- 터치 피드백

##### UI 모듈 인터페이스 설계 원칙

**1. MVVM 패턴 준수**:
- UI 인터페이스는 View 계층에만 집중
- 비즈니스 로직은 ViewModel에 위임
- 데이터 바인딩 또는 Observer 패턴으로 상태 동기화

**2. 이벤트 처리 방식**:
- **Listener 방식**: 일회성 이벤트 (클릭, 선택 등)
- **Flow 방식**: 지속적인 상태 변화 (탭 변경, 도구 상태 등)

**3. Android 플랫폼 고려사항**:
- **Jetpack Compose 사용 시**: 인터페이스를 Composable 함수로 구현
- **Custom View 사용 시**: View 클래스를 상속하여 구현
- MotionEvent, Canvas, Bitmap 등 Android API 직접 사용

**4. 태블릿 가로 방향 최적화**:
- 화면 구성: 좌측(썸네일) + 중앙(메인 편집 뷰) + 우측(툴바)
- 충분한 터치 영역 (최소 48dp)
- 스타일러스 펜 입력 최적화 (압력 감지, 팜 리젝션)

**5. 성능 최적화**:
- 부분 렌더링 (뷰포트 기반)
- 썸네일 지연 로딩 및 캐싱
- 120Hz 주사율 지원 (부드러운 스크롤 및 손글씨)

**6. 테스트 용이성**:
- 인터페이스를 통한 Mock 구현 가능
- UI 로직과 비즈니스 로직 분리로 단위 테스트 용이
- Espresso 또는 Compose Testing으로 UI 테스트

**연관 섹션**:
- 3.2.9 (UI Module): UI 모듈 컴포넌트 개요
- 4.2 (텍스트 입력 플로우): MainEditorView의 터치 이벤트 처리
- 4.3 (손글씨 입력 플로우): MainEditorView의 스타일러스 입력 처리
- 4.6 (렌더링 플로우): MainEditorView의 렌더링 과정
- 8.1.8 (렌더링 인터페이스): UI와 RenderingEngine의 협력

---

### 8.2 공통 데이터 타입

**좌표 및 위치 타입**:

```kotlin
/**
 * 문서 내 논리적 위치
 * 화면 좌표 → 문서 구조 매핑 시 사용
 */
data class DocumentPosition(
    val section: Section,        // 소속 섹션
    val paragraph: Paragraph,    // 소속 단락
    val run: Run?,               // 소속 Run (손글씨/도형의 경우 null)
    val localOffset: Int         // Run 내 로컬 오프셋 (문자 단위)
)

/**
 * 문서 좌표계 위치 (EMU 단위)
 * 손글씨/도형 입력 시 사용
 */
data class DocumentCoordinate(
    val section: Section,        // 소속 섹션
    val paragraph: Paragraph,    // 소속 단락
    val x_EMU: Int,              // 문서 X 좌표 (EMU)
    val y_EMU: Int               // 문서 Y 좌표 (EMU)
)

/**
 * 화면 좌표계 위치 (픽셀 단위)
 */
data class ScreenCoordinate(
    val x: Float,    // 화면 X 좌표 (픽셀)
    val y: Float     // 화면 Y 좌표 (픽셀)
)

/**
 * 문서 좌표계 영역 (EMU 단위)
 */
data class RectEMU(
    val left: Int,     // 좌측 경계 (EMU)
    val top: Int,      // 상단 경계 (EMU)
    val right: Int,    // 우측 경계 (EMU)
    val bottom: Int    // 하단 경계 (EMU)
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}
```

**단락 서식 타입**:

```kotlin
/**
 * 단락 서식
 */
data class ParagraphFormat(
    val alignment: TextAlignment = TextAlignment.LEFT,
    val lineSpacing: Float = 1.0f,      // 줄 간격 배수 (1.0 = 단일, 1.5 = 1.5줄, 2.0 = 2줄)
    val spaceBefore: Float = 0f,        // 단락 앞 간격 (포인트)
    val spaceAfter: Float = 0f,         // 단락 뒤 간격 (포인트)
    val indentLeft: Float = 0f,         // 왼쪽 들여쓰기 (포인트)
    val indentRight: Float = 0f,        // 오른쪽 들여쓰기 (포인트)
    val indentFirstLine: Float = 0f,    // 첫 줄 들여쓰기 (포인트)
    val bulletStyle: BulletStyle? = null // 글머리 기호 스타일 (null이면 일반 단락)
)

/**
 * 텍스트 정렬 방식
 */
enum class TextAlignment {
    LEFT,       // 왼쪽 정렬
    CENTER,     // 가운데 정렬
    RIGHT,      // 오른쪽 정렬
    JUSTIFY     // 양쪽 정렬
}

/**
 * 글머리 기호 스타일
 */
data class BulletStyle(
    val type: BulletType,    // 글머리 기호 종류
    val level: Int = 0       // 들여쓰기 레벨 (0 = 최상위)
)

/**
 * 글머리 기호 종류
 */
enum class BulletType {
    BULLET,          // • (원형)
    NUMBERED,        // 1, 2, 3, ...
    LETTERED_UPPER,  // A, B, C, ...
    LETTERED_LOWER,  // a, b, c, ...
    ROMAN_UPPER,     // I, II, III, ...
    ROMAN_LOWER      // i, ii, iii, ...
}
```

#### 8.2.1 핵심 도메인 모델

**목적**: .docx 문서 구조를 표현하는 핵심 도메인 클래스 정의

**설계 원칙**:
- **.docx 표준 준수**: ISO/IEC 29500 표준의 문서 계층 구조 반영
- **불변성**: 가능한 경우 불변 객체 사용으로 스레드 안전성 확보
- **도메인 로직 포함**: 데이터 클래스가 아닌 행동을 가진 엔티티로 설계
- **타입 안전성**: sealed class와 enum으로 타입 안전성 보장

---

**Document - 문서**

```kotlin
/**
 * 문서 최상위 엔티티
 * .docx의 w:document에 해당
 */
class Document(
    val id: String = UUID.randomUUID().toString(),
    private val _sections: MutableList<Section> = mutableListOf()
) {
    val sections: List<Section> get() = _sections.toList()

    /**
     * 섹션 추가
     */
    fun addSection(section: Section, index: Int = _sections.size) {
        _sections.add(index, section)
        section.parentDocument = this
    }

    /**
     * 섹션 삭제
     */
    fun removeSection(section: Section) {
        _sections.remove(section)
        section.parentDocument = null
    }

    /**
     * 특정 위치가 속한 섹션 찾기
     * @param documentY_EMU 문서 Y 좌표 (EMU)
     * @return 해당 섹션 (없으면 null)
     */
    fun getSectionAt(documentY_EMU: Int): Section? {
        var currentY = 0
        for (section in sections) {
            val sectionHeight = section.calculateHeight()
            if (documentY_EMU < currentY + sectionHeight) {
                return section
            }
            currentY += sectionHeight
        }
        return sections.lastOrNull()
    }

    /**
     * 문서 전체 높이 계산 (EMU)
     */
    fun calculateHeight(): Int {
        return sections.sumOf { it.calculateHeight() }
    }

    /**
     * 문서 검증 (순환 참조, 구조 무결성 확인)
     */
    fun validate(): Boolean {
        if (sections.isEmpty()) return false
        return sections.all { it.validate() }
    }
}
```

---

**Section - 섹션**

```kotlin
/**
 * 섹션 엔티티
 * .docx의 w:sectPr (Section Properties)에 해당
 */
class Section(
    val id: String = UUID.randomUUID().toString(),
    var pageSettings: PageSettings = PageSettings(),
    private val _paragraphs: MutableList<Paragraph> = mutableListOf()
) {
    var parentDocument: Document? = null
    val paragraphs: List<Paragraph> get() = _paragraphs.toList()

    /**
     * 단락 추가
     */
    fun addParagraph(paragraph: Paragraph, index: Int = _paragraphs.size) {
        _paragraphs.add(index, paragraph)
        paragraph.parentSection = this
    }

    /**
     * 단락 삭제
     */
    fun removeParagraph(paragraph: Paragraph) {
        _paragraphs.remove(paragraph)
        paragraph.parentSection = null
    }

    /**
     * 특정 Y 좌표가 속한 단락 찾기
     * @param sectionY_EMU 섹션 내 Y 좌표 (EMU)
     * @return 해당 단락 (없으면 null)
     */
    fun getParagraphAt(sectionY_EMU: Int): Paragraph? {
        var currentY = pageSettings.marginTop
        for (paragraph in paragraphs) {
            val paragraphHeight = paragraph.calculateHeight()
            if (sectionY_EMU < currentY + paragraphHeight) {
                return paragraph
            }
            currentY += paragraphHeight
        }
        return paragraphs.lastOrNull()
    }

    /**
     * 섹션 전체 높이 계산 (EMU)
     */
    fun calculateHeight(): Int {
        val contentHeight = paragraphs.sumOf { it.calculateHeight() }
        return pageSettings.pageHeight
    }

    /**
     * 섹션 검증
     */
    fun validate(): Boolean {
        return paragraphs.all { it.validate() }
    }
}

/**
 * 페이지 설정
 * .docx의 w:pgSz, w:pgMar에 해당
 */
data class PageSettings(
    val pageWidth: Int = 11906000,     // A4 가로 (EMU)
    val pageHeight: Int = 16838000,    // A4 세로 (EMU)
    val marginTop: Int = 1440000,      // 1인치 (EMU)
    val marginBottom: Int = 1440000,
    val marginLeft: Int = 1440000,
    val marginRight: Int = 1440000,
    val orientation: PageOrientation = PageOrientation.PORTRAIT,
    val columns: Int = 1               // 단 수 (v0.x는 1만 지원)
)

enum class PageOrientation {
    PORTRAIT,   // 세로
    LANDSCAPE   // 가로
}
```

---

**Paragraph - 단락**

```kotlin
/**
 * 단락 엔티티
 * .docx의 w:p (Paragraph)에 해당
 * 텍스트(Run), 손글씨(DrawingElement), 수식(MathElement)을 포함
 */
class Paragraph(
    val id: String = UUID.randomUUID().toString(),
    var format: ParagraphFormat = ParagraphFormat(),
    private val _elements: MutableList<ParagraphElement> = mutableListOf()
) {
    var parentSection: Section? = null
    val elements: List<ParagraphElement> get() = _elements.toList()

    /**
     * Run(텍스트) 목록 (읽기 전용)
     */
    val runs: List<Run> get() = elements.filterIsInstance<Run>()

    /**
     * DrawingElement(손글씨/도형) 목록 (읽기 전용)
     */
    val drawings: List<DrawingElement> get() = elements.filterIsInstance<DrawingElement>()

    /**
     * MathElement(수식) 목록 (읽기 전용)
     */
    val formulas: List<MathElement> get() = elements.filterIsInstance<MathElement>()

    /**
     * 요소 추가
     */
    fun addElement(element: ParagraphElement, index: Int = _elements.size) {
        _elements.add(index, element)
        element.parentParagraph = this
    }

    /**
     * 요소 삭제
     */
    fun removeElement(element: ParagraphElement) {
        _elements.remove(element)
        element.parentParagraph = null
    }

    /**
     * 특정 인덱스의 Run 가져오기
     */
    fun getRunAt(index: Int): Run? {
        return runs.getOrNull(index)
    }

    /**
     * 현재 커서 위치의 Run 찾기
     * @param offset 단락 내 문자 오프셋
     * @return Run과 Run 내 로컬 오프셋
     */
    fun getRunAtOffset(offset: Int): Pair<Run, Int>? {
        var currentOffset = 0
        for (run in runs) {
            val runLength = run.text.length
            if (offset < currentOffset + runLength) {
                return run to (offset - currentOffset)
            }
            currentOffset += runLength
        }
        return null
    }

    /**
     * 단락 높이 계산 (EMU)
     * 레이아웃 엔진에서 계산된 값 캐싱 필요
     */
    fun calculateHeight(): Int {
        // 실제 구현은 LayoutEngine에서 수행
        // 여기서는 추정값 반환
        return 0 // TODO: 레이아웃 엔진과 연동
    }

    /**
     * 단락 검증
     */
    fun validate(): Boolean {
        return elements.all { it.validate() }
    }

    /**
     * 단락의 전체 텍스트 반환 (Run들의 텍스트 결합)
     */
    fun getText(): String {
        return runs.joinToString("") { it.text }
    }

    /**
     * 단락이 비어있는지 확인
     */
    fun isEmpty(): Boolean {
        return elements.isEmpty() || (runs.all { it.text.isEmpty() } && drawings.isEmpty() && formulas.isEmpty())
    }
}
```

---

**ParagraphElement - 단락 요소 인터페이스**

```kotlin
/**
 * 단락 내 요소의 공통 인터페이스
 * Run, DrawingElement, MathElement가 구현
 */
sealed interface ParagraphElement {
    val id: String
    var parentParagraph: Paragraph?

    /**
     * 요소 검증
     */
    fun validate(): Boolean
}
```

---

**Run - 텍스트 조각**

```kotlin
/**
 * Run 엔티티 (텍스트 조각 + 서식)
 * .docx의 w:r (Run)에 해당
 */
class Run(
    override val id: String = UUID.randomUUID().toString(),
    var text: String = "",
    var format: TextFormat = TextFormat()
) : ParagraphElement {
    override var parentParagraph: Paragraph? = null

    /**
     * 텍스트 삽입
     */
    fun insertText(offset: Int, newText: String) {
        text = text.substring(0, offset) + newText + text.substring(offset)
    }

    /**
     * 텍스트 삭제
     */
    fun deleteText(start: Int, end: Int) {
        text = text.removeRange(start, end)
    }

    /**
     * Run 분할 (서식 변경 시 사용)
     * @param offset 분할 위치
     * @return 분할된 뒤쪽 Run
     */
    fun split(offset: Int): Run {
        val newRun = Run(
            text = text.substring(offset),
            format = format.copy()
        )
        text = text.substring(0, offset)
        return newRun
    }

    override fun validate(): Boolean {
        return true // Run은 항상 유효
    }

    override fun toString(): String {
        return "Run(id=$id, text='$text', format=$format)"
    }
}
```

---

**DrawingElement - 손글씨/도형 요소**

```kotlin
/**
 * 손글씨 또는 도형 요소
 * .docx의 w:drawing (DrawingML)에 해당
 */
class DrawingElement(
    override val id: String = UUID.randomUUID().toString(),
    val drawingType: DrawingType,
    val bounds: RectEMU,
    val vectorPath: Path,              // Android Path
    val style: DrawingStyle
) : ParagraphElement {
    override var parentParagraph: Paragraph? = null

    override fun validate(): Boolean {
        return bounds.width > 0 && bounds.height > 0
    }

    override fun toString(): String {
        return "DrawingElement(id=$id, type=$drawingType, bounds=$bounds)"
    }
}

/**
 * 손글씨/도형 종류
 */
enum class DrawingType {
    HANDWRITING,    // 손글씨 (벡터 경로)
    SHAPE           // 도형 (선, 다각형, 화살표 등)
}

/**
 * 손글씨/도형 스타일
 */
data class DrawingStyle(
    val strokeColor: Int,               // 선 색상 (ARGB)
    val strokeWidth: Float,             // 선 두께 (EMU)
    val fillColor: Int? = null,         // 채우기 색상 (null = 투명)
    val opacity: Float = 1.0f,          // 불투명도 (0.0~1.0)
    val pressureData: List<Float>? = null // 필압 데이터 (손글씨 전용)
)
```

---

**MathElement - 수식 요소**

```kotlin
/**
 * 수식 요소
 * .docx의 m:oMath (Office Math)에 해당
 */
class MathElement(
    override val id: String = UUID.randomUUID().toString(),
    var latex: String,
    val isInline: Boolean = true,      // true: 인라인 수식, false: 블록 수식
    var renderedSize: RectEMU? = null  // 렌더링된 크기 (캐싱)
) : ParagraphElement {
    override var parentParagraph: Paragraph? = null

    /**
     * LaTeX 문법 유효성 검사
     */
    override fun validate(): Boolean {
        return latex.isNotBlank() // 실제로는 LaTeX 파서로 검증 필요
    }

    override fun toString(): String {
        return "MathElement(id=$id, latex='$latex', inline=$isInline)"
    }
}
```

---

**ImageElement - 이미지 요소**

```kotlin
/**
 * 이미지 요소
 * .docx의 w:drawing > pic:pic (Picture)에 해당
 */
class ImageElement(
    override val id: String = UUID.randomUUID().toString(),
    val imageUri: Uri,                 // 이미지 URI (파일 또는 content URI)
    val rId: String,                   // .docx 내 Relationship ID
    var bounds: RectEMU,               // 이미지 영역
    var transform: Matrix = Matrix()   // 변형 행렬 (회전, 크기 조절)
) : ParagraphElement {
    override var parentParagraph: Paragraph? = null

    override fun validate(): Boolean {
        return bounds.width > 0 && bounds.height > 0
    }

    override fun toString(): String {
        return "ImageElement(id=$id, uri=$imageUri, bounds=$bounds)"
    }
}
```

---

**Shape - 도형 요소 (추가 정의)**

```kotlin
/**
 * 도형 기본 클래스
 * DrawingElement와 별도로 정의하여 도형별 속성 관리
 */
sealed class Shape(
    open val id: String,
    open val bounds: RectEMU,
    open val style: ShapeStyle
) {
    /**
     * 직선
     */
    data class Line(
        override val id: String = UUID.randomUUID().toString(),
        val start: Point,
        val end: Point,
        override val style: ShapeStyle
    ) : Shape(id, calculateBounds(start, end), style) {
        companion object {
            private fun calculateBounds(start: Point, end: Point): RectEMU {
                return RectEMU(
                    left = minOf(start.x, end.x),
                    top = minOf(start.y, end.y),
                    right = maxOf(start.x, end.x),
                    bottom = maxOf(start.y, end.y)
                )
            }
        }
    }

    /**
     * 꺾은선
     */
    data class Polyline(
        override val id: String = UUID.randomUUID().toString(),
        val points: List<Point>,
        override val style: ShapeStyle
    ) : Shape(id, calculateBounds(points), style) {
        companion object {
            private fun calculateBounds(points: List<Point>): RectEMU {
                if (points.isEmpty()) return RectEMU(0, 0, 0, 0)
                return RectEMU(
                    left = points.minOf { it.x },
                    top = points.minOf { it.y },
                    right = points.maxOf { it.x },
                    bottom = points.maxOf { it.y }
                )
            }
        }
    }

    /**
     * 사각형
     */
    data class Rectangle(
        override val id: String = UUID.randomUUID().toString(),
        override val bounds: RectEMU,
        override val style: ShapeStyle
    ) : Shape(id, bounds, style)

    /**
     * 화살표
     */
    data class Arrow(
        override val id: String = UUID.randomUUID().toString(),
        val start: Point,
        val end: Point,
        val arrowType: ArrowType,
        override val style: ShapeStyle
    ) : Shape(id, calculateBounds(start, end), style) {
        companion object {
            private fun calculateBounds(start: Point, end: Point): RectEMU {
                return RectEMU(
                    left = minOf(start.x, end.x),
                    top = minOf(start.y, end.y),
                    right = maxOf(start.x, end.x),
                    bottom = maxOf(start.y, end.y)
                )
            }
        }
    }

    /**
     * 텍스트 상자
     */
    data class TextBox(
        override val id: String = UUID.randomUUID().toString(),
        override val bounds: RectEMU,
        var text: String,
        var textFormat: TextFormat,
        override val style: ShapeStyle
    ) : Shape(id, bounds, style)
}

/**
 * 점 (EMU 좌표)
 */
data class Point(
    val x: Int,
    val y: Int
)

/**
 * 화살표 종류
 */
enum class ArrowType {
    SINGLE,        // 단방향 화살표 (끝에만)
    DOUBLE,        // 양방향 화살표 (양쪽)
    START_ONLY     // 시작점에만 화살표
}
```

---

**도메인 모델 사용 예시**

```kotlin
// 문서 생성
val document = Document()

// 섹션 추가
val section = Section(pageSettings = PageSettings(orientation = PageOrientation.LANDSCAPE))
document.addSection(section)

// 단락 추가
val paragraph = Paragraph(format = ParagraphFormat(alignment = TextAlignment.LEFT))
section.addParagraph(paragraph)

// Run 추가 (텍스트)
val run = Run(text = "안녕하세요", format = TextFormat(fontSize = 12f, bold = true))
paragraph.addElement(run)

// DrawingElement 추가 (손글씨)
val drawing = DrawingElement(
    drawingType = DrawingType.HANDWRITING,
    bounds = RectEMU(0, 0, 1000000, 500000),
    vectorPath = Path().apply { /* ... */ },
    style = DrawingStyle(strokeColor = Color.BLACK, strokeWidth = 20000f)
)
paragraph.addElement(drawing)

// MathElement 추가 (수식)
val formula = MathElement(latex = "E = mc^2", isInline = false)
paragraph.addElement(formula)

// 문서 검증
if (document.validate()) {
    println("문서 구조 유효")
}

// 단락의 전체 텍스트 조회
val text = paragraph.getText()
```

### 8.3 외부 인터페이스

**파일 시스템**:
- Storage Access Framework (SAF) 사용
- 사용자 선택 디렉터리에 읽기/쓰기 권한 획득
- Scoped Storage 정책 준수 (Android 10+)

**PDF 내보내기**:
- v1.0에서 구현 예정
- 렌더링 결과를 PDF 형식으로 변환

**클라우드 동기화**:
- v1.0 이후 구현 예정
- Google Drive, OneDrive 등과 연동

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

### 11.3 Undo/Redo 시스템 설계 (v0.x 또는 v1.0)

**목적**: 모든 편집 작업의 실행 취소 및 재실행 지원

**설계 방향**:

1. **Command 패턴**
   - 모든 편집 작업을 EditCommand로 추상화
   - execute(), undo(), redo() 메서드 구현

2. **통합 Undo 스택**
   - UndoManager가 전역 스택 관리
   - 텍스트, 손글씨, 도형, 이미지 편집 모두 동일하게 처리

3. **메모리 효율**
   - Memento 패턴 병행: 작은 변경은 diff 저장
   - 대용량 변경은 전체 스냅샷 저장

4. **구현 범위**
   - v0.x: 기본 텍스트 및 손글씨 Undo/Redo
   - v1.0: 모든 편집 작업 + 복합 작업 (트랜잭션)

**인터페이스 예시**:
```kotlin
interface EditCommand {
    fun execute()
    fun undo()
    fun redo()
    fun canMerge(other: EditCommand): Boolean
}

interface UndoManager {
    fun executeCommand(command: EditCommand)
    fun undo(): Boolean
    fun redo(): Boolean
    fun canUndo(): Boolean
    fun canRedo(): Boolean
    fun clear()
}
```

**고려사항**:
- 스택 크기 제한 (최대 100개 작업)
- 메모리 압박 시 오래된 명령 삭제
- 파일 저장 시 Undo 스택 초기화 여부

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

## 13. 에러 처리 및 복구 전략

### 13.1 에러 처리 원칙

1. **명시적 예외 타입**: 각 에러 유형별 구체적인 Exception 클래스 정의
2. **사용자 친화적 메시지**: 기술적 세부사항 숨기고 명확한 해결 방법 제시
3. **자동 복구 시도**: 가능한 경우 자동 복구, 실패 시 사용자 안내
4. **데이터 보호 우선**: 에러 발생 시에도 사용자 데이터 손실 방지

---

### 13.2 파일 I/O 에러

#### 13.2.1 파일 로드 에러

**에러 유형**:
```kotlin
class FileNotFoundException(path: String) : DocumentException("파일을 찾을 수 없습니다: $path")
class FileCorruptedException(path: String) : DocumentException("파일이 손상되었습니다: $path")
class InsufficientStorageException(required: Long, available: Long) :
    DocumentException("저장 공간 부족 (필요: $required, 사용 가능: $available)")
class PermissionDeniedException(path: String) : DocumentException("권한이 없습니다: $path")
```

**처리 전략**:

| 에러 | 자동 복구 | 사용자 액션 |
|------|----------|------------|
| FileNotFoundException | 최근 파일 목록 확인 | 파일 경로 재선택 요청 |
| FileCorruptedException | 백업 파일(.docx.backup) 자동 복구 시도 | 복구 실패 시 새 문서 시작 제안 |
| InsufficientStorageException | 캐시 자동 정리 (최대 100MB) | 저장 공간 확보 안내 |
| PermissionDeniedException | 권한 요청 다이얼로그 표시 | 사용자 권한 승인 필요 |

**구현 예시**:
```kotlin
suspend fun loadDocument(path: String): Document {
    try {
        return fileManager.load(path)
    } catch (e: FileCorruptedException) {
        // 자동 백업 복구 시도
        val backupPath = "$path.backup"
        if (fileManager.exists(backupPath)) {
            Log.w(TAG, "Recovering from backup: $backupPath")
            return fileManager.load(backupPath)
        } else {
            throw DocumentRecoveryFailedException("백업 파일을 찾을 수 없습니다.")
        }
    }
}
```

#### 13.2.2 파일 저장 에러

**처리 전략**:
- 임시 파일에 먼저 저장 → 검증 → 원본 파일 원자적 교체
- 저장 실패 시 임시 파일 유지 (다른 위치에 저장 가능)
- 자동 저장 실패: 재시도 (최대 3회, 지수 백오프)

---

### 13.3 렌더링 에러

#### 13.3.1 Out of Memory (OOM)

**발생 시나리오**:
- 대용량 이미지 로드
- 고해상도 렌더링 버퍼 생성
- 100페이지 이상 문서 처리

**처리 전략**:
1. **1단계**: 메모리 압박 감지 (onTrimMemory)
   - 비트맵 캐시 정리
   - 오프스크린 버퍼 해제

2. **2단계**: OOM 발생 시
   - 저해상도 렌더링으로 폴백 (픽셀 밀도 50% 감소)
   - 레이어별 순차 렌더링 (합성 렌더링 대신)

3. **3단계**: 계속 실패 시
   - 사용자 알림: "메모리 부족으로 문서 표시 품질 저하"
   - 텍스트 전용 모드 제안

**구현 예시**:
```kotlin
fun renderPage(page: Int): Bitmap {
    try {
        return highQualityRender(page)
    } catch (e: OutOfMemoryError) {
        Log.e(TAG, "OOM in high quality render, fallback to low quality")
        System.gc() // 명시적 가비지 컬렉션
        return lowQualityRender(page)
    }
}
```

#### 13.3.2 GPU 가속 실패

**처리 전략**:
- OpenGL ES 초기화 실패 → CPU 렌더링으로 폴백
- 성능 경고 표시: "GPU 가속을 사용할 수 없어 성능이 저하될 수 있습니다"

---

### 13.4 데이터 일관성 에러

#### 13.4.1 잘못된 DocumentPosition

**발생 시나리오**:
- 삭제된 Paragraph를 참조
- 범위를 벗어난 Run 인덱스
- 좌표 변환 실패

**처리 전략**:
```kotlin
fun setCursor(position: DocumentPosition) {
    if (!isValidPosition(position)) {
        // 가장 가까운 유효 위치로 조정
        val nearestValid = findNearestValidPosition(position)
        Log.w(TAG, "Invalid position adjusted: $position → $nearestValid")
        actualPosition = nearestValid
    } else {
        actualPosition = position
    }
}
```

#### 13.4.2 순환 참조 방지

**처리 전략**:
- Document 저장 전 구조 검증 (validateDocumentStructure)
- 순환 참조 감지 시 SerializationException 발생
- 개발 단계: assert로 조기 감지

---

### 13.5 사용자 입력 에러

#### 13.5.1 잘못된 LaTeX 문법

**처리 전략**:
```kotlin
fun insertFormula(latex: String): MathElement? {
    if (!validateLatex(latex)) {
        // 사용자에게 구문 오류 표시
        showLatexSyntaxError(latex, findErrorPosition(latex))
        return null
    }
    return createMathElement(latex)
}
```

#### 13.5.2 지원하지 않는 이미지 형식

**처리 전략**:
- 지원 형식: PNG, JPEG, GIF, WebP
- 미지원 형식 → 형식 변환 시도 (BitmapFactory)
- 변환 실패 → 사용자 알림 + 지원 형식 안내

---

### 13.6 예외 클래스 계층

```kotlin
// 최상위 예외
sealed class DocunoteException(message: String) : Exception(message)

// 문서 관련
sealed class DocumentException(message: String) : DocunoteException(message)
class InvalidDocumentException(message: String) : DocumentException(message)
class DocumentRecoveryFailedException(message: String) : DocumentException(message)

// 파일 I/O 관련
class FileNotFoundException(val path: String) : DocumentException("파일을 찾을 수 없습니다: $path")
class FileCorruptedException(val path: String) : DocumentException("파일이 손상되었습니다: $path")
class InsufficientStorageException(val required: Long, val available: Long) :
    DocumentException("저장 공간 부족")
class PermissionDeniedException(val path: String) : DocumentException("권한이 없습니다: $path")

// 렌더링 관련
sealed class RenderingException(message: String) : DocunoteException(message)
class OutOfMemoryException(message: String) : RenderingException(message)
class RenderingTimeoutException(message: String) : RenderingException(message)

// 직렬화 관련
sealed class SerializationException(message: String) : DocunoteException(message)
class XmlParsingException(message: String) : SerializationException(message)
class XmlGenerationException(message: String) : SerializationException(message)

// 좌표 계산 관련
class InvalidPositionException(message: String) : DocunoteException(message)
class CoordinateConversionException(message: String) : DocunoteException(message)
```

---

### 13.7 로깅 및 모니터링

**로그 레벨 정책**:
- **ERROR**: 사용자에게 영향을 주는 에러 (저장 실패, 렌더링 실패)
- **WARN**: 자동 복구된 에러 (백업 파일 사용, 저해상도 렌더링)
- **INFO**: 주요 이벤트 (문서 로드 완료, 저장 완료)
- **DEBUG**: 디버깅 정보 (좌표 변환, 레이아웃 계산)

**크래시 리포트**:
- v0.x: 로컬 로그 파일 저장 (선택적)
- v1.0+: Firebase Crashlytics 연동 고려

---

### 13.8 테스트 전략

**에러 시나리오 테스트**:
- 파일 손상 시뮬레이션
- 저장 공간 부족 시뮬레이션
- 메모리 압박 상황 재현
- 잘못된 사용자 입력 케이스

**복구 메커니즘 테스트**:
- 백업 파일 복구 자동화 테스트
- 저해상도 렌더링 폴백 검증
- 위치 조정 로직 검증

---

## 14. 문서 마무리

**문서 버전**: 0.7
**다음 단계**: Low-Level Design (LLD) 작성
**검토 필요 사항**:
- 수식 렌더링 라이브러리 선정
- UI 프레임워크 선택 (Compose vs Custom View)
- .docx XML 파싱/생성 라이브러리 평가
