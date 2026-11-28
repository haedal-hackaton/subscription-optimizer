package com.example.suboptimizer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletTapTriggerTest {
    @Test
    fun startsOnTheThirdTapWithinTwoSecondsAndResetsAfterStarting() {
        val trigger = WalletTapTrigger()

        assertFalse(trigger.tap(10_000))
        assertFalse(trigger.tap(10_750))
        assertTrue(trigger.tap(12_000))
        assertFalse(trigger.tap(12_100))
        assertFalse(trigger.tap(12_200))
        assertTrue(trigger.tap(12_300))
    }

    @Test
    fun measuresTheWindowFromTheFirstTapAndStartsASeparateSequenceAfterItExpires() {
        val trigger = WalletTapTrigger()

        assertFalse(trigger.tap(10_000))
        assertFalse(trigger.tap(11_100))
        assertFalse(trigger.tap(12_001))
        assertFalse(trigger.tap(12_100))
        assertTrue(trigger.tap(12_200))
    }

    @Test
    fun clearingTheTriggerDiscardsPreviousTaps() {
        val trigger = WalletTapTrigger()
        trigger.tap(10_000)
        trigger.tap(10_400)
        trigger.reset()

        assertFalse(trigger.tap(10_800))
        assertFalse(trigger.tap(11_200))
        assertTrue(trigger.tap(11_600))
    }
}
