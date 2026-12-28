package io.github.hiroaaaa.ballsports.core.match;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Routes maid voice subtitles by game category:
 * - sports games -> direct chat line to participants and nearby players (never HUD subtitle overlay)
 * - board/card games -> participants get S2C HUD subtitle packet only; nearby spectators get spectator chat
 * - empty-seat virtual AI -> completely silent (no UI subtitle, no chat)
 */
public final class MaidVoiceSubtitleRouter {
    public static final Identifier CHANNEL = BallSportsMod.id("maid_voice_subtitle");

    public static final class RouteResult {
        public final List<UUID> uiRecipients;
        public final List<UUID> chatRecipients;

        public RouteResult(List<UUID> uiRecipients, List<UUID> chatRecipients) {
            this.uiRecipients = uiRecipients;
            this.chatRecipients = chatRecipients;
        }
    }

    private MaidVoiceSubtitleRouter() {
    }

    public static boolean isSportGame(MaidVoiceRules.Game game) {
        if (game == null) {
            return false;
        }
        switch (game) {
            case PINGPONG:
            case BADMINTON:
            case BILLIARDS:
            case BASEBALL:
                return true;
            default:
                return false;
        }
    }

    public static boolean isSportVoiceGroup(String group) {
        return "volley".equals(group) || "whac".equals(group);
    }

    public static RouteResult route(Map<UUID, Double> playerDistSq, Set<UUID> participants,
                                    double radius, boolean virtualAi) {
        return route(playerDistSq, participants, radius, virtualAi, false);
    }

    public static RouteResult route(Map<UUID, Double> playerDistSq, Set<UUID> participants,
                                    double radius, boolean virtualAi, boolean directChatOnly) {
        List<UUID> ui = new ArrayList<UUID>();
        List<UUID> chat = new ArrayList<UUID>();
        if (virtualAi || playerDistSq == null || playerDistSq.isEmpty()) {
            return new RouteResult(ui, chat);
        }
        double limitSq = radius > 0.0 ? radius * radius : -1.0;
        for (Map.Entry<UUID, Double> entry : playerDistSq.entrySet()) {
            UUID id = entry.getKey();
            if (id == null) {
                continue;
            }
            boolean isParticipant = participants != null && participants.contains(id);
            Double distSq = entry.getValue();
            boolean inRange = limitSq > 0.0 && distSq != null && distSq.doubleValue() <= limitSq;
            Destination destination = destination(isParticipant, inRange, directChatOnly);
            if (destination == Destination.SUBTITLE) ui.add(id);
            if (destination == Destination.CHAT) chat.add(id);
        }
        return new RouteResult(ui, chat);
    }

    public static Set<UUID> toParticipantSet(Collection<UUID> ids) {
        Set<UUID> set = new HashSet<UUID>();
        if (ids == null) {
            return set;
        }
        for (UUID id : ids) {
            if (id != null) {
                set.add(id);
            }
        }
        return set;
    }

    public static String resolveMaidDisplayName(String customName, String defaultName) {
        if (customName != null && !customName.trim().isEmpty()) {
            return customName;
        }
        return defaultName == null ? "" : defaultName;
    }

    public static String maidDisplayName(Entity maid) {
        if (maid == null) {
            return "";
        }
        return ParticipantNames.snapshot(maid);
    }

    public static Component directChat(String maidName, String translationKey) {
        String safeName = maidName == null ? "" : maidName;
        return Component.translatable("voice.ballsports.subtitle_format",
                ParticipantNames.component(safeName).withStyle(ChatFormatting.LIGHT_PURPLE),
                Component.translatable(translationKey).withStyle(ChatFormatting.WHITE)).withStyle(ChatFormatting.LIGHT_PURPLE);
    }

    public static Component spectatorChat(String maidName, String translationKey) {
        return Component.translatable("voice.ballsports.spectator_prefix").withStyle(ChatFormatting.GOLD)
                .append(directChat(maidName, translationKey));
    }

    public static void sendToParticipant(ServerPlayer player, String speaker, String translationKey) {
        if (player == null || player.hasDisconnected() || translationKey == null || translationKey.isEmpty()) {
            return;
        }
        subtitle(speaker, translationKey).accept(player);
    }

    private static Consumer<ServerPlayer> subtitle(String speaker, String key) {
        return BallSportsServices.PLATFORM.publicPacket(CHANNEL, buf -> {
            buf.writeUtf(ParticipantNames.bounded(speaker == null ? "" : speaker), 128);
            buf.writeUtf(key, 256);
        });
    }

    private enum Destination { NONE, CHAT, SUBTITLE }

    private static Destination destination(boolean participant, boolean inRange, boolean directChatOnly) {
        if (participant && !directChatOnly) return Destination.SUBTITLE;
        return participant || inRange ? Destination.CHAT : Destination.NONE;
    }

    /** One spoken line. Only eligible participants share the subtitle payload. */
    static final class Delivery {
        private final String speaker;
        private final String key;
        private final boolean directChatOnly;
        private Consumer<ServerPlayer> subtitles;
        private Component chat;

        Delivery(String speaker, String key, boolean directChatOnly) {
            this.speaker = speaker;
            this.key = key;
            this.directChatOnly = directChatOnly;
        }

        void send(ServerPlayer player, boolean participant, boolean inRange) {
            Destination target = destination(participant, inRange, directChatOnly);
            if (target == Destination.SUBTITLE) {
                if (subtitles == null) subtitles = subtitle(speaker, key);
                subtitles.accept(player);
            } else if (target == Destination.CHAT) {
                if (chat == null) chat = directChatOnly ? directChat(speaker, key) : spectatorChat(speaker, key);
                player.sendSystemMessage(chat);
            }
        }
    }

    public static void dispatchSubtitleAndChat(ServerLevel world, Entity maid, String translationKey,
                                               Collection<UUID> participants, double radius, boolean virtualAi) {
        dispatchSubtitleAndChat(world, maid, translationKey, participants, radius, virtualAi, false);
    }

    public static void dispatchSubtitleAndChat(ServerLevel world, Entity maid, String translationKey,
                                               Collection<UUID> participants, double radius, boolean virtualAi,
                                               boolean directChatOnly) {
        if (world == null || maid == null || virtualAi || translationKey == null || translationKey.isEmpty()) {
            return;
        }
        Delivery line = new Delivery(maidDisplayName(maid), translationKey, directChatOnly);
        double limitSq = radius > 0.0 ? radius * radius : -1.0;
        for (ServerPlayer player : world.players()) {
            if (player == null || player.hasDisconnected()) continue;
            boolean participant = participants != null && participants.contains(player.getUUID());
            line.send(player, participant, limitSq > 0.0 && player.distanceToSqr(maid) <= limitSq);
        }
    }
}
