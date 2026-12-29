package gbdroid.inicio;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.icu.text.MeasureFormat;
import android.icu.text.RelativeDateTimeFormatter;
import android.icu.util.Measure;
import android.icu.util.MeasureUnit;
import android.os.Environment;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.text.format.DateUtils;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Biblioteca: le Roms/<sistema> na memoria e no cartao, os apps instalados, os recentes e os favoritos. */
final class Dados {
    static final class Item {
        String chave, nome, capa, caminho, pacote, atividade, procura; Sistemas.Sistema sis; boolean removivel, jogo;   // jogo: feito para Android (sis nulo)
    }
    static final class Secao { final String chave, nome; final List<Item> itens = new ArrayList<>(); Secao(String k, String n) { chave = "aba:" + k; nome = n; } }

    /** Ja tirados da tela inicial a pedido do usuario. */
    private static final Set<String> OCULTOS = new HashSet<>(Arrays.asList("com.topjohnwu.magisk", "helium314.keyboard.gbdroid"));
    private static final String[] CAPAS = {"media/covers", "media/images", "media/box2dfront", "covers", "images", "imgs", "boxart"};
    private static final int RECENTES = 15;

    static SharedPreferences pref(Context c) { return c.getSharedPreferences("inicio", 0); }
    static String ext(String n) { int i = n.lastIndexOf('.'); return i < 0 || i < n.lastIndexOf('/') ? "" : n.substring(i + 1).toLowerCase(Locale.ROOT); }
    static String base(String n) { int i = n.lastIndexOf('.'); return i <= 0 ? n : n.substring(0, i); }
    static String limpa(String n) {
        String s = base(n).replaceAll("\\s*[(\\[][^)\\]]*[)\\]]", "").replace('_', ' ').trim();
        return s.isEmpty() ? base(n) : s;
    }

    /** Pastas onde pode haver sistemas: Roms de cada memoria e, no cartao, tambem a raiz (padrao Anbernic). */
    private static List<File> raizes(Context c) {
        List<File> l = new ArrayList<>();
        for (StorageVolume v : c.getSystemService(StorageManager.class).getStorageVolumes()) {
            File d = v.getDirectory(); if (d == null) continue;
            File[] f = d.listFiles(); if (f == null) continue;
            for (File x : f) if (x.isDirectory() && x.getName().equalsIgnoreCase("roms")) l.add(x);
            if (!v.isPrimary()) l.add(d);
        }
        return l;
    }
    /** Cria Roms/<sistema> uma vez, para o usuario saber onde copiar pelo PC. */
    static void criaPastas(Context c) {
        if (pref(c).getBoolean("pastas", false) || !Environment.isExternalStorageManager()) return;
        File r = new File(Environment.getExternalStorageDirectory(), "Roms");
        if (!r.exists()) for (Sistemas.Sistema s : Sistemas.TODOS) new File(r, s.id).mkdirs();
        if (r.isDirectory()) pref(c).edit().putBoolean("pastas", true).apply();
    }
    /** Muda quando um jogo entra ou sai: evita reler tudo ao voltar de cada jogo. */
    static long assinatura(Context c) {
        long a = 7;
        for (File r : raizes(c)) {
            a = a * 31 + r.getPath().hashCode();
            File[] f = r.listFiles(); if (f == null) continue;
            for (File d : f) if (Sistemas.porPasta(d.getName()) != null) a += (d.getPath().hashCode() + 1L) * (d.lastModified() | 1);
        }
        return a;
    }

    static List<Item> jogos(Context c) {
        Map<String, Item> m = new HashMap<>();
        Set<String> vistos = new HashSet<>();
        for (File r : raizes(c)) {
            File[] f = r.listFiles(); if (f == null) continue;
            for (File d : f) {
                Sistemas.Sistema s = Sistemas.porPasta(d.getName());
                if (s == null || !d.isDirectory() || !vistos.add(d.getPath().toLowerCase(Locale.ROOT))) continue;
                Map<String, String> capas = new HashMap<>();
                capas(Capas.escolhidas(c, s), capas);
                for (String k : CAPAS) capas(new File(d, k), capas);
                capas(new File(r.getParentFile() == null ? r : r.getName().equalsIgnoreCase("roms") ? r.getParentFile() : r, "ES-DE/downloaded_media/" + d.getName() + "/covers"), capas);
                capas(Capas.pasta(c, s), capas);   // baixadas: valem so quando o usuario nao pos a dele
                varre(d, s, 0, capas, m);
            }
        }
        titulos(c, m.values());
        List<Item> l = new ArrayList<>(m.values());
        Collections.sort(l, (x, y) -> { int n = x.nome.compareToIgnoreCase(y.nome); return n != 0 ? n : x.chave.compareTo(y.chave); });
        return l;
    }
    /** Arcade: "aerofgt.zip" aparece como "Aero Fighters". Arquivo fora da lista fica com o proprio nome. */
    private static void titulos(Context c, Iterable<Item> l) {
        Map<String, List<Item>> q = new HashMap<>();
        for (Item i : l) if (Capas.deCurtos(i.sis)) q.computeIfAbsent(base(new File(i.caminho).getName()).trim().toLowerCase(Locale.ROOT), x -> new ArrayList<>()).add(i);
        if (q.isEmpty()) return;
        try { for (Map.Entry<String, String[]> e : Capas.curtos(c, q.keySet()).entrySet()) for (Item i : q.get(e.getKey())) i.nome = Nomes.curto(e.getValue()[0]); }
        catch (Exception x) { Log.w("GBDInicio", x); }
    }
    private static void capas(File d, Map<String, String> m) {
        String[] f = d.list(); if (f == null) return;
        for (String n : f) { String e = ext(n); if (e.equals("png") || e.equals("jpg") || e.equals("jpeg") || e.equals("webp")) m.putIfAbsent(base(n).toLowerCase(Locale.ROOT), d + "/" + n); }
    }
    private static void varre(File d, Sistemas.Sistema s, int fundo, Map<String, String> capas, Map<String, Item> m) {
        File[] f = d.listFiles(); if (f == null) return;
        Set<String> parte = new HashSet<>();   // arquivos que pertencem a uma folha (m3u, cue, gdi): nao sao jogos separados
        for (File x : f) {
            String e = ext(x.getName());
            if ((e.equals("m3u") || e.equals("cue") || e.equals("gdi")) && x.length() < 65536) try {
                for (String l : new String(Files.readAllBytes(x.toPath()), "UTF-8").split("\\r?\\n")) {
                    l = l.trim(); if (l.isEmpty() || l.startsWith("#")) continue;
                    if (e.equals("cue")) { if (!l.toUpperCase(Locale.ROOT).startsWith("FILE")) continue; int a = l.indexOf('"'), b = l.lastIndexOf('"'); if (b <= a) continue; l = l.substring(a + 1, b); }
                    else if (e.equals("gdi")) { int a = l.indexOf('"'), b = l.lastIndexOf('"'); if (b > a) l = l.substring(a + 1, b); else { String[] t = l.split("\\s+"); if (t.length < 5) continue; l = t[4]; } }
                    parte.add(l.substring(l.replace('\\', '/').lastIndexOf('/') + 1).toLowerCase(Locale.ROOT));
                }
            } catch (Exception z) { /* folha ilegivel: aparece como esta */ }
        }
        Set<String> folhas = new HashSet<>();
        for (File x : f) { String e = ext(x.getName()); if (e.equals("ccd") || e.equals("mds") || e.equals("cue")) folhas.add(base(x.getName()).toLowerCase(Locale.ROOT)); }
        for (File x : f) {
            String n = x.getName(), b = n.toLowerCase(Locale.ROOT), e = ext(n);
            if (n.startsWith(".")) continue;
            if (x.isDirectory()) { if (fundo < 2 && !Arrays.asList("media", "covers", "images", "imgs", "boxart", "bios", "saves", "states").contains(b)) varre(x, s, fundo + 1, capas, m); continue; }
            if (!s.ext.contains(e) || parte.contains(b)) continue;
            if ((e.equals("img") || e.equals("bin")) && folhas.contains(base(b))) continue;
            Item i = new Item(); i.caminho = i.chave = x.getPath(); i.sis = s; i.nome = limpa(n); i.capa = capas.get(base(b));
            m.put(i.chave.toLowerCase(Locale.ROOT), i);
        }
    }

    static List<Item> apps(Context c) {
        PackageManager pm = c.getPackageManager(); List<Item> l = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            if (OCULTOS.contains(r.activityInfo.packageName) || r.activityInfo.packageName.equals(c.getPackageName())) continue;
            Item i = app(r.activityInfo.packageName, r.activityInfo.name, r.loadLabel(pm).toString());
            i.removivel = (r.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0;
            i.jogo = pref(c).contains("jogo." + i.chave) ? pref(c).getBoolean("jogo." + i.chave, false) : ehJogo(c, r.activityInfo.applicationInfo);   // a escolha do usuario vale mais
            l.add(i);
        }
        Collections.sort(l, (x, y) -> x.nome.compareToIgnoreCase(y.nome));
        return l;
    }
    @SuppressWarnings("deprecation")
    private static boolean ehJogo(Context c, ApplicationInfo a) { return (a.category == ApplicationInfo.CATEGORY_GAME || (a.flags & ApplicationInfo.FLAG_IS_GAME) != 0) && !Sistemas.emulador(c, a.packageName); }
    static void move(Context c, Item i) { i.jogo = !i.jogo; pref(c).edit().putBoolean("jogo." + i.chave, i.jogo).apply(); }
    /** Nome da secao a que o item pertence. */
    static String onde(Context c, Item i) { return i.sis != null ? i.sis.nome : c.getString(i.jogo ? R.string.jogos_android : R.string.apps); }
    /** A tela inicial do proprio Android: fica no menu Start, nao entre os apps. */
    /** O servico do GBDroid fecha e retoma jogos e confere nucleos e BIOS. Em outros aparelhos ele nao existe. */
    static boolean gbdroid(Context c) {
        try { return (c.getPackageManager().getApplicationInfo("gbdroid.menu", 0).flags & ApplicationInfo.FLAG_SYSTEM) != 0; } catch (PackageManager.NameNotFoundException x) { return false; }
    }
    static Item telaAndroid(Context c) {
        for (ResolveInfo r : c.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0))
            if (r.activityInfo.packageName.equals("com.android.launcher3")) return app("com.android.launcher3", r.activityInfo.name, c.getString(R.string.tela_android));
        return null;
    }
    /** Os que o usuario ocultou (oculto) ou os demais. O arquivo e o app nao sao tocados. */
    static List<Item> filtra(Context c, List<Item> l, boolean oculto) {
        Set<String> k = new HashSet<>(lista(c, "ocultos")); if (k.isEmpty()) return oculto ? new ArrayList<>() : l;
        List<Item> r = new ArrayList<>(); for (Item i : l) if (k.contains(i.chave) == oculto) r.add(i); return r;
    }
    static void oculta(Context c, String k) { List<String> l = lista(c, "ocultos"); if (!l.contains(k)) l.add(k); poe(c, "ocultos", l); }
    private static Item app(String p, String a, String n) { Item i = new Item(); i.pacote = p; i.atividade = a; i.nome = n; i.chave = "app:" + p + "/" + a; return i; }

    /** As abas a mostrar. Com todas ocultas (ou so as vazias a vista), mostra todas: a tela nunca fica sem nada. */
    static List<Secao> monta(Context c, List<Item> jogos, List<Item> apps) {
        List<Secao> t = abas(c, jogos, apps), l = new ArrayList<>(); List<String> o = lista(c, "ocultos");
        for (Secao s : t) if (!o.contains(s.chave)) l.add(s);
        return l.isEmpty() ? t : l;
    }
    /** Verdadeiro quando so ha abas ocultas para mostrar. */
    static boolean soOcultas(Context c, List<Item> apps) { return soOcultas(c, new ArrayList<>(), apps); }
    static boolean soOcultas(Context c, List<Item> jogos, List<Item> apps) {
        List<String> o = lista(c, "ocultos"); if (o.isEmpty()) return false;
        for (Secao s : abas(c, jogos, apps)) if (!o.contains(s.chave)) return false;
        return true;
    }
    static List<Secao> abas(Context c, List<Item> jogos, List<Item> apps) {
        jogos = filtra(c, jogos, false); apps = filtra(c, apps, false);
        Map<String, Item> por = new HashMap<>();
        for (Item i : jogos) por.put(i.chave, i);
        for (Item i : apps) por.put(i.chave, i);
        List<Secao> l = new ArrayList<>();
        for (String k : new String[]{"recentes", "favoritos"}) {
            Secao s = new Secao(k, c.getString(k.equals("recentes") ? R.string.recentes : R.string.favoritos));
            for (String x : lista(c, k)) if (por.containsKey(x)) s.itens.add(por.get(x));
            if (!s.itens.isEmpty()) l.add(s);
        }
        Map<Sistemas.Sistema, Secao> m = new LinkedHashMap<>();
        for (Sistemas.Sistema s : Sistemas.TODOS) m.put(s, new Secao(s.id, s.nome));
        for (Item i : jogos) m.get(i.sis).itens.add(i);
        for (Secao s : m.values()) if (!s.itens.isEmpty()) l.add(s);
        Secao a = new Secao("apps", c.getString(R.string.apps)); Secao g = new Secao("android", c.getString(R.string.jogos_android));
        for (Item i : apps) (i.jogo ? g : a).itens.add(i);
        if (!g.itens.isEmpty()) l.add(g);
        if (!a.itens.isEmpty() || l.isEmpty()) l.add(a);
        return l;
    }

    static List<String> lista(Context c, String k) { String s = pref(c).getString(k, ""); return s.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(s.split("\n"))); }
    private static void poe(Context c, String k, List<String> l) { pref(c).edit().putString(k, String.join("\n", l)).apply(); }
    /** Ate a 0.55 havia um modo infantil: quem o tinha ligado volta ao normal, e o menu.sh solta a barra de avisos e os recentes. */
    static void semInfantil(Context c) {
        SharedPreferences p = pref(c); for (String k : p.getAll().keySet()) if (k.startsWith("papel.")) { String v = p.getString(k, ""); if (v.startsWith("/")) new File(v).delete(); p.edit().remove(k).apply(); }   // papel de parede por aba: agora ha um so
        File m = new File(c.getFilesDir(), "infantil"); if (!p.contains("infantil") && !p.contains("infantil.jogos") && !p.contains("infantil.pin") && !m.exists()) return;
        boolean preso = m.delete(); p.edit().remove("infantil").remove("infantil.jogos").remove("infantil.pin").commit(); if (preso) pede(c, "infantil");
    }
    static void usou(Context c, Item i) {
        LinkedHashSet<String> s = new LinkedHashSet<>(); s.add(i.chave); s.addAll(lista(c, "recentes"));
        List<String> l = new ArrayList<>(s); poe(c, "recentes", l.size() > RECENTES ? l.subList(0, RECENTES) : l);
    }
    static void tira(Context c, String k, String chave) { List<String> l = lista(c, k); l.remove(chave); poe(c, k, l); }
    static boolean favorito(Context c, Item i) { return lista(c, "favoritos").contains(i.chave); }
    static void favorita(Context c, Item i) { List<String> l = lista(c, "favoritos"); if (!l.remove(i.chave)) l.add(i.chave); poe(c, "favoritos", l); }

    /** Jogo em andamento: vale so para este boot, ate o pacote ser fechado. */
    private static int boot(Context c) { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, 0); }
    /** files/aberto: o pacote do jogo aberto por aqui, para o menu.sh mostrar o monitor de desempenho so dentro do jogo, mesmo num emulador que ninguem conhece. */
    static void aberto(Context c, String pacote) {
        File f = new File(c.getFilesDir(), "aberto"); if (pacote == null) { f.delete(); return; }
        try (FileOutputStream o = new FileOutputStream(f)) { o.write((pacote + "\n").getBytes("UTF-8")); } catch (Exception x) { Log.w("GBDInicio", x); }
    }
    static void ativo(Context c, String chave, String pacote) { aberto(c, chave == null ? null : pacote); pref(c).edit().putString("ativo", chave == null ? "" : boot(c) + "\n" + pacote + "\n" + chave).apply(); }
    static String[] ativo(Context c) {
        String[] a = pref(c).getString("ativo", "").split("\n", 3);
        return a.length == 3 && a[0].equals(String.valueOf(boot(c))) ? new String[]{a[1], a[2]} : null;
    }
    /** Tempo jogado: do momento em que o jogo abre ate a tela inicial voltar. uptimeMillis para com o aparelho dormindo. */
    static void comeca(Context c, String chave) {
        pref(c).edit().putString("jogando", boot(c) + "\n" + SystemClock.uptimeMillis() + "\n" + chave).putLong("u." + chave, System.currentTimeMillis()).apply();
    }
    /** Desfaz o comeca() deste jogo. */
    static void para(Context c, String chave) { if (pref(c).getString("jogando", "").endsWith("\n" + chave)) pref(c).edit().remove("jogando").apply(); }
    static void termina(Context c) {
        String[] a = pref(c).getString("jogando", "").split("\n", 3); if (a.length != 3) return;
        long n = a[0].equals(String.valueOf(boot(c))) ? SystemClock.uptimeMillis() - Long.parseLong(a[1]) : 0;
        SharedPreferences.Editor e = pref(c).edit().remove("jogando");
        if (n >= 30000) e.putLong("t." + a[2], pref(c).getLong("t." + a[2], 0) + n);
        e.apply();
    }
    /** "2 h 15 min  •  ontem", ou vazio. */
    static String tempo(Context c, Item i) {
        long t = pref(c).getLong("t." + i.chave, 0) / 60000, q = pref(c).getLong("u." + i.chave, 0); String s = "";
        if (t > 0) {
            MeasureFormat f = MeasureFormat.getInstance(c.getResources().getConfiguration().getLocales().get(0), MeasureFormat.FormatWidth.SHORT);
            Measure m = new Measure(t % 60, MeasureUnit.MINUTE), x = new Measure(t / 60, MeasureUnit.HOUR);
            s = "  \u2022  " + (t < 60 ? f.formatMeasures(m) : t % 60 == 0 ? f.formatMeasures(x) : f.formatMeasures(x, m));
        }
        if (q > 0) s += "  \u2022  " + (System.currentTimeMillis() - q < 60000 ? RelativeDateTimeFormatter.getInstance().format(RelativeDateTimeFormatter.Direction.PLAIN, RelativeDateTimeFormatter.AbsoluteUnit.NOW) : DateUtils.getRelativeTimeSpanString(q, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE));
        return s;
    }

    static String simples(String t) { return Normalizer.normalize(t.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replaceAll("[^\\p{L}\\p{N}]+", " ").trim(); }
    /** Todas as palavras digitadas: primeiro quem comeca por elas, depois comeco de palavra e, com 3 letras ou mais, no meio. */
    static List<Item> procura(List<Item> l, String t) {
        String q = simples(t); List<Item> a = new ArrayList<>(), b = new ArrayList<>(), d = new ArrayList<>(); if (q.isEmpty()) return a;
        String[] w = q.split(" ");
        fora: for (Item i : l) {
            if (i.procura == null) i.procura = " " + simples(i.nome);
            boolean meio = false;
            for (String x : w) if (!i.procura.contains(" " + x)) { if (x.length() < 3 || !i.procura.contains(x)) continue fora; meio = true; }
            (meio ? d : i.procura.startsWith(" " + q) ? a : b).add(i);
        }
        a.addAll(b); a.addAll(d); return a;
    }
    /** Pedido ao menu.sh (root). Grava ao lado e troca o nome, para nunca ser lido pela metade. */
    static void pede(Context c, String t) {
        File f = new File(c.getFilesDir(), "p" + SystemClock.elapsedRealtimeNanos()), x = new File(c.getFilesDir(), "tmp");
        try (FileOutputStream o = new FileOutputStream(x)) { o.write((t + "\n").getBytes("UTF-8")); } catch (Exception e) { Log.w("GBDInicio", e); return; }
        if (!x.renameTo(f)) Log.w("GBDInicio", "pedido nao gravado");
    }
    private Dados() {}
}
