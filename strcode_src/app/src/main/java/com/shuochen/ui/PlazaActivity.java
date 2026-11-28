package com.shuochen.ui;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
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
import com.shuochen.util.PlazaStore;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;
import com.shuochen.util.ToastUtil;

import java.util.List;

/**
 * 技能广场 / 人格广场。Intent extra "type" = "persona" | "skill"。
 * 风格与设置内其它子页一致，宿主无关（手机全屏 / 平板弹窗共用）。
 */
public class PlazaActivity extends AppCompatActivity {

    public static final String EXTRA_TYPE = "type";

    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;
    private boolean dark;
    private String type = "persona";
    private LinearLayout root;
    private LinearLayout listBox;
    private List<PlazaStore.Item> items;
    /** true=铺满右侧内容区（平板），不加弹窗圆角描边 */
    private boolean asContent = false;

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        type = getIntent() != null && "skill".equals(getIntent().getStringExtra(EXTRA_TYPE))
                ? "skill" : "persona";
        dark = ThemeUtil.isDarkMode(ctx);
        setContentView(buildView());
        load();
    }

    public static View buildDialog(final android.app.Activity host, final String type, final Runnable onClose) {
        return buildDialog(host, type, onClose, false);
    }

    /** asContent=true：作为平板右侧内容页铺满，不加弹窗圆角描边 */
    public static View buildDialog(final android.app.Activity host, final String type,
                                   final Runnable onClose, boolean asContent) {
        PlazaActivity p = new PlazaActivity();
        p.ctx = host;
        p.closeAction = onClose;
        p.type = "skill".equals(type) ? "skill" : "persona";
        p.dark = ThemeUtil.isDarkMode(host);
        p.asContent = asContent;
        View v = p.buildView();
        p.load();
        return v;
    }

    public View buildView() {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setBackgroundColor(ContextCompat.getColor(ctx, R.color.surface));
        if (com.shuochen.util.DialogMode.isDialogMode(ctx) && !asContent) {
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

        // 顶部：返回 + 标题
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(4), 0, dp(10));
        ImageButton back = new ImageButton(ctx);
        back.setImageResource(R.drawable.ic_back);
        back.setBackground(ContextCompat.getDrawable(ctx, R.drawable.icon_bg_solid));
        back.setOnClickListener(v -> closeAction.run());
        header.addView(back);
        TextView title = new TextView(ctx);
        title.setText(T.get(ctx, "skill".equals(type) ? "plaza_skill_title" : "plaza_persona_title"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        root.addView(header);

        // 列表容器
        listBox = new LinearLayout(ctx);
        listBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(listBox, cardLp(4));

        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
    }

    private LinearLayout.LayoutParams cardLp(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(top);
        return lp;
    }

    private void load() {
        if (listBox == null) return;
        listBox.removeAllViews();
        TextView loading = new TextView(ctx);
        loading.setText(T.get(ctx, "plaza_loading"));
        loading.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        loading.setTextSize(13);
        loading.setPadding(dp(6), dp(20), dp(6), dp(20));
        listBox.addView(loading);

        PlazaStore.load(ctx, type, new PlazaStore.ListCb() {
            @Override public void onOk(List<PlazaStore.Item> data, boolean offline) {
                if (ctx == null || listBox == null) return;
                items = data;
                render();
            }
            @Override public void onErr(String msg) {
                if (ctx == null || listBox == null) return;
                listBox.removeAllViews();
                TextView e = new TextView(ctx);
                e.setText(T.get(ctx, "plaza_empty"));
                e.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
                e.setTextSize(13);
                e.setPadding(dp(6), dp(20), dp(6), dp(20));
                listBox.addView(e);
            }
        });
    }

    private void render() {
        listBox.removeAllViews();
        if (items == null || items.isEmpty()) {
            TextView e = new TextView(ctx);
            e.setText(T.get(ctx, "plaza_empty"));
            e.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
            e.setTextSize(13);
            e.setPadding(dp(6), dp(20), dp(6), dp(20));
            listBox.addView(e);
            return;
        }
        // 每两张卡片一排
        for (int i = 0; i < items.size(); i += 2) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setWeightSum(2f);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.topMargin = dp(10);
            row.setLayoutParams(rowLp);

            View left = itemCard(items.get(i));
            LinearLayout.LayoutParams lpL = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lpL.setMargins(0, 0, dp(5), 0);
            left.setLayoutParams(lpL);
            row.addView(left);

            if (i + 1 < items.size()) {
                View right = itemCard(items.get(i + 1));
                LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lpR.setMargins(dp(5), 0, 0, 0);
                right.setLayoutParams(lpR);
                row.addView(right);
            } else {
                // 奇数个：右侧放等高占位，保持左侧卡片仍为半宽
                View spacer = new View(ctx);
                row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
            }
            listBox.addView(row);
        }
    }

    private View itemCard(final PlazaStore.Item it) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(dark ? 0xB81F1A2E : 0x99FFFFFF);
        bg.setStroke(dp(1), dark ? 0xFF4A4A5A : 0xFFC6C6D2);
        card.setBackground(bg);
        card.setPadding(dp(13), dp(14), dp(13), dp(13));

        // 图标（emoji 放圆角底）
        TextView icon = new TextView(ctx);
        String emoji = it.icon == null || it.icon.isEmpty() ? "✨" : it.icon;
        icon.setText(emoji);
        icon.setTextSize(21);
        icon.setGravity(Gravity.CENTER);
        GradientDrawable ibg = new GradientDrawable();
        ibg.setCornerRadius(dp(13));
        ibg.setColor(ContextCompat.getColor(ctx, R.color.primary));
        icon.setBackground(ibg);
        card.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));

        // 名称
        TextView name = new TextView(ctx);
        name.setText(it.name);
        name.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        name.setTextSize(14.5f);
        name.setTypeface(null, Typeface.BOLD);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameLp.topMargin = dp(10);
        card.addView(name, nameLp);

        // 简介（固定两行，保证同排卡片等高）
        TextView d = new TextView(ctx);
        d.setText(it.desc == null ? "" : it.desc);
        d.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        d.setTextSize(12);
        d.setLineSpacing(dp(2), 1f);
        d.setLines(2);
        d.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = dp(5);
        card.addView(d, dLp);

        // 作者 · 版本
        TextView sub = new TextView(ctx);
        String meta = (it.author == null ? "" : it.author)
                + (it.version == null || it.version.isEmpty() ? "" : "  ·  v" + it.version);
        sub.setText(meta);
        sub.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        sub.setTextSize(10.5f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        card.addView(sub, subLp);

        // 操作按钮（占满整行）
        TextView action = new TextView(ctx);
        boolean active = "skill".equals(type)
                ? PlazaStore.isSkillEnabled(ctx, it.id)
                : (it.name != null && it.name.equals(PlazaStore.currentPersonaName(ctx)));
        action.setText(T.get(ctx, active
                ? ("skill".equals(type) ? "plaza_enabled" : "plaza_used")
                : ("skill".equals(type) ? "plaza_enable" : "plaza_use")));
        action.setTextColor(ContextCompat.getColor(ctx, R.color.on_primary));
        action.setTextSize(12.5f);
        action.setTypeface(null, Typeface.BOLD);
        action.setGravity(Gravity.CENTER);
        action.setPadding(dp(8), dp(9), dp(8), dp(9));
        GradientDrawable abg = new GradientDrawable();
        abg.setCornerRadius(dp(16));
        abg.setColor(ContextCompat.getColor(ctx, active ? R.color.text_secondary : R.color.primary));
        action.setBackground(abg);
        action.setOnClickListener(v -> onAction(it, active));
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionLp.topMargin = dp(12);
        card.addView(action, actionLp);

        return card;
    }

    private void onAction(PlazaStore.Item it, boolean wasActive) {
        if ("persona".equals(type)) {
            PlazaStore.applyPersona(ctx, it);
            ToastUtil.showFmt(ctx, "plaza_persona_applied", it.name);
        } else {
            boolean enabled = PlazaStore.toggleSkill(ctx, it);
            ToastUtil.showFmt(ctx, enabled ? "plaza_skill_enabled" : "plaza_skill_disabled", it.name);
        }
        render(); // 刷新按钮状态
    }
}
