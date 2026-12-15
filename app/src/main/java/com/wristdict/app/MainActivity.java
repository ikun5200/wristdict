package com.wristdict.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.List;

public class MainActivity extends BaseActivity {

    private Db db;
    private TextView tvStatus, tvWbCount, tvDueCount, tvDailyWord, tvDailyPhon, tvDailyTrans,
            tvFooter, tvRecentEmpty;
    private LinearLayout recent;
    private TextView tvClock;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        db = new Db(this);
        tvStatus = findViewById(R.id.tvStatus);
        tvWbCount = findViewById(R.id.tvWbCount);
        tvDueCount = findViewById(R.id.tvDueCount);
        tvDailyWord = findViewById(R.id.tvDailyWord);
        tvDailyPhon = findViewById(R.id.tvDailyPhon);
        tvDailyTrans = findViewById(R.id.tvDailyTrans);
        tvFooter = findViewById(R.id.tvFooter);
        tvClock = findViewById(R.id.tvClock);
        tvRecentEmpty = findViewById(R.id.tvRecentEmpty);
        recent = findViewById(R.id.recent);

        findViewById(R.id.searchBar).setOnClickListener(v ->
                startActivity(new Intent(this, SearchActivity.class)));
        findViewById(R.id.cardWordbook).setOnClickListener(v ->
                startActivity(new Intent(this, WordbookActivity.class)));
        findViewById(R.id.cardReview).setOnClickListener(v -> {
            if (db.dueCount() > 0) startActivity(new Intent(this, ReviewActivity.class));
            else {
                toast("今天没有到期的词");
                startActivity(new Intent(this, WordbookActivity.class));
            }
        });
        findViewById(R.id.cardAi).setOnClickListener(v -> {
            Intent i = new Intent(this, AiActivity.class);
            i.putExtra("mode", "explain");
            startActivity(i);
        });
        findViewById(R.id.cardSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.cardDaily).setOnClickListener(v -> {
            String w = tvDailyWord.getText().toString();
            if (!w.isEmpty() && !w.equals("—")) open(w);
        });

        int day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR);
        Db.Entry d = db.dailyWord(day % 300);
        if (d != null) {
            tvDailyWord.setText(d.word);
            tvDailyPhon.setText(d.phonetic);
            tvDailyTrans.setText(d.translation.isEmpty() ? d.definition : d.translation);
        } else {
            tvDailyWord.setText("—");
        }
        stagger();
    }

    private void stagger() {
        android.view.ViewGroup box = (android.view.ViewGroup) findViewById(R.id.searchBar).getParent();
        if (box == null) return;
        for (int i = 0; i < box.getChildCount(); i++) {
            android.view.View v = box.getChildAt(i);
            v.setAlpha(0f);
            v.setTranslationY(dp(10));
            v.animate().alpha(1f).translationY(0f).setStartDelay(i * 32L).setDuration(220)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
    }

    private void open(String word) {
        Intent i = new Intent(this, ResultActivity.class);
        i.putExtra("word", word);
        startActivity(i);
    }

    @Override
    protected void onResume() {
        super.onResume();
        String pack = App.get(this).pack();
        String map = "mini".equals(pack) ? "简洁版" : "standard".equals(pack) ? "标准版"
                : "full".equals(pack) ? "完整版" : pack;
        String user = App.get(this).user();
        tvStatus.setText(map + " · " + (user.isEmpty() ? "未登录" : user));
        tvFooter.setText("v" + BuildConfig.VERSION_NAME);
        tvClock.setText(new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                .format(new java.util.Date()));
        renderRecent();
        run(() -> {
            final int c = db.count();
            final int due = db.dueCount();
            ui(() -> {
                tvWbCount.setText(String.valueOf(c));
                tvDueCount.setText(String.valueOf(due));
            });
        });
    }

    private void renderRecent() {
        run(() -> {
            List<String> words = db.recent(3);
            ui(() -> {
                recent.removeAllViews();
                tvRecentEmpty.setVisibility(words.isEmpty() ? android.view.View.VISIBLE
                        : android.view.View.GONE);
                for (String w : words) {
                    TextView t = new TextView(this);
                    t.setText(w);
                    t.setTextSize(16);
                    t.setTextColor(colorAttr(R.attr.textMain));
                    t.setGravity(Gravity.CENTER_VERTICAL);
                    t.setHeight(dp(48));
                    t.setPadding(dp(12), 0, dp(12), 0);
                    t.setBackgroundResource(R.drawable.ripple_card);
                    t.setOnClickListener(v -> open(w));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
                    lp.bottomMargin = dp(6);
                    t.setLayoutParams(lp);
                    recent.addView(t);
                }
            });
        });
    }

    @Override
    protected void onDestroy() {
        Tts.release();
        super.onDestroy();
    }
}
