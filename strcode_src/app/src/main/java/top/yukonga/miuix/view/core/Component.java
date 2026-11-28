package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/**
 * Component(Surface)：Miuix 基础容器。
 * 圆角矩形背景 + 可选描边 + 可选按压反馈，作为所有卡片/面板类组件的基座。
 */
public class Component extends FrameLayout {

    private int radiusDp = 16;
    
    private int bgColor = Color.TRANSPARENT;
    private boolean enablePress = false;
    
    private int pressOverlay = 0x14000000;

    public Component(Context context) {
        this(context, null);
    }

    public Component(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Component(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /** 设置圆角 + 纯色背景 + 可选按压反馈 */
    public Component setMiuixBackground(int radiusDp,  int color, boolean enablePress) {
        this.radiusDp = radiusDp;
        this.bgColor = color;
        this.enablePress = enablePress;
        this.pressOverlay = MiuixUtils.pressMask(color, MiuixUtils.isDarkColor(color));
        applyBackground();
        return this;
    }

    /** 设置圆角 + 纯色背景 + 自定义按压叠加色 */
    public Component setMiuixBackground(int radiusDp,  int color,  int pressOverlay) {
        this.radiusDp = radiusDp;
        this.bgColor = color;
        this.enablePress = true;
        this.pressOverlay = pressOverlay;
        applyBackground();
        return this;
    }

    /** 圆角背景，无按压（用于面板/弹窗） */
    public Component setMiuixBackgroundFlat(int radiusDp,  int color) {
        this.radiusDp = radiusDp;
        this.bgColor = color;
        this.enablePress = false;
        applyBackground();
        return this;
    }

    public int getMiuixRadiusDp() {
        return radiusDp;
    }

    
    public int getMiuixBgColor() {
        return bgColor;
    }

    private void applyBackground() {
        if (enablePress) {
            setBackground(MiuixUtils.ripple(getContext(), radiusDp, bgColor, pressOverlay));
        } else {
            setBackground(MiuixUtils.rounded(getContext(), radiusDp, bgColor));
        }
    }
}