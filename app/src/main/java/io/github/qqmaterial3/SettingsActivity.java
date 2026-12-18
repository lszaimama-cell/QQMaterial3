package io.github.qqmaterial3;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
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
        addSwitch(root, "自定义主色", "custom_color", "custom_color_enabled", false,
                "关闭时跟随壁纸莫奈色；开启后使用下面选择/输入的主色喵");
        addColorPicker(root);

        setContentView(scroll);
    }

    private Switch addSwitch(LinearLayout root, String label, String viewTag, final String key,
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
        return sw;
    }

    private void addColorPicker(LinearLayout root) {
        final android.content.SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        final Switch[] customSwitch = new Switch[1];

        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(0, dp(10), 0, dp(10));

        TextView title = new TextView(this);
        title.setText("主色选择（开启上面的自定义主色后生效喵）");
        title.setTextSize(17f);
        section.addView(title);

        TextView hint = new TextView(this);
        hint.setText("点色块或用 #RRGGBB 输入自定义主色；关闭自定义开关时仍然跟随壁纸莫奈色喵。");
        hint.setTextSize(13f);
        hint.setPadding(0, dp(4), 0, dp(8));
        section.addView(hint);

        final String[] presets = {
                "#6750A4", "#0061A4", "#006E1C", "#8E4585",
                "#B3261E", "#F57C00", "#00897B", "#5D4037"
        };
        final EditText hex = new EditText(this);
        hex.setHint("#6750A4");
        hex.setSingleLine(true);
        hex.setText(String.format("#%06X", prefs.getInt("custom_color", 0xFF6750A4) & 0xFFFFFF));

        for (int rowIndex = 0; rowIndex < 2; rowIndex++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 4; col++) {
                final String value = presets[rowIndex * 4 + col];
                TextView swatch = new TextView(this);
                swatch.setText("");
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.OVAL);
                bg.setColor(Color.parseColor(value));
                swatch.setBackground(bg);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(42), dp(42));
                lp.setMargins(dp(8), dp(8), dp(8), dp(8));
                swatch.setLayoutParams(lp);
                swatch.setClickable(true);
                swatch.setOnClickListener(v -> {
                    hex.setText(value);
                    saveCustomColor(Color.parseColor(value), hex);
                });
                row.addView(swatch);
            }
            section.addView(row);
        }

        hex.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        section.addView(hex);

        Button apply = new Button(this);
        apply.setText("应用自定义主色");
        apply.setOnClickListener(v -> {
            String text = hex.getText().toString().trim();
            if (!text.startsWith("#")) {
                text = "#" + text;
            }
            if (!text.matches("#[0-9a-fA-F]{6}")) {
                Toast.makeText(this, "颜色格式要像 #6750A4 这样喵", Toast.LENGTH_SHORT).show();
                return;
            }
            saveCustomColor(Color.parseColor(text), hex);
        });
        section.addView(apply);

        root.addView(section);
    }

    private void saveCustomColor(int color, EditText hex) {
        android.content.SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        prefs.edit()
                .putInt("custom_color", color | 0xFF000000)
                .putBoolean("custom_color_enabled", true)
                .apply();
        hex.setText(String.format("#%06X", color & 0xFFFFFF));
        Toast.makeText(this, "主色已保存并开启，重启 QQ 后生效喵", Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
