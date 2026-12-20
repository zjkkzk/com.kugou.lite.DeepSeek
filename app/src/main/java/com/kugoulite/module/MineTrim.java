package com.kugoulite.module;

import android.util.Log;
import android.view.View;

import java.io.FileOutputStream;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 我的页精简（v1.3.7：只隐藏「福利与活动 / 会员中心」卡片）。
 *
 * v1.3.5/v1.3.6 曾把我的页二级 tab（音乐 / AI作品 / 社区）的 T9()/B5() 裁到 1 项，
 * 结果整块 tab + 内容空白（音乐也没了）→ v1.3.7 全部回退，tab 保持原样「音乐 / AI作品 / 社区」。
 *
 * 当前只做一件：隐藏我的页头部卡片
 *   res/z/af0.xml（被 res/z/abu.xml = kg_mine_main_fragment include）
 *   0x7f0a3379 userMainLayout_func_content_wrapper（卡片外壳）
 *   0x7f0a3378 userMainLayout_func_content（福利与活动 | 会员中心 那一行）
 *   代码不设这两者 visibility（3379 只在 kf 里赋给字段 K、p0.s() 取引用、MineFreeGiftBarDelegate 挂礼物条），
 *   hook onViewCreated / onResume / onFragmentResume 之后直接 setVisibility(GONE)。
 */
public final class MineTrim {

    private static final String TAG = MainHook.TAG;
    private static final String MINE = "com.kugou.android.app.home.mine.MineMainFragment";

    /** res/z/af0.xml：福利与活动 / 会员中心 卡片外壳 */
    private static final int ID_FUNC_CONTENT_WRAPPER = 0x7f0a3379;
    /** res/z/af0.xml：福利与活动（左）| 会员中心（右）那一行 */
    private static final int ID_FUNC_CONTENT = 0x7f0a3378;

    private static XposedModule sXposed;
    private static volatile boolean sHiddenLogged = false;

    private MineTrim() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        Class<?> mine;
        try {
            mine = Class.forName(MINE, false, cl);
        } catch (Throwable t) {
            flog("minetrim load class failed: " + t);
            return;
        }

        // 隐藏 福利与活动 / 会员中心 卡片（onViewCreated 后）
        try {
            Method ovc = mine.getDeclaredMethod("onViewCreated", View.class, android.os.Bundle.class);
            xposed.hook(ovc)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            hideCard(chain.getThisObject(), "onViewCreated");
                        } catch (Throwable t) {
                            flog("minetrim hide card failed: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            flog("minetrim hook onViewCreated failed: " + t);
        }

        // 兜底：onResume / onFragmentResume 再隐藏一次
        for (String name : new String[]{"onResume", "onFragmentResume"}) {
            try {
                Method m = mine.getDeclaredMethod(name);
                xposed.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object r = chain.proceed();
                            try {
                                hideCard(chain.getThisObject(), name);
                            } catch (Throwable t) {
                                flog("minetrim hide card failed: " + t);
                            }
                            return r;
                        });
                n++;
            } catch (Throwable t) {
                flog("minetrim hook " + name + " failed: " + t);
            }
        }

        flog("minetrim install done: hooks=" + n);
    }

    /** Fragment.getView()（反射取，模块不依赖 androidx）→ 隐藏卡片 */
    private static void hideCard(Object fragment, String from) {
        if (fragment == null) return;
        Object v = null;
        try {
            Method getView = fragment.getClass().getMethod("getView");
            v = getView.invoke(fragment);
        } catch (Throwable t) {
            flog("minetrim getView failed(" + from + "): " + t);
            return;
        }
        if (!(v instanceof View)) return;
        View root = (View) v;
        View wrapper = root.findViewById(ID_FUNC_CONTENT_WRAPPER);
        View content = root.findViewById(ID_FUNC_CONTENT);
        if (wrapper != null && wrapper.getVisibility() != View.GONE) {
            wrapper.setVisibility(View.GONE);
            if (!sHiddenLogged) {
                sHiddenLogged = true;
                flog("minetrim card hidden(" + from + ") wrapper=" + ID_FUNC_CONTENT_WRAPPER);
            }
        }
        if (content != null && content.getVisibility() != View.GONE) {
            content.setVisibility(View.GONE);
        }
    }

    private static void flog(String msg) {
        try {
            if (sXposed != null) sXposed.log(Log.INFO, TAG, msg);
        } catch (Throwable ignored) {
        }
        try {
            Log.i(TAG, msg);
        } catch (Throwable ignored) {
        }
        try {
            FileOutputStream fos = new FileOutputStream("/sdcard/Download/KuGouLiteModule.log", true);
            fos.write((msg + "\n").getBytes("UTF-8"));
            fos.close();
        } catch (Throwable ignored) {
        }
    }
}
