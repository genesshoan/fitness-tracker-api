package dev.genesshoan.fitnesstrackerapi.common.error.exception;

/**
 * Exception raised when the external image tool fails to read or write an image.
 *
 * <p>Image processing is delegated to libvips, so failures come from an external process rather
 * than from the JVM. This exception carries the tool output so the cause stays visible in the
 * logs.
 */
public class ImageProcessingException extends RuntimeException {

    public ImageProcessingException(String message) {
        super(message);
    }

    public ImageProcessingException(String message, Throwable cause) {
        super(message, cause);
    }
}
