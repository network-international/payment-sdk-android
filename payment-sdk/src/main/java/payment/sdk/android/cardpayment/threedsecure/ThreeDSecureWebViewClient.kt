package payment.sdk.android.cardpayment.threedsecure

import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.webkit.*

class ThreeDSecureWebViewClient(
        private val activity: ThreeDSecureWebViewActivity
) : WebViewClient() {

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        val endOf3ds = url?.contains("3ds_status=") == true && url.contains("state=")
        // Only a page served by the gateway that started this challenge may complete it.
        if (endOf3ds && isFromGateway(url)) {
            view?.stopLoading()
            Uri.parse(url).getQueryParameter("state")?.let { value ->
                on3dSecureCallback(value)
            } ?: activity.finishWithResult() // no state in the url
        }
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        view?.title?.let { activity.setTitle(it, url) }
    }

    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
        super.onReceivedError(view, request, error)
        // A failed subresource (image, script, frame) must not end the challenge; only a
        // failed main-frame load does.
        if (request?.isForMainFrame != false) {
            view?.stopLoading()
            activity.finishWithResult()
        }
    }

    override fun onReceivedSslError(view: WebView?, sslErrorHandler: SslErrorHandler?, error: SslError?) {
        sslErrorHandler?.cancel()
        view?.stopLoading()
        activity.finishWithResult()
    }

    /**
     * Compares the scheme and host of [url] with the gateway URL the challenge was started
     * against. A callback from any other origin, or over plain http, is ignored.
     */
    private fun isFromGateway(url: String?): Boolean {
        val expected = activity.intent?.getStringExtra(GATEWAY_URL_KEY)?.let { Uri.parse(it) }
            ?: return false
        val actual = Uri.parse(url ?: return false)
        val expectedHost = expected.host ?: return false
        return actual.scheme == "https" &&
            expected.scheme == "https" &&
            actual.host.equals(expectedHost, ignoreCase = true)
    }

    private fun on3dSecureCallback(state: String) {
        activity.finishWithResult(state = state)
    }

    companion object {
        internal const val ACS_URL_KEY = "acsUrl"
        internal const val ACS_PA_REQ_KEY = "acsPaReq"
        internal const val ACS_MD_KEY = "acsMd"
        internal const val GATEWAY_URL_KEY = "gatewayUrl"
    }
}
