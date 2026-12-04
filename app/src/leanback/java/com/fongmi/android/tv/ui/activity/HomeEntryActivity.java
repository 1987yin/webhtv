package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.setting.Setting;
import com.github.catvod.crawler.SpiderDebug;

/**
 * 首页入口（启动器别名指向这里）。
 *
 * <p>按当前设定的布局一次性交给真正的首页，本身不建界面、不加载配置：
 * 定制布局直接落到 {@link HomeClassicActivity}，原生布局落到 {@link HomeActivity}。
 * 这样冷启动时只存在一个首页实例，不会再有"原生首页 inflate 完再转交、销毁时把
 * 定制首页正在用的 jar 装载/本地 HTTP 服务一起拆掉"的时序问题。</p>
 *
 * <p>退出时机是关键：本类不能在 startActivity 之后立刻 finish，否则目标页还没入栈、
 * 任务栈已经空了，系统/桌面会把 LAUNCHER Intent 重新投递，同一个入口会反复
 * create → destroy。这里改成"目标页盖住本页（onStop）才退出"，再加 3 秒兜底。</p>
 */
public class HomeEntryActivity extends Activity {

    private static final long FINISH_FALLBACK_MS = 3000;
    private final Runnable mFinishFallback = () -> {
        if (!isFinishing() && !isDestroyed()) {
            SpiderDebug.log("startup", "home entry finish fallback");
            finish();
        }
    };

    /**
     * 应用内回首页：直接指向当前设定的首页布局，不经过本类。
     */
    public static Intent intent(Context context) {
        Class<?> target = Setting.isHomeClassicLayout() ? HomeClassicActivity.class : HomeActivity.class;
        return new Intent(context, target);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Class<?> target = target();
        SpiderDebug.log("startup", "home entry handoff target=%s fallback=%sms", target.getSimpleName(), String.valueOf(FINISH_FALLBACK_MS));
        try {
            startActivity(new Intent(getIntent()).setClass(this, target));
        } catch (Throwable e) {
            SpiderDebug.log("startup", "home entry start failed target=%s type=%s msg=%s", target.getSimpleName(), e.getClass().getSimpleName(), String.valueOf(e.getMessage()));
        }
        overridePendingTransition(0, 0);
        App.post(mFinishFallback, FINISH_FALLBACK_MS);
    }

    @Override
    protected void onStop() {
        super.onStop();
        // 目标首页已经把本页盖住，说明它真的起来了，这时候退出最安全。
        if (!isFinishing()) {
            SpiderDebug.log("startup", "home entry finish on stop");
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        App.post(mFinishFallback, -1);
        super.onDestroy();
    }

    private Class<?> target() {
        return Setting.isHomeClassicLayout() ? HomeClassicActivity.class : HomeActivity.class;
    }
}
