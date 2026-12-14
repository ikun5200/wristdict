package com.wristdict.app;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;

public class ReviewActivity extends BaseActivity {

    private Db db;
    private final List<Db.Word> queue = new ArrayList<>();
    private int index, good, hard, again;
    private final Set<String> requeued = new HashSet<>();
    private boolean revealed;
    private TextView tvProgress, tvWord, tvPhon, tvMeaning, tvTap, tvStats, tvDoneStats;
    private LinearLayout actions, done;
    private View card;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_review);
        db = new Db(this);
        tvProgress = findViewById(R.id.tvProgress);
        tvWord = findViewById(R.id.tvWord);
        tvPhon = findViewById(R.id.tvPhonetic);
        tvMeaning = findViewById(R.id.tvMeaning);
        tvTap = findViewById(R.id.tvTapHint);
        tvStats = findViewById(R.id.tvStats);
        tvDoneStats = findViewById(R.id.tvDoneStats);
        actions = findViewById(R.id.actions);
        done = findViewById(R.id.done);
        card = findViewById(R.id.card);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        card.setOnClickListener(v -> reveal());
        findViewById(R.id.btnAgain).setOnClickListener(v -> grade(0));
        findViewById(R.id.btnHard).setOnClickListener(v -> grade(3));
        findViewById(R.id.btnGood).setOnClickListener(v -> grade(5));
        findViewById(R.id.btnDone).setOnClickListener(v -> finish());
        findViewById(R.id.btnAgainRound).setOnClickListener(v -> {
            List<Db.Word> again2 = db.words(true);
            if (again2.isEmpty()) again2 = db.words(false);
            start(again2);
        });
        start(db.words(true));
    }

    private void start(List<Db.Word> list) {
        queue.clear();
        queue.addAll(list);
        index = 0; good = 0; hard = 0; again = 0; requeued.clear();
        if (queue.isEmpty()) showDone();
        else show();
    }

    private void show() {
        if (index >= queue.size()) {
            showDone();
            return;
        }
        revealed = false;
        Db.Word w = queue.get(index);
        tvProgress.setText("剩余 " + (queue.size() - index));
        tvStats.setText("✓ " + good + "  ~ " + hard + "  ✗ " + again);
        tvWord.setText(w.word);
        Db.Entry e = db.lookup(w.word);
        tvPhon.setText(e == null ? "" : e.phonetic);
        tvMeaning.setText(w.trans == null || w.trans.isEmpty()
                ? (e == null ? "" : e.translation) : w.trans);
        tvMeaning.setVisibility(View.GONE);
        tvTap.setVisibility(View.VISIBLE);
        actions.setVisibility(View.GONE);
        done.setVisibility(View.GONE);
        card.setVisibility(View.VISIBLE);
        tvProgress.setVisibility(View.VISIBLE);
        tvStats.setVisibility(View.VISIBLE);
        Tts.speak(this, w.word);
    }

    private void reveal() {
        if (revealed) return;
        revealed = true;
        tvMeaning.setVisibility(View.VISIBLE);
        tvTap.setVisibility(View.GONE);
        actions.setVisibility(View.VISIBLE);
    }

    private void grade(int quality) {
        if (index >= queue.size()) return;
        Db.Word w = queue.get(index);
        boolean firstTime = !requeued.contains(w.word);
        db.review(w.word, quality);
        if (quality < 3) {
            again++;
            if (firstTime) {
                requeued.add(w.word);
                queue.add(w);
            }
        } else if (quality == 3) {
            hard++;
        } else {
            good++;
            requeued.remove(w.word);
        }
        index++;
        show();
    }

    private void showDone() {
        tvProgress.setText("完成");
        tvStats.setVisibility(View.GONE);
        card.setVisibility(View.GONE);
        actions.setVisibility(View.GONE);
        done.setVisibility(View.VISIBLE);
        tvDoneStats.setText("认识 " + good + " · 模糊 " + hard + " · 不认识 " + again);
    }
}
