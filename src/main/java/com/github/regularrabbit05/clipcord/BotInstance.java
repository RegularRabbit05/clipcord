package com.github.regularrabbit05.clipcord;

import club.minnced.discord.jdave.interop.JDaveSessionFactory;
import com.github.regularrabbit05.clipcord.listeners.CustomAudioReceiveHandle;
import com.github.regularrabbit05.clipcord.listeners.EventListener;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.OnlineStatus;
import net.dv8tion.jda.api.audio.AudioModuleConfig;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.managers.AudioManager;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.utils.cache.CacheFlag;
import org.slf4j.LoggerFactory;

public class BotInstance extends ListenerAdapter {
    private static int botID = 0;

    private final int clipLen, thrLen, aftLen, maxVolume;
    private final String outputChannelID, activationWord;
    private JDA jda;
    private boolean isReady = false;
    private AudioManager audioManager = null;

    public BotInstance(final String token, int clipLen, int thrLen, int aftLen, int maxVolume, String channelID, String activationWord) {
        this.clipLen = clipLen;
        this.thrLen = thrLen;
        this.aftLen = aftLen;
        this.maxVolume = maxVolume;
        this.outputChannelID = channelID;
        this.activationWord = activationWord;
        this.jda = null;
        final int botID = BotInstance.botID++;
        final Thread task = new Thread(() -> {
            try {
                jda = JDABuilder.createDefault(token).enableCache(CacheFlag.VOICE_STATE)
                        .addEventListeners(new EventListener(this))
                        .enableIntents(GatewayIntent.GUILD_VOICE_STATES)
                        .enableIntents(GatewayIntent.GUILD_MESSAGES)
                        .enableIntents(GatewayIntent.MESSAGE_CONTENT)
                        .setAudioModuleConfig(new AudioModuleConfig().withDaveSessionFactory(new JDaveSessionFactory()))
                        .setActivity(null)
                        .setStatus(OnlineStatus.IDLE)
                        .build().awaitReady();
            } catch (InterruptedException e) {
                jda = null;
                LoggerFactory.getLogger(this.getClass()).error("Error for bot {}", botID, e);
            }
        }, "JDA-BOT-" + botID);
        task.setDaemon(false);
        task.start();
    }

    public void shutdown() {
        isReady = false;
        if (jda != null) {
            JDA jda = this.jda;
            this.jda = null;
            jda.shutdown();
            try {
                jda.awaitShutdown();
            } catch (InterruptedException ignored) {}
        }
    }

    public JDA getJDA() {
        return jda;
    }

    public boolean isReady() {
        return jda != null && isReady;
    }

    public boolean isAvailable() {
        return isReady() && audioManager == null;
    }

    public void setReady() {
        isReady = true;
    }

    public void leaveChannel() {
        if (jda == null) return;
        synchronized (this) {
            if (audioManager == null) return;
            audioManager.closeAudioConnection();
            audioManager = null;
        }
        jda.getPresence().setActivity(null);
        jda.getPresence().setStatus(OnlineStatus.IDLE);
        System.gc();
    }

    public void joinChannel(VoiceChannel channel) {
        if (jda == null) return;
        leaveChannel();
        synchronized (this) {
            AudioManager manager = channel.getGuild().getAudioManager();
            manager.setReceivingHandler(new CustomAudioReceiveHandle(this, channel.getIdLong(), clipLen, thrLen, aftLen, maxVolume));
            manager.openAudioConnection(channel);
            manager.setSelfMuted(true);
            audioManager = manager;
        }
        jda.getPresence().setActivity(null);
        jda.getPresence().setStatus(OnlineStatus.ONLINE);
    }

    public AudioManager getAudioManager() {
        return audioManager;
    }

    public void sendRecordedAudio(final FileUpload audioFile, final long channelId) {
        if (jda == null || !isReady()) return;
        TextChannel textChannelById;
        try {
            textChannelById = jda.getTextChannelById(outputChannelID);
            if (textChannelById == null) throw new IllegalStateException("No text channel found with id " + outputChannelID);
        } catch (Exception ignored) {
            LoggerFactory.getLogger(this.getClass()).error("Error for bot {}, channel {} doesn't exist", botID, outputChannelID);
            return;
        }
        if (audioFile == null) textChannelById.sendMessage(String.format("Channel <#%d>'s clip was empty!", channelId)).queue(); else
            textChannelById.sendMessage(String.format("<#%d>", channelId))
                .queue(v -> v.getChannel().asTextChannel().sendFiles(audioFile).setVoiceMessage(true).queue());
    }

    public String getActivationWord() {
        return activationWord;
    }
}
