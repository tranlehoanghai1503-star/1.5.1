package com.hai.selldonutsmp.modules;

import com.hai.selldonutsmp.SellDonutSMPAddon;
import com.hai.selldonutsmp.util.ChatPrice;
import com.hai.selldonutsmp.util.Money;
import com.hai.selldonutsmp.util.ProfitTracker;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;

/**
 * Bang profit o tren cung man hinh (chinh giua), tu bat khi bat SellAxe / AutoSell va tu tat + reset khi tat:
 *   Total earned: tong tien (cong tu cac dong chat chi gom dau $ + so tien)
 *   Profit: tong tien chia cho thoi gian da chay (mac dinh moi gio)
 *   Time: thoi gian treo ke tu luc bat
 */
public class ProfitModule extends Module {
    public enum Unit {
        HOUR("Moi gio ($/h)", 3_600_000.0, "/h"),
        MINUTE("Moi phut ($/min)", 60_000.0, "/min"),
        DAY("Moi ngay ($/day)", 86_400_000.0, "/day");

        private final String title;
        private final double millis;
        private final String suffix;

        Unit(String title, double millis, String suffix) {
            this.title = title;
            this.millis = millis;
            this.suffix = suffix;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public enum EndMode {
        BOTH_OFF("Ca hai deu tat"),
        ONE_OFF("Mot trong hai tat");

        private final String title;

        EndMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    private static final Color WHITE = new Color(255, 255, 255);
    private static final Color GREEN = new Color(85, 255, 85);
    private static final Color GRAY = new Color(200, 200, 200);

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Unit> unit = sgGeneral.add(new EnumSetting.Builder<Unit>()
        .name("don-vi-profit")
        .description("Dong Profit tinh theo gio, phut hay ngay (mac dinh: gio).")
        .defaultValue(Unit.HOUR)
        .build()
    );

    private final Setting<EndMode> endMode = sgGeneral.add(new EnumSetting.Builder<EndMode>()
        .name("tat-profit-khi")
        .description("Ca hai deu tat: tat va reset khi SellAxe va AutoSell deu tat. Mot trong hai tat: tat va reset ngay khi tat bat ky cai nao dang dung. AutoPay tat/bat tam thoi khong tinh.")
        .defaultValue(EndMode.BOTH_OFF)
        .build()
    );

    private final Setting<Boolean> showTime = sgGeneral.add(new BoolSetting.Builder()
        .name("hien-thoi-gian-treo")
        .description("Hien dong Time: thoi gian treo ke tu luc bat SellAxe / AutoSell.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> yOffset = sgGeneral.add(new IntSetting.Builder()
        .name("cach-mep-tren")
        .description("Khoang cach tu mep tren man hinh toi dong dau tien.")
        .defaultValue(6)
        .min(0)
        .sliderMax(200)
        .build()
    );

    private final Setting<Double> scale = sgGeneral.add(new DoubleSetting.Builder()
        .name("co-chu")
        .description("Co chu cua bang profit.")
        .defaultValue(1.0)
        .min(0.5)
        .sliderMax(3)
        .build()
    );

    private final Setting<Boolean> resetNow = sgGeneral.add(new BoolSetting.Builder()
        .name("reset-profit")
        .description("Bat len de xoa so lieu va tinh lai tu bay gio (tu tat sau khi reset).")
        .defaultValue(false)
        .build()
    );

    public ProfitModule() {
        super(SellDonutSMPAddon.CATEGORY, "Profit", "Bang profit o tren cung man hinh: tong tien ban duoc, tien kiem duoc moi gio va thoi gian treo.");
    }

    // Cong tien: chi nhung dong chat gom dau $ (hoac bieu tuong) roi so tien, truoc dau $ khong co chu (bo qua "You paid", "X paid you $"...)
    @EventHandler
    private void onMessage(ReceiveMessageEvent event) {
        if (!ProfitTracker.running()) return;
        double amount = ChatPrice.leadingAmount(event.getMessage());
        if (amount > 0) ProfitTracker.add(amount);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (resetNow.get()) {
            ProfitTracker.reset();
            resetNow.set(false);
        }
        if (!ProfitTracker.running()) return;

        SellAxeModule axe = Modules.get().get(SellAxeModule.class);
        AutoSellModule sell = Modules.get().get(AutoSellModule.class);
        AutoPayModule pay = Modules.get().get(AutoPayModule.class);

        boolean axeOn = axe != null && axe.isActive();
        boolean sellOn = sell != null && sell.isActive();
        if (pay != null && pay.isHoldingModules()) return; // AutoPay dang tat tam de pay -> khong tinh la tat

        ProfitTracker.observe(axeOn, sellOn);

        boolean ended;
        boolean latch = endMode.get() == EndMode.ONE_OFF;
        if (latch) {
            ended = (ProfitTracker.axeWanted() && !axeOn) || (ProfitTracker.sellWanted() && !sellOn) || (!axeOn && !sellOn);
        } else {
            ended = !axeOn && !sellOn;
        }

        if (ended) { // tat bang + reset
            ProfitTracker.end(latch);
            toggle();
        }
    }

    @EventHandler
    private void onRender(Render2DEvent event) {
        if (mc.player == null || !ProfitTracker.running()) return;

        double total = ProfitTracker.total();
        long elapsedMs = ProfitTracker.elapsedMillis();
        // Chia cho thoi gian ke tu luc bat (toi thieu 1 phut de con so khong nhay vot luc moi bat)
        double perUnit = total / (Math.max(elapsedMs, 60_000L) / unit.get().millis);

        double s = 0.45 * scale.get();
        double gap = 12 * scale.get();
        double y = yOffset.get();

        draw("Total earned: " + Money.format(total), event.screenWidth, y, s, WHITE);
        draw("Profit: " + Money.format(perUnit) + unit.get().suffix, event.screenWidth, y + gap, s, GREEN);
        if (showTime.get()) {
            long sec = elapsedMs / 1000;
            draw(String.format("Time: %02d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60), event.screenWidth, y + gap * 2, s, GRAY);
        }
    }

    private void draw(String line, int screenWidth, double y, double s, Color color) {
        TextRenderer text = TextRenderer.get();
        text.begin(s, false, true);
        double w = text.getWidth(line);
        text.render(line, screenWidth / 2.0 - w / 2.0, y, color, true);
        text.end();
    }
}
