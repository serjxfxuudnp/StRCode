package com.shuochen.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.shuochen.R;
import com.shuochen.api.Models;
import com.shuochen.local.LocalStore;
import com.shuochen.util.Config;
import com.shuochen.util.PillSwitch;
import com.shuochen.util.RemoteAssets;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 记忆库：查看 / 添加 / 编辑 / 删除 AI 记住的长期事实，并可开关「自动记忆」「注入对话」。 */
public class MemoryActivity extends AppCompatActivity {

    private Activity ctx = this;
    private Runnable closeAction = this::finish;

    private LinearLayout listRoot;
    private LinearLayout emptyBox;

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildView());
    }

    public static View buildDialog(final Activity host, final Runnable onClose) {
        MemoryActivity p = new MemoryActivity();
        p.ctx = host;
        p.closeAction = onClose;
        return p.buildView();
    }

    public View buildView() {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setBackgroundColor(ContextCompat.getColor(ctx, R.color.surface));
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(14), dp(20), dp(28));
        sv.addView(root);

        // 标题栏
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(8), 0, dp(8));
        ImageButton back = new ImageButton(ctx);
        back.setImageResource(R.drawable.ic_back);
        back.setBackground(ContextCompat.getDrawable(ctx, R.drawable.icon_bg_solid));
        back.setOnClickListener(v -> closeAction.run());
        header.addView(back);
        TextView title = new TextView(ctx);
        title.setText(T.get(ctx, "memory_title"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        TextView addBtn = new TextView(ctx);
        addBtn.setText("＋  " + T.get(ctx, "memory_add"));
        addBtn.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
        addBtn.setTextSize(15);
        addBtn.setTypeface(null, Typeface.BOLD);
        addBtn.setPadding(dp(6), dp(4), dp(6), dp(4));
        addBtn.setOnClickListener(v -> editMemory(null));
        header.addView(addBtn);
        root.addView(header);

        // 开关卡片
        LinearLayout swCard = card();
        swCard.addView(switchRow(T.get(ctx, "memory_auto"), Config.isAutoMemoryEnabled(ctx), on -> {
            Config.setAutoMemoryEnabled(ctx, on);
        }));
        View divider = new View(ctx);
        divider.setBackgroundColor(ContextCompat.getColor(ctx, R.color.border));
        swCard.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        swCard.addView(switchRow(T.get(ctx, "memory_inject"), Config.isMemoryInjectEnabled(ctx), on -> {
            Config.setMemoryInjectEnabled(ctx, on);
        }));
        root.addView(swCard);

        // 列表
        listRoot = new LinearLayout(ctx);
        listRoot.setOrientation(LinearLayout.VERTICAL);
        root.addView(listRoot);

        emptyBox = new LinearLayout(ctx);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyBox.setPadding(0, dp(40), 0, dp(30));
        ImageView emptyIcon = new ImageView(ctx);
        RemoteAssets.get().into(emptyIcon, "ic_memory");
        emptyBox.addView(emptyIcon, new LinearLayout.LayoutParams(dp(64), dp(64)));
        TextView emptyTxt = new TextView(ctx);
        emptyTxt.setText(T.get(ctx, "memory_empty"));
        emptyTxt.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        emptyTxt.setTextSize(14);
        emptyTxt.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams etlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etlp.topMargin = dp(12);
        emptyBox.addView(emptyTxt, etlp);
        root.addView(emptyBox);

        reload();
        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
    }

    private LinearLayout switchRow(String label, boolean checked, PillSwitch.OnSwitchListener l) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        tv.setTextSize(15);
        tv.setPadding(0, 0, dp(8), 0);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        PillSwitch sw = new PillSwitch(ctx);
        sw.setChecked(checked, false);
        sw.setOnSwitchListener(l);
        row.addView(sw);
        return row;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(ContextCompat.getColor(ctx, R.color.settings_card));
        c.setBackground(bg);
        c.setPadding(dp(16), dp(10), dp(16), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private void reload() {
        List<Models.Memory> list;
        try {
            list = LocalStore.get(ctx).listMemories();
        } catch (Throwable t) {
            list = new java.util.ArrayList<>();
        }
        listRoot.removeAllViews();
        for (Models.Memory m : list) listRoot.addView(buildMemoryCard(m));
        boolean empty = list.isEmpty();
        listRoot.setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyBox.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    private View buildMemoryCard(final Models.Memory m) {
        LinearLayout c = card();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView cat = new TextView(ctx);
        cat.setText(m.category == null ? "事实" : m.category);
        cat.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
        cat.setTextSize(12);
        cat.setTypeface(null, Typeface.BOLD);
        GradientDrawable cbg = new GradientDrawable();
        cbg.setCornerRadius(dp(6));
        cbg.setColor(ContextCompat.getColor(ctx, R.color.primary));
        cbg.setAlpha(30);
        cat.setBackground(cbg);
        cat.setPadding(dp(6), dp(2), dp(6), dp(2));
        row.addView(cat);

        TextView del = new TextView(ctx);
        del.setText("✕");
        del.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        del.setTextSize(16);
        del.setPadding(dp(8), dp(2), dp(2), dp(2));
        del.setOnClickListener(v -> confirmDelete(m));
        row.addView(del, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        c.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // 让删除按钮靠右
        TextView spacer = new TextView(ctx);
        row.addView(spacer, 1, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView content = new TextView(ctx);
        content.setText(m.content);
        content.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        content.setTextSize(14);
        content.setLineSpacing(dp(2), 1.2f);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        c.addView(content, clp);

        TextView meta = new TextView(ctx);
        String time = m.updatedAt > 0
                ? new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(new Date(m.updatedAt)) : "";
        meta.setText(time + (m.hitCount > 0 ? "  · 引用 " + m.hitCount + " 次" : ""));
        meta.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        meta.setTextSize(11);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(6);
        c.addView(meta, mlp);

        c.setClickable(true);
        c.setOnClickListener(v -> editMemory(m));
        return c;
    }

    private void confirmDelete(final Models.Memory m) {
        com.shuochen.util.AppDialog.confirm(ctx,
                T.get(ctx, "memory_delete"), m.content,
                T.get(ctx, "common_cancel"), T.get(ctx, "common_delete"), true,
                () -> {
                    try { LocalStore.get(ctx).deleteMemory(m.id); } catch (Throwable ignored) { }
                    reload();
                });
    }

    private void editMemory(final Models.Memory existing) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText contentEt = new EditText(ctx);
        contentEt.setHint(T.get(ctx, "memory_content_hint"));
        contentEt.setText(existing == null ? "" : existing.content);
        contentEt.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        contentEt.setHintTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        contentEt.setTextSize(15);
        contentEt.setMinLines(3);
        contentEt.setGravity(Gravity.TOP);
        box.addView(contentEt, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final EditText catEt = new EditText(ctx);
        catEt.setHint(T.get(ctx, "memory_category_hint"));
        catEt.setText(existing == null ? "事实" : (existing.category == null ? "事实" : existing.category));
        catEt.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        catEt.setHintTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        catEt.setTextSize(14);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(10);
        box.addView(catEt, clp);

        // 编辑已有记忆时，在表单内放一个独立的「删除此条」按钮（危险色）
        final android.app.Dialog[] editDialog = new android.app.Dialog[1];
        if (existing != null) {
            TextView delBtn = new TextView(ctx);
            delBtn.setText(T.get(ctx, "memory_delete"));
            delBtn.setTextColor(ContextCompat.getColor(ctx, R.color.err));
            delBtn.setTextSize(13);
            delBtn.setPadding(0, dp(14), 0, dp(2));
            delBtn.setOnClickListener(v -> {
                try { LocalStore.get(ctx).deleteMemory(existing.id); } catch (Throwable ignored) { }
                reload();
                if (editDialog[0] != null) editDialog[0].dismiss();
            });
            box.addView(delBtn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        editDialog[0] = com.shuochen.util.AppDialog.form(ctx,
                existing == null ? T.get(ctx, "memory_add") : T.get(ctx, "memory_edit"),
                null, box,
                T.get(ctx, "common_cancel"), T.get(ctx, "common_ok"), false,
                dlg -> {
                    String content = contentEt.getText().toString().trim();
                    if (content.isEmpty()) {
                        com.shuochen.util.ToastUtil.showText(ctx, "", "记忆内容不能为空");
                        return false;
                    }
                    String cat = catEt.getText().toString().trim();
                    if (cat.isEmpty()) cat = "事实";
                    try {
                        LocalStore st = LocalStore.get(ctx);
                        if (existing == null) st.addMemory(content, cat, "manual");
                        else st.updateMemory(existing.id, content, cat);
                    } catch (Throwable ignored) { }
                    reload();
                    return true;
                });
    }

    @Override protected void onResume() {
        super.onResume();
        if (listRoot != null) reload();
    }
}
