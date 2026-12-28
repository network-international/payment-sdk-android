package payment.sdk.android.cardpayment.widget

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import payment.sdk.android.sdk.R

@RunWith(RobolectricTestRunner::class)
class NumericMaskedEditTextTest {

    @Test
    @Config(sdk = [25])
    fun `sensitive input can be enabled below API 26`() {
        cvvField().enableSensitiveInput()
    }

    @Test
    @Config(sdk = [26])
    fun `sensitive input disables autofill from API 26`() {
        val field = cvvField()

        field.enableSensitiveInput()

        val editText = field.getChildAt(1) as EditText
        assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO, editText.importantForAutofill)
    }

    private fun cvvField(): NumericMaskedEditText {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_AppCompat_Light)
        val root = LayoutInflater.from(context).inflate(R.layout.view_card_input, null) as ViewGroup
        return root.findViewById(R.id.edit_cvv)
    }
}
