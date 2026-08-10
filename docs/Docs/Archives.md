# Archives — 동결 사료

> **경고**: 이 디렉토리 전체는 읽기 전용 사료다. **현행 규범이 아니며 인용을 금지한다.** 현행 문서는 [Docs 인덱스](/Docs)에서 시작한다.

사료는 "그때 무엇을 그렇게 생각했는가"의 기록이다. 현재 코드가 무엇을 보장하는지는 [Spec](/Docs/Specs)이, 왜 그렇게 결정했는지는 [ADR 원장](/Docs/Decisions)이 소유한다.

## 하위 사료군

| 사료군 | 인덱스 |
|---|---|
| HLD (시스템 전체 아키텍처 설계) | [Archives/HLD](/Docs/Archives/HLD) |
| LLD (모듈별 상세 설계) | [Archives/LLD](/Docs/Archives/LLD) |
| Plan (로드맵·단계별 개발 계획) | [Archives/Plan](/Docs/Archives/Plan) |
| Test (테스트 설계·계획) | [Archives/Test](/Docs/Archives/Test) |
| 설계보고서 | [Archives/설계보고서](/Docs/Archives/설계보고서) |
| 초기 앱 구상 문서 | [note-app-spec](/Docs/Archives/note-app-spec) |

## 하위 인덱스의 "최신" 표기는 무효다

하위 사료군 인덱스 중 일부는 특정 버전을 "현재 최신 버전"으로 소개한다. 그 표기는 무효다 — Archives 의 어떤 문서도 현행판이 아니며, 사료군 안에서의 상대적 최신일 뿐이다. 하위 인덱스가 가리키는 경로 중에는 이미 존재하지 않는 것도 있다.

## 알려진 공백

UI Layer 조립 순서(EditorCanvas 가 ViewportCalculator·RenderingPipeline·graphicsLayer·EditorInputLayer 를 조립하는 순서)를 규정하는 현행 문서는 없다. Renderer Spec 은 이 범위를 자신의 범위 밖으로 선언하고 사료군의 UI 설계 문서로 위임하지만, 사료는 규범이 아니다. 이 공백을 메우는 UI 조립 Spec 신설은 2층 확산 대상이다.
