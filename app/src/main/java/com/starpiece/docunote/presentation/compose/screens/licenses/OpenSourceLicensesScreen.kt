package com.starpiece.docunote.presentation.compose.screens.licenses

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.presentation.compose.util.withMainResume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * 오픈소스 라이선스 화면 — 번들 서드파티 고지([LicenseNotice]) 전문을 그대로 보인다(ADR-0275).
 *
 * 화면은 고지 문면을 갖지 않는다 — 원천은 자산 파일 하나이고, 화면이 열릴 때 메인이 아닌 스레드에서 읽어 결과를 메인에서
 * 반영한다(ui-assembly Spec UI-INV7). 읽기를 마치기 전에는 진행 표시, 읽지 못하면 실패 문구를 보인다.
 *
 * @param onNavigateUp 앱 바 뒤로가기 — 호출자가 RESUMED 가드를 씌운다
 * @param modifier Compose Modifier
 */
@Composable
fun OpenSourceLicensesScreen(
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val assets = LocalContext.current.assets
    val state by produceState<LicenseNoticeState>(LicenseNoticeState.Loading, assets) {
        // 자산 읽기는 메인이 아닌 스레드에서 끝난다 — 결과는 메인에서 돌려받아 반영한다(ui-assembly Spec UI-INV7)
        value = withMainResume {
            withContext(Dispatchers.IO) {
                try {
                    LicenseNoticeState.Loaded(LicenseNotice.read(assets))
                } catch (e: IOException) {
                    LicenseNoticeState.Failed
                }
            }
        }
    }
    OpenSourceLicensesContent(state = state, onNavigateUp = onNavigateUp, modifier = modifier)
}

/**
 * 오픈소스 라이선스 화면의 순수 UI 부분 — 고지 상태를 받아 그린다.
 *
 * - 앱 바: 제목 "오픈소스 라이선스", 뒤로가기 아이콘(설명 "뒤로가기")
 * - [LicenseNoticeState.Loading]: 가운데 진행 표시
 * - [LicenseNoticeState.Loaded]: 고지 전문을 세로 스크롤로 — 선택 · 복사할 수 있고, 글꼴은 chrome 타이포그래피다
 *   (ui-assembly Spec §7.2 — 고정폭을 조립하지 않는다)
 * - [LicenseNoticeState.Failed]: 가운데 실패 문구
 *
 * @param state 고지 상태
 * @param onNavigateUp 앱 바 뒤로가기
 * @param modifier Compose Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OpenSourceLicensesContent(
    state: LicenseNoticeState,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = "오픈소스 라이선스") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "뒤로가기",
                        )
                    }
                },
            )
        },
    ) { padding ->
        when (state) {
            LicenseNoticeState.Loading -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            is LicenseNoticeState.Loaded -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            ) {
                SelectionContainer {
                    Text(text = state.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
            LicenseNoticeState.Failed -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "라이선스 정보를 불러오지 못했습니다")
            }
        }
    }
}
