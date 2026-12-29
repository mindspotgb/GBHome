package gbdroid.inicio;

import java.io.BufferedReader;
import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Casa o nome do arquivo com o nome da capa no libretro-thumbnails. Mesmas regras do GBFrame (Covers.kt), mais numero e regiao iguais. */
final class Nomes {
    static final class Lista {
        final List<String> fontes = new ArrayList<>(), versoes = new ArrayList<>(), nomes = new ArrayList<>(), limpos = new ArrayList<>(); final List<Integer> fonte = new ArrayList<>();
        private final Map<String, Integer> iguais = new HashMap<>();
    }
    private static final Pattern MARCAS = Pattern.compile("\\([^)]*\\)?|\\[[^\\]]*\\]?"), DISCO = Pattern.compile("\\b(cd|disc|disk|dvd) ?\\d+\\b"),
            POSSE = Pattern.compile("['\u2019]s\\b|s['\u2019](?= |$)"), RESTO = Pattern.compile("[^a-z0-9]+"), VAZIAS = Pattern.compile("\\b(the|a|an|and)\\b"), ESPACO = Pattern.compile(" +"),
            TRADUCAO = Pattern.compile("(?i)\\b(pt[- ]?br|br|dub|undub|translation|translated|patch|v\\d+(\\.\\d+)*)\\b"), ACENTO = Pattern.compile("\\p{M}+"),
            PARENTESE = Pattern.compile("\\(([^)]*)\\)"), INFERIOR = Pattern.compile("(?i)\\((beta|proto|demo|sample|hack|pirate|unl|aftermarket|taikenban|video)\\b|\\([^)]*\\b(virtual console|switch online|collection|sega channel|limited run games)\\b"),
            REVISAO = Pattern.compile("(?i)\\((rev|alt)\\b");   // outra revisao tem a mesma caixa: so desempata
    private static final List<String> ROMANOS = Arrays.asList("ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x", "xi", "xii", "xiii", "xiv", "xv");
    private static final String[][] REGIOES = {{"USA", "U", "US"}, {"World", "W"}, {"Europe", "E", "EU"}, {"Japan", "J", "JP"}, {"Brazil", "B"}, {"Korea", "K"}, {"Germany", "G"}, {"France", "F"}, {"Spain", "S"}, {"Italy", "I"}, {"Asia"}, {"Australia", "A"}};

    static Lista le(BufferedReader r) throws IOException {
        Lista l = new Lista();
        for (String x; (x = r.readLine()) != null; ) {
            if (x.startsWith("#")) { int t = x.indexOf('\t'); l.fontes.add(x.substring(1, t < 0 ? x.length() : t)); l.versoes.add(t < 0 ? "HEAD" : x.substring(t + 1)); continue; }
            if (x.isEmpty()) continue;
            l.iguais.putIfAbsent(x.toLowerCase(Locale.ROOT), l.nomes.size());
            l.nomes.add(x); l.limpos.add(norm(x)); l.fonte.add(l.fontes.size() - 1);
        }
        return l;
    }

    static String norm(String t) {
        t = MARCAS.matcher(t).replaceAll(" ").toLowerCase(Locale.ROOT);
        for (int i = 0; i < t.length(); i++) if (t.charAt(i) > 127) { t = ACENTO.matcher(Normalizer.normalize(t, Normalizer.Form.NFD)).replaceAll(""); break; }
        if (t.indexOf('\'') >= 0 || t.indexOf('\u2019') >= 0) t = POSSE.matcher(t).replaceAll("s");
        t = RESTO.matcher(DISCO.matcher(t.replace('_', ' ').replace('@', 'a')).replaceAll(" ")).replaceAll(" ");
        return ESPACO.matcher(VAZIAS.matcher(t).replaceAll(" ")).replaceAll(" ").trim();
    }
    private static String numero(String p) { int i = ROMANOS.indexOf(p); return i >= 0 ? String.valueOf(i + 2) : p; }
    /** Numeros do titulo: "Final Fantasy VII" e "Final Fantasy 7" valem o mesmo; "Sonic 2" nunca vira "Sonic". */
    private static Set<String> numeros(List<String> w) { Set<String> s = new LinkedHashSet<>(); for (String p : w) { String n = numero(p); if (Character.isDigit(n.charAt(0))) s.add(n); } return s; }
    private static List<String> palavras(String t) { List<String> l = new ArrayList<>(); for (String p : t.split(" ")) if (!p.isEmpty()) { p = numero(p); if (!l.contains(p)) l.add(p); } return l; }

    private static int regiao(String nome) {
        Matcher m = PARENTESE.matcher(nome);
        while (m.find()) for (String x : m.group(1).split(",")) for (int i = 0; i < REGIOES.length; i++) for (String r : REGIOES[i]) if (r.equalsIgnoreCase(x.trim())) return i;
        return -1;
    }
    /** Menor e melhor: a regiao do arquivo, depois EUA, mundo, Europa, Japao; versao final antes de beta. */
    private static int ordem(Lista l, int i, int quer) {
        String n = l.nomes.get(i); int r = regiao(n), o = r < 0 ? 5 : Math.min(r, 4);
        if (quer >= 0 && n.matches(".*\\([^)]*\\b" + REGIOES[quer][0] + "\\b[^)]*\\).*")) o = -1;
        String m = n.toLowerCase(Locale.ROOT);
        return l.fonte.get(i) * 2000 + (REVISAO.matcher(n).find() ? 1 : 0) + 2 * ((INFERIOR.matcher(n).find() || n.indexOf('[') >= 0 ? 100 : 0) + (m.contains("(disc") && !m.contains("(disc 1") ? 50 : 0) + o);
    }

    /** Titulo para a tela: sem versao e sem o segundo nome ("Sengoku / Sengoku Denshou (NGH-017)" -> "Sengoku"). */
    static String curto(String t) {
        String s = t; for (String a = null; !s.equals(a); ) { a = s; s = s.replaceAll("\\s*(\\([^()]*\\)|\\[[^\\[\\]]*\\])", ""); }
        int i = s.indexOf(" / "); if (i > 0) s = s.substring(0, i);
        s = s.trim(); return s.isEmpty() ? t : s;
    }

    /** O mesmo jogo, pelo nome? Para conferir a resposta de um site antes de usar a imagem. */
    static boolean mesmo(String titulo, Iterable<String> outros) {
        Lista l = new Lista(); l.fontes.add(""); l.versoes.add("");
        for (String o : outros) { l.nomes.add(o); l.limpos.add(norm(o)); l.fonte.add(0); }
        return !parecidas(l, titulo, 1, false).isEmpty();
    }
    /** Posicao da capa em l, ou -1. */
    static int acha(Lista l, String titulo) {
        String t = titulo.replaceAll("[&*/:`<>?\\\\|\"]", "_");
        for (String x : new String[]{t, t.replaceAll("(?i)\\s*\\((disc|disk|cd)\\s*\\d+[^)]*\\)?", "").trim()}) { Integer i = l.iguais.get(x.toLowerCase(Locale.ROOT)); if (i != null && l.fonte.get(i) == 0) return i; }   // nas outras fontes o proprio sistema tem a vez: Crazy Taxi do Dreamcast, nao o do Naomi
        List<Integer> r = parecidas(l, titulo, 1, false); return r.isEmpty() ? -1 : r.get(0);
    }
    /** As mais parecidas, da melhor para a pior. folga: para o usuario escolher, aceita tambem as duvidosas. */
    static List<Integer> parecidas(Lista l, String titulo, int max, boolean folga) {
        int quer = regiao(titulo);
        String todo = norm(titulo), curto = norm(TRADUCAO.matcher(titulo.replaceAll("\\s*[\\[(].*$", " ")).replaceAll(" "));
        if (curto.isEmpty()) curto = todo;
        if (curto.isEmpty()) return new ArrayList<>();
        List<String> w = palavras(curto); Set<String> nw = numeros(w); String junto = String.join(" ", w), colado = junto.replace(" ", "");
        List<double[]> r = new ArrayList<>();
        for (int i = 0; i < l.nomes.size(); i++) {
            String c = l.limpos.get(i); double v;
            if (c.equals(curto) || c.equals(todo)) v = 3;
            else {
                int comuns = 0; String b = " " + c + " ";
                for (String p : w) if (b.contains(" " + p + " ")) comuns++;
                if (comuns == 0 && (c.isEmpty() || c.charAt(0) != colado.charAt(0))) continue;
                List<String> k = palavras(c); if (k.isEmpty()) continue;
                if (!folga && !numeros(k).equals(nw)) continue;
                String j = String.join(" ", k);
                if (j.equals(junto)) v = 2; else if (j.replace(" ", "").equals(colado)) v = 1.5;
                else {
                    String orig = l.nomes.get(i); int h = orig.indexOf(" - ");
                    String base = h > 0 ? norm(orig.substring(0, h)) : "";
                    if (!base.isEmpty() && (base.equals(junto) || base.replace(" ", "").equals(colado)) && quer != 3 && regiao(orig) < 3) v = 1.5;
                    else {
                    comuns = 0; for (String p : w) if (k.contains(p)) comuns++;
                    if (comuns == 0) continue;
                    double jac = comuns / (double) (w.size() + k.size() - comuns), dentro = (w.size() == 1 ? k.get(0).equals(w.get(0)) : k.contains(w.get(0))) && Math.min(2, w.size()) <= k.size() ? comuns / (double) Math.min(w.size(), k.size()) : 0;
                    v = dentro >= .75 ? Math.max(jac, dentro * .92) : jac;
                    // sobra palavra dos dois lados ("King of Fighters NeoWave" x "... Evolution"): melhor sem capa que com a errada
                    boolean parte = comuns == Math.min(w.size(), k.size());
                    if (folga ? jac < .3 && dentro < .6 : v < (!parte ? .75 : w.size() <= 2 ? .72 : .58) || !parte && jac < .75) continue;
                    v += jac / 1000;   // empate: o titulo mais parecido, nao o primeiro da lista
                    }
                }
            }
            r.add(new double[]{v, ordem(l, i, quer), i});
        }
        r.sort((x, y) -> x[0] != y[0] ? Double.compare(y[0], x[0]) : Double.compare(x[1], y[1]));
        List<Integer> o = new ArrayList<>(); for (double[] x : r) { if (o.size() == max) break; o.add((int) x[2]); }
        return o;
    }
    private Nomes() {}
}
