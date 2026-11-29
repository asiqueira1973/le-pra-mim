package com.dablab.lepramim.providers

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.dablab.lepramim.data.Provedor
import java.security.KeyStore as JavaKeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Diz quais provedores têm chave conectada (base de [ProviderAvailability]; testes usam um falso). */
fun interface KeyAvailability {
    /** Há chave gravada para o provedor. */
    fun has(p: Provedor): Boolean
}

/**
 * Guarda a chave de API de cada provedor (princípio 2, seção 20.2; equivale ao `KeychainStore`).
 * A chave é cifrada com AES/GCM por uma chave do Android Keystore que não sai do aparelho
 * (não exportável); o texto cifrado e o IV ficam no arquivo privado `lepramim_keys`, que está
 * fora do backup (data_extraction_rules). A chave só sai daqui para o header da requisição ao
 * host oficial; nunca é registrada, impressa nem copiada para outro lugar.
 */
class KeyStore(context: Context) : KeyAvailability {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Grava (ou troca) a chave do provedor. Lança se o sistema recusar a cifra. */
    fun save(p: Provedor, key: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val ciphertext = cipher.doFinal(key.toByteArray(Charsets.UTF_8))
        val ok = prefs.edit()
            .putString(entry(p, "ct"), Base64.getEncoder().encodeToString(ciphertext))
            .putString(entry(p, "iv"), Base64.getEncoder().encodeToString(cipher.iv))
            .commit()
        check(ok) { "não foi possível gravar a chave" }
    }

    /** Lê a chave do provedor, ou nulo se não houver (ou se não der para decifrar). */
    fun read(p: Provedor): String? {
        val ct = prefs.getString(entry(p, "ct"), null) ?: return null
        val iv = prefs.getString(entry(p, "iv"), null) ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, Base64.getDecoder().decode(iv)))
            String(cipher.doFinal(Base64.getDecoder().decode(ct)), Charsets.UTF_8)
        }.getOrNull()
    }

    /** Apaga a chave do provedor ("Remover chave", critério 8.5). */
    fun delete(p: Provedor) {
        prefs.edit().remove(entry(p, "ct")).remove(entry(p, "iv")).commit()
    }

    /** Há chave legível gravada para o provedor. */
    override fun has(p: Provedor): Boolean = read(p) != null

    /** Só os 4 últimos caracteres, com "••••" antes (T13, critério 8.5). */
    fun masked(p: Provedor): String? = read(p)?.let(::mask)

    /** Chave AES do Keystore do app; criada na primeira vez. */
    private fun secretKey(): SecretKey {
        val ks = JavaKeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun entry(p: Provedor, kind: String) = "lepramim.${p.raw}.$kind"

    companion object {
        /** Arquivo privado (fora do backup) com os textos cifrados. */
        const val FILE = "lepramim_keys"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "lepramim_api_keys"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128

        /** Máscara de uma chave: "••••" + 4 últimos caracteres (T13). */
        fun mask(secret: String): String = "••••" + secret.takeLast(4)
    }
}
