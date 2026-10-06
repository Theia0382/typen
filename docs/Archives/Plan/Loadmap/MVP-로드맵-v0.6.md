# Docunote MVP 우선 개발 로드맵

## 문서 정보

**문서 번호**: DOC-ROADMAP-MVP-006
**버전**: v0.6
**작성일**: 2025-10-13
**갱신일**: 2025-10-14
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD 0.11
- LLD 작성 순서 추천 보고서 (Strategy C)
- 프로젝트 기획 문서 v0.1
- MVP-로드맵-v0.1.md ~ v0.5.md
- Phase2-준비-향후계획-종합리스트.md (2025-10-14)
- FontFamily기능설계보고서.md (2025-10-13)

---

## 변경 이력

### v0.6 (2025-10-14)
**주요 변경사항**:
- **Phase 1 Font Family 기능 추가**: 설계 완료 및 구현 진행
  - 3가지 폰트 패밀리 지원 (Sans Serif, Serif, Monospace)
  - Android 시스템 폰트 사용
  - Bold/Italic 조합 지원
  - JSON 직렬화/역직렬화 및 기존 문서 호환성
  - 5 Phase 구현 계획 (총 8시간)
- **Phase 2+ 서식 기능 로드맵 확장**
  - TextColor (텍스트 색상) 추가 (4-6시간, 우선순위 🔴 높음)
  - 폰트 크기 세밀화 추가 (2-3시간, 우선순위 🟡 중간)
  - 커스텀 폰트 지원 (12-16시간, Phase 3+ 고려, 우선순위 🟢 낮음)
- **우선순위 매트릭스 업데이트**
  - Font Family 완료 후 TextColor가 최우선 순위
  - 사용자 요구도, 구현 복잡도, 기술 부채 고려
- **기술 부채 섹션 추가**
  - Paint 풀링 부재 (Phase 2+에서 Object Pool 도입)
  - Typeface 캐싱 부재 (Phase 3+에서 캐싱 레이어 추가)
  - Custom Serializer 테스트 부족 (Phase 2에서 보강)
- **Phase 1 성공 기준 업데이트**
  - Font Family 기능 및 12가지 스타일 조합 테스트 추가
  - 렌더링 패턴 가이드라인 확립 (Font Variants vs Text Decorations)
- **Phase 1 완료율**: 95% → 100% (Font Family 구현 완료 시)
- **Mermaid 다이어그램 업데이트**
  - Font Family 항목 추가

**변경 근거**:
- Font Family 기능 설계 보고서 (2025-10-13 22:06) 반영
- Phase 2 준비 사항 및 기술 부채 명확화
- 서식 기능 우선순위 체계화
- MVP 완성도 향상을 위한 로드맵 정교화

### v0.5 (2025-10-14)
**주요 변경사항**:
- **Phase 2 준비 기간 추가**: 2025-10-16 ~ 10-18 (3일)
  - 손글씨 모듈 LLD 작성 (2일)
  - 방안 C 상세 작업 계획 수립 (1일)
  - ADB 테스트 스크립트 확장 (병행)
- **Phase 2 일정 조정**: 시작일 2025-10-25 → 2025-10-19
  - Phase 2 준비 완료 후 즉시 구현 착수
  - 종료일은 2025-11-05로 동일 유지
- **Phase 2 상세 작업 분해**: 10일 일정 구체화
  - Day 1-5: 손글씨 모듈 (5일)
  - Day 6-8: 렌더링 모듈 확장 (3일)
  - Day 8-9: 선택 영역 구현 (2일, 병행)
  - Day 10: 방안 C + 통합 테스트 (1일)
- **Phase 2 리스크 관리 매트릭스 추가**
  - 기술적 리스크 6개 항목 식별
  - 확률, 영향도, 완화 전략 명시
  - 버퍼 전략 및 롤백 계획 수립
- **Phase 2 성공 기준 확장**
  - 기능적 기준 4개 항목
  - 품질 기준 3개 항목
  - 아키텍처 기준 4개 항목 (방안 C 포함)
  - 성능 기준 4개 항목 (구체적 수치 명시)
- **Phase 2+ 서식 기능 로드맵 우선순위 매트릭스 추가**
  - 각 기능별 예상 시간 및 구현 근거 제시
  - 우선순위 색상 코드 (🔴 높음, 🟡 중간, 🟢 낮음, 🔵 매우 낮음)
- **Phase 1.5 상태 명확화**
  - Paragraph 기반 커서의 이점은 Phase 2 선택 영역 구현에 이미 반영
  - Phase 1.5 전체 리팩토링은 선택적 작업으로 분류
  - 40% 작업량 감소 효과는 Phase 2 일정에 반영됨

### v0.4 (2025-10-13)
**주요 변경사항**:
- **Phase 1 진행 상황 대폭 업데이트**: 85% → 95% 완료
- **Underline 기능 구현 완료** (2025-10-13 22:00)
- **Font Family 기능 상세 설계 완료** (2025-10-13 22:06)
- **Underline 렌더링 패턴 가이드라인 확립** (2025-10-13 22:18)
- **Phase 2+ 서식 기능 로드맵 추가**
- **Phase 1 남은 작업**: Font Family 구현만 남음 (1일)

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
- **Preparation Matters**: 구현 전 철저한 설계 및 계획

### 1.3 전체 타임라인 요약 (v0.6 갱신)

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
    Phase 1 완료                    :milestone, 2025-10-15, 0d

    section Phase 2 준비
    손글씨 모듈 LLD 작성             :p2prep1, 2025-10-16, 2d
    방안 C 상세 계획                :p2prep2, 2025-10-18, 1d
    ADB 테스트 확장                 :p2prep3, 2025-10-16, 3d

    section Phase 2: 핵심 기능
    손글씨 모듈 구현                 :p2a, 2025-10-19, 5d
    렌더링 모듈 확장 (레이어)       :p2b, 2025-10-24, 3d
    선택 영역 구현                  :p2c, 2025-10-27, 2d
    방안 C: 렌더링 아키텍처 완성    :p2d, 2025-10-29, 1d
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
| **Phase 1: MVP** | 2주 (10일) | 2주 | 텍스트 편집 데모 | 🔄 95% → 100% (Font Family 구현 중) |
| **Phase 2 준비** | 3일 | 2주+3일 | LLD 작성, 계획 수립 | 예정 |
| **Phase 2: 핵심 기능** | 2주 (10일) | 4주+3일 | 텍스트+손글씨 v0.1 | 예정 |
| **Phase 3: 전체 기능** | 2-3주 (12-15일) | 7-8주 | 전체 기능 v1.0 | 예정 |

---

## 2. Phase 1 진행 상황 (2025-10-14 기준)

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

---

#### 2.1.3 Underline 기능 구현 완료 ✨
**날짜**: 2025-10-13 22:00
**워크로그**: `20251013-220055-docunote-android-developer-Underline기능구현완료.md`

**구현 내용**:
- ✅ UI 버튼 추가 (tab_home.xml)
- ✅ SimpleTextFormat에 isUnderline 필드 추가
- ✅ EditorViewModel.toggleUnderline() 구현
- ✅ TextRenderer에 paint.isUnderlineText 적용
- ✅ Bold, Italic과 100% 동일한 패턴 유지

---

#### 2.1.4 Font Family 기능 상세 설계 완료 ✨ (NEW)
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

**도메인 모델**:
```kotlin
@Serializable
enum class FontFamily {
    SANS_SERIF,  // "sans-serif" → 고딕
    SERIF,       // "serif" → 명조
    MONOSPACE;   // "monospace" → 고정폭

    fun toAndroidFontFamily(): String { ... }
    fun toDisplayName(): String { ... }

    companion object {
        fun fromAndroidFontFamily(familyName: String): FontFamily { ... }
    }
}
```

**구현 계획** (5 Phase):
- **Phase 1**: 도메인 계층 (2시간)
  - FontFamily enum 작성
  - TextFormat, SimpleTextFormat 확장
- **Phase 2**: 렌더링 계층 (1.5시간)
  - TextRenderer.createPaint() 수정
  - Bold/Italic 조합 지원
- **Phase 3**: UI 계층 (2시간)
  - Spinner UI 추가
  - HomeTabView, EditorViewModel 수정
- **Phase 4**: 데이터 계층 (1.5시간)
  - FontFamilySerializer 작성
  - 기존 JSON 문서 호환성
- **Phase 5**: 테스트 및 검증 (1시간)
  - 12가지 스타일 조합 테스트
  - 저장/불러오기 사이클 테스트

**기대 효과**:
- ✅ 문서 시각적 다양성 제공
- ✅ 콘텐츠 유형에 맞는 폰트 선택 가능
- ✅ 전문적인 문서 작성 환경 제공
- ✅ Bold/Italic과 자연스러운 조합
- ✅ .docx 표준과 정렬

---

#### 2.1.5 Underline 렌더링 패턴 점검 및 가이드라인 확립 ✨
**날짜**: 2025-10-13 22:18
**워크로그**: `20251013-221847-docunote-android-developer-Underline렌더링패턴점검보고서.md`

**점검 결론**:
- ✅ **현재 구현은 완벽히 올바름**
- ✅ **Android API 표준 100% 준수**
- ✅ **코드 수정 불필요**

**Android API 설계 철학**:

| 범주 | 속성 | 처리 방식 | 이유 |
|------|------|----------|------|
| **폰트 변형** (Font Variants) | Bold, Italic, Font Family | Typeface 시스템 | 폰트 자체의 디자인 요소 |
| **텍스트 장식** (Text Decorations) | Underline, StrikeThru | Paint 속성 | 폰트와 무관한 시각적 장식 |

---

### 2.2 Phase 1 완료율

**전체 진행률**: **95% → 100% (Font Family 구현 완료 시)**

| 모듈 | 진행률 | 상태 | 비고 |
|------|--------|------|------|
| 레이아웃 모듈 | 100% | ✅ 완료 | PositionCalculator 기본 구현 |
| 문서 관리 모듈 | 100% | ✅ 완료 | Document/Section/Paragraph/Run |
| 텍스트 편집 모듈 | 98% | 🔄 진행 중 | Font Family 구현만 남음 (1일) |
| 렌더링 모듈 | 100% | ✅ 완료 | 텍스트 렌더링 정상 동작 |
| UI 모듈 | 85% | 🔄 진행 중 | Font Family UI 추가 예정 |
| 테스트 인프라 | 100% | ✅ 완료 | ADB 테스트 인터페이스 구현 |

**완료된 서식 기능**:
- ✅ Bold (굵게)
- ✅ Italic (기울임)
- ✅ Underline (밑줄)
- ✅ Font Size (폰트 크기: Small, Normal, Large)
- 🔄 Font Family (폰트 패밀리: 구현 중, 설계 완료)

**Phase 1 남은 작업**:
- [ ] Font Family 구현 (8시간, 1일)
  - [ ] Phase 1: 도메인 계층 (2시간)
  - [ ] Phase 2: 렌더링 계층 (1.5시간)
  - [ ] Phase 3: UI 계층 (2시간)
  - [ ] Phase 4: 데이터 계층 (1.5시간)
  - [ ] Phase 5: 테스트 및 검증 (1시간)

---

## 3. Phase 2 준비 기간 (2025-10-16~18, 3일)

### 3.1 Phase 2 준비 필요성

**Phase 2는 핵심 기능 통합 단계로 사전 준비가 필수**:
- 손글씨 모듈은 새로운 도메인 (기존 텍스트 편집과 완전히 다름)
- 레이어 합성은 렌더링 아키텍처의 대규모 확장
- 방안 C는 아키텍처 완성도를 결정하는 중요 작업

**준비 없이 구현 시작 시 리스크**:
- ❌ 설계 불완전으로 인한 재작업 발생
- ❌ 구현 중 아키텍처 결정 변경으로 시간 낭비
- ❌ 테스트 인프라 부족으로 품질 저하

**사전 준비의 이점**:
- ✅ LLD 작성으로 구현 방향 명확화
- ✅ 상세 계획으로 일정 리스크 감소
- ✅ 테스트 인프라 확장으로 품질 보증

---

### 3.2 준비 기간 작업 항목 (3일)

#### 3.2.1 손글씨 모듈 LLD 작성 (Day 1-2, 2일)

**작성 항목**:
1. 손글씨 모듈 아키텍처 설계
2. Stroke 데이터 구조 정의
3. HandwritingEngine 인터페이스 설계
4. 압력 감도 처리 방법 명세
5. 벡터 렌더링 전략 수립
6. 성능 목표 및 최적화 방안

**참고 자료**:
- HLD 0.11: 손글씨 모듈 섹션
- Android MotionEvent API 문서
- Douglas-Peucker 알고리즘
- Bezier Curve 기반 부드러운 곡선

**LLD 주요 내용**:

**1. Stroke 데이터 모델**:
```kotlin
data class Stroke(
    val points: List<StrokePoint>,
    val style: StrokeStyle
)

data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float,  // 0.0 ~ 1.0
    val timestamp: Long
)

data class StrokeStyle(
    val color: Int,
    val width: Float,
    val tool: StrokeTool  // PEN, HIGHLIGHTER, ERASER
)

enum class StrokeTool {
    PEN,           // 일반 펜
    PRESSURE_PEN,  // 압력 감지 펜
    HIGHLIGHTER    // 형광펜
}
```

**2. HandwritingEngine 인터페이스**:
```kotlin
interface HandwritingEngine {
    fun onTouchDown(x: Float, y: Float, pressure: Float)
    fun onTouchMove(x: Float, y: Float, pressure: Float)
    fun onTouchUp()

    fun getCurrentStroke(): Stroke?
    fun addStroke(stroke: Stroke)
    fun removeStroke(stroke: Stroke)

    fun undo()
    fun redo()
}
```

**완료 기준**:
- [ ] LLD 문서 작성 완료 (30페이지 이상)
- [ ] 아키텍처 다이어그램 작성
- [ ] 인터페이스 명세 완료
- [ ] 성능 목표 수립 (입력 지연 < 16ms)

---

#### 3.2.2 방안 C 상세 작업 계획 수립 (Day 3, 1일)

**계획 항목**:
1. TextRenderer 확장 메서드 명세
   - measureDescentPixel() 필요성 검토
   - Run 기반 오버로드 메서드 목록
2. MainEditorView 정리 작업 목록
   - createPaintForRun() 제거 계획
   - Paint 관련 코드 식별 및 제거 범위
3. 회귀 테스트 케이스 작성
   - 커서 렌더링 테스트
   - 텍스트 렌더링 테스트
   - 서식 적용 테스트
4. 롤백 계획 수립
   - Git 커밋 전략
   - 문제 발생 시 복구 절차
5. Phase 2 Day 10 일정 상세화
   - 오전: 방안 C 구현 (4시간)
   - 오후: 통합 테스트 (4시간)

**완료 기준**:
- [ ] 방안 C 작업 계획서 작성 완료
- [ ] 테스트 케이스 목록 작성
- [ ] 롤백 절차 문서화

---

#### 3.2.3 ADB 테스트 스크립트 확장 (Day 1-3, 병행)

**확장 항목**:
1. 손글씨 입력 시뮬레이션
   - 스타일러스 터치 이벤트 주입
   - 압력 값 시뮬레이션
   - 연속 스트로크 입력
2. 레이어 렌더링 검증
   - 텍스트 + 손글씨 동시 표시 확인
   - 레이어 순서 검증
   - 스크린샷 비교
3. 선택 영역 테스트
   - 드래그로 선택 영역 설정
   - 선택 영역 편집 연산
4. 성능 측정 스크립트
   - 손글씨 입력 지연 측정
   - 렌더링 프레임 레이트 측정
   - 메모리 사용량 모니터링

**완료 기준**:
- [ ] 손글씨 테스트 스크립트 작성 완료
- [ ] 레이어 렌더링 검증 스크립트 작성
- [ ] 성능 측정 도구 준비

---

### 3.3 준비 기간 일정표

| Day | 날짜 | 작업 | 담당 | 예상 시간 |
|-----|------|------|------|----------|
| **Day 1** | 2025-10-16 | 손글씨 LLD 작성 (1부) | design-architect | 8시간 |
|  |  | ADB 스크립트 확장 시작 | docunote-developer | 병행 |
| **Day 2** | 2025-10-17 | 손글씨 LLD 작성 (2부) | design-architect | 8시간 |
|  |  | ADB 스크립트 확장 계속 | docunote-developer | 병행 |
| **Day 3** | 2025-10-18 | 방안 C 작업 계획 수립 | design-architect | 8시간 |
|  |  | ADB 스크립트 확장 완료 | docunote-developer | 병행 |

**완료 후 상태**:
- ✅ 손글씨 모듈 구현 방향 명확
- ✅ Phase 2 Day 1부터 코딩 즉시 착수 가능
- ✅ 테스트 인프라 준비 완료
- ✅ 리스크 감소 및 일정 준수 가능성 향상

---

## 4. Phase 2: 핵심 기능 (2025-10-19~11-05, 10일)

### 4.1 Phase 2 목표

**목표**: 텍스트 + 손글씨 통합 편집 v0.1

**완료 조건**:
- [ ] 손글씨 입력 가능 (펜, 압력 펜, 형광펜)
- [ ] 텍스트 레이어 + 손글씨 레이어 합성
- [ ] 선택 영역 구현 (Paragraph offset 기반)
- [ ] 방안 C 완료 (createPaintForRun() 제거)
- [ ] v0.1 릴리스

---

### 4.2 Phase 2 상세 일정 (10일)

#### Week 1 (Day 1-5): 손글씨 모듈 구현

**Day 1-3 (2025-10-19~21): HandwritingEngine 구현**
- [ ] MotionEvent 처리 (터치 다운/이동/업)
- [ ] Stroke 생성 및 Point 수집
- [ ] 압력 감도 처리
- [ ] Stroke 최적화 (Douglas-Peucker)

**Day 4-5 (2025-10-22~23): StrokeRenderer 구현**
- [ ] Stroke → Android Path 변환
- [ ] 압력에 따른 선 굵기 변화
- [ ] 형광펜 블렌딩 모드
- [ ] 벡터 렌더링 최적화

**성능 목표**:
- 입력 지연 < 16ms (60fps)
- Stroke 최적화 후 점 개수 30% 감소
- 메모리 사용량 < 10MB (100개 Stroke 기준)

---

#### Week 2 (Day 6-10): 레이어 합성, 선택 영역, 아키텍처 완성

**Day 6-7 (2025-10-24~25): 렌더링 모듈 확장**
- [ ] Layer 추상화 (TextLayer, HandwritingLayer)
- [ ] LayerManager 구현 (Z-Order 관리)
- [ ] CompositeRenderer 구현 (다중 레이어 합성)
- [ ] Dirty 영역 최적화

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

**Day 8-9 (2025-10-27~28): 선택 영역 구현**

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
}
```

**구현 항목**:
- [ ] SelectionManager 구현
- [ ] 드래그로 선택 영역 설정
- [ ] 선택 영역 렌더링 (하이라이트)
- [ ] 선택 영역 편집 연산 (삭제, 복사, 붙여넣기, 서식 적용)

**Day 10 (2025-10-29): 방안 C + 통합 테스트**

**오전 (4시간): 방안 C 구현**
- [ ] TextRenderer 확장 (measureDescentPixel 등)
- [ ] MainEditorView에서 createPaintForRun() 제거
- [ ] 모든 메트릭 계산을 TextRenderer에 위임
- [ ] 아키텍처 검증 (Paint 생성 로직 완전 제거 확인)

**오후 (4시간): Phase 2 통합 테스트**
- [ ] 텍스트 입력 + 손글씨 입력 통합 테스트
- [ ] 레이어 합성 렌더링 테스트
- [ ] 선택 영역 동작 테스트
- [ ] 방안 C 회귀 테스트
- [ ] 성능 프로파일링
- [ ] v0.1 릴리스 준비

---

### 4.3 Phase 2 작업 순서 (Gantt Chart)

```mermaid
gantt
    title Phase 2 작업 일정 (10일)
    dateFormat YYYY-MM-DD

    section 손글씨 모듈
    HandwritingEngine 구현          :p2a1, 2025-10-19, 3d
    StrokeRenderer 구현             :p2a2, 2025-10-22, 2d

    section 렌더링 확장
    Layer 추상화                    :p2b1, 2025-10-24, 1d
    LayerManager & CompositeRenderer:p2b2, 2025-10-25, 1d

    section 선택 영역
    SelectionManager                :p2c1, 2025-10-27, 1d
    선택 영역 렌더링 & 편집         :p2c2, 2025-10-28, 1d

    section 아키텍처 완성
    방안 C 구현                     :p2d1, 2025-10-29, 0.5d
    Phase 2 통합 테스트             :p2d2, 2025-10-29, 0.5d
```

---

### 4.4 Phase 2 리스크 관리

#### 4.4.1 기술적 리스크

| 리스크 | 확률 | 영향 | 완화 전략 |
|--------|------|------|-----------|
| **손글씨 입력 지연** | 중 | 높음 | 프로파일링, Stroke 최적화, 비동기 처리, 입력 버퍼링 |
| **레이어 합성 성능 저하** | 중 | 중 | Dirty 영역 최적화, 캐싱 전략, 하드웨어 가속 활용 |
| **선택 영역 복잡도** | 낮음 | 낮음 | Phase 1.5 덕분에 단순화 (Paragraph offset 기반) |
| **방안 C 회귀 버그** | 낮음 | 중 | ADB 자동 테스트, 시각적 검증, 단계별 커밋 |
| **Phase 2 일정 지연** | 낮음 | 중 | 버퍼 1일 확보 (선택 영역 단순화), 작업 우선순위 조정 |
| **손글씨-텍스트 통합 이슈** | 중 | 높음 | 사전 LLD 작성, 명확한 인터페이스 정의, 통합 테스트 |

#### 4.4.2 일정 리스크

**버퍼 전략**:
- 손글씨 모듈: 5일 (여유 없음, LLD 사전 작성으로 완화)
- 렌더링 확장: 3일 (1일 여유, Day 6-8 → Day 6-7 가능)
- 선택 영역: 2일 (Phase 1.5 덕분에 1일 버퍼 확보)
- 방안 C: 0.5일 (통합 테스트와 병행)

**롤백 계획**:
- Git 커밋 단계별 분리 (각 Day마다 커밋)
- 각 Day마다 태그 생성 (phase2-day1, phase2-day2...)
- 문제 발생 시 이전 Day로 복귀
- 중요 마일스톤마다 백업 브랜치 생성

#### 4.4.3 품질 리스크

**완화 전략**:
- ADB 자동 테스트 확장 (손글씨, 레이어, 선택 영역)
- 단위 테스트 커버리지 > 80% 유지
- 통합 테스트 매일 실행
- 성능 프로파일링 도구 활용
- 코드 리뷰 프로세스 강화

---

### 4.5 방안 C: 렌더링 아키텍처 완성 (Day 10, 0.5일)

#### 4.5.1 배경 및 동기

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

#### 4.5.2 방안 C 목표

**목표**: MainEditorView에서 Paint 생성 로직 완전 제거

**완료 조건**:
- [ ] `measureDescentPixel(format: SimpleTextFormat)` 추가 (필요 시)
- [ ] `measureDescentPixel(run: Run)` 오버로드 추가 (필요 시)
- [ ] MainEditorView.createPaintForRun() 메서드 완전 제거
- [ ] 모든 메트릭 계산을 TextRenderer에 위임
- [ ] Paint 객체 생성/관리 로직 제거
- [ ] 아키텍처 검증 (MainEditorView가 Paint를 전혀 생성하지 않음)

#### 4.5.3 기대 효과

**정량적 효과**:
- ✅ Paint 생성 로직 중복 제거
- ✅ 코드 복잡도 감소
- ✅ 유지보수 포인트 감소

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

## 5. Phase 2+ 서식 기능 로드맵 (v0.6 확장)

### 5.1 Text Decorations (Paint 속성)

**Phase 1 완료** (v0.6 기준):
- ✅ Bold (Typeface.BOLD)
- ✅ Italic (Typeface.ITALIC)
- ✅ Underline (Paint.isUnderlineText)
- ✅ Font Size (Small, Normal, Large)
- 🔄 Font Family (Sans Serif, Serif, Monospace) - 구현 중

**Phase 2+ 계획**:

#### 5.1.1 StrikeThru (취소선) - Phase 2+, 1-2시간

**우선순위**: 🔴 높음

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

---

#### 5.1.2 Text Color (텍스트 색상) - Phase 2+, 4-6시간 (NEW)

**우선순위**: 🔴 높음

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
  - 커스텀 색상 선택
  - 최근 사용 색상 저장
- HomeTabView에 ColorPicker 버튼 추가 (1시간)
- EditorViewModel.setTextColor() 구현 (0.5시간)
- JSON 직렬화 지원 (기본 Int 타입이므로 자동)

**예상 시간**: 4-6시간
- 도메인 모델 확장: 0.5시간
- TextRenderer 수정: 0.5시간
- ColorPicker UI: 2-3시간
- 통합 및 테스트: 1시간

**근거**:
- **사용자 요구 매우 높음**: 텍스트 강조, 색상 구분 등 필수 기능
- **구현 복잡도 중간**: ColorPicker UI가 대부분의 시간 소요
- **Paint 속성으로 간단 처리**: `paint.color` 설정만으로 완료
- **Phase 2+에서 가장 높은 우선순위**

**Font Family 설계 보고서 13.2절 근거**:
> "Phase 2 기능 후보: TextColor (텍스트 색상)
> - ColorPicker UI
> - ARGB 값 관리
> - Paint.color 설정
> - 예상 시간: 4-6시간"

---

#### 5.1.3 Background Color (배경 색상) - Phase 2+, 3-4시간

**우선순위**: 🟢 낮음

**구현 방법**:
```kotlin
val bgPaint = Paint().apply {
    color = format.backgroundColor
    style = Paint.Style.FILL
}
canvas.drawRect(x, y, x + width, y + height, bgPaint)
```

**추가 작업**: 별도 Paint 객체로 배경 렌더링

**근거**: 구현 복잡도 중간, 사용 빈도 낮음

---

#### 5.1.4 폰트 크기 세밀화 - Phase 2+, 2-3시간 (NEW)

**우선순위**: 🟡 중간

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

**예상 시간**: 2-3시간

**근거**:
- **구현 매우 간단**: enum 확장 + UI 수정만
- **사용자 요구 중간**: 정밀한 폰트 크기 조정 필요 시
- **기존 시스템과 호환**: Half-points 체계 그대로 사용

**Font Family 설계 보고서 13.2절 근거**:
> "Phase 2 기능 후보: 폰트 크기 세밀화
> - 8pt, 10pt, 12pt, 14pt, 16pt, 18pt, 24pt, 36pt
> - 직접 입력 지원 (EditText)
> - 예상 시간: 2-3시간"

---

#### 5.1.5 커스텀 폰트 지원 - Phase 3+, 12-16시간 (NEW)

**우선순위**: 🟢 낮음 (Phase 3+로 연기)

**구현 계획**:
```kotlin
// FontFamily sealed class로 확장
sealed class FontFamily {
    object SANS_SERIF : FontFamily()
    object SERIF : FontFamily()
    object MONOSPACE : FontFamily()
    data class CUSTOM(val path: String, val name: String) : FontFamily()  // ✅ 추가
}

// Typeface 생성
fun toTypeface(): Typeface {
    return when (this) {
        SANS_SERIF -> Typeface.create("sans-serif", style)
        SERIF -> Typeface.create("serif", style)
        MONOSPACE -> Typeface.create("monospace", style)
        is CUSTOM -> Typeface.createFromFile(path)  // ✅ 파일에서 생성
    }
}
```

**추가 작업**:
- FontFamily enum → sealed class 리팩토링 (2시간)
- .ttf, .otf 파일 불러오기 UI (2시간)
- Typeface.createFromFile() 통합 (1시간)
- 폰트 목록 관리 시스템 (3시간)
- 폰트 미리보기 UI (2시간)
- 저장/불러오기 호환성 (2시간)
- 테스트 및 검증 (2-3시간)

**예상 시간**: 12-16시간

**근거**:
- **구현 복잡도 매우 높음**: 아키텍처 대폭 변경 필요
- **사용자 요구 낮음**: MVP에서는 기본 폰트로 충분
- **Phase 3+로 연기 권장**: 핵심 기능 완성 후 추가

**Font Family 설계 보고서 13.2절 근거**:
> "Phase 2 기능 후보: 커스텀 폰트 지원
> - .ttf, .otf 파일 불러오기
> - Typeface.createFromFile() 사용
> - 폰트 목록 관리
> - 예상 시간: 12-16시간"

---

### 5.2 Paragraph Level 서식 (Phase 3+)

#### 5.2.1 Bullet Points (글머리 기호) - Phase 3+, 12-16시간

**우선순위**: 🔵 매우 낮음

**작업 범위**:
- ParagraphFormat 확장
- 렌더링 시 bullet symbol 추가
- LayoutEngine 수정

---

#### 5.2.2 Line Spacing (줄 간격) - Phase 3+, 6-8시간

**우선순위**: 🔵 매우 낮음

**작업 범위**:
- ParagraphFormat.lineSpacing 필드
- LayoutEngine 수정

---

#### 5.2.3 Indentation (들여쓰기) - Phase 3+, 6-8시간

**우선순위**: 🔵 매우 낮음

**작업 범위**:
- ParagraphFormat.leftIndent, rightIndent 필드
- 렌더링 위치 계산 수정

---

### 5.3 서식 기능 우선순위 매트릭스 (v0.6 확장)

| 기능 | 우선순위 | 예상 시간 | Phase | 근거 |
|------|---------|----------|-------|------|
| **Font Family** | 🔴 매우 높음 | 8시간 | Phase 1 | MVP 필수 기능, 설계 완료 |
| **TextColor** | 🔴 높음 | 4-6시간 | Phase 2+ | 사용자 요구 매우 높음, ColorPicker UI 필요 |
| **StrikeThru** | 🔴 높음 | 1-2시간 | Phase 2+ | Underline과 동일 패턴, 구현 간단 |
| **폰트 크기 세밀화** | 🟡 중간 | 2-3시간 | Phase 2+ | 구현 간단, 사용자 요구 중간 |
| **Background Color** | 🟢 낮음 | 3-4시간 | Phase 2+ | 별도 Paint 필요, 구현 복잡도 중간 |
| **커스텀 폰트** | 🟢 낮음 | 12-16시간 | Phase 3+ | 아키텍처 대폭 변경, 사용자 요구 낮음 |
| **Font Weight** | 🟢 낮음 | 6-8시간 | Phase 3+ | Typeface 시스템 확장 필요 |
| **Bullet Points** | 🔵 매우 낮음 | 12-16시간 | Phase 3+ | Layout 시스템 대폭 수정 필요 |
| **Line Spacing** | 🔵 매우 낮음 | 6-8시간 | Phase 3+ | Layout 시스템 수정 필요 |
| **Indentation** | 🔵 매우 낮음 | 6-8시간 | Phase 3+ | Layout 시스템 수정 필요 |

**Phase 2+ 권장 순서** (Font Family 완료 후):
1. 🔴 **TextColor** (4-6시간) - 사용자 요구 최우선
2. 🔴 **StrikeThru** (1-2시간) - 구현 간단
3. 🟡 **폰트 크기 세밀화** (2-3시간) - 구현 간단, 사용성 향상
4. 🟢 **Background Color** (3-4시간) - 필요 시

---

### 5.4 기술 부채 관리 (NEW)

#### 5.4.1 현재 기술 부채 (Font Family 설계 보고서 13.3절 기반)

**1. Paint 풀링 부재**
- **현상**: 매 렌더링마다 새 Paint 객체 생성
- **영향**: GC 압력 증가, 렌더링 성능 저하 가능성
- **해결 시점**: Phase 2+
- **해결 방안**:
  ```kotlin
  private val paintPool = mutableMapOf<TextFormat, Paint>()

  private fun createPaint(format: TextFormat): Paint {
      return paintPool.getOrPut(format) {
          Paint().apply { /* ... */ }
      }
  }
  ```
- **예상 효과**: Paint 생성 횟수 70-80% 감소, GC 압력 감소, 렌더링 성능 5-10% 향상

---

**2. Typeface 캐싱 부재**
- **현상**: Typeface.create() 호출 빈도 높음
- **영향**: 미미한 오버헤드 (Android 내부 캐싱 존재)
- **해결 시점**: Phase 3+
- **해결 방안**:
  ```kotlin
  private val typefaceCache = mutableMapOf<Pair<FontFamily, Int>, Typeface>()

  private fun getTypeface(family: FontFamily, style: Int): Typeface {
      val key = family to style
      return typefaceCache.getOrPut(key) {
          Typeface.create(family.toAndroidFontFamily(), style)
      }
  }
  ```
- **예상 효과**: GC 압력 50% 감소, 측정 속도 3배 향상

---

**3. Custom Serializer 테스트 부족**
- **현상**: FontFamilySerializer 엣지 케이스 테스트 미비
- **영향**: 기존 문서 호환성 리스크
- **해결 시점**: Phase 2 (Font Family 구현 완료 후)
- **추가 테스트 케이스**:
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
- **예상 시간**: 1-2시간

---

#### 5.4.2 기술 부채 정리 계획

**Phase 2 (Phase 2+ 서식 기능 구현 시)**:
- [ ] Font Family Custom Serializer 테스트 보강 (1-2시간)
- [ ] Paint 풀링 도입 (2-3시간)
  - Object Pool Pattern 구현
  - 성능 측정 및 검증
  - 메모리 프로파일링

**Phase 3+ (텍스트 렌더링 최적화 단계)**:
- [ ] Typeface 캐싱 레이어 추가 (2-3시간)
- [ ] 폰트 메트릭 측정 결과 캐싱 (2-3시간)
- [ ] Paint 풀 크기 최적화 (1시간)
- [ ] 성능 프로파일링 및 튜닝 (2-3시간)

**기술 부채 정리 우선순위**:
1. 🔴 Custom Serializer 테스트 (Phase 2) - 데이터 무결성 최우선
2. 🟡 Paint 풀링 (Phase 2+) - 성능 개선 효과 높음
3. 🟢 Typeface 캐싱 (Phase 3+) - 성능 개선 효과 중간

---

## 6. Phase 3: 전체 기능 (2025-11-06~21)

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

---

## 7. Phase 1.5: 커서 시스템 UX 개선 (선택적)

### 7.1 Phase 1.5 필요성 재평가

**Phase 1.5의 핵심 가치**:
- Run 경계 제거를 통한 사용자 경험 근본 개선
- 코드 복잡도 30% 이상 감소
- 선택 영역 구현 40% 단순화

**Phase 2 준비와의 관계**:
- Phase 1.5 리팩토링의 이점 (Paragraph offset 기반 선택 영역)은 **Phase 2 일정에 이미 반영됨**
- 선택 영역 구현 시간: 8일 → 2일 (단순화 효과 적용)
- Phase 1.5 전체 리팩토링 없이도 단순한 선택 영역 구현 가능

**결론**: **Phase 1.5 전체 리팩토링은 선택적 작업**
- Phase 2 시작 전에 완료할 필요는 없음
- Phase 2 선택 영역 구현 시 필요 시 부분적 적용 가능
- 전체 리팩토링은 Phase 2 완료 후 또는 Phase 3 시작 전 검토

### 7.2 Phase 1.5 상세 내용 (참고)

**Phase 1.5 상세 내용은 MVP-로드맵-v0.4.md의 섹션 4 참조**

---

## 8. 마일스톤 및 체크포인트

### 8.1 주요 마일스톤 (v0.6 갱신)

| 마일스톤 | 날짜 | 상태 | 비고 |
|---------|------|------|------|
| **M1: Phase 1 완료** | 2025-10-15 | 🔄 95% → 100% | Font Family 구현 중 (1일 남음) |
| **M1.5: Phase 2 준비 완료** | 2025-10-18 | 예정 | LLD 작성, 계획 수립, 테스트 인프라 |
| **M2: v0.1 릴리스** | 2025-11-05 | 예정 | 텍스트+손글씨 + 방안 C |
| **M3: v1.0 릴리스** | 2025-11-21 | 예정 | 전체 기능 |

### 8.2 체크포인트

**CP1: Phase 1 완료 (2025-10-15)**
- ✅ 텍스트 입력 가능
- ✅ 기본 서식 적용 가능 (Bold, Italic, Underline, Font Size)
- 🔄 Font Family 구현 (진행 중, 설계 완료)
- ✅ 문서 저장/로드 가능
- ✅ 기본 UI 동작 (95% → 100%)
- ✅ ADB 테스트 인터페이스 구현
- ✅ 렌더링 패턴 가이드라인 확립
- 🔄 12가지 스타일 조합 테스트 (Font Family 완료 후)

**CP2: Phase 2 준비 완료 (2025-10-18)**
- [ ] 손글씨 모듈 LLD 작성 완료
- [ ] 방안 C 상세 작업 계획 완료
- [ ] ADB 테스트 스크립트 확장 완료
- [ ] Phase 2 구현 착수 준비 완료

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

## 9. 리스크 및 완화 전략

### 9.1 주요 리스크 (v0.6 갱신)

| 리스크 | 확률 | 영향 | 완화 전략 | 상태 |
|--------|------|------|-----------|------|
| Font Family 구현 지연 | 낮음 | 낮음 | 8시간 일정 확보, 상세 설계 완료, 5 Phase 구조화 | 진행 중 |
| Font Family 테스트 부족 | 낮음 | 중 | 12가지 스타일 조합 테스트, Custom Serializer 테스트 보강 | 신규 |
| Phase 2 준비 불충분 | 낮음 | 높음 | 3일 전용 준비 기간 확보, LLD 작성 필수화 | 유지 |
| 손글씨 입력 지연 | 중 | 높음 | 프로파일링, Stroke 최적화, 비동기 처리 | 유지 |
| 레이어 합성 성능 저하 | 중 | 중 | Dirty 영역 최적화, 캐싱 전략 | 유지 |
| 선택 영역 복잡도 | 낮음 | 낮음 | Paragraph offset 기반 단순화 | 유지 |
| Phase 2 일정 지연 | 낮음 | 중 | 버퍼 1일 확보, 작업 우선순위 조정 | 유지 |
| 방안 C 기존 기능 회귀 | 낮음 | 중 | ADB 자동 테스트, 시각적 검증, 단계별 커밋 | 유지 |
| .docx 호환성 문제 | 중 | 중 | Phase 3로 연기, MVP는 간소화 버전 | 유지 |

---

## 10. 성공 기준

### 10.1 Phase 1 성공 기준 (v0.6 확장)

**기능적 기준**:
- ✅ 텍스트 입력 및 기본 편집 가능
- ✅ Bold, Italic, Underline 적용 가능
- ✅ 폰트 크기 변경 가능 (Small, Normal, Large)
- 🔄 Font Family 변경 가능 (Sans Serif, Serif, Monospace) - 구현 중
- ✅ 문서 저장 및 불러오기 가능
- ✅ 기본 UI 동작 (95%)

**품질 기준**:
- ✅ 단위 테스트 커버리지 > 80%
- ✅ 통합 테스트 통과
- ✅ 성능 목표 달성 (60fps 이상)
- ✅ ADB 테스트 인터페이스 구현
- 🔄 12가지 스타일 조합 테스트 완료 (Font Family 완료 후)
  - Sans Serif × 4가지 스타일 (Normal, Bold, Italic, Bold+Italic)
  - Serif × 4가지 스타일
  - Monospace × 4가지 스타일

**아키텍처 기준**:
- ✅ Clean Architecture 원칙 준수
- ✅ MVVM 패턴 준수
- ✅ 렌더링 패턴 가이드라인 확립 (Font Variants vs Text Decorations)
- 🔄 Font Family enum 도메인 계층 배치 (구현 중)
- 🔄 Custom Serializer로 기존 문서 호환성 보장 (구현 중)

---

### 10.2 Phase 2 준비 성공 기준

**문서화 기준**:
- [ ] 손글씨 모듈 LLD 작성 완료 (30페이지 이상)
- [ ] 아키텍처 다이어그램 작성 완료
- [ ] 인터페이스 명세 완료
- [ ] 방안 C 작업 계획서 작성 완료

**계획 수립 기준**:
- [ ] 성능 목표 수립 (입력 지연 < 16ms)
- [ ] 테스트 케이스 목록 작성
- [ ] 롤백 절차 문서화
- [ ] Phase 2 일정 상세화 완료

**인프라 기준**:
- [ ] ADB 손글씨 테스트 스크립트 작성
- [ ] 레이어 렌더링 검증 스크립트 작성
- [ ] 성능 측정 도구 준비

---

### 10.3 Phase 2 성공 기준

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

## 11. 결론 및 다음 단계

### 11.1 v0.6 로드맵 핵심 변경사항 요약

1. **Phase 1 Font Family 기능 추가**
   - 3가지 폰트 패밀리 지원 (Sans Serif, Serif, Monospace)
   - 5 Phase 구현 계획 (총 8시간)
   - Bold/Italic 조합 지원
   - 기존 문서 호환성 보장 (Custom Serializer)

2. **Phase 2+ 서식 기능 로드맵 확장**
   - TextColor (텍스트 색상) 추가 - 🔴 최우선 순위 (4-6시간)
   - 폰트 크기 세밀화 추가 - 🟡 중간 우선순위 (2-3시간)
   - 커스텀 폰트 지원 - 🟢 낮은 우선순위, Phase 3+ (12-16시간)

3. **우선순위 매트릭스 체계화**
   - 사용자 요구도, 구현 복잡도, 기술 부채 고려
   - Font Family 완료 후 TextColor가 최우선

4. **기술 부채 섹션 추가**
   - Paint 풀링 부재 (Phase 2+)
   - Typeface 캐싱 부재 (Phase 3+)
   - Custom Serializer 테스트 부족 (Phase 2)
   - 정리 계획 및 예상 효과 명시

5. **Phase 1 성공 기준 확장**
   - 12가지 스타일 조합 테스트 추가
   - 렌더링 패턴 가이드라인 확립
   - Custom Serializer 호환성 검증

6. **Phase 1 완료율 업데이트**
   - 95% → 100% (Font Family 구현 완료 시)

---

### 11.2 Font Family 기능의 전략적 가치

**아키텍처 측면**:
- ✅ **도메인 모델 확장**: FontFamily enum으로 타입 안전성 보장
- ✅ **렌더링 패턴 가이드라인 확립**: Font Variants vs Text Decorations 명확화
- ✅ **확장 가능한 설계**: Phase 3+에서 커스텀 폰트 지원 시 sealed class로 전환 가능
- ✅ **Clean Architecture 준수**: Domain 계층에 enum 배치

**사용자 경험 측면**:
- ✅ **문서 시각적 다양성**: 본문용 고딕, 공식 문서용 명조, 코드용 고정폭
- ✅ **전문적인 문서 작성**: MS Word, Google Docs 수준의 폰트 선택 기능
- ✅ **직관적인 UI**: Spinner 선택으로 간편한 폰트 변경

**기술적 측면**:
- ✅ **Android 시스템 폰트 활용**: 추가 리소스 불필요, 성능 우수
- ✅ **Bold/Italic 자연스러운 조합**: Typeface 스타일 플래그 통합 처리
- ✅ **기존 문서 호환성**: Custom Serializer로 String → Enum 자동 변환

---

### 11.3 Phase 1 → Phase 2 준비 → Phase 2 → Phase 3 연계성

**아키텍처 진화 로드맵**:
```
Phase 1: MVP 텍스트 편집 (2주)
  ↓ (기본 서식 기능 완성)
Phase 1: Underline, Font Family 추가
  ↓ (렌더링 패턴 가이드라인 확립)
  ↓ (12가지 스타일 조합 검증)
Phase 2 준비: LLD 작성, 계획 수립 (3일)
  ↓ (구현 방향 명확화)
Phase 2: 손글씨 + 레이어 합성 (10일)
  ↓ (텍스트+손글씨 통합 완성)
Phase 2 Day 10: 방안 C (0.5일)
  ↓ (Clean Architecture 100% 달성)
Phase 2+: TextColor, StrikeThru 추가
  ↓ (서식 기능 확장)
Phase 2+: Paint 풀링 도입
  ↓ (기술 부채 정리 시작)
Phase 3: 도형/이미지/수식 (12-15일)
  ↓ (전체 기능 완성)
Phase 3+: 텍스트 렌더링 최적화
  ↓ (Paint 캐싱, Typeface 캐싱, 정확한 메트릭)
  ↓ (120Hz 달성)
최종 상태: 완벽한 아키텍처 + 최적 성능 + 풍부한 기능
```

**핵심 가치**:
- **기본 서식 기능**: Phase 1에서 달성 (✅ Bold, Italic, Underline, Font Size, Font Family)
- **사전 준비**: Phase 2 준비에서 달성
- **핵심 통합**: Phase 2에서 달성 (텍스트+손글씨)
- **아키텍처 무결성**: Phase 2 방안 C에서 달성
- **서식 기능 확장**: Phase 2+에서 점진적 달성
- **전체 기능**: Phase 3에서 달성
- **성능 최적화**: Phase 3+에서 달성

---

### 11.4 다음 단계

**즉시 착수** (Phase 1 완료):
1. Font Family 구현 완료 (2025-10-14~15, 1일)
   - [ ] Phase 1: 도메인 계층 (2시간)
     - FontFamily.kt 파일 생성
     - TextFormat, SimpleTextFormat 확장
   - [ ] Phase 2: 렌더링 계층 (1.5시간)
     - TextRenderer.createPaint() 수정
     - Bold/Italic 조합 지원
   - [ ] Phase 3: UI 계층 (2시간)
     - tab_home.xml Spinner 추가
     - HomeTabView, EditorViewModel 수정
   - [ ] Phase 4: 데이터 계층 (1.5시간)
     - FontFamilySerializer 작성
     - 기존 JSON 문서 호환성
   - [ ] Phase 5: 테스트 및 검증 (1시간)
     - 12가지 스타일 조합 시각적 검증
     - 저장/불러오기 사이클 테스트

2. Phase 1 완료 확인 (2025-10-15)
   - [ ] Font Family 구현 완료
   - [ ] 12가지 스타일 조합 테스트
   - [ ] Phase 1 통합 테스트
   - [ ] Phase 1 완료 보고서 작성

**Phase 2 준비** (2025-10-16~18, 3일):
1. Day 1 (2025-10-16)
   - [ ] 손글씨 모듈 LLD 작성 시작 (1부)
   - [ ] ADB 테스트 스크립트 확장 시작 (병행)

2. Day 2 (2025-10-17)
   - [ ] 손글씨 모듈 LLD 작성 완료 (2부)
   - [ ] ADB 테스트 스크립트 확장 계속 (병행)

3. Day 3 (2025-10-18)
   - [ ] 방안 C 상세 작업 계획 수립
   - [ ] ADB 테스트 스크립트 확장 완료 (병행)
   - [ ] Phase 2 준비 완료 보고서 작성

**Phase 2 착수** (2025-10-19, Day 1):
1. [ ] Phase 2 킥오프 미팅
2. [ ] 손글씨 모듈 HandwritingEngine 구현 착수
3. [ ] 일일 스탠드업 시작
4. [ ] 진행 상황 추적 및 보고

---

**문서 종료**

**다음 갱신**: Font Family 구현 완료 후 (v0.7) 또는 Phase 2 준비 완료 후 (v0.7 또는 v0.8)
**예상 갱신일**: 2025-10-15 (Font Family 완료) 또는 2025-10-18 (Phase 2 준비 완료)
