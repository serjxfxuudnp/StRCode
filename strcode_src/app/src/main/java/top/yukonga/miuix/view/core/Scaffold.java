package top.yukonga.miuix.view.core;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/**
 * Miuix Scaffold：应用骨架（内容区 + 顶部栏 + 底部导航槽位）。
 */
public class Scaffold extends Component {

    private View topBar;
    private View navBar;
    private FrameLayout contentContainer;

    public Scaffold(Context context) {
        this(context, null);
    }

    public Scaffold(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Scaffold(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public Scaffold init(boolean dark) {
        setMiuixBackgroundFlat(0, dark ? 0xFF242424 : 0xFFFFFFFF);
        contentContainer = new FrameLayout(getContext());
        LayoutParams clp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        addView(contentContainer, clp);
        return this;
    }

    public Scaffold setTopBar(View topBar) {
        if (this.topBar != null) removeView(this.topBar);
        this.topBar = topBar;
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP);
        addView(topBar, lp);
        topBar.bringToFront();
        return this;
    }

    public Scaffold setBottomBar(View navBar) {
        if (this.navBar != null) removeView(this.navBar);
        this.navBar = navBar;
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        addView(navBar, lp);
        navBar.bringToFront();
        return this;
    }

    public Scaffold setContent(View content) {
        contentContainer.removeAllViews();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        contentContainer.addView(content, lp);
        return this;
    }

    public FrameLayout getContentContainer() {
        return contentContainer;
    }
}
