# Archives — 동결 사료

> **경고**: 이 디렉토리 전체는 읽기 전용 사료다. **현행 규범이 아니며 인용을 금지한다.** 현행 문서는 [문서 진입점](README.md)에서 시작한다.

사료는 "그때 무엇을 그렇게 생각했는가"의 기록이다. 시스템 전체가 지금 어떤 모습인지는 [Overview](Overview.md)가, 현재 코드가 무엇을 보장하는지는 [Spec](Specs.md)이, 왜 그렇게 결정했는지는 [ADR 원장](Decisions.md)이 소유한다.

## 하위 사료군

| 사료군 | 내용 | 인덱스 |
|---|---|---|
| HLD (초기 계보 v0.x) | 시스템 전체 아키텍처 설계 초기 계보 | [Archives/HLD](Archives/HLD.md) |
| HLD / Master (v1.x) | Master HLD 계보 3파일 | [Archives/HLD/Master](Archives/HLD/Master.md) |
| HLD / Modules | 모듈별 HLD 17파일 (UI v2.0 포함) | [Archives/HLD/Modules](Archives/HLD/Modules.md) |
| Specs (구버전) | 도메인별 구버전 모듈 Spec 45파일 | [Archives/Specs](Archives/Specs.md) |
| LLD | 모듈별 상세 설계 (구세대) | [Archives/LLD](Archives/LLD.md) |
| Plan | 로드맵·단계별 개발 계획 | [Archives/Plan](Archives/Plan.md) · [Compose-Migration](Archives/Plan/Compose-Migration.md) |
| Test | 테스트 설계·계획 (구세대) | [Archives/Test](Archives/Test.md) |
| Guidelines (무효) | [좌표-검증-가이드](Archives/Guidelines/좌표-검증-가이드.md) · [Compose-Preview-가이드라인](Archives/Guidelines/Compose-Preview-가이드라인.md) | — |
| QA (수동 테스트 매트릭스 · 실기기 검증 절차) | [library-v1.0](Archives/QA/manual-test-matrix-library-v1.0.md) · [library-v1.1](Archives/QA/manual-test-matrix-library-v1.1.md) · [action-view-v1.0](Archives/QA/manual-test-matrix-action-view-v1.0.md) · [복구 사슬 실기기 검증 절차](Archives/QA/recovery-chain-real-device-verification.md) | — |
| 설계보고서 | 특정 이슈의 상세 분석 | [Archives/설계보고서](Archives/설계보고서.md) |
| 초기 앱 구상 문서 | 프로젝트 최초 기획서 | [note-app-spec](Archives/note-app-spec.md) |

## 문서 체계 재편으로 이동한 문서군

3층 위계 도입과 무버전 단일 파일 체제 전환에 따라 아래 문서군이 현행 영역에서 여기로 옮겨졌다. 폐기 배너는 달지 않는다 — 물리적 격리와 이 인덱스의 경고가 그 역할을 한다.

| 문서군 | 파일 수 | 원 위치 | 이동 사유 |
|---|---|---|---|
| Master HLD + 모듈 HLD | 20 | `HLD/` | HLD 층 자체를 폐기했다. 역할은 [Overview](Overview.md)(조망·모듈 지도)와 [ADR 원장](Decisions.md)(결정 이유), 각 [Spec](Specs.md)(모듈 계약)이 나눠 승계했다 |
| 구버전 모듈 Spec | 45 | `Specs/{도메인}/` | 설계·정의 문서를 무버전 단일 파일 + git 이력 체제로 전환했다. 도메인별 현행 파일 하나만 현행 영역에 남는다 |
| 좌표 검증 가이드 | 1 | `Guidelines/` | 규정하는 좌표 모델이 현행 Spec 의 좌표 공간 체인과 어긋나 규범으로 성립하지 않는다. 오류 사례·디버깅·FAQ 가 다루는 검증 API 는 현행 코드에 없고, 그중 위치 좌표의 부호 · 상한 검사는 현행 계약과 반대다. 좌표 환산 입력의 정의역은 [Domain Model Spec](Specs/domain-model/docunote-domain-model-spec.md) §3.13.6 이 계약으로 싣는다 |
| Compose Preview 가이드라인 | 1 | `Guidelines/` | 규정한 관용구가 현행 코드에 하나도 남아 있지 않다 |
| Jetpack Compose 마이그레이션 계획서 | 1 | `Plan/` | 마이그레이션 종료로 계획의 수명이 끝났다 (`Plan/` 디렉토리 소멸) |
| Library 수동 테스트 매트릭스 v1.0 | 1 | `QA/` | 후속 매트릭스가 명시적으로 승계했다 |
| 수동 테스트 매트릭스 (현행이던 2종) | 2 | `QA/` | 특정 릴리스 시점의 화면 구성과 실행 절차를 그대로 고정한 기록이라 현행성을 잃었다. 현행 수동 검증 문서는 없으며, [QA 인덱스](QA.md)가 테스트 실행·검증 문서의 수신처로 존치한다 |
| 저장 실패 복구 사슬 실기기 검증 절차 (M1~M21) | 1 | 코드 저장소 `docs/recovery/` (Wiki 밖) | 문서가 코드 저장소 `docs/` 로 합쳐지며([ADR-0183](Decisions/ADR-0183-단일코드저장소통합과Wiki단방향미러.md)) Wiki 트리 밖에 따로 있던 절차서를 문서 체계 안으로 옮겼다. 한 이슈(저장 실패 복구 사슬)의 실기기 검증을 위해 쓴 절차라 이후 코드 변경과의 정합이 검증되지 않았다 — 현행 수동 검증 문서는 여전히 없다 |

이동한 문서 중에는 이미 파기된 규범을 현행 정책으로 인용하는 것이 있다 — 수동 테스트 매트릭스 2종의 "기존 버전 파일 편집 금지" 인용이 그렇고, 그 조항은 [ADR-0016](Decisions/ADR-0016-설계문서무버전단일파일체제.md)으로 파기됐다. 사료는 동결이라 그 문안을 고쳐 쓰지 않는다. 인용 금지 경고와 물리적 격리가 그 역할을 대신한다.

## 하위 인덱스의 "최신" 표기는 무효다

하위 사료군 인덱스 중 일부는 특정 버전을 "현재 최신 버전"으로 소개한다. 그 표기는 무효다 — Archives 의 어떤 문서도 현행판이 아니며, 사료군 안에서의 상대적 최신일 뿐이다. 하위 인덱스가 가리키는 경로 중에는 이미 존재하지 않는 것도 있다. 사료의 문안은 고쳐 쓰지 않는다. 링크는 현행 링크 형식으로 맞춰 두되, 대상이 사라진 경로는 그대로 둔다.

## 알려진 공백

UI Layer 조립 순서(EditorCanvas 가 ViewportCalculator·RenderingPipeline·graphicsLayer·EditorInputLayer 를 조립하는 순서)를 규정하는 현행 문서는 없다. Renderer Spec 은 이 범위를 자신의 범위 밖으로 선언하고 Overview 모듈 지도의 '문서 없음' 공백으로 위임하며, 사료는 규범이 아니다. 이 공백을 메우는 UI 조립 Spec 신설은 2층 확산 대상이며, 그 승계 원천은 [UI HLD v2.0](Archives/HLD/Modules/UI/ui-module-hld-v2.0.md) 이다.
