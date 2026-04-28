package com.starpiece.docunote.presentation.compose.screens.library

import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

private const val TAG = "LibraryPlaceholder"

/**
 * Library 화면 placeholder.
 *
 * Library Module HLD v1.0 §6.2의 Library 진입점. 본 이슈(DOCUNOTE-132)에서는
 * 인프라 skeleton 검증을 위한 최소 UI만 제공한다.
 *
 * # 본 이슈 범위 (DOCUNOTE-132)
 *
 * - "Library (Placeholder)" 타이틀 표시
 * - "새 문서" 버튼
 *
 * # DOCUNOTE-138 변경
 *
 * - **EDITOR_NEW_ID sentinel 제거** (Planning P5):
 *   "새 문서" 버튼 클릭 시 [LibraryRepository.createDocument] 를 선행하여 유효한 itemId 를
 *   발급받은 후 [onOpenEditor] 콜백 호출. EditorScreenHost 는 항상 유효 UUID 를 받는다.
 * - 생성 실패 시 Toast 로 사용자 알림 (fail-fast).
 *
 * # 후속 이슈에서 교체
 *
 * - DOCUNOTE-136: 실제 LibraryScreen UI (그리드/리스트, AppBar, FAB 등)
 *
 * SRP: Compose Composable은 UI 표시 + 사용자 액션 콜백만 담당. NavController 직접 의존 0.
 *
 * @param onOpenEditor Editor 진입 콜백. itemId 인자 ([com.starpiece.docunote.domain.library.model.LibraryItem.id])
 * @param modifier Compose Modifier
 */
@Composable
fun LibraryPlaceholderScreen(
    onOpenEditor: (itemId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val libraryRepository: LibraryRepository = remember {
        GlobalContext.get().get()
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "Library (Placeholder)",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "DOCUNOTE-132 인프라 검증용. DOCUNOTE-136에서 실제 LibraryScreen으로 교체됩니다.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = {
                    // DOCUNOTE-138: createDocument 선행 후 발급된 id 로 navigate
                    coroutineScope.launch {
                        try {
                            val item = libraryRepository.createDocument(displayName = "새 문서")
                            if (BuildConfig.DEBUG) {
                                Log.d(TAG, "Created new document: id=${item.id}, sourceUri=${item.sourceUri}")
                            }
                            onOpenEditor(item.id)
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to create new document", e)
                            Toast.makeText(
                                context,
                                "문서 생성 실패: ${e.message ?: "알 수 없는 오류"}",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                },
            ) {
                Text(text = "새 문서")
            }
        }
    }
}
