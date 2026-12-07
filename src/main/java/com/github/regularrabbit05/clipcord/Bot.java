package com.github.regularrabbit05.clipcord;

import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import org.slf4j.LoggerFactory;

import java.util.Comparator;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class Bot {
    private final static String ENV_VAR_TOKEN = "BOT_TOKENS";
    private final static String ENV_VAR_TOKEN_SEPARATOR = ",";
    private final static String ENV_VAR_CHANNEL = "BOT_CHANNEL";
    private final static String ENV_VAR_WORD = "BOT_WORD";
    private final static String ENV_VAR_MODEL = "BOT_MODEL_DIR";
    private final static String ENV_VAR_CLIP_LEN = "BOT_CLIP_LEN";
    private final static String ENV_VAR_THR_LEN = "BOT_THR_LEN";
    private final static String ENV_VAR_AFT_LEN = "BOT_AFT_LEN";
    private final static String ENV_VAR_MAX_VOLUME = "BOT_MAX_VOLUME";
    private final static String ENV_VAR_SOUNDBOARD = "BOT_SOUNDBOARD";

    private static boolean isAnyBotIn(VoiceChannel vc, List<Long> bots) {
        return vc.getMembers().stream().anyMatch(u -> bots.contains(u.getIdLong()));
    }

    private static Integer parseInt(@SuppressWarnings("SameParameterValue") final String var) {
        final String parser = System.getenv(var);
        if (parser == null) return null;
        if (!parser.isEmpty()) return Integer.parseInt(parser);
        throw new IllegalArgumentException("Invalid value for ENV: " + var);
    }

    private static Long parseLong(@SuppressWarnings("SameParameterValue") final String var) {
        final String parser = System.getenv(var);
        if (parser == null) return null;
        if (!parser.isEmpty()) return Long.parseLong(parser);
        throw new IllegalArgumentException("Invalid value for ENV: " + var);
    }

    static void main(String[] args) {
        int CLIP_LEN = 60 + 30, THR_LEN = 3, AFT_LEN = 20, MAX_VOLUME = 8_000;
        long SBD_ID = 0;
        String outChannel = null, activationWord = null, modelDir = null;

        try {
            if (args.length == 0) args = System.getenv(ENV_VAR_TOKEN).split(ENV_VAR_TOKEN_SEPARATOR);
            outChannel = System.getenv(ENV_VAR_CHANNEL);
            if (outChannel == null || outChannel.isEmpty()) throw new IllegalArgumentException("Invalid value for ENV: " + ENV_VAR_CHANNEL);
            activationWord = System.getenv(ENV_VAR_WORD);
            if (activationWord == null || activationWord.isEmpty()) throw new IllegalArgumentException("Invalid value for ENV: " + ENV_VAR_WORD);
            modelDir = System.getenv(ENV_VAR_MODEL);
            if (modelDir != null && modelDir.isEmpty()) modelDir = null;
            if (modelDir != null && modelDir.equals(".")) modelDir = "";
            Integer parser;

            parser = parseInt(ENV_VAR_CLIP_LEN);
            if (parser != null) CLIP_LEN = parser;

            parser = parseInt(ENV_VAR_THR_LEN);
            if (parser != null) THR_LEN = parser;

            parser = parseInt(ENV_VAR_AFT_LEN);
            if (parser != null) AFT_LEN = parser;

            parser = parseInt(ENV_VAR_MAX_VOLUME);
            if (parser != null) MAX_VOLUME = parser;

            Long parserLong = parseLong(ENV_VAR_SOUNDBOARD);
            if (parserLong != null) SBD_ID = parserLong;
        } catch (Exception ignored) {
            System.err.println("Usage: java -jar voicefix.jar [token1] [token2] ...");
            System.err.println("Required env: " + ENV_VAR_CHANNEL + ", " + ENV_VAR_WORD);
            System.exit(1);
        }
        final LinkedList<BotInstance> bots = new LinkedList<>();
        for (String token : args) bots.push(new BotInstance(token, CLIP_LEN, THR_LEN, AFT_LEN, MAX_VOLUME, SBD_ID, outChannel, activationWord, modelDir));

        @SuppressWarnings("resource") final ScheduledExecutorService executor = Executors.newScheduledThreadPool(1);
        executor.scheduleAtFixedRate(() -> {
            List<Long> botIds = bots.stream().map(b -> b.getJDA().getSelfUser().getIdLong()).toList();
            List<BotInstance> available = bots.stream().filter(BotInstance::isAvailable).toList();
            available.stream().findFirst().ifPresent(
                    first -> first.getJDA().getGuilds().forEach(g -> {
                        final List<VoiceChannel> channels = g.getVoiceChannels().stream()
                                .filter(GuildMessageChannel::canTalk)
                                .filter(vc -> vc.getMembers().size() > 1)
                                .filter(vc -> !isAnyBotIn(vc, botIds))
                                .sorted(Comparator.comparingInt(vc -> -vc.getMembers().size()))
                                .limit(available.size()).toList();
                        for (int i = 0; i < channels.size(); i++) {
                            try {
                                available.get(i).joinChannel(channels.get(i));
                            } catch (Exception e) {
                                LoggerFactory.getLogger(Bot.class).warn("Join failed {}: {}", channels.get(i).getJDA().getSelfUser().getIdLong(), e.getMessage());
                            }
                        }
                    })
            );
        }, 5, 5, TimeUnit.SECONDS);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            LoggerFactory.getLogger(Bot.class).info("Shutting down...");
            executor.close();
            bots.forEach(BotInstance::shutdown);
        }));
    }
}
