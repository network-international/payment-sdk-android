package payment.sdk.android.cardpayment.threedsecuretwo.webview

import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ThreeDSecureTwoWebViewClientTest {

    private val expectedNotification = "https://gateway.example/3ds2/method/notification"

    @Test
    fun `completes when the expected notification url is loaded`() {
        val activity = activityExpecting(expectedNotification)

        ThreeDSecureTwoWebViewClient(activity).onPageStarted(null, "$expectedNotification?threeDSServerTransID=1", null)

        verify(activity).handleThreeDS2StageCompletion()
    }

    @Test
    fun `ignores a page on another host with the same path`() {
        val activity = activityExpecting(expectedNotification)

        ThreeDSecureTwoWebViewClient(activity)
            .onPageStarted(null, "https://attacker.example/3ds2/method/notification", null)

        verify(activity, never()).handleThreeDS2StageCompletion()
    }

    @Test
    fun `ignores a page that only contains the notification path as text`() {
        val activity = activityExpecting(expectedNotification)

        ThreeDSecureTwoWebViewClient(activity)
            .onPageStarted(null, "https://attacker.example/?next=/3ds2/method/notification", null)

        verify(activity, never()).handleThreeDS2StageCompletion()
    }

    @Test
    fun `ignores every page when no expected notification url is known`() {
        val activity = activityExpecting(null)

        ThreeDSecureTwoWebViewClient(activity).onPageStarted(null, expectedNotification, null)

        verify(activity, never()).handleThreeDS2StageCompletion()
    }

    private fun activityExpecting(url: String?): ThreeDSecureTwoWebViewActivity = mock {
        on { expectedNotificationUrl } doReturn url
    }
}
