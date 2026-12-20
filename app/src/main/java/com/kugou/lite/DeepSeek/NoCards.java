package com.kugou.lite.DeepSeek;

import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 酷狗概念版 5.3.4 发现页去两张卡：
 *   0xc20 = 3104 频道推荐（CardChannelRecViewHolder）
 *   0xc22 = 3106 概念实验室（y_lab）
 *
 * 5.3.4 坐标：
 *  - DiscoveryCardInfo.b()Ljava/util/List;（private static，Sword 包着）
 *      默认卡片列表：3007,3032,3014,3104,3101,3001,3006,3102,3004,3005,3103,
 *      [3105], 3106, 3107 —— 把 3104 / 3106 去掉。
 *  - DiscoveryCardInfo$Companion.getCardList()Ljava/util/List;（Sword 包着）
 *      返回懒加载的同一份列表，也过滤一遍兜底。
 *  - DiscoveryRec2Adapter.setData(List)（DiscoveryRec5Adapter 继承它）
 *      服务端下发 / 缓存来的卡片数据都在这里进 adapter（字段 o），
 *      进之前按 DiscoveryCardInfo.a (cardID) 过滤掉 3104 / 3106。
 *      取 cardID：item 是 ub.e，字段 a = DiscoveryCardInfo，字段 a = cardID；
 *      字段失败则退 method d() / f()。
 */
public final class NoCards {

    private static final String TAG = MainHook.TAG;
    private static final String CARD_INFO =
            "com.kugou.android.app.home.discovery.card.entity.DiscoveryCardInfo";
    private static final String CARD_INFO_COMPANION = CARD_INFO + "$Companion";
    private static final String ADAPTER =
            "com.kugou.android.app.home.discovery.card.adapter.DiscoveryRec2Adapter";

    private static final int CARD_CHANNEL_REC = 3104; // 0xc20 频道推荐
    private static final int CARD_LAB = 3106;         // 0xc22 概念实验室
    private static final int CARD_ADS = 101;          // 0x65 广告 banner 卡（CardAdsViewHolder，内含 R.id.acr 大图）

    private static XposedModule sXposed;

    private NoCards() {
    }

    public static void install(XposedModule xposed, ClassLoader cl) {
        sXposed = xposed;
        int n = 0;

        // 1) DiscoveryCardInfo.b() 之后过滤
        try {
            Class<?> info = Class.forName(CARD_INFO, false, cl);
            Method b = info.getDeclaredMethod("b");
            xposed.hook(b)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        filterCardIdList(r, "DiscoveryCardInfo.b");
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook DiscoveryCardInfo.b failed: " + t);
        }

        // 2) Companion.getCardList() 之后过滤
        try {
            Class<?> comp = Class.forName(CARD_INFO_COMPANION, false, cl);
            Method get = comp.getDeclaredMethod("getCardList");
            xposed.hook(get)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object r = chain.proceed();
                        filterCardIdList(r, "getCardList");
                        return r;
                    });
            n++;
        } catch (Throwable t) {
            log("hook DiscoveryCardInfo$Companion.getCardList failed: " + t);
        }

        // 3) DiscoveryRec2Adapter.setData(List) 之前过滤卡片对象
        try {
            Class<?> adapter = Class.forName(ADAPTER, false, cl);
            Method setData = adapter.getDeclaredMethod("setData", List.class);
            xposed.hook(setData)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object[] args = chain.getArgs().toArray(new Object[0]);
                        if (args.length > 0 && args[0] instanceof List) {
                            try {
                                List<?> in = (List<?>) args[0];
                                ArrayList<Object> out = new ArrayList<>();
                                for (Object item : in) {
                                    if (!isHiddenCardItem(item)) out.add(item);
                                }
                                if (out.size() != in.size()) {
                                    args[0] = out;
                                    log("setData filtered cards: " + in.size()
                                            + " -> " + out.size());
                                }
                            } catch (Throwable t) {
                                log("setData filter failed: " + t);
                            }
                        }
                        return chain.proceed(args);
                    });
            n++;
        } catch (Throwable t) {
            log("hook DiscoveryRec2Adapter.setData failed: " + t);
        }

        log("nocards install done: hooks=" + n);
    }

    /** 过滤 List<Integer>（b() / getCardList() 返回值） */
    private static void filterCardIdList(Object r, String where) {
        if (!(r instanceof List)) return;
        try {
            List<?> list = (List<?>) r;
            boolean removed = false;
            for (int i = list.size() - 1; i >= 0; i--) {
                Object o = list.get(i);
                if (o instanceof Integer) {
                    int id = (Integer) o;
                    if (isFilteredCardId(id)) {
                        removeAt(list, i);
                        removed = true;
                    }
                }
            }
            if (removed) {
                log(where + " filtered card ids -> size=" + list.size());
            }
        } catch (Throwable t) {
            log(where + " filter failed: " + t);
        }
    }

    @SuppressWarnings("unchecked")
    private static void removeAt(List<?> list, int index) {
        try {
            // 运行期列表是 ArrayList（可变），强转原始类型后删
            ((List<Object>) list).remove(index);
        } catch (Throwable ignored) {
        }
    }

    /** item = ub.e → 字段 a = DiscoveryCardInfo → 字段 a = cardID */
    private static boolean isHiddenCardItem(Object item) {
        if (item == null) return false;
        try {
            Object info = null;
            try {
                Field f = findField(item.getClass(), "a");
                if (f != null) {
                    f.setAccessible(true);
                    info = f.get(item);
                }
            } catch (Throwable ignored) {
            }
            if (info == null) {
                try {
                    Method m = item.getClass().getDeclaredMethod("d");
                    m.setAccessible(true);
                    info = m.invoke(item);
                } catch (Throwable ignored) {
                }
            }
            if (info == null) return false;

            int cardId = -999;
            try {
                Field f = findField(info.getClass(), "a");
                if (f != null) {
                    f.setAccessible(true);
                    cardId = f.getInt(info);
                }
            } catch (Throwable ignored) {
            }
            if (cardId == -999) {
                try {
                    Method m = info.getClass().getDeclaredMethod("f");
                    m.setAccessible(true);
                    Object v = m.invoke(info);
                    if (v instanceof Integer) cardId = (Integer) v;
                } catch (Throwable ignored) {
                }
            }
            if (isFilteredCardId(cardId)) {
                log("drop card id=" + cardId);
                return true;
            }
        } catch (Throwable t) {
            log("isHiddenCardItem failed: " + t);
        }
        return false;
    }

    private static boolean isFilteredCardId(int id) {
        return id == CARD_CHANNEL_REC || id == CARD_LAB || id == CARD_ADS;
    }

    private static Field findField(Class<?> c, String name) {
        while (c != null) {
            try {
                return c.getDeclaredField(name);
            } catch (Throwable ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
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
