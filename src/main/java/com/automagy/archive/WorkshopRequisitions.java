package com.automagy.archive;

import java.util.List;
import java.util.Map;
import com.automagy.AMRegistry;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;

/** A physically paired station can quote and confirm one normal, single-stack Tome order. */
public final class WorkshopRequisitions {
    private WorkshopRequisitions() {}
    public record Offer(ItemStack stack, int available, int outstanding) {}
    public record Quote(BlockPos tome, BlockPos destination, float vis, List<Offer> offers) {}

    private static RequisitionTomeBlockEntity tome(ServerPlayer player, BlockPos station) {
        var level = player.level();
        var pos = station.above();
        if (!level.isLoaded(pos) || !level.getBlockState(pos).is(AMRegistry.REQUISITION_TOME.get())
                || player.distanceToSqr(pos.getX()+0.5,pos.getY()+0.5,pos.getZ()+0.5) > 64
                || !level.mayInteract(player,pos)) return null;
        return level.getBlockEntity(pos) instanceof RequisitionTomeBlockEntity tome ? tome : null;
    }

    private static GolemTaskmasterBlockEntity firstMaster(RequisitionTomeBlockEntity tome) {
        var core = tome.core();
        if (core == null || !core.counted() || core.disperser() != null && tome.outputMirror() != null) return null;
        for (var pos : core.nodes(InventariumCoreBlockEntity.Kind.TASKMASTER)) {
            if (tome.getLevel().isLoaded(pos) && tome.getLevel().getBlockEntity(pos) instanceof GolemTaskmasterBlockEntity master
                    && master.core() == core) return master;
        }
        return null;
    }

    public static Quote quote(ServerPlayer player, BlockPos station) {
        var tome = tome(player, station);
        var master = tome == null ? null : firstMaster(tome);
        if (master == null) return null;
        var facing = master.getBlockState().getValue(GolemTaskmasterBlock.FACING);
        var destination = master.getBlockPos().relative(facing.getOpposite());
        if (!tome.getLevel().isLoaded(destination)
                || tome.getLevel().getCapability(Capabilities.Item.BLOCK, destination, facing) == null) return null;
        var stock = tome.core().totals();
        var keys = new java.util.HashSet<>(stock.keySet());
        keys.addAll(tome.onOrder().keySet());
        var offers = keys.stream().map(key -> new Offer(key.toStack(1), stock.getOrDefault(key, 0),
                tome.onOrder().getOrDefault(key, 0))).toList();
        return new Quote(tome.getBlockPos(), destination, TomeOrderCost.of(tome.getBlockState()).vis(), offers);
    }

    /** Revalidate the preview before charging vis. Outstanding orders share the Tome's persisted queue. */
    public static Component confirm(ServerPlayer player, BlockPos station, Quote previous, ItemStack kind, int shortage, int count) {
        var now = quote(player, station);
        if (now == null || !now.destination.equals(previous.destination) || now.vis != previous.vis)
            return Component.translatable("automagia.workshop.changed");
        for (var offer : now.offers) {
            if (!ItemStack.isSameItemSameComponents(offer.stack, kind)) continue;
            int remaining = Math.min(offer.available - offer.outstanding, shortage - offer.outstanding);
            if (count <= 0 || count > Math.min(remaining, kind.getMaxStackSize())) break;
            return tome(player,station).order(Map.of(ItemResource.of(kind), count));
        }
        return Component.translatable("automagia.workshop.changed");
    }
}
