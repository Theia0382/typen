package com.starpiece.docunote.di

import org.koin.core.qualifier.Qualifier
import org.koin.core.qualifier.named

/**
 * Editor destination 라이프사이클 scope qualifier (DOCUNOTE-133)
 *
 * NavGraph의 `editor/{itemId}` destination 진입 시 생성되며,
 * `popBackStack` 시 [com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost]의
 * `DisposableEffect.onDispose`에서 명시적으로 close된다.
 *
 * # 의존성 그래프
 *
 * - [EditorDependencies] + 12개 하위 객체 (PaintPool, TextRenderer, PositionCalculator, ...)
 * - [com.starpiece.docunote.application.manager.DocumentManager]
 *
 * 모두 이 scope 내에서 `scoped`로 등록되어 동일 라이프사이클을 공유한다.
 *
 * # ID 규칙
 *
 * scope 인스턴스의 ID는 [com.starpiece.docunote.domain.library.model.LibraryItem.id] (UUID)
 * 또는 [com.starpiece.docunote.presentation.compose.navigation.AppRoutes.EDITOR_NEW_ID] (`"new"`).
 *
 * 같은 itemId로 popBackStack 후 재진입 시 새 scope 인스턴스가 생성된다 (이전 scope는 onDispose로 close됨).
 *
 * # Context7 검증
 *
 * Koin 3.5.6 scope/scoped 패턴 (Investigation §3.4 참조).
 * `getOrCreateScope(scopeId, qualifier)`는 close된 scope를 자동으로 재생성한다.
 *
 * @see com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost
 */
val EDITOR_SCOPE_QUALIFIER: Qualifier = named("editor")
