package com.fongmi.android.tv.ui.activity;

import android.content.Context;
import android.content.Intent;

import com.fongmi.android.tv.setting.Setting;

/**
 * 首页路由（纯工具类，不是 Activity）。
 *
 * <p>启动器入口不再走"空壳 Activity 转发"，而是由 {@code AndroidManifest.xml} 里的两组
 * activity-alias 直接指向目标首页（原生 {@link HomeActivity} / 定制 {@link HomeClassicActivity}），
 * 由 {@code AppBranding#applyLauncherIcon} 在冷启动与切换布局时按设置只启用其中一个。
 * 这样冷启动时只会创建一个首页实例，不存在"建界面→finish→再建界面"的空栈窗口。</p>
 */
public final class HomeEntryActivity {

    private HomeEntryActivity() {
    }

    /** 应用内回首页：直接指向当前设定的首页布局。 */
    public static Intent intent(Context context) {
        return new Intent(context, target());
    }

    public static Class<?> target() {
        return Setting.isHomeClassicLayout() ? HomeClassicActivity.class : HomeActivity.class;
    }
}
