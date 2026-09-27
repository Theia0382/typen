package com.starpiece.docunote.di

import org.koin.core.qualifier.Qualifier
import org.koin.core.qualifier.named

/**
 * Editor destination 라이프사이클 scope qualifier
 *
 * NavGraph의 `editor/{itemId}` destination 진입 시 생성되며,
 * [com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost]의
 * `DisposableEffect.onDispose`에서 명시적으로 close된다 — 실동작 트리거는 `popBackStack` 만이
 * 아니다. `onDispose`는 해당 composable이 composition을 이탈하는 모든 경로에서 발동하므로,
 * Activity 재생성(예: 시스템 글꼴 크기·언어 변경 등 매니페스트 configChanges 미선언 구성 변경) 도
 * composition 재구성을 통해 이 close를 발동시킨다
 * (EditorViewModel 자체는 NavBackStackEntry ViewModelStore 소속이라 재생성을 생존한다 — close
 * 되는 것은 이 scope 와 그 하위 [EditorDependencies] 뿐).
 *
 * # 의존성 그래프
 *
 * - [EditorDependencies] + 그 안의 협력자 14개 (PaintPool, TextRenderer, PositionCalculator, ...)
 *
 * 이 scope 내에서 `scoped`로 등록되어 동일 라이프사이클을 공유한다.
 *
 * # ID 규칙
 *
 * scope 인스턴스의 ID는 `editor-` 접두에 [com.starpiece.docunote.domain.library.model.LibraryItem.id]
 * (UUID)를 붙인 `editor-{itemId}` 다 — 항목마다 하나이며 sentinel 값을 쓰지 않는다.
 *
 * 같은 itemId로 popBackStack 후 재진입 시 새 scope 인스턴스가 생성된다 (이전 scope는 onDispose로 close됨).
 *
 * # scope 재생성
 *
 * `getOrCreateScope(scopeId, qualifier)`는 close된 scope를 자동으로 재생성한다 (Koin
 * scope/scoped 표준 동작).
 *
 * @see com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost
 */
val EDITOR_SCOPE_QUALIFIER: Qualifier = named("editor")
