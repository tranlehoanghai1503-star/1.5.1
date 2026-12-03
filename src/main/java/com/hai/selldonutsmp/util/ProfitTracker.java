package com.hai.selldonutsmp.util;

import com.hai.selldonutsmp.modules.ProfitModule;
import meteordevelopment.meteorclient.systems.modules.Modules;

/**
 * Phien profit gan voi SellAxe / AutoSell:
 *  - bat dau khi mot trong hai duoc bat (tu bat module Profit), bat dau dem thoi gian;
 *  - ket thuc (tu tat module Profit va reset ve 0) khi tat SellAxe/AutoSell (xem ProfitModule), con AutoPay tat/bat tam thi thi KHONG tinh.
 */
public final class ProfitTracker {
    private static final long STALE_MILLIS = 30_000L;

    private static boolean running = false;
    private static boolean latched = false; // da ket thuc vi "mot trong hai tat": cho den khi bat lai moi bat dau phien moi
    private static boolean axeWanted = false;
    private static boolean sellWanted = false;
    private static long start = 0;
    private static long lastTick = 0;
    private static double total = 0;

    private ProfitTracker() {}

    /** SellAxe / AutoSell goi trong onActivate: cho phep bat dau phien moi. */
    public static synchronized void onSellActivated() {
        latched = false;
    }

    /** SellAxe / AutoSell goi moi tick khi dang bat. Chua co phien thi bat dau phien moi va bat bang Profit. */
    public static synchronized void tick() {
        long now = System.currentTimeMillis();

        ProfitModule hud = Modules.get().get(ProfitModule.class);
        boolean hudOn = hud != null && hud.isActive();

        // Phien cu con sot lai (Profit bi tat tay roi SellAxe/AutoSell cung tat qua lau) -> coi nhu phien moi
        if (running && !hudOn && now - lastTick > STALE_MILLIS) running = false;
        lastTick = now;

        if (running || latched) return;

        running = true;
        start = now;
        total = 0;
        axeWanted = false;
        sellWanted = false;
        if (hud != null && !hudOn) hud.toggle();
    }

    /** ProfitModule ghi nhan module sell nao dang bat trong phien (de biet "mot trong hai tat"). */
    public static synchronized void observe(boolean axeOn, boolean sellOn) {
        if (axeOn) axeWanted = true;
        if (sellOn) sellWanted = true;
    }

    public static synchronized boolean axeWanted() {
        return axeWanted;
    }

    public static synchronized boolean sellWanted() {
        return sellWanted;
    }

    /** Ket thuc phien: so lieu va thoi gian ve 0. latch = true thi doi den khi bat lai SellAxe/AutoSell moi bat dau phien moi. */
    public static synchronized void end(boolean latch) {
        running = false;
        total = 0;
        start = 0;
        axeWanted = false;
        sellWanted = false;
        latched = latch;
    }

    /** Xoa so lieu va tinh lai tu bay gio (phien van tiep tuc). */
    public static synchronized void reset() {
        total = 0;
        if (running) start = System.currentTimeMillis();
    }

    public static synchronized boolean running() {
        return running;
    }

    public static synchronized void add(double amount) {
        if (running && amount > 0) total += amount;
    }

    public static synchronized double total() {
        return total;
    }

    public static synchronized long elapsedMillis() {
        return running ? System.currentTimeMillis() - start : 0;
    }
}
