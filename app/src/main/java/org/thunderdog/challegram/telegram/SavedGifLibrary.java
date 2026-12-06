package org.thunderdog.challegram.telegram;

import android.content.ContentValues;
import android.content.ContentResolver;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.util.JsonReader;
import android.util.JsonWriter;
import android.widget.Toast;

import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.tool.UI;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import tgx.td.Td;

/** Account-local additions to Telegram's saved animations. Stable IDs, not TDLib session file IDs, go on disk. */
public final class SavedGifLibrary {
  public static final String BACKUP_TAG = "#frogram_gif_backup";
  private static final String BACKUP_FILE_PREFIX = "Frogram-gifs-";
  private static final String BACKUP_FILE_LEGACY_PREFIX = "Frogram-saved-gifs";
  private static final int MAX_NOTE_PART_BYTES = 4 * 1024 * 1024;
  private static final long NOTE_BACKUP_DEBOUNCE_MS = 4000L;
  private static final ExecutorService IO = Executors.newSingleThreadExecutor();
  private static SQLiteOpenHelper helper;
  private static final int DATABASE_VERSION = 2;
  private static final int ARCHIVE_VERSION = 1;
  private static final int MAX_ARCHIVE_CHARS = 32 * 1024 * 1024;
  private static final int MAX_FIELD_LENGTH = 4096;
  private static final java.util.regex.Pattern FILE_ID = java.util.regex.Pattern.compile("[A-Za-z0-9_=-]+");
  private final Tdlib tdlib;
  private final ArrayDeque<Runnable> changes = new ArrayDeque<>();
  private boolean archiveQueued, archiveDirty;
  private boolean noteBackupInFlight, noteBackupDirty, noteBackupToastPending;
  private Runnable scheduledNoteBackup;

  private enum WriteMode { SAVE, IMPORT, ARCHIVE, ENABLE_ARCHIVE }

  SavedGifLibrary (Tdlib tdlib) { this.tdlib = tdlib; }

  private record Entry(String unique, String remote, String mime, String name, int width, int height, int duration) {
    static Entry from (TdApi.Animation animation) {
      if (animation == null || animation.animation == null || animation.animation.remote == null) return null;
      TdApi.RemoteFile remote = animation.animation.remote;
      if (!validId(remote.uniqueId) || !validId(remote.id)) return null;
      return new Entry(remote.uniqueId, remote.id, animation.mimeType, animation.fileName,
        animation.width, animation.height, animation.duration);
    }

    TdApi.Animation toAnimation (TdApi.File file) {
      return new TdApi.Animation(duration, width, height, name, mime, false, null, null, file);
    }
  }

  private static boolean validId (String value) {
    return value != null && !value.isEmpty() && value.length() <= MAX_FIELD_LENGTH && FILE_ID.matcher(value).matches();
  }

  private static SQLiteDatabase database () {
    if (helper == null) {
      helper = new SQLiteOpenHelper(UI.getAppContext(), "saved-gifs.db", null, DATABASE_VERSION) {
        @Override public void onCreate (SQLiteDatabase db) {
          db.execSQL("CREATE TABLE gifs (account INTEGER NOT NULL, uid TEXT NOT NULL, remote TEXT NOT NULL, mime TEXT NOT NULL, name TEXT NOT NULL, width INTEGER NOT NULL, height INTEGER NOT NULL, duration INTEGER NOT NULL, PRIMARY KEY(account,uid))");
          db.execSQL("CREATE TABLE gif_archive_accounts (account INTEGER PRIMARY KEY)");
          db.execSQL("CREATE TABLE gif_note_backup (account INTEGER PRIMARY KEY, last_hash TEXT NOT NULL, last_count INTEGER NOT NULL, last_saved_at INTEGER NOT NULL)");
        }
        @Override public void onUpgrade (SQLiteDatabase db, int oldVersion, int newVersion) {
          if (oldVersion < 2) {
            db.execSQL("CREATE TABLE IF NOT EXISTS gif_note_backup (account INTEGER PRIMARY KEY, last_hash TEXT NOT NULL, last_count INTEGER NOT NULL, last_saved_at INTEGER NOT NULL)");
          }
        }
      };
    }
    return helper.getWritableDatabase();
  }

  private long user () { return tdlib.myUserId(true); }
  private boolean isCurrent (long account) { return account != 0 && tdlib.isAuthorized() && user() == account; }

  private static List<Entry> read (long account) {
    List<Entry> entries = new ArrayList<>();
    try (Cursor cursor = database().rawQuery("SELECT uid, remote, mime, name, width, height, duration FROM gifs WHERE account=? ORDER BY rowid DESC",
        new String[] {Long.toString(account)})) {
      while (cursor.moveToNext()) {
        entries.add(new Entry(cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getString(3),
          cursor.getInt(4), cursor.getInt(5), cursor.getInt(6)));
      }
    }
    return entries;
  }

  private static int put (long account, List<Entry> entries, WriteMode mode) {
    SQLiteDatabase db = database();
    int added = 0;
    db.beginTransaction();
    try {
      for (int index = entries.size() - 1; index >= 0; index--) {
        Entry entry = entries.get(index);
        ContentValues values = new ContentValues();
        values.put("account", account);
        values.put("uid", entry.unique());
        values.put("remote", entry.remote());
        values.put("mime", entry.mime());
        values.put("name", entry.name());
        values.put("width", entry.width());
        values.put("height", entry.height());
        values.put("duration", entry.duration());
        if (db.insertWithOnConflict("gifs", null, values, mode == WriteMode.SAVE ? SQLiteDatabase.CONFLICT_REPLACE : SQLiteDatabase.CONFLICT_IGNORE) != -1) {
          added++;
        } else if (mode == WriteMode.ARCHIVE || mode == WriteMode.ENABLE_ARCHIVE) {
          db.update("gifs", values, "account=? AND uid=? AND remote<>?",
            new String[] {Long.toString(account), entry.unique(), entry.remote()});
        }
      }
      if (mode == WriteMode.ENABLE_ARCHIVE) {
        db.execSQL("INSERT OR IGNORE INTO gif_archive_accounts(account) VALUES (?)", new Object[] {account});
      }
      db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
    return added;
  }

  private void cloud (Consumer<TdApi.Animation[]> callback) {
    tdlib.client().send(new TdApi.GetSavedAnimations(), result -> UI.post(() ->
      callback.accept(result instanceof TdApi.Animations ? ((TdApi.Animations) result).animations : null)));
  }

  private static String unique (TdApi.Animation animation) {
    return animation.animation.remote != null ? animation.animation.remote.uniqueId : "";
  }

  private void resolve (List<Entry> entries, Consumer<TdApi.Animation[]> callback) {
    TdApi.Animation[] resolved = new TdApi.Animation[entries.size()];
    if (entries.isEmpty()) {
      callback.accept(resolved);
      return;
    }
    // Limit the number of concurrent TDLib lookups when restoring large collections.
    AtomicInteger next = new AtomicInteger();
    AtomicInteger remaining = new AtomicInteger(entries.size());
    Runnable lookup = new Runnable() {
      @Override public void run () {
        int index = next.getAndIncrement();
        if (index >= entries.size()) return;
        Entry entry = entries.get(index);
        tdlib.client().send(new TdApi.GetRemoteFile(entry.remote(), new TdApi.FileTypeAnimation()), result -> {
          if (result instanceof TdApi.File) {
            TdApi.File file = (TdApi.File) result;
            if (file.remote != null && entry.unique().equals(file.remote.uniqueId)) resolved[index] = entry.toAnimation(file);
          }
          if (remaining.decrementAndGet() == 0) UI.post(() -> callback.accept(resolved));
          else run();
        });
      }
    };
    for (int n = 0; n < Math.min(entries.size(), 16); n++) lookup.run();
  }

  public void load (Consumer<List<TdApi.Animation>> callback) {
    long account = user();
    cloud(cloud -> IO.execute(() -> {
      List<Entry> local;
      boolean hasNoteBackup;
      try {
        local = read(account);
        hasNoteBackup = !local.isEmpty() && readSavedNoteHash(account) != null;
      } catch (RuntimeException error) {
        local = List.of();
        hasNoteBackup = true;
      }
      List<Entry> entries = local;
      boolean needsInitialNoteBackup = !entries.isEmpty() && !hasNoteBackup;
      UI.post(() -> {
        if (!isCurrent(account)) { callback.accept(List.of()); return; }
        if (needsInitialNoteBackup) {
          scheduleNoteBackup(false);
        }
        LinkedHashMap<String, TdApi.Animation> remote = new LinkedHashMap<>();
        if (cloud != null) {
          for (TdApi.Animation animation : cloud) remote.putIfAbsent(animationKey(animation), animation);
        }
        List<Entry> localOnly = new ArrayList<>();
        for (Entry entry : entries) {
          if (!remote.containsKey(entry.unique())) localOnly.add(entry);
        }
        resolve(localOnly, resolved -> {
          if (!isCurrent(account)) { callback.accept(List.of()); return; }
          LinkedHashMap<String, TdApi.Animation> resolvedLocal = new LinkedHashMap<>();
          for (TdApi.Animation animation : resolved) {
            if (animation != null) resolvedLocal.putIfAbsent(animationKey(animation), animation);
          }
          List<TdApi.Animation> merged = new ArrayList<>(entries.size() + remote.size());
          for (Entry entry : entries) {
            TdApi.Animation animation = remote.remove(entry.unique());
            if (animation == null) animation = resolvedLocal.get(entry.unique());
            if (animation != null) merged.add(animation);
          }
          merged.addAll(remote.values());
          callback.accept(merged);
        });
      });
    }));
  }

  private static String animationKey (TdApi.Animation animation) {
    String id = unique(animation);
    return id != null && !id.isEmpty() ? id : "#" + animation.animation.id;
  }

  private void changed () {
    tdlib.listeners().updateSavedAnimations(new TdApi.UpdateSavedAnimations(new int[0]));
  }

  private void enqueue (Runnable change) {
    changes.add(change);
    if (changes.size() == 1) change.run();
  }

  private void advance () {
    changes.removeFirst();
    Runnable next = changes.peekFirst();
    if (next != null) next.run();
  }

  void refreshCloudArchive () {
    long account = user();
    if (!isCurrent(account)) return;
    if (archiveQueued) {
      archiveDirty = true;
      return;
    }
    archiveQueued = true;
    enqueue(() -> IO.execute(() -> {
      boolean enabled;
      try (Cursor cursor = database().rawQuery("SELECT 1 FROM gif_archive_accounts WHERE account=?",
          new String[] {Long.toString(account)})) {
        enabled = cursor.moveToFirst();
      } catch (RuntimeException error) { enabled = false; }
      boolean shouldArchive = enabled;
      UI.post(() -> {
        if (shouldArchive && isCurrent(account)) {
          snapshotCloud(account, WriteMode.ARCHIVE, added -> finishArchive(added > 0));
        } else {
          finishArchive(false);
        }
      });
    }));
  }

  public void archiveCurrent () {
    long account = user();
    if (!isCurrent(account)) return;
    enqueue(() -> snapshotCloud(account, WriteMode.ENABLE_ARCHIVE, added -> {
      if (isCurrent(account)) {
        if (added >= 0) {
          if (added > 0) changed();
          backupToSavedMessages(true);
        } else {
          UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT);
        }
      }
      advance();
    }));
  }

  private void snapshotCloud (long account, WriteMode mode, IntConsumer done) {
    cloud(animations -> {
      if (animations == null || !isCurrent(account)) {
        done.accept(-1);
        return;
      }
      List<Entry> entries = new ArrayList<>(animations.length);
      for (TdApi.Animation animation : animations) {
        Entry entry = Entry.from(animation);
        if (entry != null) entries.add(entry);
      }
      IO.execute(() -> {
        int count;
        try { count = put(account, entries, mode); }
        catch (RuntimeException error) { count = -1; }
        int added = count;
        UI.post(() -> done.accept(added));
      });
    });
  }

  private void finishArchive (boolean notify) {
    boolean repeat = archiveDirty;
    archiveDirty = archiveQueued = false;
    if (notify) {
      changed();
      scheduleNoteBackup(false);
    }
    advance();
    if (repeat) refreshCloudArchive();
  }

  public void save (List<TdApi.Animation> animations) {
    long account = user();
    List<Entry> entries = new ArrayList<>();
    LinkedHashMap<String, TdApi.Animation> candidates = new LinkedHashMap<>();
    for (TdApi.Animation animation : animations) {
      Entry entry = Entry.from(animation);
      if (entry != null && candidates.putIfAbsent(entry.unique(), animation) == null) entries.add(entry);
    }
    if (entries.isEmpty() || !isCurrent(account)) {
      UI.showToast(R.string.FrogramGifSaveFailed, Toast.LENGTH_SHORT);
      return;
    }
    enqueue(() -> IO.execute(() -> {
      boolean saved;
      try { put(account, entries, WriteMode.SAVE); saved = true; }
      catch (RuntimeException error) { saved = false; }
      boolean success = saved;
      UI.post(() -> {
        if (!success || !isCurrent(account)) {
          if (!success) UI.showToast(R.string.FrogramGifSaveFailed, Toast.LENGTH_SHORT);
          advance();
          return;
        }
        changed();
        scheduleNoteBackup(false);
        UI.showToast(entries.size() == 1 ? Lang.getString(R.string.GifSaved) :
          Lang.pluralBold(R.string.XGifSaved, entries.size()), Toast.LENGTH_SHORT);
        cloud(cloud -> tdlib.client().send(new TdApi.GetOption("saved_animations_limit"), option -> UI.post(() -> {
          if (!isCurrent(account) || cloud == null || !(option instanceof TdApi.OptionValueInteger)) {
            advance();
            return;
          }
          Set<String> ids = new HashSet<>();
          for (TdApi.Animation animation : cloud) ids.add(animationKey(animation));
          long freeSlots = Math.max(0, ((TdApi.OptionValueInteger) option).value - cloud.length);
          List<TdApi.Animation> toSync = new ArrayList<>();
          for (TdApi.Animation candidate : candidates.values()) {
            if ("video/mp4".equals(candidate.mimeType) && !ids.contains(animationKey(candidate)) && freeSlots > 0) {
              toSync.add(candidate);
              freeSlots--;
            }
          }
          sync(account, toSync, 0);
        })));
      });
    }));
  }

  private void sync (long account, List<TdApi.Animation> animations, int index) {
    if (index >= animations.size() || !isCurrent(account)) { advance(); return; }
    TdApi.Animation animation = animations.get(index);
    tdlib.client().send(new TdApi.AddSavedAnimation(new TdApi.InputFileId(animation.animation.id)), ignored ->
      UI.post(() -> sync(account, animations, index + 1)));
  }

  public void remove (TdApi.Animation animation) {
    long account = user();
    enqueue(() -> cloud(cloud -> {
      if (!isCurrent(account)) { advance(); return; }
      if (cloud == null) {
        UI.showToast(R.string.FrogramGifRemoveFailed, Toast.LENGTH_SHORT);
        advance();
        return;
      }
      for (TdApi.Animation remote : cloud) {
        if (animationKey(animation).equals(animationKey(remote))) {
          tdlib.client().send(new TdApi.RemoveSavedAnimation(new TdApi.InputFileId(remote.animation.id)), result -> UI.post(() -> {
            if (result instanceof TdApi.Ok) removeLocal(account, unique(animation));
            else { UI.showError(result); advance(); }
          }));
          return;
        }
      }
      removeLocal(account, unique(animation));
    }));
  }

  private void removeLocal (long account, String id) {
    IO.execute(() -> {
      boolean deleted;
      try {
        database().delete("gifs", "account=? AND uid=?", new String[] {Long.toString(account), id != null ? id : ""});
        deleted = true;
      } catch (RuntimeException error) { deleted = false; }
      boolean success = deleted;
      UI.post(() -> {
        if (isCurrent(account)) {
          if (success) {
            changed();
            scheduleNoteBackup(false);
          }
          else UI.showToast(R.string.FrogramGifRemoveFailed, Toast.LENGTH_SHORT);
        }
        advance();
      });
    });
  }

  public void exportTo (Uri uri) {
    long account = user();
    if (!isCurrent(account)) return;
    cloud(cloud -> IO.execute(() -> {
      try {
        List<Entry> entries = collectMergedEntries(account, cloud);
        try (OutputStream out = resolver().openOutputStream(uri, "wt")) {
          if (out == null) throw new IOException("Backup is not writable");
          writeEntriesJson(out, account, entries);
        }
        UI.post(() -> UI.showToast(R.string.FrogramGifExported, Toast.LENGTH_SHORT));
      } catch (IOException | RuntimeException error) {
        UI.post(() -> UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT));
      }
    }));
  }

  public void importFrom (Uri uri) {
    long account = user();
    if (!isCurrent(account)) return;
    IO.execute(() -> {
      try {
        List<Entry> entries = readBackup(uri, account);
        UI.post(() -> validateImport(account, entries));
      } catch (IOException | RuntimeException error) {
        UI.post(() -> UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT));
      }
    });
  }

  public void importFromFile (File file) {
    long account = user();
    if (!isCurrent(account) || file == null) return;
    IO.execute(() -> {
      try (InputStream in = new FileInputStream(file)) {
        List<Entry> entries = readBackupStream(in, account);
        UI.post(() -> validateImport(account, entries));
      } catch (IOException | RuntimeException error) {
        UI.post(() -> UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT));
      }
    });
  }

  public boolean isBackupDocument (@Nullable TdApi.Document doc) {
    if (doc == null || doc.fileName == null) return false;
    return (doc.fileName.startsWith(BACKUP_FILE_PREFIX) || doc.fileName.startsWith(BACKUP_FILE_LEGACY_PREFIX))
      && doc.fileName.endsWith(".json");
  }

  public void promptImportDocument (ViewController<?> controller, TdApi.Document doc, Runnable openFallback) {
    if (controller == null || controller.isDestroyed() || doc == null || doc.document == null || doc.document.local == null || doc.document.local.path.isEmpty()) {
      if (openFallback != null) openFallback.run();
      return;
    }
    File localFile = new File(doc.document.local.path);
    if (!localFile.isFile()) {
      if (openFallback != null) openFallback.run();
      return;
    }
    boolean isMultiPart = doc.fileName != null && doc.fileName.contains("-part");
    if (isMultiPart) {
      controller.showOptions(Lang.getString(R.string.FrogramGifBackupHint),
        new int[] {R.id.btn_frogramGifRestoreFromNotes, R.id.btn_frogramGifImport, R.id.btn_open},
        new String[] {Lang.getString(R.string.FrogramGifRestoreFromNotes), Lang.getString(R.string.FrogramGifImport), Lang.getString(R.string.Open)},
        null,
        new int[] {R.drawable.baseline_arrow_downward_24, R.drawable.baseline_arrow_downward_24, R.drawable.baseline_open_in_browser_24},
        (itemView, id) -> {
          if (id == R.id.btn_frogramGifRestoreFromNotes) {
            restoreFromSavedMessages();
          } else if (id == R.id.btn_frogramGifImport) {
            importFromFile(localFile);
          } else if (id == R.id.btn_open && openFallback != null) {
            openFallback.run();
          }
          return true;
        });
    } else {
      controller.showOptions(Lang.getString(R.string.FrogramGifBackupHint),
        new int[] {R.id.btn_frogramGifImport, R.id.btn_open},
        new String[] {Lang.getString(R.string.FrogramGifImport), Lang.getString(R.string.Open)},
        null,
        new int[] {R.drawable.baseline_arrow_downward_24, R.drawable.baseline_open_in_browser_24},
        (itemView, id) -> {
          if (id == R.id.btn_frogramGifImport) {
            importFromFile(localFile);
          } else if (id == R.id.btn_open && openFallback != null) {
            openFallback.run();
          }
          return true;
        });
    }
  }

  public void restoreFromSavedMessages () {
    long account = user();
    if (!isCurrent(account)) return;
    tdlib.client().send(new TdApi.CreatePrivateChat(account, false), chatResult -> {
      if (!(chatResult instanceof TdApi.Chat)) {
        UI.post(() -> UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT));
        return;
      }
      long selfChatId = ((TdApi.Chat) chatResult).id;
      tdlib.client().send(new TdApi.SearchChatMessages(selfChatId, null, BACKUP_TAG, null, 0, 0, 50, new TdApi.SearchMessagesFilterDocument()), result -> {
        if (!(result instanceof TdApi.FoundChatMessages)) {
          UI.post(() -> UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT));
          return;
        }
        TdApi.Message[] messages = ((TdApi.FoundChatMessages) result).messages;
        List<TdApi.Document> docs = collectLatestBackupBatch(messages);
        if (docs.isEmpty()) {
          // Fallback: search recent documents in Saved Messages in case hashtag index isn't populated yet
          tdlib.client().send(new TdApi.SearchChatMessages(selfChatId, null, null, null, 0, 0, 50, new TdApi.SearchMessagesFilterDocument()), fallbackResult -> {
            if (!(fallbackResult instanceof TdApi.FoundChatMessages)) {
              UI.post(() -> UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT));
              return;
            }
            List<TdApi.Document> fallbackDocs = collectLatestBackupBatch(((TdApi.FoundChatMessages) fallbackResult).messages);
            if (fallbackDocs.isEmpty()) {
              UI.post(() -> UI.showToast(R.string.FrogramGifNotesNotFound, Toast.LENGTH_SHORT));
              return;
            }
            downloadAndImportDocuments(account, fallbackDocs);
          });
          return;
        }
        downloadAndImportDocuments(account, docs);
      });
    });
  }

  private List<TdApi.Document> collectLatestBackupBatch (@Nullable TdApi.Message[] messages) {
    List<TdApi.Document> batch = new ArrayList<>();
    if (messages == null) return batch;
    String batchHeader = null;
    for (TdApi.Message message : messages) {
      if (message == null || !(message.content instanceof TdApi.MessageDocument)) continue;
      TdApi.MessageDocument content = (TdApi.MessageDocument) message.content;
      TdApi.Document doc = content.document;
      if (!isBackupDocument(doc) || content.caption == null || content.caption.text == null || !content.caption.text.startsWith(BACKUP_TAG)) {
        continue;
      }
      int newline = content.caption.text.indexOf('\n');
      String header = newline >= 0 ? content.caption.text.substring(0, newline) : content.caption.text;
      if (batchHeader == null) {
        batchHeader = header;
        batch.add(doc);
      } else if (batchHeader.equals(header)) {
        batch.add(doc);
      }
    }
    return batch;
  }

  private void downloadAndImportDocuments (long account, List<TdApi.Document> docs) {
    List<File> files = new ArrayList<>(docs.size());
    for (int i = 0; i < docs.size(); i++) files.add(null);
    AtomicInteger remaining = new AtomicInteger(docs.size());
    for (int i = 0; i < docs.size(); i++) {
      final int index = i;
      TdApi.File docFile = docs.get(i).document;
      if (docFile != null && docFile.local != null && docFile.local.isDownloadingCompleted && !docFile.local.path.isEmpty()) {
        files.set(index, new File(docFile.local.path));
        if (remaining.decrementAndGet() == 0) {
          finishBatchImport(account, files);
        }
      } else if (docFile != null) {
        tdlib.client().send(new TdApi.DownloadFile(docFile.id, 32, 0, 0, true), downloaded -> {
          if (downloaded instanceof TdApi.File) {
            TdApi.File f = (TdApi.File) downloaded;
            if (f.local != null && f.local.isDownloadingCompleted && !f.local.path.isEmpty()) {
              files.set(index, new File(f.local.path));
            }
          }
          if (remaining.decrementAndGet() == 0) {
            finishBatchImport(account, files);
          }
        });
      } else if (remaining.decrementAndGet() == 0) {
        finishBatchImport(account, files);
      }
    }
  }

  private void finishBatchImport (long account, List<File> files) {
    IO.execute(() -> {
      LinkedHashMap<String, Entry> merged = new LinkedHashMap<>();
      boolean failed = false;
      for (File file : files) {
        if (file == null || !file.isFile()) {
          failed = true;
          continue;
        }
        try (InputStream in = new FileInputStream(file)) {
          for (Entry entry : readBackupStream(in, account)) {
            merged.putIfAbsent(entry.unique(), entry);
          }
        } catch (IOException | RuntimeException error) {
          failed = true;
        }
      }
      if (merged.isEmpty()) {
        UI.post(() -> UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT));
        return;
      }
      List<Entry> entries = new ArrayList<>(merged.values());
      boolean partialError = failed;
      UI.post(() -> {
        if (partialError) {
          UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT);
        }
        validateImport(account, entries);
      });
    });
  }

  private void scheduleNoteBackup (boolean showToastOnSend) {
    long account = user();
    if (!isCurrent(account)) return;
    if (showToastOnSend) {
      noteBackupToastPending = true;
    }
    if (scheduledNoteBackup != null) {
      UI.removePendingRunnable(scheduledNoteBackup);
    }
    scheduledNoteBackup = () -> {
      scheduledNoteBackup = null;
      backupToSavedMessages(noteBackupToastPending);
      noteBackupToastPending = false;
    };
    UI.post(scheduledNoteBackup, NOTE_BACKUP_DEBOUNCE_MS);
  }

  public void backupToSavedMessages (boolean forceToast) {
    long account = user();
    if (!isCurrent(account)) return;
    if (noteBackupInFlight) {
      noteBackupDirty = true;
      if (forceToast) noteBackupToastPending = true;
      return;
    }
    noteBackupInFlight = true;
    cloud(cloud -> IO.execute(() -> {
      try {
        List<Entry> entries = collectMergedEntries(account, cloud);
        if (entries.isEmpty()) {
          UI.post(() -> finishNoteBackup());
          return;
        }
        String hash = computeEntriesHash(entries);
        String previousHash = readSavedNoteHash(account);
        if (hash.equals(previousHash)) {
          if (!forceToast) {
            UI.post(() -> finishNoteBackup());
            return;
          }
          // Manual save with unchanged hash: verify if backup still exists in Saved Messages
          UI.post(() -> {
            if (!isCurrent(account)) {
              finishNoteBackup();
              return;
            }
            tdlib.client().send(new TdApi.CreatePrivateChat(account, false), chatObj -> {
              if (!(chatObj instanceof TdApi.Chat)) {
                UI.post(() -> {
                  UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT);
                  finishNoteBackup();
                });
                return;
              }
              long selfChatId = ((TdApi.Chat) chatObj).id;
              tdlib.client().send(new TdApi.SearchChatMessages(selfChatId, null, BACKUP_TAG, null, 0, 0, 20, new TdApi.SearchMessagesFilterDocument()), searchRes -> {
                if (searchRes instanceof TdApi.FoundChatMessages && !collectLatestBackupBatch(((TdApi.FoundChatMessages) searchRes).messages).isEmpty()) {
                  UI.post(() -> {
                    if (isCurrent(account)) {
                      UI.showToast(Lang.getString(R.string.FrogramGifAlreadyInNotes, entries.size()), Toast.LENGTH_SHORT);
                    }
                    finishNoteBackup();
                  });
                } else {
                  uploadNoteBackup(account, hash, entries, true);
                }
              });
            });
          });
          return;
        }
        uploadNoteBackup(account, hash, entries, forceToast);
      } catch (RuntimeException error) {
        UI.post(() -> {
          if (forceToast) UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT);
          finishNoteBackup();
        });
      }
    }));
  }

  private void uploadNoteBackup (long account, String hash, List<Entry> entries, boolean forceToast) {
    IO.execute(() -> {
      try {
        long now = System.currentTimeMillis();
        Date date = new Date(now);
        String fileDate = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date);
        String captionDate = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(date);
        List<File> partFiles = writeNoteBackupParts(account, entries, fileDate);
        if (partFiles.isEmpty()) {
          UI.post(() -> finishNoteBackup());
          return;
        }
        UI.post(() -> {
          if (!isCurrent(account)) {
            finishNoteBackup();
            return;
          }
          tdlib.client().send(new TdApi.CreatePrivateChat(account, false), chatObj -> {
            if (!(chatObj instanceof TdApi.Chat)) {
              UI.post(() -> {
                if (forceToast) UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT);
                finishNoteBackup();
              });
              return;
            }
            long selfChatId = ((TdApi.Chat) chatObj).id;
            sendNotePartsSequentially(selfChatId, account, hash, entries.size(), captionDate, partFiles, 0, forceToast);
          });
        });
      } catch (IOException | RuntimeException error) {
        UI.post(() -> {
          if (forceToast) UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT);
          finishNoteBackup();
        });
      }
    });
  }

  private void sendNotePartsSequentially (long selfChatId, long account, String hash, int totalCount, String captionDate, List<File> partFiles, int index, boolean forceToast) {
    if (!isCurrent(account)) {
      finishNoteBackup();
      return;
    }
    if (index >= partFiles.size()) {
      IO.execute(() -> {
        try {
          writeSavedNoteState(account, hash, totalCount, System.currentTimeMillis());
        } catch (RuntimeException ignored) { }
        UI.post(() -> {
          if (forceToast && isCurrent(account)) {
            UI.showToast(Lang.getString(R.string.FrogramGifSavedToNotes, totalCount), Toast.LENGTH_SHORT);
          }
          finishNoteBackup();
        });
      });
      return;
    }
    File file = partFiles.get(index);
    String header = BACKUP_TAG + " • " + captionDate;
    String text = partFiles.size() == 1
      ? Lang.getString(R.string.FrogramGifNoteCaption, header, totalCount)
      : Lang.getString(R.string.FrogramGifNoteCaptionPart, header, totalCount, index + 1, partFiles.size());
    TdApi.FormattedText caption = new TdApi.FormattedText(text, new TdApi.TextEntity[] {
      new TdApi.TextEntity(0, BACKUP_TAG.length(), new TdApi.TextEntityTypeHashtag())
    });
    TdApi.InputMessageDocument document = new TdApi.InputMessageDocument(
      new TdApi.InputDocument(new TdApi.InputFileLocal(file.getAbsolutePath()), null, true),
      caption
    );
    TdApi.MessageSendOptions options = Td.newSendOptions(null, true);
    tdlib.client().send(new TdApi.SendMessage(selfChatId, null, null, options, null, document), result -> UI.post(() -> {
      if (result instanceof TdApi.Message) {
        sendNotePartsSequentially(selfChatId, account, hash, totalCount, captionDate, partFiles, index + 1, forceToast);
      } else {
        if (forceToast && isCurrent(account)) {
          UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT);
        }
        finishNoteBackup();
      }
    }));
  }

  private void finishNoteBackup () {
    boolean repeat = noteBackupDirty;
    boolean showToast = noteBackupToastPending;
    noteBackupDirty = false;
    noteBackupInFlight = false;
    if (repeat) {
      noteBackupToastPending = false;
      backupToSavedMessages(showToast);
    }
  }

  private static List<Entry> collectMergedEntries (long account, @Nullable TdApi.Animation[] cloud) {
    LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();
    for (Entry entry : read(account)) {
      entries.put(entry.unique(), entry);
    }
    if (cloud != null) {
      for (TdApi.Animation animation : cloud) {
        Entry entry = Entry.from(animation);
        if (entry != null) {
          entries.put(entry.unique(), entry);
        }
      }
    }
    return new ArrayList<>(entries.values());
  }

  private static void writeEntriesJson (OutputStream out, long account, List<Entry> entries) throws IOException {
    try (JsonWriter writer = new JsonWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8))) {
      writer.beginArray().value(ARCHIVE_VERSION).value(account);
      for (Entry entry : entries) {
        writer.beginArray().value(entry.unique()).value(entry.remote()).value(entry.mime()).value(entry.name())
          .value(entry.width()).value(entry.height()).value(entry.duration()).endArray();
      }
      writer.endArray();
    }
  }

  private static List<File> writeNoteBackupParts (long account, List<Entry> entries, String dateStamp) throws IOException {
    File dir = new File(UI.getAppContext().getCacheDir(), "gif_backups");
    if (!dir.exists() && !dir.mkdirs()) {
      throw new IOException("Cannot create gif_backups directory");
    }
    long cutoff = System.currentTimeMillis() - 24L * 3600L * 1000L;
    File[] existing = dir.listFiles();
    if (existing != null) {
      for (File old : existing) {
        if (old.isFile() && old.lastModified() < cutoff) {
          //noinspection ResultOfMethodCallIgnored
          old.delete();
        }
      }
    }
    List<List<Entry>> chunks = new ArrayList<>();
    List<Entry> current = new ArrayList<>();
    int currentBytes = 64;
    for (Entry entry : entries) {
      int estimatedBytes = 48 + entry.unique().length() + entry.remote().length() + entry.mime().length() + entry.name().length();
      if (!current.isEmpty() && currentBytes + estimatedBytes > MAX_NOTE_PART_BYTES) {
        chunks.add(current);
        current = new ArrayList<>();
        currentBytes = 64;
      }
      current.add(entry);
      currentBytes += estimatedBytes;
    }
    if (!current.isEmpty()) {
      chunks.add(current);
    }
    List<File> files = new ArrayList<>(chunks.size());
    for (int i = 0; i < chunks.size(); i++) {
      String fileName = chunks.size() == 1
        ? BACKUP_FILE_PREFIX + dateStamp + ".json"
        : BACKUP_FILE_PREFIX + dateStamp + "-part" + (i + 1) + "of" + chunks.size() + ".json";
      File file = new File(dir, fileName);
      ByteArrayOutputStream buffer = new ByteArrayOutputStream();
      writeEntriesJson(buffer, account, chunks.get(i));
      try (FileOutputStream out = new FileOutputStream(file, false)) {
        buffer.writeTo(out);
      }
      files.add(file);
    }
    return files;
  }

  private static String computeEntriesHash (List<Entry> entries) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      for (Entry entry : entries) {
        digest.update(entry.unique().getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
        digest.update(entry.remote().getBytes(StandardCharsets.UTF_8));
        digest.update((byte) '\n');
      }
      byte[] bytes = digest.digest();
      StringBuilder sb = new StringBuilder(bytes.length * 2);
      for (byte b : bytes) {
        sb.append(Character.forDigit((b >>> 4) & 0xf, 16));
        sb.append(Character.forDigit(b & 0xf, 16));
      }
      return sb.toString();
    } catch (NoSuchAlgorithmException e) {
      return Integer.toHexString(entries.hashCode()) + ":" + entries.size();
    }
  }

  private static String readSavedNoteHash (long account) {
    try (Cursor cursor = database().rawQuery("SELECT last_hash FROM gif_note_backup WHERE account=?",
        new String[] {Long.toString(account)})) {
      return cursor.moveToFirst() ? cursor.getString(0) : null;
    } catch (RuntimeException error) {
      return null;
    }
  }

  private static void writeSavedNoteState (long account, String hash, int count, long savedAt) {
    ContentValues values = new ContentValues();
    values.put("account", account);
    values.put("last_hash", hash);
    values.put("last_count", count);
    values.put("last_saved_at", savedAt);
    database().insertWithOnConflict("gif_note_backup", null, values, SQLiteDatabase.CONFLICT_REPLACE);
  }

  private void validateImport (long account, List<Entry> entries) {
    if (!isCurrent(account)) return;
    resolve(entries, resolved -> {
      if (!isCurrent(account)) return;
      List<Entry> valid = new ArrayList<>();
      for (int index = 0; index < resolved.length; index++) {
        if (resolved[index] != null) valid.add(entries.get(index));
      }
      enqueue(() -> IO.execute(() -> {
        try {
          int imported = put(account, valid, WriteMode.IMPORT);
          UI.post(() -> {
            if (isCurrent(account)) {
              changed();
              if (imported > 0) scheduleNoteBackup(false);
              UI.showToast(Lang.getString(R.string.FrogramGifImported, imported, entries.size() - valid.size()), Toast.LENGTH_LONG);
            }
            advance();
          });
        } catch (RuntimeException error) {
          UI.post(() -> { UI.showToast(R.string.FrogramGifBackupFailed, Toast.LENGTH_SHORT); advance(); });
        }
      }));
    });
  }

  private static List<Entry> readBackup (Uri uri, long account) throws IOException {
    try (InputStream in = resolver().openInputStream(uri)) {
      if (in == null) throw new IOException("Backup is not readable");
      return readBackupStream(in, account);
    }
  }

  private static List<Entry> readBackupStream (InputStream in, long account) throws IOException {
    LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();
    try (JsonReader reader = new JsonReader(new FilterReader(new InputStreamReader(in, StandardCharsets.UTF_8)) {
      private int read;
      @Override public int read (char[] buffer, int offset, int length) throws IOException {
        int count = super.read(buffer, offset, length);
        if (count > 0 && (read += count) > MAX_ARCHIVE_CHARS) throw new IOException("GIF backup is too large");
        return count;
      }
    })) {
      reader.beginArray();
      if (reader.nextInt() != ARCHIVE_VERSION || reader.nextLong() != account) throw new IOException("Incompatible GIF backup");
      while (reader.hasNext()) {
        reader.beginArray();
        String unique = reader.nextString();
        String remote = reader.nextString();
        String mime = reader.nextString();
        String name = reader.nextString();
        int width = reader.nextInt();
        int height = reader.nextInt();
        int duration = reader.nextInt();
        reader.endArray();
        if (!validId(unique) || !validId(remote) || !("video/mp4".equals(mime) || "image/gif".equals(mime)) ||
            name.length() > MAX_FIELD_LENGTH || width < 0 || width > 16384 || height < 0 || height > 16384 || duration < 0) {
          throw new IOException("Invalid GIF metadata");
        }
        entries.putIfAbsent(unique, new Entry(unique, remote, mime, name, width, height, duration));
      }
      reader.endArray();
      if (reader.peek() != android.util.JsonToken.END_DOCUMENT) throw new IOException("Unexpected data after backup");
    }
    return new ArrayList<>(entries.values());
  }

  private static ContentResolver resolver () { return UI.getAppContext().getContentResolver(); }
}
