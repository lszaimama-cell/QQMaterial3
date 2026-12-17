package io.github.qqmaterial3;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Settings page opened from QQ's Settings page or the module's launcher icon. */
public class SettingsActivity extends Activity {
    private static final String PREFS = "qqm3_settings";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int pad = dp(20);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("QQ Material3");
        title.setTextSize(26f);
        title.setGravity(Gravity.START);
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView hint = new TextView(this);
        hint.setText("修改后重启 QQ 生效喵。");
        hint.setTextSize(14f);
        hint.setPadding(0, dp(8), 0, dp(16));
        root.addView(hint);

        addSwitch(root, "莫奈配色", "monet", "monet", true,
                "使用系统动态色重映射 QQ 的颜色与背景喵");
        addSwitch(root, "页面切换淡入淡出", "page_fade", "page_fade", true,
                "切换底部标签页时旧页淡出、新页淡入喵");
        addSwitch(root, "发送按钮主色胶囊", "send_button", "send_button", true,
                "把聊天界面的“发送”文字按钮染成莫奈主色胶囊喵");

        setContentView(scroll);
    }

    private void addSwitch(LinearLayout root, String label, String viewTag, final String key,
                           boolean defaultValue, String description) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));

        TextView title = new TextView(this);
        title.setText(label);
        title.setTextSize(17f);
        row.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Switch sw = new Switch(this);
        sw.setTag(viewTag);
        sw.setText(description);
        sw.setTextSize(13f);
        sw.setPadding(0, dp(4), 0, 0);
        sw.setChecked(getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(key, defaultValue));
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putBoolean(key, isChecked).apply();
            Toast.makeText(this, "已保存，重启 QQ 后生效", Toast.LENGTH_SHORT).show();
        });
        row.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(row);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
