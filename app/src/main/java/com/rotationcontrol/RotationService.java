package com.rotationcontrol;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.View;
import android.widget.TextView;
import android.graphics.drawable.GradientDrawable;

public class RotationService extends Service implements SensorEventListener {
    private static final String CHANNEL = "rotation_monitor";
    private static final int NOTIFICATION_ID = 41;
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private WindowManager windowManager;
    private TextView suggestion;
    private boolean suggestionVisible;
    private long upsideDownSince;
    private boolean upsideDown;

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        Notification notification = builder.setSmallIcon(android.R.drawable.ic_menu_rotate)
                .setContentTitle("RotationControl работает")
                .setContentText("Ожидание положения телефона вверх ногами")
                .setOngoing(true).build();
        startForeground(NOTIFICATION_ID, notification);

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
                .getBoolean(MainActivity.KEY_ENABLED, false)
                || !Settings.canDrawOverlays(this) || !Settings.System.canWrite(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override public void onSensorChanged(SensorEvent event) {
        float x = event.values[0];
        float y = event.values[1];
        float z = event.values[2];

        // Strict portrait-upside-down gate: reject landscape and near-flat positions.
        boolean candidate = y < -7.0f && Math.abs(x) < 4.5f && Math.abs(z) < 6.5f;
        long now = System.currentTimeMillis();

        if (candidate) {
            if (!upsideDown) upsideDownSince = now;
            upsideDown = true;
        } else {
            upsideDown = false;
            upsideDownSince = 0;
        }

        boolean autoRotate;
        int userRotation;
        try {
            autoRotate = Settings.System.getInt(getContentResolver(),
                    Settings.System.ACCELEROMETER_ROTATION, 1) != 0;
            userRotation = Settings.System.getInt(getContentResolver(),
                    Settings.System.USER_ROTATION, 0);
        } catch (Settings.SettingNotFoundException e) {
            hideSuggestion();
            return;
        }

        // Do not interfere with Android auto-rotate. Offer a manual action only when locked.
        boolean shouldShow = upsideDown && !autoRotate && userRotation != 2
                && now - upsideDownSince >= 450;
        if (shouldShow) showSuggestion(); else hideSuggestion();
    }

    private void showSuggestion() {
        if (suggestionVisible || !Settings.canDrawOverlays(this)) return;
        suggestion = new TextView(this);
        suggestion.setText("↻   Повернуть");
        suggestion.setTextColor(Color.WHITE);
        suggestion.setTextSize(14);
        suggestion.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        suggestion.setPadding(dp(16), dp(11), dp(16), dp(11));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xEE303238);
        bg.setCornerRadius(dp(28));
        suggestion.setBackground(bg);
        suggestion.setElevation(dp(8));
        suggestion.setOnClickListener(v -> {
            if (Settings.System.canWrite(this)) {
                // Android's USER_ROTATION value 2 means 180 degrees.
                Settings.System.putInt(getContentResolver(), Settings.System.USER_ROTATION, 2);
            }
            hideSuggestion();
        });

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = dp(72);
        try {
            windowManager.addView(suggestion, params);
            suggestionVisible = true;
        } catch (RuntimeException ignored) {
            suggestion = null;
            suggestionVisible = false;
        }
    }

    private void hideSuggestion() {
        if (!suggestionVisible || suggestion == null || windowManager == null) return;
        try {
            windowManager.removeView(suggestion);
        } catch (RuntimeException ignored) { }
        suggestion = null;
        suggestionVisible = false;
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL,
                    "Контроль положения телефона", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Работает только для определения положения вверх ногами");
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                    .createNotificationChannel(channel);
        }
    }

    @Override public void onDestroy() {
        hideSuggestion();
        if (sensorManager != null) sensorManager.unregisterListener(this);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
