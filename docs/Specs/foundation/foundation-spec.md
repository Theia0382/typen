# Foundation Spec

## 메타데이터

| 항목 | 내용 |
|---|---|
| Date | 2026-09-27 |
| Status | Draft |
| Scope | DI·로깅 기반 — Koin 컨테이너 기동, 인스턴스 수명(앱 프로세스 · 편집 스코프 · 조회마다 · ViewModel 저장소 소유자)의 배치, 편집 스코프와 앱 수명 코루틴 스코프의 계약, 이름 붙은 한정자, 로깅 포트와 그 Android 구현 객체의 빌드별 출력, 계층별 로깅 수단 규칙 |
| Bounded Context | DI·로깅 기반 (`di` · `platform/logging/api` · `platform/logging/android`, 컨테이너를 기동하는 앱 클래스) — 어느 타입을 어느 구현으로 결선하는지의 목록은 DI 모듈 코드가 정본이다 |
| Related | [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md), [Library Spec](../library/library-spec.md), [Editor Spec](../editor/editor-spec.md), [Image Spec](../image/image-spec.md), [Renderer Spec](../renderer/renderer-spec.md), [LayoutEngine Spec](../layout-engine/layout-engine-spec.md), [Export Spec](../export/export-spec.md), [사용자 설정 Spec](../preferences/preferences-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목(`##` · `###` · `####`)에는 등급을 표기한다. 무표기 절은 금지된다 — 예외는 문서 머리의 메타데이터 표와 본 "§0 표기 규약" 절 자신뿐이다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "foundation Spec §N" 이 성립하기 위한 전제)
- 규칙 ID 는 접두 `FND-INV` 를 쓰며 본 문서의 이력 전체에서 전역 유일하다 — 폐기된 ID 도 재사용하지 않고, 의미가 바뀌면 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) §4.2 모듈 표이며, 본 문서는 자기 모듈의 의존 관계를 §2.2 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반(`{경로.kt:심볼}`)으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다.
- "single" · "scoped" · "factory" · "viewModel" 은 Koin 정의 종류를 뜻한다 — 각각 앱 프로세스당 하나 · 스코프 인스턴스당 하나 · 조회마다 새로 · ViewModel 저장소 소유자당 하나다. "앱 수명" 은 앱 프로세스 수명이다.

---

## 1. Purpose 와 경계 [계약]

코드 대응(대표 앵커 — 컨테이너 기동 · 로깅 포트): `app/src/main/java/com/starpiece/typen/TypenApplication.kt:onCreate` · `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:Logger`

### 1.1 목적 [계약]

앱의 객체 그래프를 조립하는 배선과, 모듈 코드가 Android 에 묶이지 않고 로그를 남기게 하는 로깅 추상을 제공한다. 배선은 Koin 모듈로 선언하며([ADR-0008](../../Decisions/ADR-0008-KoinDI채택.md)), 각 인스턴스를 얼마나 오래 둘지를 정의 종류(single · scoped · factory · viewModel)로 정한다.

이 문서는 그 수명 배치의 현행(§4), 모듈 밖 코드가 기대는 두 스코프 — 편집 화면 동안 사는 편집 스코프와 프로세스 동안 사는 앱 수명 코루틴 스코프 — 의 계약(§3), 이름 붙은 한정자(§2.3), 로깅 포트와 그 Android 구현의 빌드별 출력 · 계층별 로깅 수단(§5)을 규정한다.

코드 대응: `app/src/main/java/com/starpiece/typen/TypenApplication.kt:TypenApplication` · `app/src/main/java/com/starpiece/typen/di/ViewModelModule.kt:viewModelModule` · `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:AndroidLogger`

### 1.2 경계와 범위 밖 [계약]

**본 문서가 소유하는 것**: 컨테이너 기동과 모듈 등록(§3 FND-INV2), 정의 종류별 수명 배치와 상태 보유 single(§4), 편집 스코프의 수명과 스코프 안 정의(§3 FND-INV3 · FND-INV4), 앱 수명 코루틴 스코프의 성질(§3 FND-INV5), 이름 붙은 한정자(§2.3), 로깅 포트 · 무동작 구현 · 세대 식별 키 · Android 구현 객체의 빌드별 출력과 계층별 로깅 수단 규칙(§3 FND-INV7 · FND-INV8 · §5).

**배선 목록과 각 인스턴스의 의미는 소유 문서로 위임한다.**

| 대상 | 정본 |
|---|---|
| 어느 타입을 어느 구현으로 · 어떤 인자로 결선하는가 (배선 목록) | DI 모듈 코드(§8) — 이 문서는 목록을 복제하지 않는다 |
| 편집 스코프를 얻고 닫는 합성 절차 · 편집 ViewModel 획득 · 세션 주입과 재-layout 채택 | [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9.3 · §9.4 |
| 편집 스코프 묶음의 문서가 재-layout 산출이어야 하는 이유 | [Overview](../../Overview.md) §5.2 렌더·install 대상 문서 산출 행 |
| 앱 수명 스코프에서 도는 편집 쪽 작업 — 일시 정지 즉시 저장 · 사용자 개시 수동 저장 · 복구 스냅샷 폐기 | [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9.2 · §9.5 · [Editor Spec](../editor/editor-spec.md) §21.6 |
| 앱 수명 스코프에서 도는 Library 작업 — 초기 로드 · 썸네일 생성 · 뷰포트 앵커 영속 | [Library Spec](../library/library-spec.md) §5.4 · §6.2 · §6.3 · §10.3 · §15.3 |
| 앱 수명 스코프에서 도는 사용자 설정 작업 — 관찰 공유 · 기록 · DataStore 실행 | [사용자 설정 Spec](../preferences/preferences-spec.md) §6 · §5.2 |
| 획 · 이미지 원본의 수명 — 앱 수명 보유자 없이 문서와 한 쌍인 본문 저장소가 원본 키로 쥐고, 원본 키의 도달성으로 산다 | [Domain Model Spec](../domain-model/domain-model-spec.md) §12.4 · [Image Spec](../image/image-spec.md) §13 |
| Paint 풀의 측정 · 래스터 역할과 폰트 해석기 | [Renderer Spec](../renderer/renderer-spec.md) §9.1 · §9.2 |
| 로그 작성 요령 — 레벨 · 예외 로깅 · 프레임 경로 로깅 금지 · DEBUG 가드 | [에러 처리 가이드](../../Guidelines/에러처리가이드.md) §6 |

코드 대응: `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` · `app/src/main/java/com/starpiece/typen/di/DomainModule.kt:domainModule` · `app/src/main/java/com/starpiece/typen/di/PresentationModule.kt:presentationModule` · `app/src/main/java/com/starpiece/typen/di/ViewModelModule.kt:viewModelModule`

### 1.3 종단 시나리오 [계약]

**앱 시작과 첫 조회** — 앱 클래스가 컨테이너를 한 번 시작하고, 인스턴스는 처음 조회될 때 만들어진다.

```mermaid
sequenceDiagram
    participant A as 앱 클래스
    participant K as Koin 컨테이너
    participant C as 조회하는 쪽 (화면 · 다른 정의)
    A->>K: 시작 — 컨테이너 로거(빌드별 수준 — §5.2) · Application Context · 모듈 4개 등록
    Note over K: 정의만 등록된다 — 미리 만드는 인스턴스는 없다
    C->>K: 조회 (예: Library 저장소)
    K->>K: single 이 아직 없으면 이때 만들어 보관한다 — 생성자 의존도 같은 방식으로 해석
    K-->>C: 인스턴스
```

**편집 진입 · 재생성 · 이탈** — 편집 스코프는 편집 콘텐츠 composition 과 함께 살고, 편집 ViewModel 은 백 스택 항목과 함께 산다(§3 FND-INV3 · FND-INV4).

```mermaid
sequenceDiagram
    participant H as 편집 진입 호스트 (composition)
    participant S as 편집 스코프
    participant V as 편집 ViewModel (백 스택 항목 소유)
    H->>S: 스코프 얻기 (한정자 editor · id 는 editor- 접두 + 항목 id)
    H->>S: 공유 의존 묶음 조회 (로드 문서)
    S->>S: 처음이면 조립 — 렌더 스택 조립 함수 호출(스코프 LayoutEngine 으로 재-layout 포함)
    H->>V: ViewModel 획득 (묶음 · 항목 id) — 처음이면 생성하며 편집 엔진도 이때 조립
    Note over H,V: Activity 재생성 — composition 만 새로 선다
    H->>S: 떠나는 composition 이 스코프를 닫는다 (레지스트리에서 빠짐)
    H->>S: 새 composition 이 같은 id 로 다시 얻는다 → 새 스코프 · 새 묶음
    H->>V: 같은 ViewModel 이 새 묶음의 재-layout 문서와 LayoutEngine 을 채택 (편집 엔진 재바인딩)
    Note over H,V: 백 스택 pop — composition 을 떠나며 스코프를 닫고 ViewModel 은 백 스택 항목과 함께 정리된다
```

코드 대응: `app/src/main/java/com/starpiece/typen/TypenApplication.kt:onCreate` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/main/java/com/starpiece/typen/di/ViewModelModule.kt:viewModelModule` · `app/src/main/java/com/starpiece/typen/application/viewmodel/EditorViewModel.kt:adoptRelayout`

---

## 2. 공개 인터페이스 [계약]

코드 대응(대표 앵커 — 로깅 포트 · 편집 스코프 한정자 · 공유 의존 묶음): `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:Logger` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:EDITOR_SCOPE_QUALIFIER` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:EditorDependencies`

### 2.1 Inbound — 제공하는 API [계약]

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| 로깅 포트 `Logger` — `verbose` · `debug` · `info` · `warning` · `error` | 태그와 메시지 문자열로 로그를 남기는 Android 비의존 포트. `debug` · `warning` · `error` 가 선택 인자로 예외를 받는다(§5.1) | `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:Logger` · `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:debug` · `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:warning` · `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:error` |
| 무동작 구현 `NoOpLogger` | 모든 호출을 무시하는 단일 객체 — 로그 발신자의 생성자 기본값이며, 자동 저장 오케스트레이터의 무동작 구성이 쓴다(§5.1) | `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/NoOpLogger.kt:NoOpLogger` |
| 세대 식별 키 `identityHex(any)` | 객체의 참조 동일성 해시를 16진 문자열로 돌려준다 — 로그에 객체 세대를 싣는 진단 보조이며 판단 근거로 쓰이지 않는다(§5.1) | `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/IdentityHex.kt:identityHex` |
| 로깅 포트의 Android 구현 객체 `AndroidLogger` | 로깅 포트를 구현하는 `object` — 앱 코드의 플랫폼 로그 출력 지점이다. 렌더링과 화면 코드는 직접 부르고, DI 는 같은 객체를 앱 수명 single 로 포트에 결선한다. 빌드별 출력 판정과 하한은 같은 파일에, 하한을 Koin 수준으로 옮기는 컨테이너 로거 수준은 앱의 DI 패키지에 있다(§5.2) | `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:AndroidLogger` · `app/src/main/java/com/starpiece/typen/di/ContainerLogLevel.kt:containerLogLevel` · `app/src/main/java/com/starpiece/typen/di/DomainModule.kt:domainModule` |
| 편집 스코프 한정자 `EDITOR_SCOPE_QUALIFIER` | 편집 스코프의 한정자 `editor` — 편집 진입 호스트가 이 한정자와 스코프 id 로 스코프를 얻는다(§3 FND-INV3) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:EDITOR_SCOPE_QUALIFIER` |
| 공유 의존 묶음 `EditorDependencies` | 편집 스코프가 소유하는 유일한 정의(scoped) — 렌더 스택 조립 함수가 만든 스택에서 편집 화면이 쓰는 부분(스코프 LayoutEngine 이 재-layout 한 문서 · LayoutEngine · 도형 · 이미지 렌더러 · 렌더 파이프라인)과 화면 원본 이미지 비트맵 면(`ScreenOriginalBitmaps` — 이미지 렌더러가 쓰는 비트맵 캐시와 같은 인스턴스) · 가시 영역 계산 · 입력 좌표 해석을 담는다. 가시 영역 계산과 입력 좌표 해석은 페이지 배열 축마다 인스턴스가 하나씩이며 축을 받는 접근자 `viewportCalculatorFor(axis)` · `inputCoordinateResolverFor(axis)` 가 인터페이스 타입으로 내준다([Renderer Spec](../renderer/renderer-spec.md) §25) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:EditorDependencies` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:viewportCalculatorFor` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:inputCoordinateResolverFor` |
| DI 모듈 `dataModule` · `domainModule` · `presentationModule` · `viewModelModule` | 앱 클래스가 컨테이너 시작 때 네 모듈을 한 번 등록한다(§3 FND-INV2) — 모듈별 배치는 §4.1 | `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` · `app/src/main/java/com/starpiece/typen/di/DomainModule.kt:domainModule` · `app/src/main/java/com/starpiece/typen/di/PresentationModule.kt:presentationModule` · `app/src/main/java/com/starpiece/typen/di/ViewModelModule.kt:viewModelModule` |
| 이름 붙은 한정자 5종과 편집 스코프 한정자 | §2.3 | `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:EDITOR_SCOPE_QUALIFIER` |

소비자 — 로깅 포트: 레이아웃 엔진 · 편집 엔진 구현, 편집 · 손글씨 · 도형 · 이미지 ViewModel(편집 ViewModel 은 받은 포트를 원본 상주 관리자에 넘긴다), Library 화면 상태 보유자, 파일 연산 · 문서 직렬화기 · Library 저장소와 그 저장소들, 자동 저장 재료와 오케스트레이터, 최근 사용 색 보유자, 기본 페이지 배열 축 보유자, 뷰포트 앵커 보유자 · 문서별 페이지 배열 축 보유자(둘 다 받은 포트를 최신값 영속 구성요소에 넘긴다)(§5.3). Android 구현 객체: presentation 의 로그 호출 전부와 앱 기동(컨테이너 로거 수준)(§5.3 · §5.2). 세대 식별 키: 편집 엔진 · 레이아웃 엔진 구현, 콘텐츠 캔버스, 편집 진입 호스트. 편집 스코프 한정자 · 공유 의존 묶음: 편집 진입 호스트와 Editor 화면([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9.3 · §10.1).

코드 대응: `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/LayoutEngineImpl.kt:LayoutEngineImpl` · `app/src/main/java/com/starpiece/typen/domain/editor/EditorEngineImpl.kt:EditorEngineImpl` · `app/src/main/java/com/starpiece/typen/application/preferences/RecentColorController.kt:RecentColorController` · `app/src/main/java/com/starpiece/typen/application/preferences/DefaultPageFlowAxisController.kt:DefaultPageFlowAxisController` · `app/src/main/java/com/starpiece/typen/application/library/ViewportAnchorController.kt:ViewportAnchorController` · `app/src/main/java/com/starpiece/typen/application/library/PageFlowAxisController.kt:PageFlowAxisController` · `app/src/main/java/com/starpiece/typen/application/library/LatestValuePersister.kt:LatestValuePersister` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen`

### 2.2 Outbound — 의존하는 타 모듈 API [계약]

DI 모듈은 배선 대상인 거의 모든 모듈의 구현 클래스를 참조한다 — 그 목록은 DI 모듈 코드가 정본이다(§1.2). 아래는 이 문서의 규칙이 기대는 타 모듈 API 다.

| 의존 API | 소유 모듈 (Spec) | 코드 대응 |
|---|---|---|
| 문서 재-layout `layoutDocument` — 공유 의존 묶음 조립이 부르는 렌더 스택 조립 함수가 로드 문서를 스코프 LayoutEngine 으로 재-layout 한다 | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §13.5 | `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/LayoutEngine.kt:layoutDocument` |
| density → DPI 등식 `densityToDpi` — 콘텐츠 캔버스가 화면 밀도에서 래스터 DPI 를 산출해 매체 문맥에 싣는다(묶음 조립은 DPI 를 산출하지 않는다) | [Overview](../../Overview.md) §5.2 | `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/DpiConstants.kt:densityToDpi` |
| 렌더 스택 조립 함수 `RenderStackAssembler` (편집 화면 `assemble` · PDF · 썸네일 `assembleIsolated`) · 폰트 해석기 `FontResolver` — 조립 함수는 앱 수명 single 로 결선되고 폰트 해석기 · 로깅 포트를 받는다 | [Renderer Spec](../renderer/renderer-spec.md) §11.10 · §9.2 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:RenderStackAssembler` · `core/typography/src/main/kotlin/com/starpiece/typen/core/typography/FontResolver.kt:FontResolver` |
| 재-layout 채택 `adoptRelayout` · 편집 엔진의 LayoutEngine 재바인딩 `rebindLayoutEngine` — 편집 스코프보다 오래 사는 편집 ViewModel 이 새 묶음과 세대를 맞추는 표면 | [Editor Spec](../editor/editor-spec.md) · [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9.4 | `app/src/main/java/com/starpiece/typen/application/viewmodel/EditorViewModel.kt:adoptRelayout` · `app/src/main/java/com/starpiece/typen/domain/editor/EditorEngine.kt:rebindLayoutEngine` |
| 이미지 비트맵 캐시 `ImageBitmapCache` · 썸네일 메모리 캐시 `ThumbnailBitmapCache` — 상태 보유 single(§4.1) | [Image Spec](../image/image-spec.md) §5.3 · [Library Spec](../library/library-spec.md) §6.6 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:ImageBitmapCache` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/library/ThumbnailBitmapCache.kt:ThumbnailBitmapCache` |
| 앱 수명 연산 실행기 `CompletingOperations` · 결과 알림 포트 `UserNotifier` ← `ToastUserNotifier` · SAF 결선 컴포넌트 `SafDocumentTransfers` · 외부 열기 대기열 `ExternalOpenRequests`(상태 보유 single — §4.1) · Library 화면 상태 보유자 `LibraryViewModel` | [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §6.3 · §8 · UI-INV12 · [Library Spec](../library/library-spec.md) §11 | `app/src/main/java/com/starpiece/typen/application/operation/CompletingOperations.kt:CompletingOperations` · `core/ui/src/main/kotlin/com/starpiece/typen/core/ui/notice/ToastUserNotifier.kt:ToastUserNotifier` · `app/src/main/java/com/starpiece/typen/presentation/saf/SafDocumentTransfers.kt:SafDocumentTransfers` · `app/src/main/java/com/starpiece/typen/presentation/compose/navigation/ExternalOpenRequests.kt:ExternalOpenRequests` · `app/src/main/java/com/starpiece/typen/application/library/LibraryViewModel.kt:LibraryViewModel` |
| 최근 사용 색 보유자 `RecentColorController` · 기본 페이지 배열 축 보유자 `DefaultPageFlowAxisController` · 사용자 설정 DataStore(생성 함수 `createUserPreferencesDataStore`) — 상태 보유 single(§4.1) | [사용자 설정 Spec](../preferences/preferences-spec.md) §6 · §5 | `app/src/main/java/com/starpiece/typen/application/preferences/RecentColorController.kt:RecentColorController` · `app/src/main/java/com/starpiece/typen/application/preferences/DefaultPageFlowAxisController.kt:DefaultPageFlowAxisController` · `app/src/main/java/com/starpiece/typen/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore` |
| 뷰포트 앵커 보유자 `ViewportAnchorController` · 문서별 페이지 배열 축 보유자 `PageFlowAxisController` — 상태 보유 single(§4.1). 두 보유자의 영속 대기 맵은 각자 가진 최신값 영속 구성요소 `LatestValuePersister` 인스턴스에 있다 | [Library Spec](../library/library-spec.md) §15.3 · §16.3 | `app/src/main/java/com/starpiece/typen/application/library/ViewportAnchorController.kt:ViewportAnchorController` · `app/src/main/java/com/starpiece/typen/application/library/PageFlowAxisController.kt:PageFlowAxisController` · `app/src/main/java/com/starpiece/typen/application/library/LatestValuePersister.kt:LatestValuePersister` |

### 2.3 이름 붙은 한정자 [계약]

같은 타입의 정의가 둘 이상이거나(Json 3벌), 범용 타입의 앱 전역 값(코루틴 스코프 · 캐시 디렉터리)을 등록할 때 이름 붙은 한정자로 가른다. Paint 풀은 DI 정의가 없다 — 측정 풀은 렌더 스택 조립 함수가, 래스터 풀은 텍스트 렌더러가 만든다.

| 한정자 | 등록 타입 · 종류 | 내용 | 조회하는 쪽 |
|---|---|---|---|
| `libraryIndexJson` | Json · single | 들여쓰기 출력 · 모르는 키 무시 · 기본값 인코딩 | Library 인덱스 저장소(인덱스 파일) |
| `typenManifestJson` | Json · single | 모르는 키 무시 · 기본값 인코딩, 들여쓰기 없음 | Library 인덱스 저장소(manifest 부분 파싱) |
| `saveFailureJson` | Json · single | 모르는 키 무시 · 기본값 인코딩, 들여쓰기 없음 | 저장 실패 마커 저장소 · 복구 사이드카 저장소(meta) · 사용자 설정 DataStore 생성(직렬화기) · 뷰포트 앵커 사이드카 저장소 · 페이지 배열 축 사이드카 저장소 |
| `applicationScope` | 코루틴 스코프 · single | SupervisorJob + IO 디스패처(§3 FND-INV5) | Library 저장소, 사용자 설정 DataStore 생성, 최근 사용 색 보유자, 기본 페이지 배열 축 보유자, 뷰포트 앵커 보유자, 문서별 페이지 배열 축 보유자, 앱 수명 연산 실행기, 편집 진입 호스트 |
| `appCacheDir` | 파일 · single | Application Context 의 캐시 디렉터리 | Library 저장소(썸네일 디스크 캐시 · Import 스테이징의 루트) |
| `editor` (스코프 한정자) | 스코프 정의 | 공유 의존 묶음 하나를 담는 편집 스코프(§3 FND-INV3) | 편집 진입 호스트 |

한정자 이름의 정의 위치는 둘로 갈린다. 편집 스코프 한정자는 상수로 한 번 정의되고, 나머지 다섯은 정의 자리와 조회 자리에 각각 문자열로 적힌다 — `applicationScope` 는 DI 모듈 두 파일(데이터 · ViewModel 모듈)과 편집 진입 호스트, 세 파일에 같은 문자열이 있다.

코드 대응: `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` · `app/src/main/java/com/starpiece/typen/di/ViewModelModule.kt:viewModelModule` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:EDITOR_SCOPE_QUALIFIER` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenHost.kt:applicationScope`

---

## 3. 핵심 규칙 [계약]

| ID | 규칙 | 코드 대응 |
|---|---|---|
| FND-INV1 | **배선은 DI 모듈에만 있고, domain · data · application 코드는 Koin 을 모른다.** 세 계층의 클래스는 협력자를 생성자 인자로 받으며 Koin 을 import 하지 않는다 — data 가 쓰는 앱 수명 스코프 · 캐시 디렉터리 · Json 설정 · 라이브러리 디렉터리 공급 함수도 DI 모듈이 인자로 넘긴다. domain 은 Android 프레임워크도, 앱 빌드가 생성하는 클래스(BuildConfig · R · Manifest)도 참조하지 않는다 — 빌드 종류에 따라 domain 의 동작이 바뀌지 않는다. 순수 Kotlin 모듈(`core/document` · `core/layout`)은 클래스패스에 이것들이 없어 컴파일이 막고, `app` 에 남은 domain 은 소스 게이트가 지킨다 | `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:LocalLibraryRepository` · `app/src/test/java/com/starpiece/typen/domain/DomainPlatformIndependenceGateTest.kt:DomainPlatformIndependenceGateTest` |
| FND-INV2 | **컨테이너는 앱 프로세스가 시작될 때 앱 클래스가 한 번, 모듈 4개로 시작한다.** 인스턴스는 처음 조회될 때 만들어지고(미리 만드는 정의는 없다), 모듈 사이 참조도 조회 시점에 해석되므로 등록 순서와 무관하다. 정의가 빠진 의존은 컴파일이 아니라 그 의존을 처음 조회하는 실행 시점에 실패한다([ADR-0008](../../Decisions/ADR-0008-KoinDI채택.md)). 네 모듈을 실어 공유 의존 묶음과 편집 ViewModel 을 실제로 조립해 보는 테스트는 있으나, 모든 정의의 해석을 한 번에 검사하는 테스트는 없다 | `app/src/main/java/com/starpiece/typen/TypenApplication.kt:onCreate` · `app/src/test/java/com/starpiece/typen/di/EditorScopeRelayoutAdoptionGuardTest.kt:editorScopeAdoptsRelaidDocumentAsViewModelInitialDocument` · `app/src/test/java/com/starpiece/typen/di/CrossMediaLayoutChainGuardTest.kt:screenPdfThumbnailChainsAgreeOnLineBoundaries` |
| FND-INV3 | **편집 스코프는 편집 콘텐츠 composition 동안 산다.** 한정자는 `editor` 이고 스코프 id 는 얻는 쪽이 정한다(편집 진입 호스트는 `editor-` 뒤에 항목 id). 스코프가 소유하는 정의는 공유 의존 묶음 하나(scoped)이며, 스코프 인스턴스마다 처음 조회에서 만든 묶음 하나를 보관한다 — 같은 스코프에서 다른 문서를 인자로 다시 조회해도 처음 묶음이 돌아온다. 묶음 조립은 DPI 를 산출하지 않고(렌더 경로의 dpi 는 콘텐츠 캔버스의 매체 문맥 하나 — [Renderer Spec](../renderer/renderer-spec.md) §8.2), 렌더 스택을 앱 수명 single 인 렌더 스택 조립 함수로 한 번 만들어(가시 영역 계산 · 입력 좌표 해석을 겸하는 인스턴스만 직접 만든다) 그 일부를 묶음에 담으므로 협력자의 수명은 묶음과 같다 — 조립 함수와 협력자가 참조하는 앱 수명 single(폰트 해석기 · 이미지 비트맵 캐시 · 로깅 포트 구현)만 스코프와 무관하게 공유된다([ADR-0262](../../Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md)). 편집 진입 호스트는 composition 을 떠날 때 스코프를 닫는다 — Activity 재생성으로 composition 이 새로 설 때도 닫힌다. 닫힌 스코프는 컨테이너의 스코프 목록에서 빠지므로 같은 id 로 다시 얻으면 새 스코프와 새 묶음이 만들어진다. 같은 id 로 스코프를 얻는 두 편집 콘텐츠가 함께 합성되어 있으면 둘은 같은 스코프 인스턴스와 묶음을 공유하고, 먼저 떠나는 쪽이 그 스코프를 닫는다. 합성 절차는 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9.3 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:EDITOR_SCOPE_QUALIFIER` · `app/src/main/java/com/starpiece/typen/di/ViewModelModule.kt:viewModelModule` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` |
| FND-INV4 | **편집 ViewModel 은 편집 스코프보다 오래 산다.** 편집 · 손글씨 · 도형 · 이미지 ViewModel 은 viewModel 정의로 등록되어 합성 자리의 ViewModel 저장소 소유자(백 스택 항목)당 하나이며 편집 스코프에 속하지 않는다. 편집 엔진(Undo 이력 보유)은 편집 ViewModel 을 만들 때 그 묶음의 LayoutEngine 으로 한 번 조립되어 ViewModel 과 같이 산다. 그래서 Activity 재생성처럼 composition 만 새로 서면 같은 ViewModel 이 새 스코프의 새 묶음을 만나며, 편집 ViewModel 은 새 묶음의 재-layout 문서와 LayoutEngine 을 채택하고 편집 엔진의 LayoutEngine 참조를 그 엔진으로 재바인딩한다([ADR-0066](../../Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md), 절차는 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9.4) | `app/src/main/java/com/starpiece/typen/di/ViewModelModule.kt:viewModelModule` · `app/src/main/java/com/starpiece/typen/application/viewmodel/EditorViewModel.kt:adoptRelayout` · `app/src/main/java/com/starpiece/typen/domain/editor/EditorEngine.kt:rebindLayoutEngine` · `app/src/test/java/com/starpiece/typen/di/EditorEngineRebindWiringSourceGateTest.kt:adoptRelayoutCallsRebindLayoutEngineBeforeSetDocument` |
| FND-INV5 | **앱 수명 코루틴 스코프는 취소되지 않고 예외 처리기가 없다.** 한정자 `applicationScope` 의 single 로 SupervisorJob + IO 디스패처다. 앱 코드에 이 스코프를 취소하는 곳이 없어 프로세스와 함께 끝나며, 화면 · ViewModel 의 수명과 무관하게 띄운 작업이 완주한다. 한 자식의 실패가 형제를 취소하지는 않지만, 예외 처리기가 없으므로 자식에서 새는 예외는 앱을 종료시킨다 — 이 스코프에 작업을 띄우는 자리가 예외를 흡수해야 한다([ADR-0050](../../Decisions/ADR-0050-사용자개시저장의장수명scope실행계약.md)). 띄우는 자리는 Library 저장소의 초기 로드 · 썸네일 생성, 편집 진입 호스트의 일시 정지 즉시 저장 · 사용자 개시 수동 저장 · 복구 스냅샷 폐기, 최근 사용 색 보유자 · 기본 페이지 배열 축 보유자의 관찰 공유 · 기록, 뷰포트 앵커 보유자 · 문서별 페이지 배열 축 보유자의 영속 시도(두 보유자가 쓰는 최신값 영속 구성요소가 띄운다), 사용자 설정 DataStore 의 실행, 앱 수명 연산 실행기가 맡는 사용자 확인 문서 연산(SAF 결선 컴포넌트 · 앱 진입 Activity · Library 화면 상태 보유자가 블록을 넘긴다)이다. 앱 수명 연산 실행기에 넘기는 블록은 취소 외 예외를 스스로 잡아 알림 · 로그로 바꾼다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) UI-INV12). 사용자 개시 수동 저장과 복구 스냅샷 폐기는 작업 전체를 예외 흡수로 감싸고, 일시 정지 즉시 저장은 감싸지 않은 채 저장 오케스트레이터가 저장소 호출의 예외를 흡수하는 데 기댄다. 최근 사용 색 보유자는 기록 예외를 흡수하고 관찰 실패를 빈 목록으로 대체하고, 기본 페이지 배열 축 보유자는 기록 예외를 흡수하고 관찰 실패를 초기값으로 대체하며, 사용자 설정 DataStore 의 읽기 · 쓰기 실패는 그 관찰 · 기록으로 전파되어 보유자가 흡수한다([사용자 설정 Spec](../preferences/preferences-spec.md) §6 · §5.3). 최신값 영속 구성요소는 영속 시도의 취소 외 예외를 흡수해 로깅 포트로 남긴다([Library Spec](../library/library-spec.md) §15.3 · §16.3). Library 작업의 흡수는 [Library Spec](../library/library-spec.md) §6.3 · §10.4 | `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:initJob` · `app/src/main/java/com/starpiece/typen/data/library/thumbnail/LibraryThumbnailLifecycle.kt:launch` · `app/src/main/java/com/starpiece/typen/application/library/LatestValuePersister.kt:submit` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/AutoSaveEffect.kt:AutoSaveEffect` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenHost.kt:onManualSave` · `app/src/main/java/com/starpiece/typen/application/preferences/RecentColorController.kt:recentColors` · `app/src/main/java/com/starpiece/typen/application/preferences/RecentColorController.kt:record` · `app/src/main/java/com/starpiece/typen/application/preferences/DefaultPageFlowAxisController.kt:defaultAxis` · `app/src/main/java/com/starpiece/typen/application/preferences/DefaultPageFlowAxisController.kt:set` · `app/src/main/java/com/starpiece/typen/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore` · `app/src/main/java/com/starpiece/typen/application/operation/CompletingOperations.kt:CompletingOperations` |
| FND-INV6 | **domain 의 로그 발신자는 로깅 포트만 안다.** domain 클래스는 로깅 포트를 생성자로 받고 기본값은 무동작 구현이다 — 실 구현을 넘기는 것은 DI 결선뿐이며, 포트의 Android 구현은 `platform/logging/android` 모듈에 있어 순수 Kotlin 모듈은 볼 수 없고 `domainModule` 이 앱 수명 single 로 결선한다. 렌더 스택 조립 함수(편집 화면 · PDF · 썸네일 공통)의 레이아웃 엔진 결선과 그 조립 함수의 DI 등록이 실 구현을 넘기는지는 소스 게이트가 지킨다 | `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:Logger` · `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/LayoutEngineImpl.kt:LayoutEngineImpl` · `app/src/main/java/com/starpiece/typen/di/DomainModule.kt:domainModule` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/LayoutEngineLoggerWiringSourceGateTest.kt:LayoutEngineLoggerWiringSourceGateTest` |
| FND-INV7 | **앱 코드의 로그는 Android 구현 객체 하나를 지난다.** domain · data · application 의 로그 발신자는 로깅 포트를 생성자로 받는다 — DI 가 만드는 발신자는 실 구현을 DI 결선에서 받고(생성자 기본값이 무동작 구현인 발신자와 기본값 없는 발신자가 함께 있다), 소유 클래스가 안에서 만드는 구성요소는 소유자에게서 기본값 없이 받는다. presentation 은 Android 구현 객체를 직접 부른다. 플랫폼 로그를 참조하는 파일은 그 객체의 파일 하나이고, 표준 출력(`print` · `println` · `System.out` · `System.err` · `printStackTrace`)과 `java.util.logging` 은 쓰지 않으며, 세 하위 계층은 presentation 과 거기서 나뉜 모듈(로깅의 Android 구현 · 타이포그래피 · 렌더링 · 수식 · 화면 공용)을 참조하지 않는다 — 예외는 소스 게이트가 이름으로 허용한 결과 알림 포트와 이미지 산식 · 포트뿐이다. 참조 위치는 소스 게이트가, 기본값 있는 발신자의 결선은 결선 소스 게이트가 지킨다 | `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:AndroidLogger` · `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/PlatformLogConfinementSourceGateTest.kt:PlatformLogConfinementSourceGateTest` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/LoggerWiringSourceGateTest.kt:LoggerWiringSourceGateTest` |
| FND-INV8 | **빌드별 출력은 수준으로만 정하고, 그 하한은 한 곳에 있다.** 디버그 빌드는 다섯 수준을 모두, 그 밖의 빌드(release · 측정 빌드)는 `info` · `warning` · `error` 만 플랫폼 로그로 낸다. 하한은 출력 구현 파일의 함수 하나이고, 수준별 출력 판정과 컨테이너 로거 수준(디버그 빌드 DEBUG, 그 밖 INFO)이 함께 읽는다. `info` 이상 호출은 디버그 가드 안에 두지 않는다 — 디버그 가드는 debug 이하 로그의 문자열 조립 비용을 피할 때만 쓴다 | `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:minimumLogLevel` · `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:PlatformLogSink` · `app/src/main/java/com/starpiece/typen/di/ContainerLogLevel.kt:containerLogLevel` · `app/src/main/java/com/starpiece/typen/TypenApplication.kt:onCreate` · `platform/logging/android/src/test/kotlin/com/starpiece/typen/platform/logging/android/PlatformLogSinkTest.kt:PlatformLogSinkTest` |

**Presentation 의 의존 획득**: Presentation 코드는 생성자 주입을 받지 않는 Composable · Activity 라 컨테이너에서 직접 얻는다. 두 방식이 있다.

- Composition 주입(`koinInject`) — 내비게이션 호스트(외부 열기 대기열) · Library 화면(SAF 결선 컴포넌트 · 썸네일 메모리 캐시 · Library 저장소) · 편집 진입 호스트(Library 저장소 · 문서 저장소 · 복구 스냅샷 저장소 · 저장 실패 저장소 · 뷰포트 앵커 보유자 · 문서별 페이지 배열 축 보유자 · 앱 기본 페이지 배열 축 보유자 · 앱 수명 스코프 · SAF 결선 컴포넌트 · 최근 사용 색 보유자). 편집 스코프는 편집 진입 호스트가 composition 의 컨테이너(`getKoin`)에서 얻는다. Composable 은 Koin 전역 컨텍스트를 직접 부르지 않는다(소스 게이트 `LayerBoundarySourceGateTest`).
- Activity 지연 주입(`by inject()`) — 앱 진입 Activity(앱 수명 실행기 · SAF 결선 컴포넌트 · 외부 열기 대기열).

ViewModel 은 `koinViewModel` 로 얻는다(Library 화면의 상태 보유자, 편집 진입 호스트의 편집 ViewModel, Editor 화면 편집 세션 부품 조립의 손글씨 · 도형 · 이미지 ViewModel). 내비게이션 전용 ViewModel 획득 함수는 쓰지 않는다. presentation · application 은 data 계층 구체를 import 하지 않는다(소스 게이트 `LayerBoundarySourceGateTest`).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreen` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/typen/presentation/view/MainActivity.kt:MainActivity` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/LayerBoundarySourceGateTest.kt`

**DI 패키지와 Presentation 의 의존 방향**: DI 모듈은 `core` · `platform` 의 구현(로깅 Android 구현 · 렌더 스택 조립 함수 · 이미지 비트맵 캐시 · 폰트 해석기 · 문서 저장소)과 Presentation 의 매체 출력 구현, 편집 화면 패키지의 공유 의존 묶음 · 편집 스코프 한정자를 import 해 조립한다. Presentation · Application 은 DI 패키지를 참조하지 않는다 — 공유 의존 묶음은 배선 설정이 아니라 런타임 협력자를 담는 값이라, 그것을 쓰는 편집 화면 패키지(`presentation/compose/screens/editor`)에 둔다(소스 게이트 `LayerBoundarySourceGateTest`).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:EditorDependencies` · `app/src/main/java/com/starpiece/typen/di/DomainModule.kt:domainModule` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/LayerBoundarySourceGateTest.kt`

---

## 4. 수명 선택 [계약]

코드 대응(대표 앵커 — 수명 배치가 선언되는 모듈): `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` · `app/src/main/java/com/starpiece/typen/di/ViewModelModule.kt:viewModelModule`

### 4.1 현행 배치 [계약]

**모듈별 배치** — 모듈 구분은 계층과 1:1 이 아니다(`domainModule` 이 로깅의 Android 구현을 결선하고, `viewModelModule` 이 ViewModel 밖의 앱 수명 single 과 엔진 factory 를 담는다).

| 모듈 | 주요 정의 | 종류 |
|---|---|---|
| `dataModule` | 파일 연산 · 문서 직렬화기 · 문서 저장소 · Library 저장소와 그 저장소들(인덱스 · 저장 실패 마커 · 복구 사이드카 · 뷰포트 앵커 사이드카 · 페이지 배열 축 사이드카 · 기본 표시명 생성기) · Json 3벌 · 앱 수명 스코프 · 캐시 디렉터리 · 사용자 설정 DataStore · 최근 사용 색 저장소 포트 · 기본 페이지 배열 축 저장소 포트 | 전부 single. 구체 타입과 포트 타입이 같은 인스턴스를 가리키도록 별칭 정의를 함께 둔다(파일 연산 · 직렬화기) — 포트에 없는 구체 전용 API 가 필요한 소비자는 구체 타입으로 얻는다 |
| `domainModule` | 로깅 포트 ← Android 구현 객체 | single |
| `presentationModule` | 렌더 스택 조립 함수와 PDF 출력 포트 · 썸네일 생성기 구현 · 이미지 LOD 부호화기 · 결과 알림 포트 ← Toast 구현 · SAF 제공자 호출 경계 · SAF 결선 컴포넌트 · 외부 열기 대기열 · 썸네일 메모리 캐시 | 전부 single. 조립 함수 · 출력 포트 · 썸네일 생성기는 호출마다 스택을 새로 조립하므로 상태가 없다([Export Spec](../export/export-spec.md) §3). 상태를 갖는 것은 외부 열기 대기열 · 썸네일 메모리 캐시다(아래 상태 보유 single) |
| `viewModelModule` | 폰트 해석기 · 이미지 비트맵 캐시 · 최근 사용 색 보유자 · 기본 페이지 배열 축 보유자 · 뷰포트 앵커 보유자 · 문서별 페이지 배열 축 보유자 · 앱 수명 연산 실행기 | single |
| | 도형 · 이미지 엔진 · 편집 엔진 | factory — ViewModel 생성이 부른다. 렌더 스택(측정 Paint 풀 · 텍스트 측정 · 줄바꿈 · LayoutEngine · 렌더러 · 페이지 렌더러 · 파이프라인)은 DI 정의가 아니라 렌더 스택 조립 함수가 만든다 — 편집 화면 · PDF · 썸네일 공통 |
| | 공유 의존 묶음 | scoped (편집 스코프 `editor`) |
| | Library 화면 상태 보유자 · 편집 · 손글씨 · 도형 · 이미지 ViewModel | viewModel |

**상태 보유 single** — 앱 수명 single 가운데 조회 · 호출에 따라 내용이 늘거나 바뀌는 상태를 가진 것과 그 크기 한계다. 그 밖의 single 은 주입받은 협력자와 설정만 보유한다.

| 인스턴스 | 보유 상태 | 크기 한계 | 코드 대응 |
|---|---|---|---|
| 이미지 비트맵 캐시 | 디코딩된 원본 · LOD 비트맵(LRU)과 편집 화면 보존 범위의 원본 비트맵, 손상 확정 원본 키, 진행 중 화면 디코드 요청(원본 바이트를 쥔다), 지금 편집 세션 표지 — 원본 키와 세션 표지는 약한 참조로만 기억해 키 · 원본 · 편집 ViewModel 을 붙들지 않는다([Image Spec](../image/image-spec.md) §5.3) | LRU 비트맵 바이트 합 50MB. 보존 범위의 원본 비트맵은 이 상한 밖이고 상한이 없다 — 크기는 편집 화면의 보존 범위(가시 페이지 · 띠 · 배치 고스트의 이미지)가 정한다. 진행 중 요청은 끝나거나 버려지면 원본을 놓는다 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:MAX_CACHE_SIZE_BYTES` |
| 썸네일 메모리 캐시 | 카드 썸네일 비트맵(LRU, 키는 항목 id · 썸네일 완료 시각) | 32 항목 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/library/ThumbnailBitmapCache.kt:DEFAULT_MAX_ENTRIES` |
| 외부 열기 대기열 | 외부 열기 가져오기가 등재했으나 아직 열지 않은 항목 id 목록 | 등재됐으나 열지 않은 외부 열기 수 — 내비게이션 호스트가 열면 그 id 를 꺼낸다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §6.3) | `app/src/main/java/com/starpiece/typen/presentation/compose/navigation/ExternalOpenRequests.kt:ExternalOpenRequests` |
| 폰트 해석기 | 내장 폰트 패밀리(처음 쓸 때 한 번 빌드) | 내장 폰트 자산 집합으로 고정 | `core/typography/src/main/kotlin/com/starpiece/typen/core/typography/FontResolver.kt:FontResolver` |
| Library 저장소 | 항목 목록 · 썸네일 수명 부품의 항목별 진행 중 썸네일 작업과 썸네일 실패 기억 | 항목 목록은 라이브러리 문서 수, 작업은 끝나면 제거된다([Library Spec](../library/library-spec.md) §6.2), 실패 기억은 실패한 항목 id 뿐이고 그 항목의 새 생성 요청 · 성공 · 삭제에서 빠진다(§6.4) | `app/src/main/java/com/starpiece/typen/data/library/thumbnail/LibraryThumbnailLifecycle.kt:jobs` · `app/src/main/java/com/starpiece/typen/data/library/thumbnail/LibraryThumbnailLifecycle.kt:failed` |
| 최근 사용 색 보유자 | 최근 사용 색 목록을 담은 관찰 상태 흐름 | 최대 6개 — 목록 상한([사용자 설정 Spec](../preferences/preferences-spec.md) §4) | `app/src/main/java/com/starpiece/typen/application/preferences/RecentColorController.kt:recentColors` · `app/src/main/java/com/starpiece/typen/domain/preferences/RecentColorPolicy.kt:CAPACITY` |
| 기본 페이지 배열 축 보유자 | 앱 기본 축의 관찰 상태 흐름 | 값 하나 | `app/src/main/java/com/starpiece/typen/application/preferences/DefaultPageFlowAxisController.kt:defaultAxis` |
| 뷰포트 앵커 보유자 | 영속 시도가 끝나지 않은 항목별 앵커 목표(기록 또는 지움)를 담은 영속 대기 맵 — 보유자가 가진 최신값 영속 구성요소 인스턴스에 있다 | 진행 중인 기록 수 — 영속 시도가 끝나면(성공 · 흡수된 실패 모두) 그 시도가 반영한 목표가 아직 최신일 때 항목이 빠진다([Library Spec](../library/library-spec.md) §15.3) | `app/src/main/java/com/starpiece/typen/application/library/ViewportAnchorController.kt:ViewportAnchorController` · `app/src/main/java/com/starpiece/typen/application/library/LatestValuePersister.kt:pending` |
| 문서별 페이지 배열 축 보유자 | 영속 시도가 끝나지 않은 항목별 축 목표를 담은 영속 대기 맵 — 뷰포트 앵커 보유자와 같은 구성요소의 별도 인스턴스 | 진행 중인 기록 수 — 빠지는 규칙은 뷰포트 앵커 보유자와 같다([Library Spec](../library/library-spec.md) §16.3) | `app/src/main/java/com/starpiece/typen/application/library/PageFlowAxisController.kt:PageFlowAxisController` · `app/src/main/java/com/starpiece/typen/application/library/LatestValuePersister.kt:pending` |
| 사용자 설정 DataStore | 마지막으로 읽거나 쓴 사용자 설정 레코드 | 레코드 하나 — 사용자 설정 파일 크기 | `app/src/main/java/com/starpiece/typen/data/preferences/UserPreferencesDataStore.kt:createUserPreferencesDataStore` |
| 앱 수명 스코프 | 진행 중인 자식 작업 | 진행 중인 작업 수 | `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` |

### 4.2 앱 수명 상태의 크기 상한 [목표 설계]

앱 수명 single 이 보유하는 상태는 크기 상한을 가진다 — 한 프로세스에서 거친 문서 · 조작의 수에 비례해 끝없이 늘지 않는다. 근거는 메모리 품질 목표([Overview](../../Overview.md) §1.2 — 같은 회차 Library 유휴 대비 증분 PSS 512 MiB 이하, [ADR-0251](../../Decisions/ADR-0251-메모리품질목표의지표는Library유휴대비증분PSS이고수치는기준선뒤에정한다.md))다.

현행 상태 보유 single 은 모두 크기 한계를 가진다(§4.1). 상한의 형태(개수 · 바이트 · 수명 단위)는 이 규칙이 정하지 않는다. 획 · 이미지 원본은 앱 수명 single 이 보유하지 않는다 — 문서와 한 쌍인 본문 저장소(편집 세션 · Library 단발 연산의 수명)가 원본 키를 약하게 쥐고 고정하므로, 원본 키를 쥔 값의 도달성으로 산다([Domain Model Spec](../domain-model/domain-model-spec.md) §12.4). 이미지 LOD 인코더(`ImageLodEncoder` single)는 상태를 갖지 않는다.

---

## 5. 로깅 [계약]

코드 대응(대표 앵커 — 로깅 포트 · Android 구현): `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:Logger` · `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:AndroidLogger`

### 5.1 로깅 포트와 진단 보조 [계약]

- **로깅 포트**는 다섯 수준(`verbose` · `debug` · `info` · `warning` · `error`)마다 태그와 메시지 문자열을 받는다. `debug` · `warning` · `error` 는 선택 인자로 예외를 받고, `verbose` · `info` 는 받지 않는다. 메시지는 완성된 문자열이라 내보내지 않는 빌드에서도 호출 자리에서 만들어진다 — 입력 · 프레임 경로처럼 조립 비용이 걸리는 debug 이하 로그는 호출 자리의 디버그 가드로 비용을 피한다(§3 FND-INV8).
- **무동작 구현**은 모든 호출을 무시하는 단일 객체다. DI 가 만드는 로그 발신자(레이아웃 엔진 · 편집 엔진 구현, 편집 · 손글씨 · 도형 · 이미지 ViewModel, 파일 연산 · 문서 직렬화기 · Library 저장소와 그 저장소들)의 생성자 기본값이고, 자동 저장 오케스트레이터의 무동작 구성이 쓴다. 앱 조립은 DI 결선이 실 구현을 넘기고(§3 FND-INV7), 레이아웃 엔진은 렌더 스택 조립 함수가 DI 의 로깅 포트 구현을 넘겨 만들므로 편집 화면 · PDF · 썸네일 모두 레이아웃 진단을 남긴다 — 기본값은 관측이 필요 없는 테스트 조립이 쓴다.
- **세대 식별 키**는 객체의 참조 동일성 해시를 16진 문자열로 만든다. 재-layout 채택과 재바인딩으로 갈라진 두 LayoutEngine 처럼 세대가 다른 객체를 로그에서 구분하려고 쓰며, 호출 자리는 모두 로그 문자열 안이다(편집 엔진 · 레이아웃 엔진 구현, 콘텐츠 캔버스, 편집 진입 호스트). 순수 JVM API 만 쓴다.

코드 대응: `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:debug` · `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:warning` · `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/NoOpLogger.kt:NoOpLogger` · `app/src/main/java/com/starpiece/typen/application/autosave/AutoSaveController.kt:noOp` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:assemble` · `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/IdentityHex.kt:identityHex`

### 5.2 Android 구현과 빌드별 출력 [계약]

- **로깅 포트의 Android 구현**은 `object` 하나(`AndroidLogger`)이고 앱 코드의 플랫폼 로그 출력 지점이다. presentation 은 이 객체를 직접 부르고, DI 는 같은 객체를 로깅 포트로 결선한다. 객체는 수준별 출력 판정을 맡은 **출력 구현**에 빌드 여부(`BuildConfig.DEBUG`)를 넘겨 위임한다.
- **출력 하한**은 출력 구현 파일의 함수(`minimumLogLevel`) 하나가 정한다. 디버그 빌드는 다섯 수준을 모두, 그 밖의 빌드(release · 측정 빌드)는 `info` · `warning` · `error` 만 플랫폼 로그로 낸다(예외가 있으면 함께). release 빌드는 코드 축소가 꺼져 로그를 걷어내는 단계가 없지만, 플랫폼 로그를 부르는 곳이 출력 구현뿐이라(§3 FND-INV7) 출력 여부는 이 하한으로만 정해진다.
- **컨테이너 로거**는 같은 하한을 Koin 수준으로 옮긴 값으로 켜진다 — 디버그 빌드는 DEBUG(정의 해석 · 스코프 닫기 로그), 그 밖의 빌드는 INFO(기동 때 Android Context 선언 · 등록한 정의 수와 소요 시간). 하한을 바꾸면 앱 로그와 Koin 로그가 함께 바뀐다.
- **시험**: 단위 테스트는 디버그 변형이라 `BuildConfig.DEBUG` 가 늘 참이다. 비디버그 빌드의 판정은 출력 구현에 빌드 여부를 인자로 넘겨 시험하고, 객체 · 앱 기동이 `BuildConfig.DEBUG` 를 넘기는지는 소스 문면 게이트가 지킨다.

코드 대응: `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:AndroidLogger` · `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:PlatformLogSink` · `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:minimumLogLevel` · `app/src/main/java/com/starpiece/typen/di/ContainerLogLevel.kt:containerLogLevel` · `app/src/main/java/com/starpiece/typen/TypenApplication.kt:onCreate` · `platform/logging/android/src/test/kotlin/com/starpiece/typen/platform/logging/android/PlatformLogSinkTest.kt:PlatformLogSinkTest` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/LoggerWiringSourceGateTest.kt:LoggerWiringSourceGateTest` · `app/build.gradle.kts`

### 5.3 계층별 로깅 수단 [계약]

로그를 남기는 수단은 계층마다 하나다(§3 FND-INV7). `core` 의 모듈은 그 코드의 계층을 따른다 — `core/layout` 은 Domain, `core/storage` 는 Data, `core/rendering` · `core/formula` · `core/ui` 는 Presentation 이다. `core/formula` 의 조판 어댑터는 DI 가 만들므로 Presentation 이지만 로깅 포트를 생성자로 받는다. 로그 작성 요령은 [에러 처리 가이드](../../Guidelines/에러처리가이드.md) §6 이 다룬다.

| 계층 | 수단 | 로그 발신자 |
|---|---|---|
| Domain | 로깅 포트 — 생성자로 받는다(§3 FND-INV6) | 레이아웃 엔진 · 편집 엔진 구현 |
| Application | 로깅 포트 — 생성자로 받는다 | 편집 · 손글씨 · 도형 · 이미지 ViewModel(편집 ViewModel 은 받은 포트를 원본 상주 관리자에 넘긴다), Library 화면 상태 보유자, 자동 저장 재료 · 오케스트레이터, 최근 사용 색 보유자, 기본 페이지 배열 축 보유자, 뷰포트 앵커 보유자 · 문서별 페이지 배열 축 보유자(받은 포트를 최신값 영속 구성요소에 넘겨, 영속 · 조회 실패 로그는 그 구성요소가 남긴다) |
| Data | 로깅 포트 — DI 가 만드는 클래스는 생성자로, 그 클래스가 안에서 만드는 구성요소는 소유자에게서 기본값 없이 받는다 | 파일 연산(원자 이동 포함) · 문서 직렬화기(3.0 writer · 두 reader · 컨테이너 세션 · 세션 본문 저장소) · Library 저장소(썸네일 수명 포함) · 인덱스 저장소 · 저장 실패 마커 저장소 · 복구 사이드카 저장소 · 뷰포트 앵커 · 페이지 배열 축 사이드카 저장소(사이드카 파일 구성요소가 각 저장소의 태그로 남긴다) |
| Presentation | Android 구현 객체를 직접 부른다 — 직접 호출 자리 대부분이 생성자 주입 경로가 없는 Composable · `object` · 최상위 함수 · Activity 다 | 화면 조립 · 입력 어댑터 · IME 조정 · 툴바 · SAF 결선 · 진입 Activity · PDF 출력 구현 · 이미지 비트맵 캐시 · 이미지 수용 · LOD 부호화기 · 썸네일 생성기 등 |

**디버그 가드**: 출력 여부는 수준으로만 정한다 — `info` 이상 호출을 디버그 가드 안에 두지 않는다. 디버그 가드는 debug 이하 로그의 문자열 조립 비용을 피할 때만 쓴다(입력 · 프레임 경로).

**테스트에서의 관측**: 로깅 포트는 테스트가 기록용 구현을 주입해 단언할 수 있다. presentation 의 로그는 Android 구현 객체가 플랫폼 로그에 위임하므로 로그를 가로채는 Robolectric 섀도로 관측되며, 순수 JVM 단위 테스트에서는 Android 스텁이 기본값을 돌려주도록 설정돼 있어 아무것도 하지 않는다.

코드 대응: `app/src/main/java/com/starpiece/typen/domain/editor/EditorEngineImpl.kt:EditorEngineImpl` · `app/src/main/java/com/starpiece/typen/application/viewmodel/EditorViewModel.kt:EditorViewModel` · `app/src/main/java/com/starpiece/typen/application/viewmodel/HandwritingViewModel.kt:HandwritingViewModel` · `app/src/main/java/com/starpiece/typen/application/autosave/AutoSaveDeps.kt:AutoSaveDeps` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:LocalLibraryRepository` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt:TypenDocumentSerializer` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/session/ContainerSession.kt:ContainerSession` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/PlatformLogConfinementSourceGateTest.kt:PlatformLogConfinementSourceGateTest` · `platform/logging/api/src/testFixtures/kotlin/com/starpiece/typen/platform/logging/api/testing/RecordingLogger.kt:RecordingLogger` · `app/build.gradle.kts`

---

## 6. 모듈 용어 [계약]

| 용어 | 정의 | 코드 대응 |
|---|---|---|
| 편집 스코프 | 편집 콘텐츠 composition 동안 사는 Koin 스코프(한정자 `editor`) — 공유 의존 묶음 하나를 소유한다 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:EDITOR_SCOPE_QUALIFIER` |
| 공유 의존 묶음 | 편집 스코프가 소유하는 재-layout 문서와 편집 화면의 렌더 · 레이아웃 협력자 묶음 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:EditorDependencies` |
| 앱 수명 스코프 | 한정자 `applicationScope` 의 코루틴 스코프 — 취소되지 않고 예외 처리기가 없다 | `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` |
| 이름 붙은 한정자 | 같은 타입의 정의나 범용 타입의 앱 전역 값을 이름으로 가르는 Koin 한정자 | `app/src/main/java/com/starpiece/typen/di/DataModule.kt:dataModule` |
| 상태 보유 single | 앱 수명 single 가운데 조회 · 호출에 따라 내용이 늘거나 바뀌는 상태를 가진 것 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:ImageBitmapCache` |
| 로깅 포트 | Android 비의존 로그 인터페이스 — domain · data · application 의 로그 발신자가 받는다 | `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:Logger` |
| 출력 구현 | 빌드 여부를 받아 출력 하한 이상인 수준만 플랫폼 로그로 내는 판정 — Android 구현 객체가 위임한다 | `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:PlatformLogSink` |
| 출력 하한 | 빌드별로 플랫폼 로그에 내보내는 최저 수준 — 디버그 빌드는 모든 수준, 그 밖의 빌드는 info. 함수 하나가 정한다 | `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:minimumLogLevel` |
| 세대 식별 키 | 객체의 참조 동일성 해시 16진 문자열 — 로그에서 객체 세대를 구분하는 진단 보조 | `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/IdentityHex.kt:identityHex` |

---

## 7. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0008](../../Decisions/ADR-0008-KoinDI채택.md) | Koin DI 채택 | 의존 배선 수단의 채택 근거 — 이 문서 전체의 전제이며, 미등록 의존이 실행 시점에 드러나는 귀결은 §3 FND-INV2 가 받는다. 그 결정 본문이 적은 편집 스코프 · ViewModel 획득 방식의 서술은 현행과 다르며, 두 수명의 현행 규정은 §3 FND-INV3 · FND-INV4 가 소유한다 |
| [ADR-0050](../../Decisions/ADR-0050-사용자개시저장의장수명scope실행계약.md) | 사용자 개시 저장의 장수명 scope 실행 계약 | 사용자 개시 저장을 앱 수명 스코프에 띄우는 결정과 그 귀결 — 예외 처리기가 없어 띄우는 자리가 예외를 흡수해야 한다(§3 FND-INV5) |
| [ADR-0066](../../Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md) | 편집 엔진 LayoutEngine 참조의 재생성 시 재바인딩 | 편집 스코프(composition 수명)와 편집 ViewModel(백 스택 항목 수명)의 수명 차이를 LayoutEngine 참조 재바인딩으로 메우는 결정(§3 FND-INV4), 세대 식별 키가 공통 로깅 패키지에 놓인 근거(§5.1) |
| [ADR-0146](../../Decisions/ADR-0146-사용자설정영속계층의typedDataStore채택과문서저장경계밖앱전역설정파일.md) | 사용자 설정 영속 계층 — typed DataStore 채택과 문서 저장 경계 밖 앱 전역 설정 파일 | 사용자 설정 저장소의 실행 스코프를 앱 수명 스코프에 결속하는 결정 — 앱 수명 스코프의 두 성질(취소되지 않음 · 예외 처리기 없음, §3 FND-INV5)을 전제로 한다 |
| [ADR-0203](../../Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) | 이미지 원본 바이트의 문서 값 운반과 도달성 회수 | (부분 대체 — ADR-0215) 이미지 원본 바이트를 앱 수명 single 이 보유하지 않아, 상태 보유 single 이 모두 크기 한계를 가지는 근거(§4.1 상태 보유 single 표 · §4.2) |
| [ADR-0215](../../Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 문서 원본의 문서 값 밖 보유와 페이지 단위 컨테이너 형식 3.0 | 원본을 쥐는 본문 저장소가 앱 수명 single 이 아니라 열기(편집 세션 · Library 단발 연산) 수명이라는 근거(§4.2) |
| [ADR-0251](../../Decisions/ADR-0251-메모리품질목표의지표는Library유휴대비증분PSS이고수치는기준선뒤에정한다.md) | 메모리 품질 목표의 지표는 Library 유휴 대비 증분 PSS 이고 수치는 기준선 뒤에 정한다 | §4.2 크기 상한 규칙의 근거인 메모리 품질 목표의 지표 |
| [ADR-0254](../../Decisions/ADR-0254-pagelocal좌표를content픽셀에놓는위치계산은공개위치합성함수하나가맡는다.md) | page-local 좌표를 content 픽셀에 놓는 위치 계산은 공개 위치 합성 함수 하나가 맡는다 | 위치 계산 클래스와 그 정의역 검사가 없어져 domain 이 앱 빌드 생성 클래스를 참조하지 않는 근거(§3 FND-INV1), 공유 의존 묶음에 위치 계산 인스턴스가 없는 근거(§2.1 · §4.1) |
| [ADR-0255](../../Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md) | 렌더 경로의 dpi 는 매체 문맥 하나에서 읽고 렌더러는 dpi 를 생성 인자로 받지 않는다 | 묶음 조립이 DPI 를 산출하지 않고(§3 FND-INV3 · §2.2 `densityToDpi` 행) 래스터 Paint 풀 한정자가 없는(§2.3) 근거 — 래스터 풀은 텍스트 렌더러가 렌더 시점 매체 문맥의 dpi 로 만든다(§2.3) |
| [ADR-0262](../../Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md) | 렌더 스택 조립은 Rendering 모듈의 조립 함수 하나가 맡고 매체 차이는 이미지 비트맵 캐시 인자로만 표현한다 | DI 에 렌더 부품 factory · 측정 Paint 풀 한정자가 없고 공유 의존 묶음이 조립 함수의 산출을 담는 근거(§2.1 · §2.3 · §4.1 · FND-INV3), PDF · 썸네일 레이아웃 엔진도 로깅 포트 구현을 받는 근거(§5.1) |
| [ADR-0272](../../Decisions/ADR-0272-로그는로깅포트와Android구현객체하나로내고비디버그빌드는info이상을낸다.md) | 로그는 로깅 포트와 Android 구현 객체 하나로 내고 비디버그 빌드는 info 이상을 낸다 | 계층별 로깅 수단과 플랫폼 로그 참조 위치(§3 FND-INV7 · §5.3), 출력 하한 한 곳 · 비디버그 info 이상 · 컨테이너 로거 수준(§3 FND-INV8 · §5.2), 포트의 경고 · 디버그 예외 인자(§5.1)의 결정 근거 |
| [ADR-0319](../../Decisions/ADR-0319-platform묶음을두고로깅을인터페이스와Android구현모듈로나눈다.md) | platform 묶음을 두고 로깅을 인터페이스와 Android 구현 모듈로 나눈다 | 로깅 포트와 Android 구현이 다른 모듈에 있고, Android 에 의존하지 않는 모듈이 포트 모듈만 쓰는 근거(§3 FND-INV6 · §5.1 · §5.2) |
| [ADR-0321](../../Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 앱 패키지 아래의 폴더를 모듈로 삼고 모듈 안에서 층을 나눈다 | 함수를 가진 `object` 를 직접 부르지 않고 화면이 DI 컨테이너를 부르지 않는 규칙의 근거 — 화면 쪽의 Android 구현 객체 직접 호출(§3 FND-INV7)과 무동작 구현 객체를 생성자 기본값으로 두는 것(§3 FND-INV6), 화면의 의존 획득(§3)은 이 규칙을 어기는 지금의 상태이고 구조 검사의 예외 목록에 있다 |

---

## 8. 관련 코드 위치 [계약]

| 목적 | 경로 |
|---|---|
| DI 모듈 — 데이터 구현 · 앱 수명 값 · 이름 붙은 한정자 | `app/src/main/java/com/starpiece/typen/di/DataModule.kt` |
| DI 모듈 — 로깅 결선 | `app/src/main/java/com/starpiece/typen/di/DomainModule.kt` |
| DI 모듈 — 렌더 스택 조립 함수 · PDF · 썸네일 출력 | `app/src/main/java/com/starpiece/typen/di/PresentationModule.kt` |
| DI 모듈 — 엔진 factory · 편집 스코프 · ViewModel | `app/src/main/java/com/starpiece/typen/di/ViewModelModule.kt` |
| 편집 스코프 한정자 · 공유 의존 묶음 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt` |
| 컨테이너 기동 | `app/src/main/java/com/starpiece/typen/TypenApplication.kt` |
| 로깅 포트 · 무동작 구현 · 세대 식별 키 | `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/` |
| 로깅 포트의 Android 구현 객체 · 출력 구현 · 출력 하한 | `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt` |
| 컨테이너 로거 수준 | `app/src/main/java/com/starpiece/typen/di/ContainerLogLevel.kt` |
| 출력 판정 시험 · 플랫폼 로그 참조 위치 게이트 | `platform/logging/android/src/test/kotlin/com/starpiece/typen/platform/logging/android/` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/PlatformLogConfinementSourceGateTest.kt` |
| 편집 스코프 획득 · 해제 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenHost.kt` |
| 빌드 종류 설정 | `app/build.gradle.kts` |
| DI 실그래프 가드 · 결선 소스 게이트 | `app/src/test/java/com/starpiece/typen/di/` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/` |
