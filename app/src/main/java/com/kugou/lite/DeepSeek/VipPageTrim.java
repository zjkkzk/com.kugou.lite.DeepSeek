package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4「我的会员」H5 页精简（v1.9.1）。
 *
 * 我的会员页 = VipFelxoWebFragment 载的 Felxo H5：
 *   https://h5.kugou.com/vip/v-e101c64d/vipAnd.html （会员中心主页；5.3.21 同模板 v-e101c64d）
 * 注入点：com.kugou.android.useraccount.vippage.VipFelxoWebFragment$c0
 *   .onPageFinished(com.tencent.smtt.sdk.WebView, String)
 *   （TBS X5 WebView，模块无 sdk 依赖 → 反射调 loadUrl 注入 JS）
 *
 * 删（沿用 5.3.21 的 DOM 清单）：Content_wrap（概念版VIP畅享10项特权）/
 *   Content_rightArea（头像挂件·开屏样式）/ bottomWrap（底部开通会员悬浮钮）/
 *   HelpInfo（帮助说明·协议）/ activityList 等（元宝·领特权·热门活动·学生会员·开年卡…）
 * 保留：Index_header（头像昵称 + 会员总时长）、#vipCardSwiper（会员卡片轮播）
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
            + "function run(){"
            + "try{"
            + "var a=['[class*=Content_wrap]','[class*=Content_rightArea]','[class*=bottomWrap]',"
            + "'[class*=HelpInfo]','[class*=activityList]','[class*=ActivityList]','[class*=activityWrap]'];"
            + "for(var i=0;i<a.length;i++){var n=document.querySelectorAll(a[i]);"
            + "for(var j=0;j<n.length;j++){h(n[j])}}"
            + "var K=['元宝','领特权','热门活动','每日仅需','学生会员','开年卡','瓜分',"
            + "'下载元宝','头像挂件','开屏样式','帮助与反馈'];"
            + "var q=document.querySelectorAll('div,section,p,span,a,li,button');"
            + "for(var i=0;i<q.length;i++){"
            + "var t=q[i].textContent||'';"
            + "if(t.length>60){continue}"
            + "for(var k=0;k<K.length;k++){"
            + "if(t.indexOf(K[k])>=0){"
            + "var p=q[i],b=0,ok=1;"
            + "while(p&&p.parentElement&&b<6){"
            + "var pt=p.textContent||'';"
            + "if(pt.indexOf('总时长')>=0||pt.indexOf('可享受')>=0||pt.indexOf('每月')>=0){ok=0;break}"
            + "var pp=p.parentElement;"
            + "if(pp&&pp.clientHeight>innerHeight*0.55){break}"
            + "p=pp;b++}"
            + "if(ok&&p){h(p)}"
            + "break}"
            + "}"
            + "}"
            + "}catch(x){}"
            + "try{"
            + "var w=document.getElementById('contentMainWrap');"
            + "if(w){for(var z=0;z<w.children.length;z++){"
            + "var ch=w.children[z];"
            + "var tx=ch.textContent||'';"
            + "var cn=String(ch.className||'');"
            + "var keep=(tx.indexOf('总时长')>=0)||/swiper/i.test(cn)||/vipCard/i.test(cn);"
            + "if(!keep){h(ch)}"
            + "}}"
            + "}catch(x){}"
            + "}"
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
