"""Exercise bottom sheet header coupling across scroll and reaction-picker states."""
from pathlib import Path
import subprocess
import tempfile
import unittest

from test_pinned_previews import method

JAVA = Path(__file__).resolve().parents[2] / 'app/src/main/java/org/thunderdog/challegram/ui'


class BottomSheetHeaderTest(unittest.TestCase):
    def test_header_stays_coupled_on_scroll_and_missing_items(self):
        sheet = (JAVA / 'BottomSheetViewController.java').read_text()
        pager = (JAVA / 'MessageOptionsPagerController.java').read_text()
        emoji_status = (JAVA / 'EmojiStatusSelectorEmojiPage.java').read_text()

        # Pager clip uses header height instead of status-bar offset, and setHeaderPosition invalidates wrapView.
        self.assertIn('headerTranslationY + (headerView != null ? getHeaderHeight() : 0)', sheet)
        self.assertIn('if (changed && wrapView != null)', sheet)
        self.assertIn('wrapView.invalidate();', sheet)
        self.assertIn('int top = view.getTop() - recyclerView.getPaddingTop();', sheet)
        # All initial reaction/viewer tabs initialize header position before first layout.
        self.assertEqual(pager.count('if (isFirstCreation && !state.needShowMessageOptions)'), 3)
        # Closing the reaction picker resets any residual header over-translation.
        self.assertIn('setHeaderViewOverTranslation(0f);', pager)
        # Emoji status sheet matches HeaderView.getTopOffset() rather than raw status-bar height.
        self.assertIn('int topOffset = HeaderView.getTopOffset();', emoji_status)
        self.assertNotIn('Screen.getStatusBarHeight()', emoji_status)

        code = '\n'.join([
            method(sheet, 'protected void checkHeaderPosition ('),
            method(sheet, 'protected void setHeaderPosition ('),
            method(pager, 'private float getPickerTop ('),
        ])
        with tempfile.TemporaryDirectory(prefix='sheet-header-') as folder:
            fixture = Path(folder) / 'SheetHeaderCheck.java'
            fixture.write_text(FIXTURE.replace('PRODUCTION', code))
            subprocess.run(['javac', '-d', folder, str(fixture)], check=True)
            subprocess.run(['java', '-ea', '-cp', folder, 'SheetHeaderCheck'], check=True)


FIXTURE = r'''
public class SheetHeaderCheck {
  static class MathUtils {
    static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }
    static float fromTo(float a, float b, float t) { return a + (b - a) * t; }
  }
  static class HeaderView {
    static int topOffset = 136;
    static int getTopOffset() { return topOffset; }
    static int getSize(boolean includeOffset) { return includeOffset ? topOffset + 149 : 149; }
  }
  static class View {
    float ty;
    int inv;
    int top;
    View(int top) { this.top = top; }
    void setTranslationY(float y) { ty = y; }
    void invalidate() { inv++; }
    int getTop() { return top; }
  }
  static class Adapter {
    int count;
    Adapter(int c) { count = c; }
    int getItemCount() { return count; }
  }
  static class RecyclerView {
    static final int NO_POSITION = -1;
    static class LayoutManager {
      int firstVisible = 0;
      View item0, item1;
      int findFirstVisibleItemPosition() { return firstVisible; }
      View findViewByPosition(int p) { return p == 0 ? item0 : (p == 1 ? item1 : null); }
    }
    Adapter adapter;
    LayoutManager lm = new LayoutManager();
    int paddingTop;
    float ty;
    Adapter getAdapter() { return adapter; }
    LayoutManager getLayoutManager() { return lm; }
    int getPaddingTop() { return paddingTop; }
    float getTranslationY() { return ty; }
    int getTop() { return 0; }
  }
  static class LinearLayoutManager extends RecyclerView.LayoutManager {}
  static class Views {
    static int getRecyclerFirstElementTop(RecyclerView rv) { return getRecyclerViewElementTop(rv, 0, 0); }
    static int getRecyclerViewElementTop(RecyclerView rv, int pos, int fallback) {
      if (rv == null || rv.getLayoutManager() == null) return fallback;
      View v = rv.getLayoutManager().findViewByPosition(pos);
      return v != null ? v.getTop() + rv.getTop() : fallback;
    }
  }
  static class Visibility {
    float v;
    float getFloatValue() { return v; }
  }
  static class LickView extends View {
    float factor;
    LickView() { super(0); }
    void setFactor(float f) { factor = f; }
  }
  float headerTranslationY, lastHeaderPosition;
  View headerView = new View(0), fixView = new View(0), contentView = new View(0), wrapView = new View(0);
  LickView lickView = null;
  RecyclerView reactionsPickerRecyclerView = new RecyclerView();
  View reactionsPickerWrapper = new View(0);
  Visibility reactionsPickerVisibility = new Visibility();
  int currentMediaPosition;
  float currentPositionOffset;
  int getPickerTopPadding() { return 12; }
  void onUpdateLickViewFactor(float f) {}
  void setHeaderBackgroundFactor(float f) {}
  PRODUCTION
  public static void main(String[] args) {
    SheetHeaderCheck s = new SheetHeaderCheck();
    // Initial position stays intact when adapter is empty or not yet laid out.
    s.setHeaderPosition(1306f);
    assert s.wrapView.inv == 1;
    assert s.headerTranslationY == 1306f && s.headerView.ty == 1306f;
    RecyclerView list = new RecyclerView();
    list.lm = new LinearLayoutManager();
    list.adapter = new Adapter(0);
    s.checkHeaderPosition(list);
    assert s.headerTranslationY == 1306f;
    list.adapter = new Adapter(10);
    list.lm.firstVisible = RecyclerView.NO_POSITION;
    s.checkHeaderPosition(list);
    assert s.headerTranslationY == 1306f;
    // Once laid out, scrolling moves header and invalidates wrapView; paddingTop is subtracted cleanly.
    list.lm.firstVisible = 0;
    list.paddingTop = 16;
    list.lm.item0 = new View(800);
    s.checkHeaderPosition(list);
    assert s.headerTranslationY == 800 - 16 + 136;
    assert s.wrapView.inv == 2;
    // Scrolling item 0 offscreen pins header at HeaderView.getTopOffset().
    list.lm.firstVisible = 2;
    list.lm.item0 = null;
    s.checkHeaderPosition(list);
    assert s.headerTranslationY == 136f;
    assert s.wrapView.inv == 3;
    // Repeating identical y skips redundant wrapView invalidation.
    s.setHeaderPosition(136f);
    assert s.wrapView.inv == 3;

    // Collapsed picker never detaches header even if item 1 scrolled away or moved far up.
    s.setHeaderPosition(950f);
    s.reactionsPickerVisibility.v = 0f;
    s.reactionsPickerRecyclerView.lm = new LinearLayoutManager();
    s.reactionsPickerRecyclerView.lm.item1 = new View(302);
    s.reactionsPickerRecyclerView.ty = -11f;
    assert s.getPickerTop() == 950f;
    s.reactionsPickerRecyclerView.lm.item1 = null;
    s.reactionsPickerRecyclerView.lm.firstVisible = 5;
    assert s.getPickerTop() == 950f;

    // Reaction/viewer tab (pos > 0) keeps header locked to sheet even if pickerVisibility > 0.
    s.reactionsPickerVisibility.v = 0.5f;
    s.currentMediaPosition = 1;
    assert s.getPickerTop() == 950f;
    s.currentMediaPosition = 0;
    s.currentPositionOffset = 0.3f;
    assert s.getPickerTop() == 950f;
    s.currentPositionOffset = 0f;

    // Open picker with item 1 scrolled past top returns 0f (header stays visible behind glass).
    s.reactionsPickerVisibility.v = 1f;
    s.reactionsPickerRecyclerView.lm.item1 = null;
    s.reactionsPickerRecyclerView.lm.firstVisible = 5;
    assert s.getPickerTop() == 0f;
    // Open picker before first layout (NO_POSITION) falls back to headerTranslationY, not 0f.
    s.reactionsPickerRecyclerView.lm.firstVisible = RecyclerView.NO_POSITION;
    assert s.getPickerTop() == 950f;
    // Mid-close interpolates smoothly toward headerTranslationY rather than jumping to 0f.
    s.reactionsPickerVisibility.v = 0.5f;
    s.reactionsPickerRecyclerView.lm.firstVisible = 5;
    assert Math.abs(s.getPickerTop() - 475f) < 0.01f;
  }
}
'''

if __name__ == '__main__':
    unittest.main()
