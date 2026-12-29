package gbdroid.inicio;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.LruCache;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Visual Cartuchos: cada jogo vira um objeto (cartucho, caixa com disco, placa, cartao) com a capa no rotulo.
 *  Tudo e montado uma vez, fora do desenho, ja com a sombra; as formas vem de pecas.py. */
final class Pecas {
    static final int MARGEM = 26;   // folga da sombra em volta da peca
    private static final class Forma { String nome; Rect rotulo; float raio, x, y; }
    private static Map<String, Forma> formas;
    private static final LruCache<String, Bitmap> imagens = new LruCache<>(14);

    private static synchronized Forma forma(Context c, String nome) throws Exception {
        if (formas == null) {
            Map<String, Forma> m = new HashMap<>();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("pecas.txt")))) {
                for (String l; (l = r.readLine()) != null; ) {
                    String[] t = l.split("\\|"); if (t.length < 8) continue; Forma f = new Forma(); f.nome = t[0];
                    f.rotulo = new Rect(Integer.parseInt(t[1]), Integer.parseInt(t[2]), Integer.parseInt(t[3]), Integer.parseInt(t[4])); f.raio = Float.parseFloat(t[5]); f.x = Float.parseFloat(t[6]); f.y = Float.parseFloat(t[7]); m.put(f.nome, f);
                }
            }
            formas = m;
        }
        return formas.get(nome);
    }
    private static Bitmap imagem(Context c, String nome) {
        Bitmap b = imagens.get(nome); if (b != null) return b;
        int id;
        switch (nome) {
            case "portatil": id = R.drawable.pc_portatil; break; case "cristal": id = R.drawable.pc_cristal; break; case "avanco": id = R.drawable.pc_avanco; break; case "nes": id = R.drawable.pc_nes; break; case "snes": id = R.drawable.pc_snes; break; case "snes_us": id = R.drawable.pc_snes_us; break; case "cartao3": id = R.drawable.pc_cartao3; break; case "folha_d": id = R.drawable.pc_folha_d; break; case "lince": id = R.drawable.pc_lince; break; case "lince_d": id = R.drawable.pc_lince_d; break; case "cisne": id = R.drawable.pc_cisne; break; case "cisne_d": id = R.drawable.pc_cisne_d; break; case "bolso": id = R.drawable.pc_bolso; break; case "trinta": id = R.drawable.pc_trinta; break;
            case "n64": id = R.drawable.pc_n64; break; case "cartao": id = R.drawable.pc_cartao; break; case "largo": id = R.drawable.pc_largo; break; case "mega": id = R.drawable.pc_mega; break; case "mega_jp": id = R.drawable.pc_mega_jp; break; case "cristal_d": id = R.drawable.pc_cristal_d; break;
            case "mestre": id = R.drawable.pc_mestre; break; case "folha": id = R.drawable.pc_folha; break; case "velho": id = R.drawable.pc_velho; break;
            case "quadrada": id = R.drawable.pc_quadrada; break; case "alta": id = R.drawable.pc_alta; break; case "familia": id = R.drawable.pc_familia; break; case "estojo": id = R.drawable.pc_estojo; break; case "umd": id = R.drawable.pc_umd; break; case "placa": id = R.drawable.pc_placa; break; case "placa_d": id = R.drawable.pc_placa_d; break; case "disco": id = R.drawable.pc_disco; break;
            default: id = R.drawable.pc_memoria;
        }
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inScaled = false; b = BitmapFactory.decodeResource(c.getResources(), id, o); imagens.put(nome, b); return b;
    }
    static boolean disco(Dados.Item i) {
        if (i.sis == null) return false;
        switch (i.sis.id) { case "gc": case "wii": case "ps2": case "psp": case "psx": case "segacd": case "saturn": case "dreamcast": return true; }
        return false;
    }
    /** Sistemas com cartucho fisico que aceitam foto real (Cart - Front). */
    static boolean temCartuchoReal(Dados.Item i) { return i.sis != null && i.pacote == null && !disco(i) && !placa(i); }
    /** Renderiza a foto real do cartucho (Cart - Front) com escala e sombra do visual Cartuchos. */
    static Bitmap cartuchoReal(Bitmap foto, int larg, int alt) {
        float k = Math.min(larg / (float) foto.getWidth(), alt / (float) foto.getHeight());
        int w = Math.max(1, Math.round(foto.getWidth() * k)), h = Math.max(1, Math.round(foto.getHeight() * k));
        Bitmap nua = Bitmap.createScaledBitmap(foto, w, h, true);
        if (nua == foto) nua = foto.copy(Bitmap.Config.ARGB_8888, false);
        return sombra(nua);
    }
    static boolean dvd(Dados.Item i) { return " gc wii ps2 ".contains(" " + i.sis.id + " "); }
    private static boolean europeu(Dados.Item i) { return regioes(i)[0].equals("eu"); }
    /** Em disco a caixa e a do sistema: estojo de DVD, de UMD ou a de CD, que acompanha a capa (long box americana ou quadrada). */
    private static String qual(Dados.Item i, Bitmap capa) {
        if (i.sis == null) return "memoria";
        if (disco(i)) {
            if (i.sis.id.equals("psp")) return "umd"; if (dvd(i)) return "estojo";
            return capa != null && capa.getWidth() < capa.getHeight() * .85f ? europeu(i) ? "estojo" : "alta" : "quadrada";   // Saturn e Mega-CD europeus: estojo de plastico, sem dobradica
        }
        switch (i.sis.id) {
            case "gb": case "gbc": return plastico(i)[1] == SO_COR ? "cristal" : "portatil"; case "gba": return "avanco"; case "nes": return famicom(i) ? "familia" : "nes"; case "snes": return americano(i) ? "snes_us" : "snes"; case "n64": return "n64"; case "nds": return "cartao"; case "n3ds": return "cartao3";
            case "mastersystem": return "mestre"; case "megadrive": return regiaoMd(i) == MD_JP ? "mega_jp" : "mega"; case "sega32x": return "trinta"; case "gamegear": return "largo"; case "pcengine": return "folha"; case "atarilynx": return "lince"; case "ngp": return "bolso"; case "wonderswan": return "cisne"; case "atari2600": return "velho";
        }
        return "placa";
    }
    /** Cor do plastico. Onde os originais variavam, o nome do arquivo escolhe, sempre igual para o mesmo jogo. */
    static int cor(Dados.Item i) {
        int[] v; if (i.sis == null) return i.jogo ? 0xFF3C7A56 : 0xFF46556C;
        switch (i.sis.id) {
            case "gb": case "gbc": return plastico(i)[0];
            case "gba": { String n = i.nome.toLowerCase(java.util.Locale.ROOT);   // so os Pokemon sairam em cor
                return n.contains("ruby") ? 0xFFB02434 : n.contains("sapphire") ? 0xFF2C50B0 : n.contains("emerald") ? 0xFF2A8A5A : n.contains("firered") || n.contains("fire red") ? 0xFFC4502C : n.contains("leafgreen") || n.contains("leaf green") ? 0xFF5CA048 : 0xFF383A40; }
            case "nes": if (famicom(i)) return coresFc.getOrDefault(i.chave, 0xFF26272B); return i.nome.toLowerCase(java.util.Locale.ROOT).contains("zelda") ? 0xFFB89440 : 0xFF908E92;
            case "snes": return americano(i) ? 0xFFA8A4B4 : 0xFFB6B4AF;
            case "n64": return i.nome.toLowerCase(java.util.Locale.ROOT).contains("donkey kong") ? 0xFFD2A826 : 0xFF9A9AA6;
            case "nds": return 0xFF303237; case "n3ds": return 0xFFD6D8DD; case "pcengine": return 0xFFECECEE; case "ngp": return 0xFF4E525C;
            case "megadrive": return 0xFF1A1B1F;
            case "atarilynx": case "wonderswan": case "atari2600": case "mastersystem": case "sega32x": case "gamegear": return 0xFF2A2C31;
            case "psx": case "segacd": case "saturn": case "dreamcast": v = new int[]{0xFF464A54}; break; case "ps2": case "gc": v = new int[]{0xFF26272C}; break; case "psp": v = new int[]{0xFF8E949E}; break; case "wii": v = new int[]{0xFFE4E6EA}; break;
            case "arcade": case "naomi": v = new int[]{0xFF185C46}; break;
            default: v = new int[]{0xFF40424A};
        }
        return v[(i.chave.hashCode() & 0x7FFFFFFF) % v.length];
    }

    // ---- Game Boy: o cabecalho do jogo diz qual cartucho ele teve
    static final int ANTIGO = 0, PRETO = 1, SO_COR = 2;   // cinza; preto (serve nos dois aparelhos); transparente (so no Color)
    private static final Map<String, int[]> plasticos = new ConcurrentHashMap<>();
    /** {cor, tipo}. Ate o arquivo ser lido (em monta, fora do desenho) vale o mais comum do sistema. */
    private static int[] plastico(Dados.Item i) {
        int[] v = plasticos.get(i.chave); return v != null ? v : i.sis.id.equals("gb") ? new int[]{0xFFA09DA4, ANTIGO} : new int[]{0xFF34363E, PRETO};
    }
    /** Regioes da etiqueta, da melhor para a pior, na ordem dos nomes do ScreenScraper. Le o arquivo: fora do desenho. */
    static String[] regioes(Dados.Item i) {
        leRegiao(i); String n = i.caminho.substring(i.caminho.lastIndexOf('/') + 1).toLowerCase(java.util.Locale.ROOT);
        boolean jp = n.matches(".*[(\\[,] ?(japan|jp|j|t)[)\\], ].*") && !n.contains("usa"), eu = n.matches(".*[(\\[,] ?(europe|eu|e|pal|germany|france|spain|italy|australia)[)\\], ].*") && !n.contains("usa");
        if (i.sis.id.equals("megadrive")) { int r = regiaoMd(i); jp = r == MD_JP; eu = r == MD_EU; } else if (i.sis.id.equals("snes")) { if (americano(i)) jp = eu = false; else if (!jp) eu = true; }
        return (jp ? "jp,asi,kr,us,wor,ss,eu,br,au" : eu ? "eu,uk,fr,de,sp,it,au,wor,ss,br,us,jp" : "us,ca,wor,ss,br,eu,uk,au,jp").split(",");
    }
    static boolean portatil(Dados.Item i) { return i.sis != null && (i.sis.id.equals("gb") || i.sis.id.equals("gbc")); }
    // ---- Super Nintendo: o americano e reto; o japones e o europeu, arredondados
    private static final Map<String, Boolean> retos = new ConcurrentHashMap<>();
    private static boolean americano(Dados.Item i) { Boolean b = retos.get(i.chave); return b == null || b; }
    // ---- NES: o cinza vertical; no Japao, o Famicom: menor, deitado e com o plastico de uma cor em cada jogo
    private static final Map<String, Boolean> deitados = new ConcurrentHashMap<>();
    private static final Map<String, Integer> coresFc = new ConcurrentHashMap<>();
    private static boolean famicom(Dados.Item i) { Boolean b = deitados.get(i.chave); return b != null && b; }
    /** A cor do plastico fica ao lado da etiqueta. */
    static java.io.File corDe(java.io.File etiqueta) { return new java.io.File(etiqueta.getPath().replaceAll("\\.webp$", ".cor")); }
    /** A etiqueta decide (a japonesa e deitada); sem ela, o nome do arquivo. Le o arquivo da cor: fora do desenho. */
    static void leFamicom(Dados.Item i, Bitmap plana, String de) {
        if (i.sis == null || !i.sis.id.equals("nes")) return;
        if (plana != null) deitados.put(i.chave, plana.getWidth() > plana.getHeight() * 1.2f); else if (!deitados.containsKey(i.chave)) deitados.put(i.chave, regioes(i)[0].equals("jp"));
        if (de != null && famicom(i)) try (BufferedReader r = new BufferedReader(new java.io.FileReader(corDe(new java.io.File(de))))) { coresFc.put(i.chave, (int) Long.parseLong(r.readLine().trim(), 16) | 0xFF000000); } catch (Exception x) { coresFc.remove(i.chave); }
    }
    // ---- Mega Drive / Genesis: 0 = Genesis (EUA, faixa vermelha), 1 = Mega Drive (EU/BR, grade preta), 2 = Mega Drive (JP, arte inteira)
    private static final int MD_US = 0, MD_EU = 1, MD_JP = 2;
    private static final Map<String, Integer> regioesMd = new ConcurrentHashMap<>();
    private static int regiaoMd(Dados.Item i) { Integer r = regioesMd.get(i.chave); return r == null ? MD_US : r; }
    /** Regiao: pelo cabecalho do jogo e, sem ele, pelo nome do arquivo. */
    private static void leRegiao(Dados.Item i) {
        if (i.sis == null || i.caminho == null) return;
        if (i.sis.id.equals("megadrive")) {
            if (regioesMd.containsKey(i.chave)) return;
            String n = i.caminho.substring(i.caminho.lastIndexOf('/') + 1).toLowerCase(java.util.Locale.ROOT);
            int reg = n.matches(".*[(\\[,] ?(japan|jp|j|t)[)\\], ].*") ? MD_JP
                    : n.matches(".*[(\\[,] ?(europe|eu|e|pal|br|brazil|germany|france|spain|italy|australia)[)\\], ].*") ? MD_EU
                    : MD_US;
            byte[] b = new byte[0x200]; int t = 0;
            try (InputStream f = new FileInputStream(i.caminho)) {
                InputStream d = f; String e = Dados.ext(i.caminho);
                if (e.equals("zip")) { ZipInputStream z = new ZipInputStream(f); d = null; for (ZipEntry q; (q = z.getNextEntry()) != null; ) if (i.sis.ext.contains(Dados.ext(q.getName())) && !q.isDirectory()) { d = z; break; } } else if (e.equals("7z")) d = null;
                if (d != null) for (int l; t < b.length && (l = d.read(b, t, b.length - t)) > 0; ) t += l;
            } catch (Exception x) { t = 0; }
            if (t == b.length && b[0x100] == 'S' && b[0x101] == 'E' && b[0x102] == 'G' && b[0x103] == 'A'
                    && !n.matches(".*[(\\[,] ?(br|brazil)[)\\], ].*")) {
                String r = new String(b, 0x1F0, 16, java.nio.charset.StandardCharsets.ISO_8859_1).trim().toUpperCase(java.util.Locale.ROOT);
                if (r.contains("U") || r.contains("4") || r.contains("5") || r.contains("6") || r.contains("7") || r.contains("C") || r.contains("D") || r.contains("E") && r.contains("U")) reg = MD_US;
                else if (r.contains("E") || r.contains("8") || r.contains("A") || r.contains("B")) reg = MD_EU;
                else if (r.contains("J") || r.contains("1")) reg = MD_JP;
            }
            regioesMd.put(i.chave, reg);
            return;
        }
        if (!i.sis.id.equals("snes") || retos.containsKey(i.chave)) return;
        String n = i.caminho.substring(i.caminho.lastIndexOf('/') + 1).toLowerCase(java.util.Locale.ROOT); boolean reto = !n.matches(".*[(\\[,] ?(japan|europe|j|e|jp|eu|pal|t|germany|france|spain|italy|australia)[)\\], ].*") || n.contains("usa");
        byte[] b = new byte[0x10200]; int t = 0;
        try (InputStream f = new FileInputStream(i.caminho)) {
            InputStream d = f; String e = Dados.ext(i.caminho);
            if (e.equals("zip")) { ZipInputStream z = new ZipInputStream(f); d = null; for (ZipEntry q; (q = z.getNextEntry()) != null; ) if (i.sis.ext.contains(Dados.ext(q.getName())) && !q.isDirectory()) { d = z; break; } } else if (e.equals("7z")) d = null;
            if (d != null) for (int l; t < b.length && (l = d.read(b, t, b.length - t)) > 0; ) t += l;
        } catch (Exception x) { t = 0; }
        for (int c : new int[]{0x7FC0, 0xFFC0, 0x81C0, 0x101C0}) if (c + 0x20 <= t && ((b[c + 0x1C] ^ b[c + 0x1E]) & 255) == 255 && ((b[c + 0x1D] ^ b[c + 0x1F]) & 255) == 255) { int r = b[c + 0x19]; reto = r == 1 || r == 15; break; }
        retos.put(i.chave, reto);
    }
    private static void leCartucho(Dados.Item i) {
        if (!portatil(i) || i.caminho == null || plasticos.containsKey(i.chave)) return;
        int[] v = plastico(i); byte[] b = new byte[0x150]; int n = 0;
        try (InputStream f = new FileInputStream(i.caminho)) {
            InputStream d = f; String e = Dados.ext(i.caminho);
            if (e.equals("zip")) { ZipInputStream z = new ZipInputStream(f); d = null; for (ZipEntry q; (q = z.getNextEntry()) != null; ) { String x = Dados.ext(q.getName()); if (x.equals("gb") || x.equals("gbc") || x.equals("sgb")) { d = z; break; } } }
            else if (!e.equals("gb") && !e.equals("gbc") && !e.equals("sgb")) d = null;
            if (d != null) for (int l; n < b.length && (l = d.read(b, n, b.length - n)) > 0; ) n += l;
        } catch (Exception x) { n = 0; }
        if (n == b.length && (b[0x104] & 255) == 0xCE && (b[0x105] & 255) == 0xED) {   // comeco do logotipo que todo cartucho traz
            int c = b[0x143] & 255; String t = new String(b, 0x134, 15, java.nio.charset.StandardCharsets.ISO_8859_1);
            v = c == 0xC0 ? new int[]{0xFF9AA0AE, SO_COR} : c == 0x80 ? new int[]{0xFF34363E, PRETO} : new int[]{0xFFA09DA4, ANTIGO};
            // os que sairam em cor propria
            if (t.startsWith("POKEMON RED")) v[0] = 0xFFB03038; else if (t.startsWith("POKEMON BLUE")) v[0] = 0xFF3458A8; else if (t.startsWith("POKEMON GREEN")) v[0] = 0xFF3C8A4C; else if (t.startsWith("POKEMON YELLOW")) v[0] = 0xFFD8B02C;
            else if (t.startsWith("POKEMON_GLD")) v[0] = 0xFFB8924A; else if (t.startsWith("POKEMON_SLV")) v[0] = 0xFFA8ACB6; else if (t.startsWith("PM_CRYSTAL")) v[0] = 0xFF6CA6CC;
        }
        plasticos.put(i.chave, v);
    }

    /** Cores do estudio, depois da automatica. */
    static final int[] CORES = {0xFFB8BAC0, 0xFF767880, 0xFF34363E, 0xFFA83238, 0xFFC9682C, 0xFFCDA02E, 0xFF4F8F3C, 0xFF1F6B50, 0xFF2F7F8A, 0xFF3C74B8, 0xFF3F47A0, 0xFF6248A8, 0xFFB0508C, 0xFF7A5238};
    /** Escolhas do usuario para um jogo: "cor|acabamento|rotulo". */
    static final class Estilo {
        int cor, acabamento;   // cor 0: automatica. acabamento 0: automatico, 1: transparente, 2: solido
        static Estilo le(String s) {
            Estilo e = new Estilo(); String[] t = s.split("\\|"); if (t.length < 2) return e;
            try { e.cor = t[0].isEmpty() ? 0 : (int) Long.parseLong(t[0], 16); e.acabamento = Integer.parseInt(t[1]); } catch (NumberFormatException x) { return new Estilo(); }
            return e;
        }
        boolean clara(Dados.Item i) { return acabamento == 1 || acabamento == 0 && portatil(i) && plastico(i)[1] == SO_COR; }
        @Override public String toString() { return cor == 0 && acabamento == 0 ? "" : (cor == 0 ? "" : Integer.toHexString(cor)) + "|" + acabamento; }
    }
    static boolean placa(Dados.Item i) { return i.sis != null && Capas.deCurtos(i.sis); }

    /** Monta a peca dentro de larg x alt (sem contar a margem). capa: imagem do jogo ou icone do app; nula: o nome vai escrito a caneta. */
    static Bitmap monta(Context c, Dados.Item i, Bitmap capa, Bitmap logo, Bitmap plana, Estilo es, int larg, int alt) throws Exception {
        leCartucho(i); leRegiao(i); if (plana != null && i.sis.id.equals("snes")) retos.put(i.chave, plana.getWidth() < plana.getHeight() * 2.55f);   // a etiqueta manda no formato: a americana e menos larga
        String q = qual(i, capa); Forma f = forma(c, q); Bitmap b = imagem(c, q); boolean d = disco(i);   // a caixa vai fechada: o disco e desenhado a parte, para poder sair
        int cor = es.cor != 0 ? es.cor : cor(i), pw = b.getWidth(), ph = b.getHeight(); float k = Math.min(larg / (float) pw, alt / (float) ph);
        int w = Math.round(pw * k), h = Math.round(ph * k);
        Bitmap nua = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Canvas o = new Canvas(nua); o.scale(k, k);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG); RectF r = new RectF();
        RectF todo = new RectF(0, 0, pw, ph); p.setColorFilter(tinta(cor));
        boolean clara = es.clara(i);
        if (q.equals("cristal") && es.cor == 0 && es.acabamento == 0) {
            p.setColorFilter(null); o.drawBitmap(imagem(c, "cristal_d"), null, todo, p);
        } else if (clara && !placa(i)) {   // plastico transparente: ve-se a plaquinha (ou o disco) por dentro
            o.saveLayer(0, 0, pw, ph, null); if (!d) { if (portatil(i)) p.setAlpha(185); o.drawBitmap(b, null, todo, p); p.setAlpha(255); p.setColorFilter(null); dentro(o, pw, ph, p, portatil(i)); p.setColorFilter(tinta(cor)); }
            p.setAlpha(d ? 120 : portatil(i) ? 128 : 172); if (!d) p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)); o.drawBitmap(b, null, todo, p); p.setXfermode(null); p.setAlpha(255); o.restore();
        } else o.drawBitmap(b, null, todo, p);
        p.setColorFilter(null); if (!d && !q.equals("placa") && !q.equals("cristal")) grao(o, todo, k); if (" placa folha lince cisne ".contains(" " + q + " ")) o.drawBitmap(imagem(c, q + "_d"), null, todo, p);
        RectF j = new RectF(f.rotulo); boolean papel = q.equals("placa") || d;
        Path m = new Path(); m.addRoundRect(j, f.raio, f.raio, Path.Direction.CW);
        Bitmap titulo = logo; boolean adesivo = !papel && i.sis != null;
        if (i.pacote != null) {
            p.setShader(new LinearGradient(0, j.top, 0, j.bottom, 0xFFF1F3F7, 0xFFCDD3DE, Shader.TileMode.CLAMP)); o.drawPath(m, p); p.setShader(null);
            if (capa != null) { float t = Math.min(j.width(), j.height()) * .37f; r.set(j.centerX() - t, j.centerY() - t, j.centerX() + t, j.centerY() + t); o.drawBitmap(capa, null, r, p); }
        } else if (adesivo && plana != null) { cola(o, i, plana, j, f.raio, p); capa = CHEIA; }
        else if (adesivo && (capa != null || i.sis.id.equals("mastersystem"))) { etiqueta(o, i, capa, titulo, j, f.raio, p); capa = CHEIA; }
        else if (capa != null) {
            int x = 0, cw = capa.getWidth(), ch = capa.getHeight();
            float e = Math.min(cw / j.width(), ch / j.height()); int lw = Math.round(j.width() * e), lh = Math.round(j.height() * e), sx = x + Math.round((cw - lw) * f.x), sy = Math.round((ch - lh) * f.y);
            if (d && Math.abs(cw / (float) ch / (j.width() / j.height()) - 1) < .11f) { sx = sy = 0; lw = cw; lh = ch; }   // encarte inteiro: nada do titulo se perde no corte
            o.save(); o.clipPath(m); p.setColor(0xFFFFFFFF); o.drawBitmap(capa, new Rect(sx, sy, sx + lw, sy + lh), j, p); o.restore();
        } else { if (d) { p.setColor(0xFFE9E7E0); o.drawPath(m, p); } escreve(o, i.nome, j, papel || Color.luminance(cor) > .22f ? 0xFF1C2028 : 0xFFF2F4F8); }
        if (capa == CHEIA) { }   // a etiqueta ja vem com o acabamento dela
        else if (d) { if (q.equals("estojo") || q.equals("umd")) filme(o, pw, ph, j, m); else acrilico(o, pw, ph, j, i.sis.id.equals("dreamcast") && europeu(i), i.sis.id.equals("psx")); }
        else if (capa != null || papel || i.pacote != null) {   // reflexo e borda do adesivo
            o.save(); o.clipPath(m); Path g = new Path(); g.moveTo(j.left, j.top); g.lineTo(j.left + j.width() * .55f, j.top); g.lineTo(j.left + j.width() * .2f, j.bottom); g.lineTo(j.left, j.bottom); g.close(); p.setColor(0x12FFFFFF); o.drawPath(g, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); p.setColor(0x66000000); o.drawPath(m, p); p.setStyle(Paint.Style.FILL); o.restore();
        }
        return sombra(nua);
    }
    private static final Bitmap CHEIA = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);   // marca: a etiqueta ja foi colada
    private static Bitmap areia;
    /** Grao fosco do plastico, no tamanho do ponto da tela seja qual for a escala. */
    private static synchronized void grao(Canvas o, RectF r, float k) {
        if (areia == null) { java.util.Random s = new java.util.Random(7); int[] v = new int[128 * 128]; for (int n = 0; n < v.length; n++) { int a = (int) Math.min(26, Math.abs(s.nextGaussian()) * 11); v[n] = a << 24 | (s.nextBoolean() ? 0xFFFFFF : 0); } areia = Bitmap.createBitmap(v, 128, 128, Bitmap.Config.ARGB_8888); }
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG); android.graphics.BitmapShader b = new android.graphics.BitmapShader(areia, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT); android.graphics.Matrix m = new android.graphics.Matrix(); m.setScale(1.3f / k, 1.3f / k); b.setLocalMatrix(m);
        p.setShader(b); p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)); o.drawRect(r, p);
    }
    /** Estojo de DVD ou UMD: o encarte sob o filme plastico, com o vinco da lombada e um reflexo suave. */
    private static void filme(Canvas o, float w, float h, RectF j, Path m) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); o.save(); o.clipPath(m);
        p.setShader(new LinearGradient(j.left, 0, j.left + j.width() * .07f, 0, new int[]{0x5A000000, 0x26FFFFFF, 0x00FFFFFF}, new float[]{0, .45f, 1}, Shader.TileMode.CLAMP)); o.drawRect(j, p);
        Path a = new Path(); a.moveTo(j.left + j.width() * .52f, j.top); a.lineTo(j.right, j.top); a.lineTo(j.right, j.top + j.height() * .3f); a.lineTo(j.left + j.width() * .1f, j.bottom); a.lineTo(j.left, j.bottom); a.lineTo(j.left, j.top + j.height() * .66f); a.close();
        p.setShader(new LinearGradient(j.right, j.top, j.left, j.bottom, new int[]{0x30FFFFFF, 0x12FFFFFF, 0x06FFFFFF}, null, Shader.TileMode.CLAMP)); o.drawPath(a, p); p.setShader(null);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3); p.setColor(0x50000000); o.drawPath(m, p); o.restore();
    }
    /** Caixa de CD: a faixa da bandeja, vista pelo acrilico, e a tampa sobre a capa. A faixa e lisa; so a do PlayStation tem os relevos, na altura toda. */
    private static void acrilico(Canvas o, float w, float h, RectF j, boolean azul, boolean relevos) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); android.graphics.PorterDuffXfermode sobre = new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP); p.setXfermode(sobre); float x = j.left - 3;
        p.setShader(new LinearGradient(0, 0, x, 0, azul ? new int[]{0xFF2A62B4, 0xFF3572C6, 0xFF2456A2} : new int[]{0xFF191A1D, 0xFF222327, 0xFF141518}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP)); o.drawRect(0, 0, x, h, p); p.setShader(null);
        if (relevos) {
            RectF r4 = new RectF(); float passo = h / 22, l = x * .62f; for (float y = passo * .5f; y < h - passo * .5f; y += passo) {
                r4.set(-l * .5f + 5, y, l + 5, y + passo * .78f); o.save(); o.clipRect(5, 0, x, h); p.setShader(new LinearGradient(0, r4.top, 0, r4.bottom, 0xFF0B0C0E, 0xFF4A4E56, Shader.TileMode.CLAMP)); o.drawOval(r4, p); p.setShader(null); o.restore();
            }
        } else for (int n = 1; n < 6; n++) { p.setColor(0x0EFFFFFF); o.drawRect(x * n / 6, 0, x * n / 6 + 1, h, p); }
        p.setColor(0x70FFFFFF); o.drawRect(1.5f, 0, 3.5f, h, p); p.setColor(0x26FFFFFF); o.drawRect(3.5f, 0, 6, h, p);   // quina transparente do acrilico
        p.setColor(0x99000000); o.drawRect(x - 5, 0, x - 3, h, p); p.setColor(0x55FFFFFF); o.drawRect(x - 3, 0, x - 1.5f, h, p);   // borda da tampa
        Path a = new Path(); a.moveTo(x + (w - x) * .5f, 0); a.lineTo(w, 0); a.lineTo(w, h * .3f); a.lineTo(x + (w - x) * .12f, h); a.lineTo(x, h); a.lineTo(x, h * .62f); a.close();   // reflexo largo, de quina viva
        p.setShader(new LinearGradient(w, 0, x, h, new int[]{0x3CFFFFFF, 0x16FFFFFF, 0x08FFFFFF}, null, Shader.TileMode.CLAMP)); o.drawPath(a, p); p.setShader(null);
        p.setColor(0x70FFFFFF); o.drawRect(x, 2, w - 3, 4.5f, p); p.setColor(0x4CFFFFFF); o.drawRect(w - 5, 4, w - 2.5f, h - 4, p); p.setColor(0x55FFFFFF); o.drawRect(x, 4, x + 2, h - 4, p); p.setColor(0x60000000); o.drawRect(x, h - 6, w, h - 2, p);
    }
    private static Path contorno(Dados.Item i, RectF b, float raio) {
        Path m = new Path();
        if (i.sis.id.equals("nds") || i.sis.id.equals("n3ds")) {
            // A etiqueta original corta em diagonal o canto inferior esquerdo.
            float chanfro = Math.min(b.width(), b.height()) * .075f;
            m.moveTo(b.left, b.top);
            m.lineTo(b.right, b.top);
            m.lineTo(b.right, b.bottom);
            m.lineTo(b.left + chanfro, b.bottom);
            m.lineTo(b.left, b.bottom - chanfro);
            m.close();
        } else {
            m.addRoundRect(b, raio, raio, Path.Direction.CW);
        }
        return m;
    }
    /** Etiqueta original inteira. So perde as beiradas se a proporcao for muito diferente da janela. */
    private static void cola(Canvas o, Dados.Item i, Bitmap e, RectF j, float raio, Paint p) {
        RectF b = new RectF(j); b.inset(1, 1); Path m = contorno(i, b, raio);
        p.setShader(null); p.setColor(0x70000000); p.setMaskFilter(new BlurMaskFilter(2.5f, BlurMaskFilter.Blur.NORMAL)); o.drawRoundRect(b.left, b.top + 1, b.right, b.bottom + 2, raio, raio, p); p.setMaskFilter(null);
        int w = e.getWidth(), h = e.getHeight(), x = 0, y = 0; float r = w / (float) h / (b.width() / b.height());
        if (r > 1.14f) { int n = Math.round(w / r * 1.08f); x = (w - n) / 2; w = n; } else if (r < .88f) { int n = Math.round(h * r * 1.08f); y = (h - n) / 2; h = n; }
        o.save(); o.clipPath(m); p.setColor(0xFFFFFFFF); o.drawBitmap(e, new Rect(x, y, x + w, y + h), b, p); verniz(o, b, p); o.restore();
    }
    /** Etiqueta de cartucho: papel com margem, faixa do sistema e a arte da caixa. Quando a caixa e muito mais alta que a etiqueta, o recorte pega o meio da arte e o titulo (logotipo do jogo) vai por cima. */
    private static void etiqueta(Canvas o, Dados.Item i, Bitmap capa, Bitmap titulo, RectF j, float raio, Paint p) {
        RectF b = new RectF(j); b.inset(1, 1);
        p.setShader(null); p.setColor(0x70000000); p.setMaskFilter(new BlurMaskFilter(2.5f, BlurMaskFilter.Blur.NORMAL)); o.drawRoundRect(b.left, b.top + 1, b.right, b.bottom + 2, raio, raio, p); p.setMaskFilter(null);
        Path m = contorno(i, b, raio);
        o.save(); o.clipPath(m); p.setColor(0xFFF3F1EA); o.drawRect(b, p);
        RectF a = impresso(o, i, b, p);   // o que cada sistema imprimia em volta da arte
        if (capa == null || a == null) { verniz(o, b, p); o.restore(); return; }
        o.clipRect(a); int x = faixa(i, capa), topo = 0, cw = capa.getWidth() - x, ch = capa.getHeight();
        float e = Math.min(cw / a.width(), ch / a.height()); int lw = Math.max(1, Math.min(cw, Math.round(a.width() * e))), lh = Math.max(1, Math.min(ch, Math.round(a.height() * e)));
        boolean cabe = true;
        int[] onde = (lh < ch * .97f || lw < cw * .97f) && titulo != null ? acha(capa, titulo) : null;
        // A busca usa a capa inteira. Descarte resultados fora da regiao que sera impressa.
        if (onde != null && (onde[2] < x || onde[3] > x + cw || onde[0] < topo || onde[1] > topo + ch)) onde = null;
        if (onde != null) { onde[0] -= topo; onde[1] -= topo; cabe = onde[3] - onde[2] < lw * 1.04f; }
        if (onde != null && onde[1] - onde[0] > lh * .98f) onde = null;
        int folga = Math.round(lw * .03f), meio = x + (cw - lw) / 2, sx = onde == null ? meio : !cabe ? Math.max(x, Math.min(x + cw - lw, onde[2] - folga)) : Math.max(x, Math.min(x + cw - lw, Math.max(onde[3] + folga - lw, Math.min(onde[2] - folga, meio)))), sy = onde != null ? Math.max(0, Math.min(ch - lh, (onde[0] + onde[1]) / 2 < ch / 2 ? onde[0] < ch * .15f ? 0 : onde[0] - Math.round(lh * .12f) : onde[1] + Math.round(lh * .05f) - lh))   // com o titulo da propria caixa inteiro
                : altura(capa, x, cw, lh);
        p.setColor(0xFFFFFFFF); o.drawBitmap(capa, new Rect(sx, sy + topo, sx + lw, sy + topo + lh), a, p);
        o.restore(); o.save(); o.clipPath(m); verniz(o, b, p); o.restore();
    }
    /** Titulo nao localizado: onde comecar o recorte. O alto da caixa (onde quase sempre esta o titulo) so perde se o corte mais baixo tiver bem mais desenho e nao atravessar letras. */
    private static int altura(Bitmap capa, int x, int cw, int lh) {
        int ch = capa.getHeight(), W = 48, H = Math.max(8, Math.round((float) W * ch / cw)), n = Math.min(H, Math.max(1, Math.round((float) lh * H / ch))); if (n >= H) return 0;
        int[] v = new int[W * H]; Bitmap.createScaledBitmap(Bitmap.createBitmap(capa, x, 0, cw, ch), W, H, true).getPixels(v, 0, W, 0, 0, W, H);
        float[] d = new float[H]; float tudo = 0; for (int y = 0; y < H; y++) { for (int k = 1; k < W; k++) { int a = v[y * W + k - 1], b = v[y * W + k]; d[y] += Math.abs(Color.red(a) - Color.red(b)) + Math.abs(Color.green(a) - Color.green(b)) + Math.abs(Color.blue(a) - Color.blue(b)); } tudo += d[y]; }
        float media = Math.max(1, tudo / H), melhor = 0; int fica = 0;
        for (int s = 0; s <= Math.round((H - n) * .4f); s++) {
            float dentro = 0; for (int y = s; y < s + n; y++) dentro += d[y];
            float nota = dentro / Math.max(1, tudo) + (s == 0 ? .08f : -.12f * Math.min(2, (d[s - 1] + d[s]) / 2 / media)) - (s + n >= H ? 0 : .08f * Math.min(2, (d[s + n - 1] + d[s + n]) / 2 / media)); if (s == 0 || nota > melhor) { melhor = nota; fica = s; }
        }
        return Math.min(ch - lh, Math.round((float) fica * ch / H));
    }
    private static boolean escuro(Bitmap logo) { return luz(logo) < .3f; }
    private static float luz(Bitmap logo) { int[] v = new int[288]; Bitmap.createScaledBitmap(logo, 24, 12, true).getPixels(v, 0, 24, 0, 0, 24, 12); float luz = 0, n = .01f; for (int z : v) if (z >>> 24 > 150) { luz += Color.luminance(z | 0xFF000000); n++; } return luz / n; }
    /** Caixa deitada em que o titulo nao foi achado: como nas etiquetas de verdade, a arte de um lado e o titulo do outro (ou em cima, se a etiqueta e estreita). */
    private static void composta(Canvas o, Bitmap capa, Bitmap titulo, RectF a, Paint p) {
        boolean larga = a.width() > a.height() * 1.4f; RectF arte = new RectF(a), t = new RectF(a); if (larga) { arte.right = a.left + a.width() * .44f; t.left = arte.right; } else { t.bottom = a.top + a.height() * .4f; arte.top = t.bottom; }
        float ch = capa.getHeight() * .53f, e = Math.min(capa.getWidth() / arte.width(), ch / arte.height()); int w = Math.round(arte.width() * e), h = Math.round(arte.height() * e), x = (capa.getWidth() - w) / 2;   // o alto da caixa: o titulo costuma estar embaixo
        // o fundo do titulo continua a cor do alto da arte, que se desfaz nele
        int cor = Bitmap.createScaledBitmap(Bitmap.createBitmap(capa, x, 0, w, Math.max(1, h / 8)), 1, 1, true).getPixel(0, 0) | 0xFF000000; if (luz(titulo) < .1f && Color.luminance(cor) < .2f) cor = 0xFFF1F1EE;
        p.setShader(null); p.setColor(cor); o.drawRect(a, p); p.setColor(0xFFFFFFFF); o.drawBitmap(capa, new Rect(x, 0, x + w, h), arte, p); int nada = cor & 0xFFFFFF;
        p.setShader(larga ? new LinearGradient(arte.right, 0, arte.right - arte.width() * .3f, 0, cor, nada, Shader.TileMode.CLAMP) : new LinearGradient(0, arte.top, 0, arte.top + arte.height() * .3f, cor, nada, Shader.TileMode.CLAMP)); o.drawRect(arte, p); p.setShader(null);
        float k = Math.min(t.width() * .88f / titulo.getWidth(), t.height() * .84f / titulo.getHeight()), tw = titulo.getWidth() * k / 2, th = titulo.getHeight() * k / 2; p.setColor(0xFFFFFFFF); o.drawBitmap(titulo, null, new RectF(t.centerX() - tw, t.centerY() - th, t.centerX() + tw, t.centerY() + th), p);
    }
    /** Brilho de papel plastificado e o fio claro do corte. */
    private static void verniz(Canvas o, RectF b, Paint p) {
        p.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, new int[]{0x2EFFFFFF, 0x0AFFFFFF, 0x24FFFFFF, 0, 0x26000000}, new float[]{0, .3f, .42f, .56f, 1}, Shader.TileMode.CLAMP)); o.drawRect(b, p); p.setShader(null); p.setColor(0xFFFFFFFF);
    }
    /** Texto centrado em r, no maior tamanho que couber; giro em graus. */
    private static void letra(Canvas o, String t, RectF r, int cor, Typeface f, float espaco, int giro, Paint p) {
        float l = giro == 0 ? r.width() : r.height(), h = giro == 0 ? r.height() : r.width(); p.setShader(null); p.setTypeface(f); p.setLetterSpacing(espaco); p.setTextSize(h); float w = p.measureText(t); if (w > l) p.setTextSize(h * l / w);
        p.setTextAlign(Paint.Align.CENTER); p.setColor(cor); o.save(); o.rotate(giro, r.centerX(), r.centerY()); o.drawText(t, r.centerX(), r.centerY() - (p.ascent() + p.descent()) / 2, p); o.restore(); p.setTextAlign(Paint.Align.LEFT); p.setLetterSpacing(0); p.setTypeface(Typeface.DEFAULT);
    }
    private static String curto(String n) { int k = n.indexOf(" - "); return k > 0 ? n.substring(0, k) : n; }
    private static void grade(Canvas o, RectF r, float passo, int cor, Paint p) { p.setColor(cor); for (float x = r.left + passo; x < r.right; x += passo) o.drawRect(x, r.top, x + 1.6f, r.bottom, p); for (float y = r.top + passo; y < r.bottom; y += passo) o.drawRect(r.left, y, r.right, y + 1.6f, p); }
    /** A parte fixa da etiqueta de cada sistema, com letras nossas. Devolve o espaco da arte; nulo: a etiqueta nao tinha arte. */
    private static RectF impresso(Canvas o, Dados.Item i, RectF b, Paint p) {
        float w = b.width(), h = b.height(); RectF a = new RectF(b), t = new RectF(); Typeface forte = Typeface.create("sans-serif", Typeface.BOLD), preta = Typeface.create("sans-serif-black", Typeface.NORMAL), larga = Typeface.create(preta, Typeface.ITALIC), fina = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        String nome = i.sis.nome.toUpperCase(java.util.Locale.ROOT);
        switch (portatil(i) ? plastico(i)[1] == ANTIGO ? "gb" : "gbc" : i.sis.id) {
            case "mastersystem": { p.setColor(0xFFBA281C); o.drawRect(b, p); grade(o, b, h * .19f, 0x88180506, p); TextPaint x = new TextPaint(Paint.ANTI_ALIAS_FLAG); x.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD)); x.setColor(0xFFFFFFFF); int l = Math.round(w * .71f); StaticLayout s = null;
                for (float tam = h * .56f; tam > h * .2f; tam -= 2) { x.setTextSize(tam); s = StaticLayout.Builder.obtain(i.nome, 0, i.nome.length(), x, l).setLineSpacing(0, .88f).setIncludePad(false).setMaxLines(2).setEllipsize(android.text.TextUtils.TruncateAt.END).build(); if (s.getLineCount() == 1 || tam < h * .42f && s.getHeight() < h * .92f && s.getEllipsisCount(s.getLineCount() - 1) == 0) break; }
                o.save(); o.translate(b.left + w * .025f, b.centerY() - s.getHeight() / 2f); s.draw(o); o.restore(); t.set(b.right - w * .235f, b.bottom - h * .48f, b.right - w * .02f, b.bottom - h * .1f); letra(o, nome, t, 0xFFFFFFFF, larga, 0, 0, p); return null; }
            default: return a;   // todos os outros sistemas usam a etiqueta cheia sem colunas, faixas ou logos sobrepostos
        }
    }
    /** Procura o logotipo dentro da capa. {alto, baixo, esquerda, direita} em pixels dela, ou nulo se a caixa usa outro desenho. */
    private static int[] acha(Bitmap capa, Bitmap logo) { int[] r = acha(capa, logo, false); return r == null && escuro(logo) ? acha(capa, logo, true) : r; }
    private static int[] acha(Bitmap capa, Bitmap logo, boolean escuro) {
        boolean deitada = capa.getWidth() > capa.getHeight(); int W = deitada ? 96 : 64, H = Math.round((float) W * capa.getHeight() / capa.getWidth()); int[] c = new int[W * H]; Bitmap.createScaledBitmap(capa, W, H, true).getPixels(c, 0, W, 0, 0, W, H);
        float melhor = 0; int[] r = null;   // titulo escuro: conta tambem o papel claro em volta das letras
        for (int w = W; w >= 28; w -= 3) {
            int h = Math.round(w * logo.getHeight() / (float) logo.getWidth()); if (h < 5 || h > H * .6f) continue;
            // correlacao das cores do logotipo com as da capa, contando o entorno dele: letras so casam onde o fundo muda junto
            int[] l = new int[w * h], px = new int[w * h]; int n = 0; Bitmap.createScaledBitmap(logo, w, h, true).getPixels(l, 0, w, 0, 0, w, h); for (int k = 0; k < l.length; k++) if (l[k] >>> 24 > 170) px[n++] = k; else if (escuro && l[k] >>> 24 < 40) { l[k] = 0xFFF0F0F0; px[n++] = k; } if (n < 40) continue;
            int salto = Math.max(1, n / 240), q = (n + salto - 1) / salto; float[] a = new float[q * 3]; float ma = 0; for (int k = 0, z = 0; k < n; k += salto) { int v = l[px[k]]; ma += a[z++] = Color.red(v); ma += a[z++] = Color.green(v); ma += a[z++] = Color.blue(v); }
            ma /= a.length; float va = 0; for (int z = 0; z < a.length; z++) { a[z] -= ma; va += a[z] * a[z]; }
            for (int y = 0; y <= H - h; y++) for (int x = 0; x <= W - w; x++) {
                float mb = 0, vb = 0, ab = 0; for (int k = 0, z = 0; k < n; k += salto) { int v = c[(y + px[k] / w) * W + x + px[k] % w], R = Color.red(v), G = Color.green(v), B = Color.blue(v); mb += R + G + B; vb += R * R + G * G + B * B; ab += a[z++] * R + a[z++] * G + a[z++] * B; }
                vb -= mb * mb / a.length; float s = ab / (float) Math.sqrt(Math.max(1, va) * Math.max(1, vb)); if (s > melhor) { melhor = s; r = new int[]{y * capa.getHeight() / H, (y + h) * capa.getHeight() / H, x * capa.getWidth() / W, (x + w) * capa.getWidth() / W}; }
            }
        }
        return melhor > (r != null && r[3] - r[2] < capa.getWidth() * .4f ? .6f : .5f) ? r : null;
    }
    /** Onde termina a faixa com o nome do aparelho que muitas caixas trazem a esquerda (a etiqueta ja tem a sua): a linha reta de cima a baixo mais marcada. 0: nao ha. */
    private static int faixa(Dados.Item i, Bitmap capa) {
        if (i.sis == null || (!i.sis.id.equals("nds") && !i.sis.id.equals("n3ds"))) return 0;
        // Caixas de DS/3DS trazem a lombada lateral ("NINTENDO DS") a esquerda (~9-15%). Detecta a linha vertical mais marcada.
        int w = 200, h = 100, melhor = 0; int[] v = new int[w * h]; float[] n = new float[w]; float soma = 0;
        Bitmap m = Bitmap.createScaledBitmap(capa, w, h, true); m.getPixels(v, 0, w, 0, 0, w, h); if (m != capa) m.recycle();
        for (int x = 6; x < 60; x++) {
            for (int y = 6; y < h - 6; y++) { int a = v[y * w + x - 1], b = v[y * w + x + 1]; n[x] += Math.min(120, Math.abs(Color.red(a) - Color.red(b)) + Math.abs(Color.green(a) - Color.green(b)) + Math.abs(Color.blue(a) - Color.blue(b))); }
            soma += n[x] /= h - 12;
        }
        for (int x = 14; x < 36; x++) if (n[x] > n[melhor]) melhor = x;
        if (n[melhor] < 24 || n[melhor] < 1.5f * soma / 54) return Math.round(capa.getWidth() * .10f);
        int fim = melhor; for (int x = melhor + 1; x < melhor + 5; x++) if (n[x] > n[melhor] * .45f) fim = x;
        return Math.round((fim + 1) * capa.getWidth() / (float) w);
    }
    /** O rotulo aproveita pouco da capa: vale ter o logotipo do jogo a mao. */
    static boolean querTitulo(Dados.Item i) { if (i.sis == null || i.pacote != null) return false; switch (i.sis.id) { case "gamegear": case "gba": case "megadrive": case "sega32x": case "mastersystem": case "snes": case "n64": case "atarilynx": case "ngp": case "wonderswan": case "gb": case "gbc": case "nds": case "n3ds": return true; } return false; }

    /** Diametro do disco no espaco da peca: o mesmo em qualquer caixa, e cabe ate na vertical, a mais estreita. */
    static float diametro(float larg, float alt) { return Math.min(alt * .675f, larg * .58f); }
    /** Parte do disco que fica de fora da caixa. */
    static final float FORA = .42f;
    /** Escala da caixa de bw x bh no espaco larg x alt, com o disco d ao lado. A caixa nao passa de 1,15 disco de largura, como as de verdade (12 cm em 14): quadrada e vertical ficam na mesma escala. */
    static float escala(float bw, float bh, float larg, float alt, float d) { return Math.min(Math.min((larg - d * FORA) / bw, d * 1.15f / bw), alt / bh); }
    /** Disco original do jogo (ou o UMD com a capa dele), recortado no circulo: alguns arquivos trazem sujeira em volta. */
    static Bitmap disco(Dados.Item i, Bitmap arte) {
        float e = Math.min(1, 320f / Math.max(arte.getWidth(), arte.getHeight()));   // o disco aparece com uns 220 px: guardar inteiro expulsaria as outras pecas da memoria
        if (e < 1) arte = Bitmap.createScaledBitmap(arte, Math.max(1, Math.round(arte.getWidth() * e)), Math.max(1, Math.round(arte.getHeight() * e)), true);
        int l = Math.max(arte.getWidth(), arte.getHeight()); Bitmap b = Bitmap.createBitmap(l, l, Bitmap.Config.ARGB_8888); Canvas o = new Canvas(b); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (!i.sis.id.equals("psp")) { p.setColor(0xFF9EA3AE); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(l * .115f); o.drawCircle(l / 2f, l / 2f, l * .13f, p); p.setStyle(Paint.Style.FILL); Path m = new Path(); m.addCircle(l / 2f, l / 2f, l * .494f, Path.Direction.CW); o.clipPath(m); }   // miolo de plastico, onde o arquivo e vazado
        p.setColor(0xFFFFFFFF); o.drawBitmap(arte, (l - arte.getWidth()) / 2f, (l - arte.getHeight()) / 2f, p); return sombra(b);
    }
    static Bitmap disco(Context c) { return sombra(imagem(c, "disco").copy(Bitmap.Config.ARGB_8888, false)); }
    /** Junta a sombra, com o contorno da peca, e a margem. */
    private static Bitmap sombra(Bitmap nua) {
        int w = nua.getWidth(), h = nua.getHeight();
        Bitmap s = Bitmap.createBitmap(w + 2 * MARGEM, h + 2 * MARGEM, Bitmap.Config.ARGB_8888); Canvas z = new Canvas(s);
        Paint y = new Paint(); y.setMaskFilter(new BlurMaskFilter(11, BlurMaskFilter.Blur.NORMAL)); int[] de = new int[2]; Bitmap a = nua.extractAlpha(y, de);
        Paint n = new Paint(); n.setColor(0x9A000000); z.drawBitmap(a, MARGEM + de[0], MARGEM + de[1] + 7, n); a.recycle();
        z.drawBitmap(nua, MARGEM, MARGEM, null); nua.recycle(); s.setHasMipMap(true); s.prepareToDraw(); return s;
    }
    /** Plaquinha vista atraves do plastico. */
    private static void dentro(Canvas o, float w, float h, Paint p, boolean gameBoy) {
        p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)); p.setColor(0xFF10151C); o.drawRect(0, 0, w, h, p);
        if (gameBoy) {
            // Placa interna realista do GBC transparente: mascara verde, bateria CR2025 no alto direito, chip escuro e contatos dourados embaixo.
            p.setColor(0xFF285842);
            o.drawRoundRect(w * .075f, h * .055f, w * .925f, h * .95f, w * .035f, w * .035f, p);
            p.setColor(0xFF4F8266); p.setStrokeWidth(Math.max(1, w * .0035f));
            for (int k = 0; k < 10; k++) {
                float x = w * (.12f + k * .082f);
                o.drawLine(x, h * .07f, x, h * (k % 2 == 0 ? .24f : .18f), p);
                o.drawLine(x, h * .83f, x, h * .92f, p);
            }
            // Chip principal atras do topo da etiqueta
            p.setColor(0xFF1F2625);
            o.drawRoundRect(w * .14f, h * .15f, w * .44f, h * .30f, w * .014f, w * .014f, p);
            // Bateria redonda prateada (CR2025) visivel no canto superior direito
            float bx = w * .68f, by = h * .20f, br = w * .145f;
            p.setColor(0xFF6B7074); o.drawCircle(bx, by + h * .006f, br, p);
            p.setShader(new android.graphics.RadialGradient(bx - br * .28f, by - br * .28f, br * 1.4f, new int[]{0xFFE6EAEE, 0xFFB0B6BE, 0xFF646A72}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
            o.drawCircle(bx, by, br * .92f, p); p.setShader(null);
            // Trilha de suporte da bateria
            p.setColor(0xFFB4B8BC); o.drawRect(bx - br * .05f, by - br * .22f, w * .89f, by + br * .06f, p);
            // Contatos dourados visiveis pela borda inferior transparente
            p.setColor(0xFFD6B254);
            for (int k = 0; k < 16; k++) {
                float x = w * (.10f + k * .0505f);
                o.drawRect(x, h * .895f, x + w * .031f, h * .962f, p);
            }
            p.setXfermode(null); p.setColor(0xFFFFFFFF);
            return;
        }
        p.setColor(0xFF275A4A); o.drawRoundRect(w * .09f, h * .1f, w * .91f, h * .93f, 14, 14, p); p.setColor(0xFF589C7F); p.setStrokeWidth(2);
        for (int k = 0; k < 9; k++) { float x = w * (.14f + k * .09f); o.drawLine(x, h * .12f, x, h * (k % 2 == 0 ? .3f : .22f), p); o.drawLine(x, h * .9f, x, h * .76f, p); }
        p.setColor(0xFF15181E); o.drawRoundRect(w * .3f, h * .3f, w * .7f, h * .62f, 6, 6, p); o.drawRoundRect(w * .13f, h * .14f, w * .27f, h * .24f, 4, 4, p); o.drawRoundRect(w * .74f, h * .14f, w * .87f, h * .22f, 4, 4, p);
        p.setColor(0xFFD9B04E); for (int k = 0; k < 14; k++) { float x = w * (.14f + k * .0525f); o.drawRect(x, h * .95f, x + w * .03f, h * .985f, p); }
        p.setXfermode(null); p.setColor(0xFFFFFFFF);
    }
    /** R da imagem multiplica a cor; G soma brilho. */
    private static ColorMatrixColorFilter tinta(int cor) {
        float k = 2.2f / 255, r = Color.red(cor) * k, g = Color.green(cor) * k, b = Color.blue(cor) * k;
        return new ColorMatrixColorFilter(new float[]{r, 1, 0, 0, 0, g, 1, 0, 0, 0, b, 1, 0, 0, 0, 0, 0, 0, 1, 0});
    }
    /** Sem capa: o nome a caneta, no maior tamanho que couber sem partir palavra. */
    private static void escreve(Canvas o, String t, RectF j, int cor) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG); p.setTypeface(Typeface.create("casual", Typeface.NORMAL)); p.setColor(cor); p.setStyle(Paint.Style.FILL_AND_STROKE);
        int l = (int) (j.width() * .88f); StaticLayout s = null;
        for (float tam = 64; tam >= 20; tam -= 3) {
            p.setTextSize(tam); p.setStrokeWidth(tam * .055f); float maior = 0; for (String x : t.split("\\s+")) maior = Math.max(maior, p.measureText(x));
            s = StaticLayout.Builder.obtain(t, 0, t.length(), p, l).setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0, .92f).setMaxLines(tam < 23 ? 6 : 99).setEllipsize(android.text.TextUtils.TruncateAt.END).build();
            if (maior <= l && s.getHeight() < j.height() * .86f) break;
        }
        o.save(); o.translate(j.centerX(), j.centerY()); o.rotate(-3); o.translate(-l / 2f, -s.getHeight() / 2f); s.draw(o); o.restore();
    }
    private Pecas() {}
}
