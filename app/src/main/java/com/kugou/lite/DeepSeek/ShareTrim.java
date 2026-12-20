package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 分享面板去「微信状态」项（ShareItem type=17）。
 *
 * 5.3.4 分享数据对象：com.kugou.common.share.ui.ShareItem（第三参 type，getType() 取值）
 *   17 = 微信状态（icon comm_share_logo_wx_state_selector_new，名字 R.string.comm_share_wx_state）
 * 构造位置（5.3.4 复核）：
 *   - com.kugou.framework.share.delegateImpl.v2.E()（分享歌曲主 delegate）
 *   - com.kugou.framework.share.delegateImpl.e2.b(KGMusicWrapper)
 *   - com.kugou.framework.share.delegateImpl.implKt.PlayerSongShareDelegate.E()
 *   - com.kugou.android.share.countersign.delegate.f.E()
 *   - com.kugou.framework.share.common.f.i()（公共工厂，type=17）
 * 呈现入口：
 *   - com.kugou.common.share.ui.ShareItemChannelListRecyclerAdapter(Context, List, Listener)
 *       ← com.kugou.framework.share.delegateImpl.d0.b1()（comm_share_single_song_layout，歌曲分享面板）
 *   - com.kugou.common.share.ui.ShareItemAdapter(Context, List, Listener) / setData(List)
 *       ← KGBaseDialogShareDelegate.C0() / sharev2.delegateImpl.a.j0() 等其它分享页
 * 处理：hook 两个 adapter 的构造 + ShareItemAdapter.setData，把传入 List 里
 *   ShareItem.getType()==17（或名字含「微信状态」）的项滤掉，其余原样。
 */
public final class ShareTrim {

    private static final String TAG = MainHook.TAG;

    private static final String CLS_CHANNEL_ADAPTER =
            "com.kugou.common.share.ui.ShareItemChannelListRecyclerAdapter";
    private static final String CLS_ITEM_ADAPTER =
            "com.kugou.common.share.ui.ShareItemAdapter";
    private static final int WX_STATE_TYPE = 17;

    private static XposedModule sXposed;

    private ShareTrim() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        n += hookAdapter(xposed, cl, CLS_CHANNEL_ADAPTER);
        n += hookAdapter(xposed, cl, CLS_ITEM_ADAPTER);

        // ShareItemAdapter.setData(List) 兜底（有些页面不走构造传 list）
        try {
            Class<?> a = Class.forName(CLS_ITEM_ADAPTER, false, cl);
            Method m = a.getDeclaredMethod("setData", List.class);
            xposed.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object[] args = chain.getArgs().toArray(new Object[0]);
                        if (args.length > 0 && args[0] instanceof List) {
                            args[0] = filter((List<?>) args[0]);
                        }
                        return chain.proceed(args);
                    });
            n++;
        } catch (Throwable t) {
            log("hook ShareItemAdapter.setData failed: " + t);
        }

        log("sharetrim install done: hooks=" + n);
    }

    /** hook 类里所有 (Context, List, Listener) 形状的构造，把 List 里的微信状态项滤掉 */
    private static int hookAdapter(XposedModule xposed, ClassLoader cl, String clsName) {
        try {
            Class<?> cls = Class.forName(clsName, false, cl);
            int hits = 0;
            for (Constructor<?> c : cls.getDeclaredConstructors()) {
                Class<?>[] pts = c.getParameterTypes();
                if (pts.length == 3 && List.class.isAssignableFrom(pts[1])) {
                    xposed.hook(c)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                Object[] args = chain.getArgs().toArray(new Object[0]);
                                if (args.length > 1 && args[1] instanceof List) {
                                    args[1] = filter((List<?>) args[1]);
                                }
                                return chain.proceed(args);
                            });
                    hits++;
                }
            }
            if (hits == 0) log("no (Context,List,Listener) constructor in " + clsName);
            return hits > 0 ? 1 : 0;
        } catch (Throwable t) {
            log("hook " + clsName + " failed: " + t);
            return 0;
        }
    }

    private static List<?> filter(List<?> src) {
        if (src == null || src.isEmpty()) return src;
        List<Object> out = new ArrayList<>(src.size());
        int removed = 0;
        for (Object item : src) {
            if (isWxState(item)) {
                removed++;
                continue;
            }
            out.add(item);
        }
        if (removed > 0) {
            log("share item trimmed: 微信状态 x" + removed + ", left=" + out.size());
            return out;
        }
        return src;
    }

    private static boolean isWxState(Object item) {
        if (item == null) return false;
        try {
            Method m = item.getClass().getMethod("getType");
            Object t = m.invoke(item);
            if (t instanceof Integer && ((Integer) t) == WX_STATE_TYPE) return true;
        } catch (Throwable ignored) {
        }
        try {
            // 兜底：ShareItem.f() 取名字
            Method m = item.getClass().getMethod("f");
            Object v = m.invoke(item);
            if (v instanceof String && ((String) v).contains("微信状态")) return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static void log(String msg) {
        try {
            if (sXposed != null) sXposed.log(Log.INFO, TAG, msg);
        } catch (Throwable ignored) {
        }
        try {
            Log.i(TAG, msg);
        } catch (Throwable ignored) {
        }
    }
}
