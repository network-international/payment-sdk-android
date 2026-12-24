package payment.sdk.android.cardpayment.threedsecuretwo.webview

import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.webkit.*
import payment.sdk.android.sdk.R

class ThreeDSecureTwoWebViewClient(
        private val activity: ThreeDSecureTwoWebViewActivity
) : WebViewClient() {

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        val endOf3dsTwoFingerPrinting = url != null && isExpectedNotification(url)
        if (endOf3dsTwoFingerPrinting) {
            view?.stopLoading()
            activity.handleThreeDS2StageCompletion()
        }
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        view?.title?.let { activity.setWebViewToolbarTitle(AUTHENTICATING_3DS_TRANSACTION) }
    }

    /**
     * True when [url] has the same scheme, host and path as the notification URL this challenge
     * was started with. Query strings are ignored. Without an expected URL nothing matches.
     */
    private fun isExpectedNotification(url: String): Boolean {
        val expected = activity.expectedNotificationUrl?.let { Uri.parse(it) } ?: return false
        val actual = Uri.parse(url)
        return actual.scheme.equals(expected.scheme, ignoreCase = true) &&
            actual.host.equals(expected.host, ignoreCase = true) &&
            actual.path == expected.path
    }

    @Deprecated("Deprecated in Java")
    override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
        view?.stopLoading()
        activity.finishWithResult()
    }

    override fun onReceivedSslError(view: WebView?, sslErrorHandler: SslErrorHandler?, error: SslError?) {
        sslErrorHandler?.cancel()
        view?.stopLoading()
        activity.finishWithResult()
    }

    companion object {
        private val AUTHENTICATING_3DS_TRANSACTION: Int = R.string.authenticating_three_ds_two
    }
}
