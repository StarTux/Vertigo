package io.github.feydk.vertigo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import static net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText;
import static org.bukkit.block.sign.Side.FRONT;

public final class GameMap {
    private static final int CHUNK_RADIUS = 3;
    private static final int SCAN_WIDTH = CHUNK_RADIUS * 2 + 1;
    private static final int MAX_PENDING_CHUNKS = 8;
    private static final double RING_CHANCE = 0.5;
    private static final int RING_PLACEMENT_ATTEMPTS = 10;

    private List<Location> spawnLocations = new ArrayList<>();
    private List<String> credits = new ArrayList<>();
    private List<ItemStack> blocks = new ArrayList<>();
    private List<Location> jumpSpots = new ArrayList<>();
    private List<Block> skulls = new ArrayList<>();
    private Location jumpThreshold;
    private int waterCount;
    private int blockCount;
    private int time;
    private boolean lockTime;

    private final World world;
    private final ArrayDeque<CompletableFuture<Chunk>> chunks = new ArrayDeque<>();
    private final int centerX;
    private final int centerZ;
    private int requestedChunks;
    private VertigoGame game;
    private boolean spawnLocationsRandomized;
    private int spawnLocationIter = 0;

    private BlockDisplay goldenBlock;

    // Golden ring stuff.
    Location currentRingCenter = null;
    private List<Block> currentRing = List.of();

    // Stuff used for boundaries.
    private List<Location> boundaries = new ArrayList<>();
    private double minX;
    private double minZ;
    private double maxX;
    private double maxZ;
    private double maxY;

    protected GameMap(final VertigoGame game) {
        this.game = game;
        this.world = game.world;
        final Location spawn = world.getSpawnLocation();
        centerX = spawn.getBlockX() >> 4;
        centerZ = spawn.getBlockZ() >> 4;
    }

    protected void addBlock() {
        blockCount++;
    }

    protected void addSkull(Block block) {
        skulls.add(block);
    }

    protected int getWaterLeft() {
        return waterCount - blockCount;
    }

    protected int getStartingTime() {
        return time;
    }

    protected boolean getLockTime() {
        return lockTime;
    }

    static boolean isLandingWater(final Block block) {
        return block.getType() == Material.WATER && block.getBlockData() instanceof Levelled level && level.getLevel() == 0;
    }

    private boolean hasLandingSpace(final Block target) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                final Block water = target.getRelative(dx, 0, dz);
                if (isLandingWater(water) && water.getRelative(0, 1, 0).isEmpty()
                    && water.getRelative(0, 2, 0).isEmpty()) return true;
            }
        }
        return false;
    }

    boolean spawnGoldenBlock() {
        final List<Block> candidates = new ArrayList<>();
        for (final Block skull : skulls) {
            final Block target = skull.getRelative(BlockFace.DOWN);
            if (isBlock(target) && hasLandingSpace(target)) candidates.add(target);
        }
        if (candidates.isEmpty()) return false;
        final Block target = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        final Location center = target.getLocation().add(0.5, 0.5, 0.5);
        goldenBlock = world.spawn(center, BlockDisplay.class, display -> {
                display.setPersistent(false);
                display.setBlock(Material.GOLD_BLOCK.createBlockData());
                display.setGlowing(true);
                display.setGlowColorOverride(Color.YELLOW);
                display.setBrightness(new Display.Brightness(15, 15));
                final float scale = 1.025f;
                final float offset = -scale * 0.5f;
                display.setTransformationMatrix(new Matrix4f().translation(offset, offset, offset).scale(scale));
            });
        return true;
    }

    void sparkleGoldenBlock() {
        if (goldenBlock == null) return;
        world.spawnParticle(Particle.WAX_ON, goldenBlock.getLocation().add(0, 1.1, 0), 4, 0.35, 0.15, 0.35, 0.02);
    }

    int claimGoldenBlock(final Block landing) {
        if (goldenBlock == null) return 0;
        final Location center = goldenBlock.getLocation();
        final int bonus = JumpScore.goldenBlockBonus(landing.getX() - center.getBlockX(),
                                                     landing.getY() - center.getBlockY(),
                                                     landing.getZ() - center.getBlockZ());
        if (bonus > 0) removeGoldenBlock();
        return bonus;
    }

    void removeGoldenBlock() {
        if (goldenBlock == null) return;
        goldenBlock.remove();
        goldenBlock = null;
    }

    protected void removeRing() {
        for (final Block block : currentRing) {
            if (block.getType() == Material.GOLD_BLOCK) block.setType(Material.AIR, false);
        }
        currentRing = List.of();
        currentRingCenter = null;
    }

    boolean spawnRing() {
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        if (currentRingCenter != null || random.nextDouble() >= RING_CHANCE) return false;
        final int top = jumpThreshold.getBlockY() - 10;
        final int bottom = (int) maxY + 5;
        if (top <= bottom) return false;
        for (int i = 0; i < RING_PLACEMENT_ATTEMPTS; i += 1) {
            final int x = random.nextInt((int) minX, (int) maxX);
            final int y = random.nextInt(bottom, top);
            final int z = random.nextInt((int) minZ, (int) maxZ);
            if (tryPlaceRing(world.getBlockAt(x, y, z))) return true;
        }
        return false;
    }

    private boolean tryPlaceRing(final Block center) {
        // Leave room to fly through the opening from above and out below.
        for (int dy = -2; dy <= 2; dy += 1) {
            if (!center.getRelative(0, dy, 0).isEmpty()) return false;
        }
        final List<Block> rim = List.of(center.getRelative(BlockFace.NORTH),
                                        center.getRelative(BlockFace.EAST),
                                        center.getRelative(BlockFace.SOUTH),
                                        center.getRelative(BlockFace.WEST));
        for (final Block block : rim) {
            if (!block.isEmpty()) return false;
        }
        currentRingCenter = center.getLocation();
        currentRing = rim;
        for (final Block block : rim) {
            block.setType(Material.GOLD_BLOCK, false);
        }
        return true;
    }

    protected void reset() {
        blockCount = 0;
        removeRing();
        removeGoldenBlock();
        if (skulls.size() > 0) {
            for (Block b : skulls) {
                b.setType(Material.AIR);
                game.world.getBlockAt(b.getLocation().clone().subtract(0, 1, 0)).setType(Material.WATER);
            }
            skulls.clear();
        }
    }

    protected String getCredits() {
        if (credits.size() > 0) {
            if (credits.size() == 1) {
                return credits.get(0);
            } else {
                String c = "";
                for (int i = 0; i < credits.size(); i++) {
                    c += credits.get(i);
                    int left = credits.size() - (i + 1);
                    if (left == 1) {
                        c += " and ";
                    } else if (left > 1) {
                        c += ", ";
                    }
                }
                return c;
            }
        }
        return "";
    }

    protected ItemStack getRandomBlock() {
        Random r = new Random(System.currentTimeMillis());
        return blocks.get(r.nextInt(blocks.size()));
    }

    protected boolean isBlock(Block block) {
        return block.getRelative(BlockFace.UP).getType() == Material.PLAYER_HEAD;
    }

    protected Location getJumpSpot() {
        if (jumpSpots.size() == 1) {
            return jumpSpots.get(0);
        }
        Random r = new Random(System.currentTimeMillis());
        return jumpSpots.get(r.nextInt(jumpSpots.size()));
    }

    protected double getJumpThresholdY() {
        return jumpThreshold.getY();
    }

    protected Location dealSpawnLocation() {
        if (spawnLocations.isEmpty()) {
            if (game.plugin.debug) {
                game.log("No [SPAWN] points were set. Falling back to world spawn.");
            }
            return world.getSpawnLocation();
        }
        if (!spawnLocationsRandomized) {
            Random random = new Random(System.currentTimeMillis());
            spawnLocationsRandomized = true;
            Collections.shuffle(spawnLocations, random);
        }
        if (spawnLocationIter >= spawnLocations.size()) {
            spawnLocationIter = 0;
        }
        int i = spawnLocationIter++;
        return spawnLocations.get(i);
    }

    // Called on the server thread. Preserve scan order even if loads finish out of order.
    boolean scanNextChunk() {
        if (requestedChunks < SCAN_WIDTH * SCAN_WIDTH && chunks.size() < MAX_PENDING_CHUNKS) {
            final int x = centerX + requestedChunks / SCAN_WIDTH - CHUNK_RADIUS;
            final int z = centerZ + requestedChunks % SCAN_WIDTH - CHUNK_RADIUS;
            // Ungenerated chunks cannot contain map markers.
            chunks.addLast(world.getChunkAtAsync(x, z, false));
            requestedChunks++;
        }
        if (!chunks.getFirst().isDone()) return false;
        final Chunk chunk = chunks.removeFirst().join();
        if (chunk != null) {
            if (!chunk.isLoaded()) {
                chunks.addFirst(world.getChunkAtAsync(chunk.getX(), chunk.getZ(), false));
                return false;
            }
            findChunkSigns(chunk);
        }
        return requestedChunks == SCAN_WIDTH * SCAN_WIDTH && chunks.isEmpty();
    }

    boolean validate() {
        if (jumpSpots.size() == 0) {
            if (game.plugin.debug) {
                game.warn("No [JUMP] sign was found. At least one is required.");
            }
            return false;
        }
        if (jumpThreshold == null) {
            if (game.plugin.debug) {
                game.warn("No [THRESHOLD] sign was found.");
            }

            return false;
        }
        if (blocks.size() == 0) {
            if (game.plugin.debug) {
                game.warn("No [BLOCKS] chest found and/or chest was empty.");
            }
            return false;
        }
        if (waterCount == 0) {
            if (game.plugin.debug) {
                game.warn("No [WATER] sign was found.");
            }
            return false;
        }
        // Determine boundaries.
        if (boundaries.size() == 2) {
            Location b1 = boundaries.get(0);
            Location b2 = boundaries.get(1);
            if (b1.getX() >= b2.getX()) {
                minX = b2.getX();
                maxX = b1.getX() + 1.0;
            } else {
                minX = b1.getX();
                maxX = b2.getX() + 1.0;
            }
            maxY = Math.max(b1.getY(), b2.getY()) + 1.0;
            if (b1.getZ() >= b2.getZ()) {
                minZ = b2.getZ();
                maxZ = b1.getZ() + 1.0;
            } else {
                minZ = b1.getZ();
                maxZ = b2.getZ() + 1.0;
            }
        } else {
            if (game.plugin.debug) {
                game.warn("Not enough [BOUNDARY] signs: " + boundaries.size()
                          +  ". Must have exactly two.");
            }
            return false;
        }
        return true;
    }

    // Searches a chunk for map configuration signs.
    private void findChunkSigns(final Chunk chunk) {
        for (final BlockState state : chunk.getTileEntities(false)) {
            if (state instanceof Chest) {
                Chest chestBlock = (Chest) state;
                if (chestBlock.customName() != null && plainText().serialize(chestBlock.customName()).equalsIgnoreCase("[blocks]")) {
                    Inventory inv = chestBlock.getInventory();
                    for (ItemStack item : inv.getContents()) {
                        if (item != null) {
                            blocks.add(item);
                        }
                    }
                    inv.clear();
                    state.getBlock().setType(Material.AIR);
                }
            } else if (state instanceof Sign sign) {
                Block signBlock = state.getBlock();
                BlockData data = signBlock.getBlockData();
                Block attached = null;
                if (data instanceof Directional) {
                    Directional dir = (Directional) data;
                    attached = signBlock.getRelative(dir.getFacing().getOppositeFace());
                }
                String firstLine = plainText().serialize(sign.getSide(FRONT).line(0)).toLowerCase();
                if (firstLine.startsWith("[") && firstLine.endsWith("]")) {
                    if (firstLine.equals("[spawn]")) {
                        Location location = state.getBlock().getLocation().add(.5, .5, .5);
                        Vector lookAt = world.getSpawnLocation().toVector().subtract(location.toVector());
                        location.setDirection(lookAt);
                        spawnLocations.add(location);
                        state.getBlock().setType(Material.AIR);
                    } else if (firstLine.equals("[jump]")) {
                        Location location = state.getBlock().getLocation().add(.5, .5, .5);
                        Location spawn = world.getSpawnLocation();
                        spawn.setY(location.getY());
                        Vector lookAt = spawn.toVector().subtract(location.toVector());
                        location.setDirection(lookAt);
                        jumpSpots.add(location);
                        state.getBlock().setType(Material.AIR);
                    } else if (firstLine.equals("[threshold]")) {
                        jumpThreshold = state.getBlock().getLocation();
                        state.getBlock().setType(Material.AIR);
                    } else if (firstLine.equals("[water]")) {
                        String t = plainText().serialize(sign.getSide(FRONT).line(1));
                        if (!t.isEmpty()) {
                            try {
                                waterCount = Integer.parseInt(t);
                            } catch (NumberFormatException ignored) { }
                        }
                        state.getBlock().setType(Material.AIR);
                    } else if (firstLine.equals("[boundary]")) {
                        // Boundaries.
                        Location location = signBlock.getLocation();
                        boundaries.add(location);
                        state.getBlock().setType(Material.AIR);
                        //attachedBlock.setType(Material.AIR);
                    } else if (firstLine.equals("[credits]")) {
                        for (int i = 1; i < 4; ++i) {
                            String credit = plainText().serialize(sign.getSide(FRONT).line(i));
                            if (!credit.isEmpty()) {
                                credits.add(credit);
                            }
                        }
                        state.getBlock().setType(Material.AIR);
                        //if (attached != null)
                        //    attached.setType(Material.AIR);
                    } else if (firstLine.equals("[time]")) {
                        String t = plainText().serialize(sign.getSide(FRONT).line(1));
                        if (!t.isEmpty()) {
                            try {
                                time = Integer.parseInt(t);
                            } catch (NumberFormatException ignored) { }
                        }
                        if (time > -1) {
                            String l = plainText().serialize(sign.getSide(FRONT).line(2));
                            if (!l.isEmpty()) {
                                if (l.toLowerCase().equals("lock")) {
                                    lockTime = true;
                                }
                            }
                        }
                        state.getBlock().setType(Material.AIR);
                        //if (attached != null)
                        //    attached.setType(Material.AIR);
                    }
                }
            }
        }
    }
}
