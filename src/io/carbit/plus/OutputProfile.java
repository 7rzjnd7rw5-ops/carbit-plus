package io.carbit.plus;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 仪表输出预设（9.1-plus 新增，学 CarWithin 的 DisplayPlan 做法）。
 *
 * 那边把「每块屏一组参数」写成一张表：极核 1024×480@30、九号 7 寸 1024×600@25、
 * 九号 4.3 寸 480×272@10……输出代码完全不关心自己接的是哪块屏。
 *
 * 我们这边位置不同：画面是 CarWith 出流、我们原样转推，编码参数不归我们定。
 * 能调的只有三样：握手时报给 CarWith 的分辨率、待推队列容量、以及队列水位到多少就提前滑出。
 * 所以这里的 profile 就是这三样的一组取值，换仪表只加一行，不动逻辑。
 */
public final class OutputProfile {

    public final String id;
    public final String name;
    public final int width;
    public final int height;
    /** 待推队列容量（帧）。90 帧 @30fps ≈ 3 秒。 */
    public final int depth;
    /** 水位阈值百分比：队列到这个比例就开始滑出最旧帧，压住延迟；0 = 只在满时滑。 */
    public final int holdPct;
    public final String note;

    private OutputProfile(String id, String name, int width, int height,
                          int depth, int holdPct, String note) {
        this.id = id;
        this.name = name;
        this.width = width;
        this.height = height;
        this.depth = depth;
        this.holdPct = holdPct;
        this.note = note;
    }

    /** 全部预设。第一项是默认。 */
    public static final OutputProfile[] ALL = {
            new OutputProfile("voge-stable", "稳 1024×608", 1024, 608, 90, 0,
                    "队列 90 帧，只有堆满才滑出。8.33 起在用的默认档，实测帧龄 <40ms"),
            new OutputProfile("voge-balanced", "均衡 1024×608", 1024, 608, 60, 75,
                    "队列 60 帧，到 75% 就滑。延迟上限约 1.5 秒，比默认更抗抖动"),
            new OutputProfile("voge-lowlat", "低延迟 1024×608", 1024, 608, 40, 60,
                    "队列 40 帧，到 60% 就滑。延迟上限约 1 秒，网络差时会多丢帧"),
            new OutputProfile("compat-600", "兼容屏 1024×600", 1024, 600, 90, 0,
                    "给 600 高的屏用；注意 600 不是 16 的倍数，可能出现补边"),
    };

    private static final String PREFS = "dash_output";
    private static final String KEY_ID = "profile_id";

    public static OutputProfile byId(String id) {
        for (OutputProfile p : ALL) if (p.id.equals(id)) return p;
        return ALL[0];
    }

    public static OutputProfile current(Context ctx) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            return byId(sp.getString(KEY_ID, ALL[0].id));
        } catch (Throwable t) {
            return ALL[0];
        }
    }

    public static void select(Context ctx, OutputProfile p) {
        try {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY_ID, p.id).apply();
        } catch (Throwable ignored) { }
    }

    /** 把预设推进运行时：握手尺寸 + 队列容量 + 水位。开流前调用一次即可。 */
    public void applyToRuntime() {
        FakeHu.VIDEO_W = width;
        FakeHu.VIDEO_H = height;
        Rig.setProfile(depth, holdPct);
    }

    public String describe() {
        return width + "×" + height + " · 队列 " + depth
                + (holdPct > 0 ? " · " + holdPct + "% 滑出" : " · 满才滑");
    }
}
