package com.fongmi.android.tv.ui.activity;

/**
 * 首页实例存活计数（电视端两套首页共用）。
 *
 * <p>切换布局时新首页先 {@code onCreate}、旧首页后 {@code onDestroy}，两者会短暂同时存活。
 * {@code VodConfig}/{@code BaseLoader}/{@code Server} 都是进程级共享资源，只能由"最后一个离开的首页"
 * 释放；否则旧实例的清理会把新首页刚装配好的 jar 装载（{@code csp_XBPQ} 依赖 {@code ./jars/XBPQ.jar}）
 * 连同站点一起清空，表现为 PQ 站点全部消失、JS/PY（{@code clan://} 纯文件）照旧。
 */
public final class HomeSessions {

    private static int live;

    private HomeSessions() {
    }

    public static void enter() {
        live++;
    }

    /**
     * @return true 表示这是最后一个存活的首页实例，共享资源可以安全释放；false 表示还有别的首页在用。
     */
    public static boolean leave() {
        if (live > 0) live--;
        return live == 0;
    }

    public static int count() {
        return live;
    }
}
