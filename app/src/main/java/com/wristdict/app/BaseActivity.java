package com.wristdict.app;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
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
}
