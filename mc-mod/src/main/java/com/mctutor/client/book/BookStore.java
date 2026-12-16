package com.mctutor.client.book;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/** {@link BookState} files, one per world: {@code <dir>/<world>.json}, normally under {@code config/mctutor/book/}. */
public final class BookStore
{
    private final Path dir;

    public BookStore(Path dir)
    {
        this.dir = dir;
    }

    public Path fileFor(String worldKey)
    {
        return dir.resolve(safe(worldKey) + ".json");
    }

    /** The saved state, or {@link BookState#EMPTY} when there is none or it cannot be read. */
    public BookState load(String worldKey)
    {
        Path file = fileFor(worldKey);
        try
        {
            return Files.isRegularFile(file) ? BookState.fromJson(Files.readString(file, StandardCharsets.UTF_8)) : BookState.EMPTY;
        }
        catch (IOException error)
        {
            return BookState.EMPTY;
        }
    }

    /** Writes through a temporary file so a crash never leaves half a file behind. */
    public void save(String worldKey, BookState state) throws IOException
    {
        Path file = fileFor(worldKey);
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, state.toJson(), StandardCharsets.UTF_8);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** A file-name-safe form of a world key. */
    static String safe(String key)
    {
        String cleaned = (key == null ? "" : key).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "_");
        return cleaned.isBlank() ? "default" : cleaned;
    }
}
