package com.dangruo.libretv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final String DEFAULT_URL = "http://nas.dangruo.com:18080";
    private static final String DEFAULT_PWD = "qq159632qq";
    private static final String UPDATE_JSON =
            "https://raw.githubusercontent.com/KKKK-KKK-KK-K/libretv-android/main/update.json";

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

    @SuppressLint("SetJavaScriptEnabled")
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
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(web, lp);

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
        s.setUserAgentString(s.getUserAgentString() + " LibreTVApp/1.0");
        if (isTv) {
            s.setUserAgentString(s.getUserAgentString() + " AndroidTV");
        }

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= 21) {
            cm.setAcceptThirdPartyCookies(web, true);
        }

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
                    autoLogin();
                }
                if (isTv) {
                    injectTvFocusStyle();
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

        addSettingsButton();

        web.loadUrl(serverUrl);
        checkUpdateIfDue();
    }

    private void autoLogin() {
        if (password == null || password.isEmpty()) {
            return;
        }
        postLoginJs();
        ui.postDelayed(this::postLoginJs, 1500);
        ui.postDelayed(this::postLoginJs, 3500);
    }

    private void postLoginJs() {
        String js = "(function(){try{"
                + "var inp=document.querySelector('input[type=password]');"
                + "if(window.__ltvAuthTried)return;window.__ltvAuthTried=1;"
                + "fetch('/api/auth',{method:'POST',headers:{'Content-Type':'application/json'},"
                + "body:JSON.stringify({password:" + JSONObject.quote(password) + "})})"
                + ".then(function(r){return r.json();})"
                + ".then(function(d){if(d&&d.success&&inp){location.reload();}})"
                + ".catch(function(){});}catch(e){}})();";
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

    private void addSettingsButton() {
        int size = (int) dp(isTv ? 46 : 38);
        final Button gear = new Button(this);
        gear.setText("\u2699");
        gear.setTextSize(TypedValue.COMPLEX_UNIT_SP, isTv ? 22 : 18);
        gear.setTextColor(Color.WHITE);
        gear.setBackgroundColor(Color.parseColor("#66000000"));
        gear.setAlpha(0.55f);
        gear.setFocusable(true);
        gear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSettings();
            }
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
        lp.gravity = Gravity.END | Gravity.TOP;
        lp.topMargin = (int) dp(isTv ? 24 : 40);
        lp.rightMargin = (int) dp(isTv ? 24 : 12);
        root.addView(gear, lp);
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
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
        t2.setText("\u8bbf\u95ee\u5bc6\u7801\uff08\u4ec5\u7528\u4e8e\u81ea\u52a8\u767b\u5f55\uff0c\u53ef\u7559\u7a7a\uff09");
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

        new AlertDialog.Builder(this)
                .setTitle("LibreTV \u8bbe\u7f6e")
                .setView(box)
                .setPositiveButton("\u4fdd\u5b58", (d, w) -> {
                    String u = urlInput.getText().toString().trim();
                    if (u.isEmpty()) {
                        u = DEFAULT_URL;
                    }
                    if (!u.startsWith("http")) {
                        u = "http://" + u;
                    }
                    if (u.endsWith("/")) {
                        u = u.substring(0, u.length() - 1);
                    }
                    serverUrl = u;
                    password = pwdInput.getText().toString().trim();
                    prefs.edit().putString("url", serverUrl).putString("pwd", password).apply();
                    web.loadUrl(serverUrl);
                })
                .setNeutralButton("\u68c0\u67e5\u66f4\u65b0", (d, w) -> checkUpdate(true))
                .setNegativeButton("\u53d6\u6d88", null)
                .show();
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
        String last = prefs.getString("update_day", "");
        if (!today.equals(last)) {
            prefs.edit().putString("update_day", today).apply();
            checkUpdate(false);
        }
    }

    private void checkUpdate(boolean manual) {
        if (manual) {
            Toast.makeText(this, "\u6b63\u5728\u68c0\u67e5\u66f4\u65b0\u2026", Toast.LENGTH_SHORT).show();
        }
        new Thread(() -> {
            String body = httpGet(UPDATE_JSON);
            if (body == null) {
                if (manual) {
                    runOnUiThread(() -> Toast.makeText(this,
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
                    runOnUiThread(() -> new AlertDialog.Builder(this)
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
                    runOnUiThread(() -> Toast.makeText(this,
                            "\u5f53\u524d\u5df2\u662f\u6700\u65b0\u7248\u672c\uff08" + BuildConfig.APP_VERSION_NAME + "\uff09",
                            Toast.LENGTH_SHORT).show());
                }
            } catch (Exception e) {
                if (manual) {
                    runOnUiThread(() -> Toast.makeText(this,
                            "\u68c0\u67e5\u66f4\u65b0\u5931\u8d25\uff0c\u8bf7\u7a0d\u540e\u518d\u8bd5", Toast.LENGTH_SHORT).show());
                }
            }
        }).start();
    }

    private String httpGet(String target) {
        HttpURLConnection conn = null;
        try {
            URL u = new URL(target);
            conn = (HttpURLConnection) u.openConnection();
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
