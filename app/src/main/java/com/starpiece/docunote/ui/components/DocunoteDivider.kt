package com.starpiece.docunote.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.ui.theme.DocunoteTheme

/**
 * Docunote 앱의 수평 구분선
 *
 * @param modifier Modifier
 * @param thickness 두께
 * @param color 색상
 */
@Composable
fun DocunoteHorizontalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 1.dp,
    color: Color = MaterialTheme.colorScheme.outlineVariant
) {
    HorizontalDivider(
        modifier = modifier,
        thickness = thickness,
        color = color
    )
}

/**
 * Docunote 앱의 수직 구분선
 */
@Composable
fun DocunoteVerticalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 1.dp,
    color: Color = MaterialTheme.colorScheme.outlineVariant
) {
    VerticalDivider(
        modifier = modifier,
        thickness = thickness,
        color = color
    )
}

// ===== Preview =====

@Preview(name = "Light - Dividers", showBackground = true)
@Preview(name = "Dark - Dividers", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DocunoteDividerPreview() {
    DocunoteTheme {
        Surface {
            Column {
                Text("Horizontal Divider")
                DocunoteHorizontalDivider(modifier = Modifier.fillMaxWidth())

                Text("Thick Divider")
                DocunoteHorizontalDivider(
                    modifier = Modifier.fillMaxWidth(),
                    thickness = 4.dp
                )

                Row(modifier = Modifier.height(50.dp)) {
                    Text("Vertical")
                    DocunoteVerticalDivider(modifier = Modifier.height(50.dp))
                    Text("Divider")
                }
            }
        }
    }
}
