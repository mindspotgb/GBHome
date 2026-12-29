package gbdroid.inicio;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Entrega um jogo ao emulador, so para leitura e so com a permissao dada no momento de abrir. */
public class Arquivos extends ContentProvider {
    static Uri uri(String caminho) { return new Uri.Builder().scheme("content").authority("gbdroid.inicio.jogos").path(caminho).build(); }
    private static File arquivo(Uri u) throws FileNotFoundException {
        try {
            File f = new File(u.getPath()).getCanonicalFile();
            if (!f.getPath().startsWith("/storage/") || f.getPath().contains("/Android/") || !f.isFile()) throw new FileNotFoundException(u.toString());
            return f;
        } catch (IOException x) { throw new FileNotFoundException(u.toString()); }
    }
    @Override public boolean onCreate() { return true; }
    @Override public ParcelFileDescriptor openFile(Uri u, String modo) throws FileNotFoundException {
        if (!"r".equals(modo)) throw new FileNotFoundException("so leitura");
        return ParcelFileDescriptor.open(arquivo(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri u, String[] col, String s, String[] a, String o) {
        if (col == null) col = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(col);
        try {
            File f = arquivo(u); Object[] l = new Object[col.length];
            for (int i = 0; i < col.length; i++) l[i] = col[i].equals(OpenableColumns.DISPLAY_NAME) ? f.getName() : col[i].equals(OpenableColumns.SIZE) ? (Object) f.length() : null;
            c.addRow(l);
        } catch (FileNotFoundException x) { /* vazio */ }
        return c;
    }
    @Override public String getType(Uri u) { return "application/octet-stream"; }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
