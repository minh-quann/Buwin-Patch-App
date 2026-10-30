package X;
public class MatrixShade extends android.graphics.drawable.Drawable {
    private final android.graphics.drawable.Drawable content;
    public android.graphics.Matrix A01;
    public MatrixShade(android.graphics.drawable.Drawable content){this.content=content;}
    @Override public android.graphics.drawable.Drawable getCurrent(){return content;}
    @Override public void draw(android.graphics.Canvas c){int saved=c.save();c.translate(getBounds().left,getBounds().top);c.clipRect(0,0,getBounds().width(),getBounds().height());if(A01!=null)c.concat(A01);content.draw(c);c.restoreToCount(saved);}
    @Override public void setAlpha(int alpha){content.setAlpha(alpha);}
    @Override public void setColorFilter(android.graphics.ColorFilter f){content.setColorFilter(f);}
    @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
}
