package com.shuochen.util;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * 流式语音播报：AI 边生成边朗读，按中文句末标点切句、逐句无缝衔接，体验接近豆包。
 *
 * 设计要点：
 *  1) 流式 API：begin() 开会话 → feed(delta) 增量喂入 → finish() 收尾 → stop() 打断。
 *  2) 边生成边播：文本一到就逐句投递，首句延迟低；不再等全文生成完。
 *  3) 分句朗读：系统 TTS 用 QUEUE_ADD 顺序入队；模型 TTS 用「合成线程领先 + 播放队列」流水线，
 *     当前句播放时下一句已在合成，实现句间无缝。
 *  4) 防串台：generation 代次号；切对话/新消息/报错时 stop()，旧会话的异步回调全部作废。
 *  5) 代码块实时剔除：跨增量的 ``` fence 状态机，不朗读代码。
 */
public final class Speaker {
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXE = Executors.newSingleThreadExecutor();
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .callTimeout(60, TimeUnit.SECONDS)
            .connectTimeout(15, TimeUnit.SECONDS)
            .build();

    // ---- 会话状态 ----
    private static volatile long generation = 0;      // 会话代次：递增即作废旧会话
    private static volatile boolean sessionOpen = false;
    private static volatile Context appCtx;

    private static final StringBuilder wireBuf = new StringBuilder();   // 原文缓冲（未成行部分）
    private static final StringBuilder plainBuf = new StringBuilder();  // 净化后、待切句的纯文本
    private static volatile boolean fenceOpen = false;                  // 跨增量代码块状态
    private static volatile int sentSeq = 0;                            // 本会话已投递句序号

    // ---- 系统 TTS ----
    private static volatile TextToSpeech tts;
    private static volatile boolean ttsReady;
    private static final List<QueuedText> pendingSystem = new ArrayList<>(); // init 完成前缓存的句子

    // ---- 模型 TTS ----
    private static final Object PLAY_LOCK = new Object();
    private static final ArrayDeque<AudioItem> audioQueue = new ArrayDeque<>();
    private static volatile boolean playing = false;
    private static MediaPlayer player;

    private Speaker() {}

    // ==================== 公共 API ====================

    /**
     * 开启新一轮语音会话。应在用户发送消息、发起生成时调用。
     * 会打断上一轮尚未播完的内容，避免串台。语音未启用时不产生任何副作用。
     */
    public static void begin(Context c) {
        generation++;
        clearSession();
        if (c == null) return;
        appCtx = c.getApplicationContext();
        if (!enabled(appCtx)) return;
        sessionOpen = true;
        sentSeq = 0;
        fenceOpen = false;
        wireBuf.setLength(0);
        plainBuf.setLength(0);
        // 预热系统 TTS：首个句子到达时无需再等引擎初始化
        if (!"model".equals(Config.getVoiceMode(appCtx))) ensureTts(appCtx, generation);
    }

    /** 喂入增量文本：实时剔除代码块、按句末标点切句并投递朗读。 */
    public static void feed(Context c, String delta) {
        if (delta == null || delta.isEmpty()) return;
        Context ctx = c != null ? c.getApplicationContext() : appCtx;
        if (ctx == null || !enabled(ctx)) return;
        if (!sessionOpen) begin(ctx);   // 生成中途才开启语音：懒启动
        if (!sessionOpen) return;
        final long gen = generation;

        wireBuf.append(delta);
        // 逐行处理：完整行才解析，末行（无换行）留到下次，避免半行代码块误判
        int nl;
        while ((nl = indexOf(wireBuf, '\n')) >= 0) {
            String line = wireBuf.substring(0, nl);
            wireBuf.delete(0, nl + 1);
            consumeLine(line, gen, ctx);
        }
        // 从纯文本缓冲切出完整句投递
        for (String sentence : drainSentences(plainBuf, false)) {
            enqueue(gen, sentence, ctx);
        }
    }

    /** 收尾：把缓冲区剩余文本（无句末标点的半句）作为一句投递。 */
    public static void finish(Context c) {
        Context ctx = c != null ? c.getApplicationContext() : appCtx;
        if (ctx == null || !enabled(ctx) || !sessionOpen) return;
        final long gen = generation;
        // 末行也可能没有换行符，一并处理
        if (wireBuf.length() > 0) {
            String line = wireBuf.toString();
            wireBuf.setLength(0);
            consumeLine(line, gen, ctx);
        }
        for (String sentence : drainSentences(plainBuf, true)) {
            enqueue(gen, sentence, ctx);
        }
        sessionOpen = false;   // 只停止接收新文本；已投递的句子继续播完
    }

    /** 立即停止播报并作废当前会话。切对话 / 报错 / 新消息时调用。 */
    public static void stop() {
        generation++;
        clearSession();
    }

    /** 一次性朗读整段文本（兼容旧调用 / 历史消息手动播报）。 */
    public static void speak(Context c, String text) {
        String clean = cleanForSpeech(text);
        if (clean == null || clean.trim().isEmpty()) return;
        stop();
        begin(c);
        if (!sessionOpen) return;
        // 把整段按行喂入再强制收尾，复用同一条流水线
        String[] lines = clean.split("\n");
        for (String line : lines) {
            plainBuf.append(line.replace('\n', ' ')).append(' ');
        }
        final long gen = generation;
        for (String sentence : drainSentences(plainBuf, true)) {
            enqueue(gen, sentence, appCtx);
        }
        sessionOpen = false;
    }

    /** 当前是否正在朗读（供 UI 显示状态，可选）。 */
    public static boolean isSpeaking() {
        if ("model".equals(appCtx == null ? "" : Config.getVoiceMode(appCtx))) {
            synchronized (PLAY_LOCK) { return playing || !audioQueue.isEmpty(); }
        }
        return tts != null && tts.isSpeaking();
    }

    // ==================== 分句 / 净化 ====================

    private static boolean enabled(Context c) {
        try { return Config.isVoiceEnabled(c); } catch (Throwable ignored) { return false; }
    }

    private static int indexOf(StringBuilder sb, char ch) {
        for (int i = 0; i < sb.length(); i++) if (sb.charAt(i) == ch) return i;
        return -1;
    }

    /** 处理一个完整行：维护代码块状态，把可朗读内容写入 plainBuf。 */
    private static void consumeLine(String line, long gen, Context c) {
        if (gen != generation) return;
        String t = line.trim();
        if (t.startsWith("```") || t.startsWith("~~~")) {
            fenceOpen = !fenceOpen;   // 代码块开关，代码整体不朗读
            return;
        }
        if (fenceOpen) return;
        if (t.isEmpty()) {
            plainBuf.append('\n');    // 空行作为段落停顿
            return;
        }
        String cleaned = cleanForSpeech(t);
        if (!cleaned.isEmpty()) plainBuf.append(cleaned).append('\n');
    }

    private static boolean isSentenceEnd(char ch) {
        return ch == '。' || ch == '！' || ch == '!' || ch == '？' || ch == '?'
                || ch == '；' || ch == ';' || ch == '…';
    }

    /**
     * 从 buf 头部切出所有完整句；标点保留在句尾以获得自然停顿。
     * force=true 时把剩余文本也作为一句（用于收尾）。
     */
    static List<String> drainSentences(StringBuilder buf, boolean force) {
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < buf.length()) {
            char ch = buf.charAt(i);
            if (isSentenceEnd(ch)) {
                int end = i + 1;
                // 连续标点/收尾引号并入同一句（如 ？！、……、"你好。"）
                while (end < buf.length()) {
                    char nx = buf.charAt(end);
                    if (isSentenceEnd(nx) || nx == '"' || nx == '\'' || nx == '”'
                            || nx == '’' || nx == '）' || nx == ')') end++;
                    else break;
                }
                String sent = normalize(buf.substring(0, end));
                buf.delete(0, end);
                if (!sent.isEmpty()) out.add(sent);
                i = 0;
            } else {
                i++;
            }
        }
        if (force) {
            String rest = normalize(buf.toString());
            buf.setLength(0);
            if (!rest.isEmpty()) out.add(rest);
        }
        return out;
    }

    private static String normalize(String s) {
        // 段落换行 / 多余空白收敛为单个空格，朗读更顺
        return s.replace('\n', ' ').replaceAll("[ \\t\\x0B\\f\\r]+", " ").trim();
    }

    /** 投递一句：按模式路由到系统 TTS 队列或模型合成流水线。 */
    private static void enqueue(long gen, String sentence, Context c) {
        if (gen != generation || sentence == null || sentence.isEmpty()) return;
        if ("model".equals(Config.getVoiceMode(c))) {
            enqueueModel(gen, sentence, c, ++sentSeq);
        } else {
            enqueueSystem(gen, sentence);
        }
    }

    // ==================== 系统 TTS：逐句 QUEUE_ADD ====================

    private static void ensureTts(final Context c, final long genAtInit) {
        if (tts != null) return;
        try {
            tts = new TextToSpeech(c, status -> {
                if (status != TextToSpeech.SUCCESS) { ttsReady = false; return; }
                ttsReady = true;
                int r = tts.setLanguage(Locale.CHINA);
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.getDefault());
                }
                // 豆包式节奏：语速略快于默认、音调自然
                try { tts.setSpeechRate(voiceRate(c)); } catch (Throwable ignored) {}
                try { tts.setPitch(1.0f); } catch (Throwable ignored) {}
                // 按序补发初始化期间缓存的句子；代次不符的直接丢弃，防串台
                List<QueuedText> flush;
                synchronized (pendingSystem) {
                    flush = new ArrayList<>(pendingSystem);
                    pendingSystem.clear();
                }
                for (QueuedText q : flush) {
                    if (q.gen != generation) continue;
                    tts.speak(q.text, TextToSpeech.QUEUE_ADD, null, "sr_" + q.gen + "_" + q.seq);
                }
            });
        } catch (Throwable ignored) {
            ttsReady = false;
        }
    }

    private static void enqueueSystem(long gen, String sentence) {
        QueuedText q = new QueuedText(gen, sentence, ++sentSeq);
        if (ttsReady && tts != null) {
            tts.speak(sentence, TextToSpeech.QUEUE_ADD, null, "sr_" + gen + "_" + q.seq);
        } else {
            synchronized (pendingSystem) { pendingSystem.add(q); }
            ensureTts(appCtx, gen);
        }
    }

    private static void stopTts() {
        try { if (tts != null) tts.stop(); } catch (Throwable ignored) {}
    }

    private static final class QueuedText {
        final long gen; final String text; final int seq;
        QueuedText(long gen, String text, int seq) { this.gen = gen; this.text = text; this.seq = seq; }
    }

    // ==================== 模型 TTS：合成播放流水线 ====================

    private static final class AudioItem {
        final long gen; final File file;
        AudioItem(long gen, File file) { this.gen = gen; this.file = file; }
    }

    private static void enqueueModel(final long gen, final String sentence, final Context c, final int seq) {
        EXE.execute(() -> {
            if (gen != generation) return;
            File audio = synthesize(gen, sentence, c, seq);
            if (audio == null || gen != generation) return;
            synchronized (PLAY_LOCK) { audioQueue.add(new AudioItem(gen, audio)); }
            MAIN.post(() -> tryPlayNext());
        });
    }

    /** 调用 OpenAI 兼容 /audio/speech 合成单句。失败返回 null。 */
    private static File synthesize(long gen, String text, Context c, int seq) {
        try {
            String base = Config.getVoiceTtsBase(c);
            if (base.isEmpty()) base = Config.getActiveBase(c);
            while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
            String url = base + "/audio/speech";

            String body = "{\"model\":\"" + escapeJson(Config.getVoiceModel(c))
                    + "\",\"input\":\"" + escapeJson(text)
                    + "\",\"voice\":\"" + escapeJson(Config.getVoiceSpeaker(c))
                    + "\",\"speed\":" + voiceRate(c) + "}";

            Request.Builder rb = new Request.Builder().url(url).post(RequestBody.create(JSON, body));
            String key = Config.getActiveKey(c);
            if (!key.isEmpty()) rb.header("Authorization", "Bearer " + key);

            try (Response resp = HTTP.newCall(rb.build()).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return null;
                byte[] data = resp.body().bytes();
                if (data.length == 0) return null;
                File dir = new File(c.getCacheDir(), "tts_stream");
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, "s_" + gen + "_" + seq + ".mp3");
                try (FileOutputStream fos = new FileOutputStream(f)) { fos.write(data); }
                return f;
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 顺序播放已合成的句子；播放当前句时合成线程已在备下一句，实现无缝衔接。 */
    private static void tryPlayNext() {
        AudioItem item;
        synchronized (PLAY_LOCK) {
            if (playing) return;
            item = audioQueue.poll();
            if (item == null) return;
            if (item.gen != generation) return;
            playing = true;
        }
        playAudio(item);
    }

    private static void playAudio(final AudioItem item) {
        try {
            MediaPlayer mp = new MediaPlayer();
            player = mp;
            mp.setDataSource(item.file.getAbsolutePath());
            mp.setOnCompletionListener(m -> {
                releasePlayer();
                delete(item.file);
                synchronized (PLAY_LOCK) { playing = false; }
                if (item.gen == generation) tryPlayNext();
            });
            mp.setOnErrorListener((m, what, extra) -> {
                releasePlayer();
                delete(item.file);
                synchronized (PLAY_LOCK) { playing = false; }
                if (item.gen == generation) tryPlayNext();
                return true;
            });
            mp.prepare();
            mp.start();
        } catch (Throwable ignored) {
            releasePlayer();
            delete(item.file);
            synchronized (PLAY_LOCK) { playing = false; }
            tryPlayNext();
        }
    }

    private static void releasePlayer() {
        try {
            if (player != null) { player.release(); player = null; }
        } catch (Throwable ignored) {}
    }

    // ==================== 清理 / 工具 ====================

    private static void clearSession() {
        sessionOpen = false;
        stopTts();
        synchronized (pendingSystem) { pendingSystem.clear(); }
        releasePlayer();
        synchronized (PLAY_LOCK) {
            playing = false;
            for (AudioItem it : audioQueue) delete(it.file);
            audioQueue.clear();
        }
        wireBuf.setLength(0);
        plainBuf.setLength(0);
        fenceOpen = false;
    }

    private static void delete(File f) {
        try { if (f != null && f.exists()) f.delete(); } catch (Throwable ignored) {}
    }

    private static float voiceRate(Context c) {
        try {
            float r = Config.getVoiceRate(c);
            return (r >= 0.5f && r <= 2.0f) ? r : 1.05f;
        } catch (Throwable ignored) { return 1.05f; }
    }

    /** 朗读前净化：去掉 markdown 符号、代码块、图片链接、裸 URL 等不应被读出的内容。 */
    static String cleanForSpeech(String text) {
        if (text == null) return "";
        String s = text;
        s = s.replaceAll("(?s)```.*?```|~~~.*?~~~", " ");
        s = s.replaceAll("`([^`]*)`", "$1");
        s = s.replaceAll("!\\[[^\\]]*\\]\\([^)]*\\)", " ");
        s = s.replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1");
        s = s.replaceAll("(?i)https?://\\S+", " ");
        s = s.replaceAll("(?s)\\*\\*(.+?)\\*\\*", "$1");
        s = s.replaceAll("(?s)__(.+?)__", "$1");
        s = s.replaceAll("(?s)~~(.+?)~~", "$1");
        s = s.replaceAll("(?m)^\\s*(#{1,6})\\s*", "");
        s = s.replaceAll("(?m)^\\s*[-*+]\\s+", "");
        s = s.replaceAll("(?m)^\\s*\\d+\\.\\s+", "");
        s = s.replaceAll("(?m)^\\s*>\\s?", "");
        s = s.replaceAll("(?m)^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$", "");
        s = s.replaceAll("\\|", "，");
        s = s.replaceAll("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{2190}-\\x{21FF}\\x{2B00}-\\x{2BFF}\\x{FE0F}]", " ");
        s = s.replaceAll("[（）()【】\\[\\]《》〈〉「」『』“”‘’]", " ");
        s = s.replaceAll("[~^&=+×÷#@$§¶•·°′″…—–/\\\\]", " ");
        s = s.replaceAll("(\\d+(?:\\.\\d+)?)\\s*%", "百分之$1");
        s = s.replaceAll("%", " ");
        s = s.replaceAll(",", "，").replaceAll("!", "！").replaceAll("\\?", "？");
        s = s.replaceAll("[ \\t\\x0B\\f\\r]+", " ");
        s = s.replaceAll("[，。！？、；：]\\s+", "$0");
        s = s.replaceAll("\\n\\s*\\n+", "\n");
        return s.trim();
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(ch);
            }
        }
        return sb.toString();
    }
}
