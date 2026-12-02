package com.fongmi.android.tv.player.exo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager;
import androidx.media3.exoplayer.drm.DefaultDrmSessionManagerProvider;
import androidx.media3.exoplayer.drm.DrmSessionManager;
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider;
import androidx.media3.exoplayer.drm.FrameworkMediaDrm;
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback;

import com.github.catvod.crawler.SpiderDebug;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * 源把 ClearKey 的密钥直接写在 {@code drm.key} 里（形如 {@code {"keys":[{"kid":"…","k":"…"}]}}）时的解码入口。
 *
 * <p>这段文本不是许可证地址。Media3 默认的 {@link DefaultDrmSessionManagerProvider} 会把
 * {@code licenseUri} 当成 URL 交给 {@code HttpMediaDrmCallback} 去请求，JSON 当 URL 打开必然失败，
 * 所以这类源在旧实现下表现为 DRM 会话起不来、或是被源自身的环境探测挡在代理路径上。
 *
 * <p>这里只处理一种情况：scheme 是 ClearKey 且 licenseUri 是内联密钥。改用
 * {@link LocalMediaDrmCallback} 把密钥本身当作 key response 交给 MediaDrm；其余情况
 * （真正的 license 地址、Widevine、PlayReady）原样交给默认 provider，不受影响。
 */
public final class ClearKeyDrmSessionManagerProvider implements DrmSessionManagerProvider {

    private final DrmSessionManagerProvider fallback = new DefaultDrmSessionManagerProvider();
    @Nullable private String cachedLicense;
    @Nullable private DrmSessionManager cachedManager;

    @NonNull
    @Override
    public DrmSessionManager get(@NonNull MediaItem mediaItem) {
        MediaItem.DrmConfiguration configuration = mediaItem.localConfiguration == null ? null : mediaItem.localConfiguration.drmConfiguration;
        if (configuration == null) {
            log("skip reason=no-drm uri=%s", itemUrl(mediaItem));
            return fallback.get(mediaItem);
        }
        if (!C.CLEARKEY_UUID.equals(configuration.scheme)) {
            log("skip reason=not-clearkey scheme=%s keySetId=%s", configuration.scheme, configuration.getKeySetId());
            return fallback.get(mediaItem);
        }
        String license = inlineKeyText(configuration.licenseUri == null ? "" : configuration.licenseUri.toString());
        if (license.isEmpty()) {
            // 走到这里说明源给了 clearkey 但不是内联密钥（多半是真正的 license 地址），交回默认 provider。
            log("skip reason=not-inline-key licenseUri=%s", configuration.licenseUri);
            return fallback.get(mediaItem);
        }
        synchronized (this) {
            if (cachedManager != null && Objects.equals(cachedLicense, license)) {
                log("reuse key=%s", describe(license));
                return cachedManager;
            }
            boolean supported = FrameworkMediaDrm.isCryptoSchemeSupported(C.CLEARKEY_UUID);
            log("build %s multiSession=%s deviceSupported=%s", describe(license), configuration.multiSession, supported);
            try {
                DefaultDrmSessionManager manager = new DefaultDrmSessionManager.Builder()
                        .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                        .setMultiSession(configuration.multiSession)
                        .build(new LocalMediaDrmCallback(license.getBytes(StandardCharsets.UTF_8)));
                manager.setMode(DefaultDrmSessionManager.MODE_PLAYBACK, configuration.getKeySetId());
                cachedLicense = license;
                cachedManager = manager;
                log("ready %s", describe(license));
                return manager;
            } catch (Throwable error) {
                // 建不出会话时把原因留在日志里，再退回默认 provider（它会按 license 地址走 HTTP，
                // 通常也会失败，但失败原因会由播放错误链路记下来，不再是一句“起不来”）。
                log("build-failed %s error=%s:%s", describe(license), error.getClass().getSimpleName(), error.getMessage());
                return fallback.get(mediaItem);
            }
        }
    }

    private static void log(String format, Object... args) {
        if (SpiderDebug.isEnabled()) SpiderDebug.log("player", "clearkey " + format, args);
    }

    private static String itemUrl(MediaItem mediaItem) {
        return mediaItem.localConfiguration == null ? "-" : String.valueOf(mediaItem.localConfiguration.uri);
    }

    /**
     * 只报“几条密钥、KID 是什么、密钥多少字节”，不把密钥本体写进日志。
     */
    private static String describe(String license) {
        try {
            org.json.JSONObject root = new org.json.JSONObject(license);
            org.json.JSONArray keys = root.optJSONArray("keys");
            if (keys == null || keys.length() == 0) return "keys=0 len=" + license.length();
            StringBuilder text = new StringBuilder("keys=").append(keys.length());
            for (int i = 0; i < keys.length(); i++) {
                org.json.JSONObject key = keys.optJSONObject(i);
                if (key == null) continue;
                text.append(" [").append(i).append("] kid=").append(key.optString("kid", "-"))
                        .append(" kLen=").append(key.optString("k", "").length())
                        .append(" kty=").append(key.optString("kty", "-"));
            }
            return text.toString();
        } catch (Throwable error) {
            return "parse-failed len=" + license.length() + " head=" + license.substring(0, Math.min(24, license.length())) + " error=" + error.getClass().getSimpleName();
        }
    }

    /**
     * 内联密钥就是一段 JWK 集；真正的 license 地址不会以 { 开头。
     *
     * <p>licenseUri 在 Media3 里会被 {@code Uri.parse} 处理一遍，万一其中的引号被转义就成了
     * 非 JSON，所以原文不像 JSON 时再尝试解码一次；两者都不像就交回默认 provider。
     */
    private static String inlineKeyText(String license) {
        String text = license.trim();
        if (looksLikeJwk(text)) return text;
        try {
            String decoded = android.net.Uri.decode(text).trim();
            if (looksLikeJwk(decoded)) return decoded;
        } catch (RuntimeException ignored) {
        }
        return "";
    }

    private static boolean looksLikeJwk(String text) {
        return text.startsWith("{") && text.contains("\"keys\"");
    }
}
