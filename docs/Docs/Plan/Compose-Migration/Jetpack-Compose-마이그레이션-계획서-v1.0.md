# Jetpack Compose 마이그레이션 계획서

**문서 버전**: v1.0
**작성일**: 2025년 11월 5일
**작성자**: Design Architect
**문서 유형**: 아키텍처 및 전략 문서
**대상**: Epic 레벨 계획 수립

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 | 작성자 |
|------|------|----------|--------|
| v1.0 | 2025-11-05 | 초안 작성 | Design Architect |

---

## 1. 문서 개요

### 1.1 목적

본 문서는 Docunote Android 애플리케이션의 **Android View 시스템에서 Jetpack Compose로의 전면 마이그레이션**을 위한 고수준 전략 및 아키텍처 설계를 제공합니다.

### 1.2 범위

- 마이그레이션 전략 및 접근 방식
- 아키텍처 설계 및 패턴
- 핵심 기술 결정사항
- Phase별 목표 및 의존성
- 품질 보증 기준
- 리스크 관리 전략

### 1.3 범위 외

- 상세 구현 계획 (구현 시 별도 문서 작성)
- 파일별 변경 사항 명세
- 세부 코드 구현 가이드
- 태스크 단위 작업 분해 (Jira Epic/Story 생성 시 수행)

### 1.4 참조 문서

- [Compose 마이그레이션 타당성 분석](/Worklogs/Archive/202511/05/173312-DOCUNOTE-52-design-architect-Compose-마이그레이션-타당성-분석)
- [HLD v0.12](/Docs/HLD/docunote-hld-0.12)
- [Android Ink API 공식 문서](https://developer.android.com/jetpack/androidx/releases/ink)

---

## 2. 마이그레이션 전략

### 2.1 전략 개요: UI-First 점진적 마이그레이션

**핵심 원칙**:
1. **앱은 항상 배포 가능한 상태 유지** - 각 Phase 완료 시점에 프로덕션 배포 가능
2. **조기 가치 실현** - Phase 1-2 완료 시 Preview 기능 즉시 활용 가능
3. **리스크 분산** - 성능 크리티컬 영역은 Phase 3에서 검증 후 진행
4. **점진적 혜택** - 전체 완료를 기다리지 않고 단계별로 생산성 향상

**접근 방식**: Bottom-up + Outside-in
- **Bottom-up**: 공통 UI 컴포넌트 및 디자인 시스템부터 구축
- **Outside-in**: 주변 UI Shell → 핵심 Canvas 렌더링 순서로 마이그레이션

### 2.2 Phase 구성

#### 총 4개 Phase, 예상 기간: 16-23주 (4-6개월)

| Phase | 기간 | 목표 | 가치 실현 시점 |
|-------|------|------|---------------|
| Phase 1 | 2-3주 | Compose 인프라 구축 | 기반 확립 |
| Phase 2 | 4-6주 | UI Shell 마이그레이션 | **✅ Preview 활용 시작** (6-9주) |
| Phase 3 | 6-8주 | Canvas 레이어 마이그레이션 | 성능 검증 완료 |
| Phase 4 | 4-6주 | 전면 Compose 전환 완료 | 최종 목표 달성 |

#### Phase 간 의존성

```
Phase 1 (기반) → Phase 2 (UI Shell) → Phase 3 (Canvas) → Phase 4 (완료)
                         ↓
                    Preview 혜택 시작 (6-9주)
                                          ↓
                                    성능 검증 (12-15주)
                                          ↓
                                      Go/No-go 결정
```

**중요**: Phase 3 성능 검증에서 120Hz 목표 미달 시 **Hybrid 전략으로 전환** 가능 (여전히 Preview 혜택 유지)

### 2.3 마이그레이션 순서 결정 기준

**우선순위 1**: 독립적이고 Canvas 불필요한 컴포넌트
- ToolbarPanel (탭 UI)
- PageThumbnailPanel (LazyColumn)
- StatusBar, Dialogs

**우선순위 2**: AndroidView 래핑으로 임시 보존 가능한 컴포넌트
- MainEditorView (Phase 3-4에서 점진적 전환)

**우선순위 3**: 성능 크리티컬한 렌더링 엔진
- HandwritingRenderer (Ink API 통합)
- RenderingPipeline (Compose Canvas 전환)

---

## 3. 아키텍처 설계

### 3.1 전환 아키텍처 로드맵

#### 현재 아키텍처 (View System)
```
EditorActivity (View)
├─ MainEditorView (Canvas-based, 1,302 lines)
│  └─ RenderingPipeline
│     ├─ TextRenderer
│     ├─ HandwritingRenderer
│     └─ CursorRenderer
├─ ToolbarPanel (View)
├─ PageThumbnailPanel (View)
└─ 6 Specialized ViewModels (StateFlow)
```

#### 중간 아키텍처 (Phase 2-3: Hybrid)
```
EditorScreen (Compose)
├─ PageThumbnailPanel (Compose LazyColumn)
├─ AndroidView {
│  └─ MainEditorView (View - 임시 유지)
│     └─ RenderingPipeline (기존 유지)
└─ ToolbarPanel (Compose)
   ├─ HomeTab (Composable)
   ├─ DrawTab (Composable)
   └─ InsertTab (Composable)

✅ Preview 가능: ToolbarPanel, PageThumbnailPanel
⚠️ Preview 불가: MainEditorView (AndroidView 래핑)
```

#### 최종 아키텍처 (Phase 4: Full Compose)
```
EditorScreen (Compose)
├─ PageThumbnailPanel (Compose LazyColumn)
├─ EditorCanvas (Compose Canvas)
│  └─ ComposableRenderingPipeline
│     ├─ TextLayer (Canvas Composable)
│     ├─ InkLayer (Ink API InProgressStrokesView)
│     └─ CursorLayer (Compose Animation)
└─ ToolbarPanel (Compose)

✅ 전체 Preview 가능
✅ 단일 UI 시스템 (Compose Only)
✅ Android Ink API 활용
```

### 3.2 핵심 아키텍처 패턴

#### 3.2.1 State Management: Unidirectional Data Flow 유지

**기존 패턴 보존**:
- 6개 전문화된 ViewModel (DocumentManager, CursorViewModel, TextInputViewModel, FormattingViewModel, ParagraphViewModel, RenderingViewModel)
- StateFlow 기반 상태 관리
- MVVM 아키텍처 유지

**Compose 통합**:
```kotlin
@Composable
fun EditorScreen(
    documentManager: DocumentManager,
    cursorViewModel: CursorViewModel,
    renderingViewModel: RenderingViewModel,
    // ... 나머지 ViewModels
) {
    // StateFlow → Compose State 변환
    val documentState by documentManager.documentState.collectAsState()
    val cursorState by cursorViewModel.cursorState.collectAsState()
    val renderingState by renderingViewModel.renderingState.collectAsState()

    // Compose UI 구성
}
```

**장점**: 기존 비즈니스 로직 재사용, State 동기화 문제 최소화

#### 3.2.2 Rendering Strategy: Compose Canvas + Ink API

**텍스트 레이어**:
- Compose Canvas API 사용
- `remember()` + `derivedStateOf`로 불필요한 recomposition 방지
- TextRenderer 로직을 Canvas Composable로 변환

**손글씨 레이어**:
- **Android Ink API** 사용 (핵심 기술 결정)
- `InProgressStrokesView` Composable로 저지연 렌더링
- Front-buffer rendering으로 120Hz 목표 달성
- Motion prediction으로 체감 레이턴시 감소

**레이어 합성**:
- `Box` + `Modifier.zIndex()`로 Z-Order 제어
- Compose 레이어 시스템 활용
- Hardware acceleration 자동 적용

#### 3.2.3 Navigation: Single-Activity Compose Architecture

**현재**: EditorActivity (단일 Activity)
**전환 후**: Compose Navigation (필요 시 확장 가능)

Phase 1-4에서는 EditorActivity 내에서 `setContent { }` 사용:
```kotlin
class EditorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            DocunoteTheme {
                EditorScreen(
                    // ViewModels 주입
                )
            }
        }
    }
}
```

향후 Settings, Document Browser 등 추가 화면 필요 시 Compose Navigation 도입

#### 3.2.4 Theme & Design System

**Material 3 기반 디자인 시스템 구축**:
- `DocunoteTheme` Composable 정의
- Color scheme, Typography, Shapes 체계화
- 기존 UI 디자인과의 일관성 유지

**장점**: Preview에서 Theme 즉시 적용, 일관된 UI 스타일 관리

---

## 4. 핵심 기술 결정

### 4.1 AndroidView Wrapping 전략

**Phase 2-3 중간 단계에서 사용**:
```kotlin
@Composable
fun MainEditorViewWrapper(
    viewModel: EditorViewModel,
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { context ->
            MainEditorView(context).apply {
                this.viewModel = viewModel
                // 초기화 로직
            }
        },
        update = { view ->
            // State 변경 시 View 업데이트
        },
        modifier = modifier
    )
}
```

**목적**:
- Phase 2에서 UI Shell을 먼저 Compose로 전환
- MainEditorView는 임시로 AndroidView로 래핑
- Preview는 주변 UI에서 활용 (핵심 렌더링은 Phase 3에서 전환)

**제거 시점**: Phase 4 완료 시 AndroidView 완전 제거

### 4.2 Android Ink API 통합

**선택 근거**:
- Google 공식 Jetpack 라이브러리 (2024년 10월 출시)
- 명시적 목적: 손글씨/드로잉 앱용 저지연 렌더링
- 성능 목표: **4ms 레이턴시** (120Hz = 8.3ms 충분)
- 프로덕션 검증: Google Docs, Photos, Drive 등에서 사용

**핵심 구성요소**:
```kotlin
// 1. Strokes: 잉크 입력 및 시각적 표현
// 2. Brush: 스타일 정의 (색상, 크기, 도구 타입)
// 3. Geometry: 스트로크 조작 (지우기, 선택)
// 4. Rendering: InProgressStrokesView Composable
// 5. Live Authoring: 실시간 입력으로 최저 레이턴시
```

**통합 방식**:
```kotlin
@Composable
fun HandwritingCanvas(
    strokes: List<Stroke>,
    liveStroke: InProgressStroke?,
    modifier: Modifier = Modifier
) {
    InProgressStrokesView(
        strokes = strokes,
        inProgressStroke = liveStroke,
        brush = currentBrush,
        modifier = modifier
    )
}
```

**기술적 특징 활용**:
- Front-buffer rendering (멀티버퍼 오버헤드 회피)
- Motion prediction (Kalman Filter)
- Hardware acceleration (기본)
- Compose + View 통합 (양쪽 지원)

### 4.3 성능 최적화 접근

#### 4.3.1 Recomposition 최소화

**패턴 1: remember()로 고비용 객체 캐싱**
```kotlin
val textRenderer = remember { TextRenderer(dpi) }
val pathCache = remember { LruCache<String, Path>(100) }
```

**패턴 2: derivedStateOf로 불필요한 계산 방지**
```kotlin
val visibleParagraphs by remember {
    derivedStateOf {
        document.paragraphs.filter { viewport.intersects(it.bounds) }
    }
}
```

**패턴 3: key()로 recomposition 범위 제한**
```kotlin
LazyColumn {
    items(paragraphs, key = { it.id }) { paragraph ->
        ParagraphItem(paragraph)
    }
}
```

#### 4.3.2 Canvas 렌더링 최적화

- `DrawScope.withTransform()` 활용
- `clipRect()` + `translate()`로 viewport 최적화
- `drawIntoCanvas { nativeCanvas -> }` 필요 시 사용

#### 4.3.3 성능 모니터링

**도구**:
- Jetpack Compose Macrobenchmark
- Android Studio Profiler
- Layout Inspector (Compose 지원)

**메트릭**:
- Frame rendering time (목표: <8.3ms)
- Recomposition count
- Memory allocation
- Skipped frames

### 4.4 테스트 전략

#### 4.4.1 UI 테스트

**Compose Test 활용**:
```kotlin
@Test
fun testToolbarPanel() {
    composeTestRule.setContent {
        DocunoteTheme {
            ToolbarPanel()
        }
    }

    composeTestRule.onNodeWithText("Home").performClick()
    composeTestRule.onNodeWithContentDescription("Bold").assertIsDisplayed()
}
```

#### 4.4.2 Preview 테스트

**Preview로 다양한 상태 검증**:
```kotlin
@Preview(name = "Light Mode")
@Preview(name = "Dark Mode", uiMode = UI_MODE_NIGHT_YES)
@Composable
fun ToolbarPanelPreview() {
    DocunoteTheme {
        ToolbarPanel()
    }
}
```

#### 4.4.3 성능 테스트

Phase 3에서 HandwritingRenderer → Ink API 전환 시:
- Macrobenchmark로 stylus input latency 측정
- 120Hz 목표 달성 여부 검증
- 실패 시 Hybrid 전략으로 전환

---

## 5. Phase별 상세 목표

### Phase 1: Compose 인프라 구축 (2-3주)

**목표**: Compose 개발 환경 완비 및 디자인 시스템 구축

**주요 활동**:
- Compose BOM 및 Ink API 의존성 추가
- `DocunoteTheme` 디자인 시스템 구축
- Material 3 컴포넌트 커스터마이징
- Preview 워크플로우 확립
- 공통 Composable 컴포넌트 개발 (Button, Icon, Divider 등)

**완료 조건**:
- [ ] Compose 의존성 추가 및 빌드 성공
- [ ] Ink API 모듈 추가 (authoring, brush, geometry, rendering, strokes)
- [ ] `DocunoteTheme` 정의 및 Preview 확인
- [ ] 공통 Composable 컴포넌트 5개 이상 구현
- [ ] Preview 워크플로우 문서화

**산출물**:
- `ui/theme/Theme.kt` - Material 3 기반 테마
- `ui/components/` - 공통 Composable 라이브러리
- Preview 가이드라인 문서

**리스크**: 없음 (기존 코드 영향 없음)

---

### Phase 2: UI Shell 마이그레이션 (4-6주) ⭐ Preview 혜택 시작

**목표**: 주변 UI를 Compose로 전환하여 **Preview 기능 즉시 활용 가능**

**주요 활동**:
- `EditorActivity` → `setContent { EditorScreen() }` 전환
- `ToolbarPanel` → Compose Tabs
  - HomeTab, DrawTab, InsertTab, LayoutTab 각각 Composable로 구현
- `PageThumbnailPanel` → Compose LazyColumn
- `StatusBar` → Compose Row
- `MainEditorView` → AndroidView로 임시 래핑 (기존 View 코드 유지)

**아키텍처**:
```kotlin
@Composable
fun EditorScreen() {
    Row(modifier = Modifier.fillMaxSize()) {
        PageThumbnailPanel(modifier = Modifier.width(120.dp))

        AndroidView(
            factory = { MainEditorView(it) },  // 임시
            modifier = Modifier.weight(1f)
        )

        ToolbarPanel(modifier = Modifier.width(240.dp))
    }
}
```

**완료 조건**:
- [ ] EditorActivity에서 `setContent` 호출 성공
- [ ] ToolbarPanel 4개 탭 모두 Composable로 전환 및 Preview 확인
- [ ] PageThumbnailPanel LazyColumn 구현 및 스크롤 동작 확인
- [ ] MainEditorView AndroidView 래핑 동작 확인
- [ ] StateFlow → Compose State 통합 검증
- [ ] **✅ Preview로 UI 요구사항 전달 가능 (생산성 정상화)**

**산출물**:
- `ui/editor/EditorScreen.kt`
- `ui/toolbar/ToolbarPanel.kt` (4개 탭 Composable)
- `ui/thumbnail/PageThumbnailPanel.kt`

**리스크**: State 동기화 (ViewModel StateFlow ↔ Compose State)
**완화**: StateFlow.collectAsState() 패턴 사용

**중요**: 이 Phase 완료 시점부터 사용자는 Preview로 UI 피드백 가능 (ROI 실현 시작)

---

### Phase 3: Canvas 레이어 마이그레이션 (6-8주) ⚠️ 성능 검증 필수

**목표**: 손글씨 렌더링을 Ink API로 전환하고 **120Hz 성능 검증**

**주요 활동**:
- Android Ink API 통합
  - `InProgressStrokesView` Composable 사용
  - `Brush`, `Stroke` 모델링
  - Front-buffer rendering 활성화
- `HandwritingRenderer` → Ink API 마이그레이션
  - 기존 Path 기반 → Ink Stroke 기반
  - LRU 캐시 → Ink API 내부 관리
  - Motion prediction 활성화
- **120Hz 성능 검증** (Go/No-go 결정 포인트)
  - Snapdragon 8 Gen 2+ 디바이스 테스트
  - Macrobenchmark 프로파일링
  - 목표: 평균 레이턴시 <8.3ms

**성능 검증 기준**:
```kotlin
// Macrobenchmark
@Test
fun stylusInputLatency() {
    val metrics = measureRepeated {
        // 스타일러스 입력 → 화면 렌더링
    }

    // 성공: 평균 <8.3ms
    // 경고: 평균 8.3-16.7ms (최적화 필요)
    // 실패: 평균 >16.7ms (Hybrid 전략 전환)
}
```

**완료 조건**:
- [ ] Ink API `InProgressStrokesView` 통합 완료
- [ ] 손글씨 입력 동작 확인 (기존 기능 동등)
- [ ] **120Hz 성능 목표 달성 (<8.3ms 레이턴시)**
- [ ] Macrobenchmark 결과 문서화
- [ ] 최적화 완료 (remember, derivedStateOf 적용)

**Go/No-go 결정**:
- **Go (성능 목표 달성)**: Phase 4 진행
- **No-go (성능 미달)**: **Hybrid 전략으로 전환**
  - UI Shell은 Compose 유지 (Preview 혜택 보존)
  - MainEditorView는 AndroidView로 영구 유지
  - 여전히 Preview 혜택 >> 현재 상황

**산출물**:
- `ui/handwriting/HandwritingCanvas.kt` (Ink API 기반)
- `ui/handwriting/InkStrokeManager.kt`
- 성능 벤치마크 보고서

**리스크**: 120Hz 성능 미달 (완화: Fallback to Hybrid)

**중요**: 이 Phase는 **전체 마이그레이션의 성패를 결정하는 핵심 검증 단계**

---

### Phase 4: 텍스트 레이어 완료 및 전면 Compose 전환 (4-6주)

**목표**: 텍스트 렌더링을 Compose Canvas로 전환하고 AndroidView 제거

**주요 활동**:
- `TextRenderer` → Compose Canvas Composable
  - `drawText()` API 사용
  - Baseline 캐싱 최적화
- `CursorRenderer` → Compose Animation
  - `rememberInfiniteTransition()` 깜빡임 애니메이션
- `SelectionRenderer` → Compose Overlay
  - `Modifier.drawBehind { }` 또는 별도 Canvas
- `RenderingPipeline` → ComposableRenderingPipeline
  - Z-Order: `Modifier.zIndex()` 제어
  - Layer 합성: `Box` + 여러 Canvas Composable
- **AndroidView 래핑 완전 제거**
  - MainEditorView 삭제
  - 전체 UI가 Compose로 통합

**아키텍처**:
```kotlin
@Composable
fun EditorCanvas() {
    Box(modifier = Modifier.fillMaxSize()) {
        // Z-Order: 낮음 → 높음
        Canvas(modifier = Modifier.zIndex(0f)) { /* TextLayer */ }
        Canvas(modifier = Modifier.zIndex(1f)) { /* InkLayer */ }
        Canvas(modifier = Modifier.zIndex(2f)) { /* SelectionLayer */ }
        Canvas(modifier = Modifier.zIndex(3f)) { /* CursorLayer */ }
    }
}
```

**완료 조건**:
- [ ] TextRenderer Composable 구현 및 렌더링 확인
- [ ] CursorRenderer 깜빡임 애니메이션 동작 확인
- [ ] SelectionRenderer 선택 영역 하이라이트 확인
- [ ] .docx 호환성 유지 검증 (DocumentManager 영향 없음)
- [ ] AndroidView 래핑 완전 제거
- [ ] **전체 UI Preview 가능 확인**
- [ ] 성능 목표 유지 (120Hz)

**산출물**:
- `ui/editor/EditorCanvas.kt` (전체 Canvas 렌더링)
- `ui/rendering/TextLayer.kt`
- `ui/rendering/CursorLayer.kt`
- `ui/rendering/SelectionLayer.kt`

**리스크**: 복잡한 렌더링 로직 이식 (완화: 단계적 전환, 충분한 테스트)

**최종 검증**:
- 모든 기능 동작 확인
- 120Hz 성능 유지
- .docx 파일 호환성
- 코드 30-50% 감소 (타당성 분석 예측) 측정

---

## 6. 품질 보증

### 6.1 Phase별 검증 기준

| Phase | 핵심 검증 항목 | 성공 기준 |
|-------|--------------|----------|
| **Phase 1** | Compose 빌드 성공, Preview 동작 | 공통 컴포넌트 5개 이상 Preview 확인 |
| **Phase 2** | UI Shell Preview, State 동기화 | ToolbarPanel 모든 탭 Preview 성공 |
| **Phase 3** | **120Hz 성능 검증** | **평균 레이턴시 <8.3ms** |
| **Phase 4** | 전체 기능 동작, 코드 감소 | 모든 기능 정상 + .docx 호환성 |

### 6.2 성능 목표

**120Hz 렌더링 유지**:
- Stylus input latency: <8.3ms (평균)
- Frame drop rate: <1%
- Recomposition time: <5ms (텍스트 레이어)
- Ink rendering time: <4ms (Ink API 목표)

**메모리 사용량**:
- 기존 대비 ±10% 이내 유지
- OOM 발생 제로

**빌드 시간**:
- Compose 추가로 인한 증가 <20%
- Gradle 캐싱 최적화 적용

### 6.3 Go/No-go 결정 기준

**Phase 3 성공 조건** (Phase 4 진행 여부 결정):
- ✅ 평균 레이턴시 <8.3ms → **Phase 4 진행**
- ⚠️ 평균 8.3-16.7ms → 최적화 후 재평가 → Phase 4 진행 여부 재결정
- ❌ 평균 >16.7ms → **Hybrid 전략으로 전환** (Phase 4 중단)

**Hybrid 전략 (Fallback)**:
- UI Shell은 Compose 유지 (Preview 혜택 보존)
- MainEditorView는 AndroidView로 영구 유지 (성능 보장)
- 하이브리드 아키텍처 수용
- 여전히 **Preview 혜택 >> 현재 상황**

### 6.4 품질 게이트

각 Phase 완료 시 다음 검증 통과 필수:

1. **기능 검증**: 모든 기존 기능 정상 동작
2. **성능 검증**: 성능 목표 달성 (Phase 3 특히 중요)
3. **UI 검증**: Preview로 모든 UI 상태 확인 가능
4. **호환성 검증**: .docx 파일 읽기/쓰기 정상
5. **테스트 검증**: 자동화 테스트 통과율 >95%

---

## 7. 리스크 관리

### 7.1 주요 리스크 및 완화 전략

| 리스크 | 발생 확률 | 영향도 | 완화 방안 |
|--------|-----------|--------|-----------|
| **120Hz 성능 미달** | 중간 (40%) | 치명적 | Phase 3 조기 검증, Fallback to Hybrid |
| **State 동기화 오류** | 중간 (30%) | 중간 | StateFlow.collectAsState() 패턴, 충분한 테스트 |
| **Ink API 불안정 (Alpha)** | 낮음 (20%) | 중간 | Google 프로덕션 사용 중, 안정화 추세 |
| **학습 곡선** | 중간 (40%) | 낮음 | 공식 문서 풍부, 커뮤니티 활발 |
| **일정 지연** | 중간 (50%) | 중간 | 점진적 접근, 항상 배포 가능 상태 |

### 7.2 성능 리스크 완화

**Phase 3 성능 검증 실패 시**:
1. **1차 대응**: 최적화 시도
   - `remember()`, `derivedStateOf` 추가 적용
   - Recomposition 범위 축소
   - Canvas 렌더링 최적화
2. **2차 대응**: Ink API 설정 조정
   - Front-buffer rendering 최적화
   - Motion prediction 파라미터 튜닝
3. **최종 대응**: **Hybrid 전략 전환**
   - UI Shell은 Compose 유지
   - MainEditorView는 View 유지
   - Preview 혜택은 보존

### 7.3 Rollback 계획

각 Phase는 독립적으로 배포 가능하므로 Rollback 가능:

**Phase 2 Rollback**:
- UI Shell Compose 제거
- 기존 View 시스템으로 복원
- 손실: Preview 기능만 (기능 영향 없음)

**Phase 3 Rollback**:
- Ink API 제거
- HandwritingRenderer 기존 구현 유지
- UI Shell은 Compose 유지 가능

**Phase 4 Rollback**:
- TextRenderer Compose 제거
- 기존 View Canvas 구현 유지
- 손글씨는 Ink API 유지 가능

### 7.4 기술 부채 관리

**Hybrid 아키텍처 유지 시** (성능 미달로 Fallback):
- View + Compose 혼재 문서화
- 명확한 책임 경계 정의
- 향후 View 제거 계획 유지 (Compose 성능 개선 시)

**최종 목표**: 단일 UI 시스템 (Compose Only)
**현실적 타협**: Hybrid 수용 가능 (Preview 혜택 > 단일 시스템)

---

## 8. 성공 지표

### 8.1 정량적 지표

| 지표 | 목표 | 측정 시점 |
|------|------|----------|
| **Preview 활용도** | 주 5회 이상 사용 | Phase 2 완료 후 |
| **120Hz 달성** | 평균 레이턴시 <8.3ms | Phase 3 완료 시 |
| **코드 감소** | 30-50% (타당성 분석 예측) | Phase 4 완료 시 |
| **빌드 시간 증가** | <20% | Phase 4 완료 시 |
| **테스트 커버리지** | >80% (Composable) | Phase 4 완료 시 |

### 8.2 정성적 지표

- **생산성 체감**: UI 개발 속도 향상 체감 (Preview 활용)
- **유지보수성**: 코드 가독성 및 수정 용이성 개선
- **일관성**: 단일 UI 시스템으로 코드 일관성 향상
- **미래 준비**: Android 생태계 표준 기술 채택

### 8.3 최종 판단 기준

**성공 (Full Compose)**:
- Phase 3 성능 검증 통과 (120Hz)
- Phase 4 완료
- 모든 정량적 지표 달성

**부분 성공 (Hybrid)**:
- Phase 2 완료 (Preview 활용)
- Phase 3 성능 미달 (Hybrid 유지)
- 여전히 **생산성 개선 달성**

**실패**:
- Phase 2에서 State 동기화 문제로 중단
- Preview 활용도 주 1회 미만
- (가능성 낮음: 기술적 타당성 검증됨)

---

## 9. 다음 단계

### 9.1 Epic 생성

본 문서를 기반으로 Jira에 **"Jetpack Compose 마이그레이션"** Epic 생성:
- Epic Key: DOCUNOTE-XX
- Epic Summary: "Jetpack Compose 전면 마이그레이션"
- Epic Description: 본 문서 링크 및 요약
- Phase별 Story 생성 (4개)

### 9.2 Phase 1 Story 상세화

Epic 생성 후, Phase 1 Story 작성:
- Story: "Compose 인프라 구축 및 디자인 시스템"
- Acceptance Criteria: Phase 1 완료 조건 참조
- Task 분해: Compose BOM 추가, Theme 구축, 공통 컴포넌트 개발 등

### 9.3 학습 자료 준비

- Jetpack Compose 공식 문서 학습 경로
- Android Ink API 튜토리얼
- Compose Migration Guide 검토
- Macrobenchmark 설정 가이드

### 9.4 개발 환경 준비

- Android Studio 최신 버전 업데이트 (Compose Preview 지원)
- Snapdragon 8 Gen 2+ 디바이스 준비 (성능 테스트용)
- Macrobenchmark 환경 구축

---

## 10. 참고 자료

### 10.1 공식 문서

- [Jetpack Compose 공식 문서](https://developer.android.com/jetpack/compose)
- [Android Ink API](https://developer.android.com/jetpack/androidx/releases/ink)
- [Compose Migration Guide](https://developer.android.com/jetpack/compose/migrate)
- [Compose Performance](https://developer.android.com/jetpack/compose/performance)

### 10.2 프로덕션 사례

- Google Docs: Ink API 사용 (마크업 기능)
- Google Photos: Ink API 사용 (마크업 기능)
- Tivi App (Chris Banes): 11개월 점진적 마이그레이션 사례

### 10.3 내부 문서

- [Compose 마이그레이션 타당성 분석](/Worklogs/Archive/202511/05/173312-DOCUNOTE-52-design-architect-Compose-마이그레이션-타당성-분석)
- [HLD v0.12](/Docs/HLD/docunote-hld-0.12)
- [LLD 렌더링 모듈](/Docs/LLD/렌더링%20모듈/docunote-lld-rendering-v0.6-MVP)

---

## 부록

### A. 용어 정리

- **Compose**: Jetpack Compose, Android의 선언적 UI 프레임워크
- **Ink API**: Android Jetpack Ink 라이브러리, 저지연 드로잉 지원
- **AndroidView**: Compose에서 기존 View를 래핑하는 Composable
- **Recomposition**: Compose의 UI 업데이트 메커니즘
- **StateFlow**: Kotlin Coroutine의 상태 관리 API
- **Hybrid 전략**: View + Compose 혼재 아키텍처

### B. 의사결정 기록

| 결정 사항 | 근거 | 날짜 |
|----------|------|------|
| UI-First 점진적 마이그레이션 채택 | 조기 가치 실현, 리스크 분산 | 2025-11-05 |
| Android Ink API 사용 결정 | 4ms 레이턴시, Google 프로덕션 검증 | 2025-11-05 |
| Phase 3 성능 검증 Go/No-go 설정 | 120Hz 목표 달성 여부가 전략 결정 | 2025-11-05 |
| Hybrid Fallback 전략 준비 | 성능 미달 시에도 Preview 혜택 보존 | 2025-11-05 |

### C. 연락처

**질문 및 피드백**: Jira Epic 또는 Wiki Discussion에 코멘트

---

**문서 끝**
