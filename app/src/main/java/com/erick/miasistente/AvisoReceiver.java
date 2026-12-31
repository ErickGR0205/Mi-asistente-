package com.erick.miasistente;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Suena un aviso, o se reprograman todos tras reiniciar o actualizar. */
public class AvisoReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        int id = i.getIntExtra("id", 0);
        if (id > 0) {
            Avisos.mostrar(c, id);
        } else {
            Avisos.reprogramar(c);
        }
    }
}
