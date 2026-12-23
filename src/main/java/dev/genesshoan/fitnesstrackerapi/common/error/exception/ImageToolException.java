package dev.genesshoan.fitnesstrackerapi.common.error.exception;

/**
 * Exception raised when the image tool itself cannot run.
 *
 * <p>These failures are not caused by the image: the tool is missing, times out, gets interrupted
 * or the temporary file cannot be written. They are infrastructure failures, so the caller reports
 * them as a server error instead of rejecting the upload.
 */
public class ImageToolException extends ImageProcessingException {

    public ImageToolException(String message) {
        super(message);
    }

    public ImageToolException(String message, Throwable cause) {
        super(message, cause);
    }
}
