package gbdroid.inicio;

import java.nio.charset.StandardCharsets;

/** QR code versao 3, correcao M (29 x 29, ate 42 bytes): basta para o endereco do envio por Wi-Fi. */
final class Qr {
    static final int N = 29; private static final int DADOS = 44, CORR = 26;
    private final boolean[][] m = new boolean[N][N], fixo = new boolean[N][N];

    static boolean[][] faz(String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8); if (b.length > 42) throw new IllegalArgumentException("longo");
        int[] c = new int[DADOS + CORR]; int[] n = {0};
        poe(c, n, 4, 4); poe(c, n, b.length, 8); for (byte x : b) poe(c, n, x & 255, 8);
        n[0] = Math.min(DADOS * 8, n[0] + 4); n[0] = (n[0] + 7) / 8 * 8; for (int k = n[0] / 8, v = 0; k < DADOS; k++, v++) c[k] = v % 2 == 0 ? 0xEC : 0x11;
        correcao(c);
        Qr melhor = null; int menor = Integer.MAX_VALUE;
        for (int k = 0; k < 8; k++) { Qr q = new Qr(); q.monta(c, k); int p = q.pena(); if (p < menor) { menor = p; melhor = q; } }
        return melhor.m;
    }
    private static void poe(int[] c, int[] n, int v, int bits) { for (int k = bits - 1; k >= 0; k--, n[0]++) if ((v >> k & 1) == 1) c[n[0] / 8] |= 128 >> n[0] % 8; }
    private static int vezes(int a, int b) { int r = 0; for (; b > 0; b >>= 1) { if ((b & 1) == 1) r ^= a; a <<= 1; if (a > 255) a ^= 0x11D; } return r; }
    private static void correcao(int[] c) {
        int[] g = new int[CORR]; g[CORR - 1] = 1; int raiz = 1;
        for (int i = 0; i < CORR; i++) { for (int j = 0; j < CORR; j++) { g[j] = vezes(g[j], raiz); if (j + 1 < CORR) g[j] ^= g[j + 1]; } raiz = vezes(raiz, 2); }
        int[] r = new int[CORR];
        for (int i = 0; i < DADOS; i++) { int f = c[i] ^ r[0]; System.arraycopy(r, 1, r, 0, CORR - 1); r[CORR - 1] = 0; for (int j = 0; j < CORR; j++) r[j] ^= vezes(g[j], f); }
        System.arraycopy(r, 0, c, DADOS, CORR);
    }
    private void f(int y, int x, boolean v) { if (y >= 0 && x >= 0 && y < N && x < N) { m[y][x] = v; fixo[y][x] = true; } }
    private void monta(int[] c, int mascara) {
        for (int k = 0; k < N; k++) { f(6, k, k % 2 == 0); f(k, 6, k % 2 == 0); }
        for (int[] o : new int[][]{{3, 3}, {3, N - 4}, {N - 4, 3}}) for (int y = -4; y <= 4; y++) for (int x = -4; x <= 4; x++) { int d = Math.max(Math.abs(y), Math.abs(x)); f(o[0] + y, o[1] + x, d != 2 && d != 4); }
        for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) f(22 + y, 22 + x, Math.max(Math.abs(y), Math.abs(x)) != 1);
        int q = mascara, r = q; for (int k = 0; k < 10; k++) r = r << 1 ^ (r >> 9) * 0x537; int b = (q << 10 | r) ^ 0x5412;   // M = 00
        for (int k = 0; k < 15; k++) {
            boolean v = (b >> k & 1) == 1;
            if (k < 6) f(k, 8, v); else if (k == 6) f(7, 8, v); else if (k == 7) f(8, 8, v); else if (k == 8) f(8, 7, v); else f(8, 14 - k, v);
            if (k < 8) f(8, N - 1 - k, v); else f(N - 15 + k, 8, v);
        }
        f(N - 8, 8, true);
        int n = 0;
        for (int d = N - 1; d >= 1; d -= 2) { if (d == 6) d = 5; for (int k = 0; k < N; k++) for (int j = 0; j < 2; j++) {
            int x = d - j, y = (d + 1 & 2) == 0 ? N - 1 - k : k; if (fixo[y][x]) continue;
            boolean v = n < c.length * 8 && (c[n / 8] >> 7 - n % 8 & 1) == 1; n++; m[y][x] = v ^ mascara(mascara, x, y);
        } }
    }
    private static boolean mascara(int k, int x, int y) {
        switch (k) { case 0: return (x + y) % 2 == 0; case 1: return y % 2 == 0; case 2: return x % 3 == 0; case 3: return (x + y) % 3 == 0; case 4: return (x / 3 + y / 2) % 2 == 0;
            case 5: return x * y % 2 + x * y % 3 == 0; case 6: return (x * y % 2 + x * y % 3) % 2 == 0; default: return ((x + y) % 2 + x * y % 3) % 2 == 0; }
    }
    private int pena() {
        int p = 0, t = 0;
        for (int v = 0; v < 2; v++) for (int i = 0; i < N; i++) { int s = 1; for (int j = 1; j <= N; j++) if (j < N && (v == 0 ? m[i][j] == m[i][j - 1] : m[j][i] == m[j - 1][i])) s++; else { if (s >= 5) p += s - 2; s = 1; } }
        for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) { if (m[y][x]) t++; if (y > 0 && x > 0 && m[y][x] == m[y - 1][x] && m[y][x] == m[y][x - 1] && m[y][x] == m[y - 1][x - 1]) p += 3; }
        return p + Math.abs(t * 20 - N * N * 10) / (N * N) * 10;
    }
    private Qr() {}
}
