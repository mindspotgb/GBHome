package gbdroid.inicio;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

/** Conta do usuario no ScreenScraper. A senha fica so neste aparelho, cifrada com uma chave que nao sai dele; nunca vai para o registro. */
final class Conta {
    static final int CERTA = 0, RECUSADA = 1, SEM_REDE = 2, DEPOIS = 3;
    private static final String CHAVE = "screenscraper", LOG = "GBDConta";
    private static volatile String parte;   // "&ssid=...&sspassword=..."; vazio: sem conta; nulo: ainda nao lida

    private static SharedPreferences pref(Context c) { return c.getSharedPreferences("conta", 0); }
    static volatile boolean mudou;   // a tela inicial procura de novo as artes que faltavam
    static boolean oferece() { return Chave.TEM; }
    static String usuario(Context c) { return pref(c).getString("usuario", ""); }
    static boolean tem(Context c) { return Chave.TEM && !parte(c).isEmpty(); }
    static String parte(Context c) {
        String p = parte; if (p != null) return p;
        synchronized (Conta.class) {
            if (parte != null) return parte;
            String u = usuario(c), s = pref(c).getString("senha", ""); p = "";
            if (!u.isEmpty() && !s.isEmpty()) try {
                byte[] b = Base64.decode(s, Base64.NO_WRAP); Cipher k = Cipher.getInstance("AES/GCM/NoPadding"); k.init(Cipher.DECRYPT_MODE, chave(), new GCMParameterSpec(128, b, 0, 12));
                p = monta(u, new String(k.doFinal(b, 12, b.length - 12), "UTF-8"));
            } catch (Exception x) { Log.w(LOG, "conta ilegivel: " + x.getClass().getSimpleName()); }   // chave perdida: pede para entrar de novo
            return parte = p;
        }
    }
    private static String monta(String u, String s) { return "&ssid=" + Uri.encode(u) + "&sspassword=" + Uri.encode(s); }
    private static SecretKey chave() throws Exception {
        KeyStore k = KeyStore.getInstance("AndroidKeyStore"); k.load(null); SecretKey s = (SecretKey) k.getKey(CHAVE, null); if (s != null) return s;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(CHAVE, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
    static void sai(Context c) { synchronized (Conta.class) { pref(c).edit().clear().commit(); parte = ""; } }
    /** Confere no site e, se valer, guarda. Fora da linha principal. */
    static int entra(Context c, String u, String s) {
        int r = confere(c, monta(u, s)); if (r != CERTA) return r;
        try {
            Cipher k = Cipher.getInstance("AES/GCM/NoPadding"); k.init(Cipher.ENCRYPT_MODE, chave()); byte[] v = k.getIV(), d = k.doFinal(s.getBytes("UTF-8")), b = new byte[v.length + d.length];
            System.arraycopy(v, 0, b, 0, v.length); System.arraycopy(d, 0, b, v.length, d.length);
            synchronized (Conta.class) { pref(c).edit().putString("usuario", u).putString("senha", Base64.encodeToString(b, Base64.NO_WRAP)).commit(); parte = monta(u, s); }
            mudou = true;
            return CERTA;
        } catch (Exception x) { Log.w(LOG, "guardar: " + x.getClass().getSimpleName()); return DEPOIS; }
    }
    private static int confere(Context c, String q) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL("https://api.screenscraper.fr/api2/ssuserInfos.php?" + Chave.le(c) + "&output=json" + q).openConnection();
            h.setConnectTimeout(8000); h.setReadTimeout(20000); h.setRequestProperty("User-Agent", "Mozilla/5.0"); int n = h.getResponseCode();
            if (n == 401 || n == 403) {   // o mesmo codigo serve para a credencial do app: so o texto separa
                byte[] b = new byte[400]; int k; try (InputStream i = h.getErrorStream()) { k = i == null ? 0 : Math.max(0, i.read(b)); }
                boolean app = new String(b, 0, k, "UTF-8").toLowerCase(java.util.Locale.ROOT).contains("veloppeur"); if (app) Log.w(LOG, "credencial do app recusada"); return app ? DEPOIS : RECUSADA;
            }
            if (n != 200) { Log.w(LOG, "codigo " + n); return DEPOIS; }
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); byte[] b = new byte[8192];
            try (InputStream i = h.getInputStream()) { for (int k; (k = i.read(b)) > 0 && o.size() < 1 << 20; ) o.write(b, 0, k); }
            JSONObject u = new JSONObject(o.toString("UTF-8")).getJSONObject("response").optJSONObject("ssuser");
            return u != null && !u.optString("id").isEmpty() ? CERTA : RECUSADA;
        } catch (IOException x) { Log.w(LOG, "rede: " + x.getClass().getSimpleName()); return SEM_REDE; }
        catch (Exception x) { Log.w(LOG, "resposta: " + x.getClass().getSimpleName()); return DEPOIS; }
        finally { if (h != null) h.disconnect(); }
    }
}
