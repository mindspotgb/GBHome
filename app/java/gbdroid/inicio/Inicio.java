package gbdroid.inicio;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.LinearGradient;
import android.graphics.Rect;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.Log;
import android.util.LruCache;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tela inicial de jogos do GBDroid. So desenha quando algo muda; nada roda com um jogo aberto. */
public class Inicio extends Activity {
    private static WeakReference<Inicio> viva = new WeakReference<>(null);
    private static final String LOG = "GBDInicio";

    /** Painel por cima da tela: menus, escolhas e perguntas. valor aparece a direita; volta e o painel anterior (B). */
    private static final class Lista {
        String titulo; final List<String> nomes = new ArrayList<>(), valores = new ArrayList<>(); final List<Runnable> acoes = new ArrayList<>(); int sel; Dados.Item item; Runnable volta, y; List<Dados.Secao> icones;
        List<Integer> sinais; final List<String> detalhes = new ArrayList<>();   // so no menu principal: simbolo e segunda linha
        void mais(int s, String n, String d, String v, Runnable r) { if (sinais == null) sinais = new ArrayList<>(); sinais.add(s); detalhes.add(d); mais(n, v, r); }
        void mais(String n, Runnable r) { mais(n, null, r); }
        void mais(String n, String v, Runnable r) { nomes.add(n); valores.add(v); acoes.add(r); cabos.add(cabo); cabo = null; }
        /** Titulo de secao acima da proxima entrada; repetido, nao faz nada. */
        final List<String> cabos = new ArrayList<>(); private String cabo, ultimo; float rola = -1; boolean emSecoes, claro;   // claro: deixa ver o fundo atras, que esta sendo escolhido
        void grupo(String t) { if (t.equals(ultimo)) return; ultimo = cabo = t; emSecoes = true; }
        /** L1 e R1: secao anterior ou seguinte; sem secoes, sete de cada vez. */
        void pula(int d) {
            int n = nomes.size(), k = sel + d; if (!emSecoes) { sel = Math.max(0, Math.min(n - 1, sel + 7 * d)); return; }
            while (k > 0 && k < n && cabos.get(k) == null) k += d; sel = Math.max(0, Math.min(n - 1, k));
        }
    }
    /** Busca por nome: teclado de 10 x 4 e ate 4 resultados a vista. nos = o cursor esta nos resultados. */
    private static final class Busca { String t = ""; int x, y, r; boolean nos; List<Dados.Item> achados = new ArrayList<>(); }
    /** Cartuchos: cor, acabamento e rotulo de um jogo. */
    private static final class Estudio { Dados.Item i; Pecas.Estilo e; int linha; final List<Integer> linhas = new ArrayList<>(); }
    /** Teclado de PIN: quatro numeros. */
    private static final String[] TECLAS = {"ABCDEFGHIJ", "KLMNOPQRST", "UVWXYZ0123", "456789"};
    /** Tela cheia: sem relogio, bateria e dicas dos botoes; tudo cresce. Relogio e bateria voltam com um menu aberto, e a bateria tambem quando esta no fim. */
    private boolean cheia;
    private static final int COL = 4, LIN = 3, LINHAS = 9;   // grade; linhas da lista
    /** Visuais da tela inicial, na ordem do menu. Carrossel e Lista seguem os do GBArcade para tela quadrada: andam para cima e para baixo. */
    private static final int FILA = 0, GRADE = 1, CARROSSEL = 2, LISTA = 3, CARTUCHOS = 4;
    private static final int[] VISUAIS = {R.string.em_fila, R.string.em_grade, R.string.em_carrossel, R.string.em_lista, R.string.em_cartuchos};

    private final Handler h = new Handler(Looper.getMainLooper());
    // Tela acesa durante o scraping da biblioteca, SO no carregador: termina sem drenar bateria. Brilho baixo parado, clareia ao mexer.
    private boolean scrapAceso;
    private final Runnable escurece = () -> brilho(0.02f);
    private void brilho(float v) { try { android.view.WindowManager.LayoutParams a = getWindow().getAttributes(); a.screenBrightness = v; getWindow().setAttributes(a); } catch (Exception x) { Log.w(LOG, "brilho", x); } }
    private void telaScrap() {
        boolean on = carregando && capas != null && capas.baixando;
        if (on == scrapAceso) return; scrapAceso = on;
        if (on) { getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); h.postDelayed(escurece, 8000); }
        else { getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); h.removeCallbacks(escurece); brilho(android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE); }
    }
    private final ExecutorService leitura = Executors.newSingleThreadExecutor(), imagens = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(14 << 20) { @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); } };
    private final LruCache<String, Bitmap> fundos = new LruCache<>(80);
    private final Set<String> pedidas = new HashSet<>();
    private List<Dados.Secao> secoes = new ArrayList<>();
    private List<Dados.Item> jogos = new ArrayList<>(), apps = new ArrayList<>();
    private Tela tela;
    private Capas capas;
    private Lista lista;
    private Busca busca;
    private Estudio estudio;
    private Envio envio;
    private boolean semRede;   // tela do envio aberta, sem Wi-Fi
    private boolean[][] qr; private String qrDe;
    private String paraPapel;
    private Efeitos efeitos;
    private int visao;
    private boolean estante = true;   // Cartuchos: na estante dos sistemas (true) ou dentro de um deles
    private final java.util.Map<String, String> figuras = new java.util.HashMap<>();   // tipo e jogo -> arquivo do logotipo ou da foto; vazio: nao abre
    private final java.util.Map<String, String> lembra = new java.util.HashMap<>();   // secao -> onde estava
    private Dados.Item paraCapa;
    private String trocada;
    private int sec, sel, bateria = -1;
    private boolean carregando, pronta, visivel, mexeu, soOcultas;
    private long assinatura;
    private Dados.Item esperando;

    private final BroadcastReceiver avisos = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(i.getAction())) {
                int b = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                boolean q = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
                if (b == bateria && q == carregando) return;
                bateria = b; carregando = q; telaScrap();
            } else { tela.detK = null; }
            tela.invalidate();
        }
    };
    private final BroadcastReceiver discos = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { if (visivel) h.postDelayed(() -> le(true), 500); } };

    private int beaconBadge;   // quantos apps o GameBeacon tem para atualizar; ele avisa por broadcast
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); servico = Dados.gbdroid(this); biosSemSuporte = !servico;
        viva = new WeakReference<>(this);
        capas = new Capas(this, new Capas.Chegou() {
            @Override public void andou(int novas) { runOnUiThread(() -> { if (novas > 0) avisoCurto(getString(R.string.artes_prontas, novas)); telaScrap(); tela.invalidate(); }); }
            @Override public void figura(String k, int q, String f) { runOnUiThread(() -> { for (String x : cache.snapshot().keySet()) if (x.equals(k) || x.equals(q + k) || x.equals("disco" + k) || x.startsWith("peca" + k + "|")) cache.remove(x);   // pode ser a troca de uma que ja estava na tela
            if (q >= Capas.CARTUCHO) figuras.remove(q + k); else if (q != Capas.CAPA) figuras.putIfAbsent(q + k, f); else for (Dados.Item i : jogos) if (i.chave.equals(k)) i.capa = f; tela.invalidate(); }); }
        });
        visao = Math.max(FILA, Math.min(CARTUCHOS, Dados.pref(this).getInt("visao", Dados.pref(this).getBoolean("grade", false) ? GRADE : CARTUCHOS)));   // padrao: Cartuchos ("grade": ate a 0.13)
        efeitos = new Efeitos(this);
        tela = new Tela(); setContentView(tela); tela.requestFocus();
        IntentFilter f = new IntentFilter(Intent.ACTION_MEDIA_MOUNTED); f.addAction(Intent.ACTION_MEDIA_UNMOUNTED); f.addAction(Intent.ACTION_MEDIA_REMOVED); f.addDataScheme("file");
        registerReceiver(discos, f);
        IntentFilter p = new IntentFilter(Intent.ACTION_PACKAGE_ADDED); p.addAction(Intent.ACTION_PACKAGE_REMOVED); p.addDataScheme("package");
        registerReceiver(discos, p);
    }
    @SuppressWarnings("deprecation")
    @Override protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        esperando = null;
    }
    @Override protected void onStart() {
        super.onStart(); visivel = true; capas.liga(true); if (Conta.mudou) { Conta.mudou = false; capas.contaMudou(); } Dados.termina(this); { String[] a = servico ? Dados.ativo(this) : null; if (a != null) { Dados.ativo(this, null, null); encerra(a[0], null, 3000); saindo = a[1]; } } Dados.semPapeisPorAba(this); tela.detK = null;
        // Assistente do sistema GBDroid: abre ate ser concluido (ele se desativa). Fora do GBDroid nao existe. "assistente": feito na GBHome ate a 0.76
        Intent w = new Intent().setClassName("gbdroid.wizard", "gbdroid.wizard.Assistente");
        if (!Dados.pref(this).getBoolean("assistente", false) && getPackageManager().resolveActivity(w, 0) != null) startActivity(w.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK); f.addAction(Intent.ACTION_TIME_CHANGED); f.addAction(Intent.ACTION_TIMEZONE_CHANGED); f.addAction(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(avisos, f);
        efeitos.liga(visao == CARTUCHOS); tela.ejeta(); remonta(true); le(false);
        leNucleos(); if (!conferindo) pede("nucleos"); h.postDelayed(this::leNucleos, 1500);   // pode ter baixado um nucleo agora
        leBios(); if (!conferindoBios && !biosSemSuporte) pede("bios"); h.postDelayed(this::leBios, 1500);   // pode ter copiado uma BIOS agora
    }
    @Override protected void onStop() { super.onStop(); visivel = false; deixa(); fechando = null; aoFechar = null; capas.liga(false); efeitos.liga(false); if (scrapAceso) { scrapAceso = false; getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); h.removeCallbacks(escurece); brilho(android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE); } estudio = null; fechaEnvio(); unregisterReceiver(avisos); lista = null; busca = null; h.removeCallbacksAndMessages(null); esperando = null; conferindo = conferindoBios = false; }
    @Override protected void onDestroy() { unregisterReceiver(discos); leitura.shutdown(); imagens.shutdown(); capas.fecha(); super.onDestroy(); }
    @Override public void onTrimMemory(int n) { super.onTrimMemory(n);
        // Mantem o cache das capas ao trocar de app ou apagar a tela (volta instantanea, sem recarregar uma a uma);
        // so libera sob pressao real de memoria (MODERATE pra cima), quando o jogo precisa mesmo da RAM.
        if (n >= TRIM_MEMORY_MODERATE) { cache.evictAll(); pedidas.clear(); } }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); lista = null; busca = null; fechaEnvio(); fechaEstudio(); tela.ejeta(); tela.invalidate(); }
    @Override public void onBackPressed() { }
    /** Idioma trocado com a tela aberta: refaz os nomes. */
    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); if (visivel) { lista = null; remonta(false); le(false); } }

    // ---- biblioteca

    private volatile int esperas;   // releituras a espera do armazenamento, so ate a primeira lista
    private volatile boolean tinhaAcesso;   // as pastas aparecem mesmo sem acesso, so que vazias: ao liberar, e preciso reler
    private void le(boolean tudo) {
        if (leitura.isShutdown()) return;
        leitura.execute(() -> {
            try {
                Dados.criaPastas(this);
                List<Dados.Item> a = Dados.apps(this);
                long s = Dados.assinatura(this);
                boolean ac = Environment.isExternalStorageManager(), mudou = ac != tinhaAcesso; tinhaAcesso = ac;
                List<Dados.Item> j = tudo || mudou || !pronta || s != assinatura ? Dados.jogos(this) : null;
                // recem-ligado o armazenamento ainda nao abriu: sem jogo nenhum so sobrariam abas ocultas. Espera um pouco em vez de mostra-las
                if (!pronta && j != null && j.isEmpty() && esperas < 20 && Dados.soOcultas(this, a)) { esperas++; h.postDelayed(() -> le(true), 1000); return; }
                runOnUiThread(() -> { apps = a; if (j != null) { jogos = j; if (trocada != null) { for (String k : cache.snapshot().keySet()) if (k.equals(trocada) || k.startsWith("peca" + trocada)) cache.remove(k); fundos.remove(trocada); pedidas.remove(trocada); trocada = null; } } assinatura = s; boolean p = !pronta; pronta = true; remonta(p); capas.revisa(jogos); pedeAcesso(); });
            } catch (Exception x) { Log.w(LOG, x); runOnUiThread(() -> { pronta = true; remonta(true); }); }   // com ao menos uma secao: sem nenhuma, o desenho cairia
        });
    }
    private Dados.Item atual() { return secoes.isEmpty() || secoes.get(sec).itens.isEmpty() ? null : secoes.get(sec).itens.get(sel); }
    /** Refaz as secoes mantendo o lugar. Ao voltar de um jogo ele e o primeiro dos recentes. */
    private void remonta(boolean inicio) {
        if (!pronta) { tela.invalidate(); return; }
        String nome = secoes.isEmpty() ? null : secoes.get(sec).nome; Dados.Item a = atual();
        secoes = Dados.monta(this, jogos, apps);
        sec = 0; sel = 0;
        // ate o primeiro toque, vale a primeira secao: ao ligar, os jogos podem chegar depois dos apps
        if (nome != null && mexeu) for (int i = 0; i < secoes.size(); i++) if (secoes.get(i).nome.equals(nome)) sec = i;
        if (nome != null && mexeu && !secoes.get(sec).nome.equals(nome) && soOcultas) mexeu = false;   // so havia abas ocultas a mostrar: vale o lugar guardado
        soOcultas = Dados.soOcultas(this, jogos, apps);
        if (a != null && mexeu) { List<Dados.Item> l = secoes.get(sec).itens; for (int i = 0; i < l.size(); i++) if (l.get(i).chave.equals(a.chave)) sel = i; }
        if (visao == CARTUCHOS && !mexeu) volta();
        if (inicio) { tela.pos = sel; tela.linha = -1; }
        tela.detK = null;
        tela.invalidate();
    }

    /** Cartuchos: ao religar, volta a mesma aba e ao mesmo jogo. */
    private void volta() {
        String[] x = Dados.pref(this).getString("lugar", "").split("\n", 3); if (x.length < 3) return;
        for (int i = 0; i < secoes.size(); i++) if (secoes.get(i).chave.equals(x[1])) {
            sec = i; estante = x[0].equals("1"); List<Dados.Item> l = secoes.get(i).itens; for (int k = 0; k < l.size(); k++) if (l.get(k).chave.equals(x[2])) sel = k;
            tela.pos = sel; tela.andar = -1; return;
        }
    }
    private final Runnable guarda = () -> {
        Dados.Item i = atual(); if (visao != CARTUCHOS || i == null || !mexeu) return;
        if (soOcultas) return; String v = (estante ? "1" : "0") + "\n" + secoes.get(sec).chave + "\n" + i.chave; if (!v.equals(Dados.pref(this).getString("lugar", ""))) Dados.pref(this).edit().putString("lugar", v).apply();
    };
    @Override protected void onPause() { super.onPause(); guarda.run(); }

    // ---- abrir

    private boolean servico;   // falso fora do GBDroid
    private void pede(String t) { if (servico) Dados.pede(this, t); }
    // ---- sair do jogo para a tela inicial encerra o jogo. A espera deixa o emulador, ja pausado, terminar de gravar o save
    private String fechando; private boolean pedido; private Runnable aoFechar;
    private final Runnable mata = () -> { pedido = true; pede("fechar " + fechando); h.postDelayed(this::fechou, 2500); };   // sem resposta do servico, segue assim mesmo
    private void encerra(String pacote, Runnable depois, int espera) {
        if (!servico) { if (depois != null) depois.run(); return; }   // o jogo novo toma o lugar do antigo (FLAG_ACTIVITY_CLEAR_TASK)
        aoFechar = depois; if (pacote.equals(fechando) && pedido) return;   // um pedido so: o segundo mataria o jogo novo
        if (fechando != null && !fechando.equals(pacote) && !pedido) pede("fechar " + fechando);
        h.removeCallbacks(mata); fechando = pacote; pedido = false; if (espera == 0) mata.run(); else h.postDelayed(mata, espera);
    }
    private String saindo;   // o jogo de onde se acabou de voltar, ate ser encerrado
    /** A tela inicial saiu da frente antes do encerramento. Pode ser o proprio jogo voltando pelos Recentes: ele segue como aberto, e o menu.sh so o encerra se outro app ficar na frente. */
    private void deixa() {
        if (fechando != null && !pedido) {
            if (saindo == null || Dados.ativo(this) != null) pede("fechar " + fechando);   // ja abriu outro jogo
            else { Dados.ativo(this, saindo, fechando); Dados.comeca(this, saindo); pede("fecharfora " + fechando); }
        }
        saindo = null;
    }
    private void fechou() { if (fechando == null) return; Runnable r = aoFechar; saindo = null; fechando = null; aoFechar = null; if (r != null && visivel) r.run(); }
    /** Resposta do servico; verdadeiro se era o encerramento em curso. */
    static boolean fechou(String pacote) { Inicio t = viva.get(); if (t == null || !pacote.equals(t.fechando)) return false; t.fechou(); return true; }
    private void avisa(String titulo, String detalhe) { Lista l = new Lista(); l.titulo = titulo; if (detalhe != null) l.titulo += "\n" + detalhe; l.mais(getString(R.string.entendi), () -> { }); mostra(l); }
    private void mostra(Lista l) { mexeu = true; if (lista == null) tela.abre = 0; lista = l; tela.ejeta(); tela.invalidate(); }   // com a peca no encaixe os botoes ficam presos

    private void aciona(Dados.Item i) {
        if (i == null || esperando != null) return;
        mexeu = true;
        if (i.pacote != null) { abreApp(i); return; }
        String[] a = Dados.ativo(this);
        if (a != null && a[1].equals(i.chave)) {   // ja aberto: volta de onde parou
            if (!servico) { retoma(i); return; }
            esperando = i; Dados.comeca(this, i.chave); pede("volta " + a[0]); tela.invalidate();
            h.postDelayed(() -> { if (esperando == i) { esperando = null; Dados.ativo(this, null, null); retoma(i); } }, 4000);
            tela.encaixa(i);
            return;
        }
        jogar(i, false);
    }
    static void semJogo(boolean abre) {
        Inicio t = viva.get(); if (t == null) return;
        Dados.Item i = t.esperando; t.esperando = null; t.tela.invalidate();
        if (abre && i != null && t.visivel) { t.h.removeCallbacksAndMessages(null); t.retoma(i); }
    }
    /** Sem a parte root: o mesmo pedido, sem limpar a tarefa, so traz a que ja existe para a frente; se nao houver, abre o jogo. */
    private void retoma(Dados.Item i) {
        Sistemas.Emulador e = escolhido(i); if (e == null || !temNucleo(e) || !new File(i.caminho).exists()) { jogar(i, false); return; }
        try {
            tela.encaixa(i); Intent x = Sistemas.abre(this, e, i.caminho); startActivity(x.setFlags(x.getFlags() & ~Intent.FLAG_ACTIVITY_CLEAR_TASK));
            Dados.usou(this, i); Dados.ativo(this, i.chave, e.pacote); Dados.comeca(this, i.chave);
            h.postDelayed(() -> { if (visivel && lista == null && esperando == null) tela.ejeta(); }, 6000);
        } catch (Exception x) { Log.w(LOG, x); jogar(i, false); }
    }
    private void abreApp(Dados.Item i) { if (i.pacote.equals(fechando)) { esperando = i; tela.invalidate(); encerra(i.pacote, () -> { esperando = null; abreApp(i); }, 0); return; } if (!depois(i, () -> lanca(i))) lanca(i); }
    private void lanca(Dados.Item i) {
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(new ComponentName(i.pacote, i.atividade))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
            if (i.removivel) Dados.usou(this, i);
            if (i.jogo) { Dados.ativo(this, i.chave, i.pacote); Dados.comeca(this, i.chave); }   // tempo jogado, como nos demais
        } catch (Exception x) { Log.w(LOG, x); tela.ejeta(); avisa(getString(R.string.nao_abriu, i.nome), null); }
    }

    private Sistemas.Emulador escolhido(Dados.Item i) {
        String k = Dados.pref(this).getString("emu." + i.sis.id, null);
        if (k != null) for (Sistemas.Emulador e : Sistemas.para(this, i.sis, i.caminho, false)) if (e.chave.equals(k)) return e;
        List<Sistemas.Emulador> l = Sistemas.para(this, i.sis, i.caminho, true);
        for (Sistemas.Emulador e : l) if (temNucleo(e)) return e;   // avulso, ou o primeiro nucleo que existe
        return l.isEmpty() ? null : l.get(0);
    }
    private void jogar(Dados.Item i, boolean denovo) {
        if (!new File(i.caminho).exists()) { avisa(getString(R.string.sumiu), getString(R.string.sumiu_det)); le(true); return; }
        Sistemas.Emulador e = escolhido(i);
        if (e == null) { emuladores(i, true); return; }
        if (e.pacote.startsWith("com.retroarch") && !preparado(i, e)) return;
        if (e.nucleo != null && !preparadoBios(i, e, denovo)) return;
        lanca(i, e, denovo);
    }
    private void lanca(Dados.Item i, Sistemas.Emulador e, boolean denovo) {
        String[] a = Dados.ativo(this);
        if (servico && !denovo && a != null && a[0].equals(e.pacote) && !a[1].equals(i.chave)) {
            Lista l = new Lista(); l.titulo = getString(R.string.ja_aberto, e.nome) + "\n" + getString(R.string.ja_aberto_det);
            l.mais(getString(R.string.cancelar), () -> { }); l.mais(getString(R.string.fechar_abrir, i.nome), () -> jogar(i, true)); mostra(l); return;
        }
        if (denovo || e.pacote.equals(fechando)) { esperando = i; tela.invalidate(); encerra(e.pacote, () -> { esperando = null; inicia(i, e); }, 0); }
        else inicia(i, e);
    }
    // ---- nucleos do RetroArch: ficam numa pasta que so ele le; quem olha e o menu.sh (comando "nucleos"), que deixa a lista em files/nucleos
    private Set<String> nucleos = new HashSet<>();
    private File listaNucleos() { return new File(getFilesDir(), "nucleos"); }
    private void leNucleos() {
        Set<String> n = new HashSet<>();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(listaNucleos()))) { for (String x; (x = r.readLine()) != null; ) n.add(x.trim()); } catch (java.io.IOException x) { return; }   // sem resposta: vale a lista anterior
        nucleos = n;
    }
    private boolean temNucleo(Sistemas.Emulador e) { return e.nucleo == null || (servico ? nucleos.contains(e.chave) : Dados.pref(this).getBoolean("nucleo." + e.chave, false)); }   // sem o servico vale o que o usuario confirmou
    // ---- BIOS do RetroArch: ficam na pasta system (so o menu.sh le, comando "bios"), lista em files/bios
    private Set<String> bios = new HashSet<>();
    private boolean biosLido, biosSemSuporte, conferindoBios;
    private File listaBios() { return new File(getFilesDir(), "bios"); }
    /** BIOS presentes: le direto a pasta system publica (a GBHome tem acesso a arquivos) e junta a varredura do menu.sh (pastas privadas do RetroArch). */
    private void leBios() {
        Set<String> n = new HashSet<>(); boolean lido = false;
        String[] pub = new File("/storage/emulated/0/RetroArch/system").list();
        if (pub != null) { lido = true; for (String f : pub) n.add(f.toLowerCase(java.util.Locale.ROOT)); for (String d : Sistemas.PASTAS_BIOS) { String[] s = new File("/storage/emulated/0/RetroArch/system", d).list(); if (s != null) for (String f : s) n.add(d + "/" + f.toLowerCase(java.util.Locale.ROOT)); } }
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(listaBios()))) { lido = true; for (String x; (x = r.readLine()) != null; ) n.add(x.trim()); } catch (java.io.IOException x) { }
        if (lido) { bios = n; biosLido = true; }
    }
    private boolean temBios(Dados.Item i, String[] req) {
        for (String b : req) if (bios.contains(b) || b.startsWith("dc/") && new File(new File(i.caminho).getParentFile(), b.substring(3)).isFile()) return true;   // o Flycast tambem procura ao lado do jogo
        return false;
    }
    /** Antes de abrir: se o nucleo precisa de BIOS e ela falta, avisa em vez da tela preta. Sem o menu.sh novo (imagem antiga), nao atrapalha. */
    private boolean preparadoBios(Dados.Item i, Sistemas.Emulador e, boolean denovo) {
        if (biosSemSuporte) return true;
        String[] req = Sistemas.bios(i.sis, e, i.caminho);
        if (req.length == 0) return true;
        if (biosLido) { if (temBios(i, req)) return true; semBios(i, e, req, denovo); return false; }
        if (conferindoBios) return false;
        conferindoBios = true; esperando = i; listaBios().delete(); pede("bios"); tela.invalidate(); esperaBios(i, e, denovo, 40); return false;
    }
    private void esperaBios(Dados.Item i, Sistemas.Emulador e, boolean denovo, int vezes) {
        h.postDelayed(() -> {
            if (vezes > 0 && !listaBios().isFile()) { esperaBios(i, e, denovo, vezes - 1); return; }
            conferindoBios = false; esperando = null;
            if (!listaBios().isFile()) biosSemSuporte = true; else leBios();
            if (!visivel) return;
            String[] req = Sistemas.bios(i.sis, e, i.caminho);
            if (biosSemSuporte || temBios(i, req)) lanca(i, e, denovo); else semBios(i, e, req, denovo);
        }, 50);
    }
    private void semBios(Dados.Item i, Sistemas.Emulador e, String[] req, boolean denovo) {
        Lista l = new Lista(); l.item = i;
        l.titulo = getString(R.string.bios_titulo, i.sis.nome) + "\n" + getString(R.string.bios_det, req[0]);
        l.mais(getString(R.string.bios_tentar), () -> lanca(i, e, denovo));
        l.mais(getString(R.string.voltar), () -> { });
        mostra(l);
    }
    private boolean conferindo;
    /** Sem o nucleo o RetroArch congela em tela preta: o jogo so abre quando ele existe mesmo. */
    private boolean preparado(Dados.Item i, Sistemas.Emulador e) {
        if (!servico) return confirmado(i, e);
        if (temNucleo(e)) return true; if (conferindo) return false;
        conferindo = true; esperando = i; listaNucleos().delete(); pede("nucleos"); tela.invalidate(); esperaNucleos(i, e, 40); return false;
    }
    private void esperaNucleos(Dados.Item i, Sistemas.Emulador e, int vezes) {
        h.postDelayed(() -> {
            if (vezes > 0 && !listaNucleos().isFile()) { esperaNucleos(i, e, vezes - 1); return; }
            conferindo = false; esperando = null; leNucleos(); if (!visivel) return;
            Sistemas.Emulador n = escolhido(i); if (n != null && temNucleo(n)) jogar(i, false); else semNucleo(i, e);
        }, 50);
    }
    /** Fora do GBDroid so o usuario sabe quais nucleos tem: pergunta uma vez por nucleo. */
    private boolean confirmado(Dados.Item i, Sistemas.Emulador e) {
        String k = "nucleo." + e.chave; if (Dados.pref(this).getBoolean(k, false)) return true;
        Lista l = new Lista(); l.item = i; l.titulo = getString(R.string.nucleo_precisa) + "\n" + getString(R.string.nucleo_onde, e.nucleo);
        l.mais(getString(R.string.nucleo_ja), () -> { Dados.pref(this).edit().putBoolean(k, true).apply(); jogar(i, false); });
        l.mais(getString(R.string.ra_abrir), () -> { Intent x = getPackageManager().getLaunchIntentForPackage(e.pacote); if (x != null) startActivity(x); });
        l.mais(getString(R.string.nucleo_outro), "\u203a", () -> emuladores(i, true));
        mostra(l); return false;
    }
    private void semNucleo(Dados.Item i, Sistemas.Emulador e) {
        boolean abriu = getPackageManager().checkPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE, e.pacote) == PackageManager.PERMISSION_GRANTED;   // pedida na primeira abertura
        Lista l = new Lista(); l.item = i; l.titulo = getString(abriu ? R.string.nucleo_falta : R.string.ra_primeiro) + "\n" + getString(R.string.nucleo_onde, e.nucleo);
        l.mais(getString(R.string.ra_abrir), () -> { Intent x = getPackageManager().getLaunchIntentForPackage(e.pacote); if (x != null) startActivity(x); });
        for (Sistemas.Emulador o : Sistemas.para(this, i.sis, i.caminho, true)) if (o.nucleo != null && temNucleo(o)) l.mais(getString(R.string.usar, o.nome), () -> { usa(i, o); jogar(i, false); });
        l.mais(getString(R.string.usar_avulso), "\u203a", () -> avulsos(i));
        mostra(l);
    }
    private void usa(Dados.Item i, Sistemas.Emulador e) { Dados.pref(this).edit().putString("emu." + i.sis.id, e.chave).remove("nucleo." + e.chave).apply(); }   // escolher de novo volta a perguntar pelo nucleo
    /** So os apps que rodam o jogo sozinhos, sem nucleo; sem nenhum instalado, a Play Store. */
    private void avulsos(Dados.Item i) {
        Lista l = new Lista(); l.item = i; l.volta = () -> { Sistemas.Emulador e = escolhido(i); if (e != null && !temNucleo(e)) semNucleo(i, e); };
        for (Sistemas.Emulador e : Sistemas.para(this, i.sis, i.caminho, false)) if (e.nucleo == null) l.mais(e.nome, () -> { usa(i, e); jogar(i, false); });
        l.titulo = getString(l.nomes.isEmpty() ? R.string.sem_avulso : R.string.avulso_para, i.sis.nome); if (l.nomes.isEmpty()) l.titulo += "\n" + getString(R.string.avulso_det);
        l.mais(getString(R.string.outro_app), "\u203a", () -> outroApp(i, true, () -> avulsos(i))); mostra(l);
    }
    private boolean inicial(String pacote) { return !getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pacote), 0).isEmpty(); }
    /** Qualquer app instalado pelo usuario, para o emulador que a GBHome nao reconhece. Vale para o sistema inteiro. */
    private void outroApp(Dados.Item i, boolean abre, Runnable volta) {
        Lista l = new Lista(); l.item = i; l.volta = volta; Set<String> ja = new HashSet<>(); for (Sistemas.Emulador e : Sistemas.para(this, i.sis, i.caminho, false)) ja.add(e.pacote);
        for (int k = 0; k < 2; k++) for (Dados.Item a : apps) {   // primeiro os que recebem o arquivo
            boolean r = Sistemas.recebe(this, a.pacote, i.caminho); if (r != (k == 0) || !a.removivel || Sistemas.conhecido(a.pacote) || inicial(a.pacote) || ja.contains(a.pacote)) continue;   // dos conhecidos ja se sabe o que rodam
            ja.add(a.pacote); l.mais(a.nome, r ? "" : getString(R.string.sem_jogo), () -> { Dados.pref(this).edit().putString("outro." + i.sis.id, a.pacote).putString("emu." + i.sis.id, a.pacote).apply(); if (abre) jogar(i, false); });
        }
        l.titulo = getString(l.nomes.isEmpty() ? R.string.outro_nenhum : R.string.outro_para, i.sis.nome) + (l.nomes.isEmpty() ? "" : "\n" + getString(R.string.outro_det));
        if (temBeacon()) l.mais("GameBeacon", getString(R.string.beacon_instalar), () -> beaconSistema(i));
        if (l.nomes.isEmpty()) l.mais(getString(R.string.voltar), volta);
        mostra(l);
    }
    /** Abre o GameBeacon ja na aba do sistema escolhido, para instalar um app. */
    private void beaconSistema(Dados.Item i) {
        try { Intent x = getPackageManager().getLaunchIntentForPackage("gbdroid.beacon"); if (x != null) startActivity(x.putExtra("sistema", i.sis.nome).putExtra("id", i.sis.id)); }
        catch (Exception e) { Log.w("GBHome", e); }
    }
    private void inicia(Dados.Item i, Sistemas.Emulador e) { if (!depois(i, () -> executa(i, e))) executa(i, e); }
    /** Cartuchos: a peca entra no encaixe e so entao o jogo abre. Falso: abrir ja (outro visual, ou animacoes desligadas no Android). */
    private boolean depois(Dados.Item i, Runnable r) {
        if (!tela.encaixa(i)) return false;
        esperando = i; h.postDelayed(() -> { esperando = null; r.run(); }, Tela.DESCE + 40);
        h.postDelayed(() -> { if (visivel && lista == null && esperando == null) tela.ejeta(); }, 6000);   // nada abriu: devolve a peca
        return true;
    }
    private void executa(Dados.Item i, Sistemas.Emulador e) {
        try {
            Dados.aberto(this, e.pacote);   // antes de abrir: o menu.sh olha assim que o jogo aparece
            startActivity(Sistemas.abre(this, e, i.caminho));
            Dados.usou(this, i); Dados.ativo(this, i.chave, e.pacote); Dados.comeca(this, i.chave);
        } catch (Exception x) { Log.w(LOG, x); tela.ejeta(); avisa(getString(R.string.recusou, e.nome), getString(R.string.recusou_det)); }
    }
    private void emuladores(Dados.Item i, boolean abre) {
        Lista l = new Lista(); String usa = Dados.pref(this).getString("emu." + i.sis.id, null);
        for (Sistemas.Emulador e : Sistemas.para(this, i.sis, i.caminho, false)) {
            if (e.chave.equals(usa)) l.sel = l.nomes.size();
            l.grupo(e.nucleo == null ? getString(R.string.avulso) : "RetroArch");
            l.mais(e.nucleo == null ? e.nome : e.nucleo.replace('_', ' '), servico && !temNucleo(e) ? getString(R.string.nucleo_nao) : e.chave.equals(usa) ? "\u2713" : "", () -> { usa(i, e); if (abre) jogar(i, false); });
        }
        if (l.nomes.isEmpty()) l.titulo = getString(R.string.sem_emulador, i.sis.nome);
        else l.titulo = getString(R.string.emulador_para, i.sis.nome);
        if (l.emSecoes) l.grupo(getString(R.string.g_mais));
        l.mais(getString(R.string.outro_app), "\u203a", () -> outroApp(i, abre, () -> { emuladores(i, abre); if (!abre) lista.volta = this::opcoes; }));
        if (l.nomes.size() == 2 && l.titulo.equals(getString(R.string.sem_emulador, i.sis.nome))) l.mais(getString(R.string.voltar), () -> { });
        mostra(l);
    }
    /** Y: o que se faz com o jogo ou app escolhido. */
    private void opcoes() {
        Dados.Item i = atual(); if (i == null) { menu(0); return; }
        if (naEstante()) {   // o que se faz com a aba marcada
            Dados.Secao aba = secoes.get(sec); Lista l = new Lista(); l.titulo = aba.nome;
            if (secoes.size() > 1) l.mais(getString(R.string.ocultar_aba, aba.nome), () -> ocultaAba(aba)); if (l.nomes.isEmpty()) menu(0); else mostra(l); return;
        }
        Lista l = new Lista(); l.titulo = i.nome + "\n" + Dados.onde(this, i); l.item = i;
        String[] a = Dados.ativo(this); boolean aberto = a != null && a[1].equals(i.chave);
        if (aberto) l.mais(getString(R.string.de_novo), () -> jogar(i, true));
        l.grupo(getString(R.string.g_organizar));
        l.mais(Dados.favorito(this, i) ? getString(R.string.tira_fav) : getString(R.string.por_fav), () -> { Dados.favorita(this, i); remonta(true); });
        if (i.sis == null) l.mais(getString(R.string.mover_para, getString(i.jogo ? R.string.apps : R.string.jogos_android)), () -> { Dados.move(this, i); remonta(true); vaiPara(i); });
        l.grupo(getString(R.string.g_personalizar));
        if (visao == CARTUCHOS) l.mais(getString(R.string.personalizar), "\u203a", () -> personaliza(i));
        if (i.sis != null) {
            Sistemas.Emulador e = escolhido(i);
            l.mais(getString(R.string.emulador), (e == null ? "" : e.nucleo != null ? "RetroArch" : e.nome) + "  \u203a", () -> { emuladores(i, false); lista.volta = this::opcoes; });
            l.mais(getString(R.string.artes), "\u203a", () -> artes(i));
        }
        if (i.sis == null) l.grupo(getString(R.string.g_remover));
        if (i.sis == null && !i.jogo) l.mais(getString(R.string.ocultar), () -> oculta(i));   // so apps: os do sistema nao saem de outro jeito
        if (i.removivel) l.mais(getString(R.string.desinstalar), () -> startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + i.pacote))));
        mostra(l);
    }
    /** Sai de todas as secoes e da busca; a escolha passa ao vizinho. */
    private void oculta(Dados.Item i) {
        String s = secoes.get(sec).nome; int era = sel; Dados.oculta(this, i.chave); remonta(true);
        if (secoes.get(sec).nome.equals(s)) { sel = Math.max(0, Math.min(era, secoes.get(sec).itens.size() - 1)); tela.pos = sel; }
        avisoCurto(getString(R.string.ocultado));
    }
    private void ocultaAba(Dados.Secao s) {
        int era = secoes.indexOf(s), aqui = sec; Dados.oculta(this, s.chave); remonta(true);
        if (era == aqui) vaiSecao(Math.min(era, secoes.size() - 1), 1);
        avisoCurto(getString(R.string.ocultado));
    }
    /** {chave, nome, tipo} de tudo o que esta oculto e ainda existe: primeiro as abas. */
    private List<String[]> escondidos() {
        List<String[]> r = new ArrayList<>(); List<String> k = Dados.lista(this, "ocultos"); if (k.isEmpty()) return r;
        for (Dados.Secao s : Dados.abas(this, jogos, apps)) if (k.contains(s.chave)) r.add(new String[]{s.chave, s.nome, getString(R.string.aba)});
        List<Dados.Item> l = Dados.filtra(this, jogos, true); l.addAll(Dados.filtra(this, apps, true));
        for (Dados.Item i : l) r.add(new String[]{i.chave, i.nome, Dados.onde(this, i)});
        return r;
    }
    private void ocultos(int onde) {
        List<String[]> t = escondidos(); if (t.isEmpty()) { biblioteca(1); return; }
        Lista l = new Lista(); l.titulo = getString(R.string.ocultos) + "\n" + getString(R.string.ocultos_det); l.volta = () -> biblioteca(2);
        for (int n = 0; n < t.size(); n++) { int v = n; String[] x = t.get(n); boolean aba = x[0].startsWith("aba:"); l.grupo(getString(aba ? R.string.g_abas : R.string.g_itens)); l.mais(x[1], aba ? "" : x[2], () -> { Dados.tira(this, "ocultos", x[0]); remonta(true); if (t.size() > 1) ocultos(v); }); }
        l.grupo(getString(R.string.g_mais));
        if (t.size() > 1) l.mais(getString(R.string.mostra_todos), () -> { for (String[] x : t) Dados.tira(this, "ocultos", x[0]); remonta(true); });
        l.sel = Math.min(onde, t.size() - 1); mostra(l);
    }
    /** Start: o que vale para a tela inicial toda. Poucas entradas, cada uma com o que ha dentro; tudo cabe sem rolar. */
    private void menu(int onde) {
        Lista l = new Lista(); l.titulo = getString(R.string.menu); l.sel = onde;
        l.mais(2, getString(R.string.aparencia), getString(R.string.aparencia_det), "\u203a", () -> aparencia(0));
        l.mais(3, getString(R.string.biblioteca), getString(R.string.biblioteca_det), "\u203a", () -> biblioteca(0));
        beaconBadge = Dados.pref(this).getInt("badge", 0);
        if (temBeacon()) l.mais(6, "GameBeacon", getString(R.string.beacon_det), beaconBadge > 0 ? String.valueOf(beaconBadge) : "\u203a", this::abreBeacon);
        l.mais(5, "Android", getString(R.string.android_det), "\u203a", () -> android(0));
        if (temAjustes()) l.mais(7, getString(R.string.gbsettings), getString(R.string.gbsettings_det), "\u203a", this::abreAjustes);
        if (semAcesso()) l.mais(3, getString(R.string.acesso_dar), getString(R.string.acesso), "\u203a", this::daAcesso);
        l.sel = Math.min(onde, l.nomes.size() - 1); mostra(l);
    }
    private boolean temBeacon() { return getPackageManager().getLaunchIntentForPackage("gbdroid.beacon") != null; }
    private boolean temAjustes() { return getPackageManager().resolveActivity(new Intent().setClassName("gbdroid.menu", "gbdroid.menu.Ajustes"), 0) != null; }
    private void abreAjustes() { try { startActivity(new Intent().setClassName("gbdroid.menu", "gbdroid.menu.Ajustes").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception x) { Log.w(LOG, x); } }
    // ---- fora do GBDroid o acesso aos jogos e a tela inicial sao escolhas do usuario, nas telas do Android
    private boolean semAcesso() { return !servico && !Environment.isExternalStorageManager(); }
    private boolean pediuAcesso;
    private void pedeAcesso() {
        if (pediuAcesso || !semAcesso() || !visivel || lista != null) return;
        pediuAcesso = true; Lista l = new Lista(); l.titulo = getString(R.string.acesso) + "\n" + getString(R.string.acesso_det);
        l.mais(getString(R.string.acesso_dar), this::daAcesso); l.mais(getString(R.string.agora_nao), () -> { }); mostra(l);
    }
    private void daAcesso() {
        try { startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()))); }
        catch (Exception x) { try { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); } catch (Exception y) { Log.w(LOG, y); } }
    }
    private void telaInicial() { try { startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)); } catch (Exception x) { Log.w(LOG, x); } }
    private void abreBeacon() { try { Intent i = getPackageManager().getLaunchIntentForPackage("gbdroid.beacon"); if (i != null) startActivity(i); } catch (Exception x) { Log.w("GBHome", x); } lista = null; tela.invalidate(); }
    private static final int[] EFEITOS = {R.string.capas_desligado, R.string.efeito_som, R.string.efeito_vibra, R.string.efeito_ambos};
    private void aparencia(int onde) {
        Lista l = new Lista(); l.titulo = getString(R.string.aparencia); l.sel = onde; l.volta = () -> menu(0);
        l.mais(getString(R.string.visual), getString(VISUAIS[visao]) + "  \u203a", this::visuais);
        if (visao == CARTUCHOS) {
            String da = papelAtual(); int q = java.util.Arrays.asList(PAPEIS).indexOf(da); l.mais(getString(R.string.papel), getString(q < 0 ? R.string.papel_seu : PAPEIS_NOME[q]) + "  \u203a", this::papel);
            boolean som = Dados.pref(this).getBoolean("encaixeSom", true), vib = Dados.pref(this).getBoolean("encaixeVibra", false); int p = l.nomes.size(), agora = (som ? 1 : 0) + (vib ? 2 : 0), vai = (agora + 1) % 4;   // desligado, som, vibracao, os dois
            l.mais(getString(R.string.efeito_encaixe), getString(EFEITOS[agora]), () -> {
                Dados.pref(this).edit().putBoolean("encaixeSom", (vai & 1) != 0).putBoolean("encaixeVibra", (vai & 2) != 0).apply(); efeitos.liga(true);
                if ((vai & 1) != 0) efeitos.prova(true); if ((vai & 2) != 0) efeitos.prova(false); aparencia(p); tela.abre = 1; });
        }
        int d = l.nomes.size();
        l.mais(getString(R.string.tela_cheia), getString(cheia ? R.string.capas_ligado : R.string.capas_desligado), () -> {
            cheia = !cheia; Dados.pref(this).edit().putBoolean("telaCheia", cheia).apply(); aparencia(d); tela.abre = 1; if (cheia) avisoCurto(getString(R.string.tela_cheia_start)); });
        if (Conta.oferece()) { boolean x = Conta.tem(this); l.mais("ScreenScraper", (x ? Conta.usuario(this) : getString(R.string.conta_entrar)) + "  \u203a", x ? this::conta : () -> startActivityForResult(new Intent(this, Entrar.class), 4)); }
        mostra(l);
    }
    /** Conta do ScreenScraper em uso. */
    private void conta() {
        int p = lista == null ? 0 : lista.sel; Lista l = new Lista(); l.titulo = "ScreenScraper\n" + Conta.usuario(this); l.volta = () -> aparencia(p);
        l.mais(getString(R.string.conta_trocar), "\u203a", () -> startActivityForResult(new Intent(this, Entrar.class), 4));
        l.mais(getString(R.string.conta_sair), () -> { Conta.sai(this); capas.contaMudou(); aparencia(p); tela.abre = 1; avisoCurto(getString(R.string.conta_saiu)); });
        mostra(l);
    }
    private void biblioteca(int onde) {
        Lista l = new Lista(); l.titulo = getString(R.string.biblioteca); l.sel = onde; l.volta = () -> menu(1); int o = escondidos().size();
        l.mais(getString(R.string.envio), "\u203a", this::abreEnvio);
        l.mais(getString(R.string.atualizar), () -> { capas.denovo(); le(true); });
        if (o > 0) l.mais(getString(R.string.ocultos), o + "  \u203a", () -> ocultos(0));
        mostra(l);
    }
    private void android(int onde) {
        Lista l = new Lista(); l.titulo = "Android"; l.sel = onde; l.volta = () -> menu(3); Dados.Item a = Dados.telaAndroid(this);
        if (a != null) l.mais(a.nome, () -> abreApp(a));
        if (!servico) l.mais(getString(R.string.tela_padrao), "\u203a", this::telaInicial);
        l.mais(getString(R.string.configuracoes), () -> startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        mostra(l);
    }
    private int onde(String nome) { for (int k = 0; k < secoes.size(); k++) if (secoes.get(k).nome.equals(nome)) return k; return -1; }
    private static final String NINTENDO = " gb gbc gba nes snes n64 nds n3ds gc wii ", SEGA = " mastersystem megadrive gamegear segacd sega32x saturn dreamcast ", SONY = " psx ps2 psp ";
    /** Secao da lista em que a aba entra: listas do usuario, fabricante ou Android. */
    private String familia(Dados.Secao s) {
        String k = s.chave.substring(4); Sistemas.Sistema x = Sistemas.porId(k); if (x != null) return familia(x);
        return k.equals("apps") || k.equals("android") ? "Android" : getString(R.string.g_listas);
    }
    private String familia(Sistemas.Sistema x) { String k = " " + x.id + " "; return NINTENDO.contains(k) ? "Nintendo" : SEGA.contains(k) ? "Sega" : SONY.contains(k) ? "PlayStation" : getString(R.string.g_outros); }
    private void sistemas() {
        if (secoes.isEmpty()) return;
        Lista l = new Lista(); l.titulo = getString(R.string.ir_para); l.sel = sec; l.icones = new ArrayList<>(secoes);
        for (int k = 0; k < secoes.size(); k++) { String q = secoes.get(k).nome; l.grupo(familia(secoes.get(k))); l.mais(q, String.valueOf(secoes.get(k).itens.size()), () -> { int v = onde(q); if (v < 0) return; vaiSecao(v, Integer.compare(v, sec)); estante = false; }); }   // pelo nome: a biblioteca pode mudar com a lista aberta
        if (secoes.size() > 1) l.y = () -> {   // oculta a aba marcada e continua na lista
            int n = l.sel, v = onde(l.nomes.get(n)); if (v < 0) { sistemas(); return; } ocultaAba(secoes.get(v)); sistemas(); lista.volta = l.volta; lista.sel = Math.min(n, secoes.size() - 1); tela.abre = 1;
        };
        mostra(l);
    }
    private void visuais() {
        Lista l = new Lista(); l.titulo = getString(R.string.visual); l.sel = visao; l.volta = () -> aparencia(0);
        for (int k = 0; k < VISUAIS.length; k++) { int v = k; l.mais(getString(VISUAIS[k]), k == visao ? "\u2713" : "", () -> { visao = v; Dados.pref(this).edit().putInt("visao", v).apply(); tela.linha = -1; tela.andar = -1; tela.pos = sel; tela.mostrado = null; estante = true; efeitos.liga(v == CARTUCHOS); tela.invalidate(); }); }
        mostra(l);
    }

    // ---- Cartuchos: som, vibracao e papel de parede

    private static final String PAPEL = "gb_escuro";   // de quem nunca escolheu
    private static final String[] PAPEIS = {"gb_escuro", "gb_aurora", "auto", "madeira", "feltro", "grafite", "noite"};
    private static final int[] PAPEIS_NOME = {R.string.papel_escuro, R.string.papel_aurora, R.string.papel_capa, R.string.papel_madeira, R.string.papel_feltro, R.string.papel_grafite, R.string.papel_noite}, ESCURO = {R.string.pouco, R.string.medio, R.string.muito};
    private void papel() {
        String k = "papel", da = papelAtual(); Lista l = new Lista(); l.titulo = getString(R.string.papel); l.claro = true; l.volta = () -> aparencia(1);
        for (int n = 0; n < PAPEIS.length; n++) { String v = PAPEIS[n]; if (da.equals(v)) l.sel = l.nomes.size(); l.mais(getString(PAPEIS_NOME[n]), da.equals(v) ? "\u2713" : "", () -> poePapel(k, v)); }
        Intent t = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"); if (da.startsWith("/")) l.sel = l.nomes.size();
        if (t.resolveActivity(getPackageManager()) != null) l.mais(getString(R.string.capa_imagem), da.startsWith("/") ? "\u2713" : "", () -> { paraPapel = k; startActivityForResult(t, 2); });
        l.grupo(getString(R.string.g_ajustes)); int e = escuro(), pos = l.nomes.size(); l.mais(getString(R.string.escurecer), getString(ESCURO[e]), () -> { Dados.pref(this).edit().putInt("papelEscuro", (e + 1) % 3).apply(); papel(); lista.sel = pos; tela.abre = 1; });
        mostra(l);
    }
    /** Um papel que saiu do app vale como o padrao. */
    private String papelAtual() { String v = Dados.pref(this).getString("papel", PAPEL); return v.startsWith("/") || java.util.Arrays.asList(PAPEIS).contains(v) ? v : PAPEL; }
    private int escuro() { return Math.max(0, Math.min(2, Dados.pref(this).getInt("papelEscuro", 1))); }
    private void poePapel(String k, String v) {
        String era = Dados.pref(this).getString(k, ""); if (v.isEmpty()) Dados.pref(this).edit().remove(k).apply(); else Dados.pref(this).edit().putString(k, v).apply();
        if (era.startsWith("/") && !era.equals(v)) { new File(era).delete(); papeis.remove(era); }   // copia nossa; o original do usuario fica
        tela.invalidate();
    }
    private final LruCache<String, Bitmap> papeis = new LruCache<>(3);
    private Bitmap papelPronto(String v) {
        Bitmap b = papeis.get(v); if (b != null || !pedidas.add("papel" + v)) return b;
        imagens.execute(() -> {
            Bitmap n = null;
            try {
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inScaled = false;
                n = v.startsWith("/") ? BitmapFactory.decodeFile(v) : BitmapFactory.decodeResource(getResources(), v.equals("madeira") ? R.drawable.fundo_madeira : v.equals("feltro") ? R.drawable.fundo_feltro : v.equals("grafite") ? R.drawable.fundo_grafite : v.equals("gb_escuro") ? R.drawable.fundo_gb_escuro : v.equals("gb_aurora") ? R.drawable.fundo_gb_aurora : R.drawable.fundo_noite, o);
            } catch (Throwable x) { Log.w(LOG, "papel", x); }
            Bitmap r = n; runOnUiThread(() -> { if (r != null) { papeis.put(v, r); pedidas.remove("papel" + v); tela.invalidate(); } });
        });
        return null;
    }
    /** Copia a imagem escolhida, ja no tamanho da tela. */
    private void guardaPapel(String k, Uri u) {
        imagens.execute(() -> {
            File f = new File(getFilesDir(), "papeis/" + System.currentTimeMillis() + ".jpg"); boolean ok = false;
            try {
                f.getParentFile().mkdirs(); int lado = Math.max(tela.getWidth(), tela.getHeight());
                Bitmap b = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(getContentResolver(), u), (d, i, s) -> {
                    float e = Math.min(1, lado / (float) Math.min(i.getSize().getWidth(), i.getSize().getHeight())); d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE); d.setTargetSize(Math.max(1, Math.round(i.getSize().getWidth() * e)), Math.max(1, Math.round(i.getSize().getHeight() * e))); });
                int l = Math.min(b.getWidth(), b.getHeight()); b = Bitmap.createBitmap(b, (b.getWidth() - l) / 2, (b.getHeight() - l) / 2, l, l);
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) { ok = b.compress(Bitmap.CompressFormat.JPEG, 90, o); }
            } catch (Throwable x) { Log.w(LOG, "papel", x); }
            boolean foi = ok; if (!foi) f.delete(); runOnUiThread(() -> { if (foi) poePapel(k, f.getPath()); else avisoCurto(getString(R.string.capa_falhou)); });
        });
    }

    // ---- Cartuchos: estudio

    private final java.util.Map<String, String> estilos = new java.util.HashMap<>();
    private String estilo(Dados.Item i) { String s = estilos.get(i.chave); if (s == null) estilos.put(i.chave, s = Dados.pref(this).getString("peca." + i.chave, "")); return s; }
    private void personaliza(Dados.Item i) {
        Estudio s = new Estudio(); s.i = i; s.e = Pecas.Estilo.le(estilo(i)); s.linhas.add(0); if (!Pecas.placa(i)) s.linhas.add(1); estudio = s; tela.invalidate();
    }
    private void fechaEstudio() { if (estudio != null) { estudio = null; tela.invalidate(); } }
    private void poeEstilo() {
        String v = estudio.e.toString(), k = "peca." + estudio.i.chave; estilos.put(estudio.i.chave, v); if (v.isEmpty()) Dados.pref(this).edit().remove(k).apply(); else Dados.pref(this).edit().putString(k, v).apply(); tela.invalidate();
    }
    private int corDe(Pecas.Estilo e) { for (int k = 0; k < Pecas.CORES.length; k++) if (Pecas.CORES[k] == e.cor) return k + 1; return 0; }
    private void poeCor(int k) { estudio.e.cor = k == 0 ? 0 : Pecas.CORES[k - 1]; poeEstilo(); }
    private void muda(int d) {
        Pecas.Estilo e = estudio.e; int n = Pecas.CORES.length + 1;
        switch (estudio.linhas.get(estudio.linha)) { case 0: poeCor((corDe(e) + d + n) % n); return; default: e.acabamento = Pecas.portatil(estudio.i) ? (e.acabamento + d + 3) % 3 : e.acabamento == 1 ? 0 : 1; }   // so o Game Boy tem um automatico proprio
        poeEstilo();
    }
    private void redefine() { estudio.e = new Pecas.Estilo(); poeEstilo(); }
    private void noEstudio(int k, boolean desce, boolean um) {
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: if (desce) { int n = estudio.linhas.size(); estudio.linha = (estudio.linha + (k == KeyEvent.KEYCODE_DPAD_UP ? n - 1 : 1)) % n; tela.invalidate(); } break;
            case KeyEvent.KEYCODE_DPAD_LEFT: if (desce) muda(-1); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (desce) muda(1); break;
            case KeyEvent.KEYCODE_BUTTON_Y: if (um) redefine(); break;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_BUTTON_START: if (um) fechaEstudio(); break;
        }
    }

    // ---- envio de jogos por Wi-Fi

    private void abreEnvio() {
        Envio e = new Envio(this, () -> runOnUiThread(() -> tela.invalidate()), () -> runOnUiThread(() -> { assinatura = 0; h.removeCallbacks(rele); h.postDelayed(rele, 1500); h.removeCallbacks(recebeu); h.postDelayed(recebeu, 1500); }));
        semRede = !e.abre(); envio = e; lista = null; if (!semRede) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); tela.invalidate();
    }
    private final Runnable rele = () -> le(true);   // um jogo que chega numa subpasta nao muda a data da pasta do sistema
    /** Fim do envio (nada novo chegando): no GBDroid, o menu toca o aviso; fora dele nao ha quem ouca. */
    private final Runnable recebeu = () -> { if (envio != null && !envio.enviando()) try { sendBroadcast(new Intent().setClassName("gbdroid.menu", "gbdroid.menu.Som").putExtra("som", "pronto")); } catch (Exception x) { Log.w(LOG, "som", x); } };
    private void fechaEnvio() { if (envio == null) return; envio.fecha(); envio = null; qrDe = null; getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); tela.invalidate(); }
    private void saiEnvio() {
        if (lista != null || !envio.enviando()) { fechaEnvio(); le(false); return; }
        Lista l = new Lista(); l.titulo = getString(R.string.envio_parar) + "\n" + getString(R.string.envio_parar_det); l.mais(getString(R.string.cancelar), () -> { }); l.mais(getString(R.string.envio_parar_sim), () -> { fechaEnvio(); le(false); }); mostra(l);
    }
    private void wifi() { try { startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception x) { Log.w(LOG, x); } }
    private void botaoEnvio(int k, boolean um) {
        if (!um) return;
        if (k == KeyEvent.KEYCODE_BUTTON_B || k == KeyEvent.KEYCODE_BACK) saiEnvio(); else if (semRede && (k == KeyEvent.KEYCODE_BUTTON_A || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_DPAD_CENTER)) wifi();
    }
    /** Capa, logotipo e imagem de fundo do jogo. */
    private void artes(Dados.Item i) {
        Lista l = new Lista(); l.titulo = getString(R.string.artes) + "\n" + i.nome; l.item = i; l.volta = this::opcoes;
        for (int t = 0; t < (Pecas.temCartuchoReal(i) ? 4 : 3); t++) { int q = t; l.mais(getString(ARTES[t]), t == Capas.CARTUCHO && "".equals(Capas.escolha(this, i)) ? getString(R.string.cart_modelo_v) + "  \u203a" : (t == Capas.CARTUCHO ? Capas.escolha(this, i) != null : Capas.escolhida(this, i, t).isFile()) ? getString(R.string.arte_sua) + "  \u203a" : "\u203a", () -> arte(i, q)); }
        mostra(l);
    }
    private static final int[] ARTES = {R.string.capa_do_jogo, R.string.arte_logo, R.string.arte_foto, R.string.cart_foto};
    private void arte(Dados.Item i, int q) {
        Runnable volta = () -> { artes(i); lista.sel = q; tela.abre = 1; };
        Lista e = new Lista(); e.titulo = getString(ARTES[q]) + "\n" + getString(R.string.arte_procura); e.item = i; e.volta = volta; e.mais(getString(R.string.voltar), volta); mostra(e);
        capas.candidatas(i, q, k -> runOnUiThread(() -> {
            if (lista != e) return;
            Lista l = new Lista(); l.item = i; l.volta = volta;
            l.titulo = getString(ARTES[q]) + "\n" + getString(q == Capas.LOGO ? R.string.arte_onde_logo : q == Capas.FOTO ? R.string.arte_onde_foto : q == Capas.CARTUCHO ? k.isEmpty() ? R.string.cart_nenhuma : R.string.cart_onde : k.isEmpty() ? R.string.capa_nenhuma : R.string.capa_escolha);
            l.mais(getString(R.string.arte_web), "\u203a", () -> { paraCapa = i; paraTipo = q; startActivityForResult(new Intent(this, Arte.class).putExtra("nome", i.nome).putExtra("sis", i.sis.nome).putExtra("tipo", q), 3); });
            Intent t = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
            if (t.resolveActivity(getPackageManager()) != null) l.mais(getString(R.string.capa_imagem), () -> { paraCapa = i; paraTipo = q; startActivityForResult(t, 1); });
            boolean modelo = q == Capas.CARTUCHO && "".equals(Capas.escolha(this, i));
            if (q == Capas.CARTUCHO && !modelo) l.mais(getString(R.string.cart_modelo), () -> { Capas.automatico(this, i); File s = Capas.semFoto(this, i); s.getParentFile().mkdirs(); try { s.createNewFile(); } catch (java.io.IOException x) { Log.w(LOG, "sem foto", x); } novaArte(i, q); });
            if (q == Capas.CARTUCHO ? Capas.escolhida(this, i, q).exists() || Capas.escolhida(this, i, Capas.ETIQUETA).exists() || Capas.semFoto(this, i).exists() : Capas.escolhida(this, i, q).exists()) l.mais(getString(R.string.capa_auto), () -> { if (q == Capas.CARTUCHO) Capas.automatico(this, i); else Capas.escolhida(this, i, q).delete(); novaArte(i, q); });
            for (String[] x : k) { l.grupo(getString(R.string.g_sugestoes)); l.mais(x[1], () -> { avisoCurto(getString(R.string.arte_baixando)); capas.escolhe(i, q, x, null, ok -> runOnUiThread(() -> fimCapa(i, q, ok))); }); }
            lista = l; tela.invalidate();
        }));
    }
    private int paraTipo;
    private void fimCapa(Dados.Item i, int q, boolean ok) { avisoCurto(ok ? q == Capas.CAPA ? null : getString(R.string.arte_salva) : getString(R.string.arte_falhou)); if (ok) novaArte(i, q); }
    private void novaArte(Dados.Item i, int q) {
        if (q == Capas.CAPA) { novaCapa(i); return; }
        String k = q + i.chave; figuras.remove(k); figuras.remove("escolha" + i.chave); cache.remove(k); pedidas.remove(k); ultimas.remove(i.chave); tela.chaveF = null; lista = null;
        for (String x : cache.snapshot().keySet()) if (x.startsWith("peca" + i.chave)) { cache.remove(x); pedidas.remove(x); }
        tela.invalidate();
    }
    /** A imagem velha so sai quando a lista nova chega: antes disso a capa automatica voltaria para a memoria. */
    private void novaCapa(Dados.Item i) { figuras.remove(Capas.CARTUCHO + i.chave); figuras.remove("escolha" + i.chave); trocada = i.chave; le(true); }
    @Override protected void onActivityResult(int n, int r, Intent d) {
        super.onActivityResult(n, r, d); String k = paraPapel; paraPapel = null; if (n == 2 && r == RESULT_OK && k != null && d != null && d.getData() != null) { guardaPapel(k, d.getData()); return; }
        if (n == 4) { if (r == RESULT_OK) avisoCurto(getString(R.string.conta_ok)); return; }
        Dados.Item i = paraCapa; paraCapa = null;
        if ((n == 1 || n == 3) && r == RESULT_OK && i != null && d != null && d.getData() != null) { int q = paraTipo; capas.escolhe(i, q, null, d.getData(), ok -> runOnUiThread(() -> fimCapa(i, q, ok))); }
    }
    /** Faixa no rodape por alguns segundos; null apaga. */
    private void avisoCurto(String t) { tela.faixa = t; tela.faixaAte = SystemClock.uptimeMillis() + 4000; tela.invalidate(); if (t != null) h.postDelayed(tela::invalidate, 4050); }

    // ---- Cartuchos: estante

    private boolean naEstante() { return visao == CARTUCHOS && estante; }
    private void entra() { if (atual() == null) return; mexeu = true; estante = false; tela.pos = sel; tela.troca = .55f; tela.invalidate(); }
    private void sai() { mexeu = true; estante = true; tela.andar = -1; tela.troca = 0; tela.invalidate(); }
    /** Um sistema por vez, em fileira; da a volta so com um novo aperto. */
    private void naEstante(int d, boolean solta) {
        if (lista != null || secoes.isEmpty()) return; int n = secoes.size(), v = sec + d;
        if (v < 0 || v >= n) { if (!solta || n < 2) return; v = (v + n) % n; }
        vaiSecao(v, 0);
    }

    // ---- botoes

    private void anda(int d, boolean solta) {
        if (lista != null || secoes.isEmpty()) return;
        int n = secoes.get(sec).itens.size(); if (n == 0) return;
        int v = sel + d;
        if (v < 0 || v >= n) { if (!solta) return; v = v < 0 ? n - 1 : 0; tela.pos = v; tela.linha = -1; }   // da a volta so com um novo aperto
        mexeu = true; sel = v; tela.invalidate(); lugar();
    }
    private void lugar() { if (visao == CARTUCHOS) { h.removeCallbacks(guarda); h.postDelayed(guarda, 3000); } }
    /** Grade: uma linha acima ou abaixo; na borda, um novo aperto passa ao outro sistema. */
    private void linha(int d, boolean solta) {
        if (secoes.isEmpty()) return;
        int n = secoes.get(sec).itens.size(), v = sel + d * COL;
        if (v >= n && sel / COL < (n - 1) / COL) v = n - 1;
        if (v < 0 || v >= n) { if (solta) secao(d); return; }
        mexeu = true; sel = v; tela.invalidate();
    }
    /** L2/R2: proxima letra. */
    private void letra(int d) {
        if (lista != null || atual() == null) return;
        List<Dados.Item> l = secoes.get(sec).itens; char c = inicial(l.get(sel)); int i = sel;
        while (i + d >= 0 && i + d < l.size() && inicial(l.get(i)) == c) i += d;
        if (d < 0) { c = inicial(l.get(i)); while (i > 0 && inicial(l.get(i - 1)) == c) i--; }
        mexeu = true; sel = i; tela.pos = sel; tela.letra = String.valueOf(inicial(l.get(sel))); tela.letraAte = SystemClock.uptimeMillis() + 700; tela.invalidate(); h.postDelayed(tela::invalidate, 720);
    }
    private static char inicial(Dados.Item i) { return i.nome.isEmpty() ? ' ' : Character.toUpperCase(i.nome.charAt(0)); }
    private void secao(int d) { if (lista == null && secoes.size() > 1) vaiSecao((sec + d + secoes.size()) % secoes.size(), d); }
    /** Muda de sistema e volta ao jogo em que se estava nele. */
    private void vaiSecao(int v, int d) {
        Dados.Item a = atual(); if (a != null) lembra.put(secoes.get(sec).nome, a.chave);
        mexeu = true; sec = v; sel = 0; String k = lembra.get(secoes.get(sec).nome); List<Dados.Item> l = secoes.get(sec).itens;
        if (k != null && sec > 0) for (int i = 0; i < l.size(); i++) if (l.get(i).chave.equals(k)) sel = i;
        tela.pos = sel; tela.linha = -1; tela.troca = d; tela.mostrado = null; tela.invalidate(); lugar();
    }
    /** Mostra o item no sistema dele. */
    private void vaiPara(Dados.Item i) {
        estante = false;
        for (int k = 0; k < secoes.size(); k++) if (secoes.get(k).nome.equals(Dados.onde(this, i))) { lembra.put(secoes.get(k).nome, i.chave); vaiSecao(k, 1); lembra.put(secoes.get(k).nome, i.chave); int n = secoes.get(k).itens.indexOf(i); if (n >= 0) { sel = n; tela.pos = n; } return; }
        avisoCurto(getString(R.string.aba_oculta));
    }
    private void naLista(int d) { lista.sel = (lista.sel + d + lista.nomes.size()) % lista.nomes.size(); tela.invalidate(); }
    private void confirma() {
        if (lista != null) { Lista l = lista; lista = null; tela.invalidate(); l.acoes.get(l.sel).run(); if (lista != null) tela.abre = 1; }   // submenu: sem animar de novo
        else if (naEstante()) entra(); else aciona(atual());
    }
    private void fechaLista() { Lista l = lista; lista = null; tela.invalidate(); if (l.volta != null) { l.volta.run(); tela.abre = 1; } }

    // ---- busca

    private static int largura(int y, int x) { return y < 3 || x < 6 ? 1 : 2; }
    private void digita(String t) { busca.t = t; busca.r = 0; List<Dados.Item> l = new ArrayList<>(jogos); l.addAll(apps); busca.achados = Dados.procura(Dados.filtra(this, l, false), t); if (busca.achados.isEmpty()) busca.nos = false; tela.invalidate(); }
    private void apaga() { if (!busca.t.isEmpty()) digita(busca.t.substring(0, busca.t.length() - 1)); }
    private void tecla() {
        if (busca.nos) { Dados.Item i = busca.achados.get(busca.r); busca = null; vaiPara(i); aciona(i); return; }
        if (busca.y == 3 && busca.x >= 8) apaga();
        else if (busca.t.length() < 24) digita(busca.t + (busca.y == 3 && busca.x >= 6 ? ' ' : TECLAS[busca.y].charAt(busca.x)));
    }
    private void naBusca(int dx, int dy) {
        Busca b = busca;
        if (b.nos) { if (dy < 0 && b.r == 0) b.nos = false; else b.r = Math.max(0, Math.min(b.achados.size() - 1, b.r + dy)); }
        else if (dy > 0 && b.y == 3) { if (!b.achados.isEmpty()) { b.nos = true; b.r = 0; } }
        else { b.y = Math.max(0, b.y + dy); if (dx > 0) b.x = (b.x + largura(b.y, b.x)) % 10; else if (dx < 0) b.x = (b.x + 9) % 10; if (b.y == 3 && b.x >= 6) b.x = b.x / 2 * 2; }
        tela.invalidate();
    }
    private void botaoBusca(int k, boolean desce, boolean um) {
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT: if (desce) naBusca(-1, 0); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (desce) naBusca(1, 0); break;
            case KeyEvent.KEYCODE_DPAD_UP: if (desce) naBusca(0, -1); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (desce) naBusca(0, 1); break;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: if (um) tecla(); break;
            case KeyEvent.KEYCODE_BUTTON_X: case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_DEL: if (desce) apaga(); break;
            case KeyEvent.KEYCODE_BUTTON_Y: if (um && !busca.achados.isEmpty()) { Dados.Item i = busca.achados.get(busca.nos ? busca.r : 0); busca = null; vaiPara(i); } break;
            case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_BUTTON_START: if (um) { busca = null; tela.invalidate(); } break;
        }
    }

    /** Carrossel e Lista andam para cima e para baixo. */
    private boolean colunas() { return visao == CARROSSEL || visao == LISTA; }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        boolean desce = e.getAction() == KeyEvent.ACTION_DOWN, um = desce && e.getRepeatCount() == 0; int k = e.getKeyCode();
        if (scrapAceso && desce) { brilho(android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE); h.removeCallbacks(escurece); h.postDelayed(escurece, 8000); }   // mexeu: clareia e re-agenda o escurecer
        if (KeyEvent.isGamepadButton(k) || k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_DEL || k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_CENTER) if (busca != null) { botaoBusca(k, desce, um); return true; } else if (estudio != null) { noEstudio(k, desce, um); return true; } else if (envio != null && lista == null) { botaoEnvio(k, um); return true; }
        if (!pronta && (KeyEvent.isGamepadButton(k) || k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ENTER || k >= KeyEvent.KEYCODE_DPAD_UP && k <= KeyEvent.KEYCODE_DPAD_CENTER)) return true;   // ainda sem biblioteca
        if (tela.preso()) return true;   // peca entrando no encaixe
        if (lista != null) switch (k) {   // listas longas: de secao em secao
            case KeyEvent.KEYCODE_BUTTON_L1: case KeyEvent.KEYCODE_BUTTON_L2: case KeyEvent.KEYCODE_BUTTON_R1: case KeyEvent.KEYCODE_BUTTON_R2:
                if (desce) { lista.pula(k == KeyEvent.KEYCODE_BUTTON_L1 || k == KeyEvent.KEYCODE_BUTTON_L2 ? -1 : 1); tela.invalidate(); } return true;
        }
        if (naEstante() && lista == null) switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT: if (desce) naEstante(-1, um); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (desce) naEstante(1, um); return true;
            case KeyEvent.KEYCODE_DPAD_UP: if (um) naEstante(-1, true); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (um) naEstante(1, true); return true;
            case KeyEvent.KEYCODE_BUTTON_L2: case KeyEvent.KEYCODE_BUTTON_R2: if (desce) vaiSecao(Math.max(0, Math.min(secoes.size() - 1, sec + (k == KeyEvent.KEYCODE_BUTTON_L2 ? -4 : 4))), 0); return true;
        }
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_LEFT: if (colunas()) { if (um) secao(-1); } else if (desce) anda(-1, um); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (colunas()) { if (um) secao(1); } else if (desce) anda(1, um); return true;
            case KeyEvent.KEYCODE_DPAD_UP: if (lista != null) { if (desce) naLista(-1); } else if (colunas()) { if (desce) anda(-1, um); } else if (visao == GRADE) { if (desce) linha(-1, um); } else if (um) secao(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (lista != null) { if (desce) naLista(1); } else if (colunas()) { if (desce) anda(1, um); } else if (visao == GRADE) { if (desce) linha(1, um); } else if (um) secao(1); return true;
            case KeyEvent.KEYCODE_BUTTON_L1: if (um) secao(-1); return true;
            case KeyEvent.KEYCODE_BUTTON_R1: if (um) secao(1); return true;
            case KeyEvent.KEYCODE_BUTTON_L2: if (desce) letra(-1); return true;
            case KeyEvent.KEYCODE_BUTTON_R2: if (desce) letra(1); return true;
            case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: if (um) confirma(); return true;
            case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BACK: if (um && lista != null) fechaLista(); else if (um && visao == CARTUCHOS && !estante) sai(); return true;
            case KeyEvent.KEYCODE_BUTTON_X: if (um && (lista == null || lista.sinais != null) && pronta) { lista = null; busca = new Busca(); tela.invalidate(); } return true;
            case KeyEvent.KEYCODE_BUTTON_Y: if (um) { if (lista != null && lista.y != null) lista.y.run(); else if (lista != null) { lista = null; tela.invalidate(); } else opcoes(); } return true;
            case KeyEvent.KEYCODE_BUTTON_SELECT: if (um && lista == null) sistemas(); return true;
            case KeyEvent.KEYCODE_BUTTON_START: case KeyEvent.KEYCODE_MENU: if (um) { if (lista != null) { lista = null; tela.invalidate(); } else menu(0); } return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ---- desenho

    private Bitmap imagem(Dados.Item i, int lado) {
        if (i.capa == null && i.pacote == null) { capas.pede(i, Capas.CAPA); return null; }
        Bitmap b = cache.get(i.chave);
        if (b == null && pedidas.add(i.chave)) imagens.execute(() -> {
            Bitmap n = null;
            try {
                if (i.pacote != null) {
                    Drawable d = getPackageManager().getActivityIcon(new ComponentName(i.pacote, i.atividade));
                    int t = lado * 6 / 10; n = Bitmap.createBitmap(t, t, Bitmap.Config.ARGB_8888); d.setBounds(0, 0, t, t); d.draw(new Canvas(n));
                } else {
                    BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeFile(i.capa, o);
                    int m = Math.max(o.outWidth, o.outHeight); o.inSampleSize = 1; while (m / (o.inSampleSize * 2) >= lado) o.inSampleSize *= 2;
                    o.inJustDecodeBounds = false; n = BitmapFactory.decodeFile(i.capa, o);
                    if (n != null && Math.max(n.getWidth(), n.getHeight()) > lado) { float f = lado / (float) Math.max(n.getWidth(), n.getHeight()); n = Bitmap.createScaledBitmap(n, Math.max(1, (int) (n.getWidth() * f)), Math.max(1, (int) (n.getHeight() * f)), true); }
                }
            } catch (Throwable x) { Log.w(LOG, "imagem " + i.chave, x); }
            Bitmap a = null, f = null; try { if (n != null) { f = Visual.fundo(n, i.pacote != null); a = i.pacote != null ? n : Visual.arredonda(n, lado * .05f); } } catch (Throwable x) { a = null; Log.w(LOG, "imagem " + i.chave, x); }
            Bitmap r = a, z = f; runOnUiThread(() -> { if (r != null) { fundos.put(i.chave, z); cache.put(i.chave, r); pedidas.remove(i.chave); tela.invalidate(); } });   // falha: nao tenta de novo ate a memoria ser limpa
        });
        return b;
    }

    /** Jogo ou app como objeto (visual Cartuchos). Enquanto a capa nao chega, vale a peca com o nome escrito. */
    private Bitmap peca(Dados.Item i) {
        if (i.capa == null && i.pacote == null) capas.pede(i, Capas.CAPA);
        String es = estilo(i); Pecas.Estilo e = Pecas.Estilo.le(es);
        boolean fisico = Pecas.temCartuchoReal(i); String esc = fisico ? escolhaCart(i) : null, et = esc == AUTO ? plana(i) : esc != null && !esc.isEmpty() && Capas.ehEtiqueta(esc) ? esc : null;
        boolean querReal = et == null && fisico && e.cor == 0 && e.acabamento == 0;
        String ct = querReal && esc != AUTO && !esc.isEmpty() ? esc : null;
        String lg = i.sis != null && ct == null && et == null && Pecas.querTitulo(i) ? logotipo(i) : null;
        String k = "peca" + i.chave + "|" + i.capa + "|" + es + "|" + lg + "|" + ct + "|" + et;
        Bitmap b = cache.get(k); if (b != null) { ultimas.put(i.chave, k); return b; }
        int alt = (int) (326 * tela.u), larg = (int) (380 * tela.u); boolean app = i.pacote != null; String de = i.capa;
        if (alt > 0 && pedidas.add(k)) imagens.execute(() -> {
            Bitmap n = null, f = null;
            try {
                Bitmap m = null;
                if (app) { Drawable d = getPackageManager().getActivityIcon(new ComponentName(i.pacote, i.atividade)); m = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888); d.setBounds(0, 0, 192, 192); d.draw(new Canvas(m)); }
                else if (de != null) {
                    BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeFile(de, o);
                    int l = Math.min(o.outWidth, o.outHeight); o.inSampleSize = 1; while (l / (o.inSampleSize * 2) >= 300) o.inSampleSize *= 2; o.inJustDecodeBounds = false; m = BitmapFactory.decodeFile(de, o);
                }
                if (m != null) f = Visual.fundo(m, app);
                Bitmap real = ct != null ? BitmapFactory.decodeFile(ct) : null;
                if (real != null) {
                    if (f == null) f = Visual.fundo(real, false);
                    n = Pecas.cartuchoReal(real, larg, alt);
                    real.recycle();
                } else { Bitmap pl = et == null ? null : BitmapFactory.decodeFile(et); Pecas.leFamicom(i, pl, et); n = Pecas.monta(this, i, m, lg == null ? null : BitmapFactory.decodeFile(lg), pl, e, larg, alt); }
            } catch (Throwable x) { Log.w(LOG, "peca " + i.chave, x); }
            Bitmap r = n, z = f; runOnUiThread(() -> { if (r != null) { if (z != null) fundos.put(i.chave, z); cache.put(k, r); pedidas.remove(k); tela.invalidate(); } });
        });
        String u = ultimas.get(i.chave); return u == null ? null : cache.get(u);   // a anterior, ate a nova ficar pronta
    }
    private final java.util.Map<String, String> ultimas = new java.util.HashMap<>();
    /** Arquivo do logotipo, ou nulo enquanto nao chega (ou se nao existe). */
    private String logotipo(Dados.Item i) {
        String k = Capas.LOGO + i.chave, f = figuras.get(k);
        if (f == null) { File x = Capas.vale(this, i, Capas.LOGO); if (x.isFile()) figuras.put(k, f = x.getPath()); else capas.pede(i, Capas.LOGO); }
        return f == null || f.isEmpty() ? null : f;
    }
    private static final String AUTO = "auto";
    /** O que o usuario escolheu para este cartucho: arquivo da foto, vazio (usar a capa) ou AUTO. */
    private String escolhaCart(Dados.Item i) { String k = "escolha" + i.chave, f = figuras.get(k); if (f == null) { f = Capas.escolha(this, i); figuras.put(k, f = f == null ? AUTO : f); } return f; }
    /** Etiqueta original (ScreenScraper), ou nulo enquanto nao chega: ate la (ou se nao existir) vale a capa. */
    private String plana(Dados.Item i) {
        String k = Capas.ETIQUETA + i.chave, f = figuras.get(k);
        if (f == null) { File x = Capas.arquivo(this, i, Capas.ETIQUETA); if (x.isFile()) figuras.put(k, f = x.getPath()); else capas.pede(i, Capas.ETIQUETA); }
        return f == null || f.isEmpty() ? null : f;
    }
    /** Disco original do jogo, ou nulo enquanto nao chega (ou se nao existe): vale o disco comum. */
    private Bitmap ultimoDisco; private String discoDeQuem;
    private Bitmap discoDe(Dados.Item i) {
        String de = plana(i), k = "disco" + i.chave; if (de == null) return null; Bitmap b = cache.get(k); if (b != null || !pedidas.add(k)) return b;
        imagens.execute(() -> {
            Bitmap n = null; try { Bitmap a = BitmapFactory.decodeFile(de); if (a != null) n = Pecas.disco(i, a); } catch (Throwable x) { Log.w(LOG, k, x); }
            Bitmap r = n; runOnUiThread(() -> { if (r != null) { cache.put(k, r); pedidas.remove(k); tela.invalidate(); } });
        });
        return null;
    }
    /** Logotipo ou foto do jogo (visual Carrossel), ja no aparelho ou pedido a internet. */
    private Bitmap figura(Dados.Item i, int tipo) {
        if (i.sis == null) return null;
        String k = tipo + i.chave, f = figuras.get(k); Bitmap b = cache.get(k); if (b != null) return b;
        if (f == null) { File x = Capas.vale(this, i, tipo); if (!x.isFile()) { capas.pede(i, tipo); return null; } figuras.put(k, f = x.getPath()); }
        if (f.isEmpty() || !pedidas.add(k)) return null;
        String de = f;
        imagens.execute(() -> {
            Bitmap n = null; try { n = BitmapFactory.decodeFile(de); if (n != null) n.prepareToDraw(); } catch (Throwable x) { Log.w(LOG, "figura " + k, x); }
            Bitmap r = n; runOnUiThread(() -> { pedidas.remove(k); if (r != null) cache.put(k, r); else figuras.put(k, ""); tela.invalidate(); });
        });
        return null;
    }

    private class Tela extends View {
        private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF r = new RectF();
        private final Typeface forte = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        float pos, linha = -1, troca, abre = 1; String letra, faixa, detK; long letraAte, faixaAte; private String detV;
        private final List<RectF> alvos = new ArrayList<>(); private final List<Runnable> toques = new ArrayList<>();   // dicas do rodape tocaveis
        // troca: secao entrando (-1 ou 1 ate 0); abre: lista aparecendo (0 a 1)
        private Bitmap antesF, agoraF; private String chaveF; private float mistura = 1, some = 1;
        private final Bitmap sombra = Visual.sombra();
        private final java.util.Map<String, Bitmap> icones = new java.util.HashMap<>();
        private final LinearGradient veu = new LinearGradient(0, 0, 0, 720, new int[]{0xB00B0E14, 0x590B0E14, 0x730B0E14, 0xE60B0E14}, new float[]{0, .3f, .66f, 1}, Shader.TileMode.CLAMP);
        /** Os papeis GB ja nascem com o meio calmo: escurecer como uma foto apagaria o desenho e a cor. */
        private final LinearGradient veuGb = new LinearGradient(0, 0, 0, 720, new int[]{0x4D0B0E14, 0x400B0E14, 0x400B0E14, 0x800B0E14}, new float[]{0, .25f, .66f, 1}, Shader.TileMode.CLAMP);
        private final LinearGradient veuLeve = new LinearGradient(0, 0, 0, 720, new int[]{0x730B0E14, 0x140B0E14, 0x1F0B0E14, 0xBF0B0E14}, new float[]{0, .3f, .66f, 1}, Shader.TileMode.CLAMP);
        private final LinearGradient veuFoto = new LinearGradient(0, 0, 0, 720, new int[]{0xC00B0E14, 0xA60B0E14, 0x590B0E14, 0x660B0E14, 0xCC0B0E14}, new float[]{0, .18f, .32f, .68f, .84f}, Shader.TileMode.CLAMP);
        private float u, w, a, x0, y0, sobra;   // sobra: de cada lado do quadrado central, em telas deitadas
        private long antes, toque;
        private boolean arrasta;
        /** Jogo da capa (Lista) e da foto (Carrossel): so acompanha a escolha quando ela para, para rolar sem abrir uma imagem por jogo. */
        Dados.Item mostrado; private String parou; private long desde;
        private Dados.Secao pronto; private final List<Character> iniciais = new ArrayList<>(); private final List<Integer> primeiros = new ArrayList<>(); private Set<String> favoritos = new HashSet<>(); private boolean mistura2;
        private final Typeface pesada = Typeface.create("sans-serif-black", Typeface.NORMAL);
        private final RadialGradient luz = new RadialGradient(0, 0, 1, new int[]{0x38FFFFFF, 0x14C8DCFF, 0}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP);

        private int m(int normal, int cheio) { return cheia ? cheio : normal; }
        Tela() { super(Inicio.this); cheia = Dados.pref(Inicio.this).getBoolean("telaCheia", false); setFocusable(true); setFocusableInTouchMode(true); setDefaultFocusHighlightEnabled(false); }
        private void texto(Canvas c, String t, float x, float y, float tam, int cor, Paint.Align al, float max) {
            p.setTextSize(tam * u); p.setColor(cor); p.setTextAlign(al);
            c.drawText(max > 0 ? TextUtils.ellipsize(t, p, max, TextUtils.TruncateAt.END).toString() : t, x, y, p);
        }
        private void bloco(Canvas c, String t, float cx, float cy, float larg, float tam, int cor, int linhas) {
            p.setTextAlign(Paint.Align.LEFT); p.setTextSize(tam * u); p.setColor(cor);
            StaticLayout s = StaticLayout.Builder.obtain(t, 0, t.length(), p, (int) larg).setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(linhas).setEllipsize(TextUtils.TruncateAt.END).build();
            c.save(); c.translate(cx - larg / 2, cy - s.getHeight() / 2f); s.draw(c); c.restore();
        }

        @Override protected void onDraw(Canvas c) {
            a = getHeight(); u = Math.min(getWidth(), a) / 720f; w = Math.min(getWidth(), Math.max(a, 720 * u)); sobra = (getWidth() - w) / 2;
            c.drawColor(0xFF0B0E14);
            long t = SystemClock.uptimeMillis(); float dt = antes == 0 ? 16 : Math.min(48, t - antes);
            boolean anima = Math.abs(sel - pos) > .004f;
            if (anima) pos += (sel - pos) * (1 - (float) Math.exp(-dt / 55f)); else pos = sel;
            if (Math.abs(troca) > .01f) { troca *= (float) Math.exp(-dt / 70f); anima = true; } else troca = 0;
            Dados.Item agora = pronta ? atual() : null;
            if (agora == null) mostrado = null;
            else {
                if (!agora.chave.equals(parou)) { parou = agora.chave; desde = t; if (mostrado != null) postInvalidateDelayed(190); }
                if (mostrado == null || mostrado.chave.equals(agora.chave) || t - desde >= 180) mostrado = agora;
            }
            if ((visao == GRADE || visao == LISTA) && pronta) {
                int q = secoes.get(sec).itens.size(), li = (q + COL - 1) / COL; float alvo = visao == LISTA ? Math.max(0, Math.min(sel - LINHAS / 2, q - LINHAS)) : Math.max(0, Math.min(sel / COL - 1, li - LIN));
                if (linha < 0) linha = alvo; else if (Math.abs(alvo - linha) > .004f) { linha += (alvo - linha) * (1 - (float) Math.exp(-dt / 55f)); anima = true; } else linha = alvo;
            }
            if (lista != null && abre < 1) { abre = Math.min(1, abre + dt / 130f); anima = true; }
            some = 1 - Math.abs(troca);
            if (visao == CARTUCHOS && pronta && avanca(dt)) anima = true;
            if (pronta) { w += 2 * sobra; if (fundo(c, dt)) anima = true; w -= 2 * sobra; }
            antes = anima ? t : 0;
            c.translate(sobra, (a - 720 * u) / 2);
            p.setTypeface(Typeface.DEFAULT);
            if (!pronta) { abertura(c, t); return; }
            boolean hora = !cheia || lista != null, carga = bateria >= 0 && (hora || bateria <= 15 && !carregando);   // na tela cheia ocupam o lugar das secoes vizinhas
            c.save(); if (cheia) c.translate(0, 22 * u);
            if (hora) { p.setTypeface(forte); texto(c, DateFormat.getTimeFormat(Inicio.this).format(new Date()), 32 * u, 52 * u, 27, 0xFFDDE3EC, Paint.Align.LEFT, 0); p.setTypeface(Typeface.DEFAULT); }
            if (carga) barraBateria(c);
            c.restore();
            if (!cheia && capas.baixando && capas.total > 1) baixando(c);

            Dados.Secao s = secoes.get(sec); int n = secoes.size();
            if (estudio != null) { alvos.clear(); toques.clear(); estudio(c); porCima(c, t); if (anima) postInvalidateOnAnimation(); return; }
            if (envio != null) { alvos.clear(); toques.clear(); envio(c); porCima(c, t); return; }
            if (naEstante()) { alvos.clear(); toques.clear(); estante(c); if (jogos.isEmpty() && lista == null) semJogos(c, m(604, 644)); porCima(c, t); if (anima) postInvalidateOnAnimation(); return; }
            p.setTypeface(forte);
            float li = 64 * u, tx = troca * 60 * u;
            p.setTextSize(38 * u); float cabe = 328 * u - li, tn = Math.min(38, 38 * cabe / p.measureText(s.nome)); p.setTextSize(tn * u); float lt2 = p.measureText(s.nome), xi = w / 2 - (lt2 + li) / 2 + tx;
            simbolo(c, s, xi + 26 * u, m(108, 64) * u, 52 * u, 42 * u, (int) (255 * some) << 24 | 0xF0F4FA);
            texto(c, s.nome, xi + li, (m(108, 64) + tn * .36f) * u, tn, (int) (255 * some) << 24 | 0xF0F4FA, Paint.Align.LEFT, cabe + 2);
            p.setTypeface(Typeface.DEFAULT);
            if (n > 1) {
                if (!cheia || !hora) texto(c, secoes.get((sec + n - 1) % n).nome, 32 * u, m(120, 73) * u, 23, 0x99E6ECF5, Paint.Align.LEFT, 145 * u);
                if (!cheia || !carga) texto(c, secoes.get((sec + 1) % n).nome, w - 32 * u, m(120, 73) * u, 23, 0x99E6ECF5, Paint.Align.RIGHT, 145 * u);
            }
            alvos.clear(); toques.clear();
            Dados.Item it = atual();
            if (visao == GRADE) quadro(c, s); else if (visao == CARROSSEL) carrossel(c, s); else if (visao == LISTA) linhas(c, s); else if (visao == CARTUCHOS) cartuchos(c, s); else {
                for (int i = Math.max(0, (int) pos - 2); i <= Math.min(s.itens.size() - 1, (int) pos + 3); i++) if (i != sel) cartao(c, s.itens.get(i), i - pos);
                if (sel < s.itens.size()) cartao(c, s.itens.get(sel), sel - pos);
            }
            if (it != null) {
                String[] v = Dados.ativo(Inicio.this); boolean aberto = v != null && v[1].equals(it.chave);
                String d = esperando != null ? getString(R.string.abrindo) : detalhe(s, it, aberto);
                p.setTypeface(forte);
                if (colunas()) resumo(c, it, d, aberto || esperando != null); else if (visao == GRADE) texto(c, it.nome, w / 2, m(636, 704) * u, 28, 0xFFFFFFFF, Paint.Align.CENTER, w - 60 * u);
                else if (visao == CARTUCHOS) { if (enc < .02f) { texto(c, it.nome, w / 2, m(525, 555) * u, 30, (int) (255 * some) << 24 | 0xFFFFFF, Paint.Align.CENTER, w - 60 * u); p.setTypeface(Typeface.DEFAULT); texto(c, d, w / 2, m(554, 584) * u, 21, aberto || esperando != null ? 0xFF8CC8F5 : 0xB3E6ECF5, Paint.Align.CENTER, w - 60 * u); } }
                else bloco(c, it.nome, w / 2, m(556, 600) * u, w - 80 * u, 34, 0xFFFFFFFF, 2);
                p.setTypeface(Typeface.DEFAULT);
                if (visao == FILA || visao == GRADE && (aberto || esperando != null)) texto(c, d, w / 2, (visao == GRADE ? m(146, 108) : m(622, 672)) * u, visao == GRADE ? 20 : 23, aberto || esperando != null ? 0xFF8CC8F5 : 0xB3E6ECF5, Paint.Align.CENTER, w - 60 * u);
                if (!cheia && lista == null && busca == null) dicas(c, "A", getString(aberto ? R.string.continuar : it.sis != null || it.jogo ? R.string.jogar : R.string.abrir), (Runnable) Inicio.this::confirma,
                        visao == CARTUCHOS ? "B" : "X", getString(visao == CARTUCHOS ? R.string.estante : R.string.buscar), visao == CARTUCHOS ? (Runnable) Inicio.this::sai : (Runnable) () -> { busca = new Busca(); invalidate(); }, "Y", getString(R.string.opcoes), (Runnable) Inicio.this::opcoes, "START", getString(R.string.menu), (Runnable) () -> menu(0));
            }
            if (jogos.isEmpty() && lista == null) semJogos(c, visao == CARTUCHOS ? m(154, 112) : visao >= CARROSSEL ? m(143, 104) : m(160, 112));
            porCima(c, t);
            if (anima) postInvalidateOnAnimation();
        }
        private void semJogos(Canvas c, float y) { texto(c, Environment.isExternalStorageManager() ? getString(R.string.copie) : getString(servico ? R.string.sem_acesso : R.string.acesso), w / 2, y * u, 22, 0xFF7C8796, Paint.Align.CENTER, w - 60 * u); }
        /** Letra do salto, busca, menus e avisos, sobre qualquer visual. */
        private void porCima(Canvas c, long t) {
            if (letra != null) {
                if (t < letraAte) { r.set(w / 2 - 70 * u, 270 * u, w / 2 + 70 * u, 410 * u); p.setColor(0xD90B0E14); c.drawRoundRect(r, 28 * u, 28 * u, p); p.setTypeface(forte); texto(c, letra, w / 2, 372 * u, 88, 0xFFFFFFFF, Paint.Align.CENTER, 0); p.setTypeface(Typeface.DEFAULT); }
                else letra = null;
            }
            if (busca != null) busca(c);
            if (lista != null) lista(c);
            if (faixa != null) {
                if (t < faixaAte) { r.set(110 * u, 20 * u, w - 110 * u, 76 * u); p.setColor(0xFF24507A); c.drawRoundRect(r, 28 * u, 28 * u, p); texto(c, faixa, w / 2, 56 * u, 24, 0xFFFFFFFF, Paint.Align.CENTER, w - 260 * u); }
                else faixa = null;
            }
        }
        /** Artes chegando da internet: anel com a parte feita e quantas ja foram. */
        /** Barra do topo: percentual + icone de bateria, com carga e raio ao carregar. */
        private long abriu;
        /** Enquanto os jogos sao lidos: o mesmo quadro final da animacao de inicio do GBDroid (src/inicio/gera.py), com o nome GBHome. So fala se demorar. */
        private void abertura(Canvas c, long t) {
            if (abriu == 0) abriu = t;
            float e = Math.min(1, (t - abriu) / 220f), x = w / 2, y = 285 * u, r = 78 * u, q = 22 * u; int al = (int) (255 * e);
            p.setStyle(Paint.Style.FILL); p.setColor(0x4A90CD | al / 5 << 24); c.drawRoundRect(x - r, y - r, x + r, y + r, q, q, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(7 * u); p.setColor(0x4A90CD | al << 24); c.drawRoundRect(x - r, y - r, x + r, y + r, q, q, p);
            p.setStyle(Paint.Style.FILL); p.setColor(0xF0F4FA | al << 24); c.drawRoundRect(x + r - 40 * u, y - r + 20 * u, x + r - 20 * u, y - r + 40 * u, 6 * u, 6 * u, p);
            p.setTypeface(forte); texto(c, getString(R.string.app_inicio), x, 478 * u, 62, 0xF0F4FA | al << 24, Paint.Align.CENTER, 0); p.setTypeface(Typeface.DEFAULT);
            p.setColor(0x1C2430 | al << 24); c.drawRoundRect(x - 100 * u, 530 * u, x + 100 * u, 534 * u, 2 * u, 2 * u, p);
            float k = x + (-100 + 140 * (.5f - .5f * (float) Math.cos(2 * Math.PI * (t - abriu) / 1600))) * u;
            p.setColor(0x4A90CD | al << 24); c.drawRoundRect(k, 530 * u, k + 60 * u, 534 * u, 2 * u, 2 * u, p);
            if (t - abriu > 4000) texto(c, getString(R.string.procurando), x, 600 * u, 26, 0xFF96A2B4, Paint.Align.CENTER, 0);
            postInvalidateOnAnimation();
        }
        private void barraBateria(Canvas c) {
            int b = Math.max(0, Math.min(100, bateria)), cor = carregando ? 0xFF7FD0A0 : b <= 15 ? 0xFFE0655C : 0xFFB4BCC8;
            float bx = w - 32 * u, cy = 43 * u, bw = 42 * u, bh = 21 * u, ex = bx - bw, corpo = bw - 5 * u;
            p.setColor(cor); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.4f * u);
            r.set(ex, cy - bh / 2, ex + corpo, cy + bh / 2); c.drawRoundRect(r, 5 * u, 5 * u, p);
            p.setStyle(Paint.Style.FILL);
            r.set(ex + corpo + 2 * u, cy - 5 * u, bx, cy + 5 * u); c.drawRoundRect(r, 2 * u, 2 * u, p);   // polo
            float dentro = corpo - 8 * u; r.set(ex + 4 * u, cy - bh / 2 + 4 * u, ex + 4 * u + dentro * Math.max(4, b) / 100f, cy + bh / 2 - 4 * u); c.drawRoundRect(r, 2.5f * u, 2.5f * u, p);   // carga
            if (carregando) {   // raio recortado sobre a carga
                float mx = ex + corpo / 2; android.graphics.Path g = new android.graphics.Path();
                g.moveTo(mx + 2.5f * u, cy - 7 * u); g.lineTo(mx - 3.5f * u, cy + 1.5f * u); g.lineTo(mx - 0.5f * u, cy + 1.5f * u); g.lineTo(mx - 2.5f * u, cy + 7 * u); g.lineTo(mx + 3.5f * u, cy - 1.5f * u); g.lineTo(mx + 0.5f * u, cy - 1.5f * u); g.close();
                p.setColor(0xFF0B0E14); c.drawPath(g, p);
            }
            texto(c, b + "%", ex - 12 * u, 52 * u, 25, cor, Paint.Align.RIGHT, 0);
        }
        private void baixando(Canvas c) {
            String s = getString(R.string.artes_baixando, Math.min(capas.feitos + 1, capas.total), capas.total); p.setTypeface(Typeface.DEFAULT); p.setTextSize(22 * u); float l = p.measureText(s), x = w / 2 - (l + 36 * u) / 2, y = 43 * u;
            r.set(x - 16 * u, y - 21 * u, x + l + 54 * u, y + 21 * u); p.setColor(0x50101722); c.drawRoundRect(r, 21 * u, 21 * u, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3.4f * u); r.set(x, y - 11 * u, x + 22 * u, y + 11 * u); p.setColor(0x40FFFFFF); c.drawArc(r, 0, 360, false, p); p.setColor(0xFF6FB3EA); c.drawArc(r, -90, 360f * capas.feitos / capas.total, false, p); p.setStyle(Paint.Style.FILL);
            texto(c, s, x + 36 * u, y + 8 * u, 22, 0xFFB4BCC8, Paint.Align.LEFT, 0);
        }
        /** Linha abaixo do nome: posicao (ou sistema), tempo jogado e ultima vez. */
        private String detalhe(Dados.Secao s, Dados.Item i, boolean aberto) {
            String k = s.nome + sel + "/" + s.itens.size() + aberto + i.chave;
            if (!k.equals(detK)) { detK = k; detV = (aberto ? getString(R.string.andamento) : (i.sis != null || i.jogo) && !s.nome.equals(Dados.onde(Inicio.this, i)) ? Dados.onde(Inicio.this, i) : s.itens.size() > 1 ? getString(R.string.n_de_n, sel + 1, s.itens.size()) : "") + (i.sis != null || i.jogo ? Dados.tempo(Inicio.this, i) : ""); if (detV.startsWith("  \u2022  ")) detV = detV.substring(5); }
            return detV;
        }

        /** Fundo: a capa escolhida, desfocada e escura. So troca quando a lista para, para nao piscar ao rolar. */
        private boolean fundo(Canvas c, float dt) {
            String pap = visao == CARTUCHOS ? papelAtual() : "auto"; boolean fixo = !pap.equals("auto"); Bitmap pp = fixo ? papelPronto(pap) : null;
            Dados.Item i = visao >= CARROSSEL ? mostrado : atual(); boolean anda = false; if (visao == CARTUCHOS && i != null) peca(i);   // traz tambem o fundo
            comPapel = fixo;
            if (fixo) { if (pp != null && mistura >= 1 && !pap.equals(chaveF)) { chaveF = pap; if (pp != agoraF) { antesF = agoraF; agoraF = pp; mistura = 0; } } }
            else if (i != null && mistura >= 1 && Math.abs(sel - pos) < .3f) {
                Bitmap f = visao == CARROSSEL ? figura(i, Capas.FOTO) : null, b = f != null ? f : fundos.get(i.chave); String k = i.chave + (f != null ? 2 : b != null ? 1 : 0);
                if (visao == CARROSSEL && b == null) imagem(i, (int) (310 * u));   // sem foto, vale a capa desfocada
                if (!k.equals(chaveF)) {
                    if (b == null) { int cor = i.sis != null ? i.sis.cor : 0xFF2A3A52; b = fundos.get("cor" + cor); if (b == null) fundos.put("cor" + cor, b = Visual.cor(cor)); }
                    chaveF = k; if (b != agoraF) { antesF = agoraF; agoraF = b; mistura = 0; }
                }
            }
            if (mistura < 1) { mistura = Math.min(1, mistura + dt / 260f); anda = true; }
            r.set(0, 0, w, a); p.setDither(true);
            if (mistura < 1 && antesF != null) { p.setColor(0xFFFFFFFF); c.drawBitmap(antesF, meio(antesF), r, p); }
            if (agoraF != null) { p.setColor((int) (255 * mistura) << 24 | 0xFFFFFF); c.drawBitmap(agoraF, meio(agoraF), r, p); }
            if (mistura >= 1) antesF = null;
            c.save(); c.scale(w / 720, a / 720); p.setColor(0xFFFFFFFF); int esc = fixo ? escuro() : 1; boolean gb = pap.startsWith("gb_"); if (!gb || esc > 0) { p.setShader(gb ? esc == 1 ? veuGb : veu : esc == 0 ? veuLeve : veu); c.drawRect(0, 0, 720, 720, p); p.setShader(null); } if (esc == 2 && !gb) { p.setColor(0x660B0E14); c.drawRect(0, 0, 720, 720, p); p.setColor(0xFFFFFFFF); } if (visao == CARROSSEL) { p.setShader(veuFoto); c.drawRect(0, 0, 720, 720, p); p.setShader(null); } c.restore();
            return anda;
        }
        private final Rect corte = new Rect();
        /** Parte central da imagem, na proporcao da tela. */
        private Rect meio(Bitmap b) {
            float k = Math.min(b.getWidth() / w, b.getHeight() / a); int lw = Math.round(w * k), lh = Math.round(a * k), x = (b.getWidth() - lw) / 2, y = (b.getHeight() - lh) / 2;
            corte.set(x, y, x + lw, y + lh); return corte;
        }
        /** Icone do sistema sem deformar; recentes, favoritos e apps ganham um desenho simples na cor do texto. */
        private void simbolo(Canvas c, Dados.Secao s, float cx, float cy, float larg, float alt, int cor) {
            Bitmap b = icone(s);
            if (b != null) {
                float k = Math.min(larg / b.getWidth(), alt / b.getHeight()), lw = b.getWidth() * k / 2, lh = b.getHeight() * k / 2;
                r.set(cx - lw, cy - lh, cx + lw, cy + lh); p.setColor(cor | 0xFFFFFF); c.drawBitmap(b, null, r, p); return;
            }
            float t = alt * .42f; p.setColor(cor);
            if (s.nome.equals(getString(R.string.favoritos))) {
                estrela(c, cx, cy, t * 1.1f);
            } else if (s.nome.equals(getString(R.string.recentes))) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(t * .2f); p.setStrokeCap(Paint.Cap.ROUND);
                c.drawCircle(cx, cy, t * .92f, p); c.drawLine(cx, cy, cx, cy - t * .5f, p); c.drawLine(cx, cy, cx + t * .38f, cy + t * .2f, p); p.setStyle(Paint.Style.FILL);
            } else if (s.nome.equals(getString(R.string.jogos_android))) {   // cabeca do robo, com os olhos vazados
                float e = t * 1.05f, base = cy + t * .55f; caminho.rewind(); caminho.setFillType(android.graphics.Path.FillType.EVEN_ODD);
                r.set(cx - e, base - e, cx + e, base + e); caminho.addArc(r, 180, 180); caminho.close(); caminho.addCircle(cx - e * .42f, base - e * .38f, e * .11f, android.graphics.Path.Direction.CW); caminho.addCircle(cx + e * .42f, base - e * .38f, e * .11f, android.graphics.Path.Direction.CW);
                c.drawPath(caminho, p); caminho.setFillType(android.graphics.Path.FillType.WINDING); p.setStrokeWidth(t * .14f); p.setStrokeCap(Paint.Cap.ROUND);
                for (int k = -1; k < 2; k += 2) c.drawLine(cx + k * e * .5f, base - e * .82f, cx + k * e * .74f, base - e * 1.24f, p);
            } else for (int k = 0; k < 4; k++) { float x = cx + (k % 2 == 0 ? -t * .5f : t * .5f), y = cy + (k < 2 ? -t * .5f : t * .5f), q = t * .38f; r.set(x - q, y - q, x + q, y + q); c.drawRoundRect(r, q * .4f, q * .4f, p); }
        }
        private final android.graphics.Path caminho = new android.graphics.Path();
        private void estrela(Canvas c, float cx, float cy, float t) {
            caminho.rewind();
            for (int k = 0; k < 10; k++) { double g = Math.PI * (k / 5.0 - .5); float q = k % 2 == 0 ? t : t * .44f, x = cx + q * (float) Math.cos(g), y = cy + q * (float) Math.sin(g); if (k == 0) caminho.moveTo(x, y); else caminho.lineTo(x, y); }
            caminho.close(); c.drawPath(caminho, p);
        }
        private Bitmap icone(Dados.Secao s) {
            Sistemas.Sistema x = s.itens.isEmpty() ? null : s.itens.get(0).sis; if (x == null || !x.nome.equals(s.nome)) return null;
            if (!icones.containsKey(x.id)) { int k = Visual.icone(x.id); icones.put(x.id, k == 0 ? null : BitmapFactory.decodeResource(getResources(), k)); }
            return icones.get(x.id);
        }

        /** Rodape: botao, texto e acao, de tres em tres. Tambem respondem ao toque. */
        private void dicas(Canvas c, Object... q) {
            float tam = 21, tot = 0; p.setTextSize(tam * u); float[] bt = new float[q.length / 3], tx = new float[q.length / 3];
            for (int k = 0; k < bt.length; k++) { p.setTextSize(17 * u); String b = (String) q[k * 3]; bt[k] = b.length() == 1 ? 32 * u : p.measureText(b) + 20 * u; p.setTextSize(tam * u); tx[k] = p.measureText((String) q[k * 3 + 1]); tot += bt[k] + 9 * u + tx[k]; }
            float vao = Math.min(30 * u, (w - 40 * u - tot) / Math.max(1, bt.length - 1)), x = (w - tot - vao * (bt.length - 1)) / 2, y = 680 * u;
            for (int k = 0; k < bt.length; k++) {
                r.set(x, y - 23 * u, x + bt[k], y + 9 * u); p.setColor(0x33FFFFFF); c.drawRoundRect(r, 16 * u, 16 * u, p);
                p.setTypeface(forte); texto(c, (String) q[k * 3], x + bt[k] / 2, y, ((String) q[k * 3]).length() == 1 ? 20 : 16, 0xFFF0F4FA, Paint.Align.CENTER, 0); p.setTypeface(Typeface.DEFAULT);
                texto(c, (String) q[k * 3 + 1], x + bt[k] + 9 * u, y, tam, 0xFFD5DAE2, Paint.Align.LEFT, 0);
                alvos.add(new RectF(x - vao / 2, y - 40 * u, x + bt[k] + 9 * u + tx[k] + vao / 2, y + 40 * u)); toques.add((Runnable) q[k * 3 + 2]);
                x += bt[k] + 9 * u + tx[k] + vao;
            }
        }

        private void quadro(Canvas c, Dados.Secao s) {
            int n = s.itens.size(), li = (n + COL - 1) / COL;
            c.save(); c.clipRect(0, m(148, 106) * u, w, m(606, 676) * u);
            for (int k = Math.max(0, (int) linha * COL); k < Math.min(n, ((int) linha + LIN + 1) * COL); k++) if (k != sel) celula(c, s.itens.get(k), k);
            if (sel < n) celula(c, s.itens.get(sel), sel);
            c.restore();
            if (li > LIN) { float h0 = m(440, 550) * u, b = h0 * LIN / li, y = m(158, 116) * u + (h0 - b) * linha / (li - LIN); r.set(w - 9 * u, y, w - 5 * u, y + b); p.setColor(0x66FFFFFF); c.drawRoundRect(r, 2 * u, 2 * u, p); }
        }
        private void celula(Canvas c, Dados.Item i, int k) {
            boolean f = k == sel; desenha(c, i, (24 + 84 + k % COL * 168 + troca * 220) * u, (m(232, 198) + (k / COL - linha) * m(152, 192)) * u, (f ? m(134, 156) : m(126, 146)) * u, (f ? 1 : .72f) * some, f ? some : 0);
        }

        // ---- Carrossel: logotipos numa coluna, o escolhido inteiro no centro

        private void carrossel(Canvas c, Dados.Secao s) {
            int n = s.itens.size(); if (n == 0) return;
            c.save(); c.translate(w / 2 + troca * 220 * u, m(350, 362) * u); c.scale(430 * u, 120 * u); p.setColor((int) (255 * some) << 24 | 0xFFFFFF); p.setShader(luz); c.drawCircle(0, 0, 1, p); p.setShader(null); c.restore();
            for (int i = Math.max(0, Math.round(pos) - 3); i <= Math.min(n - 1, Math.round(pos) + 3); i++) if (i != sel) letreiro(c, s.itens.get(i), i - pos);
            letreiro(c, s.itens.get(sel), sel - pos);
        }
        private void letreiro(Canvas c, Dados.Item i, float d) {
            float v = Math.abs(d), m = Math.min(1, v), q = Math.max(0, Math.min(1, v - 1)), f = 1 - .42f * m - .2f * q, forca = (1 - .4f * m - .35f * q) * Math.max(0, Math.min(1, 3 - v)) * some;
            float cy = m(350, 362) + Math.signum(d) * (m * 120 + Math.max(0, v - 1) * 68); if (forca <= .01f || v > 2.6f) return;
            int alfa = (int) (255 * forca) << 24; Bitmap b = i.sis != null ? figura(i, Capas.LOGO) : imagem(i, (int) (310 * u));
            c.save(); c.translate(w / 2 + troca * 220 * u, cy * u); c.scale(f, f);
            if (b != null && i.sis != null) {
                if (!b.hasMipMap()) b.setHasMipMap(true);
                float k = Math.min(520 * u / b.getWidth(), 134 * u / b.getHeight()), lw = b.getWidth() * k / 2, lh = b.getHeight() * k / 2;
                r.set(-lw, -lh, lw, lh); p.setColor(alfa | 0xFFFFFF); c.drawBitmap(b, null, r, p);
            } else if (i.sis == null || !tem(i)) {   // app, ou jogo sem logotipo: o nome
                float x = 0, larg = 540 * u; p.setTypeface(pesada);
                if (b != null) { p.setTextSize(40 * u); float tx = Math.min(p.measureText(i.nome), 420 * u); x = 58 * u; larg = 420 * u; r.set(-tx / 2 - 58 * u, -48 * u, -tx / 2 + 38 * u, 48 * u); p.setColor(alfa | 0xFFFFFF); c.drawBitmap(b, null, r, p); }
                p.setShadowLayer(6 * u, 0, 2 * u, alfa); bloco(c, i.nome, x, 0, larg, 40, alfa | 0xFFFFFF, 2); p.clearShadowLayer(); p.setTypeface(Typeface.DEFAULT);
            }
            c.restore();
        }
        /** O logotipo existe, mesmo que ainda esteja abrindo. */
        private boolean tem(Dados.Item i) { String f = figuras.get(Capas.LOGO + i.chave); return f != null && !f.isEmpty(); }

        // ---- Lista: so nomes, uma unica capa e as iniciais ao lado

        private void prepara(Dados.Secao s) {
            boolean solto = false; pronto = s; iniciais.clear(); primeiros.clear(); mistura2 = false; favoritos = new HashSet<>(Dados.lista(Inicio.this, "favoritos")); Sistemas.Sistema de = s.itens.isEmpty() ? null : s.itens.get(0).sis;
            for (int k = 0; k < s.itens.size(); k++) {
                Dados.Item i = s.itens.get(k); if (i.sis != de) mistura2 = true;
                char l = java.text.Normalizer.normalize(String.valueOf(inicial(i)), java.text.Normalizer.Form.NFD).charAt(0); if (!Character.isLetter(l)) l = '#';
                char u = iniciais.isEmpty() ? 0 : iniciais.get(iniciais.size() - 1); if (l == u) continue;
                if (l < u) solto = true; iniciais.add(l); primeiros.add(k);
            }
            if (solto || mistura2 || iniciais.size() < 3) { iniciais.clear(); primeiros.clear(); }   // recentes e favoritos nao estao em ordem
        }
        private static final int LX = 446;   private int ly() { return m(150, 106); } private int lh() { return m(54, 64); }   // topo e altura das linhas; comeco do painel da capa
        private void linhas(Canvas c, Dados.Secao s) {
            if (pronto != s) prepara(s);
            int n = s.itens.size(), z = iniciais.size(); float x0 = (z > 0 ? 58 : 24) * u, x1 = (LX - 16) * u, dx = troca * 220 * u, alt = LINHAS * lh() * u;
            c.save(); c.clipRect(0, ly() * u, w, ly() * u + alt); c.translate(dx, 0);
            float y = (ly() + (pos - linha) * lh()) * u; r.set(x0, y + 2 * u, x1, y + (lh() - 2) * u); p.setColor((int) (255 * some) << 24 | 0xEEF2F8); if (n > 0) c.drawRoundRect(r, 16 * u, 16 * u, p);
            for (int k = Math.max(0, (int) linha); k < Math.min(n, (int) linha + LINHAS + 2); k++) {
                Dados.Item i = s.itens.get(k); boolean f = Math.abs(k - pos) < .5f; float yk = (ly() + (k - linha) * lh() + lh() / 2f) * u, xr = x1 - 20 * u; int alfa = (int) (255 * some) << 24;
                if (favoritos.contains(i.chave) && !s.nome.equals(getString(R.string.favoritos))) { p.setColor(alfa | (f ? 0x3C4A5E : 0x8FA0B5)); estrela(c, xr - 9 * u, yk, 10 * u); xr -= 32 * u; }
                if (f) p.setTypeface(forte); texto(c, i.nome, x0 + 20 * u, yk + 9 * u, 25, alfa | (f ? 0x10151E : 0xDDE3EC), Paint.Align.LEFT, xr - x0 - 24 * u); p.setTypeface(Typeface.DEFAULT);
            }
            c.restore();
            if (z > 0) {   // iniciais existentes: a da vez em destaque; tocar ou arrastar pula para ela
                float h = Math.min(30 * u, alt / z), yi = ly() * u + (alt - h * z) / 2, tam = Math.min(18, h / u * .86f); int da = z - 1; while (da > 0 && primeiros.get(da) > sel) da--;
                for (int k = 0; k < z; k++) {
                    float yk = yi + (k + .5f) * h;
                    if (k == da) { p.setColor(0x38FFFFFF); c.drawCircle(32 * u, yk, Math.max(11 * u, h * .5f), p); p.setTypeface(forte); }
                    texto(c, iniciais.get(k).toString(), 32 * u, yk + tam * .36f * u, k == da ? Math.max(16, tam) : tam, k == da ? 0xFFFFFFFF : 0x99E6ECF5, Paint.Align.CENTER, 0); p.setTypeface(Typeface.DEFAULT);
                }
            }
            if (n > LINHAS) { float b = Math.max(24 * u, alt * LINHAS / n), yb = ly() * u + (alt - b) * linha / (n - LINHAS); r.set((LX - 10) * u, yb, (LX - 6) * u, yb + b); p.setColor(0x66FFFFFF); c.drawRoundRect(r, 2 * u, 2 * u, p); }
        }
        /** Dedo na barra de iniciais. */
        private boolean naBarra(float y) {
            int z = visao == LISTA ? iniciais.size() : 0; if (z == 0 || pronto != secoes.get(sec)) return false;
            float alt = LINHAS * lh() * u, h = Math.min(30 * u, alt / z); int k = Math.max(0, Math.min(z - 1, (int) ((y - ly() * u - (alt - h * z) / 2) / h))), v = primeiros.get(k);
            if (v == sel) return true;
            mexeu = true; sel = v; pos = v; letra = iniciais.get(k).toString(); letraAte = SystemClock.uptimeMillis() + 700; invalidate(); postInvalidateDelayed(720); return true;
        }
        /** Nome e dados do escolhido: embaixo no Carrossel, no painel da capa, a direita, na Lista. */
        private void resumo(Canvas c, Dados.Item i, String d, boolean aviso) {
            int cor = aviso ? 0xFF8CC8F5 : 0xB3E6ECF5;
            if (visao == CARROSSEL) {
                boolean l = i.sis != null && tem(i); if (l) texto(c, i.nome, w / 2, m(604, 662) * u, 28, 0xFFFFFFFF, Paint.Align.CENTER, w - 60 * u);
                p.setTypeface(Typeface.DEFAULT); texto(c, d, w / 2, (l ? m(636, 694) : m(620, 684)) * u, 21, cor, Paint.Align.CENTER, w - 60 * u); return;
            }
            float x0 = LX * u, x1 = w - 24 * u, cx = (x0 + x1) / 2; int larg = (int) (x1 - x0 - 28 * u);
            r.set(x0, ly() * u, x1, (ly() + LINHAS * lh()) * u); p.setColor(0x73141B26); c.drawRoundRect(r, 22 * u, 22 * u, p);
            if (mostrado != null) desenha(c, mostrado, cx, (ly() + 130) * u, 224 * u, 1, 0);
            p.setTypeface(forte); float y = (ly() + 262) * u; y += coluna(c, i.nome, cx, y, larg, 27, 0xFFFFFFFF, 4) + 10 * u;
            p.setTypeface(Typeface.DEFAULT); coluna(c, d.replace("  \u2022  ", "\n"), cx, y, larg, 20, cor, 4);
        }
        /** Texto centrado que cresce para baixo; devolve a altura. */
        private float coluna(Canvas c, String t, float cx, float y, int larg, float tam, int cor, int max) {
            p.setTextAlign(Paint.Align.LEFT); p.setTextSize(tam * u); p.setColor(cor);
            StaticLayout s = StaticLayout.Builder.obtain(t, 0, t.length(), p, larg).setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(max).setEllipsize(TextUtils.TruncateAt.END).build();
            c.save(); c.translate(cx - larg / 2f, y); s.draw(c); c.restore(); return s.getHeight();
        }

        // ---- Cartuchos: estante de sistemas, jogos como objetos e o encaixe embaixo

        static final int DESCE = 620, SOBE = 380;   // ms
        float andar = -1; private float enc; private int topo; private boolean dentro, comPapel; private String encaixado; private Bitmap base, frente, disco;
        private Bitmap recurso(int id) { BitmapFactory.Options o = new BitmapFactory.Options(); o.inScaled = false; return BitmapFactory.decodeResource(getResources(), id, o); }
        /** Comeca a descer. Falso: este visual nao tem encaixe agora, ou o Android esta sem animacoes. */
        boolean encaixa(Dados.Item i) {
            if (visao != CARTUCHOS || estante || lista != null || busca != null || atual() != i || !android.animation.ValueAnimator.areAnimatorsEnabled()) return false;
            if (encaixado == null) enc = 0; encaixado = i.chave; if (!dentro) efeitos.entra(h, DESCE); dentro = true; pos = sel; troca = 0; invalidate(); return true;
        }
        void ejeta() { if (dentro) { dentro = false; efeitos.sai(); invalidate(); } }
        boolean preso() { return dentro; }
        private boolean avanca(float dt) {
            boolean m = false; float alvo = dentro ? 1 : 0; Dados.Item i = atual();
            if (encaixado != null && !dentro && (i == null || estante || !encaixado.equals(i.chave))) { enc = 0; encaixado = null; }
            if (enc != alvo) { enc = dentro ? Math.min(1, enc + dt / DESCE) : Math.max(0, enc - dt / SOBE); m = true; if (enc == 0) encaixado = null; }
            if (!estante) return m;
            int n = secoes.size();   // a fileira e circular: anda sempre pelo lado mais curto
            if (andar < 0) andar = topo = sec;
            int d = Math.floorMod(sec - topo, n); if (n > 2 && d > n / 2) d -= n; else if (n <= 2) d = sec - topo;
            topo += d; if (n > 2) { if (topo < n) { topo += n; andar += n; } else if (topo >= 3 * n) { topo -= n; andar -= n; } }
            if (Math.abs(topo - andar) > .004f) { andar += (topo - andar) * (1 - (float) Math.exp(-dt / 60f)); m = true; } else andar = topo;
            return m;
        }
        private void envio(Canvas c) {
            Envio e = envio; c.drawColor(0xB30B0E14); p.setTypeface(forte); texto(c, getString(R.string.envio), w / 2, 118 * u, 34, 0xFFFFFFFF, Paint.Align.CENTER, w - 60 * u); p.setTypeface(Typeface.DEFAULT);
            if (semRede) {
                bloco(c, getString(R.string.envio_sem), w / 2, 330 * u, w - 140 * u, 27, 0xFFDDE3EC, 4);
                if (lista == null) dicas(c, "A", getString(R.string.envio_wifi), (Runnable) Inicio.this::wifi, "B", getString(R.string.voltar), (Runnable) Inicio.this::saiEnvio); return;
            }
            String pin = e.pin, d = e.endereco + "/#" + pin; if (!d.equals(qrDe)) { qrDe = d; qr = Qr.faz(d); }
            float m = (int) (268 * u / (Qr.N + 6)), x0 = 40 * u, y0 = 156 * u, lado = m * (Qr.N + 6); r.set(x0, y0, x0 + lado, y0 + lado); p.setColor(0xFFFFFFFF); c.drawRoundRect(r, 20 * u, 20 * u, p); p.setColor(0xFF000000); p.setAntiAlias(false);
            for (int y = 0; y < Qr.N; y++) for (int x = 0; x < Qr.N; x++) if (qr[y][x]) c.drawRect(x0 + (x + 3) * m, y0 + (y + 3) * m, x0 + (x + 4) * m, y0 + (y + 4) * m, p); p.setAntiAlias(true);
            float x = x0 + lado + 30 * u, cabe = w - x - 28 * u;
            texto(c, getString(R.string.envio_celular), x, 184 * u, 20, 0xFF9FB0C4, Paint.Align.LEFT, cabe); p.setTypeface(forte); texto(c, getString(R.string.envio_aponte), x, 214 * u, 24, 0xFFFFFFFF, Paint.Align.LEFT, cabe); p.setTypeface(Typeface.DEFAULT);
            texto(c, getString(R.string.envio_pc), x, 268 * u, 20, 0xFF9FB0C4, Paint.Align.LEFT, cabe); p.setTypeface(forte); String curto = e.endereco.substring(7); p.setTextSize(28 * u); float q = Math.min(28, 28 * cabe / p.measureText(curto)); texto(c, curto, x, 300 * u, q, 0xFF8CC8F5, Paint.Align.LEFT, 0); p.setTypeface(Typeface.DEFAULT);
            texto(c, "PIN", x, 354 * u, 20, 0xFF9FB0C4, Paint.Align.LEFT, 0); p.setTypeface(forte); texto(c, pin.substring(0, 3) + " " + pin.substring(3), x, 400 * u, 44, 0xFFFFFFFF, Paint.Align.LEFT, 0);
            r.set(40 * u, 452 * u, w - 40 * u, 572 * u); p.setColor(0x8C141B26); c.drawRoundRect(r, 20 * u, 20 * u, p); String n = e.nome; long tot = e.total;
            texto(c, n != null ? n : e.quantos == 0 ? getString(R.string.envio_espera) : getString(R.string.envio_recebidos, e.quantos), 66 * u, 500 * u, 26, 0xFFFFFFFF, Paint.Align.LEFT, w - (n != null ? 230 : 132) * u); p.setTypeface(Typeface.DEFAULT);
            if (n != null && tot > 0) {
                float f = Math.min(1, e.feito / (float) tot); texto(c, (int) (f * 100) + "%", w - 66 * u, 500 * u, 26, 0xFF8CC8F5, Paint.Align.RIGHT, 0);
                r.set(66 * u, 530 * u, w - 66 * u, 540 * u); p.setColor(0x33FFFFFF); c.drawRoundRect(r, 5 * u, 5 * u, p); r.right = r.left + (r.right - r.left) * f; p.setColor(0xFF8CC8F5); c.drawRoundRect(r, 5 * u, 5 * u, p);
            } else texto(c, e.ultimo != null ? e.ultimo : getString(R.string.envio_mesma), 66 * u, 540 * u, 21, 0xFFAAB4C2, Paint.Align.LEFT, w - 132 * u);
            texto(c, getString(R.string.envio_rede), w / 2, 612 * u, 19, 0xFF7C8796, Paint.Align.CENTER, w - 60 * u);
            if (lista == null) dicas(c, "B", getString(R.string.fechar), (Runnable) Inicio.this::saiEnvio);   // com a pergunta aberta, o toque e dela
        }
        private void estudio(Canvas c) {
            Estudio s = estudio; p.setTypeface(forte); texto(c, s.i.nome, w / 2, 100 * u, 30, 0xFFFFFFFF, Paint.Align.CENTER, w - 80 * u); p.setTypeface(Typeface.DEFAULT);
            objeto(c, s.i, w / 2, 256 * u, 380, 262, 0, 1, 1); float y = 404 * u; int[] nomes = {R.string.cor, R.string.acabamento};
            for (int k = 0; k < s.linhas.size(); k++) {
                int q = s.linhas.get(k), n = k; boolean f = k == s.linha; float alt = (q == 0 ? 102 : 58) * u, meioY = y + (q == 0 ? 34 : 38) * u; r.set(36 * u, y, w - 36 * u, y + alt); p.setColor(f ? 0xFFEEF2F8 : 0x8C141B26); c.drawRoundRect(r, 18 * u, 18 * u, p);
                int cor = f ? 0xFF10151E : 0xFFDDE3EC, cor2 = f ? 0xFF3C4A5E : 0xFF9FB0C4; texto(c, getString(nomes[q]), 60 * u, meioY, 25, cor, Paint.Align.LEFT, 260 * u);
                String v = q == 0 ? corDe(s.e) == 0 ? getString(R.string.automatica) : corDe(s.e) + " / " + Pecas.CORES.length : getString(s.e.acabamento == 1 ? R.string.transparente : s.e.acabamento == 0 && Pecas.portatil(s.i) ? R.string.automatica : R.string.solido);
                texto(c, q == 0 ? v : "\u2039   " + v + "   \u203a", w - 60 * u, meioY, q == 0 ? 21 : 24, q == 0 ? cor2 : cor, Paint.Align.RIGHT, 340 * u);
                if (q == 0) {
                    int t = Pecas.CORES.length + 1, da = corDe(s.e);
                    for (int j = 0; j < t; j++) {
                        float cx = (66 + j * 42) * u, cy = y + 70 * u; int z = j; if (j == da) { p.setColor(f ? 0xFF10151E : 0xFFFFFFFF); c.drawCircle(cx, cy, 20 * u, p); p.setColor(f ? 0xFFEEF2F8 : 0xFF1A212C); c.drawCircle(cx, cy, 17 * u, p); }
                        p.setColor(j == 0 ? Pecas.cor(s.i) : Pecas.CORES[j - 1]); c.drawCircle(cx, cy, 14 * u, p); if (j == 0) { p.setTypeface(forte); texto(c, "A", cx, cy + 6 * u, 17, 0xFFFFFFFF, Paint.Align.CENTER, 0); p.setTypeface(Typeface.DEFAULT); }
                        alvos.add(new RectF(cx - 21 * u, y + 44 * u, cx + 21 * u, y + alt)); toques.add(() -> { estudio.linha = n; poeCor(z); });
                    }
                } else { alvos.add(new RectF(36 * u, y, w * .62f, y + alt)); toques.add(() -> { estudio.linha = n; muda(-1); }); alvos.add(new RectF(w * .62f, y, w - 36 * u, y + alt)); toques.add(() -> { estudio.linha = n; muda(1); }); }
                y += alt + 6 * u;
            }
            dicas(c, "A", getString(R.string.concluir), (Runnable) Inicio.this::fechaEstudio, "Y", getString(R.string.redefinir), (Runnable) Inicio.this::redefine);
        }
        
        private void estante(Canvas c) {
            int n = secoes.size(), q = Math.round(andar); final int EY = m(320, 324), EX = m(398, 460);   // centro da fileira e distancia do vizinho
            if (comPapel && !cheia) { p.setColor(0xB30B0E14); c.drawRect(-sobra, 640 * u, w + sobra, a, p); }
            for (int v = 2; v >= 0; v--) for (int s = v == 0 ? 1 : -1; s <= 1; s += 2) {   // de fora para dentro
                int k = q + s * v; if (n <= 2 && (k < 0 || k >= n) || n > 2 && v > (n - 1) / 2) continue;
                Dados.Secao e = secoes.get(Math.floorMod(k, n)); float d = k - andar, b = Math.abs(d), m = Math.min(1, b), z = cheia ? 1.7f - .7f * m : 1.4f - .5f * m, cx = w / 2 + Math.signum(d) * (m * EX + Math.max(0, b - 1) * 318) * u;
                if (cx + 164 * z * u < -sobra || cx - 164 * z * u > w + sobra) { int t = e.itens.size(), f = frente(e); for (int i = 0; i < Math.min(3, t); i++) peca(e.itens.get((f + i) % t)); continue; }   // ja prepara o proximo
                float lx = 172 * z * u, ly = (EH / 2f + 8) * z * u;   // a vizinha apaga inteira: peca por peca, uma apareceria atraves da outra
                if (m > .01f) c.saveLayerAlpha(Math.max(-sobra, cx - lx), EY * u - ly, Math.min(w + sobra, cx + lx), EY * u + ly, (int) (255 * (1 - .5f * m))); else c.save();
                c.translate(cx, EY * u); c.scale(z, z); prateleira(c, e, -164 * u, -EH / 2f * u, Math.max(0, 1 - 2 * m)); c.restore();
            }
            if (n > 1) {
                float vao = Math.min(26, 420f / n) * u, x = w / 2 - vao * (n - 1) / 2;
                for (int k = 0; k < n; k++) { boolean f = k == sec; float l = (f ? 13 : 5) * u; r.set(x + k * vao - l, m(551, 594) * u, x + k * vao + l, m(561, 604) * u); p.setColor(f ? 0xFFEEF2F8 : 0x4DFFFFFF); c.drawRoundRect(r, 5 * u, 5 * u, p); }
                if (!jogos.isEmpty()) texto(c, getString(R.string.n_de_n, sec + 1, n), w / 2, m(604, 650) * u, 23, 0xB3E6ECF5, Paint.Align.CENTER, 0);
            }
            if (!cheia && lista == null && busca == null) dicas(c, "A", getString(R.string.abrir), (Runnable) Inicio.this::confirma, "X", getString(R.string.buscar), (Runnable) () -> { busca = new Busca(); invalidate(); }, "Y", getString(R.string.opcoes), (Runnable) Inicio.this::opcoes, "START", getString(R.string.menu), (Runnable) () -> menu(0));
        }
        private static final int EH = 270;
        /** Item que fica na frente do sistema: o ultimo em que se esteve. */
        private int frente(Dados.Secao s) {
            int n = s.itens.size(); if (s == secoes.get(sec) && sel < n) return sel; String onde = lembra.get(s.nome);
            if (onde != null) for (int k = 0; k < n; k++) if (s.itens.get(k).chave.equals(onde)) return k; return 0;
        }
        /** g: quanto do destaque. As caixas de CD aparecem fechadas. */
        private void prateleira(Canvas c, Dados.Secao s, float x, float y, float g) {
            float cx = x + 164 * u, cy = y + 116 * u; int n = s.itens.size();
            r.set(x, y, x + 328 * u, y + EH * u); if (comPapel) { p.setColor(0x8C10151E); c.drawRoundRect(r, 26 * u, 26 * u, p); } p.setColor((int) (18 + 30 * g) << 24 | 0xFFFFFF); c.drawRoundRect(r, 26 * u, 26 * u, p);
            if (g > 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f * u); p.setColor((int) (235 * g) << 24 | 0xFFFFFF); r.inset(1.5f * u, 1.5f * u); c.drawRoundRect(r, 25 * u, 25 * u, p); p.setStyle(Paint.Style.FILL); }
            int m = frente(s);
            float z = 1 + .08f * g, gr = 9 + 2 * g, borda = n < 2 ? 0 : Math.min(134 + 16 * g, meia(s.itens.get(m), 190 * z, 160 * z, 0) + 72);   // as de tras param na mesma borda, seja a caixa larga ou estreita
            if (n > 1) objeto(c, s.itens.get((m + 1) % n), cx - (borda - meia(s.itens.get((m + 1) % n), 168 * z, 138 * z, gr)) * u, cy + 7 * u, 168 * z, 138 * z, -gr, 1, -1);
            if (n > 2) objeto(c, s.itens.get((m + 2) % n), cx + (borda - meia(s.itens.get((m + 2) % n), 168 * z, 138 * z, gr)) * u, cy + 7 * u, 168 * z, 138 * z, gr, 1, -1);
            if (n > 0) objeto(c, s.itens.get(m), cx, cy, 190 * z, 160 * z, 0, 1, -1);
            p.setTypeface(forte); String q = String.valueOf(n); p.setTextSize(19 * u); float lq = Math.max(44 * u, p.measureText(q) + 24 * u);
            r.set(x + 14 * u, y + 14 * u, x + 14 * u + lq, y + 45 * u); p.setColor(0xB00B0E14); c.drawRoundRect(r, 16 * u, 16 * u, p); texto(c, q, r.centerX(), y + 36.5f * u, 19, 0xFFF0F4FA, Paint.Align.CENTER, 0);
            p.setTextSize(24 * u); float cabe = 238 * u, tn = Math.min(cabe, p.measureText(s.nome)), tot = tn + 40 * u, yn = y + 236 * u;
            if (g > 0) { r.set(cx - tot / 2 - 18 * u, yn - 21 * u, cx + tot / 2 + 18 * u, yn + 21 * u); p.setColor((int) (255 * g) << 24 | 0xEEF2F8); c.drawRoundRect(r, 21 * u, 21 * u, p); }
            int cor = g > .5f ? 0xFF10151E : 0xFFDDE3EC;
            simbolo(c, s, cx - tot / 2 + 15 * u, yn, 32 * u, 26 * u, cor);
            texto(c, s.nome, cx - tot / 2 + 40 * u, yn + 8.5f * u, 24, cor, Paint.Align.LEFT, cabe + 1); p.setTypeface(Typeface.DEFAULT);
        }
        /** Metade da largura que a peca ocupa em larg x alt, ja girada. */
        private float meia(Dados.Item i, float larg, float alt, float giro) {
            Bitmap b = peca(i); if (b == null) return larg / 2; float bw = b.getWidth() - 2 * Pecas.MARGEM, bh = b.getHeight() - 2 * Pecas.MARGEM, k = Math.min(larg / bw, alt / bh) / 2; double g = Math.toRadians(Math.abs(giro));
            return (float) (bw * k * Math.cos(g) + bh * k * Math.sin(g));
        }
        /** Peca dentro de larg x alt (unidades da tela), girada em torno do centro. abre: quanto do CD ja saiu da caixa (0 a 1); -1: caixa fechada, sem guardar lugar para ele; -2: nem por dentro. */
        private void objeto(Canvas c, Dados.Item i, float cx, float cy, float larg, float alt, float giro, float forca, float abre) {
            Bitmap b = peca(i); if (b == null || forca <= .01f) return; boolean cd = Pecas.disco(i);
            float bw = b.getWidth() - 2 * Pecas.MARGEM, bh = b.getHeight() - 2 * Pecas.MARGEM, d = cd ? Pecas.diametro(larg, alt) * u : 0, fora = abre < 0 ? 0 : d * Pecas.FORA, t = Math.max(0, abre), k = cd && abre >= 0 ? Pecas.escala(bw, bh, larg * u, alt * u, d) : Math.min(larg * u / bw, alt * u / bh), lw = b.getWidth() * k / 2, lh = b.getHeight() * k / 2;
            boolean ve = cd && (t > .01f || abre > -2 && Pecas.Estilo.le(estilo(i)).clara(i)), junto = ve && forca < .99f; int alfa = (int) (255 * forca);   // em caixa transparente o disco aparece por dentro
            cx -= fora * t / 2; if (junto) c.saveLayerAlpha(cx - lw, cy - lh, cx + lw + fora, cy + lh, alfa); else c.save();   // esmaecem juntos, senao o disco apareceria atraves da caixa
            if (giro != 0) c.rotate(giro, cx, cy);
            if (ve) rodela(c, i, cx + ((bw * k - d) / 2 + fora) * t, cy, d);
            r.set(cx - lw, cy - lh, cx + lw, cy + lh); p.setColor((junto ? 255 : alfa) << 24 | 0xFFFFFF); c.drawBitmap(b, null, r, p); c.restore();
        }
        private void rodela(Canvas c, Dados.Item i, float x, float y, float d) {
            Bitmap b = discoDe(i); if (b != null) { ultimoDisco = b; discoDeQuem = i.chave; } else if (i.chave.equals(discoDeQuem)) b = ultimoDisco;   // ao voltar de um jogo a memoria foi limpa: o ultimo disco fica a mao
            if (b == null) b = disco == null ? disco = Pecas.disco(Inicio.this) : disco; float l = d / 2 * b.getWidth() / (b.getWidth() - 2 * Pecas.MARGEM);
            r.set(x - l, y - l, x + l, y + l); p.setColor(0xFFFFFFFF); c.drawBitmap(b, null, r, p);
        }
        /** Topo do encaixe, linha da fenda, e centro e tamanho da peca escolhida. */
        private int dy() { return m(566, 608); } private int fenda() { return dy() + 42; } private int cy() { return m(322, 320); } private int pl() { return m(380, 420); } private int pa() { return m(326, 370); }
        private void cartuchos(Canvas c, Dados.Secao s) {
            int n = s.itens.size(); if (n == 0) return; float dx = troca * 220 * u, e = enc; boolean cd = Pecas.disco(s.itens.get(sel));
            for (int i = Math.max(0, Math.round(pos) - 2); i <= Math.min(n - 1, Math.round(pos) + 2); i++) if (i != sel) lado(c, s.itens.get(i), i - pos, dx, (1 - Math.min(1, e * 2.5f)) * some);
            if (e <= 0) lado(c, s.itens.get(sel), sel - pos, dx, some);
            Bitmap b = base == null ? base = recurso(R.drawable.pc_encaixe) : base;   // tampo do console, 720 x 112; os CDs usam o mesmo encaixe dos cartuchos
            r.set(0, dy() * u, w, dy() * u + 112 * w / 720); p.setColor(0xFFFFFFFF); c.drawBitmap(b, null, r, p); pontas(c, b);
            luzinha(c, e);
            if (e > 0) { descendo(c, s.itens.get(sel), cd, e); r.set(0, dy() * u, w, dy() * u + 112 * w / 720); p.setColor(0xFFFFFFFF); c.drawBitmap(frente == null ? frente = recurso(R.drawable.pc_encaixe_frente) : frente, null, r, p); pontas(c, frente); luzinha(c, e); }
            if (!cheia) { p.setColor(0xF00B0E14); c.drawRect(-sobra, 640 * u, w + sobra, a, p); }
        }
        /** Tela deitada: o tampo segue liso ate as bordas. */
        private void pontas(Canvas c, Bitmap b) {
            if (sobra <= 0) return; float y0 = r.top, y1 = r.bottom; int l = b.getWidth(), h = b.getHeight();
            corte.set(0, 0, 1, h); r.set(-sobra, y0, 1, y1); c.drawBitmap(b, corte, r, p); corte.set(l - 1, 0, l, h); r.set(w - 1, y0, w + sobra, y1); c.drawBitmap(b, corte, r, p);
        }
        /** Luz do console: apagada, acende quando o jogo termina de entrar. */
        private void luzinha(Canvas c, float e) {
            float x = 662 * u, y = (dy() + 30) * u, f = suave((e - .85f) / .15f); if (f <= 0) return;
            p.setColor((int) (46 * f) << 24 | 0x5BE08A); c.drawCircle(x, y, 11 * u, p); p.setColor((int) (255 * f) << 24 | 0x6BEA98); c.drawCircle(x, y, 4 * u, p);
        }
        private void lado(Canvas c, Dados.Item i, float d, float dx, float forca) {
            float v = Math.abs(d), m = Math.min(1, v), q = 1 - .4f * m, cx = w / 2 + Math.signum(d) * (m * m(296, 324) + Math.max(0, v - 1) * 220) * u + dx;
            if (cx < -170 * u - sobra || cx > w + 170 * u + sobra) return; objeto(c, i, cx, (cy() + 26 * m) * u, pl() * q, pa() * q, 0, (1 - .42f * m) * forca, suave(1 - 1.6f * v) * suave(1 - 1.8f * Math.abs(troca)));   // so o escolhido mostra o CD
        }
        private float suave(float x) { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); }
        /** Do mesmo tamanho o tempo todo: chega a boca do encaixe e entra, cortada na fenda. Em disco, a caixa fica e o disco entra. */
        private void descendo(Canvas c, Dados.Item i, boolean cd, float e) {
            final int FENDA = fenda(), CY = cy(), PL = pl(), PA = pa();
            float t1 = suave(e / .5f), t2 = suave((e - .42f) / .58f); Bitmap b = peca(i); if (b == null) return;
            float bw = b.getWidth() - 2 * Pecas.MARGEM, bh = b.getHeight() - 2 * Pecas.MARGEM, meia;
            c.save(); c.clipRect(-sobra, 0, w + sobra, FENDA * u);
            if (cd) {
                float d = Pecas.diametro(PL, PA), fora = d * Pecas.FORA, k = Pecas.escala(bw, bh, PL, PA, d), x0 = 360 + (bw * k + fora) / 2 - d / 2, x = x0 + (360 - x0) * t1, y = CY + (FENDA - d / 2 - 4 - CY) * t1 + (d - 14) * t2, v = FENDA - y;
                rodela(c, i, x * u, y * u, d * u); meia = Math.abs(v) < d / 2 ? (float) Math.sqrt(d * d / 4 - v * v) : 0; borda(c, x, meia, t2); c.restore();
                objeto(c, i, w / 2 - fora / 2 * u, CY * u, bw * k, bh * k, 0, 1 - t1, -2); return;   // a caixa fica no lugar e some por cima
            }
            float k = Math.min(PL * u / bw, PA * u / bh), alt = bh * k / u, y = CY + (FENDA - alt / 2 - 4 - CY) * t1 + alt * ENTRA * t2;
            objeto(c, i, w / 2, y * u, bw * k / u, alt, 0, 1, -1); borda(c, 360, bw * k / u / 2, t2); c.restore();
        }
        private static final float ENTRA = .46f;   // quanto do cartucho entra: o resto fica a vista, como nos consoles
        private final LinearGradient escurece = new LinearGradient(0, 0, 0, 1, 0x00000000, 0xA6000000, Shader.TileMode.CLAMP);
        /** Sombra da boca sobre a peca, rente a fenda. */
        private void borda(Canvas c, float x, float meia, float forca) {
            if (meia <= 0 || forca <= 0) return; c.save(); c.translate((x - meia) * u, (fenda() - 30) * u); c.scale(meia * 2 * u, 30 * u);
            p.setColor((int) (255 * forca) << 24); p.setShader(escurece); c.drawRect(0, 0, 1, 1, p); p.setShader(null); c.restore();
        }

        private void cartao(Canvas c, Dados.Item i, float d) {
            float m = Math.min(1, Math.abs(d)), lado = (310 - 120 * m) * (cheia ? 1.12f : 1) * u;
            float cx = w / 2 + Math.signum(d) * (m * m(262, 292) + Math.max(0, Math.abs(d) - 1) * 206) * u + troca * 220 * u, cy = 340 * u;
            if (cx + lado / 2 < -sobra || cx - lado / 2 > w + sobra) return;
            desenha(c, i, cx, cy, lado, (1 - .5f * m) * some, Math.max(0, 1 - 2 * m) * some);
        }
        private void desenha(Canvas c, Dados.Item i, float cx, float cy, float lado, float forca, float foco) {
            int alfa = (int) (255 * forca); Bitmap b = imagem(i, (int) (310 * u));
            if (b != null && visao != FILA && !b.hasMipMap()) b.setHasMipMap(true);   // reducao suave; na fila so pesaria
            float raio = lado * .065f;
            if (b != null && i.pacote == null) {
                float f = lado / Math.max(b.getWidth(), b.getHeight()), lw = b.getWidth() * f / 2, lh = b.getHeight() * f / 2; raio = lado * .05f;
                sombra(c, cx, cy, lw, lh, alfa);
                r.set(cx - lw, cy - lh, cx + lw, cy + lh); p.setColor(alfa << 24 | 0xFFFFFF); c.drawBitmap(b, null, r, p);
            } else {
                sombra(c, cx, cy, lado / 2, lado / 2, alfa);
                r.set(cx - lado / 2, cy - lado / 2, cx + lado / 2, cy + lado / 2); corpo.set(r);
                p.setColor(alfa << 24 | (i.sis != null ? i.sis.cor : 0x18202C) & 0xFFFFFF); c.drawRoundRect(r, raio, raio, p);
                if (b != null) { float k = lado * .28f; r.set(cx - k, cy - k, cx + k, cy + k); p.setColor(alfa << 24 | 0xFFFFFF); c.drawBitmap(b, null, r, p); r.set(corpo); }
                else if (i.sis != null) {
                    p.setTypeface(forte); bloco(c, i.nome, cx, lado > 160 * u ? cy - 8 * u : cy, lado * .86f, Math.max(17, lado / u * .11f), alfa << 24 | 0xFFFFFF, 4); p.setTypeface(Typeface.DEFAULT);
                    if (lado > 160 * u) texto(c, i.sis.nome, cx, cy + lado / 2 - 20 * u, lado / u * .065f, (alfa * 7 / 10) << 24 | 0xFFFFFF, Paint.Align.CENTER, lado * .86f);
                }
            }
            if (foco > 0) {   // contorno do escolhido, igual para capa, cartao e app
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * u); p.setColor((int) (230 * foco) << 24 | 0xFFFFFF);
                r.inset(-5 * u, -5 * u); c.drawRoundRect(r, raio + 5 * u, raio + 5 * u, p); p.setStyle(Paint.Style.FILL);
            }
        }

        private final RectF corpo = new RectF();
        private void sombra(Canvas c, float cx, float cy, float lw, float lh, int alfa) {
            float y = cy + 9 * u; r.set(cx - lw * 1.6f, y - lh * 1.6f, cx + lw * 1.6f, y + lh * 1.6f); p.setColor(alfa * 3 / 4 << 24 | 0xFFFFFF); c.drawBitmap(sombra, null, r, p);
        }

        private final int[] TONS = {0xFF2F74AE, 0xFF3A7F8F, 0xFF7A5BB0, 0xFFB0703A, 0xFFB04F74, 0xFF4E8A5A, 0xFF2C7F9E, 0xFF566273};
        /** Simbolos do menu principal, em linhas de uma grade de 24. */
        private void sinal(Canvas c, int k, float x, float y) {
            float e = 23 * u; r.set(x - e, y - e, x + e, y + e); p.setColor(TONS[k]); c.drawRoundRect(r, 13 * u, 13 * u, p);
            c.save(); c.translate(x, y); c.scale(1.2f * u, 1.2f * u); c.translate(-12, -12);
            p.setColor(0xFFFFFFFF); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setStrokeCap(Paint.Cap.ROUND);
            switch (k) {
                case 0: c.drawCircle(10.5f, 10.5f, 6, p); c.drawLine(15, 15, 20, 20, p); break;
                case 1: for (int n = 0; n < 4; n++) { float a = n % 2 * 9.5f + 4, b = n / 2 * 9.5f + 4; c.drawRoundRect(a, b, a + 6.5f, b + 6.5f, 1.5f, 1.5f, p); } break;
                case 2: c.drawRoundRect(3, 5, 21, 19, 2.5f, 2.5f, p); c.drawCircle(8.5f, 10, 1.2f, p); c.drawLine(7, 18, 14, 12, p); c.drawLine(14, 12, 20, 17, p); break;
                case 3: c.drawRoundRect(3.5f, 4, 8, 20, 1, 1, p); c.drawRoundRect(8, 4, 12.5f, 20, 1, 1, p); c.save(); c.rotate(-14, 17, 12); c.drawRoundRect(14.8f, 4.5f, 19.2f, 20, 1, 1, p); c.restore(); break;
                case 4: c.drawCircle(12, 12, 9, p); c.drawPoint(9, 10, p); c.drawPoint(15, 10, p); c.drawArc(7.8f, 8, 16.2f, 16.5f, 25, 130, false, p); break;
                case 6: c.drawLine(12, 4, 12, 15, p); c.drawLine(7.5f, 10.5f, 12, 15.5f, p); c.drawLine(16.5f, 10.5f, 12, 15.5f, p); c.drawLine(5, 19, 19, 19, p); break;   // baixar: seta para uma base
                case 7: c.drawLine(4, 7, 20, 7, p); c.drawCircle(15, 7, 2.4f, p); c.drawLine(4, 13, 20, 13, p); c.drawCircle(9, 13, 2.4f, p); c.drawLine(4, 19, 20, 19, p); c.drawCircle(15, 19, 2.4f, p); break;   // ajustes: controles deslizantes
                default: c.drawCircle(12, 12, 3, p); c.drawCircle(12, 12, 6.6f, p); for (int n = 0; n < 8; n++) { c.save(); c.rotate(n * 45, 12, 12); c.drawLine(12, 5, 12, 3, p); c.restore(); }
            }
            p.setStyle(Paint.Style.FILL); p.setStrokeCap(Paint.Cap.BUTT); c.restore();
        }
        private float lt, la, jan; private float[] tops = new float[0];   // topo da janela, altura da linha, altura da janela e posicao de cada linha
        private void lista(Canvas c) {
            c.drawColor((int) ((lista != null && lista.claro ? 0x1A : 0xA6) * abre) << 24 | 0x05070A);
            float f = 1 - (1 - abre) * (1 - abre); int n = lista.nomes.size(); String[] t = lista.titulo.split("\n", 2);
            Bitmap b = lista.item == null ? null : imagem(lista.item, (int) (310 * u));
            boolean g = lista.emSecoes; la = (lista.sinais != null ? 78 : g ? 56 : n > 6 ? 60 : 66) * u; if (tops.length != n) tops = new float[n];
            float tot = 0; for (int k = 0; k < n; k++) { if (lista.cabos.get(k) != null) tot += (k == 0 ? 34 : 48) * u; tops[k] = tot; tot += la; }
            float topo = (t.length > 1 || b != null ? 108 : 84) * u; jan = Math.min(tot, g ? 554 * u - topo : 7 * la); float alt = topo + jan + 18 * u, y0 = 340 * u - alt / 2 + (1 - f) * 70 * u, x0 = 56 * u, x1 = w - 56 * u;
            lt = y0 + topo; float alvo = Math.max(0, Math.min(tops[lista.sel] + la / 2 - jan / 2, tot - jan));
            if (lista.rola < 0) lista.rola = alvo; else if (Math.abs(alvo - lista.rola) > 1) { lista.rola += (alvo - lista.rola) * .34f; invalidate(); } else lista.rola = alvo;
            r.set(x0, y0, x1, y0 + alt); p.setColor((int) (255 * f) << 24 | 0x171D28); c.drawRoundRect(r, 26 * u, 26 * u, p);
            float x = x0 + 30 * u;
            if (b != null) { float k = 72 * u / Math.max(b.getWidth(), b.getHeight()), lw = b.getWidth() * k, lh = b.getHeight() * k; r.set(x, y0 + 54 * u - lh / 2, x + lw, y0 + 54 * u + lh / 2); p.setColor(0xFFFFFFFF); c.drawBitmap(b, null, r, p); x += lw + 18 * u; }
            boolean salta = g && tot > jan + 1; if (salta) texto(c, "L1  R1", x1 - 32 * u, y0 + (t.length > 1 ? 47 : 51) * u, 19, 0xFF8FA0B5, Paint.Align.RIGHT, 0);
            p.setTypeface(forte); texto(c, t[0], x, y0 + (t.length > 1 ? 48 : b != null ? 63 : 52) * u, 28, 0xFFFFFFFF, Paint.Align.LEFT, x1 - x - (salta ? 110 : 26) * u); p.setTypeface(Typeface.DEFAULT);
            if (t.length > 1) texto(c, t[1], x, y0 + 80 * u, 21, 0xFFAAB4C2, Paint.Align.LEFT, x1 - x - 26 * u);
            c.save(); c.clipRect(x0, lt, x1, lt + jan);
            for (int i = 0; i < n; i++) {
                float y = lt + tops[i] - lista.rola; if (y > lt + jan + 48 * u) break; if (y + la < lt) continue; boolean s = i == lista.sel; String v = lista.valores.get(i), q = lista.cabos.get(i);
                if (q != null) { p.setTypeface(forte); p.setLetterSpacing(.06f); texto(c, q.toUpperCase(getResources().getConfiguration().getLocales().get(0)), x0 + 32 * u, y - 11 * u, 18, 0xFF6FB4F0, Paint.Align.LEFT, x1 - x0 - 64 * u); p.setLetterSpacing(0); p.setTypeface(Typeface.DEFAULT); if (i > 0) { p.setColor(0x1FFFFFFF); c.drawRect(x0 + 32 * u, y - 42 * u, x1 - 32 * u, y - 41 * u, p); } }
                if (s) { r.set(x0 + 12 * u, y + 2 * u, x1 - 12 * u, y + la - 2 * u); p.setColor(0xFFEEF2F8); c.drawRoundRect(r, 16 * u, 16 * u, p); }
                float lv = 0;
                if (lista.sinais != null && lista.sinais.get(i) == 6 && beaconBadge > 0) {   // badge: quantos apps atualizar
                    p.setTextSize(21 * u); p.setTypeface(forte); float bw = Math.max(34 * u, p.measureText(v) + 22 * u); lv = bw + 14 * u;
                    r.set(x1 - 32 * u - bw, y + la / 2 - 17 * u, x1 - 32 * u, y + la / 2 + 17 * u); p.setColor(0xFFD8463C); c.drawRoundRect(r, 17 * u, 17 * u, p);
                    texto(c, v, x1 - 32 * u - bw / 2, y + la / 2 + 7 * u, 21, 0xFFFFFFFF, Paint.Align.CENTER, 0); p.setTypeface(Typeface.DEFAULT);
                } else if (v != null && !v.isEmpty()) { p.setTextSize(23 * u); lv = Math.min(p.measureText(v), 230 * u) + 16 * u; texto(c, v, x1 - 32 * u, y + la / 2 + 8 * u, 23, s ? 0xFF3C4A5E : 0xFF8FA0B5, Paint.Align.RIGHT, 230 * u); }
                float xi = lista.sinais != null ? 70 * u : lista.icones == null ? 0 : 66 * u; if (lista.sinais != null) sinal(c, lista.sinais.get(i), x0 + 57 * u, y + la / 2); else if (xi > 0) simbolo(c, lista.icones.get(i), x0 + 56 * u, y + la / 2, 50 * u, 40 * u, s ? 0xFF10151E : 0xFFDDE3EC);
                if (lista.sinais != null) texto(c, lista.detalhes.get(i), x0 + 32 * u + xi, y + la / 2 + 25 * u, 19, s ? 0xFF4A586C : 0xFF8FA0B5, Paint.Align.LEFT, x1 - x0 - 64 * u - lv - xi);
                texto(c, lista.nomes.get(i), x0 + 32 * u + xi, y + la / 2 + (lista.sinais != null ? -2 : 9) * u, 26, s ? 0xFF10151E : 0xFFDDE3EC, Paint.Align.LEFT, x1 - x0 - 64 * u - lv - xi);
            }
            for (int k = 0; k < 2; k++) if (k == 0 ? lista.rola > 1 : lista.rola < tot - jan - 1) {   // a linha cortada some aos poucos
                float y = k == 0 ? lt : lt + jan, z = y + (k == 0 ? 30 : -30) * u; p.setColor(0xFFFFFFFF); p.setShader(new android.graphics.LinearGradient(0, y, 0, z, 0xFF171D28, 0x00171D28, android.graphics.Shader.TileMode.CLAMP));
                c.drawRect(x0 + 12 * u, Math.min(y, z), x1 - 12 * u, Math.max(y, z), p); p.setShader(null);
            }
            c.restore();
            if (tot > jan + 1) { float h1 = Math.max(36 * u, jan * jan / tot), y = lt + (jan - h1) * lista.rola / (tot - jan); r.set(x1 - 8 * u, y, x1 - 4 * u, y + h1); p.setColor(0x66FFFFFF); c.drawRoundRect(r, 2 * u, 2 * u, p); }
            if (cheia) return;
            if (lista.y != null) dicas(c, "A", getString(R.string.selecionar), (Runnable) Inicio.this::confirma, "Y", getString(R.string.ocultar_curto), lista.y, "B", getString(lista.volta != null ? R.string.voltar : R.string.fechar), (Runnable) Inicio.this::fechaLista);
            else dicas(c, "A", getString(R.string.selecionar), (Runnable) Inicio.this::confirma, "B", getString(lista.volta != null ? R.string.voltar : R.string.fechar), (Runnable) Inicio.this::fechaLista);
        }

        private void busca(Canvas c) {
            Busca b = busca; c.drawColor(0xF20B0E14);
            r.set(40 * u, 28 * u, w - 40 * u, 92 * u); p.setColor(0xFF1E2633); c.drawRoundRect(r, 20 * u, 20 * u, p);
            texto(c, b.t.isEmpty() ? getString(R.string.buscar_jogo) : b.t + "|", 64 * u, 70 * u, 30, b.t.isEmpty() ? 0xFF7C8796 : 0xFFFFFFFF, Paint.Align.LEFT, 480 * u);
            if (!b.t.isEmpty()) texto(c, String.valueOf(b.achados.size()), w - 64 * u, 70 * u, 24, 0xFF8FA0B5, Paint.Align.RIGHT, 0);
            for (int y = 0; y < 4; y++) for (int x = 0; x < 10; x += largura(y, x)) {
                int l = largura(y, x); boolean s = !b.nos && b.y == y && b.x / l * l == x; r.set((40 + x * 64 + 3) * u, (108 + y * 62 + 3) * u, (40 + (x + l) * 64 - 3) * u, (108 + (y + 1) * 62 - 3) * u);
                p.setColor(s ? 0xFFEEF2F8 : 0x1FFFFFFF); c.drawRoundRect(r, 14 * u, 14 * u, p);
                texto(c, l == 1 ? TECLAS[y].substring(x, x + 1) : getString(x == 6 ? R.string.espaco : R.string.apagar), r.centerX(), r.centerY() + 9 * u, l == 1 ? 27 : 20, s ? 0xFF10151E : 0xFFDDE3EC, Paint.Align.CENTER, l * 60 * u);
            }
            int de = Math.max(0, Math.min(b.r - 1, b.achados.size() - 4));
            for (int k = 0; k < Math.min(4, b.achados.size()); k++) {
                Dados.Item i = b.achados.get(de + k); boolean s = b.nos && de + k == b.r; float y = (372 + k * 66) * u; Bitmap m = imagem(i, (int) (310 * u));
                if (s) { r.set(40 * u, y, w - 40 * u, y + 62 * u); p.setColor(0xFFEEF2F8); c.drawRoundRect(r, 16 * u, 16 * u, p); }
                if (m != null) { float q = 50 * u / Math.max(m.getWidth(), m.getHeight()), lw = m.getWidth() * q / 2, lh = m.getHeight() * q / 2; r.set(82 * u - lw, y + 31 * u - lh, 82 * u + lw, y + 31 * u + lh); p.setColor(0xFFFFFFFF); c.drawBitmap(m, null, r, p); }
                texto(c, i.nome, 122 * u, y + 40 * u, 25, s ? 0xFF10151E : 0xFFFFFFFF, Paint.Align.LEFT, 350 * u);
                texto(c, Dados.onde(Inicio.this, i), w - 60 * u, y + 40 * u, 20, s ? 0xFF3C4A5E : 0xFF8FA0B5, Paint.Align.RIGHT, 170 * u);
            }
            if (!b.t.isEmpty() && b.achados.isEmpty()) texto(c, getString(R.string.nada), w / 2, 480 * u, 26, 0xFF8FA0B5, Paint.Align.CENTER, 0);
            dicas(c, "A", getString(b.nos ? R.string.abrir : R.string.selecionar), (Runnable) Inicio.this::tecla, "X", getString(R.string.apagar), (Runnable) Inicio.this::apaga, "B", getString(R.string.fechar), (Runnable) () -> { busca = null; invalidate(); });
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX() - sobra, y = e.getY() - (a - 720 * u) / 2;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = x; y0 = y; toque = e.getEventTime(); arrasta = false; return true; }
            if (preso()) return true;
            float dx = x - x0, dy = y - y0; boolean livre = lista == null && busca == null && estudio == null && envio == null, deitado = Math.abs(dx) > Math.abs(dy);
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                if (livre && visao == LISTA && x0 < 58 * u && y0 > ly() * u && y0 < (ly() + LINHAS * lh()) * u && Math.abs(dy) > 6 * u && naBarra(y)) { arrasta = true; return true; }
                if (livre && naEstante() && deitado && Math.abs(dx) > (arrasta ? 300 : 90) * u) { naEstante(dx < 0 ? 1 : -1, !arrasta); x0 = x; arrasta = true; return true; }
                if (livre && colunas() && !deitado && Math.abs(dy) > (visao == LISTA ? lh() : 90) * u) { anda(dy < 0 ? 1 : -1, false); y0 = y; arrasta = true; }
                if (livre && (visao == FILA || visao == CARTUCHOS && !estante) && Math.abs(dx) > 110 * u && deitado) { anda(dx < 0 ? 1 : -1, false); x0 = x; arrasta = true; }
                if (livre && visao == GRADE && Math.abs(dy) > 100 * u && !deitado) { linha(dy < 0 ? 1 : -1, false); y0 = y; arrasta = true; }
                if (lista != null && Math.abs(dy) > la && !deitado) { lista.sel = Math.max(0, Math.min(lista.nomes.size() - 1, lista.sel + (dy < 0 ? 1 : -1))); y0 = y; arrasta = true; invalidate(); }
                return true;
            }
            if (e.getActionMasked() != MotionEvent.ACTION_UP || arrasta) return true;
            if (Math.abs(dx) < 40 * u && Math.abs(dy) < 40 * u) for (int k = 0; k < alvos.size(); k++) if (alvos.get(k).contains(x, y)) { toques.get(k).run(); return true; }
            if (estudio != null || envio != null && lista == null) return true;
            if (lista != null) {
                int k = -1; if (y >= lt && y < lt + jan) for (int q = 0; q < tops.length && q < lista.nomes.size(); q++) { float d = y - lt + lista.rola - tops[q]; if (d >= 0 && d < la) k = q; }
                if (k >= 0 && x > 56 * u && x < w - 56 * u) { lista.sel = k; confirma(); } else if (y < lt - 108 * u || y > lt + jan + 18 * u || x < 56 * u || x > w - 56 * u) { lista = null; invalidate(); }
            } else if (busca != null) {
                int ty = (int) Math.floor((y / u - 108) / 62), tx = (int) Math.floor((x / u - 40) / 64), k = (int) Math.floor((y / u - 372) / 66);
                if (ty >= 0 && ty < 4 && tx >= 0 && tx < 10) { busca.nos = false; busca.y = ty; busca.x = ty == 3 && tx >= 6 ? tx / 2 * 2 : tx; tecla(); }
                else if (k >= 0 && k < Math.min(4, busca.achados.size())) { busca.r = Math.max(0, Math.min(busca.r - 1, busca.achados.size() - 4)) + k; busca.nos = true; tecla(); }
            } else if (naEstante()) {
                if (Math.abs(dx) > 40 * u || Math.abs(dy) > 40 * u || y < m(120, 90) * u || y > m(540, 560) * u) return true;
                int d = x < w / 2 - m(232, 280) * u ? -1 : x > w / 2 + m(232, 280) * u ? 1 : 0; if (d != 0) naEstante(d, true); else if (e.getEventTime() - toque > 500) opcoes(); else entra();
            } else if (visao != FILA && visao != CARTUCHOS) {
                boolean longo = e.getEventTime() - toque > 500;
                if (Math.abs(dx) > 90 * u && deitado) secao(dx < 0 ? 1 : -1);
                else if (y < m(146, 104) * u) secao(x < w / 2 ? -1 : 1);
                else if (visao == CARROSSEL) { if (y > m(576, 630) * u) return true; if (Math.abs(y - m(350, 362) * u) > 72 * u) anda(y < m(350, 362) * u ? -1 : 1, false); else if (longo) opcoes(); else confirma(); }
                else if (visao == LISTA) {
                    if (y < ly() * u || y >= (ly() + LINHAS * lh()) * u) return true;
                    if (x > (LX - 8) * u) { if (longo) opcoes(); else confirma(); return true; }
                    if ( x < 58 * u && naBarra(y)) return true;
                    int k = (int) Math.floor((y / u - ly()) / lh() + linha); if (secoes.isEmpty() || k < 0 || k >= secoes.get(sec).itens.size()) return true;
                    boolean era = k == sel; mexeu = true; sel = k; invalidate(); if (longo) opcoes(); else if (era) confirma();
                }
                else if (y < m(606, 680) * u && Math.abs(dy) < 40 * u) {
                    int k = Math.round((y / u - m(232, 198)) / m(152, 192) + linha) * COL + (int) Math.max(0, Math.min(COL - 1, (x / u - 24) / 168));
                    if (k < 0 || secoes.isEmpty() || k >= secoes.get(sec).itens.size()) return true;
                    boolean era = k == sel; mexeu = true; sel = k; invalidate(); if (longo) opcoes(); else if (era) confirma();
                }
            } else if (Math.abs(dy) > 90 * u) secao(dy < 0 ? 1 : -1);
            else if (Math.abs(dx) > 40 * u) anda(dx < 0 ? 1 : -1, false);
            else if (y < m(160, 110) * u) secao(x < w / 2 ? -1 : 1);
            else if (y < m(520, 560) * u || visao == CARTUCHOS && y < m(640, 720) * u) { if (Math.abs(x - w / 2) > 165 * u) anda(x < w / 2 ? -1 : 1, false); else if (e.getEventTime() - toque > 500) opcoes(); else confirma(); }
            return true;
        }
    }
}
