package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.core.match.ParticipantNames;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.card.*;
import io.github.hiroaaaa.ballsports.card.CardRound.Action;
import io.github.hiroaaaa.ballsports.card.CardRound.View;
import io.github.hiroaaaa.ballsports.core.client.GameHudFocus;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import com.mojang.math.Axis;
import static io.github.hiroaaaa.ballsports.card.CardRound.Action.*;
import static io.github.hiroaaaa.ballsports.card.CardRules.Game.*;

public final class RoundScreen extends Screen {
    private final io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState stopConfirm =
            new io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState();
    private final CardTableBlockEntity table;
    private final CardDisplay.Fan fan=new CardDisplay.Fan();
    private final BitSet picked=fan.picked;
    private boolean sortedOrder;
    private long fanStart;
    private int[] slide=new int[0];
    private final List<Integer> order=new ArrayList<>();
    private final List<Button> buttons=new ArrayList<>();
    private final Set<Button> primary=new HashSet<>();
    private Button pressed;
    private long pressUntil;
    private View v,shownPublic;
    private int[] shownCards;
    private String shownPattern;
    private int seat=-1,version=-1,amount;
    private boolean sorted,captured,dragValue;
    private final CardPointer cursor=new CardPointer();
    private double rawX,rawY;
    private int drag=-1,hovered=-1;
    private long liftStart;

    /** Vanilla stops feeding the sneak key to the player while a screen is open, so the seat
     *  screen owns the dismount request itself and briefly blocks the auto-reopen that would
     *  otherwise fire before the server-side dismount packet lands. */
    private static final long LEAVE_GRACE_MS = 2000L;
    private static long leavingUntil;

    public static void resetClientState() {
        leavingUntil = 0L;
    }

    public static boolean pose(Player player,net.minecraft.client.model.player.PlayerModel model,float partial) {
        if (!(player.getVehicle() instanceof CardSeatEntity)) return false;
        CardTableBlockEntity t=((CardSeatEntity)player.getVehicle()).table();
        if (t==null || t.display()==null) return false;
        int i=t.seat(player.getUUID());
        if (i<0) return false;
        float flick=t.gesture(i,partial,true),pick=t.gesture(i,partial,false);
        model.leftArm.xRot=-1.19f+.017f*(float)Math.sin((player.tickCount+partial)*.11);
        model.leftArm.yRot=.22f;
        model.rightArm.xRot=-.80f-.52f*pick-.93f*flick;
        model.rightArm.yRot=-.22f-.55f*pick+.22f*flick;
        return true;
    }
    private Action popup;
    private long notice,seatNoticeUntil;
    private final SeatExitGuard exitGuard=new SeatExitGuard();
    private final CardSeatMenu seatMenu=new CardSeatMenu();
    private Button switchButton;
    private String seatNotice;
    private static final int GOLD=0xFFffd887, WHITE=0xFFfff6e7;

    public static void register() {
        CardScreen.registerRoster();
        BallSportsServices.client().registerEndClientTick(mc->{
            if (mc.player==null || mc.level==null || mc.gui.screen()!=null || System.currentTimeMillis()<leavingUntil) return;
            if (!(mc.player.getVehicle() instanceof CardSeatEntity)) return;
            CardSeatEntity seatEnt=(CardSeatEntity)mc.player.getVehicle();
            BlockPos seatCenter=seatEnt.center();
            if (seatCenter==null || !mc.level.hasChunkAt(seatCenter)) return;
            CardTableBlockEntity t=seatEnt.table();
            if (t!=null && !t.board() && t.playing() && t.seat(mc.player.getUUID())>=0) mc.gui.setScreen(new RoundScreen(t));
        });
        CardTableBlockEntity.openGame=t -> Minecraft.getInstance().gui.setScreen(new RoundScreen(t));
        BallSportsServices.client().registerS2C(CardTableBlockEntity.VIEW,buf -> {
            BlockPos pos=buf.readBlockPos();
            int revision=buf.readInt();
            int[] data=buf.readVarIntArray(1024);
            Minecraft mc=Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.player!=null && mc.level!=null && LoadedBlocks.entity(mc.level, pos) instanceof CardTableBlockEntity)
                    ((CardTableBlockEntity)LoadedBlocks.entity(mc.level, pos)).receive(mc.player.getUUID(),revision,data);
            });
        });
        BallSportsServices.client().registerS2C(CardTableBlockEntity.VOICE,buf -> {
            BlockPos pos=buf.readBlockPos();
            int seq=buf.readInt();
            int seat=buf.readUnsignedByte();
            String speaker=buf.readUtf();
            CardVoice voice=CardVoice.byOrdinal(buf.readUnsignedByte());
            Minecraft mc=Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.level!=null && voice!=null && LoadedBlocks.entity(mc.level, pos) instanceof CardTableBlockEntity)
                    ((CardTableBlockEntity)LoadedBlocks.entity(mc.level, pos)).receiveVoiceSubtitle(seq,seat,speaker,voice,mc.level.getGameTime());
            });
        });
        BallSportsServices.client().registerS2C(CardTableBlockEntity.VFX,buf -> {
            BlockPos pos=buf.readBlockPos();
            CardVfx.Preset preset=CardVfx.Preset.byOrdinal(buf.readUnsignedByte());
            int actorSeat=buf.readByte();
            int targetSeat=buf.readByte();
            int seatMask=buf.readUnsignedByte();
            int colorIndex=buf.readByte();
            int direction=buf.readByte();
            Minecraft mc=Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.level!=null && preset!=null)
                    CardVfxPlayer.enqueue(pos,new CardVfx.Event(preset,actorSeat,targetSeat,seatMask,colorIndex,direction));
            });
        });
    }
    private RoundScreen(CardTableBlockEntity t) {
        super(label(t.rules.game()));
        table=t;
    }
    public BlockPos tablePos() {
        return table.getBlockPos();
    }
    private static Component label(Object key,Object... args) {
        return Component.translatable("card.ballsports."+key.toString().toLowerCase(Locale.ROOT),args);
    }
    private void send(int code,int value) {
        if (code>=32 && code<100 && (table.waitingForHand() || v!=table.hand())) return;
        int[] cards=code==32+PLAY.ordinal()?picked.stream().toArray():new int[0];
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION,b -> {
            b.writeBlockPos(table.getBlockPos());
            b.writeInt(version);
            b.writeByte(code);
            if (code>=32 && code<100) { b.writeInt(value); b.writeVarIntArray(cards); }
        });
    }
    private void button(Component text,Runnable press) {
        buttons.add(new Button.Plain(0,0,50,17,text,b -> {
            pressed=b;
            pressUntil=System.nanoTime()+110000000L;
            press.run();
        },supplier->supplier.get()) {
            @Override public void playDownSound(net.minecraft.client.sounds.SoundManager manager) {}
        });
    }
    private void choose(Action a) {
        if (a==COMPARE || a==PLAY && table.rules.game()==UNO && picked.cardinality()==1
                && v.hands[seat][picked.nextSetBit(0)]>=52) {
            popup=a;
            rebuildWidgets();
        } else send(32+a.ordinal(),a==PLAY?0:amount);
    }
    private void controls() {
        if (popup!=null) {
            for (int i=0;i<(popup==PLAY?4:v.hands.length);i++) {
                int k=i;
                if (popup==COMPARE && (i==seat || (v.flags[i]&128)!=0)) continue;
                button(popup==PLAY?label(CardFaces.COLORS[k]):Component.literal("#"+(i+1)),()->send(32+popup.ordinal(),k));
            }
            button(label("back"),()->{popup=null;rebuildWidgets();});
            return;
        }
        if (seat<0) {
            java.util.UUID me=minecraft.player.getUUID();
            if (!table.playing()) {
                stopConfirm.reset();
                if (table.emptySeatCount()>0) button(label("join_seat"),()->send(23,0));
                if (table.seatedHumanCount()==0) button(label(table.canStartAllMaids()?"start_all_maids":"start_with_ai"),()->{send(31,0);onClose();});
            } else if (table.canManageAsSpectator(me)) {
                boolean armed=stopConfirm.isArmed(System.currentTimeMillis());
                button(label(armed?"confirm_stop":"stop"),()->{
                    if (stopConfirm.press(System.currentTimeMillis())) { send(19,0); onClose(); }
                    else {
                        if (minecraft!=null && minecraft.player!=null) minecraft.player.sendOverlayMessage(label("confirm_stop_hint"));
                        rebuildWidgets();
                    }
                });
            }
            button(label("settings"),()->minecraft.gui.setScreen(new CardScreen(table)));
            return;
        }
        if (!table.playing()) {
            button(Component.literal(CardSettingsMenu.triggerLabel(label("switch").getString(),seatMenu.isOpen())),
                    ()->{ seatMenu.toggle(true); rebuildWidgets(); });
            switchButton=buttons.get(buttons.size()-1);
            button(label(table.ready(seat)?"unready":"ready"),()->send(25,0));
            if (table.ready(seat)) {
                boolean host=table.host()==null || table.isHost(minecraft.player.getUUID());
                button(host?label("start"):Component.translatable("message.ballsports.wager.wait_host"),()->send(26,0));
                buttons.get(buttons.size()-1).active=host && table.canStartWithVirtualAi();
            }
        } else if (v!=null) {
            for (Action a:Action.values()) if (v.allows(a)) {
                button(label(a),()->choose(a));
                if (a==PLAY || a==JUMP || a==CHALLENGE || a==BID || a==RAISE || a==ALL_IN || a==SHOUT || a==HIT || a==BET || a==CALL)
                    primary.add(buttons.get(buttons.size()-1));
            }
            if (v.allows(BET) || v.allows(RAISE) || v.allows(BID)) {
                int step=table.rules.game()==BLACKJACK?2:1;
                button(Component.literal("− "+amount),()->{amount=Math.max(v.min,amount-step);rebuildWidgets();});
                buttons.get(buttons.size()-1).active=amount>v.min;
                button(Component.literal("+ "+step),()->{amount=Math.min(v.max,amount+step);rebuildWidgets();});
                button(Component.literal("×2"),()->{amount=Math.min(v.max,amount*2);rebuildWidgets();});
                button(Component.literal("↑ "+v.max),()->{amount=v.max;rebuildWidgets();});
                for (int i=buttons.size()-3;i<buttons.size();i++) buttons.get(i).active=amount<v.max;
            }
            if (table.rules.game()==DOU_DIZHU || table.rules.game()==UNO) {
                button(label("sort"),()->{send(CardRules.SORT,0);sorted=!sorted;rebuildWidgets();});
                if (v.allows(PLAY) && table.rules.game()==DOU_DIZHU) button(label("suggest"),()->{
                    picked.clear();
                    if (v.hint.length==0) notice=System.nanoTime()+1300000000L;
                    for (int i:v.hint) picked.set(i);
                });
            }
        }
        button(label("settings"),()->minecraft.gui.setScreen(new CardScreen(table)));
        button(label("leave"),()->leaveSeat());
    }

    // A departing player keeps a logical seat until the round ends.
    private int mountedSeat() {
        if (minecraft.player==null || !(minecraft.player.getVehicle() instanceof CardSeatEntity)) return -1;
        CardSeatEntity chair=(CardSeatEntity)minecraft.player.getVehicle();
        return chair.table()==table ? table.seat(minecraft.player.getUUID()) : -1;
    }

    private boolean sneakDown() {
        if (net.minecraft.client.Minecraft.getInstance().hasShiftDown()) return true;
        InputConstants.Key key=InputConstants.getKey(minecraft.options.keyShift.saveString());
        return key.getType()==InputConstants.Type.KEYSYM && key.getValue()>=0
                && InputConstants.isKeyDown(minecraft.getWindow(),key.getValue());
    }

    @Override public boolean keyReleased(net.minecraft.client.input.KeyEvent event) {
     int key = event.key(), scan = event.scancode(), mods = event.modifiers();
        exitGuard.observeRelease(sneakDown());
        return super.keyReleased(event);
    }

    @Override protected void init() {
        exitGuard.opened(sneakDown());
        View incoming=table.hand();
        int nextSeat=mountedSeat();
        int previousOffset=fan.offset;
        int previousSeat=seat;
        boolean changed=fan.update(nextSeat,incoming);
        if (changed || incoming==null || v==null || incoming.mask!=v.mask || incoming.min!=v.min || incoming.max!=v.max) {
            popup=null;
            amount=incoming==null?0:incoming.min;
        }
        version=table.revision();
        seat=nextSeat;
        if (changed || sortedOrder!=sorted) {
            Map<Integer,Deque<Integer>> old=new HashMap<>();
            if (v!=null && seat>=0 && seat==previousSeat && seat<v.hands.length) for (int i=0;i<count() && i+previousOffset<order.size();i++) {
                int index=order.get(i+previousOffset);
                if (index<v.hands[seat].length)
                    old.computeIfAbsent(v.hands[seat][index],k->new ArrayDeque<>()).add(x(i));
            }
            v=incoming;
            sortedOrder=sorted;
            drag=hovered=-1;
            order.clear();
            if (v!=null && seat>=0 && seat<v.hands.length) {
                for (int i=0;i<v.hands[seat].length;i++) order.add(i);
                if (sorted) order.sort(Comparator.comparingInt(i -> {
                    int c=v.hands[seat][i];
                    return table.rules.game()==UNO || c>=52?c:(c%13+12)%13;
                }));
            }
            fan.offset=Math.min(fan.offset,order.size()-count());
            slide=new int[count()];
            for (int i=0;i<count();i++) {
                Deque<Integer> positions=old.get(v.hands[seat][order.get(i+fan.offset)]);
                slide[i]=positions==null || positions.isEmpty()?size():positions.remove()-x(i);
            }
            fanStart=System.nanoTime();
        }
        v=incoming;
        fan.offset=Math.min(fan.offset,order.size()-count());
        if (table.playing() || seat<0 || popup!=null) seatMenu.close();
        else seatMenu.validateSelection(table.rules.seats(),occupiedSeats());
        switchButton=null;
        primary.clear();
        buttons.clear();
        controls();
        int cols=Math.max(1,Math.min(Math.max(5,width/(active()?46:60)),buttons.size()));
        int w=Math.min(active()?60:72,(width-8)/cols);
        for (int i=0;i<buttons.size();i++) {
            Button b=buttons.get(i);
            int count=Math.min(cols,buttons.size()-i/cols*cols);
            b.setWidth(w-2);
            b.setPosition((width-count*w)/2+i%cols*w,height-20-19*((buttons.size()-1)/cols-i/cols));
            addRenderableWidget(b);
        }
    }
    @Override public void tick() {
        exitGuard.observeRelease(sneakDown());
        BlockPos p=table.getBlockPos();
        if (table.isRemoved() || minecraft.player.distanceToSqr(p.getX()+.5,p.getY()+.5,p.getZ()+.5)>64) onClose();
        else if (seat>=0 && table.seat(minecraft.player.getUUID())<0) onClose();
        else {
            if (stopConfirm.expireIfNeeded(System.currentTimeMillis())) rebuildWidgets();
            if (seat!=mountedSeat() || version!=table.revision() || table.hand()!=v) rebuildWidgets();
        }
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
     int key = event.key(), scan = event.scancode(), mods = event.modifiers();
        if (TableTopDownCamera.viewKey(minecraft, key, scan)) return true;
        if (key==256 && seatMenu.onEscape()) {
            rebuildWidgets();
            return true;
        }
        if (key==256 && table.playing()) {
            minecraft.gui.setScreen(null);
            minecraft.pauseGame(false);
            return true;
        }
        if (GameHudFocus.openTableChat(minecraft, event)) return true;

        if (minecraft.options.keyShift.matches(event)) {
            boolean blocked=popup!=null || seatMenu.isOpen() || getFocused() instanceof EditBox;
            if (exitGuard.press(mountedSeat()>=0,blocked)) {
                leaveSeat();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    /** Drops the chair from the UI: the keyboard sneak never reaches the player under a screen. */
    private void leaveSeat() {
        leavingUntil=System.currentTimeMillis()+LEAVE_GRACE_MS;
        send(24,0);
        onClose();
    }
    @Override public void extractBackground(GuiGraphicsExtractor c,int x,int y,float delta) {}
    private boolean active() { return table.playing() && seat>=0; }

    private void pointer() {
        if (!active()) { release(); return; }
        if (!captured) {
            captured=true;
            org.lwjgl.glfw.GLFW.glfwSetInputMode(minecraft.getWindow().handle(),org.lwjgl.glfw.GLFW.GLFW_CURSOR,
                    org.lwjgl.glfw.GLFW.GLFW_CURSOR_DISABLED);
            rawX=minecraft.mouseHandler.xpos();
            rawY=minecraft.mouseHandler.ypos();
            cursor.move(width*.35-cursor.x(),height*.76-cursor.y(),width,height,1);
        }
        double x=minecraft.mouseHandler.xpos(),y=minecraft.mouseHandler.ypos();
        cursor.move((x-rawX)*width/minecraft.getWindow().getScreenWidth(),(y-rawY)*height/minecraft.getWindow().getScreenHeight(),
                width,height,CardScreen.sensitivity);
        rawX=x;
        rawY=y;
    }

    private void release() {
        if (!captured) return;
        captured=false;
        org.lwjgl.glfw.GLFW.glfwSetInputMode(minecraft.getWindow().handle(),org.lwjgl.glfw.GLFW.GLFW_CURSOR,
                org.lwjgl.glfw.GLFW.GLFW_CURSOR_NORMAL);
    }
    @Override public void removed() {
        TableTopDownCamera.screenClosed();
        release();
    }

    // The HUD fan shares the world card magnification so table and hand faces read at one size.
    private static final float CARD_SCALE=CardDisplay.HUD_SCALE;
    private int size() {
        return Math.min(CardArmLayout.MAX_CARD_WIDTH,Math.max(Math.round(24*CARD_SCALE),
                Math.round(height/9f*CARD_SCALE)));
    }
    /** Horizontal pitch of a collapsed card row, kept proportional to the face width. */
    private static int pitch() { return Math.max(1,Math.round(7*CARD_SCALE)); }
    private int breadth() { return active()?width*2/3:width; }
    private int capacity() { return Math.max(1,(breadth()-size()-14)/pitch()+1); }
    private int count() { return Math.min(capacity(),order.size()); }
    private int spacing() { return Math.min(size()*2/3,(breadth()-size()-14)/Math.max(1,count()-1)); }
    private int x(int i) { return (breadth()-size()-(count()-1)*spacing())/2+i*spacing(); }
    private int y(int i) {
        double f=(2.0*i-count()+1)/Math.max(1,count()-1);
        return height-(active()?48:29)-size()*3/2+(int)(pitch()*f*f)
                -(picked.get(order.get(fan.offset+i))?Math.round(9*CARD_SCALE):0);
    }
    private int hover(double mx,double my) {
        return CardPointer.hit(mx,my,count(),x(0),spacing(),size(),this::y);
    }
    private boolean[] occupiedSeats() {
        int n=table.rules.seats();
        boolean[] occupied=new boolean[n];
        for (int i=0;i<n;i++) occupied[i]=table.occupant(i)!=null;
        return occupied;
    }
    private CardSettingsMenu.Rect seatPanelRect() {
        int n=table.rules.seats();
        boolean isHost=minecraft.player!=null && table.isHost(minecraft.player.getUUID());
        int h=CardSeatMenu.HEADER_HEIGHT+CardSeatMenu.HINT_HEIGHT+4+n*CardSeatMenu.ROW_HEIGHT+4+(isHost?CardSeatMenu.FOOTER_HEIGHT:0);
        int ax=switchButton!=null?switchButton.getX():(width-CardSeatMenu.PANEL_WIDTH)/2;
        int ay=(switchButton!=null?switchButton.getY():height-24)-h-4;
        return seatMenu.panelRect(ax,ay,width,height,n,isHost);
    }
    private void sendSeatRemove(int targetSeat) {
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION,b -> {
            b.writeBlockPos(table.getBlockPos());
            b.writeInt(version);
            b.writeByte(CardTableBlockEntity.ACTION_SEAT_REMOVE);
            b.writeByte(targetSeat);
        });
    }
    private void sendSeatOp(int from,int to) {
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION,b -> {
            b.writeBlockPos(table.getBlockPos());
            b.writeInt(version);
            b.writeByte(CardTableBlockEntity.ACTION_SEAT_OP);
            b.writeByte(from);
            b.writeByte(to);
        });
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if (seatMenu.isOpen()) return true;
        double my=captured?cursor.y():y;
        if (order.size()>count() && my>=y(count()/2)-16) {
            drag=-1;
            fanStart=0;
            fan.offset=Math.max(0,Math.min(order.size()-count(),fan.offset-(int)Math.signum(vertical)*3));
            return true;
        }
        if (TableTopDownCamera.onCardRoundScroll(minecraft,table.getBlockPos(),vertical)) return true;
        return super.mouseScrolled(x,y,horizontal,vertical);
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
     double mx = event.x(), my = event.y();
     int button = event.button();
        pointer();
        if (captured) { mx=cursor.x(); my=cursor.y(); }
        if (seatMenu.isOpen()) {
            CardSettingsMenu.Rect panel=seatPanelRect();
            CardSettingsMenu.Rect trigger=switchButton==null?null:new CardSettingsMenu.Rect(
                    switchButton.getX(),switchButton.getY(),switchButton.getWidth(),switchButton.getHeight());
            UUID local=minecraft.player.getUUID();
            CardSeatMenu.Action sel=seatMenu.handleClick(mx,my,button,panel,trigger,table.rules.seats(),
                    seat,table.isHost(local),table.playing(),occupiedSeats());
            if (sel.outcome==CardSeatMenu.Outcome.MOVE_OR_SWAP) {
                sendSeatOp(sel.fromSeat,sel.toSeat);
                seatMenu.close();
                rebuildWidgets();
            } else if (sel.outcome==CardSeatMenu.Outcome.REMOVE_SEAT) {
                sendSeatRemove(sel.fromSeat);
                rebuildWidgets();
            } else if (sel.outcome==CardSeatMenu.Outcome.DENIED_OCCUPIED) {
                seatNotice=label("seat_occupied_denied").getString();
                seatNoticeUntil=System.nanoTime()+2000000000L;
            } else if (sel.outcome==CardSeatMenu.Outcome.SELECT_SOURCE
                    || sel.outcome==CardSeatMenu.Outcome.CLEAR_SOURCE
                    || sel.outcome==CardSeatMenu.Outcome.CONSUMED_CLOSE) {
                rebuildWidgets();
            }
            return true;
        }
        if (button==1 && captured) {
            if (popup!=null) { popup=null; rebuildWidgets(); }
            else if (!picked.isEmpty() && v!=null && v.allows(PLAY) && !net.minecraft.client.Minecraft.getInstance().hasShiftDown()) choose(PLAY);
            else picked.clear();
            return true;
        }
        int h=hover(mx,my);
        if (button==0 && popup==null && h>=0 && v.allows(PLAY)) {
            int i=order.get(h+fan.offset);
            if (table.rules.game()==UNO && v.allows(PASS) && v.hint.length==1 && i!=v.hint[0]) return true;
            boolean was=picked.get(i);
            if (table.rules.game()==UNO) picked.clear();
            picked.set(i,!was);
            drag=h;
            dragValue=!was;
            send(9,0);
            return true;
        }
        if (super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(mx,my, event.buttonInfo()), doubleClick)) return true;
        return button == 0 && h < 0 && popup == null && !getChildAt(mx, my).isPresent()
                && TableTopDownCamera.beginDrag(minecraft, table.getBlockPos(), TableTopDownCamera.KIND_CARD, true);
    }
    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
     double x = event.x(), y = event.y();
     int button = event.button();
        if (button == 0) TableTopDownCamera.releaseDrag();
        if (seatMenu.isOpen()) return true;
        drag=-1;
        return super.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(captured?cursor.x():x,captured?cursor.y():y, event.buttonInfo()));
    }
    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event,double dx,double dy) {
     double x = event.x(), y = event.y();
     int button = event.button();
        if (button == 0 && TableTopDownCamera.drag(minecraft, dx, dy)) return true;
        if (seatMenu.isOpen()) return true;
        return super.mouseDragged(event, dx, dy);
    }

    private void sweep(int h) {
        if (drag<0 || h<0 || h==drag || table.rules.game()==UNO) return;
        for (int i=Math.min(drag,h);i<=Math.max(drag,h);i++) picked.set(order.get(i+fan.offset),dragValue);
        drag=h;
    }

    private final CardArmRenderer.Arms cardArms = new CardArmRenderer.Arms();

    private void arm(GuiGraphicsExtractor c, boolean left, CardArmLayout.Pose pose, float delta) {
        cardArms.extract(c, left, pose, width, height, delta);
    }

    private void face(GuiGraphicsExtractor c,int id,int x,int y,int w) {
        c.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, BallSportsMod.id("textures/card/"+CardFaces.path(table.rules.game(),id)+".png"),
                x,y,0,0,w,w*3/2,96,144,96,144);
    }
    private void line(GuiGraphicsExtractor c,String text,int x,int y,int w,int color) {
        c.text(font,font.plainSubstrByWidth(text,w),x,y,color);
    }
    private void plaque(GuiGraphicsExtractor c,Button b,boolean over) {
        boolean down=pressed==b && System.nanoTime()<pressUntil;
        boolean main=primary.contains(b);
        int x=b.getX(),y=b.getY()+(down?1:over?-1:0),w=b.getWidth();
        int edge=!b.active?0xff807e77:over?0xffffeea4:main?0xffffce68:0xffd6a25b;
        if (over) c.fill(x-1,y-1,x+w+1,y+18,0x99ffb946);
        c.fill(x,y,x+w,y+18,0xff1c100e);
        c.fill(x+1,y+1,x+w-1,y+16,edge);
        c.fillGradient(x+2,y+2,x+w-2,y+15,!b.active?0xff535454:main?0xffcf4926:0xff70402a,
                !b.active?0xff303334:main?0xff761d14:0xff321b19);
        c.fill(x+3,y+2,x+w-3,y+3,down?0x90000000:0x55ffdf94);
        for (int dx:new int[]{2,w-4}) c.fill(x+dx,y+7,x+dx+2,y+10,edge);
        String text=b.getMessage().getString();
        float scale=Math.min(1f,(w-9f)/Math.max(1,font.width(text)));
        c.pose().pushMatrix();
        c.pose().translate(x+w/2f,y+8.5f);
        c.pose().scale(scale,scale);
        c.centeredText(font,text,0,-4,b.active?WHITE:0xFFaaa9a6);
        c.pose().popMatrix();
    }

    private String actor(int i) {
        if (i<0 || i>=table.rules.seats()) return "";
        UUID id=table.occupant(i);
        Player p=id==null?null:minecraft.level.getPlayerByUUID(id);
        String name=table.virtualAiSeat(i) || table.lastRoundVirtualAiSeat(i)
                ?Component.translatable("ballsports.virtual_ai.name",i+1).getString()
                :table.maidSeat(i)?table.maidName(i):p==null?"":p.getName().getString();
        return "#"+(i+1)+" "+font.plainSubstrByWidth(name,54);
    }

    private String points(int[] hand,boolean split) {
        CardDisplay.Score score=new CardDisplay.Score(table.rules,hand,split);
        int half=score.halfPoints;
        String value=half/2+(half%2==0?"":".5");
        return score.status.isEmpty()?value:label(score.status).getString()+" "+value;
    }

    private void ownPoints(GuiGraphicsExtractor c,boolean compact) {
        if (seat<0 || seat>=v.hands.length || v.hands[seat].length==0 || table.rules.layout()!=CardLayout.DEALER) return;
        int[] hand=v.hands[seat];
        int split=v.splitOffset;
        String text=points(hand,false);
        if (split>0 && split<hand.length) {
            boolean first=(v.flags[seat]&3)==1;
            String saved=points(Arrays.copyOf(hand,split),true);
            String current=points(Arrays.copyOfRange(hand,split,hand.length),true);
            text=(first?"› 1  ":"1  ")+(first?current:saved)+"   "+(first?"2  ":"› 2  ")+(first?saved:current);
        }
        text=label("points",text).getString();
        int x=breadth()/2,y=height-(active()?71:46)-size()*3/2;
        if (compact) {
            line(c,text,width/2,5,width/2-6,GOLD);
            return;
        }
        int w=Math.min(x-3,font.width(text)/2+6);
        c.fill(x-w,y-3,x+w,y+11,0xdf102824);
        c.centeredText(font,text,x,y,GOLD);
    }

    private String status(View pub,int i) {
        int flags=pub.flags[i];
        if ((flags&128)!=0) return label("fold").getString();
        switch (table.rules.game()) {
            case DOU_DIZHU:
                return pub.phase==CardRound.Phase.AUCTION?"":label(flags==1?"lord":"farmer").getString();
            case ELEVEN_POINTS:
            case BLACKJACK:
                if (i==0) return label("bank").getString();
                if ((flags&CardRound.BUST)!=0) return label("bust").getString();
                if ((flags&CardRound.STOOD)!=0) return label("stood").getString();
                return flags==0?"":label("split").getString()+" "+(flags&3);
            case UNO: return pub.vulnerable==i?"UNO!":pub.hands[i].length==1?"UNO":"";
            case TEXAS_HOLDEM: return flags==1?label("all_in").getString():i==pub.button?"D":"";
            default: return label((flags&1)==0?"blind_play":"seen").getString();
        }
    }

    private int rail() { return Math.min(146,width/3); }

    private void seats(GuiGraphicsExtractor c,View pub) {
        int x=width-rail(),step=Math.min(25,(height-65)/pub.hands.length);
        int speaking=table.rules.voices() && minecraft.level!=null
                ? table.voiceSubtitle().speakerSeat(minecraft.level.getGameTime()) : -1;
        for (int i=0;i<pub.hands.length;i++) {
            if (table.occupant(i)==null && !table.virtualAiSeat(i) && !table.lastRoundVirtualAiSeat(i)) continue;
            int y=22+i*step;
            boolean turn=i==pub.turn;
            boolean talk=i==speaking;
            c.fill(x,y,width-4,y+step-1,turn?0xe0523921:talk?0xd81f3f3a:0xc0102824);
            c.fill(x,y,x+2,y+step-1,turn?0xfff4be61:talk?0xffffd86b:0xff4a847b);
            if (talk) c.fill(width-6,y,width-4,y+step-1,0xffe5b968);
            line(c,actor(i),x+5,y+2,rail()-42,turn?GOLD:WHITE);
            String count="×"+CardDisplay.count(pub,i);
            int right=width-8-font.width(count);
            c.text(font,count,right,y+step/2-4,turn?GOLD:0xFF82edbf);
            if (right>x+rail()-Math.round(29*CARD_SCALE)) face(c,CardRound.BACK,
                    right-Math.round(10*CARD_SCALE),y+step/2-6,Math.round(8*CARD_SCALE));
            String st=status(pub,i);
            if (table.isHost(table.occupant(i))) {
                String h=label("host_tag").getString();
                st=st.isEmpty()?h:h+" "+st;
            }
            line(c,st,x+5,y+step-11,rail()-42,pub.vulnerable==i?0xFFff8067:GOLD);
        }
    }

    private void recent(GuiGraphicsExtractor c,View pub,CardDisplay.ResultLayout layout) {
        boolean result=layout!=null;
        CardRules.Game game=table.rules.game();
        if (shownPublic!=pub) {
            shownPublic=pub;
            shownCards=CardDisplay.core(game,pub);
            if (game==DOU_DIZHU) shownPattern=CardDisplay.pattern(shownCards);
        }
        int[] cards=shownCards;
        String action=pub.lastAction==null?label("dealt").getString():
                actor(pub.lastSeat)+" "+label(pub.lastAction).getString();
        if (game==DOU_DIZHU && cards.length>0) {
            String lead=actor(pub.leader)+" "+label(shownPattern).getString();
            action=pub.lastAction==PLAY?lead:lead+" · "+action;
        }
        if (game==BLACKJACK || game==ELEVEN_POINTS)
            action=label("upcards",points(cards,false)).getString();
        if (game==UNO && pub.color>=0 && pub.color<4) {
            int top=cards.length==0?-1:cards[0];
            action=label(CardFaces.COLORS[pub.color]).getString()+" · "+label(pub.direction>0?"cw":"ccw").getString()
                    +" · "+(top==53?"+4 ":top%13==12?"+2 ":"")+action;
            if (pub.challengeTarget>=0 && pub.challengeColor>=0 && pub.challengeColor<4)
                action+=" · "+label("uno_challenge_hint",pub.challengeFrom+1,label(CardFaces.COLORS[pub.challengeColor])).getString();
            else if (v!=null && v.allows(PASS) && v.hint.length==1)
                action+=" · "+label("uno_draw_play_hint").getString();
            else if (v!=null && v.allows(JUMP))
                action+=" · "+label("uno_jump_hint").getString();
        }
        int limit=result?width-5:width-rail()-5;
        int y=result?layout.recentY:34;
        if (game==DOU_DIZHU && pub.bottom.length>0) y=result?layout.recentY+33:49;
        int w=Math.round((result && height<270?16:height<300?22:28)*CARD_SCALE);
        if (result) {
            int bottom=height-42;
            if (count()>0) bottom=Math.min(bottom,height-38-size()*3/2-(table.rules.layout()==CardLayout.DEALER?24:0));
            int needed=y-layout.recentY+17+(cards.length==0?0:w*3/2);
            float scale=Math.min(1f,Math.max(0,bottom-layout.recentY)/(float)needed);
            if (layout.compact) {
                int available=height-32-size()*3/2-layout.tipY;
                scale=Math.max(.24f,Math.min(.65f,available/(float)needed));
                limit=(int)((width/2-6)/scale);
            }
            c.pose().pushMatrix();
            c.pose().translate(layout.compact?width/2:0,layout.recentY*(1-scale));
            c.pose().scale(scale,scale);
        }
        int step=Math.min(w+1,(limit-16-w)/Math.max(1,cards.length-1));
        int right=Math.min(limit,Math.max(font.width(action)+16,16+w+step*(cards.length-1)));
        c.fill(5,y,right,y+15+(cards.length==0?0:w*3/2+2),0xda102824);
        c.fill(5,y,7,y+15,0xffe5b968);
        line(c,action,10,y+3,right-12,GOLD);
        for (int i=0;i<cards.length;i++) {
            int x=10+i*step;
            if (game==TEXAS_HOLDEM && cards[i]<0) {
                c.fill(x,y+14,x+w,y+14+w*3/2,0xffc49e62);
                c.fill(x+1,y+15,x+w-1,y+13+w*3/2,0xff174039);
                c.centeredText(font,"◇",x+w/2,y+10+w*3/4,GOLD);
            } else face(c,cards[i],x,y+14,w);
        }
        if (game==DOU_DIZHU && pub.bottom.length>0) {
            int top=result?layout.recentY:22;
            String title=label("bottom").getString();
            int left=10+font.width(title)+5;
            int size=Math.round(16*CARD_SCALE);
            int stride=Math.min(Math.round(17*CARD_SCALE),(limit-left-size)/Math.max(1,pub.bottom.length-1));
            line(c,title,10,top+6,left-12,GOLD);
            for (int i=0;i<pub.bottom.length;i++) face(c,pub.bottom[i],left+i*stride,top,size);
        }
        if (result) c.pose().popMatrix();
    }

    private void renderVoiceSubtitle(GuiGraphicsExtractor c,float delta) {
        if (!table.rules.voices() || minecraft.level==null) return;
        CardVoiceSubtitle sub=table.voiceSubtitle();
        long now=minecraft.level.getGameTime();
        float alpha=sub.alpha(now,delta);
        int a=Math.round(alpha*255f);
        if (a<8 || sub.voice()==null) return;
        Component lineText=Component.translatable("card.ballsports.voice_ui_format",
                ParticipantNames.component(sub.speaker()).withStyle(net.minecraft.ChatFormatting.GOLD),
                Component.translatable(sub.voice().translationKey()).withStyle(net.minecraft.ChatFormatting.WHITE));
        int zoneW=active()?breadth():Math.max(140,width-rail()-8);
        int maxW=Math.min(256,Math.max(128,zoneW-20));
        List<net.minecraft.util.FormattedCharSequence> wrapped=font.split(lineText,maxW-14);
        if (wrapped.isEmpty()) return;
        int lines=Math.min(2,wrapped.size());
        int longest=0;
        for (int i=0;i<lines;i++) longest=Math.max(longest,font.width(wrapped.get(i)));
        int boxW=Math.min(maxW,Math.max(96,longest+16));
        int boxH=6+lines*10+4;
        int handTop=count()>0?y(count()/2)-8:height-(active()?76:54);
        if (seat>=0 && v!=null && seat<v.hands.length && v.hands[seat].length>0
                && table.rules.layout()==CardLayout.DEALER) {
            int pointsTop=height-(active()?71:46)-size()*3/2-6;
            handTop=Math.min(handTop,pointsTop);
        }
        int boxBottom=Math.max(36+boxH,handTop-4);
        int boxTop=boxBottom-boxH;
        int centerX=active()?breadth()/2:Math.max(boxW/2+6,(width-rail())/2);
        int boxX=Math.max(6,Math.min(centerX-boxW/2,Math.max(6,width-rail()-boxW-6)));
        int border=(Math.min(255,Math.round(a*0.92f))<<24)|0xdaa952;
        int bg=(Math.min(255,Math.round(a*0.84f))<<24)|0x0e1f1e;
        int accent=(a<<24)|0xffd86b;
        int textColor=(a<<24)|0xfff6e7;
        c.fill(boxX-1,boxTop-1,boxX+boxW+1,boxTop+boxH+1,border);
        c.fill(boxX,boxTop,boxX+boxW,boxTop+boxH,bg);
        c.fill(boxX,boxTop,boxX+2,boxTop+boxH,accent);
        for (int i=0;i<lines;i++) {
            c.text(font,wrapped.get(i),boxX+7,boxTop+5+i*10,textColor);
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor c,int mx,int my,float delta) {
        boolean result=v!=null && v.phase==CardRound.Phase.RESULT;
        pointer();
        if (captured) {
            mx=cursor.x();
            my=cursor.y();
        }
        CardDisplay.ResultLayout layout=result?new CardDisplay.ResultLayout(width,height,table.rules.seats()):null;
        if (!table.playing()) c.fill(0,0,width,result?layout.balanceY:92,0xb810252a);
        String state=label(v==null?"lobby":v.phase).getString();
        if (v!=null && v.turn>=0) state+="  #"+(v.turn+1)+"   "+label("stake_now",v.price).getString();
        if (v!=null && table.rules.game()==ZHA_JIN_HUA) state=label("lap",v.lap).getString()+" · "+state;
        boolean compactPoints=result && layout.compact && table.rules.layout()==CardLayout.DEALER;
        line(c,label(table.rules.game()).getString()+" · "+state,6,5,compactPoints?width/2-10:width-35,GOLD);
        if (v!=null && v.color>=0 && v.color<4) c.fill(width-27,4,width-6,14,0xff000000|CardFaces.TINT[v.color]);
        long ticks=Math.max(0,table.deadline()-minecraft.level.getGameTime());
        c.fill(0,17,(int)(width*Math.min(600,ticks)/600),19,ticks<100?0xffee7559:0xff68debe);
        if (!table.playing()) for (int i=0;i<table.rules.seats();i++) {
            UUID id=table.occupant(i);
            Player p=id==null?null:minecraft.level.getPlayerByUUID(id);
            String name=table.virtualAiSeat(i) || table.lastRoundVirtualAiSeat(i)
                    ?Component.translatable("ballsports.virtual_ai.name",i+1).getString()
                    :table.maidSeat(i)?table.maidName(i):p==null?id==null?"—":"…":p.getName().getString();
            boolean host=id!=null && table.isHost(id);
            if (host) name=label("host_tag").getString()+" "+name;
            String prefix=(i==seat?"›":"")+(i+1)+(table.ready(i)?"✓":"");
            String score="";
            if (v!=null && i<v.hands.length) {
                if (table.rules.game()==DOU_DIZHU && v.flags[i]==1) prefix+="★";
                if (table.rules.game()==TEXAS_HOLDEM && i==v.button) prefix+="D";
                score=result?(v.net[i]>0?"+":"")+v.net[i]:(v.flags[i]&128)!=0?"×":v.hands[i].length+" / "+v.paid[i];
            }
            int left=5+(i%2)*(width/2),top=23+i/2*12;
            if (result) {
                int[] cards=i<v.hands.length?v.hands[i]:new int[0];
                int shown=cards.length>0 && (cards[0]>=0 || cards[cards.length-1]>=0)?Math.min(6,cards.length):0;
                int scoreWidth=font.width(score);
                int scoreX=layout.scoreX(scoreWidth),cardsX=layout.cardsX(shown,scoreWidth);
                int cardY=layout.cardY(i),textY=cardY+(layout.cardHeight-9)/2;
                line(c,prefix+" "+name,left,textY,cardsX-4,host?0xffffd86b:WHITE);
                for (int j=0;j<shown;j++) face(c,cards[j],left+cardsX+j*layout.step(shown,scoreWidth),cardY,layout.cardWidth);
                line(c,score,left+scoreX,textY,layout.columnWidth-scoreX,i<v.net.length && v.net[i]<0?0xFFff9386:0xFF82edbf);
                continue;
            }
            int space=width/2-59;
            if (v!=null && i<v.hands.length && v.hands[i].length!=0) {
                int[] cards=v.hands[i];
                int shown=Math.min(6,cards.length);
                if (cards[0]>=0 || cards[cards.length-1]>=0) {
                    space-=shown*pitch()+2;
                    for (int j=0;j<shown;j++) face(c,cards[j],left+space+2+j*pitch(),top-1,
                            Math.round(8*CARD_SCALE));
                }
            }
            line(c,prefix+" "+name,left,top,space,host?0xffffd86b:v!=null && i==v.turn?GOLD:WHITE);
            line(c,score,left+width/2-57,top,51,result && v.net[i]<0?0xFFff9386:0xFF82edbf);
        }
        Component tip=label("help_"+table.rules.game().name().toLowerCase(Locale.ROOT));
        int footerWidth=result && layout.compact?width/2:width;
        if (!table.playing()) line(c,tip.getString(),6,result?layout.tipY:72,footerWidth-12,WHITE);
        if (result && seat>=0 && seat<v.net.length) {
            int deltaChips=v.net[seat];
            String net=(deltaChips>0?"+":"")+deltaChips;
            Component text=label("balance",net,table.itemNet(seat));
            int half=Math.min(106,footerWidth/2-4);
            c.fill(footerWidth/2-half,layout.balanceY,footerWidth/2+half,layout.balanceY+17,0xff183d39);
            c.centeredText(font,font.plainSubstrByWidth(text.getString(),half*2-4),
                    footerWidth/2,layout.balanceY+4,GOLD);
        } else if (table.playing() && v!=null) {
            String detail="";
            if (table.rules.game()==TEXAS_HOLDEM || table.rules.game()==ZHA_JIN_HUA)
                detail=label("pot",CardDisplay.pot(v)).getString();
            if (seat>=0 && seat<v.flags.length) {
                if (table.rules.game()==ZHA_JIN_HUA) {
                    int call=v.price*((v.flags[seat]&1)==0?1:2);
                    detail+="   "+label("duel_cost",call,call*2).getString();
                }
            }
            if (System.nanoTime()<notice) {
                detail=label("no_play").getString();
                if (table.rules.game()==DOU_DIZHU && v.bottom.length>0) {
                    line(c,detail,6,69+(height<300?33:42),width-rail()-12,GOLD);
                    detail="";
                }
            }
            line(c,detail,6,22,width-rail()-12,GOLD);
        } else if (!table.playing()) {
            Component help=table.rules.wagering()?label("escrow",table.rules.multiplier(),
                    table.stakeCost(CardRound.liability(table.rules,Math.max(0,seat))),table.stakeName()):label("free");
            line(c,help.getString(),6,result?layout.balanceY:82,footerWidth-12,GOLD);
        }
        if (v!=null) {
            if ((table.playing() || result) && table.display()!=null) {
                recent(c,table.display(),layout);
                if (!result) seats(c,table.display());
            }
            int h=hover(mx,my);
            sweep(h);
            if (hovered!=h) { hovered=h; liftStart=System.nanoTime(); }
            int lift=(int)(6*CardLayout.smooth((System.nanoTime()-liftStart)/95000000.0));
            boolean arms=captured && count()>0 && minecraft.player.getVehicle() instanceof CardSeatEntity
                    && table.getBlockPos().equals(((CardSeatEntity)minecraft.player.getVehicle()).center())
                    && minecraft.options.getCameraType().isFirstPerson() && minecraft.getCameraEntity()==minecraft.player
                    && !minecraft.gameRenderer.mainCamera().isDetached() && !minecraft.player.isInvisible()
                    && !TableTopDownCamera.isTopDownOrBlending();
            boolean slim=arms && minecraft.player.getSkin().model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
            double aspect=arms ? (double)minecraft.getWindow().getScreenWidth()/Math.max(1,minecraft.getWindow().getScreenHeight()) : 16.0/9.0;
            if (arms) {
                int mid=count()/2;
                int fanCenterX=(x(0)+x(count()-1)+size())/2;
                int fanBottomY=y(mid)+size()*3/2;
                arm(c,true,CardArmLayout.leftArm(width,height,aspect,fanCenterX,fanBottomY,slim),delta);
            }
            double remaining=1-CardLayout.smooth((System.nanoTime()-fanStart)/145000000.0);
            for (int i=0;i<count();i++) {
                int id=order.get(i+fan.offset),y=y(i)-(i==h?lift:0);
                float angle=(2f*i-count()+1)/Math.max(1,count()-1)*.085f;
                int pivotX=x(i)+size()/2,pivotY=y+size()*3/2;
                c.pose().pushMatrix();
                if (remaining>0 && i<slide.length) c.pose().translate((float)(slide[i]*remaining),0);
                c.pose().translate(pivotX,pivotY);
                c.pose().rotate(i==h?0:angle);
                c.pose().translate(-pivotX,-pivotY);
                if (picked.get(id)) c.fill(x(i)-2,y-2,x(i)+size()+2,y+size()*3/2+2,0xffffd364);
                face(c,v.hands[seat][id],x(i),y,size());
                c.pose().popMatrix();
            }
            if (remaining==0 && h>=0 && spacing()<size()) face(c,v.hands[seat][order.get(h+fan.offset)],x(h),y(h)-lift,size());
            if (arms) {
                float pick=table.gesture(seat,delta,false);
                float flick=table.gesture(seat,delta,true);
                int hx=h>=0?x(h):0;
                int hy=h>=0?y(h)-lift:0;
                arm(c,false,CardArmLayout.rightArm(width,height,aspect,mx,my,hx,hy,size(),h>=0,pick,flick,slim),delta);
            }
        }
        if (v!=null) ownPoints(c,result && layout.compact);
        renderVoiceSubtitle(c,delta);
        boolean hot=hovered>=0;
        for (Button b:buttons) {
            boolean over=!seatMenu.isOpen() && b.active && b.isMouseOver(mx,my);
            hot|=over;
            plaque(c,b,over);
        }
        if (seatMenu.isOpen()) {
            CardScreen.renderSeatMenu(c,font,minecraft.level,table,seatMenu,seatPanelRect(),
                    table.rules.seats(),minecraft.player.getUUID(),mx,my,seatNotice,seatNoticeUntil);
        }
        if (seat>=0 || table.playing()) renderViewToggleHint(c);
        if (captured) {
            c.pose().pushMatrix();
            c.nextStratum();
            c.pose().translate(mx,my);
            int r=hot?4:3;
            for (int i=-r;i<=r;i++) {
                int w=r-Math.abs(i);
                c.fill(-w-1,i+r,w+2,i+r+1,0xff241523);
                c.fill(-w,i+r,w+1,i+r+1,hot?0xffffcc61:0xfff1efe0);
            }
            c.fill(0,2*r+1,1,2*r+4,0xfff7ab56);
            c.pose().popMatrix();
        }
    }

    private void renderViewToggleHint(GuiGraphicsExtractor c) {
        Component hint=seat>=0
                ? TableTopDownCamera.hudToggleHintText().copy().append(" · ").append(TableTopDownCamera.hudZoomHintText())
                : TableTopDownCamera.hudZoomHintText();
        int bw=font.width(hint)+10;
        int bx=width-bw-6;
        int by=height-20-19*((Math.max(1,buttons.size())-1)/Math.max(1,Math.min(Math.max(5,width/(active()?46:60)),Math.max(1,buttons.size()))))-17;
        by=Math.min(by,height-36);
        c.fill(bx-1,by-1,bx+bw+1,by+14,0xaa9a7a3e);
        c.fill(bx,by,bx+bw,by+13,0xb80e1f1e);
        c.text(font,hint,bx+5,by+3,
                (TableTopDownCamera.isTopDownEnabled() || TableTopDownCamera.isZoomed())?0xffffe38a:0xffcfe4db);
    }
}
