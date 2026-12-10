"""Exercise the chat-list backdrop raster and its invalidation paths."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from test_pinned_previews import method

ROOT = Path(__file__).resolve().parents[2]


class GlassRowRasterTest(unittest.TestCase):
    def test_raster_tracks_content_instead_of_scroll_position(self):
        source = (ROOT / 'app/src/main/java/org/thunderdog/challegram/component/dialogs/ChatView.java').read_text()
        signatures = ['public void drawForGlass (', 'public void invalidate ()',
                      'public void invalidate (Rect dirty)',
                      'public void invalidate (int left, int top, int right, int bottom)',
                      'public boolean invalidateContent (', 'public void invalidateEmojiStatusReceiver (']
        methods = '\n'.join(method(source, signature) for signature in signatures).replace('@Nullable ', '')
        with tempfile.TemporaryDirectory(prefix='frogram-glass-row-') as temp:
            target = Path(temp) / 'GlassRowRegression.java'
            target.write_text(FIXTURE.replace('PRODUCTION', methods))
            result = subprocess.run([shutil.which('javac'), str(target)], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            result = subprocess.run([shutil.which('java'), '-cp', temp, target.stem], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)


FIXTURE = r'''
public class GlassRowRegression {
 static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
 static class Rect{}static class RectF{float right,bottom;void set(float l,float t,float r,float b){right=r;bottom=b;}}
 static class Text{}static class TextMedia{}
 static class Paint{}
 static class Bitmap{
  enum Config{ARGB_8888}
  static int allocations;
  final int width,height;
  Bitmap(int w,int h){width=w;height=h;allocations++;}
  static Bitmap createBitmap(int w,int h,Config config){return new Bitmap(w,h);}
  int getWidth(){return width;}int getHeight(){return height;}void eraseColor(int color){}
 }
 static class Canvas{
  boolean hardware;int draws,depth;Bitmap last;float dstWidth,dstHeight;
  Canvas(){}Canvas(Bitmap target){}
  boolean isHardwareAccelerated(){return hardware;}
  int save(){return ++depth;}
  void restoreToCount(int count){check(count==depth,"unbalanced raster save");depth--;}
  void scale(float x,float y){}
  void drawBitmap(Bitmap b,Rect src,RectF dst,Paint paint){draws++;last=b;dstWidth=dst.right;dstHeight=dst.bottom;}
 }
 static class View{void invalidate(){}void invalidate(Rect r){}void invalidate(int l,int t,int r,int b){}}
 static class Row extends View{
  Bitmap glassBitmap;Canvas glassCanvas;Paint glassBitmapPaint=new Paint();RectF glassBitmapBounds=new RectF();
  boolean glassBitmapDirty=true,updateDuringDraw,fail;int width=1080,height=216,records;Object chat=new Object();
  void requestTextContent(){}void requestEmojiStatus(){}void requestReactionFiles(){}
  int getMeasuredWidth(){return width;}int getMeasuredHeight(){return height;}
  void onDraw(Canvas c){records++;if(updateDuringDraw)invalidate();if(fail)throw new IllegalStateException("source draw failed");}
  PRODUCTION
 }
 public static void main(String[] args){
  Row r=new Row();Canvas c=new Canvas();r.drawForGlass(c);Bitmap first=c.last;
  check(first.width==256&&first.height==51,"row raster lost its size limit or aspect ratio");
  for(int i=0;i<100;i++)r.drawForGlass(c);
  check(r.records==1&&Bitmap.allocations==1&&c.draws==101,"scrolling re-rasterized an unchanged row");
  r.invalidate();r.drawForGlass(c);check(r.records==2&&c.last==first,"row update did not reuse the raster allocation");
  r.invalidate(new Rect());r.drawForGlass(c);check(r.records==3,"drawable rectangle invalidation ignored");
  r.invalidate(1,2,3,4);r.drawForGlass(c);check(r.records==4,"partial invalidation ignored");
  r.width=1081;r.drawForGlass(c);check(r.records==5&&c.last==first&&c.dstWidth==1081,"resize with identical raster size replayed old geometry");
  r.glassBitmap=null;r.glassCanvas=null;r.drawForGlass(c);check(r.records==6&&c.last!=first,"reattached row reused the detached raster");
  r.updateDuringDraw=true;r.invalidate();r.drawForGlass(c);r.drawForGlass(c);
  check(r.records==8&&r.glassBitmapDirty,"image/animation update during rasterization was lost");
  r.updateDuringDraw=false;r.fail=true;int draws=c.draws;
  try{r.drawForGlass(c);throw new AssertionError("failure swallowed");}catch(IllegalStateException expected){}
  check(r.glassCanvas.depth==0&&r.glassBitmapDirty&&c.draws==draws,"failed raster leaked canvas state or became visible");
  r.fail=false;r.drawForGlass(c);check(!r.glassBitmapDirty,"rasterization did not recover");
  c.hardware=true;int before=Bitmap.allocations,records=r.records;r.drawForGlass(c);
  check(before==Bitmap.allocations&&r.records==records+1,"hardware draw must keep the original draw path");
  c.hardware=false;r.width=0;draws=c.draws;r.drawForGlass(c);check(c.draws==draws,"unmeasured rows must skip rasterization");
  Row content=new Row();content.drawForGlass(c);
  check(!content.invalidateContent(new Object()),"unrelated chat content must not invalidate this row");content.drawForGlass(c);check(content.records==1,"unrelated chat rasterized this row");
  check(content.invalidateContent(content.chat),"content update was not handled");content.drawForGlass(c);check(content.records==2,"text-only update with unchanged media kept stale glyphs");
  content.invalidateEmojiStatusReceiver(new Text(),null);content.drawForGlass(c);check(content.records==3,"emoji status refresh with unchanged receiver kept stale content");
  content.chat=null;draws=c.draws;content.drawForGlass(c);check(c.draws==draws,"unbound row exposed a previous chat");
 }
}
'''
