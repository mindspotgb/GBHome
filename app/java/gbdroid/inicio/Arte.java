package gbdroid.inicio;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Busca de capa, logotipo ou imagem de fundo na internet, como no GBFrame (CoverWebSearch.kt): Google ou SteamGridDB, tocar
 * na imagem, ver a previa e confirmar. Aqui tambem pelos botoes, com um cursor. Roda em processo proprio (:web), que
 * termina ao fechar: o navegador nao fica na memoria da tela inicial. Devolve o arquivo da imagem.
 * No SteamGridDB a imagem fica atras do link: vale a imagem do cartao que esta sob o toque; avisos fixos nao sao atravessados.
 */
public class Arte extends Activity {
    private static final String LOG = "GBDArte";
    private static final int GOOGLE = 0, GRID = 1, LIMITE = 10 << 20;
    private static final String[] FONTES = {"Google", "SteamGridDB"};
    /** A pagina so consegue oferecer um endereco, por uma navegacao que e interceptada: nenhuma interface JavaScript.
     *  No Google, procura o endereco da imagem original; a miniatura vai junto, para quando a original nao abrir. */
    private static final String ESCOLHA = "(function(){if(document.gbArte)return;document.gbArte=true;document.addEventListener('click',function(e){"
            + "var m=e.target.closest&&e.target.closest('img');for(var c=e.target,g=0;!m&&c&&c!=document.body&&g<7&&!e.target.closest('button,input');c=c.parentElement,g++){"
            + "if(/fixed|sticky/.test(getComputedStyle(c).position))break;var q=c.querySelectorAll('img');for(var y=0;y<q.length&&y<60;y++){var k=q[y].getBoundingClientRect();"
            + "if(k.width>=70&&k.height>=20&&e.clientX>=k.left&&e.clientX<=k.right&&e.clientY>=k.top&&e.clientY<=k.bottom){m=q[y];break;}}}"
            + "if(!m||Math.max(m.width,m.height)<70||m.width<32||m.height<20)return;"
            + "var t=m.currentSrc||m.src,o='',a=m.closest('a');if(a){try{o=new URL(a.href).searchParams.get('imgurl')||'';}catch(_){}}"
            + "if(!o){var d=m.closest('[data-docid],[data-tbnid],[data-id]');if(d){var i=d.getAttribute('data-docid')||d.getAttribute('data-tbnid')||d.getAttribute('data-id');"
            + "var s=document.scripts;for(var n=0;n<s.length&&!o&&i;n++){var x=s[n].textContent,p=x.indexOf('\"'+i+'\",[\"');if(p<0)continue;"
            + "var r=/\\],\\s*\\[\"(https?:[^\"]+)\",\\d+,\\d+\\]/.exec(x.substr(p,4000));if(r){try{o=JSON.parse('\"'+r[1]+'\"');}catch(_){}}}}}"
            + "if(!/^https?:/.test(o))o='';if(!o&&!/^(https?:|data:image\\/)/.test(t))return;e.preventDefault();e.stopImmediatePropagation();"
            + "window.location.href='gbarte://escolhe?url='+encodeURIComponent(o||t)+(o?'&mini='+encodeURIComponent(t):'');},true);})();";

    private String agente = "Mozilla/5.0";   // o mesmo do navegador: varios sites recusam os outros
    private WebView web; private Camada tela; private final Handler h = new Handler(Looper.getMainLooper());
    private String nome, sis; private int tipo, fonte, andamento = 100, vez;
    private boolean falhou, baixando, limpa; private String aviso; private long avisoAte;
    private byte[] dados; private Bitmap previa; private String medida;
    private float u, cx, cy, vx, vy, ax, ay; private long desde; private boolean anda, cursor = true, apertado;

    @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        nome = getIntent().getStringExtra("nome"); sis = getIntent().getStringExtra("sis"); tipo = getIntent().getIntExtra("tipo", Capas.CAPA);
        if (nome == null) { finish(); return; }
        android.graphics.Rect t = getWindowManager().getMaximumWindowMetrics().getBounds(); u = Math.min(t.width(), t.height()) / 720f; cx = t.width() / 2f; cy = t.height() / 2f;
        FrameLayout f = new FrameLayout(this);
        web = new WebView(this); web.setBackgroundColor(0xFF0B0E14); web.setDefaultFocusHighlightEnabled(false);
        WebSettings s = web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setUseWideViewPort(true); s.setLoadWithOverviewMode(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setSupportMultipleWindows(false); s.setGeolocationEnabled(false); agente = s.getUserAgentString();
        web.setWebChromeClient(new WebChromeClient() { @Override public void onProgressChanged(WebView v, int p) { andamento = p; if (p > 40) v.evaluateJavascript(ESCOLHA, null); tela.invalidate(); } });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri a = r.getUrl();
                if ("gbarte".equals(a.getScheme())) { if ("escolhe".equals(a.getHost())) escolhe(a.getQueryParameter("url"), a.getQueryParameter("mini")); return true; }
                return !"https".equals(a.getScheme()) && !"http".equals(a.getScheme());
            }
            @Override public void onPageStarted(WebView v, String a, Bitmap i) { falhou = false; tela.invalidate(); }
            @Override public void onPageFinished(WebView v, String a) { if (limpa) { limpa = false; v.clearHistory(); } v.evaluateJavascript(ESCOLHA, null); }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) { if (r.isForMainFrame()) { falhou = true; Log.w(LOG, "pagina: " + e.getDescription()); tela.invalidate(); } }
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) { finish(); return true; }
        });
        web.setOnLongClickListener(v -> {
            WebView.HitTestResult a = web.getHitTestResult(); int k = a.getType();
            if (k != WebView.HitTestResult.IMAGE_TYPE && k != WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE || a.getExtra() == null) return false;
            solta(MotionEvent.ACTION_CANCEL); escolhe(a.getExtra(), null); return true;
        });
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-1, -1); l.topMargin = (int) (128 * u); l.bottomMargin = (int) (66 * u);
        f.addView(web, l); tela = new Camada(); f.addView(tela, new FrameLayout.LayoutParams(-1, -1)); setContentView(f);
        abre(getSharedPreferences("arte", MODE_PRIVATE).getInt("arteFonte", GOOGLE));
    }
    @SuppressWarnings("deprecation")
    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        else { vx = vy = ax = ay = 0; }
    }
    @Override protected void onPause() { super.onPause(); if (tela != null) fechaTeclado(); if (web != null) web.onPause(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }
    @Override protected void onDestroy() {
        super.onDestroy(); vez++; if (web != null) { web.stopLoading(); web.destroy(); }
        if (isFinishing()) h.postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 400);   // devolve a memoria do navegador
    }

    /** Preferencia em arquivo proprio: dois processos no mesmo arquivo apagariam as opcoes um do outro. */
    private void abre(int f) {
        fonte = f; getSharedPreferences("arte", MODE_PRIVATE).edit().putInt("arteFonte", f).apply(); aviso = null; limpa = true; web.loadUrl(endereco(nome, sis, tipo, f)); tela.invalidate();
    }
    static String endereco(String nome, String sis, int tipo, int f) {
        String t = nome.replaceAll("\\s*[\\[(].*$", "").trim(); if (t.isEmpty()) t = nome;
        if (f == GRID) return "https://www.steamgriddb.com/search/" + (tipo == Capas.LOGO ? "logos" : tipo == Capas.FOTO ? "heroes" : "grids") + "?term=" + Uri.encode(t);
        return "https://www.google.com/search?tbm=isch" + (tipo == Capas.LOGO ? "&tbs=ic:trans" : "") + "&q=" + Uri.encode(t + " " + sis + (tipo == Capas.LOGO ? " clear logo" : tipo == Capas.CARTUCHO ? " cartridge front png" : tipo == Capas.FOTO ? " gameplay screenshot" : " box art"));
    }

    // ---- imagem escolhida

    private void escolhe(String a, String mini) {
        if (a == null || baixando || dados != null) return;
        baixando = true; aviso = null; int minha = ++vez; tela.invalidate();
        new Thread(() -> {
            byte[] d = null; Bitmap m = null; int[] q = new int[2];
            for (String x : new String[]{a, mini}) if (x != null && m == null) try { d = pega(x); m = mostra(d, q); } catch (Exception e) { Log.w(LOG, "imagem: " + e); }
            byte[] fd = d; Bitmap fm = m;
            runOnUiThread(() -> {
                if (minha != vez) return; baixando = false;
                if (fm == null) avisa(R.string.arte_falhou); else { dados = fd; previa = fm; medida = q[0] + " \u00d7 " + q[1]; }
                tela.invalidate();
            });
        }, "arte").start();
    }
    private void avisa(int t) { aviso = getString(t); avisoAte = SystemClock.uptimeMillis() + 4000; h.postDelayed(tela::invalidate, 4050); }
    private static Bitmap mostra(byte[] d, int[] q) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeByteArray(d, 0, d.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0 || (long) o.outWidth * o.outHeight > 64_000_000) throw new IOException("nao e imagem");
        q[0] = o.outWidth; q[1] = o.outHeight; o.inJustDecodeBounds = false; o.inSampleSize = 1; while (Math.max(q[0], q[1]) / o.inSampleSize > 900) o.inSampleSize *= 2;
        Bitmap b = BitmapFactory.decodeByteArray(d, 0, d.length, o); if (b == null) throw new IOException("nao abriu"); return b;
    }
    private byte[] pega(String a) throws IOException {
        if (a.startsWith("data:image/")) {
            int v = a.indexOf(','); if (a.length() > LIMITE * 2 || v < 0 || !a.substring(0, v).endsWith(";base64")) throw new IOException("formato");
            return Base64.decode(a.substring(v + 1), Base64.DEFAULT);
        }
        URL e = new URL(a.replaceFirst("^http:", "https:"));
        for (int i = 0; i < 6; i++) {
            if (!e.getProtocol().equals("https")) throw new IOException("endereco");
            HttpURLConnection c = (HttpURLConnection) e.openConnection();
            try {
                c.setInstanceFollowRedirects(false); c.setConnectTimeout(8000); c.setReadTimeout(12000); c.setRequestProperty("User-Agent", agente);
                int r = c.getResponseCode();
                if (r >= 300 && r < 400) { String n = c.getHeaderField("Location"); if (n == null) throw new IOException("desvio"); e = new URL(new URL(e, n).toString().replaceFirst("^http:", "https:")); continue; }
                if (r != 200) throw new IOException("codigo " + r);
                try (InputStream s = c.getInputStream()) {
                    ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384];
                    for (int n; (n = s.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > LIMITE) throw new IOException("grande demais"); }
                    return o.toByteArray();
                }
            } finally { c.disconnect(); }
        }
        throw new IOException("desvios demais");
    }
    private void usa() {
        File f = new File(getCacheDir(), "arte.img");
        try (FileOutputStream s = new FileOutputStream(f)) { s.write(dados); } catch (IOException x) { Log.w(LOG, x); larga(); avisa(R.string.arte_falhou); return; }
        setResult(RESULT_OK, new Intent().setData(Uri.fromFile(f))); finish();
    }
    private void larga() { dados = null; previa = null; baixando = false; vez++; tela.invalidate(); }

    // ---- botoes

    /** O teclado da caixa de busca da pagina: fecha antes de qualquer outra coisa, e nunca fica aberto sobre a tela inicial. */
    private boolean fechaTeclado() {
        android.view.WindowInsets i = tela.getRootWindowInsets(); boolean a = i != null && i.isVisible(android.view.WindowInsets.Type.ime());
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(tela.getWindowToken(), 0); return a;
    }
    @Override public void finish() { if (tela != null) fechaTeclado(); super.finish(); }
    private void volta() { if (fechaTeclado()) return; if (dados != null || baixando) larga(); else if (web.canGoBack() && !falhou) web.goBack(); else finish(); }
    @Override public void onBackPressed() { volta(); }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        boolean desce = e.getAction() == KeyEvent.ACTION_DOWN, um = desce && e.getRepeatCount() == 0; float d = desce ? 1 : 0;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT: vx = -d; move(); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: vx = d; move(); return true;
            case KeyEvent.KEYCODE_DPAD_UP: vy = -d; move(); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: vy = d; move(); return true;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_DPAD_CENTER:
                if (dados != null) { if (um) usa(); }
                else if (falhou) { if (um) { falhou = false; web.reload(); tela.invalidate(); } }
                else if (um && !baixando) { mostraCursor(); aperta(); } else if (!desce) solta(MotionEvent.ACTION_UP);
                return true;
            case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK: if (um) volta(); return true;
            case KeyEvent.KEYCODE_BUTTON_X: if (um && dados == null && !baixando) abre(1 - fonte); return true;
            case KeyEvent.KEYCODE_BUTTON_START: if (um) finish(); return true;
            case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_BUTTON_L2: if (desce) rola(0, -web.getHeight() * .8f); return true;
            case KeyEvent.KEYCODE_BUTTON_R1: case KeyEvent.KEYCODE_BUTTON_R2: if (desce) rola(0, web.getHeight() * .8f); return true;
        }
        return super.dispatchKeyEvent(e);
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (!e.isFromSource(InputDevice.SOURCE_JOYSTICK) || e.getAction() != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(e);
        ax = eixo(e, MotionEvent.AXIS_X, MotionEvent.AXIS_HAT_X); ay = eixo(e, MotionEvent.AXIS_Y, MotionEvent.AXIS_HAT_Y); move(); return true;
    }
    private static float eixo(MotionEvent e, int a, int b) { float v = e.getAxisValue(a); if (Math.abs(v) < .2f) v = e.getAxisValue(b); return Math.abs(v) < .2f ? 0 : v; }
    private void mostraCursor() { cursor = true; tela.invalidate(); }
    private void move() { mostraCursor(); if (!anda && (vx != 0 || vy != 0 || ax != 0 || ay != 0)) { anda = true; desde = SystemClock.uptimeMillis(); tela.postOnAnimation(this::passo); } }
    /** Um quadro do cursor: acelera enquanto a direcao fica presa; na borda, a pagina e que anda. */
    private void passo() {
        float dx = vx != 0 ? vx : ax, dy = vy != 0 ? vy : ay; if (dx == 0 && dy == 0 || dados != null || isFinishing()) { anda = false; return; }
        float v = (4 + 10 * Math.min(1, (SystemClock.uptimeMillis() - desde) / 600f)) * u, x = cx + dx * v, y = cy + dy * v, x0 = 8 * u, x1 = tela.getWidth() - 8 * u, y0 = web.getTop() + 10 * u, y1 = web.getBottom() - 10 * u;
        cx = Math.max(x0, Math.min(x1, x)); cy = Math.max(y0, Math.min(y1, y));
        if (!apertado && (x != cx || y != cy)) rola((x - cx) * 1.4f, (y - cy) * 1.4f);
        tela.invalidate(); tela.postOnAnimation(this::passo);
    }
    /** Roda do mouse sob o cursor: serve a qualquer pagina e para sozinha no fim dela. */
    private void rola(float x, float y) {
        if (dados != null) return;
        float f = android.view.ViewConfiguration.get(this).getScaledVerticalScrollFactor(); long t = SystemClock.uptimeMillis();
        MotionEvent.PointerProperties p = new MotionEvent.PointerProperties(); p.id = 0; p.toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords c = new MotionEvent.PointerCoords(); c.x = cx - web.getLeft(); c.y = cy - web.getTop(); c.setAxisValue(MotionEvent.AXIS_VSCROLL, -y / f); c.setAxisValue(MotionEvent.AXIS_HSCROLL, x / f);
        MotionEvent e = MotionEvent.obtain(t, t, MotionEvent.ACTION_SCROLL, 1, new MotionEvent.PointerProperties[]{p}, new MotionEvent.PointerCoords[]{c}, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        web.dispatchGenericMotionEvent(e); e.recycle();
    }
    private long baixou;
    private void aperta() { apertado = true; baixou = SystemClock.uptimeMillis(); toque(MotionEvent.ACTION_DOWN); }
    private void solta(int a) { if (!apertado) return; apertado = false; toque(a); tela.invalidate(); }
    private void toque(int a) { MotionEvent e = MotionEvent.obtain(baixou, SystemClock.uptimeMillis(), a, cx - web.getLeft(), cy - web.getTop(), 0); e.setSource(InputDevice.SOURCE_TOUCHSCREEN); web.dispatchTouchEvent(e); e.recycle(); }

    // ---- desenho: cabecalho, rodape, cursor e previa por cima da pagina

    private class Camada extends View {
        private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); private final RectF r = new RectF(); private final Typeface forte = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        private final RectF[] abas = {new RectF(), new RectF()}; private float[] dica = new float[8]; private int nd;
        Camada() { super(Arte.this); }
        private float texto(Canvas c, String t, float x, float y, float tam, int cor, Paint.Align a, float max) { p.setTextSize(tam * u); p.setColor(cor); p.setTextAlign(a); String s = TextUtils.ellipsize(t, p, max, TextUtils.TruncateAt.END).toString(); c.drawText(s, x, y, p); return p.measureText(s); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), a = getHeight(), topo = web.getTop(), pe = web.getBottom();
            p.setColor(0xFF0B0E14); c.drawRect(0, 0, w, topo, p); c.drawRect(0, pe, w, a, p);
            // o alto fica livre: e o lugar do monitor de desempenho
            p.setTypeface(forte); float l0 = texto(c, getString(tipo == Capas.LOGO ? R.string.arte_logo : tipo == Capas.CARTUCHO ? R.string.cart_foto : tipo == Capas.FOTO ? R.string.arte_foto : R.string.capa_do_jogo), 28 * u, 76 * u, 26, 0xFFFFFFFF, Paint.Align.LEFT, w - 370 * u) + 14 * u;
            p.setTypeface(Typeface.DEFAULT); if (w - 345 * u - l0 > 60 * u) texto(c, nome, 28 * u + l0, 76 * u, 21, 0xFFAAB4C2, Paint.Align.LEFT, w - 345 * u - l0);
            float x = w - 24 * u;
            for (int k = 1; k >= 0; k--) {
                p.setTextSize(21 * u); float l = p.measureText(FONTES[k]) + 34 * u; r.set(x - l, 45 * u, x, 91 * u); abas[k].set(r);
                p.setColor(k == fonte ? 0xFFEEF2F8 : 0x24FFFFFF); c.drawRoundRect(r, 24 * u, 24 * u, p); texto(c, FONTES[k], r.centerX(), 75 * u, 21, k == fonte ? 0xFF10151E : 0xFFDDE3EC, Paint.Align.CENTER, l); x -= l + 10 * u;
            }
            texto(c, getString(R.string.arte_dica), 28 * u, 115 * u, 18, 0xFF8FA0B5, Paint.Align.LEFT, w - 56 * u);
            if (andamento < 100) { p.setColor(0xFF6FB3E8); c.drawRect(0, topo - 4 * u, w * andamento / 100f, topo, p); }
            if (falhou) { p.setColor(0xFF0B0E14); c.drawRect(0, topo, w, pe, p); p.setTypeface(forte); texto(c, getString(R.string.arte_sem_pagina), w / 2, (topo + pe) / 2, 25, 0xFFFFFFFF, Paint.Align.CENTER, w - 60 * u); p.setTypeface(Typeface.DEFAULT); }
            else if (cursor && dados == null && !baixando) cursor(c);
            nd = 0;
            if (dados != null) { previa(c, w, a, topo, pe); dicas(c, w, "A", getString(R.string.arte_usar_b), "B", getString(R.string.arte_outra)); }
            else if (baixando) { c.save(); c.clipRect(0, topo, w, pe); c.drawColor(0xB005070A); c.restore(); p.setTypeface(forte); texto(c, getString(R.string.arte_baixando), w / 2, (topo + pe) / 2, 26, 0xFFFFFFFF, Paint.Align.CENTER, w - 60 * u); p.setTypeface(Typeface.DEFAULT); dicas(c, w, "B", getString(R.string.cancelar)); }
            else if (falhou) dicas(c, w, "A", getString(R.string.arte_de_novo), "X", FONTES[1 - fonte], "B", getString(R.string.voltar));
            else dicas(c, w, "A", getString(R.string.selecionar), "L1 R1", getString(R.string.arte_pagina), "X", FONTES[1 - fonte], "B", getString(R.string.voltar));
            if (aviso != null && SystemClock.uptimeMillis() < avisoAte) {
                p.setTextSize(22 * u); float l = Math.min(w - 60 * u, p.measureText(aviso)) + 44 * u; r.set(w / 2 - l / 2, pe - 74 * u, w / 2 + l / 2, pe - 20 * u); p.setColor(0xF7171D28); c.drawRoundRect(r, 27 * u, 27 * u, p);
                texto(c, aviso, w / 2, pe - 39 * u, 22, 0xFFFFFFFF, Paint.Align.CENTER, l - 40 * u);
            }
        }
        private void cursor(Canvas c) {
            float s = (apertado ? 13 : 17) * u;
            p.setColor(0x4D2F74AE); c.drawCircle(cx, cy, s, p); p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(6 * u); p.setColor(0xA0000000); c.drawCircle(cx, cy, s, p); p.setStrokeWidth(3 * u); p.setColor(0xFFFFFFFF); c.drawCircle(cx, cy, s, p); p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF); c.drawCircle(cx, cy, 3 * u, p);
        }
        private void previa(Canvas c, float w, float a, float topo, float pe) {
            c.save(); c.clipRect(0, topo, w, pe); c.drawColor(0xD905070A); c.restore();
            r.set(56 * u, topo + 14 * u, w - 56 * u, pe - 14 * u); p.setColor(0xFF171D28); c.drawRoundRect(r, 26 * u, 26 * u, p);
            p.setTypeface(forte); texto(c, getString(R.string.arte_usar), 86 * u, topo + 58 * u, 27, 0xFFFFFFFF, Paint.Align.LEFT, w - 320 * u); p.setTypeface(Typeface.DEFAULT); texto(c, medida, w - 86 * u, topo + 57 * u, 21, 0xFFAAB4C2, Paint.Align.RIGHT, 200 * u);
            float x0 = 86 * u, y0 = topo + 80 * u, x1 = w - 86 * u, y1 = pe - 38 * u, k = Math.min((x1 - x0) / previa.getWidth(), (y1 - y0) / previa.getHeight()), l = previa.getWidth() * k, h = previa.getHeight() * k;
            r.set((x0 + x1 - l) / 2, (y0 + y1 - h) / 2, (x0 + x1 + l) / 2, (y0 + y1 + h) / 2);
            if (previa.hasAlpha()) { p.setColor(0xFF39465A); c.drawRoundRect(r, 10 * u, 10 * u, p); }   // logotipo escuro ou claro: os dois aparecem
            p.setColor(0xFFFFFFFF); c.drawBitmap(previa, null, r, p);
        }
        private void dicas(Canvas c, float w, String... q) {
            int n = q.length / 2; float tot = 0; float[] b = new float[n], t = new float[n];
            for (int k = 0; k < n; k++) { p.setTextSize(17 * u); b[k] = q[k * 2].length() == 1 ? 32 * u : p.measureText(q[k * 2]) + 20 * u; p.setTextSize(21 * u); t[k] = p.measureText(q[k * 2 + 1]); tot += b[k] + 9 * u + t[k]; }
            float vao = Math.min(30 * u, (w - 40 * u - tot) / Math.max(1, n - 1)), x = (w - tot - vao * (n - 1)) / 2, y = getHeight() - 26 * u; nd = n;
            for (int k = 0; k < n; k++) {
                dica[k] = x - vao / 2; r.set(x, y - 23 * u, x + b[k], y + 9 * u); p.setColor(0x33FFFFFF); c.drawRoundRect(r, 16 * u, 16 * u, p);
                p.setTypeface(forte); texto(c, q[k * 2], x + b[k] / 2, y, q[k * 2].length() == 1 ? 20 : 16, 0xFFF0F4FA, Paint.Align.CENTER, w); p.setTypeface(Typeface.DEFAULT);
                x += b[k] + 9 * u; x += texto(c, q[k * 2 + 1], x, y, 21, 0xFFD5DAE2, Paint.Align.LEFT, w) + vao;
            }
        }
        /** Fora do cabecalho e do rodape o toque e da pagina. */
        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            boolean pagina = e.getY() > web.getTop() && e.getY() < web.getBottom();
            if (e.getAction() == MotionEvent.ACTION_DOWN && pagina && dados == null && !baixando && !falhou) { cursor = false; invalidate(); return false; }
            if (e.getAction() != MotionEvent.ACTION_UP) return true;
            if (pagina) { if (falhou) { falhou = false; web.reload(); invalidate(); } return true; }
            if (e.getY() < web.getTop()) { for (int k = 0; k < 2; k++) if (dados == null && !baixando && k != fonte && abas[k].contains(e.getX(), e.getY())) abre(k); return true; }
            int k = nd - 1; while (k > 0 && e.getX() < dica[k]) k--;
            if (k == nd - 1) volta(); else if (dados != null) usa(); else if (falhou && k == 0) { falhou = false; web.reload(); invalidate(); } else if (k == nd - 2) abre(1 - fonte); else if (k == 1) rola(0, web.getHeight() * .8f);
            return true;
        }
    }
}
