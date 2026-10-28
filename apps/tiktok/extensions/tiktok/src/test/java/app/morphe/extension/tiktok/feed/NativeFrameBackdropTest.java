package app.morphe.extension.tiktok.feed;

import app.morphe.extension.tiktok.glass.NativeFrameBackdrop;
import androidx.compose.runtime.SnapshotStateKt;
import androidx.compose.runtime.snapshots.Snapshot;
import androidx.compose.runtime.snapshots.SnapshotStateObserver;
import androidx.compose.ui.graphics.drawscope.DrawScope;
import androidx.compose.ui.graphics.GraphicsLayerScope;
import androidx.compose.ui.layout.LayoutCoordinates;
import androidx.compose.ui.unit.Density;
import androidx.compose.ui.unit.DensityKt;
import com.kyant.backdrop.Backdrop;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import java.lang.reflect.Proxy;
import org.junit.Test;
import static org.junit.Assert.*;

public class NativeFrameBackdropTest {
    @Test public void everyLensObservesNativeFramesEvenWhenTheSourceLayerItselfHasNoStateReads() {
        var frame=SnapshotStateKt.mutableStateOf(0,SnapshotStateKt.structuralEqualityPolicy());
        Snapshot.Companion.sendApplyNotifications();
        int[] draws={0}, invalidations={0};
        DrawScope draw=(DrawScope)Proxy.newProxyInstance(DrawScope.class.getClassLoader(),new Class<?>[]{DrawScope.class},(p,m,a)->null);
        Density density=DensityKt.Density(1f,1f);
        Backdrop source=new Backdrop() {
            public boolean isCoordinatesDependent() { return true; }
            public void drawBackdrop(DrawScope scope,Density d,LayoutCoordinates c,Function1<? super GraphicsLayerScope,Unit> layer) {
                assertSame(draw,scope);assertSame(density,d);assertNull(c);assertNull(layer);draws[0]++;
            }
        };
        var backdrop=new NativeFrameBackdrop(source,frame::getValue);
        assertTrue(backdrop.isCoordinatesDependent());
        var observer=new SnapshotStateObserver(callback->{callback.invoke();return Unit.INSTANCE;});
        observer.start();
        try {
            Object[] lenses={new Object(),new Object(),new Object()}; // bar, active pill, artwork
            Function1<Object,Unit> invalidate=scope->{invalidations[0]++;return Unit.INSTANCE;};
            for (int f=1;f<=3;f++) {
                for (Object lens:lenses) observer.observeReads(lens,invalidate,()->{
                    backdrop.drawBackdrop(draw,density,null,null);return Unit.INSTANCE;
                });
                frame.setValue(f);Snapshot.Companion.sendApplyNotifications();
                assertEquals("Each consumer must invalidate without scrolling",3*f,invalidations[0]);
            }
            assertEquals(9,draws[0]);
            frame.setValue(3);Snapshot.Companion.sendApplyNotifications();
            assertEquals("An unchanged version must stay idle",9,invalidations[0]);
        } finally { observer.stop();observer.clear(); }
    }
}
