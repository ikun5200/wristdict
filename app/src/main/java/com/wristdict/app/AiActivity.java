package com.wristdict.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

public class AiActivity extends BaseActivity {

    private final Map<Button, String> modes = new LinkedHashMap<>();
    private String mode = "explain";
    private EditText et;
    private Button btnAsk;
    private TextView tvResult, tvEmpty;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_ai);
        et = findViewById(R.id.etInput);
        btnAsk = findViewById(R.id.btnAsk);
        tvResult = findViewById(R.id.tvResult);
        tvEmpty = findViewById(R.id.tvEmpty);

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

        btnAsk.setOnClickListener(v -> ask());
        findViewById(R.id.btnCopy).setOnClickListener(v -> copy());
        findViewById(R.id.btnClear).setOnClickListener(v -> {
            et.setText("");
            tvResult.setText("");
            tvEmpty.setVisibility(View.VISIBLE);
            et.requestFocus();
        });

        if (i.getBooleanExtra("auto", false) && preset != null && !preset.isEmpty()) {
            ask();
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
            case "examples": et.setHint("输入英文单词，生成例句"); break;
            case "translate": et.setHint("输入中文或英文句子"); break;
            case "compare": et.setHint("两个词，用 vs 连接"); break;
            case "grammar": et.setHint("输入英文句子，检查语法"); break;
            case "quiz": et.setHint("输入单词，生成选择题"); break;
            default: et.setHint("输入英文单词或短语");
        }
    }

    private void ask() {
        String text = et.getText().toString().trim();
        if (text.isEmpty()) {
            toast("先输入内容");
            return;
        }
        if (App.get(this).token().isEmpty()) {
            tvEmpty.setVisibility(View.GONE);
            tvResult.setText("AI 功能需要先登录。\n到「设置 → 账号同步」输入用户名和 PIN。");
            return;
        }
        btnAsk.setEnabled(false);
        btnAsk.setText("思考中…");
        tvEmpty.setVisibility(View.GONE);
        tvResult.setText("正在生成…");

        run(() -> {
            try {
                String resp = Api.ai(this, mode, text, "auto");
                String result = new JSONObject(resp).optString("result", "");
                ui(() -> {
                    btnAsk.setEnabled(true);
                    btnAsk.setText("问 AI");
                    tvResult.setText(result.isEmpty() ? "AI 没有返回内容，再试一次。" : result);
                    scrollToResult();
                });
            } catch (Exception e) {
                ui(() -> {
                    btnAsk.setEnabled(true);
                    btnAsk.setText("问 AI");
                    tvResult.setText("生成失败：" + e.getMessage() + "\n检查网络或稍后重试。");
                });
            }
        });
    }

    private void scrollToResult() {
        final android.widget.ScrollView sv = findViewById(R.id.scroll);
        final View card = tvResult.getParent() instanceof View ? (View) tvResult.getParent() : tvResult;
        sv.post(() -> sv.smoothScrollTo(0, card.getTop()));
    }

    private void copy() {
        String s = tvResult.getText().toString().trim();
        if (s.isEmpty()) {
            toast("没有可复制的内容");
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("AI 结果", s));
            toast("已复制");
        }
    }
}
