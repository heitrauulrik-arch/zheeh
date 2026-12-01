package dev.obsidian.client.module;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Merkt sich Spieler, die der Server nicht mehr schickt (Anti-ESP, zu weit weg),
 * Orte, an denen Geraeusche von Spielern kamen, und wer gerade welchen Block abbaut.
 * Wird jeden Tick aktualisiert, ESP und Activity Inspector lesen daraus.
 */
public final class PlayerMemory {
    private PlayerMemory() {}

    /** Letzte bekannte Position eines Spielers. */
    public static final class Ghost {
        public final UUID id;
        public String name;
        public Vec3 pos;
        public float width, height;
        public long lastSeen;
        public boolean visible;

        Ghost(UUID id) {
            this.id = id;
        }
    }

    public enum PingKind {
        STEP("Schritte"), PLAYER("Spieler"), BREAK("Abbau"), PLACE("Gebaut"), USE("Benutzt");

        public final String label;

        PingKind(String label) {
            this.label = label;
        }
    }

    /** Ort eines Geraeuschs / einer Aktion. */
    public static final class Ping {
        public final PingKind kind;
        public Vec3 pos;
        public long time;
        public int count = 1;

        Ping(PingKind kind, Vec3 pos, long time) {
            this.kind = kind;
            this.pos = pos;
            this.time = time;
        }
    }

    /** Ein Spieler baut gerade einen Block ab (aus den Riss-Paketen des Servers). */
    public record Mining(long pos, int progress, long time) {
        public BlockPos blockPos() {
            return BlockPos.of(pos);
        }
    }

    private static final long GHOST_MAX_MS = 10 * 60_000L;
    private static final long PING_MAX_MS = 60_000L;
    private static final long MINING_MAX_MS = 2_000L;
    private static final int PING_MAX = 96;

    private static final Map<UUID, Ghost> GHOSTS = new HashMap<>();
    private static final List<Ping> PINGS = new ArrayList<>();
    private static final Map<Integer, Mining> MINING = new HashMap<>();

    public static void reset() {
        GHOSTS.clear();
        PINGS.clear();
        MINING.clear();
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) return;
        long now = System.currentTimeMillis();
        for (Ghost gh : GHOSTS.values()) gh.visible = false;
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p == mc.player || p.isSpectator()) continue;
            Ghost gh = GHOSTS.computeIfAbsent(p.getUUID(), Ghost::new);
            gh.name = p.getName().getString();
            gh.pos = p.position();
            gh.width = p.getBbWidth();
            gh.height = p.getBbHeight();
            gh.lastSeen = now;
            gh.visible = true;
        }
        GHOSTS.values().removeIf(gh -> !gh.visible && now - gh.lastSeen > GHOST_MAX_MS);
        PINGS.removeIf(pg -> now - pg.time > PING_MAX_MS);
        MINING.values().removeIf(m -> now - m.time() > MINING_MAX_MS);
    }

    /** Spieler, die gerade NICHT sichtbar sind, aber vor hoechstens maxMs noch da waren. */
    public static List<Ghost> ghosts(long maxMs) {
        long now = System.currentTimeMillis();
        List<Ghost> out = new ArrayList<>();
        for (Ghost gh : GHOSTS.values()) {
            if (!gh.visible && gh.pos != null && now - gh.lastSeen <= maxMs) out.add(gh);
        }
        return out;
    }

    public static List<Ping> pings() {
        return PINGS;
    }

    // ---------------- Wer ist gerade online (Tabliste)? ----------------

    private static List<String> onlineCache = List.of();
    private static long onlineCacheMs = 0;

    /**
     * Namen aller Spieler in der Tabliste (ohne dich selbst), alphabetisch. Fuer die Schnellauswahl
     * der Ignorier-Listen. Wird hoechstens alle 0,5 s neu gelesen.
     */
    public static List<String> onlineNames() {
        long now = System.currentTimeMillis();
        if (now - onlineCacheMs < 500) return onlineCache;
        onlineCacheMs = now;
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener conn = mc.getConnection();
        if (conn == null) {
            onlineCache = List.of();
            return onlineCache;
        }
        String self = mc.player != null ? mc.player.getName().getString() : null;
        List<String> out = new ArrayList<>();
        try {
            for (PlayerInfo info : conn.getOnlinePlayers()) {
                String n = profileName(info.getProfile());
                if (n == null || !n.matches("[A-Za-z0-9_.*]{2,17}")) continue; // Platzhalter der Tabliste weglassen
                if (n.equalsIgnoreCase(self) || out.contains(n)) continue;
                out.add(n);
            }
        } catch (RuntimeException e) {
            // Tabliste gerade nicht lesbar – leer lassen
        }
        out.sort(String.CASE_INSENSITIVE_ORDER);
        onlineCache = out;
        return out;
    }

    private static Method profileNameMethod;

    /** Name aus dem GameProfile – je nach authlib-Version heisst die Methode name() oder getName(). */
    private static String profileName(Object profile) {
        if (profile == null) return null;
        try {
            if (profileNameMethod == null) {
                try {
                    profileNameMethod = profile.getClass().getMethod("name");
                } catch (NoSuchMethodException e) {
                    profileNameMethod = profile.getClass().getMethod("getName");
                }
            }
            Object r = profileNameMethod.invoke(profile);
            return r instanceof String s ? s : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Was baut die Entity mit dieser ID gerade ab? (null = nichts in den letzten 1,5 s) */
    public static Mining mining(int entityId) {
        Mining m = MINING.get(entityId);
        if (m == null || System.currentTimeMillis() - m.time() > 1_500L) return null;
        return m;
    }

    /** Aus dem Paket-Mixin: Entity "id" hat Risse in einen Block gemacht (0..9) bzw. aufgehoert (sonst). */
    public static void onBlockDestruction(int entityId, BlockPos pos, int progress) {
        if (progress < 0 || progress > 9) {
            MINING.remove(entityId);
            return;
        }
        MINING.put(entityId, new Mining(pos.asLong(), progress, System.currentTimeMillis()));
    }

    /** Aus den Paket-Mixins: an (x, y, z) ist etwas passiert, das auf einen Spieler hindeutet. */
    public static void ping(PingKind kind, double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        Vec3 pos = new Vec3(x, y, z);
        // Eigene Geraeusche ignorieren
        if (mc.player.position().distanceToSqr(pos) < 2.5 * 2.5) return;
        // Sichtbare Spieler sind ohnehin markiert
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p != mc.player && p.position().distanceToSqr(pos) < 2.5 * 2.5) return;
        }
        long now = System.currentTimeMillis();
        for (Ping pg : PINGS) {
            if (pg.kind == kind && pg.pos.distanceToSqr(pos) < 3 * 3) {
                pg.pos = pos;
                pg.time = now;
                pg.count++;
                return;
            }
        }
        PINGS.add(new Ping(kind, pos, now));
        if (PINGS.size() > PING_MAX) {
            Iterator<Ping> it = PINGS.iterator();
            it.next();
            it.remove();
        }
    }

    /** Ordnet einen Sound-Namen (z. B. "minecraft:block.stone.step") einer Art zu, oder null. */
    public static PingKind kindForSound(String name, boolean playerSource, boolean blockSource) {
        if (name == null) return null;
        if (playerSource) {
            return name.contains(".step") ? PingKind.STEP : PingKind.PLAYER;
        }
        if (blockSource) {
            if (name.contains(".place")) return PingKind.PLACE;
            if (name.contains(".break")) return PingKind.BREAK;
            if (name.contains(".open") || name.contains(".close")) return PingKind.USE;
        }
        return null;
    }
}
