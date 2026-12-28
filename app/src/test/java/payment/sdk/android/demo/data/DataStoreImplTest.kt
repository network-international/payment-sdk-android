package payment.sdk.android.demo.data

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import payment.sdk.android.core.SavedCard

class DataStoreImplTest {

    private val editor: SharedPreferences.Editor = mockk(relaxed = true)
    private val preferences: SharedPreferences = mockk(relaxed = true)
    private val context: Context = mockk()

    private val card = SavedCard(
        cardholderName = "name",
        scheme = "VISA",
        expiry = "2030-01",
        cardToken = "token-123",
        recaptureCsc = true,
        maskedPan = "411111******1111"
    )

    private val reversingCipher = object : CardStorageCipher {
        override fun encrypt(plainText: String) = plainText.reversed()
        override fun decrypt(cipherText: String) = cipherText.reversed()
    }

    private fun store(cipher: CardStorageCipher): DataStoreImpl {
        every { context.getSharedPreferences(any(), any()) } returns preferences
        every { preferences.edit() } returns editor
        every { editor.putString(any(), any()) } returns editor
        every { editor.remove(any()) } returns editor
        every { preferences.getString(any(), any()) } returns null
        return DataStoreImpl(context, cipher)
    }

    @Test
    fun `card token is not written as plain text`() {
        val value = slot<String>()
        val sut = store(reversingCipher)
        every { editor.putString(DataStoreImpl.KEY_SAVED_CARDS, capture(value)) } returns editor

        sut.saveCard(card)

        assertFalse(value.captured.contains(card.cardToken))
        assertEquals(true, value.captured.reversed().contains(card.cardToken))
    }

    @Test
    fun `card is not stored when it cannot be encrypted`() {
        val unavailable = object : CardStorageCipher {
            override fun encrypt(plainText: String): String? = null
            override fun decrypt(cipherText: String): String? = null
        }

        store(unavailable).saveCard(card)

        verify(exactly = 0) { editor.putString(any(), any()) }
    }

    @Test
    fun `plain text cards from earlier builds are removed`() {
        every { preferences.contains(DataStoreImpl.KEY_PLAIN_SAVED_CARDS) } returns true

        store(reversingCipher)

        verify { editor.remove(DataStoreImpl.KEY_PLAIN_SAVED_CARDS) }
        verify { editor.remove(DataStoreImpl.KEY_PLAIN_SAVED_CARD) }
    }
}
