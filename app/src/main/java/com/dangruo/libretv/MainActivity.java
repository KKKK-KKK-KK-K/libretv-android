package com.dangruo.libretv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private static final String DEFAULT_URL = "http://nas.dangruo.com:18080";
    private static final String DEFAULT_PWD = "qq159632qq";
    private static final String UPDATE_JSON =
            "https://raw.githubusercontent.com/KKKK-KKK-KK-K/libretv-android/main/update.json";

    private static final String BUILTIN_SOURCES =
            "\u91d1\u9e70\u8d44\u6e90|https://jyzyapi.com/provide/vod\n"
            + "\u7ea2\u725b\u8d44\u6e90|https://www.hongniuzy2.com/api.php/provide/vod\n"
            + "\u8c6a\u534e\u8d44\u6e90|https://hhzyapi.com/api/provide/vod\n"
            + "\u901f\u64ad\u8d44\u6e90|https://subocj.com/api/provide/vod\n"
            + "\u65e0\u5c3d\u8d44\u6e90|https://api.wujinapi.com/api.php/provide/vod\n"
            + "\u9b54\u90fd\u8d44\u6e90|https://www.mdzyapi.com/api/provide/vod\n"
            + "\u897f\u74dc\u8d44\u6e90|https://caiji.xgzyapi.com/api/provide/vod\n"
            + "360\u8d44\u6e90|https://360zyzz.com/api/provide/vod\n"
            + "\u5149\u901f\u8d44\u6e90|https://api.guangsuapi.com/api/provide/vod\n"
            + "\u732b\u773c\u8d44\u6e90|https://api.maoyanapi.top/api/provide/vod";

    private WebView web;
    private FrameLayout root;
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;
    private SharedPreferences prefs;
    private String serverUrl;
    private String password;
    private long lastBackTime = 0L;
    private boolean isTv;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        isTv = BuildConfig.IS_TV;
        prefs = getSharedPreferences("libretv", MODE_PRIVATE);
        serverUrl = prefs.getString("url", DEFAULT_URL);
        password = prefs.getString("pwd", DEFAULT_PWD);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (isTv) {
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            goImmersive();
        }

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);

        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(s.getUserAgentString() + " LibreTVApp/1.1");
        if (isTv) {
            s.setUserAgentString(s.getUserAgentString() + " AndroidTV");
        }

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.addJavascriptInterface(new Bridge(), "LTV");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    return false;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception ignored) {
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
                if (url != null && !url.startsWith("about:")) {
                    seedDefaults();
                    patchSettingsUi();
                    if (isTv) {
                        injectTvFocusStyle();
                    }
                }
                web.requestFocus();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customCallback = callback;
                root.addView(view, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                web.setVisibility(View.GONE);
                if (isTv) {
                    goImmersive();
                }
            }

            @Override
            public void onHideCustomView() {
                hideCustom();
            }
        });

        loginAndLoad(true);
        checkUpdateIfDue();
    }

    private void loginAndLoad(boolean showFailTip) {
        final String base = normalize(serverUrl);
        final String pwd = password == null ? "" : password.trim();
        new Thread(() -> {
            boolean ok = false;
            if (!pwd.isEmpty()) {
                ok = nativeLogin(base, pwd);
            }
            final boolean loginOk = ok;
            runOnUiThread(() -> {
                web.loadUrl(base + "/");
                if (!loginOk && showFailTip) {
                    Toast.makeText(this, "\u81ea\u52a8\u767b\u5f55\u5931\u8d25\uff0c\u8bf7\u5728\u8bbe\u7f6e\u4e2d\u6838\u5bf9\u670d\u52a1\u5668\u5730\u5740\u4e0e\u5bc6\u7801", Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private String normalize(String u) {
        String r = u == null ? DEFAULT_URL : u.trim();
        if (r.isEmpty()) {
            r = DEFAULT_URL;
        }
        if (!r.startsWith("http")) {
            r = "http://" + r;
        }
        while (r.endsWith("/")) {
            r = r.substring(0, r.length() - 1);
        }
        return r;
    }

    private boolean nativeLogin(String base, String pwd) {
        HttpURLConnection conn = null;
        try {
            URL u = new URL(base + "/api/auth");
            conn = (HttpURLConnection) u.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(12000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Accept", "application/json");
            String body = "{\"password\":" + JSONObject.quote(pwd) + "}";
            OutputStream os = conn.getOutputStream();
            os.write(body.getBytes("UTF-8"));
            os.flush();
            os.close();
            if (conn.getResponseCode() != 200) {
                return false;
            }
            StringBuilder sb = new StringBuilder();
            InputStream in = conn.getInputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = in.read(buf)) > 0) {
                sb.append(new String(buf, 0, n, "UTF-8"));
            }
            in.close();
            if (!sb.toString().contains("\"success\":true")) {
                return false;
            }
            Map<String, List<String>> headers = conn.getHeaderFields();
            StringBuilder cookie = new StringBuilder();
            for (Map.Entry<String, List<String>> e : headers.entrySet()) {
                if (e.getKey() == null || !e.getKey().equalsIgnoreCase("Set-Cookie")) {
                    continue;
                }
                for (String v : e.getValue()) {
                    String pair = v.split(";")[0];
                    if (pair.contains("=")) {
                        if (cookie.length() > 0) {
                            cookie.append("; ");
                        }
                        cookie.append(pair);
                    }
                }
            }
            if (cookie.length() == 0) {
                return false;
            }
            CookieManager.getInstance().setCookie(base, cookie.toString());
            CookieManager.getInstance().flush();
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private void seedDefaults() {
        if (prefs.getBoolean("seeded_v11", false)) {
            return;
        }
        String js = "(function(){try{"
                + "var raw=" + JSONObject.quote(BUILTIN_SOURCES) + ";"
                + "var lines=raw.split('\\n');var apis=[];var keys=[];"
                + "for(var i=0;i<lines.length;i++){var l=lines[i].trim();if(!l)continue;"
                + "var p=l.split('|');var name=p[0];var url=p[1];var key='man_'+i;"
                + "var detail=url.split('/').slice(0,3).join('/');"
                + "apis.push({name:name,url:url,detail:detail,isAdult:false,key:key});keys.push(key);}"
                + "var cur=null;try{cur=JSON.parse(localStorage.getItem('libretv-settings'));}catch(e){}"
                + "if(!cur||!cur.state){"
                + "localStorage.setItem('libretv-settings',JSON.stringify({state:{customAPIs:apis,selectedKeys:keys,"
                + "subscriptions:[],liveSubscriptions:[],liveSelectedUrls:[],sourceHealth:{},qualityMap:{},"
                + "recommendSource:'douban',recommendSourceTouched:true},version:9}));"
                + "}else{"
                + "if(!cur.state.customAPIs||!cur.state.customAPIs.length){cur.state.customAPIs=apis;}"
                + "if(!cur.state.selectedKeys||!cur.state.selectedKeys.length){cur.state.selectedKeys=keys;}"
                + "if(!cur.state.recommendSource){cur.state.recommendSource='douban';cur.state.recommendSourceTouched=true;}"
                + "localStorage.setItem('libretv-settings',JSON.stringify(cur));}"
                + "}catch(e){}})();";
        web.evaluateJavascript(js, null);
        prefs.edit().putBoolean("seeded_v11", true).apply();
    }

    private void patchSettingsUi() {
        String host = normalize(serverUrl);
        String js = "(function(){try{"
                + "var HOST=" + JSONObject.quote(host) + ",VER=" + JSONObject.quote(BuildConfig.APP_VERSION_NAME) + ";"
                + "if(window.__ltvPatch)return;window.__ltvPatch=1;"
                + "var st=document.createElement('style');st.id='ltv-css';"
                + "st.innerHTML='[data-ltv-hide]{display:none !important;}';document.head.appendChild(st);"
                + "var timer=null;"
                + "function hideAdult(){document.querySelectorAll('[role=switch]').forEach(function(sw){"
                + "var row=sw.parentElement,i=0;"
                + "while(row&&i<4){var t=row.textContent||'';"
                + "if(t.indexOf('\u6210\u4eba\u5185\u5bb9\u8fc7\u6ee4')>=0&&t.length<90){row.setAttribute('data-ltv-hide','1');return;}"
                + "row=row.parentElement;i++;}});}"
                + "function patch(){hideAdult();"
                + "var dlg=document.querySelector('[role=dialog][aria-label=\"\u8bbe\u7f6e\"]');if(!dlg)return;"
                + "if(dlg.querySelector('[data-ltv-bar]'))return;"
                + "var bar=document.createElement('div');bar.setAttribute('data-ltv-bar','1');"
                + "bar.style.cssText='padding:8px 16px;border-bottom:1px solid rgba(148,163,184,.25);display:flex;gap:8px;align-items:center;flex-wrap:wrap;font-size:12px;background:rgba(34,211,238,.06)';"
                + "bar.innerHTML='<span style=\"color:#7dd3fc\">\u5ba2\u6237\u7aef</span><button data-ltv-act=\"url\" style=\"padding:6px 10px;border-radius:8px;background:#1e293b;color:#e2e8f0;border:1px solid #334155;font-size:12px\">\u670d\u52a1\u5668\u5730\u5740</button><button data-ltv-act=\"update\" style=\"padding:6px 10px;border-radius:8px;background:#0e7490;color:#fff;border:0;font-size:12px\">\u68c0\u67e5\u66f4\u65b0</button><span style=\"color:#64748b;margin-left:auto\">v'+VER+'</span>';"
                + "var h=dlg.querySelector('h2');"
                + "if(h&&h.parentElement&&h.parentElement.parentElement){h.parentElement.parentElement.insertBefore(bar,h.parentElement.nextSibling);}"
                + "else{dlg.insertBefore(bar,dlg.firstChild);}"
                + "bar.addEventListener('click',function(e){var a=e.target.getAttribute&&e.target.getAttribute('data-ltv-act');"
                + "if(!a)return;try{if(a==='url'){LTV.openSettings();}else{LTV.checkUpdate();}}catch(err){}});}"
                + "var obs=new MutationObserver(function(){if(timer)return;timer=setTimeout(function(){timer=null;patch();},120);});"
                + "obs.observe(document.body,{childList:true,subtree:true});patch();"
                + "}catch(e){}})();";
        web.evaluateJavascript(js, null);
    }

    private void injectTvFocusStyle() {
        String css = "(function(){var id='libretv-tv-focus';if(document.getElementById(id))return;"
                + "var st=document.createElement('style');st.id=id;"
                + "st.innerHTML='*:focus{outline:3px solid #22d3ee !important;outline-offset:2px !important;}"
                + "a:focus,button:focus{background-color:rgba(34,211,238,.15) !important;}';"
                + "document.head.appendChild(st);})();";
        web.evaluateJavascript(css, null);
    }

    public class Bridge {
        @JavascriptInterface
        public void openSettings() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    showSettings();
                }
            });
        }

        @JavascriptInterface
        public void checkUpdate() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    MainActivity.this.checkUpdate(true);
                }
            });
        }
    }

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) dp(20);
        box.setPadding(pad, pad, pad, pad);

        TextView t1 = new TextView(this);
        t1.setText("\u670d\u52a1\u5668\u5730\u5740");
        box.addView(t1);

        final EditText urlInput = new EditText(this);
        urlInput.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setSingleLine(true);
        urlInput.setText(serverUrl);
        box.addView(urlInput);

        TextView t2 = new TextView(this);
        t2.setText("\u8bbf\u95ee\u5bc6\u7801\uff08\u81ea\u52a8\u767b\u5f55\u7528\uff09");
        t2.setPadding(0, (int) dp(12), 0, 0);
        box.addView(t2);

        final EditText pwdInput = new EditText(this);
        pwdInput.setInputType(InputType.TYPE_CLASS_TEXT);
        pwdInput.setSingleLine(true);
        pwdInput.setText(password);
        box.addView(pwdInput);

        TextView tip = new TextView(this);
        tip.setText("\u5f53\u524d\u7248\u672c " + BuildConfig.APP_VERSION_NAME);
        tip.setPadding(0, (int) dp(10), 0, 0);
        box.addView(tip);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);

        new AlertDialog.Builder(this)
                .setTitle("LibreTV \u5ba2\u6237\u7aef\u8bbe\u7f6e")
                .setView(sv)
                .setPositiveButton("\u4fdd\u5b58", (d, w) -> {
                    serverUrl = normalize(urlInput.getText().toString());
                    password = pwdInput.getText().toString().trim();
                    prefs.edit().putString("url", serverUrl).putString("pwd", password).apply();
                    loginAndLoad(false);
                })
                .setNeutralButton("\u68c0\u67e5\u66f4\u65b0", (d, w) -> checkUpdate(true))
                .setNegativeButton("\u53d6\u6d88", null)
                .show();
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private void hideCustom() {
        if (customView == null) {
            return;
        }
        root.removeView(customView);
        customView = null;
        web.setVisibility(View.VISIBLE);
        if (customCallback != null) {
            customCallback.onCustomViewHidden();
            customCallback = null;
        }
        if (isTv) {
            goImmersive();
        }
    }

    private void goImmersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (isTv && (keyCode == KeyEvent.KEYCODE_MENU
                || keyCode == KeyEvent.KEYCODE_SETTINGS
                || keyCode == KeyEvent.KEYCODE_INFO)) {
            showSettings();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onBackPressed() {
        if (customView != null) {
            hideCustom();
            return;
        }
        if (web.canGoBack()) {
            web.goBack();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBackTime < 2000) {
            finish();
            return;
        }
        lastBackTime = now;
        Toast.makeText(this, "\u518d\u6309\u4e00\u6b21\u9000\u51fa", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        web.onPause();
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.loadUrl("about:blank");
            web.destroy();
        }
        super.onDestroy();
    }

    private void checkUpdateIfDue() {
        String today = new SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(new Date());
        if (!today.equals(prefs.getString("update_day", ""))) {
            prefs.edit().putString("update_day", today).apply();
            checkUpdate(false);
        }
    }

    private void checkUpdate(boolean manual) {
        if (manual) {
            Toast.makeText(this, "\u6b63\u5728\u68c0\u67e5\u66f4\u65b0\u2026", Toast.LENGTH_SHORT).show();
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String body = httpGet(UPDATE_JSON);
                if (body == null) {
                    if (manual) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this,
                                "\u68c0\u67e5\u66f4\u65b0\u5931\u8d25\uff0c\u8bf7\u7a0d\u540e\u518d\u8bd5", Toast.LENGTH_SHORT).show());
                    }
                    return;
                }
                try {
                    JSONObject o = new JSONObject(body);
                    final int latest = o.optInt("versionCode", BuildConfig.APP_VERSION_CODE);
                    final String name = o.optString("versionName", "");
                    final String url = o.optString("url", "");
                    final String notes = o.optString("notes", "");
                    if (latest > BuildConfig.APP_VERSION_CODE) {
                        runOnUiThread(() -> new AlertDialog.Builder(MainActivity.this)
                                .setTitle("\u53d1\u73b0\u65b0\u7248\u672c " + name)
                                .setMessage(notes + "\n\n\u662f\u5426\u524d\u5f80\u4e0b\u8f7d\uff1f")
                                .setPositiveButton("\u53bb\u4e0b\u8f7d", (d, w) -> {
                                    try {
                                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                                    } catch (Exception ignored) {
                                    }
                                })
                                .setNegativeButton("\u7a0d\u540e", null)
                                .show());
                    } else if (manual) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this,
                                "\u5f53\u524d\u5df2\u662f\u6700\u65b0\u7248\u672c\uff08" + BuildConfig.APP_VERSION_NAME + "\uff09",
                                Toast.LENGTH_SHORT).show());
                    }
                } catch (Exception e) {
                    if (manual) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this,
                                "\u68c0\u67e5\u66f4\u65b0\u5931\u8d25\uff0c\u8bf7\u7a0d\u540e\u518d\u8bd5", Toast.LENGTH_SHORT).show());
                    }
                }
            }
        }).start();
    }

    private String httpGet(String target) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(target).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Cache-Control", "no-cache");
            if (conn.getResponseCode() != 200) {
                return null;
            }
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            in.close();
            return bos.toString("UTF-8");
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}
