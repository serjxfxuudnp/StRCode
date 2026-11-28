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

/** 知识库：录入/管理知识条目，对话时按关键词检索并注入给 AI 作为回答依据。 */
public class KnowledgeActivity extends AppCompatActivity {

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
        KnowledgeActivity p = new KnowledgeActivity();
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
        title.setText(T.get(ctx, "knowledge_title"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        TextView addBtn = new TextView(ctx);
        addBtn.setText("＋  " + T.get(ctx, "knowledge_add"));
        addBtn.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
        addBtn.setTextSize(15);
        addBtn.setTypeface(null, Typeface.BOLD);
        addBtn.setPadding(dp(6), dp(4), dp(6), dp(4));
        addBtn.setOnClickListener(v -> editKnowledge(null));
        header.addView(addBtn);
        root.addView(header);

        LinearLayout tipCard = card();
        TextView tip = new TextView(ctx);
        tip.setText(T.get(ctx, "knowledge_desc"));
        tip.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        tip.setTextSize(13);
        tip.setLineSpacing(dp(2), 1.2f);
        tipCard.addView(tip, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(tipCard);

        LinearLayout swCard = card();
        LinearLayout swRow = new LinearLayout(ctx);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        swRow.setGravity(Gravity.CENTER_VERTICAL);
        swRow.setPadding(0, dp(8), 0, dp(8));
        TextView swLabel = new TextView(ctx);
        swLabel.setText(T.get(ctx, "knowledge_enable"));
        swLabel.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        swLabel.setTextSize(15);
        swLabel.setPadding(0, 0, dp(8), 0);
        swRow.addView(swLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        PillSwitch sw = new PillSwitch(ctx);
        sw.setChecked(Config.isKnowledgeEnabled(ctx), false);
        sw.setOnSwitchListener(on -> Config.setKnowledgeEnabled(ctx, on));
        swRow.addView(sw);
        swCard.addView(swRow);
        root.addView(swCard);

        listRoot = new LinearLayout(ctx);
        listRoot.setOrientation(LinearLayout.VERTICAL);
        root.addView(listRoot);

        emptyBox = new LinearLayout(ctx);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyBox.setPadding(0, dp(40), 0, dp(30));
        ImageView emptyIcon = new ImageView(ctx);
        RemoteAssets.get().into(emptyIcon, "ic_knowledge");
        emptyBox.addView(emptyIcon, new LinearLayout.LayoutParams(dp(64), dp(64)));
        TextView emptyTxt = new TextView(ctx);
        emptyTxt.setText(T.get(ctx, "knowledge_empty"));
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

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(ContextCompat.getColor(ctx, R.color.settings_card));
        c.setBackground(bg);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private void reload() {
        List<Models.Knowledge> list;
        try {
            list = LocalStore.get(ctx).listKnowledge();
        } catch (Throwable t) {
            list = new java.util.ArrayList<>();
        }
        listRoot.removeAllViews();
        for (Models.Knowledge k : list) listRoot.addView(buildKnowledgeCard(k));
        boolean empty = list.isEmpty();
        listRoot.setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyBox.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    private View buildKnowledgeCard(final Models.Knowledge k) {
        LinearLayout c = card();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView nm = new TextView(ctx);
        nm.setText(k.title == null || k.title.trim().isEmpty() ? "知识条目" : k.title);
        nm.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        nm.setTextSize(15);
        nm.setTypeface(null, Typeface.BOLD);
        nm.setSingleLine(true);
        row.addView(nm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView del = new TextView(ctx);
        del.setText("✕");
        del.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        del.setTextSize(16);
        del.setPadding(dp(8), dp(2), dp(2), dp(2));
        del.setOnClickListener(v -> com.shuochen.util.AppDialog.confirm(ctx,
                T.get(ctx, "knowledge_delete"), k.title,
                T.get(ctx, "common_cancel"), T.get(ctx, "common_delete"), true,
                () -> {
                    try { LocalStore.get(ctx).deleteKnowledge(k.id); } catch (Throwable ignored) { }
                    reload();
                }));
        row.addView(del);
        c.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView content = new TextView(ctx);
        String body = k.content == null ? "" : k.content;
        content.setText(body.length() > 160 ? body.substring(0, 160) + "…" : body);
        content.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        content.setTextSize(13);
        content.setLineSpacing(dp(2), 1.2f);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        c.addView(content, clp);

        TextView meta = new TextView(ctx);
        StringBuilder mt = new StringBuilder();
        if (k.tags != null && !k.tags.trim().isEmpty()) mt.append("#").append(k.tags).append("  ");
        if (k.updatedAt > 0) mt.append(new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(new Date(k.updatedAt)));
        if (k.hitCount > 0) mt.append("  · 引用 ").append(k.hitCount).append(" 次");
        meta.setText(mt.toString());
        meta.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        meta.setTextSize(11);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(6);
        c.addView(meta, mlp);

        c.setClickable(true);
        c.setOnClickListener(v -> editKnowledge(k));
        return c;
    }

    private void editKnowledge(final Models.Knowledge existing) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        final EditText titleEt = new EditText(ctx);
        titleEt.setHint(T.get(ctx, "knowledge_title_hint"));
        titleEt.setText(existing == null ? "" : existing.title);
        titleEt.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        titleEt.setHintTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        titleEt.setTextSize(15);
        titleEt.setSingleLine(true);
        box.addView(titleEt, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final EditText contentEt = new EditText(ctx);
        contentEt.setHint(T.get(ctx, "knowledge_content_hint"));
        contentEt.setText(existing == null ? "" : existing.content);
        contentEt.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        contentEt.setHintTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        contentEt.setTextSize(14);
        contentEt.setMinLines(5);
        contentEt.setGravity(Gravity.TOP);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(10);
        box.addView(contentEt, clp);
        final EditText tagsEt = new EditText(ctx);
        tagsEt.setHint(T.get(ctx, "knowledge_tags_hint"));
        tagsEt.setText(existing == null ? "" : existing.tags);
        tagsEt.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        tagsEt.setHintTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        tagsEt.setTextSize(14);
        tagsEt.setSingleLine(true);
        LinearLayout.LayoutParams tglp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tglp.topMargin = dp(10);
        box.addView(tagsEt, tglp);

        com.shuochen.util.AppDialog.form(ctx,
                existing == null ? T.get(ctx, "knowledge_add") : T.get(ctx, "knowledge_edit"),
                null, box,
                T.get(ctx, "common_cancel"), T.get(ctx, "common_ok"), false,
                dlg -> {
                    String title = titleEt.getText().toString().trim();
                    String content = contentEt.getText().toString().trim();
                    String tags = tagsEt.getText().toString().trim();
                    if (title.isEmpty() && content.isEmpty()) {
                        com.shuochen.util.ToastUtil.showText(ctx, "", "标题和内容不能同时为空");
                        return false;
                    }
                    if (title.isEmpty()) title = content.length() > 12 ? content.substring(0, 12) : content;
                    try {
                        LocalStore st = LocalStore.get(ctx);
                        if (existing == null) st.addKnowledge(title, content, tags);
                        else st.updateKnowledge(existing.id, title, content, tags);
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
