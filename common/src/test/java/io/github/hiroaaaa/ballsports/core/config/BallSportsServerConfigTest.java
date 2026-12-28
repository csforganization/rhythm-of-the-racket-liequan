package io.github.hiroaaaa.ballsports.core.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.core.TestRegistries;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BallSportsServerConfigTest {

	@Test
	void successiveOperatorChangesOnlyModifySelectedRows(@TempDir Path dir) throws IOException {
		Path file = dir.resolve(BallSportsServerConfig.FILE_NAME);
		Files.writeString(file, "{\"custom\":{\"value\":13}}");
		assertTrue(BallSportsServerConfig.setDisabled(file, true, "pingpong", true));
		assertTrue(BallSportsServerConfig.setDisabled(file, true, "baseball", true));
		assertTrue(BallSportsServerConfig.setDisabled(file, true, "pingpong", false));
		assertTrue(BallSportsServerConfig.setDisabled(file, true, "baseball", true));
		assertEquals(Set.of("baseball"), BallSportsServerConfig.disabledGames());
		JsonObject result = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		assertEquals(13, result.getAsJsonObject("custom").get("value").getAsInt());
		assertEquals("[\"baseball\"]", result.getAsJsonArray("disabledGames").toString());
		assertEquals(0, result.getAsJsonArray("disabledItems").size());
	}

	@Test
	void individualCardGamesAndSharedTableRestrictionsAreIndependent(@TempDir Path dir) {
		Path file = dir.resolve(BallSportsServerConfig.FILE_NAME);
		assertTrue(BallSportsServerConfig.setDisabled(file, true, "starlight", true));
		assertFalse(BallSportsServerConfig.isGameEnabled("STARLIGHT"));
		assertTrue(BallSportsServerConfig.isItemEnabled("card_table"));
		assertTrue(BallSportsServerConfig.isGameEnabled("UNO"));
		assertTrue(BallSportsServerConfig.setDisabled(file, true, "card", true));
		assertFalse(BallSportsServerConfig.isItemEnabled("card_table"));
		for (String id : BallSportsServerConfig.CARD_GAMES) assertFalse(BallSportsServerConfig.isGameEnabled(id));
		assertTrue(BallSportsServerConfig.setDisabled(file, true, "card", false));
		assertTrue(BallSportsServerConfig.isGameEnabled("UNO"));
		assertFalse(BallSportsServerConfig.isGameEnabled("STARLIGHT"));
		assertTrue(BallSportsServerConfig.setDisabled(file, true, "starlight", false));
		assertTrue(BallSportsServerConfig.isGameEnabled("STARLIGHT"));
	}

	@Test
	void rejectedIdsNeverCreateAFileOrChangePolicy(@TempDir Path dir) {
		Path file = dir.resolve(BallSportsServerConfig.FILE_NAME);
		TestRegistries.prepare();
		for (String id : new String[] {"*", "missing", "minecraft:stone", "ballsports:unknown", "bad id", null}) {
			assertFalse(BallSportsServerConfig.setDisabled(file, false, id, true));
			assertFalse(BallSportsServerConfig.setDisabled(file, true, id, true));
		}
		assertFalse(Files.exists(file));
		assertTrue(BallSportsServerConfig.disabledGames().isEmpty());
		assertTrue(BallSportsServerConfig.disabledItems().isEmpty());
	}

	@Test
	void badJsonCannotBeOverwrittenOrPartiallyApplied(@TempDir Path dir) throws IOException {
		Path file = dir.resolve(BallSportsServerConfig.FILE_NAME);
		assertTrue(BallSportsServerConfig.setDisabled(file, true, "badminton", true));
		Files.writeString(file, "{");
		assertFalse(BallSportsServerConfig.setDisabled(file, true, "billiards", true));
		assertEquals(Set.of("badminton"), BallSportsServerConfig.disabledGames());
		assertEquals("{", Files.readString(file));
	}

	@Test
	void clearingWildcardKeepsIndividualRestrictions(@TempDir Path dir) {
		FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
		try {
			input.writeVarInt(1).writeUtf("baseball_bat");
			input.writeVarInt(2).writeUtf("*").writeUtf("pingpong");
			BallSportsServerConfig.readFromBuf(input);
			assertFalse(BallSportsServerConfig.isGameEnabled("baseball"));
			assertTrue(BallSportsServerConfig.setDisabled(dir.resolve("test.json"), true, "*", false));
			assertTrue(BallSportsServerConfig.isGameEnabled("baseball"));
			assertFalse(BallSportsServerConfig.isGameEnabled("pingpong"));
			assertFalse(BallSportsServerConfig.isItemEnabled("baseball_bat"));
		} finally {
			input.release();
		}
	}

	@AfterEach
	void clearNetworkCopy() {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buffer.writeVarInt(0);
			buffer.writeVarInt(0);
			BallSportsServerConfig.readFromBuf(buffer);
		} finally {
			buffer.release();
		}
	}

	@Test
	void networkReadNormalizesItemIdsAndGameAliases() {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buffer.writeVarInt(2);
			buffer.writeUtf(" PingPong_Table ");
			buffer.writeUtf("minecraft:stone");
			buffer.writeVarInt(3);
			buffer.writeUtf("BALLSPORTS:cards");
			buffer.writeUtf("whac_a_mole");
			buffer.writeUtf("not_a_game");
			BallSportsServerConfig.readFromBuf(buffer);

			assertTrue(BallSportsServerConfig.disabledItems().contains("ballsports:pingpong_table"));
			assertTrue(BallSportsServerConfig.disabledItems().contains("minecraft:stone"));
			assertEquals(2, BallSportsServerConfig.disabledGames().size());
			assertTrue(BallSportsServerConfig.disabledGames().contains("card"));
			assertTrue(BallSportsServerConfig.disabledGames().contains("whacamole"));
		} finally {
			buffer.release();
		}
	}

	@Test
	void disabledGameAlsoDisablesItsMappedItems() {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buffer.writeVarInt(0);
			buffer.writeVarInt(1);
			buffer.writeUtf("pingpong");
			BallSportsServerConfig.readFromBuf(buffer);

			assertFalse(BallSportsServerConfig.isItemEnabled("ballsports:racket_workbench"));
			assertFalse(BallSportsServerConfig.isItemEnabled("ballsports:rubber_long_pips"));
			assertTrue(BallSportsServerConfig.isItemEnabled("ballsports:pingpong_guidebook"));
			assertTrue(BallSportsServerConfig.isBlockEnabled("ballsports:scoreboard"));
			assertTrue(BallSportsServerConfig.isItemEnabled("ballsports:badminton_racket"));
			assertTrue(BallSportsServerConfig.isItemEnabled("minecraft:stone"));
		} finally {
			buffer.release();
		}
	}

	@Test
	void disablingATableAlsoCoversItsOtherBlocks() {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buffer.writeVarInt(1).writeUtf("billiards_table");
			buffer.writeVarInt(0);
			BallSportsServerConfig.readFromBuf(buffer);
			assertFalse(BallSportsServerConfig.isBlockEnabled("ballsports:billiards_table_part"));
			assertTrue(BallSportsServerConfig.isBlockEnabled("ballsports:snooker_table_part"));
			assertTrue(BallSportsServerConfig.isBlockEnabled("other:billiards_table_part"));
		} finally {
			buffer.release();
		}
	}

	@Test
	void disablingAllModItemsDoesNotBlockNormalWorldInteraction() {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			buffer.writeVarInt(1).writeUtf("*");
			buffer.writeVarInt(0);
			BallSportsServerConfig.readFromBuf(buffer);
			assertFalse(BallSportsServerConfig.isBlockEnabled("ballsports:mahjong_table"));
			assertFalse(BallSportsServerConfig.isItemEnabled("pingpong_ball"));
			assertTrue(BallSportsServerConfig.isBlockEnabled("minecraft:chest"));
			assertTrue(BallSportsServerConfig.isItemEnabled("minecraft:apple"));
		} finally {
			buffer.release();
		}
	}

	@Test
	void networkWriteAndReadPreserveNormalizedPolicy() {
		FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
		FriendlyByteBuf output = new FriendlyByteBuf(Unpooled.buffer());
		try {
			input.writeVarInt(2);
			input.writeUtf("rubber_long_pips");
			input.writeUtf("ballsports:pingpong_table");
			input.writeVarInt(1);
			input.writeUtf("cards");
			BallSportsServerConfig.readFromBuf(input);
			BallSportsServerConfig.writeToBuf(output);

			BallSportsServerConfig.readFromBuf(output);
			assertEquals(2, BallSportsServerConfig.disabledItems().size());
			assertTrue(BallSportsServerConfig.disabledItems().contains("ballsports:rubber_long_pips"));
			assertTrue(BallSportsServerConfig.disabledItems().contains("ballsports:pingpong_table"));
			assertEquals(java.util.Set.of("card"), BallSportsServerConfig.disabledGames());
		} finally {
			input.release();
			output.release();
		}
	}
}
