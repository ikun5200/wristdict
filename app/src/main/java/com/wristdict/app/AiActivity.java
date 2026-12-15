package com.wristdict.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class AiActivity extends BaseActivity {

    private final Map<Button, String> modes = new LinkedHashMap<>();
    private final List<String[]> history = new ArrayList<>();
    private final Handler timer = new Handler(Looper.getMainLooper());
    private String mode = "explain";
    private EditText et;
    private Button btnAsk;
    private LinearLayout chat;
    private ScrollView chatScroll;
    private TextView tvEmpty, tvElapsed, tvNew;
    private View thinkingRow;
    private TextView thinkingTv;
    private View errorRow;
    private int seconds;
    private boolean running;
    private String lastText = "";
    private String lastMode = "explain";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_ai);
        et = findViewById(R.id.etInput);
        btnAsk = findViewById(R.id.btnAsk);
        chat = findViewById(R.id.chat);
        chatScroll = findViewById(R.id.chatScroll);
        tvEmpty = findViewById(R.id.tvEmpty);
        tvElapsed = findViewById(R.id.tvElapsed);
        tvNew = findViewById(R.id.tvNew);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        tvNew.setOnClickListener(v -> resetConversation());

        modes.put(findViewById(R.id.mExplain), "explain");
        modes.put(findViewById(R.id.mExamples), "examples");
        modes.put(findViewById(R.id.mTranslate), "translate");
        modes.put(findViewById(R.id.mCompare), "compare");
        modes.put(findViewById(R.id.mGrammar), "grammar");
        modes.put(findViewById(R.id.mQuiz), "quiz");
        for (Button btn : modes.keySet()) {
            btn.setOnClickListener(v -> select(modes.get(btn)));
        }

        Intent i = getIntent();
        String preset = i.getStringExtra("word");
        if (preset == null) preset = i.getStringExtra("text");
        if (preset != null && !preset.isEmpty()) et.setText(preset);
        String m = i.getStringExtra("mode");
        select(m == null ? "explain" : m);

        btnAsk.setOnClickListener(v -> send());
        refreshEmpty();
        if (i.getBooleanExtra("auto", false) && preset != null && !preset.isEmpty()) {
            send();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (chat.getChildCount() <= 1) refreshEmpty();
    }

    private void refreshEmpty() {
        boolean locked = App.get(this).token().isEmpty();
        if (locked) {
            tvEmpty.setText("登录后可用 AI 对话 →\n点这里去登录");
            tvEmpty.setTextColor(0xFF3EA6FF);
            tvEmpty.setOnClickListener(v -> goLogin());
        } else {
            tvEmpty.setText("选一个模式，输入单词或句子后点「发送」。\n支持连续追问；长按 AI 气泡可复制。");
            tvEmpty.setTextColor(colorAttr(R.attr.textDim));
            tvEmpty.setOnClickListener(null);
        }
    }

    private void select(String m) {
        mode = m;
        for (Map.Entry<Button, String> e : modes.entrySet()) {
            boolean on = e.getValue().equals(m);
            Button btn = e.getKey();
            btn.setBackgroundResource(on ? R.drawable.ripple_primary : R.drawable.ripple_secondary);
            btn.setTextColor(on ? 0xFF06121F : colorAttr(R.attr.textMain));
        }
        switch (m) {
            case "examples": et.setHint("英文单词，生成例句"); break;
            case "translate": et.setHint("中文或英文句子"); break;
            case "compare": et.setHint("两个词，用 vs 连接"); break;
            case "grammar": et.setHint("英文句子，检查语法"); break;
            case "quiz": et.setHint("单词，生成选择题"); break;
            default: et.setHint("输入单词或短语");
        }
    }

    private void send() {
        String text = et.getText().toString().trim();
        if (text.isEmpty()) {
            toast("先输入内容");
            return;
        }
        if (!ensureLogin()) return;
        hideKeyboard();
        et.setText("");
        if (tvEmpty.getVisibility() == View.VISIBLE) tvEmpty.setVisibility(View.GONE);
        addBubble(text, false);
        request(text, mode);
    }

    private void request(final String text, final String usedMode) {
        lastText = text;
        lastMode = usedMode;
        if (errorRow != null && errorRow.getParent() != null) {
            chat.removeView(errorRow);
            errorRow = null;
        }
        btnAsk.setEnabled(false);
        startThinking();
        final JSONArray hist = new JSONArray();
        for (String[] h : history) {
            try {
                hist.put(new JSONObject().put("role", h[0]).put("content", h[1]));
            } catch (Exception ignored) {
            }
        }
        run(() -> {
            try {
                String resp = Api.ai(this, usedMode, text, "auto", hist);
                String result = new JSONObject(resp).optString("result", "");
                if (result.isEmpty()) throw new Exception("empty");
                history.add(new String[]{"user", text});
                history.add(new String[]{"assistant", result});
                ui(() -> {
                    stopThinking();
                    addBubble(result, true);
                    btnAsk.setEnabled(true);
                });
            } catch (Exception e) {
                ui(() -> {
                    stopThinking();
                    btnAsk.setEnabled(true);
                    showError(Api.friendly(e));
                });
            }
        });
    }

    private void addBubble(String text, boolean ai) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(ai ? Gravity.START : Gravity.END);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        row.setPadding(0, dp(4), 0, dp(4));

        TextView tv = new TextView(this);
        tv.setTextSize(16);
        tv.setLineSpacing(0, 1.3f);
        int pad = dp(12);
        tv.setPadding(pad, dp(9), pad, dp(9));
        tv.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.84f));
        if (ai) {
            tv.setText(Md.render(text));
            tv.setTextColor(colorAttr(R.attr.textMain));
            tv.setBackgroundResource(R.drawable.bg_bubble_ai);
            tv.setTextIsSelectable(true);
            tv.setOnLongClickListener(v -> {
                copyText(text);
                return true;
            });
        } else {
            tv.setText(text);
            tv.setTextColor(0xFF06121F);
            tv.setBackgroundResource(R.drawable.bg_bubble_user);
        }
        row.addView(tv);
        chat.addView(row);
        row.setAlpha(0f);
        row.setTranslationY(dp(8));
        row.animate().alpha(1f).translationY(0f).setDuration(200)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        scrollBottom();
    }

    private void showError(String msg) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.START);
        row.setPadding(0, dp(4), 0, dp(4));
        TextView tv = new TextView(this);
        tv.setText(msg + "\n点此重试");
        tv.setTextSize(15);
        tv.setLineSpacing(0, 1.3f);
        tv.setTextColor(0xFFFF6B6B);
        tv.setBackgroundResource(R.drawable.bg_bubble_ai);
        int pad = dp(12);
        tv.setPadding(pad, dp(9), pad, dp(9));
        tv.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.84f));
        tv.setOnClickListener(v -> {
            if (errorRow != null && errorRow.getParent() != null) chat.removeView(errorRow);
            errorRow = null;
            request(lastText, lastMode);
        });
        row.addView(tv);
        errorRow = row;
        chat.addView(row);
        scrollBottom();
    }

    private void startThinking() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.START);
        row.setPadding(0, dp(4), 0, dp(4));
        thinkingTv = new TextView(this);
        thinkingTv.setText("AI 正在想 ·");
        thinkingTv.setTextSize(15);
        thinkingTv.setTextColor(colorAttr(R.attr.textDim));
        thinkingTv.setBackgroundResource(R.drawable.bg_bubble_ai);
        int pad = dp(12);
        thinkingTv.setPadding(pad, dp(9), pad, dp(9));
        row.addView(thinkingTv);
        thinkingRow = row;
        chat.addView(row);
        row.setAlpha(0f);
        row.animate().alpha(1f).setDuration(160).start();
        scrollBottom();

        seconds = 0;
        running = true;
        timer.post(new Runnable() {
            @Override
            public void run() {
                if (!running) return;
                seconds++;
                tvElapsed.setText(seconds + "s");
                int dots = seconds % 3 + 1;
                StringBuilder sb = new StringBuilder("AI 正在想 ");
                for (int i = 0; i < dots; i++) sb.append('·');
                if (seconds >= 10) sb.append("\n网络较慢，可先返回查词，结果会保留在本页。");
                if (thinkingTv != null) thinkingTv.setText(sb.toString());
                timer.postDelayed(this, 600);
            }
        });
    }

    private void stopThinking() {
        running = false;
        timer.removeCallbacksAndMessages(null);
        tvElapsed.setText("");
        if (thinkingRow != null && thinkingRow.getParent() != null) chat.removeView(thinkingRow);
        thinkingRow = null;
        thinkingTv = null;
    }

    private void resetConversation() {
        stopThinking();
        history.clear();
        chat.removeAllViews();
        chat.addView(tvEmpty);
        tvEmpty.setVisibility(View.VISIBLE);
        btnAsk.setEnabled(true);
        refreshEmpty();
        tvElapsed.setText("");
    }

    private void scrollBottom() {
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void hideKeyboard() {
        InputMethodManager ime = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (ime != null) ime.hideSoftInputFromWindow(et.getWindowToken(), 0);
    }

    private void copyText(String s) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("AI 结果", s));
            toast("已复制");
        }
    }

    @Override
    protected void onDestroy() {
        stopThinking();
        super.onDestroy();
    }
}
