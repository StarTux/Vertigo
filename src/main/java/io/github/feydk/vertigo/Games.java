package io.github.feydk.vertigo;

import com.winthier.creative.BuildWorld;
import com.winthier.creative.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import static io.github.feydk.vertigo.VertigoPlugin.plugin;

/**
 * Manager for all games.  Creation and destruction happens here.
 */
public final class Games {
    private static final int SCAN_STEPS_PER_TICK = 4;
    private final ArrayDeque<Preparation> preparing = new ArrayDeque<>();

    private record Preparation(VertigoGame game, List<UUID> players, long deadline) { }

    @Getter private final Map<String, VertigoGame> worldGameMap = new HashMap<>();

    // One vote can create several worlds. Keep assignments even after a world is discarded.
    private final Map<UUID, UUID> assignments = new HashMap<>();
    private final Set<UUID> pending = new HashSet<>();

    // Aim for four players per group, distributing any remainder evenly.
    static <T> List<List<T>> splitGroups(final List<T> players) {
        if (players.isEmpty()) return List.of();
        final int groupCount = Math.max(1, Math.round(players.size() / 4f));
        final List<List<T>> groups = new ArrayList<>(groupCount);
        for (int i = 0; i < groupCount; i += 1) {
            groups.add(new ArrayList<>());
        }
        for (int i = 0; i < players.size(); i += 1) {
            groups.get(i % groupCount).add(players.get(i));
        }
        return groups;
    }

    protected void beginVoteGroups(final List<Player> players) {
        assignments.clear();
        pending.clear();
        for (final Player player : players) pending.add(player.getUniqueId());
    }

    boolean isPending(final UUID uuid) {
        return pending.contains(uuid);
    }

    boolean isPreparing() {
        return !preparing.isEmpty();
    }

    protected VertigoGame selectGame(final UUID uuid) {
        if (pending.contains(uuid)) return null;
        final UUID assignedWorld = assignments.get(uuid);
        VertigoGame smallest = null;
        for (final VertigoGame game : worldGameMap.values()) {
            if (!game.isPublicGame() || !game.isInProgress()) continue;
            if (assignedWorld != null) {
                if (assignedWorld.equals(game.world.getUID())) return game;
                continue;
            }
            if (!game.acceptsLateJoins()) continue;
            if (smallest == null || game.getPlayerCount() < smallest.getPlayerCount()) {
                smallest = game;
            }
        }
        return smallest;
    }

    protected void admit(final VertigoGame game, final Player player) {
        final UUID uuid = player.getUniqueId();
        if (pending.contains(uuid)) return;
        if (assignments.putIfAbsent(uuid, game.world.getUID()) == null) {
            game.joinPlayer(player);
        }
    }

    protected void enable() { }

    protected void disable() {
        while (!preparing.isEmpty()) preparing.removeFirst().game().discard();
        for (VertigoGame it : worldGameMap.values()) {
            it.discard();
        }
        worldGameMap.clear();
        assignments.clear();
        pending.clear();
    }

    public VertigoGame getFirstGame() {
        if (worldGameMap.isEmpty()) return null;
        return worldGameMap.values().iterator().next();
    }

    public List<VertigoGame> getPublicGames() {
        List<VertigoGame> result = new ArrayList<>();
        for (VertigoGame it : worldGameMap.values()) {
            if (it.isPublicGame()) result.add(it);
        }
        return result;
    }

    public boolean hasPublicGame() {
        for (VertigoGame it : worldGameMap.values()) {
            if (it.isPublicGame()) return true;
        }
        return false;
    }

    public VertigoGame in(World world) {
        return worldGameMap.get(world.getName());
    }

    public VertigoGame at(Location location) {
        return worldGameMap.get(location.getWorld().getName());
    }

    public VertigoGame of(Entity entity) {
        return worldGameMap.get(entity.getWorld().getName());
    }

    public void applyIn(World world, Consumer<VertigoGame> callback) {
        final VertigoGame game = in(world);
        if (game != null) callback.accept(game);
    }

    public void applyAt(Location location, Consumer<VertigoGame> callback) {
        final VertigoGame game = at(location);
        if (game != null) callback.accept(game);
    }

    public void applyEntity(Entity entity, Consumer<VertigoGame> callback) {
        final VertigoGame game = of(entity);
        if (game != null) callback.accept(game);
    }

    void prepareGame(final World world, final BuildWorld buildWorld, final List<UUID> players, final boolean testing) {
        pending.addAll(players);
        try {
            final VertigoGame game = new VertigoGame(plugin(), world, buildWorld);
            game.setTesting(testing);
            game.setup();
            preparing.addLast(new Preparation(game, List.copyOf(players), System.nanoTime() + TimeUnit.MINUTES.toNanos(1)));
        } catch (final RuntimeException exception) {
            pending.removeAll(players);
            Files.deleteWorld(world);
            throw exception;
        }
    }

    private void advancePreparation(final Preparation preparation) {
        final VertigoGame game = preparation.game();
        boolean keep = false;
        try {
            if (System.nanoTime() - preparation.deadline() >= 0) {
                game.warn("Timed out scanning map");
                return;
            }
            if (!game.map.scanNextChunk()) {
                preparing.addLast(preparation);
                keep = true;
                return;
            }
            if (!game.finishSetup(Bukkit.getConsoleSender())) return;
            final List<Player> players = new ArrayList<>();
            for (final UUID uuid : preparation.players()) {
                final Player player = Bukkit.getPlayer(uuid);
                if (player != null && player.getWorld().equals(plugin().getLobbyWorld())) players.add(player);
            }
            if (players.isEmpty()) return;
            pending.removeAll(preparation.players());
            game.ready(Bukkit.getConsoleSender());
            game.setPublicGame(true);
            worldGameMap.put(game.getPath(), game);
            for (final Player player : players) admit(game, player);
            game.start();
            game.buildWorld.announceMap(game.world);
            keep = true;
        } catch (final RuntimeException exception) {
            plugin().getLogger().log(Level.SEVERE, "Failed to prepare " + game.getPath(), exception);
        } finally {
            if (!keep) {
                pending.removeAll(preparation.players());
                worldGameMap.remove(game.getPath(), game);
                assignments.values().removeIf(game.world.getUID()::equals);
                game.discard();
            }
        }
    }

    public void discard(VertigoGame game) {
        game.discard();
        worldGameMap.remove(game.getPath());
    }

    /**
     * Called by plugin.
     */
    protected void tick() {
        // Share the scan budget across all groups, even when the chunks are cached.
        final long start = System.nanoTime();
        for (int i = 0; i < SCAN_STEPS_PER_TICK && !preparing.isEmpty(); i++) {
            advancePreparation(preparing.removeFirst());
            if (System.nanoTime() - start >= TimeUnit.MILLISECONDS.toNanos(2)) break;
        }
        for (VertigoGame game : List.copyOf(worldGameMap.values())) {
            if (game.state == VertigoGame.GameState.ENDED && game.stateTicks > 20L * 30L) {
                discard(game);
            } else {
                game.onTick();
            }
        }
    }

    public static Games games() {
        return plugin().games;
    }
}
