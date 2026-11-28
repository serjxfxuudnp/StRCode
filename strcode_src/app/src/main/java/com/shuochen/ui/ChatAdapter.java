package com.shuochen.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.shuochen.R;
import com.shuochen.api.Models;
import com.shuochen.util.BlinkAvatar;
import com.shuochen.util.Layouts;
import com.shuochen.util.Motion;
import com.shuochen.util.RemoteAssets;
import com.shuochen.util.Rounded;
import com.shuochen.util.T;

import java.util.ArrayList;
import java.util.List;
import com.shuochen.util.ToastUtil;

/** 聊天消息适配器：用户消息在右，朔辰消息在左；连续工具调用合并为可折叠列表 */
public class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.VH> {

    /** 工具数量超过该值则默认展开（展示各工具名），否则折叠为一行摘要 */
    private static final int EXPAND_THRESHOLD = 2;

    /** 图片卡片 View Tag key：占位方块 -> 对应 Seg；进度文本 -> Boolean.TRUE */
    private static final int TAG_IMG_SEG = 0x2A001;
    private static final int TAG_IMG_TEXT = 0x2A002;
    private static final int TAG_IMG_PROGRESS_BAR = 0x2A003;
    private static final int TAG_IMG_PROGRESS_FILL = 0x2A004;
    private static final int TAG_LOG_SEG = 0x2A011;
    private static final int TAG_LOG_TV = 0x2A012;
    private static final int TAG_LOG_SCROLLER = 0x2A013;

    /** 图片点击（查看大图/保存）回调，由 MainActivity 注入 */
    public interface ImageOpenListener { void open(String path, String name); }
    private ImageOpenListener imageOpenListener;
    public void setImageOpenListener(ImageOpenListener l) { this.imageOpenListener = l; }

    /** AI 消息"重新生成"回调：由宿主（MainActivity）负责删除旧消息并重新提交 */
    public interface RegenerateListener { void regenerate(ChatItem it); }
    private RegenerateListener regenerateListener;
    public void setRegenerateListener(RegenerateListener l) { this.regenerateListener = l; }

    /** 高危命令确认回调：由宿主（MainActivity）注入，点击按钮后路由到 LocalEngine */
    public interface CommandConfirmListener { void onConfirm(String cmdId, boolean allow); }
    private CommandConfirmListener commandConfirmListener;
    public void setCommandConfirmListener(CommandConfirmListener l) { this.commandConfirmListener = l; }

    /** AI 提问卡回调：用户点选（其他可输入）确定后路由到 LocalEngine */
    public interface AskCardListener { boolean onAnswer(String askId, String answer, boolean isOther, String otherText); }
    private AskCardListener askCardListener;
    public void setAskCardListener(AskCardListener l) { this.askCardListener = l; }

    /**
     * 流式文本「流光渐变 + 淡入」动画状态。
     * 每收到一个 delta，把这段新字符注册进窗口；逐帧推进后，字符从高亮色平滑淡入到正文色，
     * 形成一道沿输出方向扫过的流光，替代生硬的逐字突现。全部由主线程 Handler 驱动，可随时停止。
     */
    static final class StreamGlow {
        /** 单个字符从高亮淡入到正文色所需时间（加长，肉眼可清晰捕捉流光扫过） */
        static final long FADE_MS = 900L;
        /** 流光窗口：只让最近若干字符参与动画，避免长文本每帧刷新全部字符 */
        static final int WINDOW = 18;
        /** 每个参与动画的字符首次出现时刻（uptimeMillis），按字符索引对齐到当前文本 */
        final java.util.ArrayDeque<Character> chars = new java.util.ArrayDeque<>();
        final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        TextView target;                 // 当前挂接的 TextView
        boolean running;                 // 动画是否已启动
        long lastTick;
        boolean finishing;               // done 后进入收尾：等最后一笔自然淡入完成，不许提前掐断
        Runnable onFinish;               // 淡入真正完成后的安全收尾回调（恢复正常重绘）

        static final class Character {
            long born;
            Character(long born) { this.born = born; }
        }

        /** 注册本次新增字符（按字符数），每个字符记录出生时刻，超出窗口的旧字符出队 */
        void addChars(int count) {
            long now = android.os.SystemClock.uptimeMillis();
            for (int i = 0; i < count; i++) chars.addLast(new Character(now));
            while (chars.size() > WINDOW) chars.removeFirst();
        }

        void attach(TextView tv) {
            if (this.target == tv) return;
            this.target = tv;
        }

        void start() {
            if (running) return;
            running = true;
            lastTick = 0L;
            handler.post(tick);
        }

        void stop() {
            running = false;
            finishing = false;
            onFinish = null;
            handler.removeCallbacks(tick);
            chars.clear();
            target = null;
        }

        /**
         * done 到来时调用：不掐断最后一笔的淡入，让 tick 按原有 born 时间线继续推进。
         * 当末尾字符真正淡入到正文色（progress>=1）后，tick 会移除 Span 并回调 onFinish。
         */
        void markFinishing(Runnable onFinish) {
            this.onFinish = onFinish;
            if (!running) {
                // 动画已自然结束：直接收尾
                if (onFinish != null) onFinish.run();
                return;
            }
            finishing = true;
        }

        /**
         * 取某个"从尾部倒数"位置的字符淡入进度 [0,1]：0=刚出现(高亮)，1=已淡入(正文色)。
         * indexFromEnd=0 表示最后一个字符。找不到记录时返回 1（正常正文色）。
         */
        float progress(int indexFromEnd, long now) {
            int size = chars.size();
            if (indexFromEnd < 0 || indexFromEnd >= size) return 1f;
            // 双端队列队尾是最新字符，倒数第 indexFromEnd 个 = size-1-indexFromEnd
            java.util.Iterator<Character> it = chars.iterator();
            int idx = 0, want = size - 1 - indexFromEnd;
            Character c = null;
            while (it.hasNext()) {
                Character cur = it.next();
                if (idx == want) { c = cur; break; }
                idx++;
            }
            if (c == null) return 1f;
            float p = (now - c.born) / (float) FADE_MS;
            if (p < 0f) p = 0f;
            if (p > 1f) p = 1f;
            return p;
        }

        /** 执行单帧：应用 Span 并判定是否淡入完成；返回 true 表示动画应继续。包内可见以便真运行时测试。 */
        boolean step(long now) {
            if (!running) return false;
            TextView tv = target;
            // 不要因为 isAttachedToWindow()==false 就停摆：流式首个 delta 到来时
            // holder 往往尚未 attach，旧逻辑会把动画直接掐死且后续不再自愈。
            if (tv != null) {
                try {
                    CharSequence cs = tv.getText();
                    if (cs instanceof android.text.Spannable) {
                        applyGlow((android.text.Spannable) cs, StreamGlow.this, now);
                        tv.invalidate();
                    }
                } catch (Throwable ignored) {
                }
            }
            // 停止条件用「最新字符」(indexFromEnd=0)：它 born 最晚、最后完成，
            // 保证最后一笔真正淡入到正文色后才收尾（杜绝"输出完瞬间消失"）。
            if (!chars.isEmpty() && progress(0, now) >= 1f) {
                running = false;
                handler.removeCallbacks(tick);
                if (finishing) {
                    // 最后一笔已自然淡入到正文色：清掉残留 Span 后再通知收尾。
                    // 绝不在淡入未完成时 removeSpan——那会让文字瞬间跳回正文色（提前消失）。
                    finishing = false;
                    TextView t = target;
                    if (t != null) {
                        try {
                            CharSequence cs = t.getText();
                            if (cs instanceof android.text.Spannable) {
                                android.text.Spannable sp = (android.text.Spannable) cs;
                                for (android.text.style.CharacterStyle old
                                        : sp.getSpans(0, sp.length(), StreamGlowSpan.class)) {
                                    sp.removeSpan(old);
                                }
                                t.invalidate();
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                    Runnable cb = onFinish;
                    onFinish = null;
                    if (cb != null) cb.run();
                }
                return false;
            }
            return true;
        }

        private final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!running) return;
                if (step(android.os.SystemClock.uptimeMillis())) {
                    handler.postDelayed(this, 33L);
                }
            }
        };
    }

    /**
     * 字符级流光 Span：绘制时按该字符距尾部的淡入进度，把正文色与高亮色按比例混合。
     * 高亮色取主题强调色（浅色主题用亮蓝、深色主题用亮青），保证在深色 primary 背景上仍可见。
     */
    static final class StreamGlowSpan extends android.text.style.CharacterStyle {
        final StreamGlow glow;
        final int indexFromEnd;
        final int baseColor;
        final int glowColor;
        StreamGlowSpan(StreamGlow glow, int indexFromEnd, int baseColor, int glowColor) {
            this.glow = glow;
            this.indexFromEnd = indexFromEnd;
            this.baseColor = baseColor;
            this.glowColor = glowColor;
        }
        @Override public void updateDrawState(android.text.TextPaint ds) {
            float p = glow.progress(indexFromEnd, android.os.SystemClock.uptimeMillis());
            if (p >= 1f) { ds.setColor(baseColor); return; }
            // ease-in(二次)：高亮保持更久、末段快速淡入，形成清晰可见的流光尾迹
            // 旧 ease-out 让 p=0.5 就淡化 75%，高亮只闪约 126ms，肉眼几乎捕捉不到
            float eased = p * p;
            int r = (int) (android.graphics.Color.red(glowColor) * (1f - eased)
                    + android.graphics.Color.red(baseColor) * eased);
            int g = (int) (android.graphics.Color.green(glowColor) * (1f - eased)
                    + android.graphics.Color.green(baseColor) * eased);
            int b = (int) (android.graphics.Color.blue(glowColor) * (1f - eased)
                    + android.graphics.Color.blue(baseColor) * eased);
            ds.setColor(android.graphics.Color.rgb(r, g, b));
        }
    }

    /** 把当前窗口内每个字符的流光 Span 应用到 Spannable：先清旧 Span，再按尾部位置重设 */
    static void applyGlow(android.text.Spannable sp, StreamGlow glow, long now) {
        // 先移除上一次的流光 Span
        for (android.text.style.CharacterStyle old : sp.getSpans(0, sp.length(), StreamGlowSpan.class)) {
            sp.removeSpan(old);
        }
        TextView tv = glow.target;
        if (tv == null || sp.length() == 0) return;
        int baseColor = tv.getCurrentTextColor();
        int n = Math.min(StreamGlow.WINDOW, sp.length());
        for (int k = 0; k < n; k++) {
            int end = sp.length() - k;       // 倒数第 k 个字符的 end 索引
            int start = end - 1;
            if (start < 0) break;
            // 每个字符按其在流光窗口中的位置取不同色，拼出一条mini彩虹沿文本扫过
            int glowColor = resolveGlowColor(tv.getContext(), k);
            StreamGlowSpan span = new StreamGlowSpan(glow, k, baseColor, glowColor);
            sp.setSpan(span, start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    /**
     * 流光高亮色带：按字符距尾部的位置 k 在一条多彩色带上插值，
     * 形成类似 YOYO 的蓝→青→绿→黄→橙→粉渐变。深色主题用更高饱和度版本。
     */
    private static final int[] GLOW_LIGHT = {
            0xFF2563EB, // 蓝
            0xFF0891B2, // 青
            0xFF059669, // 绿
            0xFFD97706, // 橙黄
            0xFFDB2777, // 品红
            0xFF7C3AED  // 紫
    };
    private static final int[] GLOW_NIGHT = {
            0xFF60A5FA, // 亮蓝
            0xFF22D3EE, // 亮青
            0xFF34D399, // 亮绿
            0xFFFBBF24, // 亮黄
            0xFFF472B6, // 亮粉
            0xFFA78BFA  // 亮紫
    };

    private static int resolveGlowColor(android.content.Context c, int indexFromEnd) {
        boolean night = (c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int[] band = night ? GLOW_NIGHT : GLOW_LIGHT;
        // 窗口内位置映射到色带：越靠尾部(indexFromEnd小)取色带前段，形成沿文本的颜色梯度
        float pos = (indexFromEnd % (float) StreamGlow.WINDOW)
                / (float) StreamGlow.WINDOW * band.length;
        int i = (int) pos;
        int c1 = band[i % band.length];
        int c2 = band[(i + 1) % band.length];
        float frac = pos - i;
        int r = (int) (android.graphics.Color.red(c1) * (1f - frac) + android.graphics.Color.red(c2) * frac);
        int g = (int) (android.graphics.Color.green(c1) * (1f - frac) + android.graphics.Color.green(c2) * frac);
        int b = (int) (android.graphics.Color.blue(c1) * (1f - frac) + android.graphics.Color.blue(c2) * frac);
        return android.graphics.Color.rgb(r, g, b);
    }

    public static class ChatItem {
        public String role;                 // user / assistant
        public String text;                 // user 文本
        public String image;                // user 图片(data URL)
        /** 服务端消息 id（history 为 Msg.id，新发送为 POST 响应的 userMsgId）；regenerate 用它做删除锚点 */
        public long msgId;
        public final List<Models.Seg> segs = new ArrayList<>(); // assistant 段落
        public final StringBuilder reasoning = new StringBuilder(); // AI 思考内容（可折叠展示）
        public String status = "done";      // running / done / error / interrupted（进程关闭导致任务中断）
        /** API 报错信息（status=error 时展示；null 时回退到 ai_no_response 文案） */
        public String errorMsg;
        /** 流式阶段：thinking=正在思考 / tool=正在使用工具 / reply=正在回复；非流式为 null */
        public String phase;
        /**
         * 本条消息发起时是否处于深度思考模式。
         * "正在处理"加载图标据此固定：必须用消息自身的状态，而非全局 deepThinkingState——
         * 后者会随用户中途切换开关或切换对话重绘而改变，导致图标漂移成错误样式。
         */
        public boolean deepThinking;
        /** 本轮是否为生图任务：一旦进入生图，只显示图片占位/成品卡片，不输出 AI 文本 */
        public boolean imageTask;
        /** 刚完成一次回复的瞬时标志：用于头像做一次"完成庆祝"表情，绑定消费后清零 */
        public boolean celebrate;
        public double pointsCost;
        /** 本轮请求总共消耗的 tokens（AI 完整回复完成后展示，流式期间为 0） */
        public long tokenUsed;
        /** 主线程绑定缓存：裁好圆角的显示尺寸位图，避免每次重绘重新解码（大列表滚动掉帧的主因） */
        android.graphics.Bitmap thumbRounded;
        /** 流式期间最后一个文本段 TextView（renderSegs 重绘后重新赋值），供增量追加直接 setText */
        TextView lastTextTv;
        /** 流式文本流光动画状态：末尾字符逐个进入的淡入 + 高亮扫过进度（仅 running 期间有效） */
        StreamGlow glow;
    }

    private final List<ChatItem> items = new ArrayList<>();
    private VH liveHolder;                  // 正在流式输出的消息 holder
    private int animateUserPosition = -1;   // 刚发送的用户消息：首次绑定做入场动画

    static class VH extends RecyclerView.ViewHolder {
        LinearLayout root;                  // 水平行
        View avatar;
        LinearLayout segContainer;          // 段落容器
        VH(@NonNull View v) { super(v); }
    }

    private final int userBubble, aiBubble, textPrimary, textSecondary, border;
    private final float density;

    public ChatAdapter() {
        userBubble = 0; aiBubble = 0; textPrimary = 0; textSecondary = 0; border = 0;
        density = android.content.res.Resources.getSystem().getDisplayMetrics().density;
    }

    @Override public int getItemCount() { return items.size(); }

    public void clear() {
        // 停止所有仍在运行的流光动画，避免 handler tick 持有已切走的 View 造成泄漏/无效刷新。
        // 必须同时清掉 lastTextTv：它指向即将被回收复用的 TextView。快照(snapshotItems)与 items
        // 是同一批 ChatItem 引用，若不清，切走期间后台任务的延迟事件(经主线程排队)会在切回后
        // 拿这个失效引用去挂 Span/setText，触发渲染异常，被 renderSegs 兜底误显示"抱歉"。
        for (ChatItem it : items) {
            if (it.glow != null) { it.glow.stop(); it.glow = null; }
            it.lastTextTv = null;
        }
        items.clear();
        liveHolder = null;
        notifyDataSetChanged();
    }

    /** 返回当前条目快照（浅拷贝，供切走对话后恢复运行态界面：流式文本/工具段/确认卡等）。
     *  返回前先冻结所有运行项的 UI 瞬时引用，确保快照是纯数据，切回重建时不会复用失效 View。 */
    public List<ChatItem> snapshotItems() {
        for (ChatItem it : items) {
            if ("running".equals(it.status)) {
                if (it.glow != null) { it.glow.stop(); it.glow = null; }
                it.lastTextTv = null;
            }
        }
        liveHolder = null;
        return new ArrayList<>(items);
    }

    /** 批量设置历史消息（一次性刷新，避免增量插入丢项） */
    public void setHistory(List<ChatItem> newItems) {
        items.clear();
        items.addAll(newItems);
        liveHolder = null;
        notifyDataSetChanged();
    }

    /** 由历史 Msg 构建 ChatItem */
    public static ChatItem fromHistory(Models.Msg m) {
        ChatItem it = new ChatItem();
        if ("assistant".equals(m.role)) {
            it.role = "assistant";
            it.status = (m.status == null || m.status.isEmpty()) ? "done" : m.status;
            it.pointsCost = m.pointsCost;
            List<Models.Seg> segs = Models.parseSegs(m.tools);
            List<Models.Seg> others = new ArrayList<>();     // 非思考段（工具等）
            boolean hasTextSeg = false;
            if (segs != null) {
                for (Models.Seg s : segs) {
                    if ("reasoning".equals(s.type) && s.text != null) {
                        it.reasoning.append(s.text);          // 思考内容单独存
                    } else {
                        if ("text".equals(s.type)) hasTextSeg = true;   // tools 里已有正文段则不重复加
                        others.add(s);
                    }
                }
            }
            // 报错消息：库里 content 存的是原报错，恢复为 errorMsg，重开/切回仍显示红色报错
            if ("error".equals(it.status) && m.content != null && !m.content.isEmpty()) {
                it.errorMsg = m.content;
            }
            // 主文本：无论是否带思考/工具段都必须渲染（修复历史消息有 tools 段时正文被丢弃的问题）
            if (!hasTextSeg && m.content != null && !m.content.isEmpty()
                    && !"error".equals(it.status)) {
                Models.Seg s = new Models.Seg();
                s.type = "text";
                s.text = m.content;
                it.segs.add(s);
            }
            it.segs.addAll(others);
            // 生图消息恢复：含 generate_image 段的消息锁定为"只显示图片卡片"模式，
            // 与实时流式保持一致——切对话回来不会把正文/思考重新渲染出来。
            for (Models.Seg gs : it.segs) {
                if ("generate_image".equals(gs.name)) { it.imageTask = true; break; }
            }
        } else {
            it.role = "user";
            it.text = m.content == null ? "" : m.content;
            it.image = m.image;
            it.msgId = m.id;
        }
        return it;
    }

    public boolean isEmpty() { return items.isEmpty(); }

    public int indexOf(ChatItem it) { return it == null ? -1 : items.indexOf(it); }

    public ChatItem itemAt(int i) {
        return (i >= 0 && i < items.size()) ? items.get(i) : null;
    }

    private ChatItem loadingItem;

    /** 历史消息加载中：尾部加一条骨架行，避免点开会话后长时间空白 */
    public void showLoading() {
        if (loadingItem != null) return;
        loadingItem = new ChatItem();
        loadingItem.role = "assistant";
        loadingItem.status = "loading";
        items.add(loadingItem);
        notifyItemInserted(items.size() - 1);
    }

    public void hideLoading() {
        if (loadingItem == null) return;
        int i = items.indexOf(loadingItem);
        loadingItem = null;
        if (i >= 0) { items.remove(i); notifyItemRemoved(i); }
    }

    /** 骨架条：三条不同长度的圆角条，整体做呼吸式明暗 */
    private View skeletonBlock(android.content.Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        int[] w = {200, 140, 176};
        for (int i = 0; i < w.length; i++) {
            View bar = new View(c);
            bar.setBackgroundResource(R.drawable.skeleton_bar);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(w[i]), dp(12));
            lp.topMargin = i == 0 ? 0 : dp(8);
            box.addView(bar, lp);
        }
        box.setPadding(dp(2), dp(6), dp(2), dp(6));
        box.animate().cancel();
        box.setAlpha(1f);
        box.animate().alpha(0.45f).setDuration(650).setInterpolator(Motion.EASE_IN_OUT)
                .withEndAction(() -> box.animate().alpha(1f).setDuration(650)
                        .setInterpolator(Motion.EASE_IN_OUT).start())
                .start();
        return box;
    }

    public void addUser(String text) {
        addUserImage(text, null);
    }

    public void addUserImage(String text, String image) {
        addUserImage(text, image, 0L);
    }

    public void addUserImage(String text, String image, long msgId) {
        ChatItem it = new ChatItem();
        it.role = "user";
        it.text = text;
        it.image = image;
        it.msgId = msgId;
        items.add(it);
        animateUserPosition = items.size() - 1;
        notifyItemInserted(items.size() - 1);
    }

    public ChatItem addAssistant() {
        return addAssistant(false);
    }

    /** 发起一条助手消息，并固化当时的深度思考状态，供"正在处理"图标稳定使用 */
    public ChatItem addAssistant(boolean deepThinking) {
        ChatItem it = new ChatItem();
        it.role = "assistant";
        it.status = "running";
        it.deepThinking = deepThinking;
        items.add(it);
        notifyItemInserted(items.size() - 1);
        return it;
    }

    public ChatItem lastAssistant() {
        for (int i = items.size() - 1; i >= 0; i--) {
            if ("assistant".equals(items.get(i).role)) return items.get(i);
        }
        return null;
    }

    /** 从历史加载一条助手消息 */
    public void addHistoryAssistant(List<Models.Seg> segs, String status, double cost, String content) {
        ChatItem it = new ChatItem();
        it.role = "assistant";
        it.status = status == null || status.isEmpty() ? "done" : status;
        it.pointsCost = cost;
        if (segs != null && !segs.isEmpty()) {
            for (Models.Seg s : segs) {
                if ("reasoning".equals(s.type) && s.text != null) {
                    it.reasoning.append(s.text);
                } else {
                    it.segs.add(s);
                }
            }
        } else if (content != null && !content.isEmpty()) {
            Models.Seg s = new Models.Seg();
            s.type = "text";
            s.text = content;
            it.segs.add(s);
        }
        items.add(it);
        notifyItemInserted(items.size() - 1);
    }

    /** 追加流式文本：更新模型并直接更新在屏 holder（忽略空白/换行，避免打断工具分组） */
    public void appendText(String text) {
        if (text == null || text.trim().isEmpty()) return;
        ChatItem it = lastAssistant();
        if (it == null) return;
        // 生图任务只显示图片卡片，不输出任何 AI 文本（文本渲染是"暂时无法响应"的触发路径）
        if (it.imageTask) return;
        if (!"reply".equals(it.phase)) {
            it.phase = "reply";
            applyStatusIcon(liveHolder, it);
        }
        appendSeg(it, textSeg(it, text));
        // 流光渐变：仅对运行中的消息、且在屏 holder 上的末尾文本段做逐字淡入
        if ("running".equals(it.status) && it.lastTextTv != null) {
            if (it.glow == null) it.glow = new StreamGlow();
            it.glow.attach(it.lastTextTv);
            it.glow.addChars(countCodePoints(text));
            // 立即挂一次 Span，避免等下一帧 tick 才出现高亮导致首帧闪烁
            CharSequence cs = it.lastTextTv.getText();
            if (cs instanceof android.text.Spannable) {
                applyGlow((android.text.Spannable) cs, it.glow, android.os.SystemClock.uptimeMillis());
            }
            it.glow.start();
        }
    }

    /** 统计本 delta 的字符数（含 emoji 代理对按 1 个计），用于注册流光字符窗口 */
    private static int countCodePoints(String s) {
        if (s == null) return 0;
        int n = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = Character.codePointAt(s, i);
            i += Character.charCount(cp);
            n++;
        }
        return n;
    }

    /** 追加流式思考内容：累积到模型的 reasoning，并实时更新在屏折叠块 */
    public void appendReasoning(String text) {
        if (text == null || text.isEmpty()) return;
        ChatItem it = lastAssistant();
        if (it == null) return;
        it.reasoning.append(text);
        if (!"thinking".equals(it.phase)) {
            it.phase = "thinking";
            applyStatusIcon(liveHolder, it);
        }
        if (liveHolder != null && liveHolder.segContainer != null) {
            updateReasoningView(liveHolder, it);
        }
    }

    private Models.Seg textSeg(ChatItem it, String text) {
        // 合并到最后一个 text 段，否则新增
        if (!it.segs.isEmpty() && "text".equals(it.segs.get(it.segs.size() - 1).type)) {
            it.segs.get(it.segs.size() - 1).text += text;
            return null;
        }
        Models.Seg s = new Models.Seg();
        s.type = "text";
        s.text = text;
        it.segs.add(s);
        return s;
    }

    private void appendSeg(ChatItem it, Models.Seg seg) {
        if (seg == null) {
            // 已合并到末尾文本段：直接更新 renderSegs 记录的末尾文本 TextView。
            // 不能依赖“segContainer 最后一个子 View 是 TextView”——工具分组/思考块/
            // running 加载动画会排在文本之后，导致流式追加静默失败、消息停在半截。
            if (it.lastTextTv != null) {
                Models.Seg last = it.segs.get(it.segs.size() - 1);
                // 关键：必须显式 BufferType.SPANNABLE。默认 NORMAL 会把 SpannableStringBuilder
                // 复制成不可变的 SpannedString，导致 getText() instanceof Spannable 恒为 false，
                // 流光 Span 永远挂不上（这正是之前"特效完全没有"的根因）。
                applyMdText(it.lastTextTv, it.lastTextTv.getContext(), last.text == null ? "" : last.text, true);
            } else if (liveHolder != null && liveHolder.segContainer != null) {
                // 防御：lastTextTv 尚未记录（如占位消息首次文本落地 / holder 被复用），
                // 回退为按数据段重绘，确保流式增量绝不静默丢失、消息不会停在半截。
                renderSegs(liveHolder.itemView.getContext(), liveHolder.segContainer, it);
            }
            return;
        }
        if (liveHolder != null && liveHolder.segContainer != null) {
            // 新建末尾文本段：必须同步记录新建的 TextView 到 it.lastTextTv。
            // 否则后续 delta 合并进该段后（seg==null 分支）找不到可更新的 TextView，
            // 增量刷新静默失效，屏幕停在首字，直到 done 触发 notifyItemChanged 全量重绘才完整显示。
            View textSegView = buildSegView(liveHolder.itemView.getContext(), seg, true);
            liveHolder.segContainer.addView(textSegView);
            if (textSegView instanceof TextView && "text".equals(seg.type)) {
                it.lastTextTv = (TextView) textSegView;
            }
        }
    }

    /** 追加工具段：基于数据段重新渲染，连续工具（中间无实质文本）自动合并为一组 */
    public void appendTool(Models.Seg tool) {
        ChatItem it = lastAssistant();
        if (it == null) return;
        if ("generate_image".equals(tool.name)) {
            // 服务端先推 image_progress 占位、后推 tool 结果：占位已存在时只更新其内容
            boolean updated = false;
            for (Models.Seg s : it.segs) {
                if ("generate_image".equals(s.name) && (s.path == null || s.path.isEmpty())) {
                    s.path = tool.path;
                    s.success = tool.success;
                    s.summary = tool.summary;
                    if (tool.ratio != null && !tool.ratio.isEmpty()) s.ratio = tool.ratio;
                    updated = true;
                    break;
                }
            }
            if (!updated) it.segs.add(tool);
        } else {
            it.segs.add(tool);
        }
        if (!"tool".equals(it.phase)) {
            it.phase = "tool";
            applyStatusIcon(liveHolder, it);
        }
        if (liveHolder != null && liveHolder.segContainer != null) {
            renderSegs(liveHolder.itemView.getContext(), liveHolder.segContainer, it);
        }
    }

    // ================= 实时终端日志卡（运行态，不入库） =================
    // 提问卡 / 高危确认卡已统一改由底部输入栏宿主呈现（见 MainActivity.showInteractionCard），
    // 消息气泡内不再渲染，故移除旧的 seg 插入/移除方法。

    /** 实时终端日志：chunk 累积进日志小卡并即时刷新在屏视图 */
    public void appendCommandLog(String cmdId, String chunk) {
        ChatItem it = lastAssistant();
        if (it == null || cmdId == null || chunk == null || chunk.isEmpty()) return;
        Models.Seg s = null;
        for (Models.Seg x : it.segs) {
            if ("cmd_log".equals(x.type) && cmdId.equals(x.name)) { s = x; break; }
        }
        if (s == null) {
            s = new Models.Seg();
            s.type = "cmd_log";
            s.name = cmdId;
            s.text = "";
            it.segs.add(s);
            if (liveHolder != null && liveHolder.segContainer != null) {
                renderSegs(liveHolder.itemView.getContext(), liveHolder.segContainer, it);
            }
        }
        if (s.text.length() < 6000) s.text += chunk;   // 防内存膨胀：日志上限 6k 字符
        if (liveHolder != null && liveHolder.segContainer != null) {
            updateLiveLogView(liveHolder, cmdId, s.text);
        }
    }

    /** 终端命令结束（成功/失败）：自动关闭对应日志小卡 */
    public void closeCommandLog(String cmdId, boolean ok) {
        ChatItem it = lastAssistant();
        if (it == null) return;
        boolean changed = false;
        for (int i = it.segs.size() - 1; i >= 0; i--) {
            Models.Seg x = it.segs.get(i);
            if ("cmd_log".equals(x.type) && cmdId.equals(x.name)) { it.segs.remove(i); changed = true; }
        }
        if (changed && liveHolder != null && liveHolder.segContainer != null) {
            renderSegs(liveHolder.itemView.getContext(), liveHolder.segContainer, it);
        }
    }

    /** 在屏刷新日志文本：定位日志卡内的 TextView（按 seg tag 匹配），追加并滚到底 */
    private void updateLiveLogView(VH holder, String cmdId, String text) {
        try {
            if (holder == null || holder.segContainer == null) return;
            LinearLayout container = holder.segContainer;
            for (int i = 0; i < container.getChildCount(); i++) {
                View v = container.getChildAt(i);
                if (!(v instanceof ViewGroup)) continue;
                ViewGroup vg = (ViewGroup) v;
                if (vg.getTag(TAG_LOG_SEG) == null) continue;
                {
                    Models.Seg tag = (Models.Seg) vg.getTag(TAG_LOG_SEG);
                    if (!cmdId.equals(tag.name)) continue;
                    Object found = vg.getTag(TAG_LOG_TV);
                    TextView tv = (found instanceof TextView) ? (TextView) found : null;
                    if (tv == null) continue;
                    tv.setText(text);
                    // 自动滚到底（最新日志）
                    final Object svTag = vg.getTag(TAG_LOG_SCROLLER);
                    if (svTag instanceof ScrollView) {
                        ((ScrollView) svTag).post(() -> {
                            try { ((ScrollView) svTag).fullScroll(View.FOCUS_DOWN); } catch (Throwable ignored) { }
                        });
                    }
                    break;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * 图片下载进度事件：定位/创建 generate_image 占位段并更新进度文本。
     * 下载未完成（path 为空）时只改文本不重建视图，避免频繁重绘闪动。
     */
    public void updateImageProgress(String name, int percent, String ratio) {
        ChatItem it = lastAssistant();
        if (it == null) return;
        // 一旦进入生图，本条消息锁定为"只显示图片卡片"模式：清掉已到达的 AI 文本/思考，后续也不再接收。
        // 【修复·工具段丢失】绝不能整段 it.segs.clear()：同一轮里 AI 可能先调用普通工具
        //（搜索/文件/命令/网络等），这些 tool 段必须继续显示在「N 个操作」里。整段清空会把
        // 真实执行过且已生效的工具从 UI 抹掉，表现为"工具调用了、生效了，却不显示操作"。
        // 这里只清 text 段，保留所有 tool 段（含普通工具与 generate_image）。
        if (!it.imageTask) {
            it.imageTask = true;
            it.reasoning.setLength(0);
            for (int i = it.segs.size() - 1; i >= 0; i--) {
                Models.Seg old = it.segs.get(i);
                if (old != null && "text".equals(old.type)) it.segs.remove(i);
            }
            it.lastTextTv = null;
            if (it.glow != null) { it.glow.stop(); it.glow = null; }
        }
        Models.Seg target = null;
        for (Models.Seg s : it.segs) {
            if ("generate_image".equals(s.name) && (s.path == null || s.path.isEmpty())) {
                target = s;
                break;
            }
        }
        if (target == null) {
            target = new Models.Seg();
            target.type = "tool";
            target.name = "generate_image";
            target.success = true;
            target.summary = "";
            target.path = "";
            target.progress = percent;
            target.ratio = ratio;
            it.segs.add(target);
            it.phase = "tool";
            // 占位必须被渲染出来（否则用户全程看不到动画，工具结果一到就直接显示图片）。
            // 生图事件到达时 assistant 消息可能尚未绑定 holder（liveHolder==null），
            // 此时必须走 notifyItemChanged 让 onBindViewHolder 真正创建带动画的占位卡片。
            if (liveHolder != null && liveHolder.segContainer != null) {
                renderSegs(liveHolder.itemView.getContext(), liveHolder.segContainer, it);
            } else {
                int idx = items.indexOf(it);
                if (idx >= 0) notifyItemChanged(idx);
            }
            return;
        }
        // 进度更新只改数据 + 局部刷新进度条宽度，绝不重建占位卡片：
        // 重建会 removeAllViews 掉正在跑的流光/扫光，正是"动画一点都没有"的根因之一。
        target.progress = percent;
        if (ratio != null && !ratio.isEmpty()) target.ratio = ratio;
        if (liveHolder != null && liveHolder.segContainer != null) {
            // 自绘占位卡片：直接把真实进度推进去，onDraw 下一帧即反映，绝不重建卡片打断动画
            View card = liveHolder.segContainer.findViewWithTag(TAG_IMG_SEG);
            if (card instanceof GeneratingImageView) {
                ((GeneratingImageView) card).setProgress(percent);
            }
        }
    }

    /** 取最后一条 AI 消息的可见文本（供语音播报/复制使用） */
    public String lastAssistantText() {
        ChatItem it = lastAssistant();
        return it == null ? "" : assistantText(it);
    }

    /** 拼接助手消息的可见文本（工具段忽略），供复制/分享使用 */
    private static String assistantText(ChatItem it) {
        StringBuilder sb = new StringBuilder();
        for (Models.Seg s : it.segs) {
            if ("text".equals(s.type) && s.text != null && !s.text.trim().isEmpty()) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(s.text);
            }
        }
        return sb.toString();
    }

    /** AI 消息下方的操作按钮行：复制 / 分享（小图标，左对齐于气泡） */
    private void buildActionRow(android.content.Context c, LinearLayout after, ChatItem it) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.START);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(6);
        rlp.leftMargin = 0;
        after.addView(row, rlp);

        String text = assistantText(it);
        row.addView(actionButton(c, "b9", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (text.isEmpty()) {
                    ToastUtil.show(c, "chat_nothing_to_copy");
                    return;
                }
                ClipboardManager cm = (ClipboardManager) c.getSystemService(c.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("ai_text", text));
                ToastUtil.show(c, "chat_copied");
            }
        }));
        row.addView(actionButton(c, "sx", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (text.isEmpty()) {
                    ToastUtil.show(c, "chat_nothing_to_share");
                    return;
                }
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("text/plain");
                share.putExtra(Intent.EXTRA_TEXT, text);
                c.startActivity(Intent.createChooser(share, T.get(c, "chat_share_title")));
            }
        }));

        // 框选：弹出展示本条 AI 完整消息的弹窗，支持长按复制 / 全选 / 框选
        row.addView(actionButton(c, "select", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (text.isEmpty()) {
                    ToastUtil.show(c, "chat_nothing_to_copy");
                    return;
                }
                showSelectDialog(c, text);
            }
        }));

        // 重新生成：让 AI 基于同一条用户消息重新作答
        row.addView(actionButton(c, "regenerate", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (regenerateListener != null) regenerateListener.regenerate(it);
            }
        }));
    }

    /** "框选"弹窗：展示 AI 消息完整内容，Text 可选中（长按出现全选 / 复制 / 框选） */
    private void showSelectDialog(android.content.Context c, String text) {
        android.app.Dialog d = new android.app.Dialog(c);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        d.getWindow().setWindowAnimations(R.style.ProductsDialogAnim);
        boolean dark = isDarkMode(c);
        int bg = dark ? 0xFF262B33 : 0xFFFFFFFF;
        int titleColor = dark ? 0xFFFFFFFF : 0xFF1A1A1A;
        int textColor = dark ? 0xFFE8EAED : 0xFF333333;
        int labelColor = dark ? 0xFF9AA0A6 : 0xFF8A8A90;

        // 弹窗去背景模糊：内容保持纯色圆角背景，背后统一加半透明黑色遮罩
        d.setOnShowListener(sd -> {
            android.view.Window w = d.getWindow();
            if (w != null) {
                w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                w.setDimAmount(0.6f);
            }
        });

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(16), dp(20), dp(10));
        android.graphics.drawable.GradientDrawable bgd = new android.graphics.drawable.GradientDrawable();
        bgd.setColor(bg);
        bgd.setCornerRadius(dp(16));
        bgd.setStroke(dp(1), dark ? 0xFF3C4048 : 0xFFE6E6EB);
        root.setBackground(bgd);

        TextView title = new TextView(c);
        title.setText(T.get(c, "ai_answer"));
        title.setTextColor(titleColor);
        title.setTextSize(16);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(0, 0, 0, dp(8));
        root.addView(title);

        android.widget.ScrollView scroll = new android.widget.ScrollView(c);
        scroll.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
        android.widget.TextView tv = new android.widget.TextView(c);
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTextSize(15);
        tv.setLineSpacing(dp(2), 1f);
        // 关键：开启文本选择，长按出现全选/复制/框选手柄
        tv.setTextIsSelectable(true);
        int pad = dp(2);
        tv.setPadding(pad, pad, pad, pad);
        scroll.addView(tv);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView close = new TextView(c);
        close.setText(T.get(c, "chat_close"));
        close.setTextColor(titleColor);
        close.setTextSize(14);
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, dp(12), 0, dp(4));
        close.setOnClickListener(v -> d.dismiss());
        root.addView(close);

        d.setContentView(root);
        // 弹窗宽度：平板保持原 52% 屏宽；手机窄屏放宽到屏宽减边距，避免内容挤压
        int w = com.shuochen.util.Motion.isTablet(c)
                ? (int) (c.getResources().getDisplayMetrics().widthPixels * 0.52f)
                : c.getResources().getDisplayMetrics().widthPixels - dp(24);
        int h = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.52f);
        d.getWindow().setLayout(w, Math.max(dp(170), h));
        d.show();
    }

    /** 从 index 开始删除到列表尾部（重新生成前清除旧消息），返回删除条数 */
    public int removeFrom(int index) {
        if (index < 0) return 0;
        int old = items.size();
        if (index >= old) return 0;
        for (int i = old - 1; i >= index; i--) items.remove(i);
        if (liveHolder != null) liveHolder = null;
        notifyDataSetChanged();
        return old - index;
    }

    /** 单个图标小按钮：40dp 点击区 + 20dp 图标；图标从内置 assets/img/<name>.png 读取 */
    private View actionButton(android.content.Context c, String iconName, View.OnClickListener l) {
        FrameLayout btn = new FrameLayout(c);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(36), dp(36));
        blp.rightMargin = dp(2);
        btn.setLayoutParams(blp);
        ImageView iv = new ImageView(c);
        // 使用内置白底透明图标（浅色主题染深、深色主题染白），不再走远程拉取
        int iconRes = actionIconRes(iconName);
        if (iconRes != 0) {
            iv.setImageResource(iconRes);
            iv.setColorFilter(ContextCompat.getColor(c, R.color.nav_icon_tint),
                    android.graphics.PorterDuff.Mode.SRC_IN);
        } else {
            RemoteAssets.get().into(iv, iconName);   // 兜底：未知名称仍走远程
            if (isDarkMode(c)) {
                iv.setColorFilter(android.graphics.Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN);
            }
        }
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(13), dp(13), Gravity.CENTER);
        btn.addView(iv, ilp);
        btn.setOnClickListener(l);
        btn.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                v.setAlpha(0.55f);
            } else if (ev.getActionMasked() == android.view.MotionEvent.ACTION_UP
                    || ev.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) {
                v.setAlpha(1f);
            }
            return false;
        });
        return btn;
    }

    /** AI 气泡操作按钮图标：b9=复制 sx=分享 select=框选 regenerate=重新生成 */
    private static int actionIconRes(String name) {
        if ("b9".equals(name)) return R.drawable.ic_act_copy;
        if ("sx".equals(name)) return R.drawable.ic_act_share;
        if ("select".equals(name)) return R.drawable.ic_act_select;
        if ("regenerate".equals(name)) return R.drawable.ic_act_regen;
        return 0;
    }

    /**
     * 头像状态刷新：已移除头像右下角的流式状态图标，仅保留按任务状态同步 AI 头像表情。
     * 三处流式阶段切换（thinking / tool / reply）仍调用本方法，用于即时刷新表情。
     */
    private void applyStatusIcon(VH vh, ChatItem it) {
        applyAvatarExpression(vh, it);
    }

    /** 把消息状态映射为 AI 头像表情；celebrate 为一次性消费，保证只在刚完成时弹跳 */
    private void applyAvatarExpression(VH vh, ChatItem it) {
        if (vh == null || !(vh.avatar instanceof BlinkAvatar)) return;
        BlinkAvatar ba = (BlinkAvatar) vh.avatar;
        BlinkAvatar.Expression e;
        boolean consumeCelebrate = false;
        if (it == null) {
            e = BlinkAvatar.Expression.IDLE;
        } else if ("error".equals(it.status)) {
            e = BlinkAvatar.Expression.ERROR;
        } else if ("interrupted".equals(it.status)) {
            e = BlinkAvatar.Expression.INTERRUPTED;
        } else if ("running".equals(it.status)) {
            if (it.imageTask) e = BlinkAvatar.Expression.IMAGE;
            else if ("thinking".equals(it.phase)) e = BlinkAvatar.Expression.THINK;
            else if ("tool".equals(it.phase)) e = BlinkAvatar.Expression.TOOL;
            else e = BlinkAvatar.Expression.STREAM;
        } else if (it.celebrate) {
            e = BlinkAvatar.Expression.DONE;
            consumeCelebrate = true;
        } else {
            e = BlinkAvatar.Expression.IDLE;
        }
        ba.setExpression(e);
        if (consumeCelebrate) it.celebrate = false;
    }

    /** 依据数据段渲染助手消息内容：思考块 + 文本 + 工具分组；空白文本忽略且不打断分组 */
    private void renderSegs(android.content.Context c, LinearLayout container, ChatItem it) {
        try {
        container.removeAllViews();
        // 生成被中断：进程曾被关闭，后台任务已随进程消亡，永远不会再产出 done/error。
        // 绝不能恢复成"生成中"占位动画（流光文字+扫光+闪烁状态），否则永久卡在生成中。
        // 若图片其实已落盘（带 path 的 generate_image 段）则照常展示成品，再附一句中断说明。
        if ("interrupted".equals(it.status)) {
            Models.Seg readyImg = null;
            for (Models.Seg s : it.segs) {
                if ("generate_image".equals(s.name) && s.path != null && !s.path.isEmpty()) {
                    readyImg = s; break;
                }
            }
            if (readyImg != null) container.addView(buildImageCard(c, readyImg));
            container.addView(statusTag(c, T.get(c, "chat_generation_interrupted")));
            return;
        }
        // 生图任务：不渲染任何 AI 文本/思考，整条消息只呈现图片占位或成品卡片
        if (!it.imageTask && it.reasoning.length() > 0) {
            container.addView(buildReasoningBlock(c, it));
        }
        if (it.segs.isEmpty() && "running".equals(it.status)) {
            container.addView(processingView(c, it.deepThinking));
            return;
        }
        List<Models.Seg> toolRun = new ArrayList<>();
        for (Models.Seg s : it.segs) {
            // 提问卡 / 高危确认卡只在底部输入栏宿主呈现，不在消息气泡里渲染旧卡片
            if ("cmd_confirm".equals(s.type) || "ask_card".equals(s.type)) continue;
            if ("generate_image".equals(s.name)) {
                // 报错且未产出图片：绝不渲染"预计约N秒"占位，改为显示红色报错（见下方 error 分支）
                if ("error".equals(it.status) && (s.path == null || s.path.isEmpty())) {
                    continue;
                }
                // 生成图片：独立卡片直接展示，不进工具折叠组
                if (!toolRun.isEmpty()) {
                    container.addView(buildToolGroup(c, toolRun));
                    toolRun.clear();
                }
                container.addView(buildImageCard(c, s));
            } else if ("tool".equals(s.type)) {
                toolRun.add(s);
            } else if (!it.imageTask && s.text != null && !s.text.trim().isEmpty()) {
                // 实质文本：先落地当前工具组，再渲染文本（生图任务跳过）
                if (!toolRun.isEmpty()) {
                    container.addView(buildToolGroup(c, toolRun));
                    toolRun.clear();
                }
                View segView = buildSegView(c, s, "running".equals(it.status));
                container.addView(segView);
                if (segView instanceof TextView) it.lastTextTv = (TextView) segView;
            }
            // 空白文本：忽略，不渲染也不打断工具分组
        }
        if (!toolRun.isEmpty()) container.addView(buildToolGroup(c, toolRun));

        // 本轮产物小卡片：仅 AI 完成回复（done/中止）后展示，运行中工具调用阶段不提前出现
        if (!"running".equals(it.status)) {
            Products products = collectProducts(it);
            if (!products.isEmpty()) {
                container.addView(buildProductCard(c, products));
            }
        }

        if ("running".equals(it.status)) {
            container.addView(processingView(c, it.deepThinking));
        } else if ("error".equals(it.status)) {
            // 任务失败（含生图 API 报错）：清除"预计约N秒"占位，显示原来的红色报错信息。
            // 有 errorMsg 直接显示原报错；生图未产出图片的占位已在上面的渲染循环里跳过。
            if (it.errorMsg != null && !it.errorMsg.isEmpty()) {
                container.addView(errorTag(c, it.errorMsg));
            } else {
                container.addView(statusTag(c, T.get(c, "ai_no_response")));
            }
        } else if (it.pointsCost > 0) {
            TextView cost = new TextView(c);
            cost.setText(T.fmt(c, "chat_cost", it.pointsCost));
            cost.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
            cost.setTextSize(11);
            cost.setPadding(dp(4), dp(6), dp(4), 0);
            container.addView(cost);
        }
        if (it.tokenUsed > 0) {
            TextView tv = new TextView(c);
            tv.setText(T.fmt(c, "chat_tokens", it.tokenUsed));
            tv.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
            tv.setTextSize(11);
            tv.setPadding(dp(4), dp(6), dp(4), 0);
            container.addView(tv);
        }
        } catch (Throwable ignored) {
            // 段渲染防御：任何异常都不让会话崩溃，仅跳过本段渲染
            try {
                container.removeAllViews();
                // 中断态兜底：显示"生成被中断"，绝不回退到"生成中"占位（任务已消亡）。
                if ("interrupted".equals(it.status)) {
                    container.addView(statusTag(c, T.get(c, "chat_generation_interrupted")));
                    return;
                }
                // error 终态（含生图失败）：即使兜底也要显示红色报错，不能回退到占位卡片。
                if ("error".equals(it.status)) {
                    if (it.errorMsg != null && !it.errorMsg.isEmpty()) {
                        container.addView(errorTag(c, it.errorMsg));
                    } else {
                        container.addView(statusTag(c, T.get(c, "ai_no_response")));
                    }
                    return;
                }
                // 生图任务渲染异常时绝不显示"抱歉"——那会把正在生成的占位卡片误替换成错误态。
                // 重建一个静态占位卡片即可（无动画，保险路径）。
                if (it.imageTask) {
                    container.addView(buildFallbackImageCard(c, it));
                    return;
                }
                TextView fallback = new TextView(c);
                fallback.setText(T.get(c, "ai_no_response"));
                fallback.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
                fallback.setTextSize(13);
                fallback.setPadding(dp(4), dp(6), dp(4), 0);
                container.addView(fallback);
            } catch (Throwable ignored2) {
            }
        }
    }

    /** 兜底占位卡片：与主占位完全同源（自绘带动画），渲染主路径异常时也保证动画可见 */
    private View buildFallbackImageCard(android.content.Context c, ChatItem it) {
        int maxSide = Layouts.bubbleMax(c, 0.6f);
        Models.Seg last = it.segs.isEmpty() ? null : it.segs.get(it.segs.size() - 1);
        int[] wh = imageBoxSize(c, maxSide, last == null ? null : last.ratio);
        GeneratingImageView v = new GeneratingImageView(c, isDarkMode(c),
                imageEtaText(c, last == null ? null : last.ratio));
        v.setLayoutParams(new LinearLayout.LayoutParams(wh[0], wh[1]));
        if (last != null) v.setProgress(last.progress);
        return v;
    }

    public void finishAssistant(String status, double cost) {
        finishAssistant(status, cost, null, 0);
    }

    public void finishAssistant(String status, double cost, String errMsg) {
        finishAssistant(status, cost, errMsg, 0);
    }

    public void finishAssistant(String status, double cost, String errMsg, long token) {
        ChatItem it = lastAssistant();
        if (it == null) return;
        if (errMsg != null && !errMsg.trim().isEmpty()) it.errorMsg = errMsg.trim();
        // error 是终态：后端 err 事件后常紧跟 done 事件，不能让 done 把报错状态覆盖掉
        if ("done".equals(status) && "error".equals(it.status)) return;
        it.status = status;
        it.phase = null;   // 流式结束：头像状态图标随重绑隐藏
        // 成功完成：给头像打一次"庆祝"标志，本次重绑消费后清零（历史消息不再弹跳）
        if ("done".equals(status)) it.celebrate = true;
        it.pointsCost = cost;
        it.tokenUsed = token;
        liveHolder = null;
        // 优雅收尾：不再立刻 stop + 全量重绘（那会把还没淡入完的最后一笔瞬间打成正文色 =
        // 用户说的"提前消失"）。改为让动画沿原有 born 时间线自然淡入到正文色，
        // tick 检测到最后一笔 p>=1 后清 Span 并执行这里的回调，再统一重绘更新状态图标/成本。
        StreamGlow g = it.glow;
        if (g != null) {
            g.markFinishing(() -> {
                // 淡入已完成：此时才 stop（清 chars/target）并重绘，文字已是正文色，重绘无跳变
                g.stop();
                if (it.glow == g) it.glow = null;
                int i = items.indexOf(it);
                if (i >= 0) notifyItemChanged(i);
            });
        } else {
            int idx = items.indexOf(it);
            if (idx >= 0) notifyItemChanged(idx);
        }
    }

    @Override public void onViewAttachedToWindow(@NonNull VH holder) {
        super.onViewAttachedToWindow(holder);
        // 若该 holder 是最后一条 assistant 且 running，则标记为 live
        int pos = holder.getBindingAdapterPosition();
        if (pos == items.size() - 1) {
            ChatItem it = items.get(pos);
            if ("assistant".equals(it.role) && "running".equals(it.status)) {
                liveHolder = holder;
            }
        }
    }

    @Override public void onViewDetachedFromWindow(@NonNull VH holder) {
        super.onViewDetachedFromWindow(holder);
        if (liveHolder == holder) {
            liveHolder = null;
            // 该 View 可能正被回收复用：停掉流光逐帧刷新，避免 Span 挂到复用后的其它消息上
            ChatItem it = lastAssistant();
            if (it != null && it.glow != null) {
                it.glow.target = null;
                it.glow.stop();
            }
        }
    }

    @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LinearLayout root = new LinearLayout(parent.getContext());
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(dp(2), dp(6), dp(2), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        root.setLayoutParams(lp);
        VH vh = new VH(root);
        vh.root = root;
        return vh;
    }

    @Override public void onBindViewHolder(@NonNull VH holder, int position) {
        ChatItem it = items.get(position);
        holder.root.removeAllViews();
        holder.avatar = null;
        holder.segContainer = null;

        // 保证消息行占满宽度，并依据发送方对齐（用户靠右，朔辰靠左）
        ViewGroup.LayoutParams rlp = holder.root.getLayoutParams();
        if (rlp == null || rlp.width != ViewGroup.LayoutParams.MATCH_PARENT) {
            holder.root.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        holder.root.setGravity("user".equals(it.role) ? Gravity.END : Gravity.START);

        if ("user".equals(it.role)) {
            android.content.Context ctx = holder.itemView.getContext();
            LinearLayout userCol = new LinearLayout(ctx);
            userCol.setOrientation(LinearLayout.VERTICAL);
            userCol.setGravity(Gravity.END);
            LinearLayout.LayoutParams uclp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            uclp.gravity = Gravity.END;

            // 图片缩略图
            if (it.image != null && !it.image.isEmpty()) {
                android.graphics.Bitmap bmp = thumbFor(ctx, it);
                if (bmp != null) {
                    ImageView iv = new ImageView(ctx);
                    iv.setImageBitmap(bmp);   // 已是按显示尺寸降采样并裁好圆角的缓存
                    iv.setAdjustViewBounds(true);
                    iv.setMaxWidth(Math.min(Layouts.bubbleMax(ctx, 0.55f), dp(220)));   // 网页版 .bubble-img 上限 220
                    iv.setMaxHeight(dp(240));
                    iv.setPadding(dp(2), dp(2), dp(2), dp(4));
                    userCol.addView(iv);
                }
            }

            TextView bubble = new TextView(ctx);
            bubble.setText(it.text == null || it.text.isEmpty() ? T.get(ctx, "chat_image_only") : it.text);
            bubble.setTextColor(ContextCompat.getColor(ctx, R.color.on_primary));
            bubble.setTextSize(15);
            bubble.setLineSpacing(2, 1.0f);
            bubble.setPadding(dp(14), dp(10), dp(14), dp(10));
            bubble.setBackgroundResource(R.drawable.bubble_user);
            bubble.setMaxWidth(Layouts.bubbleMax(ctx, 0.72f));   // 平板再受 640dp 上限（≈网页 min(70%,640px)）
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            userCol.addView(bubble, blp);
            holder.root.addView(userCol, uclp);

            // 刚发送的用户消息做入场动画（上滑 + 淡入）
            if (position == animateUserPosition) {
            animateUserPosition = -1;
            Motion.enterRise(userCol, dp(14));   // 与其它入口同一曲线/时长
            }
        } else {
            if ("loading".equals(it.status)) {   // 历史加载骨架：只显示骨架条，不带头像
                LinearLayout sk = new LinearLayout(holder.itemView.getContext());
                sk.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams slp0 = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                slp0.leftMargin = dp(46);        // 与 AI 气泡左边缘对齐（36 头像 + 10 间距）
                sk.addView(skeletonBlock(holder.itemView.getContext()));
                holder.root.addView(sk, slp0);
                holder.segContainer = sk;
                return;
            }
            // 左侧头像 + 段落；已移除头像右下角的流式状态图标
            FrameLayout avatarWrap = new FrameLayout(holder.itemView.getContext());
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(36), dp(36));
            alp.gravity = Gravity.TOP;
            alp.setMargins(0, dp(4), dp(10), 0);
            holder.root.addView(avatarWrap, alp);

            BlinkAvatar avatar = new BlinkAvatar(holder.itemView.getContext());
            avatarWrap.addView(avatar, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            holder.avatar = avatar;
            // 头像表情由消息状态统一驱动（新建 holder 先落一个初始表情，随后 bind 时再精确设置）
            applyStatusIcon(holder, it);

            LinearLayout aiCol = new LinearLayout(holder.itemView.getContext());
            aiCol.setOrientation(LinearLayout.VERTICAL);
            // 宽度用 MATCH_PARENT：按钮行（约 88dp）不再参与约束 AI 内容区测量，
            // 避免 wrap 容器被按钮行压窄导致文本/工具组强制换行、气泡宽度异常。
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            holder.root.addView(aiCol, slp);

            LinearLayout segContainer = new LinearLayout(holder.itemView.getContext());
            segContainer.setOrientation(LinearLayout.VERTICAL);
            aiCol.addView(segContainer);
            holder.segContainer = segContainer;

            renderSegs(holder.itemView.getContext(), segContainer, it);
            // 按钮只在回复结束（done/中止）后显示：流式期间 running 不渲染，
            // finishAssistant 置 done 后 notifyItemChanged 重绑定时才出现。
            if (!"running".equals(it.status)) {
                buildActionRow(holder.itemView.getContext(), aiCol, it);
            }
        }
    }

    private View processingView(android.content.Context c, boolean deepThinking) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(4), dp(8), dp(8), dp(8));
        // "正在处理"加载图标：按本条消息发起时的深度思考状态选图标——激活用星形，未激活用闪电。
        // 不读全局 deepThinkingState：用户中途切换开关或切对话重绘时，全局值已变，会导致图标漂移。
        ImageView icon = new ImageView(c);
        final ProcessingGlossDrawable gd = new ProcessingGlossDrawable(c,
                deepThinking ? R.drawable.ic_star : R.drawable.ic_bolt,
                isDarkMode(c));
        icon.setImageDrawable(gd);
        row.addView(icon, new LinearLayout.LayoutParams(dp(18), dp(18)));
        // 随视图挂载/回收启停扫光动画，避免泄漏
        icon.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { gd.start(); }
            @Override public void onViewDetachedFromWindow(View v) {
                gd.stop();
                v.removeOnAttachStateChangeListener(this);
            }
        });
        TextView tv = new TextView(c);
        tv.setText(T.get(c, "ai_processing"));
        tv.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
        tv.setTextSize(13);
        tv.setPadding(dp(8), 0, 0, 0);
        row.addView(tv);
        return row;
    }

    private View statusTag(android.content.Context c, String s) {
        TextView tv = new TextView(c);
        tv.setText(s);
        tv.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
        tv.setTextSize(13);
        tv.setPadding(dp(4), dp(6), dp(4), 0);
        return tv;
    }

    /** API 报错标签：红色小字显示接口返回的错误信息，超长截断 */
    private View errorTag(android.content.Context c, String msg) {
        TextView tv = new TextView(c);
        String s = msg == null ? "" : msg.trim();
        if (s.length() > 800) s = s.substring(0, 800) + "…";
        tv.setText(s);
        tv.setTextColor(ContextCompat.getColor(c, R.color.err));
        tv.setTextSize(13);
        tv.setLineSpacing(2, 1.0f);
        tv.setPadding(dp(4), dp(6), dp(4), 0);
        return tv;
    }

    /** 思考内容折叠块：默认折叠，点击头部展开/收起 */
    private View buildReasoningBlock(android.content.Context c, ChatItem it) {
        LinearLayout block = new LinearLayout(c);
        block.setOrientation(LinearLayout.VERTICAL);
        ReasoningTag tag = new ReasoningTag();
        block.setTag(tag);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(2);
        blp.bottomMargin = dp(2);
        block.setLayoutParams(blp);

        // 头部：标题 + 箭头（点击展开/折叠）
        LinearLayout header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(2), dp(5), dp(2), dp(5));

        TextView title = new TextView(c);
        title.setText(T.get(c, "chat_thinking"));
        title.setTextColor(ContextCompat.getColor(c, R.color.text_primary));
        title.setTextSize(13);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(dp(5), 0, 0, 0);
        header.addView(title);

        TextView arrow = new TextView(c);
        arrow.setText("›");
        arrow.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
        arrow.setTextSize(16);
        arrow.setPadding(dp(6), 0, 0, 0);
        header.addView(arrow);
        tag.arrow = arrow;

        block.addView(header);

        // 思考正文：默认折叠
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(View.GONE);
        TextView content = new TextView(c);
        content.setText(it.reasoning.toString());
        content.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
        content.setTextSize(13);
        content.setLineSpacing(2, 1.1f);
        content.setPadding(dp(4), dp(2), dp(4), dp(6));
        body.addView(content);
        block.addView(body);
        tag.body = body;
        tag.content = content;

        header.setOnClickListener(v -> toggleCollapse(body, arrow));
        return block;
    }

    /** 正在跑高度动画的视图，避免连点互相打架（WeakHashMap：View 回收后自动移除，避免持有 Activity） */
    private static final java.util.Map<View, android.animation.ValueAnimator> heightAnims =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * 折叠块展开/收起：用“高度动画”而不是列表内过渡 ——
     * 逐帧改变折叠体高度会让 RecyclerView 连续重排，
     * 所以同一行下方的正文**以及后面的所有气泡**都会跟着平滑让位，而不是瞬移。
     *
     * 展开时额外做两件事，消掉“点一下先卡住、然后突然展开到位”的割裂感：
     * 1) 内容从 GONE 变 VISIBLE 会触发一次很贵的整列重排，旧写法让它和动画同帧起跑，
     *    第 1 帧全砸在这次重排上 —— 现在先把 0 高度落位，等这一帧重排做完，下一帧才启动动画；
     * 2) 流式输出时列表常有还在跑的自动滚动，滚动和高度让位同时发生就会互相抢帧 ——
     *    点击展开时先让列表停下来。
     */
    private void toggleCollapse(LinearLayout body, TextView arrow) {
        final boolean expand = body.getVisibility() != View.VISIBLE;
        android.animation.ValueAnimator running = heightAnims.get(body);
        if (running != null) running.cancel();
        if (!expand) pendingExpand.remove(body);      // 作废还没起跑的展开动画
        stopListMotion(body);

        if (expand) {
            body.setVisibility(View.VISIBLE);
            setHeight(body, 0);                       // 先按 0 高度占位，别一上来就整块显示
            body.setAlpha(0f);
            body.animate().alpha(1f).setDuration(Motion.COLLAPSE_MS)
                    .setInterpolator(Motion.EASE_OUT).start();
            arrow.animate().rotation(90f).setDuration(Motion.COLLAPSE_MS)
                    .setInterpolator(Motion.EASE_OUT).start();
            pendingExpand.add(body);
            body.post(() -> {
                if (!pendingExpand.remove(body)) return;   // 期间被点收起/被回收就不起了
                if (body.getParent() == null) return;
                // 这一次布局已经把各级宽度定下来了，此刻量出的才是真正会显示出来的高度
                animateHeight(body, 0, measureHeight(body), true);
            });
        } else {
            arrow.animate().rotation(0f).setDuration(Motion.COLLAPSE_MS)
                    .setInterpolator(Motion.EASE_IN).start();
            body.setAlpha(1f);
            body.animate().alpha(0f).setDuration(Motion.COLLAPSE_MS - 40)
                    .setInterpolator(Motion.EASE_IN).start();
            animateHeight(body, body.getHeight(), 0, false);
        }
    }

    /** 展开动画已排期但还没起跑的折叠体（连点时用来作废） */
    private final java.util.Set<View> pendingExpand =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    private static void setHeight(View v, int h) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp == null || lp.height == h) return;
        lp.height = h;
        v.requestLayout();
    }

    /** 停止所在列表的滚动与条目动画，避免和逐帧高度变化抢同一几帧 */
    private static void stopListMotion(View v) {
        View p = v;
        while (p != null && !(p instanceof androidx.recyclerview.widget.RecyclerView)) {
            if (!(p.getParent() instanceof View)) return;
            p = (View) p.getParent();
        }
        if (!(p instanceof androidx.recyclerview.widget.RecyclerView)) return;
        androidx.recyclerview.widget.RecyclerView rv = (androidx.recyclerview.widget.RecyclerView) p;
        rv.stopScroll();
        if (rv.getItemAnimator() != null) rv.getItemAnimator().endAnimations();
    }

    /** 展开高度：按父容器宽度试量一次（与真实布局同一宽度规格，收尾时不会再跳一格） */
    private int measureHeight(View v) {
        ViewGroup p = (ViewGroup) v.getParent();
        int w;
        if (p != null && p.getWidth() > 0) {
            w = p.getWidth() - p.getPaddingLeft() - p.getPaddingRight()
                    - marginH(v.getLayoutParams());
        } else {
            w = v.getWidth() > 0 ? v.getWidth() : Motion.screenWidth(v.getContext());
        }
        boolean matchParent = v.getLayoutParams() != null
                && v.getLayoutParams().width == ViewGroup.LayoutParams.MATCH_PARENT;
        v.measure(View.MeasureSpec.makeMeasureSpec(Math.max(1, w),
                        matchParent ? View.MeasureSpec.EXACTLY : View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return Math.max(1, v.getMeasuredHeight());
    }

    private static int marginH(ViewGroup.LayoutParams lp) {
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            return ((ViewGroup.MarginLayoutParams) lp).leftMargin
                    + ((ViewGroup.MarginLayoutParams) lp).rightMargin;
        }
        return 0;
    }

    private void animateHeight(final View v, int from, final int to, final boolean expand) {
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(from, to);
        va.setDuration(Motion.COLLAPSE_MS);
        va.setInterpolator(expand ? Motion.EASE_OUT : Motion.EASE_IN);
        va.addUpdateListener(a -> {
            if (v.getParent() == null) { a.cancel(); return; }   // 视图已被回收就别再拽布局
            setHeight(v, (Integer) a.getAnimatedValue());
        });
        heightAnims.put(v, va);
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (heightAnims.get(v) == a) heightAnims.remove(v);
                pendingExpand.remove(v);
                if (v.getParent() == null) return;
                v.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
                v.requestLayout();
                if (!expand) v.setVisibility(View.GONE);
            }
        });
        va.start();
    }

    /** 流式思考内容到达时，就地更新折叠块正文；思考块未渲染时插到最前，避免整块重绘 */
    private void updateReasoningView(VH holder, ChatItem it) {
        try {
        LinearLayout container = holder.segContainer;
        if (container == null || container.getChildCount() == 0) {
            return;
        }
        View first = container.getChildAt(0);
        if (first.getTag() instanceof ReasoningTag) {
            ReasoningTag tag = (ReasoningTag) first.getTag();
            tag.content.setText(it.reasoning.toString());
        } else {
            // 思考块尚未渲染（如只剩“处理中”占位）：只插入思考块，不整体重建正文/工具
            try {
                container.addView(buildReasoningBlock(holder.itemView.getContext(), it), 0);
            } catch (Throwable ignored) {
                return;
            }
            View t0 = container.getChildAt(0);
            if (t0 != null && t0.getTag() instanceof ReasoningTag) {
                ((ReasoningTag) t0.getTag()).content.setText(it.reasoning.toString());
            }
        }
        } catch (Throwable ignored) {
            // 思考块就地更新失败时静默跳过，保证主流程（文本/工具）与 App 稳定
        }
    }

    /** 思考折叠块运行时状态（存于 View tag，供流式追加时更新正文） */
    static class ReasoningTag {
        TextView content;
        TextView arrow;
        LinearLayout body;
    }

    /** Markdown 渲染：委托给完整解析器（块级间距统一、流式安全） */
    private static CharSequence md(android.content.Context c, String s) {
        return com.shuochen.util.Markdown.render(c, s);
    }

    /**
     * 把 Markdown 渲染结果设置到文本视图。
     *
     * 流式根治（streaming=true）：流式阶段【完全不做 Markdown 解析】，直接纯文本 setText。
     *  卡死真凶：每个 delta 都对整段累积文本全量 MarkdownParser.parse + Renderer 重建 Span，
     *  长消息下 O(n²)，输出到中后段（公式/表格等长片段）时累积到临界点直接 ANR；公式只是
     *  恰好在那个位置，并非它本身导致。流式纯文本把每帧开销降到 O(本帧 delta)，彻底不卡。
     *  消息 done 后 renderSegs 以 streaming=false 一次性完整渲染，Markdown 格式随之出现。
     *
     * 终态（streaming=false）：完整 Markdown 渲染；公式固定为带 $ 源码文本（无真渲染）。
     * 仅当结果含脚注 {@link android.text.style.ClickableSpan} 时才启用链接点击。
     */
    private static void applyMdText(android.widget.TextView tv, android.content.Context c,
                                    String s, boolean streaming) {
        if (streaming) {
            // 必须 SPANNABLE：流光动画要往末尾字符挂 Span（NORMAL 会复制成不可变文本导致特效丢失）。
            // 纯字符串 + SPANNABLE 开销极小，且完全不触发 Markdown 解析。
            tv.setText(s == null ? "" : s, android.widget.TextView.BufferType.SPANNABLE);
            tv.setMovementMethod(null);
            return;
        }
        CharSequence cs = md(c, s);
        tv.setText(cs, android.widget.TextView.BufferType.SPANNABLE);
        boolean clickable = false;
        if (cs instanceof android.text.Spanned) {
            android.text.Spanned sp = (android.text.Spanned) cs;
            clickable = sp.getSpans(0, sp.length(), android.text.style.ClickableSpan.class).length > 0;
        }
        tv.setMovementMethod(clickable ? android.text.method.LinkMovementMethod.getInstance() : null);
    }

    /** 运行态卡片（高危确认/提问卡）首次出现时播放一次淡入+上滑动画。
     *  renderSegs 每次流式刷新都会全量重建视图，故用 seg 上的瞬态标记确保只播一次。 */
    private void playCardAppear(final View v, final Models.Seg seg) {
        if (seg.cardAnimated) return;
        seg.cardAnimated = true;
        v.setAlpha(0f);
        v.setTranslationY(dp(14));
        v.post(() -> v.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(Motion.COLLAPSE_MS)
                .setInterpolator(Motion.EASE_OUT)
                .start());
    }

    private View buildSegView(android.content.Context c, Models.Seg seg, boolean streaming) {
        if ("cmd_log".equals(seg.type)) {
            return buildLogCard(c, seg);
        }
        if ("generate_image".equals(seg.name)) {
            return buildImageCard(c, seg);
        }
        if ("tool".equals(seg.type)) {
            return buildToolGroup(c, java.util.Collections.singletonList(seg));
        }
        // 文本
        TextView tv = new TextView(c);
        // 显式 SPANNABLE：否则默认 NORMAL 会把 md() 的 SpannableStringBuilder 变成不可变
        // SpannedString，流光 Span 无法挂接。流式文本段必须保持可变 Spannable。
        applyMdText(tv, c, seg.text == null ? "" : seg.text, streaming);
        tv.setTextColor(ContextCompat.getColor(c, R.color.text_primary));
        tv.setTextSize(15);
        tv.setLineSpacing(0, 1.06f);
        tv.setPadding(dp(2), dp(4), dp(2), dp(4));
        tv.setMaxWidth(Layouts.bubbleMax(c, 0.7f));   // 同上
        return tv;
    }

    /**
     * 高危命令确认卡（底部输入栏宿主形态）：浅红警示底 + 命令展示 + 允许/拒绝按钮。
     * 应答后回传引擎并回调 onHostAnswer 收起卡片、恢复输入栏。
     */
    public View buildConfirmCard(android.content.Context c, Models.Seg seg, final Runnable onHostAnswer) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(ContextCompat.getColor(c, R.color.confirm_bg));
        bg.setStroke(dp(1), ContextCompat.getColor(c, R.color.confirm_bg_stroke));
        bg.setCornerRadius(dp(12));
        card.setBackground(bg);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (onHostAnswer != null) {
            // 底部宿主模式：撑满输入栏宽度
            card.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            card.setLayoutParams(new LinearLayout.LayoutParams(
                    (int) (Layouts.bubbleMax(c, 0.7f) * 0.9f), ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        TextView title = new TextView(c);
        title.setText("高危命令 · 需你确认");
        title.setTextColor(ContextCompat.getColor(c, R.color.confirm_title));
        title.setTextSize(13);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        card.addView(title);

        TextView cmd = new TextView(c);
        cmd.setText(seg.text == null ? "" : seg.text);
        cmd.setTextColor(ContextCompat.getColor(c, R.color.confirm_cmd_text));
        cmd.setTextSize(14);
        cmd.setTypeface(android.graphics.Typeface.MONOSPACE);
        cmd.setPadding(dp(4), dp(6), dp(4), dp(6));
        card.addView(cmd);

        if (seg.summary != null && !seg.summary.isEmpty()) {
            TextView risk = new TextView(c);
            risk.setText(seg.summary);
            risk.setTextColor(ContextCompat.getColor(c, R.color.confirm_risk_text));
            risk.setTextSize(12);
            card.addView(risk);
        }

        LinearLayout btnRow = new LinearLayout(c);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        btnRow.setPadding(0, dp(6), 0, 0);
        btnRow.addView(confirmBtn(c, "拒绝",
                ContextCompat.getColor(c, R.color.confirm_btn_reject_bg),
                ContextCompat.getColor(c, R.color.confirm_btn_reject_text), v -> {
            CommandConfirmListener l = commandConfirmListener;
            if (l != null) l.onConfirm(seg.name, false);
            if (onHostAnswer != null) onHostAnswer.run();
        }));
        btnRow.addView(confirmBtn(c, "允许执行",
                ContextCompat.getColor(c, R.color.confirm_title), Color.WHITE, v -> {
            CommandConfirmListener l = commandConfirmListener;
            if (l != null) l.onConfirm(seg.name, true);
            if (onHostAnswer != null) onHostAnswer.run();
        }));
        card.addView(btnRow);
        playCardAppear(card, seg);
        return card;
    }

    private TextView confirmBtn(android.content.Context c, String label, int bgColor, int textColor,
                                View.OnClickListener click) {
        TextView btn = new TextView(c);
        btn.setText(label);
        btn.setTextColor(textColor);
        btn.setTextSize(13);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(14), dp(6), dp(14), dp(6));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(bgColor);
        g.setCornerRadius(dp(16));
        btn.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(8);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(click);
        return btn;
    }

    /**
     * AI 提问卡（底部输入栏宿主形态）：问题 + 可选项（含强制"其他"）。
     * 应答被引擎接受后回调 onHostAnswer 收起卡片、恢复输入栏。
     */
    public View buildAskCard(android.content.Context c, Models.Seg seg, final Runnable onHostAnswer) {
        final String askId = seg.name;
        final List<String> opts = (seg.options != null && !seg.options.isEmpty())
                ? seg.options : java.util.Collections.singletonList("其他");

        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(ContextCompat.getColor(c, R.color.ask_bg));
        bg.setStroke(dp(1), ContextCompat.getColor(c, R.color.ask_bg_stroke));
        bg.setCornerRadius(dp(12));
        card.setBackground(bg);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (onHostAnswer != null) {
            card.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            card.setLayoutParams(new LinearLayout.LayoutParams(
                    (int) (Layouts.bubbleMax(c, 0.7f) * 0.9f), ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        TextView title = new TextView(c);
        title.setText("AI 提问 · 请选择");
        title.setTextColor(ContextCompat.getColor(c, R.color.ask_title));
        title.setTextSize(12);
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        card.addView(title);

        TextView question = new TextView(c);
        question.setText(seg.text == null || seg.text.isEmpty() ? "（问题为空）" : seg.text);
        question.setTextColor(ContextCompat.getColor(c, R.color.ask_text));
        question.setTextSize(15);
        question.setTypeface(question.getTypeface(), Typeface.BOLD);
        question.setPadding(0, dp(6), 0, dp(8));
        card.addView(question);

        final List<TextView> chips = new ArrayList<>();
        final String[] selected = {null};
        final boolean[] otherSelected = {false};
        final android.widget.EditText[] otherInput = {null};
        final TextView[] confirmTv = {null};

        for (String op : opts) {
            final boolean isOther = "其他".equals(op) || "其它".equals(op);
            final TextView chip = optionChip(c, op, null);
            chip.setOnClickListener(v -> {
                // 单选：切换高亮
                for (TextView x : chips) setChipSelected(c, x, false);
                setChipSelected(c, chip, true);
                selected[0] = op;
                otherSelected[0] = isOther;
                if (otherInput[0] != null) {
                    otherInput[0].setVisibility(isOther ? View.VISIBLE : View.GONE);
                    if (isOther && otherInput[0].getText().length() == 0) {
                        otherInput[0].requestFocus();
                    }
                }
                refreshAskConfirm(c, confirmTv[0], otherSelected[0], otherInput[0]);
            });
            chips.add(chip);
            card.addView(chip);
        }

        final android.widget.EditText input = new android.widget.EditText(c);
        input.setHint("输入自定义内容…");
        input.setTextColor(ContextCompat.getColor(c, R.color.ask_text));
        input.setHintTextColor(ContextCompat.getColor(c, R.color.ask_hint));
        input.setTextSize(14);
        input.setBackground(new android.graphics.drawable.GradientDrawable() {{
            setColor(ContextCompat.getColor(c, R.color.ask_input_bg));
            setStroke(dp(1), ContextCompat.getColor(c, R.color.ask_input_stroke));
            setCornerRadius(dp(8));
        }});
        input.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = dp(6);
        input.setLayoutParams(ilp);
        input.setVisibility(View.GONE);
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int cc) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int cc) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (otherSelected != null && otherSelected[0]) {
                    if (confirmTv[0] != null) refreshAskConfirm(c, confirmTv[0], true, otherInput[0]);
                }
            }
        });
        otherInput[0] = input;
        card.addView(input);

        LinearLayout btnRow = new LinearLayout(c);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        btnRow.setPadding(0, dp(8), 0, 0);

        TextView confirm = new TextView(c);
        confirm.setText("确定");
        confirm.setTextColor(Color.WHITE);
        confirm.setTextSize(13);
        confirm.setGravity(Gravity.CENTER);
        confirm.setPadding(dp(18), dp(7), dp(18), dp(7));
        android.graphics.drawable.GradientDrawable cg = new android.graphics.drawable.GradientDrawable();
        cg.setColor(ContextCompat.getColor(c, R.color.ask_confirm_bg));
        cg.setCornerRadius(dp(16));
        confirm.setBackground(cg);
        confirmTv[0] = confirm;
        refreshAskConfirm(c, confirm, false, input);
        confirm.setOnClickListener(v -> {
            if (selected[0] == null) return;
            boolean isOth = otherSelected[0];
            String otherText = isOth ? (input.getText() == null ? "" : input.getText().toString().trim()) : "";
            if (isOth && otherText.isEmpty()) {
                input.requestFocus();
                return;
            }
            // 应答必须被引擎接受（listener 未接线或 askId 失配=false）才移除卡片；
            // 否则保留卡片让用户可重试，避免"卡消失但引擎死等"假死。
            AskCardListener l = askCardListener;
            boolean accepted = l != null && l.onAnswer(askId, selected[0], isOth, otherText);
            if (!accepted) {
                ToastUtil.showText(c.getApplicationContext(), "chat_answer_err", l == null ? "提问应答应答异常，请重试" : "应答未生效，请重试");
                return;
            }
            if (onHostAnswer != null) onHostAnswer.run();
        });
        btnRow.addView(confirm);
        card.addView(btnRow);
        playCardAppear(card, seg);
        return card;
    }

    private TextView optionChip(android.content.Context c, String label, View.OnClickListener click) {
        TextView chip = new TextView(c);
        chip.setText(label);
        chip.setTextSize(14);
        chip.setTextColor(ContextCompat.getColor(c, R.color.ask_chip_text));
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(14), dp(6), dp(14), dp(6));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(ContextCompat.getColor(c, R.color.ask_chip_bg));
        g.setStroke(dp(1), ContextCompat.getColor(c, R.color.ask_chip_stroke));
        g.setCornerRadius(dp(16));
        chip.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        chip.setLayoutParams(lp);
        chip.setOnClickListener(click);
        return chip;
    }

    private void setChipSelected(android.content.Context c, TextView chip, boolean sel) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        if (sel) {
            g.setColor(ContextCompat.getColor(c, R.color.ask_chip_sel_bg));
            g.setStroke(dp(1), ContextCompat.getColor(c, R.color.ask_title));
            chip.setTextColor(ContextCompat.getColor(c, R.color.ask_chip_sel_text));
            chip.setTypeface(chip.getTypeface(), Typeface.BOLD);
        } else {
            g.setColor(ContextCompat.getColor(c, R.color.ask_chip_bg));
            g.setStroke(dp(1), ContextCompat.getColor(c, R.color.ask_chip_stroke));
            chip.setTextColor(ContextCompat.getColor(c, R.color.ask_chip_text));
            chip.setTypeface(chip.getTypeface(), Typeface.NORMAL);
        }
        g.setCornerRadius(dp(16));
        chip.setBackground(g);
    }

    private void refreshAskConfirm(android.content.Context c, TextView confirm, boolean otherSel,
                                   android.widget.EditText input) {
        boolean textOk = !otherSel
                || (input.getText() != null && input.getText().toString().trim().length() > 0);
        android.graphics.drawable.GradientDrawable cg = new android.graphics.drawable.GradientDrawable();
        cg.setColor(textOk ? ContextCompat.getColor(c, R.color.ask_title)
                : ContextCompat.getColor(c, R.color.ask_confirm_disabled_bg));
        cg.setCornerRadius(dp(16));
        confirm.setBackground(cg);
        confirm.setTextColor(textOk ? Color.WHITE
                : ContextCompat.getColor(c, R.color.ask_confirm_disabled_text));
        confirm.setEnabled(textOk);
        confirm.setAlpha(textOk ? 1f : 0.7f);
    }

    /** 实时终端日志小卡：深色终端窗，命令执行时滚动显示最新输出 */
    private View buildLogCard(android.content.Context c, Models.Seg seg) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF111318);
        bg.setCornerRadius(dp(10));
        card.setBackground(bg);
        card.setPadding(dp(10), dp(8), dp(10), dp(8));
        card.setLayoutParams(new LinearLayout.LayoutParams(
                (int) (Layouts.bubbleMax(c, 0.7f) * 0.9f), ViewGroup.LayoutParams.WRAP_CONTENT));
        card.setTag(TAG_LOG_SEG, seg);

        TextView header = new TextView(c);
        header.setText("终端日志");
        header.setTextColor(0xFF6C7280);
        header.setTextSize(11);
        card.addView(header);

        final ScrollView sv = new ScrollView(c);
        sv.setFillViewport(true);
        sv.setTag(TAG_LOG_SCROLLER, sv);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(120));
        slp.topMargin = dp(6);
        sv.setLayoutParams(slp);

        TextView tv = new TextView(c);
        tv.setText(seg.text == null ? "" : seg.text);
        tv.setTextColor(0xFFB8E986);
        tv.setTextSize(11);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        tv.setTag(TAG_LOG_TV, tv);
        sv.addView(tv);
        card.addView(sv);
        return card;
    }

    /** 生成图片卡片：path 未就绪（服务端仍在下载）显示占位+进度+光扫；就绪后显示圆角图片 */
    private View buildImageCard(android.content.Context c, Models.Seg seg) {
        if (seg.path != null && !seg.path.isEmpty()) {
            return buildImageReadyView(c, seg);
        }
        return buildImageLoadingView(c, seg);
    }

    /**
     * 生图预计耗时文本：一次性按画布比例/面积估算，静态显示、与真实进度完全脱钩。
     * 选"计算"而非让 AI 输出参数——不增加工具参数、不占模型输出，符合分步生图减少输出的目标。
     * 本地渲染主要耗时在推理 SVG，画布越大越久；给一个保守的秒数区间即可，不做精确承诺。
     */
    private String imageEtaText(android.content.Context c, String ratio) {
        // 简单分档：普通方形约 30s；更宽/更长的画布略增。均为保守估计，不作精确承诺。
        int sec = 30;
        if (ratio != null) {
            if (ratio.contains("21:9") || ratio.contains("9:21")) sec = 45;
            else if (ratio.contains("16:9") || ratio.contains("9:16")) sec = 35;
            else if (ratio.contains("4:3") || ratio.contains("3:4")) sec = 32;
        }
        if (sec < 60) return T.fmt(c, "chat_image_eta_sec", sec);
        return T.fmt(c, "chat_image_eta_min", Math.max(1, Math.round(sec / 60f)));
    }

    /** 生图占位：静态「预计约 N 秒/分钟」文本 + 斜向白色扫光；无进度条、无文字流光 */
    private View buildImageLoadingView(android.content.Context c, Models.Seg seg) {
        int maxSide = Layouts.bubbleMax(c, 0.6f);
        int[] wh = imageBoxSize(c, maxSide, seg.ratio);
        GeneratingImageView v = new GeneratingImageView(c, isDarkMode(c),
                imageEtaText(c, seg.ratio));
        v.setLayoutParams(new LinearLayout.LayoutParams(wh[0], wh[1]));
        v.setTag(TAG_IMG_SEG, seg);
        v.setProgress(seg.progress);
        return v;
    }

    /** 按生图比例把卡片约束到 maxSide 内：返回 {宽,高}（px） */
    private int[] imageBoxSize(android.content.Context c, int maxSide, String ratio) {
        float w = 1f, h = 1f;
        if (ratio != null && ratio.contains(":")) {
            try {
                String[] p = ratio.split(":");
                float a = Float.parseFloat(p[0].trim()), b = Float.parseFloat(p[1].trim());
                if (a > 0 && b > 0) { w = a; h = b; }
            } catch (Throwable ignored) {
            }
        }
        int bw, bh;
        if (w >= h) { bw = maxSide; bh = Math.max(1, Math.round(maxSide * h / w)); }
        else { bh = maxSide; bw = Math.max(1, Math.round(maxSide * w / h)); }
        return new int[]{bw, bh};
    }

    /**
     * “生成中...”彩色流光：用系统 ValueAnimator 逐帧重建 Spannable 并 setText，
     * 强制 TextView 重新测量/渲染。旧实现只 tv.invalidate() 修改 span，
     * 在部分机型/主题下 TextView 的 Layout 缓存不会刷新，肉眼看就是"文字静止无动画"。
     */
    private static final class FlowGlowText {
        private final TextView tv;
        private final int[] band;
        private final android.animation.ValueAnimator anim;
        private boolean running = false;

        FlowGlowText(TextView tv, boolean dark) {
            this.tv = tv;
            this.band = dark ? GLOW_NIGHT : GLOW_LIGHT;
            anim = android.animation.ValueAnimator.ofInt(0, band.length * 40);
            anim.setDuration(3600L);
            anim.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            anim.setInterpolator(new android.view.animation.LinearInterpolator());
            anim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                    if (!running) return;
                    try {
                        int phase = (Integer) a.getAnimatedValue();
                        CharSequence cur = tv.getText();
                        String text = cur == null ? "" : cur.toString();
                        android.text.SpannableStringBuilder sp = new android.text.SpannableStringBuilder(text);
                        int n = sp.length();
                        for (int i = 0; i < n; i++) {
                            int idx = ((i + phase) % band.length + band.length) % band.length;
                            sp.setSpan(new FlowGlowSpan(band[idx]), i, i + 1,
                                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        }
                        tv.setText(sp, TextView.BufferType.SPANNABLE);
                    } catch (Throwable ignored) {
                    }
                }
            });
        }

        void start() {
            if (running) return;
            running = true;
            anim.start();
        }

        void stop() {
            running = false;
            anim.cancel();
        }
    }

    /** 给单个字符着色的流光 Span */
    private static final class FlowGlowSpan extends android.text.style.CharacterStyle {
        private final int color;
        FlowGlowSpan(int color) { this.color = color; }
        @Override public void updateDrawState(android.text.TextPaint ds) { ds.setColor(color); }
    }

    /**
     * 生图占位卡片（自绘）：圆角卡片 + 静态「预计约 N 秒/分钟」文本 + 斜向白色扫光。
     * 已按要求移除「生成中..」文本扫光与蓝色进度条：
     *  - 预计时间是一次性算好的静态文本，与真实进度完全脱钩，全程不变；
     *  - 卡片保留柔和的斜向扫光，仅表示"仍在工作"，不再有进度/文字流光语义。
     * 动画在 onDraw 中按当前时间计算，只要 View 可见就绘制，不依赖 Span 缓存/补间/attach 时机。
     */
    private static final class GeneratingImageView extends android.view.View {
        private final android.graphics.Paint bgPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint textPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint shimmerPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rect = new android.graphics.RectF();
        private final String label;
        private final float radius;
        private final float density;
        private final int baseColor;         // 静态正文色
        private final long born = android.os.SystemClock.uptimeMillis();

        private int d(int v) { return Math.round(v * density); }

        GeneratingImageView(android.content.Context c, boolean dark, String label) {
            super(c);
            this.density = c.getResources().getDisplayMetrics().density;
            this.label = label == null ? "" : label;
            this.baseColor = dark ? 0xFFCBD5E1 : 0xFF475569;
            this.radius = d(14);
            bgPaint.setColor(dark ? 0xFF262B33 : 0xFFF1F5FB);
            bgPaint.setStyle(android.graphics.Paint.Style.FILL);
            textPaint.setColor(baseColor);
            textPaint.setTextSize(d(15));
            textPaint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
            setClickable(true);
        }

        // 保留接口兼容调用点；进度已不再展示，故为空实现。
        void setProgress(int p) { }

        @Override protected void onDraw(android.graphics.Canvas cv) {
            super.onDraw(cv);
            int w = getWidth(), h = getHeight();
            if (w <= 2 || h <= 2) return;
            long t = android.os.SystemClock.uptimeMillis() - born;

            // 1) 圆角卡片背景
            rect.set(0, 0, w, h);
            cv.drawRoundRect(rect, radius, radius, bgPaint);

            // 2) 静态预计时间文本：整条消息居中，无扫光、无进度联动
            android.graphics.Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseline = (h - (fm.descent - fm.ascent)) / 2f - fm.ascent;
            textPaint.setColor(baseColor);
            cv.drawText(label, w / 2f, baseline, textPaint);

            // 3) 卡片白色扫光条：斜向从左上方扫到右下方（渐变轴倾斜），循环扫过并裁在卡片内
            int sw = Math.max(w / 2, 1);
            float span = w + h + sw * 2f;
            float phase = (t % 1800L) / 1800f;
            float sx = -sw + span * phase;
            float sy = -h + (h * 2f) * phase;
            cv.save();
            cv.clipRect(0, 0, w, h);
            shimmerPaint.setShader(new android.graphics.LinearGradient(
                    sx, sy, sx + sw, sy + h * 0.6f,
                    new int[]{0x00FFFFFF, 0x9CFFFFFF, 0x00FFFFFF}, null,
                    android.graphics.Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, h, shimmerPaint);
            cv.restore();

            // 持续驱动下一帧：View 在屏幕内才需要动画，屏幕外由 detach 自动停
            postInvalidateOnAnimation();
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            postInvalidateOnAnimation();
        }
    }

    /** 已生成图片：原尺寸等比圆角显示，点击查看/保存 */
    private View buildImageReadyView(android.content.Context c, Models.Seg seg) {
        int box = Layouts.bubbleMax(c, 0.6f);
        ImageView iv = new ImageView(c);
        iv.setLayoutParams(new LinearLayout.LayoutParams(box, box));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setBackgroundColor(0xFF20242B);
        iv.setClickable(true);
        final String path = seg.path;
        final String name = seg.path.substring(seg.path.lastIndexOf('/') + 1);
        iv.setOnClickListener(v -> { if (imageOpenListener != null) imageOpenListener.open(path, name); });
        // 本地模式：产物为本地绝对路径，直接读文件；兼容旧版走服务端 URL 下载
        // 解码/圆角放到后台线程，避免大图在主线程解码 OOM 导致闪退
        final boolean local = path.startsWith("/");
        if (local) {
            new Thread(() -> {
                try {
                    byte[] data = readLocalBytes(path);
                    if (data == null) return;
                    final android.graphics.Bitmap show = decodeImageSampled(data, box);
                    if (show == null) return;
                    final android.graphics.Bitmap rounded = Rounded.crop(show, dp(14));
                    iv.post(() -> {
                        if (iv.getParent() != null) {
                            iv.setImageBitmap(rounded);
                            iv.setBackground(null);
                        }
                    });
                } catch (Throwable t) {
                    // 解码失败静默，保留占位背景
                }
            }).start();
        } else {
        com.shuochen.api.Api.download(c, path, new com.shuochen.api.Api.BinCb() {
            @Override public void onOk(byte[] data) {
                new Thread(() -> {
                    try {
                        final android.graphics.Bitmap show = decodeImageSampled(data, box);
                        if (show == null) return;
                        final android.graphics.Bitmap rounded = Rounded.crop(show, dp(14));
                        iv.post(() -> {
                            if (iv.getParent() != null) {
                                iv.setImageBitmap(rounded);
                                iv.setBackground(null);
                            }
                        });
                    } catch (Throwable t) {
                        // 解码失败静默，保留占位背景，不触发崩溃
                    }
                }).start();
            }
            @Override public void onErr(String msg) {}
        });
        }
        return iv;
    }

    private byte[] readLocalBytes(String abs) {
        try {
            java.io.File f = new java.io.File(abs);
            if (!f.isFile()) return null;
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return bos.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 按显示尺寸降采样解码，避免大图 OOM */
    private android.graphics.Bitmap decodeImageSampled(byte[] data, int targetEdge) {
        if (data == null || data.length == 0) return null;
        try {
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            int sample = 1;
            while (bounds.outWidth / sample > targetEdge * 2 || bounds.outHeight / sample > targetEdge * 2) {
                sample *= 2;
            }
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            opts.inSampleSize = sample;
            return android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 工具调用列表：紧凑行内式，连续工具合并为一个「N 个操作」可折叠组 */
    private View buildToolGroup(android.content.Context c, List<Models.Seg> segs) {
        LinearLayout group = new LinearLayout(c);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setTag(new ToolGroupTag());
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.topMargin = dp(2);
        glp.bottomMargin = dp(2);
        group.setLayoutParams(glp);

        // 头部：N 个操作 + 箭头（点击展开/折叠）
        LinearLayout header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(2), dp(5), dp(2), dp(5));

        TextView count = new TextView(c);
        count.setText(T.fmt(c, "chat_ops_count", segs.size()));
        count.setTextColor(ContextCompat.getColor(c, R.color.text_primary));
        count.setTextSize(13);
        count.setTypeface(null, Typeface.BOLD);
        header.addView(count);

        TextView arrow = new TextView(c);
        arrow.setText("›");
        arrow.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
        arrow.setTextSize(16);
        arrow.setPadding(dp(6), 0, 0, 0);
        header.addView(arrow);

        group.addView(header);

        // 展开列表体（工具多时默认展开展示工具名，少时折叠为一行摘要）
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        boolean expanded = segs.size() > EXPAND_THRESHOLD;
        body.setVisibility(expanded ? View.VISIBLE : View.GONE);
        for (Models.Seg s : segs) {
            body.addView(buildToolRow(c, s));
        }
        group.addView(body);

        ToolGroupTag tag = (ToolGroupTag) group.getTag();
        tag.count = count;
        tag.arrow = arrow;
        tag.body = body;
        if (expanded) arrow.setRotation(90);

        header.setOnClickListener(v -> toggleCollapse(body, arrow));
        return group;
    }

    /** 单个工具行：图标 + 名称，紧凑浅灰 */
    private View buildToolRow(android.content.Context c, Models.Seg seg) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(4), dp(2), dp(4));

        ImageView icon = new ImageView(c);
        // 按工具类别选用对应图标；无对应图标的工具保留默认图标（见 toolIconRes）
        int iconRes = toolIconRes(seg.name);
        icon.setImageResource(iconRes);
        if (iconRes == R.drawable.ic_tool_net || iconRes == R.drawable.ic_tool_file
                || iconRes == R.drawable.ic_tool_shell) {
            // 新增的白色单色图标：深色模式保持白，浅色模式染成深色文字色
            int tint = isDarkMode(c) ? android.graphics.Color.WHITE
                    : ContextCompat.getColor(c, R.color.text_primary);
            icon.setColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_IN);
        } else if (isDarkMode(c)) {
            // 默认图标维持原有逻辑（仅深色模式染白）
            icon.setColorFilter(android.graphics.Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        int ic = dp(14);
        row.addView(icon, new LinearLayout.LayoutParams(ic, ic));

        TextView name = new TextView(c);
        name.setText(toolName(c, seg.name));
        name.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
        name.setTextSize(13);
        name.setPadding(dp(6), 0, 0, 0);
        row.addView(name);
        return row;
    }

    /** 折叠列表的运行时状态（存于 View tag，供流式追加时更新） */
    static class ToolGroupTag {
        TextView count;
        TextView arrow;
        LinearLayout body;
    }

    /** 本轮文件产物统计 */
    static class Products {
        int created;
        int updated;
        final List<String> createdPaths = new ArrayList<>();
        final List<String> updatedPaths = new ArrayList<>();
        boolean isEmpty() { return created == 0 && updated == 0; }
    }

    /** 统计 AI 本轮改过/创建过的文件：成功工具段 + 非空 path 才计入 */
    private Products collectProducts(ChatItem it) {
        Products p = new Products();
        for (Models.Seg s : it.segs) {
            if (s == null || !"tool".equals(s.type) || !s.success) continue;
            String path = s.path;
            if (path == null || path.trim().isEmpty()) continue;
            String action = s.action;
            if (action == null) action = inferProductAction(s.name);
            if ("update".equals(action)) {
                p.updated++;
                p.updatedPaths.add(path);
            } else if ("create".equals(action)) {
                p.created++;
                p.createdPaths.add(path);
            }
        }
        return p;
    }

    /** 服务端未下发 action 时按工具名兜底判定创建/修改（读/查/删类不算产物） */
    private String inferProductAction(String name) {
        if (name == null) return null;
        switch (name) {
            case "write_file":
            case "workspace_write_file":
            case "create_docx":
            case "create_excel":
            case "create_csv":
            case "create_ppt":
            case "create_folder":
            case "create_empty_file":
            case "download_url":
            case "copy_file":
                return "create";
            case "edit_file":
            case "workspace_edit_file":
            case "rename_file":
            case "append_file":
                return "update";
            default:
                return null;
        }
    }

    /** 本轮产物小卡片：图标在左，上标题下计数，点击弹窗列文件清单 */
    private View buildProductCard(android.content.Context c, Products p) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(10), dp(8), dp(10), dp(8));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(isDarkMode(c) ? 0xFF262B33 : 0xFFF2F3F5);
        bg.setCornerRadius(dp(10));
        card.setBackground(bg);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(4);
        clp.bottomMargin = dp(2);
        card.setLayoutParams(clp);

        ImageView icon = new ImageView(c);
        icon.setImageResource(R.drawable.ic_add_local_resource);
        if (isDarkMode(c)) {
            icon.setColorFilter(android.graphics.Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        int ic = dp(18);
        card.addView(icon, new LinearLayout.LayoutParams(ic, ic));

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(8), 0, 0, 0);
        card.addView(col);

        TextView title = new TextView(c);
        title.setText(T.get(c, "chat_products_title"));
        title.setTextColor(ContextCompat.getColor(c, R.color.text_primary));
        title.setTextSize(13);
        title.setTypeface(null, Typeface.BOLD);
        col.addView(title);

        TextView count = new TextView(c);
        count.setText(T.fmt(c, "chat_products_count", p.created + p.updated, p.updated));
        count.setTextColor(ContextCompat.getColor(c, R.color.text_secondary));
        count.setTextSize(11);
        count.setPadding(0, dp(2), 0, 0);
        col.addView(count);

        card.setOnClickListener(v -> showProductsDialog(c, p));
        return card;
    }

    private void showProductsDialog(android.content.Context c, Products p) {
        android.app.Dialog d = new android.app.Dialog(c);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        d.getWindow().setWindowAnimations(R.style.ProductsDialogAnim);
        boolean dark = isDarkMode(c);
        int bg = dark ? 0xFF262B33 : 0xFFFFFFFF;
        int titleColor = dark ? 0xFFFFFFFF : 0xFF1A1A1A;
        int textColor = dark ? 0xFFE8EAED : 0xFF333333;
        int labelColor = dark ? 0xFF9AA0A6 : 0xFF8A8A90;

        // 弹窗去背景模糊：内容保持纯色圆角背景，背后统一加半透明黑色遮罩
        d.setOnShowListener(sd -> {
            android.view.Window w = d.getWindow();
            if (w != null) {
                w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                w.setDimAmount(0.6f);
            }
        });

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(16), dp(20), dp(10));
        android.graphics.drawable.GradientDrawable bgd = new android.graphics.drawable.GradientDrawable();
        bgd.setColor(bg);
        bgd.setCornerRadius(dp(16));
        bgd.setStroke(dp(1), dark ? 0xFF3C4048 : 0xFFE6E6EB);
        root.setBackground(bgd);

        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(c);
        icon.setImageResource(R.drawable.ic_add_local_resource);
        if (dark) {
            icon.setColorFilter(android.graphics.Color.WHITE, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        int ic = dp(20);
        head.addView(icon, new LinearLayout.LayoutParams(ic, ic));
        TextView title = new TextView(c);
        title.setText(T.get(c, "chat_products_title"));
        title.setTextColor(titleColor);
        title.setTextSize(16);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(dp(8), 0, 0, 0);
        head.addView(title);
        root.addView(head);

        TextView subtitle = new TextView(c);
        subtitle.setText(T.fmt(c, "chat_products_count", p.created + p.updated, p.updated));
        subtitle.setTextColor(labelColor);
        subtitle.setTextSize(12);
        subtitle.setPadding(0, dp(4), 0, dp(6));
        root.addView(subtitle);

        android.widget.ScrollView scroll = new android.widget.ScrollView(c);
        scroll.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        for (String path : p.updatedPaths) {
            list.addView(makeProductRow(c, T.get(c, "chat_products_modified"), path, labelColor, textColor, false));
        }
        for (String path : p.createdPaths) {
            list.addView(makeProductRow(c, T.get(c, "chat_products_created"), path, labelColor, textColor, true));
        }
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView ok = new TextView(c);
        ok.setText(T.get(c, "common_ok"));
        ok.setTextColor(titleColor);
        ok.setTextSize(14);
        ok.setGravity(Gravity.CENTER);
        ok.setPadding(0, dp(12), 0, dp(4));
        ok.setOnClickListener(v -> d.dismiss());
        root.addView(ok);

        d.setContentView(root);
        // 弹窗宽度：平板保持原 52% 屏宽；手机窄屏放宽到屏宽减边距，避免内容挤压
        int w = com.shuochen.util.Motion.isTablet(c)
                ? (int) (c.getResources().getDisplayMetrics().widthPixels * 0.52f)
                : c.getResources().getDisplayMetrics().widthPixels - dp(24);
        int h = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.52f);
        d.getWindow().setLayout(w, Math.max(dp(170), h));
        d.show();
    }

    /** 从任意 Context 逐层解包出宿主 Activity（RecyclerView itemView 的 context 通常就是 Activity） */
    private static android.app.Activity unwrapActivity(android.content.Context c) {
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof android.app.Activity) return (android.app.Activity) c;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    private View makeProductRow(android.content.Context c, String label, String path, int labelColor, int textColor, boolean created) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(5), 0, dp(5));
        TextView lv = new TextView(c);
        lv.setText(label);
        lv.setTextSize(11);
        lv.setTypeface(null, Typeface.BOLD);
        lv.setPadding(dp(9), dp(3), dp(9), dp(3));
        boolean dark = isDarkMode(c);
        int pillBg;
        int pillText;
        if (created) {
            pillBg = dark ? 0xFF1E3A2A : 0xFFE6F4EA;
            pillText = dark ? 0xFF7BD88F : 0xFF137333;
        } else {
            pillBg = dark ? 0xFF3B2E16 : 0xFFFEF7E0;
            pillText = dark ? 0xFFF9C46B : 0xFFB06000;
        }
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
        pill.setColor(pillBg);
        pill.setCornerRadius(dp(10));
        lv.setBackground(pill);
        lv.setTextColor(pillText);
        row.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView pv = new TextView(c);
        pv.setText(path);
        pv.setTextColor(textColor);
        pv.setTextSize(13);
        pv.setPadding(dp(10), 0, 0, 0);
        pv.setLineSpacing(0f, 1.1f);
        row.addView(pv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    /** 工具名展示文案：统一从 strings.xml 的 tool_<英文名> 读取中文，杜绝显示英文工具 ID */
    private String toolName(android.content.Context c, String name) {
        if (name == null || name.isEmpty()) return "";
        String text = T.get(c, "tool_" + name);
        if (text != null && !text.isEmpty() && !text.startsWith("tool_")) return text;
        // 兜底映射：strings.xml 未配置文案时，按已知工具名给出中文，避免退化成笼统的"工具"
        String fallback = fallbackToolName(name);
        return fallback != null ? fallback : "工具";
    }

    /** 已知工具的中文兜底名（strings 文案缺失时使用，含常见别名） */
    private static String fallbackToolName(String name) {
        if (name == null) return null;
        switch (name) {
            case "local_image": case "draw_image": case "本地生图": return "本地生图";
            case "generate_image": return "生成图片";
            case "memory_add": case "add_memory": case "save_memory": case "remember": case "memorize": return "记住";
            case "memory_search": case "search_memory": case "get_memories": case "list_memories": case "recall": return "搜索记忆";
            case "memory_delete": case "delete_memory": case "remove_memory": return "删除记忆";
            case "memory_get": case "get_memory": case "memory_detail": return "查看记忆";
            case "memory_update": case "update_memory": case "edit_memory": return "修改记忆";
            case "knowledge_add": case "add_knowledge": case "save_knowledge": return "存入知识库";
            case "knowledge_search": case "search_knowledge": case "list_knowledge": return "搜索知识库";
            case "knowledge_delete": case "delete_knowledge": case "remove_knowledge": return "删除知识";
            case "knowledge_get": case "get_knowledge_detail": case "knowledge_detail": return "查看知识";
            case "knowledge_update": case "update_knowledge": case "edit_knowledge": return "修改知识";
            default: return null;
        }
    }

    /** 工具类别对应的图标资源：net→互联网 / file、zip→文件 / shell→运行命令；
     *  其余类别没有对应图标，返回默认的 ic_tool_op（不为其新增引用）。 */
    private int toolIconRes(String name) {
        String group = com.shuochen.util.ToolGroups.groupOf(name);
        if (group == null) return R.drawable.ic_tool_op;
        switch (group) {
            case "net":   return R.drawable.ic_tool_net;
            case "file":
            case "zip":   return R.drawable.ic_tool_file;
            case "shell": return R.drawable.ic_tool_shell;
            default:      return R.drawable.ic_tool_op;
        }
    }

    private int dp(int v) {
        return Math.round(v * density);
    }

    /** 是否处于深色模式（支持设置页「主题」选择：跟随/浅色/深色） */
    private static boolean isDarkMode(android.content.Context c) {
        return com.shuochen.util.ThemeUtil.isDarkMode(c);
    }

    /** 条目缩略图：首次按显示宽度降采样解码 + 裁圆角，之后直接复用缓存 */
    private android.graphics.Bitmap thumbFor(android.content.Context ctx, ChatItem it) {
        if (it.thumbRounded != null) return it.thumbRounded;
        int max = Math.min(Layouts.bubbleMax(ctx, 0.55f), dp(220));
        android.graphics.Bitmap b = decodeBase64(it.image, max * 2);
        if (b == null) return null;
        it.thumbRounded = Rounded.crop(b, dp(14));
        return it.thumbRounded;
    }

    /** 按最大边长降采样解码（大图不再整张进内存，绑定不再掉帧） */
    private android.graphics.Bitmap decodeBase64(String dataUrl, int maxEdge) {
        try {
            int idx = dataUrl.indexOf("base64,");
            String b64 = idx >= 0 ? dataUrl.substring(idx + 7) : dataUrl;
            byte[] bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
            android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= maxEdge && bounds.outHeight / (sample * 2) >= maxEdge) sample *= 2;
            opts.inSampleSize = sample;
            return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        } catch (Exception e) {
            return null;
        }
    }
}
