package dev.zunox.autoaction;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;

/** Small child process that swaps the mod JAR only after Minecraft has fully exited. */
public final class UpdateInstaller {
    private UpdateInstaller() {}

    public static void main(String[] args) {
        if (args.length != 3) return;
        long parentPid;
        try { parentPid = Long.parseLong(args[0]); }
        catch (NumberFormatException exception) { return; }
        Path current = Path.of(args[1]).toAbsolutePath();
        Path staged = Path.of(args[2]).toAbsolutePath();
        Path backup = current.resolveSibling(current.getFileName() + ".old");
        try {
            long deadline = System.nanoTime() + Duration.ofMinutes(10).toNanos();
            while (ProcessHandle.of(parentPid).map(ProcessHandle::isAlive).orElse(false)) {
                if (System.nanoTime() > deadline) return;
                Thread.sleep(1000);
            }
            if (!Files.isRegularFile(staged) || Files.size(staged) < 100_000) return;
            Files.deleteIfExists(backup);
            Files.move(current, backup, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(staged, current, StandardCopyOption.REPLACE_EXISTING);
                Files.deleteIfExists(backup);
            } catch (Exception installFailure) {
                Files.move(backup, current, StandardCopyOption.REPLACE_EXISTING);
                throw installFailure;
            }
        } catch (Exception ignored) {
            // Keep the previous JAR recoverable if the update cannot be installed.
        }
    }
}
