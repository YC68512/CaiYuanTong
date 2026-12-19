package com.caityuantong.app.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.caityuantong.app.data.campuscard.CampusCardSession
import com.caityuantong.app.data.laundry.LaundrySession
import com.caityuantong.app.data.water.WaterSession
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 慧生活798 / 胖乖生活登录会话的本机加密存储。
 * - 每个服务独立一格（water / laundry），互不覆盖；退出一个不会清掉另一个。
 * - 用 Android Keystore 内的 AES-256-GCM 密钥加密后写 SharedPreferences；应用内没有可直接读取的明文令牌文件。
 * - 仅保存登录令牌、内部账号编号和已打码手机号；不保存手机号明文、短信验证码、密码或支付凭据。
 * - 密钥由系统 Keystore 托管且不备份；清除应用数据、卸载或换机后密文无法解开，需要重新登录。
 */
class SecureSessionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun saveWater(s: WaterSession) {
        val obj = JSONObject().apply {
            put("token", s.token)
            put("uid", s.uid)
            put("phoneMasked", s.phoneMasked)
        }
        putEncrypted(SLOT_WATER, obj.toString())
    }

    fun loadWater(): WaterSession? {
        val obj = getDecrypted(SLOT_WATER) ?: return null
        val token = obj.optString("token")
        if (token.isBlank()) return null
        return WaterSession(token = token, uid = obj.optString("uid"), phoneMasked = obj.optString("phoneMasked"))
    }

    fun clearWater() = clear(SLOT_WATER)

    fun saveLaundry(s: LaundrySession) {
        val obj = JSONObject().apply {
            put("token", s.token)
            put("phoneMasked", s.phoneMasked)
        }
        putEncrypted(SLOT_LAUNDRY, obj.toString())
    }

    fun loadLaundry(): LaundrySession? {
        val obj = getDecrypted(SLOT_LAUNDRY) ?: return null
        val token = obj.optString("token")
        if (token.isBlank()) return null
        return LaundrySession(token = token, phoneMasked = obj.optString("phoneMasked"))
    }

    fun clearLaundry() = clear(SLOT_LAUNDRY)

    fun saveCampusCard(s: CampusCardSession) {
        val obj = JSONObject().apply {
            put("token", s.token)
            put("agent", s.agent)
            put("accountTail", s.accountTail)
        }
        putEncrypted(SLOT_CAMPUS_CARD, obj.toString())
    }

    fun loadCampusCard(): CampusCardSession? {
        val obj = getDecrypted(SLOT_CAMPUS_CARD) ?: return null
        val token = obj.optString("token")
        if (token.isBlank()) return null
        return CampusCardSession(token, obj.optString("agent").ifBlank { "h5" }, obj.optString("accountTail"))
    }

    fun clearCampusCard() = clear(SLOT_CAMPUS_CARD)

    /** 学习通自动刷新会话：只保存 WebView 登录后的 Cookie 串，加密保存。 */
    fun saveXuexitongCookie(cookie: String) {
        putEncrypted(SLOT_XUEXITONG, JSONObject().put("cookie", cookie).put("savedAt", System.currentTimeMillis()).toString())
    }

    fun loadXuexitongCookie(): String? {
        val obj = getDecrypted(SLOT_XUEXITONG) ?: return null
        return obj.optString("cookie").takeIf { it.isNotBlank() }
    }

    fun clearXuexitongCookie() = clear(SLOT_XUEXITONG)

    /** 教务空闲教室自动刷新会话：Cookie 串与对应 WebView UA，加密保存。 */
    fun saveJwxtWebSession(cookie: String, userAgent: String) {
        putEncrypted(
            SLOT_JWXT,
            JSONObject().put("cookie", cookie).put("userAgent", userAgent).put("savedAt", System.currentTimeMillis()).toString(),
        )
    }

    fun loadJwxtWebSession(): Pair<String, String>? {
        val obj = getDecrypted(SLOT_JWXT) ?: return null
        val cookie = obj.optString("cookie")
        if (cookie.isBlank()) return null
        return cookie to obj.optString("userAgent")
    }

    fun clearJwxtWebSession() = clear(SLOT_JWXT)

    private fun clear(slot: String) {
        prefs.edit().remove(slot).apply()
    }

    private fun putEncrypted(slot: String, plain: String) {
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            cipher.updateAAD(slot.toByteArray(Charsets.UTF_8))
            val iv = cipher.iv
            val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val blob = ByteArray(iv.size + ct.size)
            System.arraycopy(iv, 0, blob, 0, iv.size)
            System.arraycopy(ct, 0, blob, iv.size, ct.size)
            prefs.edit().putString(slot, Base64.encodeToString(blob, Base64.NO_WRAP)).apply()
        } catch (_: Exception) {
            // Keystore 不可用时不降级保存明文；本次仍能正常使用内存会话，只是下次需重新登录。
            AppLog.w("安全会话存储：当前无法加密保存（未写入任何明文）")
        }
    }

    private fun getDecrypted(slot: String): JSONObject? {
        val encoded = prefs.getString(slot, null) ?: return null
        return try {
            val blob = Base64.decode(encoded, Base64.NO_WRAP)
            if (blob.size <= IV_BYTES) { prefs.edit().remove(slot).apply(); return null }
            val iv = blob.copyOfRange(0, IV_BYTES)
            val ct = blob.copyOfRange(IV_BYTES, blob.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            val key = (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: return null
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(slot.toByteArray(Charsets.UTF_8))
            val plain = String(cipher.doFinal(ct), Charsets.UTF_8)
            JSONObject(plain)
        } catch (_: Exception) {
            // 密文损坏、密钥不在（换机/恢复备份）或认证失败：丢弃这一格，要求重新登录
            prefs.edit().remove(slot).apply()
            null
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    companion object {
        private const val PREFS = "cy_secure_sessions_v1"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "cyt_life_sessions_aes256_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
        private const val SLOT_WATER = "water"
        private const val SLOT_LAUNDRY = "laundry"
        private const val SLOT_CAMPUS_CARD = "campus_card"
        private const val SLOT_XUEXITONG = "xuexitong_cookie"
        private const val SLOT_JWXT = "jwxt_web_session"
    }
}
