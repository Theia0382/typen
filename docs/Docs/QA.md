# QA — 수동 테스트 매트릭스 인덱스

출시 전 사람이 직접 수행하는 검증 절차 모음이다. 자동 테스트가 보장하지 못하는 실기기 동작(외부 진입, SAF, 파일 왕복)을 대상으로 한다.

## 현행 매트릭스

| 매트릭스 | 대상 범위 | 적용 시점 |
|---|---|---|
| [Library 통합](/Docs/QA/manual-test-matrix-library-v1.1) | Library 화면, 문서 CRUD, Import / Export, 썸네일 | Pre-release 1인 자기 검증 |
| [ACTION_VIEW + vendor MIME](/Docs/QA/manual-test-matrix-action-view-v1.0) | 외부 앱에서 `.dnote` 열기, vendor MIME 인식, 백 스택 | Pre-release QA |

## 커버리지 공백

수동 매트릭스는 Library 와 ACTION_VIEW 두 범위에만 존재한다. 텍스트 편집·손글씨·도형·이미지·레이아웃·렌더링·PDF Export 에는 매트릭스가 없으며, 이 범위의 실기기 검증은 현재 이슈별 임시 절차로 수행된다.
