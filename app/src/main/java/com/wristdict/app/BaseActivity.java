package com.wristdict.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.util.TypedValue;
import android.widget.Toast;

public class BaseActivity extends Activity {

    @Override
    protected void attachBaseContext(Context base) {
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.fontScale = App.get(base).fontScale();
        super.attachBaseContext(base.createConfigurationContext(c));
    }

    @Override
    protected void onCreate(Bundle b) {
        setTheme(App.get(this).light() ? R.style.Theme_WristDict_Light : R.style.Theme_WristDict);
        super.onCreate(b);
    }

    protected void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    protected void run(Runnable r) {
        App.get(this).pool.execute(r);
    }

    protected void ui(Runnable r) {
        runOnUiThread(r);
    }

    protected void goLogin() {
        Intent i = new Intent(this, SettingsActivity.class);
        i.putExtra("focusAccount", true);
        startActivity(i);
    }

    protected boolean ensureLogin() {
        if (!App.get(this).token().isEmpty()) return true;
        new AlertDialog.Builder(this)
                .setTitle("需要登录")
                .setMessage("AI、语音识别和同步需要账号，去设置里登录后即可使用。")
                .setPositiveButton("去登录", (d, w) -> goLogin())
                .setNegativeButton("先不用", null)
                .show();
        return false;
    }

    protected int colorAttr(int attr) {
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(attr, tv, true) && tv.data != 0) return tv.data;
        return 0xFF9AA4B2;
    }

    protected int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
