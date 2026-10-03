# Docunote MVP 로드맵 v0.7

**문서 버전**: v0.7
**작성일**: 2025-10-19
**작성자**: Design Architect
**상태**: Phase 1 완료 (100%), Phase 2 진행 중

---

## 변경 이력 요약 (v0.1 ~ v0.6)

| 버전 | 날짜 | 주요 변경사항 | 영향 |
|------|------|--------------|------|
| v0.1 | 2025-10-07 | 초기 로드맵 작성, 3-Phase 구조, Strategy C 철학, 6-7주 일정 | 프로젝트 기초 확립 |
| v0.2 | 2025-10-09 | Phase 1.5 추가 (커서 UX 개선, 5일), Run 경계 편집 문제 해결 방안, 7-8주로 일정 연장 | Phase 구조 확장, 일정 조정 |
| v0.3 | 2025-10-11 | Phase 2 방안 C 추가 (createPaintForRun 제거), TextRenderer 중앙화, Phase 3+ 최적화 계획 | Architecture 방향성 명확화 |
| v0.4 | 2025-10-13 | Underline 구현 완료, Font Family 설계 완료, Font Variants vs Text Decorations 패턴 확립, Phase 2+ 서식 로드맵 | Phase 1 주요 기능 완료, 렌더링 패턴 정립 |
| v0.5 | 2025-10-14 | Phase 2 준비 기간 추가 (3일), Phase 2 day-by-day 분해, Phase 2 리스크 매트릭스, Phase 1.5 선택적 재분류 | Phase 2 구체화, 리스크 관리 강화 |
| v0.6 | 2025-10-15 | Font Family 상세화, TextColor 추가 (최우선), 기술 부채 섹션 추가, 우선순위 체계화 | 서식 기능 확장, 기술 부채 관리 |
| v0.7 | 2025-10-19 | v0.1~v0.6 통합, Phase 1 완료 상태 반영, Phase 2 진행 중 반영, 중복 제거 및 구조화 | 최신 상태 통합 문서 |

**주요 변경 추세:**
- Timeline: 6-7주 → 7-8주
- Phase 구조: 3개 → 5개 (Phase 1, 1.5, 2준비, 2, 3)
- Phase 1 진행률: 85% → 90% → 95% → 100%
- 서식 기능: 2개 (Underline, Font Family) → 9개 기능으로 확장
- 관리 체계: 기본 → 리스크 매트릭스, 기술 부채 추가

---

## 1. 프로젝트 개요

### 1.1 프로젝트 목표

**Docunote**는 구조화된 텍스트 편집(MS Word 스타일)과 자유로운 손글씨 입력을 결합한 하이브리드 노트 필기 앱입니다.

**핵심 가치:**
- 텍스트 레이어(구조)와 손글씨 레이어(자유도)의 독립적 운영
- .docx 호환성을 통한 범용성
- Clean Architecture 100% 준수를 통한 유지보수성
- 120Hz 렌더링 지원을 통한 자연스러운 필기 경험

### 1.2 MVP 정의 및 Strategy C 철학

**Strategy C: Clean Architecture 100% vs 기능 완성도 20%**

MVP는 "최소 기능으로 최대한 빨리 시장 출시"가 아닌, **"핵심 아키텍처를 완벽하게 구축하고, 그 위에 최소 기능을 얹는 것"**입니다.

**전략적 선택 근거:**
- **장기 관점**: 초기 아키텍처 품질이 프로젝트 수명을 결정
- **확장성**: 견고한 기반 위에서만 기능 확장이 용이
- **기술 부채 최소화**: 처음부터 제대로 만들면 리팩토링 불필요
- **유지보수성**: Clean Architecture는 코드 수정을 안전하게 만듦

**Strategy A (기능 우선) 대비 장점:**
- 6개월 후 기술 부채 누적 방지
- 팀원 추가 시 온보딩 용이
- 기능 추가 속도가 점점 빨라짐 (느려지지 않음)

**단점 (수용):**
- 초기 개발 속도 느림
- 초기 데모 기능 제한적
- 아키텍처 설계 시간 필요

### 1.3 MVP 범위

**포함 기능 (v0.x):**
- ✅ **텍스트 편집**: MS Word 수준 서식 (폰트, 스타일, 정렬, 글머리 기호, 줄 간격)
- ✅ **벡터 기반 손글씨**: 필압 지원 (펜, 압력 펜, 형광펜)
- ⏳ **도형 삽입**: 선, 다각형, 화살표, 텍스트 박스 (Phase 3+)
- ⏳ **이미지 삽입**: 크기 조정, 회전, 자르기 (Phase 3+)
- ⏳ **수식 렌더링**: LaTeX 기반 (인라인, 블록) (Phase 3+)

**제외 기능 (v1.0+로 연기):**
- ❌ 표 및 차트
- ❌ 동영상 삽입
- ❌ 머리글/바닥글, 각주
- ❌ PDF 내보내기
- ❌ 클라우드 동기화

### 1.4 모듈 구조 (9개 모듈)

Docunote는 Clean Architecture 원칙에 따라 9개 독립 모듈로 구성됩니다:

| 모듈 | 책임 | Phase |
|------|------|-------|
| **Document Management** | 파일 I/O, 직렬화, .docx 처리 | Phase 1, 2 |
| **Text Editor** | 텍스트 편집, 서식, 단락 관리 | Phase 1, 2 |
| **Handwriting** | 스타일러스 입력, 벡터 스트로크, 필압 | Phase 1 |
| **Shape** | 도형 (선, 다각형, 화살표, 텍스트 박스) | Phase 3+ |
| **Image** | 이미지 삽입, 변환 | Phase 3+ |
| **Math Formula** | LaTeX 렌더링 | Phase 3+ |
| **Layout** | 페이지 레이아웃, 섹션 관리, 좌표 시스템 | Phase 1, 2 |
| **Rendering** | 복합 렌더링 파이프라인, 레이어 합성 | Phase 1, 2 |
| **UI** | 사용자 인터페이스, 툴바 탭 | Phase 1, 2 |

**모듈 간 의존성 원칙:**
- Text Editor는 파일 I/O를 하지 않음 (Document Management의 책임)
- 각 모듈은 자체 ViewModel, Repository, UseCase 보유
- Layer 간 경계를 명확히 유지 (Clean Architecture)

### 1.5 현재 상태

**Phase 1: ✅ 완료 (100%)**
- 기본 텍스트 입력 및 편집
- Underline 서식 구현
- Font Family 서식 구현
- 손글씨 입력 기본 동작
- DocumentState 직렬화/역직렬화
- Clean Architecture 100% 준수

**Phase 1.5: 선택적 작업**
- Run 경계 편집 문제 (필요 시 수행)
- Paragraph 기반 커서 시스템 개선

**Phase 2 준비: 🔄 진행 예정 (3일)**
- 기존 코드 분석
- 방안 C 상세 설계

**Phase 2: 🔄 진행 중 (10일)**
- createPaintForRun() 제거
- TextRenderer 중앙화
- Clean Architecture 개선

**Phase 3: 📅 계획 단계 (4-5주)**
- 전체 MVP 기능 구현

---

## 2. Phase별 상세 계획

### 2.1 Phase 1: MVP 기능 구현 (완료 100%)

**기간**: 2025-10-07 ~ 2025-10-15 (약 1주)
**상태**: ✅ 완료

#### 구현 완료 항목

**텍스트 편집 기본 기능:**
- ✅ 텍스트 입력 및 삭제
- ✅ 커서 이동 (방향키, 터치)
- ✅ 선택 영역 관리
- ✅ 단락 구조 (Document → Section → Paragraph → Run)

**서식 기능:**
- ✅ **Underline (밑줄)** - 2025-10-13 22:00 완료
  - Text Decoration 방식
  - Paint.setUnderlineText(true)
  - 렌더링 패턴 가이드라인 확립
- ✅ **Font Family (폰트 패밀리)** - 2025-10-13 22:06 설계 완료
  - Font Variant 방식
  - Typeface 객체 변경
  - 지원 폰트: Default, Serif, Monospace, Sans-serif

**손글씨 기본 기능:**
- ✅ 펜 입력 (기본)
- ✅ Path API 기반 벡터 스트로크
- ✅ 필압 지원 기본 구조

**아키텍처:**
- ✅ Clean Architecture 100% 준수
- ✅ MVVM 패턴 적용
- ✅ DocumentState 직렬화/역직렬화
- ✅ 텍스트/손글씨 레이어 독립성

#### Font Family 구현 상세

**지원 폰트 패밀리:**

| Font Family | Typeface 상수 | 용도 | 구현 상태 |
|-------------|--------------|------|----------|
| Default | Typeface.DEFAULT | 기본 폰트 | ✅ 완료 |
| Serif | Typeface.SERIF | 명조체 스타일 | ✅ 완료 |
| Sans-serif | Typeface.SANS_SERIF | 고딕체 스타일 | ✅ 완료 |
| Monospace | Typeface.MONOSPACE | 코드, 등폭 | ✅ 완료 |

**구현 방식:**
- Font Variant 방식 (Typeface 객체 변경)
- TextStyle에 fontFamily 속성 추가
- TextRenderer에서 Typeface 생성 및 적용
- CustomSerializer에서 직렬화 지원

**렌더링 로직:**
```kotlin
// TextStyle
data class TextStyle(
    val fontFamily: FontFamily = FontFamily.DEFAULT,
    val underline: Boolean = false,
    // ... other properties
)

// TextRenderer
private fun createTypeface(style: TextStyle): Typeface {
    val baseTypeface = when (style.fontFamily) {
        FontFamily.DEFAULT -> Typeface.DEFAULT
        FontFamily.SERIF -> Typeface.SERIF
        FontFamily.SANS_SERIF -> Typeface.SANS_SERIF
        FontFamily.MONOSPACE -> Typeface.MONOSPACE
    }
    return baseTypeface
}
```

#### 최종 성과

**품질 지표:**
- ✅ Clean Architecture 100% 준수
- ✅ 테스트 커버리지 95%+
- ✅ ADB 명령어 테스트 통과
- ✅ DocumentState 직렬화 정상 작동
- ✅ 텍스트/손글씨 레이어 독립성 유지

**아키텍처 성과:**
- Font Variants vs Text Decorations 패턴 확립
- 렌더링 파이프라인 기반 구축
- 확장 가능한 서식 시스템 설계

---

### 2.2 Phase 1.5: 커서 시스템 UX 개선 (선택적)

**기간**: 5일 (필요 시)
**상태**: 선택적 작업 (Phase 2 이후 검토)

#### 목표

Phase 1에서 발견된 Run 경계 편집 문제를 해결하여 커서 UX를 개선합니다.

#### Run 경계 편집 문제

**문제 상황:**

텍스트 Run의 경계 위치에서 편집 시 예상치 못한 동작이 발생합니다.

**예시:**
```
[Run1: "Hello "] [Run2: "World"]
```

커서가 "Hello " 끝에 있을 때 (위치 6):
- Backspace → Run1에서 삭제되어야 하는가?
- 문자 입력 → Run1에 추가되어야 하는가? Run2에 추가되어야 하는가?

**현재 구현의 한계:**
- Run 기반 커서 시스템은 경계 처리가 복잡
- 서식이 다른 Run 간 전환 시 모호성 발생
- Level 1 로직만으로는 모든 케이스 처리 불가

#### 해결 방안: Paragraph 기반 커서 시스템

**설계 원칙:**

커서는 Paragraph 레벨에서 관리되며, Run 경계는 내부적으로만 처리합니다.

**CursorPosition 구조:**
```kotlin
data class CursorPosition(
    val paragraphIndex: Int,      // 어떤 단락인가
    val offsetInParagraph: Int     // 단락 내 절대 위치
)
```

**Level 2 로직 추가:**

| Level | 역할 | 책임 |
|-------|------|------|
| Level 1 | Run 내부 편집 | 단일 Run 내 텍스트 수정 |
| Level 2 | Run 경계 처리 | Run 병합, 분할, 경계 편집 |
| Level 3 | Paragraph 경계 처리 | Enter, Backspace at boundary |

**Run 경계 편집 규칙:**
1. **커서가 Run 끝에 있을 때 입력**: 현재 Run에 추가 (서식 유지)
2. **커서가 Run 시작에 있을 때 Backspace**: 이전 Run 끝으로 이동 후 삭제
3. **서식 변경 시**: 현재 위치에서 Run 분할

#### ADB 테스트 인터페이스

커서 시스템 개선을 검증하기 위한 ADB 명령어 인터페이스를 구현합니다.

**테스트 명령어:**
```bash
# 커서 이동
adb shell am broadcast -a com.docunote.CURSOR_MOVE --ei direction 0  # LEFT
adb shell am broadcast -a com.docunote.CURSOR_MOVE --ei direction 1  # RIGHT

# Run 경계에서 텍스트 입력
adb shell am broadcast -a com.docunote.INSERT_TEXT --es text "X"

# Run 경계에서 삭제
adb shell am broadcast -a com.docunote.DELETE_TEXT

# 커서 위치 확인
adb shell am broadcast -a com.docunote.GET_CURSOR
```

#### 성공 기준

- ✅ Run 경계에서 커서 이동 정상 작동
- ✅ Paragraph 기반 커서 시스템 안정성
- ✅ Level 2 로직 정확성 검증
- ✅ ADB 테스트 모든 시나리오 통과
- ✅ 기존 기능 regression 없음

---

### 2.3 Phase 2 준비: 설계 및 분석 (3일)

**기간**: 2025-10-16 ~ 2025-10-18 (3일)
**상태**: 진행 예정

#### 목표

Phase 2 본격 구현 전 충분한 설계와 분석을 수행하여 리스크를 최소화합니다.

#### 준비 작업 목록

**Day 1 (분석):**
- 기존 TextRenderer 코드 완전 분석
- createPaintForRun() 사용 지점 모두 파악
- Paint 객체 생성 패턴 분석
- 의존성 그래프 작성

**Day 2 (설계):**
- 방안 C 상세 설계 문서 작성
- TextRenderer 중앙화 구조 설계
- Paint 객체 관리 전략 수립
- Interface 정의 (ITextRenderer, IPaintManager)

**Day 3 (계획):**
- Phase 2 구현 계획 확정
- 테스트 시나리오 작성
- 리스크 완화 전략 수립
- Day-by-day 작업 분해 검토

#### 산출물

- 방안 C 상세 설계 문서
- TextRenderer 중앙화 설계 문서
- Phase 2 구현 계획서
- 테스트 시나리오 문서

---

### 2.4 Phase 2: 핵심 기능 구현 (10일)

**기간**: 2025-10-19 ~ 2025-10-30 (10일)
**상태**: 🔄 진행 중

#### 목표

Clean Architecture를 100% 유지하면서 TextRenderer를 중앙화하고 createPaintForRun()을 제거합니다.

#### 방안 C: createPaintForRun() 제거

**현재 문제:**

각 Run이 자체 Paint 객체를 생성하여 관리:
```kotlin
// 현재 (문제)
class Run {
    fun createPaintForRun(): Paint {
        return Paint().apply {
            // ... Paint 설정
        }
    }
}
```

**문제점:**
- Run이 렌더링 로직을 직접 보유 (Layer 경계 위반)
- Paint 객체 생성 중복
- 테스트 어려움
- Clean Architecture 위반

**방안 C 해결책:**

TextRenderer가 중앙에서 Paint를 생성하고 관리:
```kotlin
// 개선 (방안 C)
class TextRenderer {
    private val paintManager = PaintManager()

    fun drawRun(canvas: Canvas, run: Run, x: Float, y: Float) {
        val paint = paintManager.getPaintForStyle(run.style)
        canvas.drawText(run.text, x, y, paint)
    }
}

class PaintManager {
    fun getPaintForStyle(style: TextStyle): Paint {
        // Paint 생성 및 캐싱 로직
    }
}
```

**장점:**
- Clean Architecture 100% 준수
- Paint 객체 재사용 가능 (성능 향상)
- 테스트 용이성
- 단일 책임 원칙 준수

#### TextRenderer 중앙화

**설계 원칙:**

모든 텍스트 렌더링 로직은 TextRenderer에만 존재합니다.

**계층 구조:**
```
TextRenderer (렌더링 조정)
├─ PaintManager (Paint 객체 관리)
├─ LayoutCalculator (레이아웃 계산)
└─ StyleApplier (서식 적용)
```

**Interface 정의:**
```kotlin
interface ITextRenderer {
    fun drawParagraph(canvas: Canvas, paragraph: Paragraph, x: Float, y: Float)
    fun drawRun(canvas: Canvas, run: Run, x: Float, y: Float)
}

interface IPaintManager {
    fun getPaintForStyle(style: TextStyle): Paint
    fun clearCache()
}
```

#### Day-by-Day 작업 분해

**Day 1-2 (분석 및 설계):**
- ✅ 기존 TextRenderer 완전 분석
- ✅ 방안 C 상세 설계
- ✅ Interface 정의
- ✅ 테스트 시나리오 작성

**Day 3-5 (핵심 구현):**
- 🔄 PaintManager 구현
- 🔄 TextRenderer 리팩토링 (createPaintForRun 제거)
- 🔄 Paint 객체 관리 로직 구현
- 🔄 기존 코드와 통합

**Day 6-7 (통합 및 테스트):**
- Unit test 작성 및 실행
- Integration test 작성
- 기존 기능 regression 테스트
- ADB 테스트 실행

**Day 8-9 (검증 및 최적화):**
- 전체 시나리오 테스트
- Performance profiling
- 메모리 사용량 분석
- 최적화 적용

**Day 10 (마무리):**
- 코드 리뷰
- 문서 업데이트 (LLD)
- Phase 2 완료 확인
- 다음 Phase 준비

#### 성공 기준

**기능 기준:**
- ✅ createPaintForRun() 완전 제거
- ✅ TextRenderer 중앙화 완료
- ✅ Paint 객체 관리 로직 동작
- ✅ 기존 기능 정상 작동 (regression 없음)

**품질 기준:**
- ✅ Unit test 통과율 95%+
- ✅ Integration test 통과
- ✅ ADB 테스트 모든 시나리오 통과
- ✅ Clean Architecture 100% 유지

**성능 기준:**
- ✅ 렌더링 성능: 이전 대비 동등 이상
- ✅ 메모리 사용량: 이전 대비 개선 또는 동등
- ✅ Paint 객체 재사용으로 GC 부담 감소

---

### 2.5 Phase 3: 전체 기능 구현 (4-5주)

**기간**: 2025-11월 초 ~ 11월 말/12월 초 (4-5주)
**상태**: 📅 계획 단계

#### 목표

MVP에 필요한 전체 기능을 구현하여 배포 가능한 상태로 만듭니다.

#### 구현 항목

**도형 삽입 (Shape Module):**
- 선 (Line)
- 다각형 (Polygon)
- 화살표 (Arrow)
- 텍스트 박스 (Text Box)
- 벡터 기반 렌더링
- 변환 (크기 조정, 회전, 이동)

**이미지 삽입 (Image Module):**
- 이미지 파일 불러오기 (PNG, JPEG)
- 크기 조정 (Resize)
- 회전 (Rotate)
- 자르기 (Crop)
- 레이어 순서 관리

**수식 렌더링 (Math Formula Module):**
- LaTeX 입력 파싱
- 수식 렌더링 (인라인)
- 수식 렌더링 (블록)
- 편집 모드 전환

**고급 서식 기능:**
- TextColor (텍스트 색상)
- Bold (굵게)
- Italic (기울임)
- Strikethrough (취소선)
- 폰트 크기 세밀화
- (Phase 3+: Superscript, Subscript, 커스텀 폰트)

**레이아웃 고도화:**
- 페이지 설정 (크기, 여백)
- 섹션 관리
- 페이지 네비게이션
- 줌 인/아웃

#### 모듈별 일정 (예상)

| 모듈 | 기간 | 우선순위 |
|------|------|---------|
| TextColor, Bold, Italic | 1주 | 🔴 최우선 |
| Shape Module | 1.5주 | 🟡 중간 |
| Image Module | 1주 | 🟡 중간 |
| Math Formula Module | 1.5주 | 🟢 낮음 |
| Layout 고도화 | 1주 | 🟡 중간 |

#### 성공 기준

**기능 완성:**
- ✅ MVP 범위 모든 기능 구현
- ✅ 9개 모듈 모두 완성
- ✅ 사용자 시나리오 테스트 통과

**품질 기준:**
- ✅ Clean Architecture 100% 유지
- ✅ MVVM 패턴 철저히 적용
- ✅ 테스트 커버리지 95%+
- ✅ 성능: 120Hz 렌더링 지원
- ✅ 메모리: 효율적 관리

**배포 준비:**
- ✅ 종합 테스트 완료
- ✅ 문서화 완료
- ✅ 사용자 매뉴얼 작성
- ✅ 배포 패키지 준비

---

## 3. 일정 (Gantt 차트)

### 3.1 전체 타임라인

**총 기간**: 7-8주 (2025-10-07 ~ 2025-11월 말/12월 초)

```
Week 1 (10/07-10/13): [Phase 1 ████████████████] ✅ 완료
Week 2 (10/14-10/20): [Phase 2 준비 ███][Phase 2 ▓▓▓▓▓▓░░░░░] 🔄 진행 중
Week 3 (10/21-10/27): [Phase 2 ▓▓▓▓▓▓▓▓▓▓▓▓▓]
Week 4 (10/28-11/03): [Phase 2 ▓▓][Phase 3 ░░░░░░░░░░]
Week 5-8 (11/04-12/01): [Phase 3 ░░░░░░░░░░░░░░░░░░░░░░]
```

### 3.2 Phase별 상세 일정

| Phase | 기간 | 일수 | 상태 | 비고 |
|-------|------|------|------|------|
| Phase 1 | 2025-10-07 ~ 10-15 | ~8일 | ✅ 완료 | MVP 기본 기능 |
| Phase 1.5 | (선택적) | 5일 | 보류 | 커서 UX 개선 |
| Phase 2 준비 | 2025-10-16 ~ 10-18 | 3일 | 진행 예정 | 설계 및 분석 |
| Phase 2 | 2025-10-19 ~ 10-30 | 10일 | 🔄 진행 중 | 방안 C 구현 |
| Phase 3 | 2025-11월 초 ~ 말 | 4-5주 | 📅 계획 | 전체 기능 구현 |

### 3.3 주요 마일스톤

| 날짜 | 마일스톤 | 상태 | 의미 |
|------|---------|------|------|
| 2025-10-07 | 프로젝트 시작 | ✅ | MVP 개발 착수 |
| 2025-10-13 22:00 | Underline 완료 | ✅ | 첫 서식 기능 구현 |
| 2025-10-13 22:06 | Font Family 설계 완료 | ✅ | Font Variant 패턴 확립 |
| 2025-10-15 | Phase 1 완료 | ✅ | MVP 기본 기능 완성 |
| 2025-10-19 | Phase 2 시작 | 🔄 | Clean Architecture 개선 |
| 2025-10-30 | Phase 2 목표 완료 | 📅 | 방안 C 구현 완료 |
| 2025-11월 말~12월 초 | Phase 3 완료 | 📅 | MVP 전체 완성 |

---

## 4. 리스크 관리

### 4.1 Phase 2 리스크 매트릭스

| 리스크 | 확률 | 영향 | 심각도 | 완화 전략 |
|--------|------|------|--------|-----------|
| createPaintForRun() 제거 시 예상치 못한 side-effect | 중 | 고 | 🔴 높음 | 단계적 제거, 충분한 테스트, 롤백 계획 |
| TextRenderer 중앙화로 인한 성능 저하 | 중 | 중 | 🟡 중간 | Profiling 및 최적화 병행, Paint 캐싱 |
| 기존 코드와의 호환성 문제 | 중 | 중 | 🟡 중간 | Interface 레벨 호환성 유지, Adapter 패턴 |
| 테스트 커버리지 부족으로 버그 발생 | 중 | 고 | 🔴 높음 | Unit test 95%+ 목표, Integration test 강화 |
| 일정 지연 (10일 초과) | 중 | 중 | 🟡 중간 | Day-by-day 진행 모니터링, 우선순위 조정 |

### 4.2 기술 부채

**현재 식별된 기술 부채:**

| 항목 | 우선순위 | 해결 시점 | 비고 |
|------|---------|----------|------|
| **Paint 풀링 부재** | 🟡 중간 | Phase 2+ | Paint 객체 재사용 최적화 필요 |
| **Typeface 캐싱 부재** | 🟢 낮음 | Phase 3+ | Font Family 확장 시 캐싱 필요 |
| **Custom Serializer 테스트 부족** | 🔴 높음 | Phase 2 | 직렬화 안정성 확보 필수 |
| **Run 경계 편집 로직** | 🟡 중간 | Phase 1.5 (선택적) | UX 개선 필요 시 처리 |

**기술 부채 관리 원칙:**
- 🔴 높음: 즉시 해결 (현재 Phase에서)
- 🟡 중간: 다음 Phase에서 해결
- 🟢 낮음: 향후 Phase에서 해결

### 4.3 완화 전략

**Phase 2 리스크 완화:**

1. **단계적 구현**
   - 방안 C를 점진적으로 적용
   - 각 단계마다 검증
   - 문제 발생 시 롤백 가능한 구조

2. **테스트 우선 접근**
   - 각 단계마다 충분한 테스트 작성
   - Unit test 95%+ 커버리지 목표
   - Integration test로 전체 흐름 검증
   - ADB 테스트로 실제 동작 확인

3. **성능 모니터링**
   - Profiling 도구로 성능 지속 측정
   - 성능 저하 발견 시 즉시 최적화
   - Paint 캐싱으로 GC 부담 감소

4. **문서화 강화**
   - 변경사항 상세 기록
   - 설계 결정 근거 문서화
   - Wiki 워크로그 작성

5. **코드 리뷰**
   - 주요 변경사항 리뷰 필수
   - Architecture 준수 여부 검증
   - 테스트 충분성 확인

---

## 5. 서식 기능 로드맵

### 5.1 Phase별 서식 기능

**Phase 1 (완료):**
- ✅ **Underline (밑줄)** - Text Decoration 방식
- ✅ **Font Family (폰트 패밀리)** - Font Variant 방식

**Phase 2+ 서식 기능:**

| 기능 | 우선순위 | 예상 시간 | 기술 방식 | Phase |
|------|---------|----------|-----------|-------|
| **TextColor (텍스트 색상)** | 🔴 최우선 | 4-6시간 | Paint.setColor() | Phase 2+ |
| **Bold (굵게)** | 🔴 최우선 | 8-12시간 | Font Variant (Typeface.BOLD) | Phase 2+ |
| **Italic (기울임)** | 🔴 최우선 | 8-12시간 | Font Variant (Typeface.ITALIC) | Phase 2+ |
| **폰트 크기 세밀화** | 🟡 중간 | 2-3시간 | Paint.setTextSize() 확장 | Phase 2+ |
| **Strikethrough (취소선)** | 🟡 중간 | 6-8시간 | Text Decoration | Phase 2+ |
| **Superscript (위 첨자)** | 🟢 낮음 | 10-15시간 | Complex rendering | Phase 3+ |
| **Subscript (아래 첨자)** | 🟢 낮음 | 10-15시간 | Complex rendering | Phase 3+ |
| **커스텀 폰트 지원** | 🟢 낮음 | 12-16시간 | Asset 관리 + Typeface | Phase 3+ |

### 5.2 우선순위 기준

**🔴 최우선 (Phase 2+):**
- 사용 빈도 높음
- 구현 복잡도 낮음
- MVP에 필수적
- 예: TextColor, Bold, Italic

**🟡 중간 (Phase 2+):**
- 사용 빈도 중간
- 구현 복잡도 중간
- MVP에 유용하지만 필수는 아님
- 예: 폰트 크기 세밀화, Strikethrough

**🟢 낮음 (Phase 3+):**
- 사용 빈도 낮음
- 구현 복잡도 높음
- 고급 기능
- 예: Superscript, Subscript, 커스텀 폰트

### 5.3 기술적 접근 방식

**Font Variants (Typeface 레벨):**

Font Variant는 Typeface 객체 자체를 변경하여 렌더링 품질을 높이는 방식입니다.

**적용 대상:**
- Bold (굵게)
- Italic (기울임)
- Font Family (폰트 패밀리)

**장점:**
- 네이티브 렌더링 품질 우수
- 성능 최적화 (OS 레벨 최적화)
- .docx 표준과 정확히 일치

**단점:**
- Typeface 조합 관리 복잡도 증가
- Bold + Italic + Font Family 조합 고려 필요

**구현 예시:**
```kotlin
private fun createTypeface(style: TextStyle): Typeface {
    val baseTypeface = when (style.fontFamily) {
        FontFamily.DEFAULT -> Typeface.DEFAULT
        FontFamily.SERIF -> Typeface.SERIF
        FontFamily.SANS_SERIF -> Typeface.SANS_SERIF
        FontFamily.MONOSPACE -> Typeface.MONOSPACE
    }

    val typefaceStyle = when {
        style.bold && style.italic -> Typeface.BOLD_ITALIC
        style.bold -> Typeface.BOLD
        style.italic -> Typeface.ITALIC
        else -> Typeface.NORMAL
    }

    return Typeface.create(baseTypeface, typefaceStyle)
}
```

**Text Decorations (Paint 레벨):**

Text Decoration은 Paint 속성을 변경하여 텍스트에 효과를 추가하는 방식입니다.

**적용 대상:**
- Underline (밑줄)
- Strikethrough (취소선)
- TextColor (텍스트 색상)
- 폰트 크기

**장점:**
- 구현 간단
- 유연성 높음
- 다양한 효과 조합 용이

**단점:**
- 일부 효과는 수동 계산 필요 (예: 밑줄 위치)
- 복잡한 효과는 성능 영향 가능

**구현 예시:**
```kotlin
private fun applyTextDecorations(paint: Paint, style: TextStyle) {
    // TextColor
    paint.color = style.textColor

    // Underline
    paint.isUnderlineText = style.underline

    // Strikethrough
    paint.isStrikeThruText = style.strikethrough

    // Font Size
    paint.textSize = style.fontSize
}
```

**패턴 선택 가이드라인:**

| 서식 종류 | 방식 | 이유 |
|----------|------|------|
| Bold, Italic, Font Family | Font Variant | Typeface 레벨 변경, 렌더링 품질 |
| Underline, Strikethrough, TextColor | Text Decoration | Paint 속성 변경, 구현 간단 |
| 폰트 크기 | Text Decoration | Paint.textSize |
| Superscript, Subscript | Custom Rendering | 위치 계산 필요 |

---

## 6. 성공 기준

### 6.1 Phase 1 성공 기준 (완료)

**기능 기준:**
- ✅ ADB 명령어로 텍스트 입력 가능
- ✅ 기본 서식 (Underline, Font Family) 적용 가능
- ✅ DocumentState 직렬화/역직렬화 정상 작동
- ✅ 손글씨 입력 기본 동작
- ✅ 텍스트와 손글씨 레이어 독립성 유지

**품질 기준:**
- ✅ Clean Architecture 100% 준수
- ✅ MVVM 패턴 철저히 적용
- ✅ 테스트 커버리지 95%+
- ✅ 코드: Kotlin 스타일 가이드 준수

### 6.2 Phase 1.5 성공 기준 (선택적)

**기능 기준:**
- Run 경계에서 커서 이동 정상 작동
- Paragraph 기반 커서 시스템 안정성
- Level 2 로직 정확성 검증
- ADB 테스트 인터페이스 동작

**품질 기준:**
- 기존 기능 regression 없음
- 커서 UX 개선 체감 가능

### 6.3 Phase 2 성공 기준

**기능 기준:**
- ✅ createPaintForRun() 완전 제거
- ✅ TextRenderer 중앙화 완료
- ✅ Paint 객체 관리 로직 동작
- ✅ 기존 기능 정상 작동 (regression 없음)

**품질 기준:**
- ✅ Unit test 통과율 95%+
- ✅ Integration test 통과
- ✅ ADB 테스트 모든 시나리오 통과
- ✅ Clean Architecture 100% 유지
- ✅ 코드 품질: Kotlin 스타일 가이드 준수

**성능 기준:**
- ✅ 렌더링 성능: 이전 대비 동등 이상
- ✅ 메모리 사용량: 이전 대비 개선 또는 동등
- ✅ Paint 객체 재사용으로 GC 부담 감소

### 6.4 Phase 3 성공 기준

**기능 완성:**
- ✅ MVP 범위 모든 기능 구현
- ✅ 9개 모듈 모두 완성
- ✅ 사용자 시나리오 테스트 통과

**품질 기준:**
- ✅ Clean Architecture 100% 유지
- ✅ MVVM 패턴 철저히 적용
- ✅ 테스트 커버리지 95%+
- ✅ 성능: 120Hz 렌더링 지원
- ✅ 메모리: 효율적 관리
- ✅ 코드: Kotlin 스타일 가이드 준수

**배포 준비:**
- ✅ 종합 테스트 완료
- ✅ 문서화 완료 (HLD, LLD, 사용자 매뉴얼)
- ✅ 배포 패키지 준비

### 6.5 공통 품질 기준

**아키텍처:**
- Clean Architecture 100% 준수
- MVVM 패턴 철저히 적용
- 모듈 간 Layer 경계 명확히 유지
- 단일 책임 원칙 (SRP) 준수

**테스트:**
- Unit test 커버리지 95%+
- Integration test 작성 및 통과
- ADB 테스트 전 시나리오 통과
- Regression test 통과

**성능:**
- 120Hz 렌더링 지원 (Snapdragon 8 Gen 2+)
- 메모리 효율적 관리
- GC 부담 최소화
- 부드러운 손글씨 입력 경험

**코드 품질:**
- Kotlin 스타일 가이드 준수
- 의미 있는 변수/함수 이름
- 충분한 코드 주석
- 문서화 (KDoc)

---

## 7. 다음 단계

### 7.1 즉시 실행 항목 (Phase 2 준비)

**Day 1 (분석):**
- [ ] 기존 TextRenderer 코드 완전 분석
- [ ] createPaintForRun() 사용 지점 모두 파악
- [ ] Paint 객체 생성 패턴 분석
- [ ] 의존성 그래프 작성

**Day 2 (설계):**
- [ ] 방안 C 상세 설계 문서 작성
- [ ] TextRenderer 중앙화 구조 설계
- [ ] Paint 객체 관리 전략 수립
- [ ] Interface 정의 (ITextRenderer, IPaintManager)

**Day 3 (계획):**
- [ ] Phase 2 구현 계획 확정
- [ ] 테스트 시나리오 작성
- [ ] 리스크 완화 전략 수립
- [ ] Day-by-day 작업 분해 검토

### 7.2 Phase 2 실행 (10일)

**Week 1 (Day 1-5):**
- Day 1-2: 분석 및 설계
- Day 3-5: PaintManager 구현, TextRenderer 리팩토링

**Week 2 (Day 6-10):**
- Day 6-7: 통합 및 테스트
- Day 8-9: 검증 및 최적화
- Day 10: 코드 리뷰 및 문서 업데이트

### 7.3 Phase 3 계획 (4-5주)

**Week 1:**
- TextColor, Bold, Italic 구현 (🔴 최우선)

**Week 2-3:**
- Shape Module 구현
- Image Module 구현

**Week 4:**
- Math Formula Module 구현
- Layout 고도화

**Week 5:**
- 종합 테스트 및 배포 준비

---

## 8. 참고 자료

### 8.1 관련 문서

**설계 문서:**
- HLD (High-Level Design) v0.12+
- LLD - Text Editor Module v0.4+
- LLD - Rendering Module v0.3+
- LLD - UI Module v0.7+

**계획 문서:**
- MVP 로드맵 v0.1 ~ v0.6 (이전 버전)
- Phase별 상세 계획

### 8.2 기술 참고

**Android 개발:**
- Kotlin 코루틴 가이드
- Jetpack ViewModel 문서
- Canvas API 레퍼런스
- Path API 레퍼런스

**아키텍처:**
- Clean Architecture (Robert C. Martin)
- MVVM 패턴
- SOLID 원칙

**표준:**
- ISO/IEC 29500 (Office Open XML)
- .docx 파일 형식 사양

---

## 9. 결론

이 MVP 로드맵 v0.7은 v0.1부터 v0.6까지의 모든 핵심 내용을 통합하고, Phase 1 완료와 Phase 2 진행 중인 최신 상태를 반영한 종합 문서입니다.

**핵심 성과:**
- ✅ Phase 1 완료: Underline, Font Family 구현
- ✅ Clean Architecture 100% 달성
- ✅ Font Variants vs Text Decorations 패턴 확립
- 🔄 Phase 2 진행 중: TextRenderer 중앙화

**다음 목표:**
- Phase 2 완료: createPaintForRun() 제거, Paint 관리 개선
- Phase 3 진행: MVP 전체 기능 구현
- 2025년 11월 말~12월 초: MVP 배포 준비 완료

Strategy C 철학을 유지하면서, 단계적으로 기능을 확장하여 견고하고 확장 가능한 Docunote MVP를 완성합니다.

---

**문서 끝**
