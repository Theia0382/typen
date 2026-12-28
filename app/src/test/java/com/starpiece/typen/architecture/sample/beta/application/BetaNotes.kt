package com.starpiece.typen.architecture.sample.beta.application

import com.starpiece.typen.architecture.sample.di.SampleWiring
import com.starpiece.typen.architecture.sample.doc.NoteSession

/** 의존 표에 없는 모듈(doc)과 앱의 di(SampleWiring)를 쓴다 — 모듈 의존 규칙의 위반이다. */
class BetaNotes(private val session: NoteSession, private val wiring: SampleWiring)
