package gbdroid.inicio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Recados do menu.sh: o jogo foi fechado pelo menu, ou nao havia mais jogo para continuar. */
public class Aviso extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String p = i.getStringExtra("fechou"); String[] a = Dados.ativo(c);
        if (p == null || Inicio.fechou(p) || a == null || !a[0].equals(p)) return;
        Dados.ativo(c, null, null);
        if (i.getBooleanExtra("fora", false)) { Dados.para(c, a[1]); return; }   // nao voltou ao jogo: esse tempo nao conta
        Inicio.semJogo(i.getBooleanExtra("abre", false));
    }
}
