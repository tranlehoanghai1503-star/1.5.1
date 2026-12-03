package com.hai.selldonutsmp.modules;

import com.hai.selldonutsmp.SellDonutSMPAddon;
import com.hai.selldonutsmp.util.PriceReader;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * AutoOrder: giao do vao ORDER cua mot nick khac, lam NHANH nhat co the (khong cho co dinh, moi buoc kiem tra moi tick).
 * Moi dot: /order <nick> -> bam NGAY vao order cua mon da chon ngay tick dau tien mon do hien ra (thuong o o 1) ->
 * menu giao do -> day het mon da chon (shift-click tat ca trong 1 tick) -> du so o thi ESC -> bam nut confirm
 * (kinh xanh lime) -> server tu mo lai menu giao do -> lap lai cho den khi het do.
 */
public class AutoOrderModule extends Module {
    private enum State { IDLE, WAIT_LIST, WAIT_MENU, PUSH, SETTLE, WAIT_CONFIRM, AFTER_CONFIRM }

    private static final Pattern DOLLAR_AFTER = Pattern.compile("(?i)^\\s*([\\d,]+(?:\\.\\d+)?[kmbt]?)(?![a-z])");
    private static final int MAX_PASSES = 3;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgMenu = settings.createGroup("Cho menu");
    private final SettingGroup sgInfo = settings.createGroup("Thong bao");

    // ---------- Chung ----------
    private final Setting<String> orderName = sgGeneral.add(new StringSetting.Builder()
        .name("ten-nick-dat-order")
        .description("Nick da dat order mon can nhan. Nick PE (Bedrock) co dau . o dau, vi du .bao")
        .defaultValue("")
        .build()
    );

    private final Setting<String> orderCommand = sgGeneral.add(new StringSetting.Builder()
        .name("lenh-order")
        .description("Lenh mo order (khong can dau /). Mac dinh order -> mod go /order <nick>.")
        .defaultValue("order")
        .build()
    );

    private final Setting<List<Item>> items = sgGeneral.add(new ItemListSetting.Builder()
        .name("chon-item")
        .description("Chi giao nhung item nay, vao dung order cua mon do (de khong giao nham do khac).")
        .defaultValue(new ArrayList<>())
        .build()
    );

    private final Setting<Double> maxPrice = sgGeneral.add(new DoubleSetting.Builder()
        .name("gia-order-toi-da")
        .description("Bo qua order co gia moi mon cao hon muc nay (mac dinh $1, gan nhu chuyen do mien phi).")
        .defaultValue(1)
        .min(0)
        .sliderMax(1000)
        .build()
    );

    private final Setting<Boolean> acceptUnknownPrice = sgGeneral.add(new BoolSetting.Builder()
        .name("nhan-order-khong-doc-duoc-gia")
        .description("Bat: order dung mon nhung khong doc duoc gia thi van giao (nhanh, khong bi ket). Tat: chi giao khi doc duoc gia va gia hop le.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> interval = sgGeneral.add(new IntSetting.Builder()
        .name("tick-lap-lai")
        .description("Sau moi dot giao xong, cho bao nhieu tick roi bat dau dot moi (20 tick = 1 giay).")
        .defaultValue(60)
        .min(1)
        .sliderMax(1200)
        .build()
    );

    private final Setting<Integer> minStacks = sgGeneral.add(new IntSetting.Builder()
        .name("toi-thieu-o-item")
        .description("Trong tui do phai co it nhat bay nhieu o item da chon thi moi mo /order.")
        .defaultValue(1)
        .min(1)
        .sliderMax(36)
        .build()
    );

    // ---------- Cho menu ----------
    private final Setting<Integer> needSlots = sgMenu.add(new IntSetting.Builder()
        .name("so-o-can-day-moi-lan-giao")
        .description("Menu giao do phai day du bay nhieu o thi moi ESC va bam confirm (36 = day menu giao).")
        .defaultValue(36)
        .min(1)
        .sliderMax(54)
        .build()
    );

    private final Setting<Boolean> onlyWhenFull = sgMenu.add(new BoolSetting.Builder()
        .name("chi-giao-khi-day-du")
        .description("Bat: chua du so o thi KHONG ESC/confirm, thoat menu de do tra ve tui. Tat: giao luon so do da day len.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> confirmSlot = sgMenu.add(new IntSetting.Builder()
        .name("o-confirm")
        .description("O nut confirm (kinh xanh lime) trong menu xac nhan, tinh tu 1. Khong thay o nay thi mod tim kinh xanh lime khac.")
        .defaultValue(16)
        .min(1)
        .sliderMax(54)
        .build()
    );

    private final Setting<Integer> confirmRetryTicks = sgMenu.add(new IntSetting.Builder()
        .name("cho-bam-lai-confirm-tick")
        .description("Bam confirm xong ma menu confirm van chua doi (server chua nhan) thi sau bao nhieu tick bam lai.")
        .defaultValue(4)
        .min(1)
        .sliderMax(40)
        .build()
    );

    private final Setting<Integer> maxConfirmClicks = sgMenu.add(new IntSetting.Builder()
        .name("so-lan-bam-confirm-toi-da")
        .description("Bam confirm toi da bao nhieu lan moi dot de chac chan menu giao do hien lai (bam lai chi khi menu confirm van con).")
        .defaultValue(3)
        .min(1)
        .sliderMax(10)
        .build()
    );

    private final Setting<Integer> stacksPerTick = sgMenu.add(new IntSetting.Builder()
        .name("so-o-day-moi-tick")
        .description("Moi tick day toi da bao nhieu o. 64 = day HET trong mot tick (giong Setting 1 cua AutoSell).")
        .defaultValue(64)
        .min(1)
        .sliderMax(64)
        .build()
    );

    private final Setting<Integer> startDelay = sgMenu.add(new IntSetting.Builder()
        .name("cho-truoc-khi-day-tick")
        .description("Menu giao do mo ra roi cho bao nhieu tick thi bat dau day (1 = nhanh nhat).")
        .defaultValue(1)
        .min(1)
        .sliderMax(20)
        .build()
    );

    private final Setting<Integer> settleTicks = sgMenu.add(new IntSetting.Builder()
        .name("cho-server-dong-bo-tick")
        .description("Sau khi day xong cho bao nhieu tick de server cap nhat roi moi kiem tra du o (nho = nhanh hon).")
        .defaultValue(4)
        .min(2)
        .sliderMax(60)
        .build()
    );

    private final Setting<Boolean> verifyTwice = sgMenu.add(new BoolSetting.Builder()
        .name("kiem-tra-day-2-lan")
        .description("Bat: kiem tra du o 2 lan truoc khi ESC (chac hon nhung cham hon). Mac dinh tat de giao nhanh.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> listWaitSeconds = sgMenu.add(new IntSetting.Builder()
        .name("cho-danh-sach-giay")
        .description("Moi lan mo danh sach order, quet moi tick va bam ngay khi thay mon; neu chung nay giay van khong thay thi sang trang ke.")
        .defaultValue(3)
        .min(1)
        .sliderMax(15)
        .build()
    );

    private final Setting<Integer> pages = sgMenu.add(new IntSetting.Builder()
        .name("so-trang-toi-da")
        .description("Quet toi da bao nhieu trang danh sach order cua nick.")
        .defaultValue(3)
        .min(1)
        .sliderMax(10)
        .build()
    );

    private final Setting<Integer> pageSlot = sgMenu.add(new IntSetting.Builder()
        .name("o-mui-ten-sang-trang")
        .description("O mui ten sang trang sau trong danh sach order (tinh tu 1).")
        .defaultValue(54)
        .min(1)
        .sliderMax(54)
        .build()
    );

    private final Setting<Integer> waitMenuSeconds = sgMenu.add(new IntSetting.Builder()
        .name("cho-mo-menu-giay")
        .description("Toi da bao nhieu giay cho moi menu mo ra (qua thoi gian nay se bao loi).")
        .defaultValue(5)
        .min(1)
        .sliderMax(20)
        .build()
    );

    private final Setting<Integer> retryAfterFail = sgMenu.add(new IntSetting.Builder()
        .name("thu-lai-sau-loi-giay")
        .description("Khong thay order / menu bi loi thi doi bao nhieu giay roi thu lai (order het hoac bi huy).")
        .defaultValue(30)
        .min(5)
        .sliderMax(300)
        .build()
    );

    // ---------- Thong bao ----------
    private final Setting<Boolean> showErrors = sgInfo.add(new BoolSetting.Builder()
        .name("bao-loi")
        .description("In 1 dong ly do khi khong giao duoc (khong thay order, khong mo duoc menu...). Khong in cac buoc binh thuong.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> debug = sgInfo.add(new BoolSetting.Builder()
        .name("go-loi")
        .description("In chi tiet tung buoc va noi dung cac menu (de gui cho tac gia khi chua dung).")
        .defaultValue(false)
        .build()
    );

    private State state = State.IDLE;
    private int wait = 20;
    private int timer = 0;
    private int listTicks = 0;
    private int page = 1;
    private int pass = 1;
    private int confirmClicks = 0;
    private int sinceConfirmClick = 0;
    private int pushed = 0;
    private int listSyncId = -1;
    private int confirmSyncId = -1;
    private int tick = 0;
    private int lastErrTick = -100000;
    private int stuckTicks = 0;
    private boolean pickPlace = false;
    private boolean deliverClicked = false;
    private boolean fullVerified = false;
    private Object lastWorld = null;
    private State lastState = State.IDLE;
    private final ArrayDeque<Integer> queue = new ArrayDeque<>();

    public AutoOrderModule() {
        super(SellDonutSMPAddon.CATEGORY, "AutoOrder", "Giao do vao order cua mot nick: /order, day het do, ESC, bam confirm, lap lai.");
    }

    /** Cac module khac dung ham nay de tranh mo giao dien cung luc. */
    public boolean isBusy() {
        return state != State.IDLE;
    }

    @Override
    public void onActivate() {
        state = State.IDLE;
        lastWorld = mc.world;
        stuckTicks = 0;
        boolean justJoined = mc.player == null || mc.player.age < 40;
        wait = justJoined ? 100 : 5;
    }

    @Override
    public void onDeactivate() {
        if (state != State.IDLE && mc.player != null && mc.currentScreen instanceof GenericContainerScreen) {
            mc.player.closeHandledScreen();
        }
        state = State.IDLE;
    }

    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        lastWorld = mc.world;
        abort(100);
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        state = State.IDLE;
        queue.clear();
        lastWorld = null;
    }

    // Canh bao restart region: dung lai, SellAxe (neu dang bat) cho restart xong roi 5 giay sau chay lai
    @EventHandler
    private void onMessage(ReceiveMessageEvent event) {
        String m = event.getMessage().getString().toLowerCase();
        if (!m.contains("server are updating") && !m.contains("server is updating")) return;

        SellAxeModule sa = Modules.get().get(SellAxeModule.class);
        abort(sa != null && sa.isActive() ? 100 : 600);
    }

    private void abort(int nextWait) {
        if (state != State.IDLE && mc.player != null && mc.currentScreen instanceof GenericContainerScreen) {
            mc.player.closeHandledScreen();
        }
        state = State.IDLE;
        queue.clear();
        wait = nextWait;
    }

    // Moi thong bao chi tiet chi in khi bat go-loi; loi quan trong chi in toi da 1 lan moi 30 giay
    private void say(String msg) {
        if (debug.get()) info("%s", msg);
    }

    private void err(String msg) {
        if (!showErrors.get() || tick - lastErrTick < 600) return;
        lastErrTick = tick;
        warning("%s", msg);
    }

    // ---------- Tien trinh ----------

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        tick++;
        if (mc.player == null || mc.world == null || mc.interactionManager == null) return;

        // Doi world ma khong co su kien join (bi chuyen region) -> huy, 5 giay sau chay lai
        if (mc.world != lastWorld) {
            boolean first = lastWorld == null;
            lastWorld = mc.world;
            if (!first) abort(100);
        }

        // Chot an toan: ket o mot buoc qua 30 giay thi dat lai
        if (state != State.IDLE && state == lastState) {
            if (++stuckTicks > 600) {
                err("AutoOrder bi ket qua lau, dat lai.");
                stuckTicks = 0;
                abort(100);
            }
        } else {
            stuckTicks = 0;
        }
        lastState = state;

        switch (state) {
            case IDLE -> idle();
            case WAIT_LIST -> waitList();
            case WAIT_MENU -> waitMenu();
            case PUSH -> {
                if (--timer <= 0) push();
            }
            case SETTLE -> {
                if (--timer <= 0) settle();
            }
            case WAIT_CONFIRM -> waitConfirm();
            case AFTER_CONFIRM -> afterConfirm();
        }
    }

    private void idle() {
        if (--wait > 0) return;

        if (mc.player.isDead()) {
            wait = 20;
            return;
        }
        SellAxeModule axe = Modules.get().get(SellAxeModule.class);
        if (axe != null && axe.isActive() && axe.isRestarting()) { // SellAxe dang cho restart region -> doi theo
            wait = 100;
            return;
        }
        AutoSellModule sell = Modules.get().get(AutoSellModule.class);
        AutoPayModule pay = Modules.get().get(AutoPayModule.class);
        if ((axe != null && axe.isBuyingFood()) || (sell != null && sell.isBusy()) || (pay != null && pay.isBusy()) || mc.currentScreen != null) {
            wait = 10; // dang co viec khac dung giao dien / tien
            return;
        }

        if (orderName.get().isBlank()) {
            err("Chua nhap ten nick dat order cho AutoOrder.");
            wait = interval.get();
            return;
        }
        if (items.get().isEmpty()) {
            err("Chua chon item nao trong chon-item cua AutoOrder.");
            wait = interval.get();
            return;
        }
        if (countSelected() < minStacks.get()) {
            wait = interval.get();
            return;
        }

        String cmd = orderCommand.get().trim();
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        String full = "/" + cmd + " " + orderName.get().trim();
        ChatUtils.sendPlayerMsg(full);
        say("Gui lenh " + full);

        page = 1;
        pushed = 0;
        listSyncId = -1;
        listTicks = 0;
        state = State.WAIT_LIST;
        timer = waitMenuSeconds.get() * 20;
    }

    // Danh sach order: quet MOI TICK, thay mon da chon (gia hop le) la bam ngay, khong cho co dinh
    private void waitList() {
        GenericContainerScreenHandler h = handler();
        if (h == null) {
            if (--timer <= 0) fail("Khong mo duoc danh sach order cua nick " + orderName.get() + ".");
            return;
        }
        if (h.syncId != listSyncId) { // giao dien moi mo
            listSyncId = h.syncId;
            listTicks = 0;
            if (page == 1) dump("danh sach order", h);
        }

        int found = findOrderSlot(h);
        if (found >= 0) {
            say("Bam order o o " + (found + 1) + " (trang " + page + ").");
            click(h, found, SlotActionType.PICKUP);
            deliverClicked = false;
            state = State.WAIT_MENU;
            timer = waitMenuSeconds.get() * 20;
            return;
        }

        // Chua thay mon: cho server do danh sach vao (toi da cho-danh-sach-giay), roi moi sang trang ke
        if (++listTicks < listWaitSeconds.get() * 20) return;

        if (page >= pages.get()) {
            fail("Khong thay order mon da chon (gia toi da " + trim(maxPrice.get()) + ") cua nick " + orderName.get()
                + ". Danh sach co: " + listSummary(h));
            return;
        }
        int idx = pageSlot.get() - 1;
        if (idx < 0 || idx >= topSize(h) || !h.getSlot(idx).getStack().isOf(Items.ARROW)) {
            fail("Khong thay order mon da chon va khong co mui ten sang trang o o " + pageSlot.get()
                + ". Danh sach co: " + listSummary(h));
            return;
        }
        click(h, idx, SlotActionType.PICKUP);
        page++;
        listTicks = 0;
    }

    // Order cua mon da chon: gia doc duoc thi phai <= gia-toi-da; khong doc duoc gia thi theo cai dat
    private int findOrderSlot(GenericContainerScreenHandler h) {
        int limit = Math.min(45, topSize(h));
        for (int i = 0; i < limit; i++) {
            ItemStack st = h.getSlot(i).getStack();
            if (!isSelected(st)) continue;

            double price = PriceReader.read(st, DOLLAR_AFTER);
            if (price >= 0) {
                if (price <= maxPrice.get() + 1e-9) return i;
                continue; // gia cao hon muc cho phep
            }
            if (acceptUnknownPrice.get()) return i;
        }
        return -1;
    }

    // Sau khi bam order: co the co nut Deliver trung gian, roi moi toi menu giao do. Kiem tra moi tick.
    private void waitMenu() {
        GenericContainerScreenHandler h = handler();
        if (h == null || h.syncId == listSyncId) { // chua co menu moi
            if (--timer <= 0) fail("Bam vao order nhung khong mo menu giao do.");
            return;
        }

        int deliver = deliverClicked ? -1 : findByName(h, "deliver");
        if (deliver >= 0) {
            dump("menu order", h);
            click(h, deliver, SlotActionType.PICKUP);
            deliverClicked = true;
            listSyncId = h.syncId; // cho menu ke tiep (co syncId moi)
            timer = waitMenuSeconds.get() * 20;
            return;
        }

        if (looksLikeDelivery(h)) {
            dump("menu giao do", h);
            pass = 1;
            pickPlace = false;
            fullVerified = false;
            startPass(h);
            return;
        }

        if (--timer <= 0) fail("Khong nhan ra menu giao do (bat go-loi de xem noi dung menu).");
    }

    // Lap danh sach toan bo o item da chon trong tui do, roi day het
    private void startPass(GenericContainerScreenHandler h) {
        queue.clear();
        for (int i = topSize(h); i < h.slots.size(); i++) {
            if (isSelected(h.getSlot(i).getStack())) queue.add(i);
        }
        say("Luot " + pass + ": " + queue.size() + " o can day (" + (pickPlace ? "nhat-tha" : "shift-click") + ").");
        state = State.PUSH;
        timer = Math.max(1, startDelay.get());
    }

    // Day TOAN BO hang doi len menu trong mot lan (toi da so-o-day-moi-tick o moi tick)
    private void push() {
        GenericContainerScreenHandler h = handler();
        if (h == null) {
            finish();
            return;
        }

        int batch = Math.max(1, stacksPerTick.get());
        int done = 0;
        while (done < batch) {
            if (firstEmptyTop(h) < 0) { // da day du so o can
                toSettle();
                return;
            }
            Integer src = queue.poll();
            if (src == null) {
                toSettle();
                return;
            }
            if (!isSelected(h.getSlot(src).getStack())) continue;

            if (pickPlace) {
                int dst = firstEmptyTop(h);
                click(h, src, SlotActionType.PICKUP);
                click(h, dst, SlotActionType.PICKUP);
            } else {
                click(h, src, SlotActionType.QUICK_MOVE);
            }
            pushed++;
            done++;
        }
        timer = 1;
    }

    private void toSettle() {
        state = State.SETTLE;
        timer = Math.max(1, settleTicks.get());
    }

    // Cho server dong bo (ngan) roi kiem tra: du so o chua?
    private void settle() {
        GenericContainerScreenHandler h = handler();
        if (h == null) {
            finish();
            return;
        }

        boolean full = firstEmptyTop(h) < 0;
        boolean remain = findSelected(h) >= 0;

        if (full) {
            if (verifyTwice.get() && !fullVerified) {
                fullVerified = true;
                toSettle();
                return;
            }
            fullVerified = false;
            deliver();
            return;
        }
        fullVerified = false;

        if (remain && pass < MAX_PASSES) { // server chua nhan het -> thu lai bang cach nhat-tha
            pass++;
            pickPlace = true;
            startPass(h);
            return;
        }

        if (!onlyWhenFull.get() && pushed > 0) {
            deliver();
            return;
        }
        say("Chua du " + needSlots.get() + " o, thoat menu khong confirm (do tra ve tui).");
        finish();
    }

    // ESC: dong menu giao do -> server hien menu "Confirm Delivery"
    private void deliver() {
        say("Du o, bam ESC de ra menu confirm.");
        if (mc.player != null) mc.player.closeHandledScreen();
        state = State.WAIT_CONFIRM;
        timer = waitMenuSeconds.get() * 20;
    }

    // Menu confirm: kiem tra moi tick, thay nut la bam ngay
    private void waitConfirm() {
        GenericContainerScreenHandler h = handler();
        if (h == null) {
            if (--timer <= 0) fail("Khong thay menu confirm sau khi ESC.");
            return;
        }

        int idx = findConfirm(h);
        if (idx < 0) {
            if (--timer <= 0) fail("Khong thay nut confirm (kinh xanh lime) trong menu xac nhan.");
            return;
        }

        dump("menu confirm", h);
        click(h, idx, SlotActionType.PICKUP);
        say("Bam confirm o o " + (idx + 1) + ".");
        confirmSyncId = h.syncId;
        confirmClicks = 1;
        sinceConfirmClick = 0;
        state = State.AFTER_CONFIRM;
        timer = 80;
    }

    // Sau confirm server tu mo lai menu giao do: con do thi day tiep ngay, het do thi xong dot
    private void afterConfirm() {
        GenericContainerScreenHandler h = handler();
        if (h != null && h.syncId != confirmSyncId && looksLikeDelivery(h)) {
            if (findSelected(h) < 0) {
                finish();
                return;
            }
            pass = 1;
            pickPlace = false;
            fullVerified = false;
            startPass(h);
            return;
        }
        // Menu confirm van con (nut chua phan hoi, bam qua nhanh) -> bam lai cho chac, chi khi con dung menu confirm do
        if (h != null && h.syncId == confirmSyncId) {
            int idx = findConfirm(h);
            if (idx >= 0 && ++sinceConfirmClick >= confirmRetryTicks.get() && confirmClicks < maxConfirmClicks.get()) {
                click(h, idx, SlotActionType.PICKUP);
                confirmClicks++;
                sinceConfirmClick = 0;
                say("Menu confirm chua doi, bam lai lan " + confirmClicks + ".");
            }
        }

        if (--timer <= 0) finish();
    }

    private void finish() {
        if (mc.player != null && mc.currentScreen instanceof GenericContainerScreen) mc.player.closeHandledScreen();
        state = State.IDLE;
        wait = interval.get();
        queue.clear();
    }

    private void fail(String reason) {
        err(reason);
        if (mc.player != null && mc.currentScreen instanceof GenericContainerScreen) mc.player.closeHandledScreen();
        state = State.IDLE;
        wait = retryAfterFail.get() * 20;
        queue.clear();
    }

    // ---------- Tien ich ----------

    private GenericContainerScreenHandler handler() {
        return mc.currentScreen instanceof GenericContainerScreen s ? s.getScreenHandler() : null;
    }

    private int topSize(GenericContainerScreenHandler h) {
        return h.getRows() * 9;
    }

    private int need(GenericContainerScreenHandler h) {
        return Math.min(needSlots.get(), topSize(h));
    }

    private boolean isSelected(ItemStack s) {
        return !s.isEmpty() && items.get().contains(s.getItem());
    }

    private int firstEmptyTop(GenericContainerScreenHandler h) {
        int limit = need(h);
        for (int i = 0; i < limit; i++) {
            if (h.getSlot(i).getStack().isEmpty()) return i;
        }
        return -1;
    }

    private int findSelected(GenericContainerScreenHandler h) {
        for (int i = topSize(h); i < h.slots.size(); i++) {
            if (isSelected(h.getSlot(i).getStack())) return i;
        }
        return -1;
    }

    // Menu giao do: it nhat 4 hang va phan lon cac o can dung dang trong
    private boolean looksLikeDelivery(GenericContainerScreenHandler h) {
        if (h.getRows() < 4) return false;
        int limit = need(h);
        int empty = 0;
        for (int i = 0; i < limit; i++) {
            if (h.getSlot(i).getStack().isEmpty()) empty++;
        }
        return empty >= Math.max(1, limit / 2);
    }

    private int findByName(GenericContainerScreenHandler h, String word) {
        int top = topSize(h);
        for (int i = 0; i < top; i++) {
            ItemStack st = h.getSlot(i).getStack();
            if (!st.isEmpty() && st.getName().getString().toLowerCase().contains(word)) return i;
        }
        return -1;
    }

    // Nut confirm: kinh xanh lime o o cai dat, hoac kinh xanh lime / bloc xanh / ten co chu confirm o cho khac
    private int findConfirm(GenericContainerScreenHandler h) {
        int top = topSize(h);
        int idx = confirmSlot.get() - 1;
        if (idx >= 0 && idx < top && h.getSlot(idx).getStack().isOf(Items.LIME_STAINED_GLASS_PANE)) return idx;
        for (int i = 0; i < top; i++) {
            ItemStack st = h.getSlot(i).getStack();
            if (st.isEmpty()) continue;
            if (st.isOf(Items.LIME_STAINED_GLASS_PANE) || st.isOf(Items.LIME_CONCRETE) || st.isOf(Items.EMERALD_BLOCK)) return i;
            if (st.getName().getString().toLowerCase().contains("confirm")) return i;
        }
        return -1;
    }

    private int countSelected() {
        int n = 0;
        for (int i = 9; i <= 44; i++) {
            if (isSelected(mc.player.playerScreenHandler.getSlot(i).getStack())) n++;
        }
        return n;
    }

    // Tom tat toi da 6 mon dau tien trong danh sach (de bao loi cho de chan doan)
    private String listSummary(GenericContainerScreenHandler h) {
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (int i = 0; i < topSize(h) && shown < 6; i++) {
            ItemStack st = h.getSlot(i).getStack();
            if (st.isEmpty()) continue;
            if (shown > 0) sb.append(", ");
            sb.append("o").append(i + 1).append("=").append(st.getName().getString().replace("%", ""));
            shown++;
        }
        return shown == 0 ? "(trong)" : sb.toString();
    }

    private String trim(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    private void click(GenericContainerScreenHandler h, int slot, SlotActionType type) {
        mc.interactionManager.clickSlot(h.syncId, slot, 0, type, mc.player);
    }

    // In tieu de + ten cac mon o phan tren cua menu (chi khi bat go-loi) de chinh khi menu khac mong doi
    private void dump(String label, GenericContainerScreenHandler h) {
        if (!debug.get() || !(mc.currentScreen instanceof GenericContainerScreen s)) return;
        info("[%s] tieu de: %s, %s hang", label, s.getTitle().getString(), String.valueOf(h.getRows()));
        int shown = 0;
        for (int i = 0; i < topSize(h) && shown < 18; i++) {
            ItemStack st = h.getSlot(i).getStack();
            if (st.isEmpty()) continue;
            info("[%s] o %s: %s x%s", label, String.valueOf(i + 1), st.getName().getString(), String.valueOf(st.getCount()));
            shown++;
        }
    }
}
