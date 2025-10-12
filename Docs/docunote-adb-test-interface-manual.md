# Docunote ADB 테스트 인터페이스 매뉴얼

**문서 버전**: 1.0
**작성일**: 2025-10-12
**대상**: 개발자, QA 엔지니어, 자동화 테스터

---

## 1. 개요

### 1.1 목적

Docunote ADB 테스트 인터페이스는 Android Debug Bridge(ADB)를 통해 Docunote 앱을 프로그래밍 방식으로 제어하고 테스트할 수 있는 자동화 인터페이스입니다.

**주요 기능**:
- 텍스트 편집 작업 자동화 (입력, 삭제, 서식 적용)
- 커서 이동 및 문서 네비게이션
- 내부 상태 조회 (Document 구조, Run 정보, 커서 위치)
- 자동화된 회귀 테스트 지원
- 스크린샷 기반 시각적 검증

### 1.2 사용 사례

1. **자동 회귀 테스트**: CI/CD 파이프라인에서 자동 테스트 실행
2. **성능 벤치마크**: 대량의 텍스트 입력 및 서식 변경 성능 측정
3. **버그 재현**: 복잡한 버그 시나리오를 스크립트로 재현
4. **문서 생성 자동화**: 특정 포맷의 테스트 문서 자동 생성
5. **QA 검증**: 수동 테스트 대신 스크립트로 기능 검증

### 1.3 제한사항

- **Debug 빌드 전용**: Release 빌드에서는 자동으로 비활성화됨
- **앱 실행 필요**: 명령 실행 전 앱이 실행 중이어야 함
- **동기 실행**: 명령은 순차적으로 실행되며, 각 명령 사이에 적절한 대기 시간 필요
- **UI 스레드 의존**: 일부 명령은 UI 스레드에서 실행되므로 응답 시간이 필요

---

## 2. 아키텍처

### 2.1 시스템 구조

```
┌─────────────────────────────────────────────────┐
│              ADB Shell (Host PC)                │
│                                                 │
│  adb shell am broadcast -n ...                 │
└────────────────┬────────────────────────────────┘
                 │ Broadcast Intent
                 ▼
┌─────────────────────────────────────────────────┐
│         Docunote App (Android Device)           │
│                                                 │
│  ┌───────────────────────────────────────────┐ │
│  │      TestCommandReceiver                  │ │
│  │  (BroadcastReceiver)                      │ │
│  └──────────────┬────────────────────────────┘ │
│                 │                               │
│                 ▼                               │
│  ┌───────────────────────────────────────────┐ │
│  │      TestCommandHandler                   │ │
│  │  (Singleton, Command Processor)           │ │
│  └──────────────┬────────────────────────────┘ │
│                 │                               │
│                 ▼                               │
│  ┌───────────────────────────────────────────┐ │
│  │      EditorViewModel                      │ │
│  │  (MVVM Pattern)                           │ │
│  └──────────────┬────────────────────────────┘ │
│                 │                               │
│                 ▼                               │
│  ┌───────────────────────────────────────────┐ │
│  │   TextEditorEngine + Domain Logic         │ │
│  └───────────────────────────────────────────┘ │
└─────────────────────────────────────────────────┘
```

### 2.2 핵심 컴포넌트

#### TestCommandReceiver
- **타입**: BroadcastReceiver
- **역할**: ADB broadcast intent를 수신하고 명령 파싱
- **위치**: `/app/src/main/java/com/starpiece/docunote/test/TestCommandReceiver.kt`
- **활성화 조건**: `BuildConfig.DEBUG == true`

#### TestCommandHandler
- **타입**: Singleton
- **역할**: 파싱된 명령을 실제 편집 작업으로 변환 및 실행
- **위치**: `/app/src/main/java/com/starpiece/docunote/test/TestCommandHandler.kt`
- **생명주기**: EditorActivity와 연동

#### EditorViewModel
- **타입**: ViewModel (MVVM)
- **역할**: UI와 도메인 로직 사이의 중재자
- **특징**: TestCommandHandler를 통해 프로그래밍 방식으로 제어 가능

---

## 3. API 레퍼런스

### 3.1 명령어 형식

모든 명령어는 다음 형식의 ADB broadcast를 사용합니다:

```bash
adb shell am broadcast \
  -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "<COMMAND_NAME>" \
  [--es <PARAM_NAME> "<PARAM_VALUE>"]
```

**파라미터 설명**:
- `-n`: 명시적 컴포넌트 지정 (TestCommandReceiver)
- `-a`: Action 이름 (고정: `com.starpiece.docunote.TEST_COMMAND`)
- `--es command`: 실행할 명령어 이름 (필수)
- `--es <PARAM>`: 명령어별 추가 파라미터 (선택)

### 3.2 텍스트 편집 명령어

#### 3.2.1 insert_text - 텍스트 입력

**설명**: 현재 커서 위치에 텍스트를 삽입합니다.

**파라미터**:
- `text` (필수): 삽입할 텍스트 문자열

**예시**:
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "insert_text" --es text "Hello World"
```

**주의사항**:
- 현재 `currentFormat` (Bold, Italic, FontSize)이 적용됨
- 여러 단어 입력 시 공백 포함 가능
- 특수문자 입력 시 이스케이프 필요 (예: `\n` 대신 실제 줄바꿈은 `create_paragraph` 사용)

---

#### 3.2.2 create_paragraph - 새 단락 생성

**설명**: Enter 키를 누른 것과 동일하게 새 단락을 생성합니다.

**파라미터**: 없음

**예시**:
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "create_paragraph"
```

**동작**:
- 현재 Paragraph를 커서 위치에서 분할
- 새로운 Paragraph 생성
- 커서를 새 Paragraph의 시작으로 이동

---

#### 3.2.3 delete_backward - 백스페이스

**설명**: Backspace 키를 누른 것과 동일하게 커서 앞의 문자를 삭제합니다.

**파라미터**: 없음

**예시**:
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "delete_backward"
```

**동작**:
- 커서 바로 앞의 1개 문자 삭제
- Paragraph 시작에서 실행 시 이전 Paragraph와 병합

---

#### 3.2.4 delete_forward - Delete 키

**설명**: Delete 키를 누른 것과 동일하게 커서 뒤의 문자를 삭제합니다.

**파라미터**: 없음

**예시**:
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "delete_forward"
```

**동작**:
- 커서 바로 뒤의 1개 문자 삭제
- Paragraph 끝에서 실행 시 다음 Paragraph와 병합

---

### 3.3 서식 적용 명령어

#### 3.3.1 apply_bold - Bold 토글

**설명**: 현재 Bold 상태를 토글합니다 (on ↔ off).

**파라미터**: 없음

**예시**:
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "apply_bold"
```

**동작**:
- `viewState.currentFormat.isBold`를 반전
- 이후 입력되는 텍스트에 Bold 서식 적용
- 기존 텍스트에는 영향 없음 (선택 기능 구현 시 변경 예정)

---

#### 3.3.2 apply_italic - Italic 토글

**설명**: 현재 Italic 상태를 토글합니다 (on ↔ off).

**파라미터**: 없음

**예시**:
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "apply_italic"
```

**동작**:
- `viewState.currentFormat.isItalic`를 반전
- 이후 입력되는 텍스트에 Italic 서식 적용

---

#### 3.3.3 set_font_size - 폰트 크기 변경

**설명**: 폰트 크기를 지정된 값으로 변경합니다.

**파라미터**:
- `size` (필수): 폰트 크기 (SMALL, NORMAL, LARGE)

**예시**:
```bash
# Small 폰트
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "set_font_size" --es size "SMALL"

# Normal 폰트
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "set_font_size" --es size "NORMAL"

# Large 폰트
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "set_font_size" --es size "LARGE"
```

**폰트 크기 매핑**:
- `SMALL`: 9pt (18 half-points)
- `NORMAL`: 11pt (22 half-points)
- `LARGE`: 14pt (28 half-points)

---

#### 3.3.4 set_alignment - 정렬 변경

**설명**: 현재 Paragraph의 정렬을 변경합니다.

**파라미터**:
- `alignment` (필수): 정렬 방식 (LEFT, CENTER, RIGHT, JUSTIFY)

**예시**:
```bash
# 왼쪽 정렬
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "set_alignment" --es alignment "LEFT"

# 가운데 정렬
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "set_alignment" --es alignment "CENTER"

# 오른쪽 정렬
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "set_alignment" --es alignment "RIGHT"

# 양쪽 정렬
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "set_alignment" --es alignment "JUSTIFY"
```

---

### 3.4 커서 이동 명령어

#### 3.4.1 move_cursor_left - 커서 왼쪽 이동

**설명**: 커서를 왼쪽으로 1칸 이동합니다 (← 키).

**파라미터**: 없음

**예시**:
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "move_cursor_left"
```

---

#### 3.4.2 move_cursor_right - 커서 오른쪽 이동

**설명**: 커서를 오른쪽으로 1칸 이동합니다 (→ 키).

**파라미터**: 없음

**예시**:
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "move_cursor_right"
```

---

#### 3.4.3 move_cursor_up - 커서 위로 이동

**설명**: 커서를 위로 1줄 이동합니다 (↑ 키).

**파라미터**: 없음

**예시**:
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "move_cursor_up"
```

---

#### 3.4.4 move_cursor_down - 커서 아래로 이동

**설명**: 커서를 아래로 1줄 이동합니다 (↓ 키).

**파라미터**: 없음

**예시**:
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "move_cursor_down"
```

---

### 3.5 상태 조회 명령어

#### 3.5.1 get_state - 현재 상태 조회

**설명**: 현재 Document 구조, 커서 위치, ViewState 등 모든 내부 상태를 로그로 출력합니다.

**파라미터**: 없음

**예시**:
```bash
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "get_state"
```

**출력 내용**:
1. **Document State**: 전체 Document 구조 (Section, Paragraph, Run)
2. **Cursor Position**: 현재 커서 위치 (Section, Paragraph, Run, Offset)
3. **View State**: UI 상태 (currentFormat, composingText, renderVersion)
4. **Total Text**: 문서의 전체 텍스트 및 길이

**출력 예시**:
```
========== Document State ==========
Sections: 1
  Section 0:
    Paragraphs: 2
    Paragraph 0:
      Alignment: LEFT
      Runs: 2
      Run 0:
        Text: 'Hello'
        Bold: false
        Italic: false
        FontSize: 22
      Run 1:
        Text: ' World'
        Bold: true
        Italic: false
        FontSize: 22
    Paragraph 1:
      Alignment: CENTER
      Runs: 1
      Run 0:
        Text: 'Second paragraph'
        Bold: false
        Italic: false
        FontSize: 28

========== Cursor Position ==========
Section: 0
Paragraph: 1
Run: 0
Offset: 16

========== View State ==========
Current Format:
  Bold: false
  Italic: false
  FontSize: LARGE
Current Alignment: CENTER
Composing Text: ''
Render Version: 145

========== Total Text ==========
'Hello World
Second paragraph'
Length: 32 characters
```

**로그 확인**:
```bash
adb logcat -s TEST_COMMAND:* | grep -A 50 "Document State"
```

---

## 4. 사용 가이드

### 4.1 사전 준비

#### 4.1.1 환경 설정

1. **ADB 설치 확인**
   ```bash
   adb version
   # Android Debug Bridge version 1.0.41 이상
   ```

2. **Android 기기/에뮬레이터 연결**
   ```bash
   adb devices
   # List of devices attached
   # emulator-5554	device
   ```

3. **Docunote 앱 설치 (Debug 빌드)**
   ```bash
   adb install app/build/outputs/apk/debug/app-debug.apk
   ```

4. **앱 실행**
   ```bash
   adb shell am start -n com.starpiece.docunote/.presentation.ui.EditorActivity
   ```

#### 4.1.2 테스트 환경 검증

```bash
# 1. 앱이 실행 중인지 확인
adb shell pidof com.starpiece.docunote
# 출력: <PID> (예: 12345)

# 2. Receiver가 등록되었는지 확인
adb shell "dumpsys package com.starpiece.docunote | grep -A 5 'TestCommandReceiver'"

# 3. 간단한 명령 테스트
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "get_state"

# 4. 로그 확인
adb logcat -d -s TEST_COMMAND:* | tail -10
```

---

### 4.2 기본 사용 예시

#### 예시 1: Hello World 입력

```bash
#!/bin/bash

# 앱 실행
adb shell am start -n com.starpiece.docunote/.presentation.ui.EditorActivity
sleep 2

# "Hello" 입력
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "insert_text" --es text "Hello"
sleep 0.5

# 공백 입력
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "insert_text" --es text " "
sleep 0.5

# "World" 입력
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "insert_text" --es text "World"
sleep 0.5

# 상태 조회
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "get_state"
```

---

#### 예시 2: 서식이 적용된 텍스트

```bash
#!/bin/bash

# "Normal" 입력 (일반 서식)
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "insert_text" --es text "Normal"
sleep 0.5

# Bold 활성화
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "apply_bold"
sleep 0.5

# " Bold" 입력 (Bold 서식)
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "insert_text" --es text " Bold"
sleep 0.5

# Bold 해제, Italic 활성화
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "apply_bold"
sleep 0.3

adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "apply_italic"
sleep 0.5

# " Italic" 입력 (Italic 서식)
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "insert_text" --es text " Italic"
sleep 0.5

# 스크린샷 캡처
adb shell screencap -p /sdcard/formatted_text.png
adb pull /sdcard/formatted_text.png ./screenshots/
adb shell rm /sdcard/formatted_text.png
```

**예상 결과**: "Normal" (일반) + " Bold" (굵게) + " Italic" (기울임)

---

#### 예시 3: 여러 단락 생성

```bash
#!/bin/bash

# 첫 번째 단락
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "insert_text" --es text "First paragraph"
sleep 0.5

# 새 단락 생성 (Enter)
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "create_paragraph"
sleep 0.5

# 가운데 정렬 설정
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "set_alignment" --es alignment "CENTER"
sleep 0.5

# 두 번째 단락 (가운데 정렬)
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "insert_text" --es text "Second paragraph (centered)"
sleep 0.5

# 새 단락 생성
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "create_paragraph"
sleep 0.5

# 오른쪽 정렬 설정
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "set_alignment" --es alignment "RIGHT"
sleep 0.5

# 세 번째 단락 (오른쪽 정렬)
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "insert_text" --es text "Third paragraph (right aligned)"
sleep 0.5

# 최종 상태 조회
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "get_state"
```

---

### 4.3 자동 테스트 스크립트

#### 제공되는 자동 테스트 스크립트

**위치**: `/workspaces/Docunote/Tests/scripts/test_adb_commands.sh`

**실행 방법**:
```bash
# 스크립트에 실행 권한 부여
chmod +x /workspaces/Docunote/Tests/scripts/test_adb_commands.sh

# 스크립트 실행
/workspaces/Docunote/Tests/scripts/test_adb_commands.sh
```

**스크립트 기능**:
1. 앱 자동 실행
2. 모든 명령어 순차 테스트
3. 각 단계마다 스크린샷 자동 캡처
4. 로그 자동 수집 및 저장
5. 테스트 결과 리포트 생성

**출력 파일**:
- `/workspaces/Docunote/Tests/screenshots/test_*.png` - 각 단계 스크린샷
- `/workspaces/Docunote/Tests/reports/test_log_<timestamp>.txt` - 전체 로그
- `/workspaces/Docunote/Tests/reports/test_report_<timestamp>.md` - 테스트 리포트

---

### 4.4 로그 확인

#### 실시간 로그 모니터링

```bash
# TEST_COMMAND 태그만 실시간 출력
adb logcat -s TEST_COMMAND:*

# 여러 태그 동시 모니터링
adb logcat -s TEST_COMMAND:* INSERT_TEXT:* RUN_MERGE:*
```

#### 최근 로그 확인

```bash
# 최근 50줄
adb logcat -d -s TEST_COMMAND:* | tail -50

# 특정 명령어 로그만 필터링
adb logcat -d -s TEST_COMMAND:* | grep "insert_text"

# 에러만 확인
adb logcat -d -s TEST_COMMAND:E
```

#### 로그 저장

```bash
# 현재 로그를 파일로 저장
adb logcat -d -s TEST_COMMAND:* > test_log.txt

# 실시간 로그를 파일로 저장 (Ctrl+C로 중지)
adb logcat -s TEST_COMMAND:* > test_log_realtime.txt
```

---

### 4.5 스크린샷 캡처

#### 수동 스크린샷

```bash
# 스크린샷 캡처 (기기에 저장)
adb shell screencap -p /sdcard/screenshot.png

# PC로 가져오기
adb pull /sdcard/screenshot.png ./screenshots/

# 기기에서 삭제
adb shell rm /sdcard/screenshot.png
```

#### 자동 스크린샷 (스크립트)

```bash
#!/bin/bash

TIMESTAMP=$(date +%Y%m%d_%H%M%S)
SCREENSHOT_NAME="test_${TIMESTAMP}.png"

# 스크린샷 캡처
adb shell screencap -p /sdcard/${SCREENSHOT_NAME}

# PC로 가져오기
adb pull /sdcard/${SCREENSHOT_NAME} ./screenshots/

# 기기에서 삭제
adb shell rm /sdcard/${SCREENSHOT_NAME}

echo "Screenshot saved: ./screenshots/${SCREENSHOT_NAME}"
```

---

## 5. 테스트 시나리오

### 5.1 회귀 테스트 시나리오

#### 시나리오 1: 기본 텍스트 입력 및 서식

**목적**: 텍스트 입력 및 기본 서식(Bold, Italic) 정상 작동 확인

**단계**:
1. 앱 실행
2. "Hello" 입력 → 일반 서식 확인
3. Bold 활성화 → " World" 입력 → Bold 서식 확인
4. Italic 활성화 → " Test" 입력 → Bold+Italic 서식 확인
5. 스크린샷 캡처
6. 상태 조회 → Run 구조 확인

**예상 결과**:
- "Hello": 일반 서식 (1개 Run)
- " World": Bold 서식 (1개 Run)
- " Test": Bold+Italic 서식 (1개 Run)
- 총 3개의 Run 생성

**스크립트**: `/workspaces/Docunote/Tests/scripts/test_scenario_1_basic_format.sh`

---

#### 시나리오 2: Run 자동 병합 검증

**목적**: 동일 서식의 연속 입력 시 Run 자동 병합 확인

**단계**:
1. 앱 실행
2. Bold 활성화
3. "A" 입력
4. "B" 입력
5. "C" 입력
6. 상태 조회 → Run 수 확인 (예상: 1개)

**예상 결과**:
- "ABC" 모두 Bold
- 1개의 Run으로 자동 병합됨
- 로그에 "merged 2 times" 출력

**스크립트**: `/workspaces/Docunote/Tests/scripts/test_scenario_2_run_merge.sh`

---

#### 시나리오 3: 복합 정렬 및 폰트 크기

**목적**: 단락 정렬 및 폰트 크기 변경 정상 작동 확인

**단계**:
1. 앱 실행
2. FontSize SMALL → "Small text" 입력
3. 새 단락 생성
4. FontSize LARGE → CENTER 정렬 → "Large centered" 입력
5. 새 단락 생성
6. RIGHT 정렬 → "Right aligned" 입력
7. 스크린샷 캡처

**예상 결과**:
- 첫 번째 단락: Small 폰트, 왼쪽 정렬
- 두 번째 단락: Large 폰트, 가운데 정렬
- 세 번째 단락: Normal 폰트, 오른쪽 정렬

**스크립트**: `/workspaces/Docunote/Tests/scripts/test_scenario_3_alignment_fontsize.sh`

---

#### 시나리오 4: 커서 이동 및 편집

**목적**: 커서 이동 및 중간 위치 편집 정상 작동 확인

**단계**:
1. 앱 실행
2. "HelloWorld" 입력
3. 커서 왼쪽으로 5번 이동 ("Hello" 뒤)
4. Bold 활성화
5. " Beautiful" 입력
6. 상태 조회 → Run 분할 확인

**예상 결과**:
- "Hello": 일반 서식 (Run 0)
- " Beautiful": Bold 서식 (Run 1)
- "World": 일반 서식 (Run 2)
- 총 3개의 Run으로 분할됨

**스크립트**: `/workspaces/Docunote/Tests/scripts/test_scenario_4_cursor_movement.sh`

---

#### 시나리오 5: 삭제 및 병합

**목적**: 텍스트 삭제 및 Paragraph 병합 정상 작동 확인

**단계**:
1. 앱 실행
2. "First" 입력 → 새 단락 → "Second" 입력
3. 커서를 두 번째 단락 시작으로 이동
4. Backspace 실행 → 두 단락 병합 확인
5. 상태 조회 → Paragraph 수 확인 (예상: 1개)

**예상 결과**:
- "FirstSecond" (1개 Paragraph, 1개 Run)
- Paragraph 병합 성공

**스크립트**: `/workspaces/Docunote/Tests/scripts/test_scenario_5_delete_merge.sh`

---

### 5.2 성능 벤치마크 시나리오

#### 시나리오 6: 대량 텍스트 입력 성능

**목적**: 대량 텍스트 입력 시 성능 및 안정성 확인

**단계**:
1. 앱 실행
2. 100개의 단어 연속 입력 (for loop)
3. 각 단어마다 서식 변경 (Bold/Italic 교차)
4. 입력 시간 측정
5. 최종 Run 수 확인 (병합 효과 검증)

**측정 지표**:
- 총 입력 시간
- 평균 입력 응답 시간
- Run 병합 횟수
- 최종 Run 수

**스크립트**: `/workspaces/Docunote/Tests/scripts/benchmark_large_input.sh`

---

### 5.3 엣지 케이스 테스트

#### 시나리오 7: 빈 Run 처리

**목적**: 서식 변경 후 빈 Run 제거 로직 검증

**단계**:
1. 앱 실행 (빈 문서)
2. Bold 활성화
3. "Test" 입력
4. 상태 조회 → 빈 Run이 남아있지 않은지 확인

**예상 결과**:
- "Test": Bold 서식 (1개 Run)
- 빈 Run이 Paragraph에 남아있지 않음

---

## 6. 문제 해결

### 6.1 일반적인 문제

#### 문제 1: 명령이 실행되지 않음

**증상**: broadcast 명령 실행 후 아무 반응 없음

**원인 및 해결**:

1. **앱이 실행되지 않음**
   ```bash
   # 확인
   adb shell pidof com.starpiece.docunote

   # 해결
   adb shell am start -n com.starpiece.docunote/.presentation.ui.EditorActivity
   ```

2. **Release 빌드 사용**
   - 테스트 인터페이스는 Debug 빌드 전용
   - Debug APK로 재설치: `adb install -r app/build/outputs/apk/debug/app-debug.apk`

3. **Receiver 미등록**
   ```bash
   # 확인
   adb shell "dumpsys package com.starpiece.docunote | grep -A 5 'TestCommandReceiver'"

   # 해결: 앱 재설치
   adb uninstall com.starpiece.docunote
   adb install app/build/outputs/apk/debug/app-debug.apk
   ```

---

#### 문제 2: 명령은 실행되지만 동작하지 않음

**증상**: 로그에 "Command received"는 나오지만 실제 동작 안 함

**원인 및 해결**:

1. **ViewModel이 초기화되지 않음**
   ```bash
   # 로그 확인
   adb logcat -d -s TEST_COMMAND:* | grep "ViewModel is null"

   # 해결: 앱 재시작
   adb shell am force-stop com.starpiece.docunote
   adb shell am start -n com.starpiece.docunote/.presentation.ui.EditorActivity
   sleep 2
   # 명령 재실행
   ```

2. **UI 스레드 대기 시간 부족**
   - 각 명령 사이에 0.3~0.5초 대기 필요
   - 스크립트에 `sleep 0.5` 추가

---

#### 문제 3: 상태 조회 로그가 너무 길어서 잘림

**증상**: `get_state` 실행 시 로그가 중간에 잘림

**해결**:
```bash
# logcat 버퍼 크기 증가
adb logcat -G 16M

# 로그를 파일로 저장 후 확인
adb logcat -d -s TEST_COMMAND:* > state_log.txt
cat state_log.txt | grep -A 100 "Document State"
```

---

#### 문제 4: 스크린샷 캡처 실패

**증상**: `adb shell screencap` 명령 실패

**원인 및 해결**:

1. **권한 문제**
   ```bash
   # /sdcard 쓰기 권한 확인
   adb shell ls -ld /sdcard

   # 다른 경로 사용
   adb shell screencap -p /data/local/tmp/screenshot.png
   adb pull /data/local/tmp/screenshot.png ./
   ```

2. **디스크 공간 부족**
   ```bash
   # 디스크 공간 확인
   adb shell df -h

   # 불필요한 파일 삭제
   adb shell rm /sdcard/*.png
   ```

---

### 6.2 고급 디버깅

#### 로그 수준 변경

**모든 DEBUG 로그 활성화**:
```bash
adb shell setprop log.tag.TEST_COMMAND DEBUG
adb shell setprop log.tag.INSERT_TEXT DEBUG
adb shell setprop log.tag.RUN_MERGE DEBUG
```

**로그 수준 확인**:
```bash
adb shell getprop log.tag.TEST_COMMAND
```

---

#### Broadcast 디버깅

**Broadcast 전송 확인**:
```bash
# broadcast가 정상 전송되는지 확인
adb shell am broadcast -n com.starpiece.docunote/.test.TestCommandReceiver \
  -a com.starpiece.docunote.TEST_COMMAND \
  --es command "get_state" \
  2>&1 | grep -i "broadcast"
```

**예상 출력**:
```
Broadcasting: Intent { act=com.starpiece.docunote.TEST_COMMAND cmp=com.starpiece.docunote/.test.TestCommandReceiver (has extras) }
Broadcast completed: result=0
```

---

#### 앱 상태 덤프

**전체 앱 상태 확인**:
```bash
# 패키지 정보 덤프
adb shell dumpsys package com.starpiece.docunote > package_dump.txt

# Activity 스택 확인
adb shell dumpsys activity com.starpiece.docunote

# Memory 사용량 확인
adb shell dumpsys meminfo com.starpiece.docunote
```

---

## 7. 보안 및 제한사항

### 7.1 보안 고려사항

1. **Debug 빌드 전용**
   - Release 빌드에서는 TestCommandReceiver가 자동으로 비활성화됨
   - `BuildConfig.DEBUG == false`일 때 명령 무시

2. **로컬 네트워크 전용**
   - ADB는 USB 연결 또는 로컬 네트워크에서만 동작
   - 원격 접근 불가능 (ADB over TCP 제외)

3. **권한 요구사항**
   - 테스트 인터페이스 사용에 추가 권한 불필요
   - 앱의 기본 권한만으로 동작

4. **로그 노출**
   - 모든 명령이 logcat에 기록됨
   - 민감한 데이터 입력 시 주의 필요

### 7.2 제한사항

1. **순차 실행만 지원**
   - 병렬 명령 실행 불가
   - 각 명령 사이에 대기 시간 필요 (0.3~0.5초)

2. **UI 스레드 의존**
   - 일부 명령은 UI 스레드에서 실행됨
   - 앱이 응답하지 않는 경우 명령 실패 가능

3. **선택 기능 미지원**
   - 현재 버전에서는 텍스트 선택 불가
   - 서식은 이후 입력되는 텍스트에만 적용

4. **Undo/Redo 미지원**
   - 명령 실행 후 되돌리기 불가
   - 실수 방지를 위해 신중히 사용

5. **파일 저장/불러오기 미지원**
   - 현재 버전에서는 파일 조작 명령 없음
   - 수동으로 저장/불러오기 필요

---

## 8. 부록

### 8.1 명령어 빠른 참조

| 명령어 | 파라미터 | 설명 |
|--------|---------|------|
| `insert_text` | `text` (필수) | 텍스트 입력 |
| `create_paragraph` | 없음 | 새 단락 생성 (Enter) |
| `delete_backward` | 없음 | 백스페이스 |
| `delete_forward` | 없음 | Delete 키 |
| `apply_bold` | 없음 | Bold 토글 |
| `apply_italic` | 없음 | Italic 토글 |
| `set_font_size` | `size` (SMALL, NORMAL, LARGE) | 폰트 크기 변경 |
| `set_alignment` | `alignment` (LEFT, CENTER, RIGHT, JUSTIFY) | 정렬 변경 |
| `move_cursor_left` | 없음 | 커서 왼쪽 이동 |
| `move_cursor_right` | 없음 | 커서 오른쪽 이동 |
| `move_cursor_up` | 없음 | 커서 위로 이동 |
| `move_cursor_down` | 없음 | 커서 아래로 이동 |
| `get_state` | 없음 | 현재 상태 조회 |

---

### 8.2 로그 태그 참조

| 태그 | 설명 | 사용 예시 |
|------|------|---------|
| `TEST_COMMAND` | 테스트 명령 수신 및 실행 로그 | `adb logcat -s TEST_COMMAND:*` |
| `INSERT_TEXT` | 텍스트 삽입 상세 로그 | `adb logcat -s INSERT_TEXT:*` |
| `RUN_MERGE` | Run 병합 프로세스 로그 | `adb logcat -s RUN_MERGE:*` |
| `EditorViewModel` | ViewModel 이벤트 로그 | `adb logcat -s EditorViewModel:*` |
| `MainEditorView` | View 렌더링 로그 | `adb logcat -s MainEditorView:*` |

---

### 8.3 스크립트 템플릿

#### 기본 템플릿

```bash
#!/bin/bash

# ADB 테스트 스크립트 템플릿
# 작성일: YYYY-MM-DD
# 목적: [테스트 목적 기술]

set -e  # 에러 발생 시 중지

# 설정
APP_PACKAGE="com.starpiece.docunote"
RECEIVER="${APP_PACKAGE}/.test.TestCommandReceiver"
ACTION="${APP_PACKAGE}.TEST_COMMAND"
ACTIVITY="${APP_PACKAGE}/.presentation.ui.EditorActivity"

# 함수: 명령 실행
execute_command() {
    local cmd=$1
    shift
    adb shell am broadcast -n "$RECEIVER" -a "$ACTION" --es command "$cmd" "$@"
    sleep 0.5
}

# 함수: 스크린샷 캡처
capture_screenshot() {
    local name=$1
    adb shell screencap -p "/sdcard/${name}.png"
    adb pull "/sdcard/${name}.png" "./screenshots/"
    adb shell rm "/sdcard/${name}.png"
}

# 앱 실행
echo "Starting app..."
adb shell am start -n "$ACTIVITY"
sleep 2

# 테스트 실행
echo "Running test..."
execute_command "insert_text" --es text "Hello World"
execute_command "apply_bold"
execute_command "insert_text" --es text " Bold"
execute_command "get_state"

# 스크린샷
echo "Capturing screenshot..."
capture_screenshot "test_result"

echo "Test completed!"
```

---

### 8.4 관련 파일 목록

#### 소스 코드
- `/app/src/main/java/com/starpiece/docunote/test/TestCommandReceiver.kt`
- `/app/src/main/java/com/starpiece/docunote/test/TestCommandHandler.kt`
- `/app/src/main/AndroidManifest.xml` (Receiver 등록)

#### 테스트 자료
- `/Tests/scripts/test_adb_commands.sh` - 자동 테스트 스크립트
- `/Tests/README.md` - 테스트 가이드
- `/Tests/screenshots/` - 스크린샷 저장 위치
- `/Tests/reports/` - 테스트 리포트 저장 위치

#### 문서
- `/Docs/docunote-adb-test-interface-manual.md` (본 문서)
- `/Worklogs/20251012/20251012-125554-docunote-android-developer-ADB테스트인터페이스구현.md`

---

### 8.5 FAQ

**Q1: Release 빌드에서 테스트 인터페이스를 사용할 수 있나요?**
A: 아니요. 보안상의 이유로 Release 빌드에서는 자동으로 비활성화됩니다.

**Q2: 여러 명령을 한 번에 실행할 수 있나요?**
A: 아니요. 각 명령은 순차적으로 실행되어야 하며, 명령 사이에 0.3~0.5초의 대기 시간이 필요합니다.

**Q3: 선택 영역에 서식을 적용할 수 있나요?**
A: 현재 버전에서는 선택 기능이 미구현되어 있습니다. 서식은 이후 입력되는 텍스트에만 적용됩니다.

**Q4: 파일 저장 명령이 있나요?**
A: 현재 버전에서는 파일 저장/불러오기 명령이 없습니다. 수동으로 저장해야 합니다.

**Q5: 에뮬레이터 없이 실제 기기에서 사용할 수 있나요?**
A: 네, USB 디버깅이 활성화된 실제 Android 기기에서도 동일하게 동작합니다.

**Q6: CI/CD 파이프라인에 통합할 수 있나요?**
A: 네, ADB 명령어와 스크립트를 사용하여 Jenkins, GitHub Actions 등에 통합 가능합니다.

---

## 9. 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 1.0 | 2025-10-12 | 초기 버전 작성 |

---

**문서 작성자**: Claude (Docunote Development Team)
**문서 관리**: `/Docs/docunote-adb-test-interface-manual.md`
**최종 수정**: 2025-10-12
