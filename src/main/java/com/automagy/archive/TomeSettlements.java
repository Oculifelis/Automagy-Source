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
import net.neoforged.neoforge.transfer.item.ItemResource;
import com.automagy.Automagy;
import net.minecraft.world.level.saveddata.SavedDataType;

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
    private static final SavedDataType<TomeSettlements> TYPE =
            new SavedDataType<>(Automagy.id("tome_settlements"), TomeSettlements::new, CODEC);

    static TomeSettlements of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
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
