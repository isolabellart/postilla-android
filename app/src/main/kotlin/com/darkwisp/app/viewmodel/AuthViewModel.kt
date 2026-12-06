package com.darkwisp.app.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.darkwisp.app.nostr.Keys
import com.darkwisp.app.nostr.Nip19
import com.darkwisp.app.nostr.Nip49
import com.darkwisp.app.nostr.hexToByteArray
import com.darkwisp.app.nostr.toHex
import com.darkwisp.app.nostr.wipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.darkwisp.app.repo.AccountInfo
import com.darkwisp.app.repo.FiatPreferences
import com.darkwisp.app.repo.KeyRepository
import com.darkwisp.app.repo.SigningMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class AuthViewModel(app: Application) : AndroidViewModel(app) {
    val keyRepo = KeyRepository(app)

    private val _nsecInput = MutableStateFlow("")
    val nsecInput: StateFlow<String> = _nsecInput

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _npub = MutableStateFlow<String?>(keyRepo.getNpub())
    val npub: StateFlow<String?> = _npub

    private val _signingMode = MutableStateFlow(if (keyRepo.isLoggedIn()) keyRepo.getSigningMode() else null)
    val signingModeFlow: StateFlow<SigningMode?> = _signingMode

    val accountsFlow: StateFlow<List<AccountInfo>> = keyRepo.accountsFlow

    var isAddingAccount: Boolean = false
    var previousAccountPubkey: String? = null

    val isLoggedIn: Boolean get() = keyRepo.isLoggedIn()

    fun updateNsecInput(value: String) {
        _nsecInput.value = value
        _error.value = null
    }

    fun signUp(): Boolean {
        return try {
            val keypair = Keys.generate()
            keyRepo.saveKeypair(keypair)
            keyRepo.reloadPrefs(keypair.pubkey.toHex())
            _npub.value = Nip19.npubEncode(keypair.pubkey)
            _signingMode.value = SigningMode.LOCAL
            _error.value = null
            // Brand-new accounts default to Fiat Mode (USD). Existing-account
            // logins do not touch these prefs, so a returning user's choice is
            // preserved and unknown-preference logins stay in Bitcoin mode.
            val fiatPrefs = FiatPreferences.get(getApplication())
            fiatPrefs.setFiatMode(true)
            fiatPrefs.setCurrency("USD")
            true
        } catch (e: Exception) {
            _error.value = "Failed to generate keys: ${e.message}"
            false
        }
    }

    fun logIn(): Boolean {
        val input = _nsecInput.value.trim()
        if (input.isBlank()) {
            _error.value = "Please enter your key"
            return false
        }
        return when {
            input.startsWith("nsec1") -> loginWithNsec(input)
            input.startsWith("npub1") -> loginWithNpub(input)
            input.length == 64 && input.all { it in '0'..'9' || it in 'a'..'f' } -> loginWithPubkeyHex(input)
            else -> {
                _error.value = "Invalid key format — enter an nsec or npub"
                false
            }
        }
    }

    suspend fun loginWithNcryptsec(ncryptsec: String, password: String): Boolean {
        val privkey = try {
            withContext(Dispatchers.Default) {
                Nip49.decrypt(ncryptsec.trim().removePrefix("nostr:"), password)
            }
        } catch (e: Exception) {
            _error.value = when (e) {
                is Nip49.Nip49Error.WrongPassword -> "Wrong password or damaged encrypted key."
                is Nip49.Nip49Error.TooExpensive -> "This encrypted key requires too much memory for this device."
                else -> "Could not decrypt this ncryptsec: ${e.message ?: "invalid encrypted key"}"
            }
            return false
        }

        try {
            val keypair = Keys.fromPrivkey(privkey)
            try {
                keyRepo.saveKeypair(keypair)
                keyRepo.reloadPrefs(keypair.pubkey.toHex())
                _npub.value = Nip19.npubEncode(keypair.pubkey)
                _signingMode.value = SigningMode.LOCAL
                _nsecInput.value = ""
                _error.value = null
                return true
            } finally {
                keypair.wipe()
            }
        } catch (e: Exception) {
            _error.value = "Could not import encrypted key: ${e.message}"
            return false
        } finally {
            privkey.wipe()
        }
    }

    private fun loginWithNsec(nsec: String): Boolean {
        return try {
            val privkey = Nip19.nsecDecode(nsec)
            val keypair = Keys.fromPrivkey(privkey)
            try {
                keyRepo.saveKeypair(keypair)
                keyRepo.reloadPrefs(keypair.pubkey.toHex())
                _npub.value = Nip19.npubEncode(keypair.pubkey)
                _signingMode.value = SigningMode.LOCAL
                _nsecInput.value = ""
                _error.value = null
                true
            } finally {
                keypair.wipe()
            }
        } catch (e: Exception) {
            _error.value = "Invalid nsec key: ${e.message}"
            false
        }
    }

    private fun loginWithNpub(npub: String): Boolean {
        return try {
            val pubkey = Nip19.npubDecode(npub)
            val pubkeyHex = pubkey.toHex()
            keyRepo.savePubkeyReadOnly(pubkeyHex)
            keyRepo.reloadPrefs(pubkeyHex)
            _npub.value = Nip19.npubEncode(pubkey)
            _signingMode.value = SigningMode.READ_ONLY
            _nsecInput.value = ""
            _error.value = null
            true
        } catch (e: Exception) {
            _error.value = "Invalid npub: ${e.message}"
            false
        }
    }

    private fun loginWithPubkeyHex(hex: String): Boolean {
        return try {
            keyRepo.savePubkeyReadOnly(hex)
            keyRepo.reloadPrefs(hex)
            _npub.value = Nip19.npubEncode(hex.hexToByteArray())
            _signingMode.value = SigningMode.READ_ONLY
            _nsecInput.value = ""
            _error.value = null
            true
        } catch (e: Exception) {
            _error.value = "Invalid pubkey: ${e.message}"
            false
        }
    }

    fun loginWithSigner(pubkeyHex: String, signerPackage: String?) {
        keyRepo.savePubkeyOnly(pubkeyHex, signerPackage)
        keyRepo.reloadPrefs(pubkeyHex)
        _npub.value = Nip19.npubEncode(pubkeyHex.hexToByteArray())
        _signingMode.value = SigningMode.REMOTE
        _error.value = null
    }

    fun switchAccount(pubkeyHex: String) {
        keyRepo.switchToAccount(pubkeyHex)
        keyRepo.reloadPrefs(pubkeyHex)
        _npub.value = Nip19.npubEncode(pubkeyHex.hexToByteArray())
        _signingMode.value = keyRepo.getSigningMode()
    }

    /** Reorder the account list in the switcher — offset -1 moves it up, +1 moves it down. */
    fun moveAccount(pubkeyHex: String, offset: Int) {
        keyRepo.moveAccount(pubkeyHex, offset)
    }

    /**
     * Logs out the current account. Returns true if other accounts remain
     * (caller should switch to the next one), false if no accounts left
     * (caller should navigate to AUTH).
     */
    fun logOut(): Boolean {
        val currentPubkey = keyRepo.getPubkeyHex()
        if (currentPubkey != null) {
            keyRepo.removeAccount(currentPubkey)
        } else {
            keyRepo.clearKeypair()
        }
        _npub.value = null
        _signingMode.value = null

        // If other accounts remain, switch to the first one
        val remaining = keyRepo.getAccountList()
        if (remaining.isNotEmpty()) {
            switchAccount(remaining.first().pubkeyHex)
            return true
        }
        return false
    }
}
