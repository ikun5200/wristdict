package com.wristdict.app;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;

/** 极简 Markdown 渲染：**加粗**、*斜体*、`代码`、# 标题、- 列表、编号列表。 */
public class Md {

    public static CharSequence render(String src) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        if (src == null) return out;
        String[] lines = src.replace("\r", "").split("\n", -1);
        boolean first = true;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                if (!first) out.append("\n");
                first = false;
                continue;
            }
            if (!first) out.append("\n");
            first = false;

            if (line.startsWith("#")) {
                String body = line.replaceFirst("^#+\\s*", "");
                int st = out.length();
                inline(out, body);
                out.setSpan(new StyleSpan(Typeface.BOLD), st, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new RelativeSizeSpan(1.12f), st, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            if (line.matches("^[-*•]\\s+.*")) {
                out.append("• ");
                inline(out, line.replaceFirst("^[-*•]\\s+", ""));
                continue;
            }
            if (line.matches("^\\d+[.)、]\\s*.*")) {
                inline(out, line);
                continue;
            }
            inline(out, line);
        }
        return out;
    }

    private static void inline(SpannableStringBuilder out, String s) {
        int i = 0;
        while (i < s.length()) {
            if (s.startsWith("**", i)) {
                int end = s.indexOf("**", i + 2);
                if (end > i + 2) {
                    int st = out.length();
                    out.append(s, i + 2, end);
                    out.setSpan(new StyleSpan(Typeface.BOLD), st, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 2;
                    continue;
                }
            }
            if (s.charAt(i) == '`') {
                int end = s.indexOf('`', i + 1);
                if (end > i + 1) {
                    int st = out.length();
                    out.append(s, i + 1, end);
                    out.setSpan(new TypefaceSpan("monospace"), st, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new BackgroundColorSpan(0x332F3540), st, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1;
                    continue;
                }
            }
            if (s.charAt(i) == '*' && i + 1 < s.length() && s.charAt(i + 1) != '*') {
                int end = s.indexOf('*', i + 1);
                if (end > i + 1) {
                    int st = out.length();
                    out.append(s, i + 1, end);
                    out.setSpan(new StyleSpan(Typeface.ITALIC), st, out.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1;
                    continue;
                }
            }
            out.append(s.charAt(i));
            i++;
        }
    }
}
