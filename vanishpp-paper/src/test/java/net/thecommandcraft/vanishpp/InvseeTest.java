package net.thecommandcraft.vanishpp;

import be.seeseemelk.mockbukkit.MockBukkit;
import be.seeseemelk.mockbukkit.ServerMock;
import be.seeseemelk.mockbukkit.entity.PlayerMock;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType.SlotType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;

import static org.junit.jupiter.api.Assertions.*;

class InvseeTest {

    private ServerMock server;
    private Vanishpp plugin;
    private PlayerMock viewer;
    private PlayerMock target;
    private final List<String> log = new ArrayList<>();

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(Vanishpp.class);
        viewer = server.addPlayer("Viewer");
        target = server.addPlayer("Target");
        viewer.addAttachment(plugin, "vanishpp.invsee", true);
        target.getInventory().setItem(0, new ItemStack(Material.DIAMOND, 5));
        plugin.getLogger().addHandler(new Handler() {
            @Override public void publish(LogRecord record) { log.add(record.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        });
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    private InventoryView openInvsee() {
        viewer.setSneaking(true);
        PlayerInteractEntityEvent event = new PlayerInteractEntityEvent(viewer, target);
        server.getPluginManager().callEvent(event);
        assertTrue(event.isCancelled(), "Shift-right-click must be handled as invsee");
        return viewer.getOpenInventory();
    }

    private <T extends Event & Cancellable> boolean cancelled(T event) {
        server.getPluginManager().callEvent(event);
        return event.isCancelled();
    }

    private InventoryClickEvent click(InventoryView view, int rawSlot, ClickType type, InventoryAction action) {
        SlotType slotType = rawSlot < view.getTopInventory().getSize() ? SlotType.CONTAINER : SlotType.QUICKBAR;
        return new InventoryClickEvent(view, slotType, rawSlot, type, action);
    }

    private List<String> invseeLines() {
        return log.stream().filter(line -> line.startsWith("invsee: ")).toList();
    }

    @Test
    void viewOnly_blocksEveryClickOnTheTargetsSlots() {
        InventoryView view = openInvsee();
        assertTrue(cancelled(click(view, 0, ClickType.LEFT, InventoryAction.PICKUP_ALL)));
        assertTrue(cancelled(click(view, 0, ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY)));
        assertTrue(cancelled(new InventoryClickEvent(view, SlotType.CONTAINER, 0, ClickType.NUMBER_KEY,
                InventoryAction.HOTBAR_SWAP, 3)));
        assertTrue(cancelled(click(view, 0, ClickType.DROP, InventoryAction.DROP_ONE_SLOT)));
        assertTrue(cancelled(click(view, 0, ClickType.CONTROL_DROP, InventoryAction.DROP_ALL_SLOT)));
        assertTrue(cancelled(click(view, 0, ClickType.SWAP_OFFHAND, InventoryAction.HOTBAR_SWAP)));
        assertTrue(cancelled(new InventoryCreativeEvent(view, SlotType.CONTAINER, 0, new ItemStack(Material.AIR))));
    }

    @Test
    void viewOnly_blocksDoubleClickCollectFromOwnInventory() {
        viewer.getInventory().setItem(0, new ItemStack(Material.DIAMOND, 1));
        InventoryView view = openInvsee();
        int ownSlot = view.getTopInventory().getSize();
        assertTrue(cancelled(click(view, ownSlot, ClickType.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR)),
                "Double-click in the bottom inventory would gather the target's matching stacks");
        assertTrue(cancelled(click(view, ownSlot, ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY)));
    }

    @Test
    void viewOnly_blocksDragsDropsAndOffhandSwap() {
        InventoryView view = openInvsee();
        int ownSlot = view.getTopInventory().getSize();
        assertTrue(cancelled(new InventoryDragEvent(view, null, new ItemStack(Material.DIAMOND, 2), false,
                Map.of(0, new ItemStack(Material.DIAMOND), 1, new ItemStack(Material.DIAMOND)))));
        assertTrue(cancelled(new InventoryDragEvent(view, null, new ItemStack(Material.DIAMOND, 2), false,
                Map.of(ownSlot, new ItemStack(Material.DIAMOND), ownSlot + 1, new ItemStack(Material.DIAMOND)))));

        Item drop = viewer.getWorld().dropItem(viewer.getLocation(), new ItemStack(Material.DIAMOND));
        assertTrue(cancelled(new PlayerDropItemEvent(viewer, drop)));
        assertTrue(cancelled(new PlayerSwapHandItemsEvent(viewer, new ItemStack(Material.DIAMOND), null)));
    }

    @Test
    void viewOnly_lockEndsWhenTheViewCloses() {
        openInvsee();
        viewer.closeInventory();
        InventoryView chest = viewer.openInventory(server.createInventory(null, 27));
        assertFalse(cancelled(click(chest, 0, ClickType.LEFT, InventoryAction.PICKUP_ALL)));
        assertFalse(cancelled(click(chest, 27, ClickType.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR)));
    }

    @Test
    void open_isLoggedOnce() {
        openInvsee();
        List<String> lines = invseeLines();
        assertEquals(1, lines.size(), lines.toString());
        assertTrue(lines.get(0).startsWith("invsee: Viewer opened Target's inventory (view only) at "), lines.get(0));
    }

    @Test
    void modify_logsWhatChanged() {
        viewer.addAttachment(plugin, "vanishpp.invsee.modify", true);
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        ItemMeta meta = sword.getItemMeta();
        meta.displayName(Component.text("Illusory"));
        sword.setItemMeta(meta);
        target.getInventory().setItem(1, sword);

        InventoryView view = openInvsee();
        assertFalse(cancelled(click(view, 0, ClickType.LEFT, InventoryAction.PICKUP_ALL)),
                "Viewers with invsee.modify must be able to edit");
        target.getInventory().setItem(1, null);
        target.getInventory().addItem(new ItemStack(Material.PLAYER_HEAD, 16));
        viewer.closeInventory();

        List<String> lines = invseeLines();
        assertEquals(2, lines.size(), lines.toString());
        assertTrue(lines.get(0).contains("(can edit)"), lines.get(0));
        assertEquals("invsee: Viewer changed Target's inventory: -1 diamond_sword (Illusory), +16 player_head",
                lines.get(1));
    }

    @Test
    void modify_withoutChangesLogsNothingOnClose() {
        viewer.addAttachment(plugin, "vanishpp.invsee.modify", true);
        openInvsee();
        viewer.closeInventory();
        assertEquals(1, invseeLines().size(), invseeLines().toString());
    }

    @Test
    void targetQuit_closesTheViewAndLogsTheDiff() {
        viewer.addAttachment(plugin, "vanishpp.invsee.modify", true);
        openInvsee();
        target.getInventory().setItem(0, null);
        server.getPluginManager().callEvent(new PlayerQuitEvent(target, Component.empty(),
                PlayerQuitEvent.QuitReason.DISCONNECTED));
        server.getScheduler().performTicks(1);

        assertTrue(plugin.invseeTargets.isEmpty(), "The view must be closed once the target leaves");
        assertTrue(invseeLines().contains("invsee: Viewer changed Target's inventory: -5 diamond"), invseeLines().toString());
    }

    @Test
    void requiresVanish_ignoresShiftClickFromVisibleStaff() {
        plugin.getConfigManager().invseeShiftClickRequiresVanish = true;
        viewer.setSneaking(true);
        PlayerInteractEntityEvent event = new PlayerInteractEntityEvent(viewer, target);
        server.getPluginManager().callEvent(event);
        assertFalse(event.isCancelled());
        assertTrue(invseeLines().isEmpty());

        viewer.setOp(true);
        viewer.performCommand("vanish");
        openInvsee();
    }
}
