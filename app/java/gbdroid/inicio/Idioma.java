package gbdroid.inicio;

import android.os.LocaleList;
import java.util.Locale;

/** Rodado pelo menu.sh com app_process, como root: troca o idioma do Android inteiro, como a tela de Configuracoes. */
public final class Idioma {
    public static void main(String[] a) {
        try {
            Class.forName("com.android.internal.app.LocalePicker").getMethod("updateLocales", LocaleList.class)
                    .invoke(null, new LocaleList(Locale.forLanguageTag(a[0])));
            System.exit(0);
        } catch (Throwable x) { x.printStackTrace(); }
        System.exit(1);
    }
}
