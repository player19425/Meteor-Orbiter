package orbiter.modules.player;

import orbiter.Orbiter;
import orbiter.compat.ClientCompat;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.ContainerInput;

public class AutoCraftPlus extends Module {

    private final SettingGroup sgGeneral  = settings.getDefaultGroup();
    private final SettingGroup sgRecipe   = settings.createGroup("Recipe Configuration");
    private final SettingGroup sgSpeed    = settings.createGroup("Speed");

    private final Setting<Boolean> useInventoryCrafting = sgGeneral.add(new BoolSetting.Builder()
        .name("use-inventory-crafting")
        .description("Use the 2x2 inventory crafting grid instead of a crafting table.")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> openInventoryAutomatically = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-open-inventory")
        .description("Automatically open inventory to craft without manual interaction.")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> stopWhenFull = sgGeneral.add(new BoolSetting.Builder()
        .name("stop-when-full")
        .description("Stop crafting when inventory is full.")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> stopWhenOutOfMaterials = sgGeneral.add(new BoolSetting.Builder()
        .name("stop-when-no-materials")
        .description("Stop module when materials run out.")
        .defaultValue(true)
        .build());

    private final Setting<Integer> maxCrafts = sgGeneral.add(new IntSetting.Builder()
        .name("max-crafts")
        .description("Maximum number of crafts. 0 = unlimited.")
        .defaultValue(0)
        .min(0).sliderRange(0, 1000)
        .build());

    private final Setting<Item> slot0 = sgRecipe.add(new ItemSetting.Builder()
        .name("slot-1")
        .description("Top-Left for 3x3 / Top-Left for 2x2.")
        .defaultValue(Items.AIR)
        .visible(() -> !useInventoryCrafting.get())
        .build());

    private final Setting<Item> slot1 = sgRecipe.add(new ItemSetting.Builder()
        .name("slot-2")
        .description("Top-Center for 3x3 / Top-Right for 2x2.")
        .defaultValue(Items.AIR)
        .visible(() -> !useInventoryCrafting.get())
        .build());

    private final Setting<Item> slot2 = sgRecipe.add(new ItemSetting.Builder()
        .name("slot-3")
        .description("Top-Right for 3x3.")
        .defaultValue(Items.AIR)
        .visible(() -> !useInventoryCrafting.get())
        .build());

    private final Setting<Item> slot3 = sgRecipe.add(new ItemSetting.Builder()
        .name("slot-4")
        .description("Middle-Left for 3x3 / Bottom-Left for 2x2.")
        .defaultValue(Items.AIR)
        .visible(() -> !useInventoryCrafting.get())
        .build());

    private final Setting<Item> slot4 = sgRecipe.add(new ItemSetting.Builder()
        .name("slot-5")
        .description("Center for 3x3 / Bottom-Right for 2x2.")
        .defaultValue(Items.BONE)
        .visible(() -> !useInventoryCrafting.get())
        .build());

    private final Setting<Item> slot5 = sgRecipe.add(new ItemSetting.Builder()
        .name("slot-6")
        .description("Middle-Right for 3x3.")
        .defaultValue(Items.AIR)
        .visible(() -> !useInventoryCrafting.get())
        .build());

    private final Setting<Item> slot6 = sgRecipe.add(new ItemSetting.Builder()
        .name("slot-7")
        .description("Bottom-Left for 3x3.")
        .defaultValue(Items.AIR)
        .visible(() -> !useInventoryCrafting.get())
        .build());

    private final Setting<Item> slot7 = sgRecipe.add(new ItemSetting.Builder()
        .name("slot-8")
        .description("Bottom-Center for 3x3.")
        .defaultValue(Items.AIR)
        .visible(() -> !useInventoryCrafting.get())
        .build());

    private final Setting<Item> slot8 = sgRecipe.add(new ItemSetting.Builder()
        .name("slot-9")
        .description("Bottom-Right for 3x3.")
        .defaultValue(Items.AIR)
        .visible(() -> !useInventoryCrafting.get())
        .build());

    private final Setting<Item> invSlot0 = sgRecipe.add(new ItemSetting.Builder()
        .name("inv-slot-1")
        .description("2x2 Top-Left.")
        .defaultValue(Items.AIR)
        .visible(useInventoryCrafting::get)
        .build());

    private final Setting<Item> invSlot1 = sgRecipe.add(new ItemSetting.Builder()
        .name("inv-slot-2")
        .description("2x2 Top-Right.")
        .defaultValue(Items.AIR)
        .visible(useInventoryCrafting::get)
        .build());

    private final Setting<Item> invSlot2 = sgRecipe.add(new ItemSetting.Builder()
        .name("inv-slot-3")
        .description("2x2 Bottom-Left.")
        .defaultValue(Items.AIR)
        .visible(useInventoryCrafting::get)
        .build());

    private final Setting<Item> invSlot3 = sgRecipe.add(new ItemSetting.Builder()
        .name("inv-slot-4")
        .description("2x2 Bottom-Right.")
        .defaultValue(Items.BONE)
        .visible(useInventoryCrafting::get)
        .build());

    private final Setting<Integer> craftDelay = sgSpeed.add(new IntSetting.Builder()
        .name("craft-delay")
        .description("Ticks between each craft cycle.")
        .defaultValue(1)
        .min(0).sliderRange(0, 20)
        .build());

    private final Setting<Integer> takeDelay = sgSpeed.add(new IntSetting.Builder()
        .name("take-delay")
        .description("Ticks to wait before taking the result.")
        .defaultValue(1)
        .min(0).sliderRange(0, 10)
        .build());

    private final Setting<Integer> craftsPerTick = sgSpeed.add(new IntSetting.Builder()
        .name("crafts-per-tick")
        .description("Complete craft cycles per tick, higher is faster but riskier.")
        .defaultValue(1)
        .min(1).sliderRange(1, 10)
        .build());

    private enum CraftState {
        OPEN_SCREEN,
        PLACE_INGREDIENTS,
        TAKE_RESULT
    }

    private CraftState craftState = CraftState.OPEN_SCREEN;
    private int tickWaiter = 0;
    private int totalCrafted = 0;
    private String lastGridSignature = "";
    private int sameGridStreak = 0;

    public AutoCraftPlus() {
        super(Orbiter.CATEGORY, "auto-craft-plus",
            "Auto-crafts items at max speed.");
    }

    @Override
    public void onActivate() {
        craftState = CraftState.OPEN_SCREEN;
        tickWaiter = 0;
        totalCrafted = 0;
        lastGridSignature = "";
        sameGridStreak = 0;
        info("AutoCraft+ started.");
    }

    @Override
    public void onDeactivate() {
        info("AutoCraft+ stopped. Crafted " + totalCrafted + " items.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        if (tickWaiter > 0) {
            tickWaiter--;
            return;
        }

        if (maxCrafts.get() > 0 && totalCrafted >= maxCrafts.get()) {
            info("Max crafts reached (" + totalCrafted + "). Stopping.");
            toggle();
            return;
        }

        if (stopWhenFull.get() && getEmptySlots() == 0) {
            info("Inventory full. Stopping.");
            toggle();
            return;
        }

        for (int i = 0; i < craftsPerTick.get(); i++) {
            if (!processCraftCycle()) break;
        }
    }

    private boolean processCraftCycle() {
        switch (craftState) {
            case OPEN_SCREEN -> {
                if (useInventoryCrafting.get()) {
                    if (!(ClientCompat.screen() instanceof InventoryScreen)) {
                        if (openInventoryAutomatically.get()) {
                            ClientCompat.setScreen(new InventoryScreen(mc.player));
                        } else {
                            return false;
                        }
                    }
                } else {
                    if (!(ClientCompat.screen() instanceof CraftingScreen)) {
                        info("Please open a crafting table.");
                        return false;
                    }
                }
                craftState = CraftState.PLACE_INGREDIENTS;
                return true;
            }

            case PLACE_INGREDIENTS -> {
                AbstractContainerScreen<?> screen = craftingScreen();
                if (screen == null) {
                    craftState = CraftState.OPEN_SCREEN;
                    return false;
                }

                int syncId = screen.getMenu().containerId;

                Item[] recipe = getRecipe();
                int gridStart = getCraftingGridStart();
                int gridSize = useInventoryCrafting.get() ? 4 : 9;

                if (!hasMaterials(recipe, gridSize)) {
                    if (stopWhenOutOfMaterials.get()) {
                        info("Out of materials. Stopping.");
                        toggle();
                        return false;
                    }
                    return false;
                }

                for (int i = 0; i < gridSize; i++) {
                    Item needed = recipe[i];
                    if (needed == Items.AIR || needed == null) continue;

                    int craftSlot = gridStart + i;
                    if (craftSlot >= screen.getMenu().slots.size()) continue;
                    Slot slot = screen.getMenu().slots.get(craftSlot);

                    if (!slot.getItem().isEmpty() && slot.getItem().getItem() == needed) continue;

                    int srcSlot = findItemInInventory(screen, needed);
                    if (srcSlot < 0) {
                        if (stopWhenOutOfMaterials.get()) {
                            info("Missing ingredient: " + needed.toString() + ". Stopping.");
                            toggle();
                            return false;
                        }
                        return false;
                    }

                    mc.gameMode.handleContainerInput(syncId, srcSlot, 0, ContainerInput.PICKUP, mc.player);
                    mc.gameMode.handleContainerInput(syncId, craftSlot, 1, ContainerInput.PICKUP, mc.player);

                    if (!mc.player.containerMenu.getCarried().isEmpty()) {
                        mc.gameMode.handleContainerInput(syncId, srcSlot, 0, ContainerInput.PICKUP, mc.player);
                    }
                }

                StringBuilder gridSig = new StringBuilder();
                for (int i = 0; i < gridSize; i++) {
                    Slot gs = screen.getMenu().slots.get(gridStart + i);
                    gridSig.append(gs.getItem().isEmpty() ? "-" : gs.getItem().getItem().toString()).append(';');
                }
                String signature = gridSig.toString();
                if (signature.equals(lastGridSignature)) {
                    sameGridStreak++;
                } else {
                    sameGridStreak = 0;
                    lastGridSignature = signature;
                }
                if (sameGridStreak >= 2) {
                    info("Crafting grid is not accepting ingredients. Stopping.");
                    toggle();
                    return false;
                }

                craftState = CraftState.TAKE_RESULT;
                tickWaiter = takeDelay.get();
                return true;
            }

            case TAKE_RESULT -> {
                AbstractContainerScreen<?> screen = craftingScreen();
                if (screen == null) {
                    craftState = CraftState.OPEN_SCREEN;
                    return false;
                }

                int syncId = screen.getMenu().containerId;
                int resultSlot = getResultSlot();

                if (resultSlot >= screen.getMenu().slots.size()) {
                    craftState = CraftState.PLACE_INGREDIENTS;
                    return false;
                }

                Slot result = screen.getMenu().slots.get(resultSlot);
                if (!result.getItem().isEmpty()) {

                    mc.gameMode.handleContainerInput(syncId, resultSlot, 0, ContainerInput.QUICK_MOVE, mc.player);
                    totalCrafted++;
                    sameGridStreak = 0;
                    lastGridSignature = "";
                }

                if (!mc.player.containerMenu.getCarried().isEmpty()) {

                    for (int i = getPlayerInventoryStart(); i < screen.getMenu().slots.size(); i++) {
                        Slot s = screen.getMenu().slots.get(i);
                        if (s.getItem().isEmpty()) {
                            mc.gameMode.handleContainerInput(syncId, i, 0, ContainerInput.PICKUP, mc.player);
                            break;
                        }
                    }
                }

                craftState = CraftState.PLACE_INGREDIENTS;
                tickWaiter = craftDelay.get();
                return true;
            }

            default -> {
                return false;
            }
        }
    }

    private Item[] getRecipe() {
        if (useInventoryCrafting.get()) {
            return new Item[]{
                invSlot0.get(), invSlot1.get(),
                invSlot2.get(), invSlot3.get()
            };
        }
        return new Item[]{
            slot0.get(), slot1.get(), slot2.get(),
            slot3.get(), slot4.get(), slot5.get(),
            slot6.get(), slot7.get(), slot8.get()
        };
    }

    private AbstractContainerScreen<?> craftingScreen() {
        var screen = ClientCompat.screen();
        if (useInventoryCrafting.get()) {
            return screen instanceof InventoryScreen inventory ? inventory : null;
        }
        return screen instanceof CraftingScreen crafting ? crafting : null;
    }

    private int getCraftingGridStart() {
        return CraftingMenu.RESULT_SLOT + 1;
    }

    private int getResultSlot() {
        return CraftingMenu.RESULT_SLOT;
    }

    private int getPlayerInventoryStart() {
        return useInventoryCrafting.get() ? 9 : CraftingMenu.RESULT_SLOT + 10;
    }

    private boolean hasMaterials(Item[] recipe, int gridSize) {

        java.util.Map<Item, Integer> needed = new java.util.HashMap<>();
        for (int i = 0; i < gridSize; i++) {
            Item item = recipe[i];
            if (item != Items.AIR && item != null) {
                needed.put(item, needed.getOrDefault(item, 0) + 1);
            }
        }

        if (mc.player == null) return false;
        for (var entry : needed.entrySet()) {
            int count = 0;
            for (int i = 0; i < 36; i++) {
                ItemStack stack = mc.player.getInventory().getItem(i);
                if (!stack.isEmpty() && stack.getItem() == entry.getKey()) {
                    count += stack.getCount();
                }
            }
            if (count < entry.getValue()) return false;
        }
        return true;
    }

    private int findItemInInventory(AbstractContainerScreen<?> screen, Item item) {
        int invStart = getPlayerInventoryStart();
        for (int i = invStart; i < screen.getMenu().slots.size(); i++) {
            Slot slot = screen.getMenu().slots.get(i);
            if (!slot.getItem().isEmpty() && slot.getItem().getItem() == item) {
                return i;
            }
        }
        return -1;
    }

    private int getEmptySlots() {
        if (mc.player == null) return 0;
        int empty = 0;
        for (int i = 0; i < 36; i++) {
            if (mc.player.getInventory().getItem(i).isEmpty()) empty++;
        }
        return empty;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        craftState = CraftState.OPEN_SCREEN;
        tickWaiter = 0;
        totalCrafted = 0;
        lastGridSignature = "";
        sameGridStreak = 0;
    }
}
