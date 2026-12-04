package com.fongmi.android.tv.ui.dialog;

import android.text.TextUtils;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.server.webplayer.WebPlayerToken;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.Util;
import com.github.catvod.crawler.SpiderDebug;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;

/**
 * 网播服务入口弹窗：给出可复制的带令牌链接，支持重新生成令牌。
 * <p>
 * 兜底：服务端口还没就绪（刚冷启动、用户直接点菜单）时，不弹坏地址，
 * 只提示先播放一次或打开管理页面；令牌生成失败时同样给出明确提示而不是空链接。
 */
public final class WebPlayerDialog {

    private WebPlayerDialog() {
    }

    public static void show(FragmentActivity activity) {
        if (activity == null || activity.isFinishing()) return;
        try {
            String url = buildUrl();
            if (TextUtils.isEmpty(url)) {
                Notify.show(R.string.web_player_no_server);
                return;
            }
            showDialog(activity, url);
        } catch (Throwable e) {
            SpiderDebug.log("webplayer", "dialog failed: %s", e.getMessage());
            Notify.show(R.string.web_player_no_server);
        }
    }

    private static void showDialog(FragmentActivity activity, String url) {
        String message = activity.getString(R.string.web_player_desc) + "\n\n" + url;
        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.web_player_title)
                .setMessage(message)
                .setPositiveButton(R.string.web_player_copy, (d, which) -> copy(url))
                .setNeutralButton(R.string.web_player_regen, null)
                .setNegativeButton(R.string.dialog_negative, null)
                .create();
        dialog.setOnShowListener(d -> {
            // 中性按钮走二次确认逻辑：重新生成后当前弹窗里的链接就失效了，
            // 必须把新链接刷新出来，否则用户复制到的还是旧令牌。
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> regenerate(activity, dialog, message));
        });
        dialog.show();
    }

    private static void regenerate(FragmentActivity activity, AlertDialog dialog, String oldMessage) {
        try {
            String token = WebPlayerToken.regenerate();
            if (TextUtils.isEmpty(token)) {
                Notify.show(R.string.web_player_no_server);
                return;
            }
            String url = buildUrl(token);
            if (TextUtils.isEmpty(url)) {
                Notify.show(R.string.web_player_no_server);
                return;
            }
            if (dialog.isShowing() && dialog.getWindow() != null) {
                // AlertDialog 一旦 show 就无法再改 message，这里退化为"关掉旧的、弹新的"，
                // 保证用户看到的永远是当前有效的令牌。
                dialog.dismiss();
            }
            Notify.show(R.string.web_player_regen_done);
            showDialog(activity, url);
        } catch (Throwable e) {
            SpiderDebug.log("webplayer", "regenerate failed: %s", e.getMessage());
            Notify.show(R.string.web_player_no_server);
        }
    }

    private static void copy(String url) {
        try {
            Util.copy(url);
            Notify.show(R.string.web_player_copy_done);
        } catch (Throwable e) {
            SpiderDebug.log("webplayer", "copy failed: %s", e.getMessage());
            Notify.show(R.string.web_player_copy_failed);
        }
    }

    private static String buildUrl() {
        return buildUrl(WebPlayerToken.get());
    }

    /**
     * 链接形如 http://192.168.1.5:9978/webplayer?k=<token>。
     * 地址取自 Server，端口没就绪时 Server.getAddress 会同步等待一小会儿；
     * 仍然拿不到有效端口就直接返回空串，由调用方提示，不拼出 : -1 的坏链接。
     */
    private static String buildUrl(String token) {
        if (TextUtils.isEmpty(token)) return "";
        try {
            String base = Server.get().getAddress(false);
            if (TextUtils.isEmpty(base) || base.contains(":-1") || base.contains("://:")) base = Server.get().getAddress(true);
            if (TextUtils.isEmpty(base) || base.contains(":-1") || base.contains("://:")) return "";
            return base.replaceAll("/+$", "") + com.fongmi.android.tv.server.webplayer.WebPlayerApi.PATH + "?k=" + token;
        } catch (Throwable e) {
            SpiderDebug.log("webplayer", "build url failed: %s", e.getMessage());
            return "";
        }
    }
}
