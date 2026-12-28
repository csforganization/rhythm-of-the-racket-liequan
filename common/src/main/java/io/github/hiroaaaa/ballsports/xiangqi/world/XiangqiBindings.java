package io.github.hiroaaaa.ballsports.xiangqi.world;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.core.UUIDUtil;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Dimension-scoped persistent maid seat bindings for Xiangqi tables (Stage-2 TLM bridge ready).
 */
public final class XiangqiBindings extends SavedData {

    private static final SavedDataType<XiangqiBindings> TYPE = new SavedDataType<>(
            BallSportsMod.id("xiangqi_seats"), XiangqiBindings::new,
            CompoundTag.CODEC.xmap(XiangqiBindings::read, XiangqiBindings::save), null);
    private final Map<BlockPos, UUID[]> tables = new HashMap<BlockPos, UUID[]>();
    private final Map<UUID, BlockPos> index = new HashMap<UUID, BlockPos>();
    private final Map<UUID, UUID> keepers = new HashMap<UUID, UUID>();

    public static XiangqiBindings get(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(TYPE);
    }

    public boolean mayRelease(UUID maidId, UUID playerId) {
        return playerId != null && playerId.equals(keepers.get(maidId));
    }

    public boolean bind(BlockPos pos, int seat, UUID maidId, UUID keeper) {
        if (pos == null || maidId == null || seat < 0 || seat >= 2) {
            return false;
        }
        UUID[] seats = tables.get(pos);
        if (seats == null) {
            seats = new UUID[2];
            tables.put(pos, seats);
        }
        if (seats[seat] != null && !maidId.equals(seats[seat])) {
            return false;
        }
        BlockPos old = index.get(maidId);
        if (old != null && !old.equals(pos)) {
            remove(old, maidId);
        }
        for (int i = 0; i < 2; i++) {
            if (maidId.equals(seats[i])) {
                seats[i] = null;
            }
        }
        seats[seat] = maidId;
        index.put(maidId, pos);
        keepers.put(maidId, keeper);
        setDirty();
        return true;
    }

    public void remove(BlockPos pos, UUID maidId) {
        UUID[] seats = tables.get(pos);
        if (seats != null) {
            for (int i = 0; i < 2; i++) {
                if (maidId.equals(seats[i])) {
                    seats[i] = null;
                }
            }
            if (seats[0] == null && seats[1] == null) {
                tables.remove(pos);
            }
        }
        if (index.remove(maidId, pos)) {
            keepers.remove(maidId);
        }
        setDirty();
    }

    public void swapSeats(BlockPos pos, int a, int b) {
        if (a == b || a < 0 || a >= 2 || b < 0 || b >= 2) {
            return;
        }
        UUID[] seats = tables.get(pos);
        if (seats == null) {
            return;
        }
        UUID t = seats[a];
        seats[a] = seats[b];
        seats[b] = t;
        setDirty();
    }

    public boolean refresh(BlockPos pos, UUID[] maids) {
        UUID[] saved = tables.get(pos);
        boolean changed = false;
        if (saved != null) {
            for (int i = 0; i < 2; i++) {
                if (saved[i] != null && maids[i] == null) {
                    maids[i] = saved[i];
                    changed = true;
                }
            }
        }
        return changed;
    }

    public static XiangqiTableBlockEntity find(ServerLevel world, UUID maidId) {
        if (world == null || maidId == null) {
            return null;
        }
        BlockPos pos = get(world).index.get(maidId);
        if (pos == null || !world.hasChunkAt(pos)) {
            return null;
        }
        net.minecraft.world.level.block.entity.BlockEntity be = world.getBlockEntity(pos);
        return be instanceof XiangqiTableBlockEntity ? (XiangqiTableBlockEntity) be : null;
    }

    public static void died(ServerLevel world, UUID maidId) {
        XiangqiTableBlockEntity table = find(world, maidId);
        if (table != null) {
            int seat = table.seatOf(maidId);
            if (seat >= 0 && table.isMaidSeat(seat)) {
                table.unbindMaid(seat);
            }
        }
    }

    public void clearTable(BlockPos pos) {
        UUID[] seats = tables.remove(pos);
        if (seats != null) {
            for (UUID id : seats) {
                if (id != null) {
                    index.remove(id);
                    keepers.remove(id);
                }
            }
            setDirty();
        }
    }

    private CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (Map.Entry<BlockPos, UUID[]> e : tables.entrySet()) {
            CompoundTag item = new CompoundTag();
            item.putInt("x", e.getKey().getX());
            item.putInt("y", e.getKey().getY());
            item.putInt("z", e.getKey().getZ());
            UUID[] seats = e.getValue();
            for (int i = 0; i < 2; i++) {
                if (seats[i] != null) {
                    item.store("s" + i, UUIDUtil.CODEC, seats[i]);
                    UUID keeper = keepers.get(seats[i]);
                    if (keeper != null) {
                        item.store("k" + i, UUIDUtil.CODEC, keeper);
                    }
                }
            }
            list.add(item);
        }
        tag.put("tables", list);
        return tag;
    }

    private static XiangqiBindings read(CompoundTag tag) {
        XiangqiBindings state = new XiangqiBindings();
        ListTag list = tag.getListOrEmpty("tables");
        for (int i = 0; i < list.size(); i++) {
            CompoundTag item = list.getCompoundOrEmpty(i);
            BlockPos pos = new BlockPos(item.getIntOr("x", 0), item.getIntOr("y", 0), item.getIntOr("z", 0));
            UUID[] seats = new UUID[2];
            boolean any = false;
            for (int s = 0; s < 2; s++) {
                if (item.read("s" + s, UUIDUtil.CODEC).isPresent()) {
                    UUID id = item.read("s" + s, UUIDUtil.CODEC).orElse(null);
                    seats[s] = id;
                    state.index.put(id, pos);
                    if (item.read("k" + s, UUIDUtil.CODEC).isPresent()) {
                        state.keepers.put(id, item.read("k" + s, UUIDUtil.CODEC).orElse(null));
                    }
                    any = true;
                }
            }
            if (any) {
                state.tables.put(pos, seats);
            }
        }
        return state;
    }
}
