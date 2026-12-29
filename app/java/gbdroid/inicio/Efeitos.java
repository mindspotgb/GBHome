package gbdroid.inicio;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Handler;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Som e vibracao do encaixe (visual Cartuchos): o som vem ligado, a vibracao desligada. O som so ocupa memoria com a tela inicial a vista. */
final class Efeitos {
    private static final AudioAttributes USO = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
    private static final int BATE = 195;   // ms ate o clique dentro de encaixa.wav
    private final Context c; private SoundPool s; private int entra, sai, espera; private final java.util.Set<Integer> prontos = new java.util.HashSet<>();
    Efeitos(Context c) { this.c = c; }
    private boolean som() { return Dados.pref(c).getBoolean("encaixeSom", true); }
    void liga(boolean sim) {
        sim &= som(); if (sim == (s != null)) return;
        if (!sim) { s.release(); s = null; prontos.clear(); espera = 0; return; }
        s = new SoundPool.Builder().setMaxStreams(2).setAudioAttributes(USO).build();
        s.setOnLoadCompleteListener((p, n, r) -> { if (p != s || r != 0) return; prontos.add(n); if (n == espera) { espera = 0; p.play(n, 1, 1, 1, 0, 1); } });
        entra = s.load(c, R.raw.encaixa, 1); sai = s.load(c, R.raw.solta, 1);
    }
    private void toca(int n) { if (s == null) return; if (prontos.contains(n)) s.play(n, 1, 1, 1, 0, 1); else espera = n; }
    private void vibra(int ms, int forca) { Vibrator v = c.getSystemService(Vibrator.class); if (Dados.pref(c).getBoolean("encaixeVibra", false) && v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createOneShot(ms, v.hasAmplitudeControl() ? forca : VibrationEffect.DEFAULT_AMPLITUDE), USO); }
    /** O clique cai quando a peca chega ao fundo. */
    void entra(Handler h, int dura) { int fim = dura * 93 / 100; h.postDelayed(() -> toca(entra), fim - BATE); h.postDelayed(() -> vibra(35, 220), fim); }
    void sai() { toca(sai); vibra(18, 140); }
    void prova(boolean som) { if (som) toca(entra); else vibra(35, 220); }
}
