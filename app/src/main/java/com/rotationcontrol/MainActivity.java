package com.rotationcontrol;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    static final String PREFS = "rotation_control";
    static final String KEY_ENABLED = "enabled";
    private TextView status;
    private Button toggle;
    private SharedPreferences prefs;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        buildUi();
        refresh();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 20);
        }
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(28, 36, 28, 24);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(0xFFF4F5F7);

        TextView title = new TextView(this);
        title.setText("RotationControl");
        title.setTextSize(27);
        title.setTextColor(0xFF17191C);
        root.addView(title, matchWrap());

        TextView description = new TextView(this);
        description.setText("Показывает небольшую кнопку поворота только тогда, когда телефон находится вверх ногами. Нажатие поворачивает экран на 180°.");
        description.setTextSize(16);
        description.setTextColor(0xFF42464D);
        description.setPadding(0, 18, 0, 24);
        root.addView(description, matchWrap());

        status = new TextView(this);
        status.setTextSize(16);
        status.setTextColor(0xFF202329);
        status.setPadding(0, 8, 0, 18);
        root.addView(status, matchWrap());

        toggle = new Button(this);
        toggle.setText("Включить");
        toggle.setOnClickListener(v -> onToggle());
        root.addView(toggle, matchWrap());

        Button overlayPermission = new Button(this);
        overlayPermission.setText("Разрешить отображение поверх окон");
        overlayPermission.setOnClickListener(v -> {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
            startActivity(i);
        });
        root.addView(overlayPermission, matchWrap());

        Button writePermission = new Button(this);
        writePermission.setText("Разрешить изменение системных настроек");
        writePermission.setOnClickListener(v -> {
            Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName()));
            startActivity(i);
        });
        root.addView(writePermission, matchWrap());

        TextView note = new TextView(this);
        note.setText("Автоповорот Android приложение не отключает и не изменяет. Кнопка не появляется при обычном повороте влево или вправо. Для ручного поворота на 180° автоповорот должен быть выключен в быстрых настройках.");
        note.setTextSize(13);
        note.setTextColor(0xFF656B73);
        note.setPadding(0, 24, 0, 0);
        root.addView(note, matchWrap());
        setContentView(root);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(-1, -2);
    }

    private void onToggle() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            return;
        }
        if (!Settings.System.canWrite(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName())));
            return;
        }
        boolean enable = !prefs.getBoolean(KEY_ENABLED, false);
        prefs.edit().putBoolean(KEY_ENABLED, enable).apply();
        Intent service = new Intent(this, RotationService.class);
        if (enable) {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service); else startService(service);
        } else {
            stopService(service);
        }
        refresh();
    }

    @Override protected void onResume() {
        super.onResume();
        if (prefs != null) refresh();
    }

    private void refresh() {
        boolean enabled = prefs.getBoolean(KEY_ENABLED, false);
        boolean overlay = Settings.canDrawOverlays(this);
        boolean write = Settings.System.canWrite(this);
        status.setText("Состояние: " + (enabled ? "включено" : "выключено")
                + "\nОтображение поверх окон: " + (overlay ? "разрешено" : "не разрешено")
                + "\nИзменение системных настроек: " + (write ? "разрешено" : "не разрешено"));
        toggle.setText(enabled ? "Выключить" : "Включить");
    }
}
