# Docunote Phase 2 개발 계획

## 문서 정보

**문서 버전**: v1.0
**작성일**: 2025년 10월 14일
**상태**: Phase 2 계획
**기반 문서**:
- MVP-로드맵-v0.6.md
- HLD v0.12
- Phase 1 완료 상태 (95% → 100%, Font Family 구현 중)
- FontFamily기능설계보고서.md

**작성자**: Design Architect Agent
**검토자**: (검토 후 추가)
**승인자**: (승인 후 추가)

---

## 목차

1. [개요](#1-개요)
2. [Phase 1 완료 상태 분석](#2-phase-1-완료-상태-분석)
3. [Phase 2 목표 및 범위](#3-phase-2-목표-및-범위)
4. [기능 로드맵](#4-기능-로드맵)
5. [단계별 개발 계획](#5-단계별-개발-계획)
6. [아키텍처 영향 분석](#6-아키텍처-영향-분석)
7. [Technical Debt 해결 계획](#7-technical-debt-해결-계획)
8. [성능 최적화 계획](#8-성능-최적화-계획)
9. [테스트 전략](#9-테스트-전략)
10. [리스크 관리](#10-리스크-관리)
11. [마일스톤 및 일정](#11-마일스톤-및-일정)
12. [다음 단계](#12-다음-단계)

---

## 1. 개요

### 1.1 Phase 2의 전략적 목표

Docunote Phase 2는 **핵심 기능 통합 단계**로, 텍스트 편집 기능과 손글씨 입력 기능을 통합하여 **v0.1 릴리스**를 목표로 합니다.

**핵심 가치**:
- ✅ **Hybrid Note-Taking 실현**: 텍스트 + 손글씨 동시 지원
- ✅ **아키텍처 완성도 향상**: 방안 C로 Clean Architecture 100% 달성
- ✅ **사용자 경험 개선**: 선택 영역 구현으로 편집 기능 강화
- ✅ **성능 목표 달성**: 60Hz 렌더링 지원

### 1.2 Phase 1에서의 학습사항

**성공 사례**:
1. **Clean Architecture 원칙 준수**: SRP, OCP, DIP 철저히 적용
2. **MVP Pattern 도입**: UI Layer 비즈니스 로직 분리 성공
3. **Baseline 캐싱 시스템**: 렌더링 일관성 확보
4. **Run 레벨 정밀 Hit Test**: 정확한 커서 위치 계산
5. **Font Family 시스템**: enum 기반 타입 안전성 보장

**개선 필요 사항**:
1. **Paint 풀링 부재**: 매 렌더링마다 Paint 객체 생성 → GC 압력
2. **Typeface 캐싱 부재**: 동일 폰트 조합 재생성
3. **Custom Serializer 테스트 부족**: 엣지 케이스 미검증
4. **렌더링 성능**: 30Hz → 60Hz 목표 (Phase 2)

**Phase 2 적용 원칙**:
- ✅ 사전 준비 기간 확보 (3일): LLD 작성, 계획 수립
- ✅ 단계별 구현 (10일): 손글씨 → 레이어 합성 → 선택 영역 → 아키텍처 완성
- ✅ 기술 부채 점진적 해결: Paint 풀링, Custom Serializer 테스트 보강
- ✅ 성능 최적화 병행: Dirty 영역 최적화, 캐싱 전략

### 1.3 Phase 2 전체 타임라인

```mermaid
gantt
    title Phase 2 개발 타임라인 (13일: 준비 3일 + 구현 10일)
    dateFormat YYYY-MM-DD

    section Phase 2 준비
    손글씨 모듈 LLD 작성         :p2prep1, 2025-10-16, 2d
    방안 C 상세 계획             :p2prep2, 2025-10-18, 1d
    ADB 테스트 확장             :p2prep3, 2025-10-16, 3d

    section Phase 2 구현
    HandwritingEngine 구현      :p2a1, 2025-10-19, 3d
    StrokeRenderer 구현         :p2a2, 2025-10-22, 2d
    Layer 추상화                :p2b1, 2025-10-24, 1d
    LayerManager & Composite    :p2b2, 2025-10-25, 1d
    SelectionManager            :p2c1, 2025-10-27, 1d
    선택 영역 렌더링 & 편집      :p2c2, 2025-10-28, 1d
    방안 C 구현                 :p2d1, 2025-10-29, 0.5d
    Phase 2 통합 테스트         :p2d2, 2025-10-29, 0.5d
```

**기간**: 2025-10-16 ~ 2025-10-29 (13일)
- **준비 기간**: 10월 16일 ~ 18일 (3일)
- **구현 기간**: 10월 19일 ~ 29일 (10일)

---

## 2. Phase 1 완료 상태 분석

### 2.1 완료된 기능 (95%)

| 모듈 | 진행률 | 상태 | 완료 항목 |
|------|--------|------|----------|
| **레이아웃 모듈** | 100% | ✅ 완료 | PositionCalculator, Run 레벨 Hit Test, 문서 높이 계산 |
| **문서 관리 모듈** | 100% | ✅ 완료 | SAF 통합, Kotlinx Serialization, FontFamily enum |
| **텍스트 편집 모듈** | 98% | 🔄 진행 중 | Bold, Italic, Underline, Font Size, Font Family (구현 중) |
| **렌더링 모듈** | 100% | ✅ 완료 | Baseline 캐싱, Paint 생성 중앙화, Composing 텍스트 |
| **UI 모듈** | 85% | 🔄 진행 중 | MVP Pattern, HOME 탭, Font Family UI (추가 중) |
| **테스트 인프라** | 100% | ✅ 완료 | ADB 테스트 인터페이스, 18개 명령어 지원 |

### 2.2 Phase 1 남은 작업 (5%)

**Font Family 기능 완료** (예상 8시간, 1일):
- [ ] Phase 1: 도메인 계층 (2시간)
  - `FontFamily.kt` 파일 생성
  - `TextFormat`, `SimpleTextFormat` 확장
- [ ] Phase 2: 렌더링 계층 (1.5시간)
  - `TextRenderer.createPaint()` 수정
  - Bold/Italic 조합 지원
- [ ] Phase 3: UI 계층 (2시간)
  - `tab_home.xml` Spinner 추가
  - `HomeTabView`, `EditorViewModel` 수정
- [ ] Phase 4: 데이터 계층 (1.5시간)
  - `FontFamilySerializer` 작성
  - 기존 JSON 문서 호환성
- [ ] Phase 5: 테스트 및 검증 (1시간)
  - 12가지 스타일 조합 시각적 검증
  - 저장/불러오기 사이클 테스트

**완료 기준**:
- ✅ 3가지 폰트 패밀리 선택 가능 (Sans Serif, Serif, Monospace)
- ✅ Bold/Italic과 자연스러운 조합
- ✅ JSON 직렬화/역직렬화 정상 동작
- ✅ 기존 문서 호환성 유지 (Custom Serializer)

### 2.3 Phase 1의 아키텍처 기반

**Clean Architecture 준수**:
- ✅ Domain 계층: `FontFamily` enum, `TextFormat`, `Document` 계층 구조
- ✅ Application 계층: `EditorViewModel`, `TextEditorEngine`
- ✅ Presentation 계층: `EditorView` 인터페이스, `EditorPresenter`, MVP Pattern
- ✅ Data 계층: `JsonDocumentSerializer`, `FontFamilySerializer`, SAF 통합

**렌더링 아키텍처 완성도**:
- ✅ TextRenderer가 Paint 생성 전담 (SRP 원칙)
- ✅ Baseline 캐싱 시스템 (일관성 보장)
- ✅ 하이브리드 렌더링 패턴 (Document vs IME 분리)
- ⚠️ createPaintForRun() 임시 존재 → 방안 C로 완전 제거 필요

**Phase 2 전제 조건 충족**:
- ✅ PositionCalculator로 좌표 변환 통합
- ✅ Run 레벨 정밀 Hit Test 구현
- ✅ TextRenderer 중앙화 (Paint 생성)
- ✅ RenderingPipeline 역할 명확화

---

## 3. Phase 2 목표 및 범위

### 3.1 핵심 목표

**1순위: 텍스트 + 손글씨 통합 편집 환경 구축**
- 사용자가 텍스트 입력과 손글씨 입력을 자유롭게 전환할 수 있는 환경
- 텍스트 레이어와 손글씨 레이어의 독립적 관리
- 두 레이어의 자연스러운 합성 렌더링

**2순위: Clean Architecture 100% 달성**
- 방안 C 완료: `createPaintForRun()` 완전 제거
- TextRenderer가 모든 텍스트 메트릭 계산 책임
- MainEditorView는 좌표 관리만 담당

**3순위: 사용자 경험 개선**
- 선택 영역 구현 (드래그로 텍스트 선택)
- 선택 영역에 편집 연산 적용 (삭제, 복사, 붙여넣기, 서식 적용)
- Paragraph offset 기반 단순화 (Phase 1.5 이점 활용)

**4순위: 성능 목표 달성**
- 손글씨 입력 지연 < 16ms (60fps)
- 레이어 합성 렌더링 < 16ms
- 전체 성능 저하 < 5%

### 3.2 Phase 2 범위

**포함 사항**:
- ✅ 손글씨 입력 모드 (펜, 압력 펜, 형광펜)
- ✅ 벡터 기반 Stroke 생성 및 렌더링
- ✅ 압력 감도 처리
- ✅ Stroke 최적화 (Douglas-Peucker 알고리즘)
- ✅ 텍스트 레이어 + 손글씨 레이어 합성
- ✅ LayerManager 구현 (Z-Order 관리)
- ✅ 선택 영역 구현 (Paragraph offset 기반)
- ✅ 방안 C 완료 (Paint 생성 로직 완전 분리)

**제외 사항** (Phase 3+):
- ❌ 도형 모듈 (Line, Polygon, Arrow, TextBox)
- ❌ 이미지 모듈 (삽입, 변형, 최적화)
- ❌ 수식 모듈 (LaTeX 렌더링)
- ❌ 손글씨 인식 (OCR)
- ❌ 손글씨 → 텍스트 변환
- ❌ 120Hz 렌더링 최적화 (Phase 3 목표)

### 3.3 성공 기준

**기능적 기준**:
- [ ] 손글씨 입력 가능 (펜, 압력 펜, 형광펜)
- [ ] 텍스트 + 손글씨 동시 표시
- [ ] 선택 영역으로 텍스트 선택 가능
- [ ] 선택 영역에 편집 연산 적용 가능
- [ ] 방안 C 완료 (MainEditorView에서 Paint 생성 제거)

**품질 기준**:
- [ ] 단위 테스트 커버리지 > 80%
- [ ] 통합 테스트 통과
- [ ] 성능 목표 달성 (60fps 이상)
- [ ] ADB 자동 테스트 확장 완료

**아키텍처 기준**:
- [ ] Clean Architecture 원칙 100% 준수
- [ ] MVVM 패턴 유지
- [ ] 레이어 분리 명확 (TextLayer, HandwritingLayer)
- [ ] TextRenderer가 모든 텍스트 메트릭 계산 책임 보유

**성능 기준**:
- [ ] 손글씨 입력 지연 < 16ms (60fps)
- [ ] 레이어 합성 렌더링 < 16ms
- [ ] 선택 영역 렌더링 < 8ms
- [ ] 전체 성능 저하 < 5%

---

## 4. 기능 로드맵

### 4.1 우선순위 매트릭스

```mermaid
graph LR
    subgraph "Phase 2 핵심 기능 (10일)"
        A[손글씨 모듈<br/>5일, 🔴 최우선]
        B[레이어 합성<br/>2일, 🔴 최우선]
        C[선택 영역<br/>2일, 🟡 높음]
        D[방안 C<br/>0.5일, 🟡 높음]
    end

    subgraph "Phase 2+ 서식 기능"
        E[TextColor<br/>4-6시간, 🔴 높음]
        F[StrikeThru<br/>1-2시간, 🔴 높음]
        G[폰트 크기 세밀화<br/>2-3시간, 🟡 중간]
        H[Background Color<br/>3-4시간, 🟢 낮음]
    end

    subgraph "Phase 3+ 장기 계획"
        I[커스텀 폰트<br/>12-16시간, 🟢 낮음]
        J[Paint 캐싱<br/>2-3시간]
        K[Typeface 캐싱<br/>2-3시간]
        L[정확한 폰트 메트릭<br/>3-4시간]
    end

    A --> B --> C --> D
    D --> E --> F --> G
    G --> H --> I
    I --> J --> K --> L
```

### 4.2 Phase 2 핵심 기능 상세

#### 4.2.1 손글씨 모듈 (5일, 🔴 최우선)

**목표**: 사용자가 스타일러스로 자유롭게 손글씨를 입력할 수 있는 환경 제공

**구현 범위**:
1. **HandwritingEngine** (Day 1-3, 3일)
   - MotionEvent 처리 (터치 다운/이동/업)
   - Stroke 생성 및 Point 수집
   - 압력 감도 처리 (pressure: 0.0 ~ 1.0)
   - Stroke 최적화 (Douglas-Peucker 알고리즘)
   - 입력 지연 < 16ms 목표

2. **StrokeRenderer** (Day 4-5, 2일)
   - Stroke → Android Path 변환
   - 압력에 따른 선 굵기 변화 (dynamic width)
   - 형광펜 블렌딩 모드 (alpha blending)
   - 벡터 렌더링 최적화

**데이터 모델**:
```kotlin
data class Stroke(
    val points: List<StrokePoint>,
    val style: StrokeStyle
)

data class StrokePoint(
    val x: Float,  // EMU 좌표
    val y: Float,  // EMU 좌표
    val pressure: Float,  // 0.0 ~ 1.0
    val timestamp: Long
)

data class StrokeStyle(
    val color: Int,
    val width: Float,
    val tool: StrokeTool
)

enum class StrokeTool {
    PEN,           // 일반 펜
    PRESSURE_PEN,  // 압력 감지 펜
    HIGHLIGHTER    // 형광펜
}
```

**성능 목표**:
- 입력 지연 < 16ms (60fps)
- Stroke 최적화 후 점 개수 30% 감소
- 메모리 사용량 < 10MB (100개 Stroke 기준)

**리스크 및 완화 전략**:
- ⚠️ **리스크**: 입력 지연 발생 가능
- ✅ **완화**: 프로파일링, Stroke 최적화, 비동기 처리, 입력 버퍼링

#### 4.2.2 레이어 합성 (2일, 🔴 최우선)

**목표**: 텍스트 레이어와 손글씨 레이어를 독립적으로 관리하고 자연스럽게 합성

**구현 범위**:
1. **Layer 추상화** (Day 6, 1일)
   - `Layer` 인터페이스 정의
   - `TextLayer` 구현 (기존 텍스트 렌더링)
   - `HandwritingLayer` 구현 (Stroke 렌더링)
   - Z-Order 관리 (텍스트 0, 손글씨 1)

2. **LayerManager & CompositeRenderer** (Day 7, 1일)
   - 레이어 추가/제거/순서 변경
   - 각 레이어 독립 렌더링
   - 최종 합성 렌더링 (Canvas 레이어링)
   - Dirty 영역 최적화

**렌더링 파이프라인**:
```
1. 배경 렌더링 (용지)
   ↓
2. TextLayer 렌더링 (Z-Order 0)
   ↓
3. HandwritingLayer 렌더링 (Z-Order 1)
   ↓
4. 커서 렌더링 (최상위)
```

**인터페이스 설계**:
```kotlin
interface Layer {
    val zOrder: Int
    fun render(canvas: Canvas, viewport: Rect)
    fun invalidate()
    fun isVisible(): Boolean
}

class LayerManager {
    fun addLayer(layer: Layer)
    fun removeLayer(layer: Layer)
    fun setLayerOrder(layer: Layer, newOrder: Int)
    fun getLayers(): List<Layer>  // Z-Order 정렬됨
}

class CompositeRenderer(
    private val layerManager: LayerManager
) {
    fun render(canvas: Canvas, viewport: Rect) {
        layerManager.getLayers().forEach { layer ->
            if (layer.isVisible()) {
                layer.render(canvas, viewport)
            }
        }
    }
}
```

**성능 목표**:
- 레이어 합성 렌더링 < 16ms
- Dirty 영역 최적화로 불필요한 렌더링 방지
- 메모리 사용량 < 20MB (전체 레이어)

**리스크 및 완화 전략**:
- ⚠️ **리스크**: 레이어 합성 성능 저하
- ✅ **완화**: Dirty 영역 최적화, 캐싱 전략, 하드웨어 가속 활용

#### 4.2.3 선택 영역 (2일, 🟡 높음)

**목표**: 사용자가 드래그로 텍스트를 선택하고 편집 연산을 적용할 수 있는 기능

**구현 범위**:
1. **SelectionManager** (Day 8, 1일)
   - 드래그 이벤트 처리 (터치 시작/이동/종료)
   - Paragraph offset 기반 선택 영역 계산
   - 선택 영역 상태 관리 (start, end offset)

2. **선택 영역 렌더링 & 편집** (Day 9, 1일)
   - 선택 영역 하이라이트 렌더링 (반투명 배경)
   - 편집 연산 지원: 삭제, 복사, 붙여넣기, 서식 적용
   - 선택 영역 범위 조정 (핸들 드래그)

**Phase 1.5 효과로 40% 단순화**:
```kotlin
// Paragraph offset 기반 선택 영역 (Phase 1.5 덕분에 단순)
data class Selection(
    val paragraph: Paragraph,
    val startOffset: Int,  // 0 ~ paragraph.getTextLength()
    val endOffset: Int     // startOffset ~ paragraph.getTextLength()
) {
    fun getSelectedText(): String {
        val text = paragraph.getText()
        return text.substring(startOffset, endOffset)
    }

    fun isEmpty(): Boolean = startOffset == endOffset

    fun contains(offset: Int): Boolean = offset in startOffset..endOffset
}
```

**편집 연산**:
```kotlin
interface SelectionManager {
    fun setSelection(paragraph: Paragraph, start: Int, end: Int)
    fun clearSelection()
    fun getSelection(): Selection?
    fun deleteSelection()
    fun copySelection(): String?
    fun pasteAtSelection(text: String)
    fun applyFormatToSelection(format: TextFormat)
}
```

**성능 목표**:
- 선택 영역 렌더링 < 8ms
- 드래그 반응 지연 < 16ms
- 메모리 사용량 < 5MB

**리스크 및 완화 전략**:
- ⚠️ **리스크**: 선택 영역 복잡도 증가
- ✅ **완화**: Phase 1.5 덕분에 단순화 (Paragraph offset 기반)

#### 4.2.4 방안 C: 렌더링 아키텍처 완성 (Day 10, 0.5일, 🟡 높음)

**목표**: MainEditorView에서 Paint 생성 로직 완전 제거, TextRenderer 전담

**구현 범위** (오전 4시간):
1. **TextRenderer 확장 메서드 추가** (필요 시)
   - `measureDescentPixel(format: SimpleTextFormat): Float`
   - `measureDescentPixel(run: Run): Float`
   - 기존 `measureHeightPixel()`, `measureAscentPixel()` 충분할 가능성

2. **MainEditorView 정리**
   - `createPaintForRun()` 메서드 완전 제거
   - Paint 관련 코드 식별 및 제거
   - 모든 메트릭 계산을 TextRenderer에 위임

3. **회귀 테스트**
   - 커서 렌더링 테스트
   - 텍스트 렌더링 테스트
   - 서식 적용 테스트
   - ADB 자동 테스트 실행

**아키텍처 검증**:
- ✅ MainEditorView가 Paint 객체를 전혀 생성하지 않음
- ✅ TextRenderer가 모든 텍스트 메트릭 계산 담당
- ✅ Clean Architecture SRP 원칙 100% 준수

**기대 효과**:
- ✅ 완벽한 관심사 분리 (MainEditorView: 좌표, TextRenderer: 메트릭)
- ✅ Clean Architecture 100% 달성
- ✅ 확장성 향상 (Phase 3+ 폰트 메트릭 개선 시 TextRenderer만 수정)
- ✅ 코드 품질 향상 (단일 책임 원칙 완벽 준수)

**Phase 3+ 전제 조건 충족**:
- ✅ Paint 캐싱 구현 가능 (TextRenderer 내부에서만)
- ✅ 정확한 폰트 메트릭 계산 가능 (Leading, Kerning)
- ✅ 서식 기능 확장 용이 (Color, Underline 등)

### 4.3 Phase 2+ 서식 기능 로드맵

#### 4.3.1 TextColor (텍스트 색상) - 4-6시간, 🔴 높음

**우선순위**: Font Family 완료 후 최우선

**구현 방법**:
```kotlin
// SimpleTextFormat.kt
data class SimpleTextFormat(
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val fontSize: FontSize = FontSize.NORMAL,
    val fontFamily: FontFamily = FontFamily.SANS_SERIF,
    val textColor: Int = 0xFF000000.toInt()  // ✅ 추가
)

// TextRenderer.kt
private fun createPaint(format: TextFormat): Paint {
    return Paint().apply {
        // ...
        color = format.textColor  // ✅ Paint 속성으로 간단 설정
    }
}
```

**추가 작업**:
- ColorPicker UI 구현 (2-3시간)
  - 기본 색상 팔레트 (8-16개)
  - 커스텀 색상 선택 (HSV 피커)
  - 최근 사용 색상 저장
- HomeTabView에 ColorPicker 버튼 추가 (1시간)
- EditorViewModel.setTextColor() 구현 (0.5시간)
- JSON 직렬화 지원 (기본 Int 타입이므로 자동)

**근거**:
- **사용자 요구 매우 높음**: 텍스트 강조, 색상 구분 등 필수 기능
- **구현 복잡도 중간**: ColorPicker UI가 대부분의 시간 소요
- **Paint 속성으로 간단 처리**: `paint.color` 설정만으로 완료

#### 4.3.2 StrikeThru (취소선) - 1-2시간, 🔴 높음

**구현 방법**:
```kotlin
// TextRenderer.kt
private fun createPaint(format: TextFormat): Paint {
    return Paint().apply {
        // ...
        isUnderlineText = format.underline
        isStrikeThruText = format.strikethrough  // ✅ Underline과 동일한 패턴
    }
}
```

**근거**: Underline과 동일한 패턴, 구현 매우 간단, 사용자 요구 높음

#### 4.3.3 폰트 크기 세밀화 - 2-3시간, 🟡 중간

**현재 상태**: Small (12pt), Normal (14pt), Large (18pt) 3단계

**확장 계획**: 8pt, 10pt, 12pt, 14pt, 16pt, 18pt, 24pt, 36pt

**구현 방법**:
```kotlin
// FontSize enum 확장
enum class FontSize(val points: Int) {
    PT_8(8),
    PT_10(10),
    PT_12(12),
    PT_14(14),
    PT_16(16),
    PT_18(18),
    PT_24(24),
    PT_36(36);

    fun toPoints(): Float = points.toFloat()
}

// UI: Spinner 대신 직접 입력 지원
// EditText로 폰트 크기 직접 입력 가능
```

**추가 작업**:
- FontSize enum 확장 (0.5시간)
- UI EditText 추가 (1시간)
- 유효성 검증 (8pt~36pt 범위) (0.5시간)
- 테스트 및 검증 (0.5-1시간)

**근거**:
- **구현 매우 간단**: enum 확장 + UI 수정만
- **사용자 요구 중간**: 정밀한 폰트 크기 조정 필요 시
- **기존 시스템과 호환**: Half-points 체계 그대로 사용

---

## 5. 단계별 개발 계획

### 5.1 Phase 2 준비 기간 (2025-10-16~18, 3일)

#### Day 1 (2025-10-16): 손글씨 모듈 LLD 작성 (1부)

**작업 항목** (8시간):
1. 손글씨 모듈 아키텍처 설계 (2시간)
   - HLD 섹션 3.2.3 기반
   - Clean Architecture 계층 분리
   - 모듈 간 인터페이스 정의

2. Stroke 데이터 구조 정의 (2시간)
   - Stroke, StrokePoint, StrokeStyle, StrokeTool
   - ISO/IEC 29500 DrawingML 매핑 계획
   - JSON 직렬화 스키마

3. HandwritingEngine 인터페이스 설계 (2시간)
   - 터치 이벤트 처리 흐름
   - Stroke 생성 및 관리 로직
   - 압력 감도 처리 방법

4. 성능 목표 및 최적화 방안 (2시간)
   - 입력 지연 < 16ms 달성 전략
   - Stroke 최적화 알고리즘 선택
   - 메모리 사용량 제한

**병행 작업**: ADB 테스트 스크립트 확장 시작

**완료 기준**:
- [ ] LLD 문서 1부 작성 완료 (15페이지 이상)
- [ ] 아키텍처 다이어그램 작성

#### Day 2 (2025-10-17): 손글씨 모듈 LLD 작성 (2부)

**작업 항목** (8시간):
1. StrokeRenderer 인터페이스 설계 (2시간)
   - Stroke → Android Path 변환 전략
   - 압력에 따른 동적 선 굵기
   - 형광펜 블렌딩 모드

2. 벡터 렌더링 전략 수립 (2시간)
   - Douglas-Peucker 알고리즘 적용
   - Bezier Curve 기반 부드러운 곡선
   - 렌더링 최적화 기법

3. 클래스 다이어그램 작성 (2시간)
   - HandwritingEngine 구현 클래스
   - StrokeRenderer 구현 클래스
   - 의존성 관계 명시

4. 테스트 시나리오 작성 (2시간)
   - 단위 테스트 케이스
   - 통합 테스트 케이스
   - 성능 테스트 케이스

**병행 작업**: ADB 테스트 스크립트 확장 계속

**완료 기준**:
- [ ] LLD 문서 2부 작성 완료 (총 30페이지 이상)
- [ ] 클래스 다이어그램 작성
- [ ] 테스트 시나리오 목록 완성

#### Day 3 (2025-10-18): 방안 C 상세 작업 계획 수립

**작업 항목** (8시간):
1. TextRenderer 확장 메서드 명세 (2시간)
   - measureDescentPixel() 필요성 검토
   - Run 기반 오버로드 메서드 목록
   - 기존 메서드와의 일관성 확인

2. MainEditorView 정리 작업 목록 (2시간)
   - createPaintForRun() 제거 계획
   - Paint 관련 코드 식별 및 제거 범위
   - 리팩토링 단계별 계획

3. 회귀 테스트 케이스 작성 (2시간)
   - 커서 렌더링 테스트
   - 텍스트 렌더링 테스트
   - 서식 적용 테스트

4. 롤백 계획 수립 (2시간)
   - Git 커밋 전략 (단계별 커밋)
   - 문제 발생 시 복구 절차
   - Phase 2 Day 10 일정 상세화

**병행 작업**: ADB 테스트 스크립트 확장 완료

**완료 기준**:
- [ ] 방안 C 작업 계획서 작성 완료
- [ ] 테스트 케이스 목록 작성
- [ ] 롤백 절차 문서화
- [ ] ADB 테스트 스크립트 확장 완료

### 5.2 Phase 2 Week 1 (Day 1-5): 손글씨 모듈 구현

#### Day 1-3 (2025-10-19~21): HandwritingEngine 구현

**Day 1 (2025-10-19)** - 기본 구조 (8시간):
1. 프로젝트 구조 생성 (1시간)
   - `handwriting/` 패키지 생성
   - 인터페이스 및 클래스 파일 생성
   - 의존성 주입 설정

2. MotionEvent 처리 (3시간)
   - 터치 다운/이동/업 이벤트 핸들러
   - 좌표 변환 (화면 → EMU)
   - 터치 이벤트 필터링 (펜만 인식)

3. Stroke 생성 기본 로직 (3시간)
   - StrokePoint 수집
   - 현재 Stroke 상태 관리
   - Stroke 완성 시 저장

4. 단위 테스트 작성 (1시간)

**Day 2 (2025-10-20)** - 압력 감도 & 최적화 (8시간):
1. 압력 감도 처리 (3시간)
   - MotionEvent.pressure 값 추출
   - 압력 값 정규화 (0.0 ~ 1.0)
   - 압력에 따른 선 굵기 계산

2. Douglas-Peucker 최적화 (4시간)
   - 알고리즘 구현
   - 최적 엡실론 값 결정
   - 점 개수 30% 감소 검증

3. 통합 테스트 (1시간)

**Day 3 (2025-10-21)** - 비동기 처리 & 성능 최적화 (8시간):
1. 비동기 Stroke 처리 (3시간)
   - Coroutine 기반 비동기 최적화
   - 입력 버퍼링
   - 백프레셔 처리

2. 성능 프로파일링 (3시간)
   - 입력 지연 측정
   - 메모리 사용량 측정
   - 병목 구간 식별 및 최적화

3. 통합 테스트 및 디버깅 (2시간)

**완료 기준**:
- [ ] HandwritingEngine 구현 완료
- [ ] 입력 지연 < 16ms 달성
- [ ] Stroke 최적화 후 점 개수 30% 감소
- [ ] 단위 테스트 커버리지 > 80%

#### Day 4-5 (2025-10-22~23): StrokeRenderer 구현

**Day 4 (2025-10-22)** - Path 변환 & 기본 렌더링 (8시간):
1. Stroke → Path 변환 (3시간)
   - StrokePoint 리스트 → Android Path
   - Bezier Curve 기반 부드러운 곡선
   - Path 캐싱 전략

2. 기본 Stroke 렌더링 (3시간)
   - Paint 설정 (색상, 선 굵기)
   - Canvas.drawPath() 호출
   - 렌더링 파이프라인 통합

3. 단위 테스트 (2시간)

**Day 5 (2025-10-23)** - 압력 변형 & 블렌딩 (8시간):
1. 압력에 따른 동적 선 굵기 (3시간)
   - 각 StrokePoint의 pressure 반영
   - 선 굵기 interpolation
   - 시각적 검증

2. 형광펜 블렌딩 모드 (3시간)
   - Alpha blending 설정
   - PorterDuff 모드 적용
   - 색상 조합 테스트

3. 벡터 렌더링 최적화 (1시간)
   - Dirty 영역 최적화
   - Path 재사용

4. 통합 테스트 (1시간)

**완료 기준**:
- [ ] StrokeRenderer 구현 완료
- [ ] 압력에 따른 선 굵기 변화 정상 동작
- [ ] 형광펜 블렌딩 정상 동작
- [ ] 렌더링 성능 < 16ms per stroke

### 5.3 Phase 2 Week 2 (Day 6-10): 레이어 합성, 선택 영역, 아키텍처 완성

#### Day 6-7 (2025-10-24~25): 렌더링 모듈 확장

**Day 6 (2025-10-24)** - Layer 추상화 (8시간):
1. Layer 인터페이스 정의 (2시간)
   - render(), invalidate(), isVisible()
   - Z-Order 속성

2. TextLayer 구현 (2시간)
   - 기존 텍스트 렌더링 로직 래핑
   - Layer 인터페이스 구현

3. HandwritingLayer 구현 (3시간)
   - Stroke 렌더링 로직 통합
   - Layer 인터페이스 구현
   - Stroke 리스트 관리

4. 단위 테스트 (1시간)

**Day 7 (2025-10-25)** - LayerManager & CompositeRenderer (8시간):
1. LayerManager 구현 (3시간)
   - 레이어 추가/제거/순서 변경
   - Z-Order 정렬
   - 레이어 조회

2. CompositeRenderer 구현 (3시간)
   - 각 레이어 순차 렌더링
   - Dirty 영역 최적화
   - ViewportManager 통합

3. 통합 테스트 (2시간)
   - 텍스트 + 손글씨 동시 렌더링
   - 레이어 순서 검증
   - 성능 측정

**완료 기준**:
- [ ] Layer 추상화 완료
- [ ] LayerManager 구현 완료
- [ ] CompositeRenderer 구현 완료
- [ ] 레이어 합성 렌더링 < 16ms

#### Day 8-9 (2025-10-27~28): 선택 영역 구현

**Day 8 (2025-10-27)** - SelectionManager (8시간):
1. Selection 데이터 모델 (2시간)
   - Paragraph offset 기반 구조
   - getSelectedText(), isEmpty() 메서드

2. SelectionManager 구현 (4시간)
   - 드래그 이벤트 처리
   - 선택 영역 계산
   - 선택 영역 상태 관리

3. 단위 테스트 (2시간)

**Day 9 (2025-10-28)** - 선택 영역 렌더링 & 편집 (8시간):
1. 선택 영역 하이라이트 렌더링 (3시간)
   - 반투명 배경 렌더링
   - 선택 영역 범위 표시
   - 커서와의 통합

2. 편집 연산 구현 (4시간)
   - deleteSelection()
   - copySelection()
   - pasteAtSelection()
   - applyFormatToSelection()

3. 통합 테스트 (1시간)

**완료 기준**:
- [ ] SelectionManager 구현 완료
- [ ] 선택 영역 렌더링 정상 동작
- [ ] 편집 연산 정상 동작
- [ ] 선택 영역 렌더링 < 8ms

#### Day 10 (2025-10-29): 방안 C + 통합 테스트

**오전 (4시간): 방안 C 구현**:
1. TextRenderer 확장 (1시간)
   - measureDescentPixel() 추가 (필요 시)
   - Run 기반 오버로드 메서드

2. MainEditorView 정리 (2시간)
   - createPaintForRun() 제거
   - Paint 관련 코드 제거
   - 모든 메트릭 계산 TextRenderer 위임

3. 회귀 테스트 (1시간)
   - ADB 자동 테스트 실행
   - 커서, 텍스트, 서식 렌더링 검증

**오후 (4시간): Phase 2 통합 테스트**:
1. 텍스트 + 손글씨 통합 테스트 (1시간)
2. 레이어 합성 렌더링 테스트 (1시간)
3. 선택 영역 동작 테스트 (1시간)
4. 성능 프로파일링 (1시간)
   - 입력 지연 측정
   - 렌더링 FPS 측정
   - 메모리 사용량 측정

**완료 기준**:
- [ ] 방안 C 완료 (MainEditorView에서 Paint 생성 제거)
- [ ] 모든 회귀 테스트 통과
- [ ] Phase 2 통합 테스트 통과
- [ ] 성능 목표 달성 (60fps)

---

## 6. 아키텍처 영향 분석

### 6.1 손글씨 모듈이 미치는 영향

**새로 추가되는 컴포넌트**:
- `HandwritingEngine` 인터페이스 및 구현 클래스
- `StrokeRenderer` 인터페이스 및 구현 클래스
- `Stroke`, `StrokePoint`, `StrokeStyle`, `StrokeTool` 도메인 모델
- `DrawingElement` 클래스 (.docx DrawingML 구조)

**기존 모듈과의 통합**:
```mermaid
graph TB
    subgraph "Presentation Layer"
        MainEditorView[MainEditorView]
        EditorViewModel[EditorViewModel]
    end

    subgraph "Application Layer"
        TextEditorEngine[TextEditorEngine]
        HandwritingEngine[HandwritingEngine]
    end

    subgraph "Domain Layer"
        Document[Document]
        Paragraph[Paragraph]
        Run[Run]
        DrawingElement[DrawingElement]
    end

    subgraph "Infrastructure Layer"
        PositionCalculator[PositionCalculator]
        TextRenderer[TextRenderer]
        StrokeRenderer[StrokeRenderer]
    end

    MainEditorView --> EditorViewModel
    EditorViewModel --> TextEditorEngine
    EditorViewModel --> HandwritingEngine

    TextEditorEngine --> Run
    HandwritingEngine --> DrawingElement

    Run --> Paragraph
    DrawingElement --> Paragraph

    MainEditorView --> PositionCalculator
    MainEditorView --> TextRenderer
    MainEditorView --> StrokeRenderer
```

**인터페이스 변경**:
- `Paragraph.addElement(element: ParagraphElement)` - 기존 메서드, DrawingElement 지원
- `EditorViewModel` - 입력 모드 전환 상태 추가 (TEXT_MODE, HANDWRITING_MODE)
- `MainEditorView.onTouchEvent()` - 입력 모드에 따라 다른 엔진으로 라우팅

### 6.2 레이어 합성이 미치는 영향

**새로 추가되는 컴포넌트**:
- `Layer` 인터페이스
- `TextLayer` 클래스
- `HandwritingLayer` 클래스
- `LayerManager` 클래스
- `CompositeRenderer` 클래스

**RenderingPipeline 변경**:
```kotlin
// Before (Phase 1): 단일 레이어 렌더링
class RenderingPipelineImpl {
    fun renderDocument(canvas: Canvas, document: Document, ...) {
        // 텍스트만 렌더링
    }
}

// After (Phase 2): 다중 레이어 렌더링
class RenderingPipelineImpl(
    private val layerManager: LayerManager,
    private val compositeRenderer: CompositeRenderer
) {
    fun renderDocument(canvas: Canvas, document: Document, ...) {
        // CompositeRenderer가 모든 레이어 렌더링
        compositeRenderer.render(canvas, viewport)
    }
}
```

**성능 영향**:
- 레이어 추가로 렌더링 복잡도 증가
- Dirty 영역 최적화로 성능 저하 최소화
- 목표: 전체 성능 저하 < 5%

### 6.3 선택 영역이 미치는 영향

**새로 추가되는 컴포넌트**:
- `Selection` 데이터 모델
- `SelectionManager` 인터페이스 및 구현 클래스
- `SelectionRenderer` 클래스 (선택 영역 하이라이트)

**TextEditorEngine 확장**:
```kotlin
interface TextEditorEngine {
    // 기존 메서드...

    // 새로 추가
    fun setSelection(paragraph: Paragraph, start: Int, end: Int)
    fun clearSelection()
    fun getSelection(): Selection?
    fun deleteSelection()
    fun copySelection(): String?
    fun pasteAtSelection(text: String)
    fun applyFormatToSelection(format: TextFormat)
}
```

**렌더링 파이프라인 통합**:
- 선택 영역 하이라이트 렌더링 추가
- 커서와 선택 영역의 우선순위 조정

### 6.4 방안 C가 미치는 영향

**제거되는 코드**:
- `MainEditorView.createPaintForRun()` 메서드
- MainEditorView의 Paint 관련 임시 코드

**TextRenderer 확장** (필요 시):
```kotlin
interface TextRenderer {
    // 기존 메서드...

    // 새로 추가 (필요 시)
    fun measureDescentPixel(format: SimpleTextFormat): Float
    fun measureDescentPixel(run: Run): Float
}
```

**아키텍처 개선 효과**:
- ✅ Clean Architecture SRP 원칙 100% 준수
- ✅ 관심사 완전 분리 (MainEditorView: 좌표, TextRenderer: 메트릭)
- ✅ 확장성 향상 (Phase 3+ 최적화 시 TextRenderer만 수정)

---

## 7. Technical Debt 해결 계획

### 7.1 현재 기술 부채 (Font Family 설계 보고서 13.3절 기반)

#### 7.1.1 Paint 풀링 부재

**현상**:
- 매 렌더링마다 새 Paint 객체 생성
- GC 압력 증가, 렌더링 성능 저하 가능성

**영향**:
- 현재는 큰 문제 없음 (30Hz 목표 달성)
- Phase 2 60Hz 목표 달성 시 병목 가능성

**해결 시점**: Phase 2+ (TextColor 구현 후)

**해결 방안**:
```kotlin
// TextRenderer.kt
private val paintPool = mutableMapOf<TextFormat, Paint>()

private fun createPaint(format: TextFormat): Paint {
    return paintPool.getOrPut(format) {
        Paint().apply {
            // Paint 설정...
        }
    }
}

// 메모리 관리
fun clearPaintPool() {
    paintPool.clear()
}
```

**예상 효과**:
- Paint 생성 횟수 70-80% 감소
- GC 압력 감소
- 렌더링 성능 5-10% 향상

**우선순위**: 🟡 중간 (Phase 2+ TextColor 이후)

#### 7.1.2 Typeface 캐싱 부재

**현상**:
- `Typeface.create()` 호출 빈도 높음
- Android 내부 캐싱 존재하지만 추가 최적화 가능

**영향**:
- 미미한 오버헤드
- Phase 3 120Hz 목표 달성 시 최적화 필요

**해결 시점**: Phase 3+ (텍스트 렌더링 최적화 단계)

**해결 방안**:
```kotlin
// TextRenderer.kt
private val typefaceCache = mutableMapOf<Pair<FontFamily, Int>, Typeface>()

private fun getTypeface(family: FontFamily, style: Int): Typeface {
    val key = family to style
    return typefaceCache.getOrPut(key) {
        Typeface.create(family.toAndroidFontFamily(), style)
    }
}
```

**예상 효과**:
- GC 압력 50% 감소
- 측정 속도 3배 향상

**우선순위**: 🟢 낮음 (Phase 3+)

#### 7.1.3 Custom Serializer 테스트 부족

**현상**:
- FontFamilySerializer 엣지 케이스 테스트 미비
- 기존 문서 호환성 리스크

**영향**:
- 데이터 무결성 문제 가능성
- 사용자 문서 손상 리스크

**해결 시점**: Phase 2 (Font Family 구현 완료 직후)

**추가 테스트 케이스**:
```kotlin
@Test
fun `deserialize legacy JSON with various font names`() {
    // "Arial", "Helvetica", "sans-serif" → SANS_SERIF
    // "Times", "Times New Roman", "Georgia" → SERIF
    // "Courier", "Courier New", "Consolas" → MONOSPACE
    // "UnknownFont" → SANS_SERIF (fallback)
}

@Test
fun `deserialize JSON with missing fontFamily field`() {
    // 기본값 SANS_SERIF 적용 확인
}

@Test
fun `serialize and deserialize all FontFamily enums`() {
    // 모든 enum 값 왕복 테스트
}
```

**예상 시간**: 1-2시간

**우선순위**: 🔴 높음 (데이터 무결성 최우선)

### 7.2 기술 부채 정리 우선순위

```mermaid
graph LR
    A[1. Custom Serializer 테스트<br/>Phase 2, 1-2시간<br/>🔴 데이터 무결성]
    B[2. Paint 풀링<br/>Phase 2+, 2-3시간<br/>🟡 성능 개선]
    C[3. Typeface 캐싱<br/>Phase 3+, 2-3시간<br/>🟢 성능 개선]

    A --> B --> C
```

**Phase 2 정리 항목**:
1. 🔴 Custom Serializer 테스트 보강 (1-2시간)
2. 🟡 Paint 풀링 도입 (2-3시간, TextColor 이후)

**Phase 3+ 정리 항목**:
1. 🟢 Typeface 캐싱 레이어 추가 (2-3시간)
2. 폰트 메트릭 측정 결과 캐싱 (2-3시간)
3. Paint 풀 크기 최적화 (1시간)

---

## 8. 성능 최적화 계획

### 8.1 Phase 2 성능 목표

**현재 상태 (Phase 1)**:
- 렌더링 FPS: 30Hz+ (33ms per frame)
- 텍스트 렌더링: 정상 동작
- 메모리 사용량: 적정 수준

**Phase 2 목표**:
- 렌더링 FPS: 60Hz (16ms per frame)
- 손글씨 입력 지연: < 16ms
- 레이어 합성 렌더링: < 16ms
- 선택 영역 렌더링: < 8ms
- 전체 성능 저하: < 5%

### 8.2 손글씨 입력 최적화

**최적화 기법**:
1. **입력 버퍼링**
   - 터치 이벤트를 버퍼에 축적
   - 주기적으로 일괄 처리
   - 백프레셔 처리

2. **Stroke 최적화**
   - Douglas-Peucker 알고리즘
   - 점 개수 30% 감소
   - 메모리 사용량 감소

3. **비동기 처리**
   - Coroutine 기반 비동기 최적화
   - UI 스레드 블로킹 방지
   - Dispatchers.Default 사용

**측정 방법**:
```kotlin
// HandwritingEngine.kt
val startTime = System.nanoTime()
onTouchMove(x, y, pressure)
val elapsedTime = (System.nanoTime() - startTime) / 1_000_000.0 // ms
Log.d("Performance", "Touch event time: $elapsedTime ms")
```

### 8.3 레이어 합성 최적화

**최적화 기법**:
1. **Dirty 영역 최적화**
   - 변경된 영역만 재렌더링
   - RenderCache 활용
   - 무효화 추적

2. **레이어별 캐싱**
   - 각 레이어를 Bitmap으로 캐싱
   - 변경되지 않은 레이어는 재사용
   - 메모리 vs 성능 트레이드오프

3. **하드웨어 가속**
   - Canvas Hardware Acceleration 활용
   - RenderScript 고려 (Phase 3+)

**측정 방법**:
```kotlin
// CompositeRenderer.kt
val startTime = System.nanoTime()
render(canvas, viewport)
val elapsedTime = (System.nanoTime() - startTime) / 1_000_000.0 // ms
Log.d("Performance", "Composite render time: $elapsedTime ms")
```

### 8.4 선택 영역 최적화

**최적화 기법**:
1. **효율적인 하이라이트 렌더링**
   - 선택 영역을 Rect로 계산
   - Canvas.drawRect() 한 번에 렌더링
   - 불필요한 Paint 생성 방지

2. **드래그 이벤트 쓰로틀링**
   - 과도한 업데이트 방지
   - 최소 간격 설정 (16ms)

**측정 방법**:
```kotlin
// SelectionRenderer.kt
val startTime = System.nanoTime()
renderSelection(canvas, selection)
val elapsedTime = (System.nanoTime() - startTime) / 1_000_000.0 // ms
Log.d("Performance", "Selection render time: $elapsedTime ms")
```

### 8.5 성능 프로파일링 도구

**사용 도구**:
- Android Profiler (CPU, Memory, Network)
- Systrace (프레임 드롭 분석)
- Custom Logging (렌더링 시간 측정)

**측정 항목**:
- 평균 프레임 시간
- 최대 프레임 시간
- GC 빈도
- 메모리 사용량
- CPU 사용률

**합격 기준**:
- 평균 프레임 시간: < 16ms (60fps)
- 최대 프레임 시간: < 33ms (30fps 하한선)
- GC 빈도: Phase 1 대비 ±20% 이내
- 메모리 사용량: < 100MB (전체 앱)

---

## 9. 테스트 전략

### 9.1 단위 테스트

**손글씨 모듈**:
```kotlin
// HandwritingEngineTest.kt
@Test
fun `startStroke creates new stroke`() {
    engine.startStroke(100f, 100f, 0.5f)
    assertNotNull(engine.getCurrentStroke())
}

@Test
fun `continueStroke adds points to current stroke`() {
    engine.startStroke(100f, 100f, 0.5f)
    engine.continueStroke(110f, 110f, 0.6f)
    assertEquals(2, engine.getCurrentStroke()?.points?.size)
}

@Test
fun `endStroke finalizes and optimizes stroke`() {
    // ... 여러 점 추가 ...
    val stroke = engine.endStroke()
    assertNotNull(stroke)
    assertTrue(stroke.points.size < originalPointCount) // 최적화 검증
}

// StrokeRendererTest.kt
@Test
fun `render stroke with pressure variation`() {
    val stroke = createTestStroke()
    renderer.render(canvas, stroke)
    // Paint 설정 검증
}
```

**레이어 합성**:
```kotlin
// LayerManagerTest.kt
@Test
fun `addLayer increases layer count`() {
    val layer = TextLayer()
    manager.addLayer(layer)
    assertEquals(1, manager.getLayers().size)
}

@Test
fun `getLayers returns layers sorted by Z-Order`() {
    val layer1 = TextLayer(zOrder = 0)
    val layer2 = HandwritingLayer(zOrder = 1)
    manager.addLayer(layer2)
    manager.addLayer(layer1)
    val layers = manager.getLayers()
    assertEquals(layer1, layers[0])
    assertEquals(layer2, layers[1])
}

// CompositeRendererTest.kt
@Test
fun `render calls each layer render method`() {
    val textLayer = mock<TextLayer>()
    val handwritingLayer = mock<HandwritingLayer>()
    manager.addLayer(textLayer)
    manager.addLayer(handwritingLayer)

    renderer.render(canvas, viewport)

    verify(textLayer).render(canvas, viewport)
    verify(handwritingLayer).render(canvas, viewport)
}
```

**선택 영역**:
```kotlin
// SelectionManagerTest.kt
@Test
fun `setSelection creates valid selection`() {
    manager.setSelection(paragraph, 0, 5)
    val selection = manager.getSelection()
    assertNotNull(selection)
    assertEquals(0, selection?.startOffset)
    assertEquals(5, selection?.endOffset)
}

@Test
fun `deleteSelection removes selected text`() {
    paragraph.addRun(Run(text = "Hello World"))
    manager.setSelection(paragraph, 0, 5)
    manager.deleteSelection()
    assertEquals(" World", paragraph.getText())
}

@Test
fun `applyFormatToSelection changes format of selected text`() {
    // ...
}
```

### 9.2 통합 테스트

**텍스트 + 손글씨 통합**:
```kotlin
@Test
fun `user can input text and handwriting in same document`() {
    // 1. 텍스트 입력
    viewModel.insertText("Hello")

    // 2. 손글씨 모드 전환
    viewModel.setInputMode(InputMode.HANDWRITING)

    // 3. 손글씨 입력
    viewModel.startStroke(100f, 100f, 0.5f)
    viewModel.continueStroke(110f, 110f, 0.6f)
    viewModel.endStroke()

    // 4. 문서 상태 검증
    val paragraph = document.sections[0].paragraphs[0]
    assertEquals(2, paragraph.elements.size) // Run + DrawingElement
    assertTrue(paragraph.elements[0] is Run)
    assertTrue(paragraph.elements[1] is DrawingElement)
}
```

**레이어 렌더링**:
```kotlin
@Test
fun `layers render in correct Z-Order`() {
    // 1. 텍스트 + 손글씨 문서 생성
    val document = createTestDocument()

    // 2. 렌더링 파이프라인 실행
    val bitmap = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    pipeline.renderDocument(canvas, document)

    // 3. 픽셀 검증 (텍스트 위에 손글씨가 렌더링됨)
    // ...
}
```

**선택 영역**:
```kotlin
@Test
fun `user can select and delete text`() {
    // 1. 텍스트 입력
    viewModel.insertText("Hello World")

    // 2. 드래그로 선택 영역 설정
    viewModel.startSelection(0, 0) // "Hello" 시작
    viewModel.updateSelection(50, 0) // "Hello" 끝

    // 3. 선택 영역 삭제
    viewModel.deleteSelection()

    // 4. 결과 검증
    assertEquals(" World", document.sections[0].paragraphs[0].getText())
}
```

### 9.3 성능 테스트

**손글씨 입력 지연**:
```kotlin
@Test
fun `handwriting input latency is less than 16ms`() {
    val latencies = mutableListOf<Long>()

    repeat(100) {
        val start = System.nanoTime()
        engine.onTouchMove(100f, 100f, 0.5f)
        val elapsed = (System.nanoTime() - start) / 1_000_000 // ms
        latencies.add(elapsed)
    }

    val avgLatency = latencies.average()
    val maxLatency = latencies.maxOrNull() ?: 0

    assertTrue(avgLatency < 16, "Avg latency: $avgLatency ms")
    assertTrue(maxLatency < 16, "Max latency: $maxLatency ms")
}
```

**레이어 합성 성능**:
```kotlin
@Test
fun `composite rendering is less than 16ms`() {
    val document = createComplexDocument() // 10 paragraphs, 50 strokes
    val bitmap = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val times = mutableListOf<Long>()
    repeat(30) {
        val start = System.nanoTime()
        pipeline.renderDocument(canvas, document)
        val elapsed = (System.nanoTime() - start) / 1_000_000 // ms
        times.add(elapsed)
    }

    val avgTime = times.average()
    assertTrue(avgTime < 16, "Avg render time: $avgTime ms")
}
```

### 9.4 ADB 자동 테스트 확장

**손글씨 입력 시뮬레이션**:
```bash
# test_handwriting_input.sh
adb shell am broadcast -a com.starpiece.docunote.TEST \
  --es command "handwriting_mode"

adb shell input touchscreen swipe 100 100 200 200 1000 # 1초 동안 스와이프

adb shell am broadcast -a com.starpiece.docunote.TEST \
  --es command "get_state"

# 스크린샷 캡처
adb exec-out screencap -p > handwriting_test_$(date +%s).png
```

**레이어 렌더링 검증**:
```bash
# test_layer_rendering.sh
adb shell am broadcast -a com.starpiece.docunote.TEST \
  --es command "text_mode"
adb shell am broadcast -a com.starpiece.docunote.TEST \
  --es command "insert_text" --es text "Hello"

adb shell am broadcast -a com.starpiece.docunote.TEST \
  --es command "handwriting_mode"
# ... 손글씨 입력 ...

# 스크린샷 비교
adb exec-out screencap -p > layer_test_$(date +%s).png
```

---

## 10. 리스크 관리

### 10.1 기술적 리스크

| 리스크 | 확률 | 영향 | 완화 전략 |
|--------|------|------|-----------|
| **손글씨 입력 지연** | 중 | 높음 | 프로파일링, Stroke 최적화, 비동기 처리, 입력 버퍼링 |
| **레이어 합성 성능 저하** | 중 | 중 | Dirty 영역 최적화, 캐싱 전략, 하드웨어 가속 활용 |
| **선택 영역 복잡도** | 낮음 | 낮음 | Phase 1.5 덕분에 단순화 (Paragraph offset 기반) |
| **방안 C 회귀 버그** | 낮음 | 중 | ADB 자동 테스트, 시각적 검증, 단계별 커밋 |
| **Phase 2 일정 지연** | 낮음 | 중 | 버퍼 1일 확보 (선택 영역 단순화), 작업 우선순위 조정 |
| **손글씨-텍스트 통합 이슈** | 중 | 높음 | 사전 LLD 작성, 명확한 인터페이스 정의, 통합 테스트 |

### 10.2 일정 리스크

**버퍼 전략**:
- 손글씨 모듈: 5일 (여유 없음, LLD 사전 작성으로 완화)
- 렌더링 확장: 2일 (1일 여유 가능)
- 선택 영역: 2일 (Phase 1.5 덕분에 1일 버퍼 확보)
- 방안 C: 0.5일 (통합 테스트와 병행)

**롤백 계획**:
- Git 커밋 단계별 분리 (각 Day마다 커밋)
- 각 Day마다 태그 생성 (phase2-day1, phase2-day2...)
- 문제 발생 시 이전 Day로 복귀
- 중요 마일스톤마다 백업 브랜치 생성

### 10.3 품질 리스크

**완화 전략**:
- ADB 자동 테스트 확장 (손글씨, 레이어, 선택 영역)
- 단위 테스트 커버리지 > 80% 유지
- 통합 테스트 매일 실행
- 성능 프로파일링 도구 활용
- 코드 리뷰 프로세스 강화

### 10.4 리스크 모니터링

**주간 리스크 리뷰**:
- Week 1 (Day 1-5): 손글씨 모듈 진행 상황 점검
- Week 2 (Day 6-10): 통합 상태 및 성능 점검

**리스크 지표**:
- 일정 준수율 (계획 대비 실제 진행률)
- 성능 목표 달성률 (60fps 목표 대비)
- 버그 발생 빈도
- 테스트 커버리지 변화

**에스컬레이션 기준**:
- 일정 지연 2일 이상
- 성능 목표 30% 이상 미달
- 크리티컬 버그 발생

---

## 11. 마일스톤 및 일정

### 11.1 주요 마일스톤

| 마일스톤 | 날짜 | 상태 | 완료 조건 |
|---------|------|------|----------|
| **M1.1: Font Family 완료** | 2025-10-15 | 🔄 진행 중 | Font Family 구현 및 테스트 완료 |
| **M1.2: Phase 1 완료** | 2025-10-15 | 🔄 진행 중 | Phase 1 성공 기준 100% 달성 |
| **M2.1: Phase 2 준비 완료** | 2025-10-18 | 예정 | LLD 작성, 계획 수립, 테스트 인프라 |
| **M2.2: 손글씨 모듈 완료** | 2025-10-23 | 예정 | HandwritingEngine, StrokeRenderer 구현 완료 |
| **M2.3: 레이어 합성 완료** | 2025-10-25 | 예정 | LayerManager, CompositeRenderer 구현 완료 |
| **M2.4: 선택 영역 완료** | 2025-10-28 | 예정 | SelectionManager, 편집 연산 구현 완료 |
| **M2.5: 방안 C 완료** | 2025-10-29 | 예정 | Paint 생성 로직 완전 분리 |
| **M2: Phase 2 완료 (v0.1)** | 2025-10-29 | 예정 | Phase 2 성공 기준 100% 달성 |

### 11.2 Phase 2 상세 일정표

| Week | Day | 날짜 | 작업 | 산출물 | 상태 |
|------|-----|------|------|--------|------|
| **준비** | Prep 1 | 10-16 | 손글씨 LLD 1부 | LLD 15페이지 | 예정 |
| | Prep 2 | 10-17 | 손글씨 LLD 2부 | LLD 30페이지, 다이어그램 | 예정 |
| | Prep 3 | 10-18 | 방안 C 계획 | 작업 계획서, 테스트 케이스 | 예정 |
| **Week 1** | Day 1 | 10-19 | HandwritingEngine 기본 | 터치 이벤트 처리 | 예정 |
| | Day 2 | 10-20 | HandwritingEngine 최적화 | 압력 감도, 최적화 | 예정 |
| | Day 3 | 10-21 | HandwritingEngine 완성 | 비동기 처리, 성능 | 예정 |
| | Day 4 | 10-22 | StrokeRenderer 기본 | Path 변환, 렌더링 | 예정 |
| | Day 5 | 10-23 | StrokeRenderer 완성 | 압력 변형, 블렌딩 | 예정 |
| **Week 2** | Day 6 | 10-24 | Layer 추상화 | TextLayer, HandwritingLayer | 예정 |
| | Day 7 | 10-25 | LayerManager & Composite | 레이어 합성 렌더링 | 예정 |
| | Day 8 | 10-27 | SelectionManager | 선택 영역 관리 | 예정 |
| | Day 9 | 10-28 | Selection 렌더링 & 편집 | 편집 연산 구현 | 예정 |
| | Day 10 | 10-29 | 방안 C + 통합 테스트 | v0.1 릴리스 준비 | 예정 |

### 11.3 주간 체크포인트

**Week 0 (준비 기간) 체크포인트 (2025-10-18)**:
- [ ] 손글씨 모듈 LLD 작성 완료 (30페이지 이상)
- [ ] 방안 C 작업 계획서 작성 완료
- [ ] ADB 테스트 스크립트 확장 완료

**Week 1 체크포인트 (2025-10-23)**:
- [ ] HandwritingEngine 구현 완료
- [ ] StrokeRenderer 구현 완료
- [ ] 손글씨 입력 지연 < 16ms 달성
- [ ] 단위 테스트 커버리지 > 80%

**Week 2 체크포인트 (2025-10-29)**:
- [ ] LayerManager & CompositeRenderer 구현 완료
- [ ] SelectionManager 구현 완료
- [ ] 방안 C 완료
- [ ] Phase 2 통합 테스트 통과
- [ ] 성능 목표 달성 (60fps)

---

## 12. 다음 단계

### 12.1 즉시 착수할 작업 (Phase 1 완료)

**2025-10-14 ~ 10-15 (1-2일)**:
1. Font Family 구현 완료
   - [ ] Phase 1: 도메인 계층 (2시간)
   - [ ] Phase 2: 렌더링 계층 (1.5시간)
   - [ ] Phase 3: UI 계층 (2시간)
   - [ ] Phase 4: 데이터 계층 (1.5시간)
   - [ ] Phase 5: 테스트 및 검증 (1시간)

2. Phase 1 완료 확인 (2025-10-15)
   - [ ] 12가지 스타일 조합 시각적 검증
   - [ ] 저장/불러오기 사이클 테스트
   - [ ] Phase 1 통합 테스트
   - [ ] Phase 1 완료 보고서 작성

### 12.2 Phase 2 준비 착수 (2025-10-16)

**Day 1 작업 (2025-10-16)**:
1. 손글씨 모듈 LLD 작성 시작 (1부)
   - [ ] 아키텍처 설계
   - [ ] Stroke 데이터 구조 정의
   - [ ] HandwritingEngine 인터페이스 설계
   - [ ] 성능 목표 수립

2. ADB 테스트 스크립트 확장 시작 (병행)
   - [ ] 손글씨 입력 시뮬레이션 스크립트
   - [ ] 레이어 렌더링 검증 스크립트

### 12.3 Phase 2 구현 착수 (2025-10-19)

**Day 1 작업 (2025-10-19)**:
1. Phase 2 킥오프
   - [ ] Phase 2 킥오프 미팅
   - [ ] LLD 검토 및 최종 확인
   - [ ] 개발 환경 설정

2. HandwritingEngine 구현 시작
   - [ ] 프로젝트 구조 생성
   - [ ] MotionEvent 처리
   - [ ] Stroke 생성 기본 로직

### 12.4 후속 계획 수립

**Phase 2 완료 후 (2025-10-30 ~ 11-01)**:
1. Phase 2 회고 (1일)
   - 학습사항 정리
   - 기술 부채 재평가
   - Phase 3 준비 사항 도출

2. Phase 3 계획 수립 (2일)
   - 도형 모듈 LLD 작성
   - 이미지 모듈 LLD 작성
   - 수식 모듈 LLD 작성
   - 120Hz 최적화 전략 수립

**Phase 2+ 서식 기능 우선순위 결정 (2025-11-02)**:
1. TextColor 구현 시점 결정
2. StrikeThru 구현 시점 결정
3. 폰트 크기 세밀화 구현 시점 결정
4. Paint 풀링 도입 시점 결정

---

## 13. 결론

### 13.1 Phase 2 계획 요약

Docunote Phase 2는 **텍스트 + 손글씨 통합 편집 환경**을 구축하여 **v0.1 릴리스**를 목표로 합니다.

**핵심 성과물**:
- ✅ 손글씨 입력 모드 (펜, 압력 펜, 형광펜)
- ✅ 텍스트 레이어 + 손글씨 레이어 합성
- ✅ 선택 영역 구현 (Paragraph offset 기반)
- ✅ Clean Architecture 100% 달성 (방안 C 완료)

**일정**:
- **준비 기간**: 2025-10-16 ~ 10-18 (3일)
- **구현 기간**: 2025-10-19 ~ 10-29 (10일)
- **총 기간**: 13일

**성공 기준**:
- 기능적: 손글씨 입력, 레이어 합성, 선택 영역, 방안 C
- 품질적: 단위 테스트 > 80%, 통합 테스트 통과
- 성능적: 60fps 달성, 입력 지연 < 16ms
- 아키텍처적: Clean Architecture 100% 준수

### 13.2 Phase 1에서의 학습 활용

**성공 패턴 반복**:
- ✅ 사전 준비 기간 확보 (LLD 작성, 계획 수립)
- ✅ 단계별 구현 (손글씨 → 레이어 → 선택 영역 → 아키텍처)
- ✅ Clean Architecture 원칙 철저히 준수
- ✅ 테스트 주도 개발 (TDD)

**개선 사항 반영**:
- ✅ 기술 부채 점진적 해결 (Custom Serializer 테스트, Paint 풀링)
- ✅ 성능 최적화 병행 (Dirty 영역 최적화, 캐싱)
- ✅ 리스크 관리 강화 (버퍼 확보, 롤백 계획)

### 13.3 Phase 3 전망

**Phase 2 완료 시 확보되는 기반**:
- ✅ 텍스트 + 손글씨 통합 편집 환경
- ✅ 레이어 기반 아키텍처
- ✅ Clean Architecture 100% 달성
- ✅ 60fps 렌더링 성능

**Phase 3 확장 계획**:
- 도형 모듈 (Line, Polygon, Arrow, TextBox)
- 이미지 모듈 (삽입, 변형, 최적화)
- 수식 모듈 (LaTeX 렌더링)
- 120Hz 렌더링 최적화
- .docx 완전 호환

---

**문서 종료**

**다음 갱신**: Phase 2 준비 완료 후 (v1.1) 또는 Phase 2 완료 후 (v2.0)
**예상 갱신일**: 2025-10-18 (Phase 2 준비 완료) 또는 2025-10-29 (Phase 2 완료)
