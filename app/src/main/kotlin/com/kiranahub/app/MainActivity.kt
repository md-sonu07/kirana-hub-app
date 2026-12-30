package com.kiranahub.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import java.util.concurrent.atomic.AtomicBoolean
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

class MainActivity : ComponentActivity() {
  private val brandGreen = Color(0xFF027E2E)
  private val brandYellow = Color(0xFFFDD42B)
  private val softBg = Color(0xFFF6F8FA)

  private val appUrl: String = BuildConfig.APP_URL
  private val appHost: String? = appUrl.toUri().host?.lowercase()

  private var webViewRef: WebView? = null
  private var swipeRefreshLayoutRef: SwipeRefreshLayout? = null
  private var connectivityManager: ConnectivityManager? = null
  private var networkCallback: ConnectivityManager.NetworkCallback? = null
  private var filePathCallback: ValueCallback<Array<Uri>>? = null
  private var pendingCameraRequest: PermissionRequest? = null
  private var pendingGeoOrigin: String? = null
  private var pendingGeoCallback: GeolocationPermissions.Callback? = null

  private var loadProgress by mutableIntStateOf(0)
  private var isOfflineOrError by mutableStateOf(false)
  private var errorDetail by mutableStateOf("")

  private val mainHandler = Handler(Looper.getMainLooper())
  private val isReloading = AtomicBoolean(false)
  @Volatile private var pullToRefreshBlocked = false

  private val pendingNetworkReload = Runnable {
    if (isOfflineOrError && isNetworkAvailable()) {
      reloadApp()
    }
  }
  private val spinnerSafetyStop = Runnable {
    isReloading.set(false)
    swipeRefreshLayoutRef?.isRefreshing = false
  }

  private inner class PullGuardBridge {
    @JavascriptInterface
    fun setBlocked(blocked: Boolean) {
      pullToRefreshBlocked = blocked
    }
  }

  private val fileChooserLauncher =
    registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      val callback = filePathCallback
      filePathCallback = null
      if (callback == null) return@registerForActivityResult
      if (result.resultCode != RESULT_OK || result.data == null) {
        callback.onReceiveValue(null)
        return@registerForActivityResult
      }
      val data = result.data!!
      val uris: Array<Uri>? = when {
        data.clipData != null -> {
          val clip = data.clipData!!
          Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
        }
        data.data != null -> arrayOf(data.data!!)
        else -> null
      }
      callback.onReceiveValue(uris)
    }

  private val cameraPermissionLauncher =
    registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      val req = pendingCameraRequest
      pendingCameraRequest = null
      if (req != null) {
        if (granted) {
          req.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
        } else {
          req.deny()
        }
      }
    }

  private val locationPermissionLauncher =
    registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
      val granted =
        result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
          result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
      val origin = pendingGeoOrigin
      val callback = pendingGeoCallback
      pendingGeoOrigin = null
      pendingGeoCallback = null
      if (origin != null && callback != null) {
        callback.invoke(origin, granted, false)
      }
    }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    if (BuildConfig.DEBUG) {
      WebView.setWebContentsDebuggingEnabled(true)
    }

    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.light(AndroidColor.WHITE, AndroidColor.WHITE),
      navigationBarStyle = SystemBarStyle.light(AndroidColor.WHITE, AndroidColor.WHITE),
    )

    isOfflineOrError = !isNetworkAvailable()
    if (isOfflineOrError) {
      errorDetail = "Please check your Wi-Fi or mobile data. This screen reconnects automatically once you are back online."
    }
    registerNetworkCallback()

    onBackPressedDispatcher.addCallback(
      this,
      object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          val wv = webViewRef
          if (wv != null && wv.canGoBack()) {
            wv.goBack()
          } else {
            finish()
          }
        }
      },
    )

    setContent {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.White)
          .windowInsetsPadding(WindowInsets.safeDrawing),
      ) {
        AndroidView(
          modifier = Modifier.fillMaxSize(),
          factory = { ctx -> createConfiguredContainer(ctx) },
        )

        if (loadProgress in 1..99 && !isOfflineOrError) {
          LinearProgressIndicator(
            progress = { loadProgress / 100f },
            modifier = Modifier
              .fillMaxWidth()
              .height(3.dp)
              .align(Alignment.TopCenter),
            color = brandGreen,
            trackColor = Color(0xFFE4E7EC),
          )
        }

        if (isOfflineOrError) {
          OfflineScreen(
            detail = errorDetail,
            brandGreen = brandGreen,
            brandYellow = brandYellow,
            softBg = softBg,
            onRetry = {
              if (!isNetworkAvailable()) {
                errorDetail = "Still offline. Please check your Wi-Fi or mobile data and try again."
                return@OfflineScreen
              }
              reloadApp()
            },
            onOpenSettings = {
              try {
                startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
              } catch (_: ActivityNotFoundException) {
                try {
                  startActivity(Intent(Settings.ACTION_SETTINGS))
                } catch (_: ActivityNotFoundException) {
                  // ignore
                }
              }
            },
          )
        }
      }
    }
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun createConfiguredWebView(context: Context): WebView {
    val webView = WebView(context).apply {
      layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      )
      setBackgroundColor(AndroidColor.WHITE)

      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = true
        allowContentAccess = true
        mediaPlaybackRequiresUserGesture = false
        setGeolocationEnabled(true)
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        cacheMode = WebSettings.LOAD_DEFAULT
        offscreenPreRaster = true
        useWideViewPort = true
        loadWithOverviewMode = true
        setSupportZoom(false)
        builtInZoomControls = false
        displayZoomControls = false
        userAgentString = "$userAgentString KiranaHubAndroid/1.0"
      }

      addJavascriptInterface(PullGuardBridge(), "KiranaPullGuard")

      val targetWebView = this
      CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(targetWebView, true)
      }

      webViewClient = object : WebViewClient() {
        override fun onPageStarted(
          view: WebView?,
          url: String?,
          favicon: android.graphics.Bitmap?,
        ) {
          super.onPageStarted(view, url, favicon)
          if (isNetworkAvailable()) {
            isOfflineOrError = false
          }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
          super.onPageFinished(view, url)
          finishRefreshing()
          injectPullToRefreshGuard(view)
        }

        override fun shouldOverrideUrlLoading(
          view: WebView?,
          request: WebResourceRequest?,
        ): Boolean {
          val uri = request?.url ?: return false
          return handleNavigation(uri)
        }

        override fun onReceivedError(
          view: WebView?,
          request: WebResourceRequest?,
          error: WebResourceError?,
        ) {
          if (request?.isForMainFrame == true) {
            isOfflineOrError = true
            errorDetail = mapFriendlyNetworkError(error?.description?.toString())
            finishRefreshing()
          }
        }
      }

      webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
          loadProgress = newProgress
          if (newProgress >= 100) {
            finishRefreshing()
          }
        }

        override fun onPermissionRequest(request: PermissionRequest?) {
          if (request == null) return
          val wantsCamera = request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
          if (!wantsCamera) {
            request.deny()
            return
          }
          val granted = ContextCompat.checkSelfPermission(
            this@MainActivity,
            Manifest.permission.CAMERA,
          ) == PackageManager.PERMISSION_GRANTED
          if (granted) {
            request.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
          } else {
            pendingCameraRequest?.deny()
            pendingCameraRequest = request
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
          }
        }

        override fun onGeolocationPermissionsShowPrompt(
          origin: String?,
          callback: GeolocationPermissions.Callback?,
        ) {
          if (origin == null || callback == null) return
          val fineGranted = ContextCompat.checkSelfPermission(
            this@MainActivity,
            Manifest.permission.ACCESS_FINE_LOCATION,
          ) == PackageManager.PERMISSION_GRANTED
          val coarseGranted = ContextCompat.checkSelfPermission(
            this@MainActivity,
            Manifest.permission.ACCESS_COARSE_LOCATION,
          ) == PackageManager.PERMISSION_GRANTED
          if (fineGranted || coarseGranted) {
            callback.invoke(origin, true, false)
          } else {
            pendingGeoCallback?.invoke(pendingGeoOrigin, false, false)
            pendingGeoOrigin = origin
            pendingGeoCallback = callback
            locationPermissionLauncher.launch(
              arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
              ),
            )
          }
        }

        override fun onShowFileChooser(
          webView: WebView?,
          filePathCallback: ValueCallback<Array<Uri>>?,
          fileChooserParams: FileChooserParams?,
        ): Boolean {
          this@MainActivity.filePathCallback?.onReceiveValue(null)
          this@MainActivity.filePathCallback = filePathCallback
          val intent = try {
            fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
              addCategory(Intent.CATEGORY_OPENABLE)
              type = "*/*"
            }
          } catch (_: Exception) {
            Intent(Intent.ACTION_GET_CONTENT).apply {
              addCategory(Intent.CATEGORY_OPENABLE)
              type = "*/*"
            }
          }
          return try {
            fileChooserLauncher.launch(intent)
            true
          } catch (_: ActivityNotFoundException) {
            this@MainActivity.filePathCallback?.onReceiveValue(null)
            this@MainActivity.filePathCallback = null
            false
          }
        }
      }
    }

    webViewRef = webView
    if (!isOfflineOrError) {
      webView.loadUrl(appUrl)
    }
    return webView
  }

  private fun createConfiguredContainer(context: Context): SwipeRefreshLayout {
    val webView = createConfiguredWebView(context)
    val swipeRefreshLayout = SwipeRefreshLayout(context).apply {
      layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      )
      setColorSchemeColors(brandGreen.toArgb())
      addView(webView)

      setOnChildScrollUpCallback { _, _ ->
        pullToRefreshBlocked || webView.canScrollVertically(-1)
      }

      setOnRefreshListener {
        if (!isNetworkAvailable()) {
          isOfflineOrError = true
          errorDetail = "No active internet connection. Please turn on Wi-Fi or mobile data."
          finishRefreshing()
        } else {
          reloadApp(userInitiated = true)
        }
      }
    }
    swipeRefreshLayoutRef = swipeRefreshLayout
    return swipeRefreshLayout
  }

  private fun injectPullToRefreshGuard(view: WebView?) {
    if (view == null) return
    val js = """
      (function() {
        if (window.__khPullGuardInstalled) return;
        window.__khPullGuardInstalled = true;
        function isBlocked(target) {
          try {
            if (location.pathname.indexOf('/admin/pos') === 0) return true;
            if (document.body && getComputedStyle(document.body).overflow === 'hidden') return true;
            if (document.querySelector('[role="dialog"], [aria-modal="true"]')) return true;
            var el = target && target.nodeType === 1 ? target : (target ? target.parentElement : null);
            while (el && el !== document.body && el !== document.documentElement) {
              var st = getComputedStyle(el);
              var oy = st.overflowY;
              if ((oy === 'auto' || oy === 'scroll') && el.scrollHeight > el.clientHeight + 2 && el.scrollTop > 0) {
                return true;
              }
              if (el.scrollWidth > el.clientWidth + 2 && (st.overflowX === 'auto' || st.overflowX === 'scroll')) {
                return true;
              }
              el = el.parentElement;
            }
            return window.scrollY > 0;
          } catch (e) {
            return false;
          }
        }
        function notify(blocked) {
          if (window.KiranaPullGuard && window.KiranaPullGuard.setBlocked) {
            window.KiranaPullGuard.setBlocked(!!blocked);
          }
        }
        document.addEventListener('touchstart', function(e) {
          notify(isBlocked(e.target));
        }, { passive: true, capture: true });
        document.addEventListener('touchend', function() {
          notify(false);
        }, { passive: true, capture: true });
        document.addEventListener('touchcancel', function() {
          notify(false);
        }, { passive: true, capture: true });
      })();
    """.trimIndent()
    view.evaluateJavascript(js, null)
  }

  private fun finishRefreshing() {
    mainHandler.removeCallbacks(spinnerSafetyStop)
    isReloading.set(false)
    swipeRefreshLayoutRef?.isRefreshing = false
  }

  private fun handleNavigation(uri: Uri): Boolean {
    val scheme = uri.scheme?.lowercase() ?: return false
    val host = uri.host?.lowercase() ?: ""

    if (scheme == "intent") {
      return try {
        val intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
        if (intent.resolveActivity(packageManager) != null) {
          startActivity(intent)
        } else {
          val fallbackUrl = intent.getStringExtra("browser_fallback_url")
          if (!fallbackUrl.isNullOrBlank()) {
            webViewRef?.loadUrl(fallbackUrl)
          }
        }
        true
      } catch (_: Exception) {
        true
      }
    }

    if (scheme == "http" || scheme == "https") {
      val isInternalHost = appHost != null && (host == appHost || host.endsWith(".$appHost"))
      val isExternalKnown =
        host == "wa.me" ||
          host.endsWith(".whatsapp.com") ||
          host == "maps.google.com" ||
          host == "www.google.com" && (uri.path ?: "").startsWith("/maps")
      if (isInternalHost && !isExternalKnown) {
        return false
      }
    }

    return try {
      startActivity(Intent(Intent.ACTION_VIEW, uri))
      true
    } catch (_: ActivityNotFoundException) {
      val isWhatsApp =
        scheme == "whatsapp" || host == "wa.me" || host.endsWith(".whatsapp.com")
      if (isWhatsApp) {
        val fallbackUrl = if (scheme == "whatsapp") {
          "https://api.whatsapp.com/send"
        } else {
          uri.toString()
        }
        try {
          startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, fallbackUrl.toUri()), "Open with"))
        } catch (_: ActivityNotFoundException) {
          Toast.makeText(this, "WhatsApp is not installed on this device.", Toast.LENGTH_SHORT).show()
        }
      } else {
        Toast.makeText(this, "No app found to open this link.", Toast.LENGTH_SHORT).show()
      }
      true
    }
  }

  private fun mapFriendlyNetworkError(raw: String?): String {
    val msg = raw?.uppercase().orEmpty()
    return when {
      msg.contains("INTERNET_DISCONNECTED") || msg.contains("NETWORK_CHANGED") ->
        "No active internet connection. Please turn on Wi-Fi or mobile data."
      msg.contains("NAME_NOT_RESOLVED") || msg.contains("ADDRESS_UNREACHABLE") ->
        "Unable to reach Kirana Hub right now. Please check your network signal."
      msg.contains("TIMED_OUT") || msg.contains("CONNECTION_REFUSED") ->
        "Connection timed out. Please try again in a moment."
      else -> "Please check your Wi-Fi or mobile data. This screen reconnects automatically once you are back online."
    }
  }

  private fun reloadApp(userInitiated: Boolean = false) {
    if (!isReloading.compareAndSet(false, true)) {
      return
    }
    isOfflineOrError = false
    errorDetail = ""
    mainHandler.removeCallbacks(spinnerSafetyStop)
    mainHandler.postDelayed(spinnerSafetyStop, 12_000L)

    val wv = webViewRef
    if (wv == null) {
      finishRefreshing()
      return
    }
    val currentUrl = wv.url
    if (currentUrl.isNullOrBlank() || currentUrl == "about:blank") {
      wv.loadUrl(appUrl)
      return
    }
    val isSameOrigin = appHost != null && currentUrl.toUri().host?.lowercase() == appHost
    if (userInitiated && isSameOrigin) {
      // Load via Service Worker / HTTP cache strategy instead of hard max-age=0 reload to avoid blank flashes
      wv.loadUrl(currentUrl)
    } else {
      wv.reload()
    }
  }

  private fun registerNetworkCallback() {
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
    connectivityManager = cm
    val cb = object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        mainHandler.removeCallbacks(pendingNetworkReload)
        mainHandler.postDelayed(pendingNetworkReload, 600L)
      }

      override fun onLost(network: Network) {
        mainHandler.removeCallbacks(pendingNetworkReload)
      }
    }
    networkCallback = cb
    try {
      val req = NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .build()
      cm.registerNetworkCallback(req, cb)
    } catch (_: Exception) {
      networkCallback = null
    }
  }

  private fun isNetworkAvailable(): Boolean {
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
  }

  override fun onDestroy() {
    mainHandler.removeCallbacks(pendingNetworkReload)
    mainHandler.removeCallbacks(spinnerSafetyStop)
    swipeRefreshLayoutRef = null
    networkCallback?.let { cb ->
      try {
        connectivityManager?.unregisterNetworkCallback(cb)
      } catch (_: Exception) {
        // ignore already unregistered
      }
    }
    networkCallback = null
    connectivityManager = null
    filePathCallback?.onReceiveValue(null)
    filePathCallback = null
    pendingCameraRequest?.deny()
    pendingCameraRequest = null
    webViewRef?.apply {
      stopLoading()
      destroy()
    }
    webViewRef = null
    super.onDestroy()
  }
}

@Composable
private fun OfflineScreen(
  detail: String,
  brandGreen: Color,
  brandYellow: Color,
  softBg: Color,
  onRetry: () -> Unit,
  onOpenSettings: () -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(softBg),
  ) {
    // Top Brand Header
    Surface(
      modifier = Modifier.fillMaxWidth(),
      color = Color.White,
      border = BorderStroke(1.dp, Color(0xFFE4E7EC)),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .height(56.dp)
          .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Canvas(modifier = Modifier.size(32.dp)) {
            val s = size.minDimension / 64f
            drawRoundRect(
              color = brandGreen,
              size = Size(64f * s, 64f * s),
              cornerRadius = CornerRadius(16f * s, 16f * s),
            )
            drawRoundRect(
              color = Color.White,
              topLeft = Offset(17.2f * s, 15.8f * s),
              size = Size(8.3f * s, 33.1f * s),
              cornerRadius = CornerRadius(4.15f * s, 4.15f * s),
            )
            drawLine(
              color = Color.White,
              start = Offset(25.5f * s, 33.0f * s),
              end = Offset(45.0f * s, 16.0f * s),
              strokeWidth = 8.0f * s,
              cap = StrokeCap.Butt,
            )
            drawLine(
              color = Color.White,
              start = Offset(25.4f * s, 32.0f * s),
              end = Offset(42.5f * s, 46.2f * s),
              strokeWidth = 8.0f * s,
              cap = StrokeCap.Round,
            )
            drawCircle(
              color = brandGreen,
              radius = 5.85f * s,
              center = Offset(46.4f * s, 17.4f * s),
            )
            drawCircle(
              color = brandYellow,
              radius = 5.0f * s,
              center = Offset(46.4f * s, 17.4f * s),
            )
          }
          Row(verticalAlignment = Alignment.Bottom) {
            Text(
              text = "kirana",
              color = Color(0xFF18181B),
              fontSize = 18.sp,
              fontWeight = FontWeight.Black,
            )
            Text(
              text = "hub",
              color = brandGreen,
              fontSize = 18.sp,
              fontWeight = FontWeight.Black,
            )
            Spacer(modifier = Modifier.width(2.dp))
            Box(
              modifier = Modifier
                .padding(bottom = 4.dp)
                .size(6.dp)
                .background(brandYellow, CircleShape),
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(999.dp),
          color = Color(0xFFFEF2F2),
          border = BorderStroke(1.dp, Color(0xFFFECACA)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Box(
              modifier = Modifier
                .size(6.dp)
                .background(Color(0xFFDC2626), CircleShape),
            )
            Text(
              text = "Offline",
              color = Color(0xFFB91C1C),
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    }

    // Centered Card
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(20.dp),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 420.dp),
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Color(0xFFE4E7EC)),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Box(modifier = Modifier.size(78.dp)) {
            Surface(
              modifier = Modifier.fillMaxSize(),
              shape = RoundedCornerShape(18.dp),
              color = Color(0xFFF8FAFC),
              border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.size(34.dp)) {
                  val s = size.minDimension / 24f
                  val stroke = Stroke(width = 2.0f * s, cap = StrokeCap.Round)
                  val arcOuter = Path().apply {
                    moveTo(2f * s, 9f * s)
                    quadraticTo(12f * s, 2f * s, 22f * s, 9f * s)
                  }
                  val arcMid = Path().apply {
                    moveTo(5.5f * s, 13f * s)
                    quadraticTo(12f * s, 8.2f * s, 18.5f * s, 13f * s)
                  }
                  val arcInner = Path().apply {
                    moveTo(9f * s, 16.5f * s)
                    quadraticTo(12f * s, 14f * s, 15f * s, 16.5f * s)
                  }
                  drawPath(arcOuter, color = brandGreen, style = stroke)
                  drawPath(arcMid, color = brandGreen, style = stroke)
                  drawPath(arcInner, color = brandGreen, style = stroke)
                  drawCircle(color = brandGreen, radius = 1.4f * s, center = Offset(12f * s, 19.6f * s))
                  drawLine(
                    color = Color.White,
                    start = Offset(2.5f * s, 2.5f * s),
                    end = Offset(21.5f * s, 21.5f * s),
                    strokeWidth = 4.2f * s,
                    cap = StrokeCap.Round,
                  )
                  drawLine(
                    color = brandGreen,
                    start = Offset(3f * s, 3f * s),
                    end = Offset(21f * s, 21f * s),
                    strokeWidth = 2.0f * s,
                    cap = StrokeCap.Round,
                  )
                }
              }
            }
            Box(
              modifier = Modifier
                .align(Alignment.TopEnd)
                .size(20.dp)
                .background(Color.White, CircleShape)
                .padding(2.dp)
                .background(brandYellow, CircleShape),
              contentAlignment = Alignment.Center,
            ) {
              Box(
                modifier = Modifier
                  .size(6.dp)
                  .background(Color(0xFF18181B), CircleShape),
              )
            }
          }

          Spacer(modifier = Modifier.height(18.dp))
          Text(
            text = "No Internet Connection",
            color = Color(0xFF18181B),
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
          )
          Spacer(modifier = Modifier.height(3.dp))
          Text(
            text = "इंटरनेट कनेक्शन नहीं है",
            color = brandGreen,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = detail.ifBlank {
              "Please check your Wi-Fi or mobile data. This screen reconnects automatically once your network is back."
            },
            color = Color(0xFF64748B),
            fontSize = 13.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
          )

          Spacer(modifier = Modifier.height(18.dp))
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFFF8FAFC),
            border = BorderStroke(1.dp, Color(0xFFE4E7EC)),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              listOf(
                "Turn on Wi-Fi or Mobile Data",
                "Make sure Airplane Mode is turned off",
                "Tap Try Again once connected",
              ).forEach { tip ->
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Box(
                    modifier = Modifier
                      .size(7.dp)
                      .background(brandGreen, CircleShape),
                  )
                  Text(
                    text = tip,
                    color = Color(0xFF475569),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                  )
                }
              }
            }
          }

          Spacer(modifier = Modifier.height(20.dp))
          Button(
            onClick = onRetry,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = brandGreen,
              contentColor = Color.White,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp),
          ) {
            Text(
              text = "Try Again",
              fontSize = 15.sp,
              fontWeight = FontWeight.ExtraBold,
            )
          }
          Spacer(modifier = Modifier.height(10.dp))
          OutlinedButton(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, Color(0xFFE4E7EC)),
            colors = ButtonDefaults.outlinedButtonColors(
              containerColor = Color.White,
              contentColor = Color(0xFF18181B),
            ),
            modifier = Modifier
              .fillMaxWidth()
              .height(44.dp),
          ) {
            Text(
              text = "Open Network Settings",
              fontSize = 13.sp,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    }
  }
}
