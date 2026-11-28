package top.yukonga.miuix.view.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Miuix Menu：菜单项列表容器。
 */
public class Menu {

    private final List<MenuItem> items = new ArrayList<>();

    public Menu() {
    }

    public MenuItem add(CharSequence title) {
        MenuItem item = new MenuItem(title);
        items.add(item);
        return item;
    }

    public MenuItem add(MenuItem item) {
        items.add(item);
        return item;
    }

    public List<MenuItem> getItems() {
        return items;
    }

    public int size() {
        return items.size();
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }

    public void clear() {
        items.clear();
    }
}
