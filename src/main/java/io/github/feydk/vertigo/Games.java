package io.github.feydk.vertigo;

import com.winthier.creative.BuildWorld;
import com.winthier.creative.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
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

    protected void groupLoaded(final List<UUID> playerIds) {
        pending.removeAll(playerIds);
    }

    protected VertigoGame selectGame(final Player player) {
        final UUID uuid = player.getUniqueId();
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

    public VertigoGame startGame(final World world, final BuildWorld buildWorld, final List<Player> players, final boolean testing) {
        VertigoGame game = null;
        boolean started = false;
        try {
            game = new VertigoGame(plugin(), world, buildWorld);
            game.setTesting(testing);
            if (!game.setup(Bukkit.getConsoleSender())) return null;
            game.ready(Bukkit.getConsoleSender());
            game.setPublicGame(true);
            worldGameMap.put(game.getPath(), game);
            for (final Player player : players) {
                admit(game, player);
            }
            game.start();
            buildWorld.announceMap(world);
            started = true;
            return game;
        } finally {
            if (game == null) {
                Files.deleteWorld(world);
            } else if (!started) {
                worldGameMap.remove(game.getPath(), game);
                assignments.values().removeIf(world.getUID()::equals);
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
