package gbdroid.inicio;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Entrar na conta do ScreenScraper. Usa o teclado do sistema: a senha pode ter qualquer caractere. */
public final class Entrar extends Activity {
    private EditText usuario, senha; private TextView aviso, entra; private float u; private boolean ocupado;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        android.graphics.Rect t = getWindowManager().getMaximumWindowMetrics().getBounds(); u = Math.min(t.width(), t.height()) / 720f;
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER_HORIZONTAL); l.setPadding(d(64), d(36), d(64), d(20));
        texto(l, getString(R.string.conta_titulo), 32, 0xFFFFFFFF, true, 0);
        texto(l, getString(R.string.conta_det), 20, 0xFFB6C1D0, false, 8);
        usuario = campo(l, R.string.conta_usuario, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, EditorInfo.IME_ACTION_NEXT, 22);
        senha = campo(l, R.string.conta_senha, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, EditorInfo.IME_ACTION_DONE, 12);
        senha.setOnEditorActionListener((v, a, e) -> { if (a != EditorInfo.IME_ACTION_DONE && (e == null || e.getAction() != KeyEvent.ACTION_DOWN)) return false; teclado(false); entra(); return true; });
        LinearLayout h = new LinearLayout(this); LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-1, d(66)); q.topMargin = d(20); l.addView(h, q);
        entra = botao(h, R.string.conta_entrar, v -> entra()); botao(h, R.string.cancelar, v -> finish());
        aviso = texto(l, "", 21, 0xFFFFD180, false, 18); aviso.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        l.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);   // sem a pergunta do Google por cima da tela inicial
        setContentView(l); usuario.setText(Conta.usuario(this)); usuario.requestFocus();
    }
    @SuppressWarnings("deprecation")
    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }
    @Override protected void onPause() { super.onPause(); teclado(false); }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode(); boolean um = e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled();
        if (k == KeyEvent.KEYCODE_BUTTON_B) { if (um) finish(); return true; }
        if (k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_DPAD_CENTER) {
            View v = getCurrentFocus(); if (um && v instanceof EditText) teclado(true); else if (um && v != null) v.performClick(); return true;
        }
        if (k == KeyEvent.KEYCODE_BUTTON_START) { if (um) entra(); return true; }
        return super.dispatchKeyEvent(e);
    }
    private void teclado(boolean abre) {
        InputMethodManager m = getSystemService(InputMethodManager.class); View v = getCurrentFocus(); if (v == null) return;
        if (abre) m.showSoftInput(v, 0); else m.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }
    private void entra() {
        if (ocupado) return;
        String n = usuario.getText().toString().trim(), s = senha.getText().toString();
        if (n.isEmpty() || s.isEmpty()) { diz(R.string.conta_falta, 0xFFFFD180); (n.isEmpty() ? usuario : senha).requestFocus(); return; }
        ocupado = true; entra.setAlpha(.5f); diz(R.string.conta_conferindo, 0xFFB6C1D0); android.content.Context c = getApplicationContext();
        new Thread(() -> {
            int r = Conta.entra(c, n, s);
            runOnUiThread(() -> {
                ocupado = false; if (isDestroyed()) return; entra.setAlpha(1);
                if (r == Conta.CERTA) { setResult(RESULT_OK); finish(); return; }
                diz(r == Conta.RECUSADA ? R.string.conta_recusada : r == Conta.SEM_REDE ? R.string.conta_rede : R.string.conta_depois, 0xFFFF9A90);
            });
        }).start();
    }
    private void diz(int t, int cor) { aviso.setText(t); aviso.setTextColor(cor); }

    // ---- aparencia
    private int d(float v) { return Math.round(v * u); }
    private GradientDrawable forma(int cor, int borda) { GradientDrawable g = new GradientDrawable(); g.setColor(cor); g.setCornerRadius(d(18)); if (borda != 0) g.setStroke(d(3), borda); return g; }
    private StateListDrawable fundo(int foco, int borda, int normal) { StateListDrawable s = new StateListDrawable(); s.addState(new int[]{android.R.attr.state_focused}, forma(foco, borda)); s.addState(new int[0], forma(normal, 0)); return s; }
    private TextView texto(LinearLayout l, String t, float tam, int cor, boolean forte, int topo) {
        TextView v = new TextView(this); v.setText(t); v.setTextColor(cor); v.setTextSize(TypedValue.COMPLEX_UNIT_PX, tam * u); v.setGravity(Gravity.CENTER); if (forte) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = d(topo); l.addView(v, p); return v;
    }
    private EditText campo(LinearLayout l, int dica, int tipo, int acao, int topo) {
        EditText e = new EditText(this); e.setHint(dica); e.setHintTextColor(0xFF7C8796); e.setTextColor(0xFFFFFFFF); e.setTextSize(TypedValue.COMPLEX_UNIT_PX, 24 * u); e.setSingleLine(true); e.setInputType(tipo); e.setTypeface(Typeface.DEFAULT);   // nesta ordem: setSingleLine depois mostraria a senha
       
        e.setImeOptions(acao | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN); e.setBackground(fundo(0xFF24364E, 0xFF6FB3E8, 0xFF1A2231)); e.setPadding(d(24), 0, d(24), 0); e.setDefaultFocusHighlightEnabled(false);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, d(68)); p.topMargin = d(topo); l.addView(e, p); return e;
    }
    private TextView botao(LinearLayout l, int t, View.OnClickListener f) {
        TextView v = new TextView(this); v.setText(t); v.setGravity(Gravity.CENTER); v.setTextSize(TypedValue.COMPLEX_UNIT_PX, 23 * u); v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); v.setSingleLine(true);
        v.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF10151E, 0xFFDDE3EC})); v.setBackground(fundo(0xFFEEF2F8, 0, 0x24FFFFFF)); v.setFocusable(true); v.setClickable(true); v.setDefaultFocusHighlightEnabled(false); v.setOnClickListener(f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1); if (l.getChildCount() > 0) p.leftMargin = d(14); l.addView(v, p); return v;
    }
}
