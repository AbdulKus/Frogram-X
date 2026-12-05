"""Long-text composer toggle (>10 lines -> message.txt) must preserve Glass geometry and UTF-8 file export."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[2]
HELPER = ROOT / 'app/src/main/java/org/thunderdog/challegram/util/TextFileMessageHelper.java'
MESSAGES = ROOT / 'app/src/main/java/org/thunderdog/challegram/ui/MessagesController.java'
INPUT_VIEW = ROOT / 'app/src/main/java/org/thunderdog/challegram/component/chat/InputView.java'
BUTTON = ROOT / 'app/src/main/java/org/thunderdog/challegram/widget/SendAsFileButton.java'
DRAWABLE = ROOT / 'app/src/main/res/drawable/frogram_file_plus_26.xml'


def strip_androidx_annotations(source: str) -> str:
    return '\n'.join(
        line for line in source.splitlines()
        if 'androidx.annotation.' not in line and not line.strip() in ('@NonNull', '@Nullable')
    ).replace('@NonNull ', '').replace('@Nullable ', '')


class ComposerSendAsFileTest(unittest.TestCase):
    def test_helper_threshold_and_utf8_file_export(self):
        helper_src = strip_androidx_annotations(HELPER.read_text()).replace(
            'package org.thunderdog.challegram.util;',
            ''
        )
        with tempfile.TemporaryDirectory(prefix='frogram-text-file-') as directory:
            root = Path(directory)
            (root / 'TextFileMessageHelper.java').write_text(helper_src)
            runner = root / 'Runner.java'
            runner.write_text(RUNNER_JAVA)
            compile_result = subprocess.run(
                [shutil.which('javac'), str(root / 'TextFileMessageHelper.java'), str(runner)],
                capture_output=True, text=True
            )
            self.assertEqual(compile_result.returncode, 0, compile_result.stderr)
            run_result = subprocess.run(
                [shutil.which('java'), '-cp', directory, 'Runner', directory],
                capture_output=True, text=True
            )
            self.assertEqual(run_result.returncode, 0, run_result.stderr)

    def test_composer_wiring_glass_scene_and_assets(self):
        messages_src = MESSAGES.read_text()
        self.assertIn('.bottom(emojiButton).bottom(sendAsFileButton)', messages_src)
        self.assertIn('child == emojiButton || child == sendAsFileButton', messages_src)
        self.assertIn('sendAsFileButton.setTranslationY(Math.max(minTop, y - Screen.dp(49f)))', messages_src)
        self.assertIn('else if (isSendAsFileActive()) {\n      sendTextAsFile(sendOptions);', messages_src)
        self.assertIn('canSendWithoutMarkdown && !isSendAsFileActive()', messages_src)
        send_file = messages_src.split('private void sendTextAsFile (', 1)[1].split('public void sendText (', 1)[0]
        self.assertIn('inputView.getText().toString()', send_file)
        self.assertNotIn('getOutputText(', send_file)
        self.assertIn('if (sendAsFileButton != null) sendAsFileButton.onThemeColorsChanged()', messages_src)

        input_src = INPUT_VIEW.read_text()
        self.assertIn('controller.send(sendOptions, true)', input_src)
        self.assertIn('controller.updateSendAsFileState(true)', input_src)

        button_src = BUTTON.read_text()
        self.assertIn('GlassRippleDrawable', button_src)
        self.assertIn('GlassStyle.CONTROL_SIZE_DP', button_src)
        self.assertIn('ColorId.glassActive', button_src)
        self.assertIn('MessagesController.getGlassIconColorId()', button_src)

        self.assertTrue(DRAWABLE.is_file())
        tree = ET.parse(DRAWABLE)
        self.assertEqual(tree.getroot().tag, 'vector')


RUNNER_JAVA = '''
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class Runner {
  static void check(boolean cond, String msg) {
    if (!cond) throw new AssertionError(msg);
  }

  public static void main(String[] args) throws Exception {
    File cacheDir = new File(args[0], "cache");

    // Threshold: strictly more than 10 lines
    check(TextFileMessageHelper.LINE_THRESHOLD == 10, "threshold must stay 10");
    check("message.txt".equals(TextFileMessageHelper.FILE_NAME), "filename must be message.txt");

    check(TextFileMessageHelper.countExplicitLines(null) == 0, "null lines");
    check(TextFileMessageHelper.countExplicitLines("") == 0, "empty lines");
    check(TextFileMessageHelper.countExplicitLines("one") == 1, "single line");
    check(TextFileMessageHelper.countExplicitLines("1\\n2\\n3\\n4\\n5\\n6\\n7\\n8\\n9\\n10") == 10, "10 lines");
    check(TextFileMessageHelper.countExplicitLines("1\\r\\n2\\r\\n3\\r\\n4\\r\\n5\\r\\n6\\r\\n7\\r\\n8\\r\\n9\\r\\n10\\r\\n11") == 11, "11 CRLF lines");

    // Layout line count overrides unsplit text (e.g. wrapped paragraph > 10 visual lines)
    check(TextFileMessageHelper.resolveLineCount(12, "wrapped long line") == 12, "layout count preferred");
    check(TextFileMessageHelper.resolveLineCount(0, "a\\nb\\nc") == 3, "fallback to explicit lines");

    // Eligibility gates
    check(!TextFileMessageHelper.shouldOfferSendAsFile(10, true, false, false, false, false, false, false, false), "10 lines must not show");
    check(TextFileMessageHelper.shouldOfferSendAsFile(11, true, false, false, false, false, false, false, false), "11 lines must show");
    check(!TextFileMessageHelper.shouldOfferSendAsFile(15, false, false, false, false, false, false, false, false), "empty text blocked");
    check(!TextFileMessageHelper.shouldOfferSendAsFile(15, true, true, false, false, false, false, false, false), "edit mode blocked");
    check(!TextFileMessageHelper.shouldOfferSendAsFile(15, true, false, true, false, false, false, false, false), "attached files blocked");
    check(!TextFileMessageHelper.shouldOfferSendAsFile(15, true, false, false, true, false, false, false, false), "search mode blocked");
    check(!TextFileMessageHelper.shouldOfferSendAsFile(15, true, false, false, false, true, false, false, false), "select mode blocked");
    check(!TextFileMessageHelper.shouldOfferSendAsFile(15, true, false, false, false, false, true, false, false), "inline mode blocked");
    check(!TextFileMessageHelper.shouldOfferSendAsFile(15, true, false, false, false, false, false, true, false), "action bar blocked");
    check(!TextFileMessageHelper.shouldOfferSendAsFile(15, true, false, false, false, false, false, false, true), "preview mode blocked");

    // Temp message.txt export > 4096 chars + UTF-8 + stale cleanup
    StringBuilder large = new StringBuilder();
    for (int i = 1; i <= 300; i++) {
      large.append("Line ").append(i).append(": Привет мир 🌍\\n");
    }
    String expected = large.toString();
    check(expected.length() > 4096, "payload must exceed 4096 chars");

    File staleDir = new File(new File(cacheDir, TextFileMessageHelper.CACHE_SUBDIR), "stale");
    check(staleDir.mkdirs(), "create stale dir");
    File staleFile = new File(staleDir, "message.txt");
    Files.write(staleFile.toPath(), "old".getBytes(StandardCharsets.UTF_8));
    long now = 2_000_000_000L;
    staleDir.setLastModified(now - TextFileMessageHelper.TEMP_FILE_MAX_AGE_MS - 1000L);

    File first = TextFileMessageHelper.writeTempMessageFile(cacheDir, expected, now);
    File second = TextFileMessageHelper.writeTempMessageFile(cacheDir, expected + "2", now + 10);
    check(!staleDir.exists(), "stale cache dir should be pruned");
    check("message.txt".equals(first.getName()) && "message.txt".equals(second.getName()), "exact message.txt filename");
    check(!first.getParentFile().equals(second.getParentFile()), "unique dir per file prevents collisions");
    String actual = new String(Files.readAllBytes(first.toPath()), StandardCharsets.UTF_8);
    check(expected.equals(actual), "UTF-8 payload mismatch");
  }
}
'''
