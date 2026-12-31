package com.prezzicarburante.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONObject;

/** Il telefono si collega al Bluetooth dell'auto: la guida parte da sola. Si scollega: si ferma. */
public class AutoReceiver extends BroadcastReceiver {
    @Override
    @SuppressWarnings({"deprecation", "MissingPermission"})
    public void onReceive(Context c, Intent i) {
        String az = String.valueOf(i.getAction());
        JSONObject p = Dati.profilo(c);
        if (p.optString("alim").isEmpty() || !p.optBoolean("avvioAuto", true) || !Pagamenti.attivo(c)) return;
        if (Build.VERSION.SDK_INT >= 31 && c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return;
        BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (d == null) return;
        String scelto = p.optString("dispositivo", "");
        boolean auto;
        if (!scelto.isEmpty()) {
            auto = scelto.equals(d.getAddress());
        } else {
            BluetoothClass k = d.getBluetoothClass();
            int t = k == null ? 0 : k.getDeviceClass();
            auto = t == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO || t == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE;
        }
        if (!auto) return;
        if (az.equals(BluetoothDevice.ACTION_ACL_DISCONNECTED)) {
            if (GuidaService.attivo && GuidaService.daBluetooth) c.stopService(new Intent(c, GuidaService.class));
            return;
        }
        if (!az.equals(BluetoothDevice.ACTION_ACL_CONNECTED) || GuidaService.attivo) return;
        boolean sempre = Build.VERSION.SDK_INT < 29 || c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (sempre && c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            try {
                c.startForegroundService(new Intent(c, GuidaService.class).putExtra("bluetooth", true));
                return;
            } catch (RuntimeException e) {
                // Android non lo permette adesso: si passa dalla notifica
            }
        }
        invita(c);
    }

    static void invita(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        GuidaService.canali(c);
        PendingIntent pi = PendingIntent.getActivity(c, 7, new Intent(c, MainActivity.class).putExtra("avvia", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(44, new Notification.Builder(c, GuidaService.AVVISI).setSmallIcon(R.drawable.ic_goccia).setContentTitle("Sei in auto?")
                .setContentText("Tocca prima di partire e ti dico dove conviene.").setContentIntent(pi).setAutoCancel(true).setTimeoutAfter(10 * 60000L).build());
    }
}
