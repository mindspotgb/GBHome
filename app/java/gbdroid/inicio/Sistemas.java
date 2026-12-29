package gbdroid.inicio;

import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import java.io.File;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Sistemas, extensoes e como cada emulador recebe o jogo. Pastas no padrao ES-DE, com os apelidos da Anbernic. */
final class Sistemas {
    static final class Sistema {
        final String id, nome; final int cor; final Set<String> ext, pastas; final String[] nucleos, avulsos;
        Sistema(String pastas, String nome, int cor, String ext, String nucleos, String avulsos) {
            String[] p = pastas.split(" "); id = p[0]; this.nome = nome; this.cor = cor;
            this.pastas = new HashSet<>(Arrays.asList(p)); this.ext = new HashSet<>(Arrays.asList(ext.split(" ")));
            this.nucleos = nucleos.isEmpty() ? new String[0] : nucleos.split(" "); this.avulsos = avulsos.isEmpty() ? new String[0] : avulsos.split(" ");
        }
    }
    /** Um jeito de abrir: RetroArch com um nucleo, ou um app. */
    static final class Emulador {
        final String chave, nome, pacote, nucleo, regra;
        Emulador(String chave, String nome, String pacote, String nucleo, String regra) { this.chave = chave; this.nome = nome; this.pacote = pacote; this.nucleo = nucleo; this.regra = regra; }
    }

    private static final String CART = " zip 7z", DISCO = "chd cue iso m3u ccd mds pbp";
    static final Sistema[] TODOS = {
        new Sistema("gb", "Game Boy", 0xFF6B8E3A, "gb" + CART, "gambatte mgba sameboy", "gbcemu myoldboy"),
        new Sistema("gbc", "Game Boy Color", 0xFF7A4FB5, "gbc gb" + CART, "gambatte mgba sameboy", "gbcemu myoldboy"),
        new Sistema("gba", "Game Boy Advance", 0xFF4B4FC4, "gba" + CART, "mgba gpsp vba_next", "gbaemu myboy pizzaboy"),
        new Sistema("nes fc famicom", "NES", 0xFFB3372F, "nes fds unf unif" + CART, "fceumm nestopia mesen", "nesemu"),
        new Sistema("snes sfc", "Super Nintendo", 0xFF6A5FA8, "sfc smc fig swc" + CART, "snes9x bsnes snes9x2010", "snesemu"),
        new Sistema("n64", "Nintendo 64", 0xFF2E8B57, "z64 n64 v64" + CART, "mupen64plus_next_gles3 parallel_n64", "m64"),
        new Sistema("nds ds", "Nintendo DS", 0xFF8A95A5, "nds" + CART, "melondsds melonds desmume", "drastic melonds"),
        new Sistema("n3ds 3ds", "Nintendo 3DS", 0xFFC4473A, "3ds cci cxi app 3dsx", "citra", "azahar lime citra"),
        new Sistema("gc gamecube ngc", "GameCube", 0xFF5B4B9A, "rvz iso gcm gcz ciso wia", "dolphin", "dolphin"),
        new Sistema("wii", "Wii", 0xFF5AA7C7, "rvz iso wbfs wad wia gcz ciso", "dolphin", "dolphin"),
        new Sistema("mastersystem ms sms", "Master System", 0xFFC0392B, "sms" + CART, "genesis_plus_gx picodrive", "mdemu"),
        new Sistema("megadrive md genesis gen", "Mega Drive", 0xFF2F5D9B, "md gen smd bin" + CART, "genesis_plus_gx picodrive", "mdemu"),
        new Sistema("gamegear gg", "Game Gear", 0xFF2A8C8C, "gg" + CART, "genesis_plus_gx gearsystem", ""),
        new Sistema("segacd megacd mcd", "Sega CD", 0xFF3D6FA5, DISCO, "genesis_plus_gx picodrive", "mdemu"),
        new Sistema("sega32x 32x", "Sega 32X", 0xFF55606E, "32x md bin" + CART, "picodrive", ""),
        new Sistema("saturn ss", "Saturn", 0xFF4A6FB3, DISCO + " zip", "mednafen_saturn yabasanshiro kronos", "gbsat yaba saturnemu"),
        new Sistema("dreamcast dc", "Dreamcast", 0xFFD0702A, "chd cdi gdi cue m3u zip", "flycast", "gbcast flycast redream"),
        new Sistema("psx ps ps1", "PlayStation", 0xFF7D8794, DISCO + " img bin", "pcsx_rearmed swanstation mednafen_psx", "duck"),
        new Sistema("ps2", "PlayStation 2", 0xFF2D4FA0, "chd iso cso zso bin m3u", "", "aether"),
        new Sistema("psp", "PSP", 0xFF3C4654, "iso cso chd pbp", "ppsspp", "ppsspp"),
        new Sistema("arcade fbneo mame cps1 cps2 cps3 neogeo", "Arcade", 0xFFC98A1B, "zip 7z chd", "fbneo mame2003_plus fbalpha2012", "gbarcade"),
        new Sistema("naomi atomiswave aw", "Naomi", 0xFFB55A30, "zip 7z dat lst chd", "flycast", "gbcast flycast"),
        new Sistema("pcengine pce tg16", "PC Engine", 0xFFD07A3A, "pce sgx cue chd" + CART, "mednafen_pce_fast mednafen_pce", "pceemu"),
        new Sistema("ngp ngpc", "Neo Geo Pocket", 0xFF3A8FA0, "ngp ngc" + CART, "mednafen_ngp race", "ngpemu"),
        new Sistema("wonderswan wonderswancolor ws wsc", "WonderSwan", 0xFF6F7F3A, "ws wsc" + CART, "mednafen_wswan", "swanemu"),
        new Sistema("atari2600", "Atari 2600", 0xFF9A6B3A, "a26 bin" + CART, "stella2014 stella", "a2600emu"),
        new Sistema("atarilynx lynx", "Atari Lynx", 0xFFA5842E, "lnx" + CART, "handy mednafen_lynx", "lynxemu"),
    };
    /** chave = pacotes aceitos (prefixo) | nome | atividade | modo: V arquivo no Intent, U endereco num extra, P caminho num extra. */
    private static final Map<String, String> AVULSOS = new LinkedHashMap<>();
    static {
        AVULSOS.put("gbsat", "app.gbsat.emulator|GBSat||V");
        AVULSOS.put("gbcast", "app.gbcast.emulator|GBCast||V");
        AVULSOS.put("gbarcade", "app.gbarcade.emulator|GBArcade||V");
        AVULSOS.put("ppsspp", "org.ppsspp.|PPSSPP|org.ppsspp.ppsspp.PpssppActivity|V");
        AVULSOS.put("duck", "com.github.stenzek.duckstation|DuckStation|com.github.stenzek.duckstation.EmulationActivity|U:bootPath");
        AVULSOS.put("aether", "xyz.aethersx2.|AetherSX2|xyz.aethersx2.android.EmulationActivity|U:bootPath");
        AVULSOS.put("dolphin", "org.dolphinemu.|Dolphin|org.dolphinemu.dolphinemu.ui.main.MainActivity|U:AutoStartFile");
        AVULSOS.put("flycast", "com.flycast.|Flycast||V");
        AVULSOS.put("redream", "io.recompiled.redream|Redream||V");
        AVULSOS.put("m64", "org.mupen64plusae.|M64Plus FZ|paulscode.android.mupen64plusae.SplashActivity|V");
        AVULSOS.put("drastic", "com.dsemu.drastic|DraStic|com.dsemu.drastic.DraSticActivity|P:GAMEPATH");
        AVULSOS.put("melonds", "me.magnum.melonds|melonDS|me.magnum.melonds.ui.emulator.EmulatorActivity|U:uri");
        AVULSOS.put("azahar", "org.azahar_emu.|Azahar||V");
        AVULSOS.put("lime", "io.github.lime3ds|Lime3DS||V");
        AVULSOS.put("citra", "org.citra.|Citra||V");
        AVULSOS.put("gbcemu", "com.explusalpha.GbcEmu|GBC.emu||V");
        AVULSOS.put("gbaemu", "com.explusalpha.GbaEmu|GBA.emu||V");
        AVULSOS.put("nesemu", "com.explusalpha.NesEmu|NES.emu||V");
        AVULSOS.put("snesemu", "com.explusalpha.Snes9xPlus|Snes9x EX+||V");
        AVULSOS.put("mdemu", "com.explusalpha.MdEmu|MD.emu||V");
        AVULSOS.put("pceemu", "com.explusalpha.PceEmu|PCE.emu||V");
        AVULSOS.put("ngpemu", "com.explusalpha.NgpEmu|NGP.emu||V");
        AVULSOS.put("swanemu", "com.explusalpha.SwanEmu|Swan.emu||V");
        AVULSOS.put("a2600emu", "com.explusalpha.A2600Emu|2600.emu||V");
        AVULSOS.put("lynxemu", "com.explusalpha.LynxEmu|Lynx.emu||V");
        AVULSOS.put("saturnemu", "com.explusalpha.SaturnEmu|Saturn.emu||V");
        AVULSOS.put("myboy", "com.fastemulator.gba|My Boy!||V");
        AVULSOS.put("myoldboy", "com.fastemulator.gbc|My OldBoy!||V");
        AVULSOS.put("pizzaboy", "it.dbtecno.pizzaboygba|Pizza Boy GBA||V");
        AVULSOS.put("yaba", "org.devmiyax.|Yaba Sanshiro|org.uoyabause.android.Yabause|P:org.uoyabause.android.FileNameEx");
    }

    static Sistema porPasta(String n) { n = n.toLowerCase(Locale.ROOT); for (Sistema s : TODOS) if (s.pastas.contains(n)) return s; return null; }
    static Sistema porId(String id) { for (Sistema s : TODOS) if (s.id.equals(id)) return s; return null; }

    static boolean conhecido(String pacote) {
        if (pacote.startsWith("com.retroarch")) return true;
        for (String v : AVULSOS.values()) if (pacote.startsWith(v.substring(0, v.indexOf('|')))) return true;
        return false;
    }
    /** Emulador conhecido, ou app que abre qualquer arquivo de jogo: muitos se declaram "jogo" ao Android. */
    static boolean emulador(Context c, String pacote) {
        if (conhecido(pacote)) return true;
        return !c.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_VIEW).setDataAndType(Arquivos.uri("/sdcard/Roms/x.bin"), "application/octet-stream").setPackage(pacote), PackageManager.MATCH_DEFAULT_ONLY).isEmpty();
    }

    /** Extensoes que nao dizem o sistema. */
    private static final Set<String> COMUNS = new HashSet<>(Arrays.asList("zip", "7z", "chd", "cue", "iso", "m3u", "ccd", "mds", "pbp", "cso", "bin", "img", "md", "dat", "lst", "app", "fig"));
    private static Set<String> abrem(PackageManager pm, String ext) {
        Set<String> l = new HashSet<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_VIEW).setDataAndType(Arquivos.uri("/sdcard/Roms/x." + ext), "application/octet-stream"), PackageManager.MATCH_DEFAULT_ONLY)) l.add(r.activityInfo.packageName);
        return l;
    }
    /** Emuladores instalados que rodam este sistema: os conhecidos primeiro; depois os que declaram ao Android uma extensao so dele.
     *  Aceitar zip, chd ou qualquer arquivo nao conta: nada diz sobre o sistema. */
    static List<Emulador> para(Context c, Sistema s, String jogo, boolean soConhecidos) {
        List<Emulador> l = new ArrayList<>();
        PackageManager pm = c.getPackageManager();
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        Set<String> usados = new HashSet<>();
        for (String k : s.avulsos) {
            String[] r = AVULSOS.get(k).split("\\|");
            for (ApplicationInfo a : apps) if (a.enabled && a.packageName.startsWith(r[0])) {
                String n = pm.getApplicationLabel(a).toString();
                l.add(new Emulador(a.packageName, n, a.packageName, null, AVULSOS.get(k))); usados.add(a.packageName);
            }
        }
        for (ApplicationInfo a : apps) if (a.enabled && a.packageName.startsWith("com.retroarch"))
            for (String n : s.nucleos) l.add(new Emulador(a.packageName + ":" + n, "RetroArch (" + n.replace('_', ' ') + ")", a.packageName, n, null));
        if (soConhecidos) return l;
        String outro = Dados.pref(c).getString("outro." + s.id, null);   // escolhido a mao pelo usuario
        if (outro != null) for (ApplicationInfo a : apps) if (a.enabled && a.packageName.equals(outro) && !conhecido(outro) && usados.add(outro)) l.add(new Emulador(outro, pm.getApplicationLabel(a).toString(), outro, null, outro + "|||V"));
        Set<String> qualquer = abrem(pm, "gbdroid"), servem = new HashSet<>(); for (String x : s.ext) if (!COMUNS.contains(x)) servem.addAll(abrem(pm, x));
        servem.removeAll(qualquer);
        for (ApplicationInfo a : apps) {
            if (!servem.contains(a.packageName) || (a.flags & ApplicationInfo.FLAG_SYSTEM) != 0 || conhecido(a.packageName) || !usados.add(a.packageName)) continue;
            l.add(new Emulador(a.packageName, pm.getApplicationLabel(a).toString(), a.packageName, null, a.packageName + "|||V"));
        }
        return l;
    }

    /** O app declara ao Android que recebe um arquivo como este. */
    static boolean recebe(Context c, String pacote, String jogo) { return abrem(c.getPackageManager(), Dados.ext(jogo)).contains(pacote); }
    static Intent abre(Context c, Emulador e, String jogo) {
        if (e.pacote.equals(e.chave) && e.regra != null && !conhecido(e.pacote) && !recebe(c, e.pacote, jogo)) {   // escolhido a mao e nao recebe arquivos: abre so o app
            Intent s = c.getPackageManager().getLaunchIntentForPackage(e.pacote); if (s != null) return s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        if (e.nucleo != null) {
            i = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(e.pacote, "com.retroarch.browser.retroactivity.RetroActivityFuture"));
            i.putExtra("ROM", jogo);
            i.putExtra("LIBRETRO", "/data/data/" + e.pacote + "/cores/" + e.nucleo + "_libretro_android.so");
            i.putExtra("CONFIGFILE", "/storage/emulated/0/Android/data/" + e.pacote + "/files/retroarch.cfg");
        } else {
            String[] r = e.regra.split("\\|"); String modo = r[3];
            // folhas de disco apontam para outros arquivos: o emulador precisa do caminho, nao de um arquivo solto
            String x = Dados.ext(jogo);
            boolean folha = x.equals("cue") || x.equals("m3u") || x.equals("gdi") || x.equals("ccd") || x.equals("mds");
            Uri u = folha ? Uri.fromFile(new File(jogo)) : Arquivos.uri(jogo);
            if (modo.equals("V")) i.setDataAndType(u, "application/octet-stream").addCategory(Intent.CATEGORY_DEFAULT);
            else {
                i.setAction(e.pacote.startsWith("me.magnum.melonds") ? e.pacote + ".LAUNCH_ROM" : Intent.ACTION_MAIN);
                i.putExtra(modo.substring(2), modo.charAt(0) == 'P' ? jogo : u.toString());
                if (!folha) i.setClipData(ClipData.newRawUri("jogo", u));
            }
            i.setPackage(e.pacote);
            if (!r[2].isEmpty()) {
                ComponentName n = new ComponentName(e.pacote, r[2]);
                try { if (c.getPackageManager().getActivityInfo(n, 0).exported) i.setComponent(n); } catch (PackageManager.NameNotFoundException z) { /* mudou de versao: o Android escolhe */ }
            }
        }
        return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
    private static final String[] SEM = new String[0];
    /** Subpastas de system onde alguns nucleos procuram a BIOS: Flycast e Kronos. O menu.sh olha as mesmas. */
    static final String[] PASTAS_BIOS = {"dc", "kronos"};
    /** Nomes de BIOS (minusculas, com a subpasta) que o nucleo precisa para este conteudo; qualquer um da lista basta. Vazio: nao precisa, ou app avulso (ele cuida da propria BIOS). */
    static String[] bios(Sistema s, Emulador e, String caminho) {
        if (e == null || e.nucleo == null) return SEM;
        String n = e.nucleo, ext = ext(caminho);
        switch (s.id) {
            case "segacd": return new String[]{"bios_cd_u.bin", "bios_cd_e.bin", "bios_cd_j.bin", "us_scd1_9210.bin", "eu_mcd1_9210.bin", "jp_mcd1_9112.bin"};   // gpgx e picodrive aceitam os nomes bios_CD_*; o picodrive tambem us_scd1_*
            case "saturn": if (n.startsWith("yaba")) return SEM;   // opcional: tem BIOS propria
                if (n.startsWith("kronos")) return new String[]{"kronos/saturn_bios.bin"};
                return new String[]{"sega_101.bin", "mpr-17933.bin", "mpr-18811-m.bin", "mpr-19367-m.bin"};
            case "psx": return n.startsWith("pcsx_rearmed") ? SEM   // roda por HLE, sem BIOS
                                                            : new String[]{"scph5500.bin", "scph5501.bin", "scph5502.bin", "scph7001.bin", "scph7502.bin", "psxonpsp660.bin"};
            case "naomi": return caminho.toLowerCase(Locale.ROOT).matches(".*/(atomiswave|aw)/.*") ? new String[]{"dc/awbios.zip"} : new String[]{"dc/naomi.zip", "dc/awbios.zip"};   // no Dreamcast e opcional
            case "pcengine": return disco(ext) ? new String[]{"syscard3.pce", "syscard3u.pce"} : SEM;   // so os jogos de CD
            case "nes": return "fds".equals(ext) ? new String[]{"disksys.rom"} : SEM;   // so o Famicom Disk System
            case "atarilynx": return n.startsWith("mednafen") ? new String[]{"lynxboot.img"} : SEM;
            default: return SEM;
        }
    }
    private static String ext(String caminho) { int d = caminho == null ? -1 : caminho.lastIndexOf('.'); return d < 0 ? "" : caminho.substring(d + 1).toLowerCase(Locale.ROOT); }
    private static boolean disco(String ext) {
        switch (ext) { case "chd": case "cue": case "ccd": case "iso": case "m3u": case "mds": case "pbp": return true; default: return false; }
    }
    private Sistemas() {}
}
