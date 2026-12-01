"""Regression tests for full-screen glass drawer navigation, start-edge motion, and card styling."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from test_pinned_previews import method

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'app/src/main/java/org/thunderdog/challegram'


class GlassDrawerTest(unittest.TestCase):
    def test_start_edge_direction_and_drawer_open_progress(self):
        nav_src = (JAVA / 'navigation/NavigationController.java').read_text()
        need_rtl = method(nav_src, 'private boolean needRtl (')
        set_open = method(nav_src, 'void setDrawerOpenFactor (')
        source = FIXTURE.replace('NEED_RTL_METHOD', need_rtl).replace('SET_DRAWER_FACTOR_METHOD', set_open)
        with tempfile.TemporaryDirectory(prefix='frogram-drawer-nav-') as directory:
            target = Path(directory) / 'DrawerNavRegression.java'
            target.write_text(source)
            compiled = subprocess.run([shutil.which('javac'), str(target)], capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stderr)
            result = subprocess.run([shutil.which('java'), '-cp', directory, target.stem], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)

    def test_account_switch_replaces_rebound_drawer(self):
        activity = (JAVA / 'MainActivity.java').read_text()
        switch = method(activity, 'public void onAccountSwitched (')
        with tempfile.TemporaryDirectory(prefix='frogram-account-switch-') as directory:
            target = Path(directory) / 'MainActivity.java'
            target.write_text(ACCOUNT_FIXTURE.replace('SWITCH_METHOD', switch))
            compiled = subprocess.run([shutil.which('javac'), str(target)], capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stderr)
            result = subprocess.run([shutil.which('java'), '-cp', directory, target.stem], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)

    def test_reopening_drawer_rebinds_header_helpers_after_account_switch(self):
        drawer = (JAVA / 'navigation/DrawerController.java').read_text()
        prepare = method(drawer, 'public void prepareForOpen (')
        with tempfile.TemporaryDirectory(prefix='frogram-drawer-rebind-') as directory:
            target = Path(directory) / 'DrawerOpenTest.java'
            target.write_text(REOPEN_FIXTURE.replace('PREPARE_METHOD', prepare))
            compiled = subprocess.run([shutil.which('javac'), str(target)], capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stderr)
            result = subprocess.run([shutil.which('java'), '-cp', directory, target.stem], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)

    def test_drawer_lifecycle_and_no_legacy_overlay_recursion(self):
        drawer_src = (JAVA / 'navigation/DrawerController.java').read_text()
        nav_src = (JAVA / 'navigation/NavigationController.java').read_text()
        stack_src = (JAVA / 'navigation/NavigationStack.java').read_text()
        proc_src = (JAVA / 'navigation/NavigationProcessor.java').read_text()
        header_src = (JAVA / 'navigation/HeaderView.java').read_text()

        # Constructor must stay safe before a Tdlib instance is attached to BaseActivity.
        self.assertIn('super(context, null);', method(drawer_src, 'public DrawerController ('))
        self.assertIn('return true;', method(drawer_src, 'protected boolean usesGlassPageHeader ('))
        self.assertIn('return true;', method(drawer_src, 'protected boolean usesSettingsCards ('))
        self.assertIn('return true;', method(drawer_src, 'public boolean usesStartEdgeNavigation ('))
        self.assertIn('return true;', method(drawer_src, 'public boolean preventDestroyOnPop ('))
        self.assertIn('return true;', method(drawer_src, 'public boolean removeFromStackAfterForwardTransition ('))
        self.assertIn('return 0;', method(drawer_src, 'protected int getFloatingButtonId ('))
        self.assertIn('resetScrollToTop();', method(drawer_src, 'public void prepareForOpen ('))

        # Closing via NavigationController.navigateBack must never recurse through hideContextualPopups().
        hide_popups = method(nav_src, 'final void hideContextualPopups (')
        self.assertNotIn('.close(', hide_popups)

        # Popping a persistent DrawerController must remove it without destroying it, and HeaderView must mirror RTL symmetrically.
        self.assertIn('!c.preventDestroyOnPop()', method(stack_src, 'public ViewController<?> destroy (int index)'))
        self.assertIn('!next.preventDestroyOnPop()', method(proc_src, 'public void setPrevAsCurrent ('))
        self.assertIn('forceRtlAnimation != Lang.rtl()', header_src)

        # Canceling a partial open swipe must pop DrawerController before clearing header preview so the menu button returns.
        finish_tx = method(nav_src, 'private void finishTransaction (')
        cancel_block = finish_tx.split('case FINISH_DRAWER_OPEN_CANCEL:')[1].split('break;')[0]
        self.assertLess(cancel_block.index('processor.cancelDrawerOpen()'), cancel_block.index('headerView.clearPreview()'))

        self.assertFalse((JAVA / 'navigation/DrawerHeaderView.java').exists())
        self.assertFalse((JAVA / 'navigation/DrawerContentView.java').exists())

    def test_account_switching_header_continuity_and_performance(self):
        drawer_src = (JAVA / 'navigation/DrawerController.java').read_text()
        stack_src = (JAVA / 'navigation/NavigationStack.java').read_text()
        main_activity_src = (JAVA / 'MainActivity.java').read_text()
        main_ctrl_src = (JAVA / 'ui/MainController.java').read_text()
        settings_ctrl_src = (JAVA / 'ui/SettingsController.java').read_text()
        transition_src = (JAVA / 'navigation/GlassNavigationTransition.java').read_text()
        complex_header_src = (JAVA / 'navigation/ComplexHeaderView.java').read_text()
        header_src = (JAVA / 'navigation/HeaderView.java').read_text()
        glass_src = (JAVA / 'widget/ChatGlassDrawable.java').read_text()
        cards_src = (JAVA / 'widget/SettingsCards.java').read_text()
        drawer_item_src = (JAVA / 'navigation/DrawerItemView.java').read_text()
        setting_view_src = (JAVA / 'component/base/SettingView.java').read_text()

        # Top drawer bar keeps only the Settings action (night mode toggle lives in the drawer card body).
        drawer_menu = method(drawer_src, 'public void fillMenuItems (')
        self.assertIn('R.id.menu_btn_settings', drawer_menu)
        self.assertNotIn('R.id.btn_night', drawer_menu)
        self.assertNotIn('R.id.btn_night', method(drawer_src, 'public void onMenuItemPressed ('))

        # Switching accounts must not close back onto the previous MainController or destroy the cached DrawerController.
        on_click = method(drawer_src, 'public void onClick (')
        account_case = on_click.split('viewId == R.id.account) {')[1].split('} else if')[0]
        self.assertNotIn('.close(', account_case)
        self.assertIn('updateAccountSelection()', account_case)
        self.assertIn('!c.preventDestroyOnPop()', method(stack_src, 'public void clear ('))
        self.assertIn('!c.preventDestroyOnPop()', method(stack_src, 'public void reset ('))
        self.assertIn('!current.removeFromStackAfterForwardTransition()', method(main_activity_src, 'public void onAccountSwitched ('))
        self.assertIn('headerCell.tdlib() != target', method(drawer_src, 'public void prepareForOpen ('))

        # Expandable accounts card aligns rows inside one card block and animates smoothly as an accordion.
        self.assertIn('setCounterEndOffset', setting_view_src)
        self.assertIn('GlassCounterColorSet', setting_view_src)
        self.assertIn('GlassCounterColorSet', drawer_item_src)
        self.assertIn('setCardDivider', drawer_item_src)
        self.assertIn('setAnimatingGroup', cards_src)
        self.assertIn('TYPE_DRAWER_ITEM_WITH_AVATAR', cards_src)
        self.assertIn('AccountsExpandAnimator', drawer_src)
        self.assertIn('accountsArrowModifier', drawer_src)
        self.assertIn('accountsArrowAnimator', drawer_src)
        self.assertIn('measureScrollFactor()', drawer_src)
        self.assertIn('applyScrollFactor(', drawer_src)
        self.assertNotIn('getOtherAccountsSummary', drawer_src)
        self.assertIn('TYPE_SETTING, R.id.btn_accounts', drawer_src)

        # Settings opens immediately without waiting on session RPC; Russian drawer accounts string uses Frogram fallback.
        self.assertIn('return false;', method(settings_ctrl_src, 'public boolean needAsynchronousAnimation ('))
        self.assertIn('setInitialSessions(sessionsInfo)', drawer_src)
        ru_strings = (ROOT / 'app/src/main/res/values-ru/frogram_strings.xml').read_text()
        self.assertIn('<string name="DrawerAccounts">Аккаунты</string>', ru_strings)
        lang_src = (JAVA / 'core/Lang.java').read_text()
        self.assertIn('R.string.DrawerAccounts', method(lang_src, 'private static @Nullable String getFrogramFallbackString ('))

        # Switching accounts keeps the outgoing drawer hero frozen and slides Drawer back to the start edge.
        nav_src = (JAVA / 'navigation/NavigationController.java').read_text()
        proc_src = (JAVA / 'navigation/NavigationProcessor.java').read_text()
        self.assertIn('headerCell.tdlib() != activeTdlib', method(drawer_src, 'private void updateHeader ('))
        self.assertIn('isFocused() && (navigationController == null || !navigationController.isAnimating())', method(drawer_src, 'private void updateButtonsColor ('))
        self.assertIn('stack.insertBack(controller)', method(proc_src, 'public void setControllerAnimated ('))
        self.assertIn('FINISH_NAVIGATION_REBASE', nav_src)
        self.assertIn('finishStartEdgeRebase', proc_src)

        # Drawer <-> Settings keeps the hero header steady while crossfading subtitle and right menu items.
        shared_account = method(transition_src, 'private static boolean keepsSharedAccountHeader (')
        self.assertIn('DrawerController', shared_account)
        self.assertIn('SettingsController', shared_account)
        self.assertIn('hasAvatarPhoto()', shared_account)
        self.assertIn('setSubtitleTransition', complex_header_src)
        self.assertIn('GlassNavigationMotion.outgoing(subtitleTransitionFactor)', complex_header_src)
        self.assertIn('GlassNavigationMotion.incoming(subtitleTransitionFactor)', complex_header_src)
        self.assertIn('setGlassNavigationAccountProgress', header_src)
        self.assertIn('LAYER_TYPE_HARDWARE', method(header_src, 'void setGlassNavigationActive (boolean active, boolean keepIdentity, boolean sharedAccount)'))

        # Avoid per-frame CPU backdrop blur while frozen in drawer navigation or occluded by an opaque expanded avatar.
        prep_contents = method(glass_src, 'private boolean prepareBackdropContents (')
        self.assertIn('navigationFrozen && !isAncestor(sourceView, host)', prep_contents)
        self.assertIn('isFloatingOpaqueCover()', method(drawer_src, 'protected boolean isHeaderBackgroundOccluded ('))
        self.assertIn('isFloatingOpaqueCover()', method(settings_ctrl_src, 'protected boolean isHeaderBackgroundOccluded ('))
        self.assertIn('drawer.preload(', method(main_ctrl_src, 'public void onFocus ('))


FIXTURE = '''public class DrawerNavRegression {
  static void check(boolean value, String message) {
    if (!value) throw new AssertionError(message);
  }
  static class Lang {
    static boolean mirror;
    static boolean rtl() { return mirror; }
  }
  static class MathUtils {
    static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }
  }
  static class GlassTransition {
    float progress = -1f;
    boolean isActive() { return true; }
    void setProgress(float p) { progress = p; }
  }
  boolean forceRtlAnimation;
  boolean isAnimating = true;
  boolean previewingForwardDrawer = true;
  boolean translatingForward = true;
  float translationFactor = 1f;
  float lastLeftX, lastRightX;
  int currentWidth = 1080;
  float currentPrevWidth = -(1080f / 3.5f);
  GlassTransition glassTransition = new GlassTransition();

  NEED_RTL_METHOD
  SET_DRAWER_FACTOR_METHOD

  void setFactor(float factor) {
    translationFactor = MathUtils.clamp(factor);
    glassTransition.setProgress(translatingForward ? 1f - translationFactor : translationFactor);
    float px = currentWidth * translationFactor;
    float px2 = (1f - translationFactor) * currentPrevWidth;
    if (needRtl()) {
      lastRightX = -px;
      lastLeftX = -px2;
    } else {
      lastRightX = px;
      lastLeftX = px2;
    }
  }

  public static void main(String[] args) {
    for (boolean rtl : new boolean[] {false, true}) {
      Lang.mirror = rtl;
      DrawerNavRegression nav = new DrawerNavRegression();
      // Start-edge drawer always enables forceRtl relative to locale direction.
      nav.forceRtlAnimation = true;
      check(nav.needRtl() == !rtl, "start-edge drawer direction wrong for rtl=" + rtl);

      float prevOpen = 0f;
      for (int step = 0; step <= 20; step++) {
        float open = step / 20f;
        nav.setDrawerOpenFactor(open);
        check(Math.abs(nav.glassTransition.progress - open) < 1e-5f, "glass progress diverged");
        check(Math.abs(nav.translationFactor - (1f - open)) < 1e-5f, "translationFactor diverged");
        if (step == 0) {
          check(Math.abs(nav.lastRightX - (rtl ? 1080f : -1080f)) < 0.5f, "closed drawer not off start edge");
          check(Math.abs(nav.lastLeftX) < 0.5f, "main screen shifted while drawer closed");
        } else if (step == 20) {
          check(Math.abs(nav.lastRightX) < 0.5f, "open drawer not centered");
          check((rtl ? nav.lastLeftX < -200f : nav.lastLeftX > 200f), "main screen did not parallax off opposite edge");
        }
        check(open >= prevOpen, "monotonicity check");
        prevOpen = open;
      }

      // Standard forward/back navigation keeps locale edge behavior.
      nav.forceRtlAnimation = false;
      check(nav.needRtl() == rtl, "standard navigation direction broken for rtl=" + rtl);
    }
  }
}
'''



ACCOUNT_FIXTURE = r'''class MainActivity {
  @interface AccountSwitchReason {}
  static class TdApi { static class User {} }
  static class TdlibManager {
    static final int SWITCH_REASON_CHAT_OPEN=1, SWITCH_REASON_CHAT_FOCUS=2,
      SWITCH_REASON_EXISTING_NUMBER=3, SWITCH_REASON_NAVIGATION=4,
      SWITCH_REASON_UNAUTHORIZED=5, SWITCH_REASON_USER_CLICK=6;
  }
  static class Tdlib {
    final int id; Tdlib(int id){this.id=id;} int id(){return id;}
    Tdlib ui(){return this;} void checkDeadlocks(Runnable task){task.run();}
    void post(CancellableRunnable task){if(!task.canceled)task.act();}
  }
  static class TdlibAccount {
    final int id; final Tdlib tdlib;
    TdlibAccount(int id){this.id=id;this.tdlib=new Tdlib(id);} Tdlib tdlib(){return tdlib;}
  }
  static class ViewController<T> {
    final Tdlib tdlib; boolean reusable;
    ViewController(Tdlib t){tdlib=t;} Tdlib tdlib(){return tdlib;}
    boolean removeFromStackAfterForwardTransition(){return reusable;}
  }
  static class MainController extends ViewController<Void> {
    MainController(MainActivity activity,Tdlib t){super(t);}
  }
  static abstract class CancellableRunnable {
    boolean canceled; void cancel(){canceled=true;} public abstract void act();
  }
  static class Navigation {
    ViewController<?> current; int replacements; boolean destroyed;
    ViewController<?> getCurrentStackItem(){return current;}
    boolean isDestroyed(){return destroyed;} boolean isEmpty(){return current==null;}
    void setController(MainController c){current=c;replacements++;}
    void setControllerAnimated(MainController c,boolean a,boolean b){setController(c);}
  }
  TdlibAccount account=new TdlibAccount(0);
  CancellableRunnable lastAccountSwitchTask;
  final Navigation navigation=new Navigation();
  void updateCounter(){} void setTdlib(Tdlib tdlib){} void destroyMessageControllers(int id){}
  SWITCH_METHOD
  static void check(boolean value){if(!value)throw new AssertionError();}
  public static void main(String[] args){
    MainActivity activity=new MainActivity();
    for(int id:new int[]{1,0,1,0}){
      TdlibAccount next=new TdlibAccount(id);
      // BaseActivity has already rebound the persistent drawer to next.tdlib.
      ViewController<?> drawer=new ViewController<Void>(next.tdlib());drawer.reusable=true;
      activity.navigation.current=drawer;
      int count=activity.navigation.replacements;
      activity.onAccountSwitched(next,null,TdlibManager.SWITCH_REASON_USER_CLICK,activity.account);
      check(activity.navigation.replacements==count+1);
      check(activity.navigation.current instanceof MainController);
      check(activity.navigation.current.tdlib().id()==id&&activity.account.id==id);
    }
    TdlibAccount next=new TdlibAccount(2);
    activity.navigation.current=new MainController(activity,next.tdlib());
    int count=activity.navigation.replacements;
    activity.onAccountSwitched(next,null,TdlibManager.SWITCH_REASON_NAVIGATION,activity.account);
    check(activity.navigation.replacements==count);
    activity.navigation.current=new ViewController<Void>(next.tdlib());
    activity.onAccountSwitched(new TdlibAccount(3),null,TdlibManager.SWITCH_REASON_CHAT_FOCUS,activity.account);
    check(activity.navigation.replacements==count);
  }
}
'''


REOPEN_FIXTURE = r'''class DrawerOpenTest {
  @interface Nullable {}
  static class Tdlib {}
  static class Header {
    final Tdlib owner;Header(Tdlib t){owner=t;}Tdlib tdlib(){return owner;}
  }
  static class Content {
    boolean top=true;int resets;
    boolean isAtTop(){return top;}void resetScrollToTop(){top=true;resets++;}
  }
  static class Context {
    Tdlib owner;boolean hasTdlib(){return owner!=null;}Tdlib currentTdlib(){return owner;}
  }
  final Context context=new Context();
  Tdlib tdlib,lastTdlib;
  Header headerCell;Content contentView=new Content();int rebuilds,updates;
  Context context(){return context;}
  void rebuildHeaderCell(Context ctx,Tdlib owner){headerCell=new Header(owner);rebuilds++;}
  void updateHeader(boolean force){updates++;}
  void onCurrentTdlibChanged(Tdlib t){throw new AssertionError("Controller already rebound before reopening");}
  void checkSettingsClickBait(){}void fetchSessions(boolean force){}void getValue(){}
  boolean areMenuItemsUpToDate(){return true;}void rebuildMenuItems(){}void updateButtonsColor(){}
  PREPARE_METHOD
  static void check(boolean value){if(!value)throw new AssertionError();}
  public static void main(String[] args){
    DrawerOpenTest drawer=new DrawerOpenTest();Tdlib old=new Tdlib(),next=new Tdlib();
    drawer.headerCell=new Header(old);drawer.tdlib=drawer.lastTdlib=drawer.context.owner=next;
    drawer.prepareForOpen(next);
    check(drawer.rebuilds==1&&drawer.headerCell.tdlib()==next&&drawer.contentView.resets==0);
    drawer.prepareForOpen(null);check(drawer.rebuilds==1&&drawer.updates==1);
    drawer.contentView.top=false;drawer.prepareForOpen(next);
    check(drawer.rebuilds==1&&drawer.contentView.resets==1);
  }
}
'''

if __name__ == '__main__':
    unittest.main()
