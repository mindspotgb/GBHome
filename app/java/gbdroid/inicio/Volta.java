package gbdroid.inicio;

import java.lang.reflect.Method;
import java.util.List;

/** Rodado pelo menu.sh com app_process, como root: traz de volta a tarefa do jogo sem reabri-lo. Sai com 1 se nao existir. */
public final class Volta {
    public static void main(String[] a) {
        try {
            Object s = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
            Method t = null, v = null;
            for (Method m : Class.forName("android.app.IActivityTaskManager").getMethods()) {
                if (m.getName().equals("getTasks")) t = m;
                if (m.getName().equals("startActivityFromRecents")) v = m;
            }
            Object[] p = new Object[t.getParameterCount()];
            for (int i = 0; i < p.length; i++) p[i] = t.getParameterTypes()[i] == int.class ? (Object) 50 : (Object) false;
            for (Object o : (List<?>) t.invoke(s, p)) {
                android.app.ActivityManager.RunningTaskInfo r = (android.app.ActivityManager.RunningTaskInfo) o;
                if (r.baseActivity != null && r.baseActivity.getPackageName().equals(a[0])) { v.invoke(s, r.taskId, null); System.exit(0); }
            }
        } catch (Throwable x) { x.printStackTrace(); }
        System.exit(1);
    }
}
