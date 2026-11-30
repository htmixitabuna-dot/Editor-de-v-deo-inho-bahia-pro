package com.example

import android.annotation.SuppressLint
import android.content.ContentValues
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.ValueCallback
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ObsidianBg
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(AndroidColor.parseColor("#06040B")),
      navigationBarStyle = SystemBarStyle.dark(AndroidColor.parseColor("#06040B")),
    )
    setContent {
      MyApplicationTheme {
        EditorProHostScreen(onExitApp = { finish() })
      }
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EditorProHostScreen(onExitApp: () -> Unit) {
  val context = LocalContext.current
  var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  var customFullscreenView by remember { mutableStateOf<View?>(null) }
  var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }

  val videoPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      val cb = filePathCallback
      filePathCallback = null
      if (uri != null) {
        cb?.onReceiveValue(arrayOf(uri))
      } else {
        cb?.onReceiveValue(null)
      }
    }

  val exportBridge = remember(context) {
    AndroidExportBridge(
      context = context,
      onSavedMessage = { msg ->
        android.os.Handler(android.os.Looper.getMainLooper()).post {
          Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
      },
    )
  }

  BackHandler {
    val wv = webViewRef
    if (customFullscreenView != null) {
      customViewCallback?.onCustomViewHidden()
      customFullscreenView = null
      customViewCallback = null
      return@BackHandler
    }
    if (wv != null) {
      wv.evaluateJavascript("window.handleAndroidBack ? window.handleAndroidBack() : false") { result ->
        if (result != "true") {
          onExitApp()
        }
      }
    } else {
      onExitApp()
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      webViewRef?.destroy()
    }
  }

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(ObsidianBg)
        .windowInsetsPadding(WindowInsets.safeDrawing)
  ) {
    AndroidView(
      modifier = Modifier.fillMaxSize(),
      factory = { ctx ->
        WebView(ctx).apply {
          setBackgroundColor(AndroidColor.parseColor("#06040B"))
          layoutParams =
            ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.MATCH_PARENT,
            )

          settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            useWideViewPort = true
            loadWithOverviewMode = true
          }

          addJavascriptInterface(exportBridge, "AndroidBridge")

          webViewClient =
            object : WebViewClient() {
              override fun shouldInterceptRequest(
                view: WebView?,
                request: android.webkit.WebResourceRequest?,
              ): android.webkit.WebResourceResponse? {
                val path = request?.url?.path ?: ""
                if (path.endsWith("IMG-20261130-WA3236_8be4ee9e.jpg")) {
                  return try {
                    android.webkit.WebResourceResponse(
                      "image/jpeg",
                      null,
                      ctx.assets.open("editor_logo.jpg"),
                    )
                  } catch (_: Exception) {
                    null
                  }
                }
                return super.shouldInterceptRequest(view, request)
              }
            }
          webChromeClient =
            object : WebChromeClient() {
              override fun onShowFileChooser(
                webView: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?,
              ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                val acceptTypes = fileChooserParams?.acceptTypes?.filter { it.isNotBlank() }?.toTypedArray()
                val mimeFilter =
                  if (acceptTypes != null && acceptTypes.isNotEmpty()) acceptTypes
                  else arrayOf("video/*")
                videoPickerLauncher.launch(mimeFilter)
                return true
              }

              override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customFullscreenView != null) {
                  callback?.onCustomViewHidden()
                  return
                }
                customFullscreenView = view
                customViewCallback = callback
              }

              override fun onHideCustomView() {
                customFullscreenView = null
                customViewCallback = null
              }
            }

          val html = ctx.assets.open("index.html").bufferedReader().use { it.readText() }
          loadDataWithBaseURL("https://editorproinhobahia.local/", html, "text/html", "UTF-8", null)
          webViewRef = this
        }
      },
    )

    customFullscreenView?.let { fsView ->
      AndroidView(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        factory = { ctx ->
          FrameLayout(ctx).apply {
            (fsView.parent as? ViewGroup)?.removeView(fsView)
            addView(
              fsView,
              FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              ),
            )
          }
        },
      )
    }
  }
}

private class AndroidExportBridge(
  private val context: android.content.Context,
  private val onSavedMessage: (String) -> Unit,
) {
  private data class PendingExport(
    val fileName: String,
    val mimeType: String,
    val tempFile: File,
    val out: FileOutputStream,
  )

  private val pending = ConcurrentHashMap<String, PendingExport>()

  @JavascriptInterface
  fun startExport(fileName: String, mimeType: String): String {
    val id = UUID.randomUUID().toString()
    val safeName = fileName.ifBlank { "EditorProInhoBahia.mp4" }
    val tempFile = File(context.cacheDir, "export_$id.tmp")
    val out = FileOutputStream(tempFile)
    pending[id] = PendingExport(safeName, mimeType.ifBlank { "video/mp4" }, tempFile, out)
    return id
  }

  @JavascriptInterface
  fun appendExportChunk(exportId: String, base64Chunk: String) {
    val item = pending[exportId] ?: return
    if (base64Chunk.isEmpty()) return
    val bytes = Base64.decode(base64Chunk, Base64.DEFAULT)
    item.out.write(bytes)
  }

  @JavascriptInterface
  fun finishExport(exportId: String) {
    val item = pending.remove(exportId) ?: return
    try {
      item.out.flush()
      item.out.close()

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values =
          ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, item.fileName)
            put(MediaStore.Video.Media.MIME_TYPE, item.mimeType)
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/EditorProInhoBahia")
            put(MediaStore.Video.Media.IS_PENDING, 1)
          }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
          resolver.openOutputStream(uri)?.use { dst ->
            FileInputStream(item.tempFile).use { src -> src.copyTo(dst) }
          }
          values.clear()
          values.put(MediaStore.Video.Media.IS_PENDING, 0)
          resolver.update(uri, values, null, null)
          onSavedMessage("Vídeo salvo em Filmes/EditorProInhoBahia!")
        } else {
          onSavedMessage("Erro ao salvar vídeo na galeria")
        }
      } else {
        val moviesDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        val outFile = File(moviesDir, item.fileName)
        FileInputStream(item.tempFile).use { src ->
          FileOutputStream(outFile).use { dst -> src.copyTo(dst) }
        }
        onSavedMessage("Vídeo salvo em: ${outFile.absolutePath}")
      }
    } catch (e: Exception) {
      onSavedMessage("Erro ao finalizar exportação: ${e.message}")
    } finally {
      item.tempFile.delete()
    }
  }
}
