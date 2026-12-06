"""Exercise joined-card geometry and theme/visibility gates in the real renderer."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from test_pinned_previews import method

ROOT = Path(__file__).resolve().parents[2]


class SettingsSurfaceTest(unittest.TestCase):
    def test_light_group_edges_do_not_create_internal_borders(self):
        source = (ROOT / 'app/src/main/java/org/thunderdog/challegram/widget/SettingsCardSurface.java').read_text()
        draw = method(source, 'public void draw (') + '\n' + method(source, 'public void drawRows (') + '\n' + method(source, 'private void paintSurface (Canvas canvas, float alpha, boolean foreground, float radius)') + '\n' + method(source, 'private void paintSurface (Canvas canvas, float alpha, boolean foreground, float radius,') + '\n' + method(source, 'private static int fillingColor (')
        with tempfile.TemporaryDirectory(prefix='frogram-settings-surface-') as directory:
            path = Path(directory) / 'SurfaceTest.java'
            path.write_text(FIXTURE.replace('DRAW', draw))
            result = subprocess.run([shutil.which('javac'), str(path)], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            result = subprocess.run([shutil.which('java'), '-cp', directory, path.stem], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)

    def test_adjacent_rows_share_one_shadow_without_bridging_tiles_or_motion(self):
        source = (ROOT / 'app/src/main/java/org/thunderdog/challegram/widget/SettingsCards.java').read_text()
        methods = method(source, 'private void drawSurfaces (') + '\n' + method(source, 'private boolean isInSameGroup (')
        with tempfile.TemporaryDirectory(prefix='frogram-card-batching-') as directory:
            path = Path(directory) / 'CardBatchTest.java'
            path.write_text(BATCH_FIXTURE.replace('METHODS', methods))
            result = subprocess.run([shutil.which('javac'), str(path)], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            result = subprocess.run([shutil.which('java'), '-cp', directory, path.stem], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)

    def test_drawer_account_rows_share_56dp_card_surface(self):
        cards_src = (ROOT / 'app/src/main/java/org/thunderdog/challegram/widget/SettingsCards.java').read_text()
        is_row = method(cards_src, 'public static boolean isRow (')
        fixed_height = method(cards_src, 'public static int fixedHeight (')
        self.assertIn('TYPE_DRAWER_ITEM_WITH_AVATAR', is_row)
        self.assertIn('TYPE_DRAWER_ITEM_WITH_AVATAR', fixed_height)
        holder_src = (ROOT / 'app/src/main/java/org/thunderdog/challegram/ui/SettingHolder.java').read_text()
        measure = method(holder_src, 'public static int measureHeightForType (int viewType)')
        self.assertIn('TYPE_DRAWER_ITEM_WITH_AVATAR', measure)
        self.assertIn('Screen.dp(56f)', measure)


FIXTURE = '''public class SurfaceTest {
 static void check(boolean value){if(!value)throw new AssertionError();}
 static class RectF {float left,top,right,bottom;void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}}
 static class Paint {static final int ANTI_ALIAS_FLAG=1;enum Style {FILL,STROKE} Style style;float blur,dy,width;Paint(int flags){}void setAlpha(int a){}void clearShadowLayer(){blur=dy=0;}void setStyle(Style s){style=s;}void setStrokeWidth(float w){width=w;}void setColor(int c){}void setShadowLayer(float r,float x,float y,int c){blur=r;dy=y;}}
 static class Canvas {int draws,saves;float top,bottom,clipTop,clipBottom,radius,blur,dy;Paint.Style style;int save(){return ++saves;}void clipRect(float l,float t,float r,float b){clipTop=t;clipBottom=b;}void drawRoundRect(RectF r,float x,float y,Paint p){draws++;top=r.top;bottom=r.bottom;radius=x;style=p.style;blur=p.blur;dy=p.dy;}void restoreToCount(int n){saves--;}}
 static class View {float alpha=1,y=100;float getAlpha(){return alpha;}float getX(){return 8;}float getY(){return y;}int getWidth(){return 384;}int getHeight(){return 68;}}
 static class Theme {static boolean dark;static boolean isDark(){return dark;}static int getColor(int id){return 0xff202020;}}
 static class ThemeDelegate {boolean isDark(){return false;}int getColor(int id){return 0xff202020;}}
 static class ColorId {static final int glassText=1, filling=2, glassActive=3;}
 static class Screen {static float dp(float v){return v;}}
 static class GlassStyle {static final float RADIUS_DP=26;}
 static class ColorUtils {static int alphaColor(float alpha,int color){return color;}static int fromToArgb(int a,int b,float f){return a;}}
 static class ProfileCardBackground {static int fillingColor(){return 0xfffafafa;}}
 static class Surface {final RectF bounds=new RectF();final Paint paint=new Paint(1);boolean drawCachedShadow(Canvas c,RectF b,float r,float a){return false;}DRAW}
 public static void main(String[] args){
  Surface surface=new Surface();Canvas canvas=new Canvas();View row=new View();
  surface.draw(canvas,row,true,true,false);check(canvas.draws==1&&canvas.top==100&&canvas.bottom==168&&canvas.blur==2&&canvas.dy==1&&canvas.clipTop<100&&canvas.clipBottom>168&&canvas.saves==0);
  surface.draw(canvas,row,false,false,true);check(canvas.draws==2&&canvas.top==74&&canvas.bottom==194&&canvas.clipTop==100&&canvas.clipBottom==168&&canvas.style==Paint.Style.STROKE&&canvas.radius==26&&canvas.blur==0&&canvas.saves==0);
  surface.draw(canvas,row,true,false,true);check(canvas.top==100&&canvas.bottom==194&&canvas.clipBottom==168);
  surface.draw(canvas,row,false,true,true);check(canvas.top==74&&canvas.bottom==168&&canvas.clipTop==100);
  View tail=new View();tail.y=236;
  int before=canvas.draws;surface.drawRows(canvas,row,tail,true,true,false);
  check(canvas.draws==before+1&&canvas.top==100&&canvas.bottom==304&&canvas.clipTop<100&&canvas.clipBottom>304);
  surface.drawRows(canvas,row,tail,false,false,true);check(canvas.top==74&&canvas.bottom==330&&canvas.clipTop==100&&canvas.clipBottom==304);
  int drawn=canvas.draws;Theme.dark=true;surface.draw(canvas,row,true,true,false);surface.draw(canvas,row,true,true,true);check(canvas.draws==drawn);
  Theme.dark=false;row.alpha=0;surface.draw(canvas,row,true,true,false);surface.draw(canvas,row,true,true,true);check(canvas.draws==drawn&&canvas.saves==0);
 }
}'''


BATCH_FIXTURE = r'''class CardBatchTest {
  static void check(boolean value){if(!value)throw new AssertionError();}
  static class Canvas {}
  static class RectF {void set(float l,float t,float r,float b){}}
  static class View {
    int pos;float y,alpha=1;View(int pos,float y){this.pos=pos;this.y=y;}
    float getX(){return 8;}float getY(){return y;}int getWidth(){return 384;}
    int getHeight(){return 56;}float getAlpha(){return alpha;}Object getParent(){return parent;}
    Object parent;
  }
  static class RecyclerView {
    final View[] rows;RecyclerView(View... rows){this.rows=rows;for(View row:rows)row.parent=this;}
    int getChildCount(){return rows.length;}View getChildAt(int i){return rows[i];}
    int getChildAdapterPosition(View row){return row.pos;}
  }
  static class Surface {
    int calls,groups,rows;boolean first,last;
    void drawRows(Canvas c,View from,View to,boolean first,boolean last,boolean fg){
      calls++;rows+=to.pos-from.pos+1;this.first=first;this.last=last;
    }
    void drawGroup(Canvas c,RectF group,boolean fg){groups++;}
  }
  static class Cards {
    View animatingGroupHeader;float animatingGroupBottom;
    RectF animatingGroupRect=new RectF();Surface surface=new Surface();
    int tile=-1;boolean partAt(int p){return p>=1&&p<=5||p>=7&&p<=8;}
    boolean reactionTile(int p){return p==tile;}
    METHODS
  }
  public static void main(String[] args){
    Canvas canvas=new Canvas();Cards cards=new Cards();
    RecyclerView list=new RecyclerView(new View(1,100),new View(2,156),new View(3,212),
      new View(4,268),new View(5,324),new View(7,400),new View(8,456));
    cards.drawSurfaces(canvas,list,false);check(cards.surface.calls==2&&cards.surface.rows==7);
    // Recycled/offscreen edges stay open, with the same per-group geometry.
    cards=new Cards();cards.drawSurfaces(canvas,new RecyclerView(new View(2,0),new View(3,56)),true);
    check(cards.surface.calls==1&&!cards.surface.first&&!cards.surface.last);
    // Never combine independently translated or fading rows.
    cards=new Cards();list.rows[2].y+=10;list.rows[5].alpha=.5f;
    cards.drawSurfaces(canvas,list,false);check(cards.surface.calls==5);
    list.rows[2].y-=10;list.rows[5].alpha=1;
    cards=new Cards();cards.tile=3;cards.drawSurfaces(canvas,list,false);check(cards.surface.calls==4);
    // Accordion owns one whole surface while unrelated groups still batch.
    cards=new Cards();cards.animatingGroupHeader=list.rows[0];cards.animatingGroupBottom=380;
    cards.drawSurfaces(canvas,list,false);check(cards.surface.groups==1&&cards.surface.calls==1&&cards.surface.rows==2);
    cards=new Cards();cards.drawSurfaces(canvas,new RecyclerView(),false);check(cards.surface.calls==0);
  }
}
'''
