package com.shuochen.util;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.gson.JsonObject;
import com.shuochen.R;
import com.shuochen.api.Api;

/**
 * 检查更新（正式版）：请求官方接口，对比版本，发现新版本弹出更新对话框。
 * 宿主无关实现，手机全屏设置页与平板弹窗设置页共用同一套逻辑。
 */
public final class UpdateChecker {
    private UpdateChecker() {}

    /** 更新接口地址：带软件包名供服务端校验 */
    public static final String URL =
            "https://strcode.stryinl.xyz/api.php?package=com.shuochen";

    /**
     * @param silentIfLatest true 时若已是最新不提示（启动时自动检查）
     */
    public static void check(final Activity host, final boolean silentIfLatest) {
        Api.getPublic(host, URL, new Api.Cb() {
            @Override public void onOk(JsonObject o) {
                try {
                    if (!o.has("ok") || !o.get("ok").getAsBoolean()) {
                        if (!silentIfLatest) ToastUtil.show(host, "update_check_fail");
                        return;
                    }
                    int remoteCode = o.has("versionCode") ? o.get("versionCode").getAsInt() : -1;
                    String remoteName = o.has("versionName") && !o.get("versionName").isJsonNull()
                            ? o.get("versionName").getAsString() : "";
                    String downloadUrl = o.has("downloadUrl") && !o.get("downloadUrl").isJsonNull()
                            ? o.get("downloadUrl").getAsString() : "";
                    String changelog = o.has("changelog") && !o.get("changelog").isJsonNull()
                            ? o.get("changelog").getAsString() : "";
                    boolean force = o.has("force") && o.get("force").getAsBoolean();

                    int localCode = versionCode(host);
                    if (remoteCode > localCode) {
                        showUpdateDialog(host, remoteName, downloadUrl, changelog, force);
                    } else if (!silentIfLatest) {
                        ToastUtil.showFmt(host, "update_latest", versionName(host));
                    }
                } catch (Exception e) {
                    if (!silentIfLatest) ToastUtil.show(host, "update_check_fail");
                }
            }
            @Override public void onErr(String msg) {
                if (!silentIfLatest) ToastUtil.show(host, "update_check_fail");
            }
        });
    }

    private static int versionCode(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return -1;
        }
    }

    private static String versionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private static int dp(Context c, int v) {
        return Math.round(c.getResources().getDisplayMetrics().density * v);
    }

    /** 更新提示对话框（含更新说明） */
    private static void showUpdateDialog(final Activity host, final String latest,
                                         final String url, final String changelog,
                                         final boolean force) {
        LinearLayout content = new LinearLayout(host);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackground(ContextCompat.getDrawable(host, R.drawable.dialog_bg));
        content.setPadding(dp(host, 20), dp(host, 16), dp(host, 20), dp(host, 12));

        TextView title = new TextView(host);
        title.setText(T.fmt(host, "update_found_title", latest));
        title.setTextColor(ContextCompat.getColor(host, R.color.text_primary));
        title.setTextSize(16);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        content.addView(title);

        TextView msg = new TextView(host);
        String body = T.fmt(host, "update_found_body", versionName(host));
        if (changelog != null && !changelog.trim().isEmpty()) {
            body = body + "\n\n" + changelog;
        }
        msg.setText(body);
        msg.setTextColor(ContextCompat.getColor(host, R.color.text_secondary));
        msg.setTextSize(14);
        msg.setLineSpacing(dp(host, 3), 1.0f);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(host, 10);
        content.addView(msg, mlp);

        LinearLayout btns = new LinearLayout(host);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(host, 6);
        content.addView(btns, blp);

        if (!force) {
            TextView skip = new TextView(host);
            skip.setText(T.get(host, "update_skip"));
            skip.setTextColor(ContextCompat.getColor(host, R.color.text_secondary));
            skip.setTextSize(14);
            skip.setPadding(dp(host, 12), dp(host, 10), dp(host, 12), dp(host, 10));
            btns.addView(skip);
        }
        TextView go = new TextView(host);
        go.setText(T.get(host, "update_go"));
        go.setTextColor(ContextCompat.getColor(host, R.color.primary));
        go.setTextSize(14);
        go.setTypeface(null, android.graphics.Typeface.BOLD);
        go.setPadding(dp(host, 16), dp(host, 10), dp(host, 4), dp(host, 10));
        btns.addView(go);

        final Dialog d = new Dialog(host);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(content);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            w.setLayout((int) Math.min(host.getResources().getDimensionPixelSize(R.dimen.dialog_max_width),
                            host.getResources().getDisplayMetrics().widthPixels - dp(host, 32)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
        }
        Motion.enterDialog(d, host);
        d.setCanceledOnTouchOutside(!force);
        d.setCancelable(!force);

        if (!force) {
            ((TextView) btns.getChildAt(0)).setOnClickListener(v -> d.dismiss());
        }
        go.setOnClickListener(v -> {
            if (url == null || url.isEmpty()) {
                ToastUtil.show(host, "update_no_link");
                return;
            }
            d.dismiss();
            try {
                host.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception e) {
                ToastUtil.show(host, "update_link_fail");
            }
        });
        d.show();
    }
}
