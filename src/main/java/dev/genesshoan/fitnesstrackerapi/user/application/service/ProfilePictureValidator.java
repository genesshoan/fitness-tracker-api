package dev.genesshoan.fitnesstrackerapi.user.application.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import org.springframework.stereotype.Component;

import dev.genesshoan.fitnesstrackerapi.common.error.exception.ImageProcessingException;
import dev.genesshoan.fitnesstrackerapi.common.error.exception.ImageToolException;
import dev.genesshoan.fitnesstrackerapi.common.image.ImageDimensions;
import dev.genesshoan.fitnesstrackerapi.common.image.VipsCli;
import dev.genesshoan.fitnesstrackerapi.user.application.exception.InvalidProfilePictureException;
import dev.genesshoan.fitnesstrackerapi.user.application.exception.ProfilePictureProcessingException;
import dev.genesshoan.fitnesstrackerapi.user.infrastructure.config.ProfilePictureProperties;
import lombok.RequiredArgsConstructor;
import org.apache.tika.Tika;

/**
 * Validates uploaded profile pictures against size, format, and dimension constraints.
 *
 * <p>This validator checks that profile pictures meet the requirements specified
 * in {@link ProfilePictureProperties}, ensuring files are safe and properly formatted
 * before further processing. The file type is detected with Apache Tika and the dimensions
 * are read with libvips.
 */
@Component
@RequiredArgsConstructor
public class ProfilePictureValidator {

    private final ProfilePictureProperties pictureProperties;
    private final Tika tika;
    private final VipsCli vips;

    /**
     * Validates a profile picture's size and dimensions.
     *
     * <p>This method performs comprehensive validation:
     * <ul>
     * <li>Checks if the image is empty</li>
     * <li>Validates file size against maximum allowed size</li>
     * <li>Verifies the file type using MIME detection</li>
     * <li>Ensures image dimensions are within acceptable bounds</li>
     * </ul>
     *
     * @param content the raw content of the uploaded file
     * @param size the size of the uploaded file in bytes
     * @throws InvalidProfilePictureException if the image fails validation
     * @throws ProfilePictureProcessingException if an error occurs during validation
     */
    public void validate(byte[] content, long size) {
        validateSize(size);
        try {
            validateType(content);
            validateDimensions(content);
        } catch (IOException e) {
            throw new ProfilePictureProcessingException("Error while validating image", e);
        }
    }

    /**
     * Validates the image size against configured limits.
     *
     * @param size the size of the uploaded file in bytes
     * @throws InvalidProfilePictureException if the image is empty or exceeds maximum size
     */
    private void validateSize(long size) {
        if (size == 0) {
            throw new InvalidProfilePictureException("Image is empty");
        }

        if (size > pictureProperties.maxSize().toBytes()) {
            throw new InvalidProfilePictureException(
                    "File exceeds maximum size of " + pictureProperties.maxSize() + " bytes");
        }
    }

    /**
     * Validates the file type using MIME detection.
     *
     * @param content the raw content of the uploaded file
     * @throws InvalidProfilePictureException if the file type is not in the allowed types list
     */
    private void validateType(byte[] content) throws IOException {
        String detectedType;
        try {
            detectedType = tika.detect(new ByteArrayInputStream(content));
        } catch (IOException e) {
            throw new InvalidProfilePictureException("Unable to read file content", e);
        }

        if (!pictureProperties.allowedTypes().contains(detectedType)) {
            throw new InvalidProfilePictureException("Unsupported file type: " + detectedType);
        }
    }

    /**
     * Validates the image dimensions against configured constraints.
     *
     * @param content the raw content of the uploaded file
     * @throws InvalidProfilePictureException if the image format is unsupported or dimensions are invalid
     * @throws ProfilePictureProcessingException if the image tool cannot run
     */
    private void validateDimensions(byte[] content) {
        ImageDimensions dimensions;
        try {
            dimensions = vips.readDimensions(content);
        } catch (ImageToolException e) {
            // The image tool failed, not the image: that is a server error.
            throw new ProfilePictureProcessingException("The image tool could not read the image", e);
        } catch (ImageProcessingException e) {
            throw new InvalidProfilePictureException("Unsupported or corrupt image", e);
        }

        long pixels = (long) dimensions.width() * dimensions.height();

        if (dimensions.width() < pictureProperties.minDimension()
                || dimensions.height() < pictureProperties.minDimension()) {
            throw new InvalidProfilePictureException("Image is too small");
        }

        if (pixels > pictureProperties.maxPixels()) {
            throw new InvalidProfilePictureException("Image dimensions are too large");
        }
    }
}
