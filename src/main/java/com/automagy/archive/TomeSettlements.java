package com.automagy.archive;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import com.automagy.port.ItemResource;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;

/** Settlements owed to tomes whose chunks were unloaded when the taskmaster finished. */
final class TomeSettlements extends SavedData {
    record Receipt(BlockPos pos, Optional<UUID> tome, ItemResource item, int count) {
        static final Codec<Receipt> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Receipt::pos),
                UUIDUtil.CODEC.optionalFieldOf("tome").forGetter(Receipt::tome),
                ItemResource.CODEC.fieldOf("item").forGetter(Receipt::item),
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("count").forGetter(Receipt::count)
        ).apply(i, Receipt::new));
    }

    private static final Codec<TomeSettlements> CODEC = Receipt.CODEC.listOf().xmap(TomeSettlements::new,
            data -> data.pending.values().stream().flatMap(List::stream).toList());
    private static final String NAME = "automagia_tome_settlements";
    private static final Factory<TomeSettlements> FACTORY = new Factory<>(TomeSettlements::new, (tag, registries) ->
            CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get("pending"))
                    .result().orElseGet(TomeSettlements::new));

    static TomeSettlements of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("pending", CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), this).getOrThrow());
        return tag;
    }

    private final Map<BlockPos, List<Receipt>> pending = new HashMap<>();

    private TomeSettlements() {}

    private TomeSettlements(List<Receipt> receipts) {
        receipts.forEach(this::remember);
    }

    private void remember(Receipt receipt) {
        pending.computeIfAbsent(receipt.pos(), ignored -> new ArrayList<>()).add(receipt);
    }

    void defer(Receipt receipt) {
        remember(receipt);
        setDirty();
    }

    List<Receipt> take(BlockPos pos) {
        List<Receipt> receipts = pending.remove(pos);
        if (receipts == null) {
            return List.of();
        }
        setDirty();
        return receipts;
    }
}
