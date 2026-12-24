package payment.sdk.android.demo.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PaymentOrderAmountTest {

    @Test
    fun `converts to integer minor units without binary float artifacts`() {
        assertEquals(1005L, PaymentOrderAmount(10.05, "AED").toMinorUnits())
        assertEquals(30L, PaymentOrderAmount(0.1 + 0.2, "AED").toMinorUnits())
        assertEquals(1L, PaymentOrderAmount(0.005, "AED").toMinorUnits())
    }
}
