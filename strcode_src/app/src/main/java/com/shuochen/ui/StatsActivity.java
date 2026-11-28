package com.shuochen.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.shuochen.R;
import com.shuochen.local.LocalStore;
import com.shuochen.util.T;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 数据统计页：token 用量仪表盘。
 * 浅灰底 + 白色圆角卡片；概览 KPI / 每日 token 柱状图 / 近日折线图 / 历史 / Token 构成环形图 / 缓存 / 速度样本。
 * 全代码构建（无 xml），纯数据展示，无动效。
 */
public class StatsActivity extends AppCompatActivity {

    // 宿主上下文与关闭动作：手机端=自身/finish，平板弹窗端=MainActivity/dismiss
    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    // 颜色全部取自资源（values / values-night 双份），自动跟随深色模式
    private int BG, CARD, SUB_BG, TXT_PRIMARY, TXT_SECONDARY, DOT_EMPTY;
    private int BAR_START, BAR_END, LINE_COLOR, LINE_FILL;
    private int DONUT_IN, DONUT_OUT, DONUT_REASON;

    private void loadColors() {
        BG = ContextCompat.getColor(ctx, R.color.stats_bg);
        CARD = ContextCompat.getColor(ctx, R.color.stats_card);
        SUB_BG = ContextCompat.getColor(ctx, R.color.stats_sub);
        DOT_EMPTY = ContextCompat.getColor(ctx, R.color.stats_dot);
        TXT_PRIMARY = ContextCompat.getColor(ctx, R.color.text_primary);
        TXT_SECONDARY = ContextCompat.getColor(ctx, R.color.text_secondary);
        BAR_START = ContextCompat.getColor(ctx, R.color.stats_bar_start);
        BAR_END = ContextCompat.getColor(ctx, R.color.stats_bar_end);
        LINE_COLOR = ContextCompat.getColor(ctx, R.color.stats_line);
        LINE_FILL = ContextCompat.getColor(ctx, R.color.stats_line_fill);
        DONUT_IN = ContextCompat.getColor(ctx, R.color.stats_donut_in);
        DONUT_OUT = ContextCompat.getColor(ctx, R.color.stats_donut_out);
        DONUT_REASON = ContextCompat.getColor(ctx, R.color.stats_donut_reason);
    }

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadColors();
        setContentView(buildView());
    }

    public static View buildDialog(final android.app.Activity host, final Runnable onClose) {
        StatsActivity p = new StatsActivity();
        p.ctx = host;
        p.closeAction = onClose;
        p.loadColors();
        return p.buildView();
    }

    public View buildView() {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setBackgroundColor(BG);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(28));
        sv.addView(root);

        // 顶部：返回箭头 + 居中标题
        root.addView(buildHeader());

        LocalStore.StatsSnapshot s = LocalStore.get(ctx).statsSnapshot(7);

        // ---- 概览：2x2 KPI ----
        LinearLayout overview = buildCard();
        addSectionTitle(overview, T.get(ctx, "stats_overview"));
        LinearLayout row1 = new LinearLayout(ctx);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(kpiCell(formatToken(s.totalTokens), T.get(ctx, "stats_total_token")), kpiLp());
        row1.addView(kpiCell(String.valueOf(s.sessions), T.get(ctx, "stats_sessions")), kpiLp());
        overview.addView(row1, rowLp(dp(10)));
        LinearLayout row2 = new LinearLayout(ctx);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(kpiCell(formatSpeed(s.avgSpeed), T.get(ctx, "stats_avg_speed")), kpiLp());
        row2.addView(kpiCell(formatLatency(s.avgLatency), T.get(ctx, "stats_avg_latency")), kpiLp());
        overview.addView(row2, rowLp(dp(10)));
        root.addView(overview, cardLp());

        // ---- 每日 token 用量（近7天柱状图） ----
        LinearLayout daily = buildCard();
        LinearLayout titleRow1 = sectionTitleRow(T.get(ctx, "stats_daily_token"), T.get(ctx, "stats_daily_7"));
        daily.addView(titleRow1);
        daily.addView(new BarChartView(ctx, s.daily7, true, false), chartLp());
        root.addView(daily, cardLp());

        // ---- 近日 token 用量（近14天折线图） ----
        LinearLayout recent = buildCard();
        LinearLayout titleRow2 = sectionTitleRow(T.get(ctx, "stats_recent_token"), T.get(ctx, "stats_recent_14"));
        recent.addView(titleRow2);
        recent.addView(new LineChartView(ctx, s.daily14, LINE_COLOR, LINE_FILL));
        root.addView(recent, cardLp());

        // ---- 历史 token 用量 ----
        LinearLayout history = buildCard();
        addSectionTitle(history, T.get(ctx, "stats_history_token"));
        addHistoryRow(history, T.get(ctx, "stats_peak_day"), formatDay(s.peakDay) + " · " + formatToken(s.peakTokens));
        addHistoryRow(history, T.get(ctx, "stats_max_round"), formatToken(s.maxRoundTokens));
        addHistoryRow(history, T.get(ctx, "stats_recorded_rounds"), String.valueOf(s.recordedRounds));
        root.addView(history, cardLp());

        // ---- Token 构成：环形图 + 图例 ----
        LinearLayout comp = buildCard();
        addSectionTitle(comp, T.get(ctx, "stats_composition"));
        LinearLayout compRow = new LinearLayout(ctx);
        compRow.setOrientation(LinearLayout.HORIZONTAL);
        compRow.setGravity(Gravity.CENTER_VERTICAL);
        DonutView donut = new DonutView(ctx, new long[]{s.totalInput, s.totalOutput, s.totalReasoning});
        compRow.addView(donut, new LinearLayout.LayoutParams(dp(120), dp(120)));
        LinearLayout legendCol = new LinearLayout(ctx);
        legendCol.setOrientation(LinearLayout.VERTICAL);
        legendCol.setGravity(Gravity.CENTER_VERTICAL);
        legendCol.addView(legendRow(T.get(ctx, "stats_input"), formatToken(s.totalInput), DONUT_IN));
        legendCol.addView(legendRow(T.get(ctx, "stats_output"), formatToken(s.totalOutput), DONUT_OUT));
        legendCol.addView(legendRow(T.get(ctx, "stats_reasoning"), formatToken(s.totalReasoning), DONUT_REASON));
        compRow.addView(legendCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        comp.addView(compRow, rowLp(dp(10)));
        root.addView(comp, cardLp());

        // ---- 缓存 token ----
        LinearLayout cache = buildCard();
        addSectionTitle(cache, T.get(ctx, "stats_cache_token"));
        addHistoryRow(cache, T.get(ctx, "stats_cache_read"), formatToken(s.totalCacheRead));
        addHistoryRow(cache, T.get(ctx, "stats_cache_write"), formatToken(s.totalCacheWrite));
        root.addView(cache, cardLp());

        // ---- 速度（最近速度样本柱状图） ----
        LinearLayout speed = buildCard();
        LinearLayout titleRow3 = sectionTitleRow(T.get(ctx, "stats_speed"), T.get(ctx, "stats_speed_sample"));
        speed.addView(titleRow3);
        speed.addView(new BarChartView(ctx, s.speedSamples, true, true), chartLp());
        root.addView(speed, cardLp());

        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
    }

    // ==================== 通用组件 ====================

    private LinearLayout buildHeader() {
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(6), 0, dp(6));

        ImageButton back = new ImageButton(ctx);
        back.setImageResource(R.drawable.ic_back);
        back.setBackground(ContextCompat.getDrawable(ctx, R.drawable.icon_bg_solid));
        back.setOnClickListener(v -> closeAction.run());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(40), dp(40));
        header.addView(back, blp);

        LinearLayout center = new LinearLayout(ctx);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);

        TextView titleTv = new TextView(ctx);
        titleTv.setText(T.get(ctx, "settings_stats"));
        titleTv.setTextColor(TXT_PRIMARY);
        titleTv.setTextSize(18);
        titleTv.setTypeface(null, Typeface.BOLD);
        center.addView(titleTv);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.setMargins(dp(8), 0, dp(8), 0);
        header.addView(center, clp);

        // 占位保持标题真正居中
        TextView spacer = new TextView(ctx);
        spacer.setWidth(dp(40));
        header.addView(spacer);
        return header;
    }

    private LinearLayout buildCard() {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(16));
        card.setBackground(bg);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        return card;
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        return lp;
    }

    private LinearLayout.LayoutParams rowLp(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = top;
        return lp;
    }

    private LinearLayout.LayoutParams kpiLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(4);
        lp.rightMargin = dp(4);
        return lp;
    }

    private LinearLayout.LayoutParams chartLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(150));
        lp.topMargin = dp(8);
        return lp;
    }

    private void addSectionTitle(LinearLayout parent, String title) {
        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextColor(TXT_PRIMARY);
        tv.setTextSize(15);
        tv.setTypeface(null, Typeface.BOLD);
        parent.addView(tv);
    }

    private LinearLayout sectionTitleRow(String title, String sub) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextColor(TXT_PRIMARY);
        tv.setTextSize(15);
        tv.setTypeface(null, Typeface.BOLD);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView st = new TextView(ctx);
        st.setText(sub);
        st.setTextColor(TXT_SECONDARY);
        st.setTextSize(12);
        row.addView(st);
        return row;
    }

    /** 概览网格单元：数值在上、标签在下，浅灰小块 */
    private LinearLayout kpiCell(String value, String label) {
        LinearLayout cell = new LinearLayout(ctx);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SUB_BG);
        bg.setCornerRadius(dp(12));
        cell.setBackground(bg);
        cell.setPadding(dp(8), dp(12), dp(8), dp(10));

        TextView vv = new TextView(ctx);
        vv.setText(value);
        vv.setTextColor(TXT_PRIMARY);
        vv.setTextSize(16);
        vv.setTypeface(null, Typeface.BOLD);
        vv.setGravity(Gravity.CENTER);
        cell.addView(vv);

        TextView lv = new TextView(ctx);
        lv.setText(label);
        lv.setTextColor(TXT_SECONDARY);
        lv.setTextSize(12);
        lv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(4);
        cell.addView(lv, llp);
        return cell;
    }

    /** 历史/缓存行：灰底小块，键左值右 */
    private void addHistoryRow(LinearLayout parent, String label, String value) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SUB_BG);
        bg.setCornerRadius(dp(12));
        row.setBackground(bg);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        lp.bottomMargin = dp(6);
        parent.addView(row, lp);

        TextView lv = new TextView(ctx);
        lv.setText(label);
        lv.setTextColor(TXT_SECONDARY);
        lv.setTextSize(14);
        row.addView(lv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView vv = new TextView(ctx);
        vv.setText(value);
        vv.setTextColor(TXT_PRIMARY);
        vv.setTextSize(14);
        vv.setTypeface(null, Typeface.BOLD);
        row.addView(vv);
    }

    private LinearLayout legendRow(String label, String value, int color) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.LEFT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        lp.bottomMargin = dp(8);
        col.setLayoutParams(lp);

        LinearLayout dotRow = new LinearLayout(ctx);
        dotRow.setOrientation(LinearLayout.HORIZONTAL);
        dotRow.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(ctx);
        GradientDrawable dg = new GradientDrawable();
        dg.setColor(color);
        dg.setShape(GradientDrawable.OVAL);
        dot.setBackground(dg);
        dotRow.addView(dot, new LinearLayout.LayoutParams(dp(10), dp(10)));
        TextView lt = new TextView(ctx);
        lt.setText(label);
        lt.setTextColor(TXT_SECONDARY);
        lt.setTextSize(13);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.leftMargin = dp(6);
        dotRow.addView(lt, llp);
        col.addView(dotRow);

        TextView vv = new TextView(ctx);
        vv.setText(value);
        vv.setTextColor(TXT_PRIMARY);
        vv.setTextSize(16);
        vv.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = dp(4);
        vlp.leftMargin = dp(16);
        col.addView(vv, vlp);
        return col;
    }

    // ==================== 数字格式化 ====================

    /** 130800 -> 130.8K */
    private String formatToken(long v) {
        if (v < 1000) return String.valueOf(v);
        if (v < 1000000) {
            double k = v / 1000.0;
            if (k >= 100) return Math.round(k) + "K";
            return String.format(Locale.getDefault(), "%.1fK", k);
        }
        double m = v / 1000000.0;
        return String.format(Locale.getDefault(), "%.1fM", m);
    }

    /** 速度 tok/s */
    private String formatSpeed(double tokPerSec) {
        if (tokPerSec <= 0) return "0";
        return String.format(Locale.getDefault(), "%.1f tok/s", tokPerSec);
    }

    private String formatLatency(double sec) {
        if (sec <= 0) return "0s";
        return String.format(Locale.getDefault(), "%.2fs", sec);
    }

    private String formatDay(long ts) {
        if (ts <= 0) return "--";
        return new SimpleDateFormat("M/d", Locale.getDefault()).format(new Date(ts));
    }

    private String formatDayShort(long ts) {
        return new SimpleDateFormat("d", Locale.getDefault()).format(new Date(ts));
    }

    private String formatDayShort2(long ts) {
        return new SimpleDateFormat("M/d", Locale.getDefault()).format(new Date(ts));
    }

    // ==================== 柱状图（支持渐变/纯色、数值标签） ====================

    private class BarChartView extends View {
        private final List<long[]> data;   // {ts, value}
        private final boolean gradient;
        private final boolean showValue;
        private final boolean speedMode;   // 底部用 M/d 日期标签

        BarChartView(Context c, List<long[]> data, boolean showValue, boolean speedMode) {
            this(c, data, true, showValue, speedMode);
        }

        BarChartView(Context c, List<long[]> data, boolean gradient, boolean showValue, boolean speedMode) {
            super(c);
            this.data = data;
            this.gradient = gradient;
            this.showValue = showValue;
            this.speedMode = speedMode;
            setMinimumHeight(dp(150));
        }

        @Override protected void onMeasure(int w, int h) {
            int width = MeasureSpec.getSize(w);
            setMeasuredDimension(width, dp(150));
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (data == null || data.isEmpty()) return;
            long max = 0;
            for (long[] d : data) max = Math.max(max, d[1]);
            if (max <= 0) {
                drawDotsEmpty(canvas);
                return;
            }
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            int n = data.size();
            float w = getWidth();
            float h = getHeight() - dp(38);
            float slot = w / n;
            float barW = Math.min(dp(22), slot * 0.5f);

            Paint valP = new Paint(Paint.ANTI_ALIAS_FLAG);
            valP.setColor(TXT_SECONDARY);
            valP.setTextSize(dp(10));
            valP.setTextAlign(Paint.Align.CENTER);
            Paint lblP = new Paint(Paint.ANTI_ALIAS_FLAG);
            lblP.setColor(TXT_SECONDARY);
            lblP.setTextSize(dp(10));
            lblP.setTextAlign(Paint.Align.CENTER);

            for (int i = 0; i < n; i++) {
                long v = data.get(i)[1];
                float bh = max == 0 ? 0 : h * ((float) v / max);
                float cx = slot * i + slot / 2;
                float top = h - bh + dp(10);
                RectF r = new RectF(cx - barW / 2, top, cx + barW / 2, h + dp(10));
                if (gradient) {
                    p.setShader(new LinearGradient(0, top, 0, h + dp(10), BAR_START, BAR_END, Shader.TileMode.CLAMP));
                } else {
                    p.setColor(BAR_END);
                }
                canvas.drawRoundRect(r, dp(5), dp(5), p);
                p.setShader(null);
                if (v > 0 && showValue) {
                    canvas.drawText(formatToken(v), cx, top - dp(4), valP);
                }
                long ts = data.get(i)[0];
                canvas.drawText(speedMode ? formatDayShort2(ts) : formatDayShort(ts),
                        cx, h + dp(30), lblP);
            }
        }

        private void drawDotsEmpty(Canvas canvas) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(DOT_EMPTY);
            int n = data.size();
            float slot = getWidth() / n;
            float cy = getHeight() / 2f;
            for (int i = 0; i < n; i++) {
                canvas.drawCircle(slot * i + slot / 2, cy, dp(3), p);
            }
        }
    }

    // ==================== 折线图 ====================

    private class LineChartView extends View {
        private final List<long[]> data;
        private final int lineColor;
        private final int fillColor;

        LineChartView(Context c, List<long[]> data, int lineColor, int fillColor) {
            super(c);
            this.data = data;
            this.lineColor = lineColor;
            this.fillColor = fillColor;
            setMinimumHeight(dp(150));
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), dp(150));
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (data == null || data.size() < 2) return;
            long max = 0;
            for (long[] d : data) max = Math.max(max, d[1]);
            if (max <= 0) {
                drawDots(canvas);
                return;
            }
            float w = getWidth();
            float h = getHeight() - dp(38);
            float padY = dp(14);
            float slot = w / (data.size() - 1f);
            int n = data.size();
            float[] xs = new float[n];
            float[] ys = new float[n];
            for (int i = 0; i < n; i++) {
                xs[i] = i * slot;
                ys[i] = padY + (h - dp(10)) * (1 - (float) data.get(i)[1] / max);
            }
            Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            line.setColor(lineColor);
            line.setStrokeWidth(dp(2));
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            // 简化折线：跳过 0 段不连线（0 值断裂）
            for (int i = 0; i < n - 1; i++) {
                if (data.get(i)[1] > 0 && data.get(i + 1)[1] > 0) {
                    canvas.drawLine(xs[i], ys[i], xs[i + 1], ys[i + 1], line);
                }
            }
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(lineColor);
            for (int i = 0; i < n; i++) {
                if (data.get(i)[1] <= 0) continue;
                canvas.drawCircle(xs[i], ys[i], dp(3), dot);
            }
            Paint lblP = new Paint(Paint.ANTI_ALIAS_FLAG);
            lblP.setColor(TXT_SECONDARY);
            lblP.setTextSize(dp(10));
            lblP.setTextAlign(Paint.Align.CENTER);
            int[] idx = {0, n % 3 == 0 ? n / 3 : n / 4, n / 2, n - n / 4 - 1, n - 1};
            for (int i : idx) {
                if (i < 0 || i >= n) continue;
                canvas.drawText(formatDayShort(data.get(i)[0]), xs[i], getHeight() - dp(14), lblP);
            }
        }

        private void drawDots(Canvas canvas) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(DOT_EMPTY);
            float w = getWidth();
            int n = data.size();
            float slot = w / (n - 1f);
            float cy = getHeight() / 2f;
            for (int i = 0; i < n; i++) {
                canvas.drawCircle(i * slot, cy, dp(3), p);
            }
        }
    }

    // ==================== 环形图 ====================

    private class DonutView extends View {
        private final long[] values;
        private final int[] colors = {DONUT_IN, DONUT_OUT, DONUT_REASON};
        private final String[] labels = {"in", "out", "rea"};

        DonutView(Context c, long[] values) {
            super(c);
            this.values = values;
            setMinimumWidth(dp(120));
            setMinimumHeight(dp(120));
        }

        @Override protected void onMeasure(int w, int h) {
            int size = dp(120);
            setMeasuredDimension(size, size);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float radius = Math.min(getWidth(), getHeight()) / 2f - dp(12);
            RectF rect = new RectF(cx - radius, cy - radius, cx + radius, cy + radius);

            long total = 0;
            for (long v : values) total += v;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(16));
            if (total <= 0) {
                p.setColor(DOT_EMPTY);
                canvas.drawArc(rect, 0, 360, false, p);
                return;
            }
            float start = -90;
            for (int i = 0; i < values.length; i++) {
                if (values[i] <= 0) continue;
                float sweep = values[i] * 360f / total;
                p.setColor(colors[i % colors.length]);
                canvas.drawArc(rect, start, sweep, false, p);
                start += sweep;
            }
        }
    }
}