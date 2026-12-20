package com.kugou.lite.DeepSeek;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import android.util.Base64;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 过签。
 *
 * 思路：把 PackageManager 读到的「宿主签名」统一换回官方原版证书（DER 621 字节）。
 * 这样所有走 PackageManager 的校验自然通过：
 *   - DetectUtils.d() -> MD5(证书 DER) = fe4a24d80fcf253a00676a808f62c2c6 -> checkLegal() == true
 *   - libj.so right_signature_or_exit：getApkSignatureMd5() 走 Java PackageManager，硬编码值同上
 *   - com.cmic.sso.sdk.e.u.a() -> 一键登录 appSign 取原证书 DER
 * 另加三道兜底：DetectUtils.a() 不跳浏览器、e() 恒 true、c() 直接置标志；
 * 拦截 libj.so 检测失败路径的 activity.kugou.com/voo/v-ddd50401 浏览器跳转。
 *
 * 原版证书 DER 提取自 5.3.4 APK 的 META-INF/ANDROIDK.RSA（偏移 0x3c，621B）。
 */
public final class SignatureBypass {

    private static final String TAG = MainHook.TAG;
    private static final String TARGET = "com.kugou.android.lite";

    /** 官方原版证书 DER（621 字节，X509）。MD5 = fe4a24d80fcf253a00676a808f62c2c6 */
    private static final String ORIG_CERT_DER_B64 =
            "MIICaTCCAdKgAwIBAgIETYmhCTANBgkqhkiG9w0BAQUFADB4MQ4wDAYDVQQGEwVDaGluYTESMBAGA1UECBMJR3VhbmdEb25nMRIwEAYDVQQHEwlHdWFuZ1pob3UxDjAMBgNVBAoTBUt1R291MRcwFQYDVQQLEw5LdWdvdSBOZXR3b3JrczEVMBMGA1UEAxMMTW9iaWxlIEt1Z291MCAXDTExMDMyMzA3MjgwOVoYDzIxMTEwMjI3MDcyODA5WjB4MQ4wDAYDVQQGEwVDaGluYTESMBAGA1UECBMJR3VhbmdEb25nMRIwEAYDVQQHEwlHdWFuZ1pob3UxDjAMBgNVBAoTBUt1R291MRcwFQYDVQQLEw5LdWdvdSBOZXR3b3JrczEVMBMGA1UEAxMMTW9iaWxlIEt1Z291MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDKsn13YoGW4PFiAaglVNxUnfW3HwtcGGwuV4+uvRNyRkOVN34M645ZTujc9pyEMLGSYZCcX1oTjmVZ+vz+XUDgf2hyvZsz8nep//fZxW7jcVW03ISTzb99QV3Yz7b5fenRWh1jkL83FAB6EdAYdOAzpP4chmFxQClA9nnOvtp5TwIDAQABMA0GCSqGSIb3DQEBBQUAA4GBAIQAcO3fQyeXL7doiSjLRNm/vbJ0dcyq4W/yNFkkQZ6ea9KeuHtPCfbt+LLygVTebmN+6IyZF/8GskENrQGS0Q9Bn81e16eja+cv0HxXPG9Q/B3ZXobSrgsCUHoI/O7p/y+e6Y8SOyM5gpRVuwsJaAisv2eJ4wymFCVCmum8lkg5";

    private static byte[] sOrigDer;
    private static Signature sOrigSig;
    private static XposedModule sXposed;

    private SignatureBypass() {}

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        sOrigDer = Base64.decode(ORIG_CERT_DER_B64, Base64.DEFAULT);
        sOrigSig = new Signature(sOrigDer);

        int pm = installPackageManagerHooks(xposed, cl);
        int du = installDetectUtilsHooks(xposed, cl);
        int cmic = installCmicHooks(xposed, cl);
        int jump = installBlockBrowserJump(xposed, cl);

        log("install done: packageManager=" + pm + " detectUtils=" + du
                + " cmic=" + cmic + " jumpBlock=" + jump);
    }

    // ------------------------------------------------------------------ PackageManager

    private static int installPackageManagerHooks(XposedModule xposed, ClassLoader cl) {
        int n = 0;
        try {
            Class<?> apm = Class.forName("android.app.ApplicationPackageManager", false, cl);
            for (Method m : apm.getDeclaredMethods()) {
                String name = m.getName();
                boolean hit = name.startsWith("getPackageInfo")
                        || name.startsWith("getCurrentPackageInfo")
                        || name.startsWith("getInstalledPackages");
                if (!hit || m.getReturnType() == void.class) continue;
                try {
                    xposed.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                Object r = chain.proceed();
                                stabilize(r);
                                return r;
                            });
                    n++;
                } catch (Throwable t) {
                    log("hook " + name + " failed: " + t);
                }
            }
        } catch (Throwable t) {
            log("PackageManager hooks failed: " + t);
        }
        return n;
    }

    /** 处理单条 / 列表 / PackageInfoList（API 34+ 的包裹类） */
    private static void stabilize(Object r) {
        if (r == null) return;
        if (r instanceof PackageInfo) {
            patch((PackageInfo) r);
            return;
        }
        if (r instanceof List) {
            for (Object o : (List<?>) r) {
                if (o instanceof PackageInfo) patch((PackageInfo) o);
            }
            return;
        }
        try {
            Object inner = r.getClass().getMethod("getList").invoke(r);
            if (inner instanceof List) {
                for (Object o : (List<?>) inner) {
                    if (o instanceof PackageInfo) patch((PackageInfo) o);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private static void patch(PackageInfo pi) {
        if (!TARGET.equals(pi.packageName)) return;
        Signature[] sigs = pi.signatures;
        if (sigs == null || sigs.length == 0) return;   // 没请求 GET_SIGNATURES，不动
        if (sigs.length == 1 && sOrigSig.equals(sigs[0])) return;
        pi.signatures = new Signature[]{sOrigSig};
    }

    // ------------------------------------------------------------------ DetectUtils

    private static int installDetectUtilsHooks(XposedModule xposed, ClassLoader cl) {
        int n = 0;
        try {
            Class<?> du = Class.forName("com.kugou.framework.detect.DetectUtils", false, cl);

            // a(Context) -> 原实现是 startActivity 跳 activity.kugou.com，直接短路
            Method a = findMethod(du, "a", Context.class);
            if (a != null) {
                xposed.hook(a)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> null);
                n++;
            }

            // e()Z -> 恒 true
            Method e = findMethod(du, "e");
            if (e != null) {
                xposed.hook(e)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> Boolean.TRUE);
                n++;
            }

            // c(Context) -> 不跑 checkLegal，直接把静态标志 a 置 true
            final Field fa = du.getDeclaredField("a");
            fa.setAccessible(true);
            Method c = findMethod(du, "c", Context.class);
            if (c != null) {
                xposed.hook(c)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            fa.setBoolean(null, true);
                            return null;
                        });
                n++;
            }
        } catch (Throwable t) {
            log("DetectUtils hooks failed: " + t);
        }
        return n;
    }

    // ------------------------------------------------------------------ cmic 一键登录 appSign

    private static int installCmicHooks(XposedModule xposed, ClassLoader cl) {
        try {
            Class<?> u = Class.forName("com.cmic.sso.sdk.e.u", false, cl);
            Method a = findMethod(u, "a", Context.class, String.class);
            if (a != null) {
                xposed.hook(a)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> sOrigDer.clone());
                return 1;
            }
        } catch (Throwable t) {
            log("cmic hooks failed: " + t);
        }
        return 0;
    }

    // ------------------------------------------------------------------ 拦浏览器跳转

    private static int installBlockBrowserJump(XposedModule xposed, ClassLoader cl) {
        int n = 0;
        try {
            Class<?> ci = Class.forName("android.app.ContextImpl", false, cl);
            for (Method m : ci.getDeclaredMethods()) {
                if (!"startActivity".equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length == 0 || pt[0] != Intent.class) continue;
                try {
                    xposed.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                try {
                                    Object a0 = chain.getArg(0);
                                    if (a0 instanceof Intent && isDetectJump((Intent) a0)) {
                                        log("blocked detect jump: " + ((Intent) a0).getDataString());
                                        return null;
                                    }
                                } catch (Throwable ignored) {
                                }
                                return chain.proceed();
                            });
                    n++;
                } catch (Throwable t) {
                    log("hook ContextImpl.startActivity failed: " + t);
                }
            }
        } catch (Throwable t) {
            log("block browser jump failed: " + t);
        }
        return n;
    }

    private static boolean isDetectJump(Intent it) {
        String s = null;
        try {
            s = it.getDataString();
        } catch (Throwable ignored) {
        }
        if (s == null) {
            try {
                s = String.valueOf(it.getData());
            } catch (Throwable ignored) {
            }
        }
        return s != null && s.contains("kugou.com/voo/v-ddd50401");
    }

    // ------------------------------------------------------------------ helpers

    private static Method findMethod(Class<?> cls, String name, Class<?>... types) {
        try {
            return cls.getDeclaredMethod(name, types);
        } catch (NoSuchMethodException e) {
            try {
                return cls.getMethod(name, types);
            } catch (NoSuchMethodException e2) {
                return null;
            }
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
