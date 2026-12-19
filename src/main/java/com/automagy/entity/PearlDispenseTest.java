package com.automagy.entity;

import com.automagy.AMRegistry;
import com.automagy.Automagy;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.ProjectileDispenseBehavior;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Exercises actual projectile creation, impacts and the registered dispenser behaviours. */
public final class PearlDispenseTest {
    private PearlDispenseTest() {}

    public static void run(MinecraftServer server) {
        ServerLevel level = server.overworld();
        // beside the world spawn, whose chunks stay loaded, so the entities placed here can be found again
        BlockPos spawn = level.getSharedSpawnPos();
        Vec3 origin = new Vec3(spawn.getX() + 0.5, 242, spawn.getZ() + 0.5);
        Vec3 landing = origin.add(6, 0, 0);
        AABB area = new AABB(origin, landing).inflate(5);
        level.getChunk(BlockPos.containing(origin));
        var existing = new java.util.HashSet<UUID>();
        for (var entity : level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, area.inflate(30))) existing.add(entity.getUUID());
        try {
            for (var entry : new net.minecraft.world.item.Item[] {AMRegistry.AVARICE_PEARL.get(), AMRegistry.MISERS_PEARL.get()}) {
                boolean registered = DispenserBlock.DISPENSER_REGISTRY.get(entry) instanceof ProjectileDispenseBehavior;
                boolean wanted = com.automagy.AMConfig.on(com.automagy.AMConfig.PEARL_DISPENSERS);
                check("projectile dispenser " + (wanted ? "registered" : "left off by the pearlDispensers switch") + " for " + entry, registered == wanted);
                ItemStack input = new ItemStack(entry, 3);
                input.set(DataComponents.CUSTOM_NAME, Component.literal("Pearl check"));
                var projectile = ((ProjectileItem) entry).asProjectile(level, origin, input, Direction.EAST);
                var pearl = (AvaricePearlEntity) projectile;
                check("dispenser pearl keeps item data and one item", input.getCount() == 3 && pearl.getItem().getCount() == 1
                        && ItemStack.isSameItemSameComponents(input, pearl.getItem()));
                pearl.setPos(landing);
                level.addFreshEntity(pearl);
                var drop = new ItemEntity(level, landing.x, landing.y, landing.z, new ItemStack(Items.DIAMOND));
                level.addFreshEntity(drop);
                pearl.onHit(new BlockHitResult(landing, Direction.UP, BlockPos.containing(landing), false));
                if (entry == AMRegistry.AVARICE_PEARL.get()) {
                    check("dispenser avarice pearl returns loose items to its origin", drop.position().distanceToSqr(origin.add(0, 0.25, 0)) < 0.001
                            && drop.getDeltaMovement().lengthSqr() == 0);
                } else {
                    check("dispenser miser pearl keeps its landing behaviour", drop.position().distanceToSqr(landing) < 0.001);
                }
                drop.discard();
            }
            var player = FakePlayerFactory.get(level, new GameProfile(UUID.fromString("a00df09a-6f0c-4f8c-92cf-95ed386b34cf"), "PearlImpactCheck"));
            player.setPos(origin.x + 29.5, 242, origin.z - 0.5);
            var pearl = new SeededPearl(level, landing);
            pearl.setOwner(player);
            pearl.seed();
            level.addFreshEntity(pearl);
            for (int i = 0; i < 5; i++) level.addFreshEntity(new ItemEntity(level, landing.x, landing.y, landing.z, new ItemStack(Items.DIAMOND, 64)));
            int before = level.getEntitiesOfClass(EnderMan.class, area).size();
            pearl.onHit(new BlockHitResult(landing, Direction.UP, BlockPos.containing(landing), false));
            check("shattering a pearl can draw an enderman", level.getEntitiesOfClass(EnderMan.class, area).size() == before + 1
                    && player.getInventory().countItem(AMRegistry.SHATTERED_AVARICE_PEARL.get()) > 0);
            player.getInventory().clearContent();
        } catch (Exception ex) {
            Automagy.LOG.error("SELFTEST FAIL dispenser pearl checks crashed", ex);
        } finally {
            for (var entity : level.getEntitiesOfClass(ItemEntity.class, area.inflate(30))) if (!existing.contains(entity.getUUID())) entity.discard();
            for (var entity : level.getEntitiesOfClass(EnderMan.class, area)) if (!existing.contains(entity.getUUID())) entity.discard();
            for (var entity : level.getEntitiesOfClass(AvaricePearlEntity.class, area)) if (!existing.contains(entity.getUUID())) entity.discard();
        }
    }

    private static final class SeededPearl extends AvaricePearlEntity {
        SeededPearl(ServerLevel level, Vec3 pos) { super(level, pos.x, pos.y, pos.z, new ItemStack(AMRegistry.AVARICE_PEARL.get())); }
        void seed() { random.setSeed(1L); }
    }

    private static void check(String name, boolean ok) {
        Automagy.LOG.info("SELFTEST {} {}", ok ? "PASS" : "FAIL", name);
    }
}
