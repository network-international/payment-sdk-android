package payment.sdk.android.visaInstalments.model

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import payment.sdk.android.core.CostInfo
import payment.sdk.android.core.LastInstallment
import payment.sdk.android.core.MatchedPlan
import payment.sdk.android.core.OrderAmount
import payment.sdk.android.core.VisaPlans

@RunWith(RobolectricTestRunner::class)
class InstallmentPlanTest {

    @Test
    fun `plans with an unknown frequency are dropped, not shown as pay in full`() {
        val plans = VisaPlans(
            matchedPlans = listOf(
                matchedPlan(frequency = "MONTHLY"),
                matchedPlan(frequency = "QUARTERLY")
            )
        )

        val result = InstallmentPlan.fromVisaPlans(plans, OrderAmount(100.0, "AED"))

        assertEquals(listOf(PlanFrequency.PayInFull, PlanFrequency.MONTHLY), result.map { it.frequency })
    }

    private fun matchedPlan(frequency: String) = MatchedPlan(
        costInfo = CostInfo(
            annualPercentageRate = 12.0,
            currency = "AED",
            lastInstallment = LastInstallment(
                amount = 50.0,
                installmentFee = 0.0,
                totalAmount = 50.0,
                upfrontFee = 0.0
            ),
            totalFees = 0.0,
            totalPlanCost = 100.0,
            totalRecurringFees = 0.0,
            totalUpfrontFees = 0.0
        ),
        fundedBy = emptyList(),
        installmentFrequency = frequency,
        name = "plan",
        numberOfInstallments = 2,
        termsAndConditions = emptyList(),
        type = "INSTALMENT",
        vPlanID = "id-$frequency",
        vPlanIDRef = "ref-$frequency"
    )
}
