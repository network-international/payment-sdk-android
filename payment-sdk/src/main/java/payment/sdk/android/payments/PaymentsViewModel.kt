package payment.sdk.android.payments

import android.app.Application
import androidx.annotation.Keep
import androidx.annotation.RestrictTo
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.google.android.gms.wallet.Wallet
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import payment.sdk.android.aaniPay.AaniPayLauncher
import payment.sdk.android.cardpayment.threedsecuretwo.ThreeDSecureFactory
import payment.sdk.android.cardpayment.threedsecuretwo.webview.PartialAuthIntent
import payment.sdk.android.cardpayment.threedsecuretwo.webview.toIntent
import payment.sdk.android.visaInstalments.model.InstallmentPlan
import payment.sdk.android.visaInstalments.model.PlanFrequency
import payment.sdk.android.cardpayment.widget.DateFormatter
import payment.sdk.android.cardpayment.widget.LoadingMessage
import payment.sdk.android.core.CardMapping
import payment.sdk.android.core.OrderAmount
import payment.sdk.android.core.PaymentResponse
import payment.sdk.android.core.Utils.getQueryParameter
import payment.sdk.android.core.api.CoroutinesGatewayHttpClient
import payment.sdk.android.core.api.SDKHttpResponse
import payment.sdk.android.core.getAaniPayLink
import payment.sdk.android.core.getCardPaymentUrl
import payment.sdk.android.core.getGooglePayConfigUrl
import payment.sdk.android.core.getGooglePayUrl
import payment.sdk.android.core.getSelfUrl
import payment.sdk.android.core.interactor.AuthApiInteractor
import payment.sdk.android.core.interactor.AuthResponse
import payment.sdk.android.core.interactor.CardPaymentInteractor
import payment.sdk.android.core.interactor.MakeCardPaymentRequest
import payment.sdk.android.core.interactor.CardPaymentResponse
import payment.sdk.android.core.interactor.GetOrderApiInteractor
import payment.sdk.android.core.interactor.GetPayerIpInteractor
import payment.sdk.android.core.interactor.GooglePayAcceptInteractor
import payment.sdk.android.core.interactor.GooglePayConfigInteractor
import payment.sdk.android.core.interactor.VisaInstallmentPlanInteractor
import payment.sdk.android.core.interactor.VisaPlansResponse
import payment.sdk.android.core.interactor.VisaRequest
import payment.sdk.android.googlepay.GooglePayConfigFactory
import payment.sdk.android.googlepay.GooglePayJsonConfig
import payment.sdk.android.googlepay.env

@Keep
internal class PaymentsViewModel(
    private val cardPaymentsIntent: PaymentsRequest,
    private val authApiInteractor: AuthApiInteractor,
    private val cardPaymentInteractor: CardPaymentInteractor,
    private val visaInstalmentPlanInteractor: VisaInstallmentPlanInteractor,
    private val getPayerIpInteractor: GetPayerIpInteractor,
    private val googlePayConfigFactory: GooglePayConfigFactory,
    private val threeDSecureFactory: ThreeDSecureFactory,
    private val googlePayAcceptInteractor: GooglePayAcceptInteractor,
    private val getOrderApiInteractor: GetOrderApiInteractor,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private var _uiState: MutableStateFlow<PaymentsVMUiState> =
        MutableStateFlow(PaymentsVMUiState.Init)

    val uiState: StateFlow<PaymentsVMUiState> = _uiState.asStateFlow()

    private var _effects = MutableSharedFlow<PaymentsVMEffects>(replay = 1)

    val effect = _effects.asSharedFlow()

    private val _isProcessing = MutableStateFlow(false)
    val isProcessing: StateFlow<Boolean> = _isProcessing.asStateFlow()

    private var orderUrl: String? = null
    private var accessToken: String? = null

    /** Reference of the payment that is in a 3DS challenge. */
    private var challengedPaymentReference: String? = null

    /** True while the order is being checked. The payment screen must not be dismissed then. */
    var isConfirming: Boolean = false
        private set

    fun startGooglePayProcess() {
        _isProcessing.value = true
    }

    fun setProcessingFinished() {
        _isProcessing.value = false
    }

    fun authorize() {
        _uiState.update { PaymentsVMUiState.Loading(LoadingMessage.AUTH) }
        viewModelScope.launch(dispatcher) {
            val authCode = cardPaymentsIntent.paymentUrl.getQueryParameter("code")
            if (authCode.isNullOrBlank()) {
                return@launch
            }
            val authResponse = authApiInteractor.authenticate(
                authUrl = cardPaymentsIntent.authorizationUrl, authCode = authCode
            )
            when (authResponse) {
                is AuthResponse.Error -> _effects.emit(PaymentsVMEffects.Failed(authResponse.error.message.orEmpty()))

                is AuthResponse.Success -> {
                    getOrder(
                        authResponse.orderUrl,
                        authResponse.getAccessToken(),
                        authResponse.getPaymentCookie()
                    )
                }
            }
        }
    }

    suspend fun getOrder(orderUrl: String, accessToken: String, paymentCookie: String) {
        val order = requireNotNull(getOrderApiInteractor.getOrder(orderUrl, accessToken)) {
            _effects.emit(PaymentsVMEffects.Failed("Failed to fetch order details"))
            return
        }

        this.orderUrl = orderUrl
        this.accessToken = accessToken

        val payerIp = getPayerIpInteractor.getPayerIp(cardPaymentsIntent.paymentUrl).orEmpty()

        val amount = requireNotNull(order.amount?.value) {
            _effects.emit(PaymentsVMEffects.Failed("Failed to fetch order amount"))
            return
        }

        val currencyCode = requireNotNull(order.amount?.currencyCode) {
            _effects.emit(PaymentsVMEffects.Failed("Failed to fetch order currencyCode"))
            return
        }

        val supportedWallets = order.paymentMethods?.wallet.orEmpty()
        val apm = order.paymentMethods?.apm.orEmpty()

        val googlePayUrl = order.getGooglePayUrl()
        val googlePayConfig =
            takeIf { supportedWallets.contains("GOOGLE_PAY") && googlePayUrl != null }?.run {
                googlePayConfigFactory.checkGooglePayConfig(
                    googlePayConfigUrl = order.getGooglePayConfigUrl(),
                    accessToken = accessToken,
                    amount = amount,
                    currencyCode = currencyCode,
                    googlePayAcceptUrl = googlePayUrl.orEmpty()
                )
            }

        val aaniConfig = takeIf {
            apm.contains("AANI") && !order.getAaniPayLink().isNullOrBlank()
        }?.let {
            AaniPayLauncher.Config(
                amount = amount,
                currencyCode = currencyCode,
                payerIp = payerIp,
                accessToken = accessToken,
                anniPaymentLink = order.getAaniPayLink().orEmpty()
            )
        }

        val supportedCards = order.paymentMethods?.card.orEmpty()

        if (supportedCards.isEmpty()) {
            _effects.emit(PaymentsVMEffects.Failed("No supported card scheme found"))
            return
        }

        _uiState.update {
            PaymentsVMUiState.Authorized(
                accessToken = accessToken,
                paymentCookie = paymentCookie,
                orderUrl = orderUrl,
                supportedCards = CardMapping.mapSupportedCards(supportedCards),
                googlePayUiConfig = googlePayConfig,
                showWallets = supportedWallets.contains("GOOGLE_PAY") || apm.contains("AANI"),
                orderAmount = order.formattedAmount.orEmpty(),
                cardPaymentUrl = order.getCardPaymentUrl().orEmpty(),
                amount = amount,
                currencyCode = currencyCode,
                selfUrl = order.getSelfUrl().orEmpty(),
                locale = order.language,
                aaniConfig = aaniConfig,
                payerIp = payerIp
            )
        }
    }

    fun makeCardPayment(
        selfUrl: String,
        cardPaymentUrl: String,
        accessToken: String,
        paymentCookie: String,
        cardNumber: String,
        orderUrl: String,
        expiry: String,
        cvv: String,
        cardholderName: String,
        amount: Double,
        currencyCode: String,
        payerIp: String
    ) {
        val makeCardPaymentRequest = MakeCardPaymentRequest(
            payerIp = payerIp,
            paymentCookie = paymentCookie,
            cardHolder = cardholderName,
            expiry = DateFormatter.formatExpireDateForApi(expiry),
            cvv = cvv,
            paymentUrl = cardPaymentUrl,
            pan = cardNumber
        )
        _uiState.update { PaymentsVMUiState.Loading(LoadingMessage.PAYMENT) }
        viewModelScope.launch(dispatcher) {
            val response = visaInstalmentPlanInteractor.getPlans(
                cardNumber = cardNumber,
                token = paymentCookie,
                selfUrl = selfUrl
            )

            if (response is VisaPlansResponse.Success && response.visaPlans.matchedPlans.isNotEmpty()) {
                _uiState.update {
                    PaymentsVMUiState.ShowVisaPlans(
                        makeCardPaymentRequest = makeCardPaymentRequest,
                        visaPlans = response.visaPlans,
                        orderUrl = orderUrl,
                        orderAmount = OrderAmount(amount, currencyCode)
                    )
                }
            } else {
                initiateCardPayment(
                    makeCardPaymentRequest = makeCardPaymentRequest,
                    orderUrl = orderUrl,
                )
            }
        }
    }

    fun acceptGooglePay(paymentDataJson: String) {
        viewModelScope.launch(dispatcher) {
            val currentState = uiState.value

            if (currentState !is PaymentsVMUiState.Authorized || currentState.googlePayUiConfig?.googlePayAcceptUrl == null) {
                _effects.emit(PaymentsVMEffects.Failed("Authorization or Google Pay URL is missing"))
                return@launch
            }

            val googlePayUrl = currentState.googlePayUiConfig.googlePayAcceptUrl
            val response = googlePayAcceptInteractor.accept(
                googlePayUrl, currentState.accessToken, paymentDataJson
            )
            handleGooglePayResponse(response, googlePayUrl, currentState)
        }
    }

    private suspend fun handleGooglePayResponse(
        response: SDKHttpResponse,
        googlePayUrl: String,
        authorized: PaymentsVMUiState.Authorized
    ) {
        val payment = (response as? SDKHttpResponse.Success)?.let {
            runCatching { Gson().fromJson(it.body, PaymentResponse::class.java) }.getOrNull()
        }
        when (val state = payment?.state) {
            "AWAIT_3DS" -> {
                setProcessingFinished()
                initiate3DSecure(payment, authorized.orderUrl, authorized.paymentCookie)
            }

            "AWAITING_PARTIAL_AUTH_APPROVAL" -> {
                setProcessingFinished()
                startPartialAuth(payment.toIntent(authorized.paymentCookie))
            }

            "FAILED" -> _effects.emit(PaymentsVMEffects.Failed("Google Pay payment failed"))

            in SUCCESSFUL_PAYMENT_STATES -> emitGooglePaySuccess(state)

            else -> {
                // No final answer in the response: the order is the authority.
                val reference = payment?.reference
                    ?: googlePayUrl.substringAfter("/payments/", "").substringBefore("/")
                val confirmed = confirm(authorized.orderUrl, authorized.accessToken, reference)
                if (confirmed in SUCCESSFUL_PAYMENT_STATES) {
                    emitGooglePaySuccess(confirmed)
                } else {
                    val error = when {
                        response is SDKHttpResponse.Failed ->
                            "Google Pay accept failed: ${response.error.message}"

                        confirmed == "FAILED" -> "Google Pay payment failed"
                        else -> STATUS_UNKNOWN_MESSAGE
                    }
                    _effects.emit(PaymentsVMEffects.Failed(error))
                }
            }
        }
    }

    /** Google Pay keeps reporting authorised payments as success, as it did before. */
    private suspend fun emitGooglePaySuccess(state: String?) {
        _effects.emit(
            if (state == "POST_AUTH_REVIEW") PaymentsVMEffects.PostAuthReview
            else PaymentsVMEffects.Captured
        )
    }

    /**
     * Checks the order before a successful 3DS result is reported to the merchant. The state the
     * 3DS screen returned is only a signal to check.
     */
    fun confirmThreeDSResult() {
        viewModelScope.launch(dispatcher) {
            val url = orderUrl
            val token = accessToken
            val reference = challengedPaymentReference
            val confirmed = if (url != null && token != null && reference != null) {
                confirm(url, token, reference)
            } else {
                null
            }
            _effects.emit(
                when (confirmed) {
                    in SUCCESSFUL_PAYMENT_STATES -> PaymentsVMEffects.ThreeDSConfirmed(confirmed.orEmpty())
                    "FAILED" -> PaymentsVMEffects.Failed("3DS Failed")
                    else -> PaymentsVMEffects.Failed(STATUS_UNKNOWN_MESSAGE)
                }
            )
        }
    }

    private suspend fun confirm(orderUrl: String, accessToken: String, reference: String): String? {
        isConfirming = true
        _uiState.update { PaymentsVMUiState.Loading(LoadingMessage.PAYMENT) }
        return try {
            getOrderApiInteractor.awaitPaymentState(orderUrl, accessToken, reference)
        } finally {
            isConfirming = false
        }
    }

    private suspend fun initiate3DSecure(
        paymentResponse: PaymentResponse,
        orderUrl: String,
        paymentCookie: String
    ) {
        challengedPaymentReference = paymentResponse.reference
        try {
            if (paymentResponse.isThreeDSecureTwo()) {
                val request = threeDSecureFactory.buildThreeDSecureTwoDto(
                    paymentResponse = paymentResponse,
                    orderUrl = orderUrl,
                    paymentCookie = paymentCookie
                )
                _effects.emit(PaymentsVMEffects.InitiateThreeDSTwo(request))
            } else {
                val request =
                    threeDSecureFactory.buildThreeDSecureDto(paymentResponse = paymentResponse)
                _effects.emit(PaymentsVMEffects.InitiateThreeDS(request))
            }
        } catch (e: IllegalArgumentException) {
            _effects.emit(PaymentsVMEffects.Failed(e.message.orEmpty()))
        }
    }

    private suspend fun initiateCardPayment(
        makeCardPaymentRequest: MakeCardPaymentRequest,
        orderUrl: String,
    ) {
        val response = cardPaymentInteractor.makeCardPayment(makeCardPaymentRequest)

        if (response is CardPaymentResponse.Success) {
            when (response.paymentResponse.state) {
                "AUTHORISED" -> _effects.emit(PaymentsVMEffects.PaymentAuthorised)
                "PURCHASED" -> _effects.emit(PaymentsVMEffects.Purchased)
                "CAPTURED" -> _effects.emit(PaymentsVMEffects.Captured)
                "POST_AUTH_REVIEW" -> _effects.emit(PaymentsVMEffects.PostAuthReview)
                "AWAIT_3DS" -> initiate3DSecure(
                    response.paymentResponse, orderUrl, makeCardPaymentRequest.paymentCookie
                )

                "AWAITING_PARTIAL_AUTH_APPROVAL" -> {
                    response.paymentResponse.toIntent(makeCardPaymentRequest.paymentCookie).let { intent ->
                        startPartialAuth(intent)
                    }
                }

                "FAILED" -> _effects.emit(PaymentsVMEffects.Failed(" Payment Failed ${response.paymentResponse.threeDSOne?.summaryText.orEmpty()}"))
                else -> _effects.emit(PaymentsVMEffects.Failed("Unknown payment state: $uiState"))
            }
        } else {
            _effects.emit(PaymentsVMEffects.Failed((response as CardPaymentResponse.Error).error.message.orEmpty()))
        }
    }

    fun makeVisPayment(
        makeCardPaymentRequest: MakeCardPaymentRequest,
        selectedPlan: InstallmentPlan,
        orderUrl: String,
    ) {
        _uiState.update { PaymentsVMUiState.Loading(LoadingMessage.PAYMENT) }
        var visaRequest: VisaRequest? = null
        if (selectedPlan.frequency != PlanFrequency.PayInFull) {
            visaRequest = VisaRequest(
                planSelectionIndicator = true,
                vPlanId = selectedPlan.id,
                acceptedTAndCVersion = selectedPlan.terms?.version ?: 0
            )
        }
        viewModelScope.launch(dispatcher) {
            initiateCardPayment(
                makeCardPaymentRequest.copy(visaRequest = visaRequest),
                orderUrl = orderUrl
            )
        }
    }

    fun startPartialAuth(partialAuthIntent: PartialAuthIntent) {
        _uiState.update {
            PaymentsVMUiState.InitiatePartialAuth(partialAuthIntent)
        }
    }

    internal class Factory(private val cardPaymentsIntent: PaymentsRequest) :
        ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(
            modelClass: Class<T>, extras: CreationExtras
        ): T {
            val walletOptions =
                Wallet.WalletOptions.Builder()
                    .setEnvironment(cardPaymentsIntent.googlePayConfig.env())
                    .build();
            val httpClient = CoroutinesGatewayHttpClient()
            return PaymentsViewModel(
                cardPaymentsIntent = cardPaymentsIntent,
                authApiInteractor = AuthApiInteractor(httpClient, extras.requireApplication()),
                cardPaymentInteractor = CardPaymentInteractor(httpClient, extras.requireApplication()),
                visaInstalmentPlanInteractor = VisaInstallmentPlanInteractor(httpClient),
                getPayerIpInteractor = GetPayerIpInteractor(httpClient),
                threeDSecureFactory = ThreeDSecureFactory(),
                googlePayConfigFactory = GooglePayConfigFactory(
                    paymentsClient = Wallet.getPaymentsClient(
                        extras.requireApplication(), walletOptions
                    ),
                    googlePayJsonConfig = GooglePayJsonConfig(),
                    googlePayConfigInteractor = GooglePayConfigInteractor(httpClient),
                    merchantGatewayId = cardPaymentsIntent.googlePayConfig?.merchantGatewayId ?: ""
                ),
                googlePayAcceptInteractor = GooglePayAcceptInteractor(httpClient, extras.requireApplication()),
                getOrderApiInteractor = GetOrderApiInteractor(httpClient)
            ) as T
        }
    }
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
fun CreationExtras.requireApplication(): Application {
    return requireNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
}