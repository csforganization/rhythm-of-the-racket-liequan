package io.github.hiroaaaa.ballsports.card;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import static org.junit.jupiter.api.Assertions.*;

class CardImmersionTest {
    private final UUID player=UUID.randomUUID(),maid=UUID.randomUUID();

    private CardVault solo() {
        CardVault v=new CardVault();
        assertTrue(v.deposit(player,8,2));
        assertTrue(v.start(1));
        assertTrue(v.increase(player,100));
        return v;
    }

    @Test void onlyPlainCommoditiesCanReceiveExtraAiRewards() {
        assertTrue(CardVault.eligibleForAiReward("minecraft:emerald",false));
        for (String id:new String[]{"minecraft:bundle","minecraft:red_shulker_box","minecraft:chest",
                "minecraft:shulker_box","example:emerald","minecraft:written_book"})
            assertFalse(CardVault.eligibleForAiReward(id,false));
        assertFalse(CardVault.eligibleForAiReward("minecraft:diamond",true));
    }

    @Test void unstackableStakesPayOneRealItemPerPlayerWithoutMintingAiWinnings() {
        UUID other=UUID.randomUUID();
        CardVault vault=new CardVault();
        assertTrue(vault.deposit(player,1,3));
        assertTrue(vault.deposit(other,1,3));
        assertTrue(vault.start(2));
        Map<UUID,Integer> result=vault.finish(new UUID[]{player,other,null},new int[]{50,-6,-44},1,0,null,0,1);
        assertEquals(2,result.get(player));
        assertEquals(0,result.get(other));
        assertTrue(vault.deposit(player,1,2));
        assertTrue(vault.start(1));
        assertEquals(1,vault.finish(new UUID[]{player,null},new int[]{40,-40},1,0,null,0,1).get(player));
    }

    @ParameterizedTest @ValueSource(ints={1,2,4,8})
    void soloMaidWinAndCap(int rate) {
        CardBindings state=new CardBindings();
        UUID[] owners={player,null};
        CardVault v=solo();
        assertEquals(100+Math.min(32,8*rate),v.finish(owners,new int[]{50,-50},rate,0,state,100).get(player));
        assertThrows(IllegalStateException.class,()->v.finish(owners,new int[]{1,-1},rate,0,state,2000));
        state.interrupt(player,101);
        CardBindings restored=CardBindings.read(state.save());
        assertEquals(100,solo().finish(owners,new int[]{2,-2},rate,0,restored,1300).get(player));
        assertEquals(100+2*rate,solo().finish(owners,new int[]{2,-2},rate,0,restored,1301).get(player));
    }

    @Test void mixedWinUsesOnlyUnmatchedBudget() {
        UUID other=UUID.randomUUID();
        CardVault v=new CardVault();
        v.deposit(player,8,3);
        v.deposit(other,8,3);
        v.start(2);
        CardBindings state=new CardBindings();
        Map<UUID,Integer> paid=v.finish(new UUID[]{player,other,null},new int[]{5,-2,-3},2,0,state,0);
        assertEquals(18,paid.get(player));
        assertEquals(4,paid.get(other));
        assertEquals(32,state.reward(player,1200,32,true));
        assertEquals(26,state.reward(player,2400,32,true));
        assertEquals(0,state.reward(player,3600,32,true));
        assertEquals(32,state.reward(player,24000,32,true));
    }

    @Test void disconnectNeverWinsAndLossStaysLocked() {
        UUID[] owners={player,null};
        CardBindings state=new CardBindings();
        assertEquals(100,solo().finish(owners,new int[]{4,-4},2,1,state,0).get(player));
        assertEquals(92,solo().finish(owners,new int[]{-4,4},2,1,state,0).get(player));
        assertEquals(84,solo().finish(owners,new int[]{-51,51},2,1,state,0).get(player));
        CardVault invalid=new CardVault();
        invalid.deposit(player,2,2);
        invalid.start(1);
        assertThrows(IllegalStateException.class,()->invalid.finish(owners,new int[]{-51,51},2,0,state,0));
        assertEquals(2,invalid.refund().get(player));
    }

    @Test void cappedHumanPotDoesNotCreateOrDestroyStakes() {
        UUID[] owners={player,UUID.randomUUID(),UUID.randomUUID()};
        CardVault v=new CardVault();
        for (UUID id:owners) v.deposit(id,8,3);
        v.start(3);
        Map<UUID,Integer> paid=v.finish(owners,new int[]{120,-50,-70},1,0,null,0);
        assertEquals(16,paid.get(player));
        assertEquals(24,paid.values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test void forceStopKeepsMaidAndReturnsOnlyPrincipalOnce() {
        UUID[] owners=new UUID[8],maids=new UUID[8];
        owners[2]=player;
        CardBindings state=new CardBindings();
        BlockPos pos=BlockPos.ZERO;
        state.bind(pos,3,maid,player);
        state.refresh(pos,maids,4);
        state.compact(pos,owners,maids);
        state.refresh(pos,maids,2);
        assertEquals(player,owners[0]);
        assertEquals(maid,maids[1]);
        CardVault v=solo();
        assertEquals(Collections.singletonMap(player,100),v.interrupt(state,30,owners));
        assertFalse(v.locked());
        assertNull(owners[0]);
        assertTrue(v.interrupt(state,31,owners).isEmpty());
        assertFalse(state.refresh(pos,maids,2));
        assertEquals(maid,maids[1]);
        assertTrue(state.mayRelease(maid,player));
        assertEquals(0,state.reward(player,1229,8,true));
        state.refresh(pos,maids,0);
        assertNull(maids[1]);
    }

    @ParameterizedTest @EnumSource(CardLayout.class)
    void furnitureAndMorph(CardLayout layout) {
        int n=layout==CardLayout.PARTY?8:layout==CardLayout.OVAL?6:4;
        for (int tick:new int[]{0,10,20}) {
            double t=CardLayout.progress(0,tick,0);
            CardLayout from=CardLayout.SQUARE;
            VoxelShape middle=CardShapes.build(from,4,layout,n,Direction.NORTH,0,0,t);
            assertFalse(middle.isEmpty());
            double angle=from.seatAngle(layout,0,4,n,t);
            double r=from.seatRadius(layout,angle,t);
            int dz=(int)Math.floor(.5-r);
            VoxelShape seat=CardShapes.build(from,4,layout,n,Direction.NORTH,0,dz,t);
            assertTrue(seat.toAabbs().stream().anyMatch(b->b.contains(.5,.56,.5-r-dz)));
            assertFalse(seat.toAabbs().stream().anyMatch(b->b.contains(.5,.9,.5-r-dz)));
            assertEquals(angle,CardLayout.exitAngle(angle,0),1e-8);
            assertTrue(r+.96>layout.radius(angle)+.5);
            assertEquals(32,java.util.stream.IntStream.range(0,32).mapToDouble(i->CardLayout.exitAngle(angle,i)).distinct().count());
        }
    }

    @ParameterizedTest @ValueSource(ints={1,2,3,4,6})
    void scaledPointerHitsAndClamps(int scale) {
        CardPointer p=new CardPointer();
        int w=1920/scale,h=1080/scale;
        p.move(480./scale,540./scale,w,h,1);
        assertEquals(3,CardPointer.hit(p.x(),p.y(),6,w/16,w/16,w/8,i->h/2));
        p.move(-960./scale,-1200./scale,w,h,.5);
        assertEquals(0,p.x());
        assertEquals(0,p.y());
        p.move(w,h,w,h,2);
        assertEquals(w-1,p.x());
        assertEquals(h-1,p.y());
        assertEquals(-1,CardPointer.hit(p.x(),p.y(),6,w/16,w/16,w/8,i->h/2));
    }
}
