package payment.sdk.android.core.interactor

import org.junit.Assert.assertEquals
import org.junit.Test

class AuthResponseTest {

    @Test
    fun `getAccessToken keeps '=' characters inside the token value`() {
        val response = AuthResponse.Success(
            cookies = listOf("access-token=abc=def==; Path=/", "payment-token=xyz"),
            orderUrl = "https://gateway.example/order"
        )

        assertEquals("abc=def==", response.getAccessToken())
    }

    @Test(expected = IllegalStateException::class)
    fun `getAccessToken rejects a cookie without a value`() {
        AuthResponse.Success(
            cookies = listOf("access-token; Path=/"),
            orderUrl = "https://gateway.example/order"
        ).getAccessToken()
    }
}
