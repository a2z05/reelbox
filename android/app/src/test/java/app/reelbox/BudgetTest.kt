package app.reelbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetTest {
    @Test fun sixtySecondsOf1080pIsThirtySevenAndAHalfMegabytes() =
        assertEquals(37_500_000L, Budget.bytesFor(60, "1080p"))

    @Test fun hundredMegabytesHoldsTwoMinuteClipsOf1080p() {
        val p = Budget.plan(100.0, 60, "1080p")
        assertEquals(2, p.count)
        assertEquals(75_000_000L, p.usedBytes)
        assertTrue(p.usedBytes <= p.budgetBytes)
    }

    @Test fun tenMegabytesTrimsTheLengthInsteadOfOvershooting() {
        val p = Budget.plan(10.0, 60, "1080p")
        assertEquals(1, p.count)
        assertEquals(16, p.secondsEach)
        assertTrue("must never exceed the budget", p.usedBytes <= p.budgetBytes)
    }

    @Test fun askingForMoreThanFitsIsCappedNotOvershot() {
        val p = Budget.plan(100.0, 60, "1080p", wanted = 10)
        assertEquals(2, p.count)
        assertTrue(p.usedBytes <= p.budgetBytes)
    }

    @Test fun askingForFewerThanFitsIsHonoured() {
        val p = Budget.plan(100.0, 60, "1080p", wanted = 1)
        assertEquals(1, p.count)
    }

    @Test fun aBudgetTooSmallForEvenOneSecondYieldsNothing() {
        val p = Budget.plan(0.001, 60, "1080p")
        assertEquals(0, p.count)
        assertEquals(0L, p.usedBytes)
    }

    @Test fun negativeBudgetIsTreatedAsZeroNotACrash() {
        val p = Budget.plan(-50.0, 60, "1080p")
        assertEquals(0, p.count)
        assertTrue(p.usedBytes >= 0)
    }

    @Test fun unknownQualityFallsBackTo720pRatherThanThrowing() =
        assertEquals(Budget.bitrate("720p"), Budget.bitrate("8k-ultra"))

    @Test fun pickFittingKeepsOrderAndSkipsOvershoots() {
        val sizes = listOf(10_000_000L, 20_000_000L, 30_000_000L)
        assertEquals(listOf(0, 1), Budget.pickFitting(sizes, 50.0))
    }

    @Test fun pickFittingOnEmptyListIsEmpty() =
        assertTrue(Budget.pickFitting(emptyList(), 100.0).isEmpty())
}
