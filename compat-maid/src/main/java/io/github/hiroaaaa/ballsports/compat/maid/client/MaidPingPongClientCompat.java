package io.github.hiroaaaa.ballsports.compat.maid.client;

import com.github.tartaricacid.touhoulittlemaid.api.event.client.MaidContainerGuiEvent;
import com.github.tartaricacid.touhoulittlemaid.client.gui.widget.button.MaidTabButton;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongCompat;
import io.github.hiroaaaa.ballsports.compat.maid.MaidPingPongConfigContainer;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.github.tartaricacid.touhoulittlemaid.util.GuiTools;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;

/**
 * Client-only Touhou Little Maid compatibility registration.
 * Isolated from common compat classes so dedicated servers never reference maid GUI classes.
 */
public final class MaidPingPongClientCompat {

	private static final Identifier SIDE = Identifier.fromNamespaceAndPath("touhou_little_maid", "textures/gui/maid_gui_side.png");

	private static void addSportsTab(MaidContainerGuiEvent.Init event) {
		int id = event.getGui().getMaid().getId();
		int containerId = event.getGui().getMenu().containerId;
		MaidTabButton tab = new MaidTabButton(event.getLeftPos() + 169, event.getTopPos() + 5,
				107, "main", button -> MaidPingPongCompat.openSports(id, containerId)) {
			@Override
			public void extractContents(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
				if (!this.active) GuiTools.guiBlit(context, SIDE, getX(), getY(), 107, 21, 24, 26);
				context.item(ModItems.PINGPONG_GUIDEBOOK.getDefaultInstance(), getX() + 4, getY() + 6);
			}

			@Override
			public void renderTooltip(GuiGraphicsExtractor context, Minecraft client, int mouseX, int mouseY) {
				context.setTooltipForNextFrame(client.font, Component.translatable("gui.ballsports.maid.difficulty.title"), mouseX, mouseY);
			}
		};
		tab.active = !(event.getGui() instanceof MaidPingPongConfigGui);
		event.addButton("ballsports:sports", tab);
	}

	private MaidPingPongClientCompat() {
	}

	public static void registerClient() {
        io.github.hiroaaaa.ballsports.compat.maid.MaidSeatHeight.modelScale = id ->
            com.github.tartaricacid.touhoulittlemaid.client.resource.models.MaidModels.getInstance()
                .getInfo(id).map(info -> info.getRenderEntityScale()).orElse(1.0F);
		MaidVoiceClient.register();
		MaidContainerGuiEvent.INIT.register(MaidPingPongClientCompat::addSportsTab);
		BallSportsServices.client().registerHandledScreen(MaidPingPongConfigContainer.TYPE, MaidPingPongConfigGui::new);
	}
}
