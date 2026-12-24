package payment.sdk.android.core

import android.content.Context
import android.net.Uri
import payment.sdk.android.core.api.Body
import payment.sdk.android.core.api.CoroutinesGatewayHttpClient
import payment.sdk.android.core.api.HttpClient
import payment.sdk.android.core.interactor.DeviceIdProvider
import java.util.*
import kotlin.collections.HashMap

class TransactionServiceHttpAdapter(private val context: Context) : TransactionService {
    val httpClient: HttpClient = CoroutinesGatewayHttpClient()

    private val deviceId by lazy {
        DeviceIdProvider.getDeviceId(context)
    }
    override fun getAuthTokenFromCode(url: String, code: String, success: (List<String>, String) -> Unit, error: (Exception) -> Unit) {
        httpClient.post(
            url = url,
            headers = mapOf(
                HEADER_ACCEPT to "application/vnd.ni-payment.v2+json",
                HEADER_CONTENT_TYPE to "application/x-www-form-urlencoded"
            ),
            body = Body.Form(mapOf(
                "code" to code
            )),
            success = { (headers, response) ->
                val cookies = headers[HEADER_SET_COOKIE]
                val orderUrl = response.json("_links")?.json("cnp:order")
                    ?.string("href")
                success(cookies!!, orderUrl!!)
            },
            error = { exception ->
                error(exception)
            })
    }

    override fun authorizePayment(order: Order, onResponse: (authTokens: HashMap<String, String>?, error: Exception?) -> Unit) {
        val authUrl = order?.links?.paymentAuthorizationUrl?.href
        val paymentUrl = order?.links?.paymentUrl?.href

        if (paymentUrl == null) {
            onResponse(null, Exception("No authcode found"))
            return
        }

        if (authUrl == null) {
            onResponse(null, Exception("No payment authorization url found"))
            return
        }

        val authCode = Uri.parse(paymentUrl).getQueryParameter("code")

        if (authCode == null) {
            onResponse(null, Exception("No auth code found"))
            return
        }

        httpClient.post(
                url = authUrl,
                headers = mapOf(
                        HEADER_CONTENT_TYPE to "application/x-www-form-urlencoded",
                        HEADER_ACCEPT to "application/vnd.ni-payment.v2+json",
                        HEADER_FINGERPRINT to deviceId
                ),
                body = Body.Form(mapOf(
                        "code" to authCode
                )),
                success = { (headers) ->
                    val cookies = headers[HEADER_SET_COOKIE]
                    if (cookies == null) {
                        onResponse(null, Exception("No auth cookie found"))
                    } else {
                        val setCookieHeaders: List<String> = ArrayList<String>(cookies)
                        val authTokens = HashMap<String, String>()
                        for (header in setCookieHeaders) {
                            val tokenComponents = header.split(";").toTypedArray() // Split and remove other attributes
                            // Split the name and token on the first '=' only; token values may contain '='.
                            val token = tokenComponents[0].split("=", limit = 2)
                            if (token.size == 2) {
                                authTokens[token[0]] = token[1]
                            }
                        }
                        onResponse(authTokens, null)
                    }
                },
                error = { exception ->
                    onResponse(null, exception)
                })
    }

    override fun acceptSamsungPay(encryptedObject: String,
                                  samsungPayLink: String,
                                  paymentToken: String,
                                  onResponse: (status: Boolean, error: Exception?) -> Unit) {
        val body = HashMap<String, String>()
        body["encryptedObj"] = encryptedObject

        httpClient.put(
                url = samsungPayLink,
                headers = mapOf(
                        HEADER_CONTENT_TYPE to "application/vnd.ni-payment.v2+json",
                        HEADER_ACCEPT to "application/vnd.ni-payment.v2+json",
                        HEADER_AUTHORIZATION to "Bearer $paymentToken",
                        HEADER_FINGERPRINT to deviceId
                ),

                body = Body.JsonStr(body),
                success = { _ ->
                    onResponse(true, null)
                },
                error = { exception ->
                    onResponse(false, exception)
                })
    }

    companion object {
        internal const val HEADER_ACCEPT = "Accept"
        internal const val HEADER_FINGERPRINT = "X-Payer-Fingerprint"
        internal const val HEADER_CONTENT_TYPE = "Content-Type"
        internal const val HEADER_SET_COOKIE = "Set-Cookie"
        internal const val HEADER_AUTHORIZATION = "Authorization"
    }

}