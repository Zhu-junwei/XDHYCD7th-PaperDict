package com.xdhycd.paperdict;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Reliable Mandarin pronunciation player for Android devices:
 * 1) Checks media volume and alerts user politely if muted.
 * 2) Tries local Android TextToSpeech across Chinese locales (and alternate installed engines).
 * 3) Automatically falls back to crisp online standard Mandarin audio when local Chinese TTS
 *    is unavailable, silent, or errors out (or when user prefers online voice in Settings).
 */
public final class VoicePlayer {

    public interface OnStateListener {
        void onSpeakingChanged(boolean speaking);
    }

    private final Context appCtx;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService netExec = Executors.newSingleThreadExecutor();

    private TextToSpeech tts;
    private boolean ttsInitialized = false;
    private boolean ttsReady = false;
    private boolean triedAltEngine = false;
    private String pendingLocalText = null;
    private String lastSpokenText = null;

    private MediaPlayer mediaPlayer;
    private OnStateListener stateListener;
    private volatile boolean released = false;

    public VoicePlayer(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
        initTts(null);
    }

    public void setOnStateListener(OnStateListener l) {
        this.stateListener = l;
    }

    private void notifySpeaking(boolean speaking) {
        if (released) return;
        mainHandler.post(() -> {
            if (!released && stateListener != null) {
                stateListener.onSpeakingChanged(speaking);
            }
        });
    }

    private void initTts(String enginePackage) {
        if (released) return;
        try {
            if (tts != null) {
                try { tts.shutdown(); } catch (Exception ignored) {}
                tts = null;
            }
            TextToSpeech.OnInitListener listener = status -> {
                if (released) return;
                ttsInitialized = true;
                if (status == TextToSpeech.SUCCESS && tts != null) {
                    configureAudioAttributes(tts);
                    ttsReady = selectChineseLocale(tts);
                    tts.setSpeechRate(0.92f);
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override
                        public void onStart(String utteranceId) {
                            notifySpeaking(true);
                        }

                        @Override
                        public void onDone(String utteranceId) {
                            notifySpeaking(false);
                        }

                        @Override
                        public void onError(String utteranceId) {
                            notifySpeaking(false);
                            if (!released && lastSpokenText != null) {
                                playOnlineFallback(lastSpokenText);
                            }
                        }
                    });

                    // If default engine lacks Chinese, try another installed engine once
                    if (!ttsReady && !triedAltEngine) {
                        String alt = findAlternateEngine(tts);
                        if (alt != null) {
                            triedAltEngine = true;
                            ttsInitialized = false;
                            initTts(alt);
                            return;
                        }
                    }
                } else {
                    ttsReady = false;
                }

                if (pendingLocalText != null) {
                    String t = pendingLocalText;
                    pendingLocalText = null;
                    if (ttsReady) {
                        speakWithLocalTts(t);
                    } else {
                        playOnlineFallback(t);
                    }
                }
            };

            if (enginePackage != null) {
                tts = new TextToSpeech(appCtx, listener, enginePackage);
            } else {
                tts = new TextToSpeech(appCtx, listener);
            }
        } catch (Exception e) {
            ttsInitialized = true;
            ttsReady = false;
        }
    }

    private void configureAudioAttributes(TextToSpeech engine) {
        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build();
            engine.setAudioAttributes(attrs);
        } catch (Exception ignored) {}
    }

    private boolean selectChineseLocale(TextToSpeech engine) {
        Locale[] candidates = new Locale[]{
                Locale.SIMPLIFIED_CHINESE,
                Locale.CHINA,
                Locale.forLanguageTag("zh-CN"),
                Locale.CHINESE,
                Locale.getDefault()
        };
        for (Locale loc : candidates) {
            if (loc == null) continue;
            // Only accept Locale.getDefault() if it is Chinese
            if (loc.equals(Locale.getDefault()) && !"zh".equalsIgnoreCase(loc.getLanguage())) {
                continue;
            }
            try {
                int r = engine.setLanguage(loc);
                if (r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED) {
                    return true;
                }
            } catch (Exception ignored) {}
        }
        return false;
    }

    private String findAlternateEngine(TextToSpeech engine) {
        try {
            String defPkg = engine.getDefaultEngine();
            List<TextToSpeech.EngineInfo> engines = engine.getEngines();
            if (engines == null) return null;
            // Prefer known Chinese-capable engines first
            for (TextToSpeech.EngineInfo info : engines) {
                if (info.name != null && !info.name.equals(defPkg)) {
                    String n = info.name.toLowerCase(Locale.ROOT);
                    if (n.contains("ifly") || n.contains("baidu") || n.contains("xiaomi")
                            || n.contains("miui") || n.contains("huawei") || n.contains("samsung")
                            || n.contains("vivo") || n.contains("oppo") || n.contains("google")) {
                        return info.name;
                    }
                }
            }
            for (TextToSpeech.EngineInfo info : engines) {
                if (info.name != null && !info.name.equals(defPkg)) {
                    return info.name;
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    public void speak(String rawText) {
        if (released || rawText == null) return;
        String text = rawText.replaceAll("（[^）]*）", "").trim();
        if (text.isEmpty()) return;

        checkMediaVolume();
        stopCurrent();
        lastSpokenText = text;

        PaperTheme pref = PaperTheme.load(appCtx);
        if (pref.voiceMode == PaperTheme.VOICE_ONLINE) {
            playOnlineFallback(text);
            return;
        }

        if (ttsReady && tts != null) {
            speakWithLocalTts(text);
        } else if (!ttsInitialized) {
            pendingLocalText = text;
            notifySpeaking(true);
            // Timeout guard: if local TTS takes >1.5s to init, use online voice directly
            mainHandler.postDelayed(() -> {
                if (!released && pendingLocalText != null && pendingLocalText.equals(text)) {
                    pendingLocalText = null;
                    playOnlineFallback(text);
                }
            }, 1500);
        } else {
            playOnlineFallback(text);
        }
    }

    private void speakWithLocalTts(String text) {
        try {
            int res = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "xdhycd_" + System.currentTimeMillis());
            if (res != TextToSpeech.SUCCESS) {
                playOnlineFallback(text);
            }
        } catch (Exception e) {
            playOnlineFallback(text);
        }
    }

    private void playOnlineFallback(String text) {
        if (released) return;
        notifySpeaking(true);
        netExec.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String encoded = URLEncoder.encode(text, StandardCharsets.UTF_8.name());
                String urlStr = "https://fanyi.baidu.com/gettts?lan=zh&text=" + encoded + "&spd=4&source=web";
                File cacheFile = new File(appCtx.getCacheDir(), "tts_" + Math.abs(text.hashCode()) + ".mp3");

                if (!cacheFile.exists() || cacheFile.length() < 256) {
                    conn = (HttpURLConnection) new URL(urlStr).openConnection();
                    conn.setConnectTimeout(6000);
                    conn.setReadTimeout(8000);
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)");
                    if (conn.getResponseCode() != 200) {
                        throw new RuntimeException("HTTP " + conn.getResponseCode());
                    }
                    try (InputStream is = conn.getInputStream();
                         FileOutputStream fos = new FileOutputStream(cacheFile)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = is.read(buf)) != -1) {
                            fos.write(buf, 0, n);
                        }
                    }
                }
                if (released || cacheFile.length() < 256) {
                    notifySpeaking(false);
                    return;
                }

                mainHandler.post(() -> playMp3File(cacheFile));
            } catch (Exception e) {
                notifySpeaking(false);
                mainHandler.post(() -> Toast.makeText(
                        appCtx,
                        "朗读失败：未检测到本地中文语音，且在线朗读无法连接。可在「藏书 → 设置」中配置系统语音。",
                        Toast.LENGTH_LONG).show());
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private void playMp3File(File file) {
        if (released) return;
        try {
            stopMediaPlayer();
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            mediaPlayer.setDataSource(file.getAbsolutePath());
            mediaPlayer.setOnCompletionListener(mp -> {
                notifySpeaking(false);
                stopMediaPlayer();
            });
            mediaPlayer.setOnErrorListener((mp, what, extra) -> {
                notifySpeaking(false);
                stopMediaPlayer();
                return true;
            });
            mediaPlayer.prepare();
            mediaPlayer.start();
            notifySpeaking(true);
        } catch (Exception e) {
            notifySpeaking(false);
        }
    }

    private void checkMediaVolume() {
        try {
            AudioManager am = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
                Toast.makeText(appCtx, "当前手机媒体音量为 0，请调高音量收听朗读", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception ignored) {}
    }

    public void stopCurrent() {
        pendingLocalText = null;
        if (tts != null) {
            try { tts.stop(); } catch (Exception ignored) {}
        }
        stopMediaPlayer();
        notifySpeaking(false);
    }

    private void stopMediaPlayer() {
        if (mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) mediaPlayer.stop();
                mediaPlayer.release();
            } catch (Exception ignored) {}
            mediaPlayer = null;
        }
    }

    public void release() {
        released = true;
        stopCurrent();
        netExec.shutdownNow();
        if (tts != null) {
            try { tts.shutdown(); } catch (Exception ignored) {}
            tts = null;
        }
    }
}
