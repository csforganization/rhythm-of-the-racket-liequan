package io.github.hiroaaaa.ballsports.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.card.CardRules;
import io.github.hiroaaaa.ballsports.core.match.SportType;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Loaded at mod startup. Only operators receive a copy of the remote server policy. */
public final class BallSportsServerConfig {

	public static final String FILE_NAME = "ballsports-server.json";
	public static final List<String> GAMES = Collections.unmodifiableList(Arrays.asList(
			"pingpong", "badminton", "billiards", "volleyball", "baseball", "mahjong", "xiangqi", "card", "whacamole"));
	public static final List<String> CARD_GAMES = cardGameIds();
	private static final int CONFIG_VERSION = 1;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Set<String> DISABLED_ITEMS = new LinkedHashSet<String>();
	private static final Set<String> DISABLED_GAMES = new LinkedHashSet<String>();
	private static volatile boolean clientMayViewServerConfig;

	private BallSportsServerConfig() {
	}

	private static List<String> cardGameIds() {
		List<String> ids = new ArrayList<>();
		for (CardRules.Game game : CardRules.Game.values()) ids.add(game.name().toLowerCase(Locale.ROOT));
		return Collections.unmodifiableList(ids);
	}

	private static Path path() {
		try {
			Path configDir = BallSportsServices.PLATFORM.configDir();
			return configDir == null ? null : configDir.resolve(FILE_NAME);
		} catch (RuntimeException unavailable) {
			// Pure unit tests can load the Fabric platform without a game directory.
			return null;
		}
	}

	/** A local world's restrictions must not block actions on a different server. */
	public static synchronized void clearPolicy() {
		DISABLED_ITEMS.clear();
		DISABLED_GAMES.clear();
	}

	public static synchronized void load() {
		clearPolicy();
		Path file = path();
		if (file == null) {
			return;
		}
		boolean writeDefaults = !Files.exists(file);
		if (Files.exists(file)) {
			try {
				JsonElement parsed = JsonParser.parseString(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
				if (parsed.isJsonObject()) {
					JsonObject root = parsed.getAsJsonObject();
					readArray(root, "disabledItems", DISABLED_ITEMS, false);
					readArray(root, "disabledGames", DISABLED_GAMES, true);
					writeDefaults = !root.has("configVersion") || root.get("configVersion").getAsInt() != CONFIG_VERSION;
				}
			} catch (Exception failure) {
				BallSportsMod.LOGGER.warn("[ballsports] 读取服务端配置失败，使用默认值：{}", file, failure);
				clearPolicy();
				writeDefaults = false;
			}
		}
		if (writeDefaults) {
			save();
		}
		BallSportsMod.LOGGER.info("[ballsports] 服务端配置已加载：禁用物品 {} 项，禁用游戏 {} 项",
				DISABLED_ITEMS.size(), DISABLED_GAMES.size());
	}

	private static void readArray(JsonObject root, String key, Set<String> output, boolean game) {
		if (!root.has(key) || !root.get(key).isJsonArray()) {
			return;
		}
		JsonArray array = root.getAsJsonArray(key);
		for (JsonElement element : array) {
			if (!element.isJsonPrimitive()) {
				continue;
			}
			String value = element.getAsString();
			String normalized = game ? normalizeGame(value) : normalizeItem(value);
			if (normalized != null) {
				output.add(normalized);
			}
		}
	}

	public static synchronized void save() {
		writePolicy(path(), DISABLED_ITEMS, DISABLED_GAMES);
	}

	/** Apply one choice to the current server policy, never a client's copy of all settings. */
	public static synchronized boolean setDisabled(boolean game, String id, boolean disabled) {
		return setDisabled(path(), game, id, disabled);
	}

	static synchronized boolean setDisabled(Path file, boolean game, String id, boolean disabled) {
		Set<String> current = game ? DISABLED_GAMES : DISABLED_ITEMS;
		if ("*".equals(id)) {
			if (disabled || !current.contains(id)) return false;
		} else if (game) {
			if (!GAMES.contains(id) && !CARD_GAMES.contains(id)) return false;
		} else {
			Identifier item = id == null ? null : Identifier.tryParse(id);
			if (item == null || !BallSportsMod.MOD_ID.equals(item.getNamespace())
					|| !BuiltInRegistries.ITEM.containsKey(item)) return false;
		}
		if (current.contains(id) == disabled) return true;
		Set<String> next = new LinkedHashSet<String>(current);
		if (disabled) next.add(id);
		else next.remove(id);
		if (!writePolicy(file, game ? DISABLED_ITEMS : next, game ? next : DISABLED_GAMES)) return false;
		current.clear();
		current.addAll(next);
		return true;
	}

	private static boolean writePolicy(Path file, Set<String> disabledItems, Set<String> disabledGames) {
		if (file == null) return false;
		Path temp = null;
		try {
			JsonObject root = Files.exists(file)
					? JsonParser.parseString(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).getAsJsonObject()
					: new JsonObject();
			root.addProperty("configVersion", CONFIG_VERSION);
			root.add("disabledItems", GSON.toJsonTree(disabledItems));
			root.add("disabledGames", GSON.toJsonTree(disabledGames));
			Files.createDirectories(file.getParent());
			temp = Files.createTempFile(file.getParent(), FILE_NAME, ".tmp");
			try (BufferedWriter writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
				GSON.toJson(root, writer);
			}
			try {
				Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException unsupported) {
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
			}
			return true;
		} catch (Exception failure) {
			BallSportsMod.LOGGER.warn("[ballsports] 保存服务端配置失败：{}", file, failure);
			return false;
		} finally {
			if (temp != null) {
				try {
					Files.deleteIfExists(temp);
				} catch (java.io.IOException failure) {
					BallSportsMod.LOGGER.warn("[ballsports] 无法清理临时配置文件 {}", temp, failure);
				}
			}
		}
	}

	public static synchronized void reloadFromDisk() {
		load();
	}

	/** Client-side capability bit sent by the server. It is false until the current session is authorized. */
	public static void setClientMayViewServerConfig(boolean allowed) {
		clientMayViewServerConfig = allowed;
	}

	public static boolean canClientViewServerConfig() {
		return clientMayViewServerConfig;
	}

	public static void clearClientServerConfigAccess() {
		clientMayViewServerConfig = false;
	}

	public static synchronized Set<String> disabledItems() {
		return Collections.unmodifiableSet(new LinkedHashSet<String>(DISABLED_ITEMS));
	}

	public static synchronized Set<String> disabledGames() {
		return Collections.unmodifiableSet(new LinkedHashSet<String>(DISABLED_GAMES));
	}

	public static synchronized boolean isGameEnabled(String game) {
		if (DISABLED_GAMES.isEmpty()) return true;
		String normalized = normalizeGame(game);
		return normalized == null || (!DISABLED_GAMES.contains("*") && !DISABLED_GAMES.contains(normalized)
				&& !(DISABLED_GAMES.contains("card") && CARD_GAMES.contains(normalized)));
	}

	public static boolean isSportEnabled(SportType sport) {
		return sport == null || isGameEnabled(sport.pathName);
	}

	public static boolean isItemEnabled(ItemStack stack) {
		return stack == null || stack.isEmpty() || isItemEnabled(stack.getItem());
	}

	public static boolean isItemEnabled(Item item) {
		if (item == null) return true;
		try {
			return isItemEnabled(BuiltInRegistries.ITEM.getKey(item).toString());
		} catch (Exception ignored) {
			return true;
		}
	}

	public static boolean isItemEnabled(String id) {
		return isContentEnabled(id, false);
	}

	public static boolean isBlockEnabled(BlockState state) {
		if (state == null) return true;
		try {
			return isBlockEnabled(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
		} catch (Exception ignored) {
			return true;
		}
	}

	public static boolean isBlockEnabled(Block block) {
		if (block == null) return true;
		try {
			return isBlockEnabled(BuiltInRegistries.BLOCK.getKey(block).toString());
		} catch (Exception ignored) {
			return true;
		}
	}

	public static boolean isBlockEnabled(String id) {
		return isContentEnabled(id, true);
	}

	// Called for both hands on block interactions. Avoid copying the policy on each click.
	private static synchronized boolean isContentEnabled(String id, boolean block) {
		if (DISABLED_ITEMS.isEmpty() && DISABLED_GAMES.isEmpty()) return true;
		String normalized = normalizeItem(id);
		if (normalized == null) return true;
		if (DISABLED_ITEMS.contains(normalized)) return false;
		if (!normalized.startsWith(BallSportsMod.MOD_ID + ":")) return true;
		if (DISABLED_ITEMS.contains("*")) return false;
		if (block && normalized.endsWith("_part")) {
			normalized = normalized.substring(0, normalized.length() - 5);
			if (DISABLED_ITEMS.contains(normalized)) return false;
		}
		String game = gameForId(normalized);
		return game == null || isGameEnabled(game);
	}

	public static void writeToBuf(FriendlyByteBuf buf) {
		Set<String> items = disabledItems();
		Set<String> games = disabledGames();
		writeStrings(buf, items);
		writeStrings(buf, games);
	}

	public static synchronized void readFromBuf(FriendlyByteBuf buf) {
		clearPolicy();
		readStrings(buf, DISABLED_ITEMS, false);
		readStrings(buf, DISABLED_GAMES, true);
	}

	private static void writeStrings(FriendlyByteBuf buf, Collection<String> values) {
		buf.writeVarInt(values.size());
		for (String value : values) buf.writeUtf(value, 128);
	}

	private static void readStrings(FriendlyByteBuf buf, Set<String> values, boolean game) {
		int count = Math.min(1024, Math.max(0, buf.readVarInt()));
		for (int i = 0; i < count && buf.isReadable(); i++) {
			String normalized = game ? normalizeGame(buf.readUtf(128)) : normalizeItem(buf.readUtf(128));
			if (normalized != null) values.add(normalized);
		}
	}

	private static String normalizeItem(String raw) {
		if (raw == null) return null;
		String value = raw.trim().toLowerCase(Locale.ROOT);
		if (value.isEmpty()) return null;
		if (value.equals("*")) return "*";
		if (!value.contains(":")) value = BallSportsMod.MOD_ID + ":" + value;
		try {
			Identifier id = Identifier.parse(value);
			return id.toString();
		} catch (Exception ignored) {
			return null;
		}
	}

	private static String normalizeGame(String raw) {
		if (raw == null) return null;
		String value = raw.trim().toLowerCase(Locale.ROOT);
		if (value.startsWith("ballsports:")) value = value.substring("ballsports:".length());
		if (value.equals("cards")) value = "card";
		if (value.equals("whac-a-mole") || value.equals("whac_a_mole")) value = "whacamole";
		return value.equals("*") || GAMES.contains(value) || CARD_GAMES.contains(value) ? value : null;
	}

	private static String gameForId(String id) {
		if (id == null || !id.startsWith(BallSportsMod.MOD_ID + ":")) return null;
		String path = id.substring(BallSportsMod.MOD_ID.length() + 1);
		if (path.equals("pingpong_guidebook")) return null;
		if (path.equals("badminton_racket") || path.equals("shuttlecock") || path.startsWith("badminton_")) return "badminton";
		if (path.equals("volleyball") || path.startsWith("volleyball_") || path.startsWith("beach_")) return "volleyball";
		if (path.startsWith("billiards_") || path.startsWith("snooker_")) return "billiards";
		if (path.startsWith("baseball") || path.equals("pitching_machine") || path.equals("home_run_board")) return "baseball";
		if (path.startsWith("whac_") || path.startsWith("toy_hammer")) return "whacamole";
		if (path.startsWith("mahjong_")) return "mahjong";
		if (path.startsWith("xiangqi_")) return "xiangqi";
		if (path.equals("card_table") || path.equals("card_parlor")) return "card";
		if (path.contains("pingpong") || path.startsWith("rubber_") || path.startsWith("blade_")
				|| path.equals("racket_workbench") || path.endsWith("court_floor")) return "pingpong";
		return null;
	}
}
