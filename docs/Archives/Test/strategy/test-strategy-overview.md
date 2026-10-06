# Docunote 프로젝트 테스트 전략 종합 문서

**문서 버전**: 1.0
**작성일**: 2025년 10월 14일
**상태**: 승인 대기
**분류**: CRITICAL - 즉시 조치 필요

---

## 문서 개요

본 문서는 Docunote Android 프로젝트의 전체 테스트 전략을 정의한 공식 문서입니다. 현재 테스트 현황, 모듈별 우선순위, 구현 로드맵, 성공 기준을 종합적으로 제시하여 향후 테스트 작업의 가이드라인으로 활용합니다.

---

## Executive Summary

### 현재 상황

Docunote 프로젝트는 **심각한 테스트 부재 상황**에 직면해 있습니다:

- **총 68개 Kotlin 파일** 중 **3개의 테스트 파일**만 존재 (약 4.4%)
- **전체 코드 커버리지 약 8%** (95% 이상의 코드가 미검증)
- **Phase 2 손글씨 모듈 전체**(~2,000 LOC)가 **0% 테스트 커버리지**
- 최근 "터치 입력 문제"는 통합 테스트 부재로 인한 직접적 결과

### 즉시 필요한 조치

**이번 주 (Week 1)**:
- Layout Module 수학적 정확성 검증 (P0 Critical)
- Handwriting Module 입력 처리 테스트 (재발 방지)
- Text Editor 핵심 Unit 테스트

**단기 목표 (2주 내)**:
- 5개 모듈 P0 Critical 테스트 완료
- 코드 커버리지 8% → 50%+

**중기 목표 (1개월 내)**:
- 전체 자동화 테스트 스위트 구축
- CI/CD 파이프라인 통합
- 코드 커버리지 50% → 75%+

### 예상 리소스

- **총 소요 시간**: 6-8주 (1명 풀타임 기준)
- **총 테스트 케이스**: 약 600+ 테스트
- **목표 커버리지**: 75-85%
- **우선순위 순서**: P0(1주) → P1(3주) → P2(2주) → P3(1-2주)

---

## 1. 프로젝트 테스트 현황

### 1.1 전체 파일 통계

```
총 Kotlin 파일: 68개
├─ 구현 파일: 65개
│  ├─ Domain Layer: 20개
│  ├─ Presentation Layer: 30개
│  └─ Data Layer: 15개
└─ 테스트 파일: 3개 (4.4%)
   ├─ CursorMovementIntegrationTest.kt (81 tests)
   ├─ EditOperationsIntegrationTest.kt (통합 테스트)
   └─ ParagraphMappingTest.kt (단위 테스트)
```

### 1.2 모듈별 테스트 커버리지

| 모듈 | 구현 파일 | 테스트 파일 | 커버리지 | 상태 |
|------|----------|-----------|---------|------|
| **Text Editor** | 12개 | 3개 | ~40% | 🟡 부분적 |
| **Handwriting** | 10개 | 0개 | 0% | 🔴 Critical |
| **Rendering** | 6개 | 0개 | 0% | 🔴 Critical |
| **UI Module** | 13개 | 0개 | 0% | 🔴 Critical |
| **Layout** | 5개 | 0개 | 0% | 🔴 Critical |
| **Data/Serialization** | 4개 | 0개 | 0% | 🔴 Critical |
| **전체** | **65개** | **3개** | **~8%** | **🔴 CRITICAL** |

### 1.3 심각성 평가

현재 상태에서는 다음 문제들이 발생할 가능성이 매우 높습니다:

- **회귀 버그**: 최근 터치 입력 문제와 같은 예기치 않은 버그
- **성능 저하**: 120Hz 목표 달성 여부 불명확
- **수학적 오류**: 좌표 변환, 레이아웃 계산 정확성 미검증
- **사용자 경험 품질 저하**: UI 동작 검증 부재
- **유지보수 비용 급증**: 리팩토링 자신감 부재

---

## 2. 모듈별 우선순위 및 목표

### 2.1 Layout Module

**현재 상태**: 0% 테스트 커버리지
**우선순위**: **P0 Critical - 즉시 실행 필수**
**필요 테스트**: 28개 (Unit 15개, Integration 8개, Property-Based 5개)
**예상 소요 시간**: 5-7일
**목표 커버리지**: 0% → 90%

**핵심 테스트 영역**:
- CoordinateSystem 양방향 변환 (8 tests)
- PositionCalculator 히트 테스트 (6 tests)
- LayoutEngine 경계 계산 (4 tests)

**정확도 목표**:
- 양방향 변환 오차: < 0.5 픽셀
- 히트 테스트 정확도: 100%

**권고사항**: Layout Module은 수학적 정확성이 필수적이므로 가장 먼저 테스트를 시작해야 합니다.

### 2.2 Handwriting Module

**현재 상태**: 0% 테스트 커버리지 (~2,000 LOC 미검증)
**우선순위**: **P0 Critical**
**필요 테스트**: 74개 (Unit 35개, Integration 24개, UI 15개)
**예상 소요 시간**: 11-17일
**목표 커버리지**: 0% → 85%

**핵심 테스트 영역**:
- InputSourceFilter (6 tests) - 터치 입력 문제 재발 방지
- VelocitySimulator (6 tests) - 필압 시뮬레이션 정확성
- StrokeEngine (8 tests) - 핵심 도메인 로직
- HandwritingInputHandler (10 tests) - 입력 처리 통합
- HandwritingRenderer (8 tests) - 렌더링 정확성

**특별 고려사항**:
- MotionEvent 시뮬레이션 패턴 확립
- 양방향 직렬화 검증
- 스크린샷 기반 시각적 회귀 테스트

### 2.3 Text Editor Module

**현재 상태**: ~40% 테스트 커버리지 (프로젝트 내 최고)
**우선순위**: P0 (Unit 테스트), P1 (통합 확장)
**필요 테스트**: 210개 (Unit 120개, Integration 50개, UI 30개, ADB 10개)
**예상 소요 시간**: 8일
**목표 커버리지**: 40% → 85%

**핵심 테스트 영역**:
- TextFormatter (30 tests) - 포맷 적용/제거 로직
- Domain Model (40 tests) - Document/Paragraph/Run
- TextEditorViewModel (30 tests) - 상태 관리
- InputHandler (20 tests) - 입력 처리

### 2.4 Rendering Module

**현재 상태**: 0% 테스트 커버리지
**우선순위**: P0 (핵심 렌더링), P1 (성능 검증)
**예상 소요 시간**: 5-8일
**목표 커버리지**: 0% → 85%

**핵심 테스트 영역**:
- RenderingPipeline 전체 플로우
- TextRenderer/HandwritingRenderer 정확성
- 120Hz 성능 벤치마크
- ViewportManager 로직
- 레이어 합성 정확성

**성능 목표**:
- 120Hz 달성률: 95%+
- 60Hz 최소 보장: 99%+
- 프레임 드랍율: <5%
- 캐시 히트율: >80%

### 2.5 UI Module

**현재 상태**: 0% 테스트 커버리지
**우선순위**: P0 (ViewModel), P1 (Component Tests)
**예상 소요 시간**: 2-3주
**목표 커버리지**: 0% → 70%

**핵심 테스트 영역**:
- EditorViewModel 상태 관리 (15+ tests)
- InputHandlerManager 입력 라우팅 (10 tests)
- MainEditorView 터치 이벤트 (8 tests)
- ToolbarPanel 탭 전환 (6 tests)
- 텍스트/손글씨 모드 전환 (8 tests)

---

## 3. 테스트 프레임워크 및 도구

### 3.1 테스트 피라미드

```
           E2E Tests (~10%)
         ──────────────────
        Integration Tests (~30%)
       ────────────────────────────
      Unit Tests (~60%)
     ──────────────────────────────────
```

**분포 목표**:
- Unit Tests: ~360개 (60%)
- Integration Tests: ~180개 (30%)
- E2E/UI Tests: ~60개 (10%)
- **총 약 600개 테스트**

### 3.2 기술 스택

#### JUnit & Kotlin Test
```gradle
testImplementation 'junit:junit:4.13.2'
testImplementation 'org.jetbrains.kotlin:kotlin-test-junit:1.9.0'
testImplementation 'org.mockito:mockito-core:5.3.1'
testImplementation 'org.mockito.kotlin:mockito-kotlin:5.0.0'
```

#### Coroutine & Flow Testing
```gradle
testImplementation 'org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3'
testImplementation 'app.cash.turbine:turbine:1.0.0'
```

#### Android Instrumentation
```gradle
androidTestImplementation 'androidx.test.ext:junit:1.1.5'
androidTestImplementation 'androidx.test:runner:1.5.2'
androidTestImplementation 'androidx.test:rules:1.5.0'
androidTestImplementation 'androidx.test.espresso:espresso-core:3.5.1'
androidTestImplementation 'androidx.test.uiautomator:uiautomator:2.3.0'
```

#### Performance & Visual Testing
```gradle
androidTestImplementation 'androidx.benchmark:benchmark-junit4:1.2.0'
androidTestImplementation 'com.facebook.testing.screenshot:core:0.15.0'
```

#### Property-Based Testing
```gradle
testImplementation 'io.kotest:kotest-runner-junit5:5.6.2'
testImplementation 'io.kotest:kotest-assertions-core:5.6.2'
testImplementation 'io.kotest:kotest-property:5.6.2'
```

### 3.3 CI/CD 통합

GitHub Actions를 통한 자동화된 테스트 실행:

- **Unit Tests**: 모든 push/PR 시 실행 (ubuntu-latest)
- **Instrumentation Tests**: PR 시 에뮬레이터 실행 (macos-latest)
- **Coverage Report**: Codecov 통합
- **병렬 실행**: Matrix Strategy 활용
- **테스트 Sharding**: 여러 에뮬레이터 분산 실행

---

## 4. Phase별 구현 로드맵

### Phase 1: Critical Foundation (1-2주)

**목표**: P0 Critical 테스트 완료, 재발 방지

**Week 1**:
- Day 1-2: Layout Module P0 (18 tests)
- Day 3-4: Handwriting Module P0 (20 tests)
- Day 5: Text Editor Module P0 Part 1 (40 tests)

**Week 2**:
- Day 1-2: Text Editor Module P0 Part 2 (30 tests)
- Day 3-4: Rendering Module P0
- Day 5: UI Module P0 (15 tests)

**Phase 1 성과**:
- ✅ ~120개 P0 테스트 완료
- ✅ 코드 커버리지 8% → 50%+
- ✅ 재발 방지 메커니즘 구축
- ✅ 테스트 인프라 확립

### Phase 2: Integration & High Priority (2-3주)

**목표**: P1 High 테스트 완료, 통합 검증

**Week 3**: Text Editor, Handwriting, UI Integration Tests
**Week 4**: Rendering, Layout Cross-module Integration Tests
**Week 5**: E2E Scenario Tests, ADB Test Extension

**Phase 2 성과**:
- ✅ ~180개 P1 테스트 완료
- ✅ 코드 커버리지 50% → 70%+
- ✅ 주요 사용자 시나리오 검증
- ✅ ADB 자동화 확장

### Phase 3: Performance & Visual (1-2주)

**목표**: P2 Medium 테스트 완료, 성능/시각적 검증

**Week 6**: Rendering Performance Tests (120Hz validation)
**Week 7**: Visual Regression Tests, Property-Based Tests

**Phase 3 성과**:
- ✅ ~150개 P2 테스트 완료
- ✅ 코드 커버리지 70% → 80%+
- ✅ 성능 목표 검증 (120Hz)
- ✅ 시각적 회귀 방지

### Phase 4: Optimization & Polish (1-2주)

**목표**: P3 Low 테스트 완료, CI/CD 최적화

**Week 8**: P3 Low 테스트, Test Suite 최적화, Flaky Test 제거
**Week 9 (Optional)**: Advanced Tests, Debugging Tools, Monitoring

**Phase 4 성과**:
- ✅ ~100개 P3 테스트 완료
- ✅ 코드 커버리지 80% → 85%+
- ✅ CI/CD 파이프라인 안정화
- ✅ 테스트 문서 완성

---

## 5. 성공 기준 및 KPI

### 5.1 정량적 목표

#### 코드 커버리지 진행 상황
```
현재:    8% ████░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░
Phase 1: 50% ████████████████████░░░░░░░░░░░░░░░░░░░░
Phase 2: 70% ████████████████████████████░░░░░░░░░░░░
Phase 3: 80% ████████████████████████████████░░░░░░░░
Phase 4: 85% ██████████████████████████████████░░░░░░
```

#### 테스트 통계 목표

| 메트릭 | 현재 | Phase 1 | Phase 2 | Phase 3 | Phase 4 | 최종 목표 |
|--------|------|---------|---------|---------|---------|----------|
| 총 테스트 수 | 81 | 200+ | 380+ | 530+ | 630+ | **600+** |
| Unit Tests | 1 | 100+ | 220+ | 320+ | 380+ | **360+** |
| Integration Tests | 80 | 80+ | 130+ | 170+ | 200+ | **180+** |
| UI/E2E Tests | 0 | 20+ | 30+ | 40+ | 50+ | **60+** |
| Line Coverage | 8% | 50% | 70% | 80% | 85% | **85%** |
| Branch Coverage | ? | 40% | 55% | 65% | 70% | **70%** |

#### 성능 목표

**테스트 실행 시간**:
- Unit Tests: < 2분
- Integration Tests: < 5분
- E2E Tests: < 10분
- 전체 Suite: < 15분

**렌더링 성능**:
- 120Hz 달성률: 95%+
- 60Hz 최소 보장: 99%+
- 프레임 드랍율: < 5%

**정확도**:
- Layout 양방향 변환 오차: < 0.5 픽셀
- PositionCalculator 히트 테스트: 100% 정확도

### 5.2 정성적 목표

#### 테스트 품질
- Given-When-Then 패턴 일관성
- 명확한 assertion 메시지
- Zero flaky tests
- Fast feedback loop
- Clear test naming

#### 개발자 경험
- IDE 내 빠른 테스트 실행
- 명확한 실패 메시지
- 쉬운 테스트 작성
- 좋은 테스트 문서
- 테스트 템플릿 제공

#### 프로젝트 건강성
- 버그 발견율 증가 (초기)
- 버그 재발율 감소 (장기)
- 리팩토링 자신감 증가
- 코드 리뷰 품질 향상
- 신규 기능 개발 속도 증가

---

## 6. 리스크 및 완화 전략

### 6.1 주요 리스크

| 리스크 | 확률 | 영향 | 심각도 | 완화 전략 |
|--------|------|------|--------|----------|
| Phase 1 지연 | 중간 | 높음 | 🔴 High | 리소스 집중, 범위 조정 |
| MotionEvent Mocking 어려움 | 높음 | 중간 | 🟡 Medium | MotionEvent.obtain() 사용 |
| Flaky Instrumentation Tests | 높음 | 중간 | 🟡 Medium | IdlingResource, retry 로직 |
| CI/CD 실행 시간 증가 | 중간 | 중간 | 🟡 Medium | Robolectric, 병렬 실행 |
| 테스트 유지보수 부담 | 중간 | 중간 | 🟡 Medium | 좋은 패턴, 리팩토링 |

### 6.2 완화 전략 상세

**Phase 1 지연 대응**:
- Layout Module 우선 (수학적 정확성 가장 critical)
- 팀 리소스 Phase 1에 집중 투입
- Daily stand-up으로 진행 상황 모니터링

**MotionEvent Mocking**:
- `MotionEvent.obtain()` 팩토리 메서드 사용
- Custom MotionEvent Builder 유틸리티 작성
- 실제 Instrumentation 테스트 병행

**Flaky Tests 방지**:
- Espresso IdlingResource 적극 활용
- Custom Idling Registry 구현
- Retry 로직 (최대 3회)
- Thread.sleep 절대 금지

**CI/CD 실행 시간 최적화**:
- Robolectric 활용 (JVM에서 실행)
- GitHub Actions Matrix Strategy (병렬 실행)
- 테스트 Sharding (여러 에뮬레이터 분산)
- PR 시 변경 관련 테스트만 실행

---

## 7. 즉시 실행 항목

### Day 1-2: Layout Module P0

**목표**: 수학적 정확성 검증

**작업 항목**:
1. `CoordinateSystemTest.kt` - EMU ↔ Pixel 양방향 변환 (8 tests)
2. `PositionCalculatorTest.kt` - 히트 테스트 정확성 (6 tests)
3. `LayoutEngineTest.kt` - 경계 계산 (4 tests)

**검증 기준**:
- 양방향 변환 오차 < 0.5 픽셀
- 히트 테스트 100% 정확도
- 빌드 성공, 모든 테스트 통과

### Day 3-4: Handwriting Module P0

**목표**: 터치 입력 문제 재발 방지

**작업 항목**:
1. `InputSourceFilterTest.kt` - 스타일러스/터치 감지 (6 tests)
2. `VelocitySimulatorTest.kt` - 속도 → 필압 변환 (6 tests)
3. `StrokeEngineTest.kt` - startStroke/continueStroke/endStroke (8 tests)

**검증 기준**:
- 모든 입력 시나리오 커버
- MotionEvent 시뮬레이션 패턴 확립
- 빌드 성공, 모든 테스트 통과

### Day 5: Text Editor Module P0

**목표**: 핵심 도메인 로직 검증

**작업 항목**:
1. `DocumentTest.kt` - Section 추가/삭제
2. `ParagraphTest.kt` - Run 추가/삭제
3. `RunTest.kt` - TextFormat 적용

**검증 기준**:
- 40개 도메인 모델 테스트 통과
- .docx 호환성 로직 검증

---

## 8. 결론 및 권고사항

### 핵심 메시지

Docunote 프로젝트는 현재 심각한 테스트 부재 상황에 있으며, 즉각적인 조치가 필요합니다.

- 현재 약 95%의 코드가 테스트되지 않음
- 최근 "터치 입력 문제"는 테스트 부재의 직접적 결과
- 수학적 정확성(Layout), 성능 목표(120Hz), 사용자 경험이 위험에 노출됨

### 조치하지 않을 경우의 리스크

- 향후 더 많은 "터치 입력 문제" 유사 버그 발생 가능
- 성능 목표(120Hz) 달성 불가능
- 유지보수 비용 급증
- 사용자 경험 품질 저하
- 프로젝트 신뢰성 하락

### 조치할 경우의 기대 효과

- ✅ 안정적이고 신뢰할 수 있는 코드베이스
- ✅ 빠른 피드백 루프
- ✅ 자신감 있는 리팩토링
- ✅ 높은 코드 품질
- ✅ 탁월한 사용자 경험

### 최종 권고

**이번 주부터 Phase 1 즉시 시작**을 강력히 권고합니다. Layout Module의 수학적 정확성 검증과 Handwriting Module의 재발 방지 테스트는 프로젝트의 기술적 무결성을 보장하는 데 필수적입니다.

---

## 참고 문서

### 모듈별 상세 분석 보고서

각 모듈의 상세한 테스트 갭 분석은 다음 워크로그 문서를 참조하십시오:

- **Text Editor Module**: `Worklogs/20251014/20251014-204514-design-architect-TextEditor모듈-테스트갭분석.md`
- **Handwriting Module**: `Worklogs/20251014/20251014-204226-design-architect-Handwriting모듈-테스트갭분석.md`
- **Rendering Module**: `Worklogs/20251014/20251014-204226-design-architect-Rendering모듈-테스트갭분석.md`
- **UI Module**: `Worklogs/20251014/20251014-204226-design-architect-UI모듈-테스트갭분석.md`
- **Layout Module**: `Worklogs/20251014/20251014-204226-design-architect-Layout모듈-테스트갭분석.md`

### 관련 워크로그

- **종합 보고서**: `Worklogs/20251014/20251014-205152-Claude-전체프로젝트-테스트전략-종합보고서.md`
- **ADB 테스트 결과**: `Worklogs/20251014/20251014-193656-docunote-android-developer-손글씨모듈-ADB테스트-결과보고서.md`
- **터치 입력 디버깅**: `Worklogs/20251014/20251014-194429-docunote-android-developer-손글씨입력문제-디버깅보고서.md`

---

**문서 작성 완료**: 2025년 10월 14일
**다음 단계**: 프로젝트 관리자 검토 및 Phase 1 리소스 할당
