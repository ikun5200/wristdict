package com.wristdict.app;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

public class ReviewActivity extends BaseActivity {

    private Db db;
    private List<Db.Word> queue;
    private int index;
    private boolean revealed;
    private TextView tvProgress, tvWord, tvPhon, tvMeaning, tvTap;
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
        actions = findViewById(R.id.actions);
        done = findViewById(R.id.done);
        card = findViewById(R.id.card);

        card.setOnClickListener(v -> reveal());
        findViewById(R.id.btnAgain).setOnClickListener(v -> grade(0));
        findViewById(R.id.btnHard).setOnClickListener(v -> grade(3));
        findViewById(R.id.btnGood).setOnClickListener(v -> grade(5));
        findViewById(R.id.btnDone).setOnClickListener(v -> finish());

        run(() -> {
            List<Db.Word> due = db.words(true);
            ui(() -> {
                queue = due;
                index = 0;
                if (queue.isEmpty()) {
                    showDone();
                } else {
                    show();
                }
            });
        });
    }

    private void show() {
        if (index >= queue.size()) {
            showDone();
            return;
        }
        revealed = false;
        Db.Word w = queue.get(index);
        tvProgress.setText((index + 1) + " / " + queue.size());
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
        String word = queue.get(index).word;
        db.review(word, quality);
        index++;
        show();
    }

    private void showDone() {
        tvProgress.setText("完成");
        card.setVisibility(View.GONE);
        actions.setVisibility(View.GONE);
        done.setVisibility(View.VISIBLE);
    }
}
