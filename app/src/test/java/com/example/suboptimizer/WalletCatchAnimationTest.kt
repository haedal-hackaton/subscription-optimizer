package com.example.suboptimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WalletCatchAnimationTest {
    @Test
    fun showsTheFirstFrameImmediatelyAndAdvancesEvery85Milliseconds() {
        for (frame in 0 until 15) {
            assertEquals(frame, walletCatchFrameIndex(frame * 85L))
            assertEquals(frame, walletCatchFrameIndex(frame * 85L + 84L))
        }
    }

    @Test
    fun endsAfterTheLastFrameInsteadOfLooping() {
        assertNull(walletCatchFrameIndex(-1))
        assertNull(walletCatchFrameIndex(1_275))
        assertNull(walletCatchFrameIndex(Long.MAX_VALUE))
    }
}
