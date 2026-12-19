package com.automagy.golem;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.automagy.archive.GreaterRequisitionTomeBlockEntity;
import com.automagy.archive.InventariumCoreBlockEntity;
import com.automagy.block.MeldingMirrorBlockEntity;
import com.leclowndu93150.thaumaturge.api.aspect.AspectCapabilities;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aspect.IAspectContainer;
import com.leclowndu93150.thaumaturge.api.aspect.TTAspects;
import com.leclowndu93150.thaumaturge.content.golem.BlockGolemFetter;
import com.leclowndu93150.thaumaturge.content.golem.EntityThaumaturgeGolem;
import com.leclowndu93150.thaumaturge.registry.TTBlocks;
import com.leclowndu93150.thaumaturge.registry.TTGolemTraits;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.automagy.port.ValueInput;
import com.automagy.port.ValueOutput;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

/**
 * The golem's workbench. Up to three 3x3 patterns (one, plus one per fire upgrade) and 27 storage slots holding
 * materials and products alike. While a golem linked to it (golem linking bell) stands within three blocks and no
 * powered golem fetter is under it, the golem works through the patterns: a pattern is crafted when the storage holds
 * its ingredients and less than one craft of its product, so golems taking the products away with seals keep the
 * bench busy. Golems below rank 2 that are not smart only follow patterns that fit 2x2 or use one kind of ingredient.
 * The golem tires with each craft and slows; a jar of fabrico within four blocks refreshes it. What a greater
 * requisition tome had crafted goes straight into the {@link #OUTPUTS} touching the bench, as far as it fits.
 */
public class GolemWorkbenchBlockEntity extends BlockEntity implements com.automagy.port.PreRemove, GolemLinks.Device, MenuProvider {
    public static final int PATTERNS = 3;
    public static final int STORAGE = 27;
    /** Blocks that take what a tome had crafted, when they touch the bench. */
    public static final TagKey<Block> OUTPUTS = TagKey.create(Registries.BLOCK, Automagy.id("workbench_outputs"));
    private static final int WORK = 100;
    private static final int TIRED = 100;
    private static final int FABRICO_RANGE = 4;

    private final Set<UUID> golems = new HashSet<>();
    private final SimpleContainer patterns = new SimpleContainer(PATTERNS * 9) {
        @Override
        public void setChanged() {
            GolemWorkbenchBlockEntity.this.setChanged();
        }
    };
    private final SimpleContainer storage = new SimpleContainer(STORAGE) {
        @Override
        public void setChanged() {
            GolemWorkbenchBlockEntity.this.setChanged();
        }
    };
    private final Map<Direction, ItemStack> upgrades = new EnumMap<>(Direction.class);
    /** Golems an arcane overseer has sent to work here, and the game time each one's errand runs to (not saved). */
    private final Map<UUID, Long> lent = new HashMap<>();
    private final Map<Direction, BlockCapabilityCache<IItemHandler, @Nullable Direction>> outputs = new EnumMap<>(Direction.class);
    private int progress;
    private int fatigue;
    private int next;
    /** Synced to the menu: how many patterns are open. */
    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return openPatterns();
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return 1;
        }
    };

    public GolemWorkbenchBlockEntity(BlockPos pos, BlockState state) {
        super(AMRegistry.GOLEM_WORKBENCH_BE.get(), pos, state);
    }

    public Container storage() {
        return storage;
    }

    @Override
    public Set<UUID> golems() {
        return golems;
    }

    @Override
    public void linksChanged() {
        setChanged();
    }

    // ---- upgrades

    public ItemStack upgrade(Direction side) {
        return upgrades.getOrDefault(side, ItemStack.EMPTY);
    }

    public int count(WorkbenchUpgrade.Effect effect) {
        int n = 0;
        for (ItemStack s : upgrades.values()) {
            WorkbenchUpgrade u = WorkbenchUpgrade.of(s);
            n += u != null && u.effect() == effect ? 1 : 0;
        }
        return n;
    }

    private int sum(WorkbenchUpgrade.Effect effect) {
        int n = 0;
        for (ItemStack s : upgrades.values()) {
            WorkbenchUpgrade u = WorkbenchUpgrade.of(s);
            n += u != null && u.effect() == effect ? u.amount() : 0;
        }
        return n;
    }

    /** Puts one of {@code stack} on {@code side}; false if that side is taken or the bench has its limit of it. */
    public boolean addUpgrade(Direction side, ItemStack stack) {
        WorkbenchUpgrade u = WorkbenchUpgrade.of(stack);
        if (u == null || side.getAxis().isVertical() || !upgrade(side).isEmpty() || count(u.effect()) >= u.effect().limit) {
            return false;
        }
        upgrades.put(side, stack.split(1));
        changedUpgrades();
        return true;
    }

    ItemStack removeUpgrade(Direction side) {
        ItemStack s = upgrades.remove(side);
        if (s == null) {
            return ItemStack.EMPTY;
        }
        changedUpgrades();
        return s;
    }

    private void changedUpgrades() {
        setChanged();
        if (level != null) {
            level.setBlock(worldPosition, GolemWorkbenchBlock.withPlates(getBlockState(), this), 3);
        }
    }

    public int openPatterns() {
        return Math.min(PATTERNS, 1 + count(WorkbenchUpgrade.Effect.PATTERN));
    }

    // ---- work

    public static void serverTick(Level level, BlockPos pos, BlockState state, GolemWorkbenchBlockEntity be) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        if (level.getGameTime() % 20 == 0 && be.fatigue > 0) {
            be.fatigue--;
            be.refresh(server);
        }
        EntityThaumaturgeGolem golem = be.worker(server);
        if (golem == null || be.fettered()) {
            return;
        }
        double pace = 1 + be.sum(WorkbenchUpgrade.Effect.SPEED) / 100.0 * golem.getAttributeValue(Attributes.MOVEMENT_SPEED)
                + be.sum(WorkbenchUpgrade.Effect.STRENGTH) / 100.0 * golem.getAttributeValue(Attributes.ATTACK_DAMAGE);
        pace /= 1 + be.fatigue / (double) TIRED;
        be.progress += Math.max(1, (int) Math.round(pace * 10));
        if (be.progress < WORK * 10) {
            return;
        }
        be.progress = 0;
        if (be.craftOne(server, golem, true)) {
            golem.swingArm();
            be.fatigue += be.fatigueCost();
            be.setChanged();
        }
    }

    private int fatigueCost() {
        int cost = 10 + 5 * count(WorkbenchUpgrade.Effect.SPEED) + 15 * count(WorkbenchUpgrade.Effect.PLACEHOLDER)
                - sum(WorkbenchUpgrade.Effect.ENDURANCE) - 3 * count(WorkbenchUpgrade.Effect.STRENGTH);
        return Math.max(1, cost);
    }

    /** A linked golem, or one an overseer sent, alive, within three blocks. */
    @Nullable EntityThaumaturgeGolem worker(ServerLevel level) {
        long now = level.getGameTime();
        for (Map.Entry<UUID, Long> e : lent.entrySet()) {
            if (e.getValue() >= now && level.getEntity(e.getKey()) instanceof EntityThaumaturgeGolem g && g.isAlive()
                    && g.position().closerThan(worldPosition.getCenter(), 3.5)) {
                return g;
            }
        }
        for (UUID id : golems) {
            Entity e = level.getEntity(id);
            if (e instanceof EntityThaumaturgeGolem g && g.isAlive() && g.position().closerThan(worldPosition.getCenter(), 3.5)
                    && GolemLinks.linked(g, level, this, worldPosition)) {
                return g;
            }
        }
        return null;
    }

    boolean fettered() {
        BlockState below = level.getBlockState(worldPosition.below());
        return below.is(TTBlocks.GOLEM_FETTER.get()) && below.getValue(BlockGolemFetter.POWERED);
    }

    /** Drinks one fabrico from a container nearby to take tiredness away. */
    private void refresh(ServerLevel level) {
        if (fatigue < TIRED / 2) {
            return;
        }
        Holder<IAspect> fabrico = level.registryAccess().lookupOrThrow(IAspect.REGISTRY_KEY).getOrThrow(TTAspects.FABRICO);
        for (BlockPos p : BlockPos.betweenClosed(worldPosition.offset(-FABRICO_RANGE, -FABRICO_RANGE, -FABRICO_RANGE),
                worldPosition.offset(FABRICO_RANGE, FABRICO_RANGE, FABRICO_RANGE))) {
            if (p.equals(worldPosition) || !level.isLoaded(p)) {
                continue;
            }
            IAspectContainer c = level.getCapability(AspectCapabilities.CONTAINER, p, null);
            if (c != null && c.amountOf(fabrico) > 0 && c.drain(fabrico, 1)) {
                BlockEntity be = level.getBlockEntity(p);
                if (be != null) {
                    be.setChanged();
                }
                fatigue = Math.max(0, fatigue - TIRED / 2);
                return;
            }
        }
    }

    // ---- the arcane overseer

    /** Whether this golem could craft something here now. */
    public boolean hasWorkFor(ServerLevel level, EntityThaumaturgeGolem golem) {
        return !fettered() && craftOne(level, golem, false);
    }

    /** No golem at the bench and none on its way. */
    public boolean wantsHelp(ServerLevel level) {
        long now = level.getGameTime();
        return !fettered() && lent.values().stream().noneMatch(t -> t >= now) && worker(level) == null;
    }

    /** An overseer sends this golem here until {@code until} (game time); it is renewed while the work lasts. */
    public void lend(UUID golem, long until) {
        lent.put(golem, until);
    }

    public void unlend(UUID golem) {
        lent.remove(golem);
    }

    public Container patterns() {
        return patterns;
    }

    /** One grid a greater requisition tome wants crafted {@code crafts} more times; each craft makes {@code count}. */
    public static final class TomeJob {
        final List<ItemStack> grid;
        int crafts;
        final int order;
        final int count;
        final boolean product;
        final Item expected;
        final @Nullable String recipeId;

        public TomeJob(List<ItemStack> grid, int crafts, int order, int count, boolean product, Item expected, @Nullable String recipeId) {
            this.grid = grid;
            this.crafts = crafts;
            this.order = order;
            this.count = count;
            this.product = product;
            this.expected = expected;
            this.recipeId = recipeId;
        }

        public int crafts() {
            return crafts;
        }
    }

    /** The tomes' jobs, replaced each time a tome plans; not saved. */
    private final Map<BlockPos, List<TomeJob>> tomeJobs = new HashMap<>();

    /** For each tome, how many of its products its own other jobs still use; not saved. */
    private final Map<BlockPos, Map<Item, Integer>> tomeKeep = new HashMap<>();

    /** A job being crafted: its tome, and what that tome's other jobs need kept. */
    private record Work(TomeJob job, GreaterRequisitionTomeBlockEntity tome, Map<Item, Integer> keep) {
        @Nullable InventariumCoreBlockEntity core() {
            return tome.core();
        }
    }

    /** How many of a product went into the block at a position. */
    private record Sent(BlockPos pos, int count) {
    }

    public void setTomeJobs(BlockPos tome, List<TomeJob> jobs) {
        setTomeJobs(tome, jobs, Map.of());
    }

    public void setTomeJobs(BlockPos tome, List<TomeJob> jobs, Map<Item, Integer> keep) {
        tomeKeep.remove(tome);
        if (!keep.isEmpty()) {
            tomeKeep.put(tome.immutable(), new HashMap<>(keep));
        }
        if (jobs.isEmpty()) {
            tomeJobs.remove(tome);
        } else {
            tomeJobs.put(tome.immutable(), new ArrayList<>(jobs));
        }
    }

    public List<TomeJob> tomeJobs(BlockPos tome) {
        return tomeJobs.getOrDefault(tome, List.of());
    }

    /** How many of each item the storage holds, components ignored. */
    public Map<Item, Integer> held() {
        Map<Item, Integer> out = new HashMap<>();
        for (int i = 0; i < STORAGE; i++) {
            ItemStack s = storage.getItem(i);
            if (!s.isEmpty()) {
                out.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }
        return out;
    }

    /** Crafts one tome job whose ingredients are here, in the order the tome planned them. Jobs of unloaded tomes wait. */
    public boolean tomeCraft(ServerLevel level, boolean commit) {
        for (var e : tomeJobs.entrySet()) {
            if (!level.isLoaded(e.getKey()) || !(level.getBlockEntity(e.getKey()) instanceof GreaterRequisitionTomeBlockEntity tome)
                    || !worldPosition.equals(tome.benchPos())) {
                continue;
            }
            Map<Item, Integer> keep = tomeKeep.getOrDefault(e.getKey(), Map.of());
            for (TomeJob j : e.getValue()) {
                if (j.crafts > 0 && (j.order < 0 || tome.hasOrder(j.order)) && tryCraft(level, j.grid, commit, new Work(j, tome, keep))) {
                    if (commit) {
                        j.crafts--;
                        tome.crafted(j.order, j.count);
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private boolean craftOne(ServerLevel level, EntityThaumaturgeGolem golem, boolean commit) {
        boolean advanced = golem.properties().rank() >= 2 || golem.properties().hasTrait(TTGolemTraits.SMART.get());
        return patternCraft(level, advanced, commit) || tomeCraft(level, commit);
    }

    /** Crafts one of the patterns set by hand; its product always stays on the bench. */
    public boolean patternCraft(ServerLevel level, boolean advanced, boolean commit) {
        int open = openPatterns();
        for (int k = 0; k < open; k++) {
            int p = (next + k) % open;
            List<ItemStack> pattern = pattern(p);
            if (pattern.stream().allMatch(ItemStack::isEmpty) || !advanced && !simple(pattern)) {
                continue;
            }
            for (List<ItemStack> grid : variants(pattern)) {
                if (tryCraft(level, grid, commit, null)) {
                    if (commit) {
                        next = (p + 1) % open;
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private List<ItemStack> pattern(int p) {
        List<ItemStack> list = new ArrayList<>(9);
        for (int i = 0; i < 9; i++) {
            list.add(patterns.getItem(p * 9 + i));
        }
        return list;
    }

    /** Fits a 2x2 square, or uses one kind of ingredient. */
    private static boolean simple(List<ItemStack> pattern) {
        int minR = 3, maxR = -1, minC = 3, maxC = -1;
        ItemStack kind = ItemStack.EMPTY;
        boolean oneKind = true;
        for (int i = 0; i < 9; i++) {
            ItemStack s = pattern.get(i);
            if (s.isEmpty()) {
                continue;
            }
            minR = Math.min(minR, i / 3);
            maxR = Math.max(maxR, i / 3);
            minC = Math.min(minC, i % 3);
            maxC = Math.max(maxC, i % 3);
            if (kind.isEmpty()) {
                kind = s;
            } else if (!ItemStack.isSameItemSameComponents(kind, s)) {
                oneKind = false;
            }
        }
        return oneKind || maxR - minR < 2 && maxC - minC < 2;
    }

    /** The pattern as written; with the placeholder upgrade, also with each other stored item in the placeholder's place. */
    private List<List<ItemStack>> variants(List<ItemStack> pattern) {
        ItemStack holder = storage.getItem(0);
        if (count(WorkbenchUpgrade.Effect.PLACEHOLDER) == 0 || holder.isEmpty()
                || pattern.stream().noneMatch(s -> ItemStack.isSameItemSameComponents(s, holder))) {
            return List.of(pattern);
        }
        List<List<ItemStack>> out = new ArrayList<>();
        List<ItemStack> seen = new ArrayList<>();
        for (int i = 1; i < STORAGE; i++) {
            ItemStack s = storage.getItem(i);
            if (s.isEmpty() || ItemStack.isSameItemSameComponents(s, holder)
                    || seen.stream().anyMatch(t -> ItemStack.isSameItemSameComponents(t, s))) {
                continue;
            }
            seen.add(s);
            List<ItemStack> grid = new ArrayList<>(9);
            for (ItemStack p : pattern) {
                grid.add(ItemStack.isSameItemSameComponents(p, holder) ? s.copyWithCount(1) : p);
            }
            out.add(grid);
        }
        return out;
    }

    /** {@code work}: a tome's job, made whatever the storage already holds of the product; null for a pattern. */
    private boolean tryCraft(ServerLevel level, List<ItemStack> grid, boolean commit, @Nullable Work work) {
        CraftingInput input = CraftingInput.of(3, 3, grid.stream().map(s -> s.copyWithCount(1)).toList());
        var recipes = level.getRecipeManager();
        CraftingRecipe recipe;
        if (work != null && work.job().recipeId != null) {
            var key = net.minecraft.resources.ResourceLocation.parse(work.job().recipeId);
            var holder = recipes.byKey(key).orElse(null);
            if (holder == null || !(holder.value() instanceof CraftingRecipe crafting) || !crafting.matches(input, level)) {
                return false;
            }
            recipe = crafting;
        } else {
            recipe = recipes.getRecipeFor(RecipeType.CRAFTING, input, level).map(RecipeHolder::value).orElse(null);
        }
        if (recipe == null) {
            return false;
        }
        ItemStack result = recipe.assemble(input, level.registryAccess());
        if (result.isEmpty()) {
            return false;
        }
        if (work == null ? held(result) >= result.getCount()
                : result.getCount() != work.job().count
                    || !ItemStack.isSameItemSameComponents(result, new ItemStack(work.job().expected))) {
            return false;
        }
        int first = count(WorkbenchUpgrade.Effect.PLACEHOLDER) > 0 ? 1 : 0;
        List<ItemStack> need = new ArrayList<>();
        for (ItemStack s : grid) {
            if (!s.isEmpty()) {
                need.add(s);
            }
        }
        SimpleContainer trial = copy(storage);
        for (ItemStack s : need) {
            if (!take(trial, s, first)) {
                return false;
            }
        }
        NonNullList<ItemStack> rest = recipe.getRemainingItems(input);
        int going = work == null ? 0 : going(work, result);
        if (going > 0 && !commit && copy(trial).addItem(result.copy()).isEmpty()) {
            return true;
        }
        List<ItemStack> thrown = new ArrayList<>();
        List<Sent> sent = going > 0 ? send(level, result.copyWithCount(going), work, true) : List.of();
        int stay = result.getCount() - sent.stream().mapToInt(Sent::count).sum();
        if (stay > 0 && !trial.addItem(result.copyWithCount(stay)).isEmpty()) {
            return false;
        }
        boolean tidy = count(WorkbenchUpgrade.Effect.TIDY) > 0;
        for (ItemStack r : rest) {
            if (r.isEmpty()) {
                continue;
            }
            ItemStack left = tidy ? trial.addItem(r.copy()) : r.copy();
            if (!left.isEmpty()) {
                thrown.add(left);
            }
        }
        if (!commit) {
            return true;
        }
        for (int i = 0; i < STORAGE; i++) {
            storage.setItem(i, trial.getItem(i));
        }
        if (!sent.isEmpty()) {
            int planned = result.getCount() - stay;
            sent = send(level, result.copyWithCount(planned), work, false);
            int refused = planned - sent.stream().mapToInt(Sent::count).sum();
            if (refused > 0) {
                // a neighbor took less than it said it would
                ItemStack over = storage.addItem(result.copyWithCount(refused));
                stay += refused - over.getCount();
                if (!over.isEmpty()) {
                    thrown.add(over);
                }
            }
        }
        if (work != null) {
            settle(work, result, sent, stay);
        }
        for (ItemStack t : thrown) {
            ItemEntity e = new ItemEntity(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.1, worldPosition.getZ() + 0.5, t);
            e.setDeltaMovement(level.getRandom().nextGaussian() * 0.05, 0.3, level.getRandom().nextGaussian() * 0.05);
            level.addFreshEntity(e);
        }
        return true;
    }

    /** How many of this craft's product may leave the bench: none of a part, and not what the tome's other jobs use. */
    private static int going(Work work, ItemStack result) {
        if (!work.job().product || work.core() == null) {
            return 0;
        }
        return Math.max(0, result.getCount() - work.keep().getOrDefault(result.getItem(), 0));
    }

    /**
     * Whether the product may go out there. An order's may always; a stock line's only where the Inventarium will count
     * it, or the line would be crafted over and over.
     */
    private static boolean allowed(ServerLevel level, BlockPos pos, ItemStack stack, Work work) {
        if (work.job().order >= 0) {
            return true;
        }
        InventariumCoreBlockEntity core = work.core();
        if (core == null || !stack.getComponentsPatch().isEmpty()) {
            return false;
        }
        return level.getBlockEntity(pos) instanceof MeldingMirrorBlockEntity ? core.expectsThroughMirror(stack.getItem())
                : core.reads(pos);
    }

    /** Puts the stack into the blocks of {@link #OUTPUTS} touching the bench, one side after the other. */
    private List<Sent> send(ServerLevel level, ItemStack stack, Work work, boolean simulate) {
        List<Sent> out = new ArrayList<>();
        int left = stack.getCount();
        for (Direction d : Direction.values()) {
            BlockPos pos = worldPosition.relative(d);
            if (left <= 0) {
                break;
            }
            if (!level.isLoaded(pos) || !level.getBlockState(pos).is(OUTPUTS) || !allowed(level, pos, stack, work)) {
                continue;
            }
            IItemHandler h = outputs.computeIfAbsent(d, k -> BlockCapabilityCache.create(Capabilities.ItemHandler.BLOCK, level, pos,
                    k.getOpposite(), () -> !isRemoved(), () -> {
                    })).getCapability();
            int in = h == null ? 0 : left - ItemHandlerHelper.insertItemStacked(h, stack.copyWithCount(left), simulate).getCount();
            if (in > 0) {
                out.add(new Sent(pos, in));
                left -= in;
            }
        }
        return out;
    }

    /** After a tome craft: what stayed is off the amount to keep, and the Inventarium is told what it will find. */
    private void settle(Work work, ItemStack result, List<Sent> sent, int stay) {
        Integer keep = work.keep().get(result.getItem());
        if (keep != null && work.job().product) {
            work.keep().put(result.getItem(), Math.max(0, keep - stay));
        }
        InventariumCoreBlockEntity core = work.core();
        if (core == null || !result.getComponentsPatch().isEmpty()) {
            return;
        }
        for (Sent s : sent) {
            if (level.getBlockEntity(s.pos()) instanceof MeldingMirrorBlockEntity) {
                core.sentThroughMirror(result.getItem(), s.count());
            } else if (core.reads(s.pos())) {
                core.sentToChest(s.pos(), result.getItem(), s.count());
            }
        }
    }

    private int held(ItemStack product) {
        int n = 0;
        for (int i = 0; i < STORAGE; i++) {
            ItemStack s = storage.getItem(i);
            n += ItemStack.isSameItemSameComponents(s, product) ? s.getCount() : 0;
        }
        return n;
    }

    private static SimpleContainer copy(SimpleContainer from) {
        SimpleContainer c = new SimpleContainer(STORAGE);
        for (int i = 0; i < STORAGE; i++) {
            c.setItem(i, from.getItem(i).copy());
        }
        return c;
    }

    private static boolean take(SimpleContainer from, ItemStack what, int first) {
        for (int i = first; i < from.getContainerSize(); i++) {
            ItemStack s = from.getItem(i);
            if (ItemStack.isSameItemSameComponents(s, what)) {
                s.shrink(1);
                return true;
            }
        }
        return false;
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        outputs.clear();
    }

    // ---- menu, drops, saving

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new GolemWorkbenchMenu(id, inv, patterns, storage, data, worldPosition);
    }

    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null) {
            Containers.dropContents(level, pos, storage);
            for (ItemStack s : upgrades.values()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, s);
            }
        }
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueInput in = ValueInput.of(tag$, reg$);
        super.loadAdditional(in.tag(), in.registries());
        golems.clear();
        in.read("golems", UUIDUtil.CODEC.listOf()).ifPresent(golems::addAll);
        readList(in, "patterns", patterns);
        readList(in, "storage", storage);
        upgrades.clear();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            in.read("upgrade_" + d.getSerializedName(), ItemStack.CODEC).ifPresent(s -> upgrades.put(d, s));
        }
        progress = in.getIntOr("progress", 0);
        fatigue = in.getIntOr("fatigue", 0);
        next = in.getIntOr("next", 0);
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag$, net.minecraft.core.HolderLookup.Provider reg$) {
        ValueOutput out = ValueOutput.of(tag$, reg$);
        super.saveAdditional(out.tag(), out.registries());
        out.store("golems", UUIDUtil.CODEC.listOf(), List.copyOf(golems));
        writeList(out, "patterns", patterns);
        writeList(out, "storage", storage);
        upgrades.forEach((d, s) -> out.store("upgrade_" + d.getSerializedName(), ItemStack.CODEC, s));
        out.putInt("progress", progress);
        out.putInt("fatigue", fatigue);
        out.putInt("next", next);
    }

    private static void readList(ValueInput in, String key, SimpleContainer into) {
        List<ItemStack> list = in.read(key, ItemStack.OPTIONAL_CODEC.listOf()).orElse(List.of());
        for (int i = 0; i < into.getContainerSize(); i++) {
            into.setItem(i, i < list.size() ? list.get(i) : ItemStack.EMPTY);
        }
    }

    private static void writeList(ValueOutput out, String key, SimpleContainer from) {
        List<ItemStack> list = new ArrayList<>(from.getContainerSize());
        for (int i = 0; i < from.getContainerSize(); i++) {
            list.add(from.getItem(i));
        }
        out.store(key, ItemStack.OPTIONAL_CODEC.listOf(), list);
    }
}
