package gbdroid.inicio;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;

/** Imagens prontas da tela inicial: tudo o que custa (desfoque, cantos, sombra) e feito uma vez, fora do desenho. */
final class Visual {
    private static final int F = 40;   // o fundo e minusculo: esticado na tela ele ja fica macio

    static Bitmap arredonda(Bitmap b, float raio) {
        Bitmap o = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); p.setShader(new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        new Canvas(o).drawRoundRect(0, 0, b.getWidth(), b.getHeight(), raio, raio, p); o.prepareToDraw(); return o;
    }

    /** Capa -> 40x40 desfocada, mais escura e um pouco mais viva. */
    static Bitmap fundo(Bitmap b, boolean app) {
        Bitmap o = Bitmap.createBitmap(F, F, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(o); c.drawColor(app ? 0xFF26344A : 0xFF10141C);
        int w = b.getWidth(), h = b.getHeight(), l = Math.min(w, h);
        // reduz em etapas para nao serrilhar
        Bitmap m = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, (w - l) / 2, (h - l) / 2, l, l), F * 3, F * 3, true);
        c.drawBitmap(m, new Rect(0, 0, F * 3, F * 3), new Rect(0, 0, F, F), new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] x = new int[F * F]; o.getPixels(x, 0, F, 0, 0, F, F);
        for (int i = 0; i < 3; i++) { x = passa(x, 1, F); x = passa(x, F, 1); }
        float[] v = new float[3];
        for (int i = 0; i < x.length; i++) { Color.colorToHSV(x[i], v); v[1] = Math.min(1, v[1] * 1.25f); v[2] = Math.min(.72f, v[2] * .8f); x[i] = Color.HSVToColor(v); }
        o.setPixels(x, 0, F, 0, 0, F, F); o.prepareToDraw(); return o;
    }
    private static int[] passa(int[] x, int dx, int dy) {
        int[] o = new int[x.length]; final int k = 4;
        for (int l = 0; l < F; l++) for (int i = 0; i < F; i++) {
            int r = 0, g = 0, b = 0;
            for (int j = -k; j <= k; j++) { int q = x[l * dy + Math.max(0, Math.min(F - 1, i + j)) * dx]; r += q >> 16 & 255; g += q >> 8 & 255; b += q & 255; }
            int n = 2 * k + 1; o[l * dy + i * dx] = 0xFF000000 | r / n << 16 | g / n << 8 | b / n;
        }
        return o;
    }
    static Bitmap cor(int cor) {
        float[] v = new float[3]; Color.colorToHSV(cor, v); int[] x = new int[F * F];
        for (int y = 0; y < F; y++) for (int i = 0; i < F; i++) { float d = (float) Math.hypot(i - F / 2f, y - F * .42f) / F; x[y * F + i] = Color.HSVToColor(new float[]{v[0], v[1], Math.max(.1f, v[2] * (.62f - .5f * d))}); }
        return Bitmap.createBitmap(x, F, F, Bitmap.Config.ARGB_8888);
    }
    /** Mancha preta macia: miolo de 80 num quadro de 128, para esticar atras de qualquer cartao. */
    static Bitmap sombra() {
        Bitmap o = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setColor(0xFF000000); p.setMaskFilter(new BlurMaskFilter(14, BlurMaskFilter.Blur.NORMAL));
        new Canvas(o).drawRoundRect(24, 24, 104, 104, 10, 10, p); return o;
    }
    static int icone(String sis) {
        switch (sis) {
            case "n3ds": return R.drawable.sis_3ds; case "nds": return R.drawable.sis_ds; case "gba": return R.drawable.sis_gba; case "n64": return R.drawable.sis_n64;
            case "gc": return R.drawable.sis_gcwii; case "wii": return R.drawable.sis_wii; case "psx": return R.drawable.sis_psx; case "ps2": return R.drawable.sis_ps2; case "psp": return R.drawable.sis_psp;
            case "saturn": return R.drawable.sis_saturn; case "dreamcast": return R.drawable.sis_dreamcast; case "arcade": case "naomi": return R.drawable.sis_arcade;
            case "gb": return R.drawable.sis_gb; case "gbc": return R.drawable.sis_gbc; case "nes": return R.drawable.sis_nes; case "snes": return R.drawable.sis_snes;
            case "mastersystem": return R.drawable.sis_mastersystem; case "megadrive": return R.drawable.sis_megadrive; case "gamegear": return R.drawable.sis_gamegear;
            case "segacd": return R.drawable.sis_segacd; case "sega32x": return R.drawable.sis_sega32x; case "pcengine": return R.drawable.sis_pcengine; case "ngp": return R.drawable.sis_ngp;
            case "wonderswan": return R.drawable.sis_wonderswan; case "atari2600": return R.drawable.sis_atari2600; case "atarilynx": return R.drawable.sis_atarilynx;
        }
        return 0;
    }
    private Visual() {}
}
