package com.hai.selldonutsmp.util;

import com.hai.selldonutsmp.modules.BanSyncModule;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.MinecraftClient;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Cac tab Minecraft chay tren CUNG may (cung tai khoan he dieu hanh) noi chuyen voi nhau qua mot thu muc chung:
 *   ~/.selldonutsmp-sync/events.log   : moi dong "thoi-gian|id-tab|LENH|tham-so" (ENABLE, DISABLE, BAN, PING)
 *   ~/.selldonutsmp-sync/peer-*.txt   : moi tab ghi nhip tim moi 2 giay de dem so tab dang ket noi
 * Luong nen chay tu luc mod duoc nap (ke ca khi module BanSync dang tat) de nhan lenh ENABLE tu tab khac.
 */
public final class BanSyncService {
    private static final Path DIR = Paths.get(System.getProperty("user.home"), ".selldonutsmp-sync");
    private static final Path LOG = DIR.resolve("events.log");
    private static final String ID = UUID.randomUUID().toString().substring(0, 8);
    private static final Path PEER = DIR.resolve("peer-" + ID + ".txt");
    private static final long START = System.currentTimeMillis();
    private static final Set<String> SEEN = new LinkedHashSet<>();

    private static Thread thread;
    private static volatile boolean remoteApplying = false;
    private static long lastHeartbeat = 0;

    private BanSyncService() {}

    /** Khoi dong luong nen (goi mot lan luc nap mod). */
    public static synchronized void start() {
        if (thread != null) return;
        thread = new Thread(BanSyncService::loop, "SellDonutSMP-sync");
        thread.setDaemon(true);
        thread.start();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                Files.deleteIfExists(PEER);
            } catch (IOException ignored) {
            }
        }));
    }

    public static String id() {
        return ID;
    }

    /** true khi dang ap dung lenh tu tab khac (de khong phat lai lenh do). */
    public static boolean isRemoteApplying() {
        return remoteApplying;
    }

    /** Gui lenh cho tat ca tab khac. */
    public static void publish(String cmd, String args) {
        try {
            Files.createDirectories(DIR);
            String line = System.currentTimeMillis() + "|" + ID + "|" + cmd + "|" + args.replace("\n", " ").replace("\r", " ") + "\n";
            Files.writeString(LOG, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            compact();
        } catch (IOException ignored) {
        }
    }

    /** So tab dang ket noi (tinh ca tab nay): nhung tab co nhip tim trong 6 giay gan day. */
    public static int peerCount() {
        int n = 0;
        long now = System.currentTimeMillis();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(DIR, "peer-*.txt")) {
            for (Path p : stream) {
                if (now - Files.getLastModifiedTime(p).toMillis() <= 6000) n++;
            }
        } catch (IOException ignored) {
        }
        return n;
    }

    // ---------- Luong nen ----------

    private static void loop() {
        while (true) {
            try {
                heartbeat();
                poll();
                Thread.sleep(200);
            } catch (InterruptedException e) {
                return;
            } catch (Throwable ignored) {
            }
        }
    }

    private static void heartbeat() throws IOException {
        long now = System.currentTimeMillis();
        if (now - lastHeartbeat < 2000) return;
        lastHeartbeat = now;
        Files.createDirectories(DIR);
        Files.writeString(PEER, now + "|" + account());
    }

    private static String account() {
        try {
            return MinecraftClient.getInstance().getSession().getUsername();
        } catch (Throwable t) {
            return "?";
        }
    }

    // Doc cac lenh moi tu tab khac (bo qua lenh cu truoc luc tab nay khoi dong va lenh do chinh tab nay gui)
    private static void poll() throws IOException {
        if (!Files.exists(LOG)) return;

        List<String> lines = Files.readAllLines(LOG);
        for (String line : lines) {
            String[] p = line.split("\\|", 4);
            if (p.length < 3) continue;

            long ts;
            try {
                ts = Long.parseLong(p[0]);
            } catch (NumberFormatException e) {
                continue;
            }
            String origin = p[1];
            if (origin.equals(ID) || ts < START) continue;

            String key = p[0] + "|" + origin + "|" + p[2];
            if (!SEEN.add(key)) continue;
            if (SEEN.size() > 500) {
                Iterator<String> it = SEEN.iterator();
                it.next();
                it.remove();
            }

            String cmd = p[2];
            String args = p.length > 3 ? p[3] : "";
            MinecraftClient.getInstance().execute(() -> dispatch(origin, cmd, args));
        }
    }

    // Chay tren luong chinh cua game
    private static void dispatch(String origin, String cmd, String args) {
        BanSyncModule module = Modules.get().get(BanSyncModule.class);
        if (module == null) return;

        switch (cmd) {
            case "ENABLE" -> {
                if (!module.isActive() && module.syncToggleEnabled()) applyToggle(module);
            }
            case "DISABLE" -> {
                if (module.isActive() && module.syncToggleEnabled()) applyToggle(module);
            }
            case "PING" -> module.notice("Nhan tin hieu kiem tra tu tab " + origin + ".");
            case "BAN" -> {
                if (module.isActive()) module.onRemoteBan(args);
            }
            default -> {}
        }
    }

    private static void applyToggle(BanSyncModule module) {
        remoteApplying = true;
        try {
            module.toggle();
        } finally {
            remoteApplying = false;
        }
    }

    // Giu file log nho gon: qua 64 KB thi chi giu 50 dong cuoi
    private static void compact() {
        try {
            if (Files.size(LOG) <= 64 * 1024) return;
            List<String> lines = Files.readAllLines(LOG);
            int from = Math.max(0, lines.size() - 50);
            Files.write(LOG, lines.subList(from, lines.size()));
        } catch (IOException ignored) {
        }
    }
}
