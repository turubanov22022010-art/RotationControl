package com.rotationcontrol;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

public class RotationService extends Service implements SensorEventListener {
    private static final String CHANNEL = "rotation_monitor";
    private static final int NOTIFICATION_ID = 41;
    private static final long SHOW_DELAY_MS = 450L;
    private static final float POSITION_THRESHOLD = 7.0f;

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private WindowManager windowManager;
    private RotationSuggestionView suggestion;
    private boolean suggestionVisible;
    private long upsideDownSince;
    private boolean upsideDown;
    private boolean removingSuggestion;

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

        // Only accept portrait upside-down; reject landscape and near-flat positions.
        boolean candidate = y < -POSITION_THRESHOLD
                && Math.abs(x) < 4.5f && Math.abs(z) < 6.5f;
        long now = System.currentTimeMillis();

        if (candidate) {
            if (!upsideDown) upsideDownSince = now;
            upsideDown = true;
        } else {
            upsideDown = false;
            upsideDownSince = 0;
        }

        // Do not change Android auto-rotate. Offer a manual 180-degree action only
        // while auto-rotate is disabled and the screen is not already upside-down.
        boolean autoRotate = Settings.System.getInt(getContentResolver(),
                Settings.System.ACCELEROMETER_ROTATION, 1) != 0;
        int userRotation = Settings.System.getInt(getContentResolver(),
                Settings.System.USER_ROTATION, 0);

        boolean shouldShow = upsideDown && !autoRotate && userRotation != 2
                && now - upsideDownSince >= SHOW_DELAY_MS;
        if (shouldShow) showSuggestion(); else hideSuggestion();
    }

    private void showSuggestion() {
        if (suggestionVisible || removingSuggestion || !Settings.canDrawOverlays(this)) return;

        suggestion = new RotationSuggestionView(this);
        suggestion.setOnClickListener(v -> {
            if (Settings.System.canWrite(this)) {
                Settings.System.putInt(getContentResolver(), Settings.System.USER_ROTATION, 2);
            }
            hideSuggestion();
        });

        // Match the reference screenshot: 56dp circular control, 12dp from
        // the left and bottom edges (the same lower-left position as Realme UI).
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                dp(56), dp(56),
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.BOTTOM | Gravity.LEFT;
        params.x = dp(12);
        params.y = dp(12);

        try {
            windowManager.addView(suggestion, params);
            suggestionVisible = true;
            suggestion.setAlpha(0f);
            suggestion.setScaleX(0.82f);
            suggestion.setScaleY(0.82f);
            suggestion.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(180L).start();
        } catch (RuntimeException ignored) {
            suggestion = null;
            suggestionVisible = false;
        }
    }

    private void hideSuggestion() {
        if (!suggestionVisible || suggestion == null || removingSuggestion
                || windowManager == null) return;

        removingSuggestion = true;
        RotationSuggestionView view = suggestion;
        view.animate().alpha(0f).scaleX(0.82f).scaleY(0.82f)
                .setDuration(140L)
                .withEndAction(() -> {
                    try {
                        windowManager.removeView(view);
                    } catch (RuntimeException ignored) { }
                    if (suggestion == view) suggestion = null;
                    suggestionVisible = false;
                    removingSuggestion = false;
                }).start();
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    /**
     * A locally drawn copy of the Realme rotation hint from the reference image.
     * It intentionally stays independent from Android's private SystemUI view.
     */
    private class RotationSuggestionView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density = getResources().getDisplayMetrics().density;

        RotationSuggestionView(android.content.Context context) {
            super(context);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            setContentDescription("Повернуть экран на 180 градусов");
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float radius = 27.5f * density;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xE6090909);
            canvas.drawCircle(cx, cy, radius, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1f * density);
            paint.setColor(0xFF353535);
            canvas.drawCircle(cx, cy, radius, paint);

            // Central phone/display outline.
            float halfW = 9.5f * density;
            float halfH = 6.5f * density;
            RectF screen = new RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH);
            paint.setStrokeWidth(2.2f * density);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            canvas.drawRoundRect(screen, 1.8f * density, 1.8f * density, paint);

            // Curved rotation arrows above and below the display.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.1f * density);
            paint.setStrokeCap(Paint.Cap.ROUND);
            RectF topArc = new RectF(cx - 10.5f * density, cy - 15.5f * density,
                    cx + 10.5f * density, cy - 8.5f * density);
            canvas.drawArc(topArc, 205f, 130f, false, paint);
            Path topArrow = new Path();
            topArrow.moveTo(cx - 7.5f * density, cy - 15.0f * density);
            topArrow.lineTo(cx - 11.0f * density, cy - 14.0f * density);
            topArrow.lineTo(cx - 9.0f * density, cy - 11.0f * density);
            canvas.drawPath(topArrow, paint);

            RectF bottomArc = new RectF(cx - 10.5f * density, cy + 8.5f * density,
                    cx + 10.5f * density, cy + 15.5f * density);
            canvas.drawArc(bottomArc, 25f, 130f, false, paint);
            Path bottomArrow = new Path();
            bottomArrow.moveTo(cx + 7.5f * density, cy + 15.0f * density);
            bottomArrow.lineTo(cx + 11.0f * density, cy + 14.0f * density);
            bottomArrow.lineTo(cx + 9.0f * density, cy + 11.0f * density);
            canvas.drawPath(bottomArrow, paint);
        }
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
        if (suggestion != null && windowManager != null) {
            try {
                suggestion.animate().cancel();
                windowManager.removeView(suggestion);
            } catch (RuntimeException ignored) { }
        }
        suggestion = null;
        suggestionVisible = false;
        removingSuggestion = false;
        if (sensorManager != null) sensorManager.unregisterListener(this);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
