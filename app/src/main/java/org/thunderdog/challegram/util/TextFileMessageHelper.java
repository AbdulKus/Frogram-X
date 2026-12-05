package org.thunderdog.challegram.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

/** Eligibility rules and UTF-8 cache storage for sending long composer drafts as message.txt. */
public final class TextFileMessageHelper {
  public static final int LINE_THRESHOLD = 10;
  public static final String FILE_NAME = "message.txt";
  public static final String CACHE_SUBDIR = "text_message_files";
  public static final long TEMP_FILE_MAX_AGE_MS = 24L * 60L * 60L * 1000L;

  private static final AtomicInteger SEQUENCE = new AtomicInteger();

  private TextFileMessageHelper () { }

  public static int countExplicitLines (@Nullable CharSequence text) {
    if (text == null || text.length() == 0) {
      return 0;
    }
    int lines = 1;
    final int length = text.length();
    for (int i = 0; i < length; i++) {
      char c = text.charAt(i);
      if (c == '\r') {
        lines++;
        if (i + 1 < length && text.charAt(i + 1) == '\n') {
          i++;
        }
      } else if (c == '\n') {
        lines++;
      }
    }
    return lines;
  }

  public static int resolveLineCount (int layoutLineCount, @Nullable CharSequence text) {
    return layoutLineCount > 0 ? layoutLineCount : countExplicitLines(text);
  }

  public static boolean shouldOfferSendAsFile (
    int lineCount,
    boolean hasText,
    boolean isEditing,
    boolean hasAttachedFiles,
    boolean inSearchMode,
    boolean inSelectMode,
    boolean inInlineMode,
    boolean actionShowing,
    boolean inPreviewMode
  ) {
    return hasText
      && lineCount > LINE_THRESHOLD
      && !isEditing
      && !hasAttachedFiles
      && !inSearchMode
      && !inSelectMode
      && !inInlineMode
      && !actionShowing
      && !inPreviewMode;
  }

  @NonNull
  public static File writeTempMessageFile (@NonNull File cacheDir, @NonNull String text) throws IOException {
    return writeTempMessageFile(cacheDir, text, System.currentTimeMillis());
  }

  @NonNull
  public static File writeTempMessageFile (@NonNull File cacheDir, @NonNull String text, long nowMs) throws IOException {
    File root = new File(cacheDir, CACHE_SUBDIR);
    cleanupStaleDirectories(root, nowMs - TEMP_FILE_MAX_AGE_MS);
    if (!root.exists() && !root.mkdirs() && !root.isDirectory()) {
      throw new IOException("Cannot create cache directory: " + root.getAbsolutePath());
    }
    File entryDir = new File(root, nowMs + "_" + SEQUENCE.incrementAndGet());
    if (!entryDir.exists() && !entryDir.mkdirs() && !entryDir.isDirectory()) {
      throw new IOException("Cannot create message directory: " + entryDir.getAbsolutePath());
    }
    File target = new File(entryDir, FILE_NAME);
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    try (FileOutputStream out = new FileOutputStream(target)) {
      out.write(bytes);
      out.flush();
    }
    return target;
  }

  public static void cleanupStaleDirectories (@NonNull File root, long cutoffMs) {
    File[] children = root.listFiles();
    if (children == null) {
      return;
    }
    for (File child : children) {
      if (child.lastModified() <= cutoffMs) {
        deleteRecursively(child);
      }
    }
  }

  private static void deleteRecursively (@NonNull File file) {
    File[] children = file.listFiles();
    if (children != null) {
      for (File child : children) {
        deleteRecursively(child);
      }
    }
    //noinspection ResultOfMethodCallIgnored
    file.delete();
  }
}
