package com.shuochen.util;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * AI 表情形象 —— 移植自 Grok Ball 动画引擎的核心（MIT）。
 *
 * 只保留 Grok 本体：球体 + 48 点真实眼环 + 弹簧插值 + 球面投影 +
 * 注视 / 眨眼 / 眼环池轮换。不含彩带或任何附加道具（手 / 枕头 / Zzz / 感叹号 / 角标）。
 *
 * 对外接口保持不变：setExpression / startBlink / stopBlink / playWelcome / stopWelcome
 * 以及 Expression 枚举与 WELCOME_* 常量，供 MainActivity / ChatAdapter 调用。
 */
public class BlinkAvatar extends View {

    public enum Expression {
        IDLE, THINK, STREAM, TOOL, IMAGE, DONE, ERROR, INTERRUPTED
    }

    // ===== Grok 坐标系 =====
    private static final float HEAD_C = 114.2705f;   // Grok 球心
    private static final float R_HEAD = 114f;        // Grok 球半径
    private static final float EYE_HALF = 21f;       // Grok 眼睛半高基准

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint eyePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // ===== 弹簧：临界阻尼，子步 1/120 保证稳定 =====
    private static final class Spring {
        float x, v, target;
        Spring(float v0) { x = target = v0; }
        void step(float w, float z, float dt) {
            int n = Math.max(1, (int) Math.ceil(dt / (1f / 120f)));
            float h = dt / n;
            for (int i = 0; i < n; i++) {
                v += (-2f * z * w * v - w * w * (x - target)) * h;
                x += v * h;
            }
            if (!Float.isFinite(x) || !Float.isFinite(v)) { x = target; v = 0; }
        }
        void snap(float val) { x = target = val; v = 0; }
    }

    // 眼睛形态弹簧（两只眼各自）
    private final Spring morphL = new Spring(1f), morphR = new Spring(1f);
    private final Spring openL = new Spring(1f), openR = new Spring(1f);
    private final Spring sxL = new Spring(1f), sxR = new Spring(1f);
    private final Spring syL = new Spring(1f), syR = new Spring(1f);
    private final Spring rotL = new Spring(0f), rotR = new Spring(0f);
    // 全局叠加
    private final Spring lookX = new Spring(0f), lookY = new Spring(0f);
    private final Spring yaw = new Spring(0f), bodyRot = new Spring(0f);
    private final Spring gray = new Spring(0f), starMix = new Spring(0f);

    // 眼环插值缓存：每只眼 48 点，from→to 逐点形变
    private final PointF[] curL = new PointF[48], curR = new PointF[48];
    private final PointF[] fromL = new PointF[48], fromR = new PointF[48];
    private final PointF[] toL = new PointF[48], toR = new PointF[48];
    private int idxL = 0, idxR = 0;
    private final float[] cL = new float[2], cR = new float[2];
    private final float[] fcL = new float[2], fcR = new float[2];
    private final float[] tcL = new float[2], tcR = new float[2];

    // 眼环位置偏移（Grok 单位，相对球心）
    private final Spring eyeOffXL = new Spring(0f), eyeOffXR = new Spring(0f);
    private final Spring eyeOffYL = new Spring(0f), eyeOffYR = new Spring(0f);

    // ===== 欢迎时段表情动画（只驱动眼睛/表情，无道具）=====
    public static final int WELCOME_MORNING = 0, WELCOME_NOON = 1,
            WELCOME_EVENING = 2, WELCOME_LATE = 3;
    private boolean welcoming = false;
    private ValueAnimator welcomeAnim;
    private int welcomeSlot = WELCOME_MORNING;

    // ===== 状态机 =====
    private Expression expr = Expression.IDLE;
    private boolean active = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final java.util.Random rnd = new java.util.Random();
    private ValueAnimator loopAnim;
    private long lastFrameNs = 0;

    // 眨眼自愈：用时间戳兜底恢复睁眼。
    // 原因：眨眼的闭合/恢复原用 postDelayed，而 applyState(切表情) / stopAll(切对话 detach)
    // 会 removeCallbacksAndMessages(null) 清掉恢复回调，导致 openL/openR.target 卡在 0.08f
    // （眼睛眯成一条线不再睁开），只有重新 attach/切表情才恢复。改为每帧 tick 兜底后彻底自愈。
    private long blinkRestoreAtL = 0, blinkRestoreAtR = 0;  // 0=无待恢复；否则为恢复时刻(nanoTime)
    private float blinkBaseL = 1f, blinkBaseR = 1f;        // 恢复到的睁眼基准

    /** 各表情的真实睁眼基准。绝不能用 openL.target 当基准：退后台时 tick 停摆、blink 的
     *  postDelayed 仍在跑，上一次眯眼(0.08f)尚未恢复就被下一次 blink 当作 target 读走，
     *  基准被污染成 0.08f，回前台自愈时反而把眼睛复位成眯线——这是后台回来眯成一条线的根因。 */
    private static float openBaseFor(Expression e) {
        if (e == Expression.ERROR) return 0.9f;
        if (e == Expression.INTERRUPTED) return 0.7f;
        return 1f;
    }

    private static int[] poolFor(Expression e) {
        switch (e) {
            case IDLE:         return new int[]{0, 8, 3};
            case THINK:        return new int[]{8, 16, 14, 17, 5};
            case STREAM:       return new int[]{0, 15, 8};
            case TOOL:         return new int[]{7, 16, 11, 10};
            case IMAGE:        return new int[]{3, 21, 0};
            case DONE:         return new int[]{2, 8, 17, 19};
            case ERROR:        return new int[]{14, 5, 23};
            case INTERRUPTED:  return new int[]{13, 22, 4};
            default:           return new int[]{0};
        }
    }

    private static boolean blinkFor(Expression e) { return e != null; }

    public BlinkAvatar(Context context) { super(context); init(); }
    public BlinkAvatar(Context context, AttributeSet attrs) { super(context, attrs); init(); }

    private void init() {
        for (int k = 0; k < 48; k++) {
            curL[k] = new PointF(); curR[k] = new PointF();
            fromL[k] = new PointF(); fromR[k] = new PointF();
            toL[k] = new PointF(); toR[k] = new PointF();
        }
        setEyeGroup(0);
        setClickable(false);
    }

    private static float clamp(float v, float a, float b) { return v < a ? a : (v > b ? b : v); }
    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    // ==================== 眼环形变 ====================

    private void setEyeGroup(int g) {
        idxL = idxR = g;
        for (int k = 0; k < 48; k++) {
            fromL[k].set(GrokRings.RINGS[g][0][k][0], GrokRings.RINGS[g][0][k][1]);
            toL[k].set(fromL[k]);
            curL[k].set(fromL[k]);
            fromR[k].set(GrokRings.RINGS[g][1][k][0], GrokRings.RINGS[g][1][k][1]);
            toR[k].set(fromR[k]);
            curR[k].set(fromR[k]);
        }
        fcL[0] = tcL[0] = cL[0] = GrokRings.CENTROID[g][0][0];
        fcL[1] = tcL[1] = cL[1] = GrokRings.CENTROID[g][0][1];
        fcR[0] = tcR[0] = cR[0] = GrokRings.CENTROID[g][1][0];
        fcR[1] = tcR[1] = cR[1] = GrokRings.CENTROID[g][1][1];
        morphL.snap(1f); morphR.snap(1f);
    }

    private void morphTo(int g) {
        for (int k = 0; k < 48; k++) {
            fromL[k].set(curL[k]); fromR[k].set(curR[k]);
            toL[k].set(GrokRings.RINGS[g][0][k][0], GrokRings.RINGS[g][0][k][1]);
            toR[k].set(GrokRings.RINGS[g][1][k][0], GrokRings.RINGS[g][1][k][1]);
        }
        fcL[0] = cL[0]; fcL[1] = cL[1]; fcR[0] = cR[0]; fcR[1] = cR[1];
        tcL[0] = GrokRings.CENTROID[g][0][0]; tcL[1] = GrokRings.CENTROID[g][0][1];
        tcR[0] = GrokRings.CENTROID[g][1][0]; tcR[1] = GrokRings.CENTROID[g][1][1];
        idxL = idxR = g;
        morphL.snap(0f); morphL.target = 1f;
        morphR.snap(0f); morphR.target = 1f;
    }

    private void applyMorph() {
        float tl = morphL.x, tr = morphR.x;
        for (int k = 0; k < 48; k++) {
            curL[k].x = lerp(fromL[k].x, toL[k].x, tl);
            curL[k].y = lerp(fromL[k].y, toL[k].y, tl);
            curR[k].x = lerp(fromR[k].x, toR[k].x, tr);
            curR[k].y = lerp(fromR[k].y, toR[k].y, tr);
        }
        cL[0] = lerp(fcL[0], tcL[0], tl); cL[1] = lerp(fcL[1], tcL[1], tl);
        cR[0] = lerp(fcR[0], tcR[0], tr); cR[1] = lerp(fcR[1], tcR[1], tr);
    }

    // ==================== 状态切换 ====================

    public void setExpression(Expression e) {
        if (e == null) e = Expression.IDLE;
        if (welcoming) return;
        if (expr == e && active) return;
        expr = e;
        active = true;
        applyState(e, true);
        ensureLoop();
    }

    public void startBlink() { setExpression(Expression.STREAM); }
    public void stopBlink()  { setExpression(Expression.IDLE); }

    private void applyState(Expression e, boolean initial) {
        handler.removeCallbacksAndMessages(null);
        // 切换表情会重置眼睛 target=1f，同时清掉待恢复时间戳，避免 tick 用旧基准覆盖新状态
        blinkRestoreAtL = 0; blinkRestoreAtR = 0;

        int[] pool = poolFor(e);
        if (initial) {
            int g = pool[rnd.nextInt(pool.length)];
            setEyeGroup(g);
        } else {
            morphTo(pool[rnd.nextInt(pool.length)]);
        }

        openL.target = 1f; openR.target = 1f;
        sxL.target = 1f; sxR.target = 1f; syL.target = 1f; syR.target = 1f;
        rotL.target = 0f; rotR.target = 0f;
        eyeOffXL.target = eyeOffXR.target = 0f;
        eyeOffYL.target = eyeOffYR.target = 0f;
        gray.target = 0f; starMix.target = 0f;
        lookX.target = 0f; lookY.target = 0f;

        switch (e) {
            case THINK:
                bodyRot.target = 3f; yaw.target = 0.05f; lookY.target = -3f; break;
            case TOOL:
                bodyRot.target = -3f; lookY.target = -2f; break;
            case STREAM:
                bodyRot.target = 0f; break;
            case IMAGE:
                bodyRot.target = 2f; starMix.target = 1f;
                sxL.target = sxR.target = 1.06f; break;
            case DONE:
                bodyRot.target = -2f; break;
            case ERROR:
                gray.target = 1f; bodyRot.target = -2f; lookY.target = 3f;
                openL.target = 0.9f; openR.target = 0.9f; break;
            case INTERRUPTED:
                gray.target = 0.6f; bodyRot.target = -1f; lookY.target = 2f;
                openL.target = 0.7f; openR.target = 0.7f; break;
            case IDLE:
            default:
                bodyRot.target = 0f; yaw.target = 0f; break;
        }

        // 全程持续灵动：所有状态都无限轮换眼环 + 注视扫视 + 随机眨眼
        schedulePool(pool, e);
        scheduleGlance(e);
        if (blinkFor(e)) scheduleBlink(e);
    }

    private void schedulePool(int[] pool, Expression e) {
        handler.postDelayed(() -> {
            if (!active || welcoming || expr != e) return;
            morphTo(pool[rnd.nextInt(pool.length)]);
            schedulePool(pool, e);
        }, 1800 + rnd.nextInt(2200));
    }

    private void scheduleGlance(Expression e) {
        handler.postDelayed(() -> {
            if (!active || welcoming || expr != e) return;
            float amp = (e == Expression.IDLE) ? 9f : 5f;
            lookX.target = (rnd.nextFloat() * 2f - 1f) * amp;
            lookY.target = (rnd.nextFloat() * 2f - 1f) * 2.5f
                    + (e == Expression.THINK || e == Expression.TOOL ? -2f : 0f);
            yaw.target = (rnd.nextFloat() * 2f - 1f) * 0.16f;
            scheduleGlance(e);
        }, 1400 + rnd.nextInt(2600));
    }

    private void scheduleBlink(Expression e) {
        handler.postDelayed(() -> {
            if (!active || welcoming || expr != e) return;
            long now = System.nanoTime();
            // 用表情的睁眼基准，而非当前 target（后台停帧时 target 可能是未恢复的眯眼值）
            float eyeBase = openBaseFor(e);
            blinkBaseL = eyeBase; blinkBaseR = eyeBase;
            if (e == Expression.STREAM && rnd.nextBoolean()) {
                // 左眼先眨，右眼稍后眨；恢复交给 tick 的时间戳兜底，不再依赖 postDelayed
                openL.target = 0.08f;
                blinkRestoreAtL = now + 110_000_000L;
                handler.postDelayed(() -> {
                    if (!active || welcoming || expr != e) return;
                    openR.target = 0.08f;
                    blinkRestoreAtR = System.nanoTime() + 110_000_000L;
                }, 160);
            } else {
                openL.target = 0.08f; openR.target = 0.08f;
                long restore = now + 120_000_000L;
                blinkRestoreAtL = restore; blinkRestoreAtR = restore;
            }
            scheduleBlink(e);
        }, 2200 + rnd.nextInt(3800));
    }

    // ==================== 欢迎时段表情动画（只驱动眼睛/表情）====================

    public void playWelcome(int slot) {
        stopAll();
        welcomeSlot = slot;
        welcoming = true;
        active = true;
        expr = Expression.IDLE;
        handler.removeCallbacksAndMessages(null);

        openL.snap(1f); openR.snap(1f);
        lookX.snap(0f); lookY.snap(0f); yaw.snap(0f); bodyRot.snap(0f);
        gray.snap(0f); starMix.snap(0f);

        long dur = (slot == WELCOME_LATE) ? 2700L : 2000L;
        final ValueAnimator thisAnim = ValueAnimator.ofFloat(0f, 1f);
        welcomeAnim = thisAnim;
        thisAnim.setDuration(dur);
        thisAnim.setInterpolator(new LinearInterpolator());
        thisAnim.addUpdateListener(a -> {
            if (welcomeAnim != thisAnim) return;
            applyWelcomeFrame(slot, (float) a.getAnimatedValue());
        });
        thisAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (animation != welcomeAnim) return;
                welcoming = false; welcomeAnim = null;
                expr = null;
                setExpression(Expression.IDLE);
            }
        });
        thisAnim.start();
        ensureLoop();
    }

    public void stopWelcome() {
        if (!welcoming) return;
        ValueAnimator old = welcomeAnim; welcomeAnim = null;
        if (old != null) old.cancel();
        welcoming = false;
        expr = null; active = true;
        setExpression(Expression.IDLE);
    }

    private void applyWelcomeFrame(int slot, float p) {
        if (slot == WELCOME_LATE) {
            if (p < 0.62f) {
                // 困倦：眯线眼
                if (idxL != 13) setEyeGroup(13);
                openL.target = openR.target = 0.55f;
                lookY.target = 3f; bodyRot.target = -3f;
                gray.target = 0.15f; starMix.target = 0f;
            } else {
                // 瞬间惊醒：大眼
                if (idxL != 3) setEyeGroup(3);
                openL.snap(1f); openR.snap(1f);
                sxL.target = sxR.target = 1.14f;
                lookY.target = -2f; bodyRot.target = 2f;
                gray.target = 0f; starMix.target = 1f;
            }
            return;
        }
        // 早/中/晚：笑眼
        if (idxL != 2) setEyeGroup(2);
        openL.target = openR.target = 1f;
        lookY.target = -1f; bodyRot.target = slot == WELCOME_EVENING ? -2f : 2f;
        gray.target = 0f; starMix.target = 0f;
    }

    // ==================== 每帧：弹簧步进 ====================

    private void ensureLoop() {
        if (loopAnim != null) return;
        loopAnim = ValueAnimator.ofFloat(0f, 1f);
        loopAnim.setRepeatCount(ValueAnimator.INFINITE);
        loopAnim.setDuration(100000L);
        loopAnim.setInterpolator(new LinearInterpolator());
        loopAnim.addUpdateListener(a -> tick());
        loopAnim.start();
    }

    private void tick() {
        long now = System.nanoTime();
        long gapNs = lastFrameNs == 0 ? 0 : (now - lastFrameNs);
        float dt = lastFrameNs == 0 ? 1f / 60f : gapNs / 1e9f;
        lastFrameNs = now;

        // 退后台回来兜底：后台 Choreographer 停帧、tick 不跑，但 blink 的 postDelayed 仍可能
        // 把 target 设成眯眼值。停帧超过 1 秒说明刚从后台恢复，直接把眼睛复位到睁眼基准并
        // 清掉待恢复时间戳，杜绝"后台几分钟再进来眼睛眯成一条线"。
        if (gapNs > 1_000_000_000L) {
            float eyeBase = openBaseFor(expr);
            openL.snap(eyeBase); openR.snap(eyeBase);
            blinkRestoreAtL = 0; blinkRestoreAtR = 0;
        }

        dt = clamp(dt, 0.001f, 0.05f);

        // 眨眼自愈兜底：到恢复时刻就强制睁眼，且不依赖任何 handler 回调。
        // 即使 applyState/stopAll 清空了回调，只要动画循环在跑（attach 时 ensureLoop 必启），
        // 这里就一定能把眯眼状态复位，杜绝"眼睛眯成一条线不恢复"。
        if (blinkRestoreAtL != 0 && now >= blinkRestoreAtL) {
            openL.target = blinkBaseL; blinkRestoreAtL = 0;
        }
        if (blinkRestoreAtR != 0 && now >= blinkRestoreAtR) {
            openR.target = blinkBaseR; blinkRestoreAtR = 0;
        }

        morphL.step(11f, 0.82f, dt);
        morphR.step(11f, 0.82f, dt);
        openL.step(20f, 0.78f, dt); openR.step(20f, 0.78f, dt);
        sxL.step(12f, 0.85f, dt); sxR.step(12f, 0.85f, dt);
        syL.step(12f, 0.85f, dt); syR.step(12f, 0.85f, dt);
        rotL.step(10f, 0.85f, dt); rotR.step(10f, 0.85f, dt);
        lookX.step(4.5f, 0.9f, dt); lookY.step(4.5f, 0.9f, dt);
        yaw.step(3.4f, 0.92f, dt); bodyRot.step(5f, 0.88f, dt);
        gray.step(7f, 0.9f, dt); starMix.step(8f, 0.9f, dt);
        eyeOffXL.step(6f, 0.9f, dt); eyeOffXR.step(6f, 0.9f, dt);
        eyeOffYL.step(6f, 0.9f, dt); eyeOffYR.step(6f, 0.9f, dt);

        applyMorph();
        invalidate();
    }

    // ==================== 绘制 ====================

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        active = true;
        // 重新附着时先复位眼睛：detach 期间动画停摆，可能停在眨眼眯线状态，
        // 若不复位则重新显示时眼睛一直眯着（切对话回来才好的元凶之一）
        openL.snap(1f); openR.snap(1f);
        blinkRestoreAtL = 0; blinkRestoreAtR = 0;
        ensureLoop();
        if (!welcoming && expr != null) {
            int[] pool = poolFor(expr);
            schedulePool(pool, expr);
            scheduleGlance(expr);
            if (blinkFor(expr)) scheduleBlink(expr);
        }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        active = false;
        stopAll();
    }

    private void stopAll() {
        handler.removeCallbacksAndMessages(null);
        if (loopAnim != null) { loopAnim.cancel(); loopAnim = null; }
        lastFrameNs = 0;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cx = w / 2f, cy = h / 2f;
        float R = Math.min(w, h) / 2f;
        float scale = R / HEAD_C;

        canvas.save();

        // 球体：静止，轻微歪头（绕球心），灰态去饱和
        canvas.save();
        canvas.rotate(bodyRot.x, cx, cy);
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(1f - gray.x * 0.8f);
        paint.setColorFilter(new ColorMatrixColorFilter(cm));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx, cy, R, paint);
        paint.setColorFilter(null);
        canvas.restore();

        // 两只眼睛（球面投影）
        drawEye(canvas, cx, cy, scale, curL, cL, openL.x, sxL.x, syL.x, rotL.x,
                eyeOffXL.x, eyeOffYL.x, idxL);
        drawEye(canvas, cx, cy, scale, curR, cR, openR.x, sxR.x, syR.x, rotR.x,
                eyeOffXR.x, eyeOffYR.x, idxR);

        canvas.restore();
    }

    /** 球面投影绘制一只眼 */
    private void drawEye(Canvas canvas, float cx, float cy, float scale,
                         PointF[] pts, float[] cen, float open, float sx, float sy, float rot,
                         float offX, float offY, int group) {
        open = clamp(open, 0.02f, 2.4f);
        sy = clamp(sy * open, 0.02f, 2.4f);

        float halfH = EYE_HALF * sy + 2f;
        float ey = cen[1] + offY + lookY.x;
        ey = clamp(ey, -R_HEAD + halfH, R_HEAD - halfH);

        float hw = (float) Math.sqrt(Math.max(R_HEAD * R_HEAD - ey * ey, 144f));
        float ox = cen[0] + offX + lookX.x;
        float theta = clamp(ox / hw, -1.15f, 1.15f);
        float total = theta + yaw.x;
        float cn = (float) Math.cos(total);
        if (cn <= 0.04f) return;
        float ex = hw * (float) Math.sin(total) * 0.985f;
        float dyN = ey / 130f;
        float fy = (float) Math.sqrt(Math.max(0.02f, 1f - dyN * dyN * 0.22f));

        float ca = (float) Math.cos(rot * Math.PI / 180f);
        float sa = (float) Math.sin(rot * Math.PI / 180f);

        Path path = new Path();
        for (int k = 0; k < 48; k++) {
            float px = pts[k].x * sx * cn;
            float py = pts[k].y * sy * fy;
            float rx = px * ca - py * sa;
            float ry = px * sa + py * ca;
            float X = cx + (ex + rx) * scale;
            float Y = cy + (ey + ry) * scale;
            if (k == 0) path.moveTo(X, Y); else path.lineTo(X, Y);
        }
        path.close();

        // 眼睛恒为纯白：不随报错变灰、不随生图变金
        int alpha = (int) (255 * clamp(0.55f + 0.45f * cn, 0f, 1f));
        eyePaint.setStyle(Paint.Style.FILL);
        eyePaint.setARGB(alpha, 255, 255, 255);
        canvas.drawPath(path, eyePaint);

        if (starMix.x > 0.45f) {
            float hr = EYE_HALF * scale * sy * 0.32f;
            eyePaint.setARGB((int) ((starMix.x - 0.45f) * 1.8f * 255f), 255, 255, 255);
            canvas.drawCircle(cx + (ex - hr * 0.3f / scale) * scale, cy + (ey - hr * 0.3f / scale) * scale,
                    Math.max(1.5f, hr * 0.22f), eyePaint);
        }
    }
}
