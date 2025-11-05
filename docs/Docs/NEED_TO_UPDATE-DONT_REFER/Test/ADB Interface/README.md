# Docunote ADB Test Interface

ADB를 통한 Docunote 자동 테스트 인터페이스 문서입니다.

## 문서 목록

- **[docunote-adb-test-interface-manual.md](./docunote-adb-test-interface-manual.md)**: 전체 ADB 테스트 인터페이스 매뉴얼

## 주요 기능

### 텍스트 편집 (Phase 1)
- 텍스트 입력, 삭제, 서식 적용
- 커서 이동
- 문서 상태 조회

### 손글씨 입력 (Phase 2)
- 입력 모드 전환 (텍스트 ↔ 손글씨)
- 펜 설정 (타입, 색상, 굵기)
- 스트로크 그리기
- 손글씨 상태 조회

## 빠른 시작

1. Debug APK 설치
2. 앱 실행
3. ADB 명령어 실행

자세한 내용은 [매뉴얼](./docunote-adb-test-interface-manual.md)을 참조하세요.

## 명령어 예시

### 텍스트 입력
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "insert_text" --es text "Hello"
```

### 손글씨 모드 전환
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "set_input_mode" --es mode "HANDWRITING"
```

### 펜 설정
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "set_pen_config" \
  --es penType "PRESSURE_PEN" --es color "#0000FF" --es thickness "3.0"
```

### 스트로크 그리기
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "draw_stroke" \
  --es points '[{"x":100,"y":200,"pressure":1.0},{"x":200,"y":200,"pressure":1.0}]'
```

## 명령어 카테고리

### 텍스트 편집 (13개)
- `insert_text`, `create_paragraph`, `delete_backward`, `delete_forward`
- `apply_bold`, `apply_italic`, `set_font_size`, `set_alignment`
- `move_cursor_left`, `move_cursor_right`, `move_cursor_up`, `move_cursor_down`
- `get_state`

### 손글씨 입력 (5개)
- `set_input_mode`, `set_pen_config`, `draw_stroke`
- `get_handwriting_state`, `switch_to_draw_tab`

## 테스트 시나리오

### 텍스트 편집 시나리오 (7개)
- 시나리오 1: 기본 텍스트 입력 및 서식
- 시나리오 2: Run 자동 병합 검증
- 시나리오 3: 복합 정렬 및 폰트 크기
- 시나리오 4: 커서 이동 및 편집
- 시나리오 5: 삭제 및 병합
- 시나리오 6: 대량 텍스트 입력 성능
- 시나리오 7: 빈 Run 처리

### 손글씨 입력 시나리오 (3개)
- 시나리오 8: 기본 손글씨 입력
- 시나리오 9: 펜 타입 및 색상 변경
- 시나리오 10: 텍스트 + 손글씨 혼합

## 로그 태그

### 텍스트 편집
- `TEST_COMMAND`, `INSERT_TEXT`, `RUN_MERGE`
- `EditorViewModel`, `MainEditorView`

### 손글씨 입력
- `HANDWRITING_INPUT`, `STROKE_ENGINE`, `DRAWING_ELEMENT`

## 관련 문서

- [HLD](/workspaces/Docunote/Docs/HLD/)
- [LLD](/workspaces/Docunote/Docs/LLD/)
- [Worklogs](/workspaces/Docunote/Worklogs/)

## 버전

- **1.0** (2025-10-12): 초기 버전 (텍스트 편집)
- **1.1** (2025-10-14): 손글씨 모듈 추가

## 지원 범위

- **Debug 빌드 전용**: Release 빌드에서는 자동 비활성화
- **앱 실행 필요**: 명령 실행 전 앱이 실행 중이어야 함
- **순차 실행**: 명령은 순차적으로 실행되며, 각 명령 사이에 0.3~0.5초 대기 필요

## 사용 예시

### 기본 워크플로우

```bash
# 1. 앱 실행
adb shell am start -n com.starpiece.docunote/.presentation.ui.EditorActivity
sleep 2

# 2. 텍스트 입력
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "insert_text" --es text "Hello World"
sleep 0.5

# 3. 손글씨 모드 전환
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "set_input_mode" --es mode "HANDWRITING"
sleep 1

# 4. 스트로크 그리기
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "draw_stroke" \
  --es points '[{"x":100,"y":200,"pressure":1.0},{"x":300,"y":200,"pressure":1.0}]'
sleep 1

# 5. 상태 조회
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "get_state"

# 6. 스크린샷
adb shell screencap -p /sdcard/test.png
adb pull /sdcard/test.png ./
adb shell rm /sdcard/test.png
```

## 문의

자세한 사용법, 문제 해결, API 레퍼런스는 [매뉴얼](./docunote-adb-test-interface-manual.md)을 참조하세요.
