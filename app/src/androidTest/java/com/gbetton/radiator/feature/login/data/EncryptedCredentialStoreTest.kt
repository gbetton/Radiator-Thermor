package com.gbetton.radiator.feature.login.data

import android.content.Context
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gbetton.radiator.core.security.KeystoreStringCipher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on a device because it needs the real Android Keystore and shared preferences. */
@RunWith(AndroidJUnit4::class)
class EncryptedCredentialStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("test_credentials", Context.MODE_PRIVATE)
    private val store = EncryptedCredentialStore(preferences, KeystoreStringCipher("test_credentials_key"))
    private val credentials = Credentials(username = "jane@example.com", password = "s3cret")

    @After
    fun tearDown() {
        preferences.edit { clear() }
    }

    @Test
    fun savedCredentialsAreLoadedBack() {
        store.save(credentials)

        assertEquals(credentials, store.load())
    }

    @Test
    fun savingReplacesPreviousCredentials() {
        store.save(credentials)
        val updated = Credentials(username = "john@example.com", password = "n3w")
        store.save(updated)

        assertEquals(updated, store.load())
    }

    @Test
    fun credentialsAreNeverStoredInPlaintext() {
        store.save(credentials)

        val stored = preferences.all.values.joinToString()
        assertFalse(stored.contains(credentials.username))
        assertFalse(stored.contains(credentials.password))
    }

    @Test
    fun clearDeletesSavedCredentials() {
        store.save(credentials)
        store.clear()

        assertNull(store.load())
        assertEquals(0, preferences.all.size)
    }

    @Test
    fun loadReturnsNullWhenNothingIsSaved() {
        assertNull(store.load())
    }

    @Test
    fun unreadableCredentialsAreDropped() {
        preferences.edit {
            putString("username", "not encrypted")
            putString("password", "garbage")
        }

        assertNull(store.load())
        assertEquals(0, preferences.all.size)
    }
}
