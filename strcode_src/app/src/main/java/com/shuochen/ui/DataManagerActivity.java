package com.shuochen.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.shuochen.R;
import com.shuochen.util.AppDialog;
import com.shuochen.util.DataStore;
import com.shuochen.util.DialogMode;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;
import com.shuochen.util.ToastUtil;
import com.shuochen.util.TopScrim;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据管理：缓存清理 / 聊天记录 / 文件，三分类多选删除。
 * 宿主无关：手机端全屏 Activity，平板端 buildDialog 铺进右侧 AI 对话区。
 */
public class DataManagerActivity extends AppCompatActivity {

    private Activity ctx = this;
    private Runnable closeAction = this::finish;
    private boolean dark;
    private LinearLayout root;
    private String page = "home";   // home | cache | chats | files

    /** true=铺满右侧内容区（平板），不加弹窗圆角描边 */
    private boolean asContent = false;

    /** 当前页条目（复用，避免重新扫描导致勾选态丢失） */
    private List<DataStore.CacheItem> cacheItems;
    private List<DataStore.Entry> listItems;
    private String listKind;
    /** 当前页所有勾选框，供全选直接更新 */
    private final List<CompoundButton> boxRefs = new ArrayList<>();

    private int dp(int v) { return Math.round(ctx.getResources().getDisplayMetrics().density * v); }
    private String str(int id) { return ctx.getString(id); }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dark = ThemeUtil.isDarkMode(ctx);
        setContentView(buildView());
    }

    public static View buildDialog(final Activity host, final Runnable onClose) {
        return buildDialog(host, onClose, false);
    }

    /** asContent=true：作为平板右侧内容页铺满，不加弹窗圆角描边 */
    public static View buildDialog(final Activity host, final Runnable onClose, boolean asContent) {
        DataManagerActivity p = new DataManagerActivity();
        p.ctx = host;
        p.closeAction = onClose;
        p.dark = ThemeUtil.isDarkMode(host);
        p.asContent = asContent;
        return p.buildView();
    }

    private View buildView() {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setBackgroundColor(ContextCompat.getColor(ctx, R.color.surface));
        if (DialogMode.isDialogMode(ctx) && !asContent) {
            GradientDrawable card = new GradientDrawable();
            card.setColor(ContextCompat.getColor(ctx, R.color.surface));
            card.setCornerRadius(dp(24));
            card.setStroke(dp(1), ContextCompat.getColor(ctx, R.color.border));
            sv.setBackground(card);
        }
        root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(24));
        sv.addView(root);
        showHome();
        TopScrim.apply(ctx, sv);
        return sv;
    }

    // ==================== 主页 ====================

    private void showHome() {
        page = "home";
        boxRefs.clear();
        root.removeAllViews();
        root.addView(header(str(R.string.data_manager_title)));

        TextView sub = new TextView(ctx);
        sub.setText(str(R.string.dm_subtitle));
        sub.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        sub.setTextSize(13);
        sub.setPadding(dp(2), 0, dp(2), dp(12));
        root.addView(sub);

        // 存储概览：一屏看尽缓存/聊天/文件统计
        root.addView(overviewCard());

        card(R.drawable.ic_dm_cache, R.string.dm_cache, R.string.dm_cache_desc,
                () -> showCache());
        card(R.drawable.ic_dm_chats, R.string.dm_chats, R.string.dm_chats_desc,
                () -> showList("chats"));
        card(R.drawable.ic_dm_files, R.string.dm_files, R.string.dm_files_desc,
                () -> showList("files"));
    }

    /** 顶部统计卡：可清理缓存、聊天会话、工作区文件，点击直达对应页 */
    private View overviewCard() {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(ContextCompat.getColor(ctx, R.color.surface_variant));
        bg.setStroke(dp(1), ContextCompat.getColor(ctx, R.color.border));
        box.setBackground(bg);
        box.setPadding(dp(14), dp(13), dp(14), dp(13));

        TextView title = new TextView(ctx);
        title.setText(str(R.string.dm_overview));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        title.setTextSize(12);
        box.addView(title);

        long cacheBytes = 0;
        List<DataStore.CacheItem> caches = DataStore.scanCaches(ctx);
        for (DataStore.CacheItem it : caches) cacheBytes += it.size;
        int chatCount = DataStore.scanConversations(ctx).size();
        List<DataStore.Entry> files = DataStore.scanFiles(ctx);
        long fileBytes = 0;
        for (DataStore.Entry e : files) fileBytes += e.size;

        LinearLayout stats = new LinearLayout(ctx);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setPadding(0, dp(10), 0, 0);
        statBlock(stats, DataStore.formatSize(cacheBytes), str(R.string.dm_cache),
                () -> showCache());
        statBlock(stats, String.valueOf(chatCount), str(R.string.dm_chats),
                () -> showList("chats"));
        statBlock(stats, DataStore.formatSize(fileBytes), str(R.string.dm_files),
                () -> showList("files"));
        box.addView(stats, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams lp = topLp(dp(4));
        box.setLayoutParams(lp);
        return box;
    }

    private void statBlock(LinearLayout parent, String value, String label, Runnable onClick) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setClickable(true);
        b.setOnClickListener(v -> onClick.run());
        TextView v = new TextView(ctx);
        v.setText(value);
        v.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
        v.setTextSize(17);
        v.setTypeface(null, Typeface.BOLD);
        v.setSingleLine(true);
        v.setGravity(Gravity.CENTER);
        b.addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView l = new TextView(ctx);
        l.setText(label);
        l.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        l.setTextSize(11);
        l.setSingleLine(true);
        l.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(2);
        b.addView(l, llp);
        parent.addView(b, weightLpNoMargin());
    }

    /** 主页功能卡 */
    private void card(int iconRes, int titleRes, int descRes, Runnable onClick) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setClickable(true);
        c.setFocusable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(ContextCompat.getColor(ctx, R.color.surface_variant));
        bg.setStroke(dp(1), ContextCompat.getColor(ctx, R.color.border));
        c.setBackground(bg);
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(9);
        c.setLayoutParams(lp);
        c.setOnClickListener(v -> onClick.run());

        ImageView icon = new ImageView(ctx);
        icon.setImageResource(iconRes);
        icon.setColorFilter(ContextCompat.getColor(ctx, R.color.primary));
        c.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(ctx);
        t.setText(str(titleRes));
        t.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        t.setTextSize(15);
        t.setTypeface(null, Typeface.BOLD);
        texts.addView(t);
        TextView d = new TextView(ctx);
        d.setText(str(descRes));
        d.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        d.setTextSize(12);
        texts.addView(d);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(14), 0, dp(8), 0);
        c.addView(texts, tlp);

        TextView arrow = new TextView(ctx);
        arrow.setText("›");
        arrow.setTextSize(22);
        arrow.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        c.addView(arrow, new LinearLayout.LayoutParams(dp(16), dp(24)));
        root.addView(c);
    }

    // ==================== 通用头部（返回=关闭；标题可回主页）====================

    private LinearLayout header(String title) {
        LinearLayout h = new LinearLayout(ctx);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(0, dp(2), 0, dp(10));
        ImageButton back = new ImageButton(ctx);
        back.setImageResource(R.drawable.ic_back);
        back.setBackground(ContextCompat.getDrawable(ctx, R.drawable.icon_bg_solid));
        // 返回一律关闭数据管理（回到对话/主界面），而不是退回主页
        back.setOnClickListener(v -> closeAction.run());
        h.addView(back);
        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        t.setTextSize(17);
        t.setTypeface(null, Typeface.BOLD);
        if (!"home".equals(page)) {
            // 子页点标题回到数据管理主页（返回箭头则是关闭）
            t.setOnClickListener(v -> showHome());
        }
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        h.addView(t, tlp);
        return h;
    }

    // ==================== 缓存清理 ====================

    private void showCache() {
        page = "cache";
        boxRefs.clear();
        root.removeAllViews();
        root.addView(header(str(R.string.dm_cache)));
        if (cacheItems == null) cacheItems = DataStore.scanCaches(ctx);
        final List<DataStore.CacheItem> items = cacheItems;

        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);

        if (items.isEmpty()) {
            emptyHint(list, str(R.string.dm_cache_empty));
            return;
        }

        final TextView selInfo = new TextView(ctx);
        selInfo.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        selInfo.setTextSize(12);

        for (DataStore.CacheItem it : items) {
            String detail = DataStore.formatSize(it.size)
                    + "  ·  " + str(R.string.dm_items_count).replace("%1$d", String.valueOf(it.dirs.length));
            list.addView(checkRow(it.name, detail, it.selected, (btn, checked) -> {
                it.selected = checked;
                updateSelInfo(selInfo, countSelectedCache(items));
            }));
        }
        root.addView(selInfo, topLp(dp(8)));
        selInfo.setText(str(R.string.dm_selected_count).replace("%1$d", String.valueOf(countSelectedCache(items))));

        LinearLayout actions = actionBar();
        final TextView[] allRef = new TextView[1];
        TextView all = actionBtn(str(R.string.dm_select_all), false, () -> {
            boolean select = countSelectedCache(items) != items.size();
            // 直接更新复选框，不重建页面（重建会重新扫描并清空勾选态）
            for (CompoundButton box : boxRefs) box.setChecked(select);
            allRef[0].setText(select ? str(R.string.dm_select_none) : str(R.string.dm_select_all));
        });
        allRef[0] = all;
        TextView del = actionBtn(str(R.string.dm_delete_selected), true, () -> {
            int cnt = countSelectedCache(items);
            if (cnt == 0) { ToastUtil.showText(ctx, "", str(R.string.dm_no_items)); return; }
            confirm(str(R.string.dm_confirm_delete).replace("%1$d", String.valueOf(cnt)), () -> {
                long freed = DataStore.clearCaches(items);
                ToastUtil.showText(ctx, "", str(R.string.dm_cache_cleared).replace("%1$s", DataStore.formatSize(freed)));
                cacheItems = null;
                showCache();
            });
        });
        actions.addView(all, weightLp());
        actions.addView(del, weightLp());
        root.addView(actions, topLp(dp(12)));
    }

    private int countSelectedCache(List<DataStore.CacheItem> items) {
        int n = 0;
        for (DataStore.CacheItem it : items) if (it.selected) n++;
        return n;
    }

    // ==================== 聊天记录 / 文件 通用多选列表 ====================

    private void showList(final String kind) {
        page = kind;
        boxRefs.clear();
        root.removeAllViews();
        root.addView(header(kind.equals("chats") ? str(R.string.dm_chats) : str(R.string.dm_files)));

        if (listItems == null || !kind.equals(listKind)) {
            listItems = kind.equals("chats")
                    ? DataStore.scanConversations(ctx) : DataStore.scanFiles(ctx);
            listKind = kind;
        }
        final List<DataStore.Entry> items = listItems;

        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);

        if (items.isEmpty()) {
            emptyHint(list, str(R.string.dm_no_items));
            return;
        }

        final TextView selInfo = new TextView(ctx);
        selInfo.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        selInfo.setTextSize(12);
        root.addView(selInfo, topLp(dp(8)));
        for (DataStore.Entry e : items) {
            list.addView(checkRow(e.name, e.detail, e.selected, (btn, checked) -> {
                e.selected = checked;
                updateSelInfo(selInfo, countSelected(items));
            }));
        }
        selInfo.setText(str(R.string.dm_selected_count).replace("%1$d", String.valueOf(countSelected(items))));

        LinearLayout actions = actionBar();
        TextView all = actionBtn(str(R.string.dm_select_all), false, () -> {
            boolean select = countSelected(items) != items.size();
            for (CompoundButton box : boxRefs) box.setChecked(select);
        });
        TextView del = actionBtn(str(R.string.dm_delete_selected), true, () -> {
            int cnt = countSelected(items);
            if (cnt == 0) { ToastUtil.showText(ctx, "", str(R.string.dm_no_items)); return; }
            confirm(str(R.string.dm_confirm_delete).replace("%1$d", String.valueOf(cnt)), () -> {
                int n = kind.equals("chats")
                        ? DataStore.deleteConversations(ctx, items)
                        : DataStore.deleteFiles(items);
                ToastUtil.showText(ctx, "", str(R.string.dm_deleted).replace("%1$d", String.valueOf(n)));
                listItems = null;
                showList(kind);
            });
        });
        actions.addView(all, weightLp());
        actions.addView(del, weightLp());
        root.addView(actions, topLp(dp(12)));

        // 清空全部
        TextView clear = new TextView(ctx);
        clear.setText(str(R.string.dm_clear_all));
        clear.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        clear.setTextSize(12.5f);
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(0, dp(12), 0, dp(4));
        clear.setOnClickListener(v -> confirm(str(R.string.dm_confirm_clear_all), () -> {
            int n = kind.equals("chats")
                    ? DataStore.clearAllConversations(ctx)
                    : deleteAllFiles(items);
            ToastUtil.showText(ctx, "", str(R.string.dm_deleted).replace("%1$d", String.valueOf(n)));
            listItems = null;
            showList(kind);
        }));
        root.addView(clear);
    }

    private int deleteAllFiles(List<DataStore.Entry> items) {
        for (DataStore.Entry e : items) e.selected = true;
        return DataStore.deleteFiles(items);
    }

    private int countSelected(List<DataStore.Entry> items) {
        int n = 0;
        for (DataStore.Entry e : items) if (e.selected) n++;
        return n;
    }

    private void updateSelInfo(TextView tv, int n) {
        tv.setText(str(R.string.dm_selected_count).replace("%1$d", String.valueOf(n)));
    }

    // ==================== UI 组件 ====================

    /** 多行勾选：自定义勾选框样式 + 点整行切换 */
    private LinearLayout checkRow(String name, String detail, boolean checked,
                                  CompoundButton.OnCheckedChangeListener cb) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(ContextCompat.getColor(ctx, R.color.surface_variant));
        bg.setStroke(dp(1), ContextCompat.getColor(ctx, R.color.border));
        row.setBackground(bg);
        row.setPadding(dp(12), dp(11), dp(8), dp(11));

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(ctx);
        t.setText(TextUtils.isEmpty(name) ? "-" : name);
        t.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        t.setTextSize(14);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(t);
        TextView d = new TextView(ctx);
        d.setText(TextUtils.isEmpty(detail) ? "" : detail);
        d.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        d.setTextSize(11.5f);
        d.setSingleLine(true);
        d.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(d);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        CheckBox box = new CheckBox(ctx);
        box.setButtonDrawable(ContextCompat.getDrawable(ctx, R.drawable.ic_checkbox_selector));
        box.setMinimumWidth(0);
        box.setMinWidth(0);
        box.setPadding(0, 0, dp(2), 0);
        box.setChecked(checked);
        box.setOnCheckedChangeListener(cb);
        boxRefs.add(box);
        row.addView(box, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout.LayoutParams lp = topLp(dp(8));
        row.setLayoutParams(lp);
        // 点整行切换勾选
        final CheckBox boxRef = box;
        row.setOnClickListener(v -> boxRef.setChecked(!boxRef.isChecked()));
        return row;
    }

    private LinearLayout actionBar() {
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        return bar;
    }

    private TextView actionBtn(String text, boolean primary, Runnable onClick) {
        TextView b = new TextView(ctx);
        b.setText(text);
        b.setTextSize(13.5f);
        b.setTypeface(null, Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), dp(11), dp(12), dp(11));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        if (primary) {
            bg.setColor(ContextCompat.getColor(ctx, R.color.primary));
            b.setTextColor(ContextCompat.getColor(ctx, R.color.on_primary));
        } else {
            bg.setColor(ContextCompat.getColor(ctx, R.color.surface_variant));
            bg.setStroke(dp(1), ContextCompat.getColor(ctx, R.color.border));
            b.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        }
        b.setBackground(bg);
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    private void emptyHint(LinearLayout parent, String text) {
        TextView e = new TextView(ctx);
        e.setText(text);
        e.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        e.setTextSize(13);
        e.setPadding(dp(6), dp(28), dp(6), dp(28));
        e.setGravity(Gravity.CENTER);
        parent.addView(e);
    }

    private LinearLayout.LayoutParams topLp(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = top;
        return lp;
    }

    private LinearLayout.LayoutParams weightLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(5), 0, dp(5), 0);
        return lp;
    }

    private LinearLayout.LayoutParams weightLpNoMargin() {
        return new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    /** App 统一风格确认框，不再使用系统原生 AlertDialog */
    private void confirm(String msg, final Runnable yes) {
        AppDialog.confirm(ctx, str(R.string.dm_confirm), msg,
                str(R.string.dm_cancel), str(R.string.dm_confirm), true, yes);
    }
}
