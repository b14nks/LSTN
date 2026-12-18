package local.lstn;

import android.hardware.*;
import android.os.*;

final class SleepMotion implements SensorEventListener {
  final Player p;
  final SensorManager sensors;
  final Sensor sensor;
  boolean listening;
  long hit;

  SleepMotion(Player p) {
    this.p = p;
    sensors = p.getSystemService(SensorManager.class);
    sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
  }

  void listen(boolean active) {
    if (active == listening) return;
    if (active && sensor != null)
      listening = sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
    else {
      sensors.unregisterListener(this);
      listening = false;
      hit = 0;
    }
  }

  public void onAccuracyChanged(Sensor s, int a) {}

  public void onSensorChanged(SensorEvent e) {
    float[] v = e.values;
    int threshold = p.prefs.getInt("shakeThreshold", 23);
    if (!listening || v[0] * v[0] + v[1] * v[1] + v[2] * v[2] < threshold * threshold) return;
    long now = SystemClock.elapsedRealtime();
    if (now - hit < 150) return;
    if (hit != 0 && now - hit < 950) {
      listen(false);
      boolean resume = p.grace > now;
      if (resume) {
        p.grace = 0;
        if(!p.fixed())p.book.pausedAt = 0;
      }
      p.setSleep(10);
      if (resume) p.play();
      p.toast("Sleep extended by 10 minutes");
    } else hit = now;
  }
}
