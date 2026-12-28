package com.starpiece.typen.architecture.sample.beta

/** beta 의 루트에 둔 닫힌 계층. */
sealed interface BetaState {
    data object Idle : BetaState
}
