package com.wristdict.app;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class AiActivity extends BaseActivity {

    private static final String[] MODE_KEYS = {"explain", "examples", "translate", "compare", "grammar", "quiz"};
    private static final String[] MODE_LABELS = {"解释", "造句", "翻译", "辨析", "纠错", "出题"};
    private static final int REQ_CAMERA = 21, REQ_GALLERY = 22, REQ_PERM = 23;

    private final List<String[]> history = new ArrayList<>();
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private String mode = "explain";
    private EditText et;
    private Button btnAsk, btnMode;
    private ImageButton btnCamera, btnGallery;
    private LinearLayout chat;
    private ScrollView chatScroll;
    private TextView tvEmpty, tvElapsed;
    private View thinkingRow, errorRow;
    private TextView thinkingTv;
    private TextView streamingTv;
    private StringBuilder streamBuf = new StringBuilder();
    private Api.StreamHandle stream;
    private boolean streaming, renderScheduled;
    private int seconds;
    private boolean running;
    private String lastText = "", lastMode = "explain", lastImageText = "";
    private File lastImage;
    private boolean lastWasImage;
    private Uri cameraUri;

    private final Runnable renderTask = () -> {
        renderScheduled = false;
        if (streamingTv != null) streamingTv.setText(Md.render(streamBuf.toString()));
        scrollBottom();
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_ai);
        et = findViewById(R.id.etInput);
        btnAsk = findViewById(R.id.btnAsk);
        btnMode = findViewById(R.id.btnMode);
        btnCamera = findViewById(R.id.btnCamera);
        btnGallery = findViewById(R.id.btnGallery);
        chat = findViewById(R.id.chat);
        chatScroll = findViewById(R.id.chatScroll);
        tvEmpty = findViewById(R.id.tvEmpty);
        tvElapsed = findViewById(R.id.tvElapsed);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.tvNew).setOnClickListener(v -> resetConversation());
        btnMode.setOnClickListener(v -> chooseMode());
        btnAsk.setOnClickListener(v -> {
            if (streaming) cancelCurrent();
            else send();
        });
        btnCamera.setOnClickListener(v -> {
            if (!ensureLogin()) return;
            if (Build.VERSION.SDK_INT < 29
                    && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_PERM);
                return;
            }
            capture();
        });
        btnGallery.setOnClickListener(v -> {
            if (!ensureLogin()) return;
            pickGallery();
        });

        Intent i = getIntent();
        String preset = i.getStringExtra("word");
        if (preset == null) preset = i.getStringExtra("text");
        if (preset != null && !preset.isEmpty()) et.setText(preset);
        String m = i.getStringExtra("mode");
        select(m == null ? "explain" : m);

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
            tvEmpty.setText("直接输入问题，或点下方「拍照 / 相册」识图。\n左下角可切换解释、造句、翻译等模式；长按 AI 气泡可复制。");
            tvEmpty.setTextColor(colorAttr(R.attr.textDim));
            tvEmpty.setOnClickListener(null);
        }
    }

    private void chooseMode() {
        int cur = 0;
        for (int i = 0; i < MODE_KEYS.length; i++) if (MODE_KEYS[i].equals(mode)) cur = i;
        new AlertDialog.Builder(this)
                .setTitle("选择模式")
                .setSingleChoiceItems(MODE_LABELS, cur, (d, w) -> {
                    select(MODE_KEYS[w]);
                    d.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void select(String m) {
        mode = m;
        String label = "解释";
        for (int i = 0; i < MODE_KEYS.length; i++) {
            if (MODE_KEYS[i].equals(m)) label = MODE_LABELS[i];
        }
        btnMode.setText("模式：" + label + " ▾");
        switch (m) {
            case "examples": et.setHint("英文单词，生成例句"); break;
            case "translate": et.setHint("中文或英文句子"); break;
            case "compare": et.setHint("两个词，用 vs 连接"); break;
            case "grammar": et.setHint("英文句子，检查语法"); break;
            case "quiz": et.setHint("单词，生成选择题"); break;
            default: et.setHint("输入单词或短语");
        }
    }

    private JSONArray buildHistory() {
        JSONArray hist = new JSONArray();
        for (String[] h : history) {
            try {
                hist.put(new JSONObject().put("role", h[0]).put("content", h[1]));
            } catch (Exception ignored) {
            }
        }
        return hist;
    }

    private void send() {
        String text = et.getText().toString().trim();
        if (text.isEmpty()) {
            toast("先输入内容");
            return;
        }
        if (!ensureLogin()) return;
        if (streaming) return;
        hideKeyboard();
        et.setText("");
        if (tvEmpty.getVisibility() == View.VISIBLE) tvEmpty.setVisibility(View.GONE);
        addBubble(text, false);
        request(text, mode);
    }

    // ------------------------------------------------------------ streaming
    private void request(final String text, final String usedMode) {
        lastText = text;
        lastMode = usedMode;
        lastWasImage = false;
        if (errorRow != null && errorRow.getParent() != null) {
            chat.removeView(errorRow);
            errorRow = null;
        }
        streaming = true;
        streamBuf.setLength(0);
        streamingTv = null;
        btnAsk.setText("停止");
        startThinking();

        stream = Api.aiStream(this, usedMode, text, "auto", buildHistory(), new Api.StreamCb() {
            @Override
            public void onDelta(String delta) {
                ui(() -> {
                    if (!streaming) return;
                    if (streamingTv == null) {
                        stopThinking();
                        streamingTv = addBubbleView("", true);
                    }
                    streamBuf.append(delta);
                    if (!renderScheduled) {
                        renderScheduled = true;
                        uiHandler.postDelayed(renderTask, 70);
                    }
                });
            }

            @Override
            public void onDone(String error) {
                ui(() -> finishStream(error, text));
            }
        });
    }

    private void finishStream(String error, String userText) {
        if (!streaming) return;
        streaming = false;
        stream = null;
        uiHandler.removeCallbacks(renderTask);
        renderScheduled = false;
        stopThinking();
        btnAsk.setText("发送");
        String full = streamBuf.toString();
        if (streamingTv != null) streamingTv.setText(Md.render(full));
        if (error == null && !full.isEmpty()) {
            history.add(new String[]{"user", userText});
            history.add(new String[]{"assistant", full});
        } else if (full.isEmpty()) {
            if (streamingTv != null && streamingTv.getParent() != null
                    && ((View) streamingTv.getParent()).getParent() == chat) {
                chat.removeView((View) streamingTv.getParent());
            }
            showError(error == null ? "AI 没有返回内容" : error);
        } else {
            showError(error == null ? "生成中断" : error);
        }
        streamingTv = null;
        streamBuf.setLength(0);
    }

    private void cancelCurrent() {
        if (!streaming) return;
        streaming = false;
        uiHandler.removeCallbacks(renderTask);
        renderScheduled = false;
        if (stream != null) {
            stream.cancel();
            stream = null;
        }
        stopThinking();
        btnAsk.setText("发送");
        String full = streamBuf.toString();
        if (streamingTv != null) {
            if (full.isEmpty()) {
                View row = (View) streamingTv.getParent();
                if (row != null && row.getParent() == chat) chat.removeView(row);
            } else {
                streamingTv.setText(Md.render(full + "\n\n…（已停止）"));
                history.add(new String[]{"user", lastText});
                history.add(new String[]{"assistant", full});
            }
        }
        streamingTv = null;
        streamBuf.setLength(0);
    }

    // ------------------------------------------------------------ photo
    private void capture() {
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, "zidian_" + System.currentTimeMillis() + ".jpg");
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            cameraUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (cameraUri == null) {
                toast("无法创建照片文件");
                return;
            }
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, cameraUri);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, REQ_CAMERA);
        } catch (android.content.ActivityNotFoundException e) {
            toast("设备没有相机，请用相册");
        } catch (Exception e) {
            toast("无法打开相机：" + e.getMessage());
        }
    }

    private void pickGallery() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "选择图片"), REQ_GALLERY);
        } catch (Exception e) {
            toast("没有可用的相册");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        Uri uri = null;
        if (req == REQ_CAMERA) uri = cameraUri;
        else if (req == REQ_GALLERY && data != null) uri = data.getData();
        if (uri == null) return;
        final Uri fu = uri;
        run(() -> {
            try {
                File out = prepareImage(fu);
                ui(() -> sendImage(out, et.getText().toString().trim()));
            } catch (Exception e) {
                ui(() -> toast("图片读取失败"));
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        super.onRequestPermissionsResult(req, p, r);
        if (req == REQ_PERM) {
            if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) capture();
            else toast("需要存储权限保存照片");
        }
    }

    private File prepareImage(Uri uri) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        int sample = 1;
        while (o.outWidth / sample > 900 || o.outHeight / sample > 900) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        Bitmap bmp;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            bmp = BitmapFactory.decodeStream(in, null, o2);
        }
        if (bmp == null) throw new Exception("decode");
        int max = Math.max(bmp.getWidth(), bmp.getHeight());
        if (max > 900) {
            float s = 900f / max;
            bmp = Bitmap.createScaledBitmap(bmp,
                    Math.round(bmp.getWidth() * s), Math.round(bmp.getHeight() * s), true);
        }
        File f = new File(getCacheDir(), "upload.jpg");
        try (FileOutputStream fos = new FileOutputStream(f)) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 82, fos);
        }
        return f;
    }

    private void sendImage(File f, String caption) {
        if (!ensureLogin()) return;
        if (streaming) {
            toast("正在处理上一条");
            return;
        }
        hideKeyboard();
        et.setText("");
        tvEmpty.setVisibility(View.GONE);
        addImageBubble(f, caption);
        requestImage(f, caption);
    }

    private void requestImage(final File f, final String caption) {
        lastImage = f;
        lastImageText = caption;
        lastWasImage = true;
        lastText = caption;
        lastMode = mode;
        if (errorRow != null && errorRow.getParent() != null) {
            chat.removeView(errorRow);
            errorRow = null;
        }
        streaming = true;
        btnAsk.setText("停止");
        startThinking();
        final String usedMode = mode;
        run(() -> {
            try {
                String resp = Api.aiImage(this, f, caption, usedMode);
                String result = new JSONObject(resp).optString("result", "");
                ui(() -> {
                    if (!streaming) return;
                    streaming = false;
                    stopThinking();
                    btnAsk.setText("发送");
                    if (result.isEmpty()) {
                        showError("AI 没有返回内容");
                        return;
                    }
                    addBubble(result, true);
                    history.add(new String[]{"user", caption.isEmpty() ? "（发送了一张图片）" : "（图片）" + caption});
                    history.add(new String[]{"assistant", result});
                });
            } catch (Exception e) {
                ui(() -> {
                    if (!streaming) return;
                    streaming = false;
                    stopThinking();
                    btnAsk.setText("发送");
                    showError(Api.friendly(e));
                });
            }
        });
    }

    private void addImageBubble(File f, String caption) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.END);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        row.setPadding(0, dp(4), 0, dp(4));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_bubble_ai);
        box.setPadding(dp(8), dp(8), dp(8), dp(8));

        Bitmap bmp = decodeSmall(f.getAbsolutePath(), 300);
        ImageView iv = new ImageView(this);
        int w = Math.min(dp(160), (int) (getResources().getDisplayMetrics().widthPixels * 0.62f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, LinearLayout.LayoutParams.WRAP_CONTENT);
        iv.setLayoutParams(lp);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageBitmap(bmp);
        box.addView(iv);

        if (caption != null && !caption.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText(caption);
            tv.setTextSize(14);
            tv.setTextColor(colorAttr(R.attr.textMain));
            tv.setPadding(0, dp(4), 0, 0);
            box.addView(tv);
        }
        row.addView(box);
        chat.addView(row);
        row.setAlpha(0f);
        row.setTranslationY(dp(8));
        row.animate().alpha(1f).translationY(0f).setDuration(200)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        scrollBottom();
    }

    private Bitmap decodeSmall(String path, int max) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        int sample = 1;
        while (o.outWidth / sample > max * 2 || o.outHeight / sample > max * 2) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        return BitmapFactory.decodeFile(path, o2);
    }

    // ------------------------------------------------------------ bubbles
    private void addBubble(String text, boolean ai) {
        addBubbleView(text, ai);
    }

    private TextView addBubbleView(String text, boolean ai) {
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
        tv.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.86f));
        if (ai) {
            tv.setText(Md.render(text));
            tv.setTextColor(colorAttr(R.attr.textMain));
            tv.setBackgroundResource(R.drawable.bg_bubble_ai);
            tv.setTextIsSelectable(true);
            tv.setOnLongClickListener(v -> {
                copyText(tv.getText().toString());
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
        return tv;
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
        tv.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.86f));
        tv.setOnClickListener(v -> {
            if (errorRow != null && errorRow.getParent() != null) chat.removeView(errorRow);
            errorRow = null;
            if (streaming) return;
            if (lastWasImage && lastImage != null && lastImage.exists()) requestImage(lastImage, lastImageText);
            else request(lastText, lastMode);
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
                if (seconds >= 10) sb.append("\n网络较慢，可点「停止」稍后再试。");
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
        cancelCurrent();
        stopThinking();
        history.clear();
        chat.removeAllViews();
        chat.addView(tvEmpty);
        tvEmpty.setVisibility(View.VISIBLE);
        btnAsk.setText("发送");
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
        streaming = false;
        if (stream != null) stream.cancel();
        uiHandler.removeCallbacksAndMessages(null);
        stopThinking();
        super.onDestroy();
    }
}
