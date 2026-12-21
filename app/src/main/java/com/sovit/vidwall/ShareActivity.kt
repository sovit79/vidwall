package com.sovit.vidwall

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 동영상 파일 공유(video 형태) 또는 링크 공유(text/plain — 인스타그램·쓰레드·X)를
 * 받아 동영상을 저장한다.
 */
class ShareActivity : ComponentActivity() {

    private var state by mutableStateOf("saving")
    private var message by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = collectUris()
        val text = sharedText()
        val mime = intent.type
        message = getString(R.string.sh_saving)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF22D3EE),
                    onPrimary = Color(0xFF04222B),
                    background = Color(0xFF0B1220),
                    surface = Color(0xFF111C2E),
                    onBackground = Color(0xFFE8EEF7),
                    onSurface = Color(0xFFE8EEF7),
                )
            ) {
                Surface(Modifier.fillMaxSize(), color = Color(0xFF0B1220)) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        when (state) {
                            "saving", "downloading" -> {
                                CircularProgressIndicator(color = Color(0xFF22D3EE))
                                Spacer(Modifier.height(16.dp))
                                Text(message, color = Color(0xFFE8EEF7), fontSize = 16.sp, textAlign = TextAlign.Center)
                            }
                            "done" -> {
                                Text(stringResource(R.string.sh_done), color = Color(0xFFE8EEF7), fontSize = 18.sp)
                            }
                            else -> {
                                Text(stringResource(R.string.sh_failed_title), color = Color(0xFFE8EEF7), fontSize = 16.sp)
                                Spacer(Modifier.height(6.dp))
                                Text(message, color = Color(0xFF9FB3CC), fontSize = 13.sp, textAlign = TextAlign.Center)
                                Spacer(Modifier.height(16.dp))
                                Button(onClick = { finish() }) { Text(stringResource(R.string.sh_close)) }
                            }
                        }
                    }
                }
            }
        }

        if (uris.isEmpty() && text.isNullOrBlank()) {
            fail(getString(R.string.sh_empty_share))
            return
        }

        lifecycleScope.launch {
            when {
                uris.isNotEmpty() -> {
                    state = "saving"
                    message = getString(R.string.sh_saving)
                    val saved = withContext(Dispatchers.IO) {
                        uris.mapNotNull { VideoRepo.saveFromUri(applicationContext, it, mime) }
                    }
                    if (saved.isEmpty()) {
                        fail(getString(R.string.sh_no_access))
                        return@launch
                    }
                    complete(saved.first())
                }
                else -> {
                    state = "downloading"
                    message = getString(R.string.sh_downloading_link)
                    val shareText = text.orEmpty()
                    val result = withContext(Dispatchers.IO) {
                        LinkDownloader.download(applicationContext, shareText)
                    }
                    when (result) {
                        is LinkDownloader.Result.Saved -> complete(result.file)
                        is LinkDownloader.Result.Failed -> fail(result.reason)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // 공유 액티비티가 떠 있는 동안 다른 앱에서 다시 공유하면 새 인텐트로 다시 시작한다.
        setIntent(intent)
        recreate()
    }

    private fun complete(file: java.io.File) {
        state = "done"
        VideoRepo.setCurrent(applicationContext, file)
        startActivity(
            Intent(this@ShareActivity, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
        finish()
    }

    private fun fail(reason: String) {
        state = "failed"
        message = reason
    }

    private fun sharedText(): String? {
        val t = intent.getStringExtra(Intent.EXTRA_TEXT)
        val subj = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        return t ?: subj
    }

    private fun collectUris(): List<Uri> {
        val out = ArrayList<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val u = streamExtra()
                if (u != null) out.add(u)
                if (out.isEmpty()) intent.data?.let { out.add(it) }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = streamListExtra()
                if (list != null) out.addAll(list)
                if (out.isEmpty()) intent.data?.let { out.add(it) }
            }
        }
        return out
    }

    private fun streamExtra(): Uri? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    private fun streamListExtra(): ArrayList<Uri>? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM) as? ArrayList<Uri>
        }
}
