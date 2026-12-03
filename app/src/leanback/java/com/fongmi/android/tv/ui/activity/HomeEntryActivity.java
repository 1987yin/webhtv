package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import com.fongmi.android.tv.setting.Setting;

/**
 * 首页入口（启动器别名指向这里）。
 *
 * <p>按当前设定的布局一次性交给真正的首页，本身不建界面、不加载配置：
 * 定制布局直接落到 {@link HomeClassicActivity}，原生布局落到 {@link HomeActivity}。
 * 这样冷启动时只存在一个首页实例，不会再有"原生首页 inflate 完再转交、销毁时把
 * 定制首页正在用的 jar 装载/本地 HTTP 服务一起拆掉"的时序问题。</p>
 */
public class HomeEntryActivity extends Activity {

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
        startActivity(new Intent(getIntent()).setClass(this, target()));
        finish();
        overridePendingTransition(0, 0);
    }

    private Class<?> target() {
        return Setting.isHomeClassicLayout() ? HomeClassicActivity.class : HomeActivity.class;
    }
}
