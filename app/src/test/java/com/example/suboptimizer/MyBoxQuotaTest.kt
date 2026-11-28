package com.example.suboptimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class MyBoxQuotaTest {
    @Test
    fun manualInputRetainsZeroDecimalsAndOverQuotaUsage() {
        assertEquals(MyBoxQuota(0, 32_212_254_720), parseMyBoxQuota("0", "30"))
        assertEquals(MyBoxQuota(46_707_769_344, 32_212_254_720), parseMyBoxQuota("43.5", "30"))
        for ((used, total) in listOf("" to "30", "-1" to "30", "1" to "0", "1e3" to "30", "1" to "99999999999")) {
            assertThrows(IllegalArgumentException::class.java) { parseMyBoxQuota(used, total) }
        }
    }

    @Test
    fun onlySingleBearerValueIsAccepted() {
        assertEquals("mbx_pat_example", cleanMyBoxToken(" mbx_pat_example\n"))
        assertNull(cleanMyBoxToken("mbx_pat_example\nextra"))
        assertNull(cleanMyBoxToken("mbx_pat_"))
        assertNull(cleanMyBoxToken("Bearer mbx_pat_example"))
    }

    @Test
    fun distinguishesInvalidTokenFromOtherFailures() {
        assertEquals(MyBoxError.AUTH, myBoxHttpError(401))
        assertEquals(MyBoxError.ACCESS, myBoxHttpError(403))
        assertEquals(MyBoxError.OVER_QUOTA, myBoxHttpError(507))
        assertEquals(MyBoxError.RATE_LIMIT, myBoxHttpError(429))
        assertEquals(MyBoxError.UNAVAILABLE, myBoxHttpError(302))
    }
}
