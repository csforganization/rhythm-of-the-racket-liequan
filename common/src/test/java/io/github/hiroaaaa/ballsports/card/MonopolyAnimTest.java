package io.github.hiroaaaa.ballsports.card;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.hiroaaaa.ballsports.card.Monopoly.*;

import static io.github.hiroaaaa.ballsports.card.BoardMotion.*;

class MonopolyAnimTest {
    @Test void independentDiceSettleOnTheRolledFaces() {
        double[][] normals={{},{0,1,0},{0,0,-1},{1,0,0},{-1,0,0},{0,0,1},{0,-1,0}};
        for (int a=1;a<=6;a++) for (int b=1;b<=6;b++) for (int f:new int[]{a,b}) {
            double rx=Math.toRadians(io.github.hiroaaaa.ballsports.aeroplane.AirBoard.DIE_X[f]);
            double rz=Math.toRadians(io.github.hiroaaaa.ballsports.aeroplane.AirBoard.DIE_Z[f]);
            double[] n=normals[f];
            assertEquals(1,(n[0]*Math.sin(rz)+n[1]*Math.cos(rz))*Math.cos(rx)-n[2]*Math.sin(rx),1e-9);
        }
    }

    @Test void trackAndCurves() {
        assertEquals(0,swap(0,0,0));
        assertEquals(1,swap(0,32,0));
        for (int i=0;i<32;i++) {
            assertEquals(i,pick(x(i),z(i)));
            assertEquals(.222,Math.hypot(x(i+1)-x(i),z(i+1)-z(i)),1e-7);
        }
        assertEquals(Math.PI,flip(.5),1e-6);
        for (int i=0;i<1000;i++) {
            double t=i*.001;
            assertTrue(Math.abs(flip(t+.001)-flip(t))<.02);
            assertTrue(Math.abs(pop(t+.001)-pop(t))<.01);
            assertTrue(Math.abs(arc(t+.001)-arc(t))<.01);
            assertTrue(ease(t+.001)>=ease(t));
        }
    }
    @Test void movementEndsOnServerTile() {
        Monopoly g=new Monopoly();
        g.start(15,0);
        g.phase=MOVE; g.from=27; g.steps=10; g.pos[0]=5;
        double[] end=token(g,0,50);
        g.phase=END;
        double[] rest=token(g,0,0);
        for (int i=0;i<3;i++) assertEquals(rest[i],end[i],1e-6);
    }

    @Test void straightRunsKeepMovingAndCornersStayOnTheTrack() {
        Monopoly g=new Monopoly();
        g.start(15,0);
        g.phase=MOVE; g.from=29; g.steps=12; g.pos[0]=9;
        for (int i=0;i<=g.steps;i++) {
            int cell=g.from+i;
            double[] at=token(g,0,i*5);
            assertEquals(x(cell)-.046,at[0],1e-8);
            assertEquals(z(cell)-.046,at[2],1e-8);
            assertEquals(0,at[1],1e-8);
            double[] before=token(g,0,i*5-.001),after=token(g,0,i*5+.001);
            double speed=Math.hypot(after[0]-before[0],after[2]-before[2])/.002;
            if (i==0 || i==g.steps || cell%8==0) assertEquals(0,speed,1e-4);
            else assertTrue(speed>.03);
            if (i==g.steps) break;
            double previous=0;
            for (int frame=1;frame<=30;frame++) {
                double[] v=token(g,0,i*5+frame/6.);
                double d=Math.hypot(v[0]-at[0],v[2]-at[2]);
                assertTrue(d>previous && d<=.2220001);
                assertTrue(Math.abs(v[0]-at[0])<1e-8 || Math.abs(v[2]-at[2])<1e-8);
                previous=d;
            }
        }
    }

    @Test void jailJumpLandsWithTheRestingOrientation() {
        Monopoly g=new Monopoly();
        g.start(15,0);
        g.pos[0]=8;
        for (g.from=0;g.from<32;g.from++) {
            g.phase=JAIL;
            double[] landed=token(g,0,g.duration());
            g.phase=END;
            double[] rest=token(g,0,0);
            for (int i=0;i<3;i++) assertEquals(rest[i],landed[i],1e-8);
            assertEquals(0,Math.IEEEremainder(landed[3]-rest[3],2*Math.PI),1e-8);
        }
    }
}
