package com.sovit.vidwall

import android.app.Activity
import android.app.WallpaperManager
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Bg = Color(0xFF0B1220)
private val Panel = Color(0xFF111C2E)
private val PanelSel = Color(0xFF16233A)
private val Cyan = Color(0xFF22D3EE)
private val TextMain = Color(0xFFE8EEF7)
private val TextSub = Color(0xFF9FB3CC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RatingState.onLaunch(applicationContext)
        VideoRepo.ensureDefaultVideo(applicationContext)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Cyan,
                    onPrimary = Color(0xFF04222B),
                    background = Bg,
                    surface = Panel,
                    onBackground = TextMain,
                    onSurface = TextMain,
                    secondaryContainer = PanelSel,
                    onSecondaryContainer = TextMain,
                    surfaceVariant = PanelSel,
                    onSurfaceVariant = TextSub,
                )
            ) {
                Surface(Modifier.fillMaxSize(), color = Bg) { VidWallScreen() }
            }
        }
    }
}

@Composable
private fun VidWallScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var videos by remember { mutableStateOf(VideoRepo.list(ctx)) }
    var selectedPath by remember {
        mutableStateOf((VideoRepo.current(ctx) ?: videos.firstOrNull())?.absolutePath)
    }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val activity = ctx as? Activity
    var credits by remember { mutableStateOf(Credits.balance(ctx)) }
    var linkInput by remember { mutableStateOf("") }
    var keyInput by remember { mutableStateOf("") }
    // 별점 흐름: 자동 팝업(적용 3회+) 또는 수동 버튼으로 연다. 다이얼로그는 기기 판정 없음.
    var rateDialog by remember { mutableStateOf(RatingState.shouldPrompt(ctx)) }
    var feedbackStars by remember { mutableStateOf<Int?>(null) }

    fun onRateStars(stars: Int) {
        RatingState.markRated(ctx, stars)
        RatingState.markAsked(ctx)
        rateDialog = false
        if (stars >= 4) {
            activity?.let { requestPlayReview(it) }
            status = ctx.getString(R.string.rate_thanks, "★".repeat(stars))
        } else {
            feedbackStars = stars
        }
    }

    DisposableEffect(Unit) {
        Billing.onCreditsGranted = { amount ->
            credits = Credits.balance(ctx)
            status = ctx.getString(R.string.status_granted, amount)
        }
        Billing.onStatus = { msg -> status = msg }
        Billing.init(ctx)
        onDispose {
            Billing.onCreditsGranted = null
            Billing.onStatus = null
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        videos = VideoRepo.list(ctx)
        credits = Credits.balance(ctx)
        // 공유/링크로 새로 저장된 영상이 있으면 그 영상이 current 가 되므로 선택도 맞춘다.
        val cur = VideoRepo.current(ctx)?.takeIf { it.exists() }
        val sel = selectedPath?.let { File(it) }
        if (cur != null && cur.absolutePath != selectedPath) {
            selectedPath = cur.absolutePath
        } else if (sel == null || !sel.exists()) {
            selectedPath = (cur ?: videos.firstOrNull())?.absolutePath
        }
    }

    val selected = selectedPath?.let { File(it) }?.takeIf { it.exists() }

    fun withCredit(f: File, apply: () -> Unit) {
        if (!VideoRepo.isDefault(f)) {
            if (!Credits.consume(ctx)) {
                status = ctx.getString(R.string.status_no_credits)
                return
            }
            credits = Credits.balance(ctx)
        }
        apply()
    }

    fun noteApplied() {
        RatingState.onApply(ctx)
        if (!rateDialog && RatingState.shouldPrompt(ctx)) rateDialog = true
    }

    fun downloadFromLink(raw: String) {
        if (raw.isBlank()) {
            status = ctx.getString(R.string.status_link_empty)
            return
        }
        scope.launch {
            busy = true
            status = ctx.getString(R.string.status_link_downloading)
            val res = withContext(Dispatchers.IO) { LinkDownloader.download(ctx.applicationContext, raw) }
            busy = false
            when (res) {
                is LinkDownloader.Result.Saved -> {
                    videos = VideoRepo.list(ctx)
                    selectedPath = res.file.absolutePath
                    VideoRepo.setCurrent(ctx, res.file)
                    linkInput = ""
                    status = ctx.getString(R.string.status_link_saved)
                }
                is LinkDownloader.Result.Failed -> status = res.reason
            }
        }
    }

    fun applyLiveWallpaper(f: File) {
        VideoRepo.setCurrent(ctx, f)
        status = ctx.getString(R.string.status_opening_preview)
        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                ComponentName(ctx, VideoWallpaperService::class.java)
            )
        }
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            try {
                ctx.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
            } catch (e2: Exception) {
                status = ctx.getString(R.string.status_cannot_open_wallpaper, e2.message ?: "")
            }
        }
    }

    fun setFrame(f: File, flags: Int, label: String) {
        scope.launch {
            busy = true
            status = ctx.getString(R.string.status_setting, label)
            val bmp = withContext(Dispatchers.IO) {
                val raw = VideoRepo.frame(f) ?: return@withContext null
                val (sw, sh) = screenSize(ctx)
                VideoRepo.centerCrop(raw, sw, sh)
            }
            if (bmp == null) {
                status = ctx.getString(R.string.status_frame_failed)
                busy = false
                return@launch
            }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    WallpaperManager.getInstance(ctx).setBitmap(bmp, null, true, flags)
                }
            }
            status = res.fold(
                { ctx.getString(R.string.status_set_done, label) },
                { ctx.getString(R.string.status_set_failed, it.message ?: it.javaClass.simpleName) }
            )
            if (res.isSuccess) {
                busy = false
                noteApplied()
            } else {
                busy = false
            }
        }
    }

    fun exportGallery(f: File) {
        scope.launch {
            busy = true
            status = ctx.getString(R.string.status_exporting)
            val uri = withContext(Dispatchers.IO) { VideoRepo.exportToGallery(ctx, f) }
            if (uri == null) {
                status = ctx.getString(R.string.status_export_failed)
                busy = false
                return@launch
            }
            status = ctx.getString(R.string.status_exported)
            busy = false
            try {
                ctx.startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, VideoRepo.mimeOf(f))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                )
            } catch (_: Exception) {
            }
        }
    }

    val cfg = LocalConfiguration.current
    val previewHeight = (cfg.screenHeightDp * 0.32f).coerceIn(150f, 300f).dp
    Scaffold(containerColor = Bg, contentWindowInsets = WindowInsets.safeDrawing) { pad ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(pad),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(8.dp))
            Text("VidWall", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = TextMain)
            Text(
                stringResource(R.string.subtitle),
                fontSize = 13.sp, color = TextSub
            )
            Spacer(Modifier.height(10.dp))

            // 변경 횟수 + 결제
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Panel)
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.credits_left), fontSize = 14.sp, color = TextSub)
                    Spacer(Modifier.weight(1f))
                    Text(stringResource(R.string.credits_count, credits), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Cyan)
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val a = activity
                        if (a == null) {
                            status = ctx.getString(R.string.status_cannot_pay)
                        } else if (!Billing.purchase(a)) {
                            status = ctx.getString(R.string.status_no_product)
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        stringResource(
                            R.string.buy_button,
                            Billing.priceText ?: stringResource(R.string.default_price)
                        ),
                        fontWeight = FontWeight.Bold, fontSize = 14.sp
                    )
                }
                if (BuildConfig.DIRECT_PAY) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        placeholder = { Text(stringResource(R.string.redeem_hint), fontSize = 13.sp, color = TextSub) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = TextStyle(color = TextMain, fontSize = 13.sp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Cyan,
                            unfocusedBorderColor = Color(0xFF2A3A55),
                            cursorColor = Cyan,
                        )
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            val k = keyInput.trim()
                            scope.launch {
                                busy = true
                                val res = runCatching { withContext(Dispatchers.IO) { Billing.redeemKey(k) } }
                                if (res.isSuccess) {
                                    if (Billing.isClaimed(ctx, k)) {
                                        status = ctx.getString(R.string.status_redeem_used)
                                    } else {
                                        Billing.markClaimed(ctx, k)
                                        Credits.add(ctx, Billing.CREDITS_PER_PURCHASE)
                                        credits = Credits.balance(ctx)
                                        keyInput = ""
                                        status = ctx.getString(R.string.status_redeemed, Billing.CREDITS_PER_PURCHASE)
                                    }
                                } else {
                                    status = ctx.getString(R.string.status_redeem_failed)
                                }
                                busy = false
                            }
                        },
                        enabled = keyInput.isNotBlank() && !busy,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(stringResource(R.string.redeem_button), fontSize = 13.sp) }
                }
                if (BuildConfig.DEBUG) {
                    TextButton(
                        onClick = {
                            Credits.add(ctx, 1000)
                            credits = Credits.balance(ctx)
                            status = ctx.getString(R.string.test_charge_btn)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.test_charge_btn), fontSize = 12.sp, color = TextSub) }
                }
            }
            Spacer(Modifier.height(10.dp))

            // 링크로 저장
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Panel)
                    .padding(12.dp)
            ) {
                Text(stringResource(R.string.link_title), fontSize = 14.sp, color = TextSub)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = linkInput,
                    onValueChange = { linkInput = it },
                    placeholder = { Text(stringResource(R.string.link_hint), fontSize = 13.sp, color = TextSub) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(color = TextMain, fontSize = 13.sp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Cyan,
                        unfocusedBorderColor = Color(0xFF2A3A55),
                        cursorColor = Cyan,
                    )
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val text = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                            if (text.isNotBlank()) linkInput = text.trim()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(stringResource(R.string.link_paste), fontSize = 13.sp) }
                    OutlinedButton(
                        onClick = { linkInput = "" },
                        enabled = linkInput.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(stringResource(R.string.link_clear), fontSize = 13.sp) }
                }
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { downloadFromLink(linkInput) },
                    enabled = linkInput.isNotBlank() && !busy,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) { Text(stringResource(R.string.link_download), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(12.dp))

            if (selected == null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Panel),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(R.string.empty_videos),
                        color = TextSub, fontSize = 14.sp
                    )
                }
            } else {
                VideoFrame(
                    selected,
                    Modifier
                        .fillMaxWidth()
                        .height(previewHeight)
                        .clip(RoundedCornerShape(16.dp)),
                    maxSide = 1080,
                    contentScale = ContentScale.Fit
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    selected.name + "  ·  " + humanSize(selected.length()) +
                        "  ·  " + SimpleDateFormat("M/d HH:mm", Locale.getDefault()).format(Date(selected.lastModified())),
                    fontSize = 12.sp, color = TextSub
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.videos_header, videos.size),
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain
            )
            Spacer(Modifier.height(4.dp))

            videos.forEach { f ->
                val sel = f.absolutePath == selectedPath
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (sel) PanelSel else Panel)
                        .border(
                            width = if (sel) 1.dp else 0.dp,
                            color = if (sel) Cyan else Color.Transparent,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            selectedPath = f.absolutePath
                            VideoRepo.setCurrent(ctx, f)
                            status = null
                        }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VideoFrame(f, Modifier.size(54.dp, 72.dp).clip(RoundedCornerShape(8.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            f.name, fontSize = 12.sp, color = TextMain,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            humanSize(f.length()) + " · " +
                                SimpleDateFormat("M/d HH:mm", Locale.getDefault()).format(Date(f.lastModified())),
                            fontSize = 11.sp, color = TextSub
                        )
                    }
                    TextButton(onClick = {
                        VideoRepo.delete(ctx, f)
                        videos = VideoRepo.list(ctx)
                        if (sel) {
                            selectedPath = (VideoRepo.current(ctx) ?: videos.firstOrNull())?.absolutePath
                        }
                        status = ctx.getString(R.string.deleted)
                    }) { Text(stringResource(R.string.delete), fontSize = 12.sp, color = TextSub) }
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { selected?.let { f -> withCredit(f) { applyLiveWallpaper(f) } } },
                enabled = selected != null && !busy,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(stringResource(R.string.btn_live), fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = {
                    selected?.let { f ->
                        val label = ctx.getString(R.string.label_lock_wallpaper)
                        withCredit(f) { setFrame(f, WallpaperManager.FLAG_LOCK, label) }
                    }
                },
                enabled = selected != null && !busy,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(stringResource(R.string.btn_lock), fontSize = 15.sp)
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = {
                    selected?.let { f ->
                        val label = ctx.getString(R.string.label_home_wallpaper)
                        withCredit(f) { setFrame(f, WallpaperManager.FLAG_SYSTEM, label) }
                    }
                },
                enabled = selected != null && !busy,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(stringResource(R.string.btn_home_still), fontSize = 15.sp)
            }
            Spacer(Modifier.height(6.dp))
            TextButton(
                onClick = { selected?.let { exportGallery(it) } },
                enabled = selected != null && !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.export_gallery), fontSize = 14.sp)
            }

            Spacer(Modifier.height(6.dp))
            TextButton(
                onClick = { rateDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.rate_entry), fontSize = 14.sp, color = Cyan)
            }
            if (status != null) {
                Spacer(Modifier.height(6.dp))
                Text(status!!, fontSize = 13.sp, color = Cyan)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.note),
                fontSize = 12.sp, color = TextSub
            )
            Spacer(Modifier.height(16.dp))
        }
        }
    }

    if (rateDialog) {
        RatingStarsDialog(
            onDismiss = {
                RatingState.markAsked(ctx)
                rateDialog = false
            },
            onSubmit = { onRateStars(it) },
        )
    }
    feedbackStars?.let { stars ->
        RatingFeedbackDialog(
            stars = stars,
            onDismiss = { feedbackStars = null },
            onSend = { text ->
                RatingState.saveFeedback(ctx, stars, text)
                sendFeedbackMail(ctx, stars, text)
                feedbackStars = null
                status = ctx.getString(R.string.feedback_saved)
            },
        )
    }
}

private fun screenSize(ctx: Context): Pair<Int, Int> {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val wm = ctx.getSystemService(WindowManager::class.java)
        val b = wm.maximumWindowMetrics.bounds
        b.width() to b.height()
    } else {
        val dm = ctx.resources.displayMetrics
        dm.widthPixels to dm.heightPixels
    }
}

@Composable
private fun VideoFrame(
    file: File,
    modifier: Modifier,
    maxSide: Int = 240,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val bmp by produceState<Bitmap?>(initialValue = null, file.absolutePath, maxSide) {
        value = withContext(Dispatchers.IO) { VideoRepo.frameScaled(file, maxSide) }
    }
    Box(modifier.background(PanelSel), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) {
            Image(
                b.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale
            )
        } else {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = Cyan)
        }
    }
}

private fun humanSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
    else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
}
