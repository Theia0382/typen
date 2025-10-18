# 🔧 ADB 테스트 인터페이스

ADB를 통한 자동화 테스트 도구 및 매뉴얼

## 📄 문서 목록

### [README](/Docs/Test/ADB Interface/README)
ADB 테스트 인터페이스 개요 및 빠른 시작 가이드

### [사용 매뉴얼](/Docs/Test/ADB Interface/docunote-adb-test-interface-manual)
ADB 테스트 인터페이스 상세 사용법 및 명령어 레퍼런스

## 🎯 ADB 테스트 인터페이스란?

Android Debug Bridge(ADB)를 사용하여 Docunote 앱을 자동으로 테스트하기 위한 도구입니다.

### 주요 기능
- **텍스트 입력 테스트**: 키보드 입력 시뮬레이션
- **터치 이벤트**: 화면 터치 및 스와이프
- **상태 확인**: 앱 상태 조회 및 검증
- **스크린샷**: 테스트 결과 캡처
- **로그 수집**: 디버그 로그 자동 수집

### 사용 예시
```bash
# 텍스트 입력 테스트
adb shell input text "Hello World"

# 터치 이벤트
adb shell input tap 500 300

# 스크린샷 캡처
adb exec-out screencap -p > screenshot.png
```

## 🔗 관련 문서

- [테스트 전략](/Docs/Test/strategy) - 전체 테스트 접근 방법
- [모듈별 테스트](/Docs/Test/modules) - 각 모듈의 테스트 보고서

---

[← 테스트 문서로 돌아가기](/Docs/Test)
