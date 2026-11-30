package com.fongmi.android.tv.server;

import com.fongmi.android.tv.service.PlaybackService;
import com.fongmi.android.tv.player.PlaybackRouteRegistry;
import com.fongmi.android.tv.utils.Task;
import com.github.catvod.Proxy;
import com.github.catvod.crawler.SpiderDebug;
import com.github.catvod.utils.Util;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Collections;

public class Server {

    private volatile PlaybackService service;
    private volatile Nano nano;
    private volatile LanTlsServer lan;
    /** 上一次启动 TLS 接收失败的原因；用于在「局域网控制授权」里显示具体原因，不再静默失败。 */
    private volatile String lanError = "";
    private long lanGeneration;
    private boolean lanStarting;
    private volatile boolean manage;
    private PlaybackRouteRegistry.Registration routeRegistration;

    private static class Loader {
        static volatile Server INSTANCE = new Server();
    }

    public static Server get() {
        return Loader.INSTANCE;
    }

    public PlaybackService getService() {
        return service;
    }

    public synchronized void setService(PlaybackService service) {
        this.service = service;
    }

    public synchronized void clearService(PlaybackService expected) {
        if (service == expected) service = null;
    }

    public boolean isRunning() {
        return nano != null;
    }

    public int getLanPort() {
        LanTlsServer ready = lan;
        return ready == null ? 0 : ready.getListeningPort();
    }

    public String getLanFingerprint() {
        LanTlsServer ready = lan;
        return ready == null ? "" : ready.fingerprint;
    }

    public String getLanError() {
        return lanError;
    }

    public String getAddress() {
        return getAddress(false);
    }

    public String getAddress(int tab) {
        return getAddress(false) + "?tab=" + tab;
    }

    public String getAddress(String path) {
        return getAddress(true) + path;
    }

    /** 本机所有可用的 IPv4 监听地址：电视常有线/无线并存，手机只有连到其中之一才通。 */
    public String getAddresses() {
        if (Proxy.getPort() <= 0) start();
        StringBuilder builder = new StringBuilder();
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback()) continue;
                for (InetAddress address : Collections.list(nif.getInetAddresses())) {
                    if (!(address instanceof Inet4Address) || address.isLoopbackAddress() || address.isLinkLocalAddress()) continue;
                    if (builder.length() > 0) builder.append(" / ");
                    builder.append("http://").append(address.getHostAddress()).append(':').append(Proxy.getPort());
                }
            }
        } catch (SocketException ignored) {
            // 枚举失败就退回单地址，不让授权页因此打不开
        }
        return builder.length() == 0 ? getAddress() : builder.toString();
    }

    public String getAddress(boolean local) {
        // 自愈：./ 与 clan:// 链接经 UrlUtil.convert 走到这里拼端口。端口无效说明服务
        // 没起来（如启动早期 start 失败被吞），此时现场补启动一次，避免拼出
        // http://127.0.0.1:-1/... 坏地址（PQ 源 jar/ext 由此加载失败）。start 幂等。
        if (Proxy.getPort() <= 0) start();
        return "http://" + (local ? "127.0.0.1" : hostAddress()) + ":" + Proxy.getPort();
    }

    /** 本机对局域网上报的地址。 */
    public String getHost() {
        return hostAddress();
    }

    /**
     * 上报给其它设备的本机 IPv4。
     * <p>不能直接用 catvod 的 Util.getIp()：它按接口名取第一个 IPv4，既不过滤链路本地地址，
     * 也不管接口是否真的连通。电视上有线/无线并存或存在虚拟接口时，会把 169.254.x.x 或
     * 手机访问不到的地址上报出去——对端因此连不上接收端，表现就是“只有重试”而接收端
     * 一条请求都收不到。这里优先取私有网段、排除回环与链路本地，wlan 优先。
     */
    private static String hostAddress() {
        String wlan = null;
        String other = null;
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nif.isUp() || nif.isLoopback()) continue;
                for (InetAddress address : Collections.list(nif.getInetAddresses())) {
                    if (!(address instanceof Inet4Address) || address.isLoopbackAddress() || address.isLinkLocalAddress()) continue;
                    String ip = address.getHostAddress();
                    if (ip == null || ip.startsWith("169.254.")) continue;
                    boolean privateNet = ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.");
                    String name = nif.getName() == null ? "" : nif.getName();
                    if (privateNet && name.startsWith("wlan")) {
                        if (wlan == null) wlan = ip;
                    } else if (privateNet) {
                        if (other == null) other = ip;
                    } else if (other == null) {
                        other = ip;
                    }
                }
            }
        } catch (SocketException ignored) {
            // 枚举失败退回旧实现，不阻塞投屏
        }
        if (wlan != null) return wlan;
        if (other != null) return other;
        return Util.getIp();
    }

    public synchronized void startManage() {
        manage = true;
        start();
    }

    public synchronized void stopManage() {
        manage = false;
        if (service == null) stop();
    }

    public synchronized void start() {
        if (nano != null) {
            if (lan == null && !lanStarting) startLan(nano, nano.getListeningPort() + LanTlsPolicy.PORT_OFFSET);
            return;
        }
        for (int i = LanTlsPolicy.FIRST_HTTP_PORT; i <= LanTlsPolicy.LAST_HTTP_PORT; i++) {
            try {
                nano = new Nano(i);
                nano.start(500);
                Proxy.set(i);
                if (routeRegistration != null) routeRegistration.close();
                routeRegistration = PlaybackRouteRegistry.registerAppService(i, PlaybackRouteRegistry.AppOwner.MAIN_SERVER);
                startLan(nano, i + LanTlsPolicy.PORT_OFFSET);
                SpiderDebug.log("server", "started port=%d", i);
                break;
            } catch (Throwable e) {
                nano = null;
                // 静默吞异常曾让端口一直是 -1 且无从排查；至少把失败原因写进调试日志。
                SpiderDebug.log("server", "start failed port=%d error=%s", i, e.toString());
            }
        }
        if (nano == null) SpiderDebug.log("server", "start failed all ports 9978-9998");
    }

    private void startLan(Nano expected, int port) {
        long generation = ++lanGeneration;
        lanStarting = true;
        Task.execute(() -> {
            LanTlsServer candidate = null;
            LanTlsIdentity identity = null;
            try {
                identity = LanTlsIdentity.load();
                candidate = new LanTlsServer(port, identity);
                synchronized (this) {
                    if (nano != expected || lanGeneration != generation) return;
                    candidate.start(LanTlsPolicy.HEADER_TIMEOUT_MS);
                    lan = candidate;
                    lanError = "";
                    // 成功也要留痕：不然日志里只有失败，成功时无从判断端口和指纹是否就绪
                    SpiderDebug.log("lan", "TLS 接收已启动 port=%d pin=%s", port, identity == null ? "" : identity.fingerprint);
                    candidate = null;
                }
            } catch (Exception e) {
                lanError = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
                SpiderDebug.log("lan", "TLS 接收未启动：%s", lanError);
            } finally {
                try {
                    if (candidate != null) candidate.stop();
                } finally {
                    synchronized (this) {
                        if (lanGeneration == generation) lanStarting = false;
                    }
                }
            }
        });
    }

    public void stop() {
        Nano expected = nano;
        Task.execute(() -> {
            synchronized (this) {
                if (manage || service != null || nano != expected) return;
                stopNow();
            }
        });
    }

    public synchronized void shutdown() {
        manage = false;
        service = null;
        stopNow();
    }

    private void stopNow() {
        lanGeneration++;
        lanStarting = false;
        LanTlsServer previousLan = lan;
        lan = null;
        if (previousLan != null) previousLan.stop();
        if (nano != null) nano.stop();
        nano = null;
        if (routeRegistration != null) routeRegistration.close();
        routeRegistration = null;
    }
}
