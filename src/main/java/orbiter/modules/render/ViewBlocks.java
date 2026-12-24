package orbiter.modules.render;

import orbiter.Orbiter;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.*;

public class ViewBlocks extends Module {
    public enum RenderMode { Full, Corners, Wireframe, Sides }
    public enum BlockPreset { None, Utility, Ores, Dungeons, Caves, All }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgBlocks = settings.createGroup("Block Selection");
    private final SettingGroup sgRender = settings.createGroup("Render");
    private final SettingGroup sgPerf = settings.createGroup("Performance");

    private final Setting<Integer> radius = sgGeneral.add(new IntSetting.Builder()
        .name("radius").description("Search radius.")
        .defaultValue(15).min(1).max(50).sliderRange(1, 50).build());

    private final Setting<Integer> scanInterval = sgGeneral.add(new IntSetting.Builder()
        .name("scan-interval").description("Ticks between scan passes.")
        .defaultValue(5).min(1).max(40).sliderRange(1, 20).build());

    private final Setting<BlockPreset> preset = sgGeneral.add(new EnumSetting.Builder<BlockPreset>()
        .name("preset").description("Quick-select block types.")
        .defaultValue(BlockPreset.None)
        .onChanged(p -> applyPreset(p)).build());

    private final Setting<Boolean> barriers = sgBlocks.add(new BoolSetting.Builder()
        .name("barriers").description("Show barrier blocks.").defaultValue(true).build());
    private final Setting<SettingColor> barrierColor = sgBlocks.add(new ColorSetting.Builder()
        .name("barrier-color").defaultValue(new SettingColor(255, 0, 0, 200)).visible(barriers::get).build());

    private final Setting<Boolean> lightBlocks = sgBlocks.add(new BoolSetting.Builder()
        .name("light-blocks").description("Show light blocks.").defaultValue(true).build());
    private final Setting<SettingColor> lightColor = sgBlocks.add(new ColorSetting.Builder()
        .name("light-color").defaultValue(new SettingColor(255, 255, 0, 200)).visible(lightBlocks::get).build());

    private final Setting<Boolean> structureBlocks = sgBlocks.add(new BoolSetting.Builder()
        .name("structure-blocks").description("Show structure void/block.").defaultValue(true).build());
    private final Setting<SettingColor> structureColor = sgBlocks.add(new ColorSetting.Builder()
        .name("structure-color").defaultValue(new SettingColor(255, 100, 200, 200)).visible(structureBlocks::get).build());

    private final Setting<Boolean> spawners = sgBlocks.add(new BoolSetting.Builder()
        .name("spawners").description("Show mob spawners.").defaultValue(false).build());
    private final Setting<SettingColor> spawnerColor = sgBlocks.add(new ColorSetting.Builder()
        .name("spawner-color").defaultValue(new SettingColor(0, 255, 100, 200)).visible(spawners::get).build());

    private final Setting<Boolean> commandBlocks = sgBlocks.add(new BoolSetting.Builder()
        .name("command-blocks").description("Show command blocks.").defaultValue(false).build());
    private final Setting<SettingColor> commandBlockColor = sgBlocks.add(new ColorSetting.Builder()
        .name("command-block-color").defaultValue(new SettingColor(210, 130, 50, 200)).visible(commandBlocks::get).build());

    private final Setting<Boolean> endPortals = sgBlocks.add(new BoolSetting.Builder()
        .name("end-portals").description("Show end portal/frame.").defaultValue(false).build());
    private final Setting<SettingColor> endPortalColor = sgBlocks.add(new ColorSetting.Builder()
        .name("end-portal-color").defaultValue(new SettingColor(150, 0, 200, 200)).visible(endPortals::get).build());

    private final Setting<Boolean> ores = sgBlocks.add(new BoolSetting.Builder()
        .name("ores").description("Show valuable ores.").defaultValue(false).build());
    private final Setting<SettingColor> oreColor = sgBlocks.add(new ColorSetting.Builder()
        .name("ore-color").defaultValue(new SettingColor(0, 255, 255, 200)).visible(ores::get).build());

    private final Setting<Boolean> useCustomBlockList = sgBlocks.add(new BoolSetting.Builder()
        .name("custom-block-list").description("Use custom block list.").defaultValue(false).build());
    @SuppressWarnings("unchecked")
    private final Setting<List<Block>> customBlocks = sgBlocks.add((Setting<List<Block>>) (Setting<?>) new BlockListSetting.Builder()
        .name("custom-blocks").description("Custom blocks to highlight.")
        .visible(useCustomBlockList::get).build());
    private final Setting<SettingColor> customBlockColor = sgBlocks.add(new ColorSetting.Builder()
        .name("custom-block-color").defaultValue(new SettingColor(0, 200, 255, 200)).visible(useCustomBlockList::get).build());

    private final Setting<RenderMode> renderMode = sgRender.add(new EnumSetting.Builder<RenderMode>()
        .name("render-mode").defaultValue(RenderMode.Corners).build());
    private final Setting<Integer> fillOpacity = sgRender.add(new IntSetting.Builder()
        .name("fill-opacity").defaultValue(20).min(0).max(255).sliderRange(0, 255).build());
    private final Setting<Integer> lineOpacity = sgRender.add(new IntSetting.Builder()
        .name("line-opacity").defaultValue(200).min(0).max(255).sliderRange(0, 255).build());
    private final Setting<Double> cornerLength = sgRender.add(new DoubleSetting.Builder()
        .name("corner-length").defaultValue(0.25).min(0.05).max(0.5).sliderRange(0.05, 0.5)
        .visible(() -> renderMode.get() == RenderMode.Corners).build());

    private final Setting<Integer> blocksPerTick = sgPerf.add(new IntSetting.Builder()
        .name("blocks-per-tick").description("Max blocks inspected per scan tick.")
        .defaultValue(8192).min(512).max(65536).sliderRange(512, 16384).build());

    private final Setting<Integer> maxBlocks = sgPerf.add(new IntSetting.Builder()
        .name("max-blocks").description("Maximum tracked blocks.")
        .defaultValue(2000).min(50).max(10000).sliderRange(50, 5000).build());

    private final Setting<Integer> maxRenderedPerFrame = sgPerf.add(new IntSetting.Builder()
        .name("max-rendered-per-frame").description("Max blocks rendered per frame.")
        .defaultValue(2000).min(50).max(10000).sliderRange(50, 5000).build());

    private final Setting<Double> distanceCull = sgPerf.add(new DoubleSetting.Builder()
        .name("distance-cull").description("Fraction of render distance for culling.")
        .defaultValue(0.8).min(0.1).max(1.0).sliderRange(0.1, 1.0).build());

    private final Setting<Boolean> showStats = sgPerf.add(new BoolSetting.Builder()
        .name("show-stats").description("Show scan stats in module info.")
        .defaultValue(true).build());

    private static class FoundBlock {
        BlockPos pos;
        Color fill, line;
        double distSq;
        FoundBlock(BlockPos p, Color f, Color l, double d) {
            pos = p; fill = f; line = l; distSq = d;
        }
    }

    private record ChunkScan(int scanned, int matched, int cursor) {
        boolean complete() { return cursor < 0; }
    }

    private static final int BLOCKS_PER_SECTION = 16 * 16 * 16;
    private static final int SECTION_SHIFT = 12;
    private static final int RESCAN_INTERVAL = 20;

    private final List<FoundBlock> activeBlocks = new ArrayList<>();
    private final Map<Long, FoundBlock> posMap = new HashMap<>();
    private final Set<Long> scannedChunks = new HashSet<>();

    private int scanTickCounter = 0;
    private long globalScanTick = 0;
    private long scanChunkLong = Long.MIN_VALUE;
    private int scanChunkIndex = 0;
    private ClientLevel lastLevel = null;

    private int lastScanChunks = 0;
    private int lastScanMatched = 0;
    private long lastScanMs = 0;
    private int lastRendered = 0;

    private static final Set<Block> ORE_BLOCKS = Set.of(
        Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE,
        Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE,
        Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE,
        Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE,
        Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE,
        Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE,
        Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE,
        Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE,
        Blocks.NETHER_GOLD_ORE, Blocks.NETHER_QUARTZ_ORE,
        Blocks.ANCIENT_DEBRIS
    );

    public ViewBlocks() {
        super(Orbiter.CATEGORY, "view-blocks", "ESP for invisible blocks.");
    }

    @Override public void onActivate() { reset(); }
    @Override public void onDeactivate() { reset(); }

    private void reset() {
        activeBlocks.clear();
        posMap.clear();
        scannedChunks.clear();
        clearScanCursor();
        lastScanChunks = 0;
        lastScanMatched = 0;
        lastScanMs = 0;
        lastRendered = 0;
    }

    private void clearScanCursor() {
        scanChunkLong = Long.MIN_VALUE;
        scanChunkIndex = 0;
    }

    private void applyPreset(BlockPreset p) {
        if (!isActive()) return;
        switch (p) {
            case Utility -> { barriers.set(true); lightBlocks.set(true); structureBlocks.set(true); spawners.set(true); commandBlocks.set(true); endPortals.set(true); ores.set(false); useCustomBlockList.set(false); }
            case Ores -> { barriers.set(false); lightBlocks.set(false); structureBlocks.set(false); spawners.set(false); commandBlocks.set(false); endPortals.set(false); ores.set(true); useCustomBlockList.set(false); }
            case Dungeons -> { barriers.set(false); lightBlocks.set(false); structureBlocks.set(false); spawners.set(true); commandBlocks.set(false); endPortals.set(false); ores.set(false); useCustomBlockList.set(false); }
            case Caves -> { barriers.set(false); lightBlocks.set(false); structureBlocks.set(false); spawners.set(false); commandBlocks.set(false); endPortals.set(false); ores.set(false); useCustomBlockList.set(false); }
            case All -> { barriers.set(true); lightBlocks.set(true); structureBlocks.set(true); spawners.set(true); commandBlocks.set(true); endPortals.set(true); ores.set(true); useCustomBlockList.set(false); }
            default -> {}
        }
        reset();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null) return;

        if (mc.level != lastLevel) {
            lastLevel = mc.level;
            reset();
        }

        scanTickCounter++;
        if (scanTickCounter < scanInterval.get()) return;
        scanTickCounter = 0;

        long start = System.currentTimeMillis();
        int budget = blocksPerTick.get();
        int scanned = 0;
        int matched = 0;
        int chunkCount = 0;

        int r = radius.get();
        int chunkRadius = (r >> 4) + 1;
        ChunkPos center = ChunkPos.containing(mc.player.blockPosition());
        int playerX = mc.player.blockPosition().getX();
        int playerY = mc.player.blockPosition().getY();
        int playerZ = mc.player.blockPosition().getZ();
        int rSq = r * r;

        dropOutOfRange(playerX, playerY, playerZ, rSq);

        boolean pending = false;
        chunkLoop:
        for (int cx = -chunkRadius; cx <= chunkRadius; cx++) {
            for (int cz = -chunkRadius; cz <= chunkRadius; cz++) {
                int chunkX = center.x() + cx;
                int chunkZ = center.z() + cz;
                long chunkLong = ChunkPos.pack(chunkX, chunkZ);
                boolean resuming = scanChunkLong == chunkLong;

                if (!mc.level.hasChunk(chunkX, chunkZ)) {
                    if (resuming) clearScanCursor();
                    continue;
                }
                if (!resuming && scannedChunks.contains(chunkLong) && globalScanTick % RESCAN_INTERVAL != 0) continue;

                ChunkScan result = scanChunk(chunkX, chunkZ, resuming ? scanChunkIndex : 0,
                    budget, playerX, playerY, playerZ, rSq);
                scanned += result.scanned();
                matched += result.matched();

                if (result.complete()) {
                    if (scannedChunks.size() > 16384) scannedChunks.clear();
            scannedChunks.add(chunkLong);
                    chunkCount++;
                    continue;
                }

                scanChunkLong = chunkLong;
                scanChunkIndex = result.cursor();
                pending = true;
                break chunkLoop;
            }
        }

        if (!pending) clearScanCursor();
        globalScanTick++;
        lastScanChunks = chunkCount;
        lastScanMatched = matched;
        lastScanMs = System.currentTimeMillis() - start;
    }

    private void dropOutOfRange(int playerX, int playerY, int playerZ, int rSq) {
        Iterator<FoundBlock> it = activeBlocks.iterator();
        while (it.hasNext()) {
            FoundBlock found = it.next();
            int dx = found.pos.getX() - playerX;
            int dy = found.pos.getY() - playerY;
            int dz = found.pos.getZ() - playerZ;
            if (dx * dx + dy * dy + dz * dz <= rSq) continue;
            posMap.remove(packPos(found.pos));
            it.remove();
        }
    }

    private ChunkScan scanChunk(int chunkX, int chunkZ, int startIndex, int budget,
                                int playerX, int playerY, int playerZ, int rSq) {
        ChunkAccess chunk = mc.level.getChunk(chunkX, chunkZ);
        LevelChunkSection[] sections = chunk.getSections();
        int baseY = chunk.getMinY();
        int fOp = fillOpacity.get();
        int lOp = lineOpacity.get();
        int total = sections.length * BLOCKS_PER_SECTION;
        int scanned = 0;
        int matched = 0;

        for (int index = startIndex; index < total; index++) {
            if (scanned >= budget) return new ChunkScan(scanned, matched, index);

            int sectionIndex = index >> SECTION_SHIFT;
            LevelChunkSection section = sections[sectionIndex];
            if (section == null || section.hasOnlyAir()) continue;

            int within = index & (BLOCKS_PER_SECTION - 1);
            int lx = within >> 8;
            int ly = (within >> 4) & 15;
            int lz = within & 15;

            int wx = (chunkX << 4) + lx;
            int wy = baseY + (sectionIndex << 4) + ly;
            int wz = (chunkZ << 4) + lz;

            int dx = wx - playerX, dy = wy - playerY, dz = wz - playerZ;
            int distSq = dx * dx + dy * dy + dz * dz;
            if (distSq > rSq) continue;
            scanned++;

            Color[] colors = getBlockColors(section.getBlockState(lx, ly, lz).getBlock(), fOp, lOp);
            long packed = packCoords(wx, wy, wz);
            if (colors == null) {
                FoundBlock stale = posMap.remove(packed);
                if (stale != null) activeBlocks.remove(stale);
                continue;
            }

            FoundBlock existing = posMap.get(packed);
            if (existing != null) {
                existing.fill = colors[0];
                existing.line = colors[1];
                existing.distSq = distSq;
                continue;
            }
            if (activeBlocks.size() >= maxBlocks.get()) continue;

            FoundBlock found = new FoundBlock(new BlockPos(wx, wy, wz), colors[0], colors[1], distSq);
            activeBlocks.add(found);
            posMap.put(packed, found);
            matched++;
        }

        return new ChunkScan(scanned, matched, -1);
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (mc.player == null || mc.level == null) return;

        double maxDist = getEffectiveRenderDistance();
        double maxDistSq = maxDist * maxDist;
        int budget = maxRenderedPerFrame.get();
        lastRendered = 0;

        activeBlocks.sort((a, b) -> Double.compare(a.distSq, b.distSq));

        for (FoundBlock fb : activeBlocks) {
            if (lastRendered >= budget) break;
            if (fb.distSq > maxDistSq) continue;

            switch (renderMode.get()) {
                case Full -> event.renderer.box(fb.pos, fb.fill, fb.line, ShapeMode.Both, 0);
                case Wireframe -> event.renderer.box(fb.pos, fb.fill, fb.line, ShapeMode.Lines, 0);
                case Sides -> event.renderer.box(fb.pos, fb.fill, fb.line, ShapeMode.Sides, 0);
                case Corners -> renderCorners(event, fb);
            }
            lastRendered++;
        }
    }

    private void renderCorners(Render3DEvent event, FoundBlock fb) {
        double x1 = fb.pos.getX(), y1 = fb.pos.getY(), z1 = fb.pos.getZ();
        double x2 = x1 + 1, y2 = y1 + 1, z2 = z1 + 1;
        double cl = cornerLength.get();
        Color c = fb.line;

        event.renderer.line(x1, y1, z1, x1 + cl, y1, z1, c);
        event.renderer.line(x1, y1, z1, x1, y1 + cl, z1, c);
        event.renderer.line(x1, y1, z1, x1, y1, z1 + cl, c);

        event.renderer.line(x2, y1, z1, x2 - cl, y1, z1, c);
        event.renderer.line(x2, y1, z1, x2, y1 + cl, z1, c);
        event.renderer.line(x2, y1, z1, x2, y1, z1 + cl, c);

        event.renderer.line(x1, y1, z2, x1 + cl, y1, z2, c);
        event.renderer.line(x1, y1, z2, x1, y1 + cl, z2, c);
        event.renderer.line(x1, y1, z2, x1, y1, z2 - cl, c);

        event.renderer.line(x2, y1, z2, x2 - cl, y1, z2, c);
        event.renderer.line(x2, y1, z2, x2, y1 + cl, z2, c);
        event.renderer.line(x2, y1, z2, x2, y1, z2 - cl, c);

        event.renderer.line(x1, y2, z1, x1 + cl, y2, z1, c);
        event.renderer.line(x1, y2, z1, x1, y2 - cl, z1, c);
        event.renderer.line(x1, y2, z1, x1, y2, z1 + cl, c);

        event.renderer.line(x2, y2, z1, x2 - cl, y2, z1, c);
        event.renderer.line(x2, y2, z1, x2, y2 - cl, z1, c);
        event.renderer.line(x2, y2, z1, x2, y2, z1 + cl, c);

        event.renderer.line(x1, y2, z2, x1 + cl, y2, z2, c);
        event.renderer.line(x1, y2, z2, x1, y2 - cl, z2, c);
        event.renderer.line(x1, y2, z2, x1, y2, z2 - cl, c);

        event.renderer.line(x2, y2, z2, x2 - cl, y2, z2, c);
        event.renderer.line(x2, y2, z2, x2, y2 - cl, z2, c);
        event.renderer.line(x2, y2, z2, x2, y2, z2 - cl, c);
    }

    private double getEffectiveRenderDistance() {
        if (mc.options == null || mc.options.renderDistance() == null) return 128.0;
        return mc.options.renderDistance().get() * 16.0 * distanceCull.get();
    }

    private Color[] getBlockColors(Block block, int fOp, int lOp) {
        if (barriers.get() && block == Blocks.BARRIER) return colors(barrierColor.get(), fOp, lOp);
        if (lightBlocks.get() && block == Blocks.LIGHT) return colors(lightColor.get(), fOp, lOp);
        if (structureBlocks.get() && (block == Blocks.STRUCTURE_VOID || block == Blocks.STRUCTURE_BLOCK)) return colors(structureColor.get(), fOp, lOp);
        if (spawners.get() && block == Blocks.SPAWNER) return colors(spawnerColor.get(), fOp, lOp);
        if (commandBlocks.get() && (block == Blocks.COMMAND_BLOCK || block == Blocks.CHAIN_COMMAND_BLOCK || block == Blocks.REPEATING_COMMAND_BLOCK)) return colors(commandBlockColor.get(), fOp, lOp);
        if (endPortals.get() && (block == Blocks.END_PORTAL || block == Blocks.END_PORTAL_FRAME)) return colors(endPortalColor.get(), fOp, lOp);
        if (ores.get() && ORE_BLOCKS.contains(block)) return colors(oreColor.get(), fOp, lOp);
        if (useCustomBlockList.get() && customBlocks.get() != null && customBlocks.get().contains(block)) return colors(customBlockColor.get(), fOp, lOp);
        return null;
    }

    private Color[] colors(SettingColor c, int fOp, int lOp) {
        return new Color[]{
            new Color(c.r, c.g, c.b, fOp),
            new Color(c.r, c.g, c.b, lOp)
        };
    }

    private static long packCoords(int x, int y, int z) {
        return ((long)(x & 0x3FFFFFF) << 38) | ((long)(y & 0xFFFF) << 20) | ((long)(z & 0x3FFFFFF));
    }

    private static long packPos(BlockPos pos) {
        return packCoords(pos.getX(), pos.getY(), pos.getZ());
    }

    @Override
    public String getInfoString() {
        if (!showStats.get()) return null;
        return activeBlocks.size() + " tracked | rendered=" + lastRendered
            + " | found=" + lastScanMatched
            + " | chunks=" + lastScanChunks
            + (lastScanMs > 0 ? " | " + lastScanMs + "ms" : "");
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        reset();
        lastLevel = null;
        globalScanTick = 0;
        scanTickCounter = 0;
    }
}
