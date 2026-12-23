package dev.genesshoan.fitnesstrackerapi.user.application.service;

import org.springframework.stereotype.Component;

import dev.genesshoan.fitnesstrackerapi.common.error.exception.ImageProcessingException;
import dev.genesshoan.fitnesstrackerapi.common.image.VipsCli;
import dev.genesshoan.fitnesstrackerapi.user.application.exception.ProfilePictureProcessingException;
import dev.genesshoan.fitnesstrackerapi.user.infrastructure.config.ProfilePictureProperties;
import lombok.RequiredArgsConstructor;

/**
 * Processes uploaded profile pictures by generating thumbnails.
 *
 * <p>This component takes an uploaded image and creates a resized thumbnail
 * using libvips, respecting the configured output size and quality parameters.
 */
@Component
@RequiredArgsConstructor
public class ProfilePictureProcessor {

    private final ProfilePictureProperties pictureProperties;
    private final VipsCli vips;

    /**
     * Processes an uploaded image and generates a thumbnail.
     *
     * <p>Resizes the image to the configured output size while preserving
     * aspect ratio and quality settings.
     *
     * @param content the raw content of the uploaded image
     * @return a processed image ready for storage
     * @throws ProfilePictureProcessingException if image processing fails
     */
    public ProcessedImage process(byte[] content) {

        try {
            byte[] thumbnail = vips.createThumbnail(
                    content,
                    pictureProperties.outputSize(),
                    pictureProperties.outputFormat(),
                    pictureProperties.outputQuality());

            return new ProcessedImage(thumbnail, "image/" + pictureProperties.outputFormat());
        } catch (ImageProcessingException e) {
            throw new ProfilePictureProcessingException("Could not process image", e);
        }
    }
}
