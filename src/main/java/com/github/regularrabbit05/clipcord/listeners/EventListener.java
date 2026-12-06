package com.github.regularrabbit05.clipcord.listeners;

import com.github.regularrabbit05.clipcord.BotInstance;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.channel.unions.AudioChannelUnion;
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import org.jetbrains.annotations.NotNull;
import org.slf4j.LoggerFactory;

public class EventListener extends ListenerAdapter {
    private final BotInstance botInstance;
    public EventListener(BotInstance botInstance) {
        this.botInstance = botInstance;
    }

    @Override
    public void onReady(@NotNull ReadyEvent event) {
        botInstance.setReady();
    }

    @Override
    public void onMessageReceived(@NotNull MessageReceivedEvent event) {
        if (event.getAuthor().isBot() || event.getAuthor().isSystem() || !event.isFromGuild()) return;
        if (!botInstance.getActivationWord().equalsIgnoreCase(event.getMessage().getContentDisplay())) return;
        if (botInstance.getAudioManager() != null && botInstance.getAudioManager().getConnectedChannel() != null) {
            VoiceChannel channel = botInstance.getAudioManager().getConnectedChannel().asVoiceChannel();
            if (channel.getMembers().stream().anyMatch(m -> m.getUser().getIdLong() == event.getAuthor().getIdLong())) {
                if (botInstance.getAudioManager().getReceivingHandler() instanceof CustomAudioReceiveHandle receiver) {
                    receiver.startRecording();
                    LoggerFactory.getLogger(this.getClass()).info("Manual audio recording requested for {} by {}", receiver.getVcId(), event.getAuthor().getIdLong());
                } else {
                    LoggerFactory.getLogger(this.getClass()).error("Failed to obtain Audio Receiver on message event");
                }
            }
        }
    }

    @Override
    public void onGuildVoiceUpdate(@NotNull GuildVoiceUpdateEvent event) {
        if (botInstance.isAvailable()) return;

        final AudioChannelUnion botsChannel = botInstance.getAudioManager().getConnectedChannel();
        final AudioChannelUnion oldChannel = event.getChannelLeft();

        if (event.getEntity().getIdLong() == event.getJDA().getSelfUser().getIdLong() && oldChannel != null && event.getChannelJoined() != null) {
            botInstance.leaveChannel();
            return;
        }

        if (botsChannel == null || oldChannel == null) return;
        if (botsChannel.getIdLong() != oldChannel.getIdLong()) return;
        if (event.getEntity().getIdLong() == event.getJDA().getSelfUser().getIdLong()) {
            botInstance.leaveChannel();
            return;
        }

        if (oldChannel.getMembers().stream().filter(m -> !m.getUser().isBot()).count() <= 1) {
            botInstance.leaveChannel();
        }
    }
}
