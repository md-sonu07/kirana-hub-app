# Kirana Hub R8 / ProGuard rules
# Keep WebView JS bridge methods if added in the future
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Preserve WebViewClient / WebChromeClient callbacks cleanly
-keepclassmembers class * extends android.webkit.WebViewClient {
    public *;
}
-keepclassmembers class * extends android.webkit.WebChromeClient {
    public *;
}

# Preserve SwipeRefreshLayout widgets & callbacks under R8
-keep class androidx.swiperefreshlayout.widget.SwipeRefreshLayout { *; }
-keep interface androidx.swiperefreshlayout.widget.SwipeRefreshLayout$OnRefreshListener { *; }
-keep interface androidx.swiperefreshlayout.widget.SwipeRefreshLayout$OnChildScrollUpCallback { *; }

# Preserve line numbers for readable crash stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
