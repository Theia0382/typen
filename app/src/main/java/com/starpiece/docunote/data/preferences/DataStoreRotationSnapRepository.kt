package com.starpiece.docunote.data.preferences

import androidx.datastore.core.DataStore
import com.starpiece.docunote.domain.preferences.RotationSnapRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * [RotationSnapRepository] 를 typed [DataStore] 위에 구현한다 — 레코드의 [UserPreferencesRecord.rotationSnapEnabled]
 * 필드를 그대로 읽고 쓴다(최근 사용 색 · 기본 페이지 배열 축과 같은 파일의 다른 필드).
 */
class DataStoreRotationSnapRepository(
    private val dataStore: DataStore<UserPreferencesRecord>,
) : RotationSnapRepository {

    override val enabled: Flow<Boolean> =
        dataStore.data
            .map { it.rotationSnapEnabled }
            .distinctUntilChanged()

    override suspend fun set(enabled: Boolean) {
        dataStore.updateData { current -> current.copy(rotationSnapEnabled = enabled) }
    }
}
