package app.hushgram.extension.instagram.navigation;

import android.view.Surface;
import android.view.SurfaceView;
import java.lang.reflect.Method;
import java.util.WeakHashMap;

/** Facebook's decoder can render into a separate producer below the SurfaceView's BLAST layer. */
public final class NativeVideoSurface {
    private static final WeakHashMap<Class<?>, Method> getters = new WeakHashMap<>();
    private NativeVideoSurface() { }

    public static Surface producer(SurfaceView view) {
        Class<?> type = view.getClass();
        if (!getters.containsKey(type)) {
            Method method = null;
            try {
                Method candidate = type.getMethod("getSurface");
                if (candidate.getParameterCount() == 0 && Surface.class.isAssignableFrom(candidate.getReturnType())) {
                    method = candidate;
                }
            } catch (NoSuchMethodException | SecurityException ignored) { }
            getters.put(type, method);
        }
        Method method = getters.get(type);
        if (method != null) {
            try {
                Surface surface = (Surface) method.invoke(view);
                if (surface != null && surface.isValid()) return surface;
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return view.getHolder().getSurface();
    }
}
