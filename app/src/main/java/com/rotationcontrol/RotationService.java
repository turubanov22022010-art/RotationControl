package com.rotationcontrol;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;

public class RotationService extends Service implements SensorEventListener {
    private static final String CHANNEL = "rotation_monitor";
    private static final int NOTIFICATION_ID = 41;
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private long lastChangeAt;
    private int currentRotation = -1;
    private boolean changedSystemSetting;

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        Notification notification = builder.setSmallIcon(android.R.drawable.ic_menu_rotate)
                .setContentTitle("RotationControl работает")
                .setContentText("Отслеживается положение телефона")
                .setOngoing(true).build();
        startForeground(NOTIFICATION_ID, notification);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        SharedPreferences prefs = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
        if (!prefs.getBoolean(MainActivity.KEY_ENABLED, false) || !Settings.System.canWrite(this)) {
            stopSelf(); return START_NOT_STICKY;
        }
        try {
            if (!prefs.contains("previous_accel_rotation")) {
                int old = Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 1);
                prefs.edit().putInt("previous_accel_rotation", old).apply();
            }
            Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            changedSystemSetting = true;
        } catch (Exception e) { stopSelf(); return START_NOT_STICKY; }

        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accelerometer == null) { stopSelf(); return START_NOT_STICKY; }
        sensorManager.unregisterListener(this);
        sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        return START_STICKY;
    }

    @Override public void onSensorChanged(SensorEvent event) {
        float x = event.values[0], y = event.values[1];
        int next = -1;
        if (Math.abs(y) > Math.abs(x) && Math.abs(y) > 7.0f) next = y < 0 ? 0 : 2;
        else if (Math.abs(x) > 7.0f) next = x < 0 ? 1 : 3;
        if (next < 0 || next == currentRotation) return;
        long now = System.currentTimeMillis();
        if (now - lastChangeAt < 450) return;
        if (Math.abs(x) < 5.5f && Math.abs(y) < 5.5f) return;
        try {
            if (Settings.System.putInt(getContentResolver(), Settings.System.USER_ROTATION, next)) {
                currentRotation = next;
                lastChangeAt = now;
            }
        } catch (SecurityException ignored) { stopSelf(); }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "Контроль ориентации", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Постоянная работа датчика ориентации");
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(channel);
        }
    }

    @Override public void onDestroy() {
        if (sensorManager != null) sensorManager.unregisterListener(this);
        SharedPreferences prefs = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
        if (changedSystemSetting && Settings.System.canWrite(this)) {
            int previous = prefs.getInt("previous_accel_rotation", 1);
            Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, previous);
            prefs.edit().remove("previous_accel_rotation").apply();
        }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
