"""Regression tests for SettingsCards top clearance/collapse stability, divider symmetry,
profile header spacing, navigation transition flicker guards, and background call lifecycle safety."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from test_pinned_previews import method

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'app/src/main/java/org/thunderdog/challegram'
MANIFEST = ROOT / 'app/src/main/AndroidManifest.xml'


class GlassPolishAndCallsTest(unittest.TestCase):
    def test_settings_cards_leading_spacers_and_cached_offsets(self):
        cards_src = (JAVA / 'widget/SettingsCards.java').read_text()
        self.assertIn('cachedOffsets', cards_src)
        self.assertIn('RecyclerView.NO_POSITION', cards_src)
        self.assertIn('isCollapsibleTopSpacer', cards_src)
        self.assertIn('isLeadingItemOrSpacer', cards_src)

        is_spacer = method(cards_src, 'private static boolean isCollapsibleTopSpacer (')
        is_leading = method(cards_src, 'private static boolean isLeadingItemOrSpacer (')
        source = CARDS_FIXTURE.replace('IS_SPACER', is_spacer).replace('IS_LEADING', is_leading)
        with tempfile.TemporaryDirectory(prefix='frogram-cards-spacer-') as temp:
            target = Path(temp) / 'CardsSpacerRegression.java'
            target.write_text(source)
            compiled = subprocess.run([shutil.which('javac'), str(target)], capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stderr)
            res = subprocess.run([shutil.which('java'), '-cp', temp, 'CardsSpacerRegression'], capture_output=True, text=True)
            self.assertEqual(res.returncode, 0, res.stderr)

    def test_drawer_accordion_optimizations_and_no_leading_shadow(self):
        drawer_src = (JAVA / 'navigation/DrawerController.java').read_text()
        custom_rv_src = (JAVA / 'v/CustomRecyclerView.java').read_text()

        self.assertIn('drawChildUnclipped', custom_rv_src)
        self.assertIn('drawChildUnclipped', method(drawer_src, 'public boolean drawChild ('))
        self.assertIn('skipHeaderBackdropDuringAccordion', method(drawer_src, 'protected void onGlassPageContentInvalidated ('))
        self.assertIn('suppressAccountsRowAnimations', method(drawer_src, 'public void setShowAccounts ('))
        self.assertIn('enableHardwareLayer', method(drawer_src, 'public void runPendingAnimations ('))
        self.assertIn('restoreHardwareLayer', method(drawer_src, 'private void finishActiveAnimations ('))
        build_menu = method(drawer_src, 'private ArrayList<ListItem> buildMenuItems (')
        before_accounts = build_menu.split('R.id.btn_accounts')[0]
        self.assertNotIn('TYPE_SHADOW_TOP', before_accounts)

    def test_dividers_are_symmetrically_centered(self):
        drawer_item_src = (JAVA / 'navigation/DrawerItemView.java').read_text()
        chats_src = (JAVA / 'ui/ChatsController.java').read_text()
        drawer_draw = method(drawer_item_src, 'public void onDraw (')
        chats_draw = method(chats_src, 'public void onDraw (@NonNull Canvas c, RecyclerView parent')
        self.assertIn('(Screen.dp(64f) + Screen.dp(20f)) / 2', drawer_draw)
        self.assertIn('Screen.dp(72f) / 2', chats_draw)

    def test_top_clearance_matches_settings_18dp(self):
        edit_base_src = (JAVA / 'ui/EditBaseController.java').read_text()
        settings_page_src = (JAVA / 'ui/SettingsPageController.java').read_text()
        adapter_src = (JAVA / 'ui/SettingsAdapter.java').read_text()
        self.assertIn('PAGE_CLEARANCE_DP', edit_base_src)
        self.assertNotIn('Screen.dp(20f)', method(edit_base_src, 'protected View onCreateView ('))
        self.assertNotIn('+ Screen.dp(12f)', settings_page_src)
        self.assertIn('cardTopClearance', adapter_src)

    def test_profile_header_more_spacing_and_midpoint_touch_routing(self):
        profile_src = (JAVA / 'ui/ProfileController.java').read_text()
        fill_menu = method(profile_src, 'public void fillMenuItems (')
        calc_width = method(profile_src, 'private int calculateMenuWidth (')
        self.assertIn('setMarginStart(-Screen.dp(8f))', fill_menu)
        self.assertIn('findNearestOverlappingChild', fill_menu)
        self.assertIn('-Screen.dp(8f)', calc_width)

    def test_navigation_transition_avoids_occlusion_and_backing_flicker(self):
        transition_src = (JAVA / 'navigation/GlassNavigationTransition.java').read_text()
        nav_src = (JAVA / 'navigation/NavigationController.java').read_text()
        vc_src = (JAVA / 'navigation/ViewController.java').read_text()
        glass_src = (JAVA / 'widget/ChatGlassDrawable.java').read_text()

        self.assertIn('isHeaderBackgroundOccludedForTransition', vc_src)
        self.assertIn('hasSample', glass_src)
        self.assertIn('page instanceof org.thunderdog.challegram.navigation.GlassPageContent', method(transition_src, 'private void drawHeaderBacking ('))
        self.assertIn('!from.glass.hasSample() || !to.glass.hasSample()', method(transition_src, 'public boolean onPreDraw ('))
        on_draw = method(transition_src, 'protected void onDraw (')
        self.assertIn('isHeaderBackgroundOccludedForTransition()', on_draw)
        self.assertIn('chromeAlpha', on_draw)

        on_done = method(nav_src, 'private void animateNavigateImpl (')
        rebase_branch = on_done.split('if (rebase != 0) {')[1].split('} else {')[0]
        self.assertLess(rebase_branch.index('headerView.applyPreview(controller)'), rebase_branch.index('glassTransition.finish()'))
        normal_branch = on_done.split('if (rebase != 0) {')[1].split('} else {')[1].split('processor.setNextAsCurrent();')[0]
        self.assertLess(normal_branch.index('headerView.applyPreview(getStack().getCurrent())'), normal_branch.index('glassTransition.finish()'))
        finish_tx = method(nav_src, 'private void finishTransaction (')
        nav_case = finish_tx.split('case FINISH_NAVIGATION:')[1].split('break;')[0]
        self.assertLess(nav_case.index('headerView.applyPreview(current)'), nav_case.index('glassTransition.finish()'))

    def test_background_and_lockscreen_call_safety(self):
        manifest = MANIFEST.read_text()
        u_src = (JAVA / 'U.java').read_text()
        ui_src = (JAVA / 'tool/UI.java').read_text()
        call_mgr_src = (JAVA / 'telegram/CallManager.java').read_text()
        call_svc_src = (JAVA / 'service/TGCallService.java').read_text()
        tgcalls_src = (JAVA / 'voip/TgCallsController.java').read_text()
        voip_src = (JAVA / 'voip/VoIPController.java').read_text()

        self.assertIn('android.permission.USE_FULL_SCREEN_INTENT', manifest)
        start_fg = method(u_src, 'public static void startForeground (Service service, int notificationId, Notification notification, boolean useCamera)')
        self.assertIn('startForegroundWithFallback', start_fg)
        self.assertLess(start_fg.index('ID_INCOMING_CALL_NOTIFICATION'), start_fg.index('FOREGROUND_SERVICE_TYPE_MICROPHONE'))
        self.assertIn('PERMISSION_GRANTED', start_fg)

        ui_start_svc = method(ui_src, 'public static boolean startService (')
        self.assertIn('PERMISSION_GRANTED', ui_start_svc)
        self.assertIn('getUiState() == State.RESUMED', ui_start_svc)

        set_call = method(call_mgr_src, 'private void setCurrentCall (')
        self.assertIn('EXTRA_STARTED_IN_FOREGROUND', set_call)
        self.assertIn('UI.getUiState() != UI.State.RESUMED', method(call_mgr_src, 'private void showNeedMicAlert ('))
        self.assertIn('UI.getUiState() != UI.State.RESUMED', method(call_mgr_src, 'private boolean checkConnection ('))

        on_start = method(call_svc_src, 'public int onStartCommand (')
        self.assertIn('ensureForegroundPlaceholderIfNeeded()', on_start)
        self.assertNotIn('throw new IllegalStateException()', on_start)
        self.assertNotIn('FLAG_ONE_SHOT', method(call_svc_src, 'private boolean showIncomingNotification ('))
        self.assertIn('updateVideoForegroundType()', method(call_svc_src, 'public void onUiStateChanged ('))
        self.assertIn('cpuWakelock.isHeld()', method(call_svc_src, 'private void releaseAudioFocus ('))
        self.assertIn('try { ringtonePlayer.stop(); }', method(call_svc_src, 'private void stopRinging ('))

        self.assertNotIn('throw new IllegalStateException', method(tgcalls_src, 'public void performDestroy ('))
        self.assertNotIn('ensureNativeInstance()', method(voip_src, 'public void release ('))


CARDS_FIXTURE = '''public class CardsSpacerRegression {
  static class ListItem {
    static final int TYPE_EMPTY_OFFSET = 0;
    static final int TYPE_SETTING = 1;
    static final int TYPE_SHADOW_TOP = 2;
    static final int TYPE_SHADOW_BOTTOM = 3;
    static final int TYPE_EMPTY_OFFSET_SMALL = 14;
    static final int TYPE_EMPTY_OFFSET_NO_HEAD = 36;
    static final int TYPE_DRAWER_EMPTY = 42;
  }
  static class SettingsAdapter {
    final int[] types;
    SettingsAdapter(int... types) { this.types = types; }
    int getItemCount() { return types.length; }
    int getItemViewType(int pos) { return types[pos]; }
  }
  IS_SPACER
  IS_LEADING
  static void check(boolean v, String m) { if (!v) throw new AssertionError(m); }
  public static void main(String[] args) {
    SettingsAdapter drawerLike = new SettingsAdapter(ListItem.TYPE_EMPTY_OFFSET, ListItem.TYPE_SHADOW_TOP, ListItem.TYPE_SETTING, ListItem.TYPE_SHADOW_BOTTOM, ListItem.TYPE_SHADOW_TOP, ListItem.TYPE_SETTING);
    check(!isLeadingItemOrSpacer(drawerLike, 0, true), "TYPE_EMPTY_OFFSET itself must never collapse");
    check(isLeadingItemOrSpacer(drawerLike, 1, true), "leading shadow top after TYPE_EMPTY_OFFSET must collapse");
    check(isLeadingItemOrSpacer(drawerLike, 2, false), "row after leading spacer is first real item");
    check(!isLeadingItemOrSpacer(drawerLike, 5, false), "later row is not leading item");
    check(!isLeadingItemOrSpacer(drawerLike, 3, true), "inter-card shadow bottom must NOT collapse");
    check(!isLeadingItemOrSpacer(drawerLike, 4, true), "inter-card shadow top must NOT collapse");

    SettingsAdapter paddedStart = new SettingsAdapter(ListItem.TYPE_EMPTY_OFFSET_SMALL, ListItem.TYPE_EMPTY_OFFSET_NO_HEAD, ListItem.TYPE_SETTING);
    check(isLeadingItemOrSpacer(paddedStart, 0, true), "leading small offset must collapse");
    check(isLeadingItemOrSpacer(paddedStart, 1, true), "leading no-head offset must collapse");
    check(!isLeadingItemOrSpacer(paddedStart, 2, true), "row is not spacer");
  }
}
'''

if __name__ == '__main__':
    unittest.main()
