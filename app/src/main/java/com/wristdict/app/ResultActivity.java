package com.wristdict.app;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class ResultActivity extends BaseActivity {

    private String word;
    private Db db;
    private TextView tvWord, tvPhon, tvTrans, tvDef, tvRel, tvSource, tvExamplesBtn;
    private ImageButton btnStar, btnSpeak;
    private Button btnExamples, btnAssist;
    private LinearLayout chips, examples;
    private Db.Entry entry;
    private boolean saved;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_result);
        db = new Db(this);
        word = getIntent().getStringExtra("word");
        if (word == null) word = "";
        tvWord = findViewById(R.id.tvWord);
        tvPhon = findViewById(R.id.tvPhonetic);
        tvTrans = findViewById(R.id.tvTrans);
        tvDef = findViewById(R.id.tvDef);
        tvRel = findViewById(R.id.tvRel);
        tvSource = findViewById(R.id.tvSource);
        tvExamplesBtn = findViewById(R.id.btnExamples);
        chips = findViewById(R.id.chips);
        examples = findViewById(R.id.examples);
        btnStar = findViewById(R.id.btnStar);
        btnSpeak = findViewById(R.id.btnSpeak);
        btnExamples = findViewById(R.id.btnExamples);
        btnAssist = findViewById(R.id.btnAssist);
        findViewById(R.id.btnAiExplain).setOnClickListener(v -> openAi("explain"));
        findViewById(R.id.btnAiExamples).setOnClickListener(v -> openAi("examples"));

        tvWord.setText(word);
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        android.view.View rootView = ((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0);
        if (rootView != null) {
            rootView.setAlpha(0f);
            rootView.animate().alpha(1f).setDuration(220)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        btnStar.setOnClickListener(v -> toggleStar());
        btnSpeak.setOnClickListener(v -> Tts.speak(this, word));
        btnExamples.setOnClickListener(v -> {
            boolean show = examples.getVisibility() != View.VISIBLE;
            examples.setVisibility(show ? View.VISIBLE : View.GONE);
            btnExamples.setText(show ? "收起" : "展开");
        });
        btnAssist.setOnClickListener(v -> assist());
        load(word);
    }

    private void load(String w) {
        word = w;
        tvWord.setText(w);
        tvPhon.setText("");
        tvTrans.setText("查询中…");
        tvDef.setText("");
        tvRel.setText("");
        chips.setVisibility(View.GONE);
        examples.removeAllViews();
        btnExamples.setVisibility(View.GONE);
        findViewById(R.id.tvExamplesLabel).setVisibility(View.VISIBLE);
        btnAssist.setVisibility(View.GONE);
        tvSource.setText("");

        run(() -> {
            Db.Entry e = db.lookup(w);
            boolean chinese = w.matches(".*[\\u4e00-\\u9fff].*");
            if (e == null && chinese) {
                Db.CnEntry cn = db.lookupCn(w);
                if (cn != null) {
                    e = new Db.Entry();
                    e.word = cn.word;
                    e.phonetic = cn.pinyin;
                    e.translation = cn.defs;
                }
            }
            List<String[]> ex = db.examples(w);
            List<String> syn = new ArrayList<>(), ant = new ArrayList<>(), books = new ArrayList<>();
            boolean online = false;
            String suggest = "";
            if ((e == null || (e.translation.isEmpty() && e.definition.isEmpty()))
                    && !App.get(this).token().isEmpty()) {
                try {
                    JSONObject o = new JSONObject(Api.lookup(this, w));
                    JSONArray arr = o.optJSONArray("entries");
                    if (arr != null && arr.length() > 0) {
                        JSONObject en = arr.getJSONObject(0);
                        if (e == null) e = new Db.Entry();
                        e.word = en.optString("word", w);
                        e.phonetic = en.optString("phonetic", e.phonetic);
                        e.translation = en.optString("translation", e.translation);
                        e.definition = en.optString("definition", e.definition);
                        e.tag = en.optString("tag", e.tag);
                        online = true;
                    } else {
                        JSONArray sug = o.optJSONArray("suggestions");
                        if (sug != null) {
                            StringBuilder sb = new StringBuilder();
                            for (int i = 0; i < sug.length() && i < 4; i++) {
                                if (i > 0) sb.append(" · ");
                                sb.append(sug.optString(i));
                            }
                            suggest = sb.toString();
                        }
                    }
                    JSONObject rel = o.optJSONObject("relations");
                    if (rel != null) {
                        JSONArray s = rel.optJSONArray("syn");
                        JSONArray a = rel.optJSONArray("ant");
                        if (s != null) for (int i = 0; i < s.length() && i < 8; i++) syn.add(s.optString(i));
                        if (a != null) for (int i = 0; i < a.length() && i < 8; i++) ant.add(a.optString(i));
                    }
                    JSONArray bk = o.optJSONArray("books");
                    if (bk != null) for (int i = 0; i < bk.length(); i++) books.add(bk.optString(i));
                } catch (Exception ignored) {
                }
            }
            final Db.Entry fe = e;
            final boolean fonline = online;
            final String fsuggest = suggest;
            final List<String[]> fex = ex;
            final List<String> fsyn = syn, fant = ant, fbooks = books;
            ui(() -> render(fe, fex, fsyn, fant, fbooks, fonline, fsuggest));
        });
    }

    private void render(Db.Entry e, List<String[]> ex, List<String> syn, List<String> ant,
                        List<String> books, boolean online, String suggest) {
        entry = e;
        if (e == null) {
            tvTrans.setText("没有找到这个词");
            tvDef.setText(suggest.isEmpty() ? "试试在线纠错，或检查拼写" : "你可能想查：" + suggest);
            btnAssist.setVisibility(View.VISIBLE);
            tvSource.setText("本地 + 在线均无结果");
            btnStar.setVisibility(View.GONE);
            findViewById(R.id.btnAiExplain).setVisibility(View.GONE);
            findViewById(R.id.btnAiExamples).setVisibility(View.GONE);
            return;
        }
        btnStar.setVisibility(View.VISIBLE);
        tvWord.setText(e.word);
        tvPhon.setText(e.phonetic);
        findViewById(R.id.btnAiExplain).setVisibility(View.VISIBLE);
        findViewById(R.id.btnAiExamples).setVisibility(View.VISIBLE);
        String cn = e.translation == null ? "" : e.translation;
        String en = e.definition == null ? "" : e.definition;
        tvTrans.setText(cn.isEmpty() ? en : cn);
        tvDef.setText(cn.isEmpty() ? "" : en);
        tvRel.setText(relations(syn, ant));
        tvRel.setVisibility(tvRel.getText().length() == 0 ? View.GONE : View.VISIBLE);

        chips.removeAllViews();
        List<String> tags = new ArrayList<>(books);
        if (tags.isEmpty() && e.tag != null) {
            for (String t : e.tag.split(" ")) if (!t.isEmpty()) tags.add(t);
        }
        int shown = 0;
        for (String t : tags) {
            if (shown >= 4) break;
            chips.addView(chip(bookName(t)));
            shown++;
        }
        if (tags.size() > 4) chips.addView(chip("+" + (tags.size() - 4)));
        chips.setVisibility(chips.getChildCount() > 0 ? View.VISIBLE : View.GONE);

        findViewById(R.id.tvExamplesLabel).setVisibility(ex.isEmpty() ? View.GONE : View.VISIBLE);
        if (!ex.isEmpty()) {
            btnExamples.setText("展开");
            btnExamples.setVisibility(View.VISIBLE);
            for (String[] x : ex) {
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(0, dp(8), 0, dp(8));
                TextView a = new TextView(this);
                a.setText(x[0]);
                a.setTextSize(15);
                a.setTextColor(appColor(R.attr.textMain));
                TextView b = new TextView(this);
                b.setText(x[1]);
                b.setTextSize(13);
                b.setTextColor(appColor(R.attr.textDim));
                box.addView(a);
                if (x[1] != null && !x[1].isEmpty()) box.addView(b);
                examples.addView(box);
            }
        }

        saved = db.isSaved(e.word);
        btnStar.setColorFilter(saved ? 0xFFF0B429 : appColor(R.attr.textMain));
        String pack = App.get(this).pack();
        String packName = "mini".equals(pack) ? "简洁版" : "standard".equals(pack) ? "标准版"
                : "full".equals(pack) ? "完整版" : pack;
        tvSource.setText(online ? "在线词库" : "本地 · " + packName);
        btnAssist.setVisibility(View.GONE);
        if (!suggest.isEmpty()) tvSource.setText("本地没有 · 你可能想查：" + suggest);
    }

    private String relations(List<String> syn, List<String> ant) {
        StringBuilder sb = new StringBuilder();
        if (!syn.isEmpty()) sb.append("近义：").append(join(syn));
        if (!ant.isEmpty()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("反义：").append(join(ant));
        }
        return sb.toString();
    }

    private String join(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append("、");
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    private String bookName(String t) {
        switch (t) {
            case "zk": return "中考";
            case "gk": return "高考";
            case "cet4": return "四级";
            case "cet6": return "六级";
            case "ky": return "考研";
            case "ielts": return "雅思";
            case "toefl": return "托福";
            case "gre": return "GRE";
            case "oxford3000": return "牛津3000";
            case "oxford5000": return "牛津5000";
            default: return t;
        }
    }

    private TextView chip(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setPadding(dp(9), dp(3), dp(9), dp(3));
        t.setBackgroundResource(R.drawable.bg_chip);
        t.setTextColor(appColor(R.attr.textDim));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(6));
        lp.bottomMargin = dp(6);
        t.setLayoutParams(lp);
        return t;
    }

    private int appColor(int attr) {
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(attr, tv, true) && tv.data != 0) return tv.data;
        return Color.GRAY;
    }

    private void openAi(String mode) {
        Intent i = new Intent(this, AiActivity.class);
        i.putExtra("word", entry == null ? word : entry.word);
        i.putExtra("mode", mode);
        i.putExtra("auto", true);
        startActivity(i);
    }

    private void toggleStar() {
        if (entry == null) return;
        if (db.isSaved(entry.word)) {
            db.remove(entry.word);
            saved = false;
        } else {
            db.save(entry.word, entry.translation);
            saved = true;
        }
        btnStar.setColorFilter(saved ? 0xFFF0B429 : appColor(R.attr.textMain));
        toast(saved ? "已加入生词本" : "已移除");
    }

    private void assist() {
        if (!ensureLogin()) return;
        btnAssist.setEnabled(false);
        btnAssist.setText("识别中…");
        run(() -> {
            try {
                JSONObject o = new JSONObject(Api.assist(this, word));
                String corrected = o.optString("corrected", "");
                String reason = o.optString("reason", "");
                ui(() -> {
                    btnAssist.setEnabled(true);
                    btnAssist.setText("让 AI 帮我识别");
                    if (!corrected.isEmpty() && !corrected.equalsIgnoreCase(word)) {
                        toast("已纠正为 " + corrected);
                        load(corrected);
                    } else {
                        toast(reason.isEmpty() ? "没找到更合适的词" : reason);
                    }
                });
            } catch (Exception e) {
                ui(() -> {
                    btnAssist.setEnabled(true);
                    btnAssist.setText("让 AI 帮我识别");
                    toast("识别失败：" + e.getMessage());
                });
            }
        });
    }
}
