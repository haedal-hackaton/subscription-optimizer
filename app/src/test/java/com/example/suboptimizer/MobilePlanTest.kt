package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MobilePlanTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun acceptsBlankZeroAndWholeWonAsDistinctValues() {
        assertNull(MobilePlan.fromInput(monthlyBill = " ").monthlyBillWon)
        assertEquals(0L, MobilePlan.fromInput(monthlyBill = "0").monthlyBillWon)
        assertEquals(39_000L, MobilePlan.fromInput(monthlyBill = " 39000 ").monthlyBillWon)
        assertEquals(Long.MAX_VALUE, MobilePlan.fromInput(monthlyBill = Long.MAX_VALUE.toString()).monthlyBillWon)
    }

    @Test
    fun rejectsNegativeMalformedAndOutOfRangeBills() {
        for (value in listOf("-1", "-0", "+1", "1.5", "1,000", "1 000", "천원", "9223372036854775808")) {
            assertThrows("input: $value", IllegalArgumentException::class.java) {
                MobilePlan.fromInput(monthlyBill = value)
            }
        }
    }

    @Test
    fun retainsOptionalMvnoFieldsOnlyForMvnoCarrier() {
        val mvno = MobilePlan.fromInput(
            carrier = MobileCarrier.MVNO,
            planName = " 데이터 10GB ",
            operatorName = " 사업자 ",
            network = MobileNetwork.KT
        )
        assertEquals("데이터 10GB", mvno.planName)
        assertEquals("사업자", mvno.operatorName)
        assertEquals(MobileNetwork.KT, mvno.network)

        val changed = MobilePlan.fromInput(
            carrier = MobileCarrier.SKT,
            operatorName = "이전 사업자",
            network = MobileNetwork.KT
        )
        assertNull(changed.operatorName)
        assertEquals(MobileNetwork.UNKNOWN, changed.network)
    }

    @Test
    fun saveReopenEditAndResetRoundTripThroughDataStore() = runBlocking {
        val file = folder.root.resolve("mobile_plan.preferences_pb")
        fun open(job: Job) = MobilePlanStore(
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + job),
                produceFile = { file }
            )
        )

        val initialJob = Job()
        val saved = MobilePlan.fromInput(
            carrier = MobileCarrier.MVNO,
            planName = "데이터 10GB",
            monthlyBill = "0",
            operatorName = "사업자",
            network = MobileNetwork.LGU
        )
        try {
            val store = open(initialJob)
            assertEquals(MobilePlan(), store.plan.first())
            store.save(saved)
        } finally {
            initialJob.cancelAndJoin()
        }

        val reopenedJob = Job()
        try {
            val store = open(reopenedJob)
            assertEquals(saved, store.plan.first())
            val edited = MobilePlan.fromInput(
                carrier = MobileCarrier.KT,
                planName = "변경한 요금제",
                familyDiscount = FamilyDiscountSelection(
                    FamilyBundle.KT_TOTAL, option = FamilyDiscountOption.KT_BASIC, ktTotal = KtFamilyTotal.FROM_141_900
                ),
                ktComparisonPlan = KtComparisonPlan.BASIC_110
            )
            store.save(edited)
            assertEquals(edited, store.plan.first())
            val changedCarrier = MobilePlan.fromInput(
                carrier = MobileCarrier.SKT,
                familyDiscount = edited.familyDiscount,
                ktComparisonPlan = edited.ktComparisonPlan
            )
            store.save(changedCarrier)
            assertEquals(MobilePlan(carrier = MobileCarrier.SKT), store.plan.first())
            store.reset()
            assertEquals(MobilePlan(), store.plan.first())
        } finally {
            reopenedJob.cancelAndJoin()
        }
    }

    @Test
    fun restoredFormReadsAfterAnInFlightReset() = runBlocking {
        val job = Job()
        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + job),
            produceFile = { folder.root.resolve("restore.preferences_pb") }
        )
        val store = MobilePlanStore(dataStore)
        val entered = CompletableDeferred<Unit>()
        val finishReset = CompletableDeferred<Unit>()
        try {
            store.save(MobilePlan.fromInput(carrier = MobileCarrier.SKT, monthlyBill = "0"))
            val reset = async {
                dataStore.edit {
                    entered.complete(Unit)
                    finishReset.await()
                    it.clear()
                }
            }
            entered.await()
            val restored = async(start = CoroutineStart.UNDISPATCHED) { store.readAfterPendingWrites() }
            finishReset.complete(Unit)
            reset.await()
            assertEquals(MobilePlan(), restored.await())
        } finally {
            job.cancelAndJoin()
        }
    }
}
