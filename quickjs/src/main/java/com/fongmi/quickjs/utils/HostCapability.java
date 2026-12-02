package com.fongmi.quickjs.utils;

/**
 * 宿主能力登记处：由 app 层在启动时写入真实探测结果，JS 运行时只读。
 *
 * <p>之所以放在这里而不是让 JS 层自己探测，是因为“能不能解 ClearKey”必须和播放层实际使用的
 * UUID 保持同一个来源，否则会出现脚本以为能解、播放器其实解不开的脱节。
 */
public final class HostCapability {

    private static volatile boolean clearKeyDrmSupported;

    private HostCapability() {
    }

    public static void setClearKeyDrmSupported(boolean supported) {
        clearKeyDrmSupported = supported;
    }

    public static boolean isClearKeyDrmSupported() {
        return clearKeyDrmSupported;
    }
}
