package com.shuochen.ui;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.shuochen.R;
import com.shuochen.util.Config;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;
import com.shuochen.util.ToastUtil;

/**
 * 语音设置页：是否启用播报 + 播报方式（系统自带 / 模型合成）。
 * 播报触发时机：AI 完整回复结束后自动朗读。
 */
public class VoiceActivity extends AppCompatActivity {

    // 宿主上下文与关闭动作：手机端=自身/finish，平板弹窗端=MainActivity/dismiss
    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    private boolean modeModel;
    private boolean enabled;
    private VoiceSwitchView enabledSwitchView;
    private android.widget.SeekBar rateSeek;
    private TextView rateVal;
    private LinearLayout rateCard;
    private LinearLayout modeCard;
    private LinearLayout modelCard;
    private View modeSystemRow;
    private View modeModelRow;
    private TextView modeSystemVal;
    private TextView modeModelVal;
    private EditText ttsBase;
    private EditText ttsModel;
    private EditText ttsSpeaker;

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(buildView());
    }

    public static View buildDialog(final android.app.Activity host, final Runnable onClose) {
        VoiceActivity p = new VoiceActivity();
        p.ctx = host;
        p.closeAction = onClose;

        return p.buildView();
    }

    public View buildView() {
        boolean dark = ThemeUtil.isDarkMode(ctx);
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
                sv.setBackgroundColor(ContextCompat.getColor(ctx, R.color.surface));

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(24));
        sv.addView(root);

        // 顶部标题栏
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
        title.setText(T.get(ctx, "settings_voice"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        root.addView(header);

        // 说明
        TextView desc = new TextView(ctx);
        desc.setText(T.get(ctx, "voice_desc"));
        desc.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        desc.setTextSize(13);
        desc.setLineSpacing(dp(4), 1.0f);
        desc.setPadding(dp(4), dp(10), dp(4), dp(4));
        root.addView(desc);

        // ---------- 启用播报开关 ----------
        LinearLayout swCard = card();
        LinearLayout swRow = new LinearLayout(ctx);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        swRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView swLbl = new TextView(ctx);
        swLbl.setText(T.get(ctx, "voice_enabled"));
        swLbl.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        swLbl.setTextSize(15);
        swRow.addView(swLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        enabled = Config.isVoiceEnabled(ctx);
        enabledSwitchView = new VoiceSwitchView();
        enabledSwitchView.setChecked(enabled, false);
        enabledSwitchView.setOnSwitchListener(checked -> {
            enabled = checked;
            refreshVisibility();
        });
        swRow.addView(enabledSwitchView);
        swCard.addView(swRow);
        root.addView(swCard, cardLp());

        // ---------- 朗读语速 ----------
        rateCard = card();
        LinearLayout rateHead = new LinearLayout(ctx);
        rateHead.setOrientation(LinearLayout.HORIZONTAL);
        rateHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView rateLbl = new TextView(ctx);
        rateLbl.setText(T.get(ctx, "voice_rate"));
        rateLbl.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        rateLbl.setTextSize(15);
        rateHead.addView(rateLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rateVal = new TextView(ctx);
        rateVal.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
        rateVal.setTextSize(14);
        rateVal.setTypeface(null, Typeface.BOLD);
        rateHead.addView(rateVal);
        rateCard.addView(rateHead);
        rateSeek = new android.widget.SeekBar(ctx);
        // 50~200 映射 0.5~2.0 倍
        rateSeek.setMax(150);
        rateSeek.setProgress(Math.round(Config.getVoiceRate(ctx) * 100) - 50);
        rateCard.addView(rateSeek, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rateVal.setText(fmtRate(rateSeek.getProgress()));
        rateSeek.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar sb, int p, boolean fromUser) {
                rateVal.setText(fmtRate(p));
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar sb) {}
        });
        root.addView(rateCard, cardLp());

        // ---------- 播报方式 ----------
        modeCard = card();
        TextView modeTitle = new TextView(ctx);
        modeTitle.setText(T.get(ctx, "voice_mode"));
        modeTitle.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        modeTitle.setTextSize(15);
        modeTitle.setTypeface(null, Typeface.BOLD);
        modeCard.addView(modeTitle);

        modeSystemRow = modeOptionRow(modeCard, true);
        modeSystemVal = (TextView) modeSystemRow.getTag();
        modeModelRow = modeOptionRow(modeCard, false);
        modeModelVal = (TextView) modeModelRow.getTag();
        root.addView(modeCard, cardLp());

        // ---------- 模型合成参数 ----------
        modelCard = card();
        TextView modelTitle = new TextView(ctx);
        modelTitle.setText(T.get(ctx, "voice_model_config"));
        modelTitle.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        modelTitle.setTextSize(15);
        modelTitle.setTypeface(null, Typeface.BOLD);
        modelCard.addView(modelTitle);

        ttsBase = inputField(modelCard, T.get(ctx, "voice_tts_base"), Config.getVoiceTtsBase(ctx), T.get(ctx, "voice_tts_base_hint"));
        ttsModel = inputField(modelCard, T.get(ctx, "voice_model_name"), Config.getVoiceModel(ctx), T.get(ctx, "voice_model_name_hint"));
        ttsSpeaker = inputField(modelCard, T.get(ctx, "voice_speaker"), Config.getVoiceSpeaker(ctx), T.get(ctx, "voice_speaker_hint"));

        TextView tip = new TextView(ctx);
        tip.setText(T.get(ctx, "voice_model_tip"));
        tip.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        tip.setTextSize(12);
        tip.setLineSpacing(dp(3), 1.0f);
        tip.setPadding(dp(2), dp(8), dp(2), 0);
        modelCard.addView(tip);
        root.addView(modelCard, cardLp());

        // ---------- 保存 ----------
        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END);
        TextView save = new TextView(ctx);
        save.setText(T.get(ctx, "voice_save"));
        save.setTextColor(ContextCompat.getColor(ctx, R.color.on_primary));
        save.setTextSize(15);
        save.setTypeface(null, Typeface.BOLD);
        save.setPadding(dp(28), dp(10), dp(28), dp(10));
        GradientDrawable saveBg = new GradientDrawable();
        saveBg.setCornerRadius(dp(20));
        saveBg.setColor(ContextCompat.getColor(ctx, R.color.primary));
        save.setBackground(saveBg);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(14);
        btns.addView(save, slp);
        root.addView(btns);

        save.setOnClickListener(v -> {
            Config.setVoiceEnabled(ctx, enabled);
            Config.setVoiceRate(ctx, (50 + rateSeek.getProgress()) / 100f);
            Config.setVoiceMode(ctx, modeModel ? "model" : "system");
            Config.setVoiceTtsBase(ctx, textOf(ttsBase));
            Config.setVoiceModel(ctx, textOf(ttsModel));
            Config.setVoiceSpeaker(ctx, textOf(ttsSpeaker));
            ToastUtil.show(ctx, "voice_saved");
            closeAction.run();
        });

        modeModel = "model".equals(Config.getVoiceMode(ctx));
        refreshVisibility();
        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
    }

    private static String textOf(EditText et) {
        return et == null ? "" : et.getText().toString().trim();
    }

    /** 自绘胶囊开关：开=primary，关=浅灰底，滑块滑过 + 颜色渐变过渡动画 */
    private class VoiceSwitchView extends FrameLayout {

        interface SwitchListener {
            void onSwitch(boolean checked);
        }

        private final View slider;
        private final TextView tvOff;  // 左：关
        private final TextView tvOn;   // 右：开
        private boolean checked;
        private SwitchListener listener;

        private final int w = dp(116);
        private final int h = dp(38);
        private final int slidW = dp(56);
        private final int slideDist = w - slidW - dp(4);

        VoiceSwitchView() {
            super(ctx);
            setLayoutParams(new LinearLayout.LayoutParams(w, h));

            slider = new View(ctx);
            GradientDrawable sd = new GradientDrawable();
            sd.setCornerRadius(dp(17));
            sd.setColor(0xFFBDBDBD);
            slider.setBackground(sd);
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(slidW, dp(32));
            slp.leftMargin = dp(2);
            slp.topMargin = dp(2);
            addView(slider, slp);

            tvOff = switchText("关");
            FrameLayout.LayoutParams offLp = new FrameLayout.LayoutParams(w / 2, dp(36));
            offLp.leftMargin = dp(2);
            addView(tvOff, offLp);

            tvOn = switchText("开");
            FrameLayout.LayoutParams onLp = new FrameLayout.LayoutParams(w / 2, dp(36));
            onLp.leftMargin = dp(2) + slidW;
            addView(tvOn, onLp);

            setOnClickListener(v -> setChecked(!checked, true));
        }

        private TextView switchText(String text) {
            TextView tv = new TextView(ctx);
            tv.setText(text);
            tv.setGravity(Gravity.CENTER);
            tv.setTextSize(13);
            tv.setTypeface(null, Typeface.BOLD);
            return tv;
        }

        void setOnSwitchListener(SwitchListener l) {
            listener = l;
        }

        boolean isChecked() {
            return checked;
        }

        void setChecked(boolean on, boolean animate) {
            if (checked == on) return;
            checked = on;
            if (listener != null) listener.onSwitch(on);

            int sliderTo = on ? 0xFF2E7CF6 : 0xFFBDBDBD; // 开=品牌蓝、关=灰
            int primary = ContextCompat.getColor(ctx, R.color.switch_on);
            int onTxt = ContextCompat.getColor(ctx, R.color.on_primary);
            int offTxt = ContextCompat.getColor(ctx, R.color.text_secondary);
            int sliderFrom = on ? 0xFFBDBDBD : 0xFF2E7CF6;

            if (!animate) {
                slider.setTranslationX(on ? slideDist : 0f);
                ((GradientDrawable) slider.getBackground()).setColor(on ? primary : sliderTo);
                tvOn.setTextColor(on ? onTxt : offTxt);
                tvOff.setTextColor(on ? offTxt : onTxt);
                return;
            }

            slider.animate().translationX(on ? slideDist : 0f)
                    .setDuration(180L)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            animateColor(slider, sliderFrom, primary, 180L);
            if (on) {
                animateTextColor(tvOn, offTxt, onTxt, 180L);
                animateTextColor(tvOff, onTxt, offTxt, 180L);
            } else {
                animateTextColor(tvOn, onTxt, offTxt, 180L);
                animateTextColor(tvOff, offTxt, onTxt, 180L);
            }
        }

        private void animateColor(View v, int from, int to, long dur) {
            ValueAnimator va = ValueAnimator.ofObject(new ArgbEvaluator(), from, to);
            va.setDuration(dur);
            va.setInterpolator(new DecelerateInterpolator());
            va.addUpdateListener(a ->
                    ((GradientDrawable) v.getBackground()).setColor((Integer) a.getAnimatedValue()));
            va.start();
        }

        private void animateTextColor(TextView tv, int from, int to, long dur) {
            ValueAnimator va = ValueAnimator.ofObject(new ArgbEvaluator(), from, to);
            va.setDuration(dur);
            va.setInterpolator(new DecelerateInterpolator());
            va.addUpdateListener(a -> tv.setTextColor((Integer) a.getAnimatedValue()));
            va.start();
        }
    }

    private static String fmtRate(int progress) {
        float r = (50 + progress) / 100f;
        return String.format(java.util.Locale.CHINA, "%.2f×", r);
    }

    private void refreshVisibility() {
        boolean on = enabled;
        rateCard.setVisibility(on ? View.VISIBLE : View.GONE);
        modeCard.setVisibility(on ? View.VISIBLE : View.GONE);
        modelCard.setVisibility(on && modeModel ? View.VISIBLE : View.GONE);
        if (modeSystemRow != null) {
            modeSystemRow.setBackground(optionBg(!modeModel));
            modeModelRow.setBackground(optionBg(modeModel));
            if (modeSystemVal != null) {
                modeSystemVal.setVisibility(modeModel ? View.GONE : View.VISIBLE);
                modeModelVal.setVisibility(modeModel ? View.VISIBLE : View.GONE);
            }
        }
    }

    private android.graphics.drawable.Drawable optionBg(boolean selected) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(14));
        d.setColor(selected ? 0x2E666666 : 0x14000000);
        return d;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        boolean dark = ThemeUtil.isDarkMode(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(24));
        bg.setColor(dark ? 0xB81F1A2E : 0x99FFFFFF);
        bg.setStroke(dp(1), dark ? 0x1FFFFFFF : 0x14FFFFFF);
        card.setBackground(bg);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        return card;
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        return lp;
    }

    private View modeOptionRow(LinearLayout card, boolean isSystem) {
        final boolean flag = isSystem;
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(0x14000000);
        row.setBackground(bg);

        TextView name = new TextView(ctx);
        name.setText(T.get(ctx, isSystem ? "voice_mode_system" : "voice_mode_model"));
        name.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        name.setTextSize(14);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView sel = new TextView(ctx);
        sel.setText(T.get(ctx, isSystem ? "voice_sel_system" : "voice_sel_model"));
        sel.setTextColor(ContextCompat.getColor(ctx, R.color.primary));
        sel.setTextSize(13);
        sel.setTypeface(null, Typeface.BOLD);
        sel.setVisibility(View.GONE);
        row.addView(sel);
        row.setTag(sel);

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(10);
        card.addView(row, rlp);

        row.setOnClickListener(v -> {
            modeModel = !flag;
            refreshVisibility();
        });
        return row;
    }

    private EditText inputField(LinearLayout card, String label, String value, String hint) {
        TextView lbl = new TextView(ctx);
        lbl.setText(label);
        lbl.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        lbl.setTextSize(12.5f);
        lbl.setPadding(dp(2), dp(10), dp(2), 0);
        card.addView(lbl);

        EditText et = new EditText(ctx);
        et.setBackground(ContextCompat.getDrawable(ctx, R.drawable.menu_bg));
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        et.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        et.setHintTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        et.setTextSize(14);
        et.setSingleLine(true);
        if (value != null && !value.isEmpty()) et.setText(value);
        et.setHint(hint);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        card.addView(et, lp);
        return et;
    }
}