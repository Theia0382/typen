package com.starpiece.typen.architecture.sample.beta.application

import com.starpiece.typen.architecture.sample.beta.domain.BetaRecord

/** 유스케이스 층이 Android 를 쓴다 — 층 규칙의 위반이다. 안쪽 층(domain)을 쓰는 것은 괜찮다. */
class BetaPainter {
    fun paintFor(record: BetaRecord): android.graphics.Paint? = if (record.value > 0) null else null
}
