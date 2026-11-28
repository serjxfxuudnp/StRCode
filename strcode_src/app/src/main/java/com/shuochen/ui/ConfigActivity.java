package com.shuochen.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.shuochen.R;
import com.shuochen.util.Config;
import com.shuochen.util.PillSwitch;
import com.shuochen.util.T;
import com.shuochen.util.ToastUtil;

/**
 * 接口配置页（三卡片：推理 / 视觉 / 生图）。
 * 完全本地：只保存用户自填的接口信息（OpenAI 兼容），不上传任何数据。
 * 视觉、生图模型为可选能力，默认关闭；点击卡片进入对应模型配置页，可勾选高级设置自定义请求参数。
 */
public class ConfigActivity extends AppCompatActivity {

    // 宿主上下文与关闭动作：手机端=自身/finish，平板弹窗端=MainActivity/dismiss
    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    private static final String S_REASON = "reason";
    private static final String S_VISION = "vision";
    private static final String S_IMAGE = "image";

    // 首页
    private ScrollView homeSv, detailSv;
    private LinearLayout homeRoot, detailRoot;
    private TextView visionDesc, imageDesc;

    // 详情页
    private TextView detailTitle;
    private EditText etBase, etKey, etModel;
    /** 推理模型：卡片式列表（图标 + 名称 + 服务商 + 接口地址），每个模型各自持有一份接口地址与密钥 */
    private LinearLayout modelGroup, modelCards;
    private TextView modelAddBtn;
    private final java.util.ArrayList<Config.ModelCfg> draftModels = new java.util.ArrayList<>();
    private PillSwitch advSw;
    private LinearLayout advHeadView, advBox;
    private EditText etTemp, etTopP, etMax, etExtra;
    private String curScope = "";

    /** 开关回调：只关心开关状态 */
    private interface OnToggle { void onToggle(boolean on); }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Config.isConfigured(ctx) && !getIntent().getBooleanExtra("force", false)) {
            ctx.startActivity(new Intent(ctx, MainActivity.class));
            closeAction.run();
            return;
        }
        setContentView(buildView());
    }

    /** 平板端弹窗复用：构建配置页 UI（守卫由调用方保证）。 */
    public static View buildDialog(final android.app.Activity host, final Runnable onClose) {
        ConfigActivity p = new ConfigActivity();
        p.ctx = host;
        p.closeAction = onClose;
        return p.buildView();
    }

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    public View buildView() {
        LinearLayout host = new LinearLayout(ctx);
        host.setOrientation(LinearLayout.VERTICAL);
        host.setBackgroundColor(ContextCompat.getColor(ctx, R.color.surface));

        // ---------- 首页：三卡片 ----------
        homeSv = new ScrollView(ctx);
        homeSv.setVerticalScrollBarEnabled(false);
        homeSv.setHorizontalScrollBarEnabled(false);
        homeSv.setBackgroundColor(ContextCompat.getColor(ctx, R.color.surface));
        // 内容宽度限制：平板按截图橙色区域（约屏宽 37.7%），水平居中；
        // 手机窄屏放宽到屏宽减边距，避免文字被挤成竖排
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int contentW = com.shuochen.util.Motion.isTablet(ctx)
                ? Math.round(screenW * 0.377f)
                : screenW - dp(32);
        homeRoot = new LinearLayout(ctx);
        homeRoot.setOrientation(LinearLayout.VERTICAL);
        homeRoot.setPadding(dp(14), dp(140), dp(14), dp(24));
        homeSv.addView(homeRoot, new ScrollView.LayoutParams(
                contentW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
        host.addView(homeSv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView title = new TextView(ctx);
        title.setText(T.get(ctx, "cfg_title"));
        title.setTextSize(24);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        homeRoot.addView(title);

        TextView sub = new TextView(ctx);
        sub.setText(T.get(ctx, "cfg_subtitle"));
        sub.setTextSize(13);
        sub.setLineSpacing(2, 1.0f);
        sub.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(8);
        subLp.bottomMargin = dp(18);
        homeRoot.addView(sub, subLp);

        // 推理模型（无开关，默认启用）
        homeRoot.addView(buildCard(T.get(ctx, "cfg_reason_card"),
                T.get(ctx, "cfg_reason_desc"), false, false,
                v -> showDetail(S_REASON), null, null));

        // 视觉模型（带启用开关，默认关）
        visionDesc = new TextView(ctx);
        homeRoot.addView(buildCard(T.get(ctx, "cfg_vision_card"),
                T.get(ctx, Config.isVisionEnabled(ctx) ? "cfg_vision_desc_on" : "cfg_vision_desc_off"),
                true, Config.isVisionEnabled(ctx), v -> showDetail(S_VISION),
                visionDesc, on -> {
                    Config.setVisionEnabled(ctx, on);
                    visionDesc.setText(T.get(ctx,
                            on ? "cfg_vision_desc_on" : "cfg_vision_desc_off"));
                }));

        // 生图模型（带启用开关，默认关）
        imageDesc = new TextView(ctx);
        homeRoot.addView(buildCard(T.get(ctx, "cfg_image_card"),
                T.get(ctx, Config.isImageEnabled(ctx) ? "cfg_image_desc_on" : "cfg_image_desc_off"),
                true, Config.isImageEnabled(ctx), v -> showDetail(S_IMAGE),
                imageDesc, on -> {
                    Config.setImageEnabled(ctx, on);
                    imageDesc.setText(T.get(ctx,
                            on ? "cfg_image_desc_on" : "cfg_image_desc_off"));
                }));

        TextView tapTip = new TextView(ctx);
        tapTip.setText(T.get(ctx, "cfg_card_tap"));
        tapTip.setTextSize(12);
        tapTip.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tipLp.topMargin = dp(2);
        tipLp.bottomMargin = dp(10);
        homeRoot.addView(tapTip, tipLp);

        Button save = new Button(ctx);
        save.setText(T.get(ctx, "cfg_save"));
        save.setAllCaps(false);
        save.setTextSize(16);
        save.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        save.setTextColor(ContextCompat.getColor(ctx, R.color.on_primary));
        save.setBackgroundResource(R.drawable.btn_primary_rounded);
        save.setStateListAnimator(null);
        save.setMinHeight(0);
        save.setMinWidth(0);
        save.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveLp.topMargin = dp(12);
        homeRoot.addView(save, saveLp);
        save.setOnClickListener(v -> saveAndGo());

        Button clear = new Button(ctx);
        clear.setText(T.get(ctx, "cfg_clear"));
        clear.setAllCaps(false);
        clear.setTextSize(13);
        clear.setTextColor(ContextCompat.getColor(ctx, R.color.err));
        clear.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        clear.setStateListAnimator(null);
        clear.setMinHeight(0);
        clear.setMinWidth(0);
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clrLp.topMargin = dp(6);
        clrLp.bottomMargin = dp(8);
        homeRoot.addView(clear, clrLp);
        clear.setOnClickListener(v -> {
            Config.clear(ctx);
            ToastUtil.show(ctx, "cfg_cleared");
            if (ctx == this) recreate(); else closeAction.run();
        });

        if (!Config.isConfigured(ctx)) {
            TextView skip = new TextView(ctx);
            skip.setText(T.get(ctx, "cfg_skip"));
            skip.setTextSize(13);
            skip.setGravity(Gravity.CENTER);
            skip.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
            homeRoot.addView(skip);
            skip.setOnClickListener(v -> {
                Config.setSkipped(ctx, true);
                goMain();
            });
        }

        // ---------- 详情页 ----------
        detailSv = new ScrollView(ctx);
        detailSv.setVerticalScrollBarEnabled(false);
        detailSv.setHorizontalScrollBarEnabled(false);
        detailSv.setBackgroundColor(ContextCompat.getColor(ctx, R.color.surface));
        detailRoot = new LinearLayout(ctx);
        detailRoot.setOrientation(LinearLayout.VERTICAL);
        detailRoot.setPadding(dp(14), dp(72), dp(14), dp(24));
        detailSv.addView(detailRoot, new ScrollView.LayoutParams(
                contentW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
        host.addView(detailSv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView back = new TextView(ctx);
        back.setText(T.get(ctx, "cfg_back"));
        back.setTextSize(14);
        back.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
        back.setPadding(0, dp(6), 0, dp(6));
        detailRoot.addView(back);
        back.setOnClickListener(v -> showHome());

        detailTitle = new TextView(ctx);
        detailTitle.setTextSize(22);
        detailTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        detailTitle.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        LinearLayout.LayoutParams dtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dtLp.bottomMargin = dp(6);
        detailRoot.addView(detailTitle, dtLp);

        etBase = addField(detailRoot, T.get(ctx, "cfg_base_label"), T.get(ctx, "cfg_base_hint"), false);
        etKey = addField(detailRoot, T.get(ctx, "cfg_key_label"), T.get(ctx, "cfg_key_hint"), true);
        etModel = addField(detailRoot, T.get(ctx, "cfg_model_label"), T.get(ctx, "cfg_model_hint"), false);

        // 推理模型：卡片列表，每个模型一张卡片（图标 + 模型名 + 服务商），全部共用上方同一接口地址与密钥
        modelGroup = new LinearLayout(ctx);
        modelGroup.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mgLp.topMargin = dp(10);
        detailRoot.addView(modelGroup, mgLp);

        TextView modelsLabel = new TextView(ctx);
        modelsLabel.setText(T.get(ctx, "cfg_models_label"));
        modelsLabel.setTextSize(13);
        modelsLabel.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        LinearLayout.LayoutParams mlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlLp.bottomMargin = dp(4);
        modelGroup.addView(modelsLabel, mlLp);

        modelCards = new LinearLayout(ctx);
        modelCards.setOrientation(LinearLayout.VERTICAL);
        modelGroup.addView(modelCards);

        modelAddBtn = new TextView(ctx);
        modelAddBtn.setText(T.get(ctx, "cfg_model_add"));
        modelAddBtn.setTextSize(14);
        modelAddBtn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        modelAddBtn.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
        modelAddBtn.setGravity(Gravity.CENTER);
        modelAddBtn.setBackgroundResource(R.drawable.input_bg);
        modelAddBtn.setPadding(dp(14), dp(13), dp(14), dp(13));
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        abLp.topMargin = dp(2);
        modelGroup.addView(modelAddBtn, abLp);
        modelAddBtn.setOnClickListener(v -> showModelEditDialog(null));

        modelGroup.setVisibility(View.GONE);

        // 高级设置
        LinearLayout advHead = new LinearLayout(ctx);
        advHead.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams advHeadLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        advHeadLp.topMargin = dp(18);
        advHeadLp.bottomMargin = dp(4);
        detailRoot.addView(advHead, advHeadLp);
        advHeadView = advHead;

        TextView advTitle = new TextView(ctx);
        advTitle.setText(T.get(ctx, "cfg_adv"));
        advTitle.setTextSize(15);
        advTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        advTitle.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        advHead.addView(advTitle);

        LinearLayout advRow = new LinearLayout(ctx);
        advRow.setOrientation(LinearLayout.HORIZONTAL);
        advRow.setGravity(Gravity.CENTER_VERTICAL);
        advHead.addView(advRow);
        TextView advHint = new TextView(ctx);
        advHint.setText(T.get(ctx, "cfg_adv_hint"));
        advHint.setTextSize(12);
        advHint.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        LinearLayout.LayoutParams advHintLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        advRow.addView(advHint, advHintLp);
        advSw = buildSwitch(false, null);
        advRow.addView(advSw);

        advBox = new LinearLayout(ctx);
        advBox.setOrientation(LinearLayout.VERTICAL);
        advBox.setVisibility(View.GONE);
        detailRoot.addView(advBox);
        etTemp = addField(advBox, T.get(ctx, "cfg_temp_label"), T.get(ctx, "cfg_temp_hint"), false);
        etTopP = addField(advBox, T.get(ctx, "cfg_top_label"), T.get(ctx, "cfg_top_hint"), false);
        etMax = addField(advBox, T.get(ctx, "cfg_max_label"), T.get(ctx, "cfg_max_hint"), false);
        etExtra = addField(advBox, T.get(ctx, "cfg_extra_label"), T.get(ctx, "cfg_extra_hint"), false);
        advSw.setOnSwitchListener(on ->
                advBox.setVisibility(on ? View.VISIBLE : View.GONE));

        Button scopeSave = new Button(ctx);
        scopeSave.setText(T.get(ctx, "cfg_save_scope"));
        scopeSave.setAllCaps(false);
        scopeSave.setTextSize(16);
        scopeSave.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        scopeSave.setTextColor(ContextCompat.getColor(ctx, R.color.on_primary));
        scopeSave.setBackgroundResource(R.drawable.btn_primary_rounded);
        scopeSave.setStateListAnimator(null);
        scopeSave.setMinHeight(0);
        scopeSave.setMinWidth(0);
        scopeSave.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams ssLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ssLp.topMargin = dp(24);
        detailRoot.addView(scopeSave, ssLp);
        scopeSave.setOnClickListener(v -> saveScope());

        detailSv.setVisibility(View.GONE);
        showHome();
        com.shuochen.util.TopScrim.apply(ctx, host);
        return host;
    }

    // ==================== 卡片 & 字段 ====================

    /** 构建一张模型卡片；descView != null 时用它承载描述文本（供开关切换刷新），否则卡片内置一个 TextView */
    private LinearLayout buildCard(String cardName, String desc, boolean hasSwitch, boolean swOn,
                                   View.OnClickListener onClick,
                                   TextView descView,
                                   final OnToggle onSwitch) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundResource(R.drawable.card_bg);
        card.setPadding(dp(16), dp(14), dp(8), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        card.setOnClickListener(onClick);

        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.rightMargin = dp(8);
        card.addView(left, leftLp);

        TextView name = new TextView(ctx);
        name.setText(cardName);
        name.setTextSize(16);
        name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        name.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        left.addView(name);

        // descView 由外部持有（开关刷新用）；无则卡片内置
        if (descView == null) {
            TextView sub = new TextView(ctx);
            sub.setText(desc);
            sub.setTextSize(12);
            sub.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(3);
            left.addView(sub, subLp);
        } else {
            descView.setText(desc);
            descView.setTextSize(12);
            descView.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.topMargin = dp(3);
            left.addView(descView, dLp);
        }

        if (hasSwitch) {
            PillSwitch sw = buildSwitch(swOn, onSwitch);
            card.addView(sw);
        }
        return card;
    }

    /** 构建胶囊开关（复用工具页 PillSwitch：滑块滑过 + 轨道颜色渐变 + 按压缩放） */
    private PillSwitch buildSwitch(boolean on, final OnToggle l) {
        final PillSwitch sw = new PillSwitch(ctx);
        sw.setChecked(on, false);
        if (l != null) sw.setOnSwitchListener(l::onToggle);
        // 按压时轻微缩放，点击反馈更明显
        sw.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.90f).scaleY(0.90f).setDuration(90).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                    break;
            }
            return false;
        });
        return sw;
    }

    // ==================== 模型卡片 ====================

    /** 重建模型卡片区：每个模型一张卡片，空列表给提示，达到上限时禁用添加 */
    private void renderModelCards() {
        if (modelCards == null) return;
        modelCards.removeAllViews();
        if (draftModels.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText(T.get(ctx, "cfg_model_empty_hint"));
            empty.setTextSize(13);
            empty.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.bottomMargin = dp(10);
            modelCards.addView(empty, elp);
        } else {
            for (Config.ModelCfg m : draftModels) modelCards.addView(buildModelCard(m));
        }
        boolean full = draftModels.size() >= Config.MAX_MODELS;
        modelAddBtn.setAlpha(full ? 0.45f : 1f);
        modelAddBtn.setEnabled(!full);
    }

    /** 单张模型卡片：左图标、中间模型名 + 服务商 + 接口地址、右侧删除；点击卡片可编辑 */
    private View buildModelCard(final Config.ModelCfg cfg) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundResource(R.drawable.model_pill_bg);
        card.setPadding(dp(14), dp(12), dp(6), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        card.setLayoutParams(lp);

        ImageView icon = new ImageView(ctx);
        int rid = ctx.getResources().getIdentifier(modelIconName(cfg.name), "drawable", ctx.getPackageName());
        icon.setImageResource(rid == 0 ? R.drawable.ic_model_default : rid);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        iconLp.rightMargin = dp(12);
        card.addView(icon, iconLp);

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        card.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView name = new TextView(ctx);
        name.setText(cfg.name);
        name.setTextSize(15);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        name.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        texts.addView(name);

        TextView provider = new TextView(ctx);
        String providerText = T.fmt(ctx, "cfg_provider", providerLabel(cfg));
        if (cfg.advOn) providerText = providerText + " · " + T.get(ctx, "cfg_adv_badge");
        provider.setText(providerText);
        provider.setTextSize(12);
        provider.setSingleLine(true);
        provider.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pLp.topMargin = dp(2);
        texts.addView(provider, pLp);

        TextView base = new TextView(ctx);
        base.setText(cfg.base.isEmpty() ? T.get(ctx, "cfg_model_no_base") : cfg.base);
        base.setTextSize(11);
        base.setSingleLine(true);
        base.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        base.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = dp(2);
        texts.addView(base, bLp);

        ImageView del = new ImageView(ctx);
        del.setImageResource(R.drawable.ic_delete);
        del.setAlpha(0.55f);
        del.setPadding(dp(8), dp(8), dp(8), dp(8));
        del.setContentDescription(T.get(ctx, "cfg_model_del_title"));
        LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        card.addView(del, delLp);
        del.setOnClickListener(v -> confirmRemoveModel(cfg));

        card.setOnClickListener(v -> showModelEditDialog(cfg));
        return card;
    }

    /** 新增 / 编辑对话框：模型名 + 接口地址 + API Key + 该模型自己的高级设置；cfg 为 null 表示新增 */
    private void showModelEditDialog(final Config.ModelCfg cfg) {
        final boolean add = cfg == null;

        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dp(6), 0, 0);

        final EditText nameEt = addField(wrap, T.get(ctx, "cfg_model_label"),
                T.get(ctx, "cfg_model_name_hint"), false);
        nameEt.setFilters(new android.text.InputFilter[]{ new android.text.InputFilter.LengthFilter(120) });
        nameEt.setText(add ? "" : cfg.name);
        if (!add) nameEt.setSelection(nameEt.getText().length());

        final EditText baseEt = addField(wrap, T.get(ctx, "cfg_model_base_label"),
                T.get(ctx, "cfg_model_base_hint"), false);
        baseEt.setText(add ? "" : cfg.base);

        final EditText keyEt = addField(wrap, T.get(ctx, "cfg_model_key_label"),
                T.get(ctx, "cfg_model_key_hint"), true);
        keyEt.setText(add ? "" : cfg.key);

        // ---- 高级设置：跟着模型走，每个模型单独一套 ----
        LinearLayout advRow = new LinearLayout(ctx);
        advRow.setOrientation(LinearLayout.HORIZONTAL);
        advRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arLp.topMargin = dp(16);
        arLp.bottomMargin = dp(2);
        wrap.addView(advRow, arLp);

        LinearLayout advTexts = new LinearLayout(ctx);
        advTexts.setOrientation(LinearLayout.VERTICAL);
        advRow.addView(advTexts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView advTitle = new TextView(ctx);
        advTitle.setText(T.get(ctx, "cfg_adv"));
        advTitle.setTextSize(13);
        advTitle.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        advTexts.addView(advTitle);
        TextView advHint = new TextView(ctx);
        advHint.setText(T.get(ctx, "cfg_adv_model_hint"));
        advHint.setTextSize(11);
        advHint.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        advTexts.addView(advHint);

        final PillSwitch advSwDlg = buildSwitch(!add && cfg.advOn, null);
        advRow.addView(advSwDlg);

        final EditText tempEt = addField(wrap, T.get(ctx, "cfg_temp_label"), T.get(ctx, "cfg_temp_hint"), false);
        tempEt.setText(add ? "" : cfg.temp);
        final EditText topEt = addField(wrap, T.get(ctx, "cfg_top_label"), T.get(ctx, "cfg_top_hint"), false);
        topEt.setText(add ? "" : cfg.topP);
        final EditText maxEt = addField(wrap, T.get(ctx, "cfg_max_label"), T.get(ctx, "cfg_max_hint"), false);
        maxEt.setText(add ? "" : cfg.maxTokens);
        final EditText extraEt = addField(wrap, T.get(ctx, "cfg_extra_label"), T.get(ctx, "cfg_extra_hint"), false);
        extraEt.setText(add ? "" : cfg.extra);

        final EditText[] advFields = {tempEt, topEt, maxEt, extraEt};
        for (EditText e : advFields) setFieldVisibleIn(wrap, e, advSwDlg.isChecked());
        advSwDlg.setOnSwitchListener(on -> {
            for (EditText e : advFields) setFieldVisibleIn(wrap, e, on);
        });

        com.shuochen.util.AppDialog.form(ctx,
                T.get(ctx, add ? "cfg_model_add_title" : "cfg_model_edit_title"),
                null, wrap,
                T.get(ctx, "common_cancel"), T.get(ctx, "common_ok"), false,
                dlg -> {
                    String n = nameEt.getText().toString().trim();
                    String b = baseEt.getText().toString().trim();
                    String k = keyEt.getText().toString().trim();
                    if (n.isEmpty() || b.isEmpty() || k.isEmpty()) {
                        ToastUtil.show(ctx, "cfg_model_need_all");
                        return false;
                    }
                    for (Config.ModelCfg m : draftModels) {
                        if (m != cfg && m.name.equals(n)) {
                            ToastUtil.show(ctx, "cfg_model_dup");
                            return false;
                        }
                    }
                    if (add) {
                        if (draftModels.size() >= Config.MAX_MODELS) {
                            ToastUtil.showFmt(ctx, "cfg_models_too_many" ,Config.MAX_MODELS);
                            return false;
                        }
                        Config.ModelCfg added = new Config.ModelCfg(n, b, k);
                        applyAdvDraft(added, advSwDlg.isChecked(), tempEt, topEt, maxEt, extraEt);
                        draftModels.add(added);
                    } else {
                        cfg.name = n;
                        cfg.base = b;
                        cfg.key = k;
                        applyAdvDraft(cfg, advSwDlg.isChecked(), tempEt, topEt, maxEt, extraEt);
                    }
                    renderModelCards();
                    return true;
                });
    }

    /** 把弹窗里的高级参数写回模型项 */
    private static void applyAdvDraft(Config.ModelCfg m, boolean on,
                                      EditText tempEt, EditText topEt, EditText maxEt, EditText extraEt) {
        m.advOn = on;
        m.temp = on ? tempEt.getText().toString().trim() : "";
        m.topP = on ? topEt.getText().toString().trim() : "";
        m.maxTokens = on ? maxEt.getText().toString().trim() : "";
        m.extra = on ? extraEt.getText().toString().trim() : "";
    }

    private void confirmRemoveModel(final Config.ModelCfg cfg) {
        com.shuochen.util.AppDialog.confirm(ctx,
                T.get(ctx, "cfg_model_del_title"),
                T.fmt(ctx, "cfg_model_del_body", cfg.name),
                T.get(ctx, "common_cancel"), T.get(ctx, "common_ok"), true,
                () -> {
                    draftModels.remove(cfg);
                    renderModelCards();
                });
    }

    /**
     * 服务商识别规则表：{ 链接片段, 显示名, 图标资源名 }
     * 命中方式为“接口地址里包含该片段”，不要求是完整 URL（如 agnes 只需含 api.agnes-ai.cn）。
     * 顺序敏感：更具体的渠道/域名在前（azure 先于 openai、openrouter 先于 openai）。
     */
    private static final String[][] PROVIDER_RULES = {
            // 聚合渠道 / 网关
            {"openrouter.ai", "OpenRouter", "provider_openrouter"},
            {"azure", "Azure OpenAI", "provider_azure_openai_responses"},
            {"amazonaws.com", "Amazon Bedrock", "provider_amazon_bedrock"},
            {"bedrock", "Amazon Bedrock", "provider_amazon_bedrock"},
            {"workers.ai", "Cloudflare Workers AI", "provider_cloudflare_workers_ai"},
            {"cloudflare", "Cloudflare AI Gateway", "provider_cloudflare_ai_gateway"},
            {"vercel", "Vercel AI Gateway", "provider_vercel_ai_gateway"},
            {"githubcopilot", "GitHub Copilot", "provider_github_copilot"},
            {"copilot", "GitHub Copilot", "provider_github_copilot"},
            {"open-code.ai", "OpenCode", "provider_opencode"},
            {"opencode", "OpenCode", "provider_opencode"},
            {"siliconflow", "硅基流动", "ic_model_default"},
            {"ppio", "PPIO", "ic_model_default"},
            {"aihubmix", "AiHubMix", "ic_model_default"},
            {"302.ai", "302.AI", "ic_model_default"},
            {"gitee.ai", "Gitee AI", "ic_model_default"},
            {"modelscope", "魔搭 ModelScope", "ic_model_default"},
            {"novita", "Novita AI", "ic_model_default"},
            {"deepinfra", "DeepInfra", "ic_model_default"},
            {"hyperbolic", "Hyperbolic", "ic_model_default"},
            {"sambanova", "SambaNova", "ic_model_default"},
            {"replicate", "Replicate", "ic_model_default"},
            {"perplexity", "Perplexity", "ic_model_default"},
            {"cohere", "Cohere", "ic_model_default"},
            {"ai21", "AI21 Labs", "ic_model_default"},
            {"upstage", "Upstage", "ic_model_default"},
            {"groq", "Groq", "provider_groq"},
            {"together", "Together AI", "provider_together"},
            {"nvidia", "NVIDIA NIM", "provider_nvidia"},
            {"cerebras", "Cerebras", "provider_cerebras"},
            {"fireworks", "Fireworks AI", "provider_fireworks"},
            {"mistral", "Mistral AI", "provider_mistral"},
            // 原厂
            {"anthropic", "Anthropic", "provider_anthropic"},
            {"generativelanguage", "Google", "provider_google"},
            {"googleapis", "Google", "provider_google"},
            {"google", "Google", "provider_google"},
            {"openai.com", "OpenAI", "provider_openai"},
            {"api.openai", "OpenAI", "provider_openai"},
            {"api.x.ai", "xAI", "provider_xai"},
            {"x.ai", "xAI", "provider_xai"},
            {"deepseek", "DeepSeek", "ic_model_deepseek"},
            {"dashscope", "阿里云通义", "ic_model_qwen"},
            {"aliyuncs", "阿里云通义", "ic_model_qwen"},
            {"moonshot", "月之暗面", "provider_moonshotai"},
            {"bigmodel", "智谱 AI", "ic_model_zhipu"},
            {"zhipu", "智谱 AI", "ic_model_zhipu"},
            {"volces.com", "火山方舟", "ic_model_doubao"},
            {"volcengineapi", "火山方舟", "ic_model_doubao"},
            {"ark.cn-beijing", "火山方舟", "ic_model_doubao"},
            {"baidubce", "百度文心", "ic_model_wenxin"},
            {"hunyuan", "腾讯混元", "ic_model_default"},
            {"tencentcloudapi", "腾讯混元", "ic_model_default"},
            {"minimax", "MiniMax", "provider_minimax"},
            {"baichuan", "百川智能", "ic_model_default"},
            {"stepfun", "阶跃星辰", "ic_model_default"},
            {"lingyiwanwu", "零一万物", "ic_model_default"},
            {"01.ai", "零一万物", "ic_model_default"},
            {"sensetime", "商汤日日新", "ic_model_default"},
            {"agnes-ai", "Agnes AI", "ic_model_default"},
            {"xiaomi", "小米", "provider_xiaomi"},
            {"mimo", "小米", "provider_xiaomi"},
            {"ant-ling", "蚂蚁百灵", "provider_ant_ling"},
            {"bailing", "蚂蚁百灵", "provider_ant_ling"},
            {"localhost", "本地模型", "ic_model_default"},
            {"127.0.0.1", "本地模型", "ic_model_default"},
            {"ollama", "Ollama", "ic_model_default"},
            {"lmstudio", "LM Studio", "ic_model_default"},
            {"vllm", "vLLM", "ic_model_default"}
    };

    /** 从接口地址取域名；解析失败时手工截取，保证任何写法都能取到 host */
    private static String hostOf(String url) {
        String u = url == null ? "" : url.trim().toLowerCase();
        if (u.isEmpty()) return "";
        try {
            String h = java.net.URI.create(u).getHost();
            if (h != null && !h.isEmpty()) return h;
        } catch (Exception ignored) {
        }
        String s = u.replaceFirst("^[a-z][a-z0-9+.-]*://", "");
        int cut = s.length();
        int slash = s.indexOf('/');
        if (slash >= 0) cut = slash;
        int question = s.indexOf('?');
        if (question >= 0 && question < cut) cut = question;
        s = s.substring(0, cut);
        int at = s.lastIndexOf('@');
        if (at >= 0) s = s.substring(at + 1);
        int colon = s.indexOf(':');
        if (colon >= 0) s = s.substring(0, colon);
        return s;
    }

    /**
     * 按接口地址解析服务商，返回 {显示名, 图标资源名}。
     * 先匹配域名，再匹配整条链接（兼容带路径的写法），都未命中则用域名本身兜底。
     */
    private String[] resolveProvider(Config.ModelCfg cfg) {
        String base = cfg == null || cfg.base == null ? "" : cfg.base.trim().toLowerCase();
        String host = hostOf(base);
        if (!host.isEmpty()) {
            for (String[] rule : PROVIDER_RULES) {
                if (host.contains(rule[0])) return new String[]{rule[1], rule[2]};
            }
            for (String[] rule : PROVIDER_RULES) {
                if (base.contains(rule[0])) return new String[]{rule[1], rule[2]};
            }
        }
        String name = host;
        if (name.startsWith("api.")) name = name.substring(4);
        else if (name.startsWith("www.")) name = name.substring(4);
        if (name.isEmpty()) return new String[]{T.get(ctx, "cfg_provider_custom"), "ic_model_default"};
        return new String[]{name, "ic_model_default"};
    }

    /** 服务商显示名：只依据接口地址，不再看模型名称 */
    private String providerLabel(Config.ModelCfg cfg) {
        return resolveProvider(cfg)[0];
    }

    /** 模型图标：只看模型名（服务商名才看接口地址），未命中回退通用图标 */
    private static String modelIconName(String model) {
        if (model == null) return "ic_model_default";
        String m = model.toLowerCase();
        if (m.contains("openrouter")) return "provider_openrouter";
        if (m.contains("azure")) return "provider_azure_openai_responses";
        if (m.contains("bedrock") || m.contains("amazon")) return "provider_amazon_bedrock";
        if (m.contains("workers")) return "provider_cloudflare_workers_ai";
        if (m.contains("cloudflare")) return "provider_cloudflare_ai_gateway";
        if (m.contains("vercel")) return "provider_vercel_ai_gateway";
        if (m.contains("groq")) return "provider_groq";
        if (m.contains("together")) return "provider_together";
        if (m.contains("nvidia")) return "provider_nvidia";
        if (m.contains("cerebras")) return "provider_cerebras";
        if (m.contains("fireworks")) return "provider_fireworks";
        if (m.contains("mistral")) return "provider_mistral";
        if (m.contains("codex")) return "provider_openai_codex";
        if (m.contains("copilot") || m.contains("github")) return "provider_github_copilot";
        if (m.contains("opencode")) return "provider_opencode";
        if (m.contains("minimax")) return "provider_minimax";
        if (m.contains("claude") || m.contains("anthropic")) return "provider_anthropic";
        if (m.contains("gemini") || m.contains("google") || m.contains("palm")) return "provider_google";
        if (m.contains("grok") || m.contains("xai")) return "provider_xai";
        if (m.contains("xiaomi") || m.contains("mimo")) return "provider_xiaomi";
        if (m.contains("ling") || m.contains("bailing") || m.contains("ant")) return "provider_ant_ling";
        if (m.contains("deepseek")) return "ic_model_deepseek";
        if (m.contains("qwen") || m.contains("tongyi") || m.contains("通义")) return "ic_model_qwen";
        if (m.contains("kimi") || m.contains("moonshot")) return "provider_moonshotai";
        if (m.contains("glm") || m.contains("zhipu") || m.contains("智谱")) return "ic_model_zhipu";
        if (m.contains("doubao") || m.contains("豆包") || m.contains("seed")) return "ic_model_doubao";
        if (m.contains("ernie") || m.contains("wenxin") || m.contains("文心")) return "ic_model_wenxin";
        if (m.contains("openai") || m.contains("gpt") || m.contains("chatgpt")
                || m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4")) return "provider_openai";
        return "ic_model_default";
    }

    /**
     * 整组显隐：输入框 + 它正上方的标题（addField / 多行输入都是“标题紧邻输入框”的结构）。
     */
    private void setFieldVisible(EditText et, boolean visible) {
        setFieldVisibleIn(detailRoot, et, visible);
    }

    /** 同上，但作用于任意父容器（弹窗内的 wrap 等） */
    private void setFieldVisibleIn(LinearLayout parent, EditText et, boolean visible) {
        if (et == null || parent == null) return;
        int v = visible ? View.VISIBLE : View.GONE;
        et.setVisibility(v);
        int idx = parent.indexOfChild(et);
        if (idx > 0) parent.getChildAt(idx - 1).setVisibility(v);
    }

    /** 只添加字段标题，返回该标题以便按 scope 显隐 */
    private TextView addFieldLabel(LinearLayout parent, String label) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(13);
        tv.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lLp.topMargin = dp(10);
        lLp.bottomMargin = dp(4);
        parent.addView(tv, lLp);
        return tv;
    }

    private EditText addField(LinearLayout parent, String label, String hint, boolean pwd) {
        addFieldLabel(parent, label);

        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setSingleLine(true);
        et.setTextSize(14);
        et.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        et.setHintTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        et.setBackgroundResource(R.drawable.input_bg);
        et.setPadding(dp(14), dp(10), dp(14), dp(10));
        et.setFilters(new android.text.InputFilter[]{ new android.text.InputFilter.LengthFilter(512) });
        if (pwd) {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        } else {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        }
        parent.addView(et);
        return et;
    }

    // ==================== 页面切换 ====================

    private void showHome() {
        homeSv.setVisibility(View.VISIBLE);
        detailSv.setVisibility(View.GONE);
        visionDesc.setText(T.get(ctx, Config.isVisionEnabled(ctx) ? "cfg_vision_desc_on" : "cfg_vision_desc_off"));
        imageDesc.setText(T.get(ctx, Config.isImageEnabled(ctx) ? "cfg_image_desc_on" : "cfg_image_desc_off"));
    }

    private void showDetail(String scope) {
        curScope = scope;
        detailTitle.setText(T.get(ctx, "cfg_scope_" + scope));
        if (S_REASON.equals(scope)) {
            etBase.setText(Config.getApiBase(ctx));
            etKey.setText(Config.getApiKey(ctx));
            etModel.setText(Config.getModel(ctx));
            draftModels.clear();
            for (Config.ModelCfg m : Config.getModelList(ctx)) draftModels.add(m.copy());
            renderModelCards();
        } else if (S_VISION.equals(scope)) {
            etBase.setText(Config.getVisionBase(ctx).equals(Config.getActiveBase(ctx)) ? "" : Config.getVisionBase(ctx));
            etKey.setText(Config.getVisionKey(ctx).equals(Config.getActiveKey(ctx)) ? "" : Config.getVisionKey(ctx));
            etModel.setText(Config.getVisionModel(ctx));
        } else {
            etBase.setText(Config.getImageBase(ctx).equals(Config.getActiveBase(ctx)) ? "" : Config.getImageBase(ctx));
            etKey.setText(Config.getImageKey(ctx).equals(Config.getActiveKey(ctx)) ? "" : Config.getImageKey(ctx));
            etModel.setText(Config.getImageModel(ctx));
        }
        // 推理模型的高级参数已下放到每个模型卡片（模型编辑弹窗内），此页不再有全局高级设置
        if (S_REASON.equals(scope)) {
            advHeadView.setVisibility(View.GONE);
            advBox.setVisibility(View.GONE);
        } else {
            advHeadView.setVisibility(View.VISIBLE);
            advSw.setChecked(Config.isAdvancedOn(ctx, scope), false);
            etTemp.setText(Config.getAdvParam(ctx, scope, "temperature"));
            etTopP.setText(Config.getAdvParam(ctx, scope, "top_p"));
            etMax.setText(Config.getAdvParam(ctx, scope, "max_tokens"));
            etExtra.setText(Config.getAdvParam(ctx, scope, "extra"));
            advBox.setVisibility(advSw.isChecked() ? View.VISIBLE : View.GONE);
        }

        // 推理模型：显示模型卡片列表；视觉 / 生图仍是单模型输入框
        boolean multi = S_REASON.equals(scope);
        setFieldVisible(etModel, !multi);
        // 推理模型：接口地址与密钥改为每个模型各自填写，隐藏共用的两个输入框与对应标签
        setFieldVisible(etBase, !multi);
        setFieldVisible(etKey, !multi);
        modelGroup.setVisibility(multi ? View.VISIBLE : View.GONE);
        // 生图模型高级设置只保留“附加请求参数”，温控等对图片接口无意义（advBox 子项顺序：0温度 1temp输入 2top 3top输入 4max 5max输入 6附加 7附加输入）
        boolean common = !S_IMAGE.equals(scope);
        for (int i = 0; i < advBox.getChildCount(); i++) {
            advBox.getChildAt(i).setVisibility(common || i >= 6 ? View.VISIBLE : View.GONE);
        }

        homeSv.setVisibility(View.GONE);
        detailSv.setAlpha(0f);
        detailSv.setTranslationX(dp(14));
        detailSv.setVisibility(View.VISIBLE);
        detailSv.animate().alpha(1f).translationX(0f)
                .setDuration(220L)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
                .start();
    }

    // ==================== 保存 ====================

    private void saveScope() {
        String base = etBase.getText().toString().trim();
        String key = etKey.getText().toString().trim();
        String model = etModel.getText().toString().trim();
        if (S_REASON.equals(curScope)) {
            if (draftModels.isEmpty()) {
                ToastUtil.show(ctx, "cfg_models_empty");
                return;
            }
            if (draftModels.size() > Config.MAX_MODELS) {
                ToastUtil.showFmt(ctx, "cfg_models_too_many" ,Config.MAX_MODELS);
                return;
            }
            for (Config.ModelCfg m : draftModels) {
                if (m.base.isEmpty() || m.key.isEmpty()) {
                    ToastUtil.showFmt(ctx, "cfg_model_need_all_one" ,m.name);
                    return;
                }
            }
            Config.setModelList(ctx, draftModels);
        } else if (S_VISION.equals(curScope)) {
            Config.setVisionBase(ctx, base);
            Config.setVisionKey(ctx, key);
            Config.setVisionModel(ctx, model);
        } else {
            Config.setImageBase(ctx, base);
            Config.setImageKey(ctx, key);
            Config.setImageModel(ctx, model);
        }
        // 推理模型的高级参数随模型卡片保存，不再写全局 scope
        if (!S_REASON.equals(curScope)) {
        Config.setAdvancedOn(ctx, curScope, advSw.isChecked());
        if (advSw.isChecked()) {
            if (!S_IMAGE.equals(curScope)) {
                Config.setAdvParam(ctx, curScope, "temperature", etTemp.getText().toString().trim());
                Config.setAdvParam(ctx, curScope, "top_p", etTopP.getText().toString().trim());
                Config.setAdvParam(ctx, curScope, "max_tokens", etMax.getText().toString().trim());
            } else {
                Config.setAdvParam(ctx, curScope, "temperature", "");
                Config.setAdvParam(ctx, curScope, "top_p", "");
                Config.setAdvParam(ctx, curScope, "max_tokens", "");
            }
            Config.setAdvParam(ctx, curScope, "extra", etExtra.getText().toString().trim());
        }
        }
        ToastUtil.show(ctx, "cfg_scope_saved");
        showHome();
    }

    private void saveAndGo() {
        if (!Config.isConfigured(ctx)) {
            ToastUtil.show(ctx, "cfg_need_key");
            return;
        }
        goMain();
    }

    private void goMain() {
        if (ctx != this) {
            // 平板弹窗模式：配置已落库，直接关闭弹窗即可（背后就是 MainActivity）
            closeAction.run();
            return;
        }
        Intent back = new Intent(ctx, MainActivity.class);
        back.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        ctx.startActivity(back);
        closeAction.run();
    }

}
