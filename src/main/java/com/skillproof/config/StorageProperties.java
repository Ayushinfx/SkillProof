package com.skillproof.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/** Where evidence files live and what is allowed through the door. */
@ConfigurationProperties(prefix = "skillproof.storage")
public class StorageProperties {

    /** Upload root. Kept outside the classpath so nothing uploaded is servable. */
    private String directory = "data/uploads";

    /** Hard ceiling per file, in bytes. Also enforced by the servlet container. */
    private long maxFileSize = 5L * 1024 * 1024;

    /** The only content types accepted for evidence documents. */
    private List<String> allowedContentTypes = List.of(
            "application/pdf",
            "image/png",
            "image/jpeg",
            "image/webp");

    /** Extensions checked alongside the declared content type. */
    private List<String> allowedExtensions = List.of("pdf", "png", "jpg", "jpeg", "webp");

    public String getDirectory() { return directory; }

    public void setDirectory(String directory) { this.directory = directory; }

    public long getMaxFileSize() { return maxFileSize; }

    public void setMaxFileSize(long maxFileSize) { this.maxFileSize = maxFileSize; }

    public List<String> getAllowedContentTypes() { return allowedContentTypes; }

    public void setAllowedContentTypes(List<String> v) { this.allowedContentTypes = v; }

    public List<String> getAllowedExtensions() { return allowedExtensions; }

    public void setAllowedExtensions(List<String> v) { this.allowedExtensions = v; }

    public String readableMaxSize() {
        return Math.round(maxFileSize / (1024.0 * 1024.0)) + " MB";
    }
}
