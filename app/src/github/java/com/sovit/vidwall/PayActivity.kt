package com.sovit.vidwall

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val BgPay = Color(0xFF0B1220)
private val PanelPay = Color(0xFF111C2E)
private val CyanPay = Color(0xFF22D3EE)
private val TextPay = Color(0xFFE8EEF7)
private val TextSubPay = Color(0xFF9FB3CC)

/** GitHub 직접 배포 APK 전용 결제 화면 (PayApp → 워커 주문 → 폴링 → 크레딧 1,000 충전). */
class PayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Billing.init(applicationContext)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = CyanPay,
                    onPrimary = Color(0xFF04222B),
                    background = BgPay,
                    surface = PanelPay,
                    onBackground = TextPay,
                    onSurface = TextPay,
                    surfaceVariant = Color(0xFF16233A),
                    onSurfaceVariant = TextSubPay,
                )
            ) {
                Surface(Modifier.fillMaxSize(), color = BgPay) { PayScreen(onClose = { finish() }) }
            }
        }
    }
}

@Composable
private fun PayScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var phone by remember { mutableStateOf("") }
    var orderId by remember { mutableStateOf(Billing.pendingOrder(ctx)) }
    var phase by remember { mutableStateOf(if (orderId != null) "waiting" else "input") }
    var message by remember { mutableStateOf<String?>(null) }
    var payUrl by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }

    fun refreshCreditsIfPaid(id: String) {
        scope.launch {
            checking = true
            val res = withContext(Dispatchers.IO) { runCatching { Billing.orderStatus(id) } }
            checking = false
            val obj = res.getOrNull() ?: return@launch
            val status = obj.optString("status")
            if (status == "paid") {
                val key = obj.optString("key")
                Billing.setPending(ctx, null)
                orderId = null
                if (key.isNotBlank() && !Billing.isClaimed(ctx, key)) {
                    Billing.markClaimed(ctx, key)
                    Credits.add(ctx, Billing.CREDITS_PER_PURCHASE)
                    Billing.onCreditsGranted?.invoke(Billing.CREDITS_PER_PURCHASE)
                    message = ctx.getString(R.string.pay_paid)
                } else {
                    message = ctx.getString(R.string.pay_already_claimed)
                }
                phase = "done"
            } else if (status == "refunded") {
                Billing.setPending(ctx, null)
                orderId = null
                message = ctx.getString(R.string.pay_refunded)
                phase = "error"
            }
        }
    }

    // 결제 대기 중이면 2.5초마다 주문 상태를 확인한다.
    LaunchedEffect(orderId, phase) {
        val id = orderId
        if (id == null || phase != "waiting") return@LaunchedEffect
        while (isActive) {
            val res = withContext(Dispatchers.IO) { runCatching { Billing.orderStatus(id) } }
            val obj = res.getOrNull()
            if (obj != null) {
                val status = obj.optString("status")
                if (status == "paid") {
                    val key = obj.optString("key")
                    Billing.setPending(ctx, null)
                    orderId = null
                    if (key.isNotBlank() && !Billing.isClaimed(ctx, key)) {
                        Billing.markClaimed(ctx, key)
                        Credits.add(ctx, Billing.CREDITS_PER_PURCHASE)
                        Billing.onCreditsGranted?.invoke(Billing.CREDITS_PER_PURCHASE)
                        message = ctx.getString(R.string.pay_paid)
                    } else {
                        message = ctx.getString(R.string.pay_already_claimed)
                    }
                    phase = "done"
                    break
                }
                if (status == "refunded") {
                    Billing.setPending(ctx, null)
                    orderId = null
                    message = ctx.getString(R.string.pay_refunded)
                    phase = "error"
                    break
                }
            }
            delay(2500)
        }
    }

    // 브라우저에서 결제하고 돌아오면 즉시 한 번 확인.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!checking) {
            orderId?.let { refreshCreditsIfPaid(it) }
        }
    }

    BackHandler { onClose() }

    Scaffold(containerColor = BgPay, contentWindowInsets = WindowInsets.safeDrawing) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.pay_title), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPay)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.pay_provider_note), fontSize = 13.sp, color = TextSubPay)
                Spacer(Modifier.height(16.dp))

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    placeholder = { Text(stringResource(R.string.pay_phone_hint), fontSize = 14.sp, color = TextSubPay) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(color = TextPay, fontSize = 15.sp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanPay,
                        unfocusedBorderColor = Color(0xFF2A3A55),
                        cursorColor = CyanPay,
                    )
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val digits = phone.replace(Regex("\\D"), "")
                        if (!Regex("^01[0-9]{8,9}$").matches(digits)) {
                            message = ctx.getString(R.string.pay_phone_invalid)
                            return@Button
                        }
                        scope.launch {
                            phase = "opening"
                            message = ctx.getString(R.string.pay_opening)
                            val r = withContext(Dispatchers.IO) { runCatching { Billing.checkout(digits) } }
                            r.onSuccess { (id, url) ->
                                orderId = id
                                payUrl = url
                                Billing.setPending(ctx, id)
                                phase = "waiting"
                                message = ctx.getString(R.string.pay_waiting)
                                try {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                } catch (_: Exception) {
                                }
                            }.onFailure {
                                phase = "error"
                                message = ctx.getString(R.string.pay_open_failed) + " (" + (it.message ?: "") + ")"
                            }
                        }
                    },
                    enabled = phase != "opening" && phase != "waiting",
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(stringResource(R.string.pay_button), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }

                if (phase == "waiting") {
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.pay_checking), fontSize = 13.sp, color = TextSubPay)
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = {
                            payUrl?.let { u ->
                                try {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(u))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                } catch (_: Exception) {
                                }
                            }
                        },
                        enabled = payUrl != null
                    ) { Text(stringResource(R.string.pay_reopen), fontSize = 13.sp, color = CyanPay) }
                }

                if (message != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        message!!,
                        fontSize = 14.sp,
                        fontWeight = if (phase == "done") FontWeight.Bold else FontWeight.Normal,
                        color = if (phase == "error") Color(0xFFFF8899) else CyanPay
                    )
                }
                Spacer(Modifier.height(16.dp))
                TextButton(onClick = { onClose() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.pay_close), fontSize = 14.sp, color = TextSubPay)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
