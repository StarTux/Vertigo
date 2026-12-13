package io.github.feydk.vertigo;

import com.cavetale.core.event.minigame.MinigameFlag;
import com.cavetale.core.event.minigame.MinigameMatchCompleteEvent;
import com.cavetale.core.event.minigame.MinigameMatchType;
import com.cavetale.core.money.Money;
import com.cavetale.mytems.Mytems;
import com.cavetale.mytems.item.font.Glyph;
import com.winthier.creative.BuildWorld;
import com.winthier.creative.file.Files;
import com.winthier.creative.review.MapReview;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRules;
import org.bukkit.Instrument;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Note;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Skull;
import org.bukkit.block.data.Rotatable;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import static com.cavetale.core.font.Unicode.subscript;
import static com.cavetale.core.font.Unicode.superscript;
import static com.cavetale.core.font.Unicode.tiny;
import static com.cavetale.core.font.VanillaItems.WATER_BUCKET;
import static java.util.Comparator.comparingInt;
import static net.kyori.adventure.text.Component.empty;
import static net.kyori.adventure.text.Component.join;
import static net.kyori.adventure.text.Component.space;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.textOfChildren;
import static net.kyori.adventure.text.JoinConfiguration.noSeparators;
import static net.kyori.adventure.text.JoinConfiguration.separator;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static net.kyori.adventure.text.format.TextDecoration.*;
import static net.kyori.adventure.title.Title.Times.times;
import static net.kyori.adventure.title.Title.title;

@Getter
public final class VertigoGame {
    private static final int COUNTDOWN_TICKS = 10 * 20;

    protected final VertigoPlugin plugin;
    protected final World world;
    protected final String path;
    protected final BuildWorld buildWorld;
    protected GameMap map;
    protected final String mapName;
    protected GameState state = GameState.NONE;
    @Setter protected boolean publicGame = false;
    @Setter private boolean testing = false;

    // Game loop stuff.
    protected boolean shutdown;
    private long ticks;
    protected long stateTicks;
    private int endDuration = 20 * 60;
    private int currentRound;
    private int maxRounds = 10;
    protected BossBar bossBar;

    // Stuff for keeping track of jumpers.
    protected final List<VertigoPlayer> players = new ArrayList<>();
    protected final List<VertigoPlayer> jumpers = new ArrayList<>();
    private int currentJumperIndex = 0;
    private long jumperTicks = 0;
    private boolean currentJumperHasJumped;
    protected VertigoPlayer currentJumper;
    private boolean currentJumperPassedRing;
    private boolean moreThanOnePlayed;
    private String winnerName;
    private List<UUID> winnerUuids = new ArrayList<>();

    // Stuff for keeping track of rounds.
    //private int roundNumber = 0;
    //private int roundCountdownTicks = -1;

    enum GameState {
        NONE,                   // Nothing has happened yet
        INIT,                   // Game has been set up, but not ready
        READY,                  // Game is ready to accept players
        COUNTDOWN_TO_START,     // Countdown to first round has started
        RUNNING,                // Game/a round is running
        ENDED                 // Game is over
    }

    protected void log(String msg) {
        plugin.getLogger().info("[" + mapName + "] " + msg);
    }

    protected void warn(String msg) {
        plugin.getLogger().warning("[" + mapName + "] " + msg);
    }

    public VertigoGame(final VertigoPlugin plugin, final World theWorld, final BuildWorld theBuildWorld) {
        this.plugin = plugin;
        this.path = theWorld.getName();
        this.world = theWorld;
        this.buildWorld = theBuildWorld;
        this.mapName = theBuildWorld.getPath();
        this.bossBar = BossBar.bossBar(plugin.TITLE, 0f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
    }

    protected void setup() {
        shutdown = false;
        players.clear();
        jumpers.clear();
        updateBossBar(0);
        world.setDifficulty(Difficulty.PEACEFUL);
        world.setGameRule(GameRules.PVP, false);
        world.setGameRule(GameRules.BLOCK_DROPS, false);
        world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.SPECTATORS_GENERATE_CHUNKS, false);
        world.setGameRule(GameRules.RAIDS, false);
        world.setGameRule(GameRules.SPAWN_PHANTOMS, false);
        world.setGameRule(GameRules.SPAWN_PATROLS, false);
        world.setGameRule(GameRules.SPAWN_WANDERING_TRADERS, false);
        world.setGameRule(GameRules.FIRE_DAMAGE, false);
        world.setGameRule(GameRules.KEEP_INVENTORY, true);
        world.setGameRule(GameRules.FALL_DAMAGE, true);
        world.setWeatherDuration(Integer.MAX_VALUE);
        world.setStorm(false);
        if (world.getWorldBorder().getSize() < 2048) {
            world.getWorldBorder().setSize(2048);
        }
        map = new GameMap(this);
    }

    boolean finishSetup(final CommandSender admin) {
        final boolean ready = map.validate();
        if (ready) {
            if (map.getStartingTime() == -1) {
                world.setTime(1000L);
            } else {
                world.setTime(map.getStartingTime());
            }
            if (map.getLockTime()) {
                world.setGameRule(GameRules.ADVANCE_TIME, false);
            }
            state = GameState.INIT;
        } else {
            admin.sendMessage(text("The game could not be set up. Check console for hints.", RED));
        }
        return ready;
    }

    /**
     * Clean up the game and its world.  Called by Games, which will
     * then remove the instance from its cache.
     */
    protected void discard() {
        log("Discarding world");
        shutdown();
        for (Player player : world.getPlayers()) {
            player.setGameMode(GameMode.ADVENTURE);
            player.teleport(plugin.getLobbyWorld().getSpawnLocation());
        }
        Files.deleteWorld(world);
        state = GameState.NONE;
        players.clear();
        jumpers.clear();
    }

    protected void ready(CommandSender admin) {
        if (state != GameState.INIT) {
            admin.sendMessage(text("No can do. Game hasn't been set up yet.", RED));
            return;
        }
        state = GameState.READY;
        updateBossBar(0);
    }

    protected void joinPlayer(final Player player) {
        VertigoPlayer vp = findPlayer(player);
        if (vp == null) {
            vp = new VertigoPlayer(this, player.getUniqueId(), player.getName());
            players.add(vp);
        }
        vp.isPlaying = true;
        vp.wasPlaying = vp.isPlaying;
        player.setGameMode(GameMode.SPECTATOR);
        player.removePotionEffect(PotionEffectType.LEVITATION);
        player.removePotionEffect(PotionEffectType.SLOW_FALLING);
        player.teleport(vp.getSpawnLocation());
        player.playSound(player.getEyeLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.MASTER, 1, 1);
        player.showTitle(title(text("Welcome to Vertigo", GREEN), empty()));
        player.setFoodLevel(20);
        player.setSaturation(20f);
        player.setHealth(20.0);
        if (plugin.state.event && !testing) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "ml add " + player.getName());
        }
    }

    protected void playerDidLogout(final Player player) {
        final VertigoPlayer vp = findPlayer(player);
        if (vp == null) return;
        // Bukkit can still return this player while the quit event is running.
        vp.disconnected = true;
        if (currentJumper == vp) currentJumper = null;
    }

    protected void leave(final Player player) {
        playerDidLogout(player);
        players.remove(findPlayer(player));
    }

    protected void start() {
        stateChange(state, GameState.COUNTDOWN_TO_START);
        state = GameState.COUNTDOWN_TO_START;
    }

    protected void end() {
        if (state == GameState.ENDED) return;
        final boolean event = plugin.state.event;
        final List<MatchStanding> standings = MatchStanding.rankPlayers(activeStandings(), event);
        final GameState previous = state;
        state = GameState.ENDED;
        currentJumper = null;
        if (map != null) map.removeGoldenBlock();
        findWinner(standings);
        callMatchEvent(standings, event);
        stateChange(previous, state);
        if (event && !testing && !standings.isEmpty()) {
            rewardPlayers(standings);
        }
    }

    protected void reset() {
        state = GameState.READY;
        //roundNumber = 0;
        map.reset();
        for (VertigoPlayer vp : players) {
            if (vp.wasPlaying) {
                vp.isPlaying = true;
            }
        }
    }

    protected void shutdown() {
        shutdown = true;
        if (map != null) map.removeGoldenBlock();
    }

    protected void onTick() {
        ticks++;
        if (shutdown) {
            return;
        }
        GameState newState = null;
        if (state == GameState.RUNNING) {
            if (ticks % 10 == 0) map.sparkleGoldenBlock();
            // Check if only one player is left.
            final int aliveCount = getPlayerCount();
            if (aliveCount > 1) moreThanOnePlayed = true;
            if (aliveCount == 0 || (aliveCount == 1 && moreThanOnePlayed && !testing)) {
                log("Stopping game because of alive count");
                newState = GameState.ENDED;
            } else if (map.getWaterLeft() <= 0) {
                log("Stopping game because there is no water left");
                newState = GameState.ENDED;
            }
        }
        if (newState == null) {
            newState = tickState(state);
        }
        if (newState == GameState.ENDED) {
            end();
        } else if (newState != null && newState != state) {
            stateChange(state, newState);
            state = newState;
        }
    }

    private boolean isSomeoneLeadingBy(int amount) {
        List<Integer> list = new ArrayList<>(players.size());
        for (VertigoPlayer vp : players) {
            if (!vp.isPlaying) continue;
            list.add(vp.score);
        }
        if (list.size() < 2) return false;
        Collections.sort(list);
        return list.get(list.size() - 1) - list.get(list.size() - 2) >= amount;
    }

    private GameState tickState(GameState theState) {
        stateTicks++;
        if (theState == GameState.READY) {
            return tickReady(stateTicks);
        } else if (theState == GameState.COUNTDOWN_TO_START) {
            return tickCountdown(stateTicks);
        } else if (theState == GameState.RUNNING) {
            return tickRunning(stateTicks);
        } else if (theState == GameState.ENDED) {
            return tickEnded(stateTicks);
        }
        return null;
    }

    // Game is ready to accept players.
    private GameState tickReady(long theTicks) {
        if (theTicks % (20) == 0) {
            updateBossBar(0);
        }
        return null;
    }

    // Game is starting. Display a countdown to all players in the game world.
    private GameState tickCountdown(final long theTicks) {
        final long timeLeft = COUNTDOWN_TICKS - theTicks;
        final int activeCount = getPlayerCount();
        if (activeCount > 1) moreThanOnePlayed = true;
        if (timeLeft <= 0 && activeCount == 0) return GameState.ENDED;
        long seconds = timeLeft / 20;
        updateBossBar((double) theTicks / COUNTDOWN_TICKS);
        if (timeLeft % 20L == 0) {
            if (seconds == 0) {
                sendTitleToAllPlayers(empty(), empty());
                playSoundForAllPlayers(Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST);
            } else if (seconds <= 5) {
                sendTitleToAllPlayers(text("Get ready!", GREEN), text("Game starts in " + seconds + " seconds", GREEN));
                playNoteForAllPlayers(Instrument.PIANO, new Note((int) seconds));
            }
        }
        if (timeLeft <= 0) {
            return GameState.RUNNING;
        }
        return null;
    }

    private GameState tickRunning(long theTicks) {
        // Advance only after checking the player count and remaining water.
        if (currentJumper == null || !currentJumper.isActive()) {
            currentJumper = null;
            while (++currentJumperIndex < jumpers.size()) {
                final VertigoPlayer next = jumpers.get(currentJumperIndex);
                if (players.contains(next) && next.isActive()) {
                    onPlayerTurn(next);
                    return null;
                }
            }
            if (currentRound >= maxRounds) {
                return GameState.ENDED;
            }
            startRound();
            return null;
        }
        double progress = (double) currentJumperIndex / jumpers.size();
        updateBossBar(progress);
        if (!currentJumperHasJumped) {
            jumperTicks++;
            // 20 seconds to jump.
            long total = 20 * 20;
            if (jumperTicks >= total + 20) {
                playerTimedOut(currentJumper);
                return null;
            } else {
                if (jumperTicks % 20 == 0) {
                    long ticksLeft = total - jumperTicks;
                    long secsLeft = ticksLeft / 20;
                    Component msg = textOfChildren(text(" You have ", WHITE),
                                                   text(secsLeft, DARK_AQUA),
                                                   text(" second" + (secsLeft > 1 ? "s" : "") + " to jump", WHITE));
                    if (secsLeft <= 3) {
                        msg = textOfChildren(text(" You have ", DARK_RED),
                                             text(secsLeft, RED),
                                             text(" second" + (secsLeft > 1 ? "s" : "") + " to jump", DARK_RED));
                    }
                    Player player = currentJumper.getPlayer();
                    if (player != null) player.sendActionBar(msg);
                }
            }
        }
        if (currentJumper != null && currentJumperHasJumped) {
            Player player = currentJumper.getPlayer();
            if (player == null) return null;
            if (((LivingEntity) player).isOnGround()) {
                playerLandedBadly(player, false);
                return null;
            }
        }
        return null;
    }

    private GameState tickEnded(long theTicks) {
        updateBossBar(1);
        long timeLeft = (endDuration * 20) - theTicks;
        // Every 5 seconds, show/refresh the winner title announcement.
        if (timeLeft > 0 && (timeLeft % (20 * 5) == 0 || theTicks == 1)) {
            if (!winnerName.equals("")) {
                sendTitleToAllPlayers(text(winnerName, AQUA), text("Wins the Game!", WHITE));
            } else {
                sendTitleToAllPlayers(text("Draw!", AQUA), text("Nobody wins", WHITE));
            }
        }
        if (!MapReview.isActive(world)) {
            MapReview.start(world, buildWorld);
        }
        MapReview.in(world).remindAllOnce();
        return null;
    }

    private void stateChange(GameState oldState, GameState newState) {
        log("State " + oldState + " => " + newState);
        stateTicks = 0;
        if (newState == GameState.COUNTDOWN_TO_START) {
            moreThanOnePlayed = getPlayerCount() > 1;
            currentRound = 0;
            currentJumper = null;
            currentJumperIndex = -1;
            jumpers.clear();
        } else if (newState == GameState.ENDED) {
            if (!winnerName.equals("")) {
                sendMsgToAllPlayers(textOfChildren(plugin.TITLE, text(" " + winnerName + " wins the game!", BLUE)));
            } else {
                sendMsgToAllPlayers(textOfChildren(plugin.TITLE, text(" Draw! Nobody wins.", AQUA)));
            }
            playSoundForAllPlayers(Sound.UI_TOAST_CHALLENGE_COMPLETE);
            for (VertigoPlayer vp : players) {
                Player player = vp.getPlayer();
                if (player != null) player.setGameMode(GameMode.SPECTATOR);
            }
        }
    }

    private void rewardPlayers(final List<MatchStanding> standings) {
        for (final MatchStanding standing : standings) {
            if (standing.winner()) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "titles unlockset " + standing.name() + " Splash Jumper WaterBucket");
            }
            Money.get().give(standing.uuid(), standing.money(), plugin, "Vertigo Event");
            plugin.getLogger().info(standing.eventPoints() + " event points for " + standing.name());
            plugin.state.addScore(standing.uuid(), standing.eventPoints());
        }
        plugin.saveState();
        plugin.computeHighscore();
    }

    private void startRound() {
        // Build jumper list
        jumpers.clear();
        for (final VertigoPlayer vp : players) {
            vp.order = 0;
            if (vp.isActive()) jumpers.add(vp);
        }
        if (jumpers.isEmpty()) return;
        // Order jumpers
        currentRound += 1;
        int order = 1;
        Collections.shuffle(jumpers);
        Collections.sort(jumpers, comparingInt(VertigoPlayer::getScore));
        for (VertigoPlayer vp : jumpers) {
            vp.order = order++;
        }
        map.removeGoldenBlock();
        map.removeRing();
        if (currentRound > 1 && map.spawnGoldenBlock()) {
            sendMsgToAllPlayers(textOfChildren(plugin.TITLE, text(" Golden Block! ", GOLD),
                                               text("Land beside it for +4 or diagonally for +2. First landing claims it!", WHITE)));
        }
        if (map.spawnRing()) {
            playSoundForAllPlayers(Sound.BLOCK_BEACON_ACTIVATE);
            sendMsgToAllPlayers(textOfChildren(plugin.TITLE,
                                               text(" A ", WHITE),
                                               text("golden ring ", GOLD),
                                               text("has appeared. Jump through it to earn bonus points!", WHITE)));
        }
        currentJumperIndex = 0;
        onPlayerTurn(jumpers.get(currentJumperIndex));
    }

    private void onPlayerTurn(final VertigoPlayer vp) {
        currentJumperHasJumped = false;
        currentJumperPassedRing = false;
        jumperTicks = 0;
        vp.setJumper();
        Player player = vp.getPlayer();
        if (player != null) player.teleport(map.getJumpSpot());
        Random r = new Random(System.currentTimeMillis());
        String[] strings = {"It's your turn.", "You're up!", "You're next."};
        String[] strings2 = {"Good luck ツ", "Don't break a leg!", "Geronimoooo!"};
        if (player != null) {
            Component msg = text(strings[r.nextInt(strings.length)] + " " + strings2[r.nextInt(strings2.length)], GOLD);
            player.sendMessage(msg);
            player.showTitle(title(empty(), msg,
                                   times(Duration.ofSeconds(0),
                                         Duration.ofSeconds(1),
                                         Duration.ofSeconds(0))));
            player.playSound(player.getEyeLocation(), Sound.ENTITY_GHAST_SCREAM, SoundCategory.MASTER, 1, 1);
            if (!player.getInventory().contains(Material.SPYGLASS)) {
                player.getInventory().addItem(new ItemStack(Material.SPYGLASS));
            }
        }
        currentJumper = vp;
    }

    private boolean isCurrentJumper(final Player player) {
        return currentJumper != null
            && currentJumper.uuid.equals(player.getUniqueId())
            && currentJumper.isPlaying()
            && player.getGameMode() == GameMode.ADVENTURE;
    }

    protected void playerDamage(final Player player, final EntityDamageEvent event) {
        if (!isCurrentJumper(player)) return;
        switch (event.getCause()) {
        case VOID -> playerLandedBadly(player, true);
        case FALL, FIRE, LAVA -> playerLandedBadly(player, false);
        default -> { }
        }
    }

    protected void playerMove(Player player, PlayerMoveEvent event) {
        if (!isCurrentJumper(player)) return;
        // Disregard if player Y is above the jump threshold.
        if (player.getLocation().getY() > map.getJumpThresholdY()) {
            return;
        }
        if (!currentJumperHasJumped) {
            currentJumperHasJumped = true;
            player.sendActionBar(empty());
        }
        if (map.currentRingCenter != null && !currentJumperPassedRing) {
            int rx = map.currentRingCenter.getBlockX();
            int ry = map.currentRingCenter.getBlockY();
            int rz = map.currentRingCenter.getBlockZ();
            Location f = event.getFrom();
            Location t = event.getTo();
            if ((t.getBlockX() == rx && t.getBlockZ() == rz || f.getBlockX() == rx && f.getBlockZ() == rz) && (t.getBlockY() <= ry && f.getBlockY() >= ry)) {
                world.spawnParticle(Particle.DUST, map.currentRingCenter, 50, 2f, 2f, 2f, .2f, new Particle.DustOptions(org.bukkit.Color.YELLOW, 2.0f));
                currentJumperPassedRing = true;
            }
        }
        Location l = event.getTo();
        // Check if player landed in water.
        final Block block = l.getBlock();
        if (GameMap.isLandingWater(block)) {
            playerLandedInWater(player, l);
        }
    }

    private VertigoPlayer finishLanding(final Player player) {
        final VertigoPlayer vp = currentJumper;
        currentJumper = null;
        player.sendActionBar(empty());
        player.setGameMode(GameMode.SPECTATOR);
        player.setVelocity(new Vector());
        player.setFallDistance(0);
        return vp;
    }

    private void playerLandedBadly(final Player player, final boolean fellIntoVoid) {
        if (!isCurrentJumper(player)) return;
        final VertigoPlayer vp = finishLanding(player);
        if (fellIntoVoid) {
            player.teleport(vp.getSpawnLocation());
        } else {
            world.spawnParticle(Particle.EXPLOSION, player.getLocation(), 50, .5f, .5f, .5f, .5f);
        }
        Component msg = textOfChildren(text("Splat! ", RED), text(player.getName(), DARK_AQUA));
        final int score = JumpScore.splat(currentJumperPassedRing);
        if (currentJumperPassedRing) {
            vp.score += score;
            map.removeRing();
            msg = textOfChildren(text("Splat! ", RED), text(player.getName() + " ", DARK_AQUA), text(score + " points", GOLD));
        }
        sendTitleToAllPlayers(empty(), msg);
        sendMsgToAllPlayers(msg);
        playSoundForAllPlayers(Sound.ENTITY_PLAYER_BIG_FALL);
    }

    private void playerLandedInWater(final Player player, final Location landingLocation) {
        if (!isCurrentJumper(player)) return;
        final VertigoPlayer vp = finishLanding(player);
        Block block = landingLocation.getBlock();
        // Find adjacent blocks to calculate score.
        int adjacentBlocks = 0;
        for (BlockFace face : List.of(BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST)) {
            if (map.isBlock(block.getRelative(face))) {
                adjacentBlocks += 1;
            }
        }
        int diagonalBlocks = 0;
        for (BlockFace face : List.of(BlockFace.NORTH_EAST, BlockFace.SOUTH_EAST, BlockFace.SOUTH_WEST, BlockFace.NORTH_WEST)) {
            if (map.isBlock(block.getRelative(face))) {
                diagonalBlocks += 1;
            }
        }
        final JumpScore score = new JumpScore(adjacentBlocks, diagonalBlocks, currentJumperPassedRing, map.claimGoldenBlock(block));
        if (score.ring()) map.removeRing();
        vp.score += score.total();
        final Component result = score.bullseye() ? text("Bullseye!", GOLD, BOLD) : text("Splash!", AQUA);
        final Component points = text("+" + score.total() + " points", GOLD);
        final List<Component> bonuses = new ArrayList<>();
        bonuses.add(text(JumpScore.SPLASH + " splash", AQUA));
        if (score.adjacent() > 0) bonuses.add(text(score.adjacentPoints() + " adjacent", WHITE));
        if (score.diagonal() > 0) bonuses.add(text(score.diagonal() + " diagonal", WHITE));
        if (score.bullseye()) bonuses.add(text(JumpScore.BULLSEYE + " bullseye", GOLD));
        if (score.goldenBlock() > 0) bonuses.add(text(score.goldenBlock() + " golden block", YELLOW));
        if (score.ring()) bonuses.add(text(JumpScore.RING + " ring", GOLD));
        final Component breakdown = join(separator(text(" · ", GRAY)), bonuses);
        final Component msg = textOfChildren(result, space(), text(player.getName(), WHITE), space(), points);
        sendTitleToAllPlayers(empty(), msg);
        sendMsgToAllPlayers(textOfChildren(msg, space(), breakdown));
        player.showTitle(title(empty(), textOfChildren(result, space(), points)));
        if (score.bullseye()) {
            playSoundForAllPlayers(Sound.UI_TOAST_CHALLENGE_COMPLETE);
        } else if (score.ring()) {
            playSoundForAllPlayers(Sound.ENTITY_PLAYER_LEVELUP);
        } else {
            playSoundForAllPlayers(Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED);
        }
        world.spawnParticle(Particle.SPLASH, landingLocation, 50, .5f, 4f, .5f, .1f);
        ItemStack r = map.getRandomBlock();
        landingLocation.getBlock().setType(r.getType(), true);
        Block head = landingLocation.getBlock().getRelative(BlockFace.UP);
        Rotatable skullData = (Rotatable) Material.PLAYER_HEAD.createBlockData();
        int orientation = new Random(System.currentTimeMillis()).nextInt(12);
        if (orientation == 0) {
            skullData.setRotation(BlockFace.EAST);
        } else if (orientation == 1) {
            skullData.setRotation(BlockFace.WEST);
        } else if (orientation == 2) {
            skullData.setRotation(BlockFace.NORTH);
        } else if (orientation == 3) {
            skullData.setRotation(BlockFace.SOUTH);
        } else if (orientation == 4) {
            skullData.setRotation(BlockFace.NORTH_EAST);
        } else if (orientation == 5) {
            skullData.setRotation(BlockFace.NORTH_NORTH_EAST);
        } else if (orientation == 6) {
            skullData.setRotation(BlockFace.NORTH_NORTH_WEST);
        } else if (orientation == 7) {
            skullData.setRotation(BlockFace.NORTH_WEST);
        } else if (orientation == 8) {
            skullData.setRotation(BlockFace.SOUTH_EAST);
        } else if (orientation == 9) {
            skullData.setRotation(BlockFace.SOUTH_SOUTH_EAST);
        } else if (orientation == 10) {
            skullData.setRotation(BlockFace.SOUTH_SOUTH_WEST);
        } else if (orientation == 11) {
            skullData.setRotation(BlockFace.SOUTH_WEST);
        }
        head.setBlockData(skullData);
        Skull s = (Skull) head.getState();
        s.setProfile(ResolvableProfile.resolvableProfile(player.getPlayerProfile()));
        s.update();
        map.addBlock();
        map.addSkull(head);
        final Component label = textOfChildren(score.bullseye() ? textOfChildren(result, space()) : empty(),
                                               points, Component.newline(), breakdown);
        showLandingScore(block, label);
    }

    private void showLandingScore(final Block block, final Component label) {
        final Location location = block.getLocation().add(0.5, 2.0, 0.5);
        final TextDisplay display = world.spawn(location, TextDisplay.class, entity -> {
            entity.setPersistent(false);
            entity.setBillboard(Display.Billboard.CENTER);
            entity.setBackgroundColor(org.bukkit.Color.fromARGB(0, 0, 0, 0));
            entity.setShadowed(true);
            entity.text(label);
        });
        Bukkit.getScheduler().runTaskLater(plugin, display::remove, 60L);
    }

    private void playerTimedOut(final VertigoPlayer vp) {
        currentJumper = null;
        Player player = vp.getPlayer();
        if (player != null) player.sendActionBar(empty());
        Random r = new Random(System.currentTimeMillis());
        String[] strings = {
            "was too afraid to jump.",
            "chickened out.",
            "couldn't overcome their acrophobia.",
            "had a bad case of vertigo."
        };
        String string = strings[r.nextInt(strings.length)];
        sendMsgToAllPlayers(textOfChildren(plugin.TITLE, text(" " + vp.name + " ", DARK_AQUA), text(string, RED)));
        // This might be fired after the player has disconnected.
        vp.setSpectator();
        vp.timeouts++;
        // Player has most likely gone afk.
        if (vp.timeouts >= 3) {
            vp.isPlaying = false;
            sendMsgToAllPlayers(textOfChildren(plugin.TITLE, text(" " + vp.name + " ", RED),
                                               text("was disqualified for failing to make 3 jumps in time.", GRAY)));
        }
        if (player != null) {
            player.teleport(vp.getSpawnLocation());
            player.playSound(player.getEyeLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.MASTER, 1, 1);
        }
    }

    private void updateBossBar(double progress) {
        if (state == GameState.READY) {
            bossBar.name(textOfChildren(plugin.TITLE,
                                               text(" waiting for players. ", WHITE),
                                               text(getPlayerCount(), GOLD),
                                               text(" joined so far.", WHITE)));
        } else if (state == GameState.COUNTDOWN_TO_START) {
            bossBar.name(textOfChildren(plugin.TITLE, text(" starting...", WHITE)));
        } else if (state == GameState.RUNNING) {
            List<Component> t = new ArrayList<>();
            if (map.currentRingCenter != null) {
                t.add(textOfChildren(Mytems.GOLDEN_HOOP, text("Golden ring", GOLD)));
            }
            t.add(textOfChildren(text(tiny("round"), GRAY),
                                 text(superscript(currentRound), WHITE),
                                 text("/", GRAY), text(subscript(maxRounds), WHITE)));
            if (currentJumper != null) {
                t.add(textOfChildren(text(tiny("jumper"), GRAY),
                                     text(currentJumper.name, AQUA),
                                     text(superscript(currentJumperIndex + 1), WHITE),
                                     text("/", GRAY),
                                     text(subscript(jumpers.size()), WHITE)));
            }
            bossBar.name(join(separator(space()), t));
        } else if (state == GameState.ENDED) {
            bossBar.name(!winnerName.equals("")
                                ? textOfChildren(text("Winner: ", WHITE), text(winnerName, AQUA))
                                : text("It's a draw!", GRAY));
        }
        if (Double.isNaN(progress)) {
            progress = 0;
        }
        bossBar.progress((float) progress);
    }

    private void sendMsgToAllPlayers(Component msg) {
        for (Player player : world.getPlayers()) {
            player.sendMessage(msg);
        }
    }

    private void sendTitleToAllPlayers(Component title, Component subtitle) {
        for (Player player : world.getPlayers()) {
            player.showTitle(title(title, subtitle));
        }
    }

    private void playSoundForAllPlayers(Sound sound) {
        for (VertigoPlayer vp : players) {
            Player player = vp.getPlayer();
            if (player != null) {
                player.playSound(player.getEyeLocation(), sound, SoundCategory.MASTER, 1f, 1f);
            }
        }
    }

    private void playNoteForAllPlayers(Instrument instrument, Note note) {
        for (VertigoPlayer vp : players) {
            Player player = vp.getPlayer();
            if (player != null) {
                player.playNote(player.getEyeLocation(), instrument, note);
            }
        }
    }

    public Location getSpawnLocation() {
        return world.getSpawnLocation();
    }

    protected VertigoPlayer findPlayer(Player player) {
        for (VertigoPlayer vp : players) {
            if (vp.uuid.equals(player.getUniqueId())) {
                return vp;
            }
        }
        return null;
    }

    protected boolean hasPlayerJoined(Player player) {
        return findPlayer(player) != null;
    }

    private List<VertigoPlayer> activeStandings() {
        return players.stream()
            .filter(VertigoPlayer::isActive)
            .sorted(comparingInt(VertigoPlayer::getScore).reversed())
            .toList();
    }

    private void findWinner(final List<MatchStanding> standings) {
        final List<String> names = new ArrayList<>();
        winnerUuids.clear();
        for (final MatchStanding standing : standings) {
            if (!standing.winner()) break;
            names.add(standing.name());
            winnerUuids.add(standing.uuid());
        }
        winnerName = names.size() <= 1
            ? String.join("", names)
            : String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.getLast();
    }

    private void callMatchEvent(final List<MatchStanding> standings, final boolean tournament) {
        if (testing) return;
        final MinigameMatchCompleteEvent event = new MinigameMatchCompleteEvent(MinigameMatchType.VERTIGO);
        if (tournament) event.addFlags(MinigameFlag.EVENT);
        for (final MatchStanding standing : standings) {
            if (standing.score() > 0) event.addPlayerUuid(standing.uuid());
        }
        event.addWinnerUuids(winnerUuids);
        event.callEvent();
    }

    public int getPlayerCount() {
        int result = 0;
        for (VertigoPlayer it : players) {
            if (it.isActive()) result += 1;
        }
        return result;
    }

    protected void makeSidebar(Player player, List<Component> lines) {
        lines.add(textOfChildren(text(tiny("round "), GRAY),
                                 text(superscript(currentRound), WHITE),
                                 text("/", GRAY), text(subscript(maxRounds), WHITE)));
        final List<VertigoPlayer> activePlayers = activeStandings();
        // Notify spectators very clearly at all times.
        VertigoPlayer vertigoPlayer = findPlayer(player);
        if (vertigoPlayer != null) {
            if (!vertigoPlayer.isPlaying && !vertigoPlayer.wasPlaying) {
                lines.add(text("You're spectating!", YELLOW));
            }
            if (vertigoPlayer.isPlaying && vertigoPlayer.order > 0) {
                lines.add(textOfChildren(text(tiny("your jump "), GRAY),
                                         text(superscript(vertigoPlayer.order), WHITE),
                                         text("/", GRAY),
                                         text(subscript(jumpers.size()), WHITE)));
                lines.add(textOfChildren(text(tiny("score "), GRAY),
                                         text(vertigoPlayer.score, WHITE)));
            }
        }
        int placement = 0;
        int lastScore = -1;
        for (VertigoPlayer vp : activePlayers) {
            if (lastScore != vp.score) {
                lastScore = vp.score;
                placement += 1;
            }
            boolean jumping = currentJumper == vp;
            lines.add(join(noSeparators(),
                           (jumping ? WATER_BUCKET.component : empty()),
                           Glyph.toComponent("" + placement),
                           text(subscript(vp.score), AQUA),
                           space(),
                           text(vp.name),
                           text(superscript(vp.order), DARK_GRAY)));
        }
    }

    protected boolean isInProgress() {
        return !shutdown && (state == GameState.COUNTDOWN_TO_START || state == GameState.RUNNING);
    }

    protected boolean acceptsLateJoins() {
        // A new player gets their first turn when the next round is built.
        return isInProgress() && currentRound < maxRounds;
    }
}
