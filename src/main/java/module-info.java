module voicefix {
    requires net.dv8tion.jda;
    requires org.slf4j;
    requires annotations;
    requires jdave.api;
    requires ch.qos.logback.core;
    requires java.desktop;
    requires jump3r;
    requires okhttp3;
    requires sherpa.onnx.jvm;

    exports com.github.regularrabbit05.clipcord;
    exports com.github.regularrabbit05.clipcord.listeners;
}