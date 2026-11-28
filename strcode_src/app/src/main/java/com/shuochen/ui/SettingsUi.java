package com.shuochen.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;

import com.shuochen.R;
import com.shuochen.api.Api;
import com.shuochen.local.QqBot;
import com.shuochen.util.Avatar;
import com.shuochen.util.Config;
import com.shuochen.util.Motion;
import com.shuochen.util.QqBotStore;
import com.shuochen.util.RemoteAssets;
import com.shuochen.util.T;
import com.shuochen.util.ToastUtil;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 设置页 UI 构建器（宿主无关）：手机端由 SettingsActivity 用，平板端由真 Dialog 用。
 * 所有上下文都通过 host 注入，避免依赖某个具体 Activity 实例。
 */
public class SettingsUi {
    private final Activity host;
    private final Runnable onClose;
    private final Consumer<Intent> onNavigate;
    private final boolean dialogMode;
    private final int avatarReqCode;
    private ImageView settingsAvatar;

    public SettingsUi(Activity host, Runnable onClose, Consumer<Intent> onNavigate, boolean dialogMode) {
        this(host, onClose, onNavigate, dialogMode, 1003);
    }

    public SettingsUi(Activity host, Runnable onClose, Consumer<Intent> onNavigate,
                      boolean dialogMode, int avatarReqCode) {
        this.host = host;
        this.onClose = onClose;
        this.onNavigate = onNavigate;
        this.dialogMode = dialogMode;
        this.avatarReqCode = avatarReqCode;
    }

    private int dp(int v) {
        return Math.round(host.getResources().getDisplayMetrics().density * v);
    }

    /** 头像选择结果回调（转发给本构建器，手机端 Activity 用） */
    public void onAvatarPicked(android.net.Uri uri) {
        saveAvatarFromUri(uri);
    }

    /** 构建整页设置视图 */
    public View build() {
        ScrollView sv = new ScrollView(host);
        sv.setVerticalScrollBarEnabled(false);
        sv.setHorizontalScrollBarEnabled(false);
        if (dialogMode) {
            // 真 Dialog 模式：浅灰圆角底 + 纯白板块（window 本身透明，四周透出下层）
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(ContextCompat.getColor(host, R.color.settings_bg));
            bg.setCornerRadius(dp(24));
            sv.setBackground(bg);
        } else {
            sv.setBackgroundColor(ContextCompat.getColor(host, R.color.settings_bg));
        }
        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(14), dp(20), dp(24));
        sv.addView(root);

        // 顶部标题栏
        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(8), 0, dp(8));
        ImageButton back = new ImageButton(host);
        back.setImageResource(R.drawable.ic_back);
        back.setBackground(ContextCompat.getDrawable(host, R.drawable.icon_bg_solid));
        back.setOnClickListener(v -> onClose.run());
        header.addView(back);
        TextView title = new TextView(host);
        title.setText(T.get(host, "settings"));
        title.setTextColor(ContextCompat.getColor(host, R.color.text_primary));
        title.setTextSize(17);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(10), 0, 0, 0);
        header.addView(title, tlp);
        root.addView(header);

        // 用户卡片（带头像）—— 自绘纯白圆角，避免 MaterialCardView 在该主题下发灰
        LinearLayout userCard = makeCard();
        LinearLayout.LayoutParams uclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uclp.topMargin = dp(10);
        uclp.bottomMargin = dp(16);
        root.addView(userCard, uclp);

        LinearLayout userRow = new LinearLayout(host);
        userRow.setOrientation(LinearLayout.HORIZONTAL);
        userRow.setGravity(Gravity.CENTER_VERTICAL);
        userRow.setPadding(dp(16), dp(16), dp(16), dp(16));
        userCard.addView(userRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ImageView avatar = new ImageView(host);
        applyUserAvatar(avatar);
        settingsAvatar = avatar;
        avatar.setOnClickListener(v -> showAvatarChooser(avatar));
        userRow.addView(avatar, new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout userInfo = new LinearLayout(host);
        userInfo.setOrientation(LinearLayout.VERTICAL);
        userInfo.setPadding(dp(14), 0, 0, 0);
        TextView name = new TextView(host);
        name.setText(T.get(host, "settings_model"));
        name.setTextColor(ContextCompat.getColor(host, R.color.text_primary));
        name.setTextSize(16);
        name.setTypeface(null, Typeface.BOLD);
        userInfo.addView(name);
        String curModel = Config.getModel(host);
        LinearLayout modelRow = new LinearLayout(host);
        modelRow.setOrientation(LinearLayout.HORIZONTAL);
        modelRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView modelLogo = new ImageView(host);
        RemoteAssets.get().into(modelLogo, modelIconName(curModel, Config.isModelConfigured(host)));
        modelRow.addView(modelLogo, new LinearLayout.LayoutParams(dp(18), dp(18)));
        TextView email = new TextView(host);
        email.setText(curModel == null || curModel.isEmpty() ? T.get(host, "common_loading") : curModel);
        email.setTextColor(ContextCompat.getColor(host, R.color.text_secondary));
        email.setTextSize(12);
        email.setPadding(dp(6), 0, 0, 0);
        modelRow.addView(email);
        userInfo.addView(modelRow);
        userRow.addView(userInfo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // 各功能卡片（常规项）
        String cm = Config.getModel(host);
        clickableCard(root, "ic_pts", T.get(host, "settings_config_model"),
                cm == null || cm.isEmpty() ? T.get(host, "common_loading") : cm, this::openConfigModel);
        clickableCard(root, "ic_terminal", T.get(host, "nav_terminal"),
                T.get(host, "settings_terminal_val"), () -> nav(TerminalActivity.class));
        clickableCard(root, "ic_stats", T.get(host, "settings_stats"),
                T.get(host, "settings_stats_val"), () -> nav(StatsActivity.class));
        clickableCard(root, "ic_theme", T.get(host, "settings_theme"), themeValue(),
                () -> nav(ThemeActivity.class));
        clickableCard(root, "ic_notification", T.get(host, "settings_notification"),
                T.get(host, "settings_notification_val"), () -> nav(NotificationActivity.class));

        // 更多功能入口卡片：点击跳转到独立页面，展示 8 个进阶功能
        clickableCard(root, "ic_fold", T.get(host, "settings_more_features"),
                T.get(host, "settings_more_features_val"), () -> nav(MoreFeaturesActivity.class));

        card(root, "ic_version", T.get(host, "settings_version"), currentVersion());
        clickableCard(root, "ic_about", T.get(host, "settings_qqgroup"), "",
                () -> nav(AboutActivity.class));
        clickableCard(root, "ic_update", T.get(host, "settings_update"),
                T.get(host, "settings_update_val"), () -> checkUpdate(false));
        com.shuochen.util.TopScrim.apply(host, sv);
        return sv;
    }

    private void nav(Class<?> cls) {
        onNavigate.accept(new Intent(host, cls));
    }

    private void openConfigModel() {
        try {
            Intent i = new Intent(host, ConfigActivity.class);
            i.putExtra("force", true);
            onNavigate.accept(i);
        } catch (Throwable ignored) {
        }
    }

    private String themeValue() {
        String m = Config.getThemeMode(host);
        if ("light".equals(m)) return T.get(host, "theme_light");
        if ("dark".equals(m)) return T.get(host, "theme_dark");
        return T.get(host, "theme_follow");
    }

    private String voiceValue() {
        if (!Config.isVoiceEnabled(host)) return T.get(host, "settings_voice_off");
        if ("model".equals(Config.getVoiceMode(host))) return T.get(host, "settings_voice_model");
        return T.get(host, "settings_voice_system");
    }

    private String qqbotValue() {
        if (!QqBotStore.isEnabled(host)) return T.get(host, "settings_qqbot_off");
        String st = QqBot.state();
        if (QqBot.ST_ONLINE.equals(st)) return T.get(host, "settings_qqbot_on");
        if (QqBot.ST_ERROR.equals(st)) return T.get(host, "settings_qqbot_err");
        return T.get(host, "settings_qqbot_ing");
    }

    /** 自绘纯白圆角卡片：替代 MaterialCardView，避免其在当前主题下发灰/阴影难看 */
    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(ContextCompat.getColor(host, R.color.settings_card));
        card.setBackground(bg);
        return card;
    }

    private TextView card(LinearLayout body, String iconName, String title, String value) {
        LinearLayout c = makeCard();
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = dp(10);
        body.addView(c, clp);
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ImageView icon = new ImageView(host);
        RemoteAssets.get().into(icon, iconName);
        row.addView(icon, new LinearLayout.LayoutParams(dp(36), dp(36)));
        TextView tv = new TextView(host);
        tv.setText(title);
        tv.setTextColor(ContextCompat.getColor(host, R.color.text_primary));
        tv.setTextSize(15);
        tv.setPadding(dp(12), 0, 0, 0);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView val = new TextView(host);
        val.setText(value);
        val.setTextColor(ContextCompat.getColor(host, R.color.text_secondary));
        val.setTextSize(14);
        row.addView(val);
        return val;
    }

    private void clickableCard(LinearLayout body, String iconName, String title, String value, Runnable onClick) {
        card(body, iconName, title, value);
        int n = body.getChildCount();
        if (n > 0) {
            View c = body.getChildAt(n - 1);
            c.setClickable(true);
            c.setOnClickListener(v -> onClick.run());
        }
    }

    private void checkUpdate(boolean silentIfLatest) {
        // 正式检查更新：请求官方接口，对比版本后弹更新对话框
        com.shuochen.util.UpdateChecker.check(host, silentIfLatest);
    }

    private String currentVersion() {
        try {
            return host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private static String modelIconName(String model, boolean configured) {
        if (!configured || model == null) return "ic_model_default";
        String m = model.toLowerCase();
        if (containsAny(m, "codex")) return "provider_openai_codex";
        if (containsAny(m, "openrouter")) return "provider_openrouter";
        if (containsAny(m, "azure")) return "provider_azure_openai_responses";
        if (containsAny(m, "bedrock", "amazon")) return "provider_amazon_bedrock";
        if (containsAny(m, "workers")) return "provider_cloudflare_workers_ai";
        if (containsAny(m, "cloudflare")) return "provider_cloudflare_ai_gateway";
        if (containsAny(m, "vercel")) return "provider_vercel_ai_gateway";
        if (containsAny(m, "together")) return "provider_together";
        if (containsAny(m, "fireworks")) return "provider_fireworks";
        if (containsAny(m, "cerebras")) return "provider_cerebras";
        if (containsAny(m, "groq")) return "provider_groq";
        if (containsAny(m, "nvidia")) return "provider_nvidia";
        if (containsAny(m, "opencode")) return "provider_opencode";
        if (containsAny(m, "copilot", "github")) return "provider_github_copilot";
        if (containsAny(m, "openai", "gpt", "chatgpt")) return "provider_openai";
        if (containsAny(m, "anthropic", "claude")) return "provider_anthropic";
        if (containsAny(m, "google", "gemini")) return "provider_google";
        if (containsAny(m, "xai", "grok")) return "provider_xai";
        if (containsAny(m, "mistral")) return "provider_mistral";
        if (containsAny(m, "minimax")) return "provider_minimax";
        if (containsAny(m, "xiaomi", "小米")) return "provider_xiaomi";
        if (containsAny(m, "antling", "ant_ling", "ant-ling", "蚂蚁")) return "provider_ant_ling";
        if (containsAny(m, "moonshotai")) return "provider_moonshotai";
        if (containsAny(m, "qwen", "千问", "tongyi", "通义")) return "ic_model_qwen";
        if (containsAny(m, "zhipu", "glm", "智谱")) return "ic_model_zhipu";
        if (containsAny(m, "deepseek")) return "ic_model_deepseek";
        if (containsAny(m, "doubao", "豆包")) return "ic_model_doubao";
        if (containsAny(m, "kimi", "moonshot", "月之")) return "ic_model_kimi";
        if (containsAny(m, "ernie", "baidu", "wenxin", "文心", "一言")) return "ic_model_wenxin";
        if (containsAny(m, "tavily")) return "tavily_mark";
        return "ic_model_default";
    }

    private static boolean containsAny(String lower, String... keys) {
        for (String k : keys) if (lower.contains(k)) return true;
        return false;
    }

    // ==================== 头像 ====================

    private void showAvatarChooser(View anchor) {
        LinearLayout content = new LinearLayout(host);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackground(ContextCompat.getDrawable(host, R.drawable.menu_bg));
        content.setPadding(dp(6), dp(6), dp(6), dp(6));

        final PopupWindow pw = new PopupWindow(content, dp(200), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        pw.setFocusable(true);
        pw.setAnimationStyle(R.style.PopupAnim);

        int tint = ContextCompat.getColor(host, R.color.nav_icon_tint);
        content.addView(makeMenuItem(T.get(host, "avatar_local"), R.drawable.ic_avatar_local, tint,
                () -> { pw.dismiss(); pickAvatarLocal(); }));
        content.addView(makeMenuItem(T.get(host, "avatar_default"), R.drawable.ic_avatar_default, tint,
                () -> { pw.dismiss(); resetAvatar(); }));
        content.addView(makeMenuItem(T.get(host, "avatar_input_url"), R.drawable.ic_avatar_url, tint,
                () -> { pw.dismiss(); inputAvatarUrl(); }));

        pw.showAsDropDown(anchor, 0, 0);
    }

    /** 菜单项：图标 + 文字，图标按传入主题色染色（浅色黑 / 深色白） */
    private LinearLayout makeMenuItem(String text, int iconRes, int textColor, Runnable onClick) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(ContextCompat.getDrawable(host, R.drawable.menu_item_bg));
        row.setPadding(dp(11), dp(8), dp(14), dp(8));
        row.setMinimumHeight(dp(36));

        ImageView icon = new ImageView(host);
        icon.setImageResource(iconRes);
        icon.setColorFilter(textColor);
        row.addView(icon, new LinearLayout.LayoutParams(dp(16), dp(16)));

        TextView tv = new TextView(host);
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTextSize(14);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(12);
        row.addView(tv, tlp);

        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private void applyUserAvatar(ImageView iv) {
        if (iv == null) return;
        String src = Config.getAvatar(host);
        if (src == null || src.isEmpty()) {
            Avatar.circleUser(iv);
        } else if (src.startsWith("file:")) {
            Bitmap bmp = BitmapFactory.decodeFile(src.substring(5));
            if (bmp != null) setCircleBitmap(iv, bmp);
            else Avatar.circleUser(iv);
        } else if (src.startsWith("http")) {
            loadAvatarFromUrl(iv, src);
        } else {
            Avatar.circleUser(iv);
        }
    }

    private void setCircleBitmap(ImageView iv, Bitmap bmp) {
        try {
            RoundedBitmapDrawable d = RoundedBitmapDrawableFactory.create(host.getResources(), bmp);
            d.setCircular(true);
            d.setAntiAlias(true);
            iv.setImageDrawable(d);
        } catch (Exception ignored) {}
    }

    private void loadAvatarFromUrl(final ImageView iv, final String url) {
        new Thread(() -> {
            try {
                okhttp3.Request req = new okhttp3.Request.Builder().url(url).build();
                try (okhttp3.Response resp = Api.CLIENT.newCall(req).execute()) {
                    byte[] bytes = resp.body() != null ? resp.body().bytes() : null;
                    if (bytes != null && bytes.length > 0) {
                        final Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                        if (bmp != null) {
                            host.runOnUiThread(() -> setCircleBitmap(iv, bmp));
                            return;
                        }
                    }
                }
            } catch (Exception ignored) {}
            host.runOnUiThread(() -> Avatar.circleUser(iv));
        }).start();
    }

    private void pickAvatarLocal() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            host.startActivityForResult(Intent.createChooser(intent, T.get(host, "avatar_pick_title")), avatarReqCode);
        } catch (Exception e) {
            ToastUtil.show(host, "album_open_fail");
        }
    }

    private void saveAvatarFromUri(android.net.Uri uri) {
        try {
            java.io.InputStream is = host.getContentResolver().openInputStream(uri);
            if (is == null) { ToastUtil.show(host, "avatar_read_fail"); return; }
            byte[] bytes = readAllBytes(is);
            is.close();
            java.io.File f = new java.io.File(host.getFilesDir(), "avatar.jpg");
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(f)) {
                fos.write(bytes);
            }
            Config.setAvatar(host, "file:" + f.getAbsolutePath());
            if (settingsAvatar != null) applyUserAvatar(settingsAvatar);
            ToastUtil.show(host, "avatar_updated");
        } catch (Exception e) {
            ToastUtil.show(host, "avatar_set_fail");
        }
    }

    private byte[] readAllBytes(java.io.InputStream is) throws java.io.IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    private void inputAvatarUrl() {
        showInputDialog(T.get(host, "avatar_url_title"), T.get(host, "avatar_url_hint"), "",
                T.get(host, "common_ok"), (url, extra) -> {
                    url = url.trim();
                    if (!url.startsWith("http://") && !url.startsWith("https://")) {
                        ToastUtil.show(host, "avatar_url_bad");
                        return;
                    }
                    Config.setAvatar(host, url);
                    if (settingsAvatar != null) applyUserAvatar(settingsAvatar);
                    ToastUtil.show(host, "avatar_updated");
                });
    }

    private void resetAvatar() {
        Config.setAvatar(host, "");
        if (settingsAvatar != null) applyUserAvatar(settingsAvatar);
        ToastUtil.show(host, "avatar_reset_done");
    }

    private void showInputDialog(String title, String inputHint, String contentHint, String okText,
                                 BiConsumer<String, String> onDone) {
        LinearLayout content = new LinearLayout(host);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackground(ContextCompat.getDrawable(host, R.drawable.menu_bg));
        content.setPadding(dp(20), dp(16), dp(20), dp(12));
        TextView head = new TextView(host);
        head.setText(title);
        head.setTextColor(ContextCompat.getColor(host, R.color.text_primary));
        head.setTextSize(16);
        head.setTypeface(null, Typeface.BOLD);
        content.addView(head);
        final EditText etPath = new EditText(host);
        etPath.setHint(inputHint);
        etPath.setTextColor(ContextCompat.getColor(host, R.color.text_primary));
        etPath.setHintTextColor(ContextCompat.getColor(host, R.color.text_secondary));
        etPath.setTextSize(14);
        etPath.setSingleLine(true);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(12);
        content.addView(etPath, plp);
        final EditText etContent;
        if (contentHint != null && !contentHint.isEmpty()) {
            etContent = new EditText(host);
            etContent.setHint(contentHint);
            etContent.setTextColor(ContextCompat.getColor(host, R.color.text_primary));
            etContent.setHintTextColor(ContextCompat.getColor(host, R.color.text_secondary));
            etContent.setTextSize(14);
            etContent.setMinLines(3);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = dp(10);
            content.addView(etContent, clp);
        } else {
            etContent = null;
        }
        LinearLayout btns = new LinearLayout(host);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END);
        TextView cancel = new TextView(host);
        cancel.setText(T.get(host, "common_cancel"));
        cancel.setTextColor(ContextCompat.getColor(host, R.color.text_secondary));
        cancel.setTextSize(14);
        cancel.setPadding(dp(12), dp(10), dp(12), dp(10));
        btns.addView(cancel);
        TextView ok = new TextView(host);
        ok.setText(okText == null || okText.isEmpty() ? T.get(host, "common_ok") : okText);
        ok.setTextColor(ContextCompat.getColor(host, R.color.primary));
        ok.setTextSize(14);
        ok.setTypeface(null, Typeface.BOLD);
        ok.setPadding(dp(16), dp(10), dp(4), dp(10));
        btns.addView(ok);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(6);
        content.addView(btns, blp);
        android.app.Dialog d = centeredDialog(content);
        Motion.pressable(cancel);
        cancel.setOnClickListener(v -> d.dismiss());
        ok.setOnClickListener(v -> {
            String value = etPath.getText().toString().trim();
            if (value.isEmpty()) { ToastUtil.show(host, "common_input_empty"); return; }
            d.dismiss();
            onDone.accept(value, etContent == null ? "" : etContent.getText().toString());
        });
        d.show();
    }

    private android.app.Dialog centeredDialog(View content) {
        android.app.Dialog d = new android.app.Dialog(host);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        d.setContentView(content);
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) Math.min(host.getResources().getDimensionPixelSize(R.dimen.dialog_max_width),
                            host.getResources().getDisplayMetrics().widthPixels - dp(32)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
        }
        Motion.enterDialog(d, host);
        return d;
    }
}
