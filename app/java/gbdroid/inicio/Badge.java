package gbdroid.inicio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** O GameBeacon avisa quantos apps tem para atualizar; a entrada dele no menu mostra o numero. */
public class Badge extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Dados.pref(c).edit().putInt("badge", Math.max(0, i.getIntExtra("n", 0))).apply();
    }
}
