package com.starpiece.docunote.presentation.compose.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.presentation.compose.preview.CompletePreviews
import com.starpiece.docunote.presentation.compose.preview.LightDarkPreviews
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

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

/**
 * 기본 프리뷰: Light/Dark 모드 테스트
 *
 * Before: 2개의 @Preview 어노테이션 필요
 * After: @LightDarkPreviews 1개로 대체
 */
@LightDarkPreviews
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

/**
 * 종합 프리뷰: Light/Dark + Normal/Large Font 조합 (4개 프리뷰)
 *
 * 카드는 텍스트가 많은 컴포넌트이므로 접근성 테스트가 중요합니다.
 * @CompletePreviews를 사용하여 모든 조합을 확인합니다.
 */
@CompletePreviews
@Composable
private fun DocunoteCardCompletePreview() {
    DocunoteTheme {
        Surface {
            DocunoteCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Document Title", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "This is a longer card content that demonstrates how the card " +
                            "behaves with different font scales and theme modes. " +
                            "It should be readable in all cases.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
