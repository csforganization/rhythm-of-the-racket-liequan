package io.github.hiroaaaa.ballsports.mahjong.client;

import io.github.hiroaaaa.ballsports.core.client.WagerNotice;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.MahjongWageringSession;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringLoanLedger;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringMode;
import io.github.hiroaaaa.ballsports.mahjong.network.C2SMahjongActionPacket;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanManager;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongWageringScreenHandler;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * 麻将下注/跟注容器界面：
 * - 展示大局局数、下注模式（1P+3AI 2x vs 多人胜者通吃）、20s 实时倒计时、底注标杆与牌桌奖池；
 * - 支持放入实物物品、使用贷款区（常见标准物品选择、数字直接输入、跨度步进与一键补齐）及欠款概览；
 * - 禁贷容器/潜影盒/收纳袋/不可堆叠/自定义附魔或组件物品。
 */
public class MahjongWageringScreen extends AbstractContainerScreen<MahjongWageringScreenHandler> {

    private static final int BG_PANEL = 0xEE101A14;
    private static final int BORDER_PANEL = 0xFF3A5243;
    private static final int BORDER_GOLD = 0xFFE2C062;
    private static final int LOAN_Y = 86;
    private static final int[] LOAN_STEPS = new int[]{-64, -16, -1, 1, 16, 64};

    public final WagerNotice wagerNotice = new WagerNotice();
    private Button confirmBtn;
    private Button foldBtn;
    private Button loanItemBtn;
    private Button loanFillBtn;
    private EditBox loanCountBox;
    private final Button[] stepBtns = new Button[LOAN_STEPS.length];

    private int presetLoanIdx = 3; // 默认 diamond
    private int loanCount = 0;
    private boolean suppressBoxListener = false;

    private ItemStack cachedBenchStack = ItemStack.EMPTY;
    private String cachedBenchId = "";
    private ItemStack cachedLoanStack = ItemStack.EMPTY;
    private String cachedLoanId = "";

    public MahjongWageringScreen(MahjongWageringScreenHandler handler, Inventory inventory, Component title) {
        super(handler, inventory, title, MahjongWageringScreenHandler.PANEL_WIDTH, MahjongWageringScreenHandler.PANEL_HEIGHT);
        this.titleLabelX = 12;
        this.titleLabelY = 6;
        this.inventoryLabelX = 12;
        this.inventoryLabelY = 147;
    }

    @Override
    protected void init() {
        super.init();

        int loanRow1Y = this.topPos + LOAN_Y;
        this.loanItemBtn = this.addRenderableWidget(Button.builder(
            Component.empty(),
            b -> {
                presetLoanIdx = (presetLoanIdx + 1) % MahjongLoanManager.PRESET_LOAN_ITEM_IDS.length;
                refreshButtonStates(MahjongNetwork.getClientView(this.menu.getTablePos()));
            }
        ).bounds(this.leftPos + 34, loanRow1Y, 84, 17).build());

        this.loanCountBox = this.addRenderableWidget(new io.github.hiroaaaa.ballsports.core.client.DigitEditBox(
            this.font, this.leftPos + 121, loanRow1Y, 80, 17, Component.empty()));
        this.loanCountBox.setMaxLength(10);
        this.loanCountBox.setHint(Component.translatable("gui.ballsports.mahjong.wager.loan_amount"));
        this.loanCountBox.setResponder(text -> {
            if (suppressBoxListener) {
                return;
            }
            if (text == null || text.isEmpty()) {
                this.loanCount = 0;
            } else {
                try {
                    long parsed = Long.parseLong(text);
                    this.loanCount = (int) Math.max(0L, Math.min((long) WageringLoanLedger.MAX_SAFE_COUNT, parsed));
                } catch (NumberFormatException ignored) {
                    this.loanCount = WageringLoanLedger.MAX_SAFE_COUNT;
                }
            }
            refreshButtonStates(MahjongNetwork.getClientView(this.menu.getTablePos()));
        });
        if (this.loanCount > 0) setLoanCountValue(this.loanCount, true);

        this.loanFillBtn = this.addRenderableWidget(Button.builder(
            Component.translatable("gui.ballsports.mahjong.wager.loan_fill"),
            b -> {
                MahjongClientView view = MahjongNetwork.getClientView(this.menu.getTablePos());
                if (view != null) {
                    int deficit = computeBenchmarkDeficit(view);
                    setLoanCountValue(deficit, true);
                    refreshButtonStates(view);
                }
            }
        ).bounds(this.leftPos + 204, loanRow1Y, 47, 17).build());

        int stepY = loanRow1Y + 19;
        int stepX = this.leftPos + 17;
        for (int i = 0; i < LOAN_STEPS.length; i++) {
            final int delta = LOAN_STEPS[i];
            String lbl = delta > 0 ? "+" + delta : String.valueOf(delta);
            this.stepBtns[i] = this.addRenderableWidget(Button.builder(
                Component.literal(lbl),
                b -> {
                    long next = Math.max(0L, Math.min((long) WageringLoanLedger.MAX_SAFE_COUNT, (long) this.loanCount + delta));
                    setLoanCountValue((int) next, true);
                    refreshButtonStates(MahjongNetwork.getClientView(this.menu.getTablePos()));
                }
            ).bounds(stepX + i * 39, stepY, 37, 16).build());
        }

        int btnY = this.topPos + 125;
        this.confirmBtn = this.addRenderableWidget(Button.builder(
            Component.translatable("gui.ballsports.mahjong.wager.confirm"),
            b -> submitConfirm()
        ).bounds(this.leftPos + 12, btnY, 118, 18).build());

        this.foldBtn = this.addRenderableWidget(Button.builder(
            Component.translatable("gui.ballsports.mahjong.wager.fold").withStyle(ChatFormatting.RED),
            b -> MahjongNetwork.sendToServer(C2SMahjongActionPacket.wagerFold(this.menu.getTablePos()))
        ).bounds(this.leftPos + 136, btnY, 118, 18).build());

        refreshButtonStates(MahjongNetwork.getClientView(this.menu.getTablePos()));
    }

    private void setLoanCountValue(int value, boolean updateTextBox) {
        this.loanCount = Math.max(0, Math.min(WageringLoanLedger.MAX_SAFE_COUNT, value));
        if (updateTextBox && this.loanCountBox != null) {
            this.suppressBoxListener = true;
            this.loanCountBox.setValue(String.valueOf(this.loanCount));
            this.suppressBoxListener = false;
        }
    }

    private void submitConfirm() {
        wagerNotice.clear();
        MahjongClientView view = MahjongNetwork.getClientView(this.menu.getTablePos());
        String loanId = resolveEffectiveLoanItemId(view);
        MahjongNetwork.sendToServer(C2SMahjongActionPacket.wagerConfirm(
            this.menu.getTablePos(),
            this.loanCount > 0 ? loanId : "",
            this.loanCount
        ));
    }

    private int computeBenchmarkDeficit(MahjongClientView view) {
        if (view == null) {
            return 0;
        }
        String benchId = view.getWageringBenchmarkItemId();
        int benchCnt = view.getWageringBenchmarkCount();
        if (benchId == null || benchId.isEmpty() || benchCnt <= 0) {
            return 0;
        }
        int realMatching = 0;
        List<ItemStack> staged = this.menu.peekNonEmptyStacks();
        for (int i = 0; i < staged.size(); i++) {
            ItemStack st = staged.get(i);
            String id = BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
            if (benchId.equals(id)) {
                realMatching = WageringLoanLedger.saturatedAdd(realMatching, st.getCount());
            }
        }
        return Math.max(0, benchCnt - realMatching);
    }

    private String resolveEffectiveLoanItemId(MahjongClientView view) {
        if (view != null && view.getWageringMode() == WageringMode.MULTIPLAYER) {
            String benchId = view.getWageringBenchmarkItemId();
            if (benchId != null && !benchId.isEmpty()) {
                return benchId;
            }
        }
        List<ItemStack> staged = this.menu.peekNonEmptyStacks();
        if (!staged.isEmpty()) {
            return BuiltInRegistries.ITEM.getKey(staged.get(0).getItem()).toString();
        }
        return MahjongLoanManager.PRESET_LOAN_ITEM_IDS[presetLoanIdx];
    }

    private boolean isLoanItemSelectionLocked(MahjongClientView view) {
        if (view != null && view.getWageringMode() == WageringMode.MULTIPLAYER
            && view.getWageringBenchmarkItemId() != null
            && !view.getWageringBenchmarkItemId().isEmpty()) {
            return true;
        }
        return !this.menu.peekNonEmptyStacks().isEmpty();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        MahjongClientView view = MahjongNetwork.getClientView(this.menu.getTablePos());
        if (view == null || !view.isWageringMatchActive() || !view.isWageringWindowActive() || !view.needsViewerWager()) {
            this.onClose();
            return;
        }
        refreshButtonStates(view);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int keyCode = event.key(), scanCode = event.scancode(), modifiers = event.modifiers();
        if (this.loanCountBox != null && this.loanCountBox.isFocused()) {
            if (keyCode == 256) {
                this.loanCountBox.setFocused(false);
                return true;
            }
            if (this.minecraft != null && this.minecraft.options.keyInventory.matches(event)) {
                return true;
            }
            if (this.loanCountBox.keyPressed(event)) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private void refreshButtonStates(MahjongClientView view) {
        if (this.confirmBtn == null || this.foldBtn == null || view == null) {
            return;
        }
        boolean isFirst = view.getWageringHandNumber() <= 1;
        this.confirmBtn.setMessage(Component.translatable(isFirst
            ? "gui.ballsports.mahjong.wager.confirm"
            : "gui.ballsports.mahjong.wager.call"));
        boolean canSubmit = validateClientStaging(view) == null;
        this.confirmBtn.active = view.needsViewerWager() && canSubmit;
        this.foldBtn.active = view.needsViewerWager();

        String loanId = resolveEffectiveLoanItemId(view);
        ItemStack loanStack = resolveItemStack(loanId, true);
        String loanName = loanStack.isEmpty() ? loanId : loanStack.getHoverName().getString();
        if (this.loanItemBtn != null) {
            this.loanItemBtn.setMessage(Component.literal(loanName));
            this.loanItemBtn.active = !isLoanItemSelectionLocked(view);
        }
        if (this.loanFillBtn != null) {
            String benchId = view.getWageringBenchmarkItemId();
            boolean hasBench = view.getWageringMode() == WageringMode.MULTIPLAYER
                && benchId != null && !benchId.isEmpty() && view.getWageringBenchmarkCount() > 0;
            this.loanFillBtn.active = hasBench;
        }
        for (int i = 0; i < this.stepBtns.length; i++) {
            if (this.stepBtns[i] != null) {
                if (LOAN_STEPS[i] < 0) {
                    this.stepBtns[i].active = this.loanCount > 0;
                } else {
                    this.stepBtns[i].active = this.loanCount < WageringLoanLedger.MAX_SAFE_COUNT;
                }
            }
        }
    }

    private Component validateClientStaging(MahjongClientView view) {
        List<ItemStack> staged = this.menu.peekNonEmptyStacks();
        if (staged.isEmpty() && this.loanCount <= 0) {
            return Component.translatable("gui.ballsports.mahjong.wager.hint_empty");
        }
        if (this.loanCount > 0) {
            if (!staged.isEmpty() && !MahjongLoanManager.isStackEligibleForLoanTemplate(staged.get(0))) {
                return Component.translatable("message.ballsports.mahjong.loan_err_forbidden_item");
            }
            String loanId = resolveEffectiveLoanItemId(view);
            if (!MahjongLoanManager.isItemIdEligibleForLoan(loanId)) {
                return Component.translatable("message.ballsports.mahjong.loan_err_forbidden_item");
            }
        }
        if (view.getWageringMode() == WageringMode.SOLO_VS_AI) {
            return null;
        }

        String firstId = null;
        int totalCount = 0;
        for (int i = 0; i < staged.size(); i++) {
            ItemStack st = staged.get(i);
            String id = BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
            if (firstId == null) {
                firstId = id;
            } else if (!firstId.equals(id)) {
                return Component.translatable("message.ballsports.mahjong.wager_err_single_item_type");
            }
            totalCount = WageringLoanLedger.saturatedAdd(totalCount, st.getCount());
        }
        if (this.loanCount > 0) {
            String loanId = resolveEffectiveLoanItemId(view);
            if (firstId == null) {
                firstId = loanId;
            } else if (!firstId.equals(loanId)) {
                return Component.translatable("message.ballsports.mahjong.wager_err_single_item_type");
            }
            totalCount = WageringLoanLedger.saturatedAdd(totalCount, this.loanCount);
        }

        String benchId = view.getWageringBenchmarkItemId();
        int benchCnt = view.getWageringBenchmarkCount();
        if (benchId != null && !benchId.isEmpty() && benchCnt > 0) {
            if (!benchId.equals(firstId) || totalCount != benchCnt) {
                ItemStack bs = resolveItemStack(benchId, false);
                String name = bs.isEmpty() ? benchId : bs.getHoverName().getString();
                return Component.translatable("message.ballsports.mahjong.wager_err_match_benchmark", name, benchCnt);
            }
        }
        return null;
    }

    private ItemStack resolveItemStack(String itemId, boolean isLoanCache) {
        if (itemId == null || itemId.isEmpty()) {
            return ItemStack.EMPTY;
        }
        String cachedId = isLoanCache ? cachedLoanId : cachedBenchId;
        if (!itemId.equals(cachedId)) {
            Identifier id = Identifier.tryParse(itemId);
            ItemStack resolved = (id != null && BuiltInRegistries.ITEM.containsKey(id))
                ? new ItemStack(BuiltInRegistries.ITEM.getValue(id))
                : ItemStack.EMPTY;
            if (isLoanCache) {
                cachedLoanId = itemId;
                cachedLoanStack = resolved;
            } else {
                cachedBenchId = itemId;
                cachedBenchStack = resolved;
            }
        }
        return isLoanCache ? cachedLoanStack : cachedBenchStack;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractBackground(context, mouseX, mouseY, delta);
        int left = this.leftPos;
        int top = this.topPos;

        context.fill(left, top, left + this.imageWidth, top + this.imageHeight, BG_PANEL);
        context.outline(left, top, this.imageWidth, this.imageHeight, BORDER_PANEL);
        context.fill(left, top, left + this.imageWidth, top + 2, BORDER_GOLD);

        MahjongClientView view = MahjongNetwork.getClientView(this.menu.getTablePos());
        if (view != null) {
            boolean solo = view.getWageringMode() == WageringMode.SOLO_VS_AI;
            Component modeText = Component.translatable(solo
                ? "gui.ballsports.mahjong.wager.mode_solo"
                : "gui.ballsports.mahjong.wager.mode_mp");
            context.text(this.font, modeText, left + 12, top + 17, solo ? 0xFFFFD868 : 0xFF8BEEC4);

            int ticks = view.getWageringCountdownTicks();
            int sec = Math.max(0, (ticks + 19) / 20);
            int secCol = sec <= 5 ? 0xFFFF6666 : (sec <= 10 ? 0xFFFFD868 : 0xFF7CE8B4);
            Component timerText = Component.translatable("gui.ballsports.mahjong.wager.timer", sec);
            int tw = this.font.width(timerText);
            context.text(this.font, timerText, left + this.imageWidth - 12 - tw, top + 17, secCol);

            // 倒计时进度条
            int barX = left + 12;
            int barY = top + 27;
            int barW = this.imageWidth - 24;
            context.fill(barX, barY, barX + barW, barY + 3, 0xFF1A2820);
            float frac = Math.max(0.0F, Math.min(1.0F, ticks / (float) MahjongWageringSession.WAGER_WINDOW_TIMEOUT_TICKS));
            int fillW = Math.round(barW * frac);
            if (fillW > 0) {
                context.fill(barX, barY, barX + fillW, barY + 3, secCol);
            }

            // 标杆/奖池与四家状态区
            context.fill(left + 12, top + 32, left + this.imageWidth - 12, top + 51, 0x990A100D);
            context.outline(left + 12, top + 32, this.imageWidth - 24, 19, 0xFF2D4035);

            String benchId = view.getWageringBenchmarkItemId();
            int benchCnt = view.getWageringBenchmarkCount();
            if (!solo && benchId != null && !benchId.isEmpty() && benchCnt > 0) {
                ItemStack bs = resolveItemStack(benchId, false);
                if (!bs.isEmpty()) {
                    context.item(bs, left + 15, top + 34);
                }
                String bName = bs.isEmpty() ? benchId : bs.getHoverName().getString();
                Component req = Component.translatable("gui.ballsports.mahjong.wager.benchmark_req", bName, benchCnt);
                drawLine(context, req, left + 34, top + 38, barW - 26, 0xFFFFEA88, mouseX, mouseY);
            } else {
                List<WageringItemEntry> pot = view.getWageringPotSummary();
                int potTotal = 0;
                for (int i = 0; i < pot.size(); i++) {
                    potTotal = WageringLoanLedger.saturatedAdd(potTotal, pot.get(i).getCount());
                }
                Component info = Component.translatable(
                    solo ? "gui.ballsports.mahjong.wager.solo_any" : "gui.ballsports.mahjong.wager.mp_first",
                    potTotal);
                drawLine(context, info, left + 16, top + 38, barW - 8, 0xFFD4DDD8, mouseX, mouseY);
            }

            Component err = validateClientStaging(view);
            Component prompt = err != null
                ? err
                : Component.translatable("gui.ballsports.mahjong.wager.ready_hint");
            int promptCol = err != null ? 0xFFFFC978 : 0xFF8BEEC4;
            int width = Math.min(barW, this.font.width(prompt));
            drawLine(context, prompt, left + (this.imageWidth - width) / 2, top + 54, barW, promptCol, mouseX, mouseY);

            // 贷款面板背景框
            context.fill(left + 12, top + LOAN_Y - 2, left + this.imageWidth - 12, top + LOAN_Y + 37, 0x990D1612);
            context.outline(left + 12, top + LOAN_Y - 2, barW, 39, 0xFF314A3C);

            // 债务概览行
            List<WageringItemEntry> debts = view.getViewerLoanDebts();
            Component debtText;
            int debtCol;
            if (debts.isEmpty()) {
                debtText = Component.translatable("gui.ballsports.mahjong.wager.debt_none");
                debtCol = 0xFF8CA396;
            } else {
                StringBuilder sb = new StringBuilder();
                int shown = Math.min(2, debts.size());
                for (int i = 0; i < shown; i++) {
                    WageringItemEntry d = debts.get(i);
                    ItemStack ds = resolveItemStack(d.getItemId(), false);
                    String dn = ds.isEmpty() ? d.getItemId() : ds.getHoverName().getString();
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(dn).append(" x").append(d.getCount());
                }
                if (debts.size() > shown) {
                    sb.append(" (+").append(debts.size() - shown).append(")");
                }
                debtText = Component.translatable("gui.ballsports.mahjong.wager.debt_summary", sb.toString());
                debtCol = 0xFFFFB040;
            }
            int debtWidth = Math.min(barW - this.font.width(this.playerInventoryTitle) - 6, this.font.width(debtText));
            drawLine(context, debtText, left + this.imageWidth - 12 - debtWidth, top + this.inventoryLabelY,
                debtWidth, debtCol, mouseX, mouseY);
        }

        // Draw directly from the container's hit rectangles, including the last hotbar slot.
        for (int i = 0; i < this.menu.slots.size(); i++) {
            Slot slot = this.menu.slots.get(i);
            int color = i < MahjongWageringScreenHandler.WAGER_SLOT_COUNT ? 0xFFB89648
                : (i >= this.menu.slots.size() - 9 ? 0xFF3E5547 : 0xFF33473B);
            drawSlotFrame(context, left + slot.x, top + slot.y, color);
        }
        wagerNotice.render(context, this.font, mouseX, mouseY);
    }

    private void drawLine(GuiGraphicsExtractor context, Component text, int x, int y, int width, int color, int mx, int my) {
        if (this.font.width(text) <= width) {
            context.text(this.font, text, x, y, color);
            return;
        }
        context.text(this.font, this.font.plainSubstrByWidth(text.getString(), width - this.font.width("…")) + "…", x, y, color);
        if (mx >= x && mx < x + width && my >= y - 1 && my < y + this.font.lineHeight) {
            WagerNotice.tooltip(context, this.font, text, mx, my);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        context.text(this.font, this.title, this.titleLabelX, this.titleLabelY, 0xFFFFEA88, true);
        MahjongClientView view = MahjongNetwork.getClientView(this.menu.getTablePos());
        if (view != null) {
            Component handTag = Component.translatable(
                view.getWageringHandNumber() <= 1
                    ? "gui.ballsports.mahjong.wager.ante_badge"
                    : "gui.ballsports.mahjong.wager.call_badge",
                view.getWageringHandNumber(),
                view.getWageringTargetHands()
            );
            int hw = this.font.width(handTag);
            context.text(this.font, handTag, this.imageWidth - 12 - hw, this.titleLabelY, 0xFFE2C062, true);

            String loanId = resolveEffectiveLoanItemId(view);
            ItemStack icon = resolveItemStack(loanId, true);
            if (!icon.isEmpty()) {
                context.item(icon, 15, LOAN_Y);
            }
        }
        context.text(this.font, this.playerInventoryTitle,
            this.inventoryLabelX, this.inventoryLabelY, 0xFFB8C9BE, false);
    }

    private static void drawSlotFrame(GuiGraphicsExtractor context, int slotX, int slotY, int borderColor) {
        context.fill(slotX - 1, slotY - 1, slotX + 17, slotY + 17, borderColor);
        context.fill(slotX, slotY, slotX + 16, slotY + 16, 0xFF1A251F);
    }
}
