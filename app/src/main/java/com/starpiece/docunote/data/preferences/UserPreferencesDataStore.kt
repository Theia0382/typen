package com.starpiece.docunote.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 사용자 설정 파일의 `filesDir` 기준 상대 경로 — `filesDir/library/` 밖, 문서 저장 경계 밖의
 * 앱 전역 설정 파일이다. 이 값이 그 경로의 유일한 정의처다.
 */
internal const val USER_PREFERENCES_RELATIVE_PATH = "datastore/user_preferences.json"

/**
 * 사용자 설정 [DataStore] 를 만든다 — 사용자 설정 파일 1개당 이 함수의 호출 1회여야 한다(같은
 * 파일에 두 인스턴스를 동시에 열면 DataStore 자체가 `IllegalStateException` 을 던진다).
 *
 * Koin 없이도 호출할 수 있는 테스트 진입점이다(임시 디렉터리를 [filesDir] 로 넘기면 그대로
 * 동작).
 *
 * @param filesDir 앱 전용 내부 저장소 루트. [USER_PREFERENCES_RELATIVE_PATH] 를 그 아래에서
 * 해석한다.
 * @param json 레코드 직렬화에 쓰는 `Json` — 호출자가 주입한다(재사용 원칙).
 * @param scope DataStore 의 IO·트랜잭션 실행 스코프.
 */
fun createUserPreferencesDataStore(
    filesDir: File,
    json: Json,
    scope: CoroutineScope,
): DataStore<UserPreferencesRecord> {
    return DataStoreFactory.create(
        serializer = UserPreferencesSerializer(json),
        corruptionHandler = ReplaceFileCorruptionHandler { UserPreferencesRecord() },
        scope = scope,
    ) {
        File(filesDir, USER_PREFERENCES_RELATIVE_PATH)
    }
}
