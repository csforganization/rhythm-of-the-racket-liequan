package io.github.hiroaaaa.ballsports.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.core.util.BuilderPreviewState;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

class StructureBuilderUnifiedTest {

    @Test
    void validationFlagsEnforceBoundsBorderPermissionAntiDupeAndUnbreakable() {
        assertEquals(StructureBuilderHelper.Status.OK,
                StructureBuilderHelper.checkBlockFlags(true, true, true, false, 1.5F, true));
        assertEquals(StructureBuilderHelper.Status.OUT_OF_BOUNDS,
                StructureBuilderHelper.checkBlockFlags(false, true, true, false, 1.5F, true));
        assertEquals(StructureBuilderHelper.Status.OUT_OF_BOUNDS,
                StructureBuilderHelper.checkBlockFlags(true, false, true, false, 1.5F, true));
        assertEquals(StructureBuilderHelper.Status.NO_PERMISSION,
                StructureBuilderHelper.checkBlockFlags(true, true, false, false, 1.5F, true));
        assertEquals(StructureBuilderHelper.Status.BLOCKED,
                StructureBuilderHelper.checkBlockFlags(true, true, true, true, 1.5F, true));
        assertEquals(StructureBuilderHelper.Status.BLOCKED,
                StructureBuilderHelper.checkBlockFlags(true, true, true, false, -1.0F, true));
        assertEquals(StructureBuilderHelper.Status.BLOCKED,
                StructureBuilderHelper.checkBlockFlags(true, true, true, false, 1.5F, false));
    }

    @Test
    void offsetAndPreviewStepAndConsumptionRulesAreConsistent() {
        assertEquals(1, StructureBuilderHelper.previewStep(15));
        assertEquals(2, StructureBuilderHelper.previewStep(35));
        assertEquals(4, StructureBuilderHelper.previewStep(87));

        assertTrue(StructureBuilderHelper.shouldConsumeItem(false));
        assertFalse(StructureBuilderHelper.shouldConsumeItem(true));

        BlockPos base = new BlockPos(10, 64, 20);
        for (Direction f : Direction.Plane.HORIZONTAL) {
            Direction r = f.getClockWise();
            BlockPos p = StructureBuilderHelper.offset(base, f, r, 5, 3, 2);
            assertEquals(base.relative(f, 5).relative(r, 3).above(2), p);
        }
    }

    @Test
    void allOneClickBuildersDelegateToUnifiedHelper() throws Exception {
        String[] builders = {
                "src/main/java/io/github/hiroaaaa/ballsports/card/CardParlorBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/mahjong/world/MahjongParlorBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/pingpong/item/PingPongHallBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/pingpong/item/GiantPingPongHallBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/badminton/item/BadmintonHallBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/badminton/item/BadmintonCourtItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/billiards/item/BilliardsHallBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/volleyball/VolleyBuilder.java",
                "src/main/java/io/github/hiroaaaa/ballsports/sport/baseball/item/BaseballCageBuilderItem.java",
                "src/main/java/io/github/hiroaaaa/ballsports/whacamole/item/WhacAMoleStallBuilderItem.java"
        };
        for (String rel : builders) {
            String src = new String(Files.readAllBytes(Paths.get(rel)), StandardCharsets.UTF_8);
            assertTrue(src.contains("StructureBuilderHelper.handleUse("), rel + " must use StructureBuilderHelper.handleUse");
            assertFalse(src.contains("LoadedBlocks.set(") || src.contains(".setBlockAndUpdate(")
                    || src.contains(".setBlock("), rel + " must honor protected terrain for every placement");
            assertFalse(src.contains("challenge_complete"), rel + " must not use forbidden toast sound");
        }
        String xiangqiParlor = new String(Files.readAllBytes(Paths.get(
                "src/main/java/io/github/hiroaaaa/ballsports/xiangqi/world/XiangqiParlorBuilderItem.java")), StandardCharsets.UTF_8);
        assertTrue(xiangqiParlor.contains("extends MahjongParlorBuilderItem"));
    }

    @Test
    void guideAndTooltipsDescribePreviewBeforeOverwrite() throws Exception {
        String[] builders = {"pingpong_hall_builder", "giant_pingpong_hall_builder", "badminton_hall_builder",
                "volleyball_hall", "billiards_hall_builder", "baseball_cage", "whac_stall_builder",
                "badminton_court", "volleyball_court", "beach_volleyball_court",
                "card_parlor", "xiangqi_parlor", "mahjong_parlor_builder"};
        String[] chapters = {"volley.b1", "beach.b1", "baseball.b3", "ch4.hall_note",
                "ch_mahjong.b1", "cards.b4", "whac.b3"};
        for (String lang : new String[]{"zh_cn", "en_us"}) {
            String path = "src/main/resources/assets/ballsports/lang/" + lang + ".json";
            JsonObject messages = JsonParser.parseString(new String(Files.readAllBytes(Paths.get(path)),
                    StandardCharsets.UTF_8)).getAsJsonObject();
            for (String id : builders) {
                String tip = messages.get("item.ballsports." + id + ".tip1").getAsString();
                assertTrue(tip.matches(".*[0-9]+×[0-9]+×[0-9]+.*"), id + " needs a full 3D footprint");
                assertPreviewThenBuild(tip, lang);
            }
            for (String chapter : chapters) {
                assertPreviewThenBuild(messages.get("guide.ballsports." + chapter).getAsString(), lang);
            }
        }
    }

    private static void assertPreviewThenBuild(String message, String lang) {
        String normalized = message.toLowerCase(java.util.Locale.ROOT);
        int preview = normalized.indexOf("zh_cn".equals(lang) ? "预览" : "preview");
        int confirm = normalized.indexOf("zh_cn".equals(lang) ? "潜行右键" : "shift+right-click");
        assertTrue(preview >= 0 && confirm > preview, message);
    }

    @Test
    void protectedCoreIsRequiredButNearbyTerrainCanBeSkipped() {
        StructureBuilderHelper.BlockAllowedPredicate skip = StructureBuilderHelper.allowSkipExceptCore(44, 1);
        assertFalse(skip.isAllowed(null, null, null, 44, 0, 1));
        assertTrue(skip.isAllowed(null, null, null, 43, 0, 1));
        assertTrue(skip.isAllowed(null, null, null, 44, 1, 1));
        assertTrue(skip.isAllowed(null, null, null, 44, 0, 0));
        assertTrue(skip.isAllowed(null, null, null, 44, 0, 2));
    }

    @Test
    void twoStepSelectionAndOverwriteFlagsBehaveCorrectly() {
        assertEquals(BuilderPreviewState.InteractionAction.SELECT_PREVIEW,
                BuilderPreviewState.decideAction(false, false, false, false));
        assertEquals(BuilderPreviewState.InteractionAction.SELECT_PREVIEW,
                BuilderPreviewState.decideAction(false, true, true, false));
        assertEquals(BuilderPreviewState.InteractionAction.REQUIRE_SELECT,
                BuilderPreviewState.decideAction(true, false, false, false));
        assertEquals(BuilderPreviewState.InteractionAction.REQUIRE_SELECT,
                BuilderPreviewState.decideAction(true, true, false, false));
        assertEquals(BuilderPreviewState.InteractionAction.REQUIRE_SELECT,
                BuilderPreviewState.decideAction(true, true, true, true));
        assertEquals(BuilderPreviewState.InteractionAction.BUILD_SELECTED,
                BuilderPreviewState.decideAction(true, true, true, false));

        assertEquals(StructureBuilderHelper.Status.OK,
                StructureBuilderHelper.checkOverwriteFlags(true, true, true, 1.5F));
        assertEquals(StructureBuilderHelper.Status.SKIP,
                StructureBuilderHelper.checkOverwriteFlags(true, true, true, -1.0F));
        assertEquals(StructureBuilderHelper.Status.OUT_OF_BOUNDS,
                StructureBuilderHelper.checkOverwriteFlags(false, true, true, 1.5F));
        assertEquals(StructureBuilderHelper.Status.NO_PERMISSION,
                StructureBuilderHelper.checkOverwriteFlags(true, true, false, 1.5F));
        assertTrue(BuilderPreviewState.PREVIEW_DURATION_TICKS >= 400);
    }

    @Test
    void threeDimensionalBoundsCoverExactVolumeForAllHorizontalDirections() {
        BlockPos base = new BlockPos(10, 64, 20);
        StructureBuilderHelper.Spec spec = new StructureBuilderHelper.Spec(
                1, 15, 7, -1, 7, 8, 2, 1, 20, 1.0, 1.0, 1.0, 0.7F, 1.0F, 0.7F, 1.0F);
        for (Direction f : Direction.Plane.HORIZONTAL) {
            BuilderPreviewState.Bounds b = BuilderPreviewState.computeBounds(base, f, f.getClockWise(), spec);
            assertEquals(9, b.sizeY());
            assertEquals(63, b.minY);
            assertEquals(71, b.maxY);
            assertEquals(15, b.sizeX());
            assertEquals(15, b.sizeZ());
        }
    }
}
