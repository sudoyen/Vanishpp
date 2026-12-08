package net.thecommandcraft.vanishpp;

import be.seeseemelk.mockbukkit.MockBukkit;
import be.seeseemelk.mockbukkit.ServerMock;
import be.seeseemelk.mockbukkit.entity.PlayerMock;
import be.seeseemelk.mockbukkit.entity.ZombieMock;
import net.thecommandcraft.vanishpp.listeners.VanishLookGoal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class VanishLookGoalTest {

    /** MockBukkit implements neither Folia region ownership nor entity tracking. */
    static class RegionServer extends ServerMock {
        final Set<UUID> otherRegion = new HashSet<>();

        @Override
        public boolean isOwnedByCurrentRegion(Entity entity) {
            return !otherRegion.contains(entity.getUniqueId());
        }
    }

    static class TrackedZombie extends ZombieMock {
        final Set<Player> trackedBy = new HashSet<>();
        Entity lookedAt;

        TrackedZombie(ServerMock server) {
            super(server, UUID.randomUUID());
        }

        @Override
        public Set<Player> getTrackedBy() {
            return trackedBy;
        }

        @Override
        public void lookAt(Entity entity) {
            lookedAt = entity;
        }
    }

    private RegionServer server;
    private Vanishpp plugin;
    private TrackedZombie mob;
    private VanishLookGoal goal;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock(new RegionServer());
        plugin = MockBukkit.load(Vanishpp.class);
        mob = new TrackedZombie(server);
        mob.setLocation(server.addSimpleWorld("look").getSpawnLocation());
        goal = new VanishLookGoal(plugin, mob);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private PlayerMock playerAt(String name, double dx) {
        PlayerMock player = server.addPlayer(name);
        player.teleport(mob.getLocation().clone().add(dx, 0, 0));
        mob.trackedBy.add(player);
        return player;
    }

    private void vanish(PlayerMock player) {
        player.setOp(true);
        player.performCommand("vanish");
        assertTrue(plugin.isVanished(player));
    }

    @Test
    void looksAtTheNearestVisiblePlayer() {
        playerAt("Far", 6);
        PlayerMock near = playerAt("Near", 3);

        assertTrue(goal.shouldActivate());
        goal.tick();
        assertSame(near, mob.lookedAt);
    }

    @Test
    void nearestVanishedPlayerIsSkippedForTheNextVisibleOne() {
        PlayerMock visible = playerAt("Visible", 6);
        vanish(playerAt("Staff", 2));

        assertTrue(goal.shouldActivate());
        goal.tick();
        assertSame(visible, mob.lookedAt);
    }

    @Test
    void onlyVanishedPlayerNearby_keepsTheSlotButLooksAtNobody() {
        vanish(playerAt("Staff", 2));

        assertTrue(goal.shouldActivate(), "The LOOK slot must stay claimed while any player is in range");
        assertTrue(goal.shouldStayActive());
        goal.tick();
        assertNull(mob.lookedAt);
    }

    @Test
    void playersOutOfRangeDoNotActivate() {
        playerAt("Far", 9);
        assertFalse(goal.shouldActivate());
    }

    @Test
    void playersInAnotherRegionAreIgnored() {
        PlayerMock other = playerAt("Other", 2);
        server.otherRegion.add(other.getUniqueId());
        assertFalse(goal.shouldActivate());
    }

    @Test
    void releasesTheSlotWhenThePlayerLeaves() {
        PlayerMock player = playerAt("Walker", 3);
        assertTrue(goal.shouldActivate());
        player.teleport(mob.getLocation().clone().add(20, 0, 0));
        assertFalse(goal.shouldStayActive());
    }
}
