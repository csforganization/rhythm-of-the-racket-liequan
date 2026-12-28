package io.github.hiroaaaa.ballsports.card;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.core.UUIDUtil;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.saveddata.SavedData;

/** Dimension-owned seat records outlive the table chunk, maid brain and individual rounds. */
public final class CardBindings extends SavedData {
    private static final SavedDataType<CardBindings> TYPE = new SavedDataType<>(
            BallSportsMod.id("card_seats"), CardBindings::new,
            CompoundTag.CODEC.xmap(CardBindings::read, CardBindings::save), null);
    private final Map<BlockPos,UUID[]> tables=new HashMap<>();
    private final Map<UUID,BlockPos> index=new HashMap<>();
    private final Map<UUID,UUID> keepers=new HashMap<>();

    private final Map<UUID,long[]> limits=new HashMap<>();

    // Stored on the overworld clock so changing tables, dimensions or time of day cannot reset it.
    int reward(UUID id,long now,int wanted,boolean eligible) {
        long[] window=limits.computeIfAbsent(id,k->new long[]{now,0,0});
        if (now-window[0]>=24000) {
            window[0]=now;
            window[1]=0;
        }
        if (!eligible || now<window[2] || wanted<=0) return 0;
        int paid=Math.min(wanted,64-(int)window[1]);
        window[1]+=paid;
        window[2]=now+1200;
        setDirty();
        return paid;
    }

    void interrupt(UUID id,long now) {
        long[] window=limits.computeIfAbsent(id,k->new long[]{now,0,0});
        window[2]=Math.max(window[2],now+1200);
        setDirty();
    }

    static CardBindings get(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(TYPE);
    }

    public static CardTableBlockEntity find(ServerLevel world,UUID id) {
        BlockPos pos=get(world).index.get(id);
        if (pos==null || !world.hasChunkAt(pos)) return null;
        Object table=world.getBlockEntity(pos);
        return table instanceof CardTableBlockEntity?(CardTableBlockEntity)table:null;
    }

    public static void died(ServerLevel world,UUID id) {
        CardBindings state=get(world);
        BlockPos pos=state.index.get(id);
        if (pos!=null) state.remove(pos,id);
    }

    void compact(BlockPos pos,UUID[] owners,UUID[] maids) {
        int next=0;
        UUID[] seated=tables.get(pos);
        for (int i=0;i<owners.length;i++) if (owners[i]!=null || maids[i]!=null) {
            owners[next]=owners[i];
            if (seated!=null) seated[next]=maids[i];
            next++;
        }
        Arrays.fill(owners,next,owners.length,null);
        if (seated!=null) Arrays.fill(seated,next,seated.length,null);
        setDirty();
    }

    boolean mayRelease(UUID id,UUID player) { return player.equals(keepers.get(id)); }

    boolean bind(BlockPos pos,int seat,UUID id,UUID keeper) {
        UUID[] seats=tables.computeIfAbsent(pos,p->new UUID[8]);
        if (seats[seat]!=null && !id.equals(seats[seat])) return false;
        BlockPos old=index.get(id);
        if (old!=null && !old.equals(pos)) remove(old,id);
        for (int i=0;i<8;i++) if (id.equals(seats[i])) seats[i]=null;
        seats[seat]=id;
        index.put(id,pos);
        keepers.put(id,keeper);
        setDirty();
        return true;
    }

    void remove(BlockPos pos,UUID id) {
        UUID[] seats=tables.get(pos);
        if (seats!=null) {
            for (int i=0;i<8;i++) if (id.equals(seats[i])) seats[i]=null;
            if (Arrays.stream(seats).allMatch(Objects::isNull)) tables.remove(pos);
        }
        if (index.remove(id,pos)) keepers.remove(id);
        setDirty();
    }

    void swapSeats(BlockPos pos,int a,int b) {
        if (a==b || a<0 || a>=8 || b<0 || b>=8) return;
        UUID[] seats=tables.get(pos);
        if (seats==null) return;
        UUID tmp=seats[a];
        seats[a]=seats[b];
        seats[b]=tmp;
        setDirty();
    }

    boolean refresh(BlockPos pos,UUID[] mirror,int count) {
        UUID[] seats=tables.get(pos);
        boolean changed=false;
        for (int i=0;i<8;i++) {
            UUID id=seats==null?null:seats[i];
            if (id!=null && i>=count) {
                remove(pos,id);
                id=null;
            }
            changed|=!Objects.equals(mirror[i],id);
            mirror[i]=id;
        }
        return changed;
    }

    static CardBindings read(CompoundTag tag) {
        CardBindings state=new CardBindings();
        ListTag list=tag.getListOrEmpty("seats");
        for (int i=0;i<list.size();i++) {
            CompoundTag e=list.getCompoundOrEmpty(i);
            int seat=e.getIntOr("seat", 0);
            if (seat>=0 && seat<8 && e.read("maid", UUIDUtil.CODEC).isPresent() && e.read("keeper", UUIDUtil.CODEC).isPresent())
                state.bind(BlockPos.of(e.getLongOr("table", 0L)),seat,e.read("maid", UUIDUtil.CODEC).orElse(null),e.read("keeper", UUIDUtil.CODEC).orElse(null));
        }
        ListTag limits=tag.getListOrEmpty("limits");
        for (int i=0;i<limits.size();i++) {
            CompoundTag entry=limits.getCompoundOrEmpty(i);
            long[] data=entry.getLongArray("window").orElseGet(() -> new long[0]);
            if (entry.read("player", UUIDUtil.CODEC).isPresent() && data.length==3 && data[1]>=0 && data[1]<=64)
                state.limits.put(entry.read("player", UUIDUtil.CODEC).orElse(null),data);
        }
        return state;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list=new ListTag();
        tables.forEach((pos,seats)->{
            for (int i=0;i<8;i++) if (seats[i]!=null) {
                CompoundTag entry=new CompoundTag();
                entry.putLong("table",pos.asLong());
                entry.putInt("seat",i);
                entry.store("maid", UUIDUtil.CODEC, seats[i]);
                entry.store("keeper", UUIDUtil.CODEC, keepers.get(seats[i]));
                list.add(entry);
            }
        });
        tag.put("seats",list);
        ListTag windows=new ListTag();
        limits.forEach((id,data)->{
            CompoundTag entry=new CompoundTag();
            entry.store("player", UUIDUtil.CODEC, id);
            entry.putLongArray("window",data);
            windows.add(entry);
        });
        tag.put("limits",windows);
        return tag;
    }
}
