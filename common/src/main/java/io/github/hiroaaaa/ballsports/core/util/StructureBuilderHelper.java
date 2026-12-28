package io.github.hiroaaaa.ballsports.core.util;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/**
 * Right-click selects a position and shows its 3D wireframe. Sneak-use validates the
 * stored volume against loaded chunks, borders and permissions before placing blocks.
 */
public final class StructureBuilderHelper {

    public static final int DEFAULT_COOLDOWN_TICKS = 20;

    public enum Status {
        OK,
        OUT_OF_BOUNDS,
        NO_PERMISSION,
        BLOCKED,
        SKIP
    }

    public static final class Spec {
        public final int minDepth;
        public final int maxDepth;
        public final int halfWidth;
        public final int minY;
        public final int maxY;
        public final int centerDepth;
        public final int centerParticleY;
        public final int previewY;
        public final int particleCount;
        public final double spreadX;
        public final double spreadY;
        public final double spreadZ;
        public final float anvilVolume;
        public final float anvilPitch;
        public final float levelVolume;
        public final float levelPitch;
        public final int cooldownTicks;

        public Spec(int minDepth, int maxDepth, int halfWidth, int minY, int maxY,
                    int centerDepth, int centerParticleY, int previewY,
                    int particleCount, double spreadX, double spreadY, double spreadZ,
                    float anvilVolume, float anvilPitch, float levelVolume, float levelPitch) {
            this.minDepth = minDepth;
            this.maxDepth = maxDepth;
            this.halfWidth = halfWidth;
            this.minY = minY;
            this.maxY = maxY;
            this.centerDepth = centerDepth;
            this.centerParticleY = centerParticleY;
            this.previewY = previewY;
            this.particleCount = particleCount;
            this.spreadX = spreadX;
            this.spreadY = spreadY;
            this.spreadZ = spreadZ;
            this.anvilVolume = anvilVolume;
            this.anvilPitch = anvilPitch;
            this.levelVolume = levelVolume;
            this.levelPitch = levelPitch;
            this.cooldownTicks = DEFAULT_COOLDOWN_TICKS;
        }

        public int width() {
            return halfWidth * 2 + 1;
        }

        public int depth() {
            return maxDepth - minDepth + 1;
        }

        public int height() {
            return maxY - minY + 1;
        }
    }

    public interface BlockAllowedPredicate {
        boolean isAllowed(ServerLevel world, BlockPos pos, BlockState state, int d, int w, int y);
    }

    /** Skipping a decorative block is safe. Skipping the anchor would leave orphaned parts. */
    public static BlockAllowedPredicate allowSkipExceptCore(int depth, int height) {
        return (world, pos, state, d, w, y) -> d != depth || w != 0 || y != height;
    }

    public interface BuildCallback {
        boolean build(ServerLevel world, Player user, BlockPos base, Direction forward, Direction right);
    }

    private StructureBuilderHelper() {
    }

    public static BlockPos offset(BlockPos base, Direction forward, Direction right, int d, int w, int y) {
        return base.relative(forward, d).relative(right, w).above(y);
    }

    /** Pure preview-point stride helper so giant halls stay well-outlined without excessive particles. */
    public static int previewStep(int span) {
        if (span <= 20) return 1;
        if (span <= 48) return 2;
        return 4;
    }

    public static Status checkBlockFlags(boolean inBuildLimit, boolean inWorldBorder, boolean canModify,
                                         boolean hasBlockEntity, float hardness, boolean extraAllowed) {
        if (!inBuildLimit || !inWorldBorder) return Status.OUT_OF_BOUNDS;
        if (!canModify) return Status.NO_PERMISSION;
        if (hasBlockEntity || hardness < 0.0F || !extraAllowed) return Status.BLOCKED;
        return Status.OK;
    }

    public static boolean isUnbreakable(float hardness) {
        return hardness < 0.0F;
    }

    /** Overwrite mode: never fail on existing terrain or bedrock; skip unbreakable blocks only. */
    public static Status checkOverwriteFlags(boolean inBuildLimit, boolean inWorldBorder,
                                             boolean canModify, float hardness) {
        if (!inBuildLimit || !inWorldBorder) return Status.OUT_OF_BOUNDS;
        if (!canModify) return Status.NO_PERMISSION;
        if (isUnbreakable(hardness)) return Status.SKIP;
        return Status.OK;
    }

    public static boolean setBlockIfBreakable(Level world, BlockPos pos, BlockState nextState, int flags) {
        if (world == null || pos == null || nextState == null || !world.hasChunkAt(pos)) {
            return false;
        }
        if (isUnbreakable(world.getBlockState(pos).getDestroySpeed(world, pos))) {
            return false;
        }
        return world.setBlock(pos, nextState, flags);
    }

    public static boolean shouldConsumeItem(boolean creativeMode) {
        return !creativeMode;
    }

    public static void spawnPreviewBorder(ServerLevel world, BlockPos base, Direction forward, Direction right, Spec spec) {
        int stepD = previewStep(spec.maxDepth - spec.minDepth + 1);
        int stepW = previewStep(spec.halfWidth * 2 + 1);
        for (int d = spec.minDepth; d <= spec.maxDepth; d += stepD) {
            spawnPreviewPoint(world, offset(base, forward, right, d, -spec.halfWidth, spec.previewY));
            spawnPreviewPoint(world, offset(base, forward, right, d, spec.halfWidth, spec.previewY));
        }
        spawnPreviewPoint(world, offset(base, forward, right, spec.maxDepth, -spec.halfWidth, spec.previewY));
        spawnPreviewPoint(world, offset(base, forward, right, spec.maxDepth, spec.halfWidth, spec.previewY));
        for (int w = -spec.halfWidth; w <= spec.halfWidth; w += stepW) {
            spawnPreviewPoint(world, offset(base, forward, right, spec.minDepth, w, spec.previewY));
            spawnPreviewPoint(world, offset(base, forward, right, spec.maxDepth, w, spec.previewY));
        }
        spawnPreviewPoint(world, offset(base, forward, right, spec.centerDepth, 0, spec.previewY));
    }

    private static void spawnPreviewPoint(ServerLevel world, BlockPos p) {
        world.sendParticles(ParticleTypes.END_ROD, p.getX() + 0.5, p.getY() + 0.15, p.getZ() + 0.5, 1, 0, 0, 0, 0);
    }

    public static InteractionResult handleUse(
            Item item,
            Level world,
            Player user,
            InteractionHand hand,
            Spec spec,
            Component outOfBoundsMsg,
            Component blockedMsg,
            Component builtMsg,
            boolean useBlockedPosArg,
            String blockedPosKey,
            BlockAllowedPredicate extraAllowed,
            BuildCallback buildCallback,
            String advancementId) {
        ItemStack stack = user.getItemInHand(hand);
        if (world.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(world instanceof ServerLevel)) {
            return InteractionResult.PASS;
        }

        ServerLevel serverWorld = (ServerLevel) world;
        Identifier itemId = BuiltInRegistries.ITEM.getKey(item);
        long nowTick = serverWorld.getGameTime();
        BuilderPreviewState.Selection existing = BuilderPreviewState.get(user.getUUID());
        boolean hasSelection = existing != null;
        boolean sameItem = hasSelection && itemId.equals(existing.itemId);
        boolean expired = hasSelection && existing.isExpired(nowTick);
        BuilderPreviewState.InteractionAction action =
                BuilderPreviewState.decideAction(user.isShiftKeyDown(), hasSelection, sameItem, expired);

        if (action == BuilderPreviewState.InteractionAction.SELECT_PREVIEW) {
            Direction forward = user.getDirection();
            BlockPos base = user.blockPosition().below();
            if (user instanceof ServerPlayer) {
                BuilderPreviewState.select((ServerPlayer) user, itemId, base, forward, spec, nowTick);
            }
            user.sendOverlayMessage(Component.translatable("message.ballsports.builder_selected",
                    spec.width(), spec.depth(), spec.height()).withStyle(ChatFormatting.AQUA));
            return InteractionResult.SUCCESS;
        }

        if (action == BuilderPreviewState.InteractionAction.REQUIRE_SELECT) {
            user.sendOverlayMessage(Component.translatable("message.ballsports.builder_select_first")
                    .withStyle(ChatFormatting.YELLOW));
            return InteractionResult.FAIL;
        }

        BlockPos base = existing.base;
        Direction forward = existing.forward;
        Direction right = forward.getClockWise();

        for (int d = spec.minDepth; d <= spec.maxDepth; d++) {
            for (int w = -spec.halfWidth; w <= spec.halfWidth; w++) {
                for (int y = spec.minY; y <= spec.maxY; y++) {
                    BlockPos p = offset(base, forward, right, d, w, y);
                    if (!serverWorld.hasChunkAt(p)) {
                        user.sendOverlayMessage(outOfBoundsMsg.copy().withStyle(ChatFormatting.RED));
                        return InteractionResult.FAIL;
                    }
                    BlockState state = serverWorld.getBlockState(p);
                    Status status = checkOverwriteFlags(
                            serverWorld.isInWorldBounds(p),
                            serverWorld.getWorldBorder().isWithinBounds(p),
                            serverWorld.mayInteract(user, p),
                            state.getDestroySpeed(serverWorld, p));
                    if (status == Status.OUT_OF_BOUNDS) {
                        user.sendOverlayMessage(outOfBoundsMsg.copy().withStyle(ChatFormatting.RED));
                        return InteractionResult.FAIL;
                    }
                    if (status == Status.NO_PERMISSION) {
                        user.sendOverlayMessage(Component.translatable("message.ballsports.builder_no_permission")
                                .withStyle(ChatFormatting.RED));
                        return InteractionResult.FAIL;
                    }
                    if (status == Status.SKIP && extraAllowed != null
                            && !extraAllowed.isAllowed(serverWorld, p, state, d, w, y)) {
                        user.sendOverlayMessage(Component.translatable("message.ballsports.builder_core_blocked",
                                p.getX(), p.getY(), p.getZ()).withStyle(ChatFormatting.RED));
                        return InteractionResult.FAIL;
                    }
                }
            }
        }

        if (!buildCallback.build(serverWorld, user, base, forward, right)) {
            return InteractionResult.FAIL;
        }

        if (user instanceof ServerPlayer) {
            BuilderPreviewState.clearAndNotify((ServerPlayer) user);
        } else {
            BuilderPreviewState.clearPlayer(user.getUUID());
        }

        serverWorld.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.ANVIL_USE, SoundSource.BLOCKS, spec.anvilVolume, spec.anvilPitch);
        serverWorld.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, spec.levelVolume, spec.levelPitch);

        BlockPos center = offset(base, forward, right, spec.centerDepth, 0, spec.centerParticleY);
        serverWorld.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5,
                spec.particleCount, spec.spreadX, spec.spreadY, spec.spreadZ, 0.05);

        if (user instanceof ServerPlayer) {
            if (advancementId != null && !advancementId.isEmpty()) {
                BallSportsAdvancements.grant((ServerPlayer) user, advancementId);
            }
            user.sendOverlayMessage(builtMsg.copy().withStyle(ChatFormatting.GREEN));
        }
        if (shouldConsumeItem(user.getAbilities().instabuild)) {
            stack.shrink(1);
        }
        user.getCooldowns().addCooldown(item.getDefaultInstance(), spec.cooldownTicks);
        return InteractionResult.SUCCESS;
    }
}
