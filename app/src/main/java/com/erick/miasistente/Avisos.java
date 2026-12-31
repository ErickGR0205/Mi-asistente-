package com.erick.miasistente;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Guarda, programa y muestra los recordatorios. */
final class Avisos {
    private static final String CANAL = "recordatorios";

    static synchronized JSONArray lista(Context c) {
        try {
            return new JSONArray(prefs(c).getString("avisos", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    /** Devuelve false si la fecha no es valida o ya paso. */
    static synchronized boolean crear(Context c, String fecha, String texto) {
        SimpleDateFormat formato = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        formato.setLenient(false);
        try {
            long cuando = formato.parse(fecha).getTime();
            if (cuando <= System.currentTimeMillis() || texto.isEmpty()) return false;
            JSONArray avisos = lista(c);
            int id = prefs(c).getInt("siguiente", 1);
            JSONObject aviso = new JSONObject().put("id", id).put("cuando", cuando).put("texto", texto);
            avisos.put(aviso);
            prefs(c).edit().putInt("siguiente", id + 1).putString("avisos", avisos.toString()).apply();
            programar(c, aviso);
            return true;
        } catch (ParseException | JSONException e) {
            return false;
        }
    }

    static synchronized void borrar(Context c, int id) {
        JSONArray quedan = new JSONArray();
        JSONArray avisos = lista(c);
        for (int i = 0; i < avisos.length(); i++) {
            JSONObject a = avisos.optJSONObject(i);
            if (a.optInt("id") != id) quedan.put(a);
        }
        prefs(c).edit().putString("avisos", quedan.toString()).apply();
        alarmas(c).cancel(intento(c, id));
    }

    static synchronized void reprogramar(Context c) {
        JSONArray avisos = lista(c);
        for (int i = 0; i < avisos.length(); i++) programar(c, avisos.optJSONObject(i));
    }

    static synchronized void mostrar(Context c, int id) {
        JSONArray avisos = lista(c);
        for (int i = 0; i < avisos.length(); i++) {
            JSONObject a = avisos.optJSONObject(i);
            if (a.optInt("id") != id) continue;
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(
                    new NotificationChannel(CANAL, "Recordatorios", NotificationManager.IMPORTANCE_HIGH));
            PendingIntent abrir = PendingIntent.getActivity(c, 0,
                    new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
            nm.notify(id, new Notification.Builder(c, CANAL)
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle("Recordatorio")
                    .setContentText(a.optString("texto"))
                    .setStyle(new Notification.BigTextStyle().bigText(a.optString("texto")))
                    .setContentIntent(abrir)
                    .setAutoCancel(true)
                    .build());
            borrar(c, id);
            return;
        }
    }

    static String fechaLegible(long cuando) {
        return new SimpleDateFormat("EEE d MMM, HH:mm", new Locale("es", "MX")).format(new Date(cuando));
    }

    static boolean puedeExacto(Context c) {
        return Build.VERSION.SDK_INT < 31 || alarmas(c).canScheduleExactAlarms();
    }

    private static void programar(Context c, JSONObject a) {
        PendingIntent pi = intento(c, a.optInt("id"));
        long cuando = a.optLong("cuando");
        if (puedeExacto(c)) {
            alarmas(c).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cuando, pi);
        } else {
            alarmas(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cuando, pi);
        }
    }

    private static PendingIntent intento(Context c, int id) {
        Intent i = new Intent(c, AvisoReceiver.class)
                .setData(Uri.parse("aviso:" + id))
                .putExtra("id", id);
        return PendingIntent.getBroadcast(c, id, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static AlarmManager alarmas(Context c) {
        return c.getSystemService(AlarmManager.class);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("datos", Context.MODE_PRIVATE);
    }
}
