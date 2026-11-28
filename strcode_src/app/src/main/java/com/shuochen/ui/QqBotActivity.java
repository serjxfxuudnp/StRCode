package com.shuochen.ui;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.shuochen.R;
import com.shuochen.local.QqBot;
import com.shuochen.service.QqBotService;
import com.shuochen.util.Motion;
import com.shuochen.util.PillSwitch;
import com.shuochen.util.QqBotStore;
import com.shuochen.util.T;
import com.shuochen.util.ThemeUtil;
import com.shuochen.util.ToastUtil;

/**
 * QQ 机器人设置页：
 * 填写开放平台机器人的 AppID / AppSecret 完成对接，开关默认关闭。
 * 开启后由 QqBotService 维持长连接，消息交给当前配置的模型生成回复。
 */
public class QqBotActivity extends AppCompatActivity {

    // 宿主上下文与关闭动作：手机端=自身/finish，平板弹窗端=MainActivity/dismiss
    private android.app.Activity ctx = this;
    private Runnable closeAction = this::finish;

    private EditText appIdEt, secretEt;
    private PillSwitch enableSw;
    private PillSwitch sandboxSw;
    private PillSwitch autoAllowSw;
    private TextView statusTv, saveBtn;
    private Handler poller;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            refreshStatus();
            if (poller != null) poller.postDelayed(poll, 1000);
        }
    };

    private int dp(int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    private boolean dark() {
        return ThemeUtil.isDarkMode(ctx);
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildView());
        startPoller();
    }

    public static View buildDialog(final android.app.Activity host, final Runnable onClose) {
        QqBotActivity p = new QqBotActivity();
        p.ctx = host;
        p.closeAction = onClose;
        View v = p.buildView();
        v.setTag(p);   // 供宿主在 dismiss 时停止轮询
        p.startPoller();
        return v;
    }

    /** 启动状态轮询 */
    private void startPoller() {
        if (poller == null) poller = new Handler(Looper.getMainLooper());
        poller.removeCallbacks(poll);
        poller.post(poll);
    }

    /** 停止轮询（弹窗关闭时由外部调用 stopPoller） */
    public void stopPoller() {
        if (poller != null) poller.removeCallbacks(poll);
    }

    public View buildView() {
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setBackgroundColor(dark() ? 0xFF121016 : 0xFFFFFFFF);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(28));
        sv.addView(root, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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
        title.setText(T.get(ctx, "qqbot_title"));
        title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        root.addView(header);

        // 说明
        TextView desc = new TextView(ctx);
        desc.setText(T.get(ctx, "qqbot_desc"));
        desc.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        desc.setTextSize(13);
        desc.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(6);
        dlp.bottomMargin = dp(14);
        root.addView(desc, dlp);

        // 启用开关卡片
        LinearLayout swCard = card();
        LinearLayout swRow = new LinearLayout(ctx);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        swRow.setGravity(Gravity.CENTER_VERTICAL);
        swCard.addView(swRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout swTexts = new LinearLayout(ctx);
        swTexts.setOrientation(LinearLayout.VERTICAL);
        TextView swTitle = new TextView(ctx);
        swTitle.setText(T.get(ctx, "qqbot_enable"));
        swTitle.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        swTitle.setTextSize(15);
        swTexts.addView(swTitle);
        TextView swSub = new TextView(ctx);
        swSub.setText(T.get(ctx, "qqbot_enable_desc"));
        swSub.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        swSub.setTextSize(12);
        swSub.setPadding(0, dp(3), 0, 0);
        swTexts.addView(swSub);
        swRow.addView(swTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        enableSw = new PillSwitch(ctx);
        enableSw.setChecked(QqBotStore.isEnabled(ctx), false);
        enableSw.setOnSwitchListener(this::onToggle);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swLp.leftMargin = dp(12);
        swRow.addView(enableSw, swLp);
        root.addView(swCard, cardLp());

        // 沙箱环境（新机器人的群/单聊事件默认只在沙箱域名下发）
        LinearLayout sbCard = card();
        LinearLayout sbRow = new LinearLayout(ctx);
        sbRow.setOrientation(LinearLayout.HORIZONTAL);
        sbRow.setGravity(Gravity.CENTER_VERTICAL);
        sbCard.addView(sbRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout sbTexts = new LinearLayout(ctx);
        sbTexts.setOrientation(LinearLayout.VERTICAL);
        TextView sbTitle = new TextView(ctx);
        sbTitle.setText(T.get(ctx, "qqbot_sandbox"));
        sbTitle.setTextColor(ctx.getColor(R.color.text_primary));
        sbTitle.setTextSize(15);
        sbTexts.addView(sbTitle);
        TextView sbSub = new TextView(ctx);
        sbSub.setText(T.get(ctx, "qqbot_sandbox_desc"));
        sbSub.setTextColor(ctx.getColor(R.color.text_secondary));
        sbSub.setTextSize(12);
        sbSub.setPadding(0, dp(3), 0, 0);
        sbTexts.addView(sbSub);
        sbRow.addView(sbTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sandboxSw = new PillSwitch(ctx);
        sandboxSw.setCheckedNoCallback(QqBotStore.isSandbox(ctx));
        sandboxSw.setOnSwitchListener(this::onSandboxToggle);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.leftMargin = dp(12);
        sbRow.addView(sandboxSw, sbLp);
        root.addView(sbCard, cardLp());

        // 自动执行（高危 Shell 命令不再拒绝，直接放行；无 UI 可确认时使用）
        LinearLayout aaCard = card();
        LinearLayout aaRow = new LinearLayout(ctx);
        aaRow.setOrientation(LinearLayout.HORIZONTAL);
        aaRow.setGravity(Gravity.CENTER_VERTICAL);
        aaCard.addView(aaRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout aaTexts = new LinearLayout(ctx);
        aaTexts.setOrientation(LinearLayout.VERTICAL);
        TextView aaTitle = new TextView(ctx);
        aaTitle.setText(T.get(ctx, "qqbot_autoallow"));
        aaTitle.setTextColor(ctx.getColor(R.color.text_primary));
        aaTitle.setTextSize(15);
        aaTexts.addView(aaTitle);
        TextView aaSub = new TextView(ctx);
        aaSub.setText(T.get(ctx, "qqbot_autoallow_desc"));
        aaSub.setTextColor(ctx.getColor(R.color.text_secondary));
        aaSub.setTextSize(12);
        aaSub.setPadding(0, dp(3), 0, 0);
        aaTexts.addView(aaSub);
        aaRow.addView(aaTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        autoAllowSw = new PillSwitch(ctx);
        autoAllowSw.setCheckedNoCallback(QqBotStore.isAutoAllow(ctx));
        autoAllowSw.setOnSwitchListener(v -> QqBotStore.setAutoAllow(ctx, v));
        LinearLayout.LayoutParams aaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aaLp.leftMargin = dp(12);
        aaRow.addView(autoAllowSw, aaLp);
        root.addView(aaCard, cardLp());

        // AppID
        addLabel(root, T.get(ctx, "qqbot_appid"));
        appIdEt = input();
        appIdEt.setText(QqBotStore.getAppId(ctx));
        appIdEt.setHint(T.get(ctx, "qqbot_appid_hint"));
        appIdEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        root.addView(appIdEt);

        // AppSecret
        addLabel(root, T.get(ctx, "qqbot_secret"));
        secretEt = input();
        secretEt.setText(QqBotStore.getSecret(ctx));
        secretEt.setHint(T.get(ctx, "qqbot_secret_hint"));
        secretEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(secretEt);

        // 保存并连接
        saveBtn = new TextView(ctx);
        saveBtn.setText(T.get(ctx, "qqbot_connect"));
        saveBtn.setTextColor(ContextCompat.getColor(ctx, R.color.on_primary));
        saveBtn.setTextSize(15);
        saveBtn.setTypeface(null, Typeface.BOLD);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setPadding(0, dp(14), 0, dp(14));
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setCornerRadius(dp(24));
        btnBg.setColor(ContextCompat.getColor(ctx, R.color.primary));
        saveBtn.setBackground(btnBg);
        Motion.pressable(saveBtn);
        saveBtn.setOnClickListener(v -> save());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(18);
        root.addView(saveBtn, blp);

        // 状态
        statusTv = new TextView(ctx);
        statusTv.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        statusTv.setTextSize(13);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(12);
        root.addView(statusTv, slp);

        // 帮助卡片
        LinearLayout help = card();
        TextView helpTitle = new TextView(ctx);
        helpTitle.setText(T.get(ctx, "qqbot_help_title"));
        helpTitle.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        helpTitle.setTextSize(15);
        helpTitle.setTypeface(null, Typeface.BOLD);
        help.addView(helpTitle);
        TextView helpBody = new TextView(ctx);
        helpBody.setText(T.get(ctx, "qqbot_help_body"));
        helpBody.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        helpBody.setTextSize(13);
        helpBody.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(8);
        help.addView(helpBody, hlp);
        root.addView(help, cardLp());

        poller = new Handler(Looper.getMainLooper());
        refreshStatus();
        com.shuochen.util.TopScrim.apply(ctx, sv);
        return sv;
    }

    @Override protected void onResume() {
        super.onResume();
        startPoller();
    }

    @Override protected void onPause() {
        super.onPause();
        stopPoller();
    }

    private void onToggle(boolean on) {
        QqBotStore.setEnabled(ctx, on);
        if (!on) {
            QqBotService.stop(ctx);
        } else if (!QqBotStore.isConfigured(ctx)) {
            ToastUtil.show(ctx, "qqbot_need_params");
        } else {
            QqBotService.start(ctx);
        }
        refreshStatus();
    }

    /** 沙箱/正式切换：立即落库，启用中则在保存时按新域名重连 */
    private void onSandboxToggle(boolean sandbox) {
        QqBotStore.setSandbox(ctx, sandbox);
        if (QqBotStore.isEnabled(ctx) && QqBotStore.isConfigured(ctx)) {
            QqBot.stop(ctx);
            QqBotService.start(ctx);
        }
        refreshStatus();
    }

    private void save() {
        String appId = appIdEt.getText().toString().trim();
        String secret = secretEt.getText().toString().trim();
        if (appId.isEmpty() || secret.isEmpty()) {
            ToastUtil.show(ctx, "qqbot_need_params");
            return;
        }
        QqBotStore.setAppId(ctx, appId);
        QqBotStore.setSecret(ctx, secret);
        QqBotStore.setEnabled(ctx, enableSw.isChecked());
        ToastUtil.show(ctx, "qqbot_saved");
        if (enableSw.isChecked()) {
            // 参数可能变化，先断开再用新参数连接
            QqBot.stop(ctx);
            QqBotService.start(ctx);
        } else {
            QqBotService.stop(ctx);
        }
        refreshStatus();
    }

    private void refreshStatus() {
        if (statusTv == null) return;
        boolean enabled = QqBotStore.isEnabled(ctx);
        String st = QqBot.state();
        String text;
        int color = ContextCompat.getColor(ctx, R.color.text_secondary);
        if (!enabled) {
            text = T.get(ctx, "qqbot_status_idle");
        } else if (QqBot.ST_ONLINE.equals(st)) {
            text = T.get(ctx, "qqbot_status_online");
            color = ContextCompat.getColor(ctx, R.color.ok);
        } else if (QqBot.ST_ERROR.equals(st)) {
            text = T.get(ctx, "qqbot_status_error");
            color = ContextCompat.getColor(ctx, R.color.err);
        } else if (QqBot.ST_CONNECTING.equals(st)) {
            text = T.get(ctx, "qqbot_status_connecting");
        } else {
            text = T.get(ctx, "qqbot_status_connecting");
        }
        String d = QqBot.detail();
        if (d != null && !d.isEmpty() && !QqBot.ST_ONLINE.equals(st)) text = text + " · " + d;
        statusTv.setText(text);
        statusTv.setTextColor(color);
    }

    // ==================== 视图工具 ====================

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(24));
        bg.setColor(dark() ? 0xB81F1A2E : 0x99FFFFFF);
        bg.setStroke(dp(1), dark() ? 0x1FFFFFFF : 0x14FFFFFF);
        c.setBackground(bg);
        c.setPadding(dp(18), dp(14), dp(18), dp(14));
        return c;
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        return lp;
    }

    private void addLabel(LinearLayout root, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        tv.setTextSize(13);
        tv.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        lp.bottomMargin = dp(6);
        root.addView(tv, lp);
    }

    private EditText input() {
        EditText et = new EditText(ctx);
        et.setTextSize(15);
        et.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        et.setHintTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        et.setSingleLine(true);
        et.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(dark() ? 0xB81F1A2E : 0x99FFFFFF);
        bg.setStroke(dp(1), dark() ? 0x1FFFFFFF : 0x14FFFFFF);
        et.setBackground(bg);
        return et;
    }
}
