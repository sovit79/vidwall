package com.sovit.vidwall

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * GitHub direct-APK build payment — PayApp (KRW) via the credit worker (PayApp/PayPal skill stack).
 * Flow: /api/checkout {plan:"k1000", phone} -> PayApp payurl -> browser payment
 *       -> poll /api/order?id= until status=paid & key -> grant 1,000 credits (claimed receipts deduped).
 */
object Billing {
    const val WORKER_BASE = "https://yt-llm-subtitle-proxy.sovit79.workers.dev"
    const val PLAN_ID = "k1000"
    const val CREDITS_PER_PURCHASE = 1000
    private const val KEY_CLAIMED = "claimed_receipts"
    private const val KEY_PENDING = "pending_order_id"

    internal var appContext: Context? = null

    /** 스토어 가격 표시 문자열. 직접 결제 빌드는 고정 1,000원. */
    var priceText by mutableStateOf("")
    var onCreditsGranted: ((Int) -> Unit)? = null
    var onStatus: ((String) -> Unit)? = null

    fun init(ctx: Context) {
        appContext = ctx.applicationContext
        if (priceText.isBlank()) priceText = ctx.getString(R.string.default_price)
    }

    fun canPurchase(): Boolean = true

    fun purchase(activity: Activity): Boolean {
        appContext = activity.applicationContext
        activity.startActivity(Intent(activity, PayActivity::class.java))
        return true
    }

    fun release() {}

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(VideoRepo.PREFS, Context.MODE_PRIVATE)

    /** 랜딩(웹) 결제로 받은 라이선스 키 형식. 워커 payments.js LICENSE_RE 와 동일. */
    private val LICENSE_KEY_RE = Regex("^ytk_[0-9a-f]{40}$")

    /**
     * 랜딩 결제 키(ytk_...)를 워커 /api/me 로 검증하고 남은 크레딧 수를 돌려준다.
     * 실패 시 IllegalStateException("bad_key" | "http_404" | "no_credits").
     */
    internal fun redeemKey(raw: String): Int {
        val k = raw.trim()
        if (!LICENSE_KEY_RE.matches(k)) throw IllegalStateException("bad_key")
        val c = URL(WORKER_BASE + "/api/me").openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("Authorization", "Bearer " + k)
        val credits = JSONObject(readText(c)).optInt("credits", 0)
        if (credits <= 0) throw IllegalStateException("no_credits")
        return credits
    }

    internal fun isClaimed(ctx: Context, key: String): Boolean =
        prefs(ctx).getStringSet(KEY_CLAIMED, emptySet())?.contains(key) == true

    internal fun markClaimed(ctx: Context, key: String) {
        val cur = prefs(ctx).getStringSet(KEY_CLAIMED, emptySet())?.toMutableSet() ?: mutableSetOf()
        cur.add(key)
        prefs(ctx).edit().putStringSet(KEY_CLAIMED, cur).apply()
    }

    internal fun pendingOrder(ctx: Context): String? = prefs(ctx).getString(KEY_PENDING, null)

    internal fun setPending(ctx: Context, orderId: String?) {
        prefs(ctx).edit().apply {
            if (orderId == null) remove(KEY_PENDING) else putString(KEY_PENDING, orderId)
        }.apply()
    }

    // ---- worker calls (blocking — call from Dispatchers.IO) ----

    /** @return orderId to payurl */
    internal fun checkout(phoneDigits: String): Pair<String, String> {
        val body = JSONObject()
            .put("plan", PLAN_ID)
            .put("provider", "payapp")
            .put("phone", phoneDigits)
            .toString()
        val res = JSONObject(httpPost(WORKER_BASE + "/api/checkout", body))
        val err = res.optJSONObject("error")?.optString("message")
        if (!err.isNullOrBlank()) throw IllegalStateException(err)
        return res.getString("orderId") to res.getString("payurl")
    }

    internal fun orderStatus(orderId: String): JSONObject =
        JSONObject(httpGet(WORKER_BASE + "/api/order?id=" + URLEncoder.encode(orderId, "UTF-8")))

    private fun readText(c: HttpURLConnection): String {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IllegalStateException("http_$code")
        return text
    }

    private fun httpPost(url: String, body: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        return readText(c)
    }

    private fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        return readText(c)
    }
}
