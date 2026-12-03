package com.hai.selldonutsmp.modules;

import com.hai.selldonutsmp.SellDonutSMPAddon;
import com.hai.selldonutsmp.util.BanSyncService;
import com.hai.selldonutsmp.util.ChatFilter;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.AutoReconnect;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.network.packet.s2c.common.DisconnectS2CPacket;
import net.minecraft.network.packet.s2c.login.LoginDisconnectS2CPacket;
import net.minecraft.text.Text;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * BanSync: noi cac tab Minecraft chay tren cung may. Bat module o mot tab thi bat luon o cac tab khac.
 * Chi khi mot tab bi server ngat vi: bi BAN, ALT LIMIT hoac BLACKLISTED thi:
 *   - tat ca tab con lai tu dong ngat ket noi,
 *   - tat tu vao lai (AutoReconnect cua Meteor, AutoReconnect cua Wurst) o tat ca tab.
 * Cac kieu bi kick / mat ket noi khac KHONG bi anh huong: tab van tu vao lai nhu binh thuong.
 */
public class BanSyncModule extends Module {
    // Cac cum tu co san (khong sua duoc), lay tu thong bao ban cua DonutSMP: "You are permanently banned...", "Ban ID: #...",
    // "You may be able to appeal this ban on...", cong them Alt limit va blacklisted
    private static final String BUILTIN_WORDS = "banned, ban id, appeal this ban, alt limit, blacklist";

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<String> serverName = sgGeneral.add(new StringSetting.Builder()
        .name("ten-server-theo-doi")
        .description("Chi tinh khi dang choi server co chu nay trong dia chi (mac dinh donutsmp). Thong bao co chu nay cung duoc nhan. De trong = moi server.")
        .defaultValue("donutsmp")
        .build()
    );

    private final Setting<String> extraWords = sgGeneral.add(new StringSetting.Builder()
        .name("tu-khoa-them")
        .description("Them cac tu khac (cach nhau dau phay) coi la ban / alt limit / blacklisted. Cac tu co san: banned, ban id, appeal this ban, alt limit, blacklist.")
        .defaultValue("")
        .build()
    );

    private final Setting<Boolean> syncToggle = sgGeneral.add(new BoolSetting.Builder()
        .name("dong-bo-bat-tat")
        .description("Bat/tat BanSync o mot tab thi bat/tat luon o cac tab khac dang chay.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> stopReconnect = sgGeneral.add(new BoolSetting.Builder()
        .name("tat-tu-vao-lai-khi-co-ban")
        .description("Khi co tab bi ban/alt limit/blacklisted: tat AutoReconnect (Meteor va Wurst) o TAT CA tab, ke ca tab bi ban.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> quitGame = sgGeneral.add(new BoolSetting.Builder()
        .name("thoat-han-game-khi-co-ban")
        .description("Ngoai ngat ket noi con thoat luon Minecraft cua cac tab con lai.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> showNotices = sgGeneral.add(new BoolSetting.Builder()
        .name("thong-bao-chat")
        .description("In thong bao ngan vao chat khi gui/nhan tin hieu (bao ban, kiem tra ket noi).")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> pingNow = sgGeneral.add(new BoolSetting.Builder()
        .name("kiem-tra-ket-noi")
        .description("Bat len de gui tin hieu thu cho cac tab khac (moi tab se in 1 dong vao chat). Tu tat sau khi gui.")
        .defaultValue(false)
        .build()
    );

    private String lastAddress = "";
    private long lastBanSent = 0;
    private Screen checkedScreen = null;

    public BanSyncModule() {
        super(SellDonutSMPAddon.CATEGORY, "BanSync", "Noi cac tab Minecraft tren cung may: mot tab bi ban / alt limit / blacklisted thi cac tab con lai ngat ket noi va khong vao lai.");
        runInMainMenu = true; // van theo doi ca khi dang o man hinh chinh / dang bi ngat ket noi
    }

    @Override
    public void onActivate() {
        BanSyncService.start();
    }

    // Nguoi dung bat/tat module (GUI, phim tat...): bao cho cac tab khac. Meteor tu goi onActivate/onDeactivate khi vao/roi server nen KHONG dung chung.
    @Override
    public void toggle() {
        boolean turningOn = !isActive();
        super.toggle();
        if (!BanSyncService.isRemoteApplying() && syncToggle.get()) {
            BanSyncService.publish(turningOn ? "ENABLE" : "DISABLE", "");
        }
    }

    @Override
    public String getInfoString() {
        return BanSyncService.peerCount() + " tab";
    }

    public boolean syncToggleEnabled() {
        return syncToggle.get();
    }

    public void notice(String msg) {
        if (showNotices.get() && mc.player != null) info("%s", msg);
    }

    // Nho dia chi server dang choi de biet ban o server nao
    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        ServerInfo entry = mc.getCurrentServerEntry();
        lastAddress = entry == null ? "" : entry.address.toLowerCase();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (pingNow.get()) {
            pingNow.set(false);
            BanSyncService.publish("PING", "");
            if (mc.player != null) info("Da gui tin hieu kiem tra, dang ket noi %s tab (tinh ca tab nay).", String.valueOf(BanSyncService.peerCount()));
        }

        // Cach du phong: doc thang chu tren man hinh "Failed to connect / Disconnected" (phong khi khong bat duoc goi tin)
        Screen screen = mc.currentScreen;
        if (screen instanceof DisconnectedScreen && screen != checkedScreen) {
            checkedScreen = screen;
            handleDisconnectText(screenText(screen));
        } else if (!(screen instanceof DisconnectedScreen)) {
            checkedScreen = null;
        }
    }

    // Ly do bi server ngat ket noi (dang choi hoac luc dang nhap lai) - bat tu goi tin
    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        Text reason = null;
        if (event.packet instanceof DisconnectS2CPacket p) reason = p.reason();
        else if (event.packet instanceof LoginDisconnectS2CPacket p) reason = p.reason();
        if (reason == null) return;

        handleDisconnectText(reason.getString());
    }

    // Bi ban / alt limit / blacklisted thi bao cho cac tab khac; cac ly do khac bo qua (van tu vao lai binh thuong)
    private void handleDisconnectText(String text) {
        String low = text.toLowerCase();
        String words = BUILTIN_WORDS + (extraWords.get().isBlank() ? "" : "," + extraWords.get());
        if (!ChatFilter.containsAny(low, words)) return;

        String filter = serverName.get().trim().toLowerCase();
        if (!filter.isEmpty() && !lastAddress.isEmpty() && !lastAddress.contains(filter) && !low.contains(filter)) return;

        long now = System.currentTimeMillis();
        if (now - lastBanSent < 10_000) return;
        lastBanSent = now;

        String account;
        try {
            account = mc.getSession().getUsername();
        } catch (Throwable t) {
            account = "?";
        }
        String shortReason = text.replace("|", " ").replace("\n", " ").trim();
        if (shortReason.length() > 80) shortReason = shortReason.substring(0, 80);

        BanSyncService.publish("BAN", account + "|" + shortReason);

        // Tab bi ban cung khong tu vao lai
        if (stopReconnect.get()) mc.execute(this::disableAutoReconnect);
    }

    /** Tab khac bi ban: ngat ket noi tab nay va tat tu vao lai. */
    public void onRemoteBan(String args) {
        String who = args.split("\\|", 2)[0];
        notice("Tab " + who + " bi ban, ngat ket noi tab nay.");

        if (stopReconnect.get()) disableAutoReconnect();

        if (mc.getNetworkHandler() != null) {
            mc.getNetworkHandler().getConnection().disconnect(Text.literal("[SellDonutSMP] Tab " + who + " bi ban, ngat ket noi."));
        }
        if (quitGame.get()) mc.scheduleStop();
    }

    // Tat tu vao lai cua Meteor va cua Wurst (neu co)
    private void disableAutoReconnect() {
        AutoReconnect reconnect = Modules.get().get(AutoReconnect.class);
        if (reconnect != null && reconnect.isActive()) reconnect.toggle();

        try {
            Class<?> wurst = Class.forName("net.wurstclient.WurstClient");
            Object client = wurst.getField("INSTANCE").get(null);
            Object hax = client.getClass().getMethod("getHax").invoke(client);
            Object hack = hax.getClass().getField("autoReconnectHack").get(hax);
            if (Boolean.TRUE.equals(hack.getClass().getMethod("isEnabled").invoke(hack))) {
                hack.getClass().getMethod("setEnabled", boolean.class).invoke(hack, false);
            }
        } catch (Throwable ignored) {
            // khong co Wurst hoac ten khac: bo qua
        }
    }

    // Gom chu hien tren man hinh ngat ket noi bang cach doc cac truong Text / String / record (khong phu thuoc ten bien da bi doi ten)
    private static String screenText(Screen screen) {
        StringBuilder sb = new StringBuilder();
        for (Class<?> c = screen.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    Object v = f.get(screen);
                    if (v instanceof Text t) sb.append(t.getString()).append(' ');
                    else if (v instanceof String s) sb.append(s).append(' ');
                    else if (v != null && v.getClass().isRecord()) sb.append(v).append(' ');
                } catch (Throwable ignored) {
                }
            }
        }
        return sb.toString();
    }
}
