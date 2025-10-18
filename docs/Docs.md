# 📚 설계 문서

Docunote 프로젝트의 모든 설계 문서가 여기에 있습니다.

## 📑 문서 카테고리

### [HLD (High-Level Design)](/Docs/HLD)
시스템 전체 아키텍처 설계 문서
- 11개 버전 (v0.1 ~ v0.12)
- 최신: [v0.12](/Docs/HLD/docunote-hld-0.12)

### [LLD (Low-Level Design)](/Docs/LLD)
모듈별 상세 설계 문서
- [UI 모듈](/Docs/LLD/UI%20모듈) - 7개 버전
- [레이아웃 모듈](/Docs/LLD/레이아웃%20모듈) - 4개 버전
- [렌더링 모듈](/Docs/LLD/렌더링%20모듈) - 5개 버전
- [문서 관리 모듈](/Docs/LLD/문서%20관리%20모듈) - 2개 버전
- [손글씨 모듈](/Docs/LLD/손글씨%20모듈) - 2개 버전
- [텍스트 편집 모듈](/Docs/LLD/텍스트%20편집%20모듈) - 2개 버전

### [프로젝트 계획](/Docs/Plan)
MVP 로드맵 및 단계별 개발 계획
- [MVP 로드맵](/Docs/Plan/Loadmap) - 6개 버전
- [Phase 2 계획](/Docs/Plan/Phase2) - v1.0

### [테스트 문서](/Docs/Test)
테스트 전략, 계획 및 보고서
- [테스트 전략](/Docs/Test/strategy)
- [모듈별 테스트](/Docs/Test/modules)
- [ADB Interface](/Docs/Test/ADB%20Interface)

### [설계 보고서](/Docs/설계보고서)
특정 이슈 및 기술적 문제에 대한 상세 분석
- 안드로이드 입력 시스템 검토
- 커서 이동 기능 구현 계획

### [애플리케이션 기획](/Docs/note-app-spec)
프로젝트 전체 기획서

---

## 📋 문서 작성 규칙

### 버전 관리 원칙
- **각 버전은 새로운 파일로 생성**
- 기존 버전 파일은 절대 수정하지 않음
- 버전 번호는 파일명에 포함

### 명명 규칙
```
docunote-{문서타입}-{모듈명}-v{버전}.md
```

**예시**:
- `docunote-hld-0.12.md`
- `docunote-lld-ui-v0.7-MVP.md`
- `MVP-로드맵-v0.6.md`

---

[← 홈으로 돌아가기](/Home)
