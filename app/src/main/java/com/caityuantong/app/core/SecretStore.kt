package com.caityuantong.app.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 本地凭据加密：Android Keystore 内生成 AES-256-GCM 密钥（不可导出），密文存 SharedPreferences。
 * 换设备/卸载重装后密钥失效，旧密文解不开，程序按“未保存”处理并让用户重输。
 */
object SecretStore {
    private const val TAG = "CaiYuanTong"
    private const val KEY_ALIAS = "caityuantong.master.v1"
    private const val PREFS = "cy_secrets_v1"
    private const val GCM_TAG_BITS = 128

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun getOrCreateKey(): SecretKey {
        val ks = keyStore()
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun seal(plain: String): String? {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            "v1:" + Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.e(TAG, "secret seal failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun open(sealed: String): String? {
        if (!sealed.startsWith("v1:")) return null
        val parts = sealed.split(":")
        if (parts.size != 3) return null
        return try {
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val ct = Base64.decode(parts[2], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val ks = keyStore()
            val key = (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: return null
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "secret open failed: ${e.javaClass.simpleName}")
            null
        }
    }

    /** 写入一个秘密字段（覆盖）；value 为 null 表示删除。 */
    fun put(ctx: Context, name: String, value: String?) {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (value == null) { sp.edit().remove(name).apply(); return }
        val sealed = seal(value)
        if (sealed != null) sp.edit().putString(name, sealed).apply()
    }

    /** 读一个秘密字段；解不开返回 null（=当没存过）。 */
    fun get(ctx: Context, name: String): String? {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sealed = sp.getString(name, null) ?: return null
        return open(sealed)
    }

    fun remove(ctx: Context, name: String) = put(ctx, name, null)
}
