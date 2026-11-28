package top.yukonga.miuix.view.core;

import android.graphics.drawable.Drawable;

/**
 * Miuix MenuItem：菜单项数据（标题/图标/危险/点击回调）。
 */
public class MenuItem {

    private CharSequence title;
    private Drawable icon;
    private boolean dangerous = false;
    private Runnable onClick;
    private Object tag;

    public MenuItem(CharSequence title) {
        this.title = title;
    }

    public MenuItem title(CharSequence t) {
        this.title = t;
        return this;
    }

    public MenuItem icon(Drawable d) {
        this.icon = d;
        return this;
    }

    public MenuItem dangerous(boolean d) {
        this.dangerous = d;
        return this;
    }

    public MenuItem onClick(Runnable r) {
        this.onClick = r;
        return this;
    }

    public CharSequence getTitle() {
        return title;
    }

    public Drawable getIcon() {
        return icon;
    }

    public boolean isDangerous() {
        return dangerous;
    }

    public Runnable getOnClick() {
        return onClick;
    }

    public Object getTag() {
        return tag;
    }

    public MenuItem tag(Object t) {
        this.tag = t;
        return this;
    }
}
