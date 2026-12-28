package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.core.client.WagerNotice;
import io.github.hiroaaaa.ballsports.core.match.ParticipantNames;
import io.github.hiroaaaa.ballsports.card.CardLayout;
import io.github.hiroaaaa.ballsports.card.CardRound;
import io.github.hiroaaaa.ballsports.card.CardRules;
import io.github.hiroaaaa.ballsports.card.CardSeatMenu;
import io.github.hiroaaaa.ballsports.card.CardSettingsMenu;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.ForceEndConfirmState;
import io.github.hiroaaaa.ballsports.core.util.WagerItems;
import io.github.hiroaaaa.ballsports.card.Monopoly;
import java.util.Locale;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.SeatExitGuard;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongDifficulty;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;

public final class CardScreen extends Screen {
    private final CardTableBlockEntity table;
    public final WagerNotice wagerNotice = new WagerNotice();
    private final CardSettingsMenu menu = new CardSettingsMenu();
    private final CardSeatMenu seatMenu = new CardSeatMenu();
    private int x, y, revision, pendingSeats, pendingTicks;
    private int hotbarMask;
    private boolean moving, more, panel;
    /** Force-end arming window survives table sync packets, animation ticks, and phase transitions. */
    private final ForceEndConfirmState stopConfirm = new ForceEndConfirmState();
    private CardRules.Game pendingGame;
    private MaidPingPongDifficulty pendingDifficulty;
    private String seatNotice;
    private long seatNoticeUntil;
    private static final java.io.File CONFIG=new java.io.File(Minecraft.getInstance().gameDirectory,"config/ballsports-card-pointer.txt");
    static double sensitivity=loadSensitivity();

    private static double loadSensitivity() {
        try (java.io.BufferedReader reader=java.nio.file.Files.newBufferedReader(CONFIG.toPath())) {
            return Math.max(50,Math.min(200,Integer.parseInt(reader.readLine())))/100.;
        } catch (java.io.IOException | NumberFormatException ignored) { return 1; }
    }

    public BlockPos tablePos() { return table.getBlockPos(); }

    @Override public void removed() {
        TableTopDownCamera.screenClosed();
        stopConfirm.reset();
        if (table.board()) return;
        try {
            java.nio.file.Files.createDirectories(CONFIG.toPath().getParent());
            java.nio.file.Files.write(CONFIG.toPath(),java.util.Collections.singletonList(String.valueOf(Math.round(sensitivity*100))));
        } catch (java.io.IOException failure) {
            io.github.hiroaaaa.ballsports.BallSportsMod.LOGGER.warn("Cannot save card cursor sensitivity",failure);
        }
    }
    private final List<UUID> ids=new ArrayList<>();
    private final List<String> labels=new ArrayList<>();
    private int selected,page;

    static void registerRoster() {
        BallSportsServices.client().registerS2C(CardTableBlockEntity.ROSTER,buf->{
            BlockPos pos=buf.readBlockPos();
            int count=buf.readVarInt();
            List<UUID> ids=new ArrayList<>();
            List<String> names=new ArrayList<>();
            for (int i=0;i<count;i++) {
                ids.add(buf.readUUID());
                String name=ParticipantNames.display(buf.readUtf());
                names.add(MaidPingPongDifficulty.byId(buf.readByte()).label().getString()+" · "+name);
            }
            Minecraft mc=Minecraft.getInstance();
            mc.execute(()->{
                if (!(mc.gui.screen() instanceof CardScreen)) return;
                CardScreen screen=(CardScreen)mc.gui.screen();
                if (!screen.table.getBlockPos().equals(pos)) return;
                screen.ids.clear();
                screen.labels.clear();
                screen.ids.addAll(ids);
                screen.labels.addAll(names);
                screen.selected=screen.page=0;
                screen.rebuildWidgets();
            });
        });
    }

    private void manage(int action,int seat) {
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION,buf->{
            buf.writeBlockPos(table.getBlockPos());
            buf.writeInt(revision);
            buf.writeByte(action);
            if (action==29 || action==30) buf.writeByte(seat);
            if (action==29) buf.writeUUID(ids.get(selected));
        });
    }

    private void control(int left,int top,int width,String text,Runnable run,boolean active) {
        addRenderableWidget(Button.builder(Component.literal(font.plainSubstrByWidth(text,width-6)),b->run.run())
                .bounds(x+left,y+top,width,17).build()).active=active;
    }

    private boolean stopArmed() {
        return stopConfirm.isArmed(System.currentTimeMillis());
    }

    /** First press arms the confirmation for a fixed window, second press inside it ends the round. */
    private void pressStop() {
        if (stopConfirm.press(System.currentTimeMillis())) {
            manage(19, 0);
        } else if (minecraft != null && minecraft.player != null) {
            minecraft.player.sendOverlayMessage(label("confirm_stop_hint"));
        }
        rebuildWidgets();
    }

    private void stopControl(int left, int width, boolean enabled) {
        if (!enabled) stopConfirm.reset();
        control(left, 180, width, label(stopArmed() ? "confirm_stop" : "stop").getString(), this::pressStop, enabled);
    }

    private void joinFromSettings() {
        manage(23, 0);
        if (CardTableBlockEntity.openGame != null) CardTableBlockEntity.openGame.accept(table);
        else onClose();
    }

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

    private final SeatExitGuard exitGuard=new SeatExitGuard();

    private void airControls() {
        boolean edit=canEditStructure();
        Monopoly g=table.mono;
        for (int i=0;i<4;i++) {
            int bit=i;
            String key="air.ballsports.option"+i;
            String text=Component.translatable(key).getString();
            if (table.party!=null) {
                if (i<2) control(10,47+20*i,175,Component.translatable("party.ballsports.opt"+i,
                        i==0?table.party.limit:table.party.initial).getString(),
                        ()->sendDirect(CardTableBlockEntity.AIR_ACTION,bit+1),edit);
            } else if (g!=null) {
                Object optionValue=i==0?g.initial:i==1?g.salary:i==2?
                        (g.limit==0?"∞":g.limit):Component.translatable(g.entertainmentMode
                        ?"mono.ballsports.build_fun":"mono.ballsports.build_standard");
                String option=Component.translatable("mono.ballsports.opt"+i,optionValue).getString();
                control(10,47+20*i,175,option,()->sendDirect(CardTableBlockEntity.AIR_ACTION,bit+1),edit);
            } else control(10,47+20*i,175,((table.air.options>>i&1)!=0?"[+] ":"[-] ")+text,
                    ()->sendDirect(CardTableBlockEntity.AIR_ACTION,1+bit),edit);
            UUID id=table.occupant(i);
            Player p=id==null?null:minecraft.level.getPlayerByUUID(id);
            String name=table.virtualAiSeat(i)?Component.translatable("ballsports.virtual_ai.name",i+1).getString()
                    :table.maidSeat(i)?table.maidName(i):p==null?label("vacant").getString():p.getName().getString();
            if (i<table.rules.seats()) control(190,47+20*i,110,"#"+(i+1)+" "+name,()->{},false);
        }
        control(10,128,82,table.rules.maidDifficulty().label().getString(),
                ()->sendDirect(CardTableBlockEntity.AIR_ACTION,5),edit);
        control(94,128,91,Component.translatable("board.ballsports.speed"+(table.fast?1:0)).getString(),
                ()->sendDirect(CardTableBlockEntity.AIR_ACTION,200),edit);
        if (showMaidRoster()) control(190,128,110,label("maid").getString(),()->{panel=true;rebuildWidgets();manage(28,0);},edit);
        control(10,151,140,Component.translatable("air.ballsports.join").getString(),()->manage(23,0),edit && mountedSeat()<0);
        control(155,151,145,Component.translatable("air.ballsports.start").getString(),
                ()->{ sendDirect(CardTableBlockEntity.AIR_ACTION,0); onClose(); },edit);
        boolean boardActive=(table.party!=null?table.party.mask:g==null?table.air.mask:g.mask)!=0 || table.playing() || table.virtualAiMask()!=0;
        stopControl(10,140,boardActive && canStopTable());
        control(155,180,145,Component.translatable("gui.done").getString(),this::onClose,true);
    }

    private boolean showMaidRoster() {
        if (BallSportsServices.hasMaidMod()) return true;
        // Existing assignments can still be cleared after removing the optional mod.
        for (int seat = 0; seat < table.rules.seats(); seat++) {
            if (table.maidSeat(seat)) return true;
        }
        return false;
    }

    private void roster() {
        control(9,26,106,label("scan").getString(),()->manage(28,0),true);
        control(117,26,22,"‹",()->{ page--; rebuildWidgets(); },page>0);
        control(141,26,22,"›",()->{ page++; rebuildWidgets(); },(page+1)*8<ids.size());
        for (int i=0;i<8;i++) {
            int entry=page*8+i,seat=i;
            if (entry<ids.size()) control(9,47+i*19,154,(selected==entry?"▶ ":"")+labels.get(entry),
                    ()->{ selected=entry; rebuildWidgets(); },true);
            if (i>=table.rules.seats()) continue;
            boolean bound=table.maidSeat(i),empty=table.occupant(i)==null;
            String name=bound?table.rules.maidDifficulty().label().getString()+" · "+table.maidName(i)
                    :label(empty?"vacant":"human").getString();
            control(169,47+i*19,132,"#"+(i+1)+(bound?" × ":" + ")+name,
                    ()->manage(bound?30:29,seat),bound || empty && !ids.isEmpty());
        }
        control(169,26,132,label("back").getString(),()->{ panel=false; rebuildWidgets(); },true);
    }

    public CardScreen(CardTableBlockEntity table) {
        super(label("title"));
        this.table = table;
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("card.ballsports." + key, args);
    }

    private void button(int left, int top, int width, Component text, int action, boolean enabled) {
        addRenderableWidget(Button.builder(text, button -> {
            wagerNotice.clear();
            BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION, buf -> {
                buf.writeBlockPos(table.getBlockPos());
                buf.writeInt(revision);
                buf.writeByte(action);
            });
        }).bounds(x+left, y+top, width, 18).build()).active = enabled;
    }

    private CardRules.Game displayGame() {
        return pendingGame != null ? pendingGame : table.rules.game();
    }

    private int displaySeats() {
        return pendingSeats > 0 ? pendingSeats : table.rules.seats();
    }

    private MaidPingPongDifficulty displayDifficulty() {
        return pendingDifficulty != null ? pendingDifficulty : table.rules.maidDifficulty();
    }

    private boolean canEditStructure() {
        return table.rules.canSwitch(table.playing(),table.locked()) && !moving;
    }

    private boolean canEditDifficulty() {
        UUID local = minecraft.player == null ? null : minecraft.player.getUUID();
        return !table.playing() || (local != null && table.seat(local) >= 0)
                || table.allMaids() || (minecraft.player != null && minecraft.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER));
    }

    private boolean canSwitchSeats() {
        return !table.playing() && minecraft.player != null
                && (table.seat(minecraft.player.getUUID()) >= 0 || table.canManageAsSpectator(minecraft.player.getUUID()));
    }

    private boolean effectiveHost(UUID id) {
        return id != null && (table.isHost(id) || table.canManageAsSpectator(id));
    }

    private boolean canStopTable() {
        if (minecraft.player == null) return false;
        UUID id = minecraft.player.getUUID();
        return table.canManageAsSpectator(id) || table.isHost(id)
                || (table.seat(id) >= 0 && table.host() == null)
                || minecraft.player.isCreative() || minecraft.player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    private boolean[] occupiedSeats(int count) {
        boolean[] occupied = new boolean[count];
        for (int i = 0; i < count; i++) {
            occupied[i] = table.occupant(i) != null;
        }
        return occupied;
    }

    private void sendDirect(int action, int value) {
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION, buf -> {
            buf.writeBlockPos(table.getBlockPos());
            buf.writeInt(revision);
            buf.writeByte(action);
            buf.writeByte(value);
        });
    }

    private void sendSeatOp(int from, int to) {
        BallSportsServices.PLATFORM.sendToServer(CardTableBlockEntity.ACTION, buf -> {
            buf.writeBlockPos(table.getBlockPos());
            buf.writeInt(revision);
            buf.writeByte(CardTableBlockEntity.ACTION_SEAT_OP);
            buf.writeByte(from);
            buf.writeByte(to);
        });
    }

    private void applyGameChoice(CardRules.Game chosen, int clampedSeats) {
        pendingGame = chosen;
        pendingSeats = clampedSeats;
        pendingTicks = 20;
        more = false;
        if (chosen != table.rules.game()) {
            sendDirect(CardTableBlockEntity.ACTION_SET_GAME, chosen.ordinal());
        }
        rebuildWidgets();
    }

    private void applySeatChoice(int chosenSeats) {
        pendingGame = displayGame();
        pendingSeats = chosenSeats;
        pendingTicks = 20;
        if (chosenSeats != table.rules.seats()) {
            sendDirect(CardTableBlockEntity.ACTION_SET_SEATS, chosenSeats);
        }
        rebuildWidgets();
    }

    private void applyDifficultyChoice(MaidPingPongDifficulty chosen) {
        pendingDifficulty = chosen;
        pendingTicks = 20;
        if (chosen != table.rules.maidDifficulty()) {
            sendDirect(CardTableBlockEntity.ACTION_SET_DIFFICULTY, chosen.id);
        }
        rebuildWidgets();
    }

    @Override protected void init() {
        x = (width-310)/2;
        y = (height-226)/2;
        if (revision!=table.revision()) {
            pendingGame=null;
            pendingSeats=0;
            pendingDifficulty=null;
            pendingTicks=0;
        }
        revision = table.revision();
        moving = table.progress(0)<1;
        if (table.board()) exitGuard.opened(sneakDown());
        if (panel) { menu.close(); seatMenu.close(); roster(); return; }
        boolean edit = !table.locked();
        boolean structureEditable = canEditStructure();
        boolean difficultyEditable = canEditDifficulty();
        boolean switchEditable = canSwitchSeats();
        if (!structureEditable && menu.active() != CardSettingsMenu.Kind.DIFFICULTY) menu.close();
        if (!difficultyEditable && menu.active() == CardSettingsMenu.Kind.DIFFICULTY) menu.close();
        if (!switchEditable) seatMenu.close();
        else seatMenu.validateSelection(displaySeats(), occupiedSeats(displaySeats()));
        CardRules rules = table.rules;
        CardRules.Game activeGame = displayGame();
        int activeSeats = displaySeats();
        CardSettingsMenu.Rect modeRect = CardSettingsMenu.gameButtonRect(x, y);
        String modeLabel = CardSettingsMenu.triggerLabel(
                label(activeGame.name().toLowerCase(Locale.ROOT)).getString(),
                menu.active() == CardSettingsMenu.Kind.GAME);
        addRenderableWidget(Button.builder(
                Component.literal(font.plainSubstrByWidth(modeLabel, modeRect.w - 6)),
                b -> { seatMenu.close(); menu.toggle(CardSettingsMenu.Kind.GAME, canEditStructure()); rebuildWidgets(); })
                .bounds(modeRect.x, modeRect.y, modeRect.w, modeRect.h).build()).active = structureEditable;
        CardSettingsMenu.Rect seatRect = CardSettingsMenu.seatButtonRect(x, y);
        String seatLabel = CardSettingsMenu.triggerLabel(
                label("seats", activeSeats).getString(),
                menu.active() == CardSettingsMenu.Kind.SEATS);
        addRenderableWidget(Button.builder(
                Component.literal(font.plainSubstrByWidth(seatLabel, seatRect.w - 6)),
                b -> { seatMenu.close(); menu.toggle(CardSettingsMenu.Kind.SEATS, canEditStructure()); rebuildWidgets(); })
                .bounds(seatRect.x, seatRect.y, seatRect.w, seatRect.h).build()).active = structureEditable;
        if (table.board()) { airControls(); return; }
        CardSettingsMenu.Rect switchRect = CardSettingsMenu.switchSeatButtonRect(x, y);
        String switchLabel = CardSettingsMenu.triggerLabel(label("switch").getString(), seatMenu.isOpen());
        addRenderableWidget(Button.builder(
                Component.literal(font.plainSubstrByWidth(switchLabel, switchRect.w - 6)),
                b -> { menu.close(); seatMenu.toggle(canSwitchSeats()); rebuildWidgets(); })
                .bounds(switchRect.x, switchRect.y, switchRect.w, switchRect.h).build()).active = switchEditable;
        CardSettingsMenu.Rect diffRect = CardSettingsMenu.difficultyButtonRect(x, y);
        String diffLabel = CardSettingsMenu.triggerLabel(
                label("maid_difficulty", displayDifficulty().label().getString()).getString(),
                menu.active() == CardSettingsMenu.Kind.DIFFICULTY);
        addRenderableWidget(Button.builder(
                Component.literal(font.plainSubstrByWidth(diffLabel, diffRect.w - 6)),
                b -> { seatMenu.close(); menu.toggle(CardSettingsMenu.Kind.DIFFICULTY, canEditDifficulty()); rebuildWidgets(); })
                .bounds(diffRect.x, diffRect.y, diffRect.w, diffRect.h).build()).active = difficultyEditable;
        int i=0;
        boolean pages=activeGame.options().length>3;
        if (!pages) more=false;
        if (pages) addRenderableWidget(Button.builder(Component.literal(more?"‹":"›"), b -> {
            more=!more;
            rebuildWidgets();
        }).bounds(x+157,y+51,22,58).build());
        boolean optionsEditable = edit && (pendingGame == null || pendingGame == rules.game());
        for (CardRules.Rule option : activeGame.options()) {
            int value = rules.value(option);
            Component display = option.toggle() ? label(value==1 ? "on" : "off") : Component.literal(Integer.toString(value));
            if (more==(i>=3)) button(9,51+i%3*20,pages?145:170,label(option.name().toLowerCase(Locale.ROOT),display),
                    i<3?3+i:17+i,optionsEditable);
            i++;
        }
        boolean editStake = edit || !table.playing() && !rules.wagering() && mountedSeat() >= 0;
        button(9,117,112,label("bets",label(rules.wagering() ? "on" : "off")),6,editStake);
        button(125,117,54,Component.literal("×"+rules.multiplier()),7,edit);
        hotbarMask = WagerItems.hotbarMask(minecraft.player);
        for (i=0;i<9;i++) button(9+i*19,154,18,Component.empty(),10+i,editStake && (hotbarMask & 1<<i)!=0);
        boolean seated = minecraft.player != null && table.seat(minecraft.player.getUUID()) >= 0;
        boolean canJoinEmpty = !seated && !table.playing() && table.emptySeatCount() > 0;
        boolean mine=false;
        for (i=0;i<rules.seats();i++) mine |= table.ready(i) && minecraft.player.getUUID().equals(table.occupant(i));
        if (canJoinEmpty) {
            if (table.locked() && !mine) {
                control(9, 180, 83, label("join_seat").getString(), this::joinFromSettings, !moving);
                stopControl(95, 84, canStopTable());
            } else if (table.seatedHumanCount()==0 && !table.playing()) {
                stopConfirm.reset();
                control(9, 180, 83, label("join_seat").getString(), this::joinFromSettings, !moving);
                control(95, 180, 84, "▶ "+label(table.canStartAllMaids()?"start_all_maids":"start_with_ai").getString(), ()->{ manage(31,0); onClose(); }, !moving);
            } else if (table.display()!=null) {
                control(9, 180, 83, label("join_seat").getString(), this::joinFromSettings, !moving);
                stopControl(95, 84, canStopTable());
            } else if (rules.wagering()) {
                stopConfirm.reset();
                control(9, 180, 83, label("join_seat").getString(), this::joinFromSettings, !moving);
                button(95, 180, 84, label("deposit"), 8, !moving);
            } else {
                stopConfirm.reset();
                control(9, 180, 170, label("join_seat").getString(), this::joinFromSettings, !moving);
            }
        } else if (!table.playing() && seated && rules.wagering()) {
            boolean canStop = !mine && table.locked() && canStopTable();
            button(9,180,canStop ? 83 : 170,label(mine ? "cancel" : "ready"),8,!moving);
            if (canStop) stopControl(95,84,true);
            else stopConfirm.reset();
        } else if (table.playing() || table.locked() && !mine) {
            stopControl(9, 170, canStopTable());
        } else if (table.seatedHumanCount()==0 && !table.playing()) {
            stopConfirm.reset();
            control(9,180,170,"▶ "+label(table.canStartAllMaids()?"start_all_maids":"start_with_ai").getString(),()->{ manage(31,0); onClose(); },!moving);
        } else if (table.display()!=null) {
            stopControl(9, 170, canStopTable() || table.seat(minecraft.player.getUUID())>=0);
        } else {
            stopConfirm.reset();
            button(9,180,170,label(mine ? "cancel" : "deposit"),8,rules.wagering() && !moving);
        }
        addRenderableWidget(new net.minecraft.client.gui.components.AbstractSliderButton(x+9,y+202,170,17,
                label("pointer",Math.round(sensitivity*100)),(sensitivity-.5)/1.5) {
            @Override protected void updateMessage() { setMessage(label("pointer",Math.round(sensitivity*100))); }
            @Override protected void applyValue() { sensitivity=Math.round(50+150*value)/100.; }
        });
        button(187,66,114,label("spectators",label(rules.spectators()?"on":"off")),CardRules.SPECTATORS,edit);
        button(133,5,82,label("sounds",label(rules.sounds()?"on":"off")),CardRules.SOUNDS,true);
        button(218,5,83,label("voices",label(rules.voices()?"on":"off")),CardRules.VOICES,true);
        button(187,202,114,label("speed",label("speed_"+rules.speed().name().toLowerCase(Locale.ROOT))),
                CardRules.SPEED,true);
        boolean roster = showMaidRoster();
        if (roster) control(187,180,74,label("maid").getString(),()->{ panel=true; rebuildWidgets(); manage(28,0); },true);
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(x+(roster ? 263 : 187),y+180,roster ? 38 : 114,18).build());
    }

    @Override public void tick() {
        if (table.board()) exitGuard.observeRelease(sneakDown());
        if (table.isRemoved() || minecraft.player.distanceToSqr(table.getBlockPos().getX()+.5,
                table.getBlockPos().getY()+.5,table.getBlockPos().getZ()+.5)>64) onClose();
        else {
            if (pendingTicks > 0 && --pendingTicks == 0) {
                pendingGame = null;
                pendingSeats = 0;
                pendingDifficulty = null;
                rebuildWidgets();
                return;
            }
            if (!panel && menu.isOpen() && (menu.active() == CardSettingsMenu.Kind.DIFFICULTY
                    ? !canEditDifficulty() : !canEditStructure())) {
                menu.close();
                rebuildWidgets();
                return;
            }
            if (!panel && seatMenu.isOpen() && !canSwitchSeats()) {
                seatMenu.close();
                rebuildWidgets();
                return;
            }
            if (revision!=table.revision() || moving!=(table.progress(0)<1)
                    || !panel && !table.board() && hotbarMask!=WagerItems.hotbarMask(minecraft.player)) rebuildWidgets();
            if (!panel && !table.board() && !table.playing() && table.rules.wagering() && mountedSeat()>=0)
                wagerNotice.checkSlots(CardTableBlockEntity.ACTION,table.getBlockPos(),table.revision(),
                        minecraft.player.getInventory(),table.stakeItem());
            boolean nothingActive = !table.playing() && !table.locked() && table.virtualAiMask()==0 && table.display() == null
                    && (table.party!=null?table.party.mask==0:table.mono!=null?table.mono.mask==0:table.air==null || table.air.mask==0);
            if (stopConfirm.expireIfNeeded(System.currentTimeMillis()) || (nothingActive && stopConfirm.isArmed(System.currentTimeMillis()))) {
                if (nothingActive) stopConfirm.reset();
                rebuildWidgets();
            }
        }
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
     double mx = event.x(), my = event.y();
     int button = event.button();
        if (!panel && seatMenu.isOpen()) {
            int activeSeats = displaySeats();
            UUID local = minecraft.player.getUUID();
            CardSettingsMenu.Rect seatPanel = seatMenu.panelRect(x + 135, y + 46, width, height, activeSeats, effectiveHost(local));
            CardSettingsMenu.Rect trigger = CardSettingsMenu.switchSeatButtonRect(x, y);
            CardSeatMenu.Action sel = seatMenu.handleClick(
                    mx, my, button, seatPanel, trigger, activeSeats,
                    table.seat(local), effectiveHost(local), table.playing(), occupiedSeats(activeSeats));
            if (sel.outcome == CardSeatMenu.Outcome.MOVE_OR_SWAP) {
                sendSeatOp(sel.fromSeat, sel.toSeat);
                seatMenu.close();
                rebuildWidgets();
            } else if (sel.outcome == CardSeatMenu.Outcome.REMOVE_SEAT) {
                sendDirect(CardTableBlockEntity.ACTION_SEAT_REMOVE, sel.fromSeat);
                rebuildWidgets();
            } else if (sel.outcome == CardSeatMenu.Outcome.DENIED_OCCUPIED) {
                seatNotice = label("seat_occupied_denied").getString();
                seatNoticeUntil = System.nanoTime() + 2000000000L;
            } else if (sel.outcome == CardSeatMenu.Outcome.SELECT_SOURCE
                    || sel.outcome == CardSeatMenu.Outcome.CLEAR_SOURCE
                    || sel.outcome == CardSeatMenu.Outcome.CONSUMED_CLOSE) {
                rebuildWidgets();
            }
            return true;
        }
        if (!panel && menu.isOpen()) {
            CardSettingsMenu.Selection sel = menu.handleClick(
                    mx, my, button, x, y, displayGame(), displaySeats(),
                    canEditStructure(), canEditDifficulty());
            if (sel.outcome == CardSettingsMenu.Outcome.SELECT_GAME) {
                applyGameChoice(sel.game, sel.seats);
            } else if (sel.outcome == CardSettingsMenu.Outcome.SELECT_SEATS) {
                applySeatChoice(sel.seats);
            } else if (sel.outcome == CardSettingsMenu.Outcome.SELECT_DIFFICULTY) {
                applyDifficultyChoice(sel.difficulty);
            } else if (sel.outcome == CardSettingsMenu.Outcome.CONSUMED_CLOSE
                    || sel.outcome == CardSettingsMenu.Outcome.CONSUMED_SWITCH) {
                rebuildWidgets();
            }
            return true;
        }
        if (super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(mx, my, event.buttonInfo()), doubleClick)) return true;
        return button == 0 && !panel && !getChildAt(mx, my).isPresent()
                && TableTopDownCamera.beginDrag(minecraft, table.getBlockPos(), TableTopDownCamera.KIND_CARD, true);
    }

    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
     double mx = event.x(), my = event.y();
     int button = event.button();
        if (button == 0) TableTopDownCamera.releaseDrag();
        if (!panel && (menu.isOpen() || seatMenu.isOpen())) return true;
        return super.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(mx, my, event.buttonInfo()));
    }

    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
     double mx = event.x(), my = event.y();
     int button = event.button();
        if (button == 0 && TableTopDownCamera.drag(minecraft, dx, dy)) return true;
        if (!panel && (menu.isOpen() || seatMenu.isOpen())) return true;
        return super.mouseDragged(event, dx, dy);
    }

    @Override public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (!panel && (menu.isOpen() || seatMenu.isOpen())) return true;
        if (!panel && !getChildAt(mx, my).isPresent()
                && TableTopDownCamera.onCardRoundScroll(minecraft,table.getBlockPos(),vertical)) return true;
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
     int keyCode = event.key(), scanCode = event.scancode(), modifiers = event.modifiers();
        if (table.board() && (keyCode==340 || keyCode==344 || minecraft.options.keyShift.matches(event))) {
            if (exitGuard.press(mountedSeat()>=0,stopArmed())) { manage(24,0); onClose(); }
            return true;
        }
        if (TableTopDownCamera.viewKey(minecraft, keyCode, scanCode)) return true;
        if (keyCode == 256 && !panel && (seatMenu.onEscape() || menu.onEscape())) {
            rebuildWidgets();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor c, int mx, int my, float delta) {
        c.fill(x,y,x+310,y+226,0xffdaa952);
        c.fill(x+1,y+1,x+309,y+225,0xff142326);
        c.fill(x+5,y+5,x+305,y+22,0xff205345);
        c.fill(x+185,y+86,x+303,y+177,0xff203638);
    }

    private void renderSubmenu(GuiGraphicsExtractor c, int mx, int my) {
        CardRules.Game activeGame = displayGame();
        int activeSeats = displaySeats();
        CardSettingsMenu.Rect box = menu.panelRect(x, y, activeGame);
        CardSettingsMenu.Rect closeBox = menu.closeButtonRect(x, y, activeGame);
        c.pose().pushMatrix();
        c.nextStratum();
        c.fill(x + 1, y + 22, x + 309, y + 225, 0x880a1416);
        c.fill(box.x - 1, box.y - 1, box.x + box.w + 1, box.y + box.h + 1, 0xffdaa952);
        c.fill(box.x, box.y, box.x + box.w, box.y + box.h, 0xff122023);
        c.fill(box.x, box.y, box.x + box.w, box.y + CardSettingsMenu.HEADER_HEIGHT, 0xff205345);
        c.fill(box.x, box.y + CardSettingsMenu.HEADER_HEIGHT, box.x + box.w,
                box.y + CardSettingsMenu.HEADER_HEIGHT + 1, 0xffdaa952);
        c.text(font,
                label(menu.active() == CardSettingsMenu.Kind.GAME ? "choose_game"
                        : menu.active() == CardSettingsMenu.Kind.DIFFICULTY ? "choose_difficulty" : "choose_seats"),
                box.x + 5, box.y + 4, 0xffffe1a1);
        boolean closeHover = closeBox.contains(mx, my);
        if (closeHover) {
            c.fill(closeBox.x, closeBox.y, closeBox.x + closeBox.w, closeBox.y + closeBox.h, 0xff7d3430);
        }
        c.centeredText(font, Component.literal("×"),
                closeBox.x + closeBox.w / 2, closeBox.y + 3, closeHover ? 0xffffffff : 0xffe7cf99);
        int hovered = menu.hoveredRow(mx, my, x, y, activeGame);
        if (menu.active() == CardSettingsMenu.Kind.GAME) {
            List<CardRules.Game> games = CardSettingsMenu.gameOptions();
            for (int i = 0; i < games.size(); i++) {
                CardRules.Game g = games.get(i);
                CardSettingsMenu.Rect r = menu.rowRect(x, y, activeGame, i);
                boolean current = g == activeGame;
                boolean hover = i == hovered;
                c.fill(r.x, r.y, r.x + r.w, r.y + r.h,
                        current ? 0xff265e4d : hover ? 0xff244542 : 0xff182c30);
                if (current) {
                    c.fill(r.x, r.y, r.x + 2, r.y + r.h, 0xffdaa952);
                }
                String range = CardSettingsMenu.seatRangeLabel(g);
                int rangeW = font.width(range);
                String name = (current ? "▶ " : "") + label(g.name().toLowerCase(Locale.ROOT)).getString();
                String clipped = font.plainSubstrByWidth(name, Math.max(20, r.w - rangeW - 14));
                c.text(font, clipped, r.x + 5, r.y + 5,
                        current ? 0xffffe1a1 : hover ? 0xffffffff : 0xffd7e8e3);
                c.text(font, range, r.x + r.w - rangeW - 5, r.y + 5,
                        current ? 0xffe7cf99 : 0xff94b5ae);
            }
        } else if (menu.active() == CardSettingsMenu.Kind.DIFFICULTY) {
            List<MaidPingPongDifficulty> tiers = CardSettingsMenu.difficultyOptions();
            MaidPingPongDifficulty activeDiff = displayDifficulty();
            for (int i = 0; i < tiers.size(); i++) {
                MaidPingPongDifficulty d = tiers.get(i);
                CardSettingsMenu.Rect r = menu.rowRect(x, y, activeGame, i);
                boolean current = d == activeDiff;
                boolean hover = i == hovered;
                c.fill(r.x, r.y, r.x + r.w, r.y + r.h,
                        current ? 0xff265e4d : hover ? 0xff244542 : 0xff182c30);
                if (current) {
                    c.fill(r.x, r.y, r.x + 2, r.y + r.h, 0xffdaa952);
                }
                String text = (current ? "▶ " : "") + d.label().getString();
                c.text(font, font.plainSubstrByWidth(text, r.w - 10),
                        r.x + 5, r.y + 4, current ? 0xffffe1a1 : hover ? 0xffffffff : 0xffd7e8e3);
            }
        } else {
            int[] seatsList = CardSettingsMenu.seatOptions(activeGame);
            for (int i = 0; i < seatsList.length; i++) {
                int count = seatsList[i];
                CardSettingsMenu.Rect r = menu.rowRect(x, y, activeGame, i);
                boolean current = count == activeSeats;
                boolean hover = i == hovered;
                c.fill(r.x, r.y, r.x + r.w, r.y + r.h,
                        current ? 0xff265e4d : hover ? 0xff244542 : 0xff182c30);
                if (current) {
                    c.fill(r.x, r.y, r.x + 2, r.y + r.h, 0xffdaa952);
                }
                String text = (current ? "▶ " : "") + label("seats", count).getString();
                c.centeredText(font, font.plainSubstrByWidth(text, r.w - 8),
                        r.x + r.w / 2, r.y + 4, current ? 0xffffe1a1 : hover ? 0xffffffff : 0xffd7e8e3);
            }
        }
        c.pose().popMatrix();
    }

    static void renderSeatMenu(GuiGraphicsExtractor c, net.minecraft.client.gui.Font tr,
                               net.minecraft.client.multiplayer.ClientLevel world,
                               CardTableBlockEntity table, CardSeatMenu menu,
                               CardSettingsMenu.Rect panel, int seatCount, UUID localUuid,
                               int mx, int my, String notice, long noticeUntil) {
        boolean isHost = localUuid != null && (table.isHost(localUuid) || table.canManageAsSpectator(localUuid));
        CardSettingsMenu.Rect closeBox = menu.closeButtonRect(panel);
        c.pose().pushMatrix();
        c.nextStratum();
        c.fill(panel.x - 1, panel.y - 1, panel.x + panel.w + 1, panel.y + panel.h + 1, 0xffdaa952);
        c.fill(panel.x, panel.y, panel.x + panel.w, panel.y + panel.h, 0xff122023);
        c.fill(panel.x, panel.y, panel.x + panel.w, panel.y + CardSeatMenu.HEADER_HEIGHT, 0xff205345);
        c.fill(panel.x, panel.y + CardSeatMenu.HEADER_HEIGHT, panel.x + panel.w,
                panel.y + CardSeatMenu.HEADER_HEIGHT + 1, 0xffdaa952);
        c.text(tr, label("choose_switch_seat"), panel.x + 5, panel.y + 4, 0xffffe1a1);
        boolean closeHover = closeBox.contains(mx, my);
        if (closeHover) {
            c.fill(closeBox.x, closeBox.y, closeBox.x + closeBox.w, closeBox.y + closeBox.h, 0xff7d3430);
        }
        c.centeredText(tr, Component.literal("×"),
                closeBox.x + closeBox.w / 2, closeBox.y + 3, closeHover ? 0xffffffff : 0xffe7cf99);
        boolean hasNotice = notice != null && System.nanoTime() < noticeUntil;
        String hint = hasNotice ? notice
                : !isHost ? label("seat_hint_player").getString()
                : menu.selectedSeat() < 0 ? label("seat_hint_host_pick").getString()
                : label("seat_hint_host_target", menu.selectedSeat() + 1).getString();
        int hintColor = hasNotice ? 0xffff8f78 : menu.selectedSeat() >= 0 ? 0xffffe1a1 : 0xffb4d2ca;
        c.text(tr, tr.plainSubstrByWidth(hint, panel.w - 8),
                panel.x + 4, panel.y + CardSeatMenu.HEADER_HEIGHT + 3, hintColor);
        int hovered = menu.hoveredRow(mx, my, panel, seatCount);
        boolean[] occupiedMask = new boolean[seatCount];
        for (int i = 0; i < seatCount; i++) {
            CardSettingsMenu.Rect r = menu.rowRect(panel, seatCount, i);
            UUID occ = table.occupant(i);
            boolean occupied = occ != null;
            occupiedMask[i] = occupied;
            boolean selected = i == menu.selectedSeat();
            boolean self = localUuid != null && localUuid.equals(occ);
            boolean host = occ != null && table.isHost(occ);
            boolean maid = table.maidSeat(i);
            boolean hover = i == hovered;
            int bg = selected ? 0xff6e501b
                    : hover ? (isHost || !occupied ? 0xff244542 : 0xff3b2323)
                    : self ? 0xff1b3838 : 0xff182c30;
            c.fill(r.x, r.y, r.x + r.w, r.y + r.h, bg);
            if (selected) c.fill(r.x, r.y, r.x + 2, r.y + r.h, 0xffffd86b);
            else if (host) c.fill(r.x, r.y, r.x + 2, r.y + r.h, 0xffdaa952);
            else if (self) c.fill(r.x, r.y, r.x + 2, r.y + r.h, 0xff68debe);
            String badge = "";
            int badgeColor = 0xffd7e8e3;
            if (host) {
                badge = label("host_tag").getString();
                badgeColor = 0xffffd86b;
            } else if (maid) {
                badge = label("maid_tag").getString();
                badgeColor = 0xff9adbc8;
            } else if (self) {
                badge = label("self_tag").getString();
                badgeColor = 0xff92edb5;
            }
            if (host && self) {
                badge = badge + " " + label("self_tag").getString();
            }
            int badgeW = badge.isEmpty() ? 0 : tr.width(badge);
            if (!badge.isEmpty()) {
                c.text(tr, badge, r.x + r.w - badgeW - 4, r.y + 4, badgeColor);
            }
            Player p = occ == null || maid || world == null ? null : world.getPlayerByUUID(occ);
            String name = maid ? table.maidName(i)
                    : occ == null ? label("empty_seat").getString()
                    : p != null ? p.getName().getString() : label("human").getString();
            String prefix = (table.ready(i) ? "✓ " : "") + "#" + (i + 1) + " ";
            String left = tr.plainSubstrByWidth(prefix + name, Math.max(20, r.w - badgeW - 10));
            int textColor = selected ? 0xfffff1b8 : !occupied ? 0xff9bb9b2 : host ? 0xffffe1a1 : 0xffe4f3ef;
            c.text(tr, left, r.x + 5, r.y + 4, textColor);
        }
        if (isHost) {
            CardSettingsMenu.Rect removeBtn = menu.removeButtonRect(panel, seatCount, true);
            boolean active = menu.canRemove(seatCount, table.seat(localUuid), true, table.playing(), occupiedMask);
            boolean hover = removeBtn.contains(mx, my);
            int rim = !active ? 0xff4c5759 : hover ? 0xffffd86b : 0xffd16b58;
            int fill = !active ? 0xff273234 : hover ? 0xffa6342c : 0xff7e231e;
            c.fill(removeBtn.x - 1, removeBtn.y - 1, removeBtn.x + removeBtn.w + 1, removeBtn.y + removeBtn.h + 1, rim);
            c.fill(removeBtn.x, removeBtn.y, removeBtn.x + removeBtn.w, removeBtn.y + removeBtn.h, fill);
            c.centeredText(tr, label("seat_remove"),
                    removeBtn.x + removeBtn.w / 2, removeBtn.y + 4, active ? 0xfffff1e6 : 0xff7c8c8a);
        }
        c.pose().popMatrix();
    }

    @Override public void extractRenderState(GuiGraphicsExtractor c, int mx, int my, float delta) {
        boolean modal = !panel && (menu.isOpen() || seatMenu.isOpen());
        super.extractRenderState(c, modal ? -1 : mx, modal ? -1 : my, delta);
        if (table.board() && !panel) {
            c.centeredText(font,title,x+155,y+10,0xFFffe1a1);
            if (menu.isOpen()) renderSubmenu(c,mx,my);
            else if (table.playing()) c.centeredText(font,label("locked_change"),x+155,y+204,0xFFffcc88);
            return;
        }
        if (panel) c.centeredText(font,title,x+155,y+10,0xFFffe1a1);
        else c.text(font,font.plainSubstrByWidth(title.getString(),120),x+9,y+10,0xFFffe1a1);
        if (panel) {
            if (ids.isEmpty()) c.text(font,label("empty_scan"),x+10,y+55,0xFFffdd97);
            c.centeredText(font,label("seat_help"),x+155,y+207,0xFFe7cf99);
            return;
        }
        int mySeat = table.seat(minecraft.player.getUUID());
        if (!modal) wagerNotice.render(c, font, mx, my);
        boolean paid = mySeat >= 0 && table.ready(mySeat) && table.rules.wagering();
        String stakeLine = label("stake",table.stakeName()).getString();
        if (table.rules.wagering()) {
            int required = table.stakeCost(CardRound.liability(table.rules,Math.max(0,mySeat)));
            stakeLine = (paid ? label("paid").getString()+" ×"+table.rules.multiplier() : label("ready_cost",table.rules.multiplier()).getString())
                    + " · " + label("start_cost",required).getString() + " · " + table.stakeName().getString();
        }
        String shown=font.width(stakeLine)<=168?stakeLine:font.plainSubstrByWidth(stakeLine,158)+"…";
        c.text(font,shown,x+10,y+140,0xFFffdd97);
        if (!modal && mx>=x+9 && mx<x+179 && my>=y+136 && my<y+154)
            WagerNotice.tooltip(c,font,Component.literal(stakeLine+" · "+label(table.aiRewards()?"maid_escrow":"human_stakes").getString()),mx,my);
        for (int i=0;i<9;i++) {
            int sx=x+9+i*19;
            ItemStack stack=minecraft.player.getInventory().getItem(i);
            c.item(stack,sx+1,y+155);
            if (table.rules.wagering() && wagerNotice.matches(i,stack,table.stakeItem(),table.revision()))
                c.outline(sx,y+154,18,18,0xFFffdd97);
            if (!modal && !stack.isEmpty() && mx>=sx && mx<sx+18 && my>=y+154 && my<y+172)
                WagerNotice.tooltip(c,font,Component.translatable(table.locked() && (table.rules.wagering() || mountedSeat()<0)
                        ? "message.ballsports.wager.locked" : "message.ballsports.wager.select",stack.getHoverName()),mx,my);
        }
        CardRules.Game activeGame = displayGame();
        int activeSeats = displaySeats();
        boolean isDealer = activeGame.layout(activeSeats) == CardLayout.DEALER;
        for (int i=0;i<activeSeats;i++) {
            UUID id=table.occupant(i);
            Player p=id==null ? null : minecraft.level.getPlayerByUUID(id);
            Component name = table.virtualAiSeat(i) ? Component.translatable("ballsports.virtual_ai.name",i+1)
                    : table.maidSeat(i) ? Component.literal(table.maidName(i))
                    : p==null ? label(id==null ? "vacant" : "paid") : p.getName();
            boolean dealer = i==0 && isDealer;
            boolean host = id != null && table.isHost(id);
            Component line = Component.literal((i+1)+(table.ready(i) ? " ✔ " : "  "))
                    .append(host ? label("host_tag").copy().append(" ") : Component.empty())
                    .append(dealer ? label("dealer") : Component.empty())
                    .append(name);
            c.text(font,font.plainSubstrByWidth(line.getString(),112),x+188,y+88+i*11,
                    host ? 0xffffd86b : dealer ? 0xFFffdd97 : id==null ? 0xFFaac1bc : 0xFF92edb5);
        }
        if (!modal && CardSettingsMenu.difficultyButtonRect(x, y).contains(mx, my))
            c.setTooltipForNextFrame(font,label("maid_difficulty_help"),mx,my);
        if (!modal && activeGame==CardRules.Game.UNO) {
            CardRules.Rule[] opts=activeGame.options();
            boolean paged=opts.length>3;
            int optW=paged?145:170;
            for (int k=0;k<opts.length;k++) {
                if (more!=(k>=3)) continue;
                int bx=x+9, by=y+51+(k%3)*20;
                if (mx>=bx && mx<bx+optW && my>=by && my<by+18) {
                    CardRules.Rule r=opts[k];
                    if (r==CardRules.Rule.JUMP_IN || r==CardRules.Rule.DRAW_PLAY || r==CardRules.Rule.BLUFF_FOUR)
                        c.setTooltipForNextFrame(font,label(r.name().toLowerCase(Locale.ROOT)+"_help"),mx,my);
                }
            }
        }
        if (!modal && !canSwitchSeats() && CardSettingsMenu.switchSeatButtonRect(x, y).contains(mx, my))
            c.setTooltipForNextFrame(font,label(table.playing() ? "seat_locked_playing" : "seat_need_seated"),mx,my);
        if (!modal && mx>=x+187 && mx<x+301 && my>=y+66 && my<y+84)
            c.setTooltipForNextFrame(font,label("spectator_help"),mx,my);
        if (!modal && mx>=x+9 && mx<x+179 && my>=y+202 && my<y+220)
            c.setTooltipForNextFrame(font,label(table.rules.wagering() && table.aiRewards()?"maid_escrow":"cursor_help"),mx,my);
        if (!panel && seatMenu.isOpen()) {
            CardSettingsMenu.Rect seatPanel = seatMenu.panelRect(x + 135, y + 46, width, height, activeSeats,
                    effectiveHost(minecraft.player.getUUID()));
            renderSeatMenu(c, font, minecraft.level, table, seatMenu, seatPanel, activeSeats,
                    minecraft.player.getUUID(), mx, my, seatNotice, seatNoticeUntil);
        } else if (modal) {
            renderSubmenu(c, mx, my);
        } else if (!canEditStructure() && (CardSettingsMenu.gameButtonRect(x, y).contains(mx, my)
                || CardSettingsMenu.seatButtonRect(x, y).contains(mx, my))) {
            c.setTooltipForNextFrame(font, label(table.locked() || table.playing() ? "locked_change" : "morphing"), mx, my);
        }
    }
}
