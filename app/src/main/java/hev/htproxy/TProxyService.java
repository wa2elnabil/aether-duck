package hev.htproxy;

/**
 * Minimal Java binding for the hev-socks5-tunnel JNI entrypoints.
 *
 * <p>The native library registers these methods on this exact class name in
 * {@code JNI_OnLoad}, so keep the package/class/method signatures in sync with
 * {@code src/hev-jni.c} in hev-socks5-tunnel.</p>
 */
public final class TProxyService {
    static {
        System.loadLibrary("hev-socks5-tunnel");
    }

    private TProxyService() {
    }

    public static native boolean TProxyStartService(String configPath, int fd);

    public static native boolean TProxyStopService();

    public static native boolean TProxyIsRunning();

    /** @return {txPackets, txBytes, rxPackets, rxBytes} */
    public static native long[] TProxyGetStats();
}
