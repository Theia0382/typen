package com.starpiece.typen.document.storage.adapter.typen.testing

import com.starpiece.typen.document.ImageLodEncoder
import com.starpiece.typen.document.model.domain.testing.TestImageLodEncoder
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.platform.logging.api.NoOpLogger

/** 테스트가 쓰는 직렬화기의 앱 판 — 실제 앱 판과 겹치지 않는 값이라, 파일에 적힌 판이 넘긴 값인지 가릴 수 있다. */
const val TEST_APP_VERSION = "9.8.7-test"

/** 테스트용 `.typen` 직렬화기 — 이미지 LOD 와 앱 판을 단언하지 않는 테스트는 인자 없이 부른다. */
fun testTypenSerializer(
    imageLodEncoder: ImageLodEncoder = TestImageLodEncoder,
    appVersion: String = TEST_APP_VERSION,
): TypenDocumentSerializer = TypenDocumentSerializer(imageLodEncoder, appVersion, logger = NoOpLogger)
