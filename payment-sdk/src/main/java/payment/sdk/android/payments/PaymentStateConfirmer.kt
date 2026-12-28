package payment.sdk.android.payments

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import payment.sdk.android.core.interactor.GetOrderApiInteractor

internal const val CONFIRM_TIMEOUT_MILLIS = 30_000L
internal const val CONFIRM_INTERVAL_MILLIS = 3_000L
internal const val STATUS_UNKNOWN_MESSAGE =
    "Payment status unknown. Check the order status before retrying."

internal val SUCCESSFUL_PAYMENT_STATES =
    setOf("AUTHORISED", "PURCHASED", "CAPTURED", "POST_AUTH_REVIEW")

private val UNSETTLED_PAYMENT_STATES = setOf("PENDING", "AWAIT_3DS")

/**
 * Reads the order until the payment with [paymentReference] reaches a settled state, for at most
 * [CONFIRM_TIMEOUT_MILLIS]. Returns null, or the unsettled state, when the result is still unknown.
 */
internal suspend fun GetOrderApiInteractor.awaitPaymentState(
    orderUrl: String,
    accessToken: String,
    paymentReference: String
): String? {
    var state: String? = null
    withTimeoutOrNull(CONFIRM_TIMEOUT_MILLIS) {
        while (true) {
            state = try {
                getOrder(orderUrl, accessToken)?.embedded?.payment
                    ?.firstOrNull { it.reference == paymentReference }?.state
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val current = state
            if (current != null && current !in UNSETTLED_PAYMENT_STATES) break
            delay(CONFIRM_INTERVAL_MILLIS)
        }
    }
    return state
}
