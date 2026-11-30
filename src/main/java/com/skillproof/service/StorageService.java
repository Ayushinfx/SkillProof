package com.skillproof.service;

import com.skillproof.config.RuleViolationException;
import com.skillproof.config.StorageProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.UUID;

/**
 * Stores uploaded evidence documents on disk.
 *
 * <p>Several things here are deliberate. Files are written outside the
 * classpath and outside the static resource roots, so nothing uploaded is ever
 * servable as application content; a request for one has to pass through the
 * download controller, which checks who is asking. The name the browser
 * supplied is never used as a path, only recorded for display, so a filename
 * like ../../application.properties cannot escape the upload directory. And the
 * first bytes of the file are inspected, so renaming a script to .pdf does not
 * get it past the content type check.
 */
@Service
public class StorageService {

    private static final Logger log = LoggerFactory.getLogger(StorageService.class);

    /** Leading bytes that a file must actually begin with to be what it claims. */
    private static final byte[] PDF_MAGIC = { 0x25, 0x50, 0x44, 0x46 };
    private static final byte[] PNG_MAGIC = { (byte) 0x89, 0x50, 0x4E, 0x47 };
    private static final byte[] JPEG_MAGIC = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF };
    private static final byte[] RIFF_MAGIC = { 0x52, 0x49, 0x46, 0x46 };

    private final StorageProperties config;
    private Path root;

    public StorageService(StorageProperties config) {
        this.config = config;
    }

    @PostConstruct
    void prepare() {
        try {
            this.root = Paths.get(config.getDirectory()).toAbsolutePath().normalize();
            Files.createDirectories(root);
            log.info("Evidence uploads directory ready at {}", root);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot create the upload directory", e);
        }
    }

    public StorageProperties config() {
        return config;
    }

    /** What an upload turned into, once it had been accepted. */
    public record Stored(String storedName, String originalName, String contentType, long size) {
    }

    /**
     * Validates and stores one upload. Returns null when no file was attached,
     * because evidence is allowed to be a link alone.
     */
    public Stored store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return null;
        }
        if (file.getSize() > config.getMaxFileSize()) {
            throw new RuleViolationException(
                    "That file is larger than " + config.readableMaxSize() + ".");
        }

        String declared = file.getContentType() == null
                ? ""
                : file.getContentType().toLowerCase(Locale.ROOT).trim();
        if (!config.getAllowedContentTypes().contains(declared)) {
            throw new RuleViolationException(
                    "Upload a PDF or an image. " + describeAllowed());
        }

        String extension = extensionOf(file.getOriginalFilename());
        if (!config.getAllowedExtensions().contains(extension)) {
            throw new RuleViolationException(
                    "That file extension is not accepted. " + describeAllowed());
        }

        byte[] head = readHead(file);
        if (!looksLike(declared, head)) {
            throw new RuleViolationException(
                    "The contents of that file do not match its type. Upload the original document.");
        }

        String storedName = UUID.randomUUID().toString().replace("-", "") + "." + extension;
        Path target = root.resolve(storedName).normalize();
        if (!target.startsWith(root)) {
            throw new RuleViolationException("That file could not be stored.");
        }

        try (InputStream in = file.getInputStream()) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("Could not write the uploaded file", e);
        }

        return new Stored(storedName, safeDisplayName(file.getOriginalFilename()),
                declared, file.getSize());
    }

    /** Opens a stored file for the download controller. */
    public Resource load(String storedName) {
        Path target = root.resolve(storedName).normalize();
        if (!target.startsWith(root) || !Files.isReadable(target)) {
            throw new RuleViolationException("That file is no longer available.");
        }
        try {
            return new UrlResource(target.toUri());
        } catch (IOException e) {
            throw new IllegalStateException("Could not read the stored file", e);
        }
    }

    /** Removes a stored file. Missing files are not an error. */
    public void delete(String storedName) {
        if (storedName == null || storedName.isBlank()) {
            return;
        }
        try {
            Path target = root.resolve(storedName).normalize();
            if (target.startsWith(root)) {
                Files.deleteIfExists(target);
            }
        } catch (IOException e) {
            log.warn("Could not delete stored file {}", storedName, e);
        }
    }

    /* ------------------------------------------------------------ helpers */

    private String describeAllowed() {
        return "Accepted formats: " + String.join(", ", config.getAllowedExtensions())
                + ", up to " + config.readableMaxSize() + ".";
    }

    private byte[] readHead(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            byte[] head = new byte[12];
            int read = in.read(head);
            if (read <= 0) {
                return new byte[0];
            }
            byte[] trimmed = new byte[read];
            System.arraycopy(head, 0, trimmed, 0, read);
            return trimmed;
        } catch (IOException e) {
            throw new RuleViolationException("That file could not be read.");
        }
    }

    /** Content sniffing. The declared type has to match the actual bytes. */
    private boolean looksLike(String contentType, byte[] head) {
        return switch (contentType) {
            case "application/pdf" -> startsWith(head, PDF_MAGIC);
            case "image/png" -> startsWith(head, PNG_MAGIC);
            case "image/jpeg" -> startsWith(head, JPEG_MAGIC);
            case "image/webp" -> startsWith(head, RIFF_MAGIC);
            default -> false;
        };
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * The original name is only ever shown back to a reviewer, so it is
     * stripped of any path and of characters that would let it be mistaken for
     * markup once rendered.
     */
    private static String safeDisplayName(String filename) {
        if (filename == null || filename.isBlank()) {
            return "document";
        }
        String base = Paths.get(filename).getFileName().toString();
        String cleaned = base.replaceAll("[^A-Za-z0-9._ -]", "_");
        return cleaned.length() <= 120 ? cleaned : cleaned.substring(0, 120);
    }
}
