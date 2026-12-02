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
        if (configuration == null || !C.CLEARKEY_UUID.equals(configuration.scheme)) return fallback.get(mediaItem);
        String license = inlineKeyText(configuration.licenseUri == null ? "" : configuration.licenseUri.toString());
        if (license.isEmpty()) return fallback.get(mediaItem);
        synchronized (this) {
            if (cachedManager != null && Objects.equals(cachedLicense, license)) return cachedManager;
            boolean supported = FrameworkMediaDrm.isCryptoSchemeSupported(C.CLEARKEY_UUID);
            if (SpiderDebug.isEnabled()) SpiderDebug.log("player", "clearkey inline key license=%d bytes multiSession=%s deviceSupported=%s", license.length(), configuration.multiSession, supported);
            DefaultDrmSessionManager manager = new DefaultDrmSessionManager.Builder()
                    .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                    .setMultiSession(configuration.multiSession)
                    .build(new LocalMediaDrmCallback(license.getBytes(StandardCharsets.UTF_8)));
            manager.setMode(DefaultDrmSessionManager.MODE_PLAYBACK, configuration.getKeySetId());
            cachedLicense = license;
            cachedManager = manager;
            return manager;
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
