package com.kugoulite.module;

import android.util.Log;
import android.view.View;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 我的页 · 去赚钱入口。
 *
 * 5.3.4 我的页（MineFragment）由 MineFragmentTabPagerDelegate 建两个 tab：
 *   e[0] = MineMainFragment（音乐，E4()），按钮 kg_music_a_button（field f）
 *   e[1] = KGFelxoWebFragment（赚钱 H5，t6()），按钮 kg_music_b_button（field g）
 *   tab 名 k = {"mine_main_fragment", "dynamic_fragment"}
 *
 * 做法（q(Bundle) 执行完立刻收缩）：
 *   1. g 按钮 setVisibility(GONE)
 *   2. SwipeViewPage.f0() → 禁止左右滑动（fallback 直接写 Q0=true）
 *   3. ViewPageAdapter 的 i / j 列表缩到 1 项 + notifyDataSetChanged()
 *   4. MineFragment.Xd() 短路 → 不显示赚钱 tab 引导动画
 */
public final class MineEarnTab {

    private static final String TAG = MainHook.TAG;
    private static final String DELEGATE = "com.kugou.android.app.home.mine.MineFragmentTabPagerDelegate";
    private static final String MINE = "com.kugou.android.app.home.mine.MineFragment";

    private static XposedModule sXposed;

    private MineEarnTab() {}

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        try {
            Class<?> cls = Class.forName(DELEGATE, false, cl);
            Method q = cls.getDeclaredMethod("q", android.os.Bundle.class);
            Field fG = cls.getDeclaredField("g");
            Field fH = cls.getDeclaredField("h");
            Field fI = cls.getDeclaredField("i");
            fG.setAccessible(true);
            fH.setAccessible(true);
            fI.setAccessible(true);

            xposed.hook(q)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            shrink(chain.getThisObject(), fG, fH, fI);
                        } catch (Throwable t) {
                            log("mine earn shrink failed: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook MineFragmentTabPagerDelegate.q failed: " + t);
        }

        // 赚钱 tab 引导动画（只在 tab0 时触发，会往隐藏按钮上贴 Lottie）→ 直接跳过
        try {
            Class<?> mine = Class.forName(MINE, false, cl);
            Method xd = mine.getDeclaredMethod("Xd");
            xposed.hook(xd)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> null);
            n++;
        } catch (Throwable t) {
            log("hook MineFragment.Xd failed: " + t);
        }

        log("mineearntab install done: hooks=" + n);
    }

    private static void shrink(Object self, Field fG, Field fH, Field fI) throws Exception {
        if (self == null) return;

        // 1) 隐藏「赚钱」tab 按钮
        Object g = fG.get(self);
        if (g instanceof View) {
            ((View) g).setVisibility(View.GONE);
        }

        // 2) 禁止左右滑动（f0 → Q0=true；失败则直接写字段）
        Object h = fH.get(self);
        if (h != null) {
            boolean ok = false;
            try {
                h.getClass().getMethod("f0").invoke(h);
                ok = true;
            } catch (Throwable ignored) {
            }
            if (!ok) {
                try {
                    Field q0 = h.getClass().getDeclaredField("Q0");
                    q0.setAccessible(true);
                    q0.setBoolean(h, true);
                } catch (Throwable t2) {
                    log("disable swipe failed: " + t2);
                }
            }
        }

        // 3) adapter 数据缩到只剩 e[0]（音乐）
        Object adapter = fI.get(self);
        if (adapter != null) {
            Class<?> ac = adapter.getClass();
            Field fi = ac.getDeclaredField("i");
            Field fj = ac.getDeclaredField("j");
            fi.setAccessible(true);
            fj.setAccessible(true);
            Object listObj = fi.get(adapter);
            Object namesObj = fj.get(adapter);
            if (listObj instanceof ArrayList) {
                ArrayList<?> list = (ArrayList<?>) listObj;
                while (list.size() > 1) list.remove(list.size() - 1);
            }
            if (namesObj instanceof ArrayList) {
                ArrayList<?> names = (ArrayList<?>) namesObj;
                while (names.size() > 1) names.remove(names.size() - 1);
            }
            try {
                ac.getMethod("notifyDataSetChanged").invoke(adapter);
            } catch (Throwable t) {
                log("notifyDataSetChanged failed: " + t);
            }
        }
        log("mine earn tab removed");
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
