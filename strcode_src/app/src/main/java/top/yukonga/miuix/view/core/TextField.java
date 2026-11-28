package top.yukonga.miuix.view.core;

import android.content.Context;
import android.graphics.Color;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;

/**
 * Miuix TextField：圆角输入框（多行/单行、placeholder、无边框样式可选）。
 */
public class TextField extends Component {

    private EditText editText;
    private boolean dark = false;

    public TextField(Context context) {
        this(context, null);
    }

    public TextField(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public TextField(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    /**
     * 初始化输入框。
     * @param darkMode 深色主题
     * @param hint 占位文案
     * @param singleLine 单行（否则多行自适应）
     * @param containerColor 输入面板底色（透明则无背景）
     */
    public TextField init(boolean darkMode, CharSequence hint, boolean singleLine, int containerColor, int radiusDp) {
        this.dark = darkMode;
        editText = new EditText(getContext());
        editText.setHint(hint);
        editText.setTextSize(16);
        editText.setHintTextColor(darkMode ? 0x66FFFFFF : 0x33000000);
        editText.setTextColor(darkMode ? 0xE6FFFFFF : Color.BLACK);
        editText.setBackground(null);
        editText.setPadding(MiuixUtils.dp(getContext(), 14), MiuixUtils.dp(getContext(), 10),
                MiuixUtils.dp(getContext(), 14), MiuixUtils.dp(getContext(), 10));
        if (singleLine) {
            editText.setSingleLine(true);
            editText.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        } else {
            editText.setGravity(Gravity.TOP | Gravity.START);
            editText.setMinLines(1);
            editText.setMaxLines(8);
            editText.setVerticalScrollBarEnabled(true);
        }
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        addView(editText, lp);
        if (containerColor != Color.TRANSPARENT && containerColor != 0) {
            setMiuixBackgroundFlat(radiusDp, containerColor);
        }
        return this;
    }

    public TextField singleLine(boolean darkMode, CharSequence hint, int containerColor, int radiusDp) {
        return init(darkMode, hint, true, containerColor, radiusDp);
    }

    public Editable getText() {
        return editText == null ? null : editText.getText();
    }

    public String getTextString() {
        return editText == null ? "" : editText.getText().toString();
    }

    public void setText(CharSequence s) {
        if (editText != null) editText.setText(s);
    }

    public void setPasswordMode() {
        if (editText != null) editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    }

    public void addTextChangedListener(TextWatcher watcher) {
        if (editText != null) editText.addTextChangedListener(watcher);
    }

    public void requestInputFocus() {
        if (editText != null) editText.requestFocus();
    }

    public EditText getEditText() {
        return editText;
    }

    public void setMiuixText(int color, float sizeSp) {
        if (editText != null) {
            editText.setTextColor(color);
            editText.setTextSize(sizeSp);
        }
    }
}
