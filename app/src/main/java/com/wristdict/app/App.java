package com.wristdict.app;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class App extends Application {

    public static final String DEFAULT_SERVER = "https://zidian.888782.xyz";
    private static App instance;
    private SharedPreferences sp;
    public final ExecutorService pool = Executors.newFixedThreadPool(3);

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        sp = getSharedPreferences("zidian", MODE_PRIVATE);
    }

    public static App get(Context c) {
        return (App) c.getApplicationContext();
    }

    public SharedPreferences sp() {
        return sp;
    }

    public String server() {
        String s = sp.getString("server", DEFAULT_SERVER);
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    public void setServer(String s) {
        sp.edit().putString("server", s.trim()).apply();
    }

    public String token() {
        return sp.getString("token", "");
    }

    public void setToken(String t) {
        sp.edit().putString("token", t).apply();
    }

    public String user() {
        return sp.getString("user", "");
    }

    public void setUser(String u) {
        sp.edit().putString("user", u).apply();
    }

    public boolean light() {
        return sp.getBoolean("light", false);
    }

    public float fontScale() {
        return sp.getFloat("font", 1.0f);
    }

    public String pack() {
        return sp.getString("pack", "mini");
    }

    public void setPack(String p) {
        sp.edit().putString("pack", p).apply();
    }

    public int syncVersion() {
        return sp.getInt("sync_version", 0);
    }

    public void setSyncVersion(int v) {
        sp.edit().putInt("sync_version", v).apply();
    }
}
