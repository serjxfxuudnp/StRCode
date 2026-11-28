package com.shuochen.util;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;

import androidx.core.content.res.ResourcesCompat;

import com.shuochen.R;

/**
 * 品牌名 "StRCode" 的分段字体：
 * - "StR"  使用 res/font/oz.ttf
 * - "Code" 使用 res/font/code.ttf（打字机字体）
 * minSdk 24 无法用系统 TypefaceSpan(Typeface)（API 28+），故自定义 Span。
 */
public final class BrandFont {
    private static Typeface codeCached;
    private static Typeface ozCached;

    private BrandFont() {}

    /** 加载并缓存 Code 字体；失败时降级为系统等宽字体 */
    public static Typeface codeTypeface(Context c) {
        if (codeCached == null) {
            try {
                codeCached = ResourcesCompat.getFont(c, R.font.code);
            } catch (Throwable t) {
                codeCached = Typeface.MONOSPACE;
            }
        }
        return codeCached;
    }

    /** 加载并缓存 StR 字体（oz.ttf）；失败时降级为系统默认字体 */
    public static Typeface ozTypeface(Context c) {
        if (ozCached == null) {
            try {
                ozCached = ResourcesCompat.getFont(c, R.font.oz);
            } catch (Throwable t) {
                ozCached = Typeface.DEFAULT;
            }
        }
        return ozCached;
    }

    /** 自定义 Span：仅替换字形，不改字号/颜色/渐变等其它绘制属性 */
    private static final class FontSpan extends MetricAffectingSpan {
        private final Typeface tf;

        FontSpan(Typeface tf) {
            this.tf = tf;
        }

        @Override
        public void updateDrawState(TextPaint tp) {
            tp.setTypeface(tf);
        }

        @Override
        public void updateMeasureState(TextPaint tp) {
            tp.setTypeface(tf);
        }
    }

    /**
     * 给文本中的 "StR" 挂 oz 字体、"Code" 挂 code 字体；二者都不存在则原样返回。
     * 用 Spannable 保证只影响对应片段，其余部分维持原有粗体/渐变。
     */
    public static CharSequence stylize(Context c, CharSequence text) {
        if (text == null) return text;
        String s = text.toString();
        int stR = s.indexOf("StR");
        int code = s.indexOf("Code");
        if (stR < 0 && code < 0) return text;
        SpannableStringBuilder b = new SpannableStringBuilder(text);
        if (stR >= 0) {
            b.setSpan(new FontSpan(ozTypeface(c)), stR, stR + 3,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (code >= 0) {
            b.setSpan(new FontSpan(codeTypeface(c)), code, code + 4,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }
}
