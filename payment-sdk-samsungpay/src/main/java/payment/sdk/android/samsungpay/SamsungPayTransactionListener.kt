package payment.sdk.android.samsungpay

import android.content.Context
import android.os.Bundle
import com.samsung.android.sdk.samsungpay.v2.payment.CardInfo
import com.samsung.android.sdk.samsungpay.v2.payment.CustomSheetPaymentInfo
import com.samsung.android.sdk.samsungpay.v2.payment.PaymentManager
import com.samsung.android.sdk.samsungpay.v2.payment.sheet.CustomSheet
import payment.sdk.android.core.TransactionServiceHttpAdapter

class SamsungPayTransactionListener(
    private val context: Context,
    private val samsungPayResponse: SamsungPayResponse,
    private val samsungPayAcceptLink: String,
    private val paymentToken: String,
    private val onCardInfoUpdate: (card: CardInfo?, customSheet: CustomSheet?) -> Unit
) : PaymentManager.CustomSheetTransactionInfoListener {
    override fun onCardInfoUpdated(cardInfo: CardInfo?, customSheet: CustomSheet?) {
        onCardInfoUpdate(cardInfo, customSheet)
    }

    override fun onFailure(code: Int, bundle: Bundle?) {
        samsungPayResponse.onFailure("Samsung Pay authorization failed with code $code")
    }

    override fun onSuccess(customSheetPaymentInfo: CustomSheetPaymentInfo?, encryptedObject: String?, bundle: Bundle?) {
        val transactionServiceHttpAdapter = TransactionServiceHttpAdapter(context)
        if (encryptedObject != null) {
            transactionServiceHttpAdapter.acceptSamsungPay(
                    encryptedObject,
                    samsungPayAcceptLink,
                    paymentToken) { status: Boolean, error: Exception? ->
                // Only a successful accept call is a success. An error must never be reported
                // to the merchant as a completed Samsung Pay payment.
                if (status) {
                    samsungPayResponse.onSuccess()
                } else {
                    samsungPayResponse.onFailure("Samsung Pay decryption failed")
                }
            }
        } else {
            samsungPayResponse.onFailure("Encrypted object could not be obtained")
        }
    }
}