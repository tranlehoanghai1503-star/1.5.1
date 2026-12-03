package com.hai.selldonutsmp.util;

import com.hai.selldonutsmp.modules.SellAxeModule;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;

/**
 * Chot chan sau khi TAT SellAxe: module da tat thi khong con tick nua, nen neu co gi bam lai phim sau do
 * (vi du: game khoi phuc trang thai toggle cua sneak khi dong giao dien Meteor/tui do) thi khong ai nha ra.
 * KeyGuard tu dang ky khi SellAxe tat, nha sneak / chuot phai / chuot trai moi tick khi KHONG co giao dien nao mo,
 * va tu huy sau khi da yen 1 giay, hoac khi SellAxe duoc bat lai.
 */
public final class KeyGuard {
    private static final KeyGuard INSTANCE = new KeyGuard();
    private static boolean armed = false;

    private int quiet = 0; // so tick lien tiep khong co giao dien nao mo

    private KeyGuard() {}

    public static void arm() {
        INSTANCE.quiet = 0;
        if (armed) return;
        armed = true;
        MeteorClient.EVENT_BUS.subscribe(INSTANCE);
    }

    private static void disarm() {
        if (!armed) return;
        armed = false;
        MeteorClient.EVENT_BUS.unsubscribe(INSTANCE);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        MinecraftClient mc = MinecraftClient.getInstance();
        SellAxeModule sellAxe = Modules.get().get(SellAxeModule.class);

        // Roi game, hoac SellAxe da duoc bat lai (no tu quan ly phim) -> het viec
        if (mc.player == null || mc.options == null || (sellAxe != null && sellAxe.isActive())) {
            disarm();
            return;
        }

        // Dang mo giao dien (vi du bang module cua Meteor): doi dong lai, luc do game moi khoi phuc trang thai toggle
        if (mc.currentScreen != null) {
            quiet = 0;
            return;
        }

        release(mc.options.sneakKey);
        release(mc.options.useKey);
        release(mc.options.attackKey);

        if (++quiet >= 20) disarm();
    }

    // Nha phim dung ca o che do Hold lan Toggle
    private static void release(KeyBinding key) {
        if (!key.isPressed()) return;
        key.setPressed(false);
        if (key.isPressed()) key.setPressed(true); // che do toggle: setPressed(false) bi bo qua, bam them 1 lan de dao
    }
}
