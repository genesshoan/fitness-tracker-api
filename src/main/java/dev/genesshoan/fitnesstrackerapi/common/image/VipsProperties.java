package dev.genesshoan.fitnesstrackerapi.common.image;

import java.time.Duration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configuration of the libvips command line tools used to process images.
 *
 * @param thumbnailBinary executable that generates thumbnails
 * @param headerBinary executable that reports image metadata
 * @param timeout maximum time a single tool invocation may take
 */
@ConfigurationProperties(prefix = "app.image.vips")
@Validated
public record VipsProperties(
        @NotBlank String thumbnailBinary,
        @NotBlank String headerBinary,
        @NotNull Duration timeout) {}
