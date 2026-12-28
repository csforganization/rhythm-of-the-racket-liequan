package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.Monopoly;
import io.github.hiroaaaa.ballsports.card.BoardIcon;
import io.github.hiroaaaa.ballsports.core.client.GameHudFocus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import static io.github.hiroaaaa.ballsports.card.Monopoly.*;

public final class EstateScreen extends Screen {
    private final CardTableBlockEntity table;
    private final Monopoly g;
    private int index,page;
    private int[] funding;
    private static Component text(String key,Object... args) { return Component.translatable("mono.ballsports."+key,args); }
    EstateScreen(CardTableBlockEntity t,int hover) {
        super(text("manage"));
        table=t;
        g=t.mono;
        index=hover<0?g.pos[g.turn]:hover;
        if (g.owner[index]!=g.turn) cycle(1);
    }
    private void cycle(int step) {
        for (int j=0;j<32;j++) {
            index=(index+step)&31;
            if (g.owner[index]==g.turn) break;
        }
    }
    private void button(int x,int y,int w,Component label,int code,boolean enabled) {
        addRenderableWidget(Button.builder(label,b->{
            if (code==-3) { page=page+6>=funding.length?0:page+6; rebuildWidgets(); }
            else if (code<0) { cycle(code==-1?-1:1); rebuildWidgets(); }
            else { AirClient.send(table,code); onClose(); }
        }).bounds(x,y,w,17).build()).active=enabled;
    }
    @Override protected void init() {
        int y=height-22,i=g.pos[g.turn];
        if (g.phase==DEBT) {
            funding=g.funding();
            for (int j=0;j<6 && page+j<funding.length;j++) {
                int op=funding[page+j],tile=op&31;
                int value=op>=LOAN?g.price(tile)/2:g.cost(tile)/2;
                button(24,26+j*18,134,Component.literal(text("tile"+tile).getString()+" +"+value),op,true);
            }
            if (funding.length>6) button(5,135,145,Component.literal("… "+(page/6+1)+"/"+((funding.length+5)/6)), -3,true);
            return;
        }
        if (g.phase==BUY) {
            button(5,y,100,text("buy",g.price(i)),CLAIM,g.cash[g.turn]>=g.price(i));
            button(107,y,60,text("skip"),SKIP,true);
        } else if (g.phase==ROLL) {
            button(5,y,65,text("roll"),THROW,true);
            if (g.jail[g.turn]>0) {
                button(72,y,64,text("pay"),PAY,g.cash[g.turn]>=50);
                button(138,y,80,text("pass"),PASS,g.passes[g.turn]>0);
            }
        }
        if (g.owner[index]!=g.turn) return;
        button(5,20,22,Component.literal("<"),-1,true);
        button(116,20,22,Component.literal(">"),-2,true);
        int[] ops={BUILD,SELL,LOAN,REDEEM};
        for (int j=0;j<4;j++) {
            int op=ops[j],value=j==0?g.cost(index):j==1?g.cost(index)/2:j==2?g.price(index)/2:g.price(index)*55/100;
            button(5,39+18*j,133,text("act"+j,value),op+index,g.legal(op+index) && (g.phase!=DEBT || j==1 || j==2));
        }
    }
    @Override public void tick() {
        if (AirClient.seated(minecraft)!=table || table.mono!=g || !g.active() || g.duration()!=0) onClose();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        return GameHudFocus.openTableChat(minecraft, event) || super.keyPressed(event);
    }
    @Override public void extractBackground(GuiGraphicsExtractor c,int x,int y,float delta) {}
    @Override public void extractRenderState(GuiGraphicsExtractor c,int x,int y,float delta) {
        if (funding!=null) c.fill(2,4,161,155,0xdf101d32);
        else if (g.owner[index]==g.turn) c.fill(2,16,159,113,0xdf101d32);
        super.extractRenderState(c,x,y,delta);
        if (funding!=null) {
            c.text(font,Component.translatable("board.ballsports.short",g.owed-g.cash[g.turn]),5,9,0xFFff8050);
            for (int j=0;j<6 && page+j<funding.length;j++)
                TableHud.icon(c,funding[page+j]>=LOAN?BoardIcon.LOCK:g.houses[funding[page+j]&31]==5?BoardIcon.HOTEL:BoardIcon.HOUSE,5,26+j*18);
            return;
        }
        if (g.phase==BUY) TableHud.icon(c,BoardIcon.estate(g.pos[g.turn]),170,height-22);
        if (g.phase==ROLL && g.jail[g.turn]>0) TableHud.icon(c,BoardIcon.PASS,220,height-22);
        if (g.owner[index]==g.turn) {
            BoardIcon[] icons={g.houses[index]==4?BoardIcon.HOTEL:BoardIcon.HOUSE,BoardIcon.COIN,BoardIcon.LOCK,BoardIcon.PASS};
            for (int j=0;j<4;j++) TableHud.icon(c,icons[j],140,39+18*j);
        }
        if (g.owner[index]==g.turn) c.centeredText(font,text("tile"+index),71,24,0xFFffdfa0);
        c.text(font,status(g),5,height-36,0xFFffffff);
    }
    static Component status(Monopoly g) {
        return text("phase"+g.phase,g.turn+1,g.cash[g.turn],g.owed,text("tile"+g.pos[g.turn]),g.d1,g.d2);
    }
}
