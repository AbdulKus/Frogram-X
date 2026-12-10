package org.thunderdog.challegram.util;

import android.os.Process;

import org.thunderdog.challegram.tool.UI;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;

public final class OfflineSpeech {
  private static final String MODEL_BASE_URL =
    "https://raw.githubusercontent.com/dkaraush/tinyasr/529f4b15dcef77c7f05787aa0f056b9a29fc5dc5/models/";
  private static final long MODEL_CACHE_TIMEOUT_SECONDS = 120;
  private static final float AUTO_DOWNLOAD_CONFIDENCE_THRESHOLD = 0.75f;
  private static final float FIRST_INSTALL_CONFIDENCE_THRESHOLD = 0.45f;

  private record ModelAsset(String fileName, String gzName, long gzSize, String gzSha256, String[] langs) {}

  private static final ModelAsset LID_ASSET = new ModelAsset(
    "tinylid.bin", "tinylid.bin.gz", 3873157L,
    "bdbe2aa4284e50a3e925e9d691288dfc1a5e30ae17a4239683029a191ba773c5", null);
  private static final ModelAsset VAD_ASSET = new ModelAsset(
    "silero_vad.onnx", "silero_vad.onnx.gz", 1936861L,
    "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13", null);
  private static final ModelAsset PARA_ASSET = new ModelAsset(
    "tinypar.tpar", "tinypar.tpar.gz", 714848L,
    "e8b35212b43fd673de7fd86ced813fe44a2b126132a52b1c394d227e04917f4c", null);

  private static final ModelAsset PACK_EN_RU_UK = new ModelAsset(
    "en-ru-uk.tzf", "en-ru-uk.tzf.gz", 33400935L,
    "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53", new String[]{"en", "ru", "uk"});
  private static final ModelAsset PACK_EN_ES_IT_PT = new ModelAsset(
    "en-es-it-pt.tzf", "en-es-it-pt.tzf.gz", 32201841L, null, new String[]{"en", "es", "it", "pt"});
  private static final ModelAsset PACK_FR_DE = new ModelAsset(
    "fr-de.tzf", "fr-de.tzf.gz", 32274593L, null, new String[]{"fr", "de"});
  private static final ModelAsset PACK_EN_FA = new ModelAsset(
    "en-fa.tzf", "en-fa.tzf.gz", 30111631L, null, new String[]{"en", "fa"});
  private static final ModelAsset PACK_EN_KM = new ModelAsset(
    "en-km.tzf", "en-km.tzf.gz", 30127841L, null, new String[]{"en", "km"});

  private static final ModelAsset[] PACKS = new ModelAsset[] {
    PACK_EN_RU_UK,
    PACK_EN_ES_IT_PT,
    PACK_FR_DE,
    new ModelAsset("ar.tzf", "ar.tzf.gz", 31288207L, null, new String[]{"ar"}),
    new ModelAsset("tr-az.tzf", "tr-az.tzf.gz", 31313514L, null, new String[]{"tr", "az"}),
    new ModelAsset("uz.tzf", "uz.tzf.gz", 34192850L, null, new String[]{"uz"}),
    new ModelAsset("kk-ky.tzf", "kk-ky.tzf.gz", 37758501L, null, new String[]{"kk", "ky"}),
    new ModelAsset("pl-cs-sk.tzf", "pl-cs-sk.tzf.gz", 31813790L, null, new String[]{"pl", "cs", "sk"}),
    new ModelAsset("bg-sr-hr-bs-sl-mk.tzf", "bg-sr-hr-bs-sl-mk.tzf.gz", 36792926L, null, new String[]{"bg", "sr", "hr", "bs", "sl", "mk"}),
    new ModelAsset("nl-sv-no-da-is-af.tzf", "nl-sv-no-da-is-af.tzf.gz", 38278216L, null, new String[]{"nl", "sv", "no", "da", "is", "af"}),
    new ModelAsset("zh.tzf", "zh.tzf.gz", 37248441L, null, new String[]{"zh", "yue"}),
    new ModelAsset("ja.tzf", "ja.tzf.gz", 38764152L, null, new String[]{"ja"}),
    new ModelAsset("ko.tzf", "ko.tzf.gz", 37771646L, null, new String[]{"ko"}),
    new ModelAsset("vi.tzf", "vi.tzf.gz", 36794081L, null, new String[]{"vi"}),
    new ModelAsset("hi-mr-ur.tzf", "hi-mr-ur.tzf.gz", 31845599L, null, new String[]{"hi", "mr", "ur"}),
    new ModelAsset("id-ms.tzf", "id-ms.tzf.gz", 31307751L, null, new String[]{"id", "ms"}),
    PACK_EN_FA,
    PACK_EN_KM,
    new ModelAsset("he.tzf", "he.tzf.gz", 37799563L, null, new String[]{"he"})
  };

  private static final String SUPPORTED_LANGS_CSV =
    "ar,af,az,bg,bs,cs,da,de,en,es,fa,fr,he,hi,hr,id,is,it,ja,kk,km,ko,ky,mk,mr,ms,nl,no,pl,pt,ru,sk,sl,sr,sv,tr,uk,ur,uz,vi,yue,zh";

  private static final ScheduledThreadPoolExecutor WORKER = new ScheduledThreadPoolExecutor(1);
  private static ScheduledFuture<?> releaseModel;
  private static volatile Job running;
  private static final Object NATIVE_LOCK = new Object();
  private static volatile boolean loaded;
  private static volatile boolean legacyCleaned;

  private static native void resetNative ();
  private static native void cancelNative ();
  private static native void releaseModelNative ();
  private static native String detectLanguageNative (String lidPath, float[] audio, String supportedCsv);
  private static native byte[] transcribeNative (String asrPath, String vadPath, String paraPath, String langCode, float[] audio);

  private static File speechDir () { return new File(UI.getAppContext().getNoBackupFilesDir(), "speech"); }
  private static File assetFile (ModelAsset asset) { return new File(speechDir(), asset.fileName()); }
  private static boolean hasAsset (ModelAsset asset) {
    File f = assetFile(asset);
    return f.isFile() && f.length() > 0;
  }

  public static boolean hasModel () {
    return hasAsset(LID_ASSET) && hasAsset(VAD_ASSET) && hasAsset(PARA_ASSET) && hasAnyPack();
  }

  public interface Listener {
    void onResult (String text, boolean failed);
  }

  public static final class Job {
    final AtomicBoolean cancelled = new AtomicBoolean();
    public void cancel () {
      cancelled.set(true);
      synchronized (NATIVE_LOCK) {
        if (running == this && loaded) cancelNative();
      }
    }
  }

  public static Job transcribe (String mediaPath, boolean allowDownload, Listener listener) {
    Job job = new Job();
    WORKER.execute(() -> {
      if (job.cancelled.get()) return;
      if (releaseModel != null) {
        releaseModel.cancel(false);
        releaseModel = null;
      }
      synchronized (NATIVE_LOCK) { running = job; }
      String result = "";
      boolean failed = true;
      try {
        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT - 2);
        cleanupLegacyWhisper();
        if (!loaded) { System.loadLibrary("frogram_speech"); loaded = true; }
        synchronized (NATIVE_LOCK) { resetNative(); }

        File lidFile = ensureAsset(LID_ASSET, job, allowDownload);
        File vadFile = ensureAsset(VAD_ASSET, job, allowDownload);
        File paraFile = ensureAsset(PARA_ASSET, job, allowDownload);
        if (!job.cancelled.get()) {
          float[] samples = SpeechAudioDecoder.decode(mediaPath, job.cancelled);
          if (!job.cancelled.get()) {
            if (samples.length == 0) {
              failed = false;
            } else {
              LidResult lid = parseLidResult(detectLanguageNative(lidFile.getAbsolutePath(), samples, SUPPORTED_LANGS_CSV));
              String runLang = lid.lang();
              ModelAsset pack = findInstalledPack(runLang);
              if (pack == null) {
                boolean hasAny = hasAnyPack();
                if (!hasAny) {
                  pack = lid.score() >= FIRST_INSTALL_CONFIDENCE_THRESHOLD ? findPackForLang(runLang) : null;
                  if (pack == null) pack = selectLocaleFallbackPack();
                } else if (lid.score() >= AUTO_DOWNLOAD_CONFIDENCE_THRESHOLD) {
                  pack = findPackForLang(runLang);
                  if (pack == null) pack = selectLocaleFallbackPack();
                } else {
                  String installedCsv = installedLangsCsv();
                  LidResult fallback = parseLidResult(detectLanguageNative(lidFile.getAbsolutePath(), samples, installedCsv));
                  runLang = fallback.lang();
                  pack = findInstalledPack(runLang);
                  if (pack == null) pack = findAnyInstalledPack();
                }
              }
              File asrFile = ensureAsset(pack, job, allowDownload);
              if (!job.cancelled.get()) {
                byte[] bytes = transcribeNative(
                  asrFile.getAbsolutePath(),
                  vadFile.getAbsolutePath(),
                  paraFile.getAbsolutePath(),
                  runLang != null ? runLang : "",
                  samples);
                if (bytes != null && !job.cancelled.get()) {
                  result = new String(bytes, StandardCharsets.UTF_8).trim();
                  failed = false;
                }
              }
            }
          }
        }
      } catch (Throwable ignored) {
      } finally {
        synchronized (NATIVE_LOCK) { running = null; }
        if (loaded) {
          releaseModel = WORKER.schedule(OfflineSpeech::releaseModelNative, MODEL_CACHE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
      }
      final String text = result;
      final boolean error = failed;
      UI.post(() -> { if (!job.cancelled.get()) listener.onResult(text, error); });
    });
    return job;
  }

  private static void cleanupLegacyWhisper () {
    if (legacyCleaned) return;
    legacyCleaned = true;
    File dir = speechDir();
    File oldModel = new File(dir, "ggml-small-q5_1.bin");
    if (oldModel.exists()) oldModel.delete();
    File oldPart = new File(dir, "model.part");
    if (oldPart.exists()) oldPart.delete();
  }

  private static boolean packSupports (ModelAsset pack, String lang) {
    if (lang == null || lang.isEmpty() || pack.langs() == null) return false;
    for (String supported : pack.langs()) {
      if (supported.equalsIgnoreCase(lang)) return true;
    }
    return false;
  }

  private record LidResult(String lang, float score) {}

  private static LidResult parseLidResult (String raw) {
    if (raw == null || raw.isEmpty()) return new LidResult(null, 0f);
    int sep = raw.indexOf('|');
    if (sep <= 0) return new LidResult(raw, 1f);
    String lang = raw.substring(0, sep);
    float score = 0f;
    try {
      score = Float.parseFloat(raw.substring(sep + 1));
    } catch (NumberFormatException ignored) {
    }
    return new LidResult(lang, score);
  }

  private static boolean hasAnyPack () {
    for (ModelAsset pack : PACKS) {
      if (hasAsset(pack)) return true;
    }
    return false;
  }

  private static ModelAsset findAnyInstalledPack () {
    for (ModelAsset pack : PACKS) {
      if (hasAsset(pack)) return pack;
    }
    return defaultEnglishPack();
  }

  private static String installedLangsCsv () {
    StringBuilder sb = new StringBuilder();
    for (ModelAsset pack : PACKS) {
      if (!hasAsset(pack) || pack.langs() == null) continue;
      for (String code : pack.langs()) {
        if (sb.length() > 0) sb.append(',');
        sb.append(code);
      }
    }
    return sb.toString();
  }

  private static ModelAsset findInstalledPack (String lang) {
    if (lang == null || lang.isEmpty()) return null;
    for (ModelAsset pack : PACKS) {
      if (hasAsset(pack) && packSupports(pack, lang)) return pack;
    }
    return null;
  }

  private static ModelAsset findPackForLang (String lang) {
    if (lang == null || lang.isEmpty()) return null;
    if ("en".equalsIgnoreCase(lang)) return defaultEnglishPack();
    for (ModelAsset pack : PACKS) {
      if (packSupports(pack, lang)) return pack;
    }
    return null;
  }

  private static ModelAsset selectLocaleFallbackPack () {
    String uiLang = Locale.getDefault().getLanguage();
    ModelAsset installed = findInstalledPack(uiLang);
    if (installed != null) return installed;
    ModelAsset localePack = findPackForLang(uiLang);
    return localePack != null ? localePack : defaultEnglishPack();
  }

  private static ModelAsset defaultEnglishPack () {
    String uiLang = Locale.getDefault().getLanguage().toLowerCase(Locale.US);
    if ("ru".equals(uiLang) || "uk".equals(uiLang)) return PACK_EN_RU_UK;
    if ("fa".equals(uiLang)) return PACK_EN_FA;
    if ("km".equals(uiLang)) return PACK_EN_KM;
    return PACK_EN_ES_IT_PT;
  }

  private static File ensureAsset (ModelAsset asset, Job job, boolean allowDownload) throws Exception {
    File target = assetFile(asset);
    if (target.isFile() && target.length() > 0) {
      return target;
    }
    if (target.exists()) target.delete();
    if (!allowDownload || job.cancelled.get()) throw new IOException("Speech model unavailable");

    File directory = speechDir();
    if (!directory.isDirectory() && !directory.mkdirs()) {
      throw new IOException("Cannot create speech directory");
    }
    File gzPart = new File(directory, asset.fileName() + ".gz.part");
    File outPart = new File(directory, asset.fileName() + ".part");
    HttpURLConnection connection = (HttpURLConnection) new URL(MODEL_BASE_URL + asset.gzName()).openConnection();
    connection.setConnectTimeout(15000);
    connection.setReadTimeout(20000);
    connection.setInstanceFollowRedirects(true);
    try {
      if (connection.getResponseCode() != 200) throw new IOException("Model download failed");
      MessageDigest digest = asset.gzSha256() != null ? MessageDigest.getInstance("SHA-256") : null;
      long total = 0;
      try (InputStream input = connection.getInputStream(); FileOutputStream output = new FileOutputStream(gzPart)) {
        byte[] buffer = new byte[65536];
        int count;
        while ((count = input.read(buffer)) != -1) {
          if (job.cancelled.get()) throw new IOException("Cancelled");
          total += count;
          if (total > asset.gzSize()) throw new IOException("Model too large");
          if (digest != null) digest.update(buffer, 0, count);
          output.write(buffer, 0, count);
        }
        output.getFD().sync();
      }
      if (job.cancelled.get() || total != asset.gzSize()) {
        throw new IOException("Model download incomplete");
      }
      if (digest != null && !asset.gzSha256().equals(toHex(digest.digest()))) {
        throw new IOException("Model verification failed");
      }
      try (GZIPInputStream gzip = new GZIPInputStream(new FileInputStream(gzPart), 65536);
           FileOutputStream output = new FileOutputStream(outPart)) {
        byte[] buffer = new byte[65536];
        int count;
        while ((count = gzip.read(buffer)) != -1) {
          if (job.cancelled.get()) throw new IOException("Cancelled");
          output.write(buffer, 0, count);
        }
        output.getFD().sync();
      }
      if (job.cancelled.get() || outPart.length() <= 0 || !outPart.renameTo(target)) {
        throw new IOException("Model installation failed");
      }
      return target;
    } finally {
      connection.disconnect();
      if (gzPart.exists()) gzPart.delete();
      if (outPart.exists()) outPart.delete();
    }
  }

  private static String toHex (byte[] bytes) {
    StringBuilder result = new StringBuilder(bytes.length * 2);
    for (byte value : bytes) result.append(String.format(Locale.US, "%02x", value & 255));
    return result.toString();
  }
}
