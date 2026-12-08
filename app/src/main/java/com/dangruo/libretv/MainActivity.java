package com.dangruo.libretv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.ScrollingMovementMethod;
import android.util.LruCache;
import android.view.Gravity;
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
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;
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
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@UnstableApi
public class MainActivity extends Activity {

    private static final String DEFAULT_URL = "http://nas.dangruo.com:18080";
    private static final String DEFAULT_PWD = "qq159632qq";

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

    private ListView tvList;
    private TextView tvStatus;
    private LinearLayout tvPlayerBox;
    private PlayerView tvPlayerView;
    private ExoPlayer tvPlayer;
    private EditText tvInput;
    private final ArrayList<TvItem> tvItems = new ArrayList<TvItem>();
    private ArrayAdapter<TvItem> tvAdapter;
    private String tvApiName = "";
    private String tvApiUrl = "";
    private int tvPage = 1;
    private String tvKeyword = "";
    private volatile boolean tvLoading = false;
    private String tvCurrentUrl = "";
    private String tvCurrentTitle = "";
    private int tvRetry = 0;

    private static final ExecutorService IMG_POOL = Executors.newFixedThreadPool(3);
    private static final LruCache<String, Bitmap> IMG_CACHE = new LruCache<String, Bitmap>(48) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return 1;
        }
    };

    private static class TvItem {
        String name;
        String remark;
        String id;
        String pic;

        TvItem(String n, String r, String i, String p) {
            name = n == null ? "" : n;
            remark = r == null ? "" : r;
            id = i == null ? "" : i;
            pic = p == null ? "" : p;
        }

        @Override
        public String toString() {
            return name;
        }
    }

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
            buildTvUi();
            return;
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

    private void buildTvUi() {
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        goImmersive();

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);
        setContentView(root);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.WHITE);
        root.addView(page, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding((int) dp(24), (int) dp(12), (int) dp(24), (int) dp(12));
        bar.setBackgroundColor(0xFFF1F5F9);
        page.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView brand = new TextView(this);
        brand.setText("看看");
        brand.setTextSize(24);
        brand.setTextColor(0xFFE60012);
        brand.setTypeface(Typeface.DEFAULT_BOLD);
        brand.setPadding(0, 0, (int) dp(18), 0);
        bar.addView(brand);

        tvInput = new EditText(this);
        tvInput.setSingleLine(true);
        tvInput.setHint("输入片名搜索");
        tvInput.setTextSize(16);
        tvInput.setInputType(InputType.TYPE_CLASS_TEXT);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(tvInput, ilp);

        Button search = new Button(this);
        search.setText("搜索");
        search.setFocusable(true);
        search.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tvKeyword = tvInput.getText().toString().trim();
                tvPage = 1;
                tvLoadList(tvKeyword, 1);
            }
        });
        bar.addView(search);

        Button more = new Button(this);
        more.setText("换一批");
        more.setFocusable(true);
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tvPage++;
                tvLoadList(tvKeyword, tvPage);
            }
        });
        bar.addView(more);

        tvStatus = new TextView(this);
        tvStatus.setTextSize(13);
        tvStatus.setTextColor(0xFF64748B);
        tvStatus.setPadding((int) dp(28), (int) dp(8), (int) dp(28), (int) dp(8));
        tvStatus.setText("正在加载…");
        page.addView(tvStatus, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        tvList = new ListView(this);
        tvList.setDividerHeight(0);
        tvList.setBackgroundColor(Color.WHITE);
        tvList.setSelector(new ColorDrawable(0x22E60012));
        tvList.setDrawSelectorOnTop(false);
        tvList.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < tvItems.size()) {
                    tvLoadDetail(tvItems.get(position));
                }
            }
        });
        page.addView(tvList, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        tvAdapter = new ArrayAdapter<TvItem>(this, android.R.layout.simple_list_item_1, tvItems) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                LinearLayout row;
                if (convertView instanceof LinearLayout && convertView.getChildCount() == 2) {
                    row = (LinearLayout) convertView;
                } else {
                    row = buildRow();
                }
                bindRow(row, getItem(position));
                return row;
            }
        };
        tvList.setAdapter(tvAdapter);
        tvList.requestFocus();

        tvLoadList("", 1);

        String crash = prefs.getString("last_crash", "");
        if (crash != null && crash.length() > 0) {
            prefs.edit().remove("last_crash").apply();
            showFatal("上次启动异常退出", crash);
        }
    }

    private LinearLayout buildRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int) dp(28), (int) dp(10), (int) dp(28), (int) dp(10));
        row.setBackgroundColor(Color.TRANSPARENT);

        ImageView poster = new ImageView(this);
        poster.setLayoutParams(new LinearLayout.LayoutParams((int) dp(54), (int) dp(76)));
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackgroundColor(0xFFE2E8F0);
        poster.setTag("ltv-poster");
        row.addView(poster);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding((int) dp(16), 0, 0, 0);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView name = new TextView(this);
        name.setTextSize(19);
        name.setTextColor(0xFF0F172A);
        name.setMaxLines(1);
        col.addView(name);

        TextView remark = new TextView(this);
        remark.setTextSize(13);
        remark.setTextColor(0xFF64748B);
        remark.setPadding(0, (int) dp(4), 0, 0);
        remark.setMaxLines(1);
        col.addView(remark);

        return row;
    }

    private void bindRow(LinearLayout row, TvItem item) {
        ImageView poster = (ImageView) row.getChildAt(0);
        LinearLayout col = (LinearLayout) row.getChildAt(1);
        ((TextView) col.getChildAt(0)).setText(item.name);
        ((TextView) col.getChildAt(1)).setText(item.remark);
        poster.setImageBitmap(null);
        poster.setTag("ltv-poster:" + item.pic);
        loadPoster(poster, item.pic);
    }

    private void loadPoster(ImageView view, final String url) {
        if (url == null || url.length() == 0) {
            return;
        }
        Bitmap cached = IMG_CACHE.get(url);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        IMG_POOL.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap bm = fetchBitmap(url);
                if (bm == null) {
                    return;
                }
                IMG_CACHE.put(url, bm);
                final Bitmap fb = bm;
                final String fu = url;
                final ImageView v = view;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (v.getTag() != null && ("ltv-poster:" + fu).equals(v.getTag())) {
                            v.setImageBitmap(fb);
                        }
                    }
                });
            }
        });
    }

    private Bitmap fetchBitmap(String target) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(target).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 Kankan/" + BuildConfig.APP_VERSION_NAME);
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
            byte[] data = bos.toByteArray();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private List<String[]> tvSources() {
        ArrayList<String[]> out = new ArrayList<String[]>();
        String[] lines = BUILTIN_SOURCES.split("\n");
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty()) {
                continue;
            }
            String[] p = t.split("\\|");
            if (p.length >= 2) {
                out.add(new String[]{p[0], p[1]});
            }
        }
        return out;
    }

    private void tvLoadList(final String keyword, final int page) {
        if (tvLoading) {
            return;
        }
        tvLoading = true;
        tvStatus.setText("正在加载…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<TvItem> found = null;
                String apiUrl = "";
                String apiName = "";
                List<String[]> sources = tvSources();
                for (String[] s : sources) {
                    String u = s[1];
                    String q;
                    if (keyword == null || keyword.length() == 0) {
                        q = u + "?ac=videolist&pg=" + page;
                    } else {
                        q = u + "?ac=videolist&wd=" + Uri.encode(keyword) + "&pg=" + page;
                    }
                    String body = httpGetSmart(q);
                    List<TvItem> items = parseList(body);
                    if (items != null && items.size() > 0) {
                        found = items;
                        apiUrl = u;
                        apiName = s[0];
                        break;
                    }
                }
                final List<TvItem> res = found;
                final String fUrl = apiUrl;
                final String fName = apiName;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        tvLoading = false;
                        if (res == null || res.isEmpty()) {
                            tvStatus.setText("没有取到数据，请检查网络或按菜单键换源");
                            return;
                        }
                        tvApiUrl = fUrl;
                        tvApiName = fName;
                        tvItems.clear();
                        tvItems.addAll(res);
                        tvAdapter.notifyDataSetChanged();
                        tvList.setSelection(0);
                        tvStatus.setText("源：" + fName + "　共 " + res.size() + " 条　第 " + page + " 页　按菜单键换源");
                        tvList.requestFocus();
                    }
                });
            }
        }).start();
    }

    private List<TvItem> parseList(String body) {
        if (body == null) {
            return null;
        }
        try {
            JSONObject o = new JSONObject(body);
            JSONArray arr = o.optJSONArray("list");
            if (arr == null || arr.length() == 0) {
                return null;
            }
            ArrayList<TvItem> items = new ArrayList<TvItem>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject it = arr.optJSONObject(i);
                if (it == null) {
                    continue;
                }
                String name = it.optString("vod_name", "");
                String remark = it.optString("vod_remarks", "");
                String id = it.optString("vod_id", "");
                String pic = it.optString("vod_pic", "");
                if (name.length() == 0) {
                    continue;
                }
                items.add(new TvItem(name, remark, id, pic));
            }
            return items;
        } catch (Exception e) {
            return null;
        }
    }

    private void tvLoadDetail(final TvItem item) {
        if (tvApiUrl.length() == 0) {
            Toast.makeText(this, "还没有可用的内容源", Toast.LENGTH_SHORT).show();
            return;
        }
        tvStatus.setText("正在获取播放地址…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                ArrayList<String> urls = new ArrayList<String>();
                ArrayList<String> names = new ArrayList<String>();
                String intro = "";
                String body = httpGetSmart(tvApiUrl + "?ac=detail&ids=" + item.id);
                try {
                    JSONObject o = new JSONObject(body == null ? "{}" : body);
                    JSONArray arr = o.optJSONArray("list");
                    if (arr != null && arr.length() > 0) {
                        JSONObject vod = arr.optJSONObject(0);
                        if (vod != null) {
                            intro = vod.optString("vod_content", "");
                            String play = vod.optString("vod_play_url", "");
                            String[] eps = play.split("#");
                            for (String e : eps) {
                                int bar = e.indexOf('$');
                                String n;
                                String u;
                                if (bar > 0) {
                                    n = e.substring(0, bar);
                                    u = e.substring(bar + 1);
                                } else {
                                    n = "播放";
                                    u = e;
                                }
                                if (u.startsWith("http")) {
                                    names.add(n);
                                    urls.add(u);
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
                final ArrayList<String> fu = urls;
                final ArrayList<String> fn = names;
                final String fIntro = intro;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (fu.isEmpty()) {
                            tvStatus.setText("这个源没有给出播放地址，按菜单键换一个源试试");
                            return;
                        }
                        tvStatus.setText("源：" + tvApiName + "　" + item.name + "　" + fu.size() + " 集");
                        showDetailDialog(item, fIntro, fn, fu);
                    }
                });
            }
        }).start();
    }

    private void showDetailDialog(final TvItem item, String intro,
                                  final ArrayList<String> epNames, final ArrayList<String> epUrls) {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) dp(22), (int) dp(12), (int) dp(22), (int) dp(8));
        sv.addView(box);

        TextView title = new TextView(this);
        title.setText(item.name + (item.remark.isEmpty() ? "" : "　" + item.remark));
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(0xFF0F172A);
        box.addView(title);

        if (intro != null && intro.trim().length() > 0) {
            TextView desc = new TextView(this);
            desc.setText(intro.trim());
            desc.setTextSize(13);
            desc.setTextColor(0xFF475569);
            desc.setPadding(0, (int) dp(8), 0, (int) dp(6));
            desc.setMaxLines(5);
            box.addView(desc);
        }

        final String[] labels = new String[epNames.size()];
        for (int i = 0; i < epNames.size(); i++) {
            labels[i] = (i + 1) + ". " + epNames.get(i);
        }

        new AlertDialog.Builder(this)
                .setView(sv)
                .setPositiveButton("选集", (d, w) -> {
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle(item.name + " · 选集")
                            .setItems(labels, (dd, which) -> tvPlay(epUrls.get(which), item.name))
                            .setNegativeButton("取消", null)
                            .show();
                })
                .setNegativeButton("播放第一集", (d, w) -> tvPlay(epUrls.get(0), item.name))
                .setNeutralButton("关闭", null)
                .show();
    }

    private void tvPlay(String url, String title) {
        tvCloseVideo(false);
        tvCurrentUrl = url;
        tvCurrentTitle = title;
        tvRetry = 0;

        if (tvPlayerBox == null) {
            tvPlayerBox = new LinearLayout(this);
            tvPlayerBox.setOrientation(LinearLayout.VERTICAL);
            tvPlayerBox.setBackgroundColor(Color.BLACK);
            tvPlayerView = new PlayerView(this);
            tvPlayerView.setUseController(true);
            tvPlayerView.setShowNextButton(false);
            tvPlayerView.setShowPreviousButton(false);
            tvPlayerBox.addView(tvPlayerView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            root.addView(tvPlayerBox, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        tvPlayerBox.setVisibility(View.VISIBLE);
        tvPlayerBox.requestFocus();

        buildPlayer();
        tvPlayerView.setPlayer(tvPlayer);
        tvPlayer.setMediaItem(buildMediaItem(url));
        tvPlayer.setPlayWhenReady(true);
        tvPlayer.prepare();
        Toast.makeText(this, "正在播放：" + title, Toast.LENGTH_SHORT).show();
    }

    private MediaItem buildMediaItem(String url) {
        MediaItem.Builder b = new MediaItem.Builder().setUri(url);
        String low = url.toLowerCase(Locale.US);
        if (low.contains(".m3u8") || low.contains("playlist") || low.contains("index.php")) {
            b.setMimeType(MimeTypes.APPLICATION_M3U8);
        } else if (!low.matches(".*\\.(mp4|flv|mkv|ts|mov)(\\?.*)?$")) {
            b.setMimeType(MimeTypes.APPLICATION_M3U8);
        }
        return b.build();
    }

    private void buildPlayer() {
        if (tvPlayer != null) {
            try {
                tvPlayer.stop();
                tvPlayer.release();
            } catch (Exception ignored) {
            }
            tvPlayer = null;
        }
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent("Mozilla/5.0 Kankan/" + BuildConfig.APP_VERSION_NAME)
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(20000)
                .setAllowCrossProtocolRedirects(true);

        DefaultLoadControl load = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(20000, 60000, 1500, 3000)
                .build();

        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this)
                .setEnableDecoderFallback(true);

        tvPlayer = new ExoPlayer.Builder(this)
                .setLoadControl(load)
                .setRenderersFactory(renderers)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(http))
                .build();

        tvPlayer.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_ENDED) {
                    tvStatus.setText("播放结束：" + tvCurrentTitle + "　按返回键回列表");
                }
            }

            @Override
            public void onPlayerError(androidx.media3.common.PlaybackException error) {
                String msg = error == null ? "" : (error.getErrorCodeName() + " " + error.getMessage());
                if (tvRetry < 2 && tvCurrentUrl.length() > 0) {
                    tvRetry++;
                    Toast.makeText(MainActivity.this,
                            "播放出错，正在重试 " + tvRetry + "/2", Toast.LENGTH_SHORT).show();
                    tvPlayer.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                tvPlayer.setMediaItem(buildMediaItem(tvCurrentUrl));
                                tvPlayer.prepare();
                                tvPlayer.setPlayWhenReady(true);
                            } catch (Exception ignored) {
                            }
                        }
                    }, 800);
                    return;
                }
                tvStatus.setText("播放失败：" + msg);
                Toast.makeText(MainActivity.this,
                        "这个源播不了，按返回键回列表后换一个源", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void tvCloseVideo() {
        tvCloseVideo(true);
    }

    private void tvCloseVideo(boolean focusList) {
        if (tvPlayer != null) {
            try {
                tvPlayer.stop();
                tvPlayer.release();
            } catch (Exception ignored) {
            }
            tvPlayer = null;
        }
        if (tvPlayerView != null) {
            tvPlayerView.setPlayer(null);
        }
        if (tvPlayerBox != null) {
            tvPlayerBox.setVisibility(View.GONE);
        }
        if (focusList && tvList != null) {
            tvList.requestFocus();
        }
    }

    private void tvSourcePicker() {
        final List<String[]> sources = tvSources();
        String[] labels = new String[sources.size()];
        for (int i = 0; i < sources.size(); i++) {
            labels[i] = sources.get(i)[0] + (sources.get(i)[1].equals(tvApiUrl) ? "（当前）" : "");
        }
        new AlertDialog.Builder(this)
                .setTitle("选择内容源")
                .setItems(labels, (d, which) -> {
                    tvApiUrl = sources.get(which)[1];
                    tvApiName = sources.get(which)[0];
                    tvPage = 1;
                    tvLoadList(tvKeyword, 1);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private String httpGetSmart(String target) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(target).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("Cache-Control", "no-cache");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 Kankan/" + BuildConfig.APP_VERSION_NAME);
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
            byte[] data = bos.toByteArray();
            String utf = new String(data, "UTF-8");
            if (utf.indexOf('\uFFFD') >= 0) {
                try {
                    return new String(data, "GBK");
                } catch (Exception ignored) {
                }
            }
            return utf;
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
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
        col.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        col.setLayoutParams(lp);

        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ltv_mark);
        int markSize = (int) dp(56);
        mark.setLayoutParams(new LinearLayout.LayoutParams(markSize, markSize));
        col.addView(mark);

        TextView name = new TextView(this);
        name.setText("看看");
        name.setTextSize(22);
        name.setTextColor(Color.WHITE);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, (int) dp(6), 0, 0);
        col.addView(name);

        TextView sub = new TextView(this);
        sub.setText("正在加载");
        sub.setTextSize(13);
        sub.setTextColor(0xCCFFFFFF);
        sub.setGravity(Gravity.CENTER);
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
                                    + "\n" + reasonF);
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
                + "var sraw=" + JSONObject.quote(BUILTIN_SOURCES) + ";"
                + "var apis=[],keys=[],sl=sraw.split('\\n');"
                + "for(var i=0;i<sl.length;i++){var l=sl[i].trim();if(!l)continue;var p=l.split('|');"
                + "apis.push({name:p[0],url:p[1],detail:p[1].split('/').slice(0,3).join('/'),isAdult:false,key:'man_'+i});keys.push('man_'+i);}"
                + "var cur=null;try{cur=JSON.parse(localStorage.getItem('libretv-settings'));}catch(e){}"
                + "if(!cur||!cur.state){"
                + "localStorage.setItem('libretv-settings',JSON.stringify({state:{customAPIs:apis,selectedKeys:keys,"
                + "subscriptions:[],liveSubscriptions:[],liveSelectedUrls:[],sourceHealth:{},qualityMap:{},"
                + "recommendSource:'douban',recommendSourceTouched:true},version:9}));"
                + "}else{"
                + "if(!cur.state.customAPIs||!cur.state.customAPIs.length){cur.state.customAPIs=apis;}"
                + "if(!cur.state.selectedKeys||!cur.state.selectedKeys.length){cur.state.selectedKeys=keys;}"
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
                + "}catch(e){}}"
                + "function route(){try{fixLogo();}catch(e){}"
                + "try{hideAdult();}catch(e){}"
                + "try{hideFailToast();}catch(e){}}"
                + "var t=null;"
                + "try{var obs=new MutationObserver(function(){"
                + "if(t)return;t=setTimeout(function(){t=null;route();},60);});"
                + "obs.observe(document.body,{childList:true,subtree:true});}catch(e){}"
                + "setInterval(route,300);setTimeout(route,200);route();"
                + "})();";
        web.evaluateJavascript(js, null);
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
                                            tvSourcePicker();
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
                    if (!isTv) {
                        loginAndLoad(false);
                    }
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
        if (web != null) {
            web.setVisibility(View.VISIBLE);
        }
        if (customCallback != null) {
            customCallback.onCustomViewHidden();
            customCallback = null;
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
        if (isTv && keyCode == KeyEvent.KEYCODE_MENU) {
            tvSourcePicker();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onBackPressed() {
        if (isTv) {
            if (tvPlayerBox != null && tvPlayerBox.getVisibility() == View.VISIBLE) {
                tvCloseVideo();
                return;
            }
            finish();
            return;
        }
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
        if (tvPlayer != null) {
            tvPlayer.pause();
        }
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
        if (tvPlayer != null) {
            try {
                tvPlayer.release();
            } catch (Exception ignored) {
            }
            tvPlayer = null;
        }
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
                final String body = httpGet("https://raw.githubusercontent.com/KKKK-KKK-KK-K/libretv-android/main/update.json");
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
                    final String name = o.optString("versionName", "");
                    if (o.optInt("versionCode", BuildConfig.APP_VERSION_CODE) <= BuildConfig.APP_VERSION_CODE) {
                        if (manual) {
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    Toast.makeText(MainActivity.this,
                                            "当前已是最新版本（" + BuildConfig.APP_VERSION_NAME + "）",
                                            Toast.LENGTH_SHORT).show();
                                }
                            });
                        }
                        return;
                    }
                    final String notes = o.optString("notes", "");
                    String base = o.optString("url", "");
                    if (isTv && base.contains("LibreTV-phone")) {
                        base = base.replace("LibreTV-phone", "LibreTV-tv");
                    }
                    final String dlUrl = base;
                    final String fileName = (isTv ? "看看-电视版-v" : "看看-手机版-v") + name + ".apk";
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("发现新版本 " + name)
                                    .setMessage(notes + "\n\n是否下载安装？")
                                    .setPositiveButton("下载", (d, w) -> startDownload(dlUrl, fileName))
                                    .setNegativeButton("稍后", null)
                                    .show();
                        }
                    });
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
