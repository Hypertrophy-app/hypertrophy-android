package app.hypertrophy.core.kinematics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormFaultDetectorTest {
    @Test
    fun kneeCaveEmitsCrimsonJointCue() {
        val detector = FormFaultDetector()
        val frame = SyntheticPose.frame(
            timestampMillis = 0L,
            kneeAngleDegrees = 95f,
            kneeInset = 0.03f,
            ankleSpread = 0.04f,
        )

        val cue = detector.evaluate(
            frame = frame,
            analyzer = SquatAnalyzer,
            phase = RepPhase.BOTTOM_INFLECTION,
            minAngleThisRep = 95f,
        )

        assertEquals(FormFault.KNEE_CAVE, cue!!.fault)
        assertTrue(cue.jointIndex == PoseLandmarks.LEFT_KNEE || cue.jointIndex == PoseLandmarks.RIGHT_KNEE)
        assertTrue(cue.severity > 0.2f)
    }

    @Test
    fun torsoLeanBeyondAnalyzerLimitIsFlagged() {
        val detector = FormFaultDetector()
        val frame = SyntheticPose.frame(timestampMillis = 0L, torsoLeanDegrees = 60f)

        val cue = detector.evaluate(frame, SquatAnalyzer, RepPhase.ECCENTRIC)

        assertEquals(FormFault.TORSO_LEAN, cue!!.fault)
    }

    @Test
    fun shallowRepFlagsInsufficientDepthOnConcentric() {
        val detector = FormFaultDetector()
        val frame = SyntheticPose.frame(timestampMillis = 0L, kneeAngleDegrees = 150f)

        val cue = detector.evaluate(
            frame = frame,
            analyzer = SquatAnalyzer,
            phase = RepPhase.CONCENTRIC,
            minAngleThisRep = 130f,
        )

        assertEquals(FormFault.INSUFFICIENT_DEPTH, cue!!.fault)
    }

    @Test
    fun asymmetricShouldersFlagBarPath() {
        val detector = FormFaultDetector()
        val frame = SyntheticPose.frame(timestampMillis = 0L, shoulderDrop = 0.06f)

        val cue = detector.evaluate(
            frame = frame,
            analyzer = SquatAnalyzer,
            phase = RepPhase.CONCENTRIC,
            minAngleThisRep = 90f,
        )

        assertEquals(FormFault.BAR_PATH_ASYMMETRY, cue!!.fault)
    }

    @Test
    fun cuesAreThrottledToOnceEveryFourSeconds() {
        val detector = FormFaultDetector()
        val first = detector.evaluate(
            frame = kneeCaveFrame(0L),
            analyzer = SquatAnalyzer,
            phase = RepPhase.BOTTOM_INFLECTION,
            minAngleThisRep = 95f,
        )
        val tooSoon = detector.evaluate(
            frame = kneeCaveFrame(1_000L),
            analyzer = SquatAnalyzer,
            phase = RepPhase.BOTTOM_INFLECTION,
            minAngleThisRep = 95f,
        )
        val later = detector.evaluate(
            frame = kneeCaveFrame(4_000L),
            analyzer = SquatAnalyzer,
            phase = RepPhase.BOTTOM_INFLECTION,
            minAngleThisRep = 95f,
        )

        assertEquals(FormFault.KNEE_CAVE, first!!.fault)
        assertNull(tooSoon)
        assertEquals(FormFault.KNEE_CAVE, later!!.fault)
        assertEquals(4_000L, later.timestampMillis)
    }

    @Test
    fun topReadyProducesNoCue() {
        val detector = FormFaultDetector()

        val cue = detector.evaluate(
            frame = kneeCaveFrame(0L),
            analyzer = SquatAnalyzer,
            phase = RepPhase.TOP_READY,
            minAngleThisRep = null,
        )

        assertNull(cue)
    }

    @Test
    fun cleanBottomProducesNoCue() {
        val detector = FormFaultDetector()
        val frame = SyntheticPose.frame(timestampMillis = 0L, kneeAngleDegrees = 95f)

        val cue = detector.evaluate(
            frame = frame,
            analyzer = SquatAnalyzer,
            phase = RepPhase.BOTTOM_INFLECTION,
            minAngleThisRep = 95f,
        )

        assertNull(cue)
    }

    @Test
    fun heelRiseIsFlaggedDuringSquatDescent() {
        val detector = FormFaultDetector()
        val cue = detector.evaluate(
            frame = SyntheticPose.frame(
                timestampMillis = 0L,
                kneeAngleDegrees = 95f,
                heelRise = 0f,
            ),
            analyzer = SquatAnalyzer,
            phase = RepPhase.ECCENTRIC,
        )

        assertEquals(FormFault.HEEL_RISE, cue!!.fault)
    }

    @Test
    fun pushRulesFlagElbowFlareShoulderShrugAndWristDeviation() {
        assertEquals(
            FormFault.ELBOW_FLARE,
            detectorCue(
                frame = SyntheticPose.frame(
                    leftElbowOverride = 0.25f to 0.34f,
                ),
                analyzer = PushAnalyzer,
            )!!.fault,
        )
        assertEquals(
            FormFault.SHOULDER_SHRUG,
            detectorCue(
                frame = SyntheticPose.frame(shoulderDrop = -0.09f),
                analyzer = PushAnalyzer,
            )!!.fault,
        )
        assertEquals(
            FormFault.WRIST_DEVIATION,
            detectorCue(
                frame = SyntheticPose.frame(
                    leftWristOverride = 0.55f to 0.25f,
                ),
                analyzer = PushAnalyzer,
            )!!.fault,
        )
    }

    @Test
    fun hingeRulesFlagRoundedBackAndExcessiveKneeBend() {
        assertEquals(
            FormFault.BACK_ROUNDED,
            detectorCue(
                frame = SyntheticPose.frame(torsoLeanDegrees = 70f),
                analyzer = HingeAnalyzer,
            )!!.fault,
        )
        assertEquals(
            FormFault.KNEE_BEND,
            detectorCue(
                frame = SyntheticPose.frame(kneeAngleDegrees = 120f),
                analyzer = HingeAnalyzer,
            )!!.fault,
        )
    }

    @Test
    fun curlRuleFlagsElbowDrift() {
        val cue = detectorCue(
            frame = SyntheticPose.frame(leftElbowOverride = 0.25f to 0.34f),
            analyzer = CurlRaiseAnalyzer,
        )

        assertEquals(FormFault.ELBOW_DRIFT, cue!!.fault)
    }

    @Test
    fun highestSeverityFaultWinsWhenSeveralRulesFire() {
        val detector = FormFaultDetector()
        val cue = detector.evaluate(
            frame = SyntheticPose.frame(
                timestampMillis = 0L,
                kneeAngleDegrees = 95f,
                kneeInset = 0.06f,
                ankleSpread = 0.05f,
                torsoLeanDegrees = 60f,
            ),
            analyzer = SquatAnalyzer,
            phase = RepPhase.BOTTOM_INFLECTION,
            minAngleThisRep = 95f,
        )

        assertEquals(FormFault.KNEE_CAVE, cue!!.fault)
    }

    @Test
    fun faultCountsAggregateEveryEmittedCueWithoutPoseData() {
        val detector = FormFaultDetector()
        detector.evaluate(
            frame = kneeCaveFrame(0L),
            analyzer = SquatAnalyzer,
            phase = RepPhase.BOTTOM_INFLECTION,
            minAngleThisRep = 95f,
        )
        detector.evaluate(
            frame = kneeCaveFrame(4_000L),
            analyzer = SquatAnalyzer,
            phase = RepPhase.BOTTOM_INFLECTION,
            minAngleThisRep = 95f,
        )
        detector.evaluate(
            frame = SyntheticPose.frame(
                timestampMillis = 8_000L,
                kneeAngleDegrees = 95f,
                heelRise = 0f,
            ),
            analyzer = SquatAnalyzer,
            phase = RepPhase.ECCENTRIC,
        )

        assertEquals(2, detector.faultCounts[FormFault.KNEE_CAVE])
        assertEquals(1, detector.faultCounts[FormFault.HEEL_RISE])

        detector.reset()
        assertTrue(detector.faultCounts.isEmpty())
    }

    @Test
    fun historyKeepsDistinctFaultsForRecap() {
        val detector = FormFaultDetector()
        detector.evaluate(
            frame = kneeCaveFrame(0L),
            analyzer = SquatAnalyzer,
            phase = RepPhase.BOTTOM_INFLECTION,
            minAngleThisRep = 95f,
        )
        detector.evaluate(
            frame = SyntheticPose.frame(
                timestampMillis = 1_000L,
                kneeAngleDegrees = 95f,
                heelRise = 0f,
            ),
            analyzer = SquatAnalyzer,
            phase = RepPhase.ECCENTRIC,
        )

        val faults = detector.recentFaults(windowMs = 5_000L, nowMs = 1_000L)
        assertEquals(1, faults[FormFault.KNEE_CAVE])
        assertEquals(1, faults[FormFault.HEEL_RISE])
        assertEquals(2, detector.cueHistory.size)
    }

    private fun detectorCue(
        frame: PoseFrame,
        analyzer: BiomechanicalAnalyzer,
    ): FormCue? = FormFaultDetector().evaluate(
        frame = frame,
        analyzer = analyzer,
        phase = RepPhase.ECCENTRIC,
    )

    private fun kneeCaveFrame(timestamp: Long): PoseFrame = SyntheticPose.frame(
        timestampMillis = timestamp,
        kneeAngleDegrees = 95f,
        kneeInset = 0.03f,
        ankleSpread = 0.04f,
    )
}
