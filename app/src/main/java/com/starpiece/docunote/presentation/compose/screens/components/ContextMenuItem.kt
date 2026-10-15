package com.starpiece.docunote.presentation.compose.screens.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/**
 * 컨텍스트 메뉴 항목 하나의 표시 어휘 — 아이콘 · 라벨 문자열 · 노드 조회 태그.
 *
 * 텍스트 메뉴와 선택 element 메뉴가 액션마다 이 값을 정하고, 그리기는 [ContextMenuItem] 하나가 맡는다.
 *
 * @property icon 라벨 앞 아이콘.
 * @property label 라벨 문자열 리소스.
 * @property testTag 항목 노드 조회용 test tag.
 */
internal data class ContextMenuItemSpec(
    val icon: ImageVector,
    @param:StringRes val label: Int,
    val testTag: String,
)

/**
 * 컨텍스트 메뉴 항목 (아이콘 + 라벨).
 *
 * [enabled] 가 false 면 [baseColor] 에 Material 3 disabled content alpha([CONTEXT_MENU_DISABLED_ALPHA])를
 * 적용해 흐리게 표시하고, [TextButton] 의 `enabled` 가 tap 을 막는다(별도 no-op 래핑이 필요 없다).
 *
 * @param spec 아이콘 · 라벨 · 태그.
 * @param baseColor 활성일 때의 아이콘 · 라벨 색 — 보통 `onSurface`, 파괴적 동작(선택 element 삭제)은 `error`.
 * @param enabled 실행 가능 여부.
 * @param onClick 활성 항목 tap 시 호출.
 */
@Composable
internal fun ContextMenuItem(
    spec: ContextMenuItemSpec,
    baseColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val color = if (enabled) baseColor else baseColor.copy(alpha = CONTEXT_MENU_DISABLED_ALPHA)
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag(spec.testTag)
    ) {
        Icon(
            imageVector = spec.icon,
            contentDescription = null,
            tint = color
        )
        Text(
            text = stringResource(id = spec.label),
            color = color,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}
