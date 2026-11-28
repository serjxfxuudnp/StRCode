package top.yukonga.miuix.view.animation;

import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;

/**
 * Miuix 动效引擎（移植自 miuix-0.9.4 anim/ 模块）
 * - folmeSpring: 小米 FolME 弹簧模型（damping / response -> stiffness）
 * - accelerate / decelerate / sinOut / overshoot
 */
public final class MiuixEasing {

    private MiuixEasing() {
    }

    /**
     * FolME 弹簧：damping 阻尼系数，response 响应时间（秒）。
     * stiffness = (2π / response)^2，与 compose spring(dampingRatio, stiffness) 等价。
     */
    public static Interpolator folmeSpring(float damping, float response) {
        final float dampingRatio = damping;
        final float stiffness = (float) Math.pow((2.0 * Math.PI) / response, 2.0);
        return new Interpolator() {
            private final float d = dampingRatio;
            private final float w0 = (float) Math.sqrt(stiffness);
            private final float wn = w0 * (float) Math.sqrt(Math.max(0f, 1 - d * d));

            @Override
            public float getInterpolation(float progress) {
                float t = Math.min(progress, 1f) * 2.4f;
                float value;
                if (d < 1.0f) {
                    float omega = w0 * t;
                    value = 1.0f - (float) (Math.exp(-d * omega)
                            * (Math.cos(wn * t) + d * w0 / wn * Math.sin(wn * t)));
                } else {
                    value = 1.0f - (float) Math.exp(-w0 * t) * (1 + w0 * t);
                }
                if (value < 0f) value = 0f;
                if (value > 1.15f) value = 1.15f;
                return value;
            }
        };
    }

    /** 弹入：overshoot 弹性，tension 1.2，位移 0.88 -> 1.0 */
    public static Interpolator overshootSmall() {
        return new OvershootInterpolator(1.2f);
    }

    public static Interpolator overshoot(float tension) {
        return new OvershootInterpolator(tension);
    }

    /** 缓出（sinOut 风格） */
    public static Interpolator sinOut() {
        return new PathInterpolator(0.37f, 0f, 0.19f, 1f);
    }

    public static Interpolator accelerate() {
        return new PathInterpolator(0.4f, 0f, 1f, 1f);
    }

    public static Interpolator decelerate() {
        return new DecelerateInterpolator(1.2f);
    }

    public static Interpolator linear() {
        return new Interpolator() {
            @Override
            public float getInterpolation(float input) {
                return input;
            }
        };
    }
}