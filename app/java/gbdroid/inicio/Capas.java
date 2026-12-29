package gbdroid.inicio;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Capas automaticas do libretro-thumbnails, como no GBFrame: so dos jogos que aparecem na tela e nao tem capa do usuario.
 * A lista de nomes vai no app (capas.py); da rede vem so a imagem. Nada roda com um jogo aberto.
 */
final class Capas {
    interface Chegou { void figura(String chave, int tipo, String arquivo); /** novas > 0: a biblioteca ficou completa, com tantas imagens novas. */ void andou(int novas); }
    private static final class Pedido { final String chave, titulo, k; final int tipo; final Sistemas.Sistema sis; final Dados.Item item; boolean ss; Pedido(Dados.Item i, int t) { tipo = t; item = i; chave = i.chave; k = t + chave; titulo = Dados.base(new File(i.caminho).getName()); sis = i.sis; } }
    /** Tipos de imagem: capa, logotipo, foto do jogo (Carrossel) e foto do cartucho (so a do usuario) e etiqueta plana (ScreenScraper), estas do visual Cartuchos. */
    static final int CAPA = 0, LOGO = 1, FOTO = 2, CARTUCHO = 3, ETIQUETA = 4;
    private static final String[] PASTA = {"capas", "logos", "fotos", "cartuchos", "etiquetas"}, REMOTA = {"Named_Boxarts", "Named_Logos", "Named_Snaps", "", ""};
    private static final String LOG = "GBDCapas", SERVIDOR = "https://raw.githubusercontent.com/libretro-thumbnails/";
    /** Subir quando Nomes.java mudar de resposta. */
    private static final int REGRAS = 5, FONTES = 4;
    private static final int LADO = 480, FILA = 24, LIMITE = 12 << 20;
    private static final long SEM_CAPA = 7L * 24 * 3600 * 1000, DENOVO = 2 * 60 * 1000, SEM_REDE = 10 * 1000;
    private static final int ACHOU = 0, NAO_TEM = 1, FALHOU = 2;

    private final Context c; private final Chegou chegou;
    private final ThreadPoolExecutor fio = new ThreadPoolExecutor(2, 2, 15, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
    private final ThreadPoolExecutor fioFoto = new ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS, new LinkedBlockingQueue<>());   // fotos de cartucho: devagar, sem segurar as capas
    private final ArrayDeque<Pedido> fila = new ArrayDeque<>(), filaFoto = new ArrayDeque<>();
    private final Map<String, Long> espera = new HashMap<>();   // tipo e jogo -> quando pode ser pedido de novo
    private volatile boolean viva;
    private volatile int rodada;
    private final Map<String, Nomes.Lista> listas = new LinkedHashMap<String, Nomes.Lista>(4, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Nomes.Lista> e) { return size() > 2; } };

    Capas(Context c, Chegou f) { this.c = c.getApplicationContext(); chegou = f; fio.allowCoreThreadTimeOut(true); fioFoto.allowCoreThreadTimeOut(true); fioRevisa.allowCoreThreadTimeOut(true);
        int fontes = Dados.pref(c).getInt("capasFontes", 0); if (fontes != FONTES) {   // 0.51: mudaram as fontes; o que faltava e procurado de novo
            File[] dc = new File(c.getFilesDir(), "cartuchos").listFiles();
            if (dc != null && fontes < 1) for (File s : dc) { File[] x = s.listFiles(); if (x != null) for (File y : x) y.delete(); s.delete(); }
            File[] fc = new File(c.getFilesDir(), "etiquetas/nes").listFiles(); if (fc != null && fontes < 2) for (File y : fc) y.delete();   // 0.52: as japonesas vem com a cor do cartucho
            denovo(); Dados.pref(c).edit().putInt("capasFontes", FONTES).remove("cartRegras").remove("capasSteam").apply();
        }
        if (Dados.pref(c).getInt("capasRegras", 0) == REGRAS) return;   // regra nova: as baixadas pela antiga podem estar erradas
        denovo();   // as guardadas ficam na tela e sao conferidas aos poucos (revisa)
        for (String q : PASTA) { File[] d = new File(c.getFilesDir(), q).listFiles(); if (d != null) for (File s : d) { File[] y = s.listFiles((x, n) -> n.endsWith(".de")); if (y != null) for (File w : y) w.delete(); } }
        Dados.pref(c).edit().putInt("capasRegras", REGRAS).apply();
    }

    static File pasta(Context c, Sistemas.Sistema s) { return new File(c.getFilesDir(), "capas/" + s.id); }
    static File arquivo(Context c, Dados.Item i, int tipo) { return new File(c.getFilesDir(), PASTA[tipo] + "/" + i.sis.id + "/" + Dados.base(new File(i.caminho).getName()) + ".webp"); }
    /** Escolhidas pelo usuario no aparelho: valem mais que todas as outras. */
    static File escolhidas(Context c, Sistemas.Sistema s) { return new File(c.getFilesDir(), "capas-escolhidas/" + s.id); }
    static File escolhida(Context c, Dados.Item i, int tipo) { return new File(c.getFilesDir(), PASTA[tipo] + (tipo == CAPA ? "-escolhidas/" : "-escolhidos/") + i.sis.id + "/" + Dados.base(new File(i.caminho).getName()) + ".webp"); }
    /** A do usuario, se houver; senao, a automatica (que pode ainda nao existir). */
    static File vale(Context c, Dados.Item i, int tipo) { File f = escolhida(c, i, tipo); return f.isFile() ? f : arquivo(c, i, tipo); }
    /** Para o usuario escolher: as do libretro ou, sem nenhuma parecida, as do ScreenScraper por regiao. No cartucho, sempre as etiquetas do ScreenScraper. */
    void candidatas(Dados.Item i, int tipo, Consumer<List<String[]>> f) {
        fio.execute(() -> {   // nunca em fioFoto: o usuario esperaria toda a fila de etiquetas
            List<String[]> l = new ArrayList<>(); Pedido p = new Pedido(i, tipo);
            try {
                if (tipo != CARTUCHO) l = parecidas(p, 12, true);
                if (l.isEmpty()) for (String[] x : doScreenScraper(p)) l.add(new String[]{x[0], i.nome + " (" + regiao(x[1]) + ")"});
                if (l.size() > 12) l = new ArrayList<>(l.subList(0, 12));
            } catch (Exception x) { Log.w(LOG, "candidatas: " + x.getClass().getSimpleName()); }
            f.accept(l);
        });
    }
    /** O usuario nao quer foto neste cartucho: vale o modelo com a capa. */
    static File semFoto(Context c, Dados.Item i) { File f = escolhida(c, i, CARTUCHO); return new File(f.getParentFile(), f.getName().replaceAll("\\.webp$", ".sem")); }
    /** O que o usuario escolheu para o cartucho: arquivo da foto ou da etiqueta; vazio: usar a capa; nulo: automatico. Vale a ultima escolha. */
    static String escolha(Context c, Dados.Item i) {
        File e = escolhida(c, i, CARTUCHO), t = escolhida(c, i, ETIQUETA), capa = escolhida(c, i, CAPA); if (t.lastModified() > e.lastModified()) e = t;
        if (e.isFile() && e.lastModified() >= capa.lastModified()) return e.getPath();
        return capa.isFile() || semFoto(c, i).isFile() ? "" : null;
    }
    static boolean ehEtiqueta(String f) { return f.contains("/" + PASTA[ETIQUETA]); }
    static void automatico(Context c, Dados.Item i) { escolhida(c, i, CARTUCHO).delete(); escolhida(c, i, ETIQUETA).delete(); semFoto(c, i).delete(); }
    /** a = {fonte, nome} do libretro ou {endereco, rotulo} do ScreenScraper (no cartucho, uma etiqueta); null: a imagem em u. */
    void escolhe(Dados.Item i, int tipo, String[] a, Uri u, Consumer<Boolean> f) {
        fio.execute(() -> {
            boolean ok = false; int t = a != null && tipo == CARTUCHO ? ETIQUETA : tipo; File d = escolhida(c, i, t);
            try {
                if (a != null && a[0].startsWith("https://")) { byte[] b = imagemSS(a[0]); ok = b != null && guarda(b, d, t == ETIQUETA ? 640 : LADO); if (ok && t == ETIQUETA) corFamicom(new Pedido(i, t), d); }
                else if (a != null) ok = traz(a, d, tipo) == ACHOU;
                else try (InputStream e = c.getContentResolver().openInputStream(u)) { byte[] b = tudo(e); ok = b != null && guarda(b, d, tipo == FOTO ? 720 : tipo == CARTUCHO ? 640 : LADO); }
                if (ok && tipo == CARTUCHO) { semFoto(c, i).delete(); escolhida(c, i, t == ETIQUETA ? CARTUCHO : ETIQUETA).delete(); }
            } catch (Exception x) { Log.w(LOG, "escolhida: " + x.getClass().getSimpleName()) /* sem a mensagem: o endereco pode levar a credencial */; }
            f.accept(ok);
        });
    }
    void liga(boolean v) { viva = v; ouve(v); if (!v) { solta(); synchronized (this) { listas.clear(); } } }
    void fecha() { viva = false; ouve(false); fioRevisa.shutdown(); solta(); fio.shutdown(); fioFoto.shutdown(); }
    private void solta() { synchronized (fila) { for (Pedido p : fila) espera.remove(p.k); for (Pedido p : filaFoto) espera.remove(p.k); fila.clear(); filaFoto.clear(); } }
    /** Pedido do usuario: tenta de novo tambem os que nao tinham capa. */
    void denovo() {
        synchronized (fila) { espera.clear(); fila.clear(); filaFoto.clear(); rodada++; }
        for (String q : PASTA) { File[] d = new File(c.getFilesDir(), q).listFiles(); if (d != null) for (File s : d) { File[] f = s.listFiles((x, n) -> n.endsWith(".nao")); if (f != null) for (File x : f) x.delete(); } }
    }

    private static File origem(File f) { return new File(f.getParentFile(), f.getName().replaceAll("\\.webp$", ".de")); }
    private final ThreadPoolExecutor fioRevisa = new ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
    private volatile boolean revendo; private volatile List<Dados.Item> todos = Collections.emptyList();
    /** Com internet, cuida da biblioteca inteira, um jogo por vez: baixa a capa (e a etiqueta) que falta, mesmo de quem nunca apareceu na tela, e procura de novo
     *  as guardadas por regras antigas (sem anotacao de origem), trocando so se achar. A tela nunca fica vazia por isso. */
    void revisa(List<Dados.Item> jogos) {
        List<Dados.Item> l = new ArrayList<>(jogos); l.sort((x, y) -> x.sis.id.compareTo(y.sis.id)); todos = l;   // por sistema: cada lista de nomes e lida uma vez
        revisa();
    }
    private void revisa() {
        if (revendo || !viva || todos.isEmpty() || fioRevisa.isShutdown()) return; revendo = true; List<Dados.Item> l = todos;
        fioRevisa.execute(() -> {
            int falhas = 0, n = 0; boolean fim = false;
            try {
                List<Pedido> q = new ArrayList<>();
                for (int tipo : new int[]{CAPA, ETIQUETA, LOGO, FOTO}) for (Dados.Item i : l) if (pendente(i, tipo)) q.add(new Pedido(i, tipo));
                feitos = 0; total = q.size();
                for (Pedido p : q) {
                    if (!viva || falhas > 2 || !rede()) return;
                    baixando = true; chegou.andou(0);
                    if (pendente(p.item, p.tipo)) {   // a tela pode ter baixado este antes
                        File f = arquivo(c, p.item, p.tipo), nao = new File(f.getParentFile(), f.getName().replaceAll("\\.webp$", ".nao")); boolean falta = !f.isFile();
                        int r; try { r = busca(p, f); if (r == NAO_TEM && p.tipo != ETIQUETA && temSS(p)) { p.ss = true; r = busca(p, f); } } catch (IOException x) { r = FALHOU; }
                        if (r == FALHOU) { falhas++; continue; }
                        if (r == ACHOU) { n++; chegou.figura(p.chave, p.tipo, f.getPath()); }
                        else if (falta) { nao.getParentFile().mkdirs(); nao.delete(); nao.createNewFile(); } else anota(f, "?");
                    }
                    feitos++;
                }
                fim = falhas == 0;
            } catch (Exception x) { Log.w(LOG, "revisa: " + x.getClass().getSimpleName()); }
            finally { baixando = false; revendo = false; if (n > 0) Log.i(LOG, "biblioteca: " + n + " imagens"); chegou.andou(fim ? n : 0); }
        });
    }
    /** Andamento, para a tela: baixando agora, quantas ja foram e de quantas. Parado antes do fim (sem internet, cota do site), as que faltam continuam contadas. */
    volatile boolean baixando; volatile int feitos, total;
    private boolean pendente(Dados.Item i, int tipo) {
        if (tipo == ETIQUETA && (!Conta.tem(c) || !Pecas.temCartuchoReal(i) && !Pecas.disco(i))) return false;
        File f = arquivo(c, i, tipo); if (tipo == CAPA && i.capa != null && !f.getPath().equals(i.capa)) return false;   // a do usuario
        if (f.isFile()) return !origem(f).isFile();
        if (tipo == LOGO || tipo == FOTO) return false;   // so de quem aparece na tela
        long a = System.currentTimeMillis(), q = new File(f.getParentFile(), f.getName().replaceAll("\\.webp$", ".nao")).lastModified(); return !(q > 0 && a >= q && a - q < SEM_CAPA);
    }
    /** A internet voltou com a tela inicial aberta. */
    private final ConnectivityManager.NetworkCallback voltou = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities k) { if (k.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) revisa(); }
    };
    private boolean ouvindo;
    private void ouve(boolean v) {
        if (v == ouvindo) return; ConnectivityManager m = c.getSystemService(ConnectivityManager.class);
        try { if (v) m.registerDefaultNetworkCallback(voltou); else m.unregisterNetworkCallback(voltou); ouvindo = v; } catch (RuntimeException x) { Log.w(LOG, "rede: " + x.getClass().getSimpleName()); }
    }
    private static void anota(File f, String de) { try (FileOutputStream s = new FileOutputStream(origem(f))) { s.write(de.getBytes("UTF-8")); } catch (IOException x) { Log.w(LOG, "origem: " + x.getClass().getSimpleName()); } }

    /** Chamado ao desenhar: barato quando ja foi pedido. O ultimo a aparecer passa na frente. */
    void pede(Dados.Item i, int tipo) {
        if (!viva) return;
        String k = tipo + i.chave; ArrayDeque<Pedido> q = tipo == ETIQUETA ? filaFoto : fila;
        synchronized (fila) {
            Long t = espera.get(k); if (t != null && SystemClock.elapsedRealtime() < t) return;
            espera.put(k, Long.MAX_VALUE); q.addFirst(new Pedido(i, tipo));
            if (q.size() > FILA) espera.remove(q.removeLast().k);
        }
        ThreadPoolExecutor x = q == fila ? fio : fioFoto; if (!x.isShutdown()) x.execute(() -> um(q));
    }

    private void um(ArrayDeque<Pedido> q) {
        Pedido p; int vez; synchronized (fila) { p = q.pollFirst(); vez = rodada; } if (p == null) return;
        int r = FALHOU; long volta = SEM_REDE; File f = new File(c.getFilesDir(), PASTA[p.tipo] + "/" + p.sis.id + "/" + p.titulo + ".webp"), nao = new File(f.getParentFile(), p.titulo + ".nao");
        try {
            long n = nao.lastModified(), a = System.currentTimeMillis();
            if (f.isFile()) r = ACHOU;
            else if (n > 0 && a >= n && a - n < SEM_CAPA) r = NAO_TEM;
            else if (rede()) {
                volta = DENOVO; r = busca(p, f);
                if (r == NAO_TEM && !p.ss && p.tipo < CARTUCHO && temSS(p)) {   // o libretro nao tem: ScreenScraper, na fila devagar
                    p.ss = true; synchronized (fila) { if (vez != rodada || !viva) { if (vez == rodada) espera.remove(p.k); return; } filaFoto.addLast(p); if (filaFoto.size() > FILA) espera.remove(filaFoto.removeLast().k); }
                    if (!fioFoto.isShutdown()) fioFoto.execute(() -> um(filaFoto)); return;
                }
                if (r == NAO_TEM) { nao.getParentFile().mkdirs(); nao.delete(); nao.createNewFile(); }
                Log.i(LOG, (r == ACHOU ? "achou " : r == NAO_TEM ? "sem " : "tentar depois ") + PASTA[p.tipo] + ": " + p.titulo);
            }
        } catch (Throwable x) { Log.w(LOG, p.titulo, x); }
        synchronized (fila) { if (vez == rodada) espera.put(p.k, r == FALHOU ? SystemClock.elapsedRealtime() + volta : Long.MAX_VALUE); }
        if (r == ACHOU) chegou.figura(p.chave, p.tipo, f.getPath());
    }
    private boolean rede() {
        ConnectivityManager m = c.getSystemService(ConnectivityManager.class); Network n = m.getActiveNetwork();
        NetworkCapabilities k = n == null ? null : m.getNetworkCapabilities(n);
        return k != null && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    /** {fonte, nome} das imagens. No maximo duas listas na memoria (capas e logotipos do sistema da vez). As fotos usam os nomes das capas. */
    private synchronized List<String[]> parecidas(Pedido p, int max, boolean folga) throws IOException {
        String de = (p.tipo == LOGO ? "logos/" : "capas/") + p.sis.id; Nomes.Lista lista = listas.get(de);
        if (lista == null) { try (BufferedReader r = abre(c, de)) { lista = Nomes.le(r); } listas.put(de, lista); }
        String[] t = {p.titulo}, k = curto(p), a = apelido(p); if (k != null) t = k; if (a != null) t = a;
        List<String[]> o = new ArrayList<>();
        for (String x : t) {
            List<Integer> q = new ArrayList<>();
            if (!folga) { int i = Nomes.acha(lista, x); if (i >= 0) q.add(i); }
            if (folga || max > 1) for (int i : Nomes.parecidas(lista, x, max, folga)) if (!q.contains(i)) q.add(i);
            for (int i : q) if (o.size() < max) o.add(new String[]{lista.fontes.get(lista.fonte.get(i)), lista.nomes.get(i), lista.versoes.get(lista.fonte.get(i))});
            if (!o.isEmpty()) break;
        }
        return o;
    }
    /** Jogos traduzidos por fas, que no libretro so existem com o nome original (capas/apelidos: sistema, nome traduzido, nome da lista). */
    private volatile Map<String, String[]> apelidos;
    private String[] apelido(Pedido p) throws IOException {
        if (apelidos == null) { Map<String, String[]> m = new HashMap<>(); try (BufferedReader r = abre(c, "capas/apelidos")) { for (String x; (x = r.readLine()) != null; ) { String[] t = x.split("\t"); m.put(t[0] + "\t" + Nomes.norm(t[1]), new String[]{t[2]}); } } apelidos = m; }
        return apelidos.get(p.sis.id + "\t" + Nomes.norm(p.titulo));
    }
    static boolean deCurtos(Sistemas.Sistema s) { return s.id.equals("arcade") || s.id.equals("naomi"); }
    /** Nome curto do arcade (mslug) -> titulo e, nos clones, titulo do original. */
    static Map<String, String[]> curtos(Context c, Set<String> quais) throws IOException {   // le a lista toda, guarda so os pedidos
        Map<String, String[]> m = new HashMap<>();
        try (BufferedReader r = abre(c, "capas/curtos")) {
            for (String x; (x = r.readLine()) != null && m.size() < quais.size(); ) { String k = x.substring(0, x.indexOf('\t')); if (quais.contains(k)) m.put(k, x.substring(k.length() + 1).split("\t")); }
        }
        return m;
    }
    private String[] curto(Pedido p) throws IOException { String k = p.titulo.trim().toLowerCase(Locale.ROOT); return deCurtos(p.sis) ? curtos(c, Collections.singleton(k)).get(k) : null; }
    private static BufferedReader abre(Context c, String n) throws IOException { return new BufferedReader(new InputStreamReader(c.getAssets().open(n + ".txt"), "UTF-8"), 1 << 16); }

    private int busca(Pedido p, File f) throws IOException {
        return p.ss || p.tipo == ETIQUETA ? temSS(p) ? naScreenScraper(p, f) : NAO_TEM : libretro(p, f);
    }
    private static int platScreenScraper(String id) {
        switch (id) {
            case "megadrive": return 1; case "mastersystem": return 2; case "nes": return 3; case "snes": return 4; case "gb": return 9; case "gbc": return 10; case "gba": return 12; case "gc": return 13; case "n64": return 14; case "nds": return 15; case "wii": return 16; case "n3ds": return 17;
            case "sega32x": return 19; case "segacd": return 20; case "gamegear": return 21; case "saturn": return 22; case "dreamcast": return 23; case "ngp": return 25; case "atari2600": return 26; case "atarilynx": return 28; case "pcengine": return 31; case "wonderswan": return 45;
            case "naomi": return 56; case "psx": return 57; case "ps2": return 58; case "psp": return 61; case "arcade": return 75; default: return 0;
        }
    }
    private boolean temSS(Pedido p) { return Conta.tem(c) && platScreenScraper(p.sis.id) != 0; }
    /** Nome da imagem no ScreenScraper, por tipo. */
    private static final String[] NOSS = {"box-2D", "wheel", "ss", "support-texture", "support-texture"};
    private static final String DISCO = "support-2D";
    private static final java.util.regex.Pattern NUMERO = java.util.regex.Pattern.compile("(?i)\\((?:disc|disk|cd) ?(\\d)");
    private static volatile long pausaSS;
    /** Entrou ou saiu da conta: procura de novo o que faltava, sem esperar a pausa da outra. */
    void contaMudou() { pausaSS = 0; synchronized (fichas) { fichas.clear(); } denovo(); }
    private static final Map<String, JSONArray> fichas = new LinkedHashMap<String, JSONArray>(8, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, JSONArray> e) { return size() > 6; } };
    /** Imagens do jogo no ScreenScraper (uma consulta serve para capa, logotipo, foto e etiqueta); nulo: o jogo nao existe la. O endereco leva a credencial: nunca vai para o registro. */
    private JSONArray ficha(Pedido p) throws IOException, JSONException {
        synchronized (fichas) {
            if (fichas.containsKey(p.chave)) return fichas.get(p.chave);
            if (SystemClock.elapsedRealtime() < pausaSS) throw new IOException("em pausa");
            JSONArray l = null;
            try {
                String n = new File(p.item.caminho).getName(); l = consulta(p, n);
                if (l == null) {   // sem regiao no nome, o site as vezes nao acha ou responde "nao e um jogo" (Guardian Heroes): tenta o nome completo do libretro
                    List<String[]> a = parecidas(new Pedido(p.item, CAPA), 1, false); String t = a.isEmpty() ? null : a.get(0)[1] + "." + Dados.ext(n); if (t != null && !t.equalsIgnoreCase(n)) l = consulta(p, t);
                    if (l == null && !a.isEmpty() && p.sis.id.equals("dreamcast") && (a.get(0)[0].equals("Atomiswave") || a.get(0)[0].equals("Sega - Naomi"))) {   // convertido do arcade: o site so conhece o original, pelo nome curto
                        String k = curtoDe(a.get(0)[1]); if (k != null) l = consulta(p, k + ".zip", a.get(0)[0].equals("Atomiswave") ? 53 : 56); if (l != null) synchronized (deArcade) { deArcade.add(p.chave); }
                    }
                }
            } catch (IOException x) {
                pausa(x); throw new IOException(x.getClass().getSimpleName());
            }
            fichas.put(p.chave, l); return l;
        }
    }
    private final Set<String> deArcade = new HashSet<>();
    private boolean veioDoArcade(Pedido p) { synchronized (deArcade) { return deArcade.contains(p.chave); } }
    /** Titulo do arcade -> nome curto (Maximum Speed -> maxspeed). */
    private String curtoDe(String titulo) throws IOException {
        String t = Nomes.norm(titulo); try (BufferedReader r = abre(c, "capas/curtos")) { for (String x; (x = r.readLine()) != null; ) { String[] k = x.split("\t"); if (k.length == 2 && Nomes.norm(k[1]).equals(t)) return k[0]; } }
        return null;
    }
    /** A etiqueta do cartucho de arcade e quadrada: vira a face de um disco, com o furo. */
    private static byte[] emDisco(byte[] d) {
        Bitmap a = BitmapFactory.decodeByteArray(d, 0, d.length); if (a == null) return null; int l = Math.min(a.getWidth(), a.getHeight());
        Bitmap b = Bitmap.createBitmap(l, l, Bitmap.Config.ARGB_8888); android.graphics.Canvas o = new android.graphics.Canvas(b); android.graphics.Paint q = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        o.drawCircle(l / 2f, l / 2f, l * .494f, q); q.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)); o.drawBitmap(a, (l - a.getWidth()) / 2f, (l - a.getHeight()) / 2f, q);
        q.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)); o.drawCircle(l / 2f, l / 2f, l * .15f, q);
        ByteArrayOutputStream s = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.PNG, 100, s); return s.toByteArray();
    }
    private JSONArray consulta(Pedido p, String nome) throws IOException, JSONException { return consulta(p, nome, platScreenScraper(p.sis.id)); }
    private JSONArray consulta(Pedido p, String nome, int plat) throws IOException, JSONException {
        byte[] b = pega("https://api.screenscraper.fr/api2/jeuInfos.php?" + Chave.le(c) + Conta.parte(c) + "&output=json&romtype=rom&systemeid=" + plat + "&romnom=" + Uri.encode(nome)); if (b == null) return null;
        JSONObject j = new JSONObject(new String(b, "UTF-8")).getJSONObject("response").getJSONObject("jeu"); JSONArray l = j.optJSONArray("medias"), nn = j.optJSONArray("noms");
        if (nn != null && nn.length() > 0) {   // o site procura por aproximacao: so vale se for o mesmo jogo
            List<String> o = new ArrayList<>(), q = new ArrayList<>(); for (int i = 0; i < nn.length(); i++) o.add(nn.getJSONObject(i).optString("text"));
            q.add(p.titulo); String[] k = curto(p); if (k != null) { q.clear(); q.addAll(java.util.Arrays.asList(k)); } for (String[] x : parecidas(new Pedido(p.item, CAPA), 3, false)) q.add(x[1]);
            boolean ok = false; for (String x : q) ok |= Nomes.mesmo(x, o); if (!ok) { Log.i(LOG, "screenscraper devolveu outro jogo: " + p.titulo + " -> " + o.get(0)); return null; }
        }
        return j.optBoolean("notgame") || l == null || l.length() == 0 ? null : l;
    }
    /** Cota, bloqueio ou site cheio, na consulta ou na imagem: para de pedir por um tempo. */
    private static void pausa(IOException x) {
        String m = String.valueOf(x.getMessage()); int k = m.matches("codigo \\d+") ? Integer.parseInt(m.substring(7)) : 0;
        if (k > 0) { pausaSS = SystemClock.elapsedRealtime() + (k == 429 ? 1 : k == 403 || k == 423 || k == 426 || k == 430 || k == 431 ? 60 : 10) * 60 * 1000L; Log.w(LOG, "screenscraper: pausa, " + m); }
    }
    private static byte[] imagemSS(String u) throws IOException {
        if (SystemClock.elapsedRealtime() < pausaSS) throw new IOException("em pausa");
        try { return pega(u); } catch (IOException x) { pausa(x); throw x; }
    }
    /** {endereco, regiao} das imagens do tipo pedido, uma por regiao, da melhor para a pior. */
    private List<String[]> doScreenScraper(Pedido p) throws IOException, JSONException {
        List<String[]> o = new ArrayList<>(); if (!temSS(p)) return o;
        JSONArray l = ficha(p); if (l == null) return o;
        Set<String> ja = new HashSet<>(); List<String> ordem = java.util.Arrays.asList(Pecas.regioes(p.item));
        String tipo = p.tipo == ETIQUETA && Pecas.disco(p.item) && !veioDoArcade(p) ? DISCO : NOSS[p.tipo]; java.util.regex.Matcher d = NUMERO.matcher(p.titulo); int num = d.find() ? Math.max(1, Integer.parseInt(d.group(1))) : 1;
        for (int vez = num; o.isEmpty() && vez > 0; vez = vez > 1 ? 1 : 0) for (int i = 0; i < l.length(); i++) {   // disco 2 sem imagem propria: vale o primeiro
            JSONObject m = l.getJSONObject(i); if (!tipo.equals(m.optString("type")) || m.optInt("support", 1) != vez) continue;
            String u = m.optString("url"), h = Uri.parse(u).getHost(), r = m.optString("region"); if (h == null || !h.endsWith(".screenscraper.fr") || !u.startsWith("https://") || !ja.add(r)) continue;
            o.add(new String[]{u.replace(" ", "%20") + "&maxwidth=640&maxheight=640", r});
        }
        o.sort((x, y) -> Integer.compare(ordem.indexOf(x[1]) & 63, ordem.indexOf(y[1]) & 63)); return o;   // regiao desconhecida (-1) vai para o fim
    }
    private static String regiao(String r) {
        switch (r) { case "us": return "USA"; case "eu": return "Europe"; case "jp": return "Japan"; case "br": return "Brazil"; case "wor": return "World"; case "ss": return "ScreenScraper"; default: return r.toUpperCase(Locale.ROOT); }
    }
    /** Etiqueta japonesa de NES: guarda a cor do plastico, lida na aba de baixo da imagem do cartucho. Sem ela o cartucho fica preto. */
    private void corFamicom(Pedido p, File etiqueta) {
        File f = Pecas.corDe(etiqueta); f.delete(); if (!p.sis.id.equals("nes")) return;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeFile(etiqueta.getPath(), o); if (o.outWidth <= o.outHeight * 1.2f) return;
            JSONArray l = ficha(p); for (int i = 0; l != null && i < l.length(); i++) {
                JSONObject m = l.getJSONObject(i); String u = m.optString("url"), h = Uri.parse(u).getHost(); if (!DISCO.equals(m.optString("type")) || !"jp".equals(m.optString("region")) || h == null || !h.endsWith(".screenscraper.fr") || !u.startsWith("https://")) continue;
                byte[] d = imagemSS(u.replace(" ", "%20") + "&maxwidth=120&maxheight=120"); Bitmap b = d == null ? null : BitmapFactory.decodeByteArray(d, 0, d.length); if (b == null) return;
                int r = 0, g = 0, a = 0, n = 0, w = b.getWidth(), y1 = Math.round(b.getHeight() * .93f); for (int y = Math.round(b.getHeight() * .84f); y < y1; y++) for (int x = w / 4; x < w * 3 / 4; x++) { int v = b.getPixel(x, y); if (v >>> 24 < 250) continue; r += v >> 16 & 255; g += v >> 8 & 255; a += v & 255; n++; }
                if (n > 0) try (FileOutputStream s = new FileOutputStream(f)) { s.write(Integer.toHexString(0xFF000000 | r / n << 16 | g / n << 8 | a / n).getBytes("US-ASCII")); }
                return;
            }
        } catch (IOException | JSONException x) { Log.w(LOG, "cor do cartucho: " + x.getClass().getSimpleName()); }
    }
    private int naScreenScraper(Pedido p, File f) {
        try {
            for (String[] x : doScreenScraper(p)) { byte[] b = imagemSS(x[0]); if (b != null && p.tipo == ETIQUETA && veioDoArcade(p)) b = emDisco(b); if (b != null && guarda(b, f, p.tipo >= CARTUCHO ? 640 : LADO)) { if (p.tipo == ETIQUETA) corFamicom(p, f); anota(f, "ScreenScraper\t" + x[1]); Log.i(LOG, "screenscraper " + x[1] + ": " + p.titulo); return ACHOU; } }
            return NAO_TEM;
        } catch (JSONException x) { Log.w(LOG, "screenscraper: resposta estranha"); }
        catch (IOException x) { String m = String.valueOf(x.getMessage()); Log.w(LOG, "screenscraper: " + (m.matches("codigo \\d+|em pausa|[A-Za-z]+") ? m : x.getClass().getSimpleName())); }
        return FALHOU;
    }
    private int libretro(Pedido p, File f) throws IOException {
        int r = NAO_TEM; Set<String> ja = new HashSet<>(); List<String[]> a = parecidas(p, 3, false);   // a imagem pode faltar ou vir estragada: valem as outras versoes do mesmo jogo
        for (String[] x : a) if (ja.add(x[0] + x[1])) { r = traz(x, f, p.tipo); if (r != NAO_TEM) return r; }
        return r;
    }
    private int traz(String[] a, File f, int tipo) {
        String v = a.length > 2 ? a[2] : "HEAD";   // a versao em que a lista foi feita: os nomes de la mudam com o tempo
        int r = baixa(SERVIDOR + Uri.encode(a[0].replace(' ', '_')) + "/" + v + "/" + REMOTA[tipo] + "/", a[1], f, true);
        if (r == ACHOU) anota(f, a[0] + "\t" + a[1]); return r;
    }
    private int baixa(String base, String nome, File f, boolean atalho) {
        try {
            byte[] d = pega(base + Uri.encode(nome) + ".png"); if (d == null) return NAO_TEM;
            // capas repetidas sao atalhos: o arquivo traz so o nome da outra
            if (atalho && d.length < 512) { String t = new String(d, "UTF-8").trim(); return t.endsWith(".png") && t.indexOf('/') < 0 ? baixa(base, t.substring(0, t.length() - 4), f, false) : NAO_TEM; }
            return guarda(d, f) ? ACHOU : NAO_TEM;
        } catch (IOException x) { Log.w(LOG, "rede: " + x); return FALHOU; }
    }
    /** Conteudo do endereco, ou null quando ele nao existe. */
    private static byte[] pega(String u) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
        try {
            h.setConnectTimeout(8000); h.setReadTimeout(20000); h.setRequestProperty("User-Agent", "Mozilla/5.0");
            int s = h.getResponseCode(); if (s == 404 || s == 410) return null; if (s != 200) throw new IOException("codigo " + s);
            try (InputStream i = h.getInputStream()) { return tudo(i); }
        } finally { h.disconnect(); }
    }
    private static byte[] tudo(InputStream i) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384];
        for (int n; (n = i.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > LIMITE) return null; }
        return o.toByteArray();
    }
    private static boolean guarda(byte[] d, File f) throws IOException { return guarda(d, f, LADO); }
    private static boolean guarda(byte[] d, File f, int lado) throws IOException {
        // PNG cortado no servidor abriria com a metade de baixo vazia
        if (d.length > 24 && d[0] == (byte) 0x89 && !new String(d, d.length - 24, 24, "ISO-8859-1").contains("IEND")) return false;
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeByteArray(d, 0, d.length, o);
        int m = Math.max(o.outWidth, o.outHeight); if (m <= 0) return false;
        o.inJustDecodeBounds = false; o.inSampleSize = 1; while (m / (o.inSampleSize * 2) >= lado) o.inSampleSize *= 2;
        Bitmap b = BitmapFactory.decodeByteArray(d, 0, d.length, o); if (b == null) return false;
        m = Math.max(b.getWidth(), b.getHeight());
        if (m > lado) b = Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() * lado / m), Math.max(1, b.getHeight() * lado / m), true);
        f.getParentFile().mkdirs(); File t = File.createTempFile("capa", ".tmp", f.getParentFile());
        try (FileOutputStream s = new FileOutputStream(t)) { if (!b.compress(Bitmap.CompressFormat.WEBP_LOSSY, 82, s)) return false; }
        if (t.renameTo(f)) return true;
        t.delete(); return false;
    }
}
