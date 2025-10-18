# Docunote Wiki

Docunote는 Android 태블릿을 위한 하이브리드 노트 앱으로, 구조화된 텍스트 편집(MS Word와 유사)과 자유로운 손글씨 기능을 결합한 애플리케이션입니다.

## 📋 프로젝트 개요

**플랫폼**: Android 태블릿 전용 (가로 방향)
**목표 성능**: Snapdragon 8 Gen 2+ 기기에서 120Hz 지원
**아키텍처**: Clean Architecture + MVVM
**파일 형식**: .docx 호환 (ISO/IEC 29500 표준)

## 📚 문서 구조

### [설계 문서](Docs)

- **[HLD (High-Level Design)](/Docs/HLD)** - 시스템 전체 아키텍처 설계
- **[LLD (Low-Level Design)](/Docs/LLD)** - 모듈별 상세 설계
  - [UI 모듈](/Docs/LLD/UI%20모듈)
  - [레이아웃 모듈](/Docs/LLD/레이아웃%20모듈)
  - [렌더링 모듈](/Docs/LLD/렌더링%20모듈)
  - [문서 관리 모듈](/Docs/LLD/문서%20관리%20모듈)
  - [손글씨 모듈](/Docs/LLD/손글씨%20모듈)
  - [텍스트 편집 모듈](/Docs/LLD/텍스트%20편집%20모듈)
- **[프로젝트 계획](/Docs/Plan)** - MVP 로드맵 및 단계별 계획
- **[테스트 문서](/Docs/Test)** - 테스트 전략 및 보고서
- **[설계 보고서](/Docs/설계보고서)** - 특정 이슈에 대한 상세 분석

### [작업 로그](/Worklogs)

날짜별로 정리된 개발 작업 기록 (2025-10-07 ~ 현재)

## 🎯 핵심 기능

### v0.x 프로토타입 범위

**포함 기능**:
- MS Word와 유사한 텍스트 편집 (폰트, 스타일, 정렬, 글머리 기호, 줄 간격)
- 압력 감지 기반 벡터 손글씨 (펜, 압력 펜, 형광펜)
- 도형 삽입 (선, 다각형, 화살표, 텍스트 상자)
- 이미지 삽입 및 변형 (크기 조절, 회전, 자르기)
- LaTeX 기반 수식 렌더링 (인라인 및 블록)

**제외 기능** (v0.x):
- 표 및 차트
- 동영상 삽입
- 머리글/바닥글 및 각주
- PDF 내보내기
- 클라우드 동기화

## 🏗️ 아키텍처 원칙

1. **Clean Architecture + MVVM**: 관심사 분리와 독립적인 레이어 구조
2. **레이어 분리**: 텍스트 레이어와 손글씨 레이어의 독립적 동작
3. **모듈식 설계**: 각 기능을 독립적인 모듈로 구성
4. **.docx 호환성**: ISO/IEC 29500 표준 준수

## 🔧 기술 스택

- **언어**: Kotlin
- **Min SDK**: Android 12 (API 31)
- **Target SDK**: Android 16 (API 36)
- **빌드 시스템**: Gradle with Kotlin DSL
- **아키텍처 컴포넌트**: Jetpack ViewModel, Kotlin Coroutines, Flow
- **그래픽**: Canvas API, Path API, Matrix API
- **UI**: Jetpack Compose (검토 중) 또는 Custom Views

## 📊 개발 현황

**현재 단계**: MVP Phase 1 완료, Phase 2 진행 중

- ✅ Phase 1: 기본 텍스트 편집 및 UI 구현
- 🔄 Phase 2: 손글씨 모듈 구현
- ⏳ Phase 3: 고급 기능 및 최적화

## 🔗 관련 링크

- **GitLab 프로젝트**: [docunote](https://gitlab.starpiece.net/docunote/docunote)
- **Wiki 저장소**: [docunote.wiki](https://gitlab.starpiece.net/docunote/docunote.wiki)

## 📝 문서 버전 관리

모든 설계 문서는 **버전별 새 파일 생성 원칙**을 따릅니다:
- 각 버전은 완전히 새로운 파일로 저장됩니다
- 버전 번호는 파일명에 포함됩니다 (예: `docunote-lld-text-v0.4.md`)
- 기존 버전 파일은 절대 직접 수정하지 않습니다
- 이를 통해 완전한 버전 히스토리를 유지하고 버전 간 비교를 용이하게 합니다

## 📞 연락처

프로젝트에 대한 질문이나 제안사항은 GitLab 이슈를 통해 제출해주세요.
