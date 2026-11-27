package io.carbit.plus;

import android.content.Context;
import android.os.Build;
import android.provider.Settings;

/**
 * 屏幕超时租约（9.0-plus 新增，学 CarMode 的 ScreenTimeoutLease）。
 *
 * 为什么不用 FLAG_KEEP_SCREEN_ON：那个只保“当前窗口可见”，一旦锁屏、
 * 或者 MediaProjection 被系统判定为后台，画面照样停。改系统超时更彻底。
 *
 * 代价是需要 WRITE_SETTINGS（用户要在系统设置里手动允许一次），
 * 所以没有权限时必须安静退回原方案，不能让投屏起不来。
 */
public final class ScreenTimeoutLease {

    private ScreenTimeoutLease() { }

    /** 申请的屏幕超时：10 分钟。骑行中途不会自己灭屏，又不至于忘了关就一直亮。 */
    private static final int LEASE_MS = 10 * 60 * 1000;

    private static boolean held;
    private static int saved = -1;

    public static boolean canWrite(Context ctx) {
        if (Build.VERSION.SDK_INT >= 23) return Settings.System.canWrite(ctx);
        return true;
    }

    /** 拿租约；返回是否真的改成了。没有权限返回 false，调用方应保留 KEEP_SCREEN_ON 兜底。 */
    public static synchronized boolean acquire(Context ctx) {
        if (held) return true;
        if (!canWrite(ctx)) return false;
        try {
            saved = Settings.System.getInt(ctx.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, -1);
            Settings.System.putInt(ctx.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, LEASE_MS);
            held = true;
            return true;
        } catch (Throwable t) {
            saved = -1;
            return false;
        }
    }

    /** 还租约：恢复原来的超时值。 */
    public static synchronized void release(Context ctx) {
        if (!held) return;
        held = false;
        if (saved <= 0) return;
        try {
            if (canWrite(ctx)) {
                Settings.System.putInt(ctx.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, saved);
            }
        } catch (Throwable ignored) {
        } finally {
            saved = -1;
        }
    }

    public static synchronized boolean isHeld() { return held; }
}
