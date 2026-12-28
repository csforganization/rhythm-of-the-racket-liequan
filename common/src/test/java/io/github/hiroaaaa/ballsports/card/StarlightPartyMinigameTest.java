package io.github.hiroaaaa.ballsports.card;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static io.github.hiroaaaa.ballsports.card.StarlightParty.*;
import static org.junit.jupiter.api.Assertions.*;

class StarlightPartyMinigameTest {
    @Test void previousArenaSnapshotKeepsAllDynamicStateForInterpolation() {
        PartyArena current=new PartyArena();
        current.startGame(15,1,PartyArena.LASER,new Random(4),0,-1);
        current.x[0]=123; current.ox[3]=-222; current.oz[3]=317;
        current.kind[3]=2; current.angle=3590; current.jump[0]=8; current.charge=9;
        PartyArena previous=new PartyArena();
        previous.copyFrom(current);
        current.x[0]=130; current.ox[3]=-210; current.angle=30;
        current.jump[0]=7; current.charge=8;
        assertEquals(PartyArena.LASER,previous.game);
        assertEquals(123,previous.x[0]);
        assertEquals(-222,previous.ox[3]);
        assertEquals(317,previous.oz[3]);
        assertEquals(2,previous.kind[3]);
        assertEquals(3590,previous.angle);
        assertEquals(8,previous.jump[0]);
        assertEquals(9,previous.charge);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints={1,2,3,4,5,6,7,8,9,10,11,12,13})
    void simulation(int round) {
        for (int mask:new int[]{5,11,15}) {
            PartyArena a=new PartyArena();
            a.start(mask,round);
            Random r=new Random(round);
            int red=0;
            for (int i=0;i<4;i++) if (a.has(i) && a.team[i]==0) red++;
            if (mask!=15) assertTrue(a.ffa());
            if (!a.ffa()) assertEquals(PartyArena.isBoss(a.game)?1:2,red);
            while (!a.tick(r,mask,3)) assertTrue(a.time<a.duration());
            assertTrue(a.time<=a.duration());
            int winners=0;
            for (int i=0;i<4;i++) if (a.has(i)) {
                if (a.place(i)==0) winners++;
                int[] award={10,6,3,1};
                int expected=a.ffa()?award[a.place(i)]+(a.game==0?a.score[i]:0):
                        a.place(i)>0?0:PartyArena.isBoss(a.game)?(i==a.boss?12:8):10;
                assertEquals(expected,a.reward[i]);
                assertTrue(Math.abs(a.x[i])<=470 && Math.abs(a.z[i])<=470);
            }
            assertTrue(winners>0);
        }
    }
    @Test void collisionsAndDeadlines() {
        Random r=new Random(2);
        PartyArena a=new PartyArena();
        a.start(15,1);
        a.kind[0]=-2; a.ox[0]=a.x[0]; a.oz[0]=a.z[0];
        a.tick(r,0,0); assertEquals(25,a.stun[0]);
        a.start(15,2); a.tick(r,0,0); assertEquals(2,a.score[0]);
        a.start(15,7); a.x[0]=-316; a.tick(r,0,0); assertTrue(a.stun[0]>0);
        a.start(15,4); a.time=399; assertTrue(a.tick(r,0,0)); assertEquals(0,a.reward[a.boss]);
        a.start(15,5); java.util.Arrays.fill(a.grid,-1); assertTrue(a.tick(r,0,0));
        a.start(15,10); a.kind[0]=3; a.ox[0]=481; a.tick(r,0,0);
        for (int i=0;i<4;i++) assertEquals(a.team[i]==0?3:0,a.score[i]);
    }
}
