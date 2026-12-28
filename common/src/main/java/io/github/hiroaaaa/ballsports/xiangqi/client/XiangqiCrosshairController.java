package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoardPicking;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiSelectionHelper;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Free-look crosshair & overhead top-down right-click controller for seated Xiangqi play.
 */
public final class XiangqiCrosshairController {

    /** M: open optional lobby/match action menu popup while seated at Xiangqi table. */

    private static BlockPos activeTablePos;
    private static boolean returnToUndoMenu;
    private static final XiangqiSelectionHelper.ClickEdgeLatch RIGHT_CLICK_LATCH = new XiangqiSelectionHelper.ClickEdgeLatch();

    private XiangqiCrosshairController() {
    }

    public static void reset() {
        activeTablePos = null;
        returnToUndoMenu = false;
        RIGHT_CLICK_LATCH.reset();
        XiangqiClientState.clear();
    }

    static void returnAfterChat(Minecraft mc) {
        returnToUndoMenu = mc.gui.screen() instanceof ChatScreen;
    }

    public static XiangqiTableBlockEntity seatedTable(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null
                || !(mc.player.getVehicle() instanceof XiangqiSeatEntity)) {
            return null;
        }
        BlockPos pos = ((XiangqiSeatEntity) mc.player.getVehicle()).getTablePos();
        if (pos == null || !mc.level.hasChunkAt(pos)) {
            return null;
        }
        BlockEntity be = LoadedBlocks.entity(mc.level, pos);
        return (be instanceof XiangqiTableBlockEntity && !be.isRemoved())
                ? (XiangqiTableBlockEntity) be
                : null;
    }

    public static void onClientTick(Minecraft mc) {
        boolean useDown = mc != null && mc.options != null && mc.options.keyUse.isDown();
        RIGHT_CLICK_LATCH.updateKeyState(useDown);
        XiangqiTableBlockEntity table = seatedTable(mc);
        if (table == null) {
            if (activeTablePos != null) {
                reset();
            }
            return;
        }
        if (returnToUndoMenu && (!(mc.gui.screen() instanceof ChatScreen)
                || !table.getBlockPos().equals(activeTablePos) || table.undoOfferMask() == 0)) {
            returnToUndoMenu = false;
            if (mc.gui.screen() == null && table.getBlockPos().equals(activeTablePos)
                    && table.undoOfferMask() != 0 && table.playing()) {
                mc.gui.setScreen(new XiangqiRoundScreen(table));
            }
        }
        activeTablePos = table.getBlockPos();
        refreshHover(mc, table, 1.0F);
        if (mc.gui.screen() == null && TableTopDownCamera.keyOpenMenu != null) {
            while (TableTopDownCamera.keyOpenMenu.consumeClick()) {
                mc.gui.setScreen(new XiangqiRoundScreen(table));
            }
        }
    }

    public static void refreshHover(Minecraft mc, XiangqiTableBlockEntity table, float tickDelta) {
        if (mc == null || mc.player == null || table == null) {
            return;
        }
        if (mc.gui.screen() instanceof XiangqiRoundScreen && table.playing()) return;
        if (mc.gui.screen() != null || !table.playing() || !table.board().isOngoing()) {
            XiangqiClientState.setHover(table.getBlockPos(), -1, -1);
            return;
        }
        aim(mc, table, TableTopDownCamera.getActiveAimDirection(mc, tickDelta), tickDelta);
    }

    static boolean aim(Minecraft mc, XiangqiTableBlockEntity table, Vec3 dir, float tickDelta) {
        Vec3 origin = TableTopDownCamera.getActiveAimOrigin(mc, tickDelta);
        Direction facing = table.getBlockState().hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? table.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING)
                : Direction.SOUTH;
        BlockPos p = table.getBlockPos();
        int[] cell = XiangqiBoardPicking.pickCellFromRay(table.board(),
                origin.x, origin.y, origin.z,
                dir.x, dir.y, dir.z,
                p.getX(), p.getY(), p.getZ(), facing);
        XiangqiClientState.setHover(p, cell == null ? -1 : cell[0], cell == null ? -1 : cell[1]);
        return cell != null;
    }

    public static boolean tryConsumeRightClick(Minecraft mc) {
        if (mc == null || mc.player == null || mc.gui.screen() != null) {
            return false;
        }
        XiangqiTableBlockEntity table = seatedTable(mc);
        if (table == null) {
            return false;
        }
        if (!RIGHT_CLICK_LATCH.tryConsumePress()) {
            return true;
        }
        if (mc.player.isShiftKeyDown() && mc.player.getMainHandItem().isEmpty()) {
            mc.gui.setScreen(new XiangqiSettingsScreen(table));
            return true;
        }
        if (!table.playing()) {
            mc.gui.setScreen(new XiangqiRoundScreen(table));
            return true;
        }
        refreshHover(mc, table, 1.0F);
        playHovered(mc, table);
        return true;
    }

    static void playHovered(Minecraft mc, XiangqiTableBlockEntity table) {
        if (mc.player == null || seatedTable(mc) != table || !table.playing()) return;
        int seat = table.seatOf(mc.player.getUUID());
        BlockPos p = table.getBlockPos();
        int hovCol = XiangqiClientState.hoveredCol(p);
        int hovRow = XiangqiClientState.hoveredRow(p);
        int selCol = table.selectedSeat() == seat ? table.selectedCol() : -1;
        int selRow = table.selectedSeat() == seat ? table.selectedRow() : -1;

        XiangqiSelectionHelper.Decision d = XiangqiSelectionHelper.decideRightClick(
                table.board(), seat, selCol, selRow, hovCol, hovRow);
        if (d.kind == XiangqiSelectionHelper.ClickKind.SELECT) {
            sendAction(table, XiangqiTableBlockEntity.ACT_SELECT, d.fromCol, d.fromRow, 0, 0);
            mc.player.swing(InteractionHand.MAIN_HAND);
        } else if (d.kind == XiangqiSelectionHelper.ClickKind.DESELECT) {
            sendAction(table, XiangqiTableBlockEntity.ACT_SELECT, -1, -1, 0, 0);
        } else if (d.kind == XiangqiSelectionHelper.ClickKind.MOVE) {
            sendAction(table, XiangqiTableBlockEntity.ACT_MOVE, d.fromCol, d.fromRow, d.toCol, d.toRow);
            mc.player.swing(InteractionHand.MAIN_HAND);
        }
    }

    private static void sendAction(XiangqiTableBlockEntity table, int action, int a, int b, int c, int d) {
        int rev = table.revision();
        BlockPos pos = table.getBlockPos();
        BallSportsServices.PLATFORM.sendToServer(XiangqiTableBlockEntity.ACTION, buf -> {
            buf.writeBlockPos(pos);
            buf.writeInt(rev);
            buf.writeByte(action);
            buf.writeInt(a);
            buf.writeInt(b);
            buf.writeInt(c);
            buf.writeInt(d);
        });
    }
}
