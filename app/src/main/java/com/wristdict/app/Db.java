package com.wristdict.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public class Db {

    public static final long DAY = 86400000L;
    private static final long[] INTERVALS = {0, 1, 2, 4, 7, 15, 30, 60};
    private final Context ctx;

    public Db(Context c) {
        ctx = c.getApplicationContext();
    }

    public static String norm(String w) {
        return (w == null ? "" : w.toLowerCase()).replaceAll("[^a-z0-9]+", "");
    }

    private File dictFile() {
        return new File(ctx.getFilesDir(), "dict.db");
    }

    public void ensureDict() {
        if (dictFile().exists()) return;
        try (InputStream in = ctx.getAssets().open("mini.db");
             FileOutputStream out = new FileOutputStream(dictFile())) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (Exception ignored) {
        }
    }

    public void replaceDict(File newDb) {
        File target = dictFile();
        File old = new File(ctx.getFilesDir(), "dict.old");
        if (old.exists()) old.delete();
        if (target.exists()) target.renameTo(old);
        if (!newDb.renameTo(target)) {
            try {
                java.nio.file.Files.copy(newDb.toPath(), target.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception ignored) {
            }
        }
        if (old.exists()) old.delete();
    }

    private SQLiteDatabase openDict() {
        ensureDict();
        return SQLiteDatabase.openDatabase(dictFile().getPath(), null,
                SQLiteDatabase.OPEN_READONLY);
    }

    public static class Entry {
        public String word = "", phonetic = "", translation = "", definition = "",
                cefr = "", pos = "", tag = "", exchange = "";
        public int collins, oxford, frq, bnc;
    }

    private static Entry read(Cursor c) {
        Entry e = new Entry();
        e.word = c.getString(0);
        e.phonetic = s(c, 1);
        e.translation = s(c, 2);
        e.definition = s(c, 3);
        e.cefr = s(c, 4);
        e.pos = s(c, 5);
        e.collins = c.getInt(6);
        e.oxford = c.getInt(7);
        e.frq = c.getInt(8);
        e.bnc = c.getInt(9);
        e.tag = s(c, 10);
        e.exchange = s(c, 11);
        return e;
    }

    private static String s(Cursor c, int i) {
        String v = c.getString(i);
        return v == null ? "" : v;
    }

    public Entry lookup(String word) {
        if (word == null || word.trim().isEmpty()) return null;
        SQLiteDatabase db = openDict();
        try (Cursor c = db.rawQuery(
                "SELECT word,phonetic,translation,definition,cefr,pos,collins,oxford,frq,bnc,tag,exchange "
                        + "FROM entry WHERE word_lc=? LIMIT 3", new String[]{norm(word)})) {
            if (c.moveToFirst()) return read(c);
        } finally {
            db.close();
        }
        return null;
    }

    public List<String> suggest(String q, int limit) {
        String key = norm(q);
        if (key.isEmpty()) return new ArrayList<>();
        List<String> out = new ArrayList<>();
        SQLiteDatabase db = openDict();
        try (Cursor c = db.rawQuery(
                "SELECT DISTINCT word FROM entry WHERE word_lc LIKE ? "
                        + "ORDER BY CASE WHEN frq>0 THEN frq ELSE 999999 END LIMIT ?",
                new String[]{key + "%", String.valueOf(limit)})) {
            while (c.moveToNext()) out.add(c.getString(0));
        } finally {
            db.close();
        }
        return out;
    }

    public List<String[]> examples(String word) {
        List<String[]> out = new ArrayList<>();
        SQLiteDatabase db = openDict();
        try (Cursor c = db.rawQuery(
                "SELECT e.ex_en,e.ex_zh,e.def_en,e.def_zh FROM example e "
                        + "JOIN entry d ON d.id=e.entry_id WHERE d.word_lc=? LIMIT 6",
                new String[]{norm(word)})) {
            while (c.moveToNext()) out.add(new String[]{s(c, 0), s(c, 1), s(c, 2), s(c, 3)});
        } catch (Exception ignored) {
        } finally {
            db.close();
        }
        return out;
    }

    public Entry dailyWord(int offset) {
        SQLiteDatabase db = openDict();
        try (Cursor c = db.rawQuery(
                "SELECT word,phonetic,translation,definition,cefr,pos,collins,oxford,frq,bnc,tag,exchange "
                        + "FROM entry WHERE oxford=1 ORDER BY word LIMIT 1 OFFSET ?",
                new String[]{String.valueOf(offset)})) {
            if (c.moveToFirst()) return read(c);
        } finally {
            db.close();
        }
        return null;
    }

    // ------------------------------------------------------------ user db
    private static class UserDb extends SQLiteOpenHelper {
        UserDb(Context c) {
            super(c, "user.db", null, 2);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE wordbook(word TEXT PRIMARY KEY, trans TEXT, added_at INTEGER,"
                    + " box INTEGER DEFAULT 0, due INTEGER, reps INTEGER DEFAULT 0, lapses INTEGER DEFAULT 0)");
            db.execSQL("CREATE TABLE history(word TEXT PRIMARY KEY, ts INTEGER)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int o, int n) {
            if (o < 2) db.execSQL("CREATE TABLE IF NOT EXISTS history(word TEXT PRIMARY KEY, ts INTEGER)");
        }
    }

    private UserDb udb() {
        return new UserDb(ctx);
    }

    public boolean isSaved(String word) {
        SQLiteDatabase db = udb().getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT 1 FROM wordbook WHERE word=?", new String[]{word})) {
            return c.moveToFirst();
        } finally {
            db.close();
        }
    }

    public void save(String word, String trans) {
        SQLiteDatabase db = udb().getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("word", word);
        v.put("trans", trans);
        v.put("added_at", System.currentTimeMillis());
        v.put("due", System.currentTimeMillis());
        db.insertWithOnConflict("wordbook", null, v, SQLiteDatabase.CONFLICT_IGNORE);
        db.close();
    }

    public void remove(String word) {
        SQLiteDatabase db = udb().getWritableDatabase();
        db.delete("wordbook", "word=?", new String[]{word});
        db.close();
    }

    public int count() {
        SQLiteDatabase db = udb().getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT count(*) FROM wordbook", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            db.close();
        }
    }

    public int dueCount() {
        SQLiteDatabase db = udb().getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT count(*) FROM wordbook WHERE due<=?",
                new String[]{String.valueOf(System.currentTimeMillis())})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            db.close();
        }
    }

    public static class Word {
        public String word = "", trans = "";
        public int box;
        public long due;
    }

    public List<Word> words(boolean dueOnly) {
        List<Word> out = new ArrayList<>();
        SQLiteDatabase db = udb().getReadableDatabase();
        String where = dueOnly ? " WHERE due<=?" : "";
        String[] args = dueOnly ? new String[]{String.valueOf(System.currentTimeMillis())} : null;
        try (Cursor c = db.rawQuery("SELECT word,trans,box,due FROM wordbook" + where
                + " ORDER BY due, word", args)) {
            while (c.moveToNext()) {
                Word w = new Word();
                w.word = s(c, 0);
                w.trans = s(c, 1);
                w.box = c.getInt(2);
                w.due = c.getLong(3);
                out.add(w);
            }
        } finally {
            db.close();
        }
        return out;
    }

    public void review(String word, int quality) {
        SQLiteDatabase db = udb().getWritableDatabase();
        try (Cursor c = db.rawQuery("SELECT box,lapses FROM wordbook WHERE word=?", new String[]{word})) {
            if (!c.moveToFirst()) return;
            int box = c.getInt(0);
            int lapses = c.getInt(1);
            long now = System.currentTimeMillis();
            long due;
            if (quality < 3) {
                box = 0;
                lapses++;
                due = now + 10 * 60 * 1000L;
            } else if (quality == 3) {
                due = now + Math.max(1, INTERVALS[Math.min(box, INTERVALS.length - 1)] / 2) * DAY;
            } else {
                box = Math.min(INTERVALS.length - 1, box + 1);
                due = now + INTERVALS[box] * DAY;
            }
            ContentValues v = new ContentValues();
            v.put("box", box);
            v.put("due", due);
            v.put("reps", 1);
            v.put("lapses", lapses);
            db.update("wordbook", v, "word=?", new String[]{word});
        } finally {
            db.close();
        }
    }

    public static class CnEntry {
        public String word = "", trad = "", pinyin = "", defs = "";
    }

    public CnEntry lookupCn(String word) {
        File f = new File(ctx.getFilesDir(), "cedict.db");
        if (!f.exists() || word == null || word.trim().isEmpty()) return null;
        SQLiteDatabase db = SQLiteDatabase.openDatabase(f.getPath(), null,
                SQLiteDatabase.OPEN_READONLY);
        try (Cursor c = db.rawQuery(
                "SELECT simp,trad,pinyin,defs FROM cedict WHERE simp=? OR trad=? LIMIT 1",
                new String[]{word.trim(), word.trim()})) {
            if (c.moveToFirst()) {
                CnEntry e = new CnEntry();
                e.word = s(c, 0);
                e.trad = s(c, 1);
                e.pinyin = s(c, 2);
                e.defs = s(c, 3);
                return e;
            }
        } catch (Exception ignored) {
        } finally {
            db.close();
        }
        return null;
    }

    public void importWord(String word, String trans, int box, long due) {
        if (word == null || word.trim().isEmpty()) return;
        SQLiteDatabase db = udb().getWritableDatabase();
        try (Cursor c = db.rawQuery("SELECT box FROM wordbook WHERE word=?", new String[]{word})) {
            if (c.moveToFirst()) {
                if (box > c.getInt(0)) {
                    ContentValues v = new ContentValues();
                    v.put("box", box);
                    v.put("due", due);
                    db.update("wordbook", v, "word=?", new String[]{word});
                }
            } else {
                ContentValues v = new ContentValues();
                v.put("word", word);
                v.put("trans", trans);
                v.put("added_at", System.currentTimeMillis());
                v.put("box", box);
                v.put("due", due);
                db.insertWithOnConflict("wordbook", null, v, SQLiteDatabase.CONFLICT_IGNORE);
            }
        } finally {
            db.close();
        }
    }

    public void addHistory(String word) {
        if (word == null || word.trim().isEmpty()) return;
        SQLiteDatabase db = udb().getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("word", word.trim());
        v.put("ts", System.currentTimeMillis());
        db.insertWithOnConflict("history", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        db.execSQL("DELETE FROM history WHERE word NOT IN "
                + "(SELECT word FROM history ORDER BY ts DESC LIMIT 50)");
        db.close();
    }

    public List<String> recent(int limit) {
        List<String> out = new ArrayList<>();
        SQLiteDatabase db = udb().getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT word FROM history ORDER BY ts DESC LIMIT ?",
                new String[]{String.valueOf(limit)})) {
            while (c.moveToNext()) out.add(c.getString(0));
        } finally {
            db.close();
        }
        return out;
    }

    public String exportJson() {
        List<Word> list = words(false);
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < list.size(); i++) {
            Word w = list.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"w\":\"").append(escape(w.word)).append("\",\"t\":\"")
                    .append(escape(w.trans)).append("\",\"b\":").append(w.box)
                    .append(",\"d\":").append(w.due).append('}');
        }
        return sb.append(']').toString();
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
