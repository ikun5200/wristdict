package com.wristdict.app;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class SettingsActivity extends BaseActivity {

    private EditText etUser, etPin, etServer;
    private TextView tvAccount, tvPack, tvProgress, tvHealth, tvVersion;
    private ProgressBar pb;
    private Switch swLight;
    private ScrollView scroll;
    private Button btnSwitch;
    private boolean busy;
    private boolean accountExpanded;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_settings);
        Db db = new Db(this);
        db.ensureDict();

        etUser = findViewById(R.id.etUser);
        etPin = findViewById(R.id.etPin);
        etServer = findViewById(R.id.etServer);
        tvAccount = findViewById(R.id.tvAccount);
        tvPack = findViewById(R.id.tvPack);
        tvProgress = findViewById(R.id.tvProgress);
        tvHealth = findViewById(R.id.tvHealth);
        tvVersion = findViewById(R.id.tvVersion);
        pb = findViewById(R.id.pb);
        swLight = findViewById(R.id.swLight);
        scroll = findViewById(R.id.scrollSettings);
        btnSwitch = findViewById(R.id.btnSwitch);
        scroll.post(() -> {
            scroll.scrollTo(0, App.get(this).sp().getInt("settings_scroll", 0));
            App.get(this).sp().edit().remove("settings_scroll").apply();
        });

        etServer.setText(App.get(this).server());
        tvVersion.setText("腕上词典 v" + BuildConfig.VERSION_NAME);
        swLight.setChecked(App.get(this).light());
        swLight.setOnCheckedChangeListener((v, on) -> {
            if (on != App.get(this).light()) {
                saveScroll();
                App.get(this).sp().edit().putBoolean("light", on).apply();
                recreate();
            }
        });

        markFont();
        findViewById(R.id.btnFontS).setOnClickListener(v -> setFont(0.9f));
        findViewById(R.id.btnFontM).setOnClickListener(v -> setFont(1.0f));
        findViewById(R.id.btnFontL).setOnClickListener(v -> setFont(1.15f));

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        btnSwitch.setOnClickListener(v -> showAccountForm());
        findViewById(R.id.accountToggle).setOnClickListener(v -> {
            accountExpanded = !accountExpanded;
            refreshAccount();
        });
        findViewById(R.id.btnLogin).setOnClickListener(v -> login());
        findViewById(R.id.btnLogout).setOnClickListener(v -> logout());
        findViewById(R.id.btnSync).setOnClickListener(v -> sync());
        findViewById(R.id.btnSaveServer).setOnClickListener(v -> saveServer());
        findViewById(R.id.btnUpdate).setOnClickListener(v -> checkUpdate());
        findViewById(R.id.btnPackUpdate).setOnClickListener(v -> refreshManifest());

        findViewById(R.id.btnPackMini).setOnClickListener(v -> downloadPack("mini"));
        findViewById(R.id.btnPackStd).setOnClickListener(v -> downloadPack("standard"));
        findViewById(R.id.btnPackFull).setOnClickListener(v -> downloadPack("full"));
        findViewById(R.id.btnPackCn).setOnClickListener(v -> downloadPack("cedict"));

        refreshAccount();
        refreshPackLabel();
        if (getIntent().getBooleanExtra("focusAccount", false)) {
            showAccountForm();
            scroll.post(() -> { scroll.scrollTo(0, 0); etUser.requestFocus(); });
        }
    }

    private void saveScroll() {
        if (scroll != null) {
            App.get(this).sp().edit().putInt("settings_scroll", scroll.getScrollY()).apply();
        }
    }

    private void showAccountForm() {
        accountExpanded = true;
        findViewById(R.id.etUser).setVisibility(View.VISIBLE);
        findViewById(R.id.etPin).setVisibility(View.VISIBLE);
        findViewById(R.id.btnLogin).setVisibility(View.VISIBLE);
        findViewById(R.id.btnSync).setVisibility(View.VISIBLE);
        findViewById(R.id.btnLogout).setVisibility(View.GONE);
        btnSwitch.setVisibility(View.GONE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshAccount();
        refreshPackLabel();
    }

    private void markFont() {
        float f = App.get(this).fontScale();
        Button[] btns = {findViewById(R.id.btnFontS), findViewById(R.id.btnFontM), findViewById(R.id.btnFontL)};
        float[] vals = {0.9f, 1.0f, 1.15f};
        for (int i = 0; i < btns.length; i++) {
            boolean on = Math.abs(vals[i] - f) < 0.01f;
            btns[i].setBackgroundResource(on ? R.drawable.ripple_primary : R.drawable.ripple_secondary);
            btns[i].setTextColor(on ? 0xFF06121F : colorAttr(R.attr.textMain));
        }
    }

    private void setFont(float f) {
        saveScroll();
        App.get(this).sp().edit().putFloat("font", f).apply();
        recreate();
    }

    private void refreshAccount() {
        String u = App.get(this).user();
        boolean logged = !u.isEmpty();
        tvAccount.setText(logged ? "已登录 · " + u : "未登录 · 本地模式");
        boolean showActions = logged && accountExpanded;
        findViewById(R.id.etUser).setVisibility(logged ? View.GONE : View.VISIBLE);
        findViewById(R.id.etPin).setVisibility(logged ? View.GONE : View.VISIBLE);
        findViewById(R.id.btnLogin).setVisibility(logged ? View.GONE : View.VISIBLE);
        findViewById(R.id.btnSync).setVisibility(showActions ? View.VISIBLE : View.GONE);
        findViewById(R.id.btnLogout).setVisibility(showActions ? View.VISIBLE : View.GONE);
        btnSwitch.setVisibility(showActions ? View.VISIBLE : View.GONE);
        findViewById(R.id.accountToggle).setVisibility(logged ? View.VISIBLE : View.GONE);
    }

    private void refreshPackLabel() {
        String p = App.get(this).pack();
        String name = "mini".equals(p) ? "简洁版" : "standard".equals(p) ? "标准版"
                : "full".equals(p) ? "完整版" : p;
        tvPack.setText("当前：" + name);
        int[][] packs = {{R.id.btnPackMini, 0}, {R.id.btnPackStd, 1}, {R.id.btnPackFull, 2}};
        String[] ids = {"mini", "standard", "full"};
        String[] labels = {"简洁 2MB", "标准 3MB", "完整 41MB"};
        for (int i = 0; i < packs.length; i++) {
            Button btn = findViewById(packs[i][0]);
            boolean current = ids[i].equals(p);
            btn.setText(current ? "使用中" : labels[i]);
            btn.setEnabled(!current && !busy);
            btn.setAlpha(current ? 0.55f : 1f);
        }
    }

    private void saveServer() {
        String s = etServer.getText().toString().trim();
        if (s.isEmpty()) {
            toast("地址不能为空");
            return;
        }
        App.get(this).setServer(s);
        toast("已保存，正在测试");
        run(() -> {
            try {
                String h = Api.health(this);
                JSONObject o = new JSONObject(h);
                ui(() -> tvHealth.setText("连接正常 · " + o.optInt("entries") + " 词条"));
            } catch (Exception e) {
                ui(() -> tvHealth.setText("连接失败：" + e.getMessage()));
            }
        });
    }

    private void login() {
        String u = etUser.getText().toString().trim();
        String p = etPin.getText().toString().trim();
        if (u.isEmpty() || p.isEmpty()) {
            toast("填用户名和 PIN");
            return;
        }
        run(() -> {
            try {
                JSONObject o = new JSONObject(Api.login(this, u, p));
                String token = o.optString("token", "");
                App.get(this).setToken(token);
                App.get(this).setUser(u);
                ui(() -> {
                    etPin.setText("");
                    refreshAccount();
                    toast("登录成功");
                    sync();
                });
            } catch (Exception e) {
                ui(() -> toast("登录失败：" + e.getMessage()));
            }
        });
    }

    private void logout() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("退出登录？")
                .setMessage("退出后 AI、语音识别和同步需要重新登录才能使用。")
                .setPositiveButton("退出", (d, w) -> {
                    App.get(this).setToken("");
                    App.get(this).setUser("");
                    refreshAccount();
                    toast("已退出");
                })
                .setNegativeButton("取消", null).show();
    }

    private void sync() {
        if (App.get(this).token().isEmpty()) {
            toast("先登录");
            return;
        }
        toast("同步中…");
        run(() -> {
            try {
                new Db(this).ensureDict();
                Db db = new Db(this);
                String local = db.exportJson();
                String resp = Api.syncPush(this, local, App.get(this).syncVersion());
                JSONObject o = new JSONObject(resp);
                if (o.optBoolean("conflict", false)) {
                    JSONArray server = o.optJSONArray("data");
                    merge(db, server);
                    App.get(this).setSyncVersion(o.optInt("version", 0));
                    String again = Api.syncPush(this, db.exportJson(),
                            App.get(this).syncVersion());
                    App.get(this).setSyncVersion(
                            new JSONObject(again).optInt("version", 0));
                } else {
                    App.get(this).setSyncVersion(o.optInt("version", 0));
                }
                String pull = Api.syncPull(this);
                JSONObject p = new JSONObject(pull);
                merge(db, p.optJSONArray("data"));
                App.get(this).setSyncVersion(p.optInt("version", 0));
                ui(() -> {
                    toast("同步完成");
                    refreshAccount();
                });
            } catch (Exception e) {
                ui(() -> toast("同步失败：" + e.getMessage()));
            }
        });
    }

    private void merge(Db db, JSONArray arr) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject w = arr.optJSONObject(i);
            if (w == null) continue;
            db.importWord(w.optString("w"), w.optString("t"),
                    w.optInt("b", 0), w.optLong("d", System.currentTimeMillis()));
        }
    }

    private void refreshManifest() {
        run(() -> {
            try {
                JSONObject m = new JSONObject(Api.manifest(this));
                JSONArray packs = m.optJSONArray("packs");
                StringBuilder sb = new StringBuilder("清单 v").append(m.optString("version"));
                if (packs != null) {
                    for (int i = 0; i < packs.length(); i++) {
                        JSONObject p = packs.getJSONObject(i);
                        sb.append("\n").append(p.optString("name")).append("  ")
                                .append(p.optLong("zip_size") / 1024 / 1024).append("MB");
                    }
                }
                String msg = sb.toString();
                ui(() -> tvProgress.setText(msg));
            } catch (Exception e) {
                ui(() -> tvProgress.setText("获取失败：" + e.getMessage()));
            }
        });
    }

    private void downloadPack(String name) {
        String label = "full".equals(name) ? "完整版 41MB" : "cedict".equals(name) ? "汉英包 8MB" : ("mini".equals(name) ? "简洁版 2MB" : "标准版 3MB");
        boolean mobile = false;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            mobile = nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
        } catch (Exception ignored) {}
        new android.app.AlertDialog.Builder(this)
                .setTitle("下载" + label)
                .setMessage(mobile ? "当前使用移动数据，下载会消耗流量。" : "下载完成后会自动校验并切换词库。")
                .setPositiveButton("下载", (d, w) -> startDownload(name))
                .setNegativeButton("取消", null)
                .show();
    }

    private void startDownload(String name) {
        if (busy) {
            toast("正在下载，请稍候");
            return;
        }
        busy = true;
        setPackButtons(false);
        pb.setVisibility(View.VISIBLE);
        pb.setProgress(0);
        tvProgress.setText("准备下载…");

        run(() -> {
            File zip = null;
            try {
                JSONObject m = new JSONObject(Api.manifest(this));
                String base = m.optString("base_url", App.get(this).server() + "/packs");
                String file = name + ".zip";
                String sha = "";
                JSONArray packs = m.optJSONArray("packs");
                if (packs != null) {
                    for (int i = 0; i < packs.length(); i++) {
                        JSONObject p = packs.getJSONObject(i);
                        if (name.equals(p.optString("name"))) {
                            file = p.optString("file", file);
                            sha = p.optString("sha256", "");
                            break;
                        }
                    }
                }
                zip = new File(getCacheDir(), name + ".zip");
                final long[] last = {0};
                Api.download(this, base + "/" + file, zip, (percent, done, total) -> {
                    if (System.currentTimeMillis() - last[0] < 400 && percent < 100) return;
                    last[0] = System.currentTimeMillis();
                    ui(() -> {
                        pb.setProgress(Math.max(0, percent));
                        tvProgress.setText(percent >= 0
                                ? "下载中 " + percent + "% （" + (done / 1024 / 1024) + "MB）"
                                : "下载中 " + (done / 1024 / 1024) + "MB");
                    });
                });
                ui(() -> tvProgress.setText("校验中…"));
                if (!sha.isEmpty() && !sha.equals(sha256(zip))) {
                    throw new Exception("校验失败，文件不完整");
                }
                ui(() -> tvProgress.setText("解压中…"));
                File out = unzipDb(zip, name);
                if (out == null) throw new Exception("压缩包里没有数据库");
                if ("cedict".equals(name)) {
                    File target = new File(getFilesDir(), "cedict.db");
                    if (target.exists()) target.delete();
                    if (!out.renameTo(target)) throw new Exception("写入失败");
                    ui(() -> tvProgress.setText("汉英包已安装"));
                } else {
                    new Db(this).replaceDict(out);
                    App.get(this).setPack(name);
                    ui(() -> {
                        refreshPackLabel();
                        tvProgress.setText("词库已切换并生效");
                    });
                }
                ui(() -> toast("完成"));
            } catch (Exception e) {
                ui(() -> {
                    tvProgress.setText("失败：" + e.getMessage());
                    toast("下载失败");
                });
            } finally {
                if (zip != null) zip.delete();
                busy = false;
                ui(() -> {
                    pb.setVisibility(View.GONE);
                    setPackButtons(true);
                    refreshPackLabel();
                });
            }
        });
    }

    private void setPackButtons(boolean enabled) {
        int[] ids = {R.id.btnPackMini, R.id.btnPackStd, R.id.btnPackFull, R.id.btnPackCn};
        for (int id : ids) {
            Button btn = findViewById(id);
            btn.setEnabled(enabled);
            btn.setAlpha(enabled ? 1f : 0.5f);
        }
    }

    private File unzipDb(File zip, String name) throws Exception {
        try (ZipInputStream zin = new ZipInputStream(new java.io.FileInputStream(zip))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                if (!e.getName().endsWith(".db")) continue;
                File out = new File(getCacheDir(), name + "_unzip.db");
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = zin.read(buf)) > 0) fos.write(buf, 0, n);
                }
                return out;
            }
        }
        return null;
    }

    private String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new java.io.FileInputStream(f)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private void checkUpdate() {
        String[] mirrors = {
                "https://cdn.jsdelivr.net/gh/ikun5200/wristdict@main/version.json",
                "https://ghproxy.net/https://raw.githubusercontent.com/ikun5200/wristdict/main/version.json",
                "https://raw.githubusercontent.com/ikun5200/wristdict/main/version.json"
        };
        toast("检查更新…");
        run(() -> {
            String body = null;
            for (String url : mirrors) {
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(12000);
                    if (conn.getResponseCode() == 200) {
                        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                        try (InputStream in = conn.getInputStream()) {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                        }
                        body = bos.toString("UTF-8");
                        break;
                    }
                } catch (Exception ignored) {
                }
            }
            final String b = body;
            ui(() -> {
                if (b == null) {
                    toast("检查失败：仓库还没发布版本");
                    return;
                }
                try {
                    JSONObject o = new JSONObject(b);
                    int code = o.optInt("versionCode", 0);
                    String name = o.optString("versionName", "");
                    String url = o.optString("url", "");
                    if (code > BuildConfig.VERSION_CODE && !url.isEmpty()) {
                        new AlertDialog.Builder(this)
                                .setTitle("发现新版本 " + name)
                                .setMessage(o.optString("notes", ""))
                                .setPositiveButton("下载", (d, w) -> {
                                    try {
                                        startActivity(new android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse(url)));
                                    } catch (Exception ex) {
                                        toast("没有可用浏览器，请访问 " + url);
                                    }
                                })
                                .setNegativeButton("稍后", null)
                                .show();
                    } else {
                        toast("已是最新版本");
                    }
                } catch (Exception e) {
                    toast("解析失败");
                }
            });
        });
    }
}
