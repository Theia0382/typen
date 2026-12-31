package com.starpiece.typen.presentation.compose.screens.editor

import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.layout.LayoutEngine
import com.starpiece.typen.core.layout.PageFlowAxis
import com.starpiece.typen.core.rendering.ImageRenderer
import com.starpiece.typen.core.rendering.InputCoordinateResolver
import com.starpiece.typen.core.rendering.RenderingPipeline
import com.starpiece.typen.core.rendering.ShapeRenderer
import com.starpiece.typen.core.rendering.StrokeRenderer
import com.starpiece.typen.core.rendering.ViewportCalculator
import com.starpiece.typen.core.rendering.image.cache.ScreenOriginalBitmaps
import org.koin.core.qualifier.Qualifier
import org.koin.core.qualifier.named
import com.starpiece.typen.core.layout.ElementPagePlacement

/**
 * Editor 모듈의 공유 의존성
 *
 * 모든 Editor ViewModel이 공유하는 의존성을 캡슐화합니다.
 *
 * [com.starpiece.typen.application.viewmodel.EditorViewModel] 은
 * [com.starpiece.typen.domain.editor.EditorEngine] 만 의존합니다.
 *
 * ## 설계 목적
 *
 * 1. **의존성 일관성**: 동일한 Engine 인스턴스를 모든 ViewModel에서 공유
 * 2. **초기화 순서 보장**: 의존성 그래프의 올바른 생성 순서 캡슐화
 * 3. **Koin 주입 단순화**: 각 ViewModel은 EditorDependencies만 받으면 됨
 *
 * ## 의존성 그래프
 *
 * ```
 * EditorDependencies (Document 기반)
 * ├── 렌더 스택 ← RenderStackAssembler.assemble(document, 앱 수명 ImageBitmapCache)
 * │   ├── document · layoutEngine · renderingPipeline
 * │   └── strokeRenderer · shapeRenderer · imageRenderer (파이프라인 안과 같은 인스턴스)
 * ├── screenOriginalBitmaps ← 앱 수명 ImageBitmapCache (이미지 렌더러의 캐시와 같은 인스턴스)
 * └── 축별 ViewportManagerImpl (ViewportCalculator + InputCoordinateResolver)
 * ```
 *
 * @property document 이 scope 의 유일한 렌더·install 대상이며, scope 엔진 격자로 재-layout 된
 * 산출이다 ([LayoutEngine.layoutDocument] 산출 — 디스크 원본이 아니다).
 * @property layoutEngine 레이아웃 계산기 — 편집 엔진 · 질의 · 렌더가 한 세대로 공유한다
 * @property strokeRenderer 획 렌더러 ([StrokeRenderer]) — 파이프라인 안의 것과 같은 인스턴스. 올가미 묶음 이동 미리보기에 쓴다
 * @property shapeRenderer 도형 렌더러 ([ShapeRenderer]) — 파이프라인 안의 것과 같은 인스턴스. 미리보기 · 핸들 · 되돌림 강조에 쓴다
 * @property imageRenderer 이미지 렌더러 ([ImageRenderer]) — 파이프라인 안의 것과 같은 인스턴스. 핸들 · crop 미리보기 · 배치 고스트에 쓴다
 * @property screenOriginalBitmaps 화면 원본 이미지 비트맵의 준비 신호 · 보존 범위 · 준비 대기 ([ScreenOriginalBitmaps]) —
 * [imageRenderer] 가 쓰는 이미지 비트맵 캐시와 같은 인스턴스. EditorCanvas 가 결선한다.
 * @property renderingPipeline [RenderingPipeline] interface — 매체 무관 단일 진입점
 * @property viewportCalculators 페이지 배열 축별 가시 영역 산출 + zoom/pan transform clamp +
 * content size 산출 책임 ([ViewportCalculator] ISP interface) — 축마다 하나. EditorCanvas 가
 * [viewportCalculatorFor] 로 현재 축의 것을 고른다.
 * @property inputCoordinateResolvers 페이지 배열 축별 screen-pixel -> page-local EMU 변환 책임
 * ([InputCoordinateResolver] ISP interface) — 축마다 하나. 입력 계층이 [inputCoordinateResolverFor]
 * 로 현재 축의 것을 받는다.
 * @property elementPagePlacement 도형 · 이미지의 페이지 안 배치 · 벽 규칙 산식 — 올가미 묶음 이동 · element 붙여넣기에 쓴다
 */
data class EditorDependencies(
 val document: Document,
 val layoutEngine: LayoutEngine,
 val strokeRenderer: StrokeRenderer,
 val shapeRenderer: ShapeRenderer,
 val imageRenderer: ImageRenderer,
 val screenOriginalBitmaps: ScreenOriginalBitmaps,
 val renderingPipeline: RenderingPipeline,
 val viewportCalculators: Map<PageFlowAxis, ViewportCalculator>,
 val inputCoordinateResolvers: Map<PageFlowAxis, InputCoordinateResolver>,
 val elementPagePlacement: ElementPagePlacement
) {
 /** [axis] 의 [ViewportCalculator] — 모든 축이 등록되어 있다(없으면 결선 오류로 즉시 실패). */
 fun viewportCalculatorFor(axis: PageFlowAxis): ViewportCalculator = viewportCalculators.getValue(axis)

 /** [axis] 의 [InputCoordinateResolver] — 모든 축이 등록되어 있다(없으면 결선 오류로 즉시 실패). */
 fun inputCoordinateResolverFor(axis: PageFlowAxis): InputCoordinateResolver = inputCoordinateResolvers.getValue(axis)
}

/**
 * Editor destination 라이프사이클 scope qualifier
 *
 * NavGraph의 `editor/{itemId}` destination 진입 시 생성되며,
 * [com.starpiece.typen.presentation.compose.screens.editor.EditorScreenHost]의
 * `DisposableEffect.onDispose`에서 명시적으로 close된다 — 실동작 트리거는 `popBackStack` 만이
 * 아니다. `onDispose`는 해당 composable이 composition을 이탈하는 모든 경로에서 발동하므로,
 * Activity 재생성(예: 시스템 글꼴 크기·언어 변경 등 매니페스트 configChanges 미선언 구성 변경) 도
 * composition 재구성을 통해 이 close를 발동시킨다
 * (EditorViewModel 자체는 NavBackStackEntry ViewModelStore 소속이라 재생성을 생존한다 — close
 * 되는 것은 이 scope 와 그 하위 [EditorDependencies] 뿐).
 *
 * # 의존성 그래프
 *
 * - [EditorDependencies] + 그 안의 협력자 (렌더 스택의 LayoutEngine · RenderingPipeline · 도형 · 이미지 렌더러, 축별 ViewportManagerImpl)
 *
 * 이 scope 내에서 `scoped`로 등록되어 동일 라이프사이클을 공유한다.
 *
 * # ID 규칙
 *
 * scope 인스턴스의 ID는 `editor-` 접두에 [com.starpiece.typen.domain.library.model.LibraryItem.id]
 * (UUID)를 붙인 `editor-{itemId}` 다 — 항목마다 하나이며 sentinel 값을 쓰지 않는다.
 *
 * 같은 itemId로 popBackStack 후 재진입 시 새 scope 인스턴스가 생성된다 (이전 scope는 onDispose로 close됨).
 *
 * # scope 재생성
 *
 * `getOrCreateScope(scopeId, qualifier)`는 close된 scope를 자동으로 재생성한다 (Koin
 * scope/scoped 표준 동작).
 *
 * @see com.starpiece.typen.presentation.compose.screens.editor.EditorScreenHost
 */
val EDITOR_SCOPE_QUALIFIER: Qualifier = named("editor")
