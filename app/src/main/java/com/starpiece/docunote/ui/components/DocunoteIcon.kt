package com.starpiece.docunote.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.ui.theme.DocunoteTheme

/**
 * Docunote 앱의 일관된 아이콘 컴포넌트
 *
 * @param imageVector Material Icon
 * @param contentDescription 접근성 설명 (필수)
 * @param modifier Modifier
 * @param tint 아이콘 색상 (기본: LocalContentColor)
 * @param size 아이콘 크기
 */
@Composable
fun DocunoteIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = 24.dp
) {
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = tint
    )
}

// ===== Preview =====

@Preview(name = "Light - Icons", showBackground = true)
@Preview(name = "Dark - Icons", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DocunoteIconPreview() {
    DocunoteTheme {
        Surface {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                DocunoteIcon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Edit"
                )

                DocunoteIcon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete",
                    tint = MaterialTheme.colorScheme.error
                )

                DocunoteIcon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Check",
                    tint = MaterialTheme.colorScheme.primary,
                    size = 32.dp
                )
            }
        }
    }
}
