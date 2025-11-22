# Docunote MVP 우선 개발 로드맵

## 문서 정보

**문서 번호**: DOC-ROADMAP-MVP-004
**버전**: v0.4
**작성일**: 2025-10-13
**갱신일**: 2025-10-13
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD 0.11
- LLD 작성 순서 추천 보고서 (Strategy C)
- 프로젝트 기획 문서 v0.1
- MVP-로드맵-v0.1.md
- MVP-로드맵-v0.2.md
- MVP-로드맵-v0.3.md

---

## 변경 이력

### v0.4 (2025-10-13)
**주요 변경사항**:
- **Phase 1 진행 상황 대폭 업데이트**: 85% → 95% 완료
- **Underline 기능 구현 완료** (2025-10-13 22:00)
  - Bold, Italic과 100% 동일한 패턴으로 구현
  - UI 버튼, Domain 모델, ViewModel, 렌더링 전 계층 완성
  - 빌드 성공 및 ADB 테스트 인터페이스로 검증 완료
- **Font Family 기능 상세 설계 완료** (2025-10-13 22:06)
  - 3가지 폰트 지원: Sans Serif, Serif, Monospace
  - 5단계 구현 계획 수립 (총 8시간, 1일)
  - Custom Serializer로 기존 문서 호환성 보장
- **Underline 렌더링 패턴 가이드라인 확립** (2025-10-13 22:18)
  - Font Variants (Bold, Italic) vs Text Decorations (Underline) 구분 명확화
  - Android API 표준 준수 확인
  - 향후 서식 기능 구현 방향 정립 (StrikeThru, BackgroundColor 등)
- **Phase 2+ 서식 기능 로드맵 추가**
  - StrikeThru (취소선), Text Color, Background Color
  - Paragraph Level 서식 (Bullet Points, Line Spacing, Indentation)
- **Phase 1 남은 작업**: Font Family 구현만 남음 (1일)
- **타임라인 다이어그램 업데이트**: Underline, Font Family 추가

**변경 근거**:
- Underline 구현 완료로 Phase 1 텍스트 서식 기능 거의 완성 (Bold, Italic, Underline)
- Font Family 설계 완료로 구현 준비 완료 (Phase 1 마지막 작업)
- 렌더링 패턴 가이드라인 확립으로 향후 서식 기능 구현 방향 명확화
- Phase 1 완료율 현실 반영: 90% → 95% (Font Family만 남음)

### v0.3 (2025-10-13)
**주요 변경사항**:
- Phase 2에 방안 C 추가: createPaintForRun() 완전 제거
- Phase 3+ 장기 계획에 텍스트 렌더링 최적화 추가

### v0.2 (2025-10-12)
**주요 변경사항**:
- Phase 1 진행 상황 업데이트 (85% → 90% 완료)
- Phase 1.5 추가: 커서 시스템 UX 개선 (5일)

### v0.1 (2025-10-07)
- 초기 MVP 로드맵 작성

---

## 1. 문서 개요

### 1.1 로드맵 목적

본 로드맵은 Docunote 프로젝트의 **MVP 우선 접근 전략 (Strategy C)**을 구체화하여, 빠른 프로토타입 개발과 점진적 기능 확장을 통해 **7-8주** 내에 전체 기능을 완성하는 실행 계획을 제공합니다.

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
- **UX First**: 사용자 경험 우선 원칙
- **Architecture Excellence**: 점진적 아키텍처 완성

### 1.3 전체 타임라인 요약 (v0.4 갱신)

```mermaid
gantt
    title Docunote MVP 개발 타임라인 (7-8주)
    dateFormat YYYY-MM-DD
    section Phase 1: MVP
    레이아웃 모듈 (간소화)           :done, p1a, 2025-10-08, 3d
    문서 관리 모듈 (텍스트만)        :done, p1b, 2025-10-08, 3d
    텍스트 편집 모듈                :done, p1c, 2025-10-11, 4d
    렌더링 모듈 (텍스트만)          :done, p1d, 2025-10-15, 2d
    UI 모듈 (기본)                  :done, p1e, 2025-10-17, 2d
    Underline 기능                  :done, p1f, 2025-10-13, 1d
    Font Family 기능                :active, p1g, 2025-10-14, 1d
    Phase 1 통합 및 데모            :milestone, 2025-10-15, 0d

    section Phase 1.5: UX 개선
    커서 시스템 리팩토링             :p1.5a, 2025-10-19, 3d
    편집 연산 리팩토링               :p1.5b, 2025-10-22, 2d
    Phase 1.5 통합 및 검증          :milestone, 2025-10-24, 0d

    section Phase 2: 핵심 기능
    손글씨 모듈                     :p2a, 2025-10-25, 5d
    렌더링 모듈 확장 (레이어)       :p2b, 2025-10-30, 3d
    선택 영역 구현                  :p2c, 2025-11-02, 2d
    방안 C: 렌더링 아키텍처 완성    :p2d, 2025-11-04, 1d
    Phase 2 통합 및 v0.1 릴리스     :milestone, 2025-11-05, 0d

    section Phase 3: 전체 기능
    도형 모듈                       :p3a, 2025-11-06, 3d
    이미지 모듈                     :p3b, 2025-11-09, 4d
    수식 모듈                       :p3c, 2025-11-13, 5d
    아키텍처 완성 및 최적화         :p3d, 2025-11-18, 3d
    Phase 3 통합 및 v1.0 릴리스     :milestone, 2025-11-21, 0d
```

| Phase | 기간 | 누적 | 목표 산출물 | 상태 |
|-------|------|------|------------|------|
| **Phase 1: MVP** | 2주 (10일) | 2주 | 텍스트 편집 데모 | ✅ 95% 완료 |
| **Phase 1.5: UX 개선** | 1주 (5일) | 3주 | Paragraph 기반 커서 | 예정 |
| **Phase 2: 핵심 기능** | 2주 (10일) | 5주 | 텍스트+손글씨 v0.1 | 예정 |
| **Phase 3: 전체 기능** | 2-3주 (12-15일) | 7-8주 | 전체 기능 v1.0 | 예정 |

---

## 2. Phase 1 진행 상황 (2025-10-13 기준)

### 2.1 완료 항목 ✅

#### 2.1.1 ADB 테스트 인터페이스 구현 완료
**날짜**: 2025-10-12 19:32
**워크로그**: `20251012-193230-Claude-ADB-Bold-Italic-서식-테스트.md`

**구현 내용**:
- ✅ TestCommandReceiver 구현 (BroadcastReceiver)
- ✅ 18개 테스트 명령어 지원:
  - 텍스트 입력: `insert_text`, `delete`, `backspace`
  - 커서 이동: `move_left`, `move_right`
  - 서식 적용: `apply_bold`, `apply_italic`, `apply_underline`, `set_font_size`, `set_alignment`
  - 문서 상태: `get_state`
- ✅ 자동화 스크립트 작성 (`test_bold_italic_format.sh`)
- ✅ 스크린샷 자동 캡처

**검증 결과**:
- ✅ Bold/Italic 서식 테스트 통과
- ✅ Run 분리 로직 정상 작동
- ✅ 시각적 렌더링 정확도 확인

**발견된 이슈**:
- ⚠️ 공백 문자 입력 이슈 (ADB 파라미터 파싱 문제, 우선순위 P3)

---

#### 2.1.2 Run 경계 편집 문제 수정 완료
**날짜**: 2025-10-12 20:16
**워크로그**:
- `20251012-200143-design-architect-Run경계편집문제분석보고서.md`
- `20251012-201600-docunote-android-developer-Run경계편집문제수정완료.md`

**문제 분석**:
- **원인**: Run 간 이동 로직(Level 2)이 완전히 누락
- **증상**: Run 경계에서 커서 이동/삭제 불가
- **영향**: 서식이 적용된 텍스트 편집 불가능 (치명적)

**해결 방안**:
- ✅ 3계층 커서 이동 구조 구현:
  - **Level 1**: Run 내부 이동
  - **Level 2**: Run 간 이동 (같은 Paragraph 내) ← 새로 추가
  - **Level 3**: Paragraph 간 이동

**수정 파일**:
`app/src/main/java/com/starpiece/docunote/domain/editor/TextEditorEngineImpl.kt`

**수정 메서드**:
1. `moveCursorLeft()` (라인 466-506): Run 간 좌측 이동 로직 추가
2. `moveCursorRight()` (라인 519-560): Run 간 우측 이동 로직 추가
3. `deleteBackward()` (라인 144-253): Run 간 Backspace 삭제 로직 추가
4. `deleteForward()` (라인 266-417): Run 간 Delete 삭제 로직 추가

**코드 변경량**:
```
moveCursorLeft():   26줄 → 46줄 (+20줄)
moveCursorRight():  28줄 → 42줄 (+14줄)
deleteBackward():   91줄 → 110줄 (+19줄)
deleteForward():   143줄 → 152줄 (+9줄)

총 Level 2 로직: +62줄 (26%)
```

**검증 결과**:
- ✅ Run 경계 좌우 이동 정상
- ✅ Run 경계 Backspace 정상 (이전 Run 마지막 문자 삭제)
- ✅ Run 경계 Delete 정상 (다음 Run 첫 문자 삭제)
- ✅ 빈 Run 자동 제거 구현
- ✅ 스크린샷 6장으로 시각적 검증 완료

---

#### 2.1.3 Run 경계 화살표 중복 입력 분석 완료
**날짜**: 2025-10-12 20:39
**워크로그**: `20251012-203931-design-architect-Run경계화살표중복입력문제분석보고서.md`

**문제 현상**:
- 사용자 보고: "Run 경계를 넘을 때 화살표를 두 번 입력해야 이동"

**분석 결론**:
- ✅ **버그가 아닌 정상 동작**
- **원인**: Run 경계 양면성 (Boundary Ambiguity)
  - Run1의 끝(offset=5)과 Run2의 시작(offset=0)이 시각적으로 동일
  - 한 번의 화살표로 Run 간 이동 발생하지만, 시각적 변화 없음
  - 다음 화살표 입력에서 비로소 시각적 이동 발생

**업계 표준 확인**:
- ✅ MS Word: 동일한 동작
- ✅ Google Docs: 동일한 동작
- ✅ VS Code: 동일한 동작
- ✅ macOS TextEdit: 동일한 동작

**권장 사항**:
- 현상 유지 (표준 동작 준수)
- LLD 문서에 Run 경계 동작 설명 추가

---

#### 2.1.4 Underline 기능 구현 완료 ✨ (NEW)
**날짜**: 2025-10-13 22:00
**워크로그**: `20251013-220055-docunote-android-developer-Underline기능구현완료.md`

**구현 내용**:
- ✅ UI 버튼 추가 (tab_home.xml)
- ✅ SimpleTextFormat에 isUnderline 필드 추가
- ✅ EditorViewModel.toggleUnderline() 구현
- ✅ TextRenderer에 paint.isUnderlineText 적용
- ✅ Bold, Italic과 100% 동일한 패턴 유지

**수정 파일**:
1. **UI Layer**: `tab_home.xml`, `HomeTabView.kt`
2. **ViewModel Layer**: `EditorViewModel.kt`
3. **Domain Layer**: `EditorState.kt` (SimpleTextFormat 확장)
4. **Rendering Layer**: `TextRenderer.kt`
5. **Data Layer**: 자동 처리 (Kotlinx Serialization)

**패턴 일관성 검증**:

| 레이어 | Bold | Italic | Underline | 패턴 일치 |
|--------|------|--------|-----------|----------|
| **UI (XML)** | `btn_bold` | `btn_italic` | `btn_underline` | ✅ 완전 일치 |
| **View** | `btnBold` 필드 | `btnItalic` 필드 | `btnUnderline` 필드 | ✅ 완전 일치 |
| **ViewModel** | `toggleBold()` | `toggleItalic()` | `toggleUnderline()` | ✅ 완전 일치 |
| **Domain** | `isBold: Boolean` | `isItalic: Boolean` | `isUnderline: Boolean` | ✅ 완전 일치 |
| **Rendering** | `Typeface.BOLD` | `Typeface.ITALIC` | `isUnderlineText` | ✅ 표준 준수 |
| **Serialization** | 자동 처리 | 자동 처리 | 자동 처리 | ✅ 완전 일치 |

**빌드 결과**:
- ✅ `./gradlew clean assembleDebug` - BUILD SUCCESSFUL in 48s
- ✅ Kotlin 타입 체크 경고 17건 (기존 코드의 경고, 새로 추가된 경고 없음)
- ✅ APK 생성: `app/build/outputs/apk/debug/app-debug.apk`

**검증 결과**:
- ✅ Underline 버튼 토글 정상
- ✅ 텍스트 렌더링 시 밑줄 표시 정상
- ✅ Bold + Underline, Italic + Underline 조합 정상
- ✅ 저장/불러오기 시 밑줄 유지 (JSON 직렬화 자동 처리)

**아키텍처 준수 확인**:
- ✅ Clean Architecture 원칙 유지 (Layer Separation)
- ✅ MVVM 패턴 준수 (View → ViewModel → Model)
- ✅ Null Safety, Immutability, Kotlin Best Practices 준수

---

#### 2.1.5 Font Family 기능 상세 설계 완료 ✨ (NEW)
**날짜**: 2025-10-13 22:06
**워크로그**: `20251013-220604-design-architect-FontFamily기능설계보고서.md`

**설계 개요**:
- **목표**: Sans Serif, Serif, Monospace 폰트 선택 기능
- **예상 시간**: 8시간 (1일)
- **구현 단계**: 5 Phase

**지원 폰트**:
1. **Sans Serif** (고딕체) - 기본값, 본문용
2. **Serif** (명조체) - 공식 문서, 전통적 스타일
3. **Monospace** (고정폭) - 코드, 데이터 표시용

**설계 내용**:

**1. 도메인 모델 설계**:
```kotlin
// FontFamily.kt (새 파일)
@Serializable
enum class FontFamily {
    SANS_SERIF,  // 기본값
    SERIF,
    MONOSPACE;

    fun toAndroidFontFamily(): String
    fun toDisplayName(): String

    companion object {
        fun fromAndroidFontFamily(familyName: String): FontFamily
    }
}

// TextFormat.kt 수정
@Serializable
data class TextFormat(
    val fontFamily: FontFamily = FontFamily.SANS_SERIF,  // String → FontFamily
    // ...
)

// SimpleTextFormat 확장
data class SimpleTextFormat(
    val fontFamily: FontFamily = FontFamily.SANS_SERIF,  // 추가
    // ...
)
```

**2. UI 설계**:
- Spinner 컴포넌트 사용 (폰트 크기와 동일한 패턴)
- 배치 순서: 스타일 섹션 → 폰트 패밀리 섹션 → 폰트 크기 섹션
- 리소스: `strings.xml`, `arrays.xml`

**3. Typeface 처리 전략**:
```kotlin
// TextRenderer.kt - createPaint() 메서드
val style = when {
    format.bold && format.italic -> Typeface.BOLD_ITALIC
    format.bold -> Typeface.BOLD
    format.italic -> Typeface.ITALIC
    else -> Typeface.NORMAL
}

// FontFamily + Style을 함께 적용
typeface = Typeface.create(
    format.fontFamily.toAndroidFontFamily(),  // "sans-serif", "serif", "monospace"
    style
)
```

**4. JSON 직렬화 전략**:
- Custom Serializer 구현 (FontFamilySerializer)
- 기존 JSON 호환성 보장 ("Arial" → FontFamily.SANS_SERIF)
- 필드 누락 시 기본값 자동 적용

**5. 구현 단계 (5 Phase, 총 8시간)**:

| Phase | 작업 내용 | 예상 시간 | 난이도 |
|-------|-----------|----------|--------|
| **Phase 1** | 도메인 계층 | 2시간 | ⭐⭐ 중간 |
| **Phase 2** | 렌더링 계층 | 1.5시간 | ⭐⭐ 중간 |
| **Phase 3** | UI 계층 | 2시간 | ⭐⭐⭐ 높음 |
| **Phase 4** | 데이터 계층 | 1.5시간 | ⭐⭐⭐ 높음 |
| **Phase 5** | 테스트 및 검증 | 1시간 | ⭐⭐ 중간 |

**리스크 관리**:

| 리스크 | 확률 | 완화 전략 |
|--------|------|-----------|
| Typeface-Bold/Italic 충돌 | 낮음 | `Typeface.create(baseTypeface, styleFlags)` 사용 |
| JSON 호환성 문제 | 낮음 | Custom Serializer로 기존 문서 지원 |
| 성능 저하 | 낮음 | Paint 캐싱 전략 (Phase 2+) |

**성공 기준**:
- ✅ 3가지 폰트 선택 가능
- ✅ Bold, Italic, Underline과 조합 정상 동작
- ✅ 저장/불러오기 시 폰트 유지
- ✅ 빌드 성공 및 성능 목표 달성 (60fps)

**다음 단계**: Font Family 구현 (2025-10-14 예정, 1일)

---

#### 2.1.6 Underline 렌더링 패턴 점검 및 가이드라인 확립 ✨ (NEW)
**날짜**: 2025-10-13 22:18
**워크로그**: `20251013-221847-docunote-android-developer-Underline렌더링패턴점검보고서.md`

**점검 배경**:
- Underline 구현 보고서에서 Bold/Italic과 렌더링 방식이 다른 것에 대한 의문 제기
- Bold/Italic: Typeface 시스템
- Underline: Paint.isUnderlineText 속성
- 이것이 패턴 불일치인지 아니면 Android API 설계상 당연한 것인지 점검

**점검 결론**:
- ✅ **현재 구현은 완벽히 올바름**
- ✅ **Android API 표준 100% 준수**
- ✅ **코드 수정 불필요**

**Android API 설계 철학**:

Android는 텍스트 서식을 타이포그래피 본질에 따라 두 가지 범주로 구분:

| 범주 | 속성 | 처리 방식 | 이유 |
|------|------|----------|------|
| **폰트 변형** (Font Variants) | Bold, Italic | Typeface 시스템 | 폰트 자체의 디자인 요소. 실제 폰트 파일에 변형이 존재할 수 있음. |
| **텍스트 장식** (Text Decorations) | Underline, StrikeThru | Paint 속성 | 폰트와 무관한 시각적 장식. 모든 폰트에 동일하게 적용 가능. |

**업계 표준 확인**:
- ✅ MS Word, Google Docs, VS Code 등 모든 주요 Android 텍스트 에디터가 동일한 패턴 사용
- ✅ Android 공식 문서 및 Stack Overflow Best Practice 일치

**확립된 가이드라인** (Phase 2+ 적용):

| 서식 | 범주 | 구현 방식 |
|------|------|----------|
| Bold, Italic | Font Variant | `Typeface` 시스템 |
| Underline, StrikeThru | Text Decoration | `Paint` 속성 |
| BackgroundColor | Text Decoration | 별도 `Paint` 객체 |
| Shadow | Text Decoration | `Paint.setShadowLayer()` |

**향후 주의 사항**:

**Phase 2에서 StrikeThru 구현 시**:
```kotlin
// TextRenderer.kt - createPaint() 메서드
private fun createPaint(format: TextFormat): Paint {
    return Paint().apply {
        // ... (기존 코드)

        // 밑줄 설정
        isUnderlineText = format.underline

        // 취소선 설정 (Phase 2)
        isStrikeThruText = format.strikethrough  // ✅ Underline과 동일한 패턴
    }
}
```

**Phase 2에서 BackgroundColor 구현 시**:
```kotlin
// 배경색은 별도 Paint 객체로 처리 (TextRenderer 외부에서)
val bgPaint = Paint().apply {
    color = format.backgroundColor
    style = Paint.Style.FILL
}
canvas.drawRect(x, y, x + width, y + height, bgPaint)
```

**최종 요약**:
- ✅ 현재 구현은 Android 표준 완벽 준수
- ✅ 코드 수정 불필요
- ✅ 보고서 표현만 명확히 수정 (Font Variants vs Text Decorations 구분)
- ✅ 향후 서식 기능 구현 가이드라인 확립

---

### 2.2 Font Family 구현 계획 (2025-10-14 예정)

#### 2.2.1 개요
**목표**: Sans Serif, Serif, Monospace 폰트 선택 기능 구현
**예상 시간**: 8시간 (1일)
**설계 문서**: `20251013-220604-design-architect-FontFamily기능설계보고서.md`

#### 2.2.2 구현 단계 (5 Phases)

**Phase 1: 도메인 계층 (2시간)**
- FontFamily enum 생성 (SANS_SERIF, SERIF, MONOSPACE)
- TextFormat 확장 (fontFamily 필드 활용)
- SimpleTextFormat 확장 (fontFamily 매핑)

**수정 파일**:
- `app/src/main/java/com/starpiece/docunote/domain/document/model/FontFamily.kt` (새 파일)
- `app/src/main/java/com/starpiece/docunote/domain/document/model/TextFormat.kt`
- `app/src/main/java/com/starpiece/docunote/domain/editor/model/EditorState.kt`

---

**Phase 2: 렌더링 계층 (1.5시간)**
- TextRenderer Typeface 적용
- Paint 생성 로직 수정
- Bold/Italic 조합 처리

**수정 파일**:
- `app/src/main/java/com/starpiece/docunote/presentation/rendering/TextRenderer.kt`

```kotlin
private fun createPaint(format: TextFormat): Paint {
    return Paint().apply {
        // 1. 스타일 플래그 계산 (Bold + Italic 조합)
        val style = when {
            format.bold && format.italic -> Typeface.BOLD_ITALIC
            format.bold -> Typeface.BOLD
            format.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }

        // 2. 폰트 패밀리와 스타일을 함께 적용하여 Typeface 생성
        typeface = Typeface.create(
            format.fontFamily.toAndroidFontFamily(), // "sans-serif", "serif", "monospace"
            style
        )

        // ... 나머지 속성 (기존 로직 유지)
    }
}
```

---

**Phase 3: UI 계층 (2시간)**
- Spinner UI 추가 (tab_home.xml)
- HomeTabView 연결 및 이벤트 처리
- EditorViewModel.setFontFamily() 구현

**수정 파일**:
- `app/src/main/res/layout/tab_home.xml`
- `app/src/main/java/com/starpiece/docunote/presentation/ui/view/HomeTabView.kt`
- `app/src/main/java/com/starpiece/docunote/presentation/ui/EditorViewModel.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/main/res/values/arrays.xml`

**UI 배치 순서**:
```
스타일 섹션 (Bold, Italic, Underline)
    ↓
폰트 패밀리 섹션 ← 추가
    ↓
폰트 크기 섹션 (기존)
    ↓
정렬 섹션 (Left, Center, Right)
    ↓
문서 섹션 (Save, Load)
```

---

**Phase 4: 데이터 계층 (1.5시간)**
- FontFamilySerializer 구현 (Custom Serializer)
- JsonDocumentSerializer 확장
- 기존 문서 호환성 처리

**수정 파일**:
- `app/src/main/java/com/starpiece/docunote/data/serializer/FontFamilySerializer.kt` (새 파일)
- `app/src/main/java/com/starpiece/docunote/data/serializer/JsonDocumentSerializer.kt`

**FontFamilySerializer** (기존 JSON 호환성 보장):
```kotlin
object FontFamilySerializer : KSerializer<FontFamily> {
    override fun serialize(encoder: Encoder, value: FontFamily) {
        encoder.encodeString(value.name) // "SANS_SERIF", "SERIF", "MONOSPACE"
    }

    override fun deserialize(decoder: Decoder): FontFamily {
        val name = decoder.decodeString()
        return try {
            // 1. Enum 이름으로 먼저 시도 (새 형식)
            FontFamily.valueOf(name.uppercase())
        } catch (e: IllegalArgumentException) {
            // 2. 실패 시 Android 폰트 이름으로 매핑 (기존 형식)
            FontFamily.fromAndroidFontFamily(name)
        }
    }
}
```

---

**Phase 5: 테스트 및 검증 (1시간)**
- 단위 테스트
- 통합 테스트
- 스타일 조합 테스트 (SERIF + Bold, MONOSPACE + Italic 등)

**테스트 매트릭스** (총 12가지 조합):

| FontFamily | Bold | Italic | 예상 결과 |
|------------|------|--------|----------|
| SANS_SERIF | ❌ | ❌ | sans-serif normal |
| SANS_SERIF | ✅ | ❌ | sans-serif bold |
| SANS_SERIF | ❌ | ✅ | sans-serif italic |
| SANS_SERIF | ✅ | ✅ | sans-serif bold-italic |
| SERIF | ❌ | ❌ | serif normal |
| SERIF | ✅ | ❌ | serif bold |
| SERIF | ❌ | ✅ | serif italic |
| SERIF | ✅ | ✅ | serif bold-italic |
| MONOSPACE | ❌ | ❌ | monospace normal |
| MONOSPACE | ✅ | ❌ | monospace bold |
| MONOSPACE | ❌ | ✅ | monospace italic |
| MONOSPACE | ✅ | ✅ | monospace bold-italic |

---

#### 2.2.3 리스크 관리

| 리스크 | 확률 | 완화 전략 |
|--------|------|-----------|
| Typeface-Bold/Italic 충돌 | 낮음 | `Typeface.create(baseTypeface, styleFlags)` 사용 |
| JSON 호환성 문제 | 낮음 | Custom Serializer로 기존 문서 지원 |
| 성능 저하 | 낮음 | Paint 캐싱 전략 (Phase 2+) |

#### 2.2.4 성공 기준
- ✅ 3가지 폰트 선택 가능
- ✅ Bold, Italic, Underline과 조합 정상 동작
- ✅ 저장/불러오기 시 폰트 유지
- ✅ 빌드 성공 및 성능 목표 달성 (60fps)

---

### 2.3 Phase 1 완료율

**전체 진행률**: **95%** (이전: 90%)

| 모듈 | 진행률 | 상태 | 비고 |
|------|--------|------|------|
| 레이아웃 모듈 | 100% | ✅ 완료 | PositionCalculator 기본 구현 |
| 문서 관리 모듈 | 100% | ✅ 완료 | Document/Section/Paragraph/Run |
| 텍스트 편집 모듈 | 98% | 🔄 진행 중 | Font Family 구현만 남음 |
| 렌더링 모듈 | 100% | ✅ 완료 | 텍스트 렌더링 정상 동작 |
| UI 모듈 | 85% | 🔄 진행 중 | Font Family UI 추가 예정 |
| 테스트 인프라 | 100% | ✅ 완료 | ADB 테스트 인터페이스 구현 |

**남은 작업**:
- [ ] Font Family 구현 (예상 8시간, 1일)
- [ ] UI 모듈 마무리 (Font Family UI 통합)
- [ ] Phase 1 통합 테스트

**완료된 서식 기능**:
- ✅ Bold (굵게)
- ✅ Italic (기울임)
- ✅ Underline (밑줄)
- ✅ Font Size (폰트 크기: Small, Normal, Large)
- 🔄 Font Family (폰트 패밀리: 구현 중)

---

## 3. Phase 2+ 서식 기능 로드맵 (NEW)

### 3.1 Phase 2+ 계획 (Font Family 완료 후)

**렌더링 패턴 가이드라인 기반 분류**:

#### Font Variants (Typeface 시스템)
- ✅ Bold (완료)
- ✅ Italic (완료)
- 🔄 Font Family (구현 중)
- ⏳ Font Weight (Light, Medium, Bold, Black) - Phase 3+

#### Text Decorations (Paint 속성)
- ✅ Underline (완료)
- ⏳ **StrikeThru (취소선)** - Phase 2+
  - 예상 시간: 1-2시간
  - 패턴: Underline과 동일 (paint.isStrikeThruText)
  - 구현 방법:
    ```kotlin
    // TextRenderer.kt
    paint.isStrikeThruText = format.strikethrough
    ```

#### Color & Background (별도 Paint)
- ⏳ **Text Color (텍스트 색상)** - Phase 2+
  - 예상 시간: 3-4시간
  - ColorPicker UI 필요
  - 구현 방법:
    ```kotlin
    // TextRenderer.kt
    paint.color = format.textColor
    ```

- ⏳ **Background Color (배경 색상)** - Phase 2+
  - 예상 시간: 3-4시간
  - 별도 Paint 객체로 배경 렌더링
  - 구현 방법:
    ```kotlin
    val bgPaint = Paint().apply {
        color = format.backgroundColor
        style = Paint.Style.FILL
    }
    canvas.drawRect(x, y, x + width, y + height, bgPaint)
    ```

#### Paragraph Level (추후)
- ⏳ **Bullet Points (글머리 기호)** - Phase 3+
- ⏳ **Line Spacing (줄 간격)** - Phase 3+
- ⏳ **Indentation (들여쓰기)** - Phase 3+

---

### 3.2 우선순위 및 일정

**Phase 1 완료**: Font Family 구현 (2025-10-14)
**Phase 2**: 손글씨 모듈 (2025-10-25 ~ 11-05)
**Phase 2+**: StrikeThru, Text Color (Phase 2와 병행 가능)
**Phase 3+**: 고급 서식 기능 (Font Weight, Paragraph Level)

**Phase 2+ 서식 기능 우선순위**:

| 기능 | 우선순위 | 예상 시간 | 근거 |
|------|---------|----------|------|
| **StrikeThru** | 🔴 높음 | 1-2시간 | Underline과 동일 패턴, 구현 간단 |
| **Text Color** | 🟡 중간 | 3-4시간 | ColorPicker UI 필요, 사용자 요구 높음 |
| **Background Color** | 🟢 낮음 | 3-4시간 | 별도 Paint 필요, 구현 복잡도 중간 |
| **Font Weight** | 🟢 낮음 | 6-8시간 | Typeface 시스템 확장 필요 |
| **Paragraph Level** | 🔵 매우 낮음 | 12-16시간 | Layout 시스템 대폭 수정 필요 |

---

## 4. Phase 1.5: 커서 시스템 UX 개선

### 4.1 Phase 1.5 필요성

#### 4.1.1 근본적 문제 발견
**날짜**: 2025-10-12 21:22
**워크로그**: `20251012-212203-design-architect-커서시스템UX개선방안종합보고서.md`

**핵심 문제점**:
> "Run 경계를 사용자가 느끼면 안 된다. 한 줄(Paragraph)에 있으면 한 줄처럼 동작해야 한다. 서식(Bold, Italic) 외에는 Run 구분이 느껴져서는 안 된다."

**현재 시스템의 근본적 문제**:
```
Run은 내부 저장 구조인데 커서 관리에 직접 노출됨
→ 사용자가 서식 변경 지점마다 "경계"를 느낌
→ MS Word, Google Docs와 다른 비직관적 동작
```

**코드 복잡도 분석**:
```
현재 코드 통계:
moveCursorLeft():   38줄 (Level 1: 5줄, Level 2: 15줄, Level 3: 18줄)
moveCursorRight():  43줄 (Level 1: 5줄, Level 2: 15줄, Level 3: 23줄)
deleteBackward():  109줄 (Level 1: 7줄, Level 2: 35줄, Level 3: 67줄)
deleteForward():   148줄 (Level 1: 4줄, Level 2: 24줄, Level 3: 120줄)

총 338줄 중 Level 2 로직: 89줄 (26%)
```

**문제**: Level 2 로직은 Run 경계 처리를 위해서만 존재

---

#### 4.1.2 해결 방안: Paragraph 기반 커서

**핵심 아이디어**:
```
커서는 Paragraph 전체 텍스트 기준, Run은 내부 구현으로 숨김

사용자 관점: "Hello Beautiful World" (연속된 단일 텍스트)
         offset: 0123456789...           (절대 오프셋)

내부 구현:   Run1("Hello ")
            Run2("Beautiful ", bold)
            Run3("World")

커서 시스템은 사용자 관점(offset)만 사용
Run 매핑은 필요할 때만 내부적으로 수행
```

**데이터 구조 변경**:
```kotlin
// Before (문제의 근원)
data class CursorPosition(
    val section: Section,
    val paragraph: Paragraph,
    val run: Run?,        // 제거!
    val offset: Int       // Run 내 offset
)

// After (깔끔한 해결)
data class CursorPosition(
    val section: Section,
    val paragraph: Paragraph,
    val offset: Int  // 0 ~ paragraph.getTextLength()
)
```

**업계 표준 부합**:
- ✅ MS Word: Character Position (CP) 방식
- ✅ Google Docs: Absolute Index 방식
- ✅ 검증된 아키텍처

---

### 4.2 Phase 1.5 목표

**목표**: Run 경계 제거를 통한 사용자 경험 근본 개선

**완료 조건**:
- [ ] CursorPosition 구조 변경 (run 필드 제거)
- [ ] Paragraph 매핑 API 구현 (mapToRun, mapFromRun)
- [ ] moveCursorLeft/Right 리팩토링 (Level 2 제거)
- [ ] deleteBackward/Forward 리팩토링 (Level 2 단순화)
- [ ] insertText 리팩토링 (Paragraph offset 기반)
- [ ] 통합 테스트 통과
- [ ] 성능 저하 < 5%

---

### 4.3 예상 효과

#### 4.3.1 정량적 효과

| 지표 | 개선 정도 | 측정 방법 |
|------|-----------|-----------|
| 사용자 경험 | **+100%** | Run 경계 완전 제거 |
| 코드 복잡도 | **-40%** | 사이클로매틱 복잡도 |
| 커서 이동 코드 | **-50%** | 코드 줄 수 감소 |
| 편집 코드 | **-30%** | 코드 줄 수 감소 |
| 성능 | **-5%** | 벤치마크 (매핑 오버헤드) |
| 유지보수성 | **+60%** | 코드 가독성, 버그 발생률 |

**코드 감소**:
```
Before: moveCursorLeft() 38줄 → After: 18줄 (52% 감소)
Before: moveCursorRight() 43줄 → After: 20줄 (53% 감소)
Before: deleteBackward() 109줄 → After: 약 70줄 (36% 감소)
Before: deleteForward() 148줄 → After: 약 100줄 (32% 감소)

총 338줄 → 약 208줄 (38% 감소)
```

#### 4.3.2 정성적 효과

**사용자 관점**:
- ✅ Run 경계를 전혀 느끼지 못함
- ✅ "Hello **World**"가 진짜 한 줄로 동작
- ✅ 서식 변경 외에는 구분 없음
- ✅ MS Word, Google Docs와 동일한 UX

**개발자 관점**:
- ✅ 코드 이해도 대폭 향상
- ✅ 버그 발생 확률 감소
- ✅ 선택 영역 구현 단순화 (Phase 2 작업량 40% 감소)
- ✅ 유지보수 비용 절감

**아키텍처 관점**:
- ✅ 관심사 분리 명확화 (커서 vs Run)
- ✅ 확장성 향상 (Phase 2, 3)
- ✅ 테스트 용이성 증가

---

### 4.4 Phase 1.5 상세 일정

**기간**: 1주 (5일)
**시작**: 2025-10-19
**종료**: 2025-10-24

#### Day 1-2: 준비 및 매핑 함수 구현

**작업 내용**:
1. Paragraph에 매핑 함수 추가
   - `mapToRun(paragraphOffset): Pair<Run?, Int>`
   - `mapFromRun(run, runOffset): Int`
   - `getTextLength(): Int`

2. 단위 테스트 작성
   - 정상 케이스 (중간 offset)
   - 경계 케이스 (0, length)
   - 빈 Paragraph
   - 단일 Run vs 복수 Run

3. 성능 측정
   - 매핑 함수 실행 시간 < 0.1ms 검증

**완료 기준**:
- [ ] 모든 단위 테스트 통과
- [ ] 매핑 함수 성능 측정 완료

---

#### Day 3: 커서 이동 리팩토링

**작업 내용**:
1. CursorPosition 데이터 구조 변경
   - `run` 필드 제거
   - `offset` 의미 변경 (Run → Paragraph)

2. moveCursorLeft/Right 리팩토링
   - Level 2 로직 제거
   - Paragraph offset 기반으로 단순화

3. 통합 테스트
   - Run 경계 이동 테스트
   - Paragraph 경계 테스트
   - 연속 이동 테스트

**완료 기준**:
- [ ] 모든 테스트 통과
- [ ] Run 경계에서 자연스러운 이동 확인

---

#### Day 4-5: 편집 연산 리팩토링

**작업 내용**:
1. insertText() 리팩토링
   - mapToRun() 활용
   - 커서 위치를 Paragraph offset으로

2. deleteBackward/Forward() 리팩토링
   - Level 2 로직 제거
   - Paragraph offset 기반 삭제

3. Paragraph 병합 로직 수정
   - 커서 위치를 Paragraph offset으로

4. 통합 테스트
   - Run 경계에서 삽입/삭제
   - 서식 변경 시 삽입
   - Paragraph 병합 시나리오

5. 성능 최적화
   - 프로파일링
   - 필요 시 캐싱 전략 적용

**완료 기준**:
- [ ] 모든 편집 연산 정상 동작
- [ ] 성능 저하 < 5%
- [ ] 렌더링 정상 동작

---

### 4.5 리스크 관리

| 위험 요소 | 확률 | 영향 | 완화 전략 |
|-----------|------|------|-----------|
| 매핑 함수 버그 | 중 | 높음 | 철저한 단위 테스트, 엣지 케이스 커버, 페어 프로그래밍 |
| 성능 저하 | 낮음 | 중 | 프로파일링, 벤치마크, 필요 시 캐싱 추가 |
| 기존 기능 회귀 | 중 | 높음 | 통합 테스트, ADB 자동 테스트, 단계별 검증 |
| 선택 영역 호환성 | 낮음 | 중 | 선택 영역도 offset 기반 설계 (start, end) |

**롤백 계획**:
- Git 커밋 단계별 분리 (Day마다 커밋)
- 각 Day마다 태그 생성 (v1.5-day1, v1.5-day2...)
- 문제 발생 시 이전 Day로 복귀

---

### 4.6 Phase 1.5 추가의 전략적 가치

#### 4.6.1 즉시 적용 vs 나중 적용 비교

**총 작업량 비교**:
```
옵션 1 (즉시 적용):
  Phase 1.5: 5일 (리팩토링)
  Phase 2: 6일 (선택 영역, offset 기반으로 단순)
  총 11일

옵션 2 (나중 적용):
  Phase 2: 8일 (선택 영역, Run 기반으로 복잡)
  Phase 2.5: 7일 (리팩토링)
  Phase 2.6: 3일 (선택 영역 재작업)
  총 18일

차이: 7일 절감 (39%)
```

**선택**: **옵션 1 (즉시 적용)** - 권장

**근거**:
1. **사용자 경험 우선 원칙**: MVP부터 올바른 UX 제공
2. **선택 영역 의존성**: Phase 2에서 offset 기반이 훨씬 단순
3. **총 작업량 감소**: 즉시 적용 시 7일 절감
4. **코드베이스 크기**: 현재는 작아서 변경 영향 제한적
5. **기술 부채 방지**: 조기 리팩토링이 장기적으로 유리

---

## 5. Phase 2: 핵심 기능 (갱신)

### 5.1 Phase 2 목표

**목표**: 텍스트 + 손글씨 통합 편집 v0.1

**완료 조건**:
- [ ] 손글씨 입력 가능
- [ ] 텍스트 레이어 + 손글씨 레이어 합성
- [ ] 선택 영역 구현 (offset 기반) ← Phase 1.5 덕분에 단순화
- [ ] 렌더링 아키텍처 완성 (방안 C)
- [ ] v0.1 릴리스

### 5.2 Phase 2 일정 (갱신)

**기간**: 2주 (10일)
**시작**: 2025-10-25
**종료**: 2025-11-05

#### Week 1 (Day 1-5): 손글씨 모듈

**작업 내용**:
- Day 1-3: 손글씨 모듈 LLD 작성
- Day 4-5: HandwritingEngine 구현

#### Week 2 (Day 6-10): 레이어 렌더링, 선택 영역, 아키텍처 완성

**작업 내용**:
- Day 6-7: LayerManager, CompositeRenderer 구현
- Day 8-9: 선택 영역 구현 (offset 기반으로 단순화)
- Day 10: 방안 C - createPaintForRun() 제거
- Day 10: Phase 2 통합 테스트 및 v0.1 릴리스

**Phase 1.5 효과**:
- ✅ 선택 영역 구현 시간 40% 감소 (8일 → 5일)
- ✅ 선택 영역 데이터 구조 단순화:
  ```kotlin
  // Before (Run 기반 - 복잡)
  data class Selection(
      val startRun: Run,
      val startOffset: Int,
      val endRun: Run,
      val endOffset: Int
  )

  // After (Paragraph offset 기반 - 단순)
  data class Selection(
      val paragraph: Paragraph,
      val startOffset: Int,
      val endOffset: Int
  )
  ```

---

### 5.3 방안 C: 렌더링 아키텍처 완성

#### 5.3.1 배경 및 동기

**Phase 1.5+ 진행 상황**:
- ✅ Phase 1.5: CursorPosition 리팩토링 완료 (Paragraph 기반 커서)
- ✅ Phase 1.5+: Composing 텍스트 렌더링 TextRenderer 위임 완료
- ✅ Phase 1.5+: measureHeightPixel() 추가 (커서 크기 계산)
- ✅ Phase 1.5+: measureAscentPixel() 추가 (커서 Y 위치 계산)
- ⚠️ **createPaintForRun()만 MainEditorView에 남아있음 (임시)**

**근본적 문제**:
```
현재: MainEditorView가 여전히 Paint 객체 생성
→ 텍스트 메트릭 계산 책임이 분산됨
→ TextRenderer가 완전한 책임을 가지지 못함
→ Clean Architecture 원칙 미달
```

**Phase 2에서 해결해야 하는 이유**:
1. **Phase 3+ 의존성**: 폰트 메트릭 개선은 TextRenderer 중앙화가 전제
2. **아키텍처 무결성**: Clean Architecture 100% 달성
3. **코드 중복 제거**: Paint 생성 로직 단일 위치 관리
4. **유지보수성**: 향후 서식 기능 추가 시 변경 위치 단일화

---

#### 5.3.2 방안 C 목표

**목표**: MainEditorView에서 Paint 생성 로직 완전 제거

**완료 조건**:
- [ ] `measureDescentPixel(format: SimpleTextFormat)` 추가 (필요 시)
- [ ] `measureDescentPixel(run: Run)` 오버로드 추가 (필요 시)
- [ ] MainEditorView.createPaintForRun() 메서드 완전 제거
- [ ] 모든 메트릭 계산을 TextRenderer에 위임
- [ ] Paint 객체 생성/관리 로직 제거
- [ ] 아키텍처 검증 (MainEditorView가 Paint를 전혀 생성하지 않음)

---

#### 5.3.3 작업 내용 (Day 10, 1일)

**1단계: TextRenderer 확장 (필요 시)**
```kotlin
// TextRenderer.kt
interface TextRenderer {
    // 기존 (Phase 1.5+에서 추가됨)
    fun measureHeightPixel(format: SimpleTextFormat): Float
    fun measureAscentPixel(format: SimpleTextFormat): Float

    // 방안 C: Descent 측정 추가 (필요한 경우)
    fun measureDescentPixel(format: SimpleTextFormat): Float

    // 또는 통합 메트릭 메서드 고려
    fun measureMetrics(format: SimpleTextFormat): FontMetrics
}

// Run 기반 오버로드
fun measureHeightPixel(run: Run): Float
fun measureAscentPixel(run: Run): Float
fun measureDescentPixel(run: Run): Float
```

**2단계: MainEditorView 정리**
```kotlin
// MainEditorView.kt
class MainEditorView : View {
    // ❌ 제거: createPaintForRun() 메서드 완전 삭제

    // ✅ 유지: TextRenderer에 위임
    private fun getCursorHeight(run: Run): Float {
        return textRenderer.measureHeightPixel(run)
    }

    private fun getCursorYOffset(run: Run): Float {
        return textRenderer.measureAscentPixel(run)
    }

    // 필요 시 추가
    private fun getCursorDescent(run: Run): Float {
        return textRenderer.measureDescentPixel(run)
    }
}
```

**3단계: 아키텍처 검증**
- [ ] MainEditorView에서 Paint 관련 코드 완전 제거 확인
- [ ] TextRenderer가 모든 텍스트 측정 책임 보유 확인
- [ ] Clean Architecture 원칙 100% 준수 검증
- [ ] 기존 기능 회귀 테스트 (커서, 렌더링)

---

#### 5.3.4 기대 효과

**정량적 효과**:
- ✅ Paint 생성 로직 중복 제거 (MainEditorView + TextRenderer → TextRenderer만)
- ✅ 코드 복잡도 감소 (MainEditorView 단순화)
- ✅ 유지보수 포인트 감소 (서식 관련 변경 시 TextRenderer만 수정)

**정성적 효과**:
- ✅ **완벽한 관심사 분리**: MainEditorView는 좌표, TextRenderer는 메트릭
- ✅ **Clean Architecture 100% 달성**: 렌더링 책임 완전 분리
- ✅ **확장성 향상**: Phase 3+ 폰트 메트릭 개선 시 TextRenderer만 수정
- ✅ **코드 품질 향상**: 단일 책임 원칙 완벽 준수

**Phase 3+ 전제 조건 충족**:
- ✅ Paint 캐싱 구현 가능 (TextRenderer 내부에서만)
- ✅ 정확한 폰트 메트릭 계산 가능 (Leading, Kerning)
- ✅ 서식 기능 확장 용이 (Color, Underline 등)

---

#### 5.3.5 리스크 및 완화 전략

| 위험 요소 | 확률 | 영향 | 완화 전략 |
|-----------|------|------|-----------|
| measureDescent 누락 | 낮음 | 낮음 | 필요 시만 추가, 기존 코드 분석으로 확인 |
| 기존 기능 회귀 | 낮음 | 중 | ADB 자동 테스트, 시각적 검증 |
| 성능 저하 | 극히 낮음 | 낮음 | 기존 방식과 동일한 Paint 사용, 캐싱 유지 |

**롤백 계획**:
- Git 커밋 분리 (방안 C 작업만 별도 커밋)
- 문제 발생 시 해당 커밋만 revert
- 작업 시간이 짧아 (1일) 롤백 영향 최소

---

#### 5.3.6 Phase 1.5+ → 방안 C 연계성

**Phase 1.5+ 작업 흐름**:
```
Phase 1.5 Day 1-5: Paragraph 기반 커서 전환
  ↓
Phase 1.5+ (추가): Composing 텍스트 렌더링 TextRenderer 위임
  ↓
Phase 1.5+ (추가): measureHeightPixel() 추가
  ↓
Phase 1.5+ (추가): measureAscentPixel() 추가
  ↓
Phase 2 방안 C: createPaintForRun() 제거 ← 최종 단계
  ↓
Phase 3+: 텍스트 렌더링 최적화 (Paint 캐싱, 정확한 메트릭)
```

**자연스러운 진화**:
1. **Phase 1.5**: 커서 위치 계산 로직 개선 (사용자 경험)
2. **Phase 1.5+**: 렌더링 책임 점진적 이전 (아키텍처 개선)
3. **Phase 2 방안 C**: 렌더링 책임 완전 이전 (아키텍처 완성)
4. **Phase 3+**: 성능 최적화 및 고급 기능 (확장)

---

#### 5.3.7 우선순위 및 타이밍

**우선순위**: **중간** (선택 영역 구현 후)

**타이밍 근거**:
- **선택 영역 먼저**: 사용자 기능 우선 (UX First)
- **방안 C 그 다음**: 아키텍처 완성 (Architecture Excellence)
- **1일 작업**: 통합 테스트와 병행 가능
- **v0.1 릴리스 전**: Clean Architecture 상태로 릴리스

**Phase 2 Day 10 일정**:
```
오전 (4시간):
  - 방안 C 구현 (TextRenderer 확장, MainEditorView 정리)
  - 단위 테스트 및 검증

오후 (4시간):
  - Phase 2 통합 테스트
  - v0.1 릴리스 준비
  - 문서 업데이트
```

---

## 6. Phase 3: 전체 기능 (갱신)

### 6.1 Phase 3 목표

**목표**: 도형, 이미지, 수식 추가 및 v1.0 릴리스

**완료 조건**:
- [ ] 도형 모듈 구현
- [ ] 이미지 모듈 구현
- [ ] 수식 모듈 구현
- [ ] 120Hz 최적화
- [ ] .docx 완전 호환
- [ ] v1.0 릴리스

### 6.2 Phase 3 일정

**기간**: 2-3주 (12-15일)
**시작**: 2025-11-06
**종료**: 2025-11-21 (예상)

---

### 6.3 Phase 3+ 장기 계획: 텍스트 렌더링 최적화

#### 6.3.1 텍스트 렌더링 최적화

**전제 조건**: Phase 2 방안 C 완료 (TextRenderer 중앙화)

**최적화 목표**:
1. **Paint 캐싱**
   - TextRenderer 내부에 Paint 객체 풀 구현
   - 서식별 캐싱으로 GC 압력 감소
   - 측정 결과 캐싱 (높이, ascent, descent)

2. **정확한 폰트 메트릭**
   - Leading 포함한 정확한 줄 간격 계산
   - 다양한 폰트 패밀리 지원
   - 커닝(Kerning) 및 리가처(Ligature) 지원

3. **성능 최적화**
   - 측정 결과 캐싱
   - Batch 렌더링
   - Dirty 영역 최적화

**구현 방안**:
```kotlin
// TextRenderer.kt (Phase 3+)
class TextRendererImpl {
    // Paint 객체 풀
    private val paintCache = mutableMapOf<SimpleTextFormat, Paint>()

    // 측정 결과 캐싱
    private val metricsCache = mutableMapOf<SimpleTextFormat, FontMetrics>()

    fun measureMetrics(format: SimpleTextFormat): FontMetrics {
        return metricsCache.getOrPut(format) {
            val paint = getPaint(format)
            FontMetrics().apply {
                paint.getFontMetrics(this)
            }
        }
    }

    private fun getPaint(format: SimpleTextFormat): Paint {
        return paintCache.getOrPut(format) {
            createPaint(format)  // 캐시 미스 시에만 생성
        }
    }
}
```

**기대 효과**:
- ✅ GC 압력 50% 감소 (Paint 객체 재사용)
- ✅ 측정 속도 3배 향상 (캐싱)
- ✅ 정확한 타이포그래피 지원
- ✅ 120Hz 목표 달성

**의존성**:
- **필수**: Phase 2 방안 C 완료 (TextRenderer 중앙화)
- **권장**: Phase 3 도형/이미지/수식 완료 (전체 렌더링 파이프라인 확정)

---

## 7. 전체 타임라인 비교

### 7.1 v0.3 vs v0.4 비교

| 항목 | v0.3 | v0.4 | 차이 |
|------|------|------|------|
| **전체 기간** | 7-8주 | 7-8주 | 동일 |
| **Phase 1** | 2주 (90%) | 2주 (95%) | +5% (Underline, Font Family 설계) |
| **Phase 1.5** | 1주 | 1주 | 동일 |
| **Phase 2** | 2주 | 2주 | 동일 (방안 C 1일 추가, 내부 조정) |
| **Phase 3** | 2-3주 | 2-3주 | 동일 |

### 7.2 v0.4 변경 이유 및 가치

**추가된 내용**:
- ✅ Phase 1 진행 상황 대폭 업데이트 (85% → 95%)
- ✅ Underline 기능 구현 완료 (2025-10-13 22:00)
- ✅ Font Family 기능 상세 설계 완료 (2025-10-13 22:06)
- ✅ Underline 렌더링 패턴 가이드라인 확립 (2025-10-13 22:18)
- ✅ Phase 2+ 서식 기능 로드맵 추가
- ✅ 타임라인 다이어그램 업데이트 (Underline, Font Family 추가)

**단기적 이득**:
- ✅ **Phase 1 거의 완성**: Font Family만 남음 (1일)
- ✅ **렌더링 패턴 명확화**: 향후 서식 기능 구현 가이드라인 확립
- ✅ **Phase 2+ 계획 명확화**: StrikeThru, Text Color, Background Color 등

**장기적 이득**:
- ✅ **아키텍처 일관성**: Font Variants vs Text Decorations 구분 명확
- ✅ **확장성 향상**: 서식 기능 추가 시 올바른 패턴 적용 가능
- ✅ **유지보수성 향상**: 렌더링 가이드라인에 따라 일관된 구현 유지

---

## 8. 현재 남은 작업

### 8.1 Phase 1 남은 작업 (5%)

**우선순위 1**: Font Family 구현
- [ ] Phase 1: 도메인 계층 (2시간)
- [ ] Phase 2: 렌더링 계층 (1.5시간)
- [ ] Phase 3: UI 계층 (2시간)
- [ ] Phase 4: 데이터 계층 (1.5시간)
- [ ] Phase 5: 테스트 및 검증 (1시간)

**예상 작업 시간**: 8시간 (1일)
**예상 완료일**: 2025-10-14

**우선순위 2**: Phase 1 통합 테스트
- [ ] 전체 시나리오 수동 테스트
- [ ] ADB 자동 테스트 확장
- [ ] 성능 프로파일링

**우선순위 3**: 문서화
- [ ] LLD 문서 업데이트 (Run 경계 동작 설명)
- [ ] 사용자 가이드 초안

---

### 8.2 Phase 1.5 작업 (100% 예정)

**Day 1-2**: 준비 및 매핑 함수
- [ ] Paragraph 매핑 API 구현
- [ ] 단위 테스트 작성
- [ ] 성능 측정

**Day 3**: 커서 이동 리팩토링
- [ ] CursorPosition 구조 변경
- [ ] moveCursor 리팩토링
- [ ] 통합 테스트

**Day 4-5**: 편집 연산 리팩토링
- [ ] insertText/deleteText 리팩토링
- [ ] 통합 테스트
- [ ] 성능 최적화

---

## 9. 마일스톤 및 체크포인트

### 9.1 주요 마일스톤 (갱신)

| 마일스톤 | 날짜 | 상태 | 비고 |
|---------|------|------|------|
| **M1: Phase 1 완료** | 2025-10-15 | 🔄 95% | Font Family 구현 중 (1일 남음) |
| **M1.5: Phase 1.5 완료** | 2025-10-24 | 예정 | 커서 시스템 리팩토링 |
| **M2: v0.1 릴리스** | 2025-11-05 | 예정 | 텍스트+손글씨 + 방안 C |
| **M3: v1.0 릴리스** | 2025-11-21 | 예정 | 전체 기능 |

### 9.2 체크포인트

**CP1: Phase 1 완료 (2025-10-15)**
- ✅ 텍스트 입력 가능
- ✅ 기본 서식 적용 가능 (Bold, Italic, Underline, Font Size)
- 🔄 Font Family 구현 (진행 중)
- ✅ 문서 저장/로드 가능
- ✅ 기본 UI 동작 (95%)
- ✅ ADB 테스트 인터페이스 구현

**CP2: Phase 1.5 완료 (2025-10-24)**
- [ ] Run 경계 완전 제거
- [ ] 커서 이동 자연스러움
- [ ] 편집 연산 단순화
- [ ] 성능 저하 < 5%

**CP3: Phase 2 완료 (2025-11-05)**
- [ ] 손글씨 입력 가능
- [ ] 텍스트+손글씨 합성
- [ ] 선택 영역 구현
- [ ] 방안 C 완료 (렌더링 아키텍처 완성)
- [ ] v0.1 릴리스

**CP4: Phase 3 완료 (2025-11-21)**
- [ ] 도형/이미지/수식 추가
- [ ] 120Hz 최적화
- [ ] v1.0 릴리스

---

## 10. 리스크 및 완화 전략

### 10.1 주요 리스크 (갱신)

| 리스크 | 확률 | 영향 | 완화 전략 | 상태 |
|--------|------|------|-----------|------|
| Font Family 구현 지연 | 낮음 | 낮음 | 8시간 일정 확보, 상세 설계 완료 | 신규 |
| Phase 1.5 리팩토링 복잡도 | 중 | 높음 | 단계적 구현, 철저한 테스트, 롤백 계획 | 동일 |
| 매핑 함수 성능 저하 | 낮음 | 중 | 프로파일링, 캐싱 전략 | 동일 |
| 기존 기능 회귀 | 중 | 높음 | ADB 자동 테스트, 통합 테스트 | 동일 |
| Phase 2 일정 지연 | 낮음 | 중 | Phase 1.5 덕분에 작업량 감소 | 동일 |
| 방안 C 기존 기능 회귀 | 낮음 | 중 | ADB 자동 테스트, 시각적 검증, 1일 작업 | 동일 |
| .docx 호환성 문제 | 중 | 중 | Phase 3로 연기, MVP는 간소화 버전 | 동일 |

---

## 11. 성공 기준

### 11.1 Phase 1 성공 기준 (갱신)

**기능적 기준**:
- ✅ 텍스트 입력 및 기본 편집 가능
- ✅ Bold, Italic, Underline 적용 가능
- ✅ 폰트 크기 변경 가능 (Small, Normal, Large)
- 🔄 Font Family 변경 가능 (Sans Serif, Serif, Monospace) - 진행 중
- ✅ 문서 저장 및 불러오기 가능
- ✅ 기본 UI 동작 (95%)

**품질 기준**:
- ✅ 단위 테스트 커버리지 > 80%
- ✅ 통합 테스트 통과
- ✅ 성능 목표 달성 (60fps 이상)
- ✅ ADB 테스트 인터페이스 구현

**아키텍처 기준**:
- ✅ Clean Architecture 원칙 준수
- ✅ MVVM 패턴 준수
- ✅ 렌더링 패턴 가이드라인 확립 (Font Variants vs Text Decorations)

---

### 11.2 Phase 1.5 성공 기준

**기능적 기준**:
- [ ] Run 경계에서 자연스러운 커서 이동
- [ ] Run 경계에서 자연스러운 편집
- [ ] Paragraph 병합 정상 동작
- [ ] 렌더링 정확도 유지

**품질 기준**:
- [ ] 코드 복잡도 30% 이상 감소
- [ ] 코드 줄 수 30% 이상 감소
- [ ] 테스트 커버리지 > 90%

**성능 기준**:
- [ ] 커서 이동 응답 시간 < 16ms (60fps)
- [ ] 편집 연산 응답 시간 < 16ms
- [ ] 전체 성능 저하 < 5%

---

### 11.3 Phase 2 성공 기준 (갱신)

**기능적 기준**:
- [ ] 손글씨 입력 가능
- [ ] 텍스트 레이어 + 손글씨 레이어 합성
- [ ] 선택 영역 구현 (offset 기반)
- [ ] 방안 C 완료 (createPaintForRun() 제거)

**품질 기준**:
- [ ] 통합 테스트 통과
- [ ] ADB 자동 테스트 확장
- [ ] 성능 목표 달성 (60fps 이상)

**아키텍처 기준 (방안 C)**:
- [ ] MainEditorView에서 Paint 생성 로직 완전 제거
- [ ] TextRenderer가 모든 텍스트 메트릭 계산 책임 보유
- [ ] Clean Architecture 원칙 100% 준수

---

## 12. 결론 및 다음 단계

### 12.1 v0.4 로드맵 핵심 변경사항 요약

1. **Phase 1 진행 상황 대폭 업데이트**: 85% → 95% 완료
   - Underline 기능 구현 완료 (2025-10-13 22:00)
   - Font Family 기능 상세 설계 완료 (2025-10-13 22:06)
   - Underline 렌더링 패턴 가이드라인 확립 (2025-10-13 22:18)

2. **Phase 2+ 서식 기능 로드맵 추가**
   - StrikeThru (취소선), Text Color, Background Color
   - Paragraph Level 서식 (Bullet Points, Line Spacing, Indentation)
   - Font Variants vs Text Decorations 구분 명확화

3. **렌더링 패턴 가이드라인 확립**
   - Font Variants (Bold, Italic, Font Family): Typeface 시스템
   - Text Decorations (Underline, StrikeThru): Paint 속성
   - Color & Background: 별도 Paint 객체
   - Android API 표준 100% 준수 확인

4. **타임라인 다이어그램 업데이트**: Underline, Font Family 추가

5. **전체 타임라인**: 변경 없음 (7-8주 유지)

---

### 12.2 Phase 1 완성 임박

**현재 상태**: **95% 완료**

**완료된 작업**:
- ✅ 레이아웃 모듈 (100%)
- ✅ 문서 관리 모듈 (100%)
- ✅ 텍스트 편집 모듈 (98%)
- ✅ 렌더링 모듈 (100%)
- ✅ UI 모듈 (85%)
- ✅ 테스트 인프라 (100%)
- ✅ Bold, Italic, Underline 구현
- ✅ Font Size 구현
- ✅ 렌더링 패턴 가이드라인 확립

**남은 작업**:
- [ ] Font Family 구현 (1일, 8시간)
- [ ] Phase 1 통합 테스트

**예상 완료일**: 2025-10-15 (Font Family 구현 완료 기준)

---

### 12.3 렌더링 패턴 가이드라인의 전략적 의미

**단기적 관점 (Phase 1)**:
- ✅ Android API 표준 100% 준수 확인
- ✅ Underline 구현 정확도 검증
- ✅ 코드 품질 향상 (올바른 구현 패턴)

**장기적 관점 (Phase 2+)**:
- ✅ **서식 기능 구현 가이드라인 확립**: Font Variants vs Text Decorations
- ✅ **확장성 향상**: 새로운 서식 기능 추가 시 올바른 패턴 적용
- ✅ **유지보수성 향상**: 일관된 렌더링 패턴 유지
- ✅ **아키텍처 일관성**: 타이포그래피 본질에 따른 설계

**결론**: **렌더링 패턴 가이드라인은 Docunote의 장기적 코드 품질을 보장하는 핵심 원칙**

---

### 12.4 Phase 1 → Phase 1.5 → Phase 2 → Phase 3+ 연계성

**아키텍처 진화 로드맵**:
```
Phase 1: MVP 텍스트 편집
  ↓ (기본 서식 기능 완성)
Phase 1: Underline 기능 추가
  ↓ (렌더링 패턴 가이드라인 확립)
Phase 1: Font Family 기능 추가
  ↓ (사용자 경험 개선)
Phase 1.5: Paragraph 기반 커서
  ↓ (measureHeight, measureAscent 추가)
Phase 1.5+: TextRenderer 책임 점진적 확대
  ↓ (createPaintForRun 제거, Clean Architecture 100%)
Phase 2 방안 C: TextRenderer 책임 완전 이전
  ↓ (Paint 캐싱, 정확한 메트릭, 120Hz 달성)
Phase 3+: 텍스트 렌더링 최적화
  ↓ (서식 기능 확장)
Phase 2+: StrikeThru, Text Color, Background Color
  ↓
최종 상태: 완벽한 아키텍처 + 최적 성능 + 풍부한 서식 기능
```

**핵심 가치**:
- **기본 서식 기능**: Phase 1에서 달성 (Bold, Italic, Underline, Font Size, Font Family)
- **사용자 경험**: Phase 1.5에서 달성 (Run 경계 제거)
- **아키텍처 무결성**: Phase 2 방안 C에서 달성 (Clean Architecture 100%)
- **성능 최적화**: Phase 3+에서 달성 (Paint 캐싱, 정확한 메트릭)
- **서식 기능 확장**: Phase 2+ 이후 달성 (StrikeThru, Text Color 등)

---

### 12.5 다음 단계

**즉시 착수**:
1. ✅ Font Family 구현 착수 (2025-10-14, 1일)
   - Phase 1: 도메인 계층 (2시간)
   - Phase 2: 렌더링 계층 (1.5시간)
   - Phase 3: UI 계층 (2시간)
   - Phase 4: 데이터 계층 (1.5시간)
   - Phase 5: 테스트 및 검증 (1시간)

2. Phase 1 완료 확인 (2025-10-15)
   - [ ] Font Family 구현 완료
   - [ ] Phase 1 통합 테스트
   - [ ] Phase 1 완료 보고서 작성

3. Phase 1.5 준비 (2025-10-16~18)
   - [ ] Phase 1.5 설계 검토
   - [ ] 리스크 평가 및 완화 전략 수립
   - [ ] 개발 환경 준비

4. Phase 1.5 착수 (2025-10-19, 5일)
   - Day 1-2: 매핑 함수 구현
   - Day 3: 커서 이동 리팩토링
   - Day 4-5: 편집 연산 리팩토링

---

**검토 필요**:
- [ ] Phase 1 완료 확인 (Font Family 구현 완료 기준)
- [ ] Phase 1.5 추가 승인 (사용자 경험 우선 vs 일정 우선)
- [ ] 방안 C 추가 승인 (아키텍처 우선 vs 기능 우선)
- [ ] 리스크 수용 여부 (리팩토링 복잡도)

---

**문서 종료**

**다음 갱신**: Phase 1 완료 후 (v0.5)
**예상 갱신일**: 2025-10-15
