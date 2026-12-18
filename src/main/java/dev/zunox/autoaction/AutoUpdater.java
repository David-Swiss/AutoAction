package dev.zunox.autoaction;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

/** Checks official GitHub releases and stages verified updates for installation after Minecraft exits. */
public final class AutoUpdater {
    private static final String API = "https://api.github.com/repos/David-Swiss/AutoAction/releases/latest";
    private static final String RELEASE_ASSET_PREFIX = "https://github.com/David-Swiss/AutoAction/releases/download/";
    private static final Path UPDATE_DIR = FabricLoader.getInstance().getConfigDir().resolve("autoaction").resolve("updates");
    private static final Path LOG = UPDATE_DIR.resolve("updater.log");
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    private static volatile Thread worker;
    private static volatile boolean enabled = true;
    private static volatile String status = "Updater wartet";

    private AutoUpdater() {}

    public static String status() { return status; }
    public static boolean enabled() { return enabled; }

    public static void setEnabled(boolean value) {
        enabled = value;
        AutoActionConfig.setUpdaterEnabled(value);
        if (value) {
            start();
        } else {
            status = "Deaktiviert";
            Thread active = worker;
            if (active != null) active.interrupt();
        }
    }

    public static void start() {
        enabled = AutoActionConfig.updaterEnabled();
        if (!enabled) {
            status = "Deaktiviert";
            return;
        }
        if (!RUNNING.compareAndSet(false, true)) return;
        Thread thread = new Thread(() -> {
            try {
                while (enabled) {
                    checkAndInstall();
                    if (!enabled || Thread.currentThread().isInterrupted()
                            || status.startsWith("Version ") && status.contains("geladen")) break;
                    status = "Nächste Prüfung in 6 Stunden";
                    Thread.sleep(Duration.ofHours(6).toMillis());
                }
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } finally {
                boolean restartRequested = enabled && Thread.currentThread().isInterrupted();
                worker = null;
                RUNNING.set(false);
                if (restartRequested) start();
            }
        }, "AutoAction-Updater");
        thread.setDaemon(true);
        worker = thread;
        thread.start();
    }

    private static void checkAndInstall() {
        try {
            if (!enabled) { status = "Deaktiviert"; return; }
            Files.createDirectories(UPDATE_DIR);
            status = "Suche nach Updates";
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(12))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
            JsonObject release = getJson(client, URI.create(API));
            String remoteVersion = cleanVersion(string(release, "tag_name", ""));
            String localVersion = FabricLoader.getInstance().getModContainer("autoaction")
                    .map(container -> container.getMetadata().getVersion().getFriendlyString())
                    .orElse("0.0.0");
            if (remoteVersion.isBlank() || compareVersions(remoteVersion, localVersion) <= 0) {
                status = "Aktuell (" + localVersion + ")";
                return;
            }

            JsonArray assets = release.getAsJsonArray("assets");
            JsonObject jarAsset = null;
            JsonObject checksumAsset = null;
            for (JsonElement element : assets) {
                JsonObject asset = element.getAsJsonObject();
                String name = string(asset, "name", "").toLowerCase(Locale.ROOT);
                if (name.endsWith(".jar") && !name.endsWith("-sources.jar") && !name.endsWith("-javadoc.jar")) jarAsset = asset;
                if (name.equals("sha256sums.txt")) checksumAsset = asset;
            }
            if (jarAsset == null || checksumAsset == null) {
                status = "Update gefunden, Release-Dateien unvollständig";
                return;
            }

            String jarName = string(jarAsset, "name", "");
            URI jarUri = safeReleaseUri(string(jarAsset, "browser_download_url", ""));
            URI checksumUri = safeReleaseUri(string(checksumAsset, "browser_download_url", ""));
            if (!enabled) { status = "Deaktiviert"; return; }
            status = "Lade Version " + remoteVersion;
            byte[] checksumBytes = getBytes(client, checksumUri, 64 * 1024);
            String expectedHash = findHash(new String(checksumBytes, java.nio.charset.StandardCharsets.UTF_8), jarName);
            if (expectedHash.isBlank()) {
                status = "Update abgebrochen: SHA-256 fehlt";
                return;
            }

            Path currentJar = locateCurrentJar();
            if (currentJar == null) {
                status = "Update bereit, Mod-JAR nicht gefunden";
                return;
            }
            Path staged = UPDATE_DIR.resolve("autoaction-" + remoteVersion + ".jar");
            Path partial = UPDATE_DIR.resolve("download.part");
            download(client, jarUri, partial, 128L * 1024 * 1024);
            if (!enabled) { Files.deleteIfExists(partial); status = "Deaktiviert"; return; }
            String actualHash = sha256(partial);
            if (!MessageDigest.isEqual(expectedHash.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                    actualHash.getBytes(java.nio.charset.StandardCharsets.US_ASCII))) {
                Files.deleteIfExists(partial);
                status = "Update abgelehnt: SHA-256 stimmt nicht";
                return;
            }
            validateDownloadedJar(partial, remoteVersion);
            try {
                Files.move(partial, staged, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(partial, staged, StandardCopyOption.REPLACE_EXISTING);
            }
            if (!enabled) { Files.deleteIfExists(staged); status = "Deaktiviert"; return; }
            launchInstaller(currentJar, staged);
            status = "Version " + remoteVersion + " geladen – Neustart zum Installieren";
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            status = enabled ? "Prüfung unterbrochen" : "Deaktiviert";
        } catch (java.net.http.HttpTimeoutException exception) {
            status = "Update-Server antwortet nicht";
        } catch (IOException exception) {
            status = exception.getMessage() != null && exception.getMessage().contains("HTTP 404")
                    ? "Noch keine Release-Version veröffentlicht" : "Updater: " + safeMessage(exception);
            appendLog(status);
        } catch (Exception exception) {
            status = "Updater: " + safeMessage(exception);
            appendLog(status);
        }
    }

    private static JsonObject getJson(HttpClient client, URI uri) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20))
                .header("User-Agent", "AutoAction-Minecraft-Mod")
                .header("Accept", "application/vnd.github+json").GET().build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IOException("GitHub API HTTP " + response.statusCode());
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private static byte[] getBytes(HttpClient client, URI uri, int maxBytes) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
                .header("User-Agent", "AutoAction-Minecraft-Mod").GET().build();
        HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200 || response.body().length > maxBytes)
            throw new IOException("Checksum-Download fehlgeschlagen");
        return response.body();
    }

    private static void download(HttpClient client, URI uri, Path destination, long maxBytes) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofMinutes(3))
                .header("User-Agent", "AutoAction-Minecraft-Mod").GET().build();
        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            response.body().close();
            throw new IOException("JAR-Download HTTP " + response.statusCode());
        }
        try (InputStream input = response.body();
             var output = Files.newOutputStream(destination)) {
            byte[] buffer = new byte[8192];
            long total = 0;
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) throw new IOException("Mod-Datei ist unerwartet groß");
                output.write(buffer, 0, read);
            }
        }
    }

    private static URI safeReleaseUri(String value) throws IOException {
        final URI uri;
        try { uri = URI.create(value); }
        catch (IllegalArgumentException exception) { throw new IOException("Ungültige Release-URL", exception); }
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || !"github.com".equalsIgnoreCase(uri.getHost())
                || !uri.getPath().startsWith("/David-Swiss/AutoAction/releases/download/")) {
            throw new IOException("Ungültige Release-URL");
        }
        return uri;
    }

    private static String findHash(String checksumText, String fileName) {
        for (String line : checksumText.split("\\R")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length >= 2 && parts[parts.length - 1].replaceFirst("^\\*", "").equals(fileName)
                    && parts[0].matches("(?i)[0-9a-f]{64}")) return parts[0].toLowerCase(Locale.ROOT);
        }
        return "";
    }

    private static String sha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = Files.newInputStream(file)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) digest.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void validateDownloadedJar(Path path, String expectedVersion) throws IOException {
        try (JarFile jar = new JarFile(path.toFile())) {
            ZipEntry entry = jar.getEntry("fabric.mod.json");
            if (entry == null) throw new IOException("Update enthält keine Fabric-Mod-Metadaten");
            try (InputStream input = jar.getInputStream(entry)) {
                JsonObject metadata = JsonParser.parseReader(new java.io.InputStreamReader(
                        input, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                if (!"autoaction".equals(string(metadata, "id", "")))
                    throw new IOException("Update ist nicht die AutoAction-Mod");
                if (!expectedVersion.equals(cleanVersion(string(metadata, "version", ""))))
                    throw new IOException("Versionsnummer im JAR stimmt nicht mit dem Release überein");
                if (!metadata.has("entrypoints") || !metadata.getAsJsonObject("entrypoints").has("client"))
                    throw new IOException("Update besitzt keinen Fabric-Client-Entrypoint");
            }
        } catch (com.google.gson.JsonParseException | IllegalStateException exception) {
            throw new IOException("Fabric-Mod-Metadaten im Update sind ungültig", exception);
        }
    }

    private static Path locateCurrentJar() throws IOException {
        Path mods = FabricLoader.getInstance().getGameDir().resolve("mods");
        if (!Files.isDirectory(mods)) return null;
        try (var files = Files.list(mods)) {
            return files.filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .filter(AutoUpdater::containsAutoActionMod)
                    .findFirst().orElse(null);
        }
    }

    private static boolean containsAutoActionMod(Path path) {
        try (JarFile jar = new JarFile(path.toFile())) {
            ZipEntry entry = jar.getEntry("fabric.mod.json");
            if (entry == null) return false;
            try (InputStream input = jar.getInputStream(entry)) {
                JsonObject metadata = JsonParser.parseReader(new java.io.InputStreamReader(input)).getAsJsonObject();
                return "autoaction".equals(string(metadata, "id", ""));
            }
        } catch (Exception ignored) { return false; }
    }

    private static void launchInstaller(Path currentJar, Path stagedJar) throws IOException {
        String java = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "java.exe" : "java").toString();
        long pid = ProcessHandle.current().pid();
        ProcessBuilder builder = new ProcessBuilder(java, "-cp", currentJar.toAbsolutePath().toString(),
                UpdateInstaller.class.getName(), Long.toString(pid),
                currentJar.toAbsolutePath().toString(), stagedJar.toAbsolutePath().toString());
        builder.redirectErrorStream(true);
        builder.redirectOutput(ProcessBuilder.Redirect.appendTo(LOG.toFile()));
        builder.start();
    }

    private static int compareVersions(String left, String right) {
        int[] a = versionParts(left), b = versionParts(right);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int av = i < a.length ? a[i] : 0, bv = i < b.length ? b[i] : 0;
            if (av != bv) return Integer.compare(av, bv);
        }
        return 0;
    }

    private static int[] versionParts(String value) {
        String cleaned = cleanVersion(value);
        String[] parts = cleaned.split("[.-]");
        int[] result = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String digits = parts[i].replaceAll("[^0-9].*$", "");
            try { result[i] = digits.isBlank() ? 0 : Integer.parseInt(digits); }
            catch (NumberFormatException ignored) { result[i] = 0; }
        }
        return result;
    }

    private static String cleanVersion(String value) {
        return value == null ? "" : value.trim().replaceFirst("^[vV]", "");
    }

    private static String string(JsonObject object, String key, String fallback) {
        return object != null && object.has(key) && !object.get(key).isJsonNull()
                ? object.get(key).getAsString() : fallback;
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName()
                : message.replace('\n', ' ').replace('\r', ' ');
    }

    private static void appendLog(String line) {
        try {
            Files.createDirectories(UPDATE_DIR);
            Files.writeString(LOG, line + System.lineSeparator(),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (IOException ignored) {}
    }
}
