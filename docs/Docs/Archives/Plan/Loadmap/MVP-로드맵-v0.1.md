# Docunote MVP 우선 개발 로드맵

## 문서 정보

**문서 번호**: DOC-ROADMAP-MVP-001
**버전**: v0.1
**작성일**: 2025-10-07
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD 0.11
- LLD 작성 순서 추천 보고서 (Strategy C)
- 프로젝트 기획 문서 v0.1

---

## 1. 문서 개요

### 1.1 로드맵 목적

본 로드맵은 Docunote 프로젝트의 **MVP 우선 접근 전략 (Strategy C)**을 구체화하여, 빠른 프로토타입 개발과 점진적 기능 확장을 통해 6-7주 내에 전체 기능을 완성하는 실행 계획을 제공합니다.

### 1.2 MVP 전략 선택 이유

#### 전략 B (병렬 접근) 대비 장점

1. **조기 검증**: 2주 만에 동작하는 텍스트 편집 데모 확보
2. **리스크 조기 발견**: 핵심 아키텍처 이슈를 초기에 파악 가능
3. **실질적 피드백**: 실제 사용 가능한 프로토타입으로 사용자 피드백 수집
4. **유연한 우선순위**: Phase별로 기능 우선순위 재조정 가능
5. **학습 곡선 완화**: 점진적 복잡도 증가로 기술 습득 용이

#### Strategy C의 철학

> "완벽한 설계보다 동작하는 프로토타입이 더 많은 것을 가르쳐준다"

- **Fail Fast**: 문제를 빨리 발견하고 빨리 수정
- **Iterative Development**: 반복적 개선을 통한 품질 향상
- **Value First**: 핵심 가치(텍스트+손글씨)부터 구현

### 1.3 전체 타임라인 요약

```mermaid
gantt
    title Docunote MVP 개발 타임라인 (6-7주)
    dateFormat YYYY-MM-DD
    section Phase 1: MVP
    레이아웃 모듈 (간소화)           :p1a, 2025-10-08, 3d
    문서 관리 모듈 (텍스트만)        :p1b, 2025-10-08, 3d
    텍스트 편집 모듈                :p1c, 2025-10-11, 4d
    렌더링 모듈 (텍스트만)          :p1d, 2025-10-15, 2d
    UI 모듈 (기본)                  :p1e, 2025-10-17, 2d
    Phase 1 통합 및 데모            :milestone, 2025-10-18, 0d

    section Phase 2: 핵심 기능
    손글씨 모듈                     :p2a, 2025-10-21, 5d
    렌더링 모듈 확장 (레이어)       :p2b, 2025-10-26, 3d
    Phase 1 리팩토링                :p2c, 2025-10-29, 2d
    Phase 2 통합 및 v0.1 릴리스     :milestone, 2025-10-31, 0d

    section Phase 3: 전체 기능
    도형 모듈                       :p3a, 2025-11-03, 3d
    이미지 모듈                     :p3b, 2025-11-06, 4d
    수식 모듈                       :p3c, 2025-11-10, 5d
    아키텍처 완성 및 최적화         :p3d, 2025-11-15, 3d
    Phase 3 통합 및 v1.0 릴리스     :milestone, 2025-11-18, 0d
```

| Phase | 기간 | 누적 | 목표 산출물 |
|-------|------|------|------------|
| **Phase 1: MVP** | 2주 (10일) | 2주 | 텍스트 편집 데모 |
| **Phase 2: 핵심 기능** | 2주 (10일) | 4주 | 텍스트+손글씨 v0.1 |
| **Phase 3: 전체 기능** | 2-3주 (12-15일) | 6-7주 | 전체 기능 v1.0 |

---

## 2. MVP 정의

### 2.1 MVP 범위

**MVP의 핵심 질문**: "무엇이 Docunote의 최소 가치인가?"

**답변**: MS Word처럼 텍스트를 입력하고 편집할 수 있는 문서 편집기

#### MVP에 포함되는 기능

✅ **텍스트 입력 및 편집**
- 키보드 입력
- 커서 이동
- 텍스트 선택, 복사, 붙여넣기

✅ **기본 서식**
- 폰트 종류, 크기
- 굵게, 기울임, 밑줄
- 텍스트 정렬 (좌, 중, 우)

✅ **문서 구조**
- Section 기반 페이지 관리
- Paragraph 단위 편집
- Run 단위 서식 적용

✅ **파일 관리**
- 새 문서 생성
- 로컬 저장 (.docx 간소화 버전)
- 문서 열기

✅ **기본 UI**
- 중앙 편집 영역
- 우측 도구 모음 (글꼴 탭만)
- 좌측 페이지 썸네일 (정적)

#### MVP에서 제외되는 기능

❌ 손글씨 레이어 → Phase 2
❌ 도형, 이미지, 수식 → Phase 3
❌ 고급 서식 (줄 간격, 글머리 기호) → Phase 3
❌ 동적 레이아웃 계산 → Phase 2-3
❌ 120Hz 최적화 → Phase 3
❌ .docx 완전 호환 → Phase 3

### 2.2 핵심 가치 제안

**Phase 1 데모 시연 시나리오**:

```
1. 사용자가 앱을 실행한다
2. "새 문서" 버튼을 누른다
3. 화면 중앙에 빈 페이지가 나타난다
4. 키보드로 텍스트를 입력한다
5. 입력한 텍스트가 실시간으로 화면에 표시된다
6. 우측 도구 모음에서 폰트를 변경한다
7. 선택한 텍스트의 폰트가 변경된다
8. "저장" 버튼을 눌러 문서를 저장한다
9. 앱을 종료했다가 다시 열어 문서를 불러온다
10. 이전에 작성한 내용이 그대로 유지되어 있다
```

**이 데모가 증명하는 것**:
- ✅ 기본 아키텍처가 동작한다
- ✅ Clean Architecture 레이어가 올바르게 구성되었다
- ✅ .docx 기본 구조를 다룰 수 있다
- ✅ UI ↔ ViewModel ↔ Domain ↔ Data 흐름이 정상이다

### 2.3 기술적 범위

#### 포함 모듈 (간소화 버전)

| 모듈 | MVP 버전 범위 | 완전 버전 대비 |
|------|--------------|---------------|
| **레이아웃 모듈** | 기본 좌표 변환만 (PositionCalculator 기본) | 고급 hit test, 복잡한 요소 배치 제외 |
| **문서 관리 모듈** | 텍스트 구조만 (Document, Section, Paragraph, Run) | DrawingElement, ImageElement 제외 |
| **텍스트 편집 모듈** | 기본 입력/편집, 기본 서식 | 고급 서식, 줄 간격, 글머리 기호 제외 |
| **렌더링 모듈** | 텍스트 렌더링만 (단일 레이어) | 레이어 합성, 최적화 제외 |
| **UI 모듈** | 기본 UI (편집 영역 + 글꼴 탭) | 전체 탭, 동적 썸네일 제외 |

#### 제외 모듈

- ❌ 손글씨 모듈
- ❌ 도형 모듈
- ❌ 이미지 모듈
- ❌ 수식 모듈

---

## 3. Phase 1: 최소 기능 프로토타입 (2주)

### 3.1 Phase 1 목표

**목표**: 텍스트 편집이 가능한 동작하는 데모 앱

**완료 조건**:
- [ ] 텍스트 입력 및 기본 편집 가능
- [ ] 폰트 종류, 크기, 스타일(굵게/기울임/밑줄) 변경 가능
- [ ] 문서를 로컬에 저장하고 불러올 수 있음
- [ ] Section → Paragraph → Run 구조가 정상 동작
- [ ] 기본 UI가 동작 (편집 영역 + 도구 모음)

### 3.2 포함 모듈 및 LLD 작성 범위

#### 3.2.1 레이아웃 모듈 (간소화)

**LLD 작성 범위**:

**✅ 포함**:
- PositionCalculator 기본 구조
  - 화면 좌표 → 문서 좌표 변환
  - 문서 좌표 → 화면 좌표 변환
  - 기본 hitTest() (Paragraph 수준만)
- CoordinateSystem 기본 구조
  - EMU 단위 정의
  - 픽셀 ↔ EMU 변환 함수

**❌ 제외 (Phase 2-3에서 추가)**:
- 복잡한 요소 배치 로직
- 손글씨/도형 요소 hit test
- 동적 레이아웃 재계산
- 줌/패닝 지원

**간소화 전략**:
```kotlin
// MVP 버전: 단순화된 hitTest
fun hitTest(point: Point): Paragraph? {
    // 오직 Paragraph만 찾기
    // Run, DrawingElement는 Phase 2에서
}

// MVP 버전: 고정 줌 레벨
val zoomLevel = 1.0f // 100% 고정, Phase 3에서 가변으로
```

**예상 작업 기간**: 2-3일

---

#### 3.2.2 문서 관리 모듈 (텍스트 구조만)

**LLD 작성 범위**:

**✅ 포함**:
- Document 도메인 모델
  - `sections: List<Section>`
- Section 도메인 모델
  - `paragraphs: List<Paragraph>`
  - `pageSettings: PageSettings` (간소화)
- Paragraph 도메인 모델
  - `runs: List<Run>`
  - `paragraphFormat: ParagraphFormat` (기본만)
- Run 도메인 모델
  - `text: String`
  - `textFormat: TextFormat` (폰트, 크기, 스타일)
- DocumentRepository 인터페이스
  - `saveDocument(document: Document, path: String)`
  - `loadDocument(path: String): Document`
- FileManager 기본 구현
  - 로컬 파일 시스템 저장/로드
- DocumentSerializer 간소화 버전
  - 텍스트만 포함된 .docx 저장/로드
  - ZIP + XML 기본 구조

**❌ 제외 (Phase 2-3에서 추가)**:
- DrawingElement (손글씨)
- ImageElement (이미지)
- MathElement (수식)
- 복잡한 ParagraphFormat (줄 간격, 들여쓰기)
- 완전한 .docx 호환성 (단순 구조만)

**간소화 전략**:
```kotlin
// MVP 버전: Paragraph는 Run만 포함
sealed interface ParagraphElement
data class Run(...) : ParagraphElement
// DrawingElement, ImageElement는 Phase 2+에서

// MVP 버전: 단순 직렬화
class DocumentSerializer {
    fun serialize(document: Document): ByteArray {
        // 기본 XML 구조만 생성
        // 고급 .docx 요소는 생략
    }
}
```

**예상 작업 기간**: 2-3일

---

#### 3.2.3 텍스트 편집 모듈 (기본 입력/편집)

**LLD 작성 범위**:

**✅ 포함**:
- TextEditorEngine
  - `insertText(position: TextPosition, text: String)`
  - `deleteText(range: TextRange)`
  - `applyFormat(range: TextRange, format: TextFormat)`
  - `getCursorPosition(): TextPosition`
  - `setCursorPosition(position: TextPosition)`
- TextFormatManager
  - `applyFontFamily(fontFamily: String)`
  - `applyFontSize(size: Float)`
  - `applyBold(bold: Boolean)`
  - `applyItalic(italic: Boolean)`
  - `applyUnderline(underline: Boolean)`
- TextRenderer (기본)
  - `render(canvas: Canvas, paragraph: Paragraph)`
  - Android Canvas API를 이용한 텍스트 그리기
  - Run 단위 서식 적용

**❌ 제외 (Phase 2-3에서 추가)**:
- 줄 간격 조절
- 글머리 기호
- 들여쓰기
- 복잡한 텍스트 정렬 (양쪽 정렬)
- 찾기/바꾸기

**간소화 전략**:
```kotlin
// MVP 버전: 기본 서식만
data class TextFormat(
    val fontFamily: String = "Roboto",
    val fontSize: Float = 14f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false
    // 색상, 배경색 등은 Phase 3에서
)

// MVP 버전: 단순 렌더링
class TextRenderer {
    fun render(canvas: Canvas, paragraph: Paragraph) {
        paragraph.runs.forEach { run ->
            // Paint 설정 후 drawText
            // 복잡한 레이아웃 계산 없음
        }
    }
}
```

**예상 작업 기간**: 3-4일

---

#### 3.2.4 렌더링 모듈 (텍스트만)

**LLD 작성 범위**:

**✅ 포함**:
- RenderingEngine (간소화)
  - `render(canvas: Canvas, document: Document)`
  - Section → Paragraph 순회하며 렌더링
- ViewportManager (기본)
  - `getVisibleArea(): Rect`
  - 화면 영역 정보 제공 (고정)

**❌ 제외 (Phase 2-3에서 추가)**:
- LayerManager (레이어 합성)
- CompositeRenderer (다중 레이어)
- 더블 버퍼링
- 부분 렌더링 최적화
- 줌/패닝 지원
- 120Hz 최적화

**간소화 전략**:
```kotlin
// MVP 버전: 단일 레이어 렌더링
class RenderingEngine(
    private val textRenderer: TextRenderer
) {
    fun render(canvas: Canvas, document: Document) {
        document.sections.forEach { section ->
            section.paragraphs.forEach { paragraph ->
                textRenderer.render(canvas, paragraph)
            }
        }
        // 손글씨, 도형 레이어는 Phase 2+
    }
}
```

**예상 작업 기간**: 2일

---

#### 3.2.5 UI 모듈 (기본 UI)

**LLD 작성 범위**:

**✅ 포함**:
- MainEditorView
  - 중앙 편집 영역 (Canvas 기반)
  - 터치 이벤트 → ViewModel 전달
- ToolbarManager (글꼴 탭만)
  - 폰트 선택 드롭다운
  - 폰트 크기 선택
  - 굵게/기울임/밑줄 버튼
- PageThumbnailView (정적)
  - 고정된 썸네일 표시 (렌더링 없음)
- EditorViewModel
  - TextEditorEngine 인터페이스
  - 사용자 입력 → UseCase 위임

**❌ 제외 (Phase 2-3에서 추가)**:
- 삽입 탭, 레이아웃 탭
- 동적 썸네일 업데이트
- 펜 도구 UI
- 고급 UI 인터랙션

**간소화 전략**:
```kotlin
// MVP 버전: 기본 UI만
class ToolbarManager {
    val tabs = listOf(
        Tab.Font // 글꼴 탭만
        // Tab.Insert, Tab.Layout은 Phase 2-3
    )
}

// MVP 버전: 정적 썸네일
class PageThumbnailView {
    fun showThumbnails(pageCount: Int) {
        // 단순 페이지 번호 목록만
        // 실제 렌더링은 Phase 3
    }
}
```

**예상 작업 기간**: 2일

---

### 3.3 주차별 상세 계획

#### Week 1 (Day 1-5)

##### Day 1-3: 기반 모듈 병렬 작성

**그룹 A: 레이아웃 모듈 LLD** (담당자: A)
- Day 1: PositionCalculator 클래스 설계
- Day 2: CoordinateSystem 및 EMU 변환 로직 설계
- Day 3: 단위 테스트 케이스 정의, 리뷰

**그룹 B: 문서 관리 모듈 LLD** (담당자: B)
- Day 1: Document/Section/Paragraph/Run 도메인 모델 설계
- Day 2: DocumentRepository, FileManager 인터페이스 설계
- Day 3: DocumentSerializer 간소화 버전 설계, 리뷰

**완료 기준**:
- [ ] 클래스 다이어그램 완성
- [ ] 메서드 시그니처 및 알고리즘 문서화
- [ ] 단위 테스트 케이스 정의
- [ ] 코드 리뷰 완료

##### Day 4-5: 텍스트 편집 모듈 LLD

**작업 내용**:
- Day 4: TextEditorEngine, TextFormatManager 설계
- Day 5: TextRenderer 설계, 통합 검토

**체크포인트 (Day 5 EOD)**:
- [ ] Phase 1 전체 모듈 LLD 초안 완성
- [ ] 모듈 간 인터페이스 검증
- [ ] 주요 데이터 흐름 확인

---

#### Week 2 (Day 6-10)

##### Day 6-7: 렌더링 및 UI 모듈 LLD

**작업 내용**:
- Day 6: RenderingEngine 간소화 버전 설계
- Day 7: UI 모듈 (MainEditorView, ToolbarManager) 설계

##### Day 8-9: 구현 시작 (핵심 우선)

**우선순위 1: 도메인 모델 구현**
- Document, Section, Paragraph, Run 클래스
- 단위 테스트 작성

**우선순위 2: 기본 렌더링**
- TextRenderer 구현
- Canvas에 텍스트 그리기 확인

**우선순위 3: UI 기본 구조**
- Activity, Fragment 구조
- ViewModel 연결

##### Day 10: 통합 및 데모

**목표**: 최소 기능 데모 완성

**데모 시나리오**:
1. 앱 실행
2. 빈 문서 생성
3. 키보드로 "Hello, Docunote!" 입력
4. 텍스트가 화면에 표시됨
5. (가능하면) 폰트 변경 동작

**Phase 1 마일스톤 (M1) 체크**:
- [ ] 텍스트 입력 가능
- [ ] 화면에 렌더링 가능
- [ ] 기본 아키텍처 동작 확인
- [ ] 데모 영상 촬영

---

### 3.4 기술적 제약사항

#### 3.4.1 .docx 호환성 제한

**MVP 단계**:
- 텍스트만 포함된 기본 .docx 구조
- MS Word에서 열 수 있지만, 고급 서식은 미지원
- Phase 3에서 완전 호환으로 확장

**허용되는 간소화**:
```xml
<!-- MVP 버전: 최소 .docx 구조 -->
<w:document>
  <w:body>
    <w:p>
      <w:r>
        <w:rPr>
          <w:rFonts w:ascii="Roboto"/>
          <w:sz w:val="28"/> <!-- 14pt = 28 half-points -->
        </w:rPr>
        <w:t>Hello, Docunote!</w:t>
      </w:r>
    </w:p>
  </w:body>
</w:document>
```

#### 3.4.2 성능 목표 완화

**MVP 단계**:
- 60Hz 렌더링 목표 (120Hz는 Phase 3)
- 짧은 문서 (1-5페이지) 최적화
- 메모리 제한 완화 (1GB 이하)

**Phase 3 목표**:
- 120Hz 렌더링
- 긴 문서 (100+ 페이지) 지원
- 메모리 512MB 이하

#### 3.4.3 UI/UX 제한

**MVP 단계**:
- 기본적인 UI만 (Material Design 기본 컴포넌트)
- 애니메이션 최소화
- 접근성 기능 제한

**Phase 3 확장**:
- 커스텀 UI 컴포넌트
- 부드러운 애니메이션
- 완전한 접근성 지원

---

### 3.5 간소화 전략 및 재작업 리스크

#### 3.5.1 무엇을 생략하는가

**완전히 생략 (Phase 2-3에서 추가)**:
- 손글씨 레이어 관련 모든 코드
- 도형, 이미지, 수식 관련 모든 코드
- 복잡한 레이아웃 계산
- 성능 최적화 (더블 버퍼링, 부분 렌더링)
- 고급 .docx 요소

**단순화 (Phase 2-3에서 확장)**:
- PositionCalculator: 기본 변환만
- DocumentSerializer: 텍스트 구조만
- RenderingEngine: 단일 레이어만
- UI: 글꼴 탭만

#### 3.5.2 재작업 리스크 분석

**높은 재작업 리스크 영역** (🔴):
- **RenderingEngine**: Phase 2에서 레이어 시스템 도입 시 대규모 리팩토링
- **Paragraph 모델**: DrawingElement 추가 시 구조 변경 필요

**중간 재작업 리스크 영역** (🟡):
- **PositionCalculator**: 복잡한 요소 추가 시 확장 필요
- **UI 구조**: 탭 추가 시 구조 변경 가능

**낮은 재작업 리스크 영역** (🟢):
- **Document 모델**: 기본 구조는 유지
- **TextEditorEngine**: 핵심 로직은 안정적
- **FileManager**: 파일 I/O 로직은 독립적

#### 3.5.3 재작업 최소화 전략

**인터페이스 기반 설계**:
```kotlin
// MVP: 텍스트만 렌더링하지만, 인터페이스는 확장 가능하게
interface Renderer {
    fun render(canvas: Canvas, element: ParagraphElement)
}

class TextRenderer : Renderer { /* MVP 구현 */ }
// Phase 2에서 HandwritingRenderer 추가 시 기존 코드 변경 없음
```

**확장 포인트 명시**:
```kotlin
sealed interface ParagraphElement {
    // MVP: Run만 지원
    data class Run(...) : ParagraphElement

    // Phase 2에서 추가 예정 (주석으로 표시)
    // data class DrawingElement(...) : ParagraphElement
    // data class ImageElement(...) : ParagraphElement
}
```

**테스트 주도 개발**:
- 인터페이스에 대한 단위 테스트 작성
- Phase 2-3에서 구현체만 추가하면 테스트 통과하도록

---

### 3.6 마일스톤 및 체크포인트

**M1: MVP 데모 완성 (Week 2, Day 10)**

✅ **완료 조건**:
- 텍스트 입력 및 편집 가능
- 기본 서식(폰트, 크기, 스타일) 적용 가능
- 문서 저장 및 불러오기 가능
- 기본 UI 동작
- 데모 시연 가능

📹 **데모 체크리스트**:
- [ ] 앱 실행 → 새 문서 생성
- [ ] 텍스트 입력: "The quick brown fox jumps over the lazy dog"
- [ ] 일부 텍스트 선택 → 굵게 적용
- [ ] 폰트 변경 (Roboto → Serif)
- [ ] 문서 저장
- [ ] 앱 종료 → 재실행 → 문서 열기
- [ ] 이전 내용 정상 표시 확인

🎯 **성공 기준**:
- 시연 실패 없이 완료
- 크래시 없음
- 텍스트 렌더링 정상
- 파일 저장/로드 정상

⚠️ **실패 시 대응**:
- 주요 버그 1-2일 추가 수정
- Phase 2 시작 지연

---

## 4. Phase 2: 핵심 기능 추가 (2주)

### 4.1 Phase 2 목표

**목표**: Docunote의 핵심 가치인 "텍스트 + 손글씨" 구현

**완료 조건**:
- [ ] 벡터 기반 손글씨 입력 가능
- [ ] 필압 감지 동작
- [ ] 텍스트 레이어 위에 손글씨 레이어 렌더링
- [ ] 손글씨가 포함된 문서 저장/로드 가능
- [ ] 펜 도구 UI 동작
- [ ] v0.1 릴리스 가능 수준

### 4.2 추가 모듈

#### 4.2.1 손글씨 모듈 LLD 작성

**작업 기간**: 5일

**LLD 작성 범위**:

**핵심 클래스**:
- StrokeEngine
  - `beginStroke(point: Point, pressure: Float)`
  - `addStrokePoint(point: Point, pressure: Float)`
  - `endStroke()`
- PressureSensitivityHandler
  - 필압 → 선 두께 변환
  - 스타일러스 입력 감지
- HandwritingRenderer
  - Android Path API 사용
  - Bezier curve 생성
- PenToolManager
  - 펜 종류 (기본 펜, 필압 펜, 형광펜)
  - 펜 속성 관리

**데이터 모델**:
```kotlin
data class Stroke(
    val id: String,
    val points: List<StrokePoint>,
    val penType: PenType,
    val color: Int,
    val baseWidth: Float
)

data class StrokePoint(
    val x: Float, // EMU 단위
    val y: Float,
    val pressure: Float,
    val timestamp: Long
)

data class DrawingElement(
    val strokes: List<Stroke>,
    val bounds: Rect // EMU
) : ParagraphElement
```

**.docx 매핑**:
- DrawingElement → `<w:drawing>`
- Stroke → `<a:path>` (벡터 경로)
- 필압 데이터 → 커스텀 XML 속성

**주요 과제**:
- 🔴 **높은 난이도**: 벡터 경로 생성, 필압 처리
- 🟡 **중간 난이도**: .docx 구조에 벡터 데이터 저장
- 🟢 **낮은 난이도**: UI 연동

**리스크**:
- 필압 감지 하드웨어 호환성 이슈
- 벡터 경로 생성 알고리즘 복잡도
- 실시간 렌더링 성능 (목표: 60Hz → 120Hz는 Phase 3)

**완화 방안**:
- Android Path API 및 Bezier curve 라이브러리 사전 조사
- 필압 미지원 디바이스 대응 (고정 두께)
- 성능 프로파일링 도구 활용

---

#### 4.2.2 렌더링 모듈 확장 (레이어 시스템)

**작업 기간**: 3일

**확장 범위**:

**새로운 컴포넌트**:
- LayerManager
  - 레이어 순서 관리 (텍스트 → 손글씨)
  - 레이어별 가시성 제어
- CompositeRenderer
  - 여러 Renderer 조정
  - 레이어 합성 전략

**리팩토링**:
```kotlin
// Phase 1 (단일 레이어)
class RenderingEngine {
    fun render(canvas: Canvas, document: Document) {
        textRenderer.render(canvas, document)
    }
}

// Phase 2 (다중 레이어)
class RenderingEngine(
    private val compositeRenderer: CompositeRenderer,
    private val layerManager: LayerManager
) {
    fun render(canvas: Canvas, document: Document) {
        val layers = layerManager.getLayers()
        layers.forEach { layer ->
            compositeRenderer.render(canvas, document, layer)
        }
    }
}
```

**레이어 구조**:
```
Layer 0: Background (Phase 1)
Layer 1: Text (Phase 1)
Layer 2: Handwriting (Phase 2)
Layer 3: Shapes (Phase 3)
Layer 4: Images (Phase 3)
```

---

### 4.3 Phase 1 리팩토링

**작업 기간**: 2일

**리팩토링 항목**:

#### 4.3.1 Paragraph 모델 확장
```kotlin
// Phase 1
data class Paragraph(
    val runs: List<Run>
)

// Phase 2
data class Paragraph(
    val elements: List<ParagraphElement> // Run + DrawingElement
)

sealed interface ParagraphElement
data class Run(...) : ParagraphElement
data class DrawingElement(...) : ParagraphElement // 추가
```

#### 4.3.2 DocumentSerializer 확장
- DrawingElement 직렬화/역직렬화 로직 추가
- .docx 구조에 `<w:drawing>` 요소 추가

#### 4.3.3 PositionCalculator 확장
- DrawingElement hit test 추가
```kotlin
fun hitTest(point: Point): HitTestResult {
    // Phase 1: Paragraph만
    // Phase 2: Paragraph + DrawingElement
}
```

#### 4.3.4 UI 확장
- 삽입 탭 추가 (펜 도구)
- 펜 종류 선택 UI
- 펜 색상/두께 조절 UI

---

### 4.4 주차별 상세 계획

#### Week 3 (Day 11-15)

##### Day 11-13: 손글씨 모듈 LLD 작성
- Day 11: StrokeEngine, PressureSensitivityHandler 설계
- Day 12: HandwritingRenderer, PenToolManager 설계
- Day 13: DrawingElement 및 .docx 매핑 설계

##### Day 14-15: 손글씨 모듈 구현 시작
- Day 14: StrokeEngine 구현, 터치 이벤트 처리
- Day 15: HandwritingRenderer 구현, Path 생성

**체크포인트 (Day 15 EOD)**:
- [ ] 화면에 손글씨 그리기 가능 (저장 없음)
- [ ] 필압 감지 동작 확인

---

#### Week 4 (Day 16-20)

##### Day 16-17: 렌더링 모듈 확장
- Day 16: LayerManager 구현
- Day 17: CompositeRenderer 구현, 레이어 합성 테스트

##### Day 18-19: Phase 1 리팩토링
- Day 18: Paragraph 모델 확장, DocumentSerializer 수정
- Day 19: PositionCalculator 확장, UI 탭 추가

##### Day 20: 통합 및 v0.1 릴리스

**릴리스 체크리스트**:
- [ ] 텍스트 입력 및 편집 정상
- [ ] 손글씨 입력 정상
- [ ] 텍스트+손글씨 혼합 문서 저장/로드 정상
- [ ] 펜 도구 UI 동작
- [ ] 주요 버그 없음

**Phase 2 마일스톤 (M2) 체크**:
- [ ] Docunote 핵심 가치 구현 완료
- [ ] 사용자에게 배포 가능한 v0.1
- [ ] 데모 영상 촬영
- [ ] 사용자 피드백 수집 계획 수립

---

### 4.5 통합 전략

#### 4.5.1 통합 시나리오

**시나리오 1: 텍스트 + 손글씨 혼합**
```
1. 사용자가 텍스트 "Important Note"를 입력한다
2. 펜 도구를 선택한다
3. 텍스트 아래에 밑줄을 손글씨로 긋는다
4. 문서를 저장한다
5. 앱을 재시작하여 문서를 불러온다
6. 텍스트와 손글씨가 모두 정상 표시된다
```

**시나리오 2: 레이어 순서**
```
1. 사용자가 텍스트를 입력한다
2. 텍스트 위에 손글씨로 낙서를 한다
3. 손글씨가 텍스트를 가린다 (손글씨 레이어가 위)
4. 레이어 순서가 올바른지 확인한다
```

#### 4.5.2 통합 테스트

**단위 테스트**:
- [ ] StrokeEngine 단위 테스트
- [ ] HandwritingRenderer 단위 테스트
- [ ] LayerManager 단위 테스트
- [ ] DocumentSerializer (DrawingElement) 테스트

**통합 테스트**:
- [ ] 텍스트 + 손글씨 렌더링 테스트
- [ ] 문서 저장/로드 테스트 (혼합 콘텐츠)
- [ ] 레이어 합성 테스트

**E2E 테스트**:
- [ ] 사용자 시나리오 1, 2 테스트
- [ ] 성능 테스트 (60Hz 목표)

---

## 5. Phase 3: 콘텐츠 확장 (2-3주)

### 5.1 Phase 3 목표

**목표**: 전체 기능 v1.0 완성

**완료 조건**:
- [ ] 도형 삽입 및 편집 가능
- [ ] 이미지 삽입 및 변형 가능
- [ ] LaTeX 수식 입력 및 렌더링 가능
- [ ] 모든 콘텐츠 타입 혼합 문서 작성 가능
- [ ] .docx 완전 호환
- [ ] 120Hz 렌더링 목표 달성
- [ ] v1.0 릴리스 가능

### 5.2 추가 모듈

#### 5.2.1 도형 모듈 LLD 작성

**작업 기간**: 3일

**LLD 작성 범위**:

**핵심 클래스**:
- ShapeFactory
  - `createLine(start: Point, end: Point)`
  - `createPolygon(points: List<Point>)`
  - `createArrow(...)`
  - `createTextBox(...)`
- ShapeTransformer
  - `move(shape: Shape, delta: Point)`
  - `resize(shape: Shape, scale: Float)`
  - `rotate(shape: Shape, angle: Float)`
- ShapeRenderer
  - Canvas API로 도형 그리기

**데이터 모델**:
```kotlin
sealed class Shape {
    data class Line(...) : Shape()
    data class Polygon(...) : Shape()
    data class Arrow(...) : Shape()
    data class TextBox(...) : Shape()
}
```

**.docx 매핑**:
- Shape → `<w:drawing>` + `<a:shape>`

**난이도**: 🟢 낮음 (벡터 그래픽 기본)

---

#### 5.2.2 이미지 모듈 LLD 작성

**작업 기간**: 4일

**LLD 작성 범위**:

**핵심 클래스**:
- ImageLoader
  - Glide 또는 Coil 라이브러리 활용
  - 이미지 캐싱
- ImageTransformer
  - `resize(image: Bitmap, size: Size)`
  - `rotate(image: Bitmap, angle: Float)`
  - `crop(image: Bitmap, rect: Rect)`
- ImageRenderer
  - Canvas에 Bitmap 그리기

**데이터 모델**:
```kotlin
data class ImageElement(
    val imagePath: String, // 또는 URI
    val transform: ImageTransform,
    val bounds: Rect // EMU
) : ParagraphElement
```

**.docx 매핑**:
- ImageElement → `<w:drawing>` + `<a:blip>`
- 이미지 파일은 .docx ZIP 내부에 저장 (`/word/media/image1.png`)

**난이도**: 🟡 중간 (파일 관리, 변형 처리)

---

#### 5.2.3 수식 모듈 LLD 작성

**작업 기간**: 5일

**LLD 작성 범위**:

**핵심 클래스**:
- LaTeXParser
  - LaTeX 문법 파싱
- FormulaRenderer
  - JLaTeXMath 또는 MathJax 라이브러리 활용
  - 수식을 Bitmap으로 렌더링
- FormulaLayoutManager
  - 인라인 vs 블록 배치

**데이터 모델**:
```kotlin
data class MathElement(
    val latex: String,
    val displayMode: DisplayMode, // INLINE, BLOCK
    val renderedImage: Bitmap? = null
) : ParagraphElement

enum class DisplayMode { INLINE, BLOCK }
```

**.docx 매핑**:
- MathElement → `<m:oMath>` (Office MathML)
- LaTeX → MathML 변환 필요

**난이도**: 🔴 높음 (LaTeX 파싱, 외부 라이브러리 통합)

**리스크**:
- LaTeX → MathML 변환 복잡도
- 렌더링 라이브러리 성능
- .docx 수식 구조 호환성

**완화 방안**:
- JLaTeXMath 라이브러리 사전 평가
- MathML 변환 라이브러리 조사
- 수식을 이미지로 저장하는 대안 고려

---

### 5.3 아키텍처 완성 및 최적화

**작업 기간**: 3일

#### 5.3.1 성능 최적화

**120Hz 렌더링 목표**:
- 더블 버퍼링 구현
- 부분 렌더링 (dirty region 추적)
- 레이어 캐싱
- 프로파일링 및 병목 제거

**메모리 최적화**:
- Bitmap 메모리 관리
- 이미지 캐시 크기 제한 (LRU)
- 오프스크린 레이어 최적화

#### 5.3.2 .docx 완전 호환

**ISO/IEC 29500 준수**:
- 모든 요소의 .docx 매핑 검증
- MS Word 호환성 테스트
- 표준 준수 체크리스트

#### 5.3.3 UI/UX 완성

**고급 UI 기능**:
- 줌/패닝 구현
- 동적 썸네일 업데이트
- 애니메이션 추가
- 접근성 기능 (TalkBack 지원)

**전체 도구 모음**:
- 글꼴 및 단락 탭 (완전)
- 삽입 탭 (도형, 이미지, 수식)
- 레이아웃 탭 (페이지 설정)

---

### 5.4 주차별 상세 계획

#### Week 5 (Day 21-25)

##### Day 21-23: 도형 모듈
- Day 21: 도형 모듈 LLD 작성
- Day 22-23: ShapeFactory, ShapeRenderer 구현

##### Day 24-25: 이미지 모듈 시작
- Day 24: 이미지 모듈 LLD 작성
- Day 25: ImageLoader 구현

**체크포인트 (Day 25 EOD)**:
- [ ] 도형 삽입 가능
- [ ] 이미지 로드 가능

---

#### Week 6 (Day 26-30)

##### Day 26-27: 이미지 모듈 완성
- Day 26: ImageTransformer 구현
- Day 27: 이미지 렌더링 통합

##### Day 28-30: 수식 모듈
- Day 28: 수식 모듈 LLD 작성
- Day 29: LaTeXParser, FormulaRenderer 구현
- Day 30: 수식 렌더링 통합

**체크포인트 (Day 30 EOD)**:
- [ ] 모든 콘텐츠 타입 삽입 가능
- [ ] 혼합 문서 작성 가능

---

#### Week 7 (Day 31-35)

##### Day 31-33: 아키텍처 완성
- Day 31: 성능 최적화 (더블 버퍼링, 부분 렌더링)
- Day 32: .docx 완전 호환 검증
- Day 33: UI/UX 완성 (줌/패닝, 동적 썸네일)

##### Day 34-35: 최종 통합 및 테스트
- Day 34: E2E 테스트 전체 수행
- Day 35: 버그 수정, v1.0 릴리스 준비

**Phase 3 마일스톤 (M3) 체크**:
- [ ] 전체 기능 동작
- [ ] 120Hz 렌더링 달성
- [ ] .docx 완전 호환
- [ ] 메모리 512MB 이하
- [ ] 주요 버그 없음
- [ ] v1.0 릴리스 가능

---

## 6. 주차별 종합 로드맵

### Week-by-Week Breakdown

| 주차 | Day | 작업 내용 | 담당 | 산출물 |
|------|-----|----------|------|--------|
| **Week 1** | 1-3 | 레이아웃 + 문서 관리 모듈 LLD (병렬) | A, B | LLD 문서 2개 |
|  | 4-5 | 텍스트 편집 모듈 LLD | A 또는 B | LLD 문서 1개 |
| **Week 2** | 6-7 | 렌더링 + UI 모듈 LLD | A 또는 B | LLD 문서 2개 |
|  | 8-9 | 핵심 구현 (도메인, 렌더링, UI) | 전체 | 동작 코드 |
|  | 10 | **M1: MVP 데모** | 전체 | 데모 앱 |
| **Week 3** | 11-13 | 손글씨 모듈 LLD 작성 | A | LLD 문서 1개 |
|  | 14-15 | 손글씨 모듈 구현 시작 | A | 손글씨 코드 |
| **Week 4** | 16-17 | 렌더링 모듈 확장 (레이어) | B | 레이어 시스템 |
|  | 18-19 | Phase 1 리팩토링 | 전체 | 리팩토링 코드 |
|  | 20 | **M2: v0.1 릴리스** | 전체 | v0.1 앱 |
| **Week 5** | 21-23 | 도형 모듈 LLD + 구현 | A | 도형 기능 |
|  | 24-25 | 이미지 모듈 LLD + 시작 | B | 이미지 로드 |
| **Week 6** | 26-27 | 이미지 모듈 완성 | B | 이미지 기능 |
|  | 28-30 | 수식 모듈 LLD + 구현 | A 또는 C | 수식 기능 |
| **Week 7** | 31-33 | 아키텍처 완성 및 최적화 | 전체 | 최적화 코드 |
|  | 34-35 | **M3: v1.0 릴리스** | 전체 | v1.0 앱 |

### 일별 작업 항목 상세

#### Phase 1 상세 일정

**Day 1 (2025-10-08, 월요일)**
- **오전**:
  - 킥오프 미팅: Phase 1 목표 및 작업 분담
  - 개발 환경 설정 확인
- **오후**:
  - 그룹 A: PositionCalculator 클래스 다이어그램 작성
  - 그룹 B: Document 도메인 모델 클래스 다이어그램 작성
- **완료 기준**: 클래스 다이어그램 초안

**Day 2 (2025-10-09, 화요일)**
- **오전**:
  - 그룹 A: CoordinateSystem 및 EMU 변환 알고리즘 설계
  - 그룹 B: DocumentRepository, FileManager 인터페이스 설계
- **오후**:
  - 그룹 A: PositionCalculator 메서드 알고리즘 문서화
  - 그룹 B: Paragraph, Run 모델 상세 설계
- **완료 기준**: 메서드 시그니처 및 알고리즘 문서화

**Day 3 (2025-10-10, 수요일)**
- **오전**:
  - 그룹 A: 단위 테스트 케이스 정의
  - 그룹 B: DocumentSerializer 간소화 버전 설계
- **오후**:
  - 코드 리뷰 (그룹 A, B 교차 리뷰)
  - LLD 문서 최종 수정
- **완료 기준**: 레이아웃 + 문서 관리 모듈 LLD 완성

**Day 4 (2025-10-11, 목요일)**
- **오전**:
  - TextEditorEngine 클래스 설계
  - TextFormatManager 설계
- **오후**:
  - insertText, deleteText, applyFormat 알고리즘 문서화
  - 커서 관리 로직 설계
- **완료 기준**: TextEditorEngine LLD 초안

**Day 5 (2025-10-12, 금요일)**
- **오전**:
  - TextRenderer 설계 (Canvas API 활용)
  - Run 단위 렌더링 알고리즘
- **오후**:
  - 텍스트 편집 모듈 LLD 리뷰
  - Phase 1 전체 모듈 인터페이스 검증
- **완료 기준**: 텍스트 편집 모듈 LLD 완성, Phase 1 LLD 통합 검토

**Day 6 (2025-10-15, 월요일)**
- **오전**:
  - RenderingEngine 간소화 버전 설계
  - ViewportManager 기본 설계
- **오후**:
  - 렌더링 파이프라인 플로우 문서화
  - 렌더링 모듈 LLD 작성
- **완료 기준**: 렌더링 모듈 LLD 완성

**Day 7 (2025-10-16, 화요일)**
- **오전**:
  - MainEditorView 설계 (Canvas 기반)
  - EditorViewModel 설계
- **오후**:
  - ToolbarManager 설계 (글꼴 탭)
  - PageThumbnailView 설계 (정적)
- **완료 기준**: UI 모듈 LLD 완성

**Day 8 (2025-10-17, 수요일)**
- **오전**:
  - Document, Section, Paragraph, Run 도메인 모델 구현
  - 단위 테스트 작성
- **오후**:
  - TextRenderer 구현 시작
  - Canvas에 텍스트 그리기 기본 테스트
- **완료 기준**: 도메인 모델 구현 완료, 텍스트 렌더링 가능

**Day 9 (2025-10-18, 목요일)**
- **오전**:
  - Activity, Fragment 기본 구조 구현
  - ViewModel 연결
- **오후**:
  - TextEditorEngine 기본 구현
  - 키보드 입력 → 텍스트 렌더링 플로우 테스트
- **완료 기준**: 키보드 입력 시 화면에 텍스트 표시

**Day 10 (2025-10-19, 금요일)**
- **오전**:
  - ToolbarManager UI 구현 (폰트 선택)
  - TextFormatManager 연결
- **오후**:
  - **M1 데모 준비 및 시연**
  - 데모 영상 촬영
  - Phase 1 회고 미팅
- **완료 기준**: MVP 데모 성공, M1 달성

---

#### Phase 2 상세 일정 (생략, 위와 유사한 형식)

---

#### Phase 3 상세 일정 (생략, 위와 유사한 형식)

---

## 7. 마일스톤 및 체크포인트

### 7.1 Milestone 정의

#### M1: MVP 데모 (Week 2, Day 10)

**날짜**: 2025-10-19 (금요일)

**목표**: 텍스트 편집 가능한 최소 기능 프로토타입

**완료 조건**:
- [ ] 텍스트 입력 및 편집 가능
- [ ] 기본 서식(폰트, 크기, 스타일) 적용 가능
- [ ] 문서 저장 및 불러오기 가능
- [ ] 기본 UI 동작
- [ ] 크래시 없이 데모 시연 가능

**산출물**:
- 동작하는 MVP 앱 (APK)
- 데모 영상 (2-3분)
- Phase 1 회고 문서

**성공 기준**:
- 데모 시연 중 크래시 없음
- 텍스트 렌더링 정상
- 파일 저장/로드 정상
- 팀원 전원이 "최소 기능 동작" 확인

**실패 시 대응**:
- 주요 버그 1일 추가 수정
- Phase 2 시작 1일 지연

---

#### M2: 텍스트+손글씨 v0.1 (Week 4, Day 20)

**날짜**: 2025-11-01 (금요일)

**목표**: Docunote 핵심 가치 구현 (텍스트 + 손글씨)

**완료 조건**:
- [ ] M1 기능 모두 동작
- [ ] 벡터 기반 손글씨 입력 가능
- [ ] 필압 감지 동작
- [ ] 텍스트+손글씨 혼합 문서 저장/로드 가능
- [ ] 레이어 렌더링 정상
- [ ] 펜 도구 UI 동작

**산출물**:
- v0.1 릴리스 앱 (APK)
- 사용자 가이드 (기본)
- Phase 2 회고 문서

**성공 기준**:
- 60Hz 렌더링 목표 달성
- 손글씨 입력 지연 < 50ms
- 혼합 문서 저장/로드 성공률 100%
- 사용자 피드백 수집 가능

**실패 시 대응**:
- 주요 버그 2일 추가 수정
- Phase 3 시작 2일 지연
- 성능 목표 미달성 시 Phase 3에서 최적화

---

#### M3: 전체 기능 v1.0 (Week 7, Day 35)

**날짜**: 2025-11-21 (금요일)

**목표**: 전체 기능 완성, 프로토타입 완료

**완료 조건**:
- [ ] M2 기능 모두 동작
- [ ] 도형, 이미지, 수식 삽입 가능
- [ ] 모든 콘텐츠 타입 혼합 문서 작성 가능
- [ ] .docx 완전 호환 (MS Word 호환성)
- [ ] 120Hz 렌더링 목표 달성
- [ ] 메모리 사용량 512MB 이하
- [ ] 주요 버그 없음

**산출물**:
- v1.0 릴리스 앱 (APK)
- 전체 사용자 가이드
- 기술 문서 (LLD 전체)
- Phase 3 회고 문서
- 프로젝트 최종 보고서

**성공 기준**:
- 모든 v0.x 기능 구현 완료
- 성능 목표 달성 (120Hz, 512MB)
- .docx 호환성 검증 (MS Word)
- 사용자 피드백 긍정적 (만족도 > 70%)

**실패 시 대응**:
- 주요 버그 1주 추가 수정
- v1.1 패치 계획 수립
- Phase 4 (폴리싱) 고려

---

### 7.2 체크포인트 상세

#### 체크포인트 1 (Day 5 EOD)
- **날짜**: 2025-10-12 (금요일) 18:00
- **목적**: Phase 1 LLD 완성도 확인
- **체크 항목**:
  - [ ] 레이아웃 모듈 LLD 완성
  - [ ] 문서 관리 모듈 LLD 완성
  - [ ] 텍스트 편집 모듈 LLD 완성
  - [ ] 모듈 간 인터페이스 일관성 확인
  - [ ] 데이터 흐름 다이어그램 검증
- **대응**: LLD 미완성 시 주말 작업 또는 Day 6 일정 조정

#### 체크포인트 2 (Day 9 EOD)
- **날짜**: 2025-10-18 (목요일) 18:00
- **목적**: MVP 구현 진행 상황 확인
- **체크 항목**:
  - [ ] 도메인 모델 구현 완료
  - [ ] 텍스트 렌더링 동작
  - [ ] 키보드 입력 → 화면 표시 플로우 동작
- **대응**: 주요 이슈 발견 시 Day 10 일정 조정

#### 체크포인트 3 (Day 15 EOD)
- **날짜**: 2025-10-26 (금요일) 18:00
- **목적**: 손글씨 모듈 기본 동작 확인
- **체크 항목**:
  - [ ] 화면에 손글씨 그리기 가능
  - [ ] 필압 감지 동작
  - [ ] StrokeEngine 기본 구현 완료
- **대응**: 기술적 난이도 높을 시 1-2일 추가

#### 체크포인트 4 (Day 25 EOD)
- **날짜**: 2025-11-07 (금요일) 18:00
- **목적**: Phase 3 콘텐츠 모듈 진행 확인
- **체크 항목**:
  - [ ] 도형 삽입 가능
  - [ ] 이미지 로드 가능
- **대응**: 진행 지연 시 수식 모듈 일정 조정

#### 체크포인트 5 (Day 30 EOD)
- **날짜**: 2025-11-14 (금요일) 18:00
- **목적**: 전체 콘텐츠 타입 동작 확인
- **체크 항목**:
  - [ ] 모든 콘텐츠 타입 삽입 가능
  - [ ] 혼합 문서 작성 가능
- **대응**: 버그 수정 우선순위 조정

---

## 8. 리스크 관리

### 8.1 Phase별 주요 리스크

#### Phase 1 리스크

| 리스크 | 확률 | 영향도 | 리스크 레벨 | 완화 방안 |
|--------|------|--------|------------|----------|
| **LLD 작성 지연** | 중 | 중 | 🟡 중간 | 병렬 작업, 템플릿 활용 |
| **도메인 모델 설계 변경** | 중 | 높음 | 🟡 중간 | HLD 기반 설계, 초기 검증 |
| **.docx 구조 이해 부족** | 중 | 중 | 🟡 중간 | ISO/IEC 29500 문서 참조, 샘플 분석 |
| **Android Canvas API 생소** | 낮음 | 중 | 🟢 낮음 | 튜토리얼 학습, 샘플 코드 |
| **일정 지연 (2주 초과)** | 중 | 높음 | 🟡 중간 | 간소화 전략, 주말 작업 고려 |

#### Phase 2 리스크

| 리스크 | 확률 | 영향도 | 리스크 레벨 | 완화 방안 |
|--------|------|--------|------------|----------|
| **필압 감지 하드웨어 호환성** | 높음 | 중 | 🟡 중간 | 필압 미지원 시 고정 두께 |
| **벡터 경로 생성 복잡도** | 높음 | 높음 | 🔴 높음 | Android Path API 학습, Bezier curve 라이브러리 |
| **레이어 시스템 리팩토링** | 높음 | 높음 | 🔴 높음 | 인터페이스 기반 설계, 점진적 리팩토링 |
| **렌더링 성능 (60Hz 미달)** | 중 | 높음 | 🟡 중간 | 프로파일링, 최적화, Phase 3로 연기 |
| **DrawingElement .docx 매핑** | 중 | 중 | 🟡 중간 | .docx 샘플 분석, 커스텀 XML 속성 |

#### Phase 3 리스크

| 리스크 | 확률 | 영향도 | 리스크 레벨 | 완화 방안 |
|--------|------|--------|------------|----------|
| **LaTeX 파싱 복잡도** | 높음 | 높음 | 🔴 높음 | JLaTeXMath 라이브러리, MathML 변환 |
| **수식 렌더링 성능** | 중 | 중 | 🟡 중간 | Bitmap 캐싱, 비동기 렌더링 |
| **120Hz 성능 목표 미달** | 중 | 높음 | 🟡 중간 | 더블 버퍼링, 부분 렌더링, 프로파일링 |
| **메모리 512MB 초과** | 중 | 중 | 🟡 중간 | 이미지 압축, LRU 캐시, 레이어 최적화 |
| **.docx 완전 호환 실패** | 중 | 높음 | 🟡 중간 | MS Word 테스트, 표준 문서 참조 |
| **일정 초과 (7주+)** | 중 | 중 | 🟡 중간 | 우선순위 조정, 기능 축소 고려 |

---

### 8.2 재작업 가능성 및 대응

#### 8.2.1 높은 재작업 리스크 영역 (🔴)

**RenderingEngine (Phase 1 → Phase 2)**

**리스크 상황**:
- Phase 1: 단일 레이어 텍스트 렌더링
- Phase 2: 다중 레이어 시스템 도입 필요
- 기존 코드 대부분 재작성 가능성

**완화 전략**:
```kotlin
// Phase 1: 확장 가능한 구조로 설계
interface Renderer {
    fun render(canvas: Canvas, element: Any)
}

class TextRenderer : Renderer { /* ... */ }

class RenderingEngine(
    private val renderers: List<Renderer> // Phase 2에서 확장
) {
    fun render(canvas: Canvas, document: Document) {
        renderers.forEach { it.render(canvas, document) }
    }
}
```

**대응 계획**:
- Phase 1: 인터페이스 기반 설계로 확장성 확보
- Phase 2: CompositeRenderer 추가, 기존 TextRenderer 재사용
- 예상 재작업 시간: 1-2일

---

**Paragraph 모델 (Phase 1 → Phase 2)**

**리스크 상황**:
- Phase 1: `runs: List<Run>`
- Phase 2: `elements: List<ParagraphElement>` (Run + DrawingElement)
- 모델 구조 변경으로 인한 전체 코드 수정

**완화 전략**:
```kotlin
// Phase 1: sealed interface로 확장 준비
sealed interface ParagraphElement

data class Run(...) : ParagraphElement

// Phase 2에서 추가 예정 (주석으로 명시)
// data class DrawingElement(...) : ParagraphElement

data class Paragraph(
    val elements: List<ParagraphElement> // Phase 1에는 Run만 포함
)
```

**대응 계획**:
- Phase 1: sealed interface 사용으로 확장 구조 마련
- Phase 2: DrawingElement 추가, when 표현식으로 타입 처리
- 예상 재작업 시간: 1일

---

#### 8.2.2 중간 재작업 리스크 영역 (🟡)

**PositionCalculator (Phase 1 → Phase 2-3)**
- Phase 1: 기본 좌표 변환
- Phase 2-3: 복잡한 요소 hit test 추가
- 예상 재작업: 1일

**UI 구조 (Phase 1 → Phase 2-3)**
- Phase 1: 글꼴 탭만
- Phase 2-3: 삽입 탭, 레이아웃 탭 추가
- 예상 재작업: 0.5일 (TabNavigator 활용)

---

#### 8.2.3 재작업 최소화 원칙

1. **인터페이스 우선 설계**: 구현체는 변경되어도 인터페이스는 안정적으로
2. **확장 포인트 명시**: 주석으로 Phase 2-3 확장 계획 명시
3. **테스트 주도 개발**: 인터페이스 테스트 작성, 구현체 변경 시에도 테스트 통과
4. **의존성 역전**: 상위 모듈은 하위 모듈 인터페이스에만 의존
5. **점진적 리팩토링**: 한 번에 많은 것을 바꾸지 않고 단계별로

---

### 8.3 간소화로 인한 리스크

#### 8.3.1 기술 부채 리스크

**Phase 1 간소화로 인한 기술 부채**:

| 항목 | 간소화 내용 | 기술 부채 | 리스크 레벨 |
|------|------------|----------|------------|
| **.docx 구조** | 텍스트만 지원 | Phase 3에서 완전 구조 재작성 필요 | 🟡 중간 |
| **렌더링 파이프라인** | 단일 레이어 | Phase 2에서 레이어 시스템 도입 시 리팩토링 | 🔴 높음 |
| **PositionCalculator** | 기본 변환만 | Phase 2-3에서 복잡한 로직 추가 | 🟢 낮음 |
| **UI 구조** | 글꼴 탭만 | Phase 2-3에서 탭 추가 용이 | 🟢 낮음 |
| **성능 최적화** | 최소 최적화 | Phase 3에서 120Hz 목표 달성 위해 대규모 최적화 | 🟡 중간 |

**기술 부채 관리 전략**:
- Phase 1 완료 후 기술 부채 목록 작성
- Phase 2, 3 시작 전 기술 부채 리팩토링 일정 포함
- 각 Phase 종료 시 기술 부채 평가 및 우선순위 조정

---

#### 8.3.2 품질 리스크

**MVP 접근으로 인한 품질 저하 리스크**:

| 리스크 | 완화 방안 |
|--------|----------|
| **테스트 커버리지 부족** | 각 Phase 종료 시 단위 테스트 필수 작성 (목표: 70%+) |
| **코드 품질 저하** | 코드 리뷰 필수, 정기적 리팩토링 일정 확보 |
| **문서화 부족** | LLD 문서를 코드와 동기화, 주요 결정 사항 문서화 |
| **성능 문제 누적** | Phase 3에서 프로파일링 필수, 병목 지점 조기 발견 |

**품질 게이트**:
- Phase별 코드 리뷰 필수
- 주요 버그 없이 마일스톤 통과 필수
- 성능 목표 미달 시 다음 Phase 연기 고려

---

## 9. 품질 관리

### 9.1 테스트 전략

#### 9.1.1 MVP에서의 테스트 범위

**Phase 1: MVP 테스트**

**단위 테스트 (필수)**:
- PositionCalculator 좌표 변환 테스트
- Document 도메인 모델 테스트
- TextEditorEngine 입력/편집 로직 테스트
- DocumentSerializer 직렬화/역직렬화 테스트

**통합 테스트 (필수)**:
- ViewModel ↔ Domain ↔ Data 레이어 플로우 테스트
- 텍스트 입력 → 렌더링 E2E 테스트
- 문서 저장 → 로드 E2E 테스트

**UI 테스트 (선택)**:
- Espresso 기본 UI 인터랙션 테스트
- (시간 허용 시)

**목표 커버리지**: 70% (단위 테스트 기준)

---

**Phase 2: 핵심 기능 테스트**

**추가 단위 테스트**:
- StrokeEngine 스트로크 생성 테스트
- PressureSensitivityHandler 필압 변환 테스트
- HandwritingRenderer Path 생성 테스트
- LayerManager 레이어 순서 테스트

**추가 통합 테스트**:
- 텍스트 + 손글씨 혼합 렌더링 테스트
- DrawingElement 직렬화/역직렬화 테스트

**성능 테스트 (필수)**:
- 손글씨 입력 지연 측정 (목표: < 50ms)
- 렌더링 프레임레이트 측정 (목표: 60Hz)

**목표 커버리지**: 75%

---

**Phase 3: 전체 기능 테스트**

**추가 단위 테스트**:
- ShapeFactory, ImageTransformer 테스트
- LaTeXParser, FormulaRenderer 테스트

**E2E 테스트 (필수)**:
- 전체 콘텐츠 타입 혼합 문서 작성 시나리오
- MS Word 호환성 테스트 (.docx 열기/저장)

**성능 테스트 (필수)**:
- 120Hz 렌더링 목표 검증
- 메모리 사용량 측정 (목표: < 512MB)
- 긴 문서 (100+ 페이지) 성능 테스트

**목표 커버리지**: 80%

---

#### 9.1.2 테스트 자동화

**CI/CD 파이프라인** (선택, 시간 허용 시):
- GitHub Actions 또는 GitLab CI
- 커밋 시 자동 단위 테스트 실행
- PR 시 통합 테스트 실행

**수동 테스트**:
- 각 Phase 완료 시 팀원 전체 수동 테스트
- 버그 발견 시 즉시 수정

---

### 9.2 코드 리뷰 프로세스

#### 9.2.1 리뷰 시점

| 시점 | 리뷰 대상 | 리뷰어 |
|------|----------|--------|
| **LLD 작성 완료 시** | LLD 문서 | 팀원 교차 리뷰 |
| **주요 클래스 구현 후** | 도메인 모델, Engine 클래스 | 시니어 또는 교차 리뷰 |
| **Phase 완료 시** | 전체 코드 | 전체 팀원 |
| **마일스톤 전** | 통합 코드 | 전체 팀원 |

#### 9.2.2 리뷰 체크리스트

**코드 품질**:
- [ ] 네이밍 컨벤션 준수 (Kotlin 표준)
- [ ] SOLID 원칙 준수
- [ ] 중복 코드 없음 (DRY)
- [ ] 복잡도 관리 (함수당 < 50줄)

**아키텍처**:
- [ ] Clean Architecture 레이어 분리 준수
- [ ] 모듈 간 인터페이스 명확
- [ ] 의존성 방향 올바름 (상위 → 하위)

**테스트**:
- [ ] 단위 테스트 작성 완료
- [ ] 테스트 커버리지 목표 달성

**문서화**:
- [ ] KDoc 주석 작성 (public API)
- [ ] 복잡한 알고리즘 주석 설명

---

### 9.3 기술 부채 관리 전략

#### 9.3.1 기술 부채 추적

**기술 부채 목록 작성** (각 Phase 완료 시):

| Phase | 기술 부채 항목 | 심각도 | 예상 해결 시점 | 해결 예상 시간 |
|-------|---------------|--------|---------------|---------------|
| 1 | RenderingEngine 단일 레이어 | 🔴 높음 | Phase 2 | 2일 |
| 1 | .docx 간소화 구조 | 🟡 중간 | Phase 3 | 3일 |
| 2 | 성능 최적화 부족 (60Hz) | 🟡 중간 | Phase 3 | 2일 |
| 2 | 에러 처리 미비 | 🟢 낮음 | Phase 3 | 1일 |

**기술 부채 관리 원칙**:
- 🔴 높음: 다음 Phase 시작 전 필수 해결
- 🟡 중간: 다음 Phase 중 해결 일정 확보
- 🟢 낮음: Phase 3 또는 v1.1에서 해결

---

#### 9.3.2 리팩토링 일정

**Phase 2 시작 전 리팩토링** (1일):
- RenderingEngine 레이어 시스템 도입 준비
- Paragraph 모델 확장 준비

**Phase 3 시작 전 리팩토링** (1일):
- 성능 최적화 기반 작업
- .docx 구조 확장 준비

**Phase 3 완료 후 리팩토링** (2일):
- 전체 코드 품질 개선
- 주요 기술 부채 해결

---

## 10. 성공 기준

### 10.1 Phase별 완료 조건

#### Phase 1 (MVP) 완료 조건

**기능 요구사항**:
- [ ] 텍스트 입력 및 편집 가능
- [ ] 커서 이동, 텍스트 선택 동작
- [ ] 폰트 종류, 크기, 스타일(굵게/기울임/밑줄) 변경 가능
- [ ] 문서 로컬 저장 및 불러오기 가능
- [ ] Section → Paragraph → Run 구조 정상 동작
- [ ] 기본 UI 동작 (편집 영역 + 글꼴 탭)

**기술 요구사항**:
- [ ] Clean Architecture 레이어 분리 준수
- [ ] Document 도메인 모델 .docx 구조 기반
- [ ] 단위 테스트 커버리지 70% 이상
- [ ] 크래시 없이 데모 시연 가능

**비기능 요구사항**:
- [ ] 텍스트 렌더링 지연 < 100ms
- [ ] 앱 시작 시간 < 3초

---

#### Phase 2 (핵심 기능) 완료 조건

**기능 요구사항**:
- [ ] Phase 1 기능 모두 정상 동작
- [ ] 벡터 기반 손글씨 입력 가능
- [ ] 필압 감지 동작 (지원 디바이스)
- [ ] 텍스트+손글씨 혼합 문서 저장/로드 가능
- [ ] 텍스트 레이어 위에 손글씨 레이어 렌더링
- [ ] 펜 도구 UI 동작 (펜 종류, 색상 선택)

**기술 요구사항**:
- [ ] LayerManager 레이어 시스템 구현
- [ ] DrawingElement .docx 구조 매핑 완료
- [ ] 단위 테스트 커버리지 75% 이상

**비기능 요구사항**:
- [ ] 손글씨 입력 지연 < 50ms
- [ ] 렌더링 프레임레이트 60Hz 이상
- [ ] 메모리 사용량 < 1GB

---

#### Phase 3 (전체 기능) 완료 조건

**기능 요구사항**:
- [ ] Phase 2 기능 모두 정상 동작
- [ ] 도형 삽입 및 편집 가능
- [ ] 이미지 삽입 및 변형 가능
- [ ] LaTeX 수식 입력 및 렌더링 가능
- [ ] 모든 콘텐츠 타입 혼합 문서 작성 가능
- [ ] MS Word에서 .docx 파일 정상 열림

**기술 요구사항**:
- [ ] .docx 완전 호환 (ISO/IEC 29500 준수)
- [ ] 단위 테스트 커버리지 80% 이상
- [ ] E2E 테스트 100% 통과

**비기능 요구사항**:
- [ ] 렌더링 프레임레이트 120Hz 달성
- [ ] 메모리 사용량 < 512MB
- [ ] 긴 문서 (100+ 페이지) 렌더링 < 5초

---

### 10.2 기술적 성공 기준

#### 10.2.1 아키텍처 품질

**Clean Architecture 준수**:
- [ ] 4계층 (Presentation, Application, Domain, Data) 명확히 분리
- [ ] Domain 레이어에 Android 의존성 없음
- [ ] 의존성 방향 올바름 (상위 → 하위)
- [ ] 인터페이스 기반 의존성 주입 (Hilt 또는 수동)

**모듈 독립성**:
- [ ] 각 모듈이 독립적으로 테스트 가능
- [ ] 모듈 간 인터페이스로만 통신
- [ ] 순환 의존성 없음

---

#### 10.2.2 성능 목표

| 지표 | MVP (Phase 1) | v0.1 (Phase 2) | v1.0 (Phase 3) |
|------|--------------|---------------|---------------|
| **렌더링 FPS** | 30Hz+ | 60Hz+ | 120Hz |
| **입력 지연** | 100ms | 50ms | 16ms (1 frame @ 60Hz) |
| **메모리 사용** | < 2GB | < 1GB | < 512MB |
| **앱 시작 시간** | < 5초 | < 3초 | < 2초 |
| **문서 로드 시간** | < 3초 | < 2초 | < 1초 |

---

#### 10.2.3 .docx 호환성

**Phase 1 (MVP)**:
- [ ] 기본 .docx 구조 생성 가능
- [ ] MS Word에서 열리지만 일부 요소 미지원

**Phase 2 (v0.1)**:
- [ ] 텍스트 + 손글씨 포함된 .docx 저장
- [ ] MS Word에서 DrawingElement 표시 (벡터 경로)

**Phase 3 (v1.0)**:
- [ ] 모든 콘텐츠 타입 포함된 .docx 완전 호환
- [ ] MS Word ↔ Docunote 상호 변환 가능 (손실 없음)
- [ ] ISO/IEC 29500 표준 검증 통과

---

### 10.3 사용자 피드백 수집 계획

#### 10.3.1 피드백 수집 시점

| 시점 | 목적 | 방법 |
|------|------|------|
| **M1 (MVP)** | 기본 아키텍처 검증 | 내부 팀 테스트, 데모 |
| **M2 (v0.1)** | 핵심 가치 검증 | 알파 테스터 5-10명 |
| **M3 (v1.0)** | 전체 기능 만족도 | 베타 테스터 20-50명 |

#### 10.3.2 피드백 항목

**M1 (MVP) 피드백**:
- 텍스트 입력 및 편집이 부드러운가?
- UI가 직관적인가?
- 주요 버그 발견 여부

**M2 (v0.1) 피드백**:
- 텍스트와 손글씨를 함께 사용하는 것이 유용한가?
- 손글씨 입력이 자연스러운가?
- 펜 도구가 충분한가?

**M3 (v1.0) 피드백**:
- 전체 기능이 만족스러운가?
- 성능이 충분한가?
- MS Word 호환성이 중요한가?
- 추가로 원하는 기능은?

#### 10.3.3 피드백 반영

**즉시 수정 (Hotfix)**:
- 크래시 유발 버그
- 주요 기능 동작 불가

**다음 Phase 반영**:
- UI/UX 개선 요청
- 성능 이슈

**v1.1 이후 반영**:
- 새로운 기능 요청
- 고급 기능 요청

---

## 11. 다음 단계

### 11.1 Phase 1 즉시 착수 항목

#### 11.1.1 Day 1 (2025-10-08, 월요일) 체크리스트

**오전 (09:00 - 12:00)**:

✅ **킥오프 미팅** (09:00 - 10:00)
- [ ] 팀원 소개 및 역할 분담
- [ ] MVP 로드맵 전체 리뷰
- [ ] Phase 1 목표 및 완료 조건 확인
- [ ] 작업 분담: 그룹 A (레이아웃), 그룹 B (문서 관리)
- [ ] 커뮤니케이션 채널 설정 (Slack/Discord)
- [ ] 일일 스탠드업 시간 확정 (매일 09:00)

✅ **개발 환경 설정 확인** (10:00 - 11:00)
- [ ] Android Studio 최신 버전 설치
- [ ] SDK 설정 (Min: API 31, Target: API 36)
- [ ] 프로젝트 Git 저장소 클론
- [ ] Gradle 빌드 정상 확인
- [ ] 에뮬레이터 또는 실제 디바이스 연결 확인

✅ **LLD 템플릿 및 도구 준비** (11:00 - 12:00)
- [ ] LLD 문서 템플릿 복사 (기존 텍스트 편집 LLD 참조)
- [ ] Mermaid 다이어그램 도구 설정
- [ ] 참고 문서 확인 (HLD 0.11, ISO/IEC 29500 샘플)

**오후 (13:00 - 18:00)**:

✅ **그룹 A: 레이아웃 모듈 LLD 작성 시작** (13:00 - 18:00)
- [ ] PositionCalculator 클래스 다이어그램 초안
  - 메서드: screenToDocument(), documentToScreen(), hitTest()
  - 속성: zoomLevel (고정 1.0), viewportOffset
- [ ] CoordinateSystem 설계
  - EMU 단위 정의 (1 inch = 914,400 EMU)
  - 픽셀 ↔ EMU 변환 함수
- [ ] 클래스 다이어그램 작성 (Mermaid)

✅ **그룹 B: 문서 관리 모듈 LLD 작성 시작** (13:00 - 18:00)
- [ ] Document 도메인 모델 클래스 다이어그램
  - Document → sections: List<Section>
  - Section → paragraphs: List<Paragraph>, pageSettings: PageSettings
  - Paragraph → elements: List<ParagraphElement>
  - Run: text, textFormat
- [ ] sealed interface ParagraphElement 설계
- [ ] 클래스 다이어그램 작성 (Mermaid)

**EOD (18:00)**:
- [ ] 일일 회고 (15분): 진행 상황 공유, 이슈 논의
- [ ] 내일 계획 확인

---

#### 11.1.2 준비 작업 (킥오프 전)

**프로젝트 관리자/리드**:
- [ ] Git 저장소 생성 및 초기 구조 설정
  - /Docs/LLD/ 디렉토리 생성
  - LLD 템플릿 준비
  - README.md 작성 (프로젝트 개요, 빌드 방법)
- [ ] 팀원 역할 분담 확정
- [ ] 커뮤니케이션 채널 설정 (Slack, Discord 등)
- [ ] 프로젝트 일정 공유 (캘린더 초대)

**개발 환경 준비**:
- [ ] Android Studio 최신 버전 설치 안내
- [ ] 빌드 스크립트 준비 (build.gradle.kts)
  - Kotlin DSL
  - Hilt 또는 Koin (DI)
  - JUnit, Mockito (테스트)
- [ ] 초기 프로젝트 구조 생성
  - app/ (Android 앱 모듈)
  - domain/ (도메인 레이어, 선택적)
  - data/ (데이터 레이어, 선택적)

**참고 자료 준비**:
- [ ] HLD 0.11 문서 공유
- [ ] ISO/IEC 29500 표준 문서 링크
- [ ] Android Canvas API 튜토리얼
- [ ] .docx 샘플 파일 (텍스트만 포함)

---

### 11.2 개발 환경 설정

#### 11.2.1 필수 도구

| 도구 | 버전 | 용도 |
|------|------|------|
| **Android Studio** | Hedgehog (2023.1.1) 이상 | 주 개발 IDE |
| **Kotlin** | 1.9.0+ | 주 언어 |
| **Gradle** | 8.0+ | 빌드 시스템 |
| **JDK** | 17 | Java 개발 키트 |
| **Git** | 2.30+ | 버전 관리 |

#### 11.2.2 프로젝트 초기 설정

**build.gradle.kts (프로젝트 레벨)**:
```kotlin
plugins {
    id("com.android.application") version "8.1.0" apply false
    id("org.jetbrains.kotlin.android") version "1.9.0" apply false
    id("com.google.dagger.hilt.android") version "2.48" apply false
}
```

**build.gradle.kts (앱 모듈)**:
```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("kotlin-kapt")
    id("dagger.hilt.android.plugin")
}

android {
    namespace = "com.example.docunote"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.docunote"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-alpha"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true // Jetpack Compose (선택적)
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.1"
    }
}

dependencies {
    // Core
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")

    // Lifecycle
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.6.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.6.2")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // Hilt (DI)
    implementation("com.google.dagger:hilt-android:2.48")
    kapt("com.google.dagger:hilt-compiler:2.48")

    // Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.5.0")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
}
```

#### 11.2.3 초기 프로젝트 구조

```
docunote/
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/example/docunote/
│   │   │   │   ├── presentation/      # UI, ViewModel
│   │   │   │   ├── domain/            # Domain Models, Use Cases
│   │   │   │   ├── data/              # Repository, Data Source
│   │   │   │   └── MainActivity.kt
│   │   │   ├── res/
│   │   │   └── AndroidManifest.xml
│   │   └── test/                      # 단위 테스트
│   └── build.gradle.kts
├── Docs/
│   ├── HLD/
│   └── LLD/
│       ├── 레이아웃 모듈/
│       ├── 문서 관리 모듈/
│       └── MVP-로드맵-v0.1.md (본 문서)
├── build.gradle.kts
└── settings.gradle.kts
```

---

### 11.3 학습 자료 및 참고 문서

#### 11.3.1 필수 학습 자료

**Android 기본**:
- Android Canvas API: https://developer.android.com/reference/android/graphics/Canvas
- Custom View 만들기: https://developer.android.com/develop/ui/views/layout/custom-views/custom-drawing
- Touch 이벤트 처리: https://developer.android.com/develop/ui/views/touch-and-input/gestures

**.docx 구조**:
- ISO/IEC 29500 표준: http://www.ecma-international.org/publications/standards/Ecma-376.htm
- Office Open XML 개요: https://docs.microsoft.com/en-us/office/open-xml/
- .docx 구조 분석 도구: 7-Zip으로 .docx 파일 열기

**Kotlin & Architecture**:
- Clean Architecture: https://blog.cleancoder.com/uncle-bob/2012/08/13/the-clean-architecture.html
- MVVM 패턴: https://developer.android.com/topic/architecture
- Kotlin Coroutines: https://kotlinlang.org/docs/coroutines-guide.html

#### 11.3.2 참고 프로젝트

**유사 프로젝트**:
- Notability (iOS): 텍스트 + 손글씨 하이브리드
- OneNote (Android): 혼합 콘텐츠 노트
- Squid (Android): 벡터 기반 손글씨

**오픈소스 라이브러리**:
- JLaTeXMath: LaTeX 렌더링 (Phase 3)
- Apache POI: .docx 파싱 (참고용, Phase 1에서는 직접 구현)

---

## 12. 부록

### 12.1 용어 정의

| 용어 | 정의 |
|------|------|
| **MVP** | Minimum Viable Product, 최소 기능 제품 |
| **EMU** | English Metric Unit, .docx 표준 좌표 단위 (1 inch = 914,400 EMU) |
| **HLD** | High-Level Design, 시스템 아키텍처 설계 |
| **LLD** | Low-Level Design, 모듈별 상세 설계 |
| **Phase** | 개발 단계 (Phase 1: MVP, Phase 2: 핵심 기능, Phase 3: 전체 기능) |
| **Milestone** | 주요 완료 지점 (M1: MVP, M2: v0.1, M3: v1.0) |
| **Clean Architecture** | 레이어 기반 아키텍처 패턴 (Presentation, Application, Domain, Data) |
| **.docx** | Microsoft Word 문서 파일 형식 (ISO/IEC 29500 표준) |
| **벡터 기반 손글씨** | 픽셀이 아닌 수학적 경로로 저장되는 손글씨 (확대해도 품질 유지) |

### 12.2 참고 문서

| 문서 | 경로 | 설명 |
|------|------|------|
| **HLD 0.11** | `/Docs/HLD/docunote-hld-0.11.md` | 전체 시스템 아키텍처 |
| **프로젝트 기획서** | `/Docs/note-app-spec.md` | 제품 기획 및 요구사항 |
| **LLD 작성 순서 보고서** | `/Worklogs/Archive/20251007-171634-LLD작성순서추천보고서.md` | Strategy A/B/C 비교 |
| **텍스트 편집 LLD 0.5** | `/Docs/LLD/텍스트 편집 모듈/docunote-lld-text 0.5.md` | 텍스트 모듈 상세 설계 참고 |

### 12.3 연락처 및 커뮤니케이션

**일일 스탠드업**: 매일 09:00 (15분)
**주간 회고**: 매주 금요일 16:00 (1시간)
**긴급 연락**: [Slack/Discord 채널]

**이슈 보고**:
- 버그: GitHub Issues (label: bug)
- 기능 요청: GitHub Issues (label: enhancement)
- 질문: Slack #docunote-questions 채널

---

## 13. 문서 변경 이력

| 버전 | 날짜 | 작성자 | 변경 내용 |
|------|------|--------|----------|
| 0.1 | 2025-10-07 | design-architect (Claude) | 초안 작성: MVP 우선 전략 (Strategy C) 기반 로드맵 |

---

**문서 종료**

**다음 단계**: Phase 1 Day 1 (2025-10-08) 킥오프 미팅 및 LLD 작성 시작
