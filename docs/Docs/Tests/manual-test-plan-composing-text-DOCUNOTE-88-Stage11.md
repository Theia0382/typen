# Manual Test Plan: Composing Text (한글 입력)

**Issue**: DOCUNOTE-88 Stage 11
**Date**: 2025-11-10
**Purpose**: Phase 5 기능 복구 - Composing Text 기능 검증

## Test Environment

- **Device**: Android Tablet (10+ inches)
- **OS**: Android 12+ (API 31+)
- **IME**: System Korean Keyboard (또는 Gboard 한글 설정)
- **App Build**: Debug APK

## Pre-requisites

1. Emulator/Device에 한글 IME 설치 및 활성화
2. EditorActivity 실행
3. BasicTextField에 포커스 상태

## Test Scenarios

### Scenario 1: 한글 단일 음절 조합

**목적**: 한글 조합 과정이 실시간으로 화면에 표시되는지 확인

**절차**:
1. BasicTextField 터치하여 포커스
2. 한글 키보드 활성화
3. "가" 입력 시도

**예상 동작**:
- 'ㄱ' 입력 시: ComposingTextLayer에 'ㄱ' 표시 (연한 회색)
- 'ㅏ' 추가 시: ComposingTextLayer가 '가'로 업데이트
- Space/Enter 또는 다음 자음 입력 시: '가'가 Document에 확정, ComposingTextLayer 사라짐

**검증**:
- [ ] 'ㄱ' 단계에서 ComposingTextLayer에 'ㄱ' 보임
- [ ] '가' 단계에서 ComposingTextLayer가 '가'로 변경됨
- [ ] 확정 후 ComposingTextLayer 사라지고 TextLayer에 '가' 표시
- [ ] 조합 중 색상이 연한 회색 (alpha=0.6f)
- [ ] 커서 위치가 조합 텍스트 오른쪽에 표시됨

### Scenario 2: 한글 복잡 음절 조합

**목적**: 종성이 포함된 복잡한 한글 조합 확인

**절차**:
1. "갑" 입력 시도

**예상 동작**:
- 'ㄱ' → '가' → '갑' 순서로 ComposingTextLayer 업데이트
- 각 단계에서 실시간 렌더링

**검증**:
- [ ] 'ㄱ' 단계 확인
- [ ] '가' 단계 확인
- [ ] '갑' 단계 확인
- [ ] 확정 후 정확히 '갑' 표시

### Scenario 3: 한글 연속 입력

**목적**: 여러 글자를 연속으로 입력할 때 동작 확인

**절차**:
1. "안녕하세요" 입력

**예상 동작**:
- 각 글자마다 조합 과정 표시
- 이전 글자는 확정되고, 현재 글자만 ComposingTextLayer에 표시

**검증**:
- [ ] 첫 글자('안') 조합 과정 표시
- [ ] '안' 확정 후 '녕' 조합 시작
- [ ] 모든 글자 정확히 입력됨
- [ ] 조합 중인 글자만 연한 색상으로 표시

### Scenario 4: 한글 조합 중단 (ESC/Back)

**목적**: 조합 중 취소 동작 확인

**절차**:
1. "가" 조합 중 ('ㄱ' + 'ㅏ' 단계)
2. ESC 또는 Back 키 입력

**예상 동작**:
- ComposingTextLayer에서 텍스트 사라짐
- Document에 아무것도 추가되지 않음

**검증**:
- [ ] ComposingTextLayer 클리어
- [ ] TextLayer에 변화 없음
- [ ] 커서 위치 유지

### Scenario 5: 한글 조합 중 삭제 (Backspace)

**목적**: 조합 중 Backspace 동작 확인

**절차**:
1. "가" 조합 중 ('ㄱ' + 'ㅏ' 단계)
2. Backspace 키 입력

**예상 동작**:
- '가' → 'ㄱ'로 역조합
- 한 번 더 Backspace 시 완전 삭제

**검증**:
- [ ] Backspace 시 '가' → 'ㄱ' 전환
- [ ] 다시 Backspace 시 ComposingTextLayer 클리어
- [ ] 커서 위치 정확히 업데이트

### Scenario 6: 일본어 히라가나 입력 (선택)

**목적**: 다국어 IME 지원 확인 (일본어 예시)

**절차**:
1. 일본어 키보드로 전환
2. "きゃ" (kya) 입력

**예상 동작**:
- "k" → "ki" → "きゃ" 조합 과정 표시

**검증**:
- [ ] 로마자 입력 중 표시
- [ ] 히라가나 변환 표시
- [ ] 확정 후 정확한 문자 표시

### Scenario 7: 중국어 Pinyin 입력 (선택)

**목적**: 다국어 IME 지원 확인 (중국어 예시)

**절차**:
1. 중국어 키보드로 전환
2. "你好" (ni hao) 입력

**예상 동작**:
- Pinyin 입력 중 로마자 표시
- 후보 선택 후 한자 표시

**검증**:
- [ ] Pinyin 입력 단계 표시
- [ ] 후보 선택 UI 동작
- [ ] 선택 후 한자 정확히 표시

## Performance Tests

### Test 8: 빠른 연속 입력

**절차**:
1. 한글 문장을 빠르게 타이핑 (예: "빠른갈색여우가게으른강아지위로뛰어넘습니다")

**검증**:
- [ ] 모든 조합 과정이 빠짐없이 표시됨
- [ ] 프레임 드롭 없음 (60fps 유지)
- [ ] 최종 텍스트가 정확히 입력됨

### Test 9: 장문 입력

**절차**:
1. 여러 문단에 걸쳐 한글 장문 입력 (100+ 글자)

**검증**:
- [ ] 메모리 누수 없음
- [ ] 렌더링 성능 유지
- [ ] ComposingTextLayer가 정확한 위치에 표시됨

## Edge Cases

### Test 10: 커서 이동 중 조합

**절차**:
1. "안녕" 입력
2. 커서를 '안' 뒤로 이동
3. "녕" 조합 시작

**검증**:
- [ ] ComposingTextLayer가 커서 위치에 표시됨
- [ ] 기존 텍스트에 영향 없음

### Test 11: 선택 영역 중 조합

**절차**:
1. "안녕하세요" 입력
2. "하세요" 선택
3. "감사합니다" 입력 시작

**검증**:
- [ ] 선택 영역이 먼저 삭제됨
- [ ] 새 조합이 정상 진행됨

## Regression Tests

### Test 12: 기존 기능 영향 확인

**절차**:
1. 영문 입력 (Composing 없음)
2. 숫자/특수문자 입력
3. Copy/Paste 동작

**검증**:
- [ ] 영문 입력 정상 동작
- [ ] 숫자/특수문자 정상 동작
- [ ] Copy/Paste 정상 동작
- [ ] 기존 기능에 부작용 없음

## Test Results Template

```
### Test Execution: [Date]

**Tester**: [Name]
**Device**: [Model]
**OS**: [Version]

| Scenario | Status | Notes |
|----------|--------|-------|
| Scenario 1 | ✅ PASS | |
| Scenario 2 | ✅ PASS | |
| ... | | |

**Issues Found**:
1. [Issue description]
2. ...

**Overall Assessment**: [PASS/FAIL/PARTIAL]
```

## Known Limitations

1. **Compose UI Test 제약**: Instrumented Tests로 한글 입력 시뮬레이션 어려움
   - 대안: ADB keyevent 사용 (QWERTY → 한글 매핑)
   - 또는 Manual Test 수행

2. **IME 의존성**: 시스템 IME에 따라 동작이 달라질 수 있음
   - Gboard, Samsung Keyboard 모두 테스트 권장

3. **ADB Test Interface**: Composing Text 상태를 직접 주입 가능
   - `adb shell am broadcast ... --es command "set_composing_text" --es text "가"`
   - 단, IME 없이 상태만 테스트 가능 (실제 키보드 입력 아님)

## Test Automation (Future)

**Unit Tests**: ✅ 완료 (Stage 11)
- `TextInputViewModelTest`: setComposingText() 상태 검증

**Instrumented Tests**: ⚠️ 제한적
- Compose UI Test로 ComposingTextLayer 존재 확인 가능
- 실제 한글 입력 시뮬레이션은 어려움

**ADB Test Interface**: ⚠️ 부분 가능
- Composing Text 상태 주입 가능
- IME 동작은 시뮬레이션 불가

## References

- **LLD**: `/Docs/LLD/Phase5/docunote-lld-phase5-ime-integration-v1.1.md`
- **Unit Tests**: `/app/src/test/java/com/starpiece/docunote/presentation/ui/editor/TextInputViewModelTest.kt`
- **ADB Manual**: `/Docs/docunote-adb-test-interface-manual.md`
