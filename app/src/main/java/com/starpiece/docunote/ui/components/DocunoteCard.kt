package com.starpiece.docunote.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.ui.theme.DocunoteTheme

/**
 * Docunote 앱의 기본 카드 컴포넌트
 *
 * @param modifier Modifier
 * @param onClick 클릭 이벤트 (null이면 클릭 불가)
 * @param enabled 활성화 상태
 * @param content 카드 내용
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocunoteCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                content = content
            )
        }
    } else {
        Card(modifier = modifier) {
            Column(
                modifier = Modifier.padding(16.dp),
                content = content
            )
        }
    }
}

/**
 * Docunote 앱의 Outlined 카드
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocunoteOutlinedCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    if (onClick != null) {
        OutlinedCard(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                content = content
            )
        }
    } else {
        OutlinedCard(modifier = modifier) {
            Column(
                modifier = Modifier.padding(16.dp),
                content = content
            )
        }
    }
}

// ===== Preview =====

@Preview(name = "Light - Cards", showBackground = true)
@Preview(name = "Dark - Cards", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DocunoteCardPreview() {
    DocunoteTheme {
        Surface {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                DocunoteCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Card Title", style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Card content goes here", style = MaterialTheme.typography.bodyMedium)
                }

                DocunoteCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {}
                ) {
                    Text("Clickable Card", style = MaterialTheme.typography.titleLarge)
                }

                DocunoteOutlinedCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Outlined Card", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    }
}
