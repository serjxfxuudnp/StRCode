package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.ScrollView;

/**
 * Miuix PullToRefresh：下拉刷新容器（顶部旋转指示 + 回弹）。
 */
public class PullToRefresh extends FrameLayout {

    public interface OnRefreshListener {
        void onRefresh();
    }

    private ScrollView scrollView;
    private PullIndicator indicator;
    private OnRefreshListener refreshListener;
    private boolean refreshing = false;
    private float startY = 0;
    private float drag = 0f;

    public PullToRefresh(Context context) {
        this(context, null);
    }

    public PullToRefresh(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public PullToRefresh(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public PullToRefresh init(boolean dark) {
        indicator = new PullIndicator(getContext());
        indicator.setVisible(false);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        ilp.topMargin = MiuixUtils.dp(getContext(), -40);
        addView(indicator, ilp);
        indicator.bringToFront();
        return this;
    }

    public void setContent(ScrollView sv, OnRefreshListener l) {
        this.scrollView = sv;
        this.refreshListener = l;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        addView(sv, lp);
        if (indicator != null) indicator.bringToFront();
    }

    public void setRefreshing(boolean r) {
        refreshing = r;
        indicator.setVisible(r);
        if (r) {
            indicator.onProgress(this.overs, true);
        } else {
            indicator.reset();
            float dy = MiuixUtils.dpF(getContext(), -40);
            this.scrollView.animate().translationY(dy).setDuration(0).start();
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (refreshing) return false;
        if (ev.getAction() == MotionEvent.ACTION_DOWN) {
            startY = ev.getRawY();
            overs = 0f;
        }
        boolean atTop = scrollView != null && scrollView.getScrollY() <= 0;
        if (ev.getAction() == MotionEvent.ACTION_MOVE && atTop) {
            float dy = ev.getRawY() - startY;
            if (dy > 0 && scrollView.getScrollY() == 0) {
                overs = dy * 0.45f;
                indicator.setVisible(overs > 0);
                indicator.onProgress(overs, false);
                scrollView.setTranslationY(overs);
                if (overs > 20) return true;
            }
        }
        return super.onInterceptTouchEvent(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_UP || ev.getAction() == MotionEvent.ACTION_CANCEL) {
            if (overs > MiuixUtils.dpF(getContext(), 50)) {
                refreshing = true;
                indicator.setVisible(true);
                indicator.onProgress(MiuixUtils.dpF(getContext(), 60), true);
                scrollView.animate().translationY(MiuixUtils.dp(getContext(), 60)).setDuration(220).start();
                if (refreshListener != null) {
                    refreshListener.onRefresh();
                }
            } else {
                scrollView.animate().translationY(0).setDuration(180).start();
                indicator.reset();
            }
            overs = 0f;
            return true;
        }
        return super.onTouchEvent(ev);
    }

    private float overs = 0f;
}
