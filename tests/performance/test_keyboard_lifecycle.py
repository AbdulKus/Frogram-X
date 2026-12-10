"""Exercise production keyboard listeners and custom-emoji receiver lifetimes."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

from test_pinned_previews import method

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/org/thunderdog/challegram"


class KeyboardLifecycleTest(unittest.TestCase):
    def test_hidden_and_detached_keyboard_releases_work_and_can_reopen(self):
        emoji = (ROOT / "widget/CustomEmojiTextView.java").read_text()
        keyboard = (ROOT / "component/chat/CommandKeyboardLayout.java").read_text()
        emoji_methods = "\n".join(method(emoji, signature) for signature in [
            "private void setMediaAttached (", "private void updateMediaAttachment (",
            "protected void onAttachedToWindow (", "protected void onDetachedFromWindow (",
            "protected void onVisibilityChanged (", "protected void onWindowVisibilityChanged (",
            "public void performDestroy (",
        ])
        keyboard_methods = "\n".join(method(keyboard, signature) for signature in [
            "public void performDestroy (", "public int getViewportHeight (", "private void layoutRows (",
        ])
        self.assertNotIn("onPreDraw", keyboard)
        fixture = FIXTURE.replace("EMOJI_METHODS", emoji_methods).replace("KEYBOARD_METHODS", keyboard_methods)
        with tempfile.TemporaryDirectory(prefix="frogram-keyboard-lifecycle-") as directory:
            target = Path(directory) / "KeyboardLifecycleRegression.java"
            target.write_text(fixture)
            result = subprocess.run([shutil.which("javac"), str(target)], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            result = subprocess.run([shutil.which("java"), "-cp", directory, target.stem], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)


FIXTURE = r"""
import java.util.*;
public class KeyboardLifecycleRegression {
  static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
  interface Destroyable {void performDestroy();}
  static class View {static final int VISIBLE=0;void measure(int w,int h){}void layout(int l,int t,int r,int b){}}
  static class Base extends View {
    Object token;boolean shown=true;int windowVisibility=VISIBLE,baseDestroys;
    Object getWindowToken(){return token;}boolean isShown(){return shown;}int getWindowVisibility(){return windowVisibility;}
    protected void onAttachedToWindow(){}protected void onDetachedFromWindow(){}
    protected void onVisibilityChanged(View v,int n){}protected void onWindowVisibilityChanged(int n){}
    public void performDestroy(){baseDestroys++;}
  }
  static class Receiver {boolean attached;int attaches,detaches;void attach(){attached=true;attaches++;}void detach(){attached=false;detaches++;}}
  static class Holder {Receiver receiver=new Receiver();int destroys;void performDestroy(){destroys++;}}
  static class Emoji extends Base {
    Holder mediaHolder=new Holder();boolean mediaAttached,destroyed;
    EMOJI_METHODS
  }
  static class MeasureSpec {
    static final int EXACTLY=1;
    static int makeMeasureSpec(int size,int mode){return size;}
  }
  static class Child extends View implements Destroyable {
    int destroys,width,height,left,top,right,bottom;
    public void performDestroy(){destroys++;}
    void measure(int w,int h){width=w;height=h;}
    void layout(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}
  }
  static class Keyboard {
    boolean destroyed,resizeToContent;
    int rowsCount=12,spacingBig=10,spacing=6,size=662;
    int[] columnCount={2,0,1,1,1,1,1,1,1,1,1,1};
    Object callback=new Object();Child[] children=new Child[12];
    Keyboard(){Arrays.setAll(children,i->new Child());}
    int getChildCount(){return children.length;}Child getChildAt(int i){return children[i];}
    KEYBOARD_METHODS
  }
  public static void main(String[] args){
    Emoji e=new Emoji();e.onWindowVisibilityChanged(0);check(!e.mediaHolder.receiver.attached,"unattached labels must stay inactive");
    e.token=new Object();e.onAttachedToWindow();check(e.mediaHolder.receiver.attached,"visible labels attach");
    e.shown=false;e.onVisibilityChanged(new View(),8);check(!e.mediaHolder.receiver.attached,"closing the keyboard pauses receivers");
    e.shown=true;e.onVisibilityChanged(new View(),0);check(e.mediaHolder.receiver.attached,"reopening resumes receivers");
    e.windowVisibility=8;e.onWindowVisibilityChanged(8);check(!e.mediaHolder.receiver.attached,"background windows pause receivers");
    e.windowVisibility=0;e.onWindowVisibilityChanged(0);check(e.mediaHolder.receiver.attached,"foreground windows resume receivers");
    e.onDetachedFromWindow();check(!e.mediaHolder.receiver.attached,"detach must pause before the window token is cleared");
    e.onAttachedToWindow();e.performDestroy();e.performDestroy();e.onAttachedToWindow();
    check(!e.mediaHolder.receiver.attached&&e.mediaHolder.destroys==1&&e.baseDestroys==1,"destroy must be final and idempotent");
    Emoji early=new Emoji();early.mediaHolder=null;early.token=new Object();early.onVisibilityChanged(new View(),0);
    Keyboard k=new Keyboard();
    check(k.getViewportHeight(250)==250,"long bot keyboard must scroll within the keyboard viewport");
    k.resizeToContent=true;
    check(k.getViewportHeight(700)==662,"compact bot keyboard must stop at its content height");
    k.resizeToContent=false;
    check(k.getViewportHeight(700)==700,"full bot keyboard can fill the reserved viewport");
    k.layoutRows(301,662,false);k.layoutRows(301,662,true);
    check(k.children[0].left==10&&k.children[1].right==291,"odd widths must retain equal outer gutters");
    check(k.children[0].right+6==k.children[1].left,"adjacent buttons must retain spacing");
    check(k.children[11].bottom==652,"the last row must fit fully within the scrollable content");
    check(k.children[11].height==k.children[11].bottom-k.children[11].top,"measured and visible last row must agree");
    k.performDestroy();k.performDestroy();
    check(k.callback==null,"destroyed keyboard must not retain callbacks");
    for(Child child:k.children)check(child.destroys==1,"removed keyboard releases each emoji label once");
  }
}
"""
