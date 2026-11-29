package org.hameed.hameedmoneycomputer.shared;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

/** Reads files the user names, with errors that say what is wrong with the path. */
public final class UserFiles {

    private UserFiles() {
    }

    public static byte[] read(Path file) {
        if (Files.isDirectory(file)) {
            throw new ValidationException(file + " is a folder; give the path of a file.");
        }
        try {
            return Files.readAllBytes(file);
        } catch (NoSuchFileException e) {
            throw new ValidationException("No file at " + file + ".");
        } catch (AccessDeniedException e) {
            throw new ValidationException("Not allowed to read " + file + ".");
        } catch (IOException e) {
            throw new ValidationException("Cannot read " + file + ": " + e.getMessage());
        }
    }
}
