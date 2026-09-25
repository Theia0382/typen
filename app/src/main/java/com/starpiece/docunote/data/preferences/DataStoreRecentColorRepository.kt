package com.starpiece.docunote.data.preferences

import androidx.datastore.core.DataStore
import com.starpiece.docunote.domain.preferences.RecentColorPolicy
import com.starpiece.docunote.domain.preferences.RecentColorRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * [RecentColorRepository] 를 typed [DataStore] 위에 구현한다.
 *
 * 읽기-수정-쓰기 트랜잭션은 [DataStore.updateData] 가 보장하는 계약이며, 이 클래스는 그
 * 트랜잭션 안에서 [RecentColorPolicy] 를 호출만 한다 — 갱신·정규화 규칙 자체를 이 클래스가
 * 다시 정의하지 않는다(중복 제거).
 */
class DataStoreRecentColorRepository(
    private val dataStore: DataStore<UserPreferencesRecord>,
) : RecentColorRepository {

    override val recentColors: Flow<List<Int>> =
        dataStore.data
            .map { RecentColorPolicy.normalize(it.recentColors) }
            .distinctUntilChanged()

    override suspend fun record(rgb: Int) {
        dataStore.updateData { current ->
            current.copy(recentColors = RecentColorPolicy.record(current.recentColors, rgb))
        }
    }
}
