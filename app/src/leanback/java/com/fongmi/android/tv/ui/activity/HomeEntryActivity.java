package com.fongmi.android.tv.ui.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import com.fongmi.android.tv.setting.Setting;

/**
 * 首页入口：按设置把启动 Intent 原样转交给当前选择的首页布局。
 *
 * <p>它不是首页本身，只做转发，因此必须是最轻的 Activity：不继承 BaseActivity，
 * 否则转发前就会把另一套首页的布局、适配器和 ViewModel 全部初始化一遍，
 * 冷启动白付一份成本，还会闪一下不该出现的界面。</p>
 *
 * <p>转发必须在 super.onCreate 之后：Activity 生命周期要求先走父类，否则系统直接抛
 * SuperNotCalledException 崩掉。</p>
 */
public class HomeEntryActivity extends Activity {

    private static Class<? extends Activity> target() {
        return Setting.isHomeClassicLayout() ? HomeClassicActivity.class : HomeActivity.class;
    }

    /**
     * 应用内回首页统一走这里：直接指向当前设定的首页布局，不再经过转发层。
     */
    public static Intent intent(Context context) {
        return new Intent(context, target());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 原样带上启动 Intent（搜索、历史/收藏快捷方式、视频打开等入口都靠它区分），只换目标类。
        startActivity(new Intent(getIntent()).setClass(this, target()));
        finish();
        overridePendingTransition(0, 0);
    }
}
