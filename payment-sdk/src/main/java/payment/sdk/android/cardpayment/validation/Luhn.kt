package payment.sdk.android.cardpayment.validation

object Luhn {

    fun isValidPan(number: String): Boolean {
        // An empty or non-numeric value is never a PAN, even though its checksum is 0.
        if (number.isEmpty() || !number.all { it in '0'..'9' }) return false

        var checksum = 0

        for (i in number.length - 1 downTo 0 step 2) {
            checksum += number[i] - '0'
        }
        for (i in number.length - 2 downTo 0 step 2) {
            val n: Int = (number[i] - '0') * 2
            checksum += if (n > 9) n - 9 else n
        }

        return checksum % 10 == 0
    }
}
