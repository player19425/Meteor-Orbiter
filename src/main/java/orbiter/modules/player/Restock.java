package orbiter.modules.player;

import orbiter.Orbiter;
import orbiter.compat.ClientCompat;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.ItemListSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.ContainerInput;
import orbiter.systems.combat.CombatEngine;

import java.util.List;

public class Restock extends Module {
    public enum FilterMode {
        Smart,
        Whitelist,
        Blacklist
    }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> minCount = sgGeneral.add(new IntSetting.Builder()
        .name("min-hotbar-count")
        .description("Restock the hotbar once its stack drops below this amount.")
        .defaultValue(16)
        .min(1)
        .sliderRange(1, 64)
        .build());

    private final Setting<Integer> tickDelay = sgGeneral.add(new IntSetting.Builder()
        .name("tick-delay")
        .defaultValue(0)
        .min(0)
        .sliderRange(0, 20)
        .build());

    private final Setting<Boolean> inventoryFirst = sgGeneral.add(new BoolSetting.Builder()
        .name("inventory-first")
        .description("Try refilling from your own inventory before pulling from container.")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> useQuickMove = sgGeneral.add(new BoolSetting.Builder()
        .name("use-quick-move")
        .description("Uses QUICK_MOVE for container pulls to prevent pickup ping-pong.")
        .defaultValue(true)
        .build());

    private final Setting<FilterMode> filterMode = sgGeneral.add(new EnumSetting.Builder<FilterMode>()
        .name("filter-mode")
        .defaultValue(FilterMode.Smart)
        .build());

    private final Setting<List<Item>> itemFilter = sgGeneral.add(new ItemListSetting.Builder()
        .name("items")
        .description("Whitelist/blacklist entries. Smart mode ignores this list.")
        .build());

    private final Setting<Boolean> restockEmptySlots = sgGeneral.add(new BoolSetting.Builder()
        .name("restock-empty-hotbar")
        .defaultValue(true)
        .build());

    private static final int MAX_MOVE_ATTEMPTS = 5;

    private int timer = 0;
    private int failedMoveAttempts = 0;

    public Restock() {
        super(Orbiter.CATEGORY, "restock", "Auto-restocks your hotbar.");
    }

    @Override
    public void onActivate() {
        timer = 0;
        failedMoveAttempts = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.gameMode == null) return;
        if (CombatEngine.get().isFrozen()) return;

        if (!(ClientCompat.screen() instanceof AbstractContainerScreen<?> handledScreen)) return;
        AbstractContainerMenu handler = handledScreen.getMenu();
        if (handler == null) return;

        Inventory playerInv = mc.player.getInventory();

        if (handler instanceof net.minecraft.world.inventory.InventoryMenu) return;

        boolean isContainerOpen = handler.slots.stream().anyMatch(slot -> slot.container != playerInv);
        if (!isContainerOpen) return;

        if (timer > 0) {
            timer--;
            return;
        }

        if (failedMoveAttempts >= MAX_MOVE_ATTEMPTS) {
            warning("Restock: giving up after " + MAX_MOVE_ATTEMPTS + " failed move attempts.");
            failedMoveAttempts = 0;
            timer = Math.max(tickDelay.get(), 40);
            return;
        }

        for (int hotbarIndex = 0; hotbarIndex < 9; hotbarIndex++) {
            ItemStack hotbarStack = playerInv.getItem(hotbarIndex);
            boolean needsRestock = hotbarStack.isEmpty()
                ? restockEmptySlots.get()
                : hotbarStack.getCount() < minCount.get();

            if (!needsRestock) continue;

            Item wanted = hotbarStack.isEmpty() ? null : hotbarStack.getItem();
            int hotbarSlotId = findHandlerSlotForHotbar(handler, hotbarIndex, playerInv);
            if (hotbarSlotId == -1) continue;

            if (inventoryFirst.get() && wanted != null) {
                int playerSlotId = findMatchingPlayerInventorySlot(handler, playerInv, wanted);
                if (playerSlotId != -1) {
                    if (moveStackByPickup(handler.containerId, playerSlotId, hotbarSlotId)) {
                        failedMoveAttempts = 0;
                        timer = tickDelay.get();
                        return;
                    }
                    failedMoveAttempts++;
                }
            }

            int containerSlotId = findMatchingContainerSlot(handler, playerInv, wanted);
            if (containerSlotId == -1) continue;

            if (useQuickMove.get()) {
                mc.gameMode.handleContainerInput(handler.containerId, containerSlotId, 0, ContainerInput.QUICK_MOVE, mc.player);
                failedMoveAttempts = 0;
                timer = tickDelay.get();
                return;
            }

            if (moveStackByPickup(handler.containerId, containerSlotId, hotbarSlotId)) {
                failedMoveAttempts = 0;
                timer = tickDelay.get();
                return;
            }
            failedMoveAttempts++;
        }
    }

    private int findHandlerSlotForHotbar(AbstractContainerMenu handler, int hotbarIndex, Inventory playerInv) {
        for (int i = 0; i < handler.slots.size(); i++) {
            Slot slot = handler.slots.get(i);
            if (slot.container == playerInv && slot.getContainerSlot() == hotbarIndex) return i;
        }
        return -1;
    }

    private int findMatchingPlayerInventorySlot(AbstractContainerMenu handler, Inventory playerInv, Item wanted) {
        for (int i = 0; i < handler.slots.size(); i++) {
            Slot slot = handler.slots.get(i);
            if (slot.container != playerInv) continue;
            int containerSlot = slot.getContainerSlot();
            if (containerSlot < 9 || containerSlot >= 36) continue;
            if (!slot.hasItem()) continue;
            if (!slot.getItem().is(wanted)) continue;
            return i;
        }
        return -1;
    }

    private int findMatchingContainerSlot(AbstractContainerMenu handler, Inventory playerInv, Item wanted) {
        for (int i = 0; i < handler.slots.size(); i++) {
            Slot slot = handler.slots.get(i);
            if (slot.container == playerInv) continue;
        if (slot instanceof net.minecraft.world.inventory.ResultSlot) continue;
            if (!slot.hasItem()) continue;

            ItemStack stack = slot.getItem();
            if (stack.isEmpty()) continue;
            if (!passesFilter(stack.getItem())) continue;
            if (wanted != null && stack.getItem() != wanted) continue;

            return i;
        }
        return -1;
    }

    private boolean passesFilter(Item item) {
        if (filterMode.get() == FilterMode.Smart) return true;

        List<Item> filter = itemFilter.get();
        if (filter == null || filter.isEmpty()) return filterMode.get() != FilterMode.Whitelist;

        boolean contains = filter.contains(item);
        if (filterMode.get() == FilterMode.Whitelist) return contains;
        return !contains;
    }

    private boolean moveStackByPickup(int syncId, int fromSlot, int toSlot) {
        if (mc.player == null || mc.gameMode == null) return false;

        ItemStack before = mc.player.containerMenu.getSlot(toSlot).getItem().copy();
        int beforeCount = before.getCount();

        mc.gameMode.handleContainerInput(syncId, fromSlot, 0, ContainerInput.PICKUP, mc.player);
        mc.gameMode.handleContainerInput(syncId, toSlot, 0, ContainerInput.PICKUP, mc.player);

        if (!mc.player.containerMenu.getCarried().isEmpty()) {
            mc.gameMode.handleContainerInput(syncId, fromSlot, 0, ContainerInput.PICKUP, mc.player);
        }

        ItemStack after = mc.player.containerMenu.getSlot(toSlot).getItem();
        return after.getCount() > beforeCount || (before.isEmpty() && !after.isEmpty());
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        timer = 0;
        failedMoveAttempts = 0;
    }
}
