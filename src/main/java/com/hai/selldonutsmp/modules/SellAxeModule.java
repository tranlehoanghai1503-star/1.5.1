package com.hai.selldonutsmp.modules;

import com.hai.selldonutsmp.SellDonutSMPAddon;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import com.hai.selldonutsmp.util.KeyGuard;
import com.hai.selldonutsmp.util.ProfitTracker;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.Freecam;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.block.ChestBlock;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.OverlayMessageS2CPacket;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;

import java.util.Set;
import java.util.regex.Pattern;

public class SellAxeModule extends Module {
    // Do an KHONG tu dua len tay phu (co hai, dich chuyen hoac qua quy)
    private static final Set<Item> BAD_FOOD = Set.of(
        Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.PUFFERFISH, Items.POISONOUS_POTATO,
        Items.CHORUS_FRUIT, Items.SUSPICIOUS_STEW, Items.CHICKEN,
        Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgDeath = settings.createGroup("Khi chet");
    private final SettingGroup sgRestart = settings.createGroup("Khi restart region");
    private final SettingGroup sgIdle = settings.createGroup("Chong dung yen");
    private final SettingGroup sgFood = settings.createGroup("Mua do an");
    private final FoodBuyer foodBuyer = new FoodBuyer(sgFood);

    // ---------- Chung ----------
    private final Setting<Boolean> sneak = sgGeneral.add(new BoolSetting.Builder()
        .name("giu-sneak")
        .description("Giu phim sneak o buoc dau tien.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> stepWait = sgGeneral.add(new IntSetting.Builder()
        .name("cho-giua-cac-buoc-giay")
        .description("Thoi gian cho giua cac buoc: food sang tay phu, cam axe, doi mu rua, bat sneak.")
        .defaultValue(2)
        .min(0)
        .sliderMax(10)
        .build()
    );

    private final Setting<Integer> leftDelay = sgGeneral.add(new IntSetting.Builder()
        .name("chuot-trai-sau-chuot-phai-giay")
        .description("Giu chuot phai truoc, sau bao nhieu giay thi giu them chuot trai.")
        .defaultValue(2)
        .min(0)
        .sliderMax(10)
        .build()
    );

    private final Setting<Integer> reconnectDelay = sgGeneral.add(new IntSetting.Builder()
        .name("cho-sau-khi-vao-lai-giay")
        .description("Sau khi vao lai server (hoac het restart region) tat bao nhieu giay roi moi chay lai.")
        .defaultValue(5)
        .min(0)
        .sliderMax(30)
        .build()
    );

    private final Setting<Boolean> homeOnStart = sgGeneral.add(new BoolSetting.Builder()
        .name("tu-home-khi-bat")
        .description("Moi lan bat SellAxe (hoac chay lai sau khi vao lai server) se tu go /home truoc khi bat dau.")
        .defaultValue(true)
        .build()
    );

    private final Setting<String> homeName = sgGeneral.add(new StringSetting.Builder()
        .name("ten-home")
        .description("Ten home dung cho moi lenh /home cua SellAxe (vi du: 1).")
        .defaultValue("1")
        .build()
    );

    private final Setting<Integer> homeWait = sgGeneral.add(new IntSetting.Builder()
        .name("cho-sau-home-giay")
        .description("Sau khi go /home, cho bao nhieu giay cho dich chuyen xong roi moi chay.")
        .defaultValue(5)
        .min(1)
        .sliderMax(30)
        .build()
    );

    private final Setting<Boolean> workInFreecam = sgGeneral.add(new BoolSetting.Builder()
        .name("chay-khi-bat-freecam")
        .description("Khi bat Freecam cua Meteor, SellAxe van chat/an theo huong nhin cua nhan vat (khong theo camera).")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoCloseGui = sgGeneral.add(new BoolSetting.Builder()
        .name("tu-dong-dong-gui-ruong")
        .description("Neu bat ngo mo giao dien ruong (vi du chuot phai bam trung ruong) thi tu dong lai de khong bi ngat chuot trai.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoFood = sgGeneral.add(new BoolSetting.Builder()
        .name("tu-chuyen-do-an-sang-tay-phu")
        .description("Khi tay phu trong, quet toan bo tui do, thay thuc an thi dua sang tay phu de tiep tuc giu chuot phai.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> autoAxe = sgGeneral.add(new BoolSetting.Builder()
        .name("tu-lay-netherite-axe-ra-tay-chinh")
        .description("Khi tay chinh khong cam netherite axe, quet hotbar va tui do roi dua axe ra tay chinh.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> autoCloseDelay = sgGeneral.add(new IntSetting.Builder()
        .name("dong-gui-ruong-sau-giay")
        .description("Giao dien ruong bat ngo mo ra se tu dong sau bao nhieu giay (de ban co thoi gian chuyen do bang tay).")
        .defaultValue(5)
        .min(1)
        .sliderMax(60)
        .build()
    );

    private final Setting<Boolean> turtleShell = sgGeneral.add(new BoolSetting.Builder()
        .name("tu-doi-turtle-shell")
        .description("Co turtle shell trong tui do va dau dang trong thi tu doi len dau.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> antiPause = sgGeneral.add(new BoolSetting.Builder()
        .name("chong-tam-dung-khi-mat-focus")
        .description("Tat che do tu tam dung khi cua so game mat focus va tu dong menu tam dung, de chuot trai khong bi ngat.")
        .defaultValue(true)
        .build()
    );

    // ---------- Khi chet ----------
    private final Setting<Boolean> deathHandling = sgDeath.add(new BoolSetting.Builder()
        .name("tu-xu-ly-khi-chet")
        .description("Khi nhan vat chet (can bat AutoRespawn cua Meteor): tu /home roi tat va bat lai SellAxe.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> deathHomeDelay = sgDeath.add(new IntSetting.Builder()
        .name("cho-home-sau-khi-chet-giay")
        .description("Sau khi chet bao nhieu giay thi go /home (tinh tu luc chet).")
        .defaultValue(5)
        .min(1)
        .sliderMax(30)
        .build()
    );

    private final Setting<Integer> deathRestartDelay = sgDeath.add(new IntSetting.Builder()
        .name("bat-lai-sau-home-giay")
        .description("Sau khi go /home, SellAxe tat va bat lai sau bao nhieu giay.")
        .defaultValue(3)
        .min(1)
        .sliderMax(30)
        .build()
    );

    // ---------- Khi restart region ----------
    private final Setting<String> restartBarRegex = sgRestart.add(new StringSetting.Builder()
        .name("regex-dong-chu-hotbar")
        .description("Regex nhan dong chu tren thanh hotbar khi server dang restart hoac xep hang.")
        .defaultValue("(?i)(restart|updating|queue|position)")
        .build()
    );

    private final Setting<Integer> barGoneSeconds = sgRestart.add(new IntSetting.Builder()
        .name("hotbar-mat-chu-giay")
        .description("Dong chu tren hotbar bien mat lien tuc bao nhieu giay thi coi la restart xong.")
        .defaultValue(3)
        .min(1)
        .sliderMax(15)
        .build()
    );

    private final Setting<Integer> restartFallback = sgRestart.add(new IntSetting.Builder()
        .name("cho-du-phong-giay")
        .description("Neu khong thay dong chu nao tren hotbar thi cho bao nhieu giay roi chay lai.")
        .defaultValue(30)
        .min(5)
        .sliderMax(120)
        .build()
    );

    private final Setting<Integer> restartMaxWait = sgRestart.add(new IntSetting.Builder()
        .name("cho-toi-da-giay")
        .description("Cho toi da bao nhieu giay (phong khi dong chu khong bao gio mat).")
        .defaultValue(120)
        .min(30)
        .sliderMax(1800)
        .build()
    );

    private final Setting<Boolean> debug = sgRestart.add(new BoolSetting.Builder()
        .name("go-loi-hotbar")
        .description("In ra cac dong chu tren hotbar nhan duoc trong luc restart (de chinh regex).")
        .defaultValue(false)
        .build()
    );

    // ---------- Chong dung yen ----------
    private final Setting<Boolean> autoHome = sgIdle.add(new BoolSetting.Builder()
        .name("tu-home-khi-dung-yen")
        .description("Dung yen qua lau thi tu /home.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> idleSeconds = sgIdle.add(new IntSetting.Builder()
        .name("dung-yen-bao-lau-giay")
        .description("Dung yen bao nhieu giay thi /home.")
        .defaultValue(120)
        .min(10)
        .sliderMax(600)
        .build()
    );

    private final Setting<Boolean> noChestHome = sgIdle.add(new BoolSetting.Builder()
        .name("tu-home-khi-khong-chat-ruong")
        .description("Qua lau khong chat duoc ruong thi tu /home.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> noChestSeconds = sgIdle.add(new IntSetting.Builder()
        .name("khong-chat-ruong-bao-lau-giay")
        .description("Bao nhieu giay khong chat ruong thi /home.")
        .defaultValue(120)
        .min(10)
        .sliderMax(600)
        .build()
    );

    private final Setting<Boolean> watchdog = sgIdle.add(new BoolSetting.Builder()
        .name("tu-tat-bat-lai-khi-khong-chat-ruong")
        .description("Cam netherite axe ma khong chat duoc ruong qua so giay ben duoi thi tu tat roi bat lai SellAxe.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> watchdogSeconds = sgIdle.add(new IntSetting.Builder()
        .name("khong-chat-ruong-thi-tat-bat-lai-giay")
        .description("So giay khong chat duoc ruong thi tat roi bat lai SellAxe.")
        .defaultValue(30)
        .min(10)
        .sliderMax(300)
        .build()
    );

    private final Setting<Integer> watchdogRestartDelay = sgIdle.add(new IntSetting.Builder()
        .name("tat-bat-lai-sau-giay")
        .description("Tat SellAxe bao nhieu giay roi bat lai.")
        .defaultValue(3)
        .min(1)
        .sliderMax(30)
        .build()
    );

    private final Setting<Boolean> anyBlock = sgIdle.add(new BoolSetting.Builder()
        .name("tinh-ca-block-khac")
        .description("Tinh ca block khac (barrel, shulker...) la dang chat, khong chi ruong.")
        .defaultValue(false)
        .build()
    );

    // 0 = cho (hoac cho /home), 1 = khoa nhin len (+sneak), 2 = giu chuot phai, 3 = giu ca chuot trai
    // Cac buoc khoi dong (stage = buoc dang lam)
    private static final int S_WAIT = 0;    // cho (khoi dong, /home)
    private static final int S_FOOD = 1;    // dua food sang tay phu
    private static final int S_AXE = 2;     // cam netherite axe
    private static final int S_TURTLE = 3;  // doi mu rua
    private static final int S_SNEAK = 4;   // bat sneak
    private static final int S_USE = 5;     // giu chuot phai
    private static final int S_ATTACK = 6;  // giu them chuot trai (dang chat ruong)

    private int stage = 0;
    private int sneakWaitTicks = 0;
    private int timer = 0;
    private boolean pendingHome = false;
    private boolean skipHomeOnce = false;

    private volatile int tick = 0;
    private volatile boolean restartMode = false;
    private volatile boolean barSeen = false;
    private volatile int lastBarTick = 0;
    private int restartTicks = 0;

    // Xu ly khi chet
    private boolean deathMode = false;
    private boolean wasDead = false;
    private boolean homeSentAfterDeath = false;
    private int deathTicks = 0;
    private int postHomeTicks = 0;

    private Object lastWorld = null;
    private Vec3d idleAnchor = null;
    private int idleTicks = 0;
    private int noChestTicks = 0;
    private boolean breakingChest = false;
    private boolean holdingAxe = false;
    private boolean lastAxe = true;
    private boolean lastOffhand = true;
    private boolean noFoodWarned = false;
    private int foodCooldown = 0;
    private boolean noAxeWarned = false;
    private int axeCooldown = 0;
    private int strayTicks = 0;
    private int turtleCooldown = 0;
    private int watchdogStreak = 0;

    // Dong bo camera Freecam voi nhan vat trong luc game xu ly tick
    private Freecam syncedFreecam = null;
    private double savedX, savedY, savedZ;
    private float savedYaw, savedPitch;

    private String lastRegex = null;
    private Pattern lastPattern = null;

    public SellAxeModule() {
        super(SellDonutSMPAddon.CATEGORY, "SellAxe", "Tu dong chat ruong: nhin len, giu chuot phai roi giu chuot trai.");
    }

    /** AutoSell dung ham nay de tranh mo /sell giua luc dang mua do an. */
    public boolean isRestarting() {
        return restartMode;
    }

    /** AutoSell dung ham nay de tranh mo /sell giua luc dang mua do an. */
    public boolean isBuyingFood() {
        return foodBuyer.isBusy();
    }

    /** AutoPay goi truoc khi bat lai SellAxe de khong /home thua (dang dung dung cho roi). */
    public void skipHomeNextStart() {
        skipHomeOnce = true;
    }

    @Override
    public void onActivate() {
        ProfitTracker.onSellActivated();
        lastWorld = mc.world;
        restartMode = false;
        deathMode = false;
        wasDead = false;

        boolean justJoined = mc.player == null || mc.player.age < 40;
        boolean goHome = !skipHomeOnce;
        skipHomeOnce = false;
        start(justJoined ? reconnectDelay.get() * 20 : 0, goHome);
    }

    @Override
    public void onDeactivate() {
        foodBuyer.reset();
        restoreFreecam();
        releaseKeys();
        stage = 0;
        pendingHome = false;
        restartMode = false;
        deathMode = false;
        KeyGuard.arm(); // nha phim lan nua sau khi dong giao dien (game co the khoi phuc sneak toggle luc do)
    }

    private void start(int delayTicks, boolean goHome) {
        releaseKeys();
        stage = 0;
        timer = delayTicks;
        pendingHome = goHome && homeOnStart.get();
        idleAnchor = null;
        idleTicks = 0;
        noChestTicks = 0;
        breakingChest = false;
        lastAxe = true;
        lastOffhand = true;
    }

    private void releaseKeys() {
        setKey(mc.options.sneakKey, false);
        setKey(mc.options.useKey, false);
        setKey(mc.options.attackKey, false);
    }

    // Dat trang thai phim cho CHINH XAC ke ca khi Controls dang o che do "Toggle" (bam 1 lan bat, bam them 1 lan tat).
    // O che do toggle, setPressed(true) se DAO trang thai chu khong phai "giu", va setPressed(false) bi bo qua,
    // nen phai kiem tra trang thai hien tai truoc khi dat.
    private static void setKey(KeyBinding key, boolean want) {
        if (key.isPressed() == want) return;
        key.setPressed(want);
        if (key.isPressed() != want) key.setPressed(true); // che do toggle muon tat: bam them 1 lan de dao
    }

    private void sendHomeCommand() {
        String name = homeName.get().trim();
        ChatUtils.sendPlayerMsg(name.isEmpty() ? "/home" : "/home " + name);
    }

    private Pattern barPattern() {
        String r = restartBarRegex.get();
        if (!r.equals(lastRegex)) {
            try {
                lastPattern = Pattern.compile(r);
            } catch (Exception e) {
                warning("Regex dong chu hotbar khong hop le.");
                lastPattern = Pattern.compile("a^");
            }
            lastRegex = r;
        }
        return lastPattern;
    }

    private void enterRestart() {
        if (restartMode || deathMode) return;
        releaseKeys();
        stage = 0;
        timer = 0;
        pendingHome = false;
        idleAnchor = null;
        idleTicks = 0;
        noChestTicks = 0;
        breakingChest = false;
        restartTicks = 0;
        barSeen = false;
        lastBarTick = tick;
        restartMode = true;
        info("Phat hien restart region, tam dung SellAxe.");
    }

    private void enterDeath() {
        foodBuyer.reset();
        releaseKeys();
        stage = 0;
        timer = 0;
        pendingHome = false;
        idleAnchor = null;
        idleTicks = 0;
        noChestTicks = 0;
        breakingChest = false;
        restartMode = false;
        deathMode = true;
        deathTicks = 0;
        postHomeTicks = 0;
        homeSentAfterDeath = false;
        info("Nhan vat da chet, tam dung SellAxe.");
    }

    // ---------- Su kien ----------

    // Vao lai server: tat (nha phim), cho roi /home va chay lai
    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        foodBuyer.reset();
        restartMode = false;
        deathMode = false;
        wasDead = false;
        lastWorld = mc.world;
        start(reconnectDelay.get() * 20, true);
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        foodBuyer.reset();
        releaseKeys();
        stage = 0;
        pendingHome = false;
        restartMode = false;
        deathMode = false;
        lastWorld = null;
    }

    // Dong canh bao restart region trong chat
    @EventHandler
    private void onMessage(ReceiveMessageEvent event) {
        String msg = event.getMessage().getString().toLowerCase();
        foodBuyer.onChat(msg);
        if (msg.contains("server are updating") || msg.contains("server is updating")) {
            enterRestart();
        }
    }

    // Dong chu tren thanh hotbar (action bar)
    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!restartMode) return;

        Text text = null;
        if (event.packet instanceof OverlayMessageS2CPacket p) text = p.text();
        else if (event.packet instanceof GameMessageS2CPacket p && p.overlay()) text = p.content();
        if (text == null) return;

        String s = text.getString();
        if (debug.get()) mc.execute(() -> info("[hotbar] %s", s));

        if (barPattern().matcher(s).find()) {
            barSeen = true;
            lastBarTick = tick;
        }
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        tick++;
        if (mc.player == null || mc.world == null) return;

        ProfitTracker.tick();

        // CAM sneak khi tay phu KHONG co food (ap dung o moi buoc, ke ca luc cho khoi dong va khi dang mo giao dien)
        if (sneak.get() && !offhandHasFood()) setKey(mc.options.sneakKey, false);

        foodBuyer.tick();
        keepGameActive();

        // ----- Chet: /home sau 5 giay roi tat/bat lai SellAxe -----
        boolean dead = mc.player.isDead() || mc.currentScreen instanceof DeathScreen;
        if (deathHandling.get()) {
            if (dead && !wasDead) enterDeath();
            wasDead = dead;

            if (deathMode) {
                handleDeath(dead);
                return;
            }
        } else {
            wasDead = dead;
            if (deathMode) {
                deathMode = false;
                start(0, false);
            }
        }

        // Doi world ma khong co su kien join (bi chuyen region) -> tat roi chay lai
        if (mc.world != lastWorld) {
            boolean first = lastWorld == null;
            lastWorld = mc.world;
            idleAnchor = null;
            idleTicks = 0;
            if (!first && !restartMode) start(reconnectDelay.get() * 20, true);
        }

        // Dang cho restart region: doi dong chu tren hotbar bien mat
        if (restartMode) {
            restartTicks++;
            boolean barGone = barSeen && (tick - lastBarTick) >= barGoneSeconds.get() * 20;
            boolean noBar = !barSeen && restartTicks >= restartFallback.get() * 20;
            boolean tooLong = restartTicks >= restartMaxWait.get() * 20;
            if (barGone || noBar || tooLong) {
                restartMode = false;
                info("Restart xong, SellAxe se chay lai.");
                start(reconnectDelay.get() * 20, true);
            }
            return;
        }

        // Dang cho (khoi dong, /home)
        if (stage == S_WAIT) {
            releaseKeys(); // luc cho khoi dong khong phim nao duoc giu
            if (timer > 0) {
                timer--;
                return;
            }
            if (pendingHome) {
                pendingHome = false;
                sendHomeCommand();
                info("Tu /home truoc khi chay.");
                timer = homeWait.get() * 20;
                return;
            }
            stage = S_FOOD;
            timer = 0;
            return;
        }

        mc.player.setPitch(-90f);
        closeStrayChest();

        // Dang mo giao dien (tui do, ruong...): nha het phim (ke ca sneak) de ban di chuyen do thoai mai,
        // dong giao dien la tiep tuc
        if (mc.currentScreen != null) {
            releaseKeys();
            return;
        }

        advance();
    }

    // Chuoi khoi dong: food sang tay phu -> (cho) cam axe -> (cho) mu rua -> (cho) sneak -> chuot phai -> (cho) chuot trai.
    // Thieu food thi quay lai buoc food, thieu axe thi quay lai buoc axe, dong thoi tha het phim.
    private void advance() {
        boolean food = offhandHasFood();
        boolean axe = mc.player.getMainHandStack().isOf(Items.NETHERITE_AXE);
        holdingAxe = axe;

        if (!food && stage > S_FOOD) {
            info("Tay phu khong con food, tha het phim va quay lai buoc dua food sang tay phu.");
            stage = S_FOOD;
            timer = 0;
            sneakWaitTicks = 0;
            releaseKeys();
        } else if (food && !axe && stage > S_AXE) {
            info("Khong cam netherite axe, tha het phim va quay lai buoc cam axe.");
            stage = S_AXE;
            timer = 0;
            sneakWaitTicks = 0;
            releaseKeys();
        }

        applyKeys(food, axe);

        if (timer > 0) {
            timer--;
            return;
        }

        switch (stage) {
            case S_FOOD -> {
                if (food) {
                    stage = S_AXE;
                    timer = stepWait.get() * 20;
                } else if (autoFood.get()) {
                    tryFillOffhand();
                }
            }
            case S_AXE -> {
                if (axe) {
                    stage = S_TURTLE;
                    timer = stepWait.get() * 20;
                } else if (autoAxe.get()) {
                    tryEquipAxe();
                }
            }
            case S_TURTLE -> {
                boolean equipped = turtleShell.get() && tryEquipTurtle();
                stage = S_SNEAK;
                timer = equipped ? stepWait.get() * 20 : 0;
            }
            case S_SNEAK -> {
                // sneak da duoc bat trong applyKeys; cho den khi nhan vat that su sneak (toi da 2 giay) roi giu chuot phai
                if (!sneak.get() || mc.player.isSneaking() || ++sneakWaitTicks > 40) {
                    sneakWaitTicks = 0;
                    stage = S_USE;
                    timer = leftDelay.get() * 20;
                }
            }
            case S_USE -> stage = S_ATTACK;
            case S_ATTACK -> {
                checkIdle();
                checkChest();
            }
            default -> {}
        }
    }

    // Tay phu phai la food (thuc an) thi moi duoc sneak va chat ruong
    private boolean offhandHasFood() {
        return mc.player.getOffHandStack().contains(DataComponentTypes.FOOD);
    }

    // Giu phim theo buoc hien tai (moi tick, ke ca khi bi nha giua chung):
    // - sneak: tu buoc sneak, va chi khi tay phu co food
    // - chuot phai: tu buoc chuot phai, chi khi co food (va dang sneak neu bat giu-sneak, de khong mo ruong)
    // - chuot trai: tu buoc chuot trai, chi khi co food VA dang cam netherite axe
    private void applyKeys(boolean food, boolean axe) {
        boolean sneakingOk = !sneak.get() || mc.player.isSneaking();

        if (sneak.get()) setKey(mc.options.sneakKey, food && stage >= S_SNEAK);
        setKey(mc.options.useKey, food && stage >= S_USE && sneakingOk);
        setKey(mc.options.attackKey, food && axe && stage >= S_ATTACK);
    }

    // Dau dang trong va co turtle shell trong tui do -> doi len dau (shift-click tu dong mac vao o mu). Tra ve true neu da doi.
    private boolean tryEquipTurtle() {
        if (mc.interactionManager == null) return false;

        var handler = mc.player.playerScreenHandler;
        if (!handler.getSlot(5).getStack().isEmpty()) return false; // o 5 = o mu, dau da co mu

        for (int slot = 9; slot <= 44; slot++) {
            if (!handler.getSlot(slot).getStack().isOf(Items.TURTLE_HELMET)) continue;
            mc.interactionManager.clickSlot(handler.syncId, slot, 0, SlotActionType.QUICK_MOVE, mc.player);
            info("Doi turtle shell len dau.");
            return true;
        }
        return false;
    }

    // Khong cam netherite axe -> quet hotbar + tui do, dua axe ra tay chinh. Tra ve true neu da cam axe.
    private boolean tryEquipAxe() {
        if (axeCooldown > 0) {
            axeCooldown--;
            return false;
        }
        if (mc.currentScreen != null || mc.interactionManager == null) return false;

        var handler = mc.player.playerScreenHandler;

        // 1) Axe dang nam o hotbar (o man hinh 36-44): chon o do
        for (int slot = 36; slot <= 44; slot++) {
            if (!handler.getSlot(slot).getStack().isOf(Items.NETHERITE_AXE)) continue;
            InvUtils.swap(slot - 36, false);
            axeCooldown = 10;
            noAxeWarned = false;
            info("Dua netherite axe ra tay chinh (hotbar o " + (slot - 35) + ").");
            return mc.player.getMainHandStack().isOf(Items.NETHERITE_AXE);
        }

        // 2) Axe nam trong tui do (o 9-35): doi cho voi 1 o hotbar (uu tien o trong) roi chon o do
        for (int slot = 9; slot <= 35; slot++) {
            if (!handler.getSlot(slot).getStack().isOf(Items.NETHERITE_AXE)) continue;

            int hotbar = 0;
            for (int h = 0; h < 9; h++) {
                if (handler.getSlot(36 + h).getStack().isEmpty()) {
                    hotbar = h;
                    break;
                }
            }
            mc.interactionManager.clickSlot(handler.syncId, slot, hotbar, SlotActionType.SWAP, mc.player);
            InvUtils.swap(hotbar, false);
            axeCooldown = 10;
            noAxeWarned = false;
            info("Lay netherite axe tu tui do ra tay chinh (hotbar o " + (hotbar + 1) + ").");
            return mc.player.getMainHandStack().isOf(Items.NETHERITE_AXE);
        }

        axeCooldown = 40;
        if (!noAxeWarned) {
            noAxeWarned = true;
            warning("Khong co netherite axe trong hotbar va tui do.");
        }
        return false;
    }

    // Tay phu trong -> quet tui do tim thuc an, dua sang tay phu (hoan doi vi tri). Tra ve true neu da dua duoc.
    private boolean tryFillOffhand() {
        if (foodCooldown > 0) {
            foodCooldown--;
            return false;
        }
        if (mc.currentScreen != null || mc.interactionManager == null) return false;

        var handler = mc.player.playerScreenHandler;
        for (int i = 9; i <= 44; i++) { // 9-35 tui do, 36-44 hotbar
            ItemStack stack = handler.getSlot(i).getStack();
            if (stack.isEmpty() || !stack.contains(DataComponentTypes.FOOD) || BAD_FOOD.contains(stack.getItem())) continue;

            mc.interactionManager.clickSlot(handler.syncId, i, 40, SlotActionType.SWAP, mc.player);
            foodCooldown = 20;
            noFoodWarned = false;
            info("Tay phu trong, dua " + stack.getName().getString().replace("%", "") + " sang tay phu.");
            return true;
        }

        foodCooldown = foodBuyer.isBusy() ? 5 : 40;
        if (!noFoodWarned) {
            noFoodWarned = true;
            warning("Tay phu trong va khong con thuc an trong tui do.");
        }
        foodBuyer.request();
        return false;
    }

    // Chong game tu tam dung khi cua so mat focus (VPS), vi menu tam dung se chan viec chat block
    private void keepGameActive() {
        if (!antiPause.get()) return;
        if (mc.options.pauseOnLostFocus) mc.options.pauseOnLostFocus = false;
        if (mc.currentScreen instanceof GameMenuScreen) mc.setScreen(null);
    }

    // Neu bat ngo mo giao dien ruong thi dong lai (tru luc AutoSell dang dung /sell)
    private void closeStrayChest() {
        if (!autoCloseGui.get() || !(mc.currentScreen instanceof GenericContainerScreen)) {
            strayTicks = 0;
            return;
        }

        AutoSellModule sell = Modules.get().get(AutoSellModule.class);
        AutoOrderModule order = Modules.get().get(AutoOrderModule.class);
        if ((sell != null && sell.isBusy()) || foodBuyer.isBusy() || (order != null && order.isBusy())) {
            strayTicks = 0;
            return;
        }

        // Cho vai giay de ban chuyen do bang tay, qua thoi gian thi dong lai de SellAxe tiep tuc
        if (++strayTicks >= autoCloseDelay.get() * 20) {
            strayTicks = 0;
            mc.player.closeHandledScreen();
        }
    }

    // Sau khi chet: du thoi gian + da hoi sinh -> /home; sau do cho roi chay lai
    private void handleDeath(boolean dead) {
        deathTicks++;
        if (dead) return; // chua hoi sinh (doi AutoRespawn)

        if (!homeSentAfterDeath) {
            if (deathTicks >= deathHomeDelay.get() * 20) {
                sendHomeCommand();
                homeSentAfterDeath = true;
                postHomeTicks = 0;
                info("Da /home sau khi chet, SellAxe se bat lai sau " + deathRestartDelay.get() + " giay.");
            }
            return;
        }

        if (++postHomeTicks >= deathRestartDelay.get() * 20) {
            deathMode = false;
            start(0, false); // da /home roi nen khong /home lan nua
        }
    }

    // Freecam cua Meteor lam game ngam/chat theo camera chu khong theo nhan vat.
    // Dau moi tick: tam dua camera Freecam ve mat + huong nhin cua nhan vat de game
    // tinh tam ngam dung; cuoi tick: tra camera ve cho cu cho ban tiep tuc xem.
    @EventHandler(priority = EventPriority.LOWEST)
    private void onTickSync(TickEvent.Pre event) {
        restoreFreecam();

        if (!workInFreecam.get() || mc.player == null || mc.world == null) return;
        if (stage < S_USE || restartMode || deathMode) return;

        Freecam fc = Modules.get().get(Freecam.class);
        if (fc == null || !fc.isActive()) return;

        savedX = fc.pos.x;
        savedY = fc.pos.y;
        savedZ = fc.pos.z;
        savedYaw = fc.yaw;
        savedPitch = fc.pitch;

        Vec3d eye = mc.player.getEyePos();
        fc.pos.set(eye.x, eye.y, eye.z);
        fc.yaw = mc.player.getYaw();
        fc.pitch = mc.player.getPitch();
        syncedFreecam = fc;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onTickRestore(TickEvent.Post event) {
        restoreFreecam();
    }

    private void restoreFreecam() {
        if (syncedFreecam == null) return;
        syncedFreecam.pos.set(savedX, savedY, savedZ);
        syncedFreecam.yaw = savedYaw;
        syncedFreecam.pitch = savedPitch;
        syncedFreecam = null;
    }

    // Dung yen qua lau (bi ket cuoi duong nuoc) -> /home
    private void checkIdle() {
        if (mc.currentScreen != null || foodBuyer.isBusy()) {
            idleTicks = 0;
            return;
        }
        if (!autoHome.get()) {
            idleAnchor = null;
            idleTicks = 0;
            return;
        }

        Vec3d pos = new Vec3d(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        if (idleAnchor == null || pos.squaredDistanceTo(idleAnchor) > 1.0) {
            idleAnchor = pos;
            idleTicks = 0;
            return;
        }

        if (++idleTicks >= idleSeconds.get() * 20) {
            sendHome("Dung yen qua lau, tu /home.");
        }
    }

    // Kiem tra co dang chat ruong khong (dang dap block va tia ngam cua nhan vat tro vao ruong)
    private boolean isBreakingChest() {
        if (mc.interactionManager == null || mc.world == null) return false;
        if (!mc.interactionManager.isBreakingBlock()) return false;
        HitResult target = mc.player.raycast(4.5, 1.0F, false);
        if (!(target instanceof BlockHitResult hit)) return false;
        if (hit.getType() != HitResult.Type.BLOCK) return false;

        var block = mc.world.getBlockState(hit.getBlockPos()).getBlock();
        return anyBlock.get() || block instanceof ChestBlock;
    }

    // Qua lau khong chat ruong: sau so giay cua watchdog thi tat roi bat lai, lau hon nua thi /home
    private void checkChest() {
        if (mc.currentScreen != null || foodBuyer.isBusy() || !holdingAxe) { // khong phai luc dang chat ruong
            noChestTicks = 0;
            breakingChest = false;
            return;
        }

        breakingChest = isBreakingChest();
        if (breakingChest) {
            noChestTicks = 0;
            watchdogStreak = 0;
            return;
        }
        noChestTicks++;

        if (watchdog.get() && noChestTicks >= watchdogSeconds.get() * 20) {
            // Hai lan dau tat/bat lai co /home, tu lan thu 3 tro di chi tat/bat lai (tranh /home lien tuc khi het ruong)
            boolean goHome = watchdogStreak < 2;
            watchdogStreak++;
            info("Khong chat duoc ruong trong " + watchdogSeconds.get() + " giay, tat roi bat lai SellAxe.");
            start(watchdogRestartDelay.get() * 20, goHome);
            return;
        }

        if (noChestHome.get() && noChestTicks >= noChestSeconds.get() * 20) {
            sendHome("Khong chat duoc ruong trong " + noChestSeconds.get() + " giay, tu /home.");
        }
    }

    private void sendHome(String reason) {
        sendHomeCommand();
        info("%s", reason);
        idleAnchor = null;
        idleTicks = 0;
        noChestTicks = 0;
    }

    // Hien trang thai ngay trong danh sach module cua Meteor
    @Override
    public String getInfoString() {
        if (foodBuyer.isBusy()) return "Dang mua steak";
        if (deathMode) return "Vua chet";
        if (restartMode) return "Restart region";
        if (mc.currentScreen != null) return "Dang mo giao dien";
        if (stage < S_ATTACK) {
            return switch (stage) {
                case S_FOOD -> "Dua food sang tay phu";
                case S_AXE -> "Cam netherite axe";
                case S_TURTLE -> "Doi mu rua";
                case S_SNEAK -> "Bat sneak";
                case S_USE -> "Giu chuot phai";
                default -> "Dang khoi dong";
            };
        }
        if (!holdingAxe) return "Thieu netherite axe";
        return breakingChest ? "Dang chat ruong" : "Khong chat";
    }
}
