package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;

/**
 * Miuix SearchBar：圆角搜索框（搜索图标 + 输入 + 清除按钮）。
 */
public class SearchBar extends Component {

    private EditText edit;
    private ImageView searchIcon;
    private ImageView clearIcon;
    private boolean dark = false;
    private CharSequence hint = "";

    public SearchBar(Context context) {
        this(context, null);
    }

    public SearchBar(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public SearchBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /** icon: 搜索图标 drawable */
    public SearchBar init(boolean darkMode, Drawable iconDrawable, Drawable clearIconDrawable) {
        this.dark = darkMode;
        setMiuixBackgroundFlat(25, dark ? 0xFF3A3A3A : 0xFFF0F0F0);

        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(10), 0);
        LayoutParams rp = new LayoutParams(LayoutParams.MATCH_PARENT, dp(46));
        addView(row, rp);

        searchIcon = new ImageView(getContext());
        searchIcon.setImageDrawable(iconDrawable);
        searchIcon.setColorFilter(dark ? 0x99FFFFFF : 0x66000000);
        row.addView(searchIcon, new LinearLayout.LayoutParams(dp(22), dp(22)));

        edit = new EditText(getContext());
        edit.setBackground(null);
        edit.setTextSize(16);
        edit.setTextColor(dark ? 0xE6FFFFFF : Color.BLACK);
        edit.setHintTextColor(dark ? 0x66FFFFFF : 0x33000000);
        edit.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        edit.setSingleLine(true);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        ep.leftMargin = dp(8);
        edit.setLayoutParams(ep);
        row.addView(edit, ep);

        clearIcon = new ImageView(getContext());
        clearIcon.setImageDrawable(clearIconDrawable);
        clearIcon.setColorFilter(dark ? 0x99FFFFFF : 0x66000000);
        clearIcon.setVisibility(View.GONE);
        clearIcon.setPadding(dp(6), dp(6), dp(6), dp(6));
        clearIcon.setOnClickListener(v -> {
            edit.setText("");
            edit.requestFocus();
        });
        row.addView(clearIcon, new LinearLayout.LayoutParams(dp(32), dp(32)));

        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                clearIcon.setVisibility(s.length() > 0 ? VISIBLE : GONE);
                if (listener != null) listener.onQueryChange(s.toString());
            }
        });
        return this;
    }

    public interface OnQueryChangeListener {
        void onQueryChange(String query);
    }

    private OnQueryChangeListener listener;

    public void setOnQueryChangeListener(OnQueryChangeListener l) {
        this.listener = l;
    }

    public void setText(CharSequence s) {
        edit.setText(s);
        edit.setSelection(s.length());
    }

    public String getQuery() {
        return edit.getText().toString();
    }

    public EditText getEditText() {
        return edit;
    }

    private int dp(float v) {
        return MiuixUtils.dp(getContext(), v);
    }
}
