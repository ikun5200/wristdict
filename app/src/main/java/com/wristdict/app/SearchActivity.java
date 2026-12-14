package com.wristdict.app;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class SearchActivity extends BaseActivity {

    private static final int REQ_AUDIO = 7;
    private EditText et;
    private ListView list;
    private ArrayAdapter<String> adapter;
    private MediaRecorder recorder;
    private File voiceFile;
    private Db db;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int seq = 0;
    private boolean sentenceMode;
    private String sentenceText = "";
    private boolean recording;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_search);
        db = new Db(this);
        et = findViewById(R.id.etWord);
        list = findViewById(R.id.listSuggest);
        adapter = new ArrayAdapter<>(this, R.layout.item_suggest, R.id.tvSuggest, new ArrayList<>());
        list.setAdapter(adapter);

        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                final String q = s.toString().trim();
                findViewById(R.id.btnGo).setEnabled(!q.isEmpty());
                if (q.isEmpty()) {
                    adapter.clear();
                    sentenceMode = false;
                    return;
                }
                final int my = ++seq;
                handler.removeCallbacksAndMessages(null);
                handler.postDelayed(() -> {
                    if (my != seq) return;
                    run(() -> {
                        List<String> items = new Db(SearchActivity.this).suggest(q, 12);
                        final boolean sentence = q.contains(" ") || (q.matches(".*[\u4e00-\u9fff].*") && q.length() >= 2);
                        ui(() -> {
                            if (my != seq) return;
                            sentenceMode = sentence;
                            sentenceText = q;
                            adapter.clear();
                            if (sentence) adapter.add("用 AI 翻译：" + q);
                            adapter.addAll(items);
                        });
                    });
                }, 220);
            }
        });

        list.setOnItemClickListener((p, v, pos, id) -> {
            if (sentenceMode && pos == 0) {
                Intent ai = new Intent(this, AiActivity.class);
                ai.putExtra("word", sentenceText);
                ai.putExtra("mode", "translate");
                ai.putExtra("auto", true);
                startActivity(ai);
                return;
            }
            open(adapter.getItem(pos));
        });
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnGo).setOnClickListener(v -> open(et.getText().toString()));
        findViewById(R.id.btnClear).setOnClickListener(v -> {
            et.setText("");
            adapter.clear();
        });
        findViewById(R.id.btnClip).setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                ClipData cd = cm.getPrimaryClip();
                if (cd != null && cd.getItemCount() > 0) {
                    String t = String.valueOf(cd.getItemAt(0).coerceToText(this));
                    et.setText(t.trim());
                    et.setSelection(et.getText().length());
                    adapter.clear();
                }
            } else {
                toast("剪贴板是空的");
            }
        });

        Button voice = findViewById(R.id.btnVoice);
        voice.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                startRecord();
                return true;
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                stopRecord();
                return true;
            }
            return false;
        });

        et.setOnEditorActionListener((v, actionId, event) -> {
            open(et.getText().toString());
            return true;
        });
        et.requestFocus();
    }

    private void open(String w) {
        w = w == null ? "" : w.trim();
        if (w.isEmpty()) return;
        db.addHistory(w);
        Intent i = new Intent(this, ResultActivity.class);
        i.putExtra("word", w);
        startActivity(i);
    }

    private void startRecord() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            toast("先允许录音，再按住说话");
            return;
        }
        if (!ensureLogin()) return;
        try {
            voiceFile = new File(getCacheDir(), "voice.m4a");
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(44100);
            recorder.setAudioEncodingBitRate(64000);
            recorder.setOutputFile(voiceFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            recording = true;
            toast("正在听…");
        } catch (Exception e) {
            recording = false;
            toast("录音失败：" + e.getMessage());
        }
    }

    private void stopRecord() {
        if (!recording) return;
        recording = false;
        try {
            recorder.stop();
        } catch (Exception ignored) {
        }
        recorder.release();
        recorder = null;
        if (voiceFile == null || voiceFile.length() < 2000) {
            toast("太短了，再说一次");
            return;
        }
        toast("识别中…");
        run(() -> {
            try {
                String resp = Api.stt(this, voiceFile);
                String text = new JSONObject(resp).optString("text", "");
                ui(() -> {
                    if (text.isEmpty()) {
                        toast("没听清");
                    } else {
                        et.setText(text);
                        et.setSelection(et.getText().length());
                        open(text);
                    }
                });
            } catch (Exception e) {
                ui(() -> toast("识别失败：" + e.getMessage()));
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        super.onRequestPermissionsResult(req, p, r);
        if (req == REQ_AUDIO && r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) {
            toast("已允许，按住说话即可");
        }
    }

    @Override
    protected void onDestroy() {
        if (recording && recorder != null) {
            try {
                recorder.release();
            } catch (Exception ignored) {
            }
        }
        super.onDestroy();
    }
}
