package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 游戏内客户端诊断命令 `/ballsports diag` 与 `/ballsports bend <度数>`（跨加载器通用）。
 */
public final class BallSportsDiagCommand {

	private BallSportsDiagCommand() {
	}

	public static void register() {
		BallSportsServices.client().registerDiagCommand(
				BallSportsDiagCommand::run,
				BallSportsDiagCommand::runBend);
	}

	private static int runBend(Float degrees) {
		float deg = degrees != null ? degrees.floatValue() : -1.0F;
		BallSportsModelPose.setBendOverride(deg);
		String msg = deg < 0.0F
				? "弯矩调试已关闭，恢复跟随动作"
				: String.format("调试弯矩 = %.0f°（-1 取消）", deg);
		show(msg);
		return 1;
	}

	private static void show(String message) {
		Minecraft client = Minecraft.getInstance();
		if (client.player != null) {
			client.player.sendSystemMessage(Component.literal(message));
		}
		BallSportsMod.LOGGER.info("[ballsports] {}", message);
	}

	private static int run(String note) {
		Minecraft client = Minecraft.getInstance();
		StringBuilder sb = new StringBuilder();
		sb.append("=== ballsports 诊断 ===");
		if (note != null && !note.isEmpty()) {
			sb.append(" [").append(note).append(']');
		}
		sb.append('\n').append("mod 版本: ").append(BallSportsMod.version())
				.append(" / 加载器: ").append(BallSportsServices.PLATFORM.loaderName());

		if (client.player != null) {
			boolean paddle = io.github.hiroaaaa.ballsports.core.registry.ModItems
					.isPingPongPaddle(client.player.getMainHandItem());
			sb.append('\n').append("主手是球拍: ").append(paddle ? "是" : "否");
			sb.append(" / 视角: ").append(client.options.getCameraType().name());
			sb.append(" / 进程内玩家数: ").append(client.level == null ? 0 : client.level.players().size());
		} else {
			sb.append('\n').append("不在世界内");
		}

		sb.append('\n').append(BallSportsModelPose.diagnostics());

		String full = sb.toString();
		if (client.player != null) {
			for (String line : full.split("\n")) {
				client.player.sendSystemMessage(Component.literal(line));
			}
		}
		for (String line : full.split("\n")) {
			BallSportsMod.LOGGER.info("[ballsports] {}", line);
		}
		return 1;
	}
}
