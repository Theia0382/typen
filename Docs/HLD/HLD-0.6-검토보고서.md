# HLD 0.6 최종 검토 보고서

**검토 일자**: 2025-10-07
**검토 대상**: Docunote HLD 버전 0.6
**검토자**: Design Architect (Claude)

---

## 1. 전체 평가

**완성도**: 78/100

**주요 강점**:
- Clean Architecture + MVVM 기반의 명확한 계층 구조
- .docx 표준 완전 준수 원칙 확립
- 상세한 데이터 플로우 문서화 (4.2, 4.3)
- PositionCalculator 중앙화를 통한 좌표 변환 체계
- Mermaid 다이어그램을 활용한 가독성 높은 플로우 표현

**주요 약점**:
- 핵심 도메인 모델 정의 누락 (Document, Section, Paragraph 등)
- 메모리 관리 전략 부재 (안드로이드 환경에서 치명적)
- 문서 저장 플로우 미작성 (로드만 있고 저장 없음)
- 에러 처리 전략 부재
- Renderer 인터페이스 및 공통 계약 누락
- 이벤트 시스템 설계 부재

**남은 과제** (우선순위 HIGH):
1. 섹션 7.4 "메모리 관리" 추가
2. 섹션 4.5 "문서 저장 플로우" 추가
3. 섹션 8.2.1 "핵심 도메인 모델" 추가
4. 섹션 8.1에 Renderer 공통 인터페이스 및 개별 Renderer 인터페이스 추가
5. 섹션 13 "에러 처리 전략" 추가

---

## 2. 렌더러 컴포넌트 위치 평가

### 현재 구조 분석

**현재 상태**:
```
3.2.2 텍스트 편집 모듈
  - TextRenderer (주요 컴포넌트로 명시)

3.2.3 손글씨 모듈
  - HandwritingRenderer (주요 컴포넌트로 명시)

3.2.4 도형 모듈
  - ShapeRenderer (주요 컴포넌트로 명시)

3.2.5 이미지 모듈
  - ImageRenderer (주요 컴포넌트로 명시)

3.2.6 수식 모듈
  - FormulaRenderer (주요 컴포넌트로 명시)

3.2.8 렌더링 모듈
  - CompositeRenderer (전체 조정)
  - LayerManager (레이어 순서 관리)
  - ViewportManager (화면 영역 관리)
```

**현재 구조의 장점**:
1. **도메인 지식 활용**: 각 Renderer는 자신의 도메인 모델을 잘 알고 있음
   - TextRenderer는 Paragraph, Run 구조를 이해
   - HandwritingRenderer는 Stroke, DrawingElement를 이해
   - 렌더링 로직이 도메인의 "시각적 표현"으로 자연스럽게 위치

2. **모듈 독립성 유지**: 각 모듈이 자신의 렌더링 책임을 완전히 캡슐화
   - 텍스트 렌더링 방식 변경 시 텍스트 모듈만 수정
   - 손글씨 최적화 시 손글씨 모듈만 수정

3. **단일 책임 원칙 준수**: 각 Renderer는 "자신의 도메인을 어떻게 그릴지"만 담당

**현재 구조의 단점**:
1. **렌더링 전략 분산**: 최적화 전략(더블 버퍼링, 부분 렌더링)이 여러 모듈에 흩어질 위험
2. **공통 인터페이스 부재**: CompositeRenderer가 각 Renderer를 어떻게 호출하는지 불명확
3. **레이어 합성 계약 모호**: 각 Renderer의 출력 형식(Canvas? Bitmap?)이 명시되지 않음

### 대안 구조 제시

**대안 1**: 모든 Renderer를 렌더링 모듈로 통합
```
3.2.8 렌더링 모듈
  - CompositeRenderer (전체 조정)
  - TextRenderer
  - HandwritingRenderer
  - ShapeRenderer
  - ImageRenderer
  - FormulaRenderer
  - LayerManager
  - ViewportManager
```

**장점**:
- 렌더링 전략의 중앙화
- 일관된 최적화 적용 용이
- 렌더링 성능 프로파일링 용이

**단점**:
- 렌더링 모듈이 모든 도메인 모델을 알아야 함 (의존성 역전 위반)
- 도메인 변경 시 렌더링 모듈도 수정 필요 (결합도 증가)
- 각 도메인 모듈의 독립성 저하

**대안 2**: 현재 구조 유지 + 공통 인터페이스 추가 (하이브리드)
```
3.2.8 렌더링 모듈
  - Renderable 인터페이스 정의
  - CompositeRenderer (Renderable을 통해 각 모듈 조정)

각 도메인 모듈:
  - XXXRenderer implements Renderable
```

**장점**:
- 도메인 지식 활용 + 렌더링 전략 중앙화 모두 달성
- 의존성 역전 원칙 준수 (인터페이스를 통한 계약)
- 모듈 독립성 유지하면서 일관된 렌더링 파이프라인 제공

**단점**:
- 인터페이스 설계 복잡도 증가 (추상화 레벨 결정 어려움)

### 권장 방안

**결론**: **대안 2 (현재 구조 유지 + 공통 인터페이스 추가)** 채택

**근거**:
1. **Clean Architecture 원칙 준수**:
   - Renderer는 각 모듈의 Presentation 계층 컴포넌트
   - 도메인 모델을 "어떻게 표현할지"는 도메인과 밀접한 책임
   - 공통 인터페이스(Renderable)를 통해 렌더링 모듈과 계약

2. **확장성 확보**:
   - 새 모듈 추가 시 Renderable만 구현하면 됨
   - 렌더링 전략 변경 시 CompositeRenderer만 수정

3. **성능 최적화 가능**:
   - CompositeRenderer가 부분 렌더링, 더블 버퍼링 등 공통 전략 적용
   - 각 Renderer는 자신의 도메인별 최적화에 집중

**구현 제안**:

```kotlin
// 8.1.8에 추가할 인터페이스

/**
 * 렌더링 가능한 컴포넌트의 공통 인터페이스
 * 모든 Renderer는 이 인터페이스를 구현하여 CompositeRenderer와 계약
 */
interface Renderable {
    /**
     * 지정된 Canvas에 컨텐츠 렌더링
     * @param canvas 렌더링 대상 Canvas
     * @param viewport 화면 영역 (픽셀 좌표)
     * @param zoomLevel 확대/축소 비율
     * @param document 렌더링할 문서
     */
    fun render(
        canvas: Canvas,
        viewport: Rect,
        zoomLevel: Float,
        document: Document
    )

    /**
     * 렌더링 레이어 타입 반환
     * @return 이 Renderer가 담당하는 레이어
     */
    fun getLayerType(): RenderLayer

    /**
     * 렌더링 준비 완료 여부
     * @return 렌더링 가능 상태 여부
     */
    fun isReady(): Boolean
}

/**
 * CompositeRenderer 인터페이스
 * 모든 Renderer를 조율하여 최종 화면 생성
 */
interface CompositeRenderer {
    /**
     * Renderer 등록
     * @param renderer 등록할 Renderer (Renderable 구현체)
     */
    fun registerRenderer(renderer: Renderable)

    /**
     * 전체 레이어 합성 및 렌더링
     * @param canvas 최종 렌더링 대상 Canvas
     * @param viewport 화면 영역
     * @param zoomLevel 확대/축소 비율
     */
    fun compositeRender(
        canvas: Canvas,
        viewport: Rect,
        zoomLevel: Float
    )

    /**
     * LayerManager 조회
     */
    fun getLayerManager(): LayerManager
}
```

**추가 문서화 필요**:
- 4.4 "레이어 합성 플로우"를 보완하여 Renderable 인터페이스 사용 명시
- 6.3 "렌더링 및 레이어 설계"에 이 구조 추가

---

## 3. 누락된 인터페이스 탐색

### 3.2 섹션의 주요 컴포넌트 목록

| 모듈 | 주요 컴포넌트 | 8.1 정의 여부 | 비고 |
|------|-------------|-------------|------|
| **3.2.1 문서 관리** | DocumentRepository | ✅ 8.1.1 | |
| | FileManager | ❌ | DocumentRepository 내부 구현 가능 |
| | DocumentSerializer | ❌ | **HIGH 우선순위** |
| **3.2.2 텍스트 편집** | TextEditorEngine | ✅ 8.1.2 | |
| | TextFormatManager | ❌ | MEDIUM 우선순위 |
| | ParagraphManager | ❌ | MEDIUM 우선순위 |
| | TextRenderer | ❌ | **HIGH 우선순위** |
| **3.2.3 손글씨** | StrokeEngine | ✅ 8.1.3 | |
| | PressureSensitivityHandler | ❌ | LOW (StrokeEngine 내부) |
| | HandwritingRenderer | ❌ | **HIGH 우선순위** |
| | PenToolManager | ❌ | LOW (StrokeEngine 내부) |
| **3.2.4 도형** | ShapeFactory | ❌ | LOW (ShapeEngine 내부) |
| | ShapeTransformer | ❌ | LOW (ShapeEngine 내부) |
| | ShapeRenderer | ❌ | **HIGH 우선순위** |
| | (ShapeEngine) | ✅ 8.1.4 | |
| **3.2.5 이미지** | ImageLoader | ❌ | LOW (ImageEngine 내부) |
| | ImageTransformer | ❌ | LOW (ImageEngine 내부) |
| | ImageRenderer | ❌ | **HIGH 우선순위** |
| | (ImageEngine) | ✅ 8.1.5 | |
| **3.2.6 수식** | LaTeXParser | ❌ | MEDIUM 우선순위 |
| | FormulaRenderer | ❌ | **HIGH 우선순위** |
| | FormulaLayoutManager | ❌ | LOW (FormulaEngine 내부) |
| | (FormulaEngine) | ✅ 8.1.6 | |
| **3.2.7 레이아웃** | SectionManager | ❌ | MEDIUM 우선순위 |
| | LayoutEngine | ✅ 8.1.7 | |
| | CoordinateSystem | ❌ | LOW (PositionCalculator 내부) |
| | PositionCalculator | ✅ 8.1.7 | |
| **3.2.8 렌더링** | CompositeRenderer | ❌ | **HIGH 우선순위** |
| | LayerManager | ✅ 8.1.8 | |
| | ViewportManager | ✅ 8.1.8 | |
| | (RenderingEngine) | ✅ 8.1.8 | CompositeRenderer와 관계 불명확 |
| **3.2.9 UI** | MainEditorView | ❌ | LOW (별도 UI LLD에서) |
| | ToolbarManager | ❌ | LOW (별도 UI LLD에서) |
| | PageThumbnailView | ❌ | LOW (별도 UI LLD에서) |
| | TabNavigator | ❌ | LOW (별도 UI LLD에서) |

### 누락된 인터페이스 우선순위

| 컴포넌트 | 모듈 | 우선순위 | 이유 |
|---------|------|---------|------|
| **DocumentSerializer** | 3.2.1 | **HIGH** | 4.1 문서 로드 플로우에서 핵심 역할, .docx ZIP + XML 변환 담당, 복잡한 독립 책임 |
| **Renderable** (공통) | 3.2.8 | **HIGH** | 모든 Renderer의 공통 계약, CompositeRenderer와의 인터페이스 |
| **CompositeRenderer** | 3.2.8 | **HIGH** | 4.4 레이어 합성 플로우의 조정자, RenderingEngine과의 관계 명확화 필요 |
| **TextRenderer** | 3.2.2 | **HIGH** | Renderable 구현체, 텍스트 렌더링 전략 정의 |
| **HandwritingRenderer** | 3.2.3 | **HIGH** | Renderable 구현체, 벡터 경로 렌더링 전략 정의 |
| **ShapeRenderer** | 3.2.4 | **HIGH** | Renderable 구현체, 도형 렌더링 전략 정의 |
| **ImageRenderer** | 3.2.5 | **HIGH** | Renderable 구현체, 이미지 변형 및 렌더링 전략 정의 |
| **FormulaRenderer** | 3.2.6 | **HIGH** | Renderable 구현체, LaTeX 렌더링 결과 표시 |
| ParagraphManager | 3.2.2 | MEDIUM | TextEditorEngine에 통합 가능하나, 단락 관리는 독립적 책임으로 분리 시 단일 책임 원칙 준수 |
| TextFormatManager | 3.2.2 | MEDIUM | 서식 적용 로직이 복잡하므로 분리 권장 |
| SectionManager | 3.2.7 | MEDIUM | Section 기반 레이아웃은 HLD 핵심 설계이므로 명시적 인터페이스 유용 |
| LaTeXParser | 3.2.6 | MEDIUM | 외부 라이브러리 통합 지점, 테스트를 위해 인터페이스 정의 권장 |
| FileManager | 3.2.1 | LOW | DocumentRepository 내부 구현 가능 |
| PressureSensitivityHandler | 3.2.3 | LOW | StrokeEngine의 내부 구현 세부사항 |
| PenToolManager | 3.2.3 | LOW | StrokeEngine의 내부 구현 세부사항 |
| ShapeFactory | 3.2.4 | LOW | Factory 패턴은 ShapeEngine 내부 구현 세부사항 |
| ShapeTransformer | 3.2.4 | LOW | ShapeEngine 내부 구현 가능 |
| ImageLoader | 3.2.5 | LOW | ImageEngine 내부에서 Coil/Glide 라이브러리 래핑 |
| ImageTransformer | 3.2.5 | LOW | ImageEngine 내부 구현 가능 |
| FormulaLayoutManager | 3.2.6 | LOW | FormulaEngine 내부 구현 가능 |
| CoordinateSystem | 3.2.7 | LOW | PositionCalculator의 내부 구현 세부사항 |
| UI 모듈 컴포넌트 | 3.2.9 | LOW | HLD 범위 외, 별도 UI LLD에서 상세 정의 |

### 권장 사항

**즉시 추가 필요 (HIGH)**:

1. **섹션 8.1.1에 DocumentSerializer 인터페이스 추가**:
```kotlin
interface DocumentSerializer {
    /**
     * .docx 파일을 Document 객체로 역직렬화
     * @param zipInputStream .docx ZIP 파일 스트림
     * @return 파싱된 Document 객체
     * @throws InvalidDocumentException 파일 형식 오류
     */
    suspend fun deserialize(zipInputStream: InputStream): Document

    /**
     * Document 객체를 .docx 파일로 직렬화
     * @param document 저장할 Document 객체
     * @param zipOutputStream .docx ZIP 파일 출력 스트림
     * @throws IOException 저장 실패
     */
    suspend fun serialize(document: Document, zipOutputStream: OutputStream)

    /**
     * .docx 파일 유효성 검사
     * @param zipInputStream .docx ZIP 파일 스트림
     * @return 유효성 검사 결과
     */
    suspend fun validate(zipInputStream: InputStream): ValidationResult
}

data class ValidationResult(
    val isValid: Boolean,
    val errors: List<String> = emptyList()
)
```

2. **섹션 8.1.8에 Renderable 공통 인터페이스 추가** (위 섹션 2에서 제시한 내용)

3. **섹션 8.1.8에 CompositeRenderer 인터페이스 추가** (위 섹션 2에서 제시한 내용)

4. **섹션 8.1.2~8.1.6에 각 Renderer 인터페이스 추가**:
   - TextRenderer, HandwritingRenderer, ShapeRenderer, ImageRenderer, FormulaRenderer
   - 모두 Renderable 인터페이스 구현
   - 각 도메인별 특화 메서드 추가 가능

**검토 후 추가 (MEDIUM)**:

5. **ParagraphManager**: TextEditorEngine과의 책임 분리 검토 후 결정
6. **SectionManager**: LayoutEngine과의 책임 분리 검토 후 결정
7. **LaTeXParser**: 라이브러리 선정 후 인터페이스 정의

**추가 불필요 (LOW)**:
- 나머지 컴포넌트는 각 Engine 내부 구현으로 처리

---

## 4. 메모리 관리 전략 누락 보고

### 현재 상태

**확인 결과**: 섹션 7 "비기능 요구사항 대응"에 메모리 관리 전략이 **완전히 누락**되어 있음

**현재 포함된 비기능 요구사항**:
- 7.1 성능 (120Hz 지원)
- 7.2 데이터 일관성 (디바이스 독립적 레이아웃)
- 7.3 확장성 (모듈 간 느슨한 결합)

### 누락의 영향

**안드로이드 메모리 제약**:
- 앱당 힙 크기 제한: 일반적으로 256MB~512MB (디바이스마다 다름)
- 대형 태블릿도 1GB 이상 할당 받기 어려움

**위험 시나리오**:

1. **대용량 문서 로드 실패**:
   - 100페이지 문서 = 최소 100개 Section, 수백~수천 개 Paragraph
   - 각 Paragraph에 텍스트 + 손글씨 + 이미지 혼재
   - 모든 페이지를 메모리에 로드 시 수백 MB 사용 → **OOM 발생**

2. **고해상도 이미지 다수 포함 시**:
   - 4K 이미지 1개 = 약 30MB (비압축 Bitmap)
   - 10개 이미지 = 300MB
   - 이미지만으로도 힙 한계 도달 → **앱 크래시**

3. **장시간 편집 시 메모리 누수**:
   - Undo/Redo 스택이 무한 증가
   - 렌더링 캐시가 계속 누적
   - 사용하지 않는 페이지도 메모리에 상주 → **점진적 성능 저하**

4. **멀티태스킹 환경**:
   - 사용자가 앱 전환 후 복귀 시 메모리 부족으로 앱 재시작
   - 작업 중인 내용 손실 위험

### 권장 조치

**섹션 7.4 "메모리 관리" 추가 필요** (우선순위: **HIGH**)

**포함할 내용**:

```markdown
### 7.4 메모리 관리

**요구사항**: 대용량 문서(100페이지+) 안정적 처리, 고해상도 이미지 다수 지원

**대응 전략**:

#### 7.4.1 페이지 단위 지연 로딩 (Lazy Loading)

**원칙**: 현재 뷰포트 ±2 페이지만 메모리에 로드, 나머지는 필요 시 로드

**구현 방식**:
- ViewportManager가 현재 화면 영역 추적
- LayoutEngine이 화면 범위 벗어난 페이지의 Paragraph 언로드
- 스크롤 시 필요한 페이지만 동적 로드
- LRU (Least Recently Used) 캐시로 오래된 페이지 자동 해제

**기대 효과**:
- 100페이지 문서도 5페이지분 메모리만 사용
- 메모리 사용량 최대 90% 절감

#### 7.4.2 이미지 레벨별 캐싱

**원칙**: 용도별로 다른 해상도 이미지 유지

**구현 방식**:
- 썸네일 (PageThumbnailView용): 최대 200x200px
- 미리보기 (일반 줌 레벨): 화면 크기에 맞춤
- 원본 (최대 줌 또는 내보내기용): 필요 시에만 로드
- ImageLoader가 3단계 캐싱 전략 구현

**기대 효과**:
- 페이지 미리보기 시 메모리 사용량 95% 절감
- 고해상도 이미지 10개 → 30MB에서 3MB로 감소

#### 7.4.3 비트맵 풀링 (Bitmap Pooling)

**원칙**: 비트맵 객체 재사용으로 GC 압력 감소

**구현 방식**:
- BitmapFactory.Options.inBitmap 사용
- 고정 크기 비트맵 풀 유지 (예: 10개)
- 렌더링 후 비트맵을 풀에 반환하여 재사용

**기대 효과**:
- GC 빈도 감소로 UI 버벅임 방지
- 메모리 할당/해제 오버헤드 절감

#### 7.4.4 메모리 압박 감지 및 대응

**원칙**: 시스템 메모리 부족 시 능동적 대응

**구현 방식**:
- Application.onTrimMemory() 콜백 구현
- TRIM_MEMORY_RUNNING_LOW: 비필수 캐시 해제
- TRIM_MEMORY_RUNNING_CRITICAL: 현재 페이지 외 모든 데이터 해제
- TRIM_MEMORY_UI_HIDDEN: 앱이 백그라운드로 이동 시 최대한 메모리 해제

**기대 효과**:
- 시스템에 의한 앱 강제 종료 방지
- 멀티태스킹 환경에서 안정성 향상

#### 7.4.5 약한 참조 캐시 (Weak Reference Cache)

**원칙**: GC가 필요 시 회수 가능한 캐시 사용

**구현 방식**:
- 렌더링 결과 캐시를 WeakReference로 유지
- 메모리 압박 시 GC가 자동 회수
- 캐시 미스 시 재렌더링

**기대 효과**:
- 메모리 여유 시 성능 향상
- 메모리 부족 시 자동 조정

#### 7.4.6 Undo/Redo 스택 크기 제한

**원칙**: 무한 증가 방지

**구현 방식**:
- 최대 50개 명령까지만 유지
- 오래된 명령 자동 삭제
- 메모리 압박 시 스택 크기 동적 조정

**기대 효과**:
- 장시간 편집에도 메모리 안정성 유지

#### 7.4.7 메모리 모니터링

**원칙**: 개발 및 디버그 시 메모리 사용 추적

**구현 방식**:
- Debug 빌드에서 메모리 사용량 로깅
- LeakCanary 통합으로 메모리 누수 탐지
- 성능 테스트에 메모리 프로파일링 포함

**목표 메모리 사용량**:
- 빈 문서: 50MB 이하
- 일반 문서 (10페이지, 이미지 5개): 150MB 이하
- 대용량 문서 (100페이지, 이미지 20개): 300MB 이하
```

**추가 고려사항**:
- DocumentRepository의 저장 시 메모리 효율적인 스트리밍 방식 사용
- 렌더링 시 오프스크린 버퍼 크기 최적화
- 벡터 경로 단순화로 손글씨 메모리 사용량 감소

---

## 5. HLD 0.6 평가 후 발견한 추가 개선사항

### 5.1 일관성 문제

#### 문제 1: 핵심 도메인 모델 정의 누락

**위치**: 섹션 8.2 "공통 데이터 타입"

**문제**:
- 현재 8.2에는 좌표 타입(DocumentPosition, DocumentCoordinate 등)과 서식 타입(ParagraphFormat, TextFormat)만 정의됨
- 하지만 핵심 도메인 모델의 구조가 전혀 정의되어 있지 않음:
  - Document, Section, Paragraph, Run (3.2.2에서 "주요 데이터 모델"로 언급됨)
  - DrawingElement, ImageElement, MathElement (각 모듈에서 사용)
  - Stroke, Shape (손글씨 및 도형 모듈의 핵심)

**영향**:
- **HIGH**: 각 모듈 인터페이스가 이 타입들을 참조하나, 구조가 불명확
- 구현 시 도메인 모델 설계 혼란 가능성
- .docx 구조 매핑이 어떻게 이루어지는지 이해 어려움

**해결안**:
**섹션 8.2.1 "핵심 도메인 모델" 추가** (우선순위: **HIGH**)

```markdown
### 8.2.1 핵심 도메인 모델

#### Document (문서)

.docx의 최상위 구조를 표현하는 도메인 모델

```kotlin
/**
 * 문서 전체를 표현하는 루트 엔티티
 * .docx의 <w:document> 요소에 대응
 */
class Document {
    val id: UUID
    val metadata: DocumentMetadata
    val sections: MutableList<Section>

    /**
     * 새 섹션 추가
     */
    fun addSection(section: Section)

    /**
     * 특정 섹션 제거
     */
    fun removeSection(section: Section)

    /**
     * 전체 페이지 수 계산
     */
    fun getTotalPages(): Int
}

data class DocumentMetadata(
    val title: String,
    val author: String = "",
    val createdAt: Long,
    val modifiedAt: Long
)
```

#### Section (섹션)

페이지 설정 단위를 표현하는 도메인 모델

```kotlin
/**
 * 섹션 (페이지 설정 단위)
 * .docx의 <w:sectPr> 요소에 대응
 */
class Section {
    val id: UUID
    val pageSettings: PageSettings
    val paragraphs: MutableList<Paragraph>

    /**
     * 새 단락 추가
     */
    fun addParagraph(paragraph: Paragraph)

    /**
     * 특정 단락 제거
     */
    fun removeParagraph(paragraph: Paragraph)

    /**
     * 이 섹션의 페이지 수 계산
     */
    fun getPageCount(): Int
}

/**
 * 페이지 설정
 */
data class PageSettings(
    val width_EMU: Int = 12240000,      // A4 가로 (210mm)
    val height_EMU: Int = 15840000,     // A4 세로 (297mm)
    val marginTop_EMU: Int = 1440000,   // 25.4mm
    val marginBottom_EMU: Int = 1440000,
    val marginLeft_EMU: Int = 1440000,
    val marginRight_EMU: Int = 1440000,
    val orientation: PageOrientation = PageOrientation.LANDSCAPE
)

enum class PageOrientation {
    PORTRAIT,   // 세로
    LANDSCAPE   // 가로
}
```

#### Paragraph (단락)

모든 콘텐츠를 담는 기본 단위

```kotlin
/**
 * 단락 (텍스트, 손글씨, 이미지, 수식의 컨테이너)
 * .docx의 <w:p> 요소에 대응
 */
class Paragraph {
    val id: UUID
    val format: ParagraphFormat
    val elements: MutableList<ParagraphElement>  // Run, DrawingElement, ImageElement, MathElement

    /**
     * 새 요소 추가 (Run, DrawingElement 등)
     */
    fun addElement(element: ParagraphElement)

    /**
     * 특정 요소 제거
     */
    fun removeElement(element: ParagraphElement)

    /**
     * 텍스트 Run만 필터링
     */
    fun getTextRuns(): List<Run>

    /**
     * 손글씨/도형 요소만 필터링
     */
    fun getDrawingElements(): List<DrawingElement>
}

/**
 * Paragraph 내 모든 요소의 공통 인터페이스
 */
interface ParagraphElement {
    val id: UUID
    val type: ElementType
}

enum class ElementType {
    TEXT_RUN,
    DRAWING,
    IMAGE,
    MATH
}
```

#### Run (텍스트 조각)

동일 서식의 텍스트 조각

```kotlin
/**
 * 텍스트 조각 (동일한 서식을 가진 텍스트)
 * .docx의 <w:r> 요소에 대응
 */
data class Run(
    override val id: UUID = UUID.randomUUID(),
    var text: String,
    var format: TextFormat
) : ParagraphElement {
    override val type = ElementType.TEXT_RUN

    /**
     * 텍스트 길이 (문자 수)
     */
    val length: Int get() = text.length

    /**
     * 특정 오프셋에 텍스트 삽입
     */
    fun insertText(offset: Int, newText: String)

    /**
     * 범위 삭제
     */
    fun deleteText(start: Int, end: Int)
}
```

#### DrawingElement (손글씨/도형)

벡터 기반 드로잉 요소

```kotlin
/**
 * 손글씨 또는 도형 요소
 * .docx의 <w:drawing> 요소에 대응
 */
data class DrawingElement(
    override val id: UUID = UUID.randomUUID(),
    val drawingType: DrawingType,
    val bounds: RectEMU,              // 영역
    val data: DrawingData             // Stroke 또는 Shape
) : ParagraphElement {
    override val type = ElementType.DRAWING
}

enum class DrawingType {
    HANDWRITING,   // 손글씨 스트로크
    SHAPE          // 도형
}

/**
 * 드로잉 데이터의 공통 인터페이스
 */
sealed class DrawingData

/**
 * 손글씨 스트로크 데이터
 */
data class Stroke(
    val path: Path,                  // 벡터 경로 (Android Path)
    val pressurePoints: List<PressurePoint>,  // 필압 정보
    val penType: PenType,
    val color: Int,
    val baseWidth: Float             // 기본 두께 (EMU)
) : DrawingData()

data class PressurePoint(
    val x_EMU: Int,
    val y_EMU: Int,
    val pressure: Float              // 0.0 ~ 1.0
)

/**
 * 도형 데이터
 */
sealed class Shape : DrawingData() {
    abstract val style: ShapeStyle
}

data class Line(
    val start: Point,
    val end: Point,
    override val style: ShapeStyle
) : Shape()

data class Polygon(
    val points: List<Point>,
    val closed: Boolean,
    override val style: ShapeStyle
) : Shape()

data class Point(
    val x_EMU: Int,
    val y_EMU: Int
)
```

#### ImageElement (이미지)

이미지 요소

```kotlin
/**
 * 이미지 요소
 * .docx의 <w:drawing> 내 이미지로 표현
 */
data class ImageElement(
    override val id: UUID = UUID.randomUUID(),
    val imageUri: Uri,               // 이미지 파일 URI
    val bounds: RectEMU,             // 표시 영역
    val transform: Matrix = Matrix() // 회전, 자르기 등
) : ParagraphElement {
    override val type = ElementType.IMAGE
}
```

#### MathElement (수식)

LaTeX 수식 요소

```kotlin
/**
 * 수식 요소
 * .docx의 <m:oMath> 요소에 대응
 */
data class MathElement(
    override val id: UUID = UUID.randomUUID(),
    val latex: String,               // LaTeX 문자열
    val isInline: Boolean,           // true: 인라인, false: 블록
    val renderedBitmap: Bitmap? = null  // 렌더링 캐시
) : ParagraphElement {
    override val type = ElementType.MATH
}
```
```

#### 문제 2: 문서 저장 플로우 누락

**위치**: 섹션 4 "데이터 흐름"

**문제**:
- 4.1 "문서 로드 플로우" ✅ 존재
- 4.2 "텍스트 입력 플로우" ✅ 존재
- 4.3 "손글씨 입력 플로우" ✅ 존재
- 4.4 "레이어 합성 플로우" ✅ 존재
- 4.5 "문서 저장 플로우" ❌ **누락**

**영향**:
- **HIGH**: .docx 저장은 로드만큼 복잡 (ZIP 생성, XML 직렬화, 미디어 파일 포함)
- DocumentSerializer의 역할이 로드에만 명시되고 저장은 불명확
- 저장 실패 처리, 임시 파일 관리, 원자적 저장 전략 등이 정의되지 않음

**해결안**:
**섹션 4.5 "문서 저장 플로우" 추가** (우선순위: **HIGH**)

```markdown
### 4.5 문서 저장 플로우

```mermaid
flowchart TD
    A[사용자 저장 요청] --> B[UI Layer]
    B --> C[DocumentRepository.saveDocument]
    C --> D[DocumentSerializer.serialize]
    D --> E[Document → XML 변환]
    E --> F[각 요소 직렬화]
    F --> G{이미지 존재?}
    G -->|Yes| H[미디어 파일 복사]
    G -->|No| I[ZIP 구조 생성]
    H --> I
    I --> J[임시 파일에 ZIP 생성]
    J --> K{저장 성공?}
    K -->|Yes| L[원본 파일 교체<br/>원자적 저장]
    K -->|No| M[임시 파일 삭제<br/>에러 반환]
    L --> N[파일 시스템에 쓰기]
    N --> O[저장 완료]
    M --> P[사용자에게 에러 표시]
```

**프로세스 설명**:

1. **사용자 저장 요청**: UI에서 저장 버튼 클릭 또는 자동 저장 트리거
2. **DocumentRepository 호출**: `saveDocument(document, path)` 호출
3. **DocumentSerializer 직렬화 시작**: `serialize(document, outputStream)`
4. **Document → XML 변환**:
   - Document → `<w:document>` 루트 요소
   - Section → `<w:sectPr>` 섹션 설정
   - Paragraph → `<w:p>` 단락
   - Run → `<w:r>` 텍스트 조각
5. **각 요소 직렬화**:
   - DrawingElement → `<w:drawing>` (DrawingML 형식)
   - ImageElement → `<w:drawing>` + 미디어 파일 참조
   - MathElement → `<m:oMath>` Office MathML
6. **미디어 파일 처리**:
   - 이미지 파일을 `word/media/` 디렉터리에 복사
   - 관계 파일 (`word/_rels/document.xml.rels`) 생성
7. **ZIP 구조 생성**:
   ```
   document.docx (ZIP)
   ├── [Content_Types].xml
   ├── _rels/
   │   └── .rels
   ├── word/
   │   ├── document.xml       (핵심 콘텐츠)
   │   ├── styles.xml
   │   ├── _rels/
   │   │   └── document.xml.rels
   │   └── media/
   │       ├── image1.png
   │       └── image2.jpg
   └── docProps/
       ├── app.xml
       └── core.xml
   ```
8. **임시 파일에 저장**:
   - 원본 파일 손상 방지를 위해 `{파일명}.tmp` 먼저 생성
   - ZIP 스트림에 모든 파일 작성
9. **원자적 저장**:
   - 임시 파일 저장 성공 시 원본 파일을 `.bak`로 백업
   - 임시 파일을 원본 파일명으로 이동 (원자적 연산)
   - 백업 파일 삭제
10. **에러 처리**:
    - 저장 실패 시 임시 파일 삭제
    - 원본 파일 유지 (데이터 손실 방지)
    - 사용자에게 명확한 에러 메시지 표시

**핵심 설계 포인트**:

- **원자적 저장 (Atomic Save)**: 저장 중 앱 크래시 시에도 원본 파일 손상 방지
- **메모리 효율적 스트리밍**: 큰 문서도 메모리에 전체 로드 없이 스트리밍 방식으로 저장
- **증분 저장 불가**: .docx는 ZIP 구조이므로 전체 파일 재작성 필요 (부분 수정 불가)
- **자동 저장 전략**:
  - 주기적 자동 저장 (예: 5분마다)
  - 중요 작업 후 자동 저장 (예: 이미지 삽입 후)
  - 앱 백그라운드 이동 시 저장
```

#### 문제 3: 에러 처리 전략 부재

**위치**: 전체 HLD

**문제**:
- 에러 처리 언급이 거의 없음
- 8.1 인터페이스에 일부 예외만 명시 (DocumentRepository.loadDocument throws FileNotFoundException)
- 다음 시나리오의 에러 처리 불명확:
  - 파일 로드 실패 (손상된 .docx, 권한 부족)
  - 메모리 부족 (OOM)
  - 렌더링 실패
  - LaTeX 파싱 실패
  - 파일 저장 실패

**영향**:
- **MEDIUM**: 사용자 경험 저하 (앱 크래시, 데이터 손실)
- 디버깅 어려움

**해결안**:
**섹션 13 "에러 처리 전략" 추가** (우선순위: **MEDIUM**)

```markdown
## 13. 에러 처리 전략

### 13.1 에러 분류

#### 13.1.1 복구 가능 에러 (Recoverable Errors)
사용자 조치 또는 재시도로 해결 가능

**예시**:
- 파일 권한 부족 → 권한 요청
- 네트워크 타임아웃 → 재시도 (v1.0 클라우드 기능)
- 임시 메모리 부족 → 캐시 해제 후 재시도

**처리 방식**:
- 사용자에게 명확한 에러 메시지 및 해결 방법 제시
- 자동 재시도 (최대 3회, 지수 백오프)
- 대체 동작 제공 (예: 저해상도 이미지로 대체)

#### 13.1.2 복구 불가능 에러 (Unrecoverable Errors)
앱 재시작 또는 사용자 개입 없이 해결 불가

**예시**:
- 손상된 .docx 파일
- 지원하지 않는 .docx 버전
- 심각한 메모리 부족 (OOM)
- 필수 리소스 누락

**처리 방식**:
- 안전한 상태로 우아한 종료 (Graceful Degradation)
- 에러 로그 기록 (디버깅용)
- 사용자에게 명확한 에러 설명 및 복구 불가 안내

#### 13.1.3 프로그래밍 에러 (Programming Errors)
개발 단계에서 발견해야 하는 버그

**예시**:
- NullPointerException
- IndexOutOfBoundsException
- IllegalStateException

**처리 방식**:
- Debug 빌드: 즉시 크래시 (조기 발견)
- Release 빌드: 에러 로그 + 안전한 폴백 동작

### 13.2 모듈별 에러 처리

#### 13.2.1 문서 관리 모듈

**파일 로드 실패**:
```kotlin
sealed class LoadDocumentError {
    object FileNotFound : LoadDocumentError()
    object PermissionDenied : LoadDocumentError()
    object CorruptedFile : LoadDocumentError()
    object UnsupportedFormat : LoadDocumentError()
    data class UnknownError(val cause: Throwable) : LoadDocumentError()
}

// DocumentRepository 인터페이스 개선
suspend fun loadDocument(path: String): Result<Document, LoadDocumentError>
```

**파일 저장 실패**:
```kotlin
sealed class SaveDocumentError {
    object InsufficientSpace : SaveDocumentError()
    object PermissionDenied : SaveDocumentError()
    object WriteError : SaveDocumentError()
    data class UnknownError(val cause: Throwable) : SaveDocumentError()
}

suspend fun saveDocument(document: Document, path: String): Result<Unit, SaveDocumentError>
```

#### 13.2.2 텍스트 편집 모듈

**에러 시나리오**: 거의 없음 (사용자 입력은 항상 유효)

**방어적 처리**:
- 빈 문자열 삽입 무시
- 잘못된 DocumentPosition 전달 시 가장 가까운 유효 위치로 보정

#### 13.2.3 손글씨 모듈

**스트로크 생성 실패**:
- 원인: 터치 이벤트 손실, 메모리 부족
- 처리: 불완전한 스트로크 폐기, 사용자에게 알림 없음 (재시도 유도)

#### 13.2.4 수식 모듈

**LaTeX 파싱 실패**:
```kotlin
sealed class FormulaError {
    object InvalidSyntax : FormulaError()
    object UnsupportedCommand : FormulaError()
    object RenderingFailed : FormulaError()
}

// FormulaEngine 인터페이스 개선
fun parseLatex(latex: String): Result<MathElement, FormulaError>
```

**처리 방식**:
- 파싱 실패 시 사용자에게 실시간 피드백 (빨간색 하이라이트)
- 수식 삽입 불가, 원본 LaTeX 문자열 보존

#### 13.2.5 렌더링 모듈

**렌더링 실패**:
- 원인: Canvas 할당 실패, 메모리 부족
- 처리: 해당 영역 빈 공간으로 표시, 다음 프레임에서 재시도
- 3회 연속 실패 시 사용자에게 "렌더링 문제 발생" 알림

### 13.3 전역 에러 처리

#### 13.3.1 Uncaught Exception Handler

**구현**:
```kotlin
Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
    // 에러 로그 기록
    ErrorLogger.log(throwable)

    // 현재 문서 긴급 저장 시도
    emergencySaveCurrentDocument()

    // 사용자에게 에러 다이얼로그 표시
    showCrashDialog()
}
```

#### 13.3.2 긴급 저장 (Emergency Save)

**목적**: 크래시 시 사용자 작업 손실 최소화

**전략**:
- 임시 파일에 현재 Document 저장 시도
- 저장 성공 시 다음 앱 실행 시 복구 제안
- 저장 실패 시에도 크래시 리포트 전송 (사용자 동의 시)

### 13.4 사용자 피드백

**에러 메시지 원칙**:
1. **명확성**: 무슨 일이 일어났는지 명확히 설명
2. **실행 가능성**: 사용자가 할 수 있는 조치 제시
3. **공감**: 비난하지 않고 해결 중심

**예시**:
- ❌ 나쁨: "Error 0x80004005"
- ✅ 좋음: "파일을 열 수 없습니다. 파일이 손상되었거나 지원하지 않는 형식일 수 있습니다."

### 13.5 로깅 및 모니터링

**Debug 빌드**:
- 모든 에러 콘솔 출력
- Verbose 로그 활성화

**Release 빌드**:
- ERROR 레벨 이상만 로그
- 개인정보 제거
- 필요 시 Firebase Crashlytics 등 크래시 리포팅 서비스 연동 (v1.0)
```

### 5.2 누락된 내용

#### 누락 1: 이벤트 시스템 설계

**필요성**:
- 모듈 간 통신 메커니즘이 불명확
- 문서 변경 → UI 업데이트 흐름이 정의되지 않음
- 5.2.2에서 Kotlin Flow 언급되었으나 구체적 사용 방식 없음

**우선순위**: MEDIUM

**추가 위치**: 섹션 8.1.9 "이벤트 시스템"

**내용 제안**:

```markdown
#### 8.1.9 이벤트 시스템

**목적**: 모듈 간 느슨한 결합 유지하면서 상태 변경 통신

**구현 방식**: Kotlin Flow 기반 반응형 이벤트 스트림

```kotlin
/**
 * 문서 변경 이벤트
 */
sealed class DocumentEvent {
    data class ParagraphAdded(val paragraph: Paragraph) : DocumentEvent()
    data class ParagraphRemoved(val paragraphId: UUID) : DocumentEvent()
    data class ParagraphModified(val paragraphId: UUID) : DocumentEvent()
    data class SectionAdded(val section: Section) : DocumentEvent()
    data class SectionModified(val sectionId: UUID) : DocumentEvent()
}

/**
 * 커서 이벤트
 */
sealed class CursorEvent {
    data class PositionChanged(val position: DocumentPosition) : CursorEvent()
    data class SelectionChanged(val selection: TextSelection?) : CursorEvent()
}

/**
 * 렌더링 이벤트
 */
sealed class RenderEvent {
    data class InvalidateRegion(val region: RectEMU) : RenderEvent()
    object InvalidateAll : RenderEvent()
    object RenderComplete : RenderEvent()
}

/**
 * 이벤트 버스 인터페이스
 */
interface EventBus {
    /**
     * 이벤트 발행
     */
    fun <T : Any> publish(event: T)

    /**
     * 이벤트 구독
     * @return Flow<T> 이벤트 스트림
     */
    fun <T : Any> subscribe(eventType: Class<T>): Flow<T>
}

// 사용 예시
class TextEditorViewModel(private val eventBus: EventBus) : ViewModel() {
    init {
        // 문서 변경 이벤트 구독
        eventBus.subscribe(DocumentEvent::class.java)
            .onEach { event ->
                when (event) {
                    is DocumentEvent.ParagraphModified -> {
                        // UI 업데이트
                        invalidateLayout(event.paragraphId)
                    }
                    // ...
                }
            }
            .launchIn(viewModelScope)
    }

    fun insertText(text: String) {
        // 텍스트 삽입
        textEditorEngine.insertText(text)

        // 이벤트 발행
        eventBus.publish(DocumentEvent.ParagraphModified(currentParagraph.id))
    }
}
```
```

#### 누락 2: Undo/Redo 메커니즘 상세

**필요성**:
- 8.1.2 TextEditorEngine에 undo()/redo() 존재하나 구현 방식 불명확
- Command 패턴 사용 여부, 스택 관리 방식, 메모리 제한 등 미정의
- 다른 모듈의 Undo/Redo는 어떻게 처리?

**우선순위**: LOW (v0.x에서 Undo/Redo를 제외할 수도 있음)

**추가 위치**: 섹션 11.3 "Undo/Redo 시스템 (향후 고려사항)"

**내용 제안**:

```markdown
### 11.3 Undo/Redo 시스템 (향후 고려사항)

**현재 상태**: TextEditorEngine에 undo()/redo() 메서드 정의되어 있으나, v0.x에서는 선택적 구현

**v1.0 구현 시 고려사항**:

#### Command 패턴 기반 설계

```kotlin
/**
 * 실행 취소 가능한 명령의 공통 인터페이스
 */
interface UndoableCommand {
    /**
     * 명령 실행
     */
    fun execute()

    /**
     * 명령 실행 취소
     */
    fun undo()

    /**
     * 실행 취소한 명령 재실행
     */
    fun redo()

    /**
     * 명령 설명 (UI 표시용)
     */
    fun getDescription(): String
}

/**
 * Undo/Redo 스택 관리자
 */
interface UndoManager {
    /**
     * 명령 실행 및 스택에 추가
     */
    fun execute(command: UndoableCommand)

    /**
     * 마지막 명령 실행 취소
     */
    fun undo(): Boolean

    /**
     * 실행 취소한 명령 재실행
     */
    fun redo(): Boolean

    /**
     * Undo 가능 여부
     */
    fun canUndo(): Boolean

    /**
     * Redo 가능 여부
     */
    fun canRedo(): Boolean

    /**
     * 스택 초기화
     */
    fun clear()
}
```

#### 구현 전략

1. **스택 크기 제한**: 최대 50개 명령 (메모리 관리, 7.4.6 참조)
2. **명령 병합**: 연속된 텍스트 입력을 하나의 명령으로 병합 (예: "Hello" 입력 = 1개 명령)
3. **스냅샷 vs 증분**:
   - 증분 방식: 변경 사항만 저장 (메모리 효율적)
   - 스냅샷 방식: 전체 상태 저장 (구현 간단하나 메모리 비효율)
   - **권장**: 증분 방식

#### 모듈별 Undo 명령 예시

**텍스트 편집**:
```kotlin
class InsertTextCommand(
    private val paragraph: Paragraph,
    private val position: DocumentPosition,
    private val text: String
) : UndoableCommand {
    override fun execute() {
        paragraph.insertTextAt(position, text)
    }

    override fun undo() {
        paragraph.deleteText(position, position + text.length)
    }

    override fun redo() = execute()

    override fun getDescription() = "텍스트 입력: \"$text\""
}
```

**손글씨**:
```kotlin
class AddStrokeCommand(
    private val paragraph: Paragraph,
    private val stroke: DrawingElement
) : UndoableCommand {
    override fun execute() {
        paragraph.addElement(stroke)
    }

    override fun undo() {
        paragraph.removeElement(stroke)
    }

    override fun redo() = execute()

    override fun getDescription() = "손글씨 추가"
}
```

#### 성능 고려사항

- 대용량 변경 (예: 100페이지 전체 서식 변경)의 Undo는 시간 소요
- 비동기 Undo 처리 (Kotlin Coroutines 활용)
- 진행 표시 (Progress Indicator) 제공
```

### 5.3 개선 가능 영역

#### 개선 1: 용어 일관성 강화

**현재 상태**:
- Engine, Manager, Handler 명명 규칙이 암묵적
- EMU 단위 표기가 일부만 명시적 (documentX_EMU vs RectEMU.left)

**개선 방안**:

1. **명명 규칙 명시화** - 섹션 8.0 "인터페이스 명명 규칙" 추가:
```markdown
### 8.0 인터페이스 명명 규칙

**XXXEngine**: 모듈의 최상위 퍼사드 인터페이스
- 예: TextEditorEngine, StrokeEngine, ShapeEngine
- 역할: 모듈의 모든 기능을 조율하는 진입점

**XXXManager**: 특정 영역의 상태 관리 및 조정
- 예: LayoutManager, LayerManager
- 역할: 특정 리소스나 상태의 생명주기 관리

**XXXHandler**: 이벤트 또는 입력 처리
- 예: PressureSensitivityHandler
- 역할: 특정 이벤트에 대한 반응형 처리

**XXXRenderer**: 화면 렌더링 담당
- 예: TextRenderer, HandwritingRenderer
- 역할: 도메인 모델을 Canvas에 그리기

**XXXCalculator**: 계산 전용 유틸리티
- 예: PositionCalculator
- 역할: 순수 함수적 계산 (상태 없음)
```

2. **EMU 단위 표기 일관성** - 모든 EMU 좌표 변수명에 `_EMU` 접미사:
```kotlin
// 일관된 표기
data class RectEMU(
    val left_EMU: Int,      // 명시적
    val top_EMU: Int,
    val right_EMU: Int,
    val bottom_EMU: Int
)

data class Point(
    val x_EMU: Int,         // 명시적
    val y_EMU: Int
)
```

**기대 효과**:
- 개발자가 단위 혼동 없이 코드 작성
- 좌표계 변환 버그 감소

#### 개선 2: 다이어그램 보완

**현재 상태**:
- 3.1 전체 아키텍처 (간단)
- 3.2.10 입력 처리 의존성 (입력만 다룸)
- 4.1~4.4 데이터 플로우 (각 플로우별 상세)

**개선 방안**:

1. **섹션 3.2.10에 "전체 모듈 의존성 맵" 추가**:
```mermaid
flowchart TD
    UI[UI Module]
    DOC[Document Management]
    TEXT[Text Editor]
    HAND[Handwriting]
    SHAPE[Shape]
    IMAGE[Image]
    FORMULA[Formula]
    LAYOUT[Layout Module]
    RENDER[Rendering Module]

    UI --> TEXT
    UI --> HAND
    UI --> LAYOUT

    TEXT --> LAYOUT
    HAND --> LAYOUT
    SHAPE --> LAYOUT
    IMAGE --> LAYOUT
    FORMULA --> LAYOUT

    TEXT --> DOC
    HAND --> DOC
    SHAPE --> DOC
    IMAGE --> DOC
    FORMULA --> DOC

    RENDER --> TEXT
    RENDER --> HAND
    RENDER --> SHAPE
    RENDER --> IMAGE
    RENDER --> FORMULA
    RENDER --> LAYOUT
```

2. **섹션 6.3.1에 "렌더링 파이프라인 상세" 추가**:
```mermaid
sequenceDiagram
    participant C as CompositeRenderer
    participant TR as TextRenderer
    participant HR as HandwritingRenderer
    participant SR as ShapeRenderer
    participant LM as LayerManager

    C->>LM: getLayerOrder()
    LM-->>C: [TEXT, HANDWRITING, SHAPE]

    C->>TR: render(canvas, viewport, zoom)
    TR-->>C: (텍스트 레이어 완료)

    C->>HR: render(canvas, viewport, zoom)
    HR-->>C: (손글씨 레이어 완료)

    C->>SR: render(canvas, viewport, zoom)
    SR-->>C: (도형 레이어 완료)

    C->>C: compositeAll()
    C-->>C: 최종 화면
```

3. **섹션 6.2.5에 "좌표 변환 시스템" 다이어그램 추가**:
```mermaid
flowchart LR
    A[화면 좌표<br/>x=500px, y=300px] --> B[PositionCalculator]
    B --> C{변환 타입}
    C -->|hitTest| D[DocumentPosition<br/>Section 1<br/>Paragraph 3<br/>Run 2<br/>offset=5]
    C -->|screenToDocument| E[DocumentCoordinate<br/>Section 1<br/>Paragraph 3<br/>x=2000000 EMU<br/>y=1500000 EMU]
```

**기대 효과**:
- 복잡한 상호작용의 시각적 이해도 향상
- 구현 시 참조 자료로 활용 가능

#### 개선 3: .docx 호환성 테스트 전략

**현재 상태**:
- 6.2.6 "호환성 목표"에 읽기/쓰기 호환성 명시
- 하지만 테스트 방법 미정의

**개선 방안**:
- 섹션 12 "리스크 및 대응 방안"에 "호환성 테스트 전략" 추가

**내용 제안**:
```markdown
### 12.4 .docx 호환성 테스트 전략

**목표**: MS Word, Google Docs와의 상호 운용성 보장

**테스트 케이스**:

1. **Docunote → MS Word**:
   - Docunote에서 생성한 .docx를 MS Word에서 열기
   - 텍스트, 서식, 이미지, 손글씨(DrawingML)가 올바르게 표시되는지 확인

2. **MS Word → Docunote**:
   - MS Word에서 생성한 .docx를 Docunote에서 열기
   - 지원하는 요소(텍스트, 이미지)가 올바르게 로드되는지 확인
   - 지원하지 않는 요소(표, 머리글)는 무시하고 로드되는지 확인

3. **Round-trip 테스트**:
   - Docunote에서 생성 → 저장 → 다시 열기 → 저장 → MS Word에서 열기
   - 데이터 손실 없이 왕복 변환되는지 확인

**테스트 도구**:
- 자동화: Apache POI 또는 docx4j로 XML 구조 검증
- 수동: 실제 MS Word, Google Docs에서 육안 확인
```

---

## 6. 최종 권장사항

### 우선순위 HIGH (HLD 0.7에 즉시 반영)

1. **섹션 7.4 "메모리 관리" 추가**
   - 대용량 문서 처리의 핵심
   - 안드로이드 환경에서 필수적

2. **섹션 4.5 "문서 저장 플로우" 추가**
   - 로드와 동등하게 중요한 플로우
   - 원자적 저장, 에러 처리 전략 포함

3. **섹션 8.2.1 "핵심 도메인 모델" 추가**
   - Document, Section, Paragraph, Run 등 핵심 타입 정의
   - 모든 인터페이스가 참조하는 기반

4. **섹션 8.1에 Renderer 인터페이스 추가**
   - Renderable 공통 인터페이스
   - CompositeRenderer 인터페이스
   - 각 모듈의 Renderer 인터페이스 (TextRenderer, HandwritingRenderer 등)

5. **섹션 8.1.1에 DocumentSerializer 인터페이스 추가**
   - .docx 직렬화/역직렬화의 핵심
   - 문서 저장 플로우와 연계

### 우선순위 MEDIUM (단기 개선)

6. **섹션 13 "에러 처리 전략" 추가**
   - 모듈별 에러 시나리오 및 처리 방식
   - 사용자 경험 개선

7. **섹션 8.1.9 "이벤트 시스템" 추가**
   - 모듈 간 통신 메커니즘 명확화
   - Flow 기반 반응형 아키텍처

8. **섹션 8.0 "인터페이스 명명 규칙" 추가**
   - Engine, Manager, Handler 등 용어 정의
   - 일관성 확보

9. **다이어그램 보완**
   - 전체 모듈 의존성 맵
   - 렌더링 파이프라인 시퀀스
   - 좌표 변환 시스템

### 우선순위 LOW (장기 개선)

10. **섹션 11.3 "Undo/Redo 시스템 (향후 고려사항)" 추가**
    - v0.x에서 선택적 구현
    - Command 패턴 설계

11. **EMU 단위 표기 일관성 개선**
    - 모든 EMU 좌표에 `_EMU` 접미사
    - 코드 검토 시 순차 적용

12. **호환성 테스트 전략 추가**
    - 섹션 12.4
    - 장기적 품질 보증

---

## 7. HLD 0.6 품질 평가

### 강점

1. **명확한 아키텍처 원칙**:
   - Clean Architecture + MVVM 기반
   - .docx 표준 완전 준수
   - 모듈 간 명확한 책임 분리

2. **상세한 데이터 플로우 문서화**:
   - 4.2 텍스트 입력, 4.3 손글씨 입력 플로우가 매우 상세
   - PositionCalculator 역할 명확화

3. **Mermaid 다이어그램 활용**:
   - 복잡한 플로우를 시각적으로 표현
   - 가독성 향상

4. **비기능 요구사항 고려**:
   - 성능, 데이터 일관성, 확장성 전략 수립

5. **v0.6 개선 사항**:
   - 섹션 8.1 인터페이스 설계 대폭 보완
   - 누락된 모듈 인터페이스 추가

### 약점

1. **메모리 관리 전략 부재** (치명적):
   - 안드로이드 환경에서 필수적
   - 대용량 문서 처리 불가능

2. **도메인 모델 정의 누락**:
   - Document, Section, Paragraph 등 핵심 타입 구조 불명확
   - 구현 시 혼란 가능성

3. **문서 저장 플로우 누락**:
   - 로드만 있고 저장 없음
   - .docx 직렬화 전략 불명확

4. **Renderer 인터페이스 누락**:
   - 레이어 합성 메커니즘 불명확
   - CompositeRenderer와의 계약 미정의

5. **에러 처리 전략 부재**:
   - 사용자 경험 및 디버깅에 영향

6. **이벤트 시스템 설계 부재**:
   - 모듈 간 통신 방법 불명확

### 전반적 평가

**HLD 0.6은 아키텍처 기반과 데이터 플로우 면에서 우수하나, 실제 구현에 필요한 핵심 요소들(메모리 관리, 도메인 모델, 저장 플로우, Renderer 인터페이스)이 누락되어 있습니다.**

**권장**: 위 "우선순위 HIGH" 항목들을 반영한 **HLD 0.7 버전 작성**이 필요합니다. 이를 통해 구현 가능한 완전한 설계 문서가 될 것입니다.

---

**보고서 작성 완료**
**다음 단계**: HLD 0.7 버전 작성 (위 권장사항 반영)
