package com.dsh.modrepo.webui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import com.dsh.omnix.core.system.ShellExecutor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileInputStream
import java.net.URLConnection

/**
 * Built-in KernelSU / APatch / MMRL compatible WebUI host Activity.
 * Stages /data/adb/modules/<id>/webroot into app cache and exposes the `ksu` JS bridge.
 */
class WebUiActivity : ComponentActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var webView: WebView
    private var moduleId: String = ""
    private var moduleName: String = ""
    private var stagedRoot: File? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        moduleId = intent.getStringExtra(EXTRA_MODULE_ID).orEmpty()
        moduleName = intent.getStringExtra(EXTRA_MODULE_NAME).orEmpty().ifEmpty { moduleId }
        val webRoot = intent.getStringExtra(EXTRA_WEBROOT_PATH).orEmpty()

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            addJavascriptInterface(KsuWebBridge(), "ksu")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val uri = request?.url ?: return null
                    if (uri.host != "mui.kernelsu.org") return null
                    val rel = uri.path.orEmpty().trimStart('/').ifEmpty { "index.html" }
                    val root = stagedRoot ?: return null
                    val target = File(root, rel).canonicalFile
                    if (!target.path.startsWith(root.canonicalPath) || !target.isFile) return null
                    val mime = URLConnection.guessContentTypeFromName(target.name) ?: "application/octet-stream"
                    return WebResourceResponse(mime, "UTF-8", FileInputStream(target))
                }
            }
        }
        setContentView(webView)

        scope.launch {
            val cacheStage = File(cacheDir, "webui/$moduleId").apply {
                deleteRecursively()
                mkdirs()
            }
            val cpCmd = "cp -r ${ShellExecutor.quote(webRoot)}/. ${ShellExecutor.quote(cacheStage.absolutePath)}/ && " +
                "chmod -R a+rX ${ShellExecutor.quote(cacheStage.absolutePath)}"
            val r = ShellExecutor.su(cpCmd, 12_000L)
            if (r.ok && File(cacheStage, "index.html").exists()) {
                stagedRoot = cacheStage
                webView.loadUrl("https://mui.kernelsu.org/index.html")
            } else {
                Toast.makeText(this@WebUiActivity, "无法加载模块 WebUI：$moduleName", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
        stagedRoot?.deleteRecursively()
    }

    inner class KsuWebBridge {
        @JavascriptInterface
        fun exec(cmd: String): String = runBlocking(Dispatchers.IO) {
            ShellExecutor.su(cmd, 20_000L).stdout
        }

        @JavascriptInterface
        fun exec(cmd: String, optionsJson: String, callbackFunc: String) {
            scope.launch {
                val r = ShellExecutor.su(cmd, 20_000L)
                val outEsc = org.json.JSONObject.quote(r.stdout)
                val errEsc = org.json.JSONObject.quote(r.stderr)
                webView.evaluateJavascript("window.$callbackFunc(${r.exitCode}, $outEsc, $errEsc);", null)
            }
        }

        @JavascriptInterface
        fun toast(msg: String) {
            runOnUiThread { Toast.makeText(this@WebUiActivity, msg, Toast.LENGTH_SHORT).show() }
        }

        @JavascriptInterface
        fun moduleInfo(): String =
            """{"moduleDir":"/data/adb/modules/$moduleId","id":"$moduleId","name":"$moduleName"}"""

        @JavascriptInterface
        fun fullScreen(enable: Boolean) {
            // Edge-to-edge already enabled
        }
    }

    companion object {
        private const val EXTRA_MODULE_ID = "module_id"
        private const val EXTRA_MODULE_NAME = "module_name"
        private const val EXTRA_WEBROOT_PATH = "webroot_path"

        fun launch(context: Context, moduleId: String, moduleName: String, webRootPath: String) {
            context.startActivity(
                Intent(context, WebUiActivity::class.java).apply {
                    putExtra(EXTRA_MODULE_ID, moduleId)
                    putExtra(EXTRA_MODULE_NAME, moduleName)
                    putExtra(EXTRA_WEBROOT_PATH, webRootPath)
                }
            )
        }
    }
}
