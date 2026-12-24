package payment.sdk.android.core.api

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class CoroutinesGatewayHttpClientTest {

    @Test
    fun `get refuses a plain http url`() = runBlocking {
        val response = CoroutinesGatewayHttpClient().get("http://gateway.example/order", emptyMap(), Body.Empty())

        assertTrue(response is SDKHttpResponse.Failed)
        assertTrue((response as SDKHttpResponse.Failed).error.message.orEmpty().contains("https"))
    }

    @Test
    fun `post refuses a plain http url`() = runBlocking {
        val response = CoroutinesGatewayHttpClient().post("http://gateway.example/order", emptyMap(), Body.Empty())

        assertTrue(response is SDKHttpResponse.Failed)
        assertTrue((response as SDKHttpResponse.Failed).error.message.orEmpty().contains("https"))
    }
}
