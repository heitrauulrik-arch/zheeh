package dev.obsidian.client.module;

import dev.obsidian.client.render.Draw;
import dev.obsidian.client.render.Projector;
import dev.obsidian.client.render.Ui;
import dev.obsidian.client.render.Theme;
import dev.obsidian.client.setting.ActionSetting;
import dev.obsidian.client.setting.BoolSetting;
import dev.obsidian.client.setting.InfoSetting;
import dev.obsidian.client.setting.IntSetting;
import dev.obsidian.client.setting.Section;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Entity-Finder: findet Basen ueber Entities statt ueber Bloecke.
 *
 * Anti-Xray und "Fake-Basen" faelschen Bloecke (und oft auch Licht). Entities schickt der Server
 * dagegen ganz normal und aus viel groesserer Entfernung (meist 48–128 Bloecke). Dinge wie
 * Item-Frames, Ruestungsstaender, Minecarts, gezaehmte oder angeleinte Tiere und volle Tiergehege
 * entstehen (fast) nur durch Spieler – eine Kulisse aus Fake-Bloecken hat keine davon.
 *
 * Jede auffaellige Entity gibt Punkte fuer ihren Chunk. Ab der Mindest-Punktzahl ist es ein Fund.
 */
public class EntityFinder {

    /** Was eine Entity ueber Spieler verraet. */
    enum Kind {
        FRAME("Item-Frame", "Item-Frames", 3),
        ARMOR_STAND("Rüstungsständer", "Rüstungsständer", 3),
        PAINTING("Bild", "Bilder", 3),
        LEASH_KNOT("Leinenknoten", "Leinenknoten", 3),
        MINECART("Minecart", "Minecarts", 3),
        BOAT("Boot", "Boote", 2),
        CRYSTAL("Endkristall", "Endkristalle", 3),
        TAMED("gezähmtes Tier", "gezähmte Tiere", 3),
        LEASHED("angeleintes Tier", "angeleinte Tiere", 3),
        SADDLED("gesatteltes Tier", "gesattelte Tiere", 3),
        NAMED("benanntes Tier", "benannte Tiere", 2),
        ANIMAL("Tier", "Tiere", 0),
        VILLAGER("Dorfbewohner", "Dorfbewohner", 0),
        GOLEM("Eisengolem", "Eisengolems", 0),
        ITEM("Item am Boden", "Items am Boden", 1),
        XP("XP-Kugel", "XP-Kugeln", 1);

        final String one, many;
        final int points;

        Kind(String one, String many, int points) {
            this.one = one;
            this.many = many;
            this.points = points;
        }

        String label(int n) {
            return n + " " + (n == 1 ? one : many);
        }
    }

    /** Ab so vielen Tieren einer Art in einem Chunk ist es ein Gehege/eine Farm (natuerlich: 2–4). */
    static final int FARM_ANIMALS = 10;
    /** Ab so vielen Dorfbewohnern in einem Chunk: Handelshalle/Zucht (Doerfer verteilen sich weiter). */
    static final int TRADING_HALL = 5;
    /** Ab so vielen Eisengolems: Eisenfarm. */
    static final int IRON_FARM = 3;
    /** Hoechstpunkte fuer lose Items/XP je Chunk (koennen auch von Mobs stammen). */
    static final int LOOSE_CAP = 2;

    private static final Pattern STACK_NAME = Pattern.compile("^[x×]?\\s*\\d+\\s*[x×]?\\b.*|.*\\b[x×]\\s*\\d+$|^\\d+$");

    // ---------------- Einstellungen ----------------

    private final IntSetting minScore = new IntSetting("Mindest-Punkte für einen Fund", 3, 1, 12, 1, "Punkt", "Punkte");
    private final BoolSetting useDecor = new BoolSetting("Item-Frames, Stände, Bilder", true);
    private final BoolSetting useVehicles = new BoolSetting("Minecarts & Boote", true);
    private final BoolSetting useTamed = new BoolSetting("Gezähmt, Leine, Sattel, Name", true);
    private final BoolSetting useFarms = new BoolSetting("Volle Tiergehege & Farmen", true);
    private final BoolSetting useVillagers = new BoolSetting("Handelshallen & Eisenfarmen", true);
    private final BoolSetting useLoose = new BoolSetting("Items & XP am Boden", true);

    private final BoolSetting boxes = new BoolSetting("Entities einrahmen", true);
    private final BoolSetting labels = new BoolSetting("Schild über dem Fund", true);
    private final BoolSetting list = new BoolSetting("Liste am Rand", true);
    private final BoolSetting tracers = new BoolSetting("Linie zum nächsten Fund", false);

    private final BoolSetting on = new BoolSetting("Basen über Entities suchen", true);

    private final IntSetting ignoreSpawn = new IntSetting("Spawn ignorieren bis", 0, 0, 10000, 250, "Block", "Blöcke");
    private final IntSetting ignoreNear = new IntSetting("Funde direkt bei dir ignorieren", 0, 0, 64, 8, "Block", "Blöcke");

    // ---------------- Zustand ----------------

    /** Ein gefundener Chunk (bleibt gespeichert, auch wenn die Entities wieder weg sind). */
    public static final class Find {
        final long key;
        int score;
        Map<Kind, Integer> counts = new EnumMap<>(Kind.class);
        String reasons = "";
        double x, y, z;
        List<AABB> boxes = new ArrayList<>();
        long firstSeen, lastSeen;
        boolean announced;

        Find(long key) {
            this.key = key;
        }

        public int blockX() { return (int) Math.floor(x); }

        public int blockY() { return (int) Math.floor(y); }

        public int blockZ() { return (int) Math.floor(z); }

        public int score() { return score; }

        public String reasons() { return reasons; }
    }

    private final Map<Long, Find> finds = new LinkedHashMap<>();
    private ClientLevel lastLevel;
    private int scanTimer = 0;
    private long ticks = 0;
    private final Consumer<Find> onFind;
    private final List<Section> sections = new ArrayList<>();

    /** onFind: wird einmal je neuem Fund aufgerufen (der Activity Inspector meldet und stoppt RTP). */
    public EntityFinder(Consumer<Find> onFind) {
        this.onFind = onFind;
        sections.add(new Section("Entity-Finder", on, minScore, useDecor, useVehicles, useTamed, useFarms, useVillagers,
                useLoose)
                .withNote("Findet Basen über Entities statt über Blöcke – klappt auch, wenn das Anti-Cheat Blöcke und "
                        + "Licht fälscht (Entities kommen meist schon aus 48–128 Blöcken). Punkte je Chunk: Item-Frame, "
                        + "Rüstungsständer, Bild, Minecart, gezähmtes/angeleintes/gesatteltes Tier = 3, Boot/Name = 2, "
                        + "Item/XP am Boden = 1 (höchstens 2). Ab " + FARM_ANIMALS + " Tieren einer Art, "
                        + TRADING_HALL + " Dorfbewohnern oder " + IRON_FARM + " Eisengolems in einem Chunk = 3."));
        sections.add(new Section("Entity-Funde", boxes, labels, list, tracers, ignoreSpawn, ignoreNear,
                new InfoSetting("Funde", () -> String.valueOf(count()), 0),
                new ActionSetting("Funde löschen", "Löschen", finds::clear))
                .withNote("Meldung, Chat, RTP-Stopp und Crown laufen wie bei einem Licht-Fund. "
                        + "Spawn ignorieren: Funde näher als so viele Blöcke an 0, 0 zählen nicht (0 = aus). "
                        + "Direkt bei dir: z. B. deine eigene Base nicht melden."));
    }

    public List<Section> sections() {
        return sections;
    }

    public boolean active() {
        return on.get();
    }

    /** Anzahl der Funde ab der Mindest-Punktzahl. */
    public int count() {
        int n = 0;
        for (Find f : finds.values()) if (f.score >= minScore.get()) n++;
        return n;
    }

    public void reset() {
        finds.clear();
    }

    // ---------------- Einordnen (ohne Minecraft-Abhaengigkeiten, testbar) ----------------

    /**
     * Ordnet eine Entity ein. typePath = Registry-Name ohne Namespace (z. B. "item_frame").
     * Gibt null zurueck, wenn sie nichts ueber Spieler verraet.
     */
    static Kind classify(String typePath, boolean animal, boolean owned, boolean leashed, boolean saddled,
                         String customName, boolean inEnd) {
        if (typePath == null) return null;
        switch (typePath) {
            case "item_frame", "glow_item_frame":
                return inEnd ? null : Kind.FRAME; // Endstaedte haben Item-Frames (Elytra)
            case "armor_stand":
                return Kind.ARMOR_STAND;
            case "painting":
                return Kind.PAINTING;
            case "leash_knot":
                return Kind.LEASH_KNOT;
            case "minecart", "furnace_minecart", "hopper_minecart", "tnt_minecart", "spawner_minecart",
                 "command_block_minecart":
                return Kind.MINECART;
            case "chest_minecart":
                return null; // steht in jeder Mine
            case "end_crystal":
                return inEnd ? null : Kind.CRYSTAL;
            case "villager":
                return Kind.VILLAGER;
            case "iron_golem":
                return Kind.GOLEM;
            case "item":
                return Kind.ITEM;
            case "experience_orb":
                return Kind.XP;
            default:
                break;
        }
        if (typePath.endsWith("_boat") || typePath.endsWith("_raft")) return Kind.BOAT;
        if (owned) return Kind.TAMED;
        if (leashed) return Kind.LEASHED;
        if (saddled) return Kind.SADDLED;
        if (customName != null && !customName.isBlank() && !looksLikeStack(customName)) return Kind.NAMED;
        if (animal) return Kind.ANIMAL;
        return null;
    }

    /** Namen von Mob-Stacker-Plugins ("x5", "12x Kuh") zaehlen nicht als Namensschild. */
    static boolean looksLikeStack(String name) {
        String n = name.replaceAll("§.", "").trim();
        return STACK_NAME.matcher(n).matches();
    }

    /** Punkte eines Chunks aus den gezaehlten Entities (Tiere je Art getrennt). */
    static int score(Map<Kind, Integer> counts, Map<String, Integer> animalsByType, boolean[] enabled) {
        // enabled: 0 Deko, 1 Fahrzeuge, 2 gezaehmt usw., 3 Farmen, 4 Doerfler, 5 lose
        int s = 0, loose = 0;
        for (Map.Entry<Kind, Integer> e : counts.entrySet()) {
            Kind k = e.getKey();
            int n = e.getValue();
            switch (k) {
                case FRAME, ARMOR_STAND, PAINTING, LEASH_KNOT, CRYSTAL -> { if (enabled[0]) s += k.points * n; }
                case MINECART, BOAT -> { if (enabled[1]) s += k.points * n; }
                case TAMED, LEASHED, SADDLED, NAMED -> { if (enabled[2]) s += k.points * n; }
                case VILLAGER -> { if (enabled[4] && n >= TRADING_HALL) s += 3; }
                case GOLEM -> { if (enabled[4] && n >= IRON_FARM) s += 3; }
                case ITEM, XP -> { if (enabled[5]) loose += k.points * n; }
                default -> {}
            }
        }
        if (enabled[3] && animalsByType != null) {
            for (int n : animalsByType.values()) if (n >= FARM_ANIMALS) s += 3;
        }
        return s + Math.min(LOOSE_CAP, loose);
    }

    /** Kurze Begruendung, z. B. "3 Item-Frames, 1 Rüstungsständer, Tiergehege (12 Kühe)". */
    static String reasons(Map<Kind, Integer> counts, Map<String, Integer> animalsByType, boolean[] enabled) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<Kind, Integer> e : counts.entrySet()) {
            Kind k = e.getKey();
            int n = e.getValue();
            boolean on = switch (k) {
                case FRAME, ARMOR_STAND, PAINTING, LEASH_KNOT, CRYSTAL -> enabled[0];
                case MINECART, BOAT -> enabled[1];
                case TAMED, LEASHED, SADDLED, NAMED -> enabled[2];
                case VILLAGER -> enabled[4] && n >= TRADING_HALL;
                case GOLEM -> enabled[4] && n >= IRON_FARM;
                case ITEM, XP -> enabled[5];
                default -> false;
            };
            if (on) parts.add(k.label(n));
        }
        if (enabled[3] && animalsByType != null) {
            for (Map.Entry<String, Integer> e : animalsByType.entrySet()) {
                if (e.getValue() >= FARM_ANIMALS) parts.add("Gehege (" + e.getValue() + "× " + e.getKey() + ")");
            }
        }
        return String.join(", ", parts);
    }

    private boolean[] enabledGroups() {
        return new boolean[] { useDecor.get(), useVehicles.get(), useTamed.get(), useFarms.get(), useVillagers.get(),
                useLoose.get() };
    }

    // ---------------- Suchen ----------------

    public void tick(Minecraft mc) {
        ticks++;
        if (mc.level != lastLevel) {
            lastLevel = mc.level;
            finds.clear();
        }
        if (mc.level == null || mc.player == null || !on.get()) return;
        if (--scanTimer > 0) return;
        scanTimer = 10; // zweimal pro Sekunde reicht
        scan(mc, mc.level);
    }

    private static final class Bucket {
        final Map<Kind, Integer> counts = new EnumMap<>(Kind.class);
        final Map<String, Integer> animals = new HashMap<>();
        final List<AABB> boxes = new ArrayList<>();
        double sx, sy, sz;
        int n;
    }

    private void scan(Minecraft mc, ClientLevel level) {
        boolean inEnd = String.valueOf(level.dimension()).contains("the_end");
        Map<Long, Bucket> buckets = new HashMap<>();
        Iterable<Entity> all = level.entitiesForRendering();
        if (all == null) return;
        for (Entity e : all) {
            if (e == mc.player || e instanceof Player) continue;
            Kind k;
            String path;
            try {
                path = EntityType.getKey(e.getType()).getPath();
                boolean animal = e.getType().getCategory() == MobCategory.CREATURE;
                boolean owned = e instanceof OwnableEntity o && o.getOwnerReference() != null;
                boolean leashed = e instanceof Leashable l && l.isLeashed();
                boolean saddled = false;
                if (e instanceof LivingEntity le) {
                    ItemStack st = le.getItemBySlot(EquipmentSlot.SADDLE);
                    saddled = st != null && !st.isEmpty();
                }
                Component cn = e.getCustomName();
                k = classify(path, animal, owned, leashed, saddled, cn == null ? null : cn.getString(), inEnd);
            } catch (RuntimeException ex) {
                continue;
            }
            if (k == null) continue;
            long key = ChunkPos.asLong(e.getBlockX() >> 4, e.getBlockZ() >> 4);
            Bucket b = buckets.computeIfAbsent(key, x -> new Bucket());
            if (k == Kind.ANIMAL) {
                b.animals.merge(niceName(e, path), 1, Integer::sum);
            } else {
                b.counts.merge(k, 1, Integer::sum);
            }
            b.boxes.add(e.getBoundingBox());
            b.sx += e.getX();
            b.sy += e.getY();
            b.sz += e.getZ();
            b.n++;
        }

        boolean[] en = enabledGroups();
        int min = minScore.get();
        for (Map.Entry<Long, Bucket> en2 : buckets.entrySet()) {
            Bucket b = en2.getValue();
            int s = score(b.counts, b.animals, en);
            if (s <= 0) continue;
            long key = en2.getKey();
            double cx = b.sx / b.n, cy = b.sy / b.n, cz = b.sz / b.n;
            if (ignored(mc, cx, cz)) continue;
            Find f = finds.get(key);
            if (f == null && s < min) continue;
            if (f == null) {
                f = new Find(key);
                f.firstSeen = ticks;
                finds.put(key, f);
            }
            // Aktuellen Stand uebernehmen, wenn er mindestens so stark ist (Entities koennen weggehen)
            if (s >= f.score || ticks - f.lastSeen > 200) {
                f.score = s;
                f.counts = new EnumMap<>(b.counts);
                f.reasons = reasons(b.counts, b.animals, en);
                f.x = cx;
                f.y = cy;
                f.z = cz;
            }
            f.boxes = b.boxes;
            f.lastSeen = ticks;
            if (!f.announced && f.score >= min) {
                f.announced = true;
                announce(f);
            }
        }
        // Rahmen nur fuer Entities, die gerade wirklich da sind
        for (Find f : finds.values()) if (f.lastSeen != ticks) f.boxes = List.of();
    }

    private static String niceName(Entity e, String path) {
        try {
            String s = e.getType().getDescription().getString();
            if (s != null && !s.isBlank()) return s;
        } catch (RuntimeException ignored) {
        }
        return path;
    }

    private boolean ignored(Minecraft mc, double x, double z) {
        int sp = ignoreSpawn.get();
        if (sp > 0 && x * x + z * z < (double) sp * sp) return true;
        int near = ignoreNear.get();
        if (near > 0 && mc.player != null) {
            double dx = x - mc.player.getX(), dz = z - mc.player.getZ();
            return dx * dx + dz * dz < (double) near * near;
        }
        return false;
    }

    private void announce(Find f) {
        if (onFind != null) onFind.accept(f);
    }

    // ---------------- Zeichnen ----------------

    private static final int FIND_RGB = 0xFFD24D;

    private Find nearest(Minecraft mc) {
        Find best = null;
        double bd = Double.MAX_VALUE;
        for (Find f : finds.values()) {
            if (f.score < minScore.get()) continue;
            double d = mc.player.distanceToSqr(f.x, f.y, f.z);
            if (d < bd) {
                bd = d;
                best = f;
            }
        }
        return best;
    }

    public void renderWorld(Minecraft mc, GuiGraphics g, DeltaTracker delta) {
        if (!on.get() || mc.level == null || mc.player == null || finds.isEmpty()) return;
        Projector proj = Projector.create(mc, delta.getGameTimeDeltaPartialTick(true));
        if (proj == null) return;
        int line = Theme.withAlpha(Theme.WARN, 0.9f), side = Theme.withAlpha(Theme.WARN, 0.18f);
        proj.begin(g);
        for (Find f : finds.values()) {
            if (f.score < minScore.get()) continue;
            if (boxes.get()) {
                for (AABB b : f.boxes) proj.shape(g, b.inflate(0.05), Projector.Shape.BOTH, line, side, 1);
            }
            // Chunk-Rahmen am Boden des Fundes
            double x0 = ChunkPos.getX(f.key) * 16.0, z0 = ChunkPos.getZ(f.key) * 16.0, y0 = Math.floor(f.y);
            proj.shape(g, new AABB(x0, y0, z0, x0 + 16, y0 + 0.05, z0 + 16), Projector.Shape.LINES,
                    Theme.withAlpha(Theme.WARN, 0.55f), 0, 1);
        }
        if (tracers.get()) {
            Find n = nearest(mc);
            if (n != null) {
                var from = proj.inFront(1.0);
                proj.line(g, from.x, from.y, from.z, n.x, n.y + 0.5, n.z, line, 1);
            }
        }
        proj.end(g);

        if (!labels.get()) return;
        for (Find f : finds.values()) {
            if (f.score < minScore.get()) continue;
            float[] sp = proj.toGui(f.x, f.y + 2.2, f.z);
            if (!proj.onScreen(sp, 30)) continue;
            int dist = (int) Math.sqrt(mc.player.distanceToSqr(f.x, f.y, f.z));
            String t = "Base? · " + f.score + " P · " + dist + " m";
            String r = f.reasons.length() > 60 ? f.reasons.substring(0, 58) + " …" : f.reasons;
            int w = Math.max(Ui.width(t), Ui.width(r)) + 10;
            Draw.card(g, (int) sp[0] - w / 2, (int) sp[1] - 12, w, 24, 4f,
                    Theme.withAlpha(Theme.CARD_DARK, 0.85f), Theme.withAlpha(Theme.WARN, 0.8f));
            Ui.draw(g, t, (int) sp[0] - w / 2 + 5, (int) sp[1] - 9, Theme.WARN, false);
            Ui.draw(g, r, (int) sp[0] - w / 2 + 5, (int) sp[1] + 1, Theme.MUTED, false);
        }
    }

    public void renderOverlay(Minecraft mc, GuiGraphics g, DeltaTracker delta) {
        if (!on.get() || !list.get() || mc.player == null || finds.isEmpty()) return;
        List<Find> shown = new ArrayList<>();
        for (Find f : finds.values()) if (f.score >= minScore.get()) shown.add(f);
        if (shown.isEmpty()) return;
        shown.sort((a, b) -> Double.compare(mc.player.distanceToSqr(a.x, a.y, a.z), mc.player.distanceToSqr(b.x, b.y, b.z)));
        int rows = Math.min(5, shown.size());
        int w = 170, x = g.guiWidth() - w - 6, y = 60;
        Draw.card(g, x, y, w, 16 + rows * 11, 6f, Theme.withAlpha(Theme.CARD_DARK, 0.88f), Theme.withAlpha(Theme.WARN, 0.6f));
        Ui.draw(g, "Entity-Funde · " + shown.size() + (shown.size() == 1 ? " Fund" : " Funde"), x + 6, y + 4,
                Theme.WARN, false);
        for (int i = 0; i < rows; i++) {
            Find f = shown.get(i);
            int dist = (int) Math.sqrt(mc.player.distanceToSqr(f.x, f.y, f.z));
            String s = (int) Math.floor(f.x) + " " + (int) Math.floor(f.y) + " " + (int) Math.floor(f.z) + " · " + dist + " m";
            Ui.draw(g, s, x + 6, y + 15 + i * 11, Theme.TEXT, false);
            String p = f.score + " P";
            Ui.draw(g, p, x + w - 6 - Ui.width(p), y + 15 + i * 11, Theme.MUTED, false);
        }
    }
}
