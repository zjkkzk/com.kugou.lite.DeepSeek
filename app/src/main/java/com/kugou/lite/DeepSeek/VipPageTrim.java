package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4「我的会员」H5 页精简（v1.9.1 起，v1.9.3 修正过度精简）。
 *
 * 我的会员页 = VipFelxoWebFragment 载的 Felxo H5：
 *   https://h5.kugou.com/vip/v-e101c64d/vipAnd.html （概念版会员页面，模板 1.41.1 / newVipCenter）
 * 注入点：com.kugou.android.useraccount.vippage.VipFelxoWebFragment$c0
 *   .onPageFinished(com.tencent.smtt.sdk.WebView, String)
 *   （TBS X5 WebView，模块无 sdk 依赖 → 反射调 loadUrl 注入 JS）
 *
 * 删（按 class，5.3.21 同款清单）：
 *   Content_wrap（「概念版VIP畅享10项特权」/ 权益对比 / 广告位，CSS modules 类名 Content_wrap__7N6ES）
 *   Content_rightArea（头像挂件·开屏样式）/ bottomWrap（底部开通会员悬浮钮）
 *   HelpInfo（帮助说明·协议）/ activityList 等活动块
 * 保留（不动）：Index_header（头像+昵称+会员状态；class Index_header__2lr9D）
 *   #vipCardSwiper（会员卡片轮播；class Index_vipCardSwiper__1saZ5 swiper-container）
 *
 * v1.9.3 修正：v1.9.1 还有两段兜底（①关键词块上爬隐藏 ②遍历 #contentMainWrap 的子节点、
 *   keep 条件依赖文本「总时长」/swiper/vipCard）——新版页面非 VIP 用户的 header 文案是
 *   「你还不是概念版VIP」没有「总时长」，className 是 Index_header__2lr9D 也不含 swiper →
 *   header 连同里面的 vipCardSwiper 被整块 display:none → 整页空白。
 *   现在只保留按 class 的精确删除，不再按文本/子节点兜底。
 */
public final class VipPageTrim {

    private static final String TAG = MainHook.TAG;
    private static final String CLS_CLIENT =
            "com.kugou.android.useraccount.vippage.VipFelxoWebFragment$c0";
    private static final String CLS_TBS_WEBVIEW = "com.tencent.smtt.sdk.WebView";

    /** 每个 WebView 记住上次注入的 url，防止 onPageFinished 重入重复 loadUrl */
    private static final Map<Object, String> INJECTED = new WeakHashMap<>();

    private static final String JS_BODY =
            "(function(){"
            + "if(window.__k){return}window.__k=1;"
            + "function h(e){if(!e)return;try{e.style.setProperty('display','none','important')}catch(x){}}"
            + "var SEL=['[class*=Content_wrap]','[class*=Content_rightArea]','[class*=bottomWrap]',"
            + "'[class*=HelpInfo]','[class*=activityList]','[class*=ActivityList]','[class*=activityWrap]'];"
            + "function run(){try{"
            + "for(var i=0;i<SEL.length;i++){var n=document.querySelectorAll(SEL[i]);"
            + "for(var j=0;j<n.length;j++){h(n[j])}}"
            + "}catch(x){}}"
            + "run();setInterval(run,600);"
            + "})();";

    private static XposedModule sXposed;

    private VipPageTrim() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;
        try {
            Class<?> tbs = Class.forName(CLS_TBS_WEBVIEW, false, cl);
            Class<?> c0 = Class.forName(CLS_CLIENT, false, cl);
            Method m = c0.getDeclaredMethod("onPageFinished", tbs, String.class);
            xposed.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        try {
                            Object[] args = chain.getArgs().toArray(new Object[0]);
                            if (args.length >= 2 && args[0] != null && args[1] instanceof String) {
                                String url = (String) args[1];
                                if (url != null && url.contains("vip")) {
                                    inject(args[0], url);
                                }
                            }
                        } catch (Throwable t) {
                            log("vippagetrim inject failed: " + t);
                        }
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook VipFelxoWebFragment$c0.onPageFinished failed: " + t);
        }
        log("vippagetrim install done: hooks=" + n);
    }

    private static void inject(Object webView, String url) {
        synchronized (INJECTED) {
            if (url.equals(INJECTED.get(webView))) return;
            INJECTED.put(webView, url);
        }
        try {
            Method load = webView.getClass().getMethod("loadUrl", String.class);
            load.invoke(webView, "javascript:" + JS_BODY);
            log("vippagetrim inject js: " + url);
        } catch (Throwable t) {
            log("vippagetrim loadUrl failed: " + t);
        }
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
