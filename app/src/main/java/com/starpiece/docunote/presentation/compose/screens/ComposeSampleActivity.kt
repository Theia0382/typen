package com.starpiece.docunote.presentation.compose.sample

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.presentation.compose.components.*
import com.starpiece.docunote.presentation.compose.preview.LightDarkPreviews
import com.starpiece.docunote.presentation.compose.preview.TabletPreviews
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme

/**
 * Compose 인프라 검증용 샘플 Activity
 *
 * **목적**: Phase 1 완료 검증 및 Compose + View 공존 확인
 *
 * **검증 항목**:
 * - DocunoteTheme (Light/Dark 모드)
 * - 6개 공통 컴포넌트 통합 렌더링
 * - Multi-Preview 애노테이션 적용
 * - 인터랙션 동작 확인 (버튼 클릭, TextField 입력, Dialog 표시)
 *
 * **Phase 2 이후**: 이 Activity는 제거될 수 있습니다 (검증용 목적으로만 사용)
 */
class ComposeSampleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ComposeSampleContent()
        }
    }
}

/**
 * 최상위 Composable - Dark mode 상태 관리
 */
@Composable
private fun ComposeSampleContent() {
    // Dark mode toggle 상태 관리
    val systemInDarkTheme = isSystemInDarkTheme()
    var useDarkTheme by remember { mutableStateOf(systemInDarkTheme) }

    DocunoteTheme(darkTheme = useDarkTheme) {
        ComposeSampleScreen(
            darkTheme = useDarkTheme,
            onThemeToggle = { useDarkTheme = !useDarkTheme }
        )
    }
}

/**
 * 샘플 화면 컨텐츠
 *
 * 모든 Compose 컴포넌트를 통합하여 표시하고, Light/Dark 모드 전환 기능을 제공합니다.
 */
@Composable
private fun ComposeSampleScreen(
    darkTheme: Boolean,
    onThemeToggle: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // Title
            Text(
                text = "Compose Infrastructure Sample",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary
            )

            // Theme Toggle Section
            ThemeToggleSection(
                darkTheme = darkTheme,
                onThemeToggle = onThemeToggle
            )

            DocunoteHorizontalDivider(modifier = Modifier.fillMaxWidth())

            // Button Samples Section
            ButtonSamplesSection()

            DocunoteHorizontalDivider(modifier = Modifier.fillMaxWidth())

            // Icon Samples Section
            IconSamplesSection()

            DocunoteHorizontalDivider(modifier = Modifier.fillMaxWidth())

            // Card Samples Section
            CardSamplesSection()

            DocunoteHorizontalDivider(modifier = Modifier.fillMaxWidth())

            // TextField Samples Section
            TextFieldSamplesSection()

            DocunoteHorizontalDivider(modifier = Modifier.fillMaxWidth())

            // Divider Samples Section
            DividerSamplesSection()

            DocunoteHorizontalDivider(modifier = Modifier.fillMaxWidth())

            // Dialog Sample Section
            DialogSampleSection()
        }
    }
}

/**
 * 테마 전환 섹션
 */
@Composable
private fun ThemeToggleSection(
    darkTheme: Boolean,
    onThemeToggle: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Theme Toggle",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Current mode: ${if (darkTheme) "Dark" else "Light"}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        DocunoteButton(
            text = "Toggle ${if (darkTheme) "Light" else "Dark"} Mode",
            onClick = onThemeToggle,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * 버튼 샘플 섹션
 */
@Composable
private fun ButtonSamplesSection() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Buttons",
            style = MaterialTheme.typography.titleLarge
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DocunoteButton(
                text = "Primary",
                onClick = {},
                modifier = Modifier.weight(1f)
            )
            DocunoteOutlinedButton(
                text = "Outlined",
                onClick = {},
                modifier = Modifier.weight(1f)
            )
            DocunoteTextButton(
                text = "Text",
                onClick = {},
                modifier = Modifier.weight(1f)
            )
        }

        DocunoteButton(
            text = "Disabled Button",
            onClick = {},
            enabled = false,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * 아이콘 샘플 섹션
 */
@Composable
private fun IconSamplesSection() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Icons",
            style = MaterialTheme.typography.titleLarge
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DocunoteIcon(
                imageVector = Icons.Default.Edit,
                contentDescription = "Edit",
                tint = MaterialTheme.colorScheme.primary
            )

            DocunoteIcon(
                imageVector = Icons.Default.Delete,
                contentDescription = "Delete",
                tint = MaterialTheme.colorScheme.error
            )

            DocunoteIcon(
                imageVector = Icons.Default.Check,
                contentDescription = "Check",
                tint = MaterialTheme.colorScheme.tertiary,
                size = 32.dp
            )

            DocunoteIcon(
                imageVector = Icons.Default.Add,
                contentDescription = "Add",
                size = 40.dp
            )

            DocunoteIcon(
                imageVector = Icons.Default.Favorite,
                contentDescription = "Favorite",
                tint = MaterialTheme.colorScheme.secondary
            )
        }
    }
}

/**
 * 카드 샘플 섹션
 */
@Composable
private fun CardSamplesSection() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Cards",
            style = MaterialTheme.typography.titleLarge
        )

        DocunoteCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Filled Card",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "This is a filled card with custom content. It uses Material 3 Card component with DocunoteTheme colors.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        DocunoteOutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Outlined Card",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "This is an outlined card variant. It has a border instead of filled background.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/**
 * 텍스트 필드 샘플 섹션
 */
@Composable
private fun TextFieldSamplesSection() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Text Fields",
            style = MaterialTheme.typography.titleLarge
        )

        var normalText by remember { mutableStateOf("") }
        DocunoteTextField(
            value = normalText,
            onValueChange = { normalText = it },
            label = "Normal TextField",
            placeholder = "Type something...",
            modifier = Modifier.fillMaxWidth()
        )

        var errorText by remember { mutableStateOf("Invalid input") }
        DocunoteTextField(
            value = errorText,
            onValueChange = { errorText = it },
            label = "TextField with Error",
            isError = true,
            errorMessage = "This field contains invalid data",
            modifier = Modifier.fillMaxWidth()
        )

        var disabledText by remember { mutableStateOf("Disabled content") }
        DocunoteTextField(
            value = disabledText,
            onValueChange = { disabledText = it },
            label = "Disabled TextField",
            enabled = false,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * 구분선 샘플 섹션
 */
@Composable
private fun DividerSamplesSection() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Dividers",
            style = MaterialTheme.typography.titleLarge
        )

        Text(text = "Horizontal Divider (Normal):")
        DocunoteHorizontalDivider(modifier = Modifier.fillMaxWidth())

        Text(text = "Horizontal Divider (Thick):")
        DocunoteHorizontalDivider(
            modifier = Modifier.fillMaxWidth(),
            thickness = 4.dp
        )

        Text(text = "Vertical Divider:")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "Left", modifier = Modifier.weight(1f))
            DocunoteVerticalDivider(modifier = Modifier.height(50.dp))
            Text(text = "Right", modifier = Modifier.weight(1f))
        }
    }
}

/**
 * 다이얼로그 샘플 섹션
 */
@Composable
private fun DialogSampleSection() {
    var showDialog by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Dialog",
            style = MaterialTheme.typography.titleLarge
        )

        DocunoteButton(
            text = "Show Dialog",
            onClick = { showDialog = true },
            modifier = Modifier.fillMaxWidth()
        )
    }

    // Dialog 표시
    if (showDialog) {
        DocunoteAlertDialog(
            title = "Sample Dialog",
            message = "This is a sample dialog to demonstrate the DocunoteAlertDialog component. " +
                    "It follows Material 3 design guidelines and adapts to Light/Dark theme.",
            onConfirm = { showDialog = false },
            onDismiss = { showDialog = false },
            confirmText = "확인",
            dismissText = "취소"
        )
    }
}

// ===== Preview =====

/**
 * ComposeSampleActivity Preview (Light/Dark modes)
 */
@LightDarkPreviews
@Composable
private fun ComposeSampleScreenPreview() {
    DocunoteTheme {
        ComposeSampleScreen(
            darkTheme = false,
            onThemeToggle = {}
        )
    }
}

/**
 * ComposeSampleActivity Preview (Tablet sizes)
 */
@TabletPreviews
@Composable
private fun ComposeSampleScreenTabletPreview() {
    DocunoteTheme {
        ComposeSampleScreen(
            darkTheme = false,
            onThemeToggle = {}
        )
    }
}
