package com.starpiece.docunote.presentation.compose.screens.editor

import app.cash.turbine.test
import com.starpiece.docunote.application.autosave.SavingState
import com.starpiece.docunote.domain.library.model.SaveFailureKind
import com.starpiece.docunote.domain.library.model.SaveFailureReason
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [toSaveFailurePresentations] 접기 체인 — 순수 JVM. Planning §4.2 접기 표 7행을 방출 시퀀스로
 * 1:1 단언한다. 이 테스트는 투영 함수의 접기 규칙만 검증한다 — 실 결선(recomposition conflation)
 * 은 seam 실행 하네스가 담당한다 (§4.2 적용 경계, §9.3).
 */
class SaveFailurePresentationTest {

    private fun error(reason: SaveFailureReason, preserved: Boolean?, settled: Boolean, version: Long = 1L) =
        SavingState.Error(reason, preserved, settled, version)

    /** #1 — 첫 실패: 1차 전이(미확정) 무표출 후 확정 재전이에서 1회 표출 (교체 깜빡임 소멸). */
    @Test
    fun row1FirstFailureSuppressesUnsettledTransition() = runTest {
        flowOf(
            SavingState.Idle,
            SavingState.Saving,
            error(WRITE_FAILED, preserved = null, settled = false),
            error(WRITE_FAILED, preserved = true, settled = true),
        ).toSaveFailurePresentations().test {
            assertEquals(SaveFailurePresentation.Hide, awaitItem())
            assertEquals(
                SaveFailurePresentation.Show(message = composeSaveFailureMessage(error(WRITE_FAILED, true, true)), actionable = true),
                awaitItem(),
            )
            awaitComplete()
        }
    }

    /**
     * #2 — 지속 실패 중 연속 편집: 매 debounce 마다 미확정→확정 반복은 재방출하지 않는다.
     *
     * 사실화 — "연속 편집" 이라는 시나리오 이름대로 매 debounce 착지는 서로 다른 편집분이므로
     * `failedVersion` 을 1→2→3 으로 전진시킨다(단일 상수 재사용은 프로덕션 사실과 다르다).
     * 기대(단일 방출)는 그대로 유지한다 — `Show` 값(message·actionable)은 `failedVersion` 을
     * 포함하지 않으므로, 판별자가 표출 정체성으로 새는 회귀가 생기면 이 케이스가 RED 가 된다.
     */
    @Test
    fun row2SustainedFailureDuringContinuousEditingEmitsOnce() = runTest {
        val firstFailure = error(WRITE_FAILED, preserved = true, settled = true, version = 1L)
        val secondFailure = error(WRITE_FAILED, preserved = true, settled = true, version = 2L)
        val thirdFailure = error(WRITE_FAILED, preserved = true, settled = true, version = 3L)
        flowOf(
            firstFailure, // 초기 확정 표출 확립
            SavingState.Saving,
            error(WRITE_FAILED, preserved = null, settled = false, version = 2L),
            secondFailure, // 편집분 v2 의 확정 재실패 — 문면 동일이라 Show 동등, 재방출 없음
            SavingState.Saving,
            error(WRITE_FAILED, preserved = null, settled = false, version = 3L),
            thirdFailure, // 편집분 v3 의 확정 재실패 — 동일
        ).toSaveFailurePresentations().test {
            assertEquals(
                SaveFailurePresentation.Show(message = composeSaveFailureMessage(firstFailure), actionable = true),
                awaitItem(),
            )
            awaitComplete()
        }
    }

    /**
     * #3 — 탭 재시도 실패: 동일 확정값으로 재수렴하면 방출이 없다(재표출 여부는 표출 seam 이
     * 정한다).
     *
     * 사실화 — 재탭은 새 편집을 만들지 않는다(사용자가 편집하지 않은 채 같은 편집분을 다시
     * 저장 시도하는 경로). 그래서 이 케이스만은 `version` 을 전진시키지 않는 것이 사실이다.
     */
    @Test
    fun row3TapRetryFailureSameValueEmitsNothingAfterInitial() = runTest {
        val settledFailure = error(WRITE_FAILED, preserved = true, settled = true)
        flowOf(
            settledFailure,
            SavingState.Saving,
            error(WRITE_FAILED, preserved = null, settled = false),
            settledFailure,
        ).toSaveFailurePresentations().test {
            assertEquals(
                SaveFailurePresentation.Show(message = composeSaveFailureMessage(settledFailure), actionable = true),
                awaitItem(),
            )
            awaitComplete()
        }
    }

    /** #4 — 저장 성공: 확정 실패 → Saving → Idle 은 Show 뒤 Hide 로 소거된다. */
    @Test
    fun row4SuccessAfterFailureEmitsHide() = runTest {
        val settledFailure = error(WRITE_FAILED, preserved = true, settled = true)
        flowOf(
            settledFailure,
            SavingState.Saving,
            SavingState.Idle,
        ).toSaveFailurePresentations().test {
            assertEquals(
                SaveFailurePresentation.Show(message = composeSaveFailureMessage(settledFailure), actionable = true),
                awaitItem(),
            )
            assertEquals(SaveFailurePresentation.Hide, awaitItem())
            awaitComplete()
        }
    }

    /**
     * #5 — TARGET_ABSENT: 확정 재전이 없이 1차 전이가 곧 확정값(settled=true, action 없음)이다.
     *
     * 기대 message 는 리터럴로 고정한다 — `composeSaveFailureMessage` 를 기대값 자리에 재호출하면
     * 그 함수의 문면 구현이 무엇이든 항상 일치하는 replica 오라클이 되어 message 성분의 판정력이
     * 0 이 된다. 리터럴은 `EditorScreenHostRecoveryMessageTest.composeSaveFailureMessage_preservedNull_noSuffix`
     * 가 이미 pin 한 문면과 동일하다.
     */
    @Test
    fun row5TargetAbsentEmitsImmediateNonActionableShow() = runTest {
        val targetAbsent = error(TARGET_ABSENT, preserved = null, settled = true)
        flowOf(
            SavingState.Saving,
            targetAbsent,
        ).toSaveFailurePresentations().test {
            assertEquals(
                SaveFailurePresentation.Show(
                    message = "저장 실패: 문서가 삭제되어 저장할 수 없습니다.",
                    actionable = false,
                ),
                awaitItem(),
            )
            awaitComplete()
        }
    }

    /** #6 — 실패 원인 변화: 확정값이 바뀌면 문면 갱신 표출(교체)이 일어난다. */
    @Test
    fun row6FailureCauseChangeEmitsBothMessages() = runTest {
        val first = error(WRITE_FAILED, preserved = true, settled = true)
        val second = error(TARGET_ABSENT, preserved = null, settled = true)
        flowOf(first, second).toSaveFailurePresentations().test {
            assertEquals(
                SaveFailurePresentation.Show(message = composeSaveFailureMessage(first), actionable = true),
                awaitItem(),
            )
            assertEquals(
                SaveFailurePresentation.Show(message = composeSaveFailureMessage(second), actionable = false),
                awaitItem(),
            )
            awaitComplete()
        }
    }

    /**
     * #7 — 성공 후 재실패: 값이 동일해도 Hide 개재로 distinct 가 통과해 재표출된다.
     *
     * 사실화 — 성공 이후의 재실패는 그 사이 새 편집이 있었던 편집분이므로 `failedVersion` 을
     * 전진(1→2)시킨다. `Show` 값 동등성 판정(message·actionable)에는 영향이 없다 — 이 케이스는
     * 표출 정체성 축(Show)의 재방출을 재는 것이지 억제 해제 축을 재는 것이 아니다.
     */
    @Test
    fun row7ReFailureAfterSuccessReemitsSameValue() = runTest {
        val firstFailure = error(WRITE_FAILED, preserved = true, settled = true, version = 1L)
        val secondFailure = error(WRITE_FAILED, preserved = true, settled = true, version = 2L)
        flowOf(
            firstFailure,
            SavingState.Idle,
            SavingState.Saving,
            error(WRITE_FAILED, preserved = null, settled = false, version = 2L),
            secondFailure,
        ).toSaveFailurePresentations().test {
            assertEquals(
                SaveFailurePresentation.Show(message = composeSaveFailureMessage(firstFailure), actionable = true),
                awaitItem(),
            )
            assertEquals(SaveFailurePresentation.Hide, awaitItem())
            assertEquals(
                SaveFailurePresentation.Show(message = composeSaveFailureMessage(secondFailure), actionable = true),
                awaitItem(),
            )
            awaitComplete()
        }
    }

    /** #5 의 음성 가드 — "null 접기 단독안"이었다면 무표출 회귀였을 TARGET_ABSENT 를 접지 않는다. */
    @Test
    fun targetAbsentIsNotFoldedAsUnsettledNull() = runTest {
        val targetAbsent = error(TARGET_ABSENT, preserved = null, settled = true)
        assertEquals(
            SaveFailurePresentation.Show(message = composeSaveFailureMessage(targetAbsent), actionable = false),
            projectSaveFailurePresentation(targetAbsent),
        )
    }

    /** 1차 전이(미확정) 값은 항상 방출되지 않는다 — Saving 과 동형. */
    @Test
    fun unsettledErrorProjectsToNull() = runTest {
        assertEquals(
            null,
            projectSaveFailurePresentation(error(WRITE_FAILED, preserved = null, settled = false)),
        )
    }

    /**
     * D9 action 부착 계약(`actionable = snapshotPreserved != null`)의 false 경계 —
     * 복구 스냅샷 보존도 실패(`snapshotPreserved = false`, 디스크 풀 경로)해도 action 은
     * 사라지지 않는다. 이 파일의 다른 케이스는 전부 `preserved = true` 또는 `preserved = null`
     * 뿐이라 이 값이 빠지면 구현을 `snapshotPreserved == true` 로 바꿔도 전건 GREEN 이다 —
     * 그 경로에서만 조용히 action 이 소실되면 AC-R3(action 소실 없음)이 깨진다.
     */
    @Test
    fun preservedFalseStillProjectsActionableShow() = runTest {
        val preservationAlsoFailed = error(NO_SPACE, preserved = false, settled = true)
        assertEquals(
            SaveFailurePresentation.Show(
                message = composeSaveFailureMessage(preservationAlsoFailed),
                actionable = true,
            ),
            projectSaveFailurePresentation(preservationAlsoFailed),
        )
    }

    /**
     * T-P1 — [saveFailureSuppressionIdentity] 4행 단위 가드. 확정 [SavingState.Error] 만
     * 판별자를 갖고, 그 외 축(미확정 Error·Saving·Idle)은 전부 `null` 이다 —
     * `takeIf { it.settled }` 절이 삭제되면 미확정 전이에서 조기 재무장이 일어난다.
     */
    @Test
    fun saveFailureSuppressionIdentityOnlySettledErrorHasValue() = runTest {
        assertEquals(
            1L,
            saveFailureSuppressionIdentity(error(WRITE_FAILED, preserved = true, settled = true, version = 1L)),
        )
        assertEquals(
            null,
            saveFailureSuppressionIdentity(error(WRITE_FAILED, preserved = null, settled = false, version = 1L)),
        )
        assertEquals(null, saveFailureSuppressionIdentity(SavingState.Saving))
        assertEquals(null, saveFailureSuppressionIdentity(SavingState.Idle))
    }

    /**
     * T-P2 — [isManualSaveEnabled] 3행 극성 가드. 게이트 pin P-3 는 정규식이라
     * `?.actionable == true` 를 `!= true`·`== false`·`?: true` 로 뒤집어도 그대로 매치해
     * 극성을 판정하지 못한다 — TARGET_ABSENT 에서 활성으로 뒤집히는 회귀를 잡는 유일한
     * 자동 오라클이 이 가드다.
     */
    @Test
    fun isManualSaveEnabledMatchesActionableRule() = runTest {
        val settledActionable = error(WRITE_FAILED, preserved = true, settled = true)
        assertEquals(true, isManualSaveEnabled(settledActionable))

        val targetAbsent = error(TARGET_ABSENT, preserved = null, settled = true)
        assertEquals(false, isManualSaveEnabled(targetAbsent))

        val unsettled = error(WRITE_FAILED, preserved = null, settled = false)
        assertEquals(false, isManualSaveEnabled(unsettled))
    }
}

private val WRITE_FAILED = SaveFailureReason(SaveFailureKind.WRITE_FAILED, "IOException")
private val TARGET_ABSENT = SaveFailureReason(SaveFailureKind.TARGET_ABSENT, null)
private val NO_SPACE = SaveFailureReason(SaveFailureKind.INSUFFICIENT_STORAGE, "InsufficientStorageException")
