package io.github.hiroaaaa.ballsports.mahjong.client;

import static io.github.hiroaaaa.ballsports.mahjong.client.MahjongText.label;

import io.github.hiroaaaa.ballsports.mahjong.core.engine.MahjongMode;
import io.github.hiroaaaa.ballsports.mahjong.core.skill.*;
import io.github.hiroaaaa.ballsports.core.client.GameHudFocus;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GameResult;
import io.github.hiroaaaa.ballsports.mahjong.core.model.ActionType;
import io.github.hiroaaaa.ballsports.mahjong.core.model.MahjongTile;
import io.github.hiroaaaa.ballsports.mahjong.core.model.PlayerAction;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.core.BlockPos;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 按需弹出、全透明无黑底的可视化操作面板：
 * - 吃/碰/杠/胡动作卡片直接展示真实高清牌面组合与番数概览；
 * - 全部 4 套规则均支持「听牌 / 立直」卡片入口与展开的「听牌选牌与牌对展示面板」；
 * - 点击任意动作卡片或按钮自动播放原版点击音效并触发桌面同步抬牌。
 */
public class MahjongActionPopupScreen extends Screen {

    private static final int BG_CARD = 0xD40D1712;
    private static final int BG_CARD_HOVER = 0xE8182C22;
    private static final int BG_HU = 0xDD401416;
    private static final int BG_HU_HOVER = 0xEE581C1E;
    private static final int BORDER_GOLD = 0xCCDFB958;
    private static final int BORDER_GOLD_BRIGHT = 0xFFFFE67A;
    private static final int BORDER_PASS = 0x99708078;

    private enum ShowcaseMode {
        NONE,
        RIICHI,
        TENPAI_DISCARD
    }

    private static final class ActionCard {
        int x, y, w, h;
        String keyBadge = "";
        String title = "";
        boolean winning;
        String subtitle = "";
        int titleColor = 0xFFEFECE0;
        int bgColor = BG_CARD;
        int hoverBgColor = BG_CARD_HOVER;
        int borderColor = BORDER_GOLD;
        final List<Integer> handPreviewTiles = new ArrayList<Integer>();
        int highlightTileId = -1;
        boolean renderFourKongTiles = false;
        boolean darkKongEnds = false;
        int riichiCutTile = -1;
        MahjongCrosshairController.TenpaiPreview tenpaiPreview;
        Runnable onClick;

        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final BlockPos tablePos;
    private final String promptKey;
    private final List<ActionCard> cards = new ArrayList<ActionCard>();
    private int cutPage;
    private int skillSlot = -1;
    private boolean selectingSkill;
    private ShowcaseMode showcaseMode = ShowcaseMode.NONE;
    private String lastBuiltKey = "";
    private String currentTenpaiSig = "";
    private ActionCard passCard;

    public MahjongActionPopupScreen(BlockPos tablePos, String promptKey) {
        super(Component.translatable("screen.ballsports.mahjong.action_popup"));
        this.tablePos = tablePos;
        this.promptKey = promptKey == null ? "" : promptKey;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // 严禁绘制原版全屏黑底，保持 3D 牌桌完全透亮可见
    }

    @Override
    public void removed() {
        TableTopDownCamera.screenClosed();
        MahjongCrosshairController.setUiHoveredDiscardTile(-1);
        MahjongCrosshairController.clearManualPopupRequest();
        super.removed();
    }

    @Override
    protected void init() {
        rebuildCards(MahjongNetwork.getClientView(tablePos));
    }

    @Override
    public void tick() {
        MahjongClientView view = MahjongNetwork.getClientView(tablePos);
        if (view == null) {
            onClose();
            return;
        }
        String currentKey = MahjongCrosshairController.buildSpecialPromptKey(view);
        if (currentKey == null) {
            onClose();
            return;
        }
        if (!currentKey.equals(lastBuiltKey)) {
            selectingSkill = false;
            showcaseMode = ShowcaseMode.NONE;
            rebuildCards(view);
        }
    }

    private void rebuildCards(MahjongClientView view) {
        this.cards.clear();
        this.passCard = null;
        this.currentTenpaiSig = "";
        MahjongCrosshairController.setUiHoveredDiscardTile(-1);
        if (view == null) {
            return;
        }
        String key = MahjongCrosshairController.buildSpecialPromptKey(view);
        this.lastBuiltKey = key != null ? key : promptKey;

        GamePhase phase = view.getPhase();
        int seat = view.getViewerSeat();
        if (phase == GamePhase.AGARI || phase == GamePhase.RYUKYOKU) {
            buildSettlementCards(view);
            return;
        }

        List<PlayerAction> legal = view.getLegalActions();
        if (hasType(legal, ActionType.SELECT_LACK)) {
            buildLackSelectionCards(view, seat);
            return;
        }

        if (selectingSkill && view.skillAvailable()) {
            buildSkillTargets(view, seat);
            return;
        }
        if (showcaseMode != ShowcaseMode.NONE) {
            buildTenpaiShowcaseCards(view, seat, showcaseMode == ShowcaseMode.RIICHI);
            return;
        }

        buildMeldAndSpecialCards(view, seat);
    }

    private void buildSettlementCards(MahjongClientView view) {
        int cy = this.height - 30;
        int cx = this.width / 2;

        boolean newMatch = view.isWageringEnabled() && !view.isWageringMatchActive();
        ActionCard next = new ActionCard();
        next.x = cx - 106;
        next.y = cy;
        next.w = 100;
        next.h = 26;
        next.keyBadge = "1";
        next.title = newMatch ? label("new_match") : label("next_hand");
        next.titleColor = 0xFFFFE588;
        next.onClick = () -> {
            if (newMatch) {
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.startGame(tablePos));
            } else {
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.restartGame(tablePos));
            }
            onClose();
        };
        cards.add(next);

        ActionCard cls = new ActionCard();
        cls.x = cx + 6;
        cls.y = cy;
        cls.w = 100;
        cls.h = 26;
        cls.keyBadge = "ESC";
        cls.title = label("close");
        cls.titleColor = 0xFFD0DAD4;
        cls.borderColor = BORDER_PASS;
        cls.onClick = this::dismissAndClose;
        cards.add(cls);
        passCard = cls;
    }

    private void buildLackSelectionCards(MahjongClientView view, int seat) {
        int[] suitCounts = new int[3];
        for (int t : view.getClosedTiles(seat)) {
            if (t >= 0 && t < 27) suitCounts[t / 9]++;
        }
        if (view.hasDrawnTile(seat)) {
            int dt = view.getDrawnTile(seat);
            if (dt >= 0 && dt < 27) suitCounts[dt / 9]++;
        }
        int bestSuit = 0;
        for (int k = 1; k < 3; k++) {
            if (suitCounts[k] < suitCounts[bestSuit]) bestSuit = k;
        }

        String[] names = {label("lack.wan"), label("lack.tiao"), label("lack.bing")};
        int[] iconTiles = {0, 9, 18};
        int gap = 8;
        int cardW = Math.min(106, (this.width - 12 - 2 * gap) / 3);
        int startX = this.width / 2 - (3 * cardW + 2 * gap) / 2;
        int y = this.height - 48;
        for (int k = 0; k < 3; k++) {
            final int suitOrd = k;
            ActionCard c = new ActionCard();
            c.x = startX + k * (cardW + gap);
            c.y = y;
            c.w = cardW;
            c.h = 34;
            c.keyBadge = String.valueOf(k + 1);
            c.title = names[k] + (k == bestSuit ? " ★" : "");
            c.subtitle = label("tile_count", suitCounts[k]);
            c.titleColor = k == bestSuit ? 0xFFFFE67A : 0xFFE6EFE8;
            c.highlightTileId = iconTiles[k];
            c.onClick = () -> {
                for (PlayerAction a : view.getLegalActions()) {
                    if (a.getType() == ActionType.SELECT_LACK && a.getTile() == suitOrd) {
                        MahjongNetwork.sendToServer(C2SMahjongActionPacket.gameAction(tablePos, a));
                        break;
                    }
                }
                onClose();
            };
            cards.add(c);
        }
    }

    private void buildMeldAndSpecialCards(MahjongClientView view, int seat) {
        List<PlayerAction> legal = view.getLegalActions();
        List<ActionCard> built = new ArrayList<ActionCard>();

        // 1. 荣和 / 自摸和
        PlayerAction huAct = findFirstAction(legal, ActionType.HU);
        if (huAct != null) {
            ActionCard c = new ActionCard();
            c.winning = true;
            c.title = view.isLegalHuTsumo() ? label("tsumo") : label("ron");
            if (view.getLegalHuFan() > 0) {
                c.title = c.title + " · " + label("fan", view.getLegalHuFan());
            }
            if (!view.getLegalHuYaku().isEmpty()) {
                List<String> y = view.getLegalHuYaku();
                c.subtitle = y.size() > 1 ? (y.get(0) + "+" + y.get(1)) : y.get(0);
            }
            c.titleColor = 0xFFFFE878;
            c.bgColor = BG_HU;
            c.hoverBgColor = BG_HU_HOVER;
            c.borderColor = BORDER_GOLD_BRIGHT;
            int winTile = view.getLegalHuTile();
            if (winTile < 0 && view.getPhase() == GamePhase.WAIT_ACTION) {
                winTile = view.getLastDiscardTile();
            }
            c.highlightTileId = winTile;
            c.w = winTile >= 0 ? 128 : 96;
            c.h = 44;
            c.onClick = () -> {
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.gameAction(tablePos, huAct));
                onClose();
            };
            built.add(c);
        }

        // 2. 听牌 / 立直统一入口
        List<PlayerAction> riichiList = findAllActions(legal, ActionType.RIICHI);
        boolean riichiRule = MahjongMode.isRiichi(view.getRuleId());
        boolean lockedMode = !riichiRule && !view.isAllowTenpaiChange();
        boolean selfLocked = view.isRiichi(seat) || (!view.isAllowTenpaiChange() && view.isTenpaiLocked(seat));
        List<MahjongCrosshairController.TenpaiCutCandidate> tenpaiOpts =
            (view.getPhase() == GamePhase.DISCARD && view.getCurrentSeat() == seat && !selfLocked)
                ? MahjongCrosshairController.computeAllTenpaiCutOptions(view, seat)
                : java.util.Collections.<MahjongCrosshairController.TenpaiCutCandidate>emptyList();
        if (!tenpaiOpts.isEmpty()) {
            this.currentTenpaiSig = MahjongCrosshairController.buildTenpaiSignature(tenpaiOpts);
        }

        if (!riichiList.isEmpty()) {
            ActionCard c = new ActionCard();
            c.title = label("riichi");
            c.subtitle = label("riichi_count", riichiList.size());
            c.titleColor = 0xFFFFDC72;
            c.highlightTileId = riichiList.get(0).getTile();
            c.w = 122;
            c.h = 44;
            c.onClick = () -> {
                cutPage = 0;
                showcaseMode = ShowcaseMode.RIICHI;
                rebuildCards(MahjongNetwork.getClientView(tablePos));
            };
            built.add(c);
        }

        if (!tenpaiOpts.isEmpty() && !selfLocked) {
            ActionCard c = new ActionCard();
            if (riichiRule) {
                c.title = label("dama");
                c.subtitle = label("dama_hint");
                c.w = 128;
            } else if (lockedMode) {
                c.title = label("call_ready");
                c.subtitle = label("lock_count", tenpaiOpts.size());
                c.w = 132;
            } else {
                boolean alreadyTenpai = MahjongCrosshairController.computeCurrentTenpai(view, seat) != null;
                c.title = alreadyTenpai ? label("change_wait") : label("tenpai");
                c.subtitle = label("free_count", tenpaiOpts.size());
                c.w = 126;
            }
            c.titleColor = 0xFF8BEEC4;
            c.highlightTileId = tenpaiOpts.get(0).getCutTile();
            c.h = 44;
            c.onClick = () -> {
                cutPage = 0;
                showcaseMode = ShowcaseMode.TENPAI_DISCARD;
                rebuildCards(MahjongNetwork.getClientView(tablePos));
            };
            built.add(c);
        }

        // 3. 暗杠 / 加杠 / 明杠
        for (PlayerAction a : legal) {
            ActionType t = a.getType();
            if (t == ActionType.AN_GANG || t == ActionType.JIA_GANG || t == ActionType.GANG) {
                int target = a.getTile() >= 0 ? a.getTile() : view.getLastDiscardTile();
                ActionCard c = new ActionCard();
                c.title = t == ActionType.AN_GANG ? label("closed_kong") : (t == ActionType.JIA_GANG ? label("added_kong") : label("open_kong"));
                c.titleColor = 0xFF8BEEC4;
                c.renderFourKongTiles = true;
                c.darkKongEnds = (t == ActionType.AN_GANG);
                c.highlightTileId = target;
                c.w = 128;
                c.h = 44;
                final PlayerAction chosen = a;
                c.onClick = () -> {
                    MahjongNetwork.sendToServer(C2SMahjongActionPacket.gameAction(tablePos, chosen));
                    onClose();
                };
                built.add(c);
            }
        }

        // 4. 碰
        PlayerAction pengAct = findFirstAction(legal, ActionType.PENG);
        if (pengAct != null) {
            int target = pengAct.getTile() >= 0 ? pengAct.getTile() : view.getLastDiscardTile();
            ActionCard c = new ActionCard();
            c.title = label("pon");
            c.titleColor = 0xFF9AF0C8;
            c.handPreviewTiles.add(Integer.valueOf(target));
            c.handPreviewTiles.add(Integer.valueOf(target));
            c.highlightTileId = target;
            c.w = 112;
            c.h = 44;
            c.onClick = () -> {
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.gameAction(tablePos, pengAct));
                onClose();
            };
            built.add(c);
        }

        // 5. 吃
        for (PlayerAction a : legal) {
            if (a.getType() == ActionType.CHI && a.getTiles().size() >= 3) {
                int target = a.getTile() >= 0 ? a.getTile() : view.getLastDiscardTile();
                List<Integer> handPair = extractChiPartnerPair(a.getTiles(), target);
                ActionCard c = new ActionCard();
                c.title = label("chi");
                c.titleColor = 0xFF8CE8FF;
                c.handPreviewTiles.addAll(handPair);
                c.highlightTileId = target;
                c.w = 112;
                c.h = 44;
                final PlayerAction chosen = a;
                c.onClick = () -> {
                    MahjongNetwork.sendToServer(C2SMahjongActionPacket.gameAction(tablePos, chosen));
                    onClose();
                };
                built.add(c);
            }
        }

        // 6. 听牌/立直后自动出牌开关
        if (MahjongCrosshairController.isAutoDiscardControlAvailable(view)) {
            boolean autoActive = view.isViewerAutoDiscard();
            ActionCard autoCard = new ActionCard();
            autoCard.title = Component.translatable(autoActive
                ? "button.ballsports.mahjong.auto_discard_active"
                : "button.ballsports.mahjong.auto_discard").getString();
            autoCard.subtitle = Component.translatable(autoActive
                ? "hud.ballsports.mahjong.auto_discard_sub_active"
                : "hud.ballsports.mahjong.auto_discard_sub_idle").getString();
            autoCard.titleColor = autoActive ? 0xFFFFD868 : 0xFF8BEEC4;
            autoCard.borderColor = autoActive ? BORDER_GOLD_BRIGHT : BORDER_GOLD;
            autoCard.w = Math.max(124, Math.max(this.font.width(autoCard.title), this.font.width(autoCard.subtitle)) + 28);
            autoCard.h = 44;
            autoCard.onClick = () -> {
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.toggleAutoDiscard(tablePos));
                onClose();
            };
            built.add(autoCard);
        }

        if (view.skillAvailable()) {
            MahjongSkill skill = view.skill(seat);
            ActionCard use = new ActionCard();
            use.title = Component.translatable(skill.key()).getString();
            use.subtitle = Component.translatable("skill.ballsports.mahjong.activate").getString();
            use.w = Math.max(106, font.width(use.title) + 38);
            use.h = 44;
            use.onClick = () -> {
                if (skill == MahjongSkill.ORBIT_SHIFT || skill == MahjongSkill.SPIRIT_SAFEGUARD
                    || skill == MahjongSkill.CELESTIAL_GLIMPSE) sendSkill(-1, -1, -1);
                else {
                    selectingSkill = true;
                    skillSlot = -1;
                    cutPage = 0;
                    rebuildCards(view);
                }
            };
            built.add(use);
        }

        // 7. 过 / 准心手打
        PlayerAction passAct = findFirstAction(legal, ActionType.PASS);
        ActionCard pass = new ActionCard();
        pass.keyBadge = "ESC";
        pass.title = passAct != null ? label("pass") : label("manual");
        pass.subtitle = label("dismiss");
        pass.titleColor = 0xFFD0DAD4;
        pass.borderColor = BORDER_PASS;
        pass.w = 84;
        pass.h = 44;
        pass.onClick = passAct != null
            ? () -> {
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.gameAction(tablePos, passAct));
                dismissAndClose();
            }
            : this::dismissAndClose;
        this.passCard = pass;

        int numIndex = 1;
        for (ActionCard c : built) {
            if (numIndex <= 9) {
                c.keyBadge = String.valueOf(numIndex++);
            }
        }
        built.add(pass);

        layoutHorizontalWrapped(built, this.height - 48);
        this.cards.addAll(built);
    }

    private void sendSkill(int slot, int opponent, int index) {
        MahjongNetwork.sendToServer(C2SMahjongActionPacket.useSkill(tablePos, slot, opponent, index));
        onClose();
    }

    private ActionCard target(String label, List<Integer> tiles, Runnable click) {
        ActionCard card = new ActionCard();
        card.w = 80;
        card.h = 44;
        card.title = label;
        card.handPreviewTiles.addAll(tiles);
        card.onClick = click;
        return card;
    }

    private void buildSkillTargets(MahjongClientView view, int seat) {
        List<ActionCard> options = new ArrayList<ActionCard>();
        MahjongSkill skill = view.skill(seat);
        if (skill == MahjongSkill.SEAL_RECLAIM) {
            for (int i = 0; i < view.getMelds(seat).size(); i++) {
                final int slot = i;
                List<Integer> tiles = view.getMelds(seat).get(i).getTiles();
                if (tiles.size() == 3) options.add(target("#" + (i + 1), tiles, () -> sendSkill(slot, -1, -1)));
            }
        } else if (skillSlot >= 0) {
            for (int s = 0; s < 4; s++) if (s != seat) {
                final int opponent = s;
                List<Integer> river = view.getRiver(s);
                for (int j = 0; j < river.size(); j++) {
                    final int index = j;
                    options.add(target((s + 1) + " · #" + (j + 1), river.subList(j, j + 1),
                        () -> sendSkill(skillSlot, opponent, index)));
                }
            }
        } else {
            List<Integer> tiles = new ArrayList<Integer>(view.getClosedTiles(seat));
            tiles.add(view.getDrawnTile(seat));
            for (int i = 0; i < tiles.size(); i++) {
                final int slot = i;
                int t = tiles.get(i);
                if (skill == MahjongSkill.RANK_ASCEND && (t >= 27 || t % 9 >= 6)) continue;
                options.add(target("#" + (i + 1), tiles.subList(i, i + 1), () -> {
                    if (skill == MahjongSkill.RIVER_EXCHANGE) {
                        skillSlot = slot;
                        cutPage = 0;
                        rebuildCards(view);
                    } else sendSkill(slot, -1, -1);
                }));
            }
        }
        int pageSize = Math.max(1, Math.min(560, width - 24) / 87) * Math.max(1, (height - 78) / 50);
        int first = cutPage * pageSize;
        cards.addAll(options.subList(first, Math.min(first + pageSize, options.size())));
        layoutHorizontalWrapped(cards, height - 90);
        passCard = target(Component.translatable("gui.back").getString(), java.util.Collections.<Integer>emptyList(), () -> {
            selectingSkill = skillSlot >= 0;
            skillSlot = -1;
            cutPage = 0;
            rebuildCards(view);
        });
        passCard.x = width / 2 - 40;
        passCard.y = height - 39;
        passCard.h = 22;
        cards.add(passCard);
        if (first > 0) addPageButton(-1, passCard.y);
        if (first + pageSize < options.size()) addPageButton(1, passCard.y);
    }

    private void buildTenpaiShowcaseCards(MahjongClientView view, int seat, boolean riichiMode) {
        List<MahjongCrosshairController.TenpaiCutCandidate> allOpts =
            MahjongCrosshairController.computeAllTenpaiCutOptions(view, seat);
        List<MahjongCrosshairController.TenpaiCutCandidate> filtered =
            new ArrayList<MahjongCrosshairController.TenpaiCutCandidate>();
        for (MahjongCrosshairController.TenpaiCutCandidate opt : allOpts) {
            if (riichiMode && opt.getRiichiAction() != null) {
                filtered.add(opt);
            } else if (!riichiMode && opt.getDiscardAction() != null) {
                filtered.add(opt);
            }
        }
        this.currentTenpaiSig = MahjongCrosshairController.buildTenpaiSignature(allOpts);

        int rowH = 34;
        int rowGap = 5;
        int perPage = Math.max(1, Math.min(6, (height - 70) / (rowH + rowGap)));
        cutPage = Math.min(cutPage, Math.max(0, (filtered.size() - 1) / perPage));
        int first = cutPage * perPage;
        int totalRows = Math.min(perPage, filtered.size() - first);
        int cardW = Math.min(410, this.width - 8);
        int baseBottom = this.height - 46;
        int topY = baseBottom - totalRows * (rowH + rowGap);
        final boolean declareLockedTenpai = !riichiMode && !MahjongMode.isRiichi(view.getRuleId())
            && !view.isAllowTenpaiChange();

        for (int i = 0; i < totalRows; i++) {
            MahjongCrosshairController.TenpaiCutCandidate opt = filtered.get(first + i);
            PlayerAction actionToSend = riichiMode ? opt.getRiichiAction() : opt.getDiscardAction();
            ActionCard c = new ActionCard();
            c.x = this.width / 2 - cardW / 2;
            c.y = topY + i * (rowH + rowGap);
            c.w = cardW;
            c.h = rowH;
            c.keyBadge = i < 9 ? String.valueOf(i + 1) : "";
            c.riichiCutTile = opt.getCutTile();
            c.tenpaiPreview = opt.getPreview();
            c.titleColor = riichiMode ? 0xFFFFE588 : 0xFF8BEEC4;
            c.onClick = () -> {
                MahjongCrosshairController.setUiHoveredDiscardTile(-1);
                if (declareLockedTenpai) {
                    MahjongNetwork.sendToServer(C2SMahjongActionPacket.declareTenpai(tablePos, opt.getCutTile()));
                } else if (actionToSend != null) {
                    MahjongNetwork.sendToServer(C2SMahjongActionPacket.gameAction(tablePos, actionToSend));
                }
                onClose();
            };
            cards.add(c);
        }

        ActionCard back = new ActionCard();
        back.x = this.width / 2 - 48;
        back.y = baseBottom + 4;
        back.w = 96;
        back.h = 22;
        back.keyBadge = "ESC";
        back.title = label("back");
        back.borderColor = BORDER_PASS;
        back.titleColor = 0xFFD0DAD4;
        back.onClick = () -> {
            showcaseMode = ShowcaseMode.NONE;
            rebuildCards(MahjongNetwork.getClientView(tablePos));
        };
        cards.add(back);
        this.passCard = back;
        if (first > 0) addPageButton(-1, back.y);
        if (first + totalRows < filtered.size()) addPageButton(1, back.y);
    }

    private void addPageButton(int direction, int y) {
        ActionCard button = new ActionCard();
        button.x = width / 2 + (direction < 0 ? -144 : 56);
        button.y = y;
        button.w = 88;
        button.h = 22;
        button.title = direction < 0 ? label("previous") : label("next");
        button.titleColor = 0xFFD0DAD4;
        button.onClick = () -> {
            cutPage += direction;
            rebuildCards(MahjongNetwork.getClientView(tablePos));
        };
        cards.add(button);
    }

    private void layoutHorizontalWrapped(List<ActionCard> list, int bottomRowY) {
        int maxRowW = Math.min(this.width - 24, 560);
        int gap = 7;
        List<List<ActionCard>> rows = new ArrayList<List<ActionCard>>();
        List<ActionCard> curRow = new ArrayList<ActionCard>();
        int curW = 0;
        for (ActionCard c : list) {
            c.w = Math.min(c.w, maxRowW);
            int need = curRow.isEmpty() ? c.w : curW + gap + c.w;
            if (!curRow.isEmpty() && need > maxRowW) {
                rows.add(curRow);
                curRow = new ArrayList<ActionCard>();
                curW = 0;
            }
            curRow.add(c);
            curW += (curW == 0 ? c.w : gap + c.w);
        }
        if (!curRow.isEmpty()) {
            rows.add(curRow);
        }
        for (int r = 0; r < rows.size(); r++) {
            List<ActionCard> row = rows.get(r);
            int rowW = 0;
            for (int i = 0; i < row.size(); i++) {
                rowW += row.get(i).w + (i > 0 ? gap : 0);
            }
            int x = this.width / 2 - rowW / 2;
            int y = bottomRowY - (rows.size() - 1 - r) * 50;
            for (ActionCard c : row) {
                c.x = x;
                c.y = y;
                x += c.w + gap;
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        MahjongClientView view = MahjongNetwork.getClientView(tablePos);
        if (view != null && (view.getPhase() == GamePhase.AGARI || view.getPhase() == GamePhase.RYUKYOKU)) {
            renderSettlementCard(context, view);
        } else if (view != null) {
            int cx = this.width / 2;
            String header;
            if (selectingSkill) {
                header = Component.translatable("skill.ballsports.mahjong." + (skillSlot >= 0 ? "river"
                    : view.skill(view.getViewerSeat()) == MahjongSkill.SEAL_RECLAIM ? "meld" : "hand")).getString();
            } else if (showcaseMode == ShowcaseMode.RIICHI) {
                header = label("help.riichi");
            } else if (showcaseMode == ShowcaseMode.TENPAI_DISCARD) {
                header = MahjongMode.isRiichi(view.getRuleId()) ? label("help.dama")
                    : !view.isAllowTenpaiChange()
                    ? label("help.lock")
                    : label("help.wait");
            } else if (view.getPhase() == GamePhase.LACK_SELECTION) {
                header = label("help.lack");
            } else {
                header = label("help.action");
            }
            int yTop = cards.isEmpty() ? (this.height - 84) : (cards.get(0).y - 20);
            int hw = Math.min(this.width - 8, this.font.width(header) + 18);
            drawFrame(context, cx - hw / 2, yTop, hw, 16, BG_CARD, BORDER_GOLD);
            MahjongText.fit(context, font, header, cx - hw / 2 + 9, yTop + 4, hw - 18, 0xFFFFE588, true);
        }

        int hoveredCutTile = -1;
        for (ActionCard card : cards) {
            boolean hovered = card.contains(mouseX, mouseY);
            if (hovered && card.riichiCutTile >= 0) {
                hoveredCutTile = card.riichiCutTile;
            }
            renderActionCard(context, card, hovered);
        }
        MahjongCrosshairController.setUiHoveredDiscardTile(hoveredCutTile);

        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    private void renderActionCard(GuiGraphicsExtractor ctx, ActionCard c, boolean hovered) {
        int bg = hovered ? c.hoverBgColor : c.bgColor;
        int border = hovered ? BORDER_GOLD_BRIGHT : c.borderColor;
        drawFrame(ctx, c.x, c.y, c.w, c.h, bg, border);

        if (c.riichiCutTile >= 0) {
            renderTenpaiCandidateRow(ctx, c);
            return;
        }

        if (c.handPreviewTiles.isEmpty() && c.highlightTileId < 0 && !c.renderFourKongTiles) {
            int textY = c.subtitle.isEmpty() ? (c.y + c.h / 2 - 4) : (c.y + 8);
            String head = c.keyBadge.isEmpty() ? c.title : ("[" + c.keyBadge + "] " + c.title);
            MahjongText.fit(ctx, font, head, c.x + 5, textY, c.w - 10, c.titleColor, true);
            if (!c.subtitle.isEmpty()) {
                MahjongText.fit(ctx, font, c.subtitle, c.x + 5, c.y + 24, c.w - 10, 0xFF9AA8A0, true);
            }
            return;
        }

        int tx = c.x + 6;
        if (!c.keyBadge.isEmpty()) {
            ctx.text(this.font, "[" + c.keyBadge + "]", tx, c.y + 5, 0xFF9AD8B4);
            tx += this.font.width("[" + c.keyBadge + "]") + 4;
        }
        int right = c.x + c.w - (c.highlightTileId >= 0 && c.handPreviewTiles.isEmpty()
            && !c.renderFourKongTiles ? 32 : 6);
        MahjongText.fit(ctx, font, c.title, tx, c.y + 5, right - tx, c.titleColor, false);

        if (c.winning) {
            if (!c.subtitle.isEmpty()) {
                MahjongText.fit(ctx, font, c.subtitle, c.x + 6, c.y + 22, right - c.x - 6, 0xFFEFE4C4, false);
            }
            if (c.highlightTileId >= 0) {
                int ix = c.x + c.w - 28;
                int iy = c.y + 6;
                drawFrame(ctx, ix - 2, iy - 2, 24, 32, 0x44FFE060, BORDER_GOLD_BRIGHT);
                MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(c.highlightTileId), ix, iy, 20, 28);
            }
            return;
        }

        if (c.renderFourKongTiles && c.highlightTileId >= 0) {
            int px = c.x + 8;
            int py = c.y + 16;
            for (int i = 0; i < 4; i++) {
                int cell = (c.darkKongEnds && (i == 0 || i == 3))
                    ? MahjongTileAtlas.CELL_BACK
                    : MahjongTileAtlas.cellForTileId(c.highlightTileId);
                if (!c.darkKongEnds && i == 3) {
                    px += 4;
                    drawFrame(ctx, px - 1, py - 1, 19, 25, 0x33FFD860, BORDER_GOLD_BRIGHT);
                }
                MahjongTileAtlas.drawTile2D(ctx, cell, px, py, 17, 23);
                px += 19;
            }
            return;
        }

        int px = c.x + 8;
        int py = c.y + 16;
        if (!c.handPreviewTiles.isEmpty()) {
            for (int ht : c.handPreviewTiles) {
                MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(ht), px, py, 17, 23);
                px += 19;
            }
            if (c.highlightTileId >= 0) {
                px += 5;
                drawFrame(ctx, px - 1, py - 1, 19, 25, 0x44FFD860, BORDER_GOLD_BRIGHT);
                MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(c.highlightTileId), px, py, 17, 23);
            }
        } else if (c.highlightTileId >= 0) {
            if (!c.subtitle.isEmpty()) {
                MahjongText.fit(ctx, font, c.subtitle, c.x + 8, c.y + 22, right - c.x - 8, 0xFFBCD4C6, false);
            }
            MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(c.highlightTileId),
                c.x + c.w - 26, c.y + (c.h - 24) / 2, 18, 24);
        }
    }

    private void renderTenpaiCandidateRow(GuiGraphicsExtractor ctx, ActionCard c) {
        int px = c.x + 6;
        int py = c.y + 5;
        if (!c.keyBadge.isEmpty()) {
            ctx.text(this.font, "[" + c.keyBadge + "]", px, py + 7, 0xFF9AD8B4);
            px += 22;
        }
        MahjongCrosshairController.TenpaiPreview tp = c.tenpaiPreview;
        int count = tp == null ? 0 : tp.getWaitTiles().size();
        boolean shortCaption = count * 16 + 180 > c.w;
        if (!shortCaption) {
            String cut = label("cut");
            ctx.text(font, cut, px, py + 7, 0xFFEFE6C8);
            px += font.width(cut) + 4;
        }
        MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(c.riichiCutTile), px, py, 18, 24);
        px += 22;
        String arrow = shortCaption ? "→" : label("wait_arrow");
        ctx.text(font, arrow, px, py + 7, 0xFF8BEEC4);
        px += font.width(arrow) + 4;

        if (count == 0) {
            ctx.text(this.font, label("tenpai"), px, py + 7, 0xFFD0DAD4);
            return;
        }

        int totalRem = 0;
        for (int rem : tp.getRemainingCounts()) totalRem += rem;
        String total = label("total", totalRem);
        String warning = tp.isFuritenRisk() ? label("furiten")
            : tp.areAllWaitsTsumoOnly() ? label("tsumo_only_tag") : "";
        int right = c.x + c.w - 6;
        ctx.text(font, total, right - font.width(total), py + (warning.isEmpty() ? 7 : 1), 0xFFFFDF78);
        if (!warning.isEmpty()) {
            ctx.text(font, warning, right - font.width(warning), py + 13,
                tp.isFuritenRisk() ? 0xFFFF6666 : 0xFFFFB040);
        }

        int available = right - Math.max(font.width(total), font.width(warning)) - 4 - px;
        int stride = Math.min(34, available / count);
        boolean stacked = stride < 34;
        int tileWidth = Math.min(15, stride - 1);
        for (int i = 0; i < count; i++) {
            int wt = tp.getWaitTiles().get(i);
            int rem = tp.getRemainingCounts().get(i);
            boolean waitTsumoOnly = tp.isWaitTsumoOnly(i);
            if (waitTsumoOnly) {
                ctx.fill(px - 1, py - 1, px + stride - 1, py + 25, 0x44E68A20);
            }
            int remCol = rem <= 0 ? 0xFFFF6868 : (waitTsumoOnly ? 0xFFFFC060 : 0xFFE8F4EC);
            if (stacked) {
                int tw = Math.min(13, tileWidth);
                MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(wt),
                    px + (stride - tw) / 2, py - 2, tw, 17);
                ctx.centeredText(font, String.valueOf(rem), px + stride / 2, py + 16, remCol);
            } else {
                MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(wt), px, py + 2, 15, 20);
                ctx.text(font, label("remaining", rem), px + 16, py + 7, remCol);
            }
            px += stride;
        }
    }

    private void renderSettlementCard(GuiGraphicsExtractor ctx, MahjongClientView view) {
        List<GameResult.WinRecord> wins = view.getWinRecords();
        String banner = view.getWageringStatusBanner();
        String key = "hud.ballsports.mahjong.settlement.";
        List<Component> rows = new ArrayList<>();
        int desiredWidth = 310;
        if (wins.isEmpty()) {
            rows.add(Component.literal(view.getResultReason()));
        }
        for (GameResult.WinRecord win : wins) {
            String yaku = win.getYakuNames().isEmpty() ? "" : " " + String.join("+", win.getYakuNames());
            Component row = Component.translatable(key + (win.isTsumo() ? "tsumo" : "ron"),
                view.getSeatName(win.getWinnerSeat()), MahjongText.tile(MahjongTile.fromId(win.getWinningTile())),
                win.getFan(), yaku);
            rows.add(row);
            desiredWidth = Math.max(desiredWidth, font.width(row) + 40);
        }

        int[] deltas = view.getScoreDeltas();
        StringBuilder scores = new StringBuilder();
        for (int seat = 0; seat < 4; seat++) {
            if (seat > 0) scores.append("  ");
            scores.append(view.getSeatName(seat)).append(deltas[seat] >= 0 ? "+" : "").append(deltas[seat]);
        }

        // A long list of scoring patterns or a custom name can wrap to several lines.
        int boxW = Math.min(Math.min(width - 12, 456), Math.max(desiredWidth, font.width(scores.toString()) + 20));
        int lineHeight = font.lineHeight + 2;
        int boxH = 24;
        List<List<FormattedCharSequence>> lines = new ArrayList<>();
        for (Component row : rows) {
            List<FormattedCharSequence> detail = font.split(row, boxW - (wins.isEmpty() ? 20 : 40));
            lines.add(detail);
            boxH += Math.max(22, detail.size() * lineHeight + 5);
        }
        List<FormattedCharSequence> scoreLines = font.split(Component.literal(scores.toString()), boxW - 20);
        List<FormattedCharSequence> wagerLines = banner == null || banner.isEmpty()
            ? java.util.Collections.emptyList() : font.split(Component.literal(banner), boxW - 20);
        boxH += 14 + (scoreLines.size() + wagerLines.size()) * lineHeight + (wagerLines.isEmpty() ? 0 : 5);
        float scale = Math.min(1F, (height - 70F) / boxH);
        int center = boxW / 2;
        ctx.pose().pushMatrix();
        ctx.pose().translate((width - boxW * scale) / 2F, 34);
        ctx.pose().scale(scale, scale);
        drawFrame(ctx, 0, 0, boxW, boxH, 0xD80D1712, BORDER_GOLD);
        Component title = Component.translatable(key + (view.getPhase() == GamePhase.RYUKYOKU ? "draw" : "win"));
        ctx.centeredText(font, title, center, 8, 0xFFFFEA84);
        int y = 24;
        for (int i = 0; i < lines.size(); i++) {
            if (!wins.isEmpty()) {
                MahjongTileAtlas.drawTile2D(ctx, MahjongTileAtlas.cellForTileId(wins.get(i).getWinningTile()), 10, y - 2, 14, 19);
            }
            int rowY = y + 3;
            for (FormattedCharSequence line : lines.get(i)) {
                if (wins.isEmpty()) ctx.centeredText(font, line, center, rowY, 0xFFE0E6E2);
                else ctx.text(font, line, 28, rowY, 0xFF9AF0BE);
                rowY += lineHeight;
            }
            y = Math.max(y + 22, rowY + 2);
        }
        y += 6;
        for (FormattedCharSequence line : scoreLines) {
            ctx.centeredText(font, line, center, y, 0xFFEFE6C8);
            y += lineHeight;
        }
        y += 5;
        for (FormattedCharSequence line : wagerLines) {
            ctx.centeredText(font, line, center, y, 0xFFFFD868);
            y += lineHeight;
        }
        ctx.pose().popMatrix();
    }

    private static void playClickSound() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getSoundManager() != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        double x = event.x(), y = event.y();
        int button = event.button();
        if (button == 0 && TableTopDownCamera.drag(minecraft, dx, dy)) return true;
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double x = event.x(), y = event.y();
        int button = event.button();
        if (button == 0) TableTopDownCamera.releaseDrag();
        return super.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(x, y, event.buttonInfo()));
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (button == 0) {
            for (ActionCard c : cards) {
                if (c.contains(mouseX, mouseY) && c.onClick != null) {
                    playClickSound();
                    c.onClick.run();
                    return true;
                }
            }
        }
        if (super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(mouseX, mouseY, event.buttonInfo()), doubleClick)) return true;
        if (button != 0 || getChildAt(mouseX, mouseY).isPresent()) return false;
        for (ActionCard c : cards) if (c.contains(mouseX, mouseY)) return false;
        MahjongClientView view = MahjongNetwork.getClientView(tablePos);
        if (view == null || view.getViewerSeat() < 0) return false;
        int seat = view.getViewerSeat();
        int count = view.getClosedTiles(seat).size();
        boolean drawn = view.hasDrawnTile(seat);
        net.minecraft.world.phys.Vec3 eye = minecraft.gameRenderer.mainCamera().position();
        net.minecraft.world.phys.Vec3 ray = TableTopDownCamera.cursorRay(minecraft, mouseX, mouseY);
        float shift = MahjongTableLayout.computeHandShiftX(count, drawn, view.getMeldLayout(seat));
        boolean hit = MahjongTableLayout.raycastTableTarget(tablePos.getX()+0.5, tablePos.getY(), tablePos.getZ()+0.5,
                seat, eye.x, eye.y, eye.z, ray.x, ray.y, ray.z, count, drawn, shift, true,
                TableTopDownCamera.mahjongHandTilt(tablePos)).isHit();
        return TableTopDownCamera.beginDrag(minecraft, tablePos, TableTopDownCamera.KIND_MAHJONG, !hit);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (TableTopDownCamera.onMahjongPopupScroll(this.minecraft, this.tablePos, verticalAmount)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int keyCode = event.key(), scanCode = event.scancode(), modifiers = event.modifiers();
        if (TableTopDownCamera.viewKey(minecraft, keyCode, scanCode)) return true;
        if (TableTopDownCamera.isMenuKey(event)) {
            minecraft.gui.setScreen(new MahjongConfigScreen(tablePos));
            return true;
        }
        if (GameHudFocus.openTableChat(minecraft, event)) return true;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            playClickSound();
            if (passCard != null && passCard.onClick != null) {
                passCard.onClick.run();
            } else {
                dismissAndClose();
            }
            return true;
        }
        int idx = keyCode - GLFW.GLFW_KEY_1;
        if (idx >= 0 && idx < 9) {
            String keyStr = String.valueOf(idx + 1);
            for (ActionCard c : cards) {
                if (keyStr.equals(c.keyBadge) && c.onClick != null) {
                    playClickSound();
                    c.onClick.run();
                    return true;
                }
            }
        }
        if (TableTopDownCamera.matchesToggleKey(keyCode, scanCode)) {
            TableTopDownCamera.toggle(this.minecraft);
            return true;
        }
        if (MahjongCrosshairController.keyMahjongAutoDiscard != null
            && MahjongCrosshairController.keyMahjongAutoDiscard.matches(event)) {
            MahjongClientView view = MahjongNetwork.getClientView(tablePos);
            if (MahjongCrosshairController.isAutoDiscardControlAvailable(view)) {
                playClickSound();
                MahjongNetwork.sendToServer(C2SMahjongActionPacket.toggleAutoDiscard(tablePos));
                onClose();
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private void dismissAndClose() {
        MahjongCrosshairController.setUiHoveredDiscardTile(-1);
        MahjongCrosshairController.markPromptDismissed(lastBuiltKey, currentTenpaiSig);
        onClose();
    }

    private static void drawFrame(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int bg, int border) {
        ctx.fill(x, y, x + w, y + h, bg);
        ctx.fill(x, y, x + w, y + 1, border);
        ctx.fill(x, y + h - 1, x + w, y + h, border);
        ctx.fill(x, y, x + 1, y + h, border);
        ctx.fill(x + w - 1, y, x + w, y + h, border);
    }

    private static List<Integer> extractChiPartnerPair(List<Integer> sortedCombo, int targetTile) {
        List<Integer> pair = new ArrayList<Integer>(2);
        boolean skippedTarget = false;
        for (int t : sortedCombo) {
            if (!skippedTarget && t == targetTile) {
                skippedTarget = true;
                continue;
            }
            pair.add(Integer.valueOf(t));
        }
        return pair;
    }

    private static boolean hasType(List<PlayerAction> legal, ActionType t) {
        return findFirstAction(legal, t) != null;
    }

    private static PlayerAction findFirstAction(List<PlayerAction> legal, ActionType t) {
        for (PlayerAction a : legal) {
            if (a.getType() == t) {
                return a;
            }
        }
        return null;
    }

    private static List<PlayerAction> findAllActions(List<PlayerAction> legal, ActionType t) {
        List<PlayerAction> out = new ArrayList<PlayerAction>();
        for (PlayerAction a : legal) {
            if (a.getType() == t) {
                out.add(a);
            }
        }
        return out;
    }
}
