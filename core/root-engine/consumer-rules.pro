-keep class com.nlsound.core.root.NLSoundRootService { *; }
-keep class com.nlsound.core.root.DapAudioEffectTransport { *; }
-keepclassmembers class android.media.audiofx.AudioEffect {
    public <init>(java.util.UUID, java.util.UUID, int, int);
    public int setParameter(byte[], byte[]);
    public int getParameter(byte[], byte[]);
}
