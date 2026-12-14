package com.wristdict.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class WordbookActivity extends BaseActivity {

    private Db db;
    private ListView list;
    private TextView tvCount, tvEmpty;
    private final List<Db.Word> items = new ArrayList<>();
    private Adapter adapter;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_wordbook);
        db = new Db(this);
        list = findViewById(R.id.list);
        tvCount = findViewById(R.id.tvCount);
        tvEmpty = findViewById(R.id.tvEmpty);
        adapter = new Adapter();
        list.setAdapter(adapter);

        list.setOnItemClickListener((p, v, pos, id) -> {
            Intent i = new Intent(this, ResultActivity.class);
            i.putExtra("word", items.get(pos).word);
            startActivity(i);
        });
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("删除生词")
                    .setMessage(items.get(pos).word)
                    .setPositiveButton("删除", (d, w) -> {
                        db.remove(items.get(pos).word);
                        onResume();
                    })
                    .setNegativeButton("取消", null).show();
            return true;
        });
        findViewById(R.id.btnReview).setOnClickListener(v -> {
            if (db.dueCount() > 0) startActivity(new Intent(this, ReviewActivity.class));
            else toast("今天没有到期的词，休息一下");
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        run(() -> {
            List<Db.Word> w = db.words(false);
            int due = db.dueCount();
            ui(() -> {
                items.clear();
                items.addAll(w);
                adapter.notifyDataSetChanged();
                tvCount.setText(items.size() + " 个词 · " + due + " 个待复习");
                boolean empty = items.isEmpty();
                tvEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
                list.setVisibility(empty ? View.GONE : View.VISIBLE);
            });
        });
    }

    private class Adapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View convertView, ViewGroup parent) {
            View v = convertView != null ? convertView
                    : getLayoutInflater().inflate(R.layout.item_word, parent, false);
            Db.Word w = items.get(i);
            ((TextView) v.findViewById(R.id.tvWord)).setText(w.word);
            TextView t = v.findViewById(R.id.tvTrans);
            t.setText(w.trans == null ? "" : w.trans.replace("\n", " "));
            TextView due = v.findViewById(R.id.tvDue);
            long now = System.currentTimeMillis();
            if (w.due <= now) {
                due.setText("待复习");
                due.setTextColor(0xFFF0B429);
            } else {
                long days = (w.due - now + Db.DAY - 1) / Db.DAY;
                due.setText(days + " 天后复习");
                due.setTextColor(0xFF98A2B0);
            }
            return v;
        }
    }
}
