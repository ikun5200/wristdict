package com.wristdict.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import java.util.Calendar;

public class MainActivity extends BaseActivity {

    private Db db;
    private TextView tvStatus, tvWbCount, tvDueCount, tvDailyWord, tvDailyPhon, tvDailyTrans, tvFooter;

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

        findViewById(R.id.searchBar).setOnClickListener(v ->
                startActivity(new Intent(this, SearchActivity.class)));
        findViewById(R.id.cardWordbook).setOnClickListener(v ->
                startActivity(new Intent(this, WordbookActivity.class)));
        findViewById(R.id.cardReview).setOnClickListener(v -> {
            if (db.dueCount() > 0) startActivity(new Intent(this, ReviewActivity.class));
            else startActivity(new Intent(this, WordbookActivity.class));
        });
        findViewById(R.id.btnSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.cardDaily).setOnClickListener(v -> {
            String w = tvDailyWord.getText().toString();
            if (!w.isEmpty() && !w.equals("—")) {
                Intent i = new Intent(this, ResultActivity.class);
                i.putExtra("word", w);
                startActivity(i);
            }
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

        run(() -> {
            final int c = db.count();
            final int due = db.dueCount();
            ui(() -> {
                tvWbCount.setText(c + " 个词");
                tvDueCount.setText(due + " 个待复习");
            });
        });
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
        run(() -> {
            final int c = db.count();
            final int due = db.dueCount();
            ui(() -> {
                tvWbCount.setText(c + " 个词");
                tvDueCount.setText(due + " 个待复习");
            });
        });
    }

    @Override
    protected void onDestroy() {
        Tts.release();
        super.onDestroy();
    }
}
