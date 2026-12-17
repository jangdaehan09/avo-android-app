package app.avo

import android.annotation.SuppressLint
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import app.avo.data.Prefs

/**
 * Full Scale runs in its own screen with a plain WebView. Inside Compose the page was drawn through the
 * screen-transition layers, which left it black on some phones.
 */
class FullScaleActivity : ComponentActivity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        web = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(android.graphics.Color.parseColor("#050608"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                    Log.d("AvoFS", "${m.messageLevel()} ${m.sourceId()}:${m.lineNumber()} ${m.message()}"); return true
                }
            }
            addJavascriptInterface(object { @JavascriptInterface fun exit() { runOnUiThread { finish() } } }, "AvoHost")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    val theme = Prefs.theme.value
                    view.evaluateJavascript("""
                        (function(){
                          try{ var h=document.getElementById('home'); if(h) h.setAttribute('data-theme','$theme'); }catch(e){}
                          var ex=window.exitFS;
                          if(ex){ window.exitFS=function(){ ex(); setTimeout(function(){ AvoHost.exit(); }, 2150); };
                            var b=document.getElementById('exitBtn'); if(b) b.onclick=window.exitFS; }
                          setTimeout(function(){ try{ enter(); }catch(e){ console.log('enter failed '+e); } }, 400);
                        })();
                    """.trimIndent(), null)
                }
                override fun onReceivedError(view: WebView, req: WebResourceRequest, err: WebResourceError) {
                    Log.d("AvoFS", "load error ${req.url} ${err.description}")
                }
            }
        }
        setContentView(web)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            private var leaving = false
            override fun handleOnBackPressed() {
                // a second back, or a page that never calls AvoHost.exit(), must not leave the user stuck here
                if (leaving) { finish(); return }
                leaving = true
                web.evaluateJavascript("try{exitFS()}catch(e){AvoHost.exit()}", null)
                web.postDelayed({ if (!isFinishing) finish() }, 3500)
            }
        })
        web.loadUrl("file:///android_asset/fs/index.html")
    }

    override fun onDestroy() { web.destroy(); super.onDestroy() }
}
