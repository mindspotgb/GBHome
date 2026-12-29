package gbdroid.inicio;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/** Envio de jogos pelo navegador, na mesma rede. So existe com a tela dele aberta. So recebe: nao lista nem entrega arquivos do aparelho. */
final class Envio {
    private static final String LOG = "GBDInicio", ANTES = ".gbhome-", DEPOIS = ".part"; private static final long FOLGA = 200L << 20;
    private static final Set<String> TRILHAS = new HashSet<>(Arrays.asList("bin", "img", "sub", "mdf", "raw"));   // acompanham cue, ccd, mds e gdi
    /** Textos da pagina: nome no javascript = recurso web_<nome>. */
    private static final int[] TEXTOS = {R.string.web_titulo, R.string.web_pin, R.string.web_entrar, R.string.web_pin_errado, R.string.web_escolher, R.string.web_solte, R.string.web_pasta, R.string.web_pasta_dica, R.string.web_sistema, R.string.web_enviar, R.string.web_onde, R.string.web_livre, R.string.web_pronto, R.string.web_existe, R.string.web_trocar, R.string.web_tipo, R.string.web_espaco, R.string.web_falhou, R.string.web_fechado, R.string.web_denovo, R.string.web_falta};

    String endereco, pin; volatile String nome; volatile long feito, total; volatile int quantos; volatile String ultimo;
    private final Context c; private final Runnable mudou, chegou; private final SecureRandom sorte = new SecureRandom();
    /** O navegador abre conexoes de reserva e as deixa mudas: precisam caber sem travar as demais. */
    private final ExecutorService turma = new ThreadPoolExecutor(0, 24, 20, TimeUnit.SECONDS, new SynchronousQueue<>()); private final Set<Socket> abertos = Collections.synchronizedSet(new HashSet<>());
    private ServerSocket porta; private volatile boolean fim; private String chave, host; private int erros; private long avisou;

    Envio(Context c, Runnable mudou, Runnable chegou) { this.c = c; this.mudou = mudou; this.chegou = chegou; }

    /** Endereco na rede Wi-Fi (ou cabo). Nulo: sem rede. */
    private static InetAddress rede(Context c) {
        ConnectivityManager m = c.getSystemService(ConnectivityManager.class);
        for (Network n : m.getAllNetworks()) {
            NetworkCapabilities q = m.getNetworkCapabilities(n); LinkProperties l = m.getLinkProperties(n);
            if (q == null || l == null || !q.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !q.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue;
            for (LinkAddress a : l.getLinkAddresses()) if (a.getAddress() instanceof Inet4Address && !a.getAddress().isLoopbackAddress()) return a.getAddress();
        }
        return null;
    }
    boolean abre() {
        InetAddress a = rede(c); if (a == null) return false;
        for (int p = 8080; p < 8090 && porta == null; p++) try { ServerSocket s = new ServerSocket(); s.setReuseAddress(true); s.bind(new InetSocketAddress(a, p), 16); porta = s; } catch (IOException x) { Log.w(LOG, "porta " + p, x); }
        if (porta == null) return false;
        host = a.getHostAddress() + ":" + porta.getLocalPort(); endereco = "http://" + host; novoPin(); byte[] b = new byte[16]; sorte.nextBytes(b); chave = hexa(b);
        ServerSocket s = porta;
        new Thread(() -> {
            limpa();
            while (!fim) try { Socket k = s.accept(); k.setSoTimeout(8000); abertos.add(k); if (fim) { k.close(); return; } try { turma.execute(() -> atende(k)); } catch (RejectedExecutionException x) { abertos.remove(k); k.close(); } } catch (Exception x) { if (!fim) Log.w(LOG, "envio", x); if (s.isClosed()) return; }
        }, "envio").start();
        return true;
    }
    void fecha() {
        fim = true; turma.shutdown(); try { if (porta != null) porta.close(); } catch (IOException x) { /* ja fechada */ }
        synchronized (abertos) { for (Socket s : abertos) try { s.close(); } catch (IOException x) { /* ja fechado */ } }
    }
    boolean enviando() { return nome != null; }
    private void novoPin() { pin = String.format(Locale.ROOT, "%06d", sorte.nextInt(1000000)); erros = 0; }
    private static String hexa(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x)); return s.toString(); }

    // ---- pedidos

    private static final class Erro extends Exception { final int n; Erro(int n, String m) { super(m); this.n = n; } }

    private void atende(Socket s) {
        try (Socket k = s) {
            InputStream e = k.getInputStream(); OutputStream o = k.getOutputStream();
            String[] l = cabeca(e).split("\r\n"); k.setSoTimeout(30000); String[] q = l[0].split(" "); if (q.length != 3) return;
            Map<String, String> h = new HashMap<>(); for (int i = 1; i < l.length; i++) { int d = l[i].indexOf(':'); if (d > 0) h.put(l[i].substring(0, d).trim().toLowerCase(Locale.ROOT), l[i].substring(d + 1).trim()); }
            try {
                String og = h.get("origin"); if (!host.equals(h.get("host")) || og != null && !og.equals(endereco)) throw new Erro(403, "host");   // so a nossa pagina, pelo nosso endereco
                int i = q[1].indexOf('?'); String onde = i < 0 ? q[1] : q[1].substring(0, i); Map<String, String> v = new HashMap<>();
                if (i >= 0) for (String x : q[1].substring(i + 1).split("&")) { int d = x.indexOf('='); if (d > 0) v.put(x.substring(0, d), URLDecoder.decode(x.substring(d + 1), "UTF-8")); }
                long t = h.containsKey("content-length") ? Long.parseLong(h.get("content-length")) : 0; if (h.containsKey("transfer-encoding") || t < 0) throw new Erro(411, "tamanho");
                if (q[0].equals("GET") && onde.equals("/")) { responde(o, 200, "text/html; charset=utf-8", pagina()); return; }
                if (q[0].equals("GET") && onde.equals("/icone.png")) { responde(o, 200, "image/png", icone()); return; }
                if (q[0].equals("GET") && onde.equals("/sis")) { responde(o, 200, "image/png", sisPng(v.get("id"))); return; }   // icone do sistema (img-src 'self')
                if (q[0].equals("POST") && onde.equals("/entrar")) { json(o, 200, new JSONObject().put("chave", entra(le(e, (int) Math.min(t, 64))))); return; }
                String c = h.get("x-gbhome"); if (c == null || !MessageDigest.isEqual(c.getBytes(StandardCharsets.UTF_8), chave.getBytes(StandardCharsets.UTF_8))) throw new Erro(401, "chave");
                if (q[0].equals("GET") && onde.equals("/info")) { json(o, 200, info()); return; }
                if (q[0].equals("GET") && onde.equals("/pode")) { confere(v, Long.parseLong(v.getOrDefault("tam", "0"))); json(o, 200, new JSONObject().put("ok", true)); return; }
                if (q[0].equals("PUT") && onde.equals("/arquivo")) { if ("100-continue".equalsIgnoreCase(h.get("expect"))) { o.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes(StandardCharsets.US_ASCII)); o.flush(); } recebe(e, v, t); json(o, 200, new JSONObject().put("ok", true)); return; }
                throw new Erro(404, "nada");
            } catch (Erro x) { json(o, x.n, new JSONObject().put("erro", x.getMessage())); k.shutdownOutput(); escoa(e); }
            catch (IllegalArgumentException x) { json(o, 400, new JSONObject().put("erro", "pedido")); }
        } catch (java.net.SocketTimeoutException | EOFException x) { /* reserva do navegador, ou envio cortado */ }
        catch (Exception x) { if (!fim) Log.w(LOG, "envio: " + x); }
        finally { abertos.remove(s); }
    }
    private static String cabeca(InputStream e) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); int f = 0, x;
        while (f < 4) { x = e.read(); if (x < 0 || b.size() > 16384) throw new EOFException("cabecalho"); b.write(x); f = x == (f % 2 == 0 ? '\r' : '\n') ? f + 1 : x == '\r' ? 1 : 0; }
        return b.toString("UTF-8");
    }
    private static String le(InputStream e, int n) throws IOException { byte[] b = new byte[n]; int p = 0, r; while (p < n && (r = e.read(b, p, n - p)) > 0) p += r; return new String(b, 0, p, StandardCharsets.UTF_8); }
    /** Recusado no meio: consome um pouco do que ja vinha, para o navegador ler a resposta. */
    private static void escoa(InputStream e) { byte[] b = new byte[65536]; long n = 0; try { int r; while (n < 8 << 20 && (r = e.read(b)) > 0) n += r; } catch (IOException x) { /* fechou */ } }
    private static void json(OutputStream o, int n, JSONObject j) throws IOException { responde(o, n, "application/json; charset=utf-8", j.toString().getBytes(StandardCharsets.UTF_8)); }
    private static void responde(OutputStream o, int n, String tipo, byte[] b) throws IOException {
        o.write(("HTTP/1.1 " + n + " " + (n == 200 ? "OK" : "Erro") + "\r\nContent-Type: " + tipo + "\r\nContent-Length: " + b.length + "\r\nConnection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n"
                + "Content-Security-Policy: default-src 'none'; img-src 'self'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        o.write(b); o.flush();
    }
    /** Cinco erros e o PIN muda: adivinhar por tentativa nao funciona. */
    private synchronized String entra(String t) throws Erro {
        if (MessageDigest.isEqual(t.trim().getBytes(StandardCharsets.UTF_8), pin.getBytes(StandardCharsets.UTF_8))) { erros = 0; return chave; }
        try { Thread.sleep(400); } catch (InterruptedException x) { Thread.currentThread().interrupt(); }
        if (++erros >= 5) { novoPin(); mudou.run(); }
        throw new Erro(403, "pin");
    }
    private byte[] pagina() throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); try (InputStream e = c.getAssets().open("envio.html")) { byte[] x = new byte[8192]; int n; while ((n = e.read(x)) > 0) b.write(x, 0, n); }
        JSONObject t = new JSONObject(); for (int k : TEXTOS) t.put(c.getResources().getResourceEntryName(k).substring(4), c.getString(k));
        return b.toString("UTF-8").replace("__LINGUA__", c.getResources().getConfiguration().getLocales().get(0).getLanguage()).replace("__TEXTOS__", t.toString().replace("<", "\\u003c")).getBytes(StandardCharsets.UTF_8);
    }
    private byte[] icone() throws IOException {
        android.graphics.drawable.Drawable d = c.getDrawable(R.mipmap.icone); android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888); d.setBounds(0, 0, 96, 96); d.draw(new android.graphics.Canvas(b));
        ByteArrayOutputStream o = new ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); return o.toByteArray();
    }
    /** Icone do sistema (drawable sis_<id>) como PNG, para a lista da pagina de envio. */
    private byte[] sisPng(String id) throws Erro, IOException {
        if (id == null || Sistemas.porId(id) == null) throw new Erro(404, "sis");
        int r = c.getResources().getIdentifier("sis_" + id, "drawable", c.getPackageName()); if (r == 0) throw new Erro(404, "sis");
        android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeResource(c.getResources(), r); if (b == null) throw new Erro(404, "sis");
        ByteArrayOutputStream o = new ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); return o.toByteArray();
    }

    // ---- destino

    private List<StorageVolume> memorias() { List<StorageVolume> l = new ArrayList<>(); for (StorageVolume v : c.getSystemService(StorageManager.class).getStorageVolumes()) if (v.getDirectory() != null && Environment.MEDIA_MOUNTED.equals(v.getState())) l.add(v); return l; }
    private JSONObject info() throws Exception {
        JSONArray s = new JSONArray(), m = new JSONArray();
        for (Sistemas.Sistema x : Sistemas.TODOS) s.put(new JSONObject().put("id", x.id).put("nome", x.nome).put("ext", new JSONArray(aceita(x))).put("pastas", new JSONArray(x.pastas)));
        List<StorageVolume> l = memorias(); for (int k = 0; k < l.size(); k++) m.put(new JSONObject().put("id", k).put("nome", l.get(k).isPrimary() ? c.getString(R.string.web_interna) : l.get(k).getDescription(c)).put("livre", Math.max(0, l.get(k).getDirectory().getUsableSpace() - FOLGA)));
        return new JSONObject().put("sistemas", s).put("memorias", m);
    }
    private static Set<String> aceita(Sistemas.Sistema s) { Set<String> e = new HashSet<>(s.ext); if (e.contains("cue") || e.contains("gdi")) e.addAll(TRILHAS); return e; }
    /** A pasta do sistema que ja existe (com qualquer apelido), ou Roms/<sistema>. */
    private static File pasta(File v, Sistemas.Sistema s, boolean cartao) {
        File roms = null; File[] f = v.listFiles(); if (f != null) for (File x : f) if (x.isDirectory() && x.getName().equalsIgnoreCase("roms")) roms = x;
        for (File r : cartao ? new File[]{roms, v} : new File[]{roms}) { f = r == null ? null : r.listFiles(); if (f != null) for (File x : f) if (x.isDirectory() && Sistemas.porPasta(x.getName()) == s) return x; }
        return new File(roms != null ? roms : new File(v, "Roms"), s.id);
    }
    /** So o nome do arquivo, sem nada que saia da pasta ou que o cartao recuse. */
    static String seguro(String n) {
        if (n == null) return ""; n = n.substring(Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\')) + 1).replaceAll("[\\p{Cntrl}:*?\"<>|]", "_").trim();
        while (n.startsWith(".")) n = n.substring(1); while (n.endsWith(".") || n.endsWith(" ")) n = n.substring(0, n.length() - 1);
        return n.getBytes(StandardCharsets.UTF_8).length > 230 ? "" : n;
    }
    /** Subpasta do jogo dentro da pasta do sistema ("Jogo/CD"): duas no maximo, o que a biblioteca le. Vazio: direto na pasta. */
    static String sub(String t) {
        List<String> l = new ArrayList<>(); if (t != null) for (String x : t.split("[/\\\\]")) { x = seguro(x); if (!x.isEmpty()) l.add(x); }
        return String.join("/", l.subList(Math.max(0, l.size() - 2), l.size()));
    }
    private File confere(Map<String, String> v, long tam) throws Erro {
        Sistemas.Sistema s = Sistemas.porId(v.getOrDefault("sis", "")); String n = seguro(v.get("nome")); List<StorageVolume> l = memorias(); int k = Integer.parseInt(v.getOrDefault("mem", "0"));
        if (s == null || n.isEmpty() || k < 0 || k >= l.size()) throw new Erro(400, "pedido");
        if (!aceita(s).contains(Dados.ext(n))) throw new Erro(415, "tipo");
        File d = l.get(k).getDirectory(), p = pasta(d, s, !l.get(k).isPrimary()); String j = sub(v.get("sub")); File f = new File(j.isEmpty() ? p : new File(p, j), n);
        if (tam <= 0) throw new Erro(400, "pedido");
        if (f.isDirectory() || !j.isEmpty() && f.getParentFile().isFile() || f.exists() && !"1".equals(v.get("troca"))) throw new Erro(409, "existe");
        if (d.getUsableSpace() - FOLGA < tam) throw new Erro(507, "espaco");
        return f;
    }
    /** Grava ao lado e so no fim troca o nome: um envio cortado nunca vira jogo. */
    private void recebe(InputStream e, Map<String, String> v, long t) throws Exception { synchronized (turma) { grava(e, v, t); } }   // um por vez
    private void grava(InputStream e, Map<String, String> v, long t) throws Exception {
        File f = confere(v, t), d = f.getParentFile(); boolean nova = !d.isDirectory(); if (!d.isDirectory() && !d.mkdirs()) throw new Erro(500, "gravar");
        File x = new File(d, ANTES + Long.toHexString(sorte.nextLong()) + DEPOIS); boolean ok = false; nome = f.getName(); feito = 0; total = t; aviso(true);
        try {
            try (FileOutputStream o = new FileOutputStream(x)) {
                byte[] b = new byte[1 << 18]; while (feito < t) { int r = e.read(b, 0, (int) Math.min(b.length, t - feito)); if (r < 0) throw new EOFException("cortado"); try { o.write(b, 0, r); } catch (IOException z) { throw new Erro(d.getUsableSpace() < 1 << 20 ? 507 : 500, d.getUsableSpace() < 1 << 20 ? "espaco" : "gravar"); } feito += r; aviso(false); }
                try { o.getFD().sync(); } catch (IOException z) { throw new Erro(500, "gravar"); }
            } catch (IOException z) { if (feito < t && d.getUsableSpace() < 1 << 20) throw new Erro(507, "espaco"); throw z; }
            if (f.exists() && !"1".equals(v.get("troca"))) throw new Erro(409, "existe");
            if (!x.renameTo(f)) throw new Erro(500, "gravar");
            ok = true; quantos++; ultimo = f.getName();
        } finally { if (!ok) { x.delete(); if (nova) d.delete(); } nome = null; aviso(true); if (ok) chegou.run(); }
    }
    private void aviso(boolean ja) { long t = System.nanoTime() / 1000000; if (ja || t - avisou > 200) { avisou = t; mudou.run(); } }
    /** Sobras nossas de um envio cortado por falta de energia. */
    private void limpa() {
        for (StorageVolume v : memorias()) for (Sistemas.Sistema s : Sistemas.TODOS) {
            limpa(pasta(v.getDirectory(), s, !v.isPrimary()), 0);
        }
    }
    private static void limpa(File d, int fundo) {
        File[] f = d.listFiles(); if (f == null) return;
        for (File x : f) if (x.isDirectory()) { if (fundo < 2) limpa(x, fundo + 1); } else if (x.getName().startsWith(ANTES) && x.getName().endsWith(DEPOIS)) x.delete();
    }
}
