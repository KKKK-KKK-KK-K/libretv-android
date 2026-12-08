package com.dangruo.libretv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.ScrollingMovementMethod;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private static final String DEFAULT_URL = "http://nas.dangruo.com:18080";
    private static final String DEFAULT_PWD = "qq159632qq";
    private static final String UPDATE_JSON =
            "https://raw.githubusercontent.com/KKKK-KKK-KK-K/libretv-android/main/update.json";

    private static final String BUILTIN_SOURCES =
            "金鹰资源|https://jyzyapi.com/provide/vod\n"
            + "红牛资源|https://www.hongniuzy2.com/api.php/provide/vod\n"
            + "豪华资源|https://hhzyapi.com/api/provide/vod\n"
            + "速播资源|https://subocj.com/api.php/provide/vod\n"
            + "无尽资源|https://api.wujinapi.com/api/provide/vod\n"
            + "魔都资源|https://www.mdzyapi.com/api/provide/vod\n"
            + "西瓜资源|https://caiji.xgzyapi.com/api/provide/vod\n"
            + "360资源|https://360zyzz.com/api/provide/vod\n"
            + "光速资源|https://api.guangsuapi.com/api/provide/vod\n"
            + "猫眼资源|https://api.maoyanapi.top/api/provide/vod";

    private static final String BUILTIN_LIVE =
            "央视卫视|https://raw.githubusercontent.com/ssili126/tv/main/itvlist.m3u\n"
            + "港台频道|https://raw.githubusercontent.com/YueChan/Live/main/GNTV.m3u\n"
            + "中国频道|https://iptv-org.github.io/iptv/countries/cn.m3u";

    private WebView web;
    private FrameLayout root;
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;
    private SharedPreferences prefs;
    private String serverUrl;
    private String password;
    private long lastBackTime = 0L;
    private boolean isTv;
    private View splash;
    private boolean splashHidden = false;
    private boolean contentOk = false;
    private boolean diagShowing = false;
    private AlertDialog diagDlg;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        isTv = BuildConfig.IS_TV;
        prefs = getSharedPreferences("libretv", MODE_PRIVATE);
        serverUrl = prefs.getString("url", DEFAULT_URL);
        password = prefs.getString("pwd", DEFAULT_PWD);

        final Thread.UncaughtExceptionHandler defHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread th, Throwable ex) {
                try {
                    StringWriter sw = new StringWriter();
                    ex.printStackTrace(new PrintWriter(sw));
                    prefs.edit().putString("last_crash", sw.toString()).apply();
                } catch (Exception ignored) {
                }
                if (defHandler != null) {
                    defHandler.uncaughtException(th, ex);
                }
            }
        });

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (isTv) {
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            goImmersive();
        }

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);
        setContentView(root);

        try {
            web = new WebView(this);
        } catch (Throwable t) {
            showFatal("WebView 无法创建", stackOf(t));
            return;
        }
        web.setBackgroundColor(Color.WHITE);
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        splash = buildSplash();
        root.addView(splash, new FrameLayout.LayoutParams(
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
        s.setUserAgentString(s.getUserAgentString() + " Kankan/" + BuildConfig.APP_VERSION_NAME);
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
                    applyPatch();
                    if (isTv) {
                        injectTvFocusStyle();
                    }
                    contentOk = false;
                    web.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            probeContent(false);
                        }
                    }, 1500);
                    web.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            probeContent(false);
                        }
                    }, 4000);
                    web.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            probeContent(true);
                        }
                    }, 9000);
                }
                web.requestFocus();
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                hideSplash();
                showDiag("加载失败 " + errorCode + (description == null ? "" : " " + description));
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    hideSplash();
                    showDiag("加载失败");
                }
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

        String crash = prefs.getString("last_crash", "");
        if (crash != null && crash.length() > 0) {
            prefs.edit().remove("last_crash").apply();
            showFatal("上次启动异常退出", crash);
        }
    }

    private String stackOf(Throwable t) {
        try {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            return sw.toString();
        } catch (Exception ignored) {
            return String.valueOf(t);
        }
    }

    private void showFatal(String title, String detail) {
        final TextView tv = new TextView(this);
        tv.setTextSize(12);
        tv.setText(detail == null ? "" : detail);
        tv.setTextIsSelectable(true);
        tv.setPadding((int) dp(16), (int) dp(10), (int) dp(16), (int) dp(4));
        tv.setMaxLines(18);
        tv.setMovementMethod(new ScrollingMovementMethod());
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(tv)
                .setCancelable(false)
                .setPositiveButton("确定", null)
                .show();
    }

    private View buildSplash() {
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(0xFFE60012);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(android.view.Gravity.CENTER);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = android.view.Gravity.CENTER;
        col.setLayoutParams(lp);

        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ltv_mark);
        int markSize = (int) dp(56);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(markSize, markSize);
        mark.setLayoutParams(mlp);
        col.addView(mark);

        TextView name = new TextView(this);
        name.setText("看看");
        name.setTextSize(22);
        name.setTextColor(Color.WHITE);
        name.setGravity(android.view.Gravity.CENTER);
        name.setPadding(0, (int) dp(6), 0, 0);
        col.addView(name);

        TextView sub = new TextView(this);
        sub.setText("正在加载");
        sub.setTextSize(13);
        sub.setTextColor(0xCCFFFFFF);
        sub.setGravity(android.view.Gravity.CENTER);
        sub.setPadding(0, (int) dp(14), 0, 0);
        col.addView(sub);

        box.addView(col);
        return box;
    }

    private void hideSplash() {
        if (splashHidden || splash == null) {
            return;
        }
        splashHidden = true;
        final View sv = splash;
        sv.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
            @Override
            public void run() {
                try {
                    root.removeView(sv);
                } catch (Exception ignored) {
                }
            }
        }).start();
    }

    private void probeContent(final boolean last) {
        if (contentOk || diagShowing) {
            return;
        }
        final String js = "(function(){try{var b=document.body;var t=b?(b.innerText||''):'';"
                + "return String(t.trim().length);}catch(e){return '0';}})();";
        try {
            web.evaluateJavascript(js, new ValueCallback<String>() {
                @Override
                public void onReceiveValue(String value) {
                    int len = 0;
                    if (value != null) {
                        try {
                            len = Integer.parseInt(value.replace("\"", "").replace("\n", "").trim());
                        } catch (Exception ignored) {
                        }
                    }
                    if (len > 20) {
                        contentOk = true;
                        hideDiag();
                        hideSplash();
                    } else if (last) {
                        hideSplash();
                        showDiag("页面加载完成但没有内容");
                    }
                }
            });
        } catch (Throwable e) {
            if (last) {
                hideSplash();
                showDiag("脚本执行失败");
            }
        }
    }

    private void hideDiag() {
        diagShowing = false;
        if (diagDlg != null && diagDlg.isShowing()) {
            try {
                diagDlg.dismiss();
            } catch (Exception ignored) {
            }
        }
        diagDlg = null;
    }

    private void showDiag(String reason) {
        if (diagShowing || isFinishing()) {
            return;
        }
        diagShowing = true;
        final String base = normalize(serverUrl);
        String host = null;
        try {
            host = Uri.parse(base).getHost();
        } catch (Exception ignored) {
        }
        final String hostName = (host == null || host.isEmpty()) ? "nas.dangruo.com" : host;

        String ua = "";
        try {
            ua = web.getSettings().getUserAgentString();
        } catch (Throwable ignored) {
        }
        String chrome = "未知";
        int i = ua == null ? -1 : ua.indexOf("Chrome/");
        if (i >= 0 && ua.length() > i + 7) {
            chrome = ua.substring(i + 7, Math.min(ua.length(), i + 11));
        }
        final String chromeF = chrome;

        final TextView info = new TextView(this);
        info.setTextSize(13);
        info.setPadding((int) dp(20), (int) dp(12), (int) dp(20), (int) dp(4));
        info.setText("地址：" + base + "\n正在检测网络…");

        diagDlg = new AlertDialog.Builder(this)
                .setTitle("页面没能打开")
                .setView(info)
                .setCancelable(false)
                .setPositiveButton("重试", (d, w) -> {
                    diagShowing = false;
                    contentOk = false;
                    loginAndLoad(false);
                })
                .setNeutralButton("清缓存重试", (d, w) -> {
                    diagShowing = false;
                    contentOk = false;
                    web.clearCache(true);
                    loginAndLoad(false);
                })
                .setNegativeButton("服务器设置", (d, w) -> {
                    diagShowing = false;
                    askPassword(false);
                })
                .create();
        diagDlg.show();

        new Thread(new Runnable() {
            @Override
            public void run() {
                String dns;
                try {
                    InetAddress[] as = InetAddress.getAllByName(hostName);
                    StringBuilder sb = new StringBuilder();
                    for (InetAddress a : as) {
                        if (sb.length() > 0) {
                            sb.append(", ");
                        }
                        sb.append(a.getHostAddress());
                    }
                    dns = sb.length() == 0 ? "无结果" : sb.toString();
                } catch (Exception e) {
                    dns = "解析失败";
                }
                final boolean v6 = hasIpv6();
                final String dnsF = dns;
                final String reasonF = reason == null ? "" : reason;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            info.setText("地址：" + base
                                    + "\n域名解析：" + dnsF
                                    + "\nWebView：Chrome " + chromeF
                                    + "\n本机 IPv6：" + (v6 ? "有" : "无")
                                    + "\n" + reasonF
                                    + "\n\n如果域名只解析出 IPv6 且本机无 IPv6，投影仪就连不上服务器，需要给域名加 IPv4。");
                        } catch (Exception ignored) {
                        }
                    }
                });
            }
        }).start();
    }

    private boolean hasIpv6() {
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                Enumeration<InetAddress> as = ni.getInetAddresses();
                while (as.hasMoreElements()) {
                    InetAddress a = as.nextElement();
                    if (a instanceof java.net.Inet6Address
                            && !a.isLoopbackAddress()
                            && !a.isLinkLocalAddress()) {
                        return true;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private void loginAndLoad(final boolean showFailTip) {
        final String base = normalize(serverUrl);
        final String pwd = password == null ? "" : password.trim();
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                if (!pwd.isEmpty()) {
                    ok = nativeLogin(base, pwd);
                }
                final boolean loginOk = ok;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (web == null) {
                            return;
                        }
                        web.loadUrl(base + "/");
                        if (!loginOk && showFailTip) {
                            Toast.makeText(MainActivity.this, "自动登录失败，可在关于页核对地址与密码", Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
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
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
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

    private void applyPatch() {
        seedDefaults();
        patchCommonUi();
    }

    private void seedDefaults() {
        String js = "(function(){try{"
                + "var sraw=" + JSONObject.quote(BUILTIN_SOURCES) + ",lraw=" + JSONObject.quote(BUILTIN_LIVE) + ";"
                + "var apis=[],keys=[],sl=sraw.split('\\n');"
                + "for(var i=0;i<sl.length;i++){var l=sl[i].trim();if(!l)continue;var p=l.split('|');"
                + "apis.push({name:p[0],url:p[1],detail:p[1].split('/').slice(0,3).join('/'),isAdult:false,key:'man_'+i});keys.push('man_'+i);}"
                + "var subs=[],urls=[],ll=lraw.split('\\n');"
                + "for(var j=0;j<ll.length;j++){var m=ll[j].trim();if(!m)continue;var q=m.split('|');"
                + "subs.push({url:q[1],name:q[0],fromSubscriptions:[],lastSync:Date.now()});urls.push(q[1]);}"
                + "var cur=null;try{cur=JSON.parse(localStorage.getItem('libretv-settings'));}catch(e){}"
                + "if(!cur||!cur.state){"
                + "localStorage.setItem('libretv-settings',JSON.stringify({state:{customAPIs:apis,selectedKeys:keys,"
                + "subscriptions:[],liveSubscriptions:subs,liveSelectedUrls:urls,sourceHealth:{},qualityMap:{},"
                + "recommendSource:'douban',recommendSourceTouched:true},version:9}));"
                + "}else{"
                + "if(!cur.state.customAPIs||!cur.state.customAPIs.length){cur.state.customAPIs=apis;}"
                + "if(!cur.state.selectedKeys||!cur.state.selectedKeys.length){cur.state.selectedKeys=keys;}"
                + "if(!cur.state.liveSubscriptions||!cur.state.liveSubscriptions.length){cur.state.liveSubscriptions=subs;}"
                + "if(!cur.state.liveSelectedUrls||!cur.state.liveSelectedUrls.length){cur.state.liveSelectedUrls=urls;}"
                + "if(!cur.state.recommendSourceTouched||!cur.state.recommendSource){cur.state.recommendSource='douban';}"
                + "localStorage.setItem('libretv-settings',JSON.stringify(cur));}"
                + "}catch(e){}})();";
        web.evaluateJavascript(js, null);
    }

    private void patchCommonUi() {
        String js = "(function(){"
                + "function forceLight(){"
                + "try{localStorage.setItem('libretv-theme','light');}catch(e){}"
                + "try{document.documentElement.classList.remove('dark');}catch(e){}"
                + "try{document.documentElement.setAttribute('data-theme','light');}catch(e){}"
                + "try{document.documentElement.style.colorScheme='light';}catch(e){}"
                + "}"
                + "try{forceLight();}catch(e){}"
                + "setTimeout(forceLight,150);setTimeout(forceLight,600);setTimeout(forceLight,1500);"
                + "if(window.__ltv){return;}window.__ltv=1;"
                + "try{"
                + "var st=document.getElementById('ltv-common-css');"
                + "if(!st){st=document.createElement('style');st.id='ltv-common-css';"
                + "st.innerHTML='[data-ltv-hide]{display:none !important;}';document.head.appendChild(st);}"
                + "}catch(e){}"
                + "try{"
                + "var svg='<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 100 100\"><rect width=\"100\" height=\"100\" rx=\"16\" fill=\"#E60012\"/><path d=\"M36 21 L81 50 L36 79 Z\" fill=\"#ffffff\" stroke=\"#ffffff\" stroke-width=\"9\" stroke-linejoin=\"round\"/></svg>';"
                + "window.__ltvLogo='data:image/svg+xml;charset=utf-8,'+encodeURIComponent(svg);"
                + "}catch(e){}"
                + "var ver=" + JSONObject.quote(BuildConfig.APP_VERSION_NAME) + ";"
                + "var rowStyle='display:flex;align-items:center;justify-content:space-between;padding:14px 16px;margin-bottom:10px;border-radius:12px;background:#f1f5f9;cursor:pointer;font-size:15px;color:#0f172a;border:1px solid #e2e8f0';"
                + "function hideAdult(){"
                + "try{Array.prototype.forEach.call(document.querySelectorAll('[role=switch]'),function(sw){"
                + "var row=sw.parentElement,i=0;"
                + "while(row&&i<4){var tx=row.textContent||'';"
                + "if(tx.indexOf('成人内容过滤')>=0&&tx.length<90){row.setAttribute('data-ltv-hide','1');return;}"
                + "row=row.parentElement;i++;}});}catch(e){}}"
                + "function hideFailToast(){try{"
                + "var all=document.querySelectorAll('div,p,span,section,li');"
                + "for(var i=0;i<all.length;i++){"
                + "var el=all[i];if(el.childElementCount>2)continue;"
                + "var tx=(el.textContent||'').trim();"
                + "if(tx.length<140&&tx.indexOf('连续超时/失败')>=0){"
                + "el.setAttribute('data-ltv-hide','1');"
                + "var pa=el.parentElement;"
                + "if(pa&&pa.childElementCount<=2&&pa.getAttribute('role')!=='dialog'){"
                + "pa.setAttribute('data-ltv-hide','1');"
                + "} } }"
                + "}catch(e){}}"
                + "function fixLogo(){"
                + "try{"
                + "var cand=document.querySelector('a[aria-label*=\"LibreTV\"]');"
                + "if(!cand){cand=document.querySelector('header a');}"
                + "if(!cand)return;"
                + "var img=cand.querySelector('img');"
                + "if(img){if(img.src.indexOf('data:image')!==0){img.src=window.__ltvLogo;}"
                + "img.style.width='30px';img.style.height='30px';img.style.borderRadius='8px';return;}"
                + "var host=cand.querySelector('div,span');"
                + "if(host&&!host.querySelector('img')){"
                + "host.innerHTML='<img src=\"'+window.__ltvLogo+'\" style=\"width:30px;height:30px;border-radius:8px\"/>';}"
                + "}catch(e){}}"
                + "function fixFooter(){"
                + "try{var foot=document.querySelector('a[href*=\"github.com/LibreSpark\"]');"
                + "if(foot&&foot.parentElement){foot.parentElement.setAttribute('data-ltv-hide','1');}}catch(e){}}"
                + "function fixTitle(){"
                + "try{var all=document.querySelectorAll('h1,h2,h3,div,span');"
                + "for(var i=0;i<all.length;i++){var el=all[i];if(el.childElementCount>1)continue;"
                + "if((el.textContent||'').trim()==='LibreTV'){el.setAttribute('data-ltv-hide','1');break;}}}catch(e){}}"
                + "function fixSpacing(){"
                + "try{var si=document.querySelector('input[placeholder*=\"输入影片名称\"]');if(!si)return;"
                + "var sec=si.closest('section');if(!sec)return;"
                + "var kids=Array.prototype.slice.call(sec.children),idx=-1;for(var i=0;i<kids.length;i++){if(kids[i].contains(si)){idx=i;break;}}"
                + "for(var j=0;j<idx;j++){if((kids[j].textContent||'').trim().length<24){kids[j].setAttribute('data-ltv-hide','1');}}"
                + "sec.style.paddingTop='0px';sec.style.marginTop='0px';"
                + "}catch(e){}}"
                + "function hideSourceTab(){"
                + "try{var dlg=document.querySelector('[role=dialog]');if(!dlg)return;"
                + "var all=dlg.querySelectorAll('button,div,span');"
                + "for(var i=0;i<all.length;i++){var el=all[i];"
                + "if((el.textContent||'').trim()==='源管理'){el.setAttribute('data-ltv-hide','1');}}}catch(e){}}"
                + "function buildBox(){"
                + "var box=document.createElement('div');box.setAttribute('data-ltv-about','1');"
                + "box.style.cssText='padding:20px 16px;max-width:560px;margin:0 auto;width:100%';"
                + "box.innerHTML='<div style=\"font-size:15px;color:#64748b;margin-bottom:14px\">客户端设置</div>'"
                + "+'<div data-ltv-act=\"src\" style=\"'+rowStyle+'\"><span>源管理</span><span style=\"color:#64748b;font-size:13px\">需密码</span></div>'"
                + "+'<div data-ltv-act=\"url\" style=\"'+rowStyle+'\"><span>服务器地址</span><span style=\"color:#64748b;font-size:13px\">已锁定，需密码</span></div>'"
                + "+'<div data-ltv-act=\"update\" style=\"'+rowStyle+'\"><span>检查更新</span><span style=\"color:#64748b;font-size:13px\">v'+ver+'</span></div>';"
                + "box.addEventListener('click',function(e){var el=e.target;"
                + "while(el&&el!==box&&!el.getAttribute('data-ltv-act')){el=el.parentElement;}"
                + "var a=el&&el.getAttribute?el.getAttribute('data-ltv-act'):null;if(!a)return;"
                + "if(a==='url'){LTV.requestServerAddress();}"
                + "else if(a==='src'){LTV.openSourceManage();}"
                + "else{LTV.checkUpdate();}});"
                + "return box;}"
                + "function aboutFix(){"
                + "try{var main=document.querySelector('main');if(!main)return;"
                + "var box=main.querySelector('[data-ltv-about]');"
                + "if(!box){box=buildBox();main.appendChild(box);}"
                + "Array.prototype.forEach.call(main.children,function(c){"
                + "if(c!==box&&!c.hasAttribute('data-ltv-hide'))c.setAttribute('data-ltv-hide','1');});}catch(e){}}"
                + "function route(){"
                + "try{fixTitle();fixSpacing();fixLogo();fixFooter();hideSourceTab();}catch(e){}"
                + "try{hideFailToast();}catch(e){}"
                + "try{if(location.pathname.indexOf('/about')>=0){aboutFix();}}catch(e){}}"
                + "var t=null;"
                + "try{var obs=new MutationObserver(function(){"
                + "try{hideAdult();hideSourceTab();hideFailToast();}catch(e){}"
                + "if(t)return;t=setTimeout(function(){t=null;route();},60);});"
                + "obs.observe(document.body,{childList:true,subtree:true});}catch(e){}"
                + "setInterval(route,300);"
                + "setTimeout(route,100);route();"
                + "})();";
        web.evaluateJavascript(js, null);
    }

    private void injectTvFocusStyle() {
        String css = "(function(){var id='libretv-tv-focus';if(document.getElementById(id))return;"
                + "var st=document.createElement('style');st.id=id;"
                + "st.innerHTML='*:focus{outline:3px solid #22d3ee !important;outline-offset:2px !important;}'"
                + "+'a:focus,button:focus{background-color:rgba(34,211,238,.15) !important;}';"
                + "document.head.appendChild(st);})();";
        web.evaluateJavascript(css, null);
    }

    public class Bridge {
        @JavascriptInterface
        public void requestServerAddress() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    askPassword(false);
                }
            });
        }

        @JavascriptInterface
        public void openSourceManage() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    askPassword(true);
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

    private void askPassword(boolean forSources) {
        final boolean wantSources = forSources;
        final EditText pwd = new EditText(this);
        pwd.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pwd.setHint("访问密码");
        LinearLayout box = new LinearLayout(this);
        box.setPadding((int) dp(20), (int) dp(10), (int) dp(20), 0);
        box.addView(pwd);

        new AlertDialog.Builder(this)
                .setTitle("请输入访问密码")
                .setView(box)
                .setPositiveButton("确定", (d, w) -> {
                    final String input = pwd.getText().toString().trim();
                    if (input.isEmpty()) {
                        return;
                    }
                    Toast.makeText(this, "校验中…", Toast.LENGTH_SHORT).show();
                    new Thread(new Runnable() {
                        @Override
                        public void run() {
                            final boolean ok = nativeLogin(normalize(serverUrl), input);
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (ok) {
                                        password = input;
                                        prefs.edit().putString("pwd", input).apply();
                                        if (wantSources) {
                                            openSourceTab();
                                        } else {
                                            showSettings();
                                        }
                                    } else {
                                        Toast.makeText(MainActivity.this, "密码错误", Toast.LENGTH_SHORT).show();
                                    }
                                }
                            });
                        }
                    }).start();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void openSourceTab() {
        String js = "(function(){"
                + "function tab(){try{var dlg=document.querySelector('[role=dialog]');if(!dlg)return false;"
                + "var all=dlg.querySelectorAll('button,div,span');"
                + "for(var i=0;i<all.length;i++){if((all[i].textContent||'').trim()==='源管理'){all[i].click();return true;}}"
                + "return false;}catch(e){return false;}}"
                + "function open(){try{var b=document.querySelector('[aria-label*=\"设置\"]');"
                + "if(!b){var hs=document.querySelectorAll('header button');b=hs.length?hs[hs.length-2]:null;}"
                + "if(b){b.click();}}catch(e){}}"
                + "open();setTimeout(tab,300);setTimeout(tab,800);"
                + "})();";
        web.evaluateJavascript(js, null);
    }

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) dp(20);
        box.setPadding(pad, pad, pad, pad);

        TextView t1 = new TextView(this);
        t1.setText("服务器地址");
        box.addView(t1);

        final EditText urlInput = new EditText(this);
        urlInput.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setSingleLine(true);
        urlInput.setText(serverUrl);
        box.addView(urlInput);

        TextView tip = new TextView(this);
        tip.setText("当前版本 " + BuildConfig.APP_VERSION_NAME);
        tip.setPadding(0, (int) dp(10), 0, 0);
        box.addView(tip);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);

        new AlertDialog.Builder(this)
                .setTitle("服务器地址")
                .setView(sv)
                .setPositiveButton("保存", (d, w) -> {
                    serverUrl = normalize(urlInput.getText().toString());
                    prefs.edit().putString("url", serverUrl).apply();
                    loginAndLoad(false);
                })
                .setNegativeButton("取消", null)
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
            askPassword(false);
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
        if (web == null) {
            finish();
            return;
        }
        String closeJs = "(function(){try{var d=document.querySelector('[role=dialog]');"
                + "if(!d)return '0';"
                + "try{document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',keyCode:27,bubbles:true}));}catch(e){}"
                + "var b=d.querySelector('[aria-label*=\"关闭\"],[aria-label*=\"Close\"]');"
                + "if(b){try{b.click();}catch(e){}}"
                + "return '1';}catch(e){return '0';}})();";
        web.evaluateJavascript(closeJs, value -> {
            boolean handled = value != null && value.indexOf('1') >= 0;
            if (handled) {
                return;
            }
            if (web.canGoBack()) {
                web.goBack();
                return;
            }
            long now = System.currentTimeMillis();
            if (now - lastBackTime < 2000) {
                finish();
            } else {
                lastBackTime = now;
                Toast.makeText(MainActivity.this, "再按一次退出", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) {
            web.onPause();
        }
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) {
            web.onResume();
        }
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

    private void checkUpdate(final boolean manual) {
        if (manual) {
            Toast.makeText(this, "正在检查更新…", Toast.LENGTH_SHORT).show();
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String body = httpGet(UPDATE_JSON);
                if (body == null) {
                    if (manual) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(MainActivity.this, "检查更新失败，请稍后再试", Toast.LENGTH_SHORT).show();
                            }
                        });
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
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                new AlertDialog.Builder(MainActivity.this)
                                        .setTitle("发现新版本 " + name)
                                        .setMessage(notes + "\n\n现在下载？下载完成后在通知栏点击安装")
                                        .setPositiveButton("下载", (d, w) -> {
                                            String dlUrl = url;
                                            if (BuildConfig.IS_TV && dlUrl.contains("LibreTV-phone")) {
                                                dlUrl = dlUrl.replace("LibreTV-phone", "LibreTV-tv");
                                            }
                                            String dlName = (BuildConfig.IS_TV ? "看看-电视版-v" : "看看-手机版-v")
                                                    + name + ".apk";
                                            startDownload(dlUrl, dlName);
                                        })
                                        .setNegativeButton("稍后", null)
                                        .show();
                            }
                        });
                    } else if (manual) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(MainActivity.this,
                                        "当前已是最新版本（" + BuildConfig.APP_VERSION_NAME + "）",
                                        Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                } catch (Exception e) {
                    if (manual) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(MainActivity.this, "检查更新失败，请稍后再试", Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                }
            }
        }).start();
    }

    private void startDownload(String url, String fileName) {
        try {
            android.app.DownloadManager dm =
                    (android.app.DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            android.app.DownloadManager.Request req =
                    new android.app.DownloadManager.Request(Uri.parse(url));
            req.setTitle(fileName);
            req.setDescription("看看 " + BuildConfig.APP_VERSION_NAME);
            req.setMimeType("application/vnd.android.package-archive");
            req.setNotificationVisibility(
                    android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalPublicDir(
                    android.os.Environment.DIRECTORY_DOWNLOADS, fileName);
            dm.enqueue(req);
            Toast.makeText(this, "正在下载 " + fileName + "，完成后在通知栏点击安装", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception ignored) {
            }
        }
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
